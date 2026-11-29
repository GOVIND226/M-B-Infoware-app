package com.mbinfoware.app.ui.screens

import android.content.Intent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Share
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.mbinfoware.app.data.model.BusinessInfo
import com.mbinfoware.app.data.model.InputValidators
import com.mbinfoware.app.data.model.OrderLineItem
import com.mbinfoware.app.data.model.OrderRecord
import com.mbinfoware.app.data.model.Product
import com.mbinfoware.app.data.model.formatInr
import com.mbinfoware.app.data.model.formatTimestamp
import com.mbinfoware.app.ui.components.productDrawableForKey
import com.mbinfoware.app.ui.theme.ActionGreen
import com.mbinfoware.app.ui.theme.ActionGreenDeep
import com.mbinfoware.app.ui.theme.ActionGreenSoft
import com.mbinfoware.app.ui.theme.BorderHairline
import com.mbinfoware.app.ui.theme.BrandBlue
import com.mbinfoware.app.ui.theme.BrandBlueBorder
import com.mbinfoware.app.ui.theme.BrandBlueSoft
import com.mbinfoware.app.ui.theme.CanvasBg
import com.mbinfoware.app.ui.theme.InkMuted
import com.mbinfoware.app.ui.theme.InkPrimary
import com.mbinfoware.app.ui.theme.InkSecondary
import com.mbinfoware.app.ui.theme.SurfaceWhite
import com.mbinfoware.app.ui.viewmodel.StoreUiState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CartBottomSheet(
    state: StoreUiState,
    onDismiss: () -> Unit,
    onIncrement: (Product) -> Unit,
    onDecrement: (String) -> Unit,
    onRemove: (String) -> Unit,
    onProceedCheckout: () -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = CanvasBg
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text("Your Cart", style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.ExtraBold), color = InkPrimary)
                    Text("Fast delivery in Surendranagar", style = MaterialTheme.typography.bodySmall, color = ActionGreen)
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Filled.Close, contentDescription = "Close cart", tint = InkSecondary)
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            if (state.cartItems.isEmpty()) {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = SurfaceWhite,
                    border = BorderStroke(1.dp, BorderHairline),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Your cart is empty. Add any product from the shop to get started.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = InkSecondary,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(24.dp)
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxWidth().height(250.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(state.cartItems, key = { it.productId }) { entry ->
                        val matchingProduct = state.products.firstOrNull { it.id == entry.productId }
                            ?: Product(
                                id = entry.productId,
                                name = entry.productName,
                                category = entry.category,
                                price = entry.price,
                                mrp = entry.mrp,
                                imageKey = entry.imageKey
                            )
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = SurfaceWhite,
                            border = BorderStroke(1.dp, BorderHairline),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Image(
                                    painter = painterResource(id = productDrawableForKey(entry.imageKey)),
                                    contentDescription = entry.productName,
                                    contentScale = ContentScale.Fit,
                                    modifier = Modifier
                                        .size(56.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(CanvasBg)
                                        .padding(6.dp)
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(entry.productName, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = InkPrimary, maxLines = 1)
                                    Text("${formatInr(entry.price)} × ${entry.quantity}", style = MaterialTheme.typography.bodySmall, color = InkSecondary)
                                }
                                Surface(shape = RoundedCornerShape(12.dp), color = BrandBlue) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Box(
                                            contentAlignment = Alignment.Center,
                                            modifier = Modifier
                                                .size(40.dp)
                                                .clickable { onDecrement(entry.productId) }
                                                .testTag("cart_decrement_${entry.productId}")
                                        ) {
                                            Icon(Icons.Filled.Remove, contentDescription = "Decrease quantity", tint = Color.White, modifier = Modifier.size(18.dp))
                                        }
                                        Text("${entry.quantity}", color = Color.White, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 4.dp))
                                        Box(
                                            contentAlignment = Alignment.Center,
                                            modifier = Modifier
                                                .size(40.dp)
                                                .clickable { onIncrement(matchingProduct) }
                                                .testTag("cart_increment_${entry.productId}")
                                        ) {
                                            Icon(Icons.Filled.Add, contentDescription = "Increase quantity", tint = Color.White, modifier = Modifier.size(18.dp))
                                        }
                                    }
                                }
                                IconButton(
                                    onClick = { onRemove(entry.productId) },
                                    modifier = Modifier.size(44.dp).testTag("cart_remove_${entry.productId}")
                                ) {
                                    Icon(Icons.Filled.DeleteOutline, contentDescription = "Remove item", tint = InkMuted, modifier = Modifier.size(20.dp))
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = SurfaceWhite,
                    border = BorderStroke(1.dp, BorderHairline),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Price Summary", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = InkPrimary)
                        BillRow("Items Total", formatInr(state.cartSubtotal))
                        if (state.cartSavings > 0L) {
                            BillRow("You Save", "- ${formatInr(state.cartSavings)}", ActionGreen)
                        }
                        BillRow("GST (18%)", formatInr(state.cartGst))
                        BillRow(
                            "Delivery",
                            if (state.cartShipping == 0L) "FREE" else formatInr(state.cartShipping),
                            if (state.cartShipping == 0L) ActionGreen else InkPrimary
                        )
                        HorizontalDivider(color = BorderHairline, modifier = Modifier.padding(vertical = 4.dp))
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Total to Pay", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.ExtraBold), color = InkPrimary)
                            Text(formatInr(state.cartGrandTotal), style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.ExtraBold), color = InkPrimary)
                        }
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                Button(
                    onClick = onProceedCheckout,
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = ActionGreenDeep, contentColor = Color.White),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp)
                        .testTag("cart_proceed_checkout_button")
                ) {
                    Text(
                        text = "Continue to Checkout • ${formatInr(state.cartGrandTotal)}",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.ExtraBold),
                        color = Color.White
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                }
            }
            Spacer(modifier = Modifier.height(22.dp))
        }
    }
}

