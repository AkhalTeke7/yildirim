package com.pricealert.dossier.backtest

import com.pricealert.dossier.data.local.Candle
import java.io.InputStream
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.ResolverStyle
import java.util.Locale
import java.util.zip.ZipInputStream

/** HistData's public HTML flow is not a stable API. No TradingView data is changed. */
internal object HistDataProtocol {
    private val symbols = setOf("EURUSD", "GBPUSD", "USDJPY", "USDCHF", "USDCAD", "AUDUSD", "NZDUSD", "EURGBP", "EURJPY", "EURCHF", "EURCAD", "EURAUD", "EURNZD", "GBPJPY", "GBPCHF", "GBPCAD", "GBPAUD", "GBPNZD", "AUDJPY", "AUDCHF", "AUDCAD", "AUDNZD", "NZDJPY", "NZDCHF", "NZDCAD", "CADJPY", "CADCHF", "CHFJPY", "XAUUSD", "NSXUSD", "SPXUSD")
    private val attribute = Regex("""([a-zA-Z][a-zA-Z0-9_-]*)\s*=\s*(['\"])(.*?)\2""", setOf(RegexOption.DOT_MATCHES_ALL))
    private val inputs = Regex("""<input\b[^>]*>""", RegexOption.IGNORE_CASE)
    private val forms = Regex("""<form\b([^>]*)>(.*?)</form\s*>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
    /** Exact divisors for the fractional digits, so no `pow`/`String` round-trip. */
    private val POWERS_OF_TEN = doubleArrayOf(
        1.0, 1e1, 1e2, 1e3, 1e4, 1e5, 1e6, 1e7, 1e8,
        1e9, 1e10, 1e11, 1e12, 1e13, 1e14, 1e15, 1e16, 1e17,
    )
    private val csvName = Regex("""DAT_(?:ASCII|NT)_([A-Z]{6})_M1_(\d{4}(?:\d{2})?)\.csv""", RegexOption.IGNORE_CASE)

    fun supported(symbol: String): Boolean = symbol in symbols

    /** Indices use provider-specific CFDs and are clearly labelled as different feeds. */
    fun providerSymbol(liveSymbol: String): String? {
        val code = when (liveSymbol) {
            "OANDA:NAS100USD" -> "NSXUSD"
            "OANDA:SPX500USD" -> "SPXUSD"
            "OANDA:XAUUSD" -> "XAUUSD"
            else -> if (liveSymbol.startsWith("FX_IDC:")) liveSymbol.substringAfter(':') else return null
        }
        return code.takeIf(::supported)
    }

    /** Periods listed for this exact symbol; do not manufacture missing years. */
    fun periods(html: String, symbol: String): List<String> {
        require(supported(symbol))
        val link = Regex("""/download-free-forex-historical-data/\?/ascii/1-minute-bar-quotes/${symbol.lowercase(Locale.US)}/(\d{4})(?:/(\d{1,2}))?(?=[\"'?#])""", RegexOption.IGNORE_CASE)
        val result = link.findAll(html).map { m ->
            val year = m.groupValues[1].toInt()
            val month = m.groupValues[2].takeIf { it.isNotEmpty() }?.toInt()
            require(year in 1900..2100 && (month == null || month in 1..12))
            if (month == null) "$year" else "%04d%02d".format(Locale.US, year, month)
        }.distinct().sorted().toList()
        require(result.isNotEmpty()) { "No HistData periods found; site layout may have changed" }
        return result
    }

    /** The upstream client's catalog gives the first available month per symbol. */
    fun catalogStart(html: String, symbol: String): java.time.YearMonth {
        require(supported(symbol))
        val row = Regex("""<a\b[^>]*href=[\"'](/download-free-forex-historical-data/\?/ascii/1-minute-bar-quotes/([A-Za-z0-9]+))[\"'][^>]*>.*?</a\s*>\s*<br\s*/?>\s*\(([^)]+)\)""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
        val matches = row.findAll(html).filter { it.groupValues[2].equals(symbol, true) }.toList()
        require(matches.size == 1) { "HistData catalog has no unique start date for $symbol" }
        val formatter = java.time.format.DateTimeFormatterBuilder().parseCaseInsensitive().appendPattern("uuuu/MMMM").toFormatter(Locale.US)
        return try { java.time.YearMonth.parse(matches.single().groupValues[3].trim(), formatter) }
        catch (_: java.time.DateTimeException) { throw IllegalArgumentException("Invalid HistData catalog date for $symbol") }
    }

    /** Historical full years, then months in the current year, as in histdata-fetcher. */
    fun plannedPeriods(start: java.time.YearMonth, today: java.time.LocalDate): List<String> {
        val from = maxOf(start, java.time.YearMonth.of(2000, 1))
        val last = java.time.YearMonth.from(today)
        require(from <= last) { "No HistData periods available yet" }
        val periods = mutableListOf<String>()
        for (year in from.year until last.year) periods.add(year.toString())
        val firstMonth = if (from.year == last.year) from.monthValue else 1
        for (month in firstMonth..last.monthValue) periods.add("%04d%02d".format(Locale.US, last.year, month))
        return periods
    }

    private fun attributes(tag: String): Map<String, String> = attribute.findAll(tag).associate { match ->
        match.groupValues[1].lowercase(Locale.US) to match.groupValues[3].replace("&amp;", "&").replace("&quot;", "\"").replace("&#39;", "'")
    }

    /** Only accept the download form, not the similarly named status form. */
    fun downloadFields(html: String, symbol: String, period: String): Map<String, String> {
        require(supported(symbol) && period.matches(Regex("\\d{4}(?:\\d{2})?")))
        val form = forms.findAll(html).singleOrNull { attributes(it.groupValues[1])["id"] == "file_down" }
            ?: throw HistDataPeriodUnavailable("HistData download form missing or ambiguous for $period")
        val fields = inputs.findAll(form.groupValues[2]).map { attributes(it.value) }
            .mapNotNull { a -> a["name"]?.let { it to a["value"].orEmpty() } }.toList()
        val required = listOf("tk", "date", "datemonth", "platform", "timeframe", "fxpair")
        require(required.all { name -> fields.count { it.first == name } == 1 }) { "Invalid download form" }
        val selected = fields.filter { it.first in required }.toMap()
        require(selected.getValue("tk").isNotBlank() && selected.getValue("tk").length <= 256)
        require(selected["date"] == period.take(4) && selected["datemonth"] == period)
        require(selected["platform"]?.equals("ASCII", true) == true && selected["timeframe"]?.equals("M1", true) == true)
        require(selected["fxpair"]?.equals(symbol, true) == true) { "Unexpected symbol in download form" }
        return selected
    }

    /** Stream and validate a single M1 CSV. Caller controls transaction/rollback. */
    /**
     * `YYYYMMDD HHMMSS` at [at] → epoch millis in HistData's fixed UTC−5.
     *
     * Parsing the digits directly replaces a `LocalDateTime.parse` with a
     * formatter per row; the civil-time conversion is Howard Hinnant's
     * `days_from_civil`, exact for every year in the archive.
     */
    private fun stampToEpochMillis(line: ByteArray, at: Int): Long {
        fun digits(from: Int, count: Int): Int {
            var value = 0
            for (index in 0 until count) value = value * 10 + (line[at + from + index].toInt() - '0'.code)
            return value
        }
        val year = digits(0, 4)
        val month = digits(4, 2)
        val day = digits(6, 2)
        val hour = digits(9, 2)
        val minute = digits(11, 2)
        val second = digits(13, 2)
        require(month in 1..12 && day in 1..31 && hour in 0..23 && minute in 0..59 && second == 0) { "Not a minute bar" }
        // days_from_civil, with March as the first month so leap days land at the end.
        val y = if (month <= 2) year - 1 else year
        val era = (if (y >= 0) y else y - 399) / 400
        val yearOfEra = y - era * 400
        val dayOfYear = (153 * (if (month > 2) month - 3 else month + 9) + 2) / 5 + day - 1
        val dayOfEra = yearOfEra * 365 + yearOfEra / 4 - yearOfEra / 100 + dayOfYear
        val days = era * 146_097L + dayOfEra - 719_468L
        // HistData stamps are fixed UTC−5 regardless of DST; the archive has no zone.
        val seconds = days * 86_400L + hour * 3_600L + minute * 60L + 5 * 3_600L
        return seconds * 1_000L
    }

    /**
     * Recent stamps remembered for repeat detection. A repeated minute sits close
     * to the row that introduces it — HistData's two yearly clock edges repeat one
     * hour — so a small ring is enough and no per-row set of hundreds of
     * thousands of timestamps is needed.
     */
    private const val REPEAT_WINDOW = 512

    /**
     * Streams one archive, validating and emitting M1 rows in published order.
     *
     * HistData's free archives are not clean: the provider stamps every row in
     * fixed UTC−5 while the quoted market follows its own clock, so at the two
     * yearly clock edges a minute is published twice and a small block steps
     * back. Aborting the whole period on that (the old rule) is why "Duplicate or
     * out-of-order candle" turned real years into undownloadable ones. The rules
     * now are:
     *
     *  - a stamp already seen in this archive keeps its **first** published row;
     *    the repeat is skipped and counted ([repeats]), so the period still
     *    imports and a conflicting repeat never trips the store's trigger;
     *  - a stamp that is merely out of order is real history and still emitted —
     *    the store is keyed by `(symbol,time)` and reads back in time order.
     */
    fun readArchive(
        stream: InputStream,
        symbol: String,
        period: String,
        progress: (Int) -> Unit = {},
        repeats: (Int) -> Unit = {},
        emit: (Candle) -> Unit,
    ): Int {
        require(supported(symbol) && period.matches(Regex("\\d{4}(?:\\d{2})?")))
        var found = false
        var count = 0
        var rows = 0
        var repeatedRows = 0
        // Newest stamp emitted so far, and the ring that recognises repeats.
        var previous = Long.MIN_VALUE
        val recent = LongArray(REPEAT_WINDOW)
        var recentAt = 0
        ZipInputStream(stream).use { zip ->
            var entryCount = 0
            while (true) {
                val entry = zip.nextEntry ?: break
                require(++entryCount <= 10) { "Too many archive entries" }
                val name = entry.name.substringAfterLast('/').substringAfterLast('\\')
                val match = csvName.matchEntire(name)
                if (match != null) {
                    require(!found && match.groupValues[1].equals(symbol, true) && match.groupValues[2] == period) { "Archive symbol or period mismatch" }
                    found = true
                    // A month of M1 is ~30 000 rows and a year ~370 000, so this
                    // loop is the real import cost. The archive is read in 64 KB
                    // blocks (never one `read()` per byte) and each row is parsed
                    // in place: no String, no split, no LocalDateTime per row.
                    // Bounded reads keep a damaged archive from inflating forever.
                    val block = ByteArray(64 * 1024)
                    val line = ByteArray(256)
                    // One timestamp plus five numbers: open, high, low, close, volume.
                    val fields = DoubleArray(5)
                    var fill = 0
                    var blockAt = 0
                    var eof = false
                    while (true) {
                        var length = 0
                        // Collect one line, refilling the block as it runs out.
                        while (true) {
                            if (blockAt >= fill) {
                                fill = zip.read(block)
                                blockAt = 0
                                if (fill < 0) { fill = 0; eof = true; break }
                            }
                            val character = block[blockAt++].toInt()
                            if (character == '\n'.code) break
                            if (character != '\r'.code) {
                                require(length < line.size) { "Oversized historical row" }
                                line[length++] = character.toByte()
                            }
                        }
                        if (length == 0) { if (eof) break else continue }
                        require(++rows <= 530_000) { "Invalid or oversized M1 data" }
                        // "YYYYMMDD HHMMSS;open;high;low;close;volume"
                        var at = if (length >= 3 && line[0] == 0xEF.toByte() && line[1] == 0xBB.toByte() && line[2] == 0xBF.toByte()) 3 else 0
                        val stampAt = at
                        require(length - at >= 24) { "Invalid historical row" }
                        for (index in 0..13) if (index != 8) require(line[at + index] in '0'.code.toByte()..'9'.code.toByte()) { "Invalid historical row" }
                        require(line[at + 8] == ' '.code.toByte() || line[at + 8] == 'T'.code.toByte()) { "Invalid historical row" }
                        require(String(line, at, 4, Charsets.US_ASCII) == period.take(4)) { "Invalid historical row" }
                        if (period.length == 6) require(String(line, at + 4, 2, Charsets.US_ASCII) == period.takeLast(2)) { "Invalid historical row" }
                        require(line[at + 15] == ';'.code.toByte()) { "Invalid historical row" }
                        var field = 0
                        at += 16
                        while (field < 5) {
                            require(at < length) { "Invalid historical row" }
                            var negative = false
                            if (line[at] == '-'.code.toByte()) { negative = true; at++ }
                            // Prices carry a decimal point ("1.07650"). The digits are
                            // accumulated as an exact integer mantissa and divided by
                            // its power of ten once, which is the same operation
                            // `Double.parseDouble` performs — without the String.
                            var mantissa = 0L
                            var digits = 0
                            var scale = 0
                            var seenPoint = false
                            while (at < length && line[at] != ';'.code.toByte()) {
                                val character = line[at]
                                if (character == '.'.code.toByte()) {
                                    require(!seenPoint) { "Invalid historical row" }
                                    seenPoint = true
                                } else {
                                    val digit = character.toInt() - '0'.code
                                    require(digit in 0..9 && digits < 17) { "Invalid historical row" }
                                    mantissa = mantissa * 10 + digit
                                    digits++
                                    if (seenPoint) scale++
                                }
                                at++
                            }
                            require(digits in 1..17) { "Invalid historical row" }
                            var value = mantissa.toDouble()
                            if (scale > 0) value /= POWERS_OF_TEN[scale.coerceAtMost(17)]
                            fields[field++] = if (negative) -value else value
                            // Every field but the last must be followed by ';'.
                            require(at < length || field == 5) { "Invalid historical row" }
                            at++
                        }
                        val time = stampToEpochMillis(line, stampAt)
                        // A repeated or backward minute no longer aborts the period
                        // (see [readArchive]). A stamp published earlier keeps its
                        // first row; anything else — including a genuine older block
                        // after a clock-edge jump — is imported in time order.
                        if (time <= previous) {
                            var index = 0
                            var published = false
                            while (index < REPEAT_WINDOW) {
                                if (recent[index] == time) { published = true; break }
                                index++
                            }
                            if (published) { repeatedRows++; continue }
                        }
                        if (time > previous) previous = time
                        recent[recentAt] = time
                        recentAt = (recentAt + 1) % REPEAT_WINDOW
                        require(fields.all { it.isFinite() } && fields[2] > 0 && fields[2] <= minOf(fields[0], fields[3]) && fields[1] >= maxOf(fields[0], fields[3]) && fields[4] >= 0) { "Invalid OHLC data" }
                        emit(Candle(time, fields[0], fields[1], fields[2], fields[3], fields[4]))
                        count++
                        if (count % 10_000 == 0) progress(count)
                    }
                } else if (name.endsWith(".csv", true)) {
                    error("Unexpected CSV in HistData archive")
                } else {
                    val buffer = ByteArray(8192)
                    var skipped = 0L
                    while (true) {
                        val n = zip.read(buffer)
                        if (n < 0) break
                        skipped += n
                        require(skipped <= 10_000_000L) { "Oversized archive metadata" }
                    }
                }
                zip.closeEntry()
            }
        }
        require(found && count > 0) { "No M1 candles in archive" }
        progress(count)
        repeats(repeatedRows)
        return count
    }
}
