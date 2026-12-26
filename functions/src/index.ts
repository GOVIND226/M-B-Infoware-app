import { randomBytes } from "node:crypto";
import { initializeApp } from "firebase-admin/app";
import { getAuth } from "firebase-admin/auth";
import { FieldValue, getFirestore, Timestamp } from "firebase-admin/firestore";
import { getMessaging } from "firebase-admin/messaging";
import { CallableRequest, HttpsError, onCall } from "firebase-functions/v2/https";
import {
  onDocumentCreated,
  onDocumentDeleted,
  onDocumentWritten,
} from "firebase-functions/v2/firestore";
import {
  buildAdminLowStockEmail,
  buildAdminNewOrderEmail,
  buildAdminOrderCancelledEmail,
  buildAdminQuoteRequestEmail,
  buildCustomerAccountDeletedEmail,
  buildCustomerOrderCancelledEmail,
  buildCustomerOrderPlacedEmail,
  buildCustomerOrderStatusEmail,
  buildCustomerWelcomeEmail,
  OrderEmailData,
  OrderEmailItem,
} from "./emailTemplates";
import {
  EMAIL_SECRETS,
  resolveAdminAlertRecipients,
  sendIdempotentEmail,
  shouldTriggerLowStockAlert,
} from "./mailer";
import {
  BOOTSTRAP_OWNER_EMAIL,
  CANONICAL_ADMIN_PERMISSIONS,
  sanitizePermissionsMap,
  StaffRole,
  verifyLiveStaffAccess,
  writeAuditLog,
} from "./adminAuthAndAudit";

export {
  transitionOrderState,
  verifyCodPaymentCollection,
  adjustProductStock,
  manageStockReservation,
  upsertProductMetadata,
  updateProductPricing,
  respondToQuote,
  updateContactInquiryStatus,
  updateServiceAreaConfig,
  upsertCourierProviders,
  createManualShipment,
  updateManualShipmentDetails,
  generateAndStoreShipmentLabel,
  updateManualShipmentStatus,
  upsertTaxProfile,
  issueGstInvoice,
} from "./adminOperations";

export {
  upsertSupplier,
  savePurchaseOrder,
  recordGoodsReceivedNote,
  recordPurchaseInvoice,
  recordSupplierPayment,
} from "./purchasingOperations";

export {
  saveStorefrontDraft,
  publishStorefrontConfig,
  rollbackStorefrontConfig,
  upsertStorefrontCampaign,
  deleteStorefrontCampaign,
  upsertStoreGeneralAndOperationsSettings,
  recordAdminAuthEvent,
} from "./storefrontAndSettingsOperations";

export {
  upsertCustomerProfile,
  updateCustomerCreditPolicy,
  recordCustomerLedgerEntry,
  createStaffQuote,
} from "./customerAndQuoteOperations";

export {
  issueGstCreditOrDebitNote,
  updateInvoiceComplianceRefs,
} from "./gstAndFinanceOperations";

export {
  onOrderWrittenAnalyticsRollup,
  runAnalyticsReconciliation,
  scheduledAnalyticsIntegrityCheck,
} from "./analyticsEngine";

initializeApp();

const DATABASE_ID = process.env.FIRESTORE_DATABASE_ID || "(default)";
const REGION = "asia-south1";
const ENFORCE_APP_CHECK = process.env.ENFORCE_APP_CHECK === "true";
const FREE_SHIPPING_THRESHOLD = 5000;
const FLAT_SHIPPING_FEE = 149;
const MAX_ORDERS_PER_HOUR = 5;
const GSTIN_REGEX = /^[0-9]{2}[A-Z]{5}[0-9]{4}[A-Z][1-9A-Z]Z[0-9A-Z]$/;
const EMAIL_REGEX = /^[^\s@]+@[^\s@]+\.[^\s@]+$/;
const INDIAN_PINCODE_REGEX = /^[1-9][0-9]{5}$/;
const DEFAULT_ALLOWED_PINCODES = ["363001", "363002", "363020", "363030", "363035"];

function db() {
  return DATABASE_ID === "(default)" ? getFirestore() : getFirestore(DATABASE_ID);
}

interface OrderCartInput {
  productId: string;
  quantity: number;
}

// --- RBAC & AUDIT LOGGING HELPERS ---

async function requireOwnerAuth(request: CallableRequest<unknown>): Promise<{ uid: string; role: "OWNER" }> {
  const staff = await verifyLiveStaffAccess(db(), request, { ownerOnly: true });
  return { uid: staff.uid, role: "OWNER" };
}

async function requireStaffOrOwnerAuth(
  request: CallableRequest<unknown>,
  allowMustChangePassword = false
): Promise<{ uid: string; role: StaffRole; permissions: Record<string, boolean> }> {
  const staff = await verifyLiveStaffAccess(db(), request, { allowMustChangePassword });
  return { uid: staff.uid, role: staff.role, permissions: staff.permissions };
}

async function logAdminAudit(params: {
  actorId: string;
  actorRole: StaffRole;
  action: string;
  resourceType: string;
  resourceId: string;
  metadata?: string;
}): Promise<void> {
  await writeAuditLog(db(), params);
}

function generateTemporaryPassword(): string {
  const alphabet = "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz23456789";
  const bytes = randomBytes(10);
  let suffix = "";
  for (let i = 0; i < bytes.length; i++) {
    suffix += alphabet[bytes[i] % alphabet.length];
  }
  return `MB@${suffix}`;
}

// --- FCM PUSH DISPATCH HELPERS ---

async function sendPushToTokenDocs(
  tokenDocs: FirebaseFirestore.QueryDocumentSnapshot[],
  title: string,
  body: string,
  targetPage: string,
  channelId: string
): Promise<void> {
  const seenTokens = new Set<string>();
  const validEntries = tokenDocs
    .map((doc) => ({ ref: doc.ref, token: String(doc.data().token || "").trim() }))
    .filter((entry) => {
      if (entry.token.length < 20 || seenTokens.has(entry.token)) return false;
      seenTokens.add(entry.token);
      return true;
    });

  if (validEntries.length === 0) return;

  for (let i = 0; i < validEntries.length; i += 450) {
    const chunk = validEntries.slice(i, i + 450);
    const response = await getMessaging().sendEachForMulticast({
      tokens: chunk.map((c) => c.token),
      notification: { title, body },
      data: {
        target_page: targetPage,
        title,
        body,
      },
      android: {
        priority: "high",
        notification: {
          channelId,
          sound: "default",
        },
      },
    });

    const staleRefs: FirebaseFirestore.DocumentReference[] = [];
    response.responses.forEach((res, idx) => {
      const code = res.error?.code || "";
      if (
        code === "messaging/registration-token-not-registered" ||
        code === "messaging/invalid-registration-token"
      ) {
        staleRefs.push(chunk[idx].ref);
      }
    });

    if (staleRefs.length > 0) {
      const batch = db().batch();
      staleRefs.forEach((ref) => batch.delete(ref));
      await batch.commit();
    }
  }
}

