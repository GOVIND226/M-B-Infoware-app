package com.mbinfoware.app.data.remoteconfig

import java.security.MessageDigest

/**
 * Pure-Kotlin strict RFC-8259 JSON AST + parser/serializer + local checksum envelope codec.
 *
 * Avoids `org.json` Android stub limitations on pure JVM tests and enforces:
 * - Strict payload size bound ([RemoteConfigJsonCodec.MAX_JSON_PAYLOAD_CHARS])
 * - Strict syntax checking (no trailing tokens, no duplicate keys, bounded depth)
 * - Strict field allowlisting (rejects both missing required fields AND unexpected extra fields)
 * - Strict type validation (rejects wrong types, explicit nulls on absent-only fields, and fractional numbers for integer fields)
 * - Full [RemoteConfigValidator] verification before accepting any parsed model
 * - Unkeyed SHA-256 payload checksum verification for **accidental-corruption and partial-write detection**
 *   in local cache files (NOT cryptographic authenticity or tamper resistance against an adversary
 *   with local disk write access).
 */
sealed class JsonValue {
    data class Obj(val entries: Map<String, JsonValue>) : JsonValue()
    data class Arr(val items: List<JsonValue>) : JsonValue()
    data class Str(val value: String) : JsonValue()
    data class Num(val raw: String, val doubleValue: Double) : JsonValue() {
        fun asExactLongOrNull(): Long? {
            if (raw.contains('.') || raw.contains('e', ignoreCase = true)) return null
            return raw.toLongOrNull()
        }

        fun asExactIntOrNull(): Int? {
            val l = asExactLongOrNull() ?: return null
            return if (l in Int.MIN_VALUE..Int.MAX_VALUE) l.toInt() else null
        }
    }

    data class Bool(val value: Boolean) : JsonValue()
    data object Null : JsonValue()
}

sealed class JsonParseResult<out T> {
    data class Success<T>(val value: T) : JsonParseResult<T>()
    data class Failure(
        val code: String,
        val message: String,
        val issues: List<ValidationIssue> = emptyList()
    ) : JsonParseResult<Nothing>()
}

private class JsonFormatException(val code: String, message: String) : IllegalArgumentException(message)

object RemoteConfigJsonCodec {

    private const val MAX_NESTING_DEPTH = 32
    private const val ENVELOPE_FORMAT_VERSION = 1

    /** Hard ceiling on raw JSON input length (256 KiB of UTF-16 chars) to prevent memory exhaustion. */
    const val MAX_JSON_PAYLOAD_CHARS = 256 * 1024

    private val PUBLISHED_ALLOWED_KEYS = setOf(
        "schemaVersion", "version", "actionType", "rolledBackFromVersion",
        "changeSummary", "publishedByUid", "publishedByEmail",
        "theme", "hero", "promoBanner", "featureFlags", "homepageSections",
        "publishedAtEpochMs", "createdAtEpochMs", "updatedAtEpochMs"
    )

    private val PUBLISHED_REQUIRED_KEYS = setOf(
        "schemaVersion", "version", "actionType",
        "changeSummary", "publishedByUid", "publishedByEmail",
        "theme", "hero", "promoBanner", "featureFlags", "homepageSections",
        "publishedAtEpochMs", "createdAtEpochMs", "updatedAtEpochMs"
    )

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

    private val CAMPAIGN_ALLOWED_KEYS = setOf(
        "id", "name", "status", "priority", "startAtEpochMs", "endAtEpochMs",
        "bannerEnabled", "bannerEyebrow", "bannerTitle", "bannerSubtitle",
        "bannerCtaLabel", "bannerActionRoute", "bannerImageUrl",
        "bannerBackgroundHex", "bannerTextHex", "applyThemeOverride",
        "themeOverride", "updatedByUid", "createdAtEpochMs", "updatedAtEpochMs"
    )

    private val CAMPAIGN_REQUIRED_KEYS = setOf(
        "id", "name", "status", "priority", "startAtEpochMs", "endAtEpochMs",
        "bannerEnabled", "bannerEyebrow", "bannerTitle", "bannerSubtitle",
        "bannerCtaLabel", "bannerActionRoute", "bannerImageUrl",
        "bannerBackgroundHex", "bannerTextHex", "applyThemeOverride",
        "updatedByUid", "createdAtEpochMs", "updatedAtEpochMs"
    )

    private val CLOCK_SNAPSHOT_KEYS = setOf(
        "serverEpochAtSyncMs", "syncedAtElapsedMs", "roundTripMs",
        "bootCount", "highestKnownServerEpochMs"
    )

    private val ENVELOPE_KEYS = setOf("formatVersion", "sha256", "payload")

    // =========================================================================
    // Public API: Encoding & Decoding
    // =========================================================================

    fun encodePublishedConfig(config: PublishedStorefrontConfig): String =
        stringify(publishedToJson(config))

