import { randomUUID } from "node:crypto";
import { FieldValue, getFirestore } from "firebase-admin/firestore";
import { HttpsError, onCall } from "firebase-functions/v2/https";
import { verifyLiveStaffAccess, writeAuditLogInTx } from "./adminAuthAndAudit";
import { sanitizeIdempotencyDocId } from "./adminOperations";
import { validateOptionalGstinAndState } from "./purchasingOperations";

const DATABASE_ID = process.env.FIRESTORE_DATABASE_ID || "(default)";
const REGION = "asia-south1";
const ENFORCE_APP_CHECK = process.env.ENFORCE_APP_CHECK === "true";

function db() {
  return DATABASE_ID === "(default)" ? getFirestore() : getFirestore(DATABASE_ID);
}

// --- PURE UNIT-TESTABLE HELPERS ---

export type QuoteWorkflowStage =
  | "REQUESTED"
  | "UNDER_REVIEW"
  | "QUOTED"
  | "ACCEPTED"
  | "REJECTED"
  | "EXPIRED";

export function mapQuoteStageToAndroidStatus(stage: QuoteWorkflowStage): string {
  switch (stage) {
    case "REQUESTED":
      return "Pending follow-up";
    case "UNDER_REVIEW":
      return "Contacted";
    case "QUOTED":
      return "Quote Sent";
    case "ACCEPTED":
      return "Accepted";
    case "REJECTED":
    case "EXPIRED":
      return "Closed";
  }
}

export function deriveQuoteWorkflowStage(
  status: string,
  explicitStage?: unknown,
  validUntilIso?: unknown,
  nowIso: string = new Date().toISOString().slice(0, 10)
): QuoteWorkflowStage {
  const validStages = new Set<string>([
    "REQUESTED",
    "UNDER_REVIEW",
    "QUOTED",
    "ACCEPTED",
    "REJECTED",
    "EXPIRED",
  ]);
  let stage: QuoteWorkflowStage;
  const exp = String(explicitStage || "").trim().toUpperCase();
  if (validStages.has(exp)) {
    stage = exp as QuoteWorkflowStage;
  } else {
    switch (status) {
      case "Contacted":
        stage = "UNDER_REVIEW";
        break;
      case "Quote Sent":
      case "Quoted":
        stage = "QUOTED";
        break;
      case "Accepted":
        stage = "ACCEPTED";
        break;
      case "Closed":
        stage = "REJECTED";
        break;
      default:
        stage = "REQUESTED";
    }
  }
  const validUntil = String(validUntilIso || "").trim().slice(0, 10);
  if (stage === "QUOTED" && /^\d{4}-\d{2}-\d{2}$/.test(validUntil) && validUntil < nowIso) {
    return "EXPIRED";
  }
  return stage;
}

export type CustomerLedgerEntryType =
  | "OPENING_BALANCE"
  | "CREDIT_SALE"
  | "PAYMENT_RECEIVED"
  | "PARTIAL_PAYMENT"
  | "DEBIT_ADJUSTMENT"
  | "CREDIT_ADJUSTMENT"
  | "REFUND";

export const VALID_CUSTOMER_LEDGER_TYPES = new Set<CustomerLedgerEntryType>([
  "OPENING_BALANCE",
  "CREDIT_SALE",
  "PAYMENT_RECEIVED",
  "PARTIAL_PAYMENT",
  "DEBIT_ADJUSTMENT",
  "CREDIT_ADJUSTMENT",
  "REFUND",
]);

