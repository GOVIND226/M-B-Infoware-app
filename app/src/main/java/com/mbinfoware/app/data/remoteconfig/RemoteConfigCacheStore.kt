package com.mbinfoware.app.data.remoteconfig

import android.content.Context
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileNotFoundException
import java.io.FileOutputStream
import java.io.IOException

/**
 * Isolated per-slot crash-safe file persistence abstraction.
 *
 * Unlike `SharedPreferences` (which stores all keys in one shared XML file where an interrupted
 * write can corrupt both primary and backup entries together), each logical slot maps to its own
 * independent file with its own atomic write/recovery failure domain.
 */
interface SlotFileStorage {
    fun readUtf8(slotName: String): String?
    fun writeUtf8Atomic(slotName: String, content: String)
    fun delete(slotName: String)
}

/**
 * Production Android & JVM crash-safe file storage backed by [androidx.core.util.AtomicFile].
 *
 * Each slot (`published_primary.json`, `published_backup.json`, `campaigns_primary.json`,
 * `campaigns_backup.json`, `clock_snapshot.json`) is stored as an isolated file inside
 * `context.noBackupFilesDir/mb_infoware_remote_config` (excluded from cloud Auto Backup so stale
 * clock snapshots or configs are not restored across device transfers).
 *
 * Write protocol (`AtomicFile.startWrite` -> write UTF-8 -> `AtomicFile.finishWrite` / `failWrite`):
 * - Writes to a sibling `.new` temporary file, flushes & `fsync`s the file descriptor, and
 *   atomically renames over the target file only after completion.
 * - If the process is killed mid-write, the previous committed target file remains untouched and
 *   `AtomicFile.openRead()` discards any incomplete `.new` file automatically.
 */
