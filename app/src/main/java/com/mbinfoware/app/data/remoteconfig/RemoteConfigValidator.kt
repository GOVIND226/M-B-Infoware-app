package com.mbinfoware.app.data.remoteconfig

import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

data class ValidationIssue(
    val field: String,
    val code: String,
    val message: String
)

data class ConfigValidationResult(
    val issues: List<ValidationIssue> = emptyList()
) {
    val valid: Boolean get() = issues.isEmpty()
}

/**
 * Pure-Kotlin strict validator and sanitizer enforcing 1:1 parity with Stage 1 `firestore.rules`
 * plus client-side WCAG 2.1 readability contrast guardrails.
 */
object RemoteConfigValidator {
    private val HEX_COLOR_REGEX = Regex("^#[0-9A-Fa-f]{6}$")
    private val HTTPS_URL_REGEX = Regex("^https://[A-Za-z0-9\\-._~:/?#\\[\\]@!$&()*+,;=%]+$")
    private val DOC_ID_REGEX = Regex("^[a-zA-Z0-9_\\-]{1,128}$")

    fun isValidDocId(id: String): Boolean = DOC_ID_REGEX.matches(id)

    fun isValidHexColor(hex: String): Boolean =
        hex.length == 7 && HEX_COLOR_REGEX.matches(hex)

    fun normalizeHexColor(hex: String): String =
        if (isValidHexColor(hex)) hex.uppercase() else hex

    /**
     * Validates an optional HTTPS image URL for Coil remote banner loading.
     * Allows empty string "" (no remote image) or a strictly well-formed https:// URL with a valid host.
     */
    fun isValidOptionalHttpsUrl(url: String): Boolean {
        if (url.isEmpty()) return true
        if (url.length !in RemoteConfigConstants.MIN_BANNER_URL_LENGTH..RemoteConfigConstants.MAX_BANNER_URL_LENGTH) {
            return false
        }
        if (!HTTPS_URL_REGEX.matches(url)) return false
        val withoutScheme = url.removePrefix("https://")
        val authority = withoutScheme.substringBefore('/').substringBefore('?').substringBefore('#')
        if (authority.isBlank() || authority.contains('@')) return false
        val host = authority.substringBefore(':')
        return host.length >= 3 && host.contains('.') && !host.startsWith('.') && !host.endsWith('.')
    }

    /**
     * Computes exact WCAG 2.1 contrast ratio between two `#RRGGBB` colors in [1.0, 21.0].
     * Returns null if either hex string is malformed.
     */
    fun contrastRatio(hexA: String, hexB: String): Double? {
        val lumA = relativeLuminance(hexA) ?: return null
        val lumB = relativeLuminance(hexB) ?: return null
        val lighter = max(lumA, lumB)
        val darker = min(lumA, lumB)
        return (lighter + 0.05) / (darker + 0.05)
    }

    private fun relativeLuminance(hex: String): Double? {
        if (!isValidHexColor(hex)) return null
        val r = hex.substring(1, 3).toIntOrNull(16) ?: return null
        val g = hex.substring(3, 5).toIntOrNull(16) ?: return null
        val b = hex.substring(5, 7).toIntOrNull(16) ?: return null

        fun linearize(channel: Int): Double {
            val srgb = channel / 255.0
            return if (srgb <= 0.03928) {
                srgb / 12.92
            } else {
                ((srgb + 0.055) / 1.055).pow(2.4)
            }
        }
        return 0.2126 * linearize(r) + 0.7152 * linearize(g) + 0.0722 * linearize(b)
    }

