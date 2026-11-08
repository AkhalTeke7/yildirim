package com.pricealert.dossier.ui.markets

import android.app.Activity
import android.app.Application
import android.graphics.drawable.ColorDrawable
import android.os.Build
import android.content.Context
import android.content.ContextWrapper
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Circle
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.LineStyle
import androidx.compose.material.icons.filled.LineWeight
import androidx.compose.material.icons.filled.Opacity
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CropSquare
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.LinkOff
import androidx.compose.material.icons.filled.DragIndicator
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.automirrored.filled.ShowChart
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.filled.Timeline
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import com.pricealert.dossier.ui.i18n.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import java.text.SimpleDateFormat
import java.util.Date
import androidx.compose.ui.window.DialogWindowProvider
import android.widget.Toast
import android.view.WindowManager
import android.view.Gravity
import android.view.View
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.pricealert.dossier.PriceAlertApp
import com.pricealert.dossier.alert.AlertFactory
import com.pricealert.dossier.alert.StructureConfirmationConfig
import com.pricealert.dossier.ui.alerts.AlertConditionPicker
import com.pricealert.dossier.data.db.ChartIndicatorEntity
import com.pricealert.dossier.journal.JournalCapture
import com.pricealert.dossier.journal.JournalCaptureService
import com.pricealert.dossier.ui.journal.JournalImageRef
import com.pricealert.dossier.ui.journal.SendToJournalSheet
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import com.pricealert.dossier.journal.JournalSendResult
import com.pricealert.dossier.backtest.ReplayClock
import com.pricealert.dossier.data.AppSettings
import com.pricealert.dossier.data.CandleAppearance
import com.pricealert.dossier.data.PriceQuote
import com.pricealert.dossier.data.local.ChartSnapshot
import com.pricealert.dossier.data.local.ChartPaneLayout
import com.pricealert.dossier.data.local.ChartTimeframe
import com.pricealert.dossier.data.local.DEFAULT_CHART_INTERVAL
import com.pricealert.dossier.data.local.TradingViewChartFeed
import com.pricealert.dossier.data.TRACKED_PAIRS
import com.pricealert.dossier.data.normalizeNumber
import com.pricealert.dossier.ui.components.ColorPickerDialog
import com.pricealert.dossier.ui.components.ColorSwatch
import com.pricealert.dossier.ui.components.LineIcon
import com.pricealert.dossier.ui.components.ButtonVariant
import com.pricealert.dossier.ui.components.DossierButton
import com.pricealert.dossier.ui.components.DossierCard
import com.pricealert.dossier.ui.components.DossierTextField
import com.pricealert.dossier.ui.components.FadeUp
import com.pricealert.dossier.ui.components.MonoLabel
import com.pricealert.dossier.ui.components.PulseDot
import com.pricealert.dossier.ui.components.SectionLabel
import com.pricealert.dossier.ui.indicators.IndicatorLayer
import com.pricealert.dossier.ui.indicators.IndicatorsPanel
import com.pricealert.dossier.ui.indicators.IndicatorsViewModel
import com.pricealert.dossier.ui.theme.DayPalette
import com.pricealert.dossier.ui.theme.Dossier
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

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

    /** Native OHLC chart state, drawn by [PriceChart] from TradingView's chart socket. */
    val chartState: StateFlow<ChartSnapshot> = container.chartFeed.state

    /** Candle colours and saved drawings, shared with the chart toolbar. */
    val settings: StateFlow<AppSettings> = container.settings.settings
        .stateIn(viewModelScope, SharingStarted.Eagerly, AppSettings())


    fun updateCandleAppearance(transform: (CandleAppearance) -> CandleAppearance) = viewModelScope.launch {
        container.settings.updateCandleAppearance(transform)
    }

    /** Switches the chart surface and the candle pair that belongs with it. */
    fun setChartSkin(skin: ChartSkinColors) = viewModelScope.launch {
        container.settings.setChartSkin(skin.id, skin.bull, skin.bear)
    }

    /** Paints the chart on another background; 0 returns to the skin's own surface. */
    fun setChartBackground(argb: Long) = viewModelScope.launch {
        container.settings.setChartBackground(argb)
    }

    /** Stars or unstars one drawing tool; the rail and the palette share the list. */
    fun togglePinnedTool(tool: DrawingTool) = viewModelScope.launch {
        container.settings.togglePinnedDrawingTool(tool.id)
    }

    /** Replaces the drawing list for one chart ("SYMBOL|INTERVAL"). */
    private val drawingHistories = mutableMapOf<String, DrawingHistory>()

    fun updateDrawings(key: String, transform: (List<ChartDrawing>) -> List<ChartDrawing>) = viewModelScope.launch {
        container.settings.updateChartDrawings { all ->
            val history = drawingHistories.getOrPut(key) { DrawingHistory() }
            ChartDrawings.encode(all, key, history.change(ChartDrawings.decode(all, key), transform))
        }
    }

    fun undoDrawing(key: String) = viewModelScope.launch {
        container.settings.updateChartDrawings { all ->
            val history = drawingHistories.getOrPut(key) { DrawingHistory() }
            ChartDrawings.encode(all, key, history.undo(ChartDrawings.decode(all, key)))
        }
    }

    fun redoDrawing(key: String) = viewModelScope.launch {
        container.settings.updateChartDrawings { all ->
            val history = drawingHistories.getOrPut(key) { DrawingHistory() }
            ChartDrawings.encode(all, key, history.redo(ChartDrawings.decode(all, key)))
        }
    }

    /** Requested candle history for the active shared chart (300…5000 bars). */
    fun setRequestedBars(bars: Int) {
        val active = container.chartFeed.state.value
        if (active.symbol.isBlank()) return
        container.chartFeed.open(active.symbol, active.interval, bars)
    }

    /** Point the shared chart feed at the selected market. */
    fun selectChart(symbol: String, interval: String) {
        container.chartFeed.open(symbol, interval)
    }

    /** Split view: how many charts share the screen, and the extra panes' feeds. */
    val paneLayout: StateFlow<ChartPaneLayout> = container.chartPanes.layout
    val paneFeeds: StateFlow<List<TradingViewChartFeed>> = container.chartPanes.extra

    /** The layout menu writes the arrangement the user picked. */
    fun setPaneLayout(layout: ChartPaneLayout) = container.chartPanes.setLayout(layout)

    /** Points an extra pane at an instrument; pane 0 keeps [selectChart]. */
    fun selectPane(index: Int, symbol: String, interval: String) {
        container.chartPanes.open(index, symbol, interval)
    }

    init {
        // A feed that refuses to start must not take the screen down with it: the
        // UI shows its own "offline" state and the watchdog retries.
        runCatching { container.tradingViewFeed.acquire(this) }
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
            }
        }
        viewModelScope.launch {
            container.tradingViewFeed.status.collect { status ->
                _feedStatus.value = status
                // A REST fallback is still a live feed: only a full disconnect
                // clears the online flags, otherwise prices would blink offline
                // on every socket retry.
                if (status == "Disconnected") {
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
        // The chart feed stays attached on purpose: its last bars are cached, so
        // coming back to this screen shows the chart immediately instead of
        // waiting for a fresh 300-bar download every single time.
        container.tradingViewFeed.release(this)
        super.onCleared()
    }

    /** Drag-line / manual alert creation straight from a chart card. */
    fun createChartAlert(
        pair: String,
        targetRaw: String,
        note: String,
        channel: String,
        confirmationMode: String,
        onResult: (ok: Boolean, message: String) -> Unit,
    ) = viewModelScope.launch {
        val result = AlertFactory.create(container, pair, targetRaw, note, channel, confirmationMode = confirmationMode)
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
    val chart by viewModel.chartState.collectAsStateCompat()
    val settings by viewModel.settings.collectAsStateCompat()
    var interval by remember { mutableStateOf(DEFAULT_CHART_INTERVAL) }
    var selectedPair by remember { mutableStateOf(TRACKED_PAIRS.first().pair) }
    var pairMenuOpen by remember { mutableStateOf(false) }
    var indicatorsOpen by remember { mutableStateOf(false) }
    val selectedMarket = markets.firstOrNull { it.pair == selectedPair } ?: markets.firstOrNull()
    // Pinned drawing tools: comma-separated ids in settings, read once here so the
    // card strip and the full-screen rail see the same list. This must stay in the
    // composable body — inside `LazyColumn`'s content block the receiver is
    // `LazyListScope`, where `remember` is not a composable call.
    val pinnedToolIds = remember(settings.pinnedDrawingTools) {
        settings.pinnedDrawingTools.split(',').map(String::trim).filter(String::isNotEmpty)
    }
    val isOnline = selectedMarket?.online == true
    // Split view: the layout, the extra panes, and which pane the controls drive.
    val paneLayout by viewModel.paneLayout.collectAsStateCompat()
    val paneFeeds by viewModel.paneFeeds.collectAsStateCompat()
    var focusedPane by remember { mutableStateOf(0) }
    // A narrower layout hides the panes, so focus has to come back to the shared chart.
    LaunchedEffect(paneLayout) { if (focusedPane >= paneLayout.count) focusedPane = 0 }
    // Every chart owns its own indicator view model. One shared model bound to
    // the focused pane could only paint overlays on that one chart, and its
    // hidden eyes applied to the whole grid. Keyed by pane index, each model
    // follows that pane's symbol|interval and its own candle feed.
    val paneIndicators = mutableListOf<PaneIndicators>()
    for (index in 0 until paneLayout.count) {
        key(index) {
            val snapshot = paneSnapshot(index, chart, paneFeeds)
            paneIndicators += rememberPaneIndicators(index, snapshot)
        }
    }
    val focusedUi = paneIndicators.getOrNull(focusedPane)?.ui
    val focusedSymbol = focusedUi?.symbol?.takeIf { it.isNotBlank() } ?: selectedMarket?.symbol.orEmpty()
    val focusedInterval = focusedUi?.interval?.takeIf { it.isNotBlank() } ?: interval

    LaunchedEffect(viewModel) { viewModel.refresh() }
    // The feed is shared with the web. Follow remote symbol/timeframe changes
    // instead of relabelling 1-minute candles as the phone's previous timeframe.
    LaunchedEffect(chart.symbol, chart.interval) {
        if (chart.symbol.isBlank()) {
            selectedMarket?.let { viewModel.selectChart(it.symbol, interval) }
        } else {
            TRACKED_PAIRS.firstOrNull { it.symbol == chart.symbol }?.let { selectedPair = it.pair }
            if (chart.interval.isNotBlank()) interval = chart.interval
        }
    }

    Box(Modifier.fillMaxSize()) {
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
                PulseDot(if (isOnline) palette.up else palette.red)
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
                            onClick = {
                                selectedPair = meta.pair
                                pairMenuOpen = false
                                if (focusedPane == 0) viewModel.selectChart(meta.symbol, interval)
                                else viewModel.selectPane(focusedPane, meta.symbol, interval)
                            },
                        )
                    }
                }
            }
            // A live feed needs no label: the status line only appears when
            // something is actually wrong, so the screen stays quiet.
            if (!isOnline) {
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        if (snapshotError != null) snapshotError.orEmpty() else feedStatus,
                        fontFamily = Dossier.fonts.inter,
                        fontSize = 11.sp,
                        color = palette.red,
                        modifier = Modifier.weight(1f),
                        maxLines = 2,
                    )
                    Text(
                        if (refreshing) "Refreshing…" else "Retry",
                        modifier = Modifier
                            .clip(RoundedCornerShape(4.dp))
                            .clickable(enabled = !refreshing) { viewModel.refresh() }
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        fontFamily = Dossier.fonts.jetbrainsMono,
                        fontSize = 9.5.sp,
                        color = palette.bone,
                    )
                }
            }
        }

        if (selectedMarket != null) {
            item(key = selectedMarket.symbol) {
                FadeUp {
                    MarketCard(
                        market = selectedMarket.copy(online = isOnline),
                        chart = if (chart.symbol == selectedMarket.symbol && chart.interval == interval) chart
                            else chart.copy(candles = emptyList(), loading = true, failed = false),
                        interval = interval,
                        paneIndicators = paneIndicators,
                        settings = settings,
                        onInterval = {
                            if (focusedPane == 0) {
                                interval = it
                                viewModel.selectChart(selectedMarket.symbol, it)
                            } else {
                                viewModel.selectPane(focusedPane, selectedMarket.symbol, it)
                            }
                        },
                        paneLayout = paneLayout,
                        paneFeeds = paneFeeds,
                        focusedPane = focusedPane,
                        onFocusPane = { focusedPane = it },
                        onChooseLayout = { layout ->
                            viewModel.setPaneLayout(layout)
                            focusedPane = 0
                        },
                        onIndicators = { indicatorsOpen = true },
                        onCandleAppearance = viewModel::updateCandleAppearance,
                        onSkin = viewModel::setChartSkin,
                        onBackground = viewModel::setChartBackground,
                        onDrawings = viewModel::updateDrawings,
                        onUndoDrawing = viewModel::undoDrawing,
                        onRedoDrawing = viewModel::redoDrawing,
                        onCreate = viewModel::createChartAlert,
                        onBars = viewModel::setRequestedBars,
                        pinnedTools = pinnedToolIds,
                        onTogglePin = viewModel::togglePinnedTool,
                    )
                }
            }
        }
        // Sessions and the pre-trade sheet were chapters of this page for a while;
        // they are destinations of their own again, with their own icons in the menu,
        // because a heading inside a scrolling list is not a place you can go back to.
        item { Spacer(Modifier.height(28.dp)) }
    }
        if (indicatorsOpen) {
            val focusedIndicators = paneIndicators.getOrNull(focusedPane) ?: paneIndicators.firstOrNull()
            if (focusedIndicators != null) {
                IndicatorsPanel(
                    viewModel = focusedIndicators.vm,
                    symbol = focusedSymbol.ifBlank { selectedMarket?.symbol.orEmpty() },
                    interval = focusedInterval.ifBlank { interval },
                    onClose = { indicatorsOpen = false },
                )
            }
        }
    }
}

