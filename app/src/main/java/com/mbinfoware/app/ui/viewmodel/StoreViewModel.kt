package com.mbinfoware.app.ui.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.mbinfoware.app.data.model.AppPage
import com.mbinfoware.app.data.model.CartItem
import com.mbinfoware.app.data.model.OrderCustomerInfo
import com.mbinfoware.app.data.model.OrderRecord
import com.mbinfoware.app.data.model.Product
import com.mbinfoware.app.data.model.SavedAddress
import com.mbinfoware.app.data.model.ServiceTicket
import com.mbinfoware.app.data.model.UserProfile
import com.mbinfoware.app.data.repository.StoreRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID

data class StoreUiState(
    val currentPage: AppPage = AppPage.HOME,
    val pageHistory: List<AppPage> = emptyList(),
    val products: List<Product> = emptyList(),
    val cart: List<CartItem> = emptyList(),
    val wishlist: Set<Int> = emptySet(),
    val user: UserProfile? = null,
    val addresses: List<SavedAddress> = emptyList(),
    val userOrders: List<OrderRecord> = emptyList(),
    val allRecentOrders: List<OrderRecord> = emptyList(),
    val serviceTickets: List<ServiceTicket> = emptyList(),

    // Shop filters & search
    val searchQuery: String = "",
    val selectedCategory: String = "all",
    val priceRange: String = "all",
    val sortBy: String = "featured",

    // Overlays / Modals
    val showCartSheet: Boolean = false,
    val selectedProduct: Product? = null,
    val quoteProduct: Product? = null,
    val viewingInvoice: OrderRecord? = null,
    val lastCompletedOrder: OrderRecord? = null,

    // Tracking state
    val trackedOrder: OrderRecord? = null,
    val orderTrackError: String = "",
    val trackedTicket: ServiceTicket? = null,
    val ticketTrackError: String = "",

    // Feedback / Messages
    val snackbarMessage: String? = null,
    val quoteSuccessId: String? = null,
    val authError: String? = null,
    val authSuccess: String? = null,
    val lastRaisedTicketNumber: String? = null,
    val contactSubmitted: Boolean = false
) {
    val cartItemCount: Int get() = cart.size
    val cartTotalUnits: Int get() = cart.sumOf { it.quantity }
    val cartSubtotal: Double get() = cart.sumOf { it.product.price * it.quantity }
    val cartShipping: Double get() = if (cartSubtotal > 0.0 && cartSubtotal <= 10000.0) 99.0 else 0.0
    val cartTotal: Double get() = cartSubtotal + cartShipping

    val filteredProducts: List<Product>
        get() {
            var list = products
            if (searchQuery.isNotBlank()) {
                val q = searchQuery.trim().lowercase()
                list = list.filter { p ->
                    p.name.lowercase().contains(q) ||
                        p.category.lowercase().contains(q) ||
                        p.brand.lowercase().contains(q) ||
                        p.specs.any { it.lowercase().contains(q) }
                }
            }
            if (selectedCategory != "all") {
                list = list.filter { it.category == selectedCategory }
            }
            list = when (priceRange) {
                "under-5000" -> list.filter { it.price < 5000.0 }
                "5000-15000" -> list.filter { it.price >= 5000.0 && it.price < 15000.0 }
                "15000-30000" -> list.filter { it.price >= 15000.0 && it.price < 30000.0 }
                "above-30000" -> list.filter { it.price >= 30000.0 }
                else -> list
            }
            return when (sortBy) {
                "price-low" -> list.sortedBy { it.price }
                "price-high" -> list.sortedByDescending { it.price }
                "rating" -> list.sortedByDescending { it.rating }
                else -> list.sortedByDescending { it.featured }
            }
        }
}

class StoreViewModel(application: Application) : AndroidViewModel(application) {
    private val repository = StoreRepository(application)

    private val _uiState = MutableStateFlow(StoreUiState())
    val uiState: StateFlow<StoreUiState> = _uiState.asStateFlow()

    init {
        hydrateInitialState()
    }

