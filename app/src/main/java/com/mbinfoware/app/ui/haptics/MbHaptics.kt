package com.mbinfoware.app.ui.haptics

import android.content.Context
import android.os.Build
import android.provider.Settings
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalContext
import com.mbinfoware.app.core.haptics.HapticEngine
import com.mbinfoware.app.core.haptics.HapticType
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Semantic tactile feedback categories for M B Infoware.
 */
enum class MbHapticType {
    TICK,
    CLICK,
    SUCCESS,
    WARNING,
    ERROR,
    HEAVY
}

/**
 * Local device-only haptic preferences persisted in SharedPreferences (never stored in Firestore).
 */
object MbHapticPreferences {
    private const val PREFS_NAME = "mb_ui_preferences"
    private const val KEY_HAPTICS_ENABLED = "haptics_enabled"

    private val _enabledFlow = MutableStateFlow(true)
    val enabledFlow: StateFlow<Boolean> = _enabledFlow.asStateFlow()

    @Volatile
    private var initialized = false

    fun ensureLoaded(context: Context) {
        if (initialized) return
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        _enabledFlow.value = prefs.getBoolean(KEY_HAPTICS_ENABLED, true)
        initialized = true
    }

    fun isEnabled(context: Context): Boolean {
        ensureLoaded(context)
        return _enabledFlow.value
    }

    fun setEnabled(context: Context, enabled: Boolean) {
        initialized = true
        _enabledFlow.value = enabled
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_HAPTICS_ENABLED, enabled)
            .apply()
    }
}

/**
 * Centralized native Android haptic controller:
 * - Zero extra permissions required (uses View.performHapticFeedback).
 * - Respects OS-level touch haptic setting and in-app preference.
 * - Debounces duplicate bursts within 45ms.
 */
class MbHapticController(
    private val view: View? = null,
    private val isEnabledProvider: () -> Boolean = { true },
    private val clockMs: () -> Long = { System.currentTimeMillis() },
    private val minIntervalMs: Long = DEFAULT_MIN_INTERVAL_MS,
    private val delegateEngine: HapticEngine? = null
) {
    private var lastTriggerMs: Long = -1L

    fun trigger(type: MbHapticType): Boolean {
        if (delegateEngine != null) {
            return delegateEngine.perform(type.toCoreHapticType())
        }
        if (!isEnabledProvider()) return false
        val now = clockMs()
        if (lastTriggerMs >= 0L && (now - lastTriggerMs) < minIntervalMs) return false
        lastTriggerMs = now
        val targetView = view ?: return true
        if (!targetView.isHapticFeedbackEnabled) return false
        val constant = mapToPlatformConstant(type, Build.VERSION.SDK_INT)
        return runCatching { targetView.performHapticFeedback(constant) }.getOrDefault(false)
    }

    private fun MbHapticType.toCoreHapticType(): HapticType = when (this) {
        MbHapticType.TICK -> HapticType.MICRO_TICK
        MbHapticType.CLICK -> HapticType.CLICK
        MbHapticType.SUCCESS -> HapticType.SUCCESS
        MbHapticType.WARNING -> HapticType.WARNING
        MbHapticType.ERROR -> HapticType.ERROR
        MbHapticType.HEAVY -> HapticType.HEAVY_IMPACT
    }

    fun tick() = trigger(MbHapticType.TICK)
    fun click() = trigger(MbHapticType.CLICK)
    fun success() = trigger(MbHapticType.SUCCESS)
    fun warning() = trigger(MbHapticType.WARNING)
    fun error() = trigger(MbHapticType.ERROR)
    fun heavy() = trigger(MbHapticType.HEAVY)

    companion object {
        const val DEFAULT_MIN_INTERVAL_MS = 45L

        internal fun mapToPlatformConstant(type: MbHapticType, sdkInt: Int): Int = when (type) {
            MbHapticType.TICK -> HapticFeedbackConstants.CLOCK_TICK
            MbHapticType.CLICK -> HapticFeedbackConstants.KEYBOARD_TAP
            MbHapticType.SUCCESS -> if (sdkInt >= Build.VERSION_CODES.R) {
                HapticFeedbackConstants.CONFIRM
            } else {
                HapticFeedbackConstants.VIRTUAL_KEY
            }
            MbHapticType.WARNING -> if (sdkInt >= Build.VERSION_CODES.R) {
                HapticFeedbackConstants.REJECT
            } else {
                HapticFeedbackConstants.LONG_PRESS
            }
            MbHapticType.ERROR -> if (sdkInt >= Build.VERSION_CODES.R) {
                HapticFeedbackConstants.REJECT
            } else {
                HapticFeedbackConstants.LONG_PRESS
            }
            MbHapticType.HEAVY -> HapticFeedbackConstants.LONG_PRESS
        }
    }
}

val LocalMbHaptics = staticCompositionLocalOf {
    MbHapticController(view = null, isEnabledProvider = { false })
}

/**
 * Checks Android's system reduced-motion setting (`ANIMATOR_DURATION_SCALE == 0`).
 */
@Composable
fun rememberReducedMotionEnabled(): Boolean {
    val context = LocalContext.current
    return remember(context) {
        runCatching {
            val scale = Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f
            )
            scale == 0f
        }.getOrDefault(false)
    }
}
