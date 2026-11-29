package com.mbinfoware.app.ui.viewmodel

import android.app.Application
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.mbinfoware.app.data.remoteconfig.AndroidSystemClockProvider
import com.mbinfoware.app.data.remoteconfig.ClockTrustLevel
import com.mbinfoware.app.data.remoteconfig.ConfigSource
import com.mbinfoware.app.data.remoteconfig.FirestoreRemoteConfigRepository
import com.mbinfoware.app.data.remoteconfig.RemoteConfigCacheStore
import com.mbinfoware.app.data.remoteconfig.RemoteConfigCoordinator
import com.mbinfoware.app.data.remoteconfig.RemoteConfigRemoteDataSource
import com.mbinfoware.app.data.remoteconfig.RemoteConfigRuntimeState
import com.mbinfoware.app.data.remoteconfig.ServerClockSynchronizer
import com.mbinfoware.app.ui.remoteconfig.StorefrontConfigUiState
import com.mbinfoware.app.ui.remoteconfig.StorefrontRemoteConfigUiMapper
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Lifecycle-aware ViewModel bridging Stage 2 [RemoteConfigCoordinator] into Jetpack Compose UI.
 *
 * Design guarantees:
 * 1. **Single observation lifecycle**: Guarded session start/stop ensures zero duplicate Firestore
 *    snapshot listeners and deterministic cleanup on sign-out or ViewModel clearance.
 * 2. **Fail-closed campaign scheduling**: Automatically schedules a lightweight coroutine timer
 *    for `nextCampaignTransitionEpochMs` (only when `clockUsableForCampaigns == true`) so scheduled
 *    campaigns activate and expire seamlessly on-screen without manual restart.
 * 3. **Granular immutable UI state**: Emits `@Immutable` [StorefrontConfigUiState] snapshots via
 *    `StateFlow` (with built-in structural equality deduplication) so unrelated storefront
 *    recompositions are minimized.
 * 4. **Zero-downtime fallback**: Exposes cached or bundled defaults immediately on cold start
 *    without blocking the storefront UI.
 */
