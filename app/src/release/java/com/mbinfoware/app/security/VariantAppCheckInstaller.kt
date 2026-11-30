package com.mbinfoware.app.security

import android.content.Context
import android.content.Intent
import android.util.Log
import com.google.firebase.appcheck.FirebaseAppCheck
import com.google.firebase.appcheck.playintegrity.PlayIntegrityAppCheckProviderFactory
import com.google.firebase.appcheck.recaptcha.RecaptchaAppCheckProviderFactory

private const val RECAPTCHA_SITE_KEY_RES = "recaptcha_site_key"
private const val PREFER_PLAY_INTEGRITY_RES = "prefer_play_integrity_app_check"

internal fun installVariantAppCheckProvider(context: Context, @Suppress("UNUSED_PARAMETER") intent: Intent?) {
    val preferPlayIntegrityId = context.resources.getIdentifier(
        PREFER_PLAY_INTEGRITY_RES,
        "bool",
        context.packageName
    )
    val preferPlayIntegrity = if (preferPlayIntegrityId != 0) {
        context.resources.getBoolean(preferPlayIntegrityId)
    } else {
        true
    }

    if (preferPlayIntegrity) {
        FirebaseAppCheck.getInstance().installAppCheckProviderFactory(
            PlayIntegrityAppCheckProviderFactory.getInstance()
        )
        AppCheckDiagnostics.updateStatus(AppCheckSetupStatus.RELEASE_PLAY_INTEGRITY_CONFIGURED)
        Log.i(APP_CHECK_LOG_TAG, "PlayIntegrityAppCheckProviderFactory installed.")
        return
    }

    val resId = context.resources.getIdentifier(RECAPTCHA_SITE_KEY_RES, "string", context.packageName)
    if (resId != 0) {
        val siteKey = context.getString(resId)
        if (siteKey.isNotBlank()) {
            FirebaseAppCheck.getInstance().installAppCheckProviderFactory(
                RecaptchaAppCheckProviderFactory.getInstance(siteKey)
            )
            AppCheckDiagnostics.updateStatus(AppCheckSetupStatus.RELEASE_RECAPTCHA_CONFIGURED)
        } else {
            AppCheckDiagnostics.updateStatus(AppCheckSetupStatus.RELEASE_BLANK_SITE_KEY)
        }
    } else {
        AppCheckDiagnostics.updateStatus(AppCheckSetupStatus.RELEASE_MISSING_SITE_KEY)
    }
}
