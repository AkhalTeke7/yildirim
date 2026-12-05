package com.pricealert.dossier.backtest

import com.pricealert.dossier.data.local.Candle
import java.io.ByteArrayInputStream
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneOffset
import java.util.Locale
import kotlin.math.abs
import kotlin.math.pow
import org.tukaani.xz.LZMAInputStream

/**
 * Dukascopy's public datafeed, read the way `dukascopy-node` reads it.
 *
 * This replaces HistData entirely. HistData was a scraped HTML form that served
 * one ASCII M1 file per year (or month), only for the 31 symbols its page lists,
 * and only when a hidden token could be fetched from a portal that regularly
 * changed shape. Dukascopy publishes a plain, cacheable file per instrument and
 * day:
 *
 * ```
 * https://datafeed.dukascopy.com/datafeed/EURUSD/2016/03/15/BID_candles_min_1.bi5
 *                                         code   year ↑↑   ↑ month is 0-based
 * ```
 *
 * The file is LZMA-alone ("bi5") and holds fixed-size records for that UTC day:
 * M1 candles are 24 bytes each — seconds into the day, then open, close, low and
 * high as scaled integers and the volume as a float32, all big-endian:
 *
 * ```
 *   0..3   u32  seconds since 00:00 UTC of the file's day
 *   4..7   i32  open     8..11  close     12..15  low     16..19  high
 *  20..23  f32  volume
 * ```
 *
 * Prices are integers divided by 10^[digits]. [ReplayInstrument.digits] carries
 * the provider's own convention per instrument (5 for a four-decimal FX pair, 3
 * for a JPY pair, and so on); [resolveDigits] re-checks it against the first
 * record so a wrong power of ten is corrected instead of showing 108.74900 for
 * EURUSD.
 */
internal object DukascopyProtocol {
    const val ORIGIN = "https://datafeed.dukascopy.com"
    const val FEED = "$ORIGIN/datafeed"
    const val JETTA_ORIGIN = "https://jetta.dukascopy.com"
    const val JETTA_FEED = "$JETTA_ORIGIN/v1"
    const val CHART_ORIGIN = "https://chart.dukascopy.com"
    const val FREESERV_ORIGIN = "https://freeserv.dukascopy.com"
    const val FREESERV_URL = "$FREESERV_ORIGIN/2.0/index.php"
    const val FREESERV_REFERER =
        "https://freeserv.dukascopy.com/2.0/?path=chart/index&showUI=true&showTabs=true&showParameterToolbar=true&showOfferSide=true&allowInstrumentChange=true&allowPeriodChange=true&allowOfferSideChange=true&showAdditionalToolbar=true&showExportImportWorkspace=true&allowSocialSharing=true&showUndoRedoButtons=true&showDetachButton=true&presentationType=candle&axisX=true&axisY=true&legend=true&timeline=true&showDateSeparators=true&showZoom=true&showScrollButtons=true&showAutoShiftButton=true&crosshair=true&borders=false&freeMode=false&theme=Pastelle&uiColor=%23000&availableInstruments=l%3A&instrument=EUR/USD&period=5&offerSide=BID&timezone=0&live=true&allowPan=true&width=100%25&height=700&adv=popup&lang=en"

    /**
     * An optional cache standing in front of the provider, or null for the provider.
     *
     * Only the host changes: the path a day is asked for is the provider's own
     * (`/datafeed/EURUSD/2016/03/15/BID_candles_min_1.bi5`), so a mirror that keeps
     * the path — a Cloudflare Worker in front of the feed, or this project's own
     * `tools/mirror/` — is a one-line switch and cannot invent candles. Anything
     * that is not an `https://` origin is ignored, so a typo fails over to the
     * provider instead of breaking every download.
     */
    @Volatile
    var mirrorFeed: String? = null

    /** Where [dayUrl] actually points: [mirrorFeed] when it is set and usable. */
    val feed: String
        get() = mirrorFeed
            ?.trim()
            ?.trimEnd('/')
            ?.takeIf { it.startsWith("https://") && it.length > "https://".length }
            ?: FEED

    /** Bytes per M1 candle record, and the two fixed sizes used below. */
    const val RECORD_BYTES = 24
    const val TICK_RECORD_BYTES = 20

    /** Standard LZMA-alone properties byte (lc=3, lp=0, pb=2): every bi5 starts with it. */
    private const val LZMA_PROPERTIES = 0x5D

