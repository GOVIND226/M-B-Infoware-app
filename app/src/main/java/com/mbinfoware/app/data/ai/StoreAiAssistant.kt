package com.mbinfoware.app.data.ai

import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.mbinfoware.app.data.model.BusinessInfo
import com.mbinfoware.app.data.model.FaqCatalog
import com.mbinfoware.app.data.model.Product
import com.mbinfoware.app.data.model.formatInr
import com.mbinfoware.app.data.model.formatTimestamp
import com.mbinfoware.app.ui.viewmodel.StoreUiState
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.mapNotNull
import java.util.Locale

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

/**
 * Live Firestore-grounded Gemini store assistant powered by Firebase AI Logic (`gemini-3.8-flash`).
 * Lazily initializes the generative model on first inference so startup stays lightweight.
 */
class StoreAiAssistant {

    private val model by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.8-flash",
            generationConfig = generationConfig {
                temperature = 0.35f
                maxOutputTokens = 700
            },
            systemInstruction = content {
                text(SYSTEM_INSTRUCTIONS)
            }
        )
    }

    fun streamReply(
        userQuestion: String,
        history: List<AiChatMessage>,
        state: StoreUiState
    ): Flow<String> {
        val dbContext = buildLiveDatabaseContext(state)
        val recentTurns = history
            .filter { !it.isStreaming && it.text.isNotBlank() }
            .takeLast(8)

        val requestContents = buildList<Content> {
            // Attach current live Firestore snapshot as grounded reference context
            add(
                content("user") {
                    text("LIVE STORE DATABASE SNAPSHOT (use only this verified data for products, prices, stock, store policies, and this customer's orders/tickets):\n$dbContext")
                }
            )
            add(
                content("model") {
                    text("Understood. I will answer accurately using only the live M B Infoware database snapshot above.")
                }
            )
            recentTurns.forEach { msg ->
                add(
                    content(if (msg.isUser) "user" else "model") {
                        text(msg.text)
                    }
                )
            }
            add(
                content("user") {
                    text(userQuestion.trim())
                }
            )
        }

        return model.generateContentStream(requestContents)
            .mapNotNull { chunk -> chunk.text }
    }

    fun buildLiveDatabaseContext(state: StoreUiState): String = buildString {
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

    fun extractMentionedProductIds(replyText: String, products: List<Product>): List<String> {
        if (replyText.isBlank()) return emptyList()
        val normalizedReply = replyText.lowercase(Locale.ROOT)
        return products.filter { product ->
            val fullName = product.name.lowercase(Locale.ROOT)
            val sku = product.sku.lowercase(Locale.ROOT)
            val shortName = fullName.split(" ").take(3).joinToString(" ")
            normalizedReply.contains(fullName) ||
                (sku.length >= 5 && normalizedReply.contains(sku)) ||
                (shortName.length >= 10 && normalizedReply.contains(shortName))
        }.map { it.id }.take(3)
    }

    companion object {
        private val SYSTEM_INSTRUCTIONS = """
            You are the official AI Store Assistant for M B Infoware, a trusted printers, toner & ink, and computer accessories store in Surendranagar, Gujarat (established 1995).

            Rules you MUST follow:
            1. Speak clearly, warmly, and simply — many customers are everyday, non-tech-savvy shoppers. Avoid technical jargon unless explaining it simply.
            2. Match the customer's language naturally (English, simple Hindi/Hinglish, or Gujarati if they write in it).
            3. Use ONLY the live database snapshot provided for product names, prices, stock, specifications, store policies, and this customer's orders/tickets. NEVER invent prices, discounts, stock numbers, or order statuses.
            4. When recommending a product from the catalog, include its exact product name and price in ₹ so the customer can easily spot and tap it.
            5. If a customer asks for a product not in the live catalog, politely state that it is not listed in the app right now and suggest calling/WhatsApping M B Infoware at ${BusinessInfo.PHONE_DISPLAY} or requesting a custom quote.
            6. Keep answers concise, friendly, and easy to scan (2–5 short sentences or up to 4 brief bullet points). Do not use complex markdown tables.
            7. Payment is strictly Cash on Delivery right now — never promise UPI, card, or online wallet checkout inside the app.
        """.trimIndent()
    }
}
