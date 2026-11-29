const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const assert = require("node:assert/strict");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_user_101";
const BOB_UID = "bob_user_202";
const ADMIN_UID = "admin_owner_001";
const ADMIN_EMAIL = "patadiagovind07@gmail.com";

const [emulatorHost, emulatorPortStr] = (
  process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085"
).split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

function pastTime(msAgo = 2000) {
  return new Date(Date.now() - msAgo);
}

function makeProduct(overrides = {}) {
  const now = pastTime(5000);
  return {
    name: "Canon PIXMA G3000 All-in-One",
    nameLower: "canon pixma g3000 all-in-one",
    sku: "CN-G3000",
    category: "Printers",
    price: 13499,
    mrp: 15999,
    stock: 12,
    shortSpec: "Wi-Fi • MegaTank • Print/Scan/Copy",
    dispatchLabel: "25 MINS",
    description: "Wireless ink tank printer built for high-volume home and office printing.",
    imageKey: "canon_printer",
    featured: true,
    active: true,
    rating: 4.8,
    reviewCount: 142,
    specs: ["Wi-Fi & USB", "6000 Black Pages", "1 Year Warranty"],
    searchTokens: ["canon", "pixma", "g3000", "printers", "can", "pix"],
    createdAt: now,
    updatedAt: now,
    ...overrides,
  };
}

function makeOrder(userId, overrides = {}) {
  const now = pastTime(4000);
  const subtotal = overrides.subtotal ?? 13499;
  const gst = overrides.gst ?? Math.round(subtotal * 0.18);
  const shipping = overrides.shipping ?? (subtotal >= 5000 ? 0 : 149);
  const total = overrides.total ?? subtotal + gst + shipping;
  return {
    userId,
    orderNumber: "ORD-1001",
    status: "Placed",
    paymentMethod: "Cash on Delivery",
    deliveryNote: "Call on arrival",
    subtotal,
    gst,
    shipping,
    total,
    itemsCount: 1,
    itemsSummary: "Canon PIXMA G3000 x1",
    customerName: "Alice Patel",
    customerEmail: "alice@example.com",
    customerPhone: "9876543210",
    customerAddress: "Shop 12, Mega Mall",
    customerCity: "Surendranagar",
    customerPincode: "363002",
    createdAt: now,
    updatedAt: now,
    ...overrides,
  };
}

before(async () => {
  const rules = fs.readFileSync("./firestore.rules", "utf8");
  testEnv = await initializeTestEnvironment({
    projectId: PROJECT_ID,
    firestore: {
      rules,
      host: emulatorHost,
      port: emulatorPort,
    },
  });
});

after(async () => {
  if (testEnv) {
    await testEnv.cleanup();
  }
});

beforeEach(async () => {
  if (testEnv) {
    await testEnv.clearFirestore();
  }
});

// 1. Global Unauthenticated Denial Across All Collections
test("01. Unauthenticated requests are denied across all collections and subcollections", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection("products").where("active", "==", true).get());
  await assertFails(unauthDb.collection("admins").doc(ADMIN_UID).get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("cart").get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("addresses").get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("wishlist").get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("security_logs").get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("ai_chat_messages").get());
  await assertFails(unauthDb.collection("orders").where("userId", "==", ALICE_UID).get());
  await assertFails(unauthDb.collection("service_tickets").where("userId", "==", ALICE_UID).get());
  await assertFails(unauthDb.collection("quotes").where("userId", "==", ALICE_UID).get());
  await assertFails(unauthDb.collection("contacts").where("userId", "==", ALICE_UID).get());
  await assertFails(unauthDb.collection("unknown_collection").doc("x").get());
});

