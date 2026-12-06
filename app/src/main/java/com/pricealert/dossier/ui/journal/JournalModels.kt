package com.pricealert.dossier.ui.journal

import com.pricealert.dossier.data.normalizeNumber
import com.pricealert.dossier.data.db.TradeEntity
import com.pricealert.dossier.data.journal.journalPositionBoxes
import com.pricealert.dossier.data.journal.realisedR
import com.pricealert.dossier.data.sessions.MarketSessions
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.time.Instant
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.roundToInt

/** Same image shape used by Public/journal.html and its JSON backup. */
data class JournalImageRef(val src: String, val caption: String = "", val slot: Int? = null)

data class JournalFilters(
    val pair: String = "",
    val outcome: String = "",
    val strategy: String = "",
    val search: String = "",
    // Journal folder scope: "live" by default; "" means every journal.
    val journal: String = "live",
    val fromDate: String = "",
    val toDate: String = "",
)

/** Keep analysis snapshots distinct from Long/Short and preserve omitted legacy directions. */
fun journalDirection(raw: String?, existing: String? = null): String =
    if (raw == null) existing ?: "Long" else when (raw.trim().lowercase(Locale.ROOT)) {
        "long", "buy", "l" -> "Long"
        "short", "sell", "s" -> "Short"
        "analysis", "idea", "plan" -> "Analysis"
        else -> existing ?: "Long"
    }

fun JournalFilters.includesDate(trade: TradeEntity): Boolean {
    if (fromDate.isEmpty() && toDate.isEmpty()) return true
    val date = journalTradeDate(trade)
    return (fromDate.isEmpty() || date >= fromDate) && (toDate.isEmpty() || date <= toDate)
}

/** Classic's folder, pair, outcome, strategy and search rules, with stable ranks. */
fun filterJournalTrades(trades: List<TradeEntity>, filters: JournalFilters): List<TradeEntity> =
    trades.asSequence()
        .filter(filters::includesDate)
        .filter { filters.journal.isBlank() || it.journal == filters.journal }
        .filter { filters.pair.isBlank() || it.pair == filters.pair }
        .filter { filters.outcome.isBlank() || journalOutcome(it).equals(filters.outcome, ignoreCase = true) }
        .filter { filters.strategy.isBlank() || filters.strategy in journalStrategies(it) }
        .filter { journalMatchesSearch(it, filters.search) }
        .sortedWith(compareByDescending<TradeEntity> { journalTradeDate(it) }
            .thenByDescending { it.createdAt }
            .thenByDescending { it.id })
        .toList()

enum class JournalAnalyzePage(val label: String) {
    OVERVIEW("Overview"), CALENDAR("Calendar"), STRATEGY("Breakdown")
}

/** Round the win rate consistently across journal, analysis and API. */
fun journalWinRate(wins: Int, losses: Int): Int? =
    if (wins + losses == 0) null else (wins.toDouble() * 100.0 / (wins + losses)).roundToInt()

data class JournalBucket(
    val label: String,
    val count: Int,
    val wins: Int,
    val losses: Int,
    val breakeven: Int,
    val pnl: Double,
    /** Sum of the winning trades in this bucket, never negative. */
    val grossProfit: Double = 0.0,
    /** Sum of the losing trades, already made positive so it can be divided. */
    val grossLoss: Double = 0.0,
) {
    /** The bucket's own profit factor: percent won per percent lost. */
    val profitFactor: Double? get() = when {
        grossLoss > 0.0 -> grossProfit / grossLoss
        grossProfit > 0.0 -> null
        else -> null
    }

    /** Win rate over decided trades, the figure the strategies table prints. */
    val winRate: Int? get() = journalWinRate(wins, losses)
}

data class JournalStreak(val code: String, val count: Int)

data class JournalDay(val date: String, val count: Int, val pnl: Double)

