package com.pricealert.dossier.remote

import com.pricealert.dossier.alert.StructureCodec
import com.pricealert.dossier.data.AppSettings
import com.pricealert.dossier.data.CandleAppearance
import com.pricealert.dossier.data.EconEvent
import com.pricealert.dossier.data.PairMeta
import com.pricealert.dossier.data.PriceQuote
import com.pricealert.dossier.data.ai.Skill
import com.pricealert.dossier.data.ai.maskKey
import com.pricealert.dossier.data.db.AlertEntity
import com.pricealert.dossier.data.db.AiMessageEntity
import com.pricealert.dossier.data.db.ChartIndicatorEntity
import com.pricealert.dossier.data.db.IndicatorScriptEntity
import com.pricealert.dossier.data.db.JournalFolderEntity
import com.pricealert.dossier.data.db.JournalStrategyEntity
import com.pricealert.dossier.data.db.SkillEntity
import com.pricealert.dossier.data.db.TradeEntity
import com.pricealert.dossier.data.db.TriggeredEntity
import com.pricealert.dossier.data.indicators.IndicatorSettings
import com.pricealert.dossier.data.local.Candle
import com.pricealert.dossier.data.local.ChartSnapshot
import com.pricealert.dossier.data.local.ChartTimeframe
import com.pricealert.dossier.pine.PineBox
import com.pricealert.dossier.pine.PineError
import com.pricealert.dossier.pine.PineInputSpec
import com.pricealert.dossier.pine.PineLabel
import com.pricealert.dossier.pine.PineLine
import com.pricealert.dossier.pine.PineRunResult
import com.pricealert.dossier.data.journal.journalPositionBoxes
import com.pricealert.dossier.data.journal.journalPositionBoxesArray
import com.pricealert.dossier.ui.journal.JournalBucket
import com.pricealert.dossier.ui.journal.JournalStats
import com.pricealert.dossier.ui.journal.JournalStreak
import com.pricealert.dossier.ui.journal.journalImages
import com.pricealert.dossier.ui.journal.journalOutcome
import com.pricealert.dossier.ui.journal.journalPnl
import com.pricealert.dossier.ui.journal.journalStrategies
import com.pricealert.dossier.ui.journal.journalTradeDate
import com.pricealert.dossier.ui.journal.journalWinRate
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * `JSONObject.put(String, Double)` throws on NaN/Infinity, and a market quote can
 * legitimately be neither (a dead socket leaves a price unset). Every number that
 * reaches the wire goes through here. Top level, so the routes can use it too.
 */
internal fun JSONObject.num(key: String, value: Double?): JSONObject {
    if (value == null || !value.isFinite()) put(key, JSONObject.NULL) else put(key, value)
    return this
}

/** ARGB long -> `#rrggbb`, the form a browser can put straight into CSS. */
internal fun color(argb: Long): String =
    java.lang.String.format(java.util.Locale.US, "#%06x", argb and 0xFFFFFF)

internal fun candleAppearanceJson(a: CandleAppearance): JSONObject = JSONObject()
    .put("bodyUp", color(a.bodyUp)).put("bodyDown", color(a.bodyDown))
    .put("borderUp", color(a.borderUp)).put("borderDown", color(a.borderDown))
    .put("wickUp", color(a.wickUp)).put("wickDown", color(a.wickDown))
    .put("showBody", a.showBody).put("showBorder", a.showBorder).put("showWick", a.showWick)
    .put("previousClose", a.previousClose)
    // Says whether these six colours are a choice or still the untouched defaults,
    // which is what the browser needs to decide whether Bento's lime/rose pair may
    // stand in. Without it a picked Ink pair is indistinguishable from none.
    .put("custom", a.custom)


/** 0..1 opacity of an ARGB colour, so a browser can honour the same fill strength. */
internal fun alpha(argb: Long): Double = ((argb ushr 24) and 0xFF) / 255.0

/** Encodes a list without building an intermediate `List<JSONObject>`. */
internal fun <T> jsonArray(items: List<T>, encode: (T) -> JSONObject): JSONArray {
    val out = JSONArray()
    items.forEach { out.put(encode(it)) }
    return out
}

