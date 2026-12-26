package com.mbinfoware.app.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

// Crisp Premium Light Website Palette — M B Infoware
val CanvasBg = Color(0xFFF6F8FC)
val SurfaceWhite = Color(0xFFFFFFFF)
val SurfaceSoft = Color(0xFFF1F5FB)
val SurfaceTintBlue = Color(0xFFEFF6FF)
val BorderHairline = Color(0xFFE5EBF4)
val BorderStrong = Color(0xFFCBD5E1)
val DisabledContainer = Color(0xFFE2E8F0)

// High-Contrast Readable Ink (WCAG AA/AAA friendly for effortless reading)
val InkPrimary = Color(0xFF0F172A)
val InkSecondary = Color(0xFF475569)
val InkMuted = Color(0xFF64748B)
val DisabledInk = Color(0xFF475569)

// Signature Brand Royal Blue (matching the original M B Infoware website)
val BrandBlue = Color(0xFF2563EB)
val BrandBlueDark = Color(0xFF1D4ED8)
val BrandBlueSoft = Color(0xFFEFF6FF)
val BrandBlueBorder = Color(0xFFBFDBFE)
val BrandSoft = Color(0xFFF1F5FB)

// Clean Functional Green (strictly for genuine success, confirmation, savings & positive status)
val ActionGreen = Color(0xFF16A34A)
val ActionGreenDeep = Color(0xFF15803D)
val ActionGreenSoft = Color(0xFFECFDF5)
val ActionGreenBorder = Color(0xFFBBF7D0)

// Semantic Status
val DangerRed = Color(0xFFDC2626)
val DangerRedDark = Color(0xFFB91C1C)
val DangerSoft = Color(0xFFFEF2F2)
val DangerBorder = Color(0xFFFECACA)
val WarmAmber = Color(0xFFD97706)
val WarmAmberSoft = Color(0xFFFFFBEB)
val WarmAmberBorder = Color(0xFFFDE68A)
val WarmAmberInk = Color(0xFF78350F)

// Compatibility Aliases (so any shared helper tokens stay unified in the clean light palette)
val TextPrimary = InkPrimary
val TextSecondary = InkSecondary
val TextMuted = InkMuted
val QuickGreen = ActionGreen
val QuickGreenDeep = ActionGreenDeep
val QuickGreenSoft = ActionGreenSoft
val EmeraldGreen = ActionGreen
val SuccessGreen = ActionGreen
val WhatsAppGreen = Color(0xFF16A34A)
val SuccessSoft = ActionGreenSoft
val SuccessText = ActionGreenDeep
val StarYellow = Color(0xFFF59E0B)

val Slate950 = Color(0xFF0F172A)
val Slate900 = InkPrimary
val Slate800 = Color(0xFF1E293B)
val Slate700 = Color(0xFF334155)
val Slate600 = InkSecondary
val Slate500 = InkMuted
val Slate400 = Color(0xFF94A3B8)
val Slate300 = BorderStrong
val Slate200 = BorderHairline
val Slate100 = SurfaceSoft
val Slate50 = CanvasBg

/**
 * Centralized semantic color roles for the M B Infoware Design System.
 * Keeps Royal Blue for primary brand actions, Green for genuine success/positive status,
 * Amber for warnings/notices, and Red for destructive actions & errors.
 */
@Immutable
data class MbSemanticColors(
    val primary: Color = BrandBlue,
    val onPrimary: Color = Color.White,
    val primaryContainer: Color = BrandBlueSoft,
    val primaryBorder: Color = BrandBlueBorder,
    val secondary: Color = BrandBlueDark,
    val background: Color = CanvasBg,
    val surface: Color = SurfaceWhite,
    val surfaceVariant: Color = SurfaceSoft,
    val surfaceElevated: Color = SurfaceWhite,
    val outline: Color = BorderStrong,
    val outlineVariant: Color = BorderHairline,
    val textPrimary: Color = InkPrimary,
    val textSecondary: Color = InkSecondary,
    val textDisabled: Color = DisabledInk,
    val disabledContainer: Color = DisabledContainer,
    val success: Color = ActionGreenDeep,
    val successContainer: Color = ActionGreenSoft,
    val successBorder: Color = ActionGreenBorder,
    val warning: Color = WarmAmberInk,
    val warningContainer: Color = WarmAmberSoft,
    val warningBorder: Color = WarmAmberBorder,
    val error: Color = DangerRed,
    val errorContainer: Color = DangerSoft,
    val errorBorder: Color = DangerBorder,
    val information: Color = BrandBlueDark,
    val informationContainer: Color = BrandBlueSoft
) {
    companion object {
        val DEFAULT: MbSemanticColors = MbSemanticColors()
    }
}
