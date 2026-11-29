package com.mbinfoware.app.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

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
fun MbInfowareTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = MbLightColorScheme,
        typography = MbTypography,
        shapes = MbShapes,
        content = content
    )
}