// 2. Privilege Escalation Protection on /admins Registry
test("02. Privilege escalation: regular users and spoofed unverified emails cannot write /admins", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID, { email: "alice@example.com", email_verified: true }).firestore();
  const spoofDb = testEnv.authenticatedContext("spoof_uid", { email: ADMIN_EMAIL, email_verified: false }).firestore();
  const adminDb = testEnv.authenticatedContext(ADMIN_UID, { email: ADMIN_EMAIL, email_verified: true }).firestore();

  const adminPayload = {
    email: "alice@example.com",
    displayName: "Escalated Alice",
    createdAt: pastTime(3000),
  };

  await assertFails(aliceDb.collection("admins").doc(ALICE_UID).set(adminPayload));
  await assertFails(spoofDb.collection("admins").doc("spoof_uid").set(adminPayload));
  await assertFails(aliceDb.collection("admins").get());

  // Verified bootstrap admin can register a secondary admin and list /admins
  await assertSucceeds(adminDb.collection("admins").doc("staff_uid_1").set(adminPayload));
  await assertSucceeds(adminDb.collection("admins").get());
});

// 3. Products Catalog: Admin Writes + Email Verification Guard + Schema Integrity
test("03. Products: verified admin writes valid products; price > mrp or invalid category rejected", async () => {
  const adminDb = testEnv.authenticatedContext(ADMIN_UID, { email: ADMIN_EMAIL, email_verified: true }).firestore();
  const spoofDb = testEnv.authenticatedContext("spoof_uid", { email: ADMIN_EMAIL, email_verified: false }).firestore();
  const aliceDb = testEnv.authenticatedContext(ALICE_UID, { email: "alice@example.com", email_verified: true }).firestore();

  await assertFails(spoofDb.collection("products").doc("canon_g3000").set(makeProduct()));
  await assertFails(aliceDb.collection("products").doc("canon_g3000").set(makeProduct()));
  await assertFails(adminDb.collection("products").doc("bad_mrp").set(makeProduct({ price: 20000, mrp: 15000 })));
  await assertFails(adminDb.collection("products").doc("bad_cat").set(makeProduct({ category: "Smartphones" })));
  await assertFails(adminDb.collection("products").doc("neg_stock").set(makeProduct({ stock: -1 })));

  await assertSucceeds(adminDb.collection("products").doc("canon_g3000").set(makeProduct()));
  await assertSucceeds(
    adminDb.collection("products").doc("canon_g3000").update({
      stock: 10,
      updatedAt: pastTime(1000),
    })
  );
  // Cannot alter immutable createdAt on update
  await assertFails(
    adminDb.collection("products").doc("canon_g3000").update({
      stock: 8,
      createdAt: pastTime(500),
      updatedAt: pastTime(500),
    })
  );
});

// 4. Products Real-Time Search Queries & Draft Isolation
test("04. Products: customer search queries work on active items only; unfiltered & draft reads denied", async () => {
  const adminDb = testEnv.authenticatedContext(ADMIN_UID, { email: ADMIN_EMAIL, email_verified: true }).firestore();
  const aliceDb = testEnv.authenticatedContext(ALICE_UID, { email: "alice@example.com", email_verified: true }).firestore();

  await assertSucceeds(adminDb.collection("products").doc("canon_g3000").set(makeProduct()));
  await assertSucceeds(
    adminDb.collection("products").doc("dell_65w").set(
      makeProduct({
        name: "Dell 65W USB-C Original Adapter",
        nameLower: "dell 65w usb-c original adapter",
        sku: "DL-USBC-65W",
        category: "Accessories",
        price: 2899,
        mrp: 3699,
        searchTokens: ["dell", "65w", "usb", "adapter", "accessories", "del"],
      })
    )
  );
  await assertSucceeds(
    adminDb.collection("products").doc("draft_hidden").set(
      makeProduct({
        name: "Draft Hidden Printer",
        nameLower: "draft hidden printer",
        active: false,
      })
    )
  );

  // Valid customer queries
  const activeSnap = await assertSucceeds(aliceDb.collection("products").where("active", "==", true).get());
  assert.equal(activeSnap.size, 2);

  const catSnap = await assertSucceeds(
    aliceDb.collection("products").where("active", "==", true).where("category", "==", "Printers").get()
  );
  assert.equal(catSnap.size, 1);

  const prefixSnap = await assertSucceeds(
    aliceDb
      .collection("products")
      .where("active", "==", true)
      .where("nameLower", ">=", "canon")
      .where("nameLower", "<=", "canon\uf8ff")
      .orderBy("nameLower")
      .get()
  );
  assert.equal(prefixSnap.size, 1);

  const tokenSnap = await assertSucceeds(
    aliceDb
      .collection("products")
      .where("active", "==", true)
      .where("searchTokens", "array-contains", "dell")
      .get()
  );
  assert.equal(tokenSnap.size, 1);

  // Invalid customer reads: unfiltered list, category without active==true, direct get on draft
  await assertFails(aliceDb.collection("products").get());
  await assertFails(aliceDb.collection("products").where("category", "==", "Printers").get());
  await assertFails(aliceDb.collection("products").doc("draft_hidden").get());
});

