package com.mbinfoware.app.data.remoteconfig

import com.google.firebase.Timestamp
import com.google.firebase.firestore.FieldValue
import java.util.Date

sealed class FirestoreDecodeResult<out T> {
    data class Success<T>(val value: T) : FirestoreDecodeResult<T>()
    data class Failure(
        val code: String,
        val message: String,
        val issues: List<ValidationIssue> = emptyList()
    ) : FirestoreDecodeResult<Nothing>()
}

private class MapperException(val code: String, message: String) : IllegalArgumentException(message)

/**
 * Strict bidirectional mapper between Firestore document maps (`Map<String, Any?>`) and
 * Stage 2 Kotlin Remote Configuration models.
 *
 * Read path guarantees:
 * - Safe numeric coercion (no unsafe `as Long` / `as Int` casts).
 * - Strict field allowlisting (rejects missing required fields AND unexpected extra fields).
 * - Rejects unsupported `schemaVersion` values and explicit `null` on absent-only optional keys.
 * - Full [RemoteConfigValidator] verification before returning [FirestoreDecodeResult.Success].
 *
 * Write path guarantees:
 * - Exact key-count and field-name parity with Stage 1 `firestore.rules`.
 * - Never writes `"id"` into document payloads.
 * - Uses [FieldValue.serverTimestamp] for server-managed timestamps.
 * - Strips null optional fields via `.filterValues { it != null }`.
 * - Dedicated rollback write mappers ([toRollbackPublishedWriteMap], [toRollbackHistoryWriteMap])
 *   preserve exact historical core fields verbatim (without trimming strings or uppercasing hex)
 *   so Stage 1 `firestore.rules` `matchesRollbackTarget(incoming())` deep equality always holds.
 */
object RemoteConfigFirestoreMapper {

    private val PUBLISHED_REQUIRED_KEYS = setOf(
        "schemaVersion", "version", "actionType", "changeSummary",
        "publishedByUid", "publishedByEmail", "theme", "hero",
        "promoBanner", "featureFlags", "homepageSections",
        "publishedAt", "createdAt", "updatedAt"
    )
    private val PUBLISHED_ALLOWED_KEYS = PUBLISHED_REQUIRED_KEYS + "rolledBackFromVersion"

    private val DRAFT_KEYS = setOf(
        "schemaVersion", "baseVersion", "draftNote",
        "updatedByUid", "updatedByEmail", "theme", "hero",
        "promoBanner", "featureFlags", "homepageSections",
        "createdAt", "updatedAt"
    )

    private val HISTORY_REQUIRED_KEYS = setOf(
        "schemaVersion", "version", "actionType", "changeSummary",
        "publishedByUid", "publishedByEmail", "theme", "hero",
        "promoBanner", "featureFlags", "homepageSections", "publishedAt"
    )
    private val HISTORY_ALLOWED_KEYS = HISTORY_REQUIRED_KEYS + "rolledBackFromVersion"

    private val CAMPAIGN_REQUIRED_KEYS = setOf(
        "name", "status", "priority", "startAt", "endAt",
        "bannerEnabled", "bannerEyebrow", "bannerTitle", "bannerSubtitle",
        "bannerCtaLabel", "bannerActionRoute", "bannerImageUrl",
        "bannerBackgroundHex", "bannerTextHex", "applyThemeOverride",
        "updatedByUid", "createdAt", "updatedAt"
    )
    private val CAMPAIGN_ALLOWED_KEYS = CAMPAIGN_REQUIRED_KEYS + "themeOverride"

    private val THEME_KEYS = setOf(
        "primaryHex", "secondaryHex", "backgroundHex", "surfaceHex",
        "textPrimaryHex", "textSecondaryHex", "accentHex"
    )
    private val HERO_KEYS = setOf(
        "badgeText", "headline", "subtitle", "primaryCtaLabel",
        "secondaryCtaLabel", "supportTitle", "supportSubtitle"
    )
    private val PROMO_BANNER_KEYS = setOf(
        "enabled", "eyebrow", "title", "subtitle", "ctaLabel",
        "actionRoute", "imageUrl", "backgroundHex", "textHex"
    )
    private val FEATURE_FLAGS_KEYS = setOf(
        "aiAssistantEnabled", "serviceRepairEnabled", "quoteRequestsEnabled",
        "productReviewsEnabled", "wishlistEnabled", "promoBannerEnabled",
        "maintenanceBannerEnabled", "maintenanceBannerText"
    )

