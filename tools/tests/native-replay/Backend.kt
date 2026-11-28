package com.pricealert.dossier.backtest

import com.pricealert.dossier.data.local.Candle
import java.io.File

class HistDataPeriodUnavailable(message: String): java.io.IOException(message)
class HistDataHttpException(val code: Int): java.io.IOException()
object HistDataProtocol {
    fun supported(symbol: String) = symbol == "XAUUSD"
    fun providerSymbol(symbol: String): String? = if (symbol == "OANDA:XAUUSD") "XAUUSD" else null
}
class HistDataDownload {
    class CancellationSignal: java.io.IOException()
    @Volatile private var cancelled = false
    fun cancel() { cancelled = true }
    fun availablePeriods(symbol: String, progress: (String) -> Unit = {}, cancel: () -> Unit): List<String> {
        started = true
        while (blockCatalog && !cancelled) { cancel(); Thread.sleep(5) }
        cancel()
        if (cancelled) throw CancellationSignal()
        return emptyList()
    }
    fun download(symbol: String, period: String, file: File, progress: (String) -> Unit = {}, cancel: () -> Unit) { cancel() }
    companion object { @Volatile var blockCatalog = false; @Volatile var started = false }
}
class HistDataStore {
    var bars: List<Candle> = emptyList()
    fun first(symbol: String) = bars.firstOrNull()
    fun last(symbol: String) = bars.lastOrNull()
    fun atOrAfter(symbol: String, start: Long) = bars.firstOrNull { it.time >= start }
    fun next(symbol: String, start: Long) = bars.firstOrNull { it.time > start }
    fun range(symbol: String, after: Long, until: Long, limit: Int) = bars.filter { it.time > after && it.time < until }.take(limit)
    fun aggregate(symbol: String, from: Long, until: Long, minutes: Int) = aggregateRevealed(bars.filter { it.time >= from && it.time < until }, minutes)
    fun downloaded(symbol: String, period: String) = false
    fun importArchive(symbol: String, period: String, file: File, progress: (Int) -> Unit = {}, repeats: (Int) -> Unit = {}, cancel: () -> Unit) { cancel() }
    fun deleteSymbol(symbol: String) { bars = emptyList() }
    companion object { fun instance(app: Any) = HistDataStore() }
}
