package com.pricealert.dossier.alert

import android.app.ActivityManager
import android.app.KeyguardManager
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
import android.os.PowerManager
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.widget.Toast
import androidx.core.app.NotificationCompat
import com.pricealert.dossier.MainActivity
import com.pricealert.dossier.R
import com.pricealert.dossier.data.db.TriggeredEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Loud looping alarm + vibration + full-screen alarm screen (`AlertAlarmActivity`).
 * Rings until the user taps Snooze or Dismiss.
 */
object AlarmPlayer {

    private const val CHANNEL_ID = "pa_alarm_channel"
    private const val QUIET_CHANNEL_ID = "pa_alarm_ongoing_channel"
    private const val NOTIFICATION_ID = 4421
    const val DEFAULT_SNOOZE_MS = 5 * 60_000L

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    @Volatile private var player: MediaPlayer? = null
    @Volatile private var vibrator: Vibrator? = null
    @Volatile private var activeEvent: TriggeredEntity? = null
    @Volatile private var activeState: String = ""
    @Volatile private var screenVisible: Boolean = false
    @Volatile private var snoozeJob: Job? = null
    @Volatile private var snoozeWakeLock: PowerManager.WakeLock? = null

    val isRinging: Boolean
        get() = player != null || vibrator != null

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
        val quietChannel = NotificationChannel(
            QUIET_CHANNEL_ID,
            "Yildirim active alarm",
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = "Ongoing controls while an alarm is ringing in the background"
            setSound(null, null)
            enableVibration(false)
            lockscreenVisibility = android.app.Notification.VISIBILITY_PUBLIC
        }
        manager.createNotificationChannel(channel)
        manager.createNotificationChannel(quietChannel)
    }

    @Synchronized
    fun start(context: Context, event: TriggeredEntity, state: String = "") {
        val appContext = context.applicationContext
        ensureChannel(appContext)
        stop(appContext, cancelSnooze = true)

        activeEvent = event
        activeState = state

        val alarmUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)

        runCatching {
            player = MediaPlayer().apply {
                setDataSource(appContext, alarmUri)
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ALARM)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                )
                isLooping = true
                setWakeMode(appContext, PowerManager.PARTIAL_WAKE_LOCK)
                prepare()
                start()
            }
        }

        val pattern = longArrayOf(0, 600, 350, 600, 350, 900)
        val vib = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            appContext.getSystemService(VibratorManager::class.java)?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            appContext.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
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

        val fullScreen = buildAlarmIntent(appContext, event, state)
        val keyguard = appContext.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
        val isLocked = keyguard?.isKeyguardLocked == true
        val activityManager = appContext.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val appInForeground = activityManager?.runningAppProcesses?.any {
            it.pid == android.os.Process.myPid() &&
                it.importance == ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND
        } == true

        if (!isLocked && (screenVisible || appInForeground)) {
            val launched = runCatching { appContext.startActivity(fullScreen) }.isSuccess
            if (!launched) {
                postNotification(appContext, event, state, headsUp = true)
            }
        } else {
            postNotification(appContext, event, state, headsUp = !screenVisible)
            runCatching { appContext.startActivity(fullScreen) }
        }
    }

    private fun buildAlarmIntent(context: Context, event: TriggeredEntity, state: String): Intent =
        Intent(context, AlertAlarmActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(AlertAlarmActivity.EXTRA_PAIR, event.pair)
            putExtra(AlertAlarmActivity.EXTRA_TARGET, event.target)
            putExtra(AlertAlarmActivity.EXTRA_NOTE, event.note)
            putExtra(AlertAlarmActivity.EXTRA_SOURCE, event.source)
            putExtra(AlertAlarmActivity.EXTRA_STATE, state)
            putExtra(AlertAlarmActivity.EXTRA_CHART_IMAGE, event.chartImagePath)
        }

    private fun postNotification(
        context: Context,
        event: TriggeredEntity,
        state: String,
        headsUp: Boolean,
    ) {
        val fullScreen = buildAlarmIntent(context, event, state)
        val fullScreenPi = PendingIntent.getActivity(
            context, 0, fullScreen,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val openApp = PendingIntent.getActivity(
            context, 1, Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val snoozeIntent = Intent(context, AlertAlarmActivity::class.java).apply {
            putExtra(AlertAlarmActivity.EXTRA_SNOOZE, true)
            putExtra(AlertAlarmActivity.EXTRA_PAIR, event.pair)
            putExtra(AlertAlarmActivity.EXTRA_TARGET, event.target)
            putExtra(AlertAlarmActivity.EXTRA_NOTE, event.note)
            putExtra(AlertAlarmActivity.EXTRA_SOURCE, event.source)
            putExtra(AlertAlarmActivity.EXTRA_STATE, state)
            putExtra(AlertAlarmActivity.EXTRA_CHART_IMAGE, event.chartImagePath)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val snoozePi = PendingIntent.getActivity(
            context, 3, snoozeIntent,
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

        val subtitle = formatAlarmHeadline(event.target, event.source, state)
        val contentLine = listOf(subtitle, event.note.takeIf { it.isNotBlank() && event.source != "test" }.orEmpty())
            .filter { it.isNotBlank() }
            .joinToString(" — ")
        val chartBitmap = event.chartImagePath?.let { path -> BitmapFactory.decodeFile(path) }
        val builder = NotificationCompat.Builder(context, if (headsUp) CHANNEL_ID else QUIET_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(event.pair.ifBlank { "Yildirim alert" })
            .setContentText(contentLine)
            .setStyle(
                chartBitmap?.let {
                    NotificationCompat.BigPictureStyle()
                        .bigPicture(it)
                        .setBigContentTitle(event.pair)
                        .setSummaryText(contentLine)
                } ?: NotificationCompat.BigTextStyle().bigText(contentLine),
            )
            .setPriority(if (headsUp) NotificationCompat.PRIORITY_MAX else NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setOngoing(true)
            .setOnlyAlertOnce(!headsUp)
            .setAutoCancel(false)
            .setContentIntent(if (headsUp) fullScreenPi else openApp)
            .addAction(R.drawable.ic_launcher_foreground, "Snooze", snoozePi)
            .addAction(R.drawable.ic_launcher_foreground, "Dismiss", stopPi)

        if (headsUp) {
            builder.setFullScreenIntent(fullScreenPi, true)
        }

        val manager = context.getSystemService(NotificationManager::class.java)
        manager.notify(NOTIFICATION_ID, builder.build())
    }

    /**
     * Called when `AlertAlarmActivity` becomes visible on screen so the system
     * heads-up notification banner does not sit on top of the full-screen alarm UI.
     */
    @Synchronized
    fun onScreenResumed(context: Context) {
        screenVisible = true
        runCatching {
            context.getSystemService(NotificationManager::class.java).cancel(NOTIFICATION_ID)
        }
    }

    /**
     * If the user leaves `AlertAlarmActivity` while the alarm is still ringing
     * (e.g. Home gesture), keep a quiet ongoing notification in the shade so they
     * can still tap Snooze or Dismiss.
     */
    @Synchronized
    fun onScreenStopped(context: Context) {
        screenVisible = false
        val event = activeEvent
        if (isRinging && event != null) {
            runCatching { postNotification(context.applicationContext, event, activeState, headsUp = false) }
        }
    }

    /**
     * Silences the current alarm and schedules it to ring again after [durationMs].
     */
    @Synchronized
    fun snooze(
        context: Context,
        event: TriggeredEntity,
        state: String = "",
        durationMs: Long = DEFAULT_SNOOZE_MS,
    ) {
        val appContext = context.applicationContext
        stop(appContext, cancelSnooze = true)
        runCatching {
            val pm = appContext.getSystemService(Context.POWER_SERVICE) as? PowerManager
            snoozeWakeLock = pm?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "Yildirim:AlarmSnooze")?.apply {
                setReferenceCounted(false)
                acquire(durationMs + 10_000L)
            }
        }
        snoozeJob = scope.launch {
            delay(durationMs)
            releaseSnoozeWakeLock()
            start(appContext, event, state)
        }
        val minutes = (durationMs / 60_000L).coerceAtLeast(1L)
        runCatching {
            Toast.makeText(appContext, "Snoozed for $minutes min", Toast.LENGTH_SHORT).show()
        }
    }

    private fun releaseSnoozeWakeLock() {
        runCatching { snoozeWakeLock?.takeIf { it.isHeld }?.release() }
        snoozeWakeLock = null
    }

    @Synchronized
    fun stop(context: Context, cancelSnooze: Boolean = true) {
        if (cancelSnooze) {
            snoozeJob?.cancel()
            snoozeJob = null
            releaseSnoozeWakeLock()
        }
        activeEvent = null
        activeState = ""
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
