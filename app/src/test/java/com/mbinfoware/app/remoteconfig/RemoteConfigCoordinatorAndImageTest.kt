package com.mbinfoware.app.remoteconfig

import com.mbinfoware.app.data.remoteconfig.BannerActionRoute
import com.mbinfoware.app.data.remoteconfig.BannerImageLoadState
import com.mbinfoware.app.data.remoteconfig.BannerImageRenderDecision
import com.mbinfoware.app.data.remoteconfig.CampaignStatus
import com.mbinfoware.app.data.remoteconfig.ClockTrustLevel
import com.mbinfoware.app.data.remoteconfig.ConfigPublishAction
import com.mbinfoware.app.data.remoteconfig.ConfigSource
import com.mbinfoware.app.data.remoteconfig.DefaultStorefrontConfigs
import com.mbinfoware.app.data.remoteconfig.DraftStorefrontConfig
import com.mbinfoware.app.data.remoteconfig.FirestoreDecodeResult
import com.mbinfoware.app.data.remoteconfig.HomepageSectionKey
import com.mbinfoware.app.data.remoteconfig.InMemoryKeyValueStore
import com.mbinfoware.app.data.remoteconfig.RawCampaignDoc
import com.mbinfoware.app.data.remoteconfig.RemoteBannerImagePolicy
import com.mbinfoware.app.data.remoteconfig.RemoteCampaignsEvent
import com.mbinfoware.app.data.remoteconfig.RemoteConfigCacheStore
import com.mbinfoware.app.data.remoteconfig.RemoteConfigCoordinator
import com.mbinfoware.app.data.remoteconfig.RemoteConfigFirestoreMapper
import com.mbinfoware.app.data.remoteconfig.RemoteConfigRemoteDataSource
import com.mbinfoware.app.data.remoteconfig.RemotePublishedDocumentEvent
import com.mbinfoware.app.data.remoteconfig.RemoteThemeConfig
import com.mbinfoware.app.data.remoteconfig.ServerClockSynchronizer
import com.mbinfoware.app.data.remoteconfig.ServerTimeProbe
import com.mbinfoware.app.data.remoteconfig.StorefrontCampaign
import com.mbinfoware.app.data.remoteconfig.SystemClockProvider
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

@OptIn(ExperimentalCoroutinesApi::class)
class RemoteConfigCoordinatorAndImageTest {

    private val baseEpochMs = 1767225600000L // 2026-01-01T00:00:00Z
    private val oneHourMs = 3_600_000L

    private class FakeClock(
        var elapsedMs: Long = 100_000L,
        var wallMs: Long = 1767225600000L,
        var bootCountValue: Int = 3
    ) : SystemClockProvider {
        override fun elapsedRealtimeMs(): Long = elapsedMs
        override fun currentWallClockMs(): Long = wallMs
        override fun bootCount(): Int = bootCountValue
    }

    private fun validPublishedMap(
        version: Int = 2,
        primaryHex: String = "#1D4ED8",
        headline: String = "Summer Printer Festival",
        publishedAtMs: Long = baseEpochMs + 1000L,
        schemaVersion: Int = 1
    ): MutableMap<String, Any?> = linkedMapOf(
        "schemaVersion" to schemaVersion.toLong(),
        "version" to version.toLong(),
        "actionType" to "PUBLISH",
        "changeSummary" to "Publish version $version",
        "publishedByUid" to "admin_uid_1",
        "publishedByEmail" to "patadiagovind07@gmail.com",
        "theme" to linkedMapOf(
            "primaryHex" to primaryHex,
            "secondaryHex" to "#16A34A",
            "backgroundHex" to "#F6F8FC",
            "surfaceHex" to "#FFFFFF",
            "textPrimaryHex" to "#0F172A",
            "textSecondaryHex" to "#475569",
            "accentHex" to "#1D4ED8"
        ),
        "hero" to linkedMapOf(
            "badgeText" to "Trusted Since 1995",
            "headline" to headline,
            "subtitle" to "Genuine printers and fast doorstep repair.",
            "primaryCtaLabel" to "Shop Now",
            "secondaryCtaLabel" to "Book Repair",
            "supportTitle" to "Need help?",
            "supportSubtitle" to "Call our showroom team."
        ),
        "promoBanner" to linkedMapOf(
            "enabled" to true,
            "eyebrow" to "OFFER",
            "title" to "Save on Laser Printers",
            "subtitle" to "Limited time deal",
            "ctaLabel" to "Shop",
            "actionRoute" to "SHOP_PRINTERS",
            "imageUrl" to "https://cdn.mbinfoware.in/banners/summer.webp",
            "backgroundHex" to "#1D4ED8",
            "textHex" to "#FFFFFF"
        ),
        "featureFlags" to linkedMapOf(
            "aiAssistantEnabled" to true,
            "serviceRepairEnabled" to true,
            "quoteRequestsEnabled" to true,
            "productReviewsEnabled" to true,
            "wishlistEnabled" to true,
            "promoBannerEnabled" to true,
            "maintenanceBannerEnabled" to false,
            "maintenanceBannerText" to ""
        ),
        "homepageSections" to listOf("PROMO_BANNER", "WELCOME_HERO", "CATEGORIES", "FEATURED_PRODUCTS"),
        "publishedAt" to publishedAtMs,
        "createdAt" to baseEpochMs,
        "updatedAt" to publishedAtMs
    )

