package com.mbinfoware.app.remoteconfig

import com.mbinfoware.app.data.remoteconfig.BannerActionRoute
import com.mbinfoware.app.data.remoteconfig.CacheLoadResult
import com.mbinfoware.app.data.remoteconfig.CacheWriteResult
import com.mbinfoware.app.data.remoteconfig.CampaignStatus
import com.mbinfoware.app.data.remoteconfig.ClockSyncSnapshot
import com.mbinfoware.app.data.remoteconfig.ConfigPublishAction
import com.mbinfoware.app.data.remoteconfig.DefaultStorefrontConfigs
import com.mbinfoware.app.data.remoteconfig.HomepageSectionKey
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
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

class RemoteConfigJsonAndCacheTest {

    @Rule
    @JvmField
    val tempFolder = TemporaryFolder()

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
    fun jsonCodec_rejectsMalformedOversizedAndExplicitNullPayloads() {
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

        // Oversized JSON (> 256 KiB) rejected immediately with PAYLOAD_TOO_LARGE
        val hugePayload = "{\"pad\":\"" + "x".repeat(RemoteConfigJsonCodec.MAX_JSON_PAYLOAD_CHARS + 16) + "\"}"
        val resHuge = RemoteConfigJsonCodec.decodePublishedConfig(hugePayload)
        assertTrue(resHuge is JsonParseResult.Failure && resHuge.code == "PAYLOAD_TOO_LARGE")

        // Explicit null on optional absent-only field rolledBackFromVersion rejected
        val validJson = RemoteConfigJsonCodec.encodePublishedConfig(samplePublished(version = 2))
        val explicitNullRollback = validJson.replaceFirst("{", "{\"rolledBackFromVersion\":null,")
        val resNullRollback = RemoteConfigJsonCodec.decodePublishedConfig(explicitNullRollback)
        assertTrue(resNullRollback is JsonParseResult.Failure && resNullRollback.code == "TYPE_MISMATCH")

        // Explicit null on optional themeOverride rejected
        val noOverrideCamp = sampleCampaign("camp_no_ov").copy(applyThemeOverride = false, themeOverride = null)
        val campJson = RemoteConfigJsonCodec.encodeCampaigns(listOf(noOverrideCamp))
        val explicitNullOverride = campJson.replaceFirst("{", "{\"themeOverride\":null,")
        val resNullOverride = RemoteConfigJsonCodec.decodeCampaigns(explicitNullOverride)
        assertTrue(resNullOverride is JsonParseResult.Failure && resNullOverride.code == "TYPE_MISMATCH")
    }

    @Test
    fun jsonCodec_rejectsMissingFieldsUnexpectedFieldsWrongTypesAndUnsupportedSchema() {
        val validJson = RemoteConfigJsonCodec.encodePublishedConfig(samplePublished(version = 2))

        val missingVersion = validJson.replace("\"version\":2,", "")
        val resMissing = RemoteConfigJsonCodec.decodePublishedConfig(missingVersion)
        assertTrue(resMissing is JsonParseResult.Failure && resMissing.code == "MISSING_FIELD")

        val unexpectedField = validJson.replaceFirst("{", "{\"injectedField\":\"evil\",")
        val resUnexpected = RemoteConfigJsonCodec.decodePublishedConfig(unexpectedField)
        assertTrue(resUnexpected is JsonParseResult.Failure && resUnexpected.code == "UNEXPECTED_FIELD")

        val wrongType = validJson.replace("\"version\":2", "\"version\":\"2\"")
        val resType = RemoteConfigJsonCodec.decodePublishedConfig(wrongType)
        assertTrue(resType is JsonParseResult.Failure && resType.code == "TYPE_MISMATCH")

        val floatVersion = validJson.replace("\"version\":2", "\"version\":2.5")
        val resFloat = RemoteConfigJsonCodec.decodePublishedConfig(floatVersion)
        assertTrue(resFloat is JsonParseResult.Failure && resFloat.code == "TYPE_MISMATCH")

        val unsupportedSchema = validJson.replace("\"schemaVersion\":1", "\"schemaVersion\":2")
        val resSchema = RemoteConfigJsonCodec.decodePublishedConfig(unsupportedSchema)
        assertTrue(resSchema is JsonParseResult.Failure && resSchema.code == "UNSUPPORTED_SCHEMA")
    }

