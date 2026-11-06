package com.pricealert.dossier.ui.ai

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.ui.text.style.TextDecoration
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
                isRuleLine(line) -> {
                    Box(Modifier.fillMaxWidth().height(1.dp).background(palette.line))
                    index++
                }
                HEADING_LINE.containsMatchIn(line) -> {
                    val level = line.takeWhile { it == '#' }.length.coerceIn(1, 6)
                    val title = line.trim().removePrefix("#".repeat(level)).trim()
                    Text(inlineMarkdown(title), fontFamily = Dossier.fonts.spaceGrotesk,
                        fontWeight = FontWeight.SemiBold, fontSize = when (level) { 1 -> 19.sp; 2 -> 17.sp; else -> 15.sp },
                        lineHeight = 22.sp, color = palette.bone)
                    index++
                }
                isListLine(line) -> {
                    val match = LIST_LINE.find(line)
                    val marker = match?.groupValues?.get(1) ?: "-"
                    val body = match?.groupValues?.get(2) ?: line.trim()
                    val task = TASK_LINE.find(body)
                    val bullet = when {
                        task != null -> if (task.groupValues[1].isBlank()) "☐" else "☑"
                        marker.first().isDigit() -> marker
                        else -> "•"
                    }
                    val text = task?.groupValues?.get(2) ?: body
                    val depth = (line.takeWhile { it == ' ' }.length / 2).coerceAtMost(3)
                    Row(
                        verticalAlignment = Alignment.Top,
                        modifier = Modifier.padding(start = (depth * 10).dp),
                    ) {
                        Text(bullet, color = palette.red, fontSize = 13.sp, lineHeight = 19.sp,
                            fontWeight = if (marker.first().isDigit()) FontWeight.Medium else FontWeight.Normal)
                        Spacer(Modifier.width(8.dp))
                        Text(inlineMarkdown(text), fontFamily = Dossier.fonts.inter, fontSize = 13.sp,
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
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        // Narrow tables fill the bubble; wide ones keep a readable minimum and
        // scroll sideways rather than squeezing every cell into a sliver.
        val cellWidth = maxOf(104.dp, maxWidth / columns.toFloat())
        Column(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
                .clip(RoundedCornerShape(6.dp)).border(1.dp, palette.line, RoundedCornerShape(6.dp)),
        ) {
            rows.forEachIndexed { rowIndex, row ->
                Row {
                    repeat(columns) { columnIndex ->
                        val value = row.getOrElse(columnIndex) { "" }.trim()
                        Box(
                            Modifier.width(cellWidth).background(if (rowIndex == 0) palette.panel2 else palette.panel)
                                .border(.5.dp, palette.line, RoundedCornerShape(0.dp)).padding(horizontal = 8.dp, vertical = 7.dp),
                        ) {
                            Text(
                                inlineMarkdown(value),
                                fontFamily = if (rowIndex == 0) Dossier.fonts.spaceGrotesk else Dossier.fonts.inter,
                                fontWeight = if (rowIndex == 0) FontWeight.SemiBold else FontWeight.Normal,
                                fontSize = 11.5.sp, lineHeight = 16.sp,
                                color = if (rowIndex == 0) palette.bone else palette.muted,
                            )
                        }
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
        first.contains("important", true) -> "IMPORTANT"
        first.contains("warn", true) || first.contains("caution", true) || first.contains("هشدار", true) -> "WARNING"
        first.contains("risk", true) || first.contains("ریسک", true) -> "RISK"
        else -> "NOTE"
    }
    val accent = if (label == "TIP") palette.up else palette.red
    // Strip the [!TIP] / TIP: / emoji prefix but keep the block structure, so a
    // tip with bullets or a second paragraph no longer becomes one run-on line.
    val content = lines.mapIndexed { index, line ->
        val cleaned = if (index == 0) CALLOUT_PREFIX.replace(line, "") else line
        cleaned.trim().trimStart('💡', '⚠', '️', '✅', '🔴', '📌', '🚨', ' ')
    }.filter(String::isNotBlank)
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
            if (content.isNotEmpty()) {
                Spacer(Modifier.height(3.dp))
                MarkdownContent(content.joinToString("\n"))
            }
        }
    }
}

private fun isCalloutLine(line: String): Boolean {
    val value = line.trim().removePrefix(">").trim()
    return value.startsWith("💡") || value.startsWith("⚠") || value.startsWith("✅") ||
        CALLOUT_PREFIX.containsMatchIn(value)
}

private val CALLOUT_PREFIX = Regex(
    "^\\s*\\**\\s*(?:\\[!\\s*(?:note|tip|important|warning|caution|risk)\\]\\s*[:：-]?|" +
        "(?:tip|note|important|warning|caution|risk|نکته|توجه|هشدار|ریسک)\\s*[:：-])\\s*\\**\\s*",
    RegexOption.IGNORE_CASE,
)

private val HEADING_LINE = Regex("^\\s{0,3}#{1,6}\\s+")
private val LIST_LINE = Regex("^\\s*([-*+]|\\d+[.)])\\s+(.*)$")
private val TASK_LINE = Regex("^\\[([ xX])]\\s+(.*)$")
private val RULE_LINE = Regex("^\\s{0,3}([-*_])(?:\\s*\\1){2,}\\s*$")

private fun isListLine(line: String): Boolean = LIST_LINE.containsMatchIn(line)

private fun isRuleLine(line: String): Boolean = RULE_LINE.containsMatchIn(line)

private fun startsBlock(lines: List<String>, index: Int): Boolean {
    val line = lines[index]
    return line.trimStart().startsWith("```") || line.trimStart().startsWith(">") ||
        HEADING_LINE.containsMatchIn(line) || isListLine(line) || isCalloutLine(line) || isRuleLine(line) ||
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
    val pattern = Regex("(\\*\\*.+?\\*\\*|__.+?__|~~.+?~~|`[^`]+`|\\[[^\\]]+\\]\\([^)]+\\)|(?<!\\*)\\*[^*]+\\*(?!\\*))")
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
            token.startsWith('[') -> pushStyle(
                SpanStyle(color = palette.red, textDecoration = TextDecoration.Underline),
            ).also {
                append(token.substringAfter('[').substringBefore(']')); pop()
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
