import { randomUUID } from "node:crypto";
import { FieldValue, getFirestore, Timestamp } from "firebase-admin/firestore";
import { getStorage } from "firebase-admin/storage";
import { HttpsError, onCall } from "firebase-functions/v2/https";
import { verifyLiveStaffAccess, writeAuditLogInTx } from "./adminAuthAndAudit";
import { build4x6ShippingLabelPdfBuffer } from "./pdfLabelGenerator";

const DATABASE_ID = process.env.FIRESTORE_DATABASE_ID || "(default)";
const REGION = "asia-south1";
const ENFORCE_APP_CHECK = process.env.ENFORCE_APP_CHECK === "true";
const GSTIN_REGEX = /^[0-9]{2}[A-Z]{5}[0-9]{4}[A-Z][1-9A-Z]Z[0-9A-Z]$/;
const PINCODE_REGEX = /^[1-9][0-9]{5}$/;
const DEFAULT_ALLOWED_PINCODES = ["363001", "363002", "363020", "363030", "363035"];
const VALID_GST_RATES_BP = new Set([0, 500, 1200, 1800, 2800]);
const VALID_CATEGORIES = new Set(["Printers", "Accessories", "Toner & Ink"]);

function db() {
  return DATABASE_ID === "(default)" ? getFirestore() : getFirestore(DATABASE_ID);
}

// --- Pure Helpers (exported for unit tests) ---

export function getIndianFinancialYearCode(nowMs: number = Date.now()): {
  fyLabel: string;
  counterDocId: string;
} {
  const istOffsetMs = 5.5 * 60 * 60 * 1000;
  const istDate = new Date(nowMs + istOffsetMs);
  const year = istDate.getUTCFullYear();
  const month = istDate.getUTCMonth() + 1; // 1..12
  const startYear = month >= 4 ? year : year - 1;
  const endShort = String(startYear + 1).slice(-2);
  return {
    fyLabel: `${String(startYear).slice(-2)}-${endShort}`,
    counterDocId: `gst_invoices_${String(startYear).slice(-2)}${endShort}`,
  };
}

export function computeGstLinePaise(
  unitPriceInr: number,
  quantity: number,
  gstRateBp: number,
  isIntraState: boolean
): {
  grossPaise: number;
  taxablePaise: number;
  cgstPaise: number;
  sgstPaise: number;
  igstPaise: number;
} {
  const safeRateBp = VALID_GST_RATES_BP.has(gstRateBp) ? gstRateBp : 1800;
  const grossPaise = Math.round(unitPriceInr * quantity * 100);
  const taxablePaise = Math.round((grossPaise * 10000) / (10000 + safeRateBp));
  const totalTaxPaise = grossPaise - taxablePaise;
  if (isIntraState) {
    const cgstPaise = Math.floor(totalTaxPaise / 2);
    const sgstPaise = totalTaxPaise - cgstPaise;
    return { grossPaise, taxablePaise, cgstPaise, sgstPaise, igstPaise: 0 };
  }
  return { grossPaise, taxablePaise, cgstPaise: 0, sgstPaise: 0, igstPaise: totalTaxPaise };
}

function normalizeStageInput(raw: string): string {
  const upper = raw.trim().toUpperCase();
  const map: Record<string, string> = {
    PLACED: "PLACED",
    CONFIRMED: "CONFIRMED",
    PROCESSING: "PACKING",
    PACKING: "PACKING",
    PACKED: "PACKED",
    SHIPPED: "SHIPPED",
    DELIVERED: "DELIVERED",
    CANCELLED: "CANCELLED",
  };
  return map[upper] || "";
}

function stageToLegacyStatus(stage: string): string {
  switch (stage) {
    case "PLACED":
      return "Placed";
    case "CONFIRMED":
    case "PACKING":
    case "PACKED":
      return "Processing";
    case "SHIPPED":
      return "Shipped";
    case "DELIVERED":
      return "Delivered";
    case "CANCELLED":
      return "Cancelled";
    default:
      return "Placed";
  }
}

const VALID_STAGE_TRANSITIONS: Record<string, string[]> = {
  PLACED: ["CONFIRMED", "PACKING", "CANCELLED"],
  CONFIRMED: ["PACKING", "PACKED", "CANCELLED"],
  PACKING: ["PACKED", "SHIPPED", "CANCELLED"],
  PACKED: ["SHIPPED", "CANCELLED"],
  SHIPPED: ["DELIVERED"],
  DELIVERED: [],
  CANCELLED: [],
};

const VALID_SHIPMENT_TRANSITIONS: Record<string, string[]> = {
  BOOKED: ["DISPATCHED", "OUT_FOR_DELIVERY", "CANCELLED"],
  DISPATCHED: ["IN_TRANSIT", "OUT_FOR_DELIVERY", "DELIVERED", "DELIVERY_FAILED_NDR"],
  IN_TRANSIT: ["OUT_FOR_DELIVERY", "DELIVERED", "DELIVERY_FAILED_NDR"],
  OUT_FOR_DELIVERY: ["DELIVERED", "DELIVERY_FAILED_NDR"],
  DELIVERY_FAILED_NDR: ["REATTEMPT_SCHEDULED", "RTO_INITIATED"],
  REATTEMPT_SCHEDULED: ["DELIVERED", "DELIVERY_FAILED_NDR"],
  RTO_INITIATED: ["RTO_IN_TRANSIT", "RTO_DELIVERED_TO_STORE"],
  RTO_IN_TRANSIT: ["RTO_DELIVERED_TO_STORE"],
  DELIVERED: [],
  RTO_DELIVERED_TO_STORE: [],
  CANCELLED: [],
};

function buildSearchTokens(name: string, brand: string, sku: string, category: string): string[] {
  const tokens = new Set<string>();
  const words = `${name} ${brand} ${sku} ${category}`
    .toLowerCase()
    .split(/[^a-z0-9]+/)
    .filter((w) => w.length >= 2);
  for (const w of words) {
    tokens.add(w);
    if (w.length >= 3) tokens.add(w.slice(0, 3));
    if (tokens.size >= 30) break;
  }
  return Array.from(tokens).slice(0, 30);
}

// --- 1. ORDER STATE TRANSITION (Optimistic Concurrency + Atomic Restock) ---

export const transitionOrderState = onCall(
  { region: REGION, enforceAppCheck: ENFORCE_APP_CHECK },
  async (request) => {
    const store = db();
    const staff = await verifyLiveStaffAccess(store, request, {
      anyOfPermissions: ["ORDERS_MANAGE"],
    });
    const data = (request.data || {}) as Record<string, unknown>;
    const orderId = String(data.orderId || "").trim();
    const targetStage = normalizeStageInput(String(data.targetStage || ""));
    const expectedRevision = Math.floor(Number(data.expectedRevision ?? 0));
    const reason = String(data.reason || "").trim().slice(0, 240);
    const confirmCancel = data.confirmCancel === true;
    const idempotencyKey = String(data.idempotencyKey || "").trim().slice(0, 64);

    if (!orderId || !targetStage) {
      throw new HttpsError("invalid-argument", "Valid orderId and targetStage are required.");
    }

    await store.runTransaction(async (tx) => {
      const orderRef = store.collection("orders").doc(orderId);
      const orderSnap = await tx.get(orderRef);
      if (!orderSnap.exists) {
        throw new HttpsError("not-found", "Order not found.");
      }
      const order = orderSnap.data() || {};
      if (idempotencyKey && order.lastIdempotencyKey === idempotencyKey) {
        return;
      }
      const curRev = Number(order.revision || 0);
      if (curRev !== expectedRevision) {
        throw new HttpsError(
          "aborted",
          `Order conflict: expected revision ${expectedRevision}, but server is at revision ${curRev}. Refresh and retry.`
        );
      }

      const currentStage =
        String(order.fulfillmentStage || "").trim().toUpperCase() ||
        normalizeStageInput(String(order.status || "Placed"));

      const allowedNext = VALID_STAGE_TRANSITIONS[currentStage] || [];
      if (!allowedNext.includes(targetStage)) {
        throw new HttpsError(
          "failed-precondition",
          `Cannot transition order from ${currentStage} to ${targetStage}.`
        );
      }
      if (targetStage === "CANCELLED" && currentStage !== "PLACED" && !confirmCancel) {
        throw new HttpsError(
          "failed-precondition",
          "Cancelling a confirmed or packed order requires explicit confirmation."
        );
      }

      if (targetStage === "CANCELLED") {
        const itemsSnap = await tx.get(orderRef.collection("items"));
        for (const itemDoc of itemsSnap.docs) {
          const item = itemDoc.data();
          const pid = String(item.productId || "");
          const qty = Math.floor(Number(item.quantity || 0));
          if (!pid || qty <= 0) continue;
          const prodRef = store.collection("products").doc(pid);
          const prodSnap = await tx.get(prodRef);
          if (!prodSnap.exists) continue;
          const prod = prodSnap.data() || {};
          const beforeStock = Number(prod.stock || 0);
          const afterStock = Math.min(100_000, beforeStock + qty);
          tx.update(prodRef, {
            stock: afterStock,
            revision: Number(prod.revision || 0) + 1,
            updatedAt: FieldValue.serverTimestamp(),
          });
          tx.set(store.collection("inventory_movements").doc(), {
            productId: pid,
            sku: String(prod.sku || ""),
            productName: String(prod.name || pid),
            delta: qty,
            stockBefore: beforeStock,
            stockAfter: afterStock,
            reasonCode: "ORDER_CANCELLED_RESTOCK",
            note: reason || `Cancelled order ${order.orderNumber || orderId}`,
            sourceRef: orderId,
            actorId: staff.uid,
            actorRole: staff.role,
            createdAt: FieldValue.serverTimestamp(),
          });
        }
      }

      tx.update(orderRef, {
        status: stageToLegacyStatus(targetStage),
        fulfillmentStage: targetStage,
        revision: curRev + 1,
        ...(idempotencyKey ? { lastIdempotencyKey: idempotencyKey } : {}),
        updatedAt: FieldValue.serverTimestamp(),
      });

      writeAuditLogInTx(tx, store, {
        actorId: staff.uid,
        actorRole: staff.role,
        action: `ORDER_STAGE_${targetStage}`,
        resourceType: "order",
        resourceId: orderId,
        metadata: reason || `${currentStage} -> ${targetStage}`,
        previousState: { status: order.status, fulfillmentStage: currentStage, revision: curRev },
        newState: {
          status: stageToLegacyStatus(targetStage),
          fulfillmentStage: targetStage,
          revision: curRev + 1,
        },
      });
    });

    return { ok: true, targetStage };
  }
);

