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
    private val deviceId: String get() = AdminConfig.deviceId(context)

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
                    // The Worker may inline the article as an object, or hand back the
                    // TEXT column as a string. Accepting only the object would show
                    // the fallback sheet for every message the panel actually wrote,
                    // which is the one case this feature exists for.
                    article = rawArticle(m).orEmpty(),
                ),
                push = m.optBoolean("push", true),
            )
        }
    }

    /** The `article` field as JSON text, whichever shape the Worker sent. */
    private fun rawArticle(message: JSONObject): String? = when (val value = message.opt("article")) {
        is JSONObject -> value.toString()
        is String -> value.trim().takeIf { it.startsWith("{") }
        else -> null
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

    /**
     * Tells the admin which announcements arrived, were opened, and had a button
     * pressed. Best effort.
     *
     * A Worker deployed before this build knows about `delivered` and `opened`; it
     * answers 200 and ignores `clicked`, so the first clicks after this update are
     * lost. That is an acceptable price for analytics and nothing else: they resume
     * by themselves the moment the Worker is updated, with no app release and no
     * stored state to migrate.
     */
    private fun flushReceipts() {
        // The Worker accepts at most 50 ids per kind per request. Never clear
        // unsent ids, including new taps that arrived during the network call.
        repeat(4) {
            val pending = InboxStore.pendingReceipts(context)
            val delivered = pending.first.take(50)
            val opened = pending.second.take(50)
            val clicked = pending.third.take(50)
            if (delivered.isEmpty() && opened.isEmpty() && clicked.isEmpty()) return
            val body = JSONObject()
                .put("delivered", JSONArray(delivered))
                .put("opened", JSONArray(opened))
                .put("clicked", JSONArray(clicked))
            val ok = runCatching { post("/api/receipt", body) }.getOrDefault(false)
            if (!ok) return
            InboxStore.acknowledgeReceipts(context, delivered, opened, clicked)
        }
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