async function notifyCustomer(
  userId: string,
  title: string,
  body: string,
  targetPage: "ORDERS" | "QUOTES",
  channelId: "mb_order_updates" | "mb_quote_updates"
): Promise<void> {
  if (!userId || userId.startsWith("deleted_")) return;
  const snap = await db().collection("users").doc(userId).collection("fcm_tokens").limit(10).get();
  if (snap.empty) return;
  await sendPushToTokenDocs(snap.docs, title, body, targetPage, channelId);
}

async function notifyActiveStaff(title: string, body: string, targetPage: string): Promise<void> {
  const store = db();
  const adminsSnap = await store.collection("admins").limit(40).get();
  const allTokenDocs: FirebaseFirestore.QueryDocumentSnapshot[] = [];

  for (const adminDoc of adminsSnap.docs) {
    if (adminDoc.data().active === false) continue;
    const tokSnap = await adminDoc.ref.collection("fcm_tokens").limit(8).get();
    allTokenDocs.push(...tokSnap.docs);
  }

  // Fallback: also include verified bootstrap owner tokens under /users/{ownerUid}/fcm_tokens
  // so the Owner still receives push alerts even before /admins is synced.
  if (allTokenDocs.length === 0) {
    const ownerAuth = await getAuth()
      .getUserByEmail(BOOTSTRAP_OWNER_EMAIL)
      .catch(() => null);
    if (ownerAuth?.uid) {
      const ownerUserTokens = await store
        .collection("users")
        .doc(ownerAuth.uid)
        .collection("fcm_tokens")
        .limit(8)
        .get();
      allTokenDocs.push(...ownerUserTokens.docs);
    }
  }

  if (allTokenDocs.length === 0) return;
  await sendPushToTokenDocs(allTokenDocs, title, body, targetPage, "mb_admin_alerts");
}

// --- 1. AUTHORITATIVE SERVER-SIDE CHECKOUT & STOCK ENGINE ---

