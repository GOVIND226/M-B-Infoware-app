import * as assert from "node:assert/strict";
import { describe, it } from "node:test";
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
  buildWhatsAppHref,
  escapeHtml,
  OrderEmailData,
} from "../emailTemplates";
import {
  DispatchStoreLike,
  isDeliverableRecipientEmail,
  MailSendOptions,
  normalizeRecipientList,
  resolveAdminAlertRecipients,
  sendIdempotentEmail,
  shouldTriggerLowStockAlert,
} from "../mailer";

function createInMemoryDispatchStore(): {
  store: DispatchStoreLike;
  docs: Map<string, Record<string, unknown>>;
} {
  const docs = new Map<string, Record<string, unknown>>();
  const store: DispatchStoreLike = {
    collection(_name: string) {
      return {
        doc(id: string) {
          return {
            id,
            async set(data: Record<string, unknown>, options?: { merge?: boolean }) {
              const prev = docs.get(id) || {};
              docs.set(id, options?.merge ? { ...prev, ...data } : { ...data });
            },
          } as unknown as ReturnType<ReturnType<DispatchStoreLike["collection"]>["doc"]>;
        },
      };
    },
    async runTransaction<T>(
      updateFn: (tx: {
        get(ref: unknown): Promise<{ exists: boolean; data(): Record<string, unknown> | undefined }>;
        set(ref: unknown, data: Record<string, unknown>, options?: { merge?: boolean }): unknown;
      }) => Promise<T>
    ): Promise<T> {
      return updateFn({
        async get(ref: unknown) {
          const id = (ref as { id: string }).id;
          const existing = docs.get(id);
          return {
            exists: existing !== undefined,
            data: () => (existing ? { ...existing } : undefined),
          };
        },
        set(ref: unknown, data: Record<string, unknown>, options?: { merge?: boolean }) {
          const id = (ref as { id: string }).id;
          const prev = docs.get(id) || {};
          docs.set(id, options?.merge ? { ...prev, ...data } : { ...data });
        },
      });
    },
  };
  return { store, docs };
}

const sampleOrder: OrderEmailData = {
  orderId: "ord_2026_1001",
  orderNumber: "ORD-2026-01001",
  status: "Placed",
  paymentMethod: "Cash on Delivery",
  subtotal: 11440,
  gst: 2059,
  shipping: 0,
  total: 13499,
  itemsCount: 1,
  itemsSummary: "HP LaserJet Pro MFP x1",
  customerName: "Rajesh Patel <script>alert(1)</script>",
  customerEmail: "rajesh@example.com",
  customerPhone: "9876543210",
  customerAddress: "12 Station Road & Co.",
  customerCity: "Surendranagar",
  customerPincode: "363001",
  deliveryNote: "Call before arrival <b>urgent</b>",
  customerGstin: "24ABCDE1234F1Z5",
};

describe("Low-Inventory (< 5) & Out-of-Stock Threshold Logic", () => {
  it("triggers LOW_STOCK when active product crosses from >= 5 into 1..4", () => {
    assert.equal(shouldTriggerLowStockAlert(6, 4, true), "LOW_STOCK");
    assert.equal(shouldTriggerLowStockAlert(5, 1, true), "LOW_STOCK");
  });

  it("does NOT spam duplicate LOW_STOCK alerts on subsequent sub-5 sales or non-stock edits", () => {
    assert.equal(shouldTriggerLowStockAlert(4, 3, true), null);
    assert.equal(shouldTriggerLowStockAlert(3, 1, true), null);
    assert.equal(shouldTriggerLowStockAlert(4, 4, true), null);
  });

  it("triggers OUT_OF_STOCK when stock hits 0 from > 0", () => {
    assert.equal(shouldTriggerLowStockAlert(2, 0, true), "OUT_OF_STOCK");
    assert.equal(shouldTriggerLowStockAlert(8, 0, true), "OUT_OF_STOCK");
  });

  it("does NOT alert on restocks, initial seed creation, or inactive products, and re-arms after restocking >= 5", () => {
    assert.equal(shouldTriggerLowStockAlert(undefined, 3, true), null);
    assert.equal(shouldTriggerLowStockAlert(6, 3, false), null);
    assert.equal(shouldTriggerLowStockAlert(0, 15, true), null);
    assert.equal(shouldTriggerLowStockAlert(15, 4, true), "LOW_STOCK");
  });
});