/** Temporary chart controls: hiding here does not detach or change saved settings. */
@Composable
private fun QuickIndicatorList(
    indicators: List<ChartIndicatorEntity>, hidden: Set<String>, tables: Set<String>, expandedTables: Set<String>,
    expanded: Boolean, onExpanded: (Boolean) -> Unit, onVisibility: (String) -> Unit, onTable: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (indicators.isEmpty()) return
    val palette = Dossier.colors
    Column(modifier.widthIn(max = 260.dp).clip(RoundedCornerShape(8.dp))
        .background(palette.panel.copy(alpha = 0.96f)).border(1.dp, palette.line, RoundedCornerShape(8.dp))) {
        Row(Modifier.semantics { contentDescription = if (expanded) "Collapse indicators" else "Expand indicators" }
            .clickable { onExpanded(!expanded) }.padding(horizontal = 9.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.Timeline, contentDescription = null, tint = palette.muted, modifier = Modifier.size(15.dp))
            Text("Indicators · ${indicators.size}  ${if (expanded) "⌃" else "⌄"}",
                Modifier.padding(start = 6.dp), fontSize = 11.sp, color = palette.bone)
        }
        if (expanded) Column(Modifier.widthIn(max = 260.dp).heightIn(max = 160.dp).verticalScroll(rememberScrollState())) {
            indicators.forEach { item ->
                val visible = item.id !in hidden
                Row(Modifier.widthIn(min = 180.dp, max = 260.dp).padding(start = 9.dp, end = 3.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Text(item.title.ifBlank { "Indicator" }, Modifier.weight(1f), maxLines = 1,
                        overflow = TextOverflow.Ellipsis, fontSize = 11.sp,
                        color = if (visible) palette.bone else palette.muted)
                    Box(Modifier.size(36.dp).clip(RoundedCornerShape(5.dp))
                        .clickable { onVisibility(item.id) }, contentAlignment = Alignment.Center) {
                        Icon(if (visible) Icons.Filled.Visibility else Icons.Filled.VisibilityOff,
                            contentDescription = "${if (visible) "Hide" else "Show"} ${item.title}",
                            tint = if (visible) palette.bone else palette.muted, modifier = Modifier.size(17.dp))
                    }
                    if (item.id in tables) Box(Modifier.size(36.dp).clip(RoundedCornerShape(5.dp))
                        .background(if (item.id in expandedTables) palette.panel2 else Color.Transparent)
                        .clickable { onTable(item.id) }, contentAlignment = Alignment.Center) {
                        Icon(Icons.Filled.GridView, contentDescription = "${if (item.id in expandedTables) "Collapse" else "Show"} table for ${item.title}",
                            tint = palette.bone, modifier = Modifier.size(17.dp))
                    }
                }
            }
        }
    }
}

/**
 * One chart pane's indicator state. Split view gives every pane its own
 * attachments, overlays, hidden eyes and Order Blocks table controls; one list
 * over the whole grid used to make a hide on one chart switch the same overlay
 * off on every other chart.
 */
private data class PaneIndicatorUi(
    val index: Int,
    val symbol: String,
    val interval: String,
    val layers: List<IndicatorLayer>,
    val active: List<ChartIndicatorEntity>,
    val attachedCount: Int,
    val hidden: Set<String>,
    val tableIds: Set<String>,
    val expandedTables: Set<String>,
    val listExpanded: Boolean,
    val onListExpanded: (Boolean) -> Unit,
    val onVisibility: (String) -> Unit,
    val onTable: (String) -> Unit,
)

private data class PaneIndicators(
    val vm: IndicatorsViewModel,
    val ui: PaneIndicatorUi,
)

/** One indicator view model per pane, bound to that pane's own instrument. */
@Composable
private fun rememberPaneIndicators(index: Int, snapshot: ChartSnapshot): PaneIndicators {
    val vm: IndicatorsViewModel = androidx.lifecycle.viewmodel.compose.viewModel(key = "markets-indicators-$index")
    val attached by vm.attached.collectAsStateCompat()
    val runtimes by vm.runtimes.collectAsStateCompat()
    val hidden by vm.hidden.collectAsStateCompat()
    var listExpanded by remember(index) { mutableStateOf(false) }
    var expandedTables by remember(index) { mutableStateOf<Set<String>>(emptySet()) }
    val symbol = snapshot.symbol
    val interval = snapshot.interval
    LaunchedEffect(vm, symbol, interval, snapshot.candles) {
        if (symbol.isNotBlank() && interval.isNotBlank()) {
            vm.bindChart(symbol, interval)
            vm.setCandles(snapshot.candles)
        }
    }
    // A pane's view model is keyed by index, so it outlives a layout change.
    // Release its Room collector and cached overlays when the pane disappears.
    DisposableEffect(vm) { onDispose { vm.unbind() } }
    val active = attached.filter { it.visible }
    val tableIds = runtimes.filter { runtime ->
        runtime.inputs.any { it.title == "Show Order Blocks Table" }
    }.map { it.attachment.id }.toSet()
    val layers = remember(runtimes, hidden, expandedTables, tableIds) {
        runtimes.filter { it.attachment.visible && it.attachment.id !in hidden }.map { runtime ->
            val layer = runtime.asLayer()
            if (runtime.attachment.id in tableIds && runtime.attachment.id !in expandedTables)
                layer.copy(drawings = layer.drawings.copy(table = null)) else layer
        }
    }
    val ui = PaneIndicatorUi(
        index = index,
        symbol = symbol,
        interval = interval,
        layers = layers,
        active = active,
        attachedCount = attached.size,
        hidden = hidden,
        tableIds = tableIds,
        expandedTables = expandedTables,
        listExpanded = listExpanded,
        onListExpanded = { listExpanded = it },
        onVisibility = { id -> vm.setHidden(id, id !in hidden) },
        onTable = { id ->
            val expand = id !in expandedTables
            expandedTables = if (expand) expandedTables + id else expandedTables - id
            vm.setDashboardExpanded(id, expand)
        },
    )
    return PaneIndicators(vm, ui)
}

/** Pane 0 is the shared chart; panes 1..n stream from their own feed. */
@Composable
private fun paneSnapshot(index: Int, primary: ChartSnapshot, extra: List<TradingViewChartFeed>): ChartSnapshot {
    if (index == 0) return primary
    val feed = extra.getOrNull(index - 1) ?: return ChartSnapshot()
    return feed.state.collectAsStateCompat().value
}

@Composable
private fun MarketCard(
    market: MarketUi,
    chart: ChartSnapshot,
    interval: String,
    paneIndicators: List<PaneIndicators>,
    settings: AppSettings,
    onInterval: (String) -> Unit,
    onIndicators: () -> Unit,
    onCandleAppearance: ((CandleAppearance) -> CandleAppearance) -> Unit,
    onSkin: (ChartSkinColors) -> Unit,
    onBackground: (Long) -> Unit = {},
    onDrawings: (String, (List<ChartDrawing>) -> List<ChartDrawing>) -> Unit,
    onUndoDrawing: (String) -> Unit,
    onRedoDrawing: (String) -> Unit,
    onCreate: (String, String, String, String, String, (Boolean, String) -> Unit) -> Unit,
    onBars: (Int) -> Unit = {},
    paneLayout: ChartPaneLayout = ChartPaneLayout.SINGLE,
    paneFeeds: List<TradingViewChartFeed> = emptyList(),
    focusedPane: Int = 0,
    onFocusPane: (Int) -> Unit = {},
    onChooseLayout: (ChartPaneLayout) -> Unit = {},
    /** Drawing tools the trader starred; shared by the strip, the rail and the web. */
    pinnedTools: List<String> = emptyList(),
    onTogglePin: (DrawingTool) -> Unit = {},
) {
    // Single-chart views (the card and the full-screen dialog) read pane 0.
    // Split view hands the whole list to the grid, so every cell paints its own
    // overlays and its own collapsible indicator list.
    val primaryUi = paneIndicators.firstOrNull()?.ui
    val focusedUi = paneIndicators.getOrNull(focusedPane)?.ui
    val indicators = primaryUi?.layers.orEmpty()
    val indicatorCount = focusedUi?.attachedCount ?: primaryUi?.attachedCount ?: 0
    val quickIndicators = primaryUi?.active.orEmpty()
    val hiddenIndicatorIds = primaryUi?.hidden.orEmpty()
    val tableIndicatorIds = primaryUi?.tableIds.orEmpty()
    val expandedIndicatorTables = primaryUi?.expandedTables.orEmpty()
    val indicatorListExpanded = primaryUi?.listExpanded ?: false
    val onIndicatorListExpanded: (Boolean) -> Unit = { primaryUi?.onListExpanded?.invoke(it) }
    val onQuickIndicator: (String) -> Unit = { primaryUi?.onVisibility?.invoke(it) }
    val onQuickTable: (String) -> Unit = { primaryUi?.onTable?.invoke(it) }
    val paneUi = paneIndicators.map { it.ui }
    val palette = Dossier.colors
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val landscape = configuration.screenWidthDp > configuration.screenHeightDp
    // A wall of panes needs more room than one chart, or each cell is a stamp — and the
    // chart itself scales with the window, so both the single chart and the wall of
    // panes stop being a fixed number that looks wrong on the next phone.
    val chartHeight =
        chartHeightDp(configuration.screenWidthDp, configuration.screenHeightDp, paneLayout.count).dp

    var drawOpen by remember(market.symbol) { mutableStateOf(false) }
    var targetText by remember(market.symbol) { mutableStateOf("") }
    var tool by remember(market.symbol) { mutableStateOf(DrawingTool.NONE) }
    var colorSheet by remember(market.symbol) { mutableStateOf(false) }
    var fullscreen by remember(market.symbol) { mutableStateOf(false) }
    var layoutMenuOpen by remember { mutableStateOf(false) }
    // A replay borrows *this* chart: no second chart, no second window.
    val replay = rememberChartReplay(market.symbol)
    var replayPrompt by remember(market.symbol) { mutableStateOf(false) }
    // Send to journal: the file write runs on the card's scope, and the flag keeps
    // a second tap from filing the same chart twice while the first is encoding.
    val journalScope = rememberCoroutineScope()
    var journalBusy by remember(market.symbol) { mutableStateOf(false) }
    // While a replay runs the chart shows revealed history instead of the live
    // feed. Declared at the card's own scope — not inside a layout lambda — because
    // the journal action reads them and the action is needed by the full-screen
    // dialog as well as by the rail in the card.
    val replaying = replay?.active == true
    // The card's own timeframe rail is also the replay selector: no second row.
    val railInterval = if (replaying && replay != null) replay.intervalValue else interval
    val replayCandles = replay?.chartCandles.orEmpty()
    val onTimeframe: (String) -> Unit = { chosen ->
        if (replaying && replay != null && paneLayout.count == 1) {
            replay.setTimeframeFromInterval(journalScope, chosen)
        } else onInterval(chosen)
    }

    if (replayPrompt && replay != null) {
        ReplayStartDialog(replay, market.fixed, market.pair, onDismiss = { replayPrompt = false })
    }
    val drawingKey = ChartDrawings.key(market.symbol, railInterval)
    val drawings = remember(settings.chartDrawings, drawingKey) {
        ChartDrawings.decode(settings.chartDrawings, drawingKey)
    }
    // The send sheet opens first: the trader says what the trade is, picks the
    // strategies and attaches anything else before anything is filed. Only a
    // confirmed SEND writes to the journal (silent-save was the old behavior).
    var journalSheetOpen by remember(market.symbol) { mutableStateOf(false) }
    val timeframeLabel = if (replaying) "${replay?.timeframeLabel ?: "M1"} REPLAY" else intervalLabel(railInterval)
    val saveJournalEntry: (String, List<String>, List<String>, String) -> Unit = { note, strategies, extraUris, journal ->
        if (!journalBusy) {
            val chartBars = if (replaying) replayCandles else chart.candles
            journalBusy = true
            journalScope.launch {
                val repository = (context.applicationContext as PriceAlertApp).journal
                val extras = withContext(Dispatchers.IO) {
                    extraUris.mapIndexedNotNull { index, uri ->
                        runCatching { repository.storeImage(Uri.parse(uri)) }.getOrNull()
                            ?.let { path -> JournalImageRef(src = path, caption = "Attachment ${index + 1}", slot = index + 1) }
                    }
                }
                val result = runCatching {
                    JournalCaptureService.send(
                        context = context,
                        repository = repository,
                        capture = JournalCapture(
                            symbol = market.symbol,
                            pair = market.pair,
                            timeframeLabel = timeframeLabel,
                            candles = chartBars,
                            drawings = drawings,
                            note = note,
                            strategies = strategies,
                            extraImages = extras,
                            timeframeMinutes = if (replaying) replay?.timeframe ?: 0
                            else ReplayClock.minutesForInterval(railInterval),
                            journal = journal,
                        ),
                    )
                }.getOrElse { JournalSendResult.Failed(it.message ?: "Could not save the entry") }
                journalBusy = false
                journalSheetOpen = false
                Toast.makeText(
                    context,
                    when (result) {
                        is JournalSendResult.Saved -> "Saved to journal · ${result.session} · ${result.time}"
                        is JournalSendResult.Failed -> "Could not save: ${result.message}"
                    },
                    Toast.LENGTH_LONG,
                ).show()
            }
        }
    }
    val openJournalSheet: () -> Unit = { journalSheetOpen = true }

    if (journalSheetOpen) {
        SendToJournalSheet(
            symbol = market.symbol,
            pair = market.pair,
            timeframeLabel = timeframeLabel,
            // The bar length the capture stores as `tf:` — the sheet's verdict and
            // the filed row read the position's clock off the same bars.
            timeframeMinutes = if (replaying) replay?.timeframe ?: 0 else ReplayClock.minutesForInterval(railInterval),
            candles = if (replaying) replayCandles else chart.candles,
            drawings = drawings,
            repository = (context.applicationContext as PriceAlertApp).journal,
            sending = journalBusy,
            // The rail files into Live; a replay files into Backtest — both overridable.
            defaultJournal = if (replaying) "backtest" else "live",
            onDismiss = { if (!journalBusy) journalSheetOpen = false },
            onSend = { note, strategies, extraUris, journal -> saveJournalEntry(note, strategies, extraUris, journal) },
        )
    }


    var selectedDrawingId by remember(drawingKey) { mutableStateOf<String?>(null) }
    var selectedDrawingIds by remember(drawingKey) { mutableStateOf<Set<String>>(emptySet()) }
    var multiSelectMode by remember(drawingKey) { mutableStateOf(false) }
    var duplicateSelectionIds by remember(drawingKey) { mutableStateOf<Set<String>?>(null) }
    var placementSelectionId by remember(drawingKey) { mutableStateOf<String?>(null) }
    var positionEditorId by remember(drawingKey) { mutableStateOf<String?>(null) }
    var noteEditorId by remember(drawingKey) { mutableStateOf<String?>(null) }
    // One floating panel for a selected drawing — its "Alert from box" action
    // opens this dialog instead of a second floating chart panel.
    var alertDrawingId by remember(drawingKey) { mutableStateOf<String?>(null) }
    var drawingColorId by remember(drawingKey) { mutableStateOf<String?>(null) }
    var drawingFillId by remember(drawingKey) { mutableStateOf<String?>(null) }
    var drawingTargetId by remember(drawingKey) { mutableStateOf<String?>(null) }
    var drawingStopId by remember(drawingKey) { mutableStateOf<String?>(null) }
    var groupLineIds by remember(drawingKey) { mutableStateOf<Set<String>?>(null) }
    var groupFillIds by remember(drawingKey) { mutableStateOf<Set<String>?>(null) }
    val selectedDrawing = drawings.firstOrNull { it.id == selectedDrawingId }
    LaunchedEffect(drawings, selectedDrawingId, selectedDrawingIds, duplicateSelectionIds, placementSelectionId) {
        val pending = duplicateSelectionIds
        val placed = placementSelectionId
        if (placed != null && drawings.any { it.id == placed }) {
            selectedDrawingIds = drawingUnitIds(drawings, placed)
            selectedDrawingId = placed
            placementSelectionId = null
        } else if (pending != null && drawings.map { it.id }.toSet().containsAll(pending)) {
            selectedDrawingIds = expandDrawingSelection(drawings, pending)
            selectedDrawingId = pending.firstOrNull()
            duplicateSelectionIds = null
        } else {
            val next = expandDrawingSelection(drawings, selectedDrawingIds)
            if (next != selectedDrawingIds) selectedDrawingIds = next
            if (selectedDrawingId != null && selectedDrawingId !in next) selectedDrawingId = next.firstOrNull()
        }
    }
    LaunchedEffect(duplicateSelectionIds) {
        val pending = duplicateSelectionIds
        if (pending != null) {
            delay(8_000)
            if (duplicateSelectionIds == pending) {
                duplicateSelectionIds = null
                Toast.makeText(context, "Could not confirm the copy. Check the chart before retrying.", Toast.LENGTH_LONG).show()
            }
        }
    }
    LaunchedEffect(placementSelectionId) {
        val pending = placementSelectionId
        if (pending != null) {
            delay(8_000)
            if (placementSelectionId == pending) placementSelectionId = null
        }
    }
    val selectDrawing: (String?) -> Unit = { id ->
        duplicateSelectionIds = null
        placementSelectionId = null
        if (id == null) { selectedDrawingId = null; selectedDrawingIds = emptySet() }
        else {
            if (id !in selectedDrawingIds) selectedDrawingIds = drawingUnitIds(drawings, id)
            selectedDrawingId = id
        }
    }
    val toggleSelection: (String) -> Unit = { id ->
        duplicateSelectionIds = null
        placementSelectionId = null
        val next = toggleDrawingUnit(drawings, selectedDrawingIds, id)
        selectedDrawingIds = next
        selectedDrawingId = if (id in next) id else next.firstOrNull()
    }
    val selectedDrawings = drawings.filter { it.id in selectedDrawingIds }
    val updateDrawing: (ChartDrawing) -> Unit = { updated ->
        onDrawings(drawingKey) { current -> current.map {
            if (it.id == updated.id && !it.locked) it.copy(t1 = updated.t1, p1 = updated.p1, t2 = updated.t2, p2 = updated.p2, stopPrice = updated.stopPrice) else it
        } }
    }
    val updateDrawingGroup: (List<ChartDrawing>) -> Unit = { updated ->
        onDrawings(drawingKey) { current ->
            val byId = updated.associateBy { it.id }
            val currentMembers = current.filter { it.id in byId }
            if (currentMembers.size != updated.size || expandDrawingSelection(current, byId.keys) != byId.keys ||
                currentMembers.any { it.locked || it.groupId != byId[it.id]?.groupId }) current
            else current.map { item -> byId[item.id]?.let { item.copy(t1 = it.t1, p1 = it.p1, t2 = it.t2, p2 = it.p2, stopPrice = it.stopPrice) } ?: item }
        }
    }
    val updateWidth: (ChartDrawing) -> Unit = { selected ->
        val widths = listOf(1f, 1.6f, 2f, 2.4f, 3.2f, 4f, 6f)
        val next = widths[(widths.indexOf(selected.width ?: 2f).coerceAtLeast(0) + 1) % widths.size]
        onDrawings(drawingKey) { current -> current.map { if (it.id == selected.id) it.copy(width = next) else it } }
    }
    val updateOpacity: (ChartDrawing) -> Unit = { selected ->
        val options = listOf(0f, 0.15f, 0.3f, 0.5f, 0.75f, 1f)
        val current = selected.fillOpacity ?: if (selected.tool == DrawingTool.RECT) 0.1f else 0f
        val next = options.firstOrNull { it > current + 0.001f } ?: 0f
        onDrawings(drawingKey) { currentDrawings -> currentDrawings.map { if (it.id == selected.id) it.copy(fillOpacity = next) else it } }
    }
    val updateDash: (ChartDrawing) -> Unit = { selected ->
        onDrawings(drawingKey) { current -> current.map { if (it.id == selected.id) it.copy(dash = nextDash(it.dash)) else it } }
    }
    val updateMidLine: (ChartDrawing) -> Unit = { selected ->
        onDrawings(drawingKey) { current ->
            current.map { if (it.id == selected.id && it.tool == DrawingTool.RECT) it.copy(midLine = nextMidLine(it.midLine)) else it }
        }
    }
    val updateChannelWidth: (ChartDrawing) -> Unit = { selected ->
        onDrawings(drawingKey) { current ->
            current.map { if (it.id == selected.id && it.tool == DrawingTool.CHANNEL) it.copy(channelWidth = nextChannelWidth(it)) else it }
        }
    }
    val addDrawing: (ChartDrawing) -> Unit = { added ->
        if (isPosition(added.tool)) placementSelectionId = added.id
        onDrawings(drawingKey) { current -> current + added }
    }
    val removeDrawing: (ChartDrawing) -> Unit = { removed ->
        onDrawings(drawingKey) { current -> deleteDrawingUnits(current, setOf(removed.id)) }
    }

    val toggleDrawingLock: (ChartDrawing) -> Unit = { selected ->
        onDrawings(drawingKey) { current -> current.map { if (it.id == selected.id) it.copy(locked = !it.locked) else it } }
    }
    val duplicateDrawing: (ChartDrawing) -> Unit = { selected ->
        val id = java.util.UUID.randomUUID().toString()
        val shared = setOf(DrawingTool.TREND, DrawingTool.HLINE, DrawingTool.VLINE, DrawingTool.RECT, DrawingTool.LONG, DrawingTool.SHORT)
        if (selected.tool in shared && drawings.count { it.tool in shared } >= 400) {
            Toast.makeText(context, "The phone supports up to 400 shared drawings per instrument.", Toast.LENGTH_LONG).show()
        } else {
            duplicateSelectionIds = setOf(id)
            onDrawings(drawingKey) { current ->
                val item = current.firstOrNull { it.id == selected.id }
                if (item == null || (item.tool in shared && current.count { it.tool in shared } >= 400)) current
                else current + item.copy(id = id, locked = false, groupId = "")
            }
        }
    }
    val duplicateSelection: () -> Unit = {
        val originals = selectedDrawings
        val shared = setOf(DrawingTool.TREND, DrawingTool.HLINE, DrawingTool.VLINE, DrawingTool.RECT, DrawingTool.LONG, DrawingTool.SHORT)
        if (originals.isNotEmpty()) {
            if (drawings.count { it.tool in shared } + originals.count { it.tool in shared } > 400) {
                Toast.makeText(context, "The phone supports up to 400 shared drawings per instrument.", Toast.LENGTH_LONG).show()
            } else {
                val copies = duplicateDrawingUnits(originals) { java.util.UUID.randomUUID().toString() }
                duplicateSelectionIds = copies.map { it.id }.toSet()
                val ids = originals.map { it.id }.toSet()
                onDrawings(drawingKey) { current ->
                    if (current.filter { it.id in ids } != originals || expandDrawingSelection(current, ids) != ids ||
                        current.count { it.tool in shared } + copies.count { it.tool in shared } > 400) current else current + copies
                }
            }
        }
    }

    val groupColor: () -> Unit = { groupLineIds = selectedDrawingIds }
    val groupFill: () -> Unit = { groupFillIds = selectedDrawingIds }
    val groupWidth: () -> Unit = {
        val ids = selectedDrawingIds
        val widths = listOf(1f, 1.6f, 2f, 2.4f, 3.2f, 4f, 6f)
        val width = selectedDrawings.firstOrNull()?.width ?: 2f
        val next = widths[(widths.indexOf(width).coerceAtLeast(0) + 1) % widths.size]
        onDrawings(drawingKey) { current -> current.map { if (it.id in ids) it.copy(width = next) else it } }
    }
    val groupOpacity: () -> Unit = {
        val ids = selectedDrawingIds
        val fillTools = setOf(DrawingTool.RECT, DrawingTool.ELLIPSE, DrawingTool.CHANNEL)
        val first = selectedDrawings.firstOrNull { it.tool in fillTools }
        if (first != null) {
            val values = listOf(0f, 0.15f, 0.3f, 0.5f, 0.75f, 1f)
            val opacity = first.fillOpacity ?: if (first.tool == DrawingTool.RECT) 0.1f else 0f
            val next = values.firstOrNull { it > opacity + 0.001f } ?: 0f
            onDrawings(drawingKey) { current -> current.map { if (it.id in ids && it.tool in fillTools) it.copy(fillOpacity = next) else it } }
        }
    }

    val groupDash: () -> Unit = {
        val ids = selectedDrawingIds
        onDrawings(drawingKey) { current -> current.map { if (it.id in ids) it.copy(dash = nextDash(it.dash)) else it } }
    }
    val groupChannelWidth: () -> Unit = {
        val ids = selectedDrawingIds
        onDrawings(drawingKey) { current ->
            current.map { if (it.id in ids && it.tool == DrawingTool.CHANNEL) it.copy(channelWidth = nextChannelWidth(it)) else it }
        }
    }

    val groupSelected: () -> Unit = {
        val ids = selectedDrawingIds
        val sharedTools = setOf(DrawingTool.TREND, DrawingTool.HLINE, DrawingTool.VLINE, DrawingTool.RECT, DrawingTool.LONG, DrawingTool.SHORT)
        if (selectedDrawings.map { it.tool in sharedTools }.distinct().size <= 1) {
            val groupId = java.util.UUID.randomUUID().toString()
            onDrawings(drawingKey) { current -> groupDrawings(current, ids, groupId) }
        }
    }
    val ungroupSelected: () -> Unit = {
        val ids = selectedDrawingIds
        onDrawings(drawingKey) { current -> ungroupDrawings(current, ids) }
    }
    val deleteSelection: () -> Unit = {
        val ids = selectedDrawingIds
        onDrawings(drawingKey) { current -> deleteDrawingUnits(current, ids) }
    }
    val toggleMultiSelection: () -> Unit = {
        multiSelectMode = !multiSelectMode
        if (multiSelectMode) { tool = DrawingTool.NONE; drawOpen = false }
    }

    // Rotating the phone is a request for the chart, whole screen. The activity
    // keeps its state across the rotation (configChanges), so opening the dialog
    // here costs nothing and the chart keeps its pan, zoom and drawings.
    LaunchedEffect(landscape) {
        if (landscape) fullscreen = true
    }
    // While that full-screen chart is up, the status and navigation bars have
    // nothing to say: hide them and let a swipe from the edge bring them back.
    ImmersiveSystemBars(fullscreen)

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
            PulseDot(if (market.online) palette.up else palette.red)
        }
        Spacer(Modifier.height(10.dp))
        Text(
            market.quote?.display ?: "— — —",
            fontFamily = Dossier.fonts.jetbrainsMono,
            fontWeight = FontWeight.Medium,
            fontSize = 30.sp,
            color = if (flash > 0.01f) trendColor.copy(alpha = 0.55f + flash * 0.45f) else palette.bone,
        )

        Spacer(Modifier.height(14.dp))
        if (replay != null) {
            DossierButton(
                text = if (replay.active) "Replay running · controls on chart" else "Historical replay",
                onClick = {
                    if (replay.active) replay.exit() else replayPrompt = true
                },
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(12.dp))
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            MonoLabel("PRICE CHART · ${intervalLabel(interval)}", palette.red, Modifier.weight(1f))
            // A menu, not a cycle: with six arrangements the user picks the shape
            // instead of pressing until the right one appears.
            Box {
                ChartAction(
                    icon = "columns",
                    contentDescription = "Chart layout · ${paneLayout.label}",
                    active = paneLayout.count > 1,
                    onClick = { layoutMenuOpen = true },
                )
                DropdownMenu(expanded = layoutMenuOpen, onDismissRequest = { layoutMenuOpen = false }) {
                    ChartPaneLayout.all.forEach { option ->
                        DropdownMenuItem(
                            text = {
                                Text(
                                    "${option.label} · ${option.count}",
                                    fontFamily = Dossier.fonts.inter,
                                    fontSize = 13.sp,
                                    color = if (option == paneLayout) palette.red else palette.bone,
                                )
                            },
                            onClick = {
                                layoutMenuOpen = false
                                onChooseLayout(option)
                            },
                        )
                    }
                }
            }
            ChartAction(
                icon = "expand",
                contentDescription = "Full screen chart",
                onClick = { fullscreen = true },
            )
        }

        Spacer(Modifier.height(12.dp))
        // Timeframes are one rail, the way the terminal lays them out: compact
        // cells in a single bordered box with the active one filled.
        IntervalRail(
            skin = OpenChartSkin.of(settings.chartSkin).withBackground(settings.chartBackground),
            interval = railInterval,
            onInterval = onTimeframe,
        )
        Spacer(Modifier.height(10.dp))
        // Keep the count readable even when the action rail needs to scroll.
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            BarCountSelect(
                bars = chart.requestedBars,
                onBars = onBars,
                modifier = Modifier.width(84.dp),
                compact = true,
            )
            Spacer(Modifier.width(8.dp))
            Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
                ChartAction(
                    icon = "indicators",
                    badge = if (indicatorCount > 0) indicatorCount.toString() else null,
                    active = indicatorCount > 0,
                    contentDescription = "Indicators",
                    onClick = onIndicators,
                )
                ChartAction(
                    icon = "sliders",
                    contentDescription = "Chart look",
                    onClick = { colorSheet = true },
                )
                ChartAction(icon = "multiselect", contentDescription = "Select multiple drawings", active = multiSelectMode, onClick = toggleMultiSelection)
                ChartAction(icon = "undo", contentDescription = "Undo drawing", onClick = { onUndoDrawing(drawingKey) })
                ChartAction(icon = "redo", contentDescription = "Redo drawing", onClick = { onRedoDrawing(drawingKey) })
                ChartAction(
                    icon = "pencil",
                    active = tool != DrawingTool.NONE,
                    contentDescription = "Draw",
                    onClick = {
                        tool = if (tool == DrawingTool.NONE) DrawingTool.TREND else DrawingTool.NONE
                    },
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        var chartSize by remember { mutableStateOf(IntSize.Zero) }
        Box(Modifier.fillMaxWidth().height(chartHeight).onSizeChanged { chartSize = it }) {
            if (paneLayout.count > 1) {
                // Split view is a viewing mode: pane 0 keeps the drawing tools and the
                // alert line, and the extra panes show candles. Every pane still
                // carries its own indicator overlays and its own quick list —
                // the eyes and the table controls act on that chart only.
                SplitChartGrid(
                    layout = paneLayout,
                    primary = chart,
                    extra = paneFeeds,
                    focused = focusedPane,
                    panes = paneUi,
                    style = ChartPaneStyle(
                        precisionOf = { symbol ->
                            TRACKED_PAIRS.firstOrNull { it.symbol == symbol }?.fixed ?: marketMeta.fixed
                        },
                        skinId = settings.chartSkin,
                        background = settings.chartBackground,
                        appearance = settings.candleAppearance,
                        bull = settings.candleBull,
                        bear = settings.candleBear,
                        focused = focusedPane,
                        onFocus = onFocusPane,
                    ),
                    tool = tool,
                    onTool = { tool = it },
                    settings = settings,
                    onDrawings = onDrawings,
                )
            } else {
            PriceChart(
                candles = if (replaying) replayCandles else chart.candles,
                precision = marketMeta.fixed,
                modifier = Modifier.fillMaxWidth().height(chartHeight),
                layers = indicators,
                resetKey = if (replaying) "replay-${market.symbol}-${replay?.timeframe}" else market.symbol + railInterval,
                viewportKey = market.symbol,
                loading = chart.loading && !replaying,
                bullColor = settings.candleBull,
                bearColor = settings.candleBear,
                candleAppearance = settings.candleAppearance,
                drawings = drawings,
                tool = tool,
                onToolChange = { tool = it },
                onAddDrawing = addDrawing,
                onRemoveDrawing = removeDrawing,
                selectedDrawingId = selectedDrawingId,
                selectedDrawingIds = selectedDrawingIds,
                multiSelectMode = multiSelectMode,
                onSelectDrawing = selectDrawing,
                onToggleSelection = toggleSelection,
                onUpdateDrawing = updateDrawing,
                onUpdateDrawingGroup = updateDrawingGroup,
                symbol = if (replaying) "HISTDATA:" + replay.symbol else market.symbol,
                timeframeLabel = if (replaying) "${replay?.timeframeLabel ?: "M1"} REPLAY" else intervalLabel(railInterval),
                // A replay has no live bar close, so the countdown is switched off.
                intervalMs = if (replaying) 0L else intervalMillis(railInterval),
                skinId = settings.chartSkin,
                backgroundColor = settings.chartBackground,
                // A replay reveals bars without the live feed's close transition;
                // ease each new tail in instead of letting it flash.
                barReveal = replaying,
                // While the alert line is armed the chart places it on its own
                // price scale; nothing is drawn in a separate overlay layer, so
                // the line and the alert value always agree.
                alertLine = if (drawOpen) targetText.toDoubleOrNull() else null,
                onPlaceAlert = if (drawOpen) {
                    { price -> targetText = String.format(Locale.US, "%.${marketMeta.fixed}f", price) }
                } else {
                    null
                },
            )
            if (replaying && replay != null) {
                // Floating *over* the chart it drives: progress, play/pause, one bar.
                ReplayOverlay(
                    state = replay,
                    fixed = marketMeta.fixed,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(top = 6.dp, end = 8.dp),
                    // Send to journal — same sheet the chart rail uses; during a replay
                    // it files the replay candles with the REPLAY label.
                    onSendToJournal = openJournalSheet,
                )
            }
            QuickIndicatorList(quickIndicators, hiddenIndicatorIds, tableIndicatorIds, expandedIndicatorTables,
                indicatorListExpanded, onIndicatorListExpanded, onQuickIndicator, onQuickTable,
                Modifier.align(Alignment.TopStart).padding(start = 8.dp, top = 32.dp))
            if (selectedDrawings.size > 1 && tool == DrawingTool.NONE) {
                MultipleDrawingToolbar(selectedDrawings, chartSize, precision = marketMeta.fixed, onGroup = groupSelected, onUngroup = ungroupSelected,
                    onDuplicate = duplicateSelection, onDelete = deleteSelection, onColor = groupColor, onFill = groupFill,
                    onWidth = groupWidth, onOpacity = groupOpacity,
                    onDash = groupDash, onChannelWidth = groupChannelWidth)
            } else if (selectedDrawing != null && tool == DrawingTool.NONE) {
                FloatingDrawingToolbar(selectedDrawing, chartSize,
                    precision = marketMeta.fixed,
                    fallbackColor = OpenChartSkin.of(settings.chartSkin).withBackground(settings.chartBackground).axisText,
                    onColor = { drawingColorId = selectedDrawing.id },
                    onFillColor = { drawingFillId = selectedDrawing.id },
                    onOpacity = { updateOpacity(selectedDrawing) },
                    onWidth = { updateWidth(selectedDrawing) },
                    onDash = { updateDash(selectedDrawing) },
                    onMidLine = { updateMidLine(selectedDrawing) },
                    onChannelWidth = { updateChannelWidth(selectedDrawing) },
                    onEditText = { noteEditorId = selectedDrawing.id },
                    onEditPosition = { positionEditorId = selectedDrawing.id },
                    onTargetColor = { drawingTargetId = selectedDrawing.id },
                    onStopColor = { drawingStopId = selectedDrawing.id },
                    onLock = { toggleDrawingLock(selectedDrawing) },
                    onUngroup = ungroupSelected,
                    onDuplicate = { duplicateDrawing(selectedDrawing) },
                    onDelete = { removeDrawing(selectedDrawing) },
                    onAlert = if (selectedDrawing.tool == DrawingTool.RECT || selectedDrawing.tool == DrawingTool.HLINE) {
                        { alertDrawingId = selectedDrawing.id }
                    } else {
                        null
                    })
            }
            if (chart.candles.isEmpty()) {
                Text(
                    if (chart.failed) "Reconnecting to the candle feed…" else "Loading candles…",
                    Modifier.align(Alignment.Center).clip(RoundedCornerShape(4.dp))
                        .background(palette.panel.copy(alpha = 0.92f)).padding(horizontal = 10.dp, vertical = 6.dp),
                    fontFamily = Dossier.fonts.jetbrainsMono,
                    fontSize = 9.sp,
                    color = palette.muted,
                )
            }
            }
        }

        // The strip is the card's only way to arm a drawing tool, so it cannot be
        // gated on a tool already being armed: with `if (tool != NONE)` the picker
        // was invisible until something else selected a tool, and the only thing
        // that could was the alert sheet. That made the tools look broken on the
        // inline chart. It now stays, so the families are always one tap away; it
        // still shows once anything has been drawn, even if the tool was released.
        if (tool != DrawingTool.NONE || drawings.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            DrawingToolStrip(
                tool = tool,
                onTool = { tool = it; if (it != DrawingTool.NONE) multiSelectMode = false },
                onClear = { onDrawings(drawingKey) { current -> clearUnlockedDrawingUnits(current) } },
                onUndo = { onUndoDrawing(drawingKey) },
                onRedo = { onRedoDrawing(drawingKey) },
                pinnedTools = pinnedTools,
                onTogglePin = onTogglePin,
            )
        }

        Spacer(Modifier.height(10.dp))
        DossierButton(
            text = "Draw alert line",
            // The page opens over the whole chart, so the line can be placed on
            // the plot *while* the form is in front of it — exactly the full-screen
            // flow. This used to be an inline `AnimatedVisibility` block under the
            // card, which pushed the chart off-screen and left the trader typing a
            // price without the plot to read it from.
            onClick = { drawOpen = !drawOpen },
            variant = ButtonVariant.GHOST,
            leadingIcon = Icons.AutoMirrored.Filled.ShowChart,
            modifier = Modifier.fillMaxWidth(),
        )
    }

    if (drawOpen) {
        AlertSheet(
            market = market,
            targetText = targetText,
            precision = marketMeta.fixed,
            onTargetText = { targetText = it },
            onClose = { drawOpen = false },
            onCreate = { target, note, channel, condition, cb ->
                onCreate(market.pair, target, note, channel, condition, cb)
            },
        )
    }

    if (fullscreen) {
        FullscreenChartDialog(
            market = market,
            barReveal = replaying,
            chart = if (replaying && replay != null) chart.copy(
                symbol = "HISTDATA:" + replay.symbol,
                interval = railInterval,
                candles = replayCandles,
                status = "Replay",
                loading = false,
                failed = false,
            ) else chart,
            precision = marketMeta.fixed,
            interval = railInterval,
            indicators = indicators,
            quickIndicators = quickIndicators,
            hiddenIndicatorIds = hiddenIndicatorIds,
            tableIndicatorIds = tableIndicatorIds,
            expandedIndicatorTables = expandedIndicatorTables,
            indicatorListExpanded = indicatorListExpanded,
            onIndicatorListExpanded = onIndicatorListExpanded,
            onQuickIndicator = onQuickIndicator,
            onQuickTable = onQuickTable,
            settings = settings,
            drawings = drawings,
            tool = tool,
            onTool = { tool = it },
            onInterval = onTimeframe,
            onAddDrawing = addDrawing,
            onRemoveDrawing = removeDrawing,
            selectedDrawingId = selectedDrawingId,
            selectedDrawingIds = selectedDrawingIds,
            multiSelectMode = multiSelectMode,
            onToggleMultiSelect = toggleMultiSelection,
            onSelectDrawing = selectDrawing,
            onToggleSelection = toggleSelection,
            onUpdateDrawing = updateDrawing,
            onUpdateDrawingGroup = updateDrawingGroup,
            onGroupSelected = groupSelected,
            onUngroupSelected = ungroupSelected,
            onDuplicateSelection = duplicateSelection,
            onDeleteSelection = deleteSelection,
            onGroupColor = groupColor,
            onGroupFill = groupFill,
            onGroupWidth = groupWidth,
            onGroupOpacity = groupOpacity,
            onDash = updateDash,
            onMidLine = updateMidLine,
            onChannelWidth = updateChannelWidth,
            onGroupDash = groupDash,
            onGroupChannelWidth = groupChannelWidth,
            onEditText = { noteEditorId = it.id },
            onEditPosition = { positionEditorId = it.id },
            onEditColor = { drawingColorId = it.id },
            onEditFill = { drawingFillId = it.id },
            onEditTargetColor = { drawingTargetId = it.id },
            onEditStopColor = { drawingStopId = it.id },
            onOpacity = updateOpacity,
            onWidth = updateWidth,
            onClearDrawings = { onDrawings(drawingKey) { current -> clearUnlockedDrawingUnits(current) } },
            onLockDrawing = toggleDrawingLock,
            onDuplicateDrawing = duplicateDrawing,
            onUndoDrawing = { onUndoDrawing(drawingKey) },
            onRedoDrawing = { onRedoDrawing(drawingKey) },
            // The indicator panel lives on the markets screen, so leave full screen
            // first — otherwise it would open behind the dialog.
            onOpenAppearance = { colorSheet = true },
            onOpenIndicators = {
                fullscreen = false
                onIndicators()
            },
            onCreate = onCreate,
            onBars = onBars,
            onClose = { fullscreen = false },
            onSendToJournal = openJournalSheet,
            journalBusy = journalBusy,
            onOpenReplay = { replayPrompt = true },
            pinnedTools = pinnedTools,
            onTogglePin = onTogglePin,
        )
    }
    if (colorSheet) {
        ChartLookDialog(
            skinId = settings.chartSkin,
            backgroundColor = settings.chartBackground,
            onPickBackground = { color ->
                onBackground(color)
                colorSheet = false
            },
            appearance = settings.candleAppearance,
            onAppearance = onCandleAppearance,
            onPickSkin = { skin ->
                onSkin(skin)
                colorSheet = false
            },
            onClose = { colorSheet = false },
        )
    }

    groupLineIds?.let { ids ->
        val fallback = OpenChartSkin.of(settings.chartSkin).withBackground(settings.chartBackground).axisText.toArgb().toLong() and 0xFFFFFFFFL
        val color = drawings.firstOrNull { it.id in ids }?.color?.removePrefix("#")?.toLongOrNull(16)?.or(0xFF000000L) ?: fallback
        ColorPickerDialog(value = color, title = "Selected drawings color", onDismiss = { groupLineIds = null }, onPick = { selectedColor ->
            val hex = String.format(Locale.US, "#%06x", selectedColor and 0xFFFFFF)
            onDrawings(drawingKey) { current -> current.map { if (it.id in ids) it.copy(color = hex) else it } }
            groupLineIds = null
        })
    }
    groupFillIds?.let { ids ->
        val fillTools = setOf(DrawingTool.RECT, DrawingTool.ELLIPSE, DrawingTool.CHANNEL)
        val first = drawings.firstOrNull { it.id in ids && it.tool in fillTools }
        val fallback = OpenChartSkin.of(settings.chartSkin).withBackground(settings.chartBackground).axisText.toArgb().toLong() and 0xFFFFFFFFL
        val color = (first?.fillColor ?: first?.color)?.removePrefix("#")?.toLongOrNull(16)?.or(0xFF000000L) ?: fallback
        ColorPickerDialog(value = color, title = "Selected drawings fill color", onDismiss = { groupFillIds = null }, onPick = { selectedColor ->
            val hex = String.format(Locale.US, "#%06x", selectedColor and 0xFFFFFF)
            onDrawings(drawingKey) { current -> current.map {
                if (it.id in ids && it.tool in fillTools) it.copy(fillColor = hex,
                    fillOpacity = it.fillOpacity ?: if (it.tool == DrawingTool.RECT) null else 0.15f) else it
            } }
            groupFillIds = null
        })
    }

    val colorDrawing = drawings.firstOrNull { it.id == drawingColorId }
    if (colorDrawing != null) {
        val fallback = OpenChartSkin.of(settings.chartSkin).withBackground(settings.chartBackground).axisText.toArgb().toLong() and 0xFFFFFFFFL
        val currentColor = colorDrawing.color?.removePrefix("#")?.toLongOrNull(16)?.or(0xFF000000L) ?: fallback
        ColorPickerDialog(value = currentColor, title = "Drawing color", onDismiss = { drawingColorId = null }, onPick = { color ->
            val hex = String.format(Locale.US, "#%06x", color and 0xFFFFFF)
            onDrawings(drawingKey) { current -> current.map { if (it.id == colorDrawing.id) it.copy(color = hex) else it } }
            drawingColorId = null
        })
    }
    val fillDrawing = drawings.firstOrNull { it.id == drawingFillId }
    if (fillDrawing != null) {
        val fallback = OpenChartSkin.of(settings.chartSkin).withBackground(settings.chartBackground).axisText.toArgb().toLong() and 0xFFFFFFFFL
        val currentColor = (fillDrawing.fillColor ?: fillDrawing.color)?.removePrefix("#")?.toLongOrNull(16)?.or(0xFF000000L) ?: fallback
        ColorPickerDialog(value = currentColor, title = "Drawing fill color", onDismiss = { drawingFillId = null }, onPick = { color ->
            val hex = String.format(Locale.US, "#%06x", color and 0xFFFFFF)
            onDrawings(drawingKey) { current -> current.map { if (it.id == fillDrawing.id) it.copy(fillColor = hex,
                fillOpacity = it.fillOpacity ?: if (it.tool == DrawingTool.RECT) null else 0.15f) else it } }
            drawingFillId = null
        })
    }
    val targetDrawing = drawings.firstOrNull { it.id == drawingTargetId && isPosition(it.tool) }
    if (targetDrawing != null) {
        val currentColor = targetDrawing.targetColor?.removePrefix("#")?.toLongOrNull(16)?.or(0xFF000000L) ?: 0xFF22A86DL
        ColorPickerDialog(value = currentColor, title = "Target zone color", onDismiss = { drawingTargetId = null }, onPick = { color ->
            val hex = String.format(Locale.US, "#%06x", color and 0xFFFFFF)
            onDrawings(drawingKey) { current -> current.map { if (it.id == targetDrawing.id) it.copy(targetColor = hex) else it } }
            drawingTargetId = null
        })
    }
    val stopDrawing = drawings.firstOrNull { it.id == drawingStopId && isPosition(it.tool) }
    if (stopDrawing != null) {
        val currentColor = stopDrawing.stopColor?.removePrefix("#")?.toLongOrNull(16)?.or(0xFF000000L) ?: 0xFFE34F57L
        ColorPickerDialog(value = currentColor, title = "Stop zone color", onDismiss = { drawingStopId = null }, onPick = { color ->
            val hex = String.format(Locale.US, "#%06x", color and 0xFFFFFF)
            onDrawings(drawingKey) { current -> current.map { if (it.id == stopDrawing.id) it.copy(stopColor = hex) else it } }
            drawingStopId = null
        })
    }
    val positionDrawing = drawings.firstOrNull { it.id == positionEditorId && isPosition(it.tool) }
    if (positionDrawing != null) {
        var entry by remember(positionDrawing.id) { mutableStateOf(positionDrawing.p1.toString()) }
        var target by remember(positionDrawing.id) { mutableStateOf(positionDrawing.p2.toString()) }
        var stop by remember(positionDrawing.id) { mutableStateOf(positionDrawing.stopPrice?.toString() ?: "") }
        var invalid by remember(positionDrawing.id) { mutableStateOf(false) }
        Dialog(onDismissRequest = { positionEditorId = null }) {
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(palette.panel)
                .verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Position levels", fontFamily = Dossier.fonts.inter, color = palette.bone)
                DossierTextField(value = entry, onValueChange = { entry = it }, label = "Entry price")
                DossierTextField(value = target, onValueChange = { target = it }, label = "Target price")
                DossierTextField(value = stop, onValueChange = { stop = it }, label = "Stop price")
                if (invalid) Text("Enter finite prices with stop and target on the correct sides of entry.", color = palette.red, fontSize = 11.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DossierButton("Cancel", { positionEditorId = null }, variant = ButtonVariant.GHOST, modifier = Modifier.weight(1f))
                    DossierButton("Save levels", {
                        val e = entry.toDoubleOrNull()?.takeIf { it.isFinite() }
                        val t = target.toDoubleOrNull()?.takeIf { it.isFinite() }
                        val s = stop.toDoubleOrNull()?.takeIf { it.isFinite() }
                        if (e == null || t == null || s == null ||
                            (positionDrawing.tool == DrawingTool.LONG && !(s < e && e < t)) ||
                            (positionDrawing.tool == DrawingTool.SHORT && !(t < e && e < s))) invalid = true
                        else {
                            onDrawings(drawingKey) { current -> current.map {
                                if (it.id == positionDrawing.id && it.tool == positionDrawing.tool && !it.locked)
                                    it.copy(p1 = e, p2 = t, stopPrice = s) else it
                            } }
                            positionEditorId = null
                        }
                    }, modifier = Modifier.weight(1f))
                }
            }
        }
    }
    val noteDrawing = drawings.firstOrNull { it.id == noteEditorId }
    if (noteDrawing != null) {
        var note by remember(noteDrawing.id) { mutableStateOf(noteDrawing.note) }
        Dialog(onDismissRequest = { noteEditorId = null }) {
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(palette.panel)
                .padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Drawing text", fontFamily = Dossier.fonts.inter, color = palette.bone)
                DossierTextField(value = note, onValueChange = { note = it.take(160) }, label = "Text on drawing", placeholder = "Add a note")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DossierButton("Cancel", { noteEditorId = null }, variant = ButtonVariant.GHOST, modifier = Modifier.weight(1f))
                    DossierButton("Save text", {
                        val saved = note.trim()
                        onDrawings(drawingKey) { current -> current.map { if (it.id == noteDrawing.id) it.copy(note = saved) else it } }
                        noteEditorId = null
                    }, modifier = Modifier.weight(1f))
                }
            }
        }
    }
    val alertDrawing = drawings.firstOrNull { it.id == alertDrawingId && (it.tool == DrawingTool.RECT || it.tool == DrawingTool.HLINE) }
    if (alertDrawing != null) {
        DrawingAlertDialog(
            market = market,
            drawing = alertDrawing,
            precision = marketMeta.fixed,
            onClose = { alertDrawingId = null },
            onCreate = { target, note, channel, condition, cb ->
                onCreate(market.pair, target, note, channel, condition, cb)
            },
        )
    }
}

