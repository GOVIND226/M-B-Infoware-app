package com.mbinfoware.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Login
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.mbinfoware.app.data.model.OrderRecord
import com.mbinfoware.app.data.model.QuoteRequest
import com.mbinfoware.app.data.model.formatInr
import com.mbinfoware.app.data.model.formatTimestamp
import com.mbinfoware.app.ui.theme.ActionGreen
import com.mbinfoware.app.ui.theme.ActionGreenBorder
import com.mbinfoware.app.ui.theme.ActionGreenSoft
import com.mbinfoware.app.ui.theme.BorderHairline
import com.mbinfoware.app.ui.theme.BrandBlue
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

@Composable
fun OrderTrackingScreen(
    state: StoreUiState,
    onOpenInvoice: (OrderRecord) -> Unit,
    onCancelOrder: (String) -> Unit,
    onAcceptQuote: (String) -> Unit = {},
    onRequestSignIn: () -> Unit = {}
) {
    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    var pendingCancelOrderId by rememberSaveable { mutableStateOf<String?>(null) }
    val orderPendingCancel = remember(pendingCancelOrderId, state.orders) {
        state.orders.firstOrNull { it.id == pendingCancelOrderId }
    }

    Box(modifier = Modifier.fillMaxSize().background(CanvasBg), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            modifier = Modifier
                .widthIn(max = 680.dp)
                .fillMaxSize(),
            contentPadding = PaddingValues(
                start = 18.dp,
                end = 18.dp,
                top = 16.dp,
                bottom = if (state.cartCount > 0) 114.dp else 84.dp
            ),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item {
                Column {
                    Text(
                        text = "Orders & Bulk Quotes",
                        style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.ExtraBold),
                        color = InkPrimary
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Track your deliveries, itemized bills, and custom bulk price requests.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = InkSecondary
                    )
                }
            }

            if (state.isGuestMode) {
                item {
                    Surface(
                        shape = RoundedCornerShape(22.dp),
                        color = SurfaceWhite,
                        border = BorderStroke(1.dp, BorderHairline),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(26.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Text(
                                text = "Sign in to view your orders & quotes",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                color = InkPrimary,
                                textAlign = TextAlign.Center
                            )
                            Text(
                                text = "Your order tracking, downloadable bills, and office quote requests sync automatically with your Google account.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = InkSecondary,
                                textAlign = TextAlign.Center
                            )
                            Button(
                                onClick = onRequestSignIn,
                                shape = RoundedCornerShape(14.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = BrandBlue, contentColor = Color.White),
                                modifier = Modifier.fillMaxWidth().height(50.dp).testTag("orders_guest_sign_in_button")
                            ) {
                                Icon(Icons.AutoMirrored.Filled.Login, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Sign In with Google", fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            } else {
                // 2-Tab Segment Control: Orders | Bulk Quotes
                item {
                    val tabLabels = listOf("Orders (${state.orders.size})", "Bulk Quotes (${state.quotes.size})")
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        tabLabels.forEachIndexed { index, label ->
                            val isSelected = selectedTab == index
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = if (isSelected) BrandBlue else SurfaceWhite,
                                border = BorderStroke(1.dp, if (isSelected) BrandBlue else BorderHairline),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .semantics { selected = isSelected }
                                    .clickable(role = Role.Tab) { selectedTab = index }
                                    .testTag("orders_tab_$index")
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(
                                        text = label,
                                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                        color = if (isSelected) Color.White else InkPrimary
                                    )
                                }
                            }
                        }
                    }
                }

                if (selectedTab == 0) {
                    if (state.orders.isEmpty()) {
                        item {
                            Surface(
                                shape = RoundedCornerShape(22.dp),
                                color = SurfaceWhite,
                                border = BorderStroke(1.dp, BorderHairline),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(28.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Text(
                                        text = "You haven't placed an order yet",
                                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                        color = InkPrimary,
                                        textAlign = TextAlign.Center
                                    )
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Text(
                                        text = "Once you order a printer, ink, or accessory from the Shop, you can track it right here.",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = InkSecondary,
                                        textAlign = TextAlign.Center
                                    )
                                }
                            }
                        }
                    } else {
                        items(state.orders, key = { it.id }) { order ->
                            OrderTrackCard(
                                order = order,
                                isBusy = state.isBusy,
                                onOpenInvoice = { onOpenInvoice(order) },
                                onCancelOrder = { pendingCancelOrderId = order.id }
                            )
                        }
                    }
                } else {
                    if (state.quotes.isEmpty()) {
                        item {
                            Surface(
                                shape = RoundedCornerShape(22.dp),
                                color = SurfaceWhite,
                                border = BorderStroke(1.dp, BorderHairline),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(28.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Text(
                                        text = "No bulk quote requests yet",
                                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                        color = InkPrimary,
                                        textAlign = TextAlign.Center
                                    )
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Text(
                                        text = "Need 5+ units for your office, bank, or school? Tap 'Bulk Price' on any product to get special pricing.",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = InkSecondary,
                                        textAlign = TextAlign.Center
                                    )
                                }
                            }
                        }
                    } else {
                        items(state.quotes, key = { it.id }) { quote ->
                            QuoteTrackCard(
                                quote = quote,
                                isBusy = state.isBusy,
                                onAcceptQuote = { onAcceptQuote(quote.id) }
                            )
                        }
                    }
                }
            }
        }
    }

    orderPendingCancel?.let { pending ->
        AlertDialog(
            onDismissRequest = { pendingCancelOrderId = null },
            containerColor = SurfaceWhite,
            title = {
                Text(
                    text = "Cancel Order ${pending.orderNumber}?",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.ExtraBold),
                    color = InkPrimary
                )
            },
            text = {
                Text(
                    text = "This action cannot be undone. Are you sure you want to cancel this order?",
                    style = MaterialTheme.typography.bodyMedium,
                    color = InkSecondary
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val id = pending.id
                        pendingCancelOrderId = null
                        onCancelOrder(id)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = DangerRed, contentColor = Color.White),
                    modifier = Modifier.testTag("confirm_cancel_order_button")
                ) {
                    Text("Yes, Cancel Order", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { pendingCancelOrderId = null },
                    modifier = Modifier.testTag("keep_order_button")
                ) {
                    Text("Keep Order", color = InkSecondary, fontWeight = FontWeight.SemiBold)
                }
            }
        )
    }
}

