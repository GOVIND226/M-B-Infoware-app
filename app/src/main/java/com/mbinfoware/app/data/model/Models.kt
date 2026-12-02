package com.mbinfoware.app.data.model

import androidx.annotation.Keep
import androidx.compose.runtime.Immutable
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

    /**
     * Paste M B Infoware's verified 15-character Gujarat GSTIN (e.g. "24ABCDE1234F1Z5") here
     * before publishing to Google Play. While blank, bills display as GST-inclusive Retail Bills
     * without printing a placeholder GSTIN.
     */
    const val GSTIN = ""
    private val GSTIN_REGEX = Regex("^[0-9]{2}[A-Z]{5}[0-9]{4}[A-Z][1-9A-Z]Z[0-9A-Z]$")
    val hasVerifiedGstin: Boolean
        get() = GSTIN_REGEX.matches(GSTIN.trim().uppercase(Locale.ROOT))

    const val MAPS_QUERY = "M B Infoware, Mega Mall, Milan Cinema Road, Surendranagar, Gujarat 363002"
    const val PRIVACY_POLICY_URL = "https://gen-lang-client-0119804476.web.app/privacy-policy.html"
    const val TERMS_URL = "https://gen-lang-client-0119804476.web.app/terms.html"
    const val DELETE_ACCOUNT_WEB_URL = "https://gen-lang-client-0119804476.web.app/delete-account.html"

    fun defaultHsnForCategory(category: String): String = when {
        category.equals("Printers", ignoreCase = true) -> "8443"
        category.equals("Toner & Ink", ignoreCase = true) -> "8443"
        else -> "8471"
    }
}

enum class AppPage {
    HOME,
    SHOP,
    PRODUCT_DETAIL,
    ORDERS,
    ACCOUNT,
    PROFILE_EDIT,
    SECURITY,
    CHECKOUT,
    ORDER_CONFIRMATION,
    ABOUT,
    CONTACT,
    FAQ,
    PRIVACY_POLICY,
    TERMS
}

@Immutable
data class ProductGallerySlide(
    val imageKey: String,
    val imageUrl: String = "",
    val caption: String = ""
)

