package com.pricealert.dossier.ui.markets

import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import org.json.JSONObject

/** Loads TradingView's official embeddable Advanced Chart inside the native Markets page. */
@Composable
internal fun TradingViewChartEmbed(
    symbol: String,
    darkTheme: Boolean,
    modifier: Modifier = Modifier,
    height: Dp = 320.dp,
    reloadKey: Int = 0,
    onAvailability: (Boolean) -> Unit,
) {
    val context = LocalContext.current
    val palette = com.pricealert.dossier.ui.theme.Dossier.colors
    val html = remember(symbol, darkTheme) { widgetHtml(symbol, darkTheme) }
    val chartKey = "$symbol|$darkTheme|$reloadKey"
    var availabilityReported by remember(chartKey) { mutableStateOf(false) }
    val reportAvailability = rememberUpdatedState<(Boolean) -> Unit> { available ->
        if (!availabilityReported) {
            availabilityReported = true
            onAvailability(available)
        }
    }

<<<<<<< HEAD
    LaunchedEffect(chartKey) {
        delay(18_000)
=======
    // Only a safety net: the page signals failure itself far earlier.
    LaunchedEffect(chartKey) {
        delay(30_000)
>>>>>>> f78e222c67aeb09e84429e3f5b0ab5e2be289ddb
        reportAvailability.value(false)
    }

    AndroidView(
        modifier = modifier.fillMaxWidth().height(height)
            .clip(RoundedCornerShape(6.dp)).background(palette.panel),
        factory = {
            WebView(context).apply {
                tag = chartKey
                setBackgroundColor(if (darkTheme) android.graphics.Color.rgb(16, 16, 16) else android.graphics.Color.WHITE)
                isVerticalScrollBarEnabled = false
                isHorizontalScrollBarEnabled = false
                overScrollMode = WebView.OVER_SCROLL_NEVER
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                settings.databaseEnabled = true
                settings.javaScriptCanOpenWindowsAutomatically = false
                settings.setSupportMultipleWindows(false)
                settings.mediaPlaybackRequiresUserGesture = true
                settings.allowFileAccess = false
                settings.allowContentAccess = false
                settings.loadsImagesAutomatically = true
<<<<<<< HEAD
=======
                settings.setGeolocationEnabled(false)
>>>>>>> f78e222c67aeb09e84429e3f5b0ab5e2be289ddb
                webViewClient = object : WebViewClient() {
                    override fun onReceivedError(
                        view: WebView,
                        request: android.webkit.WebResourceRequest,
                        error: android.webkit.WebResourceError,
                    ) {
                        super.onReceivedError(view, request, error)
                        if (request.isForMainFrame) reportAvailability.value(false)
                    }
                }
                webChromeClient = object : WebChromeClient() {
                    override fun onReceivedTitle(view: WebView, title: String?) {
                        super.onReceivedTitle(view, title)
                        val available = when (title) {
                            "pricealert-chart-ready" -> true
                            "pricealert-chart-failed" -> false
                            else -> return
                        }
                        reportAvailability.value(available)
                    }
                }
                CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                loadDataWithBaseURL(
                    "https://www.tradingview.com/",
                    html,
                    "text/html",
                    "UTF-8",
                    null,
                )
            }
        },
        update = { webView ->
            if (webView.tag != chartKey) {
                webView.tag = chartKey
                webView.loadDataWithBaseURL(
                    "https://www.tradingview.com/",
                    html,
                    "text/html",
                    "UTF-8",
                    null,
                )
            }
        },
        onRelease = { it.destroy() },
    )
}

private fun widgetHtml(symbol: String, darkTheme: Boolean): String {
    val config = JSONObject()
        .put("autosize", true)
        .put("symbol", symbol)
        .put("interval", "15")
        .put("timezone", "Etc/UTC")
        .put("theme", if (darkTheme) "dark" else "light")
        .put("style", "1")
        .put("locale", "en")
        .put("enable_publishing", false)
        .put("hide_top_toolbar", false)
        .put("hide_side_toolbar", true)
        .put("allow_symbol_change", false)
        .put("save_image", false)
        .put("calendar", false)
        .put("support_host", "https://www.tradingview.com")
        .toString()

    return """
        <!doctype html>
        <html>
          <head>
            <meta name="viewport" content="width=device-width, initial-scale=1, maximum-scale=1">
            <meta charset="utf-8">
            <style>
              html, body { margin:0; padding:0; width:100%; height:100%; overflow:hidden; background:${if (darkTheme) "#101010" else "#ffffff"}; }
              .tradingview-widget-container { width:100%; height:100%; }
              .tradingview-widget-container__widget { width:100%; height:calc(100% - 24px); }
              .tradingview-widget-copyright { height:24px; line-height:24px; text-align:right; padding-right:8px; box-sizing:border-box; font:10px Arial,sans-serif; color:#888; }
              .tradingview-widget-copyright a { color:#888; text-decoration:none; }
            </style>
          </head>
          <body>
            <div class="tradingview-widget-container">
              <div class="tradingview-widget-container__widget"></div>
              <div class="tradingview-widget-copyright"><a href="https://www.tradingview.com/" target="_blank" rel="noopener">TradingView chart</a></div>
<<<<<<< HEAD
              <script type="text/javascript" src="https://s3.tradingview.com/external-embedding/embed-widget-advanced-chart.js" async>$config</script>
              <script>
                (function() {
                  var startedAt = Date.now();
                  var seenFrame = false;
                  var readyTimer = null;
                  var check = setInterval(function() {
                    var frame = document.querySelector('.tradingview-widget-container__widget iframe');
                    if (frame && !seenFrame) {
                      seenFrame = true;
                      readyTimer = setTimeout(function() {
                        document.title = 'pricealert-chart-ready';
                      }, 2500);
                    }
                    if (Date.now() - startedAt > 18000) {
                      clearInterval(check);
                      if (!seenFrame) document.title = 'pricealert-chart-failed';
                    }
                  }, 350);
                  window.addEventListener('pagehide', function() {
                    clearInterval(check);
                    if (readyTimer) clearTimeout(readyTimer);
                  });
=======
              <script type="text/javascript" src="https://s3.tradingview.com/external-embedding/embed-widget-advanced-chart.js" async onerror="document.title='pricealert-chart-failed'">$config</script>
              <script>
                (function() {
                  var startedAt = Date.now();
                  var reported = false;
                  function report(ok) {
                    if (reported) return;
                    reported = true;
                    document.title = ok ? 'pricealert-chart-ready' : 'pricealert-chart-failed';
                  }
                  // TradingView swaps its iframe in where .tradingview-widget-container__widget
                  // used to be, so the frame is a direct child of the container: never look
                  // for it *inside* __widget.
                  function hasFrame() {
                    return !!document.querySelector('.tradingview-widget-container iframe') ||
                           !!document.querySelector('iframe');
                  }
                  var check = setInterval(function() {
                    if (hasFrame()) { report(true); clearInterval(check); return; }
                    if (Date.now() - startedAt > 22000) { report(false); clearInterval(check); }
                  }, 400);
                  // The widget announces itself with postMessage from tradingview-widget.com.
                  window.addEventListener('message', function(event) {
                    var name = event && event.data && event.data.name;
                    if (name === 'tv-widget-ready' || name === 'tv-widget-load') report(true);
                  });
                  window.addEventListener('error', function() {
                    if (!hasFrame()) report(false);
                  }, true);
>>>>>>> f78e222c67aeb09e84429e3f5b0ab5e2be289ddb
                })();
              </script>
            </div>
          </body>
        </html>
    """.trimIndent()
}
