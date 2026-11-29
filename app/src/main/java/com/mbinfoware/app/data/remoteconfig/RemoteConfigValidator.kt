package com.mbinfoware.app.data.remoteconfig

import java.net.InetAddress
import java.net.URI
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
 * plus client-side WCAG 2.1 readability contrast guardrails and SSRF-resistant HTTPS URL validation.
 */
object RemoteConfigValidator {
    private val HEX_COLOR_REGEX = Regex("^#[0-9A-Fa-f]{6}$")
    private val HTTPS_URL_REGEX = Regex("^https://[A-Za-z0-9\\-._~:/?#\\[\\]@!$&()*+,;=%]+$")
    private val DOC_ID_REGEX = Regex("^[a-zA-Z0-9_\\-]{1,128}$")
    private val DNS_LABEL_REGEX = Regex("^[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?$")
    private val TLD_LABEL_REGEX = Regex("^(?:[a-z]{2,63}|xn--[a-z0-9-]{1,59})$")
    private val DIGITS_ONLY_REGEX = Regex("^[0-9]{1,5}$")

    private val BLOCKED_EXACT_HOSTS = setOf(
        "localhost",
        "metadata",
        "metadata.google.internal",
        "ip6-localhost",
        "ip6-loopback",
        "broadcasthost"
    )

    private val BLOCKED_HOST_SUFFIXES = listOf(
        ".localhost",
        ".local",
        ".internal",
        ".localdomain",
        ".home.arpa",
        ".lan",
        ".corp",
        ".intranet",
        ".arpa"
    )

    fun isValidDocId(id: String): Boolean = DOC_ID_REGEX.matches(id)

    fun isValidHexColor(hex: String): Boolean =
        hex.length == 7 && HEX_COLOR_REGEX.matches(hex)

    fun normalizeHexColor(hex: String): String =
        if (isValidHexColor(hex)) hex.uppercase() else hex

