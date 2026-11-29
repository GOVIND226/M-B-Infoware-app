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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.mbinfoware.app.data.model.AppPage
import com.mbinfoware.app.data.model.BusinessInfo
import com.mbinfoware.app.data.model.InputValidators
import com.mbinfoware.app.data.model.Product
import com.mbinfoware.app.data.model.SavedAddress
import com.mbinfoware.app.ui.components.BlinkitProductCard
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
import com.mbinfoware.app.ui.theme.InkMuted
import com.mbinfoware.app.ui.theme.InkPrimary
import com.mbinfoware.app.ui.theme.InkSecondary
import com.mbinfoware.app.ui.theme.SurfaceWhite
import com.mbinfoware.app.ui.viewmodel.StoreUiState

@Composable
fun AccountScreen(
    state: StoreUiState,
    onNavigate: (AppPage) -> Unit,
    onSaveProfile: (name: String, phone: String) -> Unit,
    onAddAddress: (label: String, recipient: String, phone: String, street: String, city: String, pincode: String) -> Unit,
    onUpdateAddress: (addressId: String, label: String, recipient: String, phone: String, street: String, city: String, pincode: String, setAsDefault: Boolean) -> Unit,
    onSelectDefaultAddress: (String) -> Unit,
    onDeleteAddress: (String) -> Unit,
    onOpenProduct: (Product) -> Unit,
    onIncrementCart: (Product) -> Unit,
    onDecrementCart: (String) -> Unit,
    onToggleWishlist: (String) -> Unit,
    onSignOut: () -> Unit,
    wishlistEnabled: Boolean = true
) {
    val profile = state.userProfile
    var selectedTab by remember { mutableIntStateOf(0) }
    val tabs = remember(wishlistEnabled) {
        if (wishlistEnabled) listOf("My Info", "Addresses", "Saved") else listOf("My Info", "Addresses")
    }
    LaunchedEffect(wishlistEnabled, tabs.size) {
        if (selectedTab >= tabs.size) {
            selectedTab = 0
        }
    }
    var editingAddress by remember { mutableStateOf<SavedAddress?>(null) }

    var editName by remember(profile?.name) { mutableStateOf(profile?.name.orEmpty()) }
    var editPhone by remember(profile?.phone) { mutableStateOf(profile?.phone.orEmpty()) }

    var addrLabel by remember { mutableStateOf("Home") }
    var addrRecipient by remember(profile?.name) { mutableStateOf(profile?.name.orEmpty()) }
    var addrPhone by remember(profile?.phone) { mutableStateOf(profile?.phone.orEmpty()) }
    var addrStreet by remember { mutableStateOf("") }
    var addrCity by remember { mutableStateOf(BusinessInfo.CITY) }
    var addrPin by remember { mutableStateOf(BusinessInfo.PINCODE) }

    val wishlistedProducts = remember(state.products, state.wishlistIds) {
        state.products.filter { it.id in state.wishlistIds }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(CanvasBg),
        contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 16.dp, bottom = if (state.cartCount > 0) 114.dp else 32.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Clean User Header Card
        item {
            Card(
                shape = RoundedCornerShape(22.dp),
                colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
                border = BorderStroke(1.dp, BorderHairline),
                elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(20.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Surface(
                            shape = CircleShape,
                            color = BrandBlueSoft,
                            border = BorderStroke(1.dp, BrandBlueBorder),
                            modifier = Modifier.size(52.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    text = (profile?.name?.firstOrNull()?.uppercaseChar() ?: 'M').toString(),
                                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.ExtraBold),
                                    color = BrandBlue
                                )
                            }
                        }
                        Spacer(modifier = Modifier.width(14.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = profile?.name ?: "MB Customer",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                color = InkPrimary
                            )
                            Text(
                                text = profile?.email ?: "",
                                style = MaterialTheme.typography.bodySmall,
                                color = InkSecondary
                            )
                        }
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = ActionGreenSoft,
                            border = BorderStroke(1.dp, ActionGreenBorder)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.CheckCircle,
                                    contentDescription = null,
                                    tint = ActionGreen,
                                    modifier = Modifier.size(15.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = "Signed In",
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                    color = ActionGreen
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(16.dp))
                    Button(
                        onClick = { onNavigate(AppPage.PROFILE_EDIT) },
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = BrandBlue, contentColor = Color.White),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("account_manage_profile_button")
                    ) {
                        Icon(Icons.Filled.Edit, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Manage Profile & Delivery Address", fontWeight = FontWeight.Bold)
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    OutlinedButton(
                        onClick = { onNavigate(AppPage.SECURITY) },
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, BrandBlueBorder),
                        colors = ButtonDefaults.outlinedButtonColors(containerColor = BrandBlueSoft, contentColor = BrandBlue),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("account_security_center_button")
                    ) {
                        Icon(Icons.Filled.Lock, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Privacy & Login Activity", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        // Easy 3-Pill Segment Switcher
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                tabs.forEachIndexed { idx, label ->
                    val selected = selectedTab == idx
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = if (selected) BrandBlue else SurfaceWhite,
                        border = BorderStroke(1.dp, if (selected) BrandBlue else BorderHairline),
                        modifier = Modifier
                            .weight(1f)
                            .height(44.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .clickable { selectedTab = idx }
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                color = if (selected) Color.White else InkPrimary
                            )
                        }
                    }
                }
            }
        }

        when (selectedTab) {
            0 -> {
                item {
                    Card(
                        shape = RoundedCornerShape(20.dp),
                        colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
                        border = BorderStroke(1.dp, BorderHairline),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text("Your Details", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), color = InkPrimary)
                            OutlinedTextField(value = editName, onValueChange = { editName = it }, label = { Text("Full Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                            OutlinedTextField(value = editPhone, onValueChange = { editPhone = it }, label = { Text("Phone Number") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                            Button(
                                onClick = { onSaveProfile(editName, editPhone) },
                                enabled = !state.isBusy && editName.trim().length in 1..120 && InputValidators.isValidOptionalPhone(editPhone),
                                shape = RoundedCornerShape(14.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = BrandBlue, contentColor = Color.White),
                                modifier = Modifier.fillMaxWidth().height(50.dp).testTag("account_save_profile_button")
                            ) {
                                Text("Save Changes", fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }

                item {
                    Card(
                        shape = RoundedCornerShape(20.dp),
                        colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
                        border = BorderStroke(1.dp, BorderHairline),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column {
                            AccountNavRow("About M B Infoware") { onNavigate(AppPage.ABOUT) }
                            HorizontalDivider(color = BorderHairline)
                            AccountNavRow("Contact Our Store") { onNavigate(AppPage.CONTACT) }
                            HorizontalDivider(color = BorderHairline)
                            AccountNavRow("Help & Common Questions") { onNavigate(AppPage.FAQ) }
                        }
                    }
                }

                item {
                    OutlinedButton(
                        onClick = onSignOut,
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, DangerBorder),
                        modifier = Modifier.fillMaxWidth().height(50.dp).testTag("account_sign_out_button")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ExitToApp, contentDescription = null, tint = DangerRed, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Sign Out", color = DangerRed, fontWeight = FontWeight.Bold)
                    }
                }
            }

            1 -> {
                items(state.addresses, key = { it.id }) { addr ->
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = if (addr.defaultAddress) BrandBlueSoft else SurfaceWhite,
                        border = BorderStroke(1.dp, if (addr.defaultAddress) BrandBlue else BorderHairline),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .clickable { onSelectDefaultAddress(addr.id) }
                    ) {
                        Row(modifier = Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = if (addr.defaultAddress) Icons.Filled.CheckCircle else Icons.Filled.LocationOn,
                                contentDescription = null,
                                tint = if (addr.defaultAddress) BrandBlue else InkMuted
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text("${addr.label} • ${addr.recipientName}", fontWeight = FontWeight.Bold, color = InkPrimary)
                                Text("${addr.street}, ${addr.city} - ${addr.pincode}", style = MaterialTheme.typography.bodySmall, color = InkSecondary)
                                Text(addr.phone, style = MaterialTheme.typography.labelSmall, color = InkMuted)
                            }
                            IconButton(onClick = { editingAddress = addr }) {
                                Icon(Icons.Filled.Edit, contentDescription = "Edit address", tint = BrandBlue)
                            }
                            IconButton(onClick = { onDeleteAddress(addr.id) }) {
                                Icon(Icons.Filled.DeleteOutline, contentDescription = "Delete address", tint = DangerRed)
                            }
                        }
                    }
                }

                item {
                    Card(
                        shape = RoundedCornerShape(20.dp),
                        colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
                        border = BorderStroke(1.dp, BorderHairline),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text("Add a New Address", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), color = InkPrimary)
                            OutlinedTextField(value = addrLabel, onValueChange = { addrLabel = it }, label = { Text("Address Name (Home / Office)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                            OutlinedTextField(value = addrRecipient, onValueChange = { addrRecipient = it }, label = { Text("Receiver Name *") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                            OutlinedTextField(value = addrPhone, onValueChange = { addrPhone = it }, label = { Text("Phone Number *") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                            OutlinedTextField(value = addrStreet, onValueChange = { addrStreet = it }, label = { Text("House / Shop / Street *") }, modifier = Modifier.fillMaxWidth())
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                OutlinedTextField(value = addrCity, onValueChange = { addrCity = it }, label = { Text("City *") }, singleLine = true, modifier = Modifier.weight(1f))
                                OutlinedTextField(value = addrPin, onValueChange = { addrPin = it }, label = { Text("Pincode *") }, singleLine = true, modifier = Modifier.weight(1f))
                            }
                            Button(
                                onClick = {
                                    onAddAddress(addrLabel, addrRecipient, addrPhone, addrStreet, addrCity, addrPin)
                                    addrStreet = ""
                                },
                                enabled = !state.isBusy && InputValidators.isValidAddressInput(addrRecipient, addrPhone, addrStreet, addrCity, addrPin),
                                shape = RoundedCornerShape(14.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = BrandBlue, contentColor = Color.White),
                                modifier = Modifier.fillMaxWidth().height(50.dp).testTag("account_save_address_button")
                            ) {
                                Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Save Address", fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }

            else -> {
                if (wishlistedProducts.isEmpty()) {
                    item {
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = SurfaceWhite,
                            border = BorderStroke(1.dp, BorderHairline),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "You haven't saved any items yet. Tap the heart icon on any product to save it here.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = InkSecondary,
                                modifier = Modifier.padding(20.dp)
                            )
                        }
                    }
                } else {
                    items(wishlistedProducts.chunked(2)) { pair ->
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
                            pair.forEach { product ->
                                BlinkitProductCard(
                                    product = product,
                                    quantityInCart = state.cartQuantityFor(product.id),
                                    isWishlisted = true,
                                    onOpenDetail = { onOpenProduct(product) },
                                    onIncrement = { onIncrementCart(product) },
                                    onDecrement = { onDecrementCart(product.id) },
                                    onToggleWishlist = { onToggleWishlist(product.id) },
                                    wishlistEnabled = wishlistEnabled,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            if (pair.size == 1) Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
        }
    }

    editingAddress?.let { target ->
        AddressEditorBottomSheet(
            initialAddress = target,
            defaultRecipientName = profile?.name.orEmpty(),
            defaultProfilePhone = profile?.phone.orEmpty(),
            isFirstAddress = state.addresses.size <= 1,
            isBusy = state.isBusy,
            onDismiss = { editingAddress = null },
            onSave = { label, recipient, phone, street, city, pincode, setDefault ->
                onUpdateAddress(target.id, label, recipient, phone, street, city, pincode, setDefault)
                editingAddress = null
            }
        )
    }
}

@Composable
private fun AccountNavRow(label: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() }
            .padding(horizontal = 18.dp, vertical = 16.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium), color = InkPrimary)
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = InkMuted, modifier = Modifier.size(20.dp))
    }
}
