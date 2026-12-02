package com.mbinfoware.app.remoteconfig

import androidx.compose.ui.graphics.Color
import com.mbinfoware.app.data.model.AppPage
import com.mbinfoware.app.data.remoteconfig.BannerActionRoute
import com.mbinfoware.app.data.remoteconfig.BannerImageRenderDecision
import com.mbinfoware.app.data.remoteconfig.CampaignStatus
import com.mbinfoware.app.data.remoteconfig.ClockTrustLevel
import com.mbinfoware.app.data.remoteconfig.ConfigPublishAction
import com.mbinfoware.app.data.remoteconfig.ConfigSource
import com.mbinfoware.app.data.remoteconfig.CoreStorefrontConfig
import com.mbinfoware.app.data.remoteconfig.DefaultStorefrontConfigs
import com.mbinfoware.app.data.remoteconfig.HomepageSectionKey
import com.mbinfoware.app.data.remoteconfig.PublishedStorefrontConfig
import com.mbinfoware.app.data.remoteconfig.RawCampaignDoc
import com.mbinfoware.app.data.remoteconfig.RemoteCampaignsEvent
import com.mbinfoware.app.data.remoteconfig.RemoteConfigCacheStore
import com.mbinfoware.app.data.remoteconfig.RemoteConfigCoordinator
import com.mbinfoware.app.data.remoteconfig.RemoteConfigRemoteDataSource
import com.mbinfoware.app.data.remoteconfig.RemoteFeatureFlagsConfig
import com.mbinfoware.app.data.remoteconfig.RemoteHeroConfig
import com.mbinfoware.app.data.remoteconfig.RemotePromoBannerConfig
import com.mbinfoware.app.data.remoteconfig.RemotePublishedDocumentEvent
import com.mbinfoware.app.data.remoteconfig.RemoteThemeConfig
import com.mbinfoware.app.data.remoteconfig.ServerClockSynchronizer
import com.mbinfoware.app.data.remoteconfig.ServerTimeMeasurement
import com.mbinfoware.app.data.remoteconfig.ServerTimeProbe
import com.mbinfoware.app.data.remoteconfig.SlotFileStorage
import com.mbinfoware.app.data.remoteconfig.StorefrontCampaign
import com.mbinfoware.app.data.remoteconfig.SystemClockProvider
import com.mbinfoware.app.ui.remoteconfig.BannerNavigationTarget
import com.mbinfoware.app.ui.remoteconfig.HeroCopyUiModel
import com.mbinfoware.app.ui.remoteconfig.StorefrontConfigStatus
import com.mbinfoware.app.ui.remoteconfig.StorefrontFeatureFlagsUiModel
import com.mbinfoware.app.ui.remoteconfig.StorefrontRemoteConfigUiMapper
import com.mbinfoware.app.ui.remoteconfig.StorefrontThemePalette
import com.mbinfoware.app.ui.viewmodel.RemoteConfigViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.onCompletion
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Date
import java.util.concurrent.atomic.AtomicInteger

@OptIn(ExperimentalCoroutinesApi::class)
class Stage3StorefrontUiIntegrationTest {

    // -------------------------------------------------------------------------
    // Test Doubles
    // -------------------------------------------------------------------------

    private class InMemorySlotStorage : SlotFileStorage {
        private val slots = mutableMapOf<String, String>()
        override fun readUtf8(slotName: String): String? = slots[slotName]
        override fun writeUtf8Atomic(slotName: String, content: String) {
            slots[slotName] = content
        }
        override fun delete(slotName: String) {
            slots.remove(slotName)
        }
    }

    private class MutableClockProvider(
        var elapsedMs: Long = 100_000L,
        var wallClockMs: Long = BASE_EPOCH_MS,
        var bootCountValue: Int = 5
    ) : SystemClockProvider {
        override fun elapsedRealtimeMs(): Long = elapsedMs
        override fun currentWallClockMs(): Long = wallClockMs
        override fun bootCount(): Int = bootCountValue
    }

