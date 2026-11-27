package com.pricealert.dossier.data.checklist

import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

/**
 * The pre-trade checklist: the questions answered before an entry is allowed.
 *
 * The nine questions below are the *default* sheet — the discipline the app was
 * built around — not a cage. The sheet itself is a list: it is stored in settings,
 * so the phone and the browser read and write the same one, and any item can be
 * added, renamed or removed. `RESTORE DEFAULTS` puts the nine back.
 */
data class ChecklistItem(
    val id: String,
    val label: String,
    /** Stable id of the user-editable group the item is listed under. */
    val group: String,
)

data class ChecklistGroup(val id: String, val title: String, val items: List<ChecklistItem>)
data class ChecklistCategory(val id: String, val title: String)

/** The saved sheet: what is being planned, what has been ticked off, and the list. */
data class ChecklistState(
    val pair: String = "",
    val setup: String = "",
    val timeframe: String = "15M",
    val checked: Set<String> = emptySet(),
    /** The sheet's own questions. Defaults until the user edits the list. */
    val items: List<ChecklistItem> = PreTradeChecklist.DEFAULT_ITEMS,
    val groups: List<ChecklistCategory> = PreTradeChecklist.DEFAULT_GROUPS,
) {
    /** True while the sheet is still the one the app ships with. */
    val isDefault: Boolean get() = items == PreTradeChecklist.DEFAULT_ITEMS && groups == PreTradeChecklist.DEFAULT_GROUPS

    fun toggle(itemId: String): ChecklistState =
        if (items.none { it.id == itemId }) this else if (itemId in checked) copy(checked = checked - itemId) else copy(checked = checked + itemId)

    fun addItem(group: String, label: String, id: String = newItemId(items)): ChecklistState {
        val clean = label.trim().take(PreTradeChecklist.MAX_LABEL)
        if (clean.isBlank() || groups.none { it.id == group }) return this
        if (items.size >= PreTradeChecklist.MAX_ITEMS) return this
        if (items.any { it.id == id }) return this
        return copy(items = items + ChecklistItem(id, clean, group))
    }

    fun renameItem(itemId: String, label: String): ChecklistState {
        val clean = label.trim().take(PreTradeChecklist.MAX_LABEL)
        if (clean.isBlank() || items.none { it.id == itemId }) return this
        return copy(items = items.map { if (it.id == itemId) it.copy(label = clean) else it })
    }

    /**
     * Replaces the whole list at once — what the browser's edit dialog sends — and
     * keeps only the ticks whose question survived.
     */
    fun withItems(list: List<ChecklistItem>): ChecklistState {
        val clean = list
            .filter { groups.any { group -> group.id == it.group } && it.label.isNotBlank() }
            .map { it.copy(label = it.label.trim().take(PreTradeChecklist.MAX_LABEL)) }
            .distinctBy { it.id }
            .take(PreTradeChecklist.MAX_ITEMS)
        return copy(items = clean, checked = checked.filter { id -> clean.any { it.id == id } }.toSet())
    }

    /** Replace groups and questions together; removed groups also remove their ticks. */
    fun withSheet(newGroups: List<ChecklistCategory>, newItems: List<ChecklistItem>): ChecklistState {
        val cleanGroups = newGroups.mapNotNull { group ->
            val id = group.id.trim().lowercase(Locale.ROOT)
            val title = group.title.trim().take(PreTradeChecklist.MAX_LABEL)
            if (id.isBlank() || id.length > 64 || !id.matches(Regex("[a-z0-9_-]+")) || title.isBlank()) null
            else ChecklistCategory(id, title)
        }.distinctBy { it.id }.take(PreTradeChecklist.MAX_GROUPS)
        return copy(groups = cleanGroups).withItems(newItems)
    }

    /**
     * Puts a question back where it was — what UNDO does after a removal. The slot is
     * the index it was taken from, so the sheet reads exactly as it did before.
     */
    fun insertItem(item: ChecklistItem, index: Int): ChecklistState {
        if (items.size >= PreTradeChecklist.MAX_ITEMS) return this
        if (items.any { it.id == item.id }) return this
        val clean = item.copy(label = item.label.trim().take(PreTradeChecklist.MAX_LABEL))
        if (clean.label.isBlank() || groups.none { it.id == clean.group }) return this
        val slot = index.coerceIn(0, items.size)
        return copy(items = items.toMutableList().apply { add(slot, clean) })
    }

    /** Dropping a question also drops its tick, so the score cannot keep it. */
    fun removeItem(itemId: String): ChecklistState =
        if (items.none { it.id == itemId }) this
        else copy(items = items.filterNot { it.id == itemId }, checked = checked - itemId)

    /** The nine questions back, with ticks kept only where an id survived. */
    fun restoreDefaults(): ChecklistState {
        val defaults = PreTradeChecklist.DEFAULT_ITEMS
        return copy(
            items = defaults,
            groups = PreTradeChecklist.DEFAULT_GROUPS,
            checked = checked.filter { id -> defaults.any { it.id == id } }.toSet(),
        )
    }

    fun encode(): String {
        val root = JSONObject()
            .put("pair", pair)
            .put("setup", setup)
            .put("timeframe", timeframe)
            .put("checked", JSONArray(checked.toList().sorted()))
        // A default sheet writes no list at all, so a later version can improve the
        // shipped questions without overwriting anyone who never edited them.
        if (!isDefault) {
            root.put("groups", JSONArray(groups.map { group ->
                JSONObject().put("id", group.id).put("title", group.title)
            }))
            root.put("items", JSONArray(items.map { item ->
                JSONObject().put("id", item.id).put("group", item.group).put("label", item.label)
            }))
        }
        return root.toString()
    }

    companion object {
        val EMPTY = ChecklistState()

        /** Tolerant decode: a damaged blob falls back to the default sheet, never a crash. */
        fun decode(json: String?, fallbackPair: String = ""): ChecklistState {
            if (json.isNullOrBlank()) return EMPTY.copy(pair = fallbackPair)
            return runCatching {
                val root = JSONObject(json)
                val checked = mutableSetOf<String>()
                root.optJSONArray("checked")?.let { array ->
                    for (index in 0 until array.length()) {
                        array.optString(index).takeIf { it.isNotBlank() }?.let(checked::add)
                    }
                }
                // Older sheets have no group list; keep their three default groups.
                val groups = if (root.has("groups")) {
                    val array = root.optJSONArray("groups") ?: JSONArray()
                    (0 until array.length()).mapNotNull { index ->
                        val row = array.optJSONObject(index) ?: return@mapNotNull null
                        val id = row.optString("id").trim().lowercase(Locale.ROOT)
                        val title = row.optString("title").trim().take(PreTradeChecklist.MAX_LABEL)
                        if (id.isBlank() || id.length > 64 || !id.matches(Regex("[a-z0-9_-]+")) || title.isBlank()) null
                        else ChecklistCategory(id, title)
                    }.distinctBy { it.id }.take(PreTradeChecklist.MAX_GROUPS)
                } else PreTradeChecklist.DEFAULT_GROUPS
                val items = if (root.has("items")) {
                    val array = root.optJSONArray("items") ?: JSONArray()
                    (0 until array.length()).mapNotNull { index ->
                        val row = array.optJSONObject(index) ?: return@mapNotNull null
                        val label = row.optString("label").trim().take(PreTradeChecklist.MAX_LABEL)
                        val group = row.optString("group").trim().lowercase(Locale.ROOT)
                        if (label.isBlank() || groups.none { it.id == group }) return@mapNotNull null
                        ChecklistItem(
                            id = row.optString("id").ifBlank { "u$index" },
                            label = label,
                            group = group,
                        )
                    }.distinctBy { it.id }.take(PreTradeChecklist.MAX_ITEMS)
                } else {
                    PreTradeChecklist.DEFAULT_ITEMS.filter { item -> groups.any { it.id == item.group } }
                }
                ChecklistState(
                    pair = root.optString("pair").ifBlank { fallbackPair },
                    setup = root.optString("setup"),
                    timeframe = root.optString("timeframe").ifBlank { PreTradeChecklist.TIMEFRAMES.first() },
                    // A tick survives only while its question does.
                    checked = checked.filter { id -> items.any { it.id == id } }.toSet(),
                    items = items,
                    groups = groups,
                )
            }.getOrDefault(EMPTY.copy(pair = fallbackPair))
        }

        /** `u` + a short stamp, unique against the list it is about to join. */
        fun newItemId(existing: List<ChecklistItem>): String {
            var stamp = System.currentTimeMillis().toString(36).takeLast(5)
            var attempt = 0
            while (existing.any { it.id == "u$stamp" }) {
                attempt += 1
                stamp = "$stamp${attempt.toString(36)}"
            }
            return "u$stamp"
        }
    }
}