    private val FIRST = LocalDate.of(2003, 5, 5)
    private val INDEX_FIRST = LocalDate.of(2007, 1, 1)
    private val CRYPTO_FIRST = LocalDate.of(2017, 5, 1)

    /** The broad families the catalog serves; each has its own first day and scale. */
    enum class Kind { FX, METAL, ENERGY, INDEX, CRYPTO }

    /**
     * One replay-able instrument.
     *
     * [liveSymbol] is filled in only when TradingView carries the same market, so
     * a symbol can be both a live chart and a replay. Everything else is
     * replay-only, which is the point: Dukascopy lists far more instruments than
     * the phone's live rail does.
     */
    data class ReplayInstrument(
        val code: String,
        val label: String,
        val liveSymbol: String?,
        val digits: Int,
        val kind: Kind,
        val since: LocalDate,
    )

    private fun fx(base: String, quote: String, live: String? = "FX_IDC:$base$quote"): ReplayInstrument {
        val jpy = quote == "JPY"
        return ReplayInstrument(
            code = "$base$quote",
            label = "$base / $quote",
            liveSymbol = live,
            digits = if (jpy) 3 else 5,
            kind = Kind.FX,
            since = FIRST,
        )
    }

    private fun metal(code: String, label: String, live: String?): ReplayInstrument =
        ReplayInstrument(code, label, live, 3, Kind.METAL, FIRST)

    /**
     * Energy, with the TradingView contract that quotes the same market when one
     * exists: `TVC:` for the two crude CFDs and the `NYMEX:` continuous future for
     * gas. Diesel is deliberately left without one — the nearest TradingView
     * contract is heating oil, a different price series, and a wrong contract
     * behind a familiar name is worse than a replay-only instrument.
     */
    private fun energy(code: String, label: String, live: String? = null): ReplayInstrument =
        ReplayInstrument(code, label, live, 3, Kind.ENERGY, FIRST)

    private fun index(code: String, label: String, live: String?): ReplayInstrument =
        ReplayInstrument(code, label, live, 2, Kind.INDEX, INDEX_FIRST)

    private fun crypto(code: String, label: String, live: String?, since: LocalDate = CRYPTO_FIRST): ReplayInstrument =
        ReplayInstrument(code, label, live, 2, Kind.CRYPTO, since)

