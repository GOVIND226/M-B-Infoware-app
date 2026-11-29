package com.mbinfoware.app.ai

import com.google.firebase.Timestamp
import com.mbinfoware.app.data.ai.AiChatCoordinator
import com.mbinfoware.app.data.ai.AiChatMessage
import com.mbinfoware.app.data.ai.AiChatPersistence
import com.mbinfoware.app.data.ai.AiLatencyProfiler
import com.mbinfoware.app.data.ai.AiModelStreamClient
import com.mbinfoware.app.data.ai.AiPromptTurn
import com.mbinfoware.app.data.ai.AiRequestMetrics
import com.mbinfoware.app.data.ai.AiStreamChunk
import com.mbinfoware.app.data.ai.AiTokenUsage
import com.mbinfoware.app.data.ai.MonotonicClock
import com.mbinfoware.app.data.ai.StoreAiAssistant
import com.mbinfoware.app.data.model.CartEntry
import com.mbinfoware.app.data.model.DefaultCatalogSeeds
import com.mbinfoware.app.data.model.OrderRecord
import com.mbinfoware.app.data.model.Product
import com.mbinfoware.app.data.model.SavedAddress
import com.mbinfoware.app.data.model.ServiceTicket
import com.mbinfoware.app.data.model.UserProfile
import com.mbinfoware.app.data.model.buildProductSearchTokens
import com.mbinfoware.app.ui.viewmodel.StoreUiState
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Date

/**
 * Audits and profiles every stage of the current AI assistant request lifecycle:
 * 1. User message persistence (parallel IO, verified even when slower than Gemini)
 * 2. History windowing & intent-grounded context construction (real JVM CPU microseconds)
 * 3. Gemini model cold init vs warm call, TTFT, stream drain, post-processing, and assistant persistence
 * 4. Rolling p50 / p95 / max baseline summary via [AiLatencyProfiler]
 */
@OptIn(ExperimentalCoroutinesApi::class)
class AiLifecycleAuditBaselineTest {

    private fun buildAuditState(catalogSize: Int): StoreUiState {
        val base = DefaultCatalogSeeds.products
        val products = if (catalogSize <= base.size) {
            base
        } else {
            base + (base.size + 1..catalogSize).map { i ->
                val cat = when (i % 3) {
                    0 -> "Printers"
                    1 -> "Toner & Ink"
                    else -> "Accessories"
                }
                val name = "Audit Series $cat Model-$i"
                val sku = "AUD-$i"
                Product(
                    id = "audit_$i",
                    name = name,
                    nameLower = name.lowercase(),
                    sku = sku,
                    category = cat,
                    price = 2_000L + i * 350L,
                    mrp = 2_800L + i * 400L,
                    stock = 12L,
                    shortSpec = "Genuine • 25 MINS • 1 Yr Warranty",
                    description = "Commercial $cat product with 18% GST invoice.",
                    specs = listOf("Spec A-$i", "Spec B-$i", "Warranty: 1 Year"),
                    searchTokens = buildProductSearchTokens(name, sku, cat, "Genuine 25 MINS")
                )
            }
        }
        return StoreUiState(
            products = products,
            userProfile = UserProfile(id = "u_audit", userId = "u_audit", name = "Devika Joshi", onboardingCompleted = true),
            addresses = listOf(SavedAddress(id = "a1", label = "Home", street = "Mega Mall Rd", city = "Surendranagar", pincode = "363002", defaultAddress = true)),
            cartItems = listOf(CartEntry(id = "c1", productId = "hp_12a_toner", productName = "HP 12A Black LaserJet Toner", price = 4450L, mrp = 5399L, quantity = 1L)),
            orders = listOf(
                OrderRecord(
                    id = "o1",
                    userId = "u_audit",
                    orderNumber = "MBI-2026-2001",
                    status = "Shipped",
                    total = 13499L,
                    itemsSummary = "Canon PIXMA G3000 All-in-One x1",
                    createdAt = Timestamp(Date(1730000000000L))
                )
            ),
            serviceTickets = listOf(
                ServiceTicket(
                    id = "t1",
                    userId = "u_audit",
                    ticketNumber = "SRV-2026-701",
                    deviceModel = "Canon PIXMA G3000",
                    issueDescription = "Nozzle alignment check",
                    priority = "Standard",
                    status = "Open"
                )
            )
        )
    }

