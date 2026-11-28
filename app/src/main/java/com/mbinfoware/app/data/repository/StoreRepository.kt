package com.mbinfoware.app.data.repository

import android.content.Context
import com.mbinfoware.app.data.db.MbDatabaseHelper
import com.mbinfoware.app.data.model.CartItem
import com.mbinfoware.app.data.model.ContactMessage
import com.mbinfoware.app.data.model.OrderCustomerInfo
import com.mbinfoware.app.data.model.OrderItem
import com.mbinfoware.app.data.model.OrderRecord
import com.mbinfoware.app.data.model.Product
import com.mbinfoware.app.data.model.QuoteRequest
import com.mbinfoware.app.data.model.SavedAddress
import com.mbinfoware.app.data.model.ServiceTicket
import com.mbinfoware.app.data.model.UserProfile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.UUID

class StoreRepository(context: Context) {
    private val db = MbDatabaseHelper(context.applicationContext)

    suspend fun loadProducts(): List<Product> = withContext(Dispatchers.IO) {
        db.getAllProducts()
    }

    suspend fun loadCart(products: List<Product>): List<CartItem> = withContext(Dispatchers.IO) {
        val byId = products.associateBy { it.id }
        db.getCartMap().mapNotNull { (productId, qty) ->
            val p = byId[productId] ?: return@mapNotNull null
            CartItem(product = p, quantity = qty)
        }
    }

    suspend fun updateCartQuantity(productId: Int, quantity: Int) = withContext(Dispatchers.IO) {
        db.setCartQuantity(productId, quantity)
    }

    suspend fun clearCart() = withContext(Dispatchers.IO) {
        db.clearCart()
    }

    suspend fun loadWishlist(): Set<Int> = withContext(Dispatchers.IO) {
        db.getWishlistIds()
    }

    suspend fun toggleWishlist(productId: Int): Set<Int> = withContext(Dispatchers.IO) {
        db.toggleWishlist(productId)
        db.getWishlistIds()
    }

    suspend fun loadActiveUser(): UserProfile? = withContext(Dispatchers.IO) {
        db.getActiveUser()
    }

    suspend fun register(name: String, email: String, password: String): Result<UserProfile> =
        withContext(Dispatchers.IO) { db.registerUser(name, email, password) }

    suspend fun login(email: String, password: String): Result<UserProfile> =
        withContext(Dispatchers.IO) { db.loginUser(email, password) }

    suspend fun loginWithFaceDemo(): UserProfile = withContext(Dispatchers.IO) {
        db.loginOrCreateFaceDemoUser()
    }

    suspend fun logout() = withContext(Dispatchers.IO) {
        db.setActiveUser(null)
    }

    suspend fun updateProfile(userId: String, name: String, phone: String): UserProfile? =
        withContext(Dispatchers.IO) { db.updateUserProfile(userId, name, phone) }

    suspend fun enableFaceId(userId: String): UserProfile? =
        withContext(Dispatchers.IO) { db.updateUserFaceId(userId, true) }

    suspend fun loadAddresses(userId: String): List<SavedAddress> = withContext(Dispatchers.IO) {
        db.getAddressesForUser(userId)
    }

    suspend fun saveAddress(address: SavedAddress): List<SavedAddress> = withContext(Dispatchers.IO) {
        db.upsertAddress(address)
        db.getAddressesForUser(address.userId)
    }

    suspend fun setDefaultAddress(userId: String, addressId: String): List<SavedAddress> =
        withContext(Dispatchers.IO) {
            db.setDefaultAddress(userId, addressId)
            db.getAddressesForUser(userId)
        }

    suspend fun deleteAddress(userId: String, addressId: String): List<SavedAddress> =
        withContext(Dispatchers.IO) {
            db.deleteAddress(addressId)
            db.getAddressesForUser(userId)
        }