// --- 2. COD PAYMENT COLLECTION VERIFICATION ---

export const verifyCodPaymentCollection = onCall(
  { region: REGION, enforceAppCheck: ENFORCE_APP_CHECK },
  async (request) => {
    const store = db();
    const staff = await verifyLiveStaffAccess(store, request, {
      anyOfPermissions: ["ORDERS_MANAGE", "FINANCE_VIEW"],
    });
    const data = (request.data || {}) as Record<string, unknown>;
    const orderId = String(data.orderId || "").trim();
    const collectedAmountInr = Math.round(Number(data.collectedAmountInr ?? 0));
    const collectionNote = String(data.collectionNote || "").trim().slice(0, 240);

    if (!orderId || collectedAmountInr <= 0) {
      throw new HttpsError("invalid-argument", "orderId and positive collectedAmountInr are required.");
    }

    await store.runTransaction(async (tx) => {
      const orderRef = store.collection("orders").doc(orderId);
      const orderSnap = await tx.get(orderRef);
      if (!orderSnap.exists) {
        throw new HttpsError("not-found", "Order not found.");
      }
      const order = orderSnap.data() || {};
      if (order.paymentStatus === "COD_COLLECTED") {
        return;
      }
      if (order.status !== "Delivered") {
        throw new HttpsError("failed-precondition", "COD cash collection can only be verified on Delivered orders.");
      }
      const expectedTotal = Math.round(Number(order.total || 0));
      if (collectedAmountInr !== expectedTotal) {
        throw new HttpsError(
          "failed-precondition",
          `Collected amount (₹${collectedAmountInr}) must match order total (₹${expectedTotal}).`
        );
      }
      const curRev = Number(order.revision || 0);
      tx.update(orderRef, {
        paymentStatus: "COD_COLLECTED",
        codCollectedAmount: collectedAmountInr,
        codCollectedAt: FieldValue.serverTimestamp(),
        codCollectedBy: staff.uid,
        ...(collectionNote ? { codCollectionNote: collectionNote } : {}),
        revision: curRev + 1,
        updatedAt: FieldValue.serverTimestamp(),
      });
      writeAuditLogInTx(tx, store, {
        actorId: staff.uid,
        actorRole: staff.role,
        action: "COD_PAYMENT_VERIFIED",
        resourceType: "order",
        resourceId: orderId,
        metadata: `Collected ₹${collectedAmountInr}${collectionNote ? ` — ${collectionNote}` : ""}`,
      });
    });

    return { ok: true };
  }
);

// --- 3. INVENTORY STOCK ADJUSTMENT (Immutable Movement Ledger) ---

export function sanitizeIdempotencyDocId(
  prefix: string,
  productId: string,
  rawKey?: unknown
): string | null {
  const trimmed = String(rawKey || "").trim();
  if (trimmed.length < 4) return null;
  const cleanedKey = trimmed.replace(/[^A-Za-z0-9_-]/g, "").slice(0, 64);
  if (cleanedKey.length < 4) return null;
  const cleanedProd = productId.replace(/[^A-Za-z0-9_-]/g, "").slice(0, 40);
  return `${prefix}_${cleanedProd}_${cleanedKey}`;
}

export function computeStockReservationTransition(params: {
  stock: number;
  reservedBefore: number;
  operation: "RESERVE" | "RELEASE";
  quantity: number;
}): {
  reservationDelta: number;
  reservedAfter: number;
  availableBefore: number;
  availableAfter: number;
} {
  const { stock, reservedBefore, operation, quantity } = params;
  if (!Number.isInteger(quantity) || quantity < 1 || quantity > 100_000) {
    throw new HttpsError("invalid-argument", "Quantity must be a positive integer between 1 and 100,000.");
  }
  const reservationDelta = operation === "RESERVE" ? quantity : -quantity;
  const reservedAfter = reservedBefore + reservationDelta;
  if (reservedAfter < 0) {
    throw new HttpsError(
      "failed-precondition",
      `Cannot release ${quantity} units; only ${reservedBefore} units are currently reserved.`
    );
  }
  if (reservedAfter > stock) {
    throw new HttpsError(
      "failed-precondition",
      `Cannot reserve ${quantity} units; only ${stock - reservedBefore} units are available on-hand.`
    );
  }
  return {
    reservationDelta,
    reservedAfter,
    availableBefore: stock - reservedBefore,
    availableAfter: stock - reservedAfter,
  };
}

export const adjustProductStock = onCall(
  { region: REGION, enforceAppCheck: ENFORCE_APP_CHECK },
  async (request) => {
    const store = db();
    const staff = await verifyLiveStaffAccess(store, request, {
      anyOfPermissions: ["INVENTORY_MANAGE"],
    });
    const data = (request.data || {}) as Record<string, unknown>;
    const productId = String(data.productId || "").trim();
    const delta = Math.floor(Number(data.delta ?? 0));
    const expectedRevision = Math.floor(Number(data.expectedRevision ?? 0));
    const reasonCode = String(data.reasonCode || "MANUAL_ADJUSTMENT").trim().slice(0, 60);
    const sourceRef = String(data.sourceRef || "").trim().slice(0, 80);
    const note = String(data.note || "").trim().slice(0, 240);
    const confirmLargeDelta = data.confirmLargeDelta === true;
    const idemDocId = sanitizeIdempotencyDocId("adj", productId, data.idempotencyKey);

    if (!productId || delta === 0 || note.length < 2) {
      throw new HttpsError("invalid-argument", "productId, non-zero delta, and reason note are required.");
    }
    if (Math.abs(delta) > 100 && !confirmLargeDelta) {
      throw new HttpsError("failed-precondition", "Adjustments over 100 units require explicit confirmation.");
    }

    const result = await store.runTransaction(async (tx) => {
      const prodRef = store.collection("products").doc(productId);
      const movementRef = idemDocId
        ? store.collection("inventory_movements").doc(idemDocId)
        : store.collection("inventory_movements").doc();
      const [prodSnap, existingMoveSnap] = await Promise.all([
        tx.get(prodRef),
        idemDocId ? tx.get(movementRef) : Promise.resolve(null),
      ]);
      if (!prodSnap.exists) {
        throw new HttpsError("not-found", "Product not found.");
      }
      const prod = prodSnap.data() || {};
      const curRev = Number(prod.revision || 0);
      if (existingMoveSnap?.exists) {
        const m = existingMoveSnap.data() || {};
        return {
          stockBefore: Number(m.stockBefore ?? 0),
          stockAfter: Number(m.stockAfter ?? 0),
          reservedStock: Number(m.reservedAfter ?? prod.reservedStock ?? 0),
          revision: curRev,
          idempotentReplay: true,
        };
      }
      if (curRev !== expectedRevision) {
        throw new HttpsError(
          "aborted",
          `Inventory conflict: expected revision ${expectedRevision}, server is at ${curRev}. Refresh and retry.`
        );
      }
      const stockBefore = Number(prod.stock || 0);
      const reserved = Number(prod.reservedStock || 0);
      const stockAfter = stockBefore + delta;
      if (stockAfter < reserved) {
        throw new HttpsError(
          "failed-precondition",
          `Resulting stock (${stockAfter}) cannot be below reserved stock (${reserved}).`
        );
      }
      if (stockAfter > 100_000) {
        throw new HttpsError("failed-precondition", "Stock cannot exceed 100,000 units.");
      }

      tx.update(prodRef, {
        stock: stockAfter,
        revision: curRev + 1,
        updatedAt: FieldValue.serverTimestamp(),
      });
      tx.set(movementRef, {
        productId,
        sku: String(prod.sku || ""),
        productName: String(prod.name || productId),
        delta,
        reservationDelta: 0,
        stockBefore,
        stockAfter,
        reservedBefore: reserved,
        reservedAfter: reserved,
        reasonCode,
        sourceRef,
        note,
        actorId: staff.uid,
        actorRole: staff.role,
        createdAt: FieldValue.serverTimestamp(),
      });
      writeAuditLogInTx(tx, store, {
        actorId: staff.uid,
        actorRole: staff.role,
        action: "STOCK_ADJUSTED",
        resourceType: "product",
        resourceId: productId,
        metadata: `${reasonCode} (${delta > 0 ? `+${delta}` : delta})${sourceRef ? ` [${sourceRef}]` : ""}: ${note}`,
        previousState: { stock: stockBefore, revision: curRev },
        newState: { stock: stockAfter, revision: curRev + 1 },
      });
      return { stockBefore, stockAfter, reservedStock: reserved, revision: curRev + 1, idempotentReplay: false };
    });

    return { ok: true, ...result };
  }
);

