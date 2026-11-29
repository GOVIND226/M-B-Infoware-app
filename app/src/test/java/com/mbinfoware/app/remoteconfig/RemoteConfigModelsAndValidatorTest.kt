package com.mbinfoware.app.remoteconfig

import com.mbinfoware.app.data.remoteconfig.BannerActionRoute
import com.mbinfoware.app.data.remoteconfig.CampaignStatus
import com.mbinfoware.app.data.remoteconfig.ConfigPublishAction
import com.mbinfoware.app.data.remoteconfig.CoreStorefrontConfig
import com.mbinfoware.app.data.remoteconfig.DefaultStorefrontConfigs
import com.mbinfoware.app.data.remoteconfig.DraftStorefrontConfig
import com.mbinfoware.app.data.remoteconfig.HomepageSectionKey
import com.mbinfoware.app.data.remoteconfig.RemoteConfigConstants
import com.mbinfoware.app.data.remoteconfig.RemoteConfigValidator
import com.mbinfoware.app.data.remoteconfig.RemoteFeatureFlagsConfig
import com.mbinfoware.app.data.remoteconfig.RemoteHeroConfig
import com.mbinfoware.app.data.remoteconfig.RemotePromoBannerConfig
import com.mbinfoware.app.data.remoteconfig.RemoteThemeConfig
import com.mbinfoware.app.data.remoteconfig.StorefrontCampaign
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetAddress

class RemoteConfigModelsAndValidatorTest {

    private val validStartMs = 1767225600000L // 2026-01-01T00:00:00Z
    private val validEndMs = 1769904000000L   // 2026-02-01T00:00:00Z

    @Test
    fun bundledDefaultPublishedConfig_passesAllValidationRules() {
        val result = RemoteConfigValidator.validatePublishedConfig(DefaultStorefrontConfigs.BUNDLED_PUBLISHED)
        assertTrue("Expected bundled default to be valid, issues=${result.issues}", result.valid)
    }

    @Test
    fun wireEnums_resolveKnownValuesAndRejectUnknownValues() {
        assertEquals(BannerActionRoute.SHOP_PRINTERS, BannerActionRoute.fromWireValueOrNull("SHOP_PRINTERS"))
        assertNull(BannerActionRoute.fromWireValueOrNull("INVALID_ROUTE"))
        assertEquals(BannerActionRoute.NONE, BannerActionRoute.fromWireValueOrDefault("INVALID_ROUTE"))

        assertEquals(HomepageSectionKey.FEATURED_PRODUCTS, HomepageSectionKey.fromWireValueOrNull("FEATURED_PRODUCTS"))
        assertNull(HomepageSectionKey.fromWireValueOrNull("UNKNOWN_SECTION"))

        assertEquals(ConfigPublishAction.ROLLBACK, ConfigPublishAction.fromWireValueOrNull("ROLLBACK"))
        assertNull(ConfigPublishAction.fromWireValueOrNull("FORCE_PUSH"))

        assertEquals(CampaignStatus.PUBLISHED, CampaignStatus.fromWireValueOrNull("PUBLISHED"))
        assertNull(CampaignStatus.fromWireValueOrNull("LIVE"))
    }

    @Test
    fun themeValidation_rejectsMalformedHexColors() {
        val badHexes = listOf("#FFF", "2563EB", "#GGGGGG", "#FF2563EB", "", "#12345")
        for (bad in badHexes) {
            val issues = RemoteConfigValidator.validateTheme(RemoteThemeConfig(primaryHex = bad))
            assertTrue("Expected '$bad' to fail hex validation", issues.any { it.code == "INVALID_HEX" })
        }
    }

