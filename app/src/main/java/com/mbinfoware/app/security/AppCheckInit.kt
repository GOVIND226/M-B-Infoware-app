package com.mbinfoware.app.security

import android.content.Context
import android.content.Intent
import android.util.Log
import com.google.firebase.FirebaseApp
import com.mbinfoware.app.BuildConfig
import java.util.concurrent.atomic.AtomicReference

internal const val APP_CHECK_LOG_TAG = "AppCheckInit"

/**
 * Privacy-safe initialization state for Firebase App Check diagnostics.
 * Never holds or exposes debug tokens, App Check JWTs, or site key values.
 */
enum class AppCheckSetupStatus {
    NOT_INITIALIZED,
    DEBUG_WITH_INTENT_TOKEN,
    DEBUG_WITHOUT_INTENT_TOKEN,
    RELEASE_PLAY_INTEGRITY_CONFIGURED,
    RELEASE_RECAPTCHA_CONFIGURED,
    RELEASE_MISSING_SITE_KEY,
    RELEASE_BLANK_SITE_KEY,
    INIT_FAILED
}

object AppCheckDiagnostics {
    private val statusRef = AtomicReference(AppCheckSetupStatus.NOT_INITIALIZED)

    val status: AppCheckSetupStatus
        get() = statusRef.get()

    val isDebugBuild: Boolean
        get() = BuildConfig.DEBUG

    internal fun updateStatus(newStatus: AppCheckSetupStatus) {
        statusRef.set(newStatus)
    }
}

fun configureAppCheck(context: Context, intent: Intent?) {
    try {
        if (FirebaseApp.getApps(context).isEmpty()) {
            FirebaseApp.initializeApp(context)
        }
        installVariantAppCheckProvider(context, intent)
    } catch (e: Exception) {
        AppCheckDiagnostics.updateStatus(AppCheckSetupStatus.INIT_FAILED)
        Log.e(APP_CHECK_LOG_TAG, "Failed to initialize Firebase App Check", e)
    }
}
