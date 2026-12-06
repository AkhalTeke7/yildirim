package com.pricealert.dossier.remote

import android.graphics.Bitmap
import android.util.Log
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import com.pricealert.dossier.PriceAlertApp
import com.pricealert.dossier.backtest.DukascopyDownload
import com.pricealert.dossier.backtest.DukascopyProtocol
import com.pricealert.dossier.backtest.ReplayClock
import com.pricealert.dossier.backtest.ReplayStore
import com.pricealert.dossier.alert.AlertFactory
import com.pricealert.dossier.alert.StructureCodec
import com.pricealert.dossier.alert.TradingViewStreamService
import com.pricealert.dossier.data.ProviderKey
import com.pricealert.dossier.data.toConfig
import com.pricealert.dossier.data.TRACKED_PAIRS
import com.pricealert.dossier.data.checklist.ChecklistItem
import com.pricealert.dossier.data.checklist.ChecklistCategory
import com.pricealert.dossier.data.checklist.ChecklistState
import com.pricealert.dossier.data.checklist.PreTradeChecklist
import com.pricealert.dossier.data.sessions.MarketSessions
import com.pricealert.dossier.data.ai.AlertProposal
import com.pricealert.dossier.data.ai.AiTurnEvent
import com.pricealert.dossier.data.ai.BUILTIN_SKILLS
import com.pricealert.dossier.data.ai.PROVIDER_CATALOG
import com.pricealert.dossier.data.ai.maskKey
import com.pricealert.dossier.data.ai.mergeSkills
import com.pricealert.dossier.data.ai.providerById
import com.pricealert.dossier.data.ai.validateKey
import com.pricealert.dossier.data.db.AlertEntity
import com.pricealert.dossier.data.db.JournalStrategyEntity
import com.pricealert.dossier.data.db.SkillEntity
import com.pricealert.dossier.data.db.TradeEntity
import com.pricealert.dossier.data.indicators.HiddenIndicators
import com.pricealert.dossier.data.indicators.IndicatorSettings
import com.pricealert.dossier.data.indicators.IndicatorStore
import com.pricealert.dossier.data.local.ChartPanes
import com.pricealert.dossier.data.local.ChartPaneLayout
import com.pricealert.dossier.data.local.Candle
import com.pricealert.dossier.data.local.ChartSnapshot
import com.pricealert.dossier.data.local.ChartTimeframe
import com.pricealert.dossier.data.local.CandleSnapshotter
import com.pricealert.dossier.data.local.DEFAULT_CHART_INTERVAL
import com.pricealert.dossier.pine.PineBar
import com.pricealert.dossier.pine.PineCompatibility
import com.pricealert.dossier.pine.PineEngine
import com.pricealert.dossier.data.journal.JournalResolver
import com.pricealert.dossier.data.journal.encodeJournalPositionBoxes
import com.pricealert.dossier.data.journal.journalPositionBoxes
import com.pricealert.dossier.ui.journal.analyzeJournal
import com.pricealert.dossier.ui.journal.decodeJournalImage
import com.pricealert.dossier.ui.journal.journalOutcome
import com.pricealert.dossier.ui.journal.journalDirection
import com.pricealert.dossier.ui.journal.JOURNAL_PAIRS
import com.pricealert.dossier.ui.journal.JournalImageRef
import com.pricealert.dossier.ui.journal.encodeJournalImages
import com.pricealert.dossier.ui.journal.encodeJournalStrategies
import com.pricealert.dossier.ui.journal.journalImages
import com.pricealert.dossier.ui.journal.journalMatchesSearch
import com.pricealert.dossier.ui.journal.journalStrategies
import com.pricealert.dossier.ui.journal.journalTradeDate
import com.pricealert.dossier.ui.journal.parseJournalDate
import com.pricealert.dossier.ui.markets.CANDLE_THEMES
import com.pricealert.dossier.ui.markets.ChartDrawing
import com.pricealert.dossier.ui.markets.ChartDrawings
import com.pricealert.dossier.ui.markets.CHART_BACKGROUNDS
import com.pricealert.dossier.ui.markets.ChartBackground
import com.pricealert.dossier.ui.markets.ChartSkinColors
import com.pricealert.dossier.ui.markets.withBackground
import com.pricealert.dossier.ui.markets.DrawingTool
import com.pricealert.dossier.ui.markets.OpenChartSkin
import com.pricealert.dossier.ui.news.COUNTRIES
import com.pricealert.dossier.ui.news.defaultWeekOffset
import com.pricealert.dossier.ui.news.weekdayMidnights
import com.pricealert.dossier.ui.news.currentWeekRange
import com.pricealert.dossier.ui.theme.ThemeMode
import com.pricealert.dossier.ui.theme.UiStyle
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCall
import io.ktor.server.application.call
import io.ktor.server.request.receiveText
import io.ktor.server.response.respondBytes
import io.ktor.server.response.respondText
import io.ktor.server.routing.Route
import io.ktor.server.routing.delete
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.put
import io.ktor.server.routing.route
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.UUID
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneOffset
import java.net.SocketTimeoutException
import java.util.concurrent.ConcurrentHashMap

/**
 * Every feature endpoint the Remote Access API exposes, grouped the way the app
 * itself is grouped.
 *
 * The rule these routes follow is the one the whole module is built on: **no
 * business logic of their own**. A request is validated, handed to the very same
 * object the matching Android screen uses — `app.journal`, `app.indicators`,
 * `app.alertEngine`, `AlertFactory`, `app.settings`, `app.chartFeed`,
 * `app.aiChat`, `PineEngine` — and the result is encoded with [RemoteJson]. So a
 * trade saved from a browser lands in the same `trades` table, fires the same
 * image writer and shows up on the phone, and an alert created on the phone is
 * served here without a second copy of anything.
 *
 * The paths below are exactly the ones [RemoteFeatures] declares; the build's
 * endpoint inventory check compares the two lists.
 */

// ====================================================================== feedback

/**
 * File a bug report or a feature request with the admin Worker — the same place the phone
 * reads announcements from. The dashboard posts `{ kind, message, imageDataUrl? }`; the
 * image is decoded, bounded and re-encoded on the phone so it always fits the Worker's
 * 600 KB cap, then relayed. The user never sees the Worker's address or its APP_KEY.
 */
private fun Route.feedbackRoutes(deps: ServerDeps) {
    route("/api/feedback") {
        post {
            call.require(deps) ?: return@post
            val gate = com.pricealert.dossier.data.admin.FeatureGate
            if (!gate.isEnabled("feedback")) {
                call.fail(HttpStatusCode.Forbidden, gate.message("feedback"))
                return@post
            }
            val body = call.bodyObject()
            val kind = when (body.text("kind", 16).lowercase(Locale.ROOT)) {
                "bug" -> "bug"
                "feature" -> "feature"
                else -> {
                    call.fail(HttpStatusCode.BadRequest, "kind must be 'bug' or 'feature'")
                    return@post
                }
            }
            val message = body.text("message", Limits.TEXT)
            if (message.length < 3) {
                call.fail(HttpStatusCode.BadRequest, "Write a little more so the team can act on it")
                return@post
            }
            val imageDataUrl = body.rawText("imageDataUrl", Limits.IMAGE + 100)
            val image = if (imageDataUrl.isNotBlank()) {
                com.pricealert.dossier.data.admin.FeedbackRelay.encodeFeedbackImageDataUrl(imageDataUrl)
                    ?: run {
                        call.fail(HttpStatusCode.BadRequest, "The attached image could not be decoded")
                        return@post
                    }
            } else null
            val id = runCatching {
                com.pricealert.dossier.data.admin.FeedbackRelay.send(deps.app, kind, message, image, platform = "web")
            }.getOrElse { error ->
                call.fail(HttpStatusCode.BadGateway, error.message?.take(200) ?: "The report could not reach the team")
                return@post
            }
            call.json(JSONObject().put("ok", true).put("id", id ?: JSONObject.NULL))
        }
    }
}

internal fun Route.featureRoutes(deps: ServerDeps) {
    marketsRoutes(deps)
    alertsRoutes(deps)
    journalRoutes(deps)
    newsRoutes(deps)
    sessionsRoutes(deps)
    checklistRoutes(deps)
    aiRoutes(deps)
    indicatorRoutes(deps)
    settingsRoutes(deps)
    inboxRoutes(deps)
    feedbackRoutes(deps)
}

private const val MAX_REPLAY_BURST = 240
/** Enough M1 bars to serve even a full day-candle burst without letting one response balloon. */
private const val MAX_REPLAY_BURST_BARS = 2000

private const val TAG = "Yildirim.Remote"

/**
 * Timeframes the chart feed speaks. This used to be a second, longer copy of the
 * phone's rail; both now come from [ChartTimeframe], so a timeframe offered here
 * is always one the phone's own rail can select and highlight.
 */
private val REMOTE_CHART_INTERVALS: List<Pair<String, String>> = ChartTimeframe.pairs

// ======================================================================= markets

private val historyDownloadMutex = Mutex()
private val historyDownloadCounts = ConcurrentHashMap<String, Pair<Int, Int>>()
private val historyDownloadProgress = ConcurrentHashMap<String, String>()
/**
 * Symbols whose dashboard download was asked to stop.
 *
 * The phone cancels its own download by closing the socket. A browser cannot:
 * its HTTP request is the whole run, so the server has to be told. Without this
 * the dashboard's "Stop download" only stopped *asking* for the next month and
 * the phone kept fetching the one in flight to the end.
 */
private val historyDownloadStops = ConcurrentHashMap.newKeySet<String>()

/** Ends a run cleanly (never a coroutine cancellation, which the route rethrows). */
private class HistoryDownloadCancelled : Exception("History download cancelled")