data class JournalStats(
    val wins: Int,
    val losses: Int,
    val breakeven: Int,
    val pnlTrades: List<Pair<TradeEntity, Double>>,
    val net: Double,
    val grossProfit: Double,
    val grossLoss: Double,
    val profitFactor: Double?,
    val averageWin: Double?,
    val averageLoss: Double?,
    val expectancy: Double?,
    val best: Pair<TradeEntity, Double>?,
    val worst: Pair<TradeEntity, Double>?,
    val longCount: Int,
    val shortCount: Int,
    val longWinRate: Int?,
    val shortWinRate: Int?,
    val currentStreak: String,
    val bestWinStreak: Int,
    val worstLossStreak: Int,
    val equity: List<Double>,
    val histogram: List<Int>,
    val strategyBuckets: List<JournalBucket>,
    val pairBuckets: List<JournalBucket>,
    val weekdayBuckets: List<JournalBucket>,
    val outcomeStreaks: List<JournalStreak>,
    val daily: Map<String, JournalDay>,
    /** Deepest peak-to-trough fall of the equity curve, as a positive number. */
    val maxDrawdown: Double,
    /** Average R multiple over the trades that recorded a risk. */
    val avgR: Double?,
    /** How many trades carried a usable risk, so the average can say its sample. */
    val rTrades: Int,
    val longPnl: Double,
    val shortPnl: Double,
    /** Attribution by the floor that was open when the record was written. */
    val sessionBuckets: List<JournalBucket>,
)

/**
 * A journal P&L, as a number the analyze pages can add up.
 *
 * The journal is percentage-denominated: a bare `+2.5`, an explicit `2.5%` or the
 * Persian `2.5٪` are all the same thing — a percent of equity. The risk figure
 * `1:2` is not a P&L at all and must never be read as one.
 *
 * The old parser filtered the string down to `[0-9.-]` first, which turned `1:2`
 * into **12**. That is worse than returning null, so the ratio shape is rejected
 * outright. [journalPnlIsPercent] only reports whether the unit was spelled out;
 * a bare number is a percent either way.
 */
fun journalPnl(raw: String): Double? {
    val text = normalizeNumber(raw).trim()
    if (text.isBlank()) return null
    // `1:2`, `1 : 2`, `1/2` — the risk column's shape, never a P&L.
    if (Regex("^\\s*-?\\d+(?:\\.\\d+)?\\s*[:/]\\s*-?\\d+(?:\\.\\d+)?\\s*$").matches(text)) return null
    // A leading sign, digits, and an optional percent sign on either end.
    val match = Regex("^([+-]?)(\\d+(?:[.,]\\d*)?|[.,]\\d+)\\s*(%|٪)?$").find(text) ?: return null
    if (match.groupValues[3].isNotBlank()) {
        // The sign lives in its own capture group, so it has to be put back.
        val magnitude = match.groupValues[2].replace(',', '.').toDoubleOrNull() ?: return null
        return if (match.groupValues[1] == "-") -magnitude else magnitude
    }
    return text.filter { it in "0123456789.-" }.toDoubleOrNull()?.takeIf { it.isFinite() }
}

/** True when the stored P&L spells out its unit with a percent sign. Bare numbers are percents too. */
fun journalPnlIsPercent(raw: String): Boolean {
    val text = normalizeNumber(raw).trim()
    return text.endsWith("%") || text.endsWith("٪")
}

fun journalHasPnl(raw: String): Boolean = journalPnl(raw) != null

/**
 * The outcome the journal shows for [trade].
 *
 * `OPEN` and `ANALYSIS` are **not** breakeven. They describe an entry that has
 * no result yet — a position tool still on the chart (`OPEN`) or a snapshot with
 * no position at all (`ANALYSIS`) — and the old catch-all mapped both to `BE`,
 * which is what made every idea sent from the chart read as a breakeven trade in
 * the calendar, the streak run and the win/loss split. They pass through
 * unchanged, so `be` counts only trades that genuinely closed at entry.
 *
 * A genuinely unknown status is still derived from the P&L sign, and a P&L that
 * cannot be read at all stays `BE` — but a trade with no P&L is `OPEN`, because
 * there is nothing recorded to say it closed flat.
 */
/**
 * The outcomes that mean the trade closed. Everything else — `OPEN`, `ANALYSIS`,
 * and any status a row never filled in — is an entry with no result yet.
 *
 * A P&L is only meaningful for these. An undecided entry can still carry a number
 * (older builds filed the plan's R:R in the P&L column), and printing it beside
 * OPEN is exactly the confusion this file exists to stop.
 */
