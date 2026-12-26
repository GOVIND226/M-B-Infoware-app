package com.mbinfoware.app

import androidx.lifecycle.SavedStateHandle
import com.mbinfoware.app.data.ai.AiModelStreamClient
import com.mbinfoware.app.data.ai.AiPromptTurn
import com.mbinfoware.app.data.ai.AiStreamChunk
import com.mbinfoware.app.data.ai.StoreAiAssistant
import com.mbinfoware.app.data.model.AppPage
import com.mbinfoware.app.data.model.DefaultCatalogSeeds
import com.mbinfoware.app.data.model.Product
import com.mbinfoware.app.data.model.ServiceAreaConfig
import com.mbinfoware.app.data.model.StoreContactSettings
import com.mbinfoware.app.data.repository.FirestoreStoreRepository
import com.mbinfoware.app.data.repository.ProductQueryStrategy
import com.mbinfoware.app.data.repository.ProductSearchSnapshot
import com.mbinfoware.app.ui.components.OrderTimelineStageState
import com.mbinfoware.app.ui.components.resolveOrderTimelineStages
import com.mbinfoware.app.ui.haptics.MbHapticController
import com.mbinfoware.app.ui.haptics.MbHapticType
import com.mbinfoware.app.ui.theme.BrandBlue
import com.mbinfoware.app.ui.theme.MbSemanticColors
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
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class UiUxEvolutionTest {

    private val testDispatcher = StandardTestDispatcher()

    private class FakeGuestRepository : FirestoreStoreRepository() {
        override fun observeProducts(uid: String): Flow<List<Product>> =
            flowOf(DefaultCatalogSeeds.products)

        override fun searchProductsRealtime(
            uid: String,
            category: String,
            rawQuery: String
        ): Flow<ProductSearchSnapshot> = flowOf(
            ProductSearchSnapshot(
                products = DefaultCatalogSeeds.products,
                strategy = ProductQueryStrategy.ALL_ACTIVE,
                queryLabel = "Test",
                appliedCategory = category,
                appliedQuery = rawQuery
            )
        )

        override fun observeStoreContactSettings(): Flow<StoreContactSettings> = flowOf(StoreContactSettings())
        override fun observeServiceAreaConfig(): Flow<ServiceAreaConfig> = flowOf(ServiceAreaConfig.DEFAULT)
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
    fun semanticColors_preserveBrandBluePrimary() {
        val colors = MbSemanticColors.DEFAULT
        assertEquals(BrandBlue, colors.primary)
    }

    @Test
    fun orderTimeline_distinguishesCompletedCurrentAndUpcoming() {
        val placed = resolveOrderTimelineStages("Placed")
        assertEquals(OrderTimelineStageState.CURRENT, placed[0].second)
        assertEquals(OrderTimelineStageState.UPCOMING, placed[1].second)
        assertEquals(OrderTimelineStageState.UPCOMING, placed[2].second)
        assertEquals(OrderTimelineStageState.UPCOMING, placed[3].second)

        val shipped = resolveOrderTimelineStages("Shipped")
        assertEquals(OrderTimelineStageState.COMPLETED, shipped[0].second)
        assertEquals(OrderTimelineStageState.COMPLETED, shipped[1].second)
        assertEquals(OrderTimelineStageState.CURRENT, shipped[2].second)
        assertEquals(OrderTimelineStageState.UPCOMING, shipped[3].second)

        val delivered = resolveOrderTimelineStages("Delivered")
        assertTrue(delivered.all { it.second == OrderTimelineStageState.COMPLETED })
    }

    @Test
    fun hapticController_respectsDisabledPreferenceAndDebouncesDuplicates() {
        var enabled = false
        var now = 1_000L
        val controller = MbHapticController(
            view = null,
            isEnabledProvider = { enabled },
            clockMs = { now },
            minIntervalMs = 45L
        )
        assertFalse(controller.trigger(MbHapticType.CLICK))

        enabled = true
        assertTrue(controller.trigger(MbHapticType.CLICK))
        now = 1_020L
        assertFalse(controller.trigger(MbHapticType.CLICK))
        now = 1_060L
        assertTrue(controller.trigger(MbHapticType.SUCCESS))
    }

    @Test
    fun guestAddToCartOnProductDetail_preservesSelectedProduct() = runTest(testDispatcher) {
        val vm = StoreViewModel(
            repository = FakeGuestRepository(),
            currentUserId = "",
            aiAssistant = noopAiAssistant,
            savedStateHandle = SavedStateHandle()
        )
        advanceUntilIdle()

        val product = DefaultCatalogSeeds.products.first()
        vm.openProductDetail(product)
        vm.incrementCart(product)

        assertTrue(vm.uiState.value.isSignInSheetOpen)
        assertEquals(AppPage.PRODUCT_DETAIL, vm.uiState.value.currentPage)
        assertNotNull(vm.uiState.value.selectedProduct)
        assertEquals(product.id, vm.uiState.value.selectedProduct?.id)
    }

    @Test
    fun storeViewModel_tracksActiveFilterCountAndResetsCleanly() = runTest(testDispatcher) {
        val vm = StoreViewModel(
            repository = FakeGuestRepository(),
            currentUserId = "",
            aiAssistant = noopAiAssistant,
            savedStateHandle = SavedStateHandle()
        )
        advanceUntilIdle()

        assertEquals(0, vm.uiState.value.activeFilterCount)
        vm.selectCategory("Printers")
        vm.selectBrand("Canon")
        vm.selectPriceRange("₹5,000–₹15,000")
        vm.setInStockOnly(true)
        assertEquals(4, vm.uiState.value.activeFilterCount)

        vm.resetFilters()
        assertEquals(0, vm.uiState.value.activeFilterCount)
        assertEquals("All", vm.uiState.value.selectedBrand)
        assertFalse(vm.uiState.value.inStockOnly)
    }
}