@Composable
private fun QuoteTrackCard(
    quote: QuoteRequest,
    isBusy: Boolean,
    onAcceptQuote: () -> Unit
) {
    val canAccept = quote.status == "Quote Sent" || quote.status == "Quoted"
    val isAcceptedOrSent = canAccept || quote.status == "Accepted"

    Card(
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
        border = BorderStroke(1.dp, BorderHairline),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = quote.productName,
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = InkPrimary
                    )
                    Text(
                        text = "Quantity: ${quote.quantity} unit(s) • ${formatTimestamp(quote.createdAt)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = InkMuted
                    )
                }
                Surface(
                    shape = RoundedCornerShape(50),
                    color = when {
                        isAcceptedOrSent -> ActionGreenSoft
                        quote.status == "Closed" -> SurfaceSoft
                        else -> BrandBlueSoft
                    }
                ) {
                    Text(
                        text = quote.status,
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                        color = when {
                            isAcceptedOrSent -> ActionGreen
                            quote.status == "Closed" -> InkSecondary
                            else -> BrandBlue
                        },
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                    )
                }
            }

            if (quote.quotedUnitPrice != null && quote.quotedUnitPrice > 0L) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = ActionGreenSoft,
                    border = BorderStroke(1.dp, ActionGreenBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = "Offered Bulk Price: ${formatInr(quote.quotedUnitPrice)} / unit",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.ExtraBold),
                            color = ActionGreen
                        )
                        quote.quotedTotalPrice?.let { totalPrice ->
                            Text(
                                text = "Estimated Total (${quote.quantity} units): ${formatInr(totalPrice)} (incl. GST)",
                                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                                color = InkPrimary
                            )
                        }
                        if (!quote.validUntil.isNullOrBlank()) {
                            Text(
                                text = "Valid Until: ${quote.validUntil}",
                                style = MaterialTheme.typography.labelSmall,
                                color = InkSecondary
                            )
                        }
                        if (!quote.adminNote.isNullOrBlank()) {
                            Text(
                                text = "Store Note: ${quote.adminNote}",
                                style = MaterialTheme.typography.bodySmall,
                                color = InkSecondary
                            )
                        }
                    }
                }
            } else if (!quote.adminNote.isNullOrBlank()) {
                Text(
                    text = "Store Reply: ${quote.adminNote}",
                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                    color = BrandBlue
                )
            }

            if (!quote.notes.isNullOrBlank()) {
                Text(
                    text = "Your Notes: ${quote.notes}",
                    style = MaterialTheme.typography.bodySmall,
                    color = InkSecondary
                )
            }

            if (canAccept) {
                Button(
                    onClick = onAcceptQuote,
                    enabled = !isBusy,
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = ActionGreen, contentColor = Color.White),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("accept_quote_button_${quote.id}")
                ) {
                    Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Accept Bulk Quote", fontWeight = FontWeight.Bold)
                }
            } else {
                Text(
                    text = if (quote.status == "Accepted") {
                        "Quote accepted! Our B2B desk at Mega Mall will coordinate delivery/pickup."
                    } else {
                        "Our B2B team updates pricing right here and reaches out on ${quote.phone} / WhatsApp."
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = InkMuted
                )
            }
        }
    }
}

