package com.mbinfoware.app.data.remoteconfig

import androidx.annotation.Keep

/**
 * Canonical constants and bounds matching Stage 1 `firestore.rules` and `firebase-blueprint.json` 1:1.
 */
object RemoteConfigConstants {
    const val SUPPORTED_SCHEMA_VERSION = 1
    const val MIN_PUBLISHED_VERSION = 1
    const val MAX_PUBLISHED_VERSION = 1_000_000
    const val MIN_CAMPAIGN_PRIORITY = 1
    const val MAX_CAMPAIGN_PRIORITY = 100
    const val MAX_BANNER_URL_LENGTH = 500
    const val MIN_BANNER_URL_LENGTH = 12
    const val MIN_HOMEPAGE_SECTIONS = 1
    const val MAX_HOMEPAGE_SECTIONS = 6

    // 2024-01-01T00:00:00Z and 2035-01-01T00:00:00Z matching firestore.rules timestamp.date bounds
    const val MIN_CAMPAIGN_EPOCH_MS = 1704067200000L
    const val MAX_CAMPAIGN_EPOCH_MS = 2051222400000L

    // WCAG 2.1 contrast guardrails enforced client-side before applying remote themes/banners
    const val MIN_PRIMARY_CONTRAST_RATIO = 4.5
    const val MIN_SECONDARY_CONTRAST_RATIO = 3.0

    // Firestore collection/document paths
    const val COLLECTION_APP_CONFIG = "app_config"
    const val DOC_PUBLISHED = "published"
    const val DOC_DRAFT = "draft"
    const val SUBCOLLECTION_HISTORY = "history"
    const val SUBCOLLECTION_CAMPAIGNS = "campaigns"
    const val SUBCOLLECTION_USER_META = "meta"
    const val DOC_CLOCK_SYNC = "clock_sync"
}

@Keep
enum class BannerActionRoute(val wireValue: String) {
    NONE("NONE"),
    SHOP_ALL("SHOP_ALL"),
    SHOP_PRINTERS("SHOP_PRINTERS"),
    SHOP_TONER("SHOP_TONER"),
    SHOP_ACCESSORIES("SHOP_ACCESSORIES"),
    SERVICE("SERVICE"),
    CONTACT("CONTACT"),
    ORDERS("ORDERS");

    companion object {
        fun fromWireValueOrNull(raw: String?): BannerActionRoute? =
            entries.firstOrNull { it.wireValue == raw }

        fun fromWireValueOrDefault(raw: String?): BannerActionRoute =
            fromWireValueOrNull(raw) ?: NONE
    }
}

@Keep
enum class HomepageSectionKey(val wireValue: String) {
    PROMO_BANNER("PROMO_BANNER"),
    WELCOME_HERO("WELCOME_HERO"),
    CATEGORIES("CATEGORIES"),
    FEATURED_PRODUCTS("FEATURED_PRODUCTS"),
    SUPPORT_CARD("SUPPORT_CARD"),
    FOOTER("FOOTER");

    companion object {
        fun fromWireValueOrNull(raw: String?): HomepageSectionKey? =
            entries.firstOrNull { it.wireValue == raw }

        val DEFAULT_ORDER: List<HomepageSectionKey> = listOf(
            PROMO_BANNER,
            WELCOME_HERO,
            CATEGORIES,
            FEATURED_PRODUCTS,
            SUPPORT_CARD,
            FOOTER
        )
    }
}

@Keep
enum class ConfigPublishAction(val wireValue: String) {
    PUBLISH("PUBLISH"),
    ROLLBACK("ROLLBACK");

    companion object {
        fun fromWireValueOrNull(raw: String?): ConfigPublishAction? =
            entries.firstOrNull { it.wireValue == raw }
    }
}

@Keep
enum class CampaignStatus(val wireValue: String) {
    DRAFT("DRAFT"),
    PUBLISHED("PUBLISHED"),
    ARCHIVED("ARCHIVED");

