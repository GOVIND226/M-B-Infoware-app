package com.mbinfoware.app.remoteconfig

import com.mbinfoware.app.data.remoteconfig.BannerActionRoute
import com.mbinfoware.app.data.remoteconfig.CampaignScheduleEvaluator
import com.mbinfoware.app.data.remoteconfig.CampaignStatus
import com.mbinfoware.app.data.remoteconfig.ClockEvaluation
import com.mbinfoware.app.data.remoteconfig.ClockSyncAttemptResult
import com.mbinfoware.app.data.remoteconfig.ClockTrustLevel
import com.mbinfoware.app.data.remoteconfig.ConfigSource
import com.mbinfoware.app.data.remoteconfig.DefaultStorefrontConfigs
import com.mbinfoware.app.data.remoteconfig.InMemoryKeyValueStore
import com.mbinfoware.app.data.remoteconfig.RemoteConfigCacheStore
import com.mbinfoware.app.data.remoteconfig.RemoteFeatureFlagsConfig
import com.mbinfoware.app.data.remoteconfig.RemoteThemeConfig
import com.mbinfoware.app.data.remoteconfig.ServerClockConfig
import com.mbinfoware.app.data.remoteconfig.ServerClockSynchronizer
import com.mbinfoware.app.data.remoteconfig.ServerTimeProbe
import com.mbinfoware.app.data.remoteconfig.StorefrontCampaign
import com.mbinfoware.app.data.remoteconfig.SystemClockProvider
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class ServerClockAndCampaignEvaluatorTest {

    private class FakeClockProvider(
        var elapsedMs: Long,
        var wallMs: Long,
        var bootCountValue: Int = 7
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
    fun clockSync_appliesHalfRttCompensationAndResistsWallClockTampering() = runTest {
        val fakeClock = FakeClockProvider(elapsedMs = 100_000L, wallMs = baseEpochMs)
        val sync = ServerClockSynchronizer(fakeClock)

        val result = sync.synchronize(ServerTimeProbe {
            fakeClock.elapsedMs += 200L // 200ms RTT
            Result.success(baseEpochMs + 10_000L)
        })

        assertTrue(result is ClockSyncAttemptResult.Synced)
        val synced = result as ClockSyncAttemptResult.Synced
        // Expected adjusted server time = server + rtt/2 = base + 10_000 + 100
        assertEquals(baseEpochMs + 10_100L, synced.snapshot.serverEpochAtSyncMs)
        assertEquals(ClockTrustLevel.SYNCED_FRESH, synced.evaluation.trustLevel)
        assertFalse(synced.evaluation.needsResync)

        // Advance monotonic time by 1 hour while user tampers device wall clock backward by 30 days
        fakeClock.elapsedMs += oneHourMs
        fakeClock.wallMs = baseEpochMs - 30L * oneDayMs

        val evalBackwardTamper = sync.evaluateNow()
        assertEquals(baseEpochMs + 10_100L + oneHourMs, evalBackwardTamper.effectiveNowEpochMs)
        assertEquals(ClockTrustLevel.SYNCED_FRESH, evalBackwardTamper.trustLevel)
        assertTrue(evalBackwardTamper.clockUsableForCampaigns)

        // User tampers device wall clock forward by 60 days — still immune!
        fakeClock.wallMs = baseEpochMs + 60L * oneDayMs
        val evalForwardTamper = sync.evaluateNow()
        assertEquals(baseEpochMs + 10_100L + oneHourMs, evalForwardTamper.effectiveNowEpochMs)
    }

    @Test
    fun clockSync_rejectsExcessiveRttAndPreservesExistingValidSnapshotOnFailure() = runTest {
        val fakeClock = FakeClockProvider(elapsedMs = 50_000L, wallMs = baseEpochMs)
        val sync = ServerClockSynchronizer(fakeClock, config = ServerClockConfig(maxAcceptableRttMs = 5_000L))

        val initial = sync.synchronize(ServerTimeProbe {
            fakeClock.elapsedMs += 100L
            Result.success(baseEpochMs)
        })
        assertTrue(initial is ClockSyncAttemptResult.Synced)

        // Slow probe (> 5000ms RTT) must be rejected and NOT overwrite prior valid snapshot
        val slowProbe = sync.synchronize(ServerTimeProbe {
            fakeClock.elapsedMs += 12_000L
            Result.success(baseEpochMs + 999_999L)
        })
        assertTrue(slowProbe is ClockSyncAttemptResult.Rejected)
        assertEquals(baseEpochMs + 50L, sync.currentSnapshot()?.serverEpochAtSyncMs)

        // Network failure must return Failed and keep prior valid snapshot
        val failedProbe = sync.synchronize(ServerTimeProbe { Result.failure(IOException("Offline")) })
        assertTrue(failedProbe is ClockSyncAttemptResult.Failed)
        assertEquals(baseEpochMs + 50L, sync.currentSnapshot()?.serverEpochAtSyncMs)
    }

    @Test
    fun clockSync_detectsRebootViaBootCountAndViaElapsedResetAndEnforcesServerFloor() = runTest {
        val cache = RemoteConfigCacheStore(InMemoryKeyValueStore())
        val fakeClock = FakeClockProvider(elapsedMs = 500_000L, wallMs = baseEpochMs, bootCountValue = 10)
        val sync = ServerClockSynchronizer(fakeClock, persistence = cache)

        sync.synchronize(ServerTimeProbe {
            fakeClock.elapsedMs += 40L
            Result.success(baseEpochMs + 5 * oneHourMs)
        })

        // Process restart WITHOUT reboot -> preserves SYNCED_FRESH
        val afterProcessRestart = ServerClockSynchronizer(fakeClock, persistence = cache)
        val evalRestart = afterProcessRestart.evaluateNow()
        assertEquals(ClockTrustLevel.SYNCED_FRESH, evalRestart.trustLevel)
        assertFalse(evalRestart.rebootDetected)

        // Simulate device reboot: bootCount increments and elapsedRealtime resets to 15_000ms
        // User also sets wall clock backward by 10 days after reboot to try resurrecting an expired promo
        fakeClock.bootCountValue = 11
        fakeClock.elapsedMs = 15_000L
        fakeClock.wallMs = baseEpochMs - 10L * oneDayMs

        val evalReboot = afterProcessRestart.evaluateNow()
        assertEquals(ClockTrustLevel.STALE_AFTER_REBOOT, evalReboot.trustLevel)
        assertTrue(evalReboot.rebootDetected)
        assertTrue(evalReboot.needsResync)
        // Server floor guarantees effective time cannot move earlier than last known server epoch!
        assertEquals(baseEpochMs + 5 * oneHourMs + 20L, evalReboot.effectiveNowEpochMs)

        // Also test reboot detection when bootCount is unavailable (-1) via elapsedRealtime regression
        val noBootCountClock = FakeClockProvider(elapsedMs = 800_000L, wallMs = baseEpochMs, bootCountValue = -1)
        val syncNoBoot = ServerClockSynchronizer(noBootCountClock)
        syncNoBoot.synchronize(ServerTimeProbe { Result.success(baseEpochMs + oneHourMs) })
        noBootCountClock.elapsedMs = 5_000L // reset after reboot
        val evalRegression = syncNoBoot.evaluateNow()
        assertEquals(ClockTrustLevel.STALE_AFTER_REBOOT, evalRegression.trustLevel)
        assertTrue(evalRegression.rebootDetected)
    }

    @Test
    fun clockSync_handlesStaleAgeAndBrokenUnverifiedClock() = runTest {
        val fakeClock = FakeClockProvider(elapsedMs = 10_000L, wallMs = baseEpochMs)
        val sync = ServerClockSynchronizer(
            fakeClock,
            config = ServerClockConfig(
                maxSyncAgeMs = oneDayMs,
                maxOfflineMonotonicGraceMs = 3 * oneDayMs
            )
        )
        sync.synchronize(ServerTimeProbe { Result.success(baseEpochMs) })

        // 25 hours later: stale needs resync, still usable within 3-day grace
        fakeClock.elapsedMs += 25 * oneHourMs
        val staleEval = sync.evaluateNow()
        assertEquals(ClockTrustLevel.STALE_NEEDS_RESYNC, staleEval.trustLevel)
        assertTrue(staleEval.needsResync)
        assertTrue(staleEval.clockUsableForCampaigns)

        // 4 days later: exceeds offline grace window -> unusable for scheduled campaigns
        fakeClock.elapsedMs += 4 * oneDayMs
        val expiredGraceEval = sync.evaluateNow()
        assertFalse(expiredGraceEval.clockUsableForCampaigns)

        // Never-synced broken device clock (year 1970) with no server floor -> unusable
        val brokenClock = FakeClockProvider(elapsedMs = 1_000L, wallMs = 5_000L)
        val unsynced = ServerClockSynchronizer(brokenClock)
        assertFalse(unsynced.evaluateNow().clockUsableForCampaigns)
    }

    @Test
    fun campaignEvaluator_enforcesExactStartInclusiveEndExclusiveBoundaries() {
        val c = campaign(id = "flash_1", startOffsetHours = 2, endOffsetHours = 5)
        val start = baseEpochMs + 2 * oneHourMs
        val end = baseEpochMs + 5 * oneHourMs

        assertTrue(CampaignScheduleEvaluator.findActiveCampaigns(listOf(c), start - 1L).isEmpty())
        assertEquals(listOf(c), CampaignScheduleEvaluator.findActiveCampaigns(listOf(c), start))
        assertEquals(listOf(c), CampaignScheduleEvaluator.findActiveCampaigns(listOf(c), end - 1L))
        assertTrue(CampaignScheduleEvaluator.findActiveCampaigns(listOf(c), end).isEmpty())
        assertTrue(CampaignScheduleEvaluator.findActiveCampaigns(listOf(c), end + 1000L).isEmpty())
    }

    @Test
    fun campaignEvaluator_resolvesOverlappingPrioritiesAndDeterministicTieBreakers() {
        val lowPrio = campaign(id = "low", priority = 20, startOffsetHours = 0, endOffsetHours = 24)
        val highPrioOlderStart = campaign(id = "high_old", priority = 80, startOffsetHours = 0, endOffsetHours = 24)
        val highPrioNewerStartLonger = campaign(id = "high_new_b", priority = 80, startOffsetHours = 2, endOffsetHours = 24)
        val highPrioNewerStartShorterB = campaign(id = "high_flash_b", priority = 80, startOffsetHours = 2, endOffsetHours = 6)
        val highPrioNewerStartShorterA = campaign(id = "high_flash_a", priority = 80, startOffsetHours = 2, endOffsetHours = 6)
        val draftHigherPrio = campaign(id = "draft_100", priority = 100, startOffsetHours = 0, endOffsetHours = 24, status = CampaignStatus.DRAFT)
        val archivedHigherPrio = campaign(id = "arch_100", priority = 100, startOffsetHours = 0, endOffsetHours = 24, status = CampaignStatus.ARCHIVED)

        val now = baseEpochMs + 3 * oneHourMs
        val all = listOf(
            lowPrio,
            highPrioOlderStart,
            highPrioNewerStartLonger,
            highPrioNewerStartShorterB,
            highPrioNewerStartShorterA,
            draftHigherPrio,
            archivedHigherPrio
        )

        val liveRanked = CampaignScheduleEvaluator.findActiveCampaigns(all, now, includeDraftCampaigns = false)
        assertEquals(
            listOf("high_flash_a", "high_flash_b", "high_new_b", "high_old", "low"),
            liveRanked.map { it.id }
        )

        // In admin preview mode (includeDraftCampaigns = true), DRAFT participates but ARCHIVED still excluded
        val previewRanked = CampaignScheduleEvaluator.findActiveCampaigns(all, now, includeDraftCampaigns = true)
        assertEquals("draft_100", previewRanked.first().id)
        assertFalse(previewRanked.any { it.id == "arch_100" })
    }

    @Test
    fun resolveStorefrontConfig_appliesCampaignOverridesRespectsKillSwitchAndBlocksUnusableClock() {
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

        // Unusable clock prevents any campaign activation
        val unusableClock = trustedClock.copy(clockUsableForCampaigns = false)
        val resolvedNoCampaign = CampaignScheduleEvaluator.resolveStorefrontConfig(
            published = DefaultStorefrontConfigs.BUNDLED_PUBLISHED,
            source = ConfigSource.LOCAL_CACHE,
            campaigns = listOf(active),
            clockEvaluation = unusableClock
        )
        assertNull(resolvedNoCampaign.activeCampaign)
        assertEquals(DefaultStorefrontConfigs.BUNDLED_CORE.theme, resolvedNoCampaign.effectiveTheme)

        // Next transition calculation
        val nextBoundary = CampaignScheduleEvaluator.nextTransitionEpochMs(listOf(active), baseEpochMs + oneHourMs)
        assertEquals(baseEpochMs + 12 * oneHourMs, nextBoundary)
    }
}