/**
 * The floating drawing menu — one draggable card for the selected drawing.
 *
 * Styled after the object menu of the web terminal: a light rounded card, a small
 * caps title with the drawing's price range in mono underneath, a hairline divider
 * and one icon+label row per action — the destructive row last, in red. The same
 * card frames the multi-selection menu, so there is exactly one floating panel
 * over the chart; creating an alert goes through its "Alert from box" entry, which
 * opens [DrawingAlertDialog] as a regular dialog instead of a second floating panel.
 *
 * The surface deliberately keeps the reference menu's light look in every app
 * theme (the chart underneath is almost always a dark skin). To follow the app
 * theme instead, point [menuSurface], [menuInk], [menuMuted], [menuDim],
 * [menuHairline] and [menuDanger] at the Dossier palette.
 */
/** Floating menu now follows the app theme — Night/Day/Dawn/Navy all stay legible. */
private val menuDanger: Color get() = Dossier.colors.red

/** "4084.28 - 4071.16" — the drawing's high–low range in the pair's precision. */
private fun drawingMenuSubtitle(drawing: ChartDrawing, precision: Int): String {
    fun fmt(v: Double) = String.format(Locale.US, "%.${precision}f", v)
    return when (drawing.tool) {
        DrawingTool.VLINE -> SimpleDateFormat("dd MMM yyyy · HH:mm", Locale.US).format(Date(drawing.t1))
        DrawingTool.HLINE -> fmt(drawing.p1)
        else -> "${fmt(maxOf(drawing.p1, drawing.p2))} - ${fmt(minOf(drawing.p1, drawing.p2))}"
    }
}

