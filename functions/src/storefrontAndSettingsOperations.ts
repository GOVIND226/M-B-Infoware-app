import { randomUUID } from "node:crypto";
import { FieldValue, getFirestore, Timestamp } from "firebase-admin/firestore";
import { HttpsError, onCall } from "firebase-functions/v2/https";
import { verifyLiveStaffAccess, writeAuditLog, writeAuditLogInTx } from "./adminAuthAndAudit";

const REGION = "asia-south1";
const ENFORCE_APP_CHECK = process.env.ENFORCE_APP_CHECK === "true";

const HEX_COLOR_REGEX = /^#[0-9A-Fa-f]{6}$/;
const GSTIN_REGEX = /^[0-9]{2}[A-Z]{5}[0-9]{4}[A-Z][1-9A-Z]Z[0-9A-Z]$/;
const PINCODE_REGEX = /^[1-9][0-9]{5}$/;
const DOC_ID_REGEX = /^[a-zA-Z0-9_-]{1,128}$/;
const HTTPS_URL_REGEX = /^https:\/\/[A-Za-z0-9\-._~:/?#[\]@!$&()*+,;=%]+$/;
const DNS_LABEL_REGEX = /^[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?$/;
const TLD_LABEL_REGEX = /^(?:[a-z]{2,63}|xn--[a-z0-9-]{1,59})$/;
const SECRET_KEY_REGEX = /password|secret|token|facesignature|credential/i;

export const MIN_CAMPAIGN_EPOCH_MS = 1704067200000; // 2024-01-01T00:00:00Z
export const MAX_CAMPAIGN_EPOCH_MS = 2051222400000; // 2035-01-01T00:00:00Z

export const BANNER_ACTION_ROUTES = [
  "NONE",
  "SHOP_ALL",
  "SHOP_PRINTERS",
  "SHOP_TONER",
  "SHOP_ACCESSORIES",
  "SERVICE",
  "CONTACT",
  "ORDERS",
] as const;

export const HOMEPAGE_SECTION_KEYS = [
  "PROMO_BANNER",
  "WELCOME_HERO",
  "CATEGORIES",
  "FEATURED_PRODUCTS",
  "SUPPORT_CARD",
  "FOOTER",
] as const;

const BLOCKED_EXACT_HOSTS = new Set([
  "localhost",
  "metadata",
  "metadata.google.internal",
  "ip6-localhost",
  "ip6-loopback",
  "broadcasthost",
]);

const BLOCKED_HOST_SUFFIXES = [
  ".localhost",
  ".local",
  ".internal",
  ".localdomain",
  ".home.arpa",
  ".lan",
  ".corp",
  ".intranet",
  ".arpa",
];

function db() {
  return getFirestore();
}

export function redactAuditSnapshot(raw: unknown, depth = 0): Record<string, unknown> | undefined {
  if (!raw || typeof raw !== "object" || Array.isArray(raw) || depth > 3) {
    return undefined;
  }
  const src = raw as Record<string, unknown>;
  const out: Record<string, unknown> = {};
  for (const [k, v] of Object.entries(src)) {
    if (SECRET_KEY_REGEX.test(k)) {
      out[k] = "[REDACTED]";
      continue;
    }
    if (v === null || v === undefined) {
      out[k] = null;
    } else if (typeof v === "string") {
      out[k] = v.length > 200 ? `${v.slice(0, 197)}...` : v;
    } else if (typeof v === "number" || typeof v === "boolean") {
      out[k] = v;
    } else if (Array.isArray(v)) {
      out[k] = v.slice(0, 20).map((item) =>
        typeof item === "string" || typeof item === "number" || typeof item === "boolean"
          ? item
          : "[OBJECT]"
      );
    } else if (typeof v === "object") {
      const nested = redactAuditSnapshot(v, depth + 1);
      if (nested) out[k] = nested;
    }
  }
  return out;
}

function relativeLuminance(hex: string): number | null {
  if (!HEX_COLOR_REGEX.test(hex)) return null;
  const r = parseInt(hex.slice(1, 3), 16);
  const g = parseInt(hex.slice(3, 5), 16);
  const b = parseInt(hex.slice(5, 7), 16);
  const linearize = (ch: number) => {
    const srgb = ch / 255;
    return srgb <= 0.04045 ? srgb / 12.92 : ((srgb + 0.055) / 1.055) ** 2.4;
  };
  return 0.2126 * linearize(r) + 0.7152 * linearize(g) + 0.0722 * linearize(b);
}

export function computeWcagContrastRatio(hexA: string, hexB: string): number | null {
  const lumA = relativeLuminance(hexA);
  const lumB = relativeLuminance(hexB);
  if (lumA === null || lumB === null) return null;
  const lighter = Math.max(lumA, lumB);
  const darker = Math.min(lumA, lumB);
  return (lighter + 0.05) / (darker + 0.05);
}

export function isValidPublicBannerHttpsUrl(rawUrl: string): boolean {
  const url = rawUrl.trim();
  if (url === "") return true;
  if (url.length < 12 || url.length > 500) return false;
  if (url.includes("\\") || /[\s\x00-\x1f\x7f]/.test(url)) return false;
  if (!HTTPS_URL_REGEX.test(url)) return false;

  const withoutScheme = url.slice("https://".length);
  const authority = withoutScheme.split(/[/?#]/)[0] || "";
  if (!authority || authority.includes("@") || authority.includes("[") || authority.includes("]")) {
    return false;
  }

  let host = authority;
  const colonIdx = authority.indexOf(":");
  if (colonIdx >= 0) {
    if (authority.indexOf(":", colonIdx + 1) >= 0) return false;
    host = authority.slice(0, colonIdx);
    const portStr = authority.slice(colonIdx + 1);
    if (!/^[0-9]{1,5}$/.test(portStr)) return false;
    const port = Number(portStr);
    if (port < 1 || port > 65535) return false;
  }

  const lower = host.toLowerCase();
  if (lower.length < 4 || lower.length > 253) return false;
  if (lower.startsWith(".") || lower.endsWith(".") || lower.includes("..")) return false;
  if (BLOCKED_EXACT_HOSTS.has(lower)) return false;
  if (BLOCKED_HOST_SUFFIXES.some((s) => lower.endsWith(s))) return false;

  const labels = lower.split(".");
  if (labels.length < 2) return false;
  for (const label of labels) {
    if (!DNS_LABEL_REGEX.test(label)) return false;
  }
  const tld = labels[labels.length - 1] || "";
  return TLD_LABEL_REGEX.test(tld);
}

function assertHex(val: unknown, field: string): string {
  const str = String(val ?? "").trim().toUpperCase();
  if (!HEX_COLOR_REGEX.test(str)) {
    throw new HttpsError("invalid-argument", `${field} must be a 6-digit #RRGGBB hex color.`);
  }
  return str;
}

function assertBoundedStr(val: unknown, field: string, minLen: number, maxLen: number): string {
  const str = String(val ?? "").trim();
  if (str.length < minLen || str.length > maxLen) {
    throw new HttpsError(
      "invalid-argument",
      `${field} must be between ${minLen} and ${maxLen} characters.`
    );
  }
  return str;
}

export interface NormalizedThemeConfig {
  primaryHex: string;
  secondaryHex: string;
  backgroundHex: string;
  surfaceHex: string;
  textPrimaryHex: string;
  textSecondaryHex: string;
  accentHex: string;
}

export function validateAndNormalizeThemeConfig(
  raw: unknown,
  prefix = "theme"
): NormalizedThemeConfig {
  const obj = (raw && typeof raw === "object" ? raw : {}) as Record<string, unknown>;
  const theme: NormalizedThemeConfig = {
    primaryHex: assertHex(obj.primaryHex, `${prefix}.primaryHex`),
    secondaryHex: assertHex(obj.secondaryHex, `${prefix}.secondaryHex`),
    backgroundHex: assertHex(obj.backgroundHex, `${prefix}.backgroundHex`),
    surfaceHex: assertHex(obj.surfaceHex, `${prefix}.surfaceHex`),
    textPrimaryHex: assertHex(obj.textPrimaryHex, `${prefix}.textPrimaryHex`),
    textSecondaryHex: assertHex(obj.textSecondaryHex, `${prefix}.textSecondaryHex`),
    accentHex: assertHex(obj.accentHex, `${prefix}.accentHex`),
  };

  if (theme.backgroundHex === theme.textPrimaryHex || theme.surfaceHex === theme.textPrimaryHex) {
    throw new HttpsError("invalid-argument", `${prefix}: textPrimaryHex cannot match background or surface.`);
  }

  const checks: Array<[string, string, number, string]> = [
    [theme.backgroundHex, theme.textPrimaryHex, 4.5, "background/textPrimary"],
    [theme.surfaceHex, theme.textPrimaryHex, 4.5, "surface/textPrimary"],
    [theme.backgroundHex, theme.textSecondaryHex, 3.0, "background/textSecondary"],
    [theme.surfaceHex, theme.textSecondaryHex, 3.0, "surface/textSecondary"],
    [theme.primaryHex, theme.surfaceHex, 3.0, "primary/surface"],
  ];
  for (const [a, b, minRatio, label] of checks) {
    const ratio = computeWcagContrastRatio(a, b) ?? 0;
    if (ratio < minRatio) {
      throw new HttpsError(
        "invalid-argument",
        `${prefix}: ${label} WCAG contrast (${ratio.toFixed(2)}:1) must be at least ${minRatio}:1.`
      );
    }
  }
  return theme;
}

export function validateAndNormalizeCoreStorefrontConfig(raw: unknown) {
  const obj = (raw && typeof raw === "object" ? raw : {}) as Record<string, unknown>;
  const schemaVersion = Number(obj.schemaVersion ?? 1);
  if (schemaVersion !== 1) {
    throw new HttpsError("invalid-argument", "Only schemaVersion 1 is supported.");
  }

  const theme = validateAndNormalizeThemeConfig(obj.theme, "theme");

  const rawHero = (obj.hero && typeof obj.hero === "object" ? obj.hero : {}) as Record<string, unknown>;
  const hero = {
    badgeText: assertBoundedStr(rawHero.badgeText, "hero.badgeText", 1, 60),
    headline: assertBoundedStr(rawHero.headline, "hero.headline", 2, 90),
    subtitle: assertBoundedStr(rawHero.subtitle, "hero.subtitle", 4, 220),
    primaryCtaLabel: assertBoundedStr(rawHero.primaryCtaLabel, "hero.primaryCtaLabel", 1, 30),
    secondaryCtaLabel: assertBoundedStr(rawHero.secondaryCtaLabel, "hero.secondaryCtaLabel", 1, 30),
    supportTitle: assertBoundedStr(rawHero.supportTitle, "hero.supportTitle", 2, 80),
    supportSubtitle: assertBoundedStr(rawHero.supportSubtitle, "hero.supportSubtitle", 2, 160),
  };

  const rawBanner = (
    obj.promoBanner && typeof obj.promoBanner === "object" ? obj.promoBanner : {}
  ) as Record<string, unknown>;
  const bannerEnabled = rawBanner.enabled === true;
  const actionRoute = String(rawBanner.actionRoute ?? "NONE").trim();
  if (!(BANNER_ACTION_ROUTES as readonly string[]).includes(actionRoute)) {
    throw new HttpsError("invalid-argument", "Invalid promoBanner.actionRoute.");
  }
  const imageUrl = String(rawBanner.imageUrl ?? "").trim();
  if (!isValidPublicBannerHttpsUrl(imageUrl)) {
    throw new HttpsError(
      "invalid-argument",
      "promoBanner.imageUrl must be empty or a valid public HTTPS URL."
    );
  }
  const backgroundHex = assertHex(rawBanner.backgroundHex, "promoBanner.backgroundHex");
  const textHex = assertHex(rawBanner.textHex, "promoBanner.textHex");
  if (backgroundHex === textHex || (computeWcagContrastRatio(backgroundHex, textHex) ?? 0) < 4.5) {
    throw new HttpsError(
      "invalid-argument",
      "promoBanner text/background contrast must be at least 4.5:1."
    );
  }
  const promoBanner = {
    enabled: bannerEnabled,
    eyebrow: assertBoundedStr(rawBanner.eyebrow ?? "", "promoBanner.eyebrow", 0, 40),
    title: assertBoundedStr(
      rawBanner.title ?? "",
      "promoBanner.title",
      bannerEnabled ? 2 : 0,
      90
    ),
    subtitle: assertBoundedStr(rawBanner.subtitle ?? "", "promoBanner.subtitle", 0, 180),
    ctaLabel: assertBoundedStr(rawBanner.ctaLabel ?? "", "promoBanner.ctaLabel", 0, 30),
    actionRoute,
    imageUrl,
    backgroundHex,
    textHex,
  };

  const rawFlags = (
    obj.featureFlags && typeof obj.featureFlags === "object" ? obj.featureFlags : {}
  ) as Record<string, unknown>;
  const maintenanceBannerEnabled = rawFlags.maintenanceBannerEnabled === true;
  const featureFlags = {
    aiAssistantEnabled: rawFlags.aiAssistantEnabled !== false,
    serviceRepairEnabled: rawFlags.serviceRepairEnabled !== false,
    quoteRequestsEnabled: rawFlags.quoteRequestsEnabled !== false,
    productReviewsEnabled: rawFlags.productReviewsEnabled !== false,
    wishlistEnabled: rawFlags.wishlistEnabled !== false,
    promoBannerEnabled: rawFlags.promoBannerEnabled !== false,
    maintenanceBannerEnabled,
    maintenanceBannerText: assertBoundedStr(
      rawFlags.maintenanceBannerText ?? "",
      "featureFlags.maintenanceBannerText",
      maintenanceBannerEnabled ? 4 : 0,
      180
    ),
  };

  const rawSections = Array.isArray(obj.homepageSections) ? obj.homepageSections : [];
  const homepageSections = Array.from(new Set(rawSections.map((s) => String(s ?? "").trim())));
  if (homepageSections.length < 1 || homepageSections.length > 6) {
    throw new HttpsError("invalid-argument", "homepageSections must contain 1 to 6 unique sections.");
  }
  for (const s of homepageSections) {
    if (!(HOMEPAGE_SECTION_KEYS as readonly string[]).includes(s)) {
      throw new HttpsError("invalid-argument", `Unknown homepage section: ${s}`);
    }
  }

  return {
    schemaVersion: 1,
    theme,
    hero,
    promoBanner,
    featureFlags,
    homepageSections,
  };
}

export function validateAndNormalizeCampaignInput(raw: unknown) {
  const obj = (raw && typeof raw === "object" ? raw : {}) as Record<string, unknown>;
  const providedId = String(obj.campaignId ?? "").trim();
  const campaignId = providedId || `cmp_${randomUUID().replace(/-/g, "").slice(0, 12)}`;
  if (!DOC_ID_REGEX.test(campaignId)) {
    throw new HttpsError("invalid-argument", "Invalid campaignId format.");
  }

  const name = assertBoundedStr(obj.name, "campaign.name", 2, 80);
  const status = String(obj.status ?? "DRAFT").trim().toUpperCase();
  if (!["DRAFT", "PUBLISHED", "ARCHIVED"].includes(status)) {
    throw new HttpsError("invalid-argument", "Invalid campaign status.");
  }

  const priority = Math.floor(Number(obj.priority ?? 50));
  if (priority < 1 || priority > 100) {
    throw new HttpsError("invalid-argument", "Campaign priority must be between 1 and 100.");
  }

  const startAtEpochMs = Number(obj.startAtEpochMs);
  const endAtEpochMs = Number(obj.endAtEpochMs);
  if (
    !Number.isFinite(startAtEpochMs) ||
    !Number.isFinite(endAtEpochMs) ||
    startAtEpochMs < MIN_CAMPAIGN_EPOCH_MS ||
    endAtEpochMs > MAX_CAMPAIGN_EPOCH_MS ||
    endAtEpochMs <= startAtEpochMs
  ) {
    throw new HttpsError("invalid-argument", "Invalid campaign startAt/endAt window (2024–2035).");
  }

  const bannerEnabled = obj.bannerEnabled === true;
  const bannerActionRoute = String(obj.bannerActionRoute ?? "NONE").trim();
  if (!(BANNER_ACTION_ROUTES as readonly string[]).includes(bannerActionRoute)) {
    throw new HttpsError("invalid-argument", "Invalid campaign bannerActionRoute.");
  }
  const bannerImageUrl = String(obj.bannerImageUrl ?? "").trim();
  if (!isValidPublicBannerHttpsUrl(bannerImageUrl)) {
    throw new HttpsError("invalid-argument", "Invalid campaign bannerImageUrl.");
  }
  const bannerBackgroundHex = assertHex(obj.bannerBackgroundHex, "campaign.bannerBackgroundHex");
  const bannerTextHex = assertHex(obj.bannerTextHex, "campaign.bannerTextHex");
  if (
    bannerBackgroundHex === bannerTextHex ||
    (computeWcagContrastRatio(bannerBackgroundHex, bannerTextHex) ?? 0) < 4.5
  ) {
    throw new HttpsError("invalid-argument", "Campaign banner contrast must be at least 4.5:1.");
  }

  const applyThemeOverride = obj.applyThemeOverride === true;
  const themeOverride = applyThemeOverride
    ? validateAndNormalizeThemeConfig(obj.themeOverride, "campaign.themeOverride")
    : undefined;

  return {
    campaignId,
    name,
    status,
    priority,
    startAtEpochMs,
    endAtEpochMs,
    bannerEnabled,
    bannerEyebrow: assertBoundedStr(obj.bannerEyebrow ?? "", "campaign.bannerEyebrow", 0, 40),
    bannerTitle: assertBoundedStr(
      obj.bannerTitle ?? "",
      "campaign.bannerTitle",
      bannerEnabled ? 2 : 0,
      90
    ),
    bannerSubtitle: assertBoundedStr(obj.bannerSubtitle ?? "", "campaign.bannerSubtitle", 0, 180),
    bannerCtaLabel: assertBoundedStr(obj.bannerCtaLabel ?? "", "campaign.bannerCtaLabel", 0, 30),
    bannerActionRoute,
    bannerImageUrl,
    bannerBackgroundHex,
    bannerTextHex,
    applyThemeOverride,
    ...(applyThemeOverride && themeOverride ? { themeOverride } : {}),
  };
}

// --- 1. STOREFRONT DRAFT ---
export const saveStorefrontDraft = onCall(
  { region: REGION, enforceAppCheck: ENFORCE_APP_CHECK },
  async (request) => {
    const store = db();
    const staff = await verifyLiveStaffAccess(store, request, { ownerOnly: true });
    const data = (request.data || {}) as Record<string, unknown>;
    const core = validateAndNormalizeCoreStorefrontConfig(data.core);
    const baseVersion = Math.max(0, Math.min(1_000_000, Math.floor(Number(data.baseVersion ?? 0))));
    const draftNote = assertBoundedStr(data.draftNote ?? "", "draftNote", 0, 200);

    await store.runTransaction(async (tx) => {
      const draftRef = store.collection("app_config").doc("draft");
      const existing = await tx.get(draftRef);
      const createdAt = existing.exists ? existing.data()?.createdAt || FieldValue.serverTimestamp() : FieldValue.serverTimestamp();

      tx.set(draftRef, {
        schemaVersion: 1,
        baseVersion,
        draftNote,
        updatedByUid: staff.uid,
        updatedByEmail: staff.email,
        theme: core.theme,
        hero: core.hero,
        promoBanner: core.promoBanner,
        featureFlags: core.featureFlags,
        homepageSections: core.homepageSections,
        createdAt,
        updatedAt: FieldValue.serverTimestamp(),
      });

      writeAuditLogInTx(tx, store, {
        actorId: staff.uid,
        actorRole: staff.role,
        action: "STOREFRONT_DRAFT_SAVED",
        resourceType: "app_config",
        resourceId: "draft",
        metadata: draftNote || `Base v${baseVersion}`,
        previousState: existing.exists ? redactAuditSnapshot({ baseVersion: existing.data()?.baseVersion, draftNote: existing.data()?.draftNote }) : undefined,
        newState: redactAuditSnapshot({ baseVersion, draftNote, homepageSections: core.homepageSections }),
      });
    });

    return { ok: true, baseVersion };
  }
);

// --- 2. PUBLISH STOREFRONT CONFIG (EXACT 14 KEYS + HISTORY 12 KEYS) ---
export const publishStorefrontConfig = onCall(
  { region: REGION, enforceAppCheck: ENFORCE_APP_CHECK },
  async (request) => {
    const store = db();
    const staff = await verifyLiveStaffAccess(store, request, { ownerOnly: true });
    const data = (request.data || {}) as Record<string, unknown>;
    const core = validateAndNormalizeCoreStorefrontConfig(data.core);
    const changeSummary = assertBoundedStr(data.changeSummary, "changeSummary", 2, 200);
    const expectedPublishedVersion =
      data.expectedPublishedVersion !== undefined && data.expectedPublishedVersion !== null
        ? Math.floor(Number(data.expectedPublishedVersion))
        : undefined;

    const nextVersion = await store.runTransaction(async (tx) => {
      const pubRef = store.collection("app_config").doc("published");
      const draftRef = store.collection("app_config").doc("draft");
      const [pubSnap, draftSnap] = await Promise.all([tx.get(pubRef), tx.get(draftRef)]);

      const currentVersion = pubSnap.exists ? Number(pubSnap.data()?.version ?? 0) : 0;
      if (expectedPublishedVersion !== undefined && currentVersion !== expectedPublishedVersion) {
        throw new HttpsError(
          "aborted",
          `Live config is now v${currentVersion} (expected v${expectedPublishedVersion}). Reload and retry.`
        );
      }

      const ver = currentVersion + 1;
      if (ver > 1_000_000) {
        throw new HttpsError("resource-exhausted", "Maximum config version limit reached.");
      }

      const createdAt = pubSnap.exists ? pubSnap.data()?.createdAt || FieldValue.serverTimestamp() : FieldValue.serverTimestamp();
      const publishedPayload = {
        schemaVersion: 1,
        version: ver,
        actionType: "PUBLISH",
        changeSummary,
        publishedByUid: staff.uid,
        publishedByEmail: staff.email,
        theme: core.theme,
        hero: core.hero,
        promoBanner: core.promoBanner,
        featureFlags: core.featureFlags,
        homepageSections: core.homepageSections,
        publishedAt: FieldValue.serverTimestamp(),
        createdAt,
        updatedAt: FieldValue.serverTimestamp(),
      };

      const historyPayload = {
        schemaVersion: 1,
        version: ver,
        actionType: "PUBLISH",
        changeSummary,
        publishedByUid: staff.uid,
        publishedByEmail: staff.email,
        theme: core.theme,
        hero: core.hero,
        promoBanner: core.promoBanner,
        featureFlags: core.featureFlags,
        homepageSections: core.homepageSections,
        publishedAt: FieldValue.serverTimestamp(),
      };

      tx.set(pubRef, publishedPayload);
      tx.set(pubRef.collection("history").doc(`v_${ver}`), historyPayload);
      if (draftSnap.exists) {
        tx.update(draftRef, { baseVersion: ver, updatedAt: FieldValue.serverTimestamp() });
      }

      writeAuditLogInTx(tx, store, {
        actorId: staff.uid,
        actorRole: staff.role,
        action: "STOREFRONT_PUBLISHED",
        resourceType: "app_config",
        resourceId: `v_${ver}`,
        metadata: changeSummary,
        previousState: pubSnap.exists
          ? redactAuditSnapshot({
              version: currentVersion,
              changeSummary: pubSnap.data()?.changeSummary,
              featureFlags: pubSnap.data()?.featureFlags,
              homepageSections: pubSnap.data()?.homepageSections,
            })
          : undefined,
        newState: redactAuditSnapshot({
          version: ver,
          changeSummary,
          featureFlags: core.featureFlags,
          homepageSections: core.homepageSections,
        }),
      });

      return ver;
    });

    return { ok: true, version: nextVersion };
  }
);

// --- 3. ROLLBACK STOREFRONT CONFIG (EXACT 15 KEYS + HISTORY 13 KEYS, VERBATIM COPY) ---
export const rollbackStorefrontConfig = onCall(
  { region: REGION, enforceAppCheck: ENFORCE_APP_CHECK },
  async (request) => {
    const store = db();
    const staff = await verifyLiveStaffAccess(store, request, { ownerOnly: true });
    const data = (request.data || {}) as Record<string, unknown>;
    const targetVersion = Math.floor(Number(data.targetVersion ?? 0));
    if (targetVersion < 1) {
      throw new HttpsError("invalid-argument", "targetVersion must be >= 1.");
    }
    const changeSummary = assertBoundedStr(
      data.changeSummary || `Rollback to v${targetVersion}`,
      "changeSummary",
      2,
      200
    );
    const expectedPublishedVersion =
      data.expectedPublishedVersion !== undefined && data.expectedPublishedVersion !== null
        ? Math.floor(Number(data.expectedPublishedVersion))
        : undefined;

    const nextVersion = await store.runTransaction(async (tx) => {
      const pubRef = store.collection("app_config").doc("published");
      const targetRef = pubRef.collection("history").doc(`v_${targetVersion}`);
      const [pubSnap, targetSnap] = await Promise.all([tx.get(pubRef), tx.get(targetRef)]);

      if (!pubSnap.exists) {
        throw new HttpsError("failed-precondition", "No published storefront config exists yet.");
      }
      if (!targetSnap.exists) {
        throw new HttpsError("not-found", `History snapshot v_${targetVersion} not found.`);
      }

      const currentVersion = Number(pubSnap.data()?.version ?? 0);
      if (expectedPublishedVersion !== undefined && currentVersion !== expectedPublishedVersion) {
        throw new HttpsError(
          "aborted",
          `Live config is now v${currentVersion} (expected v${expectedPublishedVersion}). Reload and retry.`
        );
      }
      if (targetVersion >= currentVersion) {
        throw new HttpsError("invalid-argument", "Rollback target must be older than current version.");
      }

      const t = targetSnap.data()!;
      const ver = currentVersion + 1;
      const createdAt = pubSnap.data()?.createdAt || FieldValue.serverTimestamp();

      // Copy historical core fields verbatim so Android matchesRollbackTarget equality holds
      tx.set(pubRef, {
        schemaVersion: 1,
        version: ver,
        actionType: "ROLLBACK",
        rolledBackFromVersion: targetVersion,
        changeSummary,
        publishedByUid: staff.uid,
        publishedByEmail: staff.email,
        theme: t.theme,
        hero: t.hero,
        promoBanner: t.promoBanner,
        featureFlags: t.featureFlags,
        homepageSections: t.homepageSections,
        publishedAt: FieldValue.serverTimestamp(),
        createdAt,
        updatedAt: FieldValue.serverTimestamp(),
      });

      tx.set(pubRef.collection("history").doc(`v_${ver}`), {
        schemaVersion: 1,
        version: ver,
        actionType: "ROLLBACK",
        rolledBackFromVersion: targetVersion,
        changeSummary,
        publishedByUid: staff.uid,
        publishedByEmail: staff.email,
        theme: t.theme,
        hero: t.hero,
        promoBanner: t.promoBanner,
        featureFlags: t.featureFlags,
        homepageSections: t.homepageSections,
        publishedAt: FieldValue.serverTimestamp(),
      });

      writeAuditLogInTx(tx, store, {
        actorId: staff.uid,
        actorRole: staff.role,
        action: "STOREFRONT_ROLLED_BACK",
        resourceType: "app_config",
        resourceId: `v_${ver}`,
        metadata: `Rolled back from v${currentVersion} to v${targetVersion}: ${changeSummary}`,
        previousState: { version: currentVersion },
        newState: { version: ver, rolledBackFromVersion: targetVersion },
      });

      return ver;
    });

    return { ok: true, version: nextVersion, rolledBackFromVersion: targetVersion };
  }
);

// --- 4. SCHEDULED CAMPAIGNS (EXACT 18 OR 19 KEYS) ---
export const upsertStorefrontCampaign = onCall(
  { region: REGION, enforceAppCheck: ENFORCE_APP_CHECK },
  async (request) => {
    const store = db();
    const staff = await verifyLiveStaffAccess(store, request, { ownerOnly: true });
    const c = validateAndNormalizeCampaignInput(request.data);

    await store.runTransaction(async (tx) => {
      const ref = store
        .collection("app_config")
        .doc("published")
        .collection("campaigns")
        .doc(c.campaignId);
      const existing = await tx.get(ref);
      const createdAt = existing.exists
        ? existing.data()?.createdAt || FieldValue.serverTimestamp()
        : FieldValue.serverTimestamp();

      const payload: Record<string, unknown> = {
        name: c.name,
        status: c.status,
        priority: c.priority,
        startAt: Timestamp.fromMillis(c.startAtEpochMs),
        endAt: Timestamp.fromMillis(c.endAtEpochMs),
        bannerEnabled: c.bannerEnabled,
        bannerEyebrow: c.bannerEyebrow,
        bannerTitle: c.bannerTitle,
        bannerSubtitle: c.bannerSubtitle,
        bannerCtaLabel: c.bannerCtaLabel,
        bannerActionRoute: c.bannerActionRoute,
        bannerImageUrl: c.bannerImageUrl,
        bannerBackgroundHex: c.bannerBackgroundHex,
        bannerTextHex: c.bannerTextHex,
        applyThemeOverride: c.applyThemeOverride,
        updatedByUid: staff.uid,
        createdAt,
        updatedAt: FieldValue.serverTimestamp(),
      };
      if (c.applyThemeOverride && c.themeOverride) {
        payload.themeOverride = c.themeOverride;
      }

      tx.set(ref, payload);
      writeAuditLogInTx(tx, store, {
        actorId: staff.uid,
        actorRole: staff.role,
        action: existing.exists ? "STOREFRONT_CAMPAIGN_UPDATED" : "STOREFRONT_CAMPAIGN_CREATED",
        resourceType: "storefront_campaign",
        resourceId: c.campaignId,
        metadata: `${c.name} (${c.status}, priority ${c.priority})`,
        previousState: existing.exists
          ? redactAuditSnapshot({
              name: existing.data()?.name,
              status: existing.data()?.status,
              priority: existing.data()?.priority,
            })
          : undefined,
        newState: redactAuditSnapshot({
          name: c.name,
          status: c.status,
          priority: c.priority,
          applyThemeOverride: c.applyThemeOverride,
        }),
      });
    });

    return { ok: true, campaignId: c.campaignId };
  }
);

export const deleteStorefrontCampaign = onCall(
  { region: REGION, enforceAppCheck: ENFORCE_APP_CHECK },
  async (request) => {
    const store = db();
    const staff = await verifyLiveStaffAccess(store, request, { ownerOnly: true });
    const data = (request.data || {}) as Record<string, unknown>;
    const campaignId = String(data.campaignId ?? "").trim();
    if (!DOC_ID_REGEX.test(campaignId)) {
      throw new HttpsError("invalid-argument", "Valid campaignId is required.");
    }

    await store.runTransaction(async (tx) => {
      const ref = store
        .collection("app_config")
        .doc("published")
        .collection("campaigns")
        .doc(campaignId);
      const existing = await tx.get(ref);
      if (!existing.exists) {
        throw new HttpsError("not-found", "Campaign not found.");
      }
      tx.delete(ref);
      writeAuditLogInTx(tx, store, {
        actorId: staff.uid,
        actorRole: staff.role,
        action: "STOREFRONT_CAMPAIGN_DELETED",
        resourceType: "storefront_campaign",
        resourceId: campaignId,
        previousState: redactAuditSnapshot({
          name: existing.data()?.name,
          status: existing.data()?.status,
        }),
      });
    });

    return { ok: true };
  }
);

// --- 5. STORE GENERAL & OPERATIONS SETTINGS ---
export const upsertStoreGeneralAndOperationsSettings = onCall(
  { region: REGION, enforceAppCheck: ENFORCE_APP_CHECK },
  async (request) => {
    const store = db();
    const staff = await verifyLiveStaffAccess(store, request, { ownerOnly: true });
    const data = (request.data || {}) as Record<string, unknown>;
    const rawGen = (data.general && typeof data.general === "object" ? data.general : {}) as Record<string, unknown>;
    const rawOps = (data.operations && typeof data.operations === "object" ? data.operations : {}) as Record<string, unknown>;

    const gstin = String(rawGen.gstin ?? "").trim().toUpperCase();
    if (gstin !== "" && (!GSTIN_REGEX.test(gstin) || gstin.includes("XXXXX"))) {
      throw new HttpsError("invalid-argument", "GSTIN must be blank or a valid 15-character GSTIN.");
    }

    const general = {
      contactEmail: assertBoundedStr(rawGen.contactEmail, "general.contactEmail", 3, 160),
      contactPhone: assertBoundedStr(rawGen.contactPhone, "general.contactPhone", 6, 30),
      whatsappNumber: assertBoundedStr(rawGen.whatsappNumber, "general.whatsappNumber", 6, 25),
      storeLocation: assertBoundedStr(rawGen.storeLocation, "general.storeLocation", 5, 300),
      gstin,
      businessHours: assertBoundedStr(rawGen.businessHours ?? "", "general.businessHours", 0, 120),
      updatedAt: FieldValue.serverTimestamp(),
    };

    const pincode = String(rawOps.pincode ?? "363002").trim();
    if (!PINCODE_REGEX.test(pincode)) {
      throw new HttpsError("invalid-argument", "operations.pincode must be a valid 6-digit Indian pincode.");
    }

    const rawNotif = (
      rawOps.notifications && typeof rawOps.notifications === "object" ? rawOps.notifications : {}
    ) as Record<string, unknown>;
    const rawInv = (
      rawOps.invoiceConfig && typeof rawOps.invoiceConfig === "object" ? rawOps.invoiceConfig : {}
    ) as Record<string, unknown>;

    const operations = {
      businessDisplayName: assertBoundedStr(rawOps.businessDisplayName ?? "M B Infoware", "operations.businessDisplayName", 2, 120),
      tagline: assertBoundedStr(rawOps.tagline ?? "Smart Tech. Trusted Since 1995.", "operations.tagline", 0, 160),
      city: assertBoundedStr(rawOps.city ?? "Surendranagar", "operations.city", 2, 80),
      state: assertBoundedStr(rawOps.state ?? "Gujarat", "operations.state", 2, 80),
      pincode,
      standardShippingChargeInr: Math.max(0, Math.min(10_000, Math.round(Number(rawOps.standardShippingChargeInr ?? 149)))),
      freeShippingThresholdInr: Math.max(0, Math.min(1_000_000, Math.round(Number(rawOps.freeShippingThresholdInr ?? 5000)))),
      defaultLowStockThreshold: Math.max(0, Math.min(1000, Math.floor(Number(rawOps.defaultLowStockThreshold ?? 5)))),
      criticalStockThreshold: Math.max(0, Math.min(500, Math.floor(Number(rawOps.criticalStockThreshold ?? 2)))),
      deadStockDaysThreshold: Math.max(15, Math.min(730, Math.floor(Number(rawOps.deadStockDaysThreshold ?? 90)))),
      notifications: {
        emailOnNewOrder: rawNotif.emailOnNewOrder !== false,
        emailOnNewQuote: rawNotif.emailOnNewQuote !== false,
        lowStockAlertsEnabled: rawNotif.lowStockAlertsEnabled !== false,
        adminAlertEmails: Array.isArray(rawNotif.adminAlertEmails)
          ? rawNotif.adminAlertEmails
              .map((e) => String(e ?? "").trim().toLowerCase())
              .filter((e) => e.includes("@") && e.length <= 160)
              .slice(0, 10)
          : [],
      },
      invoiceConfig: {
        footerTerms: assertBoundedStr(rawInv.footerTerms ?? "", "invoiceConfig.footerTerms", 0, 500),
        bankDisplayNote: assertBoundedStr(rawInv.bankDisplayNote ?? "", "invoiceConfig.bankDisplayNote", 0, 300),
        showSupportContactOnInvoice: rawInv.showSupportContactOnInvoice !== false,
      },
      updatedAt: FieldValue.serverTimestamp(),
    };

    await store.runTransaction(async (tx) => {
      const genRef = store.collection("store_settings").doc("general");
      const opsRef = store.collection("store_settings").doc("operations");
      const [prevGen, prevOps] = await Promise.all([tx.get(genRef), tx.get(opsRef)]);

      tx.set(genRef, general);
      tx.set(opsRef, operations);

      writeAuditLogInTx(tx, store, {
        actorId: staff.uid,
        actorRole: staff.role,
        action: "STORE_GENERAL_SETTINGS_UPDATED",
        resourceType: "store_settings",
        resourceId: "general_and_operations",
        previousState: redactAuditSnapshot({
          general: prevGen.exists ? prevGen.data() : null,
          operations: prevOps.exists ? prevOps.data() : null,
        }),
        newState: redactAuditSnapshot({
          general: { ...general, updatedAt: undefined },
          operations: { ...operations, updatedAt: undefined },
        }),
      });
    });

    return { ok: true };
  }
);

// --- 6. ADMIN AUTH / SESSION AUDIT LOGGING ---
const VALID_AUTH_EVENTS = new Set([
  "WEB_LOGIN_SUCCESS",
  "WEB_LOGOUT",
  "SHARED_PC_LOCKED",
  "SHARED_PC_UNLOCKED",
  "REAUTH_VERIFIED",
]);

export const recordAdminAuthEvent = onCall(
  { region: REGION, enforceAppCheck: ENFORCE_APP_CHECK },
  async (request) => {
    const store = db();
    const staff = await verifyLiveStaffAccess(store, request, { allowMustChangePassword: true });
    const data = (request.data || {}) as Record<string, unknown>;
    const eventType = String(data.eventType ?? "").trim().toUpperCase();
    if (!VALID_AUTH_EVENTS.has(eventType)) {
      throw new HttpsError("invalid-argument", "Invalid auth audit eventType.");
    }
    const sharedPcMode = data.sharedPcMode === true;

    await writeAuditLog(store, {
      actorId: staff.uid,
      actorRole: staff.role,
      action: eventType,
      resourceType: "auth_session",
      resourceId: staff.uid,
      metadata: `${staff.displayName} (${sharedPcMode ? "Shared PC" : "Standard"})`,
      newState: { eventType, sharedPcMode },
    });

    return { ok: true };
  }
);
