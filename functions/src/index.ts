import { randomBytes } from "node:crypto";
import { initializeApp } from "firebase-admin/app";
import { getAuth } from "firebase-admin/auth";
import { FieldValue, getFirestore, Timestamp } from "firebase-admin/firestore";
import { getMessaging } from "firebase-admin/messaging";
import { CallableRequest, HttpsError, onCall } from "firebase-functions/v2/https";
import { onDocumentCreated, onDocumentWritten } from "firebase-functions/v2/firestore";

initializeApp();

const DATABASE_ID = process.env.FIRESTORE_DATABASE_ID || "(default)";
const REGION = "asia-south1";
const BOOTSTRAP_OWNER_EMAIL = "patadiagovind07@gmail.com";
const FREE_SHIPPING_THRESHOLD = 5000;
const FLAT_SHIPPING_FEE = 149;
const MAX_ORDERS_PER_HOUR = 5;
const GSTIN_REGEX = /^[0-9]{2}[A-Z]{5}[0-9]{4}[A-Z][1-9A-Z]Z[0-9A-Z]$/;
const EMAIL_REGEX = /^[^\s@]+@[^\s@]+\.[^\s@]+$/;
const INDIAN_PINCODE_REGEX = /^[1-9][0-9]{5}$/;
const DEFAULT_ALLOWED_PINCODES = ["363001", "363002", "363020", "363030", "363035"];

type StaffRole = "OWNER" | "EMPLOYEE";

function db() {
  return DATABASE_ID === "(default)" ? getFirestore() : getFirestore(DATABASE_ID);
}

interface OrderCartInput {
  productId: string;
  quantity: number;
}

// --- RBAC & AUDIT LOGGING HELPERS ---

function resolveCallerStaffRole(request: CallableRequest<unknown>): StaffRole | null {
  if (!request.auth) return null;
  const token = request.auth.token;
  const isBootstrapOwner =
    token.email_verified === true &&
    (token.admin === true ||
      (typeof token.email === "string" && token.email.toLowerCase() === BOOTSTRAP_OWNER_EMAIL));
  if (isBootstrapOwner) return "OWNER";

  if (token.staffActive === true && (token.role === "OWNER" || token.role === "EMPLOYEE")) {
    return token.role;
  }
  return null;
}

function requireOwnerAuth(request: CallableRequest<unknown>): { uid: string; role: "OWNER" } {
  const role = resolveCallerStaffRole(request);
  if (!request.auth?.uid || role !== "OWNER") {
    throw new HttpsError("permission-denied", "Only the M B Infoware Owner can perform this operation.");
  }
  return { uid: request.auth.uid, role: "OWNER" };
}

function requireStaffOrOwnerAuth(request: CallableRequest<unknown>): { uid: string; role: StaffRole } {
  const role = resolveCallerStaffRole(request);
  if (!request.auth?.uid || !role) {
    throw new HttpsError("permission-denied", "Authorized M B Infoware staff credentials are required.");
  }
  return { uid: request.auth.uid, role };
}

async function logAdminAudit(params: {
  actorId: string;
  actorRole: StaffRole;
  action: string;
  resourceType: string;
  resourceId: string;
  metadata?: string;
}): Promise<void> {
  const payload: Record<string, unknown> = {
    actorId: params.actorId,
    actorRole: params.actorRole,
    action: params.action.slice(0, 80),
    resourceType: params.resourceType.slice(0, 60),
    resourceId: params.resourceId.slice(0, 128),
    createdAt: FieldValue.serverTimestamp(),
  };
  if (params.metadata) {
    payload.metadata = params.metadata.slice(0, 1000);
  }
  await db().collection("admin_audit_logs").add(payload);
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
  const validEntries = tokenDocs
    .map((doc) => ({ ref: doc.ref, token: String(doc.data().token || "").trim() }))
    .filter((entry) => entry.token.length >= 20);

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
  const adminsSnap = await db().collection("admins").limit(40).get();
  if (adminsSnap.empty) return;

  const allTokenDocs: FirebaseFirestore.QueryDocumentSnapshot[] = [];
  for (const adminDoc of adminsSnap.docs) {
    if (adminDoc.data().active === false) continue;
    const tokSnap = await adminDoc.ref.collection("fcm_tokens").limit(8).get();
    allTokenDocs.push(...tokSnap.docs);
  }
  if (allTokenDocs.length === 0) return;
  await sendPushToTokenDocs(allTokenDocs, title, body, targetPage, "mb_admin_alerts");
}

// --- 1. AUTHORITATIVE SERVER-SIDE CHECKOUT & STOCK ENGINE ---