    /**
     * Every instrument Dukascopy serves that the replay can honestly rebuild
     * from M1 candles. Stock CFDs are the one family left out: they are
     * thousands of tickers whose M1 files start at their listing day, and the
     * live rail already covers the ones this app tracks.
     *
     * This catalog and the live watchlist (`data.TRACKED_PAIRS`) are two halves
     * of one market list: an instrument with a [liveSymbol] is watched *and*
     * replayable, and one without it is replay-only. The pairing is guarded by
     * `tools/tests/check-tracked-catalog-parity.py`, so a new market is added to
     * both lists or to neither.
     */
    val INSTRUMENTS: List<ReplayInstrument> = listOf(
        // ---- majors -------------------------------------------------------
        fx("EUR", "USD"), fx("GBP", "USD"), fx("USD", "JPY"), fx("USD", "CHF"),
        fx("USD", "CAD"), fx("AUD", "USD"), fx("NZD", "USD"),
        // ---- crosses ------------------------------------------------------
        fx("EUR", "GBP"), fx("EUR", "JPY"), fx("EUR", "CHF"), fx("EUR", "CAD"),
        fx("EUR", "AUD"), fx("EUR", "NZD"), fx("EUR", "SEK"), fx("EUR", "NOK"),
        fx("EUR", "DKK"), fx("EUR", "PLN"), fx("EUR", "CZK"), fx("EUR", "HUF"),
        fx("EUR", "TRY"), fx("GBP", "JPY"), fx("GBP", "CHF"), fx("GBP", "CAD"),
        fx("GBP", "AUD"), fx("GBP", "NZD"), fx("GBP", "SEK"), fx("GBP", "NOK"),
        fx("AUD", "JPY"), fx("AUD", "CHF"), fx("AUD", "CAD"), fx("AUD", "NZD"),
        fx("AUD", "SGD"), fx("CAD", "JPY"), fx("CAD", "CHF"), fx("CAD", "HKD"),
        fx("CHF", "JPY"), fx("CHF", "SEK"), fx("CHF", "NOK"), fx("NZD", "JPY"),
        fx("NZD", "CHF"), fx("NZD", "CAD"), fx("NZD", "SGD"), fx("SGD", "JPY"),
        fx("TRY", "JPY"), fx("USD", "SEK"), fx("USD", "NOK"),
        fx("USD", "DKK"), fx("USD", "HKD"), fx("USD", "SGD"), fx("USD", "MXN"),
        fx("USD", "ZAR"), fx("USD", "TRY"), fx("USD", "PLN"), fx("USD", "HUF"),
        fx("USD", "CZK"), fx("USD", "ILS"), fx("USD", "CNH"), fx("USD", "THB"),
        fx("ZAR", "JPY"), fx("MXN", "JPY"), fx("TRY", "ZAR"), fx("SEK", "NOK"),
        fx("NOK", "SEK"), fx("HKD", "JPY"), fx("SGD", "HKD"), fx("USD", "RUB"),
        // ---- metals -------------------------------------------------------
        metal("XAUUSD", "Gold / USD", "OANDA:XAUUSD"),
        metal("XAGUSD", "Silver / USD", "OANDA:XAGUSD"),
        metal("XPTUSD", "Platinum / USD", "OANDA:XPTUSD"),
        metal("XPDUSD", "Palladium / USD", "OANDA:XPDUSD"),
        // ---- energy -------------------------------------------------------
        energy("BRENTCMDUSD", "Brent crude / USD", "TVC:UKOIL"),
        energy("LIGHTCMDUSD", "WTI crude / USD", "TVC:USOIL"),
        energy("GASCMDUSD", "Natural gas / USD", "NYMEX:NG1!"),
        energy("DIESELCMDUSD", "Diesel / USD"),
        // ---- indices ------------------------------------------------------
        index("USA500IDXUSD", "S&P 500 / USD", "OANDA:SPX500USD"),
        index("USATECHIDXUSD", "Nasdaq 100 / USD", "OANDA:NAS100USD"),
        index("USA30IDXUSD", "Dow 30 / USD", "OANDA:US30USD"),
        index("USARUSSELLIDXUSD", "Russell 2000 / USD", "OANDA:US2000USD"),
        index("DEUIDXEUR", "DAX / EUR", "OANDA:DE30EUR"),
        index("FRAIDXEUR", "CAC 40 / EUR", "OANDA:FR40EUR"),
        index("GBRIDXGBP", "FTSE 100 / GBP", "OANDA:UK100GBP"),
        index("EUSIDXEUR", "Euro Stoxx 50 / EUR", "OANDA:EU50EUR"),
        // Dukascopy-only indices: no TradingView market, so replay-only.
        index("ESPIDXEUR", "IBEX 35 / EUR", null),
        index("ITAIDXEUR", "FTSE MIB / EUR", null),
        index("CHEIDXCHF", "Swiss 20 / CHF", null),
        index("JPNIDXJPY", "Nikkei 225 / JPY", "OANDA:JP225USD"),
        index("HKGIDXHKD", "Hang Seng / HKD", "OANDA:HK33HKD"),
        index("AUSIDXAUD", "ASX 200 / AUD", "OANDA:AU200AUD"),
        // ---- crypto -------------------------------------------------------
        crypto("BTCUSD", "BTC / USD", "BITSTAMP:BTCUSD"),
        crypto("ETHUSD", "ETH / USD", "BITSTAMP:ETHUSD"),
        crypto("LTCUSD", "LTC / USD", "BITSTAMP:LTCUSD"),
        crypto("XRPUSD", "XRP / USD", "BITSTAMP:XRPUSD"),
        crypto("BCHUSD", "BCH / USD", "BITSTAMP:BCHUSD"),
        crypto("ADAUSD", "ADA / USD", "COINBASE:ADAUSD"),
        crypto("DOTUSD", "DOT / USD", "COINBASE:DOTUSD"),
        crypto("SOLUSD", "SOL / USD", "COINBASE:SOLUSD"),
        crypto("DOGEUSD", "DOGE / USD", "COINBASE:DOGEUSD"),
        crypto("LNKUSD", "LINK / USD", "COINBASE:LINKUSD"),
        crypto("XLMUSD", "XLM / USD", "COINBASE:XLMUSD"),
        crypto("TRXUSD", "TRX / USD", "COINBASE:TRXUSD"),
        crypto("AVAXUSD", "AVAX / USD", "COINBASE:AVAXUSD"),
        crypto("UNIUSD", "UNI / USD", "COINBASE:UNIUSD"),
        crypto("ATOMUSD", "ATOM / USD", "COINBASE:ATOMUSD"),
        crypto("ETCUSD", "ETC / USD", "COINBASE:ETCUSD"),
        // Delisted on the exchanges this app quotes: replay-only.
        crypto("EOSUSD", "EOS / USD", null, LocalDate.of(2018, 6, 1)),
        crypto("SHIBUSD", "SHIB / USD", "COINBASE:SHIBUSD", LocalDate.of(2021, 10, 1)),
    )

