package com.pricealert.dossier.backtest
import com.pricealert.dossier.data.local.Candle
import java.io.FileInputStream
import java.time.Instant

fun main(args: Array<String>) {
    check(HistDataProtocol.providerSymbol("OANDA:NAS100USD") == "NSXUSD")
    check(HistDataProtocol.providerSymbol("OANDA:SPX500USD") == "SPXUSD")
    check(HistDataProtocol.providerSymbol("BITSTAMP:BTCUSD") == null)
    val html = """<a href="/download-free-forex-historical-data/?/ascii/1-minute-bar-quotes/eurusd/2000">2000</a><a href="/download-free-forex-historical-data/?/ascii/1-minute-bar-quotes/eurusd/2026/3">Mar</a>"""
    check(HistDataProtocol.periods(html, "EURUSD") == listOf("2000", "202603"))
    val catalog = """<a href="/download-free-forex-historical-data/?/ascii/1-minute-bar-quotes/XAUUSD" title="x"><strong>XAU/USD</strong></a><br/>(2009/March)"""
    val start = HistDataProtocol.catalogStart(catalog, "XAUUSD")
    check(start == java.time.YearMonth.of(2009, 3))
    check(HistDataProtocol.plannedPeriods(start, java.time.LocalDate.of(2010, 2, 10)) == listOf("2009", "201001", "201002"))
    check(HistDataProtocol.plannedPeriods(java.time.YearMonth.of(2010, 2), java.time.LocalDate.of(2010, 3, 2)) == listOf("201002", "201003"))
    check(runCatching { HistDataProtocol.catalogStart(catalog, "EURUSD") }.isFailure)
    val form = """<form id="file_status"><input name="tk" value="wrong"></form><form id="file_down"><input value="right" name="tk"><input name="date" value="2000"><input name="datemonth" value="2000"><input name="platform" value="ASCII"><input name="timeframe" value="M1"><input name="fxpair" value="eurusd"></form>"""
    check(HistDataProtocol.downloadFields(form,"EURUSD","2000")["tk"] == "right")
    check(runCatching { HistDataProtocol.downloadFields(form,"GBPUSD","2000") }.isFailure)
    var first = 0L
    val total = FileInputStream(args[0]).use { stream -> HistDataProtocol.readArchive(stream, "EURUSD", "2000") { if (first == 0L) first = it.time } }
    check(total == 143167)
    check(first == Instant.parse("2000-05-30T22:27:00Z").toEpochMilli())
    check(runCatching { FileInputStream(args[0]).use { HistDataProtocol.readArchive(it,"GBPUSD","2000") {} } }.isFailure)
    fun archive(vararg lines: String): ByteArray {
        val bytes = java.io.ByteArrayOutputStream()
        java.util.zip.ZipOutputStream(bytes).use { zip ->
            zip.putNextEntry(java.util.zip.ZipEntry("DAT_NT_EURUSD_M1_2000.csv"))
            zip.write(lines.joinToString("\n", postfix = "\n").toByteArray())
            zip.closeEntry()
        }
        return bytes.toByteArray()
    }
    val valid = "20000530 172700;0.930200;0.930200;0.930200;0.930200;0"
    // HistData publishes a minute twice at its yearly clock edges. That repeat
    // used to abort the whole period ("Duplicate or out-of-order candle"), which
    // made real years undownloadable. The first published row now wins and the
    // repeat is counted, so the period still imports.
    val seen = mutableListOf<Candle>()
    var repeated = -1
    check(HistDataProtocol.readArchive(archive(valid, valid).inputStream(), "EURUSD", "2000",
        repeats = { repeated = it }) { seen += it } == 1)
    check(repeated == 1 && seen.single().open == 0.930200)
    // A repeat that disagrees with the first row is skipped as well: it must never
    // reach the store's conflict trigger, which guards history already on disk.
    seen.clear(); repeated = -1
    val conflicting = archive(valid, "20000530 172700;0.930300;0.930300;0.930300;0.930300;0")
    check(HistDataProtocol.readArchive(conflicting.inputStream(), "EURUSD", "2000",
        repeats = { repeated = it }) { seen += it } == 1)
    check(repeated == 1 && seen.single().open == 0.930200)
    // A backward jump is real history, not a repeat: the row is imported and the
    // store's (symbol,time) key puts it in order.
    seen.clear(); repeated = -1
    val backward = archive(valid, "20000530 172600;0.930100;0.930100;0.930100;0.930100;0")
    check(HistDataProtocol.readArchive(backward.inputStream(), "EURUSD", "2000",
        repeats = { repeated = it }) { seen += it } == 2)
    check(repeated == 0)
    check(runCatching { HistDataProtocol.readArchive(archive("x".repeat(257)).inputStream(), "EURUSD", "2000") {} }.isFailure)
    check(runCatching { HistDataProtocol.readArchive(archive(valid.replace("0.930200", "NaN")).inputStream(), "EURUSD", "2000") {} }.isFailure)
    check(runCatching { HistDataProtocol.readArchive("not a zip".byteInputStream(), "EURUSD", "2000") {} }.isFailure)
    println("OK — HistData HTML form/period parsing, real sample ZIP, UTC-5 and archive validation")
    runNetworkTest(args[0])
    runImportFallbackTest()
    runAggregationTest()
}
