package com.pricealert.dossier.ui.indicators

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.pricealert.dossier.PriceAlertApp
import com.pricealert.dossier.data.db.ChartIndicatorEntity
import com.pricealert.dossier.data.db.IndicatorScriptEntity
import com.pricealert.dossier.data.indicators.HiddenIndicators
import com.pricealert.dossier.data.indicators.IndicatorSettings
import com.pricealert.dossier.data.local.Candle
import com.pricealert.dossier.pine.PineBar
import com.pricealert.dossier.pine.PineDrawings
import com.pricealert.dossier.pine.PineEngine
import com.pricealert.dossier.pine.PineError
import com.pricealert.dossier.pine.PineInputSpec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** One attached indicator plus the result of its last run. */
data class IndicatorRuntime(
    val attachment: ChartIndicatorEntity,
    val inputs: List<PineInputSpec> = emptyList(),
    val drawings: PineDrawings = PineDrawings(),
    val overlay: Boolean = true,
    val title: String = "",
    val errorLine: Int = 0,
    val errorColumn: Int = 0,
    val errorMessage: String = "",
    val errorHint: String = "",
    val warnings: List<String> = emptyList(),
    val version: Int = 0,
    val running: Boolean = false,
) {
    val hasError: Boolean get() = errorMessage.isNotBlank()

    internal fun asLayer(): IndicatorLayer = IndicatorLayer(
        id = attachment.id,
        title = title.ifBlank { attachment.title },
        overlay = overlay,
        visible = attachment.visible,
        drawings = drawings,
        error = if (hasError) errorMessage else warnings.firstOrNull { it.startsWith("Order Blocks:") },
    )
}

class IndicatorsViewModel(app: Application) : AndroidViewModel(app) {

    private val container = app as PriceAlertApp
    private val store = container.indicators

    private val _library = MutableStateFlow<List<IndicatorScriptEntity>>(emptyList())
    val library: StateFlow<List<IndicatorScriptEntity>> = _library.asStateFlow()

    private val _attached = MutableStateFlow<List<ChartIndicatorEntity>>(emptyList())
    val attached: StateFlow<List<ChartIndicatorEntity>> = _attached.asStateFlow()

    private val _runtimes = MutableStateFlow<List<IndicatorRuntime>>(emptyList())
    val runtimes: StateFlow<List<IndicatorRuntime>> = _runtimes.asStateFlow()

    private val _status = MutableStateFlow("")
    val status: StateFlow<String> = _status.asStateFlow()

    /**
     * Attachment ids the trader switched off on the chart bound right now.
     * Persisted in settings, so leaving the tab and coming back keeps the choice;
     * an id stays hidden only for its own `symbol|interval`.
     */
    private val _hidden = MutableStateFlow<Set<String>>(emptySet())
    val hidden: StateFlow<Set<String>> = _hidden.asStateFlow()

    private var symbol: String = ""
    private var interval: String = ""
    private var candles: List<Candle> = emptyList()
    private var expandedDashboards: Set<String> = emptySet()
    private val cache = HashMap<String, String>()
    private var paneIndex: Int = 0
    private var recomputeJob: Job? = null
    private var recomputePending = false
    private var collectJob: Job? = null

