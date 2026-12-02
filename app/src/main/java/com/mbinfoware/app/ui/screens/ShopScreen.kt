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
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.mbinfoware.app.data.model.InputValidators
import com.mbinfoware.app.data.model.Product
import com.mbinfoware.app.ui.components.BlinkitProductCard
import com.mbinfoware.app.ui.theme.BorderHairline
import com.mbinfoware.app.ui.theme.BrandBlue
import com.mbinfoware.app.ui.theme.InkMuted
import com.mbinfoware.app.ui.theme.InkPrimary
import com.mbinfoware.app.ui.theme.InkSecondary
import com.mbinfoware.app.ui.theme.LocalStorefrontThemePalette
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