    private val byCode: Map<String, ReplayInstrument> = INSTRUMENTS.associateBy { it.code }
    private val byLive: Map<String, ReplayInstrument> =
        INSTRUMENTS.mapNotNull { instrument -> instrument.liveSymbol?.let { it.uppercase(Locale.US) to instrument } }.toMap()

    /** True for a code this catalog serves. */
    fun supported(code: String): Boolean = byCode.containsKey(code.uppercase(Locale.US))

    fun instrument(code: String): ReplayInstrument? = byCode[code.uppercase(Locale.US)]

    fun instrumentForLive(liveSymbol: String?): ReplayInstrument? =
        liveSymbol?.let { byLive[it.uppercase(Locale.US)] }

    /** The replay code for a live TradingView symbol, if this provider has it. */
    fun providerSymbol(liveSymbol: String?): String? = instrumentForLive(liveSymbol)?.code

    /**
     * The replay code for either a live symbol (`FX_IDC:EURUSD`, `OANDA:XAUUSD`)
     * or a provider code (`EURUSD`). Replay-only instruments are addressed by
     * their code, so the picker can open any of them without a live rail entry.
     */
    fun resolve(symbol: String?): String? {
        val raw = symbol.orEmpty().trim()
        if (raw.isEmpty()) return null
        return instrumentForLive(raw)?.code ?: byCode[raw.uppercase(Locale.US)]?.code
    }

    /** The URL of one instrument-day of M1 candles. The month is 0-based. */
    fun dayUrl(code: String, day: LocalDate): String {
        val instrument = requireNotNull(instrument(code)) { "Unknown Dukascopy instrument $code" }
        val month = "%02d".format(Locale.US, day.monthValue - 1)
        val dayOfMonth = "%02d".format(Locale.US, day.dayOfMonth)
        return "$FEED/${instrument.code}/${day.year}/$month/$dayOfMonth/BID_candles_min_1.bi5"
    }

    /** The URL of one hour of tick records (`00h_ticks.bi5`..`23h_ticks.bi5`) on the `.bi5` feed. */
    fun hourTicksUrl(code: String, day: LocalDate, hour: Int): String {
        val instrument = requireNotNull(instrument(code)) { "Unknown Dukascopy instrument $code" }
        val month = "%02d".format(Locale.US, day.monthValue - 1)
        val dayOfMonth = "%02d".format(Locale.US, day.dayOfMonth)
        val hourOfDay = "%02d".format(Locale.US, hour.coerceIn(0, 23))
        return "$FEED/${instrument.code}/${day.year}/$month/$dayOfMonth/${hourOfDay}h_ticks.bi5"
    }

    /** Dukascopy's v1/v2 JSON API instrument code (`EUR-USD`, `XAU-USD`, `USA500.IDX-USD`). */
    fun jettaCode(code: String): String = splitInstrumentCode(code, '-')

    /** Dukascopy's live chart JSONP instrument code (`EUR/USD`, `XAU/USD`, `USA500.IDX/USD`). */
    fun freeservCode(code: String): String = splitInstrumentCode(code, '/')

    private fun splitInstrumentCode(code: String, sep: Char): String {
        val upper = code.uppercase(Locale.US)
        return when {
            upper == "XPTUSD" -> "XPT.CMD${sep}USD"
            upper == "XPDUSD" -> "XPD.CMD${sep}USD"
            upper == "USARUSSELLIDXUSD" -> "USSC2000.IDX${sep}USD"
            upper.endsWith("CMDUSD") -> "${upper.removeSuffix("CMDUSD")}.CMD${sep}USD"
            upper.contains("IDX") -> {
                val idx = upper.indexOf("IDX")
                "${upper.substring(0, idx)}.IDX${sep}${upper.substring(idx + 3)}"
            }
            upper.length > 3 -> "${upper.substring(0, upper.length - 3)}$sep${upper.substring(upper.length - 3)}"
            else -> upper
        }
    }