    private class FakeRemoteDataSource(
        private val clockProvider: MutableClockProvider,
        var serverEpochSupplier: () -> Result<Long> = { Result.success(BASE_EPOCH_MS) },
        var writeLatencyMs: Long = 20L,
        var readLatencyMs: Long = 10L
    ) : RemoteConfigRemoteDataSource {
        val publishedFlow = MutableSharedFlow<RemotePublishedDocumentEvent>(replay = 1, extraBufferCapacity = 16)
        val campaignsFlow = MutableSharedFlow<RemoteCampaignsEvent>(replay = 1, extraBufferCapacity = 16)

        val publishedSubscriptions = AtomicInteger(0)
        val activePublishedListeners = AtomicInteger(0)
        val activeCampaignListeners = AtomicInteger(0)
        val clockProbeInvocations = AtomicInteger(0)

        override fun observePublishedDocument(): Flow<RemotePublishedDocumentEvent> = publishedFlow
            .onStart {
                publishedSubscriptions.incrementAndGet()
                activePublishedListeners.incrementAndGet()
            }
            .onCompletion {
                activePublishedListeners.decrementAndGet()
            }

        override fun observePublishedCampaignDocuments(): Flow<RemoteCampaignsEvent> = campaignsFlow
            .onStart {
                activeCampaignListeners.incrementAndGet()
            }
            .onCompletion {
                activeCampaignListeners.decrementAndGet()
            }

        override fun serverTimeProbe(): ServerTimeProbe = ServerTimeProbe { clock ->
            clockProbeInvocations.incrementAndGet()
            val t0 = clock.elapsedRealtimeMs()
            val epochResult = serverEpochSupplier()
            clockProvider.elapsedMs += writeLatencyMs
            val t1 = clock.elapsedRealtimeMs()
            clockProvider.elapsedMs += readLatencyMs
            val t2 = clock.elapsedRealtimeMs()
            epochResult.map { epoch ->
                ServerTimeMeasurement(
                    serverEpochMs = epoch,
                    writeStartElapsedMs = t0,
                    writeEndElapsedMs = t1,
                    readEndElapsedMs = t2
                )
            }
        }
    }

    private fun validPublishedFirestoreMap(
        version: Int = 2,
        actionType: String = "PUBLISH",
        rolledBackFromVersion: Int? = null,
        primaryHex: String = "#1E40AF",
        headline: String = "Festive Printer Deals\nDirect to Your Office.",
        promoEnabled: Boolean = true,
        promoTitle: String = "Mega Printer Sale",
        promoRoute: String = "SHOP_PRINTERS",
        promoImageUrl: String = "https://cdn.mbinfoware.in/banners/sale-v2.jpg",
        sections: List<String> = listOf(
            "PROMO_BANNER",
            "WELCOME_HERO",
            "CATEGORIES",
            "FEATURED_PRODUCTS",
            "SUPPORT_CARD",
            "FOOTER"
        ),
        aiAssistantEnabled: Boolean = true,
        serviceRepairEnabled: Boolean = true,
        quoteRequestsEnabled: Boolean = true,
        productReviewsEnabled: Boolean = true,
        wishlistEnabled: Boolean = true,
        promoBannerEnabled: Boolean = true,
        maintenanceBannerEnabled: Boolean = false,
        maintenanceBannerText: String = "",
        publishedAtMs: Long = BASE_EPOCH_MS - 60_000L
    ): Map<String, Any?> {
        val map = linkedMapOf<String, Any?>(
            "schemaVersion" to 1,
            "version" to version,
            "actionType" to actionType,
            "changeSummary" to "Storefront update v$version",
            "publishedByUid" to "admin_uid_1",
            "publishedByEmail" to "owner@mbinfoware.in",
            "publishedAt" to Date(publishedAtMs),
            "createdAt" to Date(BASE_EPOCH_MS - 3_600_000L),
            "updatedAt" to Date(publishedAtMs),
            "theme" to linkedMapOf(
                "primaryHex" to primaryHex,
                "secondaryHex" to "#15803D",
                "backgroundHex" to "#F6F8FC",
                "surfaceHex" to "#FFFFFF",
                "textPrimaryHex" to "#0F172A",
                "textSecondaryHex" to "#475569",
                "accentHex" to "#1D4ED8"
            ),
            "hero" to linkedMapOf(
                "badgeText" to "Trusted Since 1995 • Surendranagar",
                "headline" to headline,
                "subtitle" to "Genuine HP & Canon printers with same-day Surendranagar delivery.",
                "primaryCtaLabel" to "Browse Printers",
                "secondaryCtaLabel" to "Schedule Service",
                "supportTitle" to "Need expert advice?",
                "supportSubtitle" to "Call our Mega Mall showroom team directly."
            ),
            "promoBanner" to linkedMapOf(
                "enabled" to promoEnabled,
                "eyebrow" to "LIMITED OFFER",
                "title" to promoTitle,
                "subtitle" to "Save up to 20% on HP LaserJet & Canon Pixma printers.",
                "ctaLabel" to "Explore Deals",
                "actionRoute" to promoRoute,
                "imageUrl" to promoImageUrl,
                "backgroundHex" to "#1D4ED8",
                "textHex" to "#FFFFFF"
            ),
            "featureFlags" to linkedMapOf(
                "aiAssistantEnabled" to aiAssistantEnabled,
                "serviceRepairEnabled" to serviceRepairEnabled,
                "quoteRequestsEnabled" to quoteRequestsEnabled,
                "productReviewsEnabled" to productReviewsEnabled,
                "wishlistEnabled" to wishlistEnabled,
                "promoBannerEnabled" to promoBannerEnabled,
                "maintenanceBannerEnabled" to maintenanceBannerEnabled,
                "maintenanceBannerText" to maintenanceBannerText
            ),
            "homepageSections" to sections
        )
        if (rolledBackFromVersion != null) {
            map["rolledBackFromVersion"] = rolledBackFromVersion
        }
        return map
    }