    @Test
    fun auditSlowUserPersistStillCapturedAccuratelyInBackgroundTelemetry() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val clock = MonotonicClock { testScheduler.currentTime * 1_000_000L }
        val persistence = object : AiChatPersistence {
            override suspend fun saveMessage(
                uid: String,
                messageId: String,
                sender: String,
                text: String,
                matchedProductIds: List<String>,
                sequenceOrder: Long
            ): Result<Unit> {
                // User write intentionally slower (900ms) than entire Gemini generation (200ms) + assistant write (100ms).
                delay(if (sender == "USER") 900L else 100L)
                return Result.success(Unit)
            }
            override suspend fun deleteMessage(uid: String, messageId: String) = Result.success(Unit)
            override suspend fun clearMessages(uid: String) = Result.success(Unit)
        }
        val streamClient = object : AiModelStreamClient {
            override val modelName = "gemini-3.8-flash"
            override val thinkingConfigLabel = "level_minimal"
            override fun streamContent(turns: List<AiPromptTurn>): Flow<AiStreamChunk> = flow {
                delay(120L)
                emit(AiStreamChunk("Canon PIXMA G3000 All-in-One is ₹13,499.", isColdModelInit = true, modelInitMs = 35L))
                delay(80L)
                emit(
                    AiStreamChunk(
                        " In stock now.",
                        usage = AiTokenUsage(promptTokens = 210, candidateTokens = 14, thoughtTokens = 0, totalTokens = 224)
                    )
                )
            }
        }
        val recorded = mutableListOf<AiRequestMetrics>()
        val coordinator = AiChatCoordinator(
            currentUserId = "u_audit",
            persistence = persistence,
            aiAssistant = StoreAiAssistant(streamClient),
            scope = this,
            defaultDispatcher = dispatcher,
            ioDispatcher = dispatcher,
            clock = clock,
            telemetrySink = { recorded.add(it) }
        )

        coordinator.sendMessage("Canon G3000 price?") { buildAuditState(6) }
        advanceUntilIdle()

