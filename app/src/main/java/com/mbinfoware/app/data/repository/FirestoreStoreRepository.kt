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
import com.mbinfoware.app.data.model.ServiceTicket
import com.mbinfoware.app.data.model.UserProfile
import com.mbinfoware.app.data.model.WishlistEntry
import com.mbinfoware.app.data.model.buildProductSearchTokens
import com.mbinfoware.app.security.SecurityVault
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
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

/**
 * Cloud Firestore repository enforcing named database initialization, zero-trust auth scoping,
 * server timestamps, and structured JSON error reporting.
 */
class FirestoreStoreRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireUserId(): String {
        return auth.currentUser?.uid?.takeIf { it.isNotBlank() }
            ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")
    }

    private fun <T> Flow<T>.logAndRethrowFirestoreErrors(uid: String, operationType: OperationType, path: String): Flow<T> =
        catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            val exceptionToLog = firestoreError ?: (error as? Exception)
            if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                handleFirestoreError(exceptionToLog, operationType, path)
            }
            throw error
        }

    // --- REALTIME OBSERVATION STREAMS ---

    fun observeProducts(uid: String): Flow<List<Product>> = flow {
        val query = db.collection("products").whereEqualTo("active", true)
        emitAll(
            query.snapshots()
                .map { snapshot ->
                    snapshot.toObjects(Product::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.featured }
                }
                .logAndRethrowFirestoreErrors(uid, OperationType.LIST, "products")
        )
    }

    /**
     * Real-time Firestore query stream supporting category filtering (`whereEqualTo`),
     * lowercase name prefix range search (`whereGreaterThanOrEqualTo` + `whereLessThanOrEqualTo` + `orderBy`),
     * and tokenized search (`whereArrayContains("searchTokens", token)`).
     *
     * Every query includes `whereEqualTo("active", true)` to stay strictly aligned with `firestore.rules`.
     * If a multi-field composite index is not yet provisioned (`FAILED_PRECONDITION`), automatically
     * degrades to a zero-composite-index Firestore `.snapshots()` query (active + optional category)
     * with live stream filtering so real-time search remains uninterrupted.
     */
    fun searchProductsRealtime(
        uid: String,
        category: String,
        rawQuery: String
    ): Flow<ProductSearchSnapshot> = flow {
        val cleanCategory = category.trim().takeIf { it.isNotEmpty() && !it.equals("All", ignoreCase = true) }
        val cleanQuery = rawQuery.trim().lowercase(Locale.ROOT)
        val queryWords = cleanQuery.split(Regex("[^a-z0-9]+")).filter { it.isNotBlank() }

        val primarySpec: Triple<Query, ProductQueryStrategy, String> = when {
            cleanQuery.isEmpty() && cleanCategory == null -> Triple(
                db.collection("products").whereEqualTo("active", true),
                ProductQueryStrategy.ALL_ACTIVE,
                "Live Firestore • All Active Products"
            )

            cleanQuery.isEmpty() && cleanCategory != null -> Triple(
                db.collection("products")
                    .whereEqualTo("active", true)
                    .whereEqualTo("category", cleanCategory),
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
                q = q.whereArrayContains("searchTokens", primaryToken)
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
            val fallbackLabel = buildString {
                append("Live Firestore Stream")
                if (cleanCategory != null) append(" • $cleanCategory")
                if (rawQuery.isNotBlank()) append(" • \"${rawQuery.trim()}\"")
            }
            emitAll(
                baseQuery.snapshots()
                    .map { snap ->
                        val items = snap.toObjects(Product::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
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
                    .logAndRethrowFirestoreErrors(uid, OperationType.LIST, "products")
            )
        }

        val primaryStream: Flow<ProductSearchSnapshot> = primaryQuery.snapshots()
            .map { snap ->
                val items = snap.toObjects(Product::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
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
                if (firestoreError?.code == FirebaseFirestoreException.Code.FAILED_PRECONDITION) {
                    if (auth.currentUser?.uid == uid) {
                        handleFirestoreError(firestoreError, OperationType.LIST, "products")
                    }
                    emitAll(fallbackStream)
                } else {
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, "products")
                    }
                    throw error
                }
            }

        emitAll(primaryStream)
    }

    fun observeUserProfile(uid: String): Flow<UserProfile?> = flow {
        val path = "users/$uid"
        emitAll(
            db.collection("users").document(uid)
                .snapshots()
                .map { snapshot ->
                    if (snapshot.exists()) {
                        snapshot.toObject(UserProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    } else {
                        null
                    }
                }
                .logAndRethrowFirestoreErrors(uid, OperationType.GET, path)
        )
    }

    fun observeAddresses(uid: String): Flow<List<SavedAddress>> = flow {
        val path = "users/$uid/addresses"
        emitAll(
            db.collection("users").document(uid).collection("addresses")
                .snapshots()
                .map { snap ->
                    snap.toObjects(SavedAddress::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.defaultAddress }
                }
                .logAndRethrowFirestoreErrors(uid, OperationType.LIST, path)
        )
    }

    fun observeCart(uid: String): Flow<List<CartEntry>> = flow {
        val path = "users/$uid/cart"
        emitAll(
            db.collection("users").document(uid).collection("cart")
                .snapshots()
                .map { snap ->
                    snap.toObjects(CartEntry::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedBy { it.createdAt?.seconds ?: 0L }
                }
                .logAndRethrowFirestoreErrors(uid, OperationType.LIST, path)
        )
    }

    fun observeWishlist(uid: String): Flow<Set<String>> = flow {
        val path = "users/$uid/wishlist"
        emitAll(
            db.collection("users").document(uid).collection("wishlist")
                .snapshots()
                .map { snap ->
                    snap.toObjects(WishlistEntry::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .map { it.productId }
                        .toSet()
                }
                .logAndRethrowFirestoreErrors(uid, OperationType.LIST, path)
        )
    }

    fun observeSecurityLogs(uid: String): Flow<List<SecurityAuditLog>> = flow {
        val path = "users/$uid/security_logs"
        emitAll(
            db.collection("users").document(uid).collection("security_logs")
                .snapshots()
                .map { snap ->
                    snap.toObjects(SecurityAuditLog::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.createdAt?.seconds ?: 0L }
                }
                .logAndRethrowFirestoreErrors(uid, OperationType.LIST, path)
        )
    }

    fun observeAiChatMessages(uid: String): Flow<List<AiChatMessageRecord>> = flow {
        val path = "users/$uid/ai_chat_messages"
        emitAll(
            db.collection("users").document(uid).collection("ai_chat_messages")
                .snapshots()
                .map { snap ->
                    snap.toObjects(AiChatMessageRecord::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedWith(
                            compareBy<AiChatMessageRecord> { it.sequenceOrder }
                                .thenBy { it.createdAt?.seconds ?: 0L }
                                .thenBy { it.createdAt?.nanoseconds ?: 0 }
                        )
                }
                .logAndRethrowFirestoreErrors(uid, OperationType.LIST, path)
        )
    }

    fun observeOrders(uid: String): Flow<List<OrderRecord>> = flow {
        val query = db.collection("orders").whereEqualTo("userId", uid)
        emitAll(
            query.snapshots()
                .map { snap ->
                    snap.toObjects(OrderRecord::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.createdAt?.seconds ?: 0L }
                }
                .logAndRethrowFirestoreErrors(uid, OperationType.LIST, "orders")
        )
    }

    fun observeServiceTickets(uid: String): Flow<List<ServiceTicket>> = flow {
        val query = db.collection("service_tickets").whereEqualTo("userId", uid)
        emitAll(
            query.snapshots()
                .map { snap ->
                    snap.toObjects(ServiceTicket::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.createdAt?.seconds ?: 0L }
                }
                .logAndRethrowFirestoreErrors(uid, OperationType.LIST, "service_tickets")
        )
    }

    fun observeQuotes(uid: String): Flow<List<QuoteRequest>> = flow {
        val query = db.collection("quotes").whereEqualTo("userId", uid)
        emitAll(
            query.snapshots()
                .map { snap ->
                    snap.toObjects(QuoteRequest::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.createdAt?.seconds ?: 0L }
                }
                .logAndRethrowFirestoreErrors(uid, OperationType.LIST, "quotes")
        )
    }

    suspend fun fetchOrderItems(orderId: String, uid: String): Result<List<OrderLineItem>> {
        val path = "orders/$orderId/items"
        return try {
            requireUserId()
            val query = db.collection("orders").document(orderId).collection("items").whereEqualTo("userId", uid)
            val snap = query.get().await()
            val items = snap.toObjects(OrderLineItem::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            Result.success(items)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.LIST, path)
            Result.failure(e)
        }
    }

    // --- USER PROFILE & SECURITY MUTATIONS ---

    suspend fun ensureUserProfile(firebaseUser: FirebaseUser): Result<UserProfile> {
        val uid = firebaseUser.uid
        val path = "users/$uid"
        return try {
            val docRef = db.collection("users").document(uid)
            val snap = docRef.get().await()
            if (snap.exists()) {
                val existing = snap.toObject(UserProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    ?: UserProfile(id = uid, userId = uid)
                return Result.success(existing)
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
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateProfile(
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
            db.collection("users").document(uid).update(
                mapOf(
                    "name" to cleanName,
                    "phone" to cleanPhone,
                    "onboardingCompleted" to onboardingCompleted,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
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
            db.collection("users").document(uid).update(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun recordLoginMethod(uid: String, method: String): Result<Unit> {
        val path = "users/$uid"
        return try {
            val currentUid = requireUserId()
            check(currentUid == uid)
            require(method in InputValidators.ALLOWED_LOGIN_METHODS) { "Unsupported login method" }
            db.collection("users").document(uid).update(
                mapOf(
                    "lastLoginMethod" to method,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun appendSecurityLog(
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
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    // --- GEMINI AI CHAT MESSAGE HISTORY PERSISTENCE ---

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
            db.collection("users").document(uid)
                .collection("ai_chat_messages").document(messageId)
                .delete()
                .await()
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
            val snap = db.collection("users").document(uid)
                .collection("ai_chat_messages")
                .get()
                .await()
            if (snap.isEmpty) return Result.success(Unit)
            snap.documents.chunked(450).forEach { chunk ->
                val batch = db.batch()
                chunk.forEach { doc -> batch.delete(doc.reference) }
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

    // --- ADDRESSES ---

    suspend fun addAddress(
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
            val batch = db.batch()
            batch.delete(db.collection("users").document(uid).collection("addresses").document(addressId))
            if (deleted?.defaultAddress == true && fallback != null && !fallback.defaultAddress) {
                batch.update(
                    db.collection("users").document(uid).collection("addresses").document(fallback.id),
                    mapOf("defaultAddress" to true, "updatedAt" to FieldValue.serverTimestamp())
                )
            }
            batch.commit().await()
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
            if (newQuantity <= 0L) {
                docRef.delete().await()
            } else {
                val maxAllowed = if (product.stock > 0L) {
                    minOf(InputValidators.MAX_ITEM_QUANTITY, product.stock)
                } else {
                    InputValidators.MAX_ITEM_QUANTITY
                }
                val clampedQty = newQuantity.coerceIn(1L, maxAllowed)
                val safePrice = product.price.coerceAtLeast(1L)
                val safeMrp = maxOf(product.mrp, safePrice)
                // Atomic transaction prevents PERMISSION_DENIED on createdAt when user double-taps Add
                db.runTransaction { tx ->
                    val existingSnap = tx.get(docRef)
                    if (existingSnap.exists()) {
                        tx.update(
                            docRef,
                            mapOf(
                                "quantity" to clampedQty,
                                "price" to safePrice,
                                "mrp" to safeMrp,
                                "updatedAt" to FieldValue.serverTimestamp()
                            )
                        )
                    } else {
                        tx.set(
                            docRef,
                            mapOf(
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

    suspend fun toggleWishlist(uid: String, productId: String, currentlySaved: Boolean): Result<Unit> {
        val path = "users/$uid/wishlist/$productId"
        return try {
            val currentUid = requireUserId()
            check(currentUid == uid)
            val docRef = db.collection("users").document(uid).collection("wishlist").document(productId)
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
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    // --- ATOMIC ORDER PLACEMENT & MANAGEMENT ---

    suspend fun placeOrder(
        uid: String,
        cartItems: List<CartEntry>,
        customerName: String,
        customerEmail: String,
        customerPhone: String,
        customerAddress: String,
        customerCity: String,
        customerPincode: String,
        paymentMethod: String,
        deliveryNote: String
    ): Result<OrderRecord> {
        val shortCode = UUID.randomUUID().toString().replace("-", "").uppercase().take(8)
        val orderId = "ord_${shortCode.lowercase()}"
        val orderNumber = "ORD-$shortCode"
        val path = "orders/$orderId"
        return try {
            val currentUid = requireUserId()
            check(currentUid == uid)
            require(cartItems.isNotEmpty()) { "Your cart is empty." }
            require(cartItems.size <= InputValidators.MAX_CART_DISTINCT_ITEMS) {
                "Too many distinct items in one order. Please split into two orders."
            }
            require(
                InputValidators.isValidCheckoutInput(
                    customerName = customerName,
                    customerEmail = customerEmail,
                    customerPhone = customerPhone,
                    customerAddress = customerAddress,
                    customerCity = customerCity,
                    customerPincode = customerPincode,
                    paymentMethod = paymentMethod
                )
            ) {
                "Please enter valid delivery details, phone number, email, and payment method."
            }

            val totals = InputValidators.calculateOrderTotals(cartItems)
            require(totals.subtotal in 1L..InputValidators.MAX_ORDER_SUBTOTAL) {
                "Order amount is out of allowed range."
            }
            require(totals.itemsCount in 1L..InputValidators.MAX_ORDER_ITEMS_COUNT) {
                "Total item count exceeds the 500-unit per-order limit."
            }
            val subtotal = totals.subtotal
            val gst = totals.gst
            val shipping = totals.shipping
            val total = totals.total
            val itemsCount = totals.itemsCount
            val itemsSummary = cartItems.joinToString(", ") { "${it.productName} x${it.quantity}" }.take(390)

            val orderMap = mutableMapOf<String, Any>(
                "userId" to uid,
                "orderNumber" to orderNumber,
                "status" to "Placed",
                "paymentMethod" to paymentMethod,
                "subtotal" to subtotal,
                "gst" to gst,
                "shipping" to shipping,
                "total" to total,
                "itemsCount" to itemsCount,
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

            val batch = db.batch()
            val orderRef = db.collection("orders").document(orderId)
            batch.set(orderRef, orderMap)

            cartItems.forEachIndexed { idx, item ->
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
            appendSecurityLog(uid, "ORDER_PLACED", "SUCCESS", "Placed order $orderNumber (${itemsCount} items, $paymentMethod)")

            Result.success(
                OrderRecord(
                    id = orderId,
                    userId = uid,
                    orderNumber = orderNumber,
                    status = "Placed",
                    paymentMethod = paymentMethod,
                    deliveryNote = deliveryNote.ifBlank { null },
                    subtotal = subtotal,
                    gst = gst,
                    shipping = shipping,
                    total = total,
                    itemsCount = itemsCount,
                    itemsSummary = itemsSummary,
                    customerName = customerName.trim(),
                    customerEmail = customerEmail.trim(),
                    customerPhone = customerPhone.trim(),
                    customerAddress = customerAddress.trim(),
                    customerCity = customerCity.trim(),
                    customerPincode = customerPincode.trim()
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun cancelOrderByOwner(orderId: String): Result<Unit> {
        val path = "orders/$orderId"
        return try {
            requireUserId()
            db.collection("orders").document(orderId).update(
                mapOf(
                    "status" to "Cancelled",
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    // --- SERVICE TICKETS, QUOTES & CONTACTS ---

    suspend fun createServiceTicket(
        uid: String,
        customerName: String,
        phone: String,
        email: String,
        deviceModel: String,
        serialNumber: String,
        issueDescription: String,
        priority: String
    ): Result<String> {
        val code = UUID.randomUUID().toString().replace("-", "").uppercase().take(8)
        val ticketId = "tkt_${code.lowercase()}"
        val ticketNumber = "TKT-$code"
        val path = "service_tickets/$ticketId"
        return try {
            val currentUid = requireUserId()
            check(currentUid == uid)
            require(
                InputValidators.isValidServiceTicketInput(
                    customerName = customerName,
                    phone = phone,
                    email = email,
                    deviceModel = deviceModel,
                    issueDescription = issueDescription,
                    priority = priority
                )
            ) {
                "Please fill all repair fields with valid phone, email, printer model, and issue details."
            }
            val payload = mutableMapOf<String, Any>(
                "userId" to uid,
                "ticketNumber" to ticketNumber,
                "customerName" to customerName.trim().take(100),
                "phone" to phone.trim().take(25),
                "email" to email.trim().take(160),
                "deviceModel" to deviceModel.trim().take(120),
                "issueDescription" to issueDescription.trim().take(1200),
                "priority" to priority,
                "status" to "Open",
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (serialNumber.isNotBlank()) {
                payload["serialNumber"] = serialNumber.trim().take(80)
            }
            db.collection("service_tickets").document(ticketId).set(payload).await()
            Result.success(ticketNumber)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun createQuoteRequest(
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
            val payload = mutableMapOf<String, Any>(
                "userId" to uid,
                "productId" to product.id,
                "productName" to product.name.take(120),
                "customerName" to customerName.trim().take(100),
                "email" to email.trim().take(160),
                "phone" to phone.trim().take(25),
                "quantity" to clampedQty,
                "status" to "Pending",
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (notes.isNotBlank()) {
                payload["notes"] = notes.trim().take(800)
            }
            db.collection("quotes").document(quoteId).set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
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
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    // --- CUSTOMER PRODUCT REVIEWS (/products/{productId}/reviews/{uid}) ---

    fun observeProductReviews(uid: String, productId: String): Flow<List<ProductReview>> = flow {
        require(InputValidators.isValidDocId(productId)) { "Invalid product ID." }
        val path = "products/$productId/reviews"
        emitAll(
            db.collection("products").document(productId).collection("reviews")
                .snapshots()
                .map { snap ->
                    snap.toObjects(ProductReview::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.updatedAt?.seconds ?: it.createdAt?.seconds ?: 0L }
                }
                .logAndRethrowFirestoreErrors(uid, OperationType.LIST, path)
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
            val cleanName = authorName.trim().take(100)
            val cleanComment = comment.trim().take(600)
            require(InputValidators.isValidReviewInput(cleanName, rating, cleanComment)) {
                "Please select 1 to 5 stars and write at least 3 characters."
            }
            val reviewRef = db.collection("products").document(productId).collection("reviews").document(uid)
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
            db.collection("products").document(productId).collection("reviews").document(uid).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    /**
     * Silently seeds the default storefront catalog to Cloud Firestore once when the verified
     * store owner signs in and the cloud `products` collection is empty. No admin UI required.
     */
    suspend fun seedCatalogIfBootstrapAdmin(): Result<Unit> {
        val user = auth.currentUser ?: return Result.success(Unit)
        val isBootstrapAdmin = user.isEmailVerified &&
            user.email?.equals(BusinessInfo.BOOTSTRAP_ADMIN_EMAIL, ignoreCase = true) == true
        if (!isBootstrapAdmin) return Result.success(Unit)

        return try {
            val existing = db.collection("products").limit(1).get().await()
            if (!existing.isEmpty) return Result.success(Unit)

            val batch = db.batch()
            DefaultCatalogSeeds.products.forEach { p ->
                val tokens = buildProductSearchTokens(p.name, p.sku, p.category, p.shortSpec)
                val docRef = db.collection("products").document(p.id)
                batch.set(
                    docRef,
                    mapOf(
                        "name" to p.name,
                        "nameLower" to p.name.lowercase(Locale.ROOT),
                        "sku" to p.sku,
                        "category" to p.category,
                        "price" to p.price,
                        "mrp" to p.mrp,
                        "stock" to p.stock,
                        "shortSpec" to p.shortSpec,
                        "dispatchLabel" to p.dispatchLabel,
                        "description" to p.description,
                        "imageKey" to p.imageKey,
                        "featured" to p.featured,
                        "active" to p.active,
                        "rating" to p.rating,
                        "reviewCount" to p.reviewCount,
                        "specs" to p.specs.take(12),
                        "searchTokens" to tokens.take(30),
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            }
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, "products")
            Result.failure(e)
        }
    }

}
