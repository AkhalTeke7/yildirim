package com.pricealert.dossier.ui.markets
import com.pricealert.dossier.ui.theme.corner

import com.pricealert.dossier.ui.components.BentoIcon
import com.pricealert.dossier.ui.bento.BentoChartFullscreenReporter
import com.pricealert.dossier.ui.bento.BentoGlyph

import android.app.Activity
import android.app.Application
import android.graphics.drawable.ColorDrawable
import android.graphics.Bitmap
import android.os.Build
import android.content.Context
import android.content.ContextWrapper
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.gestures.awaitEachGesture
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
import androidx.compose.foundation.layout.displayCutout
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
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import com.pricealert.dossier.ui.i18n.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.geometry.Offset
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
import android.view.ViewGroup
import android.view.ViewTreeObserver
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
import com.pricealert.dossier.journal.JournalChartStyle
import com.pricealert.dossier.journal.JournalTimeframeImage
import com.pricealert.dossier.data.local.Candle
import com.pricealert.dossier.data.local.CandleSnapshotter
import com.pricealert.dossier.ui.journal.JournalImageRef
import com.pricealert.dossier.ui.journal.JournalTimeframeOption
import com.pricealert.dossier.ui.journal.SendToJournalSheet
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import com.pricealert.dossier.journal.JournalSendResult
import com.pricealert.dossier.backtest.DukascopyProtocol
import com.pricealert.dossier.backtest.ReplayClock
import com.pricealert.dossier.data.AppSettings
import com.pricealert.dossier.data.CandleAppearance
import com.pricealert.dossier.data.PriceQuote
import com.pricealert.dossier.data.local.ChartSnapshot
import com.pricealert.dossier.data.local.ChartPaneLayout
import com.pricealert.dossier.data.local.ChartTimeframe
import com.pricealert.dossier.data.local.DEFAULT_CHART_INTERVAL
import com.pricealert.dossier.data.local.TradingViewChartFeed
import com.pricealert.dossier.data.PairMeta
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
import com.pricealert.dossier.ui.components.SectionLabel
import com.pricealert.dossier.ui.components.SpotlightDropdownMenuItem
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
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * One-shot commands the compact Bento chart actions send into the shared Classic
 * chart card. Both front ends drive the same PriceChart, drawing rail, alert-line
 * placement, immersive window and journal sheet — no second chart implementation.
 */
