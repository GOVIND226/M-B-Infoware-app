package com.mbinfoware.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Autorenew
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.LocalShipping
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.outlined.FavoriteBorder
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.mbinfoware.app.data.model.AppPage
import com.mbinfoware.app.data.model.Product
import com.mbinfoware.app.data.model.formatInr
import com.mbinfoware.app.ui.components.MbFooter
import com.mbinfoware.app.ui.components.ProductCard
import com.mbinfoware.app.ui.theme.BrandBlue
import com.mbinfoware.app.ui.theme.BrandBlue100
import com.mbinfoware.app.ui.theme.BrandBlue200
import com.mbinfoware.app.ui.theme.BrandBlueDark
import com.mbinfoware.app.ui.theme.BrandSoft
import com.mbinfoware.app.ui.theme.DangerRed
import com.mbinfoware.app.ui.theme.Slate100
import com.mbinfoware.app.ui.theme.Slate200
import com.mbinfoware.app.ui.theme.Slate400
import com.mbinfoware.app.ui.theme.Slate50
import com.mbinfoware.app.ui.theme.Slate500
import com.mbinfoware.app.ui.theme.Slate600
import com.mbinfoware.app.ui.theme.Slate700
import com.mbinfoware.app.ui.theme.Slate900
import com.mbinfoware.app.ui.theme.StarYellow
import com.mbinfoware.app.ui.theme.SuccessBorder
import com.mbinfoware.app.ui.theme.SuccessGreen
import com.mbinfoware.app.ui.theme.SuccessSoft
import com.mbinfoware.app.ui.theme.SuccessText
import com.mbinfoware.app.ui.theme.SurfaceWhite
import com.mbinfoware.app.ui.theme.WarningBorder
import com.mbinfoware.app.ui.theme.WarningSoft
import com.mbinfoware.app.ui.theme.WarningText
import com.mbinfoware.app.ui.theme.cyberGridBackground

