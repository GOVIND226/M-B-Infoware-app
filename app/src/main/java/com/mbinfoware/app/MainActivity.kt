package com.mbinfoware.app

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.view.WindowCompat
import com.mbinfoware.app.data.model.AppPage
import com.mbinfoware.app.notifications.MbFirebaseMessagingService
import com.mbinfoware.app.security.configureAppCheck
import com.mbinfoware.app.ui.MbInfowareRoot
import com.mbinfoware.app.ui.theme.MbInfowareTheme
import com.mbinfoware.app.updates.PlayInAppUpdateHelper

class MainActivity : ComponentActivity() {

    private lateinit var inAppUpdateHelper: PlayInAppUpdateHelper
    private var requestedTargetPage by mutableStateOf<AppPage?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (shouldEnforceWindowFlagSecure(isDebugBuild = BuildConfig.DEBUG, debugToggleEnabled = false)) {
            window.setFlags(
                WindowManager.LayoutParams.FLAG_SECURE,
                WindowManager.LayoutParams.FLAG_SECURE
            )
        }
        // Configure Firebase App Check with launch intent before any UI, ViewModels, or Firebase calls
        configureAppCheck(this, intent)
        MbFirebaseMessagingService.ensureNotificationChannels(this)
        requestedTargetPage = parseNotificationTargetPage(intent)

        inAppUpdateHelper = PlayInAppUpdateHelper(this).also {
            it.register()
            it.checkForAvailableUpdate()
        }

        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT)
        )
        setContent {
            MbInfowareTheme {
                MbInfowareRoot(
                    requestedTargetPage = requestedTargetPage,
                    onConsumeTargetPage = { requestedTargetPage = null },
                    onSystemBarsStyleChanged = { lightStatusBars, lightNavigationBars ->
                        val controller = WindowCompat.getInsetsController(window, window.decorView)
                        controller.isAppearanceLightStatusBars = lightStatusBars
                        controller.isAppearanceLightNavigationBars = lightNavigationBars
                    },
                    onToggleScreenShield = { enabled ->
                        if (shouldEnforceWindowFlagSecure(isDebugBuild = BuildConfig.DEBUG, debugToggleEnabled = enabled)) {
                            window.setFlags(
                                WindowManager.LayoutParams.FLAG_SECURE,
                                WindowManager.LayoutParams.FLAG_SECURE
                            )
                        } else {
                            window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
                        }
                    }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        parseNotificationTargetPage(intent)?.let { requestedTargetPage = it }
    }

    override fun onResume() {
        super.onResume()
        if (::inAppUpdateHelper.isInitialized) {
            inAppUpdateHelper.checkForAvailableUpdate()
        }
    }

    override fun onDestroy() {
        if (::inAppUpdateHelper.isInitialized) {
            inAppUpdateHelper.unregister()
        }
        super.onDestroy()
    }

    private fun parseNotificationTargetPage(intent: Intent?): AppPage? {
        val raw = intent?.getStringExtra(MbFirebaseMessagingService.EXTRA_TARGET_PAGE)?.trim().orEmpty()
        return when {
            raw.equals("ORDERS", ignoreCase = true) || raw.equals("QUOTES", ignoreCase = true) -> AppPage.ORDERS
            else -> null
        }
    }
}

internal fun shouldEnforceWindowFlagSecure(isDebugBuild: Boolean, debugToggleEnabled: Boolean): Boolean {
    return !isDebugBuild || debugToggleEnabled
}
