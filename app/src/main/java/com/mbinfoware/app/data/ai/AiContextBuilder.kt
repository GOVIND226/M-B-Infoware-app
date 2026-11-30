package com.mbinfoware.app.data.ai

import com.google.firebase.Timestamp
import com.mbinfoware.app.data.model.BusinessInfo
import com.mbinfoware.app.data.model.CartEntry
import com.mbinfoware.app.data.model.FaqCatalog
import com.mbinfoware.app.data.model.FaqItem
import com.mbinfoware.app.data.model.OrderRecord
import com.mbinfoware.app.data.model.Product
import com.mbinfoware.app.data.model.QuoteRequest
import com.mbinfoware.app.data.model.ServiceTicket
import com.mbinfoware.app.ui.viewmodel.StoreUiState
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class AiIntent {
    GREETING_ONLY,
    STORE_INFO_OR_POLICY,
    PRODUCT_CATALOG,
    PRODUCT_SPECS_OR_COMPARE,
    ORDER_INQUIRY,
    REPAIR_SERVICE,
    CART_CHECKOUT,
    QUOTE_INQUIRY
}

data class AiBuiltContext(
    val contextText: String,
    val intents: Set<AiIntent>,
    val matchedProductCount: Int,
    val charLength: Int = contextText.length,
    val estimatedTokens: Int = AiContextBuilder.estimateTokenCount(contextText)
)

/**
 * Deterministic, intent-driven grounded context builder for M B Infoware's AI assistant.
 *
 * Replaces unconditional full-catalog, full-FAQ, and full-customer dumps with compact,
 * relevant, strictly per-user-isolated factual snapshots designed for fast Gemini prefill
 * while preserving exact pricing, stock, specifications, and customer order/ticket accuracy.
 */
object AiContextBuilder {

    const val MAX_CONTEXT_CHARS: Int = 3_800
    const val MAX_MATCHED_PRODUCTS: Int = 6
    const val MAX_SPEC_PRODUCTS: Int = 3
    const val MAX_BROAD_CATALOG_PRODUCTS: Int = 8
    const val MAX_FAQS: Int = 3
    const val MAX_ORDERS: Int = 5
    const val MAX_TICKETS: Int = 5
    const val MAX_QUOTES: Int = 3

    private val THREAD_LOCAL_DATE_FORMAT = ThreadLocal.withInitial {
        SimpleDateFormat("dd MMM yyyy", Locale.forLanguageTag("en-IN"))
    }

    private val GREETING_WORDS = setOf(
        "hi", "hii", "hiii", "hello", "hey", "helo", "namaste", "namaskar", "kem", "cho",
        "good", "morning", "afternoon", "evening", "thanks", "thank", "thankyou", "thx",
        "ok", "okay", "bye", "shukriya", "dhanyavaad", "dhanyawad", "aabhar", "aabhaar",
        "હેલો", "હાય", "નમસ્તે", "કેમ", "છો", "આભાર", "થેન્ક્સ", "नमस्ते", "हेलो", "धन्यवाद", "शुक्रिया"
    )

    private val STORE_INFO_KEYWORDS = setOf(
        "hour", "hours", "timing", "timings", "open", "close", "address", "location", "where",
        "shop", "store", "mall", "phone", "call", "whatsapp", "contact", "email", "number",
        "payment", "cod", "cash", "upi", "card", "gst", "tax", "invoice", "shipping", "delivery",
        "dispatch", "express", "free", "policy", "warranty", "genuine", "original", "sign",
        "login", "account", "privacy", "surendranagar", "storefront", "pickup", "counter",
        // Hindi / Hinglish
        "dukan", "samay", "kab", "khulta", "pata", "kidhar", "kahan", "bhugtan", "paise",
        "दुकान", "समय", "पता", "कहां", "पेमेंट", "कैश", "डिलीवरी", "शिपिंग",
        // Gujarati
        "દુકાન", "સમય", "સરનામું", "ક્યાં", "પેમેન્ટ", "કેશ", "ડિલિવરી", "ફોન"
    )

