package com.pricealert.dossier.data.admin

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject

/** One announcement kept in the in-app inbox. */
data class InboxItem(
    val id: Long,
    val title: String,
    val body: String,
    val level: String,
    val url: String,
    /** Absolute https URL of the picture, or empty. */
    val imageUrl: String,
    /** Epoch seconds, as published by the admin. */
    val publishedAt: Long,
    val read: Boolean,
    /**
     * The raw `article` blob from the admin panel, or empty.
     *
     * Kept as the server's own JSON rather than a parsed model so a row written by
     * a newer panel still round-trips through this build without losing fields this
     * version does not understand. [ArticleParser.parseArticle] reads it when the
     * sheet opens; an empty string means a plain message, and the sheet falls back
     * to the title/body/image it already has.
     */
    val article: String = "",
)

/**
 * The inbox: every announcement the admin panel has sent this device, newest first.
 *
 * Kept as one small JSON blob in SharedPreferences (a few hundred rows at most), so it
 * needs no database migration. The phone's UI and the browser dashboard read the same list.
 */
object InboxStore {
    private const val PREFS = "admin_inbox"
    private const val KEY_ITEMS = "items"
    private const val KEY_PENDING = "pending_receipts"
    private const val MAX_ITEMS = 200

    private val _items = MutableStateFlow<List<InboxItem>>(emptyList())
    val items: StateFlow<List<InboxItem>> = _items

    @Volatile private var loaded = false

    fun load(context: Context) {
        if (loaded) return
        synchronized(this) {
            if (loaded) return
            runCatching {
                val raw = prefs(context).getString(KEY_ITEMS, null) ?: return@runCatching
                val array = JSONArray(raw)
                _items.value = (0 until array.length()).map { decode(array.getJSONObject(it)) }
            }
            loaded = true
        }
    }

    fun unreadCount(): Int = _items.value.count { !it.read }

    /** Adds announcements we have not seen. @return only the ones that were new. */
    @Synchronized
    fun merge(context: Context, incoming: List<InboxItem>): List<InboxItem> {
        load(context)
        val known = _items.value.map { it.id }.toSet()
        val fresh = incoming.filter { it.id !in known }
        if (fresh.isEmpty()) return emptyList()
        save(context, sorted(_items.value + fresh).take(MAX_ITEMS))
        return fresh
    }

    @Synchronized
    fun remove(context: Context, ids: Collection<Long>) {
        load(context)
        if (ids.isEmpty() || _items.value.none { it.id in ids }) return
        save(context, _items.value.filter { it.id !in ids })
    }

    @Synchronized
    fun clear(context: Context) {
        load(context)
        save(context, emptyList())
    }

    /** Marks items as read and queues an "opened" receipt for the admin's statistics. */
    @Synchronized
    fun markRead(context: Context, ids: Collection<Long>) {
        load(context)
        val unread = _items.value.filter { it.id in ids && !it.read }.map { it.id }
        if (unread.isEmpty()) return
        save(context, _items.value.map { if (it.id in unread) it.copy(read = true) else it })
        queueReceipt(context, "opened", unread)
    }

    fun markAllRead(context: Context) = markRead(context, _items.value.filter { !it.read }.map { it.id })

    // ---- receipts waiting to be sent on the next sync ---------------------------------

    @Synchronized
    fun queueReceipt(context: Context, kind: String, ids: Collection<Long>) {
        if (ids.isEmpty()) return
        val pending = readPending(context)
        val set = (pending.optJSONArray(kind) ?: JSONArray()).let { a -> (0 until a.length()).map { a.getLong(it) }.toMutableSet() }
        set.addAll(ids)
        pending.put(kind, JSONArray(set.toList().takeLast(200)))
        prefs(context).edit().putString(KEY_PENDING, pending.toString()).apply()
    }

    /**
     * The receipts waiting to be flushed: `delivered`, `opened`, `clicked`.
     *
     * `clicked` is queued when a button inside an article is pressed, so the admin
     * can see which call to action people actually take rather than only how many
     * read the message.
     */
    @Synchronized
    fun pendingReceipts(context: Context): Triple<List<Long>, List<Long>, List<Long>> {
        val p = readPending(context)
        fun list(k: String) = p.optJSONArray(k)?.let { a -> (0 until a.length()).map { a.getLong(it) } } ?: emptyList()
        return Triple(list("delivered"), list("opened"), list("clicked"))
    }

    @Synchronized
    fun clearReceipts(context: Context) {
        prefs(context).edit().remove(KEY_PENDING).apply()
    }

    // ---- storage ---------------------------------------------------------------------

    private fun readPending(context: Context): JSONObject =
        runCatching { JSONObject(prefs(context).getString(KEY_PENDING, null) ?: "{}") }.getOrDefault(JSONObject())

    private fun sorted(list: List<InboxItem>) = list.sortedWith(compareByDescending<InboxItem> { it.publishedAt }.thenByDescending { it.id })

    private fun save(context: Context, list: List<InboxItem>) {
        _items.value = list
        runCatching {
            val array = JSONArray()
            list.forEach { array.put(encode(it)) }
            prefs(context).edit().putString(KEY_ITEMS, array.toString()).apply()
        }
    }

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun encode(i: InboxItem) = JSONObject()
        .put("id", i.id).put("title", i.title).put("body", i.body).put("level", i.level)
        .put("url", i.url).put("imageUrl", i.imageUrl).put("publishedAt", i.publishedAt).put("read", i.read)
        // Only written when there is one, so the common row stays the size it was.
        .apply { if (i.article.isNotBlank()) put("article", i.article) }

    private fun decode(o: JSONObject) = InboxItem(
        id = o.getLong("id"),
        title = o.optString("title"),
        body = o.optString("body"),
        level = o.optString("level", "info"),
        url = o.optString("url"),
        imageUrl = o.optString("imageUrl"),
        publishedAt = o.optLong("publishedAt"),
        read = o.optBoolean("read"),
        // Rows stored before this field existed simply have nothing here.
        article = o.optString("article"),
    )
}
