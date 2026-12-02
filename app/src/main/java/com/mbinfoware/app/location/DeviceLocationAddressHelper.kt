package com.mbinfoware.app.location

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Address
import android.location.Geocoder
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.CancellationSignal
import android.os.Looper
import androidx.compose.runtime.Immutable
import androidx.core.content.ContextCompat
import com.mbinfoware.app.data.model.BusinessInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale
import kotlin.coroutines.resume

@Immutable
data class DetectedLocationAddress(
    val street: String,
    val city: String,
    val pincode: String,
    val shortLabel: String
)

object DeviceLocationAddressHelper {

    private const val PREFS_NAME = "mb_first_boot_permissions"
    private const val KEY_PROMPTED_V1 = "first_boot_prompted_v1"
    private val INDIAN_PIN_REGEX = Regex("^[1-9][0-9]{5}$")

    fun hasPromptedFirstBootPermissions(context: Context): Boolean {
        return runCatching {
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getBoolean(KEY_PROMPTED_V1, false)
        }.getOrDefault(false)
    }

    fun markFirstBootPermissionsPrompted(context: Context) {
        runCatching {
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putBoolean(KEY_PROMPTED_V1, true)
                .apply()
        }
    }

    fun buildFirstBootPermissionsToRequest(context: Context): Array<String> {
        val needed = mutableListOf<String>()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            needed.add(Manifest.permission.POST_NOTIFICATIONS)
        }
        if (!hasLocationPermission(context)) {
            needed.add(Manifest.permission.ACCESS_FINE_LOCATION)
            needed.add(Manifest.permission.ACCESS_COARSE_LOCATION)
        }
        return needed.toTypedArray()
    }

    fun hasLocationPermission(context: Context): Boolean {
        val fine = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        val coarse = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        return fine || coarse
    }

    suspend fun resolveFallbackLocationAddress(context: Context): DetectedLocationAddress? = withContext(Dispatchers.IO) {
        val appContext = context.applicationContext
        if (!hasLocationPermission(appContext)) return@withContext null

        val locationManager = appContext.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
            ?: return@withContext null

        val location = obtainBestDeviceLocation(locationManager) ?: return@withContext null
        val geocoded = reverseGeocodeFirstAddress(appContext, location.latitude, location.longitude)
        formatDetectedAddress(location, geocoded)
    }

    @SuppressLint("MissingPermission")
    private suspend fun obtainBestDeviceLocation(locationManager: LocationManager): Location? {
        val providers = buildList {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                add(LocationManager.FUSED_PROVIDER)
            }
            add(LocationManager.GPS_PROVIDER)
            add(LocationManager.NETWORK_PROVIDER)
            add(LocationManager.PASSIVE_PROVIDER)
        }.distinct()

        // 1. Recent cached fix (<15 mins old) gives instant zero-wait address resolution
        val nowMs = System.currentTimeMillis()
        val recentCached = providers.mapNotNull { provider ->
            runCatching { locationManager.getLastKnownLocation(provider) }.getOrNull()
        }.maxByOrNull { it.time }

        if (recentCached != null && (nowMs - recentCached.time) <= 15 * 60 * 1000L) {
            return recentCached
        }

        // 2. Active single-shot fix with bounded timeout
        val activeProviders = providers.filter { provider ->
            provider != LocationManager.PASSIVE_PROVIDER &&
                runCatching { locationManager.isProviderEnabled(provider) }.getOrDefault(false)
        }
        for (provider in activeProviders) {
            val fresh = withTimeoutOrNull(6_000L) {
                awaitSingleLocationFix(locationManager, provider)
            }
            if (fresh != null) return fresh
        }

        return recentCached
    }

    @SuppressLint("MissingPermission")
    private suspend fun awaitSingleLocationFix(
        locationManager: LocationManager,
        provider: String
    ): Location? = suspendCancellableCoroutine { cont ->
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val cancelSignal = CancellationSignal()
            cont.invokeOnCancellation { cancelSignal.cancel() }
            runCatching {
                locationManager.getCurrentLocation(
                    provider,
                    cancelSignal,
                    { runnable -> runnable.run() },
                    { loc -> if (cont.isActive) cont.resume(loc) }
                )
            }.onFailure {
                if (cont.isActive) cont.resume(null)
            }
        } else {
            val listener = object : LocationListener {
                override fun onLocationChanged(location: Location) {
                    runCatching { locationManager.removeUpdates(this) }
                    if (cont.isActive) cont.resume(location)
                }
            }
            cont.invokeOnCancellation {
                runCatching { locationManager.removeUpdates(listener) }
            }
            runCatching {
                @Suppress("DEPRECATION")
                locationManager.requestSingleUpdate(provider, listener, Looper.getMainLooper())
            }.onFailure {
                if (cont.isActive) cont.resume(null)
            }
        }
    }

    private suspend fun reverseGeocodeFirstAddress(
        context: Context,
        latitude: Double,
        longitude: Double
    ): Address? {
        if (!Geocoder.isPresent()) return null
        val geocoder = Geocoder(context, Locale.forLanguageTag("en-IN"))
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            withTimeoutOrNull(5_000L) {
                suspendCancellableCoroutine { cont ->
                    runCatching {
                        geocoder.getFromLocation(latitude, longitude, 1) { addresses ->
                            if (cont.isActive) cont.resume(addresses.firstOrNull())
                        }
                    }.onFailure {
                        if (cont.isActive) cont.resume(null)
                    }
                }
            }
        } else {
            runCatching {
                @Suppress("DEPRECATION")
                geocoder.getFromLocation(latitude, longitude, 1)?.firstOrNull()
            }.getOrNull()
        }
    }

    internal fun formatDetectedAddress(location: Location, address: Address?): DetectedLocationAddress {
        val coordSummary = String.format(Locale.US, "%.5f, %.5f", location.latitude, location.longitude)
        if (address == null) {
            return DetectedLocationAddress(
                street = "Current GPS Location ($coordSummary)",
                city = BusinessInfo.CITY,
                pincode = BusinessInfo.PINCODE,
                shortLabel = "GPS Location"
            )
        }

        val rawCity = (address.locality ?: address.subAdminArea ?: address.adminArea ?: BusinessInfo.CITY)
            .trim()
            .ifBlank { BusinessInfo.CITY }
            .take(80)

        val rawPin = address.postalCode?.trim().orEmpty()
        val safePin = when {
            INDIAN_PIN_REGEX.matches(rawPin) -> rawPin
            rawCity.contains("Surendranagar", ignoreCase = true) || rawCity.contains("Wadhwan", ignoreCase = true) -> BusinessInfo.PINCODE
            else -> "363001"
        }

        val streetParts = linkedSetOf<String>()
        listOfNotNull(
            address.featureName?.takeIf { !it.contains("+") && it != rawPin && it != rawCity },
            address.thoroughfare,
            address.subLocality
        ).map { it.trim() }
            .filter { it.isNotBlank() && !it.equals(rawCity, ignoreCase = true) }
            .forEach { streetParts.add(it) }

        val fullLine = runCatching { address.getAddressLine(0) }.getOrNull()?.trim().orEmpty()
        val resolvedStreet = when {
            streetParts.isNotEmpty() -> streetParts.joinToString(", ").take(220)
            fullLine.length >= 3 -> fullLine.substringBefore(", $rawCity").trim().ifBlank { fullLine }.take(220)
            else -> "Near $rawCity ($coordSummary)"
        }.let { if (it.length < 3) "Near $rawCity ($coordSummary)" else it }

        val areaShort = address.subLocality?.trim()?.takeIf { it.isNotBlank() }
            ?: address.thoroughfare?.trim()?.takeIf { it.isNotBlank() }
            ?: rawCity

        return DetectedLocationAddress(
            street = resolvedStreet,
            city = rawCity,
            pincode = safePin,
            shortLabel = areaShort.take(36)
        )
    }
}
