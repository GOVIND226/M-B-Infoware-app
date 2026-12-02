package com.mbinfoware.app.data.model

import androidx.annotation.Keep
import androidx.compose.runtime.Immutable
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

enum class PincodeServiceabilityStatus {
    SERVICEABLE,
    OUT_OF_ZONE,
    INVALID_FORMAT
}

@Immutable
data class PincodeEvaluation(
    val status: PincodeServiceabilityStatus,
    val cleanPincode: String,
    val matchedZone: ServiceZoneEntry?,
    val badgeLabel: String,
    val etaDescription: String
) {
    val isOrderable: Boolean
        get() = status == PincodeServiceabilityStatus.SERVICEABLE
}

@Immutable
@Keep
@IgnoreExtraProperties
data class ServiceZoneEntry(
    val id: String = "",
    val cityOrAreaName: String = "",
    val exactPincodes: List<String> = emptyList(),
    val pincodePrefixes: List<String> = emptyList(),
    val etaBadge: String = "Express Local Delivery (25–45 Mins)",
    val etaDescription: String = "Fast doorstep dispatch from Mega Mall, Surendranagar.",
    val active: Boolean = true
)

/**
 * Cloud-scalable delivery zone configuration backed by `/store_settings/service_areas`.
 *
 * Launch default restricts checkout to Surendranagar & immediate neighboring areas
 * (`363001`, `363002`, `363020`, `363030`, `363035`) while keeping catalog browsing
 * 100% open globally. Expanding to additional cities (e.g., Limbdi, Dhrangadhra, Rajkot,
 * Ahmedabad, or full Gujarat/Pan-India) requires only updating `/store_settings/service_areas`
 * from the Admin App — zero customer app code updates needed.
 */