@Composable
private fun OrderTrackCard(
    order: OrderRecord,
    isBusy: Boolean,
    onOpenInvoice: () -> Unit,
    onCancelOrder: () -> Unit
) {
    val steps = listOf("Placed" to "Ordered", "Processing" to "Packing", "Shipped" to "On the Way", "Delivered" to "Delivered")
    val currentStepIndex = steps.indexOfFirst { it.first == order.status }

    Card(
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
        border = BorderStroke(1.dp, BorderHairline),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = order.orderNumber,
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.ExtraBold),
                        color = InkPrimary
                    )
                    Text(
                        text = formatTimestamp(order.createdAt),
                        style = MaterialTheme.typography.bodySmall,
                        color = InkMuted
                    )
                }
                Surface(
                    shape = RoundedCornerShape(50),
                    color = when (order.status) {
                        "Delivered" -> ActionGreenSoft
                        "Cancelled" -> DangerSoft
                        else -> BrandBlueSoft
                    }
                ) {
                    Text(
                        text = order.status,
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                        color = when (order.status) {
                            "Delivered" -> ActionGreen
                            "Cancelled" -> DangerRed
                            else -> BrandBlue
                        },
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                    )
                }
            }

            if (order.status != "Cancelled") {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    steps.forEachIndexed { idx, (_, displayLabel) ->
                        val reached = currentStepIndex >= idx
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier
                                .weight(1f)
                                .semantics { stateDescription = if (reached) "Completed" else "Pending" }
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = if (reached) ActionGreen else SurfaceSoft,
                                border = BorderStroke(1.dp, if (reached) ActionGreen else BorderHairline),
                                modifier = Modifier.size(28.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    if (reached) {
                                        Icon(Icons.Filled.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                                    }
                                }
                            }
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = displayLabel,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = if (reached) FontWeight.Bold else FontWeight.Normal
                                ),
                                color = if (reached) InkPrimary else InkMuted
                            )
                        }
                    }
                }
            }

            Text(order.itemsSummary, style = MaterialTheme.typography.bodyMedium, color = InkSecondary)

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("${order.paymentMethod} • ${order.itemsCount} item(s)", style = MaterialTheme.typography.bodySmall, color = InkMuted)
                Text(formatInr(order.total), style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.ExtraBold), color = InkPrimary)
            }

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                Button(
                    onClick = onOpenInvoice,
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = BrandBlue, contentColor = Color.White),
                    modifier = Modifier.weight(1f).height(48.dp)
                ) {
                    Icon(Icons.AutoMirrored.Filled.ReceiptLong, contentDescription = null, modifier = Modifier.size(17.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("View Bill", fontWeight = FontWeight.Bold)
                }
                if (order.status == "Placed") {
                    OutlinedButton(
                        onClick = onCancelOrder,
                        enabled = !isBusy,
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, DangerBorder),
                        modifier = Modifier.weight(1f).height(48.dp).testTag("cancel_order_button_${order.id}")
                    ) {
                        Text("Cancel Order", color = DangerRed, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}