    private fun hydrateInitialState() {
        viewModelScope.launch {
            val products = repository.loadProducts()
            val cart = repository.loadCart(products)
            val wishlist = repository.loadWishlist()
            val user = repository.loadActiveUser()
            val addresses = if (user != null) repository.loadAddresses(user.id) else emptyList()
            val userOrders = if (user != null) repository.loadUserOrders(user.id) else emptyList()
            val allRecentOrders = repository.loadAllRecentOrders()
            val tickets = repository.loadServiceTickets(user?.id)

            _uiState.update {
                it.copy(
                    products = products,
                    cart = cart,
                    wishlist = wishlist,
                    user = user,
                    addresses = addresses,
                    userOrders = userOrders,
                    allRecentOrders = allRecentOrders,
                    serviceTickets = tickets
                )
            }
        }
    }

    fun navigateTo(page: AppPage) {
        val current = _uiState.value.currentPage
        if (current == page) return
        _uiState.update {
            it.copy(
                currentPage = page,
                pageHistory = (it.pageHistory + current).takeLast(12),
                authError = null,
                authSuccess = null
            )
        }
    }

    fun navigateBack(): Boolean {
        val history = _uiState.value.pageHistory
        return if (history.isNotEmpty()) {
            val previous = history.last()
            _uiState.update {
                it.copy(
                    currentPage = previous,
                    pageHistory = history.dropLast(1)
                )
            }
            true
        } else if (_uiState.value.currentPage != AppPage.HOME) {
            _uiState.update { it.copy(currentPage = AppPage.HOME) }
            true
        } else {
            false
        }
    }

    fun openCategory(category: String) {
        _uiState.update {
            it.copy(
                selectedCategory = category,
                currentPage = AppPage.SHOP,
                pageHistory = (it.pageHistory + it.currentPage).takeLast(12)
            )
        }
    }

    fun updateSearchQuery(query: String) {
        _uiState.update { it.copy(searchQuery = query) }
    }

    fun setCategoryFilter(category: String) {
        _uiState.update { it.copy(selectedCategory = category) }
    }

    fun setPriceRangeFilter(range: String) {
        _uiState.update { it.copy(priceRange = range) }
    }

    fun setSortBy(sort: String) {
        _uiState.update { it.copy(sortBy = sort) }
    }

    fun resetShopFilters() {
        _uiState.update {
            it.copy(selectedCategory = "all", priceRange = "all", sortBy = "featured", searchQuery = "")
        }
    }

    // Cart & Wishlist
    fun setCartSheetOpen(open: Boolean) {
        _uiState.update { it.copy(showCartSheet = open) }
    }

    fun addToCart(product: Product) {
        if (!product.inStock) {
            openQuoteModal(product)
            return
        }
        viewModelScope.launch {
            val existing = _uiState.value.cart.find { it.product.id == product.id }
            val newQty = (existing?.quantity ?: 0) + 1
            repository.updateCartQuantity(product.id, newQty)
            val updatedCart = repository.loadCart(_uiState.value.products)
            _uiState.update {
                it.copy(
                    cart = updatedCart,
                    snackbarMessage = "${product.name} added to cart"
                )
            }
        }
    }

    fun updateCartQuantity(productId: Int, quantity: Int) {
        viewModelScope.launch {
            repository.updateCartQuantity(productId, quantity)
            val updatedCart = repository.loadCart(_uiState.value.products)
            _uiState.update { it.copy(cart = updatedCart) }
        }
    }

    fun removeFromCart(productId: Int) {
        updateCartQuantity(productId, 0)
    }

    fun toggleWishlist(productId: Int) {
        viewModelScope.launch {
            val wasInWishlist = _uiState.value.wishlist.contains(productId)
            val updated = repository.toggleWishlist(productId)
            _uiState.update {
                it.copy(
                    wishlist = updated,
                    snackbarMessage = if (wasInWishlist) "Removed from wishlist" else "Saved to wishlist"
                )
            }
        }
    }

    // Modals
    fun viewProductDetails(product: Product?) {
        _uiState.update { it.copy(selectedProduct = product) }
    }

    fun openQuoteModal(product: Product?) {
        _uiState.update { it.copy(quoteProduct = product, quoteSuccessId = null) }
    }

    fun viewInvoice(order: OrderRecord?) {
        _uiState.update { it.copy(viewingInvoice = order) }
    }

    fun submitQuote(
        product: Product,
        customerName: String,
        mobileNumber: String,
        email: String,
        quantity: Int,
        notes: String
    ) {
        viewModelScope.launch {
            val quote = repository.submitQuote(product, customerName, mobileNumber, email, quantity, notes)
            _uiState.update {
                it.copy(
                    quoteSuccessId = quote.id,
                    snackbarMessage = "Quote request ${quote.id} submitted!"
                )
            }
        }
    }