// 5. User Profile Lifecycle, Mass Assignment, & Timestamp Integrity
test("05. User Profile: owner CRUD works; mass assignment, @DocumentId injection, and future timestamps fail", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const created = pastTime(8000);

  const validProfile = {
    userId: ALICE_UID,
    name: "Alice Patel",
    email: "alice@example.com",
    phone: "+91 9876543210",
    onboardingCompleted: true,
    faceEnrolled: false,
    faceLoginRequired: false,
    screenShieldEnabled: false,
    lastLoginMethod: "GOOGLE",
    createdAt: created,
    updatedAt: created,
  };

  // Shadow/privilege field rejected
  await assertFails(aliceDb.collection("users").doc(ALICE_UID).set({ ...validProfile, isAdmin: true }));
  // @DocumentId `id` field rejected
  await assertFails(aliceDb.collection("users").doc(ALICE_UID).set({ ...validProfile, id: ALICE_UID }));
  // Future timestamp rejected
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).set({ ...validProfile, createdAt: new Date(Date.now() + 60000) })
  );
  // Invalid login method enum rejected
  await assertFails(aliceDb.collection("users").doc(ALICE_UID).set({ ...validProfile, lastLoginMethod: "PASSWORD" }));
  // Mismatched userId rejected
  await assertFails(aliceDb.collection("users").doc(ALICE_UID).set({ ...validProfile, userId: BOB_UID }));

  // Valid create succeeds
  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).set(validProfile));

  // Owner updates Face Login & security settings
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      faceEnrolled: true,
      faceLoginRequired: true,
      faceSignatureHash: "a".repeat(64),
      screenShieldEnabled: true,
      lastLoginMethod: "FACE_VERIFIED",
      updatedAt: pastTime(1000),
    })
  );

  // Owner cannot overwrite email or createdAt directly
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      email: "hijacked@example.com",
      updatedAt: pastTime(500),
    })
  );
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      name: "Tampered",
      createdAt: pastTime(500),
      updatedAt: pastTime(500),
    })
  );
});

// 6. Cross-User Profile & Subcollection IDOR Protection
test("06. Cross-user IDOR: Bob cannot read or mutate Alice's profile, addresses, cart, wishlist, or logs", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const now = pastTime(5000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      name: "Alice Patel",
      email: "alice@example.com",
      phone: "9876543210",
      onboardingCompleted: true,
      faceEnrolled: false,
      faceLoginRequired: false,
      screenShieldEnabled: false,
      lastLoginMethod: "GOOGLE",
      createdAt: now,
      updatedAt: now,
    })
  );

  await assertFails(bobDb.collection("users").doc(ALICE_UID).get());
  await assertFails(bobDb.collection("users").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).update({ name: "Bob Hijack", updatedAt: pastTime(500) }));
  await assertFails(bobDb.collection("users").doc(ALICE_UID).delete());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("addresses").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("cart").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("wishlist").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("security_logs").get());
});

