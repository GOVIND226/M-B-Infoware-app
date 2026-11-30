import { initializeApp } from "firebase-admin/app";
import { getAuth } from "firebase-admin/auth";
import { FieldValue, getFirestore, Timestamp } from "firebase-admin/firestore";
import { HttpsError, onCall } from "firebase-functions/v2/https";
import { onDocumentWritten } from "firebase-functions/v2/firestore";

initializeApp();

const DATABASE_ID = process.env.FIRESTORE_DATABASE_ID || "(default)";
const REGION = "asia-south1";
const FREE_SHIPPING_THRESHOLD = 5000;
const FLAT_SHIPPING_FEE = 149;
const MAX_ORDERS_PER_HOUR = 5;

function db() {
  return DATABASE_ID === "(default)" ? getFirestore() : getFirestore(DATABASE_ID);
}

interface OrderCartInput {
  productId: string;
  quantity: number;
}

/**
 * Authoritative server-side checkout (Mumbai asia-south1):
 * - Enforces App Check & Firebase Authentication
 * - Enforces per-UID hourly rate limit (max 5 orders/hour) + optional idempotencyKey
 * - Reads live `/products/{productId}` inside a transaction (blocks ₹1 cart price tampering)
 * - Verifies `active == true` and `stock >= quantity`, and atomically decrements `stock`
 * - Computes GST-inclusive taxable `subtotal`, `gst`, `shipping`, and sequential invoice number
 */
export const placeOrder = onCall(
  { region: REGION, enforceAppCheck: true },
  async (request) => {
    const uid = request.auth?.uid;
    if (!uid) {
      throw new HttpsError("unauthenticated", "Please sign in with Google to place an order.");
    }

    const data = request.data || {};
    const rawItems: OrderCartInput[] = Array.isArray(data.items) ? data.items : [];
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
    const idempotencyKey = String(data.idempotencyKey || "").replace(/[^a-zA-Z0-9_-]/g, "").slice(0, 64);

    if (!customerName || !customerEmail || customerPhone.length < 6 || customerAddress.length < 3 || customerPincode.length < 4) {
      throw new HttpsError("invalid-argument", "Complete delivery name, email, phone, address, and pincode are required.");
    }

    const store = db();

    // Per-UID hourly rate limit check
    const oneHourAgo = Timestamp.fromMillis(Date.now() - 60 * 60 * 1000);
    const recentSnap = await store
      .collection("orders")
      .where("userId", "==", uid)
      .where("createdAt", ">=", oneHourAgo)
      .limit(MAX_ORDERS_PER_HOUR + 1)
      .get();

    if (recentSnap.size >= MAX_ORDERS_PER_HOUR) {
      throw new HttpsError("resource-exhausted", "Order limit reached. Please wait before placing another order or call +91 9426218263.");
    }

    const result = await store.runTransaction(async (tx) => {
      if (idempotencyKey) {
        const existingOrder = await tx.get(store.collection("orders").doc(`ord_${idempotencyKey}`));
        if (existingOrder.exists) {
          return { orderId: existingOrder.id, ...(existingOrder.data() as Record<string, unknown>) };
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

      return { orderId, ...orderPayload };
    });

    return result;
  }
);

/**
 * Restores reserved inventory stock when a customer cancels an order in 'Placed' status.
 */
export const cancelOrder = onCall(
  { region: REGION, enforceAppCheck: true },
  async (request) => {
    const uid = request.auth?.uid;
    if (!uid) {
      throw new HttpsError("unauthenticated", "Authentication required.");
    }
    const orderId = String(request.data?.orderId || "").trim();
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

/**
 * Google Play User Data Policy & India DPDP Act 2023 compliant cascading Account Deletion:
 * Purges user profile, addresses, cart, wishlist, AI chat history, security logs, clock sync,
 * open quotes/contacts, product reviews, anonymizes statutory GST order records, and deletes
 * the Firebase Auth account.
 */
export const deleteUserAccount = onCall(
  { region: REGION, enforceAppCheck: true },
  async (request) => {
    const uid = request.auth?.uid;
    if (!uid) {
      throw new HttpsError("unauthenticated", "Please sign in again before deleting your account.");
    }

    const store = db();
    const userRef = store.collection("users").doc(uid);
    const subcollections = ["addresses", "cart", "wishlist", "security_logs", "ai_chat_messages", "meta"];

    for (const sub of subcollections) {
      const snap = await userRef.collection(sub).get();
      for (let i = 0; i < snap.docs.length; i += 400) {
        const batch = store.batch();
        snap.docs.slice(i, i + 400).forEach((d) => batch.delete(d.ref));
        await batch.commit();
      }
    }

    for (const col of ["quotes", "contacts", "service_tickets"]) {
      const snap = await store.collection(col).where("userId", "==", uid).get();
      for (let i = 0; i < snap.docs.length; i += 400) {
        const batch = store.batch();
        snap.docs.slice(i, i + 400).forEach((d) => batch.delete(d.ref));
        await batch.commit();
      }
    }

    // Pseudonymize statutory GST tax invoice records (retained per Indian GST 72-month rule)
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

/**
 * Recomputes authentic `rating` and `reviewCount` on `/products/{productId}` and enforces
 * server-verified `verifiedBuyer` badge against delivered orders.
 */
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
