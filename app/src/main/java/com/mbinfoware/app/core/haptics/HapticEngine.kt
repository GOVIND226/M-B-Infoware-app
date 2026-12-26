package com.mbinfoware.app.core.haptics

import android.content.Context
import android.os.Build
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.Settings
import android.view.View
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType

/**
 * Hardware abstraction allowing unit tests to verify intensity scaling, unsupported-hardware
 * fallback, and disabled-preference behavior without an Android device.
 */
interface HapticHardwareDriver {
    val hasVibrator: Boolean
    val hasAmplitudeControl: Boolean
    fun isSystemTouchHapticsEnabled(): Boolean
    fun vibrateWaveform(timings: LongArray, scaledAmplitudes: IntArray, fallbackDurationMs: Long): Boolean
    fun performSystemConstant(constant: Int): Boolean
}

/**
 * Production native Android haptic driver using VibratorManager (API 31+), Vibrator (API 24-30),
 * VibrationEffect (API 26+), and View.performHapticFeedback constants.
 * Holds only `applicationContext` to avoid Activity leaks.
 */
class AndroidHapticHardwareDriver(
    context: Context,
    private val viewProvider: () -> View? = { null }
) : HapticHardwareDriver {

    private val appContext: Context = context.applicationContext

    private val vibrator: Vibrator? by lazy(LazyThreadSafetyMode.NONE) {
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val manager = appContext.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
                manager?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                appContext.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            }
        }.getOrNull()
    }

    override val hasVibrator: Boolean
        get() = runCatching { vibrator?.hasVibrator() == true }.getOrDefault(false)

    override val hasAmplitudeControl: Boolean
        get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            runCatching { vibrator?.hasAmplitudeControl() == true }.getOrDefault(false)

    override fun isSystemTouchHapticsEnabled(): Boolean {
        return runCatching {
            Settings.System.getInt(
                appContext.contentResolver,
                Settings.System.HAPTIC_FEEDBACK_ENABLED,
                1
            ) != 0
        }.getOrDefault(true)
    }

    override fun vibrateWaveform(
        timings: LongArray,
        scaledAmplitudes: IntArray,
        fallbackDurationMs: Long
    ): Boolean {
        val target = vibrator ?: return false
        if (!hasVibrator) return false
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val effect = when {
                    hasAmplitudeControl && timings.size == scaledAmplitudes.size ->
                        VibrationEffect.createWaveform(timings, scaledAmplitudes, -1)
                    timings.size <= 2 ->
                        VibrationEffect.createOneShot(fallbackDurationMs, VibrationEffect.DEFAULT_AMPLITUDE)
                    else ->
                        VibrationEffect.createWaveform(timings, -1)
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    val attrs = VibrationAttributes.createForUsage(VibrationAttributes.USAGE_TOUCH)
                    target.vibrate(effect, attrs)
                } else {
                    target.vibrate(effect)
                }
            } else {
                @Suppress("DEPRECATION")
                target.vibrate(timings, -1)
            }
            true
        }.getOrDefault(false)
    }

    override fun performSystemConstant(constant: Int): Boolean {
        val targetView = viewProvider() ?: return false
        if (!targetView.isHapticFeedbackEnabled) return false
        return runCatching { targetView.performHapticFeedback(constant) }.getOrDefault(false)
    }
}

/**
 * Centralized haptic engine enforcing:
 * - User DataStore enable/disable & intensity scaling
 * - System-level touch-haptics respect
 * - Global & per-type cooldowns to eliminate duplicate vibrations
 * - Single execution path (never duplicates View/Compose constant + custom VibrationEffect)
 */
class HapticEngine(
    private val driver: HapticHardwareDriver,
    private val settingsProvider: () -> HapticSettings,
    private val clockMs: () -> Long = { System.currentTimeMillis() },
    private val sdkInt: Int = Build.VERSION.SDK_INT
) {
    private var lastGlobalTriggerMs: Long = -1L
    private val lastTriggerByType = mutableMapOf<HapticType, Long>()

    @Synchronized
    fun perform(type: HapticType, composeHaptic: HapticFeedback? = null): Boolean {
        val settings = settingsProvider()
        if (!settings.enabled) return false
        if (!driver.isSystemTouchHapticsEnabled()) return false

        val spec = HapticPatterns.specFor(type)
        val now = clockMs()
        if (lastGlobalTriggerMs >= 0L && (now - lastGlobalTriggerMs) < MIN_GLOBAL_GAP_MS) {
            return false
        }
        val previousForType = lastTriggerByType[type]
        if (previousForType != null && (now - previousForType) < spec.cooldownMs) {
            return false
        }

        val constant = HapticPatterns.platformConstantFor(type, sdkInt)
        val scaledAmplitudes = HapticPatterns.scaleAmplitudes(spec.amplitudes, settings.intensity)

        val executed = if (
            settings.intensity == HapticIntensity.STANDARD &&
            spec.preferSystemConstantAtStandardIntensity
        ) {
            val performedViaCompose = if (type == HapticType.MICRO_TICK && composeHaptic != null) {
                runCatching {
                    composeHaptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    true
                }.getOrDefault(false)
            } else {
                false
            }
            performedViaCompose ||
                driver.performSystemConstant(constant) ||
                (driver.hasVibrator && driver.vibrateWaveform(spec.timings, scaledAmplitudes, spec.fallbackDurationMs))
        } else {
            if (driver.hasVibrator) {
                driver.vibrateWaveform(spec.timings, scaledAmplitudes, spec.fallbackDurationMs)
            } else {
                driver.performSystemConstant(constant)
            }
        }

        if (executed) {
            lastGlobalTriggerMs = now
            lastTriggerByType[type] = now
        }
        return executed
    }

    fun microTick(composeHaptic: HapticFeedback? = null): Boolean = perform(HapticType.MICRO_TICK, composeHaptic)
    fun softTap(): Boolean = perform(HapticType.SOFT_TAP)
    fun click(): Boolean = perform(HapticType.CLICK)
    fun success(): Boolean = perform(HapticType.SUCCESS)
    fun doublePulse(): Boolean = perform(HapticType.DOUBLE_PULSE)
    fun warning(): Boolean = perform(HapticType.WARNING)
    fun error(): Boolean = perform(HapticType.ERROR)
    fun heavyImpact(): Boolean = perform(HapticType.HEAVY_IMPACT)

    companion object {
        const val MIN_GLOBAL_GAP_MS = 25L

        val NO_OP: HapticEngine = HapticEngine(
            driver = object : HapticHardwareDriver {
                override val hasVibrator: Boolean = false
                override val hasAmplitudeControl: Boolean = false
                override fun isSystemTouchHapticsEnabled(): Boolean = false
                override fun vibrateWaveform(timings: LongArray, scaledAmplitudes: IntArray, fallbackDurationMs: Long): Boolean = false
                override fun performSystemConstant(constant: Int): Boolean = false
            },
            settingsProvider = { HapticSettings(enabled = false) }
        )
    }
}

val LocalHapticEngine = staticCompositionLocalOf { HapticEngine.NO_OP }

