package com.mbinfoware.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SearchOff
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.mbinfoware.app.data.model.SavedAddress
import com.mbinfoware.app.data.model.formatInr
import com.mbinfoware.app.ui.haptics.LocalMbHaptics
import com.mbinfoware.app.ui.theme.BorderHairline
import com.mbinfoware.app.ui.theme.BorderStrong
import com.mbinfoware.app.ui.theme.BrandBlue
import com.mbinfoware.app.ui.theme.BrandBlueBorder
import com.mbinfoware.app.ui.theme.BrandBlueSoft
import com.mbinfoware.app.ui.theme.MbElevation
import com.mbinfoware.app.ui.theme.MbRadius
import com.mbinfoware.app.ui.theme.MbShapesTokens
import com.mbinfoware.app.ui.theme.MbSpacing
import com.mbinfoware.app.ui.theme.MbTheme

enum class StatusTone {
    SUCCESS,
    INFO,
    WARNING,
    ERROR,
    NEUTRAL
}

enum class OrderTimelineStageState {
    COMPLETED,
    CURRENT,
    UPCOMING
}

/**
 * Computes connected timeline stage states for OrderTrackingScreen.
 */
fun resolveOrderTimelineStages(
    orderStatus: String,
    steps: List<Pair<String, String>> = listOf(
        "Placed" to "Ordered",
        "Processing" to "Packing",
        "Shipped" to "On the Way",
        "Delivered" to "Delivered"
    )
): List<Pair<String, OrderTimelineStageState>> {
    val activeIdx = steps.indexOfFirst { it.first.equals(orderStatus, ignoreCase = true) }
    val isDelivered = orderStatus.equals("Delivered", ignoreCase = true)
    return steps.mapIndexed { idx, (_, label) ->
        val state = when {
            isDelivered -> OrderTimelineStageState.COMPLETED
            activeIdx < 0 -> OrderTimelineStageState.UPCOMING
            idx < activeIdx -> OrderTimelineStageState.COMPLETED
            idx == activeIdx -> OrderTimelineStageState.CURRENT
            else -> OrderTimelineStageState.UPCOMING
        }
        label to state
    }
}

@Composable
fun PrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    isLoading: Boolean = false,
    leadingIcon: ImageVector? = null,
    trailingIcon: ImageVector? = null,
    playHapticOnClick: Boolean = true,
    testTagValue: String? = null
) {
    val colors = MbTheme.colors
    val haptics = LocalMbHaptics.current
    val tagMod = if (testTagValue != null) modifier.testTag(testTagValue) else modifier
    Button(
        onClick = {
            if (playHapticOnClick) haptics.click()
            onClick()
        },
        enabled = enabled && !isLoading,
        shape = MbShapesTokens.button,
        colors = ButtonDefaults.buttonColors(
            containerColor = colors.primary,
            contentColor = colors.onPrimary,
            disabledContainerColor = colors.disabledContainer,
            disabledContentColor = colors.textDisabled
        ),
        contentPadding = PaddingValues(horizontal = MbSpacing.md, vertical = MbSpacing.sm),
        modifier = tagMod.heightIn(min = 50.dp)
    ) {
        if (isLoading) {
            CircularProgressIndicator(
                color = colors.onPrimary,
                strokeWidth = 2.dp,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(MbSpacing.xs))
        } else if (leadingIcon != null) {
            Icon(leadingIcon, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(MbSpacing.xs))
        }
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
            textAlign = TextAlign.Center
        )
        if (!isLoading && trailingIcon != null) {
            Spacer(modifier = Modifier.width(MbSpacing.xs))
            Icon(trailingIcon, contentDescription = null, modifier = Modifier.size(18.dp))
        }
    }
}

