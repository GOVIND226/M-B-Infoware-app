import { randomUUID } from "node:crypto";
import { FieldValue, getFirestore } from "firebase-admin/firestore";
import { HttpsError, onCall } from "firebase-functions/v2/https";
import { verifyLiveStaffAccess, writeAuditLogInTx } from "./adminAuthAndAudit";
import { getIndianFinancialYearCode, sanitizeIdempotencyDocId } from "./adminOperations";

const DATABASE_ID = process.env.FIRESTORE_DATABASE_ID || "(default)";
const REGION = "asia-south1";
const ENFORCE_APP_CHECK = process.env.ENFORCE_APP_CHECK === "true";
const GSTIN_REGEX = /^[0-9]{2}[A-Z]{5}[0-9]{4}[A-Z][1-9A-Z]Z[0-9A-Z]$/;
const VALID_GST_RATES_BP = new Set([0, 500, 1200, 1800, 2800]);
const VALID_PAYMENT_MODES = new Set([
  "BANK_TRANSFER_NEFT_RTGS",
  "UPI",
  "CHEQUE",
  "CASH",
  "CREDIT_NOTE_ADJUSTMENT",
]);

function db() {
  return DATABASE_ID === "(default)" ? getFirestore() : getFirestore(DATABASE_ID);
}

// --- PURE UNIT-TESTABLE HELPERS ---

export function validateOptionalGstinAndState(
  gstinRaw: string,
  fallbackStateCode: string
): { gstin: string; stateCode: string } {
  const gstin = String(gstinRaw || "").trim().toUpperCase();
  const fb = String(fallbackStateCode || "24").trim().slice(0, 2);
  if (!gstin) {
    if (!/^[0-9]{2}$/.test(fb)) {
      throw new HttpsError("invalid-argument", "State code must be a 2-digit GST state code.");
    }
    return { gstin: "", stateCode: fb };
  }
  if (!GSTIN_REGEX.test(gstin)) {
    throw new HttpsError("invalid-argument", "Invalid 15-character GSTIN format.");
  }
  const derivedStateCode = gstin.slice(0, 2);
  if (fb && /^[0-9]{2}$/.test(fb) && fb !== derivedStateCode) {
    throw new HttpsError(
      "invalid-argument",
      `Supplier state code (${fb}) does not match GSTIN prefix (${derivedStateCode}).`
    );
  }
  return { gstin, stateCode: derivedStateCode };
}

export interface PurchaseLineTaxBreakdown {
  taxablePaise: number;
  cgstPaise: number;
  sgstPaise: number;
  igstPaise: number;
  totalGstPaise: number;
  lineTotalPaise: number;
  unitGstPaise: number;
  landedUnitCostPaise: number;
}

export function computeExclusiveGstPurchaseLinePaise(
  qty: number,
  unitRateExclGstPaise: number,
  gstRateBp: number,
  isIntraState: boolean
): PurchaseLineTaxBreakdown {
  if (!Number.isInteger(qty) || qty < 1) {
    throw new HttpsError("invalid-argument", "Line quantity must be a positive integer.");
  }
  if (!Number.isInteger(unitRateExclGstPaise) || unitRateExclGstPaise < 0) {
    throw new HttpsError("invalid-argument", "Unit rate must be a non-negative integer (paise).");
  }
  if (!VALID_GST_RATES_BP.has(gstRateBp)) {
    throw new HttpsError("invalid-argument", "GST slab must be 0, 500, 1200, 1800, or 2800 bp.");
  }

  const taxablePaise = qty * unitRateExclGstPaise;
  const totalGstPaise = Math.round((taxablePaise * gstRateBp) / 10_000);
  const cgstPaise = isIntraState ? Math.floor(totalGstPaise / 2) : 0;
  const sgstPaise = isIntraState ? totalGstPaise - cgstPaise : 0;
  const igstPaise = isIntraState ? 0 : totalGstPaise;
  const lineTotalPaise = taxablePaise + totalGstPaise;
  const unitGstPaise = Math.round(totalGstPaise / qty);
  const landedUnitCostPaise = unitRateExclGstPaise + unitGstPaise;

  return {
    taxablePaise,
    cgstPaise,
    sgstPaise,
    igstPaise,
    totalGstPaise,
    lineTotalPaise,
    unitGstPaise,
    landedUnitCostPaise,
  };
}

export function computeWeightedAverageCostPaise(params: {
  existingStockUnits: number;
  existingWeightedAvgPaise: number;
  receivedUnits: number;
  newUnitCostExclGstPaise: number;
}): number {
  const { existingStockUnits, existingWeightedAvgPaise, receivedUnits, newUnitCostExclGstPaise } =
    params;
  if (receivedUnits <= 0) return Math.max(0, Math.round(existingWeightedAvgPaise));
  if (existingStockUnits <= 0 || existingWeightedAvgPaise <= 0) {
    return Math.round(newUnitCostExclGstPaise);
  }
  const totalValue =
    existingStockUnits * existingWeightedAvgPaise + receivedUnits * newUnitCostExclGstPaise;
  return Math.round(totalValue / (existingStockUnits + receivedUnits));
}

export interface ComputedInvoiceAllocation {
  purchaseInvoiceId: string;
  paidDeltaPaise: number;
  newOutstandingPaise: number;
  newPaymentStatus: "PAID" | "PARTIALLY_PAID";
}

