package com.pricealert.dossier.alert

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.net.wifi.WifiManager
import androidx.core.content.ContextCompat
import com.pricealert.dossier.PriceAlertApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** Keeps the shared TradingView quote feed alive while one or more alerts are armed. */
class TradingViewStreamService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var wakeLock: PowerManager.WakeLock? = null
    private var wifiLock: WifiManager.WifiLock? = null

    override fun onCreate() {
        super.onCreate()
        // Android 12+/14 throws when the OS refuses the foreground promotion
        // (battery saver, background start, revoked notification permission).
        // Letting that escape onCreate would kill the process behind a black screen
        // even though the in-process alert engine keeps working without the service.
        val promoted = runCatching {
            createChannel()
            val notification = buildNotification("Connecting to TradingView live quotes…")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
        }.onFailure {
            android.util.Log.e("Yildirim", "foreground monitor could not start", it)
        }.isSuccess
        if (!promoted) {
            stopSelf()
            return
        }

        val app = application as? PriceAlertApp ?: return
        // Keep the CPU and Wi-Fi radio awake while alerts are armed so a locked
        // screen does not silently stop the quote WebSocket.
        runCatching {
            val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
            wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "Yildirim:AlertFeed").apply {
                setReferenceCounted(false)
                acquire()
            }
            val wm = applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
            wifiLock = wm.createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "Yildirim:AlertWifi").apply {
                setReferenceCounted(false)
                acquire()
            }
        }
        runCatching { app.tradingViewFeed.acquire(this) }
        // A time alert is fired by the clock, not by a quote: this beat is what
        // makes a vertical level ring even when the market feed is silent.
        scope.launch {
            while (isActive) {
                runCatching { app.alertEngine.processTimeAlerts() }
                delay(TIME_TICK_MS)
            }
        }
        scope.launch {
            app.tradingViewFeed.status.collect { status ->
                updateNotification(status)
            }
        }
        scope.launch {
            app.tradingViewFeed.ticks.collect { quote ->
                runCatching {
                    val triggered = app.alertEngine.processQuote(quote)
                    // The same tick also settles a journal entry that has reached
                    // its own stop or target. This is the copy that matters: it
                    // runs in the foreground service, so an entry is closed while
                    // the screen is off and the app is not in the foreground.
                    // The app graph is built in Application.onCreate, which always
                    // runs before this service; the guard is here so a partially built
                    // process can never take the monitor down with an
                    // UninitializedPropertyAccessException.
                    //
                    // `hasJournalTracker` rather than `app::journalTracker.isInitialized`:
                    // `isInitialized` is only readable from inside the class that owns
                    // the `lateinit`, and this is not it.
                    val watchingJournal = if (app.hasJournalTracker) {
                        runCatching { app.journalTracker.onQuote(quote) }
                        runCatching { app.journalTracker.hasOpenEntries() }.getOrDefault(false)
                    } else false
                    if (triggered > 0 && !app.alertEngine.hasEnabledAlerts() && !watchingJournal) {
                        stopSelf()
                    }
                }
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int = START_STICKY

    private fun createChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "TradingView live alert monitor", NotificationManager.IMPORTANCE_LOW)
                .apply { description = "Shows while enabled price alerts are monitored in real time" },
        )
    }

    private fun buildNotification(message: String): Notification =
        androidx.core.app.NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(com.pricealert.dossier.R.drawable.ic_launcher_foreground)
            .setContentTitle("Yildirim · TradingView")
            .setContentText(message)
            .setCategory(Notification.CATEGORY_SERVICE)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .build()

    private fun updateNotification(message: String) {
        getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, buildNotification(message))
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        (application as? PriceAlertApp)?.tradingViewFeed?.release(this)
        runCatching { wakeLock?.takeIf { it.isHeld }?.release() }
        runCatching { wifiLock?.takeIf { it.isHeld }?.release() }
        wakeLock = null
        wifiLock = null
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL_ID = "pa_tv_live_monitor"
        private const val NOTIFICATION_ID = 4430

        /** One second is the resolution of a time alert; ticks cost nothing when none is armed. */
        private const val TIME_TICK_MS = 1_000L

        /**
         * Starts/stops the foreground monitor.
         *
         * It runs while there is an enabled alert **or** an open journal entry:
         * an entry waiting for its stop or target is exactly the thing that has to
         * be watched with the screen off, and stopping the service the moment the
         * last alert was cancelled is what would leave one hanging forever.
         */
        suspend fun sync(context: Context) {
            val app = context.applicationContext as? PriceAlertApp ?: return
            val intent = Intent(context, TradingViewStreamService::class.java)
            val journalWaiting = app.hasJournalTracker &&
                runCatching { app.journalTracker.hasOpenEntries() }.getOrDefault(false)
            if (app.alertEngine.hasEnabledAlerts() || journalWaiting) {
                runCatching { ContextCompat.startForegroundService(context, intent) }
            } else {
                context.stopService(intent)
            }
        }
    }
}
