package com.mbinfoware.app.data.ai

import android.util.Log
import com.google.firebase.ai.type.APINotConfiguredException
import com.google.firebase.ai.type.InvalidAPIKeyException
import com.google.firebase.ai.type.PromptBlockedException
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.ResponseStoppedException
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ServiceDisabledException
import com.google.firebase.ai.type.UnsupportedUserLocationException
import com.mbinfoware.app.security.AppCheckDiagnostics
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.Locale
import kotlin.math.ceil

/**
 * Sanitized error buckets for AI diagnostics and latency telemetry.
 * Never includes prompts, replies, tokens, API keys, or customer PII.
 */
enum class AiErrorCategory {
    NONE,
    TIMEOUT,
    OFFLINE_OR_NETWORK,
    AUTHENTICATION_FAILURE,
    APP_CHECK_REJECTED,
    MODEL_UNAVAILABLE_OR_CONFIG,
    INVALID_REQUEST,
    QUOTA_OR_RATE_LIMIT,
    SERVER_TRANSIENT,
    PROMPT_BLOCKED,
    EMPTY_RESPONSE,
    CANCELLED,
    UNKNOWN
}

/**
 * Exact lifecycle stage where a failure occurred.
 */
enum class AiFailureStage {
    NONE,
    CONTEXT_PREP,
    MODEL_INIT,
    STREAM_OPEN,
    STREAM_COLLECT,
    EMPTY_OUTPUT,
    USER_PERSIST,
    ASSISTANT_PERSIST
}

/**
 * Privacy-safe structured technical diagnostic extracted from a failure Throwable.
 * Contains only exception class name, optional HTTP status, sanitized API error token,
 * category, and retryability — never raw prompts, tokens, keys, or customer PII.
 */
data class AiErrorDiagnostic(
    val category: AiErrorCategory,
    val exceptionClass: String,
    val httpStatusCode: Int? = null,
    val apiErrorCode: String? = null,
    val isRetryableBeforeFirstToken: Boolean = false
)

data class AiTokenUsage(
    val promptTokens: Int = 0,
    val candidateTokens: Int = 0,
    val thoughtTokens: Int = 0,
    val cachedTokens: Int = 0,
    val totalTokens: Int = 0
)

/**
 * Privacy-safe per-request latency, lifecycle, and error diagnostic telemetry snapshot.
 * Contains strictly timing durations, structural counts, model metadata, and sanitized error metadata.
 */