        val m = recorded.single()
        assertFalse(m.userPersistBlockedGemini)
        assertEquals(900L, m.userPersistDurationMs)
        assertEquals(true, m.userPersistSucceeded)
        assertEquals(100L, m.assistantPersistDurationMs)
        assertEquals(true, m.assistantPersistSucceeded)
        assertTrue(m.isColdModelInit)
        assertEquals(35L, m.modelInitMs)
        assertEquals(120L, m.ttftMs)
        assertEquals(120L, m.modelTtftMs)
        assertEquals(80L, m.streamDrainMs)
        assertEquals(200L, m.totalModelDurationMs)
        assertEquals(1, coordinator.latencyBaseline.value.sampleCount)
        assertEquals(1, coordinator.latencyBaseline.value.coldInitCount)
        assertEquals(900L, coordinator.latencyBaseline.value.userPersistMs.p50)
    }

    @Test
    fun auditRealCpuStageTimingsAndRollingBaselineReport() = runTest {
        val state6 = buildAuditState(6)
        val state50 = buildAuditState(50)
        val assistant = StoreAiAssistant()

        // Build realistic 20-message conversation history to measure AiHistoryWindow overhead
        val history20 = (1..10).flatMap { idx ->
            listOf(
                AiChatMessage(id = "u$idx", isUser = true, text = "Question $idx about Canon PIXMA G3000 and toner pricing", sequenceOrder = idx * 2L),
                AiChatMessage(id = "a$idx", isUser = false, text = "Canon PIXMA G3000 All-in-One is ₹13,499 with 14 in stock.", matchedProductIds = listOf("canon_pixma_g3000"), sequenceOrder = idx * 2L + 1L)
            )
        }

        val prompts = listOf(
            "Hi",
            "What are your store timings and COD policy?",
            "Best wireless printer for home use under 15000?",
            "HP 12A toner price and stock?",
            "Compare Canon PIXMA G3000 and HP LaserJet Pro M404n specs",
            "Show my latest order status",
            "What is the status of repair ticket SRV-2026-701?",
            "પ્રિન્ટરનો ભાવ શું છે?"
        )

        // Warm up JIT
        repeat(40) {
            assistant.prepareRequest("Best printer?", history20, state6, "u_audit")
            assistant.extractMentionedProductIds("Canon PIXMA G3000 All-in-One is ₹13,499.", state6.products)
        }

        val profiler6 = AiLatencyProfiler(maxSamples = 200)
        val profiler50 = AiLatencyProfiler(maxSamples = 200)

        for (catalogPair in listOf(6 to (state6 to profiler6), 50 to (state50 to profiler50))) {
            val (catalogSize, pair) = catalogPair
            val (state, profiler) = pair
            val replySample = "We recommend Canon PIXMA G3000 All-in-One (₹13,499) or HP LaserJet Pro M404n Mono (₹21,999)."

            repeat(5) { runIdx ->
                for ((pIdx, prompt) in prompts.withIndex()) {
                    val prepared = assistant.prepareRequest(
                        userQuestion = prompt,
                        history = history20,
                        state = state,
                        currentUserId = "u_audit",
                        clock = MonotonicClock.SYSTEM
                    )
                    val postStart = System.nanoTime()
                    assistant.extractMentionedProductIds(replySample, state.products)
                    val postUs = (System.nanoTime() - postStart) / 1_000L

                    profiler.record(
                        AiRequestMetrics(
                            requestId = "c${catalogSize}_r${runIdx}_p$pIdx",
                            modelName = assistant.modelName,
                            thinkingConfigLabel = assistant.thinkingConfigLabel,
                            intents = prepared.builtContext.intents,
                            contextChars = prepared.builtContext.charLength,
                            estimatedContextTokens = prepared.builtContext.estimatedTokens,
                            matchedProductsInContext = prepared.builtContext.matchedProductCount,
                            historyTurnsIncluded = prepared.historyTurnsIncluded,
                            contextBuildMs = (prepared.historyWindowUs + prepared.contextBuildUs) / 1_000L,
                            historyWindowUs = prepared.historyWindowUs,
                            contextBuildUs = prepared.contextBuildUs,
                            userPersistBlockedGemini = false,
                            geminiStartOffsetMs = 0L,
                            postProcessUs = postUs,
                            totalCompletionMs = (prepared.historyWindowUs + prepared.contextBuildUs + postUs) / 1_000L
                        )
                    )
                }
            }
        }

        val report6 = profiler6.snapshot()
        val report50 = profiler50.snapshot()

        println("=== AUDIT BASELINE (REAL JVM CPU TIMINGS — 6-PRODUCT CATALOG, 40 RUNS) ===")
        println(report6.toFormattedSummary())
        println("=== AUDIT BASELINE (REAL JVM CPU TIMINGS — 50-PRODUCT CATALOG, 40 RUNS) ===")
        println(report50.toFormattedSummary())

        // Also run full lifecycle baseline with controlled network profiles (1 cold + 7 warm requests)
        val dispatcher = StandardTestDispatcher(testScheduler)
        val simClock = MonotonicClock { testScheduler.currentTime * 1_000_000L }
        val userPersistLatencies = listOf(420L, 180L, 260L, 650L, 210L, 310L, 190L, 240L)
        val asstPersistLatencies = listOf(220L, 160L, 190L, 280L, 175L, 200L, 165L, 185L)
        val modelTtftLatencies = listOf(880L, 480L, 560L, 520L, 710L, 500L, 540L, 590L)
        val modelDrainLatencies = listOf(420L, 350L, 610L, 390L, 780L, 340L, 410L, 460L)
        var userIdx = 0
        var asstIdx = 0
        var modelIdx = 0

        val simPersistence = object : AiChatPersistence {
            override suspend fun saveMessage(
                uid: String,
                messageId: String,
                sender: String,
                text: String,
                matchedProductIds: List<String>,
                sequenceOrder: Long
            ): Result<Unit> {
                val ms = if (sender == "USER") {
                    userPersistLatencies[userIdx++ % userPersistLatencies.size]
                } else {
                    asstPersistLatencies[asstIdx++ % asstPersistLatencies.size]
                }
                delay(ms)
                return Result.success(Unit)
            }
            override suspend fun deleteMessage(uid: String, messageId: String) = Result.success(Unit)
            override suspend fun clearMessages(uid: String) = Result.success(Unit)
        }
        val simClient = object : AiModelStreamClient {
            override val modelName = "gemini-3.8-flash"
            override val thinkingConfigLabel = "level_minimal"
            override fun streamContent(turns: List<AiPromptTurn>): Flow<AiStreamChunk> = flow {
                val idx = modelIdx++ % modelTtftLatencies.size
                val isCold = idx == 0
                val initMs = if (isCold) 45L else 0L
                val ttft = modelTtftLatencies[idx]
                val drain = modelDrainLatencies[idx]
                delay(ttft)
                emit(AiStreamChunk("Canon PIXMA G3000 ", isColdModelInit = isCold, modelInitMs = initMs))
                delay(drain)
                emit(
                    AiStreamChunk(
                        "All-in-One is ₹13,499.",
                        usage = AiTokenUsage(promptTokens = 260, candidateTokens = 24, thoughtTokens = 0, totalTokens = 284)
                    )
                )
            }
        }
        val simCoordinator = AiChatCoordinator(
            currentUserId = "u_audit",
            persistence = simPersistence,
            aiAssistant = StoreAiAssistant(simClient),
            scope = this,
            defaultDispatcher = dispatcher,
            ioDispatcher = dispatcher,
            clock = simClock
        )

        for (prompt in prompts) {
            assertTrue(simCoordinator.sendMessage(prompt) { state6 })
            advanceUntilIdle()
        }

        val simReport = simCoordinator.latencyBaseline.value
        println("=== AUDIT BASELINE (CONTROLLED SIMULATED NETWORK PROFILE — 8 REQUESTS, 1 COLD + 7 WARM) ===")
        println(simReport.toFormattedSummary())

        assertEquals(40, report6.sampleCount)
        assertEquals(40, report50.sampleCount)
        assertEquals(8, simReport.sampleCount)
        assertEquals(0, simReport.userPersistBlockedCount)
        assertEquals(8, simReport.userPersistMs.sampleCount)
        assertEquals(8, simReport.assistantPersistMs.sampleCount)
        assertEquals(1, simReport.coldInitCount)
        assertNotNull(simCoordinator.lastMetrics.value?.toSanitizedLogLine())
    }
}
