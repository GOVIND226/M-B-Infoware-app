package com.mbinfoware.app.security

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.google.firebase.Firebase
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthException
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException
import com.google.firebase.auth.FirebaseAuthInvalidUserException
import com.google.firebase.auth.auth
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import java.io.IOException
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Top-level entry destinations before and after authentication.
 */
enum class AuthEntryDestination {
    SPLASH,
    WELCOME,
    AUTH_SELECTION,
    STORE
}

/**
 * Outcome of validating any persisted Firebase authentication session at launch.
 */
enum class SessionValidationResult {
    VALID,
    VALID_OFFLINE_CACHED,
    UNAUTHENTICATED,
    EXPIRED_OR_INVALID
}

/**
 * Structured, user-friendly feedback for authentication failures and cancellations.
 */
data class AuthErrorFeedback(
    val message: String,
    val isNetworkError: Boolean = false,
    val isCancelled: Boolean = false
)

/**
 * Snapshot of the entry and authentication navigation state.
 */
data class AuthFlowUiState(
    val destination: AuthEntryDestination = AuthEntryDestination.SPLASH,
    val isSplashAnimationFinished: Boolean = false,
    val isSessionCheckComplete: Boolean = false,
    val pendingDestinationAfterSplash: AuthEntryDestination = AuthEntryDestination.WELCOME,
    val isAuthInProgress: Boolean = false,
    val canNavigateBackToWelcome: Boolean = true,
    val sessionNotice: String? = null,
    val errorMessage: String? = null,
    val isNetworkError: Boolean = false,
    val activeUserId: String? = null
)

/**
 * Validates the current Firebase session without triggering any interactive or automatic login flow.
 */
interface AuthSessionValidator {
    suspend fun validateCurrentSession(): SessionValidationResult
    fun currentUserId(): String?
}

/**
 * Production session validator backed by FirebaseAuth.
 *
 * - Returns [SessionValidationResult.UNAUTHENTICATED] when no signed-in user exists.
 * - Verifies the active ID token for returning users so revoked, disabled, or expired sessions
 *   are cleared and redirected to authentication instead of entering the store.
 * - Preserves cached sessions ([SessionValidationResult.VALID_OFFLINE_CACHED]) when the device
 *   is offline so returning users are not falsely signed out due to lack of connectivity.
 */
class FirebaseAuthSessionValidator(
    private val authProvider: () -> FirebaseAuth = { Firebase.auth }
) : AuthSessionValidator {

    override fun currentUserId(): String? = authProvider().currentUser?.uid

    override suspend fun validateCurrentSession(): SessionValidationResult {
        val auth = authProvider()
        val user = auth.currentUser ?: return SessionValidationResult.UNAUTHENTICATED
        return try {
            val tokenResult = user.getIdToken(false).await()
            if (tokenResult?.token.isNullOrBlank()) {
                runCatching { auth.signOut() }
                SessionValidationResult.EXPIRED_OR_INVALID
            } else {
                SessionValidationResult.VALID
            }
        } catch (e: Exception) {
            when {
                isInvalidOrExpiredSessionError(e) -> {
                    runCatching { auth.signOut() }
                    SessionValidationResult.EXPIRED_OR_INVALID
                }

                isConnectivityError(e) -> SessionValidationResult.VALID_OFFLINE_CACHED

                else -> {
                    // Fail safely: if Firebase still holds a local user and the error is transient,
                    // allow cached entry rather than causing spurious logouts.
                    if (auth.currentUser != null) {
                        SessionValidationResult.VALID_OFFLINE_CACHED
                    } else {
                        SessionValidationResult.EXPIRED_OR_INVALID
                    }
                }
            }
        }
    }

    companion object {
        private val INVALID_SESSION_ERROR_CODES = setOf(
            "ERROR_USER_DISABLED",
            "ERROR_USER_NOT_FOUND",
            "ERROR_USER_TOKEN_EXPIRED",
            "ERROR_INVALID_USER_TOKEN",
            "ERROR_USER_MISMATCH"
        )

        internal fun isInvalidOrExpiredSessionError(throwable: Throwable): Boolean {
            var current: Throwable? = throwable
            while (current != null) {
                if (current is FirebaseAuthInvalidUserException ||
                    current is FirebaseAuthInvalidCredentialsException
                ) {
                    return true
                }
                if (current is FirebaseAuthException && current.errorCode in INVALID_SESSION_ERROR_CODES) {
                    return true
                }
                val message = current.message.orEmpty().lowercase()
                if ("token expired" in message ||
                    "user_disabled" in message ||
                    "user_not_found" in message ||
                    "invalid_refresh_token" in message ||
                    "token has been revoked" in message
                ) {
                    return true
                }
                current = current.cause
            }
            return false
        }

        internal fun isConnectivityError(throwable: Throwable): Boolean {
            var current: Throwable? = throwable
            while (current != null) {
                if (current is FirebaseNetworkException || current is IOException) {
                    return true
                }
                val message = current.message.orEmpty().lowercase()
                if ("network error" in message ||
                    "unable to resolve host" in message ||
                    "failed to connect" in message ||
                    "timeout" in message ||
                    "no internet" in message ||
                    "offline" in message
                ) {
                    return true
                }
                current = current.cause
            }
            return false
        }
    }
}