data class AiRequestMetrics(
    val requestId: String,
    val modelName: String,
    val thinkingConfigLabel: String,
    val intents: Set<AiIntent>,
    val contextChars: Int,
    val estimatedContextTokens: Int,
    val matchedProductsInContext: Int,
    val historyTurnsIncluded: Int,
    val contextBuildMs: Long,
    val historyWindowUs: Long = 0L,
    val contextBuildUs: Long = 0L,
    val userPersistBlockedGemini: Boolean,
    val userPersistStartOffsetMs: Long? = null,
    val userPersistDurationMs: Long? = null,
    val userPersistSucceeded: Boolean? = null,
    val geminiStartOffsetMs: Long,
    val isColdModelInit: Boolean = false,
    val modelInitMs: Long = 0L,
    val modelInitSucceeded: Boolean = true,
    val appCheckStatus: String = AppCheckDiagnostics.status.name,
    val streamEstablished: Boolean = false,
    val firstChunkReceived: Boolean = false,
    val retryBackoffMs: Long = 0L,
    val ttftMs: Long? = null,
    val modelTtftMs: Long? = null,
    val streamDrainMs: Long? = null,
    val totalModelDurationMs: Long? = null,
    val postProcessUs: Long = 0L,
    val totalCompletionMs: Long,
    val assistantPersistDurationMs: Long? = null,
    val assistantPersistSucceeded: Boolean? = null,
    val chunkCount: Int = 0,
    val uiPublishCount: Int = 0,
    val retryAttempts: Int = 0,
    val responseChars: Int = 0,
    val usage: AiTokenUsage? = null,
    val errorCategory: AiErrorCategory = AiErrorCategory.NONE,
    val failureStage: AiFailureStage = AiFailureStage.NONE,
    val exceptionClass: String? = null,
    val httpStatusCode: Int? = null,
    val apiErrorCode: String? = null
) {
    /**
     * Single-line structured log payload strictly free of PII, tokens, API keys, prompts, or reply content.
     */
    fun toSanitizedLogLine(): String {
        val intentsStr = intents.joinToString(",") { it.name }
        val usageStr = usage?.let {
            "promptTok=${it.promptTokens} candTok=${it.candidateTokens} thoughtTok=${it.thoughtTokens} cachedTok=${it.cachedTokens} totalTok=${it.totalTokens}"
        } ?: "usage=unavailable"
        return buildString {
            append("req=").append(requestId)
            append(" model=").append(modelName)
            append(" thinking=").append(thinkingConfigLabel)
            append(" intents=[").append(intentsStr).append(']')
            append(" ctxChars=").append(contextChars)
            append(" estCtxTok=").append(estimatedContextTokens)
            append(" ctxProducts=").append(matchedProductsInContext)
            append(" histTurns=").append(historyTurnsIncluded)
            append(" histUs=").append(historyWindowUs)
            append(" ctxUs=").append(contextBuildUs)
            append(" ctxBuildMs=").append(contextBuildMs)
            append(" userPersistBlocked=").append(userPersistBlockedGemini)
            append(" userPersistOffsetMs=").append(userPersistStartOffsetMs ?: -1)
            append(" userPersistMs=").append(userPersistDurationMs ?: -1)
            append(" userPersistOk=").append(userPersistSucceeded ?: "pending")
            append(" geminiStartMs=").append(geminiStartOffsetMs)
            append(" coldInit=").append(isColdModelInit)
            append(" modelInitMs=").append(modelInitMs)
            append(" modelInitOk=").append(modelInitSucceeded)
            append(" appCheck=").append(appCheckStatus)
            append(" streamOpen=").append(streamEstablished)
            append(" firstChunk=").append(firstChunkReceived)
            append(" retryWaitMs=").append(retryBackoffMs)
            append(" ttftMs=").append(ttftMs ?: -1)
            append(" modelTtftMs=").append(modelTtftMs ?: -1)
            append(" streamDrainMs=").append(streamDrainMs ?: -1)
            append(" modelTotalMs=").append(totalModelDurationMs ?: -1)
            append(" postUs=").append(postProcessUs)
            append(" totalMs=").append(totalCompletionMs)
            append(" asstPersistMs=").append(assistantPersistDurationMs ?: -1)
            append(" asstPersistOk=").append(assistantPersistSucceeded ?: "none")
            append(" chunks=").append(chunkCount)
            append(" uiFlushes=").append(uiPublishCount)
            append(" retries=").append(retryAttempts)
            append(" respChars=").append(responseChars)
            append(' ').append(usageStr)
            append(" err=").append(errorCategory.name)
            if (failureStage != AiFailureStage.NONE) {
                append(" stage=").append(failureStage.name)
            }
            if (!exceptionClass.isNullOrBlank()) {
                append(" ex=").append(exceptionClass)
            }
            if (httpStatusCode != null) {
                append(" http=").append(httpStatusCode)
            }
            if (!apiErrorCode.isNullOrBlank()) {
                append(" apiCode=").append(apiErrorCode)
            }
        }
    }
}

data class AiPercentileStats(
    val sampleCount: Int = 0,
    val min: Long = 0L,
    val p50: Long = 0L,
    val p95: Long = 0L,
    val max: Long = 0L,
    val mean: Double = 0.0
)