    private val PRODUCT_KEYWORDS = setOf(
        "product", "products", "catalog", "catalogue", "buy", "recommend", "suggest", "best",
        "cheap", "cheapest", "budget", "affordable", "under", "below", "between", "price",
        "prices", "cost", "rate", "mrp", "discount", "offer", "stock", "available", "availability",
        "in-stock", "printer", "printers", "ink", "toner", "cartridge", "bottle", "laser",
        "laserjet", "inkjet", "megatank", "tank", "pixma", "canon", "hp", "epson", "brother",
        "samsung", "dell", "logitech", "charger", "adapter", "mouse", "accessory", "accessories",
        "usb", "usbc", "usb-c", "wifi", "wi-fi", "wireless", "scanner", "scan", "copy", "print",
        "home", "office", "student", "business", "sku", "model", "g3000", "m404n", "m404",
        "12a", "q2612a", "gi790", "gi-790", "mx3s", "mx", "65w", "xps", "cmyk",
        // Hindi / Hinglish
        "bhav", "kimat", "keemat", "daam", "dam", "sasta", "sabse", "chahiye", "lena", "kharidna",
        "milta", "milega", "dikhana", "dikhao", "konsa", "kaunsa", "accha", "acha", "batao",
        "कीमत", "किमत", "दाम", "भाव", "प्रिंटर", "टोनर", "इंक", "चार्जर", "माउस", "सस्ता", "स्टॉक",
        // Gujarati
        "ભાવ", "કિંમત", "પ્રિન્ટર", "પિન્ટર", "ટોનર", "ઇંક", "ચાર્જર", "માઉસ", "સ્ટોક", "સસ્તું", "સારું", "બતાવો"
    )

    private val SPECS_OR_COMPARE_KEYWORDS = setOf(
        "spec", "specs", "specification", "specifications", "feature", "features", "detail",
        "details", "compare", "comparison", "difference", "diff", "vs", "versus", "better",
        "speed", "ppm", "dpi", "yield", "pages", "watt", "wattage", "battery", "connectivity",
        "compatible", "compatibility", "ethernet", "duplex", "bluetooth", "duty", "cycle",
        "warranty", "sensor", "weight", "size", "color", "colour", "mono", "monochrome",
        // Hindi / Gujarati
        "tulna", "fark", "antar", "तुलना", "फर्क", "अंतर", "ખાસિયત", "સરખામણી", "તફાવત", "વિગત"
    )

    private val ORDER_KEYWORDS = setOf(
        "order", "orders", "ordered", "track", "tracking", "status", "shipment", "shipped",
        "delivered", "delivery", "invoice", "bill", "receipt", "cancel", "cancelled", "mbi",
        "latest", "recent", "my", "placed", "package", "dispatch",
        // Hindi / Gujarati
        "ऑर्डर", "आर्डर", "ट्रैक", "स्टेटस", "बिल", "ઓર્ડર", "ટ્રેક", "સ્ટેટસ", "બિલ"
    )

    private val REPAIR_KEYWORDS = setOf(
        "repair", "repairs", "service", "servicing", "ticket", "tickets", "fix", "broken",
        "issue", "problem", "jam", "jamming", "paper", "error", "not", "working", "technician",
        "maintenance", "srv", "head", "nozzle", "drum", "pickup", "drop",
        // Hindi / Gujarati
        "kharab", "thik", "marammat", "रिपेयर", "सर्विस", "खराब", "ટિકિટ", "રિપેર", "સર્વિસ", "ખરાબ"
    )

    private val CART_KEYWORDS = setOf(
        "cart", "bag", "basket", "checkout", "subtotal", "grand", "total", "checkout",
        // Hindi / Gujarati
        "कार्ट", "કાર્ટ"
    )

    private val QUOTE_KEYWORDS = setOf(
        "quote", "quotes", "quotation", "bulk", "wholesale", "school", "college", "corporate",
        "quantity", "b2b", "tender",
        // Hindi / Gujarati
        "कोट", "બલ્ક", "ક્વોટ"
    )

    private val FOLLOW_UP_PRONOUNS = setOf(
        "it", "its", "this", "that", "these", "those", "them", "they", "one", "both",
        "first", "second", "iska", "uska", "yeh", "woh", "ye", "wo", "inme", "dono",
        "આ", "તે", "એનો", "એની", "બંને"
    )