export function computeSupplierPaymentAllocations(params: {
  paymentAmountPaise: number;
  openInvoices: Array<{ id: string; outstandingAmountPaise: number }>;
  requestedAllocations: Array<{ purchaseInvoiceId: string; allocatedPaise: number }>;
}): {
  updatedInvoices: ComputedInvoiceAllocation[];
  totalAllocatedPaise: number;
  unallocatedAdvancePaise: number;
} {
  const { paymentAmountPaise, openInvoices, requestedAllocations } = params;
  if (!Number.isInteger(paymentAmountPaise) || paymentAmountPaise < 1) {
    throw new HttpsError("invalid-argument", "Payment amount must be a positive integer (paise).");
  }
  const invMap = new Map(openInvoices.map((inv) => [inv.id, inv.outstandingAmountPaise]));
  const seen = new Set<string>();
  const updatedInvoices: ComputedInvoiceAllocation[] = [];
  let totalAllocatedPaise = 0;

  for (const alloc of requestedAllocations) {
    const id = String(alloc.purchaseInvoiceId || "").trim();
    const amount = Math.floor(Number(alloc.allocatedPaise ?? 0));
    if (!id || amount < 1) {
      throw new HttpsError("invalid-argument", "Each invoice allocation must have a positive amount.");
    }
    if (seen.has(id)) {
      throw new HttpsError("invalid-argument", `Duplicate allocation for invoice ${id}.`);
    }
    seen.add(id);
    const outstanding = invMap.get(id);
    if (outstanding === undefined) {
      throw new HttpsError("not-found", `Invoice ${id} not found for this supplier.`);
    }
    if (amount > outstanding) {
      throw new HttpsError(
        "failed-precondition",
        `Allocation (${amount}) exceeds outstanding balance (${outstanding}) on invoice ${id}.`
      );
    }
    totalAllocatedPaise += amount;
    const newOutstandingPaise = outstanding - amount;
    updatedInvoices.push({
      purchaseInvoiceId: id,
      paidDeltaPaise: amount,
      newOutstandingPaise,
      newPaymentStatus: newOutstandingPaise === 0 ? "PAID" : "PARTIALLY_PAID",
    });
  }

  if (totalAllocatedPaise > paymentAmountPaise) {
    throw new HttpsError(
      "failed-precondition",
      "Total invoice allocations cannot exceed the payment amount."
    );
  }

  return {
    updatedInvoices,
    totalAllocatedPaise,
    unallocatedAdvancePaise: paymentAmountPaise - totalAllocatedPaise,
  };
}

// --- 1. SUPPLIER MASTER UPSERT ---

export const upsertSupplier = onCall(
  { region: REGION, enforceAppCheck: ENFORCE_APP_CHECK },
  async (request) => {
    const store = db();
    const staff = await verifyLiveStaffAccess(store, request, {
      anyOfPermissions: ["SUPPLIERS_MANAGE"],
    });
    const data = (request.data || {}) as Record<string, unknown>;
    const isNewSupplier = data.isNewSupplier === true;
    const supplierId =
      String(data.supplierId || "").trim() || `sup_${randomUUID().replace(/-/g, "").slice(0, 12)}`;
    const name = String(data.name || "").trim().slice(0, 120);
    const legalBusinessName = String(data.legalBusinessName || name).trim().slice(0, 160);
    const phone = String(data.phone || "").trim().slice(0, 25);
    const status = String(data.status || "ACTIVE").trim().toUpperCase() === "INACTIVE"
      ? "INACTIVE"
      : "ACTIVE";

    if (name.length < 2 || phone.length < 6) {
      throw new HttpsError("invalid-argument", "Valid supplier name and phone are required.");
    }

    const { gstin, stateCode } = validateOptionalGstinAndState(
      String(data.gstin || ""),
      String(data.stateCode || "24")
    );
    const openingBalancePaise = Math.max(0, Math.floor(Number(data.openingBalancePaise ?? 0)));
    if (openingBalancePaise > 0 && (!isNewSupplier || staff.role !== "OWNER")) {
      throw new HttpsError(
        "permission-denied",
        "Only the Owner can set opening balance when creating a new supplier."
      );
    }

    const commonPayload = {
      name,
      legalBusinessName,
      gstin,
      contactPerson: String(data.contactPerson || "").trim().slice(0, 100),
      phone,
      email: String(data.email || "").trim().toLowerCase().slice(0, 160),
      address: String(data.address || "").trim().slice(0, 260),
      city: String(data.city || "").trim().slice(0, 80),
      state: String(data.state || "Gujarat").trim().slice(0, 60),
      stateCode,
      pincode: String(data.pincode || "").trim().slice(0, 12),
      paymentTermsDays: Math.max(0, Math.min(365, Math.floor(Number(data.paymentTermsDays ?? 0)))),
      paymentTermsLabel: String(data.paymentTermsLabel || "Immediate").trim().slice(0, 40),
      status,
      updatedAt: FieldValue.serverTimestamp(),
    };

    const revResult = await store.runTransaction(async (tx) => {
      const supRef = store.collection("suppliers").doc(supplierId);
      const finRef = store.collection("supplier_financials").doc(supplierId);

      if (isNewSupplier) {
        tx.set(supRef, {
          ...commonPayload,
          revision: 1,
          createdAt: FieldValue.serverTimestamp(),
        });
        tx.set(finRef, {
          supplierId,
          openingBalancePaise,
          totalInvoicedPaise: 0,
          totalPaidPaise: 0,
          outstandingPayablePaise: openingBalancePaise,
          revision: 1,
          updatedAt: FieldValue.serverTimestamp(),
        });
        if (openingBalancePaise > 0) {
          tx.set(store.collection("supplier_ledger_entries").doc(), {
            supplierId,
            entryType: "OPENING_BALANCE",
            direction: "CREDIT_PAYABLE",
            referenceNumber: "OPENING",
            amountPaise: openingBalancePaise,
            balanceBeforePaise: 0,
            balanceAfterPaise: openingBalancePaise,
            note: "Initial supplier opening balance",
            actorId: staff.uid,
            actorRole: staff.role,
            createdAt: FieldValue.serverTimestamp(),
          });
        }
        writeAuditLogInTx(tx, store, {
          actorId: staff.uid,
          actorRole: staff.role,
          action: "SUPPLIER_CREATED",
          resourceType: "supplier",
          resourceId: supplierId,
          metadata: `Created supplier ${name}${gstin ? ` (${gstin})` : ""}`,
        });
        return 1;
      }

      const snap = await tx.get(supRef);
      if (!snap.exists) {
        throw new HttpsError("not-found", "Supplier not found.");
      }
      const curRev = Number(snap.data()?.revision || 0);
      const expectedRev = Math.floor(Number(data.expectedRevision ?? curRev));
      if (curRev !== expectedRev) {
        throw new HttpsError("aborted", "Supplier was updated concurrently. Refresh and retry.");
      }
      tx.update(supRef, { ...commonPayload, revision: curRev + 1 });
      writeAuditLogInTx(tx, store, {
        actorId: staff.uid,
        actorRole: staff.role,
        action: "SUPPLIER_UPDATED",
        resourceType: "supplier",
        resourceId: supplierId,
        metadata: `Updated supplier ${name} (${status})`,
      });
      return curRev + 1;
    });

    return { ok: true, supplierId, revision: revResult };
  }
);

