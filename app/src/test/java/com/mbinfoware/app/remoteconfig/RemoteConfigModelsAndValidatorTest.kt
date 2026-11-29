package com.mbinfoware.app.remoteconfig

import com.mbinfoware.app.data.remoteconfig.BannerActionRoute
import com.mbinfoware.app.data.remoteconfig.CampaignStatus
import com.mbinfoware.app.data.remoteconfig.ConfigPublishAction
import com.mbinfoware.app.data.remoteconfig.CoreStorefrontConfig
import com.mbinfoware.app.data.remoteconfig.DefaultStorefrontConfigs
import com.mbinfoware.app.data.remoteconfig.DraftStorefrontConfig
import com.mbinfoware.app.data.remoteconfig.HomepageSectionKey
import com.mbinfoware.app.data.remoteconfig.PublishedStorefrontConfig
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
    fun themeValidation_enforcesWcagContrastAndNonIdenticalText() {
        val identical = RemoteThemeConfig(backgroundHex = "#FFFFFF", textPrimaryHex = "#FFFFFF")
        assertTrue(RemoteConfigValidator.validateTheme(identical).any { it.code == "IDENTICAL_BG_TEXT" })

        val lowPrimaryContrast = RemoteThemeConfig(
            backgroundHex = "#FFFFFF",
            surfaceHex = "#FFFFFF",
            textPrimaryHex = "#94A3B8", // ~2.54:1 on white (< 4.5:1)
            textSecondaryHex = "#475569"
        )
        assertTrue(RemoteConfigValidator.validateTheme(lowPrimaryContrast).any { it.code == "LOW_CONTRAST" })

        val lowSecondaryContrast = RemoteThemeConfig(
            surfaceHex = "#FFFFFF",
            textPrimaryHex = "#0F172A",
            textSecondaryHex = "#CBD5E1" // ~1.48:1 on white (< 3.0:1)
        )
        assertTrue(RemoteConfigValidator.validateTheme(lowSecondaryContrast).any { it.code == "LOW_CONTRAST" })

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
    fun promoBannerValidation_enforcesHttpsUrlsEnabledTitleAndContrast() {
        assertTrue(RemoteConfigValidator.isValidOptionalHttpsUrl(""))
        assertTrue(RemoteConfigValidator.isValidOptionalHttpsUrl("https://cdn.mbinfoware.in/banners/diwali-2026.webp"))

        val badUrls = listOf(
            "http://cdn.mbinfoware.in/banner.png",
            "javascript:alert(1)",
            "file:///etc/passwd",
            "https://user:pass@cdn.mbinfoware.in/banner.png",
            "https://localhost/banner.png",
            "https://cdn.mbinfoware.in/banner with spaces.png",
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
    fun heroFeatureFlagsAndSectionsValidation_rejectsInvalidBoundsAndDuplicates() {
        val blankHero = RemoteHeroConfig(headline = "   ")
        assertTrue(RemoteConfigValidator.validateHero(blankHero).any { it.field == "hero.headline" })

        val badMaintenance = RemoteFeatureFlagsConfig(maintenanceBannerEnabled = true, maintenanceBannerText = "Hi")
        assertTrue(RemoteConfigValidator.validateFeatureFlags(badMaintenance).any { it.code == "REQUIRED_WHEN_ENABLED" })

        assertTrue(RemoteConfigValidator.validateHomepageSections(emptyList()).any { it.code == "INVALID_SIZE" })
        val duplicated = listOf(HomepageSectionKey.WELCOME_HERO, HomepageSectionKey.WELCOME_HERO)
        assertTrue(RemoteConfigValidator.validateHomepageSections(duplicated).any { it.code == "DUPLICATE_SECTION" })
    }

    @Test
    fun publishedConfigValidation_enforcesSchemaVersionAndRollbackInvariants() {
        val unsupportedSchema = DefaultStorefrontConfigs.BUNDLED_PUBLISHED.copy(
            core = DefaultStorefrontConfigs.BUNDLED_CORE.copy(schemaVersion = 99)
        )
        assertTrue(
            RemoteConfigValidator.validatePublishedConfig(unsupportedSchema).issues.any { it.code == "UNSUPPORTED_SCHEMA" }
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
    fun draftAndCampaignValidation_enforcesAllStage1Constraints() {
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
