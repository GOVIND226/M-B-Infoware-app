package com.mbinfoware.app.data.remoteconfig

import android.content.Context
import android.os.SystemClock
import android.provider.Settings
import androidx.annotation.Keep
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlin.math.max

/**
 * Indicates how trustworthy the current evaluated timestamp is for scheduled campaign evaluation.
 */
@Keep
enum class ClockTrustLevel {
    /** Synchronized with Firestore server clock in the current boot within [ServerClockConfig.maxSyncAgeMs]. */
    SYNCED_FRESH,

    /**
     * Synchronized in the current boot and still anchored to monotonic `elapsedRealtime()`,
     * eligible for campaigns only within [ServerClockConfig.maxOfflineMonotonicGraceMs], and due for resync.
     */
    STALE_NEEDS_RESYNC,

    /**
     * Device rebooted since last server sync; monotonic anchor lost.
     * Fail-closed: NEVER usable for activating scheduled campaigns until re-synchronized with server.
     */
    STALE_AFTER_REBOOT,

    /**
     * Never synchronized with server.
     * Fail-closed: NEVER usable for activating scheduled campaigns until synchronized with server.
     */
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
    val maxAcceptableRttMs: Long = 10_000L, // Reject total probe slower than 10s
    val maxAcceptableWriteRttMs: Long = 5_000L, // Reject timestamp-generating write RPC slower than 5s
    val maxOfflineMonotonicGraceMs: Long = 7L * 24L * 60L * 60L * 1000L // 7 days max same-boot monotonic validity
) {
    init {
        require(maxSyncAgeMs > 0L) { "maxSyncAgeMs must be > 0." }
        require(maxAcceptableRttMs > 0L) { "maxAcceptableRttMs must be > 0." }
        require(maxAcceptableWriteRttMs in 1L..maxAcceptableRttMs) {
            "maxAcceptableWriteRttMs must be in 1..maxAcceptableRttMs."
        }
        require(maxOfflineMonotonicGraceMs >= maxSyncAgeMs) {
            "maxOfflineMonotonicGraceMs must be >= maxSyncAgeMs."
        }
    }
}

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
    } catch (_: Exception) {
        -1
    }
}

/**
 * Precise timing measurement for a server timestamp probe, separating the timestamp-generating
 * write RPC from any subsequent server read RPC so half-RTT is applied strictly to the write RPC.
 */
data class ServerTimeMeasurement(
    val serverEpochMs: Long,
    val writeStartElapsedMs: Long,
    val writeEndElapsedMs: Long,
    val readEndElapsedMs: Long
) {
    val writeRttMs: Long get() = writeEndElapsedMs - writeStartElapsedMs
    val readDurationMs: Long get() = readEndElapsedMs - writeEndElapsedMs
    val totalRttMs: Long get() = readEndElapsedMs - writeStartElapsedMs
}

/**
 * Abstraction over remote server timestamp probing (implemented via Firestore `Source.SERVER` in Stage 2).
 */
fun interface ServerTimeProbe {
    /**
     * Executes the remote clock probe using [clockProvider] to record monotonic RPC timestamps.
     * Returns failure when offline, timed out, unauthenticated, or backend is unavailable.
     */
    suspend fun fetchServerTime(clockProvider: SystemClockProvider): Result<ServerTimeMeasurement>

    companion object {
        /**
         * Measures a two-RPC server time probe (e.g., Firestore `set(FieldValue.serverTimestamp())`
         * followed by `get(Source.SERVER)`).
         *
         * The server timestamp is stamped during [performWrite] (approximate midpoint
         * `(t0Write + t1Write) / 2`), and the subsequent [performReadServerEpochMs] merely reads that
         * already-stamped value. Half-RTT is therefore applied strictly to the write RPC, while the
         * full duration of the read RPC is added to anchor the timestamp accurately at `t2Read`.
         */
        fun fromTwoStepRpc(
            performWrite: suspend () -> Unit,
            performReadServerEpochMs: suspend () -> Long
        ): ServerTimeProbe = ServerTimeProbe { clock ->
            val t0Write = clock.elapsedRealtimeMs()
            performWrite()
            val t1Write = clock.elapsedRealtimeMs()
            val serverEpochMs = performReadServerEpochMs()
            val t2Read = clock.elapsedRealtimeMs()
            Result.success(
                ServerTimeMeasurement(
                    serverEpochMs = serverEpochMs,
                    writeStartElapsedMs = t0Write,
                    writeEndElapsedMs = t1Write,
                    readEndElapsedMs = t2Read
                )
            )
        }

        /**
         * Measures a single-RPC server time probe where the server timestamp is generated during
         * one symmetric request/response round-trip (`readDurationMs == 0`).
         */
        fun fromSingleRpc(
            fetchEpochMs: suspend () -> Result<Long>
        ): ServerTimeProbe = ServerTimeProbe { clock ->
            val t0 = clock.elapsedRealtimeMs()
            val res = fetchEpochMs()
            val t1 = clock.elapsedRealtimeMs()
            res.map { epoch ->
                ServerTimeMeasurement(
                    serverEpochMs = epoch,
                    writeStartElapsedMs = t0,
                    writeEndElapsedMs = t1,
                    readEndElapsedMs = t1
                )
            }
        }
    }
}