export const manageStockReservation = onCall(
  { region: REGION, enforceAppCheck: ENFORCE_APP_CHECK },
  async (request) => {
    const store = db();
    const staff = await verifyLiveStaffAccess(store, request, {
      anyOfPermissions: ["INVENTORY_MANAGE", "ORDERS_MANAGE"],
    });
    const data = (request.data || {}) as Record<string, unknown>;
    const productId = String(data.productId || "").trim();
    const operationRaw = String(data.operation || "").trim().toUpperCase();
    const quantity = Math.floor(Number(data.quantity ?? 0));
    const expectedRevision = Math.floor(Number(data.expectedRevision ?? 0));
    const sourceRef = String(data.sourceRef || "").trim().slice(0, 80);
    const note = String(data.note || "").trim().slice(0, 240);
    const idemDocId = sanitizeIdempotencyDocId("resv", productId, data.idempotencyKey);

    if (
      !productId ||
      (operationRaw !== "RESERVE" && operationRaw !== "RELEASE") ||
      !Number.isInteger(quantity) ||
      quantity < 1 ||
      sourceRef.length < 2 ||
      note.length < 2
    ) {
      throw new HttpsError(
        "invalid-argument",
        "productId, operation (RESERVE|RELEASE), positive quantity, sourceRef, and note are required."
      );
    }
    const operation: "RESERVE" | "RELEASE" = operationRaw;

    const result = await store.runTransaction(async (tx) => {
      const prodRef = store.collection("products").doc(productId);
      const movementRef = idemDocId
        ? store.collection("inventory_movements").doc(idemDocId)
        : store.collection("inventory_movements").doc();
      const [prodSnap, existingMoveSnap] = await Promise.all([
        tx.get(prodRef),
        idemDocId ? tx.get(movementRef) : Promise.resolve(null),
      ]);
      if (!prodSnap.exists) {
        throw new HttpsError("not-found", "Product not found.");
      }
      const prod = prodSnap.data() || {};
      const curRev = Number(prod.revision || 0);
      const stock = Number(prod.stock || 0);
      if (existingMoveSnap?.exists) {
        const m = existingMoveSnap.data() || {};
        return {
          stock: Number(m.stockAfter ?? stock),
          reservedBefore: Number(m.reservedBefore ?? 0),
          reservedAfter: Number(m.reservedAfter ?? 0),
          availableAfter: Number(m.availableAfter ?? stock - Number(m.reservedAfter ?? 0)),
          revision: curRev,
          idempotentReplay: true,
        };
      }
      if (curRev !== expectedRevision) {
        throw new HttpsError(
          "aborted",
          `Inventory conflict: expected revision ${expectedRevision}, server is at ${curRev}. Refresh and retry.`
        );
      }
      const reservedBefore = Number(prod.reservedStock || 0);
      const transition = computeStockReservationTransition({
        stock,
        reservedBefore,
        operation,
        quantity,
      });

      tx.update(prodRef, {
        reservedStock: transition.reservedAfter,
        revision: curRev + 1,
        updatedAt: FieldValue.serverTimestamp(),
      });
      tx.set(movementRef, {
        productId,
        sku: String(prod.sku || ""),
        productName: String(prod.name || productId),
        delta: 0,
        reservationDelta: transition.reservationDelta,
        stockBefore: stock,
        stockAfter: stock,
        reservedBefore,
        reservedAfter: transition.reservedAfter,
        availableBefore: transition.availableBefore,
        availableAfter: transition.availableAfter,
        reasonCode: operation === "RESERVE" ? "STOCK_RESERVATION" : "STOCK_RELEASE",
        sourceRef,
        note,
        actorId: staff.uid,
        actorRole: staff.role,
        createdAt: FieldValue.serverTimestamp(),
      });
      writeAuditLogInTx(tx, store, {
        actorId: staff.uid,
        actorRole: staff.role,
        action: operation === "RESERVE" ? "STOCK_RESERVED" : "STOCK_RELEASED",
        resourceType: "product",
        resourceId: productId,
        metadata: `${operation} ${quantity} unit(s) [${sourceRef}]: ${note}`,
        previousState: { stock, reservedStock: reservedBefore, revision: curRev },
        newState: { stock, reservedStock: transition.reservedAfter, revision: curRev + 1 },
      });
      return {
        stock,
        reservedBefore,
        reservedAfter: transition.reservedAfter,
        availableAfter: transition.availableAfter,
        revision: curRev + 1,
        idempotentReplay: false,
      };
    });

    return { ok: true, ...result };
  }
);

// --- 4. PRODUCT METADATA UPSERT ---

