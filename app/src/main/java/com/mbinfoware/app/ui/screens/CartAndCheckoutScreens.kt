package com.mbinfoware.app.ui.screens

import android.content.Intent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CreditCard
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.mbinfoware.app.data.model.AppPage
import com.mbinfoware.app.data.model.BusinessInfo
import com.mbinfoware.app.data.model.CartItem
import com.mbinfoware.app.data.model.OrderCustomerInfo
import com.mbinfoware.app.data.model.OrderRecord
import com.mbinfoware.app.data.model.SavedAddress
import com.mbinfoware.app.data.model.UserProfile
import com.mbinfoware.app.data.model.formatDisplayDate
import com.mbinfoware.app.data.model.formatInr
import com.mbinfoware.app.ui.theme.BrandBlue
import com.mbinfoware.app.ui.theme.BrandBlue100
import com.mbinfoware.app.ui.theme.BrandSoft
import com.mbinfoware.app.ui.theme.DangerRed
import com.mbinfoware.app.ui.theme.OutfitFontFamily
import com.mbinfoware.app.ui.theme.Slate100
import com.mbinfoware.app.ui.theme.Slate200
import com.mbinfoware.app.ui.theme.Slate300
import com.mbinfoware.app.ui.theme.Slate400
import com.mbinfoware.app.ui.theme.Slate50
import com.mbinfoware.app.ui.theme.Slate500
import com.mbinfoware.app.ui.theme.Slate600
import com.mbinfoware.app.ui.theme.Slate700
import com.mbinfoware.app.ui.theme.Slate900
import com.mbinfoware.app.ui.theme.SuccessBorder
import com.mbinfoware.app.ui.theme.SuccessEmerald
import com.mbinfoware.app.ui.theme.SuccessSoft
import com.mbinfoware.app.ui.theme.SuccessText
import com.mbinfoware.app.ui.theme.SurfaceWhite
import com.mbinfoware.app.ui.theme.cyberGridBackground

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CartBottomSheet(
    cart: List<CartItem>,
    subtotal: Double,
    shipping: Double,
    total: Double,
    onDismiss: () -> Unit,
    onUpdateQuantity: (Int, Int) -> Unit,
    onRemoveItem: (Int) -> Unit,
    onProceedToCheckout: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = SurfaceWhite,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp)
                .testTag("cart_sheet")
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Shopping Cart", style = MaterialTheme.typography.headlineSmall.copy(color = Slate900))
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Filled.Close, contentDescription = "Close cart", tint = Slate600)
                }
            }
            HorizontalDivider(color = Slate200)
            Spacer(Modifier.height(14.dp))

            if (cart.isEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(
                        Icons.Filled.ShoppingCart,
                        contentDescription = null,
                        tint = Slate400,
                        modifier = Modifier.size(56.dp)
                    )
                    Spacer(Modifier.height(12.dp))
                    Text("Your cart is empty", style = MaterialTheme.typography.titleLarge.copy(color = Slate900))
                    Spacer(Modifier.height(4.dp))
                    Text("Add some products to get started", style = MaterialTheme.typography.bodyMedium.copy(color = Slate600))
                    Spacer(Modifier.height(18.dp))
                    Button(
                        onClick = onDismiss,
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = BrandBlue)
                    ) {
                        Text("Continue Shopping")
                    }
                }
            } else {
                Column(
                    modifier = Modifier
                        .heightIn(max = 320.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    cart.forEach { item ->
                        Surface(
                            color = Slate50,
                            shape = RoundedCornerShape(16.dp),
                            border = BorderStroke(1.dp, Slate200),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Image(
                                        painter = painterResource(id = item.product.drawableRes()),
                                        contentDescription = item.product.name,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .size(64.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                    )
                                    Spacer(Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = item.product.name,
                                            style = MaterialTheme.typography.titleSmall.copy(color = Slate900),
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Spacer(Modifier.height(4.dp))
                                        Text(
                                            text = formatInr(item.product.price),
                                            style = MaterialTheme.typography.titleSmall.copy(color = BrandBlue, fontWeight = FontWeight.Bold)
                                        )
                                    }
                                    IconButton(onClick = { onRemoveItem(item.product.id) }) {
                                        Icon(Icons.Filled.DeleteOutline, contentDescription = "Remove item", tint = DangerRed)
                                    }
                                }
                                Spacer(Modifier.height(10.dp))
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Surface(
                                        onClick = { onUpdateQuantity(item.product.id, item.quantity - 1) },
                                        shape = RoundedCornerShape(8.dp),
                                        color = SurfaceWhite,
                                        border = BorderStroke(1.dp, Slate300),
                                        modifier = Modifier.size(34.dp)
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(Icons.Filled.Remove, contentDescription = "Decrease quantity", modifier = Modifier.size(16.dp))
                                        }
                                    }
                                    Text(
                                        text = item.quantity.toString(),
                                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
                                    )
                                    Surface(
                                        onClick = { onUpdateQuantity(item.product.id, item.quantity + 1) },
                                        shape = RoundedCornerShape(8.dp),
                                        color = SurfaceWhite,
                                        border = BorderStroke(1.dp, Slate300),
                                        modifier = Modifier.size(34.dp)
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(Icons.Filled.Add, contentDescription = "Increase quantity", modifier = Modifier.size(16.dp))
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                Spacer(Modifier.height(16.dp))
                HorizontalDivider(color = Slate200)
                Spacer(Modifier.height(12.dp))

                SummaryRow("Subtotal", formatInr(subtotal))
                Spacer(Modifier.height(4.dp))
                SummaryRow("Shipping", if (shipping == 0.0) "FREE" else formatInr(shipping))
                Spacer(Modifier.height(8.dp))
                HorizontalDivider(color = Slate300)
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Total", style = MaterialTheme.typography.titleLarge.copy(color = Slate900))
                    Text(formatInr(total), style = MaterialTheme.typography.titleLarge.copy(color = Slate900))
                }

                Spacer(Modifier.height(16.dp))
                Button(
                    onClick = onProceedToCheckout,
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = BrandBlue),
                    contentPadding = PaddingValues(vertical = 15.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("proceed_to_checkout_button")
                ) {
                    Text("Proceed to Checkout", style = MaterialTheme.typography.titleMedium.copy(color = SurfaceWhite))
                }

                if (subtotal > 0 && subtotal < 10000.0) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "Add ${formatInr(10000.0 - subtotal)} more for FREE shipping",
                        style = MaterialTheme.typography.bodySmall.copy(color = Slate600),
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
    }
}

@Composable
private fun SummaryRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium.copy(color = Slate600))
        Text(value, style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold, color = Slate900))
    }
}

