package com.mbinfoware.app.ai

import com.google.firebase.Timestamp
import com.mbinfoware.app.data.ai.AiChatCoordinator
import com.mbinfoware.app.data.ai.AiChatPersistence
import com.mbinfoware.app.data.ai.AiContextBuilder
import com.mbinfoware.app.data.ai.AiModelStreamClient
import com.mbinfoware.app.data.ai.AiPromptTurn
import com.mbinfoware.app.data.ai.AiRequestMetrics
import com.mbinfoware.app.data.ai.AiStreamChunk
import com.mbinfoware.app.data.ai.MonotonicClock
import com.mbinfoware.app.data.ai.StoreAiAssistant
import com.mbinfoware.app.data.model.BusinessInfo
import com.mbinfoware.app.data.model.CartEntry
import com.mbinfoware.app.data.model.DefaultCatalogSeeds
import com.mbinfoware.app.data.model.FaqCatalog
import com.mbinfoware.app.data.model.OrderRecord
import com.mbinfoware.app.data.model.Product
import com.mbinfoware.app.data.model.QuoteRequest
import com.mbinfoware.app.data.model.SavedAddress
import com.mbinfoware.app.data.model.ServiceTicket
import com.mbinfoware.app.data.model.UserProfile
import com.mbinfoware.app.data.model.buildProductSearchTokens
import com.mbinfoware.app.data.model.formatInr
import com.mbinfoware.app.data.model.formatTimestamp
import com.mbinfoware.app.ui.viewmodel.StoreUiState
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Date

