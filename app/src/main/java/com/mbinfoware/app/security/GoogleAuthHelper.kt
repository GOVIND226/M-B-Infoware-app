package com.mbinfoware.app.security

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.util.Log
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialInterruptedException
import androidx.credentials.exceptions.NoCredentialException
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential.Companion.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
import com.google.firebase.Firebase
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException
import com.google.firebase.auth.FirebaseAuthInvalidUserException
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.messaging.FirebaseMessaging
import com.mbinfoware.app.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

/**
 * Classifies Credential Manager and Firebase Auth exceptions into clear, recoverable user messages.
 */
fun classifyGoogleAuthError(throwable: Throwable): AuthErrorFeedback {
    if (throwable is GetCredentialCancellationException) {
        return AuthErrorFeedback(
            message = AuthFlowController.SIGN_IN_CANCELLED_MESSAGE,
            isNetworkError = false,
            isCancelled = true
        )
    }
    if (throwable is NoCredentialException) {
        return AuthErrorFeedback(
            message = "No Google account found on this device. Add a Google account in Settings and try again."
        )
    }
    if (throwable is GetCredentialInterruptedException) {
        return AuthErrorFeedback(
            message = "Sign-in was interrupted. Please tap Continue with Google to try again."
        )
    }
    if (FirebaseAuthSessionValidator.isConnectivityError(throwable) ||
        throwable is FirebaseNetworkException ||
        throwable is IOException
    ) {
        return AuthErrorFeedback(
            message = "No internet connection detected. Please check your connection and try again.",
            isNetworkError = true
        )
    }
    if (throwable is FirebaseAuthInvalidCredentialsException ||
        throwable is FirebaseAuthInvalidUserException
    ) {
        return AuthErrorFeedback(
            message = "Your Google account credentials could not be verified. Please try signing in again."
        )
    }
    val rawMessage = throwable.localizedMessage?.trim().orEmpty()
    val safeMessage = when {
        rawMessage.isBlank() -> "Unable to complete Google Sign-In right now. Please try again."
        rawMessage.length > 180 -> "Unable to complete Google Sign-In right now. Please try again."
        else -> rawMessage
    }
    return AuthErrorFeedback(message = safeMessage)
}

/**
 * Reactive auth state stream backed by FirebaseAuth.AuthStateListener.
 */
fun FirebaseAuth.authStateFlow(): Flow<FirebaseUser?> = callbackFlow {
    val listener = FirebaseAuth.AuthStateListener { firebaseAuth ->
        trySend(firebaseAuth.currentUser)
    }
    addAuthStateListener(listener)
    awaitClose { removeAuthStateListener(listener) }
}

/**
 * Deprecated: Automatic Google Sign-In on fresh installation has been replaced by the
 * explicit Branded Welcome -> Authentication Selection flow.
 */
@Deprecated("Fresh installs must route through WelcomeLandingScreen and explicit user sign-in.")
fun attemptAutoSignIn(
    context: Context,
    credentialManager: CredentialManager,
    scope: CoroutineScope,
    onAuthSuccess: () -> Unit,
    onUnauthenticated: () -> Unit
) {
    if (Firebase.auth.currentUser != null) {
        onAuthSuccess()
        return
    }
    val clientId = try {
        context.getString(R.string.default_web_client_id)
    } catch (_: Exception) {
        onUnauthenticated()
        return
    }
    val googleIdOption = GetGoogleIdOption.Builder()
        .setFilterByAuthorizedAccounts(true)
        .setServerClientId(clientId)
        .setAutoSelectEnabled(true)
        .build()
    val request = GetCredentialRequest.Builder()
        .addCredentialOption(googleIdOption)
        .build()

    scope.launch {
        try {
            val activity = context.findActivity()
            val cred = credentialManager.getCredential(activity ?: context, request).credential
            if (cred is CustomCredential && cred.type == TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                val token = GoogleIdTokenCredential.createFrom(cred.data).idToken
                Firebase.auth.signInWithCredential(GoogleAuthProvider.getCredential(token, null)).await()
                onAuthSuccess()
            } else {
                onUnauthenticated()
            }
        } catch (_: Exception) {
            onUnauthenticated()
        }
    }
}

/**
 * Interactive Google Sign-In flow using GetSignInWithGoogleOption (one option per request).
 * Only invoked after explicit user action on the Authentication Selection screen.
 */