export const placeOrder = onCall(
  { region: REGION, enforceAppCheck: ENFORCE_APP_CHECK },
  async (request) => {
    const uid = request.auth?.uid;
    if (!uid) {
      throw new HttpsError("unauthenticated", "Please sign in with Google to place an order.");
    }

    const data = (request.data || {}) as Record<string, unknown>;
    const rawItems: OrderCartInput[] = Array.isArray(data.items) ? (data.items as OrderCartInput[]) : [];
    if (rawItems.length === 0 || rawItems.length > 50) {
      throw new HttpsError("invalid-argument", "Cart must contain between 1 and 50 distinct items.");
    }

    const customerName = String(data.customerName || "").trim().slice(0, 100);
    const customerEmail = String(data.customerEmail || "").trim().slice(0, 160);
    const customerPhone = String(data.customerPhone || "").trim().slice(0, 25);
    const customerAddress = String(data.customerAddress || "").trim().slice(0, 260);
    const customerCity = String(data.customerCity || "").trim().slice(0, 80);
    const customerPincode = String(data.customerPincode || "").trim().slice(0, 12);
    const deliveryNote = String(data.deliveryNote || "").trim().slice(0, 200);
    const customerGstin = String(data.customerGstin || "").trim().toUpperCase();
    const idempotencyKey = String(data.idempotencyKey || "").replace(/[^a-zA-Z0-9_-]/g, "").slice(0, 64);

    if (!customerName || !customerEmail || customerPhone.length < 6 || customerAddress.length < 3 || !INDIAN_PINCODE_REGEX.test(customerPincode)) {
      throw new HttpsError("invalid-argument", "Complete delivery name, email, phone, address, and a valid 6-digit pincode are required.");
    }
    if (customerGstin && (!GSTIN_REGEX.test(customerGstin) || customerGstin.includes("XXXXX"))) {
      throw new HttpsError("invalid-argument", "Invalid 15-character buyer GSTIN.");
    }

    // Validate requested cart items up front before any Firestore reads
    const parsedLines: Array<{ productId: string; quantity: number }> = [];
    for (const line of rawItems) {
      const pid = String(line.productId || "").trim();
      const qty = Math.floor(Number(line.quantity || 0));
      if (!pid || qty < 1 || qty > 50) {
        throw new HttpsError("invalid-argument", "Invalid item quantity.");
      }
      parsedLines.push({ productId: pid, quantity: qty });
    }

    const store = db();
    const oneHourAgo = Timestamp.fromMillis(Date.now() - 60 * 60 * 1000);

    // Parallelize independent pre-transaction reads to minimize checkout latency
    const [serviceAreasSnap, recentSnap] = await Promise.all([
      store.collection("store_settings").doc("service_areas").get(),
      store
        .collection("orders")
        .where("userId", "==", uid)
        .where("createdAt", ">=", oneHourAgo)
        .orderBy("createdAt", "desc")
        .limit(MAX_ORDERS_PER_HOUR + 1)
        .get(),
    ]);

    const serviceAreas = serviceAreasSnap.exists ? (serviceAreasSnap.data() || {}) : {};
    const strictZoneLock = serviceAreas.strictZoneLock !== false;
    if (strictZoneLock) {
      const allowedList = Array.isArray(serviceAreas.allowedPincodes)
        ? serviceAreas.allowedPincodes.map((p: unknown) => String(p || "").trim())
        : DEFAULT_ALLOWED_PINCODES;
      const zones = Array.isArray(serviceAreas.zones) ? (serviceAreas.zones as Array<Record<string, unknown>>) : [];
      const matchedZone = zones.some((z) => {
        if (z.active === false) return false;
        const exact = Array.isArray(z.exactPincodes) ? z.exactPincodes.map((p: unknown) => String(p || "").trim()) : [];
        const prefixes = Array.isArray(z.pincodePrefixes) ? z.pincodePrefixes.map((p: unknown) => String(p || "").trim()).filter(Boolean) : [];
        return exact.includes(customerPincode) || prefixes.some((pref) => customerPincode.startsWith(pref));
      });
      if (!allowedList.includes(customerPincode) && !matchedZone) {
        const banner = String(
          serviceAreas.serviceSummaryBanner ||
            "Currently delivering in Surendranagar (363001), Surendranagar GIDC (363002), Ratanpar & Joravarnagar (363020), Wadhwan (363030), and Wadhwan GIDC (363035)."
        );
        throw new HttpsError(
          "failed-precondition",
          `Delivery to pincode ${customerPincode} is not currently active. ${banner}`
        );
      }
    }

    if (recentSnap.size >= MAX_ORDERS_PER_HOUR) {
      throw new HttpsError(
        "resource-exhausted",
        "Order limit reached. Please wait before placing another order or call +91 9426218263."
      );
    }

    const uniquePids = Array.from(new Set(parsedLines.map((l) => l.productId)));

    return store.runTransaction(async (tx) => {
      const counterRef = store.collection("counters").doc("invoices");
      const existingOrderRef = idempotencyKey ? store.collection("orders").doc(`ord_${idempotencyKey}`) : null;
      const prodRefs = uniquePids.map((pid) => store.collection("products").doc(pid));

      // Batch all transaction reads into a single round-trip via tx.getAll
      const refsToRead = existingOrderRef ? [existingOrderRef, counterRef, ...prodRefs] : [counterRef, ...prodRefs];
      const snaps = await tx.getAll(...refsToRead);

      let offset = 0;
      if (existingOrderRef) {
        const existingOrder = snaps[offset++];
        if (existingOrder.exists) {
          const ex = existingOrder.data() || {};
          return {
            orderId: existingOrder.id,
            orderNumber: String(ex.orderNumber || ""),
            status: String(ex.status || "Placed"),
            paymentMethod: String(ex.paymentMethod || "Cash on Delivery"),
            deliveryNote: ex.deliveryNote ? String(ex.deliveryNote) : null,
            customerGstin: ex.customerGstin ? String(ex.customerGstin) : null,
            subtotal: Number(ex.subtotal || 0),
            gst: Number(ex.gst || 0),
            shipping: Number(ex.shipping || 0),
            total: Number(ex.total || 0),
            itemsCount: Number(ex.itemsCount || 0),
            itemsSummary: String(ex.itemsSummary || ""),
            customerName: String(ex.customerName || customerName),
            customerEmail: String(ex.customerEmail || customerEmail),
            customerPhone: String(ex.customerPhone || customerPhone),
            customerAddress: String(ex.customerAddress || customerAddress),
            customerCity: String(ex.customerCity || customerCity),
            customerPincode: String(ex.customerPincode || customerPincode),
          };
        }
      }

      const counterSnap = snaps[offset++];
      const nextSeq = Number(counterSnap.data()?.seq || 1000) + 1;

      const prodDataById = new Map<string, FirebaseFirestore.DocumentData>();
      const remainingStockById = new Map<string, number>();
      uniquePids.forEach((pid, i) => {
        const snap = snaps[offset + i];
        const prod = snap.data();
        if (!snap.exists || !prod || prod.active !== true) {
          throw new HttpsError("failed-precondition", `Product ${pid} is no longer available.`);
        }
        prodDataById.set(pid, prod);
        remainingStockById.set(pid, Number(prod.stock || 0));
      });

      let grossItemsTotal = 0;
      let itemsCount = 0;
      const verifiedLines: Array<{
        productId: string;
        productName: string;
        category: string;
        price: number;
        quantity: number;
        newStock: number;
      }> = [];

      for (const line of parsedLines) {
        const pid = line.productId;
        const qty = line.quantity;
        const prod = prodDataById.get(pid)!;
        const liveStock = remainingStockById.get(pid)!;
        if (liveStock < qty) {
          throw new HttpsError("failed-precondition", `Only ${liveStock} unit(s) left in stock for ${prod.name}.`);
        }
        const authoritativePrice = Number(prod.price || 0);
        if (authoritativePrice < 1) {
          throw new HttpsError("internal", `Invalid catalog price for ${prod.name}.`);
        }
        const newStock = liveStock - qty;
        remainingStockById.set(pid, newStock);

        grossItemsTotal += authoritativePrice * qty;
        itemsCount += qty;
        verifiedLines.push({
          productId: pid,
          productName: String(prod.name || "Product").slice(0, 120),
          category: String(prod.category || "Printers").slice(0, 40),
          price: authoritativePrice,
          quantity: qty,
          newStock,
        });
      }

      const subtotal = Math.max(1, Math.round((grossItemsTotal * 100) / 118));
      const gst = Math.round(subtotal * 0.18);
      const shipping = subtotal >= FREE_SHIPPING_THRESHOLD ? 0 : FLAT_SHIPPING_FEE;
      const total = subtotal + gst + shipping;

      const fyYear = new Date().getFullYear();
      const orderNumber = `ORD-${fyYear}-${String(nextSeq).padStart(5, "0")}`;
      const orderId = idempotencyKey ? `ord_${idempotencyKey}` : `ord_${fyYear}_${nextSeq}`;
      const itemsSummary = verifiedLines.map((l) => `${l.productName} x${l.quantity}`).join(", ").slice(0, 390);

      tx.set(counterRef, { seq: nextSeq, updatedAt: FieldValue.serverTimestamp() }, { merge: true });

      const orderRef = store.collection("orders").doc(orderId);
      const orderPayload: Record<string, unknown> = {
        userId: uid,
        orderNumber,
        status: "Placed",
        fulfillmentStage: "PLACED",
        paymentMethod: "Cash on Delivery",
        paymentStatus: "COD_PENDING",
        revision: 1,
        subtotal,
        gst,
        shipping,
        total,
        itemsCount,
        itemsSummary,
        customerName,
        customerEmail,
        customerPhone,
        customerAddress,
        customerCity,
        customerPincode,
        createdAt: FieldValue.serverTimestamp(),
        updatedAt: FieldValue.serverTimestamp(),
      };
      if (deliveryNote) {
        orderPayload.deliveryNote = deliveryNote;
      }
      if (customerGstin) {
        orderPayload.customerGstin = customerGstin;
      }
      tx.set(orderRef, orderPayload);

      verifiedLines.forEach((line, idx) => {
        tx.update(store.collection("products").doc(line.productId), {
          stock: line.newStock,
          updatedAt: FieldValue.serverTimestamp(),
        });
        tx.set(orderRef.collection("items").doc(`item_${idx + 1}`), {
          userId: uid,
          orderId,
          productId: line.productId,
          productName: line.productName,
          category: line.category,
          price: line.price,
          quantity: line.quantity,
          createdAt: FieldValue.serverTimestamp(),
        });
        tx.delete(store.collection("users").doc(uid).collection("cart").doc(line.productId));
      });

      return {
        orderId,
        orderNumber,
        status: "Placed",
        paymentMethod: "Cash on Delivery",
        deliveryNote: deliveryNote || null,
        customerGstin: customerGstin || null,
        subtotal,
        gst,
        shipping,
        total,
        itemsCount,
        itemsSummary,
        customerName,
        customerEmail,
        customerPhone,
        customerAddress,
        customerCity,
        customerPincode,
      };
    });
  }
);