data class AiLatencyBaselineReport(
    val sampleCount: Int = 0,
    val errorCount: Int = 0,
    val retryCount: Int = 0,
    val coldInitCount: Int = 0,
    val userPersistBlockedCount: Int = 0,
    val userPersistMs: AiPercentileStats = AiPercentileStats(),
    val historyWindowUs: AiPercentileStats = AiPercentileStats(),
    val contextBuildUs: AiPercentileStats = AiPercentileStats(),
    val modelInitMs: AiPercentileStats = AiPercentileStats(),
    val modelTtftMs: AiPercentileStats = AiPercentileStats(),
    val streamDrainMs: AiPercentileStats = AiPercentileStats(),
    val totalModelDurationMs: AiPercentileStats = AiPercentileStats(),
    val postProcessUs: AiPercentileStats = AiPercentileStats(),
    val assistantPersistMs: AiPercentileStats = AiPercentileStats(),
    val endToEndTtftMs: AiPercentileStats = AiPercentileStats(),
    val endToEndCompletionMs: AiPercentileStats = AiPercentileStats(),
    val contextChars: AiPercentileStats = AiPercentileStats()
) {
    fun toFormattedSummary(): String = buildString {
        appendLine("AI Lifecycle Baseline Summary (samples=$sampleCount, errors=$errorCount, retries=$retryCount, coldInits=$coldInitCount, userPersistBlocked=$userPersistBlockedCount)")
        appendLine("  User Persist (ms)    : p50=${userPersistMs.p50} p95=${userPersistMs.p95} max=${userPersistMs.max} (n=${userPersistMs.sampleCount})")
        appendLine("  History Window (us)  : p50=${historyWindowUs.p50} p95=${historyWindowUs.p95} max=${historyWindowUs.max}")
        appendLine("  Context Build (us)   : p50=${contextBuildUs.p50} p95=${contextBuildUs.p95} max=${contextBuildUs.max}")
        appendLine("  Context Size (chars) : p50=${contextChars.p50} p95=${contextChars.p95} max=${contextChars.max}")
        appendLine("  Model Init (ms)      : p50=${modelInitMs.p50} p95=${modelInitMs.p95} max=${modelInitMs.max}")
        appendLine("  Gemini TTFT (ms)     : p50=${modelTtftMs.p50} p95=${modelTtftMs.p95} max=${modelTtftMs.max}")
        appendLine("  Stream Drain (ms)    : p50=${streamDrainMs.p50} p95=${streamDrainMs.p95} max=${streamDrainMs.max}")
        appendLine("  Gemini Total (ms)    : p50=${totalModelDurationMs.p50} p95=${totalModelDurationMs.p95} max=${totalModelDurationMs.max}")
        appendLine("  Post-Process (us)    : p50=${postProcessUs.p50} p95=${postProcessUs.p95} max=${postProcessUs.max}")
        appendLine("  Asst Persist (ms)    : p50=${assistantPersistMs.p50} p95=${assistantPersistMs.p95} max=${assistantPersistMs.max}")
        appendLine("  End-to-End TTFT (ms) : p50=${endToEndTtftMs.p50} p95=${endToEndTtftMs.p95} max=${endToEndTtftMs.max}")
        appendLine("  End-to-End Total(ms) : p50=${endToEndCompletionMs.p50} p95=${endToEndCompletionMs.p95} max=${endToEndCompletionMs.max}")
    }.trimEnd()
}

/**
 * Bounded, thread-safe rolling latency profiler that summarizes stage-by-stage p50/p95 timings
 * strictly from PII-free [AiRequestMetrics].
 */