/**
 * Pure, deterministic state machine governing Splash -> Welcome -> Authentication Selection -> Store.
 *
 * Guarantees:
 * - Fresh installations never auto-trigger Google Sign-In; they always land on Welcome first.
 * - Valid returning sessions bypass Welcome and Authentication Selection directly into Store.
 * - Expired or revoked sessions redirect directly to Authentication Selection with a clear notice.
 * - Concurrent/duplicate sign-in taps are atomically blocked while an auth request is in flight.
 */
class AuthFlowController(
    initialUserId: String? = null
) {
    private val signInInFlight = AtomicBoolean(false)

    private val _state = MutableStateFlow(
        AuthFlowUiState(
            activeUserId = initialUserId
        )
    )
    val state: StateFlow<AuthFlowUiState> = _state.asStateFlow()

    fun onSessionValidated(result: SessionValidationResult, userId: String?) {
        _state.update { current ->
            val targetAfterSplash = when (result) {
                SessionValidationResult.VALID,
                SessionValidationResult.VALID_OFFLINE_CACHED -> {
                    if (!userId.isNullOrBlank()) AuthEntryDestination.STORE else AuthEntryDestination.WELCOME
                }

                SessionValidationResult.UNAUTHENTICATED -> AuthEntryDestination.WELCOME
                SessionValidationResult.EXPIRED_OR_INVALID -> AuthEntryDestination.AUTH_SELECTION
            }

            val notice = when (result) {
                SessionValidationResult.EXPIRED_OR_INVALID -> SESSION_EXPIRED_NOTICE
                else -> null
            }

            val nextDestination = if (current.isSplashAnimationFinished && current.destination == AuthEntryDestination.SPLASH) {
                targetAfterSplash
            } else {
                current.destination
            }

            current.copy(
                destination = nextDestination,
                isSessionCheckComplete = true,
                pendingDestinationAfterSplash = targetAfterSplash,
                activeUserId = if (targetAfterSplash == AuthEntryDestination.STORE) userId else null,
                canNavigateBackToWelcome = true,
                sessionNotice = notice,
                errorMessage = null,
                isNetworkError = false
            )
        }
    }

    fun onSplashFinished() {
        _state.update { current ->
            if (current.destination != AuthEntryDestination.SPLASH) {
                return@update current.copy(isSplashAnimationFinished = true)
            }
            val nextDestination = if (current.isSessionCheckComplete) {
                current.pendingDestinationAfterSplash
            } else {
                AuthEntryDestination.WELCOME
            }
            current.copy(
                destination = nextDestination,
                isSplashAnimationFinished = true
            )
        }
    }

    fun onGetStartedClicked() {
        _state.update { current ->
            if (current.destination != AuthEntryDestination.WELCOME) return@update current
            current.copy(
                destination = AuthEntryDestination.AUTH_SELECTION,
                canNavigateBackToWelcome = true,
                errorMessage = null,
                isNetworkError = false
            )
        }
    }

    /**
     * Handles system/UI back press on the authentication selection screen.
     * Returns true if back navigation was handled within the auth flow.
     */
    fun onBackFromAuthSelection(): Boolean {
        val current = _state.value
        if (current.destination != AuthEntryDestination.AUTH_SELECTION) return false
        if (current.isAuthInProgress) return true
        if (!current.canNavigateBackToWelcome) return false

        _state.update {
            it.copy(
                destination = AuthEntryDestination.WELCOME,
                errorMessage = null,
                isNetworkError = false
            )
        }
        return true
    }

    /**
     * Atomically begins an interactive authentication flow.
     * Returns false if a sign-in request is already in progress (preventing duplicate flows).
     */
    fun tryBeginSignIn(): Boolean {
        if (!signInInFlight.compareAndSet(false, true)) return false
        _state.update {
            it.copy(
                isAuthInProgress = true,
                errorMessage = null,
                isNetworkError = false
            )
        }
        return true
    }

    fun onSignInSucceeded(userId: String) {
        signInInFlight.set(false)
        _state.update {
            it.copy(
                destination = AuthEntryDestination.STORE,
                isAuthInProgress = false,
                activeUserId = userId,
                sessionNotice = null,
                errorMessage = null,
                isNetworkError = false
            )
        }
    }

    fun onSignInCancelled() {
        signInInFlight.set(false)
        _state.update {
            it.copy(
                isAuthInProgress = false,
                isNetworkError = false,
                errorMessage = SIGN_IN_CANCELLED_MESSAGE
            )
        }
    }

    fun onSignInFailed(feedback: AuthErrorFeedback) {
        signInInFlight.set(false)
        _state.update {
            it.copy(
                isAuthInProgress = false,
                errorMessage = feedback.message,
                isNetworkError = feedback.isNetworkError
            )
        }
    }

    fun onExplicitSignOut() {
        signInInFlight.set(false)
        _state.update {
            it.copy(
                destination = AuthEntryDestination.AUTH_SELECTION,
                isAuthInProgress = false,
                activeUserId = null,
                canNavigateBackToWelcome = true,
                sessionNotice = SIGNED_OUT_NOTICE,
                errorMessage = null,
                isNetworkError = false
            )
        }
    }

    /**
     * Synchronizes unexpected mid-session auth revocation or external sign-out while in STORE.
     */
    fun onExternalAuthStateChanged(userId: String?) {
        _state.update { current ->
            if (current.destination != AuthEntryDestination.STORE) {
                return@update current
            }
            if (userId.isNullOrBlank()) {
                signInInFlight.set(false)
                current.copy(
                    destination = AuthEntryDestination.AUTH_SELECTION,
                    isAuthInProgress = false,
                    activeUserId = null,
                    canNavigateBackToWelcome = true,
                    sessionNotice = SESSION_EXPIRED_NOTICE,
                    errorMessage = null,
                    isNetworkError = false
                )
            } else if (userId != current.activeUserId) {
                current.copy(activeUserId = userId)
            } else {
                current
            }
        }
    }

    fun clearError() {
        _state.update { it.copy(errorMessage = null, isNetworkError = false) }
    }

    fun dismissSessionNotice() {
        _state.update { it.copy(sessionNotice = null) }
    }

    companion object {
        const val SESSION_EXPIRED_NOTICE =
            "Your session has expired. Please sign in again to continue."
        const val SIGNED_OUT_NOTICE =
            "You have been signed out. Sign in whenever you're ready to continue."
        const val SIGN_IN_CANCELLED_MESSAGE =
            "Sign-in was cancelled. Tap Continue with Google whenever you're ready."
    }
}

/**
 * Configuration-change-safe ViewModel hosting [AuthFlowController] so rotation or system theme/font
 * updates preserve the current Splash/Welcome/Auth/Store state without replaying splash or duplicating
 * startup session validation.
 */
class AuthEntryViewModel : ViewModel() {
    private val validator: AuthSessionValidator = FirebaseAuthSessionValidator()
    private val validationStarted = AtomicBoolean(false)

    val controller: AuthFlowController = AuthFlowController(
        initialUserId = validator.currentUserId()
    )

    val state: StateFlow<AuthFlowUiState> = controller.state

    fun ensureSessionValidated() {
        if (!validationStarted.compareAndSet(false, true)) return
        viewModelScope.launch {
            val result = validator.validateCurrentSession()
            controller.onSessionValidated(
                result = result,
                userId = validator.currentUserId()
            )
        }
    }
}
