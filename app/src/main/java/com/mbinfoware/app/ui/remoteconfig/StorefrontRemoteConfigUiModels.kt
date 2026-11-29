package com.mbinfoware.app.ui.remoteconfig

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import com.mbinfoware.app.data.model.AppPage
import com.mbinfoware.app.data.remoteconfig.BannerActionRoute
import com.mbinfoware.app.data.remoteconfig.BannerImageRenderDecision
import com.mbinfoware.app.data.remoteconfig.ClockTrustLevel
import com.mbinfoware.app.data.remoteconfig.ConfigSource
import com.mbinfoware.app.data.remoteconfig.DefaultStorefrontConfigs
import com.mbinfoware.app.data.remoteconfig.HomepageSectionKey
import com.mbinfoware.app.data.remoteconfig.RemoteBannerImagePolicy
import com.mbinfoware.app.data.remoteconfig.RemoteConfigRuntimeState
import com.mbinfoware.app.data.remoteconfig.RemoteConfigValidator
import com.mbinfoware.app.data.remoteconfig.RemoteFeatureFlagsConfig
import com.mbinfoware.app.data.remoteconfig.RemoteHeroConfig
import com.mbinfoware.app.data.remoteconfig.RemotePromoBannerConfig
import com.mbinfoware.app.data.remoteconfig.RemoteThemeConfig
import com.mbinfoware.app.ui.theme.ActionGreen
import com.mbinfoware.app.ui.theme.BrandBlue
import com.mbinfoware.app.ui.theme.BrandBlueDark
import com.mbinfoware.app.ui.theme.CanvasBg
import com.mbinfoware.app.ui.theme.InkPrimary
import com.mbinfoware.app.ui.theme.InkSecondary
import com.mbinfoware.app.ui.theme.SurfaceWhite

/**
 * High-level runtime status of the remote storefront configuration exposed to Compose UI.
 */
enum class StorefrontConfigStatus {
    /** Waiting for first remote response while rendering safe bundled/cached defaults. */
    LOADING,

    /** Live validated remote configuration from Firestore is active. */
    REMOTE_ACTIVE,

    /** Last-known-valid local cached configuration is active (offline or cache-first). */
    OFFLINE_CACHE,

    /** Bundled M B Infoware defaults are active (e.g., no published remote config yet). */
    SAFE_DEFAULT,

    /** Remote fetch or validation failed; safely retaining last-known-valid or bundled defaults. */
    DEGRADED_FALLBACK
}

/**
 * Immutable Material/storefront color palette resolved from [RemoteThemeConfig].
 * Defaults match M B Infoware's established royal-blue light palette 1:1.
 */
@Immutable
data class StorefrontThemePalette(
    val primary: Color = BrandBlue,
    val secondary: Color = ActionGreen,
    val background: Color = CanvasBg,
    val surface: Color = SurfaceWhite,
    val textPrimary: Color = InkPrimary,
    val textSecondary: Color = InkSecondary,
    val accent: Color = BrandBlueDark
) {
    val primarySoft: Color
        get() = primary.copy(alpha = 0.08f)

    val primaryBorder: Color
        get() = primary.copy(alpha = 0.28f)

    val secondarySoft: Color
        get() = secondary.copy(alpha = 0.10f)

    companion object {
        val DEFAULT: StorefrontThemePalette = StorefrontThemePalette()

        /**
         * Pure-Kotlin `#RRGGBB` hex parser that never throws and requires no Android framework
         * `android.graphics.Color`, ensuring safe JVM testing and fail-safe UI rendering.
         */
        fun parseHexOrFallback(hex: String?, fallback: Color): Color {
            val trimmed = hex?.trim().orEmpty()
            if (!RemoteConfigValidator.isValidHexColor(trimmed)) {
                return fallback
            }
            val rgb = trimmed.substring(1).toLongOrNull(16) ?: return fallback
            return Color(0xFF000000L or rgb)
        }

        fun fromRemoteTheme(theme: RemoteThemeConfig): StorefrontThemePalette {
            // Re-verify WCAG contrast defensively; if a malformed object ever bypasses upstream,
            // fall back atomically to the established M B Infoware palette.
            if (RemoteConfigValidator.validateTheme(theme).isNotEmpty()) {
                return DEFAULT
            }
            return StorefrontThemePalette(
                primary = parseHexOrFallback(theme.primaryHex, BrandBlue),
                secondary = parseHexOrFallback(theme.secondaryHex, ActionGreen),
                background = parseHexOrFallback(theme.backgroundHex, CanvasBg),
                surface = parseHexOrFallback(theme.surfaceHex, SurfaceWhite),
                textPrimary = parseHexOrFallback(theme.textPrimaryHex, InkPrimary),
                textSecondary = parseHexOrFallback(theme.textSecondaryHex, InkSecondary),
                accent = parseHexOrFallback(theme.accentHex, BrandBlueDark)
            )
        }
    }
}