export const cancelOrder = onCall(
  { region: REGION, enforceAppCheck: ENFORCE_APP_CHECK },
  async (request) => {
    const uid = request.auth?.uid;
    if (!uid) {
      throw new HttpsError("unauthenticated", "Authentication required.");
    }
    const data = (request.data || {}) as Record<string, unknown>;
    const orderId = String(data.orderId || "").trim();
    if (!orderId) {
      throw new HttpsError("invalid-argument", "orderId is required.");
    }

    const store = db();
    await store.runTransaction(async (tx) => {
      const orderRef = store.collection("orders").doc(orderId);
      const orderSnap = await tx.get(orderRef);
      const order = orderSnap.data();
      if (!orderSnap.exists || !order || order.userId !== uid) {
        throw new HttpsError("not-found", "Order not found.");
      }
      if (order.status !== "Placed") {
        throw new HttpsError("failed-precondition", "Only orders in 'Placed' status can be cancelled.");
      }
      const itemsSnap = await tx.get(orderRef.collection("items"));
      for (const itemDoc of itemsSnap.docs) {
        const item = itemDoc.data();
        const prodRef = store.collection("products").doc(String(item.productId));
        const prodSnap = await tx.get(prodRef);
        if (prodSnap.exists) {
          tx.update(prodRef, {
            stock: Number(prodSnap.data()?.stock || 0) + Number(item.quantity || 0),
            updatedAt: FieldValue.serverTimestamp(),
          });
        }
      }
      tx.update(orderRef, {
        status: "Cancelled",
        updatedAt: FieldValue.serverTimestamp(),
      });
    });

    return { ok: true };
  }
);

// --- 2. CASCADING ACCOUNT DELETION (PLAY POLICY & INDIA DPDP ACT) ---

export const deleteUserAccount = onCall(
  { region: REGION, enforceAppCheck: ENFORCE_APP_CHECK, secrets: EMAIL_SECRETS },
  async (request) => {
    const uid = request.auth?.uid;
    if (!uid) {
      throw new HttpsError("unauthenticated", "Please sign in again before deleting your account.");
    }

    const store = db();
    const userRef = store.collection("users").doc(uid);
    const [userProfileSnap, authUser] = await Promise.all([
      userRef.get().catch(() => null),
      getAuth()
        .getUser(uid)
        .catch(() => null),
    ]);
    const profileData = userProfileSnap?.data() || {};
    const targetEmail = String(
      authUser?.email || request.auth?.token.email || profileData.email || ""
    ).trim();
    const targetName = String(
      profileData.name || authUser?.displayName || request.auth?.token.name || "Customer"
    ).trim();

    const subcollections = [
      "addresses",
      "cart",
      "wishlist",
      "security_logs",
      "ai_chat_messages",
      "meta",
      "fcm_tokens",
    ];

    for (const sub of subcollections) {
      const snap = await userRef.collection(sub).get();
      for (let i = 0; i < snap.docs.length; i += 400) {
        const batch = store.batch();
        snap.docs.slice(i, i + 400).forEach((d) => batch.delete(d.ref));
        await batch.commit();
      }
    }

    for (const col of ["quotes", "contacts"]) {
      const snap = await store.collection(col).where("userId", "==", uid).get();
      for (let i = 0; i < snap.docs.length; i += 400) {
        const batch = store.batch();
        snap.docs.slice(i, i + 400).forEach((d) => batch.delete(d.ref));
        await batch.commit();
      }
    }

    const ordersSnap = await store.collection("orders").where("userId", "==", uid).get();
    for (let i = 0; i < ordersSnap.docs.length; i += 400) {
      const batch = store.batch();
      ordersSnap.docs.slice(i, i + 400).forEach((d) => {
        batch.update(d.ref, {
          userId: `deleted_${uid.slice(0, 8)}`,
          customerEmail: "deleted@redacted.invalid",
          customerPhone: "REDACTED",
          updatedAt: FieldValue.serverTimestamp(),
        });
      });
      await batch.commit();
    }

    await userRef.delete();
    await getAuth().deleteUser(uid);

    if (targetEmail) {
      await sendIdempotentEmail(store, {
        dispatchKey: `acct_deleted_${uid}`,
        category: "ACCOUNT_DELETED",
        to: targetEmail,
        email: buildCustomerAccountDeletedEmail({
          name: targetName,
          email: targetEmail,
        }),
      });
    }

    return { deleted: true };
  }
);

// --- 3. AUTHENTIC PRODUCT REVIEW AGGREGATION ---

export const onProductReviewWritten = onDocumentWritten(
  {
    document: "products/{productId}/reviews/{reviewId}",
    database: DATABASE_ID,
    region: REGION,
  },
  async (event) => {
    const productId = event.params.productId;
    const reviewId = event.params.reviewId;
    const store = db();

    const afterData = event.data?.after.data();
    if (afterData) {
      const deliveredSnap = await store
        .collection("orders")
        .where("userId", "==", reviewId)
        .where("status", "==", "Delivered")
        .limit(20)
        .get();
      let isVerified = false;
      for (const orderDoc of deliveredSnap.docs) {
        const itemHit = await orderDoc.ref.collection("items").where("productId", "==", productId).limit(1).get();
        if (!itemHit.empty) {
          isVerified = true;
          break;
        }
      }
      if (Boolean(afterData.verifiedBuyer) !== isVerified) {
        await event.data!.after.ref.update({ verifiedBuyer: isVerified });
      }
    }

    const allReviews = await store.collection("products").doc(productId).collection("reviews").get();
    const reviewCount = allReviews.size;
    const avgRating =
      reviewCount === 0
        ? 0
        : Math.round(
            (allReviews.docs.reduce((acc, d) => acc + Number(d.data().rating || 0), 0) / reviewCount) * 10
          ) / 10;

    await store.collection("products").doc(productId).update({
      rating: avgRating,
      reviewCount,
      updatedAt: FieldValue.serverTimestamp(),
    });
  }
);

// --- 4. TRANSACTIONAL FCM PUSH & NODEMAILER EMAIL NOTIFICATIONS (CUSTOMER & ADMIN) ---

