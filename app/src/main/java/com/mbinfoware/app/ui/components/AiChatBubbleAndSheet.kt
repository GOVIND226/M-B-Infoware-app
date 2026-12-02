package com.mbinfoware.app.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.OutlinedFlag
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mbinfoware.app.data.ai.AiChatMessage
import com.mbinfoware.app.data.ai.AiChatUiState
import com.mbinfoware.app.data.model.InputValidators
import com.mbinfoware.app.data.model.Product
import com.mbinfoware.app.data.model.formatInr
import com.mbinfoware.app.data.model.formatTimestamp
import com.mbinfoware.app.ui.theme.ActionGreen
import com.mbinfoware.app.ui.theme.ActionGreenBorder
import com.mbinfoware.app.ui.theme.ActionGreenSoft
import com.mbinfoware.app.ui.theme.BorderHairline
import com.mbinfoware.app.ui.theme.BrandBlue
import com.mbinfoware.app.ui.theme.BrandBlueBorder
import com.mbinfoware.app.ui.theme.BrandBlueSoft
import com.mbinfoware.app.ui.theme.CanvasBg
import com.mbinfoware.app.ui.theme.DangerBorder
import com.mbinfoware.app.ui.theme.DangerRed
import com.mbinfoware.app.ui.theme.DangerSoft
import com.mbinfoware.app.ui.theme.InkMuted
import com.mbinfoware.app.ui.theme.InkPrimary
import com.mbinfoware.app.ui.theme.InkSecondary
import com.mbinfoware.app.ui.theme.SurfaceSoft
import com.mbinfoware.app.ui.theme.SurfaceWhite
import com.mbinfoware.app.ui.viewmodel.StoreUiState

private val QuickChatPrompts = listOf(
    "Best printer for home use?",
    "Show my latest order status",
    "Compare HP & Canon printers",
    "Toner & ink prices",
    "Which pincodes do you deliver to?"
)

/**
 * Clean, floating Gemini AI assistant bubble positioned cleanly above the bottom bar / cart bar.
 */