    private fun validCampaignDoc(
        id: String,
        name: String,
        startAtMs: Long,
        endAtMs: Long,
        priority: Int = 90,
        title: String = "Diwali Tech Bonanza",
        applyThemeOverride: Boolean = false
    ): RawCampaignDoc {
        val map = linkedMapOf<String, Any?>(
            "name" to name,
            "status" to CampaignStatus.PUBLISHED.wireValue,
            "priority" to priority,
            "startAt" to Date(startAtMs),
            "endAt" to Date(endAtMs),
            "bannerEnabled" to true,
            "bannerEyebrow" to "DIWALI SPECIAL",
            "bannerTitle" to title,
            "bannerSubtitle" to "Festive office printer & toner bundles.",
            "bannerCtaLabel" to "Shop Festival",
            "bannerActionRoute" to "SHOP_ALL",
            "bannerImageUrl" to "https://cdn.mbinfoware.in/campaigns/$id.jpg",
            "bannerBackgroundHex" to "#7C2D12",
            "bannerTextHex" to "#FFFFFF",
            "applyThemeOverride" to applyThemeOverride,
            "updatedByUid" to "admin_uid_1",
            "createdAt" to Date(BASE_EPOCH_MS - 120_000L),
            "updatedAt" to Date(BASE_EPOCH_MS - 60_000L)
        )
        if (applyThemeOverride) {
            map["themeOverride"] = linkedMapOf(
                "primaryHex" to "#B45309",
                "secondaryHex" to "#15803D",
                "backgroundHex" to "#FFFBEB",
                "surfaceHex" to "#FFFFFF",
                "textPrimaryHex" to "#0F172A",
                "textSecondaryHex" to "#475569",
                "accentHex" to "#92400E"
            )
        }
        return RawCampaignDoc(id = id, data = map)
    }

    // -------------------------------------------------------------------------
    // 1. Config-to-UI Mapping & Safe Color/Copy Fallbacks
    // -------------------------------------------------------------------------

    @Test
    fun themePalette_parsesValidHexColors_andFallsBackSafelyOnInvalidOrLowContrast() {
        val validTheme = RemoteThemeConfig(
            primaryHex = "#1E40AF",
            secondaryHex = "#15803D",
            backgroundHex = "#F8FAFC",
            surfaceHex = "#FFFFFF",
            textPrimaryHex = "#0F172A",
            textSecondaryHex = "#475569",
            accentHex = "#1D4ED8"
        )
        val palette = StorefrontThemePalette.fromRemoteTheme(validTheme)
        assertEquals(Color(0xFF1E40AF), palette.primary)
        assertEquals(Color(0xFF15803D), palette.secondary)
        assertEquals(Color(0xFFF8FAFC), palette.background)
        assertEquals(Color(0xFF0F172A), palette.textPrimary)

        // Malformed hex falls back cleanly to established M B Infoware palette without throwing
        val malformed = validTheme.copy(primaryHex = "not-a-color")
        assertEquals(StorefrontThemePalette.DEFAULT, StorefrontThemePalette.fromRemoteTheme(malformed))

        // Low-contrast white-on-white theme falls back atomically to M B Infoware palette
        val lowContrast = validTheme.copy(backgroundHex = "#FFFFFF", textPrimaryHex = "#FAFAFA")
        assertEquals(StorefrontThemePalette.DEFAULT, StorefrontThemePalette.fromRemoteTheme(lowContrast))
    }

    @Test
    fun heroCopyMapper_fallsBackToBundledDefaultsForBlankFields() {
        val mapped = HeroCopyUiModel.fromRemoteHero(
            RemoteHeroConfig(
                badgeText = "   ",
                headline = "",
                subtitle = "Custom subtitle",
                primaryCtaLabel = "   ",
                secondaryCtaLabel = "Service",
                supportTitle = "",
                supportSubtitle = "Direct support"
            )
        )
        val defaults = DefaultStorefrontConfigs.BUNDLED_CORE.hero
        assertEquals(defaults.badgeText, mapped.badgeText)
        assertEquals(defaults.headline, mapped.headline)
        assertEquals("Custom subtitle", mapped.subtitle)
        assertEquals(defaults.primaryCtaLabel, mapped.primaryCtaLabel)
        assertEquals("Service", mapped.secondaryCtaLabel)
        assertEquals(defaults.supportTitle, mapped.supportTitle)
        assertEquals("Direct support", mapped.supportSubtitle)
    }