private fun Route.marketsRoutes(deps: ServerDeps) {
    route("/api/markets") {

        /** Historical data remains in the phone's app-private database, separate from live feeds. */
        fun contextJson(store: ReplayStore, symbol: String, before: Long, months: Int, minutes: Int): JSONObject {
            val from = ReplayClock.lookbackStart(before, months)
            val until = ReplayClock.bucketStart(before, minutes)
            val context = store.aggregate(symbol, from, until, minutes)
            return JSONObject()
                .put("context", jsonArray(context, RemoteJson::candle))
                .put("contextStart", context.firstOrNull()?.time ?: before)
                .put("contextCount", context.size)
        }

        get("history") {
            call.require(deps) ?: return@get
            val symbol = DukascopyProtocol.resolve(call.query("symbol"))
            if (symbol == null) { call.fail(HttpStatusCode.BadRequest, "Historical data is not available for this instrument"); return@get }
            val store = ReplayStore.instance(deps.app)
            val (first, last) = withContext(Dispatchers.IO) { store.first(symbol) to store.last(symbol) }
            val instrument = DukascopyProtocol.instrument(symbol)
            call.json(JSONObject().put("symbol", symbol).put("available", first != null)
                .put("first", first?.time ?: JSONObject.NULL)
                .put("last", last?.time ?: JSONObject.NULL)
                .put("label", instrument?.label ?: symbol)
                .put("since", instrument?.since?.toString() ?: JSONObject.NULL)
                .put("months", JSONArray(DukascopyProtocol.months(symbol)))
                .put("differentFeed", instrument?.kind == DukascopyProtocol.Kind.INDEX))
        }
        /**
         * Every instrument the replay can open, live-rail entry or not.
         *
         * This is the currency picker: Dukascopy lists far more than the phone's
         * live market list, and a symbol TradingView does not carry is still a
         * perfectly good replay — it just has no live price next to it.
         */
        get("history/instruments") {
            call.require(deps) ?: return@get
            val store = ReplayStore.instance(deps.app)
            val today = LocalDate.now(ZoneOffset.UTC)
            val rows = withContext(Dispatchers.IO) {
                DukascopyProtocol.INSTRUMENTS.map { instrument ->
                    val first = runCatching { store.first(instrument.code)?.time }.getOrNull()
                    JSONObject()
                        .put("code", instrument.code)
                        .put("label", instrument.label)
                        .put("kind", instrument.kind.name.lowercase())
                        .put("liveSymbol", instrument.liveSymbol ?: JSONObject.NULL)
                        .put("since", instrument.since.toString())
                        .put("months", JSONArray(DukascopyProtocol.months(instrument.code, today)))
                        .put("available", first != null)
                        .put("first", first ?: JSONObject.NULL)
                }
            }
            call.json(JSONObject().put("instruments", JSONArray(rows)))
        }
        get("history/progress") {
            call.require(deps) ?: return@get
            val symbol = DukascopyProtocol.resolve(call.query("symbol"))
            if (symbol == null) { call.fail(HttpStatusCode.BadRequest, "Historical data is not available for this instrument"); return@get }
            val message = historyDownloadProgress[symbol]
            val counts = historyDownloadCounts[symbol]
            call.json(JSONObject().put("active", message != null).put("message", message ?: JSONObject.NULL)
                .put("completed", counts?.first ?: JSONObject.NULL).put("total", counts?.second ?: JSONObject.NULL))
        }
        post("history") {
            call.require(deps) ?: return@post
            val body = call.bodyObject()
            val symbol = DukascopyProtocol.resolve(body.text("symbol", Limits.NAME))
            if (symbol == null) { call.fail(HttpStatusCode.BadRequest, "Historical data is not available for this instrument"); return@post }
            val action = body.text("action", 16)
            val store = ReplayStore.instance(deps.app)
            try {
                val result = when (action) {
                    "periods" -> {
                        // The catalog already knows every month the provider has, so
                        // there is nothing to scrape: only the stored days are checked.
                        val today = java.time.YearMonth.now(java.time.ZoneOffset.UTC)
                        withContext(Dispatchers.IO) {
                            val periods = DukascopyProtocol.months(symbol).filterNot { label ->
                                store.downloaded(symbol, label) && !DukascopyProtocol.isRefreshTarget(label, today)
                            }
                            JSONObject().put("periods", JSONArray(periods))
                                .put("since", DukascopyProtocol.instrument(symbol)?.since?.toString() ?: JSONObject.NULL)
                        }
                    }
                    "cancel" -> {
                        // Recorded, not removed here: the run's own finally clears it, so a
                        // cancel that races the start of the next run cannot leak into it.
                        historyDownloadStops.add(symbol)
                        JSONObject().put("ok", true).put("cancelled", true)
                    }
                    "download" -> {
                        val period = body.text("period", 10)
                        // A month (`YYYYMM`) keeps the prompt's period list honest, and a
                        // day (`YYYY-MM-DD`) is what a chosen start/end range resolves to.
                        val month = DukascopyProtocol.parseMonth(period)
                        val day = DukascopyProtocol.parseDay(period)
                        require(month != null || day != null) {
                            "Send a month like 201603 or a day like 2016-03-15, not '$period'"
                        }
                        // A month before the instrument's first day has nothing to
                        // fetch: clamp it to the series start, which makes the range
                        // empty and the answer honest (`imported: 0`), instead of
                        // failing the whole run on its first month.
                        val since = DukascopyProtocol.instrument(symbol)?.since
                        val requestedFrom = month?.atDay(1) ?: day!!
                        val from = if (since != null && requestedFrom.isBefore(since)) since else requestedFrom
                        val to = month?.atEndOfMonth() ?: day!!
                        historyDownloadStops.remove(symbol)
                        historyDownloadCounts.remove(symbol)
                        historyDownloadProgress[symbol] = "Checking saved days for $period on the phone…"
                        try {
                            historyDownloadMutex.withLock {
                                withContext(Dispatchers.IO) {
                                    val job = currentCoroutineContext()
                                    val client = DukascopyDownload()
                                    val report: (String) -> Unit = { text -> historyDownloadProgress[symbol] = text }
                                    val todayUtc = LocalDate.now(ZoneOffset.UTC)
                                    val lastComplete = DukascopyProtocol.lastCompleteDay(todayUtc)
                                    val until = if (!to.isBefore(lastComplete)) todayUtc else minOf(to, todayUtc)
                                    val checkCancelled: () -> Unit = {
                                        job.ensureActive()
                                        if (symbol in historyDownloadStops) throw HistoryDownloadCancelled()
                                    }
                                    try {
                                        val imported = client.range(symbol, from, until,
                                            alreadyDownloaded = { label ->
                                                store.downloaded(symbol, label) &&
                                                    java.time.LocalDate.parse(label).isBefore(lastComplete)
                                            },
                                            importDay = { label, bars ->
                                                store.importDay(symbol, label, bars,
                                                    progress = { count -> report("Importing $label · $count candles…") }, checkCancelled = checkCancelled)
                                            },
                                            report = report,
                                            onProgress = { completed, total -> historyDownloadCounts[symbol] = completed to total },
                                            checkCancelled = checkCancelled)
                                        JSONObject().put("ok", true).put("period", period)
                                            .put("imported", imported.imported).put("missing", JSONArray(imported.missing))
                                            .put("emptyDays", imported.emptyDays)
                                    } catch (e: HistoryDownloadCancelled) {
                                        // Days already committed stay; the answer is still "ok" so
                                        // the dashboard stops asking instead of reporting a failure.
                                        JSONObject().put("ok", true).put("cancelled", true).put("period", period)
                                    }
                                }
                            }
                        } finally {
                            historyDownloadCounts.remove(symbol)
                            historyDownloadProgress.remove(symbol)
                            historyDownloadStops.remove(symbol)
                        }
                    }
                    "probe" -> {
                        // One day, decoded and summarised — so a feed that answers but
                        // decodes wrongly can be diagnosed from the dashboard instead of
                        // from a phone log.
                        val day = DukascopyProtocol.parseDay(body.text("date", 10))
                            ?: DukascopyProtocol.lastCompleteDay()
                        withContext(Dispatchers.IO) {
                            val bars = runCatching { DukascopyDownload().day(symbol, day) }
                            JSONObject().put("ok", bars.isSuccess)
                                .put("url", DukascopyProtocol.dayUrl(symbol, day))
                                .put("date", day.toString())
                                .put("candles", bars.getOrDefault(emptyList()).size)
                                .put("first", bars.getOrNull()?.firstOrNull()?.let { RemoteJson.candle(it) } ?: JSONObject.NULL)
                                .put("last", bars.getOrNull()?.lastOrNull()?.let { RemoteJson.candle(it) } ?: JSONObject.NULL)
                                .put("error", bars.exceptionOrNull()?.message?.let { JSONObject().put("message", it) } ?: JSONObject.NULL)
                        }
                    }
                    "open", "context", "next" -> withContext(Dispatchers.IO) {
                        val minutes = ReplayClock.normalize(body.optInt("timeframeMinutes", 1))
                        val months = body.optInt("lookbackMonths", ReplayClock.LOOKBACK_MONTHS)
                            .coerceIn(1, ReplayClock.MAX_LOOKBACK_MONTHS)
                        // An optional exclusive limit bounds both returned bars and journal settlement.
                        // Older clients omit it and retain the reserved-day behavior.
                        val requestedEnd = if (body.has("endExclusive")) {
                            body.optLong("endExclusive", 0L).also { require(it > 0L) { "Invalid replay end timestamp" } }
                        } else Long.MAX_VALUE
                        when (action) {
                            "open" -> {
                                val day = LocalDate.parse(body.text("date", 10))
                                val clock = runCatching { LocalTime.parse(body.text("time", 5)) }.getOrElse { LocalTime.MIDNIGHT }
                                val start = day.atTime(clock).toInstant(ZoneOffset.ofHours(-5)).toEpochMilli()
                                val end = store.last(symbol)?.time
                                val reservedDay = end?.let { ReplayClock.reservedDayStart(it) }
                                val ceiling = reservedDay?.let { minOf(it, requestedEnd) }
                                require(requestedEnd > start) { "Replay end must be after start" }
                                val first = if (ceiling != null && start < ceiling) store.atOrAfter(symbol, start) else null
                                // The chosen date must actually be the date the replay opens on.
                                // `atOrAfter` happily returned the next bar the store owns, so
                                // asking for 2016 with only 2024 downloaded opened the replay in
                                // 2024 and looked like a hard-coded start. Four days is the
                                // widest legitimate gap (a weekend plus a bank holiday); beyond
                                // that the honest answer is "no data for this date".
                                val covered = first != null && first.time - start <= 4L * 86_400_000L
                                if (first == null || !covered || ceiling == null || first.time >= ceiling) {
                                    val reason = when {
                                        reservedDay != null && start in reservedDay until (reservedDay + ReplayClock.DAY_MS) -> "reserved-day"
                                        first == null -> "no-data"
                                        !covered || first.time >= requestedEnd -> "no-data-for-date"
                                        else -> "reserved-day"
                                    }
                                    JSONObject().put("found", false).put("gap", false)
                                        .put("reason", reason)
                                        .put("requestedStart", start)
                                        .put("end", JSONObject.NULL).put("start", JSONObject.NULL)
                                        .put("context", JSONArray()).put("contextStart", JSONObject.NULL)
                                        .put("candles", JSONArray())
                                } else {
                                    val seed = store.range(symbol, first.time - 1, ceiling, ReplayClock.SEED_BARS)
                                    contextJson(store, symbol, first.time, months, minutes)
                                        .put("found", true).put("gap", false)
                                        .put("end", end).put("start", first.time)
                                        .put("candles", jsonArray(seed, RemoteJson::candle))
                                }
                            }
                            "context" -> {
                                val before = body.optLong("before", 0L)
                                require(before > 0) { "Invalid replay timestamp" }
                                contextJson(store, symbol, before, months, minutes)
                            }
                            else -> {
                                require(body.has("after")) { "Missing replay timestamp" }
                                val after = body.optLong("after", Long.MIN_VALUE)
                                require(after > 0) { "Invalid replay timestamp" }
                                val steps = body.optInt("steps", 1).coerceIn(1, MAX_REPLAY_BURST)
                                if (steps <= 1) {
                                    val ceiling = store.last(symbol)?.let { minOf(ReplayClock.reservedDayStart(it.time), requestedEnd) }
                                    val next = store.next(symbol, after)
                                    if (next == null || (ceiling != null && next.time >= ceiling)) {
                                        JSONObject().put("found", false).put("gap", false).put("candles", JSONArray())
                                    } else {
                                        // One *displayed* candle: **every** M1 bar in the next bar's
                                        // UTC−5 bucket, never a whole minute at higher timeframes.
                                        //
                                        // The window starts at the bucket start, not at `after`. When
                                        // the cursor sat inside the bucket — which happens as soon as
                                        // the trader switches timeframe mid-replay, because the cursor
                                        // is whatever bar was revealed last — starting at `after`
                                        // served only the remainder of the bucket. The client then
                                        // built a candle from 2 of 5 minutes and labelled it with the
                                        // full bucket, so its high and low were wrong and the chart
                                        // showed a hole where the missing minutes should have been.
                                        val bucketOpens = ReplayClock.bucketStart(next.time, minutes)
                                        val from = minOf(after, bucketOpens - ReplayClock.MINUTE_MS)
                                        val until = minOf(ReplayClock.bucketEnd(next.time, minutes), ceiling ?: Long.MAX_VALUE)
                                        val chunk = store.range(symbol, from, until, minutes)
                                        // Whole buckets can contain already-revealed bars. Detect
                                        // risk only on fresh real minutes, and never fabricate
                                        // leading, interior or trailing prices in a missing interval.
                                        val fresh = chunk.filter { it.time > after }
                                        val gap = next.time - after > ReplayClock.MINUTE_MS ||
                                            fresh.zipWithNext().any { (a, b) -> b.time - a.time > ReplayClock.MINUTE_MS }
                                        val withhold = gap && body.optBoolean("positionOpen", false) &&
                                            !body.optBoolean("allowGap", false)
                                        val revealed: List<Candle> = if (withhold) emptyList() else chunk
                                        val newlyRevealed = revealed.filter { it.time > after }
                                        if (newlyRevealed.isNotEmpty()) {
                                            runCatching {
                                                JournalResolver.settleBacktestBars(
                                                    providerSymbol = symbol,
                                                    bars = newlyRevealed,
                                                    openTrades = { deps.app.journal.tradesOnce() },
                                                    save = { trade -> deps.app.journal.saveTrade(trade) },
                                                )
                                            }
                                        }
                                        JSONObject().put("found", true).put("gap", withhold)
                                            .put("candles", jsonArray(revealed, RemoteJson::candle))
                                    }
                                } else {
                                    // Optional batch reads for older clients. Interactive Play
                                    // requests one bucket at a time. Same laws:
                                    // no invented bars, only the gap candle is withheld, the
                                    // reserved day is never served.
                                    val ceiling = store.last(symbol)?.let { minOf(ReplayClock.reservedDayStart(it.time), requestedEnd) }
                                    var cursor = after
                                    var revealedBars = 0
                                    var gapStop = false
                                    var servedAny = false
                                    val revealed = mutableListOf<Candle>()
                                    for (i in 0 until steps) {
                                        if (revealedBars >= MAX_REPLAY_BURST_BARS) break
                                        val next = store.next(symbol, cursor) ?: break
                                        // Do not even use a reserved-day bar to synthesize a
                                        // preceding part of a bucket that crosses midnight.
                                        if (ceiling != null && next.time >= ceiling) break
                                        // Whole buckets only — see the single-step branch for why.
                                        val bucketOpens = ReplayClock.bucketStart(next.time, minutes)
                                        val from = minOf(cursor, bucketOpens - ReplayClock.MINUTE_MS)
                                        val bucketEnd = ReplayClock.bucketEnd(next.time, minutes)
                                        val until = minOf(bucketEnd, ceiling ?: Long.MAX_VALUE)
                                        val bucket = store.range(symbol, from, until, minutes)
                                        if (bucket.isEmpty()) break
                                        val fresh = bucket.filter { it.time > cursor }
                                        if (fresh.isEmpty()) break
                                        val gap = next.time - cursor > ReplayClock.MINUTE_MS ||
                                            fresh.zipWithNext().any { (a, b) -> b.time - a.time > ReplayClock.MINUTE_MS }
                                        if (gap && body.optBoolean("positionOpen", false) && !body.optBoolean("allowGap", false)) {
                                            gapStop = true // return everything safely revealed before the gap
                                            break
                                        }
                                        revealed.addAll(bucket)
                                        revealedBars += bucket.size
                                        // The range already contains every real minute in this
                                        // bucket. Keep the last real cursor so missing trailing
                                        // minutes cannot hide a gap before the next bucket.
                                        cursor = fresh.last().time
                                        servedAny = true
                                        if (until < bucketEnd) break // the ceiling cut this bucket: done
                                    }
                                    if (!servedAny && !gapStop) {
                                        JSONObject().put("found", false).put("gap", false).put("candles", JSONArray())
                                    } else {
                                        val newlyRevealed = revealed.filter { it.time > after }
                                        if (newlyRevealed.isNotEmpty()) {
                                            runCatching {
                                                JournalResolver.settleBacktestBars(
                                                    providerSymbol = symbol,
                                                    bars = newlyRevealed,
                                                    openTrades = { deps.app.journal.tradesOnce() },
                                                    save = { trade -> deps.app.journal.saveTrade(trade) },
                                                )
                                            }
                                        }
                                        JSONObject().put("found", true).put("gap", gapStop)
                                            .put("candles", jsonArray(revealed, RemoteJson::candle))
                                    }
                                }
                            }
                        }
                    }
                    else -> throw IllegalArgumentException("Unknown historical action")
                }
                call.json(result)
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) {
                val message = if (e is SocketTimeoutException) "Dukascopy timed out after 3 attempts. Check the connection or try again later; completed days are kept."
                    else e.message?.take(200) ?: "Historical request failed"
                val status = if (e is IllegalArgumentException || e is java.time.DateTimeException) HttpStatusCode.BadRequest else HttpStatusCode.BadGateway
                call.fail(status, message)
            }
        }

        /** The watchlist: metadata, live price and the hidden flag in one row. */
        get("pairs") {
            call.require(deps) ?: return@get
            val settings = deps.app.settings.settings.first()
            val quotes = deps.app.tradingViewFeed.quotes.value
            val pairs = JSONArray()
            TRACKED_PAIRS.forEach { meta ->
                val quote = quotes[meta.symbol]
                pairs.put(
                    RemoteJson.pair(meta)
                        .put("hidden", settings.hiddenPairs.contains(meta.pair))
                        .num("price", quote?.price)
                        .num("change", quote?.change)
                        .put("display", quote?.display ?: ""),
                )
            }
            call.json(
                JSONObject()
                    .put("count", TRACKED_PAIRS.size)
                    .put("feed", deps.app.tradingViewFeed.status.value)
                    .put("pairs", pairs),
            )
        }

        get("quotes") {
            call.require(deps) ?: return@get
            val quotes = deps.app.tradingViewFeed.quotes.value
            val tracked = TRACKED_PAIRS.mapNotNull { meta -> quotes[meta.symbol] }
            val extras = quotes.values.filter { quote -> TRACKED_PAIRS.none { it.symbol == quote.symbol } }
            call.json(
                JSONObject()
                    .put("feed", deps.app.tradingViewFeed.status.value)
                    .put("count", tracked.size + extras.size)
                    .put("at", System.currentTimeMillis())
                    .put("quotes", jsonArray(tracked + extras, RemoteJson::quote)),
            )
        }

        /**
         * "Refresh now" — runs the feed's own REST fallback immediately instead of
         * waiting for the watchdog. Same snapshot code, same `_quotes`, same ticks.
         */
        post("refresh") {
            call.require(deps) ?: return@post
            runCatching { deps.app.tradingViewFeed.refreshNow() }
                .onFailure { error ->
                    Log.w(TAG, "remote snapshot refresh failed", error)
                    call.fail(
                        HttpStatusCode.BadGateway,
                        "Snapshot failed: ${error.message?.take(200) ?: error::class.java.simpleName}",
                    )
                    return@post
                }
            val quotes = deps.app.tradingViewFeed.quotes.value
            call.ok("Snapshot pulled from the REST fallback") {
                put("feed", deps.app.tradingViewFeed.status.value)
                put("count", quotes.size)
                put("quotes", jsonArray(TRACKED_PAIRS.mapNotNull { meta -> quotes[meta.symbol] }, RemoteJson::quote))
            }
        }

        /** Whatever the shared chart feed holds right now — the phone's own chart. */
        get("chart") {
            call.require(deps) ?: return@get
            val snapshot = deps.app.chartFeed.state.value
            val settings = deps.app.settings.settings.first()
            call.json(
                RemoteJson.chart(snapshot)
                    .put("intervals", intervalsJson(snapshot.interval))
                    .put("skin", skinJson(OpenChartSkin.of(settings.chartSkin).withBackground(settings.chartBackground)))
                    // Not "candles": RemoteJson.chart() already uses that key for the
                    // bar array, and JSONObject.put would replace it with the colours.
                    .put(
                        "candleColors",
                        JSONObject()
                            .put("bull", color(settings.candleBull))
                            .put("bear", color(settings.candleBear)),
                    )
                    .put("candleAppearance", candleAppearanceJson(settings.candleAppearance))
                    .put("drawings", drawingsJson(settings.chartDrawings, snapshot.symbol, snapshot.interval)),
            )
        }

        /**
         * Points the *shared* chart feed at an instrument. This is not a second
         * chart for the browser: the phone's MarketsScreen follows it, and every
         * client gets the candles over `/ws` as `chart.update`.
         */
        post("chart/open") {
            call.require(deps) ?: return@post
            val body = call.bodyObject()
            val wanted = body.text("symbol", Limits.NAME).ifBlank { body.text("pair", Limits.NAME) }
            val meta = TRACKED_PAIRS.firstOrNull { candidate ->
                candidate.symbol.equals(wanted, ignoreCase = true) || candidate.pair.equals(wanted, ignoreCase = true)
            }
            if (meta == null) {
                call.fail(
                    HttpStatusCode.BadRequest,
                    "Unknown instrument '$wanted' — GET /api/markets/pairs lists the ${TRACKED_PAIRS.size} tracked ones",
                )
                return@post
            }
            val requested = body.text("interval", 8).ifBlank { DEFAULT_CHART_INTERVAL }
            val interval = REMOTE_CHART_INTERVALS
                .firstOrNull { it.first.equals(requested, ignoreCase = true) }?.first
            if (interval == null) {
                call.fail(
                    HttpStatusCode.BadRequest,
                    "Unknown interval '$requested' — use ${REMOTE_CHART_INTERVALS.joinToString { it.first }}",
                )
                return@post
            }
            // Only claim the feed when nobody else is using it, so stopping the
            // server later cannot close a chart the phone itself opened.
            val wasIdle = deps.app.chartFeed.state.value.symbol.isBlank()
            deps.app.chartFeed.open(meta.symbol, interval,
                if (body.has("bars")) body.optInt("bars", 300).coerceIn(300, 5000) else null)
            if (wasIdle) deps.manager.sync.noteChartOpen(meta.symbol, interval)
            call.json(
                RemoteJson.chart(deps.app.chartFeed.state.value)
                    .put("opened", true)
                    .put("drawings", drawingsJson(deps.app.settings.settings.first().chartDrawings, meta.symbol, interval))
                    .put("note", "Candles stream over /ws as chart.update"),
            )
        }

        get("skins") {
            call.require(deps) ?: return@get
            val settings = deps.app.settings.settings.first()
            call.json(
                JSONObject()
                    .put("active", settings.chartSkin)
                    .put("skins", jsonArray(OpenChartSkin.all, ::skinJson))
                    // The active skin as it is painted right now (background applied).
                    .put("style", skinJson(OpenChartSkin.of(settings.chartSkin).withBackground(settings.chartBackground)))
                    .put("background", backgroundId(settings.chartBackground))
                    .put("backgroundColor", if (settings.chartBackground == 0L) "" else color(settings.chartBackground))
                    .put("backgrounds", jsonArray(CHART_BACKGROUNDS, ::backgroundJson)),
            )
        }

        /**
         * Chart background: a preset (`{"id":"navy"}`), any CSS colour
         * (`{"color":"#10243a"}`), or `{"id":"default"}` for the skin's own surface.
         * The grid, scale text and chips follow the colour's brightness.
         */
        put("background") {
            call.require(deps) ?: return@put
            val body = call.bodyObject()
            val id = body.text("id", Limits.NAME)
            val raw = body.text("color", 12)
            val preset = CHART_BACKGROUNDS.firstOrNull { it.id == id }
            val value: Long? = when {
                preset != null -> preset.color
                raw.isNotBlank() -> runCatching {
                    (android.graphics.Color.parseColor(raw).toLong() and 0xFFFFFFFFL) or 0xFF000000L
                }.getOrNull()
                else -> null
            }
            if (value == null) {
                call.fail(
                    HttpStatusCode.BadRequest,
                    "Pass a preset id (${CHART_BACKGROUNDS.joinToString { it.id }}) or a CSS colour like #10243a",
                )
                return@put
            }
            deps.app.settings.setChartBackground(value)
            val settings = deps.app.settings.settings.first()
            val style = OpenChartSkin.of(settings.chartSkin).withBackground(settings.chartBackground)
            call.ok(if (value == 0L) "Chart background reset" else "Chart background applied") {
                put("background", backgroundId(settings.chartBackground))
                put("style", skinJson(style))
            }
        }

        /** A skin carries its own candle pair, exactly like picking it on the phone. */
        put("skin") {
            call.require(deps) ?: return@put
            val body = call.bodyObject()
            val id = body.text("id", Limits.NAME).ifBlank { body.text("skin", Limits.NAME) }
            val skin = OpenChartSkin.all.firstOrNull { it.id == id }
            if (skin == null) {
                call.fail(
                    HttpStatusCode.BadRequest,
                    "Unknown skin '$id' — available: ${OpenChartSkin.all.joinToString { it.id }}",
                )
                return@put
            }
            deps.app.settings.setChartSkin(skin.id, skin.bull, skin.bear)
            val background = deps.app.settings.settings.first().chartBackground
            call.ok("Chart skin '${skin.label}' applied") {
                put("skin", skinJson(skin))
                put("style", skinJson(skin.withBackground(background)))
            }
        }

        get("candle-themes") {
            call.require(deps) ?: return@get
            val settings = deps.app.settings.settings.first()
            call.json(
                JSONObject()
                    .put("bull", color(settings.candleBull))
                    .put("bear", color(settings.candleBear))
                    .put("appearance", candleAppearanceJson(settings.candleAppearance))
                    .put(
                        "themes",
                        jsonArray(CANDLE_THEMES) { theme ->
                            JSONObject()
                                .put("id", theme.id)
                                .put("label", theme.label)
                                .put("bull", color(theme.bull))
                                .put("bear", color(theme.bear))
                                .put("borderUp", color(theme.borderUp))
                                .put("borderDown", color(theme.borderDown))
                                .put("wickUp", color(theme.wickUp))
                                .put("wickDown", color(theme.wickDown))
                                .put("appearance", candleAppearanceJson(theme.applyTo(settings.candleAppearance)))
                                .put("active", theme.matches(settings.candleAppearance))
                        },
                    ),
            )
        }

        /** Either a theme id or two literal colours (`#rgb`, `#rrggbb`, `#aarrggbb`). */
        put("candles") {
            call.require(deps) ?: return@put
            val body = call.bodyObject()
            val themeId = body.text("theme", Limits.NAME).ifBlank { body.text("id", Limits.NAME) }
            val theme = CANDLE_THEMES.firstOrNull { it.id == themeId }
            if (themeId.isNotBlank() && theme == null) {
                call.fail(
                    HttpStatusCode.BadRequest,
                    "Unknown candle theme '$themeId' — available: ${CANDLE_THEMES.joinToString { it.id }}",
                )
                return@put
            }
            deps.app.settings.updateCandleAppearance { old ->
                val base = if (theme != null) {
                    theme.applyTo(old)
                } else if (body.has("bull") || body.has("bear")) {
                    old.withColors(parseArgb(body.text("bull", 12), old.bodyUp),
                        parseArgb(body.text("bear", 12), old.bodyDown))
                } else old
                base.copy(
                    bodyUp = parseArgb(body.text("bodyUp", 12), base.bodyUp),
                    bodyDown = parseArgb(body.text("bodyDown", 12), base.bodyDown),
                    borderUp = parseArgb(body.text("borderUp", 12), base.borderUp),
                    borderDown = parseArgb(body.text("borderDown", 12), base.borderDown),
                    wickUp = parseArgb(body.text("wickUp", 12), base.wickUp),
                    wickDown = parseArgb(body.text("wickDown", 12), base.wickDown),
                    showBody = body.optBoolean("showBody", base.showBody),
                    showBorder = body.optBoolean("showBorder", base.showBorder),
                    showWick = body.optBoolean("showWick", base.showWick),
                    previousClose = body.optBoolean("previousClose", base.previousClose),
                    // Every write through this endpoint is a trader's choice — a
                    // preset id, a pair of colours or one swatch — so it stops being
                    // "automatic" even when the colours happen to equal the defaults.
                    custom = true,
                )
            }
            val saved = deps.app.settings.settings.first().candleAppearance
            call.ok("Candle colours updated") {
                put("bull", color(saved.bodyUp))
                put("bear", color(saved.bodyDown))
                put("appearance", candleAppearanceJson(saved))
                put("theme", theme?.id ?: "custom")
            }
        }

        get("hidden") {
            call.require(deps) ?: return@get
            val settings = deps.app.settings.settings.first()
            call.json(
                JSONObject()
                    .put("hidden", JSONArray(settings.hiddenPairs))
                    .put("pairs", JSONArray(TRACKED_PAIRS.map { it.pair })),
            )
        }

        /** `{"pairs":[…]}` replaces the list; `{"pair":"…","hidden":true}` toggles one. */
        put("hidden") {
            call.require(deps) ?: return@put
            val body = call.bodyObject()
            val settings = deps.app.settings.settings.first()
            val known = TRACKED_PAIRS.map { it.pair }
            val next = if (body.has("pairs")) {
                body.stringList("pairs", Limits.ITEMS, Limits.NAME).filter { it in known }
            } else {
                val pair = body.text("pair", Limits.NAME)
                if (pair !in known) {
                    call.fail(HttpStatusCode.BadRequest, "Unknown instrument '$pair'")
                    return@put
                }
                val hide = body.bool("hidden", true)
                if (hide) settings.hiddenPairs + pair else settings.hiddenPairs - pair
            }
            deps.app.settings.setHiddenPairs(next.distinct())
            call.ok("${next.size} instrument(s) hidden") { put("hidden", JSONArray(next.distinct())) }
        }

        get("drawings") {
            call.require(deps) ?: return@get
            val snapshot = deps.app.chartFeed.state.value
            val symbol = call.query("symbol")?.take(Limits.NAME) ?: snapshot.symbol
            val interval = call.query("interval")?.take(8) ?: snapshot.interval.ifBlank { DEFAULT_CHART_INTERVAL }
            if (symbol.isBlank()) {
                call.fail(HttpStatusCode.BadRequest, "No chart is open — pass ?symbol=OANDA:XAUUSD")
                return@get
            }
            val settings = deps.app.settings.settings.first()
            call.json(
                JSONObject()
                    .put("symbol", symbol)
                    .put("interval", interval)
                    .put("key", ChartDrawings.key(symbol, interval))
                    .put("drawings", drawingsJson(settings.chartDrawings, symbol, interval))
                    .put("tools", JSONArray(sharedDrawingTools.map { it.id })),
            )
        }

        /** Replaces the drawings of one instrument, leaving other keys alone. */
        put("drawings") {
            call.require(deps) ?: return@put
            val body = call.bodyObject()
            val snapshot = deps.app.chartFeed.state.value
            val symbol = body.text("symbol", Limits.NAME).ifBlank { snapshot.symbol }
            val interval = body.text("interval", 8)
                .ifBlank { snapshot.interval.ifBlank { DEFAULT_CHART_INTERVAL } }
            if (symbol.isBlank()) {
                call.fail(HttpStatusCode.BadRequest, "'symbol' is required while no chart is open")
                return@put
            }
            val array = body.optJSONArray("drawings") ?: JSONArray()
            if (array.length() > Limits.ITEMS) {
                call.fail(HttpStatusCode.BadRequest, "At most ${Limits.ITEMS} shared drawings are allowed per instrument")
                return@put
            }
            val drawings = mutableListOf<ChartDrawing>()
            for (index in 0 until minOf(array.length(), Limits.ITEMS)) {
                val item = array.optJSONObject(index) ?: continue
                val tool = DrawingTool.of(item.optString("tool"))
                if (tool !in sharedDrawingTools) continue
                val t1 = item.optLong("t1")
                val p1 = item.optDouble("p1")
                val t2 = if (item.isNull("t2")) t1 else item.optLong("t2")
                val p2 = if (item.isNull("p2")) p1 else item.optDouble("p2")
                if (t1 <= 0L || !p1.isFinite() || !p2.isFinite()) {
                    if (tool == DrawingTool.LONG || tool == DrawingTool.SHORT) {
                        call.fail(HttpStatusCode.BadRequest, "Position drawings require valid time and prices")
                        return@put
                    }
                    continue
                }
                val stopPrice = if (tool == DrawingTool.LONG || tool == DrawingTool.SHORT)
                    item.optDouble("stopPrice").takeIf { it.isFinite() } else null
                if ((tool == DrawingTool.LONG && (stopPrice == null || stopPrice >= p1 || p2 <= p1)) ||
                    (tool == DrawingTool.SHORT && (stopPrice == null || stopPrice <= p1 || p2 >= p1))) {
                    call.fail(HttpStatusCode.BadRequest, "Position drawings require valid entry, target and stop prices")
                    return@put
                }
                drawings += ChartDrawing(
                    id = item.optString("id").trim().ifBlank { UUID.randomUUID().toString() },
                    tool = tool,
                    t1 = t1,
                    p1 = p1,
                    t2 = t2,
                    p2 = p2,
                    note = item.optString("note").take(160),
                    notePosition = ChartDrawings.notePosition(item.optString("notePosition")),
                    noteStyle = ChartDrawings.noteStyle(item.optJSONObject("noteStyle")),
                    color = ChartDrawings.color(item.optString("color")),
                    width = ChartDrawings.width(item.optDouble("width")),
                    fillColor = ChartDrawings.color(item.optString("fillColor")),
                    fillOpacity = ChartDrawings.opacity(item.optDouble("fillOpacity")),
                    locked = item.optBoolean("locked", false),
                    groupId = item.optString("groupId").take(100),
                    stopPrice = stopPrice,
                    // Line style and channel width round-trip with the browser's
                    // own values: an array of on/off lengths, or its named form.
                    dash = item.optJSONArray("dash")?.let { array ->
                        ChartDrawings.dash((0 until array.length()).map { array.optDouble(it).toFloat() })
                    } ?: ChartDrawings.dashOf(item.optString("dash").takeIf { it.isNotBlank() }),
                    channelWidth = ChartDrawings.channelWidth(item.optDouble("channelWidth")),
                    midLine = if (tool == DrawingTool.RECT) ChartDrawings.midLine(item.optString("midLine")) else null,
                    targetColor = ChartDrawings.color(item.optString("targetColor")),
                    stopColor = ChartDrawings.color(item.optString("stopColor")),
                )
            }
            val key = ChartDrawings.key(symbol, interval)
            deps.app.settings.updateChartDrawings { all ->
                ChartDrawings.encode(all, key,
                    drawings + ChartDrawings.decode(all, key).filter { it.tool !in sharedDrawingTools })
            }
            val saved = deps.app.settings.settings.first().chartDrawings
            call.ok("${drawings.size} drawing(s) stored for $symbol · $interval") {
                put("key", key)
                put("drawings", drawingsJson(saved, symbol, interval))
            }
        }

        // ------------------------------------------------------------- also-capture timeframe feed

        /**
         * Recent bars for one instrument at one timeframe, for the web dashboard's
         * automatic "also capture" of journal timeframes — the web has no feed of its
         * own, so it asks the phone, the same short-lived one-shot feed the live chart
         * pattern uses elsewhere. Never touches the pane feeds.
         */
        get("candles") {
            call.require(deps) ?: return@get
            val requested = call.query("symbol").orEmpty()
            val meta = TRACKED_PAIRS.firstOrNull { it.symbol.equals(requested, true) || it.pair.equals(requested, true) }
                ?: run { call.fail(HttpStatusCode.BadRequest, "Unknown instrument '$requested'"); return@get }
            val interval = call.query("interval").orEmpty().ifBlank { DEFAULT_CHART_INTERVAL }
            if (!ChartTimeframe.isSupported(interval)) {
                call.fail(HttpStatusCode.BadRequest, "Unknown interval '$interval' — use ${ChartTimeframe.pairs.joinToString(" ") { it.first }}")
                return@get
            }
            val limit = call.query("limit")?.toIntOrNull()?.coerceIn(50, 1_000) ?: 300
            val timeframe = ChartTimeframe.of(interval) ?: run { call.fail(HttpStatusCode.BadRequest, "Unknown interval '$interval'"); return@get }
            val bars = withContext(Dispatchers.IO) { CandleSnapshotter.recent(deps.app, meta.symbol, timeframe, limit) }
            if (bars.isEmpty()) {
                call.fail(HttpStatusCode.ServiceUnavailable, "Could not load ${ChartTimeframe.label(interval)} bars for ${meta.pair} — check the network or the downloaded Dukascopy history")
                return@get
            }
            call.json(JSONObject()
                .put("symbol", meta.symbol)
                .put("pair", meta.pair)
                .put("interval", interval)
                .put("timeframe", ChartTimeframe.label(interval))
                .put("candles", jsonArray(bars, RemoteJson::candle)))
        }

        get("panes") {
            call.require(deps) ?: return@get
            call.json(panesJson(deps.app.webChartPanes))
        }

        /**
         * Chooses the arrangement. Growing it allocates extra chart feeds (one
         * socket each); shrinking closes them. Pane 0 is always the shared chart
         * the phone and `chart.update` already follow.
         */
        post("panes/layout") {
            call.require(deps) ?: return@post
            val requested = call.bodyObject().text("layout", 16)
            val layout = ChartPaneLayout.of(requested)
            deps.app.webChartPanes.setLayout(layout)
            call.ok("Layout: ${layout.label}") {
                put("layout", layout.id)
                put("label", layout.label)
                put("count", layout.count)
                put("rows", layout.rows)
                put("columns", layout.columns)
                put("layouts", panesJson(deps.app.webChartPanes).getJSONArray("layouts"))
                put("panes", panesJson(deps.app.webChartPanes).getJSONArray("panes"))
            }
        }

        /** Points one pane at an instrument; pane 0 keeps its own route. */
        post("panes/open") {
            call.require(deps) ?: return@post
            val body = call.bodyObject()
            val index = body.optInt("index", 0)
            val wanted = body.text("symbol", Limits.NAME).ifBlank { body.text("pair", Limits.NAME) }
            val interval = body.text("interval", 8).ifBlank { DEFAULT_CHART_INTERVAL }
            val meta = TRACKED_PAIRS.firstOrNull { it.symbol.equals(wanted, true) || it.pair.equals(wanted, true) }
            if (meta == null) {
                call.fail(HttpStatusCode.BadRequest, "Unknown instrument '$wanted'")
                return@post
            }
            if (!ChartTimeframe.isSupported(interval)) {
                call.fail(
                    HttpStatusCode.BadRequest,
                    "Unknown interval '$interval' — use ${ChartTimeframe.pairs.joinToString(" ") { it.first }}",
                )
                return@post
            }
            val bars = if (body.has("bars")) body.optInt("bars", 300).coerceIn(300, 5000) else null
            if (!deps.app.webChartPanes.open(index, meta.symbol, interval, bars)) {
                call.fail(HttpStatusCode.BadRequest, "Pane $index is not on screen — choose a layout first")
                return@post
            }
            call.ok("Pane $index → ${meta.pair} · ${ChartTimeframe.label(interval)}") {
                put("index", index)
                put("symbol", meta.symbol)
                put("interval", interval)
                put("chart", RemoteJson.chart(deps.app.webChartPanes.feed(index)?.state?.value ?: ChartSnapshot()))
            }
        }
    }
}