val DECIDED_OUTCOMES: Set<String> = setOf("WIN", "LOSS", "BE")

fun journalOutcome(trade: TradeEntity): String = when (trade.result.trim().uppercase(Locale.ROOT)) {
    "WIN" -> "WIN"
    "LOSS" -> "LOSS"
    "BE", "BREAKEVEN", "BREAK EVEN" -> "BE"
    "OPEN", "RUNNING", "ACTIVE" -> "OPEN"
    "ANALYSIS", "IDEA", "PLAN" -> "ANALYSIS"
    // Anything else is a row that never recorded a result. The P&L sign can only
    // settle it if the trade actually closed, and a fill is the evidence of that:
    // without an exit there is nothing to say the price ever reached the P&L the
    // row carries. Deriving a WIN from a number alone is what made a plan's own
    // reward — stored as a positive percentage — read as a realised profit.
    else -> {
        val closed = trade.exit.isNotBlank()
        when (val pnl = journalPnl(trade.pnl)) {
            null -> "OPEN"
            else -> when {
                !closed -> "OPEN"
                pnl > 0 -> "WIN"
                pnl < 0 -> "LOSS"
                else -> "BE"
            }
        }
    }
}


/**
 * What a partly closed group of position boxes has already earned.
 *
 * A chart with several position tools is one journal entry, and it stays `OPEN`
 * until every box is closed — but the boxes that already closed keep their R, so
 * a stop is not lost behind a sibling that is still running. This is that sum: a
 * realised figure from closed boxes, never the unrealised move of an open one.
 */
data class JournalPartial(val closed: Int, val total: Int, val rMultiple: Double)

/** Null unless the entry is open and some — but not all — of its boxes are closed. */
fun journalPartial(trade: TradeEntity): JournalPartial? {
    if (journalOutcome(trade) != "OPEN") return null
    val boxes = journalPositionBoxes(trade.positionBoxesJson)
    if (boxes.size < 2) return null
    val closed = boxes.count { it.closed && it.rMultiple != null && it.rMultiple.isFinite() }
    if (closed == 0 || closed == boxes.size) return null
    return JournalPartial(closed, boxes.size, boxes.realisedR() ?: 0.0)
}

/** The one-line figure a card prints beside an open entry, at the journal's 1R = 1%. */
fun journalPartialText(partial: JournalPartial): String =
    String.format(Locale.US, "%+.2f%% · %d/%d boxes", partial.rMultiple, partial.closed, partial.total)


/**
 * Every one-line field that lands in the journal card or the share card goes through
 * this: control characters (\n, \r, U+2028…) can survive a paste or a JSON payload and
 * make a "single line" Text wrap into extra — sometimes invisible — measured lines,
 * which is how an entry ends up rendered with metres of dead space above its buttons.
 */
internal fun String.singleLineDisplay(): String =
    replace(Regex("[\\n\\r\\u000B\\u000C\\u0085\\u2028\\u2029]+"), " ")
        .replace(Regex("[ ]{2,}"), " ")
        .trim()

fun journalStrategies(trade: TradeEntity): List<String> {
    val fromJson = runCatching {
        val array = JSONArray(trade.strategiesJson)
        (0 until array.length()).mapNotNull {
            array.optString(it).singleLineDisplay().takeIf(String::isNotBlank)
        }
    }.getOrDefault(emptyList())
    if (fromJson.isNotEmpty()) return fromJson.distinct()
    return trade.strategy.split(',').map(String::singleLineDisplay).filter(String::isNotBlank).distinct()
}

/**
 * The journal's query grammar, shared by the journal and the Analyze page — the same one
 * the website's search box understands. Spaces separate tokens, "quotes" keep a phrase
 * whole, a leading - excludes what follows, and `key:value` narrows a token to one field.
 * `tag:breakout -news` is the search a journal actually receives; one substring over
 * note + tags + pair could not tell "tagged breakout" from "mentioned breakout".
 */
