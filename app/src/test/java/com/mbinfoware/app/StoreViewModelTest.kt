package com.mbinfoware.app

import androidx.lifecycle.SavedStateHandle
import com.mbinfoware.app.data.ai.AiModelStreamClient
import com.mbinfoware.app.data.ai.AiPromptTurn
import com.mbinfoware.app.data.ai.AiStreamChunk
import com.mbinfoware.app.data.ai.StoreAiAssistant
import com.mbinfoware.app.data.model.AiChatMessageRecord
import com.mbinfoware.app.data.model.AppPage
import com.mbinfoware.app.data.model.CartEntry
import com.mbinfoware.app.data.model.DefaultCatalogSeeds
import com.mbinfoware.app.data.model.OrderRecord
import com.mbinfoware.app.data.model.Product
import com.mbinfoware.app.data.model.ProductReview
import com.mbinfoware.app.data.model.QuoteRequest
import com.mbinfoware.app.data.model.SavedAddress
import com.mbinfoware.app.data.model.SecurityAuditLog
import com.mbinfoware.app.data.model.ServiceAreaConfig
import com.mbinfoware.app.data.model.StoreContactSettings
import com.mbinfoware.app.data.model.UserProfile
import com.mbinfoware.app.location.DetectedLocationAddress
import com.mbinfoware.app.data.repository.FirestoreStoreRepository
import com.mbinfoware.app.data.repository.ProductQueryStrategy
import com.mbinfoware.app.data.repository.ProductSearchSnapshot
import com.mbinfoware.app.ui.viewmodel.StoreViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class StoreViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    private class FakeStoreRepository : FirestoreStoreRepository() {
        var profileUpdatesCount = 0
        var addedAddressesCount = 0

        override fun observeProducts(uid: String): Flow<List<Product>> =
            flowOf(DefaultCatalogSeeds.products)

        override fun searchProductsRealtime(
            uid: String,
            category: String,
            rawQuery: String
        ): Flow<ProductSearchSnapshot> {
            val filtered = DefaultCatalogSeeds.products.filter {
                (category == "All" || it.category.equals(category, ignoreCase = true)) &&
                    it.matchesSearchQuery(rawQuery)
            }
            return flowOf(
                ProductSearchSnapshot(
                    products = filtered,
                    strategy = ProductQueryStrategy.ALL_ACTIVE,
                    queryLabel = "Fake Search",
                    appliedCategory = category,
                    appliedQuery = rawQuery
                )
            )
        }

        override fun observeProductReviews(uid: String, productId: String): Flow<List<ProductReview>> =
            flowOf(emptyList())

        override fun observeUserProfile(uid: String): Flow<UserProfile?> =
            flowOf(UserProfile(id = uid, userId = uid, name = "Govind", email = "govind@example.com", onboardingCompleted = false))

        override fun observeCart(uid: String): Flow<List<CartEntry>> = flowOf(emptyList())
        override fun observeAddresses(uid: String): Flow<List<SavedAddress>> = flowOf(emptyList())
        override fun observeWishlist(uid: String): Flow<Set<String>> = flowOf(emptySet())
        override fun observeSecurityLogs(uid: String): Flow<List<SecurityAuditLog>> = flowOf(emptyList())
        override fun observeOrders(uid: String): Flow<List<OrderRecord>> = flowOf(emptyList())
        override fun observeQuotes(uid: String): Flow<List<QuoteRequest>> = flowOf(emptyList())
        override fun observeAiChatMessages(uid: String): Flow<List<AiChatMessageRecord>> = flowOf(emptyList())
        override fun observeStoreContactSettings(): Flow<StoreContactSettings> = flowOf(StoreContactSettings())
        override fun observeServiceAreaConfig(): Flow<ServiceAreaConfig> = flowOf(ServiceAreaConfig.DEFAULT)
        override suspend fun seedCatalogIfBootstrapAdmin(): Result<Unit> = Result.success(Unit)
        override suspend fun syncFcmToken(uid: String): Result<Unit> = Result.success(Unit)

        var acceptedQuoteIds = mutableListOf<String>()

        override suspend fun acceptQuoteOffer(uid: String, quoteId: String): Result<Unit> {
            acceptedQuoteIds.add(quoteId)
            return Result.success(Unit)
        }

        override suspend fun updateProfile(
            uid: String,
            name: String,
            phone: String,
            onboardingCompleted: Boolean
        ): Result<Unit> {
            profileUpdatesCount++
            return Result.success(Unit)
        }

        override suspend fun addAddress(
            uid: String,
            label: String,
            recipientName: String,
            phone: String,
            street: String,
            city: String,
            pincode: String,
            setAsDefault: Boolean,
            existingAddresses: List<SavedAddress>
        ): Result<Unit> {
            addedAddressesCount++
            return Result.success(Unit)
        }
    }

    private val noopAiAssistant = StoreAiAssistant(
        object : AiModelStreamClient {
            override val modelName: String = "gemini-test"
            override val thinkingConfigLabel: String = "default"
            override fun streamContent(turns: List<AiPromptTurn>): Flow<AiStreamChunk> = emptyFlow()
        }
    )

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun guestMode_allowsBrowsingAndPromptsSignInForProtectedActions() = runTest(testDispatcher) {
        val repo = FakeStoreRepository()
        val vm = StoreViewModel(
            repository = repo,
            currentUserId = "",
            aiAssistant = noopAiAssistant,
            savedStateHandle = SavedStateHandle()
        )
        advanceUntilIdle()

        assertTrue(vm.uiState.value.isGuestMode)
        assertFalse(vm.uiState.value.isLoadingProfile)
        assertEquals(DefaultCatalogSeeds.products.size, vm.uiState.value.products.size)

        // Navigating to public screens works without prompting sign-in
        vm.navigateTo(AppPage.SHOP, category = "Printers")
        assertEquals(AppPage.SHOP, vm.uiState.value.currentPage)
        assertFalse(vm.uiState.value.isSignInSheetOpen)

        vm.navigateTo(AppPage.PRIVACY_POLICY)
        assertEquals(AppPage.PRIVACY_POLICY, vm.uiState.value.currentPage)
        assertFalse(vm.uiState.value.isSignInSheetOpen)

        // Adding to cart in Guest Mode opens sign-in prompt cleanly
        val canon = DefaultCatalogSeeds.products.first()
        vm.incrementCart(canon)
        assertTrue(vm.uiState.value.isSignInSheetOpen)
        assertNotNull(vm.uiState.value.signInPromptMessage)

        // Back navigation dismisses the sign-in prompt first
        assertTrue(vm.navigateBack())
        assertFalse(vm.uiState.value.isSignInSheetOpen)

        // AI chat in Guest Mode also prompts sign-in cleanly
        vm.setAiChatOpen(true)
        assertTrue(vm.uiState.value.isSignInSheetOpen)
        assertFalse(vm.uiState.value.isAiChatOpen)
    }

    @Test
    fun navigationAndGlobalSearch_resetStickyCategoryAndKeepBottomTabHistoryClean() = runTest(testDispatcher) {
        val savedState = SavedStateHandle()
        val vm = StoreViewModel(
            repository = FakeStoreRepository(),
            currentUserId = "",
            aiAssistant = noopAiAssistant,
            savedStateHandle = savedState
        )
        advanceUntilIdle()

        // Select a specific category + price range, then run a global header search
        vm.navigateTo(AppPage.SHOP, category = "Printers", isBottomTab = true)
        vm.selectPriceRange("Above ₹10,000")
        assertEquals("Printers", vm.uiState.value.selectedCategory)

        vm.updateSearchQuery("dell")
        vm.submitGlobalSearch()
        assertEquals(AppPage.SHOP, vm.uiState.value.currentPage)
        assertEquals("All", vm.uiState.value.selectedCategory)
        assertEquals("All", vm.uiState.value.selectedPriceRange)

        // Switching across multiple bottom tabs never builds an infinite back-stack loop
        vm.navigateTo(AppPage.SHOP, isBottomTab = true)
        vm.navigateTo(AppPage.ORDERS, isBottomTab = true)
        vm.navigateTo(AppPage.ACCOUNT, isBottomTab = true)
        assertEquals(listOf(AppPage.HOME), vm.uiState.value.pageHistory)
        assertEquals("ACCOUNT", savedState.get<String>("saved_app_page"))

        // Single Back press from any bottom tab returns straight to HOME
        assertTrue(vm.navigateBack())
        assertEquals(AppPage.HOME, vm.uiState.value.currentPage)
        assertFalse(vm.navigateBack())
    }

    @Test
    fun quoteDialogAndOnboardingValidation_restoreSelectedProductAndBlockPartialStreetWithoutPhone() = runTest(testDispatcher) {
        val repo = FakeStoreRepository()
        val vm = StoreViewModel(
            repository = repo,
            currentUserId = "user_101",
            aiAssistant = noopAiAssistant,
            currentAuthUserProvider = { null }
        )
        advanceUntilIdle()

        // Opening Product Detail navigates to full-page PRODUCT_DETAIL; Quote dialog overlays cleanly
        vm.navigateTo(AppPage.SHOP, isBottomTab = true)
        val printer = DefaultCatalogSeeds.products.first()
        assertTrue("Seed product should expose multiple swipeable gallery slides", printer.gallerySlides.size >= 2)
        vm.openProductDetail(printer)
        assertEquals(AppPage.PRODUCT_DETAIL, vm.uiState.value.currentPage)
        assertEquals(printer.id, vm.uiState.value.selectedProduct?.id)

        vm.openQuoteDialog(printer)
        assertEquals(AppPage.PRODUCT_DETAIL, vm.uiState.value.currentPage)
        assertEquals(printer.id, vm.uiState.value.quoteProduct?.id)

        // First Back closes Quote dialog while staying on full-page Product Detail; second Back returns to SHOP
        assertTrue(vm.navigateBack())
        assertNull(vm.uiState.value.quoteProduct)
        assertEquals(AppPage.PRODUCT_DETAIL, vm.uiState.value.currentPage)
        assertEquals(printer.id, vm.uiState.value.selectedProduct?.id)

        assertTrue(vm.navigateBack())
        assertEquals(AppPage.SHOP, vm.uiState.value.currentPage)
        assertNull(vm.uiState.value.selectedProduct)

        // Onboarding guard: street filled WITHOUT valid phone must NOT mark onboardingCompleted and drop address
        vm.completeOnboardingAndProfile(
            name = "Govind Patadia",
            phone = "",
            street = "Shop 55, Mega Mall",
            city = "Surendranagar",
            pincode = "363002"
        )
        advanceUntilIdle()
        assertEquals(0, repo.profileUpdatesCount)
        assertEquals(0, repo.addedAddressesCount)

        // Valid street + phone saves BOTH profile and default Home address
        vm.completeOnboardingAndProfile(
            name = "Govind Patadia",
            phone = "9426218263",
            street = "Shop 55, Mega Mall",
            city = "Surendranagar",
            pincode = "363002"
        )
        advanceUntilIdle()
        assertEquals(1, repo.profileUpdatesCount)
        assertEquals(1, repo.addedAddressesCount)
    }

    @Test
    fun twoWayQuoteAcceptanceAndServiceAreaDefaults_dispatchToRepositoryAndCalculateTotals() = runTest(testDispatcher) {
        val repo = FakeStoreRepository()
        val vm = StoreViewModel(
            repository = repo,
            currentUserId = "user_101",
            aiAssistant = noopAiAssistant,
            currentAuthUserProvider = { null }
        )
        advanceUntilIdle()

        vm.acceptQuote("qt_bulk_10")
        advanceUntilIdle()

        assertEquals(listOf("qt_bulk_10"), repo.acceptedQuoteIds)

        val sampleQuote = QuoteRequest(quantity = 10L, quotedUnitPrice = 12800L, status = "Quote Sent")
        assertEquals(128000L, sampleQuote.quotedTotalPrice)
        assertTrue(vm.uiState.value.serviceAreaConfig.isPincodeOrderable("363020"))
        assertFalse(vm.uiState.value.serviceAreaConfig.isPincodeOrderable("380001"))
    }

    @Test
    fun onboardingWithBlankStreet_usesDetectedDeviceLocationFallbackAutomatically() = runTest(testDispatcher) {
        val repo = FakeStoreRepository()
        val vm = StoreViewModel(
            repository = repo,
            currentUserId = "user_101",
            aiAssistant = noopAiAssistant,
            currentAuthUserProvider = { null }
        )
        advanceUntilIdle()

        vm.updateDetectedLocation(
            DetectedLocationAddress(
                street = "Milan Cinema Road, Ambedkarnagar",
                city = "Surendranagar",
                pincode = "363002",
                shortLabel = "Ambedkarnagar"
            )
        )

        // User leaves street blank -> fallback location is saved automatically!
        vm.completeOnboardingAndProfile(
            name = "Govind Patadia",
            phone = "9426218263",
            street = "",
            city = "",
            pincode = ""
        )
        advanceUntilIdle()

        assertEquals(1, repo.profileUpdatesCount)
        assertEquals(1, repo.addedAddressesCount)
    }
}