    private fun validCampaignMap(
        startMs: Long = baseEpochMs,
        endMs: Long = baseEpochMs + 2 * oneHourMs,
        priority: Int = 85,
        status: String = "PUBLISHED"
    ): MutableMap<String, Any?> = linkedMapOf(
        "name" to "Flash Ink Offer",
        "status" to status,
        "priority" to priority.toLong(),
        "startAt" to startMs,
        "endAt" to endMs,
        "bannerEnabled" to true,
        "bannerEyebrow" to "FLASH",
        "bannerTitle" to "10% Off Genuine Ink",
        "bannerSubtitle" to "Ends in 2 hours",
        "bannerCtaLabel" to "Buy Ink",
        "bannerActionRoute" to "SHOP_TONER",
        "bannerImageUrl" to "https://cdn.mbinfoware.in/banners/ink.webp",
        "bannerBackgroundHex" to "#0F172A",
        "bannerTextHex" to "#FFFFFF",
        "applyThemeOverride" to false,
        "updatedByUid" to "admin_uid_1",
        "createdAt" to baseEpochMs,
        "updatedAt" to baseEpochMs
    )

    // =========================================================================
    // Firestore Mapper Tests
    // =========================================================================

    @Test
    fun firestoreMapper_decodesValidMapAndRejectsMissingExtraTypeAndSchemaErrors() {
        val valid = RemoteConfigFirestoreMapper.decodePublishedConfig(validPublishedMap(version = 2))
        assertTrue("Expected valid decode, got $valid", valid is FirestoreDecodeResult.Success)
        assertEquals(2, (valid as FirestoreDecodeResult.Success).value.version)

        // Missing required key
        val missingKey = validPublishedMap().apply { remove("hero") }
        val resMissing = RemoteConfigFirestoreMapper.decodePublishedConfig(missingKey)
        assertTrue(resMissing is FirestoreDecodeResult.Failure && resMissing.code == "MISSING_FIELD")

        // Unexpected extra key
        val extraKey = validPublishedMap().apply { put("unlistedField", "x") }
        val resExtra = RemoteConfigFirestoreMapper.decodePublishedConfig(extraKey)
        assertTrue(resExtra is FirestoreDecodeResult.Failure && resExtra.code == "UNEXPECTED_FIELD")

        // Unsupported schemaVersion
        val badSchema = validPublishedMap(schemaVersion = 3)
        val resSchema = RemoteConfigFirestoreMapper.decodePublishedConfig(badSchema)
        assertTrue(resSchema is FirestoreDecodeResult.Failure && resSchema.code == "UNSUPPORTED_SCHEMA")

        // Wrong numeric type (fractional float)
        val badVersionType = validPublishedMap().apply { put("version", 2.75) }
        val resType = RemoteConfigFirestoreMapper.decodePublishedConfig(badVersionType)
        assertTrue(resType is FirestoreDecodeResult.Failure && resType.code == "TYPE_MISMATCH")
    }

