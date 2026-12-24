package app.rujiu.android.proactive

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import app.rujiu.android.MainActivity
import app.rujiu.android.R

/** Posts one local notification per proactive message; tapping it deep-links into the chat. */
class ProactiveNotifier(
    context: Context,
) {
    private val appContext = context.applicationContext
    private val manager = NotificationManagerCompat.from(appContext)

    init {
        createChannel()
    }

    fun notifyProactive(
        chatId: String,
        title: String,
        body: String,
    ): Boolean {
        if (!canPost()) return false
        createChannel()
        val intent =
            Intent(appContext, MainActivity::class.java).apply {
                action = ACTION_OPEN_CHAT
                data = deepLink(chatId)
                putExtra(EXTRA_CHAT_ID, chatId)
                addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            }
        val pending =
            PendingIntent.getActivity(
                appContext,
                chatId.hashCode(),
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        val notification =
            NotificationCompat
                .Builder(appContext, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_launcher)
                .setContentTitle(title.ifBlank { "如旧" })
                .setContentText(body)
                .setStyle(NotificationCompat.BigTextStyle().bigText(body))
                .setAutoCancel(true)
                .setOnlyAlertOnce(true)
                .setCategory(NotificationCompat.CATEGORY_MESSAGE)
                .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
                .setContentIntent(pending)
                .build()
        return try {
            manager.notify(notificationId(chatId), notification)
            true
        } catch (_: SecurityException) {
            false
        }
    }

    /** Used by "clear all data"; no notification or channel setting may survive the wipe. */
    fun cancelAll() {
        manager.cancelAll()
        appContext.getSystemService(NotificationManager::class.java)?.deleteNotificationChannel(CHANNEL_ID)
    }

    private fun canPost(): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(appContext, Manifest.permission.POST_NOTIFICATIONS) !=
                PackageManager.PERMISSION_GRANTED
            ) {
                return false
            }
        }
        return manager.areNotificationsEnabled()
    }

    private fun createChannel() {
        val channel =
            NotificationChannel(
                CHANNEL_ID,
                "主动消息",
                NotificationManager.IMPORTANCE_DEFAULT,
            ).apply {
                description = "像真人一样主动来找你的消息"
            }
        appContext.getSystemService(NotificationManager::class.java)?.createNotificationChannel(channel)
    }

    private fun notificationId(chatId: String): Int = 0x5000 + (chatId.hashCode() and 0x0FFF)

    companion object {
        const val CHANNEL_ID = "proactive_messages"
        const val ACTION_OPEN_CHAT = "app.rujiu.android.action.OPEN_CHAT"
        const val EXTRA_CHAT_ID = "app.rujiu.android.extra.PROACTIVE_CHAT_ID"

        fun deepLink(chatId: String): Uri = "rujiu://chat/${Uri.encode(chatId)}".toUri()
    }
}
