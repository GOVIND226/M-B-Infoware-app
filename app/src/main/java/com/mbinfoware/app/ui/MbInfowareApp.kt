package com.mbinfoware.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LocalShipping
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Storefront
import androidx.compose.material.icons.outlined.Build
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.LocalShipping
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Storefront
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mbinfoware.app.data.model.AppPage
import com.mbinfoware.app.ui.components.MbTopHeader
import com.mbinfoware.app.ui.components.StickyBusinessCta
import com.mbinfoware.app.ui.screens.AboutScreen
import com.mbinfoware.app.ui.screens.AccountDashboardScreen
import com.mbinfoware.app.ui.screens.CartBottomSheet
import com.mbinfoware.app.ui.screens.CheckoutScreen
import com.mbinfoware.app.ui.screens.ContactScreen
import com.mbinfoware.app.ui.screens.FaqScreen
import com.mbinfoware.app.ui.screens.HomeScreen
import com.mbinfoware.app.ui.screens.LoginScreen
import com.mbinfoware.app.ui.screens.OrderConfirmationScreen
import com.mbinfoware.app.ui.screens.OrderTrackingScreen
import com.mbinfoware.app.ui.screens.ProductDetailDialog
import com.mbinfoware.app.ui.screens.QuoteRequestDialog
import com.mbinfoware.app.ui.screens.ServiceScreen
import com.mbinfoware.app.ui.screens.ShopScreen
import com.mbinfoware.app.ui.screens.TaxInvoiceDialog
import com.mbinfoware.app.ui.theme.BrandBlue
import com.mbinfoware.app.ui.theme.BrandSoft
import com.mbinfoware.app.ui.theme.Slate500
import com.mbinfoware.app.ui.theme.SurfaceWhite
import com.mbinfoware.app.ui.viewmodel.StoreViewModel

private data class BottomNavEntry(
    val page: AppPage,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
)