export const upsertProductMetadata = onCall(
  { region: REGION, enforceAppCheck: ENFORCE_APP_CHECK },
  async (request) => {
    const store = db();
    const data = (request.data || {}) as Record<string, unknown>;
    const isNewProduct = data.isNewProduct === true;
    const staff = await verifyLiveStaffAccess(store, request, {
      anyOfPermissions: ["INVENTORY_MANAGE", "PRODUCTS_MANAGE"],
    });
    if (isNewProduct && staff.role !== "OWNER" && staff.permissions.PRICING_EDIT !== true) {
      throw new HttpsError("permission-denied", "PRICING_EDIT permission is required to create new products.");
    }

    const productId = String(data.productId || "").trim() || `prod_${randomUUID().replace(/-/g, "").slice(0, 12)}`;
    const name = String(data.name || "").trim().slice(0, 120);
    const brand = String(data.brand || "").trim().slice(0, 60);
    const sku = String(data.sku || "").trim().slice(0, 40);
    const category = String(data.category || "Printers").trim();
    const gstRateBp = Math.floor(Number(data.gstRateBp ?? 1800));
    const imageUrls = Array.isArray(data.imageUrls)
      ? data.imageUrls
          .map((u) => String(u || "").trim())
          .filter((u) => u.startsWith("https://") && u.length <= 500)
          .slice(0, 8)
      : [];

    if (name.length < 2 || sku.length < 2 || !VALID_CATEGORIES.has(category)) {
      throw new HttpsError("invalid-argument", "Valid product name, SKU, and category are required.");
    }
    if (!VALID_GST_RATES_BP.has(gstRateBp)) {
      throw new HttpsError("invalid-argument", "Invalid GST slab rate (use 0, 500, 1200, 1800, or 2800 bp).");
    }

    const commonPayload: Record<string, unknown> = {
      name,
      nameLower: name.toLowerCase(),
      brand,
      sku,
      category,
      shortSpec: String(data.shortSpec || "Genuine Product").trim().slice(0, 80),
      dispatchLabel: String(data.dispatchLabel || "Same-Day Dispatch").trim().slice(0, 40),
      description: String(data.description || `${name} — Genuine M B Infoware product`).trim().slice(0, 1500),
      longDescription: String(data.longDescription || "").trim().slice(0, 4000),
      imageKey: String(data.imageKey || "canon_printer").trim().slice(0, 60),
      imageUrl: imageUrls[0] || "",
      imageUrls,
      hsnCode: String(data.hsnCode || "").trim().slice(0, 12),
      gstRateBp,
      lowStockThreshold:
        data.lowStockThreshold !== undefined
          ? Math.max(0, Math.min(10_000, Math.floor(Number(data.lowStockThreshold))))
          : 5,
      featured: data.featured === true,
      active: data.active !== false,
      specs: Array.isArray(data.specs) ? data.specs.map(String).slice(0, 20) : [],
      technicalSpecs: Array.isArray(data.technicalSpecs) ? data.technicalSpecs.map(String).slice(0, 24) : [],
      inTheBox: Array.isArray(data.inTheBox) ? data.inTheBox.map(String).slice(0, 12) : [],
      warrantySummary: String(data.warrantySummary || "").trim().slice(0, 300),
      searchTokens: buildSearchTokens(name, brand, sku, category),
      updatedAt: FieldValue.serverTimestamp(),
    };

    await store.runTransaction(async (tx) => {
      const prodRef = store.collection("products").doc(productId);
      if (isNewProduct) {
        const price = Math.max(1, Math.min(10_000_000, Math.round(Number(data.initialPriceInr ?? 1))));
        const mrp = Math.max(price, Math.min(10_000_000, Math.round(Number(data.initialMrpInr ?? price))));
        const stock = Math.max(0, Math.min(100_000, Math.floor(Number(data.initialStock ?? 0))));
        tx.set(prodRef, {
          ...commonPayload,
          price,
          mrp,
          stock,
          reservedStock: 0,
          rating: 0,
          reviewCount: 0,
          revision: 1,
          createdAt: FieldValue.serverTimestamp(),
        });
        if (stock > 0) {
          tx.set(store.collection("inventory_movements").doc(), {
            productId,
            sku,
            productName: name,
            delta: stock,
            stockBefore: 0,
            stockAfter: stock,
            reasonCode: "OPENING_STOCK",
            note: "Initial catalog product creation",
            actorId: staff.uid,
            actorRole: staff.role,
            createdAt: FieldValue.serverTimestamp(),
          });
        }
        writeAuditLogInTx(tx, store, {
          actorId: staff.uid,
          actorRole: staff.role,
          action: "PRODUCT_CREATED",
          resourceType: "product",
          resourceId: productId,
          metadata: `Created ${name} (${sku})`,
        });
      } else {
        const snap = await tx.get(prodRef);
        if (!snap.exists) {
          throw new HttpsError("not-found", "Product not found.");
        }
        const curRev = Number(snap.data()?.revision || 0);
        const expectedRev = Math.floor(Number(data.expectedRevision ?? curRev));
        if (curRev !== expectedRev) {
          throw new HttpsError("aborted", "Product was modified concurrently. Refresh and retry.");
        }
        tx.update(prodRef, { ...commonPayload, revision: curRev + 1 });
        writeAuditLogInTx(tx, store, {
          actorId: staff.uid,
          actorRole: staff.role,
          action: "PRODUCT_UPDATED",
          resourceType: "product",
          resourceId: productId,
          metadata: `Updated metadata for ${name} (${sku})`,
        });
      }
    });

    return { ok: true, productId };
  }
);

// --- 5. PRODUCT PRICING UPDATE ---

export const updateProductPricing = onCall(
  { region: REGION, enforceAppCheck: ENFORCE_APP_CHECK },
  async (request) => {
    const store = db();
    const staff = await verifyLiveStaffAccess(store, request, {
      anyOfPermissions: ["PRICING_EDIT"],
    });
    const data = (request.data || {}) as Record<string, unknown>;
    const productId = String(data.productId || "").trim();
    const priceInr = Math.round(Number(data.priceInr ?? 0));
    const mrpInr = Math.round(Number(data.mrpInr ?? 0));
    const expectedRevision = Math.floor(Number(data.expectedRevision ?? 0));
    const confirmHighImpact = data.confirmHighImpact === true;

    if (!productId || priceInr < 1 || mrpInr < priceInr || mrpInr > 10_000_000) {
      throw new HttpsError("invalid-argument", "Valid productId, priceInr (<= mrpInr), and mrpInr are required.");
    }

    await store.runTransaction(async (tx) => {
      const prodRef = store.collection("products").doc(productId);
      const snap = await tx.get(prodRef);
      if (!snap.exists) throw new HttpsError("not-found", "Product not found.");
      const existing = snap.data() || {};
      const curRev = Number(existing.revision || 0);
      if (curRev !== expectedRevision) {
        throw new HttpsError("aborted", "Product pricing was modified concurrently. Refresh and retry.");
      }
      const oldPrice = Number(existing.price || 0);
      if (oldPrice > 0 && priceInr < oldPrice * 0.65 && !confirmHighImpact) {
        throw new HttpsError(
          "failed-precondition",
          "Price drop exceeds 35%. Confirm high-impact change to proceed."
        );
      }
      tx.update(prodRef, {
        price: priceInr,
        mrp: mrpInr,
        revision: curRev + 1,
        updatedAt: FieldValue.serverTimestamp(),
      });
      writeAuditLogInTx(tx, store, {
        actorId: staff.uid,
        actorRole: staff.role,
        action: "PRICING_UPDATED",
        resourceType: "product",
        resourceId: productId,
        previousState: { price: oldPrice, mrp: existing.mrp },
        newState: { price: priceInr, mrp: mrpInr },
      });
    });

    return { ok: true };
  }
);

// --- 6. QUOTES & ENQUIRIES ---

const VALID_QUOTE_STATUSES = new Set([
  "Pending follow-up",
  "Contacted",
  "Quote Sent",
  "Accepted",
  "Closed",
  "Pending",
  "Quoted",
]);

const VALID_QUOTE_STAGES: Record<string, string> = {
  REQUESTED: "Pending follow-up",
  UNDER_REVIEW: "Contacted",
  QUOTED: "Quote Sent",
  ACCEPTED: "Accepted",
  REJECTED: "Closed",
  EXPIRED: "Closed",
};

export const respondToQuote = onCall(
  { region: REGION, enforceAppCheck: ENFORCE_APP_CHECK },
  async (request) => {
    const store = db();
    const staff = await verifyLiveStaffAccess(store, request, {
      anyOfPermissions: ["QUOTES_MANAGE"],
    });
    const data = (request.data || {}) as Record<string, unknown>;
    const quoteId = String(data.quoteId || "").trim();
    const rawStage = String(data.workflowStage || "").trim().toUpperCase();
    const stageStatus = VALID_QUOTE_STAGES[rawStage];
    const status = String(data.status || stageStatus || "Quote Sent").trim();
    if (!quoteId || !VALID_QUOTE_STATUSES.has(status)) {
      throw new HttpsError("invalid-argument", "Valid quoteId and status are required.");
    }

    const updates: Record<string, unknown> = {
      status,
      updatedAt: FieldValue.serverTimestamp(),
    };
    if (stageStatus) updates.workflowStage = rawStage;
    if (data.quotedUnitPrice !== undefined && data.quotedUnitPrice !== null) {
      const price = Math.round(Number(data.quotedUnitPrice));
      if (price < 1 || price > 10_000_000) {
        throw new HttpsError("invalid-argument", "quotedUnitPrice must be between 1 and 10,000,000.");
      }
      updates.quotedUnitPrice = price;
    }
    if (data.quantity !== undefined && data.quantity !== null) {
      const qty = Math.floor(Number(data.quantity));
      if (qty >= 1 && qty <= 5000) updates.quantity = qty;
    }
    if (typeof data.requestedSpecs === "string") {
      updates.requestedSpecs = data.requestedSpecs.trim().slice(0, 800);
    }
    if (typeof data.adminNote === "string") {
      updates.adminNote = data.adminNote.trim().slice(0, 800);
    }
    if (typeof data.validUntil === "string") {
      updates.validUntil = data.validUntil.trim().slice(0, 40);
    }
    if (typeof data.followUpAtIso === "string") {
      updates.followUpAtIso = data.followUpAtIso.trim().slice(0, 40);
    }

    await store.runTransaction(async (tx) => {
      const ref = store.collection("quotes").doc(quoteId);
      const snap = await tx.get(ref);
      if (!snap.exists) throw new HttpsError("not-found", "Quote not found.");
      const existing = snap.data() || {};
      const nextRev = Number(existing.revision || 0) + 1;
      tx.update(ref, { ...updates, revision: nextRev });
      tx.set(ref.collection("revisions").doc(`rev_${nextRev}`), {
        revision: nextRev,
        workflowStage: String(updates.workflowStage || existing.workflowStage || "REQUESTED"),
        status,
        quantity: Number(updates.quantity ?? existing.quantity ?? 1),
        quotedUnitPrice:
          updates.quotedUnitPrice !== undefined
            ? updates.quotedUnitPrice
            : (existing.quotedUnitPrice ?? null),
        validUntil: String(updates.validUntil ?? existing.validUntil ?? ""),
        followUpAtIso: String(updates.followUpAtIso ?? existing.followUpAtIso ?? ""),
        adminNote: String(updates.adminNote ?? existing.adminNote ?? ""),
        actorId: staff.uid,
        actorRole: staff.role,
        createdAt: FieldValue.serverTimestamp(),
      });
      writeAuditLogInTx(tx, store, {
        actorId: staff.uid,
        actorRole: staff.role,
        action: "QUOTE_RESPONDED",
        resourceType: "quote",
        resourceId: quoteId,
        metadata: `Status: ${status}${stageStatus ? ` (${rawStage})` : ""}`,
      });
    });

    return { ok: true };
  }
);

