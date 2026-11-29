package com.mbinfoware.app.data.ai

import android.util.Log
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.ServerException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.Locale
import kotlin.math.ceil

/**
 * Sanitized error buckets for AI latency telemetry.
 * Never includes prompts, replies, or customer PII.
 */
enum class AiErrorCategory {
    NONE,
    TIMEOUT,
    OFFLINE_OR_NETWORK,
    QUOTA_OR_RATE_LIMIT,
    SERVER_TRANSIENT,
    APP_CHECK_OR_AUTH,
    EMPTY_RESPONSE,
    CANCELLED,
    UNKNOWN
}

data class AiTokenUsage(
    val promptTokens: Int = 0,
    val candidateTokens: Int = 0,
    val thoughtTokens: Int = 0,
    val cachedTokens: Int = 0,
    val totalTokens: Int = 0
)

/**
 * Privacy-safe per-request latency and efficiency telemetry snapshot.
 * Contains strictly timing durations, structural counts, model metadata, and error categories.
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
    val errorCategory: AiErrorCategory = AiErrorCategory.NONE
) {
    /**
     * Single-line structured log payload strictly free of PII, prompts, or reply content.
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
    fun classify(error: Throwable): AiErrorCategory {
        val chain = generateSequence(error) { it.cause }.toList()
        if (chain.any { it is TimeoutCancellationException || it is RequestTimeoutException || it is SocketTimeoutException }) {
            return AiErrorCategory.TIMEOUT
        }
        if (chain.any { it is CancellationException }) {
            return AiErrorCategory.CANCELLED
        }
        if (chain.any { it is QuotaExceededException }) {
            return AiErrorCategory.QUOTA_OR_RATE_LIMIT
        }
        if (chain.any { it is ServerException }) {
            return AiErrorCategory.SERVER_TRANSIENT
        }
        if (chain.any { it is UnknownHostException || it is IOException }) {
            return AiErrorCategory.OFFLINE_OR_NETWORK
        }

        val combinedMsg = chain.mapNotNull { it.message }.joinToString(" ").lowercase(Locale.ROOT)
        return when {
            combinedMsg.contains("403") ||
                combinedMsg.contains("app check") ||
                combinedMsg.contains("appcheck") ||
                combinedMsg.contains("permission_denied") ||
                combinedMsg.contains("unauthenticated") ||
                combinedMsg.contains("api key") -> AiErrorCategory.APP_CHECK_OR_AUTH
            combinedMsg.contains("429") ||
                combinedMsg.contains("quota") ||
                combinedMsg.contains("resource_exhausted") ||
                combinedMsg.contains("rate limit") -> AiErrorCategory.QUOTA_OR_RATE_LIMIT
            combinedMsg.contains("503") ||
                combinedMsg.contains("500") ||
                combinedMsg.contains("502") ||
                combinedMsg.contains("504") ||
                combinedMsg.contains("unavailable") ||
                combinedMsg.contains("overloaded") -> AiErrorCategory.SERVER_TRANSIENT
            combinedMsg.contains("timeout") ||
                combinedMsg.contains("timed out") -> AiErrorCategory.TIMEOUT
            combinedMsg.contains("unable to resolve host") ||
                combinedMsg.contains("no address associated") ||
                combinedMsg.contains("network") ||
                combinedMsg.contains("offline") ||
                combinedMsg.contains("connection reset") ||
                combinedMsg.contains("failed to connect") -> AiErrorCategory.OFFLINE_OR_NETWORK
            else -> AiErrorCategory.UNKNOWN
        }
    }

    /**
     * Only retry transient pre-first-token failures where a retry has a reasonable chance of success.
     * Never retries cancellation, auth/App Check errors, or outer request timeout.
     */
    fun isRetryableBeforeFirstToken(error: Throwable): Boolean {
        if (error is CancellationException) return false
        return when (classify(error)) {
            AiErrorCategory.SERVER_TRANSIENT,
            AiErrorCategory.QUOTA_OR_RATE_LIMIT -> true
            AiErrorCategory.OFFLINE_OR_NETWORK -> {
                // Retry brief connection resets / socket drops, not hard UnknownHost offline errors.
                val chain = generateSequence(error) { it.cause }.toList()
                chain.none { it is UnknownHostException }
            }
            AiErrorCategory.TIMEOUT -> {
                // Retry SDK-level transient request timeout, never outer coroutine TimeoutCancellationException.
                error !is TimeoutCancellationException
            }
            else -> false
        }
    }

    fun userFriendlyMessage(error: Throwable, timeoutSeconds: Long): String {
        return when (classify(error)) {
            AiErrorCategory.TIMEOUT ->
                "Response timed out after ${timeoutSeconds} seconds. Please check your connection and try again."
            AiErrorCategory.OFFLINE_OR_NETWORK ->
                "You appear to be offline or have an unstable connection. Please check your internet and try again."
            AiErrorCategory.QUOTA_OR_RATE_LIMIT ->
                "The assistant is handling high traffic right now. Please wait a moment and try again."
            AiErrorCategory.SERVER_TRANSIENT ->
                "The assistant service is temporarily busy. Please try again in a moment."
            AiErrorCategory.APP_CHECK_OR_AUTH ->
                error.localizedMessage ?: "Assistant authentication check failed. Please restart the app or sign in again."
            AiErrorCategory.EMPTY_RESPONSE ->
                "The assistant returned an empty response. Please try again."
            AiErrorCategory.CANCELLED ->
                "Request cancelled."
            else ->
                error.localizedMessage ?: "Could not reach Gemini assistant right now."
        }
    }
}

internal fun nanosToMillis(startNanos: Long, endNanos: Long): Long =
    ((endNanos - startNanos).coerceAtLeast(0L)) / 1_000_000L

internal fun nanosToMicros(startNanos: Long, endNanos: Long): Long =
    ((endNanos - startNanos).coerceAtLeast(0L)) / 1_000L