/** Layout plus the panes it shows; pane 0 is the shared chart feed. */
private fun panesJson(panes: ChartPanes): JSONObject {
    val layout = panes.layout.value
    val array = JSONArray()
    panes.feeds.take(layout.count).forEachIndexed { index, feed ->
        array.put(RemoteJson.chart(feed.state.value).put("index", index))
    }
    // The menu the dashboard draws comes from here, so a new arrangement never
    // has to be taught to the browser twice.
    val layouts = JSONArray()
    ChartPaneLayout.all.forEach { option ->
        layouts.put(
            JSONObject()
                .put("id", option.id)
                .put("label", option.label)
                .put("count", option.count)
                .put("rows", option.rows)
                .put("columns", option.columns)
                .put("active", option == layout),
        )
    }
    return JSONObject()
        .put("layout", layout.id)
        .put("label", layout.label)
        .put("count", layout.count)
        .put("rows", layout.rows)
        .put("columns", layout.columns)
        .put("layouts", layouts)
        .put("panes", array)
}

private fun intervalsJson(active: String): JSONArray {
    val array = JSONArray()
    REMOTE_CHART_INTERVALS.forEach { entry ->
        array.put(
            JSONObject()
                .put("value", entry.first)
                .put("label", entry.second)
                .put("active", entry.first == active)
                // The browser's countdown uses the same nominal bar length as the phone.
                .put("barMs", ChartTimeframe.barMillis(entry.first)),
        )
    }
    return array
}

private fun backgroundId(value: Long): String =
    CHART_BACKGROUNDS.firstOrNull { it.color == value }?.id ?: "custom"

private fun backgroundJson(background: ChartBackground): JSONObject = JSONObject()
    .put("id", background.id)
    .put("label", background.label)
    .put("color", if (background.color == 0L) "" else color(background.color))

private fun skinJson(skin: ChartSkinColors): JSONObject = JSONObject()
    .put("id", skin.id)
    .put("label", skin.label)
    .put("background", argbHex(skin.background))
    .put("grid", argbHex(skin.grid))
    .put("axisText", argbHex(skin.axisText))
    .put("crosshair", argbHex(skin.crosshair))
    .put("crosshairChip", argbHex(skin.crosshairChip))
    .put("chipText", argbHex(skin.chipText))
    .put("legendTitle", argbHex(skin.legendTitle))
    .put("legendLabel", argbHex(skin.legendLabel))
    .put("watermark", argbHex(skin.watermark))
    .put("accent", argbHex(skin.accent))
    .put("onAccent", argbHex(skin.onAccent))
    .put("bull", color(skin.bull))
    .put("bear", color(skin.bear))

/** CSS uses #rrggbbaa, unlike Android ARGB. Preserve alpha for grid colours. */
private fun argbHex(value: Color): String =
    java.lang.String.format(Locale.US, "#%08x",
        ((value.toArgb().toLong() and 0xFFFFFFL) shl 8) or
            ((value.toArgb().toLong() ushr 24) and 0xFFL))

/**
 * Parses a CSS colour the way the phone's colour picker does. Anything that does
 * not parse falls back to the stored value instead of failing the request.
 */
private fun parseArgb(raw: String, fallback: Long): Long {
    val text = raw.trim()
    if (text.isBlank()) return fallback
    return runCatching { android.graphics.Color.parseColor(text).toLong() and 0xFFFFFFFFL }
        .getOrDefault(fallback)
}

private val sharedDrawingTools = setOf(DrawingTool.TREND, DrawingTool.HLINE, DrawingTool.VLINE, DrawingTool.RECT, DrawingTool.LONG, DrawingTool.SHORT)

private fun drawingsJson(all: String, symbol: String, interval: String): JSONArray =
    jsonArray(ChartDrawings.decode(all, ChartDrawings.key(symbol, interval)).filter { it.tool in sharedDrawingTools }) { drawing ->
        JSONObject()
            .put("id", drawing.id)
            .put("tool", drawing.tool.id)
            .put("label", drawing.tool.label)
            .put("t1", drawing.t1)
            .num("p1", drawing.p1)
            .put("t2", drawing.t2)
            .num("p2", drawing.p2)
            .put("note", drawing.note)
            .put("notePosition", ChartDrawings.notePosition(drawing.notePosition))
            .put("noteStyle", drawing.noteStyle?.json())
            .put("color", drawing.color)
            .put("width", drawing.width?.toString()?.toDouble())
            .put("fillColor", drawing.fillColor)
            .put("fillOpacity", drawing.fillOpacity?.toString()?.toDouble())
            .put("locked", drawing.locked)
            .put("groupId", drawing.groupId)
            .put("stopPrice", drawing.stopPrice)
            .put("dash", if (drawing.dash.isEmpty()) JSONObject.NULL else JSONArray(drawing.dash))
            .put("channelWidth", drawing.channelWidth?.toString()?.toDouble())
            .put("midLine", drawing.midLine)
            .put("targetColor", drawing.targetColor)
            .put("stopColor", drawing.stopColor)
    }

// ======================================================================== alerts

