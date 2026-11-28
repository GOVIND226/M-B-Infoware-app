package com.mbinfoware.app.ui.screens

import androidx.annotation.DrawableRes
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.HeadsetMic
import androidx.compose.material.icons.filled.LocalShipping
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.PhoneInTalk
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.outlined.Email
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.Phone
import androidx.compose.material.icons.outlined.Schedule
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mbinfoware.app.R
import com.mbinfoware.app.data.model.AppPage
import com.mbinfoware.app.data.model.BusinessInfo
import com.mbinfoware.app.data.model.Product
import com.mbinfoware.app.ui.components.MbFooter
import com.mbinfoware.app.ui.components.ProductCard
import com.mbinfoware.app.ui.components.PulsingDot
import com.mbinfoware.app.ui.components.openEmailClient
import com.mbinfoware.app.ui.components.openExternalUrl
import com.mbinfoware.app.ui.components.openPhoneDialer
import com.mbinfoware.app.ui.theme.BrandBlue
import com.mbinfoware.app.ui.theme.BrandBlue100
import com.mbinfoware.app.ui.theme.BrandBlue200
import com.mbinfoware.app.ui.theme.BrandBlue300
import com.mbinfoware.app.ui.theme.BrandBlueDark
import com.mbinfoware.app.ui.theme.BrandBlueLight
import com.mbinfoware.app.ui.theme.BrandSoft
import com.mbinfoware.app.ui.theme.Slate200
import com.mbinfoware.app.ui.theme.Slate300
import com.mbinfoware.app.ui.theme.Slate50
import com.mbinfoware.app.ui.theme.Slate500
import com.mbinfoware.app.ui.theme.Slate600
import com.mbinfoware.app.ui.theme.Slate700
import com.mbinfoware.app.ui.theme.Slate900
import com.mbinfoware.app.ui.theme.Slate950
import com.mbinfoware.app.ui.theme.SuccessGreen
import com.mbinfoware.app.ui.theme.SuccessSoft
import com.mbinfoware.app.ui.theme.SuccessText
import com.mbinfoware.app.ui.theme.SurfaceWhite
import com.mbinfoware.app.ui.theme.WarningAmber
import com.mbinfoware.app.ui.theme.cyberGridBackground

@Composable
fun HomeScreen(
    products: List<Product>,
    wishlist: Set<Int>,
    isLoggedIn: Boolean,
    onNavigate: (AppPage) -> Unit,
    onCategoryClick: (String) -> Unit,
    onAddToCart: (Product) -> Unit,
    onViewProduct: (Product) -> Unit,
    onRequestQuote: (Product) -> Unit,
    onToggleWishlist: (Int) -> Unit
) {
    val featuredProducts = products.filter { it.featured }.ifEmpty { products }.take(4)

    LazyColumn(
        modifier = Modifier
            .fillMaxWidth()
            .background(SurfaceWhite)
            .testTag("home_screen")
    ) {
        item {
            HeroSection(
                onShopClick = { onNavigate(AppPage.SHOP) },
                onServiceClick = { onNavigate(AppPage.SERVICE) }
            )
        }
        item { TrustSection() }
        item { CategorySection(onCategoryClick = onCategoryClick) }
        item { BusinessHighlightsSection() }
        item {
            FeaturedProductsSection(
                products = featuredProducts,
                wishlist = wishlist,
                onAddToCart = onAddToCart,
                onViewProduct = onViewProduct,
                onRequestQuote = onRequestQuote,
                onToggleWishlist = onToggleWishlist
            )
        }
        item { TestimonialsSection() }
        item { VisitSection(onNavigate = onNavigate) }
        item { TimelineSection() }
        item { MbFooter(isLoggedIn = isLoggedIn, onNavigate = onNavigate) }
    }
}

