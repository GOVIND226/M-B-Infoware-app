package com.mbinfoware.app.data.remoteconfig

import android.content.Context
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.Source
import com.google.firebase.firestore.firestore
import com.mbinfoware.app.R
import com.mbinfoware.app.data.firebase.OperationType
import com.mbinfoware.app.data.firebase.handleFirestoreError
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await

/**
 * Raw remote emission from Firestore (or fake test data source) before strict validation.
 */
sealed class RemotePublishedDocumentEvent {
    data class Document(
        val data: Map<String, Any?>,
        val isFromFirestoreCache: Boolean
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
        val isFromFirestoreCache: Boolean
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
 * - Real-time snapshot listeners for `/app_config/published` and `PUBLISHED` campaigns
 * - Server-authoritative clock probe via `/users/{uid}/meta/clock_sync` (`Source.SERVER`)
 * - Atomic `WriteBatch` publishing & rollback methods matching Stage 1 `firestore.rules` 1:1
 */
class FirestoreRemoteConfigRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) : RemoteConfigRemoteDataSource {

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
        val listener = publishedDocRef.addSnapshotListener { snapshot, error ->
            if (error != null) {
                handleFirestoreError(error, OperationType.GET, path)
                trySend(RemotePublishedDocumentEvent.Error(error))
                return@addSnapshotListener
            }
            if (snapshot == null || !snapshot.exists()) {
                trySend(RemotePublishedDocumentEvent.Missing)
                return@addSnapshotListener
            }
            val data = snapshot.data
            if (data == null) {
                trySend(RemotePublishedDocumentEvent.Missing)
            } else {
                trySend(
                    RemotePublishedDocumentEvent.Document(
                        data = data,
                        isFromFirestoreCache = snapshot.metadata.isFromCache
                    )
                )
            }
        }
        awaitClose { listener.remove() }
    }

    override fun observePublishedCampaignDocuments(): Flow<RemoteCampaignsEvent> = callbackFlow {
        val path = "${RemoteConfigConstants.COLLECTION_APP_CONFIG}/${RemoteConfigConstants.DOC_PUBLISHED}/${RemoteConfigConstants.SUBCOLLECTION_CAMPAIGNS}"
        // Security rules allow customer reads only for PUBLISHED campaigns
        val query = campaignsCollectionRef.whereEqualTo("status", CampaignStatus.PUBLISHED.wireValue)
        val listener = query.addSnapshotListener { snapshot, error ->
            if (error != null) {
                handleFirestoreError(error, OperationType.LIST, path)
                trySend(RemoteCampaignsEvent.Error(error))
                return@addSnapshotListener
            }
            val docs = snapshot?.documents?.mapNotNull { doc ->
                val data = doc.data ?: return@mapNotNull null
                RawCampaignDoc(id = doc.id, data = data)
            }.orEmpty()
            trySend(
                RemoteCampaignsEvent.Snapshot(
                    documents = docs,
                    isFromFirestoreCache = snapshot?.metadata?.isFromCache ?: false
                )
            )
        }
        awaitClose { listener.remove() }
    }

