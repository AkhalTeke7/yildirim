package com.pricealert.dossier.alert

import com.pricealert.dossier.data.local.Candle
import org.json.JSONArray
import org.json.JSONObject

/** Persistent settings and detector checkpoint; invalid data never produces an alert. */
object StructureCodec {
    private fun JSONObject.boolOr(key: String, fallback: Boolean): Boolean {
        if (!has(key) || isNull(key)) return fallback
        val raw = opt(key)
        return when (raw) {
            is Boolean -> raw
            is Number -> raw.toInt() != 0
            is String -> raw.trim().lowercase().let {
                if (it in setOf("true", "1", "yes")) true
                else if (it in setOf("false", "0", "no")) false
                else fallback
            }
            else -> fallback
        }
    }

    fun config(raw: String): StructureConfirmationConfig {
        val o = runCatching { JSONObject(raw) }.getOrElse { JSONObject() }
        return StructureConfirmationConfig(
            enableCandle = o.boolOr("enableCandle", false),
            candleTimeframe = o.optInt("candleTimeframe", 1),
            candlePattern = o.optString("candlePattern", "any"),
            minFvgAtr = o.optDouble("minFvgAtr", 0.0),
            minIfvgAtr = o.optDouble("minIfvgAtr", 0.0),
            zoneRadius = o.optDouble("zoneRadius", 0.0),
            pivotLength = o.optInt("pivotLength", 5),
            displacementLookback = o.optInt("displacementLookback", 10),
            minPivotAtr = o.optDouble("minPivotAtr", 0.75),
            minPivotBars = o.optInt("minPivotBars", 5),
            minBreakAtr = o.optDouble("minBreakAtr", 0.10),
            requireDisplacement = o.boolOr("requireDisplacement", true),
            enableMss = o.boolOr("enableMss", true),
            mssTimeframe = o.optInt("mssTimeframe", 1),
            requireMss5m = o.boolOr("requireMss5m", false),
            requireFvg5m = o.boolOr("requireFvg5m", false),
            enableFvg = o.boolOr("enableFvg", false),
            fvgTimeframe = o.optInt("fvgTimeframe", 1),
            enableIfvg = o.boolOr("enableIfvg", false),
            ifvgTimeframe = o.optInt("ifvgTimeframe", 1),
            enableRsi = o.boolOr("enableRsi", false),
            rsiTimeframe = o.optInt("rsiTimeframe", 1),
            rsiLength = o.optInt("rsiLength", 14),
            rsiBullLevel = o.optDouble("rsiBullLevel", 50.0),
            rsiBearLevel = o.optDouble("rsiBearLevel", 50.0),
        ).normalized()
    }

    fun config(c: StructureConfirmationConfig): String = c.normalized().let {
        JSONObject()
            .put("enableCandle", it.enableCandle)
            .put("candleTimeframe", it.candleTimeframe)
            .put("candlePattern", it.candlePattern)
            .put("minFvgAtr", it.minFvgAtr)
            .put("minIfvgAtr", it.minIfvgAtr)
            .put("zoneRadius", it.zoneRadius)
            .put("pivotLength", it.pivotLength)
            .put("displacementLookback", it.displacementLookback)
            .put("minPivotAtr", it.minPivotAtr)
            .put("minPivotBars", it.minPivotBars)
            .put("minBreakAtr", it.minBreakAtr)
            .put("requireDisplacement", it.requireDisplacement)
            .put("enableMss", it.enableMss)
            .put("mssTimeframe", it.mssTimeframe)
            .put("requireMss5m", it.requireMss5m)
            .put("requireFvg5m", it.requireFvg5m)
            .put("enableFvg", it.enableFvg)
            .put("fvgTimeframe", it.fvgTimeframe)
            .put("enableIfvg", it.enableIfvg)
            .put("ifvgTimeframe", it.ifvgTimeframe)
            .put("enableRsi", it.enableRsi)
            .put("rsiTimeframe", it.rsiTimeframe)
            .put("rsiLength", it.rsiLength)
            .put("rsiBullLevel", it.rsiBullLevel)
            .put("rsiBearLevel", it.rsiBearLevel)
            .toString()
    }

    private fun pivot(p: StructurePivot?): Any = p?.let {
        JSONObject().put("price", it.price).put("index", it.index).put("time", it.time)
    } ?: JSONObject.NULL

    private fun pivot(o: JSONObject?, key: String): StructurePivot? = o?.optJSONObject(key)?.let {
        StructurePivot(it.getDouble("price"), it.getInt("index"), it.getLong("time"))
    }

    fun encode(s: MarketStructureState): String {
        val candles = JSONArray()
        s.recent.forEach { candles.put(JSONArray().put(it.time).put(it.open).put(it.high).put(it.low).put(it.close).put(it.volume)) }
        return JSONObject().put("version", 1).put("trend", s.trend).put("configKey", s.configKey)
            .put("barIndex", s.barIndex).put("lastBarTime", s.lastBarTime)
            .put("high", pivot(s.high)).put("low", pivot(s.low))
            .put("lastHigh", pivot(s.lastAcceptedHigh)).put("lastLow", pivot(s.lastAcceptedLow))
            .put("highSwept", s.highSwept).put("lowSwept", s.lowSwept)
            .put("atr", s.atr).put("atrCount", s.atrCount)
            .put("prevClose", if (s.prevClose.isFinite()) s.prevClose else JSONObject.NULL)
            .put("recent", candles).put("lastBullFvg", s.lastBullFvgIndex)
            .put("lastBearFvg", s.lastBearFvgIndex).toString()
    }

    fun decode(raw: String): MarketStructureState? = runCatching {
        val o = JSONObject(raw)
        require(o.getInt("version") == 1)
        val a = o.getJSONArray("recent")
        require(a.length() <= 101)
        val candles = (0 until a.length()).map { i ->
            val b = a.getJSONArray(i)
            Candle(b.getLong(0), b.getDouble(1), b.getDouble(2), b.getDouble(3), b.getDouble(4), b.getDouble(5))
        }
        MarketStructureState(
            trend = o.getInt("trend"), configKey = o.getString("configKey"),
            barIndex = o.getInt("barIndex"), lastBarTime = o.getLong("lastBarTime"),
            high = pivot(o, "high"), low = pivot(o, "low"),
            lastAcceptedHigh = pivot(o, "lastHigh"), lastAcceptedLow = pivot(o, "lastLow"),
            highSwept = o.getBoolean("highSwept"), lowSwept = o.getBoolean("lowSwept"),
            atr = o.getDouble("atr"), atrCount = o.getInt("atrCount"),
            prevClose = o.optDouble("prevClose", Double.NaN), recent = candles,
            lastBullFvgIndex = o.getInt("lastBullFvg"), lastBearFvgIndex = o.getInt("lastBearFvg"),
        )
    }.getOrNull()
}