@Composable
private fun BillRow(label: String, value: String, valueColor: Color = InkPrimary) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = InkSecondary)
        Text(value, style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold), color = valueColor)
    }
}

@Composable
fun CheckoutScreen(
    state: StoreUiState,
    onBack: () -> Unit,
    onPlaceOrder: (
        name: String,
        email: String,
        phone: String,
        address: String,
        city: String,
        pincode: String,
        paymentMethod: String,
        deliveryNote: String
    ) -> Unit
) {
    val defaultAddr = state.primaryAddress
    val profile = state.userProfile

    var name by remember(profile?.id, defaultAddr?.id) { mutableStateOf(defaultAddr?.recipientName ?: profile?.name.orEmpty()) }
    var email by remember(profile?.id) { mutableStateOf(profile?.email.orEmpty()) }
    var phone by remember(profile?.id, defaultAddr?.id) { mutableStateOf(defaultAddr?.phone ?: profile?.phone.orEmpty()) }
    var street by remember(defaultAddr?.id) { mutableStateOf(defaultAddr?.street.orEmpty()) }
    var city by remember(defaultAddr?.id) { mutableStateOf(defaultAddr?.city ?: BusinessInfo.CITY) }
    var pincode by remember(defaultAddr?.id) { mutableStateOf(defaultAddr?.pincode ?: BusinessInfo.PINCODE) }
    val paymentMethod = InputValidators.PAYMENT_CASH_ON_DELIVERY
    var deliveryNote by remember { mutableStateOf("") }

    val quickNotes = listOf("Call when you arrive", "Need GST Bill", "Pickup at Mega Mall")

    val canSubmit = !state.isBusy &&
        state.cartItems.isNotEmpty() &&
        InputValidators.isValidCheckoutInput(
            customerName = name,
            customerEmail = email,
            customerPhone = phone,
            customerAddress = street,
            customerCity = city,
            customerPincode = pincode,
            paymentMethod = paymentMethod
        )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(CanvasBg)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(18.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Go back", tint = InkPrimary)
                    }
                    Column {
                        Text("Complete Your Order", style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.ExtraBold), color = InkPrimary)
                        Text("Safe & Simple Checkout • GST Bill Included", style = MaterialTheme.typography.bodySmall, color = ActionGreen)
                    }
                }
            }

            // 1. Delivery Address
            item {
                Card(
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
                    border = BorderStroke(1.dp, BorderHairline),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("1. Where should we deliver?", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), color = InkPrimary)
                        OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Your Full Name *") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(value = phone, onValueChange = { phone = it }, label = { Text("Phone Number *") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(value = email, onValueChange = { email = it }, label = { Text("Email for Bill *") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(value = street, onValueChange = { street = it }, label = { Text("House / Shop / Street Address *") }, modifier = Modifier.fillMaxWidth())
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedTextField(value = city, onValueChange = { city = it }, label = { Text("City *") }, singleLine = true, modifier = Modifier.weight(1f))
                            OutlinedTextField(value = pincode, onValueChange = { pincode = it }, label = { Text("Pincode *") }, singleLine = true, modifier = Modifier.weight(1f))
                        }
                    }
                }
            }

            // 2. Payment Method (Cash on Delivery Only)
            item {
                Card(
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
                    border = BorderStroke(1.dp, BorderHairline),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("2. Payment Method", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), color = InkPrimary)
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = BrandBlueSoft,
                            border = BorderStroke(1.2.dp, BrandBlue),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(16.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Cash on Delivery",
                                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                        color = InkPrimary
                                    )
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        text = "Pay when your order arrives at your doorstep. Official GST tax bill included.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = InkSecondary
                                    )
                                }
                                Spacer(modifier = Modifier.width(12.dp))
                                Icon(Icons.Filled.CheckCircle, contentDescription = "Selected", tint = BrandBlue, modifier = Modifier.size(22.dp))
                            }
                        }
                    }
                }
            }

            // 3. Optional Note
            item {
                Card(
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
                    border = BorderStroke(1.dp, BorderHairline),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("3. Delivery Note (Optional)", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), color = InkPrimary)
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(quickNotes) { note ->
                                val selected = deliveryNote == note
                                Surface(
                                    shape = RoundedCornerShape(50),
                                    color = if (selected) BrandBlueSoft else CanvasBg,
                                    border = BorderStroke(1.dp, if (selected) BrandBlueBorder else BorderHairline),
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(50))
                                        .clickable { deliveryNote = if (selected) "" else note }
                                ) {
                                    Text(
                                        text = note,
                                        style = MaterialTheme.typography.labelLarge.copy(
                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                        ),
                                        color = if (selected) BrandBlue else InkSecondary,
                                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // 4. Total Summary
            item {
                Card(
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
                    border = BorderStroke(1.dp, BorderHairline),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("4. Final Total (${state.cartCount} items)", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), color = InkPrimary)
                        BillRow("Items Total", formatInr(state.cartSubtotal))
                        BillRow("GST (18%)", formatInr(state.cartGst))
                        BillRow("Delivery", if (state.cartShipping == 0L) "FREE" else formatInr(state.cartShipping), ActionGreen)
                        HorizontalDivider(color = BorderHairline, modifier = Modifier.padding(vertical = 4.dp))
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Amount to Pay", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.ExtraBold), color = InkPrimary)
                            Text(formatInr(state.cartGrandTotal), style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.ExtraBold), color = BrandBlue)
                        }
                    }
                }
            }
        }

        // Sticky Place Order Footer
        Surface(
            color = SurfaceWhite,
            border = BorderStroke(1.dp, BorderHairline),
            shadowElevation = 6.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Box(modifier = Modifier.padding(16.dp)) {
                Button(
                    onClick = {
                        onPlaceOrder(name, email, phone, street, city, pincode, paymentMethod, deliveryNote)
                    },
                    enabled = canSubmit,
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = ActionGreenDeep, contentColor = Color.White),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp)
                        .testTag("checkout_place_order_button")
                ) {
                    if (state.isBusy) {
                        CircularProgressIndicator(modifier = Modifier.size(22.dp), color = Color.White, strokeWidth = 2.5.dp)
                    } else {
                        Text(
                            text = "Confirm & Place Order • ${formatInr(state.cartGrandTotal)}",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.ExtraBold),
                            color = Color.White
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun OrderConfirmationScreen(
    order: OrderRecord,
    onViewInvoice: () -> Unit,
    onTrackOrder: () -> Unit,
    onContinueShopping: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(CanvasBg)
            .statusBarsPadding()
            .navigationBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Surface(shape = CircleShape, color = ActionGreenSoft, modifier = Modifier.size(90.dp)) {
            Box(contentAlignment = Alignment.Center) {
                Icon(Icons.Filled.CheckCircle, contentDescription = "Confirmed", tint = ActionGreen, modifier = Modifier.size(54.dp))
            }
        }
        Spacer(modifier = Modifier.height(18.dp))
        Text("Order Placed!", style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.ExtraBold), color = InkPrimary)
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = "Thank you! Order ${order.orderNumber} is confirmed and we are preparing it now.",
            style = MaterialTheme.typography.bodyMedium,
            color = InkSecondary,
            textAlign = TextAlign.Center
        )

        Spacer(modifier = Modifier.height(20.dp))
        Card(
            shape = RoundedCornerShape(22.dp),
            colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
            border = BorderStroke(1.dp, BorderHairline),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                BillRow("Order Number", order.orderNumber)
                BillRow("Payment", order.paymentMethod)
                BillRow("Status", order.status, ActionGreen)
                BillRow("Items", order.itemsSummary)
                HorizontalDivider(color = BorderHairline, modifier = Modifier.padding(vertical = 4.dp))
                BillRow("Total (incl. GST)", formatInr(order.total), BrandBlue)
            }
        }

        Spacer(modifier = Modifier.height(22.dp))
        Button(
            onClick = onViewInvoice,
            shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.buttonColors(containerColor = BrandBlue, contentColor = Color.White),
            modifier = Modifier.fillMaxWidth().height(52.dp)
        ) {
            Icon(Icons.AutoMirrored.Filled.ReceiptLong, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Text("View & Share GST Bill", fontWeight = FontWeight.Bold)
        }
        Spacer(modifier = Modifier.height(10.dp))
        OutlinedButton(
            onClick = onTrackOrder,
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.dp, BrandBlueBorder),
            modifier = Modifier.fillMaxWidth().height(50.dp)
        ) {
            Text("Track My Order", color = BrandBlue, fontWeight = FontWeight.Bold)
        }
        Spacer(modifier = Modifier.height(8.dp))
        OutlinedButton(
            onClick = onContinueShopping,
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.dp, BorderHairline),
            modifier = Modifier.fillMaxWidth().height(50.dp)
        ) {
            Text("Back to Home", color = InkSecondary)
        }
    }
}

