package com.mbinfoware.app.data.ai

import com.mbinfoware.app.data.repository.FirestoreStoreRepository

/**
 * Persistence abstraction for AI chat history so `AiChatCoordinator` can persist messages
 * asynchronously without blocking Gemini streaming and remains cleanly testable on JVM.
 */
interface AiChatPersistence {
    suspend fun saveMessage(
        uid: String,
        messageId: String,
        sender: String,
        text: String,
        matchedProductIds: List<String>,
        sequenceOrder: Long
    ): Result<Unit>

    suspend fun deleteMessage(uid: String, messageId: String): Result<Unit>

    suspend fun clearMessages(uid: String): Result<Unit>
}

class FirestoreAiChatPersistence(
    private val repository: FirestoreStoreRepository
) : AiChatPersistence {
    override suspend fun saveMessage(
        uid: String,
        messageId: String,
        sender: String,
        text: String,
        matchedProductIds: List<String>,
        sequenceOrder: Long
    ): Result<Unit> = repository.saveAiChatMessage(
        uid = uid,
        messageId = messageId,
        sender = sender,
        text = text,
        matchedProductIds = matchedProductIds,
        sequenceOrder = sequenceOrder
    )

    override suspend fun deleteMessage(uid: String, messageId: String): Result<Unit> =
        repository.deleteAiChatMessage(uid, messageId)

    override suspend fun clearMessages(uid: String): Result<Unit> =
        repository.clearAiChatMessages(uid)
}