// --- 2. PURCHASE ORDERS (Operational + Owner-Only Financials) ---

export const savePurchaseOrder = onCall(
  { region: REGION, enforceAppCheck: ENFORCE_APP_CHECK },
  async (request) => {
    const store = db();
    const staff = await verifyLiveStaffAccess(store, request, {
      anyOfPermissions: ["PURCHASES_MANAGE"],
    });
    const data = (request.data || {}) as Record<string, unknown>;
    const action = String(data.action || "SAVE_DRAFT").trim().toUpperCase();
    if (action !== "SAVE_DRAFT" && action !== "ISSUE" && action !== "CANCEL") {
      throw new HttpsError("invalid-argument", "action must be SAVE_DRAFT, ISSUE, or CANCEL.");
    }

    const poId =
      String(data.poId || "").trim() || `po_${randomUUID().replace(/-/g, "").slice(0, 12)}`;
    const supplierId = String(data.supplierId || "").trim();
    const rawLines = Array.isArray(data.lines) ? data.lines : [];

    if (action !== "CANCEL" && (!supplierId || rawLines.length === 0 || rawLines.length > 50)) {
      throw new HttpsError(
        "invalid-argument",
        "supplierId and 1 to 50 purchase order lines are required."
      );
    }

    const parsedLines = rawLines.map((item) => {
      const l = (item && typeof item === "object" ? item : {}) as Record<string, unknown>;
      const productId = String(l.productId || "").trim();
      const sku = String(l.sku || "").trim().slice(0, 40);
      const productName = String(l.productName || productId).trim().slice(0, 120);
      const hsnCode = String(l.hsnCode || "").trim().slice(0, 12);
      const orderedQty = Math.floor(Number(l.orderedQty ?? 0));
      const gstRateBp = Math.floor(Number(l.gstRateBp ?? 1800));
      const hasRate = l.unitRateExclGstPaise !== undefined && l.unitRateExclGstPaise !== null;
      const unitRateExclGstPaise = hasRate ? Math.floor(Number(l.unitRateExclGstPaise)) : 0;

      if (!productId || orderedQty < 1 || orderedQty > 100_000 || !VALID_GST_RATES_BP.has(gstRateBp)) {
        throw new HttpsError("invalid-argument", `Invalid PO line for product ${productId || "(empty)"}.`);
      }
      if (unitRateExclGstPaise > 0 && staff.role !== "OWNER") {
        throw new HttpsError(
          "permission-denied",
          "Only the Owner can enter or modify wholesale purchase rates."
        );
      }
      return {
        productId,
        sku,
        productName,
        hsnCode,
        orderedQty,
        gstRateBp,
        unitRateExclGstPaise,
      };
    });

    const result = await store.runTransaction(async (tx) => {
      const poRef = store.collection("purchase_orders").doc(poId);
      const poFinRef = store.collection("purchase_order_financials").doc(poId);
      const poSnap = await tx.get(poRef);

      if (action === "CANCEL") {
        if (!poSnap.exists) throw new HttpsError("not-found", "Purchase order not found.");
        const existing = poSnap.data() || {};
        const curRev = Number(existing.revision || 0);
        const expectedRev = Math.floor(Number(data.expectedRevision ?? curRev));
        if (curRev !== expectedRev) {
          throw new HttpsError("aborted", "PO was modified concurrently. Refresh and retry.");
        }
        if (Number(existing.grnCount || 0) > 0) {
          throw new HttpsError("failed-precondition", "Cannot cancel a PO after goods have been received.");
        }
        tx.update(poRef, {
          status: "CANCELLED",
          revision: curRev + 1,
          updatedAt: FieldValue.serverTimestamp(),
        });
        writeAuditLogInTx(tx, store, {
          actorId: staff.uid,
          actorRole: staff.role,
          action: "PO_CANCELLED",
          resourceType: "purchase_order",
          resourceId: poId,
          metadata: `Cancelled ${String(existing.poNumber || poId)}`,
        });
        return {
          poNumber: String(existing.poNumber || poId),
          status: "CANCELLED",
          revision: curRev + 1,
        };
      }

      const supRef = store.collection("suppliers").doc(supplierId);
      const taxRef = store.collection("store_settings").doc("tax_profile");
      const [supSnap, taxSnap] = await Promise.all([tx.get(supRef), tx.get(taxRef)]);
      if (!supSnap.exists) throw new HttpsError("not-found", "Supplier not found.");
      const sup = supSnap.data() || {};
      if (sup.status === "INACTIVE") {
        throw new HttpsError("failed-precondition", "Cannot create/issue a PO for an inactive supplier.");
      }

      const existing = poSnap.exists ? poSnap.data() || {} : null;
      const curRev = existing ? Number(existing.revision || 0) : 0;
      if (existing) {
        const expectedRev = Math.floor(Number(data.expectedRevision ?? curRev));
        if (curRev !== expectedRev) {
          throw new HttpsError("aborted", "PO was modified concurrently. Refresh and retry.");
        }
        if (existing.status !== "DRAFT" && existing.status !== "ISSUED") {
          throw new HttpsError("failed-precondition", "Only DRAFT or ISSUED POs can be modified.");
        }
      }

      const fy = getIndianFinancialYearCode(Date.now());
      const poNumber =
        existing && typeof existing.poNumber === "string"
          ? existing.poNumber
          : `PO-${fy.fyLabel}-${Math.random().toString(36).slice(2, 6).toUpperCase()}`;
      const status = action === "ISSUE" ? "ISSUED" : "DRAFT";

      const operationalLines = parsedLines.map((l) => ({
        productId: l.productId,
        sku: l.sku,
        productName: l.productName,
        hsnCode: l.hsnCode,
        orderedQty: l.orderedQty,
        receivedQty: 0,
        damagedQty: 0,
        gstRateBp: l.gstRateBp,
      }));
      const totalOrderedUnits = operationalLines.reduce((sum, l) => sum + l.orderedQty, 0);

      const hasOwnerRates =
        staff.role === "OWNER" && parsedLines.some((l) => l.unitRateExclGstPaise > 0);
      const sellerStateCode = String(taxSnap.data()?.sellerStateCode || "24");
      const supplierStateCode = String(sup.stateCode || "24");
      const isIntraState = sellerStateCode === supplierStateCode;

      if (hasOwnerRates) {
        let subtotalTaxablePaise = 0;
        let totalCgstPaise = 0;
        let totalSgstPaise = 0;
        let totalIgstPaise = 0;
        const finLines = parsedLines.map((l) => {
          const calc = computeExclusiveGstPurchaseLinePaise(
            l.orderedQty,
            l.unitRateExclGstPaise,
            l.gstRateBp,
            isIntraState
          );
          subtotalTaxablePaise += calc.taxablePaise;
          totalCgstPaise += calc.cgstPaise;
          totalSgstPaise += calc.sgstPaise;
          totalIgstPaise += calc.igstPaise;
          return {
            productId: l.productId,
            sku: l.sku,
            orderedQty: l.orderedQty,
            gstRateBp: l.gstRateBp,
            unitRateExclGstPaise: l.unitRateExclGstPaise,
            ...calc,
          };
        });
        tx.set(poFinRef, {
          poId,
          poNumber,
          supplierId,
          sellerStateCode,
          supplierStateCode,
          isIntraState,
          lines: finLines,
          subtotalTaxablePaise,
          totalCgstPaise,
          totalSgstPaise,
          totalIgstPaise,
          grandTotalPaise: subtotalTaxablePaise + totalCgstPaise + totalSgstPaise + totalIgstPaise,
          updatedAt: FieldValue.serverTimestamp(),
        });
      }

      const nextRev = curRev + 1;
      const poPayload = {
        poNumber,
        supplierId,
        supplierName: String(sup.name || supplierId),
        supplierStateCode,
        status,
        lines: operationalLines,
        totalOrderedUnits,
        totalReceivedUnits: Number(existing?.totalReceivedUnits || 0),
        grnCount: Number(existing?.grnCount || 0),
        pricingEnteredByOwner: hasOwnerRates || existing?.pricingEnteredByOwner === true,
        expectedDeliveryDateIso: String(data.expectedDeliveryDateIso || "").trim().slice(0, 20),
        notes: String(data.notes || "").trim().slice(0, 500),
        revision: nextRev,
        updatedAt: FieldValue.serverTimestamp(),
        ...(existing ? {} : { createdBy: staff.uid, createdAt: FieldValue.serverTimestamp() }),
      };

      if (existing) {
        tx.update(poRef, poPayload);
      } else {
        tx.set(poRef, poPayload);
      }

      writeAuditLogInTx(tx, store, {
        actorId: staff.uid,
        actorRole: staff.role,
        action: existing ? "PO_UPDATED" : "PO_CREATED",
        resourceType: "purchase_order",
        resourceId: poId,
        metadata: `${poNumber} (${status}) for ${String(sup.name || supplierId)} — ${totalOrderedUnits} units`,
      });
      return { poNumber, status, revision: nextRev };
    });

    return { ok: true, poId, ...result };
  }
);

