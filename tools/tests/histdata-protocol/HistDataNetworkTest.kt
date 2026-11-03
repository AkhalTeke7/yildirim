package com.pricealert.dossier.backtest

import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress
import java.io.File

fun runNetworkTest(sample: String) {
    val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
    var gotPost = false
    server.createContext("/") { ex ->
        val q = ex.requestURI.rawQuery.orEmpty()
        val content: ByteArray = when {
            ex.requestURI.path == "/get.php" -> {
                check(ex.requestMethod == "POST")
                val request = ex.requestBody.bufferedReader().readText()
                check(request.contains("tk=right") && request.contains("fxpair=EURUSD"))
                check(ex.requestHeaders.getFirst("Referer").contains("/eurusd/2000"))
                gotPost = true
                File(sample).readBytes()
            }
            q.endsWith("/eurusd/2000") -> """<form id="file_down"><input name="tk" value="right"><input name="date" value="2000"><input name="datemonth" value="2000"><input name="platform" value="ASCII"><input name="timeframe" value="M1"><input name="fxpair" value="EURUSD"></form>""".toByteArray()
            else -> """<a href="/download-free-forex-historical-data/?/ascii/1-minute-bar-quotes/eurusd/2000">2000</a>""".toByteArray()
        }
        ex.sendResponseHeaders(200, content.size.toLong())
        ex.responseBody.use { it.write(content) }
    }
    server.start()
    val f = File.createTempFile("histdata-test", ".zip")
    try {
        val client = HistDataDownload("http://127.0.0.1:${server.address.port}")
        check(client.availablePeriods("EURUSD") == listOf("2000"))
        client.download("EURUSD", "2000", f) {}
        check(gotPost && f.length() == File(sample).length())
        check(f.inputStream().use { HistDataProtocol.readArchive(it, "EURUSD", "2000") {} } == 143167)
        check(runCatching { client.download("EURUSD", "2000", f) { error("cancelled") } }.isFailure)
    } finally { server.stop(0); f.delete() }
    println("OK — download form POST and archive download against a local fake server")
}