    // =========================================================================
    // Read Path: Firestore Map -> Validated Kotlin Models
    // =========================================================================

    fun decodePublishedConfig(data: Map<String, Any?>): FirestoreDecodeResult<PublishedStorefrontConfig> {
        return try {
            checkExactKeys(data, PUBLISHED_REQUIRED_KEYS, PUBLISHED_ALLOWED_KEYS, "published")
            val core = decodeCoreFields(data, "published")
            val version = requireInt(data, "version", "published")
            val actionRaw = requireString(data, "actionType", "published")
            val actionType = ConfigPublishAction.fromWireValueOrNull(actionRaw)
                ?: throw MapperException("INVALID_ENUM", "Unknown actionType '$actionRaw'.")
            val rolledBackFrom = optionalStrictInt(data, "rolledBackFromVersion", "published")

            val model = PublishedStorefrontConfig(
                core = core,
                version = version,
                actionType = actionType,
                rolledBackFromVersion = rolledBackFrom,
                changeSummary = requireString(data, "changeSummary", "published"),
                publishedByUid = requireString(data, "publishedByUid", "published"),
                publishedByEmail = requireString(data, "publishedByEmail", "published"),
                publishedAtEpochMs = requireTimestampEpochMs(data, "publishedAt", "published"),
                createdAtEpochMs = requireTimestampEpochMs(data, "createdAt", "published"),
                updatedAtEpochMs = requireTimestampEpochMs(data, "updatedAt", "published")
            )
            val validation = RemoteConfigValidator.validatePublishedConfig(model)
            if (!validation.valid) {
                FirestoreDecodeResult.Failure(
                    code = validation.issues.first().code,
                    message = validation.issues.joinToString("; ") { "${it.field}: ${it.message}" },
                    issues = validation.issues
                )
            } else {
                FirestoreDecodeResult.Success(model)
            }
        } catch (e: MapperException) {
            FirestoreDecodeResult.Failure(e.code, e.message ?: "Failed to decode published config.")
        }
    }

    fun decodeDraftConfig(data: Map<String, Any?>): FirestoreDecodeResult<DraftStorefrontConfig> {
        return try {
            checkExactKeys(data, DRAFT_KEYS, DRAFT_KEYS, "draft")
            val core = decodeCoreFields(data, "draft")
            val model = DraftStorefrontConfig(
                core = core,
                baseVersion = requireInt(data, "baseVersion", "draft"),
                draftNote = requireString(data, "draftNote", "draft"),
                updatedByUid = requireString(data, "updatedByUid", "draft"),
                updatedByEmail = requireString(data, "updatedByEmail", "draft"),
                createdAtEpochMs = requireTimestampEpochMs(data, "createdAt", "draft"),
                updatedAtEpochMs = requireTimestampEpochMs(data, "updatedAt", "draft")
            )
            val validation = RemoteConfigValidator.validateDraftConfig(model)
            if (!validation.valid) {
                FirestoreDecodeResult.Failure(
                    code = validation.issues.first().code,
                    message = validation.issues.joinToString("; ") { "${it.field}: ${it.message}" },
                    issues = validation.issues
                )
            } else {
                FirestoreDecodeResult.Success(model)
            }
        } catch (e: MapperException) {
            FirestoreDecodeResult.Failure(e.code, e.message ?: "Failed to decode draft config.")
        }
    }

