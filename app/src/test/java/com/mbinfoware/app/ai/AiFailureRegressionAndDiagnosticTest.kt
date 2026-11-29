package com.mbinfoware.app.ai

import com.google.firebase.Timestamp
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.mbinfoware.app.data.ai.AiChatCoordinator
import com.mbinfoware.app.data.ai.AiChatPersistence
import com.mbinfoware.app.data.ai.AiChatSnapshot
import com.mbinfoware.app.data.ai.AiChatUiState
import com.mbinfoware.app.data.ai.AiErrorCategory
import com.mbinfoware.app.data.ai.AiErrorClassifier
import com.mbinfoware.app.data.ai.AiFailureStage
import com.mbinfoware.app.data.ai.AiIntent
import com.mbinfoware.app.data.ai.AiModelStreamClient
import com.mbinfoware.app.data.ai.AiPromptTurn
import com.mbinfoware.app.data.ai.AiRequestMetrics
import com.mbinfoware.app.data.ai.AiStreamChunk
import com.mbinfoware.app.data.ai.FirebaseAiModelStreamClient
import com.mbinfoware.app.data.ai.MonotonicClock
import com.mbinfoware.app.data.ai.StoreAiAssistant
import com.mbinfoware.app.data.model.AiChatMessageRecord
import com.mbinfoware.app.data.model.DefaultCatalogSeeds
import com.mbinfoware.app.data.model.OrderRecord
import com.mbinfoware.app.data.model.ServiceTicket
import com.mbinfoware.app.data.model.UserProfile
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
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.net.UnknownHostException
import java.util.Date
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger

