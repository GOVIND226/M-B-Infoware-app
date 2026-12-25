import { randomUUID } from "node:crypto";
import { FieldValue, Firestore, Transaction } from "firebase-admin/firestore";
import { CallableRequest, HttpsError } from "firebase-functions/v2/https";

export const BOOTSTRAP_OWNER_EMAIL = "patadiagovind07@gmail.com";

export const CANONICAL_ADMIN_PERMISSIONS = [
  "ORDERS_VIEW",
  "ORDERS_MANAGE",
  "SHIPPING_MANAGE",
  "INVENTORY_VIEW",
  "INVENTORY_MANAGE",
  "PRICING_EDIT",
  "QUOTES_MANAGE",
  "ENQUIRIES_MANAGE",
  "FINANCE_VIEW",
] as const;

export const ADDITIVE_WEB_PERMISSIONS = [
  "PRODUCTS_MANAGE",
  "CUSTOMERS_VIEW",
  "CUSTOMERS_MANAGE",
  "PURCHASES_MANAGE",
  "SUPPLIERS_MANAGE",
  "REPORTS_VIEW",
  "GST_VIEW",
  "STAFF_MANAGE",
  "STORE_SETTINGS_MANAGE",
] as const;

export const ALL_ADMIN_PERMISSIONS = [
  ...CANONICAL_ADMIN_PERMISSIONS,
  ...ADDITIVE_WEB_PERMISSIONS,
] as const;

export type AdminPermissionKey = (typeof ALL_ADMIN_PERMISSIONS)[number];
export type StaffRole = "OWNER" | "EMPLOYEE";

export interface VerifiedStaffContext {
  uid: string;
  role: StaffRole;
  email: string;
  displayName: string;
  permissions: Record<string, boolean>;
}

export interface VerifyStaffOptions {
  ownerOnly?: boolean;
  anyOfPermissions?: AdminPermissionKey[];
  allowMustChangePassword?: boolean;
}

export function sanitizePermissionsMap(raw: unknown): Record<string, boolean> {
  const src = (raw && typeof raw === "object" ? raw : {}) as Record<string, unknown>;
  const clean: Record<string, boolean> = {};
  for (const key of ALL_ADMIN_PERMISSIONS) {
    if (key in src || (CANONICAL_ADMIN_PERMISSIONS as readonly string[]).includes(key)) {
      clean[key] = src[key] === true;
    }
  }
  return clean;
}

export function hasStaffPermission(
  staff: Pick<VerifiedStaffContext, "role" | "permissions">,
  key: AdminPermissionKey
): boolean {
  if (staff.role === "OWNER") return true;
  return staff.permissions[key] === true;
}

/**
 * Authoritative live-database RBAC guard.
 * Reads `/admins/{uid}` directly from Firestore (never trusts stale JWT claims alone),
 * enforces `active !== false`, blocks `mustChangePassword === true` unless explicitly allowed,
 * and validates granular permissions.
 */
export async function verifyLiveStaffAccess(
  store: Firestore,
  request: CallableRequest<unknown>,
  options: VerifyStaffOptions = {}
): Promise<VerifiedStaffContext> {
  const auth = request.auth;
  if (!auth?.uid) {
    throw new HttpsError("unauthenticated", "Authentication required.");
  }

  const token = auth.token;
  const email = typeof token.email === "string" ? token.email.toLowerCase() : "";
  const isBootstrapOwner =
    token.email_verified === true &&
    (token.admin === true || email === BOOTSTRAP_OWNER_EMAIL);

  const adminSnap = await store.collection("admins").doc(auth.uid).get();
  if (!adminSnap.exists) {
    if (isBootstrapOwner) {
      return {
        uid: auth.uid,
        role: "OWNER",
        email,
        displayName: String(token.name || "M B Infoware Owner").slice(0, 80),
        permissions: {},
      };
    }
    throw new HttpsError(
      "permission-denied",
      "Authorized M B Infoware staff account is required."
    );
  }

  const data = adminSnap.data() || {};
  if (data.active === false) {
    throw new HttpsError(
      "permission-denied",
      "This staff account is deactivated. Contact the M B Infoware Owner."
    );
  }

  const role: StaffRole = isBootstrapOwner || data.role === "OWNER" ? "OWNER" : "EMPLOYEE";
  const mustChangePassword = data.mustChangePassword === true;

  if (mustChangePassword && !options.allowMustChangePassword) {
    throw new HttpsError(
      "failed-precondition",
      "Mandatory password change required before accessing store operations."
    );
  }

  const permissions =
    data.permissions && typeof data.permissions === "object"
      ? (data.permissions as Record<string, boolean>)
      : {};

  if (options.ownerOnly && role !== "OWNER") {
    throw new HttpsError(
      "permission-denied",
      "Only the M B Infoware Owner can perform this operation."
    );
  }

  if (
    role !== "OWNER" &&
    options.anyOfPermissions &&
    options.anyOfPermissions.length > 0 &&
    !options.anyOfPermissions.some((perm) => permissions[perm] === true)
  ) {
    throw new HttpsError(
      "permission-denied",
      `Missing required permission (${options.anyOfPermissions.join(" or ")}).`
    );
  }

  return {
    uid: auth.uid,
    role,
    email: String(data.email || email).trim().toLowerCase(),
    displayName: String(data.displayName || token.name || "Staff").slice(0, 80),
    permissions,
  };
}

export interface AuditLogInput {
  actorId: string;
  actorRole: StaffRole;
  action: string;
  resourceType: string;
  resourceId: string;
  metadata?: string;
  previousState?: Record<string, unknown>;
  newState?: Record<string, unknown>;
  correlationId?: string;
}

export function buildAuditPayload(params: AuditLogInput): Record<string, unknown> {
  const payload: Record<string, unknown> = {
    actorId: params.actorId.slice(0, 128),
    actorRole: params.actorRole,
    action: params.action.slice(0, 80),
    resourceType: params.resourceType.slice(0, 60),
    resourceId: params.resourceId.slice(0, 128),
    correlationId: (params.correlationId || randomUUID()).slice(0, 64),
    createdAt: FieldValue.serverTimestamp(),
  };
  if (params.metadata) {
    payload.metadata = params.metadata.slice(0, 1000);
  }
  if (params.previousState) {
    payload.previousState = params.previousState;
  }
  if (params.newState) {
    payload.newState = params.newState;
  }
  return payload;
}

export async function writeAuditLog(store: Firestore, params: AuditLogInput): Promise<void> {
  await store.collection("admin_audit_logs").add(buildAuditPayload(params));
}

export function writeAuditLogInTx(
  tx: Transaction,
  store: Firestore,
  params: AuditLogInput
): void {
  const ref = store.collection("admin_audit_logs").doc();
  tx.set(ref, buildAuditPayload(params));
}