    // Checkout & Orders
    fun proceedToCheckout() {
        _uiState.update { it.copy(showCartSheet = false) }
        if (_uiState.value.user == null) {
            navigateTo(AppPage.LOGIN)
            _uiState.update { it.copy(snackbarMessage = "Please sign in to proceed to checkout") }
        } else {
            navigateTo(AppPage.CHECKOUT)
        }
    }

    fun placeOrder(customer: OrderCustomerInfo, paymentMethod: String) {
        val currentUser = _uiState.value.user ?: return
        val currentCart = _uiState.value.cart
        if (currentCart.isEmpty()) return

        viewModelScope.launch {
            val order = repository.placeOrder(currentUser.id, currentCart, customer, paymentMethod)
            val userOrders = repository.loadUserOrders(currentUser.id)
            val allOrders = repository.loadAllRecentOrders()
            _uiState.update {
                it.copy(
                    cart = emptyList(),
                    userOrders = userOrders,
                    allRecentOrders = allOrders,
                    lastCompletedOrder = order,
                    currentPage = AppPage.ORDER_CONFIRMATION,
                    snackbarMessage = "Order ${order.orderNumber} confirmed!"
                )
            }
        }
    }

    fun trackOrder(orderNumber: String) {
        val cleaned = orderNumber.trim().uppercase().replace(" ", "")
        if (cleaned.isBlank()) {
            _uiState.update { it.copy(trackedOrder = null, orderTrackError = "Please enter your order number.") }
            return
        }
        viewModelScope.launch {
            val order = repository.trackOrder(cleaned)
            if (order != null) {
                _uiState.update { it.copy(trackedOrder = order, orderTrackError = "") }
            } else {
                _uiState.update {
                    it.copy(
                        trackedOrder = null,
                        orderTrackError = "No order found with that order number. Try ORD-BA4D0059 or an order you placed."
                    )
                }
            }
        }
    }

    // Service Tickets
    fun raiseServiceTicket(
        manufacturerName: String,
        printerModel: String,
        customerName: String,
        mobileNumber: String,
        email: String,
        warrantyStatus: String,
        priority: String,
        issueDetails: String
    ) {
        viewModelScope.launch {
            val userId = _uiState.value.user?.id
            val ticket = repository.submitServiceTicket(
                userId = userId,
                manufacturerName = manufacturerName,
                printerModel = printerModel,
                customerName = customerName,
                mobileNumber = mobileNumber,
                email = email,
                warrantyStatus = warrantyStatus,
                priority = priority,
                issueDetails = issueDetails
            )
            val tickets = repository.loadServiceTickets(userId)
            _uiState.update {
                it.copy(
                    serviceTickets = tickets,
                    lastRaisedTicketNumber = ticket.ticketNumber,
                    snackbarMessage = "Service ticket ${ticket.ticketNumber} raised!"
                )
            }
        }
    }

    fun trackServiceTicket(ticketNumber: String) {
        val cleaned = ticketNumber.trim().uppercase().replace(" ", "")
        if (cleaned.isBlank()) {
            _uiState.update { it.copy(trackedTicket = null, ticketTrackError = "Enter your service ticket number.") }
            return
        }
        viewModelScope.launch {
            val found = repository.trackServiceTicket(cleaned)
            if (found != null) {
                _uiState.update { it.copy(trackedTicket = found, ticketTrackError = "") }
            } else {
                _uiState.update {
                    it.copy(
                        trackedTicket = null,
                        ticketTrackError = "No ticket found with that number. Try TKT-0485DCE3 or a newly raised ticket."
                    )
                }
            }
        }
    }

    // Auth & Profile
    fun register(name: String, email: String, password: String) {
        viewModelScope.launch {
            val result = repository.register(name, email, password)
            result.onSuccess { user ->
                refreshUserData(user)
                _uiState.update {
                    it.copy(
                        authError = null,
                        authSuccess = "Account created! Welcome, ${user.name}.",
                        currentPage = if (it.cart.isNotEmpty()) AppPage.CHECKOUT else AppPage.ACCOUNT
                    )
                }
            }.onFailure { err ->
                _uiState.update { it.copy(authError = err.message ?: "Unable to create account.") }
            }
        }
    }

