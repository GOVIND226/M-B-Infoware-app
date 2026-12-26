package com.mbinfoware.app.ui.theme

import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.dp

/**
 * 8dp-based spacing system with intermediate 4dp increments for the M B Infoware app.
 */
object MbSpacing {
    val xxs = 4.dp
    val xs = 8.dp
    val sm = 12.dp
    val md = 16.dp
    val lg = 20.dp
    val xl = 24.dp
    val xxl = 32.dp
    val xxxl = 40.dp
    val huge = 48.dp

    val pageHorizontal = 16.dp
    val cardPadding = 18.dp
    val sectionSpacing = 20.dp
    val minTouchTarget = 48.dp
}

/**
 * Standardized corner radii across controls, cards, dialogs, and bottom sheets.
 */
object MbRadius {
    val xs = 8.dp
    val smallControl = 10.dp
    val button = 14.dp
    val card = 18.dp
    val largeCard = 22.dp
    val dialog = 24.dp
    val bottomSheet = 26.dp
}

object MbShapesTokens {
    val smallControl = RoundedCornerShape(MbRadius.smallControl)
    val button = RoundedCornerShape(MbRadius.button)
    val card = RoundedCornerShape(MbRadius.card)
    val largeCard = RoundedCornerShape(MbRadius.largeCard)
    val dialog = RoundedCornerShape(MbRadius.dialog)
    val bottomSheet = RoundedCornerShape(topStart = MbRadius.bottomSheet, topEnd = MbRadius.bottomSheet)
    val pill = CircleShape
}

object MbElevation {
    val none = 0.dp
    val subtle = 1.dp
    val raised = 2.dp
    val floating = 6.dp
}
