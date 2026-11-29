package com.mbinfoware.app.data.ai

import androidx.compose.runtime.Immutable
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import com.mbinfoware.app.data.model.BusinessInfo
import com.mbinfoware.app.data.model.Product
import com.mbinfoware.app.ui.viewmodel.StoreUiState
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.mapNotNull
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean

@Immutable
data class AiChatMessage(
    val id: String,
    val isUser: Boolean,
    val text: String,
    val isStreaming: Boolean = false,
    val matchedProductIds: List<String> = emptyList(),
    val sequenceOrder: Long = 0L,
    val createdAt: Timestamp? = null
)

sealed interface AiChatUiState {
    data object Idle : AiChatUiState
    data object Loading : AiChatUiState
    data class Streaming(val text: String) : AiChatUiState
    data class Error(val message: String) : AiChatUiState
}

data class AiPromptTurn(
    val isUser: Boolean,
    val text: String
)

data class AiStreamChunk(
    val text: String,
    val usage: AiTokenUsage? = null,
    val isColdModelInit: Boolean = false,
    val modelInitMs: Long = 0L
)

data class PreparedAiRequest(
    val builtContext: AiBuiltContext,
    val historyTurnsIncluded: Int,
    val turns: List<AiPromptTurn>,
    val historyWindowUs: Long = 0L,
    val contextBuildUs: Long = 0L
)

/**
 * Wrapper signaling that failure occurred while lazily constructing the Firebase AI model instance
 * (prior to opening any network stream).
 */
internal class AiModelInitializationException(cause: Throwable) :
    RuntimeException("Firebase AI model initialization failed", cause)

/**
 * Abstraction over Firebase AI Logic streaming so production uses `Firebase.ai.generativeModel(...)`
 * lazily while JVM unit tests and benchmarks can drive deterministic streaming behavior.
 */
interface AiModelStreamClient {
    val modelName: String
    val thinkingConfigLabel: String
    fun streamContent(turns: List<AiPromptTurn>): Flow<AiStreamChunk>
}

