package com.mbinfoware.app.ui.viewmodel

import android.util.Log
import androidx.compose.runtime.Immutable
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestoreException
import com.mbinfoware.app.BuildConfig
import com.mbinfoware.app.core.haptics.HapticType
import com.mbinfoware.app.data.ai.AiChatCoordinator
import com.mbinfoware.app.data.ai.AiChatMessage
import com.mbinfoware.app.data.ai.AiChatUiState
import com.mbinfoware.app.data.ai.AiLatencyBaselineReport
import com.mbinfoware.app.data.ai.FirestoreAiChatPersistence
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
import com.mbinfoware.app.data.model.ServiceAreaConfig
import com.mbinfoware.app.data.model.StoreContactSettings
import com.mbinfoware.app.data.model.UserProfile
import com.mbinfoware.app.data.repository.FirestoreStoreRepository
import com.mbinfoware.app.location.DetectedLocationAddress
import com.mbinfoware.app.security.SecurityVault
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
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

@Immutable
data class StoreUiState(
    val currentUserId: String = "",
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
    val quotes: List<QuoteRequest> = emptyList(),
    val serviceAreaConfig: ServiceAreaConfig = ServiceAreaConfig.DEFAULT,
    val searchQuery: String = "",
    val selectedCategory: String = "All",
    val selectedBrand: String = "All",
    val selectedPriceRange: String = "All",
    val inStockOnly: Boolean = false,
    val selectedSort: String = "Featured",
    val selectedProduct: Product? = null,
    val selectedProductReviews: List<ProductReview> = emptyList(),
    val isLoadingReviews: Boolean = false,
    val quoteProduct: Product? = null,
    val returnProductAfterQuote: Product? = null,
    val isCartSheetOpen: Boolean = false,
    val isAddressSheetOpen: Boolean = false,
    val isAiChatOpen: Boolean = false,
    val isSignInSheetOpen: Boolean = false,
    val signInPromptMessage: String? = null,
    val isLoadingAiHistory: Boolean = true,
    val aiMessages: List<AiChatMessage> = emptyList(),
    val aiChatState: AiChatUiState = AiChatUiState.Idle,
    val lastFailedAiPrompt: String? = null,
    val activeInvoiceOrder: OrderRecord? = null,
    val activeInvoiceItems: List<OrderLineItem> = emptyList(),
    val lastConfirmedOrder: OrderRecord? = null,
    val lastConfirmedItems: List<OrderLineItem> = emptyList(),
    val pendingCheckoutOrderId: String? = null,
    val storeContactSettings: StoreContactSettings = StoreContactSettings(),
    val detectedLocation: DetectedLocationAddress? = null,
    val snackbarMessage: String? = null,
    val errorBanner: String? = null,
    val isBusy: Boolean = false
) {
    val isGuestMode: Boolean get() = currentUserId.isBlank()
    val activeFilterCount: Int
        get() = (if (selectedCategory != "All") 1 else 0) +
            (if (selectedBrand != "All") 1 else 0) +
            (if (selectedPriceRange != "All") 1 else 0) +
            (if (inStockOnly) 1 else 0)
    val orderTotals get() = InputValidators.calculateOrderTotals(cartItems)
    val cartCount: Int get() = orderTotals.itemsCount.toInt()
    val cartGrossItemsTotal: Long get() = orderTotals.grossItemsTotal
    val cartSubtotal: Long get() = orderTotals.subtotal
    val cartMrpTotal: Long get() = cartItems.sumOf { maxOf(it.mrp, it.price) * it.quantity }
    val cartSavings: Long get() = (cartMrpTotal - cartGrossItemsTotal).coerceAtLeast(0L)
    val cartGst: Long get() = orderTotals.gst
    val cartCgst: Long get() = orderTotals.cgst
    val cartSgst: Long get() = orderTotals.sgst
    val cartShipping: Long get() = orderTotals.shipping
    val cartGrandTotal: Long get() = orderTotals.total
    val primaryAddress: SavedAddress? get() = addresses.firstOrNull { it.defaultAddress } ?: addresses.firstOrNull()

    fun cartQuantityFor(productId: String): Long =
        cartItems.firstOrNull { it.productId == productId }?.quantity ?: 0L
}