class AiLatencyProfiler(
    private val maxSamples: Int = 100
) {
    private val lock = Any()
    private val samples = ArrayDeque<AiRequestMetrics>()

    fun record(metrics: AiRequestMetrics): AiLatencyBaselineReport = synchronized(lock) {
        if (samples.size >= maxSamples) {
            samples.removeFirst()
        }
        samples.addLast(metrics)
        computeReportLocked()
    }

    fun snapshot(): AiLatencyBaselineReport = synchronized(lock) {
        computeReportLocked()
    }

    fun clear() = synchronized(lock) {
        samples.clear()
    }

    private fun computeReportLocked(): AiLatencyBaselineReport {
        if (samples.isEmpty()) return AiLatencyBaselineReport()
        val list = samples.toList()
        return AiLatencyBaselineReport(
            sampleCount = list.size,
            errorCount = list.count { it.errorCategory != AiErrorCategory.NONE && it.errorCategory != AiErrorCategory.CANCELLED },
            retryCount = list.sumOf { it.retryAttempts },
            coldInitCount = list.count { it.isColdModelInit },
            userPersistBlockedCount = list.count { it.userPersistBlockedGemini },
            userPersistMs = computePercentiles(list.mapNotNull { it.userPersistDurationMs }),
            historyWindowUs = computePercentiles(list.map { it.historyWindowUs }),
            contextBuildUs = computePercentiles(list.map { it.contextBuildUs }),
            modelInitMs = computePercentiles(list.map { it.modelInitMs }),
            modelTtftMs = computePercentiles(list.mapNotNull { it.modelTtftMs }),
            streamDrainMs = computePercentiles(list.mapNotNull { it.streamDrainMs }),
            totalModelDurationMs = computePercentiles(list.mapNotNull { it.totalModelDurationMs }),
            postProcessUs = computePercentiles(list.map { it.postProcessUs }),
            assistantPersistMs = computePercentiles(list.mapNotNull { it.assistantPersistDurationMs }),
            endToEndTtftMs = computePercentiles(list.mapNotNull { it.ttftMs }),
            endToEndCompletionMs = computePercentiles(list.map { it.totalCompletionMs }),
            contextChars = computePercentiles(list.map { it.contextChars.toLong() })
        )
    }

    companion object {
        internal fun computePercentiles(values: List<Long>): AiPercentileStats {
            if (values.isEmpty()) return AiPercentileStats()
            val sorted = values.sorted()
            val n = sorted.size
            fun pct(p: Double): Long {
                val idx = (ceil(p * n).toInt() - 1).coerceIn(0, n - 1)
                return sorted[idx]
            }
            return AiPercentileStats(
                sampleCount = n,
                min = sorted.first(),
                p50 = pct(0.50),
                p95 = pct(0.95),
                max = sorted.last(),
                mean = sorted.average()
            )
        }
    }
}

fun interface MonotonicClock {
    fun elapsedNanos(): Long

    companion object {
        val SYSTEM = MonotonicClock { System.nanoTime() }
    }
}

fun interface AiTelemetrySink {
    fun record(metrics: AiRequestMetrics)
}

object AndroidLogAiTelemetrySink : AiTelemetrySink {
    private const val TAG = "MbAiLatency"

    override fun record(metrics: AiRequestMetrics) {
        // Safely wrap android.util.Log so JVM unit tests run without Robolectric or Log mocks.
        runCatching {
            if (metrics.errorCategory == AiErrorCategory.NONE) {
                Log.i(TAG, metrics.toSanitizedLogLine())
            } else {
                Log.w(TAG, metrics.toSanitizedLogLine())
            }
        }
    }
}

object AiErrorClassifier {
    private val HTTP_STATUS_REGEX = Regex("\\b(400|401|403|404|408|429|500|502|503|504)\\b")

