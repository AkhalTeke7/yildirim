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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.pricealert.dossier.PriceAlertApp
import com.pricealert.dossier.data.EconEvent
import com.pricealert.dossier.ui.components.ButtonVariant
import com.pricealert.dossier.ui.components.DossierButton
import com.pricealert.dossier.ui.components.DossierCard
import com.pricealert.dossier.ui.components.DossierTextField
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
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.net.SocketTimeoutException
import java.util.TimeZone

private const val COUNTRIES = "AR,AU,BR,CA,CN,FR,DE,IN,ID,IT,JP,KR,MX,RU,SA,ZA,TR,GB,US,ERL"

class NewsViewModel(app: Application) : AndroidViewModel(app) {
    private val container = app as PriceAlertApp
    private val cache = app.getSharedPreferences("news_events_cache", Context.MODE_PRIVATE)

    private val _events = MutableStateFlow<List<EconEvent>>(emptyList())
    val events: StateFlow<List<EconEvent>> = _events.asStateFlow()

    private val _loading = MutableStateFlow(false)
    val loading = _loading.asStateFlow()

    private val _error = MutableStateFlow<String?>(null)
    val error = _error.asStateFlow()

    val rangeLabel: String
        get() {
            val (from, to) = eventRange()
            val startFmt = SimpleDateFormat("MMM d", Locale.ENGLISH)
            val endFmt = SimpleDateFormat("MMM d, yyyy", Locale.ENGLISH)
            return "${startFmt.format(Date(from))} – ${endFmt.format(Date(to - 1L))}"
        }

    init {
        _events.value = readCachedEvents()
        load()
    }

    private fun cacheKey(): String = "week_${eventRange().first}"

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
        val (from, to) = eventRange()
        val iso = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        try {
            val freshEvents = container.eventsApi.fetchEvents(
                iso.format(Date(from)), iso.format(Date(to)), COUNTRIES,
            )
            _events.value = freshEvents
            saveCachedEvents(freshEvents)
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

    private fun eventRange(): Pair<Long, Long> = currentWeekRange()
}

private enum class ImpFilter(val label: String) { ALL("All"), HIGH("High"), MEDIUM("Medium+") }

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
    val events by viewModel.events.collectAsStateLifecycle()
    val loading by viewModel.loading.collectAsStateLifecycle()
    val error by viewModel.error.collectAsStateLifecycle()
    val errorMessage = error

    var filter by remember { mutableStateOf(ImpFilter.ALL) }
    var country by remember { mutableStateOf("All") }

    val countries = remember(events) {
        listOf("All") + events.map { it.country }.filter { it.isNotBlank() }.distinct().sorted()
    }
    val filtered = events.asSequence()
        .filter { event ->
            val matchesImportance = when (filter) {
                ImpFilter.ALL -> true
                ImpFilter.HIGH -> event.importance >= 1
                ImpFilter.MEDIUM -> event.importance >= 0
            }
            matchesImportance && (country == "All" || event.country == country)
        }
        .sortedBy { it.time }
        .toList()
    val grouped = filtered.groupBy { dayId(it.time) }
    val todayKey = remember { dayId(System.currentTimeMillis()) }
    val weekDays = remember(todayKey) {
        currentWeekdays().sortedBy { if (dayId(it) == todayKey) 0 else 1 }
    }

    LazyColumn(
        Modifier.fillMaxSize().padding(horizontal = 16.dp),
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
    }
}

@Composable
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
        )
    }
}

@Composable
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
                    }
                }
            }
        }
    }
}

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
            }
        }
    }
}

@Composable
private fun ImportanceDots(importance: Int) {
    val palette = Dossier.colors
    val color = when {
        importance >= 1 -> palette.red
        importance == 0 -> palette.muted
        else -> palette.dim
    }
    Box(
        Modifier
            .size(8.dp)
            .clip(RoundedCornerShape(2.dp))
            .background(color)
    )
}

private fun utc4(time: Long): String =
    SimpleDateFormat("HH:mm", Locale.US)
        .apply { timeZone = TimeZone.getTimeZone("GMT-04:00") }
        .format(Date(time))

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
}

private fun noEventsMessage(filter: ImpFilter, country: String): String {
    val suffix = if (country == "All") "" else " in ${if (country == "ERL") "the EU" else country}"
    return when (filter) {
        ImpFilter.ALL -> "No events$suffix"
        ImpFilter.HIGH -> "No high-importance events$suffix"
        ImpFilter.MEDIUM -> "No mid or high-importance events$suffix"
    }
}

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