    @Test
    fun themeValidation_enforcesWcag21ContrastIncludingBgSecondaryAndPrimarySurface() {
        val identical = RemoteThemeConfig(backgroundHex = "#FFFFFF", textPrimaryHex = "#FFFFFF")
        assertTrue(RemoteConfigValidator.validateTheme(identical).any { it.code == "IDENTICAL_BG_TEXT" })

        val lowPrimaryContrast = RemoteThemeConfig(
            backgroundHex = "#FFFFFF",
            surfaceHex = "#FFFFFF",
            textPrimaryHex = "#94A3B8", // ~2.54:1 on white (< 4.5:1)
            textSecondaryHex = "#475569"
        )
        assertTrue(RemoteConfigValidator.validateTheme(lowPrimaryContrast).any { it.code == "LOW_CONTRAST" })

        val lowSurfaceSecondaryContrast = RemoteThemeConfig(
            surfaceHex = "#FFFFFF",
            textPrimaryHex = "#0F172A",
            textSecondaryHex = "#CBD5E1" // ~1.48:1 on white (< 3.0:1)
        )
        assertTrue(RemoteConfigValidator.validateTheme(lowSurfaceSecondaryContrast).any { it.code == "LOW_CONTRAST" })

        // Background / textSecondary < 3.0:1 (even when surface/textSecondary is fine)
        val lowBgSecondaryContrast = RemoteThemeConfig(
            primaryHex = "#2563EB",
            backgroundHex = "#334155", // dark slate background
            surfaceHex = "#FFFFFF",
            textPrimaryHex = "#0F172A",
            textSecondaryHex = "#475569" // low contrast on #334155
        )
        assertTrue(
            RemoteConfigValidator.validateTheme(lowBgSecondaryContrast)
                .any { it.field == "theme.textSecondaryHex" && it.code == "LOW_CONTRAST" }
        )

        // Primary / surface < 3.0:1 (invisible primary buttons on white surface)
        val lowPrimarySurfaceContrast = RemoteThemeConfig(
            primaryHex = "#E2E8F0", // ~1.25:1 on #FFFFFF (< 3.0:1)
            backgroundHex = "#F6F8FC",
            surfaceHex = "#FFFFFF",
            textPrimaryHex = "#0F172A",
            textSecondaryHex = "#475569"
        )
        assertTrue(
            RemoteConfigValidator.validateTheme(lowPrimarySurfaceContrast)
                .any { it.field == "theme.primaryHex" && it.code == "LOW_CONTRAST" }
        )

        // WCAG 2.1 exact white/black contrast = 21.0:1 and mid-tone #0A0A0A threshold check (10/255 = 0.03921 <= 0.04045)
        assertEquals(21.0, RemoteConfigValidator.contrastRatio("#FFFFFF", "#000000")!!, 0.001)
        val ratioAtThreshold = RemoteConfigValidator.contrastRatio("#0A0A0A", "#FFFFFF")!!
        // With WCAG 2.1 0.04045: linear(10/255) = 10/255/12.92 = 0.00303527 -> (1.05)/(0.05303527) = 19.7981
        assertEquals(19.798, ratioAtThreshold, 0.01)

        val darkAccessibleTheme = RemoteThemeConfig(
            primaryHex = "#60A5FA",
            secondaryHex = "#4ADE80",
            backgroundHex = "#0F172A",
            surfaceHex = "#1E293B",
            textPrimaryHex = "#F8FAFC",
            textSecondaryHex = "#CBD5E1",
            accentHex = "#38BDF8"
        )
        assertTrue(RemoteConfigValidator.validateTheme(darkAccessibleTheme).isEmpty())
    }