export function computeCustomerLedgerTransition(params: {
  currentBalancePaise: number;
  creditLimitPaise: number;
  entryType: CustomerLedgerEntryType;
  amountPaise: number;
  refundMode?: "CREDIT_TO_ACCOUNT" | "PAYOUT_REFUND";
  overrideCreditLimit?: boolean;
}): {
  direction: "DEBIT_RECEIVABLE" | "CREDIT_SETTLEMENT";
  signedDeltaPaise: number;
  balanceAfterPaise: number;
} {
  const { currentBalancePaise, creditLimitPaise, entryType, amountPaise, refundMode, overrideCreditLimit } =
    params;
  if (!Number.isInteger(amountPaise) || amountPaise < 1) {
    throw new HttpsError("invalid-argument", "Ledger amount must be a positive integer (paise).");
  }
  let direction: "DEBIT_RECEIVABLE" | "CREDIT_SETTLEMENT";
  if (
    entryType === "OPENING_BALANCE" ||
    entryType === "CREDIT_SALE" ||
    entryType === "DEBIT_ADJUSTMENT"
  ) {
    direction = "DEBIT_RECEIVABLE";
  } else if (entryType === "REFUND" && refundMode === "PAYOUT_REFUND") {
    direction = "DEBIT_RECEIVABLE";
  } else {
    direction = "CREDIT_SETTLEMENT";
  }

  const signedDeltaPaise = direction === "DEBIT_RECEIVABLE" ? amountPaise : -amountPaise;
  const balanceAfterPaise = currentBalancePaise + signedDeltaPaise;

  if (
    entryType === "CREDIT_SALE" &&
    creditLimitPaise > 0 &&
    balanceAfterPaise > creditLimitPaise &&
    overrideCreditLimit !== true
  ) {
    throw new HttpsError(
      "failed-precondition",
      "Credit sale exceeds customer credit limit. Owner override is required."
    );
  }

  return { direction, signedDeltaPaise, balanceAfterPaise };
}

// --- 1. CUSTOMER PROFILE UPSERT (Operational B2C/B2B Directory) ---

export const upsertCustomerProfile = onCall(
  { region: REGION, enforceAppCheck: ENFORCE_APP_CHECK },
  async (request) => {
    const store = db();
    const staff = await verifyLiveStaffAccess(store, request, {
      anyOfPermissions: ["CUSTOMERS_MANAGE"],
    });
    const data = (request.data || {}) as Record<string, unknown>;
    const isNewCustomer = data.isNewCustomer === true;
    const linkedUserId = String(data.linkedUserId || "").trim().slice(0, 128);
    const customerId =
      String(data.customerId || "").trim() ||
      linkedUserId ||
      `cust_${randomUUID().replace(/-/g, "").slice(0, 12)}`;
    const customerType = String(data.customerType || "B2C").trim().toUpperCase() === "B2B"
      ? "B2B"
      : "B2C";
    const name = String(data.name || "").trim().slice(0, 120);
    const phone = String(data.phone || "").trim().slice(0, 25);
    const status = String(data.status || "ACTIVE").trim().toUpperCase() === "INACTIVE"
      ? "INACTIVE"
      : "ACTIVE";

    if (name.length < 2 || phone.length < 6) {
      throw new HttpsError("invalid-argument", "Valid customer name and phone are required.");
    }

    const { gstin, stateCode } = validateOptionalGstinAndState(
      String(data.gstin || ""),
      String(data.stateCode || "24")
    );
    const creditLimitPaise = Math.max(0, Math.floor(Number(data.creditLimitPaise ?? 0)));
    const openingBalancePaise = Math.max(0, Math.floor(Number(data.openingBalancePaise ?? 0)));

    if ((creditLimitPaise > 0 || openingBalancePaise > 0) && staff.role !== "OWNER") {
      throw new HttpsError(
        "permission-denied",
        "Only the Owner can configure customer credit limits or opening balances."
      );
    }

    const payload = {
      linkedUserId,
      customerType,
      name,
      businessName: String(data.businessName || "").trim().slice(0, 160),
      gstin,
      contactPerson: String(data.contactPerson || "").trim().slice(0, 100),
      phone,
      email: String(data.email || "").trim().toLowerCase().slice(0, 160),
      billingAddress: String(data.billingAddress || "").trim().slice(0, 260),
      shippingAddress: String(data.shippingAddress || "").trim().slice(0, 260),
      city: String(data.city || "").trim().slice(0, 80),
      state: String(data.state || "Gujarat").trim().slice(0, 60),
      stateCode,
      pincode: String(data.pincode || "").trim().slice(0, 12),
      creditTermsDays: Math.max(0, Math.min(365, Math.floor(Number(data.creditTermsDays ?? 0)))),
      creditTermsLabel: String(data.creditTermsLabel || "Immediate").trim().slice(0, 40),
      status,
      notes: String(data.notes || "").trim().slice(0, 500),
      updatedAt: FieldValue.serverTimestamp(),
    };

    const revision = await store.runTransaction(async (tx) => {
      const custRef = store.collection("customers").doc(customerId);
      const finRef = store.collection("customer_financials").doc(customerId);
      if (isNewCustomer) {
        tx.set(custRef, {
          ...payload,
          revision: 1,
          createdAt: FieldValue.serverTimestamp(),
        });
        tx.set(finRef, {
          customerId,
          creditLimitPaise,
          openingBalancePaise,
          totalCreditSalesPaise: 0,
          totalPaymentsReceivedPaise: 0,
          totalAdjustmentsNetPaise: 0,
          outstandingBalancePaise: openingBalancePaise,
          revision: 1,
          updatedAt: FieldValue.serverTimestamp(),
        });
        if (openingBalancePaise > 0) {
          tx.set(store.collection("customer_ledger_entries").doc(), {
            customerId,
            entryType: "OPENING_BALANCE",
            direction: "DEBIT_RECEIVABLE",
            referenceType: "OPENING",
            referenceNumber: "OPENING",
            amountPaise: openingBalancePaise,
            balanceBeforePaise: 0,
            balanceAfterPaise: openingBalancePaise,
            note: "Initial customer opening balance",
            actorId: staff.uid,
            actorRole: staff.role,
            createdAt: FieldValue.serverTimestamp(),
          });
        }
        writeAuditLogInTx(tx, store, {
          actorId: staff.uid,
          actorRole: staff.role,
          action: "CUSTOMER_CREATED",
          resourceType: "customer",
          resourceId: customerId,
          metadata: `Created ${customerType} customer ${name}`,
        });
        return 1;
      }

      const snap = await tx.get(custRef);
      if (!snap.exists) {
        throw new HttpsError("not-found", "Customer profile not found.");
      }
      const curRev = Number(snap.data()?.revision || 0);
      const expectedRev = Math.floor(Number(data.expectedRevision ?? curRev));
      if (curRev !== expectedRev) {
        throw new HttpsError("aborted", "Customer was modified concurrently. Refresh and retry.");
      }
      tx.update(custRef, { ...payload, revision: curRev + 1 });
      writeAuditLogInTx(tx, store, {
        actorId: staff.uid,
        actorRole: staff.role,
        action: "CUSTOMER_UPDATED",
        resourceType: "customer",
        resourceId: customerId,
        metadata: `Updated ${customerType} customer ${name} (${status})`,
      });
      return curRev + 1;
    });

    return { ok: true, customerId, revision };
  }
);