class FirebaseAiModelStreamClient(
    override val modelName: String = DEFAULT_MODEL_NAME,
    requestedThinkingLevel: ThinkingLevel = DEFAULT_THINKING_LEVEL,
    private val temperature: Float = 0.35f,
    private val maxOutputTokens: Int = 650,
    private val systemInstructions: String = StoreAiAssistant.SYSTEM_INSTRUCTIONS
) : AiModelStreamClient {

    /**
     * Validated thinking level guaranteed to be supported by [modelName].
     * `gemini-3.8-flash` supports `LOW`, `MEDIUM`, and `HIGH` (rejecting `MINIMAL` with HTTP 400).
     */
    val effectiveThinkingLevel: ThinkingLevel = resolveCompatibleThinkingLevel(modelName, requestedThinkingLevel)

    override val thinkingConfigLabel: String = when (effectiveThinkingLevel) {
        ThinkingLevel.MINIMAL -> "level_minimal"
        ThinkingLevel.LOW -> "level_low"
        ThinkingLevel.MEDIUM -> "level_medium"
        ThinkingLevel.HIGH -> "level_high"
        else -> "level_custom"
    }

    private val modelInitialized = AtomicBoolean(false)

    // Lazily initialize on first inference so app startup stays lightweight and safe after App Check init.
    private val model by lazy {
        Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                temperature = this@FirebaseAiModelStreamClient.temperature
                maxOutputTokens = this@FirebaseAiModelStreamClient.maxOutputTokens
                thinkingConfig = thinkingConfig {
                    this.thinkingLevel = this@FirebaseAiModelStreamClient.effectiveThinkingLevel
                    this.includeThoughts = false
                }
            },
            systemInstruction = content {
                text(systemInstructions)
            }
        )
    }

    override fun streamContent(turns: List<AiPromptTurn>): Flow<AiStreamChunk> = flow {
        val wasCold = modelInitialized.compareAndSet(false, true)
        val initStart = System.nanoTime()
        val resolvedModel = try {
            model
        } catch (t: Throwable) {
            if (wasCold) {
                modelInitialized.set(false)
            }
            throw AiModelInitializationException(t)
        }
        val initMs = if (wasCold) nanosToMillis(initStart, System.nanoTime()) else 0L

        val requestContents: List<Content> = buildRequestContents(turns)
        var emittedInitMeta = false
        emitAll(
            resolvedModel.generateContentStream(requestContents).mapNotNull { response ->
                val chunkText = response.text.orEmpty()
                val usage = response.usageMetadata?.let { u ->
                    AiTokenUsage(
                        promptTokens = u.promptTokenCount,
                        candidateTokens = u.candidatesTokenCount ?: 0,
                        thoughtTokens = u.thoughtsTokenCount,
                        cachedTokens = u.cachedContentTokenCount,
                        totalTokens = u.totalTokenCount
                    )
                }
                if (chunkText.isEmpty() && usage == null) {
                    null
                } else {
                    val coldFlag = !emittedInitMeta && wasCold
                    val coldMs = if (!emittedInitMeta) initMs else 0L
                    emittedInitMeta = true
                    AiStreamChunk(
                        text = chunkText,
                        usage = usage,
                        isColdModelInit = coldFlag,
                        modelInitMs = coldMs
                    )
                }
            }
        )
    }

    companion object {
        const val DEFAULT_MODEL_NAME: String = "gemini-3.8-flash"
        val DEFAULT_THINKING_LEVEL: ThinkingLevel = ThinkingLevel.LOW

        /**
         * Ensures the configured [ThinkingLevel] is supported by [modelName].
         * `gemini-3.8-flash` and `gemini-3.7-flash` only accept `LOW`, `MEDIUM`, and `HIGH`
         * and reject `MINIMAL` with HTTP 400 before generating tokens.
         */
        fun resolveCompatibleThinkingLevel(
            modelName: String,
            requested: ThinkingLevel
        ): ThinkingLevel {
            val normalized = modelName.trim().lowercase(Locale.ROOT)
            val disallowsMinimal = normalized.startsWith("gemini-3.8-flash") ||
                normalized.startsWith("gemini-3.7-flash")
            return if (disallowsMinimal && requested == ThinkingLevel.MINIMAL) {
                ThinkingLevel.LOW
            } else {
                requested
            }
        }

        internal fun buildRequestContents(turns: List<AiPromptTurn>): List<Content> =
            turns
                .filter { it.text.isNotBlank() }
                .map { turn ->
                    content(if (turn.isUser) "user" else "model") {
                        text(turn.text)
                    }
                }
    }
}

/**
 * Live Firestore-grounded Gemini store assistant powered by Firebase AI Logic (`gemini-3.8-flash`).
 * Uses intent-based grounded context assembly, bounded complete-exchange history, and
 * `ThinkingLevel.LOW` (the lowest thinking level supported by `gemini-3.8-flash`) to keep TTFT
 * low without sacrificing accuracy.
 */