    fun decodeHistoryEntry(documentId: String, data: Map<String, Any?>): FirestoreDecodeResult<ConfigHistoryEntry> {
        return try {
            checkExactKeys(data, HISTORY_REQUIRED_KEYS, HISTORY_ALLOWED_KEYS, "history/$documentId")
            val core = decodeCoreFields(data, "history/$documentId")
            val version = requireInt(data, "version", "history/$documentId")
            val expectedDocId = "v_$version"
            if (documentId != expectedDocId) {
                throw MapperException(
                    "INVALID_HISTORY_DOC_ID",
                    "History document ID '$documentId' does not match expected '$expectedDocId'."
                )
            }
            val actionRaw = requireString(data, "actionType", "history/$documentId")
            val actionType = ConfigPublishAction.fromWireValueOrNull(actionRaw)
                ?: throw MapperException("INVALID_ENUM", "Unknown actionType '$actionRaw'.")
            val rolledBackFrom = optionalStrictInt(data, "rolledBackFromVersion", "history/$documentId")
            val publishedAt = requireTimestampEpochMs(data, "publishedAt", "history/$documentId")

            val entry = ConfigHistoryEntry(
                id = documentId,
                core = core,
                version = version,
                actionType = actionType,
                rolledBackFromVersion = rolledBackFrom,
                changeSummary = requireString(data, "changeSummary", "history/$documentId"),
                publishedByUid = requireString(data, "publishedByUid", "history/$documentId"),
                publishedByEmail = requireString(data, "publishedByEmail", "history/$documentId"),
                publishedAtEpochMs = publishedAt
            )
            // Validate as published snapshot parity
            val proxyPublished = PublishedStorefrontConfig(
                core = entry.core,
                version = entry.version,
                actionType = entry.actionType,
                rolledBackFromVersion = entry.rolledBackFromVersion,
                changeSummary = entry.changeSummary,
                publishedByUid = entry.publishedByUid,
                publishedByEmail = entry.publishedByEmail,
                publishedAtEpochMs = entry.publishedAtEpochMs,
                createdAtEpochMs = entry.publishedAtEpochMs,
                updatedAtEpochMs = entry.publishedAtEpochMs
            )
            val validation = RemoteConfigValidator.validatePublishedConfig(proxyPublished)
            if (!validation.valid) {
                FirestoreDecodeResult.Failure(
                    code = validation.issues.first().code,
                    message = validation.issues.joinToString("; ") { "${it.field}: ${it.message}" },
                    issues = validation.issues
                )
            } else {
                FirestoreDecodeResult.Success(entry)
            }
        } catch (e: MapperException) {
            FirestoreDecodeResult.Failure(e.code, e.message ?: "Failed to decode history entry.")
        }
    }

    fun decodeCampaign(documentId: String, data: Map<String, Any?>): FirestoreDecodeResult<StorefrontCampaign> {
        return try {
            checkExactKeys(data, CAMPAIGN_REQUIRED_KEYS, CAMPAIGN_ALLOWED_KEYS, "campaigns/$documentId")
            val statusRaw = requireString(data, "status", "campaigns/$documentId")
            val status = CampaignStatus.fromWireValueOrNull(statusRaw)
                ?: throw MapperException("INVALID_ENUM", "Unknown campaign status '$statusRaw'.")
            val routeRaw = requireString(data, "bannerActionRoute", "campaigns/$documentId")
            val route = BannerActionRoute.fromWireValueOrNull(routeRaw)
                ?: throw MapperException("INVALID_ENUM", "Unknown bannerActionRoute '$routeRaw'.")
            val applyOverride = requireBool(data, "applyThemeOverride", "campaigns/$documentId")
            val themeOverride = if ("themeOverride" in data) {
                decodeThemeMap(
                    requireMap(data, "themeOverride", "campaigns/$documentId"),
                    "campaigns/$documentId.themeOverride"
                )
            } else {
                null
            }

            val campaign = StorefrontCampaign(
                id = documentId,
                name = requireString(data, "name", "campaigns/$documentId"),
                status = status,
                priority = requireInt(data, "priority", "campaigns/$documentId"),
                startAtEpochMs = requireTimestampEpochMs(data, "startAt", "campaigns/$documentId"),
                endAtEpochMs = requireTimestampEpochMs(data, "endAt", "campaigns/$documentId"),
                bannerEnabled = requireBool(data, "bannerEnabled", "campaigns/$documentId"),
                bannerEyebrow = requireString(data, "bannerEyebrow", "campaigns/$documentId"),
                bannerTitle = requireString(data, "bannerTitle", "campaigns/$documentId"),
                bannerSubtitle = requireString(data, "bannerSubtitle", "campaigns/$documentId"),
                bannerCtaLabel = requireString(data, "bannerCtaLabel", "campaigns/$documentId"),
                bannerActionRoute = route,
                bannerImageUrl = requireString(data, "bannerImageUrl", "campaigns/$documentId"),
                bannerBackgroundHex = requireString(data, "bannerBackgroundHex", "campaigns/$documentId"),
                bannerTextHex = requireString(data, "bannerTextHex", "campaigns/$documentId"),
                applyThemeOverride = applyOverride,
                themeOverride = themeOverride,
                updatedByUid = requireString(data, "updatedByUid", "campaigns/$documentId"),
                createdAtEpochMs = requireTimestampEpochMs(data, "createdAt", "campaigns/$documentId"),
                updatedAtEpochMs = requireTimestampEpochMs(data, "updatedAt", "campaigns/$documentId")
            )
            val validation = RemoteConfigValidator.validateCampaign(campaign)
            if (!validation.valid) {
                FirestoreDecodeResult.Failure(
                    code = validation.issues.first().code,
                    message = validation.issues.joinToString("; ") { "${it.field}: ${it.message}" },
                    issues = validation.issues
                )
            } else {
                FirestoreDecodeResult.Success(campaign)
            }
        } catch (e: MapperException) {
            FirestoreDecodeResult.Failure(e.code, e.message ?: "Failed to decode campaign '$documentId'.")
        }
    }

