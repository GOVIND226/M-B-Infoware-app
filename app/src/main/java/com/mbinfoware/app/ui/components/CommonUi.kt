package com.mbinfoware.app.ui.components

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.Chat
import androidx.compose.material.icons.outlined.Email
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.Phone
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Verified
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
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mbinfoware.app.R
import com.mbinfoware.app.data.model.AppPage
import com.mbinfoware.app.data.model.BusinessInfo
import com.mbinfoware.app.data.model.Product
import com.mbinfoware.app.data.model.formatInr
import com.mbinfoware.app.ui.theme.BrandBlue
import com.mbinfoware.app.ui.theme.BrandBlue100
import com.mbinfoware.app.ui.theme.BrandBlue200
import com.mbinfoware.app.ui.theme.BrandBlue300
import com.mbinfoware.app.ui.theme.BrandBlueDark
import com.mbinfoware.app.ui.theme.BrandSoft
import com.mbinfoware.app.ui.theme.DangerRed
import com.mbinfoware.app.ui.theme.Gray900
import com.mbinfoware.app.ui.theme.OutfitFontFamily
import com.mbinfoware.app.ui.theme.Slate100
import com.mbinfoware.app.ui.theme.Slate200
import com.mbinfoware.app.ui.theme.Slate400
import com.mbinfoware.app.ui.theme.Slate500
import com.mbinfoware.app.ui.theme.Slate600
import com.mbinfoware.app.ui.theme.Slate800
import com.mbinfoware.app.ui.theme.Slate900
import com.mbinfoware.app.ui.theme.StarYellow
import com.mbinfoware.app.ui.theme.SuccessGreen
import com.mbinfoware.app.ui.theme.SurfaceWhite
import com.mbinfoware.app.ui.theme.WarningText
import com.mbinfoware.app.ui.theme.WhatsAppGreen

fun openExternalUrl(context: Context, uriString: String) {
    runCatching {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(uriString))
        context.startActivity(intent)
    }
}

fun openPhoneDialer(context: Context, phoneUri: String = BusinessInfo.PHONE_URI) {
    runCatching {
        val intent = Intent(Intent.ACTION_DIAL, Uri.parse(phoneUri))
        context.startActivity(intent)
    }
}

fun openEmailClient(context: Context, email: String = BusinessInfo.EMAIL) {
    runCatching {
        val intent = Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:$email"))
        context.startActivity(intent)
    }
}