private fun Route.alertsRoutes(deps: ServerDeps) {
    route("/api/alerts") {

        get {
            call.require(deps) ?: return@get
            val alerts = deps.app.db.alertDao().allOnce()
            val quotes = deps.app.tradingViewFeed.quotes.value
            call.json(
                JSONObject()
                    .put("count", alerts.size)
                    .put("enabled", alerts.count { it.enabled == 1 })
                    .put("channels", JSONArray(AlertFactory.CHANNELS))
                    .put("pairs", JSONArray(TRACKED_PAIRS.map { it.pair }))
                    .put(
                        "alerts",
                        jsonArray(alerts) { alert ->
                            RemoteJson.alert(alert).num("livePrice", quotes[alert.symbol]?.price)
                        },
                    ),
            )
        }

        /** Creation goes through [AlertFactory] — the same validation the form runs. */
        post {
            call.require(deps) ?: return@post
            val body = call.bodyObject()
            val pair = body.text("pair", Limits.NAME)
            // A time alert carries a moment, not a price: it is the same list and
            // the same delivery, but the engine fires it from the clock.
            if (body.text("kind", 16) == AlertEntity.KIND_TIME) {
                val pairMeta = TRACKED_PAIRS.firstOrNull { it.pair == pair }
                if (pairMeta == null) {
                    call.fail(HttpStatusCode.BadRequest, "Unknown pair: $pair")
                    return@post
                }
                val triggerTime = when (val raw = body.opt("triggerTime")) {
                    is Number -> raw.toLong()
                    is String -> raw.trim().toLongOrNull() ?: 0L
                    else -> 0L
                }
                AlertFactory.createTime(
                    deps.app,
                    pair,
                    triggerTime,
                    body.text("note", Limits.NOTE),
                    body.text("channel", Limits.NAME),
                    body.text("id", 64).ifBlank { null },
                ).fold(
                    onSuccess = { alert ->
                        syncMonitor(deps.app)
                        call.json(RemoteJson.alert(alert).put("saved", true))
                    },
                    onFailure = { error ->
                        call.fail(HttpStatusCode.BadRequest, error.message?.take(300) ?: "Alert rejected")
                    },
                )
                return@post
            }
            val target = body.text("target", 40).ifBlank { body.text("targetInput", 40) }
            if (pair.isBlank() || target.isBlank()) {
                call.fail(HttpStatusCode.BadRequest, "Both 'pair' and 'target' are required")
                return@post
            }
            AlertFactory.create(
                deps.app,
                pair,
                target,
                body.text("note", Limits.NOTE),
                body.text("channel", Limits.NAME),
                body.text("id", 64).ifBlank { null },
                body.optJSONObject("confirmationConfig")?.let { StructureCodec.config(it.toString()) },
                if (body.has("confirmationMode")) body.text("confirmationMode", 32) else null,
                triggerDirection = if (body.has("direction")) body.text("direction", 12) else null,
            ).fold(
                onSuccess = { alert ->
                    syncMonitor(deps.app)
                    call.json(RemoteJson.alert(alert).put("saved", true))
                },
                onFailure = { error ->
                    call.fail(HttpStatusCode.BadRequest, error.message?.take(300) ?: "Alert rejected")
                },
            )
        }

        put("{id}") {
            call.require(deps) ?: return@put
            val id = call.parameters["id"].orEmpty()
            val existing = deps.app.db.alertDao().allOnce().firstOrNull { it.id == id }
            if (existing == null) {
                call.fail(HttpStatusCode.NotFound, "No alert with id '$id'")
                return@put
            }
            val body = call.bodyObject()
            // A pause toggle must not recreate the alert or erase its checkpoint.
            if (body.length() == 1 && body.has("enabled")) {
                val enabled = body.bool("enabled", true)
                val dao = deps.app.db.alertDao()
                if (dao.setEnabled(id, if (enabled) 1 else 0) == 0) {
                    call.fail(HttpStatusCode.NotFound, "Alert is no longer active")
                    return@put
                }
                val stored = dao.byId(id)
                if (stored == null) {
                    call.fail(HttpStatusCode.NotFound, "Alert is no longer active")
                    return@put
                }
                syncMonitor(deps.app)
                call.json(RemoteJson.alert(stored).put("saved", true))
                return@put
            }
            val result = AlertFactory.create(
                deps.app,
                body.text("pair", Limits.NAME).ifBlank { existing.pair },
                body.text("target", 40)
                    .ifBlank { body.text("targetInput", 40).ifBlank { existing.targetInputValue } },
                if (body.has("note")) body.text("note", Limits.NOTE) else existing.note,
                if (body.has("channel")) body.text("channel", Limits.NAME) else existing.channel,
                editingId = id,
                confirmationConfig = body.optJSONObject("confirmationConfig")?.let { StructureCodec.config(it.toString()) },
                confirmationMode = if (body.has("confirmationMode")) body.text("confirmationMode", 32) else null,
            )
            val updated = result.getOrElse { error ->
                call.fail(HttpStatusCode.BadRequest, error.message?.take(300) ?: "Alert rejected")
                return@put
            }
            // Arm/disarm is a flag the factory does not own, so it goes straight
            // to the DAO — and the foreground monitor is re-synced either way.
            val stored = if (body.has("enabled")) {
                updated.copy(enabled = if (body.bool("enabled", true)) 1 else 0)
                    .also { deps.app.db.alertDao().upsert(it) }
            } else updated
            syncMonitor(deps.app)
            call.json(RemoteJson.alert(stored).put("saved", true))
        }

        delete("{id}") {
            call.require(deps) ?: return@delete
            val id = call.parameters["id"].orEmpty()
            val dao = deps.app.db.alertDao()
            if (dao.allOnce().none { it.id == id }) {
                call.fail(HttpStatusCode.NotFound, "No alert with id '$id'")
                return@delete
            }
            dao.delete(id)
            syncMonitor(deps.app)
            call.ok("Alert deleted")
        }

        delete {
            call.require(deps) ?: return@delete
            val count = deps.app.db.alertDao().allOnce().size
            deps.app.db.alertDao().clear()
            syncMonitor(deps.app)
            call.ok("$count alert(s) deleted")
        }

        get("channels") {
            call.require(deps) ?: return@get
            val settings = deps.app.settings.settings.first()
            call.json(
                JSONObject().put(
                    "channels",
                    jsonArray(AlertFactory.CHANNELS) { channel ->
                        val configured = when (channel) {
                            "Telegram" -> settings.telegramBotToken.isNotBlank() && settings.telegramChatId.isNotBlank()
                            "Bale" -> settings.baleBotToken.isNotBlank() && settings.baleChatId.isNotBlank()
                            else -> true
                        }
                        JSONObject()
                            .put("id", channel)
                            .put("label", channel)
                            .put("configured", configured)
                    },
                ),
            )
        }

        /** Pulls one REST snapshot and evaluates every armed alert against it. */
        post("check") {
            call.require(deps) ?: return@post
            val fired = runCatching { deps.app.alertEngine.evaluateSnapshot() }
                .getOrElse { error ->
                    Log.w(TAG, "remote alert check failed", error)
                    call.fail(
                        HttpStatusCode.BadGateway,
                        "Evaluation failed: ${error.message?.take(200) ?: error::class.java.simpleName}",
                    )
                    return@post
                }
            val recent = deps.app.db.triggeredDao().allOnce().take(20)
            call.ok(if (fired == 0) "Targets checked; conditional alerts await closed 1m candles" else "$fired alert(s) fired") {
                put("fired", fired)
                put("triggered", jsonArray(recent, RemoteJson::triggered))
            }
        }

        post("test-sound") {
            call.require(deps) ?: return@post
            val pair = call.bodyObject().text("pair", Limits.NAME).ifBlank { "Gold / USD" }
            runCatching { deps.app.alertEngine.testSound(pair) }
                .onFailure { error ->
                    call.fail(
                        HttpStatusCode.InternalServerError,
                        "Alarm could not play: ${error.message?.take(200) ?: error::class.java.simpleName}",
                    )
                    return@post
                }
            call.ok("Alarm played on the phone") { put("pair", pair) }
        }

        get("engine") {
            call.require(deps) ?: return@get
            val alerts = deps.app.db.alertDao().allOnce()
            call.json(
                JSONObject()
                    .put("total", alerts.size)
                    .put("enabled", alerts.count { it.enabled == 1 })
                    .put("feed", deps.app.tradingViewFeed.status.value)
                    .put("quotes", deps.app.tradingViewFeed.quotes.value.size)
                    .put("triggeredCount", deps.app.db.triggeredDao().count())
                    .put("timeAlerts", alerts.count { it.isTimeAlert && it.enabled == 1 })
                    .put("nextTimeAlert", runCatching { deps.app.db.alertDao().nextTimeAlert(System.currentTimeMillis())?.triggerTime }.getOrNull())
                    .put("channels", JSONArray(AlertFactory.CHANNELS)),
            )
        }

        get("triggered") {
            call.require(deps) ?: return@get
            val limit = call.query("limit")?.toIntOrNull()?.coerceIn(1, 200) ?: 100
            val events = deps.app.db.triggeredDao().allOnce().take(limit)
            call.json(
                JSONObject()
                    .put("count", events.size)
                    .put("events", jsonArray(events, RemoteJson::triggered)),
            )
        }

        delete("triggered") {
            call.require(deps) ?: return@delete
            val count = deps.app.db.triggeredDao().count()
            deps.app.db.triggeredDao().clear()
            call.ok("$count triggered event(s) cleared")
        }

        /** The chart image the engine rendered at the crossing, served as JPEG. */
        get("triggered/{id}/chart.jpg") {
            call.require(deps) ?: return@get
            val id = call.parameters["id"].orEmpty()
            val event = deps.app.db.triggeredDao().allOnce().firstOrNull { it.id == id }
            if (event == null) {
                call.fail(HttpStatusCode.NotFound, "No triggered event with id '$id'")
                return@get
            }
            val path = event.chartImagePath
            if (path.isNullOrBlank()) {
                call.fail(HttpStatusCode.NotFound, "That crossing has no chart image")
                return@get
            }
            val bytes = runCatching { File(path).takeIf { it.isFile }?.readBytes() }.getOrNull()
            if (bytes == null) {
                call.fail(HttpStatusCode.NotFound, "Chart image is no longer on the device")
                return@get
            }
            call.respondBytes(bytes, ContentType.Image.JPEG)
        }
    }
}

/**
 * Arms or disarms the foreground monitor after the alert set changed, exactly
 * like the phone does. A refusal here (battery saver, missing permission) must
 * not fail the request: the alerts are stored, and `AlertEngine` also evaluates
 * them in-process.
 */
private suspend fun syncMonitor(app: PriceAlertApp) {
    runCatching { TradingViewStreamService.sync(app) }
        .onFailure { Log.w(TAG, "foreground monitor sync failed", it) }
}

// ======================================================================= journal

private fun Route.journalRoutes(deps: ServerDeps) {
    route("/api/journal") {

        get("trades") {
            call.require(deps) ?: return@get
            val trades = deps.app.journal.tradesOnce()
            val pair = call.query("pair")
            val journal = call.query("journal")?.trim()
            val result = trades.filter { trade ->
                (pair.isNullOrBlank() || trade.pair == pair) &&
                    (journal.isNullOrBlank() || journal == "all" || trade.journal == journal)
            }
            call.json(
                JSONObject()
                    .put("count", result.size)
                    .put("pairs", JSONArray(JOURNAL_PAIRS))
                    .put("trades", jsonArray(result, RemoteJson::trade)),
            )
        }

        post("trades") {
            call.require(deps) ?: return@post
            val body = call.bodyObject()
            val trade = runCatching { tradeFromBody(deps.app, body, null) }
                .getOrElse { error ->
                    call.fail(HttpStatusCode.BadRequest, error.message?.take(300) ?: "Trade rejected")
                    return@post
                }
            call.json(RemoteJson.trade(deps.app.journal.saveTrade(trade)).put("saved", true))
        }

        get("trades/{id}") {
            call.require(deps) ?: return@get
            val trade = call.tradeOr404(deps) ?: return@get
            call.json(RemoteJson.trade(trade))
        }

        put("trades/{id}") {
            call.require(deps) ?: return@put
            val trade = call.tradeOr404(deps) ?: return@put
            val updated = runCatching { tradeFromBody(deps.app, call.bodyObject(), trade) }
                .getOrElse { error ->
                    call.fail(HttpStatusCode.BadRequest, error.message?.take(300) ?: "Trade rejected")
                    return@put
                }
            call.json(RemoteJson.trade(deps.app.journal.saveTrade(updated)).put("saved", true))
        }

        delete("trades/{id}") {
            call.require(deps) ?: return@delete
            val id = call.parameters["id"]?.toLongOrNull()
            if (id == null) {
                call.fail(HttpStatusCode.BadRequest, "Trade id must be a number")
                return@delete
            }
            if (!deps.app.journal.deleteTradeById(id)) {
                call.fail(HttpStatusCode.NotFound, "No trade with id $id")
                return@delete
            }
            call.ok("Trade deleted")
        }

        post("trades/{id}/duplicate") {
            call.require(deps) ?: return@post
            val trade = call.tradeOr404(deps) ?: return@post
            call.json(RemoteJson.trade(deps.app.journal.duplicateTrade(trade)).put("duplicated", true))
        }

        delete("trades") {
            call.require(deps) ?: return@delete
            val count = deps.app.journal.tradesOnce().size
            deps.app.journal.clearAll()
            call.ok("$count trade(s) deleted")
        }

        /** The picker the trade form offers, plus the strategies behind it. */
        get("pairs") {
            call.require(deps) ?: return@get
            call.json(
                JSONObject()
                    .put("pairs", JSONArray(JOURNAL_PAIRS))
                    .put("strategies", JSONArray(deps.app.journal.strategiesOnce().map { it.name })),
            )
        }

        /** Every journal — built-ins first — the picker source for the form. */
        get("folders") {
            call.require(deps) ?: return@get
            val folders = deps.app.journal.foldersOnce()
            call.json(
                JSONObject()
                    .put("count", folders.size)
                    .put("folders", jsonArray(folders, RemoteJson::journalFolder)),
            )
        }

        /** A bare `{"name":…}` adds a custom journal. */
        post("folders") {
            call.require(deps) ?: return@post
            val body = call.bodyObject()
            val name = body.text("name", Limits.NAME)
            if (name.isBlank()) {
                call.fail(HttpStatusCode.BadRequest, "'name' is required")
                return@post
            }
            val created = deps.app.journal.createFolder(name)
            if (created == null) {
                call.fail(HttpStatusCode.Conflict, "Could not create that journal")
                return@post
            }
            call.json(RemoteJson.journalFolder(created).put("saved", true))
        }

        /** Built-ins stay put; a custom journal is removed and its trades move to Live. */
        delete("folders/{id}") {
            call.require(deps) ?: return@delete
            val id = call.parameters["id"].orEmpty()
            val target = deps.app.journal.foldersOnce().firstOrNull { it.id == id }
            if (target == null) {
                call.fail(HttpStatusCode.NotFound, "No journal with id '$id'")
                return@delete
            }
            if (target.builtin == 1) {
                call.fail(HttpStatusCode.BadRequest, "Built-in journals cannot be deleted")
                return@delete
            }
            val moved = deps.app.journal.tradesOnce().count { it.journal == id }
            deps.app.journal.deleteFolder(id)
            call.ok("Journal '${target.name}' deleted — $moved trade(s) moved to Live")
        }

        /**
         * An image link the browser cannot read for itself, fetched by the phone.
         *
         * A journal chart can be a link rather than an upload. Drawing a cross-origin
         * `<img>` taints the card's canvas, and a tainted canvas cannot be exported —
         * which is why Save PNG refused with "This external image cannot be exported".
         * The phone already knows how to fetch these links (a 20 MB cap, a Referer for
         * TradingView, `og:image` fallbacks, a disk cache), so the browser asks it for
         * the bytes instead and stays on its own origin. The answer is always a PNG
         * re-encode: the browser never sees the third-party bytes, and its canvas is
         * never tainted.
         */
        get("image") {
            call.require(deps) ?: return@get
            val source = call.query("url").orEmpty().trim()
            if (!source.startsWith("http://", true) && !source.startsWith("https://", true)) {
                call.fail(HttpStatusCode.BadRequest, "Only an http(s) image link can be relayed")
                return@get
            }
            // The decode reads the network and the disk cache; keep it off the event loop.
            val bitmap = withContext(Dispatchers.IO) {
                decodeJournalImage(
                    source,
                    File(deps.app.cacheDir, "journal_remote_images"),
                    RELAYED_IMAGE_PIXELS,
                )
            }
            if (bitmap == null) {
                call.fail(HttpStatusCode.NotFound, "The phone could not read that image")
                return@get
            }
            val bytes = ByteArrayOutputStream().use { output ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, output)
                bitmap.recycle()
                output.toByteArray()
            }
            if (bytes.isEmpty()) {
                call.fail(HttpStatusCode.BadGateway, "That image could not be encoded")
                return@get
            }
            call.respondBytes(bytes, ContentType.Image.PNG)
        }

        get("images/{name}") {
            call.require(deps) ?: return@get
            val bytes = journalImageBytes(deps, call.parameters["name"].orEmpty())
            if (bytes == null) {
                call.fail(HttpStatusCode.NotFound, "No such journal image")
                return@get
            }
            val type = if (call.parameters["name"].orEmpty().endsWith(".png", true)) ContentType.Image.PNG else ContentType.Image.JPEG
            call.respondBytes(bytes, type)
        }

        get("strategies") {
            call.require(deps) ?: return@get
            val strategies = deps.app.journal.strategiesOnce()
            call.json(
                JSONObject()
                    .put("count", strategies.size)
                    .put("strategies", jsonArray(strategies, RemoteJson::strategy)),
            )
        }

        /** A bare `{"name":…}` adds a strategy; rules fields save the full row. */
        post("strategies") {
            call.require(deps) ?: return@post
            val body = call.bodyObject()
            val name = body.text("name", Limits.NAME)
            if (name.isBlank()) {
                call.fail(HttpStatusCode.BadRequest, "'name' is required")
                return@post
            }
            val detailed = body.has("description") || body.has("entryRules") || body.has("exitRules")
            val stored = if (!detailed) {
                deps.app.journal.addStrategy(name)
                deps.app.journal.strategiesOnce().firstOrNull { it.name == name }
            } else {
                val existing = deps.app.journal.strategiesOnce()
                    .firstOrNull { it.id == body.text("id", 64) || it.name == name }
                val entity = JournalStrategyEntity(
                    id = existing?.id ?: body.text("id", 64).ifBlank { "web-strategy-${UUID.randomUUID()}" },
                    name = name,
                    description = body.text("description", Limits.NOTE),
                    entryRules = body.text("entryRules", Limits.TEXT),
                    exitRules = body.text("exitRules", Limits.TEXT),
                    createdAt = existing?.createdAt ?: System.currentTimeMillis(),
                )
                deps.app.journal.saveStrategy(entity)
                entity
            }
            if (stored == null) {
                call.fail(HttpStatusCode.Conflict, "A strategy named '$name' already exists")
                return@post
            }
            call.json(RemoteJson.strategy(stored).put("saved", true))
        }

        delete("strategies/{name}") {
            call.require(deps) ?: return@delete
            val name = call.parameters["name"].orEmpty()
            if (name.isBlank()) {
                call.fail(HttpStatusCode.BadRequest, "Strategy name is required")
                return@delete
            }
            val known = deps.app.journal.strategiesOnce().any { it.name == name }
            if (!known) {
                call.fail(HttpStatusCode.NotFound, "No strategy named '$name'")
                return@delete
            }
            deps.app.journal.deleteStrategy(name)
            call.ok("Strategy '$name' deleted") {
                put("note", "Trades keep the strategy name they were filed under")
            }
        }

        /**
         * The Analyze numbers, computed by the same `analyzeJournal` the app uses.
         *
         * `days` is the only filter that is not a field on a trade: 7, 30 and 90 ask
         * for that many calendar days up to today, and anything else means all time.
         */
        get("stats") {
            call.require(deps) ?: return@get
            // Default scope matches the phone's Analyze page: Live. `all` (or an
            // empty value) covers every journal; an id the phone does not know is
            // a 400, not an empty report.
            val rawJournal = call.query("journal")?.trim()
            val effectiveJournal: String? = when {
                rawJournal == null -> "live"
                rawJournal.isBlank() || rawJournal.equals("all", ignoreCase = true) -> null
                else -> rawJournal
            }
            if (effectiveJournal != null &&
                deps.app.journal.foldersOnce().none { it.id == effectiveJournal }
            ) {
                call.fail(HttpStatusCode.BadRequest, "Unknown journal '$effectiveJournal' (use live, backtest, all or a journal id)")
                return@get
            }
            val pair = call.query("pair").orEmpty()
            val outcome = call.query("outcome").orEmpty()
            val strategy = call.query("strategy").orEmpty()
            val search = call.query("search").orEmpty()
            val direction = call.query("direction").orEmpty()
            val from = call.query("from").orEmpty()
            val to = call.query("to").orEmpty()
            val days = call.query("days").orEmpty().trim().toIntOrNull()?.takeIf { it > 0 }
            val since = days?.let { span ->
                // A date range, not a time range: the trade's own journal date is the
                // only date it has, so today counts as day one.
                val calendar = java.util.Calendar.getInstance()
                calendar.add(java.util.Calendar.DAY_OF_YEAR, -(span - 1))
                java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(calendar.time)
            }
            val trades = deps.app.journal.tradesOnce().filter { trade ->
                (effectiveJournal == null || trade.journal == effectiveJournal) &&
                    (pair.isBlank() || trade.pair == pair) &&
                    (outcome.isBlank() || journalOutcome(trade) == outcome) &&
                    (strategy.isBlank() || strategy in journalStrategies(trade)) &&
                    (since == null || journalTradeDate(trade) >= since) &&
                    (direction.isBlank() || trade.direction.equals(direction, ignoreCase = true)) &&
                    (from.isBlank() || journalTradeDate(trade) >= from) &&
                    (to.isBlank() || journalTradeDate(trade) <= to) &&
                    journalMatchesSearch(trade, search)
            }
            call.json(
                RemoteJson.stats(analyzeJournal(trades))
                    .put("totalTrades", trades.size)
                    // Day sheets use this exact selection rather than guessing the
                    // phone's timezone, search grammar or calendar-day cutoff.
                    .put("tradeIds", JSONArray(trades.map { it.id }))
                    .put("days", days ?: JSONObject.NULL)
                    .put("journal", effectiveJournal ?: "all")
            )
        }

        get("export") {
            call.require(deps) ?: return@get
            // Export scope: one journal, or every folder ("all", the default). Same
            // shape as the stats scope; unknown ids are refused, not silently
            // turned into an empty backup.
            val rawJournal = call.query("journal")?.trim()
            val scope = when {
                rawJournal == null || rawJournal.isBlank() || rawJournal.equals("all", ignoreCase = true) -> "all"
                deps.app.journal.foldersOnce().any { it.id == rawJournal } -> rawJournal
                else -> {
                    call.fail(HttpStatusCode.BadRequest, "Unknown journal '$rawJournal' (use live, backtest, all or a journal id)")
                    return@get
                }
            }
            val backup = runCatching { deps.app.journal.exportJson(scope) }
                .getOrElse { error ->
                    call.fail(
                        HttpStatusCode.InternalServerError,
                        "Export failed: ${error.message?.take(200) ?: error::class.java.simpleName}",
                    )
                    return@get
                }
            call.respondText(backup, ContentType.Application.Json)
        }

        /**
         * Accepts the exact shape `export` produced — a `{"trades":[…],
         * "strategies":[…], "journals":[…]}` object (journals are recreated when
         * missing), a bare array, or `{"backup":"…"}` wrapping either. Images ride
         * along as data URLs and are written by the repository.
         */
        post("import") {
            call.require(deps) ?: return@post
            val raw = runCatching { call.receiveText() }.getOrDefault("")
            if (raw.isBlank()) {
                call.fail(HttpStatusCode.BadRequest, "Empty body — send the exported JSON")
                return@post
            }
            if (raw.length > Limits.BACKUP) {
                call.fail(HttpStatusCode.PayloadTooLarge, "Backup is larger than ${Limits.BACKUP / 1_000_000} MB")
                return@post
            }
            val text = runCatching { JSONObject(raw) }.getOrNull()
                ?.let { root -> if (root.has("backup")) root.optString("backup") else raw }
                ?: raw
            val result = runCatching { deps.app.journal.importJson(text) }
                .getOrElse { error ->
                    call.fail(HttpStatusCode.BadRequest, error.message?.take(300) ?: "Backup rejected")
                    return@post
                }
            call.ok("Imported ${result.added} trade(s)") {
                put("added", result.added)
                put("skipped", result.skipped)
                put("strategiesAdded", result.strategiesAdded)
            }
        }
    }
}