enum class ChartCommand { ARM_ALERT_LINE, OPEN_TOOLS, OPEN_FULLSCREEN, OPEN_JOURNAL, OPEN_STYLE, OPEN_REPLAY }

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

    /** One-shot commands from either front end into the shared chart card. */
    private val _chartActions = Channel<ChartCommand>(Channel.BUFFERED)
    val chartActions: Flow<ChartCommand> = _chartActions.receiveAsFlow()
    fun requestChartCommand(action: ChartCommand) { _chartActions.trySend(action) }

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

    /**
     * Re-reads the candles the shared chart already shows — the card's own Refresh,
     * the dashboard's `Reload candles` button. A replay owns the tape instead, so
     * the card disables the control while one runs.
     */
    fun reloadChart() {
        if (container.chartFeed.state.value.symbol.isBlank()) return
        container.chartFeed.reload()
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
    var indicatorsOpen by remember { mutableStateOf(false) }
    var fullscreenChart by remember { mutableStateOf(false) }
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
    val replayState = rememberChartReplay(selectedMarket?.symbol ?: chart.symbol)
    val paneIndicators = mutableListOf<PaneIndicators>()
    for (index in 0 until paneLayout.count) {
        key(index) {
            val snapshot = paneSnapshot(index, chart, paneFeeds)
            paneIndicators += rememberPaneIndicators(index, rememberReplaySnapshot(snapshot, replayState, primary = index == 0))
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

    Box(Modifier.fillMaxSize().background(palette.bg)) {
    // The chart card is the screen: it runs edge to edge while the page's own
    // lines keep the gutter, so the plot is never a stamp inside a margin.
    LazyColumn(
        modifier = Modifier.fillMaxSize()
            .graphicsLayer { alpha = if (fullscreenChart) 0f else 1f }
            // An invisible page must not answer the finger: while the full-screen
            // window owns the screen, a stray drag here would scroll a list the
            // trader cannot see — and if the hide flag ever lingers, the page
            // reads as frozen instead of ghost-scrolling.
            .then(
                if (fullscreenChart) Modifier.pointerInput(Unit) {
                    awaitEachGesture {
                        do {
                            val event = awaitPointerEvent()
                            event.changes.forEach { it.consume() }
                        } while (event.changes.any { it.pressed })
                    }
                } else Modifier
            ),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Column(Modifier.padding(horizontal = 16.dp)) {
            SectionLabel(rune = "𐱅", text = "Markets")
            // The heading, the market select and the change line now live inside
            // the chart card — it is the screen. The page keeps only its section
            // label and the feed's own error line, so there is one heading and not
            // two stacked ones.
            Spacer(Modifier.height(4.dp))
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
                            .clip(Dossier.corner(4.dp))
                            .clickable(enabled = !refreshing) { viewModel.refresh() }
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        fontFamily = Dossier.fonts.jetbrainsMono,
                        fontSize = 9.5.sp,
                        color = palette.bone,
                    )
                }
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
                        replay = replayState,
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
                        onFullscreenChange = { fullscreenChart = it },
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
                        onSelectMarket = { meta ->
                            selectedPair = meta.pair
                            if (focusedPane == 0) viewModel.selectChart(meta.symbol, interval)
                            else viewModel.selectPane(focusedPane, meta.symbol, interval)
                        },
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

/**
 * The Bento Markets route hosts the phone's one real chart card.
 *
 * Classic's MarketCard *is* the chart: PriceChart with its drawing tools, an
 * armed alert line, chart appearance, replay, split panes, indicators, the
 * immersive full-screen window and SendToJournalSheet. Bento used to paint a
 * separate decorative candle figure plus a wall of tiles that did none of these.
 * Both front ends now mount this same card against the same MarketsViewModel —
 * only the surrounding chrome differs. While Bento is active, Dossier.colors and
 * DossierCard resolve to the Bento palette and tile, so the shared card is not a
 * Classic screen pasted into a coloured box.
 *
 * IndicatorsPanel is deliberately not hosted here: it fills the whole window,
 * which cannot be measured inside Bento's vertically scrolling page. Bento sends
 * that control to its own Indicators route instead.
 */
@Composable
fun BentoChartWorkspace(
    viewModel: MarketsViewModel,
    modifier: Modifier = Modifier,
    onFullscreenChange: (Boolean) -> Unit = {},
    onIndicators: (Int) -> Unit = {},
    onOpenChartStyle: () -> Unit = {},
    initialFullscreen: Boolean = false,
) {
    val markets by viewModel.state.collectAsStateCompat()
    val chart by viewModel.chartState.collectAsStateCompat()
    val settings by viewModel.settings.collectAsStateCompat()
    val paneLayout by viewModel.paneLayout.collectAsStateCompat()
    val paneFeeds by viewModel.paneFeeds.collectAsStateCompat()
    var interval by remember { mutableStateOf(DEFAULT_CHART_INTERVAL) }
    var selectedPair by remember { mutableStateOf(TRACKED_PAIRS.first().pair) }
    var focusedPane by remember { mutableStateOf(0) }
    val selectedMarket = markets.firstOrNull { it.pair == selectedPair } ?: markets.firstOrNull()
    val pinnedToolIds = remember(settings.pinnedDrawingTools) {
        settings.pinnedDrawingTools.split(',').map(String::trim).filter(String::isNotEmpty)
    }
    val isOnline = selectedMarket?.online == true

    LaunchedEffect(viewModel) { viewModel.refresh() }
    LaunchedEffect(paneLayout) { if (focusedPane >= paneLayout.count) focusedPane = 0 }
    // One chart feed for Classic, Bento and the web: follow the instrument and
    // timeframe the phone (or a remote client) actually opened.
    LaunchedEffect(chart.symbol, chart.interval) {
        if (chart.symbol.isNotBlank()) {
            TRACKED_PAIRS.firstOrNull { it.symbol == chart.symbol }?.let { selectedPair = it.pair }
            if (chart.interval.isNotBlank()) interval = chart.interval
        }
    }

    // One indicator view model per pane, exactly as Classic builds them. key()
    // keeps them stable across layout changes; without it Compose reuses the same
    // model for every cell and the hidden eyes apply to the whole grid.
    val replayState = rememberChartReplay(selectedMarket?.symbol ?: chart.symbol)
    val paneIndicators = mutableListOf<PaneIndicators>()
    for (index in 0 until paneLayout.count) {
        key(index) {
            val snapshot = paneSnapshot(index, chart, paneFeeds)
            paneIndicators += rememberPaneIndicators(index, rememberReplaySnapshot(snapshot, replayState, primary = index == 0))
        }
    }

    Box(modifier.fillMaxWidth()) {
        if (selectedMarket != null) {
            MarketCard(
                market = selectedMarket.copy(online = isOnline),
                chart = if (chart.symbol == selectedMarket.symbol && chart.interval == interval) chart
                    else chart.copy(candles = emptyList(), loading = true, failed = false),
                interval = interval,
                paneIndicators = paneIndicators,
                replay = replayState,
                settings = settings,
                onInterval = { chosen ->
                    if (focusedPane == 0) {
                        interval = chosen
                        viewModel.selectChart(selectedMarket.symbol, chosen)
                    } else {
                        viewModel.selectPane(focusedPane, selectedMarket.symbol, chosen)
                    }
                },
                onIndicators = { onIndicators(focusedPane) },
                onOpenChartStyle = onOpenChartStyle,
                onFullscreenChange = onFullscreenChange,
                actions = viewModel.chartActions,
                onCandleAppearance = viewModel::updateCandleAppearance,
                onSkin = viewModel::setChartSkin,
                onBackground = viewModel::setChartBackground,
                onDrawings = viewModel::updateDrawings,
                onUndoDrawing = viewModel::undoDrawing,
                onRedoDrawing = viewModel::redoDrawing,
                onCreate = viewModel::createChartAlert,
                onBars = viewModel::setRequestedBars,
                paneLayout = paneLayout,
                paneFeeds = paneFeeds,
                focusedPane = focusedPane,
                onFocusPane = { focusedPane = it },
                onChooseLayout = { layout -> viewModel.setPaneLayout(layout); focusedPane = 0 },
                pinnedTools = pinnedToolIds,
                onTogglePin = viewModel::togglePinnedTool,
                initialFullscreen = initialFullscreen,
                onSelectMarket = { meta ->
                    selectedPair = meta.pair
                    if (focusedPane == 0) viewModel.selectChart(meta.symbol, interval)
                    else viewModel.selectPane(focusedPane, meta.symbol, interval)
                },
                bentoFrame = true,
            )
        } else {
            Box(
                Modifier.fillMaxWidth().height((LocalConfiguration.current.screenHeightDp.dp * .55f).coerceIn(240.dp, 520.dp)).clip(Dossier.corner(28.dp))
                    .background(Dossier.bento.surface).border(1.dp, Dossier.bento.hairline, Dossier.corner(28.dp)),
                contentAlignment = Alignment.Center,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    BentoGlyph("activity", size = 28.dp, tint = Dossier.bento.action)
                    Text("Connecting to the market feed", color = Dossier.bento.ink,
                        fontFamily = Dossier.fonts.spaceGrotesk, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                    Text("The chart will appear as soon as an instrument is ready.", color = Dossier.bento.inkDim,
                        fontFamily = Dossier.fonts.inter, fontSize = 12.sp)
                }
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
    val bentoMode = Dossier.bentoMode
    val b = if (bentoMode) Dossier.bento else null
    val shape = if (bentoMode && !expanded) Dossier.corner(999.dp) else Dossier.corner(if (bentoMode) 18.dp else 8.dp)
    Column(modifier.widthIn(max = 260.dp).clip(shape)
        .background(b?.surface?.copy(alpha = 0.96f) ?: palette.panel.copy(alpha = 0.96f))
        .border(1.dp, b?.hairline ?: palette.line, shape)) {
        Row(Modifier.semantics { contentDescription = if (expanded) "Collapse indicators" else "Expand indicators" }
            .clickable { onExpanded(!expanded) }.padding(horizontal = 11.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically) {
            ChartBarMark("indicators", size = 15.dp, tint = b?.inkSoft ?: palette.muted)
            Text("Indicators · ", Modifier.padding(start = 6.dp), fontSize = 11.sp, color = b?.ink ?: palette.bone)
            Text("${indicators.size}", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = b?.accent ?: palette.accent)
            Text("  ${if (expanded) "⌃" else "⌄"}", fontSize = 11.sp, color = b?.inkDim ?: palette.muted)
        }
        if (expanded) Column(Modifier.widthIn(max = 260.dp).heightIn(max = 160.dp).verticalScroll(rememberScrollState())) {
            indicators.forEach { item ->
                val visible = item.id !in hidden
                Row(Modifier.widthIn(min = 180.dp, max = 260.dp).padding(start = 9.dp, end = 3.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Text(item.title.ifBlank { "Indicator" }, Modifier.weight(1f), maxLines = 1,
                        overflow = TextOverflow.Ellipsis, fontSize = 11.sp,
                        color = if (visible) palette.bone else palette.muted)
                    Box(Modifier.size(36.dp).clip(Dossier.corner(5.dp))
                        .clickable { onVisibility(item.id) }, contentAlignment = Alignment.Center) {
                        Icon(if (visible) Icons.Filled.Visibility else Icons.Filled.VisibilityOff,
                            contentDescription = "${if (visible) "Hide" else "Show"} ${item.title}",
                            tint = if (visible) palette.bone else palette.muted, modifier = Modifier.size(17.dp))
                    }
                    if (item.id in tables) Box(Modifier.size(36.dp).clip(Dossier.corner(5.dp))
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
    // A pane's display preference is independent of symbol/timeframe and must
    // survive navigation, rotation and removal/recreation by a smaller layout.
    val context = LocalContext.current.applicationContext
    val listPreferences = remember(context) { context.getSharedPreferences("chart_indicator_list", Context.MODE_PRIVATE) }
    val listKey = "pane_$index"
    var listExpanded by remember(listPreferences, index) { mutableStateOf(listPreferences.getBoolean(listKey, false)) }
    var expandedTables by remember(index) { mutableStateOf<Set<String>>(emptySet()) }
    val symbol = snapshot.symbol
    val interval = snapshot.interval
    LaunchedEffect(vm, symbol, interval, snapshot.candles) {
        if (symbol.isNotBlank() && interval.isNotBlank()) {
            vm.bindChart(symbol, interval, index)
            vm.setCandles(snapshot.candles, if (snapshot.status == "Replay") "replay" else "live")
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
        hidden = hidden,
        tableIds = tableIds,
        expandedTables = expandedTables,
        listExpanded = listExpanded,
        onListExpanded = { expanded ->
            listExpanded = expanded
            listPreferences.edit().putBoolean(listKey, expanded).apply()
        },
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
private fun CardSurfaceShell(
    bentoFrame: Boolean,
    topControls: @Composable ColumnScope.() -> Unit,
    plotControls: @Composable ColumnScope.() -> Unit,
) {
    if (bentoFrame) {
        val b = Dossier.bento
        Column(Modifier.fillMaxWidth()) {
            // The card runs edge to edge on a phone, so the rows above the plot
            // keep their own gutter while the plot reaches the card's corners.
            Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp)) { topControls() }
            Spacer(Modifier.height(10.dp))
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(Dossier.corner(28.dp))
                    .background(b.surface)
                    .border(1.dp, b.hairline, Dossier.corner(28.dp))
                    .padding(horizontal = 12.dp, vertical = 12.dp),
                content = plotControls,
            )
        }
    } else {
        DossierCard(modifier = Modifier.fillMaxWidth()) {
            // DossierCard's content is receiverless; supply the ColumnScope
            // required by both slots just as the Bento branch does.
            Column(Modifier.fillMaxWidth()) {
                topControls()
                Spacer(Modifier.height(8.dp))
                plotControls()
            }
        }
    }
}

@Composable
private fun MarketCard(
    market: MarketUi,
    chart: ChartSnapshot,
    interval: String,
    paneIndicators: List<PaneIndicators>,
    replay: ChartReplayState?,
    settings: AppSettings,
    onInterval: (String) -> Unit,
    onIndicators: () -> Unit,
    /** Bento opens the chart style page; Classic keeps its dialog. */
    onOpenChartStyle: () -> Unit = {},
    onFullscreenChange: (Boolean) -> Unit,
    /** One-shot commands from Bento's compact quick-action row. */
    actions: Flow<ChartCommand> = emptyFlow(),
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
    /** The page owns the instrument: choosing one switches the chart or the pane. */
    onSelectMarket: (PairMeta) -> Unit = {},
    /** Bento renders the hero + Alert line / Backtest buttons right above; skip duplicating them. */
    bentoFrame: Boolean = false,
    /** The Bento fullscreen route opens this same full-window chart immediately. */
    initialFullscreen: Boolean = false,
    /** Bento's card carries the dashboard's feed pill and its Reload candles control. */
) {
    // Single-chart views (the card and the full-screen dialog) read pane 0.
    // Split view hands the whole list to the grid, so every cell paints its own
    // overlays and its own collapsible indicator list.
    val primaryUi = paneIndicators.firstOrNull()?.ui
    val focusedUi = paneIndicators.getOrNull(focusedPane)?.ui
    val indicators = primaryUi?.layers.orEmpty()
    // The count on the chip is the number of indicators *on the chart*, which is
    // what the reference frame's `Indicators · 2` says. Attached-but-hidden ones
    // are not on the chart, so they are not counted here.
    val indicatorCount = focusedUi?.active?.size ?: primaryUi?.active?.size ?: 0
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
    // One Bento-aware skin for every nested chart control, legend and drawing
    // fallback in this card; Classic still gets its steel / night / custom pair.
    val chartSkin = rememberChartSkin(settings.chartSkin, settings.chartBackground)
    val bentoMode = Dossier.bentoMode
    val bentoColors = Dossier.bento
    // Keep renderer-only captures (for example, the optional extra timeframes)
    // on the same theme and candle colors as the visible Compose chart — the same
    // rule, so a capture can never show a pair the screen is not painting.
    val journalCandleAppearance = resolvedCandleAppearance(settings.candleAppearance)
    val journalChartStyle = remember(
        chartSkin, journalCandleAppearance, bentoMode, bentoColors,
    ) {
        JournalChartStyle(
            background = chartSkin.background.toArgb(),
            grid = chartSkin.grid.toArgb(),
            axis = chartSkin.axisText.toArgb(),
            title = chartSkin.legendTitle.toArgb(),
            subtitle = chartSkin.legendLabel.toArgb(),
            bull = journalCandleAppearance.bodyUp.toInt(),
            bear = journalCandleAppearance.bodyDown.toInt(),
            wickBull = journalCandleAppearance.wickUp.toInt(),
            wickBear = journalCandleAppearance.wickDown.toInt(),
            borderBull = journalCandleAppearance.borderUp.toInt(),
            borderBear = journalCandleAppearance.borderDown.toInt(),
            position = chartSkin.axisText.toArgb(),
            reward = if (bentoMode) bentoColors.action.toArgb() else 0xFF22A86D.toInt(),
            risk = if (bentoMode) bentoColors.rose.toArgb() else 0xFFE34F57.toInt(),
            showBody = journalCandleAppearance.showBody,
            showBorder = journalCandleAppearance.showBorder,
            showWick = journalCandleAppearance.showWick,
        )
    }
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val landscape = configuration.screenWidthDp > configuration.screenHeightDp
    // A wall of panes needs more room than one chart, or each cell is a stamp — and the
    // chart itself scales with the window, so both the single chart and the wall of
    // panes stop being a fixed number that looks wrong on the next phone.
    val chartHeight =
        chartHeightDp(configuration.screenWidthDp, configuration.screenHeightDp, paneLayout.count).dp

    val marketMeta = remember(market.symbol) { TRACKED_PAIRS.first { it.symbol == market.symbol } }
    var drawOpen by remember(market.symbol) { mutableStateOf(false) }
    var alertEditorOpen by remember(market.symbol) { mutableStateOf(false) }
    var targetText by remember(market.symbol) { mutableStateOf("") }
    var tool by remember(market.symbol) { mutableStateOf(DrawingTool.NONE) }
    val toggleAlertLine: () -> Unit = {
        tool = DrawingTool.NONE
        onFocusPane(0)
        if (drawOpen) {
            drawOpen = false
            targetText = ""
        } else {
            drawOpen = true
            targetText = chart.candles.lastOrNull()?.close?.let {
                String.format(Locale.US, "%.${marketMeta.fixed}f", it)
            }.orEmpty()
        }
    }
    var colorSheet by remember(market.symbol) { mutableStateOf(false) }
    var fullscreen by remember(market.symbol, initialFullscreen) { mutableStateOf(initialFullscreen) }
    // The page behind hides while this window owns the screen. The remember key
    // above is keyed on the instrument, so a switch recreates the flag *without*
    // running `setFullscreen` — and the page used to stay invisible afterwards,
    // a blank chart page with no Backtest or Alert line buttons until the trader
    // left it. Resync the parent from the value itself, every time it moves.
    LaunchedEffect(fullscreen) { onFullscreenChange(fullscreen) }
    fun setFullscreen(open: Boolean) {
        fullscreen = open
        onFullscreenChange(open)
    }
    // Every "chart style" entry point shares one behaviour: Bento exits full
    // screen and opens the chart style page (the old colour dialog is gone from
    // Bento), Classic keeps the dialog.
    val openStyle: () -> Unit = {
        if (bentoFrame) {
            setFullscreen(false)
            onOpenChartStyle()
        } else {
            colorSheet = true
        }
    }
    var layoutMenuOpen by remember { mutableStateOf(false) }
    // The pencil's two states: the rail is open, and it does not close itself when
    // a tool is picked — that is how the reference frame behaves, and it means the
    // next tool is one tap away rather than two.
    var toolsOpen by remember(market.symbol) { mutableStateOf(false) }
    // A replay borrows *this* chart: no second chart, no second window.
    var replayPrompt by remember(market.symbol) { mutableStateOf(false) }
    // Send to journal: the file write runs on the card's scope, and the flag keeps
    // a second tap from filing the same chart twice while the first is encoding.
    val journalScope = rememberCoroutineScope()
    val journalChartCapture = remember(market.symbol) { ChartSnapshotCaptureController() }
    val fullscreenJournalChartCapture = remember(market.symbol) { ChartSnapshotCaptureController() }
    var journalChartSnapshot by remember(market.symbol) { mutableStateOf<Bitmap?>(null) }
    var journalOpening by remember(market.symbol) { mutableStateOf(false) }
    var journalCaptureMode by remember(market.symbol) { mutableStateOf(false) }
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
        // While a replay owns the card, pane 0's rail drives the REPLAY's own
        // timeframe — in split view too. It used to fall through to the live
        // chart API whenever the layout had more than one pane: pressing a
        // timeframe pulled from the real chart, and several replay timeframes
        // could never be viewed at once (the extra panes re-aggregate the
        // replay tape at their own interval; pane 0 is the replay's selector).
        if (replaying && replay != null && focusedPane == 0) {
            replay.setTimeframeFromInterval(journalScope, chosen)
        } else onInterval(chosen)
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
    // The automatic timeframe captures offered by the send sheet: every chart
    // timeframe but the one on screen. A backtest only offers the bars M1
    // history can honestly aggregate.
    val timeframeOptions = remember(replaying, railInterval) {
        if (replaying) {
            // Filter against the replay's numeric timeframe — the rail's legacy
            // wire value does not always round-trip through ChartTimeframe.
            val currentMinutes = replay?.timeframe ?: 1
            ReplayClock.SUPPORTED_MINUTES.sorted()
                .filter { it != currentMinutes }
                .map { minutes ->
                    ReplayClock.timeframeForMinutes(minutes)
                        .let { JournalTimeframeOption(it.value, it.label) }
                }
        } else {
            ChartTimeframe.entries
                .map { it.value }
                .filter { it != railInterval }
                .map { JournalTimeframeOption(it, ChartTimeframe.label(it)) }
        }
    }
    val saveJournalEntry: (String, List<String>, List<String>, String, List<JournalTimeframeOption>) -> Unit = { note, strategies, extraUris, journal, selectedTimeframes ->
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
                // The pictures for the asked-for timeframes: the replay's own
                // aggregated bars during a backtest (never the live tape), else
                // a one-shot feed for the timeframe — the tools ride along.
                val tfCaptures = withContext(Dispatchers.IO) {
                    selectedTimeframes.mapNotNull { option ->
                        val timeframe = ChartTimeframe.of(option.interval) ?: return@mapNotNull null
                        var candles = if (replaying && replay != null) {
                            replay.candlesAt(ReplayClock.minutesForInterval(option.interval))
                        } else {
                            CandleSnapshotter.recent(context, market.symbol, timeframe)
                        }
                        // A feed that was only just opened can come back with the
                        // series still filling in, and one missing picture became
                        // the "N could not be rendered" toast. One retry reads the
                        // feed the first call already opened.
                        if (!replaying && candles.count { it.close.isFinite() && it.close > 0.0 } < 2) {
                            candles = CandleSnapshotter.recent(context, market.symbol, timeframe)
                        }
                        if (candles.count { it.close.isFinite() && it.close > 0.0 } < 2) return@mapNotNull null
                        JournalTimeframeImage(
                            label = option.label + if (replaying) " REPLAY" else "",
                            candles = candles,
                        )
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
                            chartSnapshot = journalChartSnapshot,
                            chartStyle = journalChartStyle,
                            note = note,
                            strategies = strategies,
                            extraImages = extras,
                            timeframeMinutes = if (replaying) replay?.timeframe ?: 0
                            else ReplayClock.minutesForInterval(railInterval),
                            journal = journal,
                            extraTimeframes = tfCaptures,
                        ),
                    )
                }.getOrElse { JournalSendResult.Failed(it.message ?: "Could not save the entry") }
                journalBusy = false
                journalSheetOpen = false
                journalChartSnapshot = null
                Toast.makeText(
                    context,
                    when (result) {
                        is JournalSendResult.Saved -> {
                            val shortfall = selectedTimeframes.size - result.extraTimeframes
                            buildString {
                                append("Saved to journal · ${result.session} · ${result.time}")
                                if (result.extraTimeframes > 0) {
                                    append(" · +${result.extraTimeframes} timeframe${if (result.extraTimeframes > 1) "s" else ""}")
                                }
                                if (shortfall > 0) append(" · $shortfall could not be rendered")
                            }
                        }
                        is JournalSendResult.Failed -> "Could not save: ${result.message}"
                    },
                    Toast.LENGTH_LONG,
                ).show()
            }
        }
    }
    val openJournalSheet: () -> Unit = {
        if (!journalOpening && !journalBusy && !journalSheetOpen) {
            journalOpening = true
            journalScope.launch {
                val controller = if (fullscreen) fullscreenJournalChartCapture else journalChartCapture
                journalCaptureMode = true
                // Let the chart repaint without the selected position's price
                // chips, then copy those actual window pixels before the sheet
                // covers the chart.
                androidx.compose.runtime.withFrameNanos { }
                androidx.compose.runtime.withFrameNanos { }
                journalChartSnapshot = try {
                    withTimeoutOrNull(1_200L) { controller.capture() }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    null
                }
                journalCaptureMode = false
                journalOpening = false
                journalSheetOpen = true
            }
        }
    }

    // Bento's compact quick-action row drives the very same chart states as the
    // Classic controls. A buffered channel keeps early taps until the card mounts
    // without dropping commands while candles or the chart are loading.
    val commandChart by rememberUpdatedState(chart)
    LaunchedEffect(actions, market.symbol) {
        actions.collect { action ->
            when (action) {
                ChartCommand.ARM_ALERT_LINE -> {
                    tool = DrawingTool.NONE
                    onFocusPane(0)
                    drawOpen = true
                    targetText = commandChart.candles.lastOrNull()?.close?.let {
                        String.format(Locale.US, "%.${marketMeta.fixed}f", it)
                    }.orEmpty()
                }
                ChartCommand.OPEN_TOOLS -> toolsOpen = true
                ChartCommand.OPEN_FULLSCREEN -> setFullscreen(true)
                ChartCommand.OPEN_JOURNAL -> openJournalSheet()
                ChartCommand.OPEN_STYLE -> openStyle()
                ChartCommand.OPEN_REPLAY -> replayPrompt = true
            }
        }
    }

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
            timeframeOptions = timeframeOptions,
            chartSnapshot = journalChartSnapshot,
            chartStyle = journalChartStyle,
            onDismiss = {
                if (!journalBusy) {
                    journalSheetOpen = false
                    journalChartSnapshot = null
                }
            },
            onSend = { note, strategies, extraUris, journal, tfs -> saveJournalEntry(note, strategies, extraUris, journal, tfs) },
        )
    }


    var drawingMenuOpen by remember(drawingKey) { mutableStateOf(false) }
    var selectedDrawingId by remember(drawingKey) { mutableStateOf<String?>(null) }
    var selectedDrawingIds by remember(drawingKey) { mutableStateOf<Set<String>>(emptySet()) }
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
        if (id == null || id != selectedDrawingId) drawingMenuOpen = false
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
    val updateWidth: (ChartDrawing, String?) -> Unit = { selected, choice ->
        val widths = listOf(1f, 1.6f, 2f, 2.4f, 3.2f, 4f, 6f)
        val next = choice?.removeSuffix("px")?.toFloatOrNull()
            ?: widths[(widths.indexOf(selected.width ?: 2f).coerceAtLeast(0) + 1) % widths.size]
        onDrawings(drawingKey) { current -> current.map { if (it.id == selected.id) it.copy(width = next) else it } }
    }
    val updateOpacity: (ChartDrawing, String?) -> Unit = { selected, choice ->
        val values = listOf(0f, 0.15f, 0.3f, 0.5f, 0.75f, 1f)
        val current = selected.fillOpacity ?: if (selected.tool == DrawingTool.RECT) 0.1f else 0f
        val next = choice?.removeSuffix("%")?.toFloatOrNull()?.div(100f)
            ?: values.firstOrNull { it > current + 0.001f } ?: 0f
        onDrawings(drawingKey) { currentDrawings -> currentDrawings.map { if (it.id == selected.id) it.copy(fillOpacity = next) else it } }
    }
    val updateDash: (ChartDrawing, String?) -> Unit = { selected, choice ->
        val dash = when (choice?.uppercase()) {
            "SOLID" -> emptyList()
            "DASHED" -> listOf(5f, 3f)
            "DOTTED" -> listOf(2f, 2f)
            else -> nextDash(selected.dash)
        }
        onDrawings(drawingKey) { current -> current.map { if (it.id == selected.id) it.copy(dash = dash) else it } }
    }
    val updateMidLine: (ChartDrawing, String?) -> Unit = { selected, choice ->
        val midLine = when (choice?.uppercase()) {
            "OFF" -> null
            "SOLID" -> "solid"
            "DASHED" -> "dash"
            "DOTTED" -> "dot"
            else -> nextMidLine(selected.midLine)
        }
        onDrawings(drawingKey) { current ->
            current.map { if (it.id == selected.id && it.tool == DrawingTool.RECT) it.copy(midLine = midLine) else it }
        }
    }
    val updateNotePosition: (ChartDrawing, String?) -> Unit = { selected, choice ->
        val value = choice?.trim()?.lowercase()?.replace(' ', '-')
            ?.takeIf { it in NOTE_POSITION_VALUES } ?: ChartDrawings.notePosition(selected.notePosition)
        onDrawings(drawingKey) { current -> current.map { if (it.id == selected.id) it.copy(notePosition = value) else it } }
    }
    val updateChannelWidth: (ChartDrawing, String?) -> Unit = { selected, choice ->
        val channelWidth = choice?.removePrefix("CH ")?.removeSuffix("%")?.toFloatOrNull()?.let { percent ->
            val span = abs(selected.p2 - selected.p1).takeIf { it > 0.0 }
                ?: (abs(selected.p1) * 0.002).takeIf { it > 0.0 } ?: 1.0
            (span * percent / 100f).toFloat()
        } ?: nextChannelWidth(selected)
        onDrawings(drawingKey) { current ->
            current.map { if (it.id == selected.id && it.tool == DrawingTool.CHANNEL) it.copy(channelWidth = channelWidth) else it }
        }
    }
    val addDrawing: (ChartDrawing) -> Unit = { added ->
        drawingMenuOpen = false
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
    val groupWidth: (String?) -> Unit = { choice ->
        val ids = selectedDrawingIds
        val widths = listOf(1f, 1.6f, 2f, 2.4f, 3.2f, 4f, 6f)
        val width = selectedDrawings.firstOrNull()?.width ?: 2f
        val next = choice?.removeSuffix("px")?.toFloatOrNull()
            ?: widths[(widths.indexOf(width).coerceAtLeast(0) + 1) % widths.size]
        onDrawings(drawingKey) { current -> current.map { if (it.id in ids) it.copy(width = next) else it } }
    }
    val groupOpacity: (String?) -> Unit = { choice ->
        val ids = selectedDrawingIds
        val fillTools = setOf(DrawingTool.RECT, DrawingTool.ELLIPSE, DrawingTool.CHANNEL)
        val first = selectedDrawings.firstOrNull { it.tool in fillTools }
        if (first != null) {
            val values = listOf(0f, 0.15f, 0.3f, 0.5f, 0.75f, 1f)
            val opacity = first.fillOpacity ?: if (first.tool == DrawingTool.RECT) 0.1f else 0f
            val next = choice?.removeSuffix("%")?.toFloatOrNull()?.div(100f)
                ?: values.firstOrNull { it > opacity + 0.001f } ?: 0f
            onDrawings(drawingKey) { current -> current.map { if (it.id in ids && it.tool in fillTools) it.copy(fillOpacity = next) else it } }
        }
    }

    val groupDash: (String?) -> Unit = { choice ->
        val ids = selectedDrawingIds
        val dash = when (choice?.uppercase()) {
            "SOLID" -> emptyList()
            "DASHED" -> listOf(5f, 3f)
            "DOTTED" -> listOf(2f, 2f)
            else -> selectedDrawings.firstOrNull()?.dash?.let(::nextDash) ?: emptyList()
        }
        onDrawings(drawingKey) { current -> current.map { if (it.id in ids) it.copy(dash = dash) else it } }
    }
    val groupChannelWidth: (String?) -> Unit = { choice ->
        val ids = selectedDrawingIds
        val sample = selectedDrawings.firstOrNull { it.tool == DrawingTool.CHANNEL }
        val channelWidth = choice?.removePrefix("CH ")?.removeSuffix("%")?.toFloatOrNull()?.let { percent ->
            val source = sample ?: return@let null
            val span = abs(source.p2 - source.p1).takeIf { it > 0.0 }
                ?: (abs(source.p1) * 0.002).takeIf { it > 0.0 } ?: 1.0
            (span * percent / 100f).toFloat()
        } ?: sample?.let(::nextChannelWidth)
        onDrawings(drawingKey) { current ->
            current.map { if (it.id in ids && it.tool == DrawingTool.CHANNEL) it.copy(channelWidth = channelWidth) else it }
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

    // Rotating the phone is a request for the chart, whole screen. The activity
    // keeps its state across the rotation (configChanges), so opening the dialog
    // here costs nothing and the chart keeps its pan, zoom and drawings.
    //
    // Keyed on the *edge* of the rotation, not on the value: `if (landscape)` also
    // ran after the dialog had been dismissed, so turning the phone while the card
    // was on screen reopened the window the trader had just closed.
    var wasLandscape by remember { mutableStateOf(landscape) }
    LaunchedEffect(landscape) {
        val turned = landscape != wasLandscape
        wasLandscape = landscape
        if (turned && landscape) setFullscreen(true)
    }
    // The full-window chart has its own window and hides *its* own bars, so this
    // page-level effect is disabled outright: two windows both answering a
    // configuration change is the second half of the strobing the trader reported.
    // It stays in the tree (rather than inside an `if`) because the page also has to
    // put the bars back when it leaves, and an effect that never ran cannot restore.
    ImmersiveSystemBars(false)

    val effectiveChartHeight = if (bentoFrame && paneLayout.count == 1) chartHeight.value.coerceAtLeast(380f).dp else chartHeight

    // The card names its feed at the end of the timeframe row, the line that
    // already carries the instrument's candle width: a state lamp, no reload
    // button — the chart page keeps none, in either skin or window. Classic
    // keeps ChartCardHeader's online row instead, so it passes no trailing
    // control.
    val feedControls: (@Composable () -> Unit)? = if (bentoFrame) {
        { ChartFeedControls(chart, replaying) }
    } else {
        null
    }

    // ── The card: mode 1 of three ─────────────────────────────────────────────
    CardSurfaceShell(
        bentoFrame = bentoFrame,
        topControls = {
            if (!bentoFrame) {
                ChartCardHeader(online = market.online)

                Spacer(Modifier.height(12.dp))
                ChartMarketSelect(
                    pair = market.pair,
                    onPick = onSelectMarket,
                )

                Spacer(Modifier.height(10.dp))
                ChartSegmentedPair(
                    alertArmed = drawOpen,
                    replaying = replaying,
                    onAlert = toggleAlertLine,
                    onReplay = { if (replaying) replay?.exit() else replayPrompt = true },
                    enabled = replay != null,
                    modifier = Modifier.fillMaxWidth(),
                )

                Spacer(Modifier.height(8.dp))
            }
            ChartTimeframeRow(
                interval = railInterval,
                onInterval = onTimeframe,
                trailing = feedControls,
            )
        },
        plotControls = {
            // The command strip: history + appearance on the left, undo/redo + pencil on the right.
            val b = if (bentoFrame) Dossier.bento else null
            Row(
                Modifier.then(
                    if (b == null) {
                        Modifier
                            .fillMaxWidth()
                            .clip(Dossier.corner(10.dp))
                            .background(palette.bone.copy(alpha = 0.045f))
                            .border(1.dp, palette.line, Dossier.corner(10.dp))
                            .padding(horizontal = 6.dp, vertical = 3.dp)
                    } else {
                        Modifier.fillMaxWidth()
                    }
                ),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ChartBarsSelect(
                    bars = chart.requestedBars,
                    onBars = onBars,
                    bordered = bentoFrame,
                )
                Spacer(Modifier.width(if (b != null) 6.dp else 2.dp))
                if (b != null) {
                    Box(
                        Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(b.surface2)
                            .border(1.dp, b.hairline, CircleShape)
                            .clickable { openStyle() },
                        contentAlignment = Alignment.Center,
                    ) {
                        ChartBarMark("sliders", size = 16.dp, tint = b.inkSoft)
                    }
                } else {
                    ChartIconButton(
                        icon = "sliders",
                        contentDescription = "Chart appearance",
                        onClick = { openStyle() },
                    )
                }
                Spacer(Modifier.weight(1f))
                Row(
                    Modifier.then(
                        if (b != null) {
                            Modifier
                                .clip(Dossier.corner(999.dp))
                                .background(b.surface2)
                                .border(1.dp, b.hairline, Dossier.corner(999.dp))
                                .padding(horizontal = 4.dp, vertical = 3.dp)
                        } else Modifier
                    ),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(if (b != null) 2.dp else 0.dp),
                ) {
                    ChartIconButton(
                        icon = "undo",
                        contentDescription = "Undo drawing",
                        onClick = { onUndoDrawing(drawingKey) },
                        size = if (b != null) 30.dp else 32.dp,
                    )
                    ChartIconButton(
                        icon = "redo",
                        contentDescription = "Redo drawing",
                        onClick = { onRedoDrawing(drawingKey) },
                        size = if (b != null) 30.dp else 32.dp,
                    )
                    if (b != null) {
                        Box(
                            Modifier
                                .size(30.dp)
                                .clip(CircleShape)
                                .background(if (toolsOpen || tool != DrawingTool.NONE) b.violet else b.accent)
                                .clickable { toolsOpen = !toolsOpen },
                            contentAlignment = Alignment.Center,
                        ) {
                            ChartBarMark(
                                "pencil",
                                size = 15.dp,
                                tint = if (toolsOpen || tool != DrawingTool.NONE) b.onViolet else b.onAccent,
                            )
                        }
                    } else {
                        // The pencil is the way into the tool rail — its pressed state is the
                        // rail's own visibility, so the two can never disagree.
                        ChartIconButton(
                            icon = "pencil",
                            contentDescription = if (toolsOpen) "Close the drawing tools" else "Drawing tools",
                            onClick = { toolsOpen = !toolsOpen },
                            active = toolsOpen || tool != DrawingTool.NONE,
                        )
                    }
                }
            }

            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                ChartIndicatorsChip(
                    count = indicatorCount,
                    onClick = onIndicators,
                    expanded = indicatorListExpanded,
                )
                Spacer(Modifier.weight(1f))
                Row(
                    Modifier.then(
                        if (b != null) {
                            Modifier
                                .clip(Dossier.corner(999.dp))
                                .background(b.surface2)
                                .border(1.dp, b.hairline, Dossier.corner(999.dp))
                                .padding(horizontal = 4.dp, vertical = 2.dp)
                        } else Modifier
                    ),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                Box {
                    ChartIconButton(
                        icon = "columns",
                        contentDescription = "Chart layout · ${paneLayout.label}",
                        onClick = { layoutMenuOpen = !layoutMenuOpen },
                        active = paneLayout.count > 1,
                    )
                    DropdownMenu(expanded = layoutMenuOpen, onDismissRequest = { layoutMenuOpen = false }) {
                        val spotlight = remember { mutableStateOf(-1) }
                        ChartPaneLayout.all.forEachIndexed { index, option ->
                            SpotlightDropdownMenuItem(
                                index = index,
                                spotlight = spotlight,
                                text = {
                                    Text(
                                        "${option.label} · ${option.count}",
                                        fontFamily = Dossier.fonts.inter,
                                        fontSize = 13.sp,
                                        color = if (option == paneLayout) palette.accent else palette.bone,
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
                ChartIconButton(
                    icon = "image",
                    contentDescription = "Save a picture of this chart",
                    onClick = { openJournalSheet() },
                )
                ChartIconButton(
                    icon = "expand",
                    contentDescription = "Open the chart full screen",
                    onClick = { setFullscreen(true) },
                )
            }
        }

        Spacer(Modifier.height(8.dp))
        val legendBar = (if (replaying) replayCandles else chart.candles).lastOrNull()
        ChartLegendLine(
            symbol = if (replaying) "DUKASCOPY:" + (replay?.symbol ?: market.symbol) else market.symbol,
            timeframeLabel = if (replaying) "${replay?.timeframeLabel ?: "M1"} REPLAY" else intervalLabel(railInterval),
            high = legendBar?.high,
            low = legendBar?.low,
            // The provider's own decimal convention while replaying: a picked
            // instrument (silver, an index, a crypto pair) has nothing to do with the
            // live market's precision.
            precision = if (replaying) replay?.digits ?: marketMeta.fixed else marketMeta.fixed,
        )

        Spacer(Modifier.height(2.dp))
        var chartSize by remember { mutableStateOf(IntSize.Zero) }
        ChartSnapshotCaptureArea(
            controller = journalChartCapture,
            modifier = Modifier.fillMaxWidth().height(effectiveChartHeight).onSizeChanged { chartSize = it },
        ) {
            if (paneLayout.count > 1) {
                // Split view is a viewing mode: pane 0 keeps the drawing tools and the
                // alert line, and the extra panes show candles. Every pane still
                // carries its own indicator overlays and its own quick list —
                // the eyes and the table controls act on that chart only.
                SplitChartGrid(
                    layout = paneLayout,
                    // Split view is several timeframes of one instrument, so while a
                    // replay owns the card *every* cell shows that replay's moment.
                    // Pane 0 used to keep the live snapshot here while the legend
                    // above it said DUKASCOPY — the plot and its own title disagreed.
                    // The symbol is deliberately left alone: a pane's drawings are
                    // keyed `symbol|interval`, so relabelling the cell DUKASCOPY
                    // would hide every drawing the trader made on that chart.
                    primary = if (replaying) chart.copy(
                        candles = replayCandles,
                        status = "Replay",
                        loading = false,
                        failed = false,
                    ) else chart,
                    extra = paneFeeds,
                    replay = replay?.takeIf { replaying },
                    replayLabel = if (replaying) timeframeLabel else null,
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
                    suppressPositionPriceLabels = journalCaptureMode,
                    alertLine = if (drawOpen) targetText.toDoubleOrNull() else null,
                    onPlaceAlert = if (drawOpen) ({ price -> targetText = String.format(Locale.US, "%.${marketMeta.fixed}f", price) }) else null,
                )
            } else {
                PriceChart(
                    candles = if (replaying) replayCandles else chart.candles,
                    precision = marketMeta.fixed,
                    modifier = Modifier.fillMaxWidth().height(effectiveChartHeight),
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
                    onSelectDrawing = selectDrawing,
                    onDrawingMenuRequested = { drawingMenuOpen = true },
                    onToggleSelection = toggleSelection,
                    onUpdateDrawing = updateDrawing,
                    onUpdateDrawingGroup = updateDrawingGroup,
                    symbol = if (replaying) "DUKASCOPY:" + replay.symbol else market.symbol,
                    timeframeLabel = if (replaying) "${replay?.timeframeLabel ?: "M1"} REPLAY" else intervalLabel(railInterval),
                    // Replay bars are closed history; `0L` disables the live countdown
                    // while `PriceChart` derives the bar duration from `timeframeLabel`.
                    intervalMs = if (replaying) 0L else intervalMillis(railInterval),
                    skinId = settings.chartSkin,
                    backgroundColor = settings.chartBackground,
                    // A replay reveals bars without the live feed's close transition;
                    // ease each new tail in instead of letting it flash.
                    barReveal = replaying,
                    legendStartOffset = if (toolsOpen) 56.dp else 0.dp,
                    suppressPositionPriceLabels = journalCaptureMode,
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

                // The tool rail that the pencil opens floats over the plot's left
                // edge, in the card exactly as in the full window.
                if (toolsOpen) {
                    ChartToolRail(
                        tool = tool,
                        onTool = { picked ->
                            tool = picked
                            if (picked != DrawingTool.NONE && drawOpen) {
                                drawOpen = false
                                targetText = ""
                            }
                        },
                        onUndo = { onUndoDrawing(drawingKey) },
                        onRedo = { onRedoDrawing(drawingKey) },
                        onClear = { onDrawings(drawingKey) { current -> clearUnlockedDrawingUnits(current) } },
                        onClose = { toolsOpen = false },
                        currentColor = selectedDrawing?.color?.let { runCatching { Color(android.graphics.Color.parseColor(it)) }.getOrNull() },
                        onColor = { selectedDrawing?.let { drawingColorId = it.id } },
                        currentWidth = selectedDrawing?.width,
                        onWidth = { if (selectedDrawing != null) drawingMenuOpen = true },
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(start = 6.dp, top = 6.dp),
                    )
                }
                // Below the top-left OHLC legend, shifting clear of the left tool rail when open.
                QuickIndicatorList(quickIndicators, hiddenIndicatorIds, tableIndicatorIds, expandedIndicatorTables,
                    indicatorListExpanded, onIndicatorListExpanded, onQuickIndicator, onQuickTable,
                    Modifier.align(Alignment.TopStart).padding(start = if (toolsOpen) 62.dp else 10.dp, top = 26.dp))
                if (drawingMenuOpen && selectedDrawings.size > 1 && tool == DrawingTool.NONE) {
                    MultipleDrawingToolbar(selectedDrawings, chartSize, precision = marketMeta.fixed, onClose = { drawingMenuOpen = false }, onGroup = groupSelected, onUngroup = ungroupSelected,
                        onDuplicate = duplicateSelection, onDelete = deleteSelection, onColor = groupColor, onFill = groupFill,
                        onWidth = groupWidth, onOpacity = groupOpacity,
                        onDash = groupDash, onChannelWidth = groupChannelWidth)
                } else if (drawingMenuOpen && selectedDrawing != null && tool == DrawingTool.NONE) {
                    FloatingDrawingToolbar(selectedDrawing, chartSize,
                        onClose = { drawingMenuOpen = false },
                        precision = marketMeta.fixed,
                        fallbackColor = chartSkin.axisText,
                        onColor = { drawingColorId = selectedDrawing.id },
                        onFillColor = { drawingFillId = selectedDrawing.id },
                        onOpacity = { updateOpacity(selectedDrawing, it) },
                        onWidth = { updateWidth(selectedDrawing, it) },
                        onDash = { updateDash(selectedDrawing, it) },
                        onMidLine = { updateMidLine(selectedDrawing, it) },
                        onChannelWidth = { updateChannelWidth(selectedDrawing, it) },
                        onNotePosition = { updateNotePosition(selectedDrawing, it) },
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
                        Modifier.align(Alignment.Center).clip(Dossier.corner(4.dp))
                            .background(palette.panel.copy(alpha = 0.92f)).padding(horizontal = 10.dp, vertical = 6.dp),
                        fontFamily = Dossier.fonts.jetbrainsMono,
                        fontSize = 9.sp,
                        color = palette.muted,
                    )
                }
                if (drawOpen) {
                    val canCreateAlert = targetText.toDoubleOrNull()?.let { it.isFinite() && it > 0.0 } == true
                    Row(
                        Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 10.dp)
                            .clip(Dossier.corner(9.dp))
                            .background(palette.panel.copy(alpha = 0.96f))
                            .border(1.dp, palette.lineStrong, Dossier.corner(9.dp))
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                if (canCreateAlert) "ALERT LINE PLACED" else "PLACE ALERT LINE",
                                fontFamily = Dossier.fonts.jetbrainsMono,
                                fontSize = 9.sp,
                                color = palette.bone,
                            )
                            Text(
                                if (canCreateAlert) targetText else if (paneLayout.count > 1) "Tap or drag on the first chart" else "Tap or drag on the chart",
                                fontFamily = Dossier.fonts.inter,
                                fontSize = 10.5.sp,
                                color = palette.muted,
                                maxLines = 1,
                            )
                        }
                        Text(
                            "TYPE PRICE",
                            Modifier
                                .clip(Dossier.corner(6.dp))
                                .clickable { alertEditorOpen = true }
                                .padding(horizontal = 8.dp, vertical = 8.dp),
                            fontFamily = Dossier.fonts.jetbrainsMono,
                            fontSize = 9.sp,
                            color = palette.bone,
                        )
                        Text(
                            "CREATE",
                            Modifier
                                .clip(Dossier.corner(6.dp))
                                .background(if (canCreateAlert) palette.filled else palette.panel2)
                                .clickable(enabled = canCreateAlert) { alertEditorOpen = true }
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            fontFamily = Dossier.fonts.jetbrainsMono,
                            fontSize = 9.sp,
                            color = if (canCreateAlert) palette.onFilled else palette.dim,
                        )
                    }
                }
            }
        }
        // A sibling of the capture/plot, not an overlay: reserve real space
        // below the time axis in single and split layouts.
        if (replaying && replay != null) {
            ReplayOverlay(
                state = replay,
                modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                onSendToJournal = openJournalSheet,
            )
        }
        },
    )

    if (alertEditorOpen) {
        AlertSheet(
            market = market,
            targetText = targetText,
            precision = marketMeta.fixed,
            onTargetText = { targetText = it },
            onClose = { alertEditorOpen = false; drawOpen = false; targetText = "" },
            onSaved = {
                alertEditorOpen = false
                drawOpen = false
                targetText = ""
            },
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
                symbol = "DUKASCOPY:" + replay.symbol,
                interval = railInterval,
                candles = replayCandles,
                status = "Replay",
                loading = false,
                failed = false,
            ) else chart,
            precision = if (replaying) replay?.digits ?: marketMeta.fixed else marketMeta.fixed,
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
            onSelectDrawing = selectDrawing,
            drawingMenuOpen = drawingMenuOpen,
            onDrawingMenuRequested = { drawingMenuOpen = true },
            onCloseDrawingMenu = { drawingMenuOpen = false },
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
            onNotePosition = updateNotePosition,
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
            // The indicators and chart style pages live on the markets
            // screen, so leave full screen first — they would open behind
            // the dialog otherwise.
            onOpenAppearance = openStyle,
            onOpenIndicators = {
                setFullscreen(false)
                onIndicators()
            },
            onCreate = onCreate,
            onBars = onBars,
            onClose = { setFullscreen(false) },
            onSendToJournal = openJournalSheet,
            journalSnapshotCapture = fullscreenJournalChartCapture,
            suppressPositionPriceLabels = journalCaptureMode,
            journalBusy = journalBusy,
            onOpenReplay = { if (replaying) replay?.exit() else replayPrompt = true },
            replay = replay.takeIf { replaying },
            pinnedTools = pinnedTools,
            onTogglePin = onTogglePin,
            paneLayout = paneLayout,
            paneFeeds = paneFeeds,
            paneUi = paneUi,
            focusedPane = focusedPane,
            onFocusPane = onFocusPane,
            onDrawings = onDrawings,
        )
    }
    if (replayPrompt && replay != null) {
        if (bentoFrame) BentoReplayStartSheet(replay, onDismiss = { replayPrompt = false })
        else ReplayStartDialog(replay, onDismiss = { replayPrompt = false })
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
        val fallback = chartSkin.axisText.toArgb().toLong() and 0xFFFFFFFFL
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
        val fallback = chartSkin.axisText.toArgb().toLong() and 0xFFFFFFFFL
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
        val fallback = chartSkin.axisText.toArgb().toLong() and 0xFFFFFFFFL
        val currentColor = colorDrawing.color?.removePrefix("#")?.toLongOrNull(16)?.or(0xFF000000L) ?: fallback
        ColorPickerDialog(value = currentColor, title = "Drawing color", onDismiss = { drawingColorId = null }, onPick = { color ->
            val hex = String.format(Locale.US, "#%06x", color and 0xFFFFFF)
            onDrawings(drawingKey) { current -> current.map { if (it.id == colorDrawing.id) it.copy(color = hex) else it } }
            drawingColorId = null
        })
    }
    val fillDrawing = drawings.firstOrNull { it.id == drawingFillId }
    if (fillDrawing != null) {
        val fallback = chartSkin.axisText.toArgb().toLong() and 0xFFFFFFFFL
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
            Column(Modifier.fillMaxWidth().clip(Dossier.corner(10.dp)).background(palette.panel)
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
            Column(Modifier.fillMaxWidth().clip(Dossier.corner(10.dp)).background(palette.panel)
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

/** "4084.28 - 4071.16" — the drawing's high–low range in the pair's precision. */
private fun drawingMenuSubtitle(drawing: ChartDrawing, precision: Int): String {
    fun fmt(v: Double) = String.format(Locale.US, "%.${precision}f", v)
    return when (drawing.tool) {
        DrawingTool.VLINE -> SimpleDateFormat("dd MMM yyyy · HH:mm", Locale.US).format(Date(drawing.t1))
        DrawingTool.HLINE -> fmt(drawing.p1)
        else -> "${fmt(maxOf(drawing.p1, drawing.p2))} - ${fmt(minOf(drawing.p1, drawing.p2))}"
    }
}

/**
 * The floating drawing menu — one draggable card for the selected drawing.
 *
 * Modelled on the object menu of the web terminal: a rounded card, a small caps
 * title with the drawing's price range in mono underneath, a hairline divider and
 * one icon+label row per action — the destructive row last, in red. The same card
 * frames the multi-selection menu, so there is exactly one floating panel over the
 * chart; creating an alert goes through its "Alert from box" entry, which opens
 * [DrawingAlertDialog] as a regular dialog instead of a second floating panel.
 *
 * The surface follows the app theme rather than the reference's fixed light look,
 * so Night, Day, Dawn, Navy and a custom palette all stay legible. Colours are read
 * from `Dossier.colors` inside the composables that draw the card: a module-level
 * `val x: Color get() = Dossier.colors.red` is a composable call in a property
 * getter and the compiler rejects it (`menuDanger` used to be exactly that), so the
 * callers resolve their palette local and close over it.
 *
 * This is the shared draggable frame; the header is the only grip.
 */
@Composable
private fun DrawingMenuCard(
    bounds: IntSize,
    title: String,
    subtitle: String,
    dragContentDescription: String,
    onClose: () -> Unit,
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
            .shadow(18.dp, Dossier.corner(16.dp), clip = false)
            .width(232.dp)
            .clip(Dossier.corner(16.dp))
            .background(palette.panel)
            .border(1.dp, palette.line, Dossier.corner(16.dp)),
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
            if (Dossier.bentoMode) {
                com.pricealert.dossier.ui.bento.BentoCornerClose(onClose, label = "Close drawing menu")
            } else {
                Box(Modifier.size(40.dp).clip(CircleShape).clickable(onClick = onClose)
                    .semantics { contentDescription = "Close drawing menu" }, contentAlignment = Alignment.Center) {
                    LineIcon("close", size = 18.dp, tint = palette.bone)
                }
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
    /** Optional explicit wheel choices; replaces click-to-cycle for style controls. */
    options: List<String> = emptyList(),
    selectedOption: String? = null,
    onOptionSelected: ((String) -> Unit)? = null,
) {
    val palette = Dossier.colors
    val ink = tint ?: palette.bone
    var expanded by remember(label) { mutableStateOf(false) }
    val selectedIndex = options.indexOf(selectedOption).takeIf { it >= 0 } ?: 0
    Column(Modifier.fillMaxWidth().animateContentSize()) {
        Row(
            Modifier
                .fillMaxWidth()
                .clip(Dossier.corner(9.dp))
                .clickable {
                    if (options.isNotEmpty() && onOptionSelected != null) expanded = !expanded else onClick()
                }
                .semantics { contentDescription = label }
                .padding(horizontal = 10.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val webIcon = when (label) {
                "Fill opacity" -> "droplet"
                "Width" -> "lineWeight"
                "Line style", "Mid line" -> "lineStyle"
                "Channel width" -> "channelWidth"
                "Edit position levels" -> "sliders"
                "Edit note", "Text position" -> "text"
                "Alert from box", "New price alert" -> "alert"
                "Duplicate", "Duplicate all" -> "copy"
                "Group" -> "group"
                "Ungroup" -> "ungroup"
                "Lock position" -> "lock"
                "Unlock position" -> "unlock"
                "Delete" -> "trash"
                else -> null
            }
            if (webIcon != null) LineIcon(webIcon, size = 18.dp, tint = iconTint ?: ink)
            else Icon(icon, contentDescription = null, tint = iconTint ?: ink, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(10.dp))
            Text(label, modifier = Modifier.weight(1f), maxLines = 1,
                fontFamily = Dossier.fonts.inter, fontSize = 12.5.sp, color = ink)
            if (trailing != null) {
                Text(trailing, fontFamily = Dossier.fonts.jetbrainsMono, fontSize = 10.5.sp, color = palette.muted)
            }
            if (options.isNotEmpty() && onOptionSelected != null) {
                Column(Modifier.padding(start = 5.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("⌃", fontFamily = Dossier.fonts.jetbrainsMono,
                        fontSize = 8.sp, lineHeight = 7.sp, color = if (expanded) palette.bone else palette.dim)
                    Text("⌄", fontFamily = Dossier.fonts.jetbrainsMono,
                        fontSize = 8.sp, lineHeight = 7.sp, color = if (expanded) palette.bone else palette.dim)
                }
            }
        }
        AnimatedVisibility(
            visible = expanded && options.isNotEmpty() && onOptionSelected != null,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut(),
        ) {
            WheelChoicePanel(
                options = options,
                selectedIndex = selectedIndex,
                onSelect = { index ->
                    options.getOrNull(index)?.let { onOptionSelected?.invoke(it) }
                    expanded = false
                },
            )
        }
    }
}

/** Focus spotlight wheel: hover one choice to bring it forward and soften the rest. */
@Composable
private fun WheelChoicePanel(
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
) {
    val palette = Dossier.colors
    var hoveredIndex by remember(options) { mutableStateOf<Int?>(null) }
    Column(
        Modifier
            .fillMaxWidth()
            .padding(start = 38.dp, end = 8.dp, bottom = 7.dp)
            .heightIn(max = 196.dp)
            .verticalScroll(rememberScrollState())
            .clip(Dossier.corner(10.dp))
            .background(palette.panel2.copy(alpha = 0.96f))
            .border(1.dp, palette.line, Dossier.corner(10.dp))
            .padding(vertical = 5.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        options.forEachIndexed { index, option ->
            WheelChoice(
                label = option,
                selected = index == selectedIndex,
                spotlight = hoveredIndex,
                onHoverChange = { hovering -> hoveredIndex = if (hovering) index else if (hoveredIndex == index) null else hoveredIndex },
                onClick = { onSelect(index) },
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun WheelChoice(
    label: String,
    selected: Boolean,
    spotlight: Int?,
    onHoverChange: (Boolean) -> Unit,
    onClick: () -> Unit,
) {
    val palette = Dossier.colors
    val interactions = remember { MutableInteractionSource() }
    val hovered by interactions.collectIsHoveredAsState()
    LaunchedEffect(hovered) { onHoverChange(hovered) }
    val focused = hovered || (spotlight == null && selected)
    val alpha by androidx.compose.animation.core.animateFloatAsState(
        targetValue = if (focused) 1f else 0.42f,
        animationSpec = tween(durationMillis = 240),
        label = "wheel-choice-alpha",
    )
    val blur by androidx.compose.animation.core.animateDpAsState(
        targetValue = if (focused) 0.dp else 2.6.dp,
        animationSpec = tween(durationMillis = 240),
        label = "wheel-choice-blur",
    )
    val scale by androidx.compose.animation.core.animateFloatAsState(
        targetValue = if (hovered) 1f else 0.975f,
        animationSpec = tween(durationMillis = 240),
        label = "wheel-choice-scale",
    )
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp, vertical = 1.dp)
            .height(31.dp)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .blur(blur)
            .clip(Dossier.corner(7.dp))
            .background(if (focused) palette.panel.copy(alpha = 0.96f) else Color.Transparent)
            .hoverable(interactions)
            .clickable(interactionSource = interactions, indication = null, onClick = onClick)
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        val style = label.uppercase()
        if (style in setOf("SOLID", "DASHED", "DOTTED") || style.endsWith("PX")) {
            Canvas(Modifier.width(34.dp).height(10.dp).padding(end = 6.dp)) {
                val dash = when (style) {
                    "DASHED" -> PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 3.dp.toPx()))
                    "DOTTED" -> PathEffect.dashPathEffect(floatArrayOf(1.2.dp.toPx(), 2.1.dp.toPx()))
                    else -> null
                }
                val lineWidth = style.removeSuffix("PX").toFloatOrNull()?.dp?.toPx() ?: 1.5.dp.toPx()
                drawLine(
                    color = (if (focused) palette.bone else palette.muted).copy(alpha = alpha),
                    start = Offset(0f, size.height / 2f),
                    end = Offset(size.width, size.height / 2f),
                    strokeWidth = lineWidth.coerceAtLeast(1.dp.toPx()),
                    pathEffect = dash,
                )
            }
        }
        Text(
            label,
            fontFamily = Dossier.fonts.jetbrainsMono,
            fontWeight = if (focused) FontWeight.SemiBold else FontWeight.Normal,
            fontSize = if (focused) 11.5.sp else 10.5.sp,
            color = (if (focused) palette.bone else palette.muted).copy(alpha = alpha),
        )
    }
}

/** Floating over the plot; only the header captures drags, so chart gestures remain independent. */
@Composable
private fun FloatingDrawingToolbar(
    drawing: ChartDrawing,
    bounds: IntSize,
    onClose: () -> Unit,
    precision: Int,
    fallbackColor: Color,
    onColor: () -> Unit,
    onFillColor: () -> Unit,
    onOpacity: (String?) -> Unit,
    onWidth: (String?) -> Unit,
    onDash: (String?) -> Unit,
    onMidLine: ((String?) -> Unit)? = null,
    onChannelWidth: (String?) -> Unit,
    onNotePosition: (String?) -> Unit,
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
    val palette = Dossier.colors
    val menuDanger = palette.red
    val swatch = drawing.color?.removePrefix("#")?.toLongOrNull(16)?.or(0xFF000000L)
    val lineColor = swatch?.let { Color(it) } ?: fallbackColor
    val fillSwatch = drawing.fillColor?.removePrefix("#")?.toLongOrNull(16)?.or(0xFF000000L)
    val fillColor = fillSwatch?.let { Color(it) } ?: swatch?.let { Color(it) } ?: fallbackColor
    val targetZone = drawing.targetColor?.removePrefix("#")?.toLongOrNull(16)?.or(0xFF000000L)?.let { Color(it) }
        ?: if (Dossier.bentoMode) Dossier.bento.action else Color(0xFF22A86DL)
    val stopZone = drawing.stopColor?.removePrefix("#")?.toLongOrNull(16)?.or(0xFF000000L)?.let { Color(it) }
        ?: if (Dossier.bentoMode) Dossier.bento.rose else Color(0xFFE34F57L)
    val fillable = drawing.tool in setOf(DrawingTool.RECT, DrawingTool.ELLIPSE, DrawingTool.CHANNEL)
    val opacity = drawing.fillOpacity ?: if (drawing.tool == DrawingTool.RECT) 0.1f else 0f
    val widthValue = drawing.width ?: 2f
    val widthLabel = if (widthValue % 1f == 0f) "${widthValue.toInt()}px" else "${widthValue}px"
    DrawingMenuCard(
        bounds = bounds,
        title = drawing.tool.label.uppercase(),
        subtitle = drawingMenuSubtitle(drawing, precision),
        dragContentDescription = "Drag drawing menu",
        onClose = onClose,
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
            DrawingMenuItem(
                Icons.Filled.Opacity, "Fill opacity", trailing = "${(opacity * 100).roundToInt()}%", onClick = { onOpacity(null) },
                options = listOf("0%", "10%", "15%", "16%", "30%", "50%", "75%", "100%"),
                selectedOption = "${(opacity * 100).roundToInt()}%", onOptionSelected = onOpacity,
            )
        }
        DrawingMenuItem(
            Icons.Filled.LineWeight, "Width", trailing = widthLabel, onClick = { onWidth(null) },
            options = listOf("1px", "1.6px", "2px", "2.4px", "3.2px", "4px", "6px"),
            selectedOption = widthLabel, onOptionSelected = onWidth,
        )
        if (drawing.tool != DrawingTool.ELLIPSE) DrawingMenuItem(
            Icons.Filled.LineStyle, "Line style", trailing = dashLabel(drawing.dash), onClick = { onDash(null) },
            options = listOf("SOLID", "DASHED", "DOTTED"), selectedOption = dashPickerLabel(drawing.dash), onOptionSelected = onDash,
        )
        if (drawing.tool == DrawingTool.RECT && onMidLine != null) {
            DrawingMenuItem(
                Icons.Filled.LineStyle, "Mid line", trailing = midLineLabel(drawing.midLine), onClick = { onMidLine(null) },
                options = listOf("OFF", "SOLID", "DASHED", "DOTTED"),
                selectedOption = midLinePickerLabel(drawing.midLine), onOptionSelected = onMidLine,
            )
        }
        if (drawing.tool == DrawingTool.CHANNEL) {
            val channelOptions = listOf("CH 25%", "CH 50%", "CH 100%", "CH 150%")
            DrawingMenuItem(
                Icons.Filled.SwapHoriz, "Channel width", trailing = channelLabel(drawing), onClick = { onChannelWidth(null) },
                options = channelOptions, selectedOption = channelPickerLabel(drawing), onOptionSelected = onChannelWidth,
            )
        }
        if (isPosition(drawing.tool)) {
            DrawingMenuItem(Icons.Filled.Circle, "Target color", iconTint = targetZone, onClick = onTargetColor)
            DrawingMenuItem(Icons.Filled.Circle, "Stop color", iconTint = stopZone, onClick = onStopColor)
        }
        if (isPosition(drawing.tool) && !drawing.locked) {
            DrawingMenuItem(Icons.Filled.Tune, "Edit position levels", onClick = onEditPosition)
        }
        if (drawing.tool in setOf(DrawingTool.TREND, DrawingTool.RAY, DrawingTool.LINE, DrawingTool.HLINE,
                DrawingTool.VLINE, DrawingTool.RECT, DrawingTool.ELLIPSE, DrawingTool.CHANNEL)) {
            DrawingMenuItem(Icons.Filled.Edit, "Edit note", onClick = onEditText)
            DrawingMenuItem(
                Icons.Filled.Edit, "Text position", trailing = notePositionLabel(drawing.notePosition), onClick = { onNotePosition(null) },
                options = NOTE_POSITION_OPTIONS,
                selectedOption = notePositionLabel(drawing.notePosition), onOptionSelected = onNotePosition,
            )
        }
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
    drawings: List<ChartDrawing>, bounds: IntSize, precision: Int, onClose: () -> Unit,
    onGroup: () -> Unit, onUngroup: () -> Unit, onDuplicate: () -> Unit, onDelete: () -> Unit,
    onColor: () -> Unit, onFill: () -> Unit, onWidth: (String?) -> Unit, onOpacity: (String?) -> Unit,
    onDash: (String?) -> Unit, onChannelWidth: (String?) -> Unit,
) {
    val palette = Dossier.colors
    val menuDanger = palette.red
    val menuMuted = palette.muted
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
        onClose = onClose,
    ) {
        DrawingMenuItem(Icons.Filled.Palette, "Line color", onClick = onColor)
        val widthLabel = widthPickerLabel(drawings.first().width ?: 2f)
        DrawingMenuItem(
            Icons.Filled.LineWeight, "Width", trailing = widthLabel, onClick = { onWidth(null) },
            options = listOf("1px", "1.6px", "2px", "2.4px", "3.2px", "4px", "6px"),
            selectedOption = widthLabel, onOptionSelected = onWidth,
        )
        if (drawings.any { it.tool in setOf(DrawingTool.RECT, DrawingTool.ELLIPSE, DrawingTool.CHANNEL) }) {
            DrawingMenuItem(Icons.Filled.CropSquare, "Fill color", onClick = onFill)
            val firstFill = drawings.firstOrNull { it.tool in setOf(DrawingTool.RECT, DrawingTool.ELLIPSE, DrawingTool.CHANNEL) }
            val fillOpacity = firstFill?.fillOpacity ?: if (firstFill?.tool == DrawingTool.RECT) 0.1f else 0f
            val opacityLabel = "${(fillOpacity * 100).roundToInt()}%"
            DrawingMenuItem(
                Icons.Filled.Opacity, "Fill opacity", trailing = opacityLabel, onClick = { onOpacity(null) },
                options = listOf("0%", "10%", "15%", "16%", "30%", "50%", "75%", "100%"),
                selectedOption = opacityLabel, onOptionSelected = onOpacity,
            )
        }
        if (drawings.any { it.tool != DrawingTool.ELLIPSE }) DrawingMenuItem(
            Icons.Filled.LineStyle, "Line style", trailing = dashLabel(drawings.first().dash), onClick = { onDash(null) },
            options = listOf("SOLID", "DASHED", "DOTTED"),
            selectedOption = dashPickerLabel(drawings.first().dash), onOptionSelected = onDash,
        )
        if (drawings.any { it.tool == DrawingTool.CHANNEL }) {
            val sampleChannel = drawings.first { it.tool == DrawingTool.CHANNEL }
            DrawingMenuItem(
                Icons.Filled.SwapHoriz, "Channel width", trailing = channelLabel(sampleChannel), onClick = { onChannelWidth(null) },
                options = listOf("CH 25%", "CH 50%", "CH 100%", "CH 150%"),
                selectedOption = channelPickerLabel(sampleChannel), onOptionSelected = onChannelWidth,
            )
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
            .clip(Dossier.corner(6.dp))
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
 * back when the effect leaves the composition — otherwise a rotation or a
 * dismissed dialog would leave the phone without its bars.
 *
 * A swipe from the edge shows them again temporarily (transient bars), so this
 * is immersive, not kiosk.
 *
 * It is **not** used for the full-window chart. That chart has its own window and
 * hides its own bars; having the activity hide them as well meant two windows
 * calling `hide()` on every configuration change, each one producing a new insets
 * pass for the other — the flicker the trader reported after rotating into the
 * chart. The dialog owns its bars, and this owns the page's.
 */
@Composable
private fun ImmersiveSystemBars(enabled: Boolean) {
    val view = LocalView.current
    val window = remember(view) { view.context.findActivity()?.window }
    DisposableEffect(window, enabled) {
        val controller = window?.let { WindowCompat.getInsetsController(it, view) }
        // Only the state *change* is written. Re-applying `show()` on every
        // recomposition re-dispatched insets into a window that was already right.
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
            // Leaving the page (or the dialog closing) always restores the bars.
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
                .clip(Dossier.corner(10.dp))
                .background(palette.panel)
                .heightIn(max = 430.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 14.dp, vertical = 12.dp),
        ) {
            MonoLabel("CHART SURFACE")
            Spacer(Modifier.height(8.dp))
            chartSkinOptions().forEach { skin ->
                val selected = skin.id == skinId
                Row(
                    Modifier.fillMaxWidth()
                        .clip(Dossier.corner(6.dp))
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
                            .clip(Dossier.corner(3.dp))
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
                        BentoIcon(Icons.Filled.Check, null, tint = palette.red, modifier = Modifier.size(16.dp))
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            MonoLabel("BACKGROUND")
            Spacer(Modifier.height(8.dp))
            // Swatches: the first clears the override (the skin's own surface).
            val defaultSurface = rememberChartSkin(skinId).background
            CHART_BACKGROUNDS.chunked(5).forEach { rowItems ->
                Row(
                    Modifier.fillMaxWidth().padding(bottom = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    rowItems.forEach { option ->
                        val selected = option.color == backgroundColor
                        val shown = if (option.color == 0L) defaultSurface else Color(option.color)
                        val autoInk = if (Dossier.bentoMode) {
                            if (shown.luminance() > 0.4f) Dossier.bento.onAction else Dossier.bento.ink
                        } else {
                            if (shown.luminance() > 0.4f) Color(0xFF15181A) else Color(0xFFE9ECF2)
                        }
                        Box(
                            Modifier
                                .weight(1f)
                                .height(36.dp)
                                .clip(Dossier.corner(6.dp))
                                .background(shown)
                                .border(
                                    width = if (selected) 2.dp else 1.dp,
                                    color = if (selected) palette.red else palette.bone.copy(alpha = 0.25f),
                                    shape = Dossier.corner(6.dp),
                                )
                                .clickable { onPickBackground(option.color) },
                            contentAlignment = Alignment.Center,
                        ) {
                            if (option.color == 0L) {
                                Text(
                                    "AUTO",
                                    fontFamily = Dossier.fonts.inter,
                                    fontSize = 9.sp,
                                    color = autoInk,
                                )
                            } else if (selected) {
                                BentoIcon(
                                    Icons.Filled.Check,
                                    null,
                                    tint = autoInk,
                                    modifier = Modifier.size(14.dp),
                                )
                            }
                        }
                    }
                    // Keep the last row's cells the same width as the full rows.
                    repeat(5 - rowItems.size) { Spacer(Modifier.weight(1f)) }
                }
            }
            // Any colour, not only the presets. The web has always offered a full
            // picker for the chart background (`PUT /api/markets/background`
            // accepts any CSS colour); the phone only offered the thirteen
            // swatches above, so the same chart could not be matched across the
            // two surfaces.
            val custom = backgroundColor != 0L && CHART_BACKGROUNDS.none { it.color == backgroundColor }
            Row(
                Modifier.fillMaxWidth()
                    .clip(Dossier.corner(6.dp))
                    .background(if (custom) palette.panel2 else Color.Transparent)
                    .clickable { editingColor = "background" }
                    .padding(horizontal = 8.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier.size(18.dp).clip(Dossier.corner(3.dp))
                        .background(if (custom) Color(backgroundColor or 0xFF000000L) else defaultSurface)
                        .border(1.dp, palette.bone.copy(alpha = 0.25f), Dossier.corner(3.dp)),
                )
                Spacer(Modifier.width(12.dp))
                Text(
                    "Pick any colour…",
                    fontFamily = Dossier.fonts.inter,
                    fontSize = 13.sp,
                    color = palette.bone,
                    modifier = Modifier.weight(1f),
                )
                if (custom) {
                    Text(
                        String.format(Locale.US, "#%06X", backgroundColor and 0xFFFFFF),
                        fontFamily = Dossier.fonts.jetbrainsMono,
                        fontSize = 11.sp,
                        color = palette.muted,
                    )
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
                    ColorSwatch(up, "$label up color", onClick = { editingColor = "${part}Up" })
                    Spacer(Modifier.width(8.dp))
                    ColorSwatch(down, "$label down color", onClick = { editingColor = "${part}Down" })
                }
            }
            Spacer(Modifier.height(8.dp))
            MonoLabel("CANDLE PRESETS")
            Spacer(Modifier.height(8.dp))
            candleThemeOptions().forEach { theme ->
                val selected = theme.matches(appearance)
                Row(
                    Modifier.fillMaxWidth()
                        .clip(Dossier.corner(6.dp))
                        .background(if (selected) palette.panel2 else Color.Transparent)
                        .clickable { onAppearance { theme.applyTo(it).copy(custom = true) } }
                        .padding(horizontal = 8.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.size(12.dp).clip(Dossier.corner(2.dp)).background(Color(theme.bull)))
                    Spacer(Modifier.width(4.dp))
                    Box(Modifier.size(12.dp).clip(Dossier.corner(2.dp)).background(Color(theme.bear)))
                    Spacer(Modifier.width(12.dp))
                    Text(
                        theme.label,
                        fontFamily = Dossier.fonts.inter,
                        fontSize = 13.sp,
                        color = palette.bone,
                        modifier = Modifier.weight(1f),
                    )
                    if (selected) {
                        BentoIcon(Icons.Filled.Check, null, tint = palette.red, modifier = Modifier.size(16.dp))
                    }
                }
            }
        }
    }
    when (val key = editingColor) {
        // Seed the wheel with the surface actually on screen, so opening the
        // picker does not jump the chart to black first.
        "background" -> ColorPickerDialog(
            value = if (backgroundColor != 0L) backgroundColor else 0xFF0B0E14L,
            title = "Chart background",
            onDismiss = { editingColor = null },
            onPick = { color -> onPickBackground(color); editingColor = null },
        )
        null -> Unit
        else -> {
            val value = when (key) {
                "bodyUp" -> appearance.bodyUp; "bodyDown" -> appearance.bodyDown
                "borderUp" -> appearance.borderUp; "borderDown" -> appearance.borderDown
                "wickUp" -> appearance.wickUp; else -> appearance.wickDown
            }
            ColorPickerDialog(value = value, onDismiss = { editingColor = null }, onPick = { color ->
                // Marking the pair as chosen is what stops Bento's automatic
                // stand-in: read off the colours alone, picking the same pair the
                // defaults already hold would look like "nothing chosen".
                onAppearance { current -> when (key) {
                    "bodyUp" -> current.copy(bodyUp = color, custom = true)
                    "bodyDown" -> current.copy(bodyDown = color, custom = true)
                    "borderUp" -> current.copy(borderUp = color, custom = true)
                    "borderDown" -> current.copy(borderDown = color, custom = true)
                    "wickUp" -> current.copy(wickUp = color, custom = true)
                    else -> current.copy(wickDown = color, custom = true)
                } }
                editingColor = null
            })
        }
    }
}

/**
 * The chart in the whole window: modes 2 and 3 of the reference frames.
 *
 * The layout is the card's, stripped of its frame and given the window's height:
 * the same timeframe row (with the pencil and the close button as its trailing
 * controls), the same command strip, the same indicators chip and legend, then
 * the plot. The pencil is the only difference between the two modes — pressed, it
 * floats the vertical tool rail over the plot's left edge and swaps the floating
 * pencil for the accent close button that puts the rail away.
 *
 * ## Why the window is rebuilt on rotation
 *
 * The dialog owned the window through a `DisposableEffect` that set its layout to
 * MATCH_PARENT and re-applied it from an insets listener. On a rotation the insets
 * arrive several times while the activity is re-laid out; each pass wrote the
 * window's size again, which re-triggered the listener, which wrote it again. The
 * trader saw the whole screen strobe: `setLayout` moves the window, the window
 * moves its decor, the decor re-applies insets.
 *
 * This version writes the size *once per configuration*, and only when the size
 * actually differs from what the window already has. `remember(configuration)` on
 * the window setup is what makes the rotation cheap: the effect is torn down and
 * built again with the new window metrics, so there is no callback that outlives
 * its configuration. The window is also given a fixed size, not a "fill whatever
 * the parent says" one, so the insets listener has nothing to react to.
 */
/**
 * Every tool this chart can draw, with the glyph that means it — the same families,
 * the same icons and the same order as the browser's sidebar, so the phone's rail
 * cannot grow a tool the web has never heard of.
 */
private val ChartDrawingTools: List<Pair<DrawingTool, String>> = listOf(
    DrawingTool.NONE to "cursor",
    DrawingTool.TREND to "trend",
    DrawingTool.RAY to "ray",
    DrawingTool.LINE to "extended",
    DrawingTool.HLINE to "hline",
    DrawingTool.VLINE to "vline",
    DrawingTool.RECT to "rect",
    DrawingTool.ELLIPSE to "ellipse",
    DrawingTool.FIB to "fib",
    DrawingTool.CHANNEL to "channel",
    DrawingTool.MEASURE to "measure",
    DrawingTool.LONG to "longPosition",
    DrawingTool.SHORT to "shortPosition",
    DrawingTool.ERASER to "eraser",
)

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
    onSelectDrawing: (String?) -> Unit,
    drawingMenuOpen: Boolean,
    onDrawingMenuRequested: (String) -> Unit,
    onCloseDrawingMenu: () -> Unit,
    onToggleSelection: (String) -> Unit,
    onUpdateDrawing: (ChartDrawing) -> Unit,
    onUpdateDrawingGroup: (List<ChartDrawing>) -> Unit,
    onGroupSelected: () -> Unit,
    onUngroupSelected: () -> Unit,
    onDuplicateSelection: () -> Unit,
    onDeleteSelection: () -> Unit,
    onGroupColor: () -> Unit,
    onGroupFill: () -> Unit,
    onGroupWidth: (String?) -> Unit,
    onGroupOpacity: (String?) -> Unit,
    onDash: (ChartDrawing, String?) -> Unit,
    onMidLine: (ChartDrawing, String?) -> Unit,
    onChannelWidth: (ChartDrawing, String?) -> Unit,
    onNotePosition: (ChartDrawing, String?) -> Unit,
    onGroupDash: (String?) -> Unit,
    onGroupChannelWidth: (String?) -> Unit,
    onEditText: (ChartDrawing) -> Unit,
    onEditPosition: (ChartDrawing) -> Unit,
    onEditColor: (ChartDrawing) -> Unit,
    onEditFill: (ChartDrawing) -> Unit,
    onEditTargetColor: (ChartDrawing) -> Unit,
    onEditStopColor: (ChartDrawing) -> Unit,
    onOpacity: (ChartDrawing, String?) -> Unit,
    onWidth: (ChartDrawing, String?) -> Unit,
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
    journalSnapshotCapture: ChartSnapshotCaptureController,
    suppressPositionPriceLabels: Boolean = false,
    /** Files the chart exactly as the card's rail does; the dialog draws the same rail. */
    onSendToJournal: () -> Unit = {},
    journalBusy: Boolean = false,
    onOpenReplay: () -> Unit = {},
    replay: ChartReplayState? = null,
    /** Tool ids the trader pinned in the drawing rail. */
    pinnedTools: List<String> = emptyList(),
    onTogglePin: (DrawingTool) -> Unit = {},
    /** True while the dialog shows the replay's tape: new bars ease in. */
    barReveal: Boolean = false,
    /** Split view: the window shows the card's panes, not a single chart. */
    paneLayout: ChartPaneLayout = ChartPaneLayout.SINGLE,
    paneFeeds: List<TradingViewChartFeed> = emptyList(),
    paneUi: List<PaneIndicatorUi> = emptyList(),
    focusedPane: Int = 0,
    onFocusPane: (Int) -> Unit = {},
    onDrawings: (String, (List<ChartDrawing>) -> List<ChartDrawing>) -> Unit = { _, _ -> },
) {
    val palette = Dossier.colors
    val skin = rememberChartSkin(settings.chartSkin, settings.chartBackground)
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
    // Mode 3: the pencil is pressed. Local to the window, so closing the window
    // (or rotating into it) never leaves a rail floating over a card.
    var toolsOpen by remember(market.symbol) { mutableStateOf(false) }

    // The dialog owns the whole window in both orientations — the chart reaches the
    // glass edge and only the controls keep the cutout/status-bar insets.
    val frameModifier = Modifier.fillMaxSize()
    // Use hardware `displayCutout` (from the already-attached edge-to-edge Activity
    // window) instead of `safeDrawing`: `safeDrawing` unions `systemBars`, which
    // starts at ~48dp while the status bar is still visible and then collapses to
    // 0dp as soon as immersive `hide(systemBars())` finishes — causing the whole
    // fullscreen layout to drop down on open and jump back up ~120ms later.
    val cutoutInsets = WindowInsets.displayCutout
    val sideInsets = Modifier.windowInsetsPadding(
        cutoutInsets.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Top)
    )
    val bottomInsets = Modifier.windowInsetsPadding(
        cutoutInsets.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom)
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
        // The window is configured synchronously during initial composition (inside
        // `DialogWrapper.setContent -> createComposition()`, BEFORE `dialog.show()`
        // calls `WindowManager.addView`), and only once per `(dialogView, configuration)`.
        // That way Frame 1 already has `MATCH_PARENT`, `fitInsetsTypes = 0`,
        // `FLAG_LAYOUT_IN_SCREEN` and `windowAnimations = 0` — never starting offset
        // below the status bar or playing a floating-dialog slide/bounce animation.
        val dialogView = LocalView.current
        val configuration = LocalConfiguration.current
        val bgArgb = palette.bg.toArgb()
        fun configureFullscreenWindow() {
            val dialogRoot = dialogView.parent as? View
            val window = (dialogView as? DialogWindowProvider)?.window
                ?: (dialogRoot as? DialogWindowProvider)?.window
            // Compose's dialog root normally reserves elevation/shadow space and
            // wraps `dialogView` in `WRAP_CONTENT` inside its centering FrameLayout.
            dialogView.elevation = 0f
            dialogView.layoutParams?.let { lp ->
                if (lp.width != ViewGroup.LayoutParams.MATCH_PARENT ||
                    lp.height != ViewGroup.LayoutParams.MATCH_PARENT
                ) {
                    lp.width = ViewGroup.LayoutParams.MATCH_PARENT
                    lp.height = ViewGroup.LayoutParams.MATCH_PARENT
                    dialogView.layoutParams = lp
                }
            }
            dialogRoot?.elevation = 0f
            dialogRoot?.setPadding(0, 0, 0, 0)
            dialogRoot?.layoutParams?.let { lp ->
                if (lp.width != ViewGroup.LayoutParams.MATCH_PARENT ||
                    lp.height != ViewGroup.LayoutParams.MATCH_PARENT
                ) {
                    lp.width = ViewGroup.LayoutParams.MATCH_PARENT
                    lp.height = ViewGroup.LayoutParams.MATCH_PARENT
                    dialogRoot.layoutParams = lp
                }
            }
            if (window != null) {
                WindowCompat.setDecorFitsSystemWindows(window, false)
                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
                    // Before Android 11 there is no fitInsets API: the window reaches
                    // under the bars/cutout through these legacy decor flags. OR them in
                    // (never assign wholesale) so the immersive hide() flags the insets
                    // controller adds afterwards survive. WindowCompat already sets these
                    // on most OEMs; re-asserting guards the ones whose decor resets them.
                    @Suppress("DEPRECATION")
                    window.decorView.systemUiVisibility = window.decorView.systemUiVisibility or
                        View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
                        View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
                        View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION or
                        View.SYSTEM_UI_FLAG_FULLSCREEN or
                        View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
                        View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                }
                window.setBackgroundDrawable(ColorDrawable(bgArgb))
                // NO_LIMITS can make the window's frame extend past the physical
                // display on some devices, leaving its centred content short at an
                // edge. Edge-to-edge + cutout mode already provide the full display.
                window.clearFlags(
                    WindowManager.LayoutParams.FLAG_DIM_BEHIND or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
                )
                @Suppress("DEPRECATION")
                window.addFlags(
                    WindowManager.LayoutParams.FLAG_FULLSCREEN or
                        WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                        WindowManager.LayoutParams.FLAG_LAYOUT_INSET_DECOR or
                        WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS
                )
                @Suppress("DEPRECATION")
                window.statusBarColor = android.graphics.Color.TRANSPARENT
                @Suppress("DEPRECATION")
                window.navigationBarColor = bgArgb
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    window.isNavigationBarContrastEnforced = false
                }
                window.setDimAmount(0f)
                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
                    @Suppress("DEPRECATION")
                    window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
                }
                window.decorView.setPadding(0, 0, 0, 0)
                window.decorView.setBackgroundColor(bgArgb)
                window.decorView.findViewById<View>(android.R.id.content)?.setPadding(0, 0, 0, 0)
                // Apply frame attributes only when something actually differs.
                // `window.attributes = ...` asks WindowManager for a fresh layout pass
                // every time it is assigned; doing that on each focus/insets callback is
                // what produced the open/rotate flicker. Comparing first keeps the window
                // stable once it is correct and turns every later re-assertion into a
                // cheap no-op, while still fixing any OEM that resets the frame.
                val attrs = window.attributes
                var frameChanged = false
                // Do not inherit a floating dialog's offset after rotation on OEM ROMs.
                if (attrs.x != 0) { attrs.x = 0; frameChanged = true }
                if (attrs.y != 0) { attrs.y = 0; frameChanged = true }
                if (attrs.width != WindowManager.LayoutParams.MATCH_PARENT) {
                    attrs.width = WindowManager.LayoutParams.MATCH_PARENT; frameChanged = true
                }
                if (attrs.height != WindowManager.LayoutParams.MATCH_PARENT) {
                    attrs.height = WindowManager.LayoutParams.MATCH_PARENT; frameChanged = true
                }
                if (attrs.gravity != Gravity.CENTER) {
                    attrs.gravity = Gravity.CENTER; frameChanged = true
                }
                if (attrs.windowAnimations != 0) {
                    attrs.windowAnimations = 0; frameChanged = true
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    if (attrs.layoutInDisplayCutoutMode !=
                        WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                    ) {
                        attrs.layoutInDisplayCutoutMode =
                            WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                        frameChanged = true
                    }
                    if (attrs.fitInsetsSides != 0) { attrs.setFitInsetsSides(0); frameChanged = true }
                    if (attrs.fitInsetsTypes != 0) { attrs.setFitInsetsTypes(0); frameChanged = true }
                } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    if (attrs.layoutInDisplayCutoutMode !=
                        WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                    ) {
                        attrs.layoutInDisplayCutoutMode =
                            WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                        frameChanged = true
                    }
                }
                if (frameChanged) window.attributes = attrs
            }
        }
        remember(dialogView, configuration) {
            configureFullscreenWindow()
            true
        }
        DisposableEffect(dialogView, configuration) {
            val dialogRoot = dialogView.parent as? View
            val window = (dialogView as? DialogWindowProvider)?.window
                ?: (dialogRoot as? DialogWindowProvider)?.window
            configureFullscreenWindow()
            if (window != null) {
                window.setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT)
            }
            val controller = if (window != null) WindowCompat.getInsetsController(window, dialogView) else null
            fun goImmersive() {
                if (controller == null) return
                controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                controller.hide(WindowInsetsCompat.Type.systemBars())
            }
            // Dialog.show() and Compose's dialog layout can reset window sizing
            // after the initial composition. Reassert the physical display frame
            // once the window is attached, rather than relying on the pre-show size.
            fun fillDisplayAndHideBars() {
                configureFullscreenWindow()
                window?.setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT)
                goImmersive()
            }
            goImmersive()
            val windowFocusListener = ViewTreeObserver.OnWindowFocusChangeListener { hasFocus ->
                if (hasFocus) fillDisplayAndHideBars()
            }
            val decorView = window?.decorView
            decorView?.viewTreeObserver?.addOnWindowFocusChangeListener(windowFocusListener)
            val rehide = Runnable { fillDisplayAndHideBars() }
            decorView?.post(rehide)
            onDispose {
                if (window != null && decorView != null) {
                    decorView.removeCallbacks(rehide)
                    if (decorView.viewTreeObserver.isAlive) {
                        decorView.viewTreeObserver.removeOnWindowFocusChangeListener(windowFocusListener)
                    }
                    WindowCompat.getInsetsController(window, dialogView).show(WindowInsetsCompat.Type.systemBars())
                }
            }
        }
        val bentoMode = Dossier.bentoMode
        val b = if (bentoMode) Dossier.bento else null
        // Landscape has far less height: shrink the timeframe row and the close tile so
        // the plot keeps the room instead of the chrome eating a third of the screen.
        val landscape = configuration.screenWidthDp > configuration.screenHeightDp
        // The dialog owns the window in both UIs, so the document underneath has to
        // stop painting its own header while it is open — in landscape the header
        // sat over the chart's top-left corner instead of being covered by it.
        val reportFullscreen = if (bentoMode) BentoChartFullscreenReporter() else null
        LaunchedEffect(Unit) { reportFullscreen?.invoke(true) }
        // Bento's own page colour, not Classic's palette: in Bento the two differ,
        // and the window was showing Classic's background where the dialog's own
        // colour did not reach.
        val closeSize = if (landscape) 34.dp else 38.dp
        // The close tile is the window's corner control, not the last chip of the
        // timeframe pill: inside the pill it sat *within* the scrolling row, so it
        // drifted with the intervals and read as one more chip. It is drawn beside
        // the row instead, on the corner the reference puts it on, and the row keeps
        // a matching gap so no timeframes end underneath it.
        Box(frameModifier.background(if (b != null) b.page else palette.bg)) {
            Column(Modifier.fillMaxSize()) {
                // Row 1: the timeframe row, with the close tile beside it.
                Row(
                    Modifier.fillMaxWidth().then(sideInsets)
                        .padding(horizontal = 10.dp, vertical = if (landscape) 2.dp else 3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    ChartTimeframeRow(
                        interval = interval,
                        onInterval = onInterval,
                        modifier = Modifier.weight(1f),
                        // Full screen is the plot's window in both orientations:
                        // the row stays compact so the candles keep the height.
                        compact = true,
                    )
                    Spacer(Modifier.width(8.dp))
                    if (b != null) {
                        com.pricealert.dossier.ui.bento.BentoCornerClose(
                            onClose,
                            label = "Close the full screen chart",
                            size = closeSize,
                            cornerRadius = if (landscape) 11.dp else 15.dp,
                        )
                    } else {
                        ChartIconButton(
                            icon = "close",
                            contentDescription = "Close the full screen chart",
                            onClick = onClose,
                            tint = palette.bone,
                            size = closeSize,
                        )
                    }
                }
                // Keep the immersive view lean: hide the bars/indicator/settings
                // strip and duplicate OHLC legend so the plot fills the remaining screen.
                Box(Modifier.fillMaxWidth().weight(1f)) {
                    var chartSize by remember { mutableStateOf(IntSize.Zero) }
                    ChartSnapshotCaptureArea(
                        controller = journalSnapshotCapture,
                        modifier = Modifier.fillMaxSize().onSizeChanged { chartSize = it },
                    ) {
                        // Split view survives full screen: the window keeps the
                        // card's panes — pane 0 with the rail and the alert line,
                        // the rest as their own feeds — instead of collapsing the
                        // multi-chart into one.
                        if (paneLayout.count > 1) SplitChartGrid(
                            layout = paneLayout,
                            primary = chart,
                            extra = paneFeeds,
                            replay = replay,
                            replayLabel = if (replay?.active == true) "${replay?.timeframeLabel ?: "M1"} REPLAY" else null,
                            focused = focusedPane,
                            panes = paneUi,
                            style = ChartPaneStyle(
                                precisionOf = { symbol ->
                                    TRACKED_PAIRS.firstOrNull { it.symbol == symbol }?.fixed ?: precision
                                },
                                skinId = settings.chartSkin,
                                background = settings.chartBackground,
                                appearance = settings.candleAppearance,
                                bull = settings.candleBull,
                                bear = settings.candleBear,
                                focused = focusedPane,
                                onFocus = onFocusPane,
                            ),
                            tool = localTool,
                            onTool = { localTool = it },
                            settings = settings,
                            onDrawings = onDrawings,
                            suppressPositionPriceLabels = suppressPositionPriceLabels,
                            alertLine = if (alertArmed) targetText.toDoubleOrNull() else null,
                            onPlaceAlert = if (alertArmed) ({ price -> targetText = String.format(Locale.US, "%.${precision}f", price) }) else null,
                        ) else PriceChart(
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
                            onSelectDrawing = onSelectDrawing,
                            onDrawingMenuRequested = onDrawingMenuRequested,
                            onToggleSelection = onToggleSelection,
                            onUpdateDrawing = onUpdateDrawing,
                            onUpdateDrawingGroup = onUpdateDrawingGroup,
                            symbol = market.symbol,
                            timeframeLabel = if (barReveal && replay != null) "${replay.timeframeLabel} REPLAY" else intervalLabel(interval),
                            intervalMs = if (barReveal) 0L else intervalMillis(interval),
                            skinId = settings.chartSkin,
                            backgroundColor = settings.chartBackground,
                            barReveal = barReveal,
                            legendStartOffset = if (toolsOpen) 60.dp else 0.dp,
                            suppressPositionPriceLabels = suppressPositionPriceLabels,
                            alertLine = if (alertArmed) targetText.toDoubleOrNull() else null,
                            onPlaceAlert = if (alertArmed) {
                                { price -> targetText = String.format(Locale.US, "%.${precision}f", price) }
                            } else {
                                null
                            },
                        )
                        QuickIndicatorList(quickIndicators, hiddenIndicatorIds, tableIndicatorIds, expandedIndicatorTables,
                            indicatorListExpanded, onIndicatorListExpanded, onQuickIndicator, onQuickTable,
                            Modifier.align(Alignment.TopStart).padding(start = if (toolsOpen) 66.dp else 10.dp, top = 26.dp))
                        val selected = drawings.filter { it.id in selectedDrawingIds }
                        if (drawingMenuOpen && selected.size > 1 && localTool == DrawingTool.NONE && !alertArmed) {
                            MultipleDrawingToolbar(selected, chartSize, precision = precision, onClose = onCloseDrawingMenu, onGroup = onGroupSelected, onUngroup = onUngroupSelected,
                                onDuplicate = onDuplicateSelection, onDelete = onDeleteSelection, onColor = onGroupColor,
                                onFill = onGroupFill, onWidth = onGroupWidth, onOpacity = onGroupOpacity,
                                onDash = onGroupDash, onChannelWidth = onGroupChannelWidth)
                        } else drawings.firstOrNull { it.id == selectedDrawingId }?.let { selected ->
                            if (drawingMenuOpen && localTool == DrawingTool.NONE && !alertArmed) {
                                FloatingDrawingToolbar(selected, chartSize, onClose = onCloseDrawingMenu, precision = precision, fallbackColor = skin.axisText, onColor = { onEditColor(selected) },
                                    onFillColor = { onEditFill(selected) }, onOpacity = { onOpacity(selected, it) }, onWidth = { onWidth(selected, it) },
                                    onTargetColor = { onEditTargetColor(selected) }, onStopColor = { onEditStopColor(selected) },
                                    onDash = { onDash(selected, it) }, onMidLine = { onMidLine(selected, it) }, onChannelWidth = { onChannelWidth(selected, it) }, onNotePosition = { onNotePosition(selected, it) }, onEditText = { onEditText(selected) },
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
                        // Mode 3. The rail floats over the plot's left edge, in the
                        // strip the elapsed and the todo tools leave free, and it
                        // scrolls on its own so the clear action is never cut off by
                        // the gesture bar.
                        if (toolsOpen) {
                            ChartToolRail(
                                tool = localTool,
                                onTool = { picked ->
                                    localTool = picked
                                    if (picked != DrawingTool.NONE) {
                                        alertArmed = false
                                    }
                                },
                                onUndo = onUndoDrawing,
                                onRedo = onRedoDrawing,
                                onClear = onClearDrawings,
                                onClose = null,
                                currentColor = drawings.firstOrNull { it.id == selectedDrawingId }?.color
                                    ?.let { runCatching { Color(android.graphics.Color.parseColor(it)) }.getOrNull() },
                                onColor = { drawings.firstOrNull { it.id == selectedDrawingId }?.let { onEditColor(it) } },
                                currentWidth = drawings.firstOrNull { it.id == selectedDrawingId }?.width,
                                onWidth = {
                                    val id = selectedDrawingId
                                    if (id != null) {
                                        localTool = DrawingTool.NONE
                                        alertArmed = false
                                        onDrawingMenuRequested(id)
                                    }
                                },
                                modifier = Modifier
                                    .align(Alignment.TopStart)
                                    .padding(start = 10.dp, top = 8.dp),
                            )
                        }
                        // Mode 2's floating pair, bottom-left: the pencil that opens
                        // the rail, and the alert bell beside it. When the rail is
                        // open the pencil becomes the accent close tile in the same
                        // corner, matching Frame 3.
                        // Above the time axis, not over it: the pair used to sit on
                        // the bottom labels and read as a smudge on the chart's edge.
                        Row(
                            Modifier
                                .align(Alignment.BottomStart)
                                .then(bottomInsets)
                                // The open rail starts at 10dp and occupies 48dp. Keep
                                // its close tile outside that hit area, with a clear gap.
                                .padding(start = if (toolsOpen) 76.dp else 14.dp, bottom = 34.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (b != null) {
                                if (toolsOpen) {
                                    com.pricealert.dossier.ui.bento.BentoCornerClose({ toolsOpen = false }, label = "Close the drawing tools")
                                } else {
                                    Box(
                                        Modifier
                                            .size(44.dp)
                                            .shadow(9.dp, CircleShape)
                                            .clip(CircleShape)
                                            .background(b.accent)
                                            .clickable { toolsOpen = true }
                                            .semantics { contentDescription = "Drawing tools" },
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        ChartBarMark("pencil", size = 18.dp, tint = b.onAccent)
                                    }
                                    Spacer(Modifier.width(8.dp))
                                    Box(
                                        Modifier
                                            .size(44.dp)
                                            .shadow(9.dp, CircleShape)
                                            .clip(CircleShape)
                                            .background(if (alertArmed) b.violet else b.surface)
                                            .border(1.dp, b.hairlineStrong, CircleShape)
                                            .clickable {
                                                localTool = DrawingTool.NONE
                                                onFocusPane(0)
                                                alertArmed = !alertArmed
                                                if (alertArmed) {
                                                    onTool(DrawingTool.NONE)
                                                    targetText = chart.candles.lastOrNull()?.close?.let { String.format(Locale.US, "%.${precision}f", it) }.orEmpty()
                                                }
                                            }
                                            .semantics { contentDescription = if (alertArmed) "Cancel the alert line" else "Alert line" },
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        LineIcon("bell", size = 18.dp, tint = if (alertArmed) b.onViolet else b.ink)
                                    }
                                }
                            } else if (toolsOpen) {
                                ChartPillButton(
                                    icon = "close",
                                    label = null,
                                    contentDescription = "Close the drawing tools",
                                    onClick = { toolsOpen = false },
                                    variant = ChartPill.Accent,
                                    square = true,
                                )
                            } else {
                                ChartPillButton(
                                    icon = "pencil",
                                    label = null,
                                    contentDescription = "Drawing tools",
                                    onClick = { toolsOpen = true },
                                    variant = ChartPill.Filled,
                                    square = true,
                                )
                                Spacer(Modifier.width(8.dp))
                                ChartPillButton(
                                    icon = "bell",
                                    label = null,
                                    contentDescription = if (alertArmed) "Cancel the alert line" else "Alert line",
                                    onClick = {
                                        localTool = DrawingTool.NONE
                                        onFocusPane(0)
                                        alertArmed = !alertArmed
                                        if (alertArmed) {
                                            onTool(DrawingTool.NONE)
                                            targetText = chart.candles.lastOrNull()?.close?.let { String.format(Locale.US, "%.${precision}f", it) }.orEmpty()
                                        }
                                    },
                                    variant = ChartPill.Outlined,
                                    active = alertArmed,
                                    square = true,
                                )
                            }
                        }
                    }
                }
                // The weighted chart above shrinks to make room for this footer.
                // Drawing buttons remain inside the plot and cannot cover it.
                if (replay != null) {
                    ReplayOverlay(
                        state = replay,
                        modifier = Modifier.fillMaxWidth().then(bottomInsets)
                            .padding(start = 8.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
                        onSendToJournal = onSendToJournal,
                    )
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
                                .clip(Dossier.corner(6.dp))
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
                    alertArmed = false
                    targetText = ""
                    alertSaved = false
                }
                Box(
                    Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.65f))
                        .imePadding().then(sideInsets).then(bottomInsets).padding(12.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(
                        Modifier.widthIn(max = 560.dp).fillMaxWidth().fillMaxHeight(0.95f)
                            .clip(Dossier.corner(12.dp)).background(palette.bg)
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
                                alertArmed = false
                                targetText = ""
                                alertSaved = false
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
    onSaved: () -> Unit,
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
                    .clip(Dossier.corner(12.dp))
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
                            // Saving or cancelling ends this temporary placement.
                            if (ok) onSaved()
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
    var confirmationConfig by remember(market.symbol) { mutableStateOf(StructureConfirmationConfig.MSS_1M) }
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
        if (!Dossier.bentoMode) {
            MonoLabel(
                eyebrow ?: if (live == null) "NO QUOTE YET — TYPE A PRICE OR WAIT FOR STREAM" else "DRAG THE DASHED LINE OR TYPE A TARGET",
                if (live == null) palette.red else palette.dim,
            )
            Spacer(Modifier.height(10.dp))
        }
        DossierTextField(
            value = targetText,
            onValueChange = { onTargetText(normalizeNumber(it)) },
            label = "Alert price",
            placeholder = "e.g. ${market.quote?.display ?: "—"}",
        )
        if (!hint.isNullOrBlank()) Text(hint, fontFamily = Dossier.fonts.inter, fontSize = 10.5.sp, color = palette.muted)
        Spacer(Modifier.height(10.dp))
        AlertConditionPicker(
            mode = confirmationMode,
            config = confirmationConfig,
            onConfig = { confirmationConfig = it },
            onMode = { confirmationMode = it },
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
                        .clip(Dossier.corner(999.dp))
                        .background(if (active) palette.bone else palette.panel)
                        .border(1.dp, if (active) palette.bone else palette.lineStrong, Dossier.corner(999.dp))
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
                    val encodedCondition = if (confirmationMode == StructureConfirmationConfig.MODE_NONE) {
                        StructureConfirmationConfig.MODE_NONE
                    } else {
                        "${StructureConfirmationConfig.MODE_MSS_1M}:${com.pricealert.dossier.alert.StructureCodec.config(confirmationConfig)}"
                    }
                    onCreate(targetText, finalNote, channel, encodedCondition) { ok, msg ->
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
                    .clip(Dossier.corner(16.dp))
                    .background(palette.panel)
                    .border(1.dp, palette.line, Dossier.corner(16.dp))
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
            .clip(Dossier.corner(10.dp))
            .border(1.dp, if (selected) palette.red else palette.lineStrong, Dossier.corner(10.dp))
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
    /** The running replay, when one owns the card: every pane follows it. */
    replay: ChartReplayState? = null,
    /** `<timeframe> REPLAY`, the label every cell carries while a replay runs. */
    replayLabel: String? = null,
    focused: Int,
    panes: List<PaneIndicatorUi>,
    style: ChartPaneStyle,
    tool: DrawingTool,
    onTool: (DrawingTool) -> Unit,
    settings: AppSettings,
    onDrawings: (String, (List<ChartDrawing>) -> List<ChartDrawing>) -> Unit,
    suppressPositionPriceLabels: Boolean = false,
    alertLine: Double? = null,
    onPlaceAlert: ((Double) -> Unit)? = null,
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
                    if (index == 0) PaneChart(
                        primary, 0, style, paneUi, tool, onTool, settings, onDrawings,
                        alertLine = alertLine, onPlaceAlert = onPlaceAlert,
                        suppressPositionPriceLabels = suppressPositionPriceLabels,
                        replayLabel = replayLabel,
                    ) else FeedPane(
                        extra.getOrNull(index - 1), index, style, paneUi, tool, onTool, settings, onDrawings,
                        suppressPositionPriceLabels = suppressPositionPriceLabels,
                        replay = replay,
                        replayLabel = replayLabel,
                    )
                }
            }
        }
    }
}

/** Indicator and chart inputs share the replay tape, never the future/live feed. */
@Composable
private fun rememberReplaySnapshot(snapshot: ChartSnapshot, replay: ChartReplayState?, primary: Boolean = false): ChartSnapshot {
    val follows = replay?.active == true && (primary || DukascopyProtocol.resolve(snapshot.symbol) == replay.symbol)
    val replayInterval = if (primary && follows && replay != null) ReplayClock.timeframeForMinutes(replay.timeframe).value else snapshot.interval
    val bars by produceState(emptyList<Candle>(), replay?.candles, replay?.sessionStartMs, replayInterval, follows) {
        value = emptyList()
        value = if (follows && replay != null) withContext(Dispatchers.IO) {
            runCatching { replay.candlesAt(ReplayClock.minutesForInterval(replayInterval)) }.getOrDefault(emptyList())
        } else emptyList()
    }
    return if (follows) snapshot.copy(candles = bars, interval = replayInterval, status = "Replay", loading = false, failed = false) else snapshot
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
    suppressPositionPriceLabels: Boolean = false,
    replay: ChartReplayState? = null,
    replayLabel: String? = null,
) {
    if (feed == null) {
        Spacer(Modifier.weight(1f))
        return
    }
    val snapshot by feed.state.collectAsStateCompat()
    // A pane is another timeframe of the same instrument, so while a replay owns
    // the card it must show the same moment: the replay's own tape aggregated to
    // this pane's interval, ending at the revealed bar. It used to keep its live
    // feed — one chart from 2009 next to three from today — and a pane that had
    // not loaded yet sat on "Requesting candles…" while the replay ran beside it.
    val replaying = replay != null && replay.active
    val follows = replaying && replay != null &&
        DukascopyProtocol.resolve(snapshot.symbol) == replay.symbol
    val shown = rememberReplaySnapshot(snapshot, replay)
    PaneChart(
        shown, index, style, paneUi, tool, onTool, settings, onDrawings,
        suppressPositionPriceLabels = suppressPositionPriceLabels,
        replayLabel = if (follows) "${intervalLabel(snapshot.interval)} REPLAY" else null,
        displaySymbol = if (follows && replay != null) "DUKASCOPY:${replay.symbol}" else snapshot.symbol,
    )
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
    suppressPositionPriceLabels: Boolean = false,
    alertLine: Double? = null,
    onPlaceAlert: ((Double) -> Unit)? = null,
    /** Non-null while this cell shows revealed history instead of the live feed. */
    replayLabel: String? = null,
    displaySymbol: String = snapshot.symbol,
) {
    val palette = Dossier.colors
    val focused = index == style.focused
    // Per-pane drawing state: each pane has its own key `SYMBOL|*` and its own selection.
    val drawingKey = ChartDrawings.key(snapshot.symbol, snapshot.interval)
    val drawings = if (settings != null) remember(settings.chartDrawings, drawingKey) { ChartDrawings.decode(settings.chartDrawings, drawingKey) } else emptyList()
    var selectedDrawingId by remember(drawingKey) { mutableStateOf<String?>(null) }
    var selectedDrawingIds by remember(drawingKey) { mutableStateOf<Set<String>>(emptySet()) }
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
            .clip(Dossier.corner(6.dp))
            .border(
                width = 1.dp,
                color = if (focused) palette.red else palette.line,
                shape = Dossier.corner(6.dp),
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
            onSelectDrawing = selectDrawing,
            onToggleSelection = toggleSelection,
            onUpdateDrawing = updateDrawing,
            onUpdateDrawingGroup = updateDrawingGroup,
            symbol = displaySymbol,
            // "1M REPLAY" and no live countdown: these are closed history bars.
            timeframeLabel = replayLabel ?: intervalLabel(snapshot.interval),
            intervalMs = if (replayLabel != null) 0L else intervalMillis(snapshot.interval),
            barReveal = replayLabel != null,
            loading = replayLabel == null && snapshot.loading,
            skinId = style.skinId,
            backgroundColor = style.background,
            suppressPositionPriceLabels = suppressPositionPriceLabels,
            alertLine = alertLine, onPlaceAlert = onPlaceAlert,
        )
        Text(
            "${displaySymbol.ifBlank { "—" }} · ${intervalLabel(snapshot.interval)}" +
                if (replayLabel != null) " · REPLAY" else "",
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

private val NOTE_POSITION_VALUES = setOf(
    "top-left", "top-center", "top-right", "middle-left", "middle-center", "middle-right",
    "bottom-left", "bottom-center", "bottom-right",
)
private val NOTE_POSITION_OPTIONS = NOTE_POSITION_VALUES.map { it.split('-').joinToString(" ") { part -> part.uppercase() } }
private fun notePositionLabel(value: String): String = ChartDrawings.notePosition(value).split('-').joinToString(" ") { it.uppercase() }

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

private fun dashPickerLabel(dash: List<Float>): String = when {
    dash.isEmpty() -> "SOLID"
    dash.first() >= 4f -> "DASHED"
    else -> "DOTTED"
}

private fun widthPickerLabel(width: Float): String =
    if (width % 1f == 0f) "${width.toInt()}px" else "${width}px"

private fun midLinePickerLabel(midLine: String?): String = when (midLine) {
    "solid" -> "SOLID"
    "dash" -> "DASHED"
    "dot" -> "DOTTED"
    else -> "OFF"
}

private fun channelPickerLabel(drawing: ChartDrawing): String = when (channelLabel(drawing)) {
    "CH 25%" -> "CH 25%"
    "CH 50%" -> "CH 50%"
    "CH 100%" -> "CH 100%"
    "CH 150%" -> "CH 150%"
    else -> "CH 50%"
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
