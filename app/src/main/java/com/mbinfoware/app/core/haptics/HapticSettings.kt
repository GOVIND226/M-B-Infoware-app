package com.mbinfoware.app.core.haptics

import androidx.compose.runtime.Immutable

/**
 * User-selectable haptic feedback intensity levels.
 */
enum class HapticIntensity(val scale: Float, val label: String) {
    SUBTLE(0.55f, "Subtle"),
    STANDARD(1.0f, "Standard"),
    STRONG(1.45f, "Strong");

    companion object {
        fun fromWire(raw: String?): HapticIntensity =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: STANDARD
    }
}

/**
 * Local device-only haptic feedback preferences. Never stored in Firestore.
 */
@Immutable
data class HapticSettings(
    val enabled: Boolean = true,
    val intensity: HapticIntensity = HapticIntensity.STANDARD
)

