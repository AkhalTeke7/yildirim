package com.pricealert.dossier.alert

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import androidx.core.content.ContextCompat
import com.pricealert.dossier.PriceAlertApp
import com.pricealert.dossier.data.PriceQuote
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONObject
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.math.min

/**
 * User-visible foreground monitor for BTC alerts. TradingView's embeddable widget
 * does not expose its internal market-data socket to host apps, so this consumes
 * Binance's documented public BTC/USDT mini-ticker stream instead.
 */
class BitcoinStreamService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val handler = Handler(Looper.getMainLooper())
    private var socket: WebSocket? = null
    private var retryMs = 1_000L
    private var reconnectQueued = false
    private var destroyed = false
    private var lastPrice = Double.NaN

    private val client by lazy {
        OkHttpClient.Builder()
            .pingInterval(20, TimeUnit.SECONDS)
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(0, TimeUnit.MILLISECONDS)
            .retryOnConnectionFailure(true)
            .build()
    }

    override fun onCreate() {
        super.onCreate()
        createChannel()
        val notification = buildNotification("Connecting to live BTC feed…")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
        connect()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int = START_STICKY

    private fun connect() {
        if (destroyed || socket != null) return
        reconnectQueued = false
        val request = Request.Builder()
            .url("wss://stream.binance.com:9443/ws/btcusdt@miniTicker")
            .build()
        socket = client.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                retryMs = 1_000L
                updateNotification("BTC live · Binance WebSocket connected")
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                val price = runCatching { JSONObject(text).optString("c").toDouble() }
                    .getOrNull()?.takeIf { it.isFinite() && it > 0 } ?: return
                if (price == lastPrice) return
                lastPrice = price
                val quote = PriceQuote(
                    symbol = "BITSTAMP:BTCUSD",
                    price = price,
                    change = 0.0,
                    display = String.format(Locale.US, "%.2f", price),
                )
                scope.launch {
                    val app = application as? PriceAlertApp ?: return@launch
                    app.alertEngine.processQuote(quote)
                    if (!app.alertEngine.hasEnabledBitcoinAlerts()) {
                        stopSelf()
                    } else {
                        updateNotification("BTC live · \$${quote.display} · Binance feed")
                    }
                }
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                this@BitcoinStreamService.socket = null
                scheduleReconnect()
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                this@BitcoinStreamService.socket = null
                updateNotification("BTC feed reconnecting…")
                scheduleReconnect()
            }
        })
    }

    private fun scheduleReconnect() {
        if (destroyed || reconnectQueued) return
        reconnectQueued = true
        val wait = retryMs
        retryMs = min(retryMs * 2, 60_000L)
        handler.postDelayed({
            reconnectQueued = false
            val app = application as? PriceAlertApp
            scope.launch {
                if (app?.alertEngine?.hasEnabledBitcoinAlerts() == true) {
                    handler.post { connect() }
                } else {
                    stopSelf()
                }
            }
        }, wait)
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "Live Bitcoin alert monitor", NotificationManager.IMPORTANCE_LOW)
                .apply { description = "Shows while an enabled Bitcoin alert is monitored in real time" },
        )
    }

    private fun buildNotification(message: String): Notification =
        androidx.core.app.NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(com.pricealert.dossier.R.drawable.ic_launcher_foreground)
            .setContentTitle("Price Alert · BTC")
            .setContentText(message)
            .setCategory(Notification.CATEGORY_SERVICE)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .build()

    private fun updateNotification(message: String) {
        getSystemService(NotificationManager::class.java)
            .notify(NOTIFICATION_ID, buildNotification(message))
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        destroyed = true
        handler.removeCallbacksAndMessages(null)
        socket?.close(1000, "No active BTC alerts")
        socket = null
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL_ID = "pa_btc_live_monitor"
        private const val NOTIFICATION_ID = 4430

        /** Starts or stops the persistent stream to match current enabled BTC alerts. */
        suspend fun sync(context: Context) {
            val app = context.applicationContext as? PriceAlertApp ?: return
            val intent = Intent(context, BitcoinStreamService::class.java)
            if (app.alertEngine.hasEnabledBitcoinAlerts()) {
                runCatching { ContextCompat.startForegroundService(context, intent) }
            } else {
                context.stopService(intent)
            }
        }
    }
}
