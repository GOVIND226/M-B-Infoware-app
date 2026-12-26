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

// 1. Guest Storefront Reads vs Strict Unauthenticated Denial Across Private/Admin Collections
test("01. Guest storefront allows active products & published config reads; all private, draft, and write paths are denied", async () => {
  const adminDb = testEnv.authenticatedContext(ADMIN_UID, { email: ADMIN_EMAIL, email_verified: true }).firestore();
  await assertSucceeds(adminDb.collection("products").doc("canon_g3000").set(makeProduct()));
  await assertSucceeds(adminDb.collection("products").doc("draft_hidden").set(makeProduct({ active: false })));

  const unauthDb = testEnv.unauthenticatedContext().firestore();
  // Guest storefront reads allowed on active products, product reviews, published config, and published campaigns
  const guestActive = await assertSucceeds(unauthDb.collection("products").where("active", "==", true).get());
  assert.equal(guestActive.size, 1);
  await assertSucceeds(unauthDb.collection("products").doc("canon_g3000").collection("reviews").get());
  await assertSucceeds(unauthDb.collection("app_config").doc("published").get());
  await assertSucceeds(unauthDb.collection("app_config").doc("published").collection("campaigns").where("status", "==", "PUBLISHED").get());

  // Unfiltered product lists, hidden drafts, guest writes, and all private/admin collections strictly denied
  await assertFails(unauthDb.collection("products").get());
  await assertFails(unauthDb.collection("products").doc("draft_hidden").get());
  await assertFails(unauthDb.collection("products").doc("canon_g3000").delete());
  await assertFails(unauthDb.collection("admins").doc(ADMIN_UID).get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("cart").get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("addresses").get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("wishlist").get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("security_logs").get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("ai_chat_messages").get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("meta").doc("clock_sync").get());
  await assertFails(unauthDb.collection("app_config").doc("draft").get());
  await assertFails(unauthDb.collection("app_config").doc("published").collection("history").get());
  await assertFails(unauthDb.collection("orders").where("userId", "==", ALICE_UID).get());
  await assertFails(unauthDb.collection("service_tickets").where("userId", "==", ALICE_UID).get());
  await assertFails(unauthDb.collection("quotes").where("userId", "==", ALICE_UID).get());
  await assertFails(unauthDb.collection("contacts").where("userId", "==", ALICE_UID).get());
  await assertFails(unauthDb.collection("ai_feedback_reports").get());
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
  // Insecure http:// URL in multi-photo gallery MUST be rejected
  await assertFails(
    adminDb.collection("products").doc("bad_gallery").set(
      makeProduct({
        imageUrls: ["https://firebasestorage.googleapis.com/v0/b/mb/o/front.webp", "http://insecure.example.com/side.jpg"],
      })
    )
  );

  await assertSucceeds(
    adminDb.collection("products").doc("canon_g3000").set(
      makeProduct({
        brand: "Canon",
        longDescription: "Full multi-paragraph overview added from MB Infoware Admin App.",
        imageUrl: "https://firebasestorage.googleapis.com/v0/b/mb/o/canon_front.webp",
        imageUrls: [
          "https://firebasestorage.googleapis.com/v0/b/mb/o/canon_front.webp",
          "https://firebasestorage.googleapis.com/v0/b/mb/o/canon_tanks.webp",
          "https://firebasestorage.googleapis.com/v0/b/mb/o/canon_ports.webp",
        ],
        technicalSpecs: ["Brand: Canon", "Resolution: 4800 x 1200 dpi"],
        inTheBox: ["Canon PIXMA G3000 Printer", "4x GI-790 Ink Bottles"],
        warrantySummary: "1 Year Official Canon India Onsite Warranty",
      })
    )
  );
  await assertSucceeds(
    adminDb.collection("products").doc("canon_g3000").update({
      stock: 10,
      imageUrls: [
        "https://firebasestorage.googleapis.com/v0/b/mb/o/canon_front_v2.webp",
        "https://firebasestorage.googleapis.com/v0/b/mb/o/canon_box.webp",
      ],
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

// 12. Service Module Removal & Hyperlocal Surendranagar Zone Engine (/store_settings/service_areas)
test("12. Hyperlocal Zone Engine & Service Removal: /service_tickets 100% denied; 5 Surendranagar pincodes succeed; outside pincode fails until Owner expands /store_settings/service_areas", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const employeeDb = testEnv.authenticatedContext("emp_1", { role: "EMPLOYEE", staffActive: true }).firestore();
  const adminDb = testEnv.authenticatedContext(ADMIN_UID, { email: ADMIN_EMAIL, email_verified: true }).firestore();
  const now = pastTime(4000);

  // 1. /service_tickets is 100% denied for unauth, customers, employees, and owners
  const legacyTicket = {
    userId: ALICE_UID,
    ticketNumber: "TKT-991001",
    customerName: "Alice Patel",
    phone: "9876543210",
    email: "alice@example.com",
    deviceModel: "HP LaserJet Pro M404n",
    issueDescription: "Paper jam",
    priority: "Urgent",
    status: "Received",
    createdAt: now,
    updatedAt: now,
  };
  await assertFails(unauthDb.collection("service_tickets").doc("tkt_1").get());
  await assertFails(aliceDb.collection("service_tickets").doc("tkt_1").set(legacyTicket));
  await assertFails(employeeDb.collection("service_tickets").get());
  await assertFails(adminDb.collection("service_tickets").doc("tkt_1").set(legacyTicket));

  // 2. All 5 launch pincodes succeed by default (Surendranagar, SNR GIDC, Ratanpar/Joravarnagar, Wadhwan, Wadhwan GIDC)
  for (const pin of ["363001", "363002", "363020", "363030", "363035"]) {
    await assertSucceeds(
      aliceDb.collection("orders").doc(`ord_pin_${pin}`).set(makeOrder(ALICE_UID, { customerPincode: pin }))
    );
  }

  // 3. Outside pincode (380001 Ahmedabad) is REJECTED while strictZoneLock default is active
  await assertFails(
    aliceDb.collection("orders").doc("ord_outside_380001").set(
      makeOrder(ALICE_UID, { customerCity: "Ahmedabad", customerPincode: "380001" })
    )
  );

  // 4. Guest & customer can read /store_settings/service_areas; Employee CANNOT write; Owner CAN expand zones!
  await assertSucceeds(unauthDb.collection("store_settings").doc("service_areas").get());
  await assertFails(
    employeeDb.collection("store_settings").doc("service_areas").set({
      strictZoneLock: true,
      serviceSummaryBanner: "Expanded",
      allowedPincodes: ["363001", "380001"],
      updatedAt: pastTime(500),
    })
  );
  await assertSucceeds(
    adminDb.collection("store_settings").doc("service_areas").set({
      strictZoneLock: true,
      serviceSummaryBanner: "Now delivering in Surendranagar & Ahmedabad!",
      allowedPincodes: ["363001", "363002", "363020", "363030", "363035", "380001"],
      updatedAt: pastTime(500),
    })
  );

  // 5. Immediately after Owner adds 380001, Ahmedabad order succeeds with zero app code changes!
  await assertSucceeds(
    aliceDb.collection("orders").doc("ord_expanded_380001").set(
      makeOrder(ALICE_UID, { customerCity: "Ahmedabad", customerPincode: "380001" })
    )
  );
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

  // Guest read allowed for storefront transparency; unauthenticated write blocked
  await assertSucceeds(unauthDb.collection("products").doc(productId).collection("reviews").get());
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

// --- REMOTE CONFIG & SERVER-DRIVEN UI HELPERS ---

function makeTheme(overrides = {}) {
  return {
    primaryHex: "#2563EB",
    secondaryHex: "#16A34A",
    backgroundHex: "#F6F8FC",
    surfaceHex: "#FFFFFF",
    textPrimaryHex: "#0F172A",
    textSecondaryHex: "#475569",
    accentHex: "#1D4ED8",
    ...overrides,
  };
}

function makeHero(overrides = {}) {
  return {
    badgeText: "Trusted Since 1995 • Surendranagar",
    headline: "Printers, Ink & Repair\nMade Simple.",
    subtitle: "Genuine HP & Canon printers, toner refills, and doorstep repair delivered fast.",
    primaryCtaLabel: "Shop Now",
    secondaryCtaLabel: "Book Repair",
    supportTitle: "Need help ordering?",
    supportSubtitle: "Speak directly with our Mega Mall showroom team.",
    ...overrides,
  };
}

function makePromoBanner(overrides = {}) {
  return {
    enabled: true,
    eyebrow: "FESTIVE OFFER",
    title: "Up to 20% Off Wireless Tank Printers",
    subtitle: "Free doorstep delivery across Surendranagar on orders above ₹5,000.",
    ctaLabel: "Explore Deals",
    actionRoute: "SHOP_PRINTERS",
    imageUrl: "https://cdn.mbinfoware.com/banners/festive-printers-2026.webp",
    backgroundHex: "#1D4ED8",
    textHex: "#FFFFFF",
    ...overrides,
  };
}

function makeFeatureFlags(overrides = {}) {
  return {
    aiAssistantEnabled: true,
    serviceRepairEnabled: true,
    quoteRequestsEnabled: true,
    productReviewsEnabled: true,
    wishlistEnabled: true,
    promoBannerEnabled: true,
    maintenanceBannerEnabled: false,
    maintenanceBannerText: "",
    ...overrides,
  };
}

function makeCoreConfig(overrides = {}) {
  return {
    schemaVersion: 1,
    theme: makeTheme(),
    hero: makeHero(),
    promoBanner: makePromoBanner(),
    featureFlags: makeFeatureFlags(),
    homepageSections: [
      "PROMO_BANNER",
      "WELCOME_HERO",
      "CATEGORIES",
      "FEATURED_PRODUCTS",
      "SUPPORT_CARD",
      "FOOTER",
    ],
    ...overrides,
  };
}

function makePublishedAndHistory(version, adminUid, adminEmail, overrides = {}, createdAt = pastTime(8000)) {
  const publishedAt = overrides.publishedAt ?? pastTime(2000);
  const core = makeCoreConfig(overrides.core || {});
  const base = {
    ...core,
    version,
    actionType: overrides.actionType ?? "PUBLISH",
    changeSummary: overrides.changeSummary ?? `Publish storefront config v${version}`,
    publishedByUid: overrides.publishedByUid ?? adminUid,
    publishedByEmail: overrides.publishedByEmail ?? adminEmail,
    publishedAt,
  };
  if (overrides.rolledBackFromVersion !== undefined) {
    base.rolledBackFromVersion = overrides.rolledBackFromVersion;
  }
  const publishedDoc = {
    ...base,
    createdAt,
    updatedAt: publishedAt,
    ...(overrides.publishedExtra || {}),
  };
  const historyDoc = {
    ...base,
    ...(overrides.historyExtra || {}),
  };
  return { publishedDoc, historyDoc };
}

async function commitPublishBatch(db, version, adminUid, adminEmail, overrides = {}, createdAt = pastTime(8000), isUpdate = false) {
  const { publishedDoc, historyDoc } = makePublishedAndHistory(version, adminUid, adminEmail, overrides, createdAt);
  const batch = db.batch();
  const pubRef = db.collection("app_config").doc("published");
  const histRef = pubRef.collection("history").doc(`v_${version}`);
  if (isUpdate) {
    batch.set(pubRef, publishedDoc);
  } else {
    batch.set(pubRef, publishedDoc);
  }
  batch.set(histRef, historyDoc);
  return batch.commit();
}

function makeDraftConfig(adminUid, adminEmail, overrides = {}) {
  const now = pastTime(4000);
  return {
    ...makeCoreConfig(overrides.core || {}),
    baseVersion: overrides.baseVersion ?? 0,
    draftNote: overrides.draftNote ?? "Testing Diwali blue-gold palette",
    updatedByUid: overrides.updatedByUid ?? adminUid,
    updatedByEmail: overrides.updatedByEmail ?? adminEmail,
    createdAt: overrides.createdAt ?? now,
    updatedAt: overrides.updatedAt ?? now,
    ...(overrides.extra || {}),
  };
}

function makeCampaign(adminUid, overrides = {}) {
  const now = pastTime(4000);
  return {
    name: "Diwali Printer Festival",
    status: "PUBLISHED",
    priority: 50,
    startAt: new Date("2026-10-20T00:00:00.000Z"),
    endAt: new Date("2026-11-15T23:59:59.000Z"),
    bannerEnabled: true,
    bannerEyebrow: "DIWALI SPECIAL",
    bannerTitle: "Festive Ink & Printer Combo Sale",
    bannerSubtitle: "Save up to ₹2,500 on Canon & HP tank printers.",
    bannerCtaLabel: "Shop Festive",
    bannerActionRoute: "SHOP_PRINTERS",
    bannerImageUrl: "https://cdn.mbinfoware.com/campaigns/diwali-2026.jpg",
    bannerBackgroundHex: "#9A3412",
    bannerTextHex: "#FFFBEB",
    applyThemeOverride: false,
    updatedByUid: adminUid,
    createdAt: now,
    updatedAt: now,
    ...overrides,
  };
}

// 16. Remote Config Access Control: Admin vs Secondary Admin vs Customer vs Spoofed Admin
test("16. Remote Config RBAC: admins publish & manage drafts; customers read published only; spoofed/unauthorized writes fail", async () => {
  const adminDb = testEnv.authenticatedContext(ADMIN_UID, { email: ADMIN_EMAIL, email_verified: true }).firestore();
  const spoofDb = testEnv.authenticatedContext("spoof_uid", { email: ADMIN_EMAIL, email_verified: false }).firestore();
  const aliceDb = testEnv.authenticatedContext(ALICE_UID, { email: "alice@example.com", email_verified: true }).firestore();
  const staffUid = "staff_admin_01";
  const staffDb = testEnv.authenticatedContext(staffUid, { email: "staff@mbinfoware.com", email_verified: true }).firestore();

  const initialCreated = pastTime(10000);

  // Regular customer and unverified spoof admin cannot publish v1
  await assertFails(commitPublishBatch(aliceDb, 1, ALICE_UID, "alice@example.com", {}, initialCreated));
  await assertFails(commitPublishBatch(spoofDb, 1, "spoof_uid", ADMIN_EMAIL, {}, initialCreated));
  await assertFails(aliceDb.collection("app_config").doc("draft").set(makeDraftConfig(ALICE_UID, "alice@example.com")));
  await assertFails(spoofDb.collection("app_config").doc("draft").set(makeDraftConfig("spoof_uid", ADMIN_EMAIL)));

  // Verified bootstrap admin publishes v1 atomically with history/v_1
  await assertSucceeds(commitPublishBatch(adminDb, 1, ADMIN_UID, ADMIN_EMAIL, {}, initialCreated));
  await assertSucceeds(adminDb.collection("app_config").doc("draft").set(makeDraftConfig(ADMIN_UID, ADMIN_EMAIL, { baseVersion: 1 })));

  // Customer CAN read /app_config/published, CANNOT list /app_config, CANNOT read draft or history
  const pubSnap = await assertSucceeds(aliceDb.collection("app_config").doc("published").get());
  assert.equal(pubSnap.data().version, 1);
  await assertFails(aliceDb.collection("app_config").get());
  await assertFails(aliceDb.collection("app_config").doc("draft").get());
  await assertFails(aliceDb.collection("app_config").doc("published").collection("history").doc("v_1").get());
  await assertFails(aliceDb.collection("app_config").doc("published").collection("history").get());

  // Register secondary staff admin in /admins/{uid} -> can read draft/history and publish v2
  await assertSucceeds(
    adminDb.collection("admins").doc(staffUid).set({
      email: "staff@mbinfoware.com",
      displayName: "Store Manager",
      createdAt: pastTime(5000),
    })
  );
  await assertSucceeds(staffDb.collection("app_config").doc("draft").get());
  await assertSucceeds(staffDb.collection("app_config").doc("published").collection("history").doc("v_1").get());
  await assertSucceeds(
    commitPublishBatch(
      staffDb,
      2,
      staffUid,
      "staff@mbinfoware.com",
      { changeSummary: "Staff admin promo refresh", publishedAt: pastTime(1000) },
      initialCreated,
      true
    )
  );
});

// 17. Monotonic Versioning, Atomic History Sync, & Immutability
test("17. Remote Config Versioning: monotonic v1->v2->v3, atomic history required, skipping/orphans/history tampering rejected", async () => {
  const adminDb = testEnv.authenticatedContext(ADMIN_UID, { email: ADMIN_EMAIL, email_verified: true }).firestore();
  const createdAt = pastTime(15000);
  const pubRef = adminDb.collection("app_config").doc("published");
  const histCol = pubRef.collection("history");

  // Initial publish MUST start at version 1 (v2 or v0 rejected)
  await assertFails(commitPublishBatch(adminDb, 2, ADMIN_UID, ADMIN_EMAIL, {}, createdAt));
  await assertFails(commitPublishBatch(adminDb, 0, ADMIN_UID, ADMIN_EMAIL, {}, createdAt));

  // Publishing WITHOUT atomic history/v_1 doc rejected
  const { publishedDoc: pubV1, historyDoc: histV1 } = makePublishedAndHistory(1, ADMIN_UID, ADMIN_EMAIL, {}, createdAt);
  await assertFails(pubRef.set(pubV1));

  // Writing orphan history/v_1 WITHOUT published doc rejected
  await assertFails(histCol.doc("v_1").set(histV1));

  // Spoofing another publisher UID rejected
  await assertFails(
    commitPublishBatch(adminDb, 1, ALICE_UID, ADMIN_EMAIL, {}, createdAt)
  );

  // Valid atomic publish v1 succeeds
  await assertSucceeds(commitPublishBatch(adminDb, 1, ADMIN_UID, ADMIN_EMAIL, {}, createdAt));

  // Skipping version v1 -> v3 rejected
  await assertFails(commitPublishBatch(adminDb, 3, ADMIN_UID, ADMIN_EMAIL, { publishedAt: pastTime(2000) }, createdAt, true));

  // Re-publishing same version v1 -> v1 rejected
  await assertFails(commitPublishBatch(adminDb, 1, ADMIN_UID, ADMIN_EMAIL, { publishedAt: pastTime(2000) }, createdAt, true));

  // Mismatched theme between published v2 and history/v_2 rejected
  {
    const { publishedDoc, historyDoc } = makePublishedAndHistory(2, ADMIN_UID, ADMIN_EMAIL, { publishedAt: pastTime(1500) }, createdAt);
    historyDoc.theme = makeTheme({ primaryHex: "#DC2626" });
    const badBatch = adminDb.batch();
    badBatch.set(pubRef, publishedDoc);
    badBatch.set(histCol.doc("v_2"), historyDoc);
    await assertFails(badBatch.commit());
  }

  // Tampering with immutable createdAt during v2 update rejected
  await assertFails(
    commitPublishBatch(adminDb, 2, ADMIN_UID, ADMIN_EMAIL, { publishedAt: pastTime(1000) }, pastTime(5000), true)
  );

  // Valid atomic v2 and v3 succeed
  await assertSucceeds(
    commitPublishBatch(
      adminDb,
      2,
      ADMIN_UID,
      ADMIN_EMAIL,
      { core: { theme: makeTheme({ primaryHex: "#0F766E" }) }, publishedAt: pastTime(1500) },
      createdAt,
      true
    )
  );
  await assertSucceeds(
    commitPublishBatch(
      adminDb,
      3,
      ADMIN_UID,
      ADMIN_EMAIL,
      { core: { theme: makeTheme({ primaryHex: "#7C3AED" }) }, publishedAt: pastTime(500) },
      createdAt,
      true
    )
  );

  // Decrementing version v3 -> v2 rejected
  await assertFails(
    commitPublishBatch(adminDb, 2, ADMIN_UID, ADMIN_EMAIL, { publishedAt: pastTime(200) }, createdAt, true)
  );

  // Published config cannot be deleted; history snapshots are strictly immutable (no update/delete)
  await assertFails(pubRef.delete());
  await assertFails(histCol.doc("v_1").update({ changeSummary: "Rewritten history" }));
  await assertFails(histCol.doc("v_1").delete());

  // Bootstrap admin can list full publishing history (v1, v2, v3)
  const histSnap = await assertSucceeds(histCol.get());
  assert.equal(histSnap.size, 3);
});

// 18. Draft Staging Lifecycle & Draft-to-Publish Promotion
test("18. Remote Config Drafts: admin create/update/delete draft works; shadow keys and UID spoofing fail", async () => {
  const adminDb = testEnv.authenticatedContext(ADMIN_UID, { email: ADMIN_EMAIL, email_verified: true }).firestore();
  const draftRef = adminDb.collection("app_config").doc("draft");
  const created = pastTime(9000);

  // Shadow key, negative baseVersion, future timestamp, and spoofed UID rejected
  await assertFails(draftRef.set(makeDraftConfig(ADMIN_UID, ADMIN_EMAIL, { extra: { ghostField: true } })));
  await assertFails(draftRef.set(makeDraftConfig(ADMIN_UID, ADMIN_EMAIL, { baseVersion: -1 })));
  await assertFails(draftRef.set(makeDraftConfig(ADMIN_UID, ADMIN_EMAIL, { updatedAt: new Date(Date.now() + 60000) })));
  await assertFails(draftRef.set(makeDraftConfig(ALICE_UID, ADMIN_EMAIL)));

  // Valid create + repeated updates + delete succeed
  await assertSucceeds(draftRef.set(makeDraftConfig(ADMIN_UID, ADMIN_EMAIL, { createdAt: created, updatedAt: created })));
  await assertSucceeds(
    draftRef.update({
      draftNote: "Updated draft headline before preview",
      hero: makeHero({ headline: "Monsoon Printer Mega Sale" }),
      updatedByUid: ADMIN_UID,
      updatedAt: pastTime(1000),
    })
  );
  // Cannot alter immutable createdAt on draft update
  await assertFails(
    draftRef.update({
      draftNote: "Tamper createdAt",
      createdAt: pastTime(500),
      updatedAt: pastTime(500),
    })
  );
  await assertSucceeds(draftRef.delete());
});

// 19. One-Click Rollback Permissions, Monotonic Versioning & Historical Authenticity
test("19. One-Click Rollback: verified rollback to v1 creates monotonic v3 with authentic snapshot; fake/tampered rollbacks fail", async () => {
  const adminDb = testEnv.authenticatedContext(ADMIN_UID, { email: ADMIN_EMAIL, email_verified: true }).firestore();
  const aliceDb = testEnv.authenticatedContext(ALICE_UID, { email: "alice@example.com", email_verified: true }).firestore();
  const createdAt = pastTime(15000);

  const v1Core = makeCoreConfig({
    theme: makeTheme({ primaryHex: "#2563EB" }),
    homepageSections: ["PROMO_BANNER", "WELCOME_HERO", "CATEGORIES", "FEATURED_PRODUCTS", "SUPPORT_CARD", "FOOTER"],
  });
  const v2Core = makeCoreConfig({
    theme: makeTheme({ primaryHex: "#B45309", accentHex: "#D97706" }),
    homepageSections: ["WELCOME_HERO", "PROMO_BANNER", "FEATURED_PRODUCTS", "CATEGORIES", "SUPPORT_CARD", "FOOTER"],
  });

  // Publish v1 and v2
  await assertSucceeds(commitPublishBatch(adminDb, 1, ADMIN_UID, ADMIN_EMAIL, { core: v1Core, publishedAt: pastTime(9000) }, createdAt));
  await assertSucceeds(commitPublishBatch(adminDb, 2, ADMIN_UID, ADMIN_EMAIL, { core: v2Core, publishedAt: pastTime(5000) }, createdAt, true));

  // Non-admin cannot execute rollback
  await assertFails(
    commitPublishBatch(
      aliceDb,
      3,
      ALICE_UID,
      "alice@example.com",
      { actionType: "ROLLBACK", rolledBackFromVersion: 1, core: v1Core, changeSummary: "Unauthorized rollback", publishedAt: pastTime(2000) },
      createdAt,
      true
    )
  );

  // Rollback missing rolledBackFromVersion rejected
  await assertFails(
    commitPublishBatch(
      adminDb,
      3,
      ADMIN_UID,
      ADMIN_EMAIL,
      { actionType: "ROLLBACK", core: v1Core, changeSummary: "Missing target", publishedAt: pastTime(2000) },
      createdAt,
      true
    )
  );

  // PUBLISH illegally supplying rolledBackFromVersion rejected
  await assertFails(
    commitPublishBatch(
      adminDb,
      3,
      ADMIN_UID,
      ADMIN_EMAIL,
      { actionType: "PUBLISH", rolledBackFromVersion: 1, core: v1Core, changeSummary: "Conflicting flags", publishedAt: pastTime(2000) },
      createdAt,
      true
    )
  );

  // Rollback targeting non-existent or >= current version rejected
  await assertFails(
    commitPublishBatch(
      adminDb,
      3,
      ADMIN_UID,
      ADMIN_EMAIL,
      { actionType: "ROLLBACK", rolledBackFromVersion: 3, core: v1Core, changeSummary: "Self rollback", publishedAt: pastTime(2000) },
      createdAt,
      true
    )
  );
  await assertFails(
    commitPublishBatch(
      adminDb,
      3,
      ADMIN_UID,
      ADMIN_EMAIL,
      { actionType: "ROLLBACK", rolledBackFromVersion: 99, core: v1Core, changeSummary: "Ghost version", publishedAt: pastTime(2000) },
      createdAt,
      true
    )
  );

  // Tampered rollback claiming v1 while injecting modified colors that don't match history/v_1 rejected!
  await assertFails(
    commitPublishBatch(
      adminDb,
      3,
      ADMIN_UID,
      ADMIN_EMAIL,
      {
        actionType: "ROLLBACK",
        rolledBackFromVersion: 1,
        core: { ...v1Core, theme: makeTheme({ primaryHex: "#EC4899" }) },
        changeSummary: "Tampered rollback payload",
        publishedAt: pastTime(2000),
      },
      createdAt,
      true
    )
  );

  // Authentic atomic one-click rollback to v1 -> published as monotonic v3 succeeds!
  await assertSucceeds(
    commitPublishBatch(
      adminDb,
      3,
      ADMIN_UID,
      ADMIN_EMAIL,
      {
        actionType: "ROLLBACK",
        rolledBackFromVersion: 1,
        core: v1Core,
        changeSummary: "Rollback to v1 Royal Blue theme",
        publishedAt: pastTime(1500),
      },
      createdAt,
      true
    )
  );

  // Subsequent normal PUBLISH (v4, removing rolledBackFromVersion) succeeds cleanly
  await assertSucceeds(
    commitPublishBatch(
      adminDb,
      4,
      ADMIN_UID,
      ADMIN_EMAIL,
      {
        actionType: "PUBLISH",
        core: v2Core,
        changeSummary: "Re-launch refined festive theme",
        publishedAt: pastTime(500),
      },
      createdAt,
      true
    )
  );
});

// 20. Malformed Configs: Invalid Theme Colors, Coil Banner URLs, Feature Flags & Homepage Sections
test("20. Config Validation: invalid hex colors, non-HTTPS banner URLs, duplicate/unknown sections, and malformed flags are rejected", async () => {
  const adminDb = testEnv.authenticatedContext(ADMIN_UID, { email: ADMIN_EMAIL, email_verified: true }).firestore();
  const draftRef = adminDb.collection("app_config").doc("draft");

  // Invalid theme hex colors
  await assertFails(draftRef.set(makeDraftConfig(ADMIN_UID, ADMIN_EMAIL, { core: { theme: makeTheme({ primaryHex: "blue" }) } })));
  await assertFails(draftRef.set(makeDraftConfig(ADMIN_UID, ADMIN_EMAIL, { core: { theme: makeTheme({ primaryHex: "#12345" }) } })));
  await assertFails(draftRef.set(makeDraftConfig(ADMIN_UID, ADMIN_EMAIL, { core: { theme: makeTheme({ accentHex: "#ZZZZZZ" }) } })));
  await assertFails(draftRef.set(makeDraftConfig(ADMIN_UID, ADMIN_EMAIL, { core: { theme: makeTheme({ secondaryHex: "16A34A" }) } })));
  // Identical background and primary text color (unreadable UI guard)
  await assertFails(
    draftRef.set(makeDraftConfig(ADMIN_UID, ADMIN_EMAIL, { core: { theme: makeTheme({ backgroundHex: "#FFFFFF", textPrimaryHex: "#FFFFFF" }) } }))
  );
  // Shadow field or missing required key inside nested theme map rejected
  await assertFails(
    draftRef.set(makeDraftConfig(ADMIN_UID, ADMIN_EMAIL, { core: { theme: makeTheme({ shadowHex: "#000000" }) } }))
  );
  {
    const incompleteTheme = makeTheme();
    delete incompleteTheme.accentHex;
    await assertFails(
      draftRef.set(makeDraftConfig(ADMIN_UID, ADMIN_EMAIL, { core: { theme: incompleteTheme } }))
    );
  }

  // Invalid Coil remote banner image URLs (only empty string or valid https:// allowed)
  await assertFails(
    draftRef.set(makeDraftConfig(ADMIN_UID, ADMIN_EMAIL, { core: { promoBanner: makePromoBanner({ imageUrl: "http://cdn.example.com/banner.jpg" }) } }))
  );
  await assertFails(
    draftRef.set(makeDraftConfig(ADMIN_UID, ADMIN_EMAIL, { core: { promoBanner: makePromoBanner({ imageUrl: "javascript:alert(1)" }) } }))
  );
  await assertFails(
    draftRef.set(makeDraftConfig(ADMIN_UID, ADMIN_EMAIL, { core: { promoBanner: makePromoBanner({ imageUrl: "https://cdn.example.com/has spaces.png" }) } }))
  );

  // Invalid promo banner fields (enabled with empty title, identical bg/text, unknown route)
  await assertFails(
    draftRef.set(makeDraftConfig(ADMIN_UID, ADMIN_EMAIL, { core: { promoBanner: makePromoBanner({ enabled: true, title: "" }) } }))
  );
  await assertFails(
    draftRef.set(makeDraftConfig(ADMIN_UID, ADMIN_EMAIL, { core: { promoBanner: makePromoBanner({ backgroundHex: "#111111", textHex: "#111111" }) } }))
  );
  await assertFails(
    draftRef.set(makeDraftConfig(ADMIN_UID, ADMIN_EMAIL, { core: { promoBanner: makePromoBanner({ actionRoute: "EXTERNAL_WEBVIEW" }) } }))
  );

  // Invalid feature flags (maintenance enabled without message text)
  await assertFails(
    draftRef.set(
      makeDraftConfig(ADMIN_UID, ADMIN_EMAIL, {
        core: { featureFlags: makeFeatureFlags({ maintenanceBannerEnabled: true, maintenanceBannerText: "Hi" }) },
      })
    )
  );

  // Invalid homepageSections (empty, unknown key, duplicate key)
  await assertFails(draftRef.set(makeDraftConfig(ADMIN_UID, ADMIN_EMAIL, { core: { homepageSections: [] } })));
  await assertFails(draftRef.set(makeDraftConfig(ADMIN_UID, ADMIN_EMAIL, { core: { homepageSections: ["WELCOME_HERO", "UNKNOWN_BLOCK"] } })));
  await assertFails(draftRef.set(makeDraftConfig(ADMIN_UID, ADMIN_EMAIL, { core: { homepageSections: ["WELCOME_HERO", "WELCOME_HERO"] } })));

  // Valid draft with empty imageUrl and reordered subset of sections succeeds
  await assertSucceeds(
    draftRef.set(
      makeDraftConfig(ADMIN_UID, ADMIN_EMAIL, {
        core: {
          promoBanner: makePromoBanner({ imageUrl: "" }),
          homepageSections: ["WELCOME_HERO", "FEATURED_PRODUCTS", "CATEGORIES", "FOOTER"],
        },
      })
    )
  );
});

// 21. Scheduled Campaigns: Date Validation, Theme Overrides, & Status Isolation
test("21. Scheduled Campaigns: invalid dates/URLs/overrides fail; customers query PUBLISHED only; admins manage full lifecycle", async () => {
  const adminDb = testEnv.authenticatedContext(ADMIN_UID, { email: ADMIN_EMAIL, email_verified: true }).firestore();
  const aliceDb = testEnv.authenticatedContext(ALICE_UID, { email: "alice@example.com", email_verified: true }).firestore();
  const campaignsCol = (db) => db.collection("app_config").doc("published").collection("campaigns");

  // Regular customer cannot create campaigns
  await assertFails(campaignsCol(aliceDb).doc("camp_unauth").set(makeCampaign(ALICE_UID)));

  // Invalid campaign dates: endAt == startAt, endAt < startAt, out-of-range dates
  const t1 = new Date("2026-12-01T00:00:00.000Z");
  await assertFails(campaignsCol(adminDb).doc("bad_same").set(makeCampaign(ADMIN_UID, { startAt: t1, endAt: t1 })));
  await assertFails(
    campaignsCol(adminDb).doc("bad_order").set(
      makeCampaign(ADMIN_UID, { startAt: new Date("2026-12-10T00:00:00.000Z"), endAt: new Date("2026-12-01T00:00:00.000Z") })
    )
  );
  await assertFails(
    campaignsCol(adminDb).doc("bad_old").set(
      makeCampaign(ADMIN_UID, { startAt: new Date("2020-01-01T00:00:00.000Z"), endAt: new Date("2026-12-01T00:00:00.000Z") })
    )
  );
  await assertFails(
    campaignsCol(adminDb).doc("bad_far").set(
      makeCampaign(ADMIN_UID, { startAt: new Date("2026-12-01T00:00:00.000Z"), endAt: new Date("2040-01-01T00:00:00.000Z") })
    )
  );

  // Invalid priority, invalid status, non-HTTPS banner image URL, mismatched themeOverride flag
  await assertFails(campaignsCol(adminDb).doc("bad_prio").set(makeCampaign(ADMIN_UID, { priority: 0 })));
  await assertFails(campaignsCol(adminDb).doc("bad_prio2").set(makeCampaign(ADMIN_UID, { priority: 101 })));
  await assertFails(campaignsCol(adminDb).doc("bad_status").set(makeCampaign(ADMIN_UID, { status: "LIVE" })));
  await assertFails(
    campaignsCol(adminDb).doc("bad_url").set(makeCampaign(ADMIN_UID, { bannerImageUrl: "http://insecure.example.com/a.png" }))
  );
  await assertFails(
    campaignsCol(adminDb).doc("missing_override").set(makeCampaign(ADMIN_UID, { applyThemeOverride: true }))
  );
  await assertFails(
    campaignsCol(adminDb).doc("extra_override").set(makeCampaign(ADMIN_UID, { applyThemeOverride: false, themeOverride: makeTheme() }))
  );
  await assertFails(
    campaignsCol(adminDb).doc("bad_override_hex").set(
      makeCampaign(ADMIN_UID, { applyThemeOverride: true, themeOverride: makeTheme({ primaryHex: "#BAD" }) })
    )
  );

  // Valid PUBLISHED campaign with themeOverride + valid DRAFT campaign succeed
  await assertSucceeds(
    campaignsCol(adminDb).doc("camp_diwali").set(
      makeCampaign(ADMIN_UID, {
        status: "PUBLISHED",
        applyThemeOverride: true,
        themeOverride: makeTheme({ primaryHex: "#B45309", accentHex: "#D97706" }),
      })
    )
  );
  await assertSucceeds(
    campaignsCol(adminDb).doc("camp_newyear_draft").set(
      makeCampaign(ADMIN_UID, {
        name: "New Year Preview Draft",
        status: "DRAFT",
        startAt: new Date("2026-12-28T00:00:00.000Z"),
        endAt: new Date("2027-01-05T23:59:59.000Z"),
      })
    )
  );

  // Customer reads PUBLISHED campaigns via filtered query, but CANNOT read DRAFT or run unfiltered list
  const pubCampaigns = await assertSucceeds(campaignsCol(aliceDb).where("status", "==", "PUBLISHED").get());
  assert.equal(pubCampaigns.size, 1);
  await assertFails(campaignsCol(aliceDb).get());
  await assertFails(campaignsCol(aliceDb).doc("camp_newyear_draft").get());

  // Admin can list all campaigns, update status, and delete
  const allCampaigns = await assertSucceeds(campaignsCol(adminDb).get());
  assert.equal(allCampaigns.size, 2);
  await assertSucceeds(
    campaignsCol(adminDb).doc("camp_newyear_draft").update({
      status: "PUBLISHED",
      updatedByUid: ADMIN_UID,
      updatedAt: pastTime(500),
    })
  );
  await assertSucceeds(campaignsCol(adminDb).doc("camp_newyear_draft").delete());
});

// 22. Server Clock Sync Anchor (/users/{userId}/meta/clock_sync)
test("22. Server Clock Sync Anchor: owner updates valid serverTime; future timestamps, extra fields, wrong IDs, and cross-user access fail", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const aliceMeta = (db) => db.collection("users").doc(ALICE_UID).collection("meta");

  // Reject wrong doc ID, extra fields, and future serverTime
  await assertFails(aliceMeta(aliceDb).doc("other_meta").set({ serverTime: pastTime(1000) }));
  await assertFails(aliceMeta(aliceDb).doc("clock_sync").set({ serverTime: pastTime(1000), offsetOverride: 99999 }));
  await assertFails(aliceMeta(aliceDb).doc("clock_sync").set({ serverTime: new Date(Date.now() + 60000) }));

  // Owner create, update, get succeed; list denied
  await assertSucceeds(aliceMeta(aliceDb).doc("clock_sync").set({ serverTime: pastTime(2000) }));
  await assertSucceeds(aliceMeta(aliceDb).doc("clock_sync").update({ serverTime: pastTime(500) }));
  await assertSucceeds(aliceMeta(aliceDb).doc("clock_sync").get());
  await assertFails(aliceMeta(aliceDb).get());

  // Cross-user access denied
  await assertFails(aliceMeta(bobDb).doc("clock_sync").get());
  await assertFails(aliceMeta(bobDb).doc("clock_sync").set({ serverTime: pastTime(500) }));

  // Owner cleanup succeeds
  await assertSucceeds(aliceMeta(aliceDb).doc("clock_sync").delete());
});

// 23. ₹1 Price Tampering Prevention & AI Feedback Moderation Reports
test("23. Price Tampering & AI Moderation: ₹1 cart/order line items fail against live /products; valid AI feedback report succeeds", async () => {
  const adminDb = testEnv.authenticatedContext(ADMIN_UID, { email: ADMIN_EMAIL, email_verified: true, admin: true }).firestore();
  const aliceDb = testEnv.authenticatedContext(ALICE_UID, { email: "alice@example.com", email_verified: true }).firestore();

  await assertSucceeds(adminDb.collection("products").doc("canon_g3000").set(makeProduct({ price: 13499, mrp: 15999 })));

  // Attempting to add ₹13,499 Canon printer to cart at ₹1 MUST fail against seeded /products/canon_g3000
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("cart").doc("canon_g3000").set({
      productId: "canon_g3000",
      productName: "Canon PIXMA G3000 All-in-One",
      category: "Printers",
      price: 1,
      mrp: 15999,
      quantity: 1,
      imageKey: "canon_printer",
      createdAt: pastTime(500),
      updatedAt: pastTime(500),
    })
  );

  // Exact live price succeeds
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("cart").doc("canon_g3000").set({
      productId: "canon_g3000",
      productName: "Canon PIXMA G3000 All-in-One",
      category: "Printers",
      price: 13499,
      mrp: 15999,
      quantity: 1,
      imageKey: "canon_printer",
      createdAt: pastTime(500),
      updatedAt: pastTime(500),
    })
  );

  // Valid Google Play AI moderation report succeeds for signed-in user; reading others' reports denied
  await assertSucceeds(
    aliceDb.collection("ai_feedback_reports").doc("rep_101").set({
      userId: ALICE_UID,
      messageId: "asst_msg_1",
      reason: "Inaccurate price or stock",
      details: "Quoted old toner price",
      assistantExcerpt: "HP 12A toner is ₹3,999.",
      status: "OPEN",
      createdAt: pastTime(500),
    })
  );
  await assertFails(aliceDb.collection("ai_feedback_reports").get());
  const modQueue = await assertSucceeds(adminDb.collection("ai_feedback_reports").get());
  assert.equal(modQueue.size, 1);
});

// 24. Owner vs Employee RBAC, Two-Way Quote Acceptance, Audit Logs & FCM Tokens
test("24. Owner vs Employee RBAC, two-way Quote replies, FCM token isolation, and Store Settings", async () => {
  const ownerDb = testEnv.authenticatedContext(ADMIN_UID, {
    email: ADMIN_EMAIL,
    email_verified: true,
    role: "OWNER",
    staffActive: true,
  }).firestore();
  const employeeDb = testEnv.authenticatedContext("emp_staff_10", {
    email: "staff@mbinfoware.in",
    email_verified: false,
    role: "EMPLOYEE",
    staffActive: true,
  }).firestore();
  const inactiveEmpDb = testEnv.authenticatedContext("emp_disabled_11", {
    email: "ex@mbinfoware.in",
    role: "EMPLOYEE",
    staffActive: false,
  }).firestore();
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const now = pastTime(3000);

  // Customer creates aligned Quote ('Pending follow-up')
  await assertSucceeds(
    aliceDb.collection("quotes").doc("qt_900").set({
      userId: ALICE_UID,
      productId: "canon_g3000",
      productName: "Canon PIXMA G3000",
      customerName: "Alice Patel",
      email: "alice@example.com",
      phone: "9876543210",
      quantity: 10,
      status: "Pending follow-up",
      createdAt: now,
      updatedAt: now,
    })
  );

  // Active Employee CAN list & update operational modules (Quotes, Orders, Products)
  const empQuotes = await assertSucceeds(employeeDb.collection("quotes").get());
  assert.equal(empQuotes.size, 1);
  await assertSucceeds(
    employeeDb.collection("quotes").doc("qt_900").update({
      status: "Quote Sent",
      quotedUnitPrice: 12800,
      adminNote: "Includes GST & local delivery",
      validUntil: "2026-12-10",
      updatedAt: pastTime(1000),
    })
  );

  // Inactive employee is completely blocked
  await assertFails(inactiveEmpDb.collection("quotes").get());

  // Customer CAN accept quote, CANNOT forge quotedUnitPrice
  await assertFails(
    aliceDb.collection("quotes").doc("qt_900").update({
      status: "Accepted",
      quotedUnitPrice: 100,
      updatedAt: pastTime(500),
    })
  );
  await assertSucceeds(
    aliceDb.collection("quotes").doc("qt_900").update({
      status: "Accepted",
      updatedAt: pastTime(500),
    })
  );

  // Employee is STRICTLY DENIED Owner-only modules (Users, Admins, Audit Logs read, Store Settings write, Draft Config)
  await assertFails(employeeDb.collection("users").get());
  await assertFails(employeeDb.collection("admins").get());
  await assertFails(employeeDb.collection("admin_audit_logs").get());
  await assertFails(employeeDb.collection("app_config").doc("draft").get());
  await assertFails(
    employeeDb.collection("store_settings").doc("general").set({
      contactEmail: "mbinfoware@gmail.com",
      contactPhone: "+91 9426218263",
      whatsappNumber: "919426218263",
      storeLocation: "Mega Mall, Surendranagar",
      updatedAt: pastTime(500),
    })
  );

  // Employee can append own audit log; only Owner can read audit logs and update Store Settings
  await assertSucceeds(
    employeeDb.collection("admin_audit_logs").doc("log_emp_1").set({
      actorId: "emp_staff_10",
      actorRole: "EMPLOYEE",
      action: "QUOTE_PRICED",
      resourceType: "quote",
      resourceId: "qt_900",
      createdAt: pastTime(400),
    })
  );
  const ownerAuditSnap = await assertSucceeds(ownerDb.collection("admin_audit_logs").get());
  assert.equal(ownerAuditSnap.size, 1);

  await assertSucceeds(
    ownerDb.collection("store_settings").doc("general").set({
      contactEmail: "mbinfoware@gmail.com",
      contactPhone: "+91 9426218263",
      whatsappNumber: "919426218263",
      storeLocation: "Shop No. 55-58, Mega Mall, Surendranagar",
      gstin: "24ABCDE1234F1Z5",
      updatedAt: pastTime(300),
    })
  );

  // FCM Token isolation: Alice can register/delete own token; Bob cannot read or hijack Alice's token
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("fcm_tokens").doc("tok_alice_1").set({
      token: "fcm_registration_token_sample_1234567890",
      platform: "ANDROID",
      deviceLabel: "Motorola moto g(30)",
      updatedAt: pastTime(200),
    })
  );
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("fcm_tokens").get());
});

// 25. Moto G30 Regression Proof: Customer Atomic WriteBatch Checkout (₹13,499 GST-Inclusive Canon Printer)
test("25. Customer WriteBatch checkout succeeds cleanly for ₹13,499 GST-inclusive order without tx.get null-resource denial", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID, { email: "alice@example.com", email_verified: true }).firestore();
  const now = pastTime(2000);

  // Seed Alice's cart with Canon PIXMA G3000 at ₹13,499 (GST-inclusive: subtotal=11440, gst=2059, shipping=0, total=13499)
  const cartRef = aliceDb.collection("users").doc(ALICE_UID).collection("cart").doc("canon_pixma_g3000");
  await assertSucceeds(
    cartRef.set({
      productId: "canon_pixma_g3000",
      productName: "Canon PIXMA G3000 All-in-One",
      category: "Printers",
      imageKey: "canon_printer",
      price: 13499,
      mrp: 15999,
      quantity: 1,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Confirm & Place Order atomic WriteBatch (order + line item + cart delete)
  const batch = aliceDb.batch();
  const orderRef = aliceDb.collection("orders").doc("ord_moto_g30_test");
  batch.set(orderRef, {
    userId: ALICE_UID,
    orderNumber: "ORD-MOTOG30",
    status: "Placed",
    paymentMethod: "Cash on Delivery",
    subtotal: 11440,
    gst: 2059,
    shipping: 0,
    total: 13499,
    itemsCount: 1,
    itemsSummary: "Canon PIXMA G3000 All-in-One x1",
    customerName: "Govind Patadia",
    customerEmail: "alice@example.com",
    customerPhone: "9426218263",
    customerAddress: "Mega Mall, Milan Cinema Road",
    customerCity: "Surendranagar",
    customerPincode: "363002",
    createdAt: now,
    updatedAt: now,
  });
  batch.set(orderRef.collection("items").doc("item_1"), {
    userId: ALICE_UID,
    orderId: "ord_moto_g30_test",
    productId: "canon_pixma_g3000",
    productName: "Canon PIXMA G3000 All-in-One",
    category: "Printers",
    price: 13499,
    quantity: 1,
    createdAt: now,
  });
  batch.delete(cartRef);

  await assertSucceeds(batch.commit());
});

// 26. Granular RBAC, /admins permissions map, owner-only cost collections & immutable ledgers
test("26. Granular RBAC: /admins permissions map, immediate deactivation, cost isolation & immutable ledgers", async () => {
  const ownerDb = testEnv.authenticatedContext(ADMIN_UID, {
    email: ADMIN_EMAIL,
    email_verified: true,
    role: "OWNER",
    staffActive: true,
  }).firestore();
  const empDb = testEnv.authenticatedContext("emp_perm_1", {
    email: "perm@mbinfoware.in",
    email_verified: true,
    role: "EMPLOYEE",
    staffActive: true,
  }).firestore();
  const now = pastTime(3000);

  // Owner can store permissions map on /admins/{uid}
  await assertSucceeds(
    ownerDb.collection("admins").doc("emp_perm_1").set({
      email: "perm@mbinfoware.in",
      displayName: "Ops Staff",
      role: "EMPLOYEE",
      active: true,
      mustChangePassword: false,
      permissions: { INVENTORY_MANAGE: true, PRICING_EDIT: false, ORDERS_MANAGE: false },
      createdAt: now,
      updatedAt: now,
    })
  );

  // Seed product
  await assertSucceeds(ownerDb.collection("products").doc("prod_rbac_1").set(makeProduct()));

  // Employee with INVENTORY_MANAGE (no PRICING_EDIT) can update stock but CANNOT change price
  await assertSucceeds(empDb.collection("products").doc("prod_rbac_1").update({ stock: 9, updatedAt: pastTime(500) }));
  await assertFails(empDb.collection("products").doc("prod_rbac_1").update({ price: 999, updatedAt: pastTime(500) }));

  // Employee CANNOT read owner-only wholesale cost collections
  await assertFails(empDb.collection("product_financials").doc("prod_rbac_1").get());
  await assertFails(empDb.collection("inventory_cost_lots").get());
  await assertSucceeds(ownerDb.collection("product_financials").doc("prod_rbac_1").get());
  await assertSucceeds(ownerDb.collection("inventory_cost_lots").get());

  // Client cannot write directly to immutable server-owned ledgers / invoices / tax_profile
  await assertFails(ownerDb.collection("inventory_movements").doc("m1").set({ delta: 1 }));
  await assertFails(ownerDb.collection("invoices").doc("i1").set({ total: 100 }));
  await assertFails(ownerDb.collection("store_settings").doc("tax_profile").set({ gstin: "24ABCDE1234F1Z5" }));

  // Deactivating employee in /admins immediately blocks even while JWT still has staffActive: true
  await assertSucceeds(ownerDb.collection("admins").doc("emp_perm_1").update({ active: false, updatedAt: pastTime(200) }));
  await assertFails(empDb.collection("products").doc("prod_rbac_1").update({ stock: 8, updatedAt: pastTime(100) }));
});

// 27. Negative Privilege-Escalation Suite (self-elevation, mustChangePassword, customer isolation)
test("27. Privilege escalation denied: employee cannot self-elevate, mustChangePassword blocked, customer isolated", async () => {
  const ownerDb = testEnv.authenticatedContext(ADMIN_UID, {
    email: ADMIN_EMAIL,
    email_verified: true,
    role: "OWNER",
    staffActive: true,
  }).firestore();
  const empDb = testEnv.authenticatedContext("emp_esc_1", {
    email: "esc@mbinfoware.in",
    email_verified: true,
    role: "EMPLOYEE",
    staffActive: true,
  }).firestore();
  const mustChangeDb = testEnv.authenticatedContext("emp_mcp_1", {
    email: "mcp@mbinfoware.in",
    email_verified: true,
    role: "EMPLOYEE",
    staffActive: true,
    mustChangePassword: true,
  }).firestore();
  const aliceDb = testEnv.authenticatedContext(ALICE_UID, {
    email: "alice@example.com",
    email_verified: true,
  }).firestore();
  const now = pastTime(3000);

  await assertSucceeds(
    ownerDb.collection("admins").doc("emp_esc_1").set({
      email: "esc@mbinfoware.in",
      displayName: "Esc Staff",
      role: "EMPLOYEE",
      active: true,
      mustChangePassword: false,
      permissions: { ORDERS_VIEW: true },
      createdAt: now,
      updatedAt: now,
    })
  );
  await assertSucceeds(ownerDb.collection("products").doc("prod_esc_1").set(makeProduct()));

  // Employee cannot modify own permissions or promote self to OWNER or create another admin
  await assertFails(
    empDb.collection("admins").doc("emp_esc_1").update({
      role: "OWNER",
      permissions: { PRICING_EDIT: true },
      updatedAt: pastTime(500),
    })
  );
  await assertFails(
    empDb.collection("admins").doc("fake_owner").set({
      email: "fake@mbinfoware.in",
      displayName: "Fake Owner",
      role: "OWNER",
      active: true,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Employee with mustChangePassword: true is blocked from mutating products
  await assertFails(mustChangeDb.collection("products").doc("prod_esc_1").update({ stock: 1, updatedAt: pastTime(200) }));

  // Customer cannot read internal admin/cost/shipping/tax collections
  await assertFails(aliceDb.collection("shipments").get());
  await assertFails(aliceDb.collection("inventory_movements").get());
  await assertFails(aliceDb.collection("store_settings").doc("tax_profile").get());
  await assertFails(aliceDb.collection("store_settings").doc("courier_providers").get());
  await assertFails(aliceDb.collection("product_financials").doc("prod_esc_1").get());
});

// 28. Phase 9 RBAC Isolation: Operational Purchasing vs Owner-Only Wholesale Financials
test("28. Phase 9 Purchasing RBAC: staff reads operational PO/GRN/suppliers only; Owner-only financials isolated; zero direct writes", async () => {
  const ownerDb = testEnv.authenticatedContext(ADMIN_UID, {
    email: ADMIN_EMAIL,
    email_verified: true,
    role: "OWNER",
    staffActive: true,
  }).firestore();
  const buyerDb = testEnv.authenticatedContext("emp_buyer_1", {
    email: "buyer@mbinfoware.in",
    email_verified: true,
    role: "EMPLOYEE",
    staffActive: true,
  }).firestore();
  const viewerDb = testEnv.authenticatedContext("emp_viewer_1", {
    email: "viewer@mbinfoware.in",
    email_verified: true,
    role: "EMPLOYEE",
    staffActive: true,
  }).firestore();
  const now = pastTime(3000);

  await assertSucceeds(
    ownerDb.collection("admins").doc("emp_buyer_1").set({
      email: "buyer@mbinfoware.in",
      displayName: "Buyer Staff",
      role: "EMPLOYEE",
      active: true,
      mustChangePassword: false,
      permissions: { SUPPLIERS_MANAGE: true, PURCHASES_MANAGE: true },
      createdAt: now,
      updatedAt: now,
    })
  );
  await assertSucceeds(
    ownerDb.collection("admins").doc("emp_viewer_1").set({
      email: "viewer@mbinfoware.in",
      displayName: "Order Viewer",
      role: "EMPLOYEE",
      active: true,
      mustChangePassword: false,
      permissions: { ORDERS_VIEW: true },
      createdAt: now,
      updatedAt: now,
    })
  );

  // Authorized buyer can read operational collections
  await assertSucceeds(buyerDb.collection("suppliers").get());
  await assertSucceeds(buyerDb.collection("purchase_orders").get());
  await assertSucceeds(buyerDb.collection("goods_received_notes").get());

  // Unrelated employee CANNOT read operational purchasing collections
  await assertFails(viewerDb.collection("suppliers").get());
  await assertFails(viewerDb.collection("purchase_orders").get());
  await assertFails(viewerDb.collection("goods_received_notes").get());

  // Buyer WITH SUPPLIERS_MANAGE + PURCHASES_MANAGE is 100% DENIED from Owner-only financials
  await assertFails(buyerDb.collection("supplier_financials").doc("sup_1").get());
  await assertFails(buyerDb.collection("supplier_ledger_entries").get());
  await assertFails(buyerDb.collection("purchase_order_financials").doc("po_1").get());
  await assertFails(buyerDb.collection("purchase_invoices").get());
  await assertFails(buyerDb.collection("supplier_payments").get());

  // Owner CAN read Owner-only financials
  await assertSucceeds(ownerDb.collection("supplier_financials").doc("sup_1").get());
  await assertSucceeds(ownerDb.collection("supplier_ledger_entries").get());
  await assertSucceeds(ownerDb.collection("purchase_order_financials").doc("po_1").get());
  await assertSucceeds(ownerDb.collection("purchase_invoices").get());
  await assertSucceeds(ownerDb.collection("supplier_payments").get());

  // Direct client writes denied even for OWNER (must use Cloud Functions)
  await assertFails(ownerDb.collection("suppliers").doc("sup_1").set({ name: "Test" }));
  await assertFails(ownerDb.collection("purchase_orders").doc("po_1").set({ status: "DRAFT" }));
  await assertFails(ownerDb.collection("goods_received_notes").doc("grn_1").set({ poId: "po_1" }));
  await assertFails(ownerDb.collection("purchase_invoices").doc("pinv_1").set({ grandTotalPaise: 100 }));
  await assertFails(ownerDb.collection("purchase_invoice_keys").doc("k1").get());
});

// 29. Phase 10 & 11 RBAC Isolation: Customers, Credit Ledgers, Quote Revisions & Contact History
test("29. Phase 10 & 11 RBAC: staff reads /customers & revisions/history only; Owner-only ledgers isolated; zero direct writes", async () => {
  const ownerDb = testEnv.authenticatedContext(ADMIN_UID, {
    email: ADMIN_EMAIL,
    email_verified: true,
    role: "OWNER",
    staffActive: true,
  }).firestore();
  const custViewDb = testEnv.authenticatedContext("emp_cust_1", {
    email: "cust@mbinfoware.in",
    email_verified: true,
    role: "EMPLOYEE",
    staffActive: true,
  }).firestore();
  const invOnlyDb = testEnv.authenticatedContext("emp_inv_only", {
    email: "inv@mbinfoware.in",
    email_verified: true,
    role: "EMPLOYEE",
    staffActive: true,
  }).firestore();
  const now = pastTime(3000);

  await assertSucceeds(
    ownerDb.collection("admins").doc("emp_cust_1").set({
      email: "cust@mbinfoware.in",
      displayName: "Customer Staff",
      role: "EMPLOYEE",
      active: true,
      mustChangePassword: false,
      permissions: { CUSTOMERS_VIEW: true },
      createdAt: now,
      updatedAt: now,
    })
  );
  await assertSucceeds(
    ownerDb.collection("admins").doc("emp_inv_only").set({
      email: "inv@mbinfoware.in",
      displayName: "Inventory Staff",
      role: "EMPLOYEE",
      active: true,
      mustChangePassword: false,
      permissions: { INVENTORY_VIEW: true },
      createdAt: now,
      updatedAt: now,
    })
  );

  // Authorized staff reads /customers; unrelated staff denied
  await assertSucceeds(custViewDb.collection("customers").get());
  await assertFails(invOnlyDb.collection("customers").get());
  await assertFails(custViewDb.collection("customers").doc("c1").set({ name: "Hack" }));

  // Employee DENIED from Owner-only customer credit ledger; Owner ALLOWED to read only
  await assertFails(custViewDb.collection("customer_financials").doc("c1").get());
  await assertFails(custViewDb.collection("customer_ledger_entries").get());
  await assertSucceeds(ownerDb.collection("customer_financials").doc("c1").get());
  await assertSucceeds(ownerDb.collection("customer_ledger_entries").get());
  await assertFails(ownerDb.collection("customer_ledger_entries").doc("e1").set({ amountPaise: 100 }));

  // Quote revisions & contact history readable by staff, immutable to direct client writes
  await assertSucceeds(custViewDb.collection("quotes").doc("q1").collection("revisions").get());
  await assertSucceeds(custViewDb.collection("contacts").doc("ct1").collection("history").get());
  await assertFails(ownerDb.collection("quotes").doc("q1").collection("revisions").doc("rev_1").set({ revision: 1 }));
  await assertFails(ownerDb.collection("contacts").doc("ct1").collection("history").doc("h1").set({ status: "Read" }));
});

// 30. Phase 13 Statutory GST Notes: Owner-Only Read, Zero Client Writes
test("30. Phase 13 GST Credit/Debit Notes: owner-only readable; denied to employees; immutable to clients", async () => {
  const ownerDb = testEnv.authenticatedContext(ADMIN_UID, {
    email: ADMIN_EMAIL,
    email_verified: true,
    role: "OWNER",
    staffActive: true,
  }).firestore();
  const empDb = testEnv.authenticatedContext("emp_fin_1", {
    email: "fin@mbinfoware.in",
    email_verified: true,
    role: "EMPLOYEE",
    staffActive: true,
  }).firestore();

  await assertSucceeds(ownerDb.collection("gst_notes").get());
  await assertFails(empDb.collection("gst_notes").get());
  await assertFails(ownerDb.collection("gst_notes").doc("cn_1").set({ noteType: "CREDIT_NOTE" }));
});

// 31. Phase 14 Analytics Rollups: Owner-Only Read, Internal Events Denied, Zero Client Writes
test("31. Phase 14 Analytics Rollups: owner-only readable; employees & /analytics_events denied; zero client writes", async () => {
  const ownerDb = testEnv.authenticatedContext(ADMIN_UID, {
    email: ADMIN_EMAIL,
    email_verified: true,
    role: "OWNER",
    staffActive: true,
  }).firestore();
  const empDb = testEnv.authenticatedContext("emp_an_1", {
    email: "an@mbinfoware.in",
    email_verified: true,
    role: "EMPLOYEE",
    staffActive: true,
  }).firestore();

  await assertSucceeds(ownerDb.collection("analytics_daily").get());
  await assertSucceeds(ownerDb.collection("analytics_monthly").get());
  await assertSucceeds(ownerDb.collection("analytics_reconciliation").get());

  await assertFails(empDb.collection("analytics_daily").get());
  await assertFails(empDb.collection("analytics_monthly").get());
  await assertFails(empDb.collection("analytics_reconciliation").get());
  await assertFails(ownerDb.collection("analytics_events").get());

  await assertFails(ownerDb.collection("analytics_daily").doc("2026-12-26").set({ grossSalesInr: 100 }));
  await assertFails(ownerDb.collection("analytics_monthly").doc("2026-12").set({ grossSalesInr: 100 }));
});

// 32. Phase 17/18 Operations Settings & Audit Logs: Server-Only Writes & Owner-Only Audit Read
test("32. Phase 17/18 /store_settings/operations & /admin_audit_logs: admin get, zero client writes on operations, owner-only audit list", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const aliceDb = testEnv.authenticatedContext(ALICE_UID, {
    email: "alice@example.com",
    email_verified: true,
  }).firestore();
  const ownerDb = testEnv.authenticatedContext(ADMIN_UID, {
    email: ADMIN_EMAIL,
    email_verified: true,
    role: "OWNER",
    staffActive: true,
  }).firestore();
  const empDb = testEnv.authenticatedContext("emp_ops_1", {
    email: "ops@mbinfoware.in",
    email_verified: true,
    role: "EMPLOYEE",
    staffActive: true,
  }).firestore();

  await assertSucceeds(ownerDb.collection("store_settings").doc("operations").get());
  await assertSucceeds(empDb.collection("store_settings").doc("operations").get());
  await assertFails(unauthDb.collection("store_settings").doc("operations").get());
  await assertFails(aliceDb.collection("store_settings").doc("operations").get());
  await assertFails(ownerDb.collection("store_settings").doc("operations").set({ pincode: "363002" }));
  await assertFails(empDb.collection("store_settings").doc("operations").set({ pincode: "363002" }));

  await assertSucceeds(ownerDb.collection("admin_audit_logs").get());
  await assertFails(empDb.collection("admin_audit_logs").get());
  await assertFails(aliceDb.collection("admin_audit_logs").get());
});