/** Shared draggable frame of the floating drawing menu; the header is the only grip. */
@Composable
private fun DrawingMenuCard(
    bounds: IntSize,
    title: String,
    subtitle: String,
    dragContentDescription: String,
    items: @Composable ColumnScope.() -> Unit,
) {
    val density = LocalDensity.current
    var x by remember { mutableStateOf(8f) }
    var y by remember { mutableStateOf(8f) }
    var cardSize by remember { mutableStateOf(IntSize.Zero) }
    val maxX = (bounds.width - cardSize.width).coerceAtLeast(0).toFloat()
    val maxY = (bounds.height - cardSize.height).coerceAtLeast(0).toFloat()
    // The rows may be taller than a small chart; the list scrolls, the header stays.
    val itemsMaxHeight = with(density) { (bounds.height - 80).coerceAtLeast(140).toDp() }
    val palette = Dossier.colors
    Column(
        Modifier
            .offset { IntOffset(x.coerceIn(0f, maxX).roundToInt(), y.coerceIn(0f, maxY).roundToInt()) }
            .onSizeChanged { cardSize = it }
            .shadow(18.dp, RoundedCornerShape(16.dp), clip = false)
            .width(232.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(palette.panel)
            .border(1.dp, palette.line, RoundedCornerShape(16.dp)),
    ) {
        // Only the header captures drags, so chart gestures and row taps stay independent.
        Row(
            Modifier
                .fillMaxWidth()
                .pointerInput(maxX, maxY) {
                    detectDragGestures { change, delta ->
                        change.consume()
                        x = (x + delta.x).coerceIn(0f, maxX)
                        y = (y + delta.y).coerceIn(0f, maxY)
                    }
                }
                .padding(start = 14.dp, end = 6.dp, top = 11.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    title,
                    fontFamily = Dossier.fonts.inter,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 10.sp,
                    letterSpacing = 1.4.sp,
                    color = palette.muted,
                    maxLines = 1,
                )
                Spacer(Modifier.height(3.dp))
                Text(
                    subtitle,
                    fontFamily = Dossier.fonts.jetbrainsMono,
                    fontWeight = FontWeight.Medium,
                    fontSize = 12.sp,
                    color = palette.bone,
                    maxLines = 1,
                )
            }
            Box(
                Modifier.size(30.dp).semantics { contentDescription = dragContentDescription },
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Filled.DragIndicator, contentDescription = null, tint = palette.dim, modifier = Modifier.size(18.dp))
            }
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(palette.line))
        Column(
            Modifier
                .heightIn(max = itemsMaxHeight)
                .verticalScroll(rememberScrollState())
                .padding(6.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
            content = items,
        )
    }
}

/** One row of the floating menu: icon, label, optional trailing value on the right. */
@Composable
private fun DrawingMenuItem(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    /** Overrides the icon tint only (e.g. a colour swatch). */
    iconTint: Color? = null,
    /** Overrides both icon and label (e.g. the red delete row). */
    tint: Color? = null,
    trailing: String? = null,
) {
    val palette = Dossier.colors
    val ink = tint ?: palette.bone
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(9.dp))
            .clickable(onClick = onClick)
            .semantics { contentDescription = label }
            .padding(horizontal = 10.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = iconTint ?: ink, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(10.dp))
        Text(label, modifier = Modifier.weight(1f), maxLines = 1,
            fontFamily = Dossier.fonts.inter, fontSize = 12.5.sp, color = ink)
        if (trailing != null) {
            Text(trailing, fontFamily = Dossier.fonts.jetbrainsMono, fontSize = 10.5.sp, color = palette.muted)
        }
    }
}

