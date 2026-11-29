package com.mbinfoware.app.data.remoteconfig

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Snapshot of the remote configuration runtime engine, combining the resolved storefront config
 * with diagnostic metadata (source, last-known-valid version, validation/network fault tracking,
 * and clock trust state).
 */
data class RemoteConfigRuntimeState(
    val resolved: ResolvedStorefrontConfig,
    val activePublished: PublishedStorefrontConfig,
    val activeCampaigns: List<StorefrontCampaign>,
    val clockEvaluation: ClockEvaluation,
    val recoveredFromBackupCache: Boolean = false,
    val cacheCorruptionDetected: Boolean = false,
    val offlineOrDegraded: Boolean = false,
    val lastValidationRejection: String? = null,
    val rejectedCampaignCount: Int = 0,
    val lastNetworkError: String? = null,
    val nextCampaignTransitionEpochMs: Long? = null
)

/**
 * Resilient, fail-closed Remote Configuration coordinator.
 *
 * Responsibilities:
 * 1. Cold-start bootstrap from verified isolated [RemoteConfigCacheStore] files (with backup
 *    recovery and primary self-healing), falling back to [DefaultStorefrontConfigs.BUNDLED_PUBLISHED]
 *    if empty or corrupted.
 * 2. Strict remote ingestion: invalid, malformed, missing/extra-field, or unsupported-schema
 *    Firestore documents are REJECTED and NEVER overwrite the last-known-valid configuration.
 * 3. Fail-closed campaign clock gating (default `requireStrictTrustedClockForCampaigns = true`):
 *    ordinary published storefront configuration renders unconditionally, while scheduled campaigns
 *    activate ONLY when the server clock is freshly synced or within the same-boot monotonic grace window.
 * 4. Automatic coalesced server clock resynchronization on observation start, user sign-in,
 *    network reconnect, foreground resume, reboot detection, staleness (>24h), and fresh server
 *    snapshot arrival while untrusted.
 * 5. Safe pending-write handling: local pending Firestore snapshots (`hasPendingWrites = true`)
 *    never seed the authoritative server timestamp floor and never overwrite persisted last-known-valid cache.
 * 6. Synchronized listener lifecycle (`startObserving` / `stopObserving`) preventing duplicate listeners.
 */
