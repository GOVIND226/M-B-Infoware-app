package com.mbinfoware.app.ai

import com.mbinfoware.app.data.ai.AiChatCoordinator
import com.mbinfoware.app.data.ai.AiChatPersistence
import com.mbinfoware.app.data.ai.AiChatSnapshot
import com.mbinfoware.app.data.ai.AiChatUiState
import com.mbinfoware.app.data.ai.AiErrorCategory
import com.mbinfoware.app.data.ai.AiModelStreamClient
import com.mbinfoware.app.data.ai.AiPromptTurn
import com.mbinfoware.app.data.ai.AiRequestMetrics
import com.mbinfoware.app.data.ai.AiStreamChunk
import com.mbinfoware.app.data.ai.AiTokenUsage
import com.mbinfoware.app.data.ai.MonotonicClock
import com.mbinfoware.app.data.ai.StoreAiAssistant
import com.mbinfoware.app.data.model.AiChatMessageRecord
import com.mbinfoware.app.data.model.DefaultCatalogSeeds
import com.mbinfoware.app.ui.viewmodel.StoreUiState
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.net.UnknownHostException
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger

@OptIn(ExperimentalCoroutinesApi::class)
class AiChatCoordinatorAndReliabilityTest {

    private class FakePersistence(
        var userSaveDelayMs: Long = 0L,
        var assistantSaveDelayMs: Long = 0L,
        var failUserSave: Boolean = false,
        var failAssistantSave: Boolean = false
    ) : AiChatPersistence {
        val savedRecords = CopyOnWriteArrayList<AiChatMessageRecord>()
        val deletedIds = CopyOnWriteArrayList<String>()
        var clearedCount = AtomicInteger(0)

        override suspend fun saveMessage(
            uid: String,
            messageId: String,
            sender: String,
            text: String,
            matchedProductIds: List<String>,
            sequenceOrder: Long
        ): Result<Unit> {
            val d = if (sender == "USER") userSaveDelayMs else assistantSaveDelayMs
            if (d > 0L) delay(d)
            if (sender == "USER" && failUserSave) {
                return Result.failure(IOException("Firestore user write offline"))
            }
            if (sender == "ASSISTANT" && failAssistantSave) {
                return Result.failure(IOException("Firestore assistant write offline"))
            }
            savedRecords.add(
                AiChatMessageRecord(
                    id = messageId,
                    sender = sender,
                    text = text,
                    matchedProductIds = matchedProductIds,
                    sequenceOrder = sequenceOrder
                )
            )
            return Result.success(Unit)
        }

        override suspend fun deleteMessage(uid: String, messageId: String): Result<Unit> {
            deletedIds.add(messageId)
            savedRecords.removeIf { it.id == messageId }
            return Result.success(Unit)
        }

        override suspend fun clearMessages(uid: String): Result<Unit> {
            clearedCount.incrementAndGet()
            savedRecords.clear()
            return Result.success(Unit)
        }
    }

    private class FakeStreamClient(
        private val streamFactory: (attemptIndex: Int, turns: List<AiPromptTurn>) -> Flow<AiStreamChunk>
    ) : AiModelStreamClient {
        override val modelName: String = "gemini-3.8-flash"
        override val thinkingConfigLabel: String = "level_minimal"
        val invocations = AtomicInteger(0)
        val recordedTurns = CopyOnWriteArrayList<List<AiPromptTurn>>()

        override fun streamContent(turns: List<AiPromptTurn>): Flow<AiStreamChunk> {
            val attempt = invocations.incrementAndGet()
            recordedTurns.add(turns)
            return streamFactory(attempt, turns)
        }
    }

    private fun testState(): StoreUiState = StoreUiState(products = DefaultCatalogSeeds.products)