// --- 2. UPDATE CUSTOMER CREDIT POLICY (Owner-Only) ---

export const updateCustomerCreditPolicy = onCall(
  { region: REGION, enforceAppCheck: ENFORCE_APP_CHECK },
  async (request) => {
    const store = db();
    const staff = await verifyLiveStaffAccess(store, request, { ownerOnly: true });
    const data = (request.data || {}) as Record<string, unknown>;
    const customerId = String(data.customerId || "").trim();
    const creditLimitPaise = Math.max(0, Math.floor(Number(data.creditLimitPaise ?? 0)));
    if (!customerId) {
      throw new HttpsError("invalid-argument", "customerId is required.");
    }

    await store.runTransaction(async (tx) => {
      const custRef = store.collection("customers").doc(customerId);
      const finRef = store.collection("customer_financials").doc(customerId);
      const [custSnap, finSnap] = await Promise.all([tx.get(custRef), tx.get(finRef)]);
      if (!custSnap.exists) throw new HttpsError("not-found", "Customer profile not found.");

      const finData = finSnap.data() || {};
      tx.set(
        finRef,
        {
          customerId,
          creditLimitPaise,
          openingBalancePaise: Number(finData.openingBalancePaise || 0),
          totalCreditSalesPaise: Number(finData.totalCreditSalesPaise || 0),
          totalPaymentsReceivedPaise: Number(finData.totalPaymentsReceivedPaise || 0),
          totalAdjustmentsNetPaise: Number(finData.totalAdjustmentsNetPaise || 0),
          outstandingBalancePaise: Number(finData.outstandingBalancePaise || 0),
          revision: Number(finData.revision || 0) + 1,
          updatedAt: FieldValue.serverTimestamp(),
        },
        { merge: true }
      );
      if (data.creditTermsDays !== undefined) {
        tx.update(custRef, {
          creditTermsDays: Math.max(0, Math.min(365, Math.floor(Number(data.creditTermsDays)))),
          creditTermsLabel: String(data.creditTermsLabel || "Immediate").trim().slice(0, 40),
          updatedAt: FieldValue.serverTimestamp(),
        });
      }
      writeAuditLogInTx(tx, store, {
        actorId: staff.uid,
        actorRole: staff.role,
        action: "CUSTOMER_CREDIT_POLICY_UPDATED",
        resourceType: "customer",
        resourceId: customerId,
        metadata: `Credit limit set to ${creditLimitPaise} paise`,
      });
    });

    return { ok: true };
  }
);

