package com.mbinfoware.app.data.model

import androidx.annotation.DrawableRes
import com.mbinfoware.app.R
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object BusinessInfo {
    const val NAME = "M B Infoware"
    const val TAGLINE = "Trusted Since 1995"
    const val PHONE = "+91 9426218263"
    const val PHONE_URI = "tel:+919426218263"
    const val EMAIL = "mbinfoware@gmail.com"
    const val LOCATION = "Shop No. 55-58, Mega Mall, Milan Cinema Road, Ambedkarnagar, Surendranagar - 363002"
    const val HOURS = "Monday to Saturday, 10:00 AM to 7:00 PM"
    const val HOURS_SHORT = "Mon - Sat: 10:00 AM - 7:00 PM"
    const val WHATSAPP_NUMBER = "919426218263"
    const val GSTIN = "24XXXXX1234X1ZX"
    const val MAPS_QUERY_URI = "https://www.google.com/maps/search/?api=1&query=MB+Infoware,+Mega+Mall,+Surendranagar"

    fun whatsappUri(message: String = "Hello MB Infoware, I need help with a product."): String {
        val encoded = java.net.URLEncoder.encode(message, "UTF-8")
        return "https://wa.me/$WHATSAPP_NUMBER?text=$encoded"
    }
}

enum class AppPage(val route: String, val label: String) {
    HOME("home", "Home"),
    SHOP("shop", "Shop"),
    SERVICE("service", "Service"),
    ABOUT("about", "About"),
    CONTACT("contact", "Contact"),
    TRACK_ORDER("track_order", "Track Order"),
    FAQ("faq", "FAQ"),
    ACCOUNT("account", "Account"),
    LOGIN("login", "Sign In"),
    CHECKOUT("checkout", "Checkout"),
    ORDER_CONFIRMATION("order_confirmation", "Order Confirmed")
}

data class Product(
    val id: Int,
    val name: String,
    val category: String, // "printers", "accessories", "toner&ink"
    val brand: String,
    val price: Double,
    val originalPrice: Double,
    val stock: Int,
    val inStock: Boolean,
    val featured: Boolean,
    val rating: Double,
    val reviews: Int,
    val specs: List<String>,
    val imageKey: String
) {
    val discountPercent: Int
        get() = if (originalPrice > price && originalPrice > 0) {
            kotlin.math.round(((originalPrice - price) / originalPrice) * 100.0).toInt()
        } else 0

    @DrawableRes
    fun drawableRes(): Int = productDrawableForKey(imageKey)
}

@DrawableRes
fun productDrawableForKey(key: String): Int = when (key) {
    "canon_printer" -> R.drawable.canon_printer
    "hp_printer" -> R.drawable.hp_printer
    "dell_charger" -> R.drawable.dell_charger
    "logitech_mouse" -> R.drawable.logitech_mouse
    "toner_banner" -> R.drawable.toner_banner
    "printers_banner" -> R.drawable.printers_banner
    "accessories_banner" -> R.drawable.accessories_banner
    else -> R.drawable.canon_printer
}

data class CartItem(
    val product: Product,
    val quantity: Int
)

data class UserProfile(
    val id: String,
    val name: String,
    val email: String,
    val phone: String = "",
    val faceIdEnabled: Boolean = false,
    val createdAt: Long = System.currentTimeMillis()
)

data class SavedAddress(
    val id: String,
    val userId: String,
    val label: String, // Home, Office, Other
    val firstName: String,
    val lastName: String,
    val phone: String,
    val street: String,
    val city: String,
    val state: String,
    val pincode: String,
    val isDefault: Boolean = false
)

data class OrderItem(
    val id: String,
    val productId: Int,
    val name: String,
    val brand: String,
    val price: Double,
    val quantity: Int,
    val imageKey: String
)

data class OrderCustomerInfo(
    val firstName: String,
    val lastName: String,
    val email: String,
    val phone: String,
    val address: String,
    val city: String,
    val state: String,
    val pincode: String
)

data class OrderRecord(
    val id: String,
    val orderNumber: String,
    val userId: String,
    val subtotal: Double,
    val shipping: Double,
    val total: Double,
    val paymentMethod: String, // "cod" or "online"
    val status: String, // Placed, Processing, Shipped, Delivered, Cancelled
    val customer: OrderCustomerInfo,
    val items: List<OrderItem>,
    val createdAt: Long
) {
    val invoiceNumber: String
        get() = orderNumber.replace("ORD-", "INV-")
}

data class ServiceTicket(
    val id: String,
    val ticketNumber: String,
    val userId: String?,
    val manufacturerName: String,
    val printerModel: String,
    val customerName: String,
    val mobileNumber: String,
    val email: String,
    val warrantyStatus: String,
    val priority: String,
    val issueDetails: String,
    val status: String, // Open, In Progress, Resolved, Closed
    val createdAt: Long
) {
    val formattedPrinter: String
        get() = if (manufacturerName.isNotBlank()) "$printerModel ($manufacturerName)" else printerModel
}

data class QuoteRequest(
    val id: String,
    val productId: Int,
    val productName: String,
    val customerName: String,
    val mobileNumber: String,
    val email: String,
    val quantity: Int,
    val notes: String,
    val createdAt: Long
)