    /**
     * Probes authoritative Firestore server time using the signed-in user's isolated
     * `/users/{uid}/meta/clock_sync` document with `Source.SERVER` (never reading stale cache).
     */
    override fun serverTimeProbe(): ServerTimeProbe = ServerTimeProbe {
        val uid = auth.currentUser?.uid
            ?: return@ServerTimeProbe Result.failure(IllegalStateException("User must be signed in to run server clock probe."))
        val path = "users/$uid/${RemoteConfigConstants.SUBCOLLECTION_USER_META}/${RemoteConfigConstants.DOC_CLOCK_SYNC}"
        try {
            val docRef = db.collection("users")
                .document(uid)
                .collection(RemoteConfigConstants.SUBCOLLECTION_USER_META)
                .document(RemoteConfigConstants.DOC_CLOCK_SYNC)
            docRef.set(mapOf("serverTime" to FieldValue.serverTimestamp())).await()
            val serverSnap = docRef.get(Source.SERVER).await()
            val ts = serverSnap.getTimestamp("serverTime")
                ?: return@ServerTimeProbe Result.failure(IllegalStateException("Server clock document missing serverTime."))
            Result.success(ts.toDate().time)
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    // =========================================================================
    // Admin Operations (Stage 4-ready, strictly validated & atomic)
    // =========================================================================

    suspend fun fetchDraftConfig(): Result<DraftStorefrontConfig?> {
        val path = "${RemoteConfigConstants.COLLECTION_APP_CONFIG}/${RemoteConfigConstants.DOC_DRAFT}"
        return try {
            val snap = draftDocRef.get().await()
            if (!snap.exists()) return Result.success(null)
            val data = snap.data ?: return Result.success(null)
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
            val existing = draftDocRef.get().await()
            val existingCreatedAt = if (existing.exists()) existing.get("createdAt") else null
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
        val sanitizedCore = RemoteConfigValidator.sanitizeCoreConfig(core)
        val coreValidation = RemoteConfigValidator.validateCoreConfig(sanitizedCore)
        if (!coreValidation.valid) {
            return Result.failure(
                IllegalArgumentException(coreValidation.issues.joinToString("; ") { "${it.field}: ${it.message}" })
            )
        }
        if (changeSummary.trim().length !in 2..200) {
            return Result.failure(IllegalArgumentException("changeSummary must be 2..200 characters."))
        }

        val path = "${RemoteConfigConstants.COLLECTION_APP_CONFIG}/${RemoteConfigConstants.DOC_PUBLISHED}"
        return try {
            val existingSnap = publishedDocRef.get(Source.SERVER).await()
            val currentVersion = if (existingSnap.exists()) {
                (existingSnap.get("version") as? Number)?.toInt() ?: 0
            } else {
                0
            }
            val nextVersion = currentVersion + 1
            val existingCreatedAt = if (existingSnap.exists()) existingSnap.get("createdAt") else null

            val publishedPayload = RemoteConfigFirestoreMapper.toPublishedWriteMap(
                core = sanitizedCore,
                version = nextVersion,
                actionType = ConfigPublishAction.PUBLISH,
                rolledBackFromVersion = null,
                changeSummary = changeSummary,
                publishedByUid = adminUid,
                publishedByEmail = adminEmail,
                existingCreatedAt = existingCreatedAt
            )
            val historyPayload = RemoteConfigFirestoreMapper.toHistoryWriteMap(
                core = sanitizedCore,
                version = nextVersion,
                actionType = ConfigPublishAction.PUBLISH,
                rolledBackFromVersion = null,
                changeSummary = changeSummary,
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

    /**
     * Atomically rolls back `/app_config/published` to an immutable historical version `v_{targetVersion}`,
     * creating a new monotonically increasing version `currentVersion + 1` with `actionType = ROLLBACK`.
     */
    suspend fun rollbackToVersionAtomic(
        targetVersion: Int,
        changeSummary: String,
        adminUid: String,
        adminEmail: String
    ): Result<Int> {
        if (targetVersion < 1) {
            return Result.failure(IllegalArgumentException("Rollback target version must be >= 1."))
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

            val targetHistoryId = "v_$targetVersion"
            val targetSnap = historyCollectionRef.document(targetHistoryId).get(Source.SERVER).await()
            val targetData = targetSnap.data
                ?: return Result.failure(IllegalStateException("History snapshot '$targetHistoryId' does not exist."))
            val decodedTarget = when (val res = RemoteConfigFirestoreMapper.decodeHistoryEntry(targetHistoryId, targetData)) {
                is FirestoreDecodeResult.Success -> res.value
                is FirestoreDecodeResult.Failure -> return Result.failure(IllegalStateException(res.message))
            }

            val nextVersion = currentVersion + 1
            val existingCreatedAt = currentSnap.get("createdAt")
            val summary = changeSummary.trim().ifEmpty { "Rollback to version $targetVersion" }

            val publishedPayload = RemoteConfigFirestoreMapper.toPublishedWriteMap(
                core = decodedTarget.core,
                version = nextVersion,
                actionType = ConfigPublishAction.ROLLBACK,
                rolledBackFromVersion = targetVersion,
                changeSummary = summary,
                publishedByUid = adminUid,
                publishedByEmail = adminEmail,
                existingCreatedAt = existingCreatedAt
            )
            val historyPayload = RemoteConfigFirestoreMapper.toHistoryWriteMap(
                core = decodedTarget.core,
                version = nextVersion,
                actionType = ConfigPublishAction.ROLLBACK,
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
                .get()
                .await()
            val entries = snap.documents.mapNotNull { doc ->
                val data = doc.data ?: return@mapNotNull null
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
            val existing = ref.get().await()
            val existingCreatedAt = if (existing.exists()) existing.get("createdAt") else null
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
        fun create(context: Context): FirestoreRemoteConfigRepository {
            val databaseId = context.getString(R.string.firestore_database_id)
            val firestore = if (databaseId.isNotBlank() && databaseId != "(default)") {
                Firebase.firestore(databaseId)
            } else {
                Firebase.firestore
            }
            return FirestoreRemoteConfigRepository(firestore, Firebase.auth)
        }
    }
}
