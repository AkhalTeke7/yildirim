package com.pricealert.dossier.data.ai

import com.pricealert.dossier.PriceAlertApp
import com.pricealert.dossier.data.TRACKED_PAIRS
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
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

    private val isoUtc = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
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
        val values = trades.mapNotNull { trade ->
            val pnl = com.pricealert.dossier.data.normalizeNumber(trade.pnl).toDoubleOrNull()?.takeIf { it.isFinite() }
            pnl?.let { trade to it }
        }
        val wins = values.filter { it.second > 0.0 }
        val losses = values.filter { it.second < 0.0 }
        val net = values.sumOf { it.second }
        val recent = JSONArray()
        trades.take(8).forEach { t ->
            recent.put(
                JSONObject()
                    .put("pair", t.pair)
                    .put("direction", t.direction)
                    .put("result", t.result)
                    .put("pnl", t.pnl)
                    .put("strategy", t.strategy)
                    .put("risk", t.risk)
                    .put("timeframe", t.timeframe)
                    .put("emotion", t.emotion)
                    .put("entryReason", t.entryReason)
                    .put("exitReason", t.exitReason)
                    .put("mistake", t.mistake),
            )
        }
        val decided = wins.size + losses.size
        val averageR = trades.mapNotNull { trade ->
            val risk = com.pricealert.dossier.data.normalizeNumber(trade.risk).toDoubleOrNull()?.takeIf { it.isFinite() && it > 0.0 }
            val pnl = com.pricealert.dossier.data.normalizeNumber(trade.pnl).toDoubleOrNull()?.takeIf { it.isFinite() }
            if (risk == null || pnl == null) null else pnl / risk
        }.average().takeIf { it.isFinite() }
        val strategyStats = JSONObject()
        trades.groupBy { it.strategy.ifBlank { "Unassigned" } }.forEach { (name, rows) ->
            val strategyPnl = rows.sumOf { com.pricealert.dossier.data.normalizeNumber(it.pnl).toDoubleOrNull() ?: 0.0 }
            strategyStats.put(name, JSONObject().put("trades", rows.size).put("netPnl", strategyPnl))
        }
        return JSONObject()
            .put("trades", trades.size)
            .put("wins", wins.size)
            .put("losses", losses.size)
            .put("winRate", if (decided == 0) 0 else wins.size * 100 / decided)
            .put("netPnl", String.format(Locale.US, "%.2f", net))
            .put("expectancy", if (values.isEmpty()) 0.0 else net / values.size)
            .put("grossProfit", wins.sumOf { it.second })
            .put("grossLoss", -losses.sumOf { it.second })
            .put("profitFactor", if (losses.isEmpty()) JSONObject.NULL else wins.sumOf { it.second } / -losses.sumOf { it.second })
            .put("averageR", averageR ?: JSONObject.NULL)
            .put("byStrategy", strategyStats)
            .put("recent", recent)
    }

    private suspend fun getEvents(): JSONObject {
        val cal = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
            add(Calendar.DATE, -((get(Calendar.DAY_OF_WEEK) + 6) % 7))
        }
        val from = cal.timeInMillis
        cal.add(Calendar.DATE, 7)
        val arr = JSONArray()
        app.eventsApi.fetchEvents(
            isoUtc.format(Date(from)),
            isoUtc.format(Date(cal.timeInMillis)),
            "AR,AU,BR,CA,CN,FR,DE,IN,ID,IT,JP,KR,MX,RU,SA,ZA,TR,GB,US,ERL",
        ).take(40).forEach { e ->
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
        return JSONObject().put("events", arr)
    }
}