/** Floating over the plot; only the header captures drags, so chart gestures remain independent. */
@Composable
private fun FloatingDrawingToolbar(
    drawing: ChartDrawing,
    bounds: IntSize,
    precision: Int,
    fallbackColor: Color,
    onColor: () -> Unit,
    onFillColor: () -> Unit,
    onOpacity: () -> Unit,
    onWidth: () -> Unit,
    onDash: () -> Unit,
    onMidLine: (() -> Unit)? = null,
    onChannelWidth: () -> Unit,
    onEditText: () -> Unit,
    onEditPosition: () -> Unit,
    onTargetColor: () -> Unit,
    onStopColor: () -> Unit,
    onLock: () -> Unit,
    onUngroup: () -> Unit,
    onDuplicate: () -> Unit,
    onDelete: () -> Unit,
    onAlert: (() -> Unit)? = null,
) {
    val swatch = drawing.color?.removePrefix("#")?.toLongOrNull(16)?.or(0xFF000000L)
    val lineColor = swatch?.let { Color(it) } ?: fallbackColor
    val fillSwatch = drawing.fillColor?.removePrefix("#")?.toLongOrNull(16)?.or(0xFF000000L)
    val fillColor = fillSwatch?.let { Color(it) } ?: swatch?.let { Color(it) } ?: fallbackColor
    val targetZone = drawing.targetColor?.removePrefix("#")?.toLongOrNull(16)?.or(0xFF000000L)?.let { Color(it) } ?: Color(0xFF22A86DL)
    val stopZone = drawing.stopColor?.removePrefix("#")?.toLongOrNull(16)?.or(0xFF000000L)?.let { Color(it) } ?: Color(0xFFE34F57L)
    val fillable = drawing.tool in setOf(DrawingTool.RECT, DrawingTool.ELLIPSE, DrawingTool.CHANNEL)
    val opacity = drawing.fillOpacity ?: if (drawing.tool == DrawingTool.RECT) 0.1f else 0f
    val widthValue = drawing.width ?: 2f
    val widthLabel = if (widthValue % 1f == 0f) "${widthValue.toInt()}px" else "${widthValue}px"
    DrawingMenuCard(
        bounds = bounds,
        title = drawing.tool.label.uppercase(),
        subtitle = drawingMenuSubtitle(drawing, precision),
        dragContentDescription = "Drag drawing menu",
    ) {
        if (onAlert != null) {
            DrawingMenuItem(
                Icons.Filled.WarningAmber,
                if (drawing.tool == DrawingTool.RECT) "Alert from box" else "New price alert",
                onClick = onAlert,
            )
        }
        DrawingMenuItem(Icons.Filled.Circle, "Line color", iconTint = lineColor, onClick = onColor)
        if (fillable) {
            DrawingMenuItem(Icons.Filled.CropSquare, "Fill color", iconTint = fillColor, onClick = onFillColor)
            DrawingMenuItem(Icons.Filled.Opacity, "Fill opacity", trailing = "${(opacity * 100).roundToInt()}%", onClick = onOpacity)
        }
        DrawingMenuItem(Icons.Filled.LineWeight, "Width", trailing = widthLabel, onClick = onWidth)
        DrawingMenuItem(Icons.Filled.LineStyle, "Line style", trailing = dashLabel(drawing.dash), onClick = onDash)
        if (drawing.tool == DrawingTool.RECT && onMidLine != null) {
            DrawingMenuItem(Icons.Filled.LineStyle, "Mid line", trailing = midLineLabel(drawing.midLine), onClick = onMidLine)
        }
        if (drawing.tool == DrawingTool.CHANNEL) {
            DrawingMenuItem(Icons.Filled.SwapHoriz, "Channel width", trailing = channelLabel(drawing), onClick = onChannelWidth)
        }
        if (isPosition(drawing.tool)) {
            DrawingMenuItem(Icons.Filled.Circle, "Target color", iconTint = targetZone, onClick = onTargetColor)
            DrawingMenuItem(Icons.Filled.Circle, "Stop color", iconTint = stopZone, onClick = onStopColor)
        }
        if (isPosition(drawing.tool) && !drawing.locked) {
            DrawingMenuItem(Icons.Filled.Tune, "Edit position levels", onClick = onEditPosition)
        }
        DrawingMenuItem(Icons.Filled.Edit, "Edit note", onClick = onEditText)
        DrawingMenuItem(Icons.Filled.ContentCopy, "Duplicate", onClick = onDuplicate)
        if (drawing.groupId.isNotBlank()) {
            DrawingMenuItem(Icons.Filled.LinkOff, "Ungroup", onClick = onUngroup)
        }
        DrawingMenuItem(
            if (drawing.locked) Icons.Filled.LockOpen else Icons.Filled.Lock,
            if (drawing.locked) "Unlock position" else "Lock position",
            onClick = onLock,
        )
        if (!drawing.locked) {
            DrawingMenuItem(Icons.Filled.Delete, "Delete", tint = menuDanger, onClick = onDelete)
        }
    }
}

/** Actions for a set of selected drawings, framed by the same floating menu card. */
@Composable
private fun MultipleDrawingToolbar(
    drawings: List<ChartDrawing>, bounds: IntSize, precision: Int,
    onGroup: () -> Unit, onUngroup: () -> Unit, onDuplicate: () -> Unit, onDelete: () -> Unit,
    onColor: () -> Unit, onFill: () -> Unit, onWidth: () -> Unit, onOpacity: () -> Unit,
    onDash: () -> Unit, onChannelWidth: () -> Unit,
) {
    val shared = setOf(DrawingTool.TREND, DrawingTool.HLINE, DrawingTool.VLINE, DrawingTool.RECT, DrawingTool.LONG, DrawingTool.SHORT)
    val sameStorage = drawings.map { it.tool in shared }.distinct().size <= 1
    val low = drawings.minOf { minOf(it.p1, it.p2) }
    val high = drawings.maxOf { maxOf(it.p1, it.p2) }
    val subtitle = String.format(Locale.US, "%.${precision}f - %.${precision}f", high, low)
    DrawingMenuCard(
        bounds = bounds,
        title = "${drawings.size} SELECTED",
        subtitle = subtitle,
        dragContentDescription = "Drag selection menu",
    ) {
        DrawingMenuItem(Icons.Filled.Palette, "Color", onClick = onColor)
        DrawingMenuItem(Icons.Filled.LineWeight, "Width", onClick = onWidth)
        if (drawings.any { it.tool in setOf(DrawingTool.RECT, DrawingTool.ELLIPSE, DrawingTool.CHANNEL) }) {
            DrawingMenuItem(Icons.Filled.CropSquare, "Fill color", onClick = onFill)
            DrawingMenuItem(Icons.Filled.Opacity, "Fill opacity", onClick = onOpacity)
        }
        DrawingMenuItem(Icons.Filled.LineStyle, "Line style", trailing = dashLabel(drawings.first().dash), onClick = onDash)
        if (drawings.any { it.tool == DrawingTool.CHANNEL }) {
            DrawingMenuItem(Icons.Filled.SwapHoriz, "Channel width",
                trailing = channelLabel(drawings.first { it.tool == DrawingTool.CHANNEL }), onClick = onChannelWidth)
        }
        if (sameStorage) {
            DrawingMenuItem(Icons.Filled.Link, "Group", onClick = onGroup)
        } else {
            Text(
                "Group works on shared or local tools separately.",
                Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                fontFamily = Dossier.fonts.inter, fontSize = 10.sp, color = menuMuted,
            )
        }
        if (drawings.any { it.groupId.isNotBlank() }) {
            DrawingMenuItem(Icons.Filled.LinkOff, "Ungroup", onClick = onUngroup)
        }
        DrawingMenuItem(Icons.Filled.ContentCopy, "Duplicate", onClick = onDuplicate)
        if (drawings.none { it.locked }) {
            DrawingMenuItem(Icons.Filled.Delete, "Delete", tint = menuDanger, onClick = onDelete)
        }
    }
}

