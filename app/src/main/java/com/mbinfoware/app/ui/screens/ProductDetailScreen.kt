package com.mbinfoware.app.ui.screens

import android.content.Intent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.LocalShipping
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.RequestQuote
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.ShoppingBag
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.mbinfoware.app.data.model.BusinessInfo
import com.mbinfoware.app.data.model.Product
import com.mbinfoware.app.data.model.ProductGallerySlide
import com.mbinfoware.app.data.model.ProductReview
import com.mbinfoware.app.data.model.ServiceAreaConfig
import com.mbinfoware.app.data.model.formatInr
import com.mbinfoware.app.data.model.formatTimestamp
import com.mbinfoware.app.ui.components.ProductCatalogImage
import com.mbinfoware.app.ui.theme.ActionGreen
import com.mbinfoware.app.ui.theme.ActionGreenBorder
import com.mbinfoware.app.ui.theme.ActionGreenDeep
import com.mbinfoware.app.ui.theme.ActionGreenSoft
import com.mbinfoware.app.ui.theme.BorderHairline
import com.mbinfoware.app.ui.theme.BrandBlue
import com.mbinfoware.app.ui.theme.BrandBlueBorder
import com.mbinfoware.app.ui.theme.BrandBlueDark
import com.mbinfoware.app.ui.theme.BrandBlueSoft
import com.mbinfoware.app.ui.theme.CanvasBg
import com.mbinfoware.app.ui.theme.DangerRed
import com.mbinfoware.app.ui.theme.DangerSoft
import com.mbinfoware.app.ui.theme.InkMuted
import com.mbinfoware.app.ui.theme.InkPrimary
import com.mbinfoware.app.ui.theme.InkSecondary
import com.mbinfoware.app.ui.theme.LocalStorefrontThemePalette
import com.mbinfoware.app.ui.theme.StarYellow
import com.mbinfoware.app.ui.theme.SurfaceSoft
import com.mbinfoware.app.ui.theme.SurfaceWhite
import kotlinx.coroutines.launch
import java.util.Locale

/**
 * Full-page e-commerce Product Detail Screen designed for rich Admin App product management:
 * - Edge-to-edge swipeable multi-photo carousel ([HorizontalPager]) with zero wasted blank margins,
 *   photo counter pill, animated dot indicators, clickable thumbnail strip, and full-screen zoom viewer.
 * - Renders all Admin-configurable product sections: Brand/Category/HSN, GST-inclusive pricing & savings,
 *   local Surendranagar express delivery badge, prominent Key Features & Specs, Detailed Overview (`longDescription`),
 *   2-column Technical Specifications table (`technicalSpecs`), What's in the Box (`inTheBox`),
 *   Official Warranty & Support (`warrantySummary`), and Customer Reviews.
 * - Sticky top navigation bar (Back, Share, Wishlist) and sticky bottom action bar (Bulk Price + Cart).
 */
