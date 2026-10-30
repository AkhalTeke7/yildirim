package com.pricealert.dossier.ui.news

import android.app.Application
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
<<<<<<< HEAD
=======
import androidx.compose.foundation.Canvas
>>>>>>> f78e222c67aeb09e84429e3f5b0ab5e2be289ddb
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
<<<<<<< HEAD
=======
import androidx.compose.foundation.layout.ColumnScope
>>>>>>> f78e222c67aeb09e84429e3f5b0ab5e2be289ddb
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
<<<<<<< HEAD
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
=======
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
>>>>>>> f78e222c67aeb09e84429e3f5b0ab5e2be289ddb
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
<<<<<<< HEAD
=======
import androidx.compose.runtime.LaunchedEffect
>>>>>>> f78e222c67aeb09e84429e3f5b0ab5e2be289ddb
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
<<<<<<< HEAD
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
=======
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
>>>>>>> f78e222c67aeb09e84429e3f5b0ab5e2be289ddb
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.pricealert.dossier.PriceAlertApp
import com.pricealert.dossier.data.EconEvent
<<<<<<< HEAD
import com.pricealert.dossier.ui.components.ButtonVariant
import com.pricealert.dossier.ui.components.DossierButton
import com.pricealert.dossier.ui.components.DossierCard
import com.pricealert.dossier.ui.components.DossierTextField
=======
import com.pricealert.dossier.data.normalizeNumber
>>>>>>> f78e222c67aeb09e84429e3f5b0ab5e2be289ddb
import com.pricealert.dossier.ui.components.FadeUp
import com.pricealert.dossier.ui.components.MonoLabel
import com.pricealert.dossier.ui.components.SectionLabel
import com.pricealert.dossier.ui.theme.Dossier
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
<<<<<<< HEAD
=======
import java.net.SocketTimeoutException
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
>>>>>>> f78e222c67aeb09e84429e3f5b0ab5e2be289ddb
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
<<<<<<< HEAD
import java.net.SocketTimeoutException
=======
>>>>>>> f78e222c67aeb09e84429e3f5b0ab5e2be289ddb
import java.util.TimeZone

private const val COUNTRIES = "AR,AU,BR,CA,CN,FR,DE,IN,ID,IT,JP,KR,MX,RU,SA,ZA,TR,GB,US,ERL"

<<<<<<< HEAD
=======
/** Cache schema version — bumped so previously stored rows with bad dates are dropped. */
private const val CACHE_VERSION = "v2"

>>>>>>> f78e222c67aeb09e84429e3f5b0ab5e2be289ddb
class NewsViewModel(app: Application) : AndroidViewModel(app) {
    private val container = app as PriceAlertApp
    private val cache = app.getSharedPreferences("news_events_cache", Context.MODE_PRIVATE)

    private val _events = MutableStateFlow<List<EconEvent>>(emptyList())
    val events: StateFlow<List<EconEvent>> = _events.asStateFlow()

    private val _loading = MutableStateFlow(false)
    val loading = _loading.asStateFlow()

    private val _error = MutableStateFlow<String?>(null)
    val error = _error.asStateFlow()

<<<<<<< HEAD
    val rangeLabel: String
        get() {
            val (from, to) = eventRange()
=======
    val timeZoneLabel: String get() = TimeZone.getDefault().id

    val rangeLabel: String
        get() {
            val (from, to) = currentWeekRange()
>>>>>>> f78e222c67aeb09e84429e3f5b0ab5e2be289ddb
            val startFmt = SimpleDateFormat("MMM d", Locale.ENGLISH)
            val endFmt = SimpleDateFormat("MMM d, yyyy", Locale.ENGLISH)
            return "${startFmt.format(Date(from))} – ${endFmt.format(Date(to - 1L))}"
        }

    init {
        _events.value = readCachedEvents()
        load()
    }

<<<<<<< HEAD
    private fun cacheKey(): String = "week_${eventRange().first}"
=======
    private fun cacheKey(): String = "${CACHE_VERSION}_week_${currentWeekRange().first}"
>>>>>>> f78e222c67aeb09e84429e3f5b0ab5e2be289ddb

    private fun readCachedEvents(): List<EconEvent> = runCatching {
        val rows = JSONArray(cache.getString(cacheKey(), null) ?: "[]")
        (0 until rows.length()).mapNotNull { index ->
            runCatching {
                val row = rows.getJSONObject(index)
                EconEvent(
                    id = row.optString("id"),
                    title = row.optString("title"),
                    country = row.optString("country"),
                    time = row.optLong("time"),
                    importance = row.optInt("importance"),
                    actual = row.optString("actual"),
                    forecast = row.optString("forecast"),
                    previous = row.optString("previous"),
                    unit = row.optString("unit"),
                    period = row.optString("period"),
                )
            }.getOrNull()
        }.sortedBy { it.time }
    }.getOrDefault(emptyList())

    private fun saveCachedEvents(events: List<EconEvent>) {
        val rows = JSONArray()
        events.forEach { event ->
            rows.put(JSONObject()
                .put("id", event.id)
                .put("title", event.title)
                .put("country", event.country)
                .put("time", event.time)
                .put("importance", event.importance)
                .put("actual", event.actual)
                .put("forecast", event.forecast)
                .put("previous", event.previous)
                .put("unit", event.unit)
                .put("period", event.period))
        }
        cache.edit().putString(cacheKey(), rows.toString()).apply()
    }

    fun load() = viewModelScope.launch {
        _loading.value = true
        _error.value = null
<<<<<<< HEAD
        val (from, to) = eventRange()
=======
        val (from, to) = currentWeekRange()
>>>>>>> f78e222c67aeb09e84429e3f5b0ab5e2be289ddb
        val iso = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        try {
            val freshEvents = container.eventsApi.fetchEvents(
                iso.format(Date(from)), iso.format(Date(to)), COUNTRIES,
            )
<<<<<<< HEAD
            _events.value = freshEvents
            saveCachedEvents(freshEvents)
=======
            // Calendar feeds are rarely perfectly ordered — own the ordering here.
            val ordered = freshEvents
                .filter { it.time in from until to }
                .sortedBy { it.time }
            _events.value = ordered
            saveCachedEvents(ordered)
>>>>>>> f78e222c67aeb09e84429e3f5b0ab5e2be289ddb
        } catch (e: Exception) {
            val reason = if (e is SocketTimeoutException) {
                "TradingView's economic calendar timed out. Check the device network/proxy and retry, or open the TradingView calendar below."
            } else {
                e.message ?: "Could not load events — check your connection"
            }
            _error.value = if (_events.value.isNotEmpty()) "$reason Showing saved events below." else reason
        } finally {
            _loading.value = false
        }
    }
<<<<<<< HEAD

    private fun eventRange(): Pair<Long, Long> = currentWeekRange()
}

private enum class ImpFilter(val label: String) { ALL("All"), HIGH("High"), MEDIUM("Medium+") }
=======
}