// --- 3. GOODS RECEIVED NOTES (8-Step Atomic Receipt + Cost Lots + Stock Movement) ---

export const recordGoodsReceivedNote = onCall(
  { region: REGION, enforceAppCheck: ENFORCE_APP_CHECK },
  async (request) => {
    const store = db();
    const staff = await verifyLiveStaffAccess(store, request, {
      anyOfPermissions: ["PURCHASES_MANAGE", "INVENTORY_MANAGE"],
    });
    const data = (request.data || {}) as Record<string, unknown>;
    const poId = String(data.poId || "").trim();
    const expectedPoRevision = Math.floor(Number(data.expectedPoRevision ?? 0));
    const challanOrRefNumber = String(data.challanOrRefNumber || "").trim().slice(0, 60);
    const receivedDateIso = String(data.receivedDateIso || new Date().toISOString().slice(0, 10))
      .trim()
      .slice(0, 20);
    const notes = String(data.notes || "").trim().slice(0, 400);
    const idemDocId = sanitizeIdempotencyDocId("grn", poId, data.idempotencyKey);
    const rawLines = Array.isArray(data.lines) ? data.lines : [];

    if (!poId || !idemDocId || challanOrRefNumber.length < 2 || rawLines.length === 0) {
      throw new HttpsError(
        "invalid-argument",
        "poId, idempotencyKey, challanOrRefNumber, and receipt lines are required."
      );
    }

    const inputLines = rawLines.map((item) => {
      const l = (item && typeof item === "object" ? item : {}) as Record<string, unknown>;
      const productId = String(l.productId || "").trim();
      const receivedSaleableQty = Math.floor(Number(l.receivedSaleableQty ?? 0));
      const damagedOrMissingQty = Math.floor(Number(l.damagedOrMissingQty ?? 0));
      const hasOverrideCost =
        l.verifiedUnitCostExclGstPaise !== undefined && l.verifiedUnitCostExclGstPaise !== null;
      if (hasOverrideCost && staff.role !== "OWNER") {
        throw new HttpsError(
          "permission-denied",
          "Only the Owner can verify or override wholesale unit costs during GRN receipt."
        );
      }
      if (
        !productId ||
        receivedSaleableQty < 0 ||
        damagedOrMissingQty < 0
      ) {
        throw new HttpsError("invalid-argument", "Receipt quantities must be non-negative integers.");
      }
      return {
        productId,
        receivedSaleableQty,
        damagedOrMissingQty,
        verifiedUnitCostExclGstPaise: hasOverrideCost
          ? Math.floor(Number(l.verifiedUnitCostExclGstPaise))
          : undefined,
      };
    });

    const totalActionQty = inputLines.reduce(
      (sum, l) => sum + l.receivedSaleableQty + l.damagedOrMissingQty,
      0
    );
    if (totalActionQty <= 0) {
      throw new HttpsError(
        "invalid-argument",
        "At least one saleable or damaged/missing unit must be recorded."
      );
    }

    const result = await store.runTransaction(async (tx) => {
      const grnRef = store.collection("goods_received_notes").doc(idemDocId);
      const poRef = store.collection("purchase_orders").doc(poId);
      const poFinRef = store.collection("purchase_order_financials").doc(poId);

      // Step 1: Read idempotency GRN + PO + PO financials
      const [existingGrnSnap, poSnap, poFinSnap] = await Promise.all([
        tx.get(grnRef),
        tx.get(poRef),
        tx.get(poFinRef),
      ]);

      if (existingGrnSnap.exists) {
        const g = existingGrnSnap.data() || {};
        return {
          grnId: idemDocId,
          grnNumber: String(g.grnNumber || idemDocId),
          poStatus: String(poSnap.data()?.status || "PARTIALLY_RECEIVED"),
          idempotentReplay: true,
        };
      }

      if (!poSnap.exists) throw new HttpsError("not-found", "Purchase order not found.");
      const po = poSnap.data() || {};
      const poRev = Number(po.revision || 0);
      if (poRev !== expectedPoRevision) {
        throw new HttpsError(
          "aborted",
          `PO conflict: expected revision ${expectedPoRevision}, server is at ${poRev}. Refresh and retry.`
        );
      }
      if (po.status !== "ISSUED" && po.status !== "PARTIALLY_RECEIVED") {
        throw new HttpsError(
          "failed-precondition",
          `PO status (${String(po.status)}) does not permit GRN receipt.`
        );
      }

      const supplierId = String(po.supplierId || "");
      const supRef = store.collection("suppliers").doc(supplierId);
      const poLines = Array.isArray(po.lines) ? (po.lines as Array<Record<string, unknown>>) : [];
      const poFinLines = Array.isArray(poFinSnap.data()?.lines)
        ? (poFinSnap.data()?.lines as Array<Record<string, unknown>>)
        : [];
      const finByProduct = new Map(poFinLines.map((fl) => [String(fl.productId || ""), fl]));
      const isIntraState = poFinSnap.data()?.isIntraState !== false;

      // Read supplier + all target product & product_financials docs BEFORE any writes
      const targetProductIds = inputLines
        .filter((l) => l.receivedSaleableQty > 0)
        .map((l) => l.productId);
      const uniqueProdIds = Array.from(new Set(targetProductIds));

      const [supSnap, ...prodAndFinSnaps] = await Promise.all([
        tx.get(supRef),
        ...uniqueProdIds.flatMap((pid) => [
          tx.get(store.collection("products").doc(pid)),
          tx.get(store.collection("product_financials").doc(pid)),
        ]),
      ]);
      if (!supSnap.exists) throw new HttpsError("not-found", "Linked supplier not found.");

      const prodSnapMap = new Map<string, FirebaseFirestore.DocumentSnapshot>();
      const prodFinSnapMap = new Map<string, FirebaseFirestore.DocumentSnapshot>();
      uniqueProdIds.forEach((pid, idx) => {
        prodSnapMap.set(pid, prodAndFinSnaps[idx * 2]!);
        prodFinSnapMap.set(pid, prodAndFinSnaps[idx * 2 + 1]!);
      });

      const fy = getIndianFinancialYearCode(Date.now());
      const grnNumber = `GRN-${fy.fyLabel}-${Math.random().toString(36).slice(2, 6).toUpperCase()}`;
      const poNumber = String(po.poNumber || poId);
      const supplierName = String(supSnap.data()?.name || supplierId);

      // Step 2 & 3 & 4: Validate line quantities & cost pricing before mutating
      const updatedPoLines = poLines.map((pl) => ({ ...pl }));
      const poLineByProd = new Map(updatedPoLines.map((pl) => [String(pl.productId || ""), pl]));
      const grnOpLines: Array<Record<string, unknown>> = [];

      for (const inLine of inputLines) {
        const poLine = poLineByProd.get(inLine.productId);
        if (!poLine) {
          throw new HttpsError(
            "invalid-argument",
            `Product ${inLine.productId} is not part of PO ${poNumber}.`
          );
        }
        const orderedQty = Number(poLine.orderedQty || 0);
        const alreadyReceived = Number(poLine.receivedQty || 0);
        if (alreadyReceived + inLine.receivedSaleableQty > orderedQty) {
          throw new HttpsError(
            "failed-precondition",
            `Receipt for ${String(poLine.sku || inLine.productId)} exceeds remaining ordered quantity (${orderedQty - alreadyReceived}).`
          );
        }

        poLine.receivedQty = alreadyReceived + inLine.receivedSaleableQty;
        poLine.damagedQty = Number(poLine.damagedQty || 0) + inLine.damagedOrMissingQty;

        grnOpLines.push({
          productId: inLine.productId,
          sku: String(poLine.sku || ""),
          productName: String(poLine.productName || inLine.productId),
          receivedSaleableQty: inLine.receivedSaleableQty,
          damagedOrMissingQty: inLine.damagedOrMissingQty,
        });

        if (inLine.receivedSaleableQty > 0) {
          const finLine = finByProduct.get(inLine.productId);
          const unitCostExclGstPaise =
            inLine.verifiedUnitCostExclGstPaise !== undefined &&
            inLine.verifiedUnitCostExclGstPaise > 0
              ? inLine.verifiedUnitCostExclGstPaise
              : Number(finLine?.unitRateExclGstPaise || 0);

          if (unitCostExclGstPaise <= 0) {
            throw new HttpsError(
              "failed-precondition",
              `Owner must verify purchase pricing for ${String(poLine.sku || inLine.productId)} before receiving stock into cost lots.`
            );
          }

          const prodSnap = prodSnapMap.get(inLine.productId);
          if (!prodSnap?.exists) {
            throw new HttpsError("not-found", `Catalog product ${inLine.productId} not found.`);
          }
          const prodData = prodSnap.data() || {};
          const stockBefore = Number(prodData.stock || 0);
          const reserved = Number(prodData.reservedStock || 0);
          const stockAfter = stockBefore + inLine.receivedSaleableQty;
          const prodRev = Number(prodData.revision || 0);
          const gstRateBp = Number(poLine.gstRateBp ?? prodData.gstRateBp ?? 1800);
          const taxCalc = computeExclusiveGstPurchaseLinePaise(
            inLine.receivedSaleableQty,
            unitCostExclGstPaise,
            gstRateBp,
            isIntraState
          );

          // Step 6: Update product stock + immutable movement + Owner cost lot + weighted avg cost
          tx.update(prodSnap.ref, {
            stock: stockAfter,
            revision: prodRev + 1,
            updatedAt: FieldValue.serverTimestamp(),
          });

          tx.set(store.collection("inventory_movements").doc(), {
            productId: inLine.productId,
            sku: String(prodData.sku || poLine.sku || ""),
            productName: String(prodData.name || poLine.productName || inLine.productId),
            delta: inLine.receivedSaleableQty,
            reservationDelta: 0,
            stockBefore,
            stockAfter,
            reservedBefore: reserved,
            reservedAfter: reserved,
            reasonCode: "PURCHASE_RECEIPT",
            sourceRef: grnNumber,
            note: `GRN ${grnNumber} against ${poNumber} (Challan ${challanOrRefNumber})`,
            actorId: staff.uid,
            actorRole: staff.role,
            createdAt: FieldValue.serverTimestamp(),
          });

          tx.set(store.collection("inventory_cost_lots").doc(), {
            productId: inLine.productId,
            sku: String(prodData.sku || poLine.sku || ""),
            productName: String(prodData.name || poLine.productName || inLine.productId),
            supplierId,
            supplierName,
            poId,
            poNumber,
            grnId: idemDocId,
            grnNumber,
            receivedQty: inLine.receivedSaleableQty,
            remainingQty: inLine.receivedSaleableQty,
            damagedOrMissingQty: inLine.damagedOrMissingQty,
            unitCostExclGstPaise,
            gstRateBp,
            unitGstPaise: taxCalc.unitGstPaise,
            landedUnitCostPaise: taxCalc.landedUnitCostPaise,
            receivedDateIso,
            receivedAt: FieldValue.serverTimestamp(),
          });

          const pfSnap = prodFinSnapMap.get(inLine.productId);
          const existingWac = Number(pfSnap?.data()?.weightedAvgCostExclGstPaise || 0);
          const nextWac = computeWeightedAverageCostPaise({
            existingStockUnits: stockBefore,
            existingWeightedAvgPaise: existingWac,
            receivedUnits: inLine.receivedSaleableQty,
            newUnitCostExclGstPaise: unitCostExclGstPaise,
          });
          tx.set(
            store.collection("product_financials").doc(inLine.productId),
            {
              productId: inLine.productId,
              sku: String(prodData.sku || poLine.sku || ""),
              lastPurchaseCostExclGstPaise: unitCostExclGstPaise,
              weightedAvgCostExclGstPaise: nextWac,
              lastGstRateBp: gstRateBp,
              lastGrnId: idemDocId,
              lastGrnNumber: grnNumber,
              lastSupplierId: supplierId,
              updatedAt: FieldValue.serverTimestamp(),
            },
            { merge: true }
          );
        }
      }

      // Step 7: Link GRN & update PO status
      const totalSaleableUnits = grnOpLines.reduce(
        (sum, l) => sum + Number(l.receivedSaleableQty || 0),
        0
      );
      const totalDamagedUnits = grnOpLines.reduce(
        (sum, l) => sum + Number(l.damagedOrMissingQty || 0),
        0
      );
      const allReceived = updatedPoLines.every(
        (pl) => Number(pl.receivedQty || 0) >= Number(pl.orderedQty || 0)
      );
      const totalPoReceived = updatedPoLines.reduce(
        (sum, pl) => sum + Number(pl.receivedQty || 0),
        0
      );
      const nextPoStatus = allReceived ? "RECEIVED" : "PARTIALLY_RECEIVED";

      tx.set(grnRef, {
        grnNumber,
        poId,
        poNumber,
        supplierId,
        supplierName,
        challanOrRefNumber,
        receivedDateIso,
        lines: grnOpLines,
        totalSaleableUnits,
        totalDamagedUnits,
        notes,
        receivedBy: staff.uid,
        receivedByRole: staff.role,
        createdAt: FieldValue.serverTimestamp(),
      });

      tx.update(poRef, {
        lines: updatedPoLines,
        totalReceivedUnits: totalPoReceived,
        grnCount: Number(po.grnCount || 0) + 1,
        lastGrnId: idemDocId,
        status: nextPoStatus,
        revision: poRev + 1,
        updatedAt: FieldValue.serverTimestamp(),
      });

      writeAuditLogInTx(tx, store, {
        actorId: staff.uid,
        actorRole: staff.role,
        action: "GRN_RECORDED",
        resourceType: "goods_received_note",
        resourceId: idemDocId,
        metadata: `${grnNumber} (${poNumber}): +${totalSaleableUnits} saleable, ${totalDamagedUnits} damaged/missing`,
      });

      return {
        grnId: idemDocId,
        grnNumber,
        poStatus: nextPoStatus,
        idempotentReplay: false,
      };
    });

    return { ok: true, ...result };
  }
);