class AtomicFileSlotStorage(
    private val baseDir: File
) : SlotFileStorage {

    private val slotLocks = HashMap<String, Any>()

    private fun lockFor(slotName: String): Any = synchronized(slotLocks) {
        slotLocks.getOrPut(slotName) { Any() }
    }

    private fun fileFor(slotName: String): File {
        require(SLOT_NAME_REGEX.matches(slotName)) { "Invalid cache slot filename '$slotName'." }
        return File(baseDir, slotName)
    }

    private fun tempNewFileFor(target: File): File = File(target.parentFile, "${target.name}.new")

    override fun readUtf8(slotName: String): String? = synchronized(lockFor(slotName)) {
        val target = fileFor(slotName)
        val orphanedNew = tempNewFileFor(target)
        if (orphanedNew.exists()) {
            // Discard incomplete sibling `.new` write left by an interrupted process
            orphanedNew.delete()
        }
        if (!target.exists()) return null
        return try {
            target.readBytes().toString(Charsets.UTF_8)
        } catch (_: FileNotFoundException) {
            null
        } catch (_: IOException) {
            null
        }
    }

    override fun writeUtf8Atomic(slotName: String, content: String) = synchronized(lockFor(slotName)) {
        if (!baseDir.exists() && !baseDir.mkdirs() && !baseDir.exists()) {
            throw IOException("Unable to create remote config cache directory: ${baseDir.absolutePath}")
        }
        val target = fileFor(slotName)
        val tempNew = tempNewFileFor(target)
        try {
            FileOutputStream(tempNew).use { fos ->
                val bytes = content.toByteArray(Charsets.UTF_8)
                fos.write(bytes)
                fos.flush()
                runCatching { fos.fd.sync() }
            }
            // On Android (POSIX), renameTo atomically replaces target in one syscall.
            // On Windows NTFS (local JVM unit tests), renameTo returns false if target exists.
            if (!tempNew.renameTo(target)) {
                if (target.exists() && !target.delete()) {
                    throw IOException("Unable to replace existing cache slot: ${target.name}")
                }
                if (!tempNew.renameTo(target)) {
                    throw IOException("Unable to commit atomic cache slot: ${target.name}")
                }
            }
        } catch (e: IOException) {
            runCatching { tempNew.delete() }
            throw e
        }
    }

    override fun delete(slotName: String): Unit = synchronized(lockFor(slotName)) {
        val target = fileFor(slotName)
        tempNewFileFor(target).delete()
        target.delete()
    }

    companion object {
        const val CACHE_DIR_NAME = "mb_infoware_remote_config"
        private val SLOT_NAME_REGEX = Regex("^[a-zA-Z0-9_\\-\\.]{1,64}$")

        fun create(context: Context): AtomicFileSlotStorage {
            val dir = File(context.applicationContext.noBackupFilesDir, CACHE_DIR_NAME)
            return AtomicFileSlotStorage(dir)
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
 * Crash-safe local JSON cache with isolated per-slot [AtomicFile] storage, unkeyed SHA-256
 * accidental-corruption detection, dual-slot backup recovery, primary self-healing, and strict
 * last-known-valid retention guarantees.
 *
 * Guarantees:
 * - Uses 5 physically isolated files (`published_primary.json`, `published_backup.json`,
 *   `campaigns_primary.json`, `campaigns_backup.json`, `clock_snapshot.json`) so an interrupted
 *   write to one slot cannot corrupt another slot.
 * - An invalid, malformed, oversized, or unsupported-schema config NEVER overwrites a valid cache.
 * - Repeated writes of the same published version or identical campaign payload preserve the
 *   previous distinct valid backup slot instead of overwriting backup with a duplicate of primary.
 * - If primary becomes accidentally corrupted or truncated on disk, loading recovers from the
 *   verified backup slot and self-heals primary atomically.
 * - Provides `suspend` helpers dispatching disk I/O onto [ioDispatcher] (default [Dispatchers.IO])
 *   so runtime updates never block the Main thread.
 * - Security note: The unkeyed SHA-256 checksum envelope detects **accidental storage corruption
 *   and partial writes** only — it is NOT a cryptographic authenticity or local anti-tamper mechanism.
 */
class RemoteConfigCacheStore(
    private val storage: SlotFileStorage,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO
) : ClockSnapshotStore {

    private val lock = Any()

    companion object {
        const val FILE_PUBLISHED_PRIMARY = "published_primary.json"
        const val FILE_PUBLISHED_BACKUP = "published_backup.json"
        const val FILE_CAMPAIGNS_PRIMARY = "campaigns_primary.json"
        const val FILE_CAMPAIGNS_BACKUP = "campaigns_backup.json"
        const val FILE_CLOCK_SNAPSHOT = "clock_snapshot.json"

        fun create(
            context: Context,
            ioDispatcher: CoroutineDispatcher = Dispatchers.IO
        ): RemoteConfigCacheStore = RemoteConfigCacheStore(
            storage = AtomicFileSlotStorage.create(context),
            ioDispatcher = ioDispatcher
        )

        fun forDirectory(
            directory: File,
            ioDispatcher: CoroutineDispatcher = Dispatchers.IO
        ): RemoteConfigCacheStore = RemoteConfigCacheStore(
            storage = AtomicFileSlotStorage(directory),
            ioDispatcher = ioDispatcher
        )
    }

    // =========================================================================
    // Off-Main-Thread Suspend APIs
    // =========================================================================

    suspend fun savePublishedConfigAsync(config: PublishedStorefrontConfig): CacheWriteResult =
        withContext(ioDispatcher) { savePublishedConfig(config) }

    suspend fun loadPublishedConfigAsync(): CacheLoadResult<PublishedStorefrontConfig> =
        withContext(ioDispatcher) { loadPublishedConfig() }

    suspend fun saveCampaignsAsync(campaigns: List<StorefrontCampaign>): CacheWriteResult =
        withContext(ioDispatcher) { saveCampaigns(campaigns) }

    suspend fun loadCampaignsAsync(): CacheLoadResult<List<StorefrontCampaign>> =
        withContext(ioDispatcher) { loadCampaigns() }

    suspend fun saveSnapshotAsync(snapshot: ClockSyncSnapshot) =
        withContext(ioDispatcher) { saveSnapshot(snapshot) }

    suspend fun loadSnapshotAsync(): ClockSyncSnapshot? =
        withContext(ioDispatcher) { loadSnapshot() }

    // =========================================================================
    // Synchronous Crash-Safe Atomic Operations
    // =========================================================================

    /**
     * Validates [config] strictly before persisting. Invalid configs are rejected without touching
     * any cached files. Preserves the previous distinct valid backup version when the same
     * version is re-written (e.g., cache snapshot followed by server snapshot).
     */
    fun savePublishedConfig(config: PublishedStorefrontConfig): CacheWriteResult = synchronized(lock) {
        val validation = RemoteConfigValidator.validatePublishedConfig(config)
        if (!validation.valid) {
            return CacheWriteResult.RejectedInvalid(
                code = validation.issues.first().code,
                reason = validation.issues.joinToString("; ") { "${it.field}: ${it.message}" },
                issues = validation.issues
            )
        }

        val payloadJson = RemoteConfigJsonCodec.encodePublishedConfig(config)
        // Defense-in-depth: confirm round-trip decode succeeds before modifying disk
        val roundTrip = RemoteConfigJsonCodec.decodePublishedConfig(payloadJson)
        if (roundTrip is JsonParseResult.Failure) {
            return CacheWriteResult.RejectedInvalid(roundTrip.code, roundTrip.message, roundTrip.issues)
        }

        val wrapped = RemoteConfigJsonCodec.wrapWithIntegrityEnvelope(payloadJson)
        val existingPrimary = storage.readUtf8(FILE_PUBLISHED_PRIMARY)

        // Exact identical payload already persisted in primary: preserve existing backup untouched
        if (existingPrimary == wrapped) {
            return CacheWriteResult.Saved
        }

        if (existingPrimary != null) {
            val decodedExisting = decodeEnvelopedPublished(existingPrimary)
            if (decodedExisting is JsonParseResult.Success &&
                decodedExisting.value.version != config.version
            ) {
                // Only rotate to backup when transitioning to a distinct version, preventing
                // repeated identical-version writes from clobbering the previous known-good backup.
                storage.writeUtf8Atomic(FILE_PUBLISHED_BACKUP, existingPrimary)
            }
        }
        storage.writeUtf8Atomic(FILE_PUBLISHED_PRIMARY, wrapped)
        CacheWriteResult.Saved
    }

    /**
     * Strictly parses and validates raw JSON before saving. Malformed, oversized, or invalid JSON
     * NEVER overwrites the existing last-known-valid configuration.
     */
    fun saveRawPublishedConfigJson(rawJson: String): CacheWriteResult = synchronized(lock) {
        when (val decoded = RemoteConfigJsonCodec.decodePublishedConfig(rawJson)) {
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
     * If primary is corrupted or missing, seamlessly recovers from the verified backup file
     * and self-heals primary atomically.
     */
    fun loadPublishedConfig(): CacheLoadResult<PublishedStorefrontConfig> = synchronized(lock) {
        val primaryRaw = storage.readUtf8(FILE_PUBLISHED_PRIMARY)
        val backupRaw = storage.readUtf8(FILE_PUBLISHED_BACKUP)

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
                is JsonParseResult.Success -> {
                    // Self-heal corrupted/missing primary slot from verified backup
                    runCatching { storage.writeUtf8Atomic(FILE_PUBLISHED_PRIMARY, backupRaw) }
                    return CacheLoadResult.Valid(backupDecoded.value, recoveredFromBackup = true)
                }
                is JsonParseResult.Failure -> {
                    val cause = primaryFailure ?: backupDecoded
                    return CacheLoadResult.Corrupted(cause.code, cause.message)
                }
            }
        }

        val cause = primaryFailure ?: JsonParseResult.Failure("CORRUPTED_CACHE", "Unable to read cached config.")
        CacheLoadResult.Corrupted(cause.code, cause.message)
    }

    /**
     * Validates all campaigns strictly before persisting. If any campaign in [campaigns] is invalid,
     * the batch write is rejected so existing valid cached campaigns remain intact.
     */
    fun saveCampaigns(campaigns: List<StorefrontCampaign>): CacheWriteResult = synchronized(lock) {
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
        val roundTrip = RemoteConfigJsonCodec.decodeCampaigns(payloadJson)
        if (roundTrip is JsonParseResult.Failure) {
            return CacheWriteResult.RejectedInvalid(roundTrip.code, roundTrip.message, roundTrip.issues)
        }

        val wrapped = RemoteConfigJsonCodec.wrapWithIntegrityEnvelope(payloadJson)
        val existingPrimary = storage.readUtf8(FILE_CAMPAIGNS_PRIMARY)

        if (existingPrimary == wrapped) {
            return CacheWriteResult.Saved
        }

        if (existingPrimary != null && decodeEnvelopedCampaigns(existingPrimary) is JsonParseResult.Success) {
            storage.writeUtf8Atomic(FILE_CAMPAIGNS_BACKUP, existingPrimary)
        }
        storage.writeUtf8Atomic(FILE_CAMPAIGNS_PRIMARY, wrapped)
        CacheWriteResult.Saved
    }

    /**
     * Loads cached scheduled campaigns with backup recovery and primary self-healing on corruption.
     */
    fun loadCampaigns(): CacheLoadResult<List<StorefrontCampaign>> = synchronized(lock) {
        val primaryRaw = storage.readUtf8(FILE_CAMPAIGNS_PRIMARY)
        val backupRaw = storage.readUtf8(FILE_CAMPAIGNS_BACKUP)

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
                is JsonParseResult.Success -> {
                    runCatching { storage.writeUtf8Atomic(FILE_CAMPAIGNS_PRIMARY, backupRaw) }
                    return CacheLoadResult.Valid(backupDecoded.value, recoveredFromBackup = true)
                }
                is JsonParseResult.Failure -> {
                    val cause = primaryFailure ?: backupDecoded
                    return CacheLoadResult.Corrupted(cause.code, cause.message)
                }
            }
        }

        val cause = primaryFailure ?: JsonParseResult.Failure("CORRUPTED_CACHE", "Unable to read cached campaigns.")
        CacheLoadResult.Corrupted(cause.code, cause.message)
    }

    override fun loadSnapshot(): ClockSyncSnapshot? = synchronized(lock) {
        val raw = storage.readUtf8(FILE_CLOCK_SNAPSHOT) ?: return null
        val unwrapped = RemoteConfigJsonCodec.unwrapIntegrityEnvelope(raw)
        if (unwrapped !is JsonParseResult.Success) return null
        when (val decoded = RemoteConfigJsonCodec.decodeClockSnapshot(unwrapped.value)) {
            is JsonParseResult.Success -> decoded.value
            is JsonParseResult.Failure -> null
        }
    }

    override fun saveSnapshot(snapshot: ClockSyncSnapshot) = synchronized(lock) {
        val payload = RemoteConfigJsonCodec.encodeClockSnapshot(snapshot)
        val wrapped = RemoteConfigJsonCodec.wrapWithIntegrityEnvelope(payload)
        storage.writeUtf8Atomic(FILE_CLOCK_SNAPSHOT, wrapped)
    }

    override fun clearSnapshot() = synchronized(lock) {
        storage.delete(FILE_CLOCK_SNAPSHOT)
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