    @Test
    fun promoBannerValidation_rejectsPrivateLoopbackIpLiteralsInternalHostsAndBadPorts() {
        assertTrue(RemoteConfigValidator.isValidOptionalHttpsUrl(""))
        assertTrue(RemoteConfigValidator.isValidOptionalHttpsUrl("https://cdn.mbinfoware.in/banners/diwali-2026.webp"))
        assertTrue(RemoteConfigValidator.isValidOptionalHttpsUrl("https://cdn.mbinfoware.in:443/banners/diwali.webp"))

        val badUrls = listOf(
            "http://cdn.mbinfoware.in/banner.png",
            "javascript:alert(1)",
            "file:///etc/passwd",
            "https://user:pass@cdn.mbinfoware.in/banner.png",
            "https://localhost/banner.png",
            "https://sub.localhost/banner.png",
            "https://printer.local/banner.png",
            "https://service.internal/banner.png",
            "https://metadata.google.internal/computeMetadata/v1/",
            "https://127.0.0.1/banner.png",
            "https://127.0.0.1:8443/banner.png",
            "https://10.0.0.1/banner.png",
            "https://172.16.0.1/banner.png",
            "https://192.168.1.1/banner.png",
            "https://169.254.169.254/latest/meta-data/",
            "https://[::1]/banner.png",
            "https://[::ffff:127.0.0.1]/banner.png",
            "https://0177.0.0.1/banner.png",
            "https://0x7f.0x0.0x0.0x1/banner.png",
            "https://2130706433/banner.png",
            "https://cdn..mbinfoware.in/banner.png",
            "https://cdn.mbinfoware.in:0/banner.png",
            "https://cdn.mbinfoware.in:99999/banner.png",
            "https://cdn.mbinfoware.in:abc/banner.png",
            "https://cdn.mbinfoware.in/banner with spaces.png",
            "https://cdn.mbinfoware.in\\evil.png",
            "https://cdn.mbinfoware.in/" + "a".repeat(500)
        )
        for (url in badUrls) {
            assertFalse("Expected URL '$url' to be rejected", RemoteConfigValidator.isValidOptionalHttpsUrl(url))
        }

        val enabledNoTitle = RemotePromoBannerConfig(enabled = true, title = " ")
        assertTrue(RemoteConfigValidator.validatePromoBanner(enabledNoTitle).any { it.code == "REQUIRED_WHEN_ENABLED" })

        val lowContrastBanner = RemotePromoBannerConfig(
            enabled = true,
            title = "Festive Printer Sale",
            backgroundHex = "#E2E8F0",
            textHex = "#FFFFFF"
        )
        assertTrue(RemoteConfigValidator.validatePromoBanner(lowContrastBanner).any { it.code == "LOW_CONTRAST" })
    }

    @Test
    fun ipAddressValidator_blocksAllNonPublicIpv4AndIpv6RangesAndAllowsPublicIps() {
        val blockedIps = listOf(
            "0.0.0.0",
            "10.0.0.1",
            "100.64.0.1",
            "127.0.0.1",
            "169.254.169.254",
            "172.16.0.1",
            "172.31.255.254",
            "192.168.1.10",
            "192.0.2.1",
            "198.18.0.1",
            "224.0.0.1",
            "255.255.255.255",
            "::1",
            "::",
            "fc00::1",
            "fd12:3456::1",
            "fe80::1",
            "ff02::1",
            "2001:db8::1",
            "64:ff9b::127.0.0.1",
            "64:ff9b::169.254.169.254"
        )
        for (ip in blockedIps) {
            val addr = InetAddress.getByName(ip)
            assertFalse("Expected IP '$ip' to be blocked", RemoteConfigValidator.isAllowedRemoteIpAddress(addr))
        }

        // IPv4-mapped IPv6 raw 16-byte addresses (::ffff:127.0.0.1 and ::ffff:169.254.169.254)
        val ipv4MappedLoopback = InetAddress.getByAddress(
            byteArrayOf(0, 0, 0, 0, 0, 0, 0, 0, 0, 0, -1, -1, 127, 0, 0, 1)
        )
        assertFalse(RemoteConfigValidator.isAllowedRemoteIpAddress(ipv4MappedLoopback))

        val ipv4MappedMetadata = InetAddress.getByAddress(
            byteArrayOf(0, 0, 0, 0, 0, 0, 0, 0, 0, 0, -1, -1, 169.toByte(), 254.toByte(), 169.toByte(), 254.toByte())
        )
        assertFalse(RemoteConfigValidator.isAllowedRemoteIpAddress(ipv4MappedMetadata))

        // Public routable IPv4 & IPv6 should pass
        assertTrue(RemoteConfigValidator.isAllowedRemoteIpAddress(InetAddress.getByName("142.250.185.78")))
        assertTrue(RemoteConfigValidator.isAllowedRemoteIpAddress(InetAddress.getByName("1.1.1.1")))
        assertTrue(RemoteConfigValidator.isAllowedRemoteIpAddress(InetAddress.getByName("2607:f8b0:4005:80b::200e")))
    }

