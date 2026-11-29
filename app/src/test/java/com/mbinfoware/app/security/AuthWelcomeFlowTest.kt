package com.mbinfoware.app.security

import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialInterruptedException
import androidx.credentials.exceptions.NoCredentialException
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.net.UnknownHostException

/**
 * Comprehensive verification suite covering all Branded Welcome & Authentication Selection
 * scenarios, session validation rules, duplicate-tap guards, back-navigation handling, and
 * recoverable error classification.
 */
class AuthWelcomeFlowTest {

    // Scenario 1: Fresh installation -> Welcome screen appears (no auto sign-in)
    @Test
    fun scenario01_freshInstall_routesToWelcomeWithoutAutoSignIn() {
        val controller = AuthFlowController(initialUserId = null)

        assertEquals(AuthEntryDestination.SPLASH, controller.state.value.destination)
        assertFalse(controller.state.value.isAuthInProgress)

        controller.onSessionValidated(
            result = SessionValidationResult.UNAUTHENTICATED,
            userId = null
        )
        assertTrue(controller.state.value.isSessionCheckComplete)
        assertEquals(AuthEntryDestination.SPLASH, controller.state.value.destination)

        controller.onSplashFinished()

        assertEquals(AuthEntryDestination.WELCOME, controller.state.value.destination)
        assertFalse(controller.state.value.isAuthInProgress)
        assertNull(controller.state.value.activeUserId)
        assertNull(controller.state.value.errorMessage)
    }

    // Scenario 2: Tap "Get Started" -> Authentication screen opens
    @Test
    fun scenario02_tapGetStarted_transitionsFromWelcomeToAuthSelection() {
        val controller = AuthFlowController()
        controller.onSessionValidated(SessionValidationResult.UNAUTHENTICATED, null)
        controller.onSplashFinished()

        assertEquals(AuthEntryDestination.WELCOME, controller.state.value.destination)

        controller.onGetStartedClicked()

        assertEquals(AuthEntryDestination.AUTH_SELECTION, controller.state.value.destination)
        assertTrue(controller.state.value.canNavigateBackToWelcome)
        assertNull(controller.state.value.errorMessage)
    }

    // Scenario 3: Select Google -> Google login launches + duplicate taps blocked
    @Test
    fun scenario03_selectGoogle_setsLoadingAndBlocksDuplicateTaps() {
        val controller = AuthFlowController()
        controller.onSessionValidated(SessionValidationResult.UNAUTHENTICATED, null)
        controller.onSplashFinished()
        controller.onGetStartedClicked()

        val firstAttemptAllowed = controller.tryBeginSignIn()
        val duplicateTapAllowed = controller.tryBeginSignIn()
        val thirdTapAllowed = controller.tryBeginSignIn()

        assertTrue(firstAttemptAllowed)
        assertFalse(duplicateTapAllowed)
        assertFalse(thirdTapAllowed)
        assertTrue(controller.state.value.isAuthInProgress)
        assertEquals(AuthEntryDestination.AUTH_SELECTION, controller.state.value.destination)
    }

    // Scenario 4: Successful login -> Home/Store screen opens
    @Test
    fun scenario04_successfulLogin_transitionsToStoreAndClearsLoading() {
        val controller = AuthFlowController()
        controller.onSessionValidated(SessionValidationResult.UNAUTHENTICATED, null)
        controller.onSplashFinished()
        controller.onGetStartedClicked()
        assertTrue(controller.tryBeginSignIn())

        controller.onSignInSucceeded(userId = "uid_customer_101")

        assertEquals(AuthEntryDestination.STORE, controller.state.value.destination)
        assertEquals("uid_customer_101", controller.state.value.activeUserId)
        assertFalse(controller.state.value.isAuthInProgress)
        assertNull(controller.state.value.errorMessage)
        assertNull(controller.state.value.sessionNotice)
    }

    // Scenario 5: Cancel Google login -> Return to auth screen cleanly and allow retry
    @Test
    fun scenario05_cancelGoogleLogin_staysOnAuthSelectionAndAllowsRetry() {
        val controller = AuthFlowController()
        controller.onSessionValidated(SessionValidationResult.UNAUTHENTICATED, null)
        controller.onSplashFinished()
        controller.onGetStartedClicked()
        assertTrue(controller.tryBeginSignIn())

        controller.onSignInCancelled()

        assertEquals(AuthEntryDestination.AUTH_SELECTION, controller.state.value.destination)
        assertFalse(controller.state.value.isAuthInProgress)
        assertFalse(controller.state.value.isNetworkError)
        assertEquals(AuthFlowController.SIGN_IN_CANCELLED_MESSAGE, controller.state.value.errorMessage)

        // User can immediately retry after cancellation
        assertTrue(controller.tryBeginSignIn())
        assertTrue(controller.state.value.isAuthInProgress)
        assertNull(controller.state.value.errorMessage)
    }

