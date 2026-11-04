package com.pricealert.dossier.alert

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.core.app.NotificationCompat
import com.pricealert.dossier.MainActivity
import com.pricealert.dossier.R
import com.pricealert.dossier.data.db.TriggeredEntity

/**
 * Loud looping alarm + vibration + full-screen notification, mirroring what the
 * old Phone channel did — but fully local. Rings until the user presses STOP.
 */
object AlarmPlayer {

    private const val CHANNEL_ID = "pa_alarm_channel"
    private const val NOTIFICATION_ID = 4421

    @Volatile private var player: MediaPlayer? = null
    @Volatile private var vibrator: Vibrator? = null

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(NotificationManager::class.java)
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Yildirim alerts",
            NotificationManager.IMPORTANCE_HIGH,
        ).apply {
            description = "Full-screen alarm when a tracked price crosses its target"
            setBypassDnd(true)
            enableVibration(false) // vibration is driven manually so it loops with the tone
            lockscreenVisibility = android.app.Notification.VISIBILITY_PUBLIC
        }
        manager.createNotificationChannel(channel)
    }

    @Synchronized
    fun start(context: Context, event: TriggeredEntity) {
        ensureChannel(context)
        stop(context)

        val alarmUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)

        runCatching {
            player = MediaPlayer().apply {
                setDataSource(context, alarmUri)
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ALARM)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                )
                isLooping = true
                setWakeMode(context, android.os.PowerManager.PARTIAL_WAKE_LOCK)
                prepare()
                start()
            }
        }

        val pattern = longArrayOf(0, 600, 350, 600, 350, 900)
        val vib = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            context.getSystemService(VibratorManager::class.java)?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }
        vib?.let {
            vibrator = it
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                it.vibrate(VibrationEffect.createWaveform(pattern, 0))
            } else {
                @Suppress("DEPRECATION")
                it.vibrate(pattern, 0)
            }
        }

        val fullScreen = Intent(context, AlertAlarmActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(AlertAlarmActivity.EXTRA_PAIR, event.pair)
            putExtra(AlertAlarmActivity.EXTRA_TARGET, event.target)
            putExtra(AlertAlarmActivity.EXTRA_NOTE, event.note)
            putExtra(AlertAlarmActivity.EXTRA_CHART_IMAGE, event.chartImagePath)
        }
        val fullScreenPi = PendingIntent.getActivity(
            context, 0, fullScreen,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val openApp = PendingIntent.getActivity(
            context, 1, Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val stopIntent = Intent(context, AlertAlarmActivity::class.java).apply {
            putExtra(AlertAlarmActivity.EXTRA_STOP, true)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val stopPi = PendingIntent.getActivity(
            context, 2, stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val chartBitmap = event.chartImagePath?.let { path -> BitmapFactory.decodeFile(path) }
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(event.pair.ifBlank { "Yildirim alert" })
            .setContentText(
                listOf(event.target, event.note.ifBlank {
                    when (event.source) {
                        "bearish_mss_5m" -> "Bearish MSS confirmed on 5m"
                        "bullish_mss_5m" -> "Bullish MSS confirmed on 5m"
                        "bearish_mss_1m" -> "Bearish MSS confirmed on 1m"
                        "bullish_mss_1m" -> "Bullish MSS confirmed on 1m"
                        else -> "target reached"
                    }
                })
                    .filter { it.isNotBlank() }.joinToString(" — ")
            )
            .setStyle(
                chartBitmap?.let {
                    NotificationCompat.BigPictureStyle()
                        .bigPicture(it)
                        .setBigContentTitle(event.pair)
                        .setSummaryText("Target ${event.target} · ${event.note}")
                } ?: NotificationCompat.BigTextStyle().bigText(event.note),
            )
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setOngoing(true)
            .setAutoCancel(false)
            .setContentIntent(openApp)
            .setFullScreenIntent(fullScreenPi, true)
            .addAction(R.drawable.ic_launcher_foreground, "STOP", stopPi)
            .build()

        val manager = context.getSystemService(NotificationManager::class.java)
        manager.notify(NOTIFICATION_ID, notification)

        // Also raise the alarm screen immediately when the app is already in the foreground.
        runCatching { context.startActivity(fullScreen) }
    }

    @Synchronized
    fun stop(context: Context) {
        runCatching { player?.stop() }
        runCatching { player?.release() }
        player = null
        runCatching { vibrator?.cancel() }
        vibrator = null
        runCatching {
            context.getSystemService(NotificationManager::class.java).cancel(NOTIFICATION_ID)
        }
    }
}
