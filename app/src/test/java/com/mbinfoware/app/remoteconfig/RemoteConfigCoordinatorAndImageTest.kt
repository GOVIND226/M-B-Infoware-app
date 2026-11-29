package com.mbinfoware.app.remoteconfig

import com.mbinfoware.app.data.remoteconfig.BannerActionRoute
import com.mbinfoware.app.data.remoteconfig.BannerImageLoadState
import com.mbinfoware.app.data.remoteconfig.BannerImageRenderDecision
import com.mbinfoware.app.data.remoteconfig.CacheLoadResult
import com.mbinfoware.app.data.remoteconfig.CampaignStatus
import com.mbinfoware.app.data.remoteconfig.ClockTrustLevel
import com.mbinfoware.app.data.remoteconfig.ConfigPublishAction
import com.mbinfoware.app.data.remoteconfig.ConfigSource
import com.mbinfoware.app.data.remoteconfig.DefaultStorefrontConfigs
import com.mbinfoware.app.data.remoteconfig.DraftStorefrontConfig
import com.mbinfoware.app.data.remoteconfig.FirestoreDecodeResult
import com.mbinfoware.app.data.remoteconfig.RawCampaignDoc
import com.mbinfoware.app.data.remoteconfig.RemoteBannerImagePolicy
import com.mbinfoware.app.data.remoteconfig.RemoteCampaignsEvent
import com.mbinfoware.app.data.remoteconfig.RemoteConfigCacheStore
import com.mbinfoware.app.data.remoteconfig.RemoteConfigCoordinator
import com.mbinfoware.app.data.remoteconfig.RemoteConfigFirestoreMapper
import com.mbinfoware.app.data.remoteconfig.RemoteConfigRemoteDataSource
import com.mbinfoware.app.data.remoteconfig.RemotePublishedDocumentEvent
import com.mbinfoware.app.data.remoteconfig.RemoteThemeConfig
import com.mbinfoware.app.data.remoteconfig.ServerClockConfig
import com.mbinfoware.app.data.remoteconfig.ServerClockSynchronizer
import com.mbinfoware.app.data.remoteconfig.ServerTimeProbe
import com.mbinfoware.app.data.remoteconfig.StorefrontCampaign
import com.mbinfoware.app.data.remoteconfig.SystemClockProvider
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.onCompletion
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException
import java.util.concurrent.atomic.AtomicInteger

@OptIn(ExperimentalCoroutinesApi::class)
class RemoteConfigCoordinatorAndImageTest {

    @Rule
    @JvmField
    val tempFolder = TemporaryFolder()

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

        val missingKey = validPublishedMap().apply { remove("hero") }
        val resMissing = RemoteConfigFirestoreMapper.decodePublishedConfig(missingKey)
        assertTrue(resMissing is FirestoreDecodeResult.Failure && resMissing.code == "MISSING_FIELD")

        val extraKey = validPublishedMap().apply { put("unlistedField", "x") }
        val resExtra = RemoteConfigFirestoreMapper.decodePublishedConfig(extraKey)
        assertTrue(resExtra is FirestoreDecodeResult.Failure && resExtra.code == "UNEXPECTED_FIELD")

        val badSchema = validPublishedMap(schemaVersion = 3)
        val resSchema = RemoteConfigFirestoreMapper.decodePublishedConfig(badSchema)
        assertTrue(resSchema is FirestoreDecodeResult.Failure && resSchema.code == "UNSUPPORTED_SCHEMA")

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
    fun coordinator_bootstrapsSafelyFromRealDiskCacheAndPreservesLastKnownValid() {
        val dir = tempFolder.newFolder("coord_bootstrap")
        val cache = RemoteConfigCacheStore.forDirectory(dir)
        val clock = FakeClock(wallMs = baseEpochMs + 10_000L)
        val sync = ServerClockSynchronizer(clock, persistence = cache)

        val coordinator = RemoteConfigCoordinator(cache, sync)
        assertEquals(ConfigSource.BUNDLED_DEFAULT, coordinator.state.value.resolved.source)
        assertEquals("#2563EB", coordinator.state.value.resolved.effectiveTheme.primaryHex)

        val accepted = coordinator.ingestRemotePublishedMap(
            validPublishedMap(version = 2, primaryHex = "#1E40AF", headline = "Version 2 Headline")
        )
        assertTrue(accepted)
        assertEquals(2, coordinator.state.value.resolved.publishedVersion)
        assertEquals(ConfigSource.REMOTE_PUBLISHED, coordinator.state.value.resolved.source)
        assertEquals("Version 2 Headline", coordinator.state.value.resolved.hero.headline)
        assertNull(coordinator.state.value.lastValidationRejection)

        val rejectedSchema = coordinator.ingestRemotePublishedMap(validPublishedMap(version = 3, schemaVersion = 9))
        assertFalse(rejectedSchema)
        assertEquals(2, coordinator.state.value.resolved.publishedVersion)
        assertEquals("Version 2 Headline", coordinator.state.value.resolved.hero.headline)
        assertNotNull(coordinator.state.value.lastValidationRejection)

        coordinator.handleRemoteError(IOException("No internet"))
        assertTrue(coordinator.state.value.offlineOrDegraded)
        assertEquals(2, coordinator.state.value.resolved.publishedVersion)

        // Corrupt both primary and backup files on disk -> cold restart falls back cleanly to BUNDLED_DEFAULT
        File(dir, RemoteConfigCacheStore.FILE_PUBLISHED_PRIMARY).writeText("{corrupt")
        File(dir, RemoteConfigCacheStore.FILE_PUBLISHED_BACKUP).writeText("{corrupt_backup")
        val corruptedRestart = RemoteConfigCoordinator(cache, ServerClockSynchronizer(clock))
        assertTrue(corruptedRestart.state.value.cacheCorruptionDetected)
        assertEquals(ConfigSource.BUNDLED_DEFAULT, corruptedRestart.state.value.resolved.source)
    }