enum class ImpFilter(val label: String) { ALL("All"), HIGH("High"), MEDIUM("Medium+") }
>>>>>>> f78e222c67aeb09e84429e3f5b0ab5e2be289ddb

/** Matches the canonical site: Monday 00:00 through the next Monday, in local time. */
private fun currentWeekRange(): Pair<Long, Long> {
    val monday = Calendar.getInstance().apply {
        set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        add(Calendar.DAY_OF_MONTH, -((get(Calendar.DAY_OF_WEEK) + 5) % 7))
    }
    val from = monday.timeInMillis
    monday.add(Calendar.DAY_OF_MONTH, 7)
    return from to monday.timeInMillis
}

<<<<<<< HEAD
private fun currentWeekdays(): List<Long> {
    val (from, _) = currentWeekRange()
    val day = Calendar.getInstance().apply { timeInMillis = from }
    return (0 until 5).map {
        day.timeInMillis.also { day.add(Calendar.DAY_OF_MONTH, 1) }
    }
}

private fun dayId(time: Long): String = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(time))

private fun countryLabel(code: String): String {
    val normalized = code.uppercase(Locale.ROOT)
=======
/** Monday..Friday local midnights of the current week, strictly in calendar order. */
private fun weekdayMidnights(): List<Long> {
    val (from, _) = currentWeekRange()
    val day = Calendar.getInstance().apply { timeInMillis = from }
    val days = ArrayList<Long>(5)
    repeat(5) {
        days += day.timeInMillis
        day.add(Calendar.DAY_OF_MONTH, 1)
    }
    return days
}

/** Local-time yyyy-MM-dd bucket key, so a weekday never crosses over at UTC midnight. */
private fun localDayId(time: Long): String =
    SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(time))

private data class NewsDay(
    val key: String,
    val midnight: Long,
    val isToday: Boolean,
    val events: List<EconEvent>,
)

private fun buildDays(events: List<EconEvent>): List<NewsDay> {
    val grouped = events.groupBy { localDayId(it.time) }
    val todayKey = localDayId(System.currentTimeMillis())
    return weekdayMidnights().map { midnight ->
        val key = localDayId(midnight)
        NewsDay(
            key = key,
            midnight = midnight,
            isToday = key == todayKey,
            events = grouped[key].orEmpty().sortedBy { it.time },
        )
    }
}

private fun countryLabel(code: String): String {
    val normalized = code.uppercase(Locale.ROOT)
    if (normalized.isBlank()) return "—"
>>>>>>> f78e222c67aeb09e84429e3f5b0ab5e2be289ddb
    val flagCode = if (normalized == "ERL") "EU" else normalized
    val flag = if (flagCode.length == 2 && flagCode.all { it in 'A'..'Z' }) {
        flagCode.map { String(Character.toChars(0x1F1E6 + it.code - 'A'.code)) }.joinToString("")
    } else ""
    return listOf(flag, if (normalized == "ERL") "EU" else normalized).filter(String::isNotBlank).joinToString(" ")
}