    @Test
    fun atomicCacheStore_usesFiveIsolatedFilesAndNeverOverwritesLastKnownValid() {
        val dir = tempFolder.newFolder("cache_isolated")
        val cache = RemoteConfigCacheStore.forDirectory(dir)

        assertEquals(CacheLoadResult.Empty, cache.loadPublishedConfig())

        val v1 = samplePublished(version = 1, headline = "Original Valid Headline")
        val v2 = samplePublished(version = 2, headline = "Updated Live Headline")
        assertEquals(CacheWriteResult.Saved, cache.savePublishedConfig(v1))
        assertEquals(CacheWriteResult.Saved, cache.savePublishedConfig(v2))
        assertEquals(CacheWriteResult.Saved, cache.saveCampaigns(listOf(sampleCampaign("c1"))))
        assertEquals(CacheWriteResult.Saved, cache.saveCampaigns(listOf(sampleCampaign("c2"))))
        cache.saveSnapshot(ClockSyncSnapshot(1767225600000L, 10_000L, 45L, 5, 1767225600000L))

        // Verify all 5 isolated files exist on disk in separate failure domains
        assertTrue(File(dir, RemoteConfigCacheStore.FILE_PUBLISHED_PRIMARY).exists())
        assertTrue(File(dir, RemoteConfigCacheStore.FILE_PUBLISHED_BACKUP).exists())
        assertTrue(File(dir, RemoteConfigCacheStore.FILE_CAMPAIGNS_PRIMARY).exists())
        assertTrue(File(dir, RemoteConfigCacheStore.FILE_CAMPAIGNS_BACKUP).exists())
        assertTrue(File(dir, RemoteConfigCacheStore.FILE_CLOCK_SNAPSHOT).exists())

        // Attempt invalid writes: bad contrast, malformed JSON, unsupported schema, extra field
        val invalidModel = v2.copy(
            version = 4,
            core = v2.core.copy(theme = RemoteThemeConfig(backgroundHex = "#FFFFFF", textPrimaryHex = "#FFFFFF"))
        )
        assertTrue(cache.savePublishedConfig(invalidModel) is CacheWriteResult.RejectedInvalid)
        assertTrue(cache.saveRawPublishedConfigJson("{broken json") is CacheWriteResult.RejectedInvalid)
        val badSchemaJson = RemoteConfigJsonCodec.encodePublishedConfig(v2).replace("\"schemaVersion\":1", "\"schemaVersion\":99")
        assertTrue(cache.saveRawPublishedConfigJson(badSchemaJson) is CacheWriteResult.RejectedInvalid)
        val extraFieldJson = RemoteConfigJsonCodec.encodePublishedConfig(v2).replaceFirst("{", "{\"rogueKey\":123,")
        assertTrue(cache.saveRawPublishedConfigJson(extraFieldJson) is CacheWriteResult.RejectedInvalid)

        // Last-known-valid v2 must remain intact on disk
        val reloaded = RemoteConfigCacheStore.forDirectory(dir).loadPublishedConfig()
        assertEquals(CacheLoadResult.Valid(v2, recoveredFromBackup = false), reloaded)
    }

