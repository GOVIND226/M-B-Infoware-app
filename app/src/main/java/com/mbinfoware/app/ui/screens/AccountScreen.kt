package com.mbinfoware.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Business
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Face
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mbinfoware.app.data.model.AppPage
import com.mbinfoware.app.data.model.OrderRecord
import com.mbinfoware.app.data.model.Product
import com.mbinfoware.app.data.model.SavedAddress
import com.mbinfoware.app.data.model.UserProfile
import com.mbinfoware.app.data.model.formatDisplayDate
import com.mbinfoware.app.data.model.formatInr
import com.mbinfoware.app.data.model.productDrawableForKey
import com.mbinfoware.app.ui.components.MbFooter
import com.mbinfoware.app.ui.theme.BrandBlue
import com.mbinfoware.app.ui.theme.BrandBlue100
import com.mbinfoware.app.ui.theme.BrandBlue200
import com.mbinfoware.app.ui.theme.BrandBlue300
import com.mbinfoware.app.ui.theme.BrandBlueDark
import com.mbinfoware.app.ui.theme.BrandSoft
import com.mbinfoware.app.ui.theme.DangerRed
import com.mbinfoware.app.ui.theme.DangerRedDark
import com.mbinfoware.app.ui.theme.DangerSoft
import com.mbinfoware.app.ui.theme.Slate100
import com.mbinfoware.app.ui.theme.Slate200
import com.mbinfoware.app.ui.theme.Slate400
import com.mbinfoware.app.ui.theme.Slate50
import com.mbinfoware.app.ui.theme.Slate500
import com.mbinfoware.app.ui.theme.Slate600
import com.mbinfoware.app.ui.theme.Slate700
import com.mbinfoware.app.ui.theme.Slate900
import com.mbinfoware.app.ui.theme.SuccessGreen
import com.mbinfoware.app.ui.theme.SuccessSoft
import com.mbinfoware.app.ui.theme.SuccessText
import com.mbinfoware.app.ui.theme.SurfaceWhite
import com.mbinfoware.app.ui.theme.WarningSoft
import com.mbinfoware.app.ui.theme.WarningText
import com.mbinfoware.app.ui.theme.cyberGridBackground

