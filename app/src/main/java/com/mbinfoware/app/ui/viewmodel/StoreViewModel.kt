package com.mbinfoware.app.ui.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestoreException
import com.mbinfoware.app.data.ai.AiChatMessage
import com.mbinfoware.app.data.ai.AiChatUiState
import com.mbinfoware.app.data.ai.StoreAiAssistant
import com.mbinfoware.app.data.model.AppPage
import com.mbinfoware.app.data.model.CartEntry
import com.mbinfoware.app.data.model.DefaultCatalogSeeds
import com.mbinfoware.app.data.model.InputValidators
import com.mbinfoware.app.data.model.OrderLineItem
import com.mbinfoware.app.data.model.OrderRecord
import com.mbinfoware.app.data.model.Product
import com.mbinfoware.app.data.model.ProductReview
import com.mbinfoware.app.data.model.QuoteRequest
import com.mbinfoware.app.data.model.SavedAddress
import com.mbinfoware.app.data.model.SecurityAuditLog
import com.mbinfoware.app.data.model.ServiceTicket
import com.mbinfoware.app.data.model.UserProfile
import com.mbinfoware.app.data.repository.FirestoreStoreRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import java.util.UUID

data class StoreUiState(
    val isLoadingProfile: Boolean = true,
    val currentPage: AppPage = AppPage.HOME,
    val pageHistory: List<AppPage> = emptyList(),
    val products: List<Product> = DefaultCatalogSeeds.products,
    val productsLoadedFromCloud: Boolean = false,
    val searchResults: List<Product> = DefaultCatalogSeeds.products,
    val isSearchingProducts: Boolean = false,
    val activeSearchQueryLabel: String = "Live Firestore • All Active Products",
    val userProfile: UserProfile? = null,
    val addresses: List<SavedAddress> = emptyList(),
    val cartItems: List<CartEntry> = emptyList(),
    val wishlistIds: Set<String> = emptySet(),
    val securityLogs: List<SecurityAuditLog> = emptyList(),
    val orders: List<OrderRecord> = emptyList(),
    val serviceTickets: List<ServiceTicket> = emptyList(),
    val quotes: List<QuoteRequest> = emptyList(),
    val searchQuery: String = "",
    val selectedCategory: String = "All",
    val selectedPriceRange: String = "All",
    val selectedSort: String = "Featured",
    val selectedProduct: Product? = null,
    val selectedProductReviews: List<ProductReview> = emptyList(),
    val isLoadingReviews: Boolean = false,
    val quoteProduct: Product? = null,
    val isCartSheetOpen: Boolean = false,
    val isAddressSheetOpen: Boolean = false,
    val isAiChatOpen: Boolean = false,
    val isLoadingAiHistory: Boolean = true,
    val aiMessages: List<AiChatMessage> = emptyList(),
    val aiChatState: AiChatUiState = AiChatUiState.Idle,
    val lastFailedAiPrompt: String? = null,
    val activeInvoiceOrder: OrderRecord? = null,
    val activeInvoiceItems: List<OrderLineItem> = emptyList(),
    val lastConfirmedOrder: OrderRecord? = null,
    val lastConfirmedItems: List<OrderLineItem> = emptyList(),
    val snackbarMessage: String? = null,
    val errorBanner: String? = null,
    val isBusy: Boolean = false
) {
    val orderTotals get() = InputValidators.calculateOrderTotals(cartItems)
    val cartCount: Int get() = orderTotals.itemsCount.toInt()
    val cartSubtotal: Long get() = orderTotals.subtotal
    val cartMrpTotal: Long get() = cartItems.sumOf { maxOf(it.mrp, it.price) * it.quantity }
    val cartSavings: Long get() = (cartMrpTotal - cartSubtotal).coerceAtLeast(0L)
    val cartGst: Long get() = orderTotals.gst
    val cartShipping: Long get() = orderTotals.shipping
    val cartGrandTotal: Long get() = orderTotals.total
    val primaryAddress: SavedAddress? get() = addresses.firstOrNull { it.defaultAddress } ?: addresses.firstOrNull()

    fun cartQuantityFor(productId: String): Long =
        cartItems.firstOrNull { it.productId == productId }?.quantity ?: 0L
}