    fun login(email: String, password: String) {
        viewModelScope.launch {
            val result = repository.login(email, password)
            result.onSuccess { user ->
                refreshUserData(user)
                _uiState.update {
                    it.copy(
                        authError = null,
                        authSuccess = "Welcome back, ${user.name}!",
                        currentPage = if (it.cart.isNotEmpty()) AppPage.CHECKOUT else AppPage.ACCOUNT
                    )
                }
            }.onFailure { err ->
                _uiState.update { it.copy(authError = err.message ?: "Invalid email or password.") }
            }
        }
    }

    fun loginWithFaceQuickDemo() {
        viewModelScope.launch {
            val user = repository.loginWithFaceDemo()
            refreshUserData(user)
            _uiState.update {
                it.copy(
                    authError = null,
                    authSuccess = "Signed in as ${user.name}",
                    currentPage = if (it.cart.isNotEmpty()) AppPage.CHECKOUT else AppPage.ACCOUNT,
                    snackbarMessage = "Signed in as ${user.name}"
                )
            }
        }
    }

    fun logout() {
        viewModelScope.launch {
            repository.logout()
            val allTickets = repository.loadServiceTickets(null)
            _uiState.update {
                it.copy(
                    user = null,
                    addresses = emptyList(),
                    userOrders = emptyList(),
                    serviceTickets = allTickets,
                    currentPage = AppPage.HOME,
                    snackbarMessage = "Signed out successfully"
                )
            }
        }
    }

    fun updateProfile(name: String, phone: String) {
        val user = _uiState.value.user ?: return
        viewModelScope.launch {
            val updated = repository.updateProfile(user.id, name, phone)
            if (updated != null) {
                _uiState.update { it.copy(user = updated, snackbarMessage = "Profile updated successfully!") }
            }
        }
    }

    fun enableFaceIdForCurrentUser() {
        val user = _uiState.value.user ?: return
        viewModelScope.launch {
            val updated = repository.enableFaceId(user.id)
            if (updated != null) {
                _uiState.update { it.copy(user = updated, snackbarMessage = "Quick Biometric Sign-In enabled") }
            }
        }
    }

    fun saveAddress(
        id: String?,
        label: String,
        firstName: String,
        lastName: String,
        phone: String,
        street: String,
        city: String,
        state: String,
        pincode: String
    ) {
        val user = _uiState.value.user ?: return
        viewModelScope.launch {
            val address = SavedAddress(
                id = id ?: UUID.randomUUID().toString(),
                userId = user.id,
                label = label,
                firstName = firstName.trim(),
                lastName = lastName.trim(),
                phone = phone.trim(),
                street = street.trim(),
                city = city.trim(),
                state = state.trim(),
                pincode = pincode.trim(),
                isDefault = false
            )
            val updated = repository.saveAddress(address)
            _uiState.update {
                it.copy(
                    addresses = updated,
                    snackbarMessage = if (id == null) "Address added!" else "Address updated!"
                )
            }
        }
    }

    fun setDefaultAddress(addressId: String) {
        val user = _uiState.value.user ?: return
        viewModelScope.launch {
            val updated = repository.setDefaultAddress(user.id, addressId)
            _uiState.update { it.copy(addresses = updated, snackbarMessage = "Default address updated") }
        }
    }

    fun deleteAddress(addressId: String) {
        val user = _uiState.value.user ?: return
        viewModelScope.launch {
            val updated = repository.deleteAddress(user.id, addressId)
            _uiState.update { it.copy(addresses = updated, snackbarMessage = "Address deleted") }
        }
    }

    // Contact
    fun submitContact(name: String, email: String, phone: String, message: String) {
        viewModelScope.launch {
            repository.submitContactMessage(name, email, phone, message)
            _uiState.update {
                it.copy(
                    contactSubmitted = true,
                    snackbarMessage = "Thanks! Your message has been received."
                )
            }
        }
    }

    fun resetContactFlag() {
        _uiState.update { it.copy(contactSubmitted = false) }
    }

    fun clearSnackbar() {
        _uiState.update { it.copy(snackbarMessage = null) }
    }

    private suspend fun refreshUserData(user: UserProfile) {
        val addresses = repository.loadAddresses(user.id)
        val orders = repository.loadUserOrders(user.id)
        val tickets = repository.loadServiceTickets(user.id)
        _uiState.update {
            it.copy(
                user = user,
                addresses = addresses,
                userOrders = orders,
                serviceTickets = tickets
            )
        }
    }
}
