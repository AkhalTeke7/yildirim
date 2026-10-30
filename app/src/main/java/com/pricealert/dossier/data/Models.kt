package com.pricealert.dossier.data

import org.json.JSONObject

/** Markets exposed by the TradingView quote stream and the pair selector. */
data class PairMeta(
    val pair: String,
    val symbol: String,
    val fixed: Int,
    val step: Double = 0.01,
    /** Half-range for the chart's draggable alert line. */
    val rangePct: Double = 0.015,
)

private fun fx(base: String, quote: String, fixed: Int = if (quote == "JPY") 3 else 5) =
    PairMeta("$base / $quote", "FX_IDC:$base$quote", fixed, step = if (fixed == 3) 0.001 else 0.00001, rangePct = 0.008)

private fun crypto(pair: String, symbol: String, fixed: Int = 2) =
    PairMeta(pair, symbol, fixed, step = if (fixed <= 2) 0.01 else 0.0001, rangePct = 0.02)

val TRACKED_PAIRS = listOf(
    PairMeta("Gold / USD", "OANDA:XAUUSD", 2, step = 0.01, rangePct = 0.015),
    PairMeta("NASDAQ / USD", "OANDA:NAS100USD", 2, step = 0.01, rangePct = 0.015),
    PairMeta("S&P 500 / USD", "OANDA:SPX500USD", 2, step = 0.01, rangePct = 0.012),
    // Major and common cross forex pairs (all symbols are TradingView market IDs).
    fx("EUR", "USD"), fx("GBP", "USD"), fx("USD", "JPY"), fx("USD", "CHF"),
    fx("USD", "CAD"), fx("AUD", "USD"), fx("NZD", "USD"), fx("EUR", "GBP"),
    fx("EUR", "JPY"), fx("EUR", "CHF"), fx("EUR", "CAD"), fx("EUR", "AUD"),
    fx("EUR", "NZD"), fx("GBP", "JPY"), fx("GBP", "CHF"), fx("GBP", "CAD"),
    fx("GBP", "AUD"), fx("GBP", "NZD"), fx("AUD", "JPY"), fx("AUD", "CHF"),
    fx("AUD", "CAD"), fx("AUD", "NZD"), fx("NZD", "JPY"), fx("NZD", "CHF"),
    fx("NZD", "CAD"), fx("CAD", "JPY"), fx("CAD", "CHF"), fx("CHF", "JPY"),
    // Spot quotes from TradingView symbols on Coinbase or Bitstamp (no Binance feed).
    crypto("BTC / USD", "BITSTAMP:BTCUSD"),
    crypto("ETH / USD", "BITSTAMP:ETHUSD"),
    crypto("SOL / USD", "COINBASE:SOLUSD"),
    crypto("XRP / USD", "BITSTAMP:XRPUSD"),
    crypto("ADA / USD", "COINBASE:ADAUSD"),
    crypto("DOGE / USD", "COINBASE:DOGEUSD"),
    crypto("AVAX / USD", "COINBASE:AVAXUSD"),
    crypto("LINK / USD", "COINBASE:LINKUSD"),
    crypto("DOT / USD", "COINBASE:DOTUSD"),
    crypto("LTC / USD", "BITSTAMP:LTCUSD"),
    crypto("BCH / USD", "BITSTAMP:BCHUSD"),
    crypto("XLM / USD", "COINBASE:XLMUSD"),
    crypto("SHIB / USD", "COINBASE:SHIBUSD", 8),
    crypto("ATOM / USD", "COINBASE:ATOMUSD"),
    crypto("UNI / USD", "COINBASE:UNIUSD"),
    crypto("ETC / USD", "COINBASE:ETCUSD"),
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
    val period: String = "",
) {
    companion object {
        fun parse(o: JSONObject): EconEvent? {
            val dateStr = o.optString("date")
<<<<<<< HEAD
            val time = runCatching { parseIsoInstant(dateStr) }.getOrNull() ?: return null
=======
            val time = runCatching { parseIsoInstant(dateStr) }.getOrNull()
                ?: dateStr.toLongOrNull()?.let { if (it < 100_000_000_000L) it * 1000L else it }
                ?: return null
>>>>>>> f78e222c67aeb09e84429e3f5b0ab5e2be289ddb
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
                period = o.optString("period"),
            )
        }

        private fun String.ifNull(): String = if (this == "null") "" else this
    }
}

<<<<<<< HEAD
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
=======
/**
 * ISO-8601 parser without java.time Instant (kept explicit for API 26 parity).
 *
 * It honours every suffix the calendar feeds actually return — `Z`, `+02:00`,
 * `-0400`, or no offset at all — so an event can never drift into the wrong
 * day because a numeric offset was silently ignored. Fractional seconds are
 * accepted with any number of digits.
 */
internal fun parseIsoInstant(iso: String): Long {
    val text = iso.trim()
    require(text.length >= 10) { "Not an ISO-8601 timestamp: $iso" }
    val datePart = text.substring(0, 10)
    var rest = text.substring(10)
    if (rest.startsWith("T") || rest.startsWith("t") || rest.startsWith(" ")) rest = rest.substring(1)

    // Split the clock from its zone suffix ("Z", "+03:30", "-0400", "").
    var clock = rest
    var zone = ""
    val zAt = rest.indexOfFirst { it == 'Z' || it == 'z' }
    if (zAt >= 0) {
        clock = rest.substring(0, zAt)
        zone = "Z"
    } else {
        val plusAt = rest.indexOf('+')
        val minusAt = rest.lastIndexOf('-')
        val at = if (plusAt >= 0) plusAt else minusAt
        if (at >= 0) {
            clock = rest.substring(0, at)
            zone = rest.substring(at)
        }
    }

    val (y, mo, d) = datePart.split("-").map { it.toInt() }
    val clockParts = clock.substringBefore('.').split(":")
    val h = clockParts.getOrNull(0)?.toIntOrNull() ?: 0
    val mi = clockParts.getOrNull(1)?.toIntOrNull() ?: 0
    val s = clockParts.getOrNull(2)?.toIntOrNull() ?: 0
    val millis = clock.substringAfter('.', "").take(3).padEnd(3, '0').toIntOrNull() ?: 0

    val cal = java.util.Calendar.getInstance(java.util.TimeZone.getTimeZone("UTC"))
    cal.clear()
    cal.set(y, mo - 1, d, h, mi, s)
    cal.set(java.util.Calendar.MILLISECOND, millis)
    // Local time = UTC + offset, therefore UTC = local - offset.
    return cal.timeInMillis - zoneOffsetMillis(zone)
}

/** "+03:30" / "-0400" / "Z" / "" -> offset in milliseconds. */
private fun zoneOffsetMillis(zone: String): Long {
    val trimmed = zone.trim()
    if (trimmed.isEmpty() || trimmed.equals("Z", true)) return 0L
    val sign = if (trimmed.startsWith("-")) -1 else 1
    val digits = trimmed.dropWhile { it == '+' || it == '-' }.filter { it.isDigit() }
    if (digits.length < 2) return 0L
    val hours = digits.take(2).toIntOrNull() ?: 0
    val minutes = digits.drop(2).take(2).toIntOrNull() ?: 0
    return sign * (hours * 60L + minutes) * 60_000L
>>>>>>> f78e222c67aeb09e84429e3f5b0ab5e2be289ddb
}

/** Persian/Arabic digits and separators -> plain ASCII number string. */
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