    // =========================================================================
    // Write Path: Validated Kotlin Models -> Stage 1 Exact Firestore Maps
    // =========================================================================

    fun toPublishedWriteMap(
        core: CoreStorefrontConfig,
        version: Int,
        actionType: ConfigPublishAction,
        rolledBackFromVersion: Int?,
        changeSummary: String,
        publishedByUid: String,
        publishedByEmail: String,
        existingCreatedAt: Any? = null,
        preserveExactCore: Boolean = (actionType == ConfigPublishAction.ROLLBACK)
    ): Map<String, Any> {
        val raw = linkedMapOf<String, Any?>(
            "schemaVersion" to core.schemaVersion,
            "version" to version,
            "actionType" to actionType.wireValue,
            "rolledBackFromVersion" to if (actionType == ConfigPublishAction.ROLLBACK) rolledBackFromVersion else null,
            "changeSummary" to changeSummary.trim(),
            "publishedByUid" to publishedByUid,
            "publishedByEmail" to publishedByEmail,
            "theme" to if (preserveExactCore) toExactThemeMap(core.theme) else toNormalizedThemeMap(core.theme),
            "hero" to if (preserveExactCore) toExactHeroMap(core.hero) else toNormalizedHeroMap(core.hero),
            "promoBanner" to if (preserveExactCore) toExactPromoBannerMap(core.promoBanner) else toNormalizedPromoBannerMap(core.promoBanner),
            "featureFlags" to if (preserveExactCore) toExactFeatureFlagsMap(core.featureFlags) else toNormalizedFeatureFlagsMap(core.featureFlags),
            "homepageSections" to core.homepageSections.map { it.wireValue },
            "publishedAt" to FieldValue.serverTimestamp(),
            "createdAt" to (existingCreatedAt ?: FieldValue.serverTimestamp()),
            "updatedAt" to FieldValue.serverTimestamp()
        )
        return raw.filterValues { it != null }.mapValues { it.value!! }
    }

    fun toHistoryWriteMap(
        core: CoreStorefrontConfig,
        version: Int,
        actionType: ConfigPublishAction,
        rolledBackFromVersion: Int?,
        changeSummary: String,
        publishedByUid: String,
        publishedByEmail: String,
        preserveExactCore: Boolean = (actionType == ConfigPublishAction.ROLLBACK)
    ): Map<String, Any> {
        val raw = linkedMapOf<String, Any?>(
            "schemaVersion" to core.schemaVersion,
            "version" to version,
            "actionType" to actionType.wireValue,
            "rolledBackFromVersion" to if (actionType == ConfigPublishAction.ROLLBACK) rolledBackFromVersion else null,
            "changeSummary" to changeSummary.trim(),
            "publishedByUid" to publishedByUid,
            "publishedByEmail" to publishedByEmail,
            "theme" to if (preserveExactCore) toExactThemeMap(core.theme) else toNormalizedThemeMap(core.theme),
            "hero" to if (preserveExactCore) toExactHeroMap(core.hero) else toNormalizedHeroMap(core.hero),
            "promoBanner" to if (preserveExactCore) toExactPromoBannerMap(core.promoBanner) else toNormalizedPromoBannerMap(core.promoBanner),
            "featureFlags" to if (preserveExactCore) toExactFeatureFlagsMap(core.featureFlags) else toNormalizedFeatureFlagsMap(core.featureFlags),
            "homepageSections" to core.homepageSections.map { it.wireValue },
            "publishedAt" to FieldValue.serverTimestamp()
        )
        return raw.filterValues { it != null }.mapValues { it.value!! }
    }

