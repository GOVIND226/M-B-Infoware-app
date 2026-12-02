package com.mbinfoware.app.data.firebase

import android.util.Log
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.crashlytics.FirebaseCrashlytics
import com.google.firebase.firestore.FirebaseFirestoreException
import com.mbinfoware.app.BuildConfig
import kotlinx.coroutines.CancellationException
import org.json.JSONObject

enum class OperationType(val value: String) {
    CREATE("create"),
    UPDATE("update"),
    DELETE("delete"),
    LIST("list"),
    GET("get"),
    WRITE("write"),
}

/**
 * Privacy-hardened Firestore error logger: never writes customer email addresses, raw UIDs, or
 * PII paths to system Logcat in production release builds.
 */
fun handleFirestoreError(
    exception: Throwable,
    operationType: OperationType,
    path: String?
): String {
    val causes = generateSequence(exception) { it.cause }
    val rootError = causes.firstOrNull { it is FirebaseFirestoreException }
        ?: causes.firstOrNull { it !is CancellationException }
        ?: exception

    val firestoreCode = (rootError as? FirebaseFirestoreException)?.code?.name ?: "NON_FIRESTORE"
    val collectionPrefix = path?.substringBefore("/")?.take(32) ?: "unknown"

    val errorInfoJson = JSONObject().apply {
        put("code", firestoreCode)
        put("operationType", operationType.value)
        put("collection", collectionPrefix)
        put("signedIn", Firebase.auth.currentUser != null)
        if (BuildConfig.DEBUG) {
            put("error", rootError.message ?: rootError.toString())
            put("debugPath", path)
        }
    }

    val jsonString = errorInfoJson.toString()
    if (BuildConfig.DEBUG) {
        Log.e("FirestoreError", "Firestore Error: $jsonString")
    } else {
        Log.w("FirestoreError", "Firestore op=${operationType.value} col=$collectionPrefix code=$firestoreCode")
    }

    // Report PII-scrubbed diagnostic context to Firebase Crashlytics (safe no-op in JVM unit tests)
    runCatching {
        val crashlytics = FirebaseCrashlytics.getInstance()
        crashlytics.setCustomKey("last_firestore_op", operationType.value)
        crashlytics.setCustomKey("last_firestore_collection", collectionPrefix)
        crashlytics.setCustomKey("last_firestore_code", firestoreCode)
        crashlytics.recordException(
            RuntimeException("Firestore ${operationType.value} failed on $collectionPrefix [$firestoreCode]")
        )
    }

    return jsonString
}
