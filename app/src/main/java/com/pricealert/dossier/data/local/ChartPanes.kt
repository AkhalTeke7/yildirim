package com.pricealert.dossier.data.local

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import okhttp3.OkHttpClient

/**
 * How many charts share the screen, and in what arrangement.
 *
 * [count] is what the feed layer allocates; the two spellings of a split exist
 * because a phone in portrait wants two rows and a desktop wants two columns.
 */
enum class ChartPaneLayout(val id: String, val label: String, val count: Int, val rows: Int, val columns: Int) {
    SINGLE("single", "One chart", 1, 1, 1),
    SPLIT_V("split-v", "Two columns", 2, 1, 2),
    SPLIT_H("split-h", "Two rows", 2, 2, 1),
    GRID("grid", "Four panes", 4, 2, 2),
    ;

    /** The next layout, in the order the toolbar button cycles them. */
    fun next(): ChartPaneLayout = entries[(ordinal + 1) % entries.size]

    companion object {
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
 * [TradingViewChartFeed] instances, each with its own socket, retry and cache,
 * allocated only for the layout actually on screen (4 at most, because that is
 * the largest grid).
 */
class ChartPanes(
    private val http: OkHttpClient,
    val primary: TradingViewChartFeed,
    private val ticks: TickCandleStore? = null,
) {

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
                // A new pane used to open empty ("WAITING FOR CANDLES…") until someone
                // picked an instrument. Seed it with the shared chart's instrument on
                // a higher timeframe each, which is what a split view is for.
                val base = primary.state.value
                val added = List(wanted - current.size) { TradingViewChartFeed(http, ticks = ticks) }
                if (base.symbol.isNotBlank()) {
                    added.forEachIndexed { offset, feed ->
                        feed.open(base.symbol, ChartTimeframe.above(base.interval, current.size + offset + 1))
                    }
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
