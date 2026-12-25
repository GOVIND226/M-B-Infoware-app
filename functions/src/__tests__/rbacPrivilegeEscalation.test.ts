import * as assert from "node:assert/strict";
import { describe, it } from "node:test";
import type { Firestore } from "firebase-admin/firestore";
import type { CallableRequest } from "firebase-functions/v2/https";
import { sanitizePermissionsMap, verifyLiveStaffAccess } from "../adminAuthAndAudit";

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

describe("RBAC privilege-escalation defenses", () => {
  it("blocks unauthenticated callers", async () => {
    const store = createFakeStore({});
    const req = { auth: undefined } as unknown as CallableRequest<unknown>;
    await assert.rejects(() => verifyLiveStaffAccess(store, req), /Authentication required/i);
  });

  it("blocks signed-in customer account absent from /admins", async () => {
    const store = createFakeStore({
      "users/cust_1": { email: "cust@example.com", name: "Customer" },
    });
    const req = {
      auth: {
        uid: "cust_1",
        token: { email: "cust@example.com", email_verified: true },
      },
    } as unknown as CallableRequest<unknown>;
    await assert.rejects(
      () => verifyLiveStaffAccess(store, req),
      /Authorized M B Infoware staff/i
    );
  });

  it("blocks EMPLOYEE with all 9 operational flags from owner-only actions", async () => {
    const store = createFakeStore({
      "admins/emp_all": {
        email: "emp@mbinfoware.in",
        displayName: "Senior Staff",
        role: "EMPLOYEE",
        active: true,
        mustChangePassword: false,
        permissions: {
          ORDERS_VIEW: true,
          ORDERS_MANAGE: true,
          SHIPPING_MANAGE: true,
          INVENTORY_VIEW: true,
          INVENTORY_MANAGE: true,
          PRICING_EDIT: true,
          QUOTES_MANAGE: true,
          ENQUIRIES_MANAGE: true,
          FINANCE_VIEW: true,
        },
      },
    });
    const req = {
      auth: {
        uid: "emp_all",
        token: { email: "emp@mbinfoware.in", role: "EMPLOYEE", staffActive: true },
      },
    } as unknown as CallableRequest<unknown>;

    await assert.rejects(
      () => verifyLiveStaffAccess(store, req, { ownerOnly: true }),
      /Only the M B Infoware Owner/i
    );
  });

  it("strips unknown/injected keys in sanitizePermissionsMap", () => {
    const cleaned = sanitizePermissionsMap({
      ORDERS_MANAGE: true,
      role: "OWNER",
      admin: true,
      isOwner: true,
    });
    assert.equal(cleaned.ORDERS_MANAGE, true);
    assert.equal("role" in cleaned, false);
    assert.equal("admin" in cleaned, false);
    assert.equal("isOwner" in cleaned, false);
  });
});