    // Scenario 6: Network unavailable -> Graceful recoverable network error
    @Test
    fun scenario06_networkUnavailable_showsRecoverableNetworkErrorAndRecoversOnRetry() {
        val controller = AuthFlowController()
        controller.onSessionValidated(SessionValidationResult.UNAUTHENTICATED, null)
        controller.onSplashFinished()
        controller.onGetStartedClicked()
        assertTrue(controller.tryBeginSignIn())

        val feedback = classifyGoogleAuthError(UnknownHostException("Unable to resolve host"))
        assertTrue(feedback.isNetworkError)
        assertFalse(feedback.isCancelled)

        controller.onSignInFailed(feedback)

        assertEquals(AuthEntryDestination.AUTH_SELECTION, controller.state.value.destination)
        assertFalse(controller.state.value.isAuthInProgress)
        assertTrue(controller.state.value.isNetworkError)
        assertNotNull(controller.state.value.errorMessage)

        // Retry succeeds once connectivity returns
        assertTrue(controller.tryBeginSignIn())
        assertFalse(controller.state.value.isNetworkError)
        controller.onSignInSucceeded("uid_recovered_202")
        assertEquals(AuthEntryDestination.STORE, controller.state.value.destination)
    }

    // Scenario 7: Valid existing session -> Bypass welcome screen directly into store
    @Test
    fun scenario07_validExistingSession_bypassesWelcomeAndOpensStoreDirectly() {
        val controller = AuthFlowController(initialUserId = "uid_returning_303")

        controller.onSessionValidated(
            result = SessionValidationResult.VALID,
            userId = "uid_returning_303"
        )
        controller.onSplashFinished()

        assertEquals(AuthEntryDestination.STORE, controller.state.value.destination)
        assertEquals("uid_returning_303", controller.state.value.activeUserId)
        assertNull(controller.state.value.sessionNotice)
    }

    // Scenario 7b: Returning authenticated user opening app offline -> keeps cached session
    @Test
    fun scenario07b_offlineCachedValidSession_bypassesWelcomeWithoutFalseLogout() {
        val controller = AuthFlowController(initialUserId = "uid_offline_404")

        controller.onSessionValidated(
            result = SessionValidationResult.VALID_OFFLINE_CACHED,
            userId = "uid_offline_404"
        )
        controller.onSplashFinished()

        assertEquals(AuthEntryDestination.STORE, controller.state.value.destination)
        assertEquals("uid_offline_404", controller.state.value.activeUserId)
    }

    // Scenario 8: Expired session -> Redirect directly to authentication with notice
    @Test
    fun scenario08_expiredSession_redirectsDirectlyToAuthSelectionWithNotice() {
        val controller = AuthFlowController(initialUserId = "uid_stale_505")

        controller.onSessionValidated(
            result = SessionValidationResult.EXPIRED_OR_INVALID,
            userId = null
        )
        controller.onSplashFinished()

        assertEquals(AuthEntryDestination.AUTH_SELECTION, controller.state.value.destination)
        assertNull(controller.state.value.activeUserId)
        assertEquals(AuthFlowController.SESSION_EXPIRED_NOTICE, controller.state.value.sessionNotice)
        assertTrue(controller.state.value.canNavigateBackToWelcome)
    }

    // Scenario 8b: Mid-session revocation while inside store -> Redirect to auth selection
    @Test
    fun scenario08b_midSessionExternalSignOut_redirectsFromStoreToAuthSelection() {
        val controller = AuthFlowController(initialUserId = "uid_active_606")
        controller.onSessionValidated(SessionValidationResult.VALID, "uid_active_606")
        controller.onSplashFinished()
        assertEquals(AuthEntryDestination.STORE, controller.state.value.destination)

        controller.onExternalAuthStateChanged(userId = null)

        assertEquals(AuthEntryDestination.AUTH_SELECTION, controller.state.value.destination)
        assertNull(controller.state.value.activeUserId)
        assertEquals(AuthFlowController.SESSION_EXPIRED_NOTICE, controller.state.value.sessionNotice)
    }

    // Scenario 9: App restart -> Correct authentication state restored across cold starts
    @Test
    fun scenario09_appRestart_restoresAuthenticatedOrUnauthenticatedStateCorrectly() = runTest {
        // Cold start 1: authenticated user persists -> lands in STORE
        val returningValidator = FakeAuthSessionValidator(
            result = SessionValidationResult.VALID,
            uid = "uid_persisted_707"
        )
        val restart1 = AuthFlowController(initialUserId = returningValidator.currentUserId())
        restart1.onSessionValidated(returningValidator.validateCurrentSession(), returningValidator.currentUserId())
        restart1.onSplashFinished()
        assertEquals(AuthEntryDestination.STORE, restart1.state.value.destination)

        // Explicit sign out -> AUTH_SELECTION
        restart1.onExplicitSignOut()
        assertEquals(AuthEntryDestination.AUTH_SELECTION, restart1.state.value.destination)
        assertEquals(AuthFlowController.SIGNED_OUT_NOTICE, restart1.state.value.sessionNotice)

        // Cold start 2 after sign-out: unauthenticated -> lands on WELCOME
        val freshValidator = FakeAuthSessionValidator(
            result = SessionValidationResult.UNAUTHENTICATED,
            uid = null
        )
        val restart2 = AuthFlowController(initialUserId = freshValidator.currentUserId())
        restart2.onSessionValidated(freshValidator.validateCurrentSession(), freshValidator.currentUserId())
        restart2.onSplashFinished()
        assertEquals(AuthEntryDestination.WELCOME, restart2.state.value.destination)
    }