export const placeOrder = onCall(
  { region: REGION, enforceAppCheck: true },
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

    const store = db();

    const serviceAreasSnap = await store.collection("store_settings").doc("service_areas").get();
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

    const oneHourAgo = Timestamp.fromMillis(Date.now() - 60 * 60 * 1000);
    const recentSnap = await store
      .collection("orders")
      .where("userId", "==", uid)
      .where("createdAt", ">=", oneHourAgo)
      .limit(MAX_ORDERS_PER_HOUR + 1)
      .get();

    if (recentSnap.size >= MAX_ORDERS_PER_HOUR) {
      throw new HttpsError(
        "resource-exhausted",
        "Order limit reached. Please wait before placing another order or call +91 9426218263."
      );
    }

    return store.runTransaction(async (tx) => {
      if (idempotencyKey) {
        const existingOrder = await tx.get(store.collection("orders").doc(`ord_${idempotencyKey}`));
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

      const counterRef = store.collection("counters").doc("invoices");
      const counterSnap = await tx.get(counterRef);
      const nextSeq = Number(counterSnap.data()?.seq || 1000) + 1;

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

      for (const line of rawItems) {
        const pid = String(line.productId || "").trim();
        const qty = Math.floor(Number(line.quantity || 0));
        if (!pid || qty < 1 || qty > 50) {
          throw new HttpsError("invalid-argument", "Invalid item quantity.");
        }
        const prodRef = store.collection("products").doc(pid);
        const prodSnap = await tx.get(prodRef);
        const prod = prodSnap.data();
        if (!prodSnap.exists || !prod || prod.active !== true) {
          throw new HttpsError("failed-precondition", `Product ${pid} is no longer available.`);
        }
        const liveStock = Number(prod.stock || 0);
        if (liveStock < qty) {
          throw new HttpsError("failed-precondition", `Only ${liveStock} unit(s) left in stock for ${prod.name}.`);
        }
        const authoritativePrice = Number(prod.price || 0);
        if (authoritativePrice < 1) {
          throw new HttpsError("internal", `Invalid catalog price for ${prod.name}.`);
        }

        grossItemsTotal += authoritativePrice * qty;
        itemsCount += qty;
        verifiedLines.push({
          productId: pid,
          productName: String(prod.name || "Product").slice(0, 120),
          category: String(prod.category || "Printers").slice(0, 40),
          price: authoritativePrice,
          quantity: qty,
          newStock: liveStock - qty,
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
        paymentMethod: "Cash on Delivery",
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
  { region: REGION, enforceAppCheck: true },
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
  { region: REGION, enforceAppCheck: true },
  async (request) => {
    const uid = request.auth?.uid;
    if (!uid) {
      throw new HttpsError("unauthenticated", "Please sign in again before deleting your account.");
    }

    const store = db();
    const userRef = store.collection("users").doc(uid);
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

// --- 4. TRANSACTIONAL FCM PUSH NOTIFICATIONS (CUSTOMER & STAFF) ---

export const onOrderWrittenNotify = onDocumentWritten(
  {
    document: "orders/{orderId}",
    database: DATABASE_ID,
    region: REGION,
  },
  async (event) => {
    const before = event.data?.before.data();
    const after = event.data?.after.data();
    if (!after) return;

    const orderNumber = String(after.orderNumber || event.params.orderId);
    const totalInr = `₹${Number(after.total || 0).toLocaleString("en-IN")}`;

    if (!before) {
      await notifyActiveStaff(
        `New Order ${orderNumber} (${totalInr})`,
        `${after.customerName || "Customer"} • ${after.itemsSummary || ""}`.slice(0, 140),
        "ORDERS"
      );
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
      if (body && typeof after.userId === "string") {
        await notifyCustomer(
          after.userId,
          `Order ${after.status}: ${orderNumber}`,
          body,
          "ORDERS",
          "mb_order_updates"
        );
      }
      if (after.status === "Cancelled") {
        await notifyActiveStaff(
          `Order Cancelled: ${orderNumber}`,
          `${after.customerName || "Customer"} cancelled ${orderNumber}.`,
          "ORDERS"
        );
      }
    }
  }
);

export const onQuoteWrittenNotify = onDocumentWritten(
  {
    document: "quotes/{quoteId}",
    database: DATABASE_ID,
    region: REGION,
  },
  async (event) => {
    const before = event.data?.before.data();
    const after = event.data?.after.data();
    if (!after) return;

    const productName = String(after.productName || "Product");
    const qty = Number(after.quantity || 1);

    if (!before) {
      await notifyActiveStaff(
        `New Bulk Quote Request (${qty} units)`,
        `${productName} • ${after.customerName || ""}`.slice(0, 140),
        "QUOTES"
      );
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
  { region: REGION },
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

export const createEmployeeAccount = onCall(
  { region: REGION },
  async (request) => {
    const owner = requireOwnerAuth(request);
    const data = (request.data || {}) as Record<string, unknown>;
    const displayName = String(data.displayName || "").trim().slice(0, 80);
    const email = String(data.email || "").trim().toLowerCase();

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
  { region: REGION },
  async (request) => {
    const owner = requireOwnerAuth(request);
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

export const deleteEmployeeAccount = onCall(
  { region: REGION },
  async (request) => {
    const owner = requireOwnerAuth(request);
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
  { region: REGION },
  async (request) => {
    const staff = requireStaffOrOwnerAuth(request);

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
  { region: REGION },
  async (request) => {
    requireStaffOrOwnerAuth(request);
    const store = db();

    const [ordersSnap, quotesSnap, contactsSnap] = await Promise.all([
      store.collection("orders").orderBy("createdAt", "desc").limit(500).get(),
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
        recentOrders.push({
          id: doc.id,
          orderNumber: String(o.orderNumber || doc.id),
          customerName: String(o.customerName || "Customer"),
          total: orderTotal,
          status,
        });
      }
    });

    const totalQuotes = quotesSnap.size;
    const pendingQuotes = quotesSnap.docs.filter((doc) => {
      const st = String(doc.data().status || "Pending follow-up");
      return st !== "Accepted" && st !== "Closed";
    }).length;

    const revenueData = dayKeys.map((dateKey) => ({
      date: dateKey,
      revenue: revenueByDay.get(dateKey) || 0,
    }));

    return {
      totalOrders,
      pendingOrders,
      totalRevenue,
      totalQuotes,
      pendingQuotes,
      newContacts: contactsSnap.size,
      revenueData,
      recentOrders,
    };
  }
);