/**
 * The wire format of the Remote Access API.
 *
 * One place turns the app's own entities into JSON, and both the REST routes and
 * the WebSocket events use it — so a browser sees exactly the same shape whether
 * it asked for the data or was pushed it. Everything is encoded from the live
 * objects the app already holds; nothing is re-modelled for the web.
 *
 * `org.json` is used because the rest of the app speaks it (TradingView frames,
 * journal backups, bot payloads). No serialization plugin is added to the build.
 */
object RemoteJson {
    // -------------------------------------------------------------------- markets

    fun pair(meta: PairMeta): JSONObject = JSONObject()
        .put("pair", meta.pair)
        .put("symbol", meta.symbol)
        .put("fixed", meta.fixed)
        // The family the instrument belongs to; both web pickers group ~100 rows by it.
        .put("kind", meta.kind.name.lowercase(java.util.Locale.US))
        .num("step", meta.step)
        .num("rangePct", meta.rangePct)

    fun quote(quote: PriceQuote): JSONObject = JSONObject()
        .put("symbol", quote.symbol)
        .put("display", quote.display)
        .num("price", quote.price)
        .num("change", quote.change)

    fun candle(candle: Candle): JSONObject = JSONObject()
        .put("t", candle.time)
        .num("o", candle.open)
        .num("h", candle.high)
        .num("l", candle.low)
        .num("c", candle.close)
        .num("v", candle.volume)

    fun chart(snapshot: ChartSnapshot): JSONObject = JSONObject()
        .put("symbol", snapshot.symbol)
        .put("interval", snapshot.interval)
        // Nominal bar length for the browser's live countdown. 1D is 0 on the
        // phone too: a daily timestamp does not identify the session close.
        .put("intervalMs", ChartTimeframe.barMillis(snapshot.interval))
        .put("status", snapshot.status)
        .put("loading", snapshot.loading)
        .put("failed", snapshot.failed)
        .put("requestedBars", snapshot.requestedBars)
        .put("candles", jsonArray(snapshot.candles, ::candle))

    // --------------------------------------------------------------------- alerts

    fun alert(alert: AlertEntity): JSONObject = JSONObject()
        .put("id", alert.id)
        .put("pair", alert.pair)
        .put("symbol", alert.symbol)
        .put("targetInput", alert.targetInputValue)
        .num("target", alert.target)
        .put("precision", alert.targetPrecision)
        .put("direction", if (alert.state == "down") "below" else "above")
        .put("state", alert.state)
        .put("note", alert.note)
        .put("channel", alert.channel)
        .num("currentPrice", alert.currentPrice)
        .put("enabled", alert.enabled == 1)
        .put("createdAt", alert.createdAt)
        .put("phase", if (alert.enabled != 1) "paused" else if (alert.armedAt > 0L) "confirmation" else "zone")
        .put("confirmationMode", alert.confirmationMode)
        .put("kind", alert.kind)
        .put("triggerTime", alert.triggerTime)
        // A time alert is "armed until its clock", never "waiting for a target".
        .put("isTimeAlert", alert.isTimeAlert)
        .put("armedAt", alert.armedAt)
        .put("lastClosedBarTime", alert.lastClosedBarTime)
        .put("structureStatus", alert.lastStructureEvent)
        .put("confirmationConfig", JSONObject(StructureCodec.config(StructureCodec.config(alert.confirmationConfig))))

    fun triggered(event: TriggeredEntity): JSONObject = JSONObject()
        .put("id", event.id)
        .put("pair", event.pair)
        .put("target", event.target)
        .put("note", event.note)
        .put("channel", event.channel)
        .put("source", event.source)
        .put("triggeredAt", event.triggeredAt)
        .put("hasChart", !event.chartImagePath.isNullOrBlank() && File(event.chartImagePath).isFile)

    // -------------------------------------------------------------------- journal

