package com.pricealert.dossier.ui.news
import com.pricealert.dossier.ui.theme.corner

import com.pricealert.dossier.ui.components.BentoIcon

import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Icon
import com.pricealert.dossier.ui.i18n.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.pricealert.dossier.PriceAlertApp
import com.pricealert.dossier.data.EconEvent
import com.pricealert.dossier.data.normalizeNumber
import com.pricealert.dossier.ui.components.MonoLabel
import com.pricealert.dossier.ui.components.SectionLabel
import com.pricealert.dossier.ui.theme.Dossier
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.net.SocketTimeoutException
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * Calendar countries the app follows. `internal` because the Remote Access
 * server fetches the same week through the same [EventsApi] call and must not
 * invent its own country list.
 */
internal val COUNTRIES = com.pricealert.dossier.data.local.CalendarCountries.codes.joinToString(",")

class NewsViewModel(app: Application) : AndroidViewModel(app) {
    private val container = app as PriceAlertApp

    private val _events = MutableStateFlow<List<EconEvent>>(emptyList())
    val events: StateFlow<List<EconEvent>> = _events.asStateFlow()

    private val _loading = MutableStateFlow(false)
    val loading = _loading.asStateFlow()

    private val _error = MutableStateFlow<String?>(null)
    val error = _error.asStateFlow()
    private val _showingCache = MutableStateFlow(false)
    val showingCache = _showingCache.asStateFlow()
    private val _savedAt = MutableStateFlow(0L)
    val savedAt = _savedAt.asStateFlow()
    private var requestSerial = 0L
    private var loadJob: Job? = null

    /** 0 = the week we are living in, -1 = last week, +1 = next week. */
    private val _weekOffset = MutableStateFlow(defaultWeekOffset())
    val weekOffset: StateFlow<Int> = _weekOffset.asStateFlow()

    /** Week actually stored in [events], so a rollover on Sunday night is detected. */
    private var loadedRange: Pair<Long, Long>? = null
    private var loadedAt = 0L

    /** True once the user walked to another week by hand. */
    private var pinnedWeek = false

    /**
     * A calendar that fails is not asked again every minute.
     *
     * The screen polls once a minute and reloads a list older than five minutes.
     * When TradingView is unreachable every one of those attempts spends the
     * full timeout and reports the same failure, so the screen looked like it was
     * "fetching and erroring" all the time. The wait after a failure doubles up to
     * fifteen minutes; any explicit Retry or week change clears it.
     */
    private var failures = 0
    private var backoffUntil = 0L

    val timeZoneLabel: String get() = TimeZone.getDefault().id

    fun rangeLabel(offset: Int = 0): String {
        val (from, to) = currentWeekRange(offset)
        val startFmt = SimpleDateFormat("MMM d", Locale.ENGLISH)
        val endFmt = SimpleDateFormat("MMM d, yyyy", Locale.ENGLISH)
        return "${startFmt.format(Date(from))} – ${endFmt.format(Date(to - 1L))}"
    }

    /** False once the user walked to another week by hand. */
    fun isFollowingCalendar(): Boolean = !pinnedWeek

    init {
        // Nothing heavy on the main thread here: the cached week is read inside
        // the coroutine, otherwise tapping the News tab stalls on JSON parsing.
        load()
    }

    /** Moves the whole screen to another week and reloads that week's calendar. */
    fun goToWeek(offset: Int) {
        val target = offset.coerceIn(-52, 8)
        pinnedWeek = true
        if (target == _weekOffset.value) {
            load()
            return
        }
        _weekOffset.value = target
        _events.value = emptyList()
        _showingCache.value = false
        _savedAt.value = 0L
        _error.value = null
        load()
    }

    /** Drops the manual week and follows the calendar again (this week or next). */
    fun followCalendar() {
        pinnedWeek = false
        val target = defaultWeekOffset()
        if (target == _weekOffset.value) {
            load()
            return
        }
        _weekOffset.value = target
        _events.value = emptyList()
        _showingCache.value = false
        _savedAt.value = 0L
        _error.value = null
        load()
    }

