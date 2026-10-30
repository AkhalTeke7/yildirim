package com.pricealert.dossier.ui.journal

import com.pricealert.dossier.data.normalizeNumber
import com.pricealert.dossier.data.db.TradeEntity
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/** Same image shape used by Public/journal.html and its JSON backup. */
data class JournalImageRef(val src: String, val caption: String = "", val slot: Int? = null)

data class JournalFilters(
    val pair: String = "",
    val outcome: String = "",
    val strategy: String = "",
    val search: String = "",
)

enum class JournalAnalyzePage(val label: String) {
    OVERVIEW("Overview"), STRATEGY("Strategy Lab"), CALENDAR("Calendar & Equity")
}

data class JournalBucket(
    val label: String,
    val count: Int,
    val wins: Int,
    val losses: Int,
    val breakeven: Int,
    val pnl: Double,
)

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
)

fun journalPnl(raw: String): Double? {
    val cleaned = normalizeNumber(raw).filter { it in "0123456789.-" }
    val prefix = Regex("^-?(?:\\d+(?:\\.\\d*)?|\\.\\d+)").find(cleaned)?.value ?: return null
    val value = prefix.toDoubleOrNull() ?: return null
    return value.takeIf { it.isFinite() }
}

fun journalHasPnl(raw: String): Boolean = journalPnl(raw) != null

fun journalOutcome(trade: TradeEntity): String = when (trade.result.trim().uppercase(Locale.ROOT)) {
    "WIN" -> "WIN"
    "LOSS" -> "LOSS"
    "BE", "BREAKEVEN", "BREAK EVEN" -> "BE"
    else -> when {
        journalPnl(trade.pnl) == null -> "BE"
        journalPnl(trade.pnl)!! > 0 -> "WIN"
        journalPnl(trade.pnl)!! < 0 -> "LOSS"
        else -> "BE"
    }
}

fun journalStrategies(trade: TradeEntity): List<String> {
    val fromJson = runCatching {
        val array = JSONArray(trade.strategiesJson)
        (0 until array.length()).mapNotNull { array.optString(it).trim().takeIf(String::isNotBlank) }
    }.getOrDefault(emptyList())
    if (fromJson.isNotEmpty()) return fromJson.distinct()
    return trade.strategy.split(',').map(String::trim).filter(String::isNotBlank).distinct()
}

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
    JSONArray(strategies.map(String::trim).filter(String::isNotBlank).distinct()).toString()

fun journalTradeDate(trade: TradeEntity): String {
    val stored = trade.journalDate.trim()
    if (stored.matches(Regex("\\d{4}-\\d{2}-\\d{2}"))) return stored
    return SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(trade.createdAt))
}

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
    val pnlTrades = trades.mapNotNull { trade -> journalPnl(trade.pnl)?.let { trade to it } }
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
        cumulative += journalPnl(trade.pnl) ?: 0.0
        equity += cumulative
    }

    val currentOutcome = latestFirst.firstOrNull()?.let(::journalOutcome)
    var currentRun = 0
    if (currentOutcome != null) {
        for (trade in latestFirst) {
            if (journalOutcome(trade) == currentOutcome) currentRun++ else break
        }
    }
    var runCode: String? = null
    var runLength = 0
    var bestWins = 0
    var worstLosses = 0
    val streaks = mutableListOf<JournalStreak>()
    chronological.forEach { trade ->
        val code = when (journalOutcome(trade)) { "WIN" -> "W"; "LOSS" -> "L"; else -> "B" }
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
            JournalBucket(
                label = label,
                count = rows.size,
                wins = rows.count { journalOutcome(it) == "WIN" },
                losses = rows.count { journalOutcome(it) == "LOSS" },
                breakeven = rows.count { journalOutcome(it) == "BE" },
                pnl = rows.sumOf { journalPnl(it.pnl) ?: 0.0 },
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
        JournalBucket(day, rows.size, rows.count { journalOutcome(it) == "WIN" },
            rows.count { journalOutcome(it) == "LOSS" }, rows.count { journalOutcome(it) == "BE" },
            rows.sumOf { journalPnl(it.pnl) ?: 0.0 })
    }
    val daily = linkedMapOf<String, JournalDay>()
    trades.forEach { trade ->
        val key = journalTradeDate(trade)
        val old = daily[key]
        daily[key] = JournalDay(key, (old?.count ?: 0) + 1, (old?.pnl ?: 0.0) + (journalPnl(trade.pnl) ?: 0.0))
    }
    val decided = wins + losses
    val longTrades = trades.filter { it.direction.equals("Long", true) }
    val shortTrades = trades.filter { it.direction.equals("Short", true) }
    fun directionWinRate(rows: List<TradeEntity>): Int? {
        val w = rows.count { journalOutcome(it) == "WIN" }
        val l = rows.count { journalOutcome(it) == "LOSS" }
        return if (w + l == 0) null else (w * 100) / (w + l)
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
    )
}
