package com.pricealert.dossier.ui.markets

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.pricealert.dossier.backtest.HistDataDownload
import com.pricealert.dossier.backtest.importHistDataPeriod
import com.pricealert.dossier.backtest.HistDataStore
import com.pricealert.dossier.backtest.HistDataProtocol
import com.pricealert.dossier.backtest.SimCosts
import com.pricealert.dossier.backtest.SimPosition
import com.pricealert.dossier.backtest.SimSide
import com.pricealert.dossier.backtest.SimStep
import com.pricealert.dossier.backtest.SimTrade
import com.pricealert.dossier.backtest.aggregateRevealed
import com.pricealert.dossier.backtest.advanceSimPosition
import com.pricealert.dossier.backtest.closeSimPosition
import com.pricealert.dossier.backtest.openSimPosition
import com.pricealert.dossier.data.AppSettings
import com.pricealert.dossier.data.local.Candle
import com.pricealert.dossier.ui.components.DossierButton
import com.pricealert.dossier.ui.components.DossierTextField
import com.pricealert.dossier.ui.theme.Dossier
import kotlinx.coroutines.*
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.Instant
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Separate local replay: never writes to or subscribes to the live chart or alert engine. */
@Composable
internal fun HistoricalBacktest(market: MarketUi, settings: AppSettings, onClose: () -> Unit) {
    val context = LocalContext.current
    val symbol = HistDataProtocol.providerSymbol(market.symbol) ?: return
    val store = remember(symbol) { HistDataStore.instance(context) }
    val scope = rememberCoroutineScope()
    var downloadJob by remember { mutableStateOf<Job?>(null) }
    var playJob by remember { mutableStateOf<Job?>(null) }
    var busy by remember { mutableStateOf(false) }
    var downloadProgressToken by remember { mutableStateOf<Any?>(null) }
    var deleting by remember { mutableStateOf(false) }
    var available by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("Checking local history…") }
    var date by remember { mutableStateOf("2000-01-01") }
    var timeframe by remember { mutableStateOf(1) }
    var quantity by remember { mutableStateOf("1000") }
    var spread by remember { mutableStateOf("0") }
    var fee by remember { mutableStateOf("0") }
    var stop by remember { mutableStateOf("") }
    var target by remember { mutableStateOf("") }
    var candles by remember { mutableStateOf<List<Candle>>(emptyList()) }
    var position by remember { mutableStateOf<SimPosition?>(null) }
    var trades by remember { mutableStateOf<List<SimTrade>>(emptyList()) }
    var running by remember { mutableStateOf(false) }
    var stepBusy by remember { mutableStateOf(false) }
    var pendingGap by remember { mutableStateOf(false) }
    var openPositionHasGap by remember { mutableStateOf(false) }
    var uncertainTrades by remember { mutableStateOf(0) }
    val palette = Dossier.colors

    DisposableEffect(store) {
        onDispose { downloadJob?.cancel(); playJob?.cancel() }
    }
    LaunchedEffect(store) {
        try {
            available = withContext(Dispatchers.IO) { store.first(symbol) != null }
            message = if (available) "Local history ready. Choose a start date." else "No history on this device yet."
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) { message = "Could not read local history: ${e.message}" }
    }

    suspend fun advance(allowOpenPositionGap: Boolean = false): Boolean {
        if (stepBusy || candles.isEmpty()) return false
        stepBusy = true
        val previous = candles.last()
        try {
            val pair = withContext(Dispatchers.IO) {
                val next = store.next(symbol, previous.time)
                next to if (next == null) emptyList() else store.window(symbol, next.time, 5000)
            }
            val next = pair.first ?: run { message = "End of downloaded history"; return false }
            val old = position
            if (next.time - previous.time > 60_000L && old != null && !allowOpenPositionGap) {
                pendingGap = true
                message = "Gap before next bar: the position outcome within the missing interval is unknown. Close now or confirm to continue using the next open."
                return false
            }
            pendingGap = false
            if (next.time - previous.time > 60_000L && old != null) openPositionHasGap = true
            if (old != null) when (val result = advanceSimPosition(old, next)) {
                is SimStep.Open -> position = result.position
                is SimStep.Closed -> { if (openPositionHasGap) uncertainTrades++; openPositionHasGap = false; position = null; trades = trades + result.trade; message = "${result.trade.reason} · ${String.format(Locale.US, "%.2f", result.trade.netQuote)} quote currency" }
            }
            if (next.time - previous.time > 60_000L) message = "Data gap before this candle; no missing bars were fabricated."
            candles = pair.second
            return true
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) { message = e.message ?: "Replay failed"; return false }
        finally { stepBusy = false }
    }

    Dialog(onDismissRequest = { if (!busy) onClose() }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(Modifier.fillMaxSize().background(palette.bg).imePadding().padding(12.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("HISTORICAL BACKTEST · $symbol", color = palette.bone, fontSize = 18.sp)
            Text("HistData bid M1 · fixed UTC−5 · simulated trades only. Live TradingView and alerts remain separate.", color = palette.muted, fontSize = 11.sp)
            if (symbol == "NSXUSD" || symbol == "SPXUSD") {
                Text("This HistData index CFD is a different provider/feed from ${market.symbol}; prices and contract details may differ.", color = palette.muted, fontSize = 11.sp)
            }
            Text(message, color = palette.muted, fontSize = 12.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                DossierButton(if (deleting) "Deleting…" else if (busy) "Cancel download" else "Download history", {
                    if (busy) {
                        downloadProgressToken = null
                        message = "Cancelling after the current HistData network read…"
                        downloadJob?.cancel()
                        return@DossierButton
                    }
                    busy = true
                    message = "Connecting to HistData to list available periods…"
                    val progressToken = Any()
                    downloadProgressToken = progressToken
                    val reportProgress: (String) -> Unit = { text ->
                        scope.launch(Dispatchers.Main.immediate) {
                            if (busy && downloadProgressToken === progressToken) message = text
                        }
                    }
                    downloadJob = scope.launch {
                        try {
                            val periods = withContext(Dispatchers.IO) {
                                val job = currentCoroutineContext()
                                HistDataDownload().availablePeriods(symbol, progress = reportProgress) { job.ensureActive() }
                            }
                            var imported = 0
                            val missing = mutableListOf<String>()
                            for ((index, period) in periods.withIndex()) {
                                ensureActive()
                                message = "History ${index + 1}/${periods.size} · $period (monthly fallback if needed)"
                                val result = withContext(Dispatchers.IO) {
                                    val job = currentCoroutineContext()
                                    val client = HistDataDownload()
                                    importHistDataPeriod(symbol, period, context.cacheDir,
                                        alreadyDownloaded = { store.downloaded(symbol, it) },
                                        download = { label, file -> client.download(symbol, label, file, progress = reportProgress) { job.ensureActive() } },
                                        importArchive = { label, file ->
                                            store.importArchive(symbol, label, file,
                                                progress = { count -> reportProgress("Importing $label · ${count} candles…") }) { job.ensureActive() }
                                        },
                                        checkCancelled = { job.ensureActive() },
                                        progress = reportProgress)
                                }
                                imported += result.imported
                                missing.addAll(result.missing)
                                if (result.imported > 0) available = true
                            }
                            message = if (missing.isEmpty()) "History ready · $imported new periods downloaded"
                                else "History partially downloaded · $imported new periods; unavailable: ${missing.joinToString(", ")}. Retry later."

                        } catch (e: CancellationException) { message = "Download cancelled; completed periods kept"; throw e }
                        catch (e: Exception) { message = if (e is java.net.SocketTimeoutException)
                            "HistData timed out after 3 attempts. Check the connection or try later. Completed periods kept."
                            else "Download failed: ${e.message ?: "network error"}. Completed periods kept." }
                        finally {
                            downloadProgressToken = null
                            // A failed/cancelled annual fallback may already have committed months.
                            val stored = withContext(NonCancellable + Dispatchers.IO) { runCatching { store.first(symbol) != null }.getOrNull() }
                            if (stored != null) available = stored
                            busy = false
                        }
                    }
                }, modifier = Modifier.weight(1f), enabled = !deleting && (busy || (!running && position == null && !stepBusy)))
                DossierButton("Close", onClose, enabled = !busy, modifier = Modifier.weight(0.45f))
            }
            Text("Downloads available periods for this market; storage and data use may be substantial. Keep this panel open. Reopen to resume. Previously downloaded periods are skipped; the latest month is a snapshot.", color = palette.muted, fontSize = 10.sp)
            if (available && !busy && candles.isEmpty()) {
                if (!confirmDelete) {
                    DossierButton("Delete local history", { confirmDelete = true })
                } else {
                    Text("Delete all downloaded history for $symbol from this device?", color = palette.bone, fontSize = 12.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        DossierButton("Confirm delete", {
                            busy = true; deleting = true
                            scope.launch {
                                try { withContext(Dispatchers.IO) { store.deleteSymbol(symbol) }; available = false; message = "Local history deleted" }
                                catch (e: CancellationException) { throw e }
                                catch (e: Exception) { message = "Delete failed: ${e.message}" }
                                finally { busy = false; deleting = false; confirmDelete = false }
                            }
                        }, modifier = Modifier.weight(1f))
                        DossierButton("Cancel", { confirmDelete = false }, modifier = Modifier.weight(1f))
                    }
                }
            }
            DossierTextField(value = date, onValueChange = { date = it }, label = "Start date (YYYY-MM-DD, UTC−5)", placeholder = "2000-01-01")
            DossierButton("Open backtest", {
                try {
                    val start = LocalDate.parse(date).atStartOfDay().toInstant(ZoneOffset.ofHours(-5)).toEpochMilli()
                    playJob?.cancel(); running = false
                    scope.launch {
                        try {
                            val first = withContext(Dispatchers.IO) { store.atOrAfter(symbol, start) }
                            if (first == null) { message = "No downloaded bars at or after this date"; return@launch }
                            candles = withContext(Dispatchers.IO) { store.window(symbol, first.time, 5000) }
                            position = null; trades = emptyList(); pendingGap = false; openPositionHasGap = false; uncertainTrades = 0; message = "Replay ready · steps use M1"
                        } catch (e: CancellationException) { throw e }
                        catch (e: Exception) { message = e.message ?: "Could not open history" }
                    }
                } catch (_: Exception) { message = "Enter a valid date as YYYY-MM-DD" }
            }, enabled = available && !busy && position == null && !running && !stepBusy)
            if (candles.isNotEmpty()) {
                DossierButton("Exit replay", {
                    playJob?.cancel(); running = false; candles = emptyList(); position = null; trades = emptyList(); pendingGap = false; openPositionHasGap = false; uncertainTrades = 0; message = "Replay closed"
                }, enabled = !stepBusy && !running)
                Text("Revealed through ${Instant.ofEpochMilli(candles.last().time).atOffset(ZoneOffset.ofHours(-5)).format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"))} UTC−5", color = palette.bone, fontSize = 11.sp)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    listOf(1, 3, 5, 15, 30, 60, 240).forEach { minutes ->
                        DossierButton("${if (timeframe == minutes) "• " else ""}${if (minutes < 60) "${minutes}M" else "${minutes / 60}H"}", { timeframe = minutes })
                    }
                }
                val displayBars = remember(candles, timeframe) { aggregateRevealed(candles, timeframe) }
                PriceChart(candles = displayBars, precision = market.fixed, modifier = Modifier.fillMaxWidth().height(300.dp),
                    symbol = "HISTDATA:$symbol", timeframeLabel = "${timeframe}M REPLAY", intervalMs = 0L,
                    resetKey = "history-$symbol-$timeframe", viewportKey = "history-$symbol", skinId = settings.chartSkin,
                    backgroundColor = settings.chartBackground, candleAppearance = settings.candleAppearance)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DossierButton("Next bar", { scope.launch { advance() } }, enabled = !running && !stepBusy, modifier = Modifier.weight(1f))
                    DossierButton(if (running) "Pause" else "Play", {
                        if (running) { playJob?.cancel(); running = false }
                        else {
                            running = true
                            playJob = scope.launch {
                                try {
                                    while (isActive) {
                                        if (!advance()) break
                                        delay(250)
                                    }
                                } finally { running = false }
                            }
                        }
                    }, enabled = (!stepBusy && !pendingGap) || running, modifier = Modifier.weight(1f))
                }
                if (pendingGap) {
                    Text("No data inside this gap. A stop or target could have been hit there; results after continuing are only an assumption.", color = palette.red, fontSize = 11.sp)
                    DossierButton("Continue across gap", { scope.launch { advance(true) } }, enabled = !running && !stepBusy)
                }
                Text("Orders execute on the revealed close; stop wins if both levels occur inside one bar. Bid-only data: enter a fixed spread and fee. Steps are one minute; the first and last higher-timeframe bars may be partial. Trades are kept for this session only.", color = palette.muted, fontSize = 10.sp)
                DossierTextField(value = quantity, onValueChange = { quantity = it }, label = "Quantity (base units)", placeholder = "1000")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DossierTextField(value = spread, onValueChange = { spread = it }, label = "Spread (price)", placeholder = "0", modifier = Modifier.weight(1f))
                    DossierTextField(value = fee, onValueChange = { fee = it }, label = "Fee per side", placeholder = "0", modifier = Modifier.weight(1f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DossierTextField(value = stop, onValueChange = { stop = it }, label = "Stop (optional)", placeholder = "", modifier = Modifier.weight(1f))
                    DossierTextField(value = target, onValueChange = { target = it }, label = "Target (optional)", placeholder = "", modifier = Modifier.weight(1f))
                }
                fun trade(side: SimSide) {
                    try {
                        val current = candles.last()
                        val s = if (stop.isBlank()) null else stop.toDouble()
                        val t = if (target.isBlank()) null else target.toDouble()
                        openPositionHasGap = false
                        position = openSimPosition(side, current.close, current.time, quantity.toDouble(), s, t, SimCosts(spread.toDouble(), fee.toDouble()))
                        message = "${side.name} opened at ${position?.entry}"
                    } catch (_: Exception) { message = "Invalid quantity, cost, stop or target" }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DossierButton("Buy", { trade(SimSide.LONG) }, enabled = position == null && !running && !stepBusy, modifier = Modifier.weight(1f))
                    DossierButton("Sell", { trade(SimSide.SHORT) }, enabled = position == null && !running && !stepBusy, modifier = Modifier.weight(1f))
                    DossierButton("Close trade", {
                        position?.let { p ->
                            val t = closeSimPosition(p, candles.last().close, candles.last().time).trade
                            if (openPositionHasGap) uncertainTrades++
                            openPositionHasGap = false; trades = trades + t; position = null; message = "Closed · ${String.format(Locale.US, "%.2f", t.netQuote)} quote currency"
                        }
                    }, enabled = position != null && !running && !stepBusy, modifier = Modifier.weight(1f))
                }
                Text("${if (position == null) "Flat" else "Open ${position?.side} @ ${position?.entry}"} · ${trades.size} trades · net ${String.format(Locale.US, "%.2f", trades.sumOf { it.netQuote })} (quote currency)", color = palette.bone, fontSize = 11.sp)
                if (uncertainTrades > 0 || openPositionHasGap) Text("Some positions span missing data; their outcomes are estimates.", color = palette.red, fontSize = 11.sp)
                trades.takeLast(10).asReversed().forEach { trade ->
                    Text("${trade.position.side} ${trade.position.entry} → ${trade.exitPrice} · ${trade.reason} · ${String.format(Locale.US, "%.2f", trade.netQuote)}", color = palette.muted, fontSize = 10.sp)
                }
            }
        }
    }
}