@Composable
fun SecondaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    leadingIcon: ImageVector? = null,
    contentColor: Color = MbTheme.colors.primary,
    borderColor: Color = MbTheme.colors.primaryBorder,
    playHapticOnClick: Boolean = true,
    testTagValue: String? = null
) {
    val colors = MbTheme.colors
    val haptics = LocalMbHaptics.current
    val tagMod = if (testTagValue != null) modifier.testTag(testTagValue) else modifier
    OutlinedButton(
        onClick = {
            if (playHapticOnClick) haptics.click()
            onClick()
        },
        enabled = enabled,
        shape = MbShapesTokens.button,
        border = BorderStroke(1.dp, if (enabled) borderColor else colors.outlineVariant),
        colors = ButtonDefaults.outlinedButtonColors(
            containerColor = colors.surface,
            contentColor = contentColor,
            disabledContentColor = colors.textDisabled
        ),
        contentPadding = PaddingValues(horizontal = MbSpacing.md, vertical = MbSpacing.sm),
        modifier = tagMod.heightIn(min = MbSpacing.minTouchTarget)
    ) {
        if (leadingIcon != null) {
            Icon(leadingIcon, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(MbSpacing.xs))
        }
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
            textAlign = TextAlign.Center
        )
    }
}

@Composable
fun TertiaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    contentColor: Color = MbTheme.colors.primary
) {
    val haptics = LocalMbHaptics.current
    TextButton(
        onClick = {
            haptics.tick()
            onClick()
        },
        enabled = enabled,
        colors = ButtonDefaults.textButtonColors(contentColor = contentColor),
        modifier = modifier.heightIn(min = MbSpacing.minTouchTarget)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold)
        )
    }
}

@Composable
fun DestructiveButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    outlined: Boolean = true,
    leadingIcon: ImageVector? = null,
    testTagValue: String? = null
) {
    val colors = MbTheme.colors
    val haptics = LocalMbHaptics.current
    val tagMod = if (testTagValue != null) modifier.testTag(testTagValue) else modifier
    if (outlined) {
        OutlinedButton(
            onClick = {
                haptics.warning()
                onClick()
            },
            enabled = enabled,
            shape = MbShapesTokens.button,
            border = BorderStroke(1.dp, if (enabled) colors.errorBorder else colors.outlineVariant),
            colors = ButtonDefaults.outlinedButtonColors(
                containerColor = colors.errorContainer,
                contentColor = colors.error,
                disabledContentColor = colors.textDisabled
            ),
            contentPadding = PaddingValues(horizontal = MbSpacing.md, vertical = MbSpacing.sm),
            modifier = tagMod.heightIn(min = MbSpacing.minTouchTarget)
        ) {
            if (leadingIcon != null) {
                Icon(leadingIcon, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(MbSpacing.xs))
            }
            Text(
                text = text,
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                textAlign = TextAlign.Center
            )
        }
    } else {
        Button(
            onClick = {
                haptics.warning()
                onClick()
            },
            enabled = enabled,
            shape = MbShapesTokens.button,
            colors = ButtonDefaults.buttonColors(
                containerColor = colors.error,
                contentColor = Color.White,
                disabledContainerColor = colors.disabledContainer,
                disabledContentColor = colors.textDisabled
            ),
            contentPadding = PaddingValues(horizontal = MbSpacing.md, vertical = MbSpacing.sm),
            modifier = tagMod.heightIn(min = MbSpacing.minTouchTarget)
        ) {
            if (leadingIcon != null) {
                Icon(leadingIcon, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(MbSpacing.xs))
            }
            Text(
                text = text,
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
fun MbIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tint: Color = MbTheme.colors.textPrimary,
    enabled: Boolean = true
) {
    val haptics = LocalMbHaptics.current
    IconButton(
        onClick = {
            haptics.tick()
            onClick()
        },
        enabled = enabled,
        modifier = modifier.size(MbSpacing.minTouchTarget)
    ) {
        Icon(imageVector = icon, contentDescription = contentDescription, tint = tint)
    }
}

@Composable
fun StandardTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    placeholder: String? = null,
    isError: Boolean = false,
    supportingText: String? = null,
    singleLine: Boolean = true,
    minLines: Int = 1,
    maxLines: Int = if (singleLine) 1 else 4,
    readOnly: Boolean = false,
    enabled: Boolean = true,
    leadingIcon: ImageVector? = null,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        placeholder = placeholder?.let { { Text(it) } },
        leadingIcon = leadingIcon?.let { { Icon(it, contentDescription = null, tint = MbTheme.colors.primary) } },
        isError = isError,
        supportingText = supportingText?.let { { Text(it) } },
        singleLine = singleLine,
        minLines = minLines,
        maxLines = maxLines,
        readOnly = readOnly,
        enabled = enabled,
        keyboardOptions = keyboardOptions,
        shape = MbShapesTokens.button,
        modifier = modifier.fillMaxWidth()
    )
}

@Composable
fun MbSubpageTopBar(
    title: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    trailing: (@Composable RowScope.() -> Unit)? = null
) {
    val colors = MbTheme.colors
    Surface(
        color = colors.surface,
        shadowElevation = MbElevation.subtle,
        modifier = modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = MbSpacing.xs, vertical = MbSpacing.xs),
                verticalAlignment = Alignment.CenterVertically
            ) {
                MbIconButton(
                    icon = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Back",
                    onClick = onBack,
                    tint = colors.textPrimary
                )
                Column(modifier = Modifier.weight(1f).padding(horizontal = MbSpacing.xxs)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.ExtraBold),
                        color = colors.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (!subtitle.isNullOrBlank()) {
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.textSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                if (trailing != null) {
                    trailing()
                }
            }
            HorizontalDivider(color = colors.outlineVariant)
        }
    }
}

