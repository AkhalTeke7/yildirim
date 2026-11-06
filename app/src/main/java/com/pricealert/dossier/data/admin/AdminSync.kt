package com.pricealert.dossier.data.admin

import android.content.Context
import android.util.Log
import com.pricealert.dossier.BuildConfig
import com.pricealert.dossier.CrashReport
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale
import java.util.UUID
import java.util.concurrent.TimeUnit

/**
 * Talks to the Cloudflare admin Worker: pulls feature switches and announcements, files the
 * announcements in the inbox, shows them as notifications (with their picture), and reports
 * delivery, opens and crashes back.
 *
 * There is no Firebase here on purpose — Google's push service is unreliable or blocked for
 * many users, and the app already keeps a foreground service alive while alerts are armed.
 * One small request a minute (the admin can slow it down) works wherever Cloudflare is reachable.
 */
class AdminSync(private val context: Context, http: OkHttpClient) {

    private val prefs = context.getSharedPreferences("admin_sync", Context.MODE_PRIVATE)
    private val client = http.newBuilder()
        .callTimeout(25, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()

    init {
        AdminImages.init(http)
    }

    /** Stable random id, never derived from the hardware. Cleared on reinstall. */
    private val deviceId: String
        get() = prefs.getString("device_id", null) ?: UUID.randomUUID().toString().also {
            prefs.edit().putString("device_id", it).apply()
        }

    /** Runs until the scope is cancelled. Never throws. */
    suspend fun run(scope: CoroutineScope) {
        FeatureGate.load(context)
        InboxStore.load(context)
        if (!AdminConfig.configured) {
            Log.w(TAG, "AdminConfig is not filled in; admin sync disabled")
            return
        }
        var failures = 0
        while (scope.isActive) {
            val next = runCatching { syncOnce() }
                .onFailure { Log.w(TAG, "sync failed: ${it.message}") }
                .getOrNull()
            if (next == null) failures++ else failures = 0
            val base = next ?: AdminConfig.DEFAULT_POLL_SECONDS
            // Back off while the Worker is unreachable: 1x, 2x, 4x ... capped at 5 minutes.
            val wait = if (failures == 0) base else minOf(300, base * (1 shl minOf(failures, 4)))
            delay(wait * 1000L)
        }
    }

    /** One round trip. @return the poll interval the server asks for, in seconds. */
    suspend fun syncOnce(): Int = withContext(Dispatchers.IO) {
        val cursor = if (prefs.contains("cursor")) prefs.getLong("cursor", 0L) else null
        val path = "/api/sync" + (cursor?.let { "?since=$it" } ?: "")
        val root = client.newCall(request(path).build()).execute().use { response ->
            if (!response.isSuccessful) error("HTTP ${response.code}")
            JSONObject(response.body?.string().orEmpty())
        }
        val config = root.getJSONObject("config")
        applyConfig(config)

        val backlog = root.optBoolean("backlog", false)
        val incoming = parseMessages(root.optJSONArray("messages"), backlog)
        val fresh = InboxStore.merge(context, incoming.map { it.item })

        // Messages the admin took back disappear from the inbox and the notification shade.
        val revoked = root.optJSONArray("revoked")?.let { a -> (0 until a.length()).map { a.getLong(it) } }.orEmpty()
        if (revoked.isNotEmpty()) {
            InboxStore.remove(context, revoked)
            AdminNotifier.cancel(context, revoked)
        }

        // A fresh install files its history silently; only genuinely new messages ring.
        if (!backlog) {
            val pushIds = incoming.filter { it.push }.map { it.item.id }.toSet()
            val delivered = mutableListOf<Long>()
            for (item in fresh) {
                if (item.id !in pushIds) continue
                val picture = AdminImages.load(item.imageUrl)
                AdminNotifier.show(context, item, picture)
                delivered += item.id
            }
            InboxStore.queueReceipt(context, "delivered", delivered)
        }
        // Advance even if the OS refused to show them (notifications off): replaying old
        // announcements the moment a user re-enables them would be worse than missing them.
        prefs.edit().putLong("cursor", root.getLong("cursor")).apply()

        flushReceipts()
        reportCrash()
        config.optInt("pollSeconds", AdminConfig.DEFAULT_POLL_SECONDS).coerceIn(15, 3600)
    }

    private class Parsed(val item: InboxItem, val push: Boolean)

    private fun parseMessages(array: JSONArray?, backlog: Boolean): List<Parsed> {
        if (array == null) return emptyList()
        return (0 until array.length()).map { i ->
            val m = array.getJSONObject(i)
            Parsed(
                InboxItem(
                    id = m.getLong("id"),
                    title = m.optString("title"),
                    body = m.optString("body"),
                    level = m.optString("level", "info"),
                    url = m.optString("url"),
                    imageUrl = AdminImages.absolute(m.optString("imageUrl")),
                    publishedAt = m.optLong("publishedAt"),
                    read = backlog,
                ),
                push = m.optBoolean("push", true),
            )
        }
    }

    private fun applyConfig(config: JSONObject) {
        val features = config.optJSONObject("features")
        val disabled = buildMap {
            features?.keys()?.forEach { key ->
                val f = features.optJSONObject(key) ?: return@forEach
                if (!f.optBoolean("enabled", true)) put(key, f.optString("message"))
            }
        }
        val maintenance = config.optJSONObject("maintenance")
        val minVersion = config.optInt("minVersion", 0)
        FeatureGate.update(
            context,
            GateState(
                disabled = disabled,
                maintenance = maintenance?.optBoolean("enabled", false) ?: false,
                maintenanceMessage = maintenance?.optString("message").orEmpty(),
                updateRequired = minVersion > 0 && BuildConfig.VERSION_CODE < minVersion,
                updateUrl = config.optString("updateUrl"),
            ),
        )
    }

    /** Tells the admin which announcements arrived and which were opened. Best effort. */
    private fun flushReceipts() {
        val (delivered, opened) = InboxStore.pendingReceipts(context)
        if (delivered.isEmpty() && opened.isEmpty()) return
        val body = JSONObject().put("delivered", JSONArray(delivered)).put("opened", JSONArray(opened))
        val ok = runCatching { post("/api/receipt", body) }.getOrDefault(false)
        if (ok) InboxStore.clearReceipts(context)
    }

    /** Sends the previous run's crash trace once, so the admin sees what broke. */
    private fun reportCrash() {
        val report = runCatching { CrashReport.read(context) }.getOrNull() ?: return
        val hash = report.hashCode()
        if (prefs.getInt("crash_sent", 0) == hash) return
        val ok = runCatching { post("/api/crash", JSONObject().put("report", report)) }.getOrDefault(false)
        if (ok) prefs.edit().putInt("crash_sent", hash).apply()
    }

    private fun post(path: String, body: JSONObject): Boolean =
        client.newCall(
            request(path).post(body.toString().toRequestBody("application/json".toMediaType())).build(),
        ).execute().use { it.isSuccessful }

    private fun request(path: String) = Request.Builder().url(AdminConfig.BASE_URL + path)
        .header("X-App-Key", AdminConfig.APP_KEY)
        .header("X-Device-Id", deviceId)
        .header("X-Version-Code", BuildConfig.VERSION_CODE.toString())
        .header("X-Version-Name", BuildConfig.VERSION_NAME)
        .header("X-Sdk", android.os.Build.VERSION.SDK_INT.toString())
        .header("X-Locale", Locale.getDefault().toLanguageTag())

    private companion object {
        const val TAG = "Yildirim"
    }
}