    /**
     * Dukascopy's live chart JSON endpoint (`jetta.dukascopy.com/v1`):
     * completed UTC days use `/{year}/{month}/{day}` (1-based month), while the
     * active UTC day uses `?from={dayStartMs}` so in-progress/forming M1 candles
     * are included too.
     */
    fun jettaDayUrl(code: String, day: LocalDate, today: LocalDate = LocalDate.now(ZoneOffset.UTC)): String {
        val instrument = requireNotNull(instrument(code)) { "Unknown Dukascopy instrument $code" }
        val base = "$JETTA_FEED/candles/minute/${jettaCode(instrument.code)}/BID"
        return if (!day.isBefore(today)) {
            val fromMs = day.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
            "$base?from=$fromMs"
        } else {
            "$base/${day.year}/${day.monthValue}/${day.dayOfMonth}"
        }
    }

    /** Dukascopy's `freeserv` chart JSONP endpoint, which serves historical and forming M1 bars. */
    fun freeservUrl(code: String, fromMs: Long, jsonp: String = "_callbacks____duka"): String {
        val instrument = requireNotNull(instrument(code)) { "Unknown Dukascopy instrument $code" }
        val encoded = java.net.URLEncoder.encode(freeservCode(instrument.code), "UTF-8")
        return "$FREESERV_URL?path=chart%2Fjson3&splits=true&stocks=true&time_direction=N&jsonp=$jsonp&last_update=$fromMs&offer_side=B&instrument=$encoded&interval=1MIN&limit=2000"
    }

    /** The same URL a human can open in a browser, for the probe route. */
    fun dayUrlFor(symbol: String, day: LocalDate): String? = resolve(symbol)?.let { dayUrl(it, day) }

    /** The month label everything in the app sends: six digits, `201603`. */
    fun monthLabel(month: YearMonth): String = "%04d%02d".format(Locale.US, month.year, month.monthValue)

    fun monthLabel(day: LocalDate): String = monthLabel(YearMonth.from(day))

    /**
     * A month label, in either spelling.
     *
     * `YYYYMM` is what this app produces — [monthLabel], `months()` below,
     * `DukascopyDownload.label()` on the phone and `rangeMonths()` in the browser
     * all emit six digits — and `YYYY-MM` is what a hand-written request sends.
     *
     * `YearMonth.parse` only understands the dashed form. The old body handed it
     * the six-digit label *and* demanded `\\d{6}` on the way out, so it could never
     * return anything: the two conditions exclude each other. Every download then
     * died on "Invalid history period 200001", on the phone and from the dashboard,
     * and `isRefreshTarget` was permanently false, so the trailing months were
     * never refreshed either.
     */
    fun parseMonth(label: String): YearMonth? {
        val text = label.trim()
        if (text.matches(Regex("\\d{6}"))) {
            return runCatching {
                YearMonth.of(text.substring(0, 4).toInt(), text.substring(4).toInt())
            }.getOrNull()
        }
        return runCatching { YearMonth.parse(text) }.getOrNull()
    }

    fun parseDay(label: String): LocalDate? =
        runCatching { LocalDate.parse(label) }.getOrNull()?.takeIf { label.matches(Regex("\\d{4}-\\d{2}-\\d{2}")) }

    /** The last complete day: Dukascopy publishes a day once it is over. */
    fun lastCompleteDay(today: LocalDate = LocalDate.now(ZoneOffset.UTC)): LocalDate = today.minusDays(1)

    /**
     * Months worth offering for [code], newest last.
     *
     * The catalog knows the first day the provider has; the end is the last
     * complete day. Asking for a month outside this window is refused instead of
     * silently returning the nearest month that happens to exist — which is what
     * made a 2016 request open on a hard-coded 2024 date.
     */
    fun months(code: String, today: LocalDate = LocalDate.now(ZoneOffset.UTC)): List<String> {
        val instrument = instrument(code) ?: return emptyList()
        val last = lastCompleteDay(today)
        if (last.isBefore(instrument.since)) return emptyList()
        val out = mutableListOf<String>()
        var month = YearMonth.from(instrument.since)
        val end = YearMonth.from(last)
        while (!month.isAfter(end)) {
            out.add(monthLabel(month))
            month = month.plusMonths(1)
        }
        return out
    }

    /** Days of [month] (as `YYYY-MM-DD`) that can hold data: weekdays only. */
    fun daysIn(month: LocalDate): List<LocalDate> {
        val end = month.withDayOfMonth(month.lengthOfMonth())
        val out = mutableListOf<LocalDate>()
        var day = month.withDayOfMonth(1)
        while (!day.isAfter(end)) {
            if (day.dayOfWeek.value <= 5) out.add(day)
            day = day.plusDays(1)
        }
        return out
    }