    @Test
    fun heroFeatureFlagsAndSectionsValidation_rejectsInvalidBoundsRawMaxLengthAndDuplicates() {
        val blankHero = RemoteHeroConfig(headline = "   ")
        assertTrue(RemoteConfigValidator.validateHero(blankHero).any { it.field == "hero.headline" })

        // Raw length > 90 even if trimmed length <= 90 must fail (parity with firestore.rules)
        val paddedOversizedHero = RemoteHeroConfig(headline = " ".repeat(85) + "Valid" + " ".repeat(10))
        assertTrue(RemoteConfigValidator.validateHero(paddedOversizedHero).any { it.field == "hero.headline" && it.code == "INVALID_LENGTH" })

        val badMaintenance = RemoteFeatureFlagsConfig(maintenanceBannerEnabled = true, maintenanceBannerText = "Hi")
        assertTrue(RemoteConfigValidator.validateFeatureFlags(badMaintenance).any { it.code == "REQUIRED_WHEN_ENABLED" })

        assertTrue(RemoteConfigValidator.validateHomepageSections(emptyList()).any { it.code == "INVALID_SIZE" })
        val duplicated = listOf(HomepageSectionKey.WELCOME_HERO, HomepageSectionKey.WELCOME_HERO)
        assertTrue(RemoteConfigValidator.validateHomepageSections(duplicated).any { it.code == "DUPLICATE_SECTION" })
    }

    @Test
    fun publishedConfigValidation_enforcesSchemaVersionRollbackInvariantsAndRawMaxLengths() {
        val unsupportedSchema = DefaultStorefrontConfigs.BUNDLED_PUBLISHED.copy(
            core = DefaultStorefrontConfigs.BUNDLED_CORE.copy(schemaVersion = 99)
        )
        assertTrue(
            RemoteConfigValidator.validatePublishedConfig(unsupportedSchema).issues.any { it.code == "UNSUPPORTED_SCHEMA" }
        )

        val paddedOversizedSummary = DefaultStorefrontConfigs.BUNDLED_PUBLISHED.copy(
            changeSummary = " ".repeat(190) + "Update" + " ".repeat(20)
        )
        assertTrue(
            RemoteConfigValidator.validatePublishedConfig(paddedOversizedSummary).issues
                .any { it.field == "changeSummary" && it.code == "INVALID_LENGTH" }
        )

        val publishWithRollbackRef = DefaultStorefrontConfigs.BUNDLED_PUBLISHED.copy(
            version = 3,
            actionType = ConfigPublishAction.PUBLISH,
            rolledBackFromVersion = 2
        )
        assertTrue(
            RemoteConfigValidator.validatePublishedConfig(publishWithRollbackRef).issues.any { it.code == "UNEXPECTED_ROLLBACK_REF" }
        )

        val invalidRollbackRef = DefaultStorefrontConfigs.BUNDLED_PUBLISHED.copy(
            version = 3,
            actionType = ConfigPublishAction.ROLLBACK,
            rolledBackFromVersion = 3
        )
        assertTrue(
            RemoteConfigValidator.validatePublishedConfig(invalidRollbackRef).issues.any { it.code == "INVALID_ROLLBACK_REF" }
        )

        val validRollback = DefaultStorefrontConfigs.BUNDLED_PUBLISHED.copy(
            version = 4,
            actionType = ConfigPublishAction.ROLLBACK,
            rolledBackFromVersion = 2
        )
        assertTrue(RemoteConfigValidator.validatePublishedConfig(validRollback).valid)
    }