    fun cacheKey(offset: Int = 0): String = container.newsEventCache.key(currentWeekRange(offset).first)

    fun load(background: Boolean = false): Job {
        val serial = ++requestSerial
        loadJob?.cancel()
        return viewModelScope.launch {
        val offset = _weekOffset.value
        val (from, to) = currentWeekRange(offset)
        // An unchanged relative offset can point to a new absolute week after
        // midnight Monday. Never offer last week's rows as this week's fallback.
        if (loadedRange != null && loadedRange != (from to to)) {
            _events.value = emptyList()
            _showingCache.value = false
            _savedAt.value = 0L
        }
        loadedRange = from to to
        _loading.value = true
        // A background refresh keeps the current notice on screen instead of
        // blinking it away for the length of the request.
        if (!background) _error.value = null
        if (_events.value.isEmpty()) {
            val cached = withContext(Dispatchers.IO) { container.newsEventCache.read(from, to) }
            if (serial == requestSerial && _weekOffset.value == offset && cached.isNotEmpty()) {
                _events.value = cached
                _showingCache.value = true
                _savedAt.value = container.newsEventCache.savedAt(from)
            }
        }
        val iso = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        try {
            // minImportance = -1 keeps low-importance rows too, so the High /
            // Medium+ chips filter the local list instead of silently matching
            // everything the server already trimmed away. If that level is ever
            // rejected the request falls back to the previous default.
            val fromIso = iso.format(Date(from))
            val toIso = iso.format(Date(to))
            val freshEvents = container.eventsApi.fetchCalendarWeek(fromIso, toIso, COUNTRIES)
            if (serial != requestSerial || _weekOffset.value != offset) return@launch
            // Calendar feeds are rarely perfectly ordered — own the ordering here.
            val ordered = freshEvents
                .filter { it.time in from until to }
                .sortedBy { it.time }
            _events.value = ordered
            _showingCache.value = false
            // A successful background refresh clears the notice it kept on screen.
            _error.value = null
            // Bind the write to the range requested above. Recomputing it after
            // a slow fetch could save the old response under a newly rolled week.
            withContext(Dispatchers.IO) { container.newsEventCache.write(from, ordered) }
            if (serial != requestSerial || _weekOffset.value != offset) return@launch
            loadedRange = from to to
            loadedAt = System.currentTimeMillis()
            failures = 0
            backoffUntil = 0L
            _savedAt.value = container.newsEventCache.savedAt(from)
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (e: Exception) {
            if (serial != requestSerial || _weekOffset.value != offset) return@launch
            val reason = if (e is SocketTimeoutException) {
                "TradingView's calendar timed out. A proxy or a blocked calendar host is the usual cause — Retry, or open the calendar in a browser."
            } else {
                e.message ?: "Could not load events — check your connection"
            }
            failures += 1
            backoffUntil = System.currentTimeMillis() + FAILURE_BACKOFF_MS[minOf(failures, FAILURE_BACKOFF_MS.size) - 1]
            _showingCache.value = _events.value.isNotEmpty()
            _error.value = if (_events.value.isNotEmpty()) "$reason Showing saved events below." else reason
        } finally {
            if (serial == requestSerial && _weekOffset.value == offset) _loading.value = false
        }
        }.also { loadJob = it }
    }

    /**
     * Called when the screen is opened and every minute afterwards: a calendar
     * week that rolled over (or a list older than five minutes) reloads itself,
     * so the screen can never keep showing last week's events.
     */
    fun refreshIfStale() {
        // Never stack requests: init already started one.
        if (_loading.value) return
        // A host that just failed gets a quieter retry, not the same error every minute.
        if (System.currentTimeMillis() < backoffUntil) return
        // Follow the calendar without asking: on Saturday/Sunday, or after the
        // week rolls over while the app is in memory, jump to the next week.
        if (!pinnedWeek) {
            val auto = defaultWeekOffset()
            if (auto != _weekOffset.value) {
                _weekOffset.value = auto
                _events.value = emptyList()
                _showingCache.value = false
                _savedAt.value = 0L
                load()
                return
            }
        }
        val offset = _weekOffset.value
        val (from, to) = currentWeekRange(offset)
        val weekChanged = loadedRange != (from to to)
        val age = System.currentTimeMillis() - loadedAt
        if (weekChanged || age > 5 * 60_000L) load(background = true)
    }

    private companion object {
        /** 1, 2, 4, 8, then 15 minutes between automatic retries. */
        val FAILURE_BACKOFF_MS = longArrayOf(60_000L, 120_000L, 240_000L, 480_000L, 900_000L)
    }
}

/**
 * Importance levels. The reference site's default view is exactly "Medium+"
 * (it asks TradingView for `minImportance=0`), so that is the default here too;
 * High, Medium and Low are the exact levels, and All keeps every row.
 */
enum class ImpFilter(val label: String) {
    ALL("All"),
    HIGH("High"),
    MEDIUM_PLUS("Medium+"),
    MEDIUM("Medium"),
    LOW("Low"),
}

private fun importanceBucket(importance: Int): ImpFilter = when {
    importance >= 1 -> ImpFilter.HIGH
    importance >= 0 -> ImpFilter.MEDIUM
    else -> ImpFilter.LOW
}

private fun ImpFilter.matches(importance: Int): Boolean = when (this) {
    ImpFilter.ALL -> true
    ImpFilter.MEDIUM_PLUS -> importance >= 0
    else -> importanceBucket(importance) == this
}

/**
 * Matches the canonical site: Monday 00:00 through the next Monday, in local
 * time. [offsetWeeks] shifts the whole window (0 = the week we are in).
 */
/** Shared with the Remote Access calendar endpoint: one Monday-to-Monday window. */
internal fun currentWeekRange(offsetWeeks: Int = 0): Pair<Long, Long> {
    val monday = Calendar.getInstance().apply {
        set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        add(Calendar.DAY_OF_MONTH, -((get(Calendar.DAY_OF_WEEK) + 5) % 7) + offsetWeeks * 7)
    }
    val from = monday.timeInMillis
    monday.add(Calendar.DAY_OF_MONTH, 7)
    return from to monday.timeInMillis
}

/**
 * Which week the screen should open on: the one we are living in while it still
 * has weekdays left, otherwise the next one. That is why there is no "next week"
 * arrow — the screen moves on its own when the week is over.
 */
internal fun defaultWeekOffset(): Int {
    val calendar = Calendar.getInstance()
    val weekday = calendar.get(Calendar.DAY_OF_WEEK)
    // Sat/Sun: Monday..Friday of this week are already gone, so show next week.
    return if (weekday == Calendar.SATURDAY || weekday == Calendar.SUNDAY) 1 else 0
}

/** Monday..Friday local midnights of the requested week, strictly in calendar order. */
internal fun weekdayMidnights(offsetWeeks: Int = 0): List<Long> {
    val (from, _) = currentWeekRange(offsetWeeks)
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
    val isPast: Boolean,
    val events: List<EconEvent>,
)

/**
 * Every weekday of the requested week gets a card, like the site. Today's card
 * comes first: on a Friday the screen opens on Friday instead of scrolling past
 * four days that have already happened.
 */
private fun buildDays(events: List<EconEvent>, offsetWeeks: Int = 0): List<NewsDay> {
    val grouped = events.groupBy { localDayId(it.time) }
    val todayKey = localDayId(System.currentTimeMillis())
    val todayStart = Calendar.getInstance().apply {
        set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
    }.timeInMillis
    val cards = weekdayMidnights(offsetWeeks).map { midnight ->
        val key = localDayId(midnight)
        NewsDay(
            key = key,
            midnight = midnight,
            isToday = key == todayKey,
            isPast = midnight < todayStart,
            events = grouped[key].orEmpty().sortedBy { it.time },
        )
    }
    // Days that are already over are not shown for the week we are living in:
    // on Friday the screen shows Friday, not Friday followed by last Monday.
    val upcoming = if (offsetWeeks == 0) cards.filterNot { it.isPast } else cards
    val visible = upcoming.ifEmpty { cards.takeLast(1) }
    val todayIndex = visible.indexOfFirst { it.isToday }
    if (todayIndex <= 0) return visible
    return listOf(visible[todayIndex]) + visible.filterIndexed { index, _ -> index != todayIndex }
}

/** The day keys that are actually drawn for a week — used for every count. */
private fun renderedDayIds(offsetWeeks: Int): Set<String> {
    val todayStart = Calendar.getInstance().apply {
        set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
    }.timeInMillis
    val all = weekdayMidnights(offsetWeeks)
    if (all.isEmpty()) return emptySet()
    val upcoming = if (offsetWeeks == 0) all.filter { it >= todayStart } else all
    val visible = upcoming.ifEmpty { listOf(all.last()) }
    return visible.map { localDayId(it) }.toSet()
}

private fun countryLabel(code: String): String {
    val normalized = code.uppercase(Locale.ROOT)
    if (normalized.isBlank()) return "—"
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
    val events by viewModel.events.collectAsState()
    val loading by viewModel.loading.collectAsState()
    val error by viewModel.error.collectAsState()

    val weekOffset by viewModel.weekOffset.collectAsState()

    var filter by remember { mutableStateOf(ImpFilter.MEDIUM_PLUS) }
    var country by remember { mutableStateOf("All") }

    // The screen owns the clock: a rollover into the next week or a stale list
    // reloads itself instead of freezing on the week the app was first opened in.
    LaunchedEffect(Unit) {
        viewModel.refreshIfStale()
        while (true) {
            delay(60_000)
            viewModel.refreshIfStale()
        }
    }

    val countries = remember(events) {
        listOf("All") + (COUNTRIES.split(",") + events.map { it.country }).filter { it.isNotBlank() }.distinct().sorted()
    }
    val isCurrentWeek = viewModel.isFollowingCalendar()

    // Only the days that are actually rendered are counted, so the number in the
    // header and on the chips always matches what is on screen.
    val renderedDays = remember(weekOffset) { renderedDayIds(weekOffset) }
    val inView = remember(events, country, weekOffset) {
        events.filter {
            localDayId(it.time) in renderedDays && (country == "All" || it.country == country)
        }
    }

    // High / Medium / Low are the three levels the calendar actually publishes
    // (>=1, 0, <0). Each entry is exact, so "Low" really means low-importance
    // news instead of quietly matching everything.
    val byCountry = inView
    val counts = remember(byCountry) {
        ImpFilter.entries.associateWith { option -> byCountry.count { option.matches(it.importance) } }
    }
    val filtered = remember(byCountry, filter) {
        byCountry.filter { filter.matches(it.importance) }.sortedBy { it.time }
    }
    val days = remember(filtered, weekOffset) { buildDays(filtered, weekOffset) }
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
        filtered.isEmpty() && !loading ->
            "No events left in this week — the calendar moves to the next week on its own, or open the time filter to show everything."
        else -> null
    }