fun onGoogleSignInClicked(
    context: Context,
    credentialManager: CredentialManager,
    scope: CoroutineScope,
    onAuthSuccess: () -> Unit,
    onAuthError: (String) -> Unit,
    onAuthCancelled: () -> Unit = {},
    onAuthErrorDetailed: ((AuthErrorFeedback) -> Unit)? = null
) {
    val reportError: (AuthErrorFeedback) -> Unit = { feedback ->
        onAuthErrorDetailed?.invoke(feedback) ?: onAuthError(feedback.message)
    }

    val clientId = try {
        context.getString(R.string.default_web_client_id)
    } catch (_: Exception) {
        reportError(
            AuthErrorFeedback("Google Sign-In is not configured properly on this build. Please contact support.")
        )
        return
    }
    val signInOption = GetSignInWithGoogleOption.Builder(serverClientId = clientId).build()
    val request = GetCredentialRequest.Builder()
        .addCredentialOption(signInOption)
        .build()

    scope.launch {
        try {
            val activity = context.findActivity()
            if (activity == null) {
                reportError(AuthErrorFeedback("Unable to open sign-in right now. Please reopen the app and try again."))
                return@launch
            }
            val cred = credentialManager.getCredential(activity, request).credential
            if (cred is CustomCredential && cred.type == TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                val token = GoogleIdTokenCredential.createFrom(cred.data).idToken
                Firebase.auth.signInWithCredential(GoogleAuthProvider.getCredential(token, null)).await()
                onAuthSuccess()
            } else {
                reportError(AuthErrorFeedback("Unexpected credential type received. Please try signing in with Google again."))
            }
        } catch (e: GetCredentialCancellationException) {
            runCatching { Log.w("Auth", "Google Sign-In flow cancelled or dismissed") }
            onAuthCancelled()
        } catch (e: Exception) {
            runCatching { Log.e("Auth", "Google Sign-In failed") }
            reportError(classifyGoogleAuthError(e))
        }
    }
}

/**
 * Clean sign-out inside NonCancellable: stops streams, clears Credential Manager, signs out of
 * Firebase Auth, and wipes local Firestore SQLite & clock caches so zero PII remains on shared devices.
 */
fun signOutSafely(
    credentialManager: CredentialManager,
    scope: CoroutineScope,
    context: Context? = null,
    beforeClearPersistence: () -> Unit = {},
    onSignOutComplete: () -> Unit = {}
) {
    scope.launch {
        withContext(NonCancellable) {
            try {
                beforeClearPersistence()
            } catch (_: Exception) {
            }
            if (context != null) {
                removeCurrentDeviceFcmTokenBestEffort(context.applicationContext)
            }
            try {
                credentialManager.clearCredentialState(ClearCredentialStateRequest())
            } catch (_: Exception) {
                runCatching { Log.w("Auth", "Failed to clear credential state") }
            } finally {
                Firebase.auth.signOut()
                if (context != null) {
                    wipeLocalUserCachesBestEffort(context.applicationContext)
                }
                onSignOutComplete()
            }
        }
    }
}

@Suppress("DEPRECATION")
private suspend fun removeCurrentDeviceFcmTokenBestEffort(appContext: Context) {
    val uid = runCatching { Firebase.auth.currentUser?.uid }.getOrNull().orEmpty()
    if (uid.isBlank()) return
    runCatching {
        val token = FirebaseMessaging.getInstance().token.await()
        if (token.length >= 20) {
            val dbId = appContext.getString(R.string.firestore_database_id)
            val firestore = if (dbId.isNotBlank() && dbId != "(default)") {
                FirebaseFirestore.getInstance(dbId)
            } else {
                FirebaseFirestore.getInstance()
            }
            val tokenId = "tok_${SecurityVault.sha256Hex(token).take(24)}"
            firestore.collection("users").document(uid).collection("fcm_tokens").document(tokenId).delete().await()
        }
        FirebaseMessaging.getInstance().deleteToken().await()
    }
}

internal suspend fun wipeLocalUserCachesBestEffort(appContext: Context) {
    runCatching {
        val dbId = appContext.getString(R.string.firestore_database_id)
        val firestore = if (dbId.isNotBlank() && dbId != "(default)") {
            FirebaseFirestore.getInstance(dbId)
        } else {
            FirebaseFirestore.getInstance()
        }
        firestore.terminate().await()
        firestore.clearPersistence().await()
    }
    runCatching {
        val rcDir = File(appContext.noBackupFilesDir, "mb_infoware_remote_config")
        File(rcDir, "clock_snapshot.json").delete()
    }
}