    fun decodePublishedConfig(json: String): JsonParseResult<PublishedStorefrontConfig> {
        if (json.length > MAX_JSON_PAYLOAD_CHARS) {
            return JsonParseResult.Failure(
                code = "PAYLOAD_TOO_LARGE",
                message = "JSON payload length (${json.length}) exceeds maximum allowed size ($MAX_JSON_PAYLOAD_CHARS)."
            )
        }
        val root = parseRawJson(json) ?: return JsonParseResult.Failure("MALFORMED_JSON", "Malformed JSON syntax.")
        return try {
            val obj = expectObj(root, "root")
            val parsed = parsePublishedObj(obj)
            val validation = RemoteConfigValidator.validatePublishedConfig(parsed)
            if (!validation.valid) {
                val primaryCode = validation.issues.firstOrNull()?.code ?: "VALIDATION_FAILED"
                JsonParseResult.Failure(
                    code = primaryCode,
                    message = validation.issues.joinToString("; ") { "${it.field}: ${it.message}" },
                    issues = validation.issues
                )
            } else {
                JsonParseResult.Success(parsed)
            }
        } catch (e: JsonFormatException) {
            JsonParseResult.Failure(e.code, e.message ?: "JSON decoding error")
        }
    }

    fun encodeCampaigns(campaigns: List<StorefrontCampaign>): String =
        stringify(JsonValue.Arr(campaigns.map { campaignToJson(it) }))

    fun decodeCampaigns(json: String): JsonParseResult<List<StorefrontCampaign>> {
        if (json.length > MAX_JSON_PAYLOAD_CHARS) {
            return JsonParseResult.Failure(
                code = "PAYLOAD_TOO_LARGE",
                message = "Campaign JSON payload length (${json.length}) exceeds maximum allowed size ($MAX_JSON_PAYLOAD_CHARS)."
            )
        }
        val root = parseRawJson(json) ?: return JsonParseResult.Failure("MALFORMED_JSON", "Malformed JSON syntax.")
        return try {
            val arr = expectArr(root, "campaigns")
            val parsedList = arr.items.mapIndexed { idx, item ->
                val obj = expectObj(item, "campaigns[$idx]")
                val campaign = parseCampaignObj(obj, "campaigns[$idx]")
                val validation = RemoteConfigValidator.validateCampaign(campaign)
                if (!validation.valid) {
                    throw JsonFormatException(
                        validation.issues.first().code,
                        "campaigns[$idx] invalid: ${validation.issues.first().message}"
                    )
                }
                campaign
            }
            JsonParseResult.Success(parsedList)
        } catch (e: JsonFormatException) {
            JsonParseResult.Failure(e.code, e.message ?: "Campaign JSON decoding error")
        }
    }

    fun encodeClockSnapshot(snapshot: ClockSyncSnapshot): String =
        stringify(
            JsonValue.Obj(
                linkedMapOf(
                    "serverEpochAtSyncMs" to JsonValue.Num(snapshot.serverEpochAtSyncMs.toString(), snapshot.serverEpochAtSyncMs.toDouble()),
                    "syncedAtElapsedMs" to JsonValue.Num(snapshot.syncedAtElapsedMs.toString(), snapshot.syncedAtElapsedMs.toDouble()),
                    "roundTripMs" to JsonValue.Num(snapshot.roundTripMs.toString(), snapshot.roundTripMs.toDouble()),
                    "bootCount" to JsonValue.Num(snapshot.bootCount.toString(), snapshot.bootCount.toDouble()),
                    "highestKnownServerEpochMs" to JsonValue.Num(snapshot.highestKnownServerEpochMs.toString(), snapshot.highestKnownServerEpochMs.toDouble())
                )
            )
        )

    fun decodeClockSnapshot(json: String): JsonParseResult<ClockSyncSnapshot> {
        if (json.length > MAX_JSON_PAYLOAD_CHARS) {
            return JsonParseResult.Failure(
                code = "PAYLOAD_TOO_LARGE",
                message = "Clock snapshot JSON exceeds maximum allowed size."
            )
        }
        val root = parseRawJson(json) ?: return JsonParseResult.Failure("MALFORMED_JSON", "Malformed clock snapshot JSON.")
        return try {
            val obj = expectObj(root, "clockSnapshot")
            checkExactKeys(obj, CLOCK_SNAPSHOT_KEYS, CLOCK_SNAPSHOT_KEYS, "clockSnapshot")
            val serverEpoch = requireLong(obj, "serverEpochAtSyncMs", "clockSnapshot")
            val syncedElapsed = requireLong(obj, "syncedAtElapsedMs", "clockSnapshot")
            val rtt = requireLong(obj, "roundTripMs", "clockSnapshot")
            val bootCount = requireInt(obj, "bootCount", "clockSnapshot")
            val highestFloor = requireLong(obj, "highestKnownServerEpochMs", "clockSnapshot")
            if (serverEpoch <= 0L || syncedElapsed < 0L || rtt < 0L || highestFloor <= 0L) {
                return JsonParseResult.Failure("INVALID_CLOCK_SNAPSHOT", "Clock snapshot values out of valid bounds.")
            }
            JsonParseResult.Success(
                ClockSyncSnapshot(
                    serverEpochAtSyncMs = serverEpoch,
                    syncedAtElapsedMs = syncedElapsed,
                    roundTripMs = rtt,
                    bootCount = bootCount,
                    highestKnownServerEpochMs = highestFloor
                )
            )
        } catch (e: JsonFormatException) {
            JsonParseResult.Failure(e.code, e.message ?: "Clock snapshot decoding error")
        }
    }