    fun validateTheme(theme: RemoteThemeConfig, prefix: String = "theme"): List<ValidationIssue> {
        val issues = mutableListOf<ValidationIssue>()
        fun checkHex(name: String, value: String) {
            if (!isValidHexColor(value)) {
                issues += ValidationIssue("$prefix.$name", "INVALID_HEX", "$name must be a 6-digit #RRGGBB hex color.")
            }
        }
        checkHex("primaryHex", theme.primaryHex)
        checkHex("secondaryHex", theme.secondaryHex)
        checkHex("backgroundHex", theme.backgroundHex)
        checkHex("surfaceHex", theme.surfaceHex)
        checkHex("textPrimaryHex", theme.textPrimaryHex)
        checkHex("textSecondaryHex", theme.textSecondaryHex)
        checkHex("accentHex", theme.accentHex)

        if (issues.isNotEmpty()) return issues

        if (theme.backgroundHex.equals(theme.textPrimaryHex, ignoreCase = true)) {
            issues += ValidationIssue("$prefix.textPrimaryHex", "IDENTICAL_BG_TEXT", "Primary text cannot match background color.")
        }
        if (theme.surfaceHex.equals(theme.textPrimaryHex, ignoreCase = true)) {
            issues += ValidationIssue("$prefix.textPrimaryHex", "IDENTICAL_SURFACE_TEXT", "Primary text cannot match surface color.")
        }

        val bgPrimaryContrast = contrastRatio(theme.backgroundHex, theme.textPrimaryHex) ?: 0.0
        if (bgPrimaryContrast < RemoteConfigConstants.MIN_PRIMARY_CONTRAST_RATIO) {
            issues += ValidationIssue(
                "$prefix.textPrimaryHex",
                "LOW_CONTRAST",
                "Background/textPrimary contrast (${formatRatio(bgPrimaryContrast)}:1) must be at least 4.5:1."
            )
        }
        val surfacePrimaryContrast = contrastRatio(theme.surfaceHex, theme.textPrimaryHex) ?: 0.0
        if (surfacePrimaryContrast < RemoteConfigConstants.MIN_PRIMARY_CONTRAST_RATIO) {
            issues += ValidationIssue(
                "$prefix.textPrimaryHex",
                "LOW_CONTRAST",
                "Surface/textPrimary contrast (${formatRatio(surfacePrimaryContrast)}:1) must be at least 4.5:1."
            )
        }
        val surfaceSecondaryContrast = contrastRatio(theme.surfaceHex, theme.textSecondaryHex) ?: 0.0
        if (surfaceSecondaryContrast < RemoteConfigConstants.MIN_SECONDARY_CONTRAST_RATIO) {
            issues += ValidationIssue(
                "$prefix.textSecondaryHex",
                "LOW_CONTRAST",
                "Surface/textSecondary contrast (${formatRatio(surfaceSecondaryContrast)}:1) must be at least 3.0:1."
            )
        }
        return issues
    }

    fun validateHero(hero: RemoteHeroConfig): List<ValidationIssue> {
        val issues = mutableListOf<ValidationIssue>()
        fun checkLen(field: String, value: String, minLen: Int, maxLen: Int) {
            if (value.length !in minLen..maxLen || value.isBlank()) {
                issues += ValidationIssue("hero.$field", "INVALID_LENGTH", "$field must be $minLen..$maxLen non-blank characters.")
            }
        }
        checkLen("badgeText", hero.badgeText, 1, 60)
        checkLen("headline", hero.headline, 2, 90)
        checkLen("subtitle", hero.subtitle, 4, 220)
        checkLen("primaryCtaLabel", hero.primaryCtaLabel, 1, 30)
        checkLen("secondaryCtaLabel", hero.secondaryCtaLabel, 1, 30)
        checkLen("supportTitle", hero.supportTitle, 2, 80)
        checkLen("supportSubtitle", hero.supportSubtitle, 2, 160)
        return issues
    }

