package com.pricealert.dossier.backtest

import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress
import java.io.File
import java.time.LocalDate

fun runNetworkTest(sample: String) {
    val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
    var posts = 0
    var catalogMode = 0
    var seenDesktop = true
    server.createContext("/") { ex ->
        seenDesktop = seenDesktop && ex.requestHeaders.getFirst("User-Agent").contains("Chrome/124.0")
        val q = ex.requestURI.rawQuery.orEmpty()
        var status = 200
        val content: ByteArray = when {
            ex.requestURI.path == "/download-free-forex-data/" && catalogMode in 1..2 -> {
                status = 302
                ex.responseHeaders.add("Location", if (catalogMode == 1) "/catalog" else "http://example.invalid/steal")
                ByteArray(0)
            }
            ex.requestURI.path == "/download-free-forex-data/" && catalogMode == 3 -> "catalog changed".toByteArray()
            q.endsWith("/eurusd") -> """<a href="/download-free-forex-historical-data/?/ascii/1-minute-bar-quotes/eurusd/2000">2000</a>""".toByteArray()
            ex.requestURI.path == "/get.php" || ex.requestURI.path == "/archive" -> {
                check(ex.requestMethod == "POST")
                val request = ex.requestBody.bufferedReader().readText()
                check(request.contains("tk=right") && request.contains("fxpair=EURUSD"))
                check(ex.requestHeaders.getFirst("Referer").contains("/eurusd/2000"))
                posts++
                if (posts == 1) { status = 503; ByteArray(0) }
                else if (ex.requestURI.path == "/get.php") { status = 307; ex.responseHeaders.add("Location", "/archive"); ByteArray(0) }
                else File(sample).readBytes()
            }
            q.endsWith("/eurusd/2000") -> """<form id="file_status"><input name="tk" value="wrong"></form><form id="file_down"><input name="tk" value="right"><input name="date" value="2000"><input name="datemonth" value="2000"><input name="platform" value="ASCII"><input name="timeframe" value="M1"><input name="fxpair" value="EURUSD"></form>""".toByteArray()
            ex.requestURI.path == "/download-free-forex-data/" || ex.requestURI.path == "/catalog" -> """<a href="/download-free-forex-historical-data/?/ascii/1-minute-bar-quotes/EURUSD" title="test"><strong>EUR/USD</strong></a><br/>(2000/May)""".toByteArray()
            else -> ByteArray(0)
        }
        ex.sendResponseHeaders(status, content.size.toLong())
        ex.responseBody.use { it.write(content) }
    }
    server.start()
    val f = File.createTempFile("histdata-test", ".zip")
    try {
        val client = HistDataDownload("http://127.0.0.1:${server.address.port}")
        catalogMode = 1
        val periods = client.availablePeriods("EURUSD")
        check(periods.first() == "2000" && periods.last() == "%04d%02d".format(LocalDate.now(java.time.ZoneOffset.UTC).year, LocalDate.now(java.time.ZoneOffset.UTC).monthValue))
        val transferProgress = mutableListOf<String>()
        client.download("EURUSD", "2000", f, progress = { transferProgress.add(it) }) {}
        check(posts == 3 && seenDesktop && f.length() == File(sample).length())
        check(transferProgress.any { it.startsWith("Receiving 2000") } && transferProgress.last().startsWith("Validating the 2000 archive"))
        check(f.inputStream().use { HistDataProtocol.readArchive(it, "EURUSD", "2000") {} } == 143167)
        check(runCatching { client.download("EURUSD", "2000", f) { error("cancelled") } }.isFailure)
        catalogMode = 3
        check(client.availablePeriods("EURUSD") == listOf("2000"))
        catalogMode = 2
        check(runCatching { client.availablePeriods("EURUSD") }.exceptionOrNull()?.message?.contains("different origin") == true)
    } finally { server.stop(0); f.delete() }
    println("OK — upstream-style catalog, desktop User-Agent, form POST, transient HTTP retry and ZIP against local fake server")
}

fun runImportFallbackTest() {
    val dir = java.nio.file.Files.createTempDirectory("hist-import-test").toFile()
    val saved = mutableSetOf("200002")
    val attempted = mutableListOf<String>()
    try {
        val result = importHistDataPeriod("EURUSD", "2000", dir,
            alreadyDownloaded = { it in saved },
            download = { p, f -> attempted.add(p); if (p == "2000" || p != "200001") throw HistDataPeriodUnavailable("missing"); f.writeText("test") },
            importArchive = { p, _ -> saved.add(p) }, checkCancelled = {}, pause = {})
        check(result.imported == 1 && result.missing == (3..12).map { "2000%02d".format(it) })
        check("200002" !in attempted && "200001" in saved && dir.listFiles()!!.isEmpty())
        val failure = runCatching {
            importHistDataPeriod("EURUSD", "2001", dir, { false }, { _, _ -> throw java.net.SocketTimeoutException() }, { _, _ -> }, {}, {})
        }.exceptionOrNull()
        check(failure is java.net.SocketTimeoutException && dir.listFiles()!!.isEmpty())
        val timeoutFallback = importHistDataPeriod("EURUSD", "2002", dir, { false },
            { p, f -> if (p == "2002") throw java.net.SocketTimeoutException() else if (p == "200201") f.writeText("test") else throw HistDataPeriodUnavailable("missing") },
            { _, _ -> }, {}, {})
        check(timeoutFallback.imported == 1 && timeoutFallback.missing.size == 11)
        val cancelled = runCatching {
            importHistDataPeriod("EURUSD", "2001", dir, { false }, { _, _ -> error("unused") }, { _, _ -> }, { error("cancelled") }, {})
        }.exceptionOrNull()
        check(cancelled?.message == "cancelled")
    } finally { dir.deleteRecursively() }
    println("OK — annual to monthly fallback, missing reporting, resume, cleanup and cancellation")
}
