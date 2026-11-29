package com.mbinfoware.app.data.remoteconfig

import android.content.Context
import android.content.SharedPreferences

/**
 * Minimal key-value persistence abstraction so local caching is 100% deterministic
 * and testable on the local JVM without Android framework stubs.
 */
interface KeyValueStore {
    fun getString(key: String): String?
    fun putString(key: String, value: String)
    fun remove(key: String)
}

class InMemoryKeyValueStore(
    initialEntries: Map<String, String> = emptyMap()
) : KeyValueStore {
    private val data = LinkedHashMap(initialEntries)

    @Synchronized
    override fun getString(key: String): String? = data[key]

    @Synchronized
    override fun putString(key: String, value: String) {
        data[key] = value
    }

    @Synchronized
    override fun remove(key: String) {
        data.remove(key)
    }

    @Synchronized
    fun snapshot(): Map<String, String> = LinkedHashMap(data)
}

class SharedPreferencesKeyValueStore(
    private val prefs: SharedPreferences
) : KeyValueStore {
    override fun getString(key: String): String? = prefs.getString(key, null)

    override fun putString(key: String, value: String) {
        prefs.edit().putString(key, value).apply()
    }

    override fun remove(key: String) {
        prefs.edit().remove(key).apply()
    }

    companion object {
        private const val PREFS_FILE_NAME = "mb_infoware_remote_config_cache"

        fun create(context: Context): SharedPreferencesKeyValueStore {
            val prefs = context.applicationContext.getSharedPreferences(PREFS_FILE_NAME, Context.MODE_PRIVATE)
            return SharedPreferencesKeyValueStore(prefs)
        }
    }
}

sealed class CacheLoadResult<out T> {
    data class Valid<T>(
        val value: T,
        val recoveredFromBackup: Boolean = false
    ) : CacheLoadResult<T>()

    data object Empty : CacheLoadResult<Nothing>()

    data class Corrupted(
        val code: String,
        val reason: String
    ) : CacheLoadResult<Nothing>()
}

sealed class CacheWriteResult {
    data object Saved : CacheWriteResult()
    data class RejectedInvalid(
        val code: String,
        val reason: String,
        val issues: List<ValidationIssue> = emptyList()
    ) : CacheWriteResult()
}

/**
 * Local JSON cache with SHA-256 integrity verification, dual-slot backup recovery,
 * and strict last-known-valid retention guarantees.
 *
 * Guarantees:
 * - An invalid, malformed, or unsupported-schema config NEVER overwrites a previously stored valid config.
 * - Whenever a new valid config is saved, the previous valid primary entry is promoted to the backup slot.
 * - If the primary slot becomes corrupted/tampered on disk, loading seamlessly falls back to the verified backup slot.
 * - Also implements [ClockSnapshotStore] so server clock calibration survives process restarts.
 */