fun journalMatchesSearch(trade: TradeEntity, query: String): Boolean {
    val tokens = journalSearchTokens(query)
    if (tokens.isEmpty()) return true
    val tags = trade.tags.split(',').map(String::trim).filter(String::isNotBlank).joinToString(" ")
    val strategies = journalStrategies(trade).joinToString(" ")
    val outcome = journalOutcome(trade)
    val fields = mapOf(
        "pair" to trade.pair,
        "note" to trade.note,
        "tag" to tags,
        "tags" to tags,
        "strategy" to strategies,
        "strategies" to strategies,
        "out" to outcome,
        "outcome" to outcome,
        "dir" to trade.direction,
        "direction" to trade.direction,
        "date" to journalTradeDate(trade),
    )
    val whole = fields.values.joinToString(" ").lowercase(Locale.ROOT)
    return tokens.all { token ->
        val haystack = token.field?.let { fields[it] }?.lowercase(Locale.ROOT) ?: whole
        val hit = haystack.contains(token.text)
        if (token.negate) !hit else hit
    }
}

private data class JournalSearchToken(val text: String, val negate: Boolean, val field: String?)

private val JOURNAL_SEARCH_FIELDS = setOf(
    "pair", "note", "tag", "tags", "strategy", "strategies",
    "out", "outcome", "dir", "direction", "date",
)

private fun journalSearchTokens(query: String): List<JournalSearchToken> =
    // A phrase in quotes stays one token; everything else splits on whitespace.
    Regex("""-?"[^"]*"|\S+""").findAll(query)
        .map { it.value.replace("\"", "") }
        .map { raw ->
            val negate = raw.length > 1 && raw.startsWith("-")
            var text = if (negate) raw.substring(1) else raw
            var field: String? = null
            val split = text.indexOf(':')
            if (split > 0) {
                val key = text.substring(0, split).lowercase(Locale.ROOT)
                if (key in JOURNAL_SEARCH_FIELDS) {
                    field = key
                    text = text.substring(split + 1)
                }
            }
            JournalSearchToken(text.lowercase(Locale.ROOT), negate, field)
        }
        .filter { it.text.isNotBlank() }
        .toList()

fun journalImages(trade: TradeEntity): List<JournalImageRef?> {
    val fromJson: List<JournalImageRef?> = runCatching {
        val array = JSONArray(trade.imagesJson)
        (0 until array.length()).map { index ->
            val item = array.optJSONObject(index) ?: return@map null
            item.optString("src").takeIf(String::isNotBlank)?.let {
                JournalImageRef(it, item.optString("cap", item.optString("caption")), item.optInt("slot", -1).takeIf { slot -> slot >= 0 })
            }
        }
    }.getOrDefault(emptyList())
    if (fromJson.isNotEmpty()) return fromJson.take(6)
    return trade.imagePath?.takeIf(String::isNotBlank)?.let { listOf(JournalImageRef(it, slot = 0)) } ?: emptyList()
}

/** Arrange linked/local images into the same 1m / 15m / 1h slots as the website form. */
fun journalImageSlots(trade: TradeEntity): List<JournalImageRef?> {
    val refs = journalImages(trade)
    val slots = MutableList<JournalImageRef?>(3) { null }
    val overflow = mutableListOf<JournalImageRef?>()
    refs.forEachIndexed { index, image ->
        if (image == null) return@forEachIndexed
        val slot = image.slot ?: index
        if (slot in 0..2 && slots[slot] == null) slots[slot] = image.copy(slot = slot)
        else overflow += image
    }
    return slots + overflow
}

/** Keep legacy overflow images in overflow if an earlier named slot is removed. */
fun stableJournalImageSlots(slots: List<JournalImageRef?>): List<JournalImageRef?> =
    slots.mapIndexed { index, image ->
        image?.let {
            if (index < 3 || it.slot == null || it.slot < 3) it.copy(slot = index) else it
        }
    }

fun encodeJournalImages(images: List<JournalImageRef?>): String {
    val array = JSONArray()
    images.filterNotNull().take(6).forEach { image ->
        val obj = JSONObject().put("src", image.src).put("cap", image.caption.take(120))
        image.slot?.let { obj.put("slot", it) }
        array.put(obj)
    }
    return array.toString()
}