@Composable
fun NewsScreen(viewModel: NewsViewModel = androidx.lifecycle.viewmodel.compose.viewModel()) {
    val palette = Dossier.colors
    val context = LocalContext.current
<<<<<<< HEAD
    val events by viewModel.events.collectAsStateLifecycle()
    val loading by viewModel.loading.collectAsStateLifecycle()
    val error by viewModel.error.collectAsStateLifecycle()
    val errorMessage = error
=======
    val events by viewModel.events.collectAsState()
    val loading by viewModel.loading.collectAsState()
    val error by viewModel.error.collectAsState()
>>>>>>> f78e222c67aeb09e84429e3f5b0ab5e2be289ddb

    var filter by remember { mutableStateOf(ImpFilter.ALL) }
    var country by remember { mutableStateOf("All") }

    val countries = remember(events) {
        listOf("All") + events.map { it.country }.filter { it.isNotBlank() }.distinct().sorted()
    }
<<<<<<< HEAD
    val filtered = events.asSequence()
        .filter { event ->
=======
    val filtered = remember(events, filter, country) {
        events.filter { event ->
>>>>>>> f78e222c67aeb09e84429e3f5b0ab5e2be289ddb
            val matchesImportance = when (filter) {
                ImpFilter.ALL -> true
                ImpFilter.HIGH -> event.importance >= 1
                ImpFilter.MEDIUM -> event.importance >= 0
            }
            matchesImportance && (country == "All" || event.country == country)
<<<<<<< HEAD
        }
        .sortedBy { it.time }
        .toList()
    val grouped = filtered.groupBy { dayId(it.time) }
    val todayKey = remember { dayId(System.currentTimeMillis()) }
    val weekDays = remember(todayKey) {
        currentWeekdays().sortedBy { if (dayId(it) == todayKey) 0 else 1 }
=======
        }.sortedBy { it.time }
    }
    val days = remember(filtered) { buildDays(filtered) }
    // Like the site: drop a country filter whose code vanished from the payload.
    LaunchedEffect(countries) {
        if (country != "All" && country !in countries) country = "All"
    }
    val eventCount = filtered.size
    val subtitle = "$eventCount event${if (eventCount == 1) "" else "s"}" +
        " · times in ${viewModel.timeZoneLabel}" +
        if (error != null && events.isNotEmpty()) " · saved copy" else ""

    val statusText = when {
        loading -> "Loading events…"
        error != null -> error
        filtered.isEmpty() && !loading -> "No events scheduled for the rest of this week — check again Monday or set the filter to All."
        else -> null
>>>>>>> f78e222c67aeb09e84429e3f5b0ab5e2be289ddb
    }

    LazyColumn(
        Modifier.fillMaxSize().padding(horizontal = 16.dp),
<<<<<<< HEAD
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            SectionLabel(rune = "𐱅", text = "Weekly Events")
            DossierCard(Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        MonoLabel("01 // Week")
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "This week",
                            fontFamily = Dossier.fonts.fraunces,
                            fontSize = 22.sp,
                            color = palette.bone,
                        )
                        Text(
                            viewModel.rangeLabel,
                            fontFamily = Dossier.fonts.jetbrainsMono,
                            fontSize = 10.5.sp,
                            color = palette.muted,
                        )
                        Text(
                            "${events.size} event${if (events.size == 1) "" else "s"} · times in ${TimeZone.getDefault().id}${if (errorMessage != null && events.isNotEmpty()) " · SAVED COPY" else ""}",
                            fontFamily = Dossier.fonts.jetbrainsMono,
                            fontSize = 9.sp,
                            color = palette.dim,
                        )
                    }
                    val spin = rememberInfiniteTransition(label = "spin")
                    val angle by spin.animateFloat(
                        initialValue = 0f, targetValue = 360f,
                        animationSpec = infiniteRepeatable(tween(700, easing = LinearEasing), RepeatMode.Restart),
                        label = "rot",
                    )
                    Box(
                        Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .border(1.dp, palette.lineStrong, RoundedCornerShape(999.dp))
                            .clickable(enabled = !loading) { viewModel.load() }
                            .padding(9.dp),
                    ) {
                        Icon(
                            Icons.Filled.Refresh, null,
                            tint = palette.muted,
                            modifier = Modifier.size(17.dp).graphicsLayer {
                                rotationZ = if (loading) angle else 0f
                            },
                        )
                    }
                }
                Spacer(Modifier.height(14.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    ImpFilter.entries.forEach { f ->
                        FilterChip(f.label, f == filter) { filter = f }
                    }
                    Spacer(Modifier.weight(1f))
                    CountryChip(country, countries) { country = it }
                }
            }
        }

        if (errorMessage != null) {
            item {
                DossierCard(Modifier.fillMaxWidth()) {
                    MonoLabel(
                        if (events.isNotEmpty()) "REFRESH FAILED · SHOWING SAVED EVENTS" else "TRADINGVIEW EVENT FEED UNAVAILABLE",
                        palette.red,
                    )
                    Spacer(Modifier.height(7.dp))
                    Text(errorMessage, fontFamily = Dossier.fonts.inter, fontSize = 12.sp, color = palette.muted)
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        DossierButton("Retry", { viewModel.load() }, variant = ButtonVariant.GHOST,
                            modifier = Modifier.weight(1f), enabled = !loading)
                        DossierButton("Open calendar", {
                            runCatching {
                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.tradingview.com/economic-calendar/")))
                            }
                        }, modifier = Modifier.weight(1f))
                    }
                }
            }
        }

        if ((!loading || events.isNotEmpty()) && (errorMessage == null || events.isNotEmpty())) {
            weekDays.forEachIndexed { index, day ->
                val key = dayId(day)
                val label = SimpleDateFormat("EEEE · MMM d", Locale.ENGLISH).format(Date(day)).uppercase(Locale.ROOT)
                item(key = "h$key") {
                    Spacer(Modifier.height(6.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        MonoLabel("${(index + 1).toString().padStart(2, '0')} // $label", palette.red)
                        if (key == todayKey) {
                            Spacer(Modifier.width(8.dp))
                            MonoLabel("TODAY", palette.bone)
                        }
                    }
                    Box(Modifier.height(1.dp).fillMaxWidth().background(palette.line))
                }
                val dayEvents = grouped[key].orEmpty()
                if (dayEvents.isEmpty()) {
                    item(key = "empty$key") { EmptyHint(noEventsMessage(filter, country)) }
                } else {
                    items(dayEvents, key = { it.id + it.time }) { event ->
                        FadeUp { EventRow(event) }
                    }
                }
            }
        }
        item { Spacer(Modifier.height(12.dp)) }
=======
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item(key = "label") {
            SectionLabel(rune = "𐱅", text = "Weekly Events")
        }

        item(key = "toolbar") {
            WeekToolbar(
                rangeLabel = viewModel.rangeLabel,
                subtitle = subtitle,
                filter = filter,
                onFilter = { filter = it },
                country = country,
                countries = countries,
                onCountry = { country = it },
                loading = loading,
                onReload = { viewModel.load() },
            )
        }

        if (statusText != null) {
            item(key = "status") {
                StatusBox(
                    text = statusText,
                    isError = error != null,
                    onRetry = { viewModel.load() },
                    onOpenCalendar = {
                        runCatching {
                            context.startActivity(
                                Intent(Intent.ACTION_VIEW, Uri.parse("https://www.tradingview.com/economic-calendar/")),
                            )
                        }
                    },
                )
            }
        }

        itemsIndexed(days, key = { _, day -> "day-${day.key}" }) { index, day ->
            FadeUp { DayCard(number = index + 2, day = day, filter = filter, country = country) }
        }

        item(key = "tail") { Spacer(Modifier.height(10.dp)) }
    }
}

