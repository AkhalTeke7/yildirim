package com.pricealert.dossier.ui.sessions
import com.pricealert.dossier.ui.theme.corner

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import com.pricealert.dossier.ui.i18n.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pricealert.dossier.data.sessions.MarketSessions
import com.pricealert.dossier.data.sessions.SessionRow
import com.pricealert.dossier.data.sessions.SessionSegment
import com.pricealert.dossier.data.sessions.SessionsView
import com.pricealert.dossier.ui.components.DossierCard
import com.pricealert.dossier.ui.components.MonoLabel
import com.pricealert.dossier.ui.components.SectionLabel
import com.pricealert.dossier.ui.theme.Dossier
import kotlinx.coroutines.delay
import java.time.Instant

/**
 * The trading day, drawn the way the website draws it.
 *
 * Everything in this section comes from [MarketSessions], which converts each
 * floor's own opening hours into the phone's timezone for the current instant —
 * so a daylight-saving change in London moves the row, and nothing here has to
 * know what time it is in New York.
 *
 * It is a *section*, not a page: the Markets screen carries it under its own
 * heading, so it takes no scroll container of its own and draws no page title.
 * `showHeader` is what tells the two apart.
 */
@Composable
fun SessionsSection(showHeader: Boolean = true) {
    val palette = Dossier.colors
    var now by remember { mutableStateOf(Instant.now()) }
    // The countdowns are the only live part of the page: a minute's resolution is
    // all the sheet promises, so a slow tick is enough.
    LaunchedEffect(Unit) {
        while (true) {
            delay(30_000)
            now = Instant.now()
        }
    }
    val view = remember(now) { MarketSessions.view(now) }

    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Column {
            if (showHeader) {
                SectionLabel(rune = "𐰖", text = "Market sessions")
                Text(
                    "Trading hours",
                    fontFamily = Dossier.fonts.fraunces,
                    fontWeight = FontWeight.Bold,
                    fontSize = 27.sp,
                    color = palette.bone,
                )
                Spacer(Modifier.height(4.dp))
            }
            Text(
                "All times in ${view.zoneLabel} · ${view.utcOffset}",
                fontFamily = Dossier.fonts.jetbrainsMono,
                fontSize = 11.sp,
                color = palette.muted,
            )
            Spacer(Modifier.height(12.dp))
            ClockCard(view)
        }

        DossierCard {
            MonoLabel("24-hour view", palette.dim)
            Spacer(Modifier.height(10.dp))
            HourScale()
            Spacer(Modifier.height(6.dp))
            SessionBars(view)
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .size(width = 18.dp, height = 12.dp)
                        .clip(Dossier.corner(3.dp))
                        .background(palette.up.copy(alpha = 0.22f))
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    "London + New York overlap",
                    fontFamily = Dossier.fonts.inter,
                    fontSize = 11.5.sp,
                    color = palette.muted,
                )
            }
        }

        DossierCard {
            view.rows.forEachIndexed { index, row ->
                if (index > 0) {
                    Box(Modifier.fillMaxWidth().height(1.dp).background(palette.lineFaint))
                }
                SessionLine(row)
            }
        }

        Text(
            view.note,
            fontFamily = Dossier.fonts.jetbrainsMono,
            fontSize = 9.5.sp,
            lineHeight = 15.sp,
            color = palette.dim,
            modifier = Modifier.padding(start = 2.dp, end = 2.dp, bottom = 18.dp),
        )
    }
}

/**
 * A status pill: an **opaque** tint of its own state on the panel, a border in the
 * same tone, and the palette's strongest text colour on top of it.
 *
 * The old pill was `line.copy(alpha = …)` with `muted` writing — a grey box with grey
 * text. On the day palette that is about 3:1, which is what made "NEW YORK SESSION"
 * unreadable; a transparent wash of the hairline colour can never carry text.
 */
@Composable
private fun StatusPill(
    label: String,
    tone: Color,
    fontSize: TextUnit = 9.sp,
    horizontal: Dp = 9.dp,
    vertical: Dp = 4.dp,
) {
    val palette = Dossier.colors
    Row(
        Modifier
            .clip(Dossier.corner(999.dp))
            .background(mix(palette.panel2, tone, 0.16f))
            .border(1.dp, mix(palette.panel2, tone, 0.55f), Dossier.corner(999.dp))
            .padding(horizontal = horizontal, vertical = vertical),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(6.dp).clip(CircleShape).background(tone))
        Spacer(Modifier.width(6.dp))
        Text(
            label,
            fontFamily = Dossier.fonts.jetbrainsMono,
            fontSize = fontSize,
            letterSpacing = 1.sp,
            color = palette.bone,
            maxLines = 1,
        )
    }
}

/** Blends [tone] into [base] and keeps it opaque: a tint, not a wash. */
private fun mix(base: Color, tone: Color, amount: Float): Color {
    val a = amount.coerceIn(0f, 1f)
    return Color(
        red = base.red * (1 - a) + tone.red * a,
        green = base.green * (1 - a) + tone.green * a,
        blue = base.blue * (1 - a) + tone.blue * a,
        alpha = 1f,
    )
}