@Composable
fun AiAssistantFloatingBubble(
    visible: Boolean,
    hasFloatingCartAboveBottom: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val bottomPadding by animateDpAsState(
        targetValue = if (hasFloatingCartAboveBottom) 92.dp else 18.dp,
        animationSpec = tween(220),
        label = "ai_bubble_offset"
    )

    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(220)) + scaleIn(initialScale = 0.85f, animationSpec = tween(220)),
        exit = fadeOut(tween(160)) + scaleOut(targetScale = 0.85f, animationSpec = tween(160)),
        modifier = modifier.padding(end = 16.dp, bottom = bottomPadding)
    ) {
        Surface(
            onClick = onClick,
            shape = RoundedCornerShape(50),
            color = BrandBlue,
            shadowElevation = 8.dp,
            border = BorderStroke(1.5.dp, Color.White.copy(alpha = 0.9f)),
            modifier = Modifier
                .height(54.dp)
                .testTag("ai_chat_bubble")
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.AutoAwesome,
                    contentDescription = "Ask M B Infoware AI Assistant",
                    tint = Color.White,
                    modifier = Modifier.size(20.dp)
                )
                Text(
                    text = "Ask AI",
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.ExtraBold),
                    color = Color.White
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AiChatBottomSheet(
    state: StoreUiState,
    onDismiss: () -> Unit,
    onSendMessage: (String) -> Unit,
    onRetry: () -> Unit,
    onClearChat: () -> Unit,
    onOpenProduct: (Product) -> Unit,
    onAddToCart: (Product) -> Unit,
    onReportMessage: (messageId: String, reason: String, details: String, excerpt: String) -> Unit = { _, _, _, _ -> },
    onCancelGeneration: (() -> Unit)? = null
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var draftMessage by rememberSaveable { mutableStateOf("") }
    var reportingMessage by remember { mutableStateOf<AiChatMessage?>(null) }
    val listState = rememberLazyListState()
    val isGenerating = state.aiChatState is AiChatUiState.Loading || state.aiChatState is AiChatUiState.Streaming
    val productsById = remember(state.products) { state.products.associateBy { it.id } }

    val isNearBottom by remember(listState) {
        derivedStateOf {
            val layoutInfo = listState.layoutInfo
            val total = layoutInfo.totalItemsCount
            if (total == 0) return@derivedStateOf true
            val lastVisible = layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            lastVisible >= total - 2
        }
    }

    LaunchedEffect(Unit) {
        val totalItems = state.aiMessages.size + 1
        if (totalItems > 1) {
            listState.scrollToItem(totalItems - 1)
        }
    }

    LaunchedEffect(state.aiMessages.size, state.aiChatState is AiChatUiState.Loading, state.aiChatState is AiChatUiState.Error) {
        val lastIndex = listState.layoutInfo.totalItemsCount - 1
        if (lastIndex >= 0 && isNearBottom) {
            listState.animateScrollToItem(lastIndex)
        }
    }

    val streamingLength = (state.aiChatState as? AiChatUiState.Streaming)?.text?.length ?: 0
    LaunchedEffect(streamingLength) {
        if (streamingLength > 0 && isNearBottom) {
            val lastIndex = listState.layoutInfo.totalItemsCount - 1
            if (lastIndex >= 0) {
                listState.scrollToItem(lastIndex, scrollOffset = Int.MAX_VALUE / 4)
            }
        }
    }

    reportingMessage?.let { targetMsg ->
        ReportAiResponseDialog(
            onDismiss = { reportingMessage = null },
            onSubmit = { reason, details ->
                onReportMessage(targetMsg.id, reason, details, targetMsg.text.take(480))
                reportingMessage = null
            }
        )
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = SurfaceWhite,
        shape = RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp),
        dragHandle = null
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.88f)
                .imePadding()
                .navigationBarsPadding()
                .testTag("ai_chat_sheet")
        ) {
            // Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = CircleShape,
                    color = BrandBlue,
                    modifier = Modifier.size(42.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Filled.AutoAwesome,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "M B Infoware Assistant",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.ExtraBold),
                        color = InkPrimary
                    )
                    Text(
                        text = "Live catalog & order status • GST-inclusive prices",
                        style = MaterialTheme.typography.labelMedium,
                        color = InkSecondary
                    )
                }
                if (state.aiMessages.isNotEmpty()) {
                    IconButton(
                        onClick = onClearChat,
                        enabled = !isGenerating,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("ai_chat_clear_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.DeleteSweep,
                            contentDescription = "Clear chat",
                            tint = InkMuted
                        )
                    }
                }
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("ai_chat_close_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = "Close assistant",
                        tint = InkPrimary
                    )
                }
            }

            HorizontalDivider(color = BorderHairline)

            // Conversation Feed
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .background(CanvasBg),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item(key = "welcome_header") {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = SurfaceWhite,
                            border = BorderStroke(1.dp, BorderHairline),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(16.dp)) {
                                Text(
                                    text = "Hi ${state.userProfile?.name?.substringBefore(" ")?.ifBlank { "there" } ?: "there"}! How can I help today?",
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                    color = InkPrimary
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = "Ask about any printer, toner, charger, GST-inclusive price, Surendranagar delivery pincodes, or your recent orders.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = InkSecondary
                                )
                            }
                        }

                        if (state.isLoadingAiHistory && state.aiMessages.isEmpty()) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 6.dp)
                            ) {
                                CircularProgressIndicator(
                                    color = BrandBlue,
                                    strokeWidth = 2.dp,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = "Restoring your previous conversation...",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = InkSecondary
                                )
                            }
                        } else if (state.aiMessages.isEmpty()) {
                            Text(
                                text = "Quick questions — tap to ask:",
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                color = InkSecondary,
                                modifier = Modifier.padding(start = 2.dp, top = 2.dp)
                            )
                            LazyRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                items(QuickChatPrompts) { prompt ->
                                    Surface(
                                        onClick = { if (!isGenerating) onSendMessage(prompt) },
                                        shape = RoundedCornerShape(50),
                                        color = BrandBlueSoft,
                                        border = BorderStroke(1.dp, BrandBlueBorder),
                                        modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                                    ) {
                                        Box(
                                            contentAlignment = Alignment.Center,
                                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                                        ) {
                                            Text(
                                                text = prompt,
                                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                                color = BrandBlue
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                items(
                    items = state.aiMessages,
                    key = { it.id },
                    contentType = { if (it.isUser) "user_bubble" else "assistant_bubble" }
                ) { msg ->
                    val matchedProducts = remember(msg.matchedProductIds, productsById) {
                        if (msg.matchedProductIds.isEmpty()) emptyList()
                        else msg.matchedProductIds.mapNotNull { productsById[it] }
                    }
                    ChatMessageBubble(
                        message = msg,
                        matchedProducts = matchedProducts,
                        cartQuantityFor = { productId -> state.cartQuantityFor(productId) },
                        onOpenProduct = onOpenProduct,
                        onAddToCart = onAddToCart,
                        onReportMessage = { reportingMessage = msg }
                    )
                }

                if (state.aiChatState is AiChatUiState.Loading) {
                    item(key = "loading_indicator") {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.padding(vertical = 4.dp)
                        ) {
                            CircularProgressIndicator(
                                color = BrandBlue,
                                strokeWidth = 2.5.dp,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = "Checking live store catalog...",
                                style = MaterialTheme.typography.bodySmall,
                                color = InkSecondary
                            )
                        }
                    }
                }

                if (state.aiChatState is AiChatUiState.Error) {
                    item(key = "error_card") {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = DangerSoft,
                            border = BorderStroke(1.dp, DangerBorder),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("ai_chat_error_card")
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Row(verticalAlignment = Alignment.Top) {
                                    Icon(
                                        imageVector = Icons.Filled.ErrorOutline,
                                        contentDescription = null,
                                        tint = DangerRed,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Column(
                                        modifier = Modifier.weight(1f),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Text(
                                            text = state.aiChatState.message,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = DangerRed
                                        )
                                        val diagRef = state.aiChatState.diagnosticRef
                                        if (!diagRef.isNullOrBlank()) {
                                            Text(
                                                text = diagRef,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = InkMuted
                                            )
                                        }
                                    }
                                }
                                OutlinedButton(
                                    onClick = onRetry,
                                    shape = RoundedCornerShape(12.dp),
                                    border = BorderStroke(1.dp, DangerBorder),
                                    modifier = Modifier
                                        .height(48.dp)
                                        .testTag("ai_chat_retry_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Refresh,
                                        contentDescription = null,
                                        tint = DangerRed,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Try Again", color = DangerRed, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }
            }

            HorizontalDivider(color = BorderHairline)

            // AI Accuracy & Moderation Disclosure
            Text(
                text = "AI can make mistakes. Final prices & stock are verified at Checkout. Tap Flag on any reply to report.",
                style = MaterialTheme.typography.labelSmall,
                color = InkMuted,
                modifier = Modifier
                    .fillMaxWidth()
                    .background(SurfaceWhite)
                    .padding(horizontal = 16.dp, vertical = 4.dp)
            )

            // Bottom Input Bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(SurfaceWhite)
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = draftMessage,
                    onValueChange = { if (it.length <= 500) draftMessage = it },
                    placeholder = {
                        Text(
                            text = "Ask about a product, price, or order...",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    maxLines = 3,
                    shape = RoundedCornerShape(18.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = BrandBlue,
                        unfocusedBorderColor = BorderHairline,
                        focusedContainerColor = SurfaceSoft,
                        unfocusedContainerColor = SurfaceSoft
                    ),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(
                        onSend = {
                            if (draftMessage.isNotBlank() && !isGenerating) {
                                val text = draftMessage.trim()
                                draftMessage = ""
                                onSendMessage(text)
                            }
                        }
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("ai_chat_input")
                )

                val canCancel = isGenerating && onCancelGeneration != null
                val canSend = draftMessage.isNotBlank() && !isGenerating
                Surface(
                    onClick = {
                        if (canCancel) {
                            onCancelGeneration?.invoke()
                        } else if (canSend) {
                            val text = draftMessage.trim()
                            draftMessage = ""
                            onSendMessage(text)
                        }
                    },
                    enabled = canCancel || canSend,
                    shape = CircleShape,
                    color = when {
                        canCancel -> DangerRed
                        canSend -> BrandBlue
                        else -> BorderHairline
                    },
                    modifier = Modifier
                        .size(50.dp)
                        .testTag(if (canCancel) "ai_chat_cancel_button" else "ai_chat_send_button")
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = if (canCancel) Icons.Filled.Stop else Icons.AutoMirrored.Filled.Send,
                            contentDescription = if (canCancel) "Stop response" else "Send message",
                            tint = Color.White,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ChatMessageBubble(
    message: AiChatMessage,
    matchedProducts: List<Product>,
    cartQuantityFor: (String) -> Long,
    onOpenProduct: (Product) -> Unit,
    onAddToCart: (Product) -> Unit,
    onReportMessage: () -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = if (message.isUser) Alignment.End else Alignment.Start,
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Surface(
            shape = RoundedCornerShape(
                topStart = 18.dp,
                topEnd = 18.dp,
                bottomStart = if (message.isUser) 18.dp else 6.dp,
                bottomEnd = if (message.isUser) 6.dp else 18.dp
            ),
            color = if (message.isUser) BrandBlue else SurfaceWhite,
            border = if (message.isUser) null else BorderStroke(1.dp, BorderHairline),
            modifier = Modifier.widthIn(max = 310.dp)
        ) {
            Text(
                text = message.text.ifBlank { "..." },
                style = MaterialTheme.typography.bodyMedium,
                color = if (message.isUser) Color.White else InkPrimary,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 11.dp)
            )
        }

        if (!message.isStreaming) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(horizontal = 4.dp)
            ) {
                if (message.createdAt != null) {
                    val formattedTime = remember(message.createdAt) { formatTimestamp(message.createdAt) }
                    Text(
                        text = formattedTime,
                        style = MaterialTheme.typography.labelSmall,
                        color = InkMuted
                    )
                }
                if (!message.isUser) {
                    Surface(
                        onClick = onReportMessage,
                        shape = RoundedCornerShape(50),
                        color = Color.Transparent,
                        modifier = Modifier
                            .defaultMinSize(minHeight = 32.dp)
                            .testTag("report_ai_msg_${message.id}")
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.OutlinedFlag,
                                contentDescription = "Report AI response",
                                tint = InkMuted,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = "Report",
                                style = MaterialTheme.typography.labelSmall,
                                color = InkMuted
                            )
                        }
                    }
                }
            }
        }

        if (!message.isUser && !message.isStreaming && matchedProducts.isNotEmpty()) {
            matchedProducts.forEach { product ->
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = SurfaceWhite,
                    border = BorderStroke(1.dp, BrandBlueBorder),
                    modifier = Modifier
                        .fillMaxWidth(0.92f)
                        .clip(RoundedCornerShape(16.dp))
                        .clickable(role = Role.Button) { onOpenProduct(product) }
                ) {
                    Row(
                        modifier = Modifier.padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        ProductCatalogImage(
                            imageKey = product.imageKey,
                            imageUrl = product.primaryImageUrl,
                            contentDescription = product.name,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(52.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(SurfaceSoft)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = product.name,
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                color = InkPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${formatInr(product.price)} • ${product.dispatchLabel}",
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = BrandBlue
                            )
                        }
                        val qtyInCart = cartQuantityFor(product.id)
                        Spacer(modifier = Modifier.width(6.dp))
                        Button(
                            onClick = { onAddToCart(product) },
                            enabled = product.stock > 0,
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (qtyInCart > 0L) ActionGreen else ActionGreenSoft,
                                contentColor = if (qtyInCart > 0L) SurfaceWhite else ActionGreen
                            ),
                            border = BorderStroke(1.dp, if (qtyInCart > 0L) ActionGreen else ActionGreenBorder),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                            modifier = Modifier.height(48.dp)
                        ) {
                            Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(2.dp))
                            Text(
                                text = if (qtyInCart > 0L) "In Cart ($qtyInCart)" else "Add",
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.ExtraBold)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ReportAiResponseDialog(
    onDismiss: () -> Unit,
    onSubmit: (reason: String, details: String) -> Unit
) {
    val reasons = remember { InputValidators.ALLOWED_AI_REPORT_REASONS.toList() }
    var selectedReason by rememberSaveable { mutableStateOf(reasons.first()) }
    var details by rememberSaveable { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = "Report AI Response",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.ExtraBold),
                color = InkPrimary
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Help us keep M B Infoware Assistant accurate and safe. Why are you flagging this response?",
                    style = MaterialTheme.typography.bodySmall,
                    color = InkSecondary
                )
                reasons.forEach { reason ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable(role = Role.RadioButton) { selectedReason = reason }
                            .padding(vertical = 4.dp)
                    ) {
                        RadioButton(
                            selected = selectedReason == reason,
                            onClick = { selectedReason = reason }
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = reason,
                            style = MaterialTheme.typography.bodyMedium,
                            color = InkPrimary
                        )
                    }
                }
                OutlinedTextField(
                    value = details,
                    onValueChange = { if (it.length <= 500) details = it },
                    label = { Text("Optional details") },
                    maxLines = 3,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onSubmit(selectedReason, details.trim()) },
                colors = ButtonDefaults.buttonColors(containerColor = BrandBlue, contentColor = Color.White),
                modifier = Modifier.testTag("confirm_report_ai_button")
            ) {
                Text("Submit Report", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = InkSecondary)
            }
        },
        containerColor = SurfaceWhite
    )
}
