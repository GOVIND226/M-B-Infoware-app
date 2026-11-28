package com.mbinfoware.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.LocalShipping
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.ReceiptLong
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Timeline
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mbinfoware.app.data.model.AppPage
import com.mbinfoware.app.data.model.OrderRecord
import com.mbinfoware.app.data.model.formatDisplayDate
import com.mbinfoware.app.data.model.formatInr
import com.mbinfoware.app.data.model.productDrawableForKey
import com.mbinfoware.app.ui.components.MbFooter
import com.mbinfoware.app.ui.theme.BrandBlue
import com.mbinfoware.app.ui.theme.BrandBlue100
import com.mbinfoware.app.ui.theme.BrandSoft
import com.mbinfoware.app.ui.theme.DangerBorder
import com.mbinfoware.app.ui.theme.DangerRedDark
import com.mbinfoware.app.ui.theme.DangerSoft
import com.mbinfoware.app.ui.theme.Slate200
import com.mbinfoware.app.ui.theme.Slate300
import com.mbinfoware.app.ui.theme.Slate400
import com.mbinfoware.app.ui.theme.Slate50
import com.mbinfoware.app.ui.theme.Slate500
import com.mbinfoware.app.ui.theme.Slate600
import com.mbinfoware.app.ui.theme.Slate700
import com.mbinfoware.app.ui.theme.Slate900
import com.mbinfoware.app.ui.theme.SuccessGreen
import com.mbinfoware.app.ui.theme.SurfaceWhite
import com.mbinfoware.app.ui.theme.cyberGridBackground