/**
 * Deterministic local JVM before-vs-after benchmark comparing the pre-optimization pipeline
 * (unconditional full catalog/FAQ/customer dump + blocking pre-request Firestore write +
 * per-chunk UI publication) against the optimized intent-grounded non-blocking pipeline.
 *
 * NOTE: Live Gemini server network TTFT and device frame-drop telemetry cannot be executed
 * in a headless JVM container; simulated network latency values below are explicitly controlled
 * constants used to measure client-side pipeline overhead and pre-request blocking elimination.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class AiLatencyBenchmarkTest {

    private val benchmarkPrompts = listOf(
        "Greeting" to "Hi",
        "Store Hours / Policy" to "What are your store timings and payment policy?",
        "Home Printer Rec" to "Best wireless printer for home use under 15000?",
        "Toner Price & Stock" to "HP 12A toner price and stock?",
        "Spec Comparison" to "Compare Canon PIXMA G3000 and HP LaserJet Pro M404n specs",
        "Order Status" to "Show my latest order status",
        "Repair Tracking" to "What is the status of my printer repair ticket SRV-2026-501?",
        "Gujarati Query" to "પ્રિન્ટરનો ભાવ શું છે?"
    )

    /**
     * Exact replica of pre-optimization `StoreAiAssistant.buildLiveDatabaseContext(state)`
     * for apples-to-apples comparison on identical state fixtures.
     */
    private fun buildLegacyFullDatabaseContext(state: StoreUiState): String = buildString {
        appendLine("=== STORE PROFILE ===")
        appendLine("Store: ${BusinessInfo.NAME} (Est. ${BusinessInfo.ESTABLISHED})")
        appendLine("Address: ${BusinessInfo.ADDRESS_FULL}")
        appendLine("Phone / WhatsApp: ${BusinessInfo.PHONE_DISPLAY} | Email: ${BusinessInfo.EMAIL}")
        appendLine("Hours: ${BusinessInfo.HOURS}")
        appendLine("Payment Policy: Cash on Delivery ONLY (pay when delivered or at store counter).")
        appendLine("Tax & Shipping: 18% GST invoice included on every order. Free delivery on orders >= ₹5,000; ₹149 flat shipping below ₹5,000. 25-minute express dispatch across Surendranagar for in-stock items.")
        appendLine("Repair Services: HP, Canon, Epson, Brother, and Samsung ink-tank & laser printers (bookable in the Repair tab).")
        appendLine()
        appendLine("=== LIVE PRODUCT CATALOG (${state.products.size} items) ===")
        state.products.forEach { p ->
            val stockText = if (p.stock > 0) "${p.stock} in stock" else "OUT OF STOCK"
            val discountText = if (p.discountPercent > 0) "${p.discountPercent}% off MRP ${formatInr(p.mrp)}" else "MRP ${formatInr(p.mrp)}"
            appendLine("- ${p.name} [SKU: ${p.sku}] | Category: ${p.category} | Price: ${formatInr(p.price)} ($discountText) | $stockText | Dispatch: ${p.dispatchLabel} | Rating: ${p.rating}/5 (${p.reviewCount} reviews)")
            appendLine("  Specs: ${p.shortSpec}; ${p.specs.joinToString("; ")}")
            appendLine("  Summary: ${p.description}")
        }
        appendLine()
        appendLine("=== STORE FAQS ===")
        FaqCatalog.items.forEach { faq ->
            appendLine("Q: ${faq.question} A: ${faq.answer}")
        }
        appendLine()
        appendLine("=== CURRENT SIGNED-IN CUSTOMER CONTEXT (PRIVATE TO THIS USER) ===")
        val profile = state.userProfile
        appendLine("Customer Name: ${profile?.name?.ifBlank { "Customer" } ?: "Customer"}")
        state.primaryAddress?.let { addr ->
            appendLine("Default Delivery Address: ${addr.label} - ${addr.street}, ${addr.city} ${addr.pincode}")
        } ?: appendLine("Default Delivery Address: Not saved yet (can be added in Account -> Manage Profile).")
        if (state.cartItems.isEmpty()) {
            appendLine("Current Cart: Empty")
        } else {
            val cartSummary = state.cartItems.joinToString("; ") { "${it.productName} x${it.quantity} (${formatInr(it.lineTotal)})" }
            appendLine("Current Cart (${state.cartCount} items): $cartSummary | Estimated Total incl. GST & shipping: ${formatInr(state.cartGrandTotal)}")
        }
        if (state.orders.isEmpty()) {
            appendLine("Customer Orders: None placed yet.")
        } else {
            appendLine("Recent Orders (${state.orders.size} total):")
            state.orders.take(5).forEach { order ->
                appendLine("- ${order.orderNumber} | Status: ${order.status} | Total: ${formatInr(order.total)} (${order.paymentMethod}) | Items: ${order.itemsSummary} | Date: ${formatTimestamp(order.createdAt)}")
            }
        }
        if (state.serviceTickets.isEmpty()) {
            appendLine("Printer Repair Tickets: None submitted yet.")
        } else {
            appendLine("Recent Repair Tickets (${state.serviceTickets.size} total):")
            state.serviceTickets.take(5).forEach { t ->
                appendLine("- ${t.ticketNumber} | Device: ${t.deviceModel} | Status: ${t.status} | Priority: ${t.priority} | Issue: ${t.issueDescription.take(100)}")
            }
        }
        if (state.quotes.isNotEmpty()) {
            appendLine("Recent Bulk Quotes:")
            state.quotes.take(3).forEach { q ->
                appendLine("- ${q.productName} (Qty ${q.quantity}) | Status: ${q.status}")
            }
        }
    }

    private fun buildRichState(catalogSize: Int): StoreUiState {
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
                val name = "M B Pro Series $cat Model-$i"
                val sku = "MB-$i-SKU"
                Product(
                    id = "extra_$i",
                    name = name,
                    nameLower = name.lowercase(),
                    sku = sku,
                    category = cat,
                    price = 2500L + i * 400L,
                    mrp = 3200L + i * 450L,
                    stock = (i % 20 + 1).toLong(),
                    shortSpec = "Genuine • Fast Dispatch • 1 Yr Warranty",
                    description = "High-reliability $cat unit supplied directly by M B Infoware Surendranagar with genuine warranty and 18% GST invoice.",
                    specs = listOf(
                        "Build: Commercial Grade Series $i",
                        "Warranty: 1 Year Genuine Brand Warranty",
                        "Support: Surendranagar Express Service"
                    ),
                    searchTokens = buildProductSearchTokens(name, sku, cat, "Genuine Fast Dispatch")
                )
            }
        }

        return StoreUiState(
            products = products,
            userProfile = UserProfile(id = "bench_u", userId = "bench_u", name = "Priya Shah", onboardingCompleted = true),
            addresses = listOf(SavedAddress(id = "a1", label = "Home", street = "45 Mega Mall Rd", city = "Surendranagar", pincode = "363002", defaultAddress = true)),
            cartItems = listOf(CartEntry(id = "c1", productId = "hp_12a_toner", productName = "HP 12A Black LaserJet Toner", price = 4450L, mrp = 5399L, quantity = 1L)),
            orders = (1..5).map { idx ->
                OrderRecord(
                    id = "o$idx",
                    userId = "bench_u",
                    orderNumber = "MBI-2026-100$idx",
                    status = if (idx == 1) "Out for Delivery" else "Delivered",
                    total = 13499L + idx * 500L,
                    itemsSummary = "Canon PIXMA G3000 All-in-One x1",
                    createdAt = Timestamp(Date(1730000000000L + idx * 86_400_000L))
                )
            },
            serviceTickets = (1..3).map { idx ->
                ServiceTicket(
                    id = "t$idx",
                    userId = "bench_u",
                    ticketNumber = "SRV-2026-50$idx",
                    deviceModel = "Canon PIXMA G3000",
                    issueDescription = "Paper jam sensor check and printhead alignment",
                    priority = "Standard",
                    status = "In Progress"
                )
            },
            quotes = listOf(QuoteRequest(id = "q1", userId = "bench_u", productName = "HP LaserJet Pro M404n Mono", quantity = 8L, status = "Pending"))
        )
    }

    @Test
    fun benchmarkContextSizeBuildLatencyAndPipelineEfficiency() = runTest {
        val state6 = buildRichState(catalogSize = 6)
        val state50 = buildRichState(catalogSize = 50)

        // Warm up JIT before timing
        repeat(50) {
            buildLegacyFullDatabaseContext(state6)
            AiContextBuilder.buildContext("Hi", emptyList(), state6, "bench_u")
        }

        val iterations = 100
        val legacy6Chars = mutableListOf<Int>()
        val opt6Chars = mutableListOf<Int>()
        val legacy6Us = mutableListOf<Long>()
        val opt6Us = mutableListOf<Long>()

        println("=== BENCHMARK: 6-PRODUCT SEED CATALOG (8 PROMPTS) ===")
        for ((label, prompt) in benchmarkPrompts) {
            val t0 = System.nanoTime()
            var legacyOut = ""
            repeat(iterations) { legacyOut = buildLegacyFullDatabaseContext(state6) }
            val legAvgUs = (System.nanoTime() - t0) / 1000L / iterations

            val t1 = System.nanoTime()
            var optOut = ""
            repeat(iterations) { optOut = AiContextBuilder.buildContext(prompt, emptyList(), state6, "bench_u").contextText }
            val optAvgUs = (System.nanoTime() - t1) / 1000L / iterations

            legacy6Chars.add(legacyOut.length)
            opt6Chars.add(optOut.length)
            legacy6Us.add(legAvgUs)
            opt6Us.add(optAvgUs)

            val reductionPct = ((legacyOut.length - optOut.length) * 100.0 / legacyOut.length)
            println(
                "Prompt='$label' | Legacy=${legacyOut.length}ch (~${AiContextBuilder.estimateTokenCount(legacyOut)} tok, ${legAvgUs}us) " +
                    "| Opt=${optOut.length}ch (~${AiContextBuilder.estimateTokenCount(optOut)} tok, ${optAvgUs}us) " +
                    "| SizeReduction=${"%.1f".format(reductionPct)}%"
            )
        }

        val avgLegacy6Chars = legacy6Chars.average()
        val avgOpt6Chars = opt6Chars.average()
        val avg6ReductionPct = (avgLegacy6Chars - avgOpt6Chars) * 100.0 / avgLegacy6Chars

        // 50-product scaled catalog benchmark
        val legacy50Chars = mutableListOf<Int>()
        val opt50Chars = mutableListOf<Int>()
        val legacy50Us = mutableListOf<Long>()
        val opt50Us = mutableListOf<Long>()

        for ((_, prompt) in benchmarkPrompts) {
            val t0 = System.nanoTime()
            var legacyOut = ""
            repeat(30) { legacyOut = buildLegacyFullDatabaseContext(state50) }
            val legAvgUs = (System.nanoTime() - t0) / 1000L / 30

            val t1 = System.nanoTime()
            var optOut = ""
            repeat(30) { optOut = AiContextBuilder.buildContext(prompt, emptyList(), state50, "bench_u").contextText }
            val optAvgUs = (System.nanoTime() - t1) / 1000L / 30

            legacy50Chars.add(legacyOut.length)
            opt50Chars.add(optOut.length)
            legacy50Us.add(legAvgUs)
            opt50Us.add(optAvgUs)
        }

        val avgLegacy50Chars = legacy50Chars.average()
        val avgOpt50Chars = opt50Chars.average()
        val avg50ReductionPct = (avgLegacy50Chars - avgOpt50Chars) * 100.0 / avgLegacy50Chars

        println("=== SUMMARY: CONTEXT SIZE & BUILD TIME ===")
        println(
            "6-Product Catalog  | AvgChars: ${avgLegacy6Chars.toInt()} -> ${avgOpt6Chars.toInt()} (-${"%.1f".format(avg6ReductionPct)}%) " +
                "| AvgBuildUs: ${legacy6Us.average().toInt()}us -> ${opt6Us.average().toInt()}us"
        )
        println(
            "50-Product Catalog | AvgChars: ${avgLegacy50Chars.toInt()} -> ${avgOpt50Chars.toInt()} (-${"%.1f".format(avg50ReductionPct)}%) " +
                "| AvgBuildUs: ${legacy50Us.average().toInt()}us -> ${opt50Us.average().toInt()}us"
        )

        // Controlled simulated network pipeline benchmark:
        // Fixed simulated timings: Firestore user write = 350ms, Model TTFT = 600ms, 40 chunks * 15ms = 600ms stream.
        val simulatedFirestoreWriteMs = 350L
        val simulatedModelTtftMs = 600L
        val simulatedChunks = 40
        val simulatedChunkIntervalMs = 15L

        val legacySimulatedTtftMs = simulatedFirestoreWriteMs + simulatedModelTtftMs
        val legacySimulatedTotalMs = legacySimulatedTtftMs + (simulatedChunks * simulatedChunkIntervalMs)
        val legacyUiPublishesPerResponse = simulatedChunks + 2 // Loading + 40 chunks + Idle

        val dispatcher = StandardTestDispatcher(testScheduler)
        val clock = MonotonicClock { testScheduler.currentTime * 1_000_000L }
        val metrics = mutableListOf<AiRequestMetrics>()
        val persistence = object : AiChatPersistence {
            override suspend fun saveMessage(
                uid: String,
                messageId: String,
                sender: String,
                text: String,
                matchedProductIds: List<String>,
                sequenceOrder: Long
            ): Result<Unit> {
                delay(simulatedFirestoreWriteMs)
                return Result.success(Unit)
            }
            override suspend fun deleteMessage(uid: String, messageId: String) = Result.success(Unit)
            override suspend fun clearMessages(uid: String) = Result.success(Unit)
        }
        val streamClient = object : AiModelStreamClient {
            override val modelName = "gemini-3.8-flash"
            override val thinkingConfigLabel = "level_minimal"
            override fun streamContent(turns: List<AiPromptTurn>): Flow<AiStreamChunk> = flow {
                delay(simulatedModelTtftMs)
                repeat(simulatedChunks) { idx ->
                    emit(AiStreamChunk("token$idx "))
                    delay(simulatedChunkIntervalMs)
                }
            }
        }
        val coordinator = AiChatCoordinator(
            currentUserId = "bench_u",
            persistence = persistence,
            aiAssistant = StoreAiAssistant(streamClient),
            scope = this,
            defaultDispatcher = dispatcher,
            ioDispatcher = dispatcher,
            clock = clock,
            streamFlushIntervalMs = 50L,
            telemetrySink = { metrics.add(it) }
        )

        coordinator.sendMessage("Best wireless printer under 15000?") { state6 }
        advanceUntilIdle()

        val optMetric = metrics.last()
        println("=== CONTROLLED SIMULATED PIPELINE COMPARISON (350ms Firestore write, 600ms model TTFT, 40 chunks) ===")
        println(
            "TTFT: Legacy=${legacySimulatedTtftMs}ms -> Optimized=${optMetric.ttftMs}ms (-${legacySimulatedTtftMs - (optMetric.ttftMs ?: 0L)}ms pre-gen blocking eliminated)"
        )
        println(
            "Total: Legacy=${legacySimulatedTotalMs}ms -> Optimized=${optMetric.totalCompletionMs}ms"
        )
        println(
            "UI State Publishes: Legacy=$legacyUiPublishesPerResponse -> Optimized=${optMetric.uiPublishCount + 1} (for $simulatedChunks chunks)"
        )

        assertTrue("6-product average context reduction should be >= 60%, was $avg6ReductionPct%", avg6ReductionPct >= 60.0)
        assertTrue("50-product average context reduction should be >= 85%, was $avg50ReductionPct%", avg50ReductionPct >= 85.0)
        assertTrue("Optimized TTFT must eliminate 350ms Firestore blocking delay", (optMetric.ttftMs ?: Long.MAX_VALUE) <= simulatedModelTtftMs + 5L)
        assertTrue("Batched UI publishes must cut chunk churn by >= 50%", optMetric.uiPublishCount < simulatedChunks / 2)
    }
}
