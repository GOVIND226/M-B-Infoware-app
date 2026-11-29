package com.mbinfoware.app.data.model

import kotlin.math.roundToLong

data class OrderTotals(
    val subtotal: Long,
    val gst: Long,
    val shipping: Long,
    val total: Long,
    val itemsCount: Long
)

/**
 * Shared validation and pricing rules aligned 1:1 with `firestore.rules` so both
 * UI forms and repository writes enforce identical bounds before hitting Cloud Firestore.
 */
object InputValidators {
    const val PAYMENT_CASH_ON_DELIVERY = "Cash on Delivery"
    val ALLOWED_PAYMENT_METHODS = setOf(PAYMENT_CASH_ON_DELIVERY)
    val ALLOWED_TICKET_PRIORITIES = setOf("Standard", "Urgent", "Critical")
    val ALLOWED_LOGIN_METHODS = setOf("GOOGLE", "FACE_VERIFIED", "BIOMETRIC")
    val ALLOWED_SECURITY_EVENTS = setOf(
        "GOOGLE_SIGN_IN",
        "FACE_ENROLLED",
        "FACE_LOGIN_VERIFIED",
        "FACE_LOGIN_FAILED",
        "FACE_REMOVED",
        "BIOMETRIC_UNLOCK",
        "ORDER_PLACED",
        "PROFILE_UPDATED",
        "SHIELD_TOGGLED",
        "ADMIN_ACTION"
    )
    val ALLOWED_SECURITY_STATUSES = setOf("SUCCESS", "BLOCKED", "INFO")

    private val EMAIL_REGEX = Regex("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$")
    private val DOC_ID_REGEX = Regex("^[a-zA-Z0-9_\\-]{1,128}$")

    const val FREE_SHIPPING_THRESHOLD = 5000L
    const val FLAT_SHIPPING_FEE = 149L
    const val MAX_ITEM_QUANTITY = 50L
    const val MAX_ORDER_ITEMS_COUNT = 500L
    const val MAX_CART_DISTINCT_ITEMS = 150
    const val MAX_ORDER_SUBTOTAL = 50_000_000L

    fun isValidEmail(email: String): Boolean {
        val clean = email.trim()
        return clean.length in 3..160 && EMAIL_REGEX.matches(clean)
    }

    fun isValidPhone(phone: String): Boolean {
        val clean = phone.trim()
        val digits = clean.count { it.isDigit() }
        return clean.length in 6..25 && digits >= 6
    }

    fun isValidOptionalPhone(phone: String): Boolean {
        val clean = phone.trim()
        return clean.isEmpty() || (clean.length <= 30 && clean.count { it.isDigit() } >= 6)
    }

    fun isValidDocId(id: String): Boolean = DOC_ID_REGEX.matches(id)

    fun isValidAddressInput(
        recipientName: String,
        phone: String,
        street: String,
        city: String,
        pincode: String
    ): Boolean {
        return recipientName.trim().length in 1..100 &&
            isValidPhone(phone) &&
            street.trim().length in 3..240 &&
            city.trim().length in 2..80 &&
            pincode.trim().length in 4..12
    }

    fun isValidCheckoutInput(
        customerName: String,
        customerEmail: String,
        customerPhone: String,
        customerAddress: String,
        customerCity: String,
        customerPincode: String,
        paymentMethod: String
    ): Boolean {
        return customerName.trim().length in 1..100 &&
            isValidEmail(customerEmail) &&
            isValidPhone(customerPhone) &&
            customerAddress.trim().length in 3..260 &&
            customerCity.trim().length in 2..80 &&
            customerPincode.trim().length in 4..12 &&
            paymentMethod in ALLOWED_PAYMENT_METHODS
    }

    fun isValidServiceTicketInput(
        customerName: String,
        phone: String,
        email: String,
        deviceModel: String,
        issueDescription: String,
        priority: String
    ): Boolean {
        return customerName.trim().length in 1..100 &&
            isValidPhone(phone) &&
            isValidEmail(email) &&
            deviceModel.trim().length in 2..120 &&
            issueDescription.trim().length in 5..1200 &&
            priority in ALLOWED_TICKET_PRIORITIES
    }

    fun isValidQuoteInput(
        customerName: String,
        email: String,
        phone: String,
        quantity: Long
    ): Boolean {
        return customerName.trim().length in 1..100 &&
            isValidEmail(email) &&
            isValidPhone(phone) &&
            quantity in 1L..5000L
    }

    fun isValidContactInput(
        name: String,
        email: String,
        phone: String,
        subject: String,
        message: String
    ): Boolean {
        return name.trim().length in 1..100 &&
            isValidEmail(email) &&
            isValidPhone(phone) &&
            subject.trim().length in 2..120 &&
            message.trim().length in 5..1500
    }

    fun isValidReviewInput(
        authorName: String,
        rating: Long,
        comment: String
    ): Boolean {
        return authorName.trim().length in 1..100 &&
            rating in 1L..5L &&
            comment.trim().length in 3..600
    }

    fun calculateOrderTotals(cartItems: List<CartEntry>): OrderTotals {
        val subtotal = cartItems.sumOf { it.price * it.quantity }
        val gst = (subtotal * 0.18).roundToLong()
        val shipping = if (subtotal == 0L || subtotal >= FREE_SHIPPING_THRESHOLD) 0L else FLAT_SHIPPING_FEE
        val total = subtotal + gst + shipping
        val itemsCount = cartItems.sumOf { it.quantity }
        return OrderTotals(
            subtotal = subtotal,
            gst = gst,
            shipping = shipping,
            total = total,
            itemsCount = itemsCount
        )
    }
}
