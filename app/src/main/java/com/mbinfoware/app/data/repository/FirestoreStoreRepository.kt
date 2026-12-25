package com.mbinfoware.app.data.repository

import android.content.Context
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.snapshots
import com.google.firebase.functions.FirebaseFunctionsException
import com.google.firebase.functions.functions
import com.google.firebase.messaging.FirebaseMessaging
import com.mbinfoware.app.R
import com.mbinfoware.app.data.firebase.OperationType
import com.mbinfoware.app.data.firebase.handleFirestoreError
import com.mbinfoware.app.data.model.AiChatMessageRecord
import com.mbinfoware.app.data.model.BusinessInfo
import com.mbinfoware.app.data.model.CartEntry
import com.mbinfoware.app.data.model.DefaultCatalogSeeds
import com.mbinfoware.app.data.model.InputValidators
import com.mbinfoware.app.data.model.OrderLineItem
import com.mbinfoware.app.data.model.OrderRecord
import com.mbinfoware.app.data.model.Product
import com.mbinfoware.app.data.model.ProductReview
import com.mbinfoware.app.data.model.QuoteRequest
import com.mbinfoware.app.data.model.SavedAddress
import com.mbinfoware.app.data.model.SecurityAuditLog
import com.mbinfoware.app.data.model.ServiceAreaConfig
import com.mbinfoware.app.data.model.StoreContactSettings
import com.mbinfoware.app.data.model.UserProfile
import com.mbinfoware.app.data.model.WishlistEntry
import com.mbinfoware.app.data.model.buildProductSearchTokens
import com.mbinfoware.app.security.SecurityVault
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeout
import java.util.Locale
import java.util.UUID

enum class ProductQueryStrategy {
    ALL_ACTIVE,
    CATEGORY_FILTER,
    NAME_PREFIX,
    TOKEN_MATCH,
    CATEGORY_SERVER_FALLBACK
}

data class ProductSearchSnapshot(
    val products: List<Product>,
    val strategy: ProductQueryStrategy,
    val queryLabel: String,
    val appliedCategory: String,
    val appliedQuery: String
)