    companion object {
        fun fromWireValueOrNull(raw: String?): CampaignStatus? =
            entries.firstOrNull { it.wireValue == raw }
    }
}

@Keep
enum class ConfigSource {
    BUNDLED_DEFAULT,
    LOCAL_CACHE,
    REMOTE_PUBLISHED,
    LOCAL_PREVIEW
}

@Keep
data class RemoteThemeConfig(
    val primaryHex: String = "#2563EB",
    val secondaryHex: String = "#16A34A",
    val backgroundHex: String = "#F6F8FC",
    val surfaceHex: String = "#FFFFFF",
    val textPrimaryHex: String = "#0F172A",
    val textSecondaryHex: String = "#475569",
    val accentHex: String = "#1D4ED8"
)

@Keep
data class RemoteHeroConfig(
    val badgeText: String = "Trusted Since 1995 • Surendranagar",
    val headline: String = "Printers, Toner & Tech\nMade Simple.",
    val subtitle: String = "Genuine HP & Canon printers, toner cartridges, and office accessories — delivered fast in Surendranagar.",
    val primaryCtaLabel: String = "Shop Now",
    val secondaryCtaLabel: String = "Bulk Quotes",
    val supportTitle: String = "Need help ordering?",
    val supportSubtitle: String = "Speak directly with our Mega Mall showroom team."
)

@Keep
data class RemotePromoBannerConfig(
    val enabled: Boolean = false,
    val eyebrow: String = "",
    val title: String = "",
    val subtitle: String = "",
    val ctaLabel: String = "",
    val actionRoute: BannerActionRoute = BannerActionRoute.NONE,
    val imageUrl: String = "",
    val backgroundHex: String = "#1D4ED8",
    val textHex: String = "#FFFFFF"
)

@Keep
data class RemoteFeatureFlagsConfig(
    val aiAssistantEnabled: Boolean = true,
    val serviceRepairEnabled: Boolean = true,
    val quoteRequestsEnabled: Boolean = true,
    val productReviewsEnabled: Boolean = true,
    val wishlistEnabled: Boolean = true,
    val promoBannerEnabled: Boolean = true,
    val maintenanceBannerEnabled: Boolean = false,
    val maintenanceBannerText: String = ""
)

@Keep
data class CoreStorefrontConfig(
    val schemaVersion: Int = RemoteConfigConstants.SUPPORTED_SCHEMA_VERSION,
    val theme: RemoteThemeConfig = RemoteThemeConfig(),
    val hero: RemoteHeroConfig = RemoteHeroConfig(),
    val promoBanner: RemotePromoBannerConfig = RemotePromoBannerConfig(),
    val featureFlags: RemoteFeatureFlagsConfig = RemoteFeatureFlagsConfig(),
    val homepageSections: List<HomepageSectionKey> = HomepageSectionKey.DEFAULT_ORDER
)

@Keep
data class PublishedStorefrontConfig(
    val core: CoreStorefrontConfig = CoreStorefrontConfig(),
    val version: Int = 1,
    val actionType: ConfigPublishAction = ConfigPublishAction.PUBLISH,
    val rolledBackFromVersion: Int? = null,
    val changeSummary: String = "Bundled default storefront configuration",
    val publishedByUid: String = "system_default",
    val publishedByEmail: String = "system@mbinfoware.in",
    val publishedAtEpochMs: Long = RemoteConfigConstants.MIN_CAMPAIGN_EPOCH_MS,
    val createdAtEpochMs: Long = RemoteConfigConstants.MIN_CAMPAIGN_EPOCH_MS,
    val updatedAtEpochMs: Long = RemoteConfigConstants.MIN_CAMPAIGN_EPOCH_MS
)

@Keep
data class DraftStorefrontConfig(
    val core: CoreStorefrontConfig = CoreStorefrontConfig(),
    val baseVersion: Int = 0,
    val draftNote: String = "",
    val updatedByUid: String = "",
    val updatedByEmail: String = "",
    val createdAtEpochMs: Long = 0L,
    val updatedAtEpochMs: Long = 0L
)