// --- 4. PURCHASE INVOICES (Owner-Only + Immutable Supplier Ledger Posting) ---

export const recordPurchaseInvoice = onCall(
  { region: REGION, enforceAppCheck: ENFORCE_APP_CHECK },
  async (request) => {
    const store = db();
    const staff = await verifyLiveStaffAccess(store, request, { ownerOnly: true });
    const data = (request.data || {}) as Record<string, unknown>;
    const supplierId = String(data.supplierId || "").trim();
    const supplierInvoiceNumber = String(data.supplierInvoiceNumber || "").trim().slice(0, 60);
    const invoiceDateIso = String(data.invoiceDateIso || "").trim().slice(0, 20);
    const dueDateIso = String(data.dueDateIso || "").trim().slice(0, 20);
    const poId = String(data.poId || "").trim();
    const grnIds = Array.isArray(data.grnIds) ? data.grnIds.map(String).slice(0, 20) : [];
    const attachmentStoragePaths = Array.isArray(data.attachmentStoragePaths)
      ? data.attachmentStoragePaths
          .map(String)
          .filter((p) => p.startsWith(`private_purchase_invoices/${supplierId}/`))
          .slice(0, 5)
      : [];
    const rawHsnLines = Array.isArray(data.hsnLines) ? data.hsnLines : [];

    if (!supplierId || supplierInvoiceNumber.length < 1 || !invoiceDateIso || rawHsnLines.length === 0) {
      throw new HttpsError(
        "invalid-argument",
        "supplierId, supplierInvoiceNumber, invoiceDateIso, and at least one HSN line are required."
      );
    }

    const normalizedInvNo = supplierInvoiceNumber.toUpperCase().replace(/[^A-Z0-9_-]/g, "_");
    const uniqueKeyId = `${supplierId}_${normalizedInvNo}`.slice(0, 120);

    const parsedHsnLines = rawHsnLines.map((item) => {
      const l = (item && typeof item === "object" ? item : {}) as Record<string, unknown>;
      const qty = Math.floor(Number(l.qty ?? 0));
      const unitRateExclGstPaise = Math.floor(Number(l.unitRateExclGstPaise ?? 0));
      const gstRateBp = Math.floor(Number(l.gstRateBp ?? 1800));
      const hsnCode = String(l.hsnCode || "").trim().slice(0, 12);
      if (qty < 1 || unitRateExclGstPaise < 1 || hsnCode.length < 2 || !VALID_GST_RATES_BP.has(gstRateBp)) {
        throw new HttpsError("invalid-argument", "Each HSN line requires hsnCode, qty >= 1, unitRateExclGstPaise >= 1, and valid GST slab.");
      }
      return {
        productId: String(l.productId || "").trim(),
        sku: String(l.sku || "").trim().slice(0, 40),
        description: String(l.description || "").trim().slice(0, 160),
        hsnCode,
        qty,
        unitRateExclGstPaise,
        gstRateBp,
      };
    });

    const invoiceId = `pinv_${randomUUID().replace(/-/g, "").slice(0, 12)}`;

    const result = await store.runTransaction(async (tx) => {
      const keyRef = store.collection("purchase_invoice_keys").doc(uniqueKeyId);
      const supRef = store.collection("suppliers").doc(supplierId);
      const finRef = store.collection("supplier_financials").doc(supplierId);
      const taxRef = store.collection("store_settings").doc("tax_profile");

      const [keySnap, supSnap, finSnap, taxSnap] = await Promise.all([
        tx.get(keyRef),
        tx.get(supRef),
        tx.get(finRef),
        tx.get(taxRef),
      ]);
      if (keySnap.exists) {
        throw new HttpsError(
          "already-exists",
          `Purchase invoice "${supplierInvoiceNumber}" is already recorded for this supplier.`
        );
      }
      if (!supSnap.exists) throw new HttpsError("not-found", "Supplier not found.");

      const sup = supSnap.data() || {};
      const sellerStateCode = String(taxSnap.data()?.sellerStateCode || "24");
      const supplierStateCode = String(sup.stateCode || "24");
      const isIntraState = sellerStateCode === supplierStateCode;

      let taxableTotalPaise = 0;
      let cgstTotalPaise = 0;
      let sgstTotalPaise = 0;
      let igstTotalPaise = 0;
      const computedLines = parsedHsnLines.map((l) => {
        const calc = computeExclusiveGstPurchaseLinePaise(
          l.qty,
          l.unitRateExclGstPaise,
          l.gstRateBp,
          isIntraState
        );
        taxableTotalPaise += calc.taxablePaise;
        cgstTotalPaise += calc.cgstPaise;
        sgstTotalPaise += calc.sgstPaise;
        igstTotalPaise += calc.igstPaise;
        return { ...l, ...calc };
      });
      const grandTotalPaise = taxableTotalPaise + cgstTotalPaise + sgstTotalPaise + igstTotalPaise;

      const finData = finSnap.data() || {};
      const balanceBeforePaise = Number(finData.outstandingPayablePaise || 0);
      const balanceAfterPaise = balanceBeforePaise + grandTotalPaise;
      const nextFinRev = Number(finData.revision || 0) + 1;

      tx.set(keyRef, {
        invoiceId,
        supplierId,
        supplierInvoiceNumber,
        createdAt: FieldValue.serverTimestamp(),
      });
      tx.set(store.collection("purchase_invoices").doc(invoiceId), {
        supplierId,
        supplierName: String(sup.name || supplierId),
        supplierGstin: String(sup.gstin || ""),
        supplierInvoiceNumber,
        invoiceDateIso,
        dueDateIso,
        poId,
        grnIds,
        attachmentStoragePaths,
        sellerStateCode,
        supplierStateCode,
        isIntraState,
        hsnLines: computedLines,
        taxableTotalPaise,
        cgstTotalPaise,
        sgstTotalPaise,
        igstTotalPaise,
        grandTotalPaise,
        paidAmountPaise: 0,
        outstandingAmountPaise: grandTotalPaise,
        paymentStatus: "UNPAID",
        revision: 1,
        createdBy: staff.uid,
        createdAt: FieldValue.serverTimestamp(),
        updatedAt: FieldValue.serverTimestamp(),
      });
      tx.set(store.collection("supplier_ledger_entries").doc(), {
        supplierId,
        entryType: "PURCHASE_INVOICE",
        direction: "CREDIT_PAYABLE",
        referenceId: invoiceId,
        referenceNumber: supplierInvoiceNumber,
        dueDateIso,
        amountPaise: grandTotalPaise,
        balanceBeforePaise,
        balanceAfterPaise,
        note: `Purchase invoice ${supplierInvoiceNumber}`,
        actorId: staff.uid,
        actorRole: staff.role,
        createdAt: FieldValue.serverTimestamp(),
      });
      tx.set(
        finRef,
        {
          supplierId,
          openingBalancePaise: Number(finData.openingBalancePaise || 0),
          totalInvoicedPaise: Number(finData.totalInvoicedPaise || 0) + grandTotalPaise,
          totalPaidPaise: Number(finData.totalPaidPaise || 0),
          outstandingPayablePaise: balanceAfterPaise,
          revision: nextFinRev,
          updatedAt: FieldValue.serverTimestamp(),
        },
        { merge: true }
      );
      writeAuditLogInTx(tx, store, {
        actorId: staff.uid,
        actorRole: staff.role,
        action: "PURCHASE_INVOICE_RECORDED",
        resourceType: "purchase_invoice",
        resourceId: invoiceId,
        metadata: `${supplierInvoiceNumber} (${String(sup.name || supplierId)})`,
      });

      return { grandTotalPaise, balanceAfterPaise };
    });

    return { ok: true, invoiceId, ...result };
  }
);