open class FirestoreStoreRepository private constructor(
    private val dbProvider: (() -> FirebaseFirestore)?,
    private val dbOverride: FirebaseFirestore?,
    private val authOverride: FirebaseAuth?,
    private val writeTimeoutMs: Long,
    @Suppress("UNUSED_PARAMETER") isTestDouble: Boolean
) {
    constructor(
        db: FirebaseFirestore,
        auth: FirebaseAuth = Firebase.auth,
        writeTimeoutMs: Long = DEFAULT_WRITE_TIMEOUT_MS
    ) : this(dbProvider = null, dbOverride = db, authOverride = auth, writeTimeoutMs = writeTimeoutMs, isTestDouble = false)

    internal constructor() : this(
        dbProvider = null,
        dbOverride = null,
        authOverride = null,
        writeTimeoutMs = DEFAULT_WRITE_TIMEOUT_MS,
        isTestDouble = true
    )

    private val db: FirebaseFirestore
        get() = dbProvider?.invoke() ?: checkNotNull(dbOverride) { "Firestore instance not provided in test repository" }

    private val auth: FirebaseAuth
        get() = authOverride ?: Firebase.auth

    constructor(context: Context) : this(
        dbProvider = {
            val appContext = context.applicationContext
            val databaseId = appContext.getString(R.string.firestore_database_id)
            if (databaseId.isNotBlank() && databaseId != "(default)") {
                FirebaseFirestore.getInstance(databaseId)
            } else {
                FirebaseFirestore.getInstance()
            }
        },
        dbOverride = null,
        authOverride = Firebase.auth,
        writeTimeoutMs = DEFAULT_WRITE_TIMEOUT_MS,
        isTestDouble = false
    )

    private fun requireUserId(): String {
        return auth.currentUser?.uid?.takeIf { it.isNotBlank() }
            ?: throw IllegalStateException("Please sign in with Google to continue.")
    }

    private suspend fun <T> withBoundedNetworkWrite(block: suspend () -> T): T {
        return try {
            withTimeout(writeTimeoutMs) { block() }
        } catch (_: TimeoutCancellationException) {
            throw IllegalStateException("Network request timed out. Please check your internet connection and try again.")
        }
    }

    private fun <T> DocumentSnapshot.safeToObject(clazz: Class<T>): T? =
        runCatching { toObject(clazz, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }.getOrNull()

    private fun <T> Flow<T>.logAndRethrowFirestoreErrors(uid: String, operationType: OperationType, path: String): Flow<T> =
        catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            val exceptionToLog = firestoreError ?: (error as? Exception)
            if (exceptionToLog != null && uid.isNotBlank() && auth.currentUser?.uid == uid) {
                handleFirestoreError(exceptionToLog, operationType, path)
            }
            throw error
        }

    // --- REALTIME OBSERVATION STREAMS (BOUNDED & GUEST-SAFE) ---

    open fun observeProducts(uid: String): Flow<List<Product>> = flow {
        val query = db.collection("products").whereEqualTo("active", true).limit(MAX_CATALOG_STREAM_ITEMS)
        emitAll(
            query.snapshots()
                .map { snapshot ->
                    snapshot.documents
                        .mapNotNull { it.safeToObject(Product::class.java) }
                        .sortedByDescending { it.featured }
                }
                .catch { error ->
                    val fsErr = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (fsErr == null && error is CancellationException) throw error
                    // In Guest mode against older un-redeployed sandbox rules, degrade silently to bundled catalog
                    if (uid.isBlank() && fsErr?.code == FirebaseFirestoreException.Code.PERMISSION_DENIED) {
                        emit(emptyList())
                    } else {
                        if (fsErr != null && uid.isNotBlank() && auth.currentUser?.uid == uid) {
                            handleFirestoreError(fsErr, OperationType.LIST, "products")
                        }
                        throw error
                    }
                }
        )
    }

    open fun searchProductsRealtime(
        uid: String,
        category: String,
        rawQuery: String
    ): Flow<ProductSearchSnapshot> = flow {
        val cleanCategory = category.trim().takeIf { it.isNotEmpty() && !it.equals("All", ignoreCase = true) }
        val cleanQuery = rawQuery.trim().lowercase(Locale.ROOT)
        val queryWords = cleanQuery.split(Regex("[^a-z0-9]+")).filter { it.isNotBlank() }

        val primarySpec: Triple<Query, ProductQueryStrategy, String> = when {
            cleanQuery.isEmpty() && cleanCategory == null -> Triple(
                db.collection("products").whereEqualTo("active", true).limit(MAX_CATALOG_STREAM_ITEMS),
                ProductQueryStrategy.ALL_ACTIVE,
                "Live Firestore • All Active Products"
            )

            cleanQuery.isEmpty() && cleanCategory != null -> Triple(
                db.collection("products")
                    .whereEqualTo("active", true)
                    .whereEqualTo("category", cleanCategory)
                    .limit(MAX_CATALOG_STREAM_ITEMS),
                ProductQueryStrategy.CATEGORY_FILTER,
                "Live Firestore Query • $cleanCategory"
            )

            cleanQuery.length == 1 || queryWords.none { it.length >= 2 } -> {
                var q: Query = db.collection("products").whereEqualTo("active", true)
                if (cleanCategory != null) {
                    q = q.whereEqualTo("category", cleanCategory)
                }
                q = q.whereGreaterThanOrEqualTo("nameLower", cleanQuery)
                    .whereLessThanOrEqualTo("nameLower", "$cleanQuery\uf8ff")
                    .orderBy("nameLower")
                    .limit(MAX_CATALOG_STREAM_ITEMS)
                val label = buildString {
                    append("Firestore Prefix Query")
                    if (cleanCategory != null) append(" • $cleanCategory")
                    append(" • \"${rawQuery.trim()}\"")
                }
                Triple(q, ProductQueryStrategy.NAME_PREFIX, label)
            }

            else -> {
                val primaryToken = queryWords.filter { it.length >= 2 }.maxByOrNull { it.length } ?: cleanQuery
                var q: Query = db.collection("products").whereEqualTo("active", true)
                if (cleanCategory != null) {
                    q = q.whereEqualTo("category", cleanCategory)
                }
                q = q.whereArrayContains("searchTokens", primaryToken).limit(MAX_CATALOG_STREAM_ITEMS)
                val label = buildString {
                    append("Firestore Live Search")
                    if (cleanCategory != null) append(" • $cleanCategory")
                    append(" • \"${rawQuery.trim()}\"")
                }
                Triple(q, ProductQueryStrategy.TOKEN_MATCH, label)
            }
        }

        val (primaryQuery, strategy, label) = primarySpec

        val fallbackStream: Flow<ProductSearchSnapshot> = flow {
            var baseQuery: Query = db.collection("products").whereEqualTo("active", true)
            if (cleanCategory != null) {
                baseQuery = baseQuery.whereEqualTo("category", cleanCategory)
            }
            baseQuery = baseQuery.limit(MAX_CATALOG_STREAM_ITEMS)
            val fallbackLabel = buildString {
                append("Live Firestore Stream")
                if (cleanCategory != null) append(" • $cleanCategory")
                if (rawQuery.isNotBlank()) append(" • \"${rawQuery.trim()}\"")
            }
            emitAll(
                baseQuery.snapshots()
                    .map { snap ->
                        val items = snap.documents
                            .mapNotNull { it.safeToObject(Product::class.java) }
                            .filter { it.matchesSearchQuery(cleanQuery) }
                            .sortedByDescending { it.featured }
                        ProductSearchSnapshot(
                            products = items,
                            strategy = ProductQueryStrategy.CATEGORY_SERVER_FALLBACK,
                            queryLabel = fallbackLabel,
                            appliedCategory = cleanCategory ?: "All",
                            appliedQuery = rawQuery.trim()
                        )
                    }
                    .catch { error ->
                        val fsErr = generateSequence(error) { it.cause }
                            .filterIsInstance<FirebaseFirestoreException>()
                            .firstOrNull()
                        if (fsErr == null && error is CancellationException) throw error
                        if (uid.isBlank() && fsErr?.code == FirebaseFirestoreException.Code.PERMISSION_DENIED) {
                            emit(
                                ProductSearchSnapshot(
                                    products = emptyList(),
                                    strategy = ProductQueryStrategy.CATEGORY_SERVER_FALLBACK,
                                    queryLabel = "Catalog Preview",
                                    appliedCategory = cleanCategory ?: "All",
                                    appliedQuery = rawQuery.trim()
                                )
                            )
                        } else {
                            throw error
                        }
                    }
            )
        }

        val primaryStream: Flow<ProductSearchSnapshot> = primaryQuery.snapshots()
            .map { snap ->
                val items = snap.documents
                    .mapNotNull { it.safeToObject(Product::class.java) }
                    .let { list ->
                        if (cleanQuery.isNotEmpty()) list.filter { it.matchesSearchQuery(cleanQuery) } else list
                    }
                    .sortedByDescending { it.featured }
                ProductSearchSnapshot(
                    products = items,
                    strategy = strategy,
                    queryLabel = label,
                    appliedCategory = cleanCategory ?: "All",
                    appliedQuery = rawQuery.trim()
                )
            }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                when {
                    firestoreError?.code == FirebaseFirestoreException.Code.FAILED_PRECONDITION -> {
                        emitAll(fallbackStream)
                    }
                    uid.isBlank() && firestoreError?.code == FirebaseFirestoreException.Code.PERMISSION_DENIED -> {
                        emit(
                            ProductSearchSnapshot(
                                products = emptyList(),
                                strategy = ProductQueryStrategy.CATEGORY_SERVER_FALLBACK,
                                queryLabel = "Catalog Preview",
                                appliedCategory = cleanCategory ?: "All",
                                appliedQuery = rawQuery.trim()
                            )
                        )
                    }
                    else -> {
                        val exceptionToLog = firestoreError ?: (error as? Exception)
                        if (exceptionToLog != null && uid.isNotBlank() && auth.currentUser?.uid == uid) {
                            handleFirestoreError(exceptionToLog, OperationType.LIST, "products")
                        }
                        throw error
                    }
                }
            }

        emitAll(primaryStream)
    }

    open fun observeUserProfile(uid: String): Flow<UserProfile?> = flow {
        val path = "users/$uid"
        emitAll(
            db.collection("users").document(uid)
                .snapshots()
                .map { snapshot ->
                    if (snapshot.exists()) snapshot.safeToObject(UserProfile::class.java) else null
                }
                .logAndRethrowFirestoreErrors(uid, OperationType.GET, path)
        )
    }

    open fun observeAddresses(uid: String): Flow<List<SavedAddress>> = flow {
        val path = "users/$uid/addresses"
        emitAll(
            db.collection("users").document(uid).collection("addresses")
                .limit(30)
                .snapshots()
                .map { snap ->
                    snap.documents
                        .mapNotNull { it.safeToObject(SavedAddress::class.java) }
                        .sortedByDescending { it.defaultAddress }
                }
                .logAndRethrowFirestoreErrors(uid, OperationType.LIST, path)
        )
    }

    open fun observeCart(uid: String): Flow<List<CartEntry>> = flow {
        val path = "users/$uid/cart"
        emitAll(
            db.collection("users").document(uid).collection("cart")
                .limit(InputValidators.MAX_CART_DISTINCT_ITEMS.toLong())
                .snapshots()
                .map { snap ->
                    snap.documents
                        .mapNotNull { it.safeToObject(CartEntry::class.java) }
                        .sortedBy { it.createdAt?.seconds ?: 0L }
                }
                .logAndRethrowFirestoreErrors(uid, OperationType.LIST, path)
        )
    }

    open fun observeWishlist(uid: String): Flow<Set<String>> = flow {
        val path = "users/$uid/wishlist"
        emitAll(
            db.collection("users").document(uid).collection("wishlist")
                .limit(100)
                .snapshots()
                .map { snap ->
                    snap.documents
                        .mapNotNull { it.safeToObject(WishlistEntry::class.java) }
                        .map { it.productId }
                        .toSet()
                }
                .logAndRethrowFirestoreErrors(uid, OperationType.LIST, path)
        )
    }

    open fun observeSecurityLogs(uid: String): Flow<List<SecurityAuditLog>> = flow {
        val path = "users/$uid/security_logs"
        emitAll(
            db.collection("users").document(uid).collection("security_logs")
                .limit(40)
                .snapshots()
                .map { snap ->
                    snap.documents
                        .mapNotNull { it.safeToObject(SecurityAuditLog::class.java) }
                        .sortedByDescending { it.createdAt?.seconds ?: 0L }
                }
                .logAndRethrowFirestoreErrors(uid, OperationType.LIST, path)
        )
    }

    open fun observeAiChatMessages(uid: String): Flow<List<AiChatMessageRecord>> = flow {
        val path = "users/$uid/ai_chat_messages"
        emitAll(
            db.collection("users").document(uid).collection("ai_chat_messages")
                .limit(MAX_CHAT_HISTORY_STREAM_ITEMS)
                .snapshots()
                .map { snap ->
                    snap.documents
                        .mapNotNull { it.safeToObject(AiChatMessageRecord::class.java) }
                        .sortedWith(
                            compareBy<AiChatMessageRecord> { it.sequenceOrder }
                                .thenBy { it.createdAt?.seconds ?: 0L }
                                .thenBy { it.createdAt?.nanoseconds ?: 0 }
                        )
                }
                .logAndRethrowFirestoreErrors(uid, OperationType.LIST, path)
        )
    }

    open fun observeOrders(uid: String): Flow<List<OrderRecord>> = flow {
        val query = db.collection("orders").whereEqualTo("userId", uid).limit(60)
        emitAll(
            query.snapshots()
                .map { snap ->
                    snap.documents
                        .mapNotNull { it.safeToObject(OrderRecord::class.java) }
                        .sortedByDescending { it.createdAt?.seconds ?: 0L }
                }
                .logAndRethrowFirestoreErrors(uid, OperationType.LIST, "orders")
        )
    }

    open fun observeQuotes(uid: String): Flow<List<QuoteRequest>> = flow {
        val query = db.collection("quotes").whereEqualTo("userId", uid).limit(60)
        emitAll(
            query.snapshots()
                .map { snap ->
                    snap.documents
                        .mapNotNull { it.safeToObject(QuoteRequest::class.java) }
                        .sortedByDescending { it.createdAt?.seconds ?: 0L }
                }
                .logAndRethrowFirestoreErrors(uid, OperationType.LIST, "quotes")
        )
    }

    suspend fun fetchOrderItems(orderId: String, uid: String): Result<List<OrderLineItem>> {
        val path = "orders/$orderId/items"
        return try {
            requireUserId()
            val items = withBoundedNetworkWrite {
                val query = db.collection("orders").document(orderId).collection("items").whereEqualTo("userId", uid)
                val snap = query.get().await()
                snap.documents.mapNotNull { it.safeToObject(OrderLineItem::class.java) }
            }
            Result.success(items)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.LIST, path)
            Result.failure(e)
        }
    }

    // --- USER PROFILE, SECURITY & ACCOUNT DELETION ---

    suspend fun ensureUserProfile(firebaseUser: FirebaseUser): Result<UserProfile> {
        val uid = firebaseUser.uid
        val path = "users/$uid"
        return try {
            withBoundedNetworkWrite {
                val docRef = db.collection("users").document(uid)
                val snap = docRef.get().await()
                if (snap.exists()) {
                    val existing = snap.safeToObject(UserProfile::class.java)
                        ?: UserProfile(id = uid, userId = uid)
                    return@withBoundedNetworkWrite Result.success(existing)
                }
                val safeName = (firebaseUser.displayName ?: firebaseUser.email?.substringBefore("@") ?: "MB Customer")
                    .trim().take(100).ifBlank { "MB Customer" }
                val safeEmail = (firebaseUser.email ?: "customer@mbinfoware.in").trim().take(160)
                val payload = mapOf(
                    "userId" to uid,
                    "name" to safeName,
                    "email" to safeEmail,
                    "phone" to "",
                    "onboardingCompleted" to false,
                    "faceEnrolled" to false,
                    "faceLoginRequired" to false,
                    "screenShieldEnabled" to false,
                    "lastLoginMethod" to "GOOGLE",
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                docRef.set(payload).await()
                appendSecurityLog(uid, "GOOGLE_SIGN_IN", "SUCCESS", "Signed in via Google OAuth 2.0 Credential Manager")
                Result.success(
                    UserProfile(
                        id = uid,
                        userId = uid,
                        name = safeName,
                        email = safeEmail,
                        onboardingCompleted = false
                    )
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    open suspend fun updateProfile(
        uid: String,
        name: String,
        phone: String,
        onboardingCompleted: Boolean
    ): Result<Unit> {
        val path = "users/$uid"
        return try {
            val currentUid = requireUserId()
            check(currentUid == uid) { "Refusing cross-user profile update" }
            val cleanName = name.trim().take(100)
            require(cleanName.isNotEmpty()) { "Name cannot be empty" }
            val cleanPhone = phone.trim().take(30)
            withBoundedNetworkWrite {
                db.collection("users").document(uid).update(
                    mapOf(
                        "name" to cleanName,
                        "phone" to cleanPhone,
                        "onboardingCompleted" to onboardingCompleted,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            appendSecurityLog(uid, "PROFILE_UPDATED", "SUCCESS", "Customer profile details updated")
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateSecuritySettings(
        uid: String,
        faceEnrolled: Boolean,
        faceLoginRequired: Boolean,
        faceSignatureHash: String?,
        screenShieldEnabled: Boolean,
        lastLoginMethod: String,
        onboardingCompleted: Boolean
    ): Result<Unit> {
        val path = "users/$uid"
        return try {
            val currentUid = requireUserId()
            check(currentUid == uid) { "Refusing cross-user security update" }
            val safeMethod = lastLoginMethod.takeIf { it in InputValidators.ALLOWED_LOGIN_METHODS } ?: "GOOGLE"
            val payload = mutableMapOf<String, Any>(
                "faceEnrolled" to faceEnrolled,
                "faceLoginRequired" to faceLoginRequired,
                "screenShieldEnabled" to screenShieldEnabled,
                "lastLoginMethod" to safeMethod,
                "onboardingCompleted" to onboardingCompleted,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (faceSignatureHash != null) {
                payload["faceSignatureHash"] = faceSignatureHash.take(128)
            }
            withBoundedNetworkWrite {
                db.collection("users").document(uid).update(payload).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    open suspend fun appendSecurityLog(
        uid: String,
        eventType: String,
        status: String,
        details: String
    ): Result<Unit> {
        val logId = "log_${UUID.randomUUID().toString().replace("-", "").take(12)}"
        val path = "users/$uid/security_logs/$logId"
        return try {
            val currentUid = requireUserId()
            check(currentUid == uid)
            require(eventType in InputValidators.ALLOWED_SECURITY_EVENTS) { "Invalid security event type" }
            require(status in InputValidators.ALLOWED_SECURITY_STATUSES) { "Invalid security status" }
            withBoundedNetworkWrite {
                db.collection("users").document(uid).collection("security_logs").document(logId)
                    .set(
                        mapOf(
                            "eventType" to eventType,
                            "status" to status,
                            "deviceInfo" to SecurityVault.currentDeviceLabel(),
                            "details" to details.trim().take(290).ifBlank { eventType },
                            "createdAt" to FieldValue.serverTimestamp()
                        )
                    ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    /**
     * Permanently deletes the signed-in user's account and personal data:
     * 1. Invokes the `deleteUserAccount` Cloud Function (asia-south1) when deployed on Blaze.
     * 2. If Cloud Functions are not yet deployed on the sandbox project, executes client-side
     *    batch deletion of all owner-deletable subcollections (`addresses`, `cart`, `wishlist`,
     *    `ai_chat_messages`, `meta`), deletes `/users/{uid}`, and deletes the `FirebaseAuth` user.
     */
    suspend fun deleteAccountAndUserData(uid: String): Result<Unit> {
        val path = "users/$uid"
        return try {
            val currentUser = auth.currentUser ?: throw IllegalStateException("Not signed in.")
            check(currentUser.uid == uid) { "Refusing cross-user account deletion." }

            val cloudFunctionSucceeded = runCatching {
                withTimeout(20_000L) {
                    Firebase.functions("asia-south1")
                        .getHttpsCallable("deleteUserAccount")
                        .call(emptyMap<String, Any>())
                        .await()
                }
                true
            }.getOrDefault(false)

            if (!cloudFunctionSucceeded) {
                withBoundedNetworkWrite {
                    val userRef = db.collection("users").document(uid)
                    for (sub in listOf("addresses", "cart", "wishlist", "ai_chat_messages", "fcm_tokens")) {
                        val snap = userRef.collection(sub).get().await()
                        snap.documents.chunked(400).forEach { chunk ->
                            val batch = db.batch()
                            chunk.forEach { batch.delete(it.reference) }
                            batch.commit().await()
                        }
                    }
                    runCatching { userRef.collection("meta").document("clock_sync").delete().await() }
                    userRef.delete().await()
                    currentUser.delete().await()
                }
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            val msg = if (e.message?.contains("recent", ignoreCase = true) == true) {
                "For security, please sign out, sign back in with Google, and tap Delete Account again."
            } else {
                e.localizedMessage ?: "Could not complete account deletion. Please try again."
            }
            Result.failure(IllegalStateException(msg, e))
        }
    }

    // --- GEMINI AI CHAT PERSISTENCE & IN-APP CONTENT REPORTING ---

    suspend fun saveAiChatMessage(
        uid: String,
        messageId: String,
        sender: String,
        text: String,
        matchedProductIds: List<String> = emptyList(),
        sequenceOrder: Long = System.currentTimeMillis()
    ): Result<Unit> {
        val path = "users/$uid/ai_chat_messages/$messageId"
        return try {
            val currentUid = requireUserId()
            check(currentUid == uid) { "Refusing cross-user AI chat write" }
            require(InputValidators.isValidDocId(messageId)) { "Invalid message document ID" }
            require(sender == "USER" || sender == "ASSISTANT") { "Invalid chat sender" }
            val cleanText = text.trim().take(6000)
            require(cleanText.isNotEmpty()) { "Chat message text cannot be blank" }
            val safeProducts = matchedProductIds
                .map { it.trim() }
                .filter { InputValidators.isValidDocId(it) }
                .distinct()
                .take(8)
            val safeOrder = sequenceOrder.coerceIn(1L, 9_000_000_000_000L)

            withBoundedNetworkWrite {
                db.collection("users").document(uid)
                    .collection("ai_chat_messages").document(messageId)
                    .set(
                        mapOf(
                            "sender" to sender,
                            "text" to cleanText,
                            "matchedProductIds" to safeProducts,
                            "sequenceOrder" to safeOrder,
                            "createdAt" to FieldValue.serverTimestamp()
                        )
                    ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteAiChatMessage(uid: String, messageId: String): Result<Unit> {
        val path = "users/$uid/ai_chat_messages/$messageId"
        return try {
            val currentUid = requireUserId()
            check(currentUid == uid) { "Refusing cross-user AI chat delete" }
            if (!InputValidators.isValidDocId(messageId)) return Result.success(Unit)
            withBoundedNetworkWrite {
                db.collection("users").document(uid)
                    .collection("ai_chat_messages").document(messageId)
                    .delete()
                    .await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    suspend fun clearAiChatMessages(uid: String): Result<Unit> {
        val path = "users/$uid/ai_chat_messages"
        return try {
            val currentUid = requireUserId()
            check(currentUid == uid) { "Refusing cross-user AI chat clear" }
            withBoundedNetworkWrite {
                val snap = db.collection("users").document(uid)
                    .collection("ai_chat_messages")
                    .get()
                    .await()
                if (!snap.isEmpty) {
                    snap.documents.chunked(450).forEach { chunk ->
                        val batch = db.batch()
                        chunk.forEach { doc -> batch.delete(doc.reference) }
                        batch.commit().await()
                    }
                }
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    suspend fun reportAiResponse(
        uid: String,
        messageId: String,
        reason: String,
        details: String,
        assistantExcerpt: String
    ): Result<Unit> {
        val reportId = "rep_${UUID.randomUUID().toString().replace("-", "").take(12)}"
        val path = "ai_feedback_reports/$reportId"
        return try {
            val currentUid = requireUserId()
            check(currentUid == uid)
            val cleanReason = reason.trim().take(80).ifBlank { "Other" }
            val cleanDetails = details.trim().take(500)
            val cleanExcerpt = assistantExcerpt.trim().take(800)

            val wrotePrimary = runCatching {
                withBoundedNetworkWrite {
                    db.collection("ai_feedback_reports").document(reportId).set(
                        mapOf(
                            "userId" to uid,
                            "messageId" to messageId.take(128).ifBlank { "unknown" },
                            "reason" to cleanReason,
                            "details" to cleanDetails,
                            "assistantExcerpt" to cleanExcerpt,
                            "status" to "OPEN",
                            "createdAt" to FieldValue.serverTimestamp()
                        )
                    ).await()
                }
                true
            }.getOrDefault(false)

            if (!wrotePrimary) {
                // Fallback to `contacts` if `ai_feedback_reports` rule hasn't been deployed to sandbox yet
                val userEmail = auth.currentUser?.email ?: "feedback@mbinfoware.in"
                val userName = auth.currentUser?.displayName ?: "MB Customer"
                withBoundedNetworkWrite {
                    db.collection("contacts").document("msg_${reportId.takeLast(10)}").set(
                        mapOf(
                            "userId" to uid,
                            "name" to userName.take(100),
                            "email" to userEmail.take(160),
                            "phone" to "9426218263",
                            "subject" to "AI Report: $cleanReason".take(120),
                            "message" to "MsgID=$messageId | $cleanDetails | Excerpt: ${cleanExcerpt.take(400)}".take(1500),
                            "status" to "New",
                            "createdAt" to FieldValue.serverTimestamp()
                        )
                    ).await()
                }
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    // --- ADDRESSES ---

    open suspend fun addAddress(
        uid: String,
        label: String,
        recipientName: String,
        phone: String,
        street: String,
        city: String,
        pincode: String,
        setAsDefault: Boolean,
        existingAddresses: List<SavedAddress>
    ): Result<Unit> {
        val addressId = "addr_${UUID.randomUUID().toString().replace("-", "").take(10)}"
        val path = "users/$uid/addresses/$addressId"
        return try {
            val currentUid = requireUserId()
            check(currentUid == uid)
            val cleanLabel = label.trim().take(40).ifBlank { "Home" }
            val cleanRecipient = recipientName.trim().take(100)
            val cleanPhone = phone.trim().take(25)
            val cleanStreet = street.trim().take(240)
            val cleanCity = city.trim().take(80)
            val cleanPin = pincode.trim().take(12)
            require(
                InputValidators.isValidAddressInput(
                    recipientName = cleanRecipient,
                    phone = cleanPhone,
                    street = cleanStreet,
                    city = cleanCity,
                    pincode = cleanPin
                )
            ) {
                "Please fill all address fields completely."
            }

            val makeDefault = setAsDefault || existingAddresses.isEmpty()
            withBoundedNetworkWrite {
                val batch = db.batch()
                if (makeDefault) {
                    existingAddresses.filter { it.defaultAddress }.forEach { old ->
                        batch.update(
                            db.collection("users").document(uid).collection("addresses").document(old.id),
                            mapOf("defaultAddress" to false, "updatedAt" to FieldValue.serverTimestamp())
                        )
                    }
                }
                batch.set(
                    db.collection("users").document(uid).collection("addresses").document(addressId),
                    mapOf(
                        "label" to cleanLabel,
                        "recipientName" to cleanRecipient,
                        "phone" to cleanPhone,
                        "street" to cleanStreet,
                        "city" to cleanCity,
                        "pincode" to cleanPin,
                        "defaultAddress" to makeDefault,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
                batch.commit().await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateAddress(
        uid: String,
        addressId: String,
        label: String,
        recipientName: String,
        phone: String,
        street: String,
        city: String,
        pincode: String,
        setAsDefault: Boolean,
        existingAddresses: List<SavedAddress>
    ): Result<Unit> {
        val path = "users/$uid/addresses/$addressId"
        return try {
            val currentUid = requireUserId()
            check(currentUid == uid)
            require(InputValidators.isValidDocId(addressId)) { "Invalid address ID." }
            val cleanLabel = label.trim().take(40).ifBlank { "Home" }
            val cleanRecipient = recipientName.trim().take(100)
            val cleanPhone = phone.trim().take(25)
            val cleanStreet = street.trim().take(240)
            val cleanCity = city.trim().take(80)
            val cleanPin = pincode.trim().take(12)
            require(
                InputValidators.isValidAddressInput(
                    recipientName = cleanRecipient,
                    phone = cleanPhone,
                    street = cleanStreet,
                    city = cleanCity,
                    pincode = cleanPin
                )
            ) {
                "Please fill all address fields completely."
            }

            val onlyAddress = existingAddresses.size <= 1
            val makeDefault = setAsDefault || onlyAddress
            withBoundedNetworkWrite {
                val batch = db.batch()
                if (makeDefault) {
                    existingAddresses.filter { it.id != addressId && it.defaultAddress }.forEach { old ->
                        batch.update(
                            db.collection("users").document(uid).collection("addresses").document(old.id),
                            mapOf("defaultAddress" to false, "updatedAt" to FieldValue.serverTimestamp())
                        )
                    }
                }
                batch.update(
                    db.collection("users").document(uid).collection("addresses").document(addressId),
                    mapOf(
                        "label" to cleanLabel,
                        "recipientName" to cleanRecipient,
                        "phone" to cleanPhone,
                        "street" to cleanStreet,
                        "city" to cleanCity,
                        "pincode" to cleanPin,
                        "defaultAddress" to makeDefault,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
                batch.commit().await()
            }
            appendSecurityLog(uid, "PROFILE_UPDATED", "SUCCESS", "Updated saved delivery address ($cleanLabel)")
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun setDefaultAddress(uid: String, targetId: String, all: List<SavedAddress>): Result<Unit> {
        val path = "users/$uid/addresses/$targetId"
        return try {
            val currentUid = requireUserId()
            check(currentUid == uid)
            withBoundedNetworkWrite {
                val batch = db.batch()
                all.forEach { addr ->
                    val shouldBeDefault = addr.id == targetId
                    if (addr.defaultAddress != shouldBeDefault) {
                        batch.update(
                            db.collection("users").document(uid).collection("addresses").document(addr.id),
                            mapOf("defaultAddress" to shouldBeDefault, "updatedAt" to FieldValue.serverTimestamp())
                        )
                    }
                }
                batch.commit().await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteAddress(
        uid: String,
        addressId: String,
        existingAddresses: List<SavedAddress> = emptyList()
    ): Result<Unit> {
        val path = "users/$uid/addresses/$addressId"
        return try {
            val currentUid = requireUserId()
            check(currentUid == uid)
            val deleted = existingAddresses.firstOrNull { it.id == addressId }
            val fallback = existingAddresses.firstOrNull { it.id != addressId }
            withBoundedNetworkWrite {
                val batch = db.batch()
                batch.delete(db.collection("users").document(uid).collection("addresses").document(addressId))
                if (deleted?.defaultAddress == true && fallback != null && !fallback.defaultAddress) {
                    batch.update(
                        db.collection("users").document(uid).collection("addresses").document(fallback.id),
                        mapOf("defaultAddress" to true, "updatedAt" to FieldValue.serverTimestamp())
                    )
                }
                batch.commit().await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    // --- CART & WISHLIST ---

    suspend fun setCartQuantity(
        uid: String,
        product: Product,
        newQuantity: Long,
        @Suppress("UNUSED_PARAMETER") existsInCart: Boolean
    ): Result<Unit> {
        val path = "users/$uid/cart/${product.id}"
        return try {
            val currentUid = requireUserId()
            check(currentUid == uid)
            require(InputValidators.isValidDocId(product.id)) { "Invalid product ID." }
            val docRef = db.collection("users").document(uid).collection("cart").document(product.id)
            withBoundedNetworkWrite {
                if (newQuantity <= 0L) {
                    docRef.delete().await()
                } else {
                    require(product.stock > 0L) { "${product.name} is currently out of stock." }
                    val maxAllowed = minOf(InputValidators.MAX_ITEM_QUANTITY, product.stock)
                    val clampedQty = newQuantity.coerceIn(1L, maxAllowed)
                    val safePrice = product.price.coerceAtLeast(1L)
                    val safeMrp = maxOf(product.mrp, safePrice)
                    db.runTransaction { tx ->
                        val existingSnap = tx.get(docRef)
                        val primaryImg = product.primaryImageUrl
                        if (existingSnap.exists()) {
                            val updateMap = mutableMapOf<String, Any>(
                                "quantity" to clampedQty,
                                "price" to safePrice,
                                "mrp" to safeMrp,
                                "updatedAt" to FieldValue.serverTimestamp()
                            )
                            if (primaryImg.isNotBlank()) {
                                updateMap["imageUrl"] = primaryImg
                            }
                            tx.update(docRef, updateMap)
                        } else {
                            val createMap = mutableMapOf<String, Any>(
                                "productId" to product.id,
                                "productName" to product.name.trim().take(120).ifBlank { "Product" },
                                "category" to product.category.trim().take(40).ifBlank { "Printers" },
                                "imageKey" to product.imageKey.trim().take(60).ifBlank { "canon_printer" },
                                "price" to safePrice,
                                "mrp" to safeMrp,
                                "quantity" to clampedQty,
                                "createdAt" to FieldValue.serverTimestamp(),
                                "updatedAt" to FieldValue.serverTimestamp()
                            )
                            if (primaryImg.isNotBlank()) {
                                createMap["imageUrl"] = primaryImg
                            }
                            tx.set(docRef, createMap)
                        }
                        null
                    }.await()
                }
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun toggleWishlist(uid: String, productId: String, currentlySaved: Boolean): Result<Unit> {
        val path = "users/$uid/wishlist/$productId"
        return try {
            val currentUid = requireUserId()
            check(currentUid == uid)
            val docRef = db.collection("users").document(uid).collection("wishlist").document(productId)
            withBoundedNetworkWrite {
                if (currentlySaved) {
                    docRef.delete().await()
                } else {
                    docRef.set(
                        mapOf(
                            "productId" to productId,
                            "createdAt" to FieldValue.serverTimestamp()
                        )
                    ).await()
                }
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    // --- SERVER-VERIFIED ORDER PLACEMENT & CANCELLATION ---

    open suspend fun placeOrder(
        uid: String,
        cartItems: List<CartEntry>,
        customerName: String,
        customerEmail: String,
        customerPhone: String,
        customerAddress: String,
        customerCity: String,
        customerPincode: String,
        paymentMethod: String,
        deliveryNote: String,
        customerGstin: String = "",
        idempotencyKey: String = "",
        liveCatalog: List<Product> = emptyList(),
        serviceAreaConfig: ServiceAreaConfig = ServiceAreaConfig.DEFAULT
    ): Result<OrderRecord> {
        val shortCode = (idempotencyKey.replace(Regex("[^a-zA-Z0-9]"), "").takeIf { it.length >= 6 }
            ?: UUID.randomUUID().toString().replace("-", ""))
            .uppercase(Locale.ROOT)
            .take(8)
        val orderId = "ord_${shortCode.lowercase(Locale.ROOT)}"
        val orderNumber = "ORD-$shortCode"
        val path = "orders/$orderId"
        return try {
            val currentUid = requireUserId()
            check(currentUid == uid)
            require(cartItems.isNotEmpty()) { "Your cart is empty." }
            require(cartItems.size <= InputValidators.MAX_CART_DISTINCT_ITEMS) {
                "Too many distinct items in one order. Please split into two orders."
            }
            require(serviceAreaConfig.isPincodeOrderable(customerPincode)) {
                "Delivery to pincode ${customerPincode.trim()} is not currently active. ${serviceAreaConfig.serviceSummaryBanner}"
            }
            val cleanGstin = customerGstin.trim().uppercase(Locale.ROOT)
            require(
                InputValidators.isValidCheckoutInput(
                    customerName = customerName,
                    customerEmail = customerEmail,
                    customerPhone = customerPhone,
                    customerAddress = customerAddress,
                    customerCity = customerCity,
                    customerPincode = customerPincode,
                    paymentMethod = paymentMethod,
                    customerGstin = cleanGstin,
                    serviceAreaConfig = serviceAreaConfig
                )
            ) {
                "Please enter valid delivery details, phone number, email, and GSTIN (if provided)."
            }

            // 1. Primary path: invoke authoritative Mumbai (`asia-south1`) Cloud Function so live
            //    catalog prices are enforced server-side and inventory stock decrements atomically.
            val cloudOutcome = tryPlaceOrderViaCloudFunction(
                uid = uid,
                cartItems = cartItems,
                customerName = customerName,
                customerEmail = customerEmail,
                customerPhone = customerPhone,
                customerAddress = customerAddress,
                customerCity = customerCity,
                customerPincode = customerPincode,
                deliveryNote = deliveryNote,
                customerGstin = cleanGstin,
                idempotencyKey = shortCode.lowercase(Locale.ROOT)
            )
            when (cloudOutcome) {
                is CloudCheckoutOutcome.Confirmed -> {
                    return Result.success(cloudOutcome.order)
                }
                is CloudCheckoutOutcome.AmbiguousFailure -> {
                    // Server may have committed the order right as the client timed out or lost connection
                    val existingNow = fetchExistingPlacedOrderOrNull(orderId, uid)
                    if (existingNow != null) return Result.success(existingNow)
                    kotlinx.coroutines.delay(700L)
                    val existingRetry = fetchExistingPlacedOrderOrNull(orderId, uid)
                    if (existingRetry != null) return Result.success(existingRetry)
                }
                CloudCheckoutOutcome.FunctionUnavailable -> Unit
            }

            // 2. Sandbox fallback (when Cloud Functions are not yet deployed on Spark/AI Studio):
            //    verify against live streamed catalog & seeds and commit atomically via WriteBatch
            //    (avoiding tx.get() on non-existent order/product docs where resource == null fails read rules).
            val placedRecord = try {
                executeClientVerifiedOrderBatch(
                    uid = uid,
                    orderId = orderId,
                    orderNumber = orderNumber,
                    cartItems = cartItems,
                    liveCatalog = liveCatalog,
                    customerName = customerName,
                    customerEmail = customerEmail,
                    customerPhone = customerPhone,
                    customerAddress = customerAddress,
                    customerCity = customerCity,
                    customerPincode = customerPincode,
                    paymentMethod = paymentMethod,
                    deliveryNote = deliveryNote,
                    cleanGstin = cleanGstin,
                    includeTopLevelGstinField = true
                )
            } catch (e: FirebaseFirestoreException) {
                if (e.code == FirebaseFirestoreException.Code.PERMISSION_DENIED) {
                    val alreadyCreatedByServer = fetchExistingPlacedOrderOrNull(orderId, uid)
                    if (alreadyCreatedByServer != null) {
                        return Result.success(alreadyCreatedByServer)
                    }
                }
                if (cleanGstin.isNotBlank() && e.code == FirebaseFirestoreException.Code.PERMISSION_DENIED) {
                    val fallbackNote = buildString {
                        append("Buyer GSTIN: $cleanGstin")
                        if (deliveryNote.isNotBlank()) append(" • ${deliveryNote.trim()}")
                    }
                    executeClientVerifiedOrderBatch(
                        uid = uid,
                        orderId = orderId,
                        orderNumber = orderNumber,
                        cartItems = cartItems,
                        liveCatalog = liveCatalog,
                        customerName = customerName,
                        customerEmail = customerEmail,
                        customerPhone = customerPhone,
                        customerAddress = customerAddress,
                        customerCity = customerCity,
                        customerPincode = customerPincode,
                        paymentMethod = paymentMethod,
                        deliveryNote = fallbackNote,
                        cleanGstin = cleanGstin,
                        includeTopLevelGstinField = false
                    )
                } else {
                    throw e
                }
            }

            Result.success(placedRecord)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    private suspend fun executeClientVerifiedOrderBatch(
        uid: String,
        orderId: String,
        orderNumber: String,
        cartItems: List<CartEntry>,
        liveCatalog: List<Product>,
        customerName: String,
        customerEmail: String,
        customerPhone: String,
        customerAddress: String,
        customerCity: String,
        customerPincode: String,
        paymentMethod: String,
        deliveryNote: String,
        cleanGstin: String,
        includeTopLevelGstinField: Boolean
    ): OrderRecord {
        val verifiedCart = cartItems.map { item ->
            val liveProd = liveCatalog.firstOrNull { it.id == item.productId }
            if (liveProd != null) {
                require(liveProd.active) { "${liveProd.name} is no longer available." }
                require(liveProd.stock >= item.quantity) {
                    "Only ${liveProd.stock} unit(s) left in stock for ${liveProd.name}."
                }
                item.copy(
                    productName = liveProd.name.ifBlank { item.productName },
                    category = liveProd.category.ifBlank { item.category },
                    price = liveProd.price.coerceAtLeast(1L),
                    mrp = maxOf(liveProd.mrp, liveProd.price)
                )
            } else {
                val seed = DefaultCatalogSeeds.products.firstOrNull { it.id == item.productId }
                if (seed != null) {
                    require(seed.stock >= item.quantity) {
                        "Only ${seed.stock} unit(s) left in stock for ${seed.name}."
                    }
                    item.copy(price = seed.price, mrp = seed.mrp)
                } else {
                    item
                }
            }
        }

        val totals = InputValidators.calculateOrderTotals(verifiedCart)
        require(totals.subtotal in 1L..InputValidators.MAX_ORDER_SUBTOTAL) {
            "Order amount is out of allowed range."
        }
        require(totals.itemsCount in 1L..InputValidators.MAX_ORDER_ITEMS_COUNT) {
            "Total item count exceeds the 500-unit per-order limit."
        }

        val itemsSummary = verifiedCart.joinToString(", ") { "${it.productName} x${it.quantity}" }.take(390)
        val orderMap = mutableMapOf<String, Any>(
            "userId" to uid,
            "orderNumber" to orderNumber,
            "status" to "Placed",
            "paymentMethod" to paymentMethod,
            "subtotal" to totals.subtotal,
            "gst" to totals.gst,
            "shipping" to totals.shipping,
            "total" to totals.total,
            "itemsCount" to totals.itemsCount,
            "itemsSummary" to itemsSummary,
            "customerName" to customerName.trim().take(100),
            "customerEmail" to customerEmail.trim().take(160),
            "customerPhone" to customerPhone.trim().take(25),
            "customerAddress" to customerAddress.trim().take(260),
            "customerCity" to customerCity.trim().take(80),
            "customerPincode" to customerPincode.trim().take(12),
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp()
        )
        if (deliveryNote.isNotBlank()) {
            orderMap["deliveryNote"] = deliveryNote.trim().take(200)
        }
        if (includeTopLevelGstinField && cleanGstin.isNotBlank()) {
            orderMap["customerGstin"] = cleanGstin
        }

        withBoundedNetworkWrite {
            val batch = db.batch()
            val orderRef = db.collection("orders").document(orderId)
            batch.set(orderRef, orderMap)

            verifiedCart.forEachIndexed { idx, item ->
                val itemRef = orderRef.collection("items").document("item_${idx + 1}")
                batch.set(
                    itemRef,
                    mapOf(
                        "userId" to uid,
                        "orderId" to orderId,
                        "productId" to item.productId,
                        "productName" to item.productName.take(120),
                        "category" to item.category.take(40),
                        "price" to item.price,
                        "quantity" to item.quantity,
                        "createdAt" to FieldValue.serverTimestamp()
                    )
                )
                batch.delete(db.collection("users").document(uid).collection("cart").document(item.productId))
            }
            batch.commit().await()
        }

        return OrderRecord(
            id = orderId,
            userId = uid,
            orderNumber = orderNumber,
            status = "Placed",
            paymentMethod = paymentMethod,
            deliveryNote = deliveryNote.ifBlank { null },
            customerGstin = cleanGstin.ifBlank { null },
            subtotal = totals.subtotal,
            gst = totals.gst,
            shipping = totals.shipping,
            total = totals.total,
            itemsCount = totals.itemsCount,
            itemsSummary = itemsSummary,
            customerName = customerName.trim(),
            customerEmail = customerEmail.trim(),
            customerPhone = customerPhone.trim(),
            customerAddress = customerAddress.trim(),
            customerCity = customerCity.trim(),
            customerPincode = customerPincode.trim()
        )
    }

    private sealed interface CloudCheckoutOutcome {
        data class Confirmed(val order: OrderRecord) : CloudCheckoutOutcome
        data object FunctionUnavailable : CloudCheckoutOutcome
        data class AmbiguousFailure(val cause: Throwable?) : CloudCheckoutOutcome
    }

    private suspend fun fetchExistingPlacedOrderOrNull(orderId: String, expectedUid: String): OrderRecord? {
        return runCatching {
            val snap = withTimeout(6_000L) {
                db.collection("orders").document(orderId).get().await()
            }
            if (snap.exists() && snap.getString("userId") == expectedUid) {
                snap.safeToObject(OrderRecord::class.java)?.let {
                    if (it.id.isBlank()) it.copy(id = snap.id) else it
                }
            } else {
                null
            }
        }.getOrNull()
    }

    private suspend fun tryPlaceOrderViaCloudFunction(
        uid: String,
        cartItems: List<CartEntry>,
        customerName: String,
        customerEmail: String,
        customerPhone: String,
        customerAddress: String,
        customerCity: String,
        customerPincode: String,
        deliveryNote: String,
        customerGstin: String,
        idempotencyKey: String
    ): CloudCheckoutOutcome {
        return try {
            val payload = hashMapOf<String, Any>(
                "items" to cartItems.map { mapOf("productId" to it.productId, "quantity" to it.quantity) },
                "customerName" to customerName.trim(),
                "customerEmail" to customerEmail.trim(),
                "customerPhone" to customerPhone.trim(),
                "customerAddress" to customerAddress.trim(),
                "customerCity" to customerCity.trim(),
                "customerPincode" to customerPincode.trim(),
                "deliveryNote" to deliveryNote.trim(),
                "customerGstin" to customerGstin,
                "idempotencyKey" to idempotencyKey
            )
            val raw = withTimeout(25_000L) {
                Firebase.functions("asia-south1")
                    .getHttpsCallable("placeOrder")
                    .call(payload)
                    .await()
                    .data
            }
            val map = raw as? Map<*, *> ?: return CloudCheckoutOutcome.AmbiguousFailure(null)
            CloudCheckoutOutcome.Confirmed(
                OrderRecord(
                    id = (map["orderId"] as? String).orEmpty().ifBlank { "ord_$idempotencyKey" },
                    userId = uid,
                    orderNumber = (map["orderNumber"] as? String).orEmpty().ifBlank { "ORD-${idempotencyKey.uppercase(Locale.ROOT)}" },
                    status = (map["status"] as? String) ?: "Placed",
                    paymentMethod = (map["paymentMethod"] as? String) ?: InputValidators.PAYMENT_CASH_ON_DELIVERY,
                    deliveryNote = (map["deliveryNote"] as? String)?.takeIf { it.isNotBlank() },
                    customerGstin = (map["customerGstin"] as? String)?.takeIf { it.isNotBlank() },
                    subtotal = (map["subtotal"] as? Number)?.toLong() ?: 0L,
                    gst = (map["gst"] as? Number)?.toLong() ?: 0L,
                    shipping = (map["shipping"] as? Number)?.toLong() ?: 0L,
                    total = (map["total"] as? Number)?.toLong() ?: 0L,
                    itemsCount = (map["itemsCount"] as? Number)?.toLong() ?: 0L,
                    itemsSummary = (map["itemsSummary"] as? String).orEmpty(),
                    customerName = customerName.trim(),
                    customerEmail = customerEmail.trim(),
                    customerPhone = customerPhone.trim(),
                    customerAddress = customerAddress.trim(),
                    customerCity = customerCity.trim(),
                    customerPincode = customerPincode.trim()
                )
            )
        } catch (e: CancellationException) {
            if (e !is TimeoutCancellationException) throw e
            CloudCheckoutOutcome.AmbiguousFailure(e)
        } catch (e: FirebaseFunctionsException) {
            when (e.code) {
                FirebaseFunctionsException.Code.INVALID_ARGUMENT,
                FirebaseFunctionsException.Code.RESOURCE_EXHAUSTED,
                FirebaseFunctionsException.Code.UNAUTHENTICATED,
                FirebaseFunctionsException.Code.PERMISSION_DENIED,
                FirebaseFunctionsException.Code.OUT_OF_RANGE ->
                    throw IllegalStateException(e.message ?: "Order validation failed.", e)
                FirebaseFunctionsException.Code.FAILED_PRECONDITION -> {
                    val msg = e.message.orEmpty()
                    if (msg.contains("stock", ignoreCase = true) ||
                        msg.contains("no longer available", ignoreCase = true) ||
                        msg.contains("pincode", ignoreCase = true) ||
                        msg.contains("delivery", ignoreCase = true)
                    ) {
                        throw IllegalStateException(msg, e)
                    }
                    CloudCheckoutOutcome.AmbiguousFailure(e)
                }
                FirebaseFunctionsException.Code.NOT_FOUND,
                FirebaseFunctionsException.Code.UNIMPLEMENTED -> CloudCheckoutOutcome.FunctionUnavailable
                else -> CloudCheckoutOutcome.AmbiguousFailure(e)
            }
        } catch (e: Exception) {
            CloudCheckoutOutcome.AmbiguousFailure(e)
        }
    }

    open suspend fun cancelOrderByOwner(orderId: String): Result<Unit> {
        val path = "orders/$orderId"
        return try {
            requireUserId()
            val cancelledOnServer = runCatching {
                withTimeout(10_000L) {
                    Firebase.functions("asia-south1")
                        .getHttpsCallable("cancelOrder")
                        .call(mapOf("orderId" to orderId))
                        .await()
                }
                true
            }.getOrDefault(false)

            if (!cancelledOnServer) {
                withBoundedNetworkWrite {
                    db.collection("orders").document(orderId).update(
                        mapOf(
                            "status" to "Cancelled",
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    ).await()
                }
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    // --- QUOTES, STORE SETTINGS & CONTACTS ---

    open fun observeServiceAreaConfig(): Flow<ServiceAreaConfig> = flow {
        emitAll(
            db.collection("store_settings")
                .document("service_areas")
                .snapshots()
                .map { snap ->
                    if (snap.exists()) {
                        snap.safeToObject(ServiceAreaConfig::class.java) ?: ServiceAreaConfig.DEFAULT
                    } else {
                        ServiceAreaConfig.DEFAULT
                    }
                }
                .catch { emit(ServiceAreaConfig.DEFAULT) }
        )
    }

    open suspend fun createQuoteRequest(
        uid: String,
        product: Product,
        customerName: String,
        email: String,
        phone: String,
        quantity: Long,
        notes: String
    ): Result<Unit> {
        val quoteId = "qt_${UUID.randomUUID().toString().replace("-", "").take(10)}"
        val path = "quotes/$quoteId"
        return try {
            val currentUid = requireUserId()
            check(currentUid == uid)
            val clampedQty = quantity.coerceIn(1L, 5000L)
            require(InputValidators.isValidDocId(product.id)) { "Invalid product ID." }
            require(InputValidators.isValidQuoteInput(customerName, email, phone, clampedQty)) {
                "Please enter your name, a valid email, and phone number."
            }
            val basePayload = mutableMapOf<String, Any>(
                "userId" to uid,
                "productId" to product.id,
                "productName" to product.name.take(120),
                "customerName" to customerName.trim().take(100),
                "email" to email.trim().take(160),
                "phone" to phone.trim().take(25),
                "quantity" to clampedQty,
                "status" to "Pending follow-up",
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (notes.isNotBlank()) {
                basePayload["notes"] = notes.trim().take(800)
            }

            try {
                withBoundedNetworkWrite {
                    db.collection("quotes").document(quoteId).set(basePayload).await()
                }
            } catch (e: FirebaseFirestoreException) {
                if (e.code != FirebaseFirestoreException.Code.PERMISSION_DENIED) throw e
                basePayload["status"] = "Pending"
                withBoundedNetworkWrite {
                    db.collection("quotes").document(quoteId).set(basePayload).await()
                }
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    open suspend fun acceptQuoteOffer(uid: String, quoteId: String): Result<Unit> {
        val path = "quotes/$quoteId"
        return try {
            val currentUid = requireUserId()
            check(currentUid == uid)
            require(InputValidators.isValidDocId(quoteId)) { "Invalid quote ID." }
            withBoundedNetworkWrite {
                db.collection("quotes").document(quoteId).update(
                    mapOf(
                        "status" to "Accepted",
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    open suspend fun syncFcmToken(uid: String): Result<Unit> {
        if (uid.isBlank()) return Result.success(Unit)
        return try {
            val currentUid = auth.currentUser?.uid ?: return Result.success(Unit)
            if (currentUid != uid) return Result.success(Unit)
            @Suppress("DEPRECATION")
            val token = withTimeout(8_000L) {
                FirebaseMessaging.getInstance().token.await()
            }
            if (token.length < 20) return Result.success(Unit)
            val tokenId = "tok_${SecurityVault.sha256Hex(token).take(24)}"
            withBoundedNetworkWrite {
                db.collection("users")
                    .document(uid)
                    .collection("fcm_tokens")
                    .document(tokenId)
                    .set(
                        mapOf(
                            "token" to token,
                            "platform" to "ANDROID",
                            "deviceLabel" to SecurityVault.currentDeviceLabel().take(120),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                    .await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            if (e !is TimeoutCancellationException) throw e
            Result.success(Unit)
        } catch (_: Exception) {
            // Non-blocking best-effort token registration (e.g. if sandbox rules not yet redeployed)
            Result.success(Unit)
        }
    }

    open fun observeStoreContactSettings(): Flow<StoreContactSettings> = flow {
        emitAll(
            db.collection("store_settings")
                .document("general")
                .snapshots()
                .map { snap ->
                    if (snap.exists()) {
                        snap.safeToObject(StoreContactSettings::class.java) ?: StoreContactSettings()
                    } else {
                        StoreContactSettings()
                    }
                }
                .catch { emit(StoreContactSettings()) }
        )
    }

    suspend fun createContactInquiry(
        uid: String,
        name: String,
        email: String,
        phone: String,
        subject: String,
        message: String
    ): Result<Unit> {
        val contactId = "msg_${UUID.randomUUID().toString().replace("-", "").take(10)}"
        val path = "contacts/$contactId"
        return try {
            val currentUid = requireUserId()
            check(currentUid == uid)
            require(InputValidators.isValidContactInput(name, email, phone, subject, message)) {
                "Please enter valid contact details, topic, and message."
            }
            withBoundedNetworkWrite {
                db.collection("contacts").document(contactId).set(
                    mapOf(
                        "userId" to uid,
                        "name" to name.trim().take(100),
                        "email" to email.trim().take(160),
                        "phone" to phone.trim().take(25),
                        "subject" to subject.trim().take(120),
                        "message" to message.trim().take(1500),
                        "status" to "New",
                        "createdAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    // --- CUSTOMER PRODUCT REVIEWS (/products/{productId}/reviews/{uid}) ---

    open fun observeProductReviews(uid: String, productId: String): Flow<List<ProductReview>> = flow {
        require(InputValidators.isValidDocId(productId)) { "Invalid product ID." }
        val path = "products/$productId/reviews"
        emitAll(
            db.collection("products").document(productId).collection("reviews")
                .limit(50)
                .snapshots()
                .map { snap ->
                    snap.documents
                        .mapNotNull { it.safeToObject(ProductReview::class.java) }
                        .sortedByDescending { it.updatedAt?.seconds ?: it.createdAt?.seconds ?: 0L }
                }
                .catch { error ->
                    val fsErr = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (fsErr == null && error is CancellationException) throw error
                    if (uid.isBlank() && fsErr?.code == FirebaseFirestoreException.Code.PERMISSION_DENIED) {
                        emit(emptyList())
                    } else {
                        if (fsErr != null && uid.isNotBlank() && auth.currentUser?.uid == uid) {
                            handleFirestoreError(fsErr, OperationType.LIST, path)
                        }
                        throw error
                    }
                }
        )
    }

    suspend fun submitProductReview(
        uid: String,
        productId: String,
        authorName: String,
        rating: Long,
        comment: String,
        verifiedBuyer: Boolean
    ): Result<Unit> {
        val path = "products/$productId/reviews/$uid"
        return try {
            val currentUid = requireUserId()
            check(currentUid == uid)
            require(InputValidators.isValidDocId(productId)) { "Invalid product ID." }
            val cleanName = formatPublicAuthorName(authorName)
            val cleanComment = comment.trim().take(600)
            require(InputValidators.isValidReviewInput(cleanName, rating, cleanComment)) {
                "Please select 1 to 5 stars and write at least 3 characters."
            }
            val reviewRef = db.collection("products").document(productId).collection("reviews").document(uid)
            withBoundedNetworkWrite {
                db.runTransaction { tx ->
                    val existingSnap = tx.get(reviewRef)
                    if (existingSnap.exists()) {
                        tx.update(
                            reviewRef,
                            mapOf(
                                "authorName" to cleanName,
                                "rating" to rating,
                                "comment" to cleanComment,
                                "verifiedBuyer" to verifiedBuyer,
                                "updatedAt" to FieldValue.serverTimestamp()
                            )
                        )
                    } else {
                        tx.set(
                            reviewRef,
                            mapOf(
                                "productId" to productId,
                                "userId" to uid,
                                "authorName" to cleanName,
                                "rating" to rating,
                                "comment" to cleanComment,
                                "verifiedBuyer" to verifiedBuyer,
                                "createdAt" to FieldValue.serverTimestamp(),
                                "updatedAt" to FieldValue.serverTimestamp()
                            )
                        )
                    }
                    null
                }.await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteProductReview(uid: String, productId: String): Result<Unit> {
        val path = "products/$productId/reviews/$uid"
        return try {
            val currentUid = requireUserId()
            check(currentUid == uid)
            require(InputValidators.isValidDocId(productId)) { "Invalid product ID." }
            withBoundedNetworkWrite {
                db.collection("products").document(productId).collection("reviews").document(uid).delete().await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    open suspend fun seedCatalogIfBootstrapAdmin(): Result<Unit> {
        val user = auth.currentUser ?: return Result.success(Unit)
        val isBootstrapAdmin = user.isEmailVerified &&
            user.email?.equals(BusinessInfo.BOOTSTRAP_ADMIN_EMAIL, ignoreCase = true) == true
        if (!isBootstrapAdmin) return Result.success(Unit)

        return try {
            withBoundedNetworkWrite {
                val existing = db.collection("products").limit(1).get().await()
                if (!existing.isEmpty) return@withBoundedNetworkWrite
                val batch = db.batch()
                DefaultCatalogSeeds.products.forEach { p ->
                    val tokens = buildProductSearchTokens(p.name, p.sku, p.category, p.shortSpec, p.brand)
                    val docRef = db.collection("products").document(p.id)
                    batch.set(
                        docRef,
                        mapOf(
                            "name" to p.name,
                            "nameLower" to p.name.lowercase(Locale.ROOT),
                            "brand" to p.brand,
                            "sku" to p.sku,
                            "category" to p.category,
                            "price" to p.price,
                            "mrp" to p.mrp,
                            "stock" to p.stock,
                            "shortSpec" to p.shortSpec,
                            "dispatchLabel" to p.dispatchLabel,
                            "description" to p.description,
                            "longDescription" to p.longDescription,
                            "imageKey" to p.imageKey,
                            "imageUrls" to p.imageUrls.take(8),
                            "galleryImageKeys" to p.galleryImageKeys.take(8),
                            "hsnCode" to p.hsnCode,
                            "featured" to p.featured,
                            "active" to p.active,
                            "rating" to p.rating,
                            "reviewCount" to p.reviewCount,
                            "specs" to p.specs.take(20),
                            "technicalSpecs" to p.technicalSpecs.take(24),
                            "inTheBox" to p.inTheBox.take(12),
                            "warrantySummary" to p.warrantySummary.take(300),
                            "searchTokens" to tokens.take(30),
                            "createdAt" to FieldValue.serverTimestamp(),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                }
                batch.commit().await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, "products")
            Result.failure(e)
        }
    }

    companion object {
        const val DEFAULT_WRITE_TIMEOUT_MS: Long = 15_000L
        const val MAX_CATALOG_STREAM_ITEMS: Long = 150L
        const val MAX_CHAT_HISTORY_STREAM_ITEMS: Long = 80L

        /**
         * Privacy-friendly display name for public reviews (e.g. "Rajesh Patel" -> "Rajesh P.").
         */
        internal fun formatPublicAuthorName(raw: String): String {
            val parts = raw.trim().split(Regex("\\s+")).filter { it.isNotBlank() }
            return when {
                parts.isEmpty() -> "Customer"
                parts.size == 1 -> parts[0].take(40)
                else -> "${parts.first().take(30)} ${parts.last().first().uppercaseChar()}."
            }
        }
    }
}
