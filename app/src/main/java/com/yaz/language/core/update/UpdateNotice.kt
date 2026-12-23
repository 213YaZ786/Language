package com.yaz.language.core.update

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import androidx.core.app.ActivityCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.yaz.language.R

/**
 * The download of an update in a notification: its progress, then gone
 * when Android's installer takes over, or a failure that opens the
 * release page. Silent, on a channel of its own.
 */
class UpdateNotice(private val context: Context, private val version: String) {

    private val notifications = NotificationManagerCompat.from(context)

    init {
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL, "Update download", NotificationManager.IMPORTANCE_LOW)
        )
    }

    fun progress(fraction: Float) {
        val percent = (fraction * 100).toInt().coerceIn(0, 100)
        post(
            base()
                .setContentText("Downloading")
                .setProgress(100, percent, percent == 0)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .build()
        )
    }

    fun failed(page: String) {
        val open = PendingIntent.getActivity(
            context, 0,
            Intent(Intent.ACTION_VIEW, Uri.parse(page)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        // GrapheneOS App Store's failure says what happened in a few words ("Installation failed"); the title names the
        // version that failed, the text where to get it.
        // https://github.com/GrapheneOS/AppStore/blob/main/app/src/main/res/values/strings.xml#notif_installation_failed
        post(
            base()
                .setContentTitle("Language $version was not installed")
                .setContentText("Download it from its page")
                .setContentIntent(open)
                .setAutoCancel(true)
                .build()
        )
    }

    fun cancel() = notifications.cancel(ID)

    private fun base() = NotificationCompat.Builder(context, CHANNEL)
        .setSmallIcon(R.drawable.ic_stat_language)
        .setContentTitle("Language $version")
        .setSilent(true)

    private fun post(note: android.app.Notification) {
        // The permission check before notify. areNotificationsEnabled stays: it also covers the user blocking the app's notifications.
        // https://raw.githubusercontent.com/android/snippets/main/compose/snippets/src/main/java/com/example/compose/snippets/notifications/NotificationsSnippets.kt#showNotification
        // not ported: ActivityCompat#requestPermissions TODO (platform: no activity to ask from)
        if (!notifications.areNotificationsEnabled()) return
        if (ActivityCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        runCatching { notifications.notify(ID, note) }
    }

    private companion object {
        const val CHANNEL = "update_download"
        const val ID = 7202
    }
}