    fun validatePromoBanner(banner: RemotePromoBannerConfig, prefix: String = "promoBanner"): List<ValidationIssue> {
        val issues = mutableListOf<ValidationIssue>()
        if (banner.eyebrow.length > 40) {
            issues += ValidationIssue("$prefix.eyebrow", "INVALID_LENGTH", "Eyebrow must be <= 40 chars.")
        }
        if (banner.title.length > 90) {
            issues += ValidationIssue("$prefix.title", "INVALID_LENGTH", "Title must be <= 90 chars.")
        }
        if (banner.enabled && (banner.title.trim().length < 2)) {
            issues += ValidationIssue("$prefix.title", "REQUIRED_WHEN_ENABLED", "Enabled promo banner requires a title of at least 2 characters.")
        }
        if (banner.subtitle.length > 180) {
            issues += ValidationIssue("$prefix.subtitle", "INVALID_LENGTH", "Subtitle must be <= 180 chars.")
        }
        if (banner.ctaLabel.length > 30) {
            issues += ValidationIssue("$prefix.ctaLabel", "INVALID_LENGTH", "CTA label must be <= 30 chars.")
        }
        if (!isValidOptionalHttpsUrl(banner.imageUrl)) {
            issues += ValidationIssue("$prefix.imageUrl", "INVALID_URL", "Banner image URL must be empty or a valid HTTPS URL (<= 500 chars).")
        }
        if (!isValidHexColor(banner.backgroundHex)) {
            issues += ValidationIssue("$prefix.backgroundHex", "INVALID_HEX", "Banner background must be a valid #RRGGBB hex color.")
        }
        if (!isValidHexColor(banner.textHex)) {
            issues += ValidationIssue("$prefix.textHex", "INVALID_HEX", "Banner text color must be a valid #RRGGBB hex color.")
        }
        if (isValidHexColor(banner.backgroundHex) && isValidHexColor(banner.textHex)) {
            if (banner.backgroundHex.equals(banner.textHex, ignoreCase = true)) {
                issues += ValidationIssue("$prefix.textHex", "IDENTICAL_BG_TEXT", "Banner text color cannot match background color.")
            } else {
                val ratio = contrastRatio(banner.backgroundHex, banner.textHex) ?: 0.0
                if (ratio < RemoteConfigConstants.MIN_PRIMARY_CONTRAST_RATIO) {
                    issues += ValidationIssue(
                        "$prefix.textHex",
                        "LOW_CONTRAST",
                        "Banner text contrast (${formatRatio(ratio)}:1) must be at least 4.5:1."
                    )
                }
            }
        }
        return issues
    }

    fun validateFeatureFlags(flags: RemoteFeatureFlagsConfig): List<ValidationIssue> {
        val issues = mutableListOf<ValidationIssue>()
        if (flags.maintenanceBannerText.length > 180) {
            issues += ValidationIssue("featureFlags.maintenanceBannerText", "INVALID_LENGTH", "Maintenance text must be <= 180 chars.")
        }
        if (flags.maintenanceBannerEnabled && flags.maintenanceBannerText.trim().length < 4) {
            issues += ValidationIssue(
                "featureFlags.maintenanceBannerText",
                "REQUIRED_WHEN_ENABLED",
                "Enabled maintenance banner requires text of at least 4 characters."
            )
        }
        return issues
    }

    fun validateHomepageSections(sections: List<HomepageSectionKey>): List<ValidationIssue> {
        val issues = mutableListOf<ValidationIssue>()
        if (sections.size !in RemoteConfigConstants.MIN_HOMEPAGE_SECTIONS..RemoteConfigConstants.MAX_HOMEPAGE_SECTIONS) {
            issues += ValidationIssue(
                "homepageSections",
                "INVALID_SIZE",
                "Homepage sections must contain 1..6 items."
            )
        }
        if (sections.toSet().size != sections.size) {
            issues += ValidationIssue(
                "homepageSections",
                "DUPLICATE_SECTION",
                "Homepage sections cannot contain duplicate entries."
            )
        }
        return issues
    }

    fun validateCoreConfig(core: CoreStorefrontConfig): ConfigValidationResult {
        val issues = mutableListOf<ValidationIssue>()
        if (core.schemaVersion != RemoteConfigConstants.SUPPORTED_SCHEMA_VERSION) {
            issues += ValidationIssue(
                "schemaVersion",
                "UNSUPPORTED_SCHEMA",
                "Unsupported schemaVersion ${core.schemaVersion}; expected ${RemoteConfigConstants.SUPPORTED_SCHEMA_VERSION}."
            )
        }
        issues += validateTheme(core.theme)
        issues += validateHero(core.hero)
        issues += validatePromoBanner(core.promoBanner)
        issues += validateFeatureFlags(core.featureFlags)
        issues += validateHomepageSections(core.homepageSections)
        return ConfigValidationResult(issues)
    }