/**
 * Immutable hero and support card copy resolved from [RemoteHeroConfig].
 */
@Immutable
data class HeroCopyUiModel(
    val badgeText: String,
    val headline: String,
    val subtitle: String,
    val primaryCtaLabel: String,
    val secondaryCtaLabel: String,
    val supportTitle: String,
    val supportSubtitle: String
) {
    companion object {
        val DEFAULT: HeroCopyUiModel = fromRemoteHero(DefaultStorefrontConfigs.BUNDLED_CORE.hero)

        fun fromRemoteHero(hero: RemoteHeroConfig): HeroCopyUiModel {
            val defaults = DefaultStorefrontConfigs.BUNDLED_CORE.hero
            return HeroCopyUiModel(
                badgeText = hero.badgeText.trim().ifEmpty { defaults.badgeText },
                headline = hero.headline.trim().ifEmpty { defaults.headline },
                subtitle = hero.subtitle.trim().ifEmpty { defaults.subtitle },
                primaryCtaLabel = hero.primaryCtaLabel.trim().ifEmpty { defaults.primaryCtaLabel },
                secondaryCtaLabel = hero.secondaryCtaLabel.trim().ifEmpty { defaults.secondaryCtaLabel },
                supportTitle = hero.supportTitle.trim().ifEmpty { defaults.supportTitle },
                supportSubtitle = hero.supportSubtitle.trim().ifEmpty { defaults.supportSubtitle }
            )
        }
    }
}

/**
 * Safe navigation destination resolved from a remote [BannerActionRoute].
 */
@Immutable
data class BannerNavigationTarget(
    val page: AppPage,
    val category: String? = null
)

/**
 * Immutable UI state for the storefront promotional / active campaign banner.
 */
@Immutable
data class PromoBannerUiModel(
    val isVisible: Boolean = false,
    val isFromActiveCampaign: Boolean = false,
    val activeCampaignId: String? = null,
    val activeCampaignName: String? = null,
    val eyebrow: String = "",
    val title: String = "",
    val subtitle: String = "",
    val ctaLabel: String = "",
    val actionRoute: BannerActionRoute = BannerActionRoute.NONE,
    val navigationTarget: BannerNavigationTarget? = null,
    val imageUrl: String = "",
    val backgroundColor: Color = BrandBlueDark,
    val textColor: Color = Color.White,
    val imageDecision: BannerImageRenderDecision = BannerImageRenderDecision.FallbackOnly("EMPTY_URL")
) {
    val hasClickableCta: Boolean
        get() = navigationTarget != null && ctaLabel.isNotBlank()

    companion object {
        val HIDDEN: PromoBannerUiModel = PromoBannerUiModel()
    }
}

/**
 * Immutable UI state for the optional non-blocking maintenance notice strip.
 */
@Immutable
data class MaintenanceBannerUiModel(
    val isVisible: Boolean = false,
    val message: String = ""
) {
    companion object {
        val HIDDEN: MaintenanceBannerUiModel = MaintenanceBannerUiModel()
    }
}

/**
 * Immutable UI-ready feature flags. Security-critical capabilities (authentication,
 * profile gating, Security Center, screen shield, and App Check) are intentionally excluded
 * so they can never be disabled remotely.
 */
@Immutable
data class StorefrontFeatureFlagsUiModel(
    val aiAssistantEnabled: Boolean = true,
    val serviceRepairEnabled: Boolean = true,
    val quoteRequestsEnabled: Boolean = true,
    val productReviewsEnabled: Boolean = true,
    val wishlistEnabled: Boolean = true,
    val promoBannerEnabled: Boolean = true,
    val maintenanceBannerEnabled: Boolean = false,
    val maintenanceBannerText: String = ""
) {
    companion object {
        val DEFAULT: StorefrontFeatureFlagsUiModel = StorefrontFeatureFlagsUiModel()

        fun fromRemote(flags: RemoteFeatureFlagsConfig): StorefrontFeatureFlagsUiModel =
            StorefrontFeatureFlagsUiModel(
                aiAssistantEnabled = flags.aiAssistantEnabled,
                serviceRepairEnabled = flags.serviceRepairEnabled,
                quoteRequestsEnabled = flags.quoteRequestsEnabled,
                productReviewsEnabled = flags.productReviewsEnabled,
                wishlistEnabled = flags.wishlistEnabled,
                promoBannerEnabled = flags.promoBannerEnabled,
                maintenanceBannerEnabled = flags.maintenanceBannerEnabled,
                maintenanceBannerText = flags.maintenanceBannerText.trim()
            )
    }
}

/**
 * Complete, immutable storefront UI configuration snapshot observed by Compose screens.
 */