    /**
     * Wraps a canonical JSON payload inside a local checksum envelope with an unkeyed SHA-256 digest.
     *
     * Security note: An unkeyed SHA-256 digest detects **accidental storage corruption, bit-flips,
     * and truncated writes** only. It does NOT provide cryptographic authenticity or tamper resistance
     * against a local attacker who can overwrite both the payload and the digest on disk.
     */
    fun wrapWithIntegrityEnvelope(payloadJson: String): String {
        val checksum = sha256Hex(payloadJson)
        val envelope = JsonValue.Obj(
            linkedMapOf(
                "formatVersion" to JsonValue.Num(ENVELOPE_FORMAT_VERSION.toString(), ENVELOPE_FORMAT_VERSION.toDouble()),
                "sha256" to JsonValue.Str(checksum),
                "payload" to JsonValue.Str(payloadJson)
            )
        )
        return stringify(envelope)
    }

    /**
     * Verifies local checksum envelope syntax, formatVersion, and unkeyed SHA-256 digest before
     * returning the inner payload JSON. Protects against accidental corruption or partial writes.
     */
    fun unwrapIntegrityEnvelope(envelopeJson: String): JsonParseResult<String> {
        // Allow small overhead for envelope wrapper + JSON string escaping over MAX_JSON_PAYLOAD_CHARS
        val maxEnvelopeChars = MAX_JSON_PAYLOAD_CHARS * 2 + 1024
        if (envelopeJson.length > maxEnvelopeChars) {
            return JsonParseResult.Failure(
                code = "PAYLOAD_TOO_LARGE",
                message = "Cache envelope exceeds maximum allowed size."
            )
        }
        val root = parseRawJson(envelopeJson, maxChars = maxEnvelopeChars)
            ?: return JsonParseResult.Failure("MALFORMED_ENVELOPE", "Cache envelope JSON is malformed.")
        return try {
            val obj = expectObj(root, "envelope")
            checkExactKeys(obj, ENVELOPE_KEYS, ENVELOPE_KEYS, "envelope")
            val fmt = requireInt(obj, "formatVersion", "envelope")
            if (fmt != ENVELOPE_FORMAT_VERSION) {
                return JsonParseResult.Failure("UNSUPPORTED_CACHE_FORMAT", "Unsupported cache formatVersion $fmt.")
            }
            val expectedHash = requireString(obj, "sha256", "envelope")
            val payload = requireString(obj, "payload", "envelope")
            if (payload.length > MAX_JSON_PAYLOAD_CHARS) {
                return JsonParseResult.Failure("PAYLOAD_TOO_LARGE", "Envelope inner payload exceeds maximum allowed size.")
            }
            val actualHash = sha256Hex(payload)
            if (!expectedHash.equals(actualHash, ignoreCase = true)) {
                return JsonParseResult.Failure("CHECKSUM_MISMATCH", "Cached payload failed SHA-256 corruption check.")
            }
            JsonParseResult.Success(payload)
        } catch (e: JsonFormatException) {
            JsonParseResult.Failure(e.code, e.message ?: "Envelope decoding error")
        }
    }

    internal fun sha256Hex(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
        val sb = StringBuilder(digest.size * 2)
        for (b in digest) {
            sb.append(String.format("%02x", b))
        }
        return sb.toString()
    }

    // =========================================================================
    // Model <-> JsonValue Converters
    // =========================================================================

    private fun publishedToJson(config: PublishedStorefrontConfig): JsonValue.Obj {
        val map = linkedMapOf<String, JsonValue>(
            "schemaVersion" to intNum(config.core.schemaVersion),
            "version" to intNum(config.version),
            "actionType" to JsonValue.Str(config.actionType.wireValue),
            "changeSummary" to JsonValue.Str(config.changeSummary),
            "publishedByUid" to JsonValue.Str(config.publishedByUid),
            "publishedByEmail" to JsonValue.Str(config.publishedByEmail),
            "theme" to themeToJson(config.core.theme),
            "hero" to heroToJson(config.core.hero),
            "promoBanner" to promoBannerToJson(config.core.promoBanner),
            "featureFlags" to featureFlagsToJson(config.core.featureFlags),
            "homepageSections" to JsonValue.Arr(config.core.homepageSections.map { JsonValue.Str(it.wireValue) }),
            "publishedAtEpochMs" to longNum(config.publishedAtEpochMs),
            "createdAtEpochMs" to longNum(config.createdAtEpochMs),
            "updatedAtEpochMs" to longNum(config.updatedAtEpochMs)
        )
        config.rolledBackFromVersion?.let { map["rolledBackFromVersion"] = intNum(it) }
        return JsonValue.Obj(map)
    }