    fun validatePublishedConfig(config: PublishedStorefrontConfig): ConfigValidationResult {
        val issues = validateCoreConfig(config.core).issues.toMutableList()
        if (config.version !in RemoteConfigConstants.MIN_PUBLISHED_VERSION..RemoteConfigConstants.MAX_PUBLISHED_VERSION) {
            issues += ValidationIssue("version", "INVALID_VERSION", "Version must be between 1 and 1,000,000.")
        }
        when (config.actionType) {
            ConfigPublishAction.PUBLISH -> {
                if (config.rolledBackFromVersion != null) {
                    issues += ValidationIssue("rolledBackFromVersion", "UNEXPECTED_ROLLBACK_REF", "PUBLISH action must not specify rolledBackFromVersion.")
                }
            }
            ConfigPublishAction.ROLLBACK -> {
                val target = config.rolledBackFromVersion
                if (target == null || target < 1 || target >= config.version) {
                    issues += ValidationIssue("rolledBackFromVersion", "INVALID_ROLLBACK_REF", "ROLLBACK requires rolledBackFromVersion in 1..${config.version - 1}.")
                }
            }
        }
        if (config.changeSummary.trim().length !in 2..200) {
            issues += ValidationIssue("changeSummary", "INVALID_LENGTH", "changeSummary must be 2..200 characters.")
        }
        if (config.publishedByUid.isBlank() || config.publishedByUid.length > 128) {
            issues += ValidationIssue("publishedByUid", "INVALID_UID", "publishedByUid must be 1..128 characters.")
        }
        if (config.publishedByEmail.trim().length !in 3..160) {
            issues += ValidationIssue("publishedByEmail", "INVALID_EMAIL", "publishedByEmail must be 3..160 characters.")
        }
        if (config.publishedAtEpochMs <= 0L || config.createdAtEpochMs <= 0L || config.updatedAtEpochMs <= 0L) {
            issues += ValidationIssue("timestamps", "INVALID_TIMESTAMP", "Published config timestamps must be positive.")
        }
        return ConfigValidationResult(issues)
    }

    fun validateDraftConfig(draft: DraftStorefrontConfig): ConfigValidationResult {
        val issues = validateCoreConfig(draft.core).issues.toMutableList()
        if (draft.baseVersion !in 0..RemoteConfigConstants.MAX_PUBLISHED_VERSION) {
            issues += ValidationIssue("baseVersion", "INVALID_VERSION", "baseVersion must be 0..1,000,000.")
        }
        if (draft.draftNote.length > 200) {
            issues += ValidationIssue("draftNote", "INVALID_LENGTH", "draftNote must be <= 200 characters.")
        }
        if (draft.updatedByUid.isBlank() || draft.updatedByUid.length > 128) {
            issues += ValidationIssue("updatedByUid", "INVALID_UID", "updatedByUid must be 1..128 characters.")
        }
        if (draft.updatedByEmail.trim().length !in 3..160) {
            issues += ValidationIssue("updatedByEmail", "INVALID_EMAIL", "updatedByEmail must be 3..160 characters.")
        }
        return ConfigValidationResult(issues)
    }

