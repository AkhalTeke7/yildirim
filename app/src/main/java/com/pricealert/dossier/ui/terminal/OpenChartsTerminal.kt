package com.pricealert.dossier.ui.terminal

import android.annotation.SuppressLint
import android.app.Application
import android.graphics.Color as AndroidColor
import android.net.Uri
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.AndroidViewModel
import com.pricealert.dossier.PriceAlertApp
import com.pricealert.dossier.ui.components.MonoLabel
import com.pricealert.dossier.ui.components.SectionLabel
import com.pricealert.dossier.ui.theme.Dossier
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import java.io.ByteArrayInputStream

/**
 * The chart section: the full OpenCharts terminal, bundled in the APK.
 *
 * OpenCharts is a React application, so it cannot be composed natively. It is
 * served from `app/src/main/assets/opencharts/` — rebuilt with
 * `cd web/opencharts && npm run build && node scripts/copy-to-assets.mjs` — and
 * hosted here in a WebView that talks to the app through [OpenChartsBridge].
 *
 * Serving goes through a virtual `https://appassets.local/` origin instead of
 * `file://` because ES modules are blocked by CORS on file URLs, and the
 * `localStorage` the terminal keeps drawings, templates and the trade journal in
 * is per-origin: a stable https origin means those survive app restarts.
 */
class TerminalViewModel(app: Application) : AndroidViewModel(app) {
    private val container = app as PriceAlertApp

    private val _status = MutableStateFlow("Starting terminal…")
    val status: StateFlow<String> = _status.asStateFlow()

    private val _failed = MutableStateFlow(false)
    val failed: StateFlow<Boolean> = _failed.asStateFlow()

    init {
        // The terminal is a quote consumer in its own right: open the shared
        // feed the moment the screen is created so the first bar has a price,
        // whatever the WebView decides about calling back.
        runCatching { container.tradingViewFeed.acquire(this) }
    }

    /** Bumped by the retry button; the page is reloaded when it changes. */
    private val _reloadToken = MutableStateFlow(0)
    val reloadToken: StateFlow<Int> = _reloadToken.asStateFlow()

    fun setStatus(text: String) {
        _status.value = text
        _failed.value = text.startsWith("Offline")
    }

    fun reload() {
        _reloadToken.value += 1
    }

    override fun onCleared() {
        container.tradingViewFeed.release(OpenChartsBridge.TERMINAL_OWNER)
        container.tradingViewFeed.release(this)
        container.chartHistory.close()
        super.onCleared()
    }
}

