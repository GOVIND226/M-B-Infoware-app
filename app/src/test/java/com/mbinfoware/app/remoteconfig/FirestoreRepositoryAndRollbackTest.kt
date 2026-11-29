package com.mbinfoware.app.remoteconfig

import com.mbinfoware.app.data.remoteconfig.ClockSyncAttemptResult
import com.mbinfoware.app.data.remoteconfig.ConfigPublishAction
import com.mbinfoware.app.data.remoteconfig.FirestoreDecodeResult
import com.mbinfoware.app.data.remoteconfig.FirestoreRemoteConfigRepository
import com.mbinfoware.app.data.remoteconfig.RemoteConfigFirestoreMapper
import com.mbinfoware.app.data.remoteconfig.ServerClockSynchronizer
import com.mbinfoware.app.data.remoteconfig.ServerTimeProbe
import com.mbinfoware.app.data.remoteconfig.SystemClockProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class FirestoreRepositoryAndRollbackTest {

    private val baseEpochMs = 1767225600000L // 2026-01-01T00:00:00Z

    private class FakeClock(
        var elapsedMs: Long = 10_000L,
        var wallMs: Long = 1767225600000L,
        var boot: Int = 5
    ) : SystemClockProvider {
        override fun elapsedRealtimeMs(): Long = elapsedMs
        override fun currentWallClockMs(): Long = wallMs
        override fun bootCount(): Int = boot
    }

    @Test
    fun serverTimeProbe_timesOutGracefullyWhenOfflineAndRethrowsExternalCancellation() = runTest {
        val fakeClock = FakeClock()

        // 1. Simulated offline write that hangs indefinitely -> times out cleanly with TimeoutCancellationException
        //    wrapped in Result.failure WITHOUT cancelling the caller's coroutine!
        val hungDeferred = CompletableDeferred<Unit>()
        val timeoutResult = FirestoreRemoteConfigRepository.executeBoundedTwoStepClockProbe(
            timeoutMs = 1_500L,
            clockProvider = fakeClock,
            performWrite = { hungDeferred.await() },
            performReadServerEpochMs = { baseEpochMs }
        )
        assertTrue("Expected failure on offline write timeout", timeoutResult.isFailure)
        assertTrue(
            "Expected TimeoutCancellationException, got ${timeoutResult.exceptionOrNull()}",
            timeoutResult.exceptionOrNull() is TimeoutCancellationException
        )

        // Verify ServerClockSynchronizer also treats probe timeout as ClockSyncAttemptResult.Failed (no crash/cancel!)
        val sync = ServerClockSynchronizer(fakeClock)
        val syncTimeoutAttempt = sync.synchronize(ServerTimeProbe { clock ->
            FirestoreRemoteConfigRepository.executeBoundedTwoStepClockProbe(
                timeoutMs = 1_000L,
                clockProvider = clock,
                performWrite = { delay(10_000L) },
                performReadServerEpochMs = { baseEpochMs }
            )
        })
        assertTrue(syncTimeoutAttempt is ClockSyncAttemptResult.Failed)
        assertTrue((syncTimeoutAttempt as ClockSyncAttemptResult.Failed).error is TimeoutCancellationException)

        // 2. External cancellation on caller coroutine MUST propagate CancellationException (never swallowed!)
        val externalJob = async {
            FirestoreRemoteConfigRepository.executeBoundedTwoStepClockProbe(
                timeoutMs = 30_000L,
                clockProvider = fakeClock,
                performWrite = { delay(20_000L) },
                performReadServerEpochMs = { baseEpochMs }
            )
        }
        delay(100L)
        externalJob.cancel()
        try {
            externalJob.await()
            fail("Expected external CancellationException to propagate")
        } catch (_: CancellationException) {
            // Expected structured concurrency cancellation
        }
    }

    @Test
    fun createdAtResolution_preservesExistingTimestampAndFailsSafelyWhenMissing() {
        val existingTimestamp = "SERVER_CREATED_AT_TOKEN"

        // New document -> null (triggers FieldValue.serverTimestamp())
        val createRes = FirestoreRemoteConfigRepository.resolveExistingCreatedAt(
            exists = false,
            rawCreatedAt = null,
            documentLabel = "draft"
        )
        assertTrue(createRes.isSuccess)
        assertNull(createRes.getOrNull())

        // Existing document with createdAt -> preserved verbatim
        val updateRes = FirestoreRemoteConfigRepository.resolveExistingCreatedAt(
            exists = true,
            rawCreatedAt = existingTimestamp,
            documentLabel = "campaign 'diwali'"
        )
        assertTrue(updateRes.isSuccess)
        assertEquals(existingTimestamp, updateRes.getOrNull())

        // Existing document missing createdAt -> fail safely (never overwrite immutable createdAt!)
        val brokenRes = FirestoreRemoteConfigRepository.resolveExistingCreatedAt(
            exists = true,
            rawCreatedAt = null,
            documentLabel = "draft"
        )
        assertTrue(brokenRes.isFailure)

        // Admin identity pre-flight validation
        assertTrue(FirestoreRemoteConfigRepository.validateAdminIdentity("admin_uid_1", "patadiagovind07@gmail.com").isSuccess)
        assertTrue(FirestoreRemoteConfigRepository.validateAdminIdentity("   ", "patadiagovind07@gmail.com").isFailure)
        assertTrue(FirestoreRemoteConfigRepository.validateAdminIdentity("admin_uid_1", "a").isFailure)
    }

    @Test
    fun rollbackWriteMappers_preserveExactHistoricalCoreValuesIncludingLowercaseHexAndWhitespace() {
        // Historical v_1 snapshot containing lowercase hex colors and leading/trailing whitespace
        // (valid under Stage 1 firestore.rules, which uses matchesRollbackTarget deep equality!).
        val historicalV1Map: Map<String, Any?> = linkedMapOf(
            "schemaVersion" to 1L,
            "version" to 1L,
            "actionType" to "PUBLISH",
            "changeSummary" to "Legacy v1 publish",
            "publishedByUid" to "admin_uid_1",
            "publishedByEmail" to "patadiagovind07@gmail.com",
            "theme" to linkedMapOf(
                "primaryHex" to "#2563eb",
                "secondaryHex" to "#16a34a",
                "backgroundHex" to "#f6f8fc",
                "surfaceHex" to "#ffffff",
                "textPrimaryHex" to "#0f172a",
                "textSecondaryHex" to "#475569",
                "accentHex" to "#1d4ed8"
            ),
            "hero" to linkedMapOf(
                "badgeText" to " Trusted Since 1995 ",
                "headline" to " Printers & Ink Delivered Fast. ",
                "subtitle" to " Genuine HP & Canon printers and repair. ",
                "primaryCtaLabel" to " Shop Now ",
                "secondaryCtaLabel" to " Book Repair ",
                "supportTitle" to " Need help? ",
                "supportSubtitle" to " Visit Mega Mall showroom. "
            ),
            "promoBanner" to linkedMapOf(
                "enabled" to true,
                "eyebrow" to " OFFER ",
                "title" to " LaserJet Deals ",
                "subtitle" to " Save big today ",
                "ctaLabel" to " Shop ",
                "actionRoute" to "SHOP_PRINTERS",
                "imageUrl" to "https://cdn.mbinfoware.in/banners/legacy.webp",
                "backgroundHex" to "#1d4ed8",
                "textHex" to "#ffffff"
            ),
            "featureFlags" to linkedMapOf(
                "aiAssistantEnabled" to true,
                "serviceRepairEnabled" to true,
                "quoteRequestsEnabled" to true,
                "productReviewsEnabled" to true,
                "wishlistEnabled" to true,
                "promoBannerEnabled" to true,
                "maintenanceBannerEnabled" to true,
                "maintenanceBannerText" to " Scheduled Sunday maintenance window "
            ),
            "homepageSections" to listOf("PROMO_BANNER", "WELCOME_HERO", "CATEGORIES"),
            "publishedAt" to baseEpochMs
        )

        // Decode history entry v_1
        val decoded = RemoteConfigFirestoreMapper.decodeHistoryEntry("v_1", historicalV1Map)
        assertTrue("Expected history v_1 to decode cleanly, got $decoded", decoded is FirestoreDecodeResult.Success)
        val entry = (decoded as FirestoreDecodeResult.Success).value

        // Generate rollback payloads for nextVersion = 3 targeting v_1
        val existingCreatedAt = "IMMUTABLE_CREATED_AT"
        val rollbackPublished = RemoteConfigFirestoreMapper.toRollbackPublishedWriteMap(
            targetCore = entry.core,
            nextVersion = 3,
            rolledBackFromVersion = 1,
            changeSummary = "Rollback to v1",
            publishedByUid = "admin_uid_1",
            publishedByEmail = "patadiagovind07@gmail.com",
            existingCreatedAt = existingCreatedAt
        )
        val rollbackHistory = RemoteConfigFirestoreMapper.toRollbackHistoryWriteMap(
            targetCore = entry.core,
            nextVersion = 3,
            rolledBackFromVersion = 1,
            changeSummary = "Rollback to v1",
            publishedByUid = "admin_uid_1",
            publishedByEmail = "patadiagovind07@gmail.com"
        )

        // Verify exact deep equality of all 6 core fields with historicalV1Map (Stage 1 matchesRollbackTarget!)
        assertEquals(1, rollbackPublished["schemaVersion"])
        assertEquals(historicalV1Map["theme"], rollbackPublished["theme"])
        assertEquals(historicalV1Map["hero"], rollbackPublished["hero"])
        assertEquals(historicalV1Map["promoBanner"], rollbackPublished["promoBanner"])
        assertEquals(historicalV1Map["featureFlags"], rollbackPublished["featureFlags"])
        assertEquals(historicalV1Map["homepageSections"], rollbackPublished["homepageSections"])
        assertEquals(ConfigPublishAction.ROLLBACK.wireValue, rollbackPublished["actionType"])
        assertEquals(1, rollbackPublished["rolledBackFromVersion"])
        assertEquals(existingCreatedAt, rollbackPublished["createdAt"])

        // History v_3 snapshot must ALSO match exact historical v_1 core fields!
        assertEquals(historicalV1Map["theme"], rollbackHistory["theme"])
        assertEquals(historicalV1Map["hero"], rollbackHistory["hero"])
        assertEquals(historicalV1Map["promoBanner"], rollbackHistory["promoBanner"])
        assertEquals(historicalV1Map["featureFlags"], rollbackHistory["featureFlags"])
        assertEquals(historicalV1Map["homepageSections"], rollbackHistory["homepageSections"])

        // Spot-check lowercase hex and whitespace specifically were NOT mutated
        @Suppress("UNCHECKED_CAST")
        val themeOut = rollbackPublished["theme"] as Map<String, Any>
        assertEquals("#2563eb", themeOut["primaryHex"])
        @Suppress("UNCHECKED_CAST")
        val heroOut = rollbackPublished["hero"] as Map<String, Any>
        assertEquals(" Printers & Ink Delivered Fast. ", heroOut["headline"])

        // Verify mismatched history doc ID is rejected by decodeHistoryEntry
        val mismatchedId = RemoteConfigFirestoreMapper.decodeHistoryEntry("v_99", historicalV1Map)
        assertTrue(mismatchedId is FirestoreDecodeResult.Failure && mismatchedId.code == "INVALID_HISTORY_DOC_ID")

        // Verify explicit null on rolledBackFromVersion is rejected
        val explicitNullHistory = LinkedHashMap(historicalV1Map).apply { put("rolledBackFromVersion", null) }
        val nullRes = RemoteConfigFirestoreMapper.decodeHistoryEntry("v_1", explicitNullHistory)
        assertTrue(nullRes is FirestoreDecodeResult.Failure && nullRes.code == "TYPE_MISMATCH")
        assertNotNull(nullRes)
    }
}
