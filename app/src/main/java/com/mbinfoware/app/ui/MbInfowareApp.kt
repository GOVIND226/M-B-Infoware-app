package com.mbinfoware.app.ui

import android.Manifest
import android.app.Application
import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LocalShipping
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Storefront
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import com.mbinfoware.app.core.haptics.LocalHapticEngine
import com.mbinfoware.app.data.ai.AiChatUiState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import com.mbinfoware.app.R
import com.mbinfoware.app.data.model.AppPage
import com.mbinfoware.app.data.repository.FirestoreStoreRepository
import com.mbinfoware.app.location.DetectedLocationAddress
import com.mbinfoware.app.location.DeviceLocationAddressHelper
import com.mbinfoware.app.security.AuthEntryDestination
import com.mbinfoware.app.security.AuthEntryViewModel
import com.mbinfoware.app.security.AuthErrorFeedback
import com.mbinfoware.app.security.AuthFlowController
import com.mbinfoware.app.security.AuthFlowUiState
import com.mbinfoware.app.security.onGoogleSignInClicked
import com.mbinfoware.app.security.signOutSafely
import com.mbinfoware.app.ui.components.AiChatBottomSheet
import com.mbinfoware.app.ui.components.BlinkitStyleTopHeader
import com.mbinfoware.app.ui.components.FloatingCartBar
import com.mbinfoware.app.ui.components.QuickAddressPickerSheet
import com.mbinfoware.app.ui.components.StorefrontMaintenanceBanner
import com.mbinfoware.app.ui.screens.AboutScreen
import com.mbinfoware.app.ui.screens.AccountOnboardingScreen
import com.mbinfoware.app.ui.screens.AccountScreen
import com.mbinfoware.app.ui.screens.AuthSelectionScreen
import com.mbinfoware.app.ui.screens.CartBottomSheet
import com.mbinfoware.app.ui.screens.CheckoutScreen
import com.mbinfoware.app.ui.screens.ContactScreen
import com.mbinfoware.app.ui.screens.FaqScreen
import com.mbinfoware.app.ui.screens.HomeScreen
import com.mbinfoware.app.ui.screens.OrderConfirmationScreen
import com.mbinfoware.app.ui.screens.OrderTrackingScreen
import com.mbinfoware.app.ui.screens.PrivacyPolicyScreen
import com.mbinfoware.app.ui.screens.ProductDetailScreen
import com.mbinfoware.app.ui.screens.ProfileManagementScreen
import com.mbinfoware.app.ui.screens.QuoteRequestDialog
import com.mbinfoware.app.ui.screens.SecurityCenterScreen
import com.mbinfoware.app.ui.screens.ShopScreen
import com.mbinfoware.app.ui.screens.SplashIntroScreen
import com.mbinfoware.app.ui.screens.TaxInvoiceDialog
import com.mbinfoware.app.ui.screens.TermsOfServiceScreen
import com.mbinfoware.app.ui.screens.WelcomeLandingScreen
import com.mbinfoware.app.ui.theme.BorderHairline
import com.mbinfoware.app.ui.theme.BrandBlue
import com.mbinfoware.app.ui.theme.CanvasBg
import com.mbinfoware.app.ui.theme.DangerBorder
import com.mbinfoware.app.ui.theme.DangerRed
import com.mbinfoware.app.ui.theme.DangerSoft
import com.mbinfoware.app.ui.theme.InkMuted
import com.mbinfoware.app.ui.theme.InkPrimary
import com.mbinfoware.app.ui.theme.InkSecondary
import com.mbinfoware.app.ui.theme.MbInfowareTheme
import com.mbinfoware.app.ui.theme.SurfaceSoft
import com.mbinfoware.app.ui.theme.SurfaceWhite
import com.mbinfoware.app.ui.viewmodel.RemoteConfigViewModel
import com.mbinfoware.app.ui.viewmodel.StoreViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

private data class NavTab(
    val page: AppPage,
    val label: String,
    val icon: ImageVector
)

