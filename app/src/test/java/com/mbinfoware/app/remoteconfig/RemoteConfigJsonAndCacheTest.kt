package com.mbinfoware.app.remoteconfig

import com.mbinfoware.app.data.remoteconfig.BannerActionRoute
import com.mbinfoware.app.data.remoteconfig.CacheLoadResult
import com.mbinfoware.app.data.remoteconfig.CacheWriteResult
import com.mbinfoware.app.data.remoteconfig.CampaignStatus
import com.mbinfoware.app.data.remoteconfig.ClockSyncSnapshot
import com.mbinfoware.app.data.remoteconfig.ConfigPublishAction
import com.mbinfoware.app.data.remoteconfig.DefaultStorefrontConfigs
import com.mbinfoware.app.data.remoteconfig.HomepageSectionKey
import com.mbinfoware.app.data.remoteconfig.InMemoryKeyValueStore
import com.mbinfoware.app.data.remoteconfig.JsonParseResult
import com.mbinfoware.app.data.remoteconfig.PublishedStorefrontConfig
import com.mbinfoware.app.data.remoteconfig.RemoteConfigCacheStore
import com.mbinfoware.app.data.remoteconfig.RemoteConfigJsonCodec
import com.mbinfoware.app.data.remoteconfig.RemotePromoBannerConfig
import com.mbinfoware.app.data.remoteconfig.RemoteThemeConfig
import com.mbinfoware.app.data.remoteconfig.StorefrontCampaign
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RemoteConfigJsonAndCacheTest {

    private fun samplePublished(version: Int, headline: String = "Printers & Ink\nDelivered Fast."): PublishedStorefrontConfig {
        return DefaultStorefrontConfigs.BUNDLED_PUBLISHED.copy(
            version = version,
            actionType = if (version == 3) ConfigPublishAction.ROLLBACK else ConfigPublishAction.PUBLISH,
            rolledBackFromVersion = if (version == 3) 1 else null,
            changeSummary = "Release version $version",
            core = DefaultStorefrontConfigs.BUNDLED_CORE.copy(
                hero = DefaultStorefrontConfigs.BUNDLED_CORE.hero.copy(headline = headline),
                promoBanner = RemotePromoBannerConfig(
                    enabled = true,
                    eyebrow = "NEW ARRIVAL",
                    title = "HP LaserJet Pro Series",
                    subtitle = "In-stock at Mega Mall showroom",
                    ctaLabel = "Explore",
                    actionRoute = BannerActionRoute.SHOP_PRINTERS,
                    imageUrl = "https://cdn.mbinfoware.in/banners/hp-laser.webp",
                    backgroundHex = "#1D4ED8",
                    textHex = "#FFFFFF"
                ),
                homepageSections = listOf(
                    HomepageSectionKey.PROMO_BANNER,
                    HomepageSectionKey.WELCOME_HERO,
                    HomepageSectionKey.FEATURED_PRODUCTS
                )
            ),
            publishedAtEpochMs = 1767225600000L + version * 1000L,
            createdAtEpochMs = 1767225600000L,
            updatedAtEpochMs = 1767225600000L + version * 1000L
        )
    }

    private fun sampleCampaign(id: String): StorefrontCampaign = StorefrontCampaign(
        id = id,
        name = "Festive Toner Sale",
        status = CampaignStatus.PUBLISHED,
        priority = 80,
        startAtEpochMs = 1767225600000L,
        endAtEpochMs = 1769904000000L,
        bannerEnabled = true,
        bannerEyebrow = "LIMITED",
        bannerTitle = "Save on Genuine Toner",
        bannerSubtitle = "Free delivery in Surendranagar",
        bannerCtaLabel = "Buy Toner",
        bannerActionRoute = BannerActionRoute.SHOP_TONER,
        bannerImageUrl = "https://cdn.mbinfoware.in/banners/toner.webp",
        bannerBackgroundHex = "#0F172A",
        bannerTextHex = "#FFFFFF",
        applyThemeOverride = true,
        themeOverride = RemoteThemeConfig(primaryHex = "#1E40AF", accentHex = "#2563EB"),
        updatedByUid = "admin_1",
        createdAtEpochMs = 1767225600000L,
        updatedAtEpochMs = 1767225600000L
    )

    @Test
    fun jsonCodec_roundTripsPublishedConfigCampaignsAndClockSnapshotExactly() {
        val v3Rollback = samplePublished(version = 3)
        val encoded = RemoteConfigJsonCodec.encodePublishedConfig(v3Rollback)
        val decoded = RemoteConfigJsonCodec.decodePublishedConfig(encoded)
        assertTrue("Expected success, got $decoded", decoded is JsonParseResult.Success)
        assertEquals(v3Rollback, (decoded as JsonParseResult.Success).value)

        val campaigns = listOf(sampleCampaign("camp_1"))
        val encodedCampaigns = RemoteConfigJsonCodec.encodeCampaigns(campaigns)
        val decodedCampaigns = RemoteConfigJsonCodec.decodeCampaigns(encodedCampaigns)
        assertTrue(decodedCampaigns is JsonParseResult.Success)
        assertEquals(campaigns, (decodedCampaigns as JsonParseResult.Success).value)

        val clock = ClockSyncSnapshot(
            serverEpochAtSyncMs = 1767225605000L,
            syncedAtElapsedMs = 450_000L,
            roundTripMs = 120L,
            bootCount = 12,
            highestKnownServerEpochMs = 1767225605000L
        )
        val encodedClock = RemoteConfigJsonCodec.encodeClockSnapshot(clock)
        val decodedClock = RemoteConfigJsonCodec.decodeClockSnapshot(encodedClock)
        assertEquals(JsonParseResult.Success(clock), decodedClock)
    }

    @Test
    fun jsonCodec_rejectsMalformedJsonSyntaxAndTrailingTokens() {
        val badInputs = listOf(
            "",
            "{",
            "{\"schemaVersion\":1,",
            "not json at all",
            "[]",
            "{\"a\":1}{\"b\":2}",
            "{\"schemaVersion\":1,\"schemaVersion\":1}"
        )
        for (input in badInputs) {
            val res = RemoteConfigJsonCodec.decodePublishedConfig(input)
            assertTrue("Expected failure for '$input'", res is JsonParseResult.Failure)
        }
    }

    @Test
    fun jsonCodec_rejectsMissingFieldsUnexpectedFieldsWrongTypesAndUnsupportedSchema() {
        val validJson = RemoteConfigJsonCodec.encodePublishedConfig(samplePublished(version = 2))

        // 1. Missing required field
        val missingVersion = validJson.replace("\"version\":2,", "")
        val resMissing = RemoteConfigJsonCodec.decodePublishedConfig(missingVersion)
        assertTrue(resMissing is JsonParseResult.Failure && resMissing.code == "MISSING_FIELD")

        // 2. Unexpected extra field
        val unexpectedField = validJson.replaceFirst("{", "{\"injectedField\":\"evil\",")
        val resUnexpected = RemoteConfigJsonCodec.decodePublishedConfig(unexpectedField)
        assertTrue(resUnexpected is JsonParseResult.Failure && resUnexpected.code == "UNEXPECTED_FIELD")

        // 3. Wrong type (string instead of int)
        val wrongType = validJson.replace("\"version\":2", "\"version\":\"2\"")
        val resType = RemoteConfigJsonCodec.decodePublishedConfig(wrongType)
        assertTrue(resType is JsonParseResult.Failure && resType.code == "TYPE_MISMATCH")

        // 4. Fractional float for int
        val floatVersion = validJson.replace("\"version\":2", "\"version\":2.5")
        val resFloat = RemoteConfigJsonCodec.decodePublishedConfig(floatVersion)
        assertTrue(resFloat is JsonParseResult.Failure && resFloat.code == "TYPE_MISMATCH")

        // 5. Unsupported schemaVersion
        val unsupportedSchema = validJson.replace("\"schemaVersion\":1", "\"schemaVersion\":2")
        val resSchema = RemoteConfigJsonCodec.decodePublishedConfig(unsupportedSchema)
        assertTrue(resSchema is JsonParseResult.Failure && resSchema.code == "UNSUPPORTED_SCHEMA")
    }

    @Test
    fun cacheStore_neverOverwritesLastKnownValidConfigWithInvalidOrMalformedPayloads() {
        val kv = InMemoryKeyValueStore()
        val cache = RemoteConfigCacheStore(kv)

        assertEquals(CacheLoadResult.Empty, cache.loadPublishedConfig())

        val validV1 = samplePublished(version = 1, headline = "Original Valid Headline")
        assertEquals(CacheWriteResult.Saved, cache.savePublishedConfig(validV1))

        // Attempt 1: invalid model (bad theme contrast)
        val invalidModel = validV1.copy(
            version = 2,
            core = validV1.core.copy(theme = RemoteThemeConfig(backgroundHex = "#FFFFFF", textPrimaryHex = "#FFFFFF"))
        )
        assertTrue(cache.savePublishedConfig(invalidModel) is CacheWriteResult.RejectedInvalid)

        // Attempt 2: malformed raw JSON
        assertTrue(cache.saveRawPublishedConfigJson("{broken json") is CacheWriteResult.RejectedInvalid)

        // Attempt 3: unsupported schemaVersion in raw JSON
        val badSchemaJson = RemoteConfigJsonCodec.encodePublishedConfig(validV1)
            .replace("\"schemaVersion\":1", "\"schemaVersion\":99")
        assertTrue(cache.saveRawPublishedConfigJson(badSchemaJson) is CacheWriteResult.RejectedInvalid)

        // Attempt 4: unexpected extra field in raw JSON
        val extraFieldJson = RemoteConfigJsonCodec.encodePublishedConfig(validV1)
            .replaceFirst("{", "{\"rogueKey\":123,")
        assertTrue(cache.saveRawPublishedConfigJson(extraFieldJson) is CacheWriteResult.RejectedInvalid)

        // Last-known-valid v1 must remain completely intact!
        val loaded = cache.loadPublishedConfig()
        assertTrue(loaded is CacheLoadResult.Valid)
        assertEquals(validV1, (loaded as CacheLoadResult.Valid).value)
        assertFalse(loaded.recoveredFromBackup)
    }

    @Test
    fun cacheStore_recoversFromBackupWhenPrimaryIsCorruptedAndHandlesTotalCorruptionSafely() {
        val kv = InMemoryKeyValueStore()
        val cache = RemoteConfigCacheStore(kv)

        val v1 = samplePublished(version = 1, headline = "Version 1 Safe")
        val v2 = samplePublished(version = 2, headline = "Version 2 Live")
        assertEquals(CacheWriteResult.Saved, cache.savePublishedConfig(v1))
        assertEquals(CacheWriteResult.Saved, cache.savePublishedConfig(v2))

        // Tamper/corrupt the primary slot (simulating disk bit-flip or partial write)
        val originalPrimary = kv.getString(RemoteConfigCacheStore.KEY_PUBLISHED_PRIMARY)!!
        kv.putString(RemoteConfigCacheStore.KEY_PUBLISHED_PRIMARY, originalPrimary.replace("Version 2 Live", "Tampered Text!"))

        // Should detect SHA-256 mismatch on primary and seamlessly recover v1 from backup!
        val recovered = cache.loadPublishedConfig()
        assertTrue("Expected recovery from backup, got $recovered", recovered is CacheLoadResult.Valid)
        val validRecovered = recovered as CacheLoadResult.Valid
        assertTrue(validRecovered.recoveredFromBackup)
        assertEquals(v1, validRecovered.value)

        // Corrupt backup as well -> returns Corrupted cleanly without throwing
        kv.putString(RemoteConfigCacheStore.KEY_PUBLISHED_BACKUP, "{truncated")
        val totalCorruption = cache.loadPublishedConfig()
        assertTrue(totalCorruption is CacheLoadResult.Corrupted)
    }

    @Test
    fun cacheStore_protectsCampaignCacheAndClockSnapshotAgainstCorruption() {
        val kv = InMemoryKeyValueStore()
        val cache = RemoteConfigCacheStore(kv)

        val validCampaigns = listOf(sampleCampaign("camp_valid"))
        assertEquals(CacheWriteResult.Saved, cache.saveCampaigns(validCampaigns))

        // Invalid campaign batch must not overwrite valid cached campaigns
        val badCampaign = sampleCampaign("camp_bad").copy(priority = 999)
        assertTrue(cache.saveCampaigns(listOf(badCampaign)) is CacheWriteResult.RejectedInvalid)

        val loadedCampaigns = cache.loadCampaigns()
        assertEquals(CacheLoadResult.Valid(validCampaigns, recoveredFromBackup = false), loadedCampaigns)

        // Clock snapshot save + tamper rejection
        val snap = ClockSyncSnapshot(1767225600000L, 10_000L, 45L, 5, 1767225600000L)
        cache.saveSnapshot(snap)
        assertEquals(snap, cache.loadSnapshot())

        kv.putString(RemoteConfigCacheStore.KEY_CLOCK_SNAPSHOT, "{\"corrupt\":true}")
        assertNull(cache.loadSnapshot())
    }
}
