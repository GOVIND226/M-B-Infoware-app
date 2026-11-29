package com.mbinfoware.app.data.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object BusinessInfo {
    const val NAME = "M B Infoware"
    const val TAGLINE = "Smart Tech. Trusted Since 1995."
    const val ESTABLISHED = "1995"
    const val PHONE_DISPLAY = "+91 9426218263"
    const val PHONE_RAW = "+919426218263"
    const val WHATSAPP_NUMBER = "919426218263"
    const val EMAIL = "mbinfoware@gmail.com"
    const val BOOTSTRAP_ADMIN_EMAIL = "patadiagovind07@gmail.com"
    const val HOURS = "Monday to Saturday, 10:00 AM to 7:00 PM"
    const val ADDRESS_SHORT = "Mega Mall, Milan Cinema Rd, Surendranagar"
    const val ADDRESS_FULL =
        "Shop No. 55-58, Mega Mall, Milan Cinema Road, Ambedkarnagar, Surendranagar - 363002"
    const val CITY = "Surendranagar"
    const val STATE = "Gujarat"
    const val PINCODE = "363002"
    const val GSTIN = "24XXXXX1234X1ZX"
    const val MAPS_QUERY = "M B Infoware, Mega Mall, Milan Cinema Road, Surendranagar, Gujarat 363002"
}

enum class AppPage {
    HOME,
    SHOP,
    SERVICE,
    ORDERS,
    ACCOUNT,
    PROFILE_EDIT,
    SECURITY,
    CHECKOUT,
    ORDER_CONFIRMATION,
    ABOUT,
    CONTACT,
    FAQ
}

@Keep
@IgnoreExtraProperties
data class Product(
    @DocumentId val id: String = "",
    val name: String = "",
    val nameLower: String = "",
    val sku: String = "",
    val category: String = "Printers",
    val price: Long = 0L,
    val mrp: Long = 0L,
    val stock: Long = 0L,
    val shortSpec: String = "",
    val dispatchLabel: String = "25 MINS",
    val description: String = "",
    val imageKey: String = "canon_printer",
    val featured: Boolean = false,
    val active: Boolean = true,
    val rating: Double = 4.7,
    val reviewCount: Long = 0L,
    val specs: List<String> = emptyList(),
    val searchTokens: List<String> = emptyList(),
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val discountPercent: Int
        get() = if (mrp > price && mrp > 0L) (((mrp - price) * 100) / mrp).toInt() else 0

    fun matchesSearchQuery(rawQuery: String): Boolean {
        val clean = rawQuery.trim().lowercase(Locale.ROOT)
        if (clean.isEmpty()) return true
        val haystack = "$name $sku $category $shortSpec".lowercase(Locale.ROOT)
        val haystackCompact = haystack.replace("-", "")
        if (haystack.contains(clean) || haystackCompact.contains(clean.replace("-", ""))) return true
        val words = clean.split(Regex("[^a-z0-9]+")).filter { it.isNotBlank() }
        return words.isNotEmpty() && words.all { word ->
            haystack.contains(word) ||
                haystackCompact.contains(word) ||
                searchTokens.any { it.startsWith(word) }
        }
    }
}

fun buildProductSearchTokens(
    name: String,
    sku: String,
    category: String,
    shortSpec: String = ""
): List<String> {
    val tokens = linkedSetOf<String>()
    val rawText = "$name $sku $category $shortSpec".lowercase(Locale.ROOT)
    val allWords = rawText
        .split(Regex("[^a-z0-9]+"))
        .filter { it.length >= 2 }
    val hyphenCollapsed = Regex("[a-z0-9]+-[a-z0-9\\-]+")
        .findAll(rawText)
        .map { it.value.replace("-", "") }
        .filter { it.length >= 2 }
        .toList()

    // 1. Prioritize all full words + hyphen-collapsed variants (e.g., "wi-fi" -> "wifi", "usb-c" -> "usbc")
    for (word in allWords + hyphenCollapsed) {
        tokens.add(word)
        if (tokens.size >= 30) return tokens.take(30)
    }

    // 2. Add prefixes (2..5 chars) for name and SKU words to power fast real-time typing queries
    val primaryWords = "$name $sku"
        .lowercase(Locale.ROOT)
        .split(Regex("[^a-z0-9]+"))
        .filter { it.length >= 2 }

    for (word in primaryWords) {
        val maxPrefix = minOf(word.length, 5)
        for (len in 2..maxPrefix) {
            tokens.add(word.substring(0, len))
            if (tokens.size >= 30) return tokens.take(30)
        }
    }
    return tokens.take(30)
}