@Immutable
@Keep
@IgnoreExtraProperties
data class Product(
    @DocumentId val id: String = "",
    val name: String = "",
    val nameLower: String = "",
    val brand: String = "",
    val sku: String = "",
    val category: String = "Printers",
    val price: Long = 0L,
    val mrp: Long = 0L,
    val stock: Long = 0L,
    val shortSpec: String = "",
    val dispatchLabel: String = "25 MINS",
    val description: String = "",
    val longDescription: String = "",
    val imageKey: String = "canon_printer",
    val imageUrl: String = "",
    val imageUrls: List<String> = emptyList(),
    val galleryImageKeys: List<String> = emptyList(),
    val hsnCode: String = "",
    val featured: Boolean = false,
    val active: Boolean = true,
    val rating: Double = 0.0,
    val reviewCount: Long = 0L,
    val specs: List<String> = emptyList(),
    val technicalSpecs: List<String> = emptyList(),
    val inTheBox: List<String> = emptyList(),
    val warrantySummary: String = "",
    val searchTokens: List<String> = emptyList(),
    val deletedAt: Timestamp? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val discountPercent: Int
        get() = if (mrp > price && mrp > 0L) (((mrp - price) * 100) / mrp).toInt() else 0

    val effectiveHsnCode: String
        get() = hsnCode.ifBlank { BusinessInfo.defaultHsnForCategory(category) }

    val primaryImageUrl: String
        get() {
            val firstGalleryUrl = imageUrls.firstOrNull { it.trim().startsWith("https://", ignoreCase = true) }
            return firstGalleryUrl?.trim()
                ?: imageUrl.trim().takeIf { it.startsWith("https://", ignoreCase = true) }.orEmpty()
        }

    val gallerySlides: List<ProductGallerySlide>
        get() {
            val remoteUrls = buildList {
                if (imageUrl.trim().startsWith("https://", ignoreCase = true)) {
                    add(imageUrl.trim())
                }
                imageUrls.forEach { raw ->
                    val clean = raw.trim()
                    if (clean.startsWith("https://", ignoreCase = true)) {
                        add(clean)
                    }
                }
            }.distinct()

            if (remoteUrls.isNotEmpty()) {
                return remoteUrls.mapIndexed { idx, url ->
                    ProductGallerySlide(
                        imageKey = imageKey,
                        imageUrl = url,
                        caption = "Photo ${idx + 1} of ${remoteUrls.size}"
                    )
                }
            }

            val keys = (listOf(imageKey) + galleryImageKeys)
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .distinct()
                .ifEmpty { listOf("canon_printer") }

            return keys.mapIndexed { idx, key ->
                ProductGallerySlide(
                    imageKey = key,
                    imageUrl = "",
                    caption = "Photo ${idx + 1} of ${keys.size}"
                )
            }
        }

    fun matchesSearchQuery(rawQuery: String): Boolean {
        val clean = rawQuery.trim().lowercase(Locale.ROOT)
        if (clean.isEmpty()) return true
        val haystack = "$name $brand $sku $category $shortSpec".lowercase(Locale.ROOT)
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
    shortSpec: String = "",
    brand: String = ""
): List<String> {
    val tokens = linkedSetOf<String>()
    val rawText = "$name $brand $sku $category $shortSpec".lowercase(Locale.ROOT)
    val allWords = rawText
        .split(Regex("[^a-z0-9]+"))
        .filter { it.length >= 2 }
    val hyphenCollapsed = Regex("[a-z0-9]+-[a-z0-9\\-]+")
        .findAll(rawText)
        .map { it.value.replace("-", "") }
        .filter { it.length >= 2 }
        .toList()

    for (word in allWords + hyphenCollapsed) {
        tokens.add(word)
        if (tokens.size >= 30) return tokens.take(30)
    }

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

@Immutable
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

@Immutable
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

@Immutable
@Keep
@IgnoreExtraProperties
data class CartEntry(
    @DocumentId val id: String = "",
    val productId: String = "",
    val productName: String = "",
    val category: String = "Printers",
    val imageKey: String = "canon_printer",
    val imageUrl: String = "",
    val price: Long = 0L,
    val mrp: Long = 0L,
    val quantity: Long = 1L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val lineTotal: Long get() = price * quantity
}

@Immutable
@Keep
@IgnoreExtraProperties
data class WishlistEntry(
    @DocumentId val id: String = "",
    val productId: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null
)

@Immutable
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

@Immutable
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

@Immutable
@Keep
@IgnoreExtraProperties
data class AiFeedbackReport(
    @DocumentId val id: String = "",
    val userId: String = "",
    val messageId: String = "",
    val reason: String = "",
    val details: String = "",
    val assistantExcerpt: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null
)

@Immutable
@Keep
@IgnoreExtraProperties
data class OrderRecord(
    @DocumentId val id: String = "",
    val userId: String = "",
    val orderNumber: String = "",
    val status: String = "Placed",
    val paymentMethod: String = "Cash on Delivery",
    val deliveryNote: String? = null,
    val customerGstin: String? = null,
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
) {
    val cgst: Long get() = gst / 2L
    val sgst: Long get() = gst - cgst
    val grossItemsTotal: Long get() = subtotal + gst
}

@Immutable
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
) {
    val hsnCode: String get() = BusinessInfo.defaultHsnForCategory(category)
}

@Immutable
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
    val status: String = "Pending follow-up",
    val quotedUnitPrice: Long? = null,
    val adminNote: String? = null,
    val validUntil: String? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val quotedTotalPrice: Long?
        get() = quotedUnitPrice?.takeIf { it > 0L }?.let { it * quantity.coerceAtLeast(1L) }
}

