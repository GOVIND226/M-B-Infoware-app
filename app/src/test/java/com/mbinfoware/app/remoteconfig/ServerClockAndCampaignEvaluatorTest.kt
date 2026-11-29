package com.mbinfoware.app.remoteconfig

import com.mbinfoware.app.data.remoteconfig.BannerActionRoute
import com.mbinfoware.app.data.remoteconfig.CampaignScheduleEvaluator
import com.mbinfoware.app.data.remoteconfig.CampaignStatus
import com.mbinfoware.app.data.remoteconfig.ClockEvaluation
import com.mbinfoware.app.data.remoteconfig.ClockSyncAttemptResult
import com.mbinfoware.app.data.remoteconfig.ClockTrustLevel
import com.mbinfoware.app.data.remoteconfig.ConfigSource
import com.mbinfoware.app.data.remoteconfig.DefaultStorefrontConfigs
import com.mbinfoware.app.data.remoteconfig.RemoteConfigCacheStore
import com.mbinfoware.app.data.remoteconfig.RemoteFeatureFlagsConfig
import com.mbinfoware.app.data.remoteconfig.RemoteThemeConfig
import com.mbinfoware.app.data.remoteconfig.ServerClockConfig
import com.mbinfoware.app.data.remoteconfig.ServerClockSynchronizer
import com.mbinfoware.app.data.remoteconfig.ServerTimeProbe
import com.mbinfoware.app.data.remoteconfig.StorefrontCampaign
import com.mbinfoware.app.data.remoteconfig.SystemClockProvider
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.IOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

class ServerClockAndCampaignEvaluatorTest {

    @Rule
    @JvmField
    val tempFolder = TemporaryFolder()

    private class FakeClockProvider(
        @Volatile var elapsedMs: Long,
        @Volatile var wallMs: Long,
        @Volatile var bootCountValue: Int = 7
    ) : SystemClockProvider {
        override fun elapsedRealtimeMs(): Long = elapsedMs
        override fun currentWallClockMs(): Long = wallMs
        override fun bootCount(): Int = bootCountValue
    }

    private val baseEpochMs = 1767225600000L // 2026-01-01T00:00:00Z
    private val oneHourMs = 3_600_000L
    private val oneDayMs = 24L * oneHourMs

    private fun campaign(
        id: String,
        priority: Int = 50,
        startOffsetHours: Long = 0,
        endOffsetHours: Long = 24,
        status: CampaignStatus = CampaignStatus.PUBLISHED,
        applyThemeOverride: Boolean = false,
        themeOverride: RemoteThemeConfig? = null,
        bannerEnabled: Boolean = true
    ): StorefrontCampaign = StorefrontCampaign(
        id = id,
        name = "Campaign $id",
        status = status,
        priority = priority,
        startAtEpochMs = baseEpochMs + startOffsetHours * oneHourMs,
        endAtEpochMs = baseEpochMs + endOffsetHours * oneHourMs,
        bannerEnabled = bannerEnabled,
        bannerEyebrow = "OFFER",
        bannerTitle = "Title $id",
        bannerSubtitle = "Subtitle $id",
        bannerCtaLabel = "Shop",
        bannerActionRoute = BannerActionRoute.SHOP_ALL,
        bannerImageUrl = "https://cdn.mbinfoware.in/campaigns/$id.webp",
        bannerBackgroundHex = "#1E3A8A",
        bannerTextHex = "#FFFFFF",
        applyThemeOverride = applyThemeOverride,
        themeOverride = themeOverride,
        updatedByUid = "admin_1",
        createdAtEpochMs = baseEpochMs,
        updatedAtEpochMs = baseEpochMs
    )