function mapOrderDocToEmailData(orderId: string, raw: Record<string, unknown>): OrderEmailData {
  return {
    orderId,
    orderNumber: String(raw.orderNumber || orderId),
    status: String(raw.status || "Placed"),
    paymentMethod: String(raw.paymentMethod || "Cash on Delivery"),
    subtotal: Number(raw.subtotal || 0),
    gst: Number(raw.gst || 0),
    shipping: Number(raw.shipping || 0),
    total: Number(raw.total || 0),
    itemsCount: Number(raw.itemsCount || 1),
    itemsSummary: String(raw.itemsSummary || ""),
    customerName: String(raw.customerName || "Customer"),
    customerEmail: String(raw.customerEmail || ""),
    customerPhone: String(raw.customerPhone || ""),
    customerAddress: String(raw.customerAddress || ""),
    customerCity: String(raw.customerCity || "Surendranagar"),
    customerPincode: String(raw.customerPincode || ""),
    deliveryNote: raw.deliveryNote ? String(raw.deliveryNote) : undefined,
    customerGstin: raw.customerGstin ? String(raw.customerGstin) : undefined,
  };
}

async function fetchOrderLineItemsForEmail(orderId: string): Promise<OrderEmailItem[]> {
  const snap = await db()
    .collection("orders")
    .doc(orderId)
    .collection("items")
    .limit(60)
    .get()
    .catch(() => null);
  if (!snap || snap.empty) return [];
  return snap.docs.map((doc) => {
    const d = doc.data();
    return {
      productName: String(d.productName || "Product"),
      category: d.category ? String(d.category) : undefined,
      price: Number(d.price || 0),
      quantity: Math.max(1, Number(d.quantity || 1)),
    };
  });
}

export const onUserProfileCreated = onDocumentCreated(
  {
    document: "users/{userId}",
    database: DATABASE_ID,
    region: REGION,
    secrets: EMAIL_SECRETS,
  },
  async (event) => {
    const data = event.data?.data();
    if (!data) return;
    const userId = event.params.userId;
    const email = String(data.email || "").trim();
    const name = String(data.name || "Customer").trim();
    if (!email) return;

    await sendIdempotentEmail(db(), {
      dispatchKey: `acct_welcome_${userId}`,
      category: "WELCOME",
      to: email,
      email: buildCustomerWelcomeEmail({ name, email }),
    });
  }
);

export const onUserProfileDeleted = onDocumentDeleted(
  {
    document: "users/{userId}",
    database: DATABASE_ID,
    region: REGION,
    secrets: EMAIL_SECRETS,
  },
  async (event) => {
    const data = event.data?.data();
    if (!data) return;
    const userId = event.params.userId;
    const email = String(data.email || "").trim();
    const name = String(data.name || "Customer").trim();
    if (!email) return;

    // Shares the same dispatchKey as deleteUserAccount so client-side fallback deletions
    // still send the confirmation email without ever duplicating when deleteUserAccount ran.
    await sendIdempotentEmail(db(), {
      dispatchKey: `acct_deleted_${userId}`,
      category: "ACCOUNT_DELETED",
      to: email,
      email: buildCustomerAccountDeletedEmail({ name, email }),
    });
  }
);

export const onOrderWrittenNotify = onDocumentWritten(
  {
    document: "orders/{orderId}",
    database: DATABASE_ID,
    region: REGION,
    secrets: EMAIL_SECRETS,
  },
  async (event) => {
    const before = event.data?.before.data();
    const after = event.data?.after.data();
    if (!after) return;

    const orderId = event.params.orderId;
    const store = db();
    const orderData = mapOrderDocToEmailData(orderId, after);
    const orderNumber = orderData.orderNumber;
    const totalInr = `₹${Number(orderData.total || 0).toLocaleString("en-IN")}`;
    const adminRecipients = resolveAdminAlertRecipients();

    if (!before) {
      const items = await fetchOrderLineItemsForEmail(orderId);
      await Promise.allSettled([
        ...(typeof after.userId === "string"
          ? [
              notifyCustomer(
                after.userId,
                `Order Confirmed: ${orderNumber}`,
                `We received your order (${totalInr} • Cash on Delivery) and are preparing it for dispatch!`,
                "ORDERS",
                "mb_order_updates"
              ),
            ]
          : []),
        notifyActiveStaff(
          `New Order ${orderNumber} (${totalInr})`,
          `${orderData.customerName} • ${orderData.itemsSummary}`.slice(0, 140),
          "ORDERS"
        ),
        sendIdempotentEmail(store, {
          dispatchKey: `order_placed_cust_${orderId}`,
          category: "CUSTOMER_ORDER_PLACED",
          to: orderData.customerEmail,
          email: buildCustomerOrderPlacedEmail(orderData, items),
        }),
        sendIdempotentEmail(store, {
          dispatchKey: `order_placed_admin_${orderId}`,
          category: "ADMIN_NEW_ORDER",
          to: adminRecipients,
          email: buildAdminNewOrderEmail(orderData, items),
        }),
      ]);
      return;
    }

    if (before.status !== after.status) {
      const statusMessages: Record<string, string> = {
        Processing: `Your order ${orderNumber} is being packed at M B Infoware.`,
        Shipped: `Your order ${orderNumber} (${totalInr}) is out for delivery!`,
        Delivered: `Order ${orderNumber} has been delivered. Thank you for shopping with M B Infoware!`,
        Cancelled: `Order ${orderNumber} has been cancelled.`,
      };
      const body = statusMessages[String(after.status)];
      const tasks: Array<Promise<unknown>> = [];

      if (body && typeof after.userId === "string") {
        tasks.push(
          notifyCustomer(
            after.userId,
            `Order ${after.status}: ${orderNumber}`,
            body,
            "ORDERS",
            "mb_order_updates"
          )
        );
      }

      if (after.status === "Cancelled") {
        tasks.push(
          notifyActiveStaff(
            `Order Cancelled: ${orderNumber}`,
            `${orderData.customerName} cancelled ${orderNumber}.`,
            "ORDERS"
          ),
          sendIdempotentEmail(store, {
            dispatchKey: `order_cancel_cust_${orderId}`,
            category: "CUSTOMER_ORDER_CANCELLED",
            to: orderData.customerEmail,
            email: buildCustomerOrderCancelledEmail(orderData),
          }),
          sendIdempotentEmail(store, {
            dispatchKey: `order_cancel_admin_${orderId}`,
            category: "ADMIN_ORDER_CANCELLED",
            to: adminRecipients,
            email: buildAdminOrderCancelledEmail(orderData),
          })
        );
      } else {
        const statusEmail = buildCustomerOrderStatusEmail(orderData);
        if (statusEmail) {
          tasks.push(
            sendIdempotentEmail(store, {
              dispatchKey: `order_status_${orderId}_${orderData.status}`,
              category: "CUSTOMER_ORDER_STATUS",
              to: orderData.customerEmail,
              email: statusEmail,
            })
          );
        }
      }

      await Promise.allSettled(tasks);
    }
  }
);

