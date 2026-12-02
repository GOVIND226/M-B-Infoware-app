package com.mbinfoware.app.notifications

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import com.mbinfoware.app.MainActivity
import com.mbinfoware.app.R
import com.mbinfoware.app.security.SecurityVault
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlin.random.Random

class MbFirebaseMessagingService : FirebaseMessagingService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        ensureNotificationChannels(this)
    }

    @Suppress("DEPRECATION", "OVERRIDE_DEPRECATION")
    override fun onNewToken(token: String) {
        super.onNewToken(token)
        val uid = runCatching { Firebase.auth.currentUser?.uid }.getOrNull() ?: return
        if (uid.isBlank() || token.length < 20) return

        val appCtx = applicationContext
        serviceScope.launch {
            runCatching {
                val dbId = appCtx.getString(R.string.firestore_database_id)
                val db = if (dbId.isNotBlank() && dbId != "(default)") {
                    FirebaseFirestore.getInstance(dbId)
                } else {
                    FirebaseFirestore.getInstance()
                }
                val tokenId = "tok_${SecurityVault.sha256Hex(token).take(24)}"
                db.collection("users")
                    .document(uid)
                    .collection("fcm_tokens")
                    .document(tokenId)
                    .set(
                        mapOf(
                            "token" to token,
                            "platform" to "ANDROID",
                            "deviceLabel" to SecurityVault.currentDeviceLabel().take(120),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                    .await()
            }
        }
    }

    override fun onMessageReceived(message: RemoteMessage) {
        super.onMessageReceived(message)
        ensureNotificationChannels(this)

        val title = message.notification?.title
            ?: message.data["title"]
            ?: getString(R.string.app_name)
        val body = message.notification?.body
            ?: message.data["body"]
            ?: return
        val targetPage = message.data["target_page"].orEmpty()
        val channelId = if (targetPage.equals("QUOTES", ignoreCase = true)) {
            CHANNEL_QUOTE_UPDATES
        } else {
            CHANNEL_ORDER_UPDATES
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }

        val launchIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            if (targetPage.isNotBlank()) {
                putExtra(EXTRA_TARGET_PAGE, targetPage)
            }
        }
        val pendingIntent = PendingIntent.getActivity(
            this,
            targetPage.hashCode(),
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(this, channelId)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .build()

        runCatching {
            NotificationManagerCompat.from(this).notify(Random.nextInt(10_000, 99_999), notification)
        }
    }

    companion object {
        const val CHANNEL_ORDER_UPDATES = "mb_order_updates"
        const val CHANNEL_QUOTE_UPDATES = "mb_quote_updates"
        const val EXTRA_TARGET_PAGE = "target_page"

        fun ensureNotificationChannels(context: Context) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return

            val orderChannel = NotificationChannel(
                CHANNEL_ORDER_UPDATES,
                "Order & Delivery Updates",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Live status alerts when your M B Infoware order is packed, shipped, or delivered."
            }

            val quoteChannel = NotificationChannel(
                CHANNEL_QUOTE_UPDATES,
                "Bulk Quote & Store Updates",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "B2B bulk quotation pricing updates and showroom replies."
            }

            manager.createNotificationChannels(listOf(orderChannel, quoteChannel))
        }
    }
}