    // -------------------------------------------------------------------------
    // 2. Banner Rendering, Route Mapping & Feature Flag Gating
    // -------------------------------------------------------------------------

    @Test
    fun promoBannerMapping_respectsHttpsPolicyOfflineModeAndGlobalKillSwitch() {
        val enabledFlags = StorefrontFeatureFlagsUiModel(promoBannerEnabled = true, serviceRepairEnabled = true)
        val validBanner = RemotePromoBannerConfig(
            enabled = true,
            eyebrow = "HOT DEAL",
            title = "LaserJet Promo",
            subtitle = "Instant savings on office printers",
            ctaLabel = "Shop Printers",
            actionRoute = BannerActionRoute.SHOP_PRINTERS,
            imageUrl = "https://cdn.mbinfoware.in/promo/laserjet.jpg",
            backgroundHex = "#1D4ED8",
            textHex = "#FFFFFF"
        )

        // Online: network + disk cache enabled
        val onlineUi = StorefrontRemoteConfigUiMapper.mapPromoBanner(
            banner = validBanner,
            featureFlags = enabledFlags,
            activeCampaignId = null,
            activeCampaignName = null,
            isOffline = false
        )
        assertTrue(onlineUi.isVisible)
        assertTrue(onlineUi.hasClickableCta)
        assertEquals(BannerNavigationTarget(AppPage.SHOP, "Printers"), onlineUi.navigationTarget)
        assertTrue(onlineUi.imageDecision is BannerImageRenderDecision.LoadWithFallback)
        assertTrue((onlineUi.imageDecision as BannerImageRenderDecision.LoadWithFallback).allowNetworkFetch)

        // Offline: cache-only mode (no network fetch)
        val offlineUi = StorefrontRemoteConfigUiMapper.mapPromoBanner(
            banner = validBanner,
            featureFlags = enabledFlags,
            activeCampaignId = null,
            activeCampaignName = null,
            isOffline = true
        )
        assertTrue(offlineUi.isVisible)
        val offlineDecision = offlineUi.imageDecision as BannerImageRenderDecision.LoadWithFallback
        assertFalse(offlineDecision.allowNetworkFetch)
        assertTrue(offlineDecision.allowDiskCacheRead)

        // Insecure HTTP / private URL: forced to FallbackOnly with empty safe imageUrl
        val insecureUi = StorefrontRemoteConfigUiMapper.mapPromoBanner(
            banner = validBanner.copy(imageUrl = "http://127.0.0.1/internal.png"),
            featureFlags = enabledFlags,
            activeCampaignId = null,
            activeCampaignName = null,
            isOffline = false
        )
        assertTrue(insecureUi.isVisible)
        assertEquals("", insecureUi.imageUrl)
        assertTrue(insecureUi.imageDecision is BannerImageRenderDecision.FallbackOnly)

        // Global promoBannerEnabled kill-switch hides banner completely
        val killedUi = StorefrontRemoteConfigUiMapper.mapPromoBanner(
            banner = validBanner,
            featureFlags = enabledFlags.copy(promoBannerEnabled = false),
            activeCampaignId = "camp_1",
            activeCampaignName = "Festival",
            isOffline = false
        )
        assertFalse(killedUi.isVisible)
    }

    @Test
    fun bannerActionRouteMapping_blocksServiceRouteWhenServiceRepairFlagDisabled() {
        val allEnabled = StorefrontFeatureFlagsUiModel(serviceRepairEnabled = true)
        val repairDisabled = StorefrontFeatureFlagsUiModel(serviceRepairEnabled = false)

        assertNull(StorefrontRemoteConfigUiMapper.resolveBannerNavigation(BannerActionRoute.NONE, allEnabled))
        assertEquals(BannerNavigationTarget(AppPage.SHOP, "All"), StorefrontRemoteConfigUiMapper.resolveBannerNavigation(BannerActionRoute.SHOP_ALL, allEnabled))
        assertEquals(BannerNavigationTarget(AppPage.SHOP, "Printers"), StorefrontRemoteConfigUiMapper.resolveBannerNavigation(BannerActionRoute.SHOP_PRINTERS, allEnabled))
        assertEquals(BannerNavigationTarget(AppPage.SHOP, "Toner & Ink"), StorefrontRemoteConfigUiMapper.resolveBannerNavigation(BannerActionRoute.SHOP_TONER, allEnabled))
        assertEquals(BannerNavigationTarget(AppPage.SHOP, "Accessories"), StorefrontRemoteConfigUiMapper.resolveBannerNavigation(BannerActionRoute.SHOP_ACCESSORIES, allEnabled))
        assertEquals(BannerNavigationTarget(AppPage.CONTACT, null), StorefrontRemoteConfigUiMapper.resolveBannerNavigation(BannerActionRoute.CONTACT, allEnabled))
        assertEquals(BannerNavigationTarget(AppPage.ORDERS, null), StorefrontRemoteConfigUiMapper.resolveBannerNavigation(BannerActionRoute.ORDERS, allEnabled))

        // Legacy SERVICE banner route safely resolves to null since the repair module is removed
        assertNull(StorefrontRemoteConfigUiMapper.resolveBannerNavigation(BannerActionRoute.SERVICE, allEnabled))
        assertNull(StorefrontRemoteConfigUiMapper.resolveBannerNavigation(BannerActionRoute.SERVICE, repairDisabled))
    }