@Composable
fun ProductDetailScreen(
    product: Product,
    quantityInCart: Long,
    totalCartCount: Int = 0,
    isWishlisted: Boolean = false,
    wishlistEnabled: Boolean = true,
    currentUserId: String = "",
    reviews: List<ProductReview> = emptyList(),
    isLoadingReviews: Boolean = false,
    isBusy: Boolean = false,
    serviceAreaConfig: ServiceAreaConfig = ServiceAreaConfig.DEFAULT,
    onBack: () -> Unit,
    onIncrement: () -> Unit,
    onDecrement: () -> Unit,
    onOpenCart: () -> Unit = {},
    onToggleWishlist: () -> Unit = {},
    onRequestQuote: () -> Unit,
    onSubmitReview: (rating: Long, comment: String) -> Unit = { _, _ -> },
    onDeleteReview: () -> Unit = {},
    quoteRequestsEnabled: Boolean = true,
    productReviewsEnabled: Boolean = true
) {
    val context = LocalContext.current
    val palette = LocalStorefrontThemePalette.current
    val coroutineScope = rememberCoroutineScope()

    val slides = remember(product.id, product.imageKey, product.imageUrl, product.imageUrls, product.galleryImageKeys) {
        product.gallerySlides
    }
    val pagerState = rememberPagerState(
        initialPage = 0,
        pageCount = { slides.size }
    )
    var fullscreenZoomPage by rememberSaveable(product.id) { mutableStateOf<Int?>(null) }

    val myReview = remember(reviews, currentUserId) {
        if (currentUserId.isBlank()) null else reviews.firstOrNull { it.userId == currentUserId }
    }
    var selectedStars by rememberSaveable(product.id, myReview?.id) {
        mutableIntStateOf((myReview?.rating ?: 5L).toInt())
    }
    var reviewText by rememberSaveable(product.id, myReview?.id) {
        mutableStateOf(myReview?.comment.orEmpty())
    }
    val hasRealRatings = reviews.isNotEmpty() || product.reviewCount > 0L
    val displayRating = remember(product.rating, reviews) {
        if (reviews.isEmpty()) product.rating else reviews.map { it.rating }.average()
    }
    val reviewCountDisplay = if (reviews.isNotEmpty()) reviews.size.toLong() else product.reviewCount
    val savingsAmount = (product.mrp - product.price).coerceAtLeast(0L)

    Scaffold(
        containerColor = palette.background,
        topBar = {
            Surface(
                color = palette.surface,
                shadowElevation = 2.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("product_detail_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back",
                            tint = palette.textPrimary
                        )
                    }
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(horizontal = 4.dp)
                    ) {
                        Text(
                            text = product.brand.ifBlank { product.category },
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = palette.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = product.name,
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = palette.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    IconButton(
                        onClick = {
                            val shareBody = buildString {
                                append("${product.name}\n")
                                append("Price: ${formatInr(product.price)} (Incl. 18% GST)")
                                if (product.mrp > product.price) {
                                    append(" • MRP ${formatInr(product.mrp)} (${product.discountPercent}% OFF)")
                                }
                                append("\nAvailable at ${BusinessInfo.NAME}, ${BusinessInfo.ADDRESS_SHORT}\n")
                                append("Call / WhatsApp: ${BusinessInfo.PHONE_DISPLAY}")
                            }
                            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_SUBJECT, product.name)
                                putExtra(Intent.EXTRA_TEXT, shareBody)
                            }
                            runCatching {
                                context.startActivity(Intent.createChooser(shareIntent, "Share Product"))
                            }
                        },
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("product_detail_share_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Share,
                            contentDescription = "Share product",
                            tint = InkSecondary
                        )
                    }

                    if (wishlistEnabled) {
                        IconButton(
                            onClick = onToggleWishlist,
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("product_detail_wishlist_button")
                        ) {
                            Icon(
                                imageVector = if (isWishlisted) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                                contentDescription = if (isWishlisted) "Remove from saved items" else "Save item",
                                tint = if (isWishlisted) DangerRed else InkSecondary
                            )
                        }
                    }

                    if (totalCartCount > 0) {
                        IconButton(
                            onClick = onOpenCart,
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("product_detail_cart_icon_button")
                        ) {
                            Box(contentAlignment = Alignment.TopEnd) {
                                Icon(
                                    imageVector = Icons.Filled.ShoppingBag,
                                    contentDescription = "Open cart",
                                    tint = palette.primary,
                                    modifier = Modifier.padding(4.dp)
                                )
                                Surface(
                                    shape = CircleShape,
                                    color = ActionGreenDeep
                                ) {
                                    Text(
                                        text = "$totalCartCount",
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontWeight = FontWeight.ExtraBold,
                                            fontSize = 10.sp
                                        ),
                                        color = Color.White,
                                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        bottomBar = {
            Surface(
                color = palette.surface,
                border = BorderStroke(1.dp, BorderHairline),
                shadowElevation = 10.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (quoteRequestsEnabled) {
                        OutlinedButton(
                            onClick = onRequestQuote,
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.2.dp, BrandBlueBorder),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
                            modifier = Modifier
                                .height(54.dp)
                                .testTag("detail_request_quote_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.RequestQuote,
                                contentDescription = null,
                                tint = BrandBlue,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Bulk Price",
                                color = BrandBlue,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1
                            )
                        }
                    }

                    if (quantityInCart == 0L) {
                        Button(
                            onClick = onIncrement,
                            enabled = product.stock > 0L,
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = palette.primary,
                                contentColor = Color.White
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .height(54.dp)
                                .testTag("detail_add_to_cart_button")
                        ) {
                            Text(
                                text = if (product.stock > 0L) {
                                    "Add to Cart • ${formatInr(product.price)}"
                                } else {
                                    "Out of Stock"
                                },
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.ExtraBold),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    } else {
                        Row(
                            modifier = Modifier.weight(1f),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = palette.primary,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(54.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    IconButton(onClick = onDecrement, modifier = Modifier.size(48.dp)) {
                                        Icon(Icons.Filled.Remove, contentDescription = "Decrease quantity", tint = Color.White)
                                    }
                                    Text(
                                        text = "$quantityInCart",
                                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.ExtraBold),
                                        color = Color.White
                                    )
                                    IconButton(onClick = onIncrement, modifier = Modifier.size(48.dp)) {
                                        Icon(Icons.Filled.Add, contentDescription = "Increase quantity", tint = Color.White)
                                    }
                                }
                            }

                            Button(
                                onClick = onOpenCart,
                                shape = RoundedCornerShape(14.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = palette.accent,
                                    contentColor = Color.White
                                ),
                                contentPadding = PaddingValues(horizontal = 14.dp),
                                modifier = Modifier
                                    .height(54.dp)
                                    .testTag("detail_view_cart_button")
                            ) {
                                Text("View Cart", fontWeight = FontWeight.ExtraBold, maxLines = 1)
                            }
                        }
                    }
                }
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter
        ) {
            LazyColumn(
                modifier = Modifier
                    .widthIn(max = 680.dp)
                    .fillMaxSize()
                    .testTag("product_detail_page"),
                contentPadding = PaddingValues(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // 1. Edge-to-Edge Swipeable Multi-Photo Gallery (Zero Blank Side Margins)
                item(key = "hero_photo_gallery") {
                    Surface(
                        color = SurfaceWhite,
                        border = BorderStroke(1.dp, BorderHairline),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .aspectRatio(1.04f)
                                    .background(CanvasBg)
                                    .testTag("product_detail_photo_pager")
                            ) {
                                HorizontalPager(
                                    state = pagerState,
                                    modifier = Modifier.fillMaxSize()
                                ) { page ->
                                    val slide = slides[page]
                                    ProductCatalogImage(
                                        imageKey = slide.imageKey,
                                        imageUrl = slide.imageUrl,
                                        contentDescription = "${product.name} — Photo ${page + 1}",
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .clickable(role = Role.Button) {
                                                fullscreenZoomPage = page
                                            }
                                    )
                                }

                                // Top-Start Stock + Express Dispatch Pill
                                Row(
                                    modifier = Modifier
                                        .align(Alignment.TopStart)
                                        .padding(14.dp),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Surface(
                                        shape = RoundedCornerShape(50),
                                        color = if (product.stock > 0L) {
                                            SurfaceWhite.copy(alpha = 0.94f)
                                        } else {
                                            DangerSoft.copy(alpha = 0.96f)
                                        },
                                        shadowElevation = 2.dp
                                    ) {
                                        Text(
                                            text = if (product.stock > 0L) {
                                                "In Stock (${product.stock}) • ${product.dispatchLabel}"
                                            } else {
                                                "Currently Out of Stock"
                                            },
                                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                            color = if (product.stock > 0L) ActionGreenDeep else DangerRed,
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                        )
                                    }

                                    if (product.discountPercent > 0) {
                                        Surface(
                                            shape = RoundedCornerShape(50),
                                            color = BrandBlueDark,
                                            shadowElevation = 2.dp
                                        ) {
                                            Text(
                                                text = "${product.discountPercent}% OFF",
                                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.ExtraBold),
                                                color = Color.White,
                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                            )
                                        }
                                    }
                                }

                                // Bottom-End Photo Counter & Tap-to-Zoom Pill
                                Surface(
                                    shape = RoundedCornerShape(50),
                                    color = InkPrimary.copy(alpha = 0.72f),
                                    modifier = Modifier
                                        .align(Alignment.BottomEnd)
                                        .padding(14.dp)
                                        .clip(RoundedCornerShape(50))
                                        .clickable { fullscreenZoomPage = pagerState.currentPage }
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.ZoomIn,
                                            contentDescription = "Zoom photo",
                                            tint = Color.White,
                                            modifier = Modifier.size(15.dp)
                                        )
                                        Text(
                                            text = "${pagerState.currentPage + 1} / ${slides.size}",
                                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                            color = Color.White
                                        )
                                    }
                                }
                            }

                            // Interactive Dots + Thumbnail Strip when product has multiple photos
                            if (slides.size > 1) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 12.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        slides.indices.forEach { idx ->
                                            val selected = pagerState.currentPage == idx
                                            val dotWidth by animateDpAsState(
                                                targetValue = if (selected) 22.dp else 7.dp,
                                                label = "pager_dot_w"
                                            )
                                            val dotColor by animateColorAsState(
                                                targetValue = if (selected) palette.primary else BorderHairline,
                                                label = "pager_dot_c"
                                            )
                                            Box(
                                                modifier = Modifier
                                                    .height(7.dp)
                                                    .width(dotWidth)
                                                    .clip(CircleShape)
                                                    .background(dotColor)
                                            )
                                        }
                                    }

                                    LazyRow(
                                        contentPadding = PaddingValues(horizontal = 16.dp),
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        itemsIndexed(slides) { idx, slide ->
                                            val isSelected = pagerState.currentPage == idx
                                            Box(
                                                modifier = Modifier
                                                    .size(64.dp)
                                                    .clip(RoundedCornerShape(12.dp))
                                                    .border(
                                                        width = if (isSelected) 2.dp else 1.dp,
                                                        color = if (isSelected) palette.primary else BorderHairline,
                                                        shape = RoundedCornerShape(12.dp)
                                                    )
                                                    .clickable(role = Role.Tab) {
                                                        coroutineScope.launch {
                                                            pagerState.animateScrollToPage(idx)
                                                        }
                                                    }
                                                    .testTag("product_photo_thumb_$idx")
                                            ) {
                                                ProductCatalogImage(
                                                    imageKey = slide.imageKey,
                                                    imageUrl = slide.imageUrl,
                                                    contentDescription = "View photo ${idx + 1}",
                                                    contentScale = ContentScale.Crop,
                                                    modifier = Modifier.fillMaxSize()
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // 2. Title, Brand, SKU, GST-Inclusive Price & Local Delivery Card
                item(key = "pricing_and_title_card") {
                    Card(
                        shape = RoundedCornerShape(22.dp),
                        colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
                        border = BorderStroke(1.dp, BorderHairline),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp)
                    ) {
                        Column(
                            modifier = Modifier.padding(20.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                val metaLabel = buildString {
                                    if (product.brand.isNotBlank()) append("${product.brand} • ")
                                    append(product.category)
                                }
                                Text(
                                    text = metaLabel,
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                    color = palette.primary,
                                    modifier = Modifier.weight(1f)
                                )

                                if (hasRealRatings) {
                                    Surface(
                                        shape = RoundedCornerShape(50),
                                        color = BrandBlueSoft
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Icon(
                                                imageVector = Icons.Filled.Star,
                                                contentDescription = null,
                                                tint = StarYellow,
                                                modifier = Modifier.size(15.dp)
                                            )
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text(
                                                text = "${String.format(Locale.US, "%.1f", displayRating)} ($reviewCountDisplay)",
                                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                                color = InkPrimary
                                            )
                                        }
                                    }
                                }
                            }

                            Text(
                                text = product.name,
                                style = MaterialTheme.typography.headlineSmall.copy(
                                    fontWeight = FontWeight.ExtraBold,
                                    lineHeight = 30.sp
                                ),
                                color = InkPrimary
                            )

                            val inlineShortFeatures = remember(product.shortSpec, product.specs) {
                                if (product.specs.isNotEmpty() || product.shortSpec.isBlank()) {
                                    emptyList()
                                } else {
                                    product.shortSpec
                                        .split(Regex("[.•|;\\n]+"))
                                        .map { it.trim() }
                                        .filter { it.length >= 2 && !it.equals("Genuine Product", ignoreCase = true) }
                                }
                            }
                            if (inlineShortFeatures.size >= 2) {
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = SurfaceSoft,
                                    border = BorderStroke(1.dp, BorderHairline),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(
                                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                        verticalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        inlineShortFeatures.forEach { feat ->
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                modifier = Modifier.fillMaxWidth()
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Filled.CheckCircle,
                                                    contentDescription = null,
                                                    tint = ActionGreen,
                                                    modifier = Modifier.size(20.dp)
                                                )
                                                Spacer(modifier = Modifier.width(10.dp))
                                                Text(
                                                    text = feat,
                                                    style = MaterialTheme.typography.titleMedium.copy(
                                                        fontWeight = FontWeight.SemiBold,
                                                        fontSize = 16.5.sp,
                                                        lineHeight = 23.sp
                                                    ),
                                                    color = InkPrimary
                                                )
                                            }
                                        }
                                    }
                                }
                            } else if (product.shortSpec.isNotBlank() && !product.shortSpec.equals("Genuine Product", ignoreCase = true)) {
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = SurfaceSoft,
                                    border = BorderStroke(1.dp, BorderHairline),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = product.shortSpec,
                                        style = MaterialTheme.typography.titleMedium.copy(
                                            fontWeight = FontWeight.SemiBold,
                                            fontSize = 16.5.sp,
                                            lineHeight = 23.sp
                                        ),
                                        color = InkPrimary,
                                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.height(4.dp))

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Text(
                                    text = formatInr(product.price),
                                    style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.ExtraBold),
                                    color = InkPrimary
                                )
                                if (product.mrp > product.price) {
                                    Text(
                                        text = formatInr(product.mrp),
                                        style = MaterialTheme.typography.titleSmall.copy(
                                            textDecoration = TextDecoration.LineThrough
                                        ),
                                        color = InkMuted
                                    )
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = ActionGreenSoft,
                                        border = BorderStroke(1.dp, ActionGreenBorder)
                                    ) {
                                        Text(
                                            text = "Save ${formatInr(savingsAmount)}",
                                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                            color = ActionGreenDeep,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                        )
                                    }
                                }
                            }

                            Text(
                                text = "Inclusive of 18% GST (9% CGST + 9% SGST) • HSN ${product.effectiveHsnCode}\nFREE delivery on orders ≥ ₹5,000 (₹149 below)",
                                style = MaterialTheme.typography.labelSmall,
                                color = InkMuted
                            )

                            Spacer(modifier = Modifier.height(4.dp))

                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = BrandBlueSoft,
                                border = BorderStroke(1.dp, BrandBlueBorder),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.LocalShipping,
                                        contentDescription = null,
                                        tint = BrandBlue,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Column {
                                        Text(
                                            text = "Express Local Dispatch (${product.dispatchLabel}) • Cash on Delivery",
                                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                            color = InkPrimary
                                        )
                                        Text(
                                            text = "Active across ${serviceAreaConfig.activeAreasSummary()}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = InkSecondary
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // 3. Key Features & Specs (`product.specs`)
                if (product.specs.isNotEmpty()) {
                    item(key = "key_highlights_card") {
                        Card(
                            shape = RoundedCornerShape(22.dp),
                            colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
                            border = BorderStroke(1.dp, BorderHairline),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp)
                        ) {
                            Column(
                                modifier = Modifier.padding(20.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Text(
                                    text = "Key Features & Specs",
                                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.ExtraBold),
                                    color = InkPrimary
                                )
                                product.specs.forEach { spec ->
                                    Surface(
                                        shape = RoundedCornerShape(14.dp),
                                        color = SurfaceSoft,
                                        border = BorderStroke(1.dp, BorderHairline),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 14.dp, vertical = 12.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Filled.CheckCircle,
                                                contentDescription = null,
                                                tint = ActionGreen,
                                                modifier = Modifier.size(20.dp)
                                            )
                                            Spacer(modifier = Modifier.width(10.dp))
                                            Text(
                                                text = spec,
                                                style = MaterialTheme.typography.bodyLarge.copy(
                                                    fontWeight = FontWeight.SemiBold,
                                                    fontSize = 16.sp,
                                                    lineHeight = 23.sp
                                                ),
                                                color = InkPrimary
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // 4. Detailed Product Overview (`description` + Admin `longDescription`)
                val cleanDesc = product.description.trim().takeUnless {
                    it.equals("${product.name.trim()} — Genuine M B Infoware product", ignoreCase = true) ||
                        it.equals("Genuine Product", ignoreCase = true)
                }.orEmpty()
                val cleanLongDesc = product.longDescription.trim().takeUnless {
                    it.equals(cleanDesc, ignoreCase = true)
                }.orEmpty()
                if (cleanDesc.isNotBlank() || cleanLongDesc.isNotBlank()) {
                    item(key = "detailed_overview_card") {
                        Card(
                            shape = RoundedCornerShape(22.dp),
                            colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
                            border = BorderStroke(1.dp, BorderHairline),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp)
                        ) {
                            Column(
                                modifier = Modifier.padding(20.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Text(
                                    text = "Product Description",
                                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.ExtraBold),
                                    color = InkPrimary
                                )
                                if (cleanDesc.isNotBlank()) {
                                    Text(
                                        text = cleanDesc,
                                        style = MaterialTheme.typography.bodyLarge.copy(
                                            fontSize = 15.5.sp,
                                            lineHeight = 24.sp
                                        ),
                                        color = InkPrimary
                                    )
                                }
                                if (cleanLongDesc.isNotBlank()) {
                                    Text(
                                        text = cleanLongDesc,
                                        style = MaterialTheme.typography.bodyLarge.copy(
                                            fontSize = 15.5.sp,
                                            lineHeight = 24.sp
                                        ),
                                        color = InkSecondary
                                    )
                                }
                            }
                        }
                    }
                }

                // 5. Structured Technical Specifications Table (`product.technicalSpecs`)
                if (product.technicalSpecs.isNotEmpty()) {
                    item(key = "technical_specs_card") {
                        Card(
                            shape = RoundedCornerShape(22.dp),
                            colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
                            border = BorderStroke(1.dp, BorderHairline),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp)
                        ) {
                            Column(
                                modifier = Modifier.padding(20.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Text(
                                    text = "Technical Specifications",
                                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.ExtraBold),
                                    color = InkPrimary
                                )
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    border = BorderStroke(1.dp, BorderHairline),
                                    color = SurfaceWhite,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(modifier = Modifier.fillMaxWidth()) {
                                        product.technicalSpecs.forEachIndexed { idx, rawRow ->
                                            val colonIndex = rawRow.indexOf(':')
                                            val rowBg = if (idx % 2 == 0) SurfaceSoft else SurfaceWhite
                                            if (colonIndex > 0) {
                                                val key = rawRow.substring(0, colonIndex).trim()
                                                val value = rawRow.substring(colonIndex + 1).trim()
                                                Row(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .background(rowBg)
                                                        .padding(horizontal = 14.dp, vertical = 13.dp),
                                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                                ) {
                                                    Text(
                                                        text = key,
                                                        style = MaterialTheme.typography.bodyMedium.copy(
                                                            fontWeight = FontWeight.SemiBold,
                                                            fontSize = 14.5.sp,
                                                            lineHeight = 20.sp
                                                        ),
                                                        color = InkSecondary,
                                                        modifier = Modifier.weight(0.4f)
                                                    )
                                                    Text(
                                                        text = value,
                                                        style = MaterialTheme.typography.bodyMedium.copy(
                                                            fontWeight = FontWeight.Bold,
                                                            fontSize = 14.5.sp,
                                                            lineHeight = 20.sp
                                                        ),
                                                        color = InkPrimary,
                                                        modifier = Modifier.weight(0.6f)
                                                    )
                                                }
                                            } else {
                                                Text(
                                                    text = rawRow,
                                                    style = MaterialTheme.typography.bodyMedium.copy(
                                                        fontWeight = FontWeight.Medium,
                                                        fontSize = 14.5.sp,
                                                        lineHeight = 20.sp
                                                    ),
                                                    color = InkPrimary,
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .background(rowBg)
                                                        .padding(horizontal = 14.dp, vertical = 13.dp)
                                                )
                                            }
                                            if (idx < product.technicalSpecs.lastIndex) {
                                                HorizontalDivider(color = BorderHairline)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // 6. What's in the Box (`product.inTheBox`)
                if (product.inTheBox.isNotEmpty()) {
                    item(key = "in_the_box_card") {
                        Card(
                            shape = RoundedCornerShape(22.dp),
                            colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
                            border = BorderStroke(1.dp, BorderHairline),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp)
                        ) {
                            Column(
                                modifier = Modifier.padding(20.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        imageVector = Icons.Filled.Inventory2,
                                        contentDescription = null,
                                        tint = BrandBlue,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = "What's in the Box",
                                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.ExtraBold),
                                        color = InkPrimary
                                    )
                                }
                                product.inTheBox.forEach { boxItem ->
                                    Text(
                                        text = "• $boxItem",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = InkSecondary
                                    )
                                }
                            }
                        }
                    }
                }

                // 7. Warranty & Authentic Store Guarantee (`product.warrantySummary`)
                item(key = "warranty_card") {
                    val warrantyText = product.warrantySummary.ifBlank {
                        "100% Genuine Sealed Stock • Official Manufacturer Warranty • Itemized GST Bill from ${BusinessInfo.NAME}, Surendranagar."
                    }
                    Card(
                        shape = RoundedCornerShape(22.dp),
                        colors = CardDefaults.cardColors(containerColor = ActionGreenSoft),
                        border = BorderStroke(1.dp, ActionGreenBorder),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(18.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            Icon(
                                imageVector = Icons.Filled.VerifiedUser,
                                contentDescription = null,
                                tint = ActionGreenDeep,
                                modifier = Modifier.size(22.dp)
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(
                                    text = "Warranty & Genuine M B Infoware Bill",
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.ExtraBold),
                                    color = InkPrimary
                                )
                                Text(
                                    text = warrantyText,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = InkSecondary
                                )
                            }
                        }
                    }
                }

                // 8. Customer Reviews Section
                if (productReviewsEnabled) {
                    item(key = "customer_reviews_section") {
                        Card(
                            shape = RoundedCornerShape(22.dp),
                            colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
                            border = BorderStroke(1.dp, BorderHairline),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp)
                        ) {
                            Column(
                                modifier = Modifier.padding(20.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "Customer Reviews (${reviews.size})",
                                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.ExtraBold),
                                        color = InkPrimary
                                    )
                                    if (hasRealRatings) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Icon(
                                                imageVector = Icons.Filled.Star,
                                                contentDescription = null,
                                                tint = StarYellow,
                                                modifier = Modifier.size(18.dp)
                                            )
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text(
                                                text = String.format(Locale.US, "%.1f", displayRating),
                                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                                color = InkPrimary
                                            )
                                        }
                                    } else {
                                        Text(
                                            text = "New Arrival",
                                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                            color = BrandBlue
                                        )
                                    }
                                }

                                Surface(
                                    shape = RoundedCornerShape(16.dp),
                                    color = CanvasBg,
                                    border = BorderStroke(1.dp, BorderHairline),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(
                                        modifier = Modifier.padding(14.dp),
                                        verticalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Text(
                                            text = if (myReview != null) "Update Your Review" else "Write a Review",
                                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                            color = InkPrimary
                                        )
                                        Row(
                                            horizontalArrangement = Arrangement.spacedBy(2.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            (1..5).forEach { star ->
                                                IconButton(
                                                    onClick = { selectedStars = star },
                                                    modifier = Modifier
                                                        .size(48.dp)
                                                        .testTag("review_star_$star")
                                                ) {
                                                    Icon(
                                                        imageVector = if (star <= selectedStars) {
                                                            Icons.Filled.Star
                                                        } else {
                                                            Icons.Outlined.StarOutline
                                                        },
                                                        contentDescription = "$star stars",
                                                        tint = if (star <= selectedStars) StarYellow else InkMuted,
                                                        modifier = Modifier.size(26.dp)
                                                    )
                                                }
                                            }
                                        }
                                        OutlinedTextField(
                                            value = reviewText,
                                            onValueChange = { reviewText = it },
                                            label = { Text("Share your experience (min 3 chars)") },
                                            minLines = 2,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .testTag("review_comment_input")
                                        )
                                        Row(
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Button(
                                                onClick = { onSubmitReview(selectedStars.toLong(), reviewText) },
                                                enabled = !isBusy && (currentUserId.isBlank() || reviewText.trim().length in 3..600),
                                                shape = RoundedCornerShape(12.dp),
                                                colors = ButtonDefaults.buttonColors(
                                                    containerColor = BrandBlue,
                                                    contentColor = Color.White
                                                ),
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .height(48.dp)
                                                    .testTag("submit_review_button")
                                            ) {
                                                Text(
                                                    text = when {
                                                        currentUserId.isBlank() -> "Sign In to Review"
                                                        myReview != null -> "Update Review"
                                                        else -> "Post Review"
                                                    },
                                                    fontWeight = FontWeight.Bold
                                                )
                                            }
                                            if (myReview != null) {
                                                OutlinedButton(
                                                    onClick = {
                                                        reviewText = ""
                                                        onDeleteReview()
                                                    },
                                                    enabled = !isBusy,
                                                    shape = RoundedCornerShape(12.dp),
                                                    border = BorderStroke(1.dp, BorderHairline),
                                                    modifier = Modifier
                                                        .height(48.dp)
                                                        .testTag("delete_review_button")
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Filled.DeleteOutline,
                                                        contentDescription = "Delete review",
                                                        tint = DangerRed,
                                                        modifier = Modifier.size(18.dp)
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }

                                if (isLoadingReviews) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 12.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        CircularProgressIndicator(
                                            color = BrandBlue,
                                            strokeWidth = 2.dp,
                                            modifier = Modifier.size(22.dp)
                                        )
                                    }
                                } else if (reviews.isEmpty()) {
                                    Text(
                                        text = "No customer reviews yet. Be the first to rate this product!",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = InkMuted
                                    )
                                } else {
                                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                        reviews.take(15).forEach { review ->
                                            Surface(
                                                shape = RoundedCornerShape(14.dp),
                                                color = SurfaceSoft,
                                                border = BorderStroke(1.dp, BorderHairline),
                                                modifier = Modifier.fillMaxWidth()
                                            ) {
                                                Column(
                                                    modifier = Modifier.padding(12.dp),
                                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                                ) {
                                                    Row(
                                                        modifier = Modifier.fillMaxWidth(),
                                                        horizontalArrangement = Arrangement.SpaceBetween,
                                                        verticalAlignment = Alignment.CenterVertically
                                                    ) {
                                                        Row(
                                                            verticalAlignment = Alignment.CenterVertically,
                                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                                        ) {
                                                            Text(
                                                                text = review.authorName,
                                                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                                                color = InkPrimary
                                                            )
                                                            if (review.verifiedBuyer) {
                                                                Surface(
                                                                    shape = RoundedCornerShape(50),
                                                                    color = ActionGreenSoft
                                                                ) {
                                                                    Text(
                                                                        text = "Verified Buyer",
                                                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                                                        color = ActionGreen,
                                                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                                    )
                                                                }
                                                            }
                                                        }
                                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                                            Icon(
                                                                imageVector = Icons.Filled.Star,
                                                                contentDescription = null,
                                                                tint = StarYellow,
                                                                modifier = Modifier.size(14.dp)
                                                            )
                                                            Spacer(modifier = Modifier.width(2.dp))
                                                            Text(
                                                                text = "${review.rating}/5",
                                                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                                                color = InkPrimary
                                                            )
                                                        }
                                                    }
                                                    Text(
                                                        text = review.comment,
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = InkSecondary
                                                    )
                                                    Text(
                                                        text = formatTimestamp(review.updatedAt ?: review.createdAt),
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = InkMuted
                                                    )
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
        }
    }

    fullscreenZoomPage?.let { initialZoomIndex ->
        FullscreenProductGalleryDialog(
            productName = product.name,
            slides = slides,
            initialPage = initialZoomIndex,
            onDismiss = { fullscreenZoomPage = null }
        )
    }
}

@Composable
private fun FullscreenProductGalleryDialog(
    productName: String,
    slides: List<ProductGallerySlide>,
    initialPage: Int,
    onDismiss: () -> Unit
) {
    val zoomPagerState = rememberPagerState(
        initialPage = initialPage.coerceIn(0, (slides.size - 1).coerceAtLeast(0)),
        pageCount = { slides.size }
    )

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xF50B1120))
        ) {
            HorizontalPager(
                state = zoomPagerState,
                modifier = Modifier.fillMaxSize()
            ) { page ->
                val slide = slides[page]
                var scale by remember(page) { mutableFloatStateOf(1f) }
                var offset by remember(page) { mutableStateOf(Offset.Zero) }

                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(page) {
                            detectTapGestures(
                                onDoubleTap = {
                                    if (scale > 1.1f) {
                                        scale = 1f
                                        offset = Offset.Zero
                                    } else {
                                        scale = 2.4f
                                    }
                                }
                            )
                        }
                        .pointerInput(page) {
                            detectTransformGestures { _, pan, zoom, _ ->
                                val newScale = (scale * zoom).coerceIn(1f, 3.5f)
                                scale = newScale
                                offset = if (newScale <= 1.02f) {
                                    Offset.Zero
                                } else {
                                    Offset(
                                        x = (offset.x + pan.x).coerceIn(-600f, 600f),
                                        y = (offset.y + pan.y).coerceIn(-800f, 800f)
                                    )
                                }
                            }
                        }
                ) {
                    ProductCatalogImage(
                        imageKey = slide.imageKey,
                        imageUrl = slide.imageUrl,
                        contentDescription = "$productName — Zoomed Photo ${page + 1}",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxWidth()
                            .graphicsLayer {
                                scaleX = scale
                                scaleY = scale
                                translationX = offset.x
                                translationY = offset.y
                            }
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 12.dp)
                    .align(Alignment.TopCenter),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = RoundedCornerShape(50),
                    color = Color.White.copy(alpha = 0.14f)
                ) {
                    Text(
                        text = "${zoomPagerState.currentPage + 1} / ${slides.size} • Pinch or double-tap to zoom",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = Color.White,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                    )
                }

                Surface(
                    shape = CircleShape,
                    color = Color.White.copy(alpha = 0.16f),
                    modifier = Modifier.size(44.dp)
                ) {
                    IconButton(onClick = onDismiss) {
                        Icon(
                            imageVector = Icons.Filled.Close,
                            contentDescription = "Close zoom viewer",
                            tint = Color.White
                        )
                    }
                }
            }
        }
    }
}
