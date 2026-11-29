package com.mbinfoware.app.security

import android.app.Activity
import android.content.Context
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
import com.mbinfoware.app.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.io.IOException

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
            val activity = context as? Activity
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
            val activity = context as? Activity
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
            Log.w("Auth", "Google Sign-In flow cancelled or dismissed: ${e.message}")
            onAuthCancelled()
        } catch (e: Exception) {
            Log.e("Auth", "Google Sign-In failed", e)
            reportError(classifyGoogleAuthError(e))
        }
    }
}

/**
 * Clean sign-out inside NonCancellable to clear Credential Manager state before signing out of Firebase.
 */
fun signOutSafely(
    credentialManager: CredentialManager,
    scope: CoroutineScope,
    onSignOutComplete: () -> Unit = {}
) {
    scope.launch {
        withContext(NonCancellable) {
            try {
                credentialManager.clearCredentialState(ClearCredentialStateRequest())
            } catch (e: Exception) {
                Log.w("Auth", "Failed to clear credential state: ${e.message}")
            } finally {
                Firebase.auth.signOut()
                onSignOutComplete()
            }
        }
    }
}