export const onQuoteWrittenNotify = onDocumentWritten(
  {
    document: "quotes/{quoteId}",
    database: DATABASE_ID,
    region: REGION,
    secrets: EMAIL_SECRETS,
  },
  async (event) => {
    const before = event.data?.before.data();
    const after = event.data?.after.data();
    if (!after) return;

    const quoteId = event.params.quoteId;
    const productName = String(after.productName || "Product");
    const qty = Number(after.quantity || 1);

    if (!before) {
      await Promise.allSettled([
        notifyActiveStaff(
          `New Bulk Quote Request (${qty} units)`,
          `${productName} • ${after.customerName || ""}`.slice(0, 140),
          "QUOTES"
        ),
        sendIdempotentEmail(db(), {
          dispatchKey: `quote_req_admin_${quoteId}`,
          category: "ADMIN_QUOTE_REQUEST",
          to: resolveAdminAlertRecipients(),
          email: buildAdminQuoteRequestEmail({
            quoteId,
            productId: String(after.productId || ""),
            productName,
            customerName: String(after.customerName || "Customer"),
            email: String(after.email || ""),
            phone: String(after.phone || ""),
            quantity: qty,
            notes: after.notes ? String(after.notes) : undefined,
          }),
        }),
      ]);
      return;
    }

    const priceUpdated = before.quotedUnitPrice !== after.quotedUnitPrice && typeof after.quotedUnitPrice === "number";
    const statusSent = before.status !== after.status && (after.status === "Quote Sent" || after.status === "Quoted");

    if ((priceUpdated || statusSent) && typeof after.userId === "string") {
      const priceText =
        typeof after.quotedUnitPrice === "number"
          ? `₹${Number(after.quotedUnitPrice).toLocaleString("en-IN")}/unit`
          : "Ready to review";
      await notifyCustomer(
        after.userId,
        `Bulk Quote Ready: ${productName}`,
        `M B Infoware sent pricing (${priceText} for ${qty} units). Tap to view & accept.`,
        "QUOTES",
        "mb_quote_updates"
      );
    } else if (before.status !== "Accepted" && after.status === "Accepted") {
      await notifyActiveStaff(
        `Bulk Quote Accepted!`,
        `${after.customerName || "Customer"} accepted the quote for ${qty}x ${productName}.`,
        "QUOTES"
      );
    }
  }
);

export const onProductStockWrittenAlert = onDocumentWritten(
  {
    document: "products/{productId}",
    database: DATABASE_ID,
    region: REGION,
    secrets: EMAIL_SECRETS,
  },
  async (event) => {
    const before = event.data?.before.data();
    const after = event.data?.after.data();
    if (!before || !after) return;

    const beforeStock = Number(before.stock ?? 0);
    const afterStock = Number(after.stock ?? 0);
    const isActive = after.active !== false;

    const alertKind = shouldTriggerLowStockAlert(beforeStock, afterStock, isActive);
    if (!alertKind) return;

    const productId = event.params.productId;
    const productName = String(after.name || productId);
    const pushTitle =
      alertKind === "OUT_OF_STOCK"
        ? `Out of Stock: ${productName}`
        : `Low Stock (${afterStock} left): ${productName}`;
    const pushBody =
      alertKind === "OUT_OF_STOCK"
        ? `${productName} is at 0 units. Please restock in the Admin Panel.`
        : `Only ${afterStock} unit(s) left in stock (was ${beforeStock}). Please restock this item.`;

    await Promise.allSettled([
      notifyActiveStaff(pushTitle, pushBody.slice(0, 160), "INVENTORY"),
      sendIdempotentEmail(db(), {
        dispatchKey: `stock_${alertKind}_${productId}_${event.id}`,
        category: "ADMIN_LOW_STOCK",
        to: resolveAdminAlertRecipients(),
        email: buildAdminLowStockEmail(
          {
            productId,
            name: productName,
            sku: after.sku ? String(after.sku) : undefined,
            brand: after.brand ? String(after.brand) : undefined,
            category: after.category ? String(after.category) : undefined,
            price: typeof after.price === "number" ? after.price : undefined,
            previousStock: beforeStock,
            currentStock: afterStock,
          },
          alertKind
        ),
      }),
    ]);
  }
);

export const onContactCreatedNotify = onDocumentCreated(
  {
    document: "contacts/{contactId}",
    database: DATABASE_ID,
    region: REGION,
  },
  async (event) => {
    const data = event.data?.data();
    if (!data) return;
    await notifyActiveStaff(
      `New Enquiry: ${String(data.subject || "Customer Message").slice(0, 60)}`,
      `${data.name || "Customer"} (${data.phone || ""}): ${String(data.message || "").slice(0, 100)}`,
      "CONTACTS"
    );
  }
);

// --- 5. ADMIN PANEL RBAC, EMPLOYEE LIFECYCLE & DASHBOARD ANALYTICS ---

export const syncBootstrapOwnerClaims = onCall(
  { region: REGION, enforceAppCheck: ENFORCE_APP_CHECK },
  async (request) => {
    const uid = request.auth?.uid;
    const email = request.auth?.token.email?.toLowerCase();
    if (!uid || request.auth?.token.email_verified !== true || email !== BOOTSTRAP_OWNER_EMAIL) {
      throw new HttpsError("permission-denied", "Only the verified M B Infoware bootstrap owner can initialize Owner claims.");
    }

    await getAuth().setCustomUserClaims(uid, {
      admin: true,
      role: "OWNER",
      staffActive: true,
      mustChangePassword: false,
    });

    const displayName = String(request.auth?.token.name || "M B Infoware Owner").slice(0, 80);
    await db()
      .collection("admins")
      .doc(uid)
      .set(
        {
          email: BOOTSTRAP_OWNER_EMAIL,
          displayName,
          role: "OWNER",
          active: true,
          mustChangePassword: false,
          createdAt: FieldValue.serverTimestamp(),
          updatedAt: FieldValue.serverTimestamp(),
        },
        { merge: true }
      );

    await logAdminAudit({
      actorId: uid,
      actorRole: "OWNER",
      action: "OWNER_CLAIMS_SYNCED",
      resourceType: "admin",
      resourceId: uid,
    });

    return { ok: true, role: "OWNER" };
  }
);

const VALID_ADMIN_PERMISSIONS = CANONICAL_ADMIN_PERMISSIONS;
void VALID_ADMIN_PERMISSIONS;

function sanitizeEmployeePermissions(raw: unknown): Record<string, boolean> {
  return sanitizePermissionsMap(raw);
}