/** The site's `.card`: hairline panel, corner brackets, mono head tag + orkhon glyph. */
@Composable
private fun NewsCard(
    modifier: Modifier = Modifier,
    headTag: String? = null,
    glyph: String? = null,
    glyphColor: Color = Dossier.colors.dim,
    content: @Composable ColumnScope.() -> Unit,
) {
    val palette = Dossier.colors
    Box(modifier.fillMaxWidth()) {
        Column(
            Modifier
                .fillMaxWidth()
                .background(palette.panel)
                .border(1.dp, palette.line)
                .padding(16.dp),
            content = {
                if (headTag != null || glyph != null) {
                    Row(verticalAlignment = Alignment.Top) {
                        if (headTag != null) MonoLabel(headTag, palette.muted)
                        Spacer(Modifier.weight(1f))
                        if (glyph != null) {
                            Text(
                                glyph,
                                fontFamily = Dossier.fonts.orkhon,
                                fontSize = 26.sp,
                                lineHeight = 26.sp,
                                color = glyphColor,
                            )
                        }
                    }
                    Spacer(Modifier.height(13.dp))
                }
                content()
            },
        )
        CornerBrackets(palette.bone)
>>>>>>> f78e222c67aeb09e84429e3f5b0ab5e2be289ddb
    }
}