    @Test
    fun coordinator_handlesPendingWriteSnapshotsWithoutFalseErrorAndWithoutPollutingClockFloorOrCache() {
        val dir = tempFolder.newFolder("coord_pending")
        val cache = RemoteConfigCacheStore.forDirectory(dir)
        // Wall clock manipulated +5 years into future; pending estimate timestamp reflects future device clock
        val futureEstimateMs = baseEpochMs + 5L * 365L * 24L * oneHourMs
        val clock = FakeClock(wallMs = futureEstimateMs)
        val sync = ServerClockSynchronizer(clock, persistence = cache)
        val coordinator = RemoteConfigCoordinator(cache, sync)

        val acceptedPending = coordinator.ingestRemotePublishedMap(
            rawMap = validPublishedMap(version = 2, headline = "Pending Local Publish", publishedAtMs = futureEstimateMs),
            isFromFirestoreCache = false,
            hasPendingWrites = true
        )
        assertTrue("Pending estimated snapshot must not produce false MISSING_FIELD rejection", acceptedPending)
        assertNull(coordinator.state.value.lastValidationRejection)
        assertEquals("Pending Local Publish", coordinator.state.value.resolved.hero.headline)

        // Must NOT have polluted clock floor or persisted unconfirmed pending write to disk cache
        assertEquals(CacheLoadResult.Empty, cache.loadPublishedConfig())
        // Reset wall clock to real time: floor must NOT have been locked to futureEstimateMs!
        clock.wallMs = baseEpochMs + 1000L
        assertEquals(baseEpochMs + 1000L, sync.evaluateNow().effectiveNowEpochMs)
    }

    @Test
    fun coordinator_endToEndStreamSyncsClockActivatesAndExpiresScheduledCampaign() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val cache = RemoteConfigCacheStore.forDirectory(tempFolder.newFolder("coord_e2e"), ioDispatcher = dispatcher)
        val fakeClock = FakeClock(elapsedMs = 200_000L, wallMs = baseEpochMs - 5 * oneHourMs)
        val sync = ServerClockSynchronizer(fakeClock, persistence = cache)
        val coordinator = RemoteConfigCoordinator(cache, sync, ioDispatcher = dispatcher)

        val publishedFlow = MutableSharedFlow<RemotePublishedDocumentEvent>(replay = 1)
        val campaignsFlow = MutableSharedFlow<RemoteCampaignsEvent>(replay = 1)

        val fakeDataSource = object : RemoteConfigRemoteDataSource {
            override fun observePublishedDocument(): Flow<RemotePublishedDocumentEvent> = publishedFlow
            override fun observePublishedCampaignDocuments(): Flow<RemoteCampaignsEvent> = campaignsFlow
            override fun serverTimeProbe(): ServerTimeProbe = ServerTimeProbe.fromSingleRpc {
                fakeClock.elapsedMs += 60L
                Result.success(baseEpochMs + oneHourMs)
            }
        }