    @Test
    fun clockSync_measuresWriteRpcHalfRttSeparatelyFromReadRpcAndResistsWallClockTampering() = runTest {
        val fakeClock = FakeClockProvider(elapsedMs = 100_000L, wallMs = baseEpochMs)
        val sync = ServerClockSynchronizer(fakeClock)

        // Asymmetric two-step RPC: write takes 100ms (server stamps timestamp at midpoint +50ms),
        // subsequent Source.SERVER read takes 1000ms.
        // Accurate server time at read completion = serverEpoch + (100 / 2) + 1000 = serverEpoch + 1050ms!
        val twoStepResult = sync.synchronize(
            ServerTimeProbe.fromTwoStepRpc(
                performWrite = { fakeClock.elapsedMs += 100L },
                performReadServerEpochMs = {
                    fakeClock.elapsedMs += 1_000L
                    baseEpochMs + 10_000L
                }
            )
        )

        assertTrue(twoStepResult is ClockSyncAttemptResult.Synced)
        val synced = twoStepResult as ClockSyncAttemptResult.Synced
        assertEquals(baseEpochMs + 10_000L + 50L + 1_000L, synced.snapshot.serverEpochAtSyncMs)
        assertEquals(101_100L, synced.snapshot.syncedAtElapsedMs)
        assertEquals(1_100L, synced.snapshot.roundTripMs)
        assertEquals(ClockTrustLevel.SYNCED_FRESH, synced.evaluation.trustLevel)
        assertTrue(synced.evaluation.clockUsableForCampaigns)
        assertFalse(synced.evaluation.needsResync)

        // Advance monotonic time by 1 hour while user tampers wall clock backward by 30 days
        fakeClock.elapsedMs += oneHourMs
        fakeClock.wallMs = baseEpochMs - 30L * oneDayMs

        val evalBackwardTamper = sync.evaluateNow()
        assertEquals(baseEpochMs + 11_050L + oneHourMs, evalBackwardTamper.effectiveNowEpochMs)
        assertEquals(ClockTrustLevel.SYNCED_FRESH, evalBackwardTamper.trustLevel)
        assertTrue(evalBackwardTamper.clockUsableForCampaigns)

        // User tampers wall clock forward by 60 days — still immune!
        fakeClock.wallMs = baseEpochMs + 60L * oneDayMs
        val evalForwardTamper = sync.evaluateNow()
        assertEquals(baseEpochMs + 11_050L + oneHourMs, evalForwardTamper.effectiveNowEpochMs)
    }

    @Test
    fun clockSync_rebootPlusBackwardClockManipulation_neverResurrectsExpiredCampaign() = runTest {
        val cache = RemoteConfigCacheStore.forDirectory(tempFolder.newFolder("clock_reboot_backward"))
        val fakeClock = FakeClockProvider(elapsedMs = 500_000L, wallMs = baseEpochMs, bootCountValue = 10)
        val sync = ServerClockSynchronizer(fakeClock, persistence = cache)

        // Campaign was active [0h, 2h) and expired at +2h; device syncs at +5h (expired!)
        val expiredCampaign = campaign(id = "expired_flash", startOffsetHours = 0, endOffsetHours = 2)
        sync.synchronize(ServerTimeProbe.fromSingleRpc {
            fakeClock.elapsedMs += 40L
            Result.success(baseEpochMs + 5 * oneHourMs)
        })

        // Simulate device reboot + user rolling wall clock BACK into [0h, 2h) window (at +1h)
        fakeClock.bootCountValue = 11
        fakeClock.elapsedMs = 15_000L
        fakeClock.wallMs = baseEpochMs + oneHourMs

        val afterReboot = ServerClockSynchronizer(fakeClock, persistence = cache)
        val eval = afterReboot.evaluateNow()
        assertEquals(ClockTrustLevel.STALE_AFTER_REBOOT, eval.trustLevel)
        assertTrue(eval.rebootDetected)
        assertTrue(eval.needsResync)
        assertFalse("STALE_AFTER_REBOOT must ALWAYS be fail-closed for campaigns", eval.clockUsableForCampaigns)

        // Campaign MUST NOT resurrect; ordinary published storefront config still resolves normally!
        val resolved = CampaignScheduleEvaluator.resolveStorefrontConfig(
            published = DefaultStorefrontConfigs.BUNDLED_PUBLISHED,
            source = ConfigSource.LOCAL_CACHE,
            campaigns = listOf(expiredCampaign),
            clockEvaluation = eval
        )
        assertNull(resolved.activeCampaign)
        assertEquals(DefaultStorefrontConfigs.BUNDLED_CORE.theme, resolved.effectiveTheme)
        assertEquals(DefaultStorefrontConfigs.BUNDLED_CORE.hero, resolved.hero)
        assertNull(CampaignScheduleEvaluator.nextTransitionEpochMs(listOf(expiredCampaign), eval))
    }