    fun trade(trade: TradeEntity): JSONObject = JSONObject()
        .put("id", trade.id)
        .put("externalId", trade.externalId)
        .put("journal", trade.journal)
        .put("pair", trade.pair)
        .put("direction", trade.direction)
        .put("strategy", trade.strategy)
        .put("strategies", JSONArray(journalStrategies(trade)))
        .put("entry", trade.entry)
        .put("exit", trade.exit)
        .put("pnl", trade.pnl)
        .num("pnlValue", journalPnl(trade.pnl))
        .put("result", trade.result)
        .put("outcome", journalOutcome(trade))
        .put("note", trade.note)
        .put("tags", trade.tags)
        .put("timeframe", trade.timeframe)
        .put("stop", trade.stop)
        .put("target", trade.target)
        // Every position box of a multi-position entry, with what each one
        // already decided — the web needs them to show a partly closed group and
        // to hand them back untouched when the trader edits the row.
        .put("boxes", journalPositionBoxesArray(journalPositionBoxes(trade.positionBoxesJson)))
        .put("risk", trade.risk)
        .put("entryReason", trade.entryReason)
        .put("exitReason", trade.exitReason)
        .put("emotion", trade.emotion)
        .put("mistake", trade.mistake)
        .put("journalDate", journalTradeDate(trade))
        .put("createdAt", trade.createdAt)
        .put(
            "images",
            jsonArray(journalImages(trade).filterNotNull()) { image ->
                JSONObject()
                    .put("src", image.src)
                    .put("caption", image.caption)
                    .put("slot", image.slot ?: JSONObject.NULL)
                    // Local files are served through /api/journal/images/<name>.
                    .put("url", if (image.src.startsWith("/")) "/api/journal/images/${File(image.src).name}" else image.src)
            },
        )

    fun journalFolder(folder: JournalFolderEntity): JSONObject = JSONObject()
        .put("id", folder.id)
        .put("name", folder.name)
        .put("createdAt", folder.createdAt)
        .put("builtin", folder.builtin == 1)

    fun strategy(strategy: JournalStrategyEntity): JSONObject = JSONObject()
        .put("id", strategy.id)
        .put("name", strategy.name)
        .put("description", strategy.description)
        .put("entryRules", strategy.entryRules)
        .put("exitRules", strategy.exitRules)
        .put("createdAt", strategy.createdAt)

    fun bucket(bucket: JournalBucket): JSONObject = JSONObject()
        .put("label", bucket.label)
        .put("count", bucket.count)
        .put("wins", bucket.wins)
        .put("losses", bucket.losses)
        .put("breakeven", bucket.breakeven)
        .num("pnl", bucket.pnl)
        .num("grossProfit", bucket.grossProfit)
        .num("grossLoss", bucket.grossLoss)
        .num("profitFactor", bucket.profitFactor)
        .put("winRate", bucket.winRate ?: JSONObject.NULL)

    fun streak(streak: JournalStreak): JSONObject = JSONObject()
        .put("code", streak.code)
        .put("count", streak.count)