/** Compact icon button used by the chart toolbar. */
@Composable
private fun ChartAction(
    icon: String,
    contentDescription: String,
    active: Boolean = false,
    badge: String? = null,
    onClick: () -> Unit,
) {
    val palette = Dossier.colors
    Box(
        Modifier
            .padding(start = 2.dp)
            .size(34.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(if (active) palette.panel2 else Color.Transparent)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        LineIcon(
            icon,
            size = 18.dp,
            tint = if (active) palette.red else palette.muted,
        )
        if (!badge.isNullOrBlank()) {
            Text(
                badge,
                fontFamily = Dossier.fonts.jetbrainsMono,
                fontSize = 8.sp,
                color = palette.red,
                modifier = Modifier.align(Alignment.TopEnd).padding(top = 1.dp, end = 3.dp),
            )
        }
    }
}

/** The Activity behind a Context, unwrapping the theme wrappers Compose uses. */
private fun Context.findActivity(): Activity? {
    var context: Context? = this
    while (context is ContextWrapper) {
        if (context is Activity) return context
        context = context.baseContext
    }
    return null
}

/**
 * Hides the status and navigation bars while [enabled], and always brings them
 * back when the effect leaves the composition - otherwise a rotation or a
 * dismissed dialog would leave the phone without its bars.
 *
 * A swipe from the edge shows them again temporarily (transient bars), so this
 * is immersive, not kiosk.
 */
@Composable
private fun ImmersiveSystemBars(enabled: Boolean) {
    val view = LocalView.current
    val window = remember(view) { view.context.findActivity()?.window }
    DisposableEffect(window, enabled) {
        val controller = window?.let { WindowCompat.getInsetsController(it, view) }
        if (controller != null) {
            if (enabled) {
                controller.systemBarsBehavior =
                    WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                controller.hide(WindowInsetsCompat.Type.systemBars())
            } else {
                controller.show(WindowInsetsCompat.Type.systemBars())
            }
        }
        onDispose {
            window?.let {
                WindowCompat.getInsetsController(it, view).show(WindowInsetsCompat.Type.systemBars())
            }
        }
    }
}

/**
 * The one drawing-tool grouping, shared by the card's strip and the full-screen
 * rail so the phone cannot drift into two different vocabularies.
 */
private val DrawingToolFamilies: List<Pair<String, List<Pair<DrawingTool, String>>>> = listOf(
    "Pointer" to listOf(DrawingTool.NONE to "cursor", DrawingTool.ERASER to "eraser"),
    "Lines" to listOf(
        DrawingTool.TREND to "trend", DrawingTool.RAY to "ray", DrawingTool.LINE to "extended",
        DrawingTool.HLINE to "hline", DrawingTool.VLINE to "vline",
    ),
    "Shapes" to listOf(
        DrawingTool.RECT to "rect", DrawingTool.ELLIPSE to "ellipse", DrawingTool.FIB to "fib",
        DrawingTool.CHANNEL to "channel", DrawingTool.MEASURE to "measure",
    ),
    "Positions" to listOf(DrawingTool.LONG to "longPosition", DrawingTool.SHORT to "shortPosition"),
)

/**
 * Drawing tools for the chart card, grouped the way the web sidebar is.
 *
 * Four families (pointer / lines / shapes / positions) instead of fourteen glyphs
 * in a scroll: a family row opens its own palette, and every tool in it carries
 * the ☆/★ pin, so the tools this trader uses are one tap away at the front of the
 * strip. Same families, same glyphs and same pin as the browser.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun DrawingToolStrip(
    tool: DrawingTool,
    onTool: (DrawingTool) -> Unit,
    onClear: () -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    pinnedTools: List<String> = emptyList(),
    onTogglePin: (DrawingTool) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val palette = Dossier.colors
    val families = DrawingToolFamilies
    val allTools = remember { families.flatMap { it.second } }
    val pinned = allTools.filter { it.first.id in pinnedTools }
    var openFamily by remember { mutableStateOf<String?>(null) }
    Row(
        modifier.fillMaxWidth().clip(RoundedCornerShape(6.dp)).background(palette.panel2)
            .horizontalScroll(rememberScrollState()).padding(horizontal = 6.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        pinned.forEach { (kind, icon) ->
            Box(
                Modifier
                    .size(34.dp)
                    .clip(RoundedCornerShape(5.dp))
                    .background(if (tool == kind) palette.bone else Color.Transparent)
                    .semantics { contentDescription = kind.label }
                    .clickable { onTool(kind) },
                contentAlignment = Alignment.Center,
            ) {
                LineIcon(icon, size = 17.dp, tint = if (tool == kind) palette.bg else palette.muted)
            }
        }
        if (pinned.isNotEmpty()) Spacer(Modifier.width(4.dp))
        families.forEach { (family, entries) ->
            val open = openFamily == family
            val activeInside = entries.any { it.first == tool }
            Box(
                Modifier
                    .size(34.dp)
                    .clip(RoundedCornerShape(5.dp))
                    .background(if (open || activeInside) palette.bone else Color.Transparent)
                    .semantics { contentDescription = family }
                    .clickable { openFamily = if (open) null else family },
                contentAlignment = Alignment.Center,
            ) {
                LineIcon(
                    entries.firstOrNull { it.first == tool }?.second ?: entries.first().second,
                    size = 17.dp,
                    tint = if (open || activeInside) palette.bg else palette.muted,
                )
            }
            if (open) {
                entries.forEach { (kind, icon) ->
                    Box(
                        Modifier
                            .size(34.dp)
                            .clip(RoundedCornerShape(5.dp))
                            .background(if (tool == kind) palette.bone else Color.Transparent)
                            .semantics { contentDescription = kind.label }
                            .combinedClickable(
                                onClick = { onTool(kind); openFamily = null },
                                onLongClick = { onTogglePin(kind) },
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        LineIcon(icon, size = 16.dp, tint = if (tool == kind) palette.bg else palette.muted)
                        Box(
                            Modifier
                                .align(Alignment.TopEnd)
                                .clickable { onTogglePin(kind) }
                                .semantics { contentDescription = if (kind.id in pinnedTools) "Unpin ${kind.label}" else "Pin ${kind.label}" },
                        ) {
                            Text(
                                if (kind.id in pinnedTools) "\u2605" else "\u2606",
                                color = if (kind.id in pinnedTools) palette.red else palette.dim,
                                fontSize = 8.sp,
                                fontFamily = Dossier.fonts.jetbrainsMono,
                            )
                        }
                    }
                }
            }
        }
        Spacer(Modifier.width(6.dp))
        ChartAction(icon = "undo", contentDescription = "Undo drawing", onClick = onUndo)
        ChartAction(icon = "redo", contentDescription = "Redo drawing", onClick = onRedo)
        Text(
            "CLEAR UNLOCKED",
            Modifier.clip(RoundedCornerShape(4.dp)).clickable(onClick = onClear)
                .padding(horizontal = 8.dp, vertical = 6.dp),
            fontFamily = Dossier.fonts.jetbrainsMono,
            fontSize = 9.sp,
            letterSpacing = 1.sp,
            color = palette.dim,
        )
    }
}

/** Palette of bull/bear colour pairs; the pick is stored in settings. */
@Composable
private fun ChartLookDialog(
    skinId: String,
    backgroundColor: Long,
    onPickBackground: (Long) -> Unit,
    appearance: CandleAppearance,
    onAppearance: ((CandleAppearance) -> CandleAppearance) -> Unit,
    onPickSkin: (ChartSkinColors) -> Unit,
    onClose: () -> Unit,
) {
    val palette = Dossier.colors
    var editingColor by remember { mutableStateOf<String?>(null) }
    Dialog(onDismissRequest = onClose) {
        Column(
            Modifier
                .clip(RoundedCornerShape(10.dp))
                .background(palette.panel)
                .heightIn(max = 430.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 14.dp, vertical = 12.dp),
        ) {
            MonoLabel("CHART SURFACE")
            Spacer(Modifier.height(8.dp))
            OpenChartSkin.all.forEach { skin ->
                val selected = skin.id == skinId
                Row(
                    Modifier.fillMaxWidth()
                        .clip(RoundedCornerShape(6.dp))
                        .background(if (selected) palette.panel2 else Color.Transparent)
                        .clickable { onPickSkin(skin) }
                        .padding(horizontal = 8.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    // A miniature of the surface: its own background with the two
                    // candle colours on top.
                    Box(
                        Modifier
                            .size(width = 30.dp, height = 18.dp)
                            .clip(RoundedCornerShape(3.dp))
                            .background(skin.background),
                    ) {
                        Box(
                            Modifier.align(Alignment.CenterStart).padding(start = 5.dp)
                                .size(width = 5.dp, height = 11.dp)
                                .background(Color(skin.bull)),
                        )
                        Box(
                            Modifier.align(Alignment.CenterEnd).padding(end = 5.dp)
                                .size(width = 5.dp, height = 7.dp)
                                .background(
                                    Color(skin.bear),
                                ),
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Text(
                        skin.label,
                        fontFamily = Dossier.fonts.inter,
                        fontSize = 13.sp,
                        color = palette.bone,
                        modifier = Modifier.weight(1f),
                    )
                    if (selected) {
                        Icon(Icons.Filled.Check, null, tint = palette.red, modifier = Modifier.size(16.dp))
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            MonoLabel("BACKGROUND")
            Spacer(Modifier.height(8.dp))
            // Swatches: the first clears the override (the skin's own surface).
            CHART_BACKGROUNDS.chunked(5).forEach { rowItems ->
                Row(
                    Modifier.fillMaxWidth().padding(bottom = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    rowItems.forEach { option ->
                        val selected = option.color == backgroundColor
                        val shown = if (option.color == 0L) OpenChartSkin.of(skinId).background else Color(option.color)
                        Box(
                            Modifier
                                .weight(1f)
                                .height(36.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(shown)
                                .border(
                                    width = if (selected) 2.dp else 1.dp,
                                    color = if (selected) palette.red else palette.bone.copy(alpha = 0.25f),
                                    shape = RoundedCornerShape(6.dp),
                                )
                                .clickable { onPickBackground(option.color) },
                            contentAlignment = Alignment.Center,
                        ) {
                            if (option.color == 0L) {
                                Text(
                                    "AUTO",
                                    fontFamily = Dossier.fonts.inter,
                                    fontSize = 9.sp,
                                    color = if (shown.luminance() > 0.4f) Color(0xFF15181A) else Color(0xFFE9ECF2),
                                )
                            } else if (selected) {
                                Icon(
                                    Icons.Filled.Check,
                                    null,
                                    tint = if (shown.luminance() > 0.4f) Color(0xFF15181A) else Color(0xFFE9ECF2),
                                    modifier = Modifier.size(14.dp),
                                )
                            }
                        }
                    }
                    // Keep the last row's cells the same width as the full rows.
                    repeat(5 - rowItems.size) { Spacer(Modifier.weight(1f)) }
                }
            }
            Spacer(Modifier.height(4.dp))
            MonoLabel("CANDLES")
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = appearance.previousClose, onCheckedChange = { checked -> onAppearance { it.copy(previousClose = checked) } })
                Text("Color bars based on previous close", fontFamily = Dossier.fonts.inter, fontSize = 13.sp, color = palette.bone)
            }
            listOf(
                Triple("Body", appearance.showBody, "body"),
                Triple("Borders", appearance.showBorder, "border"),
                Triple("Wick", appearance.showWick, "wick"),
            ).forEach { (label, checked, part) ->
                val up = when (part) { "body" -> appearance.bodyUp; "border" -> appearance.borderUp; else -> appearance.wickUp }
                val down = when (part) { "body" -> appearance.bodyDown; "border" -> appearance.borderDown; else -> appearance.wickDown }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = checked, onCheckedChange = { value -> onAppearance { current -> when (part) {
                        "body" -> current.copy(showBody = value); "border" -> current.copy(showBorder = value); else -> current.copy(showWick = value)
                    } } })
                    Text(label, modifier = Modifier.weight(1f), fontFamily = Dossier.fonts.inter, fontSize = 13.sp, color = palette.bone)
                    ColorSwatch(up, "$label up color") { editingColor = "${part}Up" }
                    Spacer(Modifier.width(8.dp))
                    ColorSwatch(down, "$label down color") { editingColor = "${part}Down" }
                }
            }
            Spacer(Modifier.height(8.dp))
            MonoLabel("CANDLE PRESETS")
            Spacer(Modifier.height(8.dp))
            CANDLE_THEMES.forEach { theme ->
                val selected = theme.matches(appearance)
                Row(
                    Modifier.fillMaxWidth()
                        .clip(RoundedCornerShape(6.dp))
                        .background(if (selected) palette.panel2 else Color.Transparent)
                        .clickable { onAppearance { theme.applyTo(it) } }
                        .padding(horizontal = 8.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.size(12.dp).clip(RoundedCornerShape(2.dp)).background(Color(theme.bull)))
                    Spacer(Modifier.width(4.dp))
                    Box(Modifier.size(12.dp).clip(RoundedCornerShape(2.dp)).background(Color(theme.bear)))
                    Spacer(Modifier.width(12.dp))
                    Text(
                        theme.label,
                        fontFamily = Dossier.fonts.inter,
                        fontSize = 13.sp,
                        color = palette.bone,
                        modifier = Modifier.weight(1f),
                    )
                    if (selected) {
                        Icon(Icons.Filled.Check, null, tint = palette.red, modifier = Modifier.size(16.dp))
                    }
                }
            }
        }
    }
    editingColor?.let { key ->
        val value = when (key) {
            "bodyUp" -> appearance.bodyUp; "bodyDown" -> appearance.bodyDown
            "borderUp" -> appearance.borderUp; "borderDown" -> appearance.borderDown
            "wickUp" -> appearance.wickUp; else -> appearance.wickDown
        }
        ColorPickerDialog(value = value, onDismiss = { editingColor = null }, onPick = { color ->
            onAppearance { current -> when (key) {
                "bodyUp" -> current.copy(bodyUp = color); "bodyDown" -> current.copy(bodyDown = color)
                "borderUp" -> current.copy(borderUp = color); "borderDown" -> current.copy(borderDown = color)
                "wickUp" -> current.copy(wickUp = color); else -> current.copy(wickDown = color)
            } }
            editingColor = null
        })
    }
}

/**
 * The chart on a full screen: the terminal's layout, not a stretched card.
 *
 * Timeframes along the top, drawing tools and chart actions in a rail down the
 * left, with the plot taking the remaining space in either orientation. The
 * window covers the screen and controls respect cutout and navigation insets.
 */
@Composable
private fun FullscreenChartDialog(
    market: MarketUi,
    chart: ChartSnapshot,
    precision: Int,
    interval: String,
    indicators: List<IndicatorLayer>,
    quickIndicators: List<ChartIndicatorEntity>,
    hiddenIndicatorIds: Set<String>,
    tableIndicatorIds: Set<String>,
    expandedIndicatorTables: Set<String>,
    indicatorListExpanded: Boolean,
    onIndicatorListExpanded: (Boolean) -> Unit,
    onQuickIndicator: (String) -> Unit,
    onQuickTable: (String) -> Unit,
    settings: AppSettings,
    drawings: List<ChartDrawing>,
    tool: DrawingTool,
    onTool: (DrawingTool) -> Unit,
    onInterval: (String) -> Unit,
    onAddDrawing: (ChartDrawing) -> Unit,
    onRemoveDrawing: (ChartDrawing) -> Unit,
    selectedDrawingId: String?,
    selectedDrawingIds: Set<String>,
    multiSelectMode: Boolean,
    onToggleMultiSelect: () -> Unit,
    onSelectDrawing: (String?) -> Unit,
    onToggleSelection: (String) -> Unit,
    onUpdateDrawing: (ChartDrawing) -> Unit,
    onUpdateDrawingGroup: (List<ChartDrawing>) -> Unit,
    onGroupSelected: () -> Unit,
    onUngroupSelected: () -> Unit,
    onDuplicateSelection: () -> Unit,
    onDeleteSelection: () -> Unit,
    onGroupColor: () -> Unit,
    onGroupFill: () -> Unit,
    onGroupWidth: () -> Unit,
    onGroupOpacity: () -> Unit,
    onDash: (ChartDrawing) -> Unit,
    onMidLine: (ChartDrawing) -> Unit,
    onChannelWidth: (ChartDrawing) -> Unit,
    onGroupDash: () -> Unit,
    onGroupChannelWidth: () -> Unit,
    onEditText: (ChartDrawing) -> Unit,
    onEditPosition: (ChartDrawing) -> Unit,
    onEditColor: (ChartDrawing) -> Unit,
    onEditFill: (ChartDrawing) -> Unit,
    onEditTargetColor: (ChartDrawing) -> Unit,
    onEditStopColor: (ChartDrawing) -> Unit,
    onOpacity: (ChartDrawing) -> Unit,
    onWidth: (ChartDrawing) -> Unit,
    onClearDrawings: () -> Unit,
    onLockDrawing: (ChartDrawing) -> Unit,
    onDuplicateDrawing: (ChartDrawing) -> Unit,
    onUndoDrawing: () -> Unit,
    onRedoDrawing: () -> Unit,
    onOpenAppearance: () -> Unit,
    onOpenIndicators: () -> Unit,
    onCreate: (String, String, String, String, String, (Boolean, String) -> Unit) -> Unit,
    onBars: (Int) -> Unit,
    onClose: () -> Unit,
    /** Files the chart exactly as the card's rail does; the dialog draws the same rail. */
    onSendToJournal: () -> Unit = {},
    journalBusy: Boolean = false,
    onOpenReplay: () -> Unit = {},
    /** Tool ids the trader pinned in the drawing rail. */
    pinnedTools: List<String> = emptyList(),
    onTogglePin: (DrawingTool) -> Unit = {},
    /** True while the dialog shows the replay's tape: new bars ease in. */
    barReveal: Boolean = false,
) {
    val palette = Dossier.colors
    val skin = OpenChartSkin.of(settings.chartSkin).withBackground(settings.chartBackground)
    var localTool by remember(tool) { mutableStateOf(tool) }
    LaunchedEffect(localTool) { onTool(localTool) }

    // Drawing the alert line inside full screen keeps the same flow as the card:
    // arm the tool, place the line on the plot, confirm in the panel below.
    var alertArmed by remember { mutableStateOf(false) }
    var targetText by remember { mutableStateOf("") }
    var alertEditorOpen by remember { mutableStateOf(false) }
    var alertSaved by remember { mutableStateOf(false) }
    // Created from the drawing menu's "Alert from box" entry — a dialog, not a
    // second floating chart panel.
    var alertDrawingId by remember { mutableStateOf<String?>(null) }

    // The dialog owns the whole window in both orientations — the chart reaches the
    // glass edge and only the controls keep the cutout/status-bar insets.
    val frameModifier = Modifier.fillMaxSize()
    val sideInsets = Modifier.windowInsetsPadding(
        WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Top)
    )
    // The rail must not run under the gesture bar: its last row (clear) was the
    // control the trader could not reach. Padding here is inside the rail's own
    // background, so the strip itself still reaches the glass edge.
    val railInsets = Modifier.windowInsetsPadding(
        WindowInsets.safeDrawing.only(WindowInsetsSides.Start + WindowInsetsSides.Bottom)
    )
    val bottomInsets = Modifier.windowInsetsPadding(
        WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom)
    )

    Dialog(
        onDismissRequest = onClose,
        // `decorFitsSystemWindows = false` is what makes the dialog own the whole
        // window: with the default the window pads itself for the system bars and
        // the chart stops at an invisible inset even when the bars are hidden.
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        // The dialog has its own window: hide its system bars too, otherwise the
        // activity goes immersive but the dialog still stops at the status bar.
        val dialogView = LocalView.current
        DisposableEffect(dialogView) {
            val dialogRoot = dialogView.parent as? View
            val window = (dialogRoot as? DialogWindowProvider)?.window
            // Compose's dialog root normally reserves elevation/shadow space. It
            // must not inset a chart that is intended to cover the whole window.
            dialogRoot?.elevation = 0f
            val fillWindow = Runnable {
                window?.setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT)
            }
            // `FLAG_LAYOUT_IN_SCREEN` is what actually reaches the last row of
            // pixels. Without it the dialog's own window is laid out *between*
            // the system bars even though the activity is immersive, which is the
            // uncovered strip at the bottom of the full-screen chart: the plot
            // stops short and the buttons in the foot are clipped by the edge.
            // The flag lets this window draw over the bar area, and the bars are
            // hidden below, so nothing is painted over that the user needs.
            var focusListener: View.OnFocusChangeListener? = null
            if (window != null) {
                WindowCompat.setDecorFitsSystemWindows(window, false)
                window.setBackgroundDrawable(ColorDrawable(palette.bg.toArgb()))
                window.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
                window.addFlags(WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN)
                window.setDimAmount(0f)
                window.setGravity(Gravity.TOP or Gravity.START)
                window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
                window.decorView.setPadding(0, 0, 0, 0)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    window.attributes = window.attributes.apply {
                        layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                    }
                }
                window.setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT)
                // Dialog setup/measurement may initially reset its height to
                // WRAP_CONTENT. Apply the full-screen size after it is shown too.
                window.decorView.post(fillWindow)
                // Insets land after the first layout: re-apply the full-screen size
                // once they are known, so the window is not left one nav-bar tall.
                window.decorView.setOnApplyWindowInsetsListener { view, insets ->
                    if (window.attributes.height != WindowManager.LayoutParams.MATCH_PARENT) fillWindow.run()
                    view.onApplyWindowInsets(insets)
                }
            }
            val controller = if (window != null) WindowCompat.getInsetsController(window, dialogView) else null
            fun goImmersive() {
                if (controller == null) return
                controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                controller.hide(WindowInsetsCompat.Type.systemBars())
            }
            // A transient swipe from the edge shows the bars for a moment. When the
            // dialog regains focus they are hidden again — otherwise the strip
            // stayed on screen until the trader touched the chart.
            goImmersive()
            focusListener = View.OnFocusChangeListener { _, hasFocus -> if (hasFocus) goImmersive() }
            focusListener?.let { window?.decorView?.onFocusChangeListener = it }
            onDispose {
                window?.decorView?.removeCallbacks(fillWindow)
                if (window != null) {
                    val previous = focusListener
                    if (window.decorView.onFocusChangeListener === previous) {
                        window.decorView.onFocusChangeListener = null
                    }
                    WindowCompat.getInsetsController(window, dialogView).show(WindowInsetsCompat.Type.systemBars())
                }
            }
        }
        Box(frameModifier.background(palette.bg)) {
            Column(Modifier.fillMaxSize()) {
                // The plot already has its own symbol/price legend. Keep only one
                // compact control row, leaving the rest of the window for the plot.
                Row(
                    Modifier.fillMaxWidth().then(sideInsets).padding(start = 4.dp, end = 2.dp, top = 2.dp, bottom = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IntervalRail(
                        skin = skin,
                        interval = interval,
                        onInterval = onInterval,
                        modifier = Modifier.weight(1f),
                        onDark = true,
                        compact = true,
                    )
                    Spacer(Modifier.width(4.dp))
                    BarCountSelect(
                        bars = chart.requestedBars,
                        onBars = onBars,
                        modifier = Modifier.width(84.dp),
                        compact = true,
                    )
                    // Replay and send-to-journal belong on the top bar, the way the
                    // dashboard puts them: they act on the chart as a whole, not on
                    // a drawing. Keeping them *here* also means the left rail does
                    // not carry a second copy of either.
                    ChartAction(
                        icon = "rewind",
                        contentDescription = "Replay · Historical backtest",
                        onClick = onOpenReplay,
                    )
                    ChartAction(
                        icon = "book",
                        contentDescription = "Send to journal",
                        active = false,
                        onClick = { if (!journalBusy) onSendToJournal() },
                    )
                    ChartAction(icon = "close", contentDescription = "Close", onClick = onClose)
                }
                Row(Modifier.fillMaxWidth().weight(1f)) {
                    // Tools and actions live in a rail on the left, not under the plot.
                    DrawingRail(
                        tool = localTool,
                        onTool = { picked ->
                            localTool = picked
                            if (picked != DrawingTool.NONE) {
                                if (multiSelectMode) onToggleMultiSelect()
                                alertArmed = false
                            }
                        },
                        onClear = onClearDrawings,
                        multiSelectMode = multiSelectMode,
                        onToggleMultiSelect = { localTool = DrawingTool.NONE; if (!multiSelectMode) alertArmed = false; onToggleMultiSelect() },
                        onUndo = onUndoDrawing,
                        onRedo = onRedoDrawing,
                        alertArmed = alertArmed,
                        onAlertLine = {
                            alertArmed = !alertArmed
                            if (alertArmed) {
                                localTool = DrawingTool.NONE
                                onTool(DrawingTool.NONE)
                            }
                        },
                        onIndicators = onOpenIndicators,
                        onAppearance = onOpenAppearance,
                        indicatorCount = indicators.size,
                        pinnedTools = pinnedTools,
                        onTogglePin = onTogglePin,
                        sideInsets = railInsets,
                    )
                    var chartSize by remember { mutableStateOf(IntSize.Zero) }
                    Box(Modifier.weight(1f).fillMaxHeight().onSizeChanged { chartSize = it }) {
                        PriceChart(
                            candles = chart.candles,
                            precision = precision,
                            modifier = Modifier.fillMaxSize(),
                            layers = indicators,
                            resetKey = market.symbol + interval + "full",
                            viewportKey = market.symbol,
                            loading = chart.loading,
                            bullColor = settings.candleBull,
                            bearColor = settings.candleBear,
                            candleAppearance = settings.candleAppearance,
                            drawings = drawings,
                            tool = localTool,
                            onToolChange = { localTool = it },
                            onAddDrawing = onAddDrawing,
                            onRemoveDrawing = onRemoveDrawing,
                            selectedDrawingId = selectedDrawingId,
                            selectedDrawingIds = selectedDrawingIds,
                            multiSelectMode = multiSelectMode,
                            onSelectDrawing = onSelectDrawing,
                            onToggleSelection = onToggleSelection,
                            onUpdateDrawing = onUpdateDrawing,
                            onUpdateDrawingGroup = onUpdateDrawingGroup,
                            symbol = market.symbol,
                            timeframeLabel = intervalLabel(interval),
                            intervalMs = intervalMillis(interval),
                            skinId = settings.chartSkin,
                            backgroundColor = settings.chartBackground,
                            barReveal = barReveal,
                            alertLine = if (alertArmed) targetText.toDoubleOrNull() else null,
                            onPlaceAlert = if (alertArmed) {
                                { price -> targetText = String.format(Locale.US, "%.${precision}f", price) }
                            } else {
                                null
                            },
                        )
                        QuickIndicatorList(quickIndicators, hiddenIndicatorIds, tableIndicatorIds, expandedIndicatorTables,
                            indicatorListExpanded, onIndicatorListExpanded, onQuickIndicator, onQuickTable,
                            Modifier.align(Alignment.TopStart).padding(start = 8.dp, top = 32.dp))
                        val selected = drawings.filter { it.id in selectedDrawingIds }
                        if (selected.size > 1 && localTool == DrawingTool.NONE && !alertArmed) {
                            MultipleDrawingToolbar(selected, chartSize, precision = precision, onGroup = onGroupSelected, onUngroup = onUngroupSelected,
                                onDuplicate = onDuplicateSelection, onDelete = onDeleteSelection, onColor = onGroupColor,
                                onFill = onGroupFill, onWidth = onGroupWidth, onOpacity = onGroupOpacity,
                                onDash = onGroupDash, onChannelWidth = onGroupChannelWidth)
                        } else drawings.firstOrNull { it.id == selectedDrawingId }?.let { selected ->
                            if (localTool == DrawingTool.NONE && !alertArmed) {
                                FloatingDrawingToolbar(selected, chartSize, precision = precision, fallbackColor = skin.axisText, onColor = { onEditColor(selected) },
                                    onFillColor = { onEditFill(selected) }, onOpacity = { onOpacity(selected) }, onWidth = { onWidth(selected) },
                                    onTargetColor = { onEditTargetColor(selected) }, onStopColor = { onEditStopColor(selected) },
                                    onDash = { onDash(selected) }, onMidLine = { onMidLine(selected) }, onChannelWidth = { onChannelWidth(selected) }, onEditText = { onEditText(selected) },
                                    onEditPosition = { onEditPosition(selected) },
                                    onLock = { onLockDrawing(selected) }, onUngroup = onUngroupSelected, onDuplicate = { onDuplicateDrawing(selected) },
                                    onDelete = { onRemoveDrawing(selected) },
                                    onAlert = if (selected.tool == DrawingTool.RECT || selected.tool == DrawingTool.HLINE) {
                                        { alertDrawingId = selected.id }
                                    } else {
                                        null
                                    })
                            }
                        }
                    }
                }
                if (alertArmed) {
                    Row(
                        Modifier.fillMaxWidth().then(bottomInsets)
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            "Drag on the plot to place the alert line, or enter a price.",
                            fontFamily = Dossier.fonts.inter,
                            fontSize = 11.sp,
                            color = palette.muted,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            "NEW ALERT",
                            Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(palette.filled)
                                .clickable { alertEditorOpen = true }
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            fontFamily = Dossier.fonts.jetbrainsMono,
                            fontSize = 9.5.sp,
                            letterSpacing = 0.8.sp,
                            color = palette.onFilled,
                        )
                    }
                }
            }
            if (alertEditorOpen) {
                BackHandler {
                    alertEditorOpen = false
                    if (alertSaved) {
                        alertArmed = false
                        targetText = ""
                        alertSaved = false
                    }
                }
                Box(
                    Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.65f))
                        .imePadding().then(sideInsets).then(bottomInsets).padding(12.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(
                        Modifier.widthIn(max = 560.dp).fillMaxWidth().fillMaxHeight(0.95f)
                            .clip(RoundedCornerShape(12.dp)).background(palette.bg)
                            .verticalScroll(rememberScrollState()).padding(16.dp),
                    ) {
                        SectionLabel("", "New alert")
                        AlertDrawPanel(
                            market = market,
                            targetText = targetText,
                            inOverlay = true,
                            onTargetText = { targetText = it },
                            onClose = {
                                alertEditorOpen = false
                                if (alertSaved) {
                                    alertArmed = false
                                    targetText = ""
                                    alertSaved = false
                                }
                            },
                            onCreate = { target, note, channel, condition, callback ->
                                onCreate(market.pair, target, note, channel, condition) { ok, message ->
                                    if (ok) alertSaved = true
                                    callback(ok, message)
                                }
                            },
                        )
                    }
                }
            }
            val alertDrawing = drawings.firstOrNull { it.id == alertDrawingId &&
                (it.tool == DrawingTool.RECT || it.tool == DrawingTool.HLINE) }
            if (alertDrawing != null) {
                DrawingAlertDialog(
                    market = market,
                    drawing = alertDrawing,
                    precision = precision,
                    onClose = { alertDrawingId = null },
                    onCreate = { target, note, channel, condition, callback ->
                        onCreate(market.pair, target, note, channel, condition) { ok, message ->
                            callback(ok, message)
                        }
                    },
                )
            }
        }
    }
}