    @Test
    fun firestoreMapper_writeMapsMatchExactStage1SecurityRuleKeyCountsAndOmitId() {
        val core = DefaultStorefrontConfigs.BUNDLED_CORE

        val publishMap = RemoteConfigFirestoreMapper.toPublishedWriteMap(
            core = core,
            version = 1,
            actionType = ConfigPublishAction.PUBLISH,
            rolledBackFromVersion = null,
            changeSummary = "Initial publish",
            publishedByUid = "admin_1",
            publishedByEmail = "patadiagovind07@gmail.com"
        )
        assertEquals(14, publishMap.size)
        assertFalse(publishMap.containsKey("id"))
        assertFalse(publishMap.containsKey("rolledBackFromVersion"))

        val rollbackMap = RemoteConfigFirestoreMapper.toPublishedWriteMap(
            core = core,
            version = 3,
            actionType = ConfigPublishAction.ROLLBACK,
            rolledBackFromVersion = 1,
            changeSummary = "Rollback to v1",
            publishedByUid = "admin_1",
            publishedByEmail = "patadiagovind07@gmail.com"
        )
        assertEquals(15, rollbackMap.size)
        assertEquals(1, rollbackMap["rolledBackFromVersion"])

        val historyPublish = RemoteConfigFirestoreMapper.toHistoryWriteMap(
            core = core,
            version = 1,
            actionType = ConfigPublishAction.PUBLISH,
            rolledBackFromVersion = null,
            changeSummary = "Initial publish",
            publishedByUid = "admin_1",
            publishedByEmail = "patadiagovind07@gmail.com"
        )
        assertEquals(12, historyPublish.size)

        val draftMap = RemoteConfigFirestoreMapper.toDraftWriteMap(
            DraftStorefrontConfig(
                core = core,
                baseVersion = 1,
                draftNote = "Draft note",
                updatedByUid = "admin_1",
                updatedByEmail = "patadiagovind07@gmail.com"
            )
        )
        assertEquals(12, draftMap.size)
        assertFalse(draftMap.containsKey("id"))

        val campNoOverride = StorefrontCampaign(
            id = "camp_1",
            name = "Standard Promo",
            status = CampaignStatus.PUBLISHED,
            priority = 60,
            startAtEpochMs = baseEpochMs,
            endAtEpochMs = baseEpochMs + oneHourMs,
            bannerEnabled = true,
            bannerTitle = "Deals",
            bannerActionRoute = BannerActionRoute.SHOP_ALL,
            applyThemeOverride = false,
            themeOverride = null,
            updatedByUid = "admin_1"
        )
        val campMapNoOverride = RemoteConfigFirestoreMapper.toCampaignWriteMap(campNoOverride)
        assertEquals(18, campMapNoOverride.size)
        assertFalse(campMapNoOverride.containsKey("id"))
        assertFalse(campMapNoOverride.containsKey("themeOverride"))

        val campMapWithOverride = RemoteConfigFirestoreMapper.toCampaignWriteMap(
            campNoOverride.copy(applyThemeOverride = true, themeOverride = RemoteThemeConfig())
        )
        assertEquals(19, campMapWithOverride.size)
        assertTrue(campMapWithOverride.containsKey("themeOverride"))
    }

    // =========================================================================
    // RemoteConfigCoordinator Tests
    // =========================================================================

