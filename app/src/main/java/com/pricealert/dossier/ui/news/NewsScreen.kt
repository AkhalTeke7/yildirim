package com.pricealert.dossier.ui.news

import android.app.Application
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.pricealert.dossier.PriceAlertApp
import com.pricealert.dossier.data.EconEvent
import com.pricealert.dossier.ui.components.ButtonVariant
import com.pricealert.dossier.ui.components.DossierButton
import com.pricealert.dossier.ui.components.DossierCard
import com.pricealert.dossier.ui.components.FadeUp
import com.pricealert.dossier.ui.components.MonoLabel
import com.pricealert.dossier.ui.components.SectionLabel
import com.pricealert.dossier.ui.theme.Dossier
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.net.SocketTimeoutException
import java.util.TimeZone

private const val COUNTRIES = "AR,AU,BR,CA,CN,FR,DE,IN,ID,IT,JP,KR,MX,RU,SA,ZA,TR,GB,US,ERL"

class NewsViewModel(app: Application) : AndroidViewModel(app) {
    private val container = app as PriceAlertApp

    private val _events = MutableStateFlow<List<EconEvent>>(emptyList())
    val events: StateFlow<List<EconEvent>> = _events.asStateFlow()

    private val _loading = MutableStateFlow(false)
    val loading = _loading.asStateFlow()

    private val _error = MutableStateFlow<String?>(null)
    val error = _error.asStateFlow()

    val weekLabel: String
        get() {
            val (mon, end) = weekRange()
            val fmt = SimpleDateFormat("MMM d", Locale.ENGLISH)
            val endFmt = SimpleDateFormat("MMM d, yyyy", Locale.ENGLISH)
            return "${fmt.format(Date(mon))} – ${endFmt.format(Date(end - 86_400_000L))}"
        }

    init {
        load()
    }

    fun load() = viewModelScope.launch {
        _loading.value = true
        _error.value = null
        val (from, to) = weekRange()
        val iso = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        try {
            _events.value = container.eventsApi.fetchEvents(
                iso.format(Date(from)), iso.format(Date(to)), COUNTRIES,
            )
        } catch (e: Exception) {
            _error.value = if (e is SocketTimeoutException) {
                "TradingView's economic calendar timed out. Check the device network/proxy and retry, or open the TradingView calendar below."
            } else {
                e.message ?: "Could not load events — check your connection"
            }
        } finally {
            _loading.value = false
        }
    }

    private fun weekRange(): Pair<Long, Long> {
        val cal = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
            add(Calendar.DATE, -((get(Calendar.DAY_OF_WEEK) + 6) % 7))
        }
        val monday = cal.timeInMillis
        cal.add(Calendar.DATE, 7)
        return monday to cal.timeInMillis
    }
}

private enum class ImpFilter(val label: String) { ALL("All"), HIGH("High"), MEDIUM("Medium+") }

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
    val minImportance = when (filter) {
        ImpFilter.ALL -> 0
        ImpFilter.MEDIUM -> 1
        ImpFilter.HIGH -> 2
    }
    val filtered = events.filter {
        it.importance >= minImportance &&
            (country == "All" || it.country == country)
    }
    val grouped = filtered.groupBy { dayKey(it.time) }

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
                            viewModel.weekLabel,
                            fontFamily = Dossier.fonts.jetbrainsMono,
                            fontSize = 10.5.sp,
                            color = palette.muted,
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
                    MonoLabel("TRADINGVIEW EVENT FEED UNAVAILABLE", palette.red)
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
        } else if (!loading && filtered.isEmpty()) {
            item { EmptyHint("No events scheduled for the rest of this week.") }
        }

        grouped.forEach { (day, list) ->
            item(key = "h$day") {
                Spacer(Modifier.height(6.dp))
                MonoLabel(day, palette.red)
                Box(Modifier.height(1.dp).fillMaxWidth().background(palette.line))
            }
            items(list, key = { it.id + it.time }) { event ->
                FadeUp { EventRow(event) }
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
    val palette = Dossier.colors
    Box {
        Box(
            Modifier
                .clip(RoundedCornerShape(999.dp))
                .background(palette.panel)
                .border(1.dp, palette.lineStrong, RoundedCornerShape(999.dp))
                .clickable { expanded = true }
                .padding(horizontal = 14.dp, vertical = 7.dp),
        ) {
            Text(
                selected,
                fontFamily = Dossier.fonts.jetbrainsMono,
                fontSize = 10.5.sp,
                color = palette.bone,
            )
        }
        androidx.compose.material3.DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            countries.forEach { c ->
                androidx.compose.material3.DropdownMenuItem(
                    text = { Text(c, fontFamily = Dossier.fonts.inter, fontSize = 13.sp) },
                    onClick = { onSelect(c); expanded = false },
                )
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
                timeFmt.format(Date(event.time)),
                fontFamily = Dossier.fonts.jetbrainsMono,
                fontSize = 12.sp,
                color = palette.muted,
                modifier = Modifier.width(48.dp),
            )
            Box(
                Modifier
                    .clip(RoundedCornerShape(4.dp))
                    .background(palette.panel2)
                    .border(1.dp, palette.line, RoundedCornerShape(4.dp))
                    .padding(horizontal = 7.dp, vertical = 4.dp),
            ) {
                Text(
                    event.country.ifBlank { "—" },
                    fontFamily = Dossier.fonts.jetbrainsMono,
                    fontSize = 10.sp,
                    color = palette.bone,
                )
            }
            Spacer(Modifier.size(10.dp))
            ImportanceDots(event.importance)
            Spacer(Modifier.size(10.dp))
            Text(
                event.title,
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
                Stat("ACT", event.actual, palette.red)
                Stat("FCT", event.forecast, palette.muted)
                Stat("PREV", event.previous, palette.dim)
            }
        }
    }
}

@Composable
private fun ImportanceDots(importance: Int) {
    val palette = Dossier.colors
    Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
        repeat(3) { i ->
            val filled = i <= importance.coerceIn(0, 2)
            Box(
                Modifier
                    .size(6.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(if (filled) palette.red else palette.line)
            )
        }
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

private fun dayKey(time: Long): String {
    val fmt = SimpleDateFormat("EEEE · MMM d", Locale.ENGLISH)
    return fmt.format(Date(time)).uppercase()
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
