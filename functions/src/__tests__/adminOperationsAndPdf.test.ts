import * as assert from "node:assert/strict";
import { describe, it } from "node:test";
import type { Firestore } from "firebase-admin/firestore";
import type { CallableRequest } from "firebase-functions/v2/https";
import { verifyLiveStaffAccess } from "../adminAuthAndAudit";
import {
  computeGstLinePaise,
  computeStockReservationTransition,
  getIndianFinancialYearCode,
  sanitizeIdempotencyDocId,
} from "../adminOperations";
import { build4x6ShippingLabelPdfBuffer, encodeCode128B } from "../pdfLabelGenerator";

function createFakeStore(docs: Record<string, Record<string, unknown> | undefined>): Firestore {
  return {
    collection: (colName: string) => ({
      doc: (docId: string) => ({
        get: async () => {
          const data = docs[`${colName}/${docId}`];
          return {
            exists: Boolean(data),
            data: () => data,
          };
        },
      }),
    }),
  } as unknown as Firestore;
}

describe("Live RBAC Guard (verifyLiveStaffAccess)", () => {
  it("rejects deactivated employee even when JWT claims claim staffActive=true", async () => {
    const store = createFakeStore({
      "admins/emp_1": {
        email: "emp1@mbinfoware.in",
        displayName: "Emp 1",
        role: "EMPLOYEE",
        active: false,
        mustChangePassword: false,
        permissions: { ORDERS_MANAGE: true },
      },
    });
    const req = {
      auth: {
        uid: "emp_1",
        token: { role: "EMPLOYEE", staffActive: true, email: "emp1@mbinfoware.in" },
      },
    } as unknown as CallableRequest<unknown>;

    await assert.rejects(
      () => verifyLiveStaffAccess(store, req, { anyOfPermissions: ["ORDERS_MANAGE"] }),
      /deactivated/i
    );
  });

  it("rejects employee with mustChangePassword=true unless explicitly allowed", async () => {
    const store = createFakeStore({
      "admins/emp_2": {
        email: "emp2@mbinfoware.in",
        displayName: "Emp 2",
        role: "EMPLOYEE",
        active: true,
        mustChangePassword: true,
        permissions: { ORDERS_MANAGE: true },
      },
    });
    const req = {
      auth: {
        uid: "emp_2",
        token: { role: "EMPLOYEE", staffActive: true, email: "emp2@mbinfoware.in" },
      },
    } as unknown as CallableRequest<unknown>;

    await assert.rejects(
      () => verifyLiveStaffAccess(store, req, { anyOfPermissions: ["ORDERS_MANAGE"] }),
      /password change/i
    );

    const allowed = await verifyLiveStaffAccess(store, req, { allowMustChangePassword: true });
    assert.equal(allowed.uid, "emp_2");
  });

  it("rejects employee missing required permission and allows authorized employee", async () => {
    const store = createFakeStore({
      "admins/emp_3": {
        email: "emp3@mbinfoware.in",
        displayName: "Emp 3",
        role: "EMPLOYEE",
        active: true,
        mustChangePassword: false,
        permissions: { ORDERS_MANAGE: true },
      },
    });
    const req = {
      auth: {
        uid: "emp_3",
        token: { role: "EMPLOYEE", staffActive: true, email: "emp3@mbinfoware.in" },
      },
    } as unknown as CallableRequest<unknown>;

    await assert.rejects(
      () => verifyLiveStaffAccess(store, req, { anyOfPermissions: ["PRICING_EDIT"] }),
      /Missing required permission/i
    );

    const ok = await verifyLiveStaffAccess(store, req, { anyOfPermissions: ["ORDERS_MANAGE"] });
    assert.equal(ok.role, "EMPLOYEE");
  });
});