describe("Idempotent Nodemailer Dispatch & Recipient Safeguards", () => {
  it("filters out redacted/placeholder emails and deduplicates recipients", () => {
    assert.equal(isDeliverableRecipientEmail("deleted@redacted.invalid"), false);
    assert.equal(isDeliverableRecipientEmail("customer@mbinfoware.in"), false);
    assert.equal(isDeliverableRecipientEmail("patadiagovind07@gmail.com"), true);

    const list = normalizeRecipientList("Admin@Example.com, admin@example.com; deleted@redacted.invalid");
    assert.deepEqual(list, ["Admin@Example.com"]);
    assert.deepEqual(resolveAdminAlertRecipients(""), [
      "mbinfoware@gmail.com",
      "patadiagovind07@gmail.com",
    ]);
  });

  it("sends exactly once per dispatchKey and prevents duplicate emails on retries", async () => {
    const { store, docs } = createInMemoryDispatchStore();
    const sentMessages: MailSendOptions[] = [];
    const fakeTransport = {
      fromUser: "mbinfoware@gmail.com",
      transporter: {
        async sendMail(opts: MailSendOptions) {
          sentMessages.push(opts);
          return { messageId: "<msg-1@mbinfoware>" };
        },
      },
    };

    const welcomeEmail = buildCustomerWelcomeEmail({
      name: "Govind",
      email: "patadiagovind07@gmail.com",
    });

    const first = await sendIdempotentEmail(
      store,
      {
        dispatchKey: "acct_welcome_uid123",
        category: "WELCOME",
        to: "patadiagovind07@gmail.com",
        email: welcomeEmail,
      },
      fakeTransport
    );
    assert.equal(first.sent, true);
    assert.equal(sentMessages.length, 1);
    assert.equal(docs.get("acct_welcome_uid123")?.status, "SENT");

    const retry = await sendIdempotentEmail(
      store,
      {
        dispatchKey: "acct_welcome_uid123",
        category: "WELCOME",
        to: "patadiagovind07@gmail.com",
        email: welcomeEmail,
      },
      fakeTransport
    );
    assert.equal(retry.sent, false);
    assert.equal(retry.skippedReason, "ALREADY_SENT");
    assert.equal(sentMessages.length, 1);
  });

  it("allows retry if a previous SMTP attempt failed", async () => {
    const { store } = createInMemoryDispatchStore();
    let attempts = 0;
    const flakyTransport = {
      fromUser: "mbinfoware@gmail.com",
      transporter: {
        async sendMail() {
          attempts += 1;
          if (attempts === 1) {
            throw new Error("Temporary SMTP timeout");
          }
          return { messageId: "<msg-recovered@mbinfoware>" };
        },
      },
    };

    const email = buildCustomerAccountDeletedEmail({
      name: "Govind",
      email: "patadiagovind07@gmail.com",
    });

    const failedAttempt = await sendIdempotentEmail(
      store,
      {
        dispatchKey: "acct_deleted_uid999",
        category: "ACCOUNT_DELETED",
        to: "patadiagovind07@gmail.com",
        email,
      },
      flakyTransport
    );
    assert.equal(failedAttempt.sent, false);
    assert.equal(failedAttempt.skippedReason, "SEND_FAILED");

    const recoveredAttempt = await sendIdempotentEmail(
      store,
      {
        dispatchKey: "acct_deleted_uid999",
        category: "ACCOUNT_DELETED",
        to: "patadiagovind07@gmail.com",
        email,
      },
      flakyTransport
    );
    assert.equal(recoveredAttempt.sent, true);
    assert.equal(attempts, 2);
  });
});

describe("Branded HTML & Plain-Text Email Templates", () => {
  it("escapes user-supplied HTML across order, quote, and inventory templates", () => {
    assert.equal(escapeHtml("<img src=x onerror=alert(1)>"), "&lt;img src=x onerror=alert(1)&gt;");

    const custPlaced = buildCustomerOrderPlacedEmail(sampleOrder, [
      { productName: "HP LaserJet <Pro>", price: 13499, quantity: 1 },
    ]);
    assert.ok(!custPlaced.html.includes("<script>"));
    assert.ok(!custPlaced.html.includes("<b>urgent</b>"));
    assert.ok(custPlaced.html.includes("&lt;script&gt;alert(1)&lt;/script&gt;"));
    assert.ok(custPlaced.html.includes("₹13,499"));
    assert.ok(custPlaced.html.includes("24ABCDE1234F1Z5"));

    const adminPlaced = buildAdminNewOrderEmail(sampleOrder, []);
    assert.ok(adminPlaced.subject.includes("ORD-2026-01001"));
    assert.ok(adminPlaced.html.includes("https://wa.me/919876543210"));

    const custCancelled = buildCustomerOrderCancelledEmail(sampleOrder);
    const adminCancelled = buildAdminOrderCancelledEmail(sampleOrder);
    assert.ok(custCancelled.subject.includes("Order Cancelled"));
    assert.ok(adminCancelled.subject.includes("[Order Cancelled]"));

    const shippedStatus = buildCustomerOrderStatusEmail({ ...sampleOrder, status: "Shipped" });
    assert.ok(shippedStatus !== null);
    assert.ok(shippedStatus!.subject.includes("Order Shipped"));

    const adminQuote = buildAdminQuoteRequestEmail({
      quoteId: "qt_123",
      productId: "prod_hp_1020",
      productName: "HP 12A Toner",
      customerName: "Mehta Traders",
      email: "mehta@example.com",
      phone: "09876543210",
      quantity: 25,
      notes: "Need GST invoice <urgent>",
    });
    assert.ok(adminQuote.subject.includes("25× HP 12A Toner"));
    assert.ok(adminQuote.html.includes("&lt;urgent&gt;"));
    assert.equal(buildWhatsAppHref("09876543210", "Hello"), "https://wa.me/919876543210?text=Hello");

    const lowStock = buildAdminLowStockEmail(
      {
        productId: "prod_1",
        name: "Canon 337 Toner",
        sku: "CN-337",
        brand: "Canon",
        category: "Toner & Ink",
        price: 2899,
        previousStock: 6,
        currentStock: 4,
      },
      "LOW_STOCK"
    );
    assert.ok(lowStock.subject.includes("(4 left)"));
    assert.ok(lowStock.html.includes("CN-337"));

    const outStock = buildAdminLowStockEmail(
      {
        productId: "prod_1",
        name: "Canon 337 Toner",
        previousStock: 1,
        currentStock: 0,
      },
      "OUT_OF_STOCK"
    );
    assert.ok(outStock.subject.includes("URGENT: Out of Stock"));
  });
});
