package com.mbinfoware.app.data.remoteconfig

import android.content.Context
import android.os.SystemClock
import android.provider.Settings
import androidx.annotation.Keep
import kotlinx.coroutines.CancellationException
import kotlin.math.max

/**
 * Indicates how trustworthy the current evaluated timestamp is for scheduled campaign evaluation.
 */
@Keep
enum class ClockTrustLevel {
    /** Synchronized with Firestore server clock in the current boot within [ServerClockConfig.maxSyncAgeMs]. */
    SYNCED_FRESH,

    /** Synchronized in the current boot, still tamper-resistant via monotonic elapsedRealtime, but due for refresh. */
    STALE_NEEDS_RESYNC,

    /** Device rebooted since last server sync; monotonic anchor lost, guarded by highest known server timestamp floor. */
    STALE_AFTER_REBOOT,

    /** Never synchronized with server; guarded by any known server floor (e.g., publishedAt) and wall clock. */
    UNVERIFIED_FLOOR_ONLY
}

/**
 * Immutable persisted snapshot of the last verified server clock calibration.
 */
@Keep
data class ClockSyncSnapshot(
    val serverEpochAtSyncMs: Long,
    val syncedAtElapsedMs: Long,
    val roundTripMs: Long,
    val bootCount: Int,
    val highestKnownServerEpochMs: Long
)

/**
 * Result of evaluating the current effective time.
 */
data class ClockEvaluation(
    val effectiveNowEpochMs: Long,
    val trustLevel: ClockTrustLevel,
    val needsResync: Boolean,
    val rebootDetected: Boolean,
    val clockUsableForCampaigns: Boolean,
    val estimatedDriftFromWallClockMs: Long
)

/**
 * Configuration bounds for server clock synchronization.
 */
data class ServerClockConfig(
    val maxSyncAgeMs: Long = 24L * 60L * 60L * 1000L, // 24 hours
    val maxAcceptableRttMs: Long = 10_000L, // Reject probes slower than 10s RTT
    val maxOfflineMonotonicGraceMs: Long = 7L * 24L * 60L * 60L * 1000L // 7 days max monotonic validity
)

/**
 * Abstraction over system clocks for deterministic JVM unit testing.
 */
interface SystemClockProvider {
    /** Monotonic milliseconds since boot (including deep sleep). Immune to user wall-clock changes. */
    fun elapsedRealtimeMs(): Long

    /** Device wall-clock epoch milliseconds (can be altered by user settings). */
    fun currentWallClockMs(): Long

    /** Monotonic device boot counter (`Settings.Global.BOOT_COUNT`), or -1 if unavailable. */
    fun bootCount(): Int
}

/**
 * Production Android implementation backed by [SystemClock.elapsedRealtime] and [Settings.Global.BOOT_COUNT].
 */
class AndroidSystemClockProvider(
    private val appContext: Context
) : SystemClockProvider {
    override fun elapsedRealtimeMs(): Long = SystemClock.elapsedRealtime()

    override fun currentWallClockMs(): Long = System.currentTimeMillis()

    override fun bootCount(): Int = try {
        Settings.Global.getInt(appContext.contentResolver, Settings.Global.BOOT_COUNT, -1)
    } catch (_: Throwable) {
        -1
    }
}

/**
 * Abstraction over remote server timestamp probing (implemented via Firestore `Source.SERVER` in Stage 2).
 */
fun interface ServerTimeProbe {
    /**
     * Fetches the authoritative server epoch milliseconds from the backend.
     * Returns failure when offline, unauthenticated, or backend is unavailable.
     */
    suspend fun fetchServerEpochMs(): Result<Long>
}

sealed class ClockSyncAttemptResult {
    data class Synced(val snapshot: ClockSyncSnapshot, val evaluation: ClockEvaluation) : ClockSyncAttemptResult()
    data class Rejected(val reason: String, val fallbackEvaluation: ClockEvaluation) : ClockSyncAttemptResult()
    data class Failed(val error: Throwable, val fallbackEvaluation: ClockEvaluation) : ClockSyncAttemptResult()
}

