package com.pricealert.dossier.data.local

import com.pricealert.dossier.data.PriceQuote
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlin.math.max
import kotlin.math.min

/**
 * Second-based candles (1S, 5S, 10S), built locally.
 *
 * TradingView's anonymous chart socket does not serve second resolutions, so the app
 * listens to the live quote ticks it already receives and keeps them as 1-second
 * candles per symbol. 5S and 10S are folded from those, so one stored series feeds
 * every seconds timeframe. History only exists from the moment the feed started
 * listening (it is kept in memory, newest [MAX_SECONDS] seconds per symbol); a
 * second with no price change simply has no candle of its own, and the next candle
 * opens at the previous close so the chart stays continuous.
 */
class TickCandleStore(private val quotes: TradingViewQuoteFeed) {

    private class Listener(val symbol: String, val onChange: () -> Unit)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val books = HashMap<String, ArrayList<Candle>>()
    private val listeners = HashSet<Listener>()

    init {
        scope.launch {
            quotes.ticks.collect { quote -> record(quote, System.currentTimeMillis()) }
        }
    }

    private fun record(quote: PriceQuote, nowMs: Long) {
        if (!quote.price.isFinite() || quote.price <= 0.0) return
        val second = nowMs / 1000L * 1000L
        val toNotify: List<Listener>
        synchronized(this) {
            val book = books.getOrPut(quote.symbol) { ArrayList() }
            val last = book.lastOrNull()
            when {
                last != null && last.time > second -> return // the clock stepped back; ignore
                last != null && last.time == second -> book[book.lastIndex] = last.copy(
                    high = max(last.high, quote.price),
                    low = min(last.low, quote.price),
                    close = quote.price,
                    volume = last.volume + 1.0,
                )
                else -> {
                    val open = last?.close ?: quote.price
                    book += Candle(
                        time = second,
                        open = open,
                        high = max(open, quote.price),
                        low = min(open, quote.price),
                        close = quote.price,
                        volume = 1.0,
                    )
                    if (book.size > MAX_SECONDS) book.subList(0, book.size - MAX_SECONDS).clear()
                }
            }
            toNotify = listeners.filter { it.symbol == quote.symbol }
        }
        toNotify.forEach { runCatching { it.onChange() } }
    }

    /** The last [limit] candles of [symbol] on a [seconds]-second timeframe (1, 5 or 10). */
    @Synchronized
    fun candles(symbol: String, seconds: Int, limit: Int): List<Candle> {
        val book = books[symbol] ?: return emptyList()
        val step = seconds.coerceAtLeast(1)
        if (step == 1) return ArrayList(book.takeLast(limit))
        val bucketMs = step * 1000L
        val out = ArrayList<Candle>()
        // Only the seconds that can reach the last [limit] buckets are folded.
        for (candle in book.takeLast(limit * step + step)) {
            val bucket = candle.time / bucketMs * bucketMs
            val last = out.lastOrNull()
            if (last != null && last.time == bucket) {
                out[out.lastIndex] = last.copy(
                    high = max(last.high, candle.high),
                    low = min(last.low, candle.low),
                    close = candle.close,
                    volume = last.volume + candle.volume,
                )
            } else {
                out += candle.copy(time = bucket)
            }
        }
        return if (out.size > limit) ArrayList(out.subList(out.size - limit, out.size)) else out
    }

    /**
     * Calls [onChange] after every tick of [symbol] and keeps the quote socket alive
     * while subscribed. Returns the function that stops both.
     */
    fun subscribe(symbol: String, onChange: () -> Unit): () -> Unit {
        val listener = Listener(symbol, onChange)
        synchronized(this) { listeners += listener }
        quotes.acquire(listener)
        return {
            synchronized(this) { listeners -= listener }
            quotes.release(listener)
        }
    }

    private companion object {
        /** About 5.5 hours of 1-second candles per symbol. */
        const val MAX_SECONDS = 20_000
    }
}