@Immutable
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
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Immutable
@Keep
@IgnoreExtraProperties
data class StoreContactSettings(
    @DocumentId val id: String = "general",
    val contactEmail: String = BusinessInfo.EMAIL,
    val contactPhone: String = BusinessInfo.PHONE_DISPLAY,
    val whatsappNumber: String = BusinessInfo.WHATSAPP_NUMBER,
    val storeLocation: String = BusinessInfo.ADDRESS_FULL,
    val gstin: String = BusinessInfo.GSTIN,
    val businessHours: String = BusinessInfo.HOURS,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Immutable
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

@Immutable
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
            brand = "Canon",
            sku = "CN-PIXMA-G3000",
            category = "Printers",
            price = 13499L,
            mrp = 15999L,
            stock = 14L,
            shortSpec = "Wi-Fi • MegaTank • Print/Scan/Copy",
            dispatchLabel = "25 MINS",
            description = "High-yield refillable ink tank wireless All-in-One printer engineered for home offices and small businesses with ultra-low cost per page.",
            longDescription = "Designed for high-volume everyday printing in homes, shops, and offices, the Canon PIXMA G3000 combines integrated front-facing refillable ink tanks with wireless smartphone & laptop printing. Print crisp GST invoices, school assignments, and borderless colour photos up to A4 without worrying about frequent cartridge replacements.",
            imageKey = "canon_printer",
            galleryImageKeys = listOf("canon_printer", "printers_banner", "toner_banner"),
            hsnCode = "8443",
            featured = true,
            active = true,
            rating = 0.0,
            reviewCount = 0L,
            specs = listOf(
                "Functions: Print, Scan, Copy",
                "Connectivity: Wi-Fi, USB 2.0, Canon PRINT App",
                "Page Yield: 6,000 Black / 7,000 Colour",
                "Warranty: 1 Year Genuine Canon India"
            ),
            technicalSpecs = listOf(
                "Brand: Canon",
                "Model: PIXMA G3000",
                "Print Technology: Refillable MegaTank Inkjet",
                "Print Resolution: Up to 4800 × 1200 dpi",
                "Print Speed (ISO): 8.8 ipm Black / 5.0 ipm Colour",
                "Scanner Type: Flatbed CIS (600 × 1200 dpi)",
                "Supported Paper Sizes: A4, A5, B5, Letter, Legal, 4×6\" Borderless",
                "Compatible Ink: Canon GI-790 (BK, C, M, Y)"
            ),
            inTheBox = listOf(
                "Canon PIXMA G3000 Wireless All-in-One Printer",
                "4× Genuine Canon GI-790 Ink Bottles (Black + C/M/Y)",
                "2× FINE Print Heads (Black & Colour)",
                "Power Cord & Hi-Speed USB Cable",
                "Setup CD-ROM, User Manual & Canon Warranty Card"
            ),
            warrantySummary = "1 Year Official Canon India Onsite Warranty (or 15,000 pages, whichever is earlier) • Authorised GST Bill from M B Infoware."
        ),
        Product(
            id = "hp_laserjet_m404n",
            name = "HP LaserJet Pro M404n Mono",
            brand = "HP",
            sku = "HP-LJ-M404N",
            category = "Printers",
            price = 21999L,
            mrp = 25490L,
            stock = 9L,
            shortSpec = "38 PPM • Gigabit Ethernet • Laser",
            dispatchLabel = "30 MINS",
            description = "Enterprise-grade monochrome laser printer built for high-speed office teams with built-in Ethernet networking and dynamic security.",
            longDescription = "Built for busy CA firms, GIDC industrial offices, banks, and schools across Surendranagar, the HP LaserJet Pro M404n wakes up and prints its first page in as fast as 6.3 seconds. Shared Gigabit Ethernet lets your entire office network print reliably with crisp black text.",
            imageKey = "hp_printer",
            galleryImageKeys = listOf("hp_printer", "printers_banner", "toner_banner"),
            hsnCode = "8443",
            featured = true,
            active = true,
            rating = 0.0,
            reviewCount = 0L,
            specs = listOf(
                "Print Speed: Up to 38 pages/min",
                "Duty Cycle: 80,000 pages monthly",
                "Connectivity: Gigabit Ethernet & Hi-Speed USB",
                "Warranty: 1 Year HP Onsite Support"
            ),
            technicalSpecs = listOf(
                "Brand: HP",
                "Model: LaserJet Pro M404n (W1A52A)",
                "Print Technology: Monochrome Laser",
                "Print Speed: Up to 38 ppm (A4)",
                "First Page Out: As fast as 6.3 seconds",
                "Input Capacity: 100-sheet multipurpose + 250-sheet tray",
                "Processor / Memory: 1200 MHz / 256 MB DRAM",
                "Compatible Toner: HP 77A (CF277A) Original LaserJet Toner"
            ),
            inTheBox = listOf(
                "HP LaserJet Pro M404n Printer",
                "Pre-installed Genuine HP 77A Black LaserJet Introductory Toner (~1,500 pages)",
                "Power Cord & USB Cable",
                "Getting Started Guide & HP Warranty Leaflet"
            ),
            warrantySummary = "1 Year Official HP India Next-Business-Day Onsite Warranty • Authorised B2B GST Invoice Included."
        ),
        Product(
            id = "dell_xps_charger_65w",
            name = "Dell 65W USB-C Original Adapter",
            brand = "Dell",
            sku = "DL-USBC-65W",
            category = "Accessories",
            price = 2899L,
            mrp = 3699L,
            stock = 28L,
            shortSpec = "65W PD • Surge Protected • OEM",
            dispatchLabel = "20 MINS",
            description = "Genuine Dell 65W USB-C power adapter with smart voltage regulation and surge protection for XPS, Latitude, and Inspiron laptops.",
            longDescription = "100% original Dell OEM 65W USB Type-C Power Delivery charger engineered with multi-stage surge, over-current, and thermal protection. Automatically negotiates 5V / 9V / 15V / 20V output so you can safely fast-charge Dell XPS, Latitude, Inspiron, Vostro, and USB-C notebooks.",
            imageKey = "dell_charger",
            galleryImageKeys = listOf("dell_charger", "accessories_banner"),
            hsnCode = "8504",
            featured = true,
            active = true,
            rating = 0.0,
            reviewCount = 0L,
            specs = listOf(
                "Output: 65W USB Type-C Power Delivery",
                "Compatibility: Dell XPS, Latitude, Inspiron",
                "Protection: Over-voltage & Thermal Shield",
                "Warranty: 1 Year Replacement Warranty"
            ),
            technicalSpecs = listOf(
                "Brand: Dell",
                "Connector Type: USB Type-C (PD 3.0)",
                "Max Power Output: 65 Watts (20V / 3.25A)",
                "Input Voltage: 100–240V AC, 50–60Hz",
                "Cable Length: 1.8m DC + 1m 3-Pin Indian Power Cord",
                "Safety Certifications: BIS Approved OEM Adapter"
            ),
            inTheBox = listOf(
                "Genuine Dell 65W USB-C AC Power Adapter",
                "3-Pin BIS Certified Indian Power Cord",
                "Safety & Warranty Documentation"
            ),
            warrantySummary = "1 Year Genuine Dell India Replacement Warranty • Original Serialised Box Pack."
        ),
        Product(
            id = "logitech_mx_master_3",
            name = "Logitech MX Master 3S Wireless",
            brand = "Logitech",
            sku = "LG-MX3S-GR",
            category = "Accessories",
            price = 8495L,
            mrp = 10995L,
            stock = 16L,
            shortSpec = "8000 DPI • Quiet Clicks • Multi-OS",
            dispatchLabel = "20 MINS",
            description = "Flagship ergonomic productivity mouse with MagSpeed electromagnetic scrolling, 8000 DPI Darkfield glass tracking, and 3-device Easy-Switch.",
            longDescription = "Meet Logitech's flagship wireless mouse built for designers, developers, accountants, and power users. Quiet Click switches reduce click noise by 90%, the machined steel MagSpeed wheel scrolls 1,000 lines per second, and the upgraded 8,000 DPI sensor tracks effortlessly even on glass desks.",
            imageKey = "logitech_mouse",
            galleryImageKeys = listOf("logitech_mouse", "accessories_banner"),
            hsnCode = "8471",
            featured = true,
            active = true,
            rating = 0.0,
            reviewCount = 0L,
            specs = listOf(
                "Sensor: 8000 DPI Darkfield (tracks on glass)",
                "Scroll: MagSpeed 1,000 lines/sec wheel",
                "Connectivity: Logi Bolt USB + Bluetooth",
                "Battery: Up to 70 days USB-C fast charge"
            ),
            technicalSpecs = listOf(
                "Brand: Logitech",
                "Model: MX Master 3S (Graphite)",
                "Sensor Resolution: 200 to 8,000 DPI (50 DPI steps)",
                "Buttons: 7 Programmable Buttons + Thumb Wheel",
                "Multi-Device Pairing: Up to 3 devices (Windows, macOS, Linux, iPadOS)",
                "Battery: Rechargeable Li-Po (500 mAh) — 1 min charge = 3 hrs use"
            ),
            inTheBox = listOf(
                "Logitech MX Master 3S Wireless Mouse",
                "Logi Bolt USB Receiver",
                "USB-A to USB-C Charging Cable",
                "User Documentation"
            ),
            warrantySummary = "1 Year Official Logitech India Hardware Limited Warranty."
        ),
        Product(
            id = "hp_12a_toner",
            name = "HP 12A Black LaserJet Toner",
            brand = "HP",
            sku = "HP-Q2612A",
            category = "Toner & Ink",
            price = 4450L,
            mrp = 5399L,
            stock = 35L,
            shortSpec = "2000 Pages • Original Seal • Q2612A",
            dispatchLabel = "15 MINS",
            description = "100% genuine HP 12A (Q2612A) black LaserJet toner cartridge delivering sharp business text and zero drum leakage.",
            longDescription = "Protect your HP LaserJet printer from drum wear and toner leakage with 100% original hologram-sealed HP 12A (Q2612A) black toner cartridges from M B Infoware. Delivers consistent dark text from the first page to the last for legal documents, GST bills, and office ledgers.",
            imageKey = "toner_banner",
            galleryImageKeys = listOf("toner_banner", "hp_printer"),
            hsnCode = "8443",
            featured = false,
            active = true,
            rating = 0.0,
            reviewCount = 0L,
            specs = listOf(
                "Yield: ~2,000 standard pages",
                "Compatible: HP LaserJet 1018, 1020, 1022, M1005",
                "Authenticity: Hologram Sealed Genuine HP",
                "Dispatch: Instant Express Store Pickup / Delivery"
            ),
            technicalSpecs = listOf(
                "Brand: HP",
                "Part Number: Q2612A (HP 12A)",
                "Print Technology: Laser (Black)",
                "Standard Page Yield: ~2,000 pages (ISO/IEC 19752)",
                "Compatible Printers: HP LaserJet 1010, 1012, 1015, 1018, 1020, 1022, 3015, 3020, 3030, 3050, M1005 MFP, M1319f MFP"
            ),
            inTheBox = listOf(
                "1× Factory-Sealed Genuine HP 12A (Q2612A) Black Original LaserJet Toner Cartridge",
                "HP Security Seal & Recycling Guide"
            ),
            warrantySummary = "HP Premium Protection Warranty against manufacturing defects • Verified HP Security Hologram."
        ),
        Product(
            id = "canon_gi790_ink_set",
            name = "Canon GI-790 Original Ink Set (CMYK)",
            brand = "Canon",
            sku = "CN-GI790-SET",
            category = "Toner & Ink",
            price = 2190L,
            mrp = 2650L,
            stock = 42L,
            shortSpec = "4 Bottles • Spill-Free • Genuine",
            dispatchLabel = "15 MINS",
            description = "Complete 4-bottle genuine Canon GI-790 ink pack (Black 135ml + Cyan, Magenta, Yellow 70ml) for PIXMA G1000, G2000, G3000, and G4000 series.",
            longDescription = "Genuine Canon GI-790 4-colour value combo pack formulated specifically for Canon PIXMA G-series MegaTank printheads. Features pigment black ink for smudge-resistant text and dye-based colour inks for vivid borderless photos without printhead clogging.",
            imageKey = "toner_banner",
            galleryImageKeys = listOf("toner_banner", "canon_printer"),
            hsnCode = "3215",
            featured = false,
            active = true,
            rating = 0.0,
            reviewCount = 0L,
            specs = listOf(
                "Pack: Black (135ml) + C/M/Y (70ml each)",
                "Compatible: Canon PIXMA G1000 / G2000 / G3000 / G4000",
                "Nozzle: Anti-spill precision refill tips",
                "Warranty: Genuine Canon India Stock"
            ),
            technicalSpecs = listOf(
                "Brand: Canon",
                "Model: GI-790 CMYK 4-Bottle Set",
                "Ink Volume: 135 ml Black (Pigment) + 70 ml × 3 Cyan/Magenta/Yellow (Dye)",
                "Composite Page Yield: Up to 6,000 Black / 7,000 Colour pages",
                "Compatible Printers: PIXMA G1000, G1010, G2000, G2010, G2012, G3000, G3010, G3012, G4000, G4010"
            ),
            inTheBox = listOf(
                "1× Canon GI-790 BK Black Ink Bottle (135 ml)",
                "1× Canon GI-790 C Cyan Ink Bottle (70 ml)",
                "1× Canon GI-790 M Magenta Ink Bottle (70 ml)",
                "1× Canon GI-790 Y Yellow Ink Bottle (70 ml)"
            ),
            warrantySummary = "100% Genuine Sealed Canon India Consumables with Hologram."
        )
    ).map { product ->
        product.copy(
            nameLower = product.name.lowercase(Locale.ROOT),
            searchTokens = buildProductSearchTokens(
                name = product.name,
                sku = product.sku,
                category = product.category,
                shortSpec = product.shortSpec,
                brand = product.brand
            )
        )
    }
}