    fun validateCampaign(campaign: StorefrontCampaign): ConfigValidationResult {
        val issues = mutableListOf<ValidationIssue>()
        if (campaign.id.isNotEmpty() && !isValidDocId(campaign.id)) {
            issues += ValidationIssue("id", "INVALID_ID", "Campaign ID must match [a-zA-Z0-9_-]{1,128}.")
        }
        if (campaign.name.trim().length !in 2..80) {
            issues += ValidationIssue("name", "INVALID_LENGTH", "Campaign name must be 2..80 characters.")
        }
        if (campaign.priority !in RemoteConfigConstants.MIN_CAMPAIGN_PRIORITY..RemoteConfigConstants.MAX_CAMPAIGN_PRIORITY) {
            issues += ValidationIssue("priority", "INVALID_PRIORITY", "Campaign priority must be 1..100.")
        }
        if (campaign.startAtEpochMs < RemoteConfigConstants.MIN_CAMPAIGN_EPOCH_MS ||
            campaign.startAtEpochMs > RemoteConfigConstants.MAX_CAMPAIGN_EPOCH_MS
        ) {
            issues += ValidationIssue("startAt", "OUT_OF_RANGE", "Campaign startAt is outside valid 2024..2035 range.")
        }
        if (campaign.endAtEpochMs < RemoteConfigConstants.MIN_CAMPAIGN_EPOCH_MS ||
            campaign.endAtEpochMs > RemoteConfigConstants.MAX_CAMPAIGN_EPOCH_MS
        ) {
            issues += ValidationIssue("endAt", "OUT_OF_RANGE", "Campaign endAt is outside valid 2024..2035 range.")
        }
        if (campaign.endAtEpochMs <= campaign.startAtEpochMs) {
            issues += ValidationIssue("endAt", "INVALID_DATE_RANGE", "Campaign endAt must be strictly after startAt.")
        }

        issues += validatePromoBanner(campaign.toPromoBannerConfig(), prefix = "campaignBanner")

        if (campaign.applyThemeOverride) {
            val overrideTheme = campaign.themeOverride
            if (overrideTheme == null) {
                issues += ValidationIssue("themeOverride", "REQUIRED_WHEN_ENABLED", "themeOverride is required when applyThemeOverride is true.")
            } else {
                issues += validateTheme(overrideTheme, prefix = "themeOverride")
            }
        } else if (campaign.themeOverride != null) {
            issues += ValidationIssue("themeOverride", "UNEXPECTED_OVERRIDE", "themeOverride must be null when applyThemeOverride is false.")
        }

        if (campaign.updatedByUid.isBlank() || campaign.updatedByUid.length > 128) {
            issues += ValidationIssue("updatedByUid", "INVALID_UID", "updatedByUid must be 1..128 characters.")
        }
        return ConfigValidationResult(issues)
    }

    /**
     * Normalizes whitespace and hex casing without weakening strict validation semantics.
     */
    fun sanitizeCoreConfig(core: CoreStorefrontConfig): CoreStorefrontConfig = core.copy(
        theme = core.theme.copy(
            primaryHex = normalizeHexColor(core.theme.primaryHex.trim()),
            secondaryHex = normalizeHexColor(core.theme.secondaryHex.trim()),
            backgroundHex = normalizeHexColor(core.theme.backgroundHex.trim()),
            surfaceHex = normalizeHexColor(core.theme.surfaceHex.trim()),
            textPrimaryHex = normalizeHexColor(core.theme.textPrimaryHex.trim()),
            textSecondaryHex = normalizeHexColor(core.theme.textSecondaryHex.trim()),
            accentHex = normalizeHexColor(core.theme.accentHex.trim())
        ),
        hero = core.hero.copy(
            badgeText = core.hero.badgeText.trim(),
            headline = core.hero.headline.trim(),
            subtitle = core.hero.subtitle.trim(),
            primaryCtaLabel = core.hero.primaryCtaLabel.trim(),
            secondaryCtaLabel = core.hero.secondaryCtaLabel.trim(),
            supportTitle = core.hero.supportTitle.trim(),
            supportSubtitle = core.hero.supportSubtitle.trim()
        ),
        promoBanner = core.promoBanner.copy(
            eyebrow = core.promoBanner.eyebrow.trim(),
            title = core.promoBanner.title.trim(),
            subtitle = core.promoBanner.subtitle.trim(),
            ctaLabel = core.promoBanner.ctaLabel.trim(),
            imageUrl = core.promoBanner.imageUrl.trim(),
            backgroundHex = normalizeHexColor(core.promoBanner.backgroundHex.trim()),
            textHex = normalizeHexColor(core.promoBanner.textHex.trim())
        ),
        featureFlags = core.featureFlags.copy(
            maintenanceBannerText = core.featureFlags.maintenanceBannerText.trim()
        ),
        homepageSections = core.homepageSections.distinct()
    )

    private fun formatRatio(ratio: Double): String {
        val rounded = (ratio * 100.0).toInt() / 100.0
        return rounded.toString()
    }
}
