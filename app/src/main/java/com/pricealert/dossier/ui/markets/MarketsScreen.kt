package com.pricealert.dossier.ui.markets

import android.app.Application
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.ShowChart
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import kotlin.math.roundToInt
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.pricealert.dossier.PriceAlertApp
import com.pricealert.dossier.alert.AlertFactory
import com.pricealert.dossier.data.PriceQuote
<<<<<<< HEAD
=======
import com.pricealert.dossier.data.local.ChartSnapshot
import com.pricealert.dossier.data.local.DEFAULT_CHART_INTERVAL
>>>>>>> f78e222c67aeb09e84429e3f5b0ab5e2be289ddb
import com.pricealert.dossier.data.TRACKED_PAIRS
import com.pricealert.dossier.data.normalizeNumber
import com.pricealert.dossier.ui.components.ButtonVariant
import com.pricealert.dossier.ui.components.DossierButton
import com.pricealert.dossier.ui.components.DossierCard
import com.pricealert.dossier.ui.components.DossierTextField
import com.pricealert.dossier.ui.components.FadeUp
import com.pricealert.dossier.ui.components.MonoLabel
import com.pricealert.dossier.ui.components.PulseDot
import com.pricealert.dossier.ui.components.SectionLabel
import com.pricealert.dossier.ui.theme.Dossier
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import java.util.Locale

data class MarketUi(
    val pair: String,
    val symbol: String,
    val fixed: Int,
    val quote: PriceQuote?,
    val previous: Double?,
    val online: Boolean,
)

class MarketsViewModel(app: Application) : AndroidViewModel(app) {
    private val container = app as PriceAlertApp

    private val _state = MutableStateFlow<List<MarketUi>>(
        TRACKED_PAIRS.map { MarketUi(it.pair, it.symbol, it.fixed, null, null, false) }
    )
    val state: StateFlow<List<MarketUi>> = _state.asStateFlow()

    private val _refreshing = MutableStateFlow(false)
    val refreshing = _refreshing.asStateFlow()

    private val _feedStatus = MutableStateFlow("Connecting to TradingView…")
    val feedStatus = _feedStatus.asStateFlow()

    private val _snapshotError = MutableStateFlow<String?>(null)
    val snapshotError = _snapshotError.asStateFlow()

<<<<<<< HEAD
=======
    /** Native OHLC chart state, drawn by [PriceChart] from TradingView's chart socket. */
    val chartState: StateFlow<ChartSnapshot> = container.chartFeed.state

    private val _tickHistory = MutableStateFlow<List<Double>>(emptyList())
    val tickHistory: StateFlow<List<Double>> = _tickHistory.asStateFlow()

    private var chartSymbol: String? = null
    private var chartInterval: String = DEFAULT_CHART_INTERVAL

    /** Point the native chart at the selected market; replaces the previous socket. */
    fun selectChart(symbol: String, interval: String) {
        if (chartSymbol == symbol && chartInterval == interval) return
        chartSymbol = symbol
        chartInterval = interval
        _tickHistory.value = container.tradingViewFeed.historyFor(symbol)
        container.chartFeed.open(symbol, interval)
    }

>>>>>>> f78e222c67aeb09e84429e3f5b0ab5e2be289ddb
    init {
        container.tradingViewFeed.acquire(this)
        viewModelScope.launch {
            container.tradingViewFeed.quotes.collect { quotes ->
                _state.value = _state.value.map { ui ->
                    val quote = quotes[ui.symbol]
                    if (quote == null) {
                        ui.copy(online = false)
                    } else {
                        val changed = quote != ui.quote
                        ui.copy(
                            quote = quote,
                            previous = if (changed) ui.quote?.price else ui.previous,
                            online = true,
                        )
                    }
                }
<<<<<<< HEAD
=======
                chartSymbol?.let { watched -> _tickHistory.value = container.tradingViewFeed.historyFor(watched) }
>>>>>>> f78e222c67aeb09e84429e3f5b0ab5e2be289ddb
            }
        }
        viewModelScope.launch {
            container.tradingViewFeed.status.collect { status ->
                _feedStatus.value = status
                if (!status.startsWith("Connected")) {
                    _state.value = _state.value.map { it.copy(online = false) }
                }
            }
        }
    }

