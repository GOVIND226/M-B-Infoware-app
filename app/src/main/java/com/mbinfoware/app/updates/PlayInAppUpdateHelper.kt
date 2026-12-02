package com.mbinfoware.app.updates

import android.app.Activity
import com.google.android.play.core.appupdate.AppUpdateManager
import com.google.android.play.core.appupdate.AppUpdateManagerFactory
import com.google.android.play.core.appupdate.AppUpdateOptions
import com.google.android.play.core.install.InstallStateUpdatedListener
import com.google.android.play.core.install.model.AppUpdateType
import com.google.android.play.core.install.model.InstallStatus
import com.google.android.play.core.install.model.UpdateAvailability

/**
 * Non-blocking Google Play In-App Update coordinator (`AppUpdateType.FLEXIBLE`).
 * Safely no-ops on USB/sideloaded debug or pre-release builds not installed from Google Play.
 */
class PlayInAppUpdateHelper(private val activity: Activity) {

    private val appUpdateManager: AppUpdateManager? = runCatching {
        AppUpdateManagerFactory.create(activity.applicationContext)
    }.getOrNull()

    private val installListener = InstallStateUpdatedListener { state ->
        if (state.installStatus() == InstallStatus.DOWNLOADED) {
            runCatching { appUpdateManager?.completeUpdate() }
        }
    }

    fun register() {
        runCatching { appUpdateManager?.registerListener(installListener) }
    }

    fun checkForAvailableUpdate() {
        val manager = appUpdateManager ?: return
        runCatching {
            manager.appUpdateInfo.addOnSuccessListener { info ->
                if (info.installStatus() == InstallStatus.DOWNLOADED) {
                    runCatching { manager.completeUpdate() }
                    return@addOnSuccessListener
                }
                if (info.updateAvailability() == UpdateAvailability.UPDATE_AVAILABLE &&
                    info.isUpdateTypeAllowed(AppUpdateType.FLEXIBLE)
                ) {
                    runCatching {
                        manager.startUpdateFlowForResult(
                            info,
                            activity,
                            AppUpdateOptions.newBuilder(AppUpdateType.FLEXIBLE).build(),
                            REQUEST_CODE_FLEXIBLE_UPDATE
                        )
                    }
                }
            }
        }
    }

    fun unregister() {
        runCatching { appUpdateManager?.unregisterListener(installListener) }
    }

    private companion object {
        const val REQUEST_CODE_FLEXIBLE_UPDATE = 4102
    }
}