    /**
     * Validates an optional HTTPS image URL for Coil remote banner loading.
     *
     * Allows empty string `""` (no remote image) or a strictly well-formed `https://` URL
     * with a public DNS hostname. Rejects:
     * - Non-HTTPS schemes (`http://`, `file://`, `javascript:`, `data:`, etc.)
     * - Embedded credentials (`user:pass@host`)
     * - Raw IPv4 / IPv6 literals (dotted decimal, octal, hex, integer, bracketed IPv6)
     * - Loopback, link-local, metadata, and private/internal hostnames (`localhost`, `*.local`, `*.internal`)
     * - Malformed ports, consecutive dots, backslashes, or whitespace/control characters
     */
    fun isValidOptionalHttpsUrl(url: String): Boolean {
        if (url.isEmpty()) return true
        if (url.length !in RemoteConfigConstants.MIN_BANNER_URL_LENGTH..RemoteConfigConstants.MAX_BANNER_URL_LENGTH) {
            return false
        }
        if (url.contains('\\') || url.any { it.isWhitespace() || it.code < 0x20 || it.code == 0x7F }) {
            return false
        }
        if (!HTTPS_URL_REGEX.matches(url)) return false

        val withoutScheme = url.removePrefix("https://")
        val authority = withoutScheme.substringBefore('/').substringBefore('?').substringBefore('#')
        if (authority.isBlank() || authority.contains('@') || authority.contains('[') || authority.contains(']')) {
            return false
        }

        val colonIndex = authority.indexOf(':')
        val host: String
        if (colonIndex >= 0) {
            // Multiple colons indicate raw IPv6 or malformed authority
            if (authority.indexOf(':', colonIndex + 1) >= 0) return false
            host = authority.substring(0, colonIndex)
            val portStr = authority.substring(colonIndex + 1)
            if (!DIGITS_ONLY_REGEX.matches(portStr)) return false
            val port = portStr.toIntOrNull() ?: return false
            if (port !in 1..65535) return false
        } else {
            host = authority
        }

        if (!isAllowedRemoteHost(host)) return false

        // Cross-check with java.net.URI to ensure parser agreement and reject subtle authority tricks
        return try {
            val uri = URI(url)
            uri.scheme == "https" &&
                uri.userInfo == null &&
                uri.host != null &&
                uri.host.equals(host, ignoreCase = true)
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Validates that [rawHost] is a syntactically valid public DNS hostname (not an IP literal,
     * loopback name, or private/internal domain suffix).
     */
    fun isAllowedRemoteHost(rawHost: String): Boolean {
        val host = rawHost.lowercase()
        if (host.length !in 4..253) return false
        if (host.startsWith('.') || host.endsWith('.') || host.contains("..")) return false
        if (host in BLOCKED_EXACT_HOSTS) return false
        if (BLOCKED_HOST_SUFFIXES.any { host.endsWith(it) }) return false

        val labels = host.split('.')
        if (labels.size < 2) return false
        for (label in labels) {
            if (!DNS_LABEL_REGEX.matches(label)) return false
        }
        // TLD must be alphabetic (or punycode xn--...), rejecting all numeric/octal/hex IPv4 literals
        val tld = labels.last()
        return TLD_LABEL_REGEX.matches(tld)
    }

    /**
     * Validates that a resolved [InetAddress] is a globally routable public unicast IP address.
     * Rejects loopback, RFC 1918 private, link-local / cloud metadata (`169.254.169.254`),
     * CGNAT (`100.64.0.0/10`), multicast, reserved/broadcast, IPv6 ULA (`fc00::/7`),
     * IPv4-mapped IPv6 (`::ffff:a.b.c.d`), IPv4-compatible IPv6, NAT64, 6to4, and Teredo addresses.
     */
    fun isAllowedRemoteIpAddress(address: InetAddress): Boolean {
        if (address.isAnyLocalAddress ||
            address.isLoopbackAddress ||
            address.isLinkLocalAddress ||
            address.isSiteLocalAddress ||
            address.isMulticastAddress
        ) {
            return false
        }

        val bytes = address.address
        return when (bytes.size) {
            4 -> isPublicUnicastIpv4(
                bytes[0].toInt() and 0xFF,
                bytes[1].toInt() and 0xFF,
                bytes[2].toInt() and 0xFF,
                bytes[3].toInt() and 0xFF
            )
            16 -> isPublicUnicastIpv6(bytes)
            else -> false
        }
    }

    private fun isPublicUnicastIpv4(b0: Int, b1: Int, b2: Int, b3: Int): Boolean {
        // 0.0.0.0/8 ("This network")
        if (b0 == 0) return false
        // 10.0.0.0/8 (RFC 1918 private)
        if (b0 == 10) return false
        // 100.64.0.0/10 (RFC 6598 Shared Address Space / CGNAT)
        if (b0 == 100 && (b1 and 0xC0) == 64) return false
        // 127.0.0.0/8 (Loopback)
        if (b0 == 127) return false
        // 169.254.0.0/16 (Link-local & cloud metadata 169.254.169.254)
        if (b0 == 169 && b1 == 254) return false
        // 172.16.0.0/12 (RFC 1918 private)
        if (b0 == 172 && b1 in 16..31) return false
        // 192.0.0.0/24 (IETF protocol assignments)
        if (b0 == 192 && b1 == 0 && b2 == 0) return false
        // 192.0.2.0/24 (TEST-NET-1)
        if (b0 == 192 && b1 == 0 && b2 == 2) return false
        // 192.88.99.0/24 (6to4 relay anycast)
        if (b0 == 192 && b1 == 88 && b2 == 99) return false
        // 192.168.0.0/16 (RFC 1918 private)
        if (b0 == 192 && b1 == 168) return false
        // 198.18.0.0/15 (Benchmarking)
        if (b0 == 198 && (b1 == 18 || b1 == 19)) return false
        // 198.51.100.0/24 (TEST-NET-2)
        if (b0 == 198 && b1 == 51 && b2 == 100) return false
        // 203.0.113.0/24 (TEST-NET-3)
        if (b0 == 203 && b1 == 0 && b2 == 113) return false
        // 224.0.0.0/4 (Multicast) and 240.0.0.0/4 (Reserved & 255.255.255.255 broadcast)
        if (b0 >= 224) return false
        @Suppress("UNUSED_EXPRESSION")
        b3
        return true
    }

    private fun isPublicUnicastIpv6(bytes: ByteArray): Boolean {
        val b = IntArray(16) { bytes[it].toInt() and 0xFF }

        // Unspecified (::) and Loopback (::1)
        val first15Zero = (0 until 15).all { b[it] == 0 }
        if (first15Zero && (b[15] == 0 || b[15] == 1)) return false

        // IPv4-mapped IPv6 (::ffff:a.b.c.d)
        val isIpv4Mapped = (0 until 10).all { b[it] == 0 } && b[10] == 0xFF && b[11] == 0xFF
        if (isIpv4Mapped) {
            return isPublicUnicastIpv4(b[12], b[13], b[14], b[15])
        }

        // IPv4-compatible IPv6 (::a.b.c.d)
        val isIpv4Compat = (0 until 12).all { b[it] == 0 }
        if (isIpv4Compat) {
            return isPublicUnicastIpv4(b[12], b[13], b[14], b[15])
        }

        // NAT64 well-known prefix (64:ff9b::/96)
        val isNat64 = b[0] == 0x00 && b[1] == 0x64 && b[2] == 0xFF && b[3] == 0x9B &&
            (4 until 12).all { b[it] == 0 }
        if (isNat64) {
            return isPublicUnicastIpv4(b[12], b[13], b[14], b[15])
        }

        // 6to4 (2002::/16) embeds IPv4 in bytes 2..5
        if (b[0] == 0x20 && b[1] == 0x02) {
            return isPublicUnicastIpv4(b[2], b[3], b[4], b[5])
        }

        // Teredo (2001:0000::/32) — disallow tunneling bypasses
        if (b[0] == 0x20 && b[1] == 0x01 && b[2] == 0x00 && b[3] == 0x00) return false

        // Unique Local Address (fc00::/7)
        if ((b[0] and 0xFE) == 0xFC) return false

        // Link-local (fe80::/10) and deprecated site-local (fec0::/10)
        if (b[0] == 0xFE && (b[1] and 0xC0) == 0x80) return false
        if (b[0] == 0xFE && (b[1] and 0xC0) == 0xC0) return false

        // Multicast (ff00::/8)
        if (b[0] == 0xFF) return false

        // Documentation (2001:db8::/32)
        if (b[0] == 0x20 && b[1] == 0x01 && b[2] == 0x0D && b[3] == 0xB8) return false

        // Discard-only prefix (0100::/64)
        if (b[0] == 0x01 && b[1] == 0x00 && (2 until 8).all { b[it] == 0 }) return false

        return true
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

        // WCAG 2.1 official sRGB linearization threshold: 0.04045
        fun linearize(channel: Int): Double {
            val srgb = channel / 255.0
            return if (srgb <= 0.04045) {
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
        val bgSecondaryContrast = contrastRatio(theme.backgroundHex, theme.textSecondaryHex) ?: 0.0
        if (bgSecondaryContrast < RemoteConfigConstants.MIN_SECONDARY_CONTRAST_RATIO) {
            issues += ValidationIssue(
                "$prefix.textSecondaryHex",
                "LOW_CONTRAST",
                "Background/textSecondary contrast (${formatRatio(bgSecondaryContrast)}:1) must be at least 3.0:1."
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
        val primarySurfaceContrast = contrastRatio(theme.primaryHex, theme.surfaceHex) ?: 0.0
        if (primarySurfaceContrast < RemoteConfigConstants.MIN_SECONDARY_CONTRAST_RATIO) {
            issues += ValidationIssue(
                "$prefix.primaryHex",
                "LOW_CONTRAST",
                "Primary/surface contrast (${formatRatio(primarySurfaceContrast)}:1) must be at least 3.0:1."
            )
        }
        return issues
    }

    fun validateHero(hero: RemoteHeroConfig): List<ValidationIssue> {
        val issues = mutableListOf<ValidationIssue>()
        fun checkLen(field: String, value: String, minLen: Int, maxLen: Int) {
            if (value.length > maxLen || value.trim().length < minLen) {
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
        if (banner.enabled && banner.title.trim().length < 2) {
            issues += ValidationIssue("$prefix.title", "REQUIRED_WHEN_ENABLED", "Enabled promo banner requires a title of at least 2 characters.")
        }
        if (banner.subtitle.length > 180) {
            issues += ValidationIssue("$prefix.subtitle", "INVALID_LENGTH", "Subtitle must be <= 180 chars.")
        }
        if (banner.ctaLabel.length > 30) {
            issues += ValidationIssue("$prefix.ctaLabel", "INVALID_LENGTH", "CTA label must be <= 30 chars.")
        }
        if (!isValidOptionalHttpsUrl(banner.imageUrl)) {
            issues += ValidationIssue("$prefix.imageUrl", "INVALID_URL", "Banner image URL must be empty or a valid public HTTPS URL (<= 500 chars).")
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
        if (config.changeSummary.length > 200 || config.changeSummary.trim().length < 2) {
            issues += ValidationIssue("changeSummary", "INVALID_LENGTH", "changeSummary must be 2..200 characters.")
        }
        if (config.publishedByUid.isBlank() || config.publishedByUid.length > 128) {
            issues += ValidationIssue("publishedByUid", "INVALID_UID", "publishedByUid must be 1..128 characters.")
        }
        if (config.publishedByEmail.length > 160 || config.publishedByEmail.trim().length < 3) {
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
        if (draft.updatedByEmail.length > 160 || draft.updatedByEmail.trim().length < 3) {
            issues += ValidationIssue("updatedByEmail", "INVALID_EMAIL", "updatedByEmail must be 3..160 characters.")
        }
        return ConfigValidationResult(issues)
    }

    fun validateCampaign(campaign: StorefrontCampaign): ConfigValidationResult {
        val issues = mutableListOf<ValidationIssue>()
        if (!isValidDocId(campaign.id)) {
            issues += ValidationIssue("id", "INVALID_ID", "Campaign ID is required and must match [a-zA-Z0-9_-]{1,128}.")
        }
        if (campaign.name.length > 80 || campaign.name.trim().length < 2) {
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
