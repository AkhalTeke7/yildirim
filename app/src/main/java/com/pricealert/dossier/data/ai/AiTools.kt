package com.pricealert.dossier.data.ai

import com.pricealert.dossier.PriceAlertApp
import com.pricealert.dossier.data.TRACKED_PAIRS
import com.pricealert.dossier.data.EconEvent
import com.pricealert.dossier.ui.news.COUNTRIES
import com.pricealert.dossier.ui.news.currentWeekRange
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/** One model-issued tool call, parsed from a fenced ```tool JSON block. */
data class ToolCall(val name: String, val args: JSONObject)

/**
 * On-device equivalent of the website's tool loop. Every tool is local:
 * read tools hit the same Room database / direct feeds the app uses, and
 * draft_alert only proposes — the user must confirm before anything is saved.
 */
object LocalTools {

    val READ_TOOLS = setOf(
        "read_functions",
        "get_prices",
        "list_alerts",
        "list_triggered",
        "journal_summary",
        "get_events",
    )

    val ALL_NAMES = READ_TOOLS + "draft_alert"

    fun systemPromptAddon(): String = """

        ON-DEVICE TOOLS
        When you need live or stored data that you do not have yet, reply with ONE fenced
        tool block and nothing else, then wait for the Tool result:
        ```tool
        {"tool":"get_prices","args":{}}
        ```
        Available tools (all run locally on the phone, no server):
        - get_prices {} — latest prices of the tracked markets (47 symbols).
        - list_alerts {} — pending price alerts with pair, target, direction, channel.
        - list_triggered {} — recently triggered alert events.
        - journal_summary {} — trade count, win rate, net P/L and the latest trades.
        - get_events {} — this week's economic calendar (time, country, importance).
        - read_functions {} — list the capabilities available to you.
        - draft_alert {"pair":"Gold / USD","level":"4168.50","direction":"above",
          "note":"short rationale","channel":"Phone"} — propose an alert. The user must
          press Save before it is created; you can never create alerts yourself.
        Rules: at most 2 tool calls per reply; never invent tool names; after the Tool
        result arrives, answer in normal Markdown without another tool call unless strictly
        necessary. pair must be exactly one of: ${TRACKED_PAIRS.joinToString(", ") { it.pair }}.
    """.trimIndent()

    /** Mirrors parseToolCall() in the website's aiCore.js. */
    fun parse(text: String): ToolCall? {
        val candidates = mutableListOf<String>()
        Regex("```(?:tool)?\\s*\\n?(\\{[\\s\\S]*?\\})\\s*```").find(text)?.let {
            candidates.add(it.groupValues[1])
        }
        text.lineSequence().map { it.trim() }.forEach { line ->
            if (line.startsWith("{\"tool\"") || line.startsWith("{ \"tool\"")) candidates.add(line)
        }
        for (raw in candidates) {
            val obj = runCatching { JSONObject(raw) }.getOrNull() ?: continue
            val name = obj.optString("tool")
            if (name !in ALL_NAMES) continue
            val args = obj.optJSONObject("args") ?: JSONObject()
            return ToolCall(name, args)
        }
        return null
    }

    /** Removes tool-call fences so the stored chat message reads like normal prose. */
    fun stripToolFence(text: String): String =
        text
            .replace(Regex("```(?:tool)?\\s*\\n?\\{[\\s\\S]*?\\}\\s*```"), "")
            .lineSequence()
            .filterNot { it.trim().startsWith("{\"tool\"") || it.trim().startsWith("{ \"tool\"") }
            .joinToString("\n")
            .trim()
}

class AiTools(private val app: PriceAlertApp) {