    /**
     * Builds the exact `/app_config/published` rollback write payload preserving every historical
     * `core` field verbatim (no string trimming or hex uppercasing) so Stage 1 `firestore.rules`
     * `matchesRollbackTarget(incoming())` deep equality holds even for legacy lowercase hex or
     * whitespace-sensitive historical entries.
     */
    fun toRollbackPublishedWriteMap(
        targetCore: CoreStorefrontConfig,
        nextVersion: Int,
        rolledBackFromVersion: Int,
        changeSummary: String,
        publishedByUid: String,
        publishedByEmail: String,
        existingCreatedAt: Any
    ): Map<String, Any> = toPublishedWriteMap(
        core = targetCore,
        version = nextVersion,
        actionType = ConfigPublishAction.ROLLBACK,
        rolledBackFromVersion = rolledBackFromVersion,
        changeSummary = changeSummary,
        publishedByUid = publishedByUid,
        publishedByEmail = publishedByEmail,
        existingCreatedAt = existingCreatedAt,
        preserveExactCore = true
    )

    /**
     * Builds the exact `/app_config/published/history/v_{nextVersion}` rollback snapshot preserving
     * every historical `core` field verbatim to match `/app_config/published` and Stage 1 rules.
     */
    fun toRollbackHistoryWriteMap(
        targetCore: CoreStorefrontConfig,
        nextVersion: Int,
        rolledBackFromVersion: Int,
        changeSummary: String,
        publishedByUid: String,
        publishedByEmail: String
    ): Map<String, Any> = toHistoryWriteMap(
        core = targetCore,
        version = nextVersion,
        actionType = ConfigPublishAction.ROLLBACK,
        rolledBackFromVersion = rolledBackFromVersion,
        changeSummary = changeSummary,
        publishedByUid = publishedByUid,
        publishedByEmail = publishedByEmail,
        preserveExactCore = true
    )

    fun toDraftWriteMap(
        draft: DraftStorefrontConfig,
        existingCreatedAt: Any? = null
    ): Map<String, Any> {
        val raw = linkedMapOf<String, Any?>(
            "schemaVersion" to draft.core.schemaVersion,
            "baseVersion" to draft.baseVersion,
            "draftNote" to draft.draftNote.trim(),
            "updatedByUid" to draft.updatedByUid,
            "updatedByEmail" to draft.updatedByEmail,
            "theme" to toNormalizedThemeMap(draft.core.theme),
            "hero" to toNormalizedHeroMap(draft.core.hero),
            "promoBanner" to toNormalizedPromoBannerMap(draft.core.promoBanner),
            "featureFlags" to toNormalizedFeatureFlagsMap(draft.core.featureFlags),
            "homepageSections" to draft.core.homepageSections.map { it.wireValue },
            "createdAt" to (existingCreatedAt ?: FieldValue.serverTimestamp()),
            "updatedAt" to FieldValue.serverTimestamp()
        )
        return raw.filterValues { it != null }.mapValues { it.value!! }
    }

    fun toCampaignWriteMap(
        campaign: StorefrontCampaign,
        existingCreatedAt: Any? = null
    ): Map<String, Any> {
        val raw = linkedMapOf<String, Any?>(
            "name" to campaign.name.trim(),
            "status" to campaign.status.wireValue,
            "priority" to campaign.priority,
            "startAt" to Timestamp(Date(campaign.startAtEpochMs)),
            "endAt" to Timestamp(Date(campaign.endAtEpochMs)),
            "bannerEnabled" to campaign.bannerEnabled,
            "bannerEyebrow" to campaign.bannerEyebrow.trim(),
            "bannerTitle" to campaign.bannerTitle.trim(),
            "bannerSubtitle" to campaign.bannerSubtitle.trim(),
            "bannerCtaLabel" to campaign.bannerCtaLabel.trim(),
            "bannerActionRoute" to campaign.bannerActionRoute.wireValue,
            "bannerImageUrl" to campaign.bannerImageUrl.trim(),
            "bannerBackgroundHex" to RemoteConfigValidator.normalizeHexColor(campaign.bannerBackgroundHex.trim()),
            "bannerTextHex" to RemoteConfigValidator.normalizeHexColor(campaign.bannerTextHex.trim()),
            "applyThemeOverride" to campaign.applyThemeOverride,
            "themeOverride" to if (campaign.applyThemeOverride && campaign.themeOverride != null) {
                toNormalizedThemeMap(campaign.themeOverride)
            } else {
                null
            },
            "updatedByUid" to campaign.updatedByUid,
            "createdAt" to (existingCreatedAt ?: FieldValue.serverTimestamp()),
            "updatedAt" to FieldValue.serverTimestamp()
        )
        return raw.filterValues { it != null }.mapValues { it.value!! }
    }

    // =========================================================================
    // Nested Object Converters & Safe Type Extractors
    // =========================================================================