@Composable
fun LoginScreen(
    authError: String?,
    authSuccess: String?,
    onLogin: (String, String) -> Unit,
    onRegister: (String, String, String) -> Unit,
    onFaceQuickSignIn: () -> Unit,
    onNavigate: (AppPage) -> Unit
) {
    var useFaceMode by remember { mutableStateOf(false) }
    var isCreateMode by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var confirmPassword by remember { mutableStateOf("") }
    var localError by remember { mutableStateOf("") }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .cyberGridBackground()
            .verticalScroll(rememberScrollState())
            .testTag("login_screen")
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 28.dp),
            contentAlignment = Alignment.Center
        ) {
            Card(
                shape = RoundedCornerShape(24.dp),
                colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
                elevation = CardDefaults.cardElevation(defaultElevation = 5.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(24.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (useFaceMode) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text("Face Recognition", style = MaterialTheme.typography.headlineMedium.copy(color = Slate900))
                            Spacer(Modifier.height(4.dp))
                            Text(
                                "Sign in quickly using MB Infoware Express Profile.",
                                style = MaterialTheme.typography.bodyMedium.copy(color = Slate600),
                                textAlign = TextAlign.Center
                            )
                            Spacer(Modifier.height(20.dp))
                            Box(
                                modifier = Modifier
                                    .size(160.dp)
                                    .clip(CircleShape)
                                    .background(BrandSoft)
                                    .border(3.dp, BrandBlue200, CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Icon(Icons.Filled.Face, contentDescription = null, tint = BrandBlue300, modifier = Modifier.size(56.dp))
                                    Spacer(Modifier.height(6.dp))
                                    Text("Tap below to verify", style = MaterialTheme.typography.labelSmall.copy(color = BrandBlue))
                                }
                            }
                            Spacer(Modifier.height(20.dp))
                            Button(
                                onClick = onFaceQuickSignIn,
                                shape = RoundedCornerShape(14.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = BrandBlue),
                                contentPadding = PaddingValues(vertical = 14.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("face_quick_signin_button")
                            ) {
                                Icon(Icons.Filled.Face, contentDescription = null, modifier = Modifier.size(20.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("Continue with Quick Profile", style = MaterialTheme.typography.titleSmall)
                            }
                            Spacer(Modifier.height(8.dp))
                            TextButton(onClick = { useFaceMode = false }) {
                                Icon(Icons.Filled.Email, contentDescription = null, modifier = Modifier.size(16.dp), tint = Slate600)
                                Spacer(Modifier.width(6.dp))
                                Text("Use Email & Password Instead", color = Slate600)
                            }
                        }
                    } else {
                        Text(
                            text = if (isCreateMode) "Create Account" else "Sign In",
                            style = MaterialTheme.typography.headlineMedium.copy(color = Slate900)
                        )
                        Text(
                            text = if (isCreateMode) "Create your MB Infoware account." else "Sign in to your MB Infoware account.",
                            style = MaterialTheme.typography.bodyMedium.copy(color = Slate600)
                        )

                        if (isCreateMode) {
                            OutlinedTextField(
                                value = name,
                                onValueChange = { name = it },
                                label = { Text("Full name") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        OutlinedTextField(
                            value = email,
                            onValueChange = { email = it },
                            label = { Text("Email address") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("login_email_input")
                        )
                        OutlinedTextField(
                            value = password,
                            onValueChange = { password = it },
                            label = { Text("Password") },
                            visualTransformation = PasswordVisualTransformation(),
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("login_password_input")
                        )
                        if (isCreateMode) {
                            OutlinedTextField(
                                value = confirmPassword,
                                onValueChange = { confirmPassword = it },
                                label = { Text("Confirm password") },
                                visualTransformation = PasswordVisualTransformation(),
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }

                        val displayError = localError.ifBlank { authError.orEmpty() }
                        if (displayError.isNotEmpty()) {
                            Text(displayError, color = DangerRed, style = MaterialTheme.typography.bodySmall)
                        }
                        if (!authSuccess.isNullOrBlank()) {
                            Text(authSuccess, color = SuccessGreen, style = MaterialTheme.typography.bodySmall)
                        }

                        Button(
                            onClick = {
                                if (isCreateMode) {
                                    when {
                                        name.isBlank() || email.isBlank() || password.isBlank() || confirmPassword.isBlank() ->
                                            localError = "Please fill all fields."
                                        password != confirmPassword ->
                                            localError = "Passwords do not match."
                                        password.length < 4 ->
                                            localError = "Password must be at least 4 characters."
                                        else -> {
                                            localError = ""
                                            onRegister(name, email, password)
                                        }
                                    }
                                } else {
                                    if (email.isBlank() || password.isBlank()) {
                                        localError = "Enter email and password."
                                    } else {
                                        localError = ""
                                        onLogin(email, password)
                                    }
                                }
                            },
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = BrandBlue),
                            contentPadding = PaddingValues(vertical = 14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("login_submit_button")
                        ) {
                            Text(if (isCreateMode) "Create Account" else "Login", style = MaterialTheme.typography.titleSmall)
                        }

                        TextButton(
                            onClick = {
                                isCreateMode = !isCreateMode
                                localError = ""
                            },
                            modifier = Modifier.align(Alignment.CenterHorizontally)
                        ) {
                            Text(
                                text = if (isCreateMode) "Already have an account? Sign In" else "Don't have an account? Create one",
                                color = BrandBlue,
                                fontWeight = FontWeight.SemiBold
                            )
                        }

                        HorizontalDivider(color = Slate200)

                        TextButton(
                            onClick = { useFaceMode = true },
                            modifier = Modifier.align(Alignment.CenterHorizontally)
                        ) {
                            Icon(Icons.Filled.Face, contentDescription = null, modifier = Modifier.size(18.dp), tint = Slate600)
                            Spacer(Modifier.width(6.dp))
                            Text("Use Face Recognition / Quick Profile", color = Slate600)
                        }
                    }
                }
            }
        }

        MbFooter(isLoggedIn = false, onNavigate = onNavigate)
    }
}

@Composable
fun AccountDashboardScreen(
    user: UserProfile,
    addresses: List<SavedAddress>,
    orders: List<OrderRecord>,
    wishlistIds: Set<Int>,
    products: List<Product>,
    onUpdateProfile: (String, String) -> Unit,
    onEnableFaceId: () -> Unit,
    onSaveAddress: (String?, String, String, String, String, String, String, String, String) -> Unit,
    onSetDefaultAddress: (String) -> Unit,
    onDeleteAddress: (String) -> Unit,
    onRemoveFromWishlist: (Int) -> Unit,
    onAddToCart: (Product) -> Unit,
    onViewInvoice: (OrderRecord) -> Unit,
    onLogout: () -> Unit,
    onNavigate: (AppPage) -> Unit
) {
    var activeTab by remember { mutableStateOf("dashboard") }
    val tabs = listOf(
        Triple("dashboard", "Dashboard", Icons.Filled.Dashboard),
        Triple("profile", "My Profile", Icons.Filled.AccountCircle),
        Triple("addresses", "Addresses", Icons.Filled.LocationOn),
        Triple("orders", "Order History", Icons.Filled.Inventory2),
        Triple("wishlist", "Wishlist", Icons.Filled.Favorite)
    )
    val wishlistProducts = remember(wishlistIds, products) {
        products.filter { wishlistIds.contains(it.id) }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .cyberGridBackground()
            .verticalScroll(rememberScrollState())
            .testTag("account_dashboard_screen")
    ) {
        Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = 20.dp)) {
            // User Header Card
            Card(
                shape = RoundedCornerShape(22.dp),
                colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
                elevation = CardDefaults.cardElevation(defaultElevation = 3.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(18.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                            Box(
                                modifier = Modifier
                                    .size(52.dp)
                                    .clip(CircleShape)
                                    .background(BrandBlue),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = (user.name.firstOrNull() ?: user.email.firstOrNull() ?: 'U').uppercase(),
                                    color = SurfaceWhite,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 20.sp
                                )
                            }
                            Spacer(Modifier.width(12.dp))
                            Column {
                                Text(user.name, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold))
                                Text(user.email, style = MaterialTheme.typography.bodySmall.copy(color = Slate500))
                            }
                        }
                        IconButton(
                            onClick = onLogout,
                            modifier = Modifier.testTag("account_logout_button")
                        ) {
                            Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = "Sign Out", tint = DangerRedDark)
                        }
                    }

                    Spacer(Modifier.height(14.dp))

                    // Horizontal Tab Chips matching AccountPage sidebar
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        tabs.forEach { (id, label, icon) ->
                            val badge = when (id) {
                                "orders" -> if (orders.isNotEmpty()) " (${orders.size})" else ""
                                "wishlist" -> if (wishlistIds.isNotEmpty()) " (${wishlistIds.size})" else ""
                                else -> ""
                            }
                            FilterChip(
                                selected = activeTab == id,
                                onClick = { activeTab = id },
                                leadingIcon = { Icon(icon, contentDescription = null, modifier = Modifier.size(16.dp)) },
                                label = { Text("$label$badge") },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = BrandSoft,
                                    selectedLabelColor = BrandBlueDark,
                                    selectedLeadingIconColor = BrandBlue
                                )
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(18.dp))

            when (activeTab) {
                "dashboard" -> DashboardTabContent(
                    user = user,
                    orders = orders,
                    addressCount = addresses.size,
                    wishlistCount = wishlistIds.size,
                    onSelectTab = { activeTab = it },
                    onShopClick = { onNavigate(AppPage.SHOP) }
                )
                "profile" -> ProfileTabContent(
                    user = user,
                    onUpdateProfile = onUpdateProfile,
                    onEnableFaceId = onEnableFaceId
                )
                "addresses" -> AddressesTabContent(
                    addresses = addresses,
                    onSaveAddress = onSaveAddress,
                    onSetDefault = onSetDefaultAddress,
                    onDelete = onDeleteAddress
                )
                "orders" -> OrdersTabContent(
                    orders = orders,
                    onViewInvoice = onViewInvoice,
                    onBrowseShop = { onNavigate(AppPage.SHOP) }
                )
                "wishlist" -> WishlistTabContent(
                    wishlistProducts = wishlistProducts,
                    onRemove = onRemoveFromWishlist,
                    onMoveToCart = { p ->
                        onAddToCart(p)
                        onRemoveFromWishlist(p.id)
                    },
                    onBrowseShop = { onNavigate(AppPage.SHOP) }
                )
            }
        }

        MbFooter(isLoggedIn = true, onNavigate = onNavigate)
    }
}

@Composable
private fun DashboardTabContent(
    user: UserProfile,
    orders: List<OrderRecord>,
    addressCount: Int,
    wishlistCount: Int,
    onSelectTab: (String) -> Unit,
    onShopClick: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text(
            text = "Welcome back, ${user.name}!",
            style = MaterialTheme.typography.headlineMedium.copy(color = Slate900)
        )

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StatCard(Icons.Filled.Inventory2, orders.size.toString(), "Orders", BrandBlue, BrandBlue100, Modifier.weight(1f))
            StatCard(Icons.Filled.LocationOn, addressCount.toString(), "Addresses", SuccessGreen, SuccessSoft, Modifier.weight(1f))
            StatCard(Icons.Filled.Favorite, wishlistCount.toString(), "Wishlist", DangerRedDark, DangerSoft, Modifier.weight(1f))
        }

        // Quick Actions
        Card(
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
            elevation = CardDefaults.cardElevation(defaultElevation = 3.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(18.dp)) {
                Text("Quick Actions", style = MaterialTheme.typography.titleMedium.copy(color = Slate900))
                Spacer(Modifier.height(12.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    QuickActionTile(Icons.Filled.AccountCircle, "Edit Profile", Modifier.weight(1f)) { onSelectTab("profile") }
                    QuickActionTile(Icons.Filled.LocationOn, "Addresses", Modifier.weight(1f)) { onSelectTab("addresses") }
                }
                Spacer(Modifier.height(10.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    QuickActionTile(Icons.Filled.Inventory2, "View Orders", Modifier.weight(1f)) { onSelectTab("orders") }
                    QuickActionTile(Icons.Filled.ShoppingCart, "Shop Now", Modifier.weight(1f)) { onShopClick() }
                }
            }
        }

        if (orders.isNotEmpty()) {
            Card(
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
                elevation = CardDefaults.cardElevation(defaultElevation = 3.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(18.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Recent Orders", style = MaterialTheme.typography.titleMedium)
                        TextButton(onClick = { onSelectTab("orders") }) {
                            Text("View All →", color = BrandBlue)
                        }
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        orders.take(3).forEach { ord ->
                            Surface(color = Slate50, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
                                Row(
                                    modifier = Modifier.padding(14.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column {
                                        Text(ord.orderNumber, style = MaterialTheme.typography.titleSmall)
                                        Text(formatDisplayDate(ord.createdAt), style = MaterialTheme.typography.bodySmall.copy(color = Slate500))
                                    }
                                    Column(horizontalAlignment = Alignment.End) {
                                        Text(formatInr(ord.total), style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold))
                                        StatusBadge(ord.status)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StatCard(
    icon: ImageVector,
    value: String,
    label: String,
    tint: Color,
    bg: Color,
    modifier: Modifier = Modifier
) {
    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
        border = BorderStroke(1.dp, BrandBlue100),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(14.dp).fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(bg),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(22.dp))
            }
            Spacer(Modifier.height(8.dp))
            Text(value, style = MaterialTheme.typography.headlineSmall.copy(color = Slate900))
            Text(label, style = MaterialTheme.typography.labelSmall.copy(color = Slate500))
        }
    }
}

@Composable
private fun QuickActionTile(icon: ImageVector, label: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        color = Slate50,
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(vertical = 16.dp, horizontal = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(icon, contentDescription = null, tint = BrandBlue, modifier = Modifier.size(26.dp))
            Spacer(Modifier.height(6.dp))
            Text(label, style = MaterialTheme.typography.labelMedium.copy(color = Slate700))
        }
    }
}

@Composable
private fun ProfileTabContent(
    user: UserProfile,
    onUpdateProfile: (String, String) -> Unit,
    onEnableFaceId: () -> Unit
) {
    var editing by remember { mutableStateOf(false) }
    var name by remember(user) { mutableStateOf(user.name) }
    var phone by remember(user) { mutableStateOf(user.phone) }

    Card(
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
        elevation = CardDefaults.cardElevation(defaultElevation = 3.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("My Profile", style = MaterialTheme.typography.headlineSmall.copy(color = Slate900))
                if (!editing) {
                    TextButton(onClick = { editing = true }) {
                        Icon(Icons.Filled.Edit, contentDescription = null, modifier = Modifier.size(16.dp), tint = BrandBlue)
                        Spacer(Modifier.width(4.dp))
                        Text("Edit", color = BrandBlue)
                    }
                }
            }

            if (editing) {
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Full Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = user.email, onValueChange = {}, enabled = false, label = { Text("Email Address") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = phone, onValueChange = { phone = it }, label = { Text("Phone Number") }, placeholder = { Text("+91 9876543210") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone), singleLine = true, modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(
                        onClick = {
                            onUpdateProfile(name, phone)
                            editing = false
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = BrandBlue),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text("Save Changes")
                    }
                    OutlinedButton(onClick = { editing = false }, shape = RoundedCornerShape(12.dp)) {
                        Text("Cancel")
                    }
                }
            } else {
                ProfileFieldRow("Full Name", user.name)
                ProfileFieldRow("Email", user.email)
                ProfileFieldRow("Phone", user.phone.ifBlank { "Not added" })
                ProfileFieldRow("Member Since", formatDisplayDate(user.createdAt))

                HorizontalDivider(color = Slate100)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Biometric / Quick Login", style = MaterialTheme.typography.titleSmall)
                        Text(
                            if (user.faceIdEnabled) "Enabled for faster sign-in." else "Sign in quickly on this device.",
                            style = MaterialTheme.typography.bodySmall.copy(color = Slate500)
                        )
                    }
                    OutlinedButton(
                        onClick = onEnableFaceId,
                        colors = ButtonDefaults.outlinedButtonColors(containerColor = BrandSoft, contentColor = BrandBlueDark),
                        border = BorderStroke(1.dp, BrandBlue100),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text(if (user.faceIdEnabled) "Active" else "Enable")
                    }
                }
            }
        }
    }
}

@Composable
private fun ProfileFieldRow(label: String, value: String) {
    Surface(color = Slate50, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(14.dp)) {
            Text(label, style = MaterialTheme.typography.labelSmall.copy(color = Slate500))
            Text(value, style = MaterialTheme.typography.titleSmall.copy(color = Slate900))
        }
    }
}

@Composable
private fun AddressesTabContent(
    addresses: List<SavedAddress>,
    onSaveAddress: (String?, String, String, String, String, String, String, String, String) -> Unit,
    onSetDefault: (String) -> Unit,
    onDelete: (String) -> Unit
) {
    var showForm by remember { mutableStateOf(false) }
    var editingId by remember { mutableStateOf<String?>(null) }
    var label by remember { mutableStateOf("Home") }
    var firstName by remember { mutableStateOf("") }
    var lastName by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    var street by remember { mutableStateOf("") }
    var city by remember { mutableStateOf("") }
    var state by remember { mutableStateOf("Gujarat") }
    var pincode by remember { mutableStateOf("") }
    var formError by remember { mutableStateOf("") }

    fun resetForm() {
        editingId = null; label = "Home"; firstName = ""; lastName = ""; phone = ""
        street = ""; city = ""; state = "Gujarat"; pincode = ""; formError = ""; showForm = false
    }

    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("My Addresses", style = MaterialTheme.typography.headlineSmall.copy(color = Slate900))
            if (!showForm) {
                Button(
                    onClick = { resetForm(); showForm = true },
                    colors = ButtonDefaults.buttonColors(containerColor = BrandBlue),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Add Address")
                }
            }
        }

        if (showForm) {
            Card(
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
                elevation = CardDefaults.cardElevation(defaultElevation = 3.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(if (editingId != null) "Edit Address" else "Add New Address", style = MaterialTheme.typography.titleMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("Home", "Office", "Other").forEach { opt ->
                            FilterChip(
                                selected = label == opt,
                                onClick = { label = opt },
                                label = { Text(opt) }
                            )
                        }
                    }
                    OutlinedTextField(value = firstName, onValueChange = { firstName = it }, label = { Text("First Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = lastName, onValueChange = { lastName = it }, label = { Text("Last Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = phone, onValueChange = { phone = it }, label = { Text("Phone") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone), singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = street, onValueChange = { street = it }, label = { Text("Street Address *") }, minLines = 2, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = city, onValueChange = { city = it }, label = { Text("City *") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = state, onValueChange = { state = it }, label = { Text("State *") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = pincode, onValueChange = { pincode = it }, label = { Text("PIN Code *") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true, modifier = Modifier.fillMaxWidth())
                    if (formError.isNotEmpty()) Text(formError, color = DangerRed, style = MaterialTheme.typography.bodySmall)
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(
                            onClick = {
                                if (street.isBlank() || city.isBlank() || state.isBlank() || pincode.isBlank()) {
                                    formError = "Please fill all required fields."
                                } else {
                                    onSaveAddress(editingId, label, firstName, lastName, phone, street, city, state, pincode)
                                    resetForm()
                                }
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = BrandBlue),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text(if (editingId != null) "Update Address" else "Save Address")
                        }
                        OutlinedButton(onClick = { resetForm() }, shape = RoundedCornerShape(12.dp)) {
                            Text("Cancel")
                        }
                    }
                }
            }
        }

        if (addresses.isEmpty() && !showForm) {
            Card(shape = RoundedCornerShape(20.dp), colors = CardDefaults.cardColors(containerColor = SurfaceWhite), modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(28.dp).fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(Icons.Filled.LocationOn, contentDescription = null, tint = Slate400, modifier = Modifier.size(44.dp))
                    Spacer(Modifier.height(8.dp))
                    Text("No Addresses Saved", style = MaterialTheme.typography.titleMedium)
                    Text("Add a shipping address for faster checkout.", style = MaterialTheme.typography.bodySmall.copy(color = Slate500))
                }
            }
        } else {
            addresses.forEach { addr ->
                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
                    border = BorderStroke(if (addr.isDefault) 2.dp else 1.dp, if (addr.isDefault) BrandBlue else Slate200),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = when (addr.label) {
                                        "Office" -> Icons.Filled.Business
                                        "Other" -> Icons.Filled.LocationOn
                                        else -> Icons.Filled.Home
                                    },
                                    contentDescription = null,
                                    tint = BrandBlue,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(addr.label, style = MaterialTheme.typography.titleSmall)
                            }
                            if (addr.isDefault) {
                                Surface(color = BrandBlue100, shape = RoundedCornerShape(50)) {
                                    Text("Default", style = MaterialTheme.typography.labelSmall.copy(color = BrandBlueDark), modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp))
                                }
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                        if (addr.firstName.isNotBlank() || addr.lastName.isNotBlank()) {
                            Text("${addr.firstName} ${addr.lastName}", style = MaterialTheme.typography.titleSmall)
                        }
                        Text(addr.street, style = MaterialTheme.typography.bodySmall.copy(color = Slate600))
                        Text("${addr.city}, ${addr.state} - ${addr.pincode}", style = MaterialTheme.typography.bodySmall.copy(color = Slate600))
                        if (addr.phone.isNotBlank()) {
                            Text("Phone: ${addr.phone}", style = MaterialTheme.typography.bodySmall.copy(color = Slate500))
                        }
                        Spacer(Modifier.height(10.dp))
                        HorizontalDivider(color = Slate100)
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Row {
                                TextButton(onClick = {
                                    editingId = addr.id; label = addr.label; firstName = addr.firstName; lastName = addr.lastName
                                    phone = addr.phone; street = addr.street; city = addr.city; state = addr.state; pincode = addr.pincode
                                    showForm = true
                                }) { Text("Edit", color = BrandBlue) }
                                if (!addr.isDefault) {
                                    TextButton(onClick = { onSetDefault(addr.id) }) { Text("Set Default", color = Slate600) }
                                }
                            }
                            TextButton(onClick = { onDelete(addr.id) }) { Text("Delete", color = DangerRed) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun OrdersTabContent(
    orders: List<OrderRecord>,
    onViewInvoice: (OrderRecord) -> Unit,
    onBrowseShop: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text("Order History", style = MaterialTheme.typography.headlineSmall.copy(color = Slate900))
        if (orders.isEmpty()) {
            Card(shape = RoundedCornerShape(20.dp), colors = CardDefaults.cardColors(containerColor = SurfaceWhite), modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(28.dp).fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(Icons.Filled.Inventory2, contentDescription = null, tint = Slate400, modifier = Modifier.size(44.dp))
                    Spacer(Modifier.height(8.dp))
                    Text("No Orders Yet", style = MaterialTheme.typography.titleMedium)
                    Text("Start shopping to see your orders here.", style = MaterialTheme.typography.bodySmall.copy(color = Slate500))
                    Spacer(Modifier.height(14.dp))
                    Button(onClick = onBrowseShop, colors = ButtonDefaults.buttonColors(containerColor = BrandBlue)) {
                        Text("Browse Products")
                    }
                }
            }
        } else {
            orders.forEach { order ->
                Card(
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
                    elevation = CardDefaults.cardElevation(defaultElevation = 3.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(Slate50)
                                .padding(14.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text(order.orderNumber, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold))
                                Text("${formatDisplayDate(order.createdAt)} • ${formatInr(order.total)}", style = MaterialTheme.typography.bodySmall.copy(color = BrandBlue))
                            }
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                StatusBadge(order.status)
                                IconButton(onClick = { onViewInvoice(order) }) {
                                    Icon(Icons.Filled.Description, contentDescription = "View Invoice", tint = BrandBlue)
                                }
                            }
                        }
                        HorizontalDivider(color = Slate200)
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            order.items.forEach { item ->
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Image(
                                        painter = painterResource(id = productDrawableForKey(item.imageKey)),
                                        contentDescription = item.name,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.size(48.dp).clip(RoundedCornerShape(8.dp))
                                    )
                                    Spacer(Modifier.width(10.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(item.name, style = MaterialTheme.typography.titleSmall)
                                        Text("Qty: ${item.quantity}", style = MaterialTheme.typography.bodySmall.copy(color = Slate500))
                                    }
                                    Text(formatInr(item.price * item.quantity), style = MaterialTheme.typography.titleSmall)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun WishlistTabContent(
    wishlistProducts: List<Product>,
    onRemove: (Int) -> Unit,
    onMoveToCart: (Product) -> Unit,
    onBrowseShop: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text("My Wishlist", style = MaterialTheme.typography.headlineSmall.copy(color = Slate900))
        if (wishlistProducts.isEmpty()) {
            Card(shape = RoundedCornerShape(20.dp), colors = CardDefaults.cardColors(containerColor = SurfaceWhite), modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(28.dp).fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(Icons.Filled.Favorite, contentDescription = null, tint = Slate400, modifier = Modifier.size(44.dp))
                    Spacer(Modifier.height(8.dp))
                    Text("Your Wishlist is Empty", style = MaterialTheme.typography.titleMedium)
                    Text("Save products you love by tapping the heart icon.", style = MaterialTheme.typography.bodySmall.copy(color = Slate500))
                    Spacer(Modifier.height(14.dp))
                    Button(onClick = onBrowseShop, colors = ButtonDefaults.buttonColors(containerColor = BrandBlue)) {
                        Text("Browse Products")
                    }
                }
            }
        } else {
            wishlistProducts.forEach { product ->
                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
                    border = BorderStroke(1.dp, Slate200),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column {
                        Box(modifier = Modifier.fillMaxWidth().height(160.dp)) {
                            Image(
                                painter = painterResource(id = product.drawableRes()),
                                contentDescription = product.name,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.matchParentSize()
                            )
                            Surface(
                                shape = CircleShape,
                                color = SurfaceWhite,
                                shadowElevation = 2.dp,
                                modifier = Modifier.align(Alignment.TopEnd).padding(10.dp).size(36.dp)
                            ) {
                                IconButton(onClick = { onRemove(product.id) }) {
                                    Icon(Icons.Filled.Close, contentDescription = "Remove from wishlist", tint = DangerRedDark, modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                        Column(modifier = Modifier.padding(16.dp)) {
                            Text(product.name, style = MaterialTheme.typography.titleMedium)
                            Spacer(Modifier.height(4.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Bottom) {
                                Text(formatInr(product.price), style = MaterialTheme.typography.titleLarge.copy(color = BrandBlue))
                                if (product.originalPrice > product.price) {
                                    Text(formatInr(product.originalPrice), style = MaterialTheme.typography.bodySmall.copy(color = Slate400, textDecoration = TextDecoration.LineThrough))
                                }
                            }
                            Spacer(Modifier.height(12.dp))
                            Button(
                                onClick = { onMoveToCart(product) },
                                enabled = product.inStock,
                                colors = ButtonDefaults.buttonColors(containerColor = BrandBlue),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(Icons.Filled.ShoppingCart, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text(if (product.inStock) "Move to Cart" else "Out of Stock")
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StatusBadge(status: String) {
    val (bg, fg) = when (status.lowercase()) {
        "delivered" -> SuccessSoft to SuccessText
        "placed" -> BrandSoft to BrandBlueDark
        "processing", "shipped" -> WarningSoft to WarningText
        "cancelled" -> DangerSoft to DangerRedDark
        else -> Slate100 to Slate700
    }
    Surface(color = bg, shape = RoundedCornerShape(50)) {
        Text(
            text = status,
            style = MaterialTheme.typography.labelSmall.copy(color = fg, fontWeight = FontWeight.Bold),
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
        )
    }
}