    /**
     * Trailing months are still being published: they are re-fetched instead of
     * being skipped as "already saved", so the archive reaches the newest complete
     * day instead of freezing at the first download.
     */
    fun isRefreshTarget(label: String, today: YearMonth): Boolean {
        val month = parseMonth(label) ?: return false
        return !month.isBefore(today.minusMonths(TRAILING_REFRESH_MONTHS.toLong())) && !month.isAfter(today)
    }

    /** Months re-fetched on every download, because the provider may add days. */
    const val TRAILING_REFRESH_MONTHS = 2

    /**
     * Decodes one day file into M1 candles.
     *
     * Accepts the LZMA-alone payload Dukascopy serves and, for mirrors that hand
     * the raw records back, an already-decompressed body. Records that cannot be
     * a candle (non-positive prices, a high below the low, a duplicated minute)
     * are dropped rather than guessed at.
     */
    fun decodeDay(payload: ByteArray, instrument: ReplayInstrument, day: LocalDate): List<Candle> {
        if (payload.isEmpty()) return emptyList()
        val firstNonWs = payload.firstOrNull { it != ' '.code.toByte() && it != '\n'.code.toByte() && it != '\r'.code.toByte() && it != '\t'.code.toByte() }
        if (firstNonWs == '{'.code.toByte()) {
            return decodeJettaDay(payload, instrument, day)
        }
        if (firstNonWs == '['.code.toByte() || firstNonWs == '_'.code.toByte()) {
            val dayStart = day.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
            val dayEnd = day.plusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
            return decodeFreeservCandles(payload).filter { it.time in dayStart until dayEnd }
        }
        val raw = decompress(payload)
        if (raw.isEmpty()) return emptyList()
        require(raw.size % RECORD_BYTES == 0) { "Dukascopy day file is not a multiple of $RECORD_BYTES bytes" }
        val records = raw.size / RECORD_BYTES
        val firstClose = readInt(raw, 8)
        val digits = resolveDigits(instrument, firstClose)
        val scale = 10.0.pow(digits)
        val dayStart = day.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        val out = ArrayList<Candle>(records)
        for (index in 0 until records) {
            val at = index * RECORD_BYTES
            val second = readInt(raw, at)
            if (second < 0 || second >= 86_400) continue
            val open = readInt(raw, at + 4) / scale
            val close = readInt(raw, at + 8) / scale
            val low = readInt(raw, at + 12) / scale
            val high = readInt(raw, at + 16) / scale
            if (open <= 0.0 || close <= 0.0 || low <= 0.0 || high <= 0.0) continue
            if (high < low) continue
            // Some instruments publish a bar whose body pokes out of its wick
            // range; clamp instead of storing a chart that cannot be drawn.
            val bodyHigh = maxOf(open, close)
            val bodyLow = minOf(open, close)
            val bar = Candle(
                time = dayStart + second * 1000L,
                open = open,
                high = maxOf(high, bodyHigh),
                low = minOf(low, bodyLow),
                close = close,
                volume = readFloat(raw, at + 20).toDouble(),
            )
            if (out.isNotEmpty() && bar.time <= out.last().time) continue
            out.add(bar)
        }
        return out
    }