/**
 * Trustworthy server clock synchronizer.
 *
 * Uses half-RTT compensated Firestore server timestamps anchored to monotonic `elapsedRealtime()`
 * so local device clock manipulation cannot resurrect expired campaigns or trigger future campaigns early.
 * Persists calibration across process restarts and detects device reboots via both `bootCount`
 * and monotonic clock regression.
 */
class ServerClockSynchronizer(
    private val clockProvider: SystemClockProvider,
    private val persistence: ClockSnapshotStore? = null,
    private val config: ServerClockConfig = ServerClockConfig()
) {
    @Volatile
    private var snapshot: ClockSyncSnapshot? = persistence?.loadSnapshot()

    @Volatile
    private var highestKnownServerFloorMs: Long = snapshot?.highestKnownServerEpochMs ?: 0L

    /**
     * Records a server-originated timestamp (e.g., `publishedAtEpochMs` from a verified Firestore config)
     * as a lower bound floor so wall-clock rollback cannot move effective time earlier than known server history.
     */
    fun observeServerTimestampFloor(serverTimestampMs: Long) {
        if (serverTimestampMs in RemoteConfigConstants.MIN_CAMPAIGN_EPOCH_MS..RemoteConfigConstants.MAX_CAMPAIGN_EPOCH_MS) {
            if (serverTimestampMs > highestKnownServerFloorMs) {
                highestKnownServerFloorMs = serverTimestampMs
                snapshot?.let { current ->
                    val updated = current.copy(
                        highestKnownServerEpochMs = max(current.highestKnownServerEpochMs, serverTimestampMs)
                    )
                    snapshot = updated
                    persistence?.saveSnapshot(updated)
                }
            }
        }
    }

    /**
     * Performs a server clock probe using RTT compensation and updates the trusted monotonic anchor
     * if the measurement is sane and within [ServerClockConfig.maxAcceptableRttMs].
     */
    suspend fun synchronize(probe: ServerTimeProbe): ClockSyncAttemptResult {
        val t0Elapsed = clockProvider.elapsedRealtimeMs()
        val probeResult = try {
            probe.fetchServerEpochMs()
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            Result.failure(t)
        }
        val t1Elapsed = clockProvider.elapsedRealtimeMs()

        val rawServerEpochMs = probeResult.getOrElse { err ->
            return ClockSyncAttemptResult.Failed(err, evaluateNow())
        }

        val rttMs = t1Elapsed - t0Elapsed
        if (rttMs < 0L) {
            return ClockSyncAttemptResult.Rejected(
                reason = "Monotonic elapsed clock moved backwards during probe (rtt=$rttMs ms).",
                fallbackEvaluation = evaluateNow()
            )
        }
        if (rttMs > config.maxAcceptableRttMs) {
            return ClockSyncAttemptResult.Rejected(
                reason = "Server time probe RTT ($rttMs ms) exceeded maxAcceptableRttMs (${config.maxAcceptableRttMs} ms).",
                fallbackEvaluation = evaluateNow()
            )
        }
        if (rawServerEpochMs < RemoteConfigConstants.MIN_CAMPAIGN_EPOCH_MS ||
            rawServerEpochMs > RemoteConfigConstants.MAX_CAMPAIGN_EPOCH_MS
        ) {
            return ClockSyncAttemptResult.Rejected(
                reason = "Server timestamp ($rawServerEpochMs) outside valid epoch bounds.",
                fallbackEvaluation = evaluateNow()
            )
        }

        val adjustedServerEpochMs = rawServerEpochMs + (rttMs / 2L)
        val newFloor = max(highestKnownServerFloorMs, adjustedServerEpochMs)
        highestKnownServerFloorMs = newFloor

        val newSnapshot = ClockSyncSnapshot(
            serverEpochAtSyncMs = adjustedServerEpochMs,
            syncedAtElapsedMs = t1Elapsed,
            roundTripMs = rttMs,
            bootCount = clockProvider.bootCount(),
            highestKnownServerEpochMs = newFloor
        )
        snapshot = newSnapshot
        persistence?.saveSnapshot(newSnapshot)

        return ClockSyncAttemptResult.Synced(
            snapshot = newSnapshot,
            evaluation = evaluateNow()
        )
    }

    /**
     * Evaluates current effective time without network I/O.
     */
    fun evaluateNow(): ClockEvaluation {
        val currentElapsed = clockProvider.elapsedRealtimeMs()
        val wallClock = clockProvider.currentWallClockMs()
        val currentBoot = clockProvider.bootCount()
        val snap = snapshot

        if (snap == null) {
            val floored = max(wallClock, highestKnownServerFloorMs)
            val usable = floored in RemoteConfigConstants.MIN_CAMPAIGN_EPOCH_MS..RemoteConfigConstants.MAX_CAMPAIGN_EPOCH_MS
            return ClockEvaluation(
                effectiveNowEpochMs = floored,
                trustLevel = ClockTrustLevel.UNVERIFIED_FLOOR_ONLY,
                needsResync = true,
                rebootDetected = false,
                clockUsableForCampaigns = usable,
                estimatedDriftFromWallClockMs = floored - wallClock
            )
        }

        val bootCountChanged = snap.bootCount >= 0 && currentBoot >= 0 && currentBoot != snap.bootCount
        val monotonicReset = currentElapsed < snap.syncedAtElapsedMs
        val rebootDetected = bootCountChanged || monotonicReset

        if (rebootDetected) {
            val floor = max(highestKnownServerFloorMs, snap.highestKnownServerEpochMs)
            val floored = max(wallClock, floor)
            val usable = floored in RemoteConfigConstants.MIN_CAMPAIGN_EPOCH_MS..RemoteConfigConstants.MAX_CAMPAIGN_EPOCH_MS
            return ClockEvaluation(
                effectiveNowEpochMs = floored,
                trustLevel = ClockTrustLevel.STALE_AFTER_REBOOT,
                needsResync = true,
                rebootDetected = true,
                clockUsableForCampaigns = usable,
                estimatedDriftFromWallClockMs = floored - wallClock
            )
        }

        val elapsedSinceSync = currentElapsed - snap.syncedAtElapsedMs
        val estimatedServerNow = snap.serverEpochAtSyncMs + elapsedSinceSync
        val effectiveNow = max(estimatedServerNow, max(highestKnownServerFloorMs, snap.highestKnownServerEpochMs))

        val isFresh = elapsedSinceSync <= config.maxSyncAgeMs
        val withinGrace = elapsedSinceSync <= config.maxOfflineMonotonicGraceMs
        val trustLevel = if (isFresh) ClockTrustLevel.SYNCED_FRESH else ClockTrustLevel.STALE_NEEDS_RESYNC
        val usable = withinGrace &&
            effectiveNow in RemoteConfigConstants.MIN_CAMPAIGN_EPOCH_MS..RemoteConfigConstants.MAX_CAMPAIGN_EPOCH_MS

        return ClockEvaluation(
            effectiveNowEpochMs = effectiveNow,
            trustLevel = trustLevel,
            needsResync = !isFresh,
            rebootDetected = false,
            clockUsableForCampaigns = usable,
            estimatedDriftFromWallClockMs = effectiveNow - wallClock
        )
    }

    fun currentSnapshot(): ClockSyncSnapshot? = snapshot
}

/**
 * Persistence interface for storing [ClockSyncSnapshot] across app process restarts.
 */
interface ClockSnapshotStore {
    fun loadSnapshot(): ClockSyncSnapshot?
    fun saveSnapshot(snapshot: ClockSyncSnapshot)
    fun clearSnapshot()
}