    // -------------------------------------------------------------------------
    // 3. Homepage Section Visibility & Dynamic Ordering
    // -------------------------------------------------------------------------

    @Test
    fun homepageSections_sanitizesDuplicatesAndEmptyFallback_andAppliesRemoteOrdering() = runTest {
        assertEquals(
            HomepageSectionKey.DEFAULT_ORDER,
            StorefrontRemoteConfigUiMapper.sanitizeHomepageSections(emptyList())
        )
        assertEquals(
            listOf(HomepageSectionKey.FEATURED_PRODUCTS, HomepageSectionKey.FOOTER),
            StorefrontRemoteConfigUiMapper.sanitizeHomepageSections(
                listOf(
                    HomepageSectionKey.FEATURED_PRODUCTS,
                    HomepageSectionKey.FEATURED_PRODUCTS,
                    HomepageSectionKey.FOOTER
                )
            )
        )

        val dispatcher = StandardTestDispatcher(testScheduler)
        val cache = RemoteConfigCacheStore(InMemorySlotStorage(), ioDispatcher = dispatcher)
        val clock = MutableClockProvider()
        val sync = ServerClockSynchronizer(clock, cache)
        val coordinator = RemoteConfigCoordinator(cache, sync, ioDispatcher = dispatcher)
        val remote = FakeRemoteDataSource(clock)
        val vm = RemoteConfigViewModel(
            coordinator = coordinator,
            dataSource = remote,
            scopeOverride = this,
            transitionTimerDispatcher = dispatcher,
            transitionBufferMs = 0L
        )

        try {
            vm.startSession()
            remote.publishedFlow.emit(
                RemotePublishedDocumentEvent.Document(
                    data = validPublishedFirestoreMap(
                        version = 3,
                        sections = listOf("FEATURED_PRODUCTS", "PROMO_BANNER", "CATEGORIES", "FOOTER")
                    ),
                    isFromFirestoreCache = false
                )
            )
            advanceUntilIdle()

            val ui = vm.uiState.value
            assertEquals(StorefrontConfigStatus.REMOTE_ACTIVE, ui.status)
            assertEquals(3, ui.publishedVersion)
            assertEquals(
                listOf(
                    HomepageSectionKey.FEATURED_PRODUCTS,
                    HomepageSectionKey.PROMO_BANNER,
                    HomepageSectionKey.CATEGORIES,
                    HomepageSectionKey.FOOTER
                ),
                ui.homepageSections
            )
        } finally {
            vm.clearForTest()
        }
    }

    // -------------------------------------------------------------------------
    // 4. Campaign Eligibility, Fail-Closed Clock & Scheduled Transitions
    // -------------------------------------------------------------------------

    @Test
    fun scheduledCampaign_activatesAndExpiresAutomaticallyWithTrustedClock_andFailsClosedWithoutTrustedClock() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val cache = RemoteConfigCacheStore(InMemorySlotStorage(), ioDispatcher = dispatcher)
        val clock = MutableClockProvider(elapsedMs = 50_000L, wallClockMs = BASE_EPOCH_MS, bootCountValue = 7)
        val sync = ServerClockSynchronizer(clock, cache)
        val coordinator = RemoteConfigCoordinator(cache, sync, ioDispatcher = dispatcher)

        // Start with clock probe failing -> UNVERIFIED_FLOOR_ONLY
        val remote = FakeRemoteDataSource(
            clockProvider = clock,
            serverEpochSupplier = { Result.failure(IllegalStateException("offline")) }
        )
        val vm = RemoteConfigViewModel(
            coordinator = coordinator,
            dataSource = remote,
            scopeOverride = this,
            transitionTimerDispatcher = dispatcher,
            transitionBufferMs = 0L
        )

        val campStart = BASE_EPOCH_MS + 10_000L
        val campEnd = BASE_EPOCH_MS + 25_000L