    suspend fun placeOrder(
        userId: String,
        cart: List<CartItem>,
        customer: OrderCustomerInfo,
        paymentMethod: String
    ): OrderRecord = withContext(Dispatchers.IO) {
        val subtotal = cart.sumOf { it.product.price * it.quantity }
        val shipping = if (subtotal > 0 && subtotal <= 10000.0) 99.0 else 0.0
        val total = subtotal + shipping
        val orderId = UUID.randomUUID().toString()
        val shortCode = orderId.replace("-", "").take(8).uppercase()
        val order = OrderRecord(
            id = orderId,
            orderNumber = "ORD-$shortCode",
            userId = userId,
            subtotal = subtotal,
            shipping = shipping,
            total = total,
            paymentMethod = paymentMethod,
            status = "Placed",
            customer = customer,
            items = cart.map { item ->
                OrderItem(
                    id = UUID.randomUUID().toString(),
                    productId = item.product.id,
                    name = item.product.name,
                    brand = item.product.brand,
                    price = item.product.price,
                    quantity = item.quantity,
                    imageKey = item.product.imageKey
                )
            },
            createdAt = System.currentTimeMillis()
        )
        db.insertOrder(order)
        db.clearCart()
        order
    }

    suspend fun loadUserOrders(userId: String): List<OrderRecord> = withContext(Dispatchers.IO) {
        db.getOrdersForUser(userId)
    }

    suspend fun loadAllRecentOrders(): List<OrderRecord> = withContext(Dispatchers.IO) {
        db.getAllOrders()
    }

    suspend fun trackOrder(orderNumber: String): OrderRecord? = withContext(Dispatchers.IO) {
        db.findOrderByNumber(orderNumber)
    }

    suspend fun submitServiceTicket(
        userId: String?,
        manufacturerName: String,
        printerModel: String,
        customerName: String,
        mobileNumber: String,
        email: String,
        warrantyStatus: String,
        priority: String,
        issueDetails: String
    ): ServiceTicket = withContext(Dispatchers.IO) {
        val id = UUID.randomUUID().toString()
        val shortCode = id.replace("-", "").take(8).uppercase()
        val ticket = ServiceTicket(
            id = id,
            ticketNumber = "TKT-$shortCode",
            userId = userId,
            manufacturerName = manufacturerName.trim(),
            printerModel = printerModel.trim(),
            customerName = customerName.trim(),
            mobileNumber = mobileNumber.trim(),
            email = email.trim(),
            warrantyStatus = warrantyStatus,
            priority = priority,
            issueDetails = issueDetails.trim(),
            status = "Open",
            createdAt = System.currentTimeMillis()
        )
        db.insertServiceTicket(ticket)
        ticket
    }

    suspend fun loadServiceTickets(userId: String?): List<ServiceTicket> = withContext(Dispatchers.IO) {
        if (userId != null) db.getServiceTicketsForUser(userId) else db.getAllServiceTickets()
    }

    suspend fun trackServiceTicket(ticketNumber: String): ServiceTicket? = withContext(Dispatchers.IO) {
        db.findTicketByNumber(ticketNumber)
    }

    suspend fun submitQuote(
        product: Product,
        customerName: String,
        mobileNumber: String,
        email: String,
        quantity: Int,
        notes: String
    ): QuoteRequest = withContext(Dispatchers.IO) {
        val shortCode = UUID.randomUUID().toString().replace("-", "").take(6).uppercase()
        val quote = QuoteRequest(
            id = "QT-$shortCode",
            productId = product.id,
            productName = product.name,
            customerName = customerName.trim(),
            mobileNumber = mobileNumber.trim(),
            email = email.trim(),
            quantity = quantity.coerceAtLeast(1),
            notes = notes.trim(),
            createdAt = System.currentTimeMillis()
        )
        db.insertQuote(quote)
        quote
    }

    suspend fun submitContactMessage(
        name: String,
        email: String,
        phone: String,
        message: String
    ): ContactMessage = withContext(Dispatchers.IO) {
        val msg = ContactMessage(
            id = UUID.randomUUID().toString(),
            name = name.trim(),
            email = email.trim(),
            phone = phone.trim(),
            message = message.trim(),
            createdAt = System.currentTimeMillis()
        )
        db.insertContact(msg)
        msg
    }
}