@Composable
fun OrderTrackingScreen(
    isLoggedIn: Boolean,
    recentOrders: List<OrderRecord>,
    trackedOrder: OrderRecord?,
    errorMsg: String,
    onTrackOrder: (String) -> Unit,
    onViewInvoice: (OrderRecord) -> Unit,
    onNavigate: (AppPage) -> Unit
) {
    var trackingNumber by remember { mutableStateOf(trackedOrder?.orderNumber.orEmpty()) }
    val statuses = listOf("Placed", "Processing", "Shipped", "Delivered")

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .cyberGridBackground()
            .verticalScroll(rememberScrollState())
            .testTag("order_tracking_screen")
    ) {
        Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = 24.dp)) {
            // Header Icon + Title
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    modifier = Modifier
                        .size(64.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .background(BrandBlue100),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Filled.Inventory2, contentDescription = null, tint = BrandBlue, modifier = Modifier.size(32.dp))
                }
                Spacer(Modifier.height(12.dp))
                Text("Track Your Order", style = MaterialTheme.typography.displayMedium.copy(color = Slate900))
                Spacer(Modifier.height(6.dp))
                Text(
                    "Enter your order number (e.g. ORD-BA4D0059) to see live status.",
                    style = MaterialTheme.typography.bodyMedium.copy(color = Slate600),
                    textAlign = TextAlign.Center
                )
            }

            Spacer(Modifier.height(20.dp))

            // Search Box
            Card(
                shape = RoundedCornerShape(22.dp),
                colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
                elevation = CardDefaults.cardElevation(defaultElevation = 4.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedTextField(
                        value = trackingNumber,
                        onValueChange = { trackingNumber = it },
                        placeholder = { Text("Enter order number (e.g. ORD-BA4D0059)") },
                        leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null, tint = Slate400) },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("track_order_input")
                    )
                    Button(
                        onClick = { onTrackOrder(trackingNumber) },
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = BrandBlue),
                        contentPadding = PaddingValues(vertical = 14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("track_order_button")
                    ) {
                        Icon(Icons.Filled.Search, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Track", style = MaterialTheme.typography.titleSmall)
                    }

                    if (recentOrders.isNotEmpty()) {
                        Text("Quick Lookup:", style = MaterialTheme.typography.labelMedium.copy(color = Slate500))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            recentOrders.take(5).forEach { ord ->
                                AssistChip(
                                    onClick = {
                                        trackingNumber = ord.orderNumber
                                        onTrackOrder(ord.orderNumber)
                                    },
                                    label = { Text(ord.orderNumber) }
                                )
                            }
                        }
                    }
                }
            }

            if (errorMsg.isNotEmpty()) {
                Spacer(Modifier.height(14.dp))
                Surface(
                    color = DangerSoft,
                    border = BorderStroke(1.dp, DangerBorder),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(14.dp)
                    ) {
                        Icon(Icons.Filled.ErrorOutline, contentDescription = null, tint = DangerRedDark)
                        Spacer(Modifier.width(10.dp))
                        Text(errorMsg, style = MaterialTheme.typography.bodySmall.copy(color = DangerRedDark))
                    }
                }
            }

            if (trackedOrder != null) {
                Spacer(Modifier.height(20.dp))

                // Status Timeline Card
                Card(
                    shape = RoundedCornerShape(22.dp),
                    colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
                    elevation = CardDefaults.cardElevation(defaultElevation = 4.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(20.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.Timeline, contentDescription = null, tint = BrandBlue)
                            Spacer(Modifier.width(8.dp))
                            Text("Order Status", style = MaterialTheme.typography.titleLarge.copy(color = Slate900))
                        }
                        Spacer(Modifier.height(18.dp))

                        if (trackedOrder.status == "Cancelled") {
                            Surface(
                                color = DangerSoft,
                                border = BorderStroke(1.dp, DangerBorder),
                                shape = RoundedCornerShape(16.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(20.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Icon(Icons.Filled.Cancel, contentDescription = null, tint = DangerRedDark, modifier = Modifier.size(44.dp))
                                    Spacer(Modifier.height(8.dp))
                                    Text("Order Cancelled", style = MaterialTheme.typography.titleMedium.copy(color = DangerRedDark))
                                }
                            }
                        } else {
                            val currentIdx = statuses.indexOf(trackedOrder.status).coerceAtLeast(0)
                            Column {
                                statuses.forEachIndexed { idx, status ->
                                    val isCompleted = idx <= currentIdx
                                    val isActive = idx == currentIdx
                                    val stepIcon = when (status) {
                                        "Placed" -> Icons.Filled.Inventory2
                                        "Processing" -> Icons.Filled.Settings
                                        "Shipped" -> Icons.Filled.LocalShipping
                                        else -> Icons.Filled.CheckCircle
                                    }
                                    Row(verticalAlignment = Alignment.Top) {
                                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                            Box(
                                                modifier = Modifier
                                                    .size(38.dp)
                                                    .clip(CircleShape)
                                                    .background(if (isCompleted) BrandBlue else Slate200),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Icon(
                                                    imageVector = if (isCompleted && !isActive) Icons.Filled.Check else stepIcon,
                                                    contentDescription = null,
                                                    tint = if (isCompleted) SurfaceWhite else Slate400,
                                                    modifier = Modifier.size(20.dp)
                                                )
                                            }
                                            if (idx < statuses.lastIndex) {
                                                Box(
                                                    modifier = Modifier
                                                        .width(3.dp)
                                                        .height(28.dp)
                                                        .background(if (idx < currentIdx) BrandBlue else Slate200)
                                                )
                                            }
                                        }
                                        Spacer(Modifier.width(14.dp))
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            modifier = Modifier.padding(top = 8.dp)
                                        ) {
                                            Text(
                                                text = status,
                                                style = MaterialTheme.typography.titleSmall.copy(
                                                    color = if (isCompleted) Slate900 else Slate400,
                                                    fontWeight = if (isCompleted) FontWeight.Bold else FontWeight.Medium
                                                )
                                            )
                                            if (isActive) {
                                                Spacer(Modifier.width(8.dp))
                                                Surface(color = BrandSoft, shape = RoundedCornerShape(50)) {
                                                    Text(
                                                        "Current",
                                                        style = MaterialTheme.typography.labelSmall.copy(color = BrandBlue),
                                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                Spacer(Modifier.height(16.dp))

                // Order Details Card
                Card(
                    shape = RoundedCornerShape(22.dp),
                    colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
                    elevation = CardDefaults.cardElevation(defaultElevation = 4.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(20.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Filled.ReceiptLong, contentDescription = null, tint = BrandBlue)
                                Spacer(Modifier.width(8.dp))
                                Text("Order Details", style = MaterialTheme.typography.titleLarge.copy(color = Slate900))
                            }
                            OutlinedButton(
                                onClick = { onViewInvoice(trackedOrder) },
                                colors = ButtonDefaults.outlinedButtonColors(containerColor = BrandSoft, contentColor = BrandBlue),
                                border = BorderStroke(1.dp, BrandBlue100),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Icon(Icons.Filled.Print, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Invoice", style = MaterialTheme.typography.labelMedium)
                            }
                        }

                        Spacer(Modifier.height(14.dp))
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            OrderMetaTile("Order Number", trackedOrder.orderNumber, BrandBlue, Modifier.weight(1f))
                            OrderMetaTile("Order Date", formatDisplayDate(trackedOrder.createdAt), Slate900, Modifier.weight(1f))
                        }
                        Spacer(Modifier.height(10.dp))
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            OrderMetaTile(
                                "Payment",
                                if (trackedOrder.paymentMethod == "cod") "Cash on Delivery" else "Online Payment",
                                Slate900,
                                Modifier.weight(1f)
                            )
                            OrderMetaTile("Total Amount", formatInr(trackedOrder.total), SuccessGreen, Modifier.weight(1f))
                        }

                        Spacer(Modifier.height(18.dp))
                        Text("Items Ordered", style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(10.dp))
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            trackedOrder.items.forEach { item ->
                                Surface(
                                    color = Slate50,
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.padding(12.dp)
                                    ) {
                                        Image(
                                            painter = painterResource(id = productDrawableForKey(item.imageKey)),
                                            contentDescription = item.name,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.size(54.dp).clip(RoundedCornerShape(10.dp))
                                        )
                                        Spacer(Modifier.width(12.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(item.name, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                            Text("Qty: ${item.quantity}", style = MaterialTheme.typography.bodySmall.copy(color = Slate500))
                                        }
                                        Text(
                                            formatInr(item.price * item.quantity),
                                            style = MaterialTheme.typography.titleSmall.copy(color = BrandBlue, fontWeight = FontWeight.Bold)
                                        )
                                    }
                                }
                            }
                        }

                        Spacer(Modifier.height(16.dp))
                        Text("Shipping Information", style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(8.dp))
                        Surface(color = Slate50, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text("${trackedOrder.customer.firstName} ${trackedOrder.customer.lastName}", style = MaterialTheme.typography.titleSmall)
                                Text("${trackedOrder.customer.phone} • ${trackedOrder.customer.email}", style = MaterialTheme.typography.bodySmall.copy(color = Slate500))
                                Text(trackedOrder.customer.address, style = MaterialTheme.typography.bodySmall.copy(color = Slate700))
                                Text("${trackedOrder.customer.city}, ${trackedOrder.customer.state} - ${trackedOrder.customer.pincode}", style = MaterialTheme.typography.bodySmall.copy(color = Slate700))
                            }
                        }

                        HorizontalDivider(color = Slate200, modifier = Modifier.padding(vertical = 14.dp))
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Subtotal", color = Slate600, style = MaterialTheme.typography.bodyMedium)
                            Text(formatInr(trackedOrder.subtotal), style = MaterialTheme.typography.bodyMedium)
                        }
                        Spacer(Modifier.height(4.dp))
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Shipping", color = Slate600, style = MaterialTheme.typography.bodyMedium)
                            Text(if (trackedOrder.shipping == 0.0) "FREE" else formatInr(trackedOrder.shipping), style = MaterialTheme.typography.bodyMedium)
                        }
                        HorizontalDivider(color = Slate300, modifier = Modifier.padding(vertical = 8.dp))
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Total", style = MaterialTheme.typography.titleLarge)
                            Text(formatInr(trackedOrder.total), style = MaterialTheme.typography.titleLarge)
                        }
                    }
                }
            }
        }

        MbFooter(isLoggedIn = isLoggedIn, onNavigate = onNavigate)
    }
}

@Composable
private fun OrderMetaTile(
    label: String,
    value: String,
    valueColor: androidx.compose.ui.graphics.Color,
    modifier: Modifier = Modifier
) {
    Surface(
        color = Slate50,
        shape = RoundedCornerShape(14.dp),
        modifier = modifier
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(label, style = MaterialTheme.typography.labelSmall.copy(color = Slate500))
            Spacer(Modifier.height(3.dp))
            Text(value, style = MaterialTheme.typography.titleSmall.copy(color = valueColor, fontWeight = FontWeight.Bold))
        }
    }
}