    fun buildContext(
        userQuestion: String,
        history: List<AiChatMessage>,
        state: StoreUiState,
        currentUserId: String = state.userProfile?.userId.orEmpty()
    ): AiBuiltContext {
        val cleanQuestion = userQuestion.trim()
        val questionTokens = tokenize(cleanQuestion)
        val intents = classifyIntents(cleanQuestion, questionTokens, history)

        // Isolate customer-scoped records strictly to currentUserId (fail-closed when blank).
        val scopedOrders = scopeOrders(state.orders, currentUserId)
        val scopedTickets = scopeTickets(state.serviceTickets, currentUserId)
        val scopedQuotes = scopeQuotes(state.quotes, currentUserId)
        val scopedProfile = if (currentUserId.isBlank()) {
            null
        } else {
            state.userProfile?.takeIf { it.userId.isNotBlank() && it.userId == currentUserId }
        }

        // Fast path for pure greetings/thanks: ultra-small grounded header only.
        if (intents == setOf(AiIntent.GREETING_ONLY)) {
            val customerFirstName = scopedProfile?.name?.trim()?.substringBefore(" ")?.ifBlank { null }
            val text = buildString {
                appendLine("Store: ${BusinessInfo.NAME} (Est. ${BusinessInfo.ESTABLISHED}, ${BusinessInfo.ADDRESS_SHORT}) | Phone: ${BusinessInfo.PHONE_DISPLAY} | Hours: ${BusinessInfo.HOURS} | COD only.")
                if (customerFirstName != null) {
                    appendLine("Customer: $customerFirstName")
                }
                appendLine("Catalog: ${state.products.size} live items (Printers, Toner & Ink, Accessories) + Printer Repair.")
            }.trimEnd()
            return AiBuiltContext(
                contextText = text,
                intents = intents,
                matchedProductCount = 0
            )
        }

        var matchedProductCount = 0
        val contextBuilder = StringBuilder(1024)

        // 1. Always include compact store header (~260 chars).
        contextBuilder.appendStoreHeader(compact = AiIntent.STORE_INFO_OR_POLICY !in intents)

        // 2. Relevant products (compact or detailed depending on intent).
        if (AiIntent.PRODUCT_CATALOG in intents || AiIntent.PRODUCT_SPECS_OR_COMPARE in intents) {
            val isSpecOrCompare = AiIntent.PRODUCT_SPECS_OR_COMPARE in intents
            val effectiveQuery = buildEffectiveProductQuery(cleanQuestion, questionTokens, history)
            val rankedProducts = rankProductsForQuery(
                query = effectiveQuery,
                rawQuestion = cleanQuestion,
                products = state.products,
                recentHistory = history
            )
            matchedProductCount = rankedProducts.products.size

            contextBuilder.appendLine()
            if (rankedProducts.isBroadOverview) {
                contextBuilder.appendLine("=== LIVE CATALOG (${rankedProducts.products.size} of ${state.products.size} items) ===")
            } else {
                contextBuilder.appendLine("=== MATCHED LIVE PRODUCTS (${rankedProducts.products.size} of ${state.products.size} catalog items) ===")
            }
            rankedProducts.products.forEachIndexed { idx, product ->
                val includeSpecs = isSpecOrCompare && idx < MAX_SPEC_PRODUCTS
                contextBuilder.appendProductLine(product, includeFullSpecs = includeSpecs)
            }
            if (!rankedProducts.hadDirectKeywordMatch && state.products.size > rankedProducts.products.size) {
                contextBuilder.appendLine("Note: If customer requested a model not listed above, state it is not listed in the app and suggest ${BusinessInfo.PHONE_DISPLAY} or custom quote.")
            }
        }

        // 3. Matching FAQs only when store/policy/repair/quote info is relevant.
        if (AiIntent.STORE_INFO_OR_POLICY in intents || AiIntent.REPAIR_SERVICE in intents || AiIntent.QUOTE_INQUIRY in intents) {
            val relevantFaqs = selectRelevantFaqs(questionTokens, intents)
            if (relevantFaqs.isNotEmpty()) {
                contextBuilder.appendLine()
                contextBuilder.appendLine("=== RELEVANT STORE FAQS ===")
                relevantFaqs.forEach { faq ->
                    contextBuilder.appendLine("Q: ${faq.question} A: ${faq.answer}")
                }
            }
        }

        // 4. Customer-specific sections ONLY when asked (or scoped compactly).
        val needsCustomerSection = AiIntent.ORDER_INQUIRY in intents ||
            AiIntent.REPAIR_SERVICE in intents ||
            AiIntent.CART_CHECKOUT in intents ||
            AiIntent.QUOTE_INQUIRY in intents ||
            (AiIntent.STORE_INFO_OR_POLICY in intents && questionTokens.any { it in setOf("address", "delivery", "account", "profile") })

        if (needsCustomerSection) {
            contextBuilder.appendLine()
            contextBuilder.appendLine("=== SIGNED-IN CUSTOMER CONTEXT (PRIVATE) ===")
            contextBuilder.appendLine("Customer: ${scopedProfile?.name?.ifBlank { "Customer" } ?: "Customer"}")

            if (AiIntent.CART_CHECKOUT in intents || AiIntent.ORDER_INQUIRY in intents) {
                state.primaryAddress?.let { addr ->
                    contextBuilder.appendLine("Default Address: ${addr.label} - ${addr.street}, ${addr.city} ${addr.pincode}")
                } ?: contextBuilder.appendLine("Default Address: Not saved yet (Account -> Manage Profile).")
            } else if (AiIntent.STORE_INFO_OR_POLICY in intents && questionTokens.any { it in setOf("address", "delivery") }) {
                state.primaryAddress?.let { addr ->
                    contextBuilder.appendLine("Delivery Area: ${addr.city} (${addr.pincode})")
                } ?: contextBuilder.appendLine("Delivery Area: Not saved yet.")
            }

            if (AiIntent.CART_CHECKOUT in intents) {
                contextBuilder.appendCartSummary(state.cartItems, state)
            }

            if (AiIntent.ORDER_INQUIRY in intents) {
                contextBuilder.appendOrderSummary(scopedOrders, cleanQuestion)
            }

            if (AiIntent.REPAIR_SERVICE in intents) {
                contextBuilder.appendTicketSummary(scopedTickets, cleanQuestion)
            }

            if (AiIntent.QUOTE_INQUIRY in intents) {
                contextBuilder.appendQuoteSummary(scopedQuotes)
            }
        }

        val finalText = truncateToBudget(contextBuilder.toString().trimEnd(), MAX_CONTEXT_CHARS)
        return AiBuiltContext(
            contextText = finalText,
            intents = intents,
            matchedProductCount = matchedProductCount
        )
    }