@Composable
private fun HeroSection(
    onShopClick: () -> Unit,
    onServiceClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .cyberGridBackground()
            .padding(horizontal = 20.dp, vertical = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Trusted pill badge
        Surface(
            color = BrandBlue100.copy(alpha = 0.92f),
            shape = RoundedCornerShape(50),
            border = BorderStroke(1.dp, BrandBlue200),
            shadowElevation = 1.dp
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
            ) {
                PulsingDot(color = BrandBlue)
                Text(
                    text = stringResource(R.string.hero_badge),
                    style = MaterialTheme.typography.labelMedium.copy(
                        color = BrandBlueDark,
                        fontWeight = FontWeight.Bold
                    )
                )
            }
        }

        Spacer(Modifier.height(20.dp))

        // Main Headline
        Text(
            text = buildAnnotatedString {
                append(stringResource(R.string.hero_title_prefix))
                append("\n")
                withStyle(SpanStyle(color = BrandBlue)) {
                    append(stringResource(R.string.hero_title_highlight))
                }
            },
            style = MaterialTheme.typography.displayLarge.copy(color = Slate900),
            textAlign = TextAlign.Center
        )

        Spacer(Modifier.height(16.dp))

        Text(
            text = stringResource(R.string.hero_subtitle),
            style = MaterialTheme.typography.bodyLarge.copy(color = Slate700),
            textAlign = TextAlign.Center
        )

        Spacer(Modifier.height(24.dp))

        // Primary & Secondary CTAs
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Button(
                onClick = onShopClick,
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(containerColor = BrandBlue),
                contentPadding = PaddingValues(vertical = 16.dp),
                elevation = ButtonDefaults.buttonElevation(defaultElevation = 4.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("hero_shop_button")
            ) {
                Text(
                    text = stringResource(R.string.cta_shop_products),
                    style = MaterialTheme.typography.titleMedium.copy(color = SurfaceWhite, fontWeight = FontWeight.Bold)
                )
            }

            OutlinedButton(
                onClick = onServiceClick,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.5.dp, BrandBlue.copy(alpha = 0.25f)),
                colors = ButtonDefaults.outlinedButtonColors(
                    containerColor = SurfaceWhite,
                    contentColor = BrandBlueDark
                ),
                contentPadding = PaddingValues(vertical = 16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("hero_service_button")
            ) {
                Text(
                    text = stringResource(R.string.cta_book_service),
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                )
            }
        }

        Spacer(Modifier.height(24.dp))

        // 3 Glass Highlight Pills
        val bullets = listOf(
            "Genuine product sourcing with guided buying help",
            "Fast quote handling for offices, schools, and bulk orders",
            "Store support from Surendranagar, Gujarat"
        )
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            bullets.forEach { text ->
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
                    border = BorderStroke(1.dp, Slate200),
                    elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = text,
                        style = MaterialTheme.typography.titleSmall.copy(color = Slate900),
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp)
                    )
                }
            }
        }
    }
}

private data class TrustBadgeData(val icon: ImageVector, val title: String, val desc: String)

@Composable
private fun TrustSection() {
    val context = LocalContext.current
    val badges = listOf(
        TrustBadgeData(Icons.Filled.EmojiEvents, "Nearly 30 Years of Experience", "Serving customers since 1995"),
        TrustBadgeData(Icons.Filled.VerifiedUser, "Genuine Product Focus", "Carefully sourced business and home tech"),
        TrustBadgeData(Icons.Filled.LocalShipping, "Fast Dispatch on In-Stock Items", "Clear delivery guidance before checkout"),
        TrustBadgeData(Icons.Filled.HeadsetMic, "Helpful After-Sales Support", "Quotes, service requests, and guidance")
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(SurfaceWhite)
            .padding(horizontal = 20.dp, vertical = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = "Why You Should Trust Us",
            style = MaterialTheme.typography.headlineLarge.copy(color = Slate900),
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = "Built on reliability, service, and long-term customer relationships.",
            style = MaterialTheme.typography.bodyLarge.copy(color = Slate600),
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(24.dp))

        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            badges.forEach { badge ->
                Card(
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
                    border = BorderStroke(1.dp, BrandBlue100),
                    elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(18.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(54.dp)
                                .shadow(4.dp, RoundedCornerShape(16.dp))
                                .clip(RoundedCornerShape(16.dp))
                                .background(BrandBlue),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(badge.icon, contentDescription = null, tint = SurfaceWhite, modifier = Modifier.size(28.dp))
                        }
                        Spacer(Modifier.width(16.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = badge.title,
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold, color = Slate900)
                            )
                            Spacer(Modifier.height(3.dp))
                            Text(
                                text = badge.desc,
                                style = MaterialTheme.typography.bodyMedium.copy(color = Slate600)
                            )
                        }
                    }
                }
            }

            // Support Advice CTA Card
            Card(
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
                border = BorderStroke(1.5.dp, Slate200),
                elevation = CardDefaults.cardElevation(defaultElevation = 3.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable {
                        openExternalUrl(
                            context,
                            BusinessInfo.whatsappUri("Hello MB Infoware, I need help choosing a product.")
                        )
                    }
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(
                        modifier = Modifier
                            .size(54.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(SuccessSoft),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Filled.PhoneInTalk, contentDescription = null, tint = SuccessGreen, modifier = Modifier.size(28.dp))
                    }
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = "NEED ADVICE?",
                        style = MaterialTheme.typography.labelMedium.copy(color = SuccessText, letterSpacing = 1.sp)
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "Talk to MB Infoware",
                        style = MaterialTheme.typography.titleLarge.copy(color = Slate900)
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "Need help choosing the right model? Our team can guide you.",
                        style = MaterialTheme.typography.bodyMedium.copy(color = Slate600),
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = "Chat on WhatsApp →",
                        style = MaterialTheme.typography.labelLarge.copy(color = SuccessText)
                    )
                }
            }
        }
    }
}