/** One group with its own score, ready to render. */
data class ChecklistGroupView(
    val id: String,
    val title: String,
    val items: List<ChecklistItem>,
    val checked: Set<String>,
    val done: Int,
)

/** The whole sheet with the counters both surfaces show. */
data class ChecklistView(
    val groups: List<ChecklistGroupView>,
    val done: Int,
    val total: Int,
    val remaining: Int,
    /** An empty sheet is never ready: nothing has been answered yet. */
    val ready: Boolean,
    val pair: String,
    val setup: String,
    val timeframe: String,
    /** "Gold / USD" and "BOS retest · 15M", or a prompt when nothing is planned yet. */
    val pairLabel: String,
    val setupLabel: String,
    /** The sheet is still the shipped one, so the browser can offer "restore". */
    val isDefault: Boolean,
    val limit: Int,
)

object PreTradeChecklist {

    val TIMEFRAMES: List<String> = listOf("5M", "1M", "3M", "15M", "30M", "45M", "1H", "2H", "3H", "4H", "6H", "8H", "12H", "1D", "1W", "1MO")

    const val MAX_ITEMS = 40
    const val MAX_GROUPS = 20
    const val MAX_LABEL = 60

    val GROUPS: List<ChecklistGroup> = listOf(
        ChecklistGroup(
            id = "market",
            title = "MARKET",
            items = listOf(
                ChecklistItem("trend", "Higher-timeframe trend agrees", "market"),
                ChecklistItem("news", "No high-impact news soon", "market"),
                ChecklistItem("session", "Active session (London / NY)", "market"),
            ),
        ),
        ChecklistGroup(
            id = "setup",
            title = "SETUP",
            items = listOf(
                ChecklistItem("bos", "Break of structure confirmed", "setup"),
                ChecklistItem("ob", "Price retesting the order block", "setup"),
                ChecklistItem("candle", "Entry candle closed as expected", "setup"),
            ),
        ),
        ChecklistGroup(
            id = "risk",
            title = "RISK",
            items = listOf(
                ChecklistItem("stop", "Stop loss placed", "risk"),
                ChecklistItem("limit", "Risk is within my per-trade limit", "risk"),
                ChecklistItem("rr", "Reward-to-risk at least 1:2", "risk"),
            ),
        ),
    )