@Composable
fun SectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    actionLabel: String? = null,
    actionTestTag: String? = null,
    onActionClick: (() -> Unit)? = null
) {
    val colors = MbTheme.colors
    val haptics = LocalMbHaptics.current
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.ExtraBold),
                color = colors.textPrimary
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textSecondary
                )
            }
        }
        if (actionLabel != null && onActionClick != null) {
            val tagMod = if (actionTestTag != null) Modifier.testTag(actionTestTag) else Modifier
            TextButton(
                onClick = {
                    haptics.tick()
                    onActionClick()
                },
                modifier = tagMod.heightIn(min = MbSpacing.minTouchTarget)
            ) {
                Text(
                    text = actionLabel,
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                    color = colors.primary
                )
            }
        }
    }
}

@Composable
fun StatusChip(
    text: String,
    tone: StatusTone,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null
) {
    val colors = MbTheme.colors
    val (bg, fg, border) = when (tone) {
        StatusTone.SUCCESS -> Triple(colors.successContainer, colors.success, colors.successBorder)
        StatusTone.INFO -> Triple(colors.informationContainer, colors.information, colors.primaryBorder)
        StatusTone.WARNING -> Triple(colors.warningContainer, colors.warning, colors.warningBorder)
        StatusTone.ERROR -> Triple(colors.errorContainer, colors.error, colors.errorBorder)
        StatusTone.NEUTRAL -> Triple(colors.surfaceVariant, colors.textSecondary, colors.outlineVariant)
    }
    Surface(
        shape = MbShapesTokens.pill,
        color = bg,
        border = BorderStroke(1.dp, border),
        modifier = modifier
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = MbSpacing.sm, vertical = 5.dp)
        ) {
            if (icon != null) {
                Icon(icon, contentDescription = null, tint = fg, modifier = Modifier.size(14.dp))
                Spacer(modifier = Modifier.width(MbSpacing.xxs))
            }
            Text(
                text = text,
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                color = fg,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun PriceDisplay(
    price: Long,
    mrp: Long = 0L,
    gstNote: String? = "Incl. 18% GST",
    showSavingsBadge: Boolean = false,
    modifier: Modifier = Modifier
) {
    val colors = MbTheme.colors
    val savings = (mrp - price).coerceAtLeast(0L)
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(MbSpacing.xs)
        ) {
            Text(
                text = formatInr(price),
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.ExtraBold),
                color = colors.textPrimary
            )
            if (mrp > price) {
                Text(
                    text = formatInr(mrp),
                    style = MaterialTheme.typography.labelMedium.copy(
                        textDecoration = TextDecoration.LineThrough
                    ),
                    color = colors.textDisabled
                )
            }
            if (showSavingsBadge && savings > 0L) {
                StatusChip(text = "Save ${formatInr(savings)}", tone = StatusTone.SUCCESS)
            }
        }
        if (!gstNote.isNullOrBlank()) {
            Text(
                text = gstNote,
                style = MaterialTheme.typography.labelSmall,
                color = colors.textSecondary
            )
        }
    }
}