// 7. Saved Addresses Validation & Bounds
test("07. Addresses: valid CRUD succeeds; short phone/street/city/pincode rejected", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const now = pastTime(3000);
  const validAddress = {
    label: "Office",
    recipientName: "Alice Patel",
    phone: "9876543210",
    street: "Shop 12, Mega Mall",
    city: "Surendranagar",
    pincode: "363002",
    defaultAddress: true,
    createdAt: now,
    updatedAt: now,
  };

  await assertFails(aliceDb.collection("users").doc(ALICE_UID).collection("addresses").doc("a1").set({ ...validAddress, phone: "123" }));
  await assertFails(aliceDb.collection("users").doc(ALICE_UID).collection("addresses").doc("a1").set({ ...validAddress, street: "ab" }));
  await assertFails(aliceDb.collection("users").doc(ALICE_UID).collection("addresses").doc("a1").set({ ...validAddress, city: "A" }));
  await assertFails(aliceDb.collection("users").doc(ALICE_UID).collection("addresses").doc("a1").set({ ...validAddress, pincode: "12" }));

  const addrRef = aliceDb.collection("users").doc(ALICE_UID).collection("addresses").doc("addr_1");
  await assertSucceeds(addrRef.set(validAddress));
  await assertSucceeds(addrRef.update({ defaultAddress: false, updatedAt: pastTime(500) }));
  await assertSucceeds(addrRef.delete());
});

// 8. Shopping Cart Bounds, Quantity Limits, & Immutable Fields
test("08. Cart: valid create/update/delete succeeds; qty 0/51, price > mrp, and productId mismatch fail", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const now = pastTime(3000);
  const cartRef = aliceDb.collection("users").doc(ALICE_UID).collection("cart").doc("canon_g3000");
  const validCart = {
    productId: "canon_g3000",
    productName: "Canon PIXMA G3000",
    category: "Printers",
    imageKey: "canon_printer",
    price: 13499,
    mrp: 15999,
    quantity: 1,
    createdAt: now,
    updatedAt: now,
  };

  await assertFails(cartRef.set({ ...validCart, quantity: 0 }));
  await assertFails(cartRef.set({ ...validCart, quantity: 51 }));
  await assertFails(cartRef.set({ ...validCart, quantity: -2 }));
  await assertFails(cartRef.set({ ...validCart, price: 20000, mrp: 15999 }));
  await assertFails(cartRef.set({ ...validCart, productId: "other_product" }));

  await assertSucceeds(cartRef.set(validCart));
  await assertSucceeds(cartRef.update({ quantity: 5, updatedAt: pastTime(500) }));
  // Attempting to overwrite createdAt via set() on existing cart doc must fail (why atomic transaction update is required)
  await assertFails(cartRef.set({ ...validCart, quantity: 6, createdAt: pastTime(200), updatedAt: pastTime(200) }));
  await assertSucceeds(cartRef.delete());
});

// 9. Wishlist Immutability & Tamper-Evident Security Logs
test("09. Wishlist is create/delete only; Security Audit Logs are strictly append-only", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const now = pastTime(3000);

  const wishRef = aliceDb.collection("users").doc(ALICE_UID).collection("wishlist").doc("canon_g3000");
  await assertSucceeds(wishRef.set({ productId: "canon_g3000", createdAt: now }));
  await assertFails(wishRef.update({ productId: "dell_65w" }));
  await assertSucceeds(wishRef.delete());

  const logRef = aliceDb.collection("users").doc(ALICE_UID).collection("security_logs").doc("log_01");
  // Unknown event type rejected
  await assertFails(
    logRef.set({
      eventType: "FAKE_EVENT",
      status: "SUCCESS",
      deviceInfo: "Pixel 9",
      details: "Forged",
      createdAt: now,
    })
  );
  // Valid audit log append succeeds
  await assertSucceeds(
    logRef.set({
      eventType: "FACE_LOGIN_VERIFIED",
      status: "SUCCESS",
      deviceInfo: "Pixel 9 (Android 15)",
      details: "Live camera liveness and face geometry matched.",
      createdAt: now,
    })
  );
  // Update or Delete of audit log MUST FAIL (tamper-evident)
  await assertFails(logRef.update({ status: "BLOCKED" }));
  await assertFails(logRef.delete());
});