/**
 * The left rail of the full-screen chart: drawing tools on top, the chart actions
 * under them, clear at the bottom. Vertical so the plot keeps its width.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun DrawingRail(
    tool: DrawingTool,
    onTool: (DrawingTool) -> Unit,
    onClear: () -> Unit,
    multiSelectMode: Boolean,
    onToggleMultiSelect: () -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    alertArmed: Boolean,
    onAlertLine: () -> Unit,
    onIndicators: () -> Unit,
    onAppearance: () -> Unit,
    indicatorCount: Int,
    /** Tool ids the trader pinned with a star, in pin order. */
    pinnedTools: List<String>,
    onTogglePin: (DrawingTool) -> Unit,
    sideInsets: Modifier,
) {
    val palette = Dossier.colors
    // Same families, the same line-icon glyphs and the same star as the web
    // sidebar: pointer / lines / shapes / positions / annotate. A family is a
    // *row that opens*, not five permanent buttons — the flat list put twenty
    // glyphs on a 48 dp strip and the trader had to hunt for the one they wanted.
    val toolGroups = DrawingToolFamilies
    // Which family is open, by name. One at a time keeps the strip short.
    var openFamily by remember { mutableStateOf<String?>(null) }
    // The glyph that represents each family on its closed row.
    val familyIcon = mapOf(
        "Pointer" to "cursor", "Lines" to "trend", "Shapes" to "rect", "Positions" to "longPosition",
    )
    val pinned = toolGroups.flatMap { it.second }.filter { it.first.id in pinnedTools }
    // The background is painted *before* the inset padding, so the rail's panel
    // colour covers the gesture-bar strip while its buttons stay above it. This is
    // the bottom of image 1: the old order left a bare page-coloured band.
    Column(
        Modifier
            .width(48.dp)
            .fillMaxHeight()
            .background(palette.panel)
            .then(sideInsets)
            .verticalScroll(rememberScrollState())
            .padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        // Pinned tools first, exactly as the web palette floats them above the
        // families: the tools this trader actually uses are one tap away.
        pinned.forEach { (kind, icon) ->
            Box(
                Modifier
                    .size(38.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(if (tool == kind) palette.filled else Color.Transparent)
                    .semantics { contentDescription = kind.label }
                    .clickable { onTool(kind) },
                contentAlignment = Alignment.Center,
            ) {
                LineIcon(icon, size = 18.dp, tint = if (tool == kind) palette.onFilled else palette.muted)
            }
        }
        if (pinned.isNotEmpty()) Spacer(Modifier.height(2.dp).fillMaxWidth().background(palette.line))

        toolGroups.forEach { (group, entries) ->
            val open = openFamily == group
            // A family whose active tool is inside it shows the selection on the
            // closed row too, so the rail always says which tool is armed.
            val activeInside = entries.any { it.first == tool }
            Box(
                Modifier
                    .size(38.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(if (open || activeInside) palette.filled else Color.Transparent)
                    .semantics { contentDescription = group }
                    .clickable { openFamily = if (open) null else group },
                contentAlignment = Alignment.Center,
            ) {
                LineIcon(
                    familyIcon[group] ?: "cursor",
                    size = 18.dp,
                    tint = if (open || activeInside) palette.onFilled else palette.muted,
                )
            }
            if (open) {
                entries.forEach { (kind, icon) ->
                    Box(
                        Modifier
                            .size(38.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(if (tool == kind) palette.filled.copy(alpha = 0.22f) else Color.Transparent)
                            .semantics { contentDescription = kind.label }
                            .combinedClickable(
                                onClick = {
                                    onTool(kind)
                                    openFamily = null
                                },
                                onLongClick = { onTogglePin(kind) },
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        LineIcon(icon, size = 17.dp, tint = if (tool == kind) palette.bone else palette.muted)
                        // The star lives in the corner of every tool in an open
                        // family: filled = pinned, outline = not. Long-press is the
                        // phone's equivalent of clicking the web palette's star.
                        Box(
                            Modifier
                                .align(Alignment.TopEnd)
                                .padding(top = 1.dp, end = 1.dp)
                                .clickable { onTogglePin(kind) }
                                .semantics { contentDescription = if (kind.id in pinnedTools) "Unpin ${kind.label}" else "Pin ${kind.label}" },
                        ) {
                            Text(
                                if (kind.id in pinnedTools) "\u2605" else "\u2606",
                                color = if (kind.id in pinnedTools) palette.red else palette.dim,
                                fontSize = 9.sp,
                                fontFamily = Dossier.fonts.jetbrainsMono,
                            )
                        }
                    }
                }
                Spacer(Modifier.height(2.dp).fillMaxWidth().background(palette.line))
            }
        }
        Spacer(Modifier.height(2.dp).fillMaxWidth().background(palette.line))
        Box(
            Modifier
                .size(38.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(if (alertArmed) palette.filled else Color.Transparent)
                .clickable(onClick = onAlertLine),
            contentAlignment = Alignment.Center,
        ) {
            LineIcon(
                "bell",
                size = 18.dp,
                tint = if (alertArmed) palette.onFilled else palette.muted,
            )
        }
        // Send-to-journal and Replay are in the top bar, exactly as the dashboard
        // has them: anything the top rail owns is not repeated down here.
        ChartAction(
            icon = "indicators",
            badge = if (indicatorCount > 0) indicatorCount.toString() else null,
            active = indicatorCount > 0,
            contentDescription = "Indicators",
            onClick = onIndicators,
        )
        ChartAction(icon = "sliders", contentDescription = "Chart appearance", onClick = onAppearance)
        ChartAction(icon = "multiselect", contentDescription = "Select multiple drawings", active = multiSelectMode, onClick = onToggleMultiSelect)
        ChartAction(icon = "undo", contentDescription = "Undo drawing", onClick = onUndo)
        ChartAction(icon = "redo", contentDescription = "Redo drawing", onClick = onRedo)
        Spacer(Modifier.height(4.dp))
        Box(
            Modifier
                .size(38.dp)
                .clip(RoundedCornerShape(6.dp))
                .clickable(onClick = onClear),
            contentAlignment = Alignment.Center,
        ) {
            LineIcon(
                "trash",
                size = 17.dp,
                tint = palette.dim,
            )
        }
    }
}

/**
 * The "Draw alert line" page for a chart that is *not* full screen.
 *
 * The full-screen chart already opens the editor over the plot; the card used to
 * expand an inline panel instead, which threw the chart off the bottom of the
 * screen and left the trader typing a price with nothing to read it against. This
 * is the same page in the same shape: a scrim over the whole card, insets respected
 * for the keyboard and the system bars, and a scrollable card holding
 * [AlertDrawPanel] — so both entry points behave identically.
 */
@Composable
private fun AlertSheet(
    market: MarketUi,
    targetText: String,
    precision: Int,
    onTargetText: (String) -> Unit,
    onClose: () -> Unit,
    onCreate: (target: String, note: String, channel: String, condition: String, cb: (Boolean, String) -> Unit) -> Unit,
) {
    val palette = Dossier.colors
    // A Dialog, not a Box in place.
    //
    // This sheet is opened from `MarketCard`, and the card is an `item {}` of the
    // dashboard's `LazyColumn`. Inside a list item the maximum height runs to
    // infinity, and `verticalScroll` refuses to be measured that way: the whole
    // app died with "Vertically scrollable component was measured with an infinity
    // maximum height constraints". A Dialog gets its own window with a real height,
    // which is also what makes the scrim cover the screen rather than the card.
    Dialog(
        onDismissRequest = onClose,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.65f))
                .imePadding()
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom))
                .padding(12.dp),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                Modifier
                    .widthIn(max = 560.dp)
                    .fillMaxWidth()
                    .fillMaxHeight(0.95f)
                    .clip(RoundedCornerShape(12.dp))
                    .background(palette.bg)
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
            ) {
                SectionLabel("", "New alert")
                AlertDrawPanel(
                    market = market,
                    targetText = targetText,
                    inOverlay = true,
                    onTargetText = onTargetText,
                    onClose = onClose,
                    onCreate = { target, note, channel, condition, callback ->
                        onCreate(target, note, channel, condition) { ok, message ->
                            // A saved alert drops the line so the chart returns to a
                            // clean plot; the panel itself already reports the result.
                            if (ok) onClose()
                            callback(ok, message)
                        }
                    },
                )
            }
        }
    }
}

/**
 * The "draw alert line" panel.
 *
 * The line itself is not drawn here: it lives inside [com.pricealert.dossier.ui.markets.PriceChart],
 * on the chart's own price scale, and a tap or drag on the plot writes the price
 * under the finger back into [targetText]. Keeping one transform means the line,
 * its chip and this field can never show three different numbers.
 */
@Composable
private fun AlertDrawPanel(
    market: MarketUi,
    targetText: String,
    onTargetText: (String) -> Unit,
    onClose: () -> Unit,
    onCreate: (target: String, note: String, channel: String, condition: String, cb: (Boolean, String) -> Unit) -> Unit,
    inOverlay: Boolean = false,
    /** Overrides the drag-line eyebrow; the drawing-alert flow is not a line drag. */
    eyebrow: String? = null,
    /** Overrides the hint under the target field for the same reason. */
    hint: String? = null,
) {
    val palette = Dossier.colors
    val live = market.quote?.price

    var note by remember(market.symbol) { mutableStateOf("") }
    var channel by remember(market.symbol) { mutableStateOf(AlertFactory.CHANNELS.first()) }
    var confirmationMode by remember(market.symbol) { mutableStateOf(StructureConfirmationConfig.MODE_NONE) }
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
            eyebrow ?: if (live == null) "NO QUOTE YET — TYPE A PRICE OR WAIT FOR STREAM" else "DRAG THE DASHED LINE OR TYPE A TARGET",
            if (live == null) palette.red else palette.dim,
        )
        Spacer(Modifier.height(10.dp))
        DossierTextField(
            value = targetText,
            onValueChange = { onTargetText(normalizeNumber(it)) },
            label = "Alert price",
            placeholder = "e.g. ${market.quote?.display ?: "—"}",
        )
        Text(
            hint ?: if (inOverlay) "Close this form to adjust the line on the chart." else "Tap or drag on the chart to place the line.",
            fontFamily = Dossier.fonts.inter,
            fontSize = 10.5.sp,
            color = palette.muted,
        )
        Spacer(Modifier.height(10.dp))
        AlertConditionPicker(confirmationMode) { confirmationMode = it }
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
                    onCreate(targetText, finalNote, channel, confirmationMode) { ok, msg ->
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

/**
 * "Alert from box" / "New price alert" for a selected drawing.
 *
 * A horizontal level goes straight to the form; a box asks for an edge first. It is
 * a regular dialog, not a floating panel: the chart keeps exactly one floating
 * surface (the drawing menu the action came from). The alert is created through
 * the shared [AlertFactory] path with a plain price level — later edits to the
 * drawing do not move it, matching the browser's behaviour.
 */
@Composable
private fun DrawingAlertDialog(
    market: MarketUi,
    drawing: ChartDrawing,
    precision: Int,
    onClose: () -> Unit,
    onCreate: (target: String, note: String, channel: String, condition: String, cb: (Boolean, String) -> Unit) -> Unit,
) {
    val palette = Dossier.colors
    val isBox = drawing.tool == DrawingTool.RECT
    val top = maxOf(drawing.p1, drawing.p2)
    val bottom = minOf(drawing.p1, drawing.p2)
    val live = market.quote?.price
    fun fmt(v: Double) = String.format(Locale.US, "%.${precision}f", v)
    var boundary by remember(drawing.id) {
        mutableStateOf(
            when {
                live == null -> "top"
                abs(live - top) <= abs(live - bottom) -> "top"
                else -> "bottom"
            },
        )
    }
    var step by remember(drawing.id) { mutableStateOf(if (isBox) 0 else 1) }
    var targetText by remember(drawing.id) { mutableStateOf(fmt(if (isBox) top else drawing.p1)) }

    Dialog(
        onDismissRequest = onClose,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(
            Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.6f))
                .imePadding().padding(16.dp),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                Modifier
                    .widthIn(max = 430.dp)
                    .fillMaxWidth()
                    .fillMaxHeight(0.92f)
                    .clip(RoundedCornerShape(16.dp))
                    .background(palette.panel)
                    .border(1.dp, palette.line, RoundedCornerShape(16.dp))
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 18.dp, vertical = 14.dp),
            ) {
                if (step == 0) {
                    MonoLabel("Alert from box", palette.dim)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "${fmt(top)} - ${fmt(bottom)}",
                        fontFamily = Dossier.fonts.jetbrainsMono,
                        fontWeight = FontWeight.Medium,
                        fontSize = 14.sp,
                        color = palette.bone,
                    )
                    Spacer(Modifier.height(12.dp))
                    MonoLabel("Alert level", palette.dim)
                    Spacer(Modifier.height(8.dp))
                    BoxBoundaryOption(
                        label = "Upper",
                        price = fmt(top),
                        selected = boundary == "top",
                        onClick = { boundary = "top" },
                    )
                    Spacer(Modifier.height(6.dp))
                    BoxBoundaryOption(
                        label = "Lower",
                        price = fmt(bottom),
                        selected = boundary == "bottom",
                        onClick = { boundary = "bottom" },
                    )
                    Spacer(Modifier.height(10.dp))
                    Text(
                        buildString {
                            if (live != null) append("Last price: ${fmt(live)}. ")
                            append("The alert uses the level you pick; later changes to the box do not move it.")
                        },
                        fontFamily = Dossier.fonts.inter,
                        fontSize = 10.5.sp,
                        color = palette.muted,
                    )
                    Spacer(Modifier.height(14.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        DossierButton("Cancel", onClose, variant = ButtonVariant.GHOST, modifier = Modifier.weight(1f))
                        DossierButton("Continue", {
                            targetText = if (boundary == "top") fmt(top) else fmt(bottom)
                            step = 1
                        }, modifier = Modifier.weight(1f))
                    }
                } else {
                    AlertDrawPanel(
                        market = market,
                        targetText = targetText,
                        onTargetText = { targetText = it },
                        onClose = onClose,
                        onCreate = onCreate,
                        eyebrow = if (isBox) "From the box — the edge you picked" else "New price alert",
                        hint = "The alert fires on this price level; later changes to the drawing do not move it.",
                    )
                }
            }
        }
    }
}

