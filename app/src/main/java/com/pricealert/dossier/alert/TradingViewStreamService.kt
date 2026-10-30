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
import androidx.core.content.ContextCompat
import com.pricealert.dossier.PriceAlertApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch

/** Keeps the shared TradingView quote feed alive while one or more alerts are armed. */
class TradingViewStreamService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        createChannel()
        val notification = buildNotification("Connecting to TradingView live quotes…")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }

        val app = application as? PriceAlertApp ?: return
        app.tradingViewFeed.acquire(this)
        scope.launch {
            app.tradingViewFeed.status.collect { status ->
                updateNotification(status)
            }
        }
        scope.launch {
            app.tradingViewFeed.ticks.collect { quote ->
                val triggered = app.alertEngine.processQuote(quote)
                if (triggered > 0 && !app.alertEngine.hasEnabledAlerts()) stopSelf()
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
<<<<<<< HEAD
            .setContentTitle("Price Alert · TradingView")
=======
            .setContentTitle("Yildirim · TradingView")
>>>>>>> f78e222c67aeb09e84429e3f5b0ab5e2be289ddb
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
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL_ID = "pa_tv_live_monitor"
        private const val NOTIFICATION_ID = 4430

        /** Starts/stops the foreground monitor based on enabled alerts in Room. */
        suspend fun sync(context: Context) {
            val app = context.applicationContext as? PriceAlertApp ?: return
            val intent = Intent(context, TradingViewStreamService::class.java)
            if (app.alertEngine.hasEnabledAlerts()) {
                runCatching { ContextCompat.startForegroundService(context, intent) }
            } else {
                context.stopService(intent)
            }
        }
    }
}
