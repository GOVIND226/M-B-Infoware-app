package com.mbinfoware.app.data.remoteconfig

import android.content.Context
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.Source
import com.google.firebase.firestore.firestore
import com.mbinfoware.app.R
import com.mbinfoware.app.data.firebase.OperationType
import com.mbinfoware.app.data.firebase.handleFirestoreError
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeout

/**
 * Raw remote emission from Firestore (or fake test data source) before strict validation.
 */
sealed class RemotePublishedDocumentEvent {
    data class Document(
        val data: Map<String, Any?>,
        val isFromFirestoreCache: Boolean,
        val hasPendingWrites: Boolean = false
    ) : RemotePublishedDocumentEvent()

    data object Missing : RemotePublishedDocumentEvent()

    data class Error(val throwable: Throwable) : RemotePublishedDocumentEvent()
}

data class RawCampaignDoc(
    val id: String,
    val data: Map<String, Any?>
)

sealed class RemoteCampaignsEvent {
    data class Snapshot(
        val documents: List<RawCampaignDoc>,
        val isFromFirestoreCache: Boolean,
        val hasPendingWrites: Boolean = false
    ) : RemoteCampaignsEvent()

    data class Error(val throwable: Throwable) : RemoteCampaignsEvent()
}

/**
 * Abstraction for observing remote storefront config and campaigns so [RemoteConfigCoordinator]
 * can be thoroughly tested on the local JVM without Firestore SDK instrumentation.
 */
interface RemoteConfigRemoteDataSource {
    fun observePublishedDocument(): Flow<RemotePublishedDocumentEvent>
    fun observePublishedCampaignDocuments(): Flow<RemoteCampaignsEvent>
    fun serverTimeProbe(): ServerTimeProbe
}

/**
 * Firestore-backed Remote Configuration repository using the project's named Firestore database.
 *
 * Implements:
 * - Real-time snapshot listeners for `/app_config/published` and `PUBLISHED` campaigns using
 *   [DocumentSnapshot.ServerTimestampBehavior.ESTIMATE] to safely tolerate pending local writes
 *   while flagging `hasPendingWrites` so estimated timestamps never pollute server clock floors.
 * - Clean `callbackFlow` termination after emitting terminal Firestore listener errors.
 * - Bounded-timeout two-RPC server clock probe via `/users/{uid}/meta/clock_sync` (`Source.SERVER`),
 *   distinguishing [TimeoutCancellationException] from external coroutine [CancellationException].
 * - `Source.SERVER` pre-write reads for drafts, publishes, rollbacks, and campaigns so existing
 *   immutable `createdAt` fields are preserved and offline writes fail safely instead of corrupting state.
 * - Exact historical-value-preserving atomic `WriteBatch` rollback matching Stage 1 `firestore.rules`.
 */