    fun refresh() {
        viewModelScope.launch {
            _refreshing.value = true
            _snapshotError.value = null
            try {
                val prices = container.priceApi.fetchPrices()
                if (prices.isEmpty()) throw IllegalStateException("TradingView returned no quotes")
                _state.value = _state.value.map { ui ->
                    val quote = prices[ui.symbol] ?: ui.quote
                    if (quote == ui.quote) ui else ui.copy(
                        quote = quote,
                        previous = ui.quote?.price,
                        online = ui.online,
                    )
                }
            } catch (e: Exception) {
                _snapshotError.value = e.message ?: "Could not reach TradingView"
            } finally {
                _refreshing.value = false
            }
        }
    }

    override fun onCleared() {
<<<<<<< HEAD
=======
        container.chartFeed.close()
>>>>>>> f78e222c67aeb09e84429e3f5b0ab5e2be289ddb
        container.tradingViewFeed.release(this)
        super.onCleared()
    }

    /** Drag-line / manual alert creation straight from a chart card. */
    fun createChartAlert(
        pair: String,
        targetRaw: String,
        note: String,
        channel: String,
        onResult: (ok: Boolean, message: String) -> Unit,
    ) = viewModelScope.launch {
        val result = AlertFactory.create(container, pair, targetRaw, note, channel)
        result.onSuccess {
            onResult(true, "Created — engine armed")
        }.onFailure {
            onResult(false, it.message ?: "Could not save alert")
        }
    }
}

@Composable
fun MarketsScreen(viewModel: MarketsViewModel = androidx.lifecycle.viewmodel.compose.viewModel()) {
    val palette = Dossier.colors
    val markets by viewModel.state.collectAsStateCompat()
    val feedStatus by viewModel.feedStatus.collectAsStateCompat()
    val snapshotError by viewModel.snapshotError.collectAsStateCompat()
    val refreshing by viewModel.refreshing.collectAsStateCompat()
<<<<<<< HEAD
=======
    val chart by viewModel.chartState.collectAsStateCompat()
    val tickHistory by viewModel.tickHistory.collectAsStateCompat()
    var interval by remember { mutableStateOf(DEFAULT_CHART_INTERVAL) }
>>>>>>> f78e222c67aeb09e84429e3f5b0ab5e2be289ddb
    var selectedPair by remember { mutableStateOf(TRACKED_PAIRS.first().pair) }
    var pairMenuOpen by remember { mutableStateOf(false) }
    val selectedMarket = markets.firstOrNull { it.pair == selectedPair } ?: markets.firstOrNull()
    val isOnline = selectedMarket?.online == true && feedStatus.startsWith("Connected")

    LaunchedEffect(viewModel) { viewModel.refresh() }
<<<<<<< HEAD
=======
    LaunchedEffect(selectedMarket?.symbol, interval) {
        selectedMarket?.let { viewModel.selectChart(it.symbol, interval) }
    }
>>>>>>> f78e222c67aeb09e84429e3f5b0ab5e2be289ddb

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            SectionLabel(rune = "𐱅", text = "Markets")
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "Live market chart",
                    fontFamily = Dossier.fonts.fraunces,
                    fontSize = 24.sp,
                    color = palette.bone,
                    modifier = Modifier.weight(1f),
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    PulseDot(if (isOnline) palette.up else palette.red)
                    Spacer(Modifier.size(8.dp))
                    MonoLabel(if (isOnline) "LIVE" else "CONNECTING", if (isOnline) palette.up else palette.red)
                }
            }
            Spacer(Modifier.height(12.dp))
            Box {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(5.dp))
                        .background(palette.panel)
                        .border(1.dp, palette.lineStrong, RoundedCornerShape(5.dp))
                        .clickable { pairMenuOpen = true }
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    MonoLabel("MARKET", palette.dim)
                    Spacer(Modifier.width(12.dp))
                    Text(selectedPair, fontFamily = Dossier.fonts.spaceGrotesk, color = palette.bone, fontSize = 14.sp,
                        modifier = Modifier.weight(1f), maxLines = 1)
                    Icon(Icons.Filled.ArrowDropDown, "Choose market", tint = palette.muted)
                }
                DropdownMenu(expanded = pairMenuOpen, onDismissRequest = { pairMenuOpen = false }) {
                    TRACKED_PAIRS.forEach { meta ->
                        DropdownMenuItem(
                            text = { Text(meta.pair, fontFamily = Dossier.fonts.inter) },
                            onClick = { selectedPair = meta.pair; pairMenuOpen = false },
                        )
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    feedStatus,
                    fontFamily = Dossier.fonts.jetbrainsMono,
                    fontSize = 10.sp,
                    color = if (feedStatus.startsWith("Connected")) palette.up else palette.muted,
                    modifier = Modifier.weight(1f),
                    maxLines = 2,
                )
                Text(
                    if (refreshing) "Refreshing…" else "Retry snapshot",
                    modifier = Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .clickable(enabled = !refreshing) { viewModel.refresh() }
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    fontFamily = Dossier.fonts.jetbrainsMono,
                    fontSize = 9.5.sp,
                    color = palette.bone,
                )
            }
            if (snapshotError != null && !isOnline) {
                Spacer(Modifier.height(5.dp))
                Text(
                    snapshotError.orEmpty(),
                    fontFamily = Dossier.fonts.inter,
                    fontSize = 11.sp,
                    color = palette.red,
                )
            }
        }

        if (selectedMarket != null) {
            item(key = selectedMarket.symbol) {
                FadeUp {
                    MarketCard(
                        market = selectedMarket.copy(online = isOnline),
<<<<<<< HEAD
=======
                        chart = chart,
                        tickHistory = tickHistory,
                        interval = interval,
                        onInterval = { interval = it },
>>>>>>> f78e222c67aeb09e84429e3f5b0ab5e2be289ddb
                        onCreate = viewModel::createChartAlert,
                    )
                }
            }
        }
        item { Spacer(Modifier.height(8.dp)) }
    }
}