    init {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { runCatching { store.seedBuiltIns() } }
            store.observeLibrary().collect { _library.value = it }
        }
    }

    fun bindChart(newSymbol: String, newInterval: String, newPaneIndex: Int = 0) {
        if (newSymbol.isBlank() || newInterval.isBlank()) {
            unbind()
            return
        }
        if (newSymbol == symbol && newInterval == interval && newPaneIndex == paneIndex) return
        require(newPaneIndex in 0..8)
        paneIndex = newPaneIndex
        symbol = newSymbol
        interval = newInterval
        collectJob?.cancel()
        recomputeJob?.cancel()
        recomputeJob = null
        recomputePending = false
        cache.clear()
        _attached.value = emptyList()
        _runtimes.value = emptyList()
        _hidden.value = emptySet()
        candles = emptyList()
        collectJob = viewModelScope.launch {
            withContext(Dispatchers.IO) {
                store.seedBuiltIns()
                store.prepareScope(newSymbol, newInterval, newPaneIndex)
            }
            store.observeChart(newSymbol, newInterval, newPaneIndex).collect { items ->
                _attached.value = items
                refreshHidden()
                scheduleRecompute()
            }
        }
    }

    /**
     * Stop following a chart when its pane leaves the screen. A pane's view
     * model is keyed by pane index, so it survives a layout change; without
     * this it would keep a Room collector and a stale attachment list alive for
     * a chart nobody can see.
     */
    fun unbind() {
        collectJob?.cancel()
        recomputeJob?.cancel()
        collectJob = null
        recomputeJob = null
        recomputePending = false
        cache.clear()
        symbol = ""
        interval = ""
        candles = emptyList()
        expandedDashboards = emptySet()
        _attached.value = emptyList()
        _runtimes.value = emptyList()
        _hidden.value = emptySet()
    }

    fun setDashboardExpanded(id: String, expanded: Boolean) {
        expandedDashboards = if (expanded) expandedDashboards + id else expandedDashboards - id
        scheduleRecompute()
    }

    private var candleSource = "live"
    fun setCandles(list: List<Candle>, source: String = "live") {
        val reset = source != candleSource || (list.lastOrNull()?.time ?: Long.MAX_VALUE) < (candles.lastOrNull()?.time ?: Long.MIN_VALUE)
        if (reset) {
            // Never leave today's (or a later replay cursor's) drawings on history.
            recomputeJob?.cancel()
            recomputeJob = null
            cache.clear()
            _runtimes.value = emptyList()
        }
        candleSource = source
        if (list == candles && !reset) return
        candles = list
        scheduleRecompute()
    }

    private fun scheduleRecompute() {
        recomputePending = true
        if (recomputeJob?.isActive == true) return
        recomputeJob = viewModelScope.launch {
            while (recomputePending) {
                delay(140)
                recomputePending = false
                recompute()
            }
        }
    }

    /**
     * Runs every visible indicator off the main thread. Results are cached on
     * (code, settings, candle data and current chart) so a quote tick that does not
     * change the candles never re-executes a script.
     */
    private suspend fun recompute() {
        val items = _attached.value
        val currentInterval = interval
        val currentSymbol = symbol
        if (items.isEmpty()) {
            _runtimes.value = emptyList()
            return
        }
        val bars = candles.mapIndexed { index, it ->
            PineBar(
                time = it.time,
                open = it.open,
                high = it.high,
                low = it.low,
                close = it.close,
                volume = it.volume,
                confirmed = index < candles.lastIndex,
            )
        }
        val results = items.map { item ->
            val settings = IndicatorSettings.decode(item.settingsJson)
            val dashboardInput = _runtimes.value.firstOrNull { it.attachment.id == item.id }
                ?.inputs?.firstOrNull { it.title == "Show Order Blocks Table" }
            val effectiveSettings = if (item.id in expandedDashboards && dashboardInput != null)
                settings + (dashboardInput.id to "true") else settings
            val key = listOf(
                item.code.hashCode().toString(),
                item.settingsJson,
                effectiveSettings.toString(),
                bars.size.toString(),
                bars.hashCode().toString(),
                currentInterval,
                currentSymbol,
            ).joinToString("|")
            if (cache[item.id] == key && _runtimes.value.any { it.attachment.id == item.id }) {
                val previous = _runtimes.value.first { it.attachment.id == item.id }
                return@map previous.copy(attachment = item)
            }
            val code = store.executionCode(item.code)
            val outcome = withContext(Dispatchers.Default) {
                PineEngine.execute(code, bars, store.executionSettings(item.code, effectiveSettings), currentInterval, currentSymbol)
            }
            cache[item.id] = key
            val result = outcome.result
            if (outcome.error != null) {
                IndicatorRuntime(
                    attachment = item,
                    inputs = outcome.inputSpecs,
                    overlay = item.overlay,
                    title = item.title,
                    errorLine = outcome.error.line,
                    errorColumn = outcome.error.column,
                    errorMessage = outcome.error.message ?: "Unknown error",
                    errorHint = outcome.error.hint ?: "",
                    version = outcome.version,
                )
            } else {
                IndicatorRuntime(
                    attachment = item,
                    inputs = result?.inputs ?: emptyList(),
                    drawings = result?.drawings ?: PineDrawings(),
                    overlay = result?.overlay ?: item.overlay,
                    title = result?.title ?: item.title,
                    warnings = (result?.warnings ?: emptyList()) + store.executionNotices(
                        item.code, code, currentInterval, bars.size,
                        result?.drawings?.boxes?.count { it.text.contains(" OB ") } ?: 0),
                    version = outcome.version,
                )
            }
        }
        _runtimes.value = results
    }

    // ------------------------------------------------------------------ actions

    fun attach(script: IndicatorScriptEntity) = viewModelScope.launch {
        if (symbol.isBlank()) return@launch
        withContext(Dispatchers.IO) { store.attach(script, symbol, interval, paneIndex = paneIndex) }
        _status.value = "${script.name} added"
    }

    fun attachCode(name: String, code: String, saveToLibrary: Boolean) = viewModelScope.launch {
        if (symbol.isBlank()) return@launch
        val script = withContext(Dispatchers.IO) {
            if (saveToLibrary) store.saveScript(name, code) else null
        }
        withContext(Dispatchers.IO) {
            store.attachCode(
                code = code,
                title = script?.name ?: name.ifBlank { "Custom indicator" },
                scriptId = script?.id,
                symbol = symbol,
                interval = interval,
                paneIndex = paneIndex,
            )
        }
        _status.value = "Added to chart"
    }

    fun detach(item: ChartIndicatorEntity) = viewModelScope.launch {
        withContext(Dispatchers.IO) { store.detach(item.id) }
        cache.remove(item.id)
        _status.value = "${item.title} removed from chart"
    }

    fun setVisible(item: ChartIndicatorEntity, visible: Boolean) = viewModelScope.launch {
        withContext(Dispatchers.IO) { store.setVisible(item, visible) }
    }

    /**
     * Eyes on the chart: hide or show one attachment for the bound chart only.
     * Deliberately separate from [setVisible] — detaching and hiding are different
     * decisions, and the phone's quick list promises that hiding changes nothing
     * about saved settings.
     */
    fun setHidden(id: String, hidden: Boolean) = viewModelScope.launch {
        val current = _hidden.value
        if (hidden == (id in current)) return@launch
        _hidden.value = if (hidden) current + id else current - id
        withContext(Dispatchers.IO) {
            val scopeSymbol = symbol.ifBlank { return@withContext }
            val scopeInterval = interval.ifBlank { return@withContext }
            // The read-modify-write happens inside the store's transaction, so two
            // quick taps (or the dashboard writing at the same time) cannot drop
            // one of the two choices.
            container.settings.setIndicatorHidden(scopeSymbol, scopeInterval, id, hidden)
        }
    }

    /** Reads the stored set for the bound chart; called whenever attachments change. */
    fun refreshHidden() {
        val scopeSymbol = symbol
        val scopeInterval = interval
        if (scopeSymbol.isBlank() || scopeInterval.isBlank()) { _hidden.value = emptySet(); return }
        viewModelScope.launch {
            val stored = withContext(Dispatchers.IO) {
                HiddenIndicators.idsFor(container.settings.settings.first().hiddenIndicators, scopeSymbol, scopeInterval)
            }
            // The chart may have been re-bound while the read was in flight.
            if (scopeSymbol != symbol || scopeInterval != interval) return@launch
            // Drop ids that are no longer attached, so a stale entry cannot hide a
            // re-attached indicator the trader expects to see.
            val live = _attached.value.map { it.id }.toSet()
            _hidden.value = if (live.isEmpty()) stored else stored intersect live
        }
    }

    /** Declarations for the settings screen, even while the live feed is loading. */
    suspend fun inputSpecs(item: ChartIndicatorEntity): List<PineInputSpec> = withContext(Dispatchers.Default) {
        PineEngine.collectInputs(store.executionCode(item.code))
    }

    fun updateSettings(item: ChartIndicatorEntity, settings: Map<String, String>) = viewModelScope.launch {
        cache.remove(item.id)
        withContext(Dispatchers.IO) { store.updateSettings(item, settings) }
    }

    fun updateCode(item: ChartIndicatorEntity, code: String) = viewModelScope.launch {
        cache.remove(item.id)
        withContext(Dispatchers.IO) { store.updateAttachmentCode(item, code) }
        _status.value = "Code updated for ${item.title}"
    }

    /** Rewrites the code of an existing chart attachment in place. */
    fun updateCodeById(id: String, code: String) = viewModelScope.launch {
        cache.remove(id)
        withContext(Dispatchers.IO) { store.updateAttachmentCodeById(id, code) }
        _status.value = "Code updated"
    }

    fun saveToLibrary(name: String, code: String, id: String? = null, onDone: (IndicatorScriptEntity) -> Unit = {}) =
        viewModelScope.launch {
            val saved = withContext(Dispatchers.IO) { store.saveScript(name, code, id) }
            _status.value = "${saved.name} saved to library"
            onDone(saved)
        }

    fun deleteScript(script: IndicatorScriptEntity) = viewModelScope.launch {
        withContext(Dispatchers.IO) { store.deleteScript(script.id) }
        _status.value = "${script.name} deleted from library (charts keep their copy)"
    }

    fun clearStatus() { _status.value = "" }

    /** Validates a snippet without attaching it, for the editor's "Check" button. */
    suspend fun validate(code: String): PineError? = withContext(Dispatchers.Default) {
        val sample = candles.takeLast(120)
        val bars = sample.mapIndexed { index, candle ->
            PineBar(candle.time, candle.open, candle.high, candle.low, candle.close, candle.volume, index < sample.lastIndex)
        }
        PineEngine.execute(code, bars, emptyMap(), interval.ifBlank { "5" }, symbol.ifBlank { "TEST" }).error
    }
}