    LazyColumn(
        Modifier.fillMaxSize().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item(key = "label") {
            SectionLabel(rune = "𐱅", text = "Weekly Events")
        }

        item(key = "toolbar") {
            WeekToolbar(
                rangeLabel = viewModel.rangeLabel(weekOffset),
                subtitle = subtitle,
                filter = filter,
                onFilter = { filter = it },
                counts = counts,
                country = country,
                countries = countries,
                onCountry = { country = it },
                loading = loading,
                onReload = { viewModel.load() },
                isCurrentWeek = isCurrentWeek,
                onPreviousWeek = { viewModel.goToWeek(weekOffset - 1) },
                onThisWeek = { if (!isCurrentWeek) viewModel.followCalendar() },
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

        // Site parity: cards are numbered in render order, starting at 02.
        // No fade-in wrapper here: the screen has to be readable the instant the
        // tab is tapped, and 520 ms of alpha ramp read as "the app is slow".
        itemsIndexed(days, key = { _, day -> "day-${day.key}" }) { index, day ->
            DayCard(number = index + 2, day = day, filter = filter, country = country)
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
    }
}

@Composable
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
    counts: Map<ImpFilter, Int>,
    country: String,
    countries: List<String>,
    onCountry: (String) -> Unit,
    loading: Boolean,
    onReload: () -> Unit,
    isCurrentWeek: Boolean,
    onPreviousWeek: () -> Unit,
    onThisWeek: () -> Unit,
) {
    val palette = Dossier.colors
    NewsCard(headTag = "01 // WEEK", glyph = "𐰀") {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                rangeLabel,
                Modifier.weight(1f),
                fontFamily = Dossier.fonts.fraunces,
                fontSize = 30.sp,
                lineHeight = 32.sp,
                color = palette.bone,
                maxLines = 1,
            )
            WeekArrow("‹", onPreviousWeek)
        }
        if (!isCurrentWeek) {
            Spacer(Modifier.height(6.dp))
            Text(
                "THIS WEEK",
                Modifier
                    .border(1.dp, palette.up.copy(alpha = 0.7f))
                    .clickable(onClick = onThisWeek)
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                fontFamily = Dossier.fonts.jetbrainsMono,
                fontSize = 9.5.sp,
                letterSpacing = 1.1.sp,
                color = palette.up,
            )
        }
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
            ImportanceSelector(
                selected = filter,
                counts = counts,
                onSelect = onFilter,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(6.dp))
            ReloadChip(loading = loading, onReload = onReload)
        }
        Spacer(Modifier.height(9.dp))
        CountrySelector(selected = country, countries = countries, onSelect = onCountry)
    }
}