private data class CategoryTile(
    val name: String,
    @DrawableRes val imageRes: Int,
    val description: String,
    val tag: String
)

@Composable
private fun CategorySection(onCategoryClick: (String) -> Unit) {
    val categories = listOf(
        CategoryTile("Printers", R.drawable.printers_banner, "Ink tank, laser, and office printers", "printers"),
        CategoryTile("Laptop Accessories", R.drawable.accessories_banner, "Chargers, mice, keyboards, and daily essentials", "accessories"),
        CategoryTile("Toner & Ink", R.drawable.toner_banner, "Consumables and replacement supplies", "toner&ink")
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .cyberGridBackground()
            .padding(horizontal = 20.dp, vertical = 32.dp)
    ) {
        Text(
            text = "Shop by Category",
            style = MaterialTheme.typography.headlineLarge.copy(color = Slate900),
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(20.dp))

        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
            categories.forEach { cat ->
                Card(
                    onClick = { onCategoryClick(cat.tag) },
                    shape = RoundedCornerShape(24.dp),
                    colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
                    border = BorderStroke(1.5.dp, Slate200),
                    elevation = CardDefaults.cardElevation(defaultElevation = 4.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("category_card_${cat.tag}")
                ) {
                    Column {
                        Image(
                            painter = painterResource(id = cat.imageRes),
                            contentDescription = cat.name,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(190.dp)
                        )
                        Column(modifier = Modifier.padding(20.dp)) {
                            Text(
                                text = cat.name,
                                style = MaterialTheme.typography.headlineSmall.copy(color = Slate900)
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = cat.description,
                                style = MaterialTheme.typography.bodyMedium.copy(color = Slate600)
                            )
                            Spacer(Modifier.height(12.dp))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = "Explore Now",
                                    style = MaterialTheme.typography.labelLarge.copy(color = BrandBlue)
                                )
                                Spacer(Modifier.width(4.dp))
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                    contentDescription = null,
                                    tint = BrandBlue,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BusinessHighlightsSection() {
    val highlights = listOf(
        "For homes and offices" to "From one-room setups to multi-printer workplaces, MB Infoware helps match the right device to the real workload.",
        "Consumables and continuity" to "Toner, ink, accessories, and replacement essentials are presented as part of a complete operating setup, not an afterthought.",
        "Support after the sale" to "Quote requests, service tickets, and direct WhatsApp support make the post-purchase journey feel cared for."
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(Slate950)
            .padding(horizontal = 20.dp, vertical = 36.dp)
    ) {
        Text(
            text = "BUILT FOR LOCAL TRUST",
            style = MaterialTheme.typography.labelMedium.copy(
                color = BrandBlue300,
                letterSpacing = 2.sp
            )
        )
        Spacer(Modifier.height(10.dp))
        Text(
            text = "A storefront that feels dependable before the first call.",
            style = MaterialTheme.typography.headlineLarge.copy(color = SurfaceWhite)
        )
        Spacer(Modifier.height(12.dp))
        Text(
            text = "MB Infoware works best when our app reflects the same qualities as the business itself: clarity, trust, responsiveness, and practical guidance.",
            style = MaterialTheme.typography.bodyLarge.copy(color = Slate300)
        )

        Spacer(Modifier.height(22.dp))

        // 3 dark stat boxes
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            listOf(
                "1995" to "Year established",
                "B2B" to "Bulk quote friendly",
                "Local" to "Service-first"
            ).forEach { (stat, label) ->
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(16.dp))
                        .background(SurfaceWhite.copy(alpha = 0.06f))
                        .border(1.dp, SurfaceWhite.copy(alpha = 0.12f), RoundedCornerShape(16.dp))
                        .padding(14.dp)
                ) {
                    Text(
                        text = stat,
                        style = MaterialTheme.typography.headlineSmall.copy(color = BrandBlue300)
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelSmall.copy(color = Slate300)
                    )
                }
            }
        }

        Spacer(Modifier.height(18.dp))

        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            highlights.forEach { (title, text) ->
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(22.dp))
                        .background(SurfaceWhite.copy(alpha = 0.06f))
                        .border(1.dp, SurfaceWhite.copy(alpha = 0.12f), RoundedCornerShape(22.dp))
                        .padding(20.dp)
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleLarge.copy(color = SurfaceWhite)
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = text,
                        style = MaterialTheme.typography.bodyMedium.copy(color = Slate300)
                    )
                }
            }
        }
    }
}

