package com.pricealert.dossier.ui.ai

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import com.pricealert.dossier.ui.i18n.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pricealert.dossier.ui.theme.Dossier

@Composable
internal fun MarkdownContent(markdown: String) {
    val palette = Dossier.colors
    val lines = markdown.replace("\r\n", "\n").lines()
    Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
        var index = 0
        while (index < lines.size) {
            val line = lines[index]
            when {
                line.isBlank() -> index++
                line.trimStart().startsWith("```") -> {
                    index++
                    val code = buildList {
                        while (index < lines.size && !lines[index].trimStart().startsWith("```")) add(lines[index++])
                        if (index < lines.size) index++
                    }.joinToString("\n")
                    Box(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(6.dp)).background(palette.bg)
                            .border(1.dp, palette.line, RoundedCornerShape(6.dp)).padding(10.dp),
                    ) {
                        Text(code, fontFamily = Dossier.fonts.jetbrainsMono, fontSize = 11.sp,
                            lineHeight = 16.sp, color = palette.muted)
                    }
                }
                index + 1 < lines.size && isTableSeparator(lines[index + 1]) && line.contains('|') -> {
                    val rows = mutableListOf(splitCells(line))
                    index += 2
                    while (index < lines.size && lines[index].contains('|') && lines[index].isNotBlank()) {
                        rows += splitCells(lines[index++])
                    }
                    MarkdownTable(rows)
                }
                line.trimStart().startsWith(">") -> {
                    val quote = buildList {
                        while (index < lines.size && lines[index].trimStart().startsWith(">")) {
                            add(lines[index++].trimStart().removePrefix(">").trim())
                        }
                    }
                    MarkdownCallout(quote)
                }
                isCalloutLine(line) -> {
                    MarkdownCallout(listOf(line.trim()))
                    index++
                }
                Regex("^\\s{0,3}#{1,6}\\s+").containsMatchIn(line) -> {
                    val level = line.takeWhile { it == '#' }.length.coerceIn(1, 6)
                    val title = line.trim().removePrefix("#".repeat(level)).trim()
                    Text(inlineMarkdown(title), fontFamily = Dossier.fonts.spaceGrotesk,
                        fontWeight = FontWeight.SemiBold, fontSize = when (level) { 1 -> 19.sp; 2 -> 17.sp; else -> 15.sp },
                        lineHeight = 22.sp, color = palette.bone)
                    index++
                }
                isListLine(line) -> {
                    val item = line.trim().replace(Regex("^(?:[-*+]\\s+|\\d+[.)]\\s+)"), "")
                    Row(verticalAlignment = Alignment.Top) {
                        Text("•", color = palette.red, fontSize = 15.sp, lineHeight = 20.sp)
                        Spacer(Modifier.width(8.dp))
                        Text(inlineMarkdown(item), fontFamily = Dossier.fonts.inter, fontSize = 13.sp,
                            lineHeight = 19.sp, color = palette.bone, modifier = Modifier.weight(1f))
                    }
                    index++
                }
                else -> {
                    val paragraph = buildList {
                        while (index < lines.size && lines[index].isNotBlank() && !startsBlock(lines, index)) add(lines[index++].trim())
                    }.joinToString(" ")
                    if (paragraph.isNotBlank()) Text(
                        inlineMarkdown(paragraph), fontFamily = Dossier.fonts.inter, fontSize = 13.5.sp,
                        lineHeight = 20.sp, color = palette.bone,
                    ) else index++
                }
            }
        }
    }
}

