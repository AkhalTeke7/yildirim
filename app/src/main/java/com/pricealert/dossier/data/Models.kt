package com.pricealert.dossier.data

import org.json.JSONObject

/**
 * The family an instrument belongs to.
 *
 * The watchlist and every instrument picker group by it, and the replay catalog
 * (`DukascopyProtocol.Kind`) uses the same five names — one market reads the
 * same whether it is live or being replayed.
 */
enum class PairKind { FX, METAL, INDEX, ENERGY, CRYPTO }

/** Markets exposed by the TradingView quote stream and the pair selector. */
data class PairMeta(
    val pair: String,
    val symbol: String,
    val fixed: Int,
    val step: Double = 0.01,
    /** Half-range for the chart's draggable alert line. */
    val rangePct: Double = 0.015,
    val kind: PairKind = PairKind.FX,
)

private fun fx(base: String, quote: String, fixed: Int = if (quote == "JPY") 3 else 5) =
    PairMeta("$base / $quote", "FX_IDC:$base$quote", fixed, step = if (fixed == 3) 0.001 else 0.00001, rangePct = 0.008)

/** A precious metal on the same Oanda CFD feed gold has always used. */
private fun metal(code: String, label: String, fixed: Int, step: Double, rangePct: Double = 0.02) =
    PairMeta(label, "OANDA:$code", fixed, step = step, rangePct = rangePct, kind = PairKind.METAL)

/** An index CFD, quoted to the contract's own convention rather than a currency's. */
private fun index(code: String, label: String, fixed: Int = 1, rangePct: Double = 0.012) =
    PairMeta(label, "OANDA:$code", fixed, step = if (fixed <= 1) 0.1 else 0.01, rangePct = rangePct, kind = PairKind.INDEX)

/** Energy: TradingView's own continuous contracts (a `TVC:` CFD or a `NYMEX:` future). */
private fun energy(symbol: String, label: String, fixed: Int, rangePct: Double = 0.025) =
    PairMeta(label, symbol, fixed, step = if (fixed >= 3) 0.001 else 0.01, rangePct = rangePct, kind = PairKind.ENERGY)

private fun crypto(pair: String, symbol: String, fixed: Int = 2) =
    PairMeta(pair, symbol, fixed, step = if (fixed <= 2) 0.01 else 0.0001, rangePct = 0.02, kind = PairKind.CRYPTO)

/**
 * The live market list — and it is now the *same* list the backtest catalog serves.
 *
 * The rule: every instrument `DukascopyProtocol.INSTRUMENTS` serves that
 * TradingView also quotes appears here, so the watchlist, the chart picker and
 * the replay archive offer one set of markets instead of three overlapping
 * subsets (a pair that could be backtested but not watched, or watched but not
 * replayed). `tools/tests/check-tracked-catalog-parity.py` fails when the two
 * lists drift.
 *
 * The catalog entries with no honest live symbol stay replay-only on purpose —
 * IBEX 35, FTSE MIB, Swiss 20 and EOS are Dukascopy markets TradingView does not
 * carry, and diesel's nearest TradingView contract is heating oil, which is a
 * different price series; a wrong contract behind a familiar name is worse than
 * a missing live price. They are still one click away in the replay's own
 * instrument picker, marked "replay only".
 *
 * `fixed` is each market's own quoting convention (3 decimals for a JPY pair, 1
 * for an index CFD, 8 for SHIB), and the order below is the order every picker
 * shows: metals, indices, forex, energy, crypto. Gold stays first because it is
 * the default instrument of the alert form and the chart.
 */