    /**
     * Produces a privacy-safe structured diagnostic from any Throwable thrown during AI execution.
     *
     * IMPORTANT: `firebase-ai`'s `APIControllerKt.validateResponse()` wraps nearly all non-200
     * HTTP/gRPC server responses (including permanent 400 INVALID_ARGUMENT, 401 UNAUTHENTICATED,
     * 403 PERMISSION_DENIED / App Check rejection, and 404 NOT_FOUND) into `ServerException`.
     * Therefore we MUST inspect error codes and message markers BEFORE ever treating a
     * `ServerException` as `SERVER_TRANSIENT` or retryable.
     */
    fun diagnose(error: Throwable): AiErrorDiagnostic {
        val chain = generateSequence(error) { it.cause }.toList()
        val primaryClass = (chain.firstOrNull { it !is AiModelInitializationException } ?: error)
            .javaClass.simpleName.ifBlank { "Throwable" }
        val combinedMsg = chain.mapNotNull { it.message }.joinToString(" ").lowercase(Locale.ROOT)
        val detectedHttp = HTTP_STATUS_REGEX.find(combinedMsg)?.groupValues?.getOrNull(1)?.toIntOrNull()

        // 1. Strict SDK & coroutine exception types with unambiguous meaning
        if (chain.any { it is TimeoutCancellationException || it is RequestTimeoutException || it is SocketTimeoutException }) {
            val isOuterCoroutineTimeout = error is TimeoutCancellationException || chain.any { it is TimeoutCancellationException }
            return AiErrorDiagnostic(
                category = AiErrorCategory.TIMEOUT,
                exceptionClass = primaryClass,
                httpStatusCode = detectedHttp ?: 408,
                apiErrorCode = if (isOuterCoroutineTimeout) "REQUEST_TIMEOUT" else "SDK_TIMEOUT",
                isRetryableBeforeFirstToken = !isOuterCoroutineTimeout
            )
        }
        if (chain.any { it is CancellationException }) {
            return AiErrorDiagnostic(
                category = AiErrorCategory.CANCELLED,
                exceptionClass = primaryClass,
                apiErrorCode = "CANCELLED",
                isRetryableBeforeFirstToken = false
            )
        }
        if (chain.any { it is QuotaExceededException }) {
            return AiErrorDiagnostic(
                category = AiErrorCategory.QUOTA_OR_RATE_LIMIT,
                exceptionClass = primaryClass,
                httpStatusCode = detectedHttp ?: 429,
                apiErrorCode = "RESOURCE_EXHAUSTED",
                isRetryableBeforeFirstToken = true
            )
        }
        if (chain.any { it is InvalidAPIKeyException }) {
            return AiErrorDiagnostic(
                category = AiErrorCategory.AUTHENTICATION_FAILURE,
                exceptionClass = primaryClass,
                httpStatusCode = detectedHttp ?: 401,
                apiErrorCode = "INVALID_API_KEY",
                isRetryableBeforeFirstToken = false
            )
        }
        if (chain.any { it is APINotConfiguredException }) {
            return AiErrorDiagnostic(
                category = AiErrorCategory.MODEL_UNAVAILABLE_OR_CONFIG,
                exceptionClass = primaryClass,
                httpStatusCode = detectedHttp ?: 403,
                apiErrorCode = "API_NOT_CONFIGURED",
                isRetryableBeforeFirstToken = false
            )
        }
        if (chain.any { it is ServiceDisabledException }) {
            return AiErrorDiagnostic(
                category = AiErrorCategory.MODEL_UNAVAILABLE_OR_CONFIG,
                exceptionClass = primaryClass,
                httpStatusCode = detectedHttp ?: 403,
                apiErrorCode = "SERVICE_DISABLED",
                isRetryableBeforeFirstToken = false
            )
        }
        if (chain.any { it is UnsupportedUserLocationException }) {
            return AiErrorDiagnostic(
                category = AiErrorCategory.MODEL_UNAVAILABLE_OR_CONFIG,
                exceptionClass = primaryClass,
                httpStatusCode = detectedHttp ?: 400,
                apiErrorCode = "UNSUPPORTED_LOCATION",
                isRetryableBeforeFirstToken = false
            )
        }
        if (chain.any { it is PromptBlockedException || it is ResponseStoppedException }) {
            return AiErrorDiagnostic(
                category = AiErrorCategory.PROMPT_BLOCKED,
                exceptionClass = primaryClass,
                apiErrorCode = if (chain.any { it is PromptBlockedException }) "PROMPT_BLOCKED" else "RESPONSE_STOPPED",
                isRetryableBeforeFirstToken = false
            )
        }
        if (chain.any { it is UnknownHostException || it is IOException }) {
            val isDnsOffline = chain.any { it is UnknownHostException }
            return AiErrorDiagnostic(
                category = AiErrorCategory.OFFLINE_OR_NETWORK,
                exceptionClass = primaryClass,
                apiErrorCode = if (isDnsOffline) "DNS_UNRESOLVED" else "IO_ERROR",
                isRetryableBeforeFirstToken = !isDnsOffline
            )
        }

        // 2. Inspect server / API message markers BEFORE generic ServerException fallback.
        // App Check rejection (403 / App Check / attestation / permission denied)
        val isAppCheck = combinedMsg.contains("app check") ||
            combinedMsg.contains("appcheck") ||
            combinedMsg.contains("attestation") ||
            combinedMsg.contains("recaptcha") ||
            combinedMsg.contains("x-firebase-appcheck") ||
            combinedMsg.contains("firebase app check")
        if (isAppCheck) {
            return AiErrorDiagnostic(
                category = AiErrorCategory.APP_CHECK_REJECTED,
                exceptionClass = primaryClass,
                httpStatusCode = detectedHttp ?: 403,
                apiErrorCode = "APP_CHECK_INVALID",
                isRetryableBeforeFirstToken = false
            )
        }

        // Authentication / token / API key failure (401 / UNAUTHENTICATED / invalid auth)
        val isAuthFailure = detectedHttp == 401 ||
            combinedMsg.contains("unauthenticated") ||
            combinedMsg.contains("invalid authentication") ||
            combinedMsg.contains("auth token") ||
            combinedMsg.contains("id token") ||
            combinedMsg.contains("api key") ||
            combinedMsg.contains("invalid credentials") ||
            combinedMsg.contains("sign in")
        if (isAuthFailure) {
            return AiErrorDiagnostic(
                category = AiErrorCategory.AUTHENTICATION_FAILURE,
                exceptionClass = primaryClass,
                httpStatusCode = detectedHttp ?: 401,
                apiErrorCode = "UNAUTHENTICATED",
                isRetryableBeforeFirstToken = false
            )
        }

        // Permission denied / 403 without explicit App Check wording (frequently App Check enforcement or disabled backend)
        if (detectedHttp == 403 || combinedMsg.contains("permission_denied") || combinedMsg.contains("permission denied") || combinedMsg.contains("forbidden")) {
            return AiErrorDiagnostic(
                category = AiErrorCategory.APP_CHECK_REJECTED,
                exceptionClass = primaryClass,
                httpStatusCode = 403,
                apiErrorCode = "PERMISSION_DENIED",
                isRetryableBeforeFirstToken = false
            )
        }

        // Unsupported ThinkingConfig / model config / model not found (400 thinkingConfig or 404 model)
        val isThinkingConfigError = (combinedMsg.contains("thinking") || combinedMsg.contains("thinking_level") || combinedMsg.contains("thinkinglevel") || combinedMsg.contains("thinking_config") || combinedMsg.contains("thinkingconfig") || combinedMsg.contains("thinking_budget")) &&
            (combinedMsg.contains("not support") || combinedMsg.contains("unsupported") || combinedMsg.contains("invalid") || combinedMsg.contains("minimal") || detectedHttp == 400)
        if (isThinkingConfigError) {
            return AiErrorDiagnostic(
                category = AiErrorCategory.MODEL_UNAVAILABLE_OR_CONFIG,
                exceptionClass = primaryClass,
                httpStatusCode = detectedHttp ?: 400,
                apiErrorCode = "THINKING_CONFIG_UNSUPPORTED",
                isRetryableBeforeFirstToken = false
            )
        }

        val isModelNotFoundOrUnavailable = detectedHttp == 404 ||
            combinedMsg.contains("not_found") ||
            combinedMsg.contains("url not found") ||
            combinedMsg.contains("is not found for api version") ||
            combinedMsg.contains("is not supported for generatecontent") ||
            combinedMsg.contains("model not found") ||
            combinedMsg.contains("genai config not found") ||
            combinedMsg.contains("publisher model") && combinedMsg.contains("not found")
        if (isModelNotFoundOrUnavailable) {
            return AiErrorDiagnostic(
                category = AiErrorCategory.MODEL_UNAVAILABLE_OR_CONFIG,
                exceptionClass = primaryClass,
                httpStatusCode = detectedHttp ?: 404,
                apiErrorCode = "MODEL_NOT_FOUND",
                isRetryableBeforeFirstToken = false
            )
        }

        // Generic HTTP 400 / INVALID_ARGUMENT / bad request payload (NEVER retryable!)
        val isInvalidRequest = detectedHttp == 400 ||
            combinedMsg.contains("invalid_argument") ||
            combinedMsg.contains("invalid argument") ||
            combinedMsg.contains("bad request") ||
            combinedMsg.contains("invalid value at") ||
            combinedMsg.contains("invalid json payload") ||
            combinedMsg.contains("unknown name") ||
            combinedMsg.contains("cannot set both")
        if (isInvalidRequest) {
            return AiErrorDiagnostic(
                category = AiErrorCategory.INVALID_REQUEST,
                exceptionClass = primaryClass,
                httpStatusCode = detectedHttp ?: 400,
                apiErrorCode = "INVALID_ARGUMENT",
                isRetryableBeforeFirstToken = false
            )
        }

        // Rate limit / quota (429 / RESOURCE_EXHAUSTED)
        if (detectedHttp == 429 ||
            combinedMsg.contains("quota") ||
            combinedMsg.contains("resource_exhausted") ||
            combinedMsg.contains("rate limit") ||
            combinedMsg.contains("too many requests")
        ) {
            return AiErrorDiagnostic(
                category = AiErrorCategory.QUOTA_OR_RATE_LIMIT,
                exceptionClass = primaryClass,
                httpStatusCode = detectedHttp ?: 429,
                apiErrorCode = "RESOURCE_EXHAUSTED",
                isRetryableBeforeFirstToken = true
            )
        }

        // Genuine transient server errors (500 / 502 / 503 / 504 / UNAVAILABLE / overloaded / internal)
        val isTransientServer = detectedHttp in setOf(500, 502, 503, 504) ||
            combinedMsg.contains("unavailable") ||
            combinedMsg.contains("overloaded") ||
            combinedMsg.contains("try again later") ||
            combinedMsg.contains("high demand") ||
            combinedMsg.contains("internal error") ||
            combinedMsg.contains("backend error") ||
            combinedMsg.contains("deadline_exceeded") ||
            combinedMsg.contains("deadline exceeded") ||
            combinedMsg.contains("service is currently")
        if (isTransientServer) {
            return AiErrorDiagnostic(
                category = AiErrorCategory.SERVER_TRANSIENT,
                exceptionClass = primaryClass,
                httpStatusCode = detectedHttp ?: 503,
                apiErrorCode = if (combinedMsg.contains("deadline")) "DEADLINE_EXCEEDED" else "UNAVAILABLE",
                isRetryableBeforeFirstToken = true
            )
        }

        if (combinedMsg.contains("timeout") || combinedMsg.contains("timed out")) {
            return AiErrorDiagnostic(
                category = AiErrorCategory.TIMEOUT,
                exceptionClass = primaryClass,
                httpStatusCode = detectedHttp ?: 408,
                apiErrorCode = "TIMEOUT",
                isRetryableBeforeFirstToken = true
            )
        }

        if (combinedMsg.contains("unable to resolve host") ||
            combinedMsg.contains("no address associated") ||
            combinedMsg.contains("network") ||
            combinedMsg.contains("offline") ||
            combinedMsg.contains("connection reset") ||
            combinedMsg.contains("failed to connect")
        ) {
            val isOffline = combinedMsg.contains("unable to resolve host") ||
                combinedMsg.contains("no address associated") ||
                combinedMsg.contains("offline")
            return AiErrorDiagnostic(
                category = AiErrorCategory.OFFLINE_OR_NETWORK,
                exceptionClass = primaryClass,
                apiErrorCode = if (isOffline) "OFFLINE" else "NETWORK_ERROR",
                isRetryableBeforeFirstToken = !isOffline
            )
        }

        // Unclassified ServerException (e.g. an unexpected 4xx or unrecognized gRPC error):
        // Do NOT mask it as SERVER_TRANSIENT and do NOT blindly retry unknown server rejections.
        if (chain.any { it is ServerException }) {
            return AiErrorDiagnostic(
                category = AiErrorCategory.UNKNOWN,
                exceptionClass = primaryClass,
                httpStatusCode = detectedHttp,
                apiErrorCode = "SERVER_ERROR_UNCLASSIFIED",
                isRetryableBeforeFirstToken = false
            )
        }

        return AiErrorDiagnostic(
            category = AiErrorCategory.UNKNOWN,
            exceptionClass = primaryClass,
            httpStatusCode = detectedHttp,
            apiErrorCode = "UNKNOWN",
            isRetryableBeforeFirstToken = false
        )
    }