@Composable
private fun MarkdownTable(rows: List<List<String>>) {
    val palette = Dossier.colors
    if (rows.isEmpty()) return
    val columns = rows.maxOfOrNull { it.size }?.coerceAtLeast(1) ?: 1
    val width = if (columns <= 2) 136.dp else 112.dp
    Column(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
            .clip(RoundedCornerShape(6.dp)).border(1.dp, palette.line, RoundedCornerShape(6.dp)),
    ) {
        rows.forEachIndexed { rowIndex, row ->
            Row {
                repeat(columns) { columnIndex ->
                    val value = row.getOrElse(columnIndex) { "" }.trim()
                    Box(
                        Modifier.width(width).background(if (rowIndex == 0) palette.panel2 else palette.panel)
                            .border(.5.dp, palette.line, RoundedCornerShape(0.dp)).padding(horizontal = 8.dp, vertical = 7.dp),
                    ) {
                        Text(
                            inlineMarkdown(value),
                            fontFamily = if (rowIndex == 0) Dossier.fonts.spaceGrotesk else Dossier.fonts.inter,
                            fontWeight = if (rowIndex == 0) FontWeight.SemiBold else FontWeight.Normal,
                            fontSize = 11.5.sp, lineHeight = 16.sp,
                            color = if (rowIndex == 0) palette.bone else palette.muted,
                            maxLines = 4, overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MarkdownCallout(lines: List<String>) {
    val palette = Dossier.colors
    val first = lines.firstOrNull().orEmpty()
    val label = when {
        first.contains("tip", true) || first.contains("نکته", true) || first.contains("پیشنهاد", true) -> "TIP"
        first.contains("warn", true) || first.contains("هشدار", true) -> "WARNING"
        first.contains("risk", true) || first.contains("ریسک", true) -> "RISK"
        else -> "NOTE"
    }
    val accent = when (label) {
        "WARNING", "RISK" -> palette.red
        "TIP" -> palette.up
        else -> palette.red
    }
    val content = lines.mapIndexed { index, line ->
        if (index == 0) line.replace(Regex("^(?:tip|note|warning|risk|نکته|توجه|هشدار|ریسک)\\s*[:：-]?\\s*", RegexOption.IGNORE_CASE), "") else line
    }.filter(String::isNotBlank).joinToString(" ").ifBlank { lines.joinToString(" ") }
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(6.dp)).background(accent.copy(alpha = .09f))
            .border(1.dp, accent.copy(alpha = .4f), RoundedCornerShape(6.dp)).padding(10.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Box(Modifier.size(4.dp).clip(RoundedCornerShape(2.dp)).background(accent))
        Spacer(Modifier.width(8.dp))
        Column {
            Text(label, fontFamily = Dossier.fonts.jetbrainsMono, fontWeight = FontWeight.Bold,
                fontSize = 9.sp, letterSpacing = 1.sp, color = accent)
            Text(inlineMarkdown(content), fontFamily = Dossier.fonts.inter, fontSize = 12.5.sp,
                lineHeight = 18.sp, color = palette.bone)
        }
    }
}

private fun isCalloutLine(line: String): Boolean {
    val value = line.trim().removePrefix("> ").trim()
    return value.startsWith("💡") || value.startsWith("⚠") || value.startsWith("✅") ||
        Regex("^(?:\\*\\*)?(?:tip|note|warning|risk|نکته|توجه|هشدار|ریسک)(?:\\*\\*)?\\s*[:：-]", RegexOption.IGNORE_CASE).containsMatchIn(value)
}

private fun isListLine(line: String): Boolean =
    Regex("^\\s{0,3}(?:[-*+]\\s+|\\d+[.)]\\s+)").containsMatchIn(line)

private fun startsBlock(lines: List<String>, index: Int): Boolean {
    val line = lines[index]
    return line.trimStart().startsWith("```") || line.trimStart().startsWith(">") ||
        Regex("^\\s{0,3}#{1,6}\\s+").containsMatchIn(line) || isListLine(line) || isCalloutLine(line) ||
        (index + 1 < lines.size && line.contains('|') && isTableSeparator(lines[index + 1]))
}

private fun isTableSeparator(line: String): Boolean {
    val cells = splitCells(line)
    return cells.isNotEmpty() && cells.all { it.matches(Regex(":?-{3,}:?")) }
}

private fun splitCells(line: String): List<String> = line.trim().trim('|').split('|').map(String::trim)

@Composable
private fun inlineMarkdown(source: String): AnnotatedString {
    val palette = Dossier.colors
    val fonts = Dossier.fonts
    return buildAnnotatedString {
    val pattern = Regex("(\\*\\*.+?\\*\\*|__.+?__|~~.+?~~|`[^`]+`|(?<!\\*)\\*[^*]+\\*(?!\\*))")
    var cursor = 0
    pattern.findAll(source).forEach { match ->
        append(source.substring(cursor, match.range.first))
        val token = match.value
        when {
            token.startsWith("**") || token.startsWith("__") -> pushStyle(SpanStyle(fontWeight = FontWeight.Bold)).also {
                append(token.substring(2, token.length - 2)); pop()
            }
            token.startsWith("~~") -> pushStyle(SpanStyle(color = palette.dim)).also {
                append(token.substring(2, token.length - 2)); pop()
            }
            token.startsWith('`') -> pushStyle(SpanStyle(fontFamily = fonts.jetbrainsMono, color = palette.red, background = palette.panel2)).also {
                append(token.substring(1, token.length - 1)); pop()
            }
            else -> pushStyle(SpanStyle(fontWeight = FontWeight.Medium, fontStyle = androidx.compose.ui.text.font.FontStyle.Italic)).also {
                append(token.substring(1, token.length - 1)); pop()
            }
        }
        cursor = match.range.last + 1
    }
    if (cursor < source.length) append(source.substring(cursor))
}
    }