    fun stats(stats: JournalStats): JSONObject {
        val daily = JSONArray()
        stats.daily.forEach { entry ->
            daily.put(
                JSONObject()
                    .put("date", entry.key)
                    .put("count", entry.value.count)
                    .num("pnl", entry.value.pnl)
            )
        }
        fun bestWorst(entry: Pair<TradeEntity, Double>?): JSONObject? = entry?.let { (trade, value) ->
            JSONObject().put("id", trade.id).put("pair", trade.pair)
                .put("date", journalTradeDate(trade)).num("pnl", value)
        }
        return JSONObject()
            .put("trades", stats.wins + stats.losses + stats.breakeven)
            .put("wins", stats.wins)
            .put("losses", stats.losses)
            .put("breakeven", stats.breakeven)
            .put("winRate", journalWinRate(stats.wins, stats.losses) ?: JSONObject.NULL)
            .num("net", stats.net)
            .num("grossProfit", stats.grossProfit)
            .num("grossLoss", stats.grossLoss)
            .num("profitFactor", stats.profitFactor)
            .num("averageWin", stats.averageWin)
            .num("averageLoss", stats.averageLoss)
            .num("expectancy", stats.expectancy)
            .put("best", bestWorst(stats.best) ?: JSONObject.NULL)
            .put("worst", bestWorst(stats.worst) ?: JSONObject.NULL)
            .put("longCount", stats.longCount)
            .put("shortCount", stats.shortCount)
            .put("longWinRate", stats.longWinRate ?: JSONObject.NULL)
            .put("shortWinRate", stats.shortWinRate ?: JSONObject.NULL)
            .put("currentStreak", stats.currentStreak)
            .put("bestWinStreak", stats.bestWinStreak)
            .put("worstLossStreak", stats.worstLossStreak)
            .put("equity", JSONArray(stats.equity.map { if (it.isFinite()) it else 0.0 }))
            .put("histogram", JSONArray(stats.histogram))
            .put("strategyBuckets", jsonArray(stats.strategyBuckets, ::bucket))
            .put("pairBuckets", jsonArray(stats.pairBuckets, ::bucket))
            .put("weekdayBuckets", jsonArray(stats.weekdayBuckets, ::bucket))
            .put("outcomeStreaks", jsonArray(stats.outcomeStreaks, ::streak))
            .put("daily", daily)
            .num("maxDrawdown", stats.maxDrawdown)
            .num("avgR", stats.avgR)
            .put("rTrades", stats.rTrades)
            .num("longPnl", stats.longPnl)
            .num("shortPnl", stats.shortPnl)
            .put("sessionBuckets", jsonArray(stats.sessionBuckets, ::bucket))
    }

    // ------------------------------------------------------------------------ ai

    fun skill(skill: Skill): JSONObject = JSONObject()
        .put("id", skill.id)
        .put("name", skill.name)
        .put("tagline", skill.tagline)
        .put("rune", skill.rune)
        .put("builtin", skill.builtin)
        .put("systemPrompt", skill.systemPrompt)

    fun skill(entity: SkillEntity): JSONObject = JSONObject()
        .put("id", entity.id)
        .put("name", entity.name)
        .put("tagline", entity.tagline)
        .put("rune", entity.rune)
        .put("builtin", false)
        .put("systemPrompt", entity.systemPrompt)

    fun message(message: AiMessageEntity): JSONObject = JSONObject()
        .put("id", message.id)
        .put("skillId", message.skillId)
        .put("role", message.role)
        .put("content", message.content)
        .put("time", message.time)

    // ----------------------------------------------------------------- indicators

    fun script(script: IndicatorScriptEntity, includeCode: Boolean = true): JSONObject = JSONObject()
        .put("id", script.id)
        .put("name", script.name)
        .put("version", script.version)
        .put("builtIn", script.builtIn)
        .put("createdAt", script.createdAt)
        .put("updatedAt", script.updatedAt)
        .put("code", if (includeCode) script.code else JSONObject.NULL)
        .put("lines", script.code.lines().size)

    fun attachment(item: ChartIndicatorEntity, includeCode: Boolean = true): JSONObject {
        val settings = JSONObject()
        IndicatorSettings.decode(item.settingsJson).forEach { (key, value) -> settings.put(key, value) }
        return JSONObject()
            .put("id", item.id)
            .put("scriptId", item.scriptId ?: JSONObject.NULL)
            .put("symbol", item.symbol)
            .put("interval", item.interval)
            .put("title", item.title)
            .put("visible", item.visible)
            .put("overlay", item.overlay)
            .put("sortOrder", item.sortOrder)
            .put("createdAt", item.createdAt)
            .put("settings", settings)
            .put("code", if (includeCode) item.code else JSONObject.NULL)
    }

    fun input(spec: PineInputSpec): JSONObject = JSONObject()
        .put("id", spec.id)
        .put("kind", spec.kind.name)
        .put("title", spec.title)
        .put("default", spec.defaultValue)
        .put("options", JSONArray(spec.options))
        .put("min", spec.min ?: JSONObject.NULL)
        .put("max", spec.max ?: JSONObject.NULL)
        .put("step", spec.step ?: JSONObject.NULL)
        .put("group", spec.group)
        .put("tooltip", spec.tooltip)

