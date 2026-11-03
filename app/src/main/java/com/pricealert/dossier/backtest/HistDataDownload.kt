package com.pricealert.dossier.backtest

import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale

/** On-device client for HistData's public, unofficial HTML download flow. */
internal class HistDataDownload(private val origin: String = "https://www.histdata.com") {
    private val userAgent = "Mozilla/5.0 (compatible; Yildirim/1.0)"

    private fun connection(url: String): HttpURLConnection = (URL(url).openConnection() as HttpURLConnection).apply {
        instanceFollowRedirects = false
        connectTimeout = 30_000
        readTimeout = 120_000
        setRequestProperty("User-Agent", userAgent)
    }

    private fun page(url: String): String {
        val c = connection(url)
        try {
            check(c.responseCode == 200) { "HistData returned HTTP ${c.responseCode}" }
            return c.inputStream.use { input ->
                val out = java.io.ByteArrayOutputStream()
                val buffer = ByteArray(8192)
                while (true) {
                    val n = input.read(buffer)
                    if (n < 0) break
                    require(out.size() + n <= 2_000_000) { "HistData page is too large" }
                    out.write(buffer, 0, n)
                }
                out.toString("UTF-8")
            }
        } finally { c.disconnect() }
    }

    fun availablePeriods(symbol: String, checkCancelled: () -> Unit = {}): List<String> {
        require(HistDataProtocol.supported(symbol))
        return retryHistDataTimeout(checkCancelled) {
            HistDataProtocol.periods(page("$origin/download-free-forex-historical-data/?/ascii/1-minute-bar-quotes/${symbol.lowercase(Locale.US)}"), symbol)
        }
    }

    fun download(symbol: String, period: String, destination: File, checkCancelled: () -> Unit) {
        retryHistDataTimeout(checkCancelled) { downloadOnce(symbol, period, destination, checkCancelled) }
    }

    private fun downloadOnce(symbol: String, period: String, destination: File, checkCancelled: () -> Unit) {
        require(HistDataProtocol.supported(symbol) && period.matches(Regex("\\d{4}(?:\\d{2})?")))
        val suffix = if (period.length == 4) period else "${period.take(4)}/${period.takeLast(2).toInt()}"
        val url = "$origin/download-free-forex-historical-data/?/ascii/1-minute-bar-quotes/${symbol.lowercase(Locale.US)}/$suffix"
        val fields = HistDataProtocol.downloadFields(page(url), symbol, period)
        val body = fields.entries.joinToString("&") { (k, v) -> "${URLEncoder.encode(k, "UTF-8")}=${URLEncoder.encode(v, "UTF-8")}" }.toByteArray(Charsets.UTF_8)
        val c = connection("$origin/get.php")
        try {
            c.requestMethod = "POST"
            c.doOutput = true
            c.setRequestProperty("Referer", url)
            c.setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
            c.setFixedLengthStreamingMode(body.size)
            c.outputStream.use { it.write(body) }
            check(c.responseCode == 200) { "HistData returned HTTP ${c.responseCode}" }
            c.inputStream.use { input -> destination.outputStream().buffered().use { output ->
                val buffer = ByteArray(16_384)
                var total = 0L
                while (true) {
                    checkCancelled()
                    val n = input.read(buffer)
                    if (n < 0) break
                    total += n
                    require(total <= 50_000_000) { "HistData archive is too large" }
                    output.write(buffer, 0, n)
                }
                require(total > 0) { "HistData returned an empty archive" }
            } }
        } finally { c.disconnect() }
    }
}