fun encodeJournalStrategies(strategies: List<String>): String =
    JSONArray(strategies.map(String::singleLineDisplay).filter(String::isNotBlank).distinct()).toString()

fun journalTradeDate(trade: TradeEntity): String {
    val stored = trade.journalDate.singleLineDisplay()
    if (stored.matches(Regex("\\d{4}-\\d{2}-\\d{2}"))) return stored
    return SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(trade.createdAt))
}

/**
 * The number each dossier prints: its place in the journal, newest date first — the same
 * order the list shows. It is not the database row, because a row id keeps counting after
 * a delete and a journal that had one trade removed went back to `#02`.
 */
fun journalRanks(trades: List<TradeEntity>): Map<Long, Int> = trades
    .sortedWith(
        compareByDescending<TradeEntity> { journalTradeDate(it) }
            .thenByDescending { it.createdAt }
            .thenByDescending { it.id },
    )
    .mapIndexed { index, trade -> trade.id to index + 1 }
    .toMap()

/** `#01`, `#02`… — always two digits so the column cannot jitter. */
fun journalRankLabel(rank: Int?): String =
    "#" + (rank?.toString()?.padStart(2, '0') ?: "--")

fun parseJournalDate(raw: String, fallback: Long = System.currentTimeMillis()): Long {
    val value = raw.trim()
    val patterns = listOf("yyyy-MM-dd", "yyyy-MM-dd'T'HH:mm:ss.SSSX", "yyyy-MM-dd'T'HH:mm:ssX")
    patterns.forEach { pattern ->
        runCatching {
            SimpleDateFormat(pattern, Locale.US).apply { isLenient = false }.parse(value)?.time
        }.getOrNull()?.let { return it }
    }
    return fallback
}

fun formatJournalCreatedAt(millis: Long): String =
    SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US)
        .apply { timeZone = TimeZone.getTimeZone("UTC") }
        .format(Date(millis))