    private fun decodeCoreFields(data: Map<String, Any?>, path: String): CoreStorefrontConfig {
        val schemaVersion = requireInt(data, "schemaVersion", path)
        if (schemaVersion != RemoteConfigConstants.SUPPORTED_SCHEMA_VERSION) {
            throw MapperException(
                "UNSUPPORTED_SCHEMA",
                "Unsupported schemaVersion $schemaVersion at $path; expected ${RemoteConfigConstants.SUPPORTED_SCHEMA_VERSION}."
            )
        }
        val theme = decodeThemeMap(requireMap(data, "theme", path), "$path.theme")
        val hero = decodeHeroMap(requireMap(data, "hero", path), "$path.hero")
        val promoBanner = decodePromoBannerMap(requireMap(data, "promoBanner", path), "$path.promoBanner")
        val featureFlags = decodeFeatureFlagsMap(requireMap(data, "featureFlags", path), "$path.featureFlags")
        val sectionsRaw = data["homepageSections"] as? List<*>
            ?: throw MapperException("TYPE_MISMATCH", "$path.homepageSections must be a list.")
        val sections = sectionsRaw.mapIndexed { idx, item ->
            val str = item as? String
                ?: throw MapperException("TYPE_MISMATCH", "$path.homepageSections[$idx] must be a string.")
            HomepageSectionKey.fromWireValueOrNull(str)
                ?: throw MapperException("INVALID_SECTION", "$path.homepageSections[$idx] unknown key '$str'.")
        }
        return CoreStorefrontConfig(
            schemaVersion = schemaVersion,
            theme = theme,
            hero = hero,
            promoBanner = promoBanner,
            featureFlags = featureFlags,
            homepageSections = sections
        )
    }

    private fun decodeThemeMap(map: Map<String, Any?>, path: String): RemoteThemeConfig {
        checkExactKeys(map, THEME_KEYS, THEME_KEYS, path)
        return RemoteThemeConfig(
            primaryHex = requireString(map, "primaryHex", path),
            secondaryHex = requireString(map, "secondaryHex", path),
            backgroundHex = requireString(map, "backgroundHex", path),
            surfaceHex = requireString(map, "surfaceHex", path),
            textPrimaryHex = requireString(map, "textPrimaryHex", path),
            textSecondaryHex = requireString(map, "textSecondaryHex", path),
            accentHex = requireString(map, "accentHex", path)
        )
    }

    private fun decodeHeroMap(map: Map<String, Any?>, path: String): RemoteHeroConfig {
        checkExactKeys(map, HERO_KEYS, HERO_KEYS, path)
        return RemoteHeroConfig(
            badgeText = requireString(map, "badgeText", path),
            headline = requireString(map, "headline", path),
            subtitle = requireString(map, "subtitle", path),
            primaryCtaLabel = requireString(map, "primaryCtaLabel", path),
            secondaryCtaLabel = requireString(map, "secondaryCtaLabel", path),
            supportTitle = requireString(map, "supportTitle", path),
            supportSubtitle = requireString(map, "supportSubtitle", path)
        )
    }

    private fun decodePromoBannerMap(map: Map<String, Any?>, path: String): RemotePromoBannerConfig {
        checkExactKeys(map, PROMO_BANNER_KEYS, PROMO_BANNER_KEYS, path)
        val routeRaw = requireString(map, "actionRoute", path)
        val route = BannerActionRoute.fromWireValueOrNull(routeRaw)
            ?: throw MapperException("INVALID_ENUM", "$path.actionRoute unknown value '$routeRaw'.")
        return RemotePromoBannerConfig(
            enabled = requireBool(map, "enabled", path),
            eyebrow = requireString(map, "eyebrow", path),
            title = requireString(map, "title", path),
            subtitle = requireString(map, "subtitle", path),
            ctaLabel = requireString(map, "ctaLabel", path),
            actionRoute = route,
            imageUrl = requireString(map, "imageUrl", path),
            backgroundHex = requireString(map, "backgroundHex", path),
            textHex = requireString(map, "textHex", path)
        )
    }

    private fun decodeFeatureFlagsMap(map: Map<String, Any?>, path: String): RemoteFeatureFlagsConfig {
        checkExactKeys(map, FEATURE_FLAGS_KEYS, FEATURE_FLAGS_KEYS, path)
        return RemoteFeatureFlagsConfig(
            aiAssistantEnabled = requireBool(map, "aiAssistantEnabled", path),
            serviceRepairEnabled = requireBool(map, "serviceRepairEnabled", path),
            quoteRequestsEnabled = requireBool(map, "quoteRequestsEnabled", path),
            productReviewsEnabled = requireBool(map, "productReviewsEnabled", path),
            wishlistEnabled = requireBool(map, "wishlistEnabled", path),
            promoBannerEnabled = requireBool(map, "promoBannerEnabled", path),
            maintenanceBannerEnabled = requireBool(map, "maintenanceBannerEnabled", path),
            maintenanceBannerText = requireString(map, "maintenanceBannerText", path)
        )
    }