@Composable
fun MbInfowareRoot(
    requestedTargetPage: AppPage? = null,
    onConsumeTargetPage: () -> Unit = {},
    onSplashActiveChanged: (Boolean) -> Unit = {},
    onSystemBarsStyleChanged: (lightStatusBars: Boolean, lightNavigationBars: Boolean) -> Unit = { lightStatus, _ ->
        onSplashActiveChanged(!lightStatus)
    },
    onToggleScreenShield: (Boolean) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val hapticEngine = LocalHapticEngine.current
    val credentialManager = remember(context) { CredentialManager.create(context) }
    val authEntryViewModel: AuthEntryViewModel = viewModel()
    val authController = authEntryViewModel.controller
    val authState by authEntryViewModel.state.collectAsStateWithLifecycle()

    var isClearingSession by remember { mutableStateOf(false) }
    var detectedLocation by remember { mutableStateOf<DetectedLocationAddress?>(null) }
    var locationRefreshTick by remember { mutableIntStateOf(0) }
    var notificationGrantTick by remember { mutableIntStateOf(0) }

    val firstBootPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        if (results[Manifest.permission.POST_NOTIFICATIONS] == true) {
            notificationGrantTick++
        }
        if (results[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            results[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        ) {
            locationRefreshTick++
        }
    }

    val manualLocationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        if (results[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            results[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        ) {
            locationRefreshTick++
        }
    }

    // Ask Push Notification + Location permissions on first app boot right after Splash finishes
    LaunchedEffect(authState.destination) {
        if (authState.destination != AuthEntryDestination.SPLASH) {
            if (!DeviceLocationAddressHelper.hasPromptedFirstBootPermissions(context)) {
                DeviceLocationAddressHelper.markFirstBootPermissionsPrompted(context)
                val toAsk = DeviceLocationAddressHelper.buildFirstBootPermissionsToRequest(context)
                if (toAsk.isNotEmpty()) {
                    firstBootPermissionLauncher.launch(toAsk)
                }
            }
            if (DeviceLocationAddressHelper.hasLocationPermission(context) && detectedLocation == null) {
                locationRefreshTick++
            }
        }
    }

    LaunchedEffect(locationRefreshTick) {
        if (locationRefreshTick > 0 && DeviceLocationAddressHelper.hasLocationPermission(context)) {
            val resolved = DeviceLocationAddressHelper.resolveFallbackLocationAddress(context)
            if (resolved != null) {
                detectedLocation = resolved
            }
        }
    }

    val requestOrRefreshCurrentLocation: () -> Unit = {
        if (DeviceLocationAddressHelper.hasLocationPermission(context)) {
            scope.launch {
                val resolved = DeviceLocationAddressHelper.resolveFallbackLocationAddress(context)
                if (resolved != null) {
                    detectedLocation = resolved
                }
            }
        } else {
            manualLocationPermissionLauncher.launch(
                arrayOf(
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION
                )
            )
        }
    }

    DisposableEffect(authController) {
        val listener = FirebaseAuth.AuthStateListener { auth ->
            if (!isClearingSession) {
                authController.onExternalAuthStateChanged(auth.currentUser?.uid)
            }
        }
        Firebase.auth.addAuthStateListener(listener)
        onDispose { Firebase.auth.removeAuthStateListener(listener) }
    }

    LaunchedEffect(authEntryViewModel) {
        authEntryViewModel.ensureSessionValidated()
    }

    LaunchedEffect(authState.destination, isClearingSession) {
        when {
            isClearingSession -> {
                onSystemBarsStyleChanged(true, true)
                onToggleScreenShield(false)
            }
            authState.destination == AuthEntryDestination.SPLASH -> {
                onSystemBarsStyleChanged(false, false)
                onToggleScreenShield(false)
            }
            authState.destination == AuthEntryDestination.WELCOME ||
                authState.destination == AuthEntryDestination.AUTH_SELECTION -> {
                onSystemBarsStyleChanged(true, true)
                onToggleScreenShield(false)
            }
            authState.destination == AuthEntryDestination.STORE -> {
                onSystemBarsStyleChanged(true, true)
            }
        }
    }

    val launchInteractiveGoogleSignIn = {
        if (authController.tryBeginSignIn()) {
            hapticEngine.click()
            onGoogleSignInClicked(
                context = context,
                credentialManager = credentialManager,
                scope = scope,
                onAuthSuccess = {
                    val signedInUid = Firebase.auth.currentUser?.uid
                    if (!signedInUid.isNullOrBlank()) {
                        hapticEngine.success()
                        authController.onSignInSucceeded(signedInUid)
                    } else {
                        hapticEngine.error()
                        authController.onSignInFailed(
                            AuthErrorFeedback("Sign-in succeeded, but your session could not be verified. Please try again.")
                        )
                    }
                },
                onAuthError = { msg ->
                    hapticEngine.error()
                    authController.onSignInFailed(AuthErrorFeedback(msg))
                },
                onAuthCancelled = {
                    authController.onSignInCancelled()
                },
                onAuthErrorDetailed = { feedback ->
                    hapticEngine.error()
                    authController.onSignInFailed(feedback)
                }
            )
        }
    }

    if (isClearingSession) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(CanvasBg),
            contentAlignment = Alignment.Center
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                CircularProgressIndicator(color = BrandBlue, modifier = Modifier.size(36.dp))
                Text(
                    text = "Signing out securely...",
                    style = MaterialTheme.typography.bodyMedium,
                    color = InkSecondary,
                    modifier = Modifier.padding(top = 12.dp)
                )
            }
        }
        return
    }

    AnimatedContent(
        targetState = authState.destination,
        transitionSpec = {
            when {
                initialState == AuthEntryDestination.SPLASH -> {
                    (fadeIn(tween(420, easing = FastOutSlowInEasing)) +
                        slideInVertically(tween(420, easing = FastOutSlowInEasing)) { it / 16 } +
                        scaleIn(initialScale = 0.97f, animationSpec = tween(420, easing = FastOutSlowInEasing))) togetherWith
                        (fadeOut(tween(280, easing = FastOutSlowInEasing)) +
                            scaleOut(targetScale = 1.03f, animationSpec = tween(300, easing = FastOutSlowInEasing)))
                }

                initialState == AuthEntryDestination.WELCOME && targetState == AuthEntryDestination.AUTH_SELECTION -> {
                    (slideInHorizontally(tween(320, easing = FastOutSlowInEasing)) { it / 3 } +
                        fadeIn(tween(280, easing = FastOutSlowInEasing))) togetherWith
                        (slideOutHorizontally(tween(260, easing = FastOutSlowInEasing)) { -it / 5 } +
                            fadeOut(tween(220, easing = FastOutSlowInEasing)))
                }

                initialState == AuthEntryDestination.AUTH_SELECTION && targetState == AuthEntryDestination.WELCOME -> {
                    (slideInHorizontally(tween(300, easing = FastOutSlowInEasing)) { -it / 3 } +
                        fadeIn(tween(260, easing = FastOutSlowInEasing))) togetherWith
                        (slideOutHorizontally(tween(260, easing = FastOutSlowInEasing)) { it / 4 } +
                            fadeOut(tween(200, easing = FastOutSlowInEasing)))
                }

                else -> {
                    fadeIn(tween(280, easing = FastOutSlowInEasing)) togetherWith
                        fadeOut(tween(220, easing = FastOutSlowInEasing))
                }
            }
        },
        label = "root_stage_transition"
    ) { stage ->
        when (stage) {
            AuthEntryDestination.SPLASH -> {
                SplashIntroScreen(
                    isAuthCheckComplete = authState.isSessionCheckComplete,
                    onFinished = { authController.onSplashFinished() }
                )
            }

            AuthEntryDestination.WELCOME -> {
                WelcomeLandingScreen(
                    onGetStarted = { authController.onGetStartedClicked() },
                    onBrowseAsGuest = { authController.onContinueAsGuest() }
                )
            }

            AuthEntryDestination.AUTH_SELECTION -> {
                AuthSelectionScreen(
                    isAuthInProgress = authState.isAuthInProgress,
                    canNavigateBack = authState.canNavigateBackToWelcome,
                    sessionNotice = authState.sessionNotice,
                    errorMessage = authState.errorMessage,
                    isNetworkError = authState.isNetworkError,
                    onBack = { authController.onBackFromAuthSelection() },
                    onContinueWithGoogle = launchInteractiveGoogleSignIn,
                    onDismissSessionNotice = { authController.dismissSessionNotice() },
                    onDismissError = { authController.clearError() },
                    onContinueAsGuest = { authController.onContinueAsGuest() }
                )
            }

            AuthEntryDestination.STORE -> {
                val activeUid = if (authState.isGuestBrowsing) {
                    ""
                } else {
                    (authState.activeUserId ?: Firebase.auth.currentUser?.uid).orEmpty()
                }
                val sessionKey = "${activeUid.ifBlank { "guest" }}_gen${authState.sessionGeneration}"
                key(sessionKey) {
                    StoreHost(
                        currentUserId = activeUid,
                        sessionInstanceKey = sessionKey,
                        authState = authState,
                        authController = authController,
                        requestedTargetPage = requestedTargetPage,
                        onConsumeTargetPage = onConsumeTargetPage,
                        detectedLocation = detectedLocation,
                        notificationGrantTick = notificationGrantTick,
                        onRequestCurrentLocation = requestOrRefreshCurrentLocation,
                        onLaunchGoogleSignIn = launchInteractiveGoogleSignIn,
                        onToggleScreenShield = onToggleScreenShield,
                        onSignOut = { beforeClear ->
                            isClearingSession = true
                            signOutSafely(
                                credentialManager = credentialManager,
                                scope = scope,
                                context = context,
                                beforeClearPersistence = beforeClear,
                                onSignOutComplete = {
                                    authController.onExplicitSignOut()
                                    isClearingSession = false
                                }
                            )
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun StoreHost(
    currentUserId: String,
    sessionInstanceKey: String,
    authState: AuthFlowUiState,
    authController: AuthFlowController,
    requestedTargetPage: AppPage? = null,
    onConsumeTargetPage: () -> Unit = {},
    detectedLocation: DetectedLocationAddress? = null,
    notificationGrantTick: Int = 0,
    onRequestCurrentLocation: () -> Unit = {},
    onLaunchGoogleSignIn: () -> Unit,
    onToggleScreenShield: (Boolean) -> Unit,
    onSignOut: (beforeClear: () -> Unit) -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val application = remember(context) { context.applicationContext as Application }

    val viewModel: StoreViewModel = viewModel(
        key = "store_$sessionInstanceKey",
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY]) { "APPLICATION_KEY missing" }
                val savedState = createSavedStateHandle()
                StoreViewModel(
                    repository = FirestoreStoreRepository(app),
                    currentUserId = currentUserId,
                    savedStateHandle = savedState
                )
            }
        }
    )

    LaunchedEffect(requestedTargetPage, viewModel) {
        if (requestedTargetPage != null) {
            viewModel.navigateTo(requestedTargetPage, isBottomTab = true)
            onConsumeTargetPage()
        }
    }

    LaunchedEffect(detectedLocation, viewModel) {
        viewModel.updateDetectedLocation(detectedLocation)
    }

    LaunchedEffect(notificationGrantTick, viewModel) {
        if (notificationGrantTick > 0) {
            viewModel.syncPushTokenNow()
        }
    }

    val remoteConfigViewModel: RemoteConfigViewModel = viewModel(
        key = "remote_config_$sessionInstanceKey",
        factory = remember(application) { RemoteConfigViewModel.factory(application) }
    )

    DisposableEffect(remoteConfigViewModel, sessionInstanceKey) {
        remoteConfigViewModel.startSession(isInitiallyOffline = !isDeviceOnline(context))
        onDispose {
            remoteConfigViewModel.stopSession()
        }
    }

    DisposableEffect(lifecycleOwner, remoteConfigViewModel) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                remoteConfigViewModel.onAppForegrounded()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    DisposableEffect(context, remoteConfigViewModel) {
        val connectivityManager = runCatching {
            context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        }.getOrNull()
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                remoteConfigViewModel.onConnectivityChanged(isOnline = isDeviceOnline(context))
            }

            override fun onLost(network: Network) {
                remoteConfigViewModel.onConnectivityChanged(isOnline = isDeviceOnline(context))
            }

            override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) {
                val hasValidatedInternet = capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                    capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
                remoteConfigViewModel.onConnectivityChanged(isOnline = hasValidatedInternet)
            }
        }
        val registered = connectivityManager != null && runCatching {
            connectivityManager.registerDefaultNetworkCallback(callback)
        }.isSuccess
        onDispose {
            if (registered) {
                runCatching { connectivityManager?.unregisterNetworkCallback(callback) }
            }
        }
    }

    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val remoteConfig by remoteConfigViewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val hapticEngine = LocalHapticEngine.current
    val composeHaptic = LocalHapticFeedback.current
    val featureFlags = remoteConfig.featureFlags
    val palette = remoteConfig.themePalette

    LaunchedEffect(viewModel, hapticEngine, composeHaptic) {
        viewModel.hapticEvents.collect { event ->
            hapticEngine.perform(event, composeHaptic)
        }
    }

    var wasAiGenerating by remember { mutableStateOf(false) }
    LaunchedEffect(state.aiChatState) {
        val current = state.aiChatState
        val isNowGenerating = current is AiChatUiState.Loading || current is AiChatUiState.Streaming
        if (wasAiGenerating && current is AiChatUiState.Idle && state.aiMessages.lastOrNull()?.isUser == false) {
            hapticEngine.softTap()
        } else if (wasAiGenerating && current is AiChatUiState.Error) {
            hapticEngine.error()
        }
        wasAiGenerating = isNowGenerating
    }

    val triggerSignOut = {
        hapticEngine.heavyImpact()
        onSignOut {
            remoteConfigViewModel.stopSession()
            viewModel.stopSessionStreams()
        }
    }

    LaunchedEffect(state.userProfile?.screenShieldEnabled) {
        onToggleScreenShield(state.userProfile?.screenShieldEnabled == true)
    }

    LaunchedEffect(state.snackbarMessage) {
        val msg = state.snackbarMessage
        if (msg != null) {
            snackbarHostState.currentSnackbarData?.dismiss()
            viewModel.clearSnackbar()
            snackbarHostState.showSnackbar(
                message = msg,
                duration = SnackbarDuration.Short
            )
        }
    }

    MbInfowareTheme(remotePalette = palette) {
        val profile = state.userProfile

        if (!state.isGuestMode) {
            if (state.isLoadingProfile && profile == null) {
                Box(
                    modifier = Modifier.fillMaxSize().background(CanvasBg),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularProgressIndicator(color = BrandBlue, modifier = Modifier.size(38.dp))
                        Text(
                            text = "Loading your account...",
                            style = MaterialTheme.typography.bodyMedium,
                            color = InkSecondary,
                            modifier = Modifier.padding(top = 14.dp)
                        )
                    }
                }
                return@MbInfowareTheme
            }

            if (profile == null) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(CanvasBg)
                        .padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Surface(
                        shape = RoundedCornerShape(22.dp),
                        color = SurfaceWhite,
                        border = BorderStroke(1.dp, BorderHairline),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.ErrorOutline,
                                contentDescription = null,
                                tint = DangerRed,
                                modifier = Modifier.size(40.dp)
                            )
                            Text(
                                text = "Unable to load your account",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.ExtraBold),
                                color = InkPrimary,
                                textAlign = TextAlign.Center
                            )
                            Text(
                                text = state.errorBanner ?: "Please check your internet connection and try again.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = InkSecondary,
                                textAlign = TextAlign.Center
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Button(
                                onClick = { viewModel.retryProfileSync() },
                                shape = RoundedCornerShape(14.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = BrandBlue, contentColor = Color.White),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("profile_retry_button")
                            ) {
                                Text("Retry", fontWeight = FontWeight.Bold)
                            }
                            OutlinedButton(
                                onClick = triggerSignOut,
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(1.dp, DangerBorder),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("profile_error_sign_out_button")
                            ) {
                                Text("Sign Out", color = DangerRed, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
                return@MbInfowareTheme
            }

            if (!profile.onboardingCompleted) {
                AccountOnboardingScreen(
                    profile = profile,
                    isBusy = state.isBusy,
                    detectedLocation = state.detectedLocation,
                    onCompleteProfile = { name, phone, street, city, pincode ->
                        viewModel.completeOnboardingAndProfile(name, phone, street, city, pincode)
                    }
                )
                return@MbInfowareTheme
            }
        }

        LaunchedEffect(featureFlags.aiAssistantEnabled) {
            if (!featureFlags.aiAssistantEnabled && state.isAiChatOpen) {
                viewModel.setAiChatOpen(false)
            }
        }
        LaunchedEffect(featureFlags.quoteRequestsEnabled) {
            if (!featureFlags.quoteRequestsEnabled && state.quoteProduct != null) {
                viewModel.closeQuoteDialog()
            }
        }

        val navTabs = remember {
            listOf(
                NavTab(AppPage.HOME, "Home", Icons.Filled.Home),
                NavTab(AppPage.SHOP, "Shop", Icons.Filled.Storefront),
                NavTab(AppPage.ORDERS, "Orders", Icons.Filled.LocalShipping),
                NavTab(AppPage.ACCOUNT, "Account", Icons.Filled.Person)
            )
        }

        val isTopLevelTab = state.currentPage in navTabs.map { it.page }
        val showTopHeader = isTopLevelTab
        val showFloatingCart = state.cartCount > 0 && state.currentPage in listOf(AppPage.HOME, AppPage.SHOP, AppPage.ORDERS)
        val hasBottomActionOverlay = showFloatingCart ||
            state.currentPage == AppPage.PRODUCT_DETAIL ||
            state.currentPage == AppPage.CHECKOUT
        val snackbarBottomOffset by animateDpAsState(
            targetValue = if (hasBottomActionOverlay) 88.dp else 0.dp,
            animationSpec = tween(durationMillis = 200, easing = FastOutSlowInEasing),
            label = "snackbar_bottom_offset"
        )

        BackHandler(
            enabled = state.currentPage != AppPage.HOME ||
                state.isSignInSheetOpen ||
                state.isAiChatOpen ||
                state.isCartSheetOpen ||
                state.isAddressSheetOpen ||
                state.selectedProduct != null ||
                state.quoteProduct != null ||
                state.activeInvoiceOrder != null
        ) {
            if (state.isSignInSheetOpen) {
                authController.clearError()
            }
            viewModel.navigateBack()
        }

        Box(modifier = Modifier.fillMaxSize()) {
            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val useNavigationRail = maxWidth >= 680.dp

                Row(modifier = Modifier.fillMaxSize().background(palette.background)) {
                    if (useNavigationRail) {
                        NavigationRail(containerColor = palette.surface) {
                            navTabs.forEach { tab ->
                                NavigationRailItem(
                                    selected = state.currentPage == tab.page,
                                    onClick = { viewModel.navigateTo(tab.page, isBottomTab = true) },
                                    icon = { Icon(tab.icon, contentDescription = tab.label) },
                                    label = { Text(tab.label) }
                                )
                            }
                        }
                    }

                    Scaffold(
                        containerColor = palette.background,
                        snackbarHost = {
                            SnackbarHost(
                                hostState = snackbarHostState,
                                modifier = Modifier.padding(bottom = snackbarBottomOffset)
                            )
                        },
                        topBar = {
                            if (showTopHeader) {
                                BlinkitStyleTopHeader(
                                    state = state,
                                    onSearchChange = { viewModel.updateSearchQuery(it) },
                                    onSearchSubmit = { viewModel.submitGlobalSearch() },
                                    onOpenAddressPicker = { viewModel.setAddressSheetOpen(true) },
                                    onNavigate = { page, cat -> viewModel.navigateTo(page, cat) },
                                    showAskAiButton = featureFlags.aiAssistantEnabled,
                                    onOpenAiChat = { viewModel.setAiChatOpen(true) }
                                )
                            }
                        },
                        bottomBar = {
                            if (!useNavigationRail && isTopLevelTab) {
                                Column {
                                    HorizontalDivider(color = BorderHairline, thickness = 1.dp)
                                    NavigationBar(containerColor = palette.surface, tonalElevation = 0.dp) {
                                        navTabs.forEach { tab ->
                                            val selected = state.currentPage == tab.page
                                            NavigationBarItem(
                                                selected = selected,
                                                onClick = {
                                                    if (!selected) {
                                                        hapticEngine.microTick(composeHaptic)
                                                        viewModel.navigateTo(tab.page, isBottomTab = true)
                                                    }
                                                },
                                                icon = { Icon(tab.icon, contentDescription = tab.label) },
                                                label = {
                                                    Text(
                                                        text = tab.label,
                                                        style = MaterialTheme.typography.labelSmall.copy(
                                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                                        )
                                                    )
                                                },
                                                colors = NavigationBarItemDefaults.colors(
                                                    selectedIconColor = palette.primary,
                                                    selectedTextColor = palette.primary,
                                                    indicatorColor = palette.primarySoft,
                                                    unselectedIconColor = InkMuted,
                                                    unselectedTextColor = InkMuted
                                                )
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    ) { innerPadding ->
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(innerPadding)
                        ) {
                            Column(modifier = Modifier.fillMaxSize()) {
                                if (remoteConfig.isOffline) {
                                    OfflineStatusBanner()
                                }

                                state.errorBanner?.let { banner ->
                                    Surface(
                                        shape = RoundedCornerShape(14.dp),
                                        color = DangerSoft,
                                        border = BorderStroke(1.dp, DangerBorder),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 16.dp, vertical = 6.dp)
                                            .testTag("store_error_banner")
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Icon(
                                                imageVector = Icons.Filled.ErrorOutline,
                                                contentDescription = null,
                                                tint = DangerRed,
                                                modifier = Modifier.size(18.dp)
                                            )
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Text(
                                                text = banner,
                                                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                                                color = DangerRed,
                                                modifier = Modifier.weight(1f)
                                            )
                                            IconButton(
                                                onClick = { viewModel.clearErrorBanner() },
                                                modifier = Modifier.size(48.dp)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Filled.Close,
                                                    contentDescription = "Dismiss error",
                                                    tint = DangerRed,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                            }
                                        }
                                    }
                                }

                                StorefrontMaintenanceBanner(banner = remoteConfig.maintenanceBanner)

                                AnimatedContent(
                                    targetState = state.currentPage,
                                    transitionSpec = {
                                        fadeIn(animationSpec = tween(220)) togetherWith fadeOut(animationSpec = tween(140))
                                    },
                                    modifier = Modifier.weight(1f),
                                    label = "page_transition"
                                ) { page ->
                                    when (page) {
                                        AppPage.HOME -> HomeScreen(
                                            state = state,
                                            onNavigate = { p, category -> viewModel.navigateTo(p, category) },
                                            onOpenProduct = { viewModel.openProductDetail(it) },
                                            onIncrementCart = { viewModel.incrementCart(it) },
                                            onDecrementCart = { viewModel.decrementCart(it) },
                                            onToggleWishlist = { viewModel.toggleWishlist(it) },
                                            remoteConfig = remoteConfig
                                        )

                                        AppPage.SHOP -> ShopScreen(
                                            state = state,
                                            onQuickSearch = { viewModel.updateSearchQuery(it) },
                                            onSelectCategory = { viewModel.selectCategory(it) },
                                            onSelectPriceRange = { viewModel.selectPriceRange(it) },
                                            onSelectSort = { viewModel.selectSort(it) },
                                            onResetFilters = { viewModel.resetFilters() },
                                            onOpenProduct = { viewModel.openProductDetail(it) },
                                            onIncrementCart = { viewModel.incrementCart(it) },
                                            onDecrementCart = { viewModel.decrementCart(it) },
                                            onToggleWishlist = { viewModel.toggleWishlist(it) },
                                            wishlistEnabled = featureFlags.wishlistEnabled
                                        )

                                        AppPage.PRODUCT_DETAIL -> {
                                            val selected = state.selectedProduct
                                            val liveProduct = remember(selected, state.products) {
                                                selected?.let { sel ->
                                                    state.products.firstOrNull { it.id == sel.id } ?: sel
                                                }
                                            }
                                            if (liveProduct != null) {
                                                ProductDetailScreen(
                                                    product = liveProduct,
                                                    quantityInCart = state.cartQuantityFor(liveProduct.id),
                                                    totalCartCount = state.cartCount,
                                                    isWishlisted = liveProduct.id in state.wishlistIds,
                                                    wishlistEnabled = featureFlags.wishlistEnabled,
                                                    currentUserId = currentUserId,
                                                    reviews = state.selectedProductReviews,
                                                    isLoadingReviews = state.isLoadingReviews,
                                                    isBusy = state.isBusy,
                                                    serviceAreaConfig = state.serviceAreaConfig,
                                                    onBack = { viewModel.closeProductDetail() },
                                                    onIncrement = { viewModel.incrementCart(liveProduct) },
                                                    onDecrement = { viewModel.decrementCart(liveProduct.id) },
                                                    onOpenCart = { viewModel.setCartSheetOpen(true) },
                                                    onToggleWishlist = { viewModel.toggleWishlist(liveProduct.id) },
                                                    onRequestQuote = { viewModel.openQuoteDialog(liveProduct) },
                                                    onSubmitReview = { rating, comment ->
                                                        viewModel.submitProductReview(liveProduct, rating, comment)
                                                    },
                                                    onDeleteReview = { viewModel.deleteProductReview(liveProduct.id) },
                                                    quoteRequestsEnabled = featureFlags.quoteRequestsEnabled,
                                                    productReviewsEnabled = featureFlags.productReviewsEnabled
                                                )
                                            } else {
                                                LaunchedEffect(Unit) {
                                                    viewModel.navigateTo(AppPage.SHOP, isBottomTab = true)
                                                }
                                            }
                                        }

                                        AppPage.ORDERS -> OrderTrackingScreen(
                                            state = state,
                                            onOpenInvoice = { viewModel.openInvoice(it) },
                                            onCancelOrder = { viewModel.cancelOrder(it) },
                                            onAcceptQuote = { viewModel.acceptQuote(it) },
                                            onRequestSignIn = {
                                                viewModel.requestSignInPrompt("Sign in with Google to view your orders, tax invoices, and bulk quotes.")
                                            }
                                        )

                                        AppPage.ACCOUNT -> AccountScreen(
                                            state = state,
                                            onNavigate = { viewModel.navigateTo(it) },
                                            onSaveProfile = { n, p -> viewModel.saveProfile(n, p) },
                                            onAddAddress = { l, r, ph, s, c, pin -> viewModel.addAddress(l, r, ph, s, c, pin) },
                                            onUpdateAddress = { id, l, r, ph, s, c, pin, def ->
                                                viewModel.updateAddress(id, l, r, ph, s, c, pin, def)
                                            },
                                            onSelectDefaultAddress = { viewModel.selectDefaultAddress(it) },
                                            onDeleteAddress = { viewModel.deleteAddress(it) },
                                            onOpenProduct = { viewModel.openProductDetail(it) },
                                            onIncrementCart = { viewModel.incrementCart(it) },
                                            onDecrementCart = { viewModel.decrementCart(it) },
                                            onToggleWishlist = { viewModel.toggleWishlist(it) },
                                            onSignOut = triggerSignOut,
                                            onRequestSignIn = {
                                                viewModel.requestSignInPrompt("Sign in with Google to save addresses, track orders, and manage your profile.")
                                            },
                                            onDeleteAccount = {
                                                viewModel.deleteAccount { triggerSignOut() }
                                            },
                                            wishlistEnabled = featureFlags.wishlistEnabled
                                        )

                                        AppPage.PROFILE_EDIT -> ProfileManagementScreen(
                                            state = state,
                                            onBack = { viewModel.navigateBack() },
                                            onNavigate = { viewModel.navigateTo(it) },
                                            onSaveProfile = { n, p -> viewModel.saveProfile(n, p) },
                                            onAddAddress = { l, r, ph, s, c, pin, def ->
                                                viewModel.addAddress(l, r, ph, s, c, pin, def)
                                            },
                                            onUpdateAddress = { id, l, r, ph, s, c, pin, def ->
                                                viewModel.updateAddress(id, l, r, ph, s, c, pin, def)
                                            },
                                            onSelectDefaultAddress = { viewModel.selectDefaultAddress(it) },
                                            onDeleteAddress = { viewModel.deleteAddress(it) }
                                        )

                                        AppPage.SECURITY -> SecurityCenterScreen(
                                            state = state,
                                            onBack = { viewModel.navigateBack() },
                                            onToggleScreenShield = { viewModel.toggleScreenShield(it) },
                                            onNavigate = { viewModel.navigateTo(it) },
                                            onDeleteAccount = {
                                                viewModel.deleteAccount { triggerSignOut() }
                                            }
                                        )

                                        AppPage.CHECKOUT -> CheckoutScreen(
                                            state = state,
                                            onBack = { viewModel.navigateBack() },
                                            onPlaceOrder = { n, e, ph, a, c, pin, pay, note, gstin ->
                                                viewModel.placeOrder(n, e, ph, a, c, pin, pay, note, gstin)
                                            },
                                            onRequestCurrentLocation = onRequestCurrentLocation
                                        )

                                        AppPage.ORDER_CONFIRMATION -> {
                                            val confirmed = state.lastConfirmedOrder
                                            if (confirmed != null) {
                                                OrderConfirmationScreen(
                                                    order = confirmed,
                                                    onViewInvoice = { viewModel.openInvoice(confirmed) },
                                                    onTrackOrder = { viewModel.navigateTo(AppPage.ORDERS, isBottomTab = true) },
                                                    onContinueShopping = { viewModel.navigateTo(AppPage.HOME, isBottomTab = true) }
                                                )
                                            } else {
                                                LaunchedEffect(Unit) {
                                                    viewModel.navigateTo(AppPage.HOME, isBottomTab = true)
                                                }
                                            }
                                        }

                                        AppPage.ABOUT -> AboutScreen(onBack = { viewModel.navigateBack() })
                                        AppPage.CONTACT -> ContactScreen(
                                            state = state,
                                            onBack = { viewModel.navigateBack() },
                                            onSubmitContact = { n, e, ph, subj, msg, cb ->
                                                viewModel.submitContact(n, e, ph, subj, msg, cb)
                                            }
                                        )
                                        AppPage.FAQ -> FaqScreen(onBack = { viewModel.navigateBack() })
                                        AppPage.PRIVACY_POLICY -> PrivacyPolicyScreen(onBack = { viewModel.navigateBack() })
                                        AppPage.TERMS -> TermsOfServiceScreen(onBack = { viewModel.navigateBack() })
                                    }
                                }
                            }

                            if (showFloatingCart) {
                                FloatingCartBar(
                                    cartCount = state.cartCount,
                                    cartTotal = state.cartGrossItemsTotal,
                                    savings = state.cartSavings,
                                    onOpenCart = { viewModel.setCartSheetOpen(true) },
                                    modifier = Modifier
                                        .align(Alignment.BottomCenter)
                                        .fillMaxWidth()
                                )
                            }
                        }
                    }
                }
            }

            if (state.isSignInSheetOpen && state.isGuestMode) {
                Surface(
                    color = CanvasBg,
                    modifier = Modifier.fillMaxSize()
                ) {
                    AuthSelectionScreen(
                        isAuthInProgress = authState.isAuthInProgress,
                        canNavigateBack = true,
                        sessionNotice = null,
                        errorMessage = authState.errorMessage,
                        isNetworkError = authState.isNetworkError,
                        customSubtitle = state.signInPromptMessage,
                        onBack = {
                            if (!authState.isAuthInProgress) {
                                authController.clearError()
                                viewModel.dismissSignInPrompt()
                            }
                        },
                        onContinueWithGoogle = onLaunchGoogleSignIn,
                        onDismissSessionNotice = { authController.dismissSessionNotice() },
                        onDismissError = { authController.clearError() },
                        onContinueAsGuest = {
                            authController.clearError()
                            viewModel.dismissSignInPrompt()
                        }
                    )
                }
            }
        }

        // --- MODALS & SHEETS ---

        if (state.isAiChatOpen && featureFlags.aiAssistantEnabled) {
            AiChatBottomSheet(
                state = state,
                onDismiss = { viewModel.setAiChatOpen(false) },
                onSendMessage = { viewModel.sendAiMessage(it) },
                onRetry = { viewModel.retryLastAiMessage() },
                onClearChat = { viewModel.clearAiChat() },
                onOpenProduct = { product ->
                    viewModel.setAiChatOpen(false)
                    viewModel.openProductDetail(product)
                },
                onAddToCart = { product ->
                    viewModel.incrementCart(product)
                },
                onReportMessage = { msgId, reason, details, excerpt ->
                    viewModel.reportAiMessage(msgId, reason, details, excerpt)
                },
                onCancelGeneration = { viewModel.cancelActiveAiRequest() }
            )
        }

        if (state.isCartSheetOpen) {
            CartBottomSheet(
                state = state,
                onDismiss = { viewModel.setCartSheetOpen(false) },
                onIncrement = { viewModel.incrementCart(it) },
                onDecrement = { viewModel.decrementCart(it) },
                onRemove = { viewModel.removeFromCart(it) },
                onProceedCheckout = {
                    viewModel.setCartSheetOpen(false)
                    viewModel.navigateTo(AppPage.CHECKOUT)
                }
            )
        }

        if (state.isAddressSheetOpen) {
            QuickAddressPickerSheet(
                addresses = state.addresses,
                isGuestMode = state.isGuestMode,
                onSelectAddress = { viewModel.selectDefaultAddress(it) },
                onAddAddressClick = {
                    viewModel.setAddressSheetOpen(false)
                    if (state.isGuestMode) {
                        viewModel.requestSignInPrompt("Sign in with Google to save your home or office delivery addresses.")
                    } else {
                        viewModel.navigateTo(AppPage.PROFILE_EDIT)
                    }
                },
                onDismiss = { viewModel.setAddressSheetOpen(false) }
            )
        }

        if (featureFlags.quoteRequestsEnabled) {
            state.quoteProduct?.let { product ->
                QuoteRequestDialog(
                    product = product,
                    defaultName = state.userProfile?.name.orEmpty(),
                    defaultEmail = state.userProfile?.email.orEmpty(),
                    defaultPhone = state.userProfile?.phone.orEmpty(),
                    isBusy = state.isBusy,
                    onDismiss = { viewModel.closeQuoteDialog() },
                    onSubmit = { name, email, phone, qty, notes ->
                        viewModel.submitQuote(product, name, email, phone, qty, notes)
                    }
                )
            }
        }

        state.activeInvoiceOrder?.let { order ->
            val items = if (state.activeInvoiceItems.isNotEmpty()) {
                state.activeInvoiceItems
            } else if (state.lastConfirmedOrder?.id == order.id) {
                state.lastConfirmedItems
            } else {
                emptyList()
            }
            TaxInvoiceDialog(
                order = order,
                items = items,
                onDismiss = { viewModel.closeInvoice() }
            )
        }
    }
}

@Composable
private fun OfflineStatusBanner() {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = SurfaceSoft,
        border = BorderStroke(1.dp, BorderHairline),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp)
            .testTag("offline_status_banner")
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Filled.CloudOff,
                contentDescription = null,
                tint = InkSecondary,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = "You appear to be offline — browsing cached catalog. Reconnect to place orders or chat with AI.",
                style = MaterialTheme.typography.bodySmall,
                color = InkSecondary
            )
        }
    }
}

private fun isDeviceOnline(context: Context): Boolean {
    return runCatching {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return true
        val activeNetwork = cm.activeNetwork ?: return false
        val capabilities = cm.getNetworkCapabilities(activeNetwork) ?: return false
        capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }.getOrDefault(true)
}