export const updateContactInquiryStatus = onCall(
  { region: REGION, enforceAppCheck: ENFORCE_APP_CHECK },
  async (request) => {
    const store = db();
    const staff = await verifyLiveStaffAccess(store, request, {
      anyOfPermissions: ["ENQUIRIES_MANAGE"],
    });
    const data = (request.data || {}) as Record<string, unknown>;
    const contactId = String(data.contactId || "").trim();
    const status = String(data.status || "").trim();
    if (!contactId || !["New", "Read", "Replied", "Reviewed"].includes(status)) {
      throw new HttpsError("invalid-argument", "Valid contactId and status are required.");
    }

    const updates: Record<string, unknown> = {
      status,
      updatedAt: FieldValue.serverTimestamp(),
    };
    if (typeof data.category === "string" && data.category.trim()) {
      updates.category = data.category.trim().slice(0, 40);
    }
    if (typeof data.assignedToUid === "string") {
      updates.assignedToUid = data.assignedToUid.trim().slice(0, 128);
    }
    if (typeof data.assignedToName === "string") {
      updates.assignedToName = data.assignedToName.trim().slice(0, 80);
    }
    if (typeof data.internalNote === "string" && data.internalNote.trim()) {
      updates.lastInternalNote = data.internalNote.trim().slice(0, 800);
    }

    await store.runTransaction(async (tx) => {
      const ref = store.collection("contacts").doc(contactId);
      const snap = await tx.get(ref);
      if (!snap.exists) throw new HttpsError("not-found", "Contact inquiry not found.");
      tx.update(ref, updates);
      tx.set(ref.collection("history").doc(), {
        status,
        category: String(updates.category || snap.data()?.category || "GENERAL"),
        assignedToUid: String(updates.assignedToUid ?? snap.data()?.assignedToUid ?? ""),
        assignedToName: String(updates.assignedToName ?? snap.data()?.assignedToName ?? ""),
        note: typeof data.internalNote === "string" ? data.internalNote.trim().slice(0, 800) : "",
        actorId: staff.uid,
        actorRole: staff.role,
        createdAt: FieldValue.serverTimestamp(),
      });
      writeAuditLogInTx(tx, store, {
        actorId: staff.uid,
        actorRole: staff.role,
        action: "CONTACT_STATUS_UPDATED",
        resourceType: "contact",
        resourceId: contactId,
        metadata: `Status: ${status}`,
      });
    });

    return { ok: true };
  }
);

// --- 7. STORE SETTINGS: SERVICE AREAS & COURIER PROVIDERS ---

export const updateServiceAreaConfig = onCall(
  { region: REGION, enforceAppCheck: ENFORCE_APP_CHECK },
  async (request) => {
    const store = db();
    const staff = await verifyLiveStaffAccess(store, request, { ownerOnly: true });
    const data = (request.data || {}) as Record<string, unknown>;
    const strictZoneLock = data.strictZoneLock !== false;
    const summaryBanner = String(data.serviceSummaryBanner || "Delivering in active M B Infoware zones.")
      .trim()
      .slice(0, 400);
    const rawZones = Array.isArray(data.zones) ? data.zones.slice(0, 100) : [];

    const allowedSet = new Set<string>();
    const zones = rawZones.map((entry, idx) => {
      const z = (entry && typeof entry === "object" ? entry : {}) as Record<string, unknown>;
      const exactPincodes = Array.isArray(z.exactPincodes)
        ? z.exactPincodes.map((p) => String(p || "").trim()).filter((p) => PINCODE_REGEX.test(p))
        : [];
      const active = z.active !== false;
      if (active) exactPincodes.forEach((p) => allowedSet.add(p));
      return {
        id: String(z.id || `zone_${idx + 1}`).slice(0, 60),
        cityOrAreaName: String(z.cityOrAreaName || "").trim().slice(0, 80),
        exactPincodes,
        pincodePrefixes: Array.isArray(z.pincodePrefixes)
          ? z.pincodePrefixes.map((p) => String(p || "").trim()).filter(Boolean).slice(0, 20)
          : [],
        etaBadge: String(z.etaBadge || "").trim().slice(0, 60),
        etaDescription: String(z.etaDescription || "").trim().slice(0, 200),
        active,
      };
    });

    const allowedPincodes =
      allowedSet.size > 0 ? Array.from(allowedSet).slice(0, 500) : DEFAULT_ALLOWED_PINCODES;

    await store.runTransaction(async (tx) => {
      const ref = store.collection("store_settings").doc("service_areas");
      const prevSnap = await tx.get(ref);
      const prevData = prevSnap.exists ? prevSnap.data() || {} : {};
      tx.set(ref, {
        strictZoneLock,
        serviceSummaryBanner: summaryBanner.length >= 4 ? summaryBanner : "Delivering in active M B Infoware zones.",
        allowedPincodes,
        zones,
        updatedAt: FieldValue.serverTimestamp(),
      });
      writeAuditLogInTx(tx, store, {
        actorId: staff.uid,
        actorRole: staff.role,
        action: "SERVICE_AREAS_UPDATED",
        resourceType: "store_settings",
        resourceId: "service_areas",
        previousState: {
          strictZoneLock: prevData.strictZoneLock ?? null,
          allowedCount: Array.isArray(prevData.allowedPincodes) ? prevData.allowedPincodes.length : 0,
        },
        newState: {
          strictZoneLock,
          allowedCount: allowedPincodes.length,
        },
      });
    });

    return { ok: true, allowedCount: allowedPincodes.length };
  }
);

export const upsertCourierProviders = onCall(
  { region: REGION, enforceAppCheck: ENFORCE_APP_CHECK },
  async (request) => {
    const store = db();
    const staff = await verifyLiveStaffAccess(store, request, { ownerOnly: true });
    const data = (request.data || {}) as Record<string, unknown>;
    const rawProviders = Array.isArray(data.providers) ? data.providers.slice(0, 50) : [];

    const providers = rawProviders.map((entry, idx) => {
      const p = (entry && typeof entry === "object" ? entry : {}) as Record<string, unknown>;
      return {
        providerId: String(p.providerId || `courier_${idx + 1}`).trim().slice(0, 60),
        name: String(p.name || "Courier").trim().slice(0, 80),
        active: p.active !== false,
        requiresAwb: p.requiresAwb !== false,
        defaultTrackingUrlTemplate: String(p.defaultTrackingUrlTemplate || "").trim().slice(0, 300),
        contactPhone: String(p.contactPhone || "").trim().slice(0, 25),
        sortOrder: idx + 1,
      };
    });

    await store.runTransaction(async (tx) => {
      const ref = store.collection("store_settings").doc("courier_providers");
      const prevSnap = await tx.get(ref);
      const prevData = prevSnap.exists ? prevSnap.data() || {} : {};
      const senderLabelProfile = {
        senderName: String(data.senderName || "M B Infoware").trim().slice(0, 80),
        returnAddress: String(
          data.returnAddress || "Shop No. 55-58, Mega Mall, Milan Cinema Road, Surendranagar - 363002"
        )
          .trim()
          .slice(0, 260),
        returnPhone: String(data.returnPhone || "+91 9426218263").trim().slice(0, 25),
      };
      tx.set(ref, {
        providers,
        senderLabelProfile,
        updatedAt: FieldValue.serverTimestamp(),
      });
      writeAuditLogInTx(tx, store, {
        actorId: staff.uid,
        actorRole: staff.role,
        action: "COURIER_PROVIDERS_UPDATED",
        resourceType: "store_settings",
        resourceId: "courier_providers",
        previousState: {
          providerCount: Array.isArray(prevData.providers) ? prevData.providers.length : 0,
        },
        newState: {
          providerCount: providers.length,
          senderName: senderLabelProfile.senderName,
        },
      });
    });

    return { ok: true };
  }
);