export const createEmployeeAccount = onCall(
  { region: REGION, enforceAppCheck: ENFORCE_APP_CHECK },
  async (request) => {
    const owner = await requireOwnerAuth(request);
    const data = (request.data || {}) as Record<string, unknown>;
    const displayName = String(data.displayName || "").trim().slice(0, 80);
    const email = String(data.email || "").trim().toLowerCase();
    const permissions = sanitizeEmployeePermissions(data.permissions);

    if (displayName.length < 2 || !EMAIL_REGEX.test(email) || email.length > 120) {
      throw new HttpsError("invalid-argument", "Provide a valid employee name and email address.");
    }

    const existingUser = await getAuth()
      .getUserByEmail(email)
      .catch(() => null);
    if (existingUser) {
      throw new HttpsError("already-exists", "An account with this email address already exists.");
    }

    const temporaryPassword = generateTemporaryPassword();
    const createdUser = await getAuth().createUser({
      email,
      password: temporaryPassword,
      displayName,
      emailVerified: true,
    });

    await getAuth().setCustomUserClaims(createdUser.uid, {
      role: "EMPLOYEE",
      staffActive: true,
      mustChangePassword: true,
    });

    await db().collection("admins").doc(createdUser.uid).set({
      email,
      displayName,
      role: "EMPLOYEE",
      active: true,
      mustChangePassword: true,
      permissions,
      createdAt: FieldValue.serverTimestamp(),
      updatedAt: FieldValue.serverTimestamp(),
    });

    await logAdminAudit({
      actorId: owner.uid,
      actorRole: "OWNER",
      action: "EMPLOYEE_CREATED",
      resourceType: "employee",
      resourceId: createdUser.uid,
      metadata: `Created employee ${displayName} (${email})`,
    });

    return {
      uid: createdUser.uid,
      email,
      displayName,
      temporaryPassword,
      mustChangePassword: true,
    };
  }
);

export const setEmployeeAccountStatus = onCall(
  { region: REGION, enforceAppCheck: ENFORCE_APP_CHECK },
  async (request) => {
    const owner = await requireOwnerAuth(request);
    const data = (request.data || {}) as Record<string, unknown>;
    const employeeUid = String(data.employeeUid || "").trim();
    const active = Boolean(data.active);

    if (!employeeUid) {
      throw new HttpsError("invalid-argument", "employeeUid is required.");
    }
    if (employeeUid === owner.uid && !active) {
      throw new HttpsError("failed-precondition", "Owner cannot deactivate their own account.");
    }

    const adminRef = db().collection("admins").doc(employeeUid);
    const adminSnap = await adminRef.get();
    if (!adminSnap.exists) {
      throw new HttpsError("not-found", "Employee record not found.");
    }
    const adminData = adminSnap.data() || {};
    const targetRole: StaffRole = adminData.role === "OWNER" ? "OWNER" : "EMPLOYEE";
    const mustChangePassword = Boolean(adminData.mustChangePassword);

    await getAuth().updateUser(employeeUid, { disabled: !active });
    await getAuth().setCustomUserClaims(employeeUid, {
      role: targetRole,
      staffActive: active,
      mustChangePassword,
    });
    if (!active) {
      await getAuth().revokeRefreshTokens(employeeUid);
    }

    await adminRef.update({
      active,
      updatedAt: FieldValue.serverTimestamp(),
    });

    await logAdminAudit({
      actorId: owner.uid,
      actorRole: "OWNER",
      action: active ? "EMPLOYEE_ACTIVATED" : "EMPLOYEE_DEACTIVATED",
      resourceType: "employee",
      resourceId: employeeUid,
    });

    return { ok: true, active };
  }
);

export const updateEmployeePermissions = onCall(
  { region: REGION, enforceAppCheck: ENFORCE_APP_CHECK },
  async (request) => {
    const owner = await requireOwnerAuth(request);
    const data = (request.data || {}) as Record<string, unknown>;
    const employeeUid = String(data.employeeUid || "").trim();

    if (!employeeUid) {
      throw new HttpsError("invalid-argument", "employeeUid is required.");
    }

    const adminRef = db().collection("admins").doc(employeeUid);
    const adminSnap = await adminRef.get();
    if (!adminSnap.exists) {
      throw new HttpsError("not-found", "Employee record not found.");
    }
    if (adminSnap.data()?.role === "OWNER") {
      throw new HttpsError(
        "failed-precondition",
        "Owner accounts hold full authority and cannot be permission-restricted."
      );
    }

    const permissions = sanitizeEmployeePermissions(data.permissions);
    const enabledList = Object.entries(permissions)
      .filter(([, v]) => v === true)
      .map(([k]) => k);
    await adminRef.update({
      permissions,
      updatedAt: FieldValue.serverTimestamp(),
    });

    await logAdminAudit({
      actorId: owner.uid,
      actorRole: "OWNER",
      action: "EMPLOYEE_PERMISSIONS_UPDATED",
      resourceType: "employee",
      resourceId: employeeUid,
      metadata: `Enabled: ${enabledList.length > 0 ? enabledList.join(", ") : "none"}`.slice(0, 900),
    });

    return { ok: true };
  }
);

export const resetEmployeeTemporaryPassword = onCall(
  { region: REGION, enforceAppCheck: ENFORCE_APP_CHECK },
  async (request) => {
    const owner = await requireOwnerAuth(request);
    const data = (request.data || {}) as Record<string, unknown>;
    const employeeUid = String(data.employeeUid || "").trim();

    if (!employeeUid) {
      throw new HttpsError("invalid-argument", "employeeUid is required.");
    }
    if (employeeUid === owner.uid) {
      throw new HttpsError("failed-precondition", "Cannot reset the active Owner password from this action.");
    }

    const adminRef = db().collection("admins").doc(employeeUid);
    const adminSnap = await adminRef.get();
    if (!adminSnap.exists) {
      throw new HttpsError("not-found", "Employee record not found.");
    }

    const adminData = adminSnap.data() || {};
    const targetRole: StaffRole = adminData.role === "OWNER" ? "OWNER" : "EMPLOYEE";
    const staffActive = adminData.active !== false;
    const temporaryPassword = generateTemporaryPassword();

    await getAuth().updateUser(employeeUid, { password: temporaryPassword });
    await getAuth().setCustomUserClaims(employeeUid, {
      ...(targetRole === "OWNER" ? { admin: true } : {}),
      role: targetRole,
      staffActive,
      mustChangePassword: true,
    });

    await adminRef.update({
      mustChangePassword: true,
      updatedAt: FieldValue.serverTimestamp(),
    });

    await logAdminAudit({
      actorId: owner.uid,
      actorRole: "OWNER",
      action: "EMPLOYEE_TEMP_PASSWORD_RESET",
      resourceType: "employee",
      resourceId: employeeUid,
    });

    return { ok: true, temporaryPassword };
  }
);