@Immutable
data class StorefrontConfigUiState(
    val status: StorefrontConfigStatus = StorefrontConfigStatus.SAFE_DEFAULT,
    val source: ConfigSource = ConfigSource.BUNDLED_DEFAULT,
    val publishedVersion: Int = DefaultStorefrontConfigs.BUNDLED_PUBLISHED.version,
    val themePalette: StorefrontThemePalette = StorefrontThemePalette.DEFAULT,
    val hero: HeroCopyUiModel = HeroCopyUiModel.DEFAULT,
    val promoBanner: PromoBannerUiModel = PromoBannerUiModel.HIDDEN,
    val maintenanceBanner: MaintenanceBannerUiModel = MaintenanceBannerUiModel.HIDDEN,
    val featureFlags: StorefrontFeatureFlagsUiModel = StorefrontFeatureFlagsUiModel.DEFAULT,
    val homepageSections: List<HomepageSectionKey> = HomepageSectionKey.DEFAULT_ORDER,
    val activeCampaignId: String? = null,
    val activeCampaignName: String? = null,
    val clockTrustLevel: ClockTrustLevel = ClockTrustLevel.UNVERIFIED_FLOOR_ONLY,
    val clockUsableForCampaigns: Boolean = false,
    val isOffline: Boolean = false,
    val hasValidationRejection: Boolean = false,
    val lastValidationRejection: String? = null
) {
    companion object {
        val DEFAULT: StorefrontConfigUiState = StorefrontConfigUiState()
    }
}

/**
 * Pure-Kotlin mapper translating Stage 2 [RemoteConfigRuntimeState] into immutable Compose UI state.
 *
 * Guarantees:
 * - Never throws on malformed/partial fields; isolates failures to safe component fallbacks.
 * - Enforces feature-flag safety across routes (e.g., blocks [BannerActionRoute.SERVICE] if
 *   `serviceRepairEnabled == false`).
 * - Delegates all banner image URL gating to Stage 2 [RemoteBannerImagePolicy.decide].
 * - Guarantees a non-empty deduplicated list of [HomepageSectionKey] values.
 */
object StorefrontRemoteConfigUiMapper {

    fun map(
        runtimeState: RemoteConfigRuntimeState,
        isOffline: Boolean = false,
        isInitialSyncPending: Boolean = false
    ): StorefrontConfigUiState {
        val resolved = runtimeState.resolved
        val flags = StorefrontFeatureFlagsUiModel.fromRemote(resolved.featureFlags)
        val palette = StorefrontThemePalette.fromRemoteTheme(resolved.effectiveTheme)
        val hero = HeroCopyUiModel.fromRemoteHero(resolved.hero)
        val sections = sanitizeHomepageSections(resolved.homepageSections)
        val promoBanner = mapPromoBanner(
            banner = resolved.effectivePromoBanner,
            featureFlags = flags,
            activeCampaignId = resolved.activeCampaign?.id,
            activeCampaignName = resolved.activeCampaign?.name,
            isOffline = isOffline || runtimeState.offlineOrDegraded
        )
        val maintenanceBanner = mapMaintenanceBanner(flags)
        val status = resolveStatus(
            runtimeState = runtimeState,
            isOffline = isOffline,
            isInitialSyncPending = isInitialSyncPending
        )

        return StorefrontConfigUiState(
            status = status,
            source = resolved.source,
            publishedVersion = resolved.publishedVersion,
            themePalette = palette,
            hero = hero,
            promoBanner = promoBanner,
            maintenanceBanner = maintenanceBanner,
            featureFlags = flags,
            homepageSections = sections,
            activeCampaignId = resolved.activeCampaign?.id,
            activeCampaignName = resolved.activeCampaign?.name,
            clockTrustLevel = runtimeState.clockEvaluation.trustLevel,
            clockUsableForCampaigns = runtimeState.clockEvaluation.clockUsableForCampaigns,
            isOffline = isOffline,
            hasValidationRejection = runtimeState.lastValidationRejection != null,
            lastValidationRejection = runtimeState.lastValidationRejection
        )
    }

    /**
     * Resolves a validated [BannerActionRoute] into an existing in-app [AppPage] and optional category,
     * respecting active feature flags (for instance, refusing [AppPage.SERVICE] when repairs are disabled).
     */
    fun resolveBannerNavigation(
        route: BannerActionRoute,
        featureFlags: StorefrontFeatureFlagsUiModel
    ): BannerNavigationTarget? = when (route) {
        BannerActionRoute.NONE -> null
        BannerActionRoute.SHOP_ALL -> BannerNavigationTarget(AppPage.SHOP, "All")
        BannerActionRoute.SHOP_PRINTERS -> BannerNavigationTarget(AppPage.SHOP, "Printers")
        BannerActionRoute.SHOP_TONER -> BannerNavigationTarget(AppPage.SHOP, "Toner & Ink")
        BannerActionRoute.SHOP_ACCESSORIES -> BannerNavigationTarget(AppPage.SHOP, "Accessories")
        BannerActionRoute.SERVICE -> if (featureFlags.serviceRepairEnabled) {
            BannerNavigationTarget(AppPage.SERVICE, null)
        } else {
            null
        }
        BannerActionRoute.CONTACT -> BannerNavigationTarget(AppPage.CONTACT, null)
        BannerActionRoute.ORDERS -> BannerNavigationTarget(AppPage.ORDERS, null)
    }

