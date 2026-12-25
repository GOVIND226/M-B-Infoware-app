package com.mbinfoware.app.ui.screens

import android.content.Intent
import android.net.Uri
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.LocalShipping
import androidx.compose.material.icons.filled.MyLocation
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
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.mbinfoware.app.data.model.BusinessInfo
import com.mbinfoware.app.data.model.InputValidators
import com.mbinfoware.app.data.model.OrderLineItem
import com.mbinfoware.app.data.model.OrderRecord
import com.mbinfoware.app.data.model.PincodeServiceabilityStatus
import com.mbinfoware.app.data.model.Product
import com.mbinfoware.app.data.model.formatInr
import com.mbinfoware.app.data.model.formatTimestamp
import com.mbinfoware.app.ui.components.ProductCatalogImage
import com.mbinfoware.app.ui.theme.ActionGreen
import com.mbinfoware.app.ui.theme.ActionGreenDeep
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
import com.mbinfoware.app.ui.theme.SurfaceWhite
import com.mbinfoware.app.ui.viewmodel.StoreUiState
import java.util.Locale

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
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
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
                    Text("Prices include 18% GST • Fast delivery", style = MaterialTheme.typography.bodySmall, color = ActionGreen)
                }
                IconButton(onClick = onDismiss, modifier = Modifier.size(48.dp)) {
                    Icon(Icons.Filled.Close, contentDescription = "Close cart", tint = InkSecondary)
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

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
                Spacer(modifier = Modifier.height(24.dp))
            } else {
                // Scrollable body so landscape phones never clip the Checkout CTA off-screen
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(bottom = 12.dp)
                ) {
                    items(state.cartItems, key = { it.productId }) { entry ->
                        val matchingProduct = state.products.firstOrNull { it.id == entry.productId }
                            ?: Product(
                                id = entry.productId,
                                name = entry.productName,
                                category = entry.category,
                                price = entry.price,
                                mrp = entry.mrp,
                                stock = InputValidators.MAX_ITEM_QUANTITY,
                                imageKey = entry.imageKey,
                                imageUrl = entry.imageUrl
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
                                ProductCatalogImage(
                                    imageKey = entry.imageKey,
                                    imageUrl = matchingProduct.primaryImageUrl.ifBlank { entry.imageUrl },
                                    contentDescription = entry.productName,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .size(56.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(CanvasBg)
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(entry.productName, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = InkPrimary, maxLines = 1)
                                    Text("${formatInr(entry.price)} × ${entry.quantity} (incl. GST)", style = MaterialTheme.typography.bodySmall, color = InkSecondary)
                                }
                                Surface(shape = RoundedCornerShape(12.dp), color = BrandBlue) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        IconButton(
                                            onClick = { onDecrement(entry.productId) },
                                            modifier = Modifier
                                                .size(44.dp)
                                                .testTag("cart_decrement_${entry.productId}")
                                        ) {
                                            Icon(Icons.Filled.Remove, contentDescription = "Decrease quantity", tint = Color.White, modifier = Modifier.size(18.dp))
                                        }
                                        Text("${entry.quantity}", color = Color.White, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 2.dp))
                                        IconButton(
                                            onClick = { onIncrement(matchingProduct) },
                                            modifier = Modifier
                                                .size(44.dp)
                                                .testTag("cart_increment_${entry.productId}")
                                        ) {
                                            Icon(Icons.Filled.Add, contentDescription = "Increase quantity", tint = Color.White, modifier = Modifier.size(18.dp))
                                        }
                                    }
                                }
                                IconButton(
                                    onClick = { onRemove(entry.productId) },
                                    modifier = Modifier.size(48.dp).testTag("cart_remove_${entry.productId}")
                                ) {
                                    Icon(Icons.Filled.DeleteOutline, contentDescription = "Remove item", tint = InkMuted, modifier = Modifier.size(20.dp))
                                }
                            }
                        }
                    }

                    item(key = "cart_price_summary") {
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = SurfaceWhite,
                            border = BorderStroke(1.dp, BorderHairline),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text("Price Summary (GST Inclusive)", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = InkPrimary)
                                BillRow("Items Total (incl. 18% GST)", formatInr(state.cartGrossItemsTotal))
                                BillRow("  • Taxable Value", formatInr(state.cartSubtotal), InkMuted)
                                BillRow("  • CGST (9%) + SGST (9%)", "${formatInr(state.cartCgst)} + ${formatInr(state.cartSgst)}", InkMuted)
                                if (state.cartSavings > 0L) {
                                    BillRow("Total Savings on MRP", "- ${formatInr(state.cartSavings)}", ActionGreen)
                                }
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
                    }
                }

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
                Spacer(modifier = Modifier.height(18.dp))
            }
        }
    }
}