class RemoteConfigCoordinator(
    private val cacheStore: RemoteConfigCacheStore,
    private val clockSynchronizer: ServerClockSynchronizer,
    private val requireStrictTrustedClockForCampaigns: Boolean = true,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO
) {
    private val stateLock = Any()
    private val lifecycleLock = Any()

    private var currentSource: ConfigSource
    private var currentPublished: PublishedStorefrontConfig
    private var currentCampaigns: List<StorefrontCampaign>

    private var observationJob: Job? = null
    private var resyncJob: Job? = null
    private var activeScope: CoroutineScope? = null
    private var activeDataSource: RemoteConfigRemoteDataSource? = null

    private val _state: MutableStateFlow<RemoteConfigRuntimeState>
    val state: StateFlow<RemoteConfigRuntimeState>

    init {
        var recoveredFromBackup = false
        var cacheCorrupted = false

        when (val loadedPublished = cacheStore.loadPublishedConfig()) {
            is CacheLoadResult.Valid -> {
                currentPublished = loadedPublished.value
                currentSource = ConfigSource.LOCAL_CACHE
                recoveredFromBackup = loadedPublished.recoveredFromBackup
            }
            is CacheLoadResult.Empty -> {
                currentPublished = DefaultStorefrontConfigs.BUNDLED_PUBLISHED
                currentSource = ConfigSource.BUNDLED_DEFAULT
            }
            is CacheLoadResult.Corrupted -> {
                currentPublished = DefaultStorefrontConfigs.BUNDLED_PUBLISHED
                currentSource = ConfigSource.BUNDLED_DEFAULT
                cacheCorrupted = true
            }
        }

        currentCampaigns = when (val loadedCampaigns = cacheStore.loadCampaigns()) {
            is CacheLoadResult.Valid -> loadedCampaigns.value
            is CacheLoadResult.Empty, is CacheLoadResult.Corrupted -> emptyList()
        }

        // Seed server clock floor only from persisted verified published config (not bundled default)
        if (currentSource == ConfigSource.LOCAL_CACHE) {
            clockSynchronizer.observeServerTimestampFloor(currentPublished.publishedAtEpochMs)
        }

        val initialClock = clockSynchronizer.evaluateNow()
        val initialResolved = CampaignScheduleEvaluator.resolveStorefrontConfig(
            published = currentPublished,
            source = currentSource,
            campaigns = currentCampaigns,
            clockEvaluation = initialClock,
            requireStrictTrustedClock = requireStrictTrustedClockForCampaigns
        )
        val initialNextTransition = CampaignScheduleEvaluator.nextTransitionEpochMs(
            campaigns = currentCampaigns,
            clockEvaluation = initialClock,
            requireStrictTrustedClock = requireStrictTrustedClockForCampaigns
        )

        _state = MutableStateFlow(
            RemoteConfigRuntimeState(
                resolved = initialResolved,
                activePublished = currentPublished,
                activeCampaigns = currentCampaigns,
                clockEvaluation = initialClock,
                recoveredFromBackupCache = recoveredFromBackup,
                cacheCorruptionDetected = cacheCorrupted,
                nextCampaignTransitionEpochMs = initialNextTransition
            )
        )
        state = _state.asStateFlow()
    }

    /**
     * Starts observing remote published config, published campaigns, and runs an initial server clock sync.
     * Thread-safe: synchronized so concurrent calls cleanly cancel any prior stream and never create
     * duplicate Firestore snapshot listeners.
     */
    fun startObserving(
        scope: CoroutineScope,
        dataSource: RemoteConfigRemoteDataSource
    ) {
        synchronized(lifecycleLock) {
            resyncJob?.cancel()
            resyncJob = null
            observationJob?.cancel()

            activeScope = scope
            activeDataSource = dataSource

            observationJob = scope.launch {
                launch {
                    synchronizeClock(dataSource.serverTimeProbe())
                }
                launch {
                    dataSource.observePublishedDocument().collect { event ->
                        when (event) {
                            is RemotePublishedDocumentEvent.Document -> {
                                ingestRemotePublishedMapAsync(
                                    rawMap = event.data,
                                    isFromFirestoreCache = event.isFromFirestoreCache,
                                    hasPendingWrites = event.hasPendingWrites
                                )
                                if (!event.isFromFirestoreCache && !event.hasPendingWrites) {
                                    triggerClockResyncIfNeeded(force = false)
                                }
                            }
                            is RemotePublishedDocumentEvent.Missing ->
                                handleMissingRemotePublishedDocument()
                            is RemotePublishedDocumentEvent.Error ->
                                handleRemoteError(event.throwable)
                        }
                    }
                }
                launch {
                    dataSource.observePublishedCampaignDocuments().collect { event ->
                        when (event) {
                            is RemoteCampaignsEvent.Snapshot -> {
                                ingestRemoteCampaignsAsync(
                                    rawDocs = event.documents,
                                    isFromFirestoreCache = event.isFromFirestoreCache,
                                    hasPendingWrites = event.hasPendingWrites
                                )
                                if (!event.isFromFirestoreCache && !event.hasPendingWrites) {
                                    triggerClockResyncIfNeeded(force = false)
                                }
                            }
                            is RemoteCampaignsEvent.Error ->
                                handleRemoteError(event.throwable)
                        }
                    }
                }
            }
        }
    }

    /**
     * Cancels all active remote observation streams and any in-flight clock resynchronization job.
     */
    fun stopObserving() {
        synchronized(lifecycleLock) {
            resyncJob?.cancel()
            resyncJob = null
            observationJob?.cancel()
            observationJob = null
            activeScope = null
            activeDataSource = null
        }
    }

    /**
     * Call after Firebase user sign-in completes (required for `/users/{uid}/meta/clock_sync`).
     * Immediately triggers a server clock sync so scheduled campaigns can activate with trusted time.
     */
    fun onUserSignedIn() {
        triggerClockResyncIfNeeded(force = true)
    }

    /**
     * Call when device network connectivity returns after being offline.
     * Triggers a server clock resync if the clock is untrusted, rebooted, or stale.
     */
    fun onNetworkReconnected() {
        triggerClockResyncIfNeeded(force = true)
    }

    /**
     * Call on Activity/app foreground resume.
     * Re-evaluates scheduled campaigns against the monotonic clock (catching reboots and expired
     * campaigns immediately) and automatically triggers a server clock resync if `needsResync` is true.
     */
    fun onAppForegrounded() {
        reevaluateSchedule()
        triggerClockResyncIfNeeded(force = false)
    }

    /**
     * Launches a coalesced server clock resync on the active observing scope if [force] is true
     * or if the current clock evaluation reports `needsResync == true` (unverified, post-reboot,
     * or older than `maxSyncAgeMs`).
     */
    fun triggerClockResyncIfNeeded(force: Boolean = false) {
        val eval = clockSynchronizer.evaluateNow()
        if (!force && !eval.needsResync) return

        synchronized(lifecycleLock) {
            val scope = activeScope ?: return
            val dataSource = activeDataSource ?: return
            val obsJob = observationJob
            if (obsJob == null || !obsJob.isActive) return
            if (resyncJob?.isActive == true) return

            resyncJob = scope.launch {
                synchronizeClock(dataSource.serverTimeProbe())
            }
        }
    }

    /**
     * Off-main-thread variant used by real-time Firestore snapshot collectors so disk cache writes
     * never block the UI/Main thread.
     */
    suspend fun ingestRemotePublishedMapAsync(
        rawMap: Map<String, Any?>,
        isFromFirestoreCache: Boolean = false,
        hasPendingWrites: Boolean = false
    ): Boolean {
        return when (val decoded = RemoteConfigFirestoreMapper.decodePublishedConfig(rawMap)) {
            is FirestoreDecodeResult.Failure -> {
                synchronized(stateLock) {
                    _state.update { current ->
                        current.copy(
                            lastValidationRejection = "[${decoded.code}] ${decoded.message}"
                        )
                    }
                }
                false
            }
            is FirestoreDecodeResult.Success -> {
                val candidate = decoded.value
                // Only persist server-confirmed (non-pending) configs to disk cache so an uncommitted
                // local write that Firestore later rejects can never become last-known-valid.
                if (!hasPendingWrites) {
                    val writeResult = cacheStore.savePublishedConfigAsync(candidate)
                    if (writeResult is CacheWriteResult.RejectedInvalid) {
                        synchronized(stateLock) {
                            _state.update { current ->
                                current.copy(
                                    lastValidationRejection = "[${writeResult.code}] ${writeResult.reason}"
                                )
                            }
                        }
                        return false
                    }
                }
                applyValidatedPublishedCandidate(
                    candidate = candidate,
                    isFromFirestoreCache = isFromFirestoreCache,
                    hasPendingWrites = hasPendingWrites
                )
                true
            }
        }
    }

    /**
     * Strictly decodes, validates, persists, and applies a remote `/app_config/published` document map.
     * If validation fails for ANY reason, the existing last-known-valid configuration is preserved untouched.
     */
    fun ingestRemotePublishedMap(
        rawMap: Map<String, Any?>,
        isFromFirestoreCache: Boolean = false,
        hasPendingWrites: Boolean = false
    ): Boolean {
        return when (val decoded = RemoteConfigFirestoreMapper.decodePublishedConfig(rawMap)) {
            is FirestoreDecodeResult.Failure -> {
                synchronized(stateLock) {
                    _state.update { current ->
                        current.copy(
                            lastValidationRejection = "[${decoded.code}] ${decoded.message}"
                        )
                    }
                }
                false
            }
            is FirestoreDecodeResult.Success -> {
                val candidate = decoded.value
                if (!hasPendingWrites) {
                    val writeResult = cacheStore.savePublishedConfig(candidate)
                    if (writeResult is CacheWriteResult.RejectedInvalid) {
                        synchronized(stateLock) {
                            _state.update { current ->
                                current.copy(
                                    lastValidationRejection = "[${writeResult.code}] ${writeResult.reason}"
                                )
                            }
                        }
                        return false
                    }
                }
                applyValidatedPublishedCandidate(
                    candidate = candidate,
                    isFromFirestoreCache = isFromFirestoreCache,
                    hasPendingWrites = hasPendingWrites
                )
                true
            }
        }
    }

    private fun applyValidatedPublishedCandidate(
        candidate: PublishedStorefrontConfig,
        isFromFirestoreCache: Boolean,
        hasPendingWrites: Boolean
    ) {
        synchronized(stateLock) {
            currentPublished = candidate
            currentSource = if (isFromFirestoreCache) ConfigSource.LOCAL_CACHE else ConfigSource.REMOTE_PUBLISHED

            // Only seed the authoritative server timestamp floor from confirmed server snapshots
            // (never from local pending estimates or offline cache snapshots).
            if (!isFromFirestoreCache && !hasPendingWrites) {
                clockSynchronizer.observeServerTimestampFloor(candidate.publishedAtEpochMs)
            }

            rebuildResolvedStateLocked(
                offlineOrDegraded = isFromFirestoreCache,
                lastValidationRejection = null,
                lastNetworkError = if (isFromFirestoreCache) _state.value.lastNetworkError else null
            )
        }
    }

    /**
     * Handles the case where `/app_config/published` has not been created on Firestore yet.
     * Retains the last-known-valid cache or bundled default without crashing.
     */
    fun handleMissingRemotePublishedDocument() {
        synchronized(stateLock) {
            rebuildResolvedStateLocked(
                offlineOrDegraded = false,
                lastValidationRejection = null,
                lastNetworkError = null
            )
        }
    }

    /**
     * Off-main-thread variant for real-time campaign snapshot ingestion.
     */
    suspend fun ingestRemoteCampaignsAsync(
        rawDocs: List<RawCampaignDoc>,
        isFromFirestoreCache: Boolean = false,
        hasPendingWrites: Boolean = false
    ) {
        val (validCampaigns, rejectedCount) = decodeCampaignBatch(rawDocs)
        if (!hasPendingWrites && (rawDocs.isEmpty() || validCampaigns.isNotEmpty())) {
            cacheStore.saveCampaignsAsync(validCampaigns)
        }
        synchronized(stateLock) {
            if (rawDocs.isEmpty() || validCampaigns.isNotEmpty()) {
                currentCampaigns = validCampaigns
            }
            rebuildResolvedStateLocked(
                offlineOrDegraded = isFromFirestoreCache,
                rejectedCampaignCount = rejectedCount
            )
        }
    }

    /**
     * Decodes and validates each remote campaign document independently so a single malformed
     * campaign document cannot break other valid scheduled campaigns.
     */
    fun ingestRemoteCampaigns(
        rawDocs: List<RawCampaignDoc>,
        isFromFirestoreCache: Boolean = false,
        hasPendingWrites: Boolean = false
    ) {
        val (validCampaigns, rejectedCount) = decodeCampaignBatch(rawDocs)
        if (!hasPendingWrites && (rawDocs.isEmpty() || validCampaigns.isNotEmpty())) {
            cacheStore.saveCampaigns(validCampaigns)
        }
        synchronized(stateLock) {
            if (rawDocs.isEmpty() || validCampaigns.isNotEmpty()) {
                currentCampaigns = validCampaigns
            }
            rebuildResolvedStateLocked(
                offlineOrDegraded = isFromFirestoreCache,
                rejectedCampaignCount = rejectedCount
            )
        }
    }

    private fun decodeCampaignBatch(rawDocs: List<RawCampaignDoc>): Pair<List<StorefrontCampaign>, Int> {
        val validCampaigns = mutableListOf<StorefrontCampaign>()
        var rejectedCount = 0
        for (doc in rawDocs) {
            when (val decoded = RemoteConfigFirestoreMapper.decodeCampaign(doc.id, doc.data)) {
                is FirestoreDecodeResult.Success -> validCampaigns += decoded.value
                is FirestoreDecodeResult.Failure -> rejectedCount++
            }
        }
        return validCampaigns to rejectedCount
    }

    /**
     * Handles Firestore connectivity or permission failures gracefully without discarding
     * the last-known-valid configuration or cached campaigns.
     */
    fun handleRemoteError(throwable: Throwable) {
        synchronized(stateLock) {
            _state.update { current ->
                current.copy(
                    offlineOrDegraded = true,
                    lastNetworkError = throwable.message ?: throwable::class.java.simpleName
                )
            }
        }
    }

    /**
     * Synchronizes the trustworthy server clock and re-evaluates scheduled campaigns.
     */
    suspend fun synchronizeClock(probe: ServerTimeProbe): ClockSyncAttemptResult {
        val attempt = withContext(ioDispatcher) {
            clockSynchronizer.synchronize(probe)
        }
        synchronized(stateLock) {
            val degraded = when (attempt) {
                is ClockSyncAttemptResult.Synced -> false
                is ClockSyncAttemptResult.Rejected -> _state.value.offlineOrDegraded
                is ClockSyncAttemptResult.Failed -> true
            }
            rebuildResolvedStateLocked(
                offlineOrDegraded = degraded
            )
        }
        return attempt
    }

    /**
     * Re-evaluates scheduled campaign activation against the current monotonic clock
     * (e.g., on Activity foreground resume or when [RemoteConfigRuntimeState.nextCampaignTransitionEpochMs] elapses).
     */
    fun reevaluateSchedule() {
        synchronized(stateLock) {
            rebuildResolvedStateLocked()
        }
    }

    private fun rebuildResolvedStateLocked(
        offlineOrDegraded: Boolean = _state.value.offlineOrDegraded,
        lastValidationRejection: String? = _state.value.lastValidationRejection,
        rejectedCampaignCount: Int = _state.value.rejectedCampaignCount,
        lastNetworkError: String? = _state.value.lastNetworkError
    ) {
        val clockEval = clockSynchronizer.evaluateNow()
        val resolved = CampaignScheduleEvaluator.resolveStorefrontConfig(
            published = currentPublished,
            source = currentSource,
            campaigns = currentCampaigns,
            clockEvaluation = clockEval,
            requireStrictTrustedClock = requireStrictTrustedClockForCampaigns
        )
        val nextTransition = CampaignScheduleEvaluator.nextTransitionEpochMs(
            campaigns = currentCampaigns,
            clockEvaluation = clockEval,
            requireStrictTrustedClock = requireStrictTrustedClockForCampaigns
        )

        _state.update { prev ->
            prev.copy(
                resolved = resolved,
                activePublished = currentPublished,
                activeCampaigns = currentCampaigns,
                clockEvaluation = clockEval,
                offlineOrDegraded = offlineOrDegraded,
                lastValidationRejection = lastValidationRejection,
                rejectedCampaignCount = rejectedCampaignCount,
                lastNetworkError = lastNetworkError,
                nextCampaignTransitionEpochMs = nextTransition
            )
        }
    }
}