// --- 8. MANUAL SHIPMENTS & PRIVATE 4x6 PDF LABELS (SEC-19) ---

export const createManualShipment = onCall(
  { region: REGION, enforceAppCheck: ENFORCE_APP_CHECK },
  async (request) => {
    const store = db();
    const staff = await verifyLiveStaffAccess(store, request, {
      anyOfPermissions: ["SHIPPING_MANAGE"],
    });
    const data = (request.data || {}) as Record<string, unknown>;
    const orderId = String(data.orderId || "").trim();
    const courierProviderId = String(data.courierProviderId || "standard").trim().slice(0, 60);
    const courierAwbNumber = String(data.courierAwbNumber || "").trim().slice(0, 64);
    const shippingChargesInr = Math.max(0, Number(data.shippingChargesInr || 0));
    const boxCount = Math.max(1, Math.min(50, Math.floor(Number(data.boxCount || 1))));
    const packageWeightKg =
      data.packageWeightKg !== undefined && data.packageWeightKg !== null
        ? Math.max(0.05, Number(data.packageWeightKg))
        : 0.5;

    if (!orderId) {
      throw new HttpsError("invalid-argument", "orderId is required.");
    }

    const courierSnap = await store.collection("store_settings").doc("courier_providers").get();
    const providers = Array.isArray(courierSnap.data()?.providers)
      ? (courierSnap.data()!.providers as Array<Record<string, unknown>>)
      : [];
    const matched = providers.find((p) => p.providerId === courierProviderId);
    const courierProviderName = String(matched?.name || courierProviderId || "Standard Courier");
    if (matched?.requiresAwb === true && !courierAwbNumber) {
      throw new HttpsError("invalid-argument", `AWB number is required for ${courierProviderName}.`);
    }

    const shipmentId = `shp_${randomUUID().replace(/-/g, "").slice(0, 14)}`;

    await store.runTransaction(async (tx) => {
      const orderRef = store.collection("orders").doc(orderId);
      const orderSnap = await tx.get(orderRef);
      if (!orderSnap.exists) throw new HttpsError("not-found", "Order not found.");
      const order = orderSnap.data() || {};
      const curRev = Number(order.revision || 0);

      const shpRef = store.collection("shipments").doc(shipmentId);
      tx.set(shpRef, {
        shipmentId,
        orderId,
        orderNumber: String(order.orderNumber || orderId),
        direction: "FORWARD",
        courierProviderId,
        courierProviderName,
        courierName: courierProviderName,
        courierAwbNumber: courierAwbNumber || null,
        awbNumber: courierAwbNumber || `MB${String(order.orderNumber || orderId).replace(/[^A-Za-z0-9]/g, "")}`,
        trackingUrl: typeof data.trackingUrl === "string" ? data.trackingUrl.trim().slice(0, 300) : null,
        shippingChargesInr,
        bookingDate: FieldValue.serverTimestamp(),
        packageWeightKg,
        boxCount,
        status: "BOOKED",
        labelState: "NOT_GENERATED",
        rtoRestocked: false,
        revision: 1,
        createdAt: FieldValue.serverTimestamp(),
        updatedAt: FieldValue.serverTimestamp(),
      });
      tx.set(shpRef.collection("events").doc("evt_1"), {
        status: "BOOKED",
        eventType: "SHIPMENT_CREATED",
        description: `Booked with ${courierProviderName}${courierAwbNumber ? ` (AWB: ${courierAwbNumber})` : ""}`,
        courierAwbSnapshot: courierAwbNumber || null,
        actorRole: staff.role,
        createdAt: FieldValue.serverTimestamp(),
      });
      tx.update(orderRef, {
        activeShipmentId: shipmentId,
        ...(order.status === "Placed" ? { status: "Processing", fulfillmentStage: "PACKED" } : {}),
        revision: curRev + 1,
        updatedAt: FieldValue.serverTimestamp(),
      });
      writeAuditLogInTx(tx, store, {
        actorId: staff.uid,
        actorRole: staff.role,
        action: "SHIPMENT_BOOKED",
        resourceType: "shipment",
        resourceId: shipmentId,
        metadata: `${order.orderNumber || orderId} via ${courierProviderName}`,
      });
    });

    return { ok: true, shipmentId };
  }
);

export const updateManualShipmentDetails = onCall(
  { region: REGION, enforceAppCheck: ENFORCE_APP_CHECK },
  async (request) => {
    const store = db();
    const staff = await verifyLiveStaffAccess(store, request, {
      anyOfPermissions: ["SHIPPING_MANAGE"],
    });
    const data = (request.data || {}) as Record<string, unknown>;
    const shipmentId = String(data.shipmentId || "").trim();
    const expectedRevision = Math.floor(Number(data.expectedRevision ?? 1));
    if (!shipmentId) throw new HttpsError("invalid-argument", "shipmentId is required.");

    await store.runTransaction(async (tx) => {
      const shpRef = store.collection("shipments").doc(shipmentId);
      const snap = await tx.get(shpRef);
      if (!snap.exists) throw new HttpsError("not-found", "Shipment not found.");
      const cur = snap.data() || {};
      const curRev = Number(cur.revision || 1);
      if (curRev !== expectedRevision) {
        throw new HttpsError("aborted", "Shipment was modified concurrently. Refresh and retry.");
      }
      if (["DELIVERED", "RTO_DELIVERED_TO_STORE", "CANCELLED"].includes(String(cur.status || ""))) {
        throw new HttpsError("failed-precondition", "Cannot edit a completed or cancelled shipment.");
      }

      const newAwb = String(data.courierAwbNumber ?? cur.courierAwbNumber ?? "").trim().slice(0, 64);
      const newBoxCount = Math.max(1, Math.min(50, Math.floor(Number(data.boxCount ?? cur.boxCount ?? 1))));
      const changedLabelFields =
        newAwb !== String(cur.courierAwbNumber || "") || newBoxCount !== Number(cur.boxCount || 1);

      tx.update(shpRef, {
        courierAwbNumber: newAwb || null,
        awbNumber: newAwb || cur.awbNumber,
        shippingChargesInr: Math.max(0, Number(data.shippingChargesInr ?? cur.shippingChargesInr ?? 0)),
        trackingUrl:
          data.trackingUrl !== undefined
            ? String(data.trackingUrl || "").trim().slice(0, 300) || null
            : cur.trackingUrl || null,
        packageWeightKg:
          data.packageWeightKg !== undefined && data.packageWeightKg !== null
            ? Math.max(0.05, Number(data.packageWeightKg))
            : cur.packageWeightKg || 0.5,
        boxCount: newBoxCount,
        ...(changedLabelFields && cur.labelState === "READY" ? { labelState: "STALE_NEEDS_REGEN" } : {}),
        revision: curRev + 1,
        updatedAt: FieldValue.serverTimestamp(),
      });
      tx.set(shpRef.collection("events").doc(), {
        status: String(cur.status || "BOOKED"),
        eventType: "DETAILS_UPDATED",
        description: `Updated AWB/package details (${newAwb || "No AWB"}, ${newBoxCount} box)`,
        courierAwbSnapshot: newAwb || null,
        actorRole: staff.role,
        createdAt: FieldValue.serverTimestamp(),
      });
      writeAuditLogInTx(tx, store, {
        actorId: staff.uid,
        actorRole: staff.role,
        action: "SHIPMENT_UPDATED",
        resourceType: "shipment",
        resourceId: shipmentId,
      });
    });

    return { ok: true };
  }
);