    fun classify(error: Throwable): AiErrorCategory = diagnose(error).category

    /**
     * Only retry genuinely transient pre-first-token failures (5xx/UNAVAILABLE, 429 quota,
     * SDK-level socket timeout, transient connection drops).
     * NEVER retries 400 INVALID_ARGUMENT, model/thinking config errors, 401 auth, 403 App Check,
     * 404 model not found, offline DNS failures, cancellation, or outer request timeout.
     */
    fun isRetryableBeforeFirstToken(error: Throwable): Boolean {
        if (error is CancellationException) return false
        return diagnose(error).isRetryableBeforeFirstToken
    }

    fun userFriendlyMessage(error: Throwable, timeoutSeconds: Long): String =
        userFriendlyMessage(diagnose(error), timeoutSeconds)

    fun userFriendlyMessage(diagnostic: AiErrorDiagnostic, timeoutSeconds: Long): String {
        return when (diagnostic.category) {
            AiErrorCategory.TIMEOUT ->
                "Response timed out after ${timeoutSeconds} seconds. Please check your connection and try again."
            AiErrorCategory.OFFLINE_OR_NETWORK ->
                "You appear to be offline or have an unstable connection. Please check your internet and try again."
            AiErrorCategory.AUTHENTICATION_FAILURE ->
                "Your session could not be verified for the assistant. Please sign in again and try once more."
            AiErrorCategory.APP_CHECK_REJECTED ->
                "App verification (App Check) failed for this build. Please reinstall or update the official app and try again."
            AiErrorCategory.MODEL_UNAVAILABLE_OR_CONFIG ->
                "The assistant service configuration is currently unavailable. Please update the app or try again later."
            AiErrorCategory.INVALID_REQUEST ->
                "The assistant could not process this request format. Please try rephrasing your question."
            AiErrorCategory.QUOTA_OR_RATE_LIMIT ->
                "The assistant is handling high traffic right now. Please wait a moment and try again."
            AiErrorCategory.SERVER_TRANSIENT ->
                "The assistant service is temporarily busy. Please try again in a moment."
            AiErrorCategory.PROMPT_BLOCKED ->
                "The assistant could not respond to that phrasing. Please try asking in a different way."
            AiErrorCategory.EMPTY_RESPONSE ->
                "The assistant returned an empty response. Please try again."
            AiErrorCategory.CANCELLED ->
                "Request cancelled."
            AiErrorCategory.NONE,
            AiErrorCategory.UNKNOWN ->
                "Could not get a response from the assistant right now. Please try again."
        }
    }