@Composable
private fun FeaturedProductsSection(
    products: List<Product>,
    wishlist: Set<Int>,
    onAddToCart: (Product) -> Unit,
    onViewProduct: (Product) -> Unit,
    onRequestQuote: (Product) -> Unit,
    onToggleWishlist: (Int) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(SurfaceWhite)
            .padding(horizontal = 20.dp, vertical = 32.dp)
    ) {
        Text(
            text = "Featured Products",
            style = MaterialTheme.typography.headlineLarge.copy(color = Slate900),
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = "Handpicked premium tech for you",
            style = MaterialTheme.typography.bodyLarge.copy(color = Slate600),
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(22.dp))

        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
            products.forEach { product ->
                ProductCard(
                    product = product,
                    isWishlisted = wishlist.contains(product.id),
                    onAddToCart = { onAddToCart(product) },
                    onViewDetails = { onViewProduct(product) },
                    onRequestQuote = { onRequestQuote(product) },
                    onToggleWishlist = { onToggleWishlist(product.id) }
                )
            }
        }
    }
}

@Composable
private fun TestimonialsSection() {
    val stories = listOf(
        Triple(
            "Rajesh Patel",
            "Director, Patel & Sons Enterprises",
            "We have been sourcing all our office IT equipment from MB Infoware for the past 5 years. Their bulk pricing and prompt service are unmatched in Surendranagar."
        ),
        Triple(
            "Dr. Sneha Mehta",
            "Radiology & Diagnostic Clinic",
            "When our clinic printer broke down during busy evening hours, their repair team arranged an immediate on-site service ticket. Fast, professional, and transparent pricing without any hidden charges."
        ),
        Triple(
            "Kavita Desai",
            "Principal, Sunrise Public School",
            "MB Infoware set up our entire computer lab and school printing infrastructure. Their team is knowledgeable and their after-sales support is incredibly reliable."
        )
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(SurfaceWhite)
            .padding(horizontal = 20.dp, vertical = 24.dp)
    ) {
        Text(
            text = "CUSTOMER STORIES",
            style = MaterialTheme.typography.labelMedium.copy(color = BrandBlue, letterSpacing = 2.sp),
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = "Trusted by businesses across Gujarat",
            style = MaterialTheme.typography.headlineLarge.copy(color = Slate900),
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = "We take pride in delivering honest advice, original IT hardware, and dependable printer maintenance to over 5,000 satisfied clients since 1995.",
            style = MaterialTheme.typography.bodyMedium.copy(color = Slate600),
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(20.dp))

        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            stories.forEach { (name, role, quote) ->
                Card(
                    shape = RoundedCornerShape(22.dp),
                    colors = CardDefaults.cardColors(containerColor = Slate50),
                    border = BorderStroke(1.dp, Slate200),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(20.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                            repeat(5) {
                                Icon(Icons.Filled.Star, contentDescription = null, tint = WarningAmber, modifier = Modifier.size(16.dp))
                            }
                        }
                        Spacer(Modifier.height(12.dp))
                        Text(
                            text = "\"$quote\"",
                            style = MaterialTheme.typography.bodyMedium.copy(color = Slate700)
                        )
                        Spacer(Modifier.height(14.dp))
                        Text(name, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold, color = Slate900))
                        Text(role, style = MaterialTheme.typography.bodySmall.copy(color = Slate500))
                    }
                }
            }
        }
    }
}

