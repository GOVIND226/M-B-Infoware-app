package com.mbinfoware.app.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.SupportAgent
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mbinfoware.app.R
import com.mbinfoware.app.data.model.AppPage
import com.mbinfoware.app.data.model.BusinessInfo
import com.mbinfoware.app.data.model.PincodeServiceabilityStatus
import com.mbinfoware.app.data.model.Product
import com.mbinfoware.app.data.remoteconfig.HomepageSectionKey
import com.mbinfoware.app.ui.components.BlinkitProductCard
import com.mbinfoware.app.ui.components.MbFooter
import com.mbinfoware.app.ui.components.StorefrontPromoBannerCard
import com.mbinfoware.app.ui.remoteconfig.HeroCopyUiModel
import com.mbinfoware.app.ui.remoteconfig.StorefrontConfigUiState
import com.mbinfoware.app.ui.remoteconfig.StorefrontThemePalette
import com.mbinfoware.app.ui.theme.BorderHairline
import com.mbinfoware.app.ui.theme.InkMuted
import com.mbinfoware.app.ui.viewmodel.StoreUiState

/**
 * Spacious, refined, website-inspired Home Screen connected to validated remote configuration:
 * - Dynamic visibility & ordering of fixed existing sections via [HomepageSectionKey]
 * - Hardened Coil remote promotional / scheduled campaign banner ([StorefrontPromoBannerCard])
 * - Remote hero & support copy with guaranteed M B Infoware fallback defaults
 * - Live Surendranagar hyperlocal coverage strip & wishlist controls
 */