@Composable
<<<<<<< HEAD
private fun FilterChip(text: String, active: Boolean, onClick: () -> Unit) {
    val palette = Dossier.colors
    Box(
        Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(if (active) palette.bone else palette.panel)
            .border(
                1.dp,
                if (active) palette.bone else palette.lineStrong,
                RoundedCornerShape(999.dp),
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 7.dp),
    ) {
        Text(
            text,
            fontFamily = Dossier.fonts.jetbrainsMono,
            fontSize = 10.5.sp,
            letterSpacing = 1.sp,
            color = if (active) palette.bg else palette.muted,
=======
private fun CornerBrackets(color: Color) {
    Canvas(Modifier.fillMaxSize()) {
        val length = 10.dp.toPx()
        val stroke = 1.dp.toPx()
        val tint = color.copy(alpha = 0.55f)
        val w = size.width
        val h = size.height
        drawLine(tint, Offset(0f, 0f), Offset(length, 0f), stroke)
        drawLine(tint, Offset(0f, 0f), Offset(0f, length), stroke)
        drawLine(tint, Offset(w, 0f), Offset(w - length, 0f), stroke)
        drawLine(tint, Offset(w, 0f), Offset(w, length), stroke)
        drawLine(tint, Offset(0f, h), Offset(length, h), stroke)
        drawLine(tint, Offset(0f, h), Offset(0f, h - length), stroke)
        drawLine(tint, Offset(w, h), Offset(w - length, h), stroke)
        drawLine(tint, Offset(w, h), Offset(w, h - length), stroke)
    }
}

@Composable
private fun WeekToolbar(
    rangeLabel: String,
    subtitle: String,
    filter: ImpFilter,
    onFilter: (ImpFilter) -> Unit,
    country: String,
    countries: List<String>,
    onCountry: (String) -> Unit,
    loading: Boolean,
    onReload: () -> Unit,
) {
    val palette = Dossier.colors
    NewsCard(headTag = "01 // WEEK", glyph = "𐰀") {
        Text(
            rangeLabel,
            fontFamily = Dossier.fonts.fraunces,
            fontSize = 30.sp,
            lineHeight = 32.sp,
            color = palette.bone,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            subtitle,
            fontFamily = Dossier.fonts.jetbrainsMono,
            fontSize = 10.sp,
            letterSpacing = 0.6.sp,
            lineHeight = 14.sp,
            color = palette.dim,
        )
        Spacer(Modifier.height(15.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            ImpFilter.entries.forEach { option ->
                SiteChip(option.label, option == filter) { onFilter(option) }
                Spacer(Modifier.width(6.dp))
            }
            Spacer(Modifier.weight(1f))
            ReloadChip(loading = loading, onReload = onReload)
        }
        Spacer(Modifier.height(9.dp))
        CountrySelector(country = country, countries = countries, onSelect = onCountry)
    }
}

/** The site's `.chip` — square border with an inset red rule when active. */
@Composable
private fun SiteChip(text: String, active: Boolean, onClick: () -> Unit) {
    val palette = Dossier.colors
    Column(
        Modifier
            .background(palette.bg)
            .border(1.dp, if (active) palette.lineStrong else palette.line)
            .clickable(onClick = onClick),
    ) {
        Text(
            text.uppercase(Locale.ROOT),
            Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            fontFamily = Dossier.fonts.jetbrainsMono,
            fontSize = 10.5.sp,
            letterSpacing = 1.2.sp,
            color = if (active) palette.bone else palette.muted,
        )
        Box(
            Modifier
                .fillMaxWidth()
                .height(2.dp)
                .background(if (active) palette.red else Color.Transparent),
>>>>>>> f78e222c67aeb09e84429e3f5b0ab5e2be289ddb
        )
    }
}

@Composable
<<<<<<< HEAD
private fun CountryChip(selected: String, countries: List<String>, onSelect: (String) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    var search by remember { mutableStateOf("") }
    val palette = Dossier.colors
    val visibleCountries = countries.filter { code ->
        val label = if (code == "All") "All countries" else countryLabel(code)
        search.isBlank() || label.contains(search.trim(), ignoreCase = true)
    }
    Box {
        Row(
            Modifier.clip(RoundedCornerShape(999.dp))
                .background(palette.panel)
                .border(1.dp, palette.lineStrong, RoundedCornerShape(999.dp))
                .clickable { expanded = true }
                .padding(start = 11.dp, end = 8.dp, top = 7.dp, bottom = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                if (selected == "All") "ALL" else countryLabel(selected),
                fontFamily = Dossier.fonts.jetbrainsMono,
                fontSize = 9.5.sp,
                color = palette.bone,
                maxLines = 1,
            )
            Icon(Icons.Filled.ExpandMore, "Choose country", tint = palette.muted, modifier = Modifier.size(16.dp))
        }
        if (expanded) {
            Dialog(onDismissRequest = { expanded = false }) {
                Column(
                    Modifier.widthIn(max = 380.dp).fillMaxWidth().heightIn(max = 580.dp)
                        .clip(RoundedCornerShape(10.dp)).background(palette.panel)
                        .border(1.dp, palette.lineStrong, RoundedCornerShape(10.dp))
                        .padding(16.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            MonoLabel("FILTER BY COUNTRY", palette.red)
                            Text("Choose one", fontFamily = Dossier.fonts.fraunces, fontSize = 20.sp, color = palette.bone)
                        }
                        Text(
                            "CLOSE",
                            Modifier.clip(RoundedCornerShape(4.dp)).clickable { expanded = false }.padding(10.dp),
                            fontFamily = Dossier.fonts.jetbrainsMono,
                            fontSize = 9.sp,
                            color = palette.muted,
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    DossierTextField(search, { search = it }, "Search country", placeholder = "Type a country code")
                    Spacer(Modifier.height(8.dp))
                    LazyColumn(Modifier.fillMaxWidth().heightIn(max = 420.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        items(visibleCountries, key = { it }) { code ->
                            val label = if (code == "All") "All countries" else countryLabel(code)
                            Row(
                                Modifier.fillMaxWidth().clip(RoundedCornerShape(5.dp))
                                    .background(if (selected == code) palette.panel2 else Color.Transparent)
                                    .clickable {
                                        onSelect(code)
                                        search = ""
                                        expanded = false
                                    }
                                    .padding(horizontal = 12.dp, vertical = 11.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(label, Modifier.weight(1f), fontFamily = Dossier.fonts.jetbrainsMono, fontSize = 11.sp,
                                    color = if (selected == code) palette.bone else palette.muted)
                                if (selected == code) Icon(Icons.Filled.Check, "Selected", tint = palette.up, modifier = Modifier.size(16.dp))
                            }
                        }
                        if (visibleCountries.isEmpty()) {
                            item { EmptyHint("No matching countries") }
                        }
=======
private fun ReloadChip(loading: Boolean, onReload: () -> Unit) {
    val palette = Dossier.colors
    val spin = rememberInfiniteTransition(label = "newsSpin")
    val angle by spin.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(700, easing = LinearEasing), RepeatMode.Restart),
        label = "newsSpinAngle",
    )
    Box(
        Modifier
            .background(palette.bg)
            .border(1.dp, palette.line)
            .clickable(enabled = !loading, onClick = onReload)
            .padding(9.dp),
    ) {
        Icon(
            Icons.Filled.Refresh,
            contentDescription = "Reload events",
            tint = palette.muted,
            modifier = Modifier.size(16.dp).graphicsLayer { rotationZ = if (loading) angle else 0f },
        )
    }
}

@Composable
private fun CountrySelector(selected: String, countries: List<String>, onSelect: (String) -> Unit) {
    val palette = Dossier.colors
    var expanded by remember { mutableStateOf(false) }
    var search by remember { mutableStateOf("") }

    Row(
        Modifier
            .fillMaxWidth()
            .background(palette.bg)
            .border(1.dp, palette.line)
            .clickable { expanded = true }
            .padding(horizontal = 12.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            if (selected == "All") "All countries" else countryLabel(selected),
            Modifier.weight(1f),
            fontFamily = Dossier.fonts.jetbrainsMono,
            fontSize = 10.5.sp,
            letterSpacing = 1.1.sp,
            color = palette.bone,
            maxLines = 1,
        )
        Icon(Icons.Filled.ExpandMore, "Choose country", tint = palette.muted, modifier = Modifier.size(16.dp))
    }

    if (!expanded) return

    val visible = countries.filter { code ->
        val label = if (code == "All") "All countries" else countryLabel(code)
        search.isBlank() || label.contains(search.trim(), ignoreCase = true) ||
            code.contains(search.trim(), ignoreCase = true)
    }

    Dialog(onDismissRequest = { expanded = false }) {
        Column(
            Modifier
                .widthIn(max = 380.dp)
                .fillMaxWidth()
                .heightIn(max = 580.dp)
                .background(palette.panel)
                .border(1.dp, palette.lineStrong)
                .padding(16.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    MonoLabel("FILTER BY COUNTRY", palette.red)
                    Spacer(Modifier.height(4.dp))
                    Text("Choose one", fontFamily = Dossier.fonts.fraunces, fontSize = 20.sp, color = palette.bone)
                }
                Text(
                    "CLOSE",
                    Modifier.clickable { expanded = false }.padding(10.dp),
                    fontFamily = Dossier.fonts.jetbrainsMono,
                    fontSize = 9.sp,
                    color = palette.muted,
                )
            }
            Spacer(Modifier.height(10.dp))
            androidx.compose.material3.OutlinedTextField(
                value = search,
                onValueChange = { search = it },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                placeholder = {
                    Text("Type a country code", fontFamily = Dossier.fonts.inter, fontSize = 12.sp, color = palette.dim)
                },
                shape = RoundedCornerShape(3.dp),
                colors = androidx.compose.material3.OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = palette.lineStrong,
                    unfocusedBorderColor = palette.line,
                    cursorColor = palette.bone,
                    focusedTextColor = palette.bone,
                    unfocusedTextColor = palette.bone,
                    focusedContainerColor = palette.panel2,
                    unfocusedContainerColor = palette.panel,
                ),
            )
            Spacer(Modifier.height(8.dp))
            LazyColumn(Modifier.fillMaxWidth().heightIn(max = 420.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                items(visible, key = { it }) { code ->
                    val label = if (code == "All") "All countries" else countryLabel(code)
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .background(if (selected == code) palette.panel2 else Color.Transparent)
                            .clickable {
                                onSelect(code)
                                search = ""
                                expanded = false
                            }
                            .padding(horizontal = 12.dp, vertical = 11.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            label,
                            Modifier.weight(1f),
                            fontFamily = Dossier.fonts.jetbrainsMono,
                            fontSize = 11.sp,
                            color = if (selected == code) palette.bone else palette.muted,
                        )
                        if (selected == code) {
                            Icon(Icons.Filled.Check, "Selected", tint = palette.up, modifier = Modifier.size(16.dp))
                        }
                    }
                }
                if (visible.isEmpty()) {
                    item(key = "none") {
                        Text(
                            "No matching countries",
                            Modifier.padding(12.dp),
                            fontFamily = Dossier.fonts.jetbrainsMono,
                            fontSize = 11.sp,
                            color = palette.dim,
                        )
>>>>>>> f78e222c67aeb09e84429e3f5b0ab5e2be289ddb
                    }
                }
            }
        }
    }
}

<<<<<<< HEAD
@Composable
private fun EventRow(event: EconEvent) {
    val palette = Dossier.colors
    val timeFmt = remember { SimpleDateFormat("HH:mm", Locale.US) }
    DossierCard(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                timeFmt.format(Date(event.time)) + "\n" + utc4(event.time) + " UTC-4",
                fontFamily = Dossier.fonts.jetbrainsMono,
                fontSize = 9.sp,
                color = palette.muted,
                lineHeight = 12.sp,
                modifier = Modifier.width(54.dp),
            )
            Box(
                Modifier
                    .clip(RoundedCornerShape(4.dp))
                    .background(palette.panel2)
                    .border(1.dp, palette.line, RoundedCornerShape(4.dp))
                    .padding(horizontal = 7.dp, vertical = 4.dp),
            ) {
                Text(
                    event.country.takeIf(String::isNotBlank)?.let(::countryLabel) ?: "—",
                    fontFamily = Dossier.fonts.jetbrainsMono,
                    fontSize = 10.sp,
                    color = palette.bone,
                )
            }
            Spacer(Modifier.size(10.dp))
            ImportanceDots(event.importance)
            Spacer(Modifier.size(10.dp))
            if (isReleased(event)) {
                Box(
                    Modifier.clip(RoundedCornerShape(3.dp)).background(palette.red)
                        .padding(horizontal = 5.dp, vertical = 3.dp),
                ) {
                    Text("Released", fontFamily = Dossier.fonts.jetbrainsMono, fontSize = 8.sp, color = palette.bg)
                }
            }
            Text(
                buildString {
                    append(event.title)
                    if (event.period.isNotBlank()) append(" · ${event.period}")
                },
                fontFamily = Dossier.fonts.inter,
                fontWeight = FontWeight.Medium,
                fontSize = 13.5.sp,
                color = palette.bone,
                modifier = Modifier.weight(1f),
            )
        }
        if (event.actual.isNotBlank() || event.forecast.isNotBlank() || event.previous.isNotBlank()) {
            Spacer(Modifier.height(9.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Stat("ACT", withUnit(event.actual, event.unit), palette.red)
                Stat("FCT", withUnit(event.forecast, event.unit), palette.muted)
                Stat("PREV", withUnit(event.previous, event.unit), palette.dim)
=======
/** The site's dashed `.status` strip. */
@Composable
private fun StatusBox(text: String, isError: Boolean, onRetry: () -> Unit, onOpenCalendar: () -> Unit) {
    val palette = Dossier.colors
    val borderColor = if (isError) palette.red else palette.lineStrong
    Column(
        Modifier
            .fillMaxWidth()
            .drawBehind {
                drawRect(
                    color = borderColor,
                    style = Stroke(
                        width = 1.dp.toPx(),
                        pathEffect = PathEffect.dashPathEffect(
                            floatArrayOf(6.dp.toPx(), 5.dp.toPx()), 0f,
                        ),
                    ),
                )
            }
            .padding(13.dp),
    ) {
        Text(
            text,
            fontFamily = Dossier.fonts.jetbrainsMono,
            fontSize = 11.5.sp,
            lineHeight = 16.sp,
            color = if (isError) palette.red else palette.muted,
        )
        if (isError) {
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ActionTag("Retry", onRetry)
                ActionTag("Open calendar", onOpenCalendar)
            }
        }
    }
}

@Composable
private fun ActionTag(text: String, onClick: () -> Unit) {
    val palette = Dossier.colors
    Text(
        text.uppercase(Locale.ROOT),
        Modifier
            .border(1.dp, palette.lineStrong)
            .clickable(onClick = onClick)
            .padding(horizontal = 11.dp, vertical = 7.dp),
        fontFamily = Dossier.fonts.jetbrainsMono,
        fontSize = 9.5.sp,
        letterSpacing = 1.2.sp,
        color = palette.bone,
    )
}

@Composable
private fun DayCard(number: Int, day: NewsDay, filter: ImpFilter, country: String) {
    val palette = Dossier.colors
    val label = SimpleDateFormat("EEEE, MMM d", Locale.ENGLISH).format(Date(day.midnight))
    val weekday = SimpleDateFormat("EEE", Locale.ENGLISH).format(Date(day.midnight)).uppercase(Locale.ROOT)

    NewsCard(
        headTag = "${number.toString().padStart(2, '0')} // $weekday",
        glyph = "𐰇",
        glyphColor = if (day.isToday) palette.red else palette.dim,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                label,
                fontFamily = Dossier.fonts.fraunces,
                fontSize = 23.sp,
                lineHeight = 27.sp,
                color = palette.bone,
            )
            if (day.isToday) {
                Spacer(Modifier.width(9.dp))
                TodayBadge()
            }
        }
        if (day.events.isEmpty()) {
            Spacer(Modifier.height(8.dp))
            Text(
                noEventsMessage(filter, country),
                fontFamily = Dossier.fonts.jetbrainsMono,
                fontSize = 11.5.sp,
                color = palette.dim,
            )
        } else {
            day.events.forEachIndexed { index, event ->
                if (index > 0) Hairline()
                EventRow(event)
            }
        }
    }
}

@Composable
private fun TodayBadge() {
    val palette = Dossier.colors
    Text(
        "TODAY",
        Modifier
            .border(1.dp, palette.red)
            .padding(horizontal = 8.dp, vertical = 3.dp),
        fontFamily = Dossier.fonts.jetbrainsMono,
        fontSize = 9.sp,
        letterSpacing = 1.2.sp,
        color = palette.red,
    )
}

@Composable
private fun Hairline() {
    val palette = Dossier.colors
    Box(Modifier.fillMaxWidth().height(1.dp).background(palette.line))
}

@Composable
private fun EventRow(event: EconEvent) {
    val palette = Dossier.colors
    val released = isReleased(event)
    val hasStats = event.actual.isNotBlank() || event.forecast.isNotBlank() || event.previous.isNotBlank()

    Column(Modifier.fillMaxWidth().padding(vertical = 10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            ImportanceDot(event.importance)
            Spacer(Modifier.width(8.dp))
            Column {
                Text(
                    localClock(event.time),
                    fontFamily = Dossier.fonts.jetbrainsMono,
                    fontSize = 12.sp,
                    color = palette.muted,
                )
                Text(
                    "${utc4Clock(event.time)} UTC-4",
                    fontFamily = Dossier.fonts.jetbrainsMono,
                    fontSize = 8.5.sp,
                    letterSpacing = 0.4.sp,
                    color = palette.dim,
                )
            }
            Spacer(Modifier.weight(1f))
            Text(
                countryLabel(event.country),
                fontFamily = Dossier.fonts.jetbrainsMono,
                fontSize = 11.sp,
                color = palette.bone,
                maxLines = 1,
            )
        }
        Spacer(Modifier.height(6.dp))
        Row(verticalAlignment = Alignment.Top) {
            if (released) {
                ReleasedPill()
                Spacer(Modifier.width(7.dp))
            }
            Text(
                buildAnnotatedString {
                    append(event.title)
                    if (event.period.isNotBlank()) {
                        withStyle(
                            SpanStyle(
                                fontFamily = Dossier.fonts.fraunces,
                                fontStyle = FontStyle.Italic,
                                color = palette.muted,
                            )
                        ) {
                            append("  ")
                            append(event.period)
                        }
                    }
                },
                modifier = Modifier.weight(1f),
                fontFamily = Dossier.fonts.inter,
                fontWeight = FontWeight.Medium,
                fontSize = 13.5.sp,
                lineHeight = 18.sp,
                color = if (released) palette.muted else palette.bone,
            )
        }
        if (hasStats) {
            Spacer(Modifier.height(9.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                ValueColumn("ACTUAL", formatEventValue(event.actual, event.unit), if (released) palette.bone else palette.muted)
                ValueColumn("FORECAST", formatEventValue(event.forecast, event.unit), palette.muted)
                ValueColumn("PREVIOUS", formatEventValue(event.previous, event.unit), palette.dim)
>>>>>>> f78e222c67aeb09e84429e3f5b0ab5e2be289ddb
            }
        }
    }
}

@Composable
<<<<<<< HEAD
private fun ImportanceDots(importance: Int) {
=======
private fun ReleasedPill() {
    val palette = Dossier.colors
    Text(
        "RELEASED",
        Modifier
            .border(1.dp, palette.lineStrong)
            .padding(horizontal = 6.dp, vertical = 2.dp),
        fontFamily = Dossier.fonts.jetbrainsMono,
        fontSize = 8.sp,
        letterSpacing = 1.1.sp,
        color = palette.muted,
    )
}

@Composable
private fun ImportanceDot(importance: Int) {
>>>>>>> f78e222c67aeb09e84429e3f5b0ab5e2be289ddb
    val palette = Dossier.colors
    val color = when {
        importance >= 1 -> palette.red
        importance == 0 -> palette.muted
        else -> palette.dim
    }
    Box(
        Modifier
            .size(8.dp)
<<<<<<< HEAD
            .clip(RoundedCornerShape(2.dp))
=======
>>>>>>> f78e222c67aeb09e84429e3f5b0ab5e2be289ddb
            .background(color)
    )
}

<<<<<<< HEAD
private fun utc4(time: Long): String =
=======
@Composable
private fun ValueColumn(label: String, value: String, color: Color) {
    Column {
        Text(
            label,
            fontFamily = Dossier.fonts.jetbrainsMono,
            fontSize = 8.sp,
            letterSpacing = 1.sp,
            color = Dossier.colors.dim,
        )
        Spacer(Modifier.height(2.dp))
        Text(
            value,
            fontFamily = Dossier.fonts.jetbrainsMono,
            fontSize = 12.5.sp,
            color = color,
            maxLines = 1,
        )
    }
}

private fun localClock(time: Long): String =
    SimpleDateFormat("HH:mm", Locale.US).format(Date(time))

private fun utc4Clock(time: Long): String =
>>>>>>> f78e222c67aeb09e84429e3f5b0ab5e2be289ddb
    SimpleDateFormat("HH:mm", Locale.US)
        .apply { timeZone = TimeZone.getTimeZone("GMT-04:00") }
        .format(Date(time))

<<<<<<< HEAD
private fun isReleased(event: EconEvent): Boolean {
    if (event.time > System.currentTimeMillis()) return false
    val actual = event.actual.trim()
    return actual.isNotEmpty() && actual != "-" && actual != "—" && !actual.equals("n/a", true)
}

private fun withUnit(raw: String, unit: String): String {
    val value = raw.trim()
    val suffix = unit.trim()
    if (value.isEmpty() || suffix.isEmpty() || suffix.length > 3 || value.endsWith(suffix, true)) return value
    return if (value.toDoubleOrNull() != null) "$value$suffix" else value
=======
/** Released = its time has passed AND it carries a real actual value (site parity). */
private fun isReleased(event: EconEvent): Boolean {
    if (event.time > System.currentTimeMillis()) return false
    val actual = event.actual.trim()
    return actual.isNotEmpty() && actual != "-" && actual != "—" &&
        !actual.equals("n/a", true) && !actual.equals("null", true)
}

/** `toLocaleString(undefined, {maximumFractionDigits: 3})` + short units, like the site. */
private val eventNumberFormat: DecimalFormat =
    DecimalFormat("#,##0.###", DecimalFormatSymbols(Locale.US))

private fun formatEventValue(raw: String, unit: String): String {
    val value = normalizeNumber(raw.trim())
    if (value.isEmpty() || value.equals("null", true)) return "—"
    val number = value.toDoubleOrNull() ?: return value
    if (!number.isFinite()) return value
    val suffix = unit.trim().takeIf { it.isNotEmpty() && it.length <= 3 } ?: ""
    return synchronized(eventNumberFormat) { eventNumberFormat.format(number) } + suffix
>>>>>>> f78e222c67aeb09e84429e3f5b0ab5e2be289ddb
}

private fun noEventsMessage(filter: ImpFilter, country: String): String {
    val suffix = if (country == "All") "" else " in ${if (country == "ERL") "the EU" else country}"
    return when (filter) {
        ImpFilter.ALL -> "No events$suffix"
        ImpFilter.HIGH -> "No high-importance events$suffix"
        ImpFilter.MEDIUM -> "No mid or high-importance events$suffix"
    }
}
<<<<<<< HEAD

@Composable
private fun Stat(label: String, value: String, color: androidx.compose.ui.graphics.Color) {
    val palette = Dossier.colors
    if (value.isBlank()) return
    Row {
        MonoLabel(label, palette.dim)
        Spacer(Modifier.size(5.dp))
        Text(
            value,
            fontFamily = Dossier.fonts.jetbrainsMono,
            fontSize = 11.5.sp,
            color = color,
        )
    }
}

@Composable
private fun EmptyHint(text: String) {
    val palette = Dossier.colors
    Box(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(6.dp))
            .border(1.dp, palette.line, RoundedCornerShape(6.dp))
            .padding(18.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text,
            fontFamily = Dossier.fonts.jetbrainsMono,
            fontSize = 11.sp,
            color = palette.dim,
        )
    }
}

@Composable
private fun <T> kotlinx.coroutines.flow.StateFlow<T>.collectAsStateLifecycle() =
    this.collectAsState()
=======
>>>>>>> f78e222c67aeb09e84429e3f5b0ab5e2be289ddb
