package com.mbinfoware.app.haptics

import android.os.Build
import android.view.HapticFeedbackConstants
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.mbinfoware.app.core.haptics.HapticEngine
import com.mbinfoware.app.core.haptics.HapticHardwareDriver
import com.mbinfoware.app.core.haptics.HapticIntensity
import com.mbinfoware.app.core.haptics.HapticPatterns
import com.mbinfoware.app.core.haptics.HapticPreferences
import com.mbinfoware.app.core.haptics.HapticSettings
import com.mbinfoware.app.core.haptics.HapticType
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

@OptIn(ExperimentalCoroutinesApi::class)
class HapticSystemTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private class FakeHapticDriver(
        override var hasVibrator: Boolean = true,
        override var hasAmplitudeControl: Boolean = true,
        var systemEnabled: Boolean = true
    ) : HapticHardwareDriver {
        val waveformCalls = mutableListOf<Pair<LongArray, IntArray>>()
        val constantCalls = mutableListOf<Int>()

        override fun isSystemTouchHapticsEnabled(): Boolean = systemEnabled

        override fun vibrateWaveform(
            timings: LongArray,
            scaledAmplitudes: IntArray,
            fallbackDurationMs: Long
        ): Boolean {
            if (!hasVibrator) return false
            waveformCalls.add(timings to scaledAmplitudes)
            return true
        }

        override fun performSystemConstant(constant: Int): Boolean {
            constantCalls.add(constant)
            return true
        }
    }

    @Test
    fun allEightHapticTypes_haveValidPatternSpecsAndSdkConstants() {
        HapticType.entries.forEach { type ->
            val spec = HapticPatterns.specFor(type)
            assertTrue("timings must not be empty for $type", spec.timings.isNotEmpty())
            assertEquals("timings/amplitudes length mismatch for $type", spec.timings.size, spec.amplitudes.size)
            assertTrue("fallbackDurationMs must be positive for $type", spec.fallbackDurationMs > 0L)
            assertTrue("cooldownMs must be positive for $type", spec.cooldownMs > 0L)
        }
        assertEquals(HapticFeedbackConstants.CLOCK_TICK, HapticPatterns.platformConstantFor(HapticType.MICRO_TICK, Build.VERSION_CODES.N))
        assertEquals(HapticFeedbackConstants.CONFIRM, HapticPatterns.platformConstantFor(HapticType.SUCCESS, Build.VERSION_CODES.R))
        assertEquals(HapticFeedbackConstants.REJECT, HapticPatterns.platformConstantFor(HapticType.ERROR, Build.VERSION_CODES.R))
    }

    @Test
    fun intensityScaling_scalesMonotonicallyAndPreservesGaps() {
        val base = intArrayOf(0, 100, 0, 200)
        val subtle = HapticPatterns.scaleAmplitudes(base, HapticIntensity.SUBTLE)
        val standard = HapticPatterns.scaleAmplitudes(base, HapticIntensity.STANDARD)
        val strong = HapticPatterns.scaleAmplitudes(base, HapticIntensity.STRONG)

        assertEquals(0, subtle[0])
        assertEquals(0, standard[2])
        assertEquals(0, strong[0])
        assertTrue(subtle[1] < standard[1])
        assertTrue(standard[1] < strong[1])
        assertEquals(255, strong[3]) // clamped safely at 255
    }

    @Test
    fun disabledPreferenceAndSystemSetting_suppressAllFeedback() {
        val driver = FakeHapticDriver(systemEnabled = true)
        var settings = HapticSettings(enabled = false)
        val engine = HapticEngine(driver, settingsProvider = { settings }, clockMs = { 1000L })

        assertFalse(engine.click())
        assertFalse(engine.success())
        assertTrue(driver.waveformCalls.isEmpty())
        assertTrue(driver.constantCalls.isEmpty())

        settings = HapticSettings(enabled = true)
        driver.systemEnabled = false
        assertFalse(engine.error())
        assertTrue(driver.waveformCalls.isEmpty())
    }

    @Test
    fun unsupportedHardware_fallsBackToSystemConstantGracefully() {
        val driver = FakeHapticDriver(hasVibrator = false, hasAmplitudeControl = false)
        val engine = HapticEngine(
            driver = driver,
            settingsProvider = { HapticSettings(enabled = true, intensity = HapticIntensity.STRONG) },
            clockMs = { 2000L },
            sdkInt = Build.VERSION_CODES.R
        )
        assertTrue(engine.success())
        assertTrue(driver.waveformCalls.isEmpty())
        assertEquals(listOf(HapticFeedbackConstants.CONFIRM), driver.constantCalls)
    }

    @Test
    fun cooldownPrevention_blocksDuplicateEventsWithinWindow() {
        val driver = FakeHapticDriver()
        var now = 5_000L
        val engine = HapticEngine(
            driver = driver,
            settingsProvider = { HapticSettings(enabled = true, intensity = HapticIntensity.STANDARD) },
            clockMs = { now }
        )
        assertTrue(engine.success())
        now = 5_050L // inside 120ms SUCCESS cooldown
        assertFalse(engine.success())
        now = 5_200L // past cooldown
        assertTrue(engine.success())
        assertEquals(2, driver.waveformCalls.size)
    }

    @Test
    fun dataStorePreferences_persistAcrossRestarts() = runTest {
        val file = tempFolder.newFile("mb_haptics_test.preferences_pb")

        val job1: Job = SupervisorJob()
        val scope1 = CoroutineScope(Dispatchers.IO + job1)
        val ds1 = PreferenceDataStoreFactory.create(scope = scope1) { file }
        val prefs1 = HapticPreferences(ds1)
        assertEquals(HapticSettings(enabled = true, intensity = HapticIntensity.STANDARD), prefs1.settingsFlow.first())

        prefs1.setIntensity(HapticIntensity.SUBTLE)
        prefs1.setEnabled(false)
        assertEquals(HapticSettings(enabled = false, intensity = HapticIntensity.SUBTLE), prefs1.settingsFlow.first())
        job1.cancelAndJoin()

        val job2: Job = SupervisorJob()
        val scope2 = CoroutineScope(Dispatchers.IO + job2)
        val ds2 = PreferenceDataStoreFactory.create(scope = scope2) { file }
        val prefs2 = HapticPreferences(ds2)
        assertEquals(HapticSettings(enabled = false, intensity = HapticIntensity.SUBTLE), prefs2.settingsFlow.first())
        job2.cancelAndJoin()
    }
}