        coordinator.startObserving(this, fakeDataSource)
        try {
            publishedFlow.emit(RemotePublishedDocumentEvent.Document(validPublishedMap(version = 4), isFromFirestoreCache = false))
            campaignsFlow.emit(
                RemoteCampaignsEvent.Snapshot(
                    documents = listOf(
                        RawCampaignDoc("valid_flash", validCampaignMap(startMs = baseEpochMs, endMs = baseEpochMs + 2 * oneHourMs)),
                        RawCampaignDoc("bad_campaign", validCampaignMap().apply { put("priority", 999L) })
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

            // Advance monotonic clock past endAt -> expired campaign cleared immediately
            fakeClock.elapsedMs += (1.5 * oneHourMs).toLong()
            coordinator.reevaluateSchedule()

            val stateExpired = coordinator.state.value
            assertNull("Expired campaign must be cleared immediately", stateExpired.resolved.activeCampaign)
            assertEquals("Save on Laser Printers", stateExpired.resolved.effectivePromoBanner.title)
        } finally {
            coordinator.stopObserving()
        }
    }

    @Test
    fun coordinator_deduplicatesAndCleansUpListenersOnRepeatedStartAndStop() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val cache = RemoteConfigCacheStore.forDirectory(tempFolder.newFolder("coord_listeners"), ioDispatcher = dispatcher)
        val fakeClock = FakeClock(elapsedMs = 10_000L, wallMs = baseEpochMs)
        val sync = ServerClockSynchronizer(fakeClock, persistence = cache)
        val coordinator = RemoteConfigCoordinator(cache, sync, ioDispatcher = dispatcher)

        val activePublishedListeners = AtomicInteger(0)
        val activeCampaignListeners = AtomicInteger(0)
        val publishedFlow = MutableSharedFlow<RemotePublishedDocumentEvent>()
        val campaignsFlow = MutableSharedFlow<RemoteCampaignsEvent>()

        val fakeDataSource = object : RemoteConfigRemoteDataSource {
            override fun observePublishedDocument(): Flow<RemotePublishedDocumentEvent> =
                publishedFlow
                    .onStart { activePublishedListeners.incrementAndGet() }
                    .onCompletion { activePublishedListeners.decrementAndGet() }

            override fun observePublishedCampaignDocuments(): Flow<RemoteCampaignsEvent> =
                campaignsFlow
                    .onStart { activeCampaignListeners.incrementAndGet() }
                    .onCompletion { activeCampaignListeners.decrementAndGet() }

            override fun serverTimeProbe(): ServerTimeProbe = ServerTimeProbe.fromSingleRpc {
                Result.success(baseEpochMs + oneHourMs)
            }
        }

        // Calling startObserving multiple times must cancel prior listeners so only 1 active pair remains
        coordinator.startObserving(this, fakeDataSource)
        advanceUntilIdle()
        assertEquals(1, activePublishedListeners.get())
        assertEquals(1, activeCampaignListeners.get())

        coordinator.startObserving(this, fakeDataSource)
        advanceUntilIdle()
        assertEquals(1, activePublishedListeners.get())
        assertEquals(1, activeCampaignListeners.get())

        coordinator.stopObserving()
        advanceUntilIdle()
        assertEquals(0, activePublishedListeners.get())
        assertEquals(0, activeCampaignListeners.get())
    }

    @Test
    fun coordinator_resynchronizesClockAutomaticallyOnReconnectSignInRebootAndStaleAge() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val cache = RemoteConfigCacheStore.forDirectory(tempFolder.newFolder("coord_resync"), ioDispatcher = dispatcher)
        val fakeClock = FakeClock(elapsedMs = 100_000L, wallMs = baseEpochMs, bootCountValue = 2)
        val sync = ServerClockSynchronizer(
            fakeClock,
            persistence = cache,
            config = ServerClockConfig(maxSyncAgeMs = 24 * oneHourMs, maxOfflineMonotonicGraceMs = 72 * oneHourMs)
        )
        val coordinator = RemoteConfigCoordinator(cache, sync, ioDispatcher = dispatcher)

        val publishedFlow = MutableSharedFlow<RemotePublishedDocumentEvent>(replay = 1)
        val campaignsFlow = MutableSharedFlow<RemoteCampaignsEvent>(replay = 1)
        var probeAvailable = false
        val probeCalls = AtomicInteger(0)

        val fakeDataSource = object : RemoteConfigRemoteDataSource {
            override fun observePublishedDocument(): Flow<RemotePublishedDocumentEvent> = publishedFlow
            override fun observePublishedCampaignDocuments(): Flow<RemoteCampaignsEvent> = campaignsFlow
            override fun serverTimeProbe(): ServerTimeProbe = ServerTimeProbe.fromSingleRpc {
                probeCalls.incrementAndGet()
                if (!probeAvailable) {
                    Result.failure(IOException("Signed out / Offline"))
                } else {
                    fakeClock.elapsedMs += 20L
                    Result.success(baseEpochMs + oneHourMs)
                }
            }
        }

        coordinator.startObserving(this, fakeDataSource)
        try {
            // Campaign is inside [0h, 2h), but initial probe failed (offline/signed-out) -> fail-closed!
            campaignsFlow.emit(
                RemoteCampaignsEvent.Snapshot(
                    documents = listOf(RawCampaignDoc("live_offer", validCampaignMap(startMs = baseEpochMs, endMs = baseEpochMs + 2 * oneHourMs))),
                    isFromFirestoreCache = true
                )
            )
            advanceUntilIdle()
            assertEquals(ClockTrustLevel.UNVERIFIED_FLOOR_ONLY, coordinator.state.value.clockEvaluation.trustLevel)
            assertNull("Must fail-closed before sign-in/reconnect clock sync", coordinator.state.value.resolved.activeCampaign)

            // User signs in & network reconnects -> automatic resync activates campaign!
            probeAvailable = true
            coordinator.onUserSignedIn()
            advanceUntilIdle()
            assertEquals(ClockTrustLevel.SYNCED_FRESH, coordinator.state.value.clockEvaluation.trustLevel)
            assertEquals("live_offer", coordinator.state.value.resolved.activeCampaign?.id)

            // Simulate >24h staleness + foreground resume -> triggers automatic resync
            val callsBeforeStale = probeCalls.get()
            fakeClock.elapsedMs += 25 * oneHourMs
            coordinator.onAppForegrounded()
            advanceUntilIdle()
            assertTrue("Expected automatic resync after >24h staleness", probeCalls.get() > callsBeforeStale)
            assertEquals(ClockTrustLevel.SYNCED_FRESH, coordinator.state.value.clockEvaluation.trustLevel)

            // Simulate reboot + network reconnect -> recovers from STALE_AFTER_REBOOT
            val callsBeforeReboot = probeCalls.get()
            fakeClock.bootCountValue = 3
            fakeClock.elapsedMs = 5_000L
            coordinator.reevaluateSchedule()
            assertEquals(ClockTrustLevel.STALE_AFTER_REBOOT, coordinator.state.value.clockEvaluation.trustLevel)
            assertNull(coordinator.state.value.resolved.activeCampaign)

            coordinator.onNetworkReconnected()
            advanceUntilIdle()
            assertTrue(probeCalls.get() > callsBeforeReboot)
            assertEquals(ClockTrustLevel.SYNCED_FRESH, coordinator.state.value.clockEvaluation.trustLevel)
            assertEquals("live_offer", coordinator.state.value.resolved.activeCampaign?.id)
        } finally {
            coordinator.stopObserving()
        }
    }