    fun error(error: PineError): JSONObject = JSONObject()
        .put("line", error.line)
        .put("column", error.column)
        .put("message", error.message ?: "Unknown error")
        .put("hint", error.hint ?: "")
        .put("pretty", error.pretty)

    /**
     * One indicator run: the plots, shapes and table cells a browser needs to draw
     * the study over the candles that came with it.
     */
    fun runResult(result: PineRunResult): JSONObject {
        val drawings = result.drawings
        return JSONObject()
            .put("title", result.title)
            .put("overlay", result.overlay)
            .put("barsEvaluated", result.barsEvaluated)
            .put("elapsedMs", result.elapsedMs)
            .put("warnings", JSONArray(result.warnings))
            .put("inputs", jsonArray(result.inputs, ::input))
            .put(
                "plots",
                jsonArray(drawings.plots) { plot ->
                    JSONObject()
                        .put("title", plot.title)
                        .put("color", color(plot.color))
                        .num("width", plot.width.toDouble())
                        .put("kind", plot.kind.name)
                        .put(
                            "values",
                            JSONArray(plot.values.map { if (it.isFinite()) round6(it) else JSONObject.NULL }),
                        )
                },
            )
            .put(
                "boxes",
                jsonArray(drawings.boxes) { box: PineBox ->
                    JSONObject()
                        .put("leftTime", box.leftTime)
                        .put("rightTime", box.rightTime)
                        .num("top", box.top)
                        .num("bottom", box.bottom)
                        .put("fill", color(box.fillColor))
                        .num("fillAlpha", alpha(box.fillColor))
                        .put("border", color(box.borderColor))
                        .num("borderAlpha", alpha(box.borderColor))
                        .put("borderWidth", box.borderWidth)
                        .put("dashed", box.dashed)
                        .put("extendRight", box.extendRight)
                        .put("text", box.text)
                        .put("textColor", color(box.textColor))
                        .num("textAlpha", alpha(box.textColor))
                },
            )
            .put(
                "labels",
                jsonArray(drawings.labels) { label: PineLabel ->
                    JSONObject()
                        .put("time", label.time)
                        .num("price", label.price)
                        .put("text", label.text)
                        .put("color", color(label.textColor))
                        .put("above", label.above)
                },
            )
            .put(
                "lines",
                jsonArray(drawings.lines) { line: PineLine ->
                    JSONObject()
                        .put("startTime", line.startTime)
                        .num("startPrice", line.startPrice)
                        .put("endTime", line.endTime)
                        .num("endPrice", line.endPrice)
                        .put("color", color(line.color))
                        .num("width", line.width.toDouble())
                        .put("dashed", line.dashed)
                },
            )
            .put(
                "hlines",
                jsonArray(drawings.hlines) { hline ->
                    JSONObject()
                        .num("price", hline.price)
                        .put("color", color(hline.color))
                        .put("dashed", hline.dashed)
                },
            )
            .put("bgcolors", jsonArray(drawings.bgcolors) { bg ->
                JSONObject().put("time", bg.time).put("color", color(bg.color)).num("alpha", alpha(bg.color))
            })
            .put(
                "table",
                drawings.table?.let { table ->
                    JSONObject()
                        .put("position", table.position)
                        .put("columns", table.columns)
                        .put("rows", table.rows)
                        .put("merges", jsonArray(table.merges) { merge ->
                            JSONObject().put("startColumn", merge.startColumn).put("startRow", merge.startRow)
                                .put("endColumn", merge.endColumn).put("endRow", merge.endRow)
                        })
                        .put("border", color(table.borderColor))
                        .num("borderAlpha", alpha(table.borderColor))
                        .put(
                            "cells",
                            jsonArray(table.cells) { cell ->
                                JSONObject()
                                    .put("column", cell.column)
                                    .put("row", cell.row)
                                    .put("text", cell.text)
                                    .put("color", color(cell.textColor))
                                    .put("background", cell.backgroundColor?.let { color(it) } ?: JSONObject.NULL)
                                    .put("backgroundAlpha", cell.backgroundColor?.let { alpha(it) } ?: JSONObject.NULL)
                            },
                        )
                } ?: JSONObject.NULL,
            )
    }