    private fun parsePublishedObj(obj: JsonValue.Obj): PublishedStorefrontConfig {
        checkExactKeys(obj, PUBLISHED_REQUIRED_KEYS, PUBLISHED_ALLOWED_KEYS, "published")
        val schemaVersion = requireInt(obj, "schemaVersion", "published")
        if (schemaVersion != RemoteConfigConstants.SUPPORTED_SCHEMA_VERSION) {
            throw JsonFormatException(
                "UNSUPPORTED_SCHEMA",
                "Unsupported schemaVersion $schemaVersion; expected ${RemoteConfigConstants.SUPPORTED_SCHEMA_VERSION}."
            )
        }
        val version = requireInt(obj, "version", "published")
        val actionRaw = requireString(obj, "actionType", "published")
        val actionType = ConfigPublishAction.fromWireValueOrNull(actionRaw)
            ?: throw JsonFormatException("INVALID_ENUM", "Unknown actionType '$actionRaw'.")

        val rolledBackFrom = optionalStrictInt(obj, "rolledBackFromVersion", "published")
        val changeSummary = requireString(obj, "changeSummary", "published")
        val publishedByUid = requireString(obj, "publishedByUid", "published")
        val publishedByEmail = requireString(obj, "publishedByEmail", "published")

        val theme = parseThemeObj(expectObj(obj.entries["theme"], "published.theme"), "published.theme")
        val hero = parseHeroObj(expectObj(obj.entries["hero"], "published.hero"))
        val promoBanner = parsePromoBannerObj(expectObj(obj.entries["promoBanner"], "published.promoBanner"))
        val featureFlags = parseFeatureFlagsObj(expectObj(obj.entries["featureFlags"], "published.featureFlags"))
        val sectionsArr = expectArr(obj.entries["homepageSections"], "published.homepageSections")
        val sections = sectionsArr.items.mapIndexed { idx, item ->
            val str = (item as? JsonValue.Str)?.value
                ?: throw JsonFormatException("TYPE_MISMATCH", "homepageSections[$idx] must be a string.")
            HomepageSectionKey.fromWireValueOrNull(str)
                ?: throw JsonFormatException("INVALID_SECTION", "Unknown homepage section '$str'.")
        }

        val publishedAt = requireLong(obj, "publishedAtEpochMs", "published")
        val createdAt = requireLong(obj, "createdAtEpochMs", "published")
        val updatedAt = requireLong(obj, "updatedAtEpochMs", "published")

        return PublishedStorefrontConfig(
            core = CoreStorefrontConfig(
                schemaVersion = schemaVersion,
                theme = theme,
                hero = hero,
                promoBanner = promoBanner,
                featureFlags = featureFlags,
                homepageSections = sections
            ),
            version = version,
            actionType = actionType,
            rolledBackFromVersion = rolledBackFrom,
            changeSummary = changeSummary,
            publishedByUid = publishedByUid,
            publishedByEmail = publishedByEmail,
            publishedAtEpochMs = publishedAt,
            createdAtEpochMs = createdAt,
            updatedAtEpochMs = updatedAt
        )
    }

    private fun campaignToJson(campaign: StorefrontCampaign): JsonValue.Obj {
        val map = linkedMapOf<String, JsonValue>(
            "id" to JsonValue.Str(campaign.id),
            "name" to JsonValue.Str(campaign.name),
            "status" to JsonValue.Str(campaign.status.wireValue),
            "priority" to intNum(campaign.priority),
            "startAtEpochMs" to longNum(campaign.startAtEpochMs),
            "endAtEpochMs" to longNum(campaign.endAtEpochMs),
            "bannerEnabled" to JsonValue.Bool(campaign.bannerEnabled),
            "bannerEyebrow" to JsonValue.Str(campaign.bannerEyebrow),
            "bannerTitle" to JsonValue.Str(campaign.bannerTitle),
            "bannerSubtitle" to JsonValue.Str(campaign.bannerSubtitle),
            "bannerCtaLabel" to JsonValue.Str(campaign.bannerCtaLabel),
            "bannerActionRoute" to JsonValue.Str(campaign.bannerActionRoute.wireValue),
            "bannerImageUrl" to JsonValue.Str(campaign.bannerImageUrl),
            "bannerBackgroundHex" to JsonValue.Str(campaign.bannerBackgroundHex),
            "bannerTextHex" to JsonValue.Str(campaign.bannerTextHex),
            "applyThemeOverride" to JsonValue.Bool(campaign.applyThemeOverride),
            "updatedByUid" to JsonValue.Str(campaign.updatedByUid),
            "createdAtEpochMs" to longNum(campaign.createdAtEpochMs),
            "updatedAtEpochMs" to longNum(campaign.updatedAtEpochMs)
        )
        campaign.themeOverride?.let { map["themeOverride"] = themeToJson(it) }
        return JsonValue.Obj(map)
    }