@Composable
fun PulsingDot(color: Color = BrandBlue) {
    val infiniteTransition = rememberInfiniteTransition(label = "pulse")
    val alpha by infiniteTransition.animateFloat(
        initialValue = 1f,
        targetValue = 0.35f,
        animationSpec = infiniteRepeatable(
            animation = tween(900),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulseAlpha"
    )
    Box(
        modifier = Modifier
            .size(8.dp)
            .alpha(alpha)
            .clip(CircleShape)
            .background(color)
    )
}

/**
 * Exact sticky top header matching `Header` in `site-ui.jsx`.
 */
@Composable
fun MbTopHeader(
    currentPage: AppPage,
    isLoggedIn: Boolean,
    cartCount: Int,
    searchQuery: String,
    onSearchChange: (String) -> Unit,
    onNavigate: (AppPage) -> Unit,
    onCartClick: () -> Unit
) {
    var menuExpanded by remember { mutableStateOf(false) }
    var searchExpanded by remember { mutableStateOf(false) }

    val drawerNavItems = listOf(
        AppPage.HOME,
        AppPage.SHOP,
        AppPage.SERVICE,
        AppPage.ABOUT,
        AppPage.CONTACT,
        AppPage.TRACK_ORDER,
        AppPage.FAQ
    )

    Surface(
        color = SurfaceWhite.copy(alpha = 0.97f),
        shadowElevation = 3.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.statusBarsPadding()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(68.dp)
                    .padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                // Brand Logo matching website: Blue rounded square "MB" + "M B Infoware" / "Trusted Since 1995"
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .clickable {
                            menuExpanded = false
                            onNavigate(AppPage.HOME)
                        }
                        .padding(vertical = 4.dp, horizontal = 2.dp)
                        .testTag("header_logo")
                ) {
                    Box(
                        modifier = Modifier
                            .size(42.dp)
                            .shadow(4.dp, RoundedCornerShape(11.dp))
                            .clip(RoundedCornerShape(11.dp))
                            .background(BrandBlue),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "MB",
                            color = SurfaceWhite,
                            fontFamily = OutfitFontFamily,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 18.sp
                        )
                    }
                    Spacer(Modifier.width(10.dp))
                    Column {
                        Text(
                            text = BusinessInfo.NAME,
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontWeight = FontWeight.Bold,
                                color = Slate900
                            ),
                            maxLines = 1
                        )
                        Text(
                            text = BusinessInfo.TAGLINE,
                            style = MaterialTheme.typography.labelSmall.copy(color = Slate500),
                            maxLines = 1
                        )
                    }
                }

                // Right Actions: Search, Account, Cart (with badge), Hamburger Menu
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = {
                            searchExpanded = !searchExpanded
                            if (currentPage != AppPage.SHOP) onNavigate(AppPage.SHOP)
                        },
                        modifier = Modifier.testTag("header_search_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Search,
                            contentDescription = stringResource(R.string.cd_search),
                            tint = if (searchExpanded) BrandBlue else Slate800
                        )
                    }

                    IconButton(
                        onClick = {
                            menuExpanded = false
                            onNavigate(if (isLoggedIn) AppPage.ACCOUNT else AppPage.LOGIN)
                        },
                        modifier = Modifier.testTag("header_account_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Person,
                            contentDescription = stringResource(R.string.cd_account),
                            tint = if (currentPage == AppPage.ACCOUNT || currentPage == AppPage.LOGIN) BrandBlue else Slate800
                        )
                    }

                    Box {
                        IconButton(
                            onClick = onCartClick,
                            modifier = Modifier.testTag("header_cart_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.ShoppingCart,
                                contentDescription = stringResource(R.string.cd_cart),
                                tint = Slate800
                            )
                        }
                        if (cartCount > 0) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(top = 6.dp, end = 6.dp)
                                    .size(18.dp)
                                    .clip(CircleShape)
                                    .background(BrandBlue),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = cartCount.toString(),
                                    color = SurfaceWhite,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }

                    IconButton(
                        onClick = { menuExpanded = !menuExpanded },
                        modifier = Modifier.testTag("header_menu_button")
                    ) {
                        Icon(
                            imageVector = if (menuExpanded) Icons.Filled.Close else Icons.Filled.Menu,
                            contentDescription = stringResource(R.string.cd_menu),
                            tint = Slate800
                        )
                    }
                }
            }

            // Expandable Search Bar (exact website behavior)
            AnimatedVisibility(visible = searchExpanded) {
                Column {
                    HorizontalDivider(color = Slate100)
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = {
                            onSearchChange(it)
                            if (currentPage != AppPage.SHOP) onNavigate(AppPage.SHOP)
                        },
                        placeholder = { Text("Search for printers, accessories, brands...") },
                        leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null, tint = Slate400) },
                        trailingIcon = {
                            if (searchQuery.isNotEmpty()) {
                                IconButton(onClick = { onSearchChange("") }) {
                                    Icon(Icons.Filled.Close, contentDescription = "Clear search", tint = Slate400)
                                }
                            }
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = BrandBlue,
                            unfocusedBorderColor = BrandBlue200
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 10.dp)
                            .testTag("header_search_input")
                    )
                }
            }

            // Expandable Mobile Navigation Drawer (exact 7 links from NAV_ITEMS)
            AnimatedVisibility(visible = menuExpanded) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(SurfaceWhite)
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    HorizontalDivider(color = Slate100)
                    Spacer(Modifier.height(6.dp))
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = {
                            onSearchChange(it)
                            if (currentPage != AppPage.SHOP) onNavigate(AppPage.SHOP)
                        },
                        placeholder = { Text("Search products...") },
                        leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null, tint = Slate400) },
                        singleLine = true,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 8.dp)
                    )
                    drawerNavItems.forEach { item ->
                        val active = currentPage == item
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (active) BrandSoft else Color.Transparent)
                                .clickable {
                                    menuExpanded = false
                                    onNavigate(item)
                                }
                                .padding(horizontal = 12.dp, vertical = 12.dp)
                                .testTag("drawer_nav_${item.route}"),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = item.label,
                                style = MaterialTheme.typography.titleSmall.copy(
                                    color = if (active) BrandBlue else Slate800,
                                    fontWeight = if (active) FontWeight.Bold else FontWeight.Medium
                                )
                            )
                        }
                    }
                }
            }

            HorizontalDivider(color = BrandBlue.copy(alpha = 0.1f))
        }
    }
}

