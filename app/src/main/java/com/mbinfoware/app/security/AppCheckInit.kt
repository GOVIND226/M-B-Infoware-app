package com.mbinfoware.app.security

import android.content.Context
import android.content.Intent
import android.util.Log
import com.google.firebase.FirebaseApp
import com.google.firebase.appcheck.FirebaseAppCheck
import com.google.firebase.appcheck.debug.DebugAppCheckProviderFactory
import com.google.firebase.appcheck.recaptcha.RecaptchaAppCheckProviderFactory
import com.mbinfoware.app.BuildConfig

import java.util.concurrent.atomic.AtomicReference

private const val TAG = "AppCheckInit"

// App Check contract keys defined by the Firebase SDK and runtime harness.
private const val DEBUG_TOKEN_EXTRA = "FIREBASE_APPCHECK_DEBUG_TOKEN"
private const val DEBUG_STORE_PREFIX = "com.google.firebase.appcheck.debug.store."
private const val DEBUG_SECRET_KEY = "com.google.firebase.appcheck.debug.DEBUG_SECRET"
private const val RECAPTCHA_SITE_KEY_RES = "recaptcha_site_key"

/**
 * Privacy-safe initialization state for Firebase App Check diagnostics.
 * Never holds or exposes debug tokens, App Check JWTs, or site key values.
 */
enum class AppCheckSetupStatus {
    NOT_INITIALIZED,
    DEBUG_WITH_INTENT_TOKEN,
    DEBUG_WITHOUT_INTENT_TOKEN,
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
        // 1. Ensure FirebaseApp is initialized before installing App Check
        if (FirebaseApp.getApps(context).isEmpty()) {
            FirebaseApp.initializeApp(context)
        }

        if (BuildConfig.DEBUG) {
            // 2. Debug: Read debug token from launch Intent extra and persist synchronously
            val debugToken = intent?.getStringExtra(DEBUG_TOKEN_EXTRA)

            if (!debugToken.isNullOrEmpty()) {
                val persistenceKey = FirebaseApp.getInstance().persistenceKey
                val prefs = context.getSharedPreferences(
                    "$DEBUG_STORE_PREFIX$persistenceKey",
                    Context.MODE_PRIVATE
                )
                // MUST use commit() instead of apply() so the secret is stored synchronously
                // before DebugAppCheckProviderFactory reads it.
                prefs.edit()
                    .putString(DEBUG_SECRET_KEY, debugToken)
                    .commit()
                AppCheckDiagnostics.updateStatus(AppCheckSetupStatus.DEBUG_WITH_INTENT_TOKEN)
                Log.d(TAG, "App Check debug secret configured successfully.")
            } else {
                AppCheckDiagnostics.updateStatus(AppCheckSetupStatus.DEBUG_WITHOUT_INTENT_TOKEN)
                Log.w(TAG, "No debug token found in Intent extra.")
            }

            FirebaseAppCheck.getInstance().installAppCheckProviderFactory(
                DebugAppCheckProviderFactory.getInstance()
            )
            Log.d(TAG, "DebugAppCheckProviderFactory installed.")
        } else {
            // 3. Release: Look up recaptcha_site_key safely without throwing Resources.NotFoundException
            val resId = context.resources.getIdentifier(RECAPTCHA_SITE_KEY_RES, "string", context.packageName)
            if (resId != 0) {
                val siteKey = context.getString(resId)
                if (siteKey.isNotBlank()) {
                    FirebaseAppCheck.getInstance().installAppCheckProviderFactory(
                        RecaptchaAppCheckProviderFactory.getInstance(siteKey)
                    )
                    AppCheckDiagnostics.updateStatus(AppCheckSetupStatus.RELEASE_RECAPTCHA_CONFIGURED)
                    Log.d(TAG, "RecaptchaAppCheckProviderFactory installed.")
                } else {
                    AppCheckDiagnostics.updateStatus(AppCheckSetupStatus.RELEASE_BLANK_SITE_KEY)
                    Log.e(TAG, "recaptcha_site_key resource string is blank.")
                }
            } else {
                AppCheckDiagnostics.updateStatus(AppCheckSetupStatus.RELEASE_MISSING_SITE_KEY)
                Log.e(TAG, "recaptcha_site_key string resource not found in package.")
            }
        }
    } catch (e: Exception) {
        AppCheckDiagnostics.updateStatus(AppCheckSetupStatus.INIT_FAILED)
        Log.e(TAG, "Failed to initialize Firebase App Check", e)
    }
}