class StoreViewModel(
    private val repository: FirestoreStoreRepository,
    private val currentUserId: String,
    private val aiAssistant: StoreAiAssistant = StoreAiAssistant(),
    private val savedStateHandle: SavedStateHandle? = null,
    private val currentAuthUserProvider: () -> FirebaseUser? = { Firebase.auth.currentUser }
) : ViewModel() {

    private val initialPage: AppPage = runCatching {
        savedStateHandle?.get<String>(KEY_SAVED_PAGE)?.let { AppPage.valueOf(it) }
    }.getOrNull()?.takeIf { it != AppPage.ORDER_CONFIRMATION && it != AppPage.PRODUCT_DETAIL } ?: AppPage.HOME

    private val streamsJob = SupervisorJob(viewModelScope.coroutineContext[kotlinx.coroutines.Job])
    private val streamsScope = CoroutineScope(viewModelScope.coroutineContext + streamsJob)

    private val _uiState = MutableStateFlow(
        StoreUiState(
            currentUserId = currentUserId,
            isLoadingProfile = currentUserId.isNotBlank(),
            isLoadingAiHistory = currentUserId.isNotBlank(),
            currentPage = initialPage
        )
    )
    val uiState: StateFlow<StoreUiState> = _uiState.asStateFlow()

    private val _hapticEvents = MutableSharedFlow<HapticType>(extraBufferCapacity = 16)
    val hapticEvents: SharedFlow<HapticType> = _hapticEvents.asSharedFlow()
    private var lastHapticOrderId: String? = null

    private fun emitHaptic(type: HapticType) {
        _hapticEvents.tryEmit(type)
    }

    private fun emitOrderConfirmedHapticOnce(orderId: String) {
        if (lastHapticOrderId != orderId) {
            lastHapticOrderId = orderId
            emitHaptic(HapticType.SUCCESS)
        }
    }

    private val aiChatCoordinator = AiChatCoordinator(
        currentUserId = currentUserId.ifBlank { "guest" },
        persistence = FirestoreAiChatPersistence(repository),
        aiAssistant = aiAssistant,
        scope = streamsScope,
        onSnapshotChanged = { snap ->
            _uiState.update { st ->
                st.copy(
                    isLoadingAiHistory = snap.isLoadingHistory,
                    aiMessages = snap.messages,
                    aiChatState = snap.chatState,
                    lastFailedAiPrompt = snap.lastFailedPrompt
                )
            }
        },
        onNotice = { msg -> showToast(msg) }
    )

    val aiLatencyBaseline: StateFlow<AiLatencyBaselineReport> = aiChatCoordinator.latencyBaseline

    init {
        bootstrapSessionAndStreams()
    }

    /**
     * Explicitly stops all active Firestore listeners before sign-out or account deletion so
     * zero orphan streams or PERMISSION_DENIED errors fire during session teardown.
     */
    fun stopSessionStreams() {
        aiChatCoordinator.cancelActiveRequest()
        streamsJob.cancelChildren()
    }

    fun requestSignInPrompt(reason: String) {
        _uiState.update {
            it.copy(
                isSignInSheetOpen = true,
                signInPromptMessage = reason
            )
        }
    }

    fun dismissSignInPrompt() {
        _uiState.update {
            it.copy(
                isSignInSheetOpen = false,
                signInPromptMessage = null
            )
        }
    }

    fun retryProfileSync() {
        if (currentUserId.isBlank()) {
            _uiState.update { it.copy(isLoadingProfile = false, errorBanner = null) }
            return
        }
        val firebaseUser = currentAuthUserProvider()
        if (firebaseUser == null || firebaseUser.uid != currentUserId) {
            _uiState.update { it.copy(isLoadingProfile = false, errorBanner = "Please sign in again to continue.") }
            return
        }
        streamsScope.launch {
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
        observeSelectedProductReviews()

        // Catalog & search streams run in both Guest and Authenticated modes
        streamsScope.launch {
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
        startRealtimeProductSearch()

        streamsScope.launch {
            repository.observeStoreContactSettings()
                .catch { /* Keep default BusinessInfo fallback */ }
                .collect { settings -> _uiState.update { it.copy(storeContactSettings = settings) } }
        }

        streamsScope.launch {
            repository.observeServiceAreaConfig()
                .catch { /* Keep default Surendranagar zones fallback */ }
                .collect { areas -> _uiState.update { it.copy(serviceAreaConfig = areas) } }
        }

        if (currentUserId.isBlank()) {
            _uiState.update { it.copy(isLoadingProfile = false, isLoadingAiHistory = false) }
            return
        }

        retryProfileSync()
        streamsScope.launch { repository.seedCatalogIfBootstrapAdmin() }
        streamsScope.launch { repository.syncFcmToken(currentUserId) }

        streamsScope.launch {
            repository.observeUserProfile(currentUserId)
                .catch { handleStreamError("profile", it) }
                .collect { profile ->
                    if (profile != null) {
                        _uiState.update { it.copy(userProfile = profile, isLoadingProfile = false) }
                    }
                }
        }

        streamsScope.launch {
            repository.observeCart(currentUserId)
                .catch { handleStreamError("cart", it) }
                .collect { cart -> _uiState.update { it.copy(cartItems = cart) } }
        }

        streamsScope.launch {
            repository.observeAddresses(currentUserId)
                .catch { handleStreamError("addresses", it) }
                .collect { list -> _uiState.update { it.copy(addresses = list) } }
        }

        streamsScope.launch {
            repository.observeWishlist(currentUserId)
                .catch { handleStreamError("wishlist", it) }
                .collect { ids -> _uiState.update { it.copy(wishlistIds = ids) } }
        }

        streamsScope.launch {
            repository.observeOrders(currentUserId)
                .catch { handleStreamError("orders", it) }
                .collect { orders ->
                    _uiState.update { st ->
                        val pendingId = st.pendingCheckoutOrderId
                        val matched = if (pendingId != null && st.currentPage == AppPage.CHECKOUT) {
                            orders.firstOrNull { it.id == pendingId }
                        } else {
                            null
                        }
                        if (matched != null) {
                            emitOrderConfirmedHapticOnce(matched.id)
                            st.copy(
                                orders = orders,
                                isBusy = false,
                                pendingCheckoutOrderId = null,
                                lastConfirmedOrder = matched,
                                currentPage = AppPage.ORDER_CONFIRMATION,
                                pageHistory = st.pageHistory.filterNot { p ->
                                    p == AppPage.CHECKOUT || p == AppPage.ORDER_CONFIRMATION
                                },
                                snackbarMessage = "Order ${matched.orderNumber} confirmed!"
                            )
                        } else {
                            st.copy(orders = orders)
                        }
                    }
                }
        }

        streamsScope.launch {
            repository.observeQuotes(currentUserId)
                .catch { handleStreamError("quotes", it) }
                .collect { quotes -> _uiState.update { it.copy(quotes = quotes) } }
        }

        streamsScope.launch {
            repository.observeAiChatMessages(currentUserId)
                .catch { err ->
                    aiChatCoordinator.onHistoryStreamError()
                    handleStreamError("ai_chat_messages", err)
                }
                .collect { records ->
                    aiChatCoordinator.onPersistedRecordsReceived(records)
                }
        }
    }

    @OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
    private fun startRealtimeProductSearch() {
        streamsScope.launch {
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
        streamsScope.launch {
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
        if (currentUserId.isBlank() && firestoreError?.code == FirebaseFirestoreException.Code.PERMISSION_DENIED) {
            return
        }
        val root = firestoreError ?: error
        runCatching { Log.w("StoreVM", "Stream '$streamName' paused: ${root.javaClass.simpleName}") }
        _uiState.update {
            it.copy(
                isLoadingProfile = false,
                errorBanner = root.localizedMessage ?: "Sync paused for $streamName"
            )
        }
    }

    // --- NAVIGATION ---

    fun navigateTo(page: AppPage, category: String? = null, isBottomTab: Boolean = false) {
        if (_uiState.value.isGuestMode && page in listOf(AppPage.CHECKOUT, AppPage.PROFILE_EDIT, AppPage.SECURITY)) {
            requestSignInPrompt("Sign in with Google to manage your account and place orders.")
            return
        }
        savedStateHandle?.set(KEY_SAVED_PAGE, page.name)
        _uiState.update { state ->
            val cleanPrevHistory = state.pageHistory.filterNot { it == AppPage.ORDER_CONFIRMATION }
            val newHistory = when {
                isBottomTab && page == AppPage.HOME -> emptyList()
                isBottomTab -> listOf(AppPage.HOME)
                state.currentPage == AppPage.ORDER_CONFIRMATION -> cleanPrevHistory
                state.currentPage != page -> (cleanPrevHistory + state.currentPage).takeLast(10)
                else -> cleanPrevHistory
            }
            state.copy(
                currentPage = page,
                pageHistory = newHistory,
                selectedCategory = category ?: state.selectedCategory,
                isCartSheetOpen = false
            )
        }
    }

    fun submitGlobalSearch() {
        savedStateHandle?.set(KEY_SAVED_PAGE, AppPage.SHOP.name)
        _uiState.update { state ->
            val newHistory = if (state.currentPage != AppPage.SHOP) {
                (state.pageHistory.filterNot { it == AppPage.ORDER_CONFIRMATION } + state.currentPage).takeLast(10)
            } else {
                state.pageHistory
            }
            state.copy(
                currentPage = AppPage.SHOP,
                pageHistory = newHistory,
                selectedCategory = "All",
                selectedBrand = "All",
                selectedPriceRange = "All",
                inStockOnly = false,
                isCartSheetOpen = false
            )
        }
    }

    fun navigateBack(): Boolean {
        val state = _uiState.value
        if (state.isSignInSheetOpen) {
            dismissSignInPrompt()
            return true
        }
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
        if (state.currentPage == AppPage.PRODUCT_DETAIL) {
            closeProductDetail()
            return true
        }
        if (state.selectedProduct != null) {
            closeProductDetail()
            return true
        }
        if (state.pageHistory.isNotEmpty()) {
            val prev = state.pageHistory.last()
            savedStateHandle?.set(KEY_SAVED_PAGE, prev.name)
            _uiState.update { it.copy(currentPage = prev, pageHistory = it.pageHistory.dropLast(1)) }
            return true
        }
        if (state.currentPage != AppPage.HOME) {
            savedStateHandle?.set(KEY_SAVED_PAGE, AppPage.HOME.name)
            _uiState.update { it.copy(currentPage = AppPage.HOME) }
            return true
        }
        return false
    }

    // --- SEARCH & FILTERS ---

    fun updateSearchQuery(query: String) = _uiState.update { it.copy(searchQuery = query) }
    fun selectCategory(category: String) = _uiState.update { it.copy(selectedCategory = category) }
    fun selectBrand(brand: String) = _uiState.update { it.copy(selectedBrand = brand) }
    fun selectPriceRange(range: String) = _uiState.update { it.copy(selectedPriceRange = range) }
    fun setInStockOnly(enabled: Boolean) = _uiState.update { it.copy(inStockOnly = enabled) }
    fun selectSort(sort: String) = _uiState.update { it.copy(selectedSort = sort) }
    fun resetFilters() = _uiState.update {
        it.copy(
            searchQuery = "",
            selectedCategory = "All",
            selectedBrand = "All",
            selectedPriceRange = "All",
            inStockOnly = false,
            selectedSort = "Featured"
        )
    }

    fun openProductDetail(product: Product) {
        savedStateHandle?.set(KEY_SAVED_PAGE, AppPage.PRODUCT_DETAIL.name)
        _uiState.update { state ->
            val cleanPrevHistory = state.pageHistory.filterNot {
                it == AppPage.ORDER_CONFIRMATION || it == AppPage.PRODUCT_DETAIL
            }
            val newHistory = if (state.currentPage != AppPage.PRODUCT_DETAIL) {
                (cleanPrevHistory + state.currentPage).takeLast(10)
            } else {
                cleanPrevHistory
            }
            state.copy(
                selectedProduct = product,
                currentPage = AppPage.PRODUCT_DETAIL,
                pageHistory = newHistory,
                isCartSheetOpen = false
            )
        }
    }

    fun closeProductDetail() {
        _uiState.update { state ->
            if (state.currentPage == AppPage.PRODUCT_DETAIL) {
                val target = state.pageHistory.lastOrNull() ?: AppPage.SHOP
                savedStateHandle?.set(KEY_SAVED_PAGE, target.name)
                state.copy(
                    selectedProduct = null,
                    currentPage = target,
                    pageHistory = state.pageHistory.dropLast(1)
                )
            } else {
                state.copy(selectedProduct = null)
            }
        }
    }

    fun openQuoteDialog(product: Product) {
        if (_uiState.value.isGuestMode) {
            requestSignInPrompt("Sign in with Google to request bulk or office pricing.")
            return
        }
        _uiState.update {
            it.copy(
                quoteProduct = product,
                returnProductAfterQuote = it.selectedProduct
            )
        }
    }

    fun closeQuoteDialog() = _uiState.update {
        it.copy(
            quoteProduct = null,
            selectedProduct = it.selectedProduct ?: it.returnProductAfterQuote,
            returnProductAfterQuote = null
        )
    }

    fun setCartSheetOpen(open: Boolean) {
        if (open && _uiState.value.isGuestMode) {
            requestSignInPrompt("Sign in with Google to add products to your cart.")
            return
        }
        _uiState.update { it.copy(isCartSheetOpen = open) }
    }

    fun setAddressSheetOpen(open: Boolean) = _uiState.update { it.copy(isAddressSheetOpen = open) }

    fun setAiChatOpen(open: Boolean) {
        if (open && _uiState.value.isGuestMode) {
            requestSignInPrompt("Sign in with Google to chat with the M B Infoware AI Assistant.")
            return
        }
        _uiState.update { it.copy(isAiChatOpen = open) }
    }

    fun clearSnackbar() = _uiState.update { it.copy(snackbarMessage = null) }
    fun clearErrorBanner() = _uiState.update { it.copy(errorBanner = null) }
    fun showToast(message: String) = _uiState.update { it.copy(snackbarMessage = message) }

    // --- GEMINI AI STORE ASSISTANT ---

    fun sendAiMessage(rawPrompt: String) {
        if (_uiState.value.isGuestMode) {
            requestSignInPrompt("Sign in with Google to use the AI Assistant.")
            return
        }
        aiChatCoordinator.sendMessage(rawPrompt) { _uiState.value }
    }

    fun cancelActiveAiRequest() {
        aiChatCoordinator.cancelActiveRequest()
    }

    fun retryLastAiMessage() {
        aiChatCoordinator.retryLastMessage { _uiState.value }
    }

    fun clearAiChat() {
        aiChatCoordinator.clearChat()
    }

    fun reportAiMessage(messageId: String, reason: String, details: String, assistantExcerpt: String) {
        if (_uiState.value.isGuestMode) return
        viewModelScope.launch {
            repository.reportAiResponse(
                uid = currentUserId,
                messageId = messageId,
                reason = reason,
                details = details,
                assistantExcerpt = assistantExcerpt
            ).onSuccess {
                showToast("Thank you. Response flagged for moderation review.")
            }.onFailure { err ->
                showToast(err.localizedMessage ?: "Could not submit report right now.")
            }
        }
    }

    override fun onCleared() {
        aiChatCoordinator.onCleared()
        streamsJob.cancel()
        super.onCleared()
    }

    // --- CART & WISHLIST ---

    fun incrementCart(product: Product) {
        if (_uiState.value.isGuestMode) {
            if (_uiState.value.currentPage != AppPage.PRODUCT_DETAIL) {
                _uiState.update { it.copy(selectedProduct = null) }
            }
            requestSignInPrompt("Sign in with Google to add ${product.name} to your cart.")
            return
        }
        if (product.stock <= 0L) {
            emitHaptic(HapticType.WARNING)
            showToast("${product.name} is currently out of stock")
            return
        }
        val currentQty = _uiState.value.cartQuantityFor(product.id)
        val maxAllowed = minOf(InputValidators.MAX_ITEM_QUANTITY, product.stock)
        if (currentQty >= maxAllowed) {
            emitHaptic(HapticType.WARNING)
            showToast("Maximum available quantity ($maxAllowed) reached for ${product.name}")
            return
        }
        val exists = currentQty > 0L
        viewModelScope.launch {
            repository.setCartQuantity(currentUserId, product, currentQty + 1L, exists)
                .onSuccess { emitHaptic(HapticType.CLICK) }
                .onFailure {
                    emitHaptic(HapticType.ERROR)
                    showToast(it.localizedMessage ?: "Failed to update cart")
                }
        }
    }

    fun decrementCart(productId: String) {
        if (_uiState.value.isGuestMode) return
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
                .onSuccess { emitHaptic(if (existing.quantity <= 1L) HapticType.HEAVY_IMPACT else HapticType.CLICK) }
                .onFailure {
                    emitHaptic(HapticType.ERROR)
                    showToast(it.localizedMessage ?: "Failed to update cart")
                }
        }
    }

    fun removeFromCart(productId: String) {
        if (_uiState.value.isGuestMode) return
        val existing = _uiState.value.cartItems.firstOrNull { it.productId == productId } ?: return
        val product = Product(id = existing.productId, name = existing.productName, price = existing.price, mrp = existing.mrp, stock = 1L)
        viewModelScope.launch {
            repository.setCartQuantity(currentUserId, product, 0L, true)
                .onSuccess { emitHaptic(HapticType.HEAVY_IMPACT) }
                .onFailure {
                    emitHaptic(HapticType.ERROR)
                    showToast(it.localizedMessage ?: "Failed to remove item")
                }
        }
    }

    fun toggleWishlist(productId: String) {
        if (_uiState.value.isGuestMode) {
            requestSignInPrompt("Sign in with Google to save items to your wishlist.")
            return
        }
        val currentlySaved = productId in _uiState.value.wishlistIds
        viewModelScope.launch {
            repository.toggleWishlist(currentUserId, productId, currentlySaved)
                .onSuccess {
                    emitHaptic(if (currentlySaved) HapticType.SOFT_TAP else HapticType.DOUBLE_PULSE)
                    showToast(if (currentlySaved) "Removed from wishlist" else "Saved to wishlist")
                }
                .onFailure {
                    emitHaptic(HapticType.ERROR)
                    showToast(it.localizedMessage ?: "Failed to update wishlist")
                }
        }
    }

    fun updateDetectedLocation(location: DetectedLocationAddress?) {
        if (location != null) {
            _uiState.update { it.copy(detectedLocation = location) }
        }
    }

    fun syncPushTokenNow() {
        if (currentUserId.isNotBlank()) {
            streamsScope.launch { repository.syncFcmToken(currentUserId) }
        }
    }

    // --- PROFILE, SECURITY & ACCOUNT DELETION ---

    fun completeOnboardingAndProfile(name: String, phone: String, street: String, city: String, pincode: String) {
        if (_uiState.value.isBusy || _uiState.value.isGuestMode) return
        val typedStreet = street.trim()
        if (typedStreet.isNotEmpty() && !InputValidators.isValidPhone(phone)) {
            showToast("Please enter a valid phone number (min 6 digits) to save your delivery address.")
            return
        }
        if (typedStreet.length in 1..2) {
            showToast("Please enter a complete street/house address (min 3 characters) or leave it blank.")
            return
        }
        val fallbackLoc = _uiState.value.detectedLocation
        val effectiveStreet = if (typedStreet.length >= 3) typedStreet else fallbackLoc?.street.orEmpty()
        val effectiveCity = if (typedStreet.length >= 3) {
            city.ifBlank { "Surendranagar" }
        } else {
            fallbackLoc?.city ?: city.ifBlank { "Surendranagar" }
        }
        val effectivePincode = if (typedStreet.length >= 3) {
            pincode.ifBlank { "363002" }
        } else {
            fallbackLoc?.pincode ?: pincode.ifBlank { "363002" }
        }
        val addressLabel = if (typedStreet.length >= 3) "Home" else "Current Location"

        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true) }
            repository.updateProfile(currentUserId, name, phone, onboardingCompleted = true)
                .onSuccess {
                    if (effectiveStreet.length >= 3 && InputValidators.isValidPhone(phone)) {
                        repository.addAddress(
                            uid = currentUserId,
                            label = addressLabel,
                            recipientName = name,
                            phone = phone,
                            street = effectiveStreet,
                            city = effectiveCity,
                            pincode = effectivePincode,
                            setAsDefault = true,
                            existingAddresses = _uiState.value.addresses
                        )
                    }
                    showToast("Welcome to M B Infoware! Account ready.")
                }
                .onFailure { showToast(it.localizedMessage ?: "Could not save profile") }
            _uiState.update { it.copy(isBusy = false) }
        }
    }

    fun saveProfile(name: String, phone: String) {
        if (_uiState.value.isBusy || _uiState.value.isGuestMode) return
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true) }
            repository.updateProfile(currentUserId, name, phone, onboardingCompleted = true)
                .onSuccess { showToast("Profile updated in cloud") }
                .onFailure { showToast(it.localizedMessage ?: "Failed to update profile") }
            _uiState.update { it.copy(isBusy = false) }
        }
    }

    fun toggleScreenShield(enabled: Boolean) {
        if (!BuildConfig.DEBUG) return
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

    fun deleteAccount(onDeleted: () -> Unit) {
        if (_uiState.value.isBusy || _uiState.value.isGuestMode) return
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true) }
            stopSessionStreams()
            repository.deleteAccountAndUserData(currentUserId)
                .onSuccess {
                    _uiState.update { it.copy(isBusy = false) }
                    onDeleted()
                }
                .onFailure { err ->
                    bootstrapSessionAndStreams()
                    _uiState.update {
                        it.copy(
                            isBusy = false,
                            snackbarMessage = err.localizedMessage ?: "Account deletion failed. Please sign in again and retry."
                        )
                    }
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
        if (_uiState.value.isBusy || _uiState.value.isGuestMode) return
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
        if (_uiState.value.isBusy || _uiState.value.isGuestMode) return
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
        if (_uiState.value.isGuestMode) return
        viewModelScope.launch {
            repository.setDefaultAddress(currentUserId, addressId, _uiState.value.addresses)
                .onSuccess {
                    _uiState.update { it.copy(isAddressSheetOpen = false) }
                    showToast("Delivery location updated")
                }
        }
    }

    fun deleteAddress(addressId: String) {
        if (_uiState.value.isBusy || _uiState.value.isGuestMode) return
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
        deliveryNote: String,
        customerGstin: String = ""
    ) {
        if (_uiState.value.isBusy) return
        if (_uiState.value.isGuestMode) {
            requestSignInPrompt("Sign in with Google to place your order.")
            return
        }
        val currentCart = _uiState.value.cartItems
        if (currentCart.isEmpty()) {
            showToast("Add items to your cart first")
            return
        }
        val cartFingerprint = currentCart.joinToString("|") { "${it.productId}:${it.quantity}" }
        val minuteBucket = System.currentTimeMillis() / 120_000L
        val idempotencyKey = SecurityVault.sha256Hex("$currentUserId|$cartFingerprint|$minuteBucket").take(8)
        val expectedOrderId = "ord_${idempotencyKey.lowercase()}"
        val alreadyPlaced = _uiState.value.orders.firstOrNull { it.id == expectedOrderId }
        if (alreadyPlaced != null) {
            _uiState.update {
                it.copy(
                    lastConfirmedOrder = alreadyPlaced,
                    currentPage = AppPage.ORDER_CONFIRMATION,
                    pageHistory = it.pageHistory.filterNot { p -> p == AppPage.CHECKOUT || p == AppPage.ORDER_CONFIRMATION }
                )
            }
            return
        }

        val currentCatalog = _uiState.value.products
        val currentAreas = _uiState.value.serviceAreaConfig
        val confirmedItems = currentCart.map {
            OrderLineItem(
                userId = currentUserId,
                orderId = expectedOrderId,
                productId = it.productId,
                productName = it.productName,
                category = it.category,
                price = it.price,
                quantity = it.quantity
            )
        }
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isBusy = true,
                    pendingCheckoutOrderId = expectedOrderId,
                    lastConfirmedItems = confirmedItems
                )
            }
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
                deliveryNote = deliveryNote,
                customerGstin = customerGstin,
                idempotencyKey = idempotencyKey,
                liveCatalog = currentCatalog,
                serviceAreaConfig = currentAreas
            ).onSuccess { order ->
                emitOrderConfirmedHapticOnce(order.id)
                // Non-blocking audit log so telemetry never delays OrderConfirmationScreen
                streamsScope.launch {
                    runCatching {
                        repository.appendSecurityLog(
                            currentUserId,
                            "ORDER_PLACED",
                            "SUCCESS",
                            "Placed order ${order.orderNumber} (${order.itemsCount} items, $paymentMethod)"
                        )
                    }
                }
                // If the customer had not saved an address yet (e.g. used current location fallback),
                // automatically save it so future checkouts are 1-tap.
                if (_uiState.value.addresses.isEmpty() && InputValidators.isValidAddressInput(name, phone, address, city, pincode)) {
                    val usedDetected = _uiState.value.detectedLocation?.street == address.trim()
                    streamsScope.launch {
                        repository.addAddress(
                            uid = currentUserId,
                            label = if (usedDetected) "Current Location" else "Home",
                            recipientName = name,
                            phone = phone,
                            street = address,
                            city = city,
                            pincode = pincode,
                            setAsDefault = true,
                            existingAddresses = emptyList()
                        )
                    }
                }
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        pendingCheckoutOrderId = null,
                        lastConfirmedOrder = order,
                        lastConfirmedItems = confirmedItems,
                        currentPage = AppPage.ORDER_CONFIRMATION,
                        pageHistory = it.pageHistory.filterNot { p -> p == AppPage.CHECKOUT || p == AppPage.ORDER_CONFIRMATION },
                        snackbarMessage = "Order ${order.orderNumber} confirmed!"
                    )
                }
            }.onFailure { err ->
                val cur = _uiState.value
                val alreadyNavigated = cur.currentPage == AppPage.ORDER_CONFIRMATION &&
                    cur.lastConfirmedOrder?.id == expectedOrderId
                if (alreadyNavigated) return@onFailure

                val liveOrder = cur.orders.firstOrNull { it.id == expectedOrderId }
                if (liveOrder != null) {
                    emitOrderConfirmedHapticOnce(liveOrder.id)
                    _uiState.update {
                        it.copy(
                            isBusy = false,
                            pendingCheckoutOrderId = null,
                            lastConfirmedOrder = liveOrder,
                            lastConfirmedItems = confirmedItems,
                            currentPage = AppPage.ORDER_CONFIRMATION,
                            pageHistory = it.pageHistory.filterNot { p ->
                                p == AppPage.CHECKOUT || p == AppPage.ORDER_CONFIRMATION
                            },
                            snackbarMessage = "Order ${liveOrder.orderNumber} confirmed!"
                        )
                    }
                } else {
                    emitHaptic(HapticType.ERROR)
                    _uiState.update {
                        it.copy(
                            isBusy = false,
                            pendingCheckoutOrderId = expectedOrderId,
                            snackbarMessage = err.localizedMessage ?: "Order placement failed"
                        )
                    }
                }
            }
        }
    }

    fun openInvoice(order: OrderRecord) {
        _uiState.update { it.copy(activeInvoiceOrder = order, activeInvoiceItems = emptyList()) }
        viewModelScope.launch {
            repository.fetchOrderItems(order.id, currentUserId)
                .onSuccess { items ->
                    emitHaptic(HapticType.DOUBLE_PULSE)
                    _uiState.update { it.copy(activeInvoiceItems = items) }
                }
        }
    }

    fun closeInvoice() = _uiState.update { it.copy(activeInvoiceOrder = null, activeInvoiceItems = emptyList()) }

    fun cancelOrder(orderId: String) {
        if (_uiState.value.isBusy || _uiState.value.isGuestMode) return
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true) }
            repository.cancelOrderByOwner(orderId)
                .onSuccess {
                    emitHaptic(HapticType.HEAVY_IMPACT)
                    showToast("Order cancelled")
                }
                .onFailure {
                    emitHaptic(HapticType.ERROR)
                    showToast(it.localizedMessage ?: "Cannot cancel order in current stage")
                }
            _uiState.update { it.copy(isBusy = false) }
        }
    }

    // --- QUOTES, CONTACTS & REVIEWS ---

    fun acceptQuote(quoteId: String) {
        if (_uiState.value.isBusy || _uiState.value.isGuestMode) return
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true) }
            repository.acceptQuoteOffer(currentUserId, quoteId)
                .onSuccess {
                    emitHaptic(HapticType.SUCCESS)
                    _uiState.update { it.copy(isBusy = false, snackbarMessage = "Quote accepted! Our B2B team will confirm dispatch.") }
                }
                .onFailure { err ->
                    emitHaptic(HapticType.ERROR)
                    _uiState.update { it.copy(isBusy = false, snackbarMessage = err.localizedMessage ?: "Could not accept quote") }
                }
        }
    }

    fun submitQuote(product: Product, name: String, email: String, phone: String, quantity: Long, notes: String) {
        if (_uiState.value.isBusy) return
        if (_uiState.value.isGuestMode) {
            requestSignInPrompt("Sign in with Google to submit a bulk quote request.")
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true) }
            repository.createQuoteRequest(currentUserId, product, name, email, phone, quantity, notes)
                .onSuccess {
                    emitHaptic(HapticType.SUCCESS)
                    _uiState.update {
                        it.copy(
                            isBusy = false,
                            quoteProduct = null,
                            returnProductAfterQuote = null,
                            snackbarMessage = "Quote request sent! Track it inside Orders & Quotes."
                        )
                    }
                }
                .onFailure { err ->
                    emitHaptic(HapticType.ERROR)
                    _uiState.update {
                        it.copy(isBusy = false, snackbarMessage = err.localizedMessage ?: "Failed to submit quote")
                    }
                }
        }
    }

    fun submitContact(name: String, email: String, phone: String, subject: String, message: String, onSuccess: () -> Unit) {
        if (_uiState.value.isBusy) return
        if (_uiState.value.isGuestMode) {
            requestSignInPrompt("Sign in with Google to send an in-app message, or tap Call / WhatsApp above.")
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true) }
            repository.createContactInquiry(currentUserId, name, email, phone, subject, message)
                .onSuccess {
                    emitHaptic(HapticType.SUCCESS)
                    _uiState.update { it.copy(isBusy = false, snackbarMessage = "Inquiry sent! Our team will reach out shortly.") }
                    onSuccess()
                }
                .onFailure { err ->
                    emitHaptic(HapticType.ERROR)
                    _uiState.update { it.copy(isBusy = false, snackbarMessage = err.localizedMessage ?: "Failed to send message") }
                }
        }
    }

    fun submitProductReview(product: Product, rating: Long, comment: String) {
        if (_uiState.value.isBusy) return
        if (_uiState.value.isGuestMode) {
            _uiState.update { it.copy(selectedProduct = null) }
            requestSignInPrompt("Sign in with Google to post a customer review.")
            return
        }
        val authorName = _uiState.value.userProfile?.name?.ifBlank { "MB Customer" } ?: "MB Customer"
        val verifiedBuyer = _uiState.value.orders.any { order ->
            order.status == "Delivered" && order.itemsSummary.contains(product.name, ignoreCase = true)
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true) }
            repository.submitProductReview(
                uid = currentUserId,
                productId = product.id,
                authorName = authorName,
                rating = rating.coerceIn(1L, 5L),
                comment = comment,
                verifiedBuyer = verifiedBuyer
            ).onSuccess {
                emitHaptic(HapticType.SUCCESS)
                _uiState.update { it.copy(isBusy = false, snackbarMessage = "Thank you for your review!") }
            }.onFailure { err ->
                emitHaptic(HapticType.ERROR)
                _uiState.update {
                    it.copy(isBusy = false, snackbarMessage = err.localizedMessage ?: "Failed to post review")
                }
            }
        }
    }

    fun deleteProductReview(productId: String) {
        if (_uiState.value.isBusy || _uiState.value.isGuestMode) return
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true) }
            repository.deleteProductReview(currentUserId, productId)
                .onSuccess {
                    emitHaptic(HapticType.HEAVY_IMPACT)
                    _uiState.update { it.copy(isBusy = false, snackbarMessage = "Review deleted") }
                }
                .onFailure { err ->
                    emitHaptic(HapticType.ERROR)
                    _uiState.update {
                        it.copy(isBusy = false, snackbarMessage = err.localizedMessage ?: "Could not delete review")
                    }
                }
        }
    }

    companion object {
        private const val KEY_SAVED_PAGE = "saved_app_page"
    }
}