class RemoteConfigCacheStore(
    private val store: KeyValueStore
) : ClockSnapshotStore {

    companion object {
        const val KEY_PUBLISHED_PRIMARY = "rc_published_primary_v1"
        const val KEY_PUBLISHED_BACKUP = "rc_published_backup_v1"
        const val KEY_CAMPAIGNS_PRIMARY = "rc_campaigns_primary_v1"
        const val KEY_CAMPAIGNS_BACKUP = "rc_campaigns_backup_v1"
        const val KEY_CLOCK_SNAPSHOT = "rc_clock_snapshot_v1"
    }

    /**
     * Validates [config] strictly before persisting. Invalid configs are rejected without touching cached data.
     */
    @Synchronized
    fun savePublishedConfig(config: PublishedStorefrontConfig): CacheWriteResult {
        val validation = RemoteConfigValidator.validatePublishedConfig(config)
        if (!validation.valid) {
            return CacheWriteResult.RejectedInvalid(
                code = validation.issues.first().code,
                reason = validation.issues.joinToString("; ") { "${it.field}: ${it.message}" },
                issues = validation.issues
            )
        }

        val payloadJson = RemoteConfigJsonCodec.encodePublishedConfig(config)
        // Defense-in-depth: confirm round-trip decode succeeds before promoting/replacing cache
        val roundTrip = RemoteConfigJsonCodec.decodePublishedConfig(payloadJson)
        if (roundTrip is JsonParseResult.Failure) {
            return CacheWriteResult.RejectedInvalid(roundTrip.code, roundTrip.message, roundTrip.issues)
        }

        val wrapped = RemoteConfigJsonCodec.wrapWithIntegrityEnvelope(payloadJson)
        val existingPrimary = store.getString(KEY_PUBLISHED_PRIMARY)
        if (existingPrimary != null && decodeEnvelopedPublished(existingPrimary) is JsonParseResult.Success) {
            store.putString(KEY_PUBLISHED_BACKUP, existingPrimary)
        }
        store.putString(KEY_PUBLISHED_PRIMARY, wrapped)
        return CacheWriteResult.Saved
    }

    /**
     * Strictly parses and validates raw JSON before saving. Malformed or invalid JSON
     * NEVER overwrites the existing last-known-valid configuration.
     */
    @Synchronized
    fun saveRawPublishedConfigJson(rawJson: String): CacheWriteResult {
        return when (val decoded = RemoteConfigJsonCodec.decodePublishedConfig(rawJson)) {
            is JsonParseResult.Success -> savePublishedConfig(decoded.value)
            is JsonParseResult.Failure -> CacheWriteResult.RejectedInvalid(
                code = decoded.code,
                reason = decoded.message,
                issues = decoded.issues
            )
        }
    }

    /**
     * Loads the last-known-valid published configuration.
     * Falls back to the verified backup slot if the primary slot was corrupted or tampered with.
     */
    @Synchronized
    fun loadPublishedConfig(): CacheLoadResult<PublishedStorefrontConfig> {
        val primaryRaw = store.getString(KEY_PUBLISHED_PRIMARY)
        val backupRaw = store.getString(KEY_PUBLISHED_BACKUP)

        if (primaryRaw == null && backupRaw == null) {
            return CacheLoadResult.Empty
        }

        var primaryFailure: JsonParseResult.Failure? = null
        if (primaryRaw != null) {
            when (val decoded = decodeEnvelopedPublished(primaryRaw)) {
                is JsonParseResult.Success -> return CacheLoadResult.Valid(decoded.value, recoveredFromBackup = false)
                is JsonParseResult.Failure -> primaryFailure = decoded
            }
        }

        if (backupRaw != null) {
            when (val backupDecoded = decodeEnvelopedPublished(backupRaw)) {
                is JsonParseResult.Success -> return CacheLoadResult.Valid(backupDecoded.value, recoveredFromBackup = true)
                is JsonParseResult.Failure -> {
                    val cause = primaryFailure ?: backupDecoded
                    return CacheLoadResult.Corrupted(cause.code, cause.message)
                }
            }
        }

        val cause = primaryFailure ?: JsonParseResult.Failure("CORRUPTED_CACHE", "Unable to read cached config.")
        return CacheLoadResult.Corrupted(cause.code, cause.message)
    }

    /**
     * Validates all campaigns strictly before persisting. If any campaign in [campaigns] is invalid,
     * the batch write is rejected so existing valid cached campaigns remain intact.
     */
    @Synchronized
    fun saveCampaigns(campaigns: List<StorefrontCampaign>): CacheWriteResult {
        for ((idx, campaign) in campaigns.withIndex()) {
            val validation = RemoteConfigValidator.validateCampaign(campaign)
            if (!validation.valid) {
                return CacheWriteResult.RejectedInvalid(
                    code = validation.issues.first().code,
                    reason = "Campaign[$idx] '${campaign.id}' invalid: ${validation.issues.first().message}",
                    issues = validation.issues
                )
            }
        }
        val payloadJson = RemoteConfigJsonCodec.encodeCampaigns(campaigns)
        val wrapped = RemoteConfigJsonCodec.wrapWithIntegrityEnvelope(payloadJson)
        val existingPrimary = store.getString(KEY_CAMPAIGNS_PRIMARY)
        if (existingPrimary != null && decodeEnvelopedCampaigns(existingPrimary) is JsonParseResult.Success) {
            store.putString(KEY_CAMPAIGNS_BACKUP, existingPrimary)
        }
        store.putString(KEY_CAMPAIGNS_PRIMARY, wrapped)
        return CacheWriteResult.Saved
    }

    /**
     * Loads cached scheduled campaigns with backup recovery on primary corruption.
     */
    @Synchronized
    fun loadCampaigns(): CacheLoadResult<List<StorefrontCampaign>> {
        val primaryRaw = store.getString(KEY_CAMPAIGNS_PRIMARY)
        val backupRaw = store.getString(KEY_CAMPAIGNS_BACKUP)

        if (primaryRaw == null && backupRaw == null) {
            return CacheLoadResult.Empty
        }

        var primaryFailure: JsonParseResult.Failure? = null
        if (primaryRaw != null) {
            when (val decoded = decodeEnvelopedCampaigns(primaryRaw)) {
                is JsonParseResult.Success -> return CacheLoadResult.Valid(decoded.value, recoveredFromBackup = false)
                is JsonParseResult.Failure -> primaryFailure = decoded
            }
        }

        if (backupRaw != null) {
            when (val backupDecoded = decodeEnvelopedCampaigns(backupRaw)) {
                is JsonParseResult.Success -> return CacheLoadResult.Valid(backupDecoded.value, recoveredFromBackup = true)
                is JsonParseResult.Failure -> {
                    val cause = primaryFailure ?: backupDecoded
                    return CacheLoadResult.Corrupted(cause.code, cause.message)
                }
            }
        }

        val cause = primaryFailure ?: JsonParseResult.Failure("CORRUPTED_CACHE", "Unable to read cached campaigns.")
        return CacheLoadResult.Corrupted(cause.code, cause.message)
    }

    @Synchronized
    override fun loadSnapshot(): ClockSyncSnapshot? {
        val raw = store.getString(KEY_CLOCK_SNAPSHOT) ?: return null
        val unwrapped = RemoteConfigJsonCodec.unwrapIntegrityEnvelope(raw)
        if (unwrapped !is JsonParseResult.Success) return null
        return when (val decoded = RemoteConfigJsonCodec.decodeClockSnapshot(unwrapped.value)) {
            is JsonParseResult.Success -> decoded.value
            is JsonParseResult.Failure -> null
        }
    }

    @Synchronized
    override fun saveSnapshot(snapshot: ClockSyncSnapshot) {
        val payload = RemoteConfigJsonCodec.encodeClockSnapshot(snapshot)
        val wrapped = RemoteConfigJsonCodec.wrapWithIntegrityEnvelope(payload)
        store.putString(KEY_CLOCK_SNAPSHOT, wrapped)
    }

    @Synchronized
    override fun clearSnapshot() {
        store.remove(KEY_CLOCK_SNAPSHOT)
    }

    private fun decodeEnvelopedPublished(rawEnvelope: String): JsonParseResult<PublishedStorefrontConfig> {
        return when (val unwrapped = RemoteConfigJsonCodec.unwrapIntegrityEnvelope(rawEnvelope)) {
            is JsonParseResult.Success -> RemoteConfigJsonCodec.decodePublishedConfig(unwrapped.value)
            is JsonParseResult.Failure -> unwrapped
        }
    }

    private fun decodeEnvelopedCampaigns(rawEnvelope: String): JsonParseResult<List<StorefrontCampaign>> {
        return when (val unwrapped = RemoteConfigJsonCodec.unwrapIntegrityEnvelope(rawEnvelope)) {
            is JsonParseResult.Success -> RemoteConfigJsonCodec.decodeCampaigns(unwrapped.value)
            is JsonParseResult.Failure -> unwrapped
        }
    }
}