@Composable
private fun VisitSection(onNavigate: (AppPage) -> Unit) {
    val context = LocalContext.current

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .cyberGridBackground()
            .padding(horizontal = 20.dp, vertical = 32.dp)
    ) {
        Card(
            shape = RoundedCornerShape(24.dp),
            colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
            border = BorderStroke(1.dp, BrandBlue100),
            elevation = CardDefaults.cardElevation(defaultElevation = 4.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(22.dp)) {
                Text(
                    text = "VISIT OR CONTACT",
                    style = MaterialTheme.typography.labelMedium.copy(color = BrandBlue, letterSpacing = 2.sp)
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "Visit our store in Surendranagar or get in touch",
                    style = MaterialTheme.typography.headlineMedium.copy(color = Slate900)
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "Visit our store, check business hours, or reach out directly for product guidance, installation support, and quick service enquiries.",
                    style = MaterialTheme.typography.bodyMedium.copy(color = Slate600)
                )

                Spacer(Modifier.height(18.dp))

                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    VisitInfoRow(Icons.Outlined.LocationOn, "Store Location", BusinessInfo.LOCATION)
                    VisitInfoRow(Icons.Outlined.Schedule, "Working Hours", BusinessInfo.HOURS)
                    VisitInfoRow(Icons.Outlined.Phone, "Phone", BusinessInfo.PHONE) {
                        openPhoneDialer(context)
                    }
                    VisitInfoRow(Icons.Outlined.Email, "Email", BusinessInfo.EMAIL) {
                        openEmailClient(context)
                    }
                }

                Spacer(Modifier.height(20.dp))

                Button(
                    onClick = { onNavigate(AppPage.CONTACT) },
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = BrandBlue),
                    contentPadding = PaddingValues(vertical = 13.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Contact MB Infoware", style = MaterialTheme.typography.labelLarge)
                }

                Spacer(Modifier.height(10.dp))

                OutlinedButton(
                    onClick = { onNavigate(AppPage.SERVICE) },
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, BrandBlue.copy(alpha = 0.25f)),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = BrandBlueDark),
                    contentPadding = PaddingValues(vertical = 13.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Raise Service Ticket", style = MaterialTheme.typography.labelLarge)
                }

                Spacer(Modifier.height(14.dp))

                // Interactive Map Preview CTA opening Google Maps directly
                Surface(
                    onClick = { openExternalUrl(context, BusinessInfo.MAPS_QUERY_URI) },
                    shape = RoundedCornerShape(16.dp),
                    color = BrandSoft,
                    border = BorderStroke(1.dp, BrandBlue200),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(BrandBlue),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Filled.Map, contentDescription = null, tint = SurfaceWhite)
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                "Open Store Location in Maps",
                                style = MaterialTheme.typography.titleSmall.copy(color = Slate900)
                            )
                            Text(
                                "Mega Mall, Milan Cinema Road, Surendranagar",
                                style = MaterialTheme.typography.bodySmall.copy(color = Slate600)
                            )
                        }
                        Icon(
                            Icons.AutoMirrored.Filled.KeyboardArrowRight,
                            contentDescription = null,
                            tint = BrandBlue
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun VisitInfoRow(
    icon: ImageVector,
    label: String,
    value: String,
    onClick: (() -> Unit)? = null
) {
    Row(
        verticalAlignment = Alignment.Top,
        modifier = Modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable { onClick() } else Modifier)
    ) {
        Icon(icon, contentDescription = null, tint = BrandBlue, modifier = Modifier.padding(top = 2.dp).size(20.dp))
        Spacer(Modifier.width(12.dp))
        Column {
            Text(label, style = MaterialTheme.typography.labelMedium.copy(color = Slate900))
            Text(value, style = MaterialTheme.typography.bodyMedium.copy(color = Slate600))
        }
    }
}

@Composable
fun TimelineSection() {
    val milestones = listOf(
        Triple("1995", "Founded", "Started as a small printer shop"),
        Triple("2005", "Expansion", "Became authorized HP & Canon dealer"),
        Triple("2015", "Digital Era", "Launched online presence"),
        Triple("2025", "30 Years", "Serving 10,000+ happy customers")
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .cyberGridBackground()
            .padding(horizontal = 20.dp, vertical = 32.dp)
    ) {
        Text(
            text = "Our Journey",
            style = MaterialTheme.typography.headlineLarge.copy(color = Slate900),
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = "Three decades of trust and excellence",
            style = MaterialTheme.typography.bodyLarge.copy(color = Slate600),
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(24.dp))

        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            milestones.forEach { (year, title, desc) ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    // Glowing blue timeline dot matching `.timeline-dot`
                    Box(
                        modifier = Modifier
                            .size(20.dp)
                            .clip(CircleShape)
                            .background(BrandBlueLight.copy(alpha = 0.45f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .size(12.dp)
                                .clip(CircleShape)
                                .background(BrandBlue)
                                .border(2.dp, SurfaceWhite, CircleShape)
                        )
                    }
                    Spacer(Modifier.width(14.dp))
                    Card(
                        shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
                        border = BorderStroke(1.dp, Slate200),
                        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Column(modifier = Modifier.padding(18.dp)) {
                            Text(
                                text = year,
                                style = MaterialTheme.typography.headlineSmall.copy(color = BrandBlue)
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = title,
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold, color = Slate900)
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = desc,
                                style = MaterialTheme.typography.bodyMedium.copy(color = Slate600)
                            )
                        }
                    }
                }
            }
        }
    }
}