    internal fun classifyIntents(
        cleanQuestion: String,
        tokens: Set<String>,
        history: List<AiChatMessage>
    ): Set<AiIntent> {
        val lower = cleanQuestion.lowercase(Locale.ROOT)
        val result = linkedSetOf<AiIntent>()

        val hasStoreInfo = matchesAnyKeyword(tokens, STORE_INFO_KEYWORDS)
        val hasSpecsOrCompare = matchesAnyKeyword(tokens, SPECS_OR_COMPARE_KEYWORDS) ||
            lower.contains("compare") || lower.contains(" vs ")
        val hasRepair = matchesAnyKeyword(tokens, REPAIR_KEYWORDS) || lower.contains("srv-")
        val hasCart = matchesAnyKeyword(tokens, CART_KEYWORDS)
        val hasQuote = matchesAnyKeyword(tokens, QUOTE_KEYWORDS)

        // Shopping cues distinguish buying/pricing a printer from repairing an existing printer.
        val hasShoppingCue = matchesAnyKeyword(tokens, SHOPPING_CUES) ||
            hasSpecsOrCompare ||
            extractBudgetRupees(lower) != null
        val rawProductMatch = matchesAnyKeyword(tokens, PRODUCT_KEYWORDS) || hasShoppingCue
        val hasProduct = rawProductMatch && (!hasRepair || hasShoppingCue)

        val hasPersonalCue = tokens.any { it in setOf("my", "mine", "latest", "recent", "last", "mera", "meri", "મારો", "મારા", "मेरा", "मेरी") }
        val explicitOrderTerm = matchesAnyKeyword(
            tokens,
            setOf("order", "orders", "ordered", "track", "tracking", "shipment", "shipped", "delivered", "cancel", "cancelled", "mbi", "ऑर्डर", "आर्डर", "ट्रैक", "ઓર્ડર", "ટ્રેક")
        ) || lower.contains("mbi-")
        val personalInvoiceOrStatus = hasPersonalCue && matchesAnyKeyword(
            tokens,
            setOf("invoice", "bill", "receipt", "status", "delivery", "स्टेटस", "बिल", "સ્ટેટસ", "બિલ")
        ) && !hasRepair

        if (hasStoreInfo) result.add(AiIntent.STORE_INFO_OR_POLICY)
        if (hasProduct) result.add(AiIntent.PRODUCT_CATALOG)
        if (hasSpecsOrCompare) result.add(AiIntent.PRODUCT_SPECS_OR_COMPARE)
        if (explicitOrderTerm || personalInvoiceOrStatus) {
            result.add(AiIntent.ORDER_INQUIRY)
        }
        if (hasRepair) result.add(AiIntent.REPAIR_SERVICE)
        if (hasCart) result.add(AiIntent.CART_CHECKOUT)
        if (hasQuote) result.add(AiIntent.QUOTE_INQUIRY)

        // Check for pure greetings/thanks when no domain intent matched.
        if (result.isEmpty()) {
            val nonGreetingTokens = tokens.filterNot { it in GREETING_WORDS }
            if (tokens.isNotEmpty() && nonGreetingTokens.isEmpty() && cleanQuestion.length <= 45) {
                return setOf(AiIntent.GREETING_ONLY)
            }

            // Follow-up continuation from recent history (e.g. "what about its warranty?" / "price?").
            val isFollowUp = matchesAnyKeyword(tokens, FOLLOW_UP_PRONOUNS) || cleanQuestion.length <= 40
            if (isFollowUp && history.isNotEmpty()) {
                val recent = history.takeLast(2)
                if (recent.any { it.matchedProductIds.isNotEmpty() }) {
                    result.add(AiIntent.PRODUCT_CATALOG)
                } else {
                    val prevTokens = tokenize(recent.joinToString(" ") { it.text })
                    if (matchesAnyKeyword(prevTokens, PRODUCT_KEYWORDS)) result.add(AiIntent.PRODUCT_CATALOG)
                    if (matchesAnyKeyword(prevTokens, ORDER_KEYWORDS)) result.add(AiIntent.ORDER_INQUIRY)
                    if (matchesAnyKeyword(prevTokens, REPAIR_KEYWORDS)) result.add(AiIntent.REPAIR_SERVICE)
                    if (matchesAnyKeyword(prevTokens, CART_KEYWORDS)) result.add(AiIntent.CART_CHECKOUT)
                }
            }
        }

        // Safe grounded fallback for ambiguous queries: include compact catalog + store info.
        if (result.isEmpty()) {
            result.add(AiIntent.PRODUCT_CATALOG)
            result.add(AiIntent.STORE_INFO_OR_POLICY)
        }

        return result
    }