/** Resolves `/api/journal/trades/{id}` or answers 400/404 and returns null. */
private suspend fun ApplicationCall.tradeOr404(deps: ServerDeps): TradeEntity? {
    val id = parameters["id"]?.toLongOrNull()
    if (id == null) {
        fail(HttpStatusCode.BadRequest, "Trade id must be a number")
        return null
    }
    val trade = deps.app.journal.tradeById(id)
    if (trade == null) {
        fail(HttpStatusCode.NotFound, "No trade with id $id")
        return null
    }
    return trade
}

/** Reads one file from the journal image folder, refusing anything outside it. */
private fun journalImageBytes(deps: ServerDeps, name: String): ByteArray? {
    if (!SAFE_FILE_NAME.matches(name)) return null
    val dir = deps.app.journal.imageDir()
    val root = runCatching { dir.canonicalFile }.getOrNull() ?: return null
    val file = runCatching { File(dir, name).canonicalFile }.getOrNull() ?: return null
    if (!file.path.startsWith(root.path + File.separator)) return null
    if (!file.isFile) return null
    return runCatching { file.readBytes() }.getOrNull()
}

private val SAFE_FILE_NAME = Regex("^[A-Za-z0-9._-]+$")

/** A relayed card image is re-encoded at this long edge: sharp on a 1200px card, never huge. */
private const val RELAYED_IMAGE_PIXELS = 2400

/** Position boxes one journal entry may carry; past this the chart is not a plan, it is noise. */
private const val MAX_POSITION_BOXES = 24

/**
 * Request body -> [TradeEntity], mirroring the phone's trade sheet field by field:
 * `Long`/`Short`/`Analysis`, outcomes, up to six image slots, `journalDate` as
 * `yyyy-MM-dd`. Keys that are absent keep the stored value, so a partial `PUT`
 * never blanks a field the browser did not send.
 */
private suspend fun tradeFromBody(app: PriceAlertApp, body: JSONObject, initial: TradeEntity?): TradeEntity {

    fun field(key: String, current: String, max: Int): String =
        if (body.has(key) && !body.isNull(key)) body.text(key, max) else current

    val pair = field("pair", initial?.pair ?: JOURNAL_PAIRS.first(), Limits.NAME)
    // Captures with no position have direction Analysis, not Long. A partial
    // edit must also retain an existing legacy direction rather than rewrite it.
    val direction = journalDirection(
        if (body.has("direction") && !body.isNull("direction")) body.text("direction", 8) else null,
        initial?.direction,
    )
    // `OPEN` / `ANALYSIS` are real states, not breakevens: a position tool that is
    // still on the chart and a snapshot with no position at all. Collapsing them to
    // `BE` here is what made every idea sent from the chart read as a breakeven
    // trade in the calendar and the win/loss split.
    val result = when (field("result", initial?.result ?: "OPEN", 12).uppercase(Locale.ROOT)) {
        "WIN", "W", "PROFIT" -> "WIN"
        "LOSS", "L", "LOSE" -> "LOSS"
        "BE", "BREAKEVEN", "BREAK EVEN", "EVEN" -> "BE"
        "ANALYSIS", "IDEA", "PLAN" -> "ANALYSIS"
        "OPEN", "RUNNING", "ACTIVE" -> "OPEN"
        // Anything else is an unfinished entry, never a fabricated breakeven.
        else -> "OPEN"
    }
    val strategies = when {
        body.has("strategies") -> body.stringList("strategies", Limits.ITEMS, Limits.NAME)
        body.has("strategy") -> body.text("strategy", Limits.TEXT)
            .split(',').map { it.trim() }.filter { it.isNotBlank() }
        initial != null -> journalStrategies(initial)
        else -> emptyList()
    }

    val images = mutableListOf<JournalImageRef?>()
    if (body.has("images")) {
        val array = body.optJSONArray("images") ?: JSONArray()
        for (index in 0 until minOf(array.length(), 6)) {
            val item = array.optJSONObject(index) ?: continue
            val rawSrc = item.optString("src").ifBlank { item.optString("url") }.trim()
            if (rawSrc.isBlank()) continue
            // Each of the native form's three slots can contain a file upload.
            // Use the same repository encoder as the phone picker; never persist base64 in Room.
            val src = if (rawSrc.startsWith("data:image/")) {
                require(rawSrc.length <= Limits.IMAGE) { "Image exceeds the upload limit" }
                withContext(Dispatchers.IO) { app.journal.storeImageDataUrl(rawSrc) }
                    ?: throw IllegalArgumentException("Image is not a decodable image")
            } else rawSrc.take(Limits.TEXT)
            val slot = if (item.isNull("slot")) null else item.optInt("slot", -1).takeIf { it >= 0 }
            images += JournalImageRef(src, item.optString("caption").trim().take(120), slot)
        }
    } else if (initial != null) {
        images += journalImages(initial)
    }

    // An uploaded picture is bounded and losslessly encoded by the repository — the
    // same writer the phone's picker uses — so the folder and the cleanup rule
    // stay identical no matter which interface saved the trade.
    val uploaded = body.rawText("imageDataUrl", Limits.IMAGE)
    if (uploaded.isNotBlank()) {
        val stored = withContext(Dispatchers.IO) { app.journal.storeImageDataUrl(uploaded) }
            ?: throw IllegalArgumentException("imageDataUrl is not a decodable image")
        if (images.none { it?.src == stored }) images.add(0, JournalImageRef(stored, "", 0))
    }

    // Journals are fixed ids (built-ins plus whatever the device holds) — the
    // web UI always picks from GET /api/journal/folders, so an id the phone does
    // not know is a stale client, an old backup or a hand-rolled call: reject it
    // instead of filing the trade somewhere invisible.
    val tradeJournal = field("journal", initial?.journal ?: "live", Limits.NAME).ifBlank { "live" }
    if (tradeJournal != "live" && tradeJournal != "backtest" &&
        app.journal.foldersOnce().none { it.id == tradeJournal }
    ) {
        throw IllegalArgumentException("Unknown journal '$tradeJournal'")
    }
    val journalDate = field("journalDate", initial?.journalDate ?: todayStamp(), 10)
    val createdAt = when (val raw = if (body.has("createdAt")) body.opt("createdAt") else null) {
        is Number -> raw.toLong()
        is String -> raw.trim().toLongOrNull()
            ?: parseJournalDate(journalDate, initial?.createdAt ?: System.currentTimeMillis())
        else -> initial?.createdAt ?: parseJournalDate(journalDate)
    }
    val localImage = images.filterNotNull().firstOrNull { it.src.startsWith("/") }?.src
    val imagePath = if (body.has("images") || uploaded.isNotBlank()) localImage else initial?.imagePath
    val entry = field("entry", initial?.entry ?: "", 40)
    val exit = field("exit", initial?.exit ?: "", 40)
    val stop = field("stop", initial?.stop ?: "", 40)
    // The plan's target, kept apart from `exit` (the fill). The web editor
    // sends it under the same name the entity uses.
    val target = field("target", initial?.target ?: "", 40)
    // Every position box of a multi-position entry. The stored list is only the
    // machine's to keep while the entry is still open and its levels untouched:
    // a result the trader typed is their record and is never overwritten, and a
    // level they changed makes the stored boxes describe a plan that no longer
    // exists. A body that sends no `boxes` keeps what the row already had, so a
    // partial PUT never blanks them.
    val levelsChanged = initial != null &&
        (entry != initial.entry || stop != initial.stop || target != initial.target)
    val positionBoxesJson = when {
        result != "OPEN" || levelsChanged -> "[]"
        body.has("boxes") && !body.isNull("boxes") ->
            body.optJSONArray("boxes")?.let { array ->
                encodeJournalPositionBoxes(journalPositionBoxes(array).take(MAX_POSITION_BOXES))
            } ?: "[]"
        else -> initial?.positionBoxesJson ?: "[]"
    }

    return (initial ?: tradeShell(pair)).copy(
        id = initial?.id ?: 0L,
        journal = tradeJournal,
        pair = pair,
        direction = direction,
        strategy = strategies.joinToString(", "),
        entry = entry,
        exit = exit,
        pnl = field("pnl", initial?.pnl ?: "", 40),
        result = result,
        note = field("note", initial?.note ?: "", Limits.TEXT),
        imagePath = imagePath,
        createdAt = createdAt,
        externalId = initial?.externalId?.ifBlank { UUID.randomUUID().toString() }
            ?: UUID.randomUUID().toString(),
        journalDate = journalDate,
        strategiesJson = encodeJournalStrategies(strategies),
        tags = field("tags", initial?.tags ?: "", Limits.NOTE),
        imagesJson = encodeJournalImages(images),
        timeframe = field("timeframe", initial?.timeframe ?: "", Limits.NAME),
        stop = stop,
        target = target,
        positionBoxesJson = positionBoxesJson,
        risk = field("risk", initial?.risk ?: "", Limits.NAME),
        entryReason = field("entryReason", initial?.entryReason ?: "", Limits.TEXT),
        exitReason = field("exitReason", initial?.exitReason ?: "", Limits.TEXT),
        emotion = field("emotion", initial?.emotion ?: "", Limits.NAME),
        mistake = field("mistake", initial?.mistake ?: "", Limits.TEXT),
    )
}

/** The blank row the phone's sheet starts from, for `POST /api/journal/trades`. */
private fun tradeShell(pair: String) = TradeEntity(
    pair = pair,
    direction = "Long",
    strategy = "",
    entry = "",
    exit = "",
    pnl = "",
    // A blank row has no result yet. `BE` would claim it closed at entry.
    result = "OPEN",
    note = "",
    imagePath = null,
    createdAt = System.currentTimeMillis(),
    externalId = UUID.randomUUID().toString(),
    journalDate = todayStamp(),
)

private fun todayStamp(): String = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

// ========================================================================= news

/**
 * A failed calendar fetch is remembered for a short while.
 *
 * The screen refreshes every minute and TradingView's calendar either answers
 * quickly or not at all, so without this a dead host meant every poll spending
 * the whole timeout and then reporting the same failure again. Within the
 * cooldown the saved copy is served with the same warning, without touching the
 * network — and a `refresh=1` (the Retry button) always goes upstream.
 */
private object CalendarAttempts {
    private const val COOLDOWN_MS = 120_000L
    private val failures = java.util.concurrent.ConcurrentHashMap<Long, Pair<Long, String>>()

    fun recent(from: Long): String? {
        val entry = failures[from] ?: return null
        if (System.currentTimeMillis() - entry.first > COOLDOWN_MS) {
            failures.remove(from)
            return null
        }
        return entry.second
    }

    fun record(from: Long, message: String) {
        if (failures.size > 16) failures.clear()
        failures[from] = System.currentTimeMillis() to message
    }

    fun forget(from: Long) { failures.remove(from) }
}

private fun Route.newsRoutes(deps: ServerDeps) {
    route("/api/news") {

        /**
         * One Monday-to-Monday calendar week through the same [EventsApi] call the
         * News screen makes, including its `minImportance=-1` request and the
         * fallback to `0` when the feed rejects that level.
         */
        get("events") {
            call.require(deps) ?: return@get
            val offset = call.query("week")?.toIntOrNull()?.coerceIn(-52, 8) ?: defaultWeekOffset()
            val countries = call.query("countries")?.take(2048)?.ifBlank { COUNTRIES } ?: COUNTRIES
            val range = currentWeekRange(offset)
            val iso = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US).apply {
                timeZone = TimeZone.getTimeZone("UTC")
            }
            val fromIso = iso.format(Date(range.first))
            val toIso = iso.format(Date(range.second))
            val cache = deps.app.newsEventCache
            // Only the canonical native country set shares the native cache.
            val shared = countries == COUNTRIES
            val hasCache = shared && cache.contains(range.first)
            val cached = if (hasCache) withContext(Dispatchers.IO) { cache.read(range.first, range.second) } else emptyList()
            val savedAt = if (shared) cache.savedAt(range.first) else 0L
            val age = System.currentTimeMillis() - savedAt
            val freshCache = savedAt > 0L && age in 0L..300_000L
            // Fresh cache is safe to reuse; an old copy must trigger a real
            // upstream request rather than remain stale indefinitely. Keep that
            // copy only as an explicitly labelled fallback if the request fails.
            val useCache = hasCache && freshCache && call.query("refresh") != "1"
            var warning: String? = null
            var usingCache = useCache
            // An explicit refresh (the Retry button) is the only way past a cooldown.
            val recentFailure = if (call.query("refresh") == "1") null else CalendarAttempts.recent(range.first)
            val fetched = when {
                useCache -> cached
                // Within the cooldown the answer is already known: serve the saved
                // week, or the same failure, without touching the network again.
                recentFailure != null -> {
                    if (!hasCache) {
                        call.fail(HttpStatusCode.BadGateway, "Calendar unreachable: $recentFailure")
                        return@get
                    }
                    usingCache = true
                    warning = "Calendar refresh paused after the last failure: $recentFailure. Showing saved events for this week."
                    cached
                }
                else -> try {
                    deps.app.eventsApi.fetchCalendarWeek(fromIso, toIso, countries).also { fresh ->
                        CalendarAttempts.forget(range.first)
                        if (shared) withContext(Dispatchers.IO) {
                            cache.write(range.first, fresh.filter { it.time in range.first until range.second }.sortedBy { it.time })
                        }
                    }
                } catch (cancel: kotlinx.coroutines.CancellationException) {
                    throw cancel
                } catch (error: Exception) {
                    Log.w(TAG, "remote calendar fetch failed", error)
                    val reason = error.message?.take(200) ?: error::class.java.simpleName
                    CalendarAttempts.record(range.first, reason)
                    // Native News may have filled this cache while the web fetch was in flight.
                    if (!shared || !cache.contains(range.first)) {
                        call.fail(HttpStatusCode.BadGateway, "Calendar fetch failed: $reason")
                        return@get
                    }
                    usingCache = true
                    warning = "Calendar refresh failed: $reason. Showing saved events for this week."
                    withContext(Dispatchers.IO) { cache.read(range.first, range.second) }
                }
            }
            val ordered = fetched.filter { it.time in range.first until range.second }.sortedBy { it.time }
            call.json(
                JSONObject()
                    .put("weekOffset", offset)
                    .put("defaultWeekOffset", defaultWeekOffset())
                    .put("timeZone", TimeZone.getDefault().id)
                    .put("serverTime", System.currentTimeMillis())
                    .put("days", JSONArray(weekdayMidnights(offset)))
                    .put("from", range.first)
                    .put("to", range.second)
                    .put("countries", countries)
                    .put("cached", usingCache)
                    .put("stale", warning != null)
                    .put("savedAt", if (shared) cache.savedAt(range.first) else 0L)
                    .put("warning", warning ?: JSONObject.NULL)
                    .put("count", ordered.size)
                    .put("events", jsonArray(ordered, RemoteJson::event)),
            )
        }

        get("countries") {
            call.require(deps) ?: return@get
            call.json(
                JSONObject()
                    .put("default", COUNTRIES)
                    .put("countries", JSONArray(COUNTRIES.split(","))),
            )
        }
    }
}

// =========================================================================== ai