// --- 3. RECORD IMMUTABLE CUSTOMER LEDGER ENTRY (Owner-Only) ---

export const recordCustomerLedgerEntry = onCall(
  { region: REGION, enforceAppCheck: ENFORCE_APP_CHECK },
  async (request) => {
    const store = db();
    const staff = await verifyLiveStaffAccess(store, request, { ownerOnly: true });
    const data = (request.data || {}) as Record<string, unknown>;
    const customerId = String(data.customerId || "").trim();
    const entryType = String(data.entryType || "").trim().toUpperCase() as CustomerLedgerEntryType;
    const amountPaise = Math.floor(Number(data.amountPaise ?? 0));
    const note = String(data.note || "").trim().slice(0, 300);
    const refundMode =
      String(data.refundMode || "CREDIT_TO_ACCOUNT").trim().toUpperCase() === "PAYOUT_REFUND"
        ? "PAYOUT_REFUND"
        : "CREDIT_TO_ACCOUNT";
    const overrideCreditLimit = data.overrideCreditLimit === true;
    const idemDocId = sanitizeIdempotencyDocId("cled", customerId, data.idempotencyKey);

    if (
      !customerId ||
      !idemDocId ||
      !VALID_CUSTOMER_LEDGER_TYPES.has(entryType) ||
      amountPaise < 1 ||
      note.length < 2
    ) {
      throw new HttpsError(
        "invalid-argument",
        "customerId, valid entryType, positive amountPaise, note, and idempotencyKey are required."
      );
    }

    const result = await store.runTransaction(async (tx) => {
      const entryRef = store.collection("customer_ledger_entries").doc(idemDocId);
      const custRef = store.collection("customers").doc(customerId);
      const finRef = store.collection("customer_financials").doc(customerId);

      const [existingEntry, custSnap, finSnap] = await Promise.all([
        tx.get(entryRef),
        tx.get(custRef),
        tx.get(finRef),
      ]);
      if (existingEntry.exists) {
        return {
          entryId: idemDocId,
          balanceAfterPaise: Number(existingEntry.data()?.balanceAfterPaise || 0),
          idempotentReplay: true,
        };
      }
      if (!custSnap.exists) throw new HttpsError("not-found", "Customer not found.");

      const finData = finSnap.data() || {};
      const currentBalancePaise = Number(finData.outstandingBalancePaise || 0);
      const creditLimitPaise = Number(finData.creditLimitPaise || 0);

      const transition = computeCustomerLedgerTransition({
        currentBalancePaise,
        creditLimitPaise,
        entryType,
        amountPaise,
        refundMode,
        overrideCreditLimit,
      });

      const isCreditSale = entryType === "CREDIT_SALE";
      const isPayment = entryType === "PAYMENT_RECEIVED" || entryType === "PARTIAL_PAYMENT";
      const isAdjustment =
        entryType === "DEBIT_ADJUSTMENT" ||
        entryType === "CREDIT_ADJUSTMENT" ||
        entryType === "REFUND";

      tx.set(entryRef, {
        customerId,
        entryType,
        direction: transition.direction,
        referenceType: String(data.referenceType || "").trim().slice(0, 40),
        referenceId: String(data.referenceId || "").trim().slice(0, 128),
        referenceNumber: String(data.referenceNumber || "").trim().slice(0, 80),
        paymentMode: String(data.paymentMode || "").trim().slice(0, 40),
        reversalOfEntryId: String(data.reversalOfEntryId || "").trim().slice(0, 128),
        amountPaise,
        balanceBeforePaise: currentBalancePaise,
        balanceAfterPaise: transition.balanceAfterPaise,
        note,
        actorId: staff.uid,
        actorRole: staff.role,
        createdAt: FieldValue.serverTimestamp(),
      });
      tx.set(
        finRef,
        {
          customerId,
          creditLimitPaise,
          openingBalancePaise: Number(finData.openingBalancePaise || 0),
          totalCreditSalesPaise:
            Number(finData.totalCreditSalesPaise || 0) + (isCreditSale ? amountPaise : 0),
          totalPaymentsReceivedPaise:
            Number(finData.totalPaymentsReceivedPaise || 0) + (isPayment ? amountPaise : 0),
          totalAdjustmentsNetPaise:
            Number(finData.totalAdjustmentsNetPaise || 0) +
            (isAdjustment ? transition.signedDeltaPaise : 0),
          outstandingBalancePaise: transition.balanceAfterPaise,
          lastEntryAt: FieldValue.serverTimestamp(),
          revision: Number(finData.revision || 0) + 1,
          updatedAt: FieldValue.serverTimestamp(),
        },
        { merge: true }
      );
      writeAuditLogInTx(tx, store, {
        actorId: staff.uid,
        actorRole: staff.role,
        action: "CUSTOMER_LEDGER_ENTRY_POSTED",
        resourceType: "customer",
        resourceId: customerId,
        metadata: `${entryType} (${transition.direction}): ${note}`,
      });

      return {
        entryId: idemDocId,
        balanceAfterPaise: transition.balanceAfterPaise,
        idempotentReplay: false,
      };
    });

    return { ok: true, ...result };
  }
);