@Composable
fun TerminalScreen(
    onBack: () -> Unit,
    viewModel: TerminalViewModel = androidx.lifecycle.viewmodel.compose.viewModel(),
) {
    val palette = Dossier.colors
    val context = LocalContext.current
    val app = context.applicationContext as PriceAlertApp
    val status by viewModel.status.collectAsState()
    val failed by viewModel.failed.collectAsState()
    val reloadToken by viewModel.reloadToken.collectAsState()
    val lifecycleOwner = LocalLifecycleOwner.current

    var webView by remember { mutableStateOf<WebView?>(null) }

    // Ticks are pushed only while the terminal is on screen and resumed: the
    // WebView is a separate document and must not be evaluated against once it
    // has gone to sleep.
    var resumed by remember { mutableStateOf(true) }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            resumed = event == Lifecycle.Event.ON_RESUME
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val bridge = remember(app) {
        OpenChartsBridge(
            app = app,
            emit = { script ->
                val target = webView
                if (target == null) Unit else target.post {
                    runCatching { target.evaluateJavascript(script, null) }
                }
            },
            onReady = { viewModel.setStatus("Live · OpenCharts") },
        )
    }

    DisposableEffect(bridge) {
        onDispose { bridge.close() }
    }

    DisposableEffect(bridge, resumed) {
        bridge.setForeground(resumed)
        onDispose { bridge.setForeground(false) }
    }

    androidx.compose.runtime.LaunchedEffect(bridge) {
        app.tradingViewFeed.ticks.collect { quote ->
            bridge.pushTick(quote.symbol, quote.price, System.currentTimeMillis())
        }
    }

    androidx.compose.runtime.LaunchedEffect(bridge, failed) {
        app.tradingViewFeed.status.collect { text ->
            bridge.pushConnection(
                when {
                    text.startsWith("Disconnected") -> "disconnected"
                    text.startsWith("Connecting") -> "connecting"
                    text.contains("fallback") -> "reconnecting"
                    else -> "connected"
                },
            )
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(palette.bg)
            .padding(horizontal = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(34.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .border(1.dp, palette.lineStrong, RoundedCornerShape(6.dp))
                    .clickable(onClick = onBack),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Filled.ArrowBack, "Back", tint = palette.bone, modifier = Modifier.size(18.dp))
            }
            Spacer(Modifier.size(10.dp))
            Column(Modifier.weight(1f)) {
                SectionLabel(rune = "𐰾", text = "Terminal")
                Text(
                    "OpenCharts",
                    fontFamily = Dossier.fonts.fraunces,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.bone,
                )
            }
            MonoLabel(status, if (failed) palette.red else palette.dim)
            Spacer(Modifier.size(8.dp))
            Box(
                Modifier
                    .size(34.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .border(1.dp, palette.lineStrong, RoundedCornerShape(6.dp))
                    .clickable { viewModel.reload() },
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Filled.Refresh, "Reload terminal", tint = palette.bone, modifier = Modifier.size(18.dp))
            }
        }

        Box(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .border(1.dp, palette.lineStrong, RoundedCornerShape(8.dp))
                .background(palette.panel),
        ) {
            TerminalWebView(
                reloadToken = reloadToken,
                bridge = bridge,
                onWebView = { webView = it },
                onStatus = viewModel::setStatus,
            )
        }

        // Required attribution: OpenCharts is MIT, and the charts it draws are
        // TradingView Lightweight Charts (Apache-2.0), whose licence keeps the
        // TradingView notice on screen. The logo inside the chart stays visible
        // as well — never hide it.
        Text(
            "OpenCharts (MIT) · charts by TradingView Lightweight Charts",
            fontFamily = Dossier.fonts.jetbrainsMono,
            fontSize = 8.5.sp,
            color = palette.dim,
            modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp),
        )
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun TerminalWebView(
    reloadToken: Int,
    bridge: OpenChartsBridge,
    onWebView: (WebView) -> Unit,
    onStatus: (String) -> Unit,
) {
    val context = LocalContext.current
    AndroidView(
        modifier = Modifier.fillMaxSize(),
        factory = { ctx ->
            WebView(ctx).apply {
                setBackgroundColor(AndroidColor.parseColor("#0A0A0A"))
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                settings.databaseEnabled = true
                settings.allowFileAccess = false
                settings.allowContentAccess = false
                settings.loadWithOverviewMode = false
                settings.useWideViewPort = false
                settings.textZoom = 100
                settings.mediaPlaybackRequiresUserGesture = true
                isVerticalScrollBarEnabled = false
                isHorizontalScrollBarEnabled = false
                overScrollMode = WebView.OVER_SCROLL_NEVER
                addJavascriptInterface(bridge, "YildirimNative")
                webViewClient = AssetClient(ctx.applicationContext, onStatus)
                loadUrl(ASSET_ORIGIN + "index.html")
                onWebView(this)
            }
        },
        update = { view ->
            // Reload keeps the same WebView (and its localStorage); only the page
            // is re-fetched, so the terminal's saved layout survives a retry.
            if (view.tag != reloadToken) {
                view.tag = reloadToken
                if (reloadToken > 0) view.reload()
            }
        },
    )
}

/**
 * Serves the bundled terminal from a virtual https origin.
 *
 * Anything that is not inside `assets/opencharts/` is refused, so the page cannot
 * pull arbitrary local files or navigate away from the app bundle.
 */
private class AssetClient(
    private val context: android.content.Context,
    private val onStatus: (String) -> Unit,
) : WebViewClient() {

    override fun shouldInterceptRequest(view: WebView?, request: WebResourceRequest?): WebResourceResponse? {
        val url = request?.url?.toString() ?: return null
        if (!url.startsWith(ASSET_ORIGIN)) return null
        return serve(url.removePrefix(ASSET_ORIGIN))
    }

    override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
        // Internal links only; a stray external link must never replace the app.
        return request?.url?.toString()?.startsWith(ASSET_ORIGIN) == false
    }

    override fun onPageFinished(view: WebView?, url: String?) {
        onStatus("Live · OpenCharts")
    }

    private fun serve(path: String): WebResourceResponse? {
        val clean = Uri.decode(path.substringBefore('?').substringBefore('#'))
            .removePrefix("/")
            .ifEmpty { "index.html" }
        if (clean.contains("..")) return null
        val assetPath = "opencharts/$clean"
        val stream = runCatching { context.assets.open(assetPath) }.getOrNull() ?: return null
        val bytes = stream.use { it.readBytes() }
        return WebResourceResponse(
            mimeOf(clean),
            if (clean.endsWith(".html")) "utf-8" else null,
            ByteArrayInputStream(bytes),
        )
    }

    private fun mimeOf(path: String): String = when {
        path.endsWith(".html") -> "text/html"
        path.endsWith(".js") || path.endsWith(".mjs") -> "application/javascript"
        path.endsWith(".css") -> "text/css"
        path.endsWith(".json") -> "application/json"
        path.endsWith(".svg") -> "image/svg+xml"
        path.endsWith(".png") -> "image/png"
        path.endsWith(".woff2") -> "font/woff2"
        path.endsWith(".woff") -> "font/woff"
        else -> "application/octet-stream"
    }
}

private const val ASSET_ORIGIN = "https://appassets.local/"