    @Test
    fun slowFirestoreUserPersistDoesNotBlockGeminiStartOrTtft() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val clock = MonotonicClock { testScheduler.currentTime * 1_000_000L }
        val persistence = FakePersistence(userSaveDelayMs = 600L, assistantSaveDelayMs = 150L)
        val streamClient = FakeStreamClient { _, _ ->
            flow {
                delay(120L)
                emit(AiStreamChunk("Canon PIXMA G3000 All-in-One "))
                delay(80L)
                emit(
                    AiStreamChunk(
                        "is ₹13,499 and in stock.",
                        usage = AiTokenUsage(promptTokens = 180, candidateTokens = 16, thoughtTokens = 0, totalTokens = 196)
                    )
                )
            }
        }
        val snapshots = mutableListOf<AiChatSnapshot>()
        val metricsList = mutableListOf<AiRequestMetrics>()

        val coordinator = AiChatCoordinator(
            currentUserId = "u1",
            persistence = persistence,
            aiAssistant = StoreAiAssistant(streamClient),
            scope = this,
            defaultDispatcher = dispatcher,
            ioDispatcher = dispatcher,
            clock = clock,
            telemetrySink = { metricsList.add(it) },
            onSnapshotChanged = { snapshots.add(it) }
        )

        assertTrue(coordinator.sendMessage("Canon PIXMA G3000 price?") { testState() })
        // User message is visible immediately before any coroutines advance!
        assertEquals(1, snapshots.last().messages.size)
        assertTrue(snapshots.last().messages.first().isUser)
        assertEquals(AiChatUiState.Loading, snapshots.last().chatState)

        advanceUntilIdle()