    // =========================================================================
    // Coil Remote Banner Image Policy Tests (Failures & Reachable Offline Miss)
    // =========================================================================

    @Test
    fun bannerImagePolicy_enforcesHttpsPrivateHostBlockingAndReachableOfflineCacheMiss() {
        assertEquals(
            BannerImageRenderDecision.FallbackOnly("EMPTY_URL"),
            RemoteBannerImagePolicy.decide("", isOffline = false)
        )
        assertEquals(
            BannerImageRenderDecision.FallbackOnly("INVALID_OR_INSECURE_URL"),
            RemoteBannerImagePolicy.decide("http://cdn.mbinfoware.in/banner.png", isOffline = false)
        )
        assertEquals(
            BannerImageRenderDecision.FallbackOnly("INVALID_OR_INSECURE_URL"),
            RemoteBannerImagePolicy.decide("https://127.0.0.1/banner.png", isOffline = false)
        )
        assertEquals(
            BannerImageRenderDecision.FallbackOnly("INVALID_OR_INSECURE_URL"),
            RemoteBannerImagePolicy.decide("https://169.254.169.254/latest/meta-data/", isOffline = false)
        )

        val onlineLoad = RemoteBannerImagePolicy.decide(
            "  https://cdn.mbinfoware.in/banners/festive.webp  ",
            isOffline = false
        ) as BannerImageRenderDecision.LoadWithFallback
        assertEquals("https://cdn.mbinfoware.in/banners/festive.webp", onlineLoad.sanitizedUrl)
        assertTrue(onlineLoad.allowNetworkFetch)

        val offlineDecision = RemoteBannerImagePolicy.decide(
            "https://cdn.mbinfoware.in/banners/festive.webp",
            isOffline = true
        ) as BannerImageRenderDecision.LoadWithFallback
        assertFalse(offlineDecision.allowNetworkFetch)
        assertTrue(offlineDecision.allowDiskCacheRead)
        assertFalse(offlineDecision.allowDiskCacheWrite)

        // Online failure emits actual error reason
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

        // Offline cache miss MUST resolve to OFFLINE_CACHE_MISS even when Coil provides a non-null throwable message!
        val offlineMissWithCoilMsg = RemoteBannerImagePolicy.resolveOutcome(
            decision = offlineDecision,
            isLoading = false,
            isSuccess = false,
            errorMessage = "HTTP 504 Unsatisfiable Request (only-if-cached)"
        )
        assertEquals(
            BannerImageLoadState.FailedFallback("https://cdn.mbinfoware.in/banners/festive.webp", "OFFLINE_CACHE_MISS"),
            offlineMissWithCoilMsg
        )
    }
}