export const generateAndStoreShipmentLabel = onCall(
  { region: REGION, enforceAppCheck: ENFORCE_APP_CHECK },
  async (request) => {
    const store = db();
    const staff = await verifyLiveStaffAccess(store, request, {
      anyOfPermissions: ["SHIPPING_MANAGE"],
    });
    const data = (request.data || {}) as Record<string, unknown>;
    const shipmentId = String(data.shipmentId || "").trim();
    const expectedRevision = Math.floor(Number(data.expectedRevision ?? 1));
    if (!shipmentId) throw new HttpsError("invalid-argument", "shipmentId is required.");

    const shpRef = store.collection("shipments").doc(shipmentId);
    const shpSnap = await shpRef.get();
    if (!shpSnap.exists) throw new HttpsError("not-found", "Shipment not found.");
    const shp = shpSnap.data() || {};
    const curRev = Number(shp.revision || 1);
    if (curRev !== expectedRevision) {
      throw new HttpsError("aborted", "Shipment was modified concurrently. Refresh and retry.");
    }

    const orderId = String(shp.orderId || "");
    const [orderSnap, itemsSnap, courierSnap] = await Promise.all([
      store.collection("orders").doc(orderId).get(),
      store.collection("orders").doc(orderId).collection("items").limit(40).get(),
      store.collection("store_settings").doc("courier_providers").get(),
    ]);
    if (!orderSnap.exists) throw new HttpsError("not-found", "Parent order not found.");
    const order = orderSnap.data() || {};
    const sender = (courierSnap.data()?.senderLabelProfile || {}) as Record<string, unknown>;

    const orderCreatedTs = order.createdAt as Timestamp | undefined;
    const orderDateIso =
      orderCreatedTs && typeof orderCreatedTs.toMillis === "function"
        ? new Date(orderCreatedTs.toMillis() + 5.5 * 3600 * 1000).toISOString().slice(0, 10)
        : new Date().toISOString().slice(0, 10);

    const pdfBuffer = build4x6ShippingLabelPdfBuffer(
      {
        orderNumber: String(order.orderNumber || orderId),
        orderDateIso,
        courierName: String(shp.courierProviderName || shp.courierName || "STANDARD COURIER"),
        awbNumber: String(shp.courierAwbNumber || shp.awbNumber || ""),
        paymentBannerMode: order.paymentStatus === "PAID" ? "PREPAID" : "COD",
        orderTotalInr: Number(order.total || 0),
        customerName: String(order.customerName || "CUSTOMER"),
        customerPhone: String(order.customerPhone || ""),
        customerAddress: String(order.customerAddress || ""),
        customerCityState: `${String(order.customerCity || "Surendranagar")}, Gujarat`,
        destinationPincode: String(order.customerPincode || "363001"),
        weightText: `${Number(shp.packageWeightKg || 0.5)}kg`,
        boxCount: Number(shp.boxCount || 1),
        senderName: String(sender.senderName || "M B Infoware"),
        senderAddressLine: String(
          sender.returnAddress || "Shop No. 55-58, Mega Mall, Milan Cinema Road, Surendranagar - 363002"
        ),
        senderPhone: String(sender.returnPhone || "+91 9426218263"),
      },
      itemsSnap.docs.map((d) => ({
        productName: String(d.data().productName || "Product"),
        quantity: Math.max(1, Number(d.data().quantity || 1)),
      }))
    );

    const labelStoragePath = `private_shipment_labels/${shipmentId}/label_rev${curRev}.pdf`;
    await getStorage()
      .bucket()
      .file(labelStoragePath)
      .save(pdfBuffer, { contentType: "application/pdf", resumable: false });

    await store.runTransaction(async (tx) => {
      tx.update(shpRef, {
        labelState: "READY",
        labelStoragePath,
        revision: curRev + 1,
        updatedAt: FieldValue.serverTimestamp(),
      });
      tx.set(shpRef.collection("events").doc(), {
        status: String(shp.status || "BOOKED"),
        eventType: "LABEL_GENERATED",
        description: "4x6 Code-128B shipping label PDF generated and stored privately.",
        actorRole: staff.role,
        createdAt: FieldValue.serverTimestamp(),
      });
      writeAuditLogInTx(tx, store, {
        actorId: staff.uid,
        actorRole: staff.role,
        action: "SHIPMENT_LABEL_GENERATED",
        resourceType: "shipment",
        resourceId: shipmentId,
      });
    });

    return { ok: true, labelStoragePath };
  }
);

export const updateManualShipmentStatus = onCall(
  { region: REGION, enforceAppCheck: ENFORCE_APP_CHECK },
  async (request) => {
    const store = db();
    const staff = await verifyLiveStaffAccess(store, request, {
      anyOfPermissions: ["SHIPPING_MANAGE"],
    });
    const data = (request.data || {}) as Record<string, unknown>;
    const shipmentId = String(data.shipmentId || "").trim();
    const targetStatus = String(data.targetStatus || "").trim().toUpperCase();
    const expectedRevision = Math.floor(Number(data.expectedRevision ?? 1));
    const note = String(data.note || "").trim().slice(0, 240);
    const inspectionConfirmedForRestock = data.inspectionConfirmedForRestock === true;

    if (!shipmentId || !targetStatus) {
      throw new HttpsError("invalid-argument", "shipmentId and targetStatus are required.");
    }

    await store.runTransaction(async (tx) => {
      const shpRef = store.collection("shipments").doc(shipmentId);
      const shpSnap = await tx.get(shpRef);
      if (!shpSnap.exists) throw new HttpsError("not-found", "Shipment not found.");
      const shp = shpSnap.data() || {};
      const curRev = Number(shp.revision || 1);
      if (curRev !== expectedRevision) {
        throw new HttpsError("aborted", "Shipment was modified concurrently. Refresh and retry.");
      }

      const currentStatus = String(shp.status || "BOOKED").toUpperCase();
      const allowed = VALID_SHIPMENT_TRANSITIONS[currentStatus] || [];
      if (!allowed.includes(targetStatus)) {
        throw new HttpsError("failed-precondition", `Cannot transition shipment from ${currentStatus} to ${targetStatus}.`);
      }

      const orderId = String(shp.orderId || "");
      const orderRef = store.collection("orders").doc(orderId);
      const orderSnap = await tx.get(orderRef);
      let rtoRestocked = Boolean(shp.rtoRestocked);

      if (targetStatus === "RTO_DELIVERED_TO_STORE" && inspectionConfirmedForRestock && !rtoRestocked) {
        const itemsSnap = await tx.get(orderRef.collection("items"));
        for (const itemDoc of itemsSnap.docs) {
          const item = itemDoc.data();
          const pid = String(item.productId || "");
          const qty = Math.floor(Number(item.quantity || 0));
          if (!pid || qty <= 0) continue;
          const prodRef = store.collection("products").doc(pid);
          const prodSnap = await tx.get(prodRef);
          if (!prodSnap.exists) continue;
          const prod = prodSnap.data() || {};
          const beforeStock = Number(prod.stock || 0);
          const afterStock = Math.min(100_000, beforeStock + qty);
          tx.update(prodRef, {
            stock: afterStock,
            revision: Number(prod.revision || 0) + 1,
            updatedAt: FieldValue.serverTimestamp(),
          });
          tx.set(store.collection("inventory_movements").doc(), {
            productId: pid,
            sku: String(prod.sku || ""),
            productName: String(prod.name || pid),
            delta: qty,
            stockBefore: beforeStock,
            stockAfter: afterStock,
            reasonCode: "RTO_RESTOCK",
            note: `RTO inspected & restocked for ${shp.orderNumber || orderId}`,
            sourceRef: shipmentId,
            actorId: staff.uid,
            actorRole: staff.role,
            createdAt: FieldValue.serverTimestamp(),
          });
        }
        rtoRestocked = true;
      }

      tx.update(shpRef, {
        status: targetStatus,
        ...(typeof data.failureReasonCode === "string" ? { failureReasonCode: data.failureReasonCode.slice(0, 60) } : {}),
        rtoRestocked,
        revision: curRev + 1,
        updatedAt: FieldValue.serverTimestamp(),
      });
      tx.set(shpRef.collection("events").doc(), {
        status: targetStatus,
        eventType: "STATUS_CHANGED",
        description: note || `Shipment moved to ${targetStatus}`,
        actorRole: staff.role,
        createdAt: FieldValue.serverTimestamp(),
      });

      if (orderSnap.exists) {
        const orderRev = Number(orderSnap.data()?.revision || 0);
        if (["DISPATCHED", "IN_TRANSIT", "OUT_FOR_DELIVERY"].includes(targetStatus)) {
          tx.update(orderRef, { status: "Shipped", fulfillmentStage: "SHIPPED", revision: orderRev + 1, updatedAt: FieldValue.serverTimestamp() });
        } else if (targetStatus === "DELIVERED") {
          tx.update(orderRef, { status: "Delivered", fulfillmentStage: "DELIVERED", revision: orderRev + 1, updatedAt: FieldValue.serverTimestamp() });
        } else if (targetStatus === "RTO_DELIVERED_TO_STORE") {
          tx.update(orderRef, { status: "Cancelled", fulfillmentStage: "CANCELLED", revision: orderRev + 1, updatedAt: FieldValue.serverTimestamp() });
        }
      }

      writeAuditLogInTx(tx, store, {
        actorId: staff.uid,
        actorRole: staff.role,
        action: `SHIPMENT_${targetStatus}`,
        resourceType: "shipment",
        resourceId: shipmentId,
        metadata: note || `${currentStatus} -> ${targetStatus}`,
      });
    });

    return { ok: true };
  }
);