    private fun parseCampaignObj(obj: JsonValue.Obj, path: String): StorefrontCampaign {
        checkExactKeys(obj, CAMPAIGN_REQUIRED_KEYS, CAMPAIGN_ALLOWED_KEYS, path)
        val statusRaw = requireString(obj, "status", path)
        val status = CampaignStatus.fromWireValueOrNull(statusRaw)
            ?: throw JsonFormatException("INVALID_ENUM", "$path.status unknown value '$statusRaw'.")
        val routeRaw = requireString(obj, "bannerActionRoute", path)
        val route = BannerActionRoute.fromWireValueOrNull(routeRaw)
            ?: throw JsonFormatException("INVALID_ENUM", "$path.bannerActionRoute unknown value '$routeRaw'.")
        val themeOverride = if ("themeOverride" in obj.entries) {
            when (val themeOverrideVal = obj.entries["themeOverride"]) {
                is JsonValue.Obj -> parseThemeObj(themeOverrideVal, "$path.themeOverride")
                else -> throw JsonFormatException("TYPE_MISMATCH", "$path.themeOverride must be an object (omit field when unused).")
            }
        } else {
            null
        }

        return StorefrontCampaign(
            id = requireString(obj, "id", path),
            name = requireString(obj, "name", path),
            status = status,
            priority = requireInt(obj, "priority", path),
            startAtEpochMs = requireLong(obj, "startAtEpochMs", path),
            endAtEpochMs = requireLong(obj, "endAtEpochMs", path),
            bannerEnabled = requireBool(obj, "bannerEnabled", path),
            bannerEyebrow = requireString(obj, "bannerEyebrow", path),
            bannerTitle = requireString(obj, "bannerTitle", path),
            bannerSubtitle = requireString(obj, "bannerSubtitle", path),
            bannerCtaLabel = requireString(obj, "bannerCtaLabel", path),
            bannerActionRoute = route,
            bannerImageUrl = requireString(obj, "bannerImageUrl", path),
            bannerBackgroundHex = requireString(obj, "bannerBackgroundHex", path),
            bannerTextHex = requireString(obj, "bannerTextHex", path),
            applyThemeOverride = requireBool(obj, "applyThemeOverride", path),
            themeOverride = themeOverride,
            updatedByUid = requireString(obj, "updatedByUid", path),
            createdAtEpochMs = requireLong(obj, "createdAtEpochMs", path),
            updatedAtEpochMs = requireLong(obj, "updatedAtEpochMs", path)
        )
    }

    private fun themeToJson(theme: RemoteThemeConfig) = JsonValue.Obj(
        linkedMapOf(
            "primaryHex" to JsonValue.Str(theme.primaryHex),
            "secondaryHex" to JsonValue.Str(theme.secondaryHex),
            "backgroundHex" to JsonValue.Str(theme.backgroundHex),
            "surfaceHex" to JsonValue.Str(theme.surfaceHex),
            "textPrimaryHex" to JsonValue.Str(theme.textPrimaryHex),
            "textSecondaryHex" to JsonValue.Str(theme.textSecondaryHex),
            "accentHex" to JsonValue.Str(theme.accentHex)
        )
    )

    private fun parseThemeObj(obj: JsonValue.Obj, path: String): RemoteThemeConfig {
        checkExactKeys(obj, THEME_KEYS, THEME_KEYS, path)
        return RemoteThemeConfig(
            primaryHex = requireString(obj, "primaryHex", path),
            secondaryHex = requireString(obj, "secondaryHex", path),
            backgroundHex = requireString(obj, "backgroundHex", path),
            surfaceHex = requireString(obj, "surfaceHex", path),
            textPrimaryHex = requireString(obj, "textPrimaryHex", path),
            textSecondaryHex = requireString(obj, "textSecondaryHex", path),
            accentHex = requireString(obj, "accentHex", path)
        )
    }

    private fun heroToJson(hero: RemoteHeroConfig) = JsonValue.Obj(
        linkedMapOf(
            "badgeText" to JsonValue.Str(hero.badgeText),
            "headline" to JsonValue.Str(hero.headline),
            "subtitle" to JsonValue.Str(hero.subtitle),
            "primaryCtaLabel" to JsonValue.Str(hero.primaryCtaLabel),
            "secondaryCtaLabel" to JsonValue.Str(hero.secondaryCtaLabel),
            "supportTitle" to JsonValue.Str(hero.supportTitle),
            "supportSubtitle" to JsonValue.Str(hero.supportSubtitle)
        )
    )

    private fun parseHeroObj(obj: JsonValue.Obj): RemoteHeroConfig {
        checkExactKeys(obj, HERO_KEYS, HERO_KEYS, "hero")
        return RemoteHeroConfig(
            badgeText = requireString(obj, "badgeText", "hero"),
            headline = requireString(obj, "headline", "hero"),
            subtitle = requireString(obj, "subtitle", "hero"),
            primaryCtaLabel = requireString(obj, "primaryCtaLabel", "hero"),
            secondaryCtaLabel = requireString(obj, "secondaryCtaLabel", "hero"),
            supportTitle = requireString(obj, "supportTitle", "hero"),
            supportSubtitle = requireString(obj, "supportSubtitle", "hero")
        )
    }