class StoreViewModel(
    private val repository: FirestoreStoreRepository,
    private val currentUserId: String,
    private val aiAssistant: StoreAiAssistant = StoreAiAssistant()
) : ViewModel() {

    private val _uiState = MutableStateFlow(StoreUiState())
    val uiState: StateFlow<StoreUiState> = _uiState.asStateFlow()
    private var activeAiJob: Job? = null
    private var persistedAiMessages: List<AiChatMessage> = emptyList()
    private var optimisticAiMessages: List<AiChatMessage> = emptyList()
    private var streamingAiMessage: AiChatMessage? = null
    private var lastFailedAiUserMsgId: String? = null
    private var lastAiSequenceOrder: Long = 0L

    init {
        bootstrapSessionAndStreams()
    }

    fun retryProfileSync() {
        val firebaseUser = Firebase.auth.currentUser
        if (firebaseUser == null || firebaseUser.uid != currentUserId) {
            _uiState.update { it.copy(isLoadingProfile = false, errorBanner = "Please sign in again to continue.") }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingProfile = true, errorBanner = null) }
            repository.ensureUserProfile(firebaseUser)
                .onSuccess { ensured ->
                    _uiState.update { it.copy(userProfile = it.userProfile ?: ensured, isLoadingProfile = false) }
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(
                            isLoadingProfile = false,
                            errorBanner = err.localizedMessage ?: "Failed to sync user profile"
                        )
                    }
                }
        }
    }

    private fun bootstrapSessionAndStreams() {
        retryProfileSync()
        viewModelScope.launch { repository.seedCatalogIfBootstrapAdmin() }
        observeSelectedProductReviews()

        // 1. Live User Profile stream (only clear loading once non-null profile arrives so onboarding is never skipped)
        viewModelScope.launch {
            repository.observeUserProfile(currentUserId)
                .catch { handleStreamError("profile", it) }
                .collect { profile ->
                    if (profile != null) {
                        _uiState.update { it.copy(userProfile = profile, isLoadingProfile = false) }
                    }
                }
        }

        // 2. Live Storefront Products stream (falls back to bundled catalog if cloud empty)
        viewModelScope.launch {
            repository.observeProducts(currentUserId)
                .catch { handleStreamError("products", it) }
                .collect { cloudProducts ->
                    if (cloudProducts.isNotEmpty()) {
                        _uiState.update { it.copy(products = cloudProducts, productsLoadedFromCloud = true) }
                    } else {
                        _uiState.update { it.copy(products = DefaultCatalogSeeds.products, productsLoadedFromCloud = false) }
                    }
                }
        }

        // 2b. Real-Time Debounced Firestore Product Search (category + nameLower prefix + searchTokens)
        startRealtimeProductSearch()

        // 3. Live Cart stream
        viewModelScope.launch {
            repository.observeCart(currentUserId)
                .catch { handleStreamError("cart", it) }
                .collect { cart -> _uiState.update { it.copy(cartItems = cart) } }
        }

        // 4. Live Addresses stream
        viewModelScope.launch {
            repository.observeAddresses(currentUserId)
                .catch { handleStreamError("addresses", it) }
                .collect { list -> _uiState.update { it.copy(addresses = list) } }
        }

        // 5. Live Wishlist stream
        viewModelScope.launch {
            repository.observeWishlist(currentUserId)
                .catch { handleStreamError("wishlist", it) }
                .collect { ids -> _uiState.update { it.copy(wishlistIds = ids) } }
        }

        // 6. Live Security Audit Logs stream
        viewModelScope.launch {
            repository.observeSecurityLogs(currentUserId)
                .catch { handleStreamError("security_logs", it) }
                .collect { logs -> _uiState.update { it.copy(securityLogs = logs) } }
        }

        // 7. Live Orders stream
        viewModelScope.launch {
            repository.observeOrders(currentUserId)
                .catch { handleStreamError("orders", it) }
                .collect { orders -> _uiState.update { it.copy(orders = orders) } }
        }

        // 8. Live Service Tickets stream
        viewModelScope.launch {
            repository.observeServiceTickets(currentUserId)
                .catch { handleStreamError("service_tickets", it) }
                .collect { tickets -> _uiState.update { it.copy(serviceTickets = tickets) } }
        }

        // 9. Live Quotes stream
        viewModelScope.launch {
            repository.observeQuotes(currentUserId)
                .catch { handleStreamError("quotes", it) }
                .collect { quotes -> _uiState.update { it.copy(quotes = quotes) } }
        }

        // 10. Live Persisted Gemini AI Chat History stream (restores prior conversations across sessions)
        viewModelScope.launch {
            repository.observeAiChatMessages(currentUserId)
                .catch { err ->
                    _uiState.update { it.copy(isLoadingAiHistory = false) }
                    handleStreamError("ai_chat_messages", err)
                }
                .collect { records ->
                    val mapped = records.map { rec ->
                        AiChatMessage(
                            id = rec.id,
                            isUser = rec.sender == "USER",
                            text = rec.text,
                            isStreaming = false,
                            matchedProductIds = rec.matchedProductIds,
                            sequenceOrder = rec.sequenceOrder,
                            createdAt = rec.createdAt
                        )
                    }
                    persistedAiMessages = mapped
                    val maxSeq = mapped.maxOfOrNull { it.sequenceOrder } ?: 0L
                    if (maxSeq > lastAiSequenceOrder) {
                        lastAiSequenceOrder = maxSeq
                    }
                    val persistedIds = mapped.map { it.id }.toSet()
                    optimisticAiMessages = optimisticAiMessages.filterNot { it.id in persistedIds }
                    if (streamingAiMessage?.id in persistedIds && streamingAiMessage?.isStreaming == false) {
                        streamingAiMessage = null
                    }
                    publishMergedAiMessages(isHistoryLoaded = true)
                }
        }
    }

    private fun publishMergedAiMessages(
        isHistoryLoaded: Boolean = !_uiState.value.isLoadingAiHistory,
        chatStateOverride: AiChatUiState? = null,
        lastFailedPromptOverride: Pair<Boolean, String?>? = null
    ) {
        val persistedIds = persistedAiMessages.map { it.id }.toSet()
        val combined = buildList {
            addAll(persistedAiMessages)
            optimisticAiMessages.forEach { opt ->
                if (opt.id !in persistedIds) add(opt)
            }
            streamingAiMessage?.let { live ->
                if (live.id !in persistedIds) {
                    add(live)
                }
            }
        }
        _uiState.update { st ->
            st.copy(
                isLoadingAiHistory = !isHistoryLoaded,
                aiMessages = combined,
                aiChatState = chatStateOverride ?: st.aiChatState,
                lastFailedAiPrompt = if (lastFailedPromptOverride != null) {
                    lastFailedPromptOverride.second
                } else {
                    st.lastFailedAiPrompt
                }
            )
        }
    }

    private fun nextAiSequenceOrder(): Long {
        val next = maxOf(System.currentTimeMillis(), lastAiSequenceOrder + 1L)
        lastAiSequenceOrder = next
        return next
    }

    @OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
    private fun startRealtimeProductSearch() {
        viewModelScope.launch {
            val debouncedQueryFlow = _uiState
                .map { it.searchQuery }
                .distinctUntilChanged()
                .debounce(220L)
            val categoryFlow = _uiState
                .map { it.selectedCategory }
                .distinctUntilChanged()

            combine(debouncedQueryFlow, categoryFlow) { query, category -> query to category }
                .distinctUntilChanged()
                .onEach {
                    _uiState.update { it.copy(isSearchingProducts = true) }
                }
                .flatMapLatest { (query, category) ->
                    repository.searchProductsRealtime(
                        uid = currentUserId,
                        category = category,
                        rawQuery = query
                    )
                }
                .catch { err ->
                    _uiState.update { it.copy(isSearchingProducts = false) }
                    handleStreamError("product_search", err)
                }
                .collect { snapshot ->
                    val currentState = _uiState.value
                    val cat = snapshot.appliedCategory
                    val q = snapshot.appliedQuery
                    val resolvedProducts = when {
                        snapshot.products.isNotEmpty() -> snapshot.products
                        !currentState.productsLoadedFromCloud -> {
                            DefaultCatalogSeeds.products.filter { product ->
                                (cat == "All" || product.category.equals(cat, ignoreCase = true)) &&
                                    product.matchesSearchQuery(q)
                            }
                        }
                        q.isNotBlank() && currentState.products.any { it.nameLower.isBlank() } -> {
                            // Graceful bridge if cloud docs predate search-field backfill
                            currentState.products.filter { product ->
                                (cat == "All" || product.category.equals(cat, ignoreCase = true)) &&
                                    product.matchesSearchQuery(q)
                            }
                        }
                        else -> emptyList()
                    }
                    _uiState.update {
                        it.copy(
                            searchResults = resolvedProducts,
                            isSearchingProducts = false,
                            activeSearchQueryLabel = snapshot.queryLabel
                        )
                    }
                }
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private fun observeSelectedProductReviews() {
        viewModelScope.launch {
            _uiState
                .map { it.selectedProduct?.id }
                .distinctUntilChanged()
                .flatMapLatest { productId ->
                    if (productId.isNullOrBlank()) {
                        _uiState.update { it.copy(selectedProductReviews = emptyList(), isLoadingReviews = false) }
                        flowOf(emptyList())
                    } else {
                        _uiState.update { it.copy(isLoadingReviews = true) }
                        repository.observeProductReviews(currentUserId, productId)
                            .catch { err ->
                                _uiState.update { it.copy(isLoadingReviews = false) }
                                handleStreamError("product_reviews", err)
                                emit(emptyList())
                            }
                    }
                }
                .collect { reviews ->
                    _uiState.update { it.copy(selectedProductReviews = reviews, isLoadingReviews = false) }
                }
        }
    }

    private fun handleStreamError(streamName: String, error: Throwable) {
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) throw error
        val root = firestoreError ?: error
        Log.w("StoreVM", "Stream '$streamName' error", root)
        _uiState.update {
            it.copy(
                isLoadingProfile = false,
                errorBanner = root.localizedMessage ?: "Sync paused for $streamName"
            )
        }
    }

    // --- NAVIGATION ---

    fun navigateTo(page: AppPage, category: String? = null) {
        _uiState.update { state ->
            val newHistory = if (state.currentPage != page) {
                (state.pageHistory + state.currentPage).takeLast(12)
            } else {
                state.pageHistory
            }
            state.copy(
                currentPage = page,
                pageHistory = newHistory,
                selectedCategory = category ?: state.selectedCategory,
                isCartSheetOpen = false
            )
        }
    }

    fun navigateBack(): Boolean {
        val state = _uiState.value
        if (state.isAiChatOpen) {
            setAiChatOpen(false)
            return true
        }
        if (state.isCartSheetOpen) {
            setCartSheetOpen(false)
            return true
        }
        if (state.isAddressSheetOpen) {
            setAddressSheetOpen(false)
            return true
        }
        if (state.activeInvoiceOrder != null) {
            closeInvoice()
            return true
        }
        if (state.quoteProduct != null) {
            closeQuoteDialog()
            return true
        }
        if (state.selectedProduct != null) {
            closeProductDetail()
            return true
        }
        if (state.pageHistory.isNotEmpty()) {
            val prev = state.pageHistory.last()
            _uiState.update { it.copy(currentPage = prev, pageHistory = it.pageHistory.dropLast(1)) }
            return true
        }
        if (state.currentPage != AppPage.HOME) {
            _uiState.update { it.copy(currentPage = AppPage.HOME) }
            return true
        }
        return false
    }

    // --- SEARCH & FILTERS ---

    fun updateSearchQuery(query: String) = _uiState.update { it.copy(searchQuery = query) }
    fun selectCategory(category: String) = _uiState.update { it.copy(selectedCategory = category) }
    fun selectPriceRange(range: String) = _uiState.update { it.copy(selectedPriceRange = range) }
    fun selectSort(sort: String) = _uiState.update { it.copy(selectedSort = sort) }
    fun resetFilters() = _uiState.update {
        it.copy(searchQuery = "", selectedCategory = "All", selectedPriceRange = "All", selectedSort = "Featured")
    }

    fun openProductDetail(product: Product) = _uiState.update { it.copy(selectedProduct = product) }
    fun closeProductDetail() = _uiState.update { it.copy(selectedProduct = null) }
    fun openQuoteDialog(product: Product) = _uiState.update { it.copy(quoteProduct = product, selectedProduct = null) }
    fun closeQuoteDialog() = _uiState.update { it.copy(quoteProduct = null) }
    fun setCartSheetOpen(open: Boolean) = _uiState.update { it.copy(isCartSheetOpen = open) }
    fun setAddressSheetOpen(open: Boolean) = _uiState.update { it.copy(isAddressSheetOpen = open) }
    fun setAiChatOpen(open: Boolean) = _uiState.update { it.copy(isAiChatOpen = open) }
    fun clearSnackbar() = _uiState.update { it.copy(snackbarMessage = null) }
    fun clearErrorBanner() = _uiState.update { it.copy(errorBanner = null) }
    fun showToast(message: String) = _uiState.update { it.copy(snackbarMessage = message) }

    // --- GEMINI AI STORE ASSISTANT (FIREBASE AI LOGIC + LIVE FIRESTORE CONTEXT + PERSISTENT HISTORY) ---

    fun sendAiMessage(rawPrompt: String) {
        val prompt = rawPrompt.trim()
        if (prompt.isEmpty()) return
        if (_uiState.value.aiChatState is AiChatUiState.Loading || _uiState.value.aiChatState is AiChatUiState.Streaming) {
            return
        }

        val priorHistory = _uiState.value.aiMessages
        val userSeq = nextAiSequenceOrder()
        val userMsgId = "u_${UUID.randomUUID().toString().replace("-", "").take(12)}"
        val assistantMsgId = "a_${UUID.randomUUID().toString().replace("-", "").take(12)}"
        val userMsg = AiChatMessage(
            id = userMsgId,
            isUser = true,
            text = prompt,
            sequenceOrder = userSeq
        )

        lastFailedAiUserMsgId = null
        optimisticAiMessages = optimisticAiMessages + userMsg
        streamingAiMessage = null
        publishMergedAiMessages(
            chatStateOverride = AiChatUiState.Loading,
            lastFailedPromptOverride = true to null
        )

        activeAiJob?.cancel()
        activeAiJob = viewModelScope.launch {
            // Persist user's prompt to Cloud Firestore immediately so it survives restarts
            repository.saveAiChatMessage(
                uid = currentUserId,
                messageId = userMsgId,
                sender = "USER",
                text = prompt,
                matchedProductIds = emptyList(),
                sequenceOrder = userSeq
            ).onFailure { err ->
                Log.w("StoreAiChat", "Could not persist user chat message: ${err.localizedMessage}")
            }

            val accumulated = StringBuilder()
            try {
                withTimeout(60_000L) {
                    aiAssistant.streamReply(
                        userQuestion = prompt,
                        history = priorHistory,
                        state = _uiState.value
                    ).collect { chunk ->
                        if (chunk.isNotEmpty()) {
                            accumulated.append(chunk)
                            val partial = accumulated.toString()
                            streamingAiMessage = AiChatMessage(
                                id = assistantMsgId,
                                isUser = false,
                                text = partial,
                                isStreaming = true,
                                sequenceOrder = userSeq + 1L
                            )
                            publishMergedAiMessages(
                                chatStateOverride = AiChatUiState.Streaming(partial)
                            )
                        }
                    }
                }

                val finalReply = accumulated.toString().trim()
                if (finalReply.isNotEmpty()) {
                    val matchedIds = aiAssistant.extractMentionedProductIds(finalReply, _uiState.value.products)
                    val assistantSeq = nextAiSequenceOrder()
                    val finalizedAssistantMsg = AiChatMessage(
                        id = assistantMsgId,
                        isUser = false,
                        text = finalReply,
                        isStreaming = false,
                        matchedProductIds = matchedIds,
                        sequenceOrder = assistantSeq
                    )
                    streamingAiMessage = null
                    optimisticAiMessages = optimisticAiMessages + finalizedAssistantMsg
                    publishMergedAiMessages(
                        chatStateOverride = AiChatUiState.Idle,
                        lastFailedPromptOverride = true to null
                    )

                    repository.saveAiChatMessage(
                        uid = currentUserId,
                        messageId = assistantMsgId,
                        sender = "ASSISTANT",
                        text = finalReply,
                        matchedProductIds = matchedIds,
                        sequenceOrder = assistantSeq
                    ).onFailure { err ->
                        Log.w("StoreAiChat", "Could not persist assistant reply: ${err.localizedMessage}")
                    }
                } else {
                    streamingAiMessage = null
                    lastFailedAiUserMsgId = userMsgId
                    publishMergedAiMessages(
                        chatStateOverride = AiChatUiState.Error("The assistant returned an empty response. Please try again."),
                        lastFailedPromptOverride = true to prompt
                    )
                }
            } catch (e: TimeoutCancellationException) {
                Log.e("StoreAiChat", "Gemini chat generation timed out", e)
                streamingAiMessage = streamingAiMessage?.takeIf { it.text.isNotBlank() }?.copy(isStreaming = false)
                lastFailedAiUserMsgId = userMsgId
                publishMergedAiMessages(
                    chatStateOverride = AiChatUiState.Error("Response timed out after 60 seconds. Please check your connection and try again."),
                    lastFailedPromptOverride = true to prompt
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("StoreAiChat", "Firebase AI chat generation failed", e)
                streamingAiMessage = streamingAiMessage?.takeIf { it.text.isNotBlank() }?.copy(isStreaming = false)
                lastFailedAiUserMsgId = userMsgId
                publishMergedAiMessages(
                    chatStateOverride = AiChatUiState.Error(e.localizedMessage ?: "Could not reach Gemini assistant right now."),
                    lastFailedPromptOverride = true to prompt
                )
            }
        }
    }

    fun retryLastAiMessage() {
        val retryPrompt = _uiState.value.lastFailedAiPrompt ?: return
        val failedMsgId = lastFailedAiUserMsgId
        lastFailedAiUserMsgId = null
        streamingAiMessage = null
        if (failedMsgId != null) {
            optimisticAiMessages = optimisticAiMessages.filterNot { it.id == failedMsgId }
            persistedAiMessages = persistedAiMessages.filterNot { it.id == failedMsgId }
            viewModelScope.launch {
                repository.deleteAiChatMessage(currentUserId, failedMsgId)
            }
        }
        publishMergedAiMessages(
            chatStateOverride = AiChatUiState.Idle,
            lastFailedPromptOverride = true to null
        )
        sendAiMessage(retryPrompt)
    }

    fun clearAiChat() {
        activeAiJob?.cancel()
        lastFailedAiUserMsgId = null
        persistedAiMessages = emptyList()
        optimisticAiMessages = emptyList()
        streamingAiMessage = null
        publishMergedAiMessages(
            chatStateOverride = AiChatUiState.Idle,
            lastFailedPromptOverride = true to null
        )
        viewModelScope.launch {
            repository.clearAiChatMessages(currentUserId)
                .onSuccess { showToast("Chat history cleared") }
                .onFailure { showToast(it.localizedMessage ?: "Could not clear cloud chat history") }
        }
    }

    // --- CART & WISHLIST ---

    fun incrementCart(product: Product) {
        if (product.stock <= 0L) {
            showToast("${product.name} is currently out of stock")
            return
        }
        val currentQty = _uiState.value.cartQuantityFor(product.id)
        val maxAllowed = minOf(InputValidators.MAX_ITEM_QUANTITY, product.stock)
        if (currentQty >= maxAllowed) {
            showToast("Maximum available quantity ($maxAllowed) reached for ${product.name}")
            return
        }
        val exists = currentQty > 0L
        viewModelScope.launch {
            repository.setCartQuantity(currentUserId, product, currentQty + 1L, exists)
                .onSuccess {
                    if (!exists) showToast("Added ${product.name} to cart")
                }
                .onFailure { showToast(it.localizedMessage ?: "Failed to update cart") }
        }
    }

    fun decrementCart(productId: String) {
        val existing = _uiState.value.cartItems.firstOrNull { it.productId == productId } ?: return
        val product = _uiState.value.products.firstOrNull { it.id == productId }
            ?: Product(
                id = existing.productId,
                name = existing.productName,
                category = existing.category,
                price = existing.price,
                mrp = existing.mrp,
                stock = InputValidators.MAX_ITEM_QUANTITY,
                imageKey = existing.imageKey
            )
        viewModelScope.launch {
            repository.setCartQuantity(currentUserId, product, existing.quantity - 1L, true)
                .onFailure { showToast(it.localizedMessage ?: "Failed to update cart") }
        }
    }

    fun removeFromCart(productId: String) {
        val existing = _uiState.value.cartItems.firstOrNull { it.productId == productId } ?: return
        val product = Product(id = existing.productId, name = existing.productName, price = existing.price, mrp = existing.mrp)
        viewModelScope.launch {
            repository.setCartQuantity(currentUserId, product, 0L, true)
                .onFailure { showToast(it.localizedMessage ?: "Failed to remove item") }
        }
    }

    fun toggleWishlist(productId: String) {
        val currentlySaved = productId in _uiState.value.wishlistIds
        viewModelScope.launch {
            repository.toggleWishlist(currentUserId, productId, currentlySaved)
                .onSuccess {
                    showToast(if (currentlySaved) "Removed from wishlist" else "Saved to wishlist")
                }
                .onFailure { showToast(it.localizedMessage ?: "Failed to update wishlist") }
        }
    }

    // --- PROFILE & SECURITY ---

    fun completeOnboardingAndProfile(name: String, phone: String, street: String, city: String, pincode: String) {
        if (_uiState.value.isBusy) return
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true) }
            repository.updateProfile(currentUserId, name, phone, onboardingCompleted = true)
                .onSuccess {
                    if (street.trim().length >= 3 && InputValidators.isValidPhone(phone)) {
                        repository.addAddress(
                            uid = currentUserId,
                            label = "Home",
                            recipientName = name,
                            phone = phone,
                            street = street,
                            city = city.ifBlank { "Surendranagar" },
                            pincode = pincode.ifBlank { "363002" },
                            setAsDefault = true,
                            existingAddresses = _uiState.value.addresses
                        )
                    }
                    showToast("Welcome to M B Infoware! Account verified.")
                }
                .onFailure { showToast(it.localizedMessage ?: "Could not save profile") }
            _uiState.update { it.copy(isBusy = false) }
        }
    }

    fun saveProfile(name: String, phone: String) {
        if (_uiState.value.isBusy) return
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true) }
            repository.updateProfile(currentUserId, name, phone, onboardingCompleted = true)
                .onSuccess { showToast("Profile updated in cloud") }
                .onFailure { showToast(it.localizedMessage ?: "Failed to update profile") }
            _uiState.update { it.copy(isBusy = false) }
        }
    }

    fun toggleScreenShield(enabled: Boolean) {
        val current = _uiState.value.userProfile ?: return
        viewModelScope.launch {
            repository.updateSecuritySettings(
                uid = currentUserId,
                faceEnrolled = false,
                faceLoginRequired = false,
                faceSignatureHash = "",
                screenShieldEnabled = enabled,
                lastLoginMethod = "GOOGLE",
                onboardingCompleted = current.onboardingCompleted
            ).onSuccess {
                repository.appendSecurityLog(
                    currentUserId,
                    "SHIELD_TOGGLED",
                    "INFO",
                    if (enabled) "Enabled FLAG_SECURE screenshot protection" else "Disabled screenshot protection"
                )
            }
        }
    }

    // --- ADDRESSES ---

    fun addAddress(
        label: String,
        recipient: String,
        phone: String,
        street: String,
        city: String,
        pincode: String,
        setAsDefault: Boolean = true
    ) {
        if (_uiState.value.isBusy) return
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true) }
            repository.addAddress(
                uid = currentUserId,
                label = label,
                recipientName = recipient,
                phone = phone,
                street = street,
                city = city,
                pincode = pincode,
                setAsDefault = setAsDefault,
                existingAddresses = _uiState.value.addresses
            ).onSuccess { showToast("Delivery address saved") }
                .onFailure { showToast(it.localizedMessage ?: "Failed to save address") }
            _uiState.update { it.copy(isBusy = false) }
        }
    }

    fun updateAddress(
        addressId: String,
        label: String,
        recipient: String,
        phone: String,
        street: String,
        city: String,
        pincode: String,
        setAsDefault: Boolean
    ) {
        if (_uiState.value.isBusy) return
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true) }
            repository.updateAddress(
                uid = currentUserId,
                addressId = addressId,
                label = label,
                recipientName = recipient,
                phone = phone,
                street = street,
                city = city,
                pincode = pincode,
                setAsDefault = setAsDefault,
                existingAddresses = _uiState.value.addresses
            ).onSuccess { showToast("Delivery address updated") }
                .onFailure { showToast(it.localizedMessage ?: "Failed to update address") }
            _uiState.update { it.copy(isBusy = false) }
        }
    }

    fun selectDefaultAddress(addressId: String) {
        viewModelScope.launch {
            repository.setDefaultAddress(currentUserId, addressId, _uiState.value.addresses)
                .onSuccess {
                    _uiState.update { it.copy(isAddressSheetOpen = false) }
                    showToast("Delivery location updated")
                }
        }
    }

    fun deleteAddress(addressId: String) {
        if (_uiState.value.isBusy) return
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true) }
            repository.deleteAddress(currentUserId, addressId, _uiState.value.addresses)
                .onSuccess { showToast("Address removed") }
                .onFailure { showToast(it.localizedMessage ?: "Failed to remove address") }
            _uiState.update { it.copy(isBusy = false) }
        }
    }

    // --- ORDERS & INVOICES ---

    fun placeOrder(
        name: String,
        email: String,
        phone: String,
        address: String,
        city: String,
        pincode: String,
        paymentMethod: String,
        deliveryNote: String
    ) {
        if (_uiState.value.isBusy) return
        val currentCart = _uiState.value.cartItems
        if (currentCart.isEmpty()) {
            showToast("Add items to your cart first")
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true) }
            repository.placeOrder(
                uid = currentUserId,
                cartItems = currentCart,
                customerName = name,
                customerEmail = email,
                customerPhone = phone,
                customerAddress = address,
                customerCity = city,
                customerPincode = pincode,
                paymentMethod = paymentMethod,
                deliveryNote = deliveryNote
            ).onSuccess { order ->
                val confirmedItems = currentCart.map {
                    OrderLineItem(
                        userId = currentUserId,
                        orderId = order.id,
                        productId = it.productId,
                        productName = it.productName,
                        category = it.category,
                        price = it.price,
                        quantity = it.quantity
                    )
                }
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        lastConfirmedOrder = order,
                        lastConfirmedItems = confirmedItems,
                        currentPage = AppPage.ORDER_CONFIRMATION,
                        snackbarMessage = "Order ${order.orderNumber} confirmed!"
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        snackbarMessage = err.localizedMessage ?: "Order placement failed"
                    )
                }
            }
        }
    }

    fun openInvoice(order: OrderRecord) {
        _uiState.update { it.copy(activeInvoiceOrder = order, activeInvoiceItems = emptyList()) }
        viewModelScope.launch {
            repository.fetchOrderItems(order.id, currentUserId)
                .onSuccess { items ->
                    _uiState.update { it.copy(activeInvoiceItems = items) }
                }
        }
    }

    fun closeInvoice() = _uiState.update { it.copy(activeInvoiceOrder = null, activeInvoiceItems = emptyList()) }

    fun cancelOrder(orderId: String) {
        if (_uiState.value.isBusy) return
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true) }
            repository.cancelOrderByOwner(orderId)
                .onSuccess { showToast("Order cancelled") }
                .onFailure { showToast(it.localizedMessage ?: "Cannot cancel order in current stage") }
            _uiState.update { it.copy(isBusy = false) }
        }
    }

    // --- SERVICE TICKETS, QUOTES, CONTACTS ---

    fun submitServiceTicket(
        customerName: String,
        phone: String,
        email: String,
        deviceModel: String,
        serialNumber: String,
        issueDescription: String,
        priority: String,
        onCreated: (String) -> Unit
    ) {
        if (_uiState.value.isBusy) return
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true) }
            repository.createServiceTicket(
                uid = currentUserId,
                customerName = customerName,
                phone = phone,
                email = email,
                deviceModel = deviceModel,
                serialNumber = serialNumber,
                issueDescription = issueDescription,
                priority = priority
            ).onSuccess { ticketNumber ->
                _uiState.update { it.copy(isBusy = false, snackbarMessage = "Ticket $ticketNumber created!") }
                onCreated(ticketNumber)
            }.onFailure { err ->
                _uiState.update { it.copy(isBusy = false, snackbarMessage = err.localizedMessage ?: "Ticket creation failed") }
            }
        }
    }

    fun submitQuote(product: Product, name: String, email: String, phone: String, quantity: Long, notes: String) {
        if (_uiState.value.isBusy) return
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true) }
            repository.createQuoteRequest(currentUserId, product, name, email, phone, quantity, notes)
                .onSuccess {
                    _uiState.update {
                        it.copy(
                            isBusy = false,
                            quoteProduct = null,
                            snackbarMessage = "Quote request sent for ${product.name}"
                        )
                    }
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(isBusy = false, snackbarMessage = err.localizedMessage ?: "Failed to submit quote")
                    }
                }
        }
    }

    fun submitContact(name: String, email: String, phone: String, subject: String, message: String, onSuccess: () -> Unit) {
        if (_uiState.value.isBusy) return
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true) }
            repository.createContactInquiry(currentUserId, name, email, phone, subject, message)
                .onSuccess {
                    _uiState.update { it.copy(isBusy = false, snackbarMessage = "Inquiry sent! Our team will reach out shortly.") }
                    onSuccess()
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(isBusy = false, snackbarMessage = err.localizedMessage ?: "Failed to submit inquiry")
                    }
                }
        }
    }

    fun submitProductReview(product: Product, rating: Long, comment: String) {
        if (_uiState.value.isBusy) return
        val authorName = _uiState.value.userProfile?.name?.ifBlank { "MB Customer" } ?: "MB Customer"
        val hasOrderedProduct = _uiState.value.orders.any { order ->
            order.status != "Cancelled" && order.itemsSummary.contains(product.name, ignoreCase = true)
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true) }
            repository.submitProductReview(
                uid = currentUserId,
                productId = product.id,
                authorName = authorName,
                rating = rating,
                comment = comment,
                verifiedBuyer = hasOrderedProduct
            ).onSuccess {
                _uiState.update { it.copy(isBusy = false, snackbarMessage = "Thanks! Your review has been saved.") }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(isBusy = false, snackbarMessage = err.localizedMessage ?: "Could not save review")
                }
            }
        }
    }

    fun deleteProductReview(productId: String) {
        if (_uiState.value.isBusy) return
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true) }
            repository.deleteProductReview(currentUserId, productId)
                .onSuccess {
                    _uiState.update { it.copy(isBusy = false, snackbarMessage = "Your review was deleted") }
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(isBusy = false, snackbarMessage = err.localizedMessage ?: "Could not delete review")
                    }
                }
        }
    }

}