// 10. AUDIT-002 PoC: Order Financial Math Tampering (Forged Total, GST, Free Shipping)
test("10. Orders Financial Integrity (AUDIT-002): forged total, forged 0 GST, and forged free shipping are rejected", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();

  // Attack A: Forged total = ₹1 on ₹13,499 printer
  await assertFails(
    aliceDb.collection("orders").doc("ord_forged_total").set(
      makeOrder(ALICE_UID, { subtotal: 13499, gst: 2430, shipping: 0, total: 1 })
    )
  );

  // Attack B: Forged GST = ₹0 on ₹13,499 printer
  await assertFails(
    aliceDb.collection("orders").doc("ord_forged_gst").set(
      makeOrder(ALICE_UID, { subtotal: 13499, gst: 0, shipping: 0, total: 13499 })
    )
  );

  // Attack C: Forged free shipping (₹0) on subtotal ₹2,899 (< ₹5,000 threshold)
  await assertFails(
    aliceDb.collection("orders").doc("ord_forged_ship").set(
      makeOrder(ALICE_UID, { subtotal: 2899, gst: 522, shipping: 0, total: 3421 })
    )
  );

  // Attack D: Forged initial status 'Delivered'
  await assertFails(
    aliceDb.collection("orders").doc("ord_forged_status").set(
      makeOrder(ALICE_UID, { status: "Delivered" })
    )
  );

  // Attack E: Unimplemented or forged payment methods rejected (Cash on Delivery only)
  await assertFails(
    aliceDb.collection("orders").doc("ord_forged_pay_crypto").set(
      makeOrder(ALICE_UID, { paymentMethod: "Crypto Free" })
    )
  );
  await assertFails(
    aliceDb.collection("orders").doc("ord_forged_pay_upi").set(
      makeOrder(ALICE_UID, { paymentMethod: "UPI Instant Pay" })
    )
  );
  await assertFails(
    aliceDb.collection("orders").doc("ord_forged_pay_card").set(
      makeOrder(ALICE_UID, { paymentMethod: "Card / NetBanking" })
    )
  );

  // Legitimate order below ₹5,000 WITH exact 18% GST + ₹149 shipping succeeds
  await assertSucceeds(
    aliceDb.collection("orders").doc("ord_valid_low").set(
      makeOrder(ALICE_UID, { subtotal: 2899, gst: 522, shipping: 149, total: 3570 })
    )
  );

  // Legitimate order at ₹5,000 threshold WITH exact 18% GST + ₹0 shipping succeeds
  await assertSucceeds(
    aliceDb.collection("orders").doc("ord_valid_threshold").set(
      makeOrder(ALICE_UID, { subtotal: 5000, gst: 900, shipping: 0, total: 5900 })
    )
  );
});

// 11. Orders Atomic Batch + Orphan Line Item Rejection + Status State Machine
test("11. Orders: atomic batch create, orphan item block, owner cancel from Placed only, admin status transitions", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const adminDb = testEnv.authenticatedContext(ADMIN_UID, { email: ADMIN_EMAIL, email_verified: true }).firestore();
  const now = pastTime(4000);

  // Orphaned line item without parent order MUST fail
  await assertFails(
    aliceDb.collection("orders").doc("nonexistent_order").collection("items").doc("item_1").set({
      userId: ALICE_UID,
      orderId: "nonexistent_order",
      productId: "canon_g3000",
      productName: "Canon PIXMA G3000",
      category: "Printers",
      price: 13499,
      quantity: 1,
      createdAt: now,
    })
  );

  // Atomic batch write of order + line item succeeds
  const orderId1 = "ord_cancel_test";
  const batch1 = aliceDb.batch();
  batch1.set(aliceDb.collection("orders").doc(orderId1), makeOrder(ALICE_UID));
  batch1.set(aliceDb.collection("orders").doc(orderId1).collection("items").doc("item_1"), {
    userId: ALICE_UID,
    orderId: orderId1,
    productId: "canon_g3000",
    productName: "Canon PIXMA G3000",
    category: "Printers",
    price: 13499,
    quantity: 1,
    createdAt: now,
  });
  await assertSucceeds(batch1.commit());

  // Line items are immutable (cannot update or delete)
  await assertFails(
    aliceDb.collection("orders").doc(orderId1).collection("items").doc("item_1").update({ price: 1 })
  );
  await assertFails(
    aliceDb.collection("orders").doc(orderId1).collection("items").doc("item_1").delete()
  );

  // Owner CAN cancel while status == Placed
  await assertSucceeds(
    aliceDb.collection("orders").doc(orderId1).update({ status: "Cancelled", updatedAt: pastTime(500) })
  );

  // Second order to test admin advance & post-shipment cancel lock
  const orderId2 = "ord_ship_test";
  await assertSucceeds(aliceDb.collection("orders").doc(orderId2).set(makeOrder(ALICE_UID)));

  // Owner cannot self-advance to Shipped or delete order
  await assertFails(aliceDb.collection("orders").doc(orderId2).update({ status: "Shipped", updatedAt: pastTime(500) }));
  await assertFails(aliceDb.collection("orders").doc(orderId2).delete());

  // Cross-user Bob cannot read or cancel Alice's order
  await assertFails(bobDb.collection("orders").doc(orderId2).get());
  await assertFails(bobDb.collection("orders").doc(orderId2).update({ status: "Cancelled", updatedAt: pastTime(500) }));
  await assertFails(aliceDb.collection("orders").get()); // unfiltered list denied for customer

  // Admin advances to Shipped, after which owner cannot cancel
  await assertSucceeds(adminDb.collection("orders").doc(orderId2).update({ status: "Shipped", updatedAt: pastTime(500) }));
  await assertFails(aliceDb.collection("orders").doc(orderId2).update({ status: "Cancelled", updatedAt: pastTime(200) }));
});