@Composable
fun HomeScreen(
    state: StoreUiState,
    onNavigate: (AppPage, String?) -> Unit,
    onOpenProduct: (Product) -> Unit,
    onIncrementCart: (Product) -> Unit,
    onDecrementCart: (String) -> Unit,
    onToggleWishlist: (String) -> Unit,
    remoteConfig: StorefrontConfigUiState = StorefrontConfigUiState.DEFAULT
) {
    val featured = remember(state.products) {
        state.products.filter { it.featured }.ifEmpty { state.products.take(4) }
    }
    val featuredRows = remember(featured) { featured.chunked(2) }
    var visible by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        visible = true
    }

    val palette = remoteConfig.themePalette
    val flags = remoteConfig.featureFlags
    val activePinToCheck = state.primaryAddress?.pincode?.ifBlank { null }
        ?: state.detectedLocation?.pincode?.ifBlank { null }
    val showOutsideZoneBanner = activePinToCheck != null &&
        state.serviceAreaConfig.evaluatePincode(activePinToCheck).status == PincodeServiceabilityStatus.OUT_OF_ZONE

    val visibleSections = remember(remoteConfig.homepageSections, remoteConfig.promoBanner.isVisible) {
        remoteConfig.homepageSections.filter { section ->
            section != HomepageSectionKey.PROMO_BANNER || remoteConfig.promoBanner.isVisible
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.background)
            .testTag("home_sections_list"),
        contentPadding = PaddingValues(top = 18.dp, bottom = if (state.cartCount > 0) 114.dp else 84.dp)
    ) {
        if (showOutsideZoneBanner) {
            item(key = "local_coverage_notice", contentType = "coverage_notice") {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = palette.primarySoft,
                    border = BorderStroke(1.dp, palette.primaryBorder),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 18.dp, end = 18.dp, bottom = 16.dp)
                        .testTag("home_local_coverage_strip")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 11.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Filled.LocationOn,
                            contentDescription = null,
                            tint = palette.primary,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = state.serviceAreaConfig.serviceSummaryBanner,
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = palette.textPrimary
                        )
                    }
                }
            }
        }

        visibleSections.forEachIndexed { index, section ->
            val sectionBottomSpacing = if (index < visibleSections.lastIndex) 24.dp else 0.dp
            when (section) {
                HomepageSectionKey.PROMO_BANNER -> {
                    item(
                        key = section.wireValue,
                        contentType = "promo_banner"
                    ) {
                        Box(modifier = Modifier.padding(bottom = sectionBottomSpacing)) {
                            StorefrontPromoBannerCard(
                                banner = remoteConfig.promoBanner,
                                isOffline = remoteConfig.isOffline,
                                onNavigate = onNavigate
                            )
                        }
                    }
                }

                HomepageSectionKey.WELCOME_HERO -> {
                    item(
                        key = section.wireValue,
                        contentType = "welcome_hero"
                    ) {
                        Box(modifier = Modifier.padding(bottom = sectionBottomSpacing)) {
                            HomeWelcomeHeroSection(
                                visible = visible,
                                hero = remoteConfig.hero,
                                palette = palette,
                                quoteRequestsEnabled = flags.quoteRequestsEnabled,
                                onNavigate = onNavigate
                            )
                        }
                    }
                }

                HomepageSectionKey.CATEGORIES -> {
                    item(
                        key = section.wireValue,
                        contentType = "categories"
                    ) {
                        Box(modifier = Modifier.padding(bottom = sectionBottomSpacing)) {
                            HomeCategoriesSection(
                                palette = palette,
                                onNavigate = onNavigate
                            )
                        }
                    }
                }

                HomepageSectionKey.FEATURED_PRODUCTS -> {
                    item(
                        key = section.wireValue,
                        contentType = "featured_header"
                    ) {
                        HomeFeaturedProductsHeader(
                            palette = palette,
                            onNavigate = onNavigate,
                            modifier = Modifier.padding(
                                bottom = if (featuredRows.isEmpty()) sectionBottomSpacing else 14.dp
                            )
                        )
                    }
                    itemsIndexed(
                        items = featuredRows,
                        key = { _, pair -> "featured_row_${pair.joinToString("_") { it.id }}" },
                        contentType = { _, _ -> "featured_product_row" }
                    ) { rowIndex, pair ->
                        val rowBottomPadding = if (rowIndex < featuredRows.lastIndex) {
                            12.dp
                        } else {
                            12.dp + sectionBottomSpacing
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(
                                    start = 18.dp,
                                    end = 18.dp,
                                    bottom = rowBottomPadding
                                ),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            pair.forEach { product ->
                                BlinkitProductCard(
                                    product = product,
                                    quantityInCart = state.cartQuantityFor(product.id),
                                    isWishlisted = product.id in state.wishlistIds,
                                    onOpenDetail = { onOpenProduct(product) },
                                    onIncrement = { onIncrementCart(product) },
                                    onDecrement = { onDecrementCart(product.id) },
                                    onToggleWishlist = { onToggleWishlist(product.id) },
                                    wishlistEnabled = flags.wishlistEnabled,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            if (pair.size == 1) Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }

                HomepageSectionKey.SUPPORT_CARD -> {
                    item(
                        key = section.wireValue,
                        contentType = "support_card"
                    ) {
                        Box(modifier = Modifier.padding(bottom = sectionBottomSpacing)) {
                            HomeSupportCardSection(
                                hero = remoteConfig.hero,
                                palette = palette
                            )
                        }
                    }
                }

                HomepageSectionKey.FOOTER -> {
                    item(
                        key = section.wireValue,
                        contentType = "footer"
                    ) {
                        Box(modifier = Modifier.padding(bottom = sectionBottomSpacing)) {
                            MbFooter(onNavigate = { onNavigate(it, null) })
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HomeWelcomeHeroSection(
    visible: Boolean,
    hero: HeroCopyUiModel,
    palette: StorefrontThemePalette,
    quoteRequestsEnabled: Boolean,
    onNavigate: (AppPage, String?) -> Unit
) {
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(320)) + slideInVertically(tween(320)) { 24 }
    ) {
        Card(
            shape = RoundedCornerShape(24.dp),
            colors = CardDefaults.cardColors(containerColor = palette.surface),
            border = BorderStroke(1.dp, BorderHairline),
            elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp)
                .testTag("home_section_welcome_hero")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(palette.surface)
                    .padding(22.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(50),
                    color = palette.primarySoft,
                    border = BorderStroke(1.dp, palette.primaryBorder)
                ) {
                    Text(
                        text = hero.badgeText,
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = palette.primary,
                        modifier = Modifier
                            .padding(horizontal = 12.dp, vertical = 5.dp)
                            .testTag("home_hero_badge")
                    )
                }
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = hero.headline,
                    style = MaterialTheme.typography.headlineMedium.copy(
                        fontWeight = FontWeight.ExtraBold,
                        lineHeight = 34.sp,
                        letterSpacing = (-0.5).sp
                    ),
                    color = palette.textPrimary,
                    modifier = Modifier.testTag("home_hero_headline")
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = hero.subtitle,
                    style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 22.sp),
                    color = palette.textSecondary,
                    modifier = Modifier.testTag("home_hero_subtitle")
                )

                Spacer(modifier = Modifier.height(20.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Button(
                        onClick = { onNavigate(AppPage.SHOP, "All") },
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = palette.primary,
                            contentColor = Color.White
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .height(50.dp)
                            .testTag("home_shop_now_button")
                    ) {
                        Text(
                            text = hero.primaryCtaLabel,
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null, modifier = Modifier.size(17.dp))
                    }

                    if (quoteRequestsEnabled) {
                        val safeSecondaryLabel = if (hero.secondaryCtaLabel.contains("Repair", ignoreCase = true) ||
                            hero.secondaryCtaLabel.contains("Service", ignoreCase = true)
                        ) {
                            "Bulk Quotes"
                        } else {
                            hero.secondaryCtaLabel
                        }
                        OutlinedButton(
                            onClick = { onNavigate(AppPage.CONTACT, null) },
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.2.dp, palette.primaryBorder),
                            colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = palette.surface,
                                contentColor = palette.primary
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .height(50.dp)
                                .testTag("home_bulk_quotes_button")
                        ) {
                            Icon(Icons.Filled.SupportAgent, contentDescription = null, modifier = Modifier.size(17.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = safeSecondaryLabel,
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HomeCategoriesSection(
    palette: StorefrontThemePalette,
    onNavigate: (AppPage, String?) -> Unit
) {
    Column(
        modifier = Modifier
            .padding(horizontal = 18.dp)
            .testTag("home_section_categories")
    ) {
        Text(
            text = "What do you need today?",
            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.ExtraBold),
            color = palette.textPrimary
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = "Tap any category below to get started",
            style = MaterialTheme.typography.bodySmall,
            color = InkMuted
        )
        Spacer(modifier = Modifier.height(14.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            SimpleCategoryTile(
                title = "Printers",
                subtitle = "HP & Canon",
                imageRes = R.drawable.hp_printer,
                palette = palette,
                onClick = { onNavigate(AppPage.SHOP, "Printers") },
                modifier = Modifier.weight(1f).testTag("category_tile_printers")
            )
            SimpleCategoryTile(
                title = "Toner & Ink",
                subtitle = "Quick Refills",
                imageRes = R.drawable.toner_banner,
                palette = palette,
                onClick = { onNavigate(AppPage.SHOP, "Toner & Ink") },
                modifier = Modifier.weight(1f).testTag("category_tile_toner")
            )
        }

        Spacer(modifier = Modifier.height(12.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            SimpleCategoryTile(
                title = "Accessories",
                subtitle = "Chargers & Mice",
                imageRes = R.drawable.dell_charger,
                palette = palette,
                onClick = { onNavigate(AppPage.SHOP, "Accessories") },
                modifier = Modifier.weight(1f).testTag("category_tile_accessories")
            )
            SimpleCategoryTile(
                title = "Bulk & B2B",
                subtitle = "GIDC, Schools & Offices",
                imageRes = R.drawable.printers_banner,
                palette = palette,
                onClick = { onNavigate(AppPage.CONTACT, null) },
                modifier = Modifier.weight(1f).testTag("category_tile_b2b")
            )
        }
    }
}

@Composable
private fun HomeFeaturedProductsHeader(
    palette: StorefrontThemePalette,
    onNavigate: (AppPage, String?) -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 18.dp)
            .testTag("home_section_featured_products"),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column {
            Text(
                text = "Popular Products",
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.ExtraBold),
                color = palette.textPrimary
            )
            Text(
                text = "Tap Add to Cart to order quickly",
                style = MaterialTheme.typography.bodySmall,
                color = InkMuted
            )
        }
        Surface(
            shape = RoundedCornerShape(50),
            color = palette.primarySoft,
            modifier = Modifier
                .clip(RoundedCornerShape(50))
                .clickable { onNavigate(AppPage.SHOP, "All") }
                .testTag("home_see_all_button")
        ) {
            Text(
                text = "See all",
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                color = palette.primary,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
            )
        }
    }
}

@Composable
private fun HomeSupportCardSection(
    hero: HeroCopyUiModel,
    palette: StorefrontThemePalette
) {
    val context = LocalContext.current
    Card(
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = palette.primarySoft),
        border = BorderStroke(1.dp, palette.primaryBorder),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 18.dp)
            .testTag("home_section_support_card")
    ) {
        Column(modifier = Modifier.padding(20.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(
                    shape = CircleShape,
                    color = palette.surface,
                    modifier = Modifier.size(42.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Filled.SupportAgent,
                            contentDescription = null,
                            tint = palette.primary,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column {
                    Text(
                        text = hero.supportTitle,
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = palette.textPrimary,
                        modifier = Modifier.testTag("home_support_title")
                    )
                    Text(
                        text = hero.supportSubtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.textSecondary,
                        modifier = Modifier.testTag("home_support_subtitle")
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = {
                        runCatching {
                            context.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:${BusinessInfo.PHONE_RAW}")))
                        }
                    },
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = palette.primary, contentColor = Color.White),
                    modifier = Modifier.weight(1f).height(48.dp)
                ) {
                    Icon(Icons.Filled.Call, contentDescription = null, modifier = Modifier.size(17.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Call Us Now", fontWeight = FontWeight.Bold)
                }

                OutlinedButton(
                    onClick = {
                        runCatching {
                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/${BusinessInfo.WHATSAPP_NUMBER}")))
                        }
                    },
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, palette.primaryBorder),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = palette.surface,
                        contentColor = palette.secondary
                    ),
                    modifier = Modifier.weight(1f).height(48.dp)
                ) {
                    Text("WhatsApp", fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun SimpleCategoryTile(
    title: String,
    subtitle: String,
    imageRes: Int,
    palette: StorefrontThemePalette,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = palette.surface),
        border = BorderStroke(1.dp, BorderHairline),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        modifier = modifier
            .clip(RoundedCornerShape(20.dp))
            .clickable { onClick() }
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            horizontalAlignment = Alignment.Start
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(90.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(palette.background),
                contentAlignment = Alignment.Center
            ) {
                Image(
                    painter = painterResource(id = imageRes),
                    contentDescription = title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }
            Spacer(modifier = Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = palette.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = InkMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = null,
                    tint = palette.accent,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}