@Composable
private fun BillRow(label: String, value: String, valueColor: Color = InkPrimary) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = InkSecondary, modifier = Modifier.weight(1f))
        Spacer(modifier = Modifier.width(8.dp))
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
        deliveryNote: String,
        customerGstin: String
    ) -> Unit,
    onRequestCurrentLocation: () -> Unit = {}
) {
    val defaultAddr = state.primaryAddress
    val fallbackLoc = state.detectedLocation
    val profile = state.userProfile

    var name by rememberSaveable(profile?.id, defaultAddr?.id) { mutableStateOf(defaultAddr?.recipientName ?: profile?.name.orEmpty()) }
    var email by rememberSaveable(profile?.id) { mutableStateOf(profile?.email.orEmpty()) }
    var phone by rememberSaveable(profile?.id, defaultAddr?.id) { mutableStateOf(defaultAddr?.phone ?: profile?.phone.orEmpty()) }
    var street by rememberSaveable(defaultAddr?.id) {
        mutableStateOf(defaultAddr?.street ?: fallbackLoc?.street.orEmpty())
    }
    var city by rememberSaveable(defaultAddr?.id) {
        mutableStateOf(defaultAddr?.city ?: fallbackLoc?.city ?: BusinessInfo.CITY)
    }
    var pincode by rememberSaveable(defaultAddr?.id) {
        mutableStateOf(defaultAddr?.pincode ?: fallbackLoc?.pincode ?: BusinessInfo.PINCODE)
    }

    LaunchedEffect(defaultAddr?.id, fallbackLoc) {
        if (defaultAddr == null && fallbackLoc != null && street.isBlank()) {
            street = fallbackLoc.street
            city = fallbackLoc.city
            pincode = fallbackLoc.pincode
        }
    }
    var customerGstin by rememberSaveable { mutableStateOf("") }
    val paymentMethod = InputValidators.PAYMENT_CASH_ON_DELIVERY
    var deliveryNote by rememberSaveable { mutableStateOf("") }

    val context = LocalContext.current
    val quickNotes = listOf("Call when you arrive", "Office / B2B Bill", "Pickup at Mega Mall")
    val pincodeEvaluation = state.serviceAreaConfig.evaluatePincode(pincode)
    val isOutOfZone = pincodeEvaluation.status == PincodeServiceabilityStatus.OUT_OF_ZONE
    val gstinValid = InputValidators.isValidOptionalGstin(customerGstin)

    // Snapshot the cart while submitting so clearing the cart server-side never flashes "0 items / ₹0"
    var lastNonEmptyCart by remember { mutableStateOf(state.cartItems) }
    if (state.cartItems.isNotEmpty()) {
        lastNonEmptyCart = state.cartItems
    }
    val isSubmittingOrder = state.isBusy
    val keepCartSnapshot = state.isBusy || (state.cartItems.isEmpty() && state.pendingCheckoutOrderId != null)
    val effectiveCartItems = if (state.cartItems.isNotEmpty() || !keepCartSnapshot) {
        state.cartItems
    } else {
        lastNonEmptyCart
    }
    val effectiveTotals = remember(effectiveCartItems) {
        InputValidators.calculateOrderTotals(effectiveCartItems)
    }

    val canSubmit = !isSubmittingOrder &&
        state.cartItems.isNotEmpty() &&
        gstinValid &&
        InputValidators.isValidCheckoutInput(
            customerName = name,
            customerEmail = email,
            customerPhone = phone,
            customerAddress = street,
            customerCity = city,
            customerPincode = pincode,
            paymentMethod = paymentMethod,
            customerGstin = customerGstin,
            serviceAreaConfig = state.serviceAreaConfig
        )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(CanvasBg),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        LazyColumn(
            modifier = Modifier
                .widthIn(max = 680.dp)
                .weight(1f)
                .fillMaxWidth(),
            contentPadding = PaddingValues(18.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onBack, modifier = Modifier.size(48.dp)) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Go back", tint = InkPrimary)
                    }
                    Column {
                        Text("Complete Your Order", style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.ExtraBold), color = InkPrimary)
                        Text("Prices include 18% GST • No hidden charges", style = MaterialTheme.typography.bodySmall, color = ActionGreen)
                    }
                }
            }

            // 1. Delivery Address & Pincode Serviceability
            item {
                Card(
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
                    border = BorderStroke(1.dp, BorderHairline),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "1. Where should we deliver?",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                color = InkPrimary,
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedButton(
                                onClick = {
                                    if (fallbackLoc != null) {
                                        street = fallbackLoc.street
                                        city = fallbackLoc.city
                                        pincode = fallbackLoc.pincode
                                    } else {
                                        street = ""
                                    }
                                    onRequestCurrentLocation()
                                },
                                shape = RoundedCornerShape(50),
                                border = BorderStroke(1.dp, BrandBlueBorder),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                modifier = Modifier.height(36.dp).testTag("checkout_use_location_button")
                            ) {
                                Icon(Icons.Filled.MyLocation, contentDescription = null, tint = BrandBlue, modifier = Modifier.size(15.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "Use Location",
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                    color = BrandBlue
                                )
                            }
                        }

                        if (defaultAddr == null && fallbackLoc != null && street == fallbackLoc.street) {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = ActionGreenSoft,
                                border = BorderStroke(1.dp, ActionGreen),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = "Auto-filled from your device location since no saved address was found. Add your house/shop number if needed.",
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = ActionGreen,
                                    modifier = Modifier.padding(10.dp)
                                )
                            }
                        }
                        OutlinedTextField(
                            value = name,
                            onValueChange = { name = it },
                            label = { Text("Receiver Full Name *") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Next),
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = phone,
                            onValueChange = { phone = it },
                            label = { Text("Phone Number *") },
                            singleLine = true,
                            isError = phone.isNotBlank() && !InputValidators.isValidPhone(phone),
                            supportingText = if (phone.isNotBlank() && !InputValidators.isValidPhone(phone)) {
                                { Text("Enter at least 6 digits") }
                            } else null,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone, imeAction = ImeAction.Next),
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = email,
                            onValueChange = { email = it },
                            label = { Text("Email for Bill *") },
                            singleLine = true,
                            isError = email.isNotBlank() && !InputValidators.isValidEmail(email),
                            supportingText = if (email.isNotBlank() && !InputValidators.isValidEmail(email)) {
                                { Text("Enter a valid email address") }
                            } else null,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = ImeAction.Next),
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = street,
                            onValueChange = { street = it },
                            label = { Text("House / Shop / Street Address *") },
                            modifier = Modifier.fillMaxWidth()
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedTextField(
                                value = city,
                                onValueChange = { city = it },
                                label = { Text("City *") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedTextField(
                                value = pincode,
                                onValueChange = { if (it.length <= 12) pincode = it },
                                label = { Text("Pincode *") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
                                modifier = Modifier.weight(1f).testTag("checkout_pincode_input")
                            )
                        }

                        // Live Delivery Zone Serviceability Pill & Outside-Zone WhatsApp Inquiry CTA
                        val isServiceable = pincodeEvaluation.status == PincodeServiceabilityStatus.SERVICEABLE
                        val isInvalidPin = pincode.isNotBlank() &&
                            pincodeEvaluation.status == PincodeServiceabilityStatus.INVALID_FORMAT
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = when {
                                isInvalidPin || isOutOfZone -> DangerSoft
                                isServiceable -> ActionGreenSoft
                                else -> BrandBlueSoft
                            },
                            border = BorderStroke(
                                1.dp,
                                when {
                                    isInvalidPin || isOutOfZone -> DangerBorder
                                    isServiceable -> ActionGreen
                                    else -> BrandBlueBorder
                                }
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag(if (isOutOfZone) "checkout_out_of_zone_card" else "checkout_zone_status_card")
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        imageVector = Icons.Filled.LocalShipping,
                                        contentDescription = null,
                                        tint = when {
                                            isInvalidPin || isOutOfZone -> DangerRed
                                            isServiceable -> ActionGreen
                                            else -> BrandBlue
                                        },
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Column {
                                        Text(
                                            text = if (isOutOfZone) {
                                                "Outside Current Delivery Area (${pincode.trim()})"
                                            } else {
                                                pincodeEvaluation.badgeLabel
                                            },
                                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                            color = when {
                                                isInvalidPin || isOutOfZone -> DangerRed
                                                isServiceable -> ActionGreen
                                                else -> BrandBlue
                                            }
                                        )
                                        Text(
                                            text = pincodeEvaluation.etaDescription,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = InkSecondary
                                        )
                                    }
                                }

                                if (isOutOfZone) {
                                    val whatsappDigits = state.storeContactSettings.whatsappNumber
                                        .filter { it.isDigit() }
                                        .ifBlank { BusinessInfo.WHATSAPP_NUMBER }
                                    Button(
                                        onClick = {
                                            val itemsText = state.cartItems.joinToString(", ") {
                                                "${it.productName} x${it.quantity}"
                                            }
                                            val inquiryMsg = buildString {
                                                append("Hello M B Infoware, I would like to enquire about outside-zone delivery to ")
                                                append("${city.trim().ifBlank { "my city" }} (${pincode.trim()}).\n")
                                                append("Items: $itemsText\n")
                                                append("Cart Total: ${formatInr(state.cartGrandTotal)}")
                                            }
                                            val url = "https://wa.me/$whatsappDigits?text=${Uri.encode(inquiryMsg)}"
                                            runCatching {
                                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                                            }
                                        },
                                        shape = RoundedCornerShape(12.dp),
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = ActionGreenDeep,
                                            contentColor = Color.White
                                        ),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(46.dp)
                                            .testTag("checkout_whatsapp_outside_zone_button")
                                    ) {
                                        Text(
                                            text = "Enquire on WhatsApp for Outside Delivery",
                                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                            color = Color.White
                                        )
                                    }
                                }
                            }
                        }

                        OutlinedTextField(
                            value = customerGstin,
                            onValueChange = { if (it.length <= 15) customerGstin = it.uppercase(Locale.ROOT) },
                            label = { Text("Business GSTIN (Optional — for B2B input credit)") },
                            singleLine = true,
                            isError = !gstinValid,
                            supportingText = if (!gstinValid) {
                                { Text("Enter a valid 15-character GSTIN (e.g. 24ABCDE1234F1Z5) or leave blank") }
                            } else null,
                            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters),
                            modifier = Modifier.fillMaxWidth()
                        )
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
                                        text = "Pay when your order arrives at your doorstep or counter pickup. Itemized GST bill included.",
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
                                        .height(44.dp)
                                        .clip(RoundedCornerShape(50))
                                        .clickable(role = Role.RadioButton) { deliveryNote = if (selected) "" else note }
                                ) {
                                    Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 14.dp)) {
                                        Text(
                                            text = note,
                                            style = MaterialTheme.typography.labelLarge.copy(
                                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                            ),
                                            color = if (selected) BrandBlue else InkSecondary
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 4. Total Summary (GST-Inclusive)
            item {
                Card(
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
                    border = BorderStroke(1.dp, BorderHairline),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("4. Final Total (${effectiveTotals.itemsCount} items)", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), color = InkPrimary)
                        BillRow("Items Total (incl. 18% GST)", formatInr(effectiveTotals.grossItemsTotal))
                        BillRow("  • Taxable Value", formatInr(effectiveTotals.subtotal), InkMuted)
                        BillRow("  • CGST (9%) + SGST (9%)", "${formatInr(effectiveTotals.cgst)} + ${formatInr(effectiveTotals.sgst)}", InkMuted)
                        BillRow(
                            "Delivery",
                            if (effectiveTotals.shipping == 0L) "FREE" else formatInr(effectiveTotals.shipping),
                            if (effectiveTotals.shipping == 0L) ActionGreen else InkPrimary
                        )
                        HorizontalDivider(color = BorderHairline, modifier = Modifier.padding(vertical = 4.dp))
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Amount to Pay", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.ExtraBold), color = InkPrimary)
                            Text(formatInr(effectiveTotals.total), style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.ExtraBold), color = BrandBlue)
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
            Box(modifier = Modifier.widthIn(max = 680.dp).fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                Button(
                    onClick = {
                        onPlaceOrder(
                            name,
                            email,
                            phone,
                            street,
                            city,
                            pincode,
                            paymentMethod,
                            deliveryNote.trim(),
                            customerGstin.trim()
                        )
                    },
                    enabled = canSubmit,
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = ActionGreenDeep, contentColor = Color.White),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp)
                        .testTag("checkout_place_order_button")
                ) {
                    if (isSubmittingOrder) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(20.dp), color = Color.White, strokeWidth = 2.5.dp)
                            Text(
                                text = "Confirming your order...",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.ExtraBold),
                                color = Color.White
                            )
                        }
                    } else {
                        Text(
                            text = if (isOutOfZone) {
                                "Outside Active Delivery Zone (${pincode.trim()})"
                            } else {
                                "Confirm & Place Order • ${formatInr(effectiveTotals.total)}"
                            },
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
    Box(modifier = Modifier.fillMaxSize().background(CanvasBg), contentAlignment = Alignment.Center) {
        Column(
            modifier = Modifier
                .widthIn(max = 580.dp)
                .fillMaxSize()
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
                    BillRow("Total (incl. 18% GST)", formatInr(order.total), BrandBlue)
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
                Text("View & Share Bill", fontWeight = FontWeight.Bold)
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
}

@Composable
fun TaxInvoiceDialog(
    order: OrderRecord,
    items: List<OrderLineItem>,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val hasGstin = BusinessInfo.hasVerifiedGstin
    val headerTitle = if (hasGstin) "GST TAX INVOICE" else "RETAIL BILL (GST INCLUSIVE)"

    fun buildShareText(): String = buildString {
        appendLine("$headerTitle — ${BusinessInfo.NAME}")
        if (hasGstin) {
            appendLine("GSTIN: ${BusinessInfo.GSTIN}")
        }
        appendLine(BusinessInfo.ADDRESS_FULL)
        appendLine("Phone: ${BusinessInfo.PHONE_DISPLAY}")
        appendLine("--------------------------------")
        appendLine("Order #: ${order.orderNumber}")
        appendLine("Date: ${formatTimestamp(order.createdAt)}")
        appendLine("Customer: ${order.customerName} (${order.customerPhone})")
        if (!order.customerGstin.isNullOrBlank()) {
            appendLine("Buyer GSTIN: ${order.customerGstin}")
        }
        appendLine("Address: ${order.customerAddress}, ${order.customerCity} - ${order.customerPincode}")
        if (!order.deliveryNote.isNullOrBlank()) {
            appendLine("Note: ${order.deliveryNote}")
        }
        appendLine("--------------------------------")
        if (items.isNotEmpty()) {
            items.forEach {
                appendLine("${it.productName} [HSN ${it.hsnCode}] x${it.quantity} — ${formatInr(it.price * it.quantity)}")
            }
        } else {
            appendLine(order.itemsSummary)
        }
        appendLine("--------------------------------")
        appendLine("Taxable Value: ${formatInr(order.subtotal)}")
        appendLine("CGST (9%): ${formatInr(order.cgst)}")
        appendLine("SGST (9%): ${formatInr(order.sgst)}")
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
            modifier = Modifier
                .widthIn(max = 560.dp)
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 24.dp)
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
                    Column(modifier = Modifier.weight(1f)) {
                        Text(headerTitle, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.ExtraBold), color = BrandBlue)
                        Text(
                            text = if (hasGstin) "${BusinessInfo.NAME} • GSTIN: ${BusinessInfo.GSTIN}" else "${BusinessInfo.NAME} • ${BusinessInfo.CITY}",
                            style = MaterialTheme.typography.labelSmall,
                            color = InkSecondary
                        )
                    }
                    IconButton(onClick = onDismiss, modifier = Modifier.size(48.dp)) {
                        Icon(Icons.Filled.Close, contentDescription = "Close", tint = InkSecondary)
                    }
                }

                HorizontalDivider(color = BorderHairline)
                BillRow("Order Number", order.orderNumber)
                BillRow("Date", formatTimestamp(order.createdAt))
                BillRow("Status", order.status, ActionGreen)
                BillRow("Customer", "${order.customerName} (${order.customerPhone})")
                if (!order.customerGstin.isNullOrBlank()) {
                    BillRow("Buyer GSTIN", order.customerGstin)
                }
                Text("${order.customerAddress}, ${order.customerCity} - ${order.customerPincode}", style = MaterialTheme.typography.bodySmall, color = InkSecondary)
                if (!order.deliveryNote.isNullOrBlank()) {
                    Text("Note: ${order.deliveryNote}", style = MaterialTheme.typography.labelSmall, color = InkMuted)
                }

                HorizontalDivider(color = BorderHairline)
                Text("Items (Incl. GST)", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = InkPrimary)
                if (items.isEmpty()) {
                    Text(order.itemsSummary, style = MaterialTheme.typography.bodyMedium, color = InkPrimary)
                } else {
                    items.forEach { item ->
                        BillRow("${item.productName} (HSN ${item.hsnCode}) ×${item.quantity}", formatInr(item.price * item.quantity))
                    }
                }

                HorizontalDivider(color = BorderHairline)
                BillRow("Taxable Value", formatInr(order.subtotal))
                BillRow("CGST (9%)", formatInr(order.cgst))
                BillRow("SGST (9%)", formatInr(order.sgst))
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
                            putExtra(Intent.EXTRA_SUBJECT, "Bill ${order.orderNumber} — ${BusinessInfo.NAME}")
                            putExtra(Intent.EXTRA_TEXT, buildShareText())
                        }
                        runCatching { context.startActivity(Intent.createChooser(sendIntent, "Share Bill")) }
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