    private fun toNormalizedThemeMap(theme: RemoteThemeConfig): Map<String, Any> = linkedMapOf(
        "primaryHex" to RemoteConfigValidator.normalizeHexColor(theme.primaryHex.trim()),
        "secondaryHex" to RemoteConfigValidator.normalizeHexColor(theme.secondaryHex.trim()),
        "backgroundHex" to RemoteConfigValidator.normalizeHexColor(theme.backgroundHex.trim()),
        "surfaceHex" to RemoteConfigValidator.normalizeHexColor(theme.surfaceHex.trim()),
        "textPrimaryHex" to RemoteConfigValidator.normalizeHexColor(theme.textPrimaryHex.trim()),
        "textSecondaryHex" to RemoteConfigValidator.normalizeHexColor(theme.textSecondaryHex.trim()),
        "accentHex" to RemoteConfigValidator.normalizeHexColor(theme.accentHex.trim())
    )

    private fun toExactThemeMap(theme: RemoteThemeConfig): Map<String, Any> = linkedMapOf(
        "primaryHex" to theme.primaryHex,
        "secondaryHex" to theme.secondaryHex,
        "backgroundHex" to theme.backgroundHex,
        "surfaceHex" to theme.surfaceHex,
        "textPrimaryHex" to theme.textPrimaryHex,
        "textSecondaryHex" to theme.textSecondaryHex,
        "accentHex" to theme.accentHex
    )

    private fun toNormalizedHeroMap(hero: RemoteHeroConfig): Map<String, Any> = linkedMapOf(
        "badgeText" to hero.badgeText.trim(),
        "headline" to hero.headline.trim(),
        "subtitle" to hero.subtitle.trim(),
        "primaryCtaLabel" to hero.primaryCtaLabel.trim(),
        "secondaryCtaLabel" to hero.secondaryCtaLabel.trim(),
        "supportTitle" to hero.supportTitle.trim(),
        "supportSubtitle" to hero.supportSubtitle.trim()
    )

    private fun toExactHeroMap(hero: RemoteHeroConfig): Map<String, Any> = linkedMapOf(
        "badgeText" to hero.badgeText,
        "headline" to hero.headline,
        "subtitle" to hero.subtitle,
        "primaryCtaLabel" to hero.primaryCtaLabel,
        "secondaryCtaLabel" to hero.secondaryCtaLabel,
        "supportTitle" to hero.supportTitle,
        "supportSubtitle" to hero.supportSubtitle
    )

    private fun toNormalizedPromoBannerMap(banner: RemotePromoBannerConfig): Map<String, Any> = linkedMapOf(
        "enabled" to banner.enabled,
        "eyebrow" to banner.eyebrow.trim(),
        "title" to banner.title.trim(),
        "subtitle" to banner.subtitle.trim(),
        "ctaLabel" to banner.ctaLabel.trim(),
        "actionRoute" to banner.actionRoute.wireValue,
        "imageUrl" to banner.imageUrl.trim(),
        "backgroundHex" to RemoteConfigValidator.normalizeHexColor(banner.backgroundHex.trim()),
        "textHex" to RemoteConfigValidator.normalizeHexColor(banner.textHex.trim())
    )

    private fun toExactPromoBannerMap(banner: RemotePromoBannerConfig): Map<String, Any> = linkedMapOf(
        "enabled" to banner.enabled,
        "eyebrow" to banner.eyebrow,
        "title" to banner.title,
        "subtitle" to banner.subtitle,
        "ctaLabel" to banner.ctaLabel,
        "actionRoute" to banner.actionRoute.wireValue,
        "imageUrl" to banner.imageUrl,
        "backgroundHex" to banner.backgroundHex,
        "textHex" to banner.textHex
    )

