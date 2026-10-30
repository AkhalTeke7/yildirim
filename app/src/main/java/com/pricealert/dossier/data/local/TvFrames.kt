package com.pricealert.dossier.data.local

import org.json.JSONArray
import org.json.JSONObject

/**
 * The socket.io framing TradingView uses, shared by every socket in the app.
 *
 * A message is a sequence of `~m~<length>~m~<payload>` frames; heartbeats are
 * standalone `~h~<id>` strings and must be echoed back verbatim.
 */

/** Wraps a protocol packet in its `~m~` frame. Heartbeats pass through untouched. */
internal fun tvFrame(payload: String): String =
    if (payload.startsWith("~h~")) payload else "~m~${payload.length}~m~$payload"

/** One `{m, p}` packet. */
internal fun tvPacket(method: String, params: JSONArray): String =
    JSONObject().put("m", method).put("p", params).toString()

/** Splits a raw websocket message into payloads (heartbeats kept as-is). */
internal fun unpackTvFrames(raw: String): List<String> {
    val packets = mutableListOf<String>()
    var cursor = 0
    while (cursor < raw.length) {
        if (!raw.startsWith("~m~", cursor)) {
            val heartbeatAt = raw.indexOf("~h~", cursor)
            if (heartbeatAt < 0) break
            var end = heartbeatAt + 3
            while (end < raw.length && (raw[end].isDigit() || raw[end] == '~')) end++
            packets += raw.substring(heartbeatAt, end)
            cursor = end
            continue
        }
        val separator = raw.indexOf("~m~", cursor + 3)
        if (separator < 0) break
        val length = raw.substring(cursor + 3, separator).toIntOrNull() ?: break
        val start = separator + 3
        val end = start + length
        if (end > raw.length) break
        packets += raw.substring(start, end)
        cursor = end
    }
    return packets
}

/**
 * Every bar a TradingView chart packet carries, whatever the series is called.
 * Bars look like `{"i":0,"v":[seconds, open, high, low, close, volume]}`.
 */
internal fun parseTvBars(packet: JSONObject): List<Candle> {
    val payload = packet.optJSONArray("p") ?: return emptyList()
    if (payload.length() < 2) return emptyList()
    val body = payload.optJSONObject(1) ?: return emptyList()
    val bars = ArrayList<Candle>()
    val keys = body.keys()
    while (keys.hasNext()) {
        val series = body.optJSONObject(keys.next()) ?: continue
        val rows = series.optJSONArray("s") ?: continue
        for (index in 0 until rows.length()) {
            val bar = rows.optJSONObject(index) ?: continue
            val values = bar.optJSONArray("v") ?: continue
            if (values.length() < 5) continue
            val seconds = values.optLong(0, 0L)
            if (seconds <= 0L) continue
            val open = values.optDouble(1, Double.NaN)
            val high = values.optDouble(2, Double.NaN)
            val low = values.optDouble(3, Double.NaN)
            val close = values.optDouble(4, Double.NaN)
            if (!open.isFinite() || !high.isFinite() || !low.isFinite() || !close.isFinite()) continue
            val volume = if (values.length() > 5) values.optDouble(5, 0.0) else 0.0
            bars += Candle(
                time = seconds * 1000L,
                open = open,
                high = high,
                low = low,
                close = close,
                volume = if (volume.isFinite()) volume else 0.0,
            )
        }
    }
    return bars
}