    private val SHOPPING_CUES = setOf(
        "buy", "recommend", "suggest", "best", "cheap", "cheapest", "budget", "affordable",
        "price", "prices", "cost", "rate", "mrp", "discount", "offer", "stock", "available",
        "toner", "ink", "cartridge", "charger", "adapter", "mouse", "accessories", "new",
        "bhav", "kimat", "keemat", "daam", "sasta", "lena", "kharidna",
        "कीमत", "किमत", "दाम", "भाव", "टोनर", "इंक", "चार्जर", "माउस", "सस्ता", "स्टॉक",
        "ભાવ", "કિંમત", "ટોનર", "ઇંક", "ચાર્જર", "માઉસ", "સ્ટોક", "સસ્તું"
    )

    private fun matchesAnyKeyword(tokens: Set<String>, keywords: Set<String>): Boolean {
        for (tok in tokens) {
            if (tok in keywords) return true
            // Handle inflected Gujarati/Hindi words (e.g., "પ્રિન્ટરનો" matching "પ્રિન્ટર").
            if (tok.length >= 4 && tok.any { it.code > 127 }) {
                if (keywords.any { kw -> kw.length >= 3 && kw.any { it.code > 127 } && tok.startsWith(kw) }) {
                    return true
                }
            }
        }
        return false
    }

    private data class RankedProductsResult(
        val products: List<Product>,
        val hadDirectKeywordMatch: Boolean,
        val isBroadOverview: Boolean
    )

    private fun buildEffectiveProductQuery(
        rawQuestion: String,
        questionTokens: Set<String>,
        history: List<AiChatMessage>
    ): String {
        val hasDirectProductTerms = questionTokens.any { it !in FOLLOW_UP_PRONOUNS && it !in GREETING_WORDS && it.length >= 2 }
        if (hasDirectProductTerms && questionTokens.none { it in FOLLOW_UP_PRONOUNS }) {
            return rawQuestion
        }
        val recentText = history.takeLast(2).joinToString(" ") { it.text.take(180) }
        return "$rawQuestion $recentText".trim()
    }