// --- 9. FAIL-CLOSED GST TAX PROFILE & FROZEN INVOICE ISSUANCE ---

export const upsertTaxProfile = onCall(
  { region: REGION, enforceAppCheck: ENFORCE_APP_CHECK },
  async (request) => {
    const store = db();
    const staff = await verifyLiveStaffAccess(store, request, { ownerOnly: true });
    const data = (request.data || {}) as Record<string, unknown>;
    const verificationStatus =
      data.verificationStatus === "VERIFIED_ACTIVE" ? "VERIFIED_ACTIVE" : "UNVERIFIED_BLOCKED";
    const gstin = String(data.gstin || "").trim().toUpperCase();
    const sellerStateCode = String(data.sellerStateCode || "24").trim();
    const invoicePrefix = String(data.invoicePrefix || "MB").trim().toUpperCase().replace(/[^A-Z0-9]/g, "").slice(0, 8);
    const caConfirmationAck = data.caConfirmationAck === true;

    if (verificationStatus === "VERIFIED_ACTIVE") {
      if (!GSTIN_REGEX.test(gstin) || gstin.includes("XXXXX")) {
        throw new HttpsError("invalid-argument", "Provide a valid 15-character GSTIN.");
      }
      if (!caConfirmationAck) {
        throw new HttpsError("failed-precondition", "Accountant/CA confirmation is required to activate GST invoicing.");
      }
      if (gstin.slice(0, 2) !== sellerStateCode) {
        throw new HttpsError("invalid-argument", "Seller state code must match the first 2 digits of GSTIN.");
      }
    }

    await store.runTransaction(async (tx) => {
      const ref = store.collection("store_settings").doc("tax_profile");
      const prevSnap = await tx.get(ref);
      const prevData = prevSnap.exists ? prevSnap.data() || {} : {};
      const nextPayload = {
        verificationStatus,
        gstin,
        legalTradeName: String(data.legalTradeName || "M B Infoware").trim().slice(0, 120),
        sellerStateCode,
        registrationScheme: String(data.registrationScheme || "REGULAR").trim().slice(0, 30),
        shippingTaxPolicy: String(data.shippingTaxPolicy || "COMPOSITE_PRINCIPAL_RATE").trim().slice(0, 40),
        invoicePrefix: invoicePrefix || "MB",
      };
      tx.set(ref, {
        ...nextPayload,
        updatedAt: FieldValue.serverTimestamp(),
      });
      writeAuditLogInTx(tx, store, {
        actorId: staff.uid,
        actorRole: staff.role,
        action: "TAX_PROFILE_UPDATED",
        resourceType: "store_settings",
        resourceId: "tax_profile",
        metadata: `Status: ${verificationStatus}`,
        previousState: {
          verificationStatus: prevData.verificationStatus ?? null,
          gstin: prevData.gstin ?? "",
          sellerStateCode: prevData.sellerStateCode ?? "",
        },
        newState: {
          verificationStatus,
          gstin,
          sellerStateCode,
          invoicePrefix: nextPayload.invoicePrefix,
        },
      });
    });

    return { ok: true };
  }
);

export const issueGstInvoice = onCall(
  { region: REGION, enforceAppCheck: ENFORCE_APP_CHECK },
  async (request) => {
    const store = db();
    const staff = await verifyLiveStaffAccess(store, request, {
      anyOfPermissions: ["ORDERS_MANAGE", "FINANCE_VIEW", "GST_VIEW"],
    });
    const data = (request.data || {}) as Record<string, unknown>;
    const orderId = String(data.orderId || "").trim();
    if (!orderId) throw new HttpsError("invalid-argument", "orderId is required.");

    const taxSnap = await store.collection("store_settings").doc("tax_profile").get();
    const taxProfile = taxSnap.data() || {};
    if (taxProfile.verificationStatus !== "VERIFIED_ACTIVE" || !GSTIN_REGEX.test(String(taxProfile.gstin || ""))) {
      throw new HttpsError(
        "failed-precondition",
        "Statutory GST invoicing is locked until a CA-verified GSTIN and tax profile are activated."
      );
    }

    const { fyLabel, counterDocId } = getIndianFinancialYearCode();
    const sellerStateCode = String(taxProfile.sellerStateCode || "24");
    const prefix = String(taxProfile.invoicePrefix || "MB").toUpperCase();

    const result = await store.runTransaction(async (tx) => {
      const orderRef = store.collection("orders").doc(orderId);
      const counterRef = store.collection("counters").doc(counterDocId);
      const [orderSnap, counterSnap, itemsSnap] = await Promise.all([
        tx.get(orderRef),
        tx.get(counterRef),
        tx.get(orderRef.collection("items")),
      ]);

      if (!orderSnap.exists) throw new HttpsError("not-found", "Order not found.");
      const order = orderSnap.data() || {};
      if (order.invoiceId) {
        return { invoiceId: String(order.invoiceId), invoiceNumber: String(order.invoiceNumber || "") };
      }
      if (order.status === "Cancelled") {
        throw new HttpsError("failed-precondition", "Cannot issue a GST invoice for a cancelled order.");
      }

      const nextSeq = Number(counterSnap.data()?.seq || 0) + 1;
      const invoiceNumber = `${prefix}/${fyLabel}/${String(nextSeq).padStart(4, "0")}`;
      const invoiceId = `inv_${orderId}`;

      const buyerGstin = String(order.customerGstin || "").trim().toUpperCase();
      const customerPincode = String(order.customerPincode || "");
      const placeOfSupplyStateCode = GSTIN_REGEX.test(buyerGstin)
        ? buyerGstin.slice(0, 2)
        : /^3[6-9]/.test(customerPincode)
          ? "24"
          : sellerStateCode;
      const isIntraState = placeOfSupplyStateCode === sellerStateCode;

      const lines = itemsSnap.docs.map((doc) => {
        const item = doc.data();
        const qty = Math.max(1, Number(item.quantity || 1));
        const unitPrice = Number(item.price || 0);
        const gstRateBp = Number(item.gstRateBp || 1800);
        const tax = computeGstLinePaise(unitPrice, qty, gstRateBp, isIntraState);
        return {
          productId: String(item.productId || ""),
          productName: String(item.productName || "Product"),
          hsnCode: String(item.hsnCode || ""),
          quantity: qty,
          unitPriceInr: unitPrice,
          gstRateBp,
          ...tax,
        };
      });

      tx.set(counterRef, { seq: nextSeq, updatedAt: FieldValue.serverTimestamp() }, { merge: true });
      tx.set(store.collection("invoices").doc(invoiceId), {
        invoiceId,
        invoiceNumber,
        invoiceType: buyerGstin ? "B2B_TAX_INVOICE" : "B2C_TAX_INVOICE",
        orderId,
        orderNumber: String(order.orderNumber || orderId),
        userId: String(order.userId || ""),
        supplyType: isIntraState ? "INTRA_STATE" : "INTER_STATE",
        placeOfSupplyStateCode,
        sellerSnapshot: {
          legalTradeName: String(taxProfile.legalTradeName || "M B Infoware"),
          gstin: String(taxProfile.gstin),
          stateCode: sellerStateCode,
        },
        buyerSnapshot: {
          name: String(order.customerName || ""),
          gstin: buyerGstin,
          address: String(order.customerAddress || ""),
          city: String(order.customerCity || ""),
          pincode: customerPincode,
        },
        lines,
        shippingInr: Number(order.shipping || 0),
        grandTotalInr: Number(order.total || 0),
        createdAt: FieldValue.serverTimestamp(),
      });

      tx.update(orderRef, {
        invoiceId,
        invoiceNumber,
        revision: Number(order.revision || 0) + 1,
        updatedAt: FieldValue.serverTimestamp(),
      });

      writeAuditLogInTx(tx, store, {
        actorId: staff.uid,
        actorRole: staff.role,
        action: "GST_INVOICE_ISSUED",
        resourceType: "invoice",
        resourceId: invoiceId,
        metadata: `${invoiceNumber} for ${order.orderNumber || orderId}`,
      });

      return { invoiceId, invoiceNumber };
    });

    return { ok: true, ...result };
  }
);
