package com.pricealert.dossier.backtest

import com.pricealert.dossier.data.local.Candle
import java.io.InputStream
import java.time.LocalDateTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.ResolverStyle
import java.util.Locale
import java.util.zip.ZipInputStream

/** HistData's public HTML flow is not a stable API. No TradingView data is changed. */
internal object HistDataProtocol {
    private val symbols = setOf("EURUSD", "GBPUSD", "USDJPY", "USDCHF", "USDCAD", "AUDUSD", "NZDUSD", "EURGBP", "EURJPY", "EURCHF", "EURCAD", "EURAUD", "EURNZD", "GBPJPY", "GBPCHF", "GBPCAD", "GBPAUD", "GBPNZD", "AUDJPY", "AUDCHF", "AUDCAD", "AUDNZD", "NZDJPY", "NZDCHF", "NZDCAD", "CADJPY", "CADCHF", "CHFJPY", "XAUUSD", "NSXUSD", "SPXUSD")
    private val stampFormat = DateTimeFormatter.ofPattern("uuuuMMdd HHmmss", Locale.US).withResolverStyle(ResolverStyle.STRICT)
    private val attribute = Regex("""([a-zA-Z][a-zA-Z0-9_-]*)\s*=\s*(['\"])(.*?)\2""", setOf(RegexOption.DOT_MATCHES_ALL))
    private val inputs = Regex("""<input\b[^>]*>""", RegexOption.IGNORE_CASE)
    private val forms = Regex("""<form\b([^>]*)>(.*?)</form\s*>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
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
    fun readArchive(
        stream: InputStream,
        symbol: String,
        period: String,
        progress: (Int) -> Unit = {},
        emit: (Candle) -> Unit,
    ): Int {
        require(supported(symbol) && period.matches(Regex("\\d{4}(?:\\d{2})?")))
        var found = false
        var count = 0
        var previous = Long.MIN_VALUE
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
                    // Limited reader avoids inflating a malicious or damaged archive indefinitely.
                    val reader = zip.bufferedReader(Charsets.UTF_8)
                    while (true) {
                        val line = StringBuilder()
                        var character = reader.read()
                        if (character < 0) break
                        while (character >= 0 && character != '\n'.code) {
                            if (character != '\r'.code) line.append(character.toChar())
                            require(line.length <= 256) { "Oversized historical row" }
                            character = reader.read()
                        }
                        require(line.isNotEmpty() && ++count <= 530_000) { "Invalid or oversized M1 data" }
                        val parts = line.toString().removePrefix("\uFEFF").split(';')
                        require(parts.size == 6 && parts[0].startsWith(period)) { "Invalid historical row" }
                        val local = LocalDateTime.parse(parts[0], stampFormat)
                        require(local.second == 0) { "Not a minute bar" }
                        val time = local.toInstant(ZoneOffset.ofHours(-5)).toEpochMilli()
                        require(time > previous) { "Duplicate or out-of-order candle" }
                        previous = time
                        val values = parts.drop(1).map { it.toDouble() }
                        require(values.all { it.isFinite() } && values[2] > 0 && values[2] <= minOf(values[0], values[3]) && values[1] >= maxOf(values[0], values[3]) && values[4] >= 0) { "Invalid OHLC data" }
                        emit(Candle(time, values[0], values[1], values[2], values[3], values[4]))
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
        return count
    }
}