/**
 * Exact ProductCard matching `ProductCard` in `site-ui.jsx`.
 */
@Composable
fun ProductCard(
    product: Product,
    isWishlisted: Boolean,
    onAddToCart: () -> Unit,
    onViewDetails: () -> Unit,
    onRequestQuote: () -> Unit,
    onToggleWishlist: () -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier
            .fillMaxWidth()
            .clickable { onViewDetails() }
            .testTag("product_card_${product.id}"),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
        elevation = CardDefaults.cardElevation(defaultElevation = 3.dp),
        border = BorderStroke(1.dp, Slate200.copy(alpha = 0.85f))
    ) {
        Column {
            // Product Image with Featured, % OFF, and Wishlist Heart overlays
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(210.dp)
                    .background(Slate100)
            ) {
                Image(
                    painter = painterResource(id = product.drawableRes()),
                    contentDescription = product.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.matchParentSize()
                )

                // Featured pill (top-left)
                if (product.featured) {
                    Surface(
                        color = BrandBlue,
                        shape = RoundedCornerShape(50),
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(12.dp)
                    ) {
                        Text(
                            text = "Featured",
                            color = SurfaceWhite,
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                }

                // Discount pill (bottom-left)
                if (product.discountPercent > 0) {
                    Surface(
                        color = DangerRed,
                        shape = RoundedCornerShape(50),
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(12.dp)
                    ) {
                        Text(
                            text = "${product.discountPercent}% OFF",
                            color = SurfaceWhite,
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                }

                // Wishlist heart (top-right)
                Surface(
                    shape = CircleShape,
                    color = SurfaceWhite.copy(alpha = 0.94f),
                    shadowElevation = 2.dp,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(12.dp)
                        .size(40.dp)
                ) {
                    IconButton(
                        onClick = onToggleWishlist,
                        modifier = Modifier.testTag("wishlist_btn_${product.id}")
                    ) {
                        Icon(
                            imageVector = if (isWishlisted) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                            contentDescription = stringResource(R.string.cd_wishlist),
                            tint = if (isWishlisted) DangerRed else Slate400,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }

            // Card Content
            Column(modifier = Modifier.padding(18.dp)) {
                // Rating row
                Row(verticalAlignment = Alignment.CenterVertically) {
                    repeat(5) { idx ->
                        val filled = idx < product.rating.toInt()
                        Icon(
                            imageVector = Icons.Filled.Star,
                            contentDescription = null,
                            tint = if (filled) StarYellow else Slate200,
                            modifier = Modifier.size(15.dp)
                        )
                    }
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "(${product.reviews})",
                        style = MaterialTheme.typography.bodySmall.copy(color = Slate500)
                    )
                }

                Spacer(Modifier.height(6.dp))

                Text(
                    text = product.name,
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontWeight = FontWeight.Bold,
                        color = Slate900
                    ),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )

                Spacer(Modifier.height(8.dp))

                // Price + original strikethrough
                Row(
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = formatInr(product.price),
                        style = MaterialTheme.typography.headlineSmall.copy(
                            fontWeight = FontWeight.ExtraBold,
                            color = Slate800
                        )
                    )
                    if (product.originalPrice > product.price) {
                        Text(
                            text = formatInr(product.originalPrice),
                            style = MaterialTheme.typography.bodySmall.copy(
                                color = Slate400,
                                textDecoration = TextDecoration.LineThrough
                            )
                        )
                    }
                }

                Spacer(Modifier.height(8.dp))

                // Stock indicator
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (product.inStock) {
                        PulsingDot(color = SuccessGreen)
                    }
                    Text(
                        text = if (product.inStock) "In stock - ready to dispatch" else "Out of stock - request a quote",
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontWeight = FontWeight.Medium,
                            color = if (product.inStock) SuccessGreen else WarningText
                        )
                    )
                }

                Spacer(Modifier.height(14.dp))

                // Add to Cart button
                Button(
                    onClick = onAddToCart,
                    enabled = product.inStock,
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = BrandBlue,
                        contentColor = SurfaceWhite,
                        disabledContainerColor = Slate200,
                        disabledContentColor = Slate500
                    ),
                    contentPadding = PaddingValues(vertical = 12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("add_to_cart_${product.id}")
                ) {
                    Icon(
                        imageVector = Icons.Filled.ShoppingCart,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = if (product.inStock) "Add to Cart" else "Currently Unavailable",
                        style = MaterialTheme.typography.labelLarge
                    )
                }

                Spacer(Modifier.height(8.dp))

                // Get Quote button (soft blue matching website)
                OutlinedButton(
                    onClick = onRequestQuote,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, BrandBlue100),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = BrandSoft,
                        contentColor = BrandBlueDark
                    ),
                    contentPadding = PaddingValues(vertical = 12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("get_quote_${product.id}")
                ) {
                    Text(
                        text = "Get Quote",
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            }
        }
    }
}

/**
 * Floating WhatsApp + Call CTAs matching `StickyBusinessCTA` on the website.
 */
@Composable
fun StickyBusinessCta(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(10.dp),
        horizontalAlignment = Alignment.End
    ) {
        Surface(
            onClick = { openExternalUrl(context, BusinessInfo.whatsappUri()) },
            shape = CircleShape,
            color = WhatsAppGreen,
            shadowElevation = 6.dp,
            modifier = Modifier
                .size(52.dp)
                .testTag("sticky_whatsapp_cta")
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Outlined.Chat,
                    contentDescription = stringResource(R.string.cd_whatsapp),
                    tint = SurfaceWhite,
                    modifier = Modifier.size(24.dp)
                )
            }
        }
        Surface(
            onClick = { openPhoneDialer(context) },
            shape = CircleShape,
            color = BrandBlue,
            shadowElevation = 6.dp,
            modifier = Modifier
                .size(52.dp)
                .testTag("sticky_call_cta")
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Filled.Call,
                    contentDescription = stringResource(R.string.cd_call),
                    tint = SurfaceWhite,
                    modifier = Modifier.size(24.dp)
                )
            }
        }
    }
}