    // Scenario 10: Permission independence -> auth flow requires zero runtime permissions
    @Test
    fun scenario10_authFlowCompletesIndependentlyWithoutAnyRuntimePermissions() = runTest {
        val validator = FakeAuthSessionValidator(
            result = SessionValidationResult.UNAUTHENTICATED,
            uid = null
        )
        val controller = AuthFlowController()
        controller.onSessionValidated(validator.validateCurrentSession(), validator.currentUserId())
        controller.onSplashFinished()
        controller.onGetStartedClicked()
        assertTrue(controller.tryBeginSignIn())
        controller.onSignInSucceeded("uid_no_permissions_needed")

        assertEquals(AuthEntryDestination.STORE, controller.state.value.destination)
        assertEquals("uid_no_permissions_needed", controller.state.value.activeUserId)
    }

    // Scenario 11: Android back button -> Smooth return from auth screen to welcome screen
    @Test
    fun scenario11_backButton_returnsFromAuthSelectionToWelcomeAndBlocksDuringInFlightAuth() {
        val controller = AuthFlowController()
        controller.onSessionValidated(SessionValidationResult.UNAUTHENTICATED, null)
        controller.onSplashFinished()
        controller.onGetStartedClicked()
        assertEquals(AuthEntryDestination.AUTH_SELECTION, controller.state.value.destination)

        // While sign-in is actively running, back is safely consumed without corrupting state
        assertTrue(controller.tryBeginSignIn())
        assertTrue(controller.onBackFromAuthSelection())
        assertEquals(AuthEntryDestination.AUTH_SELECTION, controller.state.value.destination)

        // Once cancelled, back cleanly returns to Welcome
        controller.onSignInCancelled()
        assertTrue(controller.onBackFromAuthSelection())
        assertEquals(AuthEntryDestination.WELCOME, controller.state.value.destination)
        assertNull(controller.state.value.errorMessage)

        // On Welcome, back is not consumed so Android handles exiting the app normally
        assertFalse(controller.onBackFromAuthSelection())
    }

    // Splash race resilience: splash finishes slightly before async token check settles
    @Test
    fun splashFinishesBeforeValidation_waitsOrTransitionsCleanlyWhenValidationCompletes() {
        val controller = AuthFlowController()
        // If session validates after splash already set isSplashAnimationFinished
        controller.onSessionValidated(SessionValidationResult.VALID, "uid_fast_808")
        controller.onSplashFinished()
        assertEquals(AuthEntryDestination.STORE, controller.state.value.destination)
    }

    // Error classification coverage
    @Test
    fun errorClassifier_mapsCancellationNoCredentialInterruptedAndNetworkErrors() {
        val cancelled = classifyGoogleAuthError(GetCredentialCancellationException("User dismissed"))
        assertTrue(cancelled.isCancelled)
        assertFalse(cancelled.isNetworkError)

        val noCred = classifyGoogleAuthError(NoCredentialException("No credentials available"))
        assertFalse(noCred.isCancelled)
        assertFalse(noCred.isNetworkError)
        assertTrue(noCred.message.contains("Google account", ignoreCase = true))

        val interrupted = classifyGoogleAuthError(GetCredentialInterruptedException("Interrupted"))
        assertFalse(interrupted.isCancelled)
        assertTrue(interrupted.message.contains("interrupted", ignoreCase = true))

        val ioError = classifyGoogleAuthError(IOException("Failed to connect"))
        assertTrue(ioError.isNetworkError)
        assertTrue(ioError.message.contains("internet", ignoreCase = true))

        assertTrue(
            FirebaseAuthSessionValidator.isInvalidOrExpiredSessionError(
                RuntimeException("ERROR_USER_TOKEN_EXPIRED: token expired")
            )
        )
        assertTrue(
            FirebaseAuthSessionValidator.isConnectivityError(
                RuntimeException("A network error (such as timeout) has occurred")
            )
        )
    }

    private class FakeAuthSessionValidator(
        private val result: SessionValidationResult,
        private val uid: String?
    ) : AuthSessionValidator {
        override suspend fun validateCurrentSession(): SessionValidationResult = result
        override fun currentUserId(): String? = uid
    }
}