    /**
     * Compact, privacy-safe technical reference tag for the error card (strictly free of PII,
     * prompts, replies, API keys, or App Check tokens) so on-device failures are immediately
     * actionable without requiring ADB logcat access.
     */
    fun formatDiagnosticRef(
        stage: AiFailureStage,
        diagnostic: AiErrorDiagnostic,
        appCheckStatus: String,
        retryAttempts: Int,
        priorAttemptCode: String? = null
    ): String {
        val shortAppCheck = when (appCheckStatus) {
            "DEBUG_WITH_INTENT_TOKEN" -> "DBG_TOK"
            "DEBUG_WITHOUT_INTENT_TOKEN" -> "DBG_NOTOK"
            "RELEASE_PLAY_INTEGRITY_CONFIGURED" -> "REL_PLAY"
            "RELEASE_RECAPTCHA_CONFIGURED" -> "REL_RECAP"
            "RELEASE_MISSING_SITE_KEY" -> "REL_NOKEY"
            "RELEASE_BLANK_SITE_KEY" -> "REL_BLANKKEY"
            "INIT_FAILED" -> "AC_FAIL"
            else -> "AC_NONE"
        }
        val codePart = buildString {
            diagnostic.httpStatusCode?.let { append(it).append(' ') }
            append(diagnostic.apiErrorCode ?: diagnostic.category.name)
        }
        return buildString {
            append("Ref: ")
            append(stage.name)
            append(" • ")
            append(codePart)
            append(" • ")
            append(shortAppCheck)
            if (retryAttempts > 0) {
                append(" • r").append(retryAttempts)
            }
            if (!priorAttemptCode.isNullOrBlank()) {
                append(" (prev ").append(priorAttemptCode).append(')')
            }
        }
    }
}

internal fun nanosToMillis(startNanos: Long, endNanos: Long): Long =
    ((endNanos - startNanos).coerceAtLeast(0L)) / 1_000_000L

internal fun nanosToMicros(startNanos: Long, endNanos: Long): Long =
    ((endNanos - startNanos).coerceAtLeast(0L)) / 1_000L