    @Test
    fun clockSync_rebootPlusForwardClockManipulation_neverActivatesFutureCampaign() = runTest {
        val cache = RemoteConfigCacheStore.forDirectory(tempFolder.newFolder("clock_reboot_forward"))
        val fakeClock = FakeClockProvider(elapsedMs = 500_000L, wallMs = baseEpochMs, bootCountValue = 10)
        val sync = ServerClockSynchronizer(fakeClock, persistence = cache)

        // Future Diwali campaign starts 10 days from now
        val futureCampaign = campaign(id = "future_diwali", startOffsetHours = 240, endOffsetHours = 288)
        sync.synchronize(ServerTimeProbe.fromSingleRpc {
            fakeClock.elapsedMs += 40L
            Result.success(baseEpochMs + oneHourMs)
        })

        // Simulate device reboot + user setting device wall clock FORWARD by 11 days into future campaign!
        fakeClock.bootCountValue = 11
        fakeClock.elapsedMs = 12_000L
        fakeClock.wallMs = baseEpochMs + 260 * oneHourMs

        val afterReboot = ServerClockSynchronizer(fakeClock, persistence = cache)
        val eval = afterReboot.evaluateNow()
        assertEquals(ClockTrustLevel.STALE_AFTER_REBOOT, eval.trustLevel)
        assertFalse("STALE_AFTER_REBOOT must NEVER activate future campaigns via forward clock jump", eval.clockUsableForCampaigns)

        val resolved = CampaignScheduleEvaluator.resolveStorefrontConfig(
            published = DefaultStorefrontConfigs.BUNDLED_PUBLISHED,
            source = ConfigSource.LOCAL_CACHE,
            campaigns = listOf(futureCampaign),
            clockEvaluation = eval
        )
        assertNull(resolved.activeCampaign)
        assertEquals(DefaultStorefrontConfigs.BUNDLED_CORE.hero.headline, resolved.hero.headline)
    }

    @Test
    fun clockSync_unverifiedFloorOnly_neverActivatesCampaignsWhileBaseConfigStillRenders() {
        // Fresh install, never synced with server, even with valid device wall clock inside campaign window
        val fakeClock = FakeClockProvider(elapsedMs = 10_000L, wallMs = baseEpochMs + oneHourMs)
        val unsynced = ServerClockSynchronizer(fakeClock)
        unsynced.observeServerTimestampFloor(baseEpochMs)

        val eval = unsynced.evaluateNow()
        assertEquals(ClockTrustLevel.UNVERIFIED_FLOOR_ONLY, eval.trustLevel)
        assertTrue(eval.needsResync)
        assertFalse("UNVERIFIED_FLOOR_ONLY must NEVER activate scheduled campaigns", eval.clockUsableForCampaigns)

        val activeWindowCampaign = campaign(id = "untrusted_blocked", startOffsetHours = 0, endOffsetHours = 24)
        val resolved = CampaignScheduleEvaluator.resolveStorefrontConfig(
            published = DefaultStorefrontConfigs.BUNDLED_PUBLISHED,
            source = ConfigSource.BUNDLED_DEFAULT,
            campaigns = listOf(activeWindowCampaign),
            clockEvaluation = eval
        )
        assertNull(resolved.activeCampaign)
        assertEquals("#2563EB", resolved.effectiveTheme.primaryHex)
        assertNull(CampaignScheduleEvaluator.nextTransitionEpochMs(listOf(activeWindowCampaign), eval))
    }