@Immutable
@Keep
@IgnoreExtraProperties
data class ServiceAreaConfig(
    @DocumentId val id: String = "service_areas",
    val strictZoneLock: Boolean = true,
    val serviceSummaryBanner: String = DEFAULT_SUMMARY_BANNER,
    val allowedPincodes: List<String> = DEFAULT_ALLOWED_PINCODES,
    val zones: List<ServiceZoneEntry> = DEFAULT_SURENDRANAGAR_ZONES,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun evaluatePincode(rawPincode: String): PincodeEvaluation {
        val clean = rawPincode.trim()
        if (!INDIAN_PINCODE_REGEX.matches(clean)) {
            return PincodeEvaluation(
                status = PincodeServiceabilityStatus.INVALID_FORMAT,
                cleanPincode = clean,
                matchedZone = null,
                badgeLabel = DeliveryZone.INVALID.badgeLabel,
                etaDescription = DeliveryZone.INVALID.etaDescription
            )
        }

        val activeZones = zones.filter { it.active }
        val exactZone = activeZones.firstOrNull { zone ->
            zone.exactPincodes.any { it.trim() == clean }
        }
        val prefixZone = if (exactZone == null) {
            activeZones
                .filter { zone ->
                    zone.pincodePrefixes.any { prefix ->
                        val p = prefix.trim()
                        p.isNotEmpty() && clean.startsWith(p)
                    }
                }
                .maxByOrNull { zone ->
                    zone.pincodePrefixes
                        .map { it.trim() }
                        .filter { it.isNotEmpty() && clean.startsWith(it) }
                        .maxOfOrNull { it.length } ?: 0
                }
        } else {
            null
        }

        val flatAllowedZone = if (exactZone == null && prefixZone == null && allowedPincodes.any { it.trim() == clean }) {
            ServiceZoneEntry(
                id = "allowed_$clean",
                cityOrAreaName = "Active Delivery Zone ($clean)",
                exactPincodes = listOf(clean),
                etaBadge = "Local / Approved Delivery",
                etaDescription = "Dispatched from M B Infoware, Mega Mall, Surendranagar."
            )
        } else {
            null
        }

        val matched = exactZone ?: prefixZone ?: flatAllowedZone
        if (matched != null) {
            val label = if (matched.cityOrAreaName.isNotBlank()) {
                "${matched.cityOrAreaName} • ${matched.etaBadge}"
            } else {
                matched.etaBadge
            }
            return PincodeEvaluation(
                status = PincodeServiceabilityStatus.SERVICEABLE,
                cleanPincode = clean,
                matchedZone = matched,
                badgeLabel = label,
                etaDescription = matched.etaDescription
            )
        }

        if (strictZoneLock) {
            return PincodeEvaluation(
                status = PincodeServiceabilityStatus.OUT_OF_ZONE,
                cleanPincode = clean,
                matchedZone = null,
                badgeLabel = DeliveryZone.OUT_OF_SERVICE_AREA.badgeLabel,
                etaDescription = serviceSummaryBanner.ifBlank { DEFAULT_SUMMARY_BANNER }
            )
        }

        val fallbackZone = if (
            clean.startsWith("36") || clean.startsWith("37") ||
            clean.startsWith("38") || clean.startsWith("39")
        ) {
            DeliveryZone.GUJARAT_COURIER
        } else {
            DeliveryZone.PAN_INDIA_COURIER
        }
        return PincodeEvaluation(
            status = PincodeServiceabilityStatus.SERVICEABLE,
            cleanPincode = clean,
            matchedZone = null,
            badgeLabel = fallbackZone.badgeLabel,
            etaDescription = fallbackZone.etaDescription
        )
    }

    fun isPincodeOrderable(rawPincode: String): Boolean =
        evaluatePincode(rawPincode).isOrderable

    fun activePincodesSummary(): String {
        val codes = linkedSetOf<String>()
        zones.filter { it.active }.forEach { zone ->
            zone.exactPincodes.map { it.trim() }.filter { it.isNotEmpty() }.forEach(codes::add)
            zone.pincodePrefixes.map { it.trim() }.filter { it.isNotEmpty() }.forEach { prefix ->
                codes.add("${prefix}xxx")
            }
        }
        allowedPincodes.map { it.trim() }.filter { it.isNotEmpty() }.forEach(codes::add)
        return if (codes.isEmpty()) DEFAULT_ALLOWED_PINCODES.joinToString(", ") else codes.joinToString(", ")
    }

    fun activeAreasSummary(): String {
        val names = zones
            .filter { it.active && it.cityOrAreaName.isNotBlank() }
            .map { it.cityOrAreaName.trim() }
            .distinct()
        return if (names.isEmpty()) {
            "Surendranagar, Surendranagar GIDC, Ratanpar & Joravarnagar, Wadhwan, Wadhwan GIDC"
        } else {
            names.joinToString(", ")
        }
    }

    companion object {
        private val INDIAN_PINCODE_REGEX = Regex("^[1-9][0-9]{5}$")

        const val DEFAULT_SUMMARY_BANNER =
            "Currently delivering in Surendranagar (363001), Surendranagar GIDC (363002), Ratanpar & Joravarnagar (363020), Wadhwan (363030), and Wadhwan GIDC (363035)."

        val DEFAULT_ALLOWED_PINCODES: List<String> = listOf(
            "363001",
            "363002",
            "363020",
            "363030",
            "363035"
        )

        val DEFAULT_SURENDRANAGAR_ZONES: List<ServiceZoneEntry> = listOf(
            ServiceZoneEntry(
                id = "surendranagar_city",
                cityOrAreaName = "Surendranagar",
                exactPincodes = listOf("363001"),
                etaBadge = "Express 25–35 Mins Delivery",
                etaDescription = "Fast doorstep dispatch from Mega Mall, Surendranagar."
            ),
            ServiceZoneEntry(
                id = "surendranagar_gidc",
                cityOrAreaName = "Surendranagar GIDC",
                exactPincodes = listOf("363002"),
                etaBadge = "Express 15–25 Mins Delivery",
                etaDescription = "Immediate local dispatch around Mega Mall & Surendranagar GIDC."
            ),
            ServiceZoneEntry(
                id = "ratanpar_joravarnagar",
                cityOrAreaName = "Ratanpar & Joravarnagar",
                exactPincodes = listOf("363020"),
                etaBadge = "Express 30–45 Mins Delivery",
                etaDescription = "Fast local doorstep delivery to Ratanpar & Joravarnagar."
            ),
            ServiceZoneEntry(
                id = "wadhwan_city",
                cityOrAreaName = "Wadhwan",
                exactPincodes = listOf("363030"),
                etaBadge = "Express 30–45 Mins Delivery",
                etaDescription = "Fast local doorstep delivery across Wadhwan."
            ),
            ServiceZoneEntry(
                id = "wadhwan_gidc",
                cityOrAreaName = "Wadhwan GIDC",
                exactPincodes = listOf("363035"),
                etaBadge = "Express 30–45 Mins Delivery",
                etaDescription = "Fast B2B & doorstep delivery across Wadhwan GIDC."
            )
        )

        val DEFAULT = ServiceAreaConfig()
    }
}