class RemoteConfigViewModel(
    private val coordinator: RemoteConfigCoordinator,
    private val dataSource: RemoteConfigRemoteDataSource,
    private val scopeOverride: CoroutineScope? = null,
    private val transitionTimerDispatcher: CoroutineDispatcher = Dispatchers.Default,
    private val transitionBufferMs: Long = DEFAULT_TRANSITION_BUFFER_MS
) : ViewModel() {

    private val activeScope: CoroutineScope
        get() = scopeOverride ?: viewModelScope

    private val sessionLock = Any()
    private var isObservingSession = false
    private var stateWatcherJob: Job? = null

    @Volatile
    private var isOfflineFlag: Boolean = false

    @Volatile
    private var isInitialSyncPendingFlag: Boolean = true

    private val _uiState = MutableStateFlow(
        StorefrontRemoteConfigUiMapper.map(
            runtimeState = coordinator.state.value,
            isOffline = isOfflineFlag,
            isInitialSyncPending = isInitialSyncPendingFlag
        )
    )
    val uiState: StateFlow<StorefrontConfigUiState> = _uiState.asStateFlow()

    /**
     * Starts observing Firestore remote config & campaigns for an authenticated session,
     * initiates server clock synchronization, and activates the state & scheduled campaign
     * transition watcher.
     *
     * Idempotent: repeated calls while already observing do not register duplicate listeners.
     */
    fun startSession(isInitiallyOffline: Boolean = false) {
        synchronized(sessionLock) {
            isOfflineFlag = isInitiallyOffline
            if (isObservingSession) {
                if (isInitiallyOffline) {
                    isInitialSyncPendingFlag = false
                }
                publishUiStateLocked(coordinator.state.value)
                coordinator.onUserSignedIn()
                return
            }
            isObservingSession = true
            isInitialSyncPendingFlag = !isInitiallyOffline
            publishUiStateLocked(coordinator.state.value)
            coordinator.startObserving(activeScope, dataSource)
            coordinator.onUserSignedIn()
            startStateAndCampaignWatcherLocked()
        }
    }

    /**
     * Stops remote Firestore listeners and cancels the state/campaign transition watcher.
     * Called on sign-out / host disposal as well as [onCleared].
     */
    fun stopSession() {
        synchronized(sessionLock) {
            isObservingSession = false
            stateWatcherJob?.cancel()
            stateWatcherJob = null
            coordinator.stopObserving()
        }
    }

    /**
     * Invoked when the app returns to foreground (`ON_RESUME`):
     * re-evaluates scheduled campaigns against monotonic elapsed time (catching device reboots
     * or expired windows immediately) and triggers server clock resync if needed.
     */
    fun onAppForegrounded() {
        coordinator.onAppForegrounded()
        synchronized(sessionLock) {
            publishUiStateLocked(coordinator.state.value)
        }
    }

    /**
     * Invoked when device network connectivity changes.
     * Updates offline banner cache policy and triggers server clock resync on reconnect.
     */
    fun onConnectivityChanged(isOnline: Boolean) {
        val shouldResync = synchronized(sessionLock) {
            val wasOffline = isOfflineFlag
            isOfflineFlag = !isOnline
            if (!isOnline) {
                isInitialSyncPendingFlag = false
            }
            publishUiStateLocked(coordinator.state.value)
            isOnline && wasOffline
        }
        if (shouldResync) {
            coordinator.onNetworkReconnected()
        }
    }

    /**
     * Manually triggers schedule re-evaluation (e.g., on transition boundary or test verification).
     */
    fun reevaluateSchedule() {
        coordinator.reevaluateSchedule()
        synchronized(sessionLock) {
            publishUiStateLocked(coordinator.state.value)
        }
    }

    private fun startStateAndCampaignWatcherLocked() {
        stateWatcherJob?.cancel()
        stateWatcherJob = activeScope.launch(transitionTimerDispatcher) {
            var scheduledWakeJob: Job? = null
            var lastTimerKey: CampaignTimerKey? = null

            coordinator.state.collect { runtimeState ->
                synchronized(sessionLock) {
                    if (isInitialSyncPendingFlag && hasSettledInitialSync(runtimeState)) {
                        isInitialSyncPendingFlag = false
                    }
                    publishUiStateLocked(runtimeState)
                }

                val timerKey = CampaignTimerKey(
                    nextTransitionEpochMs = runtimeState.nextCampaignTransitionEpochMs,
                    effectiveNowEpochMs = runtimeState.clockEvaluation.effectiveNowEpochMs,
                    clockUsableForCampaigns = runtimeState.clockEvaluation.clockUsableForCampaigns
                )
                if (timerKey != lastTimerKey) {
                    lastTimerKey = timerKey
                    scheduledWakeJob?.cancel()
                    scheduledWakeJob = null

                    val targetEpochMs = timerKey.nextTransitionEpochMs
                    if (timerKey.clockUsableForCampaigns && targetEpochMs != null) {
                        val remainingMs = (targetEpochMs - timerKey.effectiveNowEpochMs).coerceAtLeast(0L)
                        val boundedDelayMs = minOf(remainingMs + transitionBufferMs, MAX_SINGLE_TIMER_DELAY_MS)
                        scheduledWakeJob = launch {
                            delay(boundedDelayMs)
                            coordinator.reevaluateSchedule()
                        }
                    }
                }
            }
        }
    }

    private fun hasSettledInitialSync(runtimeState: RemoteConfigRuntimeState): Boolean {
        return runtimeState.resolved.source != ConfigSource.BUNDLED_DEFAULT ||
            runtimeState.lastNetworkError != null ||
            runtimeState.lastValidationRejection != null ||
            runtimeState.cacheCorruptionDetected ||
            runtimeState.clockEvaluation.trustLevel != ClockTrustLevel.UNVERIFIED_FLOOR_ONLY
    }

    private fun publishUiStateLocked(runtimeState: RemoteConfigRuntimeState) {
        _uiState.value = StorefrontRemoteConfigUiMapper.map(
            runtimeState = runtimeState,
            isOffline = isOfflineFlag,
            isInitialSyncPending = isInitialSyncPendingFlag
        )
    }

    override fun onCleared() {
        stopSession()
        super.onCleared()
    }

    internal fun clearForTest() {
        onCleared()
    }

    private data class CampaignTimerKey(
        val nextTransitionEpochMs: Long?,
        val effectiveNowEpochMs: Long,
        val clockUsableForCampaigns: Boolean
    )

    companion object {
        const val DEFAULT_TRANSITION_BUFFER_MS = 50L
        const val MAX_SINGLE_TIMER_DELAY_MS = 6L * 60L * 60L * 1000L // 6 hours max per wakeup chunk

        fun factory(application: Application): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val cacheStore = RemoteConfigCacheStore.create(application)
                val clockProvider = AndroidSystemClockProvider(application)
                val clockSynchronizer = ServerClockSynchronizer(
                    clockProvider = clockProvider,
                    persistence = cacheStore
                )
                val coordinator = RemoteConfigCoordinator(
                    cacheStore = cacheStore,
                    clockSynchronizer = clockSynchronizer,
                    requireStrictTrustedClockForCampaigns = true
                )
                val repository = FirestoreRemoteConfigRepository.create(application)
                RemoteConfigViewModel(
                    coordinator = coordinator,
                    dataSource = repository
                )
            }
        }
    }
}