// --- 5. SUPPLIER PAYMENTS (Owner-Only + Atomic Invoice Allocation & Reconciliation) ---

export const recordSupplierPayment = onCall(
  { region: REGION, enforceAppCheck: ENFORCE_APP_CHECK },
  async (request) => {
    const store = db();
    const staff = await verifyLiveStaffAccess(store, request, { ownerOnly: true });
    const data = (request.data || {}) as Record<string, unknown>;
    const supplierId = String(data.supplierId || "").trim();
    const amountPaise = Math.floor(Number(data.amountPaise ?? 0));
    const paymentDateIso = String(data.paymentDateIso || new Date().toISOString().slice(0, 10))
      .trim()
      .slice(0, 20);
    const paymentMode = String(data.paymentMode || "BANK_TRANSFER_NEFT_RTGS").trim().toUpperCase();
    const referenceNumber = String(data.referenceNumber || "").trim().slice(0, 80);
    const note = String(data.note || "").trim().slice(0, 300);
    const idemDocId = sanitizeIdempotencyDocId("spay", supplierId, data.idempotencyKey);
    const rawAllocations = Array.isArray(data.allocations) ? data.allocations : [];

    if (!supplierId || !idemDocId || amountPaise < 1 || !VALID_PAYMENT_MODES.has(paymentMode)) {
      throw new HttpsError(
        "invalid-argument",
        "supplierId, idempotencyKey, positive amountPaise, and valid paymentMode are required."
      );
    }

    const requestedAllocations = rawAllocations.map((a) => {
      const obj = (a && typeof a === "object" ? a : {}) as Record<string, unknown>;
      return {
        purchaseInvoiceId: String(obj.purchaseInvoiceId || "").trim(),
        allocatedPaise: Math.floor(Number(obj.allocatedPaise ?? 0)),
      };
    });

    const result = await store.runTransaction(async (tx) => {
      const payRef = store.collection("supplier_payments").doc(idemDocId);
      const supRef = store.collection("suppliers").doc(supplierId);
      const finRef = store.collection("supplier_financials").doc(supplierId);

      const invRefs = requestedAllocations.map((a) =>
        store.collection("purchase_invoices").doc(a.purchaseInvoiceId)
      );

      const [existingPaySnap, supSnap, finSnap, ...invSnaps] = await Promise.all([
        tx.get(payRef),
        tx.get(supRef),
        tx.get(finRef),
        ...invRefs.map((r) => tx.get(r)),
      ]);

      if (existingPaySnap.exists) {
        return {
          paymentId: idemDocId,
          balanceAfterPaise: Number(finSnap.data()?.outstandingPayablePaise || 0),
          idempotentReplay: true,
        };
      }
      if (!supSnap.exists) throw new HttpsError("not-found", "Supplier not found.");

      const openInvoices = invSnaps
        .filter((s) => s.exists && String(s.data()?.supplierId || "") === supplierId)
        .map((s) => ({
          id: s.id,
          outstandingAmountPaise: Number(s.data()?.outstandingAmountPaise || 0),
        }));

      const allocationResult = computeSupplierPaymentAllocations({
        paymentAmountPaise: amountPaise,
        openInvoices,
        requestedAllocations,
      });

      const invSnapMap = new Map(invSnaps.map((s) => [s.id, s]));
      for (const upd of allocationResult.updatedInvoices) {
        const snap = invSnapMap.get(upd.purchaseInvoiceId);
        if (!snap?.exists) continue;
        const inv = snap.data() || {};
        tx.update(snap.ref, {
          paidAmountPaise: Number(inv.paidAmountPaise || 0) + upd.paidDeltaPaise,
          outstandingAmountPaise: upd.newOutstandingPaise,
          paymentStatus: upd.newPaymentStatus,
          revision: Number(inv.revision || 0) + 1,
          updatedAt: FieldValue.serverTimestamp(),
        });
      }

      const finData = finSnap.data() || {};
      const balanceBeforePaise = Number(finData.outstandingPayablePaise || 0);
      const balanceAfterPaise = balanceBeforePaise - amountPaise;

      tx.set(payRef, {
        supplierId,
        supplierName: String(supSnap.data()?.name || supplierId),
        amountPaise,
        paymentDateIso,
        paymentMode,
        referenceNumber,
        note,
        allocations: requestedAllocations,
        totalAllocatedPaise: allocationResult.totalAllocatedPaise,
        unallocatedAdvancePaise: allocationResult.unallocatedAdvancePaise,
        createdBy: staff.uid,
        createdAt: FieldValue.serverTimestamp(),
      });
      tx.set(store.collection("supplier_ledger_entries").doc(), {
        supplierId,
        entryType: "SUPPLIER_PAYMENT",
        direction: "DEBIT_REDUCTION",
        referenceId: idemDocId,
        referenceNumber: referenceNumber || paymentMode,
        amountPaise,
        balanceBeforePaise,
        balanceAfterPaise,
        note: note || `Payment via ${paymentMode}`,
        actorId: staff.uid,
        actorRole: staff.role,
        createdAt: FieldValue.serverTimestamp(),
      });
      tx.set(
        finRef,
        {
          supplierId,
          openingBalancePaise: Number(finData.openingBalancePaise || 0),
          totalInvoicedPaise: Number(finData.totalInvoicedPaise || 0),
          totalPaidPaise: Number(finData.totalPaidPaise || 0) + amountPaise,
          outstandingPayablePaise: balanceAfterPaise,
          lastPaymentAt: FieldValue.serverTimestamp(),
          revision: Number(finData.revision || 0) + 1,
          updatedAt: FieldValue.serverTimestamp(),
        },
        { merge: true }
      );
      writeAuditLogInTx(tx, store, {
        actorId: staff.uid,
        actorRole: staff.role,
        action: "SUPPLIER_PAYMENT_RECORDED",
        resourceType: "supplier_payment",
        resourceId: idemDocId,
        metadata: `${paymentMode} ${referenceNumber ? `[${referenceNumber}]` : ""}`,
      });

      return {
        paymentId: idemDocId,
        balanceAfterPaise,
        idempotentReplay: false,
      };
    });

    return { ok: true, ...result };
  }
);
