package com.pricealert.dossier.data.admin

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.pricealert.dossier.MainActivity
import com.pricealert.dossier.R

/** Posts the admin panel's announcements as ordinary notifications, with the picture when there is one. */
object AdminNotifier {
    private const val CHANNEL_ID = "pa_admin_channel"
    private const val ID_BASE = 7_000_000

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val channel = NotificationChannel(CHANNEL_ID, "Announcements", NotificationManager.IMPORTANCE_HIGH).apply {
            description = "Messages from the Yildirim team"
        }
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    /** @return true when the OS accepted the notification. */
    fun show(context: Context, item: InboxItem, picture: Bitmap?): Boolean {
        ensureChannel(context)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return false
        if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) return false

        // Tapping always lands in the inbox, where the link button and the full picture live.
        val open = Intent(context, MainActivity::class.java)
            .putExtra(AdminNav.EXTRA, "inbox")
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        val pending = PendingIntent.getActivity(
            context, (ID_BASE + item.id).toInt(), open,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val critical = item.level == "critical"
        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(item.title)
            .setContentText(item.body)
            .setPriority(if (critical) NotificationCompat.PRIORITY_MAX else NotificationCompat.PRIORITY_HIGH)
            .setCategory(if (critical) NotificationCompat.CATEGORY_ALARM else NotificationCompat.CATEGORY_MESSAGE)
            .setContentIntent(pending)
            .setAutoCancel(true)
        if (picture != null) {
            builder.setLargeIcon(picture)
            builder.setStyle(
                NotificationCompat.BigPictureStyle()
                    .bigPicture(picture)
                    .bigLargeIcon(null as Bitmap?)
                    .setSummaryText(item.body),
            )
        } else {
            builder.setStyle(NotificationCompat.BigTextStyle().bigText(item.body))
        }
        return try {
            NotificationManagerCompat.from(context).notify((ID_BASE + item.id).toInt(), builder.build())
            true
        } catch (_: SecurityException) {
            false
        }
    }

    /** The admin withdrew a message: take its notification down too. */
    fun cancel(context: Context, ids: Collection<Long>) {
        val manager = NotificationManagerCompat.from(context)
        ids.forEach { manager.cancel((ID_BASE + it).toInt()) }
    }
}
