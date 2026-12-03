import { FieldValue } from "firebase-admin/firestore";
import * as logger from "firebase-functions/logger";
import { defineSecret } from "firebase-functions/params";
import * as nodemailer from "nodemailer";
import { RenderedEmail, STORE_CONSTANTS } from "./emailTemplates";

export const SMTP_USER = defineSecret("SMTP_USER");
export const SMTP_PASS = defineSecret("SMTP_PASS");
export const EMAIL_SECRETS = [SMTP_USER, SMTP_PASS];

export const LOW_STOCK_THRESHOLD = 5;
export const DEFAULT_ADMIN_ALERT_EMAILS = [
  "mbinfoware@gmail.com",
  "patadiagovind07@gmail.com",
];

const SIMPLE_EMAIL_REGEX = /^[^\s@]+@[^\s@]+\.[^\s@]+$/;
const BLOCKED_PLACEHOLDER_EMAILS = new Set([
  "deleted@redacted.invalid",
  "customer@mbinfoware.in",
]);
const IN_PROGRESS_LOCK_TTL_MS = 2 * 60 * 1000;

export interface MailSendOptions {
  from: string;
  to: string;
  replyTo?: string;
  subject: string;
  text: string;
  html: string;
}

export interface MailTransportLike {
  sendMail(mailOptions: MailSendOptions): Promise<{ messageId?: string }>;
}

export interface EmailDispatchRequest {
  dispatchKey: string;
  category:
    | "WELCOME"
    | "ACCOUNT_DELETED"
    | "CUSTOMER_ORDER_PLACED"
    | "CUSTOMER_ORDER_CANCELLED"
    | "CUSTOMER_ORDER_STATUS"
    | "ADMIN_NEW_ORDER"
    | "ADMIN_ORDER_CANCELLED"
    | "ADMIN_QUOTE_REQUEST"
    | "ADMIN_LOW_STOCK";
  to: string | string[];
  email: RenderedEmail;
}

export interface EmailDispatchResult {
  sent: boolean;
  skippedReason?:
    | "NO_VALID_RECIPIENTS"
    | "SMTP_NOT_CONFIGURED"
    | "ALREADY_SENT"
    | "IN_PROGRESS"
    | "SEND_FAILED";
  messageId?: string;
}

export interface DispatchStoreLike {
  runTransaction<T>(updateFn: (tx: {
    get(ref: unknown): Promise<{ exists: boolean; data(): Record<string, unknown> | undefined }>;
    set(ref: unknown, data: Record<string, unknown>, options?: { merge?: boolean }): unknown;
  }) => Promise<T>): Promise<T>;
  collection(name: string): {
    doc(id: string): {
      set(data: Record<string, unknown>, options?: { merge?: boolean }): Promise<unknown>;
    };
  };
}

function readSecretSafe(secret: ReturnType<typeof defineSecret>, envKey: string): string {
  try {
    const val = secret.value();
    if (typeof val === "string" && val.trim().length > 0) {
      return val.trim();
    }
  } catch {
    // Secret not bound in local unit test / emulator context; fall back to process.env
  }
  return String(process.env[envKey] || "").trim();
}

export function isDeliverableRecipientEmail(rawEmail: unknown): boolean {
  const normalized = String(rawEmail || "").trim().toLowerCase();
  if (!normalized || normalized.length > 160) return false;
  if (BLOCKED_PLACEHOLDER_EMAILS.has(normalized)) return false;
  if (normalized.endsWith(".invalid")) return false;
  return SIMPLE_EMAIL_REGEX.test(normalized);
}

export function normalizeRecipientList(to: string | string[]): string[] {
  const rawList = Array.isArray(to) ? to : String(to || "").split(/[;,]/);
  const seen = new Set<string>();
  const result: string[] = [];
  for (const item of rawList) {
    const trimmed = String(item || "").trim();
    const lower = trimmed.toLowerCase();
    if (isDeliverableRecipientEmail(lower) && !seen.has(lower)) {
      seen.add(lower);
      result.push(trimmed);
    }
  }
  return result;
}

export function resolveAdminAlertRecipients(overrideEnv?: string): string[] {
  const configured =
    overrideEnv !== undefined ? overrideEnv : String(process.env.ADMIN_ALERT_EMAIL || "").trim();
  const parsed = normalizeRecipientList(configured);
  return parsed.length > 0 ? parsed : [...DEFAULT_ADMIN_ALERT_EMAILS];
}

export function sanitizeDispatchKey(raw: string): string {
  const cleaned = String(raw || "")
    .trim()
    .replace(/[^a-zA-Z0-9_-]/g, "_")
    .slice(0, 120);
  return cleaned || "dispatch_unknown";
}

/**
 * Determines whether a product stock write should trigger a low-inventory (< 5) or out-of-stock (0) alert.
 * - Ignores inactive products, initial catalog seeding (`beforeStock === undefined`), non-stock edits, and restocks.
 * - Fires `"LOW_STOCK"` once when stock crosses from `>= 5` into `1..4` (preventing spam on `4 -> 3 -> 2`).
 * - Fires `"OUT_OF_STOCK"` once when stock hits `0` from `> 0`.
 * - Automatically re-arms once restocked back to `>= 5`.
 */
