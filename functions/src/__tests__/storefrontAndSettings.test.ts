import { test } from "node:test";
import * as assert from "node:assert/strict";
import {
  computeWcagContrastRatio,
  isValidPublicBannerHttpsUrl,
  redactAuditSnapshot,
  validateAndNormalizeCampaignInput,
  validateAndNormalizeCoreStorefrontConfig,
} from "../storefrontAndSettingsOperations";

const VALID_CORE = {
  schemaVersion: 1,
  theme: {
    primaryHex: "#2563eb",
    secondaryHex: "#16a34a",
    backgroundHex: "#f6f8fc",
    surfaceHex: "#ffffff",
    textPrimaryHex: "#0f172a",
    textSecondaryHex: "#475569",
    accentHex: "#1d4ed8",
  },
  hero: {
    badgeText: "Trusted Since 1995",
    headline: "Printers, Toner & Tech",
    subtitle: "Genuine HP & Canon printers and toner delivered fast in Surendranagar.",
    primaryCtaLabel: "Shop Now",
    secondaryCtaLabel: "Bulk Quotes",
    supportTitle: "Need help ordering?",
    supportSubtitle: "Speak with our Mega Mall showroom team.",
  },
  promoBanner: {
    enabled: true,
    eyebrow: "FESTIVE OFFER",
    title: "Save on Genuine Toner",
    subtitle: "Same-day dispatch across Surendranagar.",
    ctaLabel: "Shop Toner",
    actionRoute: "SHOP_TONER",
    imageUrl: "",
    backgroundHex: "#1d4ed8",
    textHex: "#ffffff",
  },
  featureFlags: {
    aiAssistantEnabled: true,
    serviceRepairEnabled: true,
    quoteRequestsEnabled: true,
    productReviewsEnabled: true,
    wishlistEnabled: true,
    promoBannerEnabled: true,
    maintenanceBannerEnabled: false,
    maintenanceBannerText: "",
  },
  homepageSections: [
    "PROMO_BANNER",
    "WELCOME_HERO",
    "CATEGORIES",
    "FEATURED_PRODUCTS",
    "SUPPORT_CARD",
    "FOOTER",
  ],
};

test("computeWcagContrastRatio passes high-contrast pairs and rejects low contrast", () => {
  const high = computeWcagContrastRatio("#FFFFFF", "#0F172A");
  assert.ok(high && high >= 15);
  const low = computeWcagContrastRatio("#FFFFFF", "#EEEEEE");
  assert.ok(low && low < 2);
});

test("isValidPublicBannerHttpsUrl accepts public HTTPS and rejects SSRF / insecure hosts", () => {
  assert.equal(isValidPublicBannerHttpsUrl(""), true);
  assert.equal(
    isValidPublicBannerHttpsUrl("https://firebasestorage.googleapis.com/v0/b/mb/o/banner.webp"),
    true
  );
  assert.equal(isValidPublicBannerHttpsUrl("http://example.com/banner.webp"), false);
  assert.equal(isValidPublicBannerHttpsUrl("https://127.0.0.1/banner.webp"), false);
  assert.equal(isValidPublicBannerHttpsUrl("https://localhost/banner.webp"), false);
  assert.equal(isValidPublicBannerHttpsUrl("https://metadata.google.internal/x"), false);
  assert.equal(isValidPublicBannerHttpsUrl("https://user:pass@example.com/b.png"), false);
  assert.equal(isValidPublicBannerHttpsUrl("https://10.0.0.5/banner.webp"), false);
});

test("validateAndNormalizeCoreStorefrontConfig uppercases hex colors and enforces WCAG", () => {
  const normalized = validateAndNormalizeCoreStorefrontConfig(VALID_CORE);
  assert.equal(normalized.theme.primaryHex, "#2563EB");
  assert.equal(normalized.promoBanner.backgroundHex, "#1D4ED8");

  assert.throws(() =>
    validateAndNormalizeCoreStorefrontConfig({
      ...VALID_CORE,
      theme: { ...VALID_CORE.theme, textPrimaryHex: "#F1F5F9" },
    })
  );
});

test("validateAndNormalizeCampaignInput omits themeOverride when applyThemeOverride is false", () => {
  const res = validateAndNormalizeCampaignInput({
    campaignId: "diwali_2026",
    name: "Diwali Sale",
    status: "DRAFT",
    priority: 80,
    startAtEpochMs: Date.UTC(2026, 9, 20),
    endAtEpochMs: Date.UTC(2026, 10, 5),
    bannerEnabled: true,
    bannerEyebrow: "DIWALI",
    bannerTitle: "Mega Toner Savings",
    bannerSubtitle: "Order genuine cartridges today.",
    bannerCtaLabel: "Shop Now",
    bannerActionRoute: "SHOP_TONER",
    bannerImageUrl: "",
    bannerBackgroundHex: "#1d4ed8",
    bannerTextHex: "#ffffff",
    applyThemeOverride: false,
  });
  assert.equal("themeOverride" in res, false);
});

test("redactAuditSnapshot masks secret/password/token keys", () => {
  const out = redactAuditSnapshot({
    displayName: "Raj",
    tempPassword: "secretValue123",
    authToken: "jwt-abc",
    nested: { faceSignatureHash: "hash123", active: true },
  });
  assert.equal(out?.displayName, "Raj");
  assert.equal(out?.tempPassword, "[REDACTED]");
  assert.equal(out?.authToken, "[REDACTED]");
  assert.equal((out?.nested as Record<string, unknown>)?.faceSignatureHash, "[REDACTED]");
  assert.equal((out?.nested as Record<string, unknown>)?.active, true);
});
