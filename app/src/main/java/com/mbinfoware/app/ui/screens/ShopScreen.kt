package com.mbinfoware.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.RequestQuote
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.mbinfoware.app.data.model.InputValidators
import com.mbinfoware.app.data.model.Product
import com.mbinfoware.app.data.model.ProductReview
import com.mbinfoware.app.data.model.formatInr
import com.mbinfoware.app.data.model.formatTimestamp
import com.mbinfoware.app.ui.components.BlinkitProductCard
import com.mbinfoware.app.ui.components.ProductCatalogImage
import com.mbinfoware.app.ui.theme.ActionGreen
import com.mbinfoware.app.ui.theme.ActionGreenSoft
import com.mbinfoware.app.ui.theme.BorderHairline
import com.mbinfoware.app.ui.theme.BrandBlue
import com.mbinfoware.app.ui.theme.BrandBlueBorder
import com.mbinfoware.app.ui.theme.BrandBlueSoft
import com.mbinfoware.app.ui.theme.CanvasBg
import com.mbinfoware.app.ui.theme.DangerRed
import com.mbinfoware.app.ui.theme.DangerSoft
import com.mbinfoware.app.ui.theme.InkMuted
import com.mbinfoware.app.ui.theme.InkPrimary
import com.mbinfoware.app.ui.theme.InkSecondary
import com.mbinfoware.app.ui.theme.LocalStorefrontThemePalette
import com.mbinfoware.app.ui.theme.StarYellow
import com.mbinfoware.app.ui.theme.SurfaceWhite
import com.mbinfoware.app.ui.viewmodel.StoreUiState