@Composable
fun TaxInvoiceDialog(
    order: OrderRecord,
    items: List<OrderLineItem>,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current

    fun buildShareText(): String = buildString {
        appendLine("TAX INVOICE — ${BusinessInfo.NAME}")
        appendLine("GSTIN: ${BusinessInfo.GSTIN}")
        appendLine(BusinessInfo.ADDRESS_FULL)
        appendLine("--------------------------------")
        appendLine("Order #: ${order.orderNumber}")
        appendLine("Date: ${formatTimestamp(order.createdAt)}")
        appendLine("Customer: ${order.customerName} (${order.customerPhone})")
        appendLine("Address: ${order.customerAddress}, ${order.customerCity} - ${order.customerPincode}")
        appendLine("--------------------------------")
        if (items.isNotEmpty()) {
            items.forEach { appendLine("${it.productName} x${it.quantity} — ${formatInr(it.price * it.quantity)}") }
        } else {
            appendLine(order.itemsSummary)
        }
        appendLine("--------------------------------")
        appendLine("Subtotal: ${formatInr(order.subtotal)}")
        appendLine("GST (18%): ${formatInr(order.gst)}")
        appendLine("Delivery: ${if (order.shipping == 0L) "FREE" else formatInr(order.shipping)}")
        appendLine("GRAND TOTAL: ${formatInr(order.total)}")
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = SurfaceWhite,
            border = BorderStroke(1.dp, BorderHairline),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 24.dp)
        ) {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()).padding(22.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text("GST TAX BILL", style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.ExtraBold), color = BrandBlue)
                        Text("${BusinessInfo.NAME} • GSTIN: ${BusinessInfo.GSTIN}", style = MaterialTheme.typography.labelSmall, color = InkSecondary)
                    }
                    IconButton(onClick = onDismiss) { Icon(Icons.Filled.Close, contentDescription = "Close", tint = InkSecondary) }
                }

                HorizontalDivider(color = BorderHairline)
                BillRow("Order Number", order.orderNumber)
                BillRow("Date", formatTimestamp(order.createdAt))
                BillRow("Status", order.status, ActionGreen)
                BillRow("Customer", "${order.customerName} (${order.customerPhone})")
                Text("${order.customerAddress}, ${order.customerCity} - ${order.customerPincode}", style = MaterialTheme.typography.bodySmall, color = InkSecondary)

                HorizontalDivider(color = BorderHairline)
                Text("Items", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = InkPrimary)
                if (items.isEmpty()) {
                    Text(order.itemsSummary, style = MaterialTheme.typography.bodyMedium, color = InkPrimary)
                } else {
                    items.forEach { item ->
                        BillRow("${item.productName} ×${item.quantity}", formatInr(item.price * item.quantity))
                    }
                }

                HorizontalDivider(color = BorderHairline)
                BillRow("Subtotal", formatInr(order.subtotal))
                BillRow("GST (18%)", formatInr(order.gst))
                BillRow("Delivery", if (order.shipping == 0L) "FREE" else formatInr(order.shipping), ActionGreen)
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Grand Total", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.ExtraBold), color = InkPrimary)
                    Text(formatInr(order.total), style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.ExtraBold), color = BrandBlue)
                }

                Spacer(modifier = Modifier.height(12.dp))
                Button(
                    onClick = {
                        val sendIntent = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_SUBJECT, "GST Bill ${order.orderNumber} — ${BusinessInfo.NAME}")
                            putExtra(Intent.EXTRA_TEXT, buildShareText())
                        }
                        runCatching { context.startActivity(Intent.createChooser(sendIntent, "Share GST Bill")) }
                    },
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = BrandBlue, contentColor = Color.White),
                    modifier = Modifier.fillMaxWidth().height(50.dp)
                ) {
                    Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Share Bill", fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}
