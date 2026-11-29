package com.mbinfoware.app.data.ai

/**
 * Selects a bounded, strictly ordered window of complete recent conversation exchanges
 * (user -> assistant pairs) for Gemini inference while preserving full history in Firestore.
 */
object AiHistoryWindow {

    const val DEFAULT_MAX_EXCHANGES: Int = 4
    const val DEFAULT_MAX_MESSAGE_CHARS: Int = 420

    fun selectBoundedHistory(
        history: List<AiChatMessage>,
        currentUserMessageId: String? = null,
        currentPrompt: String? = null,
        maxExchanges: Int = DEFAULT_MAX_EXCHANGES,
        maxMessageChars: Int = DEFAULT_MAX_MESSAGE_CHARS
    ): List<AiChatMessage> {
        if (history.isEmpty() || maxExchanges <= 0) return emptyList()

        val normalizedCurrentPrompt = currentPrompt?.trim()

        // 1. Keep only finalized, non-blank, deduplicated messages ordered by sequenceOrder.
        val deduped = LinkedHashMap<String, AiChatMessage>(history.size)
        history
            .withIndex()
            .sortedWith(
                compareBy<IndexedValue<AiChatMessage>> { it.value.sequenceOrder }
                    .thenBy { it.index }
            )
            .forEach { (_, msg) ->
                if (!msg.isStreaming && msg.text.isNotBlank() && msg.id != currentUserMessageId) {
                    deduped[msg.id] = msg
                }
            }

        val ordered = deduped.values.toMutableList()

        // 2. Guard against duplicating the current prompt if it already sits at the tail.
        if (!normalizedCurrentPrompt.isNullOrEmpty() && ordered.isNotEmpty()) {
            val last = ordered.last()
            if (last.isUser && last.text.trim() == normalizedCurrentPrompt) {
                ordered.removeAt(ordered.lastIndex)
            }
        }

        // 3. Extract complete user -> assistant exchanges so Gemini always sees valid alternating turns.
        val exchanges = mutableListOf<Pair<AiChatMessage, AiChatMessage>>()
        var pendingUser: AiChatMessage? = null
        for (msg in ordered) {
            if (msg.isUser) {
                pendingUser = msg
            } else if (pendingUser != null) {
                exchanges.add(pendingUser to msg)
                pendingUser = null
            }
            // Orphan assistant messages without a preceding user turn are skipped.
        }

        if (exchanges.isEmpty()) return emptyList()

        // 4. Keep only the most recent N complete exchanges and cap oversized messages.
        return exchanges
            .takeLast(maxExchanges)
            .flatMap { (userMsg, assistantMsg) ->
                listOf(
                    userMsg.copy(text = trimMessageText(userMsg.text, maxMessageChars)),
                    assistantMsg.copy(text = trimMessageText(assistantMsg.text, maxMessageChars))
                )
            }
    }

    private fun trimMessageText(text: String, maxChars: Int): String {
        val trimmed = text.trim()
        if (trimmed.length <= maxChars) return trimmed
        return trimmed.substring(0, maxChars - 1).trimEnd() + "…"
    }
}