class FirestoreRemoteConfigRepository(
    private val dbProvider: () -> FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth,
    private val clockProbeTimeoutMs: Long = DEFAULT_CLOCK_PROBE_TIMEOUT_MS
) : RemoteConfigRemoteDataSource {

    constructor(
        db: FirebaseFirestore,
        auth: FirebaseAuth = Firebase.auth,
        clockProbeTimeoutMs: Long = DEFAULT_CLOCK_PROBE_TIMEOUT_MS
    ) : this(
        dbProvider = { db },
        auth = auth,
        clockProbeTimeoutMs = clockProbeTimeoutMs
    )

    private val db: FirebaseFirestore
        get() = dbProvider()

    private val publishedDocRef
        get() = db.collection(RemoteConfigConstants.COLLECTION_APP_CONFIG)
            .document(RemoteConfigConstants.DOC_PUBLISHED)

    private val draftDocRef
        get() = db.collection(RemoteConfigConstants.COLLECTION_APP_CONFIG)
            .document(RemoteConfigConstants.DOC_DRAFT)

    private val historyCollectionRef
        get() = publishedDocRef.collection(RemoteConfigConstants.SUBCOLLECTION_HISTORY)

    private val campaignsCollectionRef
        get() = publishedDocRef.collection(RemoteConfigConstants.SUBCOLLECTION_CAMPAIGNS)

    override fun observePublishedDocument(): Flow<RemotePublishedDocumentEvent> = callbackFlow {
        val path = "${RemoteConfigConstants.COLLECTION_APP_CONFIG}/${RemoteConfigConstants.DOC_PUBLISHED}"
        val listener = try {
            publishedDocRef.addSnapshotListener { snapshot, error ->
                if (error != null) {
                    handleFirestoreError(error, OperationType.GET, path)
                    trySend(RemotePublishedDocumentEvent.Error(error))
                    // Terminal Firestore listener error: close flow cleanly instead of hanging indefinitely.
                    close()
                    return@addSnapshotListener
                }
                if (snapshot == null || !snapshot.exists()) {
                    trySend(RemotePublishedDocumentEvent.Missing)
                    return@addSnapshotListener
                }
                val data = snapshot.getData(DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                if (data == null) {
                    trySend(RemotePublishedDocumentEvent.Missing)
                } else {
                    trySend(
                        RemotePublishedDocumentEvent.Document(
                            data = data,
                            isFromFirestoreCache = snapshot.metadata.isFromCache,
                            hasPendingWrites = snapshot.metadata.hasPendingWrites()
                        )
                    )
                }
            }
        } catch (e: IllegalStateException) {
            trySend(RemotePublishedDocumentEvent.Error(e))
            close()
            return@callbackFlow
        }
        awaitClose { listener.remove() }
    }

    override fun observePublishedCampaignDocuments(): Flow<RemoteCampaignsEvent> = callbackFlow {
        val path = "${RemoteConfigConstants.COLLECTION_APP_CONFIG}/${RemoteConfigConstants.DOC_PUBLISHED}/${RemoteConfigConstants.SUBCOLLECTION_CAMPAIGNS}"
        // Security rules allow customer reads only for PUBLISHED campaigns
        val listener = try {
            val query = campaignsCollectionRef.whereEqualTo("status", CampaignStatus.PUBLISHED.wireValue)
            query.addSnapshotListener { snapshot, error ->
                if (error != null) {
                    handleFirestoreError(error, OperationType.LIST, path)
                    trySend(RemoteCampaignsEvent.Error(error))
                    // Terminal Firestore listener error: close flow cleanly instead of hanging indefinitely.
                    close()
                    return@addSnapshotListener
                }
                val docs = snapshot?.documents?.mapNotNull { doc ->
                    val data = doc.getData(DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) ?: return@mapNotNull null
                    RawCampaignDoc(id = doc.id, data = data)
                }.orEmpty()
                trySend(
                    RemoteCampaignsEvent.Snapshot(
                        documents = docs,
                        isFromFirestoreCache = snapshot?.metadata?.isFromCache ?: false,
                        hasPendingWrites = snapshot?.metadata?.hasPendingWrites() ?: false
                    )
                )
            }
        } catch (e: IllegalStateException) {
            trySend(RemoteCampaignsEvent.Error(e))
            close()
            return@callbackFlow
        }
        awaitClose { listener.remove() }
    }

    /**
     * Probes authoritative Firestore server time using the signed-in user's isolated
     * `/users/{uid}/meta/clock_sync` document with `Source.SERVER` (never reading stale cache).
     *
     * Bounded by [clockProbeTimeoutMs] so an offline `set(...).await()` never hangs indefinitely.
     * Separately times the timestamp-generating write RPC and the subsequent server read RPC.
     */
    override fun serverTimeProbe(): ServerTimeProbe = ServerTimeProbe { clockProvider ->
        val uid = auth.currentUser?.uid
            ?: return@ServerTimeProbe Result.failure(IllegalStateException("User must be signed in to run server clock probe."))
        val path = "users/$uid/${RemoteConfigConstants.SUBCOLLECTION_USER_META}/${RemoteConfigConstants.DOC_CLOCK_SYNC}"
        val docRef = db.collection("users")
            .document(uid)
            .collection(RemoteConfigConstants.SUBCOLLECTION_USER_META)
            .document(RemoteConfigConstants.DOC_CLOCK_SYNC)

        executeBoundedTwoStepClockProbe(
            timeoutMs = clockProbeTimeoutMs,
            clockProvider = clockProvider,
            performWrite = {
                docRef.set(mapOf("serverTime" to FieldValue.serverTimestamp())).await()
            },
            performReadServerEpochMs = {
                val serverSnap = docRef.get(Source.SERVER).await()
                val ts = serverSnap.getTimestamp("serverTime")
                    ?: throw IllegalStateException("Server clock document missing serverTime.")
                ts.toDate().time
            },
            onNonTimeoutError = { e -> handleFirestoreError(e, OperationType.WRITE, path) }
        )
    }

    // =========================================================================
    // Admin Operations (Stage 4-ready, strictly validated & atomic)
    // =========================================================================

    suspend fun fetchDraftConfig(): Result<DraftStorefrontConfig?> {
        val path = "${RemoteConfigConstants.COLLECTION_APP_CONFIG}/${RemoteConfigConstants.DOC_DRAFT}"
        return try {
            val snap = draftDocRef.get(Source.SERVER).await()
            if (!snap.exists()) return Result.success(null)
            val data = snap.getData(DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) ?: return Result.success(null)
            when (val decoded = RemoteConfigFirestoreMapper.decodeDraftConfig(data)) {
                is FirestoreDecodeResult.Success -> Result.success(decoded.value)
                is FirestoreDecodeResult.Failure -> Result.failure(IllegalStateException(decoded.message))
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.GET, path)
            Result.failure(e)
        }
    }

    suspend fun saveDraftConfig(draft: DraftStorefrontConfig): Result<Unit> {
        val sanitized = draft.copy(core = RemoteConfigValidator.sanitizeCoreConfig(draft.core))
        val validation = RemoteConfigValidator.validateDraftConfig(sanitized)
        if (!validation.valid) {
            return Result.failure(
                IllegalArgumentException(validation.issues.joinToString("; ") { "${it.field}: ${it.message}" })
            )
        }
        val path = "${RemoteConfigConstants.COLLECTION_APP_CONFIG}/${RemoteConfigConstants.DOC_DRAFT}"
        return try {
            // Mandatory Source.SERVER read so an offline/cache-miss read cannot mistakenly
            // assume the draft does not exist and violate immutable createdAt rules.
            val existing = draftDocRef.get(Source.SERVER).await()
            val existingCreatedAt = resolveExistingCreatedAt(
                exists = existing.exists(),
                rawCreatedAt = if (existing.exists()) existing.get("createdAt") else null,
                documentLabel = "draft"
            ).getOrElse { return Result.failure(it) }

            val payload = RemoteConfigFirestoreMapper.toDraftWriteMap(sanitized, existingCreatedAt)
            draftDocRef.set(payload).await()
            Result.success(Unit)
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    /**
     * Atomically publishes a new monotonically versioned configuration and its immutable
     * `/history/v_{nextVersion}` snapshot in a single Firestore `WriteBatch`.
     */
    suspend fun publishConfigAtomic(
        core: CoreStorefrontConfig,
        changeSummary: String,
        adminUid: String,
        adminEmail: String
    ): Result<Int> {
        validateAdminIdentity(adminUid, adminEmail).onFailure { return Result.failure(it) }
        val sanitizedCore = RemoteConfigValidator.sanitizeCoreConfig(core)
        val coreValidation = RemoteConfigValidator.validateCoreConfig(sanitizedCore)
        if (!coreValidation.valid) {
            return Result.failure(
                IllegalArgumentException(coreValidation.issues.joinToString("; ") { "${it.field}: ${it.message}" })
            )
        }
        if (changeSummary.length > 200 || changeSummary.trim().length < 2) {
            return Result.failure(IllegalArgumentException("changeSummary must be 2..200 characters."))
        }

        val path = "${RemoteConfigConstants.COLLECTION_APP_CONFIG}/${RemoteConfigConstants.DOC_PUBLISHED}"
        return try {
            val existingSnap = publishedDocRef.get(Source.SERVER).await()
            val currentVersion = if (existingSnap.exists()) {
                (existingSnap.get("version") as? Number)?.toInt()
                    ?: return Result.failure(IllegalStateException("Current published config missing valid version."))
            } else {
                0
            }
            val nextVersion = currentVersion + 1
            val existingCreatedAt = resolveExistingCreatedAt(
                exists = existingSnap.exists(),
                rawCreatedAt = if (existingSnap.exists()) existingSnap.get("createdAt") else null,
                documentLabel = "published"
            ).getOrElse { return Result.failure(it) }

            val publishedPayload = RemoteConfigFirestoreMapper.toPublishedWriteMap(
                core = sanitizedCore,
                version = nextVersion,
                actionType = ConfigPublishAction.PUBLISH,
                rolledBackFromVersion = null,
                changeSummary = changeSummary,
                publishedByUid = adminUid,
                publishedByEmail = adminEmail,
                existingCreatedAt = existingCreatedAt,
                preserveExactCore = false
            )
            val historyPayload = RemoteConfigFirestoreMapper.toHistoryWriteMap(
                core = sanitizedCore,
                version = nextVersion,
                actionType = ConfigPublishAction.PUBLISH,
                rolledBackFromVersion = null,
                changeSummary = changeSummary,
                publishedByUid = adminUid,
                publishedByEmail = adminEmail,
                preserveExactCore = false
            )

            val historyDocRef = historyCollectionRef.document("v_$nextVersion")
            db.batch().apply {
                set(publishedDocRef, publishedPayload)
                set(historyDocRef, historyPayload)
            }.commit().await()

            Result.success(nextVersion)
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    /**
     * Atomically rolls back `/app_config/published` to an immutable historical version `v_{targetVersion}`,
     * creating a new monotonically increasing version `currentVersion + 1` with `actionType = ROLLBACK`.
     *
     * Preserves exact historical core field values verbatim (no trimming or hex uppercasing) so
     * Stage 1 `firestore.rules` `matchesRollbackTarget(incoming())` deep equality holds unconditionally.
     */
    suspend fun rollbackToVersionAtomic(
        targetVersion: Int,
        changeSummary: String,
        adminUid: String,
        adminEmail: String
    ): Result<Int> {
        validateAdminIdentity(adminUid, adminEmail).onFailure { return Result.failure(it) }
        if (targetVersion < 1) {
            return Result.failure(IllegalArgumentException("Rollback target version must be >= 1."))
        }
        val summary = changeSummary.trim().ifEmpty { "Rollback to version $targetVersion" }
        if (summary.length !in 2..200) {
            return Result.failure(IllegalArgumentException("changeSummary must be 2..200 characters."))
        }

        val path = "${RemoteConfigConstants.COLLECTION_APP_CONFIG}/${RemoteConfigConstants.DOC_PUBLISHED}"
        return try {
            val currentSnap = publishedDocRef.get(Source.SERVER).await()
            if (!currentSnap.exists()) {
                return Result.failure(IllegalStateException("Cannot rollback before an initial configuration is published."))
            }
            val currentVersion = (currentSnap.get("version") as? Number)?.toInt()
                ?: return Result.failure(IllegalStateException("Current published config missing valid version."))
            if (targetVersion >= currentVersion) {
                return Result.failure(IllegalArgumentException("Target version ($targetVersion) must be < current version ($currentVersion)."))
            }
            val existingCreatedAt = resolveExistingCreatedAt(
                exists = true,
                rawCreatedAt = currentSnap.get("createdAt"),
                documentLabel = "published"
            ).getOrElse { return Result.failure(it) }
                ?: return Result.failure(IllegalStateException("Current published config missing immutable createdAt."))

            val targetHistoryId = "v_$targetVersion"
            val targetSnap = historyCollectionRef.document(targetHistoryId).get(Source.SERVER).await()
            val targetData = targetSnap.data
                ?: return Result.failure(IllegalStateException("History snapshot '$targetHistoryId' does not exist."))
            val decodedTarget = when (val res = RemoteConfigFirestoreMapper.decodeHistoryEntry(targetHistoryId, targetData)) {
                is FirestoreDecodeResult.Success -> res.value
                is FirestoreDecodeResult.Failure -> return Result.failure(IllegalStateException(res.message))
            }

            val nextVersion = currentVersion + 1

            val publishedPayload = RemoteConfigFirestoreMapper.toRollbackPublishedWriteMap(
                targetCore = decodedTarget.core,
                nextVersion = nextVersion,
                rolledBackFromVersion = targetVersion,
                changeSummary = summary,
                publishedByUid = adminUid,
                publishedByEmail = adminEmail,
                existingCreatedAt = existingCreatedAt
            )
            val historyPayload = RemoteConfigFirestoreMapper.toRollbackHistoryWriteMap(
                targetCore = decodedTarget.core,
                nextVersion = nextVersion,
                rolledBackFromVersion = targetVersion,
                changeSummary = summary,
                publishedByUid = adminUid,
                publishedByEmail = adminEmail
            )

            val historyDocRef = historyCollectionRef.document("v_$nextVersion")
            db.batch().apply {
                set(publishedDocRef, publishedPayload)
                set(historyDocRef, historyPayload)
            }.commit().await()

            Result.success(nextVersion)
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun fetchHistoryEntries(limit: Long = 25L): Result<List<ConfigHistoryEntry>> {
        val path = "${RemoteConfigConstants.COLLECTION_APP_CONFIG}/${RemoteConfigConstants.DOC_PUBLISHED}/${RemoteConfigConstants.SUBCOLLECTION_HISTORY}"
        return try {
            val snap = historyCollectionRef
                .orderBy("version", Query.Direction.DESCENDING)
                .limit(limit)
                .get(Source.SERVER)
                .await()
            val entries = snap.documents.mapNotNull { doc ->
                val data = doc.getData(DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) ?: return@mapNotNull null
                when (val decoded = RemoteConfigFirestoreMapper.decodeHistoryEntry(doc.id, data)) {
                    is FirestoreDecodeResult.Success -> decoded.value
                    is FirestoreDecodeResult.Failure -> null
                }
            }
            Result.success(entries)
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.LIST, path)
            Result.failure(e)
        }
    }

    suspend fun saveCampaign(campaign: StorefrontCampaign): Result<String> {
        val docId = campaign.id.trim()
        if (docId.isEmpty() || !RemoteConfigValidator.isValidDocId(docId)) {
            return Result.failure(IllegalArgumentException("Invalid campaign document ID '$docId'."))
        }
        val validation = RemoteConfigValidator.validateCampaign(campaign)
        if (!validation.valid) {
            return Result.failure(
                IllegalArgumentException(validation.issues.joinToString("; ") { "${it.field}: ${it.message}" })
            )
        }
        val path = "${RemoteConfigConstants.COLLECTION_APP_CONFIG}/${RemoteConfigConstants.DOC_PUBLISHED}/${RemoteConfigConstants.SUBCOLLECTION_CAMPAIGNS}/$docId"
        return try {
            val ref = campaignsCollectionRef.document(docId)
            // Mandatory Source.SERVER read to prevent overwriting immutable createdAt when offline/stale
            val existing = ref.get(Source.SERVER).await()
            val existingCreatedAt = resolveExistingCreatedAt(
                exists = existing.exists(),
                rawCreatedAt = if (existing.exists()) existing.get("createdAt") else null,
                documentLabel = "campaign '$docId'"
            ).getOrElse { return Result.failure(it) }

            val payload = RemoteConfigFirestoreMapper.toCampaignWriteMap(campaign, existingCreatedAt)
            ref.set(payload).await()
            Result.success(docId)
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteCampaign(campaignId: String): Result<Unit> {
        if (!RemoteConfigValidator.isValidDocId(campaignId)) {
            return Result.failure(IllegalArgumentException("Invalid campaign document ID '$campaignId'."))
        }
        val path = "${RemoteConfigConstants.COLLECTION_APP_CONFIG}/${RemoteConfigConstants.DOC_PUBLISHED}/${RemoteConfigConstants.SUBCOLLECTION_CAMPAIGNS}/$campaignId"
        return try {
            campaignsCollectionRef.document(campaignId).delete().await()
            Result.success(Unit)
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    companion object {
        const val DEFAULT_CLOCK_PROBE_TIMEOUT_MS = 8_000L

        /**
         * Executes a bounded-timeout two-RPC clock probe, distinguishing [TimeoutCancellationException]
         * (returned as [Result.failure] so the caller's scope is NOT cancelled) from external
         * [CancellationException] (rethrown cleanly for structured concurrency).
         */
        internal suspend fun executeBoundedTwoStepClockProbe(
            timeoutMs: Long,
            clockProvider: SystemClockProvider,
            performWrite: suspend () -> Unit,
            performReadServerEpochMs: suspend () -> Long,
            onNonTimeoutError: (Exception) -> Unit = {}
        ): Result<ServerTimeMeasurement> {
            return try {
                withTimeout(timeoutMs) {
                    val t0Write = clockProvider.elapsedRealtimeMs()
                    performWrite()
                    val t1Write = clockProvider.elapsedRealtimeMs()
                    val serverEpochMs = performReadServerEpochMs()
                    val t2Read = clockProvider.elapsedRealtimeMs()
                    Result.success(
                        ServerTimeMeasurement(
                            serverEpochMs = serverEpochMs,
                            writeStartElapsedMs = t0Write,
                            writeEndElapsedMs = t1Write,
                            readEndElapsedMs = t2Read
                        )
                    )
                }
            } catch (te: TimeoutCancellationException) {
                Result.failure(te)
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                onNonTimeoutError(e)
                Result.failure(e)
            }
        }

        /**
         * Resolves the immutable `createdAt` value for create-vs-update Firestore writes.
         * If the server document already exists, `rawCreatedAt` MUST be non-null; failing safely
         * prevents accidental overwrites of immutable `createdAt` timestamps.
         */
        internal fun resolveExistingCreatedAt(
            exists: Boolean,
            rawCreatedAt: Any?,
            documentLabel: String
        ): Result<Any?> {
            if (!exists) return Result.success(null)
            if (rawCreatedAt == null) {
                return Result.failure(
                    IllegalStateException("Existing $documentLabel document is missing immutable createdAt timestamp.")
                )
            }
            return Result.success(rawCreatedAt)
        }

        internal fun validateAdminIdentity(adminUid: String, adminEmail: String): Result<Unit> {
            if (adminUid.isBlank() || adminUid.length > 128) {
                return Result.failure(IllegalArgumentException("adminUid must be 1..128 non-blank characters."))
            }
            if (adminEmail.length > 160 || adminEmail.trim().length < 3) {
                return Result.failure(IllegalArgumentException("adminEmail must be 3..160 non-blank characters."))
            }
            return Result.success(Unit)
        }

        fun create(context: Context): FirestoreRemoteConfigRepository {
            val appContext = context.applicationContext
            val databaseId = appContext.getString(R.string.firestore_database_id)
            return FirestoreRemoteConfigRepository(
                dbProvider = {
                    if (databaseId.isNotBlank() && databaseId != "(default)") {
                        FirebaseFirestore.getInstance(databaseId)
                    } else {
                        FirebaseFirestore.getInstance()
                    }
                },
                auth = Firebase.auth
            )
        }
    }
}