    private fun promoBannerToJson(banner: RemotePromoBannerConfig) = JsonValue.Obj(
        linkedMapOf(
            "enabled" to JsonValue.Bool(banner.enabled),
            "eyebrow" to JsonValue.Str(banner.eyebrow),
            "title" to JsonValue.Str(banner.title),
            "subtitle" to JsonValue.Str(banner.subtitle),
            "ctaLabel" to JsonValue.Str(banner.ctaLabel),
            "actionRoute" to JsonValue.Str(banner.actionRoute.wireValue),
            "imageUrl" to JsonValue.Str(banner.imageUrl),
            "backgroundHex" to JsonValue.Str(banner.backgroundHex),
            "textHex" to JsonValue.Str(banner.textHex)
        )
    )

    private fun parsePromoBannerObj(obj: JsonValue.Obj): RemotePromoBannerConfig {
        checkExactKeys(obj, PROMO_BANNER_KEYS, PROMO_BANNER_KEYS, "promoBanner")
        val routeRaw = requireString(obj, "actionRoute", "promoBanner")
        val route = BannerActionRoute.fromWireValueOrNull(routeRaw)
            ?: throw JsonFormatException("INVALID_ENUM", "promoBanner.actionRoute unknown value '$routeRaw'.")
        return RemotePromoBannerConfig(
            enabled = requireBool(obj, "enabled", "promoBanner"),
            eyebrow = requireString(obj, "eyebrow", "promoBanner"),
            title = requireString(obj, "title", "promoBanner"),
            subtitle = requireString(obj, "subtitle", "promoBanner"),
            ctaLabel = requireString(obj, "ctaLabel", "promoBanner"),
            actionRoute = route,
            imageUrl = requireString(obj, "imageUrl", "promoBanner"),
            backgroundHex = requireString(obj, "backgroundHex", "promoBanner"),
            textHex = requireString(obj, "textHex", "promoBanner")
        )
    }

    private fun featureFlagsToJson(flags: RemoteFeatureFlagsConfig) = JsonValue.Obj(
        linkedMapOf(
            "aiAssistantEnabled" to JsonValue.Bool(flags.aiAssistantEnabled),
            "serviceRepairEnabled" to JsonValue.Bool(flags.serviceRepairEnabled),
            "quoteRequestsEnabled" to JsonValue.Bool(flags.quoteRequestsEnabled),
            "productReviewsEnabled" to JsonValue.Bool(flags.productReviewsEnabled),
            "wishlistEnabled" to JsonValue.Bool(flags.wishlistEnabled),
            "promoBannerEnabled" to JsonValue.Bool(flags.promoBannerEnabled),
            "maintenanceBannerEnabled" to JsonValue.Bool(flags.maintenanceBannerEnabled),
            "maintenanceBannerText" to JsonValue.Str(flags.maintenanceBannerText)
        )
    )

    private fun parseFeatureFlagsObj(obj: JsonValue.Obj): RemoteFeatureFlagsConfig {
        checkExactKeys(obj, FEATURE_FLAGS_KEYS, FEATURE_FLAGS_KEYS, "featureFlags")
        return RemoteFeatureFlagsConfig(
            aiAssistantEnabled = requireBool(obj, "aiAssistantEnabled", "featureFlags"),
            serviceRepairEnabled = requireBool(obj, "serviceRepairEnabled", "featureFlags"),
            quoteRequestsEnabled = requireBool(obj, "quoteRequestsEnabled", "featureFlags"),
            productReviewsEnabled = requireBool(obj, "productReviewsEnabled", "featureFlags"),
            wishlistEnabled = requireBool(obj, "wishlistEnabled", "featureFlags"),
            promoBannerEnabled = requireBool(obj, "promoBannerEnabled", "featureFlags"),
            maintenanceBannerEnabled = requireBool(obj, "maintenanceBannerEnabled", "featureFlags"),
            maintenanceBannerText = requireString(obj, "maintenanceBannerText", "featureFlags")
        )
    }

    // =========================================================================
    // Strict Field Validation Helpers
    // =========================================================================

    private fun checkExactKeys(
        obj: JsonValue.Obj,
        required: Set<String>,
        allowed: Set<String>,
        path: String
    ) {
        val missing = required.firstOrNull { it !in obj.entries }
        if (missing != null) {
            throw JsonFormatException("MISSING_FIELD", "$path is missing required field '$missing'.")
        }
        val unexpected = obj.entries.keys.firstOrNull { it !in allowed }
        if (unexpected != null) {
            throw JsonFormatException("UNEXPECTED_FIELD", "$path contains unexpected field '$unexpected'.")
        }
    }

    private fun expectObj(v: JsonValue?, path: String): JsonValue.Obj =
        v as? JsonValue.Obj ?: throw JsonFormatException("TYPE_MISMATCH", "$path must be a JSON object.")