private fun Route.aiRoutes(deps: ServerDeps) {
    route("/api/ai") {

        get("skills") {
            call.require(deps) ?: return@get
            val custom = deps.app.db.skillDao().allOnce()
            val skills = mergeSkills(custom)
            call.json(
                JSONObject()
                    .put("count", skills.size)
                    .put("builtIn", BUILTIN_SKILLS.size)
                    .put("skills", jsonArray(skills, RemoteJson::skill)),
            )
        }

        post("skills") {
            call.require(deps) ?: return@post
            val body = call.bodyObject()
            val name = body.text("name", Limits.NAME)
            val prompt = body.rawText("systemPrompt", Limits.TEXT)
            if (name.isBlank() || prompt.isBlank()) {
                call.fail(HttpStatusCode.BadRequest, "'name' and 'systemPrompt' are required")
                return@post
            }
            val id = body.text("id", 64).ifBlank { UUID.randomUUID().toString() }
            if (BUILTIN_SKILLS.any { it.id == id }) {
                call.fail(HttpStatusCode.BadRequest, "Built-in skill ids cannot be reused — leave 'id' out")
                return@post
            }
            val entity = SkillEntity(
                id = id,
                name = name,
                tagline = body.text("tagline", Limits.NOTE),
                rune = body.text("rune", 8).ifBlank { "𐰀" },
                systemPrompt = prompt,
            )
            deps.app.db.skillDao().upsert(entity)
            call.json(RemoteJson.skill(entity).put("saved", true))
        }

        delete("skills/{id}") {
            call.require(deps) ?: return@delete
            val id = call.parameters["id"].orEmpty()
            if (BUILTIN_SKILLS.any { it.id == id }) {
                call.fail(HttpStatusCode.BadRequest, "'$id' is a built-in skill and cannot be deleted")
                return@delete
            }
            val known = deps.app.db.skillDao().allOnce().any { it.id == id }
            if (!known) {
                call.fail(HttpStatusCode.NotFound, "No custom skill with id '$id'")
                return@delete
            }
            deps.app.db.skillDao().delete(id)
            call.ok("Skill deleted")
        }

        get("threads/{skillId}") {
            call.require(deps) ?: return@get
            val skillId = call.parameters["skillId"].orEmpty()
            val messages = deps.app.db.aiMessageDao().threadOnce(skillId)
            call.json(
                JSONObject()
                    .put("skillId", skillId)
                    .put("count", messages.size)
                    .put("messages", jsonArray(messages, RemoteJson::message)),
            )
        }

        delete("threads/{skillId}") {
            call.require(deps) ?: return@delete
            val skillId = call.parameters["skillId"].orEmpty()
            val count = deps.app.db.aiMessageDao().threadOnce(skillId).size
            deps.app.db.aiMessageDao().clearThread(skillId)
            call.ok("$count message(s) cleared") { put("skillId", skillId) }
        }

        /**
         * The whole AI conversation store as one JSON document — what the paired
         * browser's console downloads as `ai-history-<date>.json`. Per-skill threads
         * (built-in and custom), oldest first; keys never leave the phone.
         */
        get("export") {
            call.require(deps) ?: return@get
            val messages = deps.app.db.aiMessageDao().allOnce()
            val threads = JSONObject()
            messages.groupBy { it.skillId }.forEach { (skillId, rows) ->
                threads.put(
                    skillId,
                    jsonArray(rows) { row ->
                        JSONObject()
                            .put("role", row.role)
                            .put("content", row.content)
                            .put("time", row.time)
                    },
                )
            }
            call.json(
                JSONObject()
                    .put("exportedAt", java.util.Date().toInstant().toString())
                    .put("threads", threads),
            )
        }

        /** Every AI thread at once — what the console's Wipe button calls. */
        delete("messages") {
            call.require(deps) ?: return@delete
            val cleared = deps.app.db.aiMessageDao().clearAll()
            call.ok("$cleared message(s) cleared") { put("cleared", cleared) }
        }

        /**
         * One full chat turn — the same [com.pricealert.dossier.data.ai.AiChatRunner]
         * the AI screen runs, so the provider selection, the three-round tool budget
         * and the `draft_alert` rule ("the model proposes, a human saves") are
         * identical. Streamed chunks are broadcast over `/ws` while the request is
         * in flight, and the finished turn is written to `ai_messages`: a
         * conversation started in a browser appears in the app's thread.
         */
        post("chat") {
            call.require(deps) ?: return@post
            val body = call.bodyObject()
            val skillId = body.text("skillId", Limits.NAME).ifBlank { body.text("skill", Limits.NAME) }
            val message = body.text("message", Limits.PROMPT).ifBlank { body.text("prompt", Limits.PROMPT) }
            // Optional: images/text files staged for this turn. The browser
            // re-encodes images before upload, so payloads are bounded here too.
            val attachments = runCatching { aiAttachments(body) }.getOrElse { problem ->
                call.fail(HttpStatusCode.BadRequest, problem.message ?: "Unsupported attachment")
                return@post
            }
            if (message.isBlank() && attachments.isEmpty()) {
                call.fail(HttpStatusCode.BadRequest, "'message' or an attachment is required")
                return@post
            }
            val skills = mergeSkills(deps.app.db.skillDao().allOnce())
            val skill = skills.firstOrNull { it.id == skillId }
            if (skill == null) {
                call.fail(
                    HttpStatusCode.NotFound,
                    "No skill '$skillId' — GET /api/ai/skills lists the ${skills.size} available ones",
                )
                return@post
            }
            val runId = UUID.randomUUID().toString().take(8)
            val turn = runCatching {
                deps.app.aiChat.run(skill, message, attachments) { event ->
                    deps.sockets.broadcast(aiEventType(event), aiEventPayload(runId, skill.id, event), topic = "ai")
                }
            }
            val result = turn.getOrElse { error ->
                if (error is kotlinx.coroutines.CancellationException) throw error
                Log.w(TAG, "remote ai turn failed", error)
                call.fail(
                    HttpStatusCode.BadGateway,
                    "AI turn failed: ${error.message?.take(300) ?: error::class.java.simpleName}",
                )
                return@post
            }
            val thread = deps.app.db.aiMessageDao().threadOnce(skill.id)
            deps.sockets.broadcast(
                "messages.changed",
                JSONObject()
                    .put("skillId", skill.id)
                    .put("messages", jsonArray(thread, RemoteJson::message)),
                topic = "ai",
            )
            call.json(
                JSONObject()
                    .put("runId", runId)
                    .put("skillId", result.skillId)
                    .put("text", result.text)
                    .put("error", result.error ?: JSONObject.NULL)
                    .put("proposals", jsonArray(result.proposals, ::proposalJson))
                    .put("messages", jsonArray(thread, RemoteJson::message)),
            )
        }

        get("providers") {
            call.require(deps) ?: return@get
            val settings = deps.app.settings.settings.first()
            call.json(
                JSONObject()
                    .put("active", settings.activeProvider)
                    .put("activeKey", settings.activeKey)
                    .put(
                        "providers",
                        jsonArray(PROVIDER_CATALOG) { catalog ->
                            val saved = settings.primaryKey(catalog.id)
                            val keys = settings.keysFor(catalog.id)
                            JSONObject()
                                .put("id", catalog.id)
                                .put("name", catalog.name)
                                .put("hint", catalog.hint)
                                .put("kind", catalog.kind)
                                .put("baseUrl", catalog.baseUrl)
                                .put("keyless", catalog.keyless)
                                .put("requiresBaseUrl", catalog.requiresBaseUrl)
                                .put("models", JSONArray(catalog.models))
                                .put("defaultModel", catalog.defaultModel)
                                .put("freeModel", catalog.freeModel)
                                .put("freeLabel", catalog.freeLabel)
                                .put("freeNote", catalog.freeNote)
                                .put("saved", saved != null)
                                .put("hasKey", saved?.apiKey?.isNotBlank() == true)
                                // Only ever the masked form — a stored key never
                                // leaves the device, not even for a paired browser.
                                .put("apiKey", maskKey(saved?.apiKey ?: "") ?: "")
                                .put("model", saved?.model ?: "")
                                .put("customBaseUrl", saved?.baseUrl ?: "")
                                .put("active", settings.activeProvider == catalog.id)
                                // Every named credential for this provider. The
                                // fields above stay for screens that still speak
                                // of "the" key; they describe the first one.
                                .put("keyCount", keys.size)
                                .put("keys", jsonArray(keys) { keyJson(it, settings.activeKey) })
                        },
                    ),
            )
        }

        /**
         * Saves a key. Blank means "keep what is stored", the literal `clear`
         * removes it — the same rule the Settings screen uses, so a masked value
         * echoed back by a browser can never overwrite the real key.
         */
        post("providers") {
            call.require(deps) ?: return@post
            val body = call.bodyObject()
            val id = body.text("id", Limits.NAME)
            val catalog = providerById(id)
            if (catalog == null) {
                call.fail(
                    HttpStatusCode.BadRequest,
                    "Unknown provider '$id' — GET /api/ai/providers lists the catalogue",
                )
                return@post
            }
            val settings = deps.app.settings.settings.first()
            // Which credential is being written: an explicit `keyId`, the
            // provider's first key (the old behaviour), or a brand-new one when
            // the browser asks to add another with `newKey`.
            val addKey = (body.bool("newKey", false) || body.bool("addKey", false)) && body.text("keyId", Limits.NAME).isBlank()
            val wantedKeyId = body.text("keyId", Limits.NAME)
            val stored = when {
                addKey -> null
                wantedKeyId.isNotBlank() -> settings.keyById(wantedKeyId)
                    ?: settings.primaryKey(id)
                else -> settings.primaryKey(id)
            }
            val submitted = body.rawText("apiKey", 400)
            // `clear` names the credential to drop; a blank field keeps it.
            val clearRequested = submitted.equals("clear", ignoreCase = true)
            val key = if (submitted.isBlank() || clearRequested) stored?.apiKey ?: "" else submitted
            if (!clearRequested && key.isNotBlank()) {
                val problem = validateKey(key)
                if (problem != null) {
                    call.fail(HttpStatusCode.BadRequest, problem)
                    return@post
                }
            }
            // A brand-new credential with no key is not a credential.
            if (key.isBlank() && !clearRequested && stored == null) {
                call.fail(HttpStatusCode.BadRequest, "Paste an API key before saving")
                return@post
            }
            val model = if (body.has("model")) body.text("model", 120)
            else stored?.model?.ifBlank { catalog.defaultModel } ?: catalog.defaultModel
            val baseUrl = if (body.has("baseUrl")) body.text("baseUrl", 300)
            else stored?.baseUrl?.ifBlank { catalog.baseUrl } ?: catalog.baseUrl
            val makeActive = body.bool("makeActive", false)
            // `clear` removes the credential itself: one key left means the
            // provider ends up with nothing, exactly as "clear" always meant.
            val saved = if (clearRequested) {
                if (stored != null) {
                    if (settings.keysFor(id).size <= 1) deps.app.settings.removeProvider(id)
                    else deps.app.settings.removeKey(stored.id)
                }
                null
            } else {
                deps.app.settings.saveKey(
                    providerId = id,
                    apiKey = key,
                    model = model,
                    baseUrl = baseUrl,
                    keyId = stored?.id,
                    name = body.text("name", 60),
                    makeActive = makeActive,
                    newKey = addKey,
                )
            }
            val after = deps.app.settings.settings.first()
            val keys = after.keysFor(id)
            call.ok(
                when {
                    clearRequested && keys.isEmpty() -> "Provider '$id' cleared"
                    clearRequested -> "Key removed"
                    addKey -> "Added '${saved?.name ?: id}'"
                    else -> "Provider '$id' saved"
                },
            ) {
                put("id", id)
                put("keyId", saved?.id ?: "")
                put("name", saved?.name ?: "")
                put("hasKey", key.isNotBlank())
                put("apiKey", maskKey(key) ?: "")
                put("model", saved?.model ?: model)
                put("active", after.activeKey == saved?.id)
                put("activeKey", after.activeKey)
                put("keys", jsonArray(keys) { keyJson(it, after.activeKey) })
            }
        }

        /**
         * Activation follows a credential: `keyId` (or `id` naming a key) picks
         * exactly that one, while a bare provider id still means its first key —
         * which is what every older screen sends.
         */
        post("providers/activate") {
            call.require(deps) ?: return@post
            val body = call.bodyObject()
            val settings = deps.app.settings.settings.first()
            val wanted = body.text("keyId", Limits.NAME)
                .ifBlank { body.text("id", Limits.NAME) }
                .ifBlank { body.text("provider", Limits.NAME) }
                .ifBlank { settings.activeProvider }
            val target = settings.keyById(wanted)
                ?: settings.primaryKey(wanted)
                ?: settings.keys.firstOrNull { it.id == wanted }
            if (target == null) {
                if (providerById(wanted) == null) {
                    call.fail(HttpStatusCode.BadRequest, "Unknown provider '$wanted'")
                    return@post
                }
                // A keyless provider (demo) needs no credential.
                deps.app.settings.setActiveKey("demo")
                call.ok("Active provider is now '$wanted'") {
                    put("active", "demo")
                    put("activeKey", "demo")
                }
                return@post
            }
            deps.app.settings.setActiveKey(target.id)
            call.ok("Active key is now '${target.name}'") {
                put("active", target.providerId)
                put("activeKey", target.id)
                put("name", target.name)
            }
        }

        /**
         * `{id}` is a key id when one matches — that removes the single named
         * credential — and otherwise a provider id, which removes all of that
         * provider's keys, the way it always did.
         */
        delete("providers/{id}") {
            call.require(deps) ?: return@delete
            val id = call.parameters["id"].orEmpty()
            val settings = deps.app.settings.settings.first()
            val key = settings.keyById(id)
            if (key != null) {
                deps.app.settings.removeKey(key.id)
                val after = deps.app.settings.settings.first()
                call.ok("Key '${key.name}' removed") {
                    put("keyId", key.id)
                    put("activeKey", after.activeKey)
                    put("remaining", after.keysFor(key.providerId).size)
                }
                return@delete
            }
            if (settings.keysFor(id).isEmpty()) {
                call.fail(HttpStatusCode.NotFound, "No stored key for provider '$id'")
                return@delete
            }
            deps.app.settings.removeProvider(id)
            call.ok("Provider '$id' removed")
        }

        /** Renames one credential; the name is the only thing the list shows. */
        post("providers/rename") {
            call.require(deps) ?: return@post
            val body = call.bodyObject()
            val settings = deps.app.settings.settings.first()
            val id = body.text("keyId", Limits.NAME).ifBlank { body.text("id", Limits.NAME) }
            val key = settings.keyById(id)
            if (key == null) {
                call.fail(HttpStatusCode.NotFound, "No stored key '$id'")
                return@post
            }
            val name = body.text("name", 60).trim()
            if (name.isBlank()) {
                call.fail(HttpStatusCode.BadRequest, "A key needs a name")
                return@post
            }
            deps.app.settings.renameKey(key.id, name)
            call.ok("Renamed to '$name'") {
                put("keyId", key.id)
                put("name", name)
            }
        }

        post("providers/test") {
            call.require(deps) ?: return@post
            val body = call.bodyObject()
            val settings = deps.app.settings.settings.first()
            val wanted = body.text("keyId", Limits.NAME)
            val storedKey = wanted.takeIf { it.isNotBlank() }?.let { settings.keyById(it) }
            val id = storedKey?.providerId
                ?: body.text("id", Limits.NAME).ifBlank { settings.activeProvider }
            val catalog = providerById(id)
            if (catalog == null) {
                call.fail(HttpStatusCode.BadRequest, "Unknown provider '$id'")
                return@post
            }
            // Test the credential the browser pointed at, not merely its provider.
            val target = storedKey?.toConfig() ?: settings.providers[id]
            val outcome = runCatching { deps.app.aiEngine.testKey(catalog, target) }
                .getOrElse { error ->
                    call.fail(
                        HttpStatusCode.BadGateway,
                        "Key test failed: ${error.message?.take(200) ?: error::class.java.simpleName}",
                    )
                    return@post
                }
            outcome.fold(
                onSuccess = { answer -> call.ok("Provider '$id' answered") { put("reply", answer.take(400)) } },
                onFailure = { error ->
                    call.fail(
                        HttpStatusCode.BadGateway,
                        error.message?.take(300) ?: "Provider '$id' refused the key",
                    )
                },
            )
        }
    }
}

/** One named credential as the browser sees it — masked, never the raw key. */
private fun keyJson(key: ProviderKey, activeKey: String): JSONObject =
    JSONObject()
        .put("id", key.id)
        .put("providerId", key.providerId)
        .put("name", key.name)
        .put("hasKey", key.apiKey.isNotBlank())
        .put("apiKey", maskKey(key.apiKey) ?: "")
        .put("model", key.model)
        .put("baseUrl", key.baseUrl)
        .put("active", key.id == activeKey)

private fun aiEventType(event: AiTurnEvent): String = when (event) {
    AiTurnEvent.Round -> "ai.round"
    is AiTurnEvent.Delta -> "ai.delta"
    is AiTurnEvent.Tool -> "ai.tool"
    is AiTurnEvent.Proposal -> "ai.proposal"
}

private fun aiEventPayload(runId: String, skillId: String, event: AiTurnEvent): JSONObject =
    JSONObject()
        .put("runId", runId)
        .put("skillId", skillId)
        .put("at", System.currentTimeMillis())
        .apply {
            when (event) {
                AiTurnEvent.Round -> Unit
                is AiTurnEvent.Delta -> put("text", event.text)
                is AiTurnEvent.Tool -> put("tool", event.name)
                is AiTurnEvent.Proposal -> put("proposal", proposalJson(event.proposal))
            }
        }

/** A `draft_alert` result: a proposal only — saving it is a human decision. */
private fun proposalJson(proposal: AlertProposal): JSONObject = JSONObject()
    .put("id", proposal.id)
    .put("pair", proposal.pair)
    .put("level", proposal.level)
    .put("direction", proposal.direction)
    .put("note", proposal.note)
    .put("channel", proposal.channel)

// =================================================================== indicators