class StoreAiAssistant(
    private val streamClient: AiModelStreamClient = FirebaseAiModelStreamClient()
) {
    val modelName: String get() = streamClient.modelName
    val thinkingConfigLabel: String get() = streamClient.thinkingConfigLabel

    /**
     * Builds the compact, intent-grounded prompt payload. Designed to run on `Dispatchers.Default`
     * so context filtering and history windowing never block the UI thread.
     */
    fun prepareRequest(
        userQuestion: String,
        history: List<AiChatMessage>,
        state: StoreUiState,
        currentUserId: String = state.userProfile?.userId.orEmpty(),
        currentUserMessageId: String? = null,
        clock: MonotonicClock = MonotonicClock.SYSTEM
    ): PreparedAiRequest {
        val cleanQuestion = userQuestion.trim()
        val histStart = clock.elapsedNanos()
        val recentTurns = AiHistoryWindow.selectBoundedHistory(
            history = history,
            currentUserMessageId = currentUserMessageId,
            currentPrompt = cleanQuestion
        )
        val histEnd = clock.elapsedNanos()

        val ctxStart = clock.elapsedNanos()
        val builtContext = AiContextBuilder.buildContext(
            userQuestion = cleanQuestion,
            history = recentTurns,
            state = state,
            currentUserId = currentUserId
        )
        val ctxEnd = clock.elapsedNanos()

        val turns = buildList(recentTurns.size + 1) {
            recentTurns.forEach { msg ->
                add(AiPromptTurn(isUser = msg.isUser, text = msg.text))
            }
            add(
                AiPromptTurn(
                    isUser = true,
                    text = buildString(builtContext.charLength + cleanQuestion.length + 128) {
                        appendLine("LIVE STORE CONTEXT (use only this verified data for products, prices, stock, store policies, and this customer's orders/tickets):")
                        appendLine(builtContext.contextText)
                        appendLine()
                        append("Customer question: ")
                        append(cleanQuestion)
                    }
                )
            )
        }

        return PreparedAiRequest(
            builtContext = builtContext,
            historyTurnsIncluded = recentTurns.size,
            turns = turns,
            historyWindowUs = nanosToMicros(histStart, histEnd),
            contextBuildUs = nanosToMicros(ctxStart, ctxEnd)
        )
    }

    fun streamPreparedReply(prepared: PreparedAiRequest): Flow<AiStreamChunk> =
        streamClient.streamContent(prepared.turns)

    /**
     * Backward-compatible streaming entry point.
     */
    fun streamReply(
        userQuestion: String,
        history: List<AiChatMessage>,
        state: StoreUiState
    ): Flow<String> {
        val prepared = prepareRequest(
            userQuestion = userQuestion,
            history = history,
            state = state
        )
        return streamPreparedReply(prepared).mapNotNull { chunk ->
            chunk.text.takeIf { it.isNotEmpty() }
        }
    }

    /**
     * Backward-compatible context accessor returning a compact grounded snapshot for general browsing.
     */
    fun buildLiveDatabaseContext(
        state: StoreUiState,
        userQuestion: String = "show store info and products",
        history: List<AiChatMessage> = emptyList(),
        currentUserId: String = state.userProfile?.userId.orEmpty()
    ): String = AiContextBuilder.buildContext(
        userQuestion = userQuestion,
        history = history,
        state = state,
        currentUserId = currentUserId
    ).contextText

    fun extractMentionedProductIds(replyText: String, products: List<Product>): List<String> {
        if (replyText.isBlank() || products.isEmpty()) return emptyList()
        val normalizedReply = replyText.lowercase(Locale.ROOT)
        val matched = ArrayList<String>(3)
        for (product in products) {
            val fullName = product.nameLower.ifBlank { product.name.lowercase(Locale.ROOT) }
            val sku = product.sku.lowercase(Locale.ROOT)
            val isMatch = normalizedReply.contains(fullName) ||
                (sku.length >= 5 && normalizedReply.contains(sku)) ||
                run {
                    val shortName = fullName.split(" ").take(3).joinToString(" ")
                    shortName.length >= 10 && normalizedReply.contains(shortName)
                }
            if (isMatch) {
                matched.add(product.id)
                if (matched.size >= 3) break
            }
        }
        return matched
    }

    companion object {
        internal val SYSTEM_INSTRUCTIONS = """
            You are the official AI Store Assistant for M B Infoware, a trusted printers, toner & ink, and computer accessories store in Surendranagar, Gujarat (established 1995).

            Rules you MUST follow:
            1. Speak clearly, warmly, and simply — many customers are everyday, non-tech-savvy shoppers. Avoid technical jargon unless explaining it simply.
            2. Match the customer's language naturally (English, simple Hindi/Hinglish, or Gujarati if they write in it).
            3. Use ONLY the LIVE STORE CONTEXT provided with the customer's message for product names, prices, stock, specifications, store policies, and this customer's orders/tickets. NEVER invent prices, discounts, stock numbers, or order statuses.
            4. When recommending a product from the catalog, include its exact product name and price in ₹ so the customer can easily spot and tap it.
            5. If a customer asks for a product not in the live context, politely state that it is not listed in the app right now and suggest calling/WhatsApping M B Infoware at ${BusinessInfo.PHONE_DISPLAY} or requesting a custom quote.
            6. Keep answers concise, friendly, and easy to scan (2–5 short sentences or up to 4 brief bullet points). Do not use complex markdown tables.
            7. Payment is strictly Cash on Delivery right now — never promise UPI, card, or online wallet checkout inside the app.
        """.trimIndent()
    }
}
