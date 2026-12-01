package com.pricealert.dossier.ui.bento

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pricealert.dossier.ui.i18n.Text
import com.pricealert.dossier.ui.journal.JournalFilters
import com.pricealert.dossier.ui.theme.Dossier

/** Identical compact controls on journal and analysis; no state is copied between them. */
@Composable
internal fun BentoJournalFilterBar(
    filters: JournalFilters,
    pairs: List<String>,
    strategies: List<String>,
    onChange: (JournalFilters) -> Unit,
) {
    val b = Dossier.bento
    BentoTileCard(wide = true, radius = 20.dp, pad = BentoPad.SMALL) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth().height(52.dp).clip(RoundedCornerShape(15.dp))
                .background(b.surface2).padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                BentoGlyph("search", size = 20.dp, tint = b.inkSoft, decorated = false)
                Spacer(Modifier.width(10.dp))
                BasicTextField(filters.search, { onChange(filters.copy(search = it)) },
                    modifier = Modifier.weight(1f).semantics { contentDescription = "Search trades" },
                    singleLine = true, textStyle = TextStyle(color = b.ink, fontFamily = Dossier.fonts.inter, fontSize = 14.sp),
                    cursorBrush = SolidColor(b.accentDeep), decorationBox = { inner ->
                        Box { if (filters.search.isEmpty()) Text("Search pair, strategy, notes…", fontSize = 14.sp, color = b.inkDim, maxLines = 1); inner() }
                    })
            }
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                if (maxWidth >= 460.dp) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        BentoJournalFilterSelect("All pairs", filters.pair, pairs, Modifier.weight(1f)) { onChange(filters.copy(pair = it)) }
                        BentoJournalFilterSelect("All outcomes", filters.outcome, listOf("WIN", "LOSS", "BE", "OPEN", "ANALYSIS"), Modifier.weight(1f)) { onChange(filters.copy(outcome = it)) }
                        BentoJournalFilterSelect("All strategies", filters.strategy, strategies, Modifier.weight(1f)) { onChange(filters.copy(strategy = it)) }
                    }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            BentoJournalFilterSelect("All pairs", filters.pair, pairs, Modifier.weight(1f)) { onChange(filters.copy(pair = it)) }
                            BentoJournalFilterSelect("All outcomes", filters.outcome, listOf("WIN", "LOSS", "BE", "OPEN", "ANALYSIS"), Modifier.weight(1f)) { onChange(filters.copy(outcome = it)) }
                        }
                        BentoJournalFilterSelect("All strategies", filters.strategy, strategies, Modifier.fillMaxWidth()) { onChange(filters.copy(strategy = it)) }
                    }
                }
            }
        }
    }
}

@Composable
private fun BentoJournalFilterSelect(label: String, value: String, options: List<String>, modifier: Modifier, onChange: (String) -> Unit) {
    val b = Dossier.bento
    var expanded by remember { mutableStateOf(false) }
    Box(modifier) {
        Row(Modifier.fillMaxWidth().height(52.dp).clip(RoundedCornerShape(15.dp)).background(b.surface2)
            .semantics { contentDescription = label }.clickable { expanded = true }.padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Text(value.ifBlank { label }, Modifier.weight(1f), fontFamily = Dossier.fonts.inter, fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold, color = b.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
            BentoGlyph("chevronDown", size = 18.dp, tint = b.ink, decorated = false)
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            (listOf("" to label) + (options + value).filter(String::isNotBlank).distinct().map { it to it }).forEach { (id, name) ->
                DropdownMenuItem(
                    text = { Text(name) },
                    trailingIcon = if (id == value) ({ BentoTickMark(size = 24.dp) }) else null,
                    onClick = { expanded = false; onChange(id) },
                )
            }
        }
    }
}
