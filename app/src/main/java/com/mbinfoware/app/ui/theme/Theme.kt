package com.mbinfoware.app.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.dp

private val MbLightColorScheme = lightColorScheme(
    primary = BrandBlue,
    onPrimary = SurfaceWhite,
    primaryContainer = BrandSoft,
    onPrimaryContainer = BrandBlueDark,
    secondary = Slate800,
    onSecondary = SurfaceWhite,
    secondaryContainer = Slate100,
    onSecondaryContainer = Slate900,
    tertiary = SuccessGreen,
    onTertiary = SurfaceWhite,
    tertiaryContainer = SuccessSoft,
    onTertiaryContainer = SuccessText,
    background = SurfaceWhite,
    onBackground = Slate900,
    surface = SurfaceWhite,
    onSurface = Slate900,
    surfaceVariant = Slate50,
    onSurfaceVariant = Slate600,
    outline = Slate200,
    outlineVariant = Slate100,
    error = DangerRedDark,
    onError = SurfaceWhite,
    errorContainer = DangerSoft,
    onErrorContainer = DangerRedDark
)

private val MbShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(24.dp)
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

/**
 * Replicates the website's signature `.gradient-bg` / `.cyber-grid-bg`
 * (#F8FAFC background with crisp 32dp x 32dp #E2E8F0 grid lines).
 */
fun Modifier.cyberGridBackground(): Modifier = this.drawBehind {
    drawRect(color = Slate50)
    val stepPx = 32.dp.toPx()
    val lineColor = Slate200.copy(alpha = 0.6f)
    var x = 0f
    while (x <= size.width) {
        drawLine(
            color = lineColor,
            start = Offset(x, 0f),
            end = Offset(x, size.height),
            strokeWidth = 1.dp.toPx()
        )
        x += stepPx
    }
    var y = 0f
    while (y <= size.height) {
        drawLine(
            color = lineColor,
            start = Offset(0f, y),
            end = Offset(size.width, y),
            strokeWidth = 1.dp.toPx()
        )
        y += stepPx
    }
}