    private fun round6(value: Double): Double = Math.round(value * 1_000_000.0) / 1_000_000.0

    // ----------------------------------------------------------------------- news

    fun event(event: EconEvent): JSONObject = JSONObject()
        .put("id", event.id)
        .put("title", event.title)
        .put("country", event.country)
        .put("time", event.time)
        .put("importance", event.importance)
        .put("actual", event.actual)
        .put("forecast", event.forecast)
        .put("previous", event.previous)
        .put("unit", event.unit)
        .put("period", event.period)

    // ------------------------------------------------------------------- settings

    /**
     * App settings as a browser may see them.
     *
     * Secrets are masked with the same rule the Settings screen uses: an API key or
     * a bot token is never sent over the network, not even to a paired device.
     * A blank field in `PUT /api/settings` means "keep what is stored".
     */
    fun settings(settings: AppSettings): JSONObject {
        val providers = JSONObject()
        settings.providers.forEach { (id, config) ->
            providers.put(
                id,
                JSONObject()
                    .put("id", config.id)
                    .put("model", config.model)
                    .put("baseUrl", config.baseUrl)
                    .put("hasKey", config.apiKey.isNotBlank())
                    .put("apiKey", maskKey(config.apiKey) ?: ""),
            )
        }
        // Named credentials, masked: the list screen needs the names and which
        // one is live, never the secrets.
        val keys = JSONArray()
        settings.keys.forEach { key ->
            keys.put(
                JSONObject()
                    .put("id", key.id)
                    .put("providerId", key.providerId)
                    .put("name", key.name)
                    .put("model", key.model)
                    .put("baseUrl", key.baseUrl)
                    .put("hasKey", key.apiKey.isNotBlank())
                    .put("apiKey", maskKey(key.apiKey) ?: "")
                    .put("active", key.id == settings.activeKey),
            )
        }
        return JSONObject()
            .put("themeMode", settings.themeMode.name)
            .put("uiStyle", settings.uiStyle.name)
            // The custom pair (ThemeMode.CUSTOM): derivation math on both
            // clients turns these two hexes into the full palette.
            .put("themeBackground", settings.themeBackground)
            .put("themeFilled", settings.themeFilled)
            .put("language", "en")
            .put("hiddenPairs", JSONArray(settings.hiddenPairs))
            .put("activeProvider", settings.activeProvider)
            .put("activeKey", settings.activeKey)
            .put("keys", keys)
            .put("providers", providers)
            .put("telegramConfigured", settings.telegramBotToken.isNotBlank())
            .put("telegramBotToken", maskKey(settings.telegramBotToken) ?: "")
            .put("telegramChatId", settings.telegramChatId)
            .put("baleConfigured", settings.baleBotToken.isNotBlank())
            .put("baleBotToken", maskKey(settings.baleBotToken) ?: "")
            .put("baleChatId", settings.baleChatId)
            .put("candleBull", color(settings.candleBull))
            .put("candleBear", color(settings.candleBear))
            .put("candleAppearance", candleAppearanceJson(settings.candleAppearance))
            .put("chartSkin", settings.chartSkin)
            .put("chartBackground", if (settings.chartBackground == 0L) "default" else color(settings.chartBackground))
            .put("drawingKeys", runCatching {
                JSONArray(JSONObject(settings.chartDrawings).keys().asSequence().toList())
            }.getOrDefault(JSONArray()))
    }

    // -------------------------------------------------------------- remote access

    /** A paired device as the phone and the dashboard list it — never the hash. */
    fun device(device: PairedDevice): JSONObject = JSONObject()
        .put("id", device.id)
        .put("name", device.name)
        .put("createdAt", device.createdAt)
        .put("lastSeenAt", device.lastSeenAt)
        .put("lastAddress", device.lastAddress)
        .put("requests", device.requests)

    fun client(client: RemoteClient): JSONObject = JSONObject()
        .put("deviceId", client.deviceId)
        .put("name", client.deviceName)
        .put("address", client.address)
        .put("connectedAt", client.connectedAt)
}