@Composable
fun CheckoutScreen(
    user: UserProfile?,
    defaultAddress: SavedAddress?,
    cart: List<CartItem>,
    subtotal: Double,
    shipping: Double,
    total: Double,
    onBackToCart: () -> Unit,
    onPlaceOrder: (OrderCustomerInfo, String) -> Unit
) {
    var step by remember { mutableIntStateOf(1) }
    val nameParts = remember(user) { (user?.name ?: "").trim().split(" ") }

    var firstName by remember { mutableStateOf(defaultAddress?.firstName?.ifBlank { null } ?: nameParts.firstOrNull().orEmpty()) }
    var lastName by remember { mutableStateOf(defaultAddress?.lastName?.ifBlank { null } ?: nameParts.drop(1).joinToString(" ")) }
    var email by remember { mutableStateOf(user?.email.orEmpty()) }
    var phone by remember { mutableStateOf(defaultAddress?.phone?.ifBlank { null } ?: user?.phone.orEmpty()) }

    var address by remember { mutableStateOf(defaultAddress?.street.orEmpty()) }
    var city by remember { mutableStateOf(defaultAddress?.city.orEmpty()) }
    var state by remember { mutableStateOf(defaultAddress?.state ?: "Gujarat") }
    var pincode by remember { mutableStateOf(defaultAddress?.pincode.orEmpty()) }
    var paymentMethod by remember { mutableStateOf("cod") }
    var errorMsg by remember { mutableStateOf("") }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .cyberGridBackground()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 20.dp)
            .testTag("checkout_screen")
    ) {
        // 3-Step Indicator
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            CheckoutStepPill(number = 1, label = "Contact", active = step >= 1)
            Box(Modifier.width(24.dp).height(2.dp).background(if (step >= 2) BrandBlue else Slate300))
            CheckoutStepPill(number = 2, label = "Shipping", active = step >= 2)
            Box(Modifier.width(24.dp).height(2.dp).background(if (step >= 3) BrandBlue else Slate300))
            CheckoutStepPill(number = 3, label = "Payment", active = step >= 3)
        }

        Spacer(Modifier.height(20.dp))

        Card(
            shape = RoundedCornerShape(22.dp),
            colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
            elevation = CardDefaults.cardElevation(defaultElevation = 3.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                TextButton(
                    onClick = onBackToCart,
                    contentPadding = PaddingValues(0.dp)
                ) {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = null, tint = BrandBlue)
                    Text("Back to Cart", color = BrandBlue, fontWeight = FontWeight.SemiBold)
                }

                when (step) {
                    1 -> {
                        Text("Contact Information", style = MaterialTheme.typography.headlineSmall.copy(color = Slate900))
                        OutlinedTextField(value = firstName, onValueChange = { firstName = it }, label = { Text("First Name *") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(value = lastName, onValueChange = { lastName = it }, label = { Text("Last Name *") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(value = email, onValueChange = { email = it }, label = { Text("Email *") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email), singleLine = true, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(value = phone, onValueChange = { phone = it }, label = { Text("Phone *") }, placeholder = { Text("+91 9426218263") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone), singleLine = true, modifier = Modifier.fillMaxWidth())
                    }
                    2 -> {
                        Text("Shipping Address", style = MaterialTheme.typography.headlineSmall.copy(color = Slate900))
                        OutlinedTextField(value = address, onValueChange = { address = it }, label = { Text("Street Address *") }, minLines = 3, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(value = city, onValueChange = { city = it }, label = { Text("City *") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(value = state, onValueChange = { state = it }, label = { Text("State *") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(value = pincode, onValueChange = { pincode = it }, label = { Text("PIN Code *") }, placeholder = { Text("363002") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true, modifier = Modifier.fillMaxWidth())
                    }
                    3 -> {
                        Text("Payment Method", style = MaterialTheme.typography.headlineSmall.copy(color = Slate900))
                        PaymentOptionCard(
                            title = "Cash on Delivery",
                            subtitle = "Pay when you receive your order",
                            selected = paymentMethod == "cod",
                            onClick = { paymentMethod = "cod" }
                        )
                        PaymentOptionCard(
                            title = "Online Payment",
                            subtitle = "UPI, Cards, Net Banking",
                            selected = paymentMethod == "online",
                            onClick = { paymentMethod = "online" }
                        )
                        Surface(
                            color = SuccessSoft,
                            border = BorderStroke(1.dp, SuccessBorder),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text("Order Summary", style = MaterialTheme.typography.titleSmall.copy(color = SuccessText))
                                Text("Name: $firstName $lastName", style = MaterialTheme.typography.bodySmall.copy(color = SuccessText))
                                Text("Email: $email", style = MaterialTheme.typography.bodySmall.copy(color = SuccessText))
                                Text("Phone: $phone", style = MaterialTheme.typography.bodySmall.copy(color = SuccessText))
                                Text("Address: $address, $city, $state - $pincode", style = MaterialTheme.typography.bodySmall.copy(color = SuccessText))
                                Text("Payment: ${if (paymentMethod == "cod") "Cash on Delivery" else "Online Payment"}", style = MaterialTheme.typography.bodySmall.copy(color = SuccessText))
                            }
                        }
                    }
                }

                if (errorMsg.isNotEmpty()) {
                    Text(errorMsg, color = DangerRed, style = MaterialTheme.typography.bodySmall)
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (step > 1) {
                        OutlinedButton(
                            onClick = { step -= 1; errorMsg = "" },
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = PaddingValues(vertical = 14.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Previous")
                        }
                    }
                    Button(
                        onClick = {
                            when (step) {
                                1 -> {
                                    if (firstName.isBlank() || email.isBlank() || phone.isBlank()) {
                                        errorMsg = "Please complete required contact details."
                                    } else {
                                        errorMsg = ""
                                        step = 2
                                    }
                                }
                                2 -> {
                                    if (address.isBlank() || city.isBlank() || state.isBlank() || pincode.isBlank()) {
                                        errorMsg = "Please complete all shipping address fields."
                                    } else {
                                        errorMsg = ""
                                        step = 3
                                    }
                                }
                                3 -> {
                                    onPlaceOrder(
                                        OrderCustomerInfo(
                                            firstName = firstName.trim(),
                                            lastName = lastName.trim(),
                                            email = email.trim(),
                                            phone = phone.trim(),
                                            address = address.trim(),
                                            city = city.trim(),
                                            state = state.trim(),
                                            pincode = pincode.trim()
                                        ),
                                        paymentMethod
                                    )
                                }
                            }
                        },
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = BrandBlue),
                        contentPadding = PaddingValues(vertical = 14.dp),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("checkout_next_button")
                    ) {
                        Text(if (step == 3) "Place Order" else "Continue")
                    }
                }
            }
        }

        Spacer(Modifier.height(16.dp))

        // Order Summary Card
        Card(
            shape = RoundedCornerShape(22.dp),
            colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
            elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(20.dp)) {
                Text("Order Summary", style = MaterialTheme.typography.titleLarge.copy(color = Slate900))
                Spacer(Modifier.height(12.dp))
                cart.forEach { item ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Image(
                            painter = painterResource(id = item.product.drawableRes()),
                            contentDescription = item.product.name,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.size(52.dp).clip(RoundedCornerShape(8.dp))
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(item.product.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("Qty: ${item.quantity}", style = MaterialTheme.typography.bodySmall.copy(color = Slate500))
                        }
                        Text(
                            formatInr(item.product.price * item.quantity),
                            style = MaterialTheme.typography.titleSmall.copy(color = BrandBlue, fontWeight = FontWeight.Bold)
                        )
                    }
                }
                HorizontalDivider(color = Slate200, modifier = Modifier.padding(vertical = 12.dp))
                SummaryRow("Subtotal", formatInr(subtotal))
                Spacer(Modifier.height(4.dp))
                SummaryRow("Shipping", if (shipping == 0.0) "FREE" else formatInr(shipping))
                HorizontalDivider(color = Slate300, modifier = Modifier.padding(vertical = 10.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Total", style = MaterialTheme.typography.titleLarge.copy(color = Slate900))
                    Text(formatInr(total), style = MaterialTheme.typography.titleLarge.copy(color = Slate900))
                }
            }
        }
        Spacer(Modifier.height(80.dp))
    }
}

@Composable
private fun CheckoutStepPill(number: Int, label: String, active: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .size(32.dp)
                .clip(CircleShape)
                .background(if (active) BrandBlue else Slate200),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = number.toString(),
                color = if (active) SurfaceWhite else Slate600,
                fontWeight = FontWeight.Bold,
                fontSize = 14.sp
            )
        }
        Spacer(Modifier.width(6.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium.copy(color = if (active) BrandBlue else Slate500)
        )
    }
}

@Composable
private fun PaymentOptionCard(
    title: String,
    subtitle: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        color = if (selected) BrandSoft else SurfaceWhite,
        border = BorderStroke(if (selected) 2.dp else 1.dp, if (selected) BrandBlue else Slate300),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(12.dp)
        ) {
            RadioButton(
                selected = selected,
                onClick = onClick,
                colors = RadioButtonDefaults.colors(selectedColor = BrandBlue)
            )
            Column {
                Text(title, style = MaterialTheme.typography.titleSmall.copy(color = Slate900))
                Text(subtitle, style = MaterialTheme.typography.bodySmall.copy(color = Slate600))
            }
        }
    }
}

@Composable
fun OrderConfirmationScreen(
    order: OrderRecord?,
    onContinueShopping: () -> Unit,
    onTrackOrder: (String) -> Unit,
    onViewInvoice: (OrderRecord) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .cyberGridBackground()
            .verticalScroll(rememberScrollState())
            .padding(20.dp)
            .testTag("order_confirmation_screen")
    ) {
        if (order == null) {
            Card(
                shape = RoundedCornerShape(22.dp),
                colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(28.dp).fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text("No order found", style = MaterialTheme.typography.headlineSmall)
                    Spacer(Modifier.height(12.dp))
                    Button(onClick = onContinueShopping, colors = ButtonDefaults.buttonColors(containerColor = BrandBlue)) {
                        Text("Continue Shopping")
                    }
                }
            }
            return
        }

        Card(
            shape = RoundedCornerShape(24.dp),
            colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
            elevation = CardDefaults.cardElevation(defaultElevation = 4.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    modifier = Modifier
                        .size(72.dp)
                        .clip(CircleShape)
                        .background(SuccessSoft),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = SuccessEmerald, modifier = Modifier.size(44.dp))
                }
                Spacer(Modifier.height(16.dp))
                Text(
                    "Order Placed Successfully!",
                    style = MaterialTheme.typography.headlineMedium.copy(color = Slate900),
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    "Thank you for your purchase. Your order has been confirmed.",
                    style = MaterialTheme.typography.bodyMedium.copy(color = Slate600),
                    textAlign = TextAlign.Center
                )

                Spacer(Modifier.height(20.dp))
                Surface(
                    color = BrandSoft,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text("Order Number", style = MaterialTheme.typography.labelMedium.copy(color = Slate600))
                        Text(order.orderNumber, style = MaterialTheme.typography.headlineSmall.copy(color = BrandBlue))
                        Spacer(Modifier.height(8.dp))
                        Text("Order Date", style = MaterialTheme.typography.labelMedium.copy(color = Slate600))
                        Text(formatDisplayDate(order.createdAt), style = MaterialTheme.typography.titleSmall.copy(color = Slate900))
                    }
                }

                Spacer(Modifier.height(20.dp))
                Column(modifier = Modifier.fillMaxWidth()) {
                    Text("Order Details", style = MaterialTheme.typography.titleMedium.copy(color = Slate900))
                    Spacer(Modifier.height(10.dp))
                    order.items.forEach { item ->
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("${item.name} × ${item.quantity}", style = MaterialTheme.typography.bodyMedium.copy(color = Slate700), modifier = Modifier.weight(1f))
                            Text(formatInr(item.price * item.quantity), style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold))
                        }
                    }
                    HorizontalDivider(color = Slate200, modifier = Modifier.padding(vertical = 10.dp))
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Total", style = MaterialTheme.typography.titleLarge)
                        Text(formatInr(order.total), style = MaterialTheme.typography.titleLarge.copy(color = BrandBlue))
                    }
                }

                Spacer(Modifier.height(18.dp))
                HorizontalDivider(color = Slate200)
                Spacer(Modifier.height(14.dp))
                Column(modifier = Modifier.fillMaxWidth()) {
                    Text("Shipping Information", style = MaterialTheme.typography.titleMedium.copy(color = Slate900))
                    Spacer(Modifier.height(6.dp))
                    Text("${order.customer.firstName} ${order.customer.lastName}", style = MaterialTheme.typography.titleSmall)
                    Text(order.customer.email, style = MaterialTheme.typography.bodySmall.copy(color = Slate600))
                    Text(order.customer.phone, style = MaterialTheme.typography.bodySmall.copy(color = Slate600))
                    Text("${order.customer.address}, ${order.customer.city}, ${order.customer.state} - ${order.customer.pincode}", style = MaterialTheme.typography.bodySmall.copy(color = Slate600))
                }

                Spacer(Modifier.height(22.dp))
                Button(
                    onClick = onContinueShopping,
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = BrandBlue),
                    contentPadding = PaddingValues(vertical = 14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Continue Shopping")
                }
                Spacer(Modifier.height(10.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(
                        onClick = { onTrackOrder(order.orderNumber) },
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.outlinedButtonColors(containerColor = BrandSoft, contentColor = BrandBlue),
                        border = BorderStroke(1.dp, BrandBlue100),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Track Order")
                    }
                    OutlinedButton(
                        onClick = { onViewInvoice(order) },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("View Invoice")
                    }
                }
            }
        }
        Spacer(Modifier.height(80.dp))
    }
}

