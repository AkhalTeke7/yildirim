package com.pricealert.dossier.ui.journal

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.pricealert.dossier.ui.i18n.Text
import com.pricealert.dossier.ui.theme.Dossier
import com.pricealert.dossier.ui.theme.corner
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter

/** Calendar days match journalTradeDate (including legacy records without a stored day). */
@Composable
internal fun JournalDateRange(filters: JournalFilters, onChange: (JournalFilters) -> Unit) {
    val b = if (Dossier.bentoMode) Dossier.bento else null
    val palette = Dossier.colors
    val ink = b?.ink ?: palette.bone
    val surface = b?.surface2 ?: palette.panel2
    val shape = if (b != null) RoundedCornerShape(16.dp) else Dossier.corner(8.dp)
    var editing by remember { mutableStateOf<String?>(null) }
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf("From" to filters.fromDate, "To" to filters.toDate).forEach { (label, day) ->
            Column(Modifier.weight(1f).clip(shape).background(surface).clickable { editing = label }.padding(10.dp)) {
                Text(label, color = b?.inkSoft ?: palette.muted, fontSize = 11.sp)
                Text(day.ifEmpty { "Choose date" }, color = ink, fontSize = 14.sp)
            }
        }
    }
    val label = editing ?: return
    val from = label == "From"
    val selected = if (from) filters.fromDate else filters.toDate
    val bound = if (from) filters.toDate else filters.fromDate
    val today = LocalDate.now().toString()
    val start = selected.ifBlank { if (bound.isNotBlank() && (if (from) today > bound else today < bound)) bound else today }
    var month by remember(label) { mutableStateOf(YearMonth.from(LocalDate.parse(start))) }
    val pick: (String) -> Unit = { value ->
        editing = null
        onChange(if (from) filters.copy(fromDate = value) else filters.copy(toDate = value))
    }
    Dialog(onDismissRequest = { editing = null }) {
        Column(Modifier.widthIn(max = 360.dp).fillMaxWidth().clip(shape).background(b?.surface ?: palette.panel)
            .verticalScroll(rememberScrollState()).padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("$label date", color = ink, fontFamily = if (b == null) Dossier.fonts.fraunces else Dossier.fonts.inter, fontSize = 20.sp)
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                CalendarStep("«", "Previous year", ink) { month = month.minusYears(1) }
                CalendarStep("‹", "Previous month", ink) { month = month.minusMonths(1) }
                Text(month.format(DateTimeFormatter.ofPattern("MMM yyyy")), color = ink, fontSize = 14.sp)
                CalendarStep("›", "Next month", ink) { month = month.plusMonths(1) }
                CalendarStep("»", "Next year", ink) { month = month.plusYears(1) }
            }
            Row { listOf("Mo", "Tu", "We", "Th", "Fr", "Sa", "Su").forEach { Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { Text(it, color = ink, fontSize = 11.sp) } } }
            val offset = month.atDay(1).dayOfWeek.value - 1
            repeat((offset + month.lengthOfMonth() + 6) / 7) { week ->
                Row {
                    repeat(7) { column ->
                        val day = week * 7 + column - offset + 1
                        if (day !in 1..month.lengthOfMonth()) Spacer(Modifier.weight(1f)) else {
                            val date = month.atDay(day).toString()
                            val enabled = bound.isBlank() || (if (from) date <= bound else date >= bound)
                            Box(Modifier.weight(1f).height(40.dp).clip(shape)
                                .background(if (date == selected) (b?.accent ?: palette.filled) else surface)
                                .clickable(enabled = enabled) { pick(date) }.semantics { contentDescription = date }, contentAlignment = Alignment.Center) {
                                Text(day.toString(), color = if (date == selected) (b?.onAccent ?: palette.onFilled) else ink.copy(alpha = if (enabled) 1f else .35f))
                            }
                        }
                    }
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                CalendarStep("Clear date", "Clear date", ink) { pick("") }
                CalendarStep("Cancel", "Cancel", ink) { editing = null }
            }
        }
    }
}

@Composable
private fun CalendarStep(text: String, description: String, ink: Color, onClick: () -> Unit) {
    Box(Modifier.sizeIn(minWidth = 32.dp, minHeight = 40.dp).clickable(onClick = onClick)
        .semantics { contentDescription = description }, contentAlignment = Alignment.Center) { Text(text, color = ink) }
}
