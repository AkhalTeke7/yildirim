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
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.ShowChart
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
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
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.Locale

data class MarketUi(
    val pair: String,
    val symbol: String,
    val fixed: Int,
    val quote: PriceQuote?,
    val previous: Double?,
    val history: List<Double>,
    val online: Boolean,
)

class MarketsViewModel(app: Application) : AndroidViewModel(app) {
    private val container = app as PriceAlertApp

    private val _state = MutableStateFlow<List<MarketUi>>(
        TRACKED_PAIRS.map { MarketUi(it.pair, it.symbol, it.fixed, null, null, emptyList(), false) }
    )
    val state: StateFlow<List<MarketUi>> = _state.asStateFlow()

    private val _refreshing = MutableStateFlow(false)
    val refreshing = _refreshing.asStateFlow()

    init {
        viewModelScope.launch {
            while (isActive) {
                refresh()
                delay(10_000)
            }
        }
    }

    fun refresh() {
        viewModelScope.launch {
            _refreshing.value = true
            try {
                val prices = container.priceApi.fetchPrices()
                _state.value = _state.value.map { ui ->
                    val quote = prices[ui.symbol]
                    val history = quote?.let { (ui.history + it.price).takeLast(40) } ?: ui.history
                    ui.copy(
                        quote = quote,
                        previous = ui.quote?.price,
                        history = history,
                        online = quote != null,
                    )
                }
                // While the app is open, evaluate local alerts against the fresh feed.
                runCatching { container.alertEngine.check() }
            } catch (_: Exception) {
                _state.value = _state.value.map { it.copy(online = false) }
            } finally {
                _refreshing.value = false
            }
        }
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MarketsScreen(
    hiddenPairs: List<String>,
    onHiddenChange: (List<String>) -> Unit,
    onOpenSettings: () -> Unit,
    viewModel: MarketsViewModel = androidx.lifecycle.viewmodel.compose.viewModel(),
) {
    val palette = Dossier.colors
    val markets by viewModel.state.collectAsStateCompat()
    val visible = markets.filter { it.pair !in hiddenPairs }
    val hidden = markets.filter { it.pair in hiddenPairs }

    LaunchedEffect(Unit) { viewModel.refresh() }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            SectionLabel(rune = "𐱅", text = "Markets")
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "Live tracked instruments",
                    fontFamily = Dossier.fonts.fraunces,
                    fontSize = 24.sp,
                    color = palette.bone,
                    modifier = Modifier.weight(1f),
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    PulseDot(if (visible.any { it.online }) palette.up else palette.red)
                    Spacer(Modifier.size(8.dp))
                    MonoLabel(
                        if (visible.any { it.online }) "Online" else "Offline",
                        if (visible.any { it.online }) palette.up else palette.red,
                    )
                }
            }
            if (visible.none { it.online }) {
                Spacer(Modifier.height(8.dp))
                Box(
                    Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .border(1.dp, palette.line, RoundedCornerShape(6.dp))
                        .clickable(onClick = onOpenSettings)
                        .padding(12.dp)
                        .fillMaxWidth(),
                ) {
                    Text(
                        "Prices load directly from TradingView — connect to the internet and pull to refresh.",
                        fontFamily = Dossier.fonts.inter,
                        fontSize = 12.5.sp,
                        color = palette.muted,
                    )
                }
            }
        }

        items(visible, key = { it.symbol }) { market ->
            FadeUp {
                MarketCard(
                    market = market,
                    onHide = { onHiddenChange(hiddenPairs + market.pair) },
                    onCreate = viewModel::createChartAlert,
                )
            }
        }

        if (hidden.isNotEmpty()) {
            item {
                Spacer(Modifier.height(4.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    hidden.forEach { m ->
                        Box(
                            Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .border(1.dp, palette.lineStrong, RoundedCornerShape(999.dp))
                                .clickable { onHiddenChange(hiddenPairs - m.pair) }
                                .padding(horizontal = 12.dp, vertical = 7.dp),
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Filled.Add, null, tint = palette.muted, modifier = Modifier.size(13.dp))
                                Spacer(Modifier.size(6.dp))
                                Text(
                                    m.pair,
                                    fontFamily = Dossier.fonts.jetbrainsMono,
                                    fontSize = 10.5.sp,
                                    color = palette.muted,
                                )
                            }
                        }
                    }
                }
            }
        }
        item { Spacer(Modifier.height(8.dp)) }
    }
}

