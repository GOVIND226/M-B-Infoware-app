package com.mbinfoware.app.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.mbinfoware.app.ui.remoteconfig.StorefrontThemePalette

val LocalStorefrontThemePalette = compositionLocalOf { StorefrontThemePalette.DEFAULT }

private val MbLightColorScheme = lightColorScheme(
    primary = BrandBlue,
    onPrimary = Color.White,
    primaryContainer = BrandBlueSoft,
    onPrimaryContainer = BrandBlueDark,
    secondary = ActionGreen,
    onSecondary = Color.White,
    secondaryContainer = ActionGreenSoft,
    onSecondaryContainer = ActionGreenDeep,
    tertiary = BrandBlueDark,
    onTertiary = Color.White,
    tertiaryContainer = BrandBlueSoft,
    onTertiaryContainer = BrandBlueDark,
    background = CanvasBg,
    onBackground = InkPrimary,
    surface = SurfaceWhite,
    onSurface = InkPrimary,
    surfaceVariant = SurfaceSoft,
    onSurfaceVariant = InkSecondary,
    outline = BorderHairline,
    outlineVariant = BorderStrong,
    error = DangerRed,
    onError = Color.White,
    errorContainer = DangerSoft,
    onErrorContainer = DangerRedDark
)

private val MbShapes = Shapes(
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun MbInfowareTheme(
    remotePalette: StorefrontThemePalette = StorefrontThemePalette.DEFAULT,
    content: @Composable () -> Unit
) {
    val colorScheme = remember(remotePalette) {
        if (remotePalette == StorefrontThemePalette.DEFAULT) {
            MbLightColorScheme
        } else {
            lightColorScheme(
                primary = remotePalette.primary,
                onPrimary = Color.White,
                primaryContainer = remotePalette.primarySoft,
                onPrimaryContainer = remotePalette.accent,
                secondary = remotePalette.secondary,
                onSecondary = Color.White,
                secondaryContainer = remotePalette.secondarySoft,
                onSecondaryContainer = remotePalette.secondary,
                tertiary = remotePalette.accent,
                onTertiary = Color.White,
                tertiaryContainer = remotePalette.primarySoft,
                onTertiaryContainer = remotePalette.accent,
                background = remotePalette.background,
                onBackground = remotePalette.textPrimary,
                surface = remotePalette.surface,
                onSurface = remotePalette.textPrimary,
                surfaceVariant = SurfaceSoft,
                onSurfaceVariant = remotePalette.textSecondary,
                outline = BorderHairline,
                outlineVariant = BorderStrong,
                error = DangerRed,
                onError = Color.White,
                errorContainer = DangerSoft,
                onErrorContainer = DangerRedDark
            )
        }
    }

    CompositionLocalProvider(LocalStorefrontThemePalette provides remotePalette) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = MbTypography,
            shapes = MbShapes,
            content = content
        )
    }
}