@Composable
fun MbKeyValueRow(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    valueColor: Color = MbTheme.colors.textPrimary,
    bold: Boolean = true
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MbTheme.colors.textSecondary,
            modifier = Modifier.weight(0.46f)
        )
        Spacer(modifier = Modifier.width(MbSpacing.sm))
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium.copy(
                fontWeight = if (bold) FontWeight.Bold else FontWeight.Medium
            ),
            color = valueColor,
            textAlign = TextAlign.End,
            modifier = Modifier.weight(0.54f)
        )
    }
}

@Composable
fun LoadingIndicator(
    message: String = "Loading...",
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.padding(MbSpacing.lg),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(MbSpacing.sm)
    ) {
        CircularProgressIndicator(color = MbTheme.colors.primary, strokeWidth = 2.5.dp, modifier = Modifier.size(28.dp))
        Text(text = message, style = MaterialTheme.typography.bodySmall, color = MbTheme.colors.textSecondary)
    }
}

@Composable
fun SkeletonPlaceholder(
    modifier: Modifier = Modifier,
    height: Dp = 18.dp,
    cornerRadius: Dp = MbRadius.smallControl
) {
    Box(
        modifier = modifier
            .height(height)
            .clip(RoundedCornerShape(cornerRadius))
            .background(MbTheme.colors.surfaceVariant)
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EmptyState(
    title: String,
    message: String,
    modifier: Modifier = Modifier,
    icon: ImageVector = Icons.Filled.SearchOff,
    actionLabel: String? = null,
    actionTestTag: String? = null,
    onAction: (() -> Unit)? = null,
    suggestions: List<String> = emptyList(),
    onSuggestionClick: ((String) -> Unit)? = null
) {
    val colors = MbTheme.colors
    Surface(
        shape = MbShapesTokens.largeCard,
        color = colors.surface,
        border = BorderStroke(1.dp, colors.outlineVariant),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(MbSpacing.xl),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(MbSpacing.sm)
        ) {
            Surface(shape = CircleShape, color = colors.primaryContainer, modifier = Modifier.size(56.dp)) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(icon, contentDescription = null, tint = colors.primary, modifier = Modifier.size(28.dp))
                }
            }
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                color = colors.textPrimary,
                textAlign = TextAlign.Center
            )
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                color = colors.textSecondary,
                textAlign = TextAlign.Center
            )
            if (suggestions.isNotEmpty() && onSuggestionClick != null) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(MbSpacing.xs),
                    verticalArrangement = Arrangement.spacedBy(MbSpacing.xs)
                ) {
                    suggestions.forEach { term ->
                        Surface(
                            shape = MbShapesTokens.pill,
                            color = colors.primaryContainer,
                            border = BorderStroke(1.dp, colors.primaryBorder),
                            modifier = Modifier
                                .heightIn(min = 40.dp)
                                .clip(MbShapesTokens.pill)
                                .clickable { onSuggestionClick(term) }
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.padding(horizontal = MbSpacing.sm, vertical = 6.dp)
                            ) {
                                Text(
                                    text = term,
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = colors.primary
                                )
                            }
                        }
                    }
                }
            }
            if (actionLabel != null && onAction != null) {
                Spacer(modifier = Modifier.height(MbSpacing.xxs))
                PrimaryButton(
                    text = actionLabel,
                    onClick = onAction,
                    testTagValue = actionTestTag,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

@Composable
fun ErrorState(
    title: String,
    message: String,
    modifier: Modifier = Modifier,
    retryLabel: String = "Try Again",
    retryTestTag: String? = null,
    onRetry: (() -> Unit)? = null
) {
    val colors = MbTheme.colors
    Surface(
        shape = MbShapesTokens.card,
        color = colors.errorContainer,
        border = BorderStroke(1.dp, colors.errorBorder),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(MbSpacing.md),
            verticalArrangement = Arrangement.spacedBy(MbSpacing.xs)
        ) {
            Row(verticalAlignment = Alignment.Top) {
                Icon(Icons.Filled.ErrorOutline, contentDescription = null, tint = colors.error, modifier = Modifier.size(20.dp))
                Spacer(modifier = Modifier.width(MbSpacing.xs))
                Column(modifier = Modifier.weight(1f)) {
                    Text(title, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = colors.error)
                    Text(message, style = MaterialTheme.typography.bodySmall, color = colors.error)
                }
            }
            if (onRetry != null) {
                SecondaryButton(
                    text = retryLabel,
                    onClick = onRetry,
                    leadingIcon = Icons.Filled.Refresh,
                    contentColor = colors.error,
                    borderColor = colors.errorBorder,
                    testTagValue = retryTestTag
                )
            }
        }
    }
}

@Composable
fun SuccessState(
    title: String,
    message: String,
    modifier: Modifier = Modifier
) {
    val colors = MbTheme.colors
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(MbSpacing.xs)
    ) {
        Surface(shape = CircleShape, color = colors.successContainer, modifier = Modifier.size(84.dp)) {
            Box(contentAlignment = Alignment.Center) {
                Icon(Icons.Filled.CheckCircle, contentDescription = "Success", tint = colors.success, modifier = Modifier.size(50.dp))
            }
        }
        Spacer(modifier = Modifier.height(MbSpacing.xxs))
        Text(
            text = title,
            style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.ExtraBold),
            color = colors.textPrimary,
            textAlign = TextAlign.Center
        )
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            color = colors.textSecondary,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
fun StandardDialog(
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    val colors = MbTheme.colors
    Dialog(
        onDismissRequest = onDismissRequest,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = MbShapesTokens.dialog,
            color = colors.surface,
            border = BorderStroke(1.dp, colors.outlineVariant),
            modifier = modifier
                .widthIn(max = 520.dp)
                .fillMaxWidth()
                .padding(horizontal = MbSpacing.md, vertical = MbSpacing.xl)
        ) {
            Column(
                modifier = Modifier.padding(MbSpacing.lg),
                verticalArrangement = Arrangement.spacedBy(MbSpacing.sm),
                content = content
            )
        }
    }
}