@Keep
@IgnoreExtraProperties
data class UserProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val name: String = "",
    val email: String = "",
    val phone: String = "",
    val onboardingCompleted: Boolean = false,
    val faceEnrolled: Boolean = false,
    val faceLoginRequired: Boolean = false,
    val faceSignatureHash: String? = null,
    val screenShieldEnabled: Boolean = false,
    val lastLoginMethod: String = "GOOGLE",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class SavedAddress(
    @DocumentId val id: String = "",
    val label: String = "Home",
    val recipientName: String = "",
    val phone: String = "",
    val street: String = "",
    val city: String = BusinessInfo.CITY,
    val pincode: String = BusinessInfo.PINCODE,
    val defaultAddress: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class CartEntry(
    @DocumentId val id: String = "",
    val productId: String = "",
    val productName: String = "",
    val category: String = "Printers",
    val imageKey: String = "canon_printer",
    val price: Long = 0L,
    val mrp: Long = 0L,
    val quantity: Long = 1L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val lineTotal: Long get() = price * quantity
}

@Keep
@IgnoreExtraProperties
data class WishlistEntry(
    @DocumentId val id: String = "",
    val productId: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class SecurityAuditLog(
    @DocumentId val id: String = "",
    val eventType: String = "GOOGLE_SIGN_IN",
    val status: String = "SUCCESS",
    val deviceInfo: String = "",
    val details: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class AiChatMessageRecord(
    @DocumentId val id: String = "",
    val sender: String = "USER",
    val text: String = "",
    val matchedProductIds: List<String> = emptyList(),
    val sequenceOrder: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class OrderRecord(
    @DocumentId val id: String = "",
    val userId: String = "",
    val orderNumber: String = "",
    val status: String = "Placed",
    val paymentMethod: String = "Cash on Delivery",
    val deliveryNote: String? = null,
    val subtotal: Long = 0L,
    val gst: Long = 0L,
    val shipping: Long = 0L,
    val total: Long = 0L,
    val itemsCount: Long = 0L,
    val itemsSummary: String = "",
    val customerName: String = "",
    val customerEmail: String = "",
    val customerPhone: String = "",
    val customerAddress: String = "",
    val customerCity: String = "",
    val customerPincode: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class OrderLineItem(
    @DocumentId val id: String = "",
    val userId: String = "",
    val orderId: String = "",
    val productId: String = "",
    val productName: String = "",
    val category: String = "",
    val price: Long = 0L,
    val quantity: Long = 1L,
    @ServerTimestamp val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class ServiceTicket(
    @DocumentId val id: String = "",
    val userId: String = "",
    val ticketNumber: String = "",
    val customerName: String = "",
    val phone: String = "",
    val email: String = "",
    val deviceModel: String = "",
    val serialNumber: String? = null,
    val issueDescription: String = "",
    val priority: String = "Standard",
    val status: String = "Open",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class QuoteRequest(
    @DocumentId val id: String = "",
    val userId: String = "",
    val productId: String = "",
    val productName: String = "",
    val customerName: String = "",
    val email: String = "",
    val phone: String = "",
    val quantity: Long = 1L,
    val notes: String? = null,
    val status: String = "Pending",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class ContactInquiry(
    @DocumentId val id: String = "",
    val userId: String = "",
    val name: String = "",
    val email: String = "",
    val phone: String = "",
    val subject: String = "",
    val message: String = "",
    val status: String = "New",
    @ServerTimestamp val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class ProductReview(
    @DocumentId val id: String = "",
    val productId: String = "",
    val userId: String = "",
    val authorName: String = "",
    val rating: Long = 5L,
    val comment: String = "",
    val verifiedBuyer: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

data class FaqItem(
    val category: String,
    val question: String,
    val answer: String
)

object DefaultCatalogSeeds {
    val products: List<Product> = listOf(
        Product(
            id = "canon_pixma_g3000",
            name = "Canon PIXMA G3000 All-in-One",
            sku = "CN-PIXMA-G3000",
            category = "Printers",
            price = 13499L,
            mrp = 15999L,
            stock = 14L,
            shortSpec = "Wi-Fi • MegaTank • Print/Scan/Copy",
            dispatchLabel = "25 MINS",
            description = "High-yield refillable ink tank wireless All-in-One printer engineered for home offices and small businesses with ultra-low cost per page.",
            imageKey = "canon_printer",
            featured = true,
            active = true,
            rating = 4.8,
            reviewCount = 148L,
            specs = listOf(
                "Functions: Print, Scan, Copy",
                "Connectivity: Wi-Fi, USB 2.0, Canon PRINT App",
                "Page Yield: 6,000 Black / 7,000 Colour",
                "Warranty: 1 Year Genuine Canon India"
            )
        ),
        Product(
            id = "hp_laserjet_m404n",
            name = "HP LaserJet Pro M404n Mono",
            sku = "HP-LJ-M404N",
            category = "Printers",
            price = 21999L,
            mrp = 25490L,
            stock = 9L,
            shortSpec = "38 PPM • Gigabit Ethernet • Laser",
            dispatchLabel = "30 MINS",
            description = "Enterprise-grade monochrome laser printer built for high-speed office teams with built-in Ethernet networking and dynamic security.",
            imageKey = "hp_printer",
            featured = true,
            active = true,
            rating = 4.9,
            reviewCount = 96L,
            specs = listOf(
                "Print Speed: Up to 38 pages/min",
                "Duty Cycle: 80,000 pages monthly",
                "Connectivity: Gigabit Ethernet & Hi-Speed USB",
                "Warranty: 1 Year HP Onsite Support"
            )
        ),
        Product(
            id = "dell_xps_charger_65w",
            name = "Dell 65W USB-C Original Adapter",
            sku = "DL-USBC-65W",
            category = "Accessories",
            price = 2899L,
            mrp = 3699L,
            stock = 28L,
            shortSpec = "65W PD • Surge Protected • OEM",
            dispatchLabel = "20 MINS",
            description = "Genuine Dell 65W USB-C power adapter with smart voltage regulation and surge protection for XPS, Latitude, and Inspiron laptops.",
            imageKey = "dell_charger",
            featured = true,
            active = true,
            rating = 4.7,
            reviewCount = 214L,
            specs = listOf(
                "Output: 65W USB Type-C Power Delivery",
                "Compatibility: Dell XPS, Latitude, Inspiron",
                "Protection: Over-voltage & Thermal Shield",
                "Warranty: 1 Year Replacement Warranty"
            )
        ),
        Product(
            id = "logitech_mx_master_3",
            name = "Logitech MX Master 3S Wireless",
            sku = "LG-MX3S-GR",
            category = "Accessories",
            price = 8495L,
            mrp = 10995L,
            stock = 16L,
            shortSpec = "8000 DPI • Quiet Clicks • Multi-OS",
            dispatchLabel = "20 MINS",
            description = "Flagship ergonomic productivity mouse with MagSpeed electromagnetic scrolling, 8000 DPI Darkfield glass tracking, and 3-device Easy-Switch.",
            imageKey = "logitech_mouse",
            featured = true,
            active = true,
            rating = 4.9,
            reviewCount = 183L,
            specs = listOf(
                "Sensor: 8000 DPI Darkfield (tracks on glass)",
                "Scroll: MagSpeed 1,000 lines/sec wheel",
                "Connectivity: Logi Bolt USB + Bluetooth",
                "Battery: Up to 70 days USB-C fast charge"
            )
        ),
        Product(
            id = "hp_12a_toner",
            name = "HP 12A Black LaserJet Toner",
            sku = "HP-Q2612A",
            category = "Toner & Ink",
            price = 4450L,
            mrp = 5399L,
            stock = 35L,
            shortSpec = "2000 Pages • Original Seal • Q2612A",
            dispatchLabel = "15 MINS",
            description = "100% genuine HP 12A (Q2612A) black LaserJet toner cartridge delivering sharp business text and zero drum leakage.",
            imageKey = "toner_banner",
            featured = false,
            active = true,
            rating = 4.8,
            reviewCount = 312L,
            specs = listOf(
                "Yield: ~2,000 standard pages",
                "Compatible: HP LaserJet 1018, 1020, 1022, M1005",
                "Authenticity: Hologram Sealed Genuine HP",
                "Dispatch: Instant Express Store Pickup / Delivery"
            )
        ),
        Product(
            id = "canon_gi790_ink_set",
            name = "Canon GI-790 Original Ink Set (CMYK)",
            sku = "CN-GI790-SET",
            category = "Toner & Ink",
            price = 2190L,
            mrp = 2650L,
            stock = 42L,
            shortSpec = "4 Bottles • Spill-Free • Genuine",
            dispatchLabel = "15 MINS",
            description = "Complete 4-bottle genuine Canon GI-790 ink pack (Black 135ml + Cyan, Magenta, Yellow 70ml) for PIXMA G1000, G2000, G3000, and G4000 series.",
            imageKey = "toner_banner",
            featured = false,
            active = true,
            rating = 4.9,
            reviewCount = 267L,
            specs = listOf(
                "Pack: Black (135ml) + C/M/Y (70ml each)",
                "Compatible: Canon PIXMA G1000 / G2000 / G3000 / G4000",
                "Nozzle: Anti-spill precision refill tips",
                "Warranty: Genuine Canon India Stock"
            )
        )
    ).map { product ->
        product.copy(
            nameLower = product.name.lowercase(Locale.ROOT),
            searchTokens = buildProductSearchTokens(
                name = product.name,
                sku = product.sku,
                category = product.category,
                shortSpec = product.shortSpec
            )
        )
    }
}

object FaqCatalog {
    val items = listOf(
        FaqItem(
            category = "Orders & Express Dispatch",
            question = "How fast does M B Infoware dispatch orders in Surendranagar?",
            answer = "In-stock printers, toners, and accessories are dispatched within 25 minutes across Surendranagar city from our Mega Mall store, or ready immediately for counter pickup."
        ),
        FaqItem(
            category = "Orders & Express Dispatch",
            question = "Do I receive an official GST tax invoice?",
            answer = "Yes. Every order automatically generates a GST-compliant tax invoice with our GSTIN and itemized 18% GST breakdown that you can view and share right inside Order Tracking."
        ),
        FaqItem(
            category = "Account & Privacy",
            question = "Do I need to sign in every time I open the app?",
            answer = "No. Sign in once with your Google account and you will stay logged in automatically whenever you reopen the app until you choose to sign out."
        ),
        FaqItem(
            category = "Account & Privacy",
            question = "Where is my account, cart, and order history stored?",
            answer = "All profiles, addresses, carts, orders, and printer service tickets sync in real time with Cloud Firestore protected by per-user security rules and Google authentication."
        ),
        FaqItem(
            category = "Printer Service",
            question = "Which printer brands do you repair?",
            answer = "Our technicians in Surendranagar service HP, Canon, Epson, Brother, and Samsung ink-tank and laser printers with genuine spare parts and pickup/drop support."
        ),
        FaqItem(
            category = "Bulk & Quotes",
            question = "Can I request a custom quote for office or school orders?",
            answer = "Yes! Tap 'Request Quote' on any product page to submit quantity and GST billing notes. Our team responds with bulk pricing directly on your phone or WhatsApp."
        )
    )
}

fun formatInr(amount: Long): String {
    val format = NumberFormat.getCurrencyInstance(Locale.forLanguageTag("en-IN"))
    format.maximumFractionDigits = 0
    return format.format(amount)
}

fun formatTimestamp(timestamp: Timestamp?): String {
    val date = timestamp?.toDate() ?: Date()
    return SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.forLanguageTag("en-IN")).format(date)
}
