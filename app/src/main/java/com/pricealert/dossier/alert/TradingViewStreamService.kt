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
import com.pricealert.dossier.data.TRACKED_PAIRS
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
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlin.math.min

/**
 * On-device TradingView quote stream, kept alive only while alerts are enabled.
 * The ticker widget has no public data API; this speaks the same undocumented
 * quote-session protocol used internally by TradingView's web clients.
 */
class TradingViewStreamService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val handler = Handler(Looper.getMainLooper())
    private val lastPrices = mutableMapOf<String, Double>()
    private var socket: WebSocket? = null
    private var quoteSession = ""
    private var retryMs = 1_000L
    private var reconnectQueued = false
    private var destroyed = false
    @Volatile private var lastNoticeAt = 0L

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
        val notification = buildNotification("Connecting to TradingView live quotes…")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
        connect()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int = START_STICKY

    private fun connect() {
        if (destroyed || socket != null) return
        reconnectQueued = false
        quoteSession = "qs_" + UUID.randomUUID().toString().replace("-", "").take(12)
        val request = Request.Builder()
            .url(WIDGET_SOCKET_URL)
            .header("Origin", "https://www.tradingview.com")
            .header("Referer", "https://www.tradingview.com/widget-docs/widgets/tickers/tickers/?options=%257B%2522hideChart%2522%253Atrue%257D")
            .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/120 Mobile Safari/537.36")
            .build()
        socket = client.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                retryMs = 1_000L
                send("set_auth_token", JSONArray().put("unauthorized_user_token"))
                send("set_locale", JSONArray().put("en").put("US"))
                send("quote_create_session", JSONArray().put(quoteSession))
                val fields = JSONArray().put(quoteSession)
                listOf("lp", "ch", "chp", "lp_time", "current_session", "exchange", "short_name", "pro_name").forEach { field -> fields.put(field) }
                send("quote_set_fields", fields)
                TRACKED_PAIRS.forEach { meta ->
                    send(
                        "quote_add_symbols",
                        JSONArray().put(quoteSession).put(meta.symbol)
                            .put(JSONObject().put("flags", JSONArray().put("force_permission"))),
                    )
                }
                val fast = JSONArray().put(quoteSession)
                TRACKED_PAIRS.forEach { fast.put(it.symbol) }
                send("quote_fast_symbols", fast)
                updateNotification("Connected · subscribing to ${TRACKED_PAIRS.size} markets")
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                unpack(text).forEach { packet ->
                    if (packet.startsWith("~h~")) {
                        sendRaw(packet)
                        return@forEach
                    }
                    runCatching { JSONObject(packet) }.getOrNull()?.let(::handlePacket)
                }
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                this@TradingViewStreamService.socket = null
                scheduleReconnect()
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                this@TradingViewStreamService.socket = null
                updateNotification("TradingView feed reconnecting…")
                scheduleReconnect()
            }
        })
    }

    private fun handlePacket(packet: JSONObject) {
        if (packet.optString("m") != "qsd") return
        val args = packet.optJSONArray("p") ?: return
        if (args.length() < 2 || args.optString(0) != quoteSession) return
        val quote = args.optJSONObject(1) ?: return
        if (quote.optString("s") != "ok") return
        val symbol = quote.optString("n")
        val values = quote.optJSONObject("v") ?: return
        if (!values.has("lp") || values.isNull("lp")) return
        val price = values.optDouble("lp", Double.NaN)
        if (!price.isFinite() || price <= 0) return
        if (lastPrices[symbol] == price) return
        lastPrices[symbol] = price
        val meta = TRACKED_PAIRS.firstOrNull { it.symbol == symbol } ?: return
        val change = values.optDouble("chp", 0.0)
        val quoteData = PriceQuote(
            symbol = symbol,
            price = price,
            change = change,
            display = String.format(Locale.US, "%.${meta.fixed}f", price),
        )
        scope.launch {
            val app = application as? PriceAlertApp ?: return@launch
            val triggered = app.alertEngine.processQuote(quoteData)
            if (triggered > 0 && !app.alertEngine.hasEnabledAlerts()) stopSelf()
            else if (System.currentTimeMillis() - lastNoticeAt >= 15_000L) {
                lastNoticeAt = System.currentTimeMillis()
                updateNotification("Live · ${meta.pair} · ${quoteData.display} · TradingView")
            }
        }
    }

    /** TradingView frames concatenate one or more ~m~length~m~payload packets. */
    private fun unpack(raw: String): List<String> {
        val packets = mutableListOf<String>()
        var cursor = 0
        while (cursor < raw.length) {
            if (!raw.startsWith("~m~", cursor)) {
                val heartbeatAt = raw.indexOf("~h~", cursor)
                if (heartbeatAt < 0) break
                val end = raw.indexOf('~', heartbeatAt + 3).let { if (it < 0) raw.length else it }
                packets += raw.substring(heartbeatAt, end)
                cursor = end
                continue
            }
            val lengthEnd = raw.indexOf("~m~", cursor + 3)
            if (lengthEnd < 0) break
            val length = raw.substring(cursor + 3, lengthEnd).toIntOrNull() ?: break
            val bodyStart = lengthEnd + 3
            val bodyEnd = bodyStart + length
            if (bodyEnd > raw.length) break
            packets += raw.substring(bodyStart, bodyEnd)
            cursor = bodyEnd
        }
        return packets
    }

    private fun send(method: String, params: JSONArray) {
        val json = JSONObject().put("m", method).put("p", params).toString()
        sendRaw(json)
    }

    private fun sendRaw(payload: String) {
        val current = socket ?: return
        current.send("~m~${payload.length}~m~$payload")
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
                if (app?.alertEngine?.hasEnabledAlerts() == true) handler.post { connect() }
                else stopSelf()
            }
        }, wait)
    }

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
            .setContentTitle("Price Alert · TradingView")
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
        destroyed = true
        handler.removeCallbacksAndMessages(null)
        socket?.close(1000, "No enabled alerts")
        socket = null
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        // Endpoint/context copied from the user's Tickers widget WebSocket URL.
        // HTML's `&amp;` separators are decoded to ordinary `&` in the request URL.
        private const val WIDGET_SOCKET_URL =
            "wss://widgetdata.tradingview.com/socket.io/websocket?api_key=tradingview&ancestor-origin=www.tradingview.com&page-uri=www.tradingview.com%2Fwidget-docs%2Fwidgets%2Ftickers%2Ftickers%2F%3Foptions%3D%25257B%252522hideChart%252522%25253Atrue%25257D"
        private const val CHANNEL_ID = "pa_tv_live_monitor"
        private const val NOTIFICATION_ID = 4430

        /** Start/stop the live quote stream to match enabled alerts in Room. */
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