@Composable
fun ConfirmationDialog(
    title: String,
    message: String,
    confirmLabel: String,
    dismissLabel: String = "Cancel",
    destructive: Boolean = true,
    confirmTestTag: String? = null,
    dismissTestTag: String? = null,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    val colors = MbTheme.colors
    StandardDialog(onDismissRequest = onDismiss) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.ExtraBold),
            color = if (destructive) colors.error else colors.textPrimary
        )
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            color = colors.textSecondary
        )
        Spacer(modifier = Modifier.height(MbSpacing.xxs))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(MbSpacing.sm)
        ) {
            SecondaryButton(
                text = dismissLabel,
                onClick = onDismiss,
                contentColor = colors.textSecondary,
                borderColor = colors.outlineVariant,
                testTagValue = dismissTestTag,
                modifier = Modifier.weight(1f)
            )
            if (destructive) {
                DestructiveButton(
                    text = confirmLabel,
                    onClick = onConfirm,
                    outlined = false,
                    testTagValue = confirmTestTag,
                    modifier = Modifier.weight(1f)
                )
            } else {
                PrimaryButton(
                    text = confirmLabel,
                    onClick = onConfirm,
                    testTagValue = confirmTestTag,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StandardBottomSheet(
    title: String,
    onDismiss: () -> Unit,
    subtitle: String? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val colors = MbTheme.colors
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = colors.surface,
        shape = MbShapesTokens.bottomSheet
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = MbSpacing.md)
                .padding(bottom = MbSpacing.lg)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.ExtraBold),
                        color = colors.textPrimary
                    )
                    if (!subtitle.isNullOrBlank()) {
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.textSecondary
                        )
                    }
                }
                MbIconButton(
                    icon = Icons.Filled.Close,
                    contentDescription = "Close",
                    onClick = onDismiss
                )
            }
            Spacer(modifier = Modifier.height(MbSpacing.xs))
            content()
        }
    }
}