sealed class ClockSyncAttemptResult {
    data class Synced(val snapshot: ClockSyncSnapshot, val evaluation: ClockEvaluation) : ClockSyncAttemptResult()
    data class Rejected(val reason: String, val fallbackEvaluation: ClockEvaluation) : ClockSyncAttemptResult()
    data class Failed(val error: Throwable, val fallbackEvaluation: ClockEvaluation) : ClockSyncAttemptResult()
}

/**
 * Fail-closed trustworthy server clock synchronizer.
 *
 * Security & reliability guarantees:
 * 1. **Fail-closed campaign gating**: [ClockTrustLevel.UNVERIFIED_FLOOR_ONLY] and
 *    [ClockTrustLevel.STALE_AFTER_REBOOT] ALWAYS report `clockUsableForCampaigns = false` so
 *    device wall-clock manipulation (backward or forward) can never activate expired or future campaigns.
 * 2. **Accurate two-RPC compensation**: Applies half-RTT strictly to the timestamp-generating write RPC
 *    and full elapsed duration to any subsequent server read RPC.
 * 3. **Same-boot monotonic anchor**: After sync, elapsed time is derived exclusively from
 *    `elapsedRealtime()` (immune to device wall-clock changes) within [ServerClockConfig.maxOfflineMonotonicGraceMs].
 * 4. **Thread-safe state**: All shared mutable clock state (`snapshot`, `highestKnownServerFloorMs`)
 *    is guarded by an internal monitor lock so concurrent probes and timestamp-floor updates cannot race.
 */