export const deleteEmployeeAccount = onCall(
  { region: REGION, enforceAppCheck: ENFORCE_APP_CHECK },
  async (request) => {
    const owner = await requireOwnerAuth(request);
    const data = (request.data || {}) as Record<string, unknown>;
    const employeeUid = String(data.employeeUid || "").trim();

    if (!employeeUid) {
      throw new HttpsError("invalid-argument", "employeeUid is required.");
    }
    if (employeeUid === owner.uid) {
      throw new HttpsError("failed-precondition", "Cannot delete your own active Owner account.");
    }

    const adminRef = db().collection("admins").doc(employeeUid);
    const adminSnap = await adminRef.get();
    if (adminSnap.exists && adminSnap.data()?.role === "OWNER") {
      const ownersSnap = await db().collection("admins").where("role", "==", "OWNER").where("active", "==", true).get();
      if (ownersSnap.size <= 1) {
        throw new HttpsError("failed-precondition", "Cannot delete the last active Owner account.");
      }
    }

    const tokensSnap = await adminRef.collection("fcm_tokens").get();
    if (!tokensSnap.empty) {
      const batch = db().batch();
      tokensSnap.docs.forEach((doc) => batch.delete(doc.ref));
      await batch.commit();
    }

    await adminRef.delete();
    await getAuth()
      .deleteUser(employeeUid)
      .catch(() => undefined);

    await logAdminAudit({
      actorId: owner.uid,
      actorRole: "OWNER",
      action: "EMPLOYEE_DELETED",
      resourceType: "employee",
      resourceId: employeeUid,
    });

    return { deleted: true };
  }
);

export const completeStaffPasswordChange = onCall(
  { region: REGION, enforceAppCheck: ENFORCE_APP_CHECK },
  async (request) => {
    const staff = await requireStaffOrOwnerAuth(request, true);

    await getAuth().setCustomUserClaims(staff.uid, {
      ...(staff.role === "OWNER" ? { admin: true } : {}),
      role: staff.role,
      staffActive: true,
      mustChangePassword: false,
    });

    await db()
      .collection("admins")
      .doc(staff.uid)
      .set(
        {
          mustChangePassword: false,
          updatedAt: FieldValue.serverTimestamp(),
        },
        { merge: true }
      );

    await logAdminAudit({
      actorId: staff.uid,
      actorRole: staff.role,
      action: "STAFF_PASSWORD_CHANGED",
      resourceType: "employee",
      resourceId: staff.uid,
    });

    return { ok: true };
  }
);

export const getAdminDashboardStats = onCall(
  { region: REGION, enforceAppCheck: ENFORCE_APP_CHECK },
  async (request) => {
    const staff = await requireStaffOrOwnerAuth(request);
    const canViewFinance = staff.role === "OWNER" || staff.permissions.FINANCE_VIEW === true;
    const store = db();

    const [ordersSnap, productsSnap, quotesSnap, contactsSnap] = await Promise.all([
      store.collection("orders").orderBy("createdAt", "desc").limit(500).get(),
      store.collection("products").limit(500).get(),
      store.collection("quotes").limit(500).get(),
      store.collection("contacts").where("status", "==", "New").limit(500).get(),
    ]);

    let totalOrders = 0;
    let pendingOrders = 0;
    let totalRevenue = 0;

    // 7-day IST daily buckets (YYYY-MM-DD -> revenue INR)
    const istOffsetMs = 5.5 * 60 * 60 * 1000;
    const nowIst = new Date(Date.now() + istOffsetMs);
    const dayKeys: string[] = [];
    const revenueByDay = new Map<string, number>();
    for (let d = 6; d >= 0; d--) {
      const dt = new Date(nowIst.getTime() - d * 24 * 60 * 60 * 1000);
      const key = dt.toISOString().slice(0, 10);
      dayKeys.push(key);
      revenueByDay.set(key, 0);
    }

    const recentOrders: Array<Record<string, unknown>> = [];

    ordersSnap.docs.forEach((doc, idx) => {
      const o = doc.data();
      totalOrders += 1;
      const status = String(o.status || "Placed");
      if (status === "Placed" || status === "Processing") {
        pendingOrders += 1;
      }
      const orderTotal = Number(o.total || 0);
      if (status !== "Cancelled") {
        totalRevenue += orderTotal;
        const createdTs = o.createdAt as Timestamp | undefined;
        if (createdTs && typeof createdTs.toMillis === "function") {
          const istDateKey = new Date(createdTs.toMillis() + istOffsetMs).toISOString().slice(0, 10);
          if (revenueByDay.has(istDateKey)) {
            revenueByDay.set(istDateKey, (revenueByDay.get(istDateKey) || 0) + orderTotal);
          }
        }
      }
      if (idx < 8) {
        const fulfillmentStage =
          String(o.fulfillmentStage || "").trim() ||
          (status === "Processing"
            ? "PACKING"
            : status === "Shipped"
              ? "SHIPPED"
              : status === "Delivered"
                ? "DELIVERED"
                : status === "Cancelled"
                  ? "CANCELLED"
                  : "PLACED");
        recentOrders.push({
          id: doc.id,
          orderNumber: String(o.orderNumber || doc.id),
          customerName: String(o.customerName || "Customer"),
          total: orderTotal,
          status,
          fulfillmentStage,
        });
      }
    });

    let outOfStockCount = 0;
    let lowStockCount = 0;
    const lowStockCandidates: Array<{ id: string; name: string; sku: string; stock: number }> = [];
    productsSnap.docs.forEach((doc) => {
      const p = doc.data();
      const stock = Number(p.stock ?? 0);
      if (stock <= 0) {
        outOfStockCount += 1;
      } else if (stock <= 5) {
        lowStockCount += 1;
      }
      if (stock <= 5) {
        lowStockCandidates.push({
          id: doc.id,
          name: String(p.name || doc.id),
          sku: String(p.sku || ""),
          stock,
        });
      }
    });
    const lowStockItems = lowStockCandidates
      .sort((a, b) => a.stock - b.stock)
      .slice(0, 6);

    const totalQuotes = quotesSnap.size;
    const pendingQuotes = quotesSnap.docs.filter((doc) => {
      const st = String(doc.data().status || "Pending follow-up");
      return st !== "Accepted" && st !== "Closed";
    }).length;

    const revenueData = canViewFinance
      ? dayKeys.map((dateKey) => ({
          date: dateKey,
          revenue: revenueByDay.get(dateKey) || 0,
        }))
      : [];

    return {
      totalOrders,
      pendingOrders,
      lowStockCount,
      outOfStockCount,
      lowStockItems,
      totalRevenue: canViewFinance ? totalRevenue : null,
      totalQuotes,
      pendingQuotes,
      newContacts: contactsSnap.size,
      revenueData,
      recentOrders,
    };
  }
);