        try {
            vm.startSession()
            remote.publishedFlow.emit(
                RemotePublishedDocumentEvent.Document(
                    data = validPublishedFirestoreMap(
                        version = 2,
                        primaryHex = "#1E40AF",
                        promoEnabled = true,
                        promoTitle = "Base Storefront Promo"
                    ),
                    isFromFirestoreCache = false
                )
            )
            remote.campaignsFlow.emit(
                RemoteCampaignsEvent.Snapshot(
                    documents = listOf(
                        validCampaignDoc(
                            id = "diwali_2026",
                            name = "Diwali 2026",
                            startAtMs = campStart,
                            endAtMs = campEnd,
                            title = "Diwali Flash Sale",
                            applyThemeOverride = true
                        )
                    ),
                    isFromFirestoreCache = false
                )
            )
            advanceUntilIdle()

            // Clock untrusted: ordinary published storefront renders, campaign is strictly suppressed (fail-closed)
            assertEquals(ClockTrustLevel.UNVERIFIED_FLOOR_ONLY, vm.uiState.value.clockTrustLevel)
            assertFalse(vm.uiState.value.clockUsableForCampaigns)
            assertEquals("Base Storefront Promo", vm.uiState.value.promoBanner.title)
            assertFalse(vm.uiState.value.promoBanner.isFromActiveCampaign)
            assertEquals(Color(0xFF1E40AF), vm.uiState.value.themePalette.primary)

            // Now restore server clock probe (BASE_EPOCH_MS -> 10 seconds before campaign start)
            remote.serverEpochSupplier = { Result.success(BASE_EPOCH_MS) }
            vm.onConnectivityChanged(isOnline = false)
            vm.onConnectivityChanged(isOnline = true)
            runCurrent()

            // Clock is now SYNCED_FRESH, campaign hasn't started yet
            assertEquals(ClockTrustLevel.SYNCED_FRESH, vm.uiState.value.clockTrustLevel)
            assertTrue(vm.uiState.value.clockUsableForCampaigns)
            assertNull(vm.uiState.value.activeCampaignId)
            assertEquals("Base Storefront Promo", vm.uiState.value.promoBanner.title)

            // Advance monotonic clock + virtual scheduler past campaign start (adjusted sync epoch is BASE + 20ms)
            clock.elapsedMs += 10_500L
            advanceTimeBy(10_500L)
            runCurrent()

            // Scheduled campaign activates automatically with its banner + theme override!
            assertEquals("diwali_2026", vm.uiState.value.activeCampaignId)
            assertTrue(vm.uiState.value.promoBanner.isFromActiveCampaign)
            assertEquals("Diwali Flash Sale", vm.uiState.value.promoBanner.title)
            assertEquals(Color(0xFFB45309), vm.uiState.value.themePalette.primary)

            // Advance monotonic clock + virtual scheduler past campaign expiration
            clock.elapsedMs += 16_000L
            advanceTimeBy(16_000L)
            runCurrent()

            // Scheduled campaign expires automatically and base storefront banner & theme restore cleanly!
            assertNull(vm.uiState.value.activeCampaignId)
            assertFalse(vm.uiState.value.promoBanner.isFromActiveCampaign)
            assertEquals("Base Storefront Promo", vm.uiState.value.promoBanner.title)
            assertEquals(Color(0xFF1E40AF), vm.uiState.value.themePalette.primary)

            // Simulate device reboot + foreground resume -> clock becomes STALE_AFTER_REBOOT
            remote.serverEpochSupplier = { Result.failure(IllegalStateException("network down after reboot")) }
            clock.bootCountValue = 8
            clock.elapsedMs = 1_000L
            vm.onAppForegrounded()
            runCurrent()

            assertEquals(ClockTrustLevel.STALE_AFTER_REBOOT, vm.uiState.value.clockTrustLevel)
            assertFalse(vm.uiState.value.clockUsableForCampaigns)
            assertNull(vm.uiState.value.activeCampaignId)
            // Base storefront still renders cleanly after reboot!
            assertEquals("Base Storefront Promo", vm.uiState.value.promoBanner.title)
        } finally {
            vm.clearForTest()
        }
    }

    // -------------------------------------------------------------------------
    // 5. Invalid Config Fallback & Rapid Consecutive Config Changes
    // -------------------------------------------------------------------------

    @Test
    fun rapidConfigChangesAndMalformedPayload_neverReplaceLastKnownValidConfig() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val cache = RemoteConfigCacheStore(InMemorySlotStorage(), ioDispatcher = dispatcher)
        val clock = MutableClockProvider()
        val sync = ServerClockSynchronizer(clock, cache)
        val coordinator = RemoteConfigCoordinator(cache, sync, ioDispatcher = dispatcher)
        val remote = FakeRemoteDataSource(clock)
        val vm = RemoteConfigViewModel(
            coordinator = coordinator,
            dataSource = remote,
            scopeOverride = this,
            transitionTimerDispatcher = dispatcher,
            transitionBufferMs = 0L
        )

        try {
            vm.startSession()

            // v1 valid
            remote.publishedFlow.emit(
                RemotePublishedDocumentEvent.Document(
                    data = validPublishedFirestoreMap(version = 1, headline = "Headline V1"),
                    isFromFirestoreCache = false
                )
            )
            // v2 valid with maintenance banner & feature flag overrides
            remote.publishedFlow.emit(
                RemotePublishedDocumentEvent.Document(
                    data = validPublishedFirestoreMap(
                        version = 2,
                        headline = "Headline V2",
                        aiAssistantEnabled = false,
                        serviceRepairEnabled = false,
                        quoteRequestsEnabled = false,
                        productReviewsEnabled = false,
                        wishlistEnabled = false,
                        maintenanceBannerEnabled = true,
                        maintenanceBannerText = "Showroom closed Sunday for inventory."
                    ),
                    isFromFirestoreCache = false
                )
            )
            advanceUntilIdle()

            assertEquals(2, vm.uiState.value.publishedVersion)
            assertEquals("Headline V2", vm.uiState.value.hero.headline)
            assertFalse(vm.uiState.value.featureFlags.aiAssistantEnabled)
            assertFalse(vm.uiState.value.featureFlags.serviceRepairEnabled)
            assertFalse(vm.uiState.value.featureFlags.quoteRequestsEnabled)
            assertFalse(vm.uiState.value.featureFlags.productReviewsEnabled)
            assertFalse(vm.uiState.value.featureFlags.wishlistEnabled)
            assertTrue(vm.uiState.value.maintenanceBanner.isVisible)
            assertEquals("Showroom closed Sunday for inventory.", vm.uiState.value.maintenanceBanner.message)

            // v3 malformed (unsupported schemaVersion = 99 & bad field) -> MUST be rejected, v2 retained
            val invalidV3 = validPublishedFirestoreMap(version = 3, headline = "Bad V3").toMutableMap()
            invalidV3["schemaVersion"] = 99
            remote.publishedFlow.emit(
                RemotePublishedDocumentEvent.Document(data = invalidV3, isFromFirestoreCache = false)
            )
            advanceUntilIdle()

            assertEquals(2, vm.uiState.value.publishedVersion)
            assertEquals("Headline V2", vm.uiState.value.hero.headline)
            assertTrue(vm.uiState.value.hasValidationRejection)
            assertEquals(StorefrontConfigStatus.DEGRADED_FALLBACK, vm.uiState.value.status)

            // v4 valid rollback to v1 -> recovers cleanly to REMOTE_ACTIVE
            remote.publishedFlow.emit(
                RemotePublishedDocumentEvent.Document(
                    data = validPublishedFirestoreMap(
                        version = 4,
                        actionType = "ROLLBACK",
                        rolledBackFromVersion = 1,
                        headline = "Headline V1 Restored",
                        aiAssistantEnabled = true,
                        serviceRepairEnabled = true,
                        maintenanceBannerEnabled = false,
                        maintenanceBannerText = ""
                    ),
                    isFromFirestoreCache = false
                )
            )
            advanceUntilIdle()

            assertEquals(4, vm.uiState.value.publishedVersion)
            assertEquals("Headline V1 Restored", vm.uiState.value.hero.headline)
            assertFalse(vm.uiState.value.hasValidationRejection)
            assertEquals(StorefrontConfigStatus.REMOTE_ACTIVE, vm.uiState.value.status)
            assertTrue(vm.uiState.value.featureFlags.aiAssistantEnabled)
            assertFalse(vm.uiState.value.maintenanceBanner.isVisible)
        } finally {
            vm.clearForTest()
        }
    }

    // -------------------------------------------------------------------------
    // 6. Offline Rendering, Empty/Missing Remote & Lifecycle Cleanup
    // -------------------------------------------------------------------------

    @Test
    fun offlineColdStart_rendersCachedConfigAndTriggersResyncOnReconnect() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val storage = InMemorySlotStorage()
        val cache = RemoteConfigCacheStore(storage, ioDispatcher = dispatcher)

        // Pre-seed verified last-known-valid cache from a prior online session
        val cachedPublished = PublishedStorefrontConfig(
            core = CoreStorefrontConfig(
                hero = RemoteHeroConfig(headline = "Cached Storefront Headline"),
                promoBanner = RemotePromoBannerConfig(
                    enabled = true,
                    title = "Cached Banner",
                    imageUrl = "https://cdn.mbinfoware.in/banners/cached.jpg",
                    backgroundHex = "#1D4ED8",
                    textHex = "#FFFFFF"
                ),
                featureFlags = RemoteFeatureFlagsConfig(wishlistEnabled = false)
            ),
            version = 7,
            actionType = ConfigPublishAction.PUBLISH,
            changeSummary = "Cached release v7",
            publishedByUid = "admin_1",
            publishedByEmail = "admin@mbinfoware.in",
            publishedAtEpochMs = BASE_EPOCH_MS - 30_000L,
            createdAtEpochMs = BASE_EPOCH_MS - 60_000L,
            updatedAtEpochMs = BASE_EPOCH_MS - 30_000L
        )
        cache.savePublishedConfig(cachedPublished)

        val clock = MutableClockProvider()
        val sync = ServerClockSynchronizer(clock, cache)
        val coordinator = RemoteConfigCoordinator(cache, sync, ioDispatcher = dispatcher)
        val remote = FakeRemoteDataSource(
            clockProvider = clock,
            serverEpochSupplier = { Result.failure(IllegalStateException("no internet")) }
        )
        val vm = RemoteConfigViewModel(
            coordinator = coordinator,
            dataSource = remote,
            scopeOverride = this,
            transitionTimerDispatcher = dispatcher,
            transitionBufferMs = 0L
        )

        try {
            vm.startSession(isInitiallyOffline = true)
            advanceUntilIdle()

            val offlineState = vm.uiState.value
            assertEquals(StorefrontConfigStatus.OFFLINE_CACHE, offlineState.status)
            assertEquals(ConfigSource.LOCAL_CACHE, offlineState.source)
            assertEquals(7, offlineState.publishedVersion)
            assertEquals("Cached Storefront Headline", offlineState.hero.headline)
            assertFalse(offlineState.featureFlags.wishlistEnabled)
            assertTrue(offlineState.isOffline)
            assertFalse((offlineState.promoBanner.imageDecision as BannerImageRenderDecision.LoadWithFallback).allowNetworkFetch)

            // Device reconnects to network -> triggers server clock resync and re-enables network image fetch
            val probesBefore = remote.clockProbeInvocations.get()
            remote.serverEpochSupplier = { Result.success(BASE_EPOCH_MS) }
            vm.onConnectivityChanged(isOnline = true)
            advanceUntilIdle()

            assertFalse(vm.uiState.value.isOffline)
            assertTrue(remote.clockProbeInvocations.get() > probesBefore)
            assertEquals(ClockTrustLevel.SYNCED_FRESH, vm.uiState.value.clockTrustLevel)
            assertTrue((vm.uiState.value.promoBanner.imageDecision as BannerImageRenderDecision.LoadWithFallback).allowNetworkFetch)
        } finally {
            vm.clearForTest()
        }
    }

    @Test
    fun lifecycleAndEmptyRemote_preventsDuplicateListenersAndCleansUpOnStopOrClear() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val cache = RemoteConfigCacheStore(InMemorySlotStorage(), ioDispatcher = dispatcher)
        val clock = MutableClockProvider()
        val sync = ServerClockSynchronizer(clock, cache)
        val coordinator = RemoteConfigCoordinator(cache, sync, ioDispatcher = dispatcher)
        val remote = FakeRemoteDataSource(clock)
        val vm = RemoteConfigViewModel(
            coordinator = coordinator,
            dataSource = remote,
            scopeOverride = this,
            transitionTimerDispatcher = dispatcher,
            transitionBufferMs = 0L
        )

        try {
            // Repeated startSession() calls must NOT create duplicate Firestore listeners
            vm.startSession()
            vm.startSession()
            vm.startSession()
            runCurrent()

            assertEquals(1, remote.publishedSubscriptions.get())
            assertEquals(1, remote.activePublishedListeners.get())
            assertEquals(1, remote.activeCampaignListeners.get())

            // Missing remote document settles gracefully onto bundled defaults without error
            remote.publishedFlow.emit(RemotePublishedDocumentEvent.Missing)
            remote.campaignsFlow.emit(RemoteCampaignsEvent.Snapshot(emptyList(), isFromFirestoreCache = false))
            advanceUntilIdle()

            assertEquals(StorefrontConfigStatus.SAFE_DEFAULT, vm.uiState.value.status)
            assertEquals(ConfigSource.BUNDLED_DEFAULT, vm.uiState.value.source)
            assertEquals(DefaultStorefrontConfigs.BUNDLED_CORE.hero.headline, vm.uiState.value.hero.headline)
            assertFalse(vm.uiState.value.promoBanner.isVisible)

            // Stopping session / clearing ViewModel cleanly cancels all active listeners
            vm.stopSession()
            advanceUntilIdle()

            assertEquals(0, remote.activePublishedListeners.get())
            assertEquals(0, remote.activeCampaignListeners.get())

            // Re-starting a new session works cleanly after stop, then clearForTest cleans up again
            vm.startSession()
            runCurrent()
            assertEquals(1, remote.activePublishedListeners.get())
            assertEquals(1, remote.activeCampaignListeners.get())
        } finally {
            vm.clearForTest()
            advanceUntilIdle()
        }
        assertEquals(0, remote.activePublishedListeners.get())
        assertEquals(0, remote.activeCampaignListeners.get())
    }

    companion object {
        // 2026-10-15T12:00:00Z — comfortably within [2024, 2035] rules bounds
        private const val BASE_EPOCH_MS = 1792065600000L
    }
}
