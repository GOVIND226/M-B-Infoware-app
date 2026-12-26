package com.mbinfoware.app.core.haptics

import android.os.Build
import android.view.HapticFeedbackConstants
import kotlin.math.roundToInt

/**
 * Immutable definition of a tactile feedback pattern and its platform haptic constant fallback.
 */
data class HapticPatternSpec(
    val type: HapticType,
    val timings: LongArray,
    val amplitudes: IntArray,
    val fallbackDurationMs: Long,
    val cooldownMs: Long,
    val viewConstantApi24: Int,
    val viewConstantApi30: Int,
    val preferSystemConstantAtStandardIntensity: Boolean
)

/**
 * Centralized mapping from semantic [HapticType] to differentiated native Android waveforms
 * and platform haptic feedback constants.
 */
object HapticPatterns {

    private val specs: Map<HapticType, HapticPatternSpec> = mapOf(
        HapticType.MICRO_TICK to HapticPatternSpec(
            type = HapticType.MICRO_TICK,
            timings = longArrayOf(0L, 8L),
            amplitudes = intArrayOf(0, 75),
            fallbackDurationMs = 8L,
            cooldownMs = 35L,
            viewConstantApi24 = HapticFeedbackConstants.CLOCK_TICK,
            viewConstantApi30 = HapticFeedbackConstants.CLOCK_TICK,
            preferSystemConstantAtStandardIntensity = true
        ),
        HapticType.SOFT_TAP to HapticPatternSpec(
            type = HapticType.SOFT_TAP,
            timings = longArrayOf(0L, 11L),
            amplitudes = intArrayOf(0, 105),
            fallbackDurationMs = 11L,
            cooldownMs = 45L,
            viewConstantApi24 = HapticFeedbackConstants.KEYBOARD_TAP,
            viewConstantApi30 = HapticFeedbackConstants.KEYBOARD_TAP,
            preferSystemConstantAtStandardIntensity = false
        ),
        HapticType.CLICK to HapticPatternSpec(
            type = HapticType.CLICK,
            timings = longArrayOf(0L, 14L),
            amplitudes = intArrayOf(0, 150),
            fallbackDurationMs = 14L,
            cooldownMs = 50L,
            viewConstantApi24 = HapticFeedbackConstants.KEYBOARD_TAP,
            viewConstantApi30 = HapticFeedbackConstants.KEYBOARD_TAP,
            preferSystemConstantAtStandardIntensity = true
        ),
        HapticType.SUCCESS to HapticPatternSpec(
            type = HapticType.SUCCESS,
            timings = longArrayOf(0L, 14L, 45L, 20L),
            amplitudes = intArrayOf(0, 130, 0, 200),
            fallbackDurationMs = 30L,
            cooldownMs = 120L,
            viewConstantApi24 = HapticFeedbackConstants.VIRTUAL_KEY,
            viewConstantApi30 = HapticFeedbackConstants.CONFIRM,
            preferSystemConstantAtStandardIntensity = false
        ),
        HapticType.DOUBLE_PULSE to HapticPatternSpec(
            type = HapticType.DOUBLE_PULSE,
            timings = longArrayOf(0L, 12L, 40L, 12L),
            amplitudes = intArrayOf(0, 145, 0, 145),
            fallbackDurationMs = 25L,
            cooldownMs = 120L,
            viewConstantApi24 = HapticFeedbackConstants.KEYBOARD_TAP,
            viewConstantApi30 = HapticFeedbackConstants.CONFIRM,
            preferSystemConstantAtStandardIntensity = false
        ),
        HapticType.WARNING to HapticPatternSpec(
            type = HapticType.WARNING,
            timings = longArrayOf(0L, 22L, 50L, 18L),
            amplitudes = intArrayOf(0, 175, 0, 120),
            fallbackDurationMs = 35L,
            cooldownMs = 120L,
            viewConstantApi24 = HapticFeedbackConstants.LONG_PRESS,
            viewConstantApi30 = HapticFeedbackConstants.REJECT,
            preferSystemConstantAtStandardIntensity = false
        ),
        HapticType.ERROR to HapticPatternSpec(
            type = HapticType.ERROR,
            timings = longArrayOf(0L, 24L, 40L, 24L, 40L, 30L),
            amplitudes = intArrayOf(0, 210, 0, 210, 0, 235),
            fallbackDurationMs = 55L,
            cooldownMs = 140L,
            viewConstantApi24 = HapticFeedbackConstants.LONG_PRESS,
            viewConstantApi30 = HapticFeedbackConstants.REJECT,
            preferSystemConstantAtStandardIntensity = false
        ),
        HapticType.HEAVY_IMPACT to HapticPatternSpec(
            type = HapticType.HEAVY_IMPACT,
            timings = longArrayOf(0L, 28L),
            amplitudes = intArrayOf(0, 235),
            fallbackDurationMs = 28L,
            cooldownMs = 100L,
            viewConstantApi24 = HapticFeedbackConstants.LONG_PRESS,
            viewConstantApi30 = HapticFeedbackConstants.LONG_PRESS,
            preferSystemConstantAtStandardIntensity = false
        )
    )

    fun specFor(type: HapticType): HapticPatternSpec = requireNotNull(specs[type])

    fun scaleAmplitudes(base: IntArray, intensity: HapticIntensity): IntArray {
        return IntArray(base.size) { idx ->
            val amp = base[idx]
            if (amp <= 0) 0 else (amp * intensity.scale).roundToInt().coerceIn(1, 255)
        }
    }

    fun platformConstantFor(type: HapticType, sdkInt: Int): Int {
        val spec = specFor(type)
        return if (sdkInt >= Build.VERSION_CODES.R) spec.viewConstantApi30 else spec.viewConstantApi24
    }
}