private fun Route.indicatorRoutes(deps: ServerDeps) {
    route("/api/indicators") {

        get("library") {
            call.require(deps) ?: return@get
            runCatching { deps.app.indicators.seedBuiltIns() }
                .onFailure { Log.w(TAG, "seeding built-in indicators failed", it) }
            val scripts = deps.app.indicators.libraryOnce()
            call.json(
                JSONObject()
                    .put("count", scripts.size)
                    .put("builtIn", scripts.count { it.builtIn })
                    .put("engine", PineEngine.ENGINE_VERSION)
                    .put("versions", JSONArray(PineEngine.SUPPORTED_VERSIONS))
                    // Code stays out of the list; GET /library/{id} returns it.
                    .put("scripts", jsonArray(scripts) { script -> RemoteJson.script(script, false) }),
            )
        }

        get("library/{id}") {
            call.require(deps) ?: return@get
            val id = call.parameters["id"].orEmpty()
            val script = deps.app.db.indicatorScriptDao().byId(id)
            if (script == null) {
                call.fail(HttpStatusCode.NotFound, "No script with id '$id'")
                return@get
            }
            call.json(RemoteJson.script(script))
        }

        /** Saving a bundled sample creates a copy — the store's own rule. */
        post("library") {
            call.require(deps) ?: return@post
            val body = call.bodyObject()
            val code = body.rawText("code", Limits.CODE)
            if (code.isBlank()) {
                call.fail(HttpStatusCode.BadRequest, "'code' is required")
                return@post
            }
            val name = body.text("name", Limits.NAME)
            val id = body.text("id", 64).ifBlank { null }
            val saved = runCatching { deps.app.indicators.saveScript(name, code, id) }
                .getOrElse { error ->
                    call.fail(
                        HttpStatusCode.InternalServerError,
                        "Save failed: ${error.message?.take(200) ?: error::class.java.simpleName}",
                    )
                    return@post
                }
            call.json(
                RemoteJson.script(saved).put("saved", true)
                    .put("copied", id != null && saved.id != id),
            )
        }

        put("library/{id}") {
            call.require(deps) ?: return@put
            val id = call.parameters["id"].orEmpty()
            val existing = deps.app.db.indicatorScriptDao().byId(id)
            if (existing == null) {
                call.fail(HttpStatusCode.NotFound, "No script with id '$id'")
                return@put
            }
            val body = call.bodyObject()
            val name = body.text("name", Limits.NAME)
            if (name.isBlank()) {
                call.fail(HttpStatusCode.BadRequest, "'name' is required")
                return@put
            }
            deps.app.indicators.renameScript(id, name)
            val renamed = deps.app.db.indicatorScriptDao().byId(id) ?: existing.copy(name = name)
            call.json(RemoteJson.script(renamed, false).put("renamed", true))
        }

        delete("library/{id}") {
            call.require(deps) ?: return@delete
            val id = call.parameters["id"].orEmpty()
            val existing = deps.app.db.indicatorScriptDao().byId(id)
            if (existing == null) {
                call.fail(HttpStatusCode.NotFound, "No script with id '$id'")
                return@delete
            }
            deps.app.indicators.deleteScript(id)
            call.ok("Script '${existing.name}' deleted") {
                put("note", "Charts that already attached it keep their own code snapshot")
            }
        }

        get("chart") {
            call.require(deps) ?: return@get
            val paneArg = call.query("paneIndex")
            val paneIndex = if (paneArg == null) 0 else paneArg.toIntOrNull()
            if (paneIndex == null || paneIndex !in 0..8) {
                call.fail(HttpStatusCode.BadRequest, "Invalid chart pane")
                return@get
            }
            val feed = deps.app.webChartPanes.feed(paneIndex)
            if (paneIndex >= deps.app.webChartPanes.layout.value.count || feed == null) {
                call.fail(HttpStatusCode.BadRequest, "Chart pane is not available")
                return@get
            }
            val snapshot = feed.state.value
            val symbol = call.query("symbol")?.take(Limits.NAME)?.ifBlank { snapshot.symbol } ?: snapshot.symbol
            val interval = call.query("interval")?.take(8)?.ifBlank { snapshot.interval }
                ?: snapshot.interval.ifBlank { DEFAULT_CHART_INTERVAL }
            if (symbol.isBlank()) {
                call.fail(
                    HttpStatusCode.BadRequest,
                    "No chart is open — pass ?symbol=OANDA:XAUUSD&interval=15 or POST /api/markets/chart/open",
                )
                return@get
            }
            runCatching {
                deps.app.indicators.seedBuiltIns()
                deps.app.indicators.prepareScope(symbol, interval, paneIndex)
            }.onFailure { Log.w(TAG, "indicator defaults for $symbol failed", it) }
            val items = deps.app.indicators.chartOnce(symbol, interval, paneIndex)
            // Hiding is a per-chart decision stored in settings, so the dashboard
            // and the phone agree: an overlay switched off on either surface comes
            // back off, even after leaving the tab.
            val hidden = HiddenIndicators.idsFor(
                deps.app.settings.settings.first().hiddenIndicators, symbol, interval,
            )
            call.json(
                JSONObject()
                    .put("paneIndex", paneIndex)
                    .put("symbol", symbol)
                    .put("interval", interval)
                    .put("count", items.size)
                    .put("attached", jsonArray(items) { item -> RemoteJson.attachment(item, false) })
                    .put("hidden", JSONArray(hidden.toList()))
                    .put("library", jsonArray(deps.app.indicators.libraryOnce()) { script ->
                        RemoteJson.script(script, false)
                    }),
            )
        }

        /**
         * Eyes on the chart: hides or shows one attached indicator for a chart
         * without touching the attachment itself. This is what the dashboard's
         * eye button calls, and it is stored in settings so the choice survives
         * leaving the tab (and matches the phone's quick list).
         */
        put("chart/{id}/hidden") {
            call.require(deps) ?: return@put
            val id = call.parameters["id"].orEmpty()
            val item = deps.app.db.chartIndicatorDao().byId(id)
            if (item == null) {
                call.fail(HttpStatusCode.NotFound, "No chart indicator with id '$id'")
                return@put
            }
            val body = call.bodyObject()
            if (!body.has("hidden")) {
                call.fail(HttpStatusCode.BadRequest, "'hidden' is required (true hides, false shows)")
                return@put
            }
            val symbol = body.text("symbol", Limits.NAME).ifBlank { item.symbol }
            val interval = body.text("interval", 8).ifBlank { item.interval }
            val hidden = body.bool("hidden", false)
            // One atomic edit, not read-then-write: the phone's own quick list can
            // be changing the same map, and a lost update would show up as an eye
            // that quietly flips back on the next load.
            deps.app.settings.setIndicatorHidden(symbol, interval, id, hidden)
            val after = deps.app.settings.settings.first().hiddenIndicators
            call.json(
                JSONObject()
                    .put("id", id)
                    .put("symbol", symbol)
                    .put("interval", interval)
                    .put("hidden", hidden)
                    .put("hiddenIds", JSONArray(HiddenIndicators.idsFor(after, symbol, interval).toList())),
            )
        }

        /** Attaches a library script, or a one-off script supplied inline. */
        post("chart") {
            call.require(deps) ?: return@post
            val body = call.bodyObject()
            val paneIndex = if (body.has("paneIndex")) body.optInt("paneIndex", -1) else 0
            if (paneIndex !in 0..8) {
                call.fail(HttpStatusCode.BadRequest, "Invalid chart pane")
                return@post
            }
            val feed = deps.app.webChartPanes.feed(paneIndex)
            if (paneIndex >= deps.app.webChartPanes.layout.value.count || feed == null) {
                call.fail(HttpStatusCode.BadRequest, "Chart pane is not available")
                return@post
            }
            val snapshot = feed.state.value
            val symbol = body.text("symbol", Limits.NAME).ifBlank { snapshot.symbol }
            val interval = body.text("interval", 8)
                .ifBlank { snapshot.interval.ifBlank { DEFAULT_CHART_INTERVAL } }
            if (symbol.isBlank()) {
                call.fail(HttpStatusCode.BadRequest, "'symbol' is required while no chart is open")
                return@post
            }
            val scriptId = body.text("scriptId", 64)
            val settings = body.stringMap("settings", 40)
            val attached = if (scriptId.isNotBlank()) {
                val script = deps.app.db.indicatorScriptDao().byId(scriptId)
                if (script == null) {
                    call.fail(HttpStatusCode.NotFound, "No script with id '$scriptId'")
                    return@post
                }
                deps.app.indicators.attach(script, symbol, interval, settings, paneIndex)
            } else {
                val code = body.rawText("code", Limits.CODE)
                if (code.isBlank()) {
                    call.fail(HttpStatusCode.BadRequest, "Either 'scriptId' or 'code' is required")
                    return@post
                }
                deps.app.indicators.attachCode(
                    code = code,
                    title = body.text("title", Limits.NAME).ifBlank { "Custom indicator" },
                    scriptId = null,
                    symbol = symbol,
                    interval = interval,
                    settings = settings,
                    paneIndex = paneIndex,
                )
            }
            broadcastAttachments(deps, symbol, interval, paneIndex)
            call.json(RemoteJson.attachment(attached).put("attached", true))
        }

        get("chart/{id}") {
            call.require(deps) ?: return@get
            val id = call.parameters["id"].orEmpty()
            val item = deps.app.db.chartIndicatorDao().byId(id)
            if (item == null) {
                call.fail(HttpStatusCode.NotFound, "No chart indicator with id '$id'")
                return@get
            }
            // Input editing must work even before a pane has candles (or when
            // the browser is looking at a different pane). Prefer a live run on
            // the client when available; this declaration probe is the fallback.
            val inputs = withContext(Dispatchers.Default) {
                PineEngine.collectInputs(deps.app.indicators.executionCode(item.code))
            }
            call.json(RemoteJson.attachment(item).put("inputs", jsonArray(inputs, RemoteJson::input)))
        }

        put("chart/{id}") {
            call.require(deps) ?: return@put
            val id = call.parameters["id"].orEmpty()
            val dao = deps.app.db.chartIndicatorDao()
            val item = dao.byId(id)
            if (item == null) {
                call.fail(HttpStatusCode.NotFound, "No chart indicator with id '$id'")
                return@put
            }
            val body = call.bodyObject()
            var current = item
            if (body.has("visible")) {
                deps.app.indicators.setVisible(current, body.bool("visible", true))
                current = current.copy(visible = body.bool("visible", true))
            }
            if (body.has("overlay")) {
                deps.app.indicators.updateOverlay(current, body.bool("overlay", true))
                current = current.copy(overlay = body.bool("overlay", true))
            }
            if (body.has("settings")) {
                val settings = body.stringMap("settings", 40)
                deps.app.indicators.updateSettings(current, settings)
                current = current.copy(settingsJson = IndicatorSettings.encode(settings))
            }
            if (body.has("code")) {
                val code = body.rawText("code", Limits.CODE)
                if (code.isBlank()) {
                    call.fail(HttpStatusCode.BadRequest, "'code' cannot be empty")
                    return@put
                }
                deps.app.indicators.updateAttachmentCode(current, code)
                current = current.copy(code = code)
            }
            broadcastAttachments(deps, current.symbol, current.interval, IndicatorStore.paneIndexForScope(current.interval))
            call.json(RemoteJson.attachment(current).put("saved", true))
        }

        delete("chart/{id}") {
            call.require(deps) ?: return@delete
            val id = call.parameters["id"].orEmpty()
            val item = deps.app.db.chartIndicatorDao().byId(id)
            if (item == null) {
                call.fail(HttpStatusCode.NotFound, "No chart indicator with id '$id'")
                return@delete
            }
            deps.app.indicators.detach(id)
            broadcastAttachments(deps, item.symbol, item.interval, IndicatorStore.paneIndexForScope(item.interval))
            call.ok("'${item.title}' removed from ${item.symbol} · ${item.interval}")
        }

        /**
         * Runs a script over the candles the shared chart feed already loaded, with
         * the on-device interpreter. `attachmentId` is the safe path for a chart
         * attachment: the list payload omits code, so the server resolves the stored
         * snapshot, its own symbol/timeframe and its inputs instead of asking the
         * browser to resend code it never received.
         */
        post("run") {
            call.require(deps) ?: return@post
            val body = call.bodyObject()
            // Run against the requested pane's own feed, never pane 0's candles.
            // Omission keeps the existing single-chart API behaviour.
            val paneIndex = body.optInt("paneIndex", 0)
            val feed = deps.app.webChartPanes.feed(paneIndex)
            if (paneIndex !in 0 until deps.app.webChartPanes.layout.value.count || feed == null) {
                call.fail(HttpStatusCode.BadRequest, "Chart pane is not available")
                return@post
            }
            val snapshot = feed.state.value
            val replayInput = body.optBoolean("replay", false)
            val supplied = if (replayInput) body.optJSONArray("candles") else null
            val replayCandles = if (replayInput) {
                if (supplied == null || supplied.length() !in 1..10000) {
                    call.fail(HttpStatusCode.BadRequest, "Replay requires 1..10000 revealed candles")
                    return@post
                }
                val parsed = ArrayList<com.pricealert.dossier.data.local.Candle>(supplied.length())
                for (i in 0 until supplied.length()) {
                    val row = supplied.optJSONObject(i)
                    val time = row?.optLong("t", -1L) ?: -1L
                    val o = row?.optDouble("o", Double.NaN) ?: Double.NaN
                    val h = row?.optDouble("h", Double.NaN) ?: Double.NaN
                    val l = row?.optDouble("l", Double.NaN) ?: Double.NaN
                    val c = row?.optDouble("c", Double.NaN) ?: Double.NaN
                    val v = row?.optDouble("v", 0.0) ?: 0.0
                    parsed += com.pricealert.dossier.data.local.Candle(time, o, h, l, c, v)
                }
                val inputError = replayIndicatorInputError(parsed)
                if (inputError != null) {
                    call.fail(HttpStatusCode.BadRequest, inputError)
                    return@post
                }
                parsed
            } else emptyList()
            if (!replayInput && snapshot.candles.isEmpty()) {
                call.fail(HttpStatusCode.Conflict, "No candles loaded for chart pane $paneIndex")
                return@post
            }
            val attachmentId = body.text("attachmentId", 64)
            val attachment = if (attachmentId.isNotBlank()) {
                val item = deps.app.db.chartIndicatorDao().byId(attachmentId)
                if (item == null) {
                    call.fail(HttpStatusCode.NotFound, "No chart indicator with id '$attachmentId'")
                    return@post
                }
                item
            } else null
            val symbol = body.text("symbol", Limits.NAME)
                .ifBlank { attachment?.symbol ?: snapshot.symbol }
            if (!replayInput && !symbol.equals(snapshot.symbol, ignoreCase = true)) {
                call.fail(
                    HttpStatusCode.Conflict,
                    "The chart feed is on ${snapshot.symbol}; open $symbol before running a script on it",
                )
                return@post
            }
            val interval = body.text("interval", 8)
                .ifBlank { snapshot.interval }
            if (!replayInput && interval != snapshot.interval) {
                call.fail(
                    HttpStatusCode.Conflict,
                    "The chart feed is on ${snapshot.interval}; open $interval before running a script on it",
                )
                return@post
            }
            val scriptId = body.text("scriptId", 64)
            val code = when {
                attachment != null -> attachment.code
                scriptId.isNotBlank() -> {
                    val script = deps.app.db.indicatorScriptDao().byId(scriptId)
                    if (script == null) {
                        call.fail(HttpStatusCode.NotFound, "No script with id '$scriptId'")
                        return@post
                    }
                    script.code
                }
                else -> body.rawText("code", Limits.CODE)
            }
            if (code.isBlank()) {
                call.fail(HttpStatusCode.BadRequest, "Either 'attachmentId', 'scriptId' or 'code' is required")
                return@post
            }
            val settings = if (attachment != null) {
                IndicatorSettings.decode(attachment.settingsJson) + body.stringMap("settings", 40)
            } else body.stringMap("settings", 40)
            // Explicit replay input never falls back to today's live feed.
            val sourceCandles = if (replayInput) replayCandles else snapshot.candles
            val bars = sourceCandles.mapIndexed { index, candle ->
                PineBar(candle.time, candle.open, candle.high, candle.low, candle.close, candle.volume, index < sourceCandles.lastIndex)
            }
            val executionCode = deps.app.indicators.executionCode(code)
            val rawOutcome = withContext(Dispatchers.Default) {
                PineEngine.execute(executionCode, bars, deps.app.indicators.executionSettings(code, settings), interval, symbol)
            }
            val result = rawOutcome.result
            val notices = deps.app.indicators.executionNotices(code, executionCode, interval, bars.size,
                result?.drawings?.boxes?.count { it.text.contains(" OB ") } ?: 0)
            val outcome = if (result == null) rawOutcome else rawOutcome.copy(result = result.copy(warnings = result.warnings + notices))
            call.json(
                JSONObject()
                    .put("symbol", symbol)
                    .put("interval", interval)
                    .put("bars", bars.size)
                    .put("version", outcome.version)
                    .put("inputs", jsonArray(outcome.inputSpecs, RemoteJson::input))
                    .put("result", outcome.result?.let(RemoteJson::runResult) ?: JSONObject.NULL)
                    .put("error", outcome.error?.let(RemoteJson::error) ?: JSONObject.NULL),
            )
        }

        get("compatibility") {
            call.require(deps) ?: return@get
            call.json(
                JSONObject()
                    .put("engine", PineEngine.ENGINE_VERSION)
                    .put("versions", JSONArray(PineEngine.SUPPORTED_VERSIONS))
                    .put("supported", JSONArray(PineCompatibility.SUPPORTED))
                    .put("notSupported", JSONArray(PineCompatibility.NOT_SUPPORTED)),
            )
        }
    }
}

/** Attachment rows have no observable "all" query, so writers push the change. */
private suspend fun broadcastAttachments(deps: ServerDeps, symbol: String, interval: String, paneIndex: Int = 0) {
    val items = runCatching { deps.app.indicators.chartOnce(symbol, interval, paneIndex) }.getOrDefault(emptyList())
    deps.sockets.broadcast(
        "indicators.changed",
        JSONObject()
            .put("symbol", symbol)
            .put("interval", interval)
            .put("paneIndex", paneIndex)
            .put("attached", jsonArray(items) { item -> RemoteJson.attachment(item, false) }),
        topic = "indicators",
    )
}

// ====================================================================== sessions

/**
 * The trading day as the phone computes it.
 *
 * No table of offsets and no fixed times: [MarketSessions] converts each city's
 * own opening hours for the request instant, in the phone's timezone, so the
 * answer is right on the far side of a daylight-saving change too. The browser
 * draws what it is given and never recomputes a window.
 */
private fun Route.sessionsRoutes(deps: ServerDeps) {
    route("/api/sessions") {
        get {
            call.require(deps) ?: return@get
            // The request instant is also the journal's session stamp, and it is
            // computed on this side so the browser never re-derives market hours.
            val now = java.time.Instant.now()
            call.json(sessionsJson(MarketSessions.view(now)).put("now", MarketSessions.labelAt(now)))
        }
    }
}

private fun sessionsJson(view: com.pricealert.dossier.data.sessions.SessionsView): JSONObject = JSONObject()
    .put("zone", view.zoneLabel)
    .put("utcOffset", view.utcOffset)
    .put("clock", view.clock)
    .put("date", view.dateLabel)
    .put("note", view.note)
    .put("overlap", JSONObject()
        .put("label", view.overlap.label)
        .put("active", view.overlap.active)
        .put("tone", view.overlap.tone)
        .put("start", view.overlap.startMinute)
        .put("end", view.overlap.endMinute)
        .put("times", view.overlap.times)
        .put("note", view.overlap.note)
        .put("minutesLeft", view.overlap.minutesLeft)
        .put("segments", jsonArray(view.overlap.segments) { segment ->
            JSONObject().put("start", segment.startMinute).put("end", segment.endMinute)
        }))
    .put("sessions", jsonArray(view.rows) { row ->
        JSONObject()
            .put("id", row.id)
            .put("city", row.city)
            .put("tone", row.tone)
            .put("open", row.openNow)
            .put("start", row.startMinute)
            .put("end", row.endMinute)
            .put("opensAt", row.opensAt)
            .put("closesAt", row.closesAt)
            .put("hint", row.hint)
            .put("minutes", row.minutesToChange)
            .put("segments", jsonArray(row.segments) { segment ->
                JSONObject().put("start", segment.startMinute).put("end", segment.endMinute)
            })
    })

// ===================================================================== checklist

/**
 * The pre-trade sheet, stored in the same settings blob the Checklist screen reads.
 *
 * One sheet, two surfaces: a PUT from the browser is the same write a finger makes
 * on the phone, and the `checklist.changed` broadcast keeps them in step.
 */
private fun Route.checklistRoutes(deps: ServerDeps) {
    route("/api/checklist") {

        get {
            call.require(deps) ?: return@get
            call.json(checklistJson(deps))
        }

        /**
         * Applies the keys the body carries: `checked` (full list of ids),
         * `pair`, `setup`, `timeframe`, `reset: true` to clear the ticks, or one
         * edit to the list itself — `addItem {group, label}`, `renameItem
         * {id, label}`, `removeItem: id`, `restoreDefaults: true`.
         */
        put {
            call.require(deps) ?: return@put
            val body = call.bodyObject()
            var changed = false
            try {
                deps.app.settings.updateChecklist { raw ->
                    var next = ChecklistState.decode(raw, TRACKED_PAIRS.first().pair)
                    val current = next
                    if (body.optBoolean("restoreDefaults", false)) next = next.restoreDefaults()
                    body.optString("removeItem").takeIf { it.isNotBlank() }?.let { id -> next = next.removeItem(id) }
                    body.optJSONObject("renameItem")?.let { edit ->
                        next = next.renameItem(edit.optString("id"), edit.optString("label"))
                    }
                    if (body.has("groups") || body.has("items")) {
                        val requestedGroups = if (body.has("groups")) {
                            val array = body.optJSONArray("groups") ?: throw IllegalArgumentException("Groups must be an array")
                            if (array.length() > PreTradeChecklist.MAX_GROUPS) throw IllegalArgumentException("Too many groups")
                            (0 until array.length()).map { index ->
                                val group = array.optJSONObject(index) ?: throw IllegalArgumentException("Invalid group")
                                val id = group.optString("id").trim().lowercase(Locale.ROOT)
                                val title = group.optString("title").trim()
                                if (id.isBlank() || id.length > 64 || !id.matches(Regex("[a-z0-9_-]+")) || title.isBlank() || title.length > PreTradeChecklist.MAX_LABEL)
                                    throw IllegalArgumentException("Every group needs a valid id and name")
                                ChecklistCategory(id, title)
                            }.also { groups -> if (groups.map { it.id }.distinct().size != groups.size) throw IllegalArgumentException("Duplicate group id") }
                        } else next.groups
                        val groupIds = requestedGroups.map { it.id }.toSet()
                        val requestedItems = if (body.has("items")) {
                            val array = body.optJSONArray("items") ?: throw IllegalArgumentException("Items must be an array")
                            if (array.length() > PreTradeChecklist.MAX_ITEMS) throw IllegalArgumentException("Too many questions")
                            (0 until array.length()).map { index ->
                                val row = array.optJSONObject(index) ?: throw IllegalArgumentException("Invalid question")
                                val group = row.optString("group").trim().lowercase(Locale.ROOT)
                                val label = row.optString("label").trim()
                                val id = row.optString("id").trim().ifBlank { "u$index" }
                                if (group !in groupIds || label.isBlank() || label.length > PreTradeChecklist.MAX_LABEL)
                                    throw IllegalArgumentException("Every question needs a valid group and label")
                                ChecklistItem(id, label, group)
                            }.also { items -> if (items.map { it.id }.distinct().size != items.size) throw IllegalArgumentException("Duplicate question id") }
                        } else next.items.filter { it.group in groupIds }
                        next = next.withSheet(requestedGroups, requestedItems)
                    }
                    body.optJSONObject("addItem")?.let { edit ->
                        next = next.addItem(group = edit.optString("group").trim().lowercase(Locale.ROOT), label = edit.optString("label"))
                    }
                    if (body.has("pair")) {
                        val pair = body.text("pair", 80).trim()
                        if (pair.isNotBlank()) next = next.copy(pair = pair)
                    }
                    if (body.has("setup")) next = next.copy(setup = body.text("setup", 80).trim())
                    if (body.has("timeframe")) {
                        val timeframe = body.text("timeframe", 8).uppercase(Locale.ROOT)
                        if (timeframe in PreTradeChecklist.TIMEFRAMES) next = next.copy(timeframe = timeframe)
                    }
                    if (body.has("checked")) {
                        val array = body.optJSONArray("checked") ?: JSONArray()
                        val known = next.items.map { it.id }.toSet()
                        val wanted = (0 until array.length()).map { array.optString(it) }.filter { it in known }.toSet()
                        next = next.copy(checked = wanted)
                    }
                    if (body.has("toggleItem")) next = next.toggle(body.optString("toggleItem"))
                    body.optJSONObject("setItem")?.let { edit ->
                        val id = edit.optString("id")
                        if (next.items.any { it.id == id } && edit.has("checked")) {
                            val checked = if (edit.optBoolean("checked")) next.checked + id else next.checked - id
                            next = next.copy(checked = checked)
                        }
                    }
                    if (body.optBoolean("reset", false)) next = next.copy(checked = emptySet())
                    if (body.optBoolean("resetPlan", false)) next = next.copy(setup = "", timeframe = PreTradeChecklist.TIMEFRAMES.first())
                    changed = next != current
                    next.encode()
                }
            } catch (error: IllegalArgumentException) {
                call.fail(HttpStatusCode.BadRequest, error.message ?: "Invalid checklist")
                return@put
            }
            deps.sockets.broadcast("checklist.changed", checklistJson(deps), topic = "checklist")
            call.json(checklistJson(deps).put("saved", changed))
        }
    }
}