    @Test
    fun atomicCacheStore_recoversFromSimulatedInterruptedWriteOnRealDiskFiles() {
        val dir = tempFolder.newFolder("cache_interrupted_write")
        val cache = RemoteConfigCacheStore.forDirectory(dir)

        val v1 = samplePublished(version = 1, headline = "Committed Safe v1")
        val v2 = samplePublished(version = 2, headline = "Committed Safe v2")
        assertEquals(CacheWriteResult.Saved, cache.savePublishedConfig(v1))
        assertEquals(CacheWriteResult.Saved, cache.savePublishedConfig(v2))

        // Simulate a process crash mid-AtomicFile write: a truncated `.new` sibling file is left behind
        // alongside the committed `published_primary.json` (this is the exact AtomicFile temp filename!).
        val partialNewFile = File(dir, "${RemoteConfigCacheStore.FILE_PUBLISHED_PRIMARY}.new")
        partialNewFile.writeText("{\"formatVersion\":1,\"sha256\":\"trun", Charsets.UTF_8)
        assertTrue(partialNewFile.exists())

        // Fresh cache instance (simulating process restart after kill): AtomicFile discards `.new`
        // and loads committed v2 cleanly without losing data!
        val afterRestart = RemoteConfigCacheStore.forDirectory(dir)
        val loaded = afterRestart.loadPublishedConfig()
        assertEquals(CacheLoadResult.Valid(v2, recoveredFromBackup = false), loaded)
        assertFalse("AtomicFile should clean up orphaned .new partial write", partialNewFile.exists())

        // Also simulate crash during first-ever write (no base file, only partial `.new` exists)
        val freshDir = tempFolder.newFolder("cache_first_write_crash")
        File(freshDir, "${RemoteConfigCacheStore.FILE_PUBLISHED_PRIMARY}.new").writeText("{partial", Charsets.UTF_8)
        assertEquals(CacheLoadResult.Empty, RemoteConfigCacheStore.forDirectory(freshDir).loadPublishedConfig())
    }

    @Test
    fun atomicCacheStore_recoversFromCorruptedPrimarySelfHealsAndHandlesCorruptedBackup() {
        val dir = tempFolder.newFolder("cache_corruption_recovery")
        val cache = RemoteConfigCacheStore.forDirectory(dir)

        val v1 = samplePublished(version = 1, headline = "Version 1 Safe")
        val v2 = samplePublished(version = 2, headline = "Version 2 Live")
        assertEquals(CacheWriteResult.Saved, cache.savePublishedConfig(v1))
        assertEquals(CacheWriteResult.Saved, cache.savePublishedConfig(v2))

        // Corrupt primary file directly on disk (bit-flip / checksum mismatch)
        val primaryFile = File(dir, RemoteConfigCacheStore.FILE_PUBLISHED_PRIMARY)
        primaryFile.writeText(primaryFile.readText().replace("Version 2 Live", "Corrupted Bit!"))

        // Recovers v1 from isolated published_backup.json AND self-heals published_primary.json!
        val recovered = cache.loadPublishedConfig()
        assertEquals(CacheLoadResult.Valid(v1, recoveredFromBackup = true), recovered)

        // Subsequent load now reads directly from the self-healed primary without needing backup!
        val afterSelfHeal = cache.loadPublishedConfig()
        assertEquals(CacheLoadResult.Valid(v1, recoveredFromBackup = false), afterSelfHeal)

        // Corrupt backup only while primary is valid -> primary continues serving cleanly
        val backupFile = File(dir, RemoteConfigCacheStore.FILE_PUBLISHED_BACKUP)
        backupFile.writeText("{corrupted_backup_only")
        val primaryStillValid = cache.loadPublishedConfig()
        assertEquals(CacheLoadResult.Valid(v1, recoveredFromBackup = false), primaryStillValid)

        // Corrupt BOTH primary and backup -> returns Corrupted cleanly without throwing
        primaryFile.writeText("{corrupted_primary_too")
        val bothCorrupted = cache.loadPublishedConfig()
        assertTrue(bothCorrupted is CacheLoadResult.Corrupted)
    }

