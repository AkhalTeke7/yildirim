package com.pricealert.dossier.data.local

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import okhttp3.OkHttpClient

/**
 * How many charts share the screen, and in what arrangement.
 *
 * A layout is a grid of [rows] × [columns]; [count] is what the feed layer
 * allocates. It is a list the user picks from, not a button that cycles: with six
 * arrangements, guessing which press lands on which one is a chore.
 *
 * The ceiling is nine panes. Every extra pane is another chart session on the same
 * TradingView login, so the grid grows in a straight line (1, 2, 4, 6, 9) rather
 * than by arbitrary numbers: a wall of forty-five tiny charts would mean
 * forty-four rejected sessions.
 */
enum class ChartPaneLayout(val id: String, val label: String, val rows: Int, val columns: Int) {
    SINGLE("single", "One chart", 1, 1),
    SPLIT_V("split-v", "Two columns", 1, 2),
    SPLIT_H("split-h", "Two rows", 2, 1),
    GRID("grid", "Four panes", 2, 2),
    SIX("six", "Six panes", 2, 3),
    NINE("nine", "Nine panes", 3, 3),
    ;

    /** Charts this layout shows, pane 0 included. */
    val count: Int get() = rows * columns

    /** Kept for the routes' "next layout" shortcut; the UI picks from [all]. */
    fun next(): ChartPaneLayout = entries[(ordinal + 1) % entries.size]

    companion object {
        /** Everything the layout menu offers, in the order it lists them. */
        val all: List<ChartPaneLayout> = entries

        fun of(id: String?): ChartPaneLayout = entries.firstOrNull { it.id.equals(id, ignoreCase = true) } ?: SINGLE
    }
}

/**
 * The charts a split view needs.
 *
 * Pane 0 is always [primary] — the one feed the alert renderer, the alert line and
 * the dashboard's `chart.update` topic already use — so turning on a split view
 * can never change the meaning of "the shared chart": the phone, the browser and
 * the alerts keep following the same instrument. Panes 1..n are extra
 * [TradingViewChartFeed] instances, each with its own socket, retry and cache.
 * They are created when the layout needs them and closed when it does not, so a
 * nine-pane wall costs nine sockets only while it is on screen.
 */
class ChartPanes(private val http: OkHttpClient, val primary: TradingViewChartFeed) {

    private val _layout = MutableStateFlow(ChartPaneLayout.SINGLE)
    val layout: StateFlow<ChartPaneLayout> = _layout.asStateFlow()

    /** Panes 1..n; pane 0 is [primary] and deliberately not in this list. */
    private val _extra = MutableStateFlow<List<TradingViewChartFeed>>(emptyList())
    val extra: StateFlow<List<TradingViewChartFeed>> = _extra.asStateFlow()

    /** Every feed in pane order. */
    val feeds: List<TradingViewChartFeed> get() = listOf(primary) + _extra.value

    @Synchronized
    fun setLayout(next: ChartPaneLayout) {
        _layout.value = next
        val wanted = (next.count - 1).coerceAtLeast(0)
        val current = _extra.value
        when {
            wanted > current.size -> {
                val added = List(wanted - current.size) { TradingViewChartFeed(http, secondCandleStore = primary.secondCandleStore) }
                // A pane that opens blank reads as a broken layout, so a new pane
                // starts on the same instrument as the shared chart.
                val source = primary.state.value
                if (source.symbol.isNotBlank()) {
                    added.forEach { it.open(source.symbol, source.interval, source.requestedBars) }
                }
                _extra.value = current + added
            }
            wanted < current.size -> {
                // Closing a pane drops its socket; returning to a narrower layout
                // later starts a fresh, empty pane rather than a stale one.
                current.drop(wanted).forEach { runCatching { it.close() } }
                _extra.value = current.take(wanted)
            }
        }
    }

    fun feed(index: Int): TradingViewChartFeed? =
        if (index == 0) primary else _extra.value.getOrNull(index - 1)

    /** Points one pane at an instrument. Returns false for a pane that is not on screen. */
    @Synchronized
    fun open(index: Int, symbol: String, interval: String, bars: Int? = null): Boolean {
        if (index !in 0 until _layout.value.count) return false
        val target = feed(index) ?: return false
        target.open(symbol, interval, bars)
        return true
    }

    fun close() {
        _extra.value.forEach { runCatching { it.close() } }
        _extra.value = emptyList()
        _layout.value = ChartPaneLayout.SINGLE
    }
}
