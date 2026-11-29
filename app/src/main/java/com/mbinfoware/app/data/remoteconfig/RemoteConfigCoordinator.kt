package com.mbinfoware.app.data.remoteconfig

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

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
 * Resilient Remote Configuration coordinator.
 *
 * Responsibilities:
 * 1. Synchronous cold-start bootstrap from verified local cache (with backup recovery), falling
 *    back to [DefaultStorefrontConfigs.BUNDLED_PUBLISHED] if empty or corrupted.
 * 2. Strict remote ingestion: invalid, malformed, missing/extra-field, or unsupported-schema
 *    Firestore documents are REJECTED and NEVER overwrite the last-known-valid configuration.
 * 3. Server clock synchronization integration & periodic campaign schedule re-evaluation.
 * 4. Offline-first resilience: network errors mark [RemoteConfigRuntimeState.offlineOrDegraded]
 *    while preserving the last-known-valid config and cached campaigns uninterrupted.
 */
class RemoteConfigCoordinator(
    private val cacheStore: RemoteConfigCacheStore,
    private val clockSynchronizer: ServerClockSynchronizer,
    private val requireStrictTrustedClockForCampaigns: Boolean = false
) {
    private var currentSource: ConfigSource
    private var currentPublished: PublishedStorefrontConfig
    private var currentCampaigns: List<StorefrontCampaign>
    private var observationJob: Job? = null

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

        // Seed server clock floor from our verified published config timestamp
        clockSynchronizer.observeServerTimestampFloor(currentPublished.publishedAtEpochMs)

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
            effectiveNowEpochMs = initialClock.effectiveNowEpochMs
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
     * Safe to call once per application/ViewModel lifecycle; subsequent calls cancel the prior stream job.
     */
    fun startObserving(
        scope: CoroutineScope,
        dataSource: RemoteConfigRemoteDataSource
    ) {
        observationJob?.cancel()
        observationJob = scope.launch {
            launch {
                synchronizeClock(dataSource.serverTimeProbe())
            }
            launch {
                dataSource.observePublishedDocument().collect { event ->
                    when (event) {
                        is RemotePublishedDocumentEvent.Document ->
                            ingestRemotePublishedMap(event.data, event.isFromFirestoreCache)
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
                        is RemoteCampaignsEvent.Snapshot ->
                            ingestRemoteCampaigns(event.documents, event.isFromFirestoreCache)
                        is RemoteCampaignsEvent.Error ->
                            handleRemoteError(event.throwable)
                    }
                }
            }
        }
    }

    fun stopObserving() {
        observationJob?.cancel()
        observationJob = null
    }

    /**
     * Strictly decodes, validates, persists, and applies a remote `/app_config/published` document map.
     * If validation fails for ANY reason, the existing last-known-valid configuration is preserved untouched.
     */
    @Synchronized
    fun ingestRemotePublishedMap(
        rawMap: Map<String, Any?>,
        isFromFirestoreCache: Boolean = false
    ): Boolean {
        return when (val decoded = RemoteConfigFirestoreMapper.decodePublishedConfig(rawMap)) {
            is FirestoreDecodeResult.Failure -> {
                _state.update { current ->
                    current.copy(
                        lastValidationRejection = "[${decoded.code}] ${decoded.message}"
                    )
                }
                false
            }
            is FirestoreDecodeResult.Success -> {
                val candidate = decoded.value
                val writeResult = cacheStore.savePublishedConfig(candidate)
                if (writeResult is CacheWriteResult.RejectedInvalid) {
                    _state.update { current ->
                        current.copy(
                            lastValidationRejection = "[${writeResult.code}] ${writeResult.reason}"
                        )
                    }
                    return false
                }

                currentPublished = candidate
                currentSource = if (isFromFirestoreCache) ConfigSource.LOCAL_CACHE else ConfigSource.REMOTE_PUBLISHED
                clockSynchronizer.observeServerTimestampFloor(candidate.publishedAtEpochMs)

                rebuildResolvedState(
                    offlineOrDegraded = isFromFirestoreCache,
                    lastValidationRejection = null,
                    lastNetworkError = if (isFromFirestoreCache) _state.value.lastNetworkError else null
                )
                true
            }
        }
    }

    /**
     * Handles the case where `/app_config/published` has not been created on Firestore yet.
     * Retains the last-known-valid cache or bundled default without crashing.
     */
    @Synchronized
    fun handleMissingRemotePublishedDocument() {
        rebuildResolvedState(
            offlineOrDegraded = false,
            lastValidationRejection = null,
            lastNetworkError = null
        )
    }

    /**
     * Decodes and validates each remote campaign document independently so a single malformed
     * campaign document cannot break other valid scheduled campaigns.
     */
    @Synchronized
    fun ingestRemoteCampaigns(
        rawDocs: List<RawCampaignDoc>,
        isFromFirestoreCache: Boolean = false
    ) {
        val validCampaigns = mutableListOf<StorefrontCampaign>()
        var rejectedCount = 0

        for (doc in rawDocs) {
            when (val decoded = RemoteConfigFirestoreMapper.decodeCampaign(doc.id, doc.data)) {
                is FirestoreDecodeResult.Success -> validCampaigns += decoded.value
                is FirestoreDecodeResult.Failure -> rejectedCount++
            }
        }

        // Only replace local campaign cache if we didn't suffer total corruption when non-empty docs arrived
        if (rawDocs.isEmpty() || validCampaigns.isNotEmpty()) {
            cacheStore.saveCampaigns(validCampaigns)
            currentCampaigns = validCampaigns
        }

        rebuildResolvedState(
            offlineOrDegraded = isFromFirestoreCache,
            rejectedCampaignCount = rejectedCount
        )
    }

    /**
     * Handles Firestore connectivity or permission failures gracefully without discarding
     * the last-known-valid configuration or cached campaigns.
     */
    @Synchronized
    fun handleRemoteError(throwable: Throwable) {
        _state.update { current ->
            current.copy(
                offlineOrDegraded = true,
                lastNetworkError = throwable.message ?: throwable::class.java.simpleName
            )
        }
    }

    /**
     * Synchronizes the trustworthy server clock and re-evaluates scheduled campaigns.
     */
    suspend fun synchronizeClock(probe: ServerTimeProbe): ClockSyncAttemptResult {
        val attempt = clockSynchronizer.synchronize(probe)
        synchronized(this) {
            rebuildResolvedState(
                offlineOrDegraded = _state.value.offlineOrDegraded || attempt is ClockSyncAttemptResult.Failed
            )
        }
        return attempt
    }

    /**
     * Re-evaluates scheduled campaign activation against the current monotonic clock
     * (e.g., on Activity foreground resume or when [RemoteConfigRuntimeState.nextCampaignTransitionEpochMs] elapses).
     */
    @Synchronized
    fun reevaluateSchedule() {
        rebuildResolvedState()
    }

    private fun rebuildResolvedState(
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
            effectiveNowEpochMs = clockEval.effectiveNowEpochMs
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