    private fun toNormalizedFeatureFlagsMap(flags: RemoteFeatureFlagsConfig): Map<String, Any> = linkedMapOf(
        "aiAssistantEnabled" to flags.aiAssistantEnabled,
        "serviceRepairEnabled" to flags.serviceRepairEnabled,
        "quoteRequestsEnabled" to flags.quoteRequestsEnabled,
        "productReviewsEnabled" to flags.productReviewsEnabled,
        "wishlistEnabled" to flags.wishlistEnabled,
        "promoBannerEnabled" to flags.promoBannerEnabled,
        "maintenanceBannerEnabled" to flags.maintenanceBannerEnabled,
        "maintenanceBannerText" to flags.maintenanceBannerText.trim()
    )

    private fun toExactFeatureFlagsMap(flags: RemoteFeatureFlagsConfig): Map<String, Any> = linkedMapOf(
        "aiAssistantEnabled" to flags.aiAssistantEnabled,
        "serviceRepairEnabled" to flags.serviceRepairEnabled,
        "quoteRequestsEnabled" to flags.quoteRequestsEnabled,
        "productReviewsEnabled" to flags.productReviewsEnabled,
        "wishlistEnabled" to flags.wishlistEnabled,
        "promoBannerEnabled" to flags.promoBannerEnabled,
        "maintenanceBannerEnabled" to flags.maintenanceBannerEnabled,
        "maintenanceBannerText" to flags.maintenanceBannerText
    )

    private fun checkExactKeys(
        map: Map<String, Any?>,
        required: Set<String>,
        allowed: Set<String>,
        path: String
    ) {
        val missing = required.firstOrNull { it !in map }
        if (missing != null) {
            throw MapperException("MISSING_FIELD", "$path is missing required field '$missing'.")
        }
        val unexpected = map.keys.firstOrNull { it !in allowed }
        if (unexpected != null) {
            throw MapperException("UNEXPECTED_FIELD", "$path contains unexpected field '$unexpected'.")
        }
    }

    private fun requireString(map: Map<String, Any?>, key: String, path: String): String =
        map[key] as? String ?: throw MapperException("TYPE_MISMATCH", "$path.$key must be a String.")

    private fun requireBool(map: Map<String, Any?>, key: String, path: String): Boolean =
        map[key] as? Boolean ?: throw MapperException("TYPE_MISMATCH", "$path.$key must be a Boolean.")

    private fun requireInt(map: Map<String, Any?>, key: String, path: String): Int {
        val raw = map[key] ?: throw MapperException("MISSING_FIELD", "$path.$key is required.")
        return extractExactInt(raw, "$path.$key")
    }

    private fun optionalStrictInt(map: Map<String, Any?>, key: String, path: String): Int? {
        if (key !in map) return null
        val raw = map[key]
            ?: throw MapperException("TYPE_MISMATCH", "$path.$key must be an integer (omit key when unused).")
        return extractExactInt(raw, "$path.$key")
    }

    private fun extractExactInt(raw: Any, fieldPath: String): Int {
        val longVal = when (raw) {
            is Int -> raw.toLong()
            is Long -> raw
            is Short -> raw.toLong()
            is Byte -> raw.toLong()
            is Number -> {
                val d = raw.toDouble()
                if (!d.isFinite() || d % 1.0 != 0.0) {
                    throw MapperException("TYPE_MISMATCH", "$fieldPath must be an exact integer.")
                }
                d.toLong()
            }
            else -> throw MapperException("TYPE_MISMATCH", "$fieldPath must be an integer.")
        }
        if (longVal !in Int.MIN_VALUE..Int.MAX_VALUE) {
            throw MapperException("TYPE_MISMATCH", "$fieldPath integer out of 32-bit range.")
        }
        return longVal.toInt()
    }

    private fun requireTimestampEpochMs(map: Map<String, Any?>, key: String, path: String): Long {
        val raw = map[key] ?: throw MapperException("MISSING_FIELD", "$path.$key timestamp is required.")
        return when (raw) {
            is Timestamp -> raw.toDate().time
            is Date -> raw.time
            is Long -> raw
            is Int -> raw.toLong()
            else -> throw MapperException("TYPE_MISMATCH", "$path.$key must be a Timestamp.")
        }
    }

    @Suppress("UNCHECKED_CAST")
    private fun requireMap(map: Map<String, Any?>, key: String, path: String): Map<String, Any?> {
        val raw = map[key] as? Map<*, *>
            ?: throw MapperException("TYPE_MISMATCH", "$path.$key must be a Map.")
        val result = LinkedHashMap<String, Any?>(raw.size)
        for ((k, v) in raw) {
            val strKey = k as? String
                ?: throw MapperException("TYPE_MISMATCH", "$path.$key contains non-string key.")
            result[strKey] = v
        }
        return result
    }
}