    private fun expectArr(v: JsonValue?, path: String): JsonValue.Arr =
        v as? JsonValue.Arr ?: throw JsonFormatException("TYPE_MISMATCH", "$path must be a JSON array.")

    private fun requireString(obj: JsonValue.Obj, key: String, path: String): String {
        val v = obj.entries[key] ?: throw JsonFormatException("MISSING_FIELD", "$path.$key is required.")
        return (v as? JsonValue.Str)?.value ?: throw JsonFormatException("TYPE_MISMATCH", "$path.$key must be a string.")
    }

    private fun requireBool(obj: JsonValue.Obj, key: String, path: String): Boolean {
        val v = obj.entries[key] ?: throw JsonFormatException("MISSING_FIELD", "$path.$key is required.")
        return (v as? JsonValue.Bool)?.value ?: throw JsonFormatException("TYPE_MISMATCH", "$path.$key must be a boolean.")
    }

    private fun requireInt(obj: JsonValue.Obj, key: String, path: String): Int {
        val v = obj.entries[key] ?: throw JsonFormatException("MISSING_FIELD", "$path.$key is required.")
        val num = v as? JsonValue.Num ?: throw JsonFormatException("TYPE_MISMATCH", "$path.$key must be an integer.")
        return num.asExactIntOrNull() ?: throw JsonFormatException("TYPE_MISMATCH", "$path.$key must be an exact 32-bit integer.")
    }

    private fun optionalStrictInt(obj: JsonValue.Obj, key: String, path: String): Int? {
        if (key !in obj.entries) return null
        val v = obj.entries[key]
        val num = v as? JsonValue.Num
            ?: throw JsonFormatException("TYPE_MISMATCH", "$path.$key must be an integer (omit field when unused).")
        return num.asExactIntOrNull()
            ?: throw JsonFormatException("TYPE_MISMATCH", "$path.$key must be an exact 32-bit integer.")
    }

    private fun requireLong(obj: JsonValue.Obj, key: String, path: String): Long {
        val v = obj.entries[key] ?: throw JsonFormatException("MISSING_FIELD", "$path.$key is required.")
        val num = v as? JsonValue.Num ?: throw JsonFormatException("TYPE_MISMATCH", "$path.$key must be an integer.")
        return num.asExactLongOrNull() ?: throw JsonFormatException("TYPE_MISMATCH", "$path.$key must be an exact 64-bit integer.")
    }

    private fun intNum(v: Int) = JsonValue.Num(v.toString(), v.toDouble())
    private fun longNum(v: Long) = JsonValue.Num(v.toString(), v.toDouble())

    // =========================================================================
    // Pure-Kotlin RFC-8259 JSON Parser & Serializer
    // =========================================================================

    internal fun parseRawJson(input: String, maxChars: Int = MAX_JSON_PAYLOAD_CHARS): JsonValue? {
        if (input.length > maxChars) return null
        val parser = StrictJsonParser(input)
        return try {
            val value = parser.parseValue(0)
            parser.skipWhitespace()
            if (!parser.isAtEnd()) return null
            value
        } catch (_: Exception) {
            null
        }
    }

    internal fun stringify(value: JsonValue): String {
        val sb = StringBuilder()
        writeJson(value, sb)
        return sb.toString()
    }

    private fun writeJson(value: JsonValue, sb: StringBuilder) {
        when (value) {
            is JsonValue.Null -> sb.append("null")
            is JsonValue.Bool -> sb.append(if (value.value) "true" else "false")
            is JsonValue.Num -> sb.append(value.raw)
            is JsonValue.Str -> writeEscapedString(value.value, sb)
            is JsonValue.Arr -> {
                sb.append('[')
                value.items.forEachIndexed { idx, item ->
                    if (idx > 0) sb.append(',')
                    writeJson(item, sb)
                }
                sb.append(']')
            }
            is JsonValue.Obj -> {
                sb.append('{')
                var first = true
                for ((k, v) in value.entries) {
                    if (!first) sb.append(',')
                    first = false
                    writeEscapedString(k, sb)
                    sb.append(':')
                    writeJson(v, sb)
                }
                sb.append('}')
            }
        }
    }

    private fun writeEscapedString(s: String, sb: StringBuilder) {
        sb.append('"')
        for (ch in s) {
            when (ch) {
                '"' -> sb.append("\\\"")
                '\\' -> sb.append("\\\\")
                '\b' -> sb.append("\\b")
                '\u000C' -> sb.append("\\f")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                '\t' -> sb.append("\\t")
                else -> if (ch.code < 0x20) {
                    sb.append(String.format("\\u%04x", ch.code))
                } else {
                    sb.append(ch)
                }
            }
        }
        sb.append('"')
    }

    private class StrictJsonParser(private val src: String) {
        private var pos = 0

        fun isAtEnd(): Boolean = pos >= src.length

        fun skipWhitespace() {
            while (pos < src.length) {
                when (src[pos]) {
                    ' ', '\t', '\r', '\n' -> pos++
                    else -> return
                }
            }
        }