    @Test
    fun clockSync_rejectsExcessiveWriteOrTotalRttAndPreservesExistingValidSnapshotOnFailure() = runTest {
        val fakeClock = FakeClockProvider(elapsedMs = 50_000L, wallMs = baseEpochMs)
        val sync = ServerClockSynchronizer(
            fakeClock,
            config = ServerClockConfig(maxAcceptableRttMs = 5_000L, maxAcceptableWriteRttMs = 2_000L)
        )

        val initial = sync.synchronize(ServerTimeProbe.fromSingleRpc {
            fakeClock.elapsedMs += 100L
            Result.success(baseEpochMs)
        })
        assertTrue(initial is ClockSyncAttemptResult.Synced)

        // Slow write RPC (> 2000ms) rejected
        val slowWrite = sync.synchronize(
            ServerTimeProbe.fromTwoStepRpc(
                performWrite = { fakeClock.elapsedMs += 2_500L },
                performReadServerEpochMs = {
                    fakeClock.elapsedMs += 100L
                    baseEpochMs + 500_000L
                }
            )
        )
        assertTrue(slowWrite is ClockSyncAttemptResult.Rejected)
        assertEquals(baseEpochMs + 50L, sync.currentSnapshot()?.serverEpochAtSyncMs)

        // Slow total RTT (> 5000ms) rejected
        val slowTotal = sync.synchronize(
            ServerTimeProbe.fromTwoStepRpc(
                performWrite = { fakeClock.elapsedMs += 500L },
                performReadServerEpochMs = {
                    fakeClock.elapsedMs += 5_000L
                    baseEpochMs + 999_999L
                }
            )
        )
        assertTrue(slowTotal is ClockSyncAttemptResult.Rejected)
        assertEquals(baseEpochMs + 50L, sync.currentSnapshot()?.serverEpochAtSyncMs)

        // Network failure keeps prior valid snapshot
        val failedProbe = sync.synchronize(ServerTimeProbe.fromSingleRpc { Result.failure(IOException("Offline")) })
        assertTrue(failedProbe is ClockSyncAttemptResult.Failed)
        assertEquals(baseEpochMs + 50L, sync.currentSnapshot()?.serverEpochAtSyncMs)
    }

    @Test
    fun clockSync_handlesSameBootStaleGracePeriodAndPostGraceFailClosed() = runTest {
        val fakeClock = FakeClockProvider(elapsedMs = 10_000L, wallMs = baseEpochMs)
        val sync = ServerClockSynchronizer(
            fakeClock,
            config = ServerClockConfig(
                maxSyncAgeMs = oneDayMs,
                maxOfflineMonotonicGraceMs = 3 * oneDayMs
            )
        )
        sync.synchronize(ServerTimeProbe.fromSingleRpc { Result.success(baseEpochMs) })

        val longCampaign = campaign(id = "multi_day", startOffsetHours = 0, endOffsetHours = 120)

        // 25 hours later (same boot): STALE_NEEDS_RESYNC, still within 3-day monotonic grace -> campaigns allowed
        fakeClock.elapsedMs += 25 * oneHourMs
        val staleWithinGrace = sync.evaluateNow()
        assertEquals(ClockTrustLevel.STALE_NEEDS_RESYNC, staleWithinGrace.trustLevel)
        assertTrue(staleWithinGrace.needsResync)
        assertTrue(staleWithinGrace.clockUsableForCampaigns)
        assertNotNull(CampaignScheduleEvaluator.selectWinningCampaign(listOf(longCampaign), staleWithinGrace))

        // 4 days later (same boot): exceeds offline grace window -> fail-closed!
        fakeClock.elapsedMs += 4 * oneDayMs
        val expiredGraceEval = sync.evaluateNow()
        assertEquals(ClockTrustLevel.STALE_NEEDS_RESYNC, expiredGraceEval.trustLevel)
        assertFalse(expiredGraceEval.clockUsableForCampaigns)
        assertNull(CampaignScheduleEvaluator.selectWinningCampaign(listOf(longCampaign), expiredGraceEval))
    }