@Composable
fun InformationCard(
    title: String,
    message: String,
    tone: StatusTone = StatusTone.INFO,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null
) {
    val colors = MbTheme.colors
    val (bg, fg, border, defaultIcon) = when (tone) {
        StatusTone.SUCCESS -> Quad(colors.successContainer, colors.success, colors.successBorder, Icons.Filled.CheckCircle)
        StatusTone.INFO -> Quad(colors.informationContainer, colors.information, colors.primaryBorder, Icons.Filled.Info)
        StatusTone.WARNING -> Quad(colors.warningContainer, colors.warning, colors.warningBorder, Icons.Filled.WarningAmber)
        StatusTone.ERROR -> Quad(colors.errorContainer, colors.error, colors.errorBorder, Icons.Filled.ErrorOutline)
        StatusTone.NEUTRAL -> Quad(colors.surfaceVariant, colors.textSecondary, colors.outlineVariant, Icons.Filled.Info)
    }
    Surface(
        shape = MbShapesTokens.card,
        color = bg,
        border = BorderStroke(1.dp, border),
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(MbSpacing.md),
            verticalAlignment = Alignment.Top
        ) {
            Icon(icon ?: defaultIcon, contentDescription = null, tint = fg, modifier = Modifier.size(20.dp))
            Spacer(modifier = Modifier.width(MbSpacing.sm))
            Column(verticalArrangement = Arrangement.spacedBy(MbSpacing.xxs)) {
                Text(title, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = fg)
                Text(message, style = MaterialTheme.typography.bodySmall, color = colors.textSecondary)
            }
        }
    }
}

@Composable
fun NotificationCard(
    title: String,
    message: String,
    icon: ImageVector,
    active: Boolean,
    modifier: Modifier = Modifier,
    action: (@Composable () -> Unit)? = null
) {
    val colors = MbTheme.colors
    Card(
        shape = MbShapesTokens.card,
        colors = CardDefaults.cardColors(containerColor = colors.surface),
        border = BorderStroke(1.dp, colors.outlineVariant),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(MbSpacing.cardPadding), verticalArrangement = Arrangement.spacedBy(MbSpacing.xs)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = if (active) colors.success else colors.primary,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(MbSpacing.xs))
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = colors.textPrimary
                )
            }
            Text(text = message, style = MaterialTheme.typography.bodySmall, color = colors.textSecondary)
            if (action != null) {
                Spacer(modifier = Modifier.height(MbSpacing.xxs))
                action()
            }
        }
    }
}

/**
 * Connected 4-stage order tracking timeline distinguishing Completed, Current, and Upcoming stages.
 */