        val metrics = metricsList.last()
        assertFalse(metrics.userPersistBlockedGemini)
        assertEquals(0L, metrics.geminiStartOffsetMs)
        assertEquals(120L, metrics.ttftMs)
        assertTrue(
            "TTFT (${metrics.ttftMs}ms) must finish well before slow 600ms Firestore user write!",
            (metrics.ttftMs ?: Long.MAX_VALUE) < 600L
        )
        assertEquals(196, metrics.usage?.totalTokens)
        assertEquals(2, persistence.savedRecords.size)
        assertEquals(listOf("canon_pixma_g3000"), snapshots.last().messages.last().matchedProductIds)
    }

    @Test
    fun rapidStreamingChunksFlushFirstTokenImmediatelyAndBatchSubsequentUpdates() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val clock = MonotonicClock { testScheduler.currentTime * 1_000_000L }
        val persistence = FakePersistence()
        val streamClient = FakeStreamClient { _, _ ->
            flow {
                delay(100L)
                // Emit 30 rapid chunks spaced 5ms apart (total 150ms)
                for (i in 1..30) {
                    emit(AiStreamChunk("word$i "))
                    delay(5L)
                }
            }
        }
        val snapshots = mutableListOf<AiChatSnapshot>()
        val metricsList = mutableListOf<AiRequestMetrics>()

        val coordinator = AiChatCoordinator(
            currentUserId = "u1",
            persistence = persistence,
            aiAssistant = StoreAiAssistant(streamClient),
            scope = this,
            defaultDispatcher = dispatcher,
            ioDispatcher = dispatcher,
            clock = clock,
            streamFlushIntervalMs = 50L,
            telemetrySink = { metricsList.add(it) },
            onSnapshotChanged = { snapshots.add(it) }
        )

        coordinator.sendMessage("Tell me about printers") { testState() }
        advanceUntilIdle()

        val metrics = metricsList.last()
        assertEquals(30, metrics.chunkCount)
        assertEquals(100L, metrics.ttftMs)
        assertTrue(
            "UI publishes (${metrics.uiPublishCount}) should be far lower than raw chunks (30)",
            metrics.uiPublishCount <= 8
        )
        val finalText = snapshots.last().messages.last().text
        assertTrue(finalText.startsWith("word1 "))
        assertTrue(finalText.endsWith("word30"))
    }

    @Test
    fun firestoreFailuresNeverBlockOrDiscardGeminiReply() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val clock = MonotonicClock { testScheduler.currentTime * 1_000_000L }
        val persistence = FakePersistence(failUserSave = true, failAssistantSave = true)
        val streamClient = FakeStreamClient { _, _ ->
            flow {
                delay(50L)
                emit(AiStreamChunk("HP 12A Black LaserJet Toner is ₹4,450."))
            }
        }
        val notices = mutableListOf<String>()
        val snapshots = mutableListOf<AiChatSnapshot>()
        val metricsList = mutableListOf<AiRequestMetrics>()

        val coordinator = AiChatCoordinator(
            currentUserId = "u1",
            persistence = persistence,
            aiAssistant = StoreAiAssistant(streamClient),
            scope = this,
            defaultDispatcher = dispatcher,
            ioDispatcher = dispatcher,
            clock = clock,
            telemetrySink = { metricsList.add(it) },
            onSnapshotChanged = { snapshots.add(it) },
            onNotice = { notices.add(it) }
        )

        coordinator.sendMessage("HP 12A price?") { testState() }
        advanceUntilIdle()

        val latest = snapshots.last()
        assertEquals(AiChatUiState.Idle, latest.chatState)
        assertEquals(2, latest.messages.size)
        assertEquals("HP 12A Black LaserJet Toner is ₹4,450.", latest.messages.last().text)
        assertEquals(false, metricsList.last().userPersistSucceeded)
        assertEquals(false, metricsList.last().assistantPersistSucceeded)
        assertTrue(notices.any { it.contains("cloud history", ignoreCase = true) })
    }

    @Test
    fun transientPreFirstTokenErrorRetriesWithBackoffAndSucceeds() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val clock = MonotonicClock { testScheduler.currentTime * 1_000_000L }
        val persistence = FakePersistence()
        val streamClient = FakeStreamClient { attempt, _ ->
            flow {
                if (attempt <= 2) {
                    delay(40L)
                    throw RuntimeException("HTTP 503 Service Unavailable")
                }
                delay(60L)
                emit(AiStreamChunk("Recovered reply after retry."))
            }
        }
        val snapshots = mutableListOf<AiChatSnapshot>()
        val metricsList = mutableListOf<AiRequestMetrics>()

        val coordinator = AiChatCoordinator(
            currentUserId = "u1",
            persistence = persistence,
            aiAssistant = StoreAiAssistant(streamClient),
            scope = this,
            defaultDispatcher = dispatcher,
            ioDispatcher = dispatcher,
            clock = clock,
            maxPreTokenRetries = 2,
            retryBaseDelayMs = 200L,
            retryJitterProvider = { 25L },
            telemetrySink = { metricsList.add(it) },
            onSnapshotChanged = { snapshots.add(it) }
        )

        coordinator.sendMessage("Hi") { testState() }
        advanceUntilIdle()

        assertEquals(3, streamClient.invocations.get())
        assertEquals(2, metricsList.last().retryAttempts)
        assertEquals(AiErrorCategory.NONE, metricsList.last().errorCategory)
        assertEquals("Recovered reply after retry.", snapshots.last().messages.last().text)
    }

    @Test
    fun midStreamFailureAfterFirstTokenDoesNotRetryOrDuplicatePartialReply() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val clock = MonotonicClock { testScheduler.currentTime * 1_000_000L }
        val streamClient = FakeStreamClient { _, _ ->
            flow {
                delay(50L)
                emit(AiStreamChunk("First visible token "))
                delay(40L)
                throw IOException("Connection reset mid-stream")
            }
        }
        val snapshots = mutableListOf<AiChatSnapshot>()
        val metricsList = mutableListOf<AiRequestMetrics>()

        val coordinator = AiChatCoordinator(
            currentUserId = "u1",
            persistence = FakePersistence(),
            aiAssistant = StoreAiAssistant(streamClient),
            scope = this,
            defaultDispatcher = dispatcher,
            ioDispatcher = dispatcher,
            clock = clock,
            telemetrySink = { metricsList.add(it) },
            onSnapshotChanged = { snapshots.add(it) }
        )

        coordinator.sendMessage("Tell me about Canon printers") { testState() }
        advanceUntilIdle()

        assertEquals(1, streamClient.invocations.get())
        assertEquals(0, metricsList.last().retryAttempts)
        assertEquals(AiErrorCategory.OFFLINE_OR_NETWORK, metricsList.last().errorCategory)
        assertTrue(snapshots.last().chatState is AiChatUiState.Error)
        assertTrue(snapshots.last().messages.any { !it.isUser && it.text == "First visible token " && !it.isStreaming })
    }

    @Test
    fun offlineErrorFailsFastWithoutWastefulRetriesAndSupportsRetry() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val clock = MonotonicClock { testScheduler.currentTime * 1_000_000L }
        val persistence = FakePersistence()
        var online = false
        val streamClient = FakeStreamClient { _, _ ->
            flow {
                if (!online) {
                    throw UnknownHostException("Unable to resolve host firebasevertexai.googleapis.com")
                }
                emit(AiStreamChunk("Back online!"))
            }
        }
        val snapshots = mutableListOf<AiChatSnapshot>()
        val metricsList = mutableListOf<AiRequestMetrics>()

        val coordinator = AiChatCoordinator(
            currentUserId = "u1",
            persistence = persistence,
            aiAssistant = StoreAiAssistant(streamClient),
            scope = this,
            defaultDispatcher = dispatcher,
            ioDispatcher = dispatcher,
            clock = clock,
            telemetrySink = { metricsList.add(it) },
            onSnapshotChanged = { snapshots.add(it) }
        )

        coordinator.sendMessage("Store hours?") { testState() }
        advanceUntilIdle()

        assertEquals(1, streamClient.invocations.get())
        assertEquals(0, metricsList.last().retryAttempts)
        assertEquals(AiErrorCategory.OFFLINE_OR_NETWORK, metricsList.last().errorCategory)
        assertTrue(snapshots.last().chatState is AiChatUiState.Error)
        assertEquals("Store hours?", snapshots.last().lastFailedPrompt)

        // Now restore network and tap Retry
        online = true
        assertTrue(coordinator.retryLastMessage { testState() })
        advanceUntilIdle()

        assertEquals(AiChatUiState.Idle, snapshots.last().chatState)
        assertEquals("Back online!", snapshots.last().messages.last().text)
        assertEquals(2, snapshots.last().messages.size) // No duplicate failed user message
    }

    @Test
    fun appCheck403FailsFastWithoutRetries() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val clock = MonotonicClock { testScheduler.currentTime * 1_000_000L }
        val streamClient = FakeStreamClient { _, _ ->
            flow { throw IllegalStateException("HTTP 403 App Check token is invalid") }
        }
        val metricsList = mutableListOf<AiRequestMetrics>()

        val coordinator = AiChatCoordinator(
            currentUserId = "u1",
            persistence = FakePersistence(),
            aiAssistant = StoreAiAssistant(streamClient),
            scope = this,
            defaultDispatcher = dispatcher,
            ioDispatcher = dispatcher,
            clock = clock,
            telemetrySink = { metricsList.add(it) }
        )

        coordinator.sendMessage("Hi") { testState() }
        advanceUntilIdle()

        assertEquals(1, streamClient.invocations.get())
        assertEquals(AiErrorCategory.APP_CHECK_OR_AUTH, metricsList.last().errorCategory)
    }

    @Test
    fun requestTimeoutSurfacesCleanTimeoutErrorAndRecordsMetric() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val clock = MonotonicClock { testScheduler.currentTime * 1_000_000L }
        val streamClient = FakeStreamClient { _, _ ->
            flow {
                delay(10_000L)
                emit(AiStreamChunk("Too late"))
            }
        }
        val snapshots = mutableListOf<AiChatSnapshot>()
        val metricsList = mutableListOf<AiRequestMetrics>()

        val coordinator = AiChatCoordinator(
            currentUserId = "u1",
            persistence = FakePersistence(),
            aiAssistant = StoreAiAssistant(streamClient),
            scope = this,
            defaultDispatcher = dispatcher,
            ioDispatcher = dispatcher,
            clock = clock,
            requestTimeoutMs = 2_000L,
            telemetrySink = { metricsList.add(it) },
            onSnapshotChanged = { snapshots.add(it) }
        )

        coordinator.sendMessage("Long hanging query") { testState() }
        advanceUntilIdle()

        assertEquals(AiErrorCategory.TIMEOUT, metricsList.last().errorCategory)
        val errState = snapshots.last().chatState as? AiChatUiState.Error
        assertNotNull(errState)
        assertTrue(errState!!.message.contains("timed out", ignoreCase = true))
    }

    @Test
    fun rapidRepeatedSendAttemptsPreventDuplicateOrOverlappingRequests() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val clock = MonotonicClock { testScheduler.currentTime * 1_000_000L }
        val streamClient = FakeStreamClient { _, _ ->
            flow {
                delay(300L)
                emit(AiStreamChunk("Single response"))
            }
        }
        val snapshots = mutableListOf<AiChatSnapshot>()

        val coordinator = AiChatCoordinator(
            currentUserId = "u1",
            persistence = FakePersistence(),
            aiAssistant = StoreAiAssistant(streamClient),
            scope = this,
            defaultDispatcher = dispatcher,
            ioDispatcher = dispatcher,
            clock = clock,
            onSnapshotChanged = { snapshots.add(it) }
        )

        assertTrue(coordinator.sendMessage("First tap") { testState() })
        assertFalse(coordinator.sendMessage("Duplicate tap 2") { testState() })
        assertFalse(coordinator.sendMessage("Duplicate tap 3") { testState() })
        assertFalse(coordinator.sendMessage("   ") { testState() })

        advanceUntilIdle()

        assertEquals(1, streamClient.invocations.get())
        assertEquals(2, snapshots.last().messages.size)
        assertEquals("First tap", snapshots.last().messages.first().text)
    }

    @Test
    fun requestCancellationStopsActiveStreamCleanlyAndPreservesPartialText() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val clock = MonotonicClock { testScheduler.currentTime * 1_000_000L }
        val streamClient = FakeStreamClient { _, _ ->
            flow {
                delay(50L)
                emit(AiStreamChunk("Partial answer so far"))
                delay(5_000L)
                emit(AiStreamChunk(" never emitted"))
            }
        }
        val snapshots = mutableListOf<AiChatSnapshot>()
        val metricsList = mutableListOf<AiRequestMetrics>()

        val coordinator = AiChatCoordinator(
            currentUserId = "u1",
            persistence = FakePersistence(),
            aiAssistant = StoreAiAssistant(streamClient),
            scope = this,
            defaultDispatcher = dispatcher,
            ioDispatcher = dispatcher,
            clock = clock,
            telemetrySink = { metricsList.add(it) },
            onSnapshotChanged = { snapshots.add(it) }
        )

        coordinator.sendMessage("Explain all printers in detail") { testState() }
        advanceTimeBy(100L)
        runCurrent()

        coordinator.cancelActiveRequest()
        advanceUntilIdle()

        assertEquals(AiChatUiState.Idle, snapshots.last().chatState)
        assertTrue(snapshots.last().messages.any { !it.isUser && it.text == "Partial answer so far" && !it.isStreaming })
        assertEquals(AiErrorCategory.CANCELLED, metricsList.last().errorCategory)

        // Coordinator accepts a fresh request cleanly after cancellation
        assertTrue(coordinator.sendMessage("New question") { testState() })
        coordinator.cancelActiveRequest()
        advanceUntilIdle()
    }

    @Test
    fun historyRestorationAndReconciliationPreserveOrderWithoutDuplicatesAcrossRestart() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val clock = MonotonicClock { testScheduler.currentTime * 1_000_000L }
        val persistence = FakePersistence()
        val streamClient = FakeStreamClient { _, _ ->
            flow {
                delay(40L)
                emit(AiStreamChunk("Canon GI-790 Original Ink Set (CMYK) is ₹2,190."))
            }
        }

        // Session 1: User sends a message and receives reply
        val session1Snapshots = mutableListOf<AiChatSnapshot>()
        val session1 = AiChatCoordinator(
            currentUserId = "u1",
            persistence = persistence,
            aiAssistant = StoreAiAssistant(streamClient),
            scope = this,
            defaultDispatcher = dispatcher,
            ioDispatcher = dispatcher,
            clock = clock,
            onSnapshotChanged = { session1Snapshots.add(it) }
        )
        session1.sendMessage("Canon ink set price?") { testState() }
        advanceUntilIdle()

        // Simulate Firestore snapshot arriving out-of-order (assistant before user)
        val outOfOrderRecords = persistence.savedRecords.reversed()
        session1.onPersistedRecordsReceived(outOfOrderRecords)

        val reconciled = session1Snapshots.last().messages
        assertEquals(2, reconciled.size)
        assertTrue(reconciled[0].isUser)
        assertFalse(reconciled[1].isUser)
        assertTrue(reconciled[0].sequenceOrder < reconciled[1].sequenceOrder)

        // Session 2 (simulating app reopen / background-foreground restoration):
        val session2Snapshots = mutableListOf<AiChatSnapshot>()
        val session2 = AiChatCoordinator(
            currentUserId = "u1",
            persistence = persistence,
            aiAssistant = StoreAiAssistant(streamClient),
            scope = this,
            defaultDispatcher = dispatcher,
            ioDispatcher = dispatcher,
            clock = clock,
            onSnapshotChanged = { session2Snapshots.add(it) }
        )
        session2.onPersistedRecordsReceived(persistence.savedRecords.toList())
        assertEquals(2, session2Snapshots.last().messages.size)
        assertFalse(session2Snapshots.last().isLoadingHistory)

        // Sending a follow-up in Session 2 maintains strictly increasing sequence order
        session2.sendMessage("Is it in stock?") { testState() }
        advanceUntilIdle()
        session2.onPersistedRecordsReceived(persistence.savedRecords.toList())

        val finalMessages = session2Snapshots.last().messages
        assertEquals(4, finalMessages.size)
        assertEquals(finalMessages.map { it.id }.distinct().size, finalMessages.size)
        for (i in 1 until finalMessages.size) {
            assertTrue(finalMessages[i - 1].sequenceOrder < finalMessages[i].sequenceOrder)
        }
    }

    @Test
    fun longPromptAndLongResponseStreamWithoutError() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val clock = MonotonicClock { testScheduler.currentTime * 1_000_000L }
        val longPrompt = "I need a reliable office printer comparison for 20 staff members. ".repeat(7).trim()
        val longReply = "Canon PIXMA G3000 All-in-One (₹13,499) is great for color ink tank savings. " +
            "HP LaserJet Pro M404n Mono (₹21,999) handles 38 ppm heavy office loads. ".repeat(12)

        val streamClient = FakeStreamClient { _, _ ->
            flow {
                delay(80L)
                longReply.chunked(45).forEach { part ->
                    emit(AiStreamChunk(part))
                    delay(10L)
                }
            }
        }
        val snapshots = mutableListOf<AiChatSnapshot>()

        val coordinator = AiChatCoordinator(
            currentUserId = "u1",
            persistence = FakePersistence(),
            aiAssistant = StoreAiAssistant(streamClient),
            scope = this,
            defaultDispatcher = dispatcher,
            ioDispatcher = dispatcher,
            clock = clock,
            onSnapshotChanged = { snapshots.add(it) }
        )

        coordinator.sendMessage(longPrompt) { testState() }
        advanceUntilIdle()

        val last = snapshots.last().messages.last()
        assertEquals(longReply.trim(), last.text)
        assertTrue("Should match Canon G3000", "canon_pixma_g3000" in last.matchedProductIds)
        assertTrue("Should match HP M404n", "hp_laserjet_m404n" in last.matchedProductIds)
    }
}