fun analyzeJournal(trades: List<TradeEntity>): JournalStats {
    val wins = trades.count { journalOutcome(it) == "WIN" }
    val losses = trades.count { journalOutcome(it) == "LOSS" }
    val be = trades.count { journalOutcome(it) == "BE" }
    // Net, gross and equity are *realised* numbers, so they only count a trade
    // that has an outcome. An entry still open has a target it is aiming at, not
    // a result — counting its number would put unrealised profit into the total,
    // which is the other half of "everything counts as profit".
    val decided = DECIDED_OUTCOMES
    val pnlTrades = trades
        .filter { journalOutcome(it) in decided }
        .mapNotNull { trade -> journalPnl(trade.pnl)?.let { trade to it } }
    val values = pnlTrades.map { it.second }
    val net = values.sum()
    val positives = values.filter { it > 0.0 }
    val negatives = values.filter { it < 0.0 }
    val grossProfit = positives.sum()
    val grossLoss = -negatives.sum()
    val latestFirst = trades.sortedByDescending(::journalTradeDate)
    val chronological = latestFirst.asReversed()
    val equity = mutableListOf(0.0)
    var cumulative = 0.0
    chronological.forEach { trade ->
        // The curve is realised equity, so an undecided entry moves it by nothing.
        if (journalOutcome(trade) in decided) cumulative += journalPnl(trade.pnl) ?: 0.0
        equity += cumulative
    }

    // The run on display is the latest *decided* result; an open idea on top of
    // the list must not turn the current streak into "OPEN × 3".
    val currentOutcome = latestFirst.map(::journalOutcome).firstOrNull { it in DECIDED_OUTCOMES }
    var currentRun = 0
    if (currentOutcome != null) {
        for (trade in latestFirst) {
            val outcome = journalOutcome(trade)
            if (outcome in DECIDED_OUTCOMES && outcome == currentOutcome) currentRun++ else break
        }
    }
    var runCode: String? = null
    var runLength = 0
    var bestWins = 0
    var worstLosses = 0
    val streaks = mutableListOf<JournalStreak>()
    chronological.forEach { trade ->
        // An entry that has not been decided yet is not part of any streak: a
        // position still open is neither a win, a loss nor a break-even close,
        // so it can neither extend nor break the current run.
        val code = when (journalOutcome(trade)) { "WIN" -> "W"; "LOSS" -> "L"; "BE" -> "B"; else -> null }
        if (code == null) return@forEach
        if (runCode == code) runLength++ else {
            if (runCode != null) streaks += JournalStreak(runCode!!, runLength)
            runCode = code
            runLength = 1
        }
        if (code == "W") bestWins = maxOf(bestWins, runLength)
        if (code == "L") worstLosses = maxOf(worstLosses, runLength)
    }
    if (runCode != null) streaks += JournalStreak(runCode!!, runLength)

    val histogram = MutableList(8) { 0 }
    if (values.isNotEmpty()) {
        val min = values.minOrNull() ?: 0.0
        val max = values.maxOrNull() ?: min
        val step = (max - min).takeIf { it > 0.0 }?.div(8) ?: 1.0
        values.forEach { value ->
            val index = (((value - min) / step).toInt()).coerceIn(0, 7)
            histogram[index]++
        }
    }

    fun bucketsBy(key: (TradeEntity) -> List<String>): List<JournalBucket> {
        val grouped = linkedMapOf<String, MutableList<TradeEntity>>()
        trades.forEach { trade ->
            val labels = key(trade).ifEmpty { listOf("(no strategy)") }
            labels.forEach { label -> grouped.getOrPut(label) { mutableListOf() }.add(trade) }
        }
        return grouped.map { (label, rows) ->
            // Money is realised money: an open plan contributes to `count` but
            // not to `pnl`, or its own target shows up as profit in the strategy
            // and pair tables the same way it did in the calendar.
            val values = rows.filter { journalOutcome(it) in decided }.mapNotNull { journalPnl(it.pnl) }
            JournalBucket(
                label = label,
                count = rows.size,
                wins = rows.count { journalOutcome(it) == "WIN" },
                losses = rows.count { journalOutcome(it) == "LOSS" },
                breakeven = rows.count { journalOutcome(it) == "BE" },
                pnl = values.sum(),
                grossProfit = values.filter { it > 0.0 }.sum(),
                grossLoss = -values.filter { it < 0.0 }.sum(),
            )
        }
    }

    val weekday = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")
    val weekdayBuckets = weekday.mapIndexed { index, day ->
        val cal = Calendar.getInstance()
        val rows = trades.filter { trade ->
            val date = journalTradeDate(trade)
            val utcMidnight = runCatching {
                SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssX", Locale.US)
                    .apply { timeZone = TimeZone.getTimeZone("UTC") }
                    .parse("${date}T00:00:00Z")
            }.getOrNull() ?: return@filter false
            cal.time = utcMidnight
            val dayIndex = (cal.get(Calendar.DAY_OF_WEEK) + 5) % 7
            dayIndex == index
        }
        run {
            // Weekday buckets keep the index signature; the gross legs are filled
            // in so the same bucket type can feed a win-rate and a profit factor.
            val values = rows.filter { journalOutcome(it) in decided }.mapNotNull { journalPnl(it.pnl) }
            JournalBucket(day, rows.size, rows.count { journalOutcome(it) == "WIN" },
                rows.count { journalOutcome(it) == "LOSS" }, rows.count { journalOutcome(it) == "BE" },
                values.sum(),
                grossProfit = values.filter { it > 0.0 }.sum(),
                grossLoss = -values.filter { it < 0.0 }.sum())
        }
    }
    // Per-day P&L is realised as well: `count` still counts every record filed
    // that day, but the money column only sums what actually closed. Without the
    // `decided` filter this was the one place a plan's own reward still leaked
    // into a total — the calendar's day figure and the "Best day" KPI are both
    // read from it, so an entry filed from the web chart at +2.37% R:R showed up
    // as profit on a day that had none.
    val daily = linkedMapOf<String, JournalDay>()
    trades.forEach { trade ->
        val key = journalTradeDate(trade)
        val old = daily[key]
        val money = if (journalOutcome(trade) in decided) journalPnl(trade.pnl) ?: 0.0 else 0.0
        daily[key] = JournalDay(key, (old?.count ?: 0) + 1, (old?.pnl ?: 0.0) + money)
    }
    // The three numbers the analysis page draws that the first pass did not have
    // to compute: the deepest fall of the curve, the average R, and which floor
    // was open when each record was written.
    var peak = equity.firstOrNull() ?: 0.0
    var maxDrawdown = 0.0
    equity.forEach { value ->
        if (value > peak) peak = value
        maxDrawdown = maxOf(maxDrawdown, peak - value)
    }
    val rMultiples = trades.mapNotNull { trade ->
        if (journalOutcome(trade) !in decided) return@mapNotNull null
        // Chart-created dossiers already carry the full price plan. Calculate R
        // from those levels first: older web clients stored `risk` as `1:2.0`
        // (reward:risk), which is intentionally not a numeric risk amount and
        // used to leave every such trade out of Average R.
        val entry = journalPnl(trade.entry)
        val stop = journalPnl(trade.stop)
        val exit = journalPnl(trade.exit)
        val priceRisk = if (entry != null && stop != null) kotlin.math.abs(entry - stop) else null
        if (entry != null && exit != null && priceRisk != null && priceRisk > 0.0) {
            val reward = if (trade.direction.equals("Short", ignoreCase = true)) entry - exit else exit - entry
            reward / priceRisk
        } else {
            // Manual entries may record risk and realised P&L as percentages or
            // currency values without a stop. Keep those usable as before.
            val risk = journalPnl(trade.risk)
            val pnl = journalPnl(trade.pnl)
            if (risk != null && risk > 0.0 && pnl != null) pnl / risk else null
        }
    }
    val sessionOrder = MarketSessions.ALL.map { it.city }
    val sessionBuckets = bucketsBy { trade ->
        listOf(MarketSessions.openAt(Instant.ofEpochMilli(trade.createdAt)) ?: "(closed)")
    }.sortedBy { bucket ->
        sessionOrder.indexOf(bucket.label).let { index -> if (index < 0) sessionOrder.size else index }
    }

    val longTrades = trades.filter { it.direction.equals("Long", true) }
    val shortTrades = trades.filter { it.direction.equals("Short", true) }
    fun directionWinRate(rows: List<TradeEntity>): Int? {
        val w = rows.count { journalOutcome(it) == "WIN" }
        val l = rows.count { journalOutcome(it) == "LOSS" }
        return journalWinRate(w, l)
    }

    return JournalStats(
        wins = wins, losses = losses, breakeven = be, pnlTrades = pnlTrades, net = net,
        grossProfit = grossProfit, grossLoss = grossLoss,
        profitFactor = when { grossLoss > 0 -> grossProfit / grossLoss; grossProfit > 0 -> null; else -> null },
        averageWin = positives.takeIf { it.isNotEmpty() }?.average(),
        averageLoss = negatives.takeIf { it.isNotEmpty() }?.average(),
        expectancy = net.takeIf { pnlTrades.isNotEmpty() }?.div(pnlTrades.size),
        best = pnlTrades.maxByOrNull { it.second }, worst = pnlTrades.minByOrNull { it.second },
        longCount = longTrades.size, shortCount = shortTrades.size,
        longWinRate = directionWinRate(longTrades), shortWinRate = directionWinRate(shortTrades),
        currentStreak = if (currentOutcome == null) "—" else "$currentRun× $currentOutcome now",
        bestWinStreak = bestWins, worstLossStreak = worstLosses,
        equity = equity, histogram = histogram,
        strategyBuckets = bucketsBy(::journalStrategies),
        pairBuckets = bucketsBy { listOf(it.pair) },
        weekdayBuckets = weekdayBuckets,
        outcomeStreaks = streaks.takeLast(20), daily = daily,
        maxDrawdown = maxDrawdown,
        avgR = rMultiples.takeIf { it.isNotEmpty() }?.average(),
        rTrades = rMultiples.size,
        // Same rule: the long/short split is a P&L, so only closed entries count.
        longPnl = longTrades.filter { journalOutcome(it) in decided }.sumOf { journalPnl(it.pnl) ?: 0.0 },
        shortPnl = shortTrades.filter { journalOutcome(it) in decided }.sumOf { journalPnl(it.pnl) ?: 0.0 },
        sessionBuckets = sessionBuckets,
    )
}