/** Square ‹ › control that walks the calendar one week at a time. */
@Composable
private fun WeekArrow(glyph: String, onClick: () -> Unit) {
    val palette = Dossier.colors
    Text(
        glyph,
        Modifier
            .background(palette.bg)
            .border(1.dp, palette.line)
            .clickable(onClick = onClick)
            .padding(horizontal = 11.dp, vertical = 5.dp),
        fontFamily = Dossier.fonts.jetbrainsMono,
        fontSize = 16.sp,
        lineHeight = 18.sp,
        color = palette.bone,
    )
}

/**
 * Importance picker shaped like the country picker: one collapsed row that opens
 * a list, instead of a strip of chips that had to be squeezed on a phone.
 */
@Composable
private fun ImportanceSelector(
    selected: ImpFilter,
    counts: Map<ImpFilter, Int>,
    onSelect: (ImpFilter) -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = Dossier.colors
    var expanded by remember { mutableStateOf(false) }

    Row(
        modifier
            .background(palette.bg)
            .border(1.dp, palette.line)
            .clickable { expanded = !expanded }
            .padding(horizontal = 12.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        MonoLabel("IMP", palette.dim)
        Spacer(Modifier.width(8.dp))
        Text(
            selected.label.uppercase(Locale.ROOT),
            Modifier.weight(1f),
            fontFamily = Dossier.fonts.jetbrainsMono,
            fontSize = 10.5.sp,
            letterSpacing = 1.1.sp,
            color = palette.bone,
            maxLines = 1,
        )
        Text(
            (counts[selected] ?: 0).toString(),
            fontFamily = Dossier.fonts.jetbrainsMono,
            fontSize = 9.5.sp,
            color = palette.red,
        )
        Spacer(Modifier.width(6.dp))
        BentoIcon(Icons.Filled.ExpandMore, "Choose importance", tint = palette.muted, modifier = Modifier.size(16.dp))
    }

    if (!expanded) return

    Dialog(onDismissRequest = { expanded = false }) {
        Column(
            Modifier
                .widthIn(max = 380.dp)
                .fillMaxWidth()
                .background(palette.panel)
                .border(1.dp, palette.lineStrong)
                .padding(16.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    MonoLabel("FILTER BY IMPORTANCE", palette.red)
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
            ImpFilter.entries.forEach { option ->
                val active = option == selected
                Row(
                    Modifier
                        .fillMaxWidth()
                        .background(if (active) palette.panel2 else Color.Transparent)
                        .clickable {
                            onSelect(option)
                            expanded = false
                        }
                        .padding(horizontal = 12.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        option.label,
                        Modifier.weight(1f),
                        fontFamily = Dossier.fonts.jetbrainsMono,
                        fontSize = 11.5.sp,
                        color = if (active) palette.bone else palette.muted,
                    )
                    Text(
                        "${counts[option] ?: 0}",
                        fontFamily = Dossier.fonts.jetbrainsMono,
                        fontSize = 10.sp,
                        color = palette.dim,
                    )
                    Spacer(Modifier.width(8.dp))
                    if (active) BentoIcon(Icons.Filled.Check, "Selected", tint = palette.up, modifier = Modifier.size(16.dp))
                }
            }
        }
    }
}

@Composable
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
        BentoIcon(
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
            .clickable { expanded = !expanded }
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
        BentoIcon(Icons.Filled.ExpandMore, "Choose country", tint = palette.muted, modifier = Modifier.size(16.dp))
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
                shape = Dossier.corner(3.dp),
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
                            BentoIcon(Icons.Filled.Check, "Selected", tint = palette.up, modifier = Modifier.size(16.dp))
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
                    }
                }
            }
        }
    }
}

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
        glyphColor = if (day.isToday) palette.red else if (day.isPast) palette.dim else palette.lineStrong,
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
            }
        }
    }
}