    private val isoUtc = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US).apply {
        timeZone = TimeZone.getTimeZone("UTC")
    }
    private val hourMin = SimpleDateFormat("EEE HH:mm", Locale.US)

    suspend fun execute(call: ToolCall): JSONObject {
        if (call.name !in LocalTools.READ_TOOLS) {
            return JSONObject().put("error", "Unknown or non-executable tool: ${call.name}")
        }
        return runCatching {
            when (call.name) {
                "read_functions" -> readFunctions()
                "get_prices" -> getPrices()
                "list_alerts" -> listAlerts()
                "list_triggered" -> listTriggered()
                "journal_summary" -> journalSummary()
                "get_events" -> getEvents()
                else -> JSONObject().put("error", "unsupported")
            }
        }.getOrElse { JSONObject().put("error", it.message ?: "tool failed") }
    }

    private fun readFunctions() = JSONObject().put(
        "functions",
        JSONArray(LocalTools.ALL_NAMES.toList()),
    ).put("access", "read-only data tools; draft_alert requires explicit user confirmation")

    private suspend fun getPrices(): JSONObject {
        val prices = JSONObject()
        app.priceApi.fetchPrices().forEach { (symbol, q) ->
            val pair = TRACKED_PAIRS.firstOrNull { it.symbol == symbol }?.pair ?: symbol
            prices.put(
                pair,
                JSONObject()
                    .put("symbol", symbol)
                    .put("price", q.price)
                    .put("display", q.display)
                    .put("change", q.change),
            )
        }
        return JSONObject().put("prices", prices)
    }

    private suspend fun listAlerts(): JSONObject {
        val arr = JSONArray()
        app.db.alertDao().allOnce().forEach { a ->
            arr.put(
                JSONObject()
                    .put("pair", a.pair)
                    .put("target", a.targetInputValue.ifBlank { a.target.toString() })
                    .put("direction", if (a.state == "down") "below" else "above")
                    .put("channel", a.channel)
                    .put("note", a.note)
                    .put("createdAt", a.createdAt),
            )
        }
        return JSONObject().put("alerts", arr)
    }

    private suspend fun listTriggered(): JSONObject {
        val arr = JSONArray()
        app.db.triggeredDao().allOnce().take(20).forEach { e ->
            arr.put(
                JSONObject()
                    .put("pair", e.pair)
                    .put("target", e.target)
                    .put("note", e.note)
                    .put("channel", e.channel)
                    .put("triggeredAt", e.triggeredAt),
            )
        }
        return JSONObject().put("events", arr)
    }

    private suspend fun journalSummary(): JSONObject {
        val trades = app.db.tradeDao().allOnce()
        fun pnlOf(raw: String): Double? {
            val cleaned = com.pricealert.dossier.data.normalizeNumber(raw).filter { it in "0123456789.-" }
            val number = Regex("^-?(?:\\d+(?:\\.\\d*)?|\\.\\d+)").find(cleaned)?.value?.toDoubleOrNull()
            return number?.takeIf { it.isFinite() }
        }
        fun strategiesOf(trade: com.pricealert.dossier.data.db.TradeEntity): List<String> {
            val array = runCatching { JSONArray(trade.strategiesJson) }.getOrNull()
            val names = if (array != null) (0 until array.length()).map { array.optString(it).trim() }.filter(String::isNotBlank)
                else trade.strategy.split(',').map(String::trim).filter(String::isNotBlank)
            return names.ifEmpty { trade.strategy.split(',').map(String::trim).filter(String::isNotBlank) }.distinct()
        }
        val wins = trades.filter { it.result.equals("WIN", true) }
        val losses = trades.filter { it.result.equals("LOSS", true) }
        val breakeven = trades.size - wins.size - losses.size
        val values = trades.mapNotNull { trade -> pnlOf(trade.pnl)?.let { trade to it } }
        val positives = values.filter { it.second > 0.0 }
        val negatives = values.filter { it.second < 0.0 }
        val net = values.sumOf { it.second }
        val grossProfit = positives.sumOf { it.second }
        val grossLoss = -negatives.sumOf { it.second }
        val recent = JSONArray()
        trades.take(8).forEach { trade ->
            val strategies = strategiesOf(trade)
            val images = runCatching { JSONArray(trade.imagesJson).length() }.getOrDefault(if (trade.imagePath.isNullOrBlank()) 0 else 1)
            recent.put(JSONObject()
                .put("pair", trade.pair)
                .put("date", trade.journalDate)
                .put("direction", trade.direction)
                .put("outcome", trade.result)
                .put("pnl", trade.pnl)
                .put("strategies", JSONArray(strategies))
                .put("tags", trade.tags)
                .put("notes", trade.note)
                .put("imageCount", images))
        }
        val strategyStats = JSONObject()
        trades.flatMap { trade -> strategiesOf(trade).map { it to trade } }
            .groupBy({ it.first }, { it.second }).forEach { (name, rows) ->
                strategyStats.put(name, JSONObject()
                    .put("trades", rows.size)
                    .put("netPnl", rows.sumOf { pnlOf(it.pnl) ?: 0.0 })
                    .put("wins", rows.count { it.result.equals("WIN", true) })
                    .put("losses", rows.count { it.result.equals("LOSS", true) }))
            }
        val decided = wins.size + losses.size
        return JSONObject()
            .put("trades", trades.size)
            .put("wins", wins.size)
            .put("losses", losses.size)
            .put("breakeven", breakeven)
            .put("winRate", if (decided == 0) 0 else wins.size * 100 / decided)
            .put("netPnl", String.format(Locale.US, "%.2f", net))
            .put("expectancy", if (values.isEmpty()) JSONObject.NULL else net / values.size)
            .put("grossProfit", grossProfit)
            .put("grossLoss", grossLoss)
            .put("profitFactor", when { grossLoss > 0 -> grossProfit / grossLoss; grossProfit > 0 -> "∞"; else -> JSONObject.NULL })
            .put("byStrategy", strategyStats)
            .put("recent", recent)
    }

    /**
     * The Monday-to-Monday window the News screen uses, served the same way: first the
     * shared ≤5-minute copy of the week, otherwise one upstream request with a single
     * retry behind it, and the saved copy as the fallback when the feed will not answer.
     * The tool used to hit the feed directly with no cache and no retry, so a slow
     * upstream surfaced in the chat as {"error":"Read timed out"}.
     */
    private suspend fun getEvents(): JSONObject {
        val (from, to) = currentWeekRange(0)
        val cache = app.newsEventCache
        val savedAt = cache.savedAt(from)
        val cached = withContext(Dispatchers.IO) { if (cache.contains(from)) cache.read(from, to) else emptyList() }
        val freshCache = cached.isNotEmpty() && savedAt > 0L && System.currentTimeMillis() - savedAt in 0L..300_000L

        suspend fun fetchFresh(): List<EconEvent> {
            var lastError: Exception? = null
            repeat(2) {
                try {
                    val fresh = app.eventsApi.fetchCalendarWeek(
                        isoUtc.format(Date(from)),
                        isoUtc.format(Date(to)),
                        COUNTRIES,
                    )
                    withContext(Dispatchers.IO) {
                        cache.write(from, fresh.filter { it.time in from until to }.sortedBy { it.time })
                    }
                    return fresh
                } catch (cancel: kotlinx.coroutines.CancellationException) {
                    throw cancel
                } catch (error: Exception) {
                    lastError = error
                }
            }
            throw lastError ?: IllegalStateException("The calendar feed did not answer")
        }

        var usedCache = false
        var stale = false
        val events: List<EconEvent> = if (freshCache) {
            usedCache = true
            cached
        } else try {
            fetchFresh()
        } catch (cancel: kotlinx.coroutines.CancellationException) {
            throw cancel
        } catch (error: Exception) {
            if (cached.isNotEmpty()) {
                usedCache = true
                stale = true
                cached
            } else {
                throw error
            }
        }

        val arr = JSONArray()
        events.take(40).forEach { e ->
            arr.put(
                JSONObject()
                    .put("time", hourMin.format(Date(e.time)))
                    .put("country", e.country)
                    .put("importance", e.importance)
                    .put("title", e.title)
                    .put("actual", e.actual)
                    .put("forecast", e.forecast)
                    .put("previous", e.previous),
            )
        }
        val result = JSONObject().put("events", arr)
        if (usedCache) result.put("cached", true)
        if (stale) result.put("note", "The live calendar feed did not answer, so these are the saved events for the week.")
        return result
    }
}