@Composable
fun ShopScreen(
    state: StoreUiState,
    @Suppress("UNUSED_PARAMETER") onQuickSearch: (String) -> Unit,
    onSelectCategory: (String) -> Unit,
    onSelectPriceRange: (String) -> Unit,
    onSelectSort: (String) -> Unit,
    onResetFilters: () -> Unit,
    onOpenProduct: (Product) -> Unit,
    onIncrementCart: (Product) -> Unit,
    onDecrementCart: (String) -> Unit,
    onToggleWishlist: (String) -> Unit,
    wishlistEnabled: Boolean = true
) {
    val palette = LocalStorefrontThemePalette.current
    val categories = listOf("All", "Printers", "Accessories", "Toner & Ink")
    val priceRanges = listOf("All", "Under ₹5,000", "₹5,000–₹15,000", "Above ₹15,000")
    val sortOptions = listOf(
        "Featured" to "Popular",
        "Price: Low to High" to "Lowest Price",
        "Price: High to Low" to "Highest Price",
        "Top Rated" to "Top Rated"
    )

    val filtered = remember(
        state.searchResults,
        state.selectedPriceRange,
        state.selectedSort
    ) {
        state.searchResults
            .filter { p ->
                when (state.selectedPriceRange) {
                    "Under ₹5,000" -> p.price < 5000L
                    "₹5,000–₹15,000" -> p.price in 5000L..15000L
                    "Above ₹15,000" -> p.price > 15000L
                    else -> true
                }
            }
            .let { list ->
                when (state.selectedSort) {
                    "Price: Low to High" -> list.sortedBy { it.price }
                    "Price: High to Low" -> list.sortedByDescending { it.price }
                    "Top Rated" -> list.sortedWith(compareByDescending<Product> { it.rating }.thenByDescending { it.reviewCount })
                    else -> list.sortedByDescending { it.featured }
                }
            }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize().background(palette.background)) {
        val columnsCount = maxOf(2, (maxWidth / 210.dp).toInt()).coerceAtMost(4)
        val productRows = remember(filtered, columnsCount) { filtered.chunked(columnsCount) }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 18.dp,
                end = 18.dp,
                top = 16.dp,
                bottom = if (state.cartCount > 0) 114.dp else 84.dp
            ),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (state.selectedCategory == "All") "All Products" else state.selectedCategory,
                            style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.ExtraBold),
                            color = palette.textPrimary
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (state.isSearchingProducts) {
                                CircularProgressIndicator(
                                    color = palette.primary,
                                    strokeWidth = 2.dp,
                                    modifier = Modifier.size(13.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Searching...", style = MaterialTheme.typography.bodySmall, color = InkMuted)
                            } else {
                                Text(
                                    text = "${filtered.size} ${if (filtered.size == 1) "product" else "products"} • GST inclusive",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = InkMuted,
                                    modifier = Modifier.testTag("shop_live_query_badge")
                                )
                            }
                        }
                    }
                    if (state.selectedCategory != "All" || state.selectedPriceRange != "All" || state.searchQuery.isNotBlank()) {
                        TextButton(
                            onClick = onResetFilters,
                            modifier = Modifier.height(48.dp).testTag("shop_reset_filters_button")
                        ) {
                            Text("Show All", color = palette.primary, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }

            // Category Pills (`48dp` touch target)
            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(categories) { cat ->
                        val isSelected = state.selectedCategory == cat
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = if (isSelected) palette.primary else palette.surface,
                            border = BorderStroke(1.dp, if (isSelected) palette.primary else BorderHairline),
                            modifier = Modifier
                                .height(48.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .semantics { selected = isSelected }
                                .clickable(role = Role.Tab) { onSelectCategory(cat) }
                                .testTag("category_chip_${cat.lowercase().replace(" ", "_")}")
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.padding(horizontal = 18.dp)
                            ) {
                                Text(
                                    text = cat,
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                    color = if (isSelected) Color.White else palette.textPrimary
                                )
                            }
                        }
                    }
                }
            }

            // Price Range Filter Row
            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(priceRanges) { range ->
                        val isSelected = state.selectedPriceRange == range
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = if (isSelected) palette.primarySoft else palette.surface,
                            border = BorderStroke(1.dp, if (isSelected) palette.primaryBorder else BorderHairline),
                            modifier = Modifier
                                .height(40.dp)
                                .clip(RoundedCornerShape(50))
                                .semantics { selected = isSelected }
                                .clickable(role = Role.RadioButton) { onSelectPriceRange(range) }
                        ) {
                            Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 14.dp)) {
                                Text(
                                    text = if (range == "All") "Any Price" else range,
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                                    ),
                                    color = if (isSelected) palette.primary else InkSecondary
                                )
                            }
                        }
                    }
                }
            }

            // Scrollable Sort Row (never overflows on 320dp screens or 1.3x font scale)
            item {
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    item {
                        Text(
                            text = "Sort:",
                            style = MaterialTheme.typography.labelMedium,
                            color = InkMuted,
                            modifier = Modifier.padding(end = 2.dp)
                        )
                    }
                    items(sortOptions) { (key, label) ->
                        val isSelected = state.selectedSort == key
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = if (isSelected) palette.primarySoft else palette.surface,
                            border = BorderStroke(1.dp, if (isSelected) palette.primaryBorder else BorderHairline),
                            modifier = Modifier
                                .height(40.dp)
                                .clip(RoundedCornerShape(50))
                                .semantics { selected = isSelected }
                                .clickable(role = Role.RadioButton) { onSelectSort(key) }
                        ) {
                            Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 14.dp)) {
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                                    ),
                                    color = if (isSelected) palette.primary else InkSecondary
                                )
                            }
                        }
                    }
                }
            }

            if (filtered.isEmpty() && !state.isSearchingProducts) {
                item {
                    Surface(
                        shape = RoundedCornerShape(22.dp),
                        color = palette.surface,
                        border = BorderStroke(1.dp, BorderHairline),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(28.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                text = if (state.searchQuery.isNotBlank()) {
                                    "No products found for \"${state.searchQuery.trim()}\""
                                } else {
                                    "No products match these filters"
                                },
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                color = palette.textPrimary,
                                textAlign = TextAlign.Center
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = "Try searching for HP, Canon, Dell, or tap Show All Products.",
                                style = MaterialTheme.typography.bodySmall,
                                color = InkSecondary,
                                textAlign = TextAlign.Center
                            )
                            Spacer(modifier = Modifier.height(16.dp))
                            Button(
                                onClick = onResetFilters,
                                shape = RoundedCornerShape(14.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = palette.primary,
                                    contentColor = Color.White
                                ),
                                modifier = Modifier.height(48.dp).testTag("empty_reset_filters_button")
                            ) {
                                Text("Show All Products", fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            } else {
                items(
                    items = productRows,
                    key = { rowProducts -> rowProducts.joinToString("_") { it.id } },
                    contentType = { "shop_product_row" }
                ) { rowProducts ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        rowProducts.forEach { product ->
                            BlinkitProductCard(
                                product = product,
                                quantityInCart = state.cartQuantityFor(product.id),
                                isWishlisted = product.id in state.wishlistIds,
                                onOpenDetail = { onOpenProduct(product) },
                                onIncrement = { onIncrementCart(product) },
                                onDecrement = { onDecrementCart(product.id) },
                                onToggleWishlist = { onToggleWishlist(product.id) },
                                wishlistEnabled = wishlistEnabled,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        repeat(columnsCount - rowProducts.size) {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ProductDetailDialog(
    product: Product,
    quantityInCart: Long,
    isWishlisted: Boolean = false,
    wishlistEnabled: Boolean = true,
    currentUserId: String = "",
    reviews: List<ProductReview> = emptyList(),
    isLoadingReviews: Boolean = false,
    isBusy: Boolean = false,
    onDismiss: () -> Unit,
    onIncrement: () -> Unit,
    onDecrement: () -> Unit,
    onToggleWishlist: () -> Unit = {},
    onRequestQuote: () -> Unit,
    onSubmitReview: (rating: Long, comment: String) -> Unit = { _, _ -> },
    onDeleteReview: () -> Unit = {},
    quoteRequestsEnabled: Boolean = true,
    productReviewsEnabled: Boolean = true
) {
    val myReview = remember(reviews, currentUserId) {
        if (currentUserId.isBlank()) null else reviews.firstOrNull { it.userId == currentUserId }
    }
    var selectedStars by rememberSaveable(product.id, myReview?.id) { mutableIntStateOf((myReview?.rating ?: 5L).toInt()) }
    var reviewText by rememberSaveable(product.id, myReview?.id) { mutableStateOf(myReview?.comment.orEmpty()) }
    val hasRealRatings = reviews.isNotEmpty() || product.reviewCount > 0L
    val displayRating = remember(product.rating, reviews) {
        if (reviews.isEmpty()) product.rating else reviews.map { it.rating }.average()
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(26.dp),
            color = SurfaceWhite,
            border = BorderStroke(1.dp, BorderHairline),
            modifier = Modifier
                .widthIn(max = 580.dp)
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 24.dp)
        ) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(22.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = if (product.stock > 0L) ActionGreenSoft else DangerSoft
                    ) {
                        Text(
                            text = if (product.stock > 0L) "In Stock • ${product.dispatchLabel}" else "Currently Out of Stock",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                            color = if (product.stock > 0L) ActionGreen else DangerRed,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (wishlistEnabled) {
                            IconButton(onClick = onToggleWishlist, modifier = Modifier.size(48.dp)) {
                                Icon(
                                    imageVector = if (isWishlisted) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                                    contentDescription = if (isWishlisted) "Remove from saved items" else "Save item",
                                    tint = if (isWishlisted) DangerRed else InkMuted
                                )
                            }
                        }
                        IconButton(onClick = onDismiss, modifier = Modifier.size(48.dp)) {
                            Icon(Icons.Filled.Close, contentDescription = "Close", tint = InkSecondary)
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(195.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .background(CanvasBg),
                    contentAlignment = Alignment.Center
                ) {
                    ProductCatalogImage(
                        imageKey = product.imageKey,
                        imageUrl = product.imageUrl,
                        contentDescription = product.name,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize().padding(16.dp)
                    )
                }

                Spacer(modifier = Modifier.height(16.dp))
                Text("${product.category} • SKU ${product.sku}", style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold), color = BrandBlue)
                Spacer(modifier = Modifier.height(2.dp))
                Text(product.name, style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.ExtraBold), color = InkPrimary)

                Spacer(modifier = Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(formatInr(product.price), style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.ExtraBold), color = InkPrimary)
                    if (product.mrp > product.price) {
                        Text(
                            formatInr(product.mrp),
                            style = MaterialTheme.typography.bodyMedium.copy(textDecoration = TextDecoration.LineThrough),
                            color = InkMuted
                        )
                        Surface(shape = RoundedCornerShape(8.dp), color = BrandBlueSoft) {
                            Text(
                                "${product.discountPercent}% OFF",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = BrandBlue,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                    }
                }
                Text("Inclusive of 18% GST • HSN ${product.effectiveHsnCode}", style = MaterialTheme.typography.labelSmall, color = InkMuted)

                Spacer(modifier = Modifier.height(14.dp))
                Text(product.description, style = MaterialTheme.typography.bodyMedium, color = InkSecondary)

                if (product.specs.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(16.dp))
                    Text("Highlights", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = InkPrimary)
                    Spacer(modifier = Modifier.height(8.dp))
                    product.specs.forEach { spec ->
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 4.dp)) {
                            Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = ActionGreen, modifier = Modifier.size(17.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(spec, style = MaterialTheme.typography.bodyMedium, color = InkPrimary)
                        }
                    }
                }

                Spacer(modifier = Modifier.height(22.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    if (quoteRequestsEnabled) {
                        OutlinedButton(
                            onClick = onRequestQuote,
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, BrandBlueBorder),
                            modifier = Modifier
                                .weight(1f)
                                .height(52.dp)
                                .testTag("detail_request_quote_button")
                        ) {
                            Icon(Icons.Filled.RequestQuote, contentDescription = null, tint = BrandBlue, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Bulk Price", color = BrandBlue, fontWeight = FontWeight.Bold)
                        }
                    }

                    if (quantityInCart == 0L) {
                        Button(
                            onClick = onIncrement,
                            enabled = product.stock > 0L,
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = BrandBlue, contentColor = Color.White),
                            modifier = Modifier.weight(1f).height(52.dp).testTag("detail_add_to_cart_button")
                        ) {
                            Text(
                                text = if (product.stock > 0L) "Add to Cart" else "Out of Stock",
                                fontWeight = FontWeight.ExtraBold
                            )
                        }
                    } else {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = BrandBlue,
                            modifier = Modifier.weight(1f).height(52.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceEvenly,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                IconButton(onClick = onDecrement, modifier = Modifier.size(48.dp)) {
                                    Icon(Icons.Filled.Remove, contentDescription = "Decrease", tint = Color.White)
                                }
                                Text("$quantityInCart", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.ExtraBold), color = Color.White)
                                IconButton(onClick = onIncrement, modifier = Modifier.size(48.dp)) {
                                    Icon(Icons.Filled.Add, contentDescription = "Increase", tint = Color.White)
                                }
                            }
                        }
                    }
                }

                if (productReviewsEnabled) {
                    Spacer(modifier = Modifier.height(22.dp))
                    HorizontalDivider(color = BorderHairline)
                    Spacer(modifier = Modifier.height(16.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Customer Reviews (${reviews.size})",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = InkPrimary
                        )
                        if (hasRealRatings) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Filled.Star, contentDescription = null, tint = StarYellow, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = String.format(java.util.Locale.US, "%.1f", displayRating),
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                    color = InkPrimary
                                )
                            }
                        } else {
                            Text("New Arrival", style = MaterialTheme.typography.labelMedium, color = BrandBlue, fontWeight = FontWeight.Bold)
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = CanvasBg,
                        border = BorderStroke(1.dp, BorderHairline),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text(
                                text = if (myReview != null) "Update Your Review" else "Write a Review",
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                color = InkPrimary
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically) {
                                (1..5).forEach { star ->
                                    IconButton(
                                        onClick = { selectedStars = star },
                                        modifier = Modifier.size(48.dp).testTag("review_star_$star")
                                    ) {
                                        Icon(
                                            imageVector = if (star <= selectedStars) Icons.Filled.Star else Icons.Outlined.StarOutline,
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
                                modifier = Modifier.fillMaxWidth().testTag("review_comment_input")
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                Button(
                                    onClick = { onSubmitReview(selectedStars.toLong(), reviewText) },
                                    enabled = !isBusy && (currentUserId.isBlank() || reviewText.trim().length in 3..600),
                                    shape = RoundedCornerShape(12.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = BrandBlue, contentColor = Color.White),
                                    modifier = Modifier.weight(1f).height(48.dp).testTag("submit_review_button")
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
                                        modifier = Modifier.height(48.dp).testTag("delete_review_button")
                                    ) {
                                        Icon(Icons.Filled.DeleteOutline, contentDescription = "Delete review", tint = DangerRed, modifier = Modifier.size(18.dp))
                                    }
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    if (isLoadingReviews) {
                        Box(modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(color = BrandBlue, strokeWidth = 2.dp, modifier = Modifier.size(22.dp))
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
                                    color = SurfaceWhite,
                                    border = BorderStroke(1.dp, BorderHairline),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                                Text(review.authorName, style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold), color = InkPrimary)
                                                if (review.verifiedBuyer) {
                                                    Surface(shape = RoundedCornerShape(50), color = ActionGreenSoft) {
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
                                                Icon(Icons.Filled.Star, contentDescription = null, tint = StarYellow, modifier = Modifier.size(14.dp))
                                                Spacer(modifier = Modifier.width(2.dp))
                                                Text("${review.rating}/5", style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold), color = InkPrimary)
                                            }
                                        }
                                        Text(review.comment, style = MaterialTheme.typography.bodySmall, color = InkSecondary)
                                        Text(formatTimestamp(review.updatedAt ?: review.createdAt), style = MaterialTheme.typography.labelSmall, color = InkMuted)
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
fun QuoteRequestDialog(
    product: Product,
    defaultName: String,
    defaultEmail: String,
    defaultPhone: String,
    isBusy: Boolean = false,
    onDismiss: () -> Unit,
    onSubmit: (name: String, email: String, phone: String, qty: Long, notes: String) -> Unit
) {
    var name by rememberSaveable(product.id) { mutableStateOf(defaultName) }
    var email by rememberSaveable(product.id) { mutableStateOf(defaultEmail) }
    var phone by rememberSaveable(product.id) { mutableStateOf(defaultPhone) }
    var qty by rememberSaveable(product.id) { mutableStateOf("5") }
    var notes by rememberSaveable(product.id) { mutableStateOf("") }
    val parsedQty = qty.toLongOrNull() ?: 0L

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = SurfaceWhite,
            border = BorderStroke(1.dp, BorderHairline),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(22.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text("Ask for Bulk Price", style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.ExtraBold), color = InkPrimary)
                Text(product.name, style = MaterialTheme.typography.bodyMedium, color = BrandBlue, fontWeight = FontWeight.SemiBold)
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Your Name *") }, singleLine = true, keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words), modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = email, onValueChange = { email = it }, label = { Text("Email *") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email), modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = phone, onValueChange = { phone = it }, label = { Text("Phone Number *") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone), modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = qty, onValueChange = { qty = it.filter(Char::isDigit) }, label = { Text("How many units? *") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = notes, onValueChange = { notes = it }, label = { Text("Extra Notes / GSTIN (Optional)") }, modifier = Modifier.fillMaxWidth())

                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth().padding(top = 6.dp)) {
                    OutlinedButton(onClick = onDismiss, shape = RoundedCornerShape(12.dp), modifier = Modifier.weight(1f).height(48.dp)) {
                        Text("Cancel")
                    }
                    Button(
                        onClick = {
                            onSubmit(name, email, phone, parsedQty.coerceAtLeast(1L), notes)
                        },
                        enabled = !isBusy && InputValidators.isValidQuoteInput(name, email, phone, parsedQty),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = BrandBlue, contentColor = Color.White),
                        modifier = Modifier.weight(1f).height(48.dp).testTag("submit_quote_button")
                    ) {
                        Text("Send Request", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}