    @Test
    fun atomicCacheStore_preservesDistinctBackupVersionOnRepeatedIdenticalVersionWrites() {
        val dir = tempFolder.newFolder("cache_preserve_backup")
        val cache = RemoteConfigCacheStore.forDirectory(dir)

        val v1 = samplePublished(version = 1, headline = "Distinct Backup v1")
        val v2 = samplePublished(version = 2, headline = "Current Live v2")
        val v2RepeatedDifferentTimestamp = v2.copy(updatedAtEpochMs = v2.updatedAtEpochMs + 5_000L)

        assertEquals(CacheWriteResult.Saved, cache.savePublishedConfig(v1))
        assertEquals(CacheWriteResult.Saved, cache.savePublishedConfig(v2))
        // Repeated identical write of v2 AND same-version metadata refresh of v2
        assertEquals(CacheWriteResult.Saved, cache.savePublishedConfig(v2))
        assertEquals(CacheWriteResult.Saved, cache.savePublishedConfig(v2RepeatedDifferentTimestamp))

        // Corrupt primary -> backup MUST STILL contain distinct v1, NOT a duplicate of v2!
        File(dir, RemoteConfigCacheStore.FILE_PUBLISHED_PRIMARY).writeText("{corrupted")
        val recovered = cache.loadPublishedConfig()
        assertTrue("Expected recovery from backup, got $recovered", recovered is CacheLoadResult.Valid)
        val valid = recovered as CacheLoadResult.Valid
        assertTrue(valid.recoveredFromBackup)
        assertEquals(1, valid.value.version)
        assertEquals("Distinct Backup v1", valid.value.core.hero.headline)
    }

    @Test
    fun atomicCacheStore_supportsConcurrentReadsAndWritesWithoutCorruption() {
        val dir = tempFolder.newFolder("cache_concurrency")
        val cache = RemoteConfigCacheStore.forDirectory(dir)
        val pool = Executors.newFixedThreadPool(6)
        val startLatch = CountDownLatch(1)
        val doneLatch = CountDownLatch(6)
        val failures = AtomicInteger(0)

        try {
            // Seed valid v1 first
            assertEquals(CacheWriteResult.Saved, cache.savePublishedConfig(samplePublished(version = 1)))

            // 3 writer threads saving distinct valid versions + 3 reader threads loading continuously
            for (t in 0 until 3) {
                pool.submit {
                    try {
                        startLatch.await()
                        for (i in 1..15) {
                            val ver = (t * 20) + i + 1
                            if (ver == 3) continue // samplePublished(3) is ROLLBACK referencing 1, still valid
                            val res = cache.savePublishedConfig(samplePublished(version = ver, headline = "Concurrent v$ver"))
                            if (res != CacheWriteResult.Saved) failures.incrementAndGet()
                        }
                    } catch (_: Exception) {
                        failures.incrementAndGet()
                    } finally {
                        doneLatch.countDown()
                    }
                }
            }
            for (t in 0 until 3) {
                pool.submit {
                    try {
                        startLatch.await()
                        for (i in 1..25) {
                            val res = cache.loadPublishedConfig()
                            if (res !is CacheLoadResult.Valid) failures.incrementAndGet()
                        }
                    } catch (_: Exception) {
                        failures.incrementAndGet()
                    } finally {
                        doneLatch.countDown()
                    }
                }
            }

            startLatch.countDown()
            assertTrue(doneLatch.await(15, TimeUnit.SECONDS))
            assertEquals("Expected zero concurrent cache failures", 0, failures.get())
            assertTrue(cache.loadPublishedConfig() is CacheLoadResult.Valid)
        } finally {
            pool.shutdownNow()
        }
    }

    @Test
    fun atomicCacheStore_protectsCampaignCacheAndClockSnapshotAgainstCorruption() {
        val dir = tempFolder.newFolder("cache_campaigns_clock")
        val cache = RemoteConfigCacheStore.forDirectory(dir)

        val validCampaigns = listOf(sampleCampaign("camp_valid"))
        assertEquals(CacheWriteResult.Saved, cache.saveCampaigns(validCampaigns))

        val badCampaign = sampleCampaign("camp_bad").copy(priority = 999)
        assertTrue(cache.saveCampaigns(listOf(badCampaign)) is CacheWriteResult.RejectedInvalid)
        assertEquals(CacheLoadResult.Valid(validCampaigns, recoveredFromBackup = false), cache.loadCampaigns())

        val snap = ClockSyncSnapshot(1767225600000L, 10_000L, 45L, 5, 1767225600000L)
        cache.saveSnapshot(snap)
        assertEquals(snap, cache.loadSnapshot())

        File(dir, RemoteConfigCacheStore.FILE_CLOCK_SNAPSHOT).writeText("{\"corrupt\":true}")
        assertNull(cache.loadSnapshot())
    }
}