    val GROUP_IDS: List<String> = GROUPS.map { it.id }
    val DEFAULT_GROUPS: List<ChecklistCategory> = GROUPS.map { ChecklistCategory(it.id, it.title) }

    /**
     * Questions worth asking that are *not* shipped on the sheet.
     *
     * The nine defaults stay the sheet every install starts with — this is the far end
     * of "add a question": instead of typing from a blank field, the editor offers the
     * ones a trader usually answers and takes a tap. Anything already on the sheet is
     * filtered out, so the list never offers a duplicate.
     */
    val SUGGESTIONS: List<ChecklistItem> = listOf(
        ChecklistItem("s_dxy", "Dollar index agrees with the direction", "market"),
        ChecklistItem("s_asia", "Asia session left a clean range", "market"),
        ChecklistItem("s_news2", "No central-bank speaker within the hour", "market"),
        ChecklistItem("s_htf", "Daily close supports the idea", "market"),
        ChecklistItem("s_spread", "Spread is normal for this hour", "market"),
        ChecklistItem("s_liquidity", "Price swept liquidity before the signal", "setup"),
        ChecklistItem("s_fvg", "Fair value gap left behind", "setup"),
        ChecklistItem("s_choch", "Change of character on the entry timeframe", "setup"),
        ChecklistItem("s_retest", "Retest held on the second visit", "setup"),
        ChecklistItem("s_volume", "Volume agrees with the break", "setup"),
        ChecklistItem("s_trigger", "Trigger candle is closed, not forming", "setup"),
        ChecklistItem("s_size", "Position size calculated from the stop", "risk"),
        ChecklistItem("s_max_day", "Daily loss limit not reached", "risk"),
        ChecklistItem("s_news_risk", "Risk halved around the news window", "risk"),
        ChecklistItem("s_partial", "Partial-exit plan written down", "risk"),
        ChecklistItem("s_invalidate", "I know what invalidates this trade", "risk"),
        ChecklistItem("s_emotion", "I am not trading a loss back", "risk"),
        ChecklistItem("s_screenshot", "Chart saved to the journal", "risk"),
    )

    /** The suggestions the sheet does not already answer. */
    fun suggestions(existing: List<ChecklistItem>): List<ChecklistItem> {
        val taken = existing.map { it.label.trim().lowercase(Locale.ROOT) }.toSet()
        val ids = existing.map { it.id }.toSet()
        return SUGGESTIONS.filter { it.id !in ids && it.label.lowercase(Locale.ROOT) !in taken }
    }

    /** The nine shipped questions, the sheet every new install starts with. */
    val DEFAULT_ITEMS: List<ChecklistItem> = GROUPS.flatMap { it.items }

    val ITEMS: List<ChecklistItem> = DEFAULT_ITEMS

    fun groupTitle(id: String): String =
        GROUPS.firstOrNull { it.id == id }?.title ?: id.uppercase(Locale.ROOT)

    /** The sheet as both surfaces draw it: the user's list, grouped, with the score. */
    fun view(state: ChecklistState, pairFallback: String = ""): ChecklistView {
        val pair = state.pair.ifBlank { pairFallback }
        val items = state.items
        val groups = state.groups.map { group ->
            val rows = items.filter { it.group == group.id }
            ChecklistGroupView(
                id = group.id,
                title = group.title,
                items = rows,
                checked = state.checked,
                done = rows.count { it.id in state.checked },
            )
        }
        val done = items.count { it.id in state.checked }
        return ChecklistView(
            groups = groups,
            done = done,
            total = items.size,
            remaining = (items.size - done).coerceAtLeast(0),
            ready = items.isNotEmpty() && done == items.size,
            pair = pair,
            setup = state.setup,
            timeframe = state.timeframe.ifBlank { TIMEFRAMES.first() },
            pairLabel = pair.ifBlank { "Pick a pair" },
            setupLabel = setupLabel(state.setup, state.timeframe.ifBlank { TIMEFRAMES.first() }),
            isDefault = state.isDefault,
            limit = MAX_ITEMS,
        )
    }

    /** "BOS retest · 15M", or just the timeframe when no setup is named yet. */
    fun setupLabel(setup: String, timeframe: String): String =
        if (setup.isBlank()) timeframe else "$setup · $timeframe"
}
