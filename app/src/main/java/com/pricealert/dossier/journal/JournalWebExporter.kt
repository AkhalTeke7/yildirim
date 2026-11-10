package com.pricealert.dossier.journal

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.webkit.JavascriptInterface
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import com.pricealert.dossier.PriceAlertApp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID
import kotlin.coroutines.resume

/**
 * The **web's own** chart picture, captured at send time.
 *
 * The journal entry should carry the very picture the web dashboard paints —
 * the same canvas, the same fonts, the same position tool — not a re-drawn
 * approximation of it. This exporter loads the dashboard in an invisible,
 * fixed-size [WebView] pointed at the phone's own loopback server, asks the
 * live chart for a forced-ratio PNG (`exportImage(2.5)`), decodes the data
 * URL and writes it to `files/journal/` — the exact place and shape the saved
 * entry expects, identical to [JournalChartRenderer]'s output.
 *
 * Why loopback HTTP rather than bundled assets: the SPA's `/api` calls are
 * relative, and only the app's server can answer them (it reads the chart
 * store, the candles and the drawings). Loading the page offline would boot a
 * shell without data, so the server must actually serve the capture.
 *
 * **When the server is off, the capture returns null** and the caller falls
 * back to [JournalChartRenderer]. The send never fails because of the capture.
 *
 * **So does a web view that is not paired.** Every dashboard route needs a
 * pairing token, loopback included, and the token lives in the storage of the
 * browser that was paired. This web view has storage of its own and nothing in
 * the app pairs it, so as things stand the page it loads is the pairing gate:
 * the capture reports null as soon as the page has loaded and the picture that
 * gets filed is the native renderer's.
 *
 * Lifecycle: the web view exists only for the duration of [capture]. Everything
 * runs on the main thread as WebView demands; the file write happens on the
 * bridge callback's thread; a hard timeout bounds the whole operation.
 */
internal object JournalWebExporter {

    /** Roughly a 16:9 viewport for the offscreen page — the forced ratio does the upscale. */
    private const val VIEW_WIDTH = 1560
    private const val VIEW_HEIGHT = 879
    private const val TIMEOUT_MS = 12_000L

    /**
     * Calls the chart's snapshot hook (installed by the web markets view) and reports back once.
     *
     * The hook only ever appears in a paired browser: without a token the dashboard
     * stops at its pairing gate. A web view that holds none is told apart up front,
     * so it answers at once instead of polling until [TIMEOUT_MS] — with desktop
     * mode on, that wait was twelve seconds of "SAVING…" on every live send. The
     * key is the one `js/api.js` keeps the token under.
     */
    private const val CAPTURE_JS = """
        (function () {
          var token = 'unreadable';
          try { token = window.localStorage.getItem('yildirim.remote.token'); } catch (error) { /* let the poll decide */ }
          if (!token) {
            try { window.JournalCapture.ready(null); } catch (error) { /* the page is gone */ }
            return;
          }
          var attempts = 0;
          var timer = setInterval(function () {
            attempts += 1;
            var snap = window.yildirimJournalSnapshot;
            if (typeof snap === 'function') {
              clearInterval(timer);
              Promise.resolve(snap(2.5)).then(function (url) {
                try { window.JournalCapture.ready(url || null); } catch (error) {
                  try { window.JournalCapture.ready(null); } catch (inner) { /* the page is gone */ }
                }
              }, function () {
                try { window.JournalCapture.ready(null); } catch (inner) { /* the page is gone */ }
              });
            } else if (attempts > 48) {
              clearInterval(timer);
              try { window.JournalCapture.ready(null); } catch (error) { /* the page is gone */ }
            }
          }, 250);
        })();
    """

    /** The loopback base the phone's own server answers on — null when remote access is off. */
    fun loopbackUrl(context: Context): String? =
        (context.applicationContext as? PriceAlertApp)?.server?.status?.value?.loopbackUrl

    /**
     * Captures the chart as the web paints it. Returns the absolute path of
     * the PNG in `files/journal/`, or null on any failure — the caller falls
     * back to the native renderer.
     */
    suspend fun capture(context: Context): String? {
        val url = loopbackUrl(context) ?: return null
        return withContext(Dispatchers.Main) {
            suspendCancellableCoroutine { continuation ->
                val handler = Handler(Looper.getMainLooper())
                var webView: WebView? = null
                var done = false

                fun finish(result: String?) {
                    if (done) return
                    done = true
                    handler.removeCallbacksAndMessages(null)
                    runCatching {
                        webView?.stopLoading()
                        webView?.removeJavascriptInterface("JournalCapture")
                        webView?.destroy()
                    }
                    webView = null
                    if (continuation.isActive) continuation.resume(result)
                }

                val view = WebView(context.applicationContext)
                webView = view
                view.layout(0, 0, VIEW_WIDTH, VIEW_HEIGHT)
                with(view.settings) {
                    javaScriptEnabled = true
                    domStorageEnabled = true
                    loadWithOverviewMode = true
                    useWideViewPort = true
                    setMixedContentMode(WebSettings.MIXED_CONTENT_ALWAYS_ALLOW)
                }
                view.addJavascriptInterface(object {
                    @JavascriptInterface
                    fun ready(dataUrl: String?) {
                        val path = dataUrl?.takeIf { it.isNotBlank() }?.let { writePng(context, it) }
                        handler.post { finish(path) }
                    }
                }, "JournalCapture")
                view.webViewClient = object : WebViewClient() {
                    override fun onPageFinished(view: WebView?, loadedUrl: String?) {
                        view?.evaluateJavascript(CAPTURE_JS, null)
                    }
                }
                handler.postDelayed({ finish(null) }, TIMEOUT_MS)
                continuation.invokeOnCancellation { handler.post { finish(null) } }
                view.loadUrl("$url#/markets")
            }
        }
    }

    /** Web-true where possible; the native reference renderer otherwise. */
    suspend fun captureOrFallback(context: Context, native: suspend () -> String?): String? =
        capture(context) ?: native()

    // ------------------------------------------------------------------ data url

    private fun writePng(context: Context, dataUrl: String): String? {
        val comma = dataUrl.indexOf(',')
        if (comma <= 0) return null
        val header = dataUrl.substring(0, comma)
        if (!header.startsWith("data:image") || !header.contains("base64")) return null
        val bytes = runCatching { java.util.Base64.getDecoder().decode(dataUrl.substring(comma + 1)) }.getOrNull()
            ?: return null
        if (bytes.size < 32) return null
        val directory = File(context.filesDir, "journal").apply { mkdirs() }
        val target = File(directory, "j_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(8)}.png")
        return runCatching {
            target.outputStream().use { it.write(bytes) }
            target.absolutePath
        }.getOrNull()
    }
}