@Composable
fun MbInfowareApp(viewModel: StoreViewModel) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(state.snackbarMessage) {
        val msg = state.snackbarMessage
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            viewModel.clearSnackbar()
        }
    }

    // Back handling for custom state navigation
    BackHandler(enabled = state.currentPage != AppPage.HOME) {
        viewModel.navigateBack()
    }

    val navEntries = remember(state.user) {
        listOf(
            BottomNavEntry(AppPage.HOME, "Home", Icons.Filled.Home, Icons.Outlined.Home),
            BottomNavEntry(AppPage.SHOP, "Shop", Icons.Filled.Storefront, Icons.Outlined.Storefront),
            BottomNavEntry(AppPage.SERVICE, "Service", Icons.Filled.Build, Icons.Outlined.Build),
            BottomNavEntry(AppPage.TRACK_ORDER, "Track", Icons.Filled.LocalShipping, Icons.Outlined.LocalShipping),
            BottomNavEntry(
                if (state.user != null) AppPage.ACCOUNT else AppPage.LOGIN,
                "Account",
                Icons.Filled.Person,
                Icons.Outlined.Person
            )
        )
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useNavRail = maxWidth >= 680.dp

        Scaffold(
            containerColor = SurfaceWhite,
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            topBar = {
                MbTopHeader(
                    currentPage = state.currentPage,
                    isLoggedIn = state.user != null,
                    cartCount = state.cartItemCount,
                    searchQuery = state.searchQuery,
                    onSearchChange = viewModel::updateSearchQuery,
                    onNavigate = viewModel::navigateTo,
                    onCartClick = { viewModel.setCartSheetOpen(true) }
                )
            },
            bottomBar = {
                if (!useNavRail && state.currentPage != AppPage.CHECKOUT) {
                    NavigationBar(
                        containerColor = SurfaceWhite,
                        tonalElevation = 4.dp
                    ) {
                        navEntries.forEach { entry ->
                            val selected = state.currentPage == entry.page ||
                                (entry.label == "Account" && (state.currentPage == AppPage.ACCOUNT || state.currentPage == AppPage.LOGIN))
                            NavigationBarItem(
                                selected = selected,
                                onClick = { viewModel.navigateTo(entry.page) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) entry.selectedIcon else entry.unselectedIcon,
                                        contentDescription = entry.label
                                    )
                                },
                                label = { Text(entry.label) },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = BrandBlue,
                                    selectedTextColor = BrandBlue,
                                    indicatorColor = BrandSoft,
                                    unselectedIconColor = Slate500,
                                    unselectedTextColor = Slate500
                                ),
                                modifier = Modifier.testTag("bottom_nav_${entry.label.lowercase()}")
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useNavRail) {
                    NavigationRail(containerColor = SurfaceWhite) {
                        navEntries.forEach { entry ->
                            val selected = state.currentPage == entry.page ||
                                (entry.label == "Account" && (state.currentPage == AppPage.ACCOUNT || state.currentPage == AppPage.LOGIN))
                            NavigationRailItem(
                                selected = selected,
                                onClick = { viewModel.navigateTo(entry.page) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) entry.selectedIcon else entry.unselectedIcon,
                                        contentDescription = entry.label
                                    )
                                },
                                label = { Text(entry.label) },
                                colors = NavigationRailItemDefaults.colors(
                                    selectedIconColor = BrandBlue,
                                    selectedTextColor = BrandBlue,
                                    indicatorColor = BrandSoft
                                )
                            )
                        }
                    }
                }

                Box(modifier = Modifier.weight(1f).fillMaxSize()) {
                    when (state.currentPage) {
                        AppPage.HOME -> HomeScreen(
                            products = state.products,
                            wishlist = state.wishlist,
                            isLoggedIn = state.user != null,
                            onNavigate = viewModel::navigateTo,
                            onCategoryClick = viewModel::openCategory,
                            onAddToCart = viewModel::addToCart,
                            onViewProduct = viewModel::viewProductDetails,
                            onRequestQuote = viewModel::openQuoteModal,
                            onToggleWishlist = viewModel::toggleWishlist
                        )

                        AppPage.SHOP -> ShopScreen(
                            products = state.filteredProducts,
                            wishlist = state.wishlist,
                            isLoggedIn = state.user != null,
                            searchQuery = state.searchQuery,
                            selectedCategory = state.selectedCategory,
                            priceRange = state.priceRange,
                            sortBy = state.sortBy,
                            onCategoryChange = viewModel::setCategoryFilter,
                            onPriceRangeChange = viewModel::setPriceRangeFilter,
                            onSortByChange = viewModel::setSortBy,
                            onResetFilters = viewModel::resetShopFilters,
                            onAddToCart = viewModel::addToCart,
                            onViewProduct = viewModel::viewProductDetails,
                            onRequestQuote = viewModel::openQuoteModal,
                            onToggleWishlist = viewModel::toggleWishlist,
                            onNavigate = viewModel::navigateTo
                        )

                        AppPage.SERVICE -> ServiceScreen(
                            user = state.user,
                            serviceTickets = state.serviceTickets,
                            lastRaisedTicketNumber = state.lastRaisedTicketNumber,
                            trackedTicket = state.trackedTicket,
                            ticketTrackError = state.ticketTrackError,
                            onRaiseTicket = viewModel::raiseServiceTicket,
                            onTrackTicket = viewModel::trackServiceTicket,
                            onNavigate = viewModel::navigateTo
                        )

                        AppPage.TRACK_ORDER -> OrderTrackingScreen(
                            isLoggedIn = state.user != null,
                            recentOrders = state.allRecentOrders,
                            trackedOrder = state.trackedOrder,
                            errorMsg = state.orderTrackError,
                            onTrackOrder = viewModel::trackOrder,
                            onViewInvoice = viewModel::viewInvoice,
                            onNavigate = viewModel::navigateTo
                        )

                        AppPage.LOGIN -> LoginScreen(
                            authError = state.authError,
                            authSuccess = state.authSuccess,
                            onLogin = viewModel::login,
                            onRegister = viewModel::register,
                            onFaceQuickSignIn = viewModel::loginWithFaceQuickDemo,
                            onNavigate = viewModel::navigateTo
                        )

                        AppPage.ACCOUNT -> {
                            val currentUser = state.user
                            if (currentUser != null) {
                                AccountDashboardScreen(
                                    user = currentUser,
                                    addresses = state.addresses,
                                    orders = state.userOrders,
                                    wishlistIds = state.wishlist,
                                    products = state.products,
                                    onUpdateProfile = viewModel::updateProfile,
                                    onEnableFaceId = viewModel::enableFaceIdForCurrentUser,
                                    onSaveAddress = viewModel::saveAddress,
                                    onSetDefaultAddress = viewModel::setDefaultAddress,
                                    onDeleteAddress = viewModel::deleteAddress,
                                    onRemoveFromWishlist = viewModel::toggleWishlist,
                                    onAddToCart = viewModel::addToCart,
                                    onViewInvoice = viewModel::viewInvoice,
                                    onLogout = viewModel::logout,
                                    onNavigate = viewModel::navigateTo
                                )
                            } else {
                                LoginScreen(
                                    authError = state.authError,
                                    authSuccess = state.authSuccess,
                                    onLogin = viewModel::login,
                                    onRegister = viewModel::register,
                                    onFaceQuickSignIn = viewModel::loginWithFaceQuickDemo,
                                    onNavigate = viewModel::navigateTo
                                )
                            }
                        }

                        AppPage.CHECKOUT -> CheckoutScreen(
                            user = state.user,
                            defaultAddress = state.addresses.firstOrNull { it.isDefault } ?: state.addresses.firstOrNull(),
                            cart = state.cart,
                            subtotal = state.cartSubtotal,
                            shipping = state.cartShipping,
                            total = state.cartTotal,
                            onBackToCart = {
                                viewModel.navigateBack()
                                viewModel.setCartSheetOpen(true)
                            },
                            onPlaceOrder = viewModel::placeOrder
                        )

                        AppPage.ORDER_CONFIRMATION -> OrderConfirmationScreen(
                            order = state.lastCompletedOrder,
                            onContinueShopping = { viewModel.navigateTo(AppPage.SHOP) },
                            onTrackOrder = { orderNum ->
                                viewModel.trackOrder(orderNum)
                                viewModel.navigateTo(AppPage.TRACK_ORDER)
                            },
                            onViewInvoice = viewModel::viewInvoice
                        )

                        AppPage.ABOUT -> AboutScreen(
                            isLoggedIn = state.user != null,
                            onNavigate = viewModel::navigateTo
                        )

                        AppPage.CONTACT -> ContactScreen(
                            isLoggedIn = state.user != null,
                            contactSubmitted = state.contactSubmitted,
                            onSubmitContact = viewModel::submitContact,
                            onResetFlag = viewModel::resetContactFlag,
                            onNavigate = viewModel::navigateTo
                        )

                        AppPage.FAQ -> FaqScreen(
                            isLoggedIn = state.user != null,
                            onNavigate = viewModel::navigateTo
                        )
                    }

                    // Sticky WhatsApp + Call floating CTAs matching website
                    if (state.currentPage != AppPage.CHECKOUT) {
                        StickyBusinessCta(
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .padding(end = 16.dp, bottom = 16.dp)
                        )
                    }
                }
            }
        }
    }

    // Shopping Cart Bottom Sheet
    if (state.showCartSheet) {
        CartBottomSheet(
            cart = state.cart,
            subtotal = state.cartSubtotal,
            shipping = state.cartShipping,
            total = state.cartTotal,
            onDismiss = { viewModel.setCartSheetOpen(false) },
            onUpdateQuantity = viewModel::updateCartQuantity,
            onRemoveItem = viewModel::removeFromCart,
            onProceedToCheckout = viewModel::proceedToCheckout
        )
    }

    // Product Detail Dialog
    state.selectedProduct?.let { product ->
        ProductDetailDialog(
            product = product,
            isWishlisted = state.wishlist.contains(product.id),
            onDismiss = { viewModel.viewProductDetails(null) },
            onAddToCart = { viewModel.addToCart(product) },
            onRequestQuote = { viewModel.openQuoteModal(product) },
            onToggleWishlist = { viewModel.toggleWishlist(product.id) }
        )
    }

    // Quote Request Dialog
    state.quoteProduct?.let { product ->
        QuoteRequestDialog(
            product = product,
            defaultName = state.user?.name.orEmpty(),
            defaultEmail = state.user?.email.orEmpty(),
            defaultPhone = state.user?.phone.orEmpty(),
            quoteSuccessId = state.quoteSuccessId,
            onDismiss = { viewModel.openQuoteModal(null) },
            onSubmit = { name, phone, email, qty, notes ->
                viewModel.submitQuote(product, name, phone, email, qty, notes)
            }
        )
    }

    // Tax Invoice Viewer Dialog
    state.viewingInvoice?.let { order ->
        TaxInvoiceDialog(
            order = order,
            onDismiss = { viewModel.viewInvoice(null) }
        )
    }
}
