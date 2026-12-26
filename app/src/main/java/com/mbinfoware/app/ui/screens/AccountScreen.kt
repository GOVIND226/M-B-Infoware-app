package com.mbinfoware.app.ui.screens

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.Login
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Vibration
import androidx.compose.material3.Switch
import androidx.compose.runtime.rememberCoroutineScope
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mbinfoware.app.core.haptics.HapticIntensity
import com.mbinfoware.app.core.haptics.HapticPreferences
import com.mbinfoware.app.core.haptics.HapticSettings
import com.mbinfoware.app.core.haptics.LocalHapticEngine
import kotlinx.coroutines.launch
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.compose.ui.platform.LocalContext
import androidx.compose.material3.AlertDialog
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
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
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
import com.mbinfoware.app.ui.theme.DangerSoft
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
    onRequestSignIn: () -> Unit = {},
    onDeleteAccount: () -> Unit = {},
    wishlistEnabled: Boolean = true
) {
    val profile = state.userProfile
    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    val tabs = remember(wishlistEnabled) {
        if (wishlistEnabled) listOf("My Info", "Addresses", "Saved") else listOf("My Info", "Addresses")
    }
    LaunchedEffect(wishlistEnabled, tabs.size) {
        if (selectedTab >= tabs.size) {
            selectedTab = 0
        }
    }
    var editingAddress by remember { mutableStateOf<SavedAddress?>(null) }
    var pendingDeleteAddress by remember { mutableStateOf<SavedAddress?>(null) }
    var showSignOutConfirm by rememberSaveable { mutableStateOf(false) }
    var showDeleteAccountConfirm by rememberSaveable { mutableStateOf(false) }

    var editName by rememberSaveable(profile?.name) { mutableStateOf(profile?.name.orEmpty()) }
    var editPhone by rememberSaveable(profile?.phone) { mutableStateOf(profile?.phone.orEmpty()) }

    var addrLabel by rememberSaveable { mutableStateOf("Home") }
    var addrRecipient by rememberSaveable(profile?.name) { mutableStateOf(profile?.name.orEmpty()) }
    var addrPhone by rememberSaveable(profile?.phone) { mutableStateOf(profile?.phone.orEmpty()) }
    var addrStreet by rememberSaveable { mutableStateOf("") }
    var addrCity by rememberSaveable { mutableStateOf(BusinessInfo.CITY) }
    var addrPin by rememberSaveable { mutableStateOf(BusinessInfo.PINCODE) }

    val wishlistedProducts = remember(state.products, state.wishlistIds) {
        state.products.filter { it.id in state.wishlistIds }
    }

    Box(modifier = Modifier.fillMaxSize().background(CanvasBg), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            modifier = Modifier
                .widthIn(max = 680.dp)
                .fillMaxSize(),
            contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 16.dp, bottom = 84.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            if (state.isGuestMode) {
                item {
                    Card(
                        shape = RoundedCornerShape(22.dp),
                        colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
                        border = BorderStroke(1.dp, BorderHairline),
                        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(22.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Surface(
                                    shape = CircleShape,
                                    color = BrandBlueSoft,
                                    modifier = Modifier.size(52.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(Icons.Filled.Person, contentDescription = null, tint = BrandBlue, modifier = Modifier.size(26.dp))
                                    }
                                }
                                Spacer(modifier = Modifier.width(14.dp))
                                Column {
                                    Text("Browsing as Guest", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.ExtraBold), color = InkPrimary)
                                    Text("Sign in with Google to save addresses, place orders, and view bills.", style = MaterialTheme.typography.bodySmall, color = InkSecondary)
                                }
                            }
                            Button(
                                onClick = onRequestSignIn,
                                shape = RoundedCornerShape(14.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = BrandBlue, contentColor = Color.White),
                                modifier = Modifier.fillMaxWidth().height(50.dp).testTag("account_guest_sign_in_button")
                            ) {
                                Icon(Icons.AutoMirrored.Filled.Login, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Sign In with Google", fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }

                item {
                    HapticFeedbackPreferenceCard()
                }

                item {
                    StoreAndLegalLinksCard(onNavigate = onNavigate)
                }
            } else {
                // Authenticated Header Card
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
                                Text("Account & Data Privacy", fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }

                // 3-Pill Segment Switcher (`48dp` height + Tab semantics)
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        tabs.forEachIndexed { idx, label ->
                            val isSelected = selectedTab == idx
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = if (isSelected) BrandBlue else SurfaceWhite,
                                border = BorderStroke(1.dp, if (isSelected) BrandBlue else BorderHairline),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .semantics { selected = isSelected }
                                    .clickable(role = Role.Tab) { selectedTab = idx }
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
                                    OutlinedTextField(
                                        value = editName,
                                        onValueChange = { editName = it },
                                        label = { Text("Full Name") },
                                        singleLine = true,
                                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                    OutlinedTextField(
                                        value = editPhone,
                                        onValueChange = { editPhone = it },
                                        label = { Text("Phone Number") },
                                        singleLine = true,
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                    Button(
                                        onClick = { onSaveProfile(editName, editPhone) },
                                        enabled = !state.isBusy && editName.trim().length in 1..100 && InputValidators.isValidOptionalPhone(editPhone),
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
                            NotificationAlertsPreferenceCard()
                        }

                        item {
                            HapticFeedbackPreferenceCard()
                        }

                        item {
                            StoreAndLegalLinksCard(onNavigate = onNavigate)
                        }

                        item {
                            OutlinedButton(
                                onClick = { showSignOutConfirm = true },
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(1.dp, DangerBorder),
                                modifier = Modifier.fillMaxWidth().height(50.dp).testTag("account_sign_out_button")
                            ) {
                                Icon(Icons.AutoMirrored.Filled.ExitToApp, contentDescription = null, tint = DangerRed, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Sign Out", color = DangerRed, fontWeight = FontWeight.Bold)
                            }
                        }

                        item {
                            OutlinedButton(
                                onClick = { showDeleteAccountConfirm = true },
                                enabled = !state.isBusy,
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(1.dp, DangerBorder),
                                colors = ButtonDefaults.outlinedButtonColors(containerColor = DangerSoft, contentColor = DangerRed),
                                modifier = Modifier.fillMaxWidth().height(50.dp).testTag("account_delete_account_button")
                            ) {
                                Icon(Icons.Filled.DeleteForever, contentDescription = null, tint = DangerRed, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Delete Account & Personal Data", color = DangerRed, fontWeight = FontWeight.Bold)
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
                                    IconButton(onClick = { editingAddress = addr }, modifier = Modifier.size(48.dp)) {
                                        Icon(Icons.Filled.Edit, contentDescription = "Edit address", tint = BrandBlue)
                                    }
                                    IconButton(onClick = { pendingDeleteAddress = addr }, modifier = Modifier.size(48.dp)) {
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
                                    OutlinedTextField(value = addrRecipient, onValueChange = { addrRecipient = it }, label = { Text("Receiver Name *") }, singleLine = true, keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words), modifier = Modifier.fillMaxWidth())
                                    OutlinedTextField(value = addrPhone, onValueChange = { addrPhone = it }, label = { Text("Phone Number *") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone), modifier = Modifier.fillMaxWidth())
                                    OutlinedTextField(value = addrStreet, onValueChange = { addrStreet = it }, label = { Text("House / Shop / Street *") }, modifier = Modifier.fillMaxWidth())
                                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                        OutlinedTextField(value = addrCity, onValueChange = { addrCity = it }, label = { Text("City *") }, singleLine = true, modifier = Modifier.weight(1f))
                                        OutlinedTextField(value = addrPin, onValueChange = { addrPin = it }, label = { Text("Pincode *") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.weight(1f))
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
                            items(wishlistedProducts.chunked(2), key = { pair -> pair.joinToString("_") { it.id } }) { pair ->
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

    pendingDeleteAddress?.let { addr ->
        AlertDialog(
            onDismissRequest = { pendingDeleteAddress = null },
            containerColor = SurfaceWhite,
            title = { Text("Remove this address?", fontWeight = FontWeight.Bold, color = InkPrimary) },
            text = { Text("Delete \"${addr.label}\" (${addr.street}, ${addr.city}) from your saved addresses?", color = InkSecondary) },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteAddress(addr.id)
                        pendingDeleteAddress = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = DangerRed, contentColor = Color.White)
                ) {
                    Text("Delete", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteAddress = null }) {
                    Text("Cancel", color = InkSecondary)
                }
            }
        )
    }

    if (showSignOutConfirm) {
        AlertDialog(
            onDismissRequest = { showSignOutConfirm = false },
            containerColor = SurfaceWhite,
            title = { Text("Sign out of M B Infoware?", fontWeight = FontWeight.Bold, color = InkPrimary) },
            text = { Text("Your saved addresses, cart, and order history stay safely synced to your Google account for next time.", color = InkSecondary) },
            confirmButton = {
                Button(
                    onClick = {
                        showSignOutConfirm = false
                        onSignOut()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = DangerRed, contentColor = Color.White),
                    modifier = Modifier.testTag("confirm_sign_out_button")
                ) {
                    Text("Sign Out", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showSignOutConfirm = false }) {
                    Text("Stay Signed In", color = InkSecondary)
                }
            }
        )
    }

    if (showDeleteAccountConfirm) {
        DeleteAccountConfirmationDialog(
            isBusy = state.isBusy,
            onDismiss = { showDeleteAccountConfirm = false },
            onConfirmDelete = {
                showDeleteAccountConfirm = false
                onDeleteAccount()
            }
        )
    }
}

@Composable
private fun StoreAndLegalLinksCard(onNavigate: (AppPage) -> Unit) {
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
            HorizontalDivider(color = BorderHairline)
            AccountNavRow("Privacy Policy") { onNavigate(AppPage.PRIVACY_POLICY) }
            HorizontalDivider(color = BorderHairline)
            AccountNavRow("Terms of Service") { onNavigate(AppPage.TERMS) }
        }
    }
}

@Composable
internal fun DeleteAccountConfirmationDialog(
    isBusy: Boolean,
    onDismiss: () -> Unit,
    onConfirmDelete: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = SurfaceWhite,
        title = {
            Text(
                text = "Permanently Delete Account?",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.ExtraBold),
                color = DangerRed
            )
        },
        text = {
            Text(
                text = "This permanently deletes your M B Infoware profile, saved addresses, shopping cart, wishlist, and AI chat history. Completed tax invoice records required under Indian GST law are detached from your account. This cannot be undone.",
                style = MaterialTheme.typography.bodyMedium,
                color = InkSecondary
            )
        },
        confirmButton = {
            Button(
                onClick = onConfirmDelete,
                enabled = !isBusy,
                colors = ButtonDefaults.buttonColors(containerColor = DangerRed, contentColor = Color.White),
                modifier = Modifier.testTag("confirm_delete_account_button")
            ) {
                Text("Delete Account", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = InkSecondary, fontWeight = FontWeight.SemiBold)
            }
        }
    )
}

@Composable
private fun AccountNavRow(label: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button) { onClick() }
            .padding(horizontal = 18.dp, vertical = 16.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium), color = InkPrimary)
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = InkMuted, modifier = Modifier.size(20.dp))
    }
}

@Composable
private fun NotificationAlertsPreferenceCard() {
    val context = LocalContext.current
    var notificationsGranted by remember {
        mutableStateOf(
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.POST_NOTIFICATIONS
                ) == PackageManager.PERMISSION_GRANTED
            } else {
                NotificationManagerCompat.from(context).areNotificationsEnabled()
            }
        )
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        notificationsGranted = granted
    }

    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
        border = BorderStroke(1.dp, BorderHairline),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Filled.NotificationsActive,
                    contentDescription = null,
                    tint = if (notificationsGranted) ActionGreen else BrandBlue,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Order & Bulk Quote Alerts",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = InkPrimary
                )
            }
            Text(
                text = if (notificationsGranted) {
                    "Push alerts are active—you'll be notified as soon as your order ships or your bulk quote is priced."
                } else {
                    "Enable push notifications to get instant updates on order dispatch and bulk quotations."
                },
                style = MaterialTheme.typography.bodySmall,
                color = InkSecondary
            )
            if (!notificationsGranted) {
                Button(
                    onClick = {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        } else {
                            val settingsIntent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                                putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                            }
                            runCatching { context.startActivity(settingsIntent) }
                        }
                    },
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = BrandBlue, contentColor = Color.White),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("account_enable_notifications_button")
                ) {
                    Text("Enable Push Alerts", fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun HapticFeedbackPreferenceCard() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val hapticPrefs = remember(context) { HapticPreferences.getInstance(context) }
    val settings by hapticPrefs.settingsFlow.collectAsStateWithLifecycle(initialValue = HapticSettings())
    val hapticEngine = LocalHapticEngine.current

    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
        border = BorderStroke(1.dp, BorderHairline),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                    Icon(
                        imageVector = Icons.Filled.Vibration,
                        contentDescription = null,
                        tint = if (settings.enabled) BrandBlue else InkMuted,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Column {
                        Text(
                            text = "Touch Haptic Feedback",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = InkPrimary
                        )
                        Text(
                            text = "Subtle vibration feedback on taps, orders & alerts",
                            style = MaterialTheme.typography.bodySmall,
                            color = InkSecondary
                        )
                    }
                }
                Spacer(modifier = Modifier.width(8.dp))
                Switch(
                    checked = settings.enabled,
                    onCheckedChange = { enabled ->
                        scope.launch {
                            hapticPrefs.setEnabled(enabled)
                            if (enabled) hapticEngine.click()
                        }
                    },
                    modifier = Modifier.testTag("haptics_enabled_switch")
                )
            }

            if (settings.enabled) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    HapticIntensity.entries.forEach { level ->
                        val isSelected = settings.intensity == level
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = if (isSelected) BrandBlue else CanvasBg,
                            border = BorderStroke(1.dp, if (isSelected) BrandBlue else BorderHairline),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .semantics { selected = isSelected }
                                .clickable(role = Role.RadioButton) {
                                    scope.launch {
                                        hapticPrefs.setIntensity(level)
                                        hapticEngine.softTap()
                                    }
                                }
                                .testTag("haptic_intensity_${level.name.lowercase()}")
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    text = level.label,
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                    color = if (isSelected) Color.White else InkPrimary
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