@Composable
fun OrderStatusTimeline(
    orderStatus: String,
    modifier: Modifier = Modifier
) {
    val colors = MbTheme.colors
    val stages = resolveOrderTimelineStages(orderStatus)
    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            stages.forEachIndexed { idx, (label, stageState) ->
                val nodeColor = when (stageState) {
                    OrderTimelineStageState.COMPLETED -> colors.success
                    OrderTimelineStageState.CURRENT -> colors.primary
                    OrderTimelineStageState.UPCOMING -> colors.surfaceVariant
                }
                val nodeBorder = when (stageState) {
                    OrderTimelineStageState.COMPLETED -> colors.success
                    OrderTimelineStageState.CURRENT -> colors.primary
                    OrderTimelineStageState.UPCOMING -> colors.outline
                }
                val stateLabel = when (stageState) {
                    OrderTimelineStageState.COMPLETED -> "Completed"
                    OrderTimelineStageState.CURRENT -> "Current stage"
                    OrderTimelineStageState.UPCOMING -> "Upcoming"
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .semantics { stateDescription = "$label: $stateLabel" },
                    contentAlignment = Alignment.Center
                ) {
                    // Left connector line
                    if (idx > 0) {
                        val lineDone = stageState != OrderTimelineStageState.UPCOMING
                        Box(
                            modifier = Modifier
                                .align(Alignment.CenterStart)
                                .fillMaxWidth(0.5f)
                                .height(3.dp)
                                .background(if (lineDone) colors.success else colors.outlineVariant)
                        )
                    }
                    // Right connector line
                    if (idx < stages.lastIndex) {
                        val lineDone = stageState == OrderTimelineStageState.COMPLETED
                        Box(
                            modifier = Modifier
                                .align(Alignment.CenterEnd)
                                .fillMaxWidth(0.5f)
                                .height(3.dp)
                                .background(if (lineDone) colors.success else colors.outlineVariant)
                        )
                    }

                    // Stage node circle
                    Surface(
                        shape = CircleShape,
                        color = nodeColor,
                        border = BorderStroke(
                            width = if (stageState == OrderTimelineStageState.CURRENT) 3.dp else 1.dp,
                            color = if (stageState == OrderTimelineStageState.CURRENT) colors.primaryBorder else nodeBorder
                        ),
                        modifier = Modifier.size(if (stageState == OrderTimelineStageState.CURRENT) 32.dp else 26.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            when (stageState) {
                                OrderTimelineStageState.COMPLETED -> Icon(
                                    Icons.Filled.Check,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(15.dp)
                                )
                                OrderTimelineStageState.CURRENT -> Box(
                                    modifier = Modifier
                                        .size(10.dp)
                                        .clip(CircleShape)
                                        .background(Color.White)
                                )
                                OrderTimelineStageState.UPCOMING -> Unit
                            }
                        }
                    }
                }
            }
        }
        Spacer(modifier = Modifier.height(6.dp))
        Row(modifier = Modifier.fillMaxWidth()) {
            stages.forEach { (label, stageState) ->
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = when (stageState) {
                            OrderTimelineStageState.CURRENT -> FontWeight.ExtraBold
                            OrderTimelineStageState.COMPLETED -> FontWeight.SemiBold
                            OrderTimelineStageState.UPCOMING -> FontWeight.Normal
                        }
                    ),
                    color = when (stageState) {
                        OrderTimelineStageState.CURRENT -> colors.primary
                        OrderTimelineStageState.COMPLETED -> colors.textPrimary
                        OrderTimelineStageState.UPCOMING -> colors.textDisabled
                    },
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
fun AddressCard(
    address: SavedAddress,
    selected: Boolean = address.defaultAddress,
    serviceabilityLabel: String? = null,
    isServiceable: Boolean = true,
    onClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    trailing: (@Composable RowScope.() -> Unit)? = null
) {
    val colors = MbTheme.colors
    val cardMod = if (onClick != null) {
        modifier
            .fillMaxWidth()
            .clip(MbShapesTokens.card)
            .clickable(role = Role.RadioButton) { onClick() }
    } else {
        modifier.fillMaxWidth()
    }
    Surface(
        shape = MbShapesTokens.card,
        color = if (selected) BrandBlueSoft else colors.surface,
        border = BorderStroke(if (selected) 1.5.dp else 1.dp, if (selected) BrandBlue else BorderHairline),
        modifier = cardMod
    ) {
        Row(
            modifier = Modifier.padding(MbSpacing.md),
            verticalAlignment = Alignment.Top
        ) {
            Icon(
                imageVector = if (selected) Icons.Filled.CheckCircle else Icons.Filled.LocationOn,
                contentDescription = if (selected) "Selected address" else null,
                tint = if (selected) BrandBlue else colors.textDisabled,
                modifier = Modifier.padding(top = 2.dp)
            )
            Spacer(modifier = Modifier.width(MbSpacing.sm))
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(MbSpacing.xs)
                ) {
                    Text(
                        text = "${address.label} • ${address.recipientName}",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = colors.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (address.defaultAddress) {
                        StatusChip(text = "Default", tone = StatusTone.INFO)
                    }
                }
                Text(
                    text = "${address.street}, ${address.city} - ${address.pincode}",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textSecondary
                )
                if (address.phone.isNotBlank()) {
                    Text(
                        text = address.phone,
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.textDisabled
                    )
                }
                if (!serviceabilityLabel.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(2.dp))
                    StatusChip(
                        text = serviceabilityLabel,
                        tone = if (isServiceable) StatusTone.SUCCESS else StatusTone.WARNING
                    )
                }
            }
            if (trailing != null) {
                Row(verticalAlignment = Alignment.CenterVertically, content = trailing)
            }
        }
    }
}

private data class Quad<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)