val TRACKED_PAIRS = listOf(
    // ---- metals -----------------------------------------------------------
    metal("XAUUSD", "Gold / USD", 2, 0.01, 0.015),
    metal("XAGUSD", "Silver / USD", 3, 0.001),
    metal("XPTUSD", "Platinum / USD", 2, 0.01),
    metal("XPDUSD", "Palladium / USD", 2, 0.01),
    // ---- indices ----------------------------------------------------------
    index("NAS100USD", "NASDAQ / USD", 2, 0.015),
    index("SPX500USD", "S&P 500 / USD", 2, 0.012),
    index("US30USD", "Dow 30 / USD"),
    index("US2000USD", "Russell 2000 / USD"),
    index("DE30EUR", "DAX / EUR"),
    index("FR40EUR", "CAC 40 / EUR"),
    index("UK100GBP", "FTSE 100 / GBP"),
    index("EU50EUR", "Euro Stoxx 50 / EUR"),
    index("JP225USD", "Nikkei 225 / JPY"),
    index("HK33HKD", "Hang Seng / HKD"),
    index("AU200AUD", "ASX 200 / AUD"),
    // ---- forex: majors, crosses and exotics, the catalog's own list --------
    fx("EUR", "USD"), fx("GBP", "USD"), fx("USD", "JPY"), fx("USD", "CHF"),
    fx("USD", "CAD"), fx("AUD", "USD"), fx("NZD", "USD"), fx("EUR", "GBP"),
    fx("EUR", "JPY"), fx("EUR", "CHF"), fx("EUR", "CAD"), fx("EUR", "AUD"),
    fx("EUR", "NZD"), fx("EUR", "SEK"), fx("EUR", "NOK"), fx("EUR", "DKK"),
    fx("EUR", "PLN"), fx("EUR", "CZK"), fx("EUR", "HUF"), fx("EUR", "TRY"),
    fx("GBP", "JPY"), fx("GBP", "CHF"), fx("GBP", "CAD"), fx("GBP", "AUD"),
    fx("GBP", "NZD"), fx("GBP", "SEK"), fx("GBP", "NOK"), fx("AUD", "JPY"),
    fx("AUD", "CHF"), fx("AUD", "CAD"), fx("AUD", "NZD"), fx("AUD", "SGD"),
    fx("CAD", "JPY"), fx("CAD", "CHF"), fx("CAD", "HKD"), fx("CHF", "JPY"),
    fx("CHF", "SEK"), fx("CHF", "NOK"), fx("NZD", "JPY"), fx("NZD", "CHF"),
    fx("NZD", "CAD"), fx("NZD", "SGD"), fx("SGD", "JPY"), fx("TRY", "JPY"),
    fx("USD", "SEK"), fx("USD", "NOK"), fx("USD", "DKK"), fx("USD", "HKD"),
    fx("USD", "SGD"), fx("USD", "MXN"), fx("USD", "ZAR"), fx("USD", "TRY"),
    fx("USD", "PLN"), fx("USD", "HUF"), fx("USD", "CZK"), fx("USD", "ILS"),
    fx("USD", "CNH"), fx("USD", "THB"), fx("ZAR", "JPY"), fx("MXN", "JPY"),
    fx("TRY", "ZAR"), fx("SEK", "NOK"), fx("NOK", "SEK"), fx("HKD", "JPY"),
    fx("SGD", "HKD"), fx("USD", "RUB"),
    // ---- energy -----------------------------------------------------------
    energy("TVC:UKOIL", "Brent crude / USD", 2),
    energy("TVC:USOIL", "WTI crude / USD", 2),
    energy("NYMEX:NG1!", "Natural gas / USD", 3, 0.03),
    // ---- crypto: spot quotes on Coinbase or Bitstamp (no Binance feed) -----
    crypto("BTC / USD", "BITSTAMP:BTCUSD"), crypto("ETH / USD", "BITSTAMP:ETHUSD"),
    crypto("LTC / USD", "BITSTAMP:LTCUSD"), crypto("XRP / USD", "BITSTAMP:XRPUSD"),
    crypto("BCH / USD", "BITSTAMP:BCHUSD"), crypto("ADA / USD", "COINBASE:ADAUSD"),
    crypto("DOT / USD", "COINBASE:DOTUSD"), crypto("SOL / USD", "COINBASE:SOLUSD"),
    crypto("DOGE / USD", "COINBASE:DOGEUSD"), crypto("LINK / USD", "COINBASE:LINKUSD"),
    crypto("XLM / USD", "COINBASE:XLMUSD"), crypto("TRX / USD", "COINBASE:TRXUSD", 4),
    crypto("AVAX / USD", "COINBASE:AVAXUSD"), crypto("UNI / USD", "COINBASE:UNIUSD"),
    crypto("ATOM / USD", "COINBASE:ATOMUSD"), crypto("ETC / USD", "COINBASE:ETCUSD"),
    crypto("SHIB / USD", "COINBASE:SHIBUSD", 8),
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
            val dateStr = listOf("date", "time", "timestamp")
                .map { o.optString(it).trim() }
                .firstOrNull { it.isNotBlank() && it != "null" }.orEmpty()
            val time = runCatching { parseIsoInstant(dateStr) }.getOrNull()
                ?: dateStr.toLongOrNull()?.let { if (it < 100_000_000_000L) it * 1000L else it }
                ?: return null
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
