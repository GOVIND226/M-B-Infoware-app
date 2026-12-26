package com.mbinfoware.app.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mbinfoware.app.core.haptics.AndroidHapticHardwareDriver
import com.mbinfoware.app.core.haptics.HapticEngine
import com.mbinfoware.app.core.haptics.HapticPreferences
import com.mbinfoware.app.core.haptics.HapticSettings
import com.mbinfoware.app.core.haptics.LocalHapticEngine
import com.mbinfoware.app.ui.haptics.LocalMbHaptics
import com.mbinfoware.app.ui.haptics.MbHapticController
import com.mbinfoware.app.ui.remoteconfig.StorefrontThemePalette

val LocalStorefrontThemePalette = compositionLocalOf { StorefrontThemePalette.DEFAULT }
val LocalMbColors = staticCompositionLocalOf { MbSemanticColors.DEFAULT }

object MbTheme {
    val colors: MbSemanticColors
        @Composable
        @ReadOnlyComposable
        get() = LocalMbColors.current

    val typography: Typography
        @Composable
        @ReadOnlyComposable
        get() = MaterialTheme.typography

    val spacing: MbSpacing
        get() = MbSpacing

    val shapes: MbShapesTokens
        get() = MbShapesTokens
}

private val MbLightColorScheme = lightColorScheme(
    primary = BrandBlue,
    onPrimary = Color.White,
    primaryContainer = BrandBlueSoft,
    onPrimaryContainer = BrandBlueDark,
    secondary = BrandBlueDark,
    onSecondary = Color.White,
    secondaryContainer = BrandBlueSoft,
    onSecondaryContainer = BrandBlueDark,
    tertiary = ActionGreen,
    onTertiary = Color.White,
    tertiaryContainer = ActionGreenSoft,
    onTertiaryContainer = ActionGreenDeep,
    background = CanvasBg,
    onBackground = InkPrimary,
    surface = SurfaceWhite,
    onSurface = InkPrimary,
    surfaceVariant = SurfaceSoft,
    onSurfaceVariant = InkSecondary,
    outline = BorderStrong,
    outlineVariant = BorderHairline,
    error = DangerRed,
    onError = Color.White,
    errorContainer = DangerSoft,
    onErrorContainer = DangerRedDark
)

private val MbShapes = Shapes(
    small = RoundedCornerShape(MbRadius.smallControl),
    medium = RoundedCornerShape(MbRadius.card),
    large = RoundedCornerShape(MbRadius.largeCard),
    extraLarge = RoundedCornerShape(MbRadius.bottomSheet)
)

@Composable
fun MbInfowareTheme(
    remotePalette: StorefrontThemePalette = StorefrontThemePalette.DEFAULT,
    content: @Composable () -> Unit
) {
    val view = LocalView.current
    val hapticPrefs = remember(view) { HapticPreferences.getInstance(view.context) }
    val hapticSettings by hapticPrefs.settingsFlow.collectAsStateWithLifecycle(initialValue = HapticSettings())
    val latestHapticSettings by rememberUpdatedState(hapticSettings)
    val hapticEngine = remember(view) {
        HapticEngine(
            driver = AndroidHapticHardwareDriver(view.context) { view },
            settingsProvider = { latestHapticSettings }
        )
    }
    val hapticController = remember(hapticEngine) {
        MbHapticController(delegateEngine = hapticEngine)
    }

    val semanticColors = remember(remotePalette) {
        if (remotePalette == StorefrontThemePalette.DEFAULT) {
            MbSemanticColors.DEFAULT
        } else {
            MbSemanticColors(
                primary = remotePalette.primary,
                onPrimary = Color.White,
                primaryContainer = remotePalette.primarySoft,
                primaryBorder = remotePalette.primaryBorder,
                secondary = remotePalette.accent,
                background = remotePalette.background,
                surface = remotePalette.surface,
                surfaceVariant = SurfaceSoft,
                surfaceElevated = remotePalette.surface,
                outline = BorderStrong,
                outlineVariant = BorderHairline,
                textPrimary = remotePalette.textPrimary,
                textSecondary = remotePalette.textSecondary,
                textDisabled = DisabledInk,
                disabledContainer = DisabledContainer,
                success = ActionGreenDeep,
                successContainer = ActionGreenSoft,
                successBorder = ActionGreenBorder,
                warning = WarmAmberInk,
                warningContainer = WarmAmberSoft,
                warningBorder = WarmAmberBorder,
                error = DangerRed,
                errorContainer = DangerSoft,
                errorBorder = DangerBorder,
                information = remotePalette.accent,
                informationContainer = remotePalette.primarySoft
            )
        }
    }

    val colorScheme = remember(remotePalette) {
        if (remotePalette == StorefrontThemePalette.DEFAULT) {
            MbLightColorScheme
        } else {
            lightColorScheme(
                primary = remotePalette.primary,
                onPrimary = Color.White,
                primaryContainer = remotePalette.primarySoft,
                onPrimaryContainer = remotePalette.accent,
                secondary = remotePalette.accent,
                onSecondary = Color.White,
                secondaryContainer = remotePalette.primarySoft,
                onSecondaryContainer = remotePalette.accent,
                tertiary = remotePalette.secondary,
                onTertiary = Color.White,
                tertiaryContainer = remotePalette.secondarySoft,
                onTertiaryContainer = remotePalette.secondary,
                background = remotePalette.background,
                onBackground = remotePalette.textPrimary,
                surface = remotePalette.surface,
                onSurface = remotePalette.textPrimary,
                surfaceVariant = SurfaceSoft,
                onSurfaceVariant = remotePalette.textSecondary,
                outline = BorderStrong,
                outlineVariant = BorderHairline,
                error = DangerRed,
                onError = Color.White,
                errorContainer = DangerSoft,
                onErrorContainer = DangerRedDark
            )
        }
    }

    CompositionLocalProvider(
        LocalStorefrontThemePalette provides remotePalette,
        LocalMbColors provides semanticColors,
        LocalHapticEngine provides hapticEngine,
        LocalMbHaptics provides hapticController
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = MbTypography,
            shapes = MbShapes,
            content = content
        )
    }
}