object FaqCatalog {
    val items = listOf(
        FaqItem(
            category = "Orders & Express Dispatch",
            question = "How fast does M B Infoware dispatch orders in Surendranagar?",
            answer = "In-stock printers, toners, and accessories are dispatched within 25–45 minutes across Surendranagar (363001), Surendranagar GIDC (363002), Ratanpar & Joravarnagar (363020), Wadhwan (363030), and Wadhwan GIDC (363035) from our Mega Mall showroom."
        ),
        FaqItem(
            category = "Orders & Express Dispatch",
            question = "Which areas and pincodes do you currently deliver to?",
            answer = "App checkout currently covers Surendranagar (363001), Surendranagar GIDC (363002), Ratanpar & Joravarnagar (363020), Wadhwan (363030), and Wadhwan GIDC (363035). Buyers outside these pincodes can tap 'Enquire on WhatsApp' at checkout for custom B2B or courier dispatch."
        ),
        FaqItem(
            category = "Pricing & GST Bills",
            question = "Are product prices inclusive of 18% GST?",
            answer = "Yes! All listed product prices already include 18% GST (9% CGST + 9% SGST) — there is no extra tax surprise at checkout. You can view and share your itemized bill anytime inside My Orders."
        ),
        FaqItem(
            category = "Account & Privacy",
            question = "Can I browse products without signing in?",
            answer = "Yes. You can browse our full catalog, specs, and store details as a guest, and sign in with Google only when adding items to your cart, requesting a bulk quote, or checking order status."
        ),
        FaqItem(
            category = "Account & Privacy",
            question = "How can I delete my account and personal data?",
            answer = "Open Account -> Manage Profile (or Account -> Account & Data Privacy) and tap 'Delete Account & Personal Data' to remove your profile, addresses, cart, wishlist, and AI chat history."
        ),
        FaqItem(
            category = "Bulk & Quotes",
            question = "Can I request a custom quote for office or school orders?",
            answer = "Yes! Tap 'Bulk Price' on any product page to submit quantity and GST billing notes, then track and accept your quote right inside the My Orders & Quotes tab."
        )
    )
}

private val inrCurrencyFormatter = object : ThreadLocal<NumberFormat>() {
    override fun initialValue(): NumberFormat =
        NumberFormat.getCurrencyInstance(Locale.forLanguageTag("en-IN")).apply {
            maximumFractionDigits = 0
        }
}

private val displayTimestampFormatter = object : ThreadLocal<SimpleDateFormat>() {
    override fun initialValue(): SimpleDateFormat =
        SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.forLanguageTag("en-IN"))
}

fun formatInr(amount: Long): String =
    requireNotNull(inrCurrencyFormatter.get()).format(amount)

fun formatTimestamp(timestamp: Timestamp?): String {
    val date = timestamp?.toDate() ?: Date()
    return requireNotNull(displayTimestampFormatter.get()).format(date)
}
