package com.pricealert.dossier.data

import org.json.JSONObject

/** The six tracked markets, identical to PAIR_META in main.html. */
data class PairMeta(
    val pair: String,
    val symbol: String,
    val fixed: Int,
    val step: Double = 0.01,
    /** Half-range of the drag-line chart overlay, same values as main.html PAIR_META. */
    val rangePct: Double = 0.015,
)

val TRACKED_PAIRS = listOf(
    PairMeta("Gold / USD", "OANDA:XAUUSD", 2, step = 0.01, rangePct = 0.015),
    PairMeta("EUR / USD", "FX_IDC:EURUSD", 5, step = 0.00001, rangePct = 0.008),
    PairMeta("BTC / USD", "BITSTAMP:BTCUSD", 2, step = 1.0, rangePct = 0.02),
    PairMeta("GBP / USD", "FX_IDC:GBPUSD", 5, step = 0.00001, rangePct = 0.008),
    PairMeta("NASDAQ / USD", "OANDA:NAS100USD", 2, step = 0.01, rangePct = 0.015),
    PairMeta("S&P 500 / USD", "OANDA:SPX500USD", 2, step = 0.01, rangePct = 0.012),
)

data class PriceQuote(val symbol: String, val price: Double, val change: Double, val display: String)

data class EconEvent(
    val id: String,
    val title: String,
    val country: String,
    val time: Long,
    val importance: Int,
    val actual: String,
    val forecast: String,
    val previous: String,
    val unit: String,
) {
    companion object {
        fun parse(o: JSONObject): EconEvent? {
            val dateStr = o.optString("date")
            val time = runCatching { parseIsoInstant(dateStr) }.getOrNull() ?: return null
            return EconEvent(
                id = o.optString("id", dateStr + o.optString("title")),
                title = o.optString("title", o.optString("indicator", "Event")),
                country = o.optString("country"),
                time = time,
                importance = o.optInt("importance", 0),
                actual = o.optString("actual", o.optString("actualRaw")).ifNull(),
                forecast = o.optString("forecast", o.optString("forecastRaw")).ifNull(),
                previous = o.optString("previous", o.optString("previousRaw")).ifNull(),
                unit = o.optString("unit"),
            )
        }

        private fun String.ifNull(): String = if (this == "null") "" else this
    }
}

/** ISO-8601 parser without java.time Instant (kept explicit for API 26 parity). */
internal fun parseIsoInstant(iso: String): Long {
    val clean = iso.replace("Z", "+00:00")
    val noZone = clean.substringBefore('+')
    val datePart = noZone.substringBefore('T')
    val timePart = noZone.substringAfter('T', "00:00:00").substringBefore('.')
    val (y, mo, d) = datePart.split("-").map { it.toInt() }
    val parts = timePart.split(":")
    val h = parts.getOrNull(0)?.toIntOrNull() ?: 0
    val mi = parts.getOrNull(1)?.toIntOrNull() ?: 0
    val s = parts.getOrNull(2)?.toIntOrNull() ?: 0
    val cal = java.util.Calendar.getInstance(java.util.TimeZone.getTimeZone("UTC"))
    cal.clear()
    cal.set(y, mo - 1, d, h, mi, s)
    return cal.timeInMillis
}

/** Persian/Arabic digits and separators -> plain ASCII number string, like normalizeNumberString(). */
fun normalizeNumber(raw: String): String = raw
    .map { ch ->
        when (ch) {
            in '۰'..'۹' -> ('0' + (ch - '۰'))
            in '٠'..'٩' -> ('0' + (ch - '٠'))
            '٫' -> '.'
            ',', '٬', ' ' -> ""
            else -> ch
        }
    }
    .joinToString("")
