package com.mbinfoware.app.ui.screens

import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.AlertDialog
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
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mbinfoware.app.data.model.AppPage
import com.mbinfoware.app.data.model.BusinessInfo
import com.mbinfoware.app.data.model.InputValidators
import com.mbinfoware.app.data.model.SavedAddress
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

/**
 * Dedicated User Profile Management screen allowing customers to update their
 * account information, phone number, and saved delivery addresses in Cloud Firestore.
 */
@Composable
fun ProfileManagementScreen(
    state: StoreUiState,
    onBack: () -> Unit,
    onNavigate: (AppPage) -> Unit,
    onSaveProfile: (name: String, phone: String) -> Unit,
    onAddAddress: (label: String, recipient: String, phone: String, street: String, city: String, pincode: String, setAsDefault: Boolean) -> Unit,
    onUpdateAddress: (addressId: String, label: String, recipient: String, phone: String, street: String, city: String, pincode: String, setAsDefault: Boolean) -> Unit,
    onSelectDefaultAddress: (String) -> Unit,
    onDeleteAddress: (String) -> Unit,
    onDeleteAccount: () -> Unit = {}
) {
    val profile = state.userProfile
    var fullName by rememberSaveable(profile?.name) { mutableStateOf(profile?.name.orEmpty()) }
    var phoneNumber by rememberSaveable(profile?.phone) { mutableStateOf(profile?.phone.orEmpty()) }

    var isEditorOpen by rememberSaveable { mutableStateOf(false) }
    var editingAddressId by rememberSaveable { mutableStateOf<String?>(null) }
    val editingAddress = remember(editingAddressId, state.addresses) {
        state.addresses.firstOrNull { it.id == editingAddressId }
    }
    var pendingDeleteAddress by remember { mutableStateOf<SavedAddress?>(null) }
    var showDeleteAccountConfirm by rememberSaveable { mutableStateOf(false) }

    val nameValid = fullName.trim().length in 1..100
    val phoneValid = InputValidators.isValidOptionalPhone(phoneNumber)
    val hasProfileChanges =
        fullName.trim() != (profile?.name ?: "").trim() ||
            phoneNumber.trim() != (profile?.phone ?: "").trim()

    val loginMethodLabel = "Google Sign-In"

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(CanvasBg)
    ) {
        // Clean Top Bar
        Surface(color = SurfaceWhite, shadowElevation = 1.dp) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("profile_manage_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back",
                            tint = InkPrimary
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Manage Profile",
                            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.ExtraBold),
                            color = InkPrimary
                        )
                        Text(
                            text = "Account info, phone & delivery addresses",
                            style = MaterialTheme.typography.labelMedium,
                            color = InkSecondary
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = ActionGreenSoft,
                        border = BorderStroke(1.dp, ActionGreenBorder),
                        modifier = Modifier.padding(end = 10.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Filled.CloudDone,
                                contentDescription = null,
                                tint = ActionGreen,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "Synced",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = ActionGreen
                            )
                        }
                    }
                }
                HorizontalDivider(color = BorderHairline)
            }
        }

        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.TopCenter
        ) {
            LazyColumn(
                modifier = Modifier
                    .widthIn(max = 600.dp)
                    .fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 18.dp, vertical = 18.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp)
            ) {
                // 1. Account Overview & Editable Personal Info
                item {
                    Card(
                        shape = RoundedCornerShape(22.dp),
                        colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
                        border = BorderStroke(1.dp, BorderHairline),
                        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(20.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Surface(
                                    shape = CircleShape,
                                    color = BrandBlueSoft,
                                    border = BorderStroke(1.5.dp, BrandBlueBorder),
                                    modifier = Modifier.size(56.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Text(
                                            text = (fullName.trim().firstOrNull()?.uppercaseChar() ?: 'M').toString(),
                                            style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.ExtraBold),
                                            color = BrandBlue
                                        )
                                    }
                                }
                                Spacer(modifier = Modifier.width(14.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = profile?.name?.ifBlank { "MB Customer" } ?: "MB Customer",
                                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.ExtraBold),
                                        color = InkPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Spacer(modifier = Modifier.height(3.dp))
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(
                                            imageVector = Icons.Filled.VerifiedUser,
                                            contentDescription = null,
                                            tint = ActionGreen,
                                            modifier = Modifier.size(14.dp)
                                        )
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text(
                                            text = loginMethodLabel,
                                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                            color = ActionGreen
                                        )
                                    }
                                    profile?.createdAt?.let { created ->
                                        Text(
                                            text = "Member since ${formatTimestamp(created).substringBefore(",")}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = InkMuted
                                        )
                                    }
                                }
                            }

                            HorizontalDivider(color = BorderHairline)

                            Text(
                                text = "Personal Information",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                color = InkPrimary
                            )

                            OutlinedTextField(
                                value = fullName,
                                onValueChange = { if (it.length <= 100) fullName = it },
                                label = { Text("Full Name *") },
                                leadingIcon = { Icon(Icons.Filled.Person, contentDescription = null, tint = BrandBlue) },
                                singleLine = true,
                                isError = !nameValid,
                                supportingText = if (!nameValid) {
                                    { Text("Please enter your full name") }
                                } else null,
                                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("profile_name_input")
                            )

                            OutlinedTextField(
                                value = phoneNumber,
                                onValueChange = { if (it.length <= 25) phoneNumber = it },
                                label = { Text("Phone / WhatsApp Number") },
                                placeholder = { Text("e.g. +91 9876543210") },
                                leadingIcon = { Icon(Icons.Filled.Phone, contentDescription = null, tint = BrandBlue) },
                                singleLine = true,
                                isError = !phoneValid,
                                supportingText = {
                                    Text(
                                        if (!phoneValid) {
                                            "Enter at least 6 digits so we can call about deliveries"
                                        } else {
                                            "Used for order dispatch updates and B2B quote confirmations"
                                        }
                                    )
                                },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("profile_phone_input")
                            )

                            // Read-only Google Account Email box
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = SurfaceSoft,
                                border = BorderStroke(1.dp, BorderHairline),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Email,
                                        contentDescription = null,
                                        tint = InkMuted,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Spacer(modifier = Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "Google Account Email (Verified)",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = InkMuted
                                        )
                                        Text(
                                            text = profile?.email.orEmpty().ifBlank { "Signed in with Google" },
                                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                            color = InkPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }

                            Button(
                                onClick = { onSaveProfile(fullName.trim(), phoneNumber.trim()) },
                                enabled = !state.isBusy && nameValid && phoneValid && hasProfileChanges,
                                shape = RoundedCornerShape(14.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = BrandBlue,
                                    contentColor = Color.White
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(52.dp)
                                    .testTag("profile_save_info_button")
                            ) {
                                if (state.isBusy) {
                                    CircularProgressIndicator(
                                        color = Color.White,
                                        strokeWidth = 2.dp,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Text("Saving...", fontWeight = FontWeight.Bold)
                                } else {
                                    Text(
                                        text = if (hasProfileChanges) "Save Account Info" else "Account Info Saved",
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                    }
                }

                // 2. Saved Delivery Addresses Section Header
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Saved Delivery Addresses",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.ExtraBold),
                                color = InkPrimary
                            )
                            Text(
                                text = "${state.addresses.size} saved • Used automatically at checkout",
                                style = MaterialTheme.typography.bodySmall,
                                color = InkSecondary
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = BrandBlueSoft,
                            border = BorderStroke(1.dp, BrandBlueBorder),
                            modifier = Modifier
                                .height(48.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .clickable {
                                    editingAddressId = null
                                    isEditorOpen = true
                                }
                                .testTag("profile_add_address_button")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Add,
                                    contentDescription = null,
                                    tint = BrandBlue,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = "Add New",
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                    color = BrandBlue
                                )
                            }
                        }
                    }
                }

                if (state.addresses.isEmpty()) {
                    item {
                        Card(
                            shape = RoundedCornerShape(20.dp),
                            colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
                            border = BorderStroke(1.dp, BorderHairline),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(24.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Surface(
                                    shape = CircleShape,
                                    color = BrandBlueSoft,
                                    modifier = Modifier.size(56.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = Icons.Filled.LocationOn,
                                            contentDescription = null,
                                            tint = BrandBlue,
                                            modifier = Modifier.size(28.dp)
                                        )
                                    }
                                }
                                Spacer(modifier = Modifier.height(12.dp))
                                Text(
                                    text = "No delivery address saved yet",
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                    color = InkPrimary
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = "Add your home, office, or shop address for faster 25-minute dispatch across Surendranagar.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = InkSecondary
                                )
                                Spacer(modifier = Modifier.height(16.dp))
                                Button(
                                    onClick = {
                                        editingAddressId = null
                                        isEditorOpen = true
                                    },
                                    shape = RoundedCornerShape(14.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = BrandBlue, contentColor = Color.White),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(48.dp)
                                        .testTag("profile_empty_add_address_button")
                                ) {
                                    Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Add Delivery Address", fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                } else {
                    items(state.addresses, key = { it.id }) { addr ->
                        SavedAddressManageCard(
                            address = addr,
                            isBusy = state.isBusy,
                            onSetDefault = { onSelectDefaultAddress(addr.id) },
                            onEdit = {
                                editingAddressId = addr.id
                                isEditorOpen = true
                            },
                            onDelete = { pendingDeleteAddress = addr }
                        )
                    }
                }

                // 3. Privacy & Login Activity Quick Link
                item {
                    Card(
                        shape = RoundedCornerShape(20.dp),
                        colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
                        border = BorderStroke(1.dp, BorderHairline),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(20.dp))
                            .clickable { onNavigate(AppPage.SECURITY) }
                            .testTag("profile_security_shortcut")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 18.dp, vertical = 16.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = BrandBlueSoft,
                                modifier = Modifier.size(44.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Filled.Lock,
                                        contentDescription = null,
                                        tint = BrandBlue
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.width(14.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Account & Data Privacy",
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                    color = InkPrimary
                                )
                                Text(
                                    text = "Privacy policy, terms & account deletion controls",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = InkSecondary
                                )
                            }
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                contentDescription = "Open privacy settings",
                                tint = InkMuted
                            )
                        }
                    }
                }

                // 4. Account Deletion Card (Google Play User Data Policy)
                item {
                    OutlinedButton(
                        onClick = { showDeleteAccountConfirm = true },
                        enabled = !state.isBusy,
                        shape = RoundedCornerShape(16.dp),
                        border = BorderStroke(1.dp, DangerBorder),
                        colors = ButtonDefaults.outlinedButtonColors(containerColor = DangerSoft, contentColor = DangerRed),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp)
                            .testTag("profile_delete_account_button")
                    ) {
                        Icon(Icons.Filled.DeleteForever, contentDescription = null, tint = DangerRed, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Delete Account & Personal Data", fontWeight = FontWeight.Bold, color = DangerRed)
                    }
                }
            }
        }
    }

    if (isEditorOpen) {
        AddressEditorBottomSheet(
            initialAddress = editingAddress,
            defaultRecipientName = fullName.ifBlank { profile?.name.orEmpty() },
            defaultProfilePhone = phoneNumber.ifBlank { profile?.phone.orEmpty() },
            isFirstAddress = state.addresses.isEmpty(),
            isBusy = state.isBusy,
            onDismiss = { isEditorOpen = false },
            onSave = { label, recipient, phone, street, city, pincode, setDefault ->
                val target = editingAddress
                if (target == null) {
                    onAddAddress(label, recipient, phone, street, city, pincode, setDefault)
                } else {
                    onUpdateAddress(target.id, label, recipient, phone, street, city, pincode, setDefault)
                }
                isEditorOpen = false
            }
        )
    }

    pendingDeleteAddress?.let { toDelete ->
        AlertDialog(
            onDismissRequest = { pendingDeleteAddress = null },
            containerColor = SurfaceWhite,
            title = { Text("Remove this address?", fontWeight = FontWeight.Bold, color = InkPrimary) },
            text = {
                Text("Delete \"${toDelete.label}\" (${toDelete.street}, ${toDelete.city}) from your saved delivery addresses?", color = InkSecondary)
            },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteAddress(toDelete.id)
                        pendingDeleteAddress = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = DangerRed, contentColor = Color.White),
                    modifier = Modifier.testTag("confirm_delete_address_button")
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
private fun SavedAddressManageCard(
    address: SavedAddress,
    isBusy: Boolean,
    onSetDefault: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (address.defaultAddress) BrandBlueSoft else SurfaceWhite
        ),
        border = BorderStroke(
            width = if (address.defaultAddress) 1.5.dp else 1.dp,
            color = if (address.defaultAddress) BrandBlue else BorderHairline
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(verticalAlignment = Alignment.Top) {
                Icon(
                    imageVector = if (address.defaultAddress) Icons.Filled.CheckCircle else Icons.Filled.LocationOn,
                    contentDescription = null,
                    tint = if (address.defaultAddress) BrandBlue else InkMuted,
                    modifier = Modifier.padding(top = 2.dp)
                )
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = address.label,
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.ExtraBold),
                            color = InkPrimary
                        )
                        if (address.defaultAddress) {
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = ActionGreenSoft,
                                border = BorderStroke(1.dp, ActionGreenBorder)
                            ) {
                                Text(
                                    text = "Default",
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                    color = ActionGreen,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = address.recipientName,
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = InkPrimary
                    )
                    Text(
                        text = "${address.street}, ${address.city} - ${address.pincode}",
                        style = MaterialTheme.typography.bodySmall,
                        color = InkSecondary
                    )
                    Text(
                        text = "Phone: ${address.phone}",
                        style = MaterialTheme.typography.labelMedium,
                        color = InkMuted
                    )
                }
            }

            HorizontalDivider(color = if (address.defaultAddress) BrandBlueBorder else BorderHairline)

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (!address.defaultAddress) {
                    OutlinedButton(
                        onClick = onSetDefault,
                        enabled = !isBusy,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, BrandBlueBorder),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("set_default_address_${address.id}")
                    ) {
                        Text("Set Default", color = BrandBlue, fontWeight = FontWeight.Bold)
                    }
                }
                OutlinedButton(
                    onClick = onEdit,
                    enabled = !isBusy,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, BorderHairline),
                    colors = ButtonDefaults.outlinedButtonColors(containerColor = SurfaceWhite, contentColor = InkPrimary),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("edit_address_${address.id}")
                ) {
                    Icon(Icons.Filled.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Edit", fontWeight = FontWeight.Bold)
                }
                OutlinedButton(
                    onClick = onDelete,
                    enabled = !isBusy,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, DangerBorder),
                    colors = ButtonDefaults.outlinedButtonColors(containerColor = DangerSoft, contentColor = DangerRed),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("delete_address_${address.id}")
                ) {
                    Icon(Icons.Filled.DeleteOutline, contentDescription = "Delete address", modifier = Modifier.size(18.dp))
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddressEditorBottomSheet(
    initialAddress: SavedAddress?,
    defaultRecipientName: String,
    defaultProfilePhone: String,
    isFirstAddress: Boolean,
    isBusy: Boolean,
    onDismiss: () -> Unit,
    onSave: (label: String, recipient: String, phone: String, street: String, city: String, pincode: String, setAsDefault: Boolean) -> Unit
) {
    val presetLabels = listOf("Home", "Office", "Shop", "Other")
    val existingLabel = initialAddress?.label ?: "Home"
    var selectedPreset by rememberSaveable(initialAddress?.id) {
        mutableStateOf(if (existingLabel in presetLabels) existingLabel else "Other")
    }
    var customLabel by rememberSaveable(initialAddress?.id) {
        mutableStateOf(if (existingLabel in presetLabels) "" else existingLabel)
    }
    var recipient by rememberSaveable(initialAddress?.id) {
        mutableStateOf(initialAddress?.recipientName ?: defaultRecipientName)
    }
    var phone by rememberSaveable(initialAddress?.id) {
        mutableStateOf(initialAddress?.phone ?: defaultProfilePhone)
    }
    var street by rememberSaveable(initialAddress?.id) {
        mutableStateOf(initialAddress?.street.orEmpty())
    }
    var city by rememberSaveable(initialAddress?.id) {
        mutableStateOf(initialAddress?.city ?: BusinessInfo.CITY)
    }
    var pincode by rememberSaveable(initialAddress?.id) {
        mutableStateOf(initialAddress?.pincode ?: BusinessInfo.PINCODE)
    }
    var setAsDefault by rememberSaveable(initialAddress?.id) {
        mutableStateOf(initialAddress?.defaultAddress ?: true)
    }

    val resolvedLabel = if (selectedPreset == "Other") {
        customLabel.trim().ifBlank { "Other" }
    } else {
        selectedPreset
    }
    val formValid = InputValidators.isValidAddressInput(
        recipientName = recipient,
        phone = phone,
        street = street,
        city = city,
        pincode = pincode
    )

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = SurfaceWhite,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = if (initialAddress == null) "Add Delivery Address" else "Edit Delivery Address",
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.ExtraBold),
                color = InkPrimary
            )
            Text(
                text = "Saved securely to your cloud account for quick checkout.",
                style = MaterialTheme.typography.bodySmall,
                color = InkSecondary
            )

            // Quick Label Selector Chips
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                presetLabels.forEach { preset ->
                    val chosen = selectedPreset == preset
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (chosen) BrandBlue else SurfaceSoft,
                        border = BorderStroke(1.dp, if (chosen) BrandBlue else BorderHairline),
                        modifier = Modifier
                            .weight(1f)
                            .height(44.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { selectedPreset = preset }
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = preset,
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                color = if (chosen) Color.White else InkPrimary
                            )
                        }
                    }
                }
            }

            if (selectedPreset == "Other") {
                OutlinedTextField(
                    value = customLabel,
                    onValueChange = { if (it.length <= 40) customLabel = it },
                    label = { Text("Custom Label (e.g. Warehouse, Clinic)") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )
            }

            OutlinedTextField(
                value = recipient,
                onValueChange = { if (it.length <= 100) recipient = it },
                label = { Text("Receiver Full Name *") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("address_editor_recipient_input")
            )

            OutlinedTextField(
                value = phone,
                onValueChange = { if (it.length <= 25) phone = it },
                label = { Text("Delivery Phone Number *") },
                singleLine = true,
                isError = phone.isNotBlank() && !InputValidators.isValidPhone(phone),
                supportingText = if (phone.isNotBlank() && !InputValidators.isValidPhone(phone)) {
                    { Text("Enter a valid phone number (at least 6 digits)") }
                } else null,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("address_editor_phone_input")
            )

            OutlinedTextField(
                value = street,
                onValueChange = { if (it.length <= 240) street = it },
                label = { Text("House / Shop No., Building & Street *") },
                minLines = 2,
                maxLines = 3,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("address_editor_street_input")
            )

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = city,
                    onValueChange = { if (it.length <= 80) city = it },
                    label = { Text("City *") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("address_editor_city_input")
                )
                OutlinedTextField(
                    value = pincode,
                    onValueChange = { if (it.length <= 12) pincode = it },
                    label = { Text("Pincode *") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("address_editor_pincode_input")
                )
            }

            if (!isFirstAddress) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = SurfaceSoft,
                    border = BorderStroke(1.dp, BorderHairline),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Set as default delivery address",
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                            color = InkPrimary
                        )
                        Switch(
                            checked = setAsDefault,
                            onCheckedChange = { setAsDefault = it },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = Color.White,
                                checkedTrackColor = BrandBlue
                            )
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(4.dp))

            Button(
                onClick = {
                    onSave(
                        resolvedLabel,
                        recipient.trim(),
                        phone.trim(),
                        street.trim(),
                        city.trim(),
                        pincode.trim(),
                        setAsDefault || isFirstAddress
                    )
                },
                enabled = !isBusy && formValid,
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(containerColor = BrandBlue, contentColor = Color.White),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .testTag("address_editor_save_button")
            ) {
                Text(
                    text = if (initialAddress == null) "Save Address" else "Update Address",
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}