        fun parseValue(depth: Int): JsonValue {
            if (depth > MAX_NESTING_DEPTH) error("Exceeded max JSON nesting depth.")
            skipWhitespace()
            if (isAtEnd()) error("Unexpected end of JSON input.")
            return when (src[pos]) {
                '{' -> parseObject(depth + 1)
                '[' -> parseArray(depth + 1)
                '"' -> JsonValue.Str(parseString())
                't' -> parseLiteral("true", JsonValue.Bool(true))
                'f' -> parseLiteral("false", JsonValue.Bool(false))
                'n' -> parseLiteral("null", JsonValue.Null)
                '-', in '0'..'9' -> parseNumber()
                else -> error("Unexpected character '${src[pos]}' at index $pos.")
            }
        }

        private fun parseObject(depth: Int): JsonValue.Obj {
            pos++ // '{'
            skipWhitespace()
            val map = linkedMapOf<String, JsonValue>()
            if (!isAtEnd() && src[pos] == '}') {
                pos++
                return JsonValue.Obj(map)
            }
            while (true) {
                skipWhitespace()
                if (isAtEnd() || src[pos] != '"') error("Expected string key at $pos.")
                val key = parseString()
                if (key in map) error("Duplicate JSON key '$key'.")
                skipWhitespace()
                if (isAtEnd() || src[pos] != ':') error("Expected ':' after key at $pos.")
                pos++
                map[key] = parseValue(depth)
                skipWhitespace()
                if (isAtEnd()) error("Unterminated object.")
                when (src[pos]) {
                    ',' -> pos++
                    '}' -> {
                        pos++
                        return JsonValue.Obj(map)
                    }
                    else -> error("Expected ',' or '}' at $pos.")
                }
            }
        }

        private fun parseArray(depth: Int): JsonValue.Arr {
            pos++ // '['
            skipWhitespace()
            val list = mutableListOf<JsonValue>()
            if (!isAtEnd() && src[pos] == ']') {
                pos++
                return JsonValue.Arr(list)
            }
            while (true) {
                list.add(parseValue(depth))
                skipWhitespace()
                if (isAtEnd()) error("Unterminated array.")
                when (src[pos]) {
                    ',' -> pos++
                    ']' -> {
                        pos++
                        return JsonValue.Arr(list)
                    }
                    else -> error("Expected ',' or ']' at $pos.")
                }
            }
        }

        private fun parseString(): String {
            pos++ // '"'
            val sb = StringBuilder()
            while (pos < src.length) {
                val ch = src[pos++]
                when {
                    ch == '"' -> return sb.toString()
                    ch == '\\' -> {
                        if (pos >= src.length) error("Unterminated escape sequence.")
                        val esc = src[pos++]
                        when (esc) {
                            '"' -> sb.append('"')
                            '\\' -> sb.append('\\')
                            '/' -> sb.append('/')
                            'b' -> sb.append('\b')
                            'f' -> sb.append('\u000C')
                            'n' -> sb.append('\n')
                            'r' -> sb.append('\r')
                            't' -> sb.append('\t')
                            'u' -> {
                                if (pos + 4 > src.length) error("Incomplete unicode escape.")
                                val hex = src.substring(pos, pos + 4)
                                val codePoint = hex.toIntOrNull(16) ?: error("Invalid unicode escape '\\u$hex'.")
                                sb.append(codePoint.toChar())
                                pos += 4
                            }
                            else -> error("Invalid escape '\\$esc'.")
                        }
                    }
                    ch.code < 0x20 -> error("Unescaped control character in string.")
                    else -> sb.append(ch)
                }
            }
            error("Unterminated string literal.")
        }

        private fun parseLiteral(expected: String, result: JsonValue): JsonValue {
            if (!src.startsWith(expected, pos)) error("Invalid literal at $pos.")
            pos += expected.length
            return result
        }

        private fun parseNumber(): JsonValue.Num {
            val start = pos
            if (src[pos] == '-') pos++
            if (isAtEnd()) error("Invalid number.")
            if (src[pos] == '0') {
                pos++
            } else if (src[pos] in '1'..'9') {
                while (!isAtEnd() && src[pos] in '0'..'9') pos++
            } else {
                error("Invalid number start.")
            }
            if (!isAtEnd() && src[pos] == '.') {
                pos++
                if (isAtEnd() || src[pos] !in '0'..'9') error("Invalid fraction.")
                while (!isAtEnd() && src[pos] in '0'..'9') pos++
            }
            if (!isAtEnd() && (src[pos] == 'e' || src[pos] == 'E')) {
                pos++
                if (!isAtEnd() && (src[pos] == '+' || src[pos] == '-')) pos++
                if (isAtEnd() || src[pos] !in '0'..'9') error("Invalid exponent.")
                while (!isAtEnd() && src[pos] in '0'..'9') pos++
            }
            val raw = src.substring(start, pos)
            val d = raw.toDoubleOrNull() ?: error("Invalid numeric value '$raw'.")
            if (!d.isFinite()) error("Non-finite numeric value '$raw'.")
            return JsonValue.Num(raw, d)
        }
    }
}