describe("Code-128B & 4x6 PDF Label Generator", () => {
  it("encodes Code-128B with valid bar/space widths", () => {
    const widths = encodeCode128B("MB-ORD-1001");
    assert.ok(widths.length > 50);
    assert.ok(widths.every((w) => w >= 1 && w <= 4));
  });

  it("generates a valid multi-box 4x6 (288x432 pt) PDF 1.4 buffer", () => {
    const buf = build4x6ShippingLabelPdfBuffer(
      {
        orderNumber: "ORD-2026-01001",
        orderDateIso: "2026-12-25",
        courierName: "Delhivery",
        awbNumber: "AWB123456789",
        paymentBannerMode: "COD",
        orderTotalInr: 13499,
        customerName: "Rajesh Patel",
        customerPhone: "9876543210",
        customerAddress: "Shop 12, Mega Mall, Milan Cinema Road",
        customerCityState: "Surendranagar, Gujarat",
        destinationPincode: "363002",
        weightText: "4.5kg",
        boxCount: 2,
        senderName: "M B Infoware",
        senderAddressLine: "Mega Mall, Milan Cinema Road, Surendranagar",
        senderPhone: "+91 9426218263",
      },
      [{ productName: "Canon PIXMA G3000", quantity: 1 }]
    );

    const text = buf.toString("ascii");
    assert.ok(text.startsWith("%PDF-1.4"));
    assert.ok(text.includes("/MediaBox [0 0 288 432]"));
    assert.ok(text.includes("/Count 2"));
    assert.ok(text.includes("%%EOF"));
  });
});

describe("Indian Financial Year & GST Paise Calculations", () => {
  it("switches Financial Year on April 1 (IST)", () => {
    const march31 = Date.UTC(2026, 2, 31, 12, 0, 0);
    const april1 = Date.UTC(2026, 3, 1, 12, 0, 0);
    assert.equal(getIndianFinancialYearCode(march31).fyLabel, "25-26");
    assert.equal(getIndianFinancialYearCode(april1).fyLabel, "26-27");
  });

  it("splits intra-state GST into CGST/SGST and inter-state into IGST", () => {
    const intra = computeGstLinePaise(11800, 1, 1800, true);
    assert.equal(intra.grossPaise, 1180000);
    assert.equal(intra.taxablePaise, 1000000);
    assert.equal(intra.cgstPaise, 90000);
    assert.equal(intra.sgstPaise, 90000);
    assert.equal(intra.igstPaise, 0);

    const inter = computeGstLinePaise(11800, 1, 1800, false);
    assert.equal(inter.igstPaise, 180000);
    assert.equal(inter.cgstPaise, 0);
    assert.equal(inter.sgstPaise, 0);
  });
});

describe("Stock Reservation & Idempotency Helpers (Phase 8)", () => {
  it("computes valid reserve and release transitions", () => {
    const reserve = computeStockReservationTransition({
      stock: 10,
      reservedBefore: 2,
      operation: "RESERVE",
      quantity: 3,
    });
    assert.equal(reserve.reservationDelta, 3);
    assert.equal(reserve.reservedAfter, 5);
    assert.equal(reserve.availableBefore, 8);
    assert.equal(reserve.availableAfter, 5);

    const release = computeStockReservationTransition({
      stock: 10,
      reservedBefore: 5,
      operation: "RELEASE",
      quantity: 4,
    });
    assert.equal(release.reservationDelta, -4);
    assert.equal(release.reservedAfter, 1);
    assert.equal(release.availableAfter, 9);
  });

  it("rejects over-reservation and over-release", () => {
    assert.throws(
      () =>
        computeStockReservationTransition({
          stock: 5,
          reservedBefore: 4,
          operation: "RESERVE",
          quantity: 2,
        }),
      /available on-hand/i
    );
    assert.throws(
      () =>
        computeStockReservationTransition({
          stock: 5,
          reservedBefore: 1,
          operation: "RELEASE",
          quantity: 2,
        }),
      /currently reserved/i
    );
  });

  it("sanitizes idempotency document IDs safely", () => {
    assert.equal(sanitizeIdempotencyDocId("resv", "prod_1", "ab"), null);
    assert.equal(
      sanitizeIdempotencyDocId("resv", "prod/1", "idem_key$1234"),
      "resv_prod1_idem_key1234"
    );
  });
});