/**
 * Dark Gray-900 Footer matching `Footer` in `site-ui.jsx`.
 */
@Composable
fun MbFooter(
    isLoggedIn: Boolean,
    onNavigate: (AppPage) -> Unit
) {
    val context = LocalContext.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(Gray900)
            .padding(horizontal = 20.dp, vertical = 36.dp)
    ) {
        // Brand block
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(BrandBlue),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "MB",
                    color = SurfaceWhite,
                    fontFamily = OutfitFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp
                )
            }
            Spacer(Modifier.width(12.dp))
            Column {
                Text(
                    text = "MB Infoware",
                    color = SurfaceWhite,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                )
                Text(
                    text = "Since 1995",
                    color = Slate400,
                    style = MaterialTheme.typography.labelSmall
                )
            }
        }

        Spacer(Modifier.height(12.dp))
        Text(
            text = "Your trusted partner for premium tech solutions for nearly 30 years.",
            color = Slate400,
            style = MaterialTheme.typography.bodySmall
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = "Printers, accessories, consumables, quotes, and service support from one place.",
            color = Slate500,
            style = MaterialTheme.typography.bodySmall
        )

        Spacer(Modifier.height(24.dp))

        // Quick Links + Support columns
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("Quick Links", color = SurfaceWhite, style = MaterialTheme.typography.titleSmall)
                FooterLink("About Us") { onNavigate(AppPage.ABOUT) }
                FooterLink("Shop") { onNavigate(AppPage.SHOP) }
                FooterLink("Service") { onNavigate(AppPage.SERVICE) }
                FooterLink("Contact") { onNavigate(AppPage.CONTACT) }
                FooterLink("My Account") { onNavigate(if (isLoggedIn) AppPage.ACCOUNT else AppPage.LOGIN) }
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("Support", color = SurfaceWhite, style = MaterialTheme.typography.titleSmall)
                FooterLink("Track Order") { onNavigate(AppPage.TRACK_ORDER) }
                FooterLink("Raise Service Ticket") { onNavigate(AppPage.SERVICE) }
                FooterLink("FAQ") { onNavigate(AppPage.FAQ) }
                FooterLink("WhatsApp Support") { openExternalUrl(context, BusinessInfo.whatsappUri()) }
                FooterLink("Call Support") { openPhoneDialer(context) }
            }
        }

        Spacer(Modifier.height(24.dp))
        Text("Contact Us", color = SurfaceWhite, style = MaterialTheme.typography.titleSmall)
        Spacer(Modifier.height(10.dp))

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.clickable { openPhoneDialer(context) }
            ) {
                Icon(Icons.Outlined.Phone, contentDescription = null, tint = BrandBlue300, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(8.dp))
                Text(BusinessInfo.PHONE, color = Slate400, style = MaterialTheme.typography.bodySmall)
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.clickable { openEmailClient(context) }
            ) {
                Icon(Icons.Outlined.Email, contentDescription = null, tint = BrandBlue300, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(8.dp))
                Text(BusinessInfo.EMAIL, color = Slate400, style = MaterialTheme.typography.bodySmall)
            }
            Row(verticalAlignment = Alignment.Top) {
                Icon(Icons.Outlined.LocationOn, contentDescription = null, tint = BrandBlue300, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(8.dp))
                Text(BusinessInfo.LOCATION, color = Slate400, style = MaterialTheme.typography.bodySmall)
            }
        }

        Spacer(Modifier.height(24.dp))
        HorizontalDivider(color = Slate800)
        Spacer(Modifier.height(16.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.Shield, contentDescription = null, tint = BrandBlue300, modifier = Modifier.size(15.dp))
                Spacer(Modifier.width(5.dp))
                Text("100% Secure", color = Slate400, style = MaterialTheme.typography.labelSmall)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.Verified, contentDescription = null, tint = BrandBlue300, modifier = Modifier.size(15.dp))
                Spacer(Modifier.width(5.dp))
                Text("Genuine Products", color = Slate400, style = MaterialTheme.typography.labelSmall)
            }
        }

        Spacer(Modifier.height(10.dp))
        Text(
            text = "© 2026 MB Infoware. All rights reserved. | Smart Tech. Trusted Since 1995.",
            color = Slate500,
            style = MaterialTheme.typography.labelSmall
        )
        Spacer(Modifier.height(64.dp))
    }
}

@Composable
private fun FooterLink(text: String, onClick: () -> Unit) {
    Text(
        text = text,
        color = Slate400,
        style = MaterialTheme.typography.bodySmall,
        modifier = Modifier
            .clickable { onClick() }
            .padding(vertical = 2.dp)
    )
}