    @Test
    fun coordinator_bootstrapsSafelyFromEmptyOrCorruptedCacheAndPreservesLastKnownValid() {
        val kv = InMemoryKeyValueStore()
        val cache = RemoteConfigCacheStore(kv)
        val clock = FakeClock(wallMs = baseEpochMs + 10_000L)
        val sync = ServerClockSynchronizer(clock, persistence = cache)

        // 1. Cold start with empty cache -> BUNDLED_DEFAULT with established M B Infoware branding
        val coordinator = RemoteConfigCoordinator(cache, sync)
        assertEquals(ConfigSource.BUNDLED_DEFAULT, coordinator.state.value.resolved.source)
        assertEquals("#2563EB", coordinator.state.value.resolved.effectiveTheme.primaryHex)

        // 2. Valid remote publish arrives -> applied & cached
        val accepted = coordinator.ingestRemotePublishedMap(
            validPublishedMap(version = 2, primaryHex = "#1E40AF", headline = "Version 2 Headline")
        )
        assertTrue(accepted)
        assertEquals(2, coordinator.state.value.resolved.publishedVersion)
        assertEquals(ConfigSource.REMOTE_PUBLISHED, coordinator.state.value.resolved.source)
        assertEquals("Version 2 Headline", coordinator.state.value.resolved.hero.headline)
        assertNull(coordinator.state.value.lastValidationRejection)

        // 3. Invalid remote publish (unsupported schema / bad contrast / unexpected field) -> REJECTED; v2 stays active!
        val rejectedSchema = coordinator.ingestRemotePublishedMap(validPublishedMap(version = 3, schemaVersion = 9))
        assertFalse(rejectedSchema)
        assertEquals(2, coordinator.state.value.resolved.publishedVersion)
        assertEquals("Version 2 Headline", coordinator.state.value.resolved.hero.headline)
        assertNotNull(coordinator.state.value.lastValidationRejection)

        // 4. Network error -> preserves v2 and marks degraded
        coordinator.handleRemoteError(IOException("No internet"))
        assertTrue(coordinator.state.value.offlineOrDegraded)
        assertEquals(2, coordinator.state.value.resolved.publishedVersion)

        // 5. Cold restart with corrupted primary AND backup cache -> falls back cleanly to BUNDLED_DEFAULT
        kv.putString(RemoteConfigCacheStore.KEY_PUBLISHED_PRIMARY, "{corrupt")
        kv.putString(RemoteConfigCacheStore.KEY_PUBLISHED_BACKUP, "{corrupt_backup")
        val corruptedRestart = RemoteConfigCoordinator(cache, ServerClockSynchronizer(clock))
        assertTrue(corruptedRestart.state.value.cacheCorruptionDetected)
        assertEquals(ConfigSource.BUNDLED_DEFAULT, corruptedRestart.state.value.resolved.source)
    }

    @Test
    fun coordinator_endToEndStreamSyncsClockActivatesAndExpiresScheduledCampaign() = runTest {
        val kv = InMemoryKeyValueStore()
        val cache = RemoteConfigCacheStore(kv)
        val fakeClock = FakeClock(elapsedMs = 200_000L, wallMs = baseEpochMs - 5 * oneHourMs) // device clock wrong by -5h
        val sync = ServerClockSynchronizer(fakeClock, persistence = cache)
        val coordinator = RemoteConfigCoordinator(cache, sync)

        val publishedFlow = MutableSharedFlow<RemotePublishedDocumentEvent>(replay = 1)
        val campaignsFlow = MutableSharedFlow<RemoteCampaignsEvent>(replay = 1)

        val fakeDataSource = object : RemoteConfigRemoteDataSource {
            override fun observePublishedDocument(): Flow<RemotePublishedDocumentEvent> = publishedFlow
            override fun observePublishedCampaignDocuments(): Flow<RemoteCampaignsEvent> = campaignsFlow
            override fun serverTimeProbe(): ServerTimeProbe = ServerTimeProbe {
                fakeClock.elapsedMs += 60L
                Result.success(baseEpochMs + oneHourMs) // Real server time is +1h (inside campaign window [0h, 2h))
            }
        }

        coordinator.startObserving(this, fakeDataSource)
        try {
            publishedFlow.emit(RemotePublishedDocumentEvent.Document(validPublishedMap(version = 4), isFromFirestoreCache = false))
            campaignsFlow.emit(
                RemoteCampaignsEvent.Snapshot(
                    documents = listOf(
                        RawCampaignDoc("valid_flash", validCampaignMap(startMs = baseEpochMs, endMs = baseEpochMs + 2 * oneHourMs)),
                        RawCampaignDoc("bad_campaign", validCampaignMap().apply { put("priority", 999L) }) // invalid -> filtered out
                    ),
                    isFromFirestoreCache = false
                )
            )
            advanceUntilIdle()

            val stateActive = coordinator.state.value
            assertEquals(ClockTrustLevel.SYNCED_FRESH, stateActive.clockEvaluation.trustLevel)
            assertEquals(4, stateActive.resolved.publishedVersion)
            assertEquals(1, stateActive.rejectedCampaignCount)
            assertEquals("valid_flash", stateActive.resolved.activeCampaign?.id)
            assertEquals("10% Off Genuine Ink", stateActive.resolved.effectivePromoBanner.title)

            // Advance monotonic clock by 1.5 hours -> now past endAt (base + 2h); expired campaign MUST NOT display!
            fakeClock.elapsedMs += (1.5 * oneHourMs).toLong()
            coordinator.reevaluateSchedule()

            val stateExpired = coordinator.state.value
            assertNull("Expired campaign must be cleared immediately", stateExpired.resolved.activeCampaign)
            assertEquals("Save on Laser Printers", stateExpired.resolved.effectivePromoBanner.title)
        } finally {
            coordinator.stopObserving()
        }
    }