@Keep
data class ConfigHistoryEntry(
    val id: String = "",
    val core: CoreStorefrontConfig = CoreStorefrontConfig(),
    val version: Int = 1,
    val actionType: ConfigPublishAction = ConfigPublishAction.PUBLISH,
    val rolledBackFromVersion: Int? = null,
    val changeSummary: String = "",
    val publishedByUid: String = "",
    val publishedByEmail: String = "",
    val publishedAtEpochMs: Long = 0L
)

@Keep
data class StorefrontCampaign(
    val id: String = "",
    val name: String = "",
    val status: CampaignStatus = CampaignStatus.DRAFT,
    val priority: Int = 50,
    val startAtEpochMs: Long = 0L,
    val endAtEpochMs: Long = 0L,
    val bannerEnabled: Boolean = true,
    val bannerEyebrow: String = "",
    val bannerTitle: String = "",
    val bannerSubtitle: String = "",
    val bannerCtaLabel: String = "",
    val bannerActionRoute: BannerActionRoute = BannerActionRoute.NONE,
    val bannerImageUrl: String = "",
    val bannerBackgroundHex: String = "#1D4ED8",
    val bannerTextHex: String = "#FFFFFF",
    val applyThemeOverride: Boolean = false,
    val themeOverride: RemoteThemeConfig? = null,
    val updatedByUid: String = "",
    val createdAtEpochMs: Long = 0L,
    val updatedAtEpochMs: Long = 0L
) {
    fun toPromoBannerConfig(): RemotePromoBannerConfig = RemotePromoBannerConfig(
        enabled = bannerEnabled,
        eyebrow = bannerEyebrow,
        title = bannerTitle,
        subtitle = bannerSubtitle,
        ctaLabel = bannerCtaLabel,
        actionRoute = bannerActionRoute,
        imageUrl = bannerImageUrl,
        backgroundHex = bannerBackgroundHex,
        textHex = bannerTextHex
    )
}

@Keep
data class ResolvedStorefrontConfig(
    val publishedVersion: Int,
    val source: ConfigSource,
    val effectiveTheme: RemoteThemeConfig,
    val hero: RemoteHeroConfig,
    val effectivePromoBanner: RemotePromoBannerConfig,
    val featureFlags: RemoteFeatureFlagsConfig,
    val homepageSections: List<HomepageSectionKey>,
    val activeCampaign: StorefrontCampaign? = null,
    val effectiveNowEpochMs: Long = 0L,
    val clockTrustLevel: ClockTrustLevel = ClockTrustLevel.UNVERIFIED_FLOOR_ONLY
)

/**
 * Bundled default configuration matching M B Infoware's established branding and storefront layout.
 * Used on first offline cold start or whenever remote/cached configurations fail validation.
 */
object DefaultStorefrontConfigs {
    val BUNDLED_CORE: CoreStorefrontConfig = CoreStorefrontConfig(
        schemaVersion = RemoteConfigConstants.SUPPORTED_SCHEMA_VERSION,
        theme = RemoteThemeConfig(),
        hero = RemoteHeroConfig(),
        promoBanner = RemotePromoBannerConfig(),
        featureFlags = RemoteFeatureFlagsConfig(),
        homepageSections = HomepageSectionKey.DEFAULT_ORDER
    )

    val BUNDLED_PUBLISHED: PublishedStorefrontConfig = PublishedStorefrontConfig(
        core = BUNDLED_CORE,
        version = 1,
        actionType = ConfigPublishAction.PUBLISH,
        rolledBackFromVersion = null,
        changeSummary = "Default M B Infoware storefront configuration",
        publishedByUid = "bundled_default",
        publishedByEmail = "system@mbinfoware.in",
        publishedAtEpochMs = RemoteConfigConstants.MIN_CAMPAIGN_EPOCH_MS,
        createdAtEpochMs = RemoteConfigConstants.MIN_CAMPAIGN_EPOCH_MS,
        updatedAtEpochMs = RemoteConfigConstants.MIN_CAMPAIGN_EPOCH_MS
    )
}