    /**
     * Ensures the homepage section list is always deduplicated and non-empty.
     */
    fun sanitizeHomepageSections(sections: List<HomepageSectionKey>): List<HomepageSectionKey> {
        val unique = sections.distinct()
        return unique.ifEmpty { HomepageSectionKey.DEFAULT_ORDER }
    }

    internal fun mapPromoBanner(
        banner: RemotePromoBannerConfig,
        featureFlags: StorefrontFeatureFlagsUiModel,
        activeCampaignId: String?,
        activeCampaignName: String?,
        isOffline: Boolean
    ): PromoBannerUiModel {
        val trimmedTitle = banner.title.trim()
        val shouldShow = featureFlags.promoBannerEnabled && banner.enabled && trimmedTitle.length >= 2
        if (!shouldShow) {
            return PromoBannerUiModel.HIDDEN
        }

        // Re-validate banner contrast defensively; fall back to M B Infoware high-contrast blue/white if needed
        val bannerIssues = RemoteConfigValidator.validatePromoBanner(banner)
        val hasColorIssue = bannerIssues.any {
            it.field.endsWith("backgroundHex") || it.field.endsWith("textHex")
        }
        val bgColor = if (hasColorIssue) {
            BrandBlueDark
        } else {
            StorefrontThemePalette.parseHexOrFallback(banner.backgroundHex, BrandBlueDark)
        }
        val txtColor = if (hasColorIssue) {
            Color.White
        } else {
            StorefrontThemePalette.parseHexOrFallback(banner.textHex, Color.White)
        }

        val imageDecision = RemoteBannerImagePolicy.decide(
            rawImageUrl = banner.imageUrl,
            isOffline = isOffline
        )
        val safeImageUrl = when (imageDecision) {
            is BannerImageRenderDecision.LoadWithFallback -> imageDecision.sanitizedUrl
            is BannerImageRenderDecision.FallbackOnly -> ""
        }

        val navTarget = resolveBannerNavigation(banner.actionRoute, featureFlags)
        val ctaLabel = if (navTarget != null) banner.ctaLabel.trim() else ""

        return PromoBannerUiModel(
            isVisible = true,
            isFromActiveCampaign = activeCampaignId != null,
            activeCampaignId = activeCampaignId,
            activeCampaignName = activeCampaignName,
            eyebrow = banner.eyebrow.trim(),
            title = trimmedTitle,
            subtitle = banner.subtitle.trim(),
            ctaLabel = ctaLabel,
            actionRoute = banner.actionRoute,
            navigationTarget = navTarget,
            imageUrl = safeImageUrl,
            backgroundColor = bgColor,
            textColor = txtColor,
            imageDecision = imageDecision
        )
    }

    internal fun mapMaintenanceBanner(flags: StorefrontFeatureFlagsUiModel): MaintenanceBannerUiModel {
        val msg = flags.maintenanceBannerText.trim()
        return if (flags.maintenanceBannerEnabled && msg.length >= 4) {
            MaintenanceBannerUiModel(isVisible = true, message = msg)
        } else {
            MaintenanceBannerUiModel.HIDDEN
        }
    }

    private fun resolveStatus(
        runtimeState: RemoteConfigRuntimeState,
        isOffline: Boolean,
        isInitialSyncPending: Boolean
    ): StorefrontConfigStatus {
        val hasFault = runtimeState.lastValidationRejection != null ||
            runtimeState.lastNetworkError != null ||
            runtimeState.cacheCorruptionDetected
        val source = runtimeState.resolved.source

        return when {
            isInitialSyncPending && source == ConfigSource.BUNDLED_DEFAULT && !isOffline && !hasFault ->
                StorefrontConfigStatus.LOADING
            source == ConfigSource.REMOTE_PUBLISHED && !isOffline && !runtimeState.offlineOrDegraded &&
                runtimeState.lastValidationRejection == null ->
                StorefrontConfigStatus.REMOTE_ACTIVE
            hasFault ->
                StorefrontConfigStatus.DEGRADED_FALLBACK
            source == ConfigSource.LOCAL_CACHE || isOffline || runtimeState.offlineOrDegraded ->
                StorefrontConfigStatus.OFFLINE_CACHE
            else ->
                StorefrontConfigStatus.SAFE_DEFAULT
        }
    }
}