export function shouldTriggerLowStockAlert(
  beforeStock: number | undefined,
  afterStock: number,
  active: boolean
): "LOW_STOCK" | "OUT_OF_STOCK" | null {
  if (!active || beforeStock === undefined) return null;
  if (!Number.isFinite(beforeStock) || !Number.isFinite(afterStock)) return null;
  const prev = Math.floor(beforeStock);
  const curr = Math.floor(afterStock);
  if (curr >= prev) return null;

  if (prev > 0 && curr <= 0) {
    return "OUT_OF_STOCK";
  }
  if (prev >= LOW_STOCK_THRESHOLD && curr >= 1 && curr < LOW_STOCK_THRESHOLD) {
    return "LOW_STOCK";
  }
  return null;
}

let cachedTransporterKey = "";
let cachedTransporter: MailTransportLike | null = null;

function resolveTransporter(): { transporter: MailTransportLike; fromUser: string } | null {
  const user = readSecretSafe(SMTP_USER, "SMTP_USER");
  const pass = readSecretSafe(SMTP_PASS, "SMTP_PASS");
  if (!user || !pass) {
    return null;
  }

  const host = String(process.env.SMTP_HOST || "smtp.gmail.com").trim();
  const port = Number(process.env.SMTP_PORT || 465) || 465;
  const secure = port === 465;
  const cacheKey = `${host}:${port}:${user}:${pass.slice(0, 3)}_${pass.length}`;

  if (!cachedTransporter || cachedTransporterKey !== cacheKey) {
    cachedTransporter = nodemailer.createTransport({
      pool: true,
      maxConnections: 3,
      maxMessages: 50,
      host,
      port,
      secure,
      auth: { user, pass },
    });
    cachedTransporterKey = cacheKey;
  }

  return { transporter: cachedTransporter, fromUser: user };
}

/**
 * Sends a transactional or admin alert email with Firestore-backed idempotency (`/email_dispatches/{key}`).
 * Never throws: logs structured diagnostics so SMTP errors cannot break order placement or FCM push delivery.
 */
export async function sendIdempotentEmail(
  store: DispatchStoreLike,
  request: EmailDispatchRequest,
  transportOverride?: { transporter: MailTransportLike; fromUser: string }
): Promise<EmailDispatchResult> {
  const recipients = normalizeRecipientList(request.to);
  if (recipients.length === 0) {
    return { sent: false, skippedReason: "NO_VALID_RECIPIENTS" };
  }

  const resolved = transportOverride ?? resolveTransporter();
  if (!resolved) {
    logger.warn("Skipping email dispatch because SMTP_USER / SMTP_PASS secrets are not configured.", {
      category: request.category,
      dispatchKey: request.dispatchKey,
    });
    return { sent: false, skippedReason: "SMTP_NOT_CONFIGURED" };
  }

  const cleanKey = sanitizeDispatchKey(request.dispatchKey);
  const dispatchRef = store.collection("email_dispatches").doc(cleanKey);

  try {
    const claimOutcome = await store.runTransaction(async (tx) => {
      const snap = await tx.get(dispatchRef);
      if (snap.exists) {
        const existing = snap.data() || {};
        if (existing.status === "SENT") {
          return "ALREADY_SENT" as const;
        }
        const claimedAtMs = Number(existing.claimedAtMs || 0);
        if (existing.status === "IN_PROGRESS" && Date.now() - claimedAtMs < IN_PROGRESS_LOCK_TTL_MS) {
          return "IN_PROGRESS" as const;
        }
      }

      tx.set(
        dispatchRef,
        {
          status: "IN_PROGRESS",
          category: request.category,
          recipientCount: recipients.length,
          subject: request.email.subject.slice(0, 180),
          claimedAtMs: Date.now(),
          updatedAt: FieldValue.serverTimestamp(),
        },
        { merge: true }
      );
      return "CLAIMED" as const;
    });

    if (claimOutcome !== "CLAIMED") {
      return { sent: false, skippedReason: claimOutcome };
    }
  } catch (txErr) {
    logger.error("Failed to acquire email idempotency lock", {
      dispatchKey: cleanKey,
      category: request.category,
      error: txErr instanceof Error ? txErr.message : String(txErr),
    });
    return { sent: false, skippedReason: "SEND_FAILED" };
  }

  const fromName = String(process.env.MAIL_FROM_NAME || STORE_CONSTANTS.name).replace(/"/g, "");
  try {
    const info = await resolved.transporter.sendMail({
      from: `"${fromName}" <${resolved.fromUser}>`,
      to: recipients.join(", "),
      replyTo: STORE_CONSTANTS.email,
      subject: request.email.subject,
      text: request.email.text,
      html: request.email.html,
    });

    await dispatchRef
      .set(
        {
          status: "SENT",
          messageId: String(info?.messageId || "").slice(0, 180),
          sentAt: FieldValue.serverTimestamp(),
          updatedAt: FieldValue.serverTimestamp(),
        },
        { merge: true }
      )
      .catch(() => undefined);

    logger.info("Dispatched transactional email", {
      dispatchKey: cleanKey,
      category: request.category,
      recipientCount: recipients.length,
    });

    return { sent: true, messageId: info?.messageId };
  } catch (sendErr) {
    const errMsg = sendErr instanceof Error ? sendErr.message.slice(0, 240) : String(sendErr).slice(0, 240);
    await dispatchRef
      .set(
        {
          status: "FAILED",
          lastError: errMsg,
          updatedAt: FieldValue.serverTimestamp(),
        },
        { merge: true }
      )
      .catch(() => undefined);

    logger.error("Nodemailer sendMail failed", {
      dispatchKey: cleanKey,
      category: request.category,
      error: errMsg,
    });
    return { sent: false, skippedReason: "SEND_FAILED" };
  }
}