class ServerClockSynchronizer(
    private val clockProvider: SystemClockProvider,
    private val persistence: ClockSnapshotStore? = null,
    private val config: ServerClockConfig = ServerClockConfig()
) {
    private val stateLock = Any()

    private var snapshot: ClockSyncSnapshot? = persistence?.loadSnapshot()
    private var highestKnownServerFloorMs: Long = snapshot?.highestKnownServerEpochMs ?: 0L

    /**
     * Records a server-originated timestamp (e.g., `publishedAtEpochMs` from a verified non-pending
     * Firestore config) as a lower bound floor.
     *
     * Note: Observing a floor NEVER upgrades an untrusted or rebooted clock into a campaign-usable clock.
     */
    fun observeServerTimestampFloor(serverTimestampMs: Long) {
        if (serverTimestampMs !in RemoteConfigConstants.MIN_CAMPAIGN_EPOCH_MS..RemoteConfigConstants.MAX_CAMPAIGN_EPOCH_MS) {
            return
        }
        val updatedToPersist: ClockSyncSnapshot? = synchronized(stateLock) {
            if (serverTimestampMs > highestKnownServerFloorMs) {
                highestKnownServerFloorMs = serverTimestampMs
                val current = snapshot
                if (current != null && serverTimestampMs > current.highestKnownServerEpochMs) {
                    val updated = current.copy(highestKnownServerEpochMs = serverTimestampMs)
                    snapshot = updated
                    updated
                } else {
                    null
                }
            } else {
                null
            }
        }
        updatedToPersist?.let { persistence?.saveSnapshot(it) }
    }

    /**
     * Performs a server clock probe using separate write/read RPC compensation and updates the
     * trusted monotonic anchor if the measurement passes all sanity and RTT bounds.
     */
    suspend fun synchronize(probe: ServerTimeProbe): ClockSyncAttemptResult {
        val probeResult = try {
            probe.fetchServerTime(clockProvider)
        } catch (te: TimeoutCancellationException) {
            // TimeoutCancellationException extends CancellationException: treat timeout as Failed
            // without cancelling the caller's CoroutineScope.
            Result.failure(te)
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Result.failure(e)
        }

        val measurement = probeResult.getOrElse { err ->
            return ClockSyncAttemptResult.Failed(err, evaluateNow())
        }

        val writeRttMs = measurement.writeRttMs
        val readDurationMs = measurement.readDurationMs
        val totalRttMs = measurement.totalRttMs

        if (writeRttMs < 0L || readDurationMs < 0L || totalRttMs < 0L) {
            return ClockSyncAttemptResult.Rejected(
                reason = "Monotonic elapsed clock moved backwards during probe (writeRtt=$writeRttMs, readDuration=$readDurationMs).",
                fallbackEvaluation = evaluateNow()
            )
        }
        if (writeRttMs > config.maxAcceptableWriteRttMs) {
            return ClockSyncAttemptResult.Rejected(
                reason = "Server time write RPC RTT ($writeRttMs ms) exceeded maxAcceptableWriteRttMs (${config.maxAcceptableWriteRttMs} ms).",
                fallbackEvaluation = evaluateNow()
            )
        }
        if (totalRttMs > config.maxAcceptableRttMs) {
            return ClockSyncAttemptResult.Rejected(
                reason = "Server time probe total RTT ($totalRttMs ms) exceeded maxAcceptableRttMs (${config.maxAcceptableRttMs} ms).",
                fallbackEvaluation = evaluateNow()
            )
        }
        if (measurement.serverEpochMs < RemoteConfigConstants.MIN_CAMPAIGN_EPOCH_MS ||
            measurement.serverEpochMs > RemoteConfigConstants.MAX_CAMPAIGN_EPOCH_MS
        ) {
            return ClockSyncAttemptResult.Rejected(
                reason = "Server timestamp (${measurement.serverEpochMs}) outside valid epoch bounds.",
                fallbackEvaluation = evaluateNow()
            )
        }

        // Write RPC midpoint + full read RPC duration = accurate server epoch at readEndElapsedMs
        val adjustedServerEpochMs = measurement.serverEpochMs + (writeRttMs / 2L) + readDurationMs
        if (adjustedServerEpochMs > RemoteConfigConstants.MAX_CAMPAIGN_EPOCH_MS) {
            return ClockSyncAttemptResult.Rejected(
                reason = "Adjusted server timestamp ($adjustedServerEpochMs) outside valid epoch bounds.",
                fallbackEvaluation = evaluateNow()
            )
        }

        val bootCountNow = clockProvider.bootCount()
        val committedSnapshot: ClockSyncSnapshot = synchronized(stateLock) {
            val newFloor = max(highestKnownServerFloorMs, adjustedServerEpochMs)
            highestKnownServerFloorMs = newFloor

            val existing = snapshot
            val sameBootOlderProbe = existing != null &&
                (existing.bootCount < 0 || bootCountNow < 0 || existing.bootCount == bootCountNow) &&
                measurement.readEndElapsedMs < existing.syncedAtElapsedMs

            val next = if (sameBootOlderProbe) {
                // Concurrent newer probe already won; keep newer monotonic anchor but preserve monotonic floor
                existing!!.copy(highestKnownServerEpochMs = max(existing.highestKnownServerEpochMs, newFloor))
            } else {
                ClockSyncSnapshot(
                    serverEpochAtSyncMs = adjustedServerEpochMs,
                    syncedAtElapsedMs = measurement.readEndElapsedMs,
                    roundTripMs = totalRttMs,
                    bootCount = bootCountNow,
                    highestKnownServerEpochMs = newFloor
                )
            }
            snapshot = next
            next
        }

        persistence?.saveSnapshot(committedSnapshot)

        return ClockSyncAttemptResult.Synced(
            snapshot = committedSnapshot,
            evaluation = evaluateNow()
        )
    }

    /**
     * Evaluates current effective time without network I/O.
     * Fail-closed: returns `clockUsableForCampaigns = false` unless synchronized in the current boot
     * and within [ServerClockConfig.maxOfflineMonotonicGraceMs].
     */
    fun evaluateNow(): ClockEvaluation {
        val currentElapsed = clockProvider.elapsedRealtimeMs()
        val wallClock = clockProvider.currentWallClockMs()
        val currentBoot = clockProvider.bootCount()

        val (snap, floorMs) = synchronized(stateLock) {
            snapshot to highestKnownServerFloorMs
        }

        if (snap == null) {
            val floored = max(wallClock, floorMs)
            return ClockEvaluation(
                effectiveNowEpochMs = floored,
                trustLevel = ClockTrustLevel.UNVERIFIED_FLOOR_ONLY,
                needsResync = true,
                rebootDetected = false,
                clockUsableForCampaigns = false,
                estimatedDriftFromWallClockMs = floored - wallClock
            )
        }

        val bootCountChanged = snap.bootCount >= 0 && currentBoot >= 0 && currentBoot != snap.bootCount
        val monotonicReset = currentElapsed < snap.syncedAtElapsedMs
        val rebootDetected = bootCountChanged || monotonicReset

        if (rebootDetected) {
            val combinedFloor = max(floorMs, snap.highestKnownServerEpochMs)
            val floored = max(wallClock, combinedFloor)
            return ClockEvaluation(
                effectiveNowEpochMs = floored,
                trustLevel = ClockTrustLevel.STALE_AFTER_REBOOT,
                needsResync = true,
                rebootDetected = true,
                clockUsableForCampaigns = false,
                estimatedDriftFromWallClockMs = floored - wallClock
            )
        }

        val elapsedSinceSync = currentElapsed - snap.syncedAtElapsedMs
        val estimatedServerNow = snap.serverEpochAtSyncMs + elapsedSinceSync
        val effectiveNow = max(estimatedServerNow, max(floorMs, snap.highestKnownServerEpochMs))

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

    fun currentSnapshot(): ClockSyncSnapshot? = synchronized(stateLock) { snapshot }
}

/**
 * Persistence interface for storing [ClockSyncSnapshot] across app process restarts.
 */
interface ClockSnapshotStore {
    fun loadSnapshot(): ClockSyncSnapshot?
    fun saveSnapshot(snapshot: ClockSyncSnapshot)
    fun clearSnapshot()
}