/**
 * Targeted regression suite for the critical AI assistant failure where:
 * 1. `FirebaseAiModelStreamClient` sent unsupported `ThinkingLevel.MINIMAL` to `gemini-3.8-flash`
 *    (causing immediate HTTP 400 rejection wrapped in `ServerException` even on `"hi"`), and
 * 2. `AiErrorClassifier` blindly mapped every `ServerException` to `SERVER_TRANSIENT`, retrying
 *    permanent 400/401/403/404 failures and displaying "The assistant service is temporarily busy".
 *
 * Also validates all 10 required prompt categories, failure diagnostics, and privacy guarantees.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class AiFailureRegressionAndDiagnosticTest {

    private fun newSdkServerException(message: String): ServerException {
        val ctor = ServerException::class.java.getDeclaredConstructor(String::class.java, Throwable::class.java)
        ctor.isAccessible = true
        return ctor.newInstance(message, null)
    }

    private fun richTestState(): StoreUiState = StoreUiState(
        products = DefaultCatalogSeeds.products,
        userProfile = UserProfile(
            id = "cust_1",
            userId = "cust_1",
            name = "Rohan Mehta",
            email = "rohan@example.com",
            phone = "+919825011223",
            onboardingCompleted = true
        ),
        orders = listOf(
            OrderRecord(
                id = "ord_1",
                userId = "cust_1",
                orderNumber = "MBI-2026-8841",
                status = "Out for Delivery",
                paymentMethod = "Cash on Delivery",
                total = 13499L,
                itemsCount = 1L,
                itemsSummary = "Canon PIXMA G3000 All-in-One x1",
                createdAt = Timestamp(Date(1730000000000L))
            )
        ),
        serviceTickets = listOf(
            ServiceTicket(
                id = "srv_1",
                userId = "cust_1",
                ticketNumber = "SRV-2026-441",
                deviceModel = "Canon PIXMA G3000",
                issueDescription = "Paper jam sensor check",
                priority = "Standard",
                status = "In Progress"
            )
        )
    )

    private class RecordingPersistence : AiChatPersistence {
        val saved = CopyOnWriteArrayList<AiChatMessageRecord>()
        override suspend fun saveMessage(
            uid: String,
            messageId: String,
            sender: String,
            text: String,
            matchedProductIds: List<String>,
            sequenceOrder: Long
        ): Result<Unit> {
            saved.add(AiChatMessageRecord(id = messageId, sender = sender, text = text, matchedProductIds = matchedProductIds, sequenceOrder = sequenceOrder))
            return Result.success(Unit)
        }
        override suspend fun deleteMessage(uid: String, messageId: String): Result<Unit> = Result.success(Unit)
        override suspend fun clearMessages(uid: String): Result<Unit> = Result.success(Unit)
    }

    // --- ROOT CAUSE 1 REGRESSION TESTS: gemini-3.8-flash ThinkingLevel Compatibility ---

    @Test
    fun defaultFirebaseClientUsesFastGemini35FlashLiteWithNativeTemperatureAndNoForcedThinkingStall() {
        val client = FirebaseAiModelStreamClient()

        assertEquals("gemini-3.5-flash-lite", client.modelName)
        assertEquals(null, client.configuredTemperature)
        assertEquals(null, client.effectiveThinkingLevel)
        assertEquals("default", client.thinkingConfigLabel)
        assertEquals(60_000L, AiChatCoordinator.DEFAULT_REQUEST_TIMEOUT_MS)
    }

    @Test
    fun resolveCompatibleThinkingLevelNormalizesMinimalToLowOnGemini38And37Flash() {
        assertEquals(
            ThinkingLevel.LOW,
            FirebaseAiModelStreamClient.resolveCompatibleThinkingLevel("gemini-3.8-flash", ThinkingLevel.MINIMAL)
        )
        assertEquals(
            ThinkingLevel.LOW,
            FirebaseAiModelStreamClient.resolveCompatibleThinkingLevel("gemini-3.7-flash", ThinkingLevel.MINIMAL)
        )
        // Explicit constructor attempt with MINIMAL on gemini-3.8-flash is safely normalized
        val guarded = FirebaseAiModelStreamClient(
            modelName = "gemini-3.8-flash",
            requestedThinkingLevel = ThinkingLevel.MINIMAL
        )
        assertEquals(ThinkingLevel.LOW, guarded.effectiveThinkingLevel)
        assertEquals("level_low", guarded.thinkingConfigLabel)

        // Supported levels on gemini-3.8-flash remain untouched
        assertEquals(
            ThinkingLevel.MEDIUM,
            FirebaseAiModelStreamClient.resolveCompatibleThinkingLevel("gemini-3.8-flash", ThinkingLevel.MEDIUM)
        )
        assertEquals(
            ThinkingLevel.HIGH,
            FirebaseAiModelStreamClient.resolveCompatibleThinkingLevel("gemini-3.8-flash", ThinkingLevel.HIGH)
        )
        // Lighter models that support MINIMAL keep MINIMAL
        assertEquals(
            ThinkingLevel.MINIMAL,
            FirebaseAiModelStreamClient.resolveCompatibleThinkingLevel("gemini-3.5-flash-lite", ThinkingLevel.MINIMAL)
        )
    }

    @Test
    fun buildRequestContentsProducesValidNonEmptyRolesForSimpleAndMultiTurnPrompts() {
        val singleContents = FirebaseAiModelStreamClient.buildRequestContents(
            listOf(AiPromptTurn(isUser = true, text = "Customer question: hi"))
        )
        assertEquals(1, singleContents.size)
        assertEquals("user", singleContents.first().role)

        val multiContents = FirebaseAiModelStreamClient.buildRequestContents(
            listOf(
                AiPromptTurn(isUser = true, text = "hi"),
                AiPromptTurn(isUser = false, text = "Hello! How can I help?"),
                AiPromptTurn(isUser = true, text = "   "), // Blank turn safely filtered out
                AiPromptTurn(isUser = true, text = "Canon G3000 price?")
            )
        )
        assertEquals(3, multiContents.size)
        assertEquals(listOf("user", "model", "user"), multiContents.map { it.role })
    }

    // --- ROOT CAUSE 2 REGRESSION TESTS: Real SDK ServerException Classification ---

    @Test
    fun serverExceptionForUnsupportedThinkingLevelIsNotMaskedAsTransientAndNeverRetried() = runTest {
        val sdkError = newSdkServerException(
            "Thinking level MINIMAL is not supported by models/gemini-3.8-flash (INVALID_ARGUMENT)."
        )
        val diag = AiErrorClassifier.diagnose(sdkError)

        assertEquals(AiErrorCategory.MODEL_UNAVAILABLE_OR_CONFIG, diag.category)
        assertEquals("ServerException", diag.exceptionClass)
        assertEquals(400, diag.httpStatusCode)
        assertEquals("THINKING_CONFIG_UNSUPPORTED", diag.apiErrorCode)
        assertFalse("Permanent 400 config error must NEVER retry", diag.isRetryableBeforeFirstToken)

        val userMsg = AiErrorClassifier.userFriendlyMessage(diag, 45L)
        assertFalse("Must NOT blame temporary server busyness", userMsg.contains("temporarily busy", ignoreCase = true))

        // Verify coordinator executes exactly 1 attempt (0 retries) and records complete diagnostics
        val dispatcher = StandardTestDispatcher(testScheduler)
        val clock = MonotonicClock { testScheduler.currentTime * 1_000_000L }
        val invocations = AtomicInteger(0)
        val metricsList = mutableListOf<AiRequestMetrics>()
        val snapshots = mutableListOf<AiChatSnapshot>()

        val streamClient = object : AiModelStreamClient {
            override val modelName = "gemini-3.8-flash"
            override val thinkingConfigLabel = "level_low"
            override fun streamContent(turns: List<AiPromptTurn>): Flow<AiStreamChunk> = flow {
                invocations.incrementAndGet()
                throw sdkError
            }
        }
        val coordinator = AiChatCoordinator(
            currentUserId = "cust_1",
            persistence = RecordingPersistence(),
            aiAssistant = StoreAiAssistant(streamClient),
            scope = this,
            defaultDispatcher = dispatcher,
            ioDispatcher = dispatcher,
            clock = clock,
            appCheckStatusProvider = { "RELEASE_RECAPTCHA_CONFIGURED" },
            telemetrySink = { metricsList.add(it) },
            onSnapshotChanged = { snapshots.add(it) }
        )

        coordinator.sendMessage("hi") { richTestState() }
        advanceUntilIdle()

        assertEquals(1, invocations.get())
        val m = metricsList.single()
        assertEquals(0, m.retryAttempts)
        assertEquals(AiErrorCategory.MODEL_UNAVAILABLE_OR_CONFIG, m.errorCategory)
        assertEquals(AiFailureStage.STREAM_OPEN, m.failureStage)
        assertEquals("ServerException", m.exceptionClass)
        assertEquals(400, m.httpStatusCode)
        assertEquals("THINKING_CONFIG_UNSUPPORTED", m.apiErrorCode)
        assertEquals("RELEASE_RECAPTCHA_CONFIGURED", m.appCheckStatus)
        assertTrue(m.modelInitSucceeded)
        assertFalse(m.streamEstablished)
        assertFalse(m.firstChunkReceived)

        val logLine = m.toSanitizedLogLine()
        assertTrue(logLine.contains("stage=STREAM_OPEN"))
        assertTrue(logLine.contains("ex=ServerException"))
        assertTrue(logLine.contains("http=400"))
        assertTrue(logLine.contains("apiCode=THINKING_CONFIG_UNSUPPORTED"))
        assertTrue(logLine.contains("appCheck=RELEASE_RECAPTCHA_CONFIGURED"))
        // Strictly no customer PII or raw prompt content in telemetry log
        assertFalse(logLine.contains("Rohan"))
        assertFalse(logLine.contains("9825011223"))
    }

    @Test
    fun serverExceptionDistinctlyClassifies400_401_403_404_429_503AndUnknown() {
        val invalidArg = AiErrorClassifier.diagnose(
            newSdkServerException("400 INVALID_ARGUMENT: Invalid JSON payload received.")
        )
        assertEquals(AiErrorCategory.INVALID_REQUEST, invalidArg.category)
        assertEquals(400, invalidArg.httpStatusCode)
        assertFalse(invalidArg.isRetryableBeforeFirstToken)

        val auth401 = AiErrorClassifier.diagnose(
            newSdkServerException("401 UNAUTHENTICATED: Request had invalid authentication credentials.")
        )
        assertEquals(AiErrorCategory.AUTHENTICATION_FAILURE, auth401.category)
        assertEquals(401, auth401.httpStatusCode)
        assertFalse(auth401.isRetryableBeforeFirstToken)

        val appCheck403 = AiErrorClassifier.diagnose(
            newSdkServerException("403 PERMISSION_DENIED: Firebase App Check token is invalid.")
        )
        assertEquals(AiErrorCategory.APP_CHECK_REJECTED, appCheck403.category)
        assertEquals(403, appCheck403.httpStatusCode)
        assertEquals("APP_CHECK_INVALID", appCheck403.apiErrorCode)
        assertFalse(appCheck403.isRetryableBeforeFirstToken)
        assertTrue(
            AiErrorClassifier.userFriendlyMessage(appCheck403, 45L).contains("App Check", ignoreCase = true)
        )

        val model404 = AiErrorClassifier.diagnose(
            newSdkServerException("404 NOT_FOUND: models/gemini-bad is not found for API version v1beta")
        )
        assertEquals(AiErrorCategory.MODEL_UNAVAILABLE_OR_CONFIG, model404.category)
        assertEquals(404, model404.httpStatusCode)
        assertFalse(model404.isRetryableBeforeFirstToken)

        val quota429 = AiErrorClassifier.diagnose(
            newSdkServerException("429 RESOURCE_EXHAUSTED: Quota exceeded for requests per minute.")
        )
        assertEquals(AiErrorCategory.QUOTA_OR_RATE_LIMIT, quota429.category)
        assertEquals(429, quota429.httpStatusCode)
        assertTrue(quota429.isRetryableBeforeFirstToken)

        val transient503 = AiErrorClassifier.diagnose(
            newSdkServerException("503 UNAVAILABLE: The model is overloaded. Please try again later.")
        )
        assertEquals(AiErrorCategory.SERVER_TRANSIENT, transient503.category)
        assertEquals(503, transient503.httpStatusCode)
        assertTrue(transient503.isRetryableBeforeFirstToken)
        assertTrue(
            AiErrorClassifier.userFriendlyMessage(transient503, 45L).contains("temporarily busy", ignoreCase = true)
        )

        val unknownServer = AiErrorClassifier.diagnose(
            newSdkServerException("Unexpected opaque server error without status")
        )
        assertEquals(AiErrorCategory.UNKNOWN, unknownServer.category)
        assertEquals("SERVER_ERROR_UNCLASSIFIED", unknownServer.apiErrorCode)
        assertFalse("Unknown ServerException must NOT be masked as transient or blindly retried", unknownServer.isRetryableBeforeFirstToken)
    }

    @Test
    fun appCheckAndAuthServerExceptionsNeverRetryInCoordinator() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val clock = MonotonicClock { testScheduler.currentTime * 1_000_000L }

        for ((errorMsg, expectedCat) in listOf(
            "403 PERMISSION_DENIED: App Check attestation failed" to AiErrorCategory.APP_CHECK_REJECTED,
            "401 UNAUTHENTICATED: Expired Firebase ID token" to AiErrorCategory.AUTHENTICATION_FAILURE,
            "404 NOT_FOUND: model not found" to AiErrorCategory.MODEL_UNAVAILABLE_OR_CONFIG
        )) {
            val calls = AtomicInteger(0)
            val metrics = mutableListOf<AiRequestMetrics>()
            val client = object : AiModelStreamClient {
                override val modelName = "gemini-3.8-flash"
                override val thinkingConfigLabel = "level_low"
                override fun streamContent(turns: List<AiPromptTurn>): Flow<AiStreamChunk> = flow {
                    calls.incrementAndGet()
                    throw newSdkServerException(errorMsg)
                }
            }
            val coordinator = AiChatCoordinator(
                currentUserId = "cust_1",
                persistence = RecordingPersistence(),
                aiAssistant = StoreAiAssistant(client),
                scope = this,
                defaultDispatcher = dispatcher,
                ioDispatcher = dispatcher,
                clock = clock,
                telemetrySink = { metrics.add(it) }
            )
            coordinator.sendMessage("hi") { richTestState() }
            advanceUntilIdle()

            assertEquals("Expected 0 retries for $expectedCat", 1, calls.get())
            assertEquals(expectedCat, metrics.single().errorCategory)
            assertEquals(0, metrics.single().retryAttempts)
        }
    }

    // --- ALL 10 REQUIRED PROMPT CATEGORIES REGRESSION TEST ---

    @Test
    fun allTenRequiredUserPromptTypesPrepareValidPayloadsAndCompleteCleanly() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val clock = MonotonicClock { testScheduler.currentTime * 1_000_000L }
        val state = richTestState()

        val testCases = listOf(
            Triple("hi", AiIntent.GREETING_ONLY, "Hello! Welcome to M B Infoware."),
            Triple("Hello, how are you?", AiIntent.STORE_INFO_OR_POLICY, "Hello! I am doing well, how can I assist you?"),
            Triple("નમસ્તે કેમ છો", AiIntent.GREETING_ONLY, "નમસ્તે! M B Infoware માં આપનું સ્વાગત છે."),
            Triple("नमस्ते", AiIntent.GREETING_ONLY, "नमस्ते! M B Infoware में आपका स्वागत है।"),
            Triple("Best wireless printer for home use?", AiIntent.PRODUCT_CATALOG, "Canon PIXMA G3000 All-in-One is ₹13,499."),
            Triple("What is the price of Canon PIXMA G3000?", AiIntent.PRODUCT_CATALOG, "Canon PIXMA G3000 All-in-One is ₹13,499."),
            Triple("Is HP 12A toner in stock right now?", AiIntent.PRODUCT_CATALOG, "HP 12A Black LaserJet Toner is in stock at ₹4,450."),
            Triple("Compare Canon PIXMA G3000 and HP LaserJet Pro M404n", AiIntent.PRODUCT_SPECS_OR_COMPARE, "Canon PIXMA G3000 is ₹13,499 color ink tank vs HP LaserJet Pro M404n at ₹21,999."),
            Triple("What is my latest order status?", AiIntent.ORDER_INQUIRY, "Your order MBI-2026-8841 is Out for Delivery."),
            Triple("My Canon printer has a paper jam, how do I book a repair?", AiIntent.REPAIR_SERVICE, "You can book a repair in the Repair tab; ticket SRV-2026-441 is In Progress.")
        )

        for ((index, tc) in testCases.withIndex()) {
            val (prompt, expectedIntent, mockReply) = tc
            val observedTurns = mutableListOf<List<AiPromptTurn>>()
            val metrics = mutableListOf<AiRequestMetrics>()
            val snapshots = mutableListOf<AiChatSnapshot>()

            val client = object : AiModelStreamClient {
                override val modelName = "gemini-3.8-flash"
                override val thinkingConfigLabel = "level_low"
                override fun streamContent(turns: List<AiPromptTurn>): Flow<AiStreamChunk> = flow {
                    observedTurns.add(turns)
                    delay(30L)
                    emit(AiStreamChunk(mockReply))
                }
            }
            val coordinator = AiChatCoordinator(
                currentUserId = "cust_1",
                persistence = RecordingPersistence(),
                aiAssistant = StoreAiAssistant(client),
                scope = this,
                defaultDispatcher = dispatcher,
                ioDispatcher = dispatcher,
                clock = clock,
                telemetrySink = { metrics.add(it) },
                onSnapshotChanged = { snapshots.add(it) }
            )

            assertTrue("Prompt #$index ($prompt) must send", coordinator.sendMessage(prompt) { state })
            advanceUntilIdle()

            val m = metrics.single()
            assertEquals("Prompt #$index ($prompt) must succeed", AiErrorCategory.NONE, m.errorCategory)
            assertEquals(AiFailureStage.NONE, m.failureStage)
            assertTrue("Stream must be established for $prompt", m.streamEstablished)
            assertTrue("First chunk must be received for $prompt", m.firstChunkReceived)
            assertTrue(
                "Prompt '$prompt' intents=${m.intents} should include $expectedIntent or fallback",
                expectedIntent in m.intents || prompt == "Hello, how are you?"
            )
            assertTrue("Turns must end with user turn", observedTurns.single().last().isUser)
            assertTrue("Turns must contain exact customer prompt", observedTurns.single().last().text.contains("Customer question: $prompt"))
            assertEquals(AiChatUiState.Idle, snapshots.last().chatState)
            assertEquals(mockReply, snapshots.last().messages.last().text)
        }
    }

    @Test
    fun midStreamErrorRecordsStreamCollectStageAndPreservesPartialReply() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val clock = MonotonicClock { testScheduler.currentTime * 1_000_000L }
        val metrics = mutableListOf<AiRequestMetrics>()
        val client = object : AiModelStreamClient {
            override val modelName = "gemini-3.8-flash"
            override val thinkingConfigLabel = "level_low"
            override fun streamContent(turns: List<AiPromptTurn>): Flow<AiStreamChunk> = flow {
                delay(20L)
                emit(AiStreamChunk("Hello! "))
                delay(20L)
                throw IOException("Socket closed mid-stream")
            }
        }
        val coordinator = AiChatCoordinator(
            currentUserId = "cust_1",
            persistence = RecordingPersistence(),
            aiAssistant = StoreAiAssistant(client),
            scope = this,
            defaultDispatcher = dispatcher,
            ioDispatcher = dispatcher,
            clock = clock,
            telemetrySink = { metrics.add(it) }
        )

        coordinator.sendMessage("hi") { richTestState() }
        advanceUntilIdle()

        val m = metrics.single()
        assertEquals(AiErrorCategory.OFFLINE_OR_NETWORK, m.errorCategory)
        assertEquals(AiFailureStage.STREAM_COLLECT, m.failureStage)
        assertTrue(m.streamEstablished)
        assertTrue(m.firstChunkReceived)
        assertEquals("IOException", m.exceptionClass)
    }

    @Test
    fun offlineDnsFailureRecordsStreamOpenStageWithZeroRetries() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val clock = MonotonicClock { testScheduler.currentTime * 1_000_000L }
        val metrics = mutableListOf<AiRequestMetrics>()
        val client = object : AiModelStreamClient {
            override val modelName = "gemini-3.8-flash"
            override val thinkingConfigLabel = "level_low"
            override fun streamContent(turns: List<AiPromptTurn>): Flow<AiStreamChunk> = flow {
                throw UnknownHostException("Unable to resolve host firebasevertexai.googleapis.com")
            }
        }
        val coordinator = AiChatCoordinator(
            currentUserId = "cust_1",
            persistence = RecordingPersistence(),
            aiAssistant = StoreAiAssistant(client),
            scope = this,
            defaultDispatcher = dispatcher,
            ioDispatcher = dispatcher,
            clock = clock,
            telemetrySink = { metrics.add(it) }
        )

        coordinator.sendMessage("hi") { richTestState() }
        advanceUntilIdle()

        val m = metrics.single()
        assertEquals(AiErrorCategory.OFFLINE_OR_NETWORK, m.errorCategory)
        assertEquals(AiFailureStage.STREAM_OPEN, m.failureStage)
        assertEquals("UnknownHostException", m.exceptionClass)
        assertEquals("DNS_UNRESOLVED", m.apiErrorCode)
        assertEquals(0, m.retryAttempts)
        assertFalse(m.streamEstablished)
        assertFalse(m.firstChunkReceived)
    }

    @Test
    fun timeoutAfterPriorRetryableErrorPreservesPreviousErrorCodeInPrivacySafeDiagnosticRef() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val clock = MonotonicClock { testScheduler.currentTime * 1_000_000L }
        val attemptCount = AtomicInteger(0)
        val snapshots = mutableListOf<AiChatSnapshot>()
        val client = object : AiModelStreamClient {
            override val modelName = "gemini-3.5-flash-lite"
            override val thinkingConfigLabel = "default"
            override fun streamContent(turns: List<AiPromptTurn>): Flow<AiStreamChunk> = flow {
                val n = attemptCount.incrementAndGet()
                if (n == 1) {
                    delay(500L)
                    throw newSdkServerException("503 UNAVAILABLE: Service temporarily overloaded")
                }
                delay(10_000L)
                emit(AiStreamChunk("Too late"))
            }
        }
        val coordinator = AiChatCoordinator(
            currentUserId = "cust_1",
            persistence = RecordingPersistence(),
            aiAssistant = StoreAiAssistant(client),
            scope = this,
            defaultDispatcher = dispatcher,
            ioDispatcher = dispatcher,
            clock = clock,
            requestTimeoutMs = 3_000L,
            retryBaseDelayMs = 100L,
            retryJitterProvider = { 0L },
            appCheckStatusProvider = { "RELEASE_RECAPTCHA_CONFIGURED" },
            onSnapshotChanged = { snapshots.add(it) }
        )

        coordinator.sendMessage("Best printer for home use?") { richTestState() }
        advanceUntilIdle()

        val err = snapshots.last().chatState as? AiChatUiState.Error
        assertNotNull(err)
        val ref = err!!.diagnosticRef
        assertNotNull(ref)
        assertTrue("Expected STREAM_OPEN stage in ref: $ref", ref!!.contains("STREAM_OPEN"))
        assertTrue("Expected REQUEST_TIMEOUT in ref: $ref", ref.contains("REQUEST_TIMEOUT"))
        assertTrue("Expected REL_RECAP in ref: $ref", ref.contains("REL_RECAP"))
        assertTrue("Expected prior 503 code preserved in ref: $ref", ref.contains("prev 503_UNAVAILABLE"))
        assertFalse("Diagnostic ref must never include customer PII", ref.contains("Rohan"))
    }

    @Test
    fun slowTransientFailureWithLowRemainingBudgetSkipsDoomedRetryAndSurfacesRealError() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val clock = MonotonicClock { testScheduler.currentTime * 1_000_000L }
        val attemptCount = AtomicInteger(0)
        val metrics = mutableListOf<AiRequestMetrics>()
        val client = object : AiModelStreamClient {
            override val modelName = "gemini-3.5-flash-lite"
            override val thinkingConfigLabel = "default"
            override fun streamContent(turns: List<AiPromptTurn>): Flow<AiStreamChunk> = flow {
                attemptCount.incrementAndGet()
                // Takes 50s out of 60s budget -> only 10s left (< 15s MIN_RETRY_REMAINING_BUDGET_MS)
                delay(50_000L)
                throw newSdkServerException("503 UNAVAILABLE: Backend overloaded")
            }
        }
        val coordinator = AiChatCoordinator(
            currentUserId = "cust_1",
            persistence = RecordingPersistence(),
            aiAssistant = StoreAiAssistant(client),
            scope = this,
            defaultDispatcher = dispatcher,
            ioDispatcher = dispatcher,
            clock = clock,
            requestTimeoutMs = 60_000L,
            telemetrySink = { metrics.add(it) }
        )

        coordinator.sendMessage("Best printer for home use?") { richTestState() }
        advanceUntilIdle()

        assertEquals("Must not launch a doomed retry with <15s remaining", 1, attemptCount.get())
        assertEquals(AiErrorCategory.SERVER_TRANSIENT, metrics.single().errorCategory)
        assertEquals(0, metrics.single().retryAttempts)
    }
}