    private fun rankProductsForQuery(
        query: String,
        rawQuestion: String,
        products: List<Product>,
        recentHistory: List<AiChatMessage>
    ): RankedProductsResult {
        if (products.isEmpty()) {
            return RankedProductsResult(emptyList(), hadDirectKeywordMatch = false, isBroadOverview = false)
        }

        val activeProducts = products.filter { it.active }.ifEmpty { products }
        val lower = query.lowercase(Locale.ROOT)
        val rawLower = rawQuestion.lowercase(Locale.ROOT)
        val queryTokens = tokenize(lower)
        val budget = extractBudgetRupees(rawLower)
        val recentMatchedIds = recentHistory.takeLast(3).flatMap { it.matchedProductIds }.toSet()

        val inferredCategory = inferCategory(queryTokens)
        val isBroadBrowse = rawLower.contains("all ") ||
            rawLower.contains("list") ||
            rawLower.contains("show ") ||
            rawLower.contains("compare") ||
            rawLower.contains("best ") ||
            rawLower.contains("recommend") ||
            rawLower.contains("suggest") ||
            rawLower.contains("options") ||
            rawLower.contains("price") ||
            rawLower.contains("prices") ||
            rawLower.contains("ભાવ") ||
            rawLower.contains("कीमत")

        val scored = activeProducts.map { product ->
            var score = 0
            val nameLower = product.nameLower.ifBlank { product.name.lowercase(Locale.ROOT) }
            val skuLower = product.sku.lowercase(Locale.ROOT)
            val catLower = product.category.lowercase(Locale.ROOT)
            val specBlob = "${product.shortSpec} ${product.specs.joinToString(" ")}".lowercase(Locale.ROOT)

            // Exact or phrase match via existing Product.matchesSearchQuery
            if (rawQuestion.length >= 3 && product.matchesSearchQuery(rawQuestion)) {
                score += 60
            }
            if (skuLower.isNotBlank() && lower.contains(skuLower)) {
                score += 90
            }
            if (nameLower.isNotBlank() && lower.contains(nameLower)) {
                score += 80
            }

            // Token-level overlap against name, SKU, searchTokens, category, and specs
            val nameWords = tokenize(nameLower)
            for (tok in queryTokens) {
                if (tok.length < 2) continue
                when {
                    tok in nameWords -> score += 25
                    skuLower.contains(tok) && tok.length >= 3 -> score += 22
                    product.searchTokens.any { it == tok } -> score += 16
                    product.searchTokens.any { it.startsWith(tok) && tok.length >= 3 } -> score += 10
                    specBlob.contains(tok) && tok.length >= 3 -> score += 8
                }
            }

            if (inferredCategory != null && catLower.equals(inferredCategory, ignoreCase = true)) {
                score += 18
            }

            if (budget != null) {
                if (product.price <= budget) {
                    score += 15
                } else {
                    score -= 10
                }
            }

            if (product.id in recentMatchedIds) {
                score += 20
            }

            product to score
        }

        val positiveMatches = scored
            .filter { it.second > 0 }
            .sortedWith(
                compareByDescending<Pair<Product, Int>> { it.second }
                    .thenByDescending { it.first.stock > 0L }
                    .thenByDescending { it.first.featured }
                    .thenByDescending { it.first.rating }
            )

        if (positiveMatches.isNotEmpty()) {
            val limit = if (isBroadBrowse) MAX_BROAD_CATALOG_PRODUCTS else MAX_MATCHED_PRODUCTS
            return RankedProductsResult(
                products = positiveMatches.take(limit).map { it.first },
                hadDirectKeywordMatch = true,
                isBroadOverview = isBroadBrowse
            )
        }

        // No direct keyword match: return compact featured/in-stock overview so model stays grounded.
        val fallback = activeProducts
            .sortedWith(
                compareByDescending<Product> { it.featured }
                    .thenByDescending { it.stock > 0L }
                    .thenByDescending { it.rating }
            )
            .take(MAX_MATCHED_PRODUCTS)

        return RankedProductsResult(
            products = fallback,
            hadDirectKeywordMatch = false,
            isBroadOverview = true
        )
    }

    private fun inferCategory(tokens: Set<String>): String? {
        return when {
            matchesAnyKeyword(tokens, setOf("toner", "ink", "cartridge", "bottle", "cmyk", "q2612a", "12a", "gi790", "टोनर", "इंक", "ટોનર", "ઇંક")) ->
                "Toner & Ink"
            matchesAnyKeyword(tokens, setOf("charger", "adapter", "mouse", "accessory", "accessories", "dell", "logitech", "usb", "usbc", "चार्जर", "माउस", "ચાર્જર", "માઉસ")) ->
                "Accessories"
            matchesAnyKeyword(tokens, setOf("printer", "printers", "laser", "laserjet", "inkjet", "pixma", "megatank", "scanner", "print", "प्रिंटर", "પ્રિન્ટર", "પિન્ટર")) ->
                "Printers"
            else -> null
        }
    }

    private fun selectRelevantFaqs(tokens: Set<String>, intents: Set<AiIntent>): List<FaqItem> {
        val scored = FaqCatalog.items.map { faq ->
            val faqTokens = tokenize("${faq.category} ${faq.question} ${faq.answer}")
            var score = tokens.count { it.length >= 3 && it in faqTokens } * 10
            if (AiIntent.REPAIR_SERVICE in intents && faq.category.contains("Service", ignoreCase = true)) score += 25
            if (AiIntent.QUOTE_INQUIRY in intents && faq.category.contains("Quote", ignoreCase = true)) score += 25
            if (AiIntent.ORDER_INQUIRY in intents && faq.category.contains("Orders", ignoreCase = true)) score += 15
            faq to score
        }.filter { it.second > 0 }
            .sortedByDescending { it.second }
            .take(MAX_FAQS)
            .map { it.first }

        return if (scored.isNotEmpty()) {
            scored
        } else if (AiIntent.STORE_INFO_OR_POLICY in intents) {
            FaqCatalog.items.take(2)
        } else {
            emptyList()
        }
    }