// 12. Service Tickets: Ownership, Status Forgery, & Terminal Resolved Lock
test("12. Service Tickets: valid create/edit works; status forgery, cross-user IDOR, and Resolved edits fail", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const adminDb = testEnv.authenticatedContext(ADMIN_UID, { email: ADMIN_EMAIL, email_verified: true }).firestore();
  const now = pastTime(4000);

  const validTicket = {
    userId: ALICE_UID,
    ticketNumber: "TKT-991001",
    customerName: "Alice Patel",
    phone: "9876543210",
    email: "alice@example.com",
    deviceModel: "HP LaserJet Pro M404n",
    serialNumber: "VNB3K11223",
    issueDescription: "Paper jam sensor triggers on every 3rd page",
    priority: "Urgent",
    status: "Open",
    createdAt: now,
    updatedAt: now,
  };

  // Cannot create ticket with status != Open or invalid priority
  await assertFails(aliceDb.collection("service_tickets").doc("tkt_bad_status").set({ ...validTicket, status: "Resolved" }));
  await assertFails(aliceDb.collection("service_tickets").doc("tkt_bad_prio").set({ ...validTicket, priority: "VIP" }));

  // Valid create succeeds
  await assertSucceeds(aliceDb.collection("service_tickets").doc("tkt_1").set(validTicket));

  // Owner can edit issueDescription while Open
  await assertSucceeds(
    aliceDb.collection("service_tickets").doc("tkt_1").update({
      issueDescription: "Updated: jam occurs specifically in tray 2",
      updatedAt: pastTime(1500),
    })
  );

  // Cross-user Bob cannot read or mutate
  await assertFails(bobDb.collection("service_tickets").doc("tkt_1").get());
  await assertFails(aliceDb.collection("service_tickets").get());

  // Admin resolves ticket -> owner can no longer mutate terminal Resolved ticket
  await assertSucceeds(adminDb.collection("service_tickets").doc("tkt_1").update({ status: "Resolved", updatedAt: pastTime(1000) }));
  await assertFails(
    aliceDb.collection("service_tickets").doc("tkt_1").update({
      issueDescription: "Post-resolution tamper",
      updatedAt: pastTime(500),
    })
  );
  await assertFails(aliceDb.collection("service_tickets").doc("tkt_1").delete());
});