@Composable
private fun ReleasedPill() {
    val palette = Dossier.colors
    Text(
        "RELEASED",
        Modifier
            .clip(Dossier.corner(999.dp))
            .background(palette.up.copy(alpha = 0.14f))
            .border(1.dp, palette.up.copy(alpha = 0.32f), Dossier.corner(999.dp))
            .padding(horizontal = 8.dp, vertical = 2.dp),
        fontFamily = Dossier.fonts.jetbrainsMono,
        fontSize = 8.sp,
        letterSpacing = 1.1.sp,
        color = palette.up,
    )
}

@Composable
private fun ImportanceDot(importance: Int) {
    val palette = Dossier.colors
    val color = when {
        importance >= 1 -> palette.red
        importance == 0 -> palette.muted
        else -> palette.dim
    }
    Box(
        Modifier
            .size(8.dp)
            .background(color)
    )
}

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
    SimpleDateFormat("HH:mm", Locale.US)
        .apply { timeZone = TimeZone.getTimeZone("GMT-04:00") }
        .format(Date(time))

/** Released = its time has passed AND it carries a real actual value (site parity). */
internal fun isReleased(event: EconEvent): Boolean {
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
}

private fun noEventsMessage(filter: ImpFilter, country: String): String {
    val suffix = if (country == "All") "" else " in ${if (country == "ERL") "the EU" else country}"
    return when (filter) {
        ImpFilter.ALL -> "No events$suffix"
        ImpFilter.HIGH -> "No high-importance events$suffix"
        ImpFilter.MEDIUM_PLUS -> "No mid or high importance events$suffix"
        ImpFilter.MEDIUM -> "No medium-importance events$suffix"
        ImpFilter.LOW -> "No low-importance events$suffix"
    }
}