    /**
     * Decodes a `jetta.dukascopy.com/v1/candles/minute/...` JSON payload into M1 candles
     * for [day] (both completed UTC days and the active/in-progress UTC day).
     */
    fun decodeJettaDay(payload: ByteArray, instrument: ReplayInstrument, day: LocalDate): List<Candle> {
        val text = payload.toString(Charsets.UTF_8).trim()
        if (text.isEmpty()) return emptyList()
        val json = org.json.JSONObject(text)
        val times = json.optJSONArray("times") ?: throw IllegalArgumentException("Missing times in Dukascopy JSON")
        val count = times.length()
        if (count == 0) return emptyList()
        val opens = json.getJSONArray("opens")
        val highs = json.getJSONArray("highs")
        val lows = json.getJSONArray("lows")
        val closes = json.getJSONArray("closes")
        val volumes = json.getJSONArray("volumes")
        val multiplier = json.getDouble("multiplier")
        val shift = json.optLong("shift", 60_000L)
        require(multiplier > 0.0 && multiplier.isFinite() && shift > 0L) { "Invalid Dukascopy JSON multiplier/shift" }
        var timestamp = json.getLong("timestamp")
        var openUnits = kotlin.math.round(json.getDouble("open") / multiplier).toLong()
        var highUnits = kotlin.math.round(json.getDouble("high") / multiplier).toLong()
        var lowUnits = kotlin.math.round(json.getDouble("low") / multiplier).toLong()
        var closeUnits = kotlin.math.round(json.getDouble("close") / multiplier).toLong()
        val dayStart = day.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        val dayEnd = day.plusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        val decimals = maxOf(instrument.digits, kotlin.math.round(-kotlin.math.log10(multiplier)).toInt()).coerceIn(0, 8)
        val scale = 10.0.pow(decimals)
        val out = ArrayList<Candle>(count)
        for (i in 0 until count) {
            val dt = times.getLong(i)
            timestamp += dt * shift
            openUnits += opens.getLong(i)
            highUnits += highs.getLong(i)
            lowUnits += lows.getLong(i)
            closeUnits += closes.getLong(i)
            if (timestamp < dayStart || timestamp >= dayEnd) continue
            val open = kotlin.math.round(openUnits * multiplier * scale) / scale
            val high = kotlin.math.round(highUnits * multiplier * scale) / scale
            val low = kotlin.math.round(lowUnits * multiplier * scale) / scale
            val close = kotlin.math.round(closeUnits * multiplier * scale) / scale
            val volume = volumes.optDouble(i, 0.0)
            if (!open.isFinite() || !high.isFinite() || !low.isFinite() || !close.isFinite()) continue
            if (open <= 0.0 || close <= 0.0 || low <= 0.0 || high <= 0.0) continue
            if (high < low) continue
            val bodyHigh = maxOf(open, close)
            val bodyLow = minOf(open, close)
            val bar = Candle(
                time = timestamp,
                open = open,
                high = maxOf(high, bodyHigh),
                low = minOf(low, bodyLow),
                close = close,
                volume = if (volume.isFinite() && volume >= 0.0) volume else 0.0,
            )
            if (out.isNotEmpty() && bar.time <= out.last().time) continue
            out.add(bar)
        }
        return out
    }

    /**
     * Decodes a `freeserv.dukascopy.com/2.0/index.php?path=chart/json3` JSONP payload
     * (`_callbacks____duka([[timeMs, open, high, low, close, volume], ...]);`) into M1 candles.
     */
    fun decodeFreeservCandles(payload: ByteArray, jsonp: String = "_callbacks____duka"): List<Candle> {
        var text = payload.toString(Charsets.UTF_8).trim()
        if (text.isEmpty()) return emptyList()
        if (text.startsWith("$jsonp(")) {
            text = text.removePrefix("$jsonp(")
        } else {
            val openParen = text.indexOf('(')
            if (openParen in 1..48 && text.startsWith("_callbacks")) {
                text = text.substring(openParen + 1)
            }
        }
        if (text.endsWith(");")) text = text.removeSuffix(");")
        else if (text.endsWith(")")) text = text.removeSuffix(")")
        text = text.trim()
        if (text.isEmpty() || text == "null") return emptyList()
        val arr = org.json.JSONArray(text)
        val out = ArrayList<Candle>(arr.length())
        for (i in 0 until arr.length()) {
            val row = arr.optJSONArray(i) ?: continue
            if (row.length() < 5) continue
            val time = row.optLong(0, -1L)
            val open = row.optDouble(1, Double.NaN)
            val high = row.optDouble(2, Double.NaN)
            val low = row.optDouble(3, Double.NaN)
            val close = row.optDouble(4, Double.NaN)
            val volume = row.optDouble(5, 0.0)
            if (time <= 0L || !open.isFinite() || !high.isFinite() || !low.isFinite() || !close.isFinite()) continue
            if (open <= 0.0 || close <= 0.0 || low <= 0.0 || high <= 0.0 || high < low) continue
            val bodyHigh = maxOf(open, close)
            val bodyLow = minOf(open, close)
            val bar = Candle(
                time = time,
                open = open,
                high = maxOf(high, bodyHigh),
                low = minOf(low, bodyLow),
                close = close,
                volume = if (volume.isFinite() && volume >= 0.0) volume else 0.0,
            )
            if (out.isNotEmpty() && bar.time <= out.last().time) continue
            out.add(bar)
        }
        return out
    }

