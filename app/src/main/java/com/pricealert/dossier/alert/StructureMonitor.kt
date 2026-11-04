package com.pricealert.dossier.alert

import android.util.Log
import com.pricealert.dossier.PriceAlertApp
import com.pricealert.dossier.data.local.TradingViewChartFeed
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient

/** Independent 1m feeds, one per armed symbol; never changes the native chart feed. */
class StructureMonitor(private val app: PriceAlertApp, private val http: OkHttpClient) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private data class Subscription(val feed: TradingViewChartFeed, val job: Job)
    private val subscriptions = mutableMapOf<String, Subscription>()
    // Reuse feeds: each feed owns a scheduler and closing it does not terminate the executor.
    private val feeds = mutableMapOf<String, TradingViewChartFeed>()

    fun start() {
        scope.launch {
            app.db.alertDao().observeAll().collectLatest { alerts ->
                val symbols = alerts.filter { it.enabled == 1 && it.armedAt > 0L && it.confirmationMode == StructureConfirmationConfig.MODE_MSS_1M }.map { it.symbol }.toSet()
                (subscriptions.keys - symbols).toList().forEach { symbol ->
                    subscriptions.remove(symbol)?.let { it.job.cancel(); it.feed.close() }
                }
                (symbols - subscriptions.keys).forEach { symbol ->
                    val feed = feeds.getOrPut(symbol) { TradingViewChartFeed(http, requireSeriesCompletion = true) }
                    feed.open(symbol, "1", 5000)
                    val job = scope.launch {
                        feed.state.collect { snapshot ->
                            // The last bar may still be forming or have gone stale during a disconnect.
                            // A subsequent bar is proof that a bar is closed and final.
                            if (snapshot.loading || snapshot.failed || !snapshot.status.startsWith("Live")) return@collect
                            val closed = snapshot.candles.dropLast(1).filter {
                                it.time + MarketStructureDetector.INTERVAL_MS <= System.currentTimeMillis()
                            }
                            if (closed.isNotEmpty()) runCatching {
                                app.alertEngine.processClosedCandles(symbol, closed)
                            }.onFailure { Log.e("Yildirim", "1m structure processing failed for $symbol", it) }
                        }
                    }
                    subscriptions[symbol] = Subscription(feed, job)
                }
            }
        }
    }
}