@Composable
private fun MarketCard(
    market: MarketUi,
<<<<<<< HEAD
=======
    chart: ChartSnapshot,
    tickHistory: List<Double>,
    interval: String,
    onInterval: (String) -> Unit,
>>>>>>> f78e222c67aeb09e84429e3f5b0ab5e2be289ddb
    onCreate: (String, String, String, String, (Boolean, String) -> Unit) -> Unit,
) {
    val palette = Dossier.colors
    var drawOpen by remember(market.symbol) { mutableStateOf(false) }
<<<<<<< HEAD
=======
    var useEmbed by remember(market.symbol) { mutableStateOf(false) }
>>>>>>> f78e222c67aeb09e84429e3f5b0ab5e2be289ddb
    var chartAvailable by remember(market.symbol) { mutableStateOf<Boolean?>(null) }
    var chartReloadKey by remember(market.symbol) { mutableStateOf(0) }
    var targetText by remember(market.symbol) { mutableStateOf("") }
    val marketMeta = remember(market.symbol) { TRACKED_PAIRS.first { it.symbol == market.symbol } }
    val trendColor = when {
        market.previous == null || market.quote == null -> palette.muted
        market.quote.price > market.previous -> palette.up
        market.quote.price < market.previous -> palette.red
        else -> palette.muted
    }
    val flash by animateFloatAsState(
        targetValue = if (market.previous != null && market.quote != null && market.quote.price != market.previous) 1f else 0f,
        animationSpec = tween(700),
        label = "flash",
    )
    DossierCard(modifier = Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                MonoLabel(market.symbol)
                Spacer(Modifier.height(6.dp))
                Text(
                    market.pair,
                    fontFamily = Dossier.fonts.spaceGrotesk,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 16.sp,
                    color = palette.bone,
                )
            }

        }
        Spacer(Modifier.height(14.dp))
        Row(verticalAlignment = Alignment.Bottom) {
            Text(
                market.quote?.display ?: "— — —",
                fontFamily = Dossier.fonts.jetbrainsMono,
                fontWeight = FontWeight.Medium,
                fontSize = 30.sp,
                color = if (flash > 0.01f) trendColor.copy(alpha = 0.55f + flash * 0.45f) else palette.bone,
                modifier = Modifier.weight(1f),
            )
            Text(
                if (market.online) "LIVE" else "OFFLINE",
                fontFamily = Dossier.fonts.jetbrainsMono,
                fontSize = 10.sp,
                letterSpacing = 1.6.sp,
                color = if (market.online) palette.up else palette.red,
            )
        }
        Spacer(Modifier.height(12.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
<<<<<<< HEAD
            MonoLabel("TRADINGVIEW ADVANCED CHART", palette.red, Modifier.weight(1f))
            when (chartAvailable) {
                null -> MonoLabel("LOADING", palette.muted)
                true -> MonoLabel("READY", palette.up)
                false -> Text(
                    "RETRY",
                    Modifier.clip(RoundedCornerShape(4.dp)).clickable {
                        chartAvailable = null
                        chartReloadKey++
                    }.padding(horizontal = 7.dp, vertical = 5.dp),
                    fontFamily = Dossier.fonts.jetbrainsMono,
                    fontSize = 9.sp,
                    color = palette.red,
                )
            }
        }
        Spacer(Modifier.height(7.dp))
        Box(Modifier.fillMaxWidth()) {
            TradingViewChartEmbed(
                symbol = market.symbol,
                darkTheme = palette.dark,
                modifier = Modifier.fillMaxWidth(),
                height = 330.dp,
                reloadKey = chartReloadKey,
                onAvailability = { available -> chartAvailable = available },
            )
            if (chartAvailable == null) {
                Text(
                    "Loading TradingView chart…",
                    Modifier.align(Alignment.Center).clip(RoundedCornerShape(3.dp))
                        .background(palette.panel.copy(alpha = 0.92f)).padding(8.dp),
                    fontFamily = Dossier.fonts.jetbrainsMono,
                    fontSize = 9.sp,
                    color = palette.muted,
                )
            }
            if (chartAvailable == false) {
                Column(
                    Modifier.align(Alignment.Center).padding(16.dp)
                        .clip(RoundedCornerShape(5.dp)).background(palette.bg.copy(alpha = 0.96f))
                        .border(1.dp, palette.lineStrong, RoundedCornerShape(5.dp)).padding(14.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    MonoLabel("TRADINGVIEW CHART UNAVAILABLE", palette.red)
                    Text(
                        "TradingView could not load. Check the connection and retry.",
                        fontFamily = Dossier.fonts.inter,
                        fontSize = 11.sp,
                        color = palette.muted,
                    )
                    DossierButton(
                        "Retry TradingView",
                        onClick = {
                            chartAvailable = null
                            chartReloadKey++
                        },
                        variant = ButtonVariant.GHOST,
                    )
                }
            }
            if (drawOpen && chartAvailable != false) {
=======
            MonoLabel("PRICE CHART · ${intervalLabel(interval)}", palette.red, Modifier.weight(1f))
            Text(
                if (useEmbed) "EMBED" else "NATIVE",
                Modifier.clip(RoundedCornerShape(3.dp)).clickable { useEmbed = !useEmbed }
                    .padding(horizontal = 7.dp, vertical = 5.dp),
                fontFamily = Dossier.fonts.jetbrainsMono,
                fontSize = 9.sp,
                letterSpacing = 1.sp,
                color = if (useEmbed) palette.red else palette.muted,
            )
        }
        Spacer(Modifier.height(7.dp))
        Box(Modifier.fillMaxWidth().height(330.dp)) {
            if (useEmbed) {
                TradingViewChartEmbed(
                    symbol = market.symbol,
                    darkTheme = palette.dark,
                    modifier = Modifier.fillMaxWidth(),
                    height = 330.dp,
                    reloadKey = chartReloadKey,
                    onAvailability = { available -> chartAvailable = available },
                )
                if (chartAvailable == null) {
                    Text(
                        "Loading TradingView widget…",
                        Modifier.align(Alignment.Center).clip(RoundedCornerShape(3.dp))
                            .background(palette.panel.copy(alpha = 0.92f)).padding(8.dp),
                        fontFamily = Dossier.fonts.jetbrainsMono,
                        fontSize = 9.sp,
                        color = palette.muted,
                    )
                }
                if (chartAvailable == false) {
                    Column(
                        Modifier.align(Alignment.Center).padding(16.dp)
                            .clip(RoundedCornerShape(5.dp)).background(palette.bg.copy(alpha = 0.96f))
                            .border(1.dp, palette.lineStrong, RoundedCornerShape(5.dp)).padding(14.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        MonoLabel("WIDGET UNAVAILABLE", palette.red)
                        Text(
                            "The TradingView iframe could not load on this network. The native chart draws the same candles.",
                            fontFamily = Dossier.fonts.inter,
                            fontSize = 11.sp,
                            color = palette.muted,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            DossierButton(
                                "Retry",
                                onClick = {
                                    chartAvailable = null
                                    chartReloadKey++
                                },
                                variant = ButtonVariant.GHOST,
                            )
                            DossierButton("Use native", onClick = { useEmbed = false }, variant = ButtonVariant.GHOST)
                        }
                    }
                }
            } else {
                PriceChart(
                    candles = chart.candles,
                    liveSeries = tickHistory,
                    precision = marketMeta.fixed,
                    modifier = Modifier.fillMaxWidth().height(330.dp),
                )
                if (chart.candles.isEmpty() && tickHistory.size < 2) {
                    Text(
                        "Requesting TradingView candles…",
                        Modifier.align(Alignment.Center).clip(RoundedCornerShape(3.dp))
                            .background(palette.panel.copy(alpha = 0.92f)).padding(8.dp),
                        fontFamily = Dossier.fonts.jetbrainsMono,
                        fontSize = 9.sp,
                        color = palette.muted,
                    )
                }
            }
            if (drawOpen) {
>>>>>>> f78e222c67aeb09e84429e3f5b0ab5e2be289ddb
                AlertPriceOverlay(
                    modifier = Modifier.fillMaxWidth().height(306.dp),
                    livePrice = market.quote?.price,
                    rangePct = marketMeta.rangePct,
                    fixed = marketMeta.fixed,
                    targetText = targetText,
                    onTarget = { targetText = it },
                )
            }
        }
<<<<<<< HEAD
=======
        Spacer(Modifier.height(9.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            CHART_INTERVALS.forEach { option ->
                IntervalChip(option.second, option.first == interval) { onInterval(option.first) }
                Spacer(Modifier.width(5.dp))
            }
            Spacer(Modifier.weight(1f))
        }
        Spacer(Modifier.height(6.dp))
        Text(
            if (useEmbed) {
                "Embed dedicated widget · " + when (chartAvailable) {
                    null -> "loading…"
                    true -> "ready"
                    false -> "unavailable"
                }
            } else {
                chart.status
            },
            fontFamily = Dossier.fonts.jetbrainsMono,
            fontSize = 9.sp,
            lineHeight = 12.sp,
            color = palette.dim,
            maxLines = 2,
        )
>>>>>>> f78e222c67aeb09e84429e3f5b0ab5e2be289ddb
        Spacer(Modifier.height(12.dp))
        DossierButton(
            text = if (drawOpen) "Cancel draw" else "Draw alert line",
            onClick = { drawOpen = !drawOpen },
            variant = ButtonVariant.GHOST,
            leadingIcon = Icons.Filled.ShowChart,
            modifier = Modifier.fillMaxWidth(),
        )
        AnimatedVisibility(visible = drawOpen) {
            AlertDrawPanel(
                market = market,
                targetText = targetText,
                onTargetText = { targetText = it },
                onClose = { drawOpen = false },
                onCreate = { target, note, channel, cb ->
                    onCreate(market.pair, target, note, channel, cb)
                },
            )
        }
    }
}

/**
 * The website's pa-overlay: a draggable horizontal line over the chart.
 * Y <-> price mapping around the live price uses the same formulas as main.html:
 *   ratio  = 0.5 - y/h
 *   price  = live * (1 + ratio * 2 * rangePct)
 */
@Composable
private fun AlertPriceOverlay(
    modifier: Modifier,
    livePrice: Double?,
    rangePct: Double,
    fixed: Int,
    targetText: String,
    onTarget: (String) -> Unit,
) {
    val palette = Dossier.colors
    var heightPx by remember { mutableStateOf(0f) }
    val live = livePrice?.takeIf { it.isFinite() && it > 0.0 }
    val currentLive by rememberUpdatedState(live)
    val currentOnTarget by rememberUpdatedState(onTarget)
    val target = targetText.toDoubleOrNull()?.takeIf { it.isFinite() && it > 0.0 }
    val lineY = if (target != null && live != null && heightPx > 8f) {
        val ratio = (target / live - 1.0) / (2.0 * rangePct)
        (heightPx * (0.5 - ratio)).toFloat().coerceIn(4f, heightPx - 4f)
    } else null
    val lineColor = when {
        target == null || live == null -> palette.bone
        target >= live -> palette.up
        else -> palette.red
    }

    fun yToPrice(y: Float): String? {
        val current = currentLive ?: return null
        val h = heightPx
        if (h <= 8f) return null
        val ratio = 0.5 - y.coerceIn(4f, h - 4f) / h
        val price = current * (1.0 + ratio * 2.0 * rangePct)
        return String.format(Locale.US, "%.${fixed}f", price)
    }

    Box(modifier.onSizeChanged { heightPx = it.height.toFloat().coerceAtLeast(1f) }) {
        Canvas(Modifier.fillMaxSize()) {
            lineY?.let { y ->
                drawLine(
                    color = lineColor,
                    start = Offset(0f, y),
                    end = Offset(size.width, y),
                    strokeWidth = 2.5.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(14.dp.toPx(), 9.dp.toPx()), 0f),
                )
            }
        }
        if (live != null) {
            Box(
                Modifier.fillMaxSize()
                    .pointerInput(rangePct, fixed, heightPx) {
                        detectTapGestures { offset -> yToPrice(offset.y)?.let(currentOnTarget) }
                    }
                    .pointerInput(rangePct, fixed, heightPx) {
                        detectDragGestures(
                            onDragStart = { offset -> yToPrice(offset.y)?.let(currentOnTarget) },
                        ) { change, _ ->
                            yToPrice(change.position.y)?.let(currentOnTarget)
                            change.consume()
                        }
                    },
            )
        } else {
            Text(
                "Waiting for a TradingView quote",
                fontFamily = Dossier.fonts.jetbrainsMono,
                fontSize = 10.sp,
                color = palette.muted,
                modifier = Modifier.align(Alignment.Center).padding(8.dp),
            )
        }
        lineY?.let { y ->
            Box(
                Modifier.align(Alignment.TopStart)
                    .offset {
                        val top = (y.roundToInt() - 25.dp.roundToPx()).coerceIn(0, (heightPx - 24.dp.toPx()).roundToInt().coerceAtLeast(0))
                        IntOffset(12.dp.roundToPx(), top)
                    }
                    .clip(RoundedCornerShape(4.dp))
                    .background(lineColor)
                    .padding(horizontal = 8.dp, vertical = 4.dp),
            ) {
                Text(targetText, fontFamily = Dossier.fonts.jetbrainsMono, fontSize = 11.sp, color = Color.White)
            }
        }
    }
}

@Composable
private fun AlertDrawPanel(
    market: MarketUi,
    targetText: String,
    onTargetText: (String) -> Unit,
    onClose: () -> Unit,
    onCreate: (target: String, note: String, channel: String, cb: (Boolean, String) -> Unit) -> Unit,
) {
    val palette = Dossier.colors
    val live = market.quote?.price

    var note by remember(market.symbol) { mutableStateOf("") }
    var channel by remember(market.symbol) { mutableStateOf(AlertFactory.CHANNELS.first()) }
    var status by remember(market.symbol) { mutableStateOf<String?>(null) }
    var statusOk by remember(market.symbol) { mutableStateOf(true) }
    val targetDouble = targetText.toDoubleOrNull()

    LaunchedEffect(statusOk, status) {
        if (statusOk && status != null) {
            delay(1_500)
            onClose()
        }
    }

    Column(Modifier.fillMaxWidth().padding(top = 12.dp)) {
        MonoLabel(
            if (live == null) "NO QUOTE YET — TYPE A PRICE OR WAIT FOR STREAM" else "DRAG THE DASHED LINE OR TYPE A TARGET",
            if (live == null) palette.red else palette.dim,
        )
        Spacer(Modifier.height(10.dp))
        DossierTextField(
            value = targetText,
            onValueChange = { onTargetText(normalizeNumber(it)) },
            label = "Alert price",
            placeholder = "e.g. ${market.quote?.display ?: "—"}",
        )
        Spacer(Modifier.height(10.dp))
        MonoLabel("Channel", palette.dim)
        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AlertFactory.CHANNELS.forEach { c ->
                val active = c == channel
                Box(
                    Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(999.dp))
                        .background(if (active) palette.bone else palette.panel)
                        .border(1.dp, if (active) palette.bone else palette.lineStrong, RoundedCornerShape(999.dp))
                        .clickable { channel = c }
                        .padding(vertical = 9.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        c,
                        fontFamily = Dossier.fonts.jetbrainsMono,
                        fontSize = 10.5.sp,
                        color = if (active) palette.bg else palette.muted,
                    )
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        DossierTextField(
            value = note,
            onValueChange = { if (it.length <= 500) note = it },
            label = "Custom note",
            placeholder = "e.g. good for sell (optional)",
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            MonoLabel("${note.length} / 500", palette.dim)
        }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            DossierButton(
                text = "Create Alert",
                onClick = {
                    val finalNote = note.ifBlank { "Chart $targetText" }
                    onCreate(targetText, finalNote, channel) { ok, msg ->
                        statusOk = ok
                        status = msg
                    }
                },
                enabled = targetDouble != null && targetDouble > 0,
                modifier = Modifier.weight(1f),
            )
            DossierButton(
                text = "Cancel",
                onClick = onClose,
                variant = ButtonVariant.GHOST,
            )
        }
        status?.let { msg ->
            Spacer(Modifier.height(8.dp))
            MonoLabel(if (statusOk) "✓ $msg" else "✕ $msg", if (statusOk) palette.up else palette.red)
        }
    }
}

@Composable
private fun <T> kotlinx.coroutines.flow.StateFlow<T>.collectAsStateCompat() =
    this.collectAsState()
<<<<<<< HEAD
=======

/** Timeframes offered above the chart, mirroring TradingView's shortcodes. */
private val CHART_INTERVALS = listOf(
    "5" to "5M",
    "15" to "15M",
    "1H" to "1H",
    "4H" to "4H",
    "1D" to "1D",
)

private fun intervalLabel(interval: String): String =
    CHART_INTERVALS.firstOrNull { it.first == interval }?.second ?: interval

@Composable
private fun IntervalChip(text: String, active: Boolean, onClick: () -> Unit) {
    val palette = Dossier.colors
    Text(
        text,
        Modifier
            .clip(RoundedCornerShape(3.dp))
            .background(if (active) palette.bone else Color.Transparent)
            .border(1.dp, if (active) palette.bone else palette.line, RoundedCornerShape(3.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 9.dp, vertical = 5.dp),
        fontFamily = Dossier.fonts.jetbrainsMono,
        fontSize = 9.sp,
        letterSpacing = 0.8.sp,
        color = if (active) palette.bg else palette.muted,
    )
}
>>>>>>> f78e222c67aeb09e84429e3f5b0ab5e2be289ddb