// 13. Quotes & Contact Inquiries: Ownership, Bounds, & Immutability
test("13. Quotes & Contacts: owner creates within schema bounds; status forgery, customer updates, and cross-user reads fail", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const adminDb = testEnv.authenticatedContext(ADMIN_UID, { email: ADMIN_EMAIL, email_verified: true }).firestore();
  const now = pastTime(4000);

  const validQuote = {
    userId: ALICE_UID,
    productId: "canon_g3000",
    productName: "Canon PIXMA G3000",
    customerName: "Alice Patel",
    email: "alice@example.com",
    phone: "9876543210",
    quantity: 5,
    notes: "Need GST invoice for office",
    status: "Pending",
    createdAt: now,
    updatedAt: now,
  };

  await assertFails(aliceDb.collection("quotes").doc("q_bad_qty").set({ ...validQuote, quantity: 0 }));
  await assertFails(aliceDb.collection("quotes").doc("q_bad_status").set({ ...validQuote, status: "Quoted" }));
  await assertSucceeds(aliceDb.collection("quotes").doc("q_1").set(validQuote));
  await assertFails(aliceDb.collection("quotes").doc("q_1").update({ status: "Quoted", updatedAt: pastTime(500) }));
  await assertFails(bobDb.collection("quotes").doc("q_1").get());
  await assertSucceeds(adminDb.collection("quotes").doc("q_1").update({ status: "Quoted", updatedAt: pastTime(500) }));

  const validContact = {
    userId: ALICE_UID,
    name: "Alice Patel",
    email: "alice@example.com",
    phone: "9876543210",
    subject: "Bulk AMC Inquiry",
    message: "Looking for annual maintenance for 6 office printers.",
    status: "New",
    createdAt: now,
  };

  await assertFails(aliceDb.collection("contacts").doc("c_bad_status").set({ ...validContact, status: "Reviewed" }));
  await assertFails(aliceDb.collection("contacts").doc("c_short_msg").set({ ...validContact, message: "Hi" }));
  await assertSucceeds(aliceDb.collection("contacts").doc("c_1").set(validContact));
  await assertFails(aliceDb.collection("contacts").doc("c_1").update({ status: "Reviewed" }));
  await assertFails(bobDb.collection("contacts").doc("c_1").get());
  await assertSucceeds(adminDb.collection("contacts").doc("c_1").update({ status: "Reviewed" }));
});

// 14. Customer Product Reviews (/products/{productId}/reviews/{uid})
test("14. Product Reviews: owner create/update/delete works; rating bounds, spoofing, and cross-user tampering fail", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const adminDb = testEnv.authenticatedContext(ADMIN_UID, { email: ADMIN_EMAIL, email_verified: true }).firestore();
  const now = pastTime(4000);

  const productId = "canon_g3000";
  const reviewsCol = (db) => db.collection("products").doc(productId).collection("reviews");

  const validReview = {
    productId,
    userId: ALICE_UID,
    authorName: "Alice Patel",
    rating: 5,
    comment: "Prints crisp documents and ink bottles last for months!",
    verifiedBuyer: true,
    createdAt: now,
    updatedAt: now,
  };

  // Unauthenticated read/write blocked
  await assertFails(unauthDb.collection("products").doc(productId).collection("reviews").get());
  await assertFails(unauthDb.collection("products").doc(productId).collection("reviews").doc(ALICE_UID).set(validReview));

  // Invalid bounds & spoofing blocked
  await assertFails(reviewsCol(aliceDb).doc(ALICE_UID).set({ ...validReview, rating: 0 }));
  await assertFails(reviewsCol(aliceDb).doc(ALICE_UID).set({ ...validReview, rating: 6 }));
  await assertFails(reviewsCol(aliceDb).doc(ALICE_UID).set({ ...validReview, comment: "ok" }));
  await assertFails(reviewsCol(aliceDb).doc(BOB_UID).set({ ...validReview, userId: BOB_UID }));
  await assertFails(reviewsCol(aliceDb).doc(ALICE_UID).set({ ...validReview, productId: "other_prod" }));

  // Valid create succeeds & other signed-in users can read reviews
  await assertSucceeds(reviewsCol(aliceDb).doc(ALICE_UID).set(validReview));
  const listSnap = await assertSucceeds(reviewsCol(bobDb).get());
  assert.equal(listSnap.size, 1);

  // Owner can update their own review while preserving createdAt
  await assertSucceeds(
    reviewsCol(aliceDb).doc(ALICE_UID).update({
      rating: 4,
      comment: "Updated: great print quality, setup took 10 minutes.",
      updatedAt: pastTime(500),
    })
  );

  // Bob cannot update or delete Alice's review
  await assertFails(
    reviewsCol(bobDb).doc(ALICE_UID).update({
      rating: 1,
      comment: "Fake negative review hijack",
      updatedAt: pastTime(300),
    })
  );
  await assertFails(reviewsCol(bobDb).doc(ALICE_UID).delete());

  // Owner can delete their own review; admin can also moderate/delete a review
  await assertSucceeds(reviewsCol(aliceDb).doc(ALICE_UID).delete());
  await assertSucceeds(reviewsCol(bobDb).doc(BOB_UID).set({ ...validReview, userId: BOB_UID, authorName: "Bob" }));
  await assertSucceeds(reviewsCol(adminDb).doc(BOB_UID).delete());
});

