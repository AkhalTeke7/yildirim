package com.pricealert.dossier.data.checklist

import org.json.JSONArray
import org.json.JSONObject

/**
 * The pre-trade checklist: nine questions, three per group, answered before an
 * entry is allowed.
 *
 * The list is fixed on purpose — it is the discipline the app is built around, not
 * a user-editable form — while the pair, the setup and the timeframe are the trade
 * being planned. The answers live in settings, so the phone and the browser read
 * and write the same sheet, and the checklist survives a restart.
 */
data class ChecklistItem(val id: String, val label: String)

data class ChecklistGroup(val id: String, val title: String, val items: List<ChecklistItem>)

/** The saved sheet: what is being planned, and what has been ticked off. */
data class ChecklistState(
    val pair: String = "",
    val setup: String = "",
    val timeframe: String = "15M",
    val checked: Set<String> = emptySet(),
) {
    fun toggle(itemId: String): ChecklistState =
        if (itemId in checked) copy(checked = checked - itemId) else copy(checked = checked + itemId)

    fun encode(): String = JSONObject()
        .put("pair", pair)
        .put("setup", setup)
        .put("timeframe", timeframe)
        .put("checked", JSONArray(checked.toList().sorted()))
        .toString()

    companion object {
        val EMPTY = ChecklistState()

        /** Tolerant decode: a damaged blob falls back to an empty sheet, never to a crash. */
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
                ChecklistState(
                    pair = root.optString("pair").ifBlank { fallbackPair },
                    setup = root.optString("setup"),
                    timeframe = root.optString("timeframe").ifBlank { PreTradeChecklist.TIMEFRAMES.first() },
                    // Unknown ids survive a decode only if the list still has them,
                    // so a removed question cannot keep the score inflated.
                    checked = checked.filter { id -> PreTradeChecklist.ITEMS.any { it.id == id } }.toSet(),
                )
            }.getOrDefault(EMPTY.copy(pair = fallbackPair))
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
    val ready: Boolean,
    val pair: String,
    val setup: String,
    val timeframe: String,
    /** "Gold / USD" and "BOS retest · 15M", or a prompt when nothing is planned yet. */
    val pairLabel: String,
    val setupLabel: String,
)

object PreTradeChecklist {

    val TIMEFRAMES: List<String> = listOf("5M", "15M", "1H", "4H", "1D")

    val GROUPS: List<ChecklistGroup> = listOf(
        ChecklistGroup(
            id = "market",
            title = "MARKET",
            items = listOf(
                ChecklistItem("trend", "Higher-timeframe trend agrees"),
                ChecklistItem("news", "No high-impact news soon"),
                ChecklistItem("session", "Active session (London / NY)"),
            ),
        ),
        ChecklistGroup(
            id = "setup",
            title = "SETUP",
            items = listOf(
                ChecklistItem("bos", "Break of structure confirmed"),
                ChecklistItem("ob", "Price retesting the order block"),
                ChecklistItem("candle", "Entry candle closed as expected"),
            ),
        ),
        ChecklistGroup(
            id = "risk",
            title = "RISK",
            items = listOf(
                ChecklistItem("stop", "Stop loss placed"),
                ChecklistItem("limit", "Risk is within my per-trade limit"),
                ChecklistItem("rr", "Reward-to-risk at least 1:2"),
            ),
        ),
    )

    val ITEMS: List<ChecklistItem> = GROUPS.flatMap { it.items }

    /** The sheet as both surfaces draw it. */
    fun view(state: ChecklistState, pairFallback: String = ""): ChecklistView {
        val pair = state.pair.ifBlank { pairFallback }
        val groups = GROUPS.map { group ->
            ChecklistGroupView(
                id = group.id,
                title = group.title,
                items = group.items,
                checked = state.checked,
                done = group.items.count { it.id in state.checked },
            )
        }
        val done = ITEMS.count { it.id in state.checked }
        return ChecklistView(
            groups = groups,
            done = done,
            total = ITEMS.size,
            remaining = ITEMS.size - done,
            ready = done == ITEMS.size,
            pair = pair,
            setup = state.setup,
            timeframe = state.timeframe.ifBlank { TIMEFRAMES.first() },
            pairLabel = pair.ifBlank { "Pick a pair" },
            setupLabel = setupLabel(state.setup, state.timeframe.ifBlank { TIMEFRAMES.first() }),
        )
    }

    /** "BOS retest · 15M", or just the timeframe when no setup is named yet. */
    fun setupLabel(setup: String, timeframe: String): String =
        if (setup.isBlank()) timeframe else "$setup · $timeframe"
}
