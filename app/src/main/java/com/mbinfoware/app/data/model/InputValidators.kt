package com.mbinfoware.app.data.model

import java.util.Locale
import kotlin.math.roundToLong

enum class DeliveryZone(val badgeLabel: String, val etaDescription: String) {
    EXPRESS_LOCAL(
        badgeLabel = "Express 25–30 Mins Local Delivery",
        etaDescription = "Fast local dispatch from Mega Mall, Surendranagar."
    ),
    GUJARAT_COURIER(
        badgeLabel = "Standard Courier (1–3 Business Days)",
        etaDescription = "Dispatched from Surendranagar via insured Gujarat courier."
    ),
    PAN_INDIA_COURIER(
        badgeLabel = "Standard Courier (3–5 Business Days)",
        etaDescription = "Dispatched from Surendranagar via standard surface/air courier."
    ),
    OUT_OF_SERVICE_AREA(
        badgeLabel = "Outside Current Local Delivery Zone",
        etaDescription = ServiceAreaConfig.DEFAULT_SUMMARY_BANNER
    ),
    INVALID(
        badgeLabel = "Enter a 6-digit Indian Pincode",
        etaDescription = "Please enter a valid 6-digit pincode to confirm delivery availability."
    )
}

data class OrderTotals(
    val grossItemsTotal: Long,
    val subtotal: Long,
    val gst: Long,
    val cgst: Long,
    val sgst: Long,
    val shipping: Long,
    val total: Long,
    val itemsCount: Long
) {
    constructor(
        subtotal: Long,
        gst: Long,
        shipping: Long,
        total: Long,
        itemsCount: Long
    ) : this(
        grossItemsTotal = subtotal + gst,
        subtotal = subtotal,
        gst = gst,
        cgst = gst / 2L,
        sgst = gst - (gst / 2L),
        shipping = shipping,
        total = total,
        itemsCount = itemsCount
    )
}

/**
 * Shared validation and GST-inclusive pricing rules aligned with `firestore.rules`.
 */
object InputValidators {
    const val PAYMENT_CASH_ON_DELIVERY = "Cash on Delivery"
    val ALLOWED_PAYMENT_METHODS = setOf(PAYMENT_CASH_ON_DELIVERY)
    val ALLOWED_ORDER_STATUSES = setOf("Placed", "Processing", "Shipped", "Delivered", "Cancelled")
    val ALLOWED_QUOTE_STATUSES = setOf(
        "Pending follow-up", "Contacted", "Quote Sent", "Accepted", "Closed",
        // Legacy compatibility
        "Pending", "Quoted"
    )
    val ALLOWED_CONTACT_STATUSES = setOf("New", "Read", "Replied", "Reviewed")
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
    val ALLOWED_AI_REPORT_REASONS = setOf(
        "Inaccurate price or product info",
        "Offensive or unsafe content",
        "Unhelpful response",
        "Other"
    )

    val EXPRESS_LOCAL_PINCODES = setOf("363001", "363002", "363020", "363030", "363035")

    private val EMAIL_REGEX = Regex("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$")
    private val DOC_ID_REGEX = Regex("^[a-zA-Z0-9_\\-]{1,128}$")
    private val INDIAN_PINCODE_REGEX = Regex("^[1-9][0-9]{5}$")
    private val GSTIN_REGEX = Regex("^[0-9]{2}[A-Z]{5}[0-9]{4}[A-Z][1-9A-Z]Z[0-9A-Z]$")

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

    fun isValidOptionalGstin(gstin: String): Boolean {
        val clean = gstin.trim().uppercase(Locale.ROOT)
        return clean.isEmpty() || (GSTIN_REGEX.matches(clean) && !clean.contains("XXXXX"))
    }

    fun isValidDocId(id: String): Boolean = DOC_ID_REGEX.matches(id)

    fun classifyPincode(
        pincode: String,
        serviceAreaConfig: ServiceAreaConfig = ServiceAreaConfig.DEFAULT
    ): DeliveryZone {
        val evaluation = serviceAreaConfig.evaluatePincode(pincode)
        return when (evaluation.status) {
            PincodeServiceabilityStatus.INVALID_FORMAT -> DeliveryZone.INVALID
            PincodeServiceabilityStatus.OUT_OF_ZONE -> DeliveryZone.OUT_OF_SERVICE_AREA
            PincodeServiceabilityStatus.SERVICEABLE -> {
                val clean = evaluation.cleanPincode
                when {
                    clean in EXPRESS_LOCAL_PINCODES || evaluation.matchedZone != null ->
                        DeliveryZone.EXPRESS_LOCAL
                    clean.startsWith("36") || clean.startsWith("37") || clean.startsWith("38") || clean.startsWith("39") ->
                        DeliveryZone.GUJARAT_COURIER
                    else -> DeliveryZone.PAN_INDIA_COURIER
                }
            }
        }
    }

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
        paymentMethod: String,
        customerGstin: String = "",
        serviceAreaConfig: ServiceAreaConfig = ServiceAreaConfig.DEFAULT
    ): Boolean {
        return customerName.trim().length in 1..100 &&
            isValidEmail(customerEmail) &&
            isValidPhone(customerPhone) &&
            customerAddress.trim().length in 3..260 &&
            customerCity.trim().length in 2..80 &&
            customerPincode.trim().length in 4..12 &&
            serviceAreaConfig.isPincodeOrderable(customerPincode) &&
            paymentMethod in ALLOWED_PAYMENT_METHODS &&
            isValidOptionalGstin(customerGstin)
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

    /**
     * GST-Inclusive retail pricing calculation:
     * Listed `CartEntry.price` already includes 18% GST (9% CGST + 9% SGST), so customers never
     * see a +18% surprise jump at checkout or pay above MRP. Extracts taxable `subtotal` and
     * `gst` cleanly while remaining 100% compliant with `firestore.rules` rounding checks.
     */
    fun calculateOrderTotals(cartItems: List<CartEntry>): OrderTotals {
        val grossItemsTotal = cartItems.sumOf { it.price * it.quantity }
        val itemsCount = cartItems.sumOf { it.quantity }
        if (grossItemsTotal <= 0L || itemsCount <= 0L) {
            return OrderTotals(
                grossItemsTotal = 0L,
                subtotal = 0L,
                gst = 0L,
                cgst = 0L,
                sgst = 0L,
                shipping = 0L,
                total = 0L,
                itemsCount = 0L
            )
        }
        val subtotal = ((grossItemsTotal * 100.0) / 118.0).roundToLong().coerceAtLeast(1L)
        val gst = (subtotal * 0.18).roundToLong()
        val cgst = gst / 2L
        val sgst = gst - cgst
        val shipping = if (subtotal >= FREE_SHIPPING_THRESHOLD) 0L else FLAT_SHIPPING_FEE
        val total = subtotal + gst + shipping
        return OrderTotals(
            grossItemsTotal = grossItemsTotal,
            subtotal = subtotal,
            gst = gst,
            cgst = cgst,
            sgst = sgst,
            shipping = shipping,
            total = total,
            itemsCount = itemsCount
        )
    }
}