private suspend fun checklistJson(deps: ServerDeps): JSONObject {
    val pairFallback = TRACKED_PAIRS.firstOrNull()?.pair.orEmpty()
    val state = ChecklistState.decode(deps.app.settings.settings.first().checklist, pairFallback)
    val view = PreTradeChecklist.view(state, pairFallback)
    val setups = runCatching { deps.app.journal.strategiesOnce().map { it.name } }.getOrDefault(emptyList())
    return JSONObject()
        .put("done", view.done)
        .put("total", view.total)
        .put("remaining", view.remaining)
        .put("ready", view.ready)
        .put("pair", view.pair)
        .put("setup", view.setup)
        .put("timeframe", view.timeframe)
        .put("pairLabel", view.pairLabel)
        .put("setupLabel", view.setupLabel)
        .put("groups", jsonArray(view.groups) { group ->
            JSONObject()
                .put("id", group.id)
                .put("title", group.title)
                .put("done", group.done)
                .put("total", group.items.size)
                .put("items", jsonArray(group.items) { item ->
                    JSONObject()
                        .put("id", item.id)
                        .put("label", item.label)
                        .put("checked", item.id in group.checked)
                })
        })
        // The add section's bank, filtered against the sheet: the browser offers exactly
        // the questions the phone offers, because the phone is the one that knows them.
        .put("suggestions", jsonArray(PreTradeChecklist.suggestions(state.items).filter { item -> state.groups.any { it.id == item.group } }) { item ->
            JSONObject()
                .put("id", item.id)
                .put("label", item.label)
                .put("group", item.group)
        })
        .put("pairs", JSONArray(TRACKED_PAIRS.map { it.pair }))
        .put("setups", JSONArray(setups))
        .put("timeframes", JSONArray(PreTradeChecklist.TIMEFRAMES))
        .put("editable", true)
        .put("isDefault", view.isDefault)
        .put("limit", view.limit)
        .put("groupLimit", PreTradeChecklist.MAX_GROUPS)
}

// ====================================================================== settings

private fun Route.settingsRoutes(deps: ServerDeps) {
    route("/api/settings") {

        get {
            call.require(deps) ?: return@get
            val settings = deps.app.settings.settings.first()
            call.json(
                RemoteJson.settings(settings)
                    .put("themes", themesJson(settings.themeMode.name))
                    .put("skins", jsonArray(OpenChartSkin.all, ::skinJson))
                    .put("pairs", JSONArray(TRACKED_PAIRS.map { it.pair })),
            )
        }

        /**
         * Applies only the keys the body actually carries, through the same
         * [com.pricealert.dossier.data.SettingsStore] writers the Settings screen
         * calls. Masked secrets are never written back: a blank token means "keep".
         */
        put {
            call.require(deps) ?: return@put
            val body = call.bodyObject()
            val settings = deps.app.settings.settings.first()
            val applied = JSONArray()

            if (body.has("themeMode")) {
                val wanted = body.text("themeMode", 12).uppercase(Locale.ROOT)
                val mode = ThemeMode.entries.firstOrNull { it.name == wanted }
                if (mode == null) {
                    call.fail(
                        HttpStatusCode.BadRequest,
                        "Unknown theme '$wanted' — use ${ThemeMode.entries.joinToString { it.name }}",
                    )
                    return@put
                }
                if (mode == ThemeMode.CUSTOM) {
                    // Same guard as the UI: a bare CUSTOM without a saved pair
                    // seeds the night pair instead of rendering Night as Custom.
                    val hexRegex = Regex("#?[0-9a-fA-F]{6}")
                    if (settings.themeBackground.matches(hexRegex) && settings.themeFilled.matches(hexRegex)) {
                        deps.app.settings.setTheme(mode)
                    } else {
                        deps.app.settings.setCustomTheme(
                            settings.themeBackground.ifBlank { "#0A0A0A" },
                            settings.themeFilled.ifBlank { "#FFFFFF" },
                        )
                    }
                } else {
                    deps.app.settings.setTheme(mode)
                }
                applied.put("themeMode")
            }

            // The second UI is a phone-wide choice too: the Settings screen on the
            // handset and a paired dashboard both write the same stored axis.
            if (body.has("uiStyle")) {
                val wanted = body.text("uiStyle", 12).uppercase(Locale.ROOT)
                val style = UiStyle.entries.firstOrNull { it.name == wanted }
                if (style == null) {
                    call.fail(
                        HttpStatusCode.BadRequest,
                        "Unknown UI style '$wanted' — use ${UiStyle.entries.joinToString { it.name }}",
                    )
                    return@put
                }
                deps.app.settings.setUiStyle(style)
                applied.put("uiStyle")
            }

            if (body.has("themeBackground") || body.has("themeFilled")) {
                // Custom theme pair. Either key may ride alone; the missing half
                // keeps its stored value (or the night defaults the first time).
                val current = deps.app.settings.settings.first()
                val hexOk = { v: String -> Regex("#?[0-9a-fA-F]{6}").matches(v.trim()) }
                val background = if (body.has("themeBackground")) body.text("themeBackground", 12).trim() else current.themeBackground.ifBlank { "#0A0A0A" }
                val filled = if (body.has("themeFilled")) body.text("themeFilled", 12).trim() else current.themeFilled.ifBlank { "#FFFFFF" }
                if (!hexOk(background) || !hexOk(filled)) {
                    call.fail(HttpStatusCode.BadRequest, "themeBackground/themeFilled must be #RRGGBB hex")
                    return@put
                }
                deps.app.settings.setCustomTheme(background, filled)
                applied.put("themeBackground")
                applied.put("themeFilled")
            }

            if (body.has("language")) {
                val raw = body.text("language", 8)
                if (!raw.equals("en", ignoreCase = true)) {
                    call.fail(HttpStatusCode.BadRequest, "The UI is English-only; language '$raw' is not available")
                    return@put
                }
                applied.put("language")
            }

            if (body.has("hiddenPairs")) {
                val known = TRACKED_PAIRS.map { it.pair }
                val hidden = body.stringList("hiddenPairs", Limits.ITEMS, Limits.NAME)
                    .filter { it in known }.distinct()
                deps.app.settings.setHiddenPairs(hidden)
                applied.put("hiddenPairs")
            }

            if (body.has("chartSkin")) {
                val skin = OpenChartSkin.all.firstOrNull { it.id == body.text("chartSkin", Limits.NAME) }
                if (skin == null) {
                    call.fail(
                        HttpStatusCode.BadRequest,
                        "Unknown skin — available: ${OpenChartSkin.all.joinToString { it.id }}",
                    )
                    return@put
                }
                deps.app.settings.setChartSkin(skin.id, skin.bull, skin.bear)
                applied.put("chartSkin")
            }

            if (body.has("chartBackground")) {
                val key = body.text("chartBackground", 12)
                val preset = CHART_BACKGROUNDS.firstOrNull { it.id == key }
                val value = preset?.color ?: runCatching {
                    (android.graphics.Color.parseColor(key).toLong() and 0xFFFFFFFFL) or 0xFF000000L
                }.getOrNull()
                if (value == null) {
                    call.fail(HttpStatusCode.BadRequest, "Unknown chart background '$key'")
                    return@put
                }
                deps.app.settings.setChartBackground(value)
                applied.put("chartBackground")
            }

            if (body.has("candleBull") || body.has("candleBear")) {
                val current = deps.app.settings.settings.first()
                val bull = parseArgb(body.text("candleBull", 12), current.candleBull)
                val bear = parseArgb(body.text("candleBear", 12), current.candleBear)
                deps.app.settings.setCandleColors(bull, bear)
                applied.put("candleColors")
            }

            if (body.has("telegramBotToken") || body.has("telegramChatId") ||
                body.has("baleBotToken") || body.has("baleChatId")
            ) {
                applyMessaging(deps, body, applied)
            }

            if (body.has("activeKey")) {
                // A credential id (or `demo`) — the newer, precise form.
                val keyId = body.text("activeKey", Limits.NAME)
                val current = deps.app.settings.settings.first()
                if (keyId != "demo" && current.keyById(keyId) == null) {
                    call.fail(HttpStatusCode.BadRequest, "Unknown key '$keyId'")
                    return@put
                }
                deps.app.settings.setActiveKey(keyId)
                applied.put("activeKey")
            } else if (body.has("activeProvider")) {
                val id = body.text("activeProvider", Limits.NAME)
                if (providerById(id) == null) {
                    call.fail(HttpStatusCode.BadRequest, "Unknown provider '$id'")
                    return@put
                }
                deps.app.settings.setActiveProvider(id)
                applied.put("activeProvider")
            }

            if (applied.length() == 0) {
                call.fail(HttpStatusCode.BadRequest, "Nothing to apply — send at least one known setting")
                return@put
            }
            val fresh = deps.app.settings.settings.first()
            call.ok("Settings updated") {
                put("applied", applied)
                put("settings", RemoteJson.settings(fresh))
            }
        }

        get("themes") {
            call.require(deps) ?: return@get
            val settings = deps.app.settings.settings.first()
            call.json(
                JSONObject()
                    .put("active", settings.themeMode.name)
                    .put("themes", themesJson(settings.themeMode.name)),
            )
        }

        put("messaging") {
            call.require(deps) ?: return@put
            val applied = JSONArray()
            applyMessaging(deps, call.bodyObject(), applied)
            if (applied.length() == 0) {
                call.fail(HttpStatusCode.BadRequest, "Send at least one of telegram/bale token or chat id")
                return@put
            }
            val fresh = deps.app.settings.settings.first()
            call.ok("Messaging credentials stored") {
                put("applied", applied)
                put("telegramConfigured", fresh.telegramBotToken.isNotBlank() && fresh.telegramChatId.isNotBlank())
                put("baleConfigured", fresh.baleBotToken.isNotBlank() && fresh.baleChatId.isNotBlank())
            }
        }

        /** Sends a real message through the configured bot, not a simulated one. */
        post("messaging/test") {
            call.require(deps) ?: return@post
            val body = call.bodyObject()
            val channel = body.text("channel", Limits.NAME).ifBlank { "Telegram" }
            if (channel !in AlertFactory.CHANNELS) {
                call.fail(
                    HttpStatusCode.BadRequest,
                    "Unknown channel '$channel' — use ${AlertFactory.CHANNELS.joinToString()}",
                )
                return@post
            }
            if (channel == "Phone") {
                runCatching { deps.app.alertEngine.testSound() }
                    .onFailure { error ->
                        call.fail(
                            HttpStatusCode.InternalServerError,
                            "Alarm could not play: ${error.message?.take(200) ?: error::class.java.simpleName}",
                        )
                        return@post
                    }
                call.ok("Alarm played on the phone") { put("channel", channel) }
                return@post
            }
            val outcome = runCatching { deps.app.botDelivery.sendTest(channel) }
                .getOrElse { error ->
                    call.fail(
                        HttpStatusCode.BadGateway,
                        "Delivery failed: ${error.message?.take(200) ?: error::class.java.simpleName}",
                    )
                    return@post
                }
            outcome.fold(
                onSuccess = { call.ok("Test message sent over $channel") { put("channel", channel) } },
                onFailure = { error ->
                    call.fail(
                        HttpStatusCode.BadGateway,
                        error.message?.take(300) ?: "$channel refused the test message",
                    )
                },
            )
        }
    }
}

/**
 * Writes bot credentials with the app's own keep/clear rule: a blank field keeps
 * the stored secret (so a masked value coming back from a browser changes
 * nothing), the literal `clear` removes it.
 */
private suspend fun applyMessaging(deps: ServerDeps, body: JSONObject, applied: JSONArray) {
    val settings = deps.app.settings.settings.first()

    fun secret(key: String, current: String): String {
        if (!body.has(key)) return current
        val submitted = body.rawText(key, 300).trim()
        return when {
            submitted.isBlank() -> current
            submitted.equals("clear", ignoreCase = true) -> ""
            else -> submitted
        }
    }

    val telegramToken = secret("telegramBotToken", settings.telegramBotToken)
    val telegramChat = if (body.has("telegramChatId")) body.text("telegramChatId", 64) else settings.telegramChatId
    val baleToken = secret("baleBotToken", settings.baleBotToken)
    val baleChat = if (body.has("baleChatId")) body.text("baleChatId", 64) else settings.baleChatId

    val changed = telegramToken != settings.telegramBotToken || telegramChat != settings.telegramChatId ||
        baleToken != settings.baleBotToken || baleChat != settings.baleChatId
    if (!changed) return

    deps.app.settings.saveMessaging(telegramToken, telegramChat, baleToken, baleChat)
    if (telegramToken != settings.telegramBotToken || telegramChat != settings.telegramChatId) {
        applied.put("telegram")
    }
    if (baleToken != settings.baleBotToken || baleChat != settings.baleChatId) applied.put("bale")
}

private fun themesJson(active: String): JSONArray {
    val array = JSONArray()
    ThemeMode.entries.forEach { mode ->
        array.put(
            JSONObject()
                .put("id", mode.name)
                .put("label", mode.name.lowercase(Locale.ROOT).replaceFirstChar { it.uppercaseChar() })
                .put("active", mode.name == active),
        )
    }
    return array
}

// ====================================================================== inbox

/**
 * The announcements the admin panel sent this phone. The browser reads the very list the
 * Inbox screen draws; reading one here marks it read on the phone too. The phone relays
 * validated Worker images to the paired dashboard without exposing its token to the Worker.
 */
private fun Route.inboxRoutes(deps: ServerDeps) {
    route("/api/inbox") {
        get {
            call.require(deps) ?: return@get
            com.pricealert.dossier.data.admin.InboxStore.load(deps.app)
            call.json(inboxJson())
        }
        // Ktor treats a leading '/' as an absolute path, so it used to register
        // POST /read instead of the declared POST /api/inbox/read that both
        // dashboards call. Keep the nested segment relative to /api/inbox.
        post("read") {
            call.require(deps) ?: return@post
            val body = call.bodyObject()
            val store = com.pricealert.dossier.data.admin.InboxStore
            store.load(deps.app)
            if (body.optBoolean("all", false)) {
                store.markAllRead(deps.app)
            } else {
                val ids = body.optJSONArray("ids")
                if (ids != null) store.markRead(deps.app, (0 until ids.length()).map { ids.optLong(it) })
            }
            call.json(inboxJson())
        }
        // The browser must never follow a Worker image redirect or attach its
        // pairing token to the Worker. Fetch through the same validated,
        // non-redirecting image loader used by the native article sheet instead.
        get("image/{imageId}") {
            call.require(deps) ?: return@get
            val token = call.parameters["imageId"].orEmpty()
            if (!Regex("^[A-Za-z0-9_-]+$").matches(token)) {
                call.fail(HttpStatusCode.NotFound, "Invalid announcement image")
                return@get
            }
            val image = com.pricealert.dossier.data.admin.AdminImages.load("/api/img/$token", maxDim = 1280)
            if (image == null) {
                call.fail(HttpStatusCode.NotFound, "Announcement image unavailable")
                return@get
            }
            // The bitmap belongs to AdminImages' cache; do not recycle it here.
            val bytes = withContext(Dispatchers.IO) {
                ByteArrayOutputStream().use { out ->
                    if (image.compress(Bitmap.CompressFormat.PNG, 100, out)) out.toByteArray() else ByteArray(0)
                }
            }
            if (bytes.isEmpty()) {
                call.fail(HttpStatusCode.BadGateway, "Announcement image could not be encoded")
                return@get
            }
            call.respondBytes(bytes, ContentType.Image.PNG)
        }
        // A dashboard CTA is the same action as a phone CTA: queue it for the
        // next admin sync, but never let a browser invent a message receipt.
        post("clicked") {
            call.require(deps) ?: return@post
            val id = call.bodyObject().optLong("id", 0L)
            val store = com.pricealert.dossier.data.admin.InboxStore
            store.load(deps.app)
            if (id <= 0L || store.items.value.none { it.id == id }) {
                call.fail(HttpStatusCode.NotFound, "Announcement not found")
                return@post
            }
            store.queueReceipt(deps.app, "clicked", listOf(id))
            call.ok("Action recorded")
        }
        delete {
            call.require(deps) ?: return@delete
            com.pricealert.dossier.data.admin.InboxStore.clear(deps.app)
            call.json(inboxJson())
        }
    }
}

private fun inboxJson(): JSONObject {
    val items = com.pricealert.dossier.data.admin.InboxStore.items.value
    val gate = com.pricealert.dossier.data.admin.FeatureGate
    return JSONObject()
        // The dashboard is served by the phone, not by the Worker that owns
        // announcement images. Its origin comes from trusted app configuration.
        .put("workerOrigin", com.pricealert.dossier.data.admin.AdminConfig.BASE_URL)
        .put("enabled", gate.isEnabled("inbox"))
        .put("message", if (gate.isEnabled("inbox")) "" else gate.message("inbox"))
        .put("unread", items.count { !it.read })
        .put("items", jsonArray(items) { item ->
            JSONObject()
                .put("id", item.id).put("title", item.title).put("body", item.body)
                .put("level", item.level).put("url", item.url).put("imageUrl", item.imageUrl)
                .put("publishedAt", item.publishedAt).put("read", item.read)
                // The dashboard renders the same blocks the phone's sheet does.
                // Empty for a plain message; the client falls back to body/url.
                .put("article", item.article)
        })
}


/**
 * Parses and bounds the optional `attachments` array on POST /api/ai/chat.
 * Images arrive as raw base64 (already downscaled by the client); text files as
 * UTF-8. Anything over the caps is rejected with a user-facing message — never
 * silently truncated.
 */
private fun aiAttachments(body: JSONObject): List<com.pricealert.dossier.data.ai.AiAttachment> {
    val array = body.optJSONArray("attachments") ?: return emptyList()
    require(array.length() <= 4) { "At most 4 attachments per message" }
    val out = mutableListOf<com.pricealert.dossier.data.ai.AiAttachment>()
    for (index in 0 until array.length()) {
        val entry = array.optJSONObject(index) ?: continue
        val name = entry.text("name", Limits.NAME).ifBlank { "attachment-${index + 1}" }
        val mime = entry.text("mime", 120).ifBlank { "application/octet-stream" }.lowercase()
        when (entry.text("kind", 12).lowercase().ifBlank {
                when {
                    mime.startsWith("image/") -> "image"
                    mime == "application/pdf" || name.substringAfterLast('.', "").lowercase() == "pdf" -> "pdf"
                    else -> "text"
                }
            }) {
            "pdf" -> {
                require(mime == "application/pdf" || mime == "application/octet-stream" || mime.isBlank()) { "«$name» is marked as a PDF but has type $mime" }
                val data = entry.rawText("data", Limits.IMAGE).filterNot { it == '\n' || it == '\r' }
                require(data.isNotBlank()) { "«$name» has no PDF data" }
                require(data.length <= Limits.IMAGE) { "«$name» exceeds the upload limit (PDF up to 3 MB)" }
                out += com.pricealert.dossier.data.ai.AiAttachment(
                    name = name, mime = "application/pdf", kind = com.pricealert.dossier.data.ai.AiAttachment.KIND_PDF, payload = data,
                )
            }
            "image" -> {
                require(mime.startsWith("image/")) { "«$name» is marked as an image but has type $mime" }
                val data = entry.rawText("data", Limits.IMAGE).filterNot { it == '\n' || it == '\r' }
                require(data.isNotBlank()) { "«$name» has no image data" }
                require(data.length <= Limits.IMAGE) { "«$name» exceeds the upload limit" }
                out += com.pricealert.dossier.data.ai.AiAttachment(
                    name = name, mime = if (mime == "image/jpg") "image/jpeg" else mime,
                    kind = com.pricealert.dossier.data.ai.AiAttachment.KIND_IMAGE, payload = data,
                )
            }
            else -> {
                val text = entry.optString("text", "")
                require(text.length <= 220 * 1024) { "«$name» exceeds the 220 KB text-attachment limit" }
                require(text.isNotBlank()) { "«$name» has no text content" }
                out += com.pricealert.dossier.data.ai.AiAttachment(
                    name = name, mime = mime, kind = com.pricealert.dossier.data.ai.AiAttachment.KIND_TEXT, payload = text,
                )
            }
        }
    }
    return out
}