    @Test
    fun draftAndCampaignValidation_enforcesAllStage1ConstraintsIncludingNonEmptyCampaignId() {
        val validDraft = DraftStorefrontConfig(
            core = DefaultStorefrontConfigs.BUNDLED_CORE,
            baseVersion = 2,
            draftNote = "Diwali preview draft",
            updatedByUid = "admin_uid_1",
            updatedByEmail = "patadiagovind07@gmail.com"
        )
        assertTrue(RemoteConfigValidator.validateDraftConfig(validDraft).valid)

        val baseCampaign = StorefrontCampaign(
            id = "diwali_2026",
            name = "Diwali Mega Printer Sale",
            status = CampaignStatus.PUBLISHED,
            priority = 90,
            startAtEpochMs = validStartMs,
            endAtEpochMs = validEndMs,
            bannerEnabled = true,
            bannerEyebrow = "FESTIVE OFFER",
            bannerTitle = "Flat 15% Off Laser Printers",
            bannerSubtitle = "Valid across Surendranagar showroom & app orders",
            bannerCtaLabel = "Shop Deals",
            bannerActionRoute = BannerActionRoute.SHOP_PRINTERS,
            bannerImageUrl = "https://cdn.mbinfoware.in/banners/diwali.webp",
            bannerBackgroundHex = "#1E3A8A",
            bannerTextHex = "#FFFFFF",
            applyThemeOverride = false,
            themeOverride = null,
            updatedByUid = "admin_uid_1",
            createdAtEpochMs = validStartMs,
            updatedAtEpochMs = validStartMs
        )
        assertTrue(RemoteConfigValidator.validateCampaign(baseCampaign).valid)

        // Empty campaign.id must be rejected!
        val emptyIdCampaign = baseCampaign.copy(id = "")
        assertTrue(RemoteConfigValidator.validateCampaign(emptyIdCampaign).issues.any { it.field == "id" && it.code == "INVALID_ID" })

        // Raw length > 80 on campaign name must be rejected even if trimmed is short
        val paddedNameCampaign = baseCampaign.copy(name = " ".repeat(70) + "Sale" + " ".repeat(20))
        assertTrue(RemoteConfigValidator.validateCampaign(paddedNameCampaign).issues.any { it.field == "name" && it.code == "INVALID_LENGTH" })

        // endAt <= startAt rejected
        val reversedDates = baseCampaign.copy(endAtEpochMs = validStartMs)
        assertTrue(RemoteConfigValidator.validateCampaign(reversedDates).issues.any { it.code == "INVALID_DATE_RANGE" })

        // Priority out of range rejected
        val badPriority = baseCampaign.copy(priority = 101)
        assertTrue(RemoteConfigValidator.validateCampaign(badPriority).issues.any { it.code == "INVALID_PRIORITY" })

        // applyThemeOverride == true requires themeOverride
        val missingOverride = baseCampaign.copy(applyThemeOverride = true, themeOverride = null)
        assertTrue(RemoteConfigValidator.validateCampaign(missingOverride).issues.any { it.code == "REQUIRED_WHEN_ENABLED" })

        // applyThemeOverride == false forbids themeOverride
        val strayOverride = baseCampaign.copy(applyThemeOverride = false, themeOverride = RemoteThemeConfig())
        assertTrue(RemoteConfigValidator.validateCampaign(strayOverride).issues.any { it.code == "UNEXPECTED_OVERRIDE" })

        // Epoch outside 2024..2035 bounds rejected
        val tooEarly = baseCampaign.copy(startAtEpochMs = RemoteConfigConstants.MIN_CAMPAIGN_EPOCH_MS - 1000L)
        assertTrue(RemoteConfigValidator.validateCampaign(tooEarly).issues.any { it.code == "OUT_OF_RANGE" })
    }

    @Test
    fun sanitizeCoreConfig_normalizesHexCasingTrimsStringsAndDeduplicatesSections() {
        val raw = CoreStorefrontConfig(
            theme = RemoteThemeConfig(primaryHex = " #2563eb ", accentHex = "#1d4ed8"),
            hero = RemoteHeroConfig(headline = "  Fresh Printers  "),
            promoBanner = RemotePromoBannerConfig(
                enabled = true,
                title = "  Sale  ",
                imageUrl = "  https://cdn.mbinfoware.in/b.png  ",
                backgroundHex = "#1d4ed8",
                textHex = "#ffffff"
            ),
            homepageSections = listOf(
                HomepageSectionKey.WELCOME_HERO,
                HomepageSectionKey.CATEGORIES,
                HomepageSectionKey.WELCOME_HERO
            )
        )
        val sanitized = RemoteConfigValidator.sanitizeCoreConfig(raw)
        assertEquals("#2563EB", sanitized.theme.primaryHex)
        assertEquals("#1D4ED8", sanitized.theme.accentHex)
        assertEquals("Fresh Printers", sanitized.hero.headline)
        assertEquals("Sale", sanitized.promoBanner.title)
        assertEquals("https://cdn.mbinfoware.in/b.png", sanitized.promoBanner.imageUrl)
        assertEquals("#FFFFFF", sanitized.promoBanner.textHex)
        assertEquals(listOf(HomepageSectionKey.WELCOME_HERO, HomepageSectionKey.CATEGORIES), sanitized.homepageSections)
    }
}