    /**
     * Decodes one `.bi5` hourly tick file (`{HH}h_ticks.bi5`, 20-byte records) into M1 candles
     * for [day] and [hour] (`0..23` UTC).
     */
    fun decodeHourTicks(payload: ByteArray, instrument: ReplayInstrument, day: LocalDate, hour: Int): List<Candle> {
        val raw = decompress(payload)
        if (raw.isEmpty() || raw.size % TICK_RECORD_BYTES != 0) return emptyList()
        val records = raw.size / TICK_RECORD_BYTES
        if (records == 0) return emptyList()
        val firstBid = readInt(raw, 8)
        val digits = resolveDigits(instrument, firstBid)
        val scale = 10.0.pow(digits)
        val hourStartMs = day.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli() + hour.coerceIn(0, 23) * 3_600_000L
        val out = ArrayList<Candle>(60)
        var currentMinuteMs = -1L
        var open = 0.0
        var high = 0.0
        var low = 0.0
        var close = 0.0
        var volume = 0.0
        for (index in 0 until records) {
            val at = index * TICK_RECORD_BYTES
            val msOffset = readInt(raw, at)
            if (msOffset < 0 || msOffset >= 3_600_000) continue
            val bid = readInt(raw, at + 8) / scale
            if (!bid.isFinite() || bid <= 0.0) continue
            val bidVol = readFloat(raw, at + 16).toDouble().let { if (it.isFinite() && it >= 0.0) it else 0.0 }
            val minuteMs = hourStartMs + (msOffset / 60_000) * 60_000L
            if (minuteMs != currentMinuteMs) {
                if (currentMinuteMs >= 0L) {
                    out.add(Candle(currentMinuteMs, open, high, low, close, volume))
                }
                currentMinuteMs = minuteMs
                open = bid
                high = bid
                low = bid
                close = bid
                volume = bidVol
            } else {
                if (bid > high) high = bid
                if (bid < low) low = bid
                close = bid
                volume += bidVol
            }
        }
        if (currentMinuteMs >= 0L) {
            out.add(Candle(currentMinuteMs, open, high, low, close, volume))
        }
        return out
    }

    private fun decompress(payload: ByteArray): ByteArray {
        if (payload.isEmpty()) return payload
        val compressed = (payload[0].toInt() and 0xFF) == LZMA_PROPERTIES
        if (!compressed) return payload
        LZMAInputStream(ByteArrayInputStream(payload)).use { input ->
            val out = java.io.ByteArrayOutputStream(maxOf(payload.size * 4, 8_192))
            val buffer = ByteArray(16_384)
            while (true) {
                val n = input.read(buffer)
                if (n < 0) break
                out.write(buffer, 0, n)
                require(out.size() <= 8_000_000) { "Dukascopy day file is implausibly large" }
            }
            return out.toByteArray()
        }
    }

    /**
     * The provider's decimal convention, checked against the data.
     *
     * A whole day is one series, so one power of ten has to fit all of it. If the
     * decoded close is off by a factor of 100 or more the scale is shifted — a
     * wrong convention shows 108.7 as `1.087` or `1087.0`, and both are outside
     * the plausible band by that much.
     */
    fun resolveDigits(instrument: ReplayInstrument, rawClose: Int): Int {
        var digits = instrument.digits
        var value = rawClose / 10.0.pow(digits)
        val (low, high) = plausible(instrument)
        var guard = 0
        while (guard < 6) {
            if (!value.isFinite()) return digits
            if (value >= low && value <= high) return digits
            if (abs(value) > high) { digits += 1; value /= 10.0 } else { digits -= 1; value *= 10.0 }
            guard += 1
        }
        return instrument.digits
    }

    /** Wide, per-family price bands: they catch powers of ten, not market moves. */
    private fun plausible(instrument: ReplayInstrument): Pair<Double, Double> = when (instrument.kind) {
        Kind.FX -> 0.02 to 400.0
        Kind.METAL -> 2.0 to 20_000.0
        Kind.ENERGY -> 0.2 to 400.0
        Kind.INDEX -> 100.0 to 100_000.0
        Kind.CRYPTO -> 0.00001 to 500_000.0
    }

    private fun readInt(bytes: ByteArray, at: Int): Int =
        ((bytes[at].toInt() and 0xFF) shl 24) or
            ((bytes[at + 1].toInt() and 0xFF) shl 16) or
            ((bytes[at + 2].toInt() and 0xFF) shl 8) or
            (bytes[at + 3].toInt() and 0xFF)

    private fun readFloat(bytes: ByteArray, at: Int): Float = Float.fromBits(readInt(bytes, at))
}