data class ContactMessage(
    val id: String,
    val name: String,
    val email: String,
    val phone: String,
    val message: String,
    val createdAt: Long
)

data class FaqItem(val question: String, val answer: String)
data class FaqCategory(val name: String, val questions: List<FaqItem>)

fun formatInr(amount: Double): String {
    val formatter = NumberFormat.getCurrencyInstance(Locale("en", "IN"))
    formatter.maximumFractionDigits = 0
    return formatter.format(amount)
}

fun formatDisplayDate(timestamp: Long): String {
    val sdf = SimpleDateFormat("dd MMM yyyy", Locale("en", "IN"))
    return sdf.format(Date(timestamp))
}

val FaqCatalog: List<FaqCategory> = listOf(
    FaqCategory(
        name = "General",
        questions = listOf(
            FaqItem(
                "What is MB Infoware?",
                "MB Infoware is a trusted technology store based in Surendranagar, Gujarat, serving customers since 1995. We specialize in printers, laptop accessories, toner & ink cartridges, and printer service support."
            ),
            FaqItem(
                "Where is your store located?",
                "We are located at Shop No. 55-58, Mega Mall, Milan Cinema Road, Ambedkarnagar, Surendranagar - 363002, Gujarat. Visit us Monday to Saturday, 10:00 AM to 7:00 PM, or reach us via WhatsApp or phone."
            ),
            FaqItem(
                "Do you offer online ordering?",
                "Yes! You can browse products, add them to your cart, and place orders directly through the app. We also support quote requests for bulk and custom orders."
            )
        )
    ),
    FaqCategory(
        name = "Products",
        questions = listOf(
            FaqItem(
                "What brands do you carry?",
                "We carry products from leading brands including HP, Canon, Epson, Brother, Dell, Logitech, and more. All products are genuine and sourced from authorized channels."
            ),
            FaqItem(
                "Are all products genuine and original?",
                "Absolutely! MB Infoware is committed to selling only genuine, original products. We are authorized dealers for several major printer and accessory brands."
            ),
            FaqItem(
                "Can I get help choosing the right printer?",
                "Yes! Our team can guide you to pick the right printer based on your needs — whether for home, office, or bulk printing. Contact us via WhatsApp or phone for personalized recommendations."
            ),
            FaqItem(
                "Do you sell printer consumables (toner/ink)?",
                "Yes, we stock a wide range of toner cartridges, ink bottles, and other consumables for all major printer brands. Browse them in our Toner & Ink category."
            )
        )
    ),
    FaqCategory(
        name = "Orders & Shipping",
        questions = listOf(
            FaqItem(
                "How do I place an order?",
                "Browse our shop, add products to your cart, proceed to checkout, fill in your shipping details, and choose a payment method. You'll receive an order confirmation with your order number."
            ),
            FaqItem(
                "What payment methods do you accept?",
                "We currently accept Cash on Delivery (COD) and Online Payment (UPI, Cards, Net Banking). You can select your preferred method during checkout."
            ),
            FaqItem(
                "Is shipping free?",
                "Yes! Shipping is free on orders above ₹10,000. For orders below ₹10,000, a nominal shipping fee of ₹99 is charged."
            ),
            FaqItem(
                "How can I track my order?",
                "Use the Track Order screen with your order number (e.g., ORD-BA4D0059) or view your order status anytime in My Account > Order History."
            ),
            FaqItem(
                "Can I cancel or modify my order?",
                "Please contact us as soon as possible via phone or WhatsApp if you need to cancel or modify an order. We'll do our best to accommodate your request before shipment."
            )
        )
    ),
    FaqCategory(
        name = "Service & Repairs",
        questions = listOf(
            FaqItem(
                "How do I raise a printer service ticket?",
                "Go to the Service tab, fill in the service ticket form with your printer details and issue description. You'll receive a unique ticket number (e.g., TKT-0485DCE3) for tracking."
            ),
            FaqItem(
                "How can I track my service ticket?",
                "On the Service screen, use the Track Service Ticket section. Enter your ticket number to see the current status of your repair."
            ),
            FaqItem(
                "What types of printers do you service?",
                "We service printers from all major brands including HP, Canon, Epson, Brother, and Samsung — including inkjet, laser, and multi-function printers."
            ),
            FaqItem(
                "How long does a repair usually take?",
                "Most repairs are completed within 2–5 business days, depending on issue complexity and parts availability. We'll keep you updated via your service ticket."
            )
        )
    ),
    FaqCategory(
        name = "Account & Quotes",
        questions = listOf(
            FaqItem(
                "How do I create an account?",
                "Tap the account icon in the header or the Account tab, then choose Create Account. Register with your name, email, and password."
            ),
            FaqItem(
                "How do I request a product quote?",
                "On any product card or detail screen, tap Get Quote / Request Quote. Fill in your details and quantity and our team will contact you with a customized quotation."
            ),
            FaqItem(
                "Do you offer bulk pricing?",
                "Yes! We offer competitive bulk pricing for offices, schools, and businesses. Use the quote request feature or contact us directly for volume discounts."
            )
        )
    )
)