// --- 4. CREATE STAFF B2B QUOTE ---

export const createStaffQuote = onCall(
  { region: REGION, enforceAppCheck: ENFORCE_APP_CHECK },
  async (request) => {
    const store = db();
    const staff = await verifyLiveStaffAccess(store, request, {
      anyOfPermissions: ["QUOTES_MANAGE"],
    });
    const data = (request.data || {}) as Record<string, unknown>;
    const productId = String(data.productId || "").trim();
    const productName = String(data.productName || "").trim().slice(0, 120);
    const customerName = String(data.customerName || "").trim().slice(0, 100);
    const phone = String(data.phone || "").trim().slice(0, 25);
    const email = String(data.email || "b2b@mbinfoware.in").trim().toLowerCase().slice(0, 160);
    const quantity = Math.floor(Number(data.quantity ?? 1));
    const quotedUnitPrice =
      data.quotedUnitPrice !== undefined && data.quotedUnitPrice !== null
        ? Math.round(Number(data.quotedUnitPrice))
        : null;

    if (!productId || !productName || !customerName || phone.length < 6 || quantity < 1 || quantity > 5000) {
      throw new HttpsError(
        "invalid-argument",
        "productId, productName, customerName, phone, and quantity (1..5000) are required."
      );
    }

    const quoteId = `qt_${randomUUID().replace(/-/g, "").slice(0, 12)}`;
    const workflowStage: QuoteWorkflowStage = quotedUnitPrice ? "QUOTED" : "REQUESTED";
    const status = mapQuoteStageToAndroidStatus(workflowStage);

    await store.runTransaction(async (tx) => {
      const ref = store.collection("quotes").doc(quoteId);
      tx.set(ref, {
        userId: String(data.linkedUserId || `b2b_${staff.uid.slice(0, 12)}`).trim(),
        productId,
        productName,
        customerName,
        email,
        phone,
        quantity,
        notes: String(data.notes || "").trim().slice(0, 800),
        requestedSpecs: String(data.requestedSpecs || "").trim().slice(0, 800),
        status,
        workflowStage,
        ...(quotedUnitPrice ? { quotedUnitPrice } : {}),
        adminNote: String(data.adminNote || "").trim().slice(0, 800),
        validUntil: String(data.validUntil || "").trim().slice(0, 40),
        followUpAtIso: String(data.followUpAtIso || "").trim().slice(0, 40),
        revision: 1,
        createdAt: FieldValue.serverTimestamp(),
        updatedAt: FieldValue.serverTimestamp(),
      });
      tx.set(ref.collection("revisions").doc("rev_1"), {
        revision: 1,
        workflowStage,
        status,
        quantity,
        quotedUnitPrice,
        validUntil: String(data.validUntil || "").trim().slice(0, 40),
        followUpAtIso: String(data.followUpAtIso || "").trim().slice(0, 40),
        adminNote: String(data.adminNote || "").trim().slice(0, 800),
        actorId: staff.uid,
        actorRole: staff.role,
        createdAt: FieldValue.serverTimestamp(),
      });
      writeAuditLogInTx(tx, store, {
        actorId: staff.uid,
        actorRole: staff.role,
        action: "QUOTE_CREATED",
        resourceType: "quote",
        resourceId: quoteId,
        metadata: `Created B2B quote for ${customerName} (${productName} x${quantity})`,
      });
    });

    return { ok: true, quoteId, status, workflowStage };
  }
);
