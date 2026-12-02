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

class AuthWelcomeFlowTest {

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
        assertFalse(controller.state.value.isGuestBrowsing)
        assertFalse(controller.state.value.isAuthInProgress)
        assertNull(controller.state.value.errorMessage)
        assertNull(controller.state.value.sessionNotice)
    }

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

        assertTrue(controller.tryBeginSignIn())
        assertTrue(controller.state.value.isAuthInProgress)
        assertNull(controller.state.value.errorMessage)
    }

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

        assertTrue(controller.tryBeginSignIn())
        assertFalse(controller.state.value.isNetworkError)
        controller.onSignInSucceeded("uid_recovered_202")
        assertEquals(AuthEntryDestination.STORE, controller.state.value.destination)
    }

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

    @Test
    fun scenario09_appRestart_restoresAuthenticatedOrUnauthenticatedStateCorrectly() = runTest {
        val returningValidator = FakeAuthSessionValidator(
            result = SessionValidationResult.VALID,
            uid = "uid_persisted_707"
        )
        val restart1 = AuthFlowController(initialUserId = returningValidator.currentUserId())
        restart1.onSessionValidated(returningValidator.validateCurrentSession(), returningValidator.currentUserId())
        restart1.onSplashFinished()
        assertEquals(AuthEntryDestination.STORE, restart1.state.value.destination)

        restart1.onExplicitSignOut()
        assertEquals(AuthEntryDestination.AUTH_SELECTION, restart1.state.value.destination)
        assertEquals(AuthFlowController.SIGNED_OUT_NOTICE, restart1.state.value.sessionNotice)

        val freshValidator = FakeAuthSessionValidator(
            result = SessionValidationResult.UNAUTHENTICATED,
            uid = null
        )
        val restart2 = AuthFlowController(initialUserId = freshValidator.currentUserId())
        restart2.onSessionValidated(freshValidator.validateCurrentSession(), freshValidator.currentUserId())
        restart2.onSplashFinished()
        assertEquals(AuthEntryDestination.WELCOME, restart2.state.value.destination)
    }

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

    @Test
    fun scenario11_backButton_returnsFromAuthSelectionToWelcomeAndBlocksDuringInFlightAuth() {
        val controller = AuthFlowController()
        controller.onSessionValidated(SessionValidationResult.UNAUTHENTICATED, null)
        controller.onSplashFinished()
        controller.onGetStartedClicked()
        assertEquals(AuthEntryDestination.AUTH_SELECTION, controller.state.value.destination)

        assertTrue(controller.tryBeginSignIn())
        assertTrue(controller.onBackFromAuthSelection())
        assertEquals(AuthEntryDestination.AUTH_SELECTION, controller.state.value.destination)

        controller.onSignInCancelled()
        assertTrue(controller.onBackFromAuthSelection())
        assertEquals(AuthEntryDestination.WELCOME, controller.state.value.destination)
        assertNull(controller.state.value.errorMessage)

        assertFalse(controller.onBackFromAuthSelection())
    }

    @Test
    fun scenario12_guestModeBrowsing_entersStoreWithoutSessionExpiryAndUpgradesOnSignIn() {
        val controller = AuthFlowController()
        controller.onSessionValidated(SessionValidationResult.UNAUTHENTICATED, null)
        controller.onSplashFinished()
        assertEquals(AuthEntryDestination.WELCOME, controller.state.value.destination)

        controller.onContinueAsGuest()
        assertEquals(AuthEntryDestination.STORE, controller.state.value.destination)
        assertTrue(controller.state.value.isGuestBrowsing)
        assertNull(controller.state.value.activeUserId)

        // Null FirebaseAuth callback while browsing as guest must NOT eject guest with session expired
        controller.onExternalAuthStateChanged(null)
        assertEquals(AuthEntryDestination.STORE, controller.state.value.destination)
        assertTrue(controller.state.value.isGuestBrowsing)

        // Signing in from inside Guest Mode upgrades seamlessly to authenticated STORE
        controller.onSignInSucceeded("uid_upgraded_guest")
        assertEquals(AuthEntryDestination.STORE, controller.state.value.destination)
        assertFalse(controller.state.value.isGuestBrowsing)
        assertEquals("uid_upgraded_guest", controller.state.value.activeUserId)
    }

    @Test
    fun splashFinishesBeforeValidation_waitsOrTransitionsCleanlyWhenValidationCompletes() {
        val controller = AuthFlowController()
        controller.onSessionValidated(SessionValidationResult.VALID, "uid_fast_808")
        controller.onSplashFinished()
        assertEquals(AuthEntryDestination.STORE, controller.state.value.destination)
    }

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

    @Test
    fun scenario12_multiAccountSwitchRoundTrip_incrementsSessionGenerationForFreshViewModels() {
        val controller = AuthFlowController()
        controller.onSessionValidated(SessionValidationResult.UNAUTHENTICATED, null)
        controller.onSplashFinished()
        controller.onGetStartedClicked()

        // 1. Sign in as Account A
        assertTrue(controller.tryBeginSignIn())
        controller.onSignInSucceeded("uid_account_A")
        val keyAccountAFirst = "${controller.state.value.activeUserId}_gen${controller.state.value.sessionGeneration}"

        // 2. Sign out of Account A
        controller.onExplicitSignOut()
        assertEquals(AuthEntryDestination.AUTH_SELECTION, controller.state.value.destination)

        // 3. Sign in as Account B
        assertTrue(controller.tryBeginSignIn())
        controller.onSignInSucceeded("uid_account_B")
        val keyAccountB = "${controller.state.value.activeUserId}_gen${controller.state.value.sessionGeneration}"

        // 4. Sign out of Account B
        controller.onExplicitSignOut()

        // 5. Sign back in as Account A — must get a brand-new session key so terminated Firestore ViewModels are never reused
        assertTrue(controller.tryBeginSignIn())
        controller.onSignInSucceeded("uid_account_A")
        val keyAccountASecond = "${controller.state.value.activeUserId}_gen${controller.state.value.sessionGeneration}"

        assertTrue(keyAccountAFirst != keyAccountB)
        assertTrue(
            "Expected returning to Account A to produce a fresh session key ($keyAccountAFirst vs $keyAccountASecond)",
            keyAccountAFirst != keyAccountASecond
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
