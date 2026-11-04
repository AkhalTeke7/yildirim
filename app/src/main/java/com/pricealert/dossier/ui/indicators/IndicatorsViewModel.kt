package com.pricealert.dossier.ui.indicators

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.pricealert.dossier.PriceAlertApp
import com.pricealert.dossier.data.db.ChartIndicatorEntity
import com.pricealert.dossier.data.db.IndicatorScriptEntity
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

    private var symbol: String = ""
    private var interval: String = ""
    private var candles: List<Candle> = emptyList()
    private var expandedDashboards: Set<String> = emptySet()
    private val cache = HashMap<String, String>()
    private var recomputeJob: Job? = null
    private var recomputePending = false
    private var collectJob: Job? = null

    init {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { runCatching { store.seedBuiltIns() } }
            store.observeLibrary().collect { _library.value = it }
        }
    }

    fun bindChart(newSymbol: String, newInterval: String) {
        if (newSymbol == symbol && newInterval == interval) return
        symbol = newSymbol
        interval = newInterval
        collectJob?.cancel()
        recomputeJob?.cancel()
        recomputeJob = null
        recomputePending = false
        cache.clear()
        _attached.value = emptyList()
        _runtimes.value = emptyList()
        candles = emptyList()
        collectJob = viewModelScope.launch {
            withContext(Dispatchers.IO) {
                store.seedBuiltIns()
                store.prepareScope(newSymbol, newInterval)
            }
            store.observeChart(newSymbol, newInterval).collect { items ->
                _attached.value = items
                scheduleRecompute()
            }
        }
    }

    fun setDashboardExpanded(id: String, expanded: Boolean) {
        expandedDashboards = if (expanded) expandedDashboards + id else expandedDashboards - id
        scheduleRecompute()
    }

    fun setCandles(list: List<Candle>) {
        if (list == candles) return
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
        withContext(Dispatchers.IO) { store.attach(script, symbol, interval) }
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