    // =========================================================================
    // Coil Remote Banner Image Policy Tests (Failures & Offline Behavior)
    // =========================================================================

    @Test
    fun bannerImagePolicy_enforcesHttpsOfflineCacheOnlyAndErrorFallbacks() {
        // Empty URL -> fallback only
        assertEquals(
            BannerImageRenderDecision.FallbackOnly("EMPTY_URL"),
            RemoteBannerImagePolicy.decide("", isOffline = false)
        )

        // Insecure HTTP or malformed URL -> fallback only (never triggers network fetch)
        assertEquals(
            BannerImageRenderDecision.FallbackOnly("INVALID_OR_INSECURE_URL"),
            RemoteBannerImagePolicy.decide("http://cdn.mbinfoware.in/banner.png", isOffline = false)
        )
        assertEquals(
            BannerImageRenderDecision.FallbackOnly("INVALID_OR_INSECURE_URL"),
            RemoteBannerImagePolicy.decide("javascript:alert(1)", isOffline = false)
        )

        // Valid HTTPS online -> full network + memory + disk read/write caching
        val onlineDecision = RemoteBannerImagePolicy.decide(
            "  https://cdn.mbinfoware.in/banners/festive.webp  ",
            isOffline = false
        )
        assertTrue(onlineDecision is BannerImageRenderDecision.LoadWithFallback)
        val onlineLoad = onlineDecision as BannerImageRenderDecision.LoadWithFallback
        assertEquals("https://cdn.mbinfoware.in/banners/festive.webp", onlineLoad.sanitizedUrl)
        assertTrue(onlineLoad.allowNetworkFetch)
        assertTrue(onlineLoad.allowDiskCacheRead)
        assertTrue(onlineLoad.allowDiskCacheWrite)
        assertTrue(onlineLoad.allowMemoryCache)

        // Valid HTTPS offline -> cache-only mode (disables network fetch, reads disk & memory cache)
        val offlineDecision = RemoteBannerImagePolicy.decide(
            "https://cdn.mbinfoware.in/banners/festive.webp",
            isOffline = true
        ) as BannerImageRenderDecision.LoadWithFallback
        assertFalse(offlineDecision.allowNetworkFetch)
        assertTrue(offlineDecision.allowDiskCacheRead)
        assertFalse(offlineDecision.allowDiskCacheWrite)
        assertTrue(offlineDecision.allowMemoryCache)

        // Image loading failure online -> resolves cleanly to FailedFallback
        val errorOutcome = RemoteBannerImagePolicy.resolveOutcome(
            decision = onlineLoad,
            isLoading = false,
            isSuccess = false,
            errorMessage = "HTTP 404 Not Found"
        )
        assertEquals(
            BannerImageLoadState.FailedFallback("https://cdn.mbinfoware.in/banners/festive.webp", "HTTP 404 Not Found"),
            errorOutcome
        )

        // Offline cache miss -> resolves cleanly to OFFLINE_CACHE_MISS fallback
        val offlineMissOutcome = RemoteBannerImagePolicy.resolveOutcome(
            decision = offlineDecision,
            isLoading = false,
            isSuccess = false,
            errorMessage = null
        )
        assertEquals(
            BannerImageLoadState.FailedFallback("https://cdn.mbinfoware.in/banners/festive.webp", "OFFLINE_CACHE_MISS"),
            offlineMissOutcome
        )
    }
}