    private fun StringBuilder.appendStoreHeader(compact: Boolean) {
        appendLine("=== M B INFOWARE STORE ===")
        appendLine("Store: ${BusinessInfo.NAME} (Est. ${BusinessInfo.ESTABLISHED}) | ${BusinessInfo.ADDRESS_SHORT} | Phone/WhatsApp: ${BusinessInfo.PHONE_DISPLAY}")
        appendLine("Hours: ${BusinessInfo.HOURS} | Payment: Cash on Delivery ONLY | Tax/Shipping: Listed prices include 18% GST; Free shipping >= ₹5,000 taxable value else ₹149; 25-min Surendranagar express dispatch.")
        if (!compact) {
            appendLine("Full Address: ${BusinessInfo.ADDRESS_FULL} | Email: ${BusinessInfo.EMAIL}")
            appendLine("Printer Repair: HP, Canon, Epson, Brother, Samsung ink-tank & laser printers (bookable in Repair tab).")
        }
    }

    private fun StringBuilder.appendProductLine(product: Product, includeFullSpecs: Boolean) {
        val stockText = if (product.stock > 0) "${product.stock} in stock" else "OUT OF STOCK"
        val mrpText = if (product.discountPercent > 0) {
            "${product.discountPercent}% off MRP ${formatInrFast(product.mrp)}"
        } else {
            "MRP ${formatInrFast(product.mrp)}"
        }
        appendLine(
            "- ${product.name} [SKU: ${product.sku}] | ${product.category} | Price: ${formatInrFast(product.price)} ($mrpText) | $stockText | Dispatch: ${product.dispatchLabel} | Rating: ${product.rating}/5 (${product.reviewCount}) | ${product.shortSpec}"
        )
        if (includeFullSpecs) {
            if (product.specs.isNotEmpty()) {
                appendLine("  Specs: ${product.specs.joinToString("; ")}")
            }
            if (product.description.isNotBlank()) {
                appendLine("  Details: ${product.description.take(150)}")
            }
        }
    }

    private fun StringBuilder.appendCartSummary(cartItems: List<CartEntry>, state: StoreUiState) {
        if (cartItems.isEmpty()) {
            appendLine("Cart: Empty")
        } else {
            val itemsSummary = cartItems.joinToString("; ") {
                "${it.productName} x${it.quantity} (${formatInrFast(it.lineTotal)})"
            }
            appendLine(
                "Cart (${state.cartCount} items): $itemsSummary | Subtotal: ${formatInrFast(state.cartSubtotal)} | GST (18%): ${formatInrFast(state.cartGst)} | Shipping: ${formatInrFast(state.cartShipping)} | Grand Total: ${formatInrFast(state.cartGrandTotal)}"
            )
        }
    }

    private fun StringBuilder.appendOrderSummary(orders: List<OrderRecord>, cleanQuestion: String) {
        if (orders.isEmpty()) {
            appendLine("Orders: None placed yet.")
            return
        }
        val lower = cleanQuestion.lowercase(Locale.ROOT)
        val matched = orders.filter { it.orderNumber.isNotBlank() && lower.contains(it.orderNumber.lowercase(Locale.ROOT)) }
        val selected = if (matched.isNotEmpty()) matched else orders.take(MAX_ORDERS)
        appendLine("Orders (${orders.size} total, showing ${selected.size}):")
        selected.forEach { order ->
            appendLine(
                "- ${order.orderNumber} | Status: ${order.status} | Total: ${formatInrFast(order.total)} (${order.paymentMethod}) | Items: ${order.itemsSummary.take(120)} | Date: ${formatDateFast(order.createdAt)}"
            )
        }
    }

    private fun StringBuilder.appendTicketSummary(tickets: List<ServiceTicket>, cleanQuestion: String) {
        if (tickets.isEmpty()) {
            appendLine("Repair Tickets: None submitted yet (can book in the Repair tab).")
            return
        }
        val lower = cleanQuestion.lowercase(Locale.ROOT)
        val matched = tickets.filter { it.ticketNumber.isNotBlank() && lower.contains(it.ticketNumber.lowercase(Locale.ROOT)) }
        val selected = if (matched.isNotEmpty()) matched else tickets.take(MAX_TICKETS)
        appendLine("Repair Tickets (${tickets.size} total, showing ${selected.size}):")
        selected.forEach { t ->
            appendLine(
                "- ${t.ticketNumber} | Device: ${t.deviceModel} | Status: ${t.status} | Priority: ${t.priority} | Issue: ${t.issueDescription.take(90)}"
            )
        }
    }