/** One edge of the box as a selectable radio row. */
@Composable
private fun BoxBoundaryOption(
    label: String,
    price: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val palette = Dossier.colors
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .border(1.dp, if (selected) palette.red else palette.lineStrong, RoundedCornerShape(10.dp))
            .background(if (selected) palette.panel2 else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(16.dp).clip(CircleShape)
                .border(1.5.dp, if (selected) palette.red else palette.lineStrong, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            if (selected) Box(Modifier.size(8.dp).clip(CircleShape).background(palette.red))
        }
        Spacer(Modifier.width(10.dp))
        Text(
            label,
            fontFamily = Dossier.fonts.inter,
            fontSize = 12.sp,
            color = palette.bone,
            modifier = Modifier.weight(1f),
        )
        Text(price, fontFamily = Dossier.fonts.jetbrainsMono, fontSize = 12.sp, color = palette.bone)
    }
}

@Composable
private fun <T> kotlinx.coroutines.flow.StateFlow<T>.collectAsStateCompat() =
    this.collectAsState()

/**
 * Timeframes offered above the chart. The list lives in [ChartTimeframe] because
 * the web dashboard serves the same one: two lists drifted apart once already,
 * and a timeframe only the browser knew left this rail with nothing highlighted.
 */
private val CHART_INTERVALS: List<Pair<String, String>> = ChartTimeframe.pairs

private fun intervalLabel(interval: String): String = ChartTimeframe.label(interval)

/**
 * Nominal bar duration for the countdown clock: every shared intraday timeframe
 * has one, so `2M`, seconds and synthetic multi-hour bars all tick. `1D` and an
 * unknown interval stay at 0 — a daily candle timestamp does not identify the
 * exchange session close, so there is no honest countdown.
 */
private fun intervalMillis(interval: String): Long = ChartTimeframe.barMillis(interval)

/** What every pane needs besides its own candles. */
private data class ChartPaneStyle(
    val precisionOf: (String) -> Int,
    val skinId: String,
    val background: Long,
    val appearance: CandleAppearance?,
    val bull: Long?,
    val bear: Long?,
    val focused: Int,
    val onFocus: (Int) -> Unit,
)

/**
 * Two or four charts at once. Pane 0 is the shared chart the phone and the
 * dashboard already follow; the rest are extra feeds allocated by the chosen
 * layout. Tapping a pane focuses it, and the instrument menu plus the timeframe
 * rail then act on that pane.
 */
@Composable
private fun SplitChartGrid(
    layout: ChartPaneLayout,
    primary: ChartSnapshot,
    extra: List<TradingViewChartFeed>,
    focused: Int,
    panes: List<PaneIndicatorUi>,
    style: ChartPaneStyle,
    tool: DrawingTool,
    onTool: (DrawingTool) -> Unit,
    settings: AppSettings,
    onDrawings: (String, (List<ChartDrawing>) -> List<ChartDrawing>) -> Unit,
) {
    // Any rows x columns the layout asks for: pane 0 is the shared chart, the
    // rest are the extra feeds in order. Each cell receives its own indicator
    // state — overlays, hidden eyes and the collapsible quick list — so a hide
    // on one chart never reaches the others.
    Column(Modifier.fillMaxSize()) {
        for (row in 0 until layout.rows) {
            Row(Modifier.fillMaxWidth().weight(1f)) {
                for (column in 0 until layout.columns) {
                    val index = row * layout.columns + column
                    val paneUi = panes.getOrNull(index)
                    if (index == 0) PaneChart(primary, 0, style, paneUi, tool, onTool, settings, onDrawings)
                    else FeedPane(extra.getOrNull(index - 1), index, style, paneUi, tool, onTool, settings, onDrawings)
                }
            }
        }
    }
}

/** One pane backed by an extra chart feed. RowScope, so a missing pane still holds its column. */
@Composable
private fun RowScope.FeedPane(
    feed: TradingViewChartFeed?,
    index: Int,
    style: ChartPaneStyle,
    paneUi: PaneIndicatorUi?,
    tool: DrawingTool,
    onTool: (DrawingTool) -> Unit,
    settings: AppSettings,
    onDrawings: (String, (List<ChartDrawing>) -> List<ChartDrawing>) -> Unit,
) {
    if (feed == null) {
        Spacer(Modifier.weight(1f))
        return
    }
    val snapshot by feed.state.collectAsStateCompat()
    PaneChart(snapshot, index, style, paneUi, tool, onTool, settings, onDrawings)
}

/** One cell: candles, the pane's own symbol label, overlays and quick indicator list. */
@Composable
private fun RowScope.PaneChart(
    snapshot: ChartSnapshot,
    index: Int,
    style: ChartPaneStyle,
    paneUi: PaneIndicatorUi? = null,
    tool: DrawingTool = DrawingTool.NONE,
    onTool: (DrawingTool) -> Unit = {},
    settings: AppSettings? = null,
    onDrawings: ((String, (List<ChartDrawing>) -> List<ChartDrawing>) -> Unit)? = null,
) {
    val palette = Dossier.colors
    val focused = index == style.focused
    // Per-pane drawing state: each pane has its own key `SYMBOL|*` and its own selection.
    val drawingKey = ChartDrawings.key(snapshot.symbol, snapshot.interval)
    val drawings = if (settings != null) remember(settings.chartDrawings, drawingKey) { ChartDrawings.decode(settings.chartDrawings, drawingKey) } else emptyList()
    var selectedDrawingId by remember(drawingKey) { mutableStateOf<String?>(null) }
    var selectedDrawingIds by remember(drawingKey) { mutableStateOf<Set<String>>(emptySet()) }
    var multiSelectMode by remember(drawingKey) { mutableStateOf(false) }
    val selectDrawing: (String?) -> Unit = { id ->
        if (id == null) { selectedDrawingId = null; selectedDrawingIds = emptySet() }
        else {
            if (id !in selectedDrawingIds) selectedDrawingIds = drawingUnitIds(drawings, id)
            selectedDrawingId = id
        }
    }
    val toggleSelection: (String) -> Unit = { id ->
        val next = toggleDrawingUnit(drawings, selectedDrawingIds, id)
        selectedDrawingIds = next
        selectedDrawingId = if (id in next) id else next.firstOrNull()
    }
    val addDrawing: (ChartDrawing) -> Unit = { drawing ->
        if (onDrawings != null) onDrawings(drawingKey) { current -> current + drawing }
        // Select the new drawing like the main chart does
        selectedDrawingIds = drawingUnitIds(listOf(drawing), drawing.id)
        selectedDrawingId = drawing.id
    }
    val updateDrawing: (ChartDrawing) -> Unit = { updated ->
        onDrawings?.invoke(drawingKey) { current -> current.map { if (it.id == updated.id && !it.locked) it.copy(t1 = updated.t1, p1 = updated.p1, t2 = updated.t2, p2 = updated.p2, stopPrice = updated.stopPrice) else it } }
    }
    val updateDrawingGroup: (List<ChartDrawing>) -> Unit = { updated ->
        onDrawings?.invoke(drawingKey) { current ->
            val byId = updated.associateBy { it.id }
            current.map { if (it.id in byId && !it.locked) byId[it.id] ?: it else it }
        }
    }
    Box(
        Modifier.weight(1f).fillMaxHeight().padding(1.dp)
            .clip(RoundedCornerShape(6.dp))
            .border(
                width = 1.dp,
                color = if (focused) palette.red else palette.line,
                shape = RoundedCornerShape(6.dp),
            )
            .clickable { style.onFocus(index) },
    ) {
        PriceChart(
            candles = snapshot.candles,
            precision = style.precisionOf(snapshot.symbol),
            modifier = Modifier.fillMaxSize(),
            layers = paneUi?.layers.orEmpty(),
            resetKey = snapshot.symbol + snapshot.interval,
            viewportKey = snapshot.symbol,
            loading = snapshot.loading,
            bullColor = style.bull,
            bearColor = style.bear,
            candleAppearance = style.appearance,
            drawings = drawings,
            tool = tool,
            onToolChange = onTool,
            onAddDrawing = addDrawing,
            onRemoveDrawing = { removed -> onDrawings?.invoke(drawingKey) { current -> deleteDrawingUnits(current, setOf(removed.id)) } },
            selectedDrawingId = selectedDrawingId,
            selectedDrawingIds = selectedDrawingIds,
            multiSelectMode = multiSelectMode,
            onSelectDrawing = selectDrawing,
            onToggleSelection = toggleSelection,
            onUpdateDrawing = updateDrawing,
            onUpdateDrawingGroup = updateDrawingGroup,
            symbol = snapshot.symbol,
            timeframeLabel = intervalLabel(snapshot.interval),
            intervalMs = intervalMillis(snapshot.interval),
            skinId = style.skinId,
            backgroundColor = style.background,
        )
        Text(
            "${snapshot.symbol.ifBlank { "—" }} · ${intervalLabel(snapshot.interval)}",
            Modifier.align(Alignment.TopEnd).padding(4.dp),
            fontFamily = Dossier.fonts.jetbrainsMono,
            fontSize = 8.sp,
            color = if (focused) palette.red else palette.muted,
        )
        paneUi?.let { ui ->
            QuickIndicatorList(
                ui.active, ui.hidden, ui.tableIds, ui.expandedTables,
                ui.listExpanded, ui.onListExpanded, ui.onVisibility, ui.onTable,
                Modifier.align(Alignment.TopStart).padding(start = 6.dp, top = 26.dp),
            )
        }
        if (snapshot.candles.isEmpty()) {
            // The shared chart already explains itself; an extra pane used to sit
            // there as a blank rectangle, which reads as a broken layout.
            Text(
                if (snapshot.failed) "No candles — reconnecting…" else "Requesting candles…",
                Modifier.align(Alignment.Center).padding(horizontal = 6.dp),
                fontFamily = Dossier.fonts.jetbrainsMono,
                fontSize = 8.sp,
                color = palette.muted,
            )
        }
    }
}

/** Solid -> dashed -> dotted -> solid, matching the browser's three-way control. */
private fun nextDash(current: List<Float>): List<Float> = when {
    current.isEmpty() -> listOf(5f, 3f)
    current.first() >= 4f -> listOf(2f, 2f)
    else -> emptyList()
}

private fun dashLabel(dash: List<Float>): String = when {
    dash.isEmpty() -> "SOLID"
    dash.first() >= 4f -> "DASH"
    else -> "DOT"
}

/** Off -> solid -> dashed -> dotted -> off, matching the browser's four-way control. */
private fun nextMidLine(current: String?): String? = when (current) {
    null -> "solid"
    "solid" -> "dash"
    "dash" -> "dot"
    else -> null
}

private fun midLineLabel(midLine: String?): String = when (midLine) {
    "solid" -> "SOLID"
    "dash" -> "DASH"
    "dot" -> "DOT"
    else -> "OFF"
}

/**
 * Parallel-channel width, cycled as a fraction of the drawing's own price span so
 * the control means the same thing on gold and on a currency pair. The browser
 * stores the result as price units, which is why [ChartDrawing.channelWidth] is
 * not a percentage.
 */
private fun nextChannelWidth(drawing: ChartDrawing): Float? {
    val span = abs(drawing.p2 - drawing.p1).takeIf { it > 0.0 }
        ?: (abs(drawing.p1) * 0.002).takeIf { it > 0.0 }
        ?: 1.0
    val ratio = drawing.channelWidth?.let { it / span.toFloat() }
    val next = when {
        ratio == null -> 0.25f
        ratio < 0.4f -> 0.5f
        ratio < 0.75f -> 1f
        ratio < 1.25f -> 1.5f
        else -> null
    }
    return next?.let { (span * it).toFloat() }
}

private fun channelLabel(drawing: ChartDrawing): String {
    val span = abs(drawing.p2 - drawing.p1)
    val ratio = drawing.channelWidth?.let { if (span > 0.0) it / span.toFloat() else null }
    return ratio?.let { "CH ${(it * 100).roundToInt()}%" } ?: "CH 50%"
}

/**
 * Timeframe pill, styled after the terminal's toolbar: the active one is a solid
 * teal chip with near-black text, the rest are quiet mono labels.
 */
/**
 * The timeframe rail: one bordered box, compact cells, the active one filled.
 * Same control on the card and in the full-screen chart.
 */
@Composable
private fun IntervalRail(
    // The rail no longer tints itself from the chart skin: the selected chip
    // follows the app theme, so a custom palette is honoured. `skin` is used for
    // the frame only, which keeps the rail visually attached to the chart it
    // belongs to without borrowing a colour the rest of the page does not use.
    skin: ChartSkinColors,
    interval: String,
    onInterval: (String) -> Unit,
    modifier: Modifier = Modifier,
    onDark: Boolean = false,
    compact: Boolean = false,
) {
    val palette = Dossier.colors
    // The selected chip follows the *app theme*, not the chart skin. `skin.accent`
    // was a hard-coded orange from the steel skin, so switching the theme (or using
    // a custom palette) left one chip in a colour that matched nothing else on the
    // page. `palette.filled` is the same token every other selected control uses,
    // and `onFilled` is its guaranteed-readable ink. On the dark full-screen bar
    // the accent stays the theme's fill for consistency with the rest of the app.
    val fill = palette.filled
    val ink = palette.onFilled
    // On the dark full-screen bar the frame keeps the chart's own line colour;
    // on the card it is the page's. Either way the *selection* stays themed.
    val frame = if (onDark) skin.grid.copy(alpha = 0.55f) else palette.lineStrong
    val scroll = rememberScrollState()
    val cellWidth = if (compact) 38.dp else 42.dp
    val cellPixels = with(LocalDensity.current) { cellWidth.roundToPx() }
    LaunchedEffect(interval, scroll.maxValue, cellPixels) {
        val index = CHART_INTERVALS.indexOfFirst { it.first == interval }
        if (index >= 0) {
            val contentWidth = cellPixels * CHART_INTERVALS.size
            val viewportWidth = (contentWidth - scroll.maxValue).coerceIn(0, contentWidth)
            val start = index * cellPixels
            val end = start + cellPixels
            val target = when {
                start < scroll.value -> start
                end > scroll.value + viewportWidth -> end - viewportWidth
                else -> scroll.value
            }
            scroll.scrollTo(target.coerceIn(0, scroll.maxValue))
        }
    }
    Row(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .border(1.dp, frame, RoundedCornerShape(14.dp))
            .padding(if (compact) 2.dp else 4.dp)
            .horizontalScroll(scroll),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CHART_INTERVALS.forEach { option ->
            val active = option.first == interval
            Box(
                Modifier
                    .width(cellWidth)
                    .height(if (compact) 28.dp else 38.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (active) fill else Color.Transparent)
                    .clickable { onInterval(option.first) },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    option.second,
                    fontFamily = Dossier.fonts.jetbrainsMono,
                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                    fontSize = if (compact) 9.sp else 10.sp,
                    letterSpacing = if (compact) 0.sp else 0.4.sp,
                    maxLines = 1,
                    softWrap = false,
                    color = if (active) ink else palette.muted,
                )
            }
        }
    }
}

/** `300 candles ⌄` — the requested history, clamped by the feed itself. */
@Composable
private fun BarCountSelect(
    bars: Int,
    onBars: (Int) -> Unit,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
) {
    val palette = Dossier.colors
    var open by remember { mutableStateOf(false) }
    val count = if (bars in BAR_CHOICES) bars else BAR_CHOICES.firstOrNull { it >= bars } ?: BAR_CHOICES.first()
    Box(modifier) {
        Row(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .border(1.dp, palette.lineStrong, RoundedCornerShape(12.dp))
                .clickable { open = true }
                .padding(horizontal = if (compact) 8.dp else 14.dp, vertical = if (compact) 6.dp else 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                if (compact) "$count" else "$count candles",
                fontFamily = Dossier.fonts.jetbrainsMono,
                fontSize = if (compact) 10.sp else 12.sp,
                color = palette.bone,
                maxLines = 1,
                softWrap = false,
                modifier = Modifier.weight(1f),
            )
            Icon(
                Icons.Filled.ArrowDropDown,
                contentDescription = "Requested candle history",
                tint = palette.muted,
                modifier = Modifier.size(18.dp),
            )
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            BAR_CHOICES.forEach { choice ->
                DropdownMenuItem(
                    text = {
                        Text(
                            "$choice candles",
                            fontFamily = Dossier.fonts.jetbrainsMono,
                            fontSize = 12.sp,
                            color = if (choice == count) palette.bone else palette.muted,
                        )
                    },
                    onClick = { open = false; onBars(choice) },
                )
            }
        }
    }
}

/** The histories the terminal offers; the feed clamps anything outside them. */
private val BAR_CHOICES = listOf(300, 1000, 2000, 5000)