/** Clock, state pill and the plain-language line under both. */
@Composable
private fun ClockCard(view: SessionsView) {
    val palette = Dossier.colors
    DossierCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                view.clock,
                fontFamily = Dossier.fonts.jetbrainsMono,
                fontWeight = FontWeight.Medium,
                fontSize = 40.sp,
                color = palette.bone,
                modifier = Modifier.weight(1f),
            )
            StatusPill(
                label = view.overlap.label,
                tone = toneColor(view.overlap.tone, palette.bone, palette.muted, palette.red, palette.up),
                fontSize = 9.5.sp,
                horizontal = 10.dp,
                vertical = 6.dp,
            )
        }
        Spacer(Modifier.height(8.dp))
        Text(
            view.overlap.note,
            fontFamily = Dossier.fonts.inter,
            fontSize = 13.sp,
            lineHeight = 19.sp,
            color = palette.bone,
            modifier = Modifier.padding(end = 6.dp),
        )
    }
}

/** 00 06 12 18 24 — the ruler the bars hang from. */
@Composable
private fun HourScale() {
    val palette = Dossier.colors
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        listOf("00", "06", "12", "18", "24").forEach { label ->
            Text(
                label,
                fontFamily = Dossier.fonts.jetbrainsMono,
                fontSize = 9.5.sp,
                color = palette.muted,
            )
        }
    }
}

/**
 * One rounded bar per floor, split where a session crosses midnight, with the
 * London/New York overlap behind them and a hairline at "now".
 */
@Composable
private fun SessionBars(view: SessionsView) {
    val palette = Dossier.colors
    val overlapColor = palette.up
    Canvas(Modifier.fillMaxWidth().height((view.rows.size * 34).dp)) {
        val span = 1440f
        val width = size.width
        fun x(minute: Int) = (minute.coerceIn(0, 1440) / span) * width
        val rowHeight = size.height / view.rows.size
        val barHeight = 11.dp.toPx()

        // Faint hour rules, the same 6-hour steps the ruler above shows.
        listOf(0, 360, 720, 1080, 1440).forEach { minute ->
            drawLine(
                color = palette.lineStrong.copy(alpha = 0.35f),
                start = Offset(x(minute), 0f),
                end = Offset(x(minute), size.height),
                strokeWidth = 1f,
            )
        }
        view.overlap.segments.forEach { segment: SessionSegment ->
            drawRoundRect(
                color = overlapColor.copy(alpha = 0.16f),
                topLeft = Offset(x(segment.startMinute), 0f),
                size = Size((x(segment.endMinute) - x(segment.startMinute)).coerceAtLeast(2f), size.height),
                cornerRadius = CornerRadius(6f, 6f),
            )
        }
        view.rows.forEachIndexed { index, row ->
            val top = rowHeight * index + (rowHeight - barHeight) / 2f
            val color = toneColor(row.tone, palette.bone, palette.muted, palette.red, palette.up)
            row.segments.forEach { segment ->
                val start = x(segment.startMinute)
                val endX = x(segment.endMinute)
                drawRoundRect(
                    color = color,
                    topLeft = Offset(start, top),
                    size = Size((endX - start).coerceAtLeast(barHeight * 0.6f), barHeight),
                    cornerRadius = CornerRadius(barHeight / 2f, barHeight / 2f),
                )
            }
        }
        // Where we are in the day, as a line and a dot on the ruler.
        val nowX = x(minutesNow(view))
        drawLine(
            color = palette.bone.copy(alpha = 0.7f),
            start = Offset(nowX, 0f),
            end = Offset(nowX, size.height),
            strokeWidth = 1.4f,
        )
        drawCircle(color = palette.bone, radius = 3.5.dp.toPx(), center = Offset(nowX, 6.dp.toPx()))
    }
}

/** A row each: colour dot, city, hours, state pill and the countdown. */
@Composable
private fun SessionLine(row: SessionRow) {
    val palette = Dossier.colors
    val color = toneColor(row.tone, palette.bone, palette.muted, palette.red, palette.up)
    Row(
        Modifier.fillMaxWidth().padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(color))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                row.city,
                fontFamily = Dossier.fonts.fraunces,
                fontWeight = FontWeight.Bold,
                fontSize = 17.sp,
                color = palette.bone,
            )
            Text(
                "${row.opensAt} – ${row.closesAt}",
                fontFamily = Dossier.fonts.jetbrainsMono,
                fontSize = 11.sp,
                color = palette.muted,
            )
        }
        Column(horizontalAlignment = Alignment.End) {
            StatusPill(
                label = if (row.openNow) "OPEN" else "CLOSED",
                tone = if (row.openNow) palette.up else palette.muted,
            )
            Spacer(Modifier.height(5.dp))
            Text(
                row.hint,
                fontFamily = Dossier.fonts.jetbrainsMono,
                fontSize = 10.sp,
                color = palette.muted,
            )
        }
    }
}

/** The four fixed tones the sheet paints floors with, resolved against a theme. */
private fun toneColor(tone: String, bone: Color, muted: Color, red: Color, up: Color): Color = when (tone) {
    "red" -> red
    "up" -> up
    "bone" -> bone
    else -> muted
}

/** Minutes since midnight in the displayed zone, for the "now" rule. */
private fun minutesNow(view: SessionsView): Int {
    val parts = view.clock.split(":")
    val hours = parts.getOrNull(0)?.toIntOrNull() ?: 0
    val minutes = parts.getOrNull(1)?.toIntOrNull() ?: 0
    return (hours * 60 + minutes).coerceIn(0, 1439)
}