    private fun StringBuilder.appendQuoteSummary(quotes: List<QuoteRequest>) {
        if (quotes.isEmpty()) {
            appendLine("Bulk Quotes: None requested yet.")
            return
        }
        appendLine("Recent Quotes (${quotes.size} total):")
        quotes.take(MAX_QUOTES).forEach { q ->
            appendLine("- ${q.productName} (Qty ${q.quantity}) | Status: ${q.status}")
        }
    }

    private fun scopeOrders(orders: List<OrderRecord>, currentUserId: String): List<OrderRecord> {
        if (currentUserId.isBlank()) return emptyList()
        return orders.filter { it.userId.isNotBlank() && it.userId == currentUserId }
    }

    private fun scopeTickets(tickets: List<ServiceTicket>, currentUserId: String): List<ServiceTicket> {
        if (currentUserId.isBlank()) return emptyList()
        return tickets.filter { it.userId.isNotBlank() && it.userId == currentUserId }
    }

    private fun scopeQuotes(quotes: List<QuoteRequest>, currentUserId: String): List<QuoteRequest> {
        if (currentUserId.isBlank()) return emptyList()
        return quotes.filter { it.userId.isNotBlank() && it.userId == currentUserId }
    }

    internal fun tokenize(text: String): Set<String> {
        if (text.isBlank()) return emptySet()
        val out = linkedSetOf<String>()
        val sb = StringBuilder()
        for (ch in text.lowercase(Locale.ROOT)) {
            val type = Character.getType(ch)
            val isWordChar = Character.isLetterOrDigit(ch) ||
                type == Character.NON_SPACING_MARK.toInt() ||
                type == Character.COMBINING_SPACING_MARK.toInt()
            if (isWordChar) {
                sb.append(ch)
            } else if (sb.isNotEmpty()) {
                out.add(sb.toString())
                sb.setLength(0)
            }
        }
        if (sb.isNotEmpty()) out.add(sb.toString())
        return out
    }

    private val BUDGET_REGEX = Regex("(?:under|below|within|upto|up to|budget|max|less than|₹|rs\\.?|inr)\\s*([0-9][0-9,]{2,6})(k)?")

    internal fun extractBudgetRupees(lowerText: String): Long? {
        val match = BUDGET_REGEX.find(lowerText) ?: return null
        val digits = match.groupValues[1].replace(",", "").toLongOrNull() ?: return null
        val isK = match.groupValues[2].equals("k", ignoreCase = true)
        return if (isK) digits * 1_000L else digits
    }

    private fun truncateToBudget(text: String, maxChars: Int): String {
        if (text.length <= maxChars) return text
        val cutIndex = text.lastIndexOf('\n', maxChars - 1)
        val safeEnd = if (cutIndex > maxChars / 2) cutIndex else maxChars
        return text.substring(0, safeEnd).trimEnd()
    }

    /**
     * Allocation-light Indian Rupee formatter (`₹13,499`, `₹1,25,000`) avoiding per-item
     * `NumberFormat.getCurrencyInstance` allocations during context assembly.
     */
    fun formatInrFast(amount: Long): String {
        val negative = amount < 0L
        val digits = kotlin.math.abs(amount).toString()
        val len = digits.length
        if (len <= 3) {
            return if (negative) "-₹$digits" else "₹$digits"
        }
        val sb = StringBuilder(len + 5)
        if (negative) sb.append('-')
        sb.append('₹')
        val firstGroupLen = (len - 3) % 2
        var idx = 0
        if (firstGroupLen > 0) {
            sb.append(digits, 0, firstGroupLen)
            sb.append(',')
            idx = firstGroupLen
        }
        while (idx < len - 3) {
            sb.append(digits, idx, idx + 2)
            sb.append(',')
            idx += 2
        }
        sb.append(digits, len - 3, len)
        return sb.toString()
    }

    private fun formatDateFast(timestamp: Timestamp?): String {
        val date = timestamp?.toDate() ?: Date()
        return THREAD_LOCAL_DATE_FORMAT.get()?.format(date) ?: ""
    }

    /**
     * Rough character-to-token heuristic (~4 chars per token for mixed English/Indic text)
     * used purely for local telemetry/budgeting when SDK `usageMetadata` is not yet returned.
     */
    fun estimateTokenCount(text: String): Int =
        if (text.isEmpty()) 0 else ((text.length + 3) / 4)
}