    @Test
    fun clockSync_concurrentProbesAndFloorUpdates_areThreadSafeAndMonotonic() {
        val cache = RemoteConfigCacheStore.forDirectory(tempFolder.newFolder("clock_concurrent"))
        val elapsedCounter = AtomicLong(100_000L)
        val threadSafeClock = object : SystemClockProvider {
            override fun elapsedRealtimeMs(): Long = elapsedCounter.addAndGet(10L)
            override fun currentWallClockMs(): Long = baseEpochMs
            override fun bootCount(): Int = 4
        }
        val sync = ServerClockSynchronizer(threadSafeClock, persistence = cache)
        val pool = Executors.newFixedThreadPool(6)
        val startLatch = CountDownLatch(1)
        val doneLatch = CountDownLatch(6)
        val failures = AtomicInteger(0)

        try {
            // 3 threads running concurrent server clock syncs
            for (t in 0 until 3) {
                pool.submit {
                    try {
                        startLatch.await()
                        runBlocking {
                            for (i in 1..20) {
                                val res = sync.synchronize(ServerTimeProbe.fromSingleRpc {
                                    Result.success(baseEpochMs + (t * 100L + i) * 1000L)
                                })
                                if (res !is ClockSyncAttemptResult.Synced) failures.incrementAndGet()
                            }
                        }
                    } catch (_: Exception) {
                        failures.incrementAndGet()
                    } finally {
                        doneLatch.countDown()
                    }
                }
            }
            // 3 threads concurrently updating server floor & evaluating now
            for (t in 0 until 3) {
                pool.submit {
                    try {
                        startLatch.await()
                        for (i in 1..40) {
                            sync.observeServerTimestampFloor(baseEpochMs + 500_000L + i * 1000L)
                            val eval = sync.evaluateNow()
                            if (eval.effectiveNowEpochMs < baseEpochMs) failures.incrementAndGet()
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
            assertEquals(0, failures.get())
            val finalSnap = sync.currentSnapshot()
            assertNotNull(finalSnap)
            assertTrue(finalSnap!!.highestKnownServerEpochMs >= baseEpochMs + 540_000L)
        } finally {
            pool.shutdownNow()
        }
    }

    @Test
    fun campaignEvaluator_enforcesExactStartInclusiveEndExclusiveBoundariesAndDeterministicRanking() {
        val c = campaign(id = "flash_1", startOffsetHours = 2, endOffsetHours = 5)
        val start = baseEpochMs + 2 * oneHourMs
        val end = baseEpochMs + 5 * oneHourMs

        assertTrue(CampaignScheduleEvaluator.findActiveCampaigns(listOf(c), start - 1L).isEmpty())
        assertEquals(listOf(c), CampaignScheduleEvaluator.findActiveCampaigns(listOf(c), start))
        assertEquals(listOf(c), CampaignScheduleEvaluator.findActiveCampaigns(listOf(c), end - 1L))
        assertTrue(CampaignScheduleEvaluator.findActiveCampaigns(listOf(c), end).isEmpty())

        val lowPrio = campaign(id = "low", priority = 20, startOffsetHours = 0, endOffsetHours = 24)
        val highPrioOlderStart = campaign(id = "high_old", priority = 80, startOffsetHours = 0, endOffsetHours = 24)
        val highPrioNewerStartLonger = campaign(id = "high_new_b", priority = 80, startOffsetHours = 2, endOffsetHours = 24)
        val highPrioNewerStartShorterB = campaign(id = "high_flash_b", priority = 80, startOffsetHours = 2, endOffsetHours = 6)
        val highPrioNewerStartShorterA = campaign(id = "high_flash_a", priority = 80, startOffsetHours = 2, endOffsetHours = 6)
        val draftHigherPrio = campaign(id = "draft_100", priority = 100, startOffsetHours = 0, endOffsetHours = 24, status = CampaignStatus.DRAFT)
        val archivedHigherPrio = campaign(id = "arch_100", priority = 100, startOffsetHours = 0, endOffsetHours = 24, status = CampaignStatus.ARCHIVED)

        val now = baseEpochMs + 3 * oneHourMs
        val all = listOf(
            lowPrio, highPrioOlderStart, highPrioNewerStartLonger,
            highPrioNewerStartShorterB, highPrioNewerStartShorterA,
            draftHigherPrio, archivedHigherPrio
        )

        val liveRanked = CampaignScheduleEvaluator.findActiveCampaigns(all, now, includeDraftCampaigns = false)
        assertEquals(
            listOf("high_flash_a", "high_flash_b", "high_new_b", "high_old", "low"),
            liveRanked.map { it.id }
        )

        val previewRanked = CampaignScheduleEvaluator.findActiveCampaigns(all, now, includeDraftCampaigns = true)
        assertEquals("draft_100", previewRanked.first().id)
        assertFalse(previewRanked.any { it.id == "arch_100" })
    }

    @Test
    fun resolveStorefrontConfig_appliesCampaignOverridesRespectsKillSwitchAndBlocksUntrustedClock() {
        val festiveTheme = RemoteThemeConfig(primaryHex = "#991B1B", accentHex = "#B91C1C")
        val active = campaign(
            id = "festive",
            priority = 90,
            startOffsetHours = 0,
            endOffsetHours = 12,
            applyThemeOverride = true,
            themeOverride = festiveTheme
        )
        val trustedClock = ClockEvaluation(
            effectiveNowEpochMs = baseEpochMs + oneHourMs,
            trustLevel = ClockTrustLevel.SYNCED_FRESH,
            needsResync = false,
            rebootDetected = false,
            clockUsableForCampaigns = true,
            estimatedDriftFromWallClockMs = 0L
        )

        val resolved = CampaignScheduleEvaluator.resolveStorefrontConfig(
            published = DefaultStorefrontConfigs.BUNDLED_PUBLISHED,
            source = ConfigSource.REMOTE_PUBLISHED,
            campaigns = listOf(active),
            clockEvaluation = trustedClock
        )
        assertEquals(active, resolved.activeCampaign)
        assertEquals(festiveTheme, resolved.effectiveTheme)
        assertTrue(resolved.effectivePromoBanner.enabled)
        assertEquals("Title festive", resolved.effectivePromoBanner.title)

        // Feature flag promoBannerEnabled = false acts as global kill-switch
        val killSwitchedPublished = DefaultStorefrontConfigs.BUNDLED_PUBLISHED.copy(
            core = DefaultStorefrontConfigs.BUNDLED_CORE.copy(
                featureFlags = RemoteFeatureFlagsConfig(promoBannerEnabled = false)
            )
        )
        val resolvedKillSwitched = CampaignScheduleEvaluator.resolveStorefrontConfig(
            published = killSwitchedPublished,
            source = ConfigSource.REMOTE_PUBLISHED,
            campaigns = listOf(active),
            clockEvaluation = trustedClock
        )
        assertFalse(resolvedKillSwitched.effectivePromoBanner.enabled)

        // Untrusted clock prevents campaign activation AND returns null nextTransitionEpochMs
        val untrustedClock = trustedClock.copy(
            trustLevel = ClockTrustLevel.STALE_AFTER_REBOOT,
            clockUsableForCampaigns = false
        )
        val resolvedNoCampaign = CampaignScheduleEvaluator.resolveStorefrontConfig(
            published = DefaultStorefrontConfigs.BUNDLED_PUBLISHED,
            source = ConfigSource.LOCAL_CACHE,
            campaigns = listOf(active),
            clockEvaluation = untrustedClock
        )
        assertNull(resolvedNoCampaign.activeCampaign)
        assertEquals(DefaultStorefrontConfigs.BUNDLED_CORE.theme, resolvedNoCampaign.effectiveTheme)
        assertNull(CampaignScheduleEvaluator.nextTransitionEpochMs(listOf(active), untrustedClock))

        // Trusted next transition calculation
        val nextBoundary = CampaignScheduleEvaluator.nextTransitionEpochMs(listOf(active), trustedClock)
        assertEquals(baseEpochMs + 12 * oneHourMs, nextBoundary)
    }
}
