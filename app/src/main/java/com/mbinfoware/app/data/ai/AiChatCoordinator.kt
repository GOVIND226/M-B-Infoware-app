package com.mbinfoware.app.data.ai

import android.util.Log
import com.mbinfoware.app.data.model.AiChatMessageRecord
import com.mbinfoware.app.security.AppCheckDiagnostics
import com.mbinfoware.app.ui.viewmodel.StoreUiState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import java.util.UUID
import java.util.concurrent.atomic.AtomicReference
import kotlin.random.Random

data class AiChatSnapshot(
    val isLoadingHistory: Boolean = true,
    val messages: List<AiChatMessage> = emptyList(),
    val chatState: AiChatUiState = AiChatUiState.Idle,
    val lastFailedPrompt: String? = null
)

/**
 * Coordinates AI chat message sending, non-blocking Firestore persistence, off-main-thread
 * context construction, throttled streaming updates, bounded transient retries, cancellation,
 * optimistic/persisted reconciliation, and privacy-safe latency telemetry.
 */
class AiChatCoordinator(
    private val currentUserId: String,
    private val persistence: AiChatPersistence,
    private val aiAssistant: StoreAiAssistant,
    private val scope: CoroutineScope,
    private val defaultDispatcher: CoroutineDispatcher = Dispatchers.Default,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val clock: MonotonicClock = MonotonicClock.SYSTEM,
    private val telemetrySink: AiTelemetrySink = AndroidLogAiTelemetrySink,
    private val profiler: AiLatencyProfiler = AiLatencyProfiler(),
    private val requestTimeoutMs: Long = DEFAULT_REQUEST_TIMEOUT_MS,
    private val streamFlushIntervalMs: Long = DEFAULT_STREAM_FLUSH_INTERVAL_MS,
    private val maxPreTokenRetries: Int = DEFAULT_MAX_PRE_TOKEN_RETRIES,
    private val retryBaseDelayMs: Long = DEFAULT_RETRY_BASE_DELAY_MS,
    private val retryJitterProvider: (Int) -> Long = { Random.nextLong(0L, 140L) },
    private val appCheckStatusProvider: () -> String = { AppCheckDiagnostics.status.name },
    private val onSnapshotChanged: (AiChatSnapshot) -> Unit = {},
    private val onNotice: (String) -> Unit = {}
) {
    private val stateLock = Any()

    private var activeJob: Job? = null
    private var isRequestActive: Boolean = false
    private var activeRequestToken: Long = 0L
    private var userCancelledToken: Long = -1L

    private var persistedMessages: List<AiChatMessage> = emptyList()
    private var optimisticMessages: List<AiChatMessage> = emptyList()
    private var streamingMessage: AiChatMessage? = null
    private var lastFailedUserMsgId: String? = null
    private var lastFailedPrompt: String? = null
    private var lastSequenceOrder: Long = 0L
    private var isHistoryLoaded: Boolean = false
    private var chatState: AiChatUiState = AiChatUiState.Idle

    private val _lastMetrics = MutableStateFlow<AiRequestMetrics?>(null)
    val lastMetrics: StateFlow<AiRequestMetrics?> = _lastMetrics.asStateFlow()

    private val _latencyBaseline = MutableStateFlow(AiLatencyBaselineReport())
    val latencyBaseline: StateFlow<AiLatencyBaselineReport> = _latencyBaseline.asStateFlow()

    fun onPersistedRecordsReceived(records: List<AiChatMessageRecord>) {
        val mapped = records.map { rec ->
            AiChatMessage(
                id = rec.id,
                isUser = rec.sender == "USER",
                text = rec.text,
                isStreaming = false,
                matchedProductIds = rec.matchedProductIds,
                sequenceOrder = rec.sequenceOrder,
                createdAt = rec.createdAt
            )
        }
        val snapshot = synchronized(stateLock) {
            persistedMessages = mapped
            val maxSeq = mapped.maxOfOrNull { it.sequenceOrder } ?: 0L
            if (maxSeq > lastSequenceOrder) {
                lastSequenceOrder = maxSeq
            }
            val persistedIds = mapped.mapTo(HashSet(mapped.size)) { it.id }
            if (optimisticMessages.isNotEmpty()) {
                optimisticMessages = optimisticMessages.filterNot { it.id in persistedIds }
            }
            val currentStreaming = streamingMessage
            if (currentStreaming != null && !currentStreaming.isStreaming && currentStreaming.id in persistedIds) {
                streamingMessage = null
            }
            isHistoryLoaded = true
            buildSnapshotLocked()
        }
        onSnapshotChanged(snapshot)
    }

    fun onHistoryStreamError() {
        val snapshot = synchronized(stateLock) {
            isHistoryLoaded = true
            buildSnapshotLocked()
        }
        onSnapshotChanged(snapshot)
    }

    /**
     * Sends a prompt immediately:
     * 1. Rejects blank or duplicate/overlapping in-flight requests atomically.
     * 2. Shows the user message optimistically right away with deterministic sequence ordering.
     * 3. Persists the user message asynchronously in parallel (never blocks Gemini start).
     * 4. Builds grounded context on [defaultDispatcher] and starts streaming immediately.
     */
    fun sendMessage(rawPrompt: String, stateProvider: () -> StoreUiState): Boolean {
        val prompt = rawPrompt.trim()
        if (prompt.isEmpty()) return false

        val requestId = UUID.randomUUID().toString().replace("-", "").take(10)
        val userMsgId = "u_${UUID.randomUUID().toString().replace("-", "").take(12)}"
        val assistantMsgId = "a_${UUID.randomUUID().toString().replace("-", "").take(12)}"
        val sendStartNanos = clock.elapsedNanos()

        val priorHistory: List<AiChatMessage>
        val userSeq: Long
        val assistantSeq: Long
        val requestToken: Long
        val initialSnapshot: AiChatSnapshot

        synchronized(stateLock) {
            if (isRequestActive || activeJob?.isActive == true) {
                return false
            }
            isRequestActive = true
            activeRequestToken += 1L
            requestToken = activeRequestToken

            priorHistory = mergeMessagesLocked()
            // Reserve a deterministic consecutive pair [userSeq, assistantSeq] up front so
            // asynchronous persistence completion never swaps or duplicates ordering.
            val baseSeq = maxOf(System.currentTimeMillis(), lastSequenceOrder + 1L)
            userSeq = baseSeq
            assistantSeq = baseSeq + 1L
            lastSequenceOrder = assistantSeq

            val userMsg = AiChatMessage(
                id = userMsgId,
                isUser = true,
                text = prompt,
                isStreaming = false,
                sequenceOrder = userSeq
            )
            lastFailedUserMsgId = null
            lastFailedPrompt = null
            optimisticMessages = optimisticMessages + userMsg
            streamingMessage = null
            chatState = AiChatUiState.Loading
            initialSnapshot = buildSnapshotLocked()
        }
        onSnapshotChanged(initialSnapshot)

        // Fire-and-forget async user message persistence on IO dispatcher — never blocks Gemini!
        val userPersistStartOffsetMs = AtomicReference<Long?>(null)
        val userPersistDurationMs = AtomicReference<Long?>(null)
        val userPersistSucceeded = AtomicReference<Boolean?>(null)

        val userPersistJob = scope.launch(ioDispatcher) {
            val persistStart = clock.elapsedNanos()
            userPersistStartOffsetMs.set(nanosToMillis(sendStartNanos, persistStart))
            val result = persistence.saveMessage(
                uid = currentUserId,
                messageId = userMsgId,
                sender = "USER",
                text = prompt,
                matchedProductIds = emptyList(),
                sequenceOrder = userSeq
            )
            userPersistDurationMs.set(nanosToMillis(persistStart, clock.elapsedNanos()))
            userPersistSucceeded.set(result.isSuccess)
            result.onFailure { err ->
                val diag = AiErrorClassifier.diagnose(err)
                runCatching {
                    Log.w(
                        TAG,
                        "User chat persist failed req=$requestId stage=${AiFailureStage.USER_PERSIST.name} " +
                            "cat=${diag.category.name} ex=${diag.exceptionClass} apiCode=${diag.apiErrorCode ?: "none"}"
                    )
                }
            }
        }

        val job = scope.launch {
            val capturedState = stateProvider()

            // Off-main-thread intent classification, product ranking, and context assembly.
            val ctxBuildStart = clock.elapsedNanos()
            val prepared = withContext(defaultDispatcher) {
                aiAssistant.prepareRequest(
                    userQuestion = prompt,
                    history = priorHistory,
                    state = capturedState,
                    currentUserId = currentUserId,
                    currentUserMessageId = userMsgId,
                    clock = clock
                )
            }
            val ctxBuildEnd = clock.elapsedNanos()
            val contextBuildMs = nanosToMillis(ctxBuildStart, ctxBuildEnd)

            val geminiStartNanos = clock.elapsedNanos()
            val geminiStartOffsetMs = nanosToMillis(sendStartNanos, geminiStartNanos)

            val accumulated = StringBuilder(512)
            var hasEmittedFirstToken = false
            var streamEstablished = false
            var modelInitSucceeded = true
            var firstTokenNanos: Long? = null
            var lastChunkNanos: Long? = null
            var chunkCount = 0
            var uiPublishCount = 0
            var retryAttempts = 0
            var retryBackoffMs = 0L
            var isColdModelInit = false
            var modelInitMs = 0L
            var latestUsage: AiTokenUsage? = null
            var lastFlushNanos = 0L
            var lastFlushedLength = 0
            var lastRetryableDiag: AiErrorDiagnostic? = null
            val appCheckSnapshot = appCheckStatusProvider()

            fun flushStreamingUi(force: Boolean) {
                val now = clock.elapsedNanos()
                val elapsedSinceFlushMs = nanosToMillis(lastFlushNanos, now)
                val deltaChars = accumulated.length - lastFlushedLength
                if (!force && lastFlushNanos != 0L && elapsedSinceFlushMs < streamFlushIntervalMs) {
                    return
                }
                if (deltaChars <= 0 && !force) return

                val partial = accumulated.toString()
                lastFlushNanos = now
                lastFlushedLength = partial.length
                val snap = synchronized(stateLock) {
                    if (activeRequestToken != requestToken) return
                    streamingMessage = AiChatMessage(
                        id = assistantMsgId,
                        isUser = false,
                        text = partial,
                        isStreaming = true,
                        sequenceOrder = assistantSeq
                    )
                    chatState = AiChatUiState.Streaming(partial)
                    buildSnapshotLocked()
                }
                uiPublishCount += 1
                onSnapshotChanged(snap)
            }

            try {
                withTimeout(requestTimeoutMs) {
                    var attempt = 0
                    while (true) {
                        try {
                            aiAssistant.streamPreparedReply(prepared)
                                .flowOn(ioDispatcher)
                                .collect { chunk ->
                                streamEstablished = true
                                if (chunk.isColdModelInit) {
                                    isColdModelInit = true
                                    modelInitMs = chunk.modelInitMs
                                }
                                if (chunk.usage != null) {
                                    latestUsage = chunk.usage
                                }
                                if (chunk.text.isNotEmpty()) {
                                    val now = clock.elapsedNanos()
                                    chunkCount += 1
                                    lastChunkNanos = now
                                    accumulated.append(chunk.text)
                                    if (!hasEmittedFirstToken) {
                                        hasEmittedFirstToken = true
                                        firstTokenNanos = now
                                        // Flush immediately on the very first token to preserve instant TTFT.
                                        flushStreamingUi(force = true)
                                    } else {
                                        flushStreamingUi(force = false)
                                    }
                                }
                            }
                            break
                        } catch (e: Throwable) {
                            if (e is CancellationException) throw e
                            if (e is AiModelInitializationException) {
                                modelInitSucceeded = false
                            }
                            val attemptDiag = AiErrorClassifier.diagnose(e)
                            val elapsedMs = nanosToMillis(geminiStartNanos, clock.elapsedNanos())
                            val remainingMs = (requestTimeoutMs - elapsedMs).coerceAtLeast(0L)
                            val hasRetryBudget = requestTimeoutMs < MIN_RETRY_REMAINING_BUDGET_MS * 2L ||
                                remainingMs >= MIN_RETRY_REMAINING_BUDGET_MS
                            if (!hasEmittedFirstToken &&
                                attempt < maxPreTokenRetries &&
                                attemptDiag.isRetryableBeforeFirstToken &&
                                hasRetryBudget
                            ) {
                                lastRetryableDiag = attemptDiag
                                attempt += 1
                                retryAttempts = attempt
                                val expDelay = retryBaseDelayMs * (1L shl (attempt - 1))
                                val jitter = retryJitterProvider(attempt).coerceAtLeast(0L)
                                val backoff = expDelay + jitter
                                retryBackoffMs += backoff
                                delay(backoff)
                            } else {
                                throw e
                            }
                        }
                    }
                }

                // Flush any remaining buffered characters if final chunk was throttled.
                if (accumulated.length > lastFlushedLength) {
                    flushStreamingUi(force = true)
                }

                val finalReply = accumulated.toString().trim()
                if (finalReply.isNotEmpty()) {
                    val productsSnapshot = stateProvider().products
                    val postStart = clock.elapsedNanos()
                    val matchedIds = withContext(defaultDispatcher) {
                        aiAssistant.extractMentionedProductIds(finalReply, productsSnapshot)
                    }
                    val postProcessUs = nanosToMicros(postStart, clock.elapsedNanos())

                    val finalizedAssistantMsg = AiChatMessage(
                        id = assistantMsgId,
                        isUser = false,
                        text = finalReply,
                        isStreaming = false,
                        matchedProductIds = matchedIds,
                        sequenceOrder = assistantSeq
                    )

                    val completedSnap = synchronized(stateLock) {
                        if (activeRequestToken != requestToken) null else {
                            streamingMessage = null
                            optimisticMessages = optimisticMessages.filterNot { it.id == assistantMsgId } + finalizedAssistantMsg
                            chatState = AiChatUiState.Idle
                            lastFailedPrompt = null
                            lastFailedUserMsgId = null
                            isRequestActive = false
                            buildSnapshotLocked()
                        }
                    }
                    if (completedSnap != null) {
                        uiPublishCount += 1
                        onSnapshotChanged(completedSnap)
                    }

                    val completionEndNanos = clock.elapsedNanos()
                    val streamDrainMs = if (firstTokenNanos != null && lastChunkNanos != null) {
                        nanosToMillis(firstTokenNanos!!, lastChunkNanos!!)
                    } else null

                    val baseMetrics = AiRequestMetrics(
                        requestId = requestId,
                        modelName = aiAssistant.modelName,
                        thinkingConfigLabel = aiAssistant.thinkingConfigLabel,
                        intents = prepared.builtContext.intents,
                        contextChars = prepared.builtContext.charLength,
                        estimatedContextTokens = prepared.builtContext.estimatedTokens,
                        matchedProductsInContext = prepared.builtContext.matchedProductCount,
                        historyTurnsIncluded = prepared.historyTurnsIncluded,
                        contextBuildMs = contextBuildMs,
                        historyWindowUs = prepared.historyWindowUs,
                        contextBuildUs = prepared.contextBuildUs,
                        userPersistBlockedGemini = false,
                        userPersistStartOffsetMs = userPersistStartOffsetMs.get(),
                        userPersistDurationMs = userPersistDurationMs.get(),
                        userPersistSucceeded = userPersistSucceeded.get(),
                        geminiStartOffsetMs = geminiStartOffsetMs,
                        isColdModelInit = isColdModelInit,
                        modelInitMs = modelInitMs,
                        modelInitSucceeded = modelInitSucceeded,
                        appCheckStatus = appCheckSnapshot,
                        streamEstablished = streamEstablished,
                        firstChunkReceived = hasEmittedFirstToken,
                        retryBackoffMs = retryBackoffMs,
                        ttftMs = firstTokenNanos?.let { nanosToMillis(sendStartNanos, it) },
                        modelTtftMs = firstTokenNanos?.let { nanosToMillis(geminiStartNanos, it) },
                        streamDrainMs = streamDrainMs,
                        totalModelDurationMs = lastChunkNanos?.let { nanosToMillis(geminiStartNanos, it) },
                        postProcessUs = postProcessUs,
                        totalCompletionMs = nanosToMillis(sendStartNanos, completionEndNanos),
                        chunkCount = chunkCount,
                        uiPublishCount = uiPublishCount,
                        retryAttempts = retryAttempts,
                        responseChars = finalReply.length,
                        usage = latestUsage,
                        errorCategory = AiErrorCategory.NONE,
                        failureStage = AiFailureStage.NONE
                    )

                    // Persist assistant reply asynchronously on IO; NEVER discard the visible reply if Firestore fails.
                    scope.launch(ioDispatcher) {
                        val asstPersistStart = clock.elapsedNanos()
                        val saveResult = persistence.saveMessage(
                            uid = currentUserId,
                            messageId = assistantMsgId,
                            sender = "ASSISTANT",
                            text = finalReply,
                            matchedProductIds = matchedIds,
                            sequenceOrder = assistantSeq
                        )
                        val asstPersistMs = nanosToMillis(asstPersistStart, clock.elapsedNanos())
                        saveResult.onFailure { err ->
                            val diag = AiErrorClassifier.diagnose(err)
                            runCatching {
                                Log.w(
                                    TAG,
                                    "Assistant chat persist failed req=$requestId stage=${AiFailureStage.ASSISTANT_PERSIST.name} " +
                                        "cat=${diag.category.name} ex=${diag.exceptionClass} apiCode=${diag.apiErrorCode ?: "none"}"
                                )
                            }
                            onNotice("Reply shown, but could not sync to cloud history.")
                        }
                        // Join the background user-persist job ONLY for telemetry accuracy (never blocks UI or Gemini).
                        runCatching { userPersistJob.join() }
                        val finalMetrics = baseMetrics.copy(
                            userPersistStartOffsetMs = userPersistStartOffsetMs.get(),
                            userPersistDurationMs = userPersistDurationMs.get(),
                            userPersistSucceeded = userPersistSucceeded.get(),
                            assistantPersistDurationMs = asstPersistMs,
                            assistantPersistSucceeded = saveResult.isSuccess
                        )
                        _lastMetrics.value = finalMetrics
                        _latencyBaseline.value = profiler.record(finalMetrics)
                        telemetrySink.record(finalMetrics)
                    }
                } else {
                    val emptyDiag = AiErrorDiagnostic(
                        category = AiErrorCategory.EMPTY_RESPONSE,
                        exceptionClass = "EmptyResponse",
                        apiErrorCode = "EMPTY_RESPONSE",
                        isRetryableBeforeFirstToken = false
                    )
                    val emptySnap = synchronized(stateLock) {
                        if (activeRequestToken != requestToken) null else {
                            streamingMessage = null
                            lastFailedUserMsgId = userMsgId
                            lastFailedPrompt = prompt
                            chatState = AiChatUiState.Error(
                                message = AiErrorClassifier.userFriendlyMessage(emptyDiag, requestTimeoutMs / 1000L),
                                diagnosticRef = AiErrorClassifier.formatDiagnosticRef(
                                    stage = AiFailureStage.EMPTY_OUTPUT,
                                    diagnostic = emptyDiag,
                                    appCheckStatus = appCheckSnapshot,
                                    retryAttempts = retryAttempts
                                )
                            )
                            isRequestActive = false
                            buildSnapshotLocked()
                        }
                    }
                    emptySnap?.let(onSnapshotChanged)
                    recordTerminalMetrics(
                        requestId = requestId,
                        prepared = prepared,
                        contextBuildMs = contextBuildMs,
                        sendStartNanos = sendStartNanos,
                        geminiStartNanos = geminiStartNanos,
                        geminiStartOffsetMs = geminiStartOffsetMs,
                        firstTokenNanos = firstTokenNanos,
                        lastChunkNanos = lastChunkNanos,
                        userPersistStartOffsetMs = userPersistStartOffsetMs.get(),
                        userPersistDurationMs = userPersistDurationMs.get(),
                        userPersistSucceeded = userPersistSucceeded.get(),
                        chunkCount = chunkCount,
                        uiPublishCount = uiPublishCount,
                        retryAttempts = retryAttempts,
                        responseChars = 0,
                        usage = latestUsage,
                        errorCategory = AiErrorCategory.EMPTY_RESPONSE,
                        isColdModelInit = isColdModelInit,
                        modelInitMs = modelInitMs,
                        modelInitSucceeded = modelInitSucceeded,
                        appCheckStatus = appCheckSnapshot,
                        streamEstablished = streamEstablished,
                        firstChunkReceived = hasEmittedFirstToken,
                        retryBackoffMs = retryBackoffMs,
                        failureStage = AiFailureStage.EMPTY_OUTPUT,
                        diagnostic = emptyDiag
                    )
                }
            } catch (e: TimeoutCancellationException) {
                val diag = AiErrorClassifier.diagnose(e)
                val stage = resolveFailureStage(modelInitSucceeded, streamEstablished, e)
                val priorCode = lastRetryableDiag?.let { prev ->
                    listOfNotNull(prev.httpStatusCode?.toString(), prev.apiErrorCode ?: prev.category.name).joinToString("_")
                }
                val diagRef = AiErrorClassifier.formatDiagnosticRef(
                    stage = stage,
                    diagnostic = diag,
                    appCheckStatus = appCheckSnapshot,
                    retryAttempts = retryAttempts,
                    priorAttemptCode = priorCode
                )
                runCatching {
                    Log.e(
                        TAG,
                        "Gemini request timed out req=$requestId stage=${stage.name} ex=${diag.exceptionClass} " +
                            "modelInitOk=$modelInitSucceeded appCheck=$appCheckSnapshot streamOpen=$streamEstablished " +
                            "firstChunk=$hasEmittedFirstToken retries=$retryAttempts prev=${priorCode ?: "none"}"
                    )
                }
                val snap = finalizeFailureLocked(
                    requestToken = requestToken,
                    userMsgId = userMsgId,
                    prompt = prompt,
                    message = AiErrorClassifier.userFriendlyMessage(diag, requestTimeoutMs / 1000L),
                    diagnosticRef = diagRef
                )
                snap?.let(onSnapshotChanged)
                recordTerminalMetrics(
                    requestId = requestId,
                    prepared = prepared,
                    contextBuildMs = contextBuildMs,
                    sendStartNanos = sendStartNanos,
                    geminiStartNanos = geminiStartNanos,
                    geminiStartOffsetMs = geminiStartOffsetMs,
                    firstTokenNanos = firstTokenNanos,
                    lastChunkNanos = lastChunkNanos,
                    userPersistStartOffsetMs = userPersistStartOffsetMs.get(),
                    userPersistDurationMs = userPersistDurationMs.get(),
                    userPersistSucceeded = userPersistSucceeded.get(),
                    chunkCount = chunkCount,
                    uiPublishCount = uiPublishCount,
                    retryAttempts = retryAttempts,
                    responseChars = accumulated.length,
                    usage = latestUsage,
                    errorCategory = AiErrorCategory.TIMEOUT,
                    isColdModelInit = isColdModelInit,
                    modelInitMs = modelInitMs,
                    modelInitSucceeded = modelInitSucceeded,
                    appCheckStatus = appCheckSnapshot,
                    streamEstablished = streamEstablished,
                    firstChunkReceived = hasEmittedFirstToken,
                    retryBackoffMs = retryBackoffMs,
                    failureStage = stage,
                    diagnostic = diag
                )
            } catch (e: CancellationException) {
                val diag = AiErrorClassifier.diagnose(e)
                val stage = resolveFailureStage(modelInitSucceeded, streamEstablished, e)
                val snap = synchronized(stateLock) {
                    if (activeRequestToken != requestToken) null else {
                        val partial = streamingMessage?.takeIf { it.text.isNotBlank() }?.copy(isStreaming = false)
                        streamingMessage = null
                        if (partial != null && userCancelledToken == requestToken) {
                            optimisticMessages = optimisticMessages.filterNot { it.id == partial.id } + partial
                        }
                        if (chatState is AiChatUiState.Loading || chatState is AiChatUiState.Streaming) {
                            chatState = AiChatUiState.Idle
                        }
                        isRequestActive = false
                        buildSnapshotLocked()
                    }
                }
                snap?.let(onSnapshotChanged)
                recordTerminalMetrics(
                    requestId = requestId,
                    prepared = prepared,
                    contextBuildMs = contextBuildMs,
                    sendStartNanos = sendStartNanos,
                    geminiStartNanos = geminiStartNanos,
                    geminiStartOffsetMs = geminiStartOffsetMs,
                    firstTokenNanos = firstTokenNanos,
                    lastChunkNanos = lastChunkNanos,
                    userPersistStartOffsetMs = userPersistStartOffsetMs.get(),
                    userPersistDurationMs = userPersistDurationMs.get(),
                    userPersistSucceeded = userPersistSucceeded.get(),
                    chunkCount = chunkCount,
                    uiPublishCount = uiPublishCount,
                    retryAttempts = retryAttempts,
                    responseChars = accumulated.length,
                    usage = latestUsage,
                    errorCategory = AiErrorCategory.CANCELLED,
                    isColdModelInit = isColdModelInit,
                    modelInitMs = modelInitMs,
                    modelInitSucceeded = modelInitSucceeded,
                    appCheckStatus = appCheckSnapshot,
                    streamEstablished = streamEstablished,
                    firstChunkReceived = hasEmittedFirstToken,
                    retryBackoffMs = retryBackoffMs,
                    failureStage = stage,
                    diagnostic = diag
                )
                throw e
            } catch (e: Exception) {
                val diag = AiErrorClassifier.diagnose(e)
                val stage = resolveFailureStage(modelInitSucceeded, streamEstablished, e)
                runCatching {
                    Log.e(
                        TAG,
                        "Gemini request failed req=$requestId stage=${stage.name} cat=${diag.category.name} " +
                            "ex=${diag.exceptionClass} http=${diag.httpStatusCode ?: -1} apiCode=${diag.apiErrorCode ?: "none"} " +
                            "modelInitOk=$modelInitSucceeded appCheck=$appCheckSnapshot streamOpen=$streamEstablished " +
                            "firstChunk=$hasEmittedFirstToken retries=$retryAttempts"
                    )
                }
                val diagRef = AiErrorClassifier.formatDiagnosticRef(
                    stage = stage,
                    diagnostic = diag,
                    appCheckStatus = appCheckSnapshot,
                    retryAttempts = retryAttempts
                )
                val snap = finalizeFailureLocked(
                    requestToken = requestToken,
                    userMsgId = userMsgId,
                    prompt = prompt,
                    message = AiErrorClassifier.userFriendlyMessage(diag, requestTimeoutMs / 1000L),
                    diagnosticRef = diagRef
                )
                snap?.let(onSnapshotChanged)
                recordTerminalMetrics(
                    requestId = requestId,
                    prepared = prepared,
                    contextBuildMs = contextBuildMs,
                    sendStartNanos = sendStartNanos,
                    geminiStartNanos = geminiStartNanos,
                    geminiStartOffsetMs = geminiStartOffsetMs,
                    firstTokenNanos = firstTokenNanos,
                    lastChunkNanos = lastChunkNanos,
                    userPersistStartOffsetMs = userPersistStartOffsetMs.get(),
                    userPersistDurationMs = userPersistDurationMs.get(),
                    userPersistSucceeded = userPersistSucceeded.get(),
                    chunkCount = chunkCount,
                    uiPublishCount = uiPublishCount,
                    retryAttempts = retryAttempts,
                    responseChars = accumulated.length,
                    usage = latestUsage,
                    errorCategory = diag.category,
                    isColdModelInit = isColdModelInit,
                    modelInitMs = modelInitMs,
                    modelInitSucceeded = modelInitSucceeded,
                    appCheckStatus = appCheckSnapshot,
                    streamEstablished = streamEstablished,
                    firstChunkReceived = hasEmittedFirstToken,
                    retryBackoffMs = retryBackoffMs,
                    failureStage = stage,
                    diagnostic = diag
                )
            }
        }

        synchronized(stateLock) {
            if (activeRequestToken == requestToken) {
                activeJob = job
            }
        }
        return true
    }

    fun cancelActiveRequest() {
        val jobToCancel: Job?
        val snapshot: AiChatSnapshot?
        synchronized(stateLock) {
            if (!isRequestActive && activeJob?.isActive != true) return
            userCancelledToken = activeRequestToken
            jobToCancel = activeJob
            activeJob = null
            isRequestActive = false
            val partial = streamingMessage?.takeIf { it.text.isNotBlank() }?.copy(isStreaming = false)
            streamingMessage = null
            if (partial != null) {
                optimisticMessages = optimisticMessages.filterNot { it.id == partial.id } + partial
            }
            chatState = AiChatUiState.Idle
            snapshot = buildSnapshotLocked()
        }
        jobToCancel?.cancel()
        snapshot?.let(onSnapshotChanged)
    }

    fun retryLastMessage(stateProvider: () -> StoreUiState): Boolean {
        val retryPrompt: String
        val failedMsgId: String?
        val snap: AiChatSnapshot
        synchronized(stateLock) {
            if (isRequestActive || activeJob?.isActive == true) return false
            retryPrompt = lastFailedPrompt ?: return false
            failedMsgId = lastFailedUserMsgId
            lastFailedUserMsgId = null
            lastFailedPrompt = null
            streamingMessage = null
            if (failedMsgId != null) {
                optimisticMessages = optimisticMessages.filterNot { it.id == failedMsgId }
                persistedMessages = persistedMessages.filterNot { it.id == failedMsgId }
            }
            chatState = AiChatUiState.Idle
            snap = buildSnapshotLocked()
        }
        onSnapshotChanged(snap)
        if (failedMsgId != null) {
            scope.launch(ioDispatcher) {
                persistence.deleteMessage(currentUserId, failedMsgId)
            }
        }
        return sendMessage(retryPrompt, stateProvider)
    }

    fun clearChat() {
        val jobToCancel: Job?
        val snap: AiChatSnapshot
        synchronized(stateLock) {
            activeRequestToken += 1L
            jobToCancel = activeJob
            activeJob = null
            isRequestActive = false
            lastFailedUserMsgId = null
            lastFailedPrompt = null
            persistedMessages = emptyList()
            optimisticMessages = emptyList()
            streamingMessage = null
            chatState = AiChatUiState.Idle
            snap = buildSnapshotLocked()
        }
        jobToCancel?.cancel()
        onSnapshotChanged(snap)
        scope.launch(ioDispatcher) {
            persistence.clearMessages(currentUserId)
                .onSuccess { onNotice("Chat history cleared") }
                .onFailure { onNotice(it.localizedMessage ?: "Could not clear cloud chat history") }
        }
    }

    fun onCleared() {
        val jobToCancel = synchronized(stateLock) {
            activeRequestToken += 1L
            isRequestActive = false
            val j = activeJob
            activeJob = null
            j
        }
        jobToCancel?.cancel()
    }

    private fun finalizeFailureLocked(
        requestToken: Long,
        userMsgId: String,
        prompt: String,
        message: String,
        diagnosticRef: String? = null
    ): AiChatSnapshot? = synchronized(stateLock) {
        if (activeRequestToken != requestToken) return null
        val partial = streamingMessage?.takeIf { it.text.isNotBlank() }?.copy(isStreaming = false)
        streamingMessage = null
        if (partial != null) {
            optimisticMessages = optimisticMessages.filterNot { it.id == partial.id } + partial
        }
        lastFailedUserMsgId = userMsgId
        lastFailedPrompt = prompt
        chatState = AiChatUiState.Error(message = message, diagnosticRef = diagnosticRef)
        isRequestActive = false
        buildSnapshotLocked()
    }

    private fun resolveFailureStage(
        modelInitSucceeded: Boolean,
        streamEstablished: Boolean,
        error: Throwable
    ): AiFailureStage = when {
        !modelInitSucceeded || error is AiModelInitializationException -> AiFailureStage.MODEL_INIT
        streamEstablished -> AiFailureStage.STREAM_COLLECT
        else -> AiFailureStage.STREAM_OPEN
    }

    private fun recordTerminalMetrics(
        requestId: String,
        prepared: PreparedAiRequest,
        contextBuildMs: Long,
        sendStartNanos: Long,
        geminiStartNanos: Long,
        geminiStartOffsetMs: Long,
        firstTokenNanos: Long?,
        lastChunkNanos: Long?,
        userPersistStartOffsetMs: Long?,
        userPersistDurationMs: Long?,
        userPersistSucceeded: Boolean?,
        chunkCount: Int,
        uiPublishCount: Int,
        retryAttempts: Int,
        responseChars: Int,
        usage: AiTokenUsage?,
        errorCategory: AiErrorCategory,
        isColdModelInit: Boolean = false,
        modelInitMs: Long = 0L,
        modelInitSucceeded: Boolean = true,
        appCheckStatus: String = AppCheckDiagnostics.status.name,
        streamEstablished: Boolean = false,
        firstChunkReceived: Boolean = false,
        retryBackoffMs: Long = 0L,
        failureStage: AiFailureStage = AiFailureStage.NONE,
        diagnostic: AiErrorDiagnostic? = null
    ) {
        val endNanos = clock.elapsedNanos()
        val streamDrainMs = if (firstTokenNanos != null && lastChunkNanos != null) {
            nanosToMillis(firstTokenNanos, lastChunkNanos)
        } else null
        val metrics = AiRequestMetrics(
            requestId = requestId,
            modelName = aiAssistant.modelName,
            thinkingConfigLabel = aiAssistant.thinkingConfigLabel,
            intents = prepared.builtContext.intents,
            contextChars = prepared.builtContext.charLength,
            estimatedContextTokens = prepared.builtContext.estimatedTokens,
            matchedProductsInContext = prepared.builtContext.matchedProductCount,
            historyTurnsIncluded = prepared.historyTurnsIncluded,
            contextBuildMs = contextBuildMs,
            historyWindowUs = prepared.historyWindowUs,
            contextBuildUs = prepared.contextBuildUs,
            userPersistBlockedGemini = false,
            userPersistStartOffsetMs = userPersistStartOffsetMs,
            userPersistDurationMs = userPersistDurationMs,
            userPersistSucceeded = userPersistSucceeded,
            geminiStartOffsetMs = geminiStartOffsetMs,
            isColdModelInit = isColdModelInit,
            modelInitMs = modelInitMs,
            modelInitSucceeded = modelInitSucceeded,
            appCheckStatus = appCheckStatus,
            streamEstablished = streamEstablished,
            firstChunkReceived = firstChunkReceived,
            retryBackoffMs = retryBackoffMs,
            ttftMs = firstTokenNanos?.let { nanosToMillis(sendStartNanos, it) },
            modelTtftMs = firstTokenNanos?.let { nanosToMillis(geminiStartNanos, it) },
            streamDrainMs = streamDrainMs,
            totalModelDurationMs = lastChunkNanos?.let { nanosToMillis(geminiStartNanos, it) },
            totalCompletionMs = nanosToMillis(sendStartNanos, endNanos),
            chunkCount = chunkCount,
            uiPublishCount = uiPublishCount,
            retryAttempts = retryAttempts,
            responseChars = responseChars,
            usage = usage,
            errorCategory = errorCategory,
            failureStage = failureStage,
            exceptionClass = diagnostic?.exceptionClass,
            httpStatusCode = diagnostic?.httpStatusCode,
            apiErrorCode = diagnostic?.apiErrorCode
        )
        _lastMetrics.value = metrics
        _latencyBaseline.value = profiler.record(metrics)
        telemetrySink.record(metrics)
    }

    private fun mergeMessagesLocked(): List<AiChatMessage> {
        val byId = LinkedHashMap<String, AiChatMessage>(
            persistedMessages.size + optimisticMessages.size + 1
        )
        for (msg in persistedMessages) {
            byId[msg.id] = msg
        }
        for (opt in optimisticMessages) {
            if (opt.id !in byId) {
                byId[opt.id] = opt
            }
        }
        streamingMessage?.let { live ->
            if (live.id !in byId) {
                byId[live.id] = live
            }
        }
        return byId.values.sortedWith(
            compareBy<AiChatMessage> { it.sequenceOrder }.thenBy { it.id }
        )
    }

    private fun buildSnapshotLocked(): AiChatSnapshot = AiChatSnapshot(
        isLoadingHistory = !isHistoryLoaded,
        messages = mergeMessagesLocked(),
        chatState = chatState,
        lastFailedPrompt = lastFailedPrompt
    )

    companion object {
        private const val TAG = "StoreAiChat"
        const val DEFAULT_REQUEST_TIMEOUT_MS: Long = 60_000L
        const val MIN_RETRY_REMAINING_BUDGET_MS: Long = 15_000L
        const val DEFAULT_STREAM_FLUSH_INTERVAL_MS: Long = 50L
        const val DEFAULT_MAX_PRE_TOKEN_RETRIES: Int = 2
        const val DEFAULT_RETRY_BASE_DELAY_MS: Long = 350L
    }
}