// 15. Persisted Gemini AI Chat History (/users/{userId}/ai_chat_messages/{messageId})
test("15. AI Chat Messages: owner create/list/delete succeeds; updates, invalid payloads, and cross-user access fail", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const now = pastTime(3000);

  const aliceChat = (db) => db.collection("users").doc(ALICE_UID).collection("ai_chat_messages");

  const validUserMsg = {
    sender: "USER",
    text: "Which wireless printer is best for home use?",
    matchedProductIds: [],
    sequenceOrder: 1732800001000,
    createdAt: now,
  };

  const validAssistantMsg = {
    sender: "ASSISTANT",
    text: "The Canon PIXMA G3000 All-in-One is great for home printing at ₹13,499.",
    matchedProductIds: ["canon_pixma_g3000"],
    sequenceOrder: 1732800002000,
    createdAt: pastTime(2000),
  };

  // Unauthenticated read/write blocked
  await assertFails(aliceChat(unauthDb).get());
  await assertFails(aliceChat(unauthDb).doc("u_msg001").set(validUserMsg));

  // Invalid sender, empty text, oversized product list, future timestamp, and unexpected `id` key blocked
  await assertFails(aliceChat(aliceDb).doc("bad_sender").set({ ...validUserMsg, sender: "SYSTEM" }));
  await assertFails(aliceChat(aliceDb).doc("empty_text").set({ ...validUserMsg, text: "" }));
  await assertFails(
    aliceChat(aliceDb).doc("too_many_products").set({
      ...validAssistantMsg,
      matchedProductIds: ["p1", "p2", "p3", "p4", "p5", "p6", "p7", "p8", "p9"],
    })
  );
  await assertFails(
    aliceChat(aliceDb).doc("future_ts").set({ ...validUserMsg, createdAt: new Date(Date.now() + 60000) })
  );
  await assertFails(
    aliceChat(aliceDb).doc("extra_id").set({ ...validUserMsg, id: "extra_id" })
  );

  // Owner create & list succeed (mirroring observeAiChatMessages)
  await assertSucceeds(aliceChat(aliceDb).doc("u_msg001").set(validUserMsg));
  await assertSucceeds(aliceChat(aliceDb).doc("a_msg002").set(validAssistantMsg));
  const snap = await assertSucceeds(aliceChat(aliceDb).get());
  assert.equal(snap.size, 2);

  // Messages are immutable (updates rejected)
  await assertFails(aliceChat(aliceDb).doc("u_msg001").update({ text: "Tampered text" }));

  // Cross-user read, create, and delete strictly denied
  await assertFails(aliceChat(bobDb).get());
  await assertFails(aliceChat(bobDb).doc("u_msg001").get());
  await assertFails(aliceChat(bobDb).doc("bob_inject").set(validUserMsg));
  await assertFails(aliceChat(bobDb).doc("u_msg001").delete());

  // Owner can clear/delete their own chat history
  await assertSucceeds(aliceChat(aliceDb).doc("u_msg001").delete());
  await assertSucceeds(aliceChat(aliceDb).doc("a_msg002").delete());
});

