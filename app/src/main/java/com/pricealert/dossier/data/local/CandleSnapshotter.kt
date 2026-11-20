package com.pricealert.dossier.data.local

import android.content.Context
import com.pricealert.dossier.backtest.HistDataProtocol
import com.pricealert.dossier.backtest.HistDataStore
import com.pricealert.dossier.backtest.ReplayClock
import kotlinx.coroutines.delay
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

/**
 * Recent bars for one symbol|timeframe, off the UI's own chart feed.
 *
 * The live chart feed can only hold one interval, so asking it for a different
 * timeframe would yank the chart out from under the trader. A short-lived,
 * per-timeframe feed of its own answers instead — the same pattern the AI
 * tools and the structure monitor use. The HistData import is the offline
 * floor: when TradingView does not answer, whatever the phone has archived,
 * aggregated to the requested bar, stands in for it.
 *
 * Used by Send to journal's automatic timeframe capture, on the phone directly
 * and — through the dashboard's `/api/markets/candles` route — by the web.
 */
object CandleSnapshotter {

    private val feeds = HashMap<String, TradingViewChartFeed>()
    private val feedLock = Any()

    /** Up to [limit] most recent bars, oldest first. Empty when neither source can serve them. */
    suspend fun recent(
        context: Context,
        symbol: String,
        timeframe: ChartTimeframe,
        limit: Int = 300,
    ): List<Candle> {
        val bounded = limit.coerceIn(50, 1_000)
        val key = "$symbol|${timeframe.value}"
        val feed = synchronized(feedLock) {
            feeds.getOrPut(key) {
                TradingViewChartFeed(
                    OkHttpClient.Builder().callTimeout(12, TimeUnit.SECONDS).build(),
                    requireSeriesCompletion = true,
                )
            }
        }
        runCatching {
            synchronized(feed) { feed.open(symbol, timeframe.value, 300.coerceAtLeast(bounded)) }
        }

        val deadline = System.currentTimeMillis() + 9_000L
        var snapshot = feed.state.value
        while (snapshot.candles.isEmpty() && System.currentTimeMillis() < deadline) {
            delay(250)
            snapshot = feed.state.value
        }
        var bars = snapshot.candles
        if (bars.isEmpty()) {
            // The archive is the honest floor for daily and intraday bars; it has
            // nothing sub-minute, so the fallback simply does not apply there.
            val minutes = when {
                timeframe.barMs <= 0L -> ReplayClock.MAX_MINUTES
                timeframe.barMs < ReplayClock.MINUTE_MS -> -1
                else -> (timeframe.barMs / ReplayClock.MINUTE_MS).toInt()
            }
            val provider = HistDataProtocol.providerSymbol(symbol)
            if (minutes > 0 && provider != null) {
                val store = HistDataStore.instance(context)
                if (runCatching { store.last(provider) }.getOrNull() != null) {
                    val now = System.currentTimeMillis()
                    bars = runCatching {
                        store.aggregate(provider, now - minutes * ReplayClock.MINUTE_MS * (bounded + 25L), now, minutes)
                    }.getOrDefault(emptyList())
                }
            }
        }
        return bars.takeLast(bounded)
    }
}