@Composable
fun TaxInvoiceDialog(
    order: OrderRecord,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Card(
            shape = RoundedCornerShape(22.dp),
            colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
            modifier = Modifier
                .fillMaxWidth(0.95f)
                .heightIn(max = 740.dp)
                .testTag("tax_invoice_dialog")
        ) {
            Column {
                // Dark top bar matching invoice-controls
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Slate900)
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.Description, contentDescription = null, tint = SurfaceWhite, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Invoice Preview", style = MaterialTheme.typography.titleSmall.copy(color = SurfaceWhite))
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        IconButton(onClick = {
                            val summary = buildString {
                                appendLine("M B Infoware — TAX INVOICE")
                                appendLine("Invoice No: ${order.invoiceNumber}")
                                appendLine("Order No: ${order.orderNumber}")
                                appendLine("Date: ${formatDisplayDate(order.createdAt)}")
                                appendLine("Bill To: ${order.customer.firstName} ${order.customer.lastName}")
                                appendLine("Items:")
                                order.items.forEach {
                                    appendLine("- ${it.name} x${it.quantity} = ${formatInr(it.price * it.quantity)}")
                                }
                                appendLine("Grand Total: ${formatInr(order.total)}")
                                appendLine("Contact: ${BusinessInfo.PHONE} | ${BusinessInfo.EMAIL}")
                            }
                            val share = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_SUBJECT, "Invoice ${order.invoiceNumber} - M B Infoware")
                                putExtra(Intent.EXTRA_TEXT, summary)
                            }
                            context.startActivity(Intent.createChooser(share, "Share Invoice"))
                        }) {
                            Icon(Icons.Filled.Share, contentDescription = "Share Invoice", tint = SurfaceWhite)
                        }
                        IconButton(onClick = onDismiss) {
                            Icon(Icons.Filled.Close, contentDescription = "Close Invoice", tint = SurfaceWhite)
                        }
                    }
                }

                Column(
                    modifier = Modifier
                        .verticalScroll(rememberScrollState())
                        .padding(20.dp)
                ) {
                    // Header
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Top
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(BrandBlue),
                                contentAlignment = Alignment.Center
                            ) {
                                Text("MB", color = SurfaceWhite, fontFamily = OutfitFontFamily, fontWeight = FontWeight.ExtraBold)
                            }
                            Spacer(Modifier.width(10.dp))
                            Column {
                                Text(BusinessInfo.NAME, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold))
                                Text(BusinessInfo.TAGLINE, style = MaterialTheme.typography.labelSmall.copy(color = Slate500))
                            }
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text("TAX INVOICE", style = MaterialTheme.typography.titleMedium.copy(color = BrandBlue, fontWeight = FontWeight.ExtraBold))
                            Text("Invoice: ${order.invoiceNumber}", style = MaterialTheme.typography.labelSmall.copy(color = Slate600))
                            Text("Date: ${formatDisplayDate(order.createdAt)}", style = MaterialTheme.typography.labelSmall.copy(color = Slate600))
                            Text("Order: ${order.orderNumber}", style = MaterialTheme.typography.labelSmall.copy(color = Slate600))
                        }
                    }

                    HorizontalDivider(color = Slate200, modifier = Modifier.padding(vertical = 14.dp))

                    // From & Bill To
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("FROM", style = MaterialTheme.typography.labelSmall.copy(color = BrandBlue, fontWeight = FontWeight.Bold))
                            Text(BusinessInfo.NAME, style = MaterialTheme.typography.titleSmall)
                            Text(BusinessInfo.LOCATION, style = MaterialTheme.typography.bodySmall.copy(color = Slate600))
                            Text("GSTIN: ${BusinessInfo.GSTIN}", style = MaterialTheme.typography.labelSmall.copy(color = Slate700))
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text("BILL TO", style = MaterialTheme.typography.labelSmall.copy(color = BrandBlue, fontWeight = FontWeight.Bold))
                            Text("${order.customer.firstName} ${order.customer.lastName}", style = MaterialTheme.typography.titleSmall)
                            Text(order.customer.address, style = MaterialTheme.typography.bodySmall.copy(color = Slate600))
                            Text("${order.customer.city}, ${order.customer.state} - ${order.customer.pincode}", style = MaterialTheme.typography.bodySmall.copy(color = Slate600))
                            Text(order.customer.phone, style = MaterialTheme.typography.bodySmall.copy(color = Slate600))
                        }
                    }

                    Spacer(Modifier.height(16.dp))

                    // Items Table
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, Slate200),
                        color = Slate50,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(Slate100)
                                    .padding(horizontal = 12.dp, vertical = 10.dp)
                            ) {
                                Text("Item", style = MaterialTheme.typography.labelMedium, modifier = Modifier.weight(1.7f))
                                Text("Qty", style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.Center, modifier = Modifier.weight(0.5f))
                                Text("Amount", style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.End, modifier = Modifier.weight(1f))
                            }
                            order.items.forEachIndexed { idx, item ->
                                if (idx > 0) HorizontalDivider(color = Slate200)
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1.7f)) {
                                        Text(item.name, style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold, color = Slate900))
                                        Text("${item.brand} • ${formatInr(item.price)}", style = MaterialTheme.typography.labelSmall.copy(color = Slate500))
                                    }
                                    Text(item.quantity.toString(), style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center, modifier = Modifier.weight(0.5f))
                                    Text(formatInr(item.price * item.quantity), style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Bold), textAlign = TextAlign.End, modifier = Modifier.weight(1f))
                                }
                            }
                        }
                    }

                    Spacer(Modifier.height(14.dp))
                    SummaryRow("Subtotal", formatInr(order.subtotal))
                    Spacer(Modifier.height(4.dp))
                    SummaryRow("Shipping", if (order.shipping == 0.0) "FREE" else formatInr(order.shipping))
                    HorizontalDivider(color = Slate300, modifier = Modifier.padding(vertical = 8.dp))
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Grand Total", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold))
                        Text(formatInr(order.total), style = MaterialTheme.typography.titleMedium.copy(color = BrandBlue, fontWeight = FontWeight.ExtraBold))
                    }

                    Spacer(Modifier.height(14.dp))
                    Surface(
                        color = BrandSoft,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(12.dp)
                        ) {
                            Icon(Icons.Filled.CreditCard, contentDescription = null, tint = BrandBlue, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(
                                "Payment Method: ${if (order.paymentMethod == "cod") "Cash on Delivery" else "Online Payment"}",
                                style = MaterialTheme.typography.labelMedium.copy(color = Slate900)
                            )
                        }
                    }

                    Spacer(Modifier.height(16.dp))
                    Text(
                        "Thank you for your purchase!",
                        style = MaterialTheme.typography.titleSmall.copy(color = BrandBlue),
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "This is a computer-generated invoice and does not require a signature.",
                        style = MaterialTheme.typography.labelSmall.copy(color = Slate500),
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
    }
}