@Composable
fun ShopScreen(
    products: List<Product>,
    wishlist: Set<Int>,
    isLoggedIn: Boolean,
    searchQuery: String,
    selectedCategory: String,
    priceRange: String,
    sortBy: String,
    onCategoryChange: (String) -> Unit,
    onPriceRangeChange: (String) -> Unit,
    onSortByChange: (String) -> Unit,
    onResetFilters: () -> Unit,
    onAddToCart: (Product) -> Unit,
    onViewProduct: (Product) -> Unit,
    onRequestQuote: (Product) -> Unit,
    onToggleWishlist: (Int) -> Unit,
    onNavigate: (AppPage) -> Unit
) {
    val categoryOptions = listOf(
        "all" to "All Products",
        "printers" to "Printers",
        "accessories" to "Accessories",
        "toner&ink" to "Toner & Ink"
    )
    val priceOptions = listOf(
        "all" to "All Prices",
        "under-5000" to "Under ₹5,000",
        "5000-15000" to "₹5,000 - ₹15,000",
        "15000-30000" to "₹15,000 - ₹30,000",
        "above-30000" to "Above ₹30,000"
    )
    val sortOptions = listOf(
        "featured" to "Featured",
        "price-low" to "Price: Low to High",
        "price-high" to "Price: High to Low",
        "rating" to "Highest Rated"
    )

    LazyColumn(
        modifier = Modifier
            .fillMaxWidth()
            .cyberGridBackground()
            .testTag("shop_screen")
    ) {
        item {
            Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = 20.dp)) {
                Text(
                    text = "Shop Premium Tech",
                    style = MaterialTheme.typography.displayMedium.copy(color = Slate900)
                )

                if (searchQuery.isNotBlank()) {
                    Spacer(Modifier.height(12.dp))
                    Surface(
                        color = BrandSoft,
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, BrandBlue200),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "Search results for: \"$searchQuery\"",
                            style = MaterialTheme.typography.titleSmall.copy(color = BrandBlueDark),
                            modifier = Modifier.padding(14.dp)
                        )
                    }
                }

                Spacer(Modifier.height(16.dp))

                // Filters Card matching ShopPage sidebar
                Card(
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
                    border = BorderStroke(1.dp, Slate200),
                    elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Filters", style = MaterialTheme.typography.titleMedium.copy(color = Slate900))
                            TextButton(
                                onClick = onResetFilters,
                                modifier = Modifier.testTag("shop_reset_filters")
                            ) {
                                Text("Reset filters", color = BrandBlue, fontWeight = FontWeight.SemiBold)
                            }
                        }

                        Text("Category", style = MaterialTheme.typography.labelMedium.copy(color = Slate700))
                        Spacer(Modifier.height(6.dp))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            categoryOptions.forEach { (key, label) ->
                                FilterChip(
                                    selected = selectedCategory == key,
                                    onClick = { onCategoryChange(key) },
                                    label = { Text(label) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = BrandBlue,
                                        selectedLabelColor = SurfaceWhite
                                    ),
                                    modifier = Modifier.testTag("filter_cat_$key")
                                )
                            }
                        }

                        Spacer(Modifier.height(10.dp))
                        Text("Price Range", style = MaterialTheme.typography.labelMedium.copy(color = Slate700))
                        Spacer(Modifier.height(6.dp))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            priceOptions.forEach { (key, label) ->
                                FilterChip(
                                    selected = priceRange == key,
                                    onClick = { onPriceRangeChange(key) },
                                    label = { Text(label) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = BrandSoft,
                                        selectedLabelColor = BrandBlueDark
                                    )
                                )
                            }
                        }

                        Spacer(Modifier.height(10.dp))
                        Text("Sort By", style = MaterialTheme.typography.labelMedium.copy(color = Slate700))
                        Spacer(Modifier.height(6.dp))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            sortOptions.forEach { (key, label) ->
                                FilterChip(
                                    selected = sortBy == key,
                                    onClick = { onSortByChange(key) },
                                    label = { Text(label) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = BrandSoft,
                                        selectedLabelColor = BrandBlueDark
                                    )
                                )
                            }
                        }
                    }
                }

                Spacer(Modifier.height(14.dp))
                Text(
                    text = "Showing ${products.size} products",
                    style = MaterialTheme.typography.bodyMedium.copy(color = Slate600)
                )
            }
        }

        if (products.isEmpty()) {
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 48.dp, horizontal = 24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(
                        imageVector = Icons.Filled.Inventory2,
                        contentDescription = null,
                        tint = Slate400,
                        modifier = Modifier.size(60.dp)
                    )
                    Spacer(Modifier.height(12.dp))
                    Text("No products found", style = MaterialTheme.typography.titleLarge.copy(color = Slate900))
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = if (searchQuery.isNotBlank()) "No results for \"$searchQuery\". Try adjusting your search or filters." else "Try adjusting your filters",
                        style = MaterialTheme.typography.bodyMedium.copy(color = Slate600),
                        textAlign = TextAlign.Center
                    )
                }
            }
        } else {
            items(products, key = { it.id }) { product ->
                Box(modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) {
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

        item {
            Spacer(Modifier.height(20.dp))
            MbFooter(isLoggedIn = isLoggedIn, onNavigate = onNavigate)
        }
    }
}

@Composable
fun ProductDetailDialog(
    product: Product,
    isWishlisted: Boolean,
    onDismiss: () -> Unit,
    onAddToCart: () -> Unit,
    onRequestQuote: () -> Unit,
    onToggleWishlist: () -> Unit
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Card(
            shape = RoundedCornerShape(24.dp),
            colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
            elevation = CardDefaults.cardElevation(defaultElevation = 10.dp),
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .heightIn(max = 720.dp)
                .testTag("product_detail_dialog")
        ) {
            Column {
                // Header
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Product Details", style = MaterialTheme.typography.titleLarge.copy(color = Slate900))
                    IconButton(onClick = onDismiss, modifier = Modifier.testTag("close_product_detail")) {
                        Icon(Icons.Filled.Close, contentDescription = "Close product details", tint = Slate600)
                    }
                }
                HorizontalDivider(color = Slate200)

                Column(
                    modifier = Modifier
                        .verticalScroll(rememberScrollState())
                        .padding(20.dp)
                ) {
                    // Image + Heart
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(210.dp)
                            .clip(RoundedCornerShape(18.dp))
                            .background(Slate100)
                    ) {
                        Image(
                            painter = painterResource(id = product.drawableRes()),
                            contentDescription = product.name,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.matchParentSize()
                        )
                        Surface(
                            shape = CircleShape,
                            color = SurfaceWhite,
                            shadowElevation = 3.dp,
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(10.dp)
                                .size(40.dp)
                        ) {
                            IconButton(onClick = onToggleWishlist) {
                                Icon(
                                    imageVector = if (isWishlisted) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                                    contentDescription = "Wishlist",
                                    tint = if (isWishlisted) DangerRed else Slate400
                                )
                            }
                        }
                    }

                    Spacer(Modifier.height(16.dp))

                    // Rating
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        repeat(5) { idx ->
                            Icon(
                                imageVector = Icons.Filled.Star,
                                contentDescription = null,
                                tint = if (idx < product.rating.toInt()) StarYellow else Slate200,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                        Spacer(Modifier.width(6.dp))
                        Text("(${product.reviews} reviews)", style = MaterialTheme.typography.bodySmall.copy(color = Slate600))
                    }

                    Spacer(Modifier.height(8.dp))
                    Text(product.name, style = MaterialTheme.typography.headlineMedium.copy(color = Slate900))

                    Spacer(Modifier.height(12.dp))
                    Row(
                        verticalAlignment = Alignment.Bottom,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = formatInr(product.price),
                            style = MaterialTheme.typography.displayMedium.copy(color = BrandBlue)
                        )
                        if (product.originalPrice > product.price) {
                            Text(
                                text = formatInr(product.originalPrice),
                                style = MaterialTheme.typography.titleMedium.copy(
                                    color = Slate400,
                                    textDecoration = TextDecoration.LineThrough
                                )
                            )
                        }
                    }

                    if (product.originalPrice > product.price) {
                        Spacer(Modifier.height(8.dp))
                        Surface(color = SuccessSoft, shape = RoundedCornerShape(50)) {
                            Text(
                                text = "Save ${formatInr(product.originalPrice - product.price)}",
                                style = MaterialTheme.typography.labelMedium.copy(color = SuccessText),
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                            )
                        }
                    }

                    Spacer(Modifier.height(16.dp))
                    Text("Key Features", style = MaterialTheme.typography.titleMedium.copy(color = Slate900))
                    Spacer(Modifier.height(8.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        product.specs.forEach { spec ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    Icons.Filled.CheckCircle,
                                    contentDescription = null,
                                    tint = BrandBlue,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(spec, style = MaterialTheme.typography.bodyMedium.copy(color = Slate700))
                            }
                        }
                    }

                    Spacer(Modifier.height(16.dp))
                    Surface(
                        color = if (product.inStock) SuccessSoft else WarningSoft,
                        border = BorderStroke(1.dp, if (product.inStock) SuccessBorder else WarningBorder),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(14.dp)
                        ) {
                            Icon(
                                imageVector = if (product.inStock) Icons.Filled.CheckCircle else Icons.Filled.ErrorOutline,
                                contentDescription = null,
                                tint = if (product.inStock) SuccessGreen else WarningText,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = if (product.inStock) "In Stock - Ready to Ship" else "Currently unavailable - request a quote for availability",
                                style = MaterialTheme.typography.titleSmall.copy(
                                    color = if (product.inStock) SuccessText else WarningText
                                )
                            )
                        }
                    }

                    Spacer(Modifier.height(16.dp))
                    Button(
                        onClick = {
                            onAddToCart()
                            onDismiss()
                        },
                        enabled = product.inStock,
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = BrandBlue),
                        contentPadding = PaddingValues(vertical = 15.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("detail_add_to_cart")
                    ) {
                        Icon(Icons.Filled.ShoppingCart, contentDescription = null, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(if (product.inStock) "Add to Cart" else "Out of Stock", style = MaterialTheme.typography.titleSmall)
                    }

                    Spacer(Modifier.height(10.dp))
                    OutlinedButton(
                        onClick = {
                            onDismiss()
                            onRequestQuote()
                        },
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, BrandBlue100),
                        colors = ButtonDefaults.outlinedButtonColors(containerColor = BrandSoft, contentColor = BrandBlue),
                        contentPadding = PaddingValues(vertical = 15.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("detail_request_quote")
                    ) {
                        Text("Request Quote", style = MaterialTheme.typography.titleSmall)
                    }

                    Spacer(Modifier.height(16.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        listOf(
                            Icons.Filled.LocalShipping to "Free Delivery",
                            Icons.Filled.VerifiedUser to "Warranty",
                            Icons.Filled.Autorenew to "Easy Returns"
                        ).forEach { (icon, label) ->
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(Slate50)
                                    .padding(vertical = 12.dp, horizontal = 6.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Icon(icon, contentDescription = null, tint = BrandBlue, modifier = Modifier.size(22.dp))
                                Spacer(Modifier.height(4.dp))
                                Text(label, style = MaterialTheme.typography.labelSmall.copy(color = Slate600))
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
    quoteSuccessId: String?,
    onDismiss: () -> Unit,
    onSubmit: (name: String, phone: String, email: String, quantity: Int, notes: String) -> Unit
) {
    var name by remember { mutableStateOf(defaultName) }
    var phone by remember { mutableStateOf(defaultPhone) }
    var email by remember { mutableStateOf(defaultEmail) }
    var quantity by remember { mutableStateOf("1") }
    var notes by remember { mutableStateOf("") }
    var errorMsg by remember { mutableStateOf("") }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Card(
            shape = RoundedCornerShape(24.dp),
            colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .heightIn(max = 680.dp)
                .testTag("quote_request_dialog")
        ) {
            Column {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Request a Quote", style = MaterialTheme.typography.titleLarge.copy(color = Slate900))
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Filled.Close, contentDescription = "Close quote form", tint = Slate600)
                    }
                }
                HorizontalDivider(color = Slate200)

                Column(
                    modifier = Modifier
                        .verticalScroll(rememberScrollState())
                        .padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Surface(
                        color = BrandSoft,
                        border = BorderStroke(1.dp, BrandBlue100),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Text("Product", style = MaterialTheme.typography.labelMedium.copy(color = BrandBlueDark))
                            Text(product.name, style = MaterialTheme.typography.titleMedium.copy(color = Slate900))
                        }
                    }

                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text("Customer Name *") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = phone,
                        onValueChange = { phone = it },
                        label = { Text("Mobile Number *") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = email,
                        onValueChange = { email = it },
                        label = { Text("E-mail ID *") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = quantity,
                        onValueChange = { quantity = it.filter { c -> c.isDigit() } },
                        label = { Text("Quantity") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = notes,
                        onValueChange = { notes = it },
                        label = { Text("Notes") },
                        placeholder = { Text("Any requirement, delivery location, or GST details...") },
                        minLines = 3,
                        modifier = Modifier.fillMaxWidth()
                    )

                    if (errorMsg.isNotEmpty()) {
                        Text(errorMsg, color = DangerRed, style = MaterialTheme.typography.bodySmall)
                    }

                    Button(
                        onClick = {
                            if (name.isBlank() || phone.isBlank() || email.isBlank()) {
                                errorMsg = "Please complete all required fields."
                            } else {
                                errorMsg = ""
                                onSubmit(name, phone, email, quantity.toIntOrNull() ?: 1, notes)
                            }
                        },
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = BrandBlue),
                        contentPadding = PaddingValues(vertical = 14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("submit_quote_button")
                    ) {
                        Text("Submit Quote Request", style = MaterialTheme.typography.titleSmall)
                    }

                    if (quoteSuccessId != null) {
                        Surface(
                            color = SuccessSoft,
                            border = BorderStroke(1.dp, SuccessBorder),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                Text(
                                    "Quote request submitted. Our team will contact you shortly.",
                                    style = MaterialTheme.typography.titleSmall.copy(color = SuccessText)
                                )
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    "Quote reference: $quoteSuccessId",
                                    style = MaterialTheme.typography.bodySmall.copy(color = SuccessText, fontWeight = FontWeight.Bold)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