@Composable
private fun MarketCard(
    market: MarketUi,
    onHide: () -> Unit,
    onCreate: (String, String, String, String, (Boolean, String) -> Unit) -> Unit,
) {
    val palette = Dossier.colors
    var drawOpen by remember(market.symbol) { mutableStateOf(false) }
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
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (market.online) PulseDot(palette.up, 7.dp)
                Spacer(Modifier.size(10.dp))
                Box(
                    Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .border(1.dp, palette.line, RoundedCornerShape(999.dp))
                        .clickable(onClick = onHide)
                        .padding(horizontal = 9.dp, vertical = 5.dp),
                ) {
                    Icon(Icons.Filled.Remove, "Hide chart", tint = palette.dim, modifier = Modifier.size(13.dp))
                }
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
        Sparkline(market.history, trendColor)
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
private fun AlertDrawPanel(
    market: MarketUi,
    onClose: () -> Unit,
    onCreate: (target: String, note: String, channel: String, cb: (Boolean, String) -> Unit) -> Unit,
) {
    val palette = Dossier.colors
    val meta = TRACKED_PAIRS.first { it.symbol == market.symbol }
    val live = market.quote?.price

    var targetText by remember(market.symbol) { mutableStateOf("") }
    var note by remember(market.symbol) { mutableStateOf("") }
    var channel by remember(market.symbol) { mutableStateOf(AlertFactory.CHANNELS.first()) }
    var status by remember(market.symbol) { mutableStateOf<String?>(null) }
    var statusOk by remember(market.symbol) { mutableStateOf(true) }
    var heightPx by remember(market.symbol) { mutableStateOf(1f) }

    fun yToPrice(y: Float): String? {
        val p = live ?: return null
        val h = heightPx.coerceAtLeast(1f)
        val clamped = y.coerceIn(4f, h - 4f)
        val ratio = 0.5 - clamped / h
        val price = p * (1 + ratio * 2 * meta.rangePct)
        return String.format(Locale.US, "%.${meta.fixed}f", price)
    }

    fun priceToY(price: Double): Float? {
        val p = live ?: return null
        val h = heightPx.coerceAtLeast(1f)
        val ratio = (price / p - 1) / (2 * meta.rangePct)
        return (h * (0.5 - ratio)).toFloat().coerceIn(4f, h - 4f)
    }

    val targetDouble = targetText.toDoubleOrNull()
    val lineY = targetDouble?.let { priceToY(it) }
    val lineColor = when {
        targetDouble == null || live == null -> palette.bone
        targetDouble >= live -> palette.up
        else -> palette.red
    }

    LaunchedEffect(statusOk, status) {
        if (statusOk && status != null) {
            delay(1_500)
            onClose()
        }
    }

    Column(Modifier.fillMaxWidth().padding(top = 12.dp)) {
        MonoLabel("Drag or tap the chart to set the target", palette.dim)
        Spacer(Modifier.height(8.dp))
        Box(
            Modifier
                .fillMaxWidth()
                .height(180.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(palette.panel2)
                .border(1.dp, palette.line, RoundedCornerShape(6.dp))
                .onSizeChanged { heightPx = it.height.toFloat() },
        ) {
            Canvas(Modifier.fillMaxSize()) {
                drawSparkline(market.history, palette.muted, palette.lineFaint)
                // Live-price reference at the vertical center.
                drawLine(
                    color = palette.lineStrong,
                    start = Offset(0f, size.height / 2f),
                    end = Offset(size.width, size.height / 2f),
                    strokeWidth = 1f,
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 8f), 0f),
                )
                lineY?.let { y ->
                    drawLine(
                        color = lineColor,
                        start = Offset(0f, y),
                        end = Offset(size.width, y),
                        strokeWidth = 2.5f,
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(14f, 9f), 0f),
                    )
                }
            }
            if (live != null) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .pointerInput(market.symbol) {
                            detectTapGestures { offset ->
                                yToPrice(offset.y)?.let { targetText = it }
                            }
                        }
                        .pointerInput(market.symbol) {
                            detectDragGestures(
                                onDragStart = { offset -> yToPrice(offset.y)?.let { targetText = it } },
                            ) { change, _ ->
                                yToPrice(change.position.y)?.let { targetText = it }
                            }
                        },
                )
            }
            // Price tag riding on the dragged line.
            lineY?.let { y ->
                Box(
                    Modifier
                        .align(Alignment.TopStart)
                        .offset { IntOffset(12, (y - 26f).roundToInt()) }
                        .clip(RoundedCornerShape(4.dp))
                        .background(lineColor)
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                ) {
                    Text(
                        targetText,
                        fontFamily = Dossier.fonts.jetbrainsMono,
                        fontSize = 11.sp,
                        color = Color.White,
                    )
                }
            }
            if (live == null) {
                Text(
                    "Waiting for the live price to arm the drag line",
                    fontFamily = Dossier.fonts.inter,
                    fontSize = 11.5.sp,
                    color = palette.muted,
                    modifier = Modifier.align(Alignment.Center).padding(16.dp),
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        DossierTextField(
            value = targetText,
            onValueChange = { targetText = normalizeNumber(it) },
            label = "Alert price",
            placeholder = "or type the target — e.g. ${market.quote?.display ?: "—"}",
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
private fun Sparkline(values: List<Double>, tint: Color) {
    val palette = Dossier.colors
    Canvas(
        Modifier
            .fillMaxWidth()
            .height(46.dp)
    ) {
        drawSparkline(values, tint, palette.lineFaint)
    }
}

/** Shared sparkline path math used by both the collapsed card and the drag overlay. */
private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawSparkline(
    values: List<Double>,
    tint: Color,
    faint: Color,
) {
    if (values.size < 2) {
        drawLine(faint, Offset(0f, size.height / 2), Offset(size.width, size.height / 2), 1f)
        return
    }
    val min = values.min()
    val max = values.max()
    val range = (max - min).takeIf { it > 0 } ?: 1.0
    val stepX = size.width / (values.size - 1)
    val line = Path()
    val fill = Path()
    values.forEachIndexed { i, v ->
        val x = i * stepX
        val y = size.height - ((v - min) / range).toFloat() * (size.height - 6f) - 3f
        if (i == 0) {
            line.moveTo(x, y)
            fill.moveTo(x, size.height)
            fill.lineTo(x, y)
        } else {
            line.lineTo(x, y)
            fill.lineTo(x, y)
        }
        if (i == values.lastIndex) {
            fill.lineTo(x, size.height)
            fill.close()
        }
    }
    drawPath(
        fill,
        brush = androidx.compose.ui.graphics.Brush.verticalGradient(
            listOf(tint.copy(alpha = 0.22f), Color.Transparent)
        ),
    )
    drawPath(line, color = tint, style = Stroke(width = 2f))
}

@Composable
private fun <T> kotlinx.coroutines.flow.StateFlow<T>.collectAsStateCompat() =
    this.collectAsState()
