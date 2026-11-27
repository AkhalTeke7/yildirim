package com.pricealert.dossier.ui.ai
import com.pricealert.dossier.ui.theme.corner

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.CompositionLocalProvider
import com.pricealert.dossier.ui.i18n.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import org.json.JSONObject
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.TextUnit
import com.pricealert.dossier.ui.theme.Dossier

private data class MarkdownChartData(val type: String, val title: String, val labels: List<String>, val values: List<Double>)

private fun parseMarkdownChart(code: String): MarkdownChartData? {
    if (code.length > 12000) return null
    return try {
        val json = JSONObject(code)
        val type = json.optString("type")
        val labels = json.getJSONArray("labels")
        val values = json.getJSONArray("values")
        if (type !in listOf("bar", "line") || labels.length() !in 1..20 || labels.length() != values.length()) return null
        val names = (0 until labels.length()).map { i -> labels.get(i) as? String ?: return null }
        val numbers = (0 until values.length()).map { i -> (values.get(i) as? Number)?.toDouble() ?: return null }
        if (names.any { it.length > 60 } || numbers.any { !it.isFinite() || kotlin.math.abs(it) > 1e12 }) return null
        MarkdownChartData(type, json.optString("title").take(120), names, numbers)
    } catch (_: Exception) { null }
}

@Composable
private fun MarkdownChart(chart: MarkdownChartData) {
    val ink = LocalMarkdownTone.current?.ink ?: Dossier.colors.bone
    val accent = Dossier.colors.accent
    Column(Modifier.fillMaxWidth().border(1.dp, ink.copy(alpha = .35f), RoundedCornerShape(10.dp)).padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (chart.title.isNotBlank()) Text(chart.title, color = ink, fontWeight = FontWeight.Bold)
        Canvas(Modifier.fillMaxWidth().height(150.dp)) {
            val low = minOf(0.0, chart.values.minOrNull() ?: 0.0)
            val high = maxOf(0.0, chart.values.maxOrNull() ?: 0.0)
            val span = (high - low).coerceAtLeast(1e-9)
            fun y(v: Double) = size.height - 8.dp.toPx() - ((v - low) / span).toFloat() * (size.height - 16.dp.toPx())
            val step = size.width / chart.values.size
            drawLine(ink.copy(alpha = .5f), Offset(0f, y(0.0)), Offset(size.width, y(0.0)), 1.dp.toPx())
            chart.values.forEachIndexed { i, v ->
                val x = step * (i + .5f)
                if (chart.type == "bar") {
                    val top = minOf(y(v), y(0.0))
                    drawRect(accent, Offset(x - step * .32f, top), Size(step * .64f, kotlin.math.abs(y(v) - y(0.0)).coerceAtLeast(1.dp.toPx())))
                } else {
                    if (i > 0) drawLine(accent, Offset(step * (i - .5f), y(chart.values[i - 1])), Offset(x, y(v)), 2.dp.toPx())
                    drawCircle(accent, 3.dp.toPx(), Offset(x, y(v)))
                }
            }
        }
        Text(chart.labels.indices.joinToString("  ·  ") { "${chart.labels[it]}: ${chart.values[it]}" }, color = ink, fontSize = 12.sp, lineHeight = 17.sp)
    }
}

private const val TAG_URL = "md-url"
private const val TAG_SPOILER = "md-spoiler"

/** Fixed gold pair — readable on the dark page, the teal tile and light themes alike. */
private val HIGHLIGHT = Color(0xFFFFD54F)
private val HIGHLIGHT_INK = Color(0xFF1A1A1A)

/**
 * Markdown for the AI console - the phone's half of the same grammar the web
 * dashboard renders (app/src/main/assets/remote/js/markdown.js).
 *
 * Subset, on purpose and in the spirit of jlevy/markform: plain text in, a strict
 * documented grammar, no raw HTML. HTML comments are invisible, spoilers are
 * masked until tapped, and every link must be absolute http(s) — or, when
 * [LocalHttpsOnlyLinks] is set by an admin-authored article, https only.
 */
private val PERSIAN_SCRIPT = Regex("[\u0600-\u06FF\uFB50-\uFDFF\uFE70-\uFEFF]")
@Composable
private fun persianAware(text: String, fallback: androidx.compose.ui.text.font.FontFamily): androidx.compose.ui.text.font.FontFamily =
    if (PERSIAN_SCRIPT.containsMatchIn(text)) Dossier.fonts.vazirmatn else fallback

@Composable
internal fun MarkdownContent(markdown: String, httpsOnly: Boolean = false) {
    CompositionLocalProvider(LocalHttpsOnlyLinks provides httpsOnly) { MarkdownContentBody(markdown) }
}

/**
 * Whether links in the text under this composable are limited to `https://`.
 *
 * The AI screen renders the model's own answer; the inbox renders admin-authored
 * articles, where "https only" is a hard rule. Carrying it in a local rather than
 * as a parameter means the dozen helpers between the entry point and the click
 * handler cannot each forget to pass it along.
 */
internal val LocalHttpsOnlyLinks = androidx.compose.runtime.staticCompositionLocalOf { false }

/**
 * Optional recolour for the markdown body. Bento renders the AI answer on a
 * teal tile in every theme (the direction approved in the AI-motion board), so
 * the ink family has to follow the tile rather than the page — Day's page ink
 * would vanish on it.
 */
internal class MarkdownTone(
    val ink: androidx.compose.ui.graphics.Color,
    val soft: androidx.compose.ui.graphics.Color,
    val dim: androidx.compose.ui.graphics.Color,
    val codeBackground: androidx.compose.ui.graphics.Color,
    val codeBar: androidx.compose.ui.graphics.Color,
    val codeCell: androidx.compose.ui.graphics.Color,
    val divider: androidx.compose.ui.graphics.Color,
)

internal val LocalMarkdownTone = androidx.compose.runtime.staticCompositionLocalOf<MarkdownTone?> { null }

@Composable
private fun MarkdownContentBody(markdown: String) {
    val palette = Dossier.colors
    val tone = LocalMarkdownTone.current
    val mdInk = tone?.ink ?: palette.bone
    val mdSoft = tone?.soft ?: palette.muted
    val mdDim = tone?.dim ?: palette.dim
    val mdCodeBg = tone?.codeBackground ?: palette.bg
    val mdCodeBar = tone?.codeBar ?: palette.panel2
    val mdCodeCell = tone?.codeCell ?: palette.panel
    val mdDivider = tone?.divider ?: palette.line
    val cleaned = markdown.replace("\r\n", "\n").replace(Regex("(?s)<!--.*?-->"), "")
    val lines = cleaned.lines()
    Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
        var index = 0
        while (index < lines.size) {
            val line = lines[index]
            when {
                line.isBlank() -> index++
                line.trimStart().startsWith("```") -> {
                    val language = line.trim().removePrefix("```").trim()
                    index++
                    val code = buildList {
                        while (index < lines.size && !lines[index].trimStart().startsWith("```")) add(lines[index++])
                        if (index < lines.size) index++
                    }.joinToString("\n")
                    val chart = if (language.equals("chart", ignoreCase = true)) parseMarkdownChart(code) else null
                    if (chart != null) MarkdownChart(chart) else MarkdownCodeBlock(language, code)
                }
                index + 1 < lines.size && isTableSeparator(lines[index + 1]) && line.contains('|') -> {
                    val alignment = splitCells(lines[index + 1]).map(::columnAlign)
                    val rows = mutableListOf(splitCells(line))
                    index += 2
                    while (index < lines.size && lines[index].contains('|') && lines[index].isNotBlank()) {
                        rows += splitCells(lines[index++])
                    }
                    MarkdownTable(rows, alignment)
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
                    val head = line.trimStart()
                    val level = head.takeWhile { it == '#' }.length.coerceIn(1, 6)
                    val title = head.removePrefix("#".repeat(level)).trim()
                    Text(inlineMarkdown(title), fontFamily = persianAware(title, Dossier.fonts.spaceGrotesk),
                        fontWeight = FontWeight.SemiBold, fontSize = when (level) { 1 -> 19.sp; 2 -> 17.sp; else -> 15.sp },
                        lineHeight = 22.sp, color = mdInk,
                        style = androidx.compose.ui.text.TextStyle(textDirection = androidx.compose.ui.text.style.TextDirection.Content))
                    index++
                }
                Regex("^\\s{0,3}([-*_])(?:\\s*\\1){2,}\\s*$").containsMatchIn(line) -> {
                    Box(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                        Box(Modifier.fillMaxWidth().size(1.dp).background(mdDivider))
                    }
                    index++
                }
                isTaskLine(line) -> {
                    var cursor = index
                    val items = mutableListOf<Pair<Boolean, String>>()
                    while (cursor < lines.size && isTaskLine(lines[cursor])) {
                        val match = Regex("^\\s{0,3}[-*+]\\s+\\[( |x|X)]\\s+(.*)$").matchEntire(lines[cursor])!!
                        items += (match.groupValues[1].trim().lowercase() == "x") to match.groupValues[2]
                        cursor++
                    }
                    items.forEach { (checked, item) -> TaskRow(checked, item) }
                    index = cursor
                }
                isListLine(line) -> {
                    val ordered = Regex("^\\s{0,3}\\d+[.)]\\s+").containsMatchIn(line)
                    if (ordered) {
                        val start = Regex("^\\s{0,3}(\\d+)").find(line)?.groupValues?.get(1)?.toIntOrNull() ?: 1
                        var number = start
                        while (index < lines.size && Regex("^\\s{0,3}\\d+[.)]\\s+").containsMatchIn(lines[index])) {
                            val item = lines[index].trim().replaceFirst(Regex("^\\d+[.)]\\s+"), "")
                            NumberedRow(number, item)
                            number++
                            index++
                        }
                    } else {
                        while (index < lines.size && Regex("^\\s{0,3}[-*+]\\s+").containsMatchIn(lines[index]) && !isTaskLine(lines[index])) {
                            val item = lines[index].trim().replace(Regex("^[-*+]\\s+"), "")
                            BulletRow(item)
                            index++
                        }
                    }
                }
                else -> {
                    val paragraph = buildList {
                        while (index < lines.size && lines[index].isNotBlank() && !startsBlock(lines, index)) add(lines[index++].trim())
                    }.joinToString(" ")
                    if (paragraph.isNotBlank()) InteractiveParagraph(paragraph, 13.5.sp, 20.sp) else index++
                }
            }
        }
    }
}

@Composable
private fun MarkdownCodeBlock(language: String, code: String) {
    val palette = Dossier.colors
    val tone = LocalMarkdownTone.current
    val mdInk = tone?.ink ?: palette.bone
    val mdSoft = tone?.soft ?: palette.muted
    val mdDim = tone?.dim ?: palette.dim
    val mdCodeBg = tone?.codeBackground ?: palette.bg
    val mdCodeBar = tone?.codeBar ?: palette.panel2
    val mdCodeCell = tone?.codeCell ?: palette.panel
    val mdDivider = tone?.divider ?: palette.line
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current
    Column(
        Modifier.fillMaxWidth().clip(Dossier.corner(8.dp)).background(mdCodeBg)
            .border(1.dp, mdDivider, Dossier.corner(8.dp)),
    ) {
        Row(
            Modifier.fillMaxWidth().background(mdCodeBar).padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(language.ifBlank { "code" }.uppercase(),
                fontFamily = Dossier.fonts.jetbrainsMono, fontSize = 9.sp,
                letterSpacing = 1.sp, color = mdDim)
            Spacer(Modifier.weight(1f))
            Text(
                "COPY",
                fontFamily = Dossier.fonts.jetbrainsMono, fontSize = 9.sp,
                letterSpacing = 1.sp, color = mdSoft,
                modifier = Modifier.clip(Dossier.corner(4.dp)).clickable {
                    clipboard.setText(androidx.compose.ui.text.AnnotatedString(code))
                    Toast.makeText(context, "Code copied to clipboard", Toast.LENGTH_SHORT).show()
                }.padding(horizontal = 8.dp, vertical = 4.dp),
            )
        }
        Text(
            code,
            fontFamily = Dossier.fonts.jetbrainsMono, fontSize = 10.5.sp,
            lineHeight = 16.sp, color = mdSoft,
            modifier = Modifier.horizontalScroll(rememberScrollState()).padding(10.dp),
        )
    }
}

@Composable
private fun BulletRow(item: String) {
    val palette = Dossier.colors
    val tone = LocalMarkdownTone.current
    val mdInk = tone?.ink ?: palette.bone
    val mdSoft = tone?.soft ?: palette.muted
    val mdDim = tone?.dim ?: palette.dim
    val mdCodeBg = tone?.codeBackground ?: palette.bg
    val mdCodeBar = tone?.codeBar ?: palette.panel2
    val mdCodeCell = tone?.codeCell ?: palette.panel
    val mdDivider = tone?.divider ?: palette.line
    Row(verticalAlignment = Alignment.Top) {
        Text("\u2022", color = palette.red, fontSize = 15.sp, lineHeight = 20.sp)
        Spacer(Modifier.width(8.dp))
        InteractiveParagraph(item, 13.sp, 19.sp, Modifier.weight(1f))
    }
}

@Composable
private fun NumberedRow(number: Int, item: String) {
    val palette = Dossier.colors
    val tone = LocalMarkdownTone.current
    val mdInk = tone?.ink ?: palette.bone
    val mdSoft = tone?.soft ?: palette.muted
    val mdDim = tone?.dim ?: palette.dim
    val mdCodeBg = tone?.codeBackground ?: palette.bg
    val mdCodeBar = tone?.codeBar ?: palette.panel2
    val mdCodeCell = tone?.codeCell ?: palette.panel
    val mdDivider = tone?.divider ?: palette.line
    Row(verticalAlignment = Alignment.Top) {
        Text("$number.", fontFamily = Dossier.fonts.jetbrainsMono, fontSize = 12.sp,
            lineHeight = 19.sp, color = palette.red)
        Spacer(Modifier.width(8.dp))
        InteractiveParagraph(item, 13.sp, 19.sp, Modifier.weight(1f))
    }
}

@Composable
private fun TaskRow(checked: Boolean, item: String) {
    val palette = Dossier.colors
    val tone = LocalMarkdownTone.current
    val mdInk = tone?.ink ?: palette.bone
    val mdSoft = tone?.soft ?: palette.muted
    val mdDim = tone?.dim ?: palette.dim
    val mdCodeBg = tone?.codeBackground ?: palette.bg
    val mdCodeBar = tone?.codeBar ?: palette.panel2
    val mdCodeCell = tone?.codeCell ?: palette.panel
    val mdDivider = tone?.divider ?: palette.line
    Row(verticalAlignment = Alignment.Top) {
        Box(
            Modifier.size(17.dp).clip(Dossier.corner(4.dp))
                .background(if (checked) palette.filled else mdCodeBar)
                .border(1.dp, if (checked) palette.filled else mdDivider, Dossier.corner(4.dp)),
            contentAlignment = Alignment.Center,
        ) {
            if (checked) Text("\u2713", color = palette.onFilled, fontSize = 11.sp, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.width(8.dp))
        InteractiveParagraph(
            item, 13.sp, 19.sp, Modifier.weight(1f),
            styleOverride = if (checked) SpanStyle(color = mdSoft, textDecoration = TextDecoration.LineThrough) else null,
        )
    }
}

/** A paragraph whose links and spoilers are tappable. */
@Composable
private fun InteractiveParagraph(
    source: String,
    fontSize: TextUnit,
    lineHeight: TextUnit,
    modifier: Modifier = Modifier,
    styleOverride: SpanStyle? = null,
) {
    val palette = Dossier.colors
    val tone = LocalMarkdownTone.current
    val mdInk = tone?.ink ?: palette.bone
    val mdSoft = tone?.soft ?: palette.muted
    val mdDim = tone?.dim ?: palette.dim
    val mdCodeBg = tone?.codeBackground ?: palette.bg
    val mdCodeBar = tone?.codeBar ?: palette.panel2
    val mdCodeCell = tone?.codeCell ?: palette.panel
    val mdDivider = tone?.divider ?: palette.line
    val fonts = Dossier.fonts
    val context = LocalContext.current
    val revealed = remember { mutableStateListOf<Int>() }
    val httpsOnly = LocalHttpsOnlyLinks.current
    val built = remember(source, revealed.toList(), styleOverride, httpsOnly, tone) {
        buildInline(source, palette = palette, fonts = fonts, interactive = true, revealedSpoilers = revealed, baseStyle = styleOverride, httpsOnly = httpsOnly, tone = tone)
    }
    androidx.compose.foundation.text.ClickableText(
        text = built,
        modifier = modifier.fillMaxWidth(),
        style = androidx.compose.ui.text.TextStyle(
            fontFamily = persianAware(source, Dossier.fonts.inter),
            fontSize = fontSize,
            lineHeight = lineHeight,
            color = mdInk,
            textDirection = androidx.compose.ui.text.style.TextDirection.Content,
        ),
        onClick = { offset ->
            built.getStringAnnotations(TAG_URL, offset, offset).firstOrNull()?.let { annotation ->
                val uri = annotation.item
                if (uri.startsWith("https://") || (!httpsOnly && uri.startsWith("http://"))) {
                    try {
                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(uri)))
                    } catch (notFound: ActivityNotFoundException) {
                        Toast.makeText(context, "No browser application found", Toast.LENGTH_SHORT).show()
                    }
                }
                return@ClickableText
            }
            built.getStringAnnotations(TAG_SPOILER, offset, offset).firstOrNull()?.let { annotation ->
                val spoilerOrdinal = annotation.item.toIntOrNull() ?: return@let
                if (spoilerOrdinal in revealed) revealed.remove(spoilerOrdinal) else revealed.add(spoilerOrdinal)
            }
        },
    )
}

@Composable
private fun MarkdownTable(rows: List<List<String>>, alignment: List<TextAlignSpec>) {
    val palette = Dossier.colors
    val tone = LocalMarkdownTone.current
    val mdInk = tone?.ink ?: palette.bone
    val mdSoft = tone?.soft ?: palette.muted
    val mdDim = tone?.dim ?: palette.dim
    val mdCodeBg = tone?.codeBackground ?: palette.bg
    val mdCodeBar = tone?.codeBar ?: palette.panel2
    val mdCodeCell = tone?.codeCell ?: palette.panel
    val mdDivider = tone?.divider ?: palette.line
    if (rows.isEmpty()) return
    val columns = rows.maxOfOrNull { it.size }?.coerceAtLeast(1) ?: 1
    val width = if (columns <= 2) 136.dp else 112.dp
    Column(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
            .clip(Dossier.corner(6.dp)).border(1.dp, mdDivider, Dossier.corner(6.dp)),
    ) {
        rows.forEachIndexed { rowIndex, row ->
            Row {
                repeat(columns) { columnIndex ->
                    val value = row.getOrElse(columnIndex) { "" }.trim()
                    val align = alignment.getOrNull(columnIndex) ?: TextAlignSpec.Start
                    Box(
                        Modifier.width(width).background(if (rowIndex == 0) mdCodeBar else mdCodeCell)
                            .border(.5.dp, mdDivider, Dossier.corner(0.dp)).padding(horizontal = 8.dp, vertical = 7.dp),
                    ) {
                        Text(
                            inlineMarkdown(value, interactive = false),
                            fontFamily = if (rowIndex == 0) persianAware(value, Dossier.fonts.spaceGrotesk) else persianAware(value, Dossier.fonts.inter),
                            fontWeight = if (rowIndex == 0) FontWeight.SemiBold else FontWeight.Normal,
                            fontSize = 13.sp, lineHeight = 19.sp,
                            color = mdInk,
                            textAlign = align.compose,
                            style = androidx.compose.ui.text.TextStyle(textDirection = androidx.compose.ui.text.style.TextDirection.Content),
                        )
                    }
                }
            }
        }
    }
}

private enum class TextAlignSpec(val compose: androidx.compose.ui.text.style.TextAlign) {
    Start(androidx.compose.ui.text.style.TextAlign.Start),
    Center(androidx.compose.ui.text.style.TextAlign.Center),
    End(androidx.compose.ui.text.style.TextAlign.End),
}

private fun columnAlign(cell: String): TextAlignSpec {
    val trimmed = cell.trim()
    val left = trimmed.startsWith(":")
    val right = trimmed.endsWith(":")
    return when {
        left && right -> TextAlignSpec.Center
        right -> TextAlignSpec.End
        else -> TextAlignSpec.Start
    }
}

@Composable
private fun MarkdownCallout(lines: List<String>) {
    val palette = Dossier.colors
    val tone = LocalMarkdownTone.current
    val mdInk = tone?.ink ?: palette.bone
    val first = lines.firstOrNull().orEmpty().trim()
    // Obsidian grammar on the first quoted line: [!type][+/-] optional title.
    // [+] folds open by default, [-] folds closed; anything else stays static.
    val tag = Regex("^\\[!([A-Za-z-]+)]([+-]?)\\s*(.*)$").matchEntire(first)
    val foldMarker: String
    val title: String
    val bodyLines: List<String>
    val kind: String
    if (tag != null) {
        kind = canonCalloutKind(tag.groupValues[1])
        foldMarker = tag.groupValues[2]
        title = tag.groupValues[3].trim()
        bodyLines = lines.drop(1)
    } else {
        // Legacy forms the model already emits: "tip: …", "💡 …", "⚠ …", "✅ …".
        kind = legacyCalloutKind(first)
        foldMarker = ""
        title = ""
        bodyLines = buildList {
            val strippedFirst = first.replace(
                Regex("^(?:tip|note|warning|caution|important|risk|success|danger|bug|info|example|hint|\u0646\u06A9\u062A\u0647|\u062A\u0648\u062C\u0647|\u0647\u0634\u062F\u0627\u0631|\u0631\u06CC\u0633\u06A9|\u067E\u06CC\u0634\u0646\u0647\u0627\u062F)\\s*[:\uFF1A-]\\s*", RegexOption.IGNORE_CASE),
                "",
            ).trim()
            add(strippedFirst)
            addAll(lines.drop(1))
        }
    }
    val foldable = foldMarker.isNotEmpty()
    var open by remember(first) { mutableStateOf(foldMarker != "-") }
    val accent = calloutAccent(kind, palette.dark)
    val label = if (kind == "risk") "RISK" else kind.uppercase()
    val content = bodyLines.filter(String::isNotBlank).joinToString(" ").trim()
    Row(
        Modifier.fillMaxWidth().clip(Dossier.corner(6.dp)).background(accent.copy(alpha = .09f))
            .border(1.dp, accent.copy(alpha = .4f), Dossier.corner(6.dp)).padding(10.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Box(Modifier.size(4.dp).clip(Dossier.corner(2.dp)).background(accent))
        Spacer(Modifier.width(8.dp))
        val headerModifier = if (foldable) Modifier.clickable { open = !open } else Modifier
        Column(Modifier.weight(1f)) {
            Row(headerModifier, verticalAlignment = Alignment.CenterVertically) {
                Text(label, fontFamily = Dossier.fonts.jetbrainsMono, fontWeight = FontWeight.Bold,
                    fontSize = 9.sp, letterSpacing = 1.sp, color = accent)
                if (title.isNotEmpty()) {
                    Spacer(Modifier.width(6.dp))
                    Text(title, fontFamily = persianAware(title, Dossier.fonts.inter), fontWeight = FontWeight.SemiBold,
                        fontSize = 11.sp, color = mdInk, maxLines = 1)
                }
                if (foldable) {
                    Spacer(Modifier.weight(1f))
                    Text(if (open) "\u25BE" else "\u25B8", fontSize = 11.sp, color = accent)
                }
            }
            if (open && content.isNotBlank()) {
                Text(inlineMarkdown(content, interactive = false), fontFamily = persianAware(content, Dossier.fonts.inter), fontSize = 12.5.sp,
                    lineHeight = 18.sp, color = mdInk, modifier = Modifier.padding(top = 3.dp),
                    style = androidx.compose.ui.text.TextStyle(textDirection = androidx.compose.ui.text.style.TextDirection.Content))
            }
        }
    }
}

private val CALLOUT_KINDS = setOf(
    "note", "abstract", "info", "todo", "tip", "important", "success", "question",
    "warning", "failure", "danger", "bug", "example", "quote", "risk",
)

/** Obsidian aliases plus the Persian words the model reaches for. */
private fun canonCalloutKind(raw: String): String {
    val token = raw.lowercase()
    val mapped = when (token) {
        "summary", "tldr" -> "abstract"
        "hint" -> "tip"
        "attention", "caution" -> "warning"
        "check", "done" -> "success"
        "help", "faq" -> "question"
        "fail", "missing" -> "failure"
        "error" -> "danger"
        "cite" -> "quote"
        "\u0646\u06A9\u062A\u0647", "\u067E\u06CC\u0634\u0646\u0647\u0627\u062F" -> "tip"
        "\u062A\u0648\u062C\u0647", "\u0647\u0634\u062F\u0627\u0631" -> "warning"
        "\u0631\u06CC\u0633\u06A9", "\u062E\u0637\u0631" -> "risk"
        "\u0645\u0648\u0641\u0642\u06CC\u062A" -> "success"
        "\u0633\u0648\u0627\u0644", "\u067E\u0631\u0633\u0634" -> "question"
        "\u06CC\u0627\u062F\u062F\u0627\u0634\u062A" -> "note"
        else -> token
    }
    return if (mapped in CALLOUT_KINDS) mapped else "note"
}

private fun legacyCalloutKind(line: String): String = when {
    line.contains("tip", true) || line.contains("\u0646\u06A9\u062A\u0647") || line.contains("\u067E\u06CC\u0634\u0646\u0647\u0627\u062F") || line.startsWith("\uD83D\uDCA1") -> "tip"
    line.contains("warn", true) || line.contains("\u0647\u0634\u062F\u0627\u0631") || line.contains("\u062A\u0648\u062C\u0647") || line.startsWith("\u26A0") -> "warning"
    line.contains("caution", true) || line.contains("attention", true) -> "warning"
    line.contains("important", true) -> "important"
    line.contains("risk", true) || line.contains("\u0631\u06CC\u0633\u06A9") -> "risk"
    line.contains("success", true) || line.contains("done", true) || line.startsWith("\u2705") -> "success"
    line.contains("danger", true) || line.contains("error", true) -> "danger"
    line.contains("faq", true) || line.contains("question", true) -> "question"
    else -> "note"
}

/** Green/red come from the app's own pair; amber/blue/violet are theme-tuned. */
private fun calloutAccent(kind: String, dark: Boolean): Color = when (kind) {
    "tip", "success" -> if (dark) Color(0xFF3BC47A) else Color(0xFF1E7A3C)
    "warning", "important", "question", "example" -> if (dark) Color(0xFFE3B341) else Color(0xFF8F6D00)
    "todo" -> if (dark) Color(0xFFBB9AF7) else Color(0xFF6D4BD4)
    "danger", "failure", "bug", "risk" -> if (dark) Color(0xFFFF6B5E) else Color(0xFFB3261E)
    "quote" -> if (dark) Color(0xFFA9B1D6) else Color(0xFF4A5068)
    else -> if (dark) Color(0xFF6FA8FF) else Color(0xFF1D4ED8)
}

private fun isCalloutLine(line: String): Boolean {
    val value = line.trim().removePrefix("> ").trim()
    return value.startsWith("\uD83D\uDCA1") || value.startsWith("\u26A0") || value.startsWith("\u2705") ||
        Regex("^(?:\\*\\*)?(?:tip|note|warning|risk|caution|important|success|danger|bug|info|example|abstract|todo|question|\u0646\u06A9\u062A\u0647|\u062A\u0648\u062C\u0647|\u0647\u0634\u062F\u0627\u0631|\u0631\u06CC\u0633\u06A9)(?:\\*\\*)?\\s*[:\uFF1A-]", RegexOption.IGNORE_CASE).containsMatchIn(value)
}

private fun isListLine(line: String): Boolean =
    Regex("^\\s{0,3}(?:[-*+]\\s+|\\d+[.)]\\s+)").containsMatchIn(line)

private fun isTaskLine(line: String): Boolean =
    Regex("^\\s{0,3}[-*+]\\s+\\[[ xX]]\\s+").containsMatchIn(line)

private fun startsBlock(lines: List<String>, index: Int): Boolean {
    val line = lines[index]
    return line.trimStart().startsWith("```") || line.trimStart().startsWith(">") ||
        Regex("^\\s{0,3}#{1,6}\\s+").containsMatchIn(line) || isListLine(line) || isCalloutLine(line) ||
        Regex("^\\s{0,3}([-*_])(?:\\s*\\1){2,}\\s*$").containsMatchIn(line) ||
        (index + 1 < lines.size && line.contains('|') && isTableSeparator(lines[index + 1]))
}

private fun isTableSeparator(line: String): Boolean {
    val cells = splitCells(line)
    return cells.isNotEmpty() && cells.all { it.matches(Regex(":?-{3,}:?")) }
}

private fun splitCells(line: String): List<String> = line.trim().trim('|').split('|').map(String::trim)

@Composable
private fun inlineMarkdown(source: String, interactive: Boolean = true): AnnotatedString {
    val palette = Dossier.colors
    val tone = LocalMarkdownTone.current
    val mdInk = tone?.ink ?: palette.bone
    val mdSoft = tone?.soft ?: palette.muted
    val mdDim = tone?.dim ?: palette.dim
    val mdCodeBg = tone?.codeBackground ?: palette.bg
    val mdCodeBar = tone?.codeBar ?: palette.panel2
    val mdCodeCell = tone?.codeCell ?: palette.panel
    val mdDivider = tone?.divider ?: palette.line
    val fonts = Dossier.fonts
    return buildInline(
        source, palette = palette, fonts = fonts, interactive = interactive,
        revealedSpoilers = emptyList(), baseStyle = null,
        httpsOnly = LocalHttpsOnlyLinks.current, tone = LocalMarkdownTone.current,
    )
}

/**
 * The one inline grammar, shared by every block renderer.
 *
 * Order (first match wins): code -> spoiler -> bold -> italic -> strikethrough ->
 * highlight -> markdown link -> bare URL. Spoilers are masked in non-interactive contexts.
 */
private fun buildInline(
    source: String,
    palette: com.pricealert.dossier.ui.theme.DossierColors,
    fonts: com.pricealert.dossier.ui.theme.AppFontFaces,
    interactive: Boolean,
    revealedSpoilers: List<Int>,
    baseStyle: SpanStyle?,
    /**
     * Only `https://` becomes a link.
     *
     * The AI screen renders the model's own answer; an inbox article is written by
     * whoever holds the admin key, and there the rule is absolute: no plaintext
     * link ever leaves the app. A refused target keeps its source text, so
     * `[docs](http://x)` still reads as `[docs](http://x)`.
     */
    httpsOnly: Boolean = false,
    /** Bento renders answers on a teal tile; the ink follows the tile, not the page. */
    tone: MarkdownTone? = null,
): AnnotatedString {
    val mdInk = tone?.ink ?: palette.bone
    val mdDim = tone?.dim ?: palette.dim
    val mdCodeBar = tone?.codeBar ?: palette.panel2
    fun allowed(target: String): Boolean =
        if (httpsOnly) target.startsWith("https://") else target.startsWith("http://") || target.startsWith("https://")
    // httpsOnly still has to *match* http links, or the rest of the line loses its
    // spacing: `see http://x now` would render as `see http://x now` glued around a
    // dropped match. The opt-out happens below, in `allowed`.
    val pattern = Regex(
        """(`[^`\n]+`|\|\|[^|\n]+\|\||\*\*[^*\n]+\*\*|__[^_\n]+__|\*[^*\n]+\*|_[^_\n]+_|\+\+[^+\n]+\+\+|<u>[^<\n]+</u>|~~[^~\n]+~~|==[^=\n]{1,240}==|\[[^\]\n]+]\([^)\s]+\)|https?://[^\s<>()\[\]{}"']+)""",
    )
    var spoilerOrdinal = 0
    val persianBody = PERSIAN_SCRIPT.containsMatchIn(source)
    return buildAnnotatedString {
        if (baseStyle != null) pushStyle(baseStyle)
        if (persianBody) pushStyle(SpanStyle(fontFamily = fonts.vazirmatn))
        var cursor = 0
        for (match in pattern.findAll(source)) {
            append(source.substring(cursor, match.range.first))
            val token = match.value
            when {
                token.startsWith('`') -> {
                    pushStyle(SpanStyle(fontFamily = fonts.jetbrainsMono, fontSize = 11.5.sp, color = palette.red, background = mdCodeBar))
                    append(token.substring(1, token.length - 1))
                    pop()
                }
                token.startsWith("||") -> {
                    val ordinal = spoilerOrdinal++
                    val inner = token.substring(2, token.length - 2)
                    val shown = !interactive || ordinal in revealedSpoilers
                    pushStringAnnotation(TAG_SPOILER, ordinal.toString())
                    if (shown) {
                        pushStyle(SpanStyle(color = mdInk))
                        append(inner)
                        pop()
                    } else {
                        pushStyle(SpanStyle(color = mdDim, background = mdCodeBar))
                        append(inner)
                        pop()
                    }
                    pop() // the spoiler annotation; the style was popped above
                }
                token.startsWith("**") -> {
                    pushStyle(SpanStyle(fontWeight = FontWeight.Bold))
                    append(token.substring(2, token.length - 2))
                    pop()
                }
                token.startsWith("__") -> {
                    pushStyle(SpanStyle(fontWeight = FontWeight.Bold)); append(token.substring(2, token.length - 2)); pop()
                }
                token.startsWith('_') -> {
                    pushStyle(SpanStyle(fontStyle = FontStyle.Italic)); append(token.substring(1, token.length - 1)); pop()
                }
                token.startsWith("++") || token.startsWith("<u>") -> {
                    pushStyle(SpanStyle(textDecoration = TextDecoration.Underline))
                    append(if (token.startsWith("<u>")) token.substring(3, token.length - 4) else token.substring(2, token.length - 2))
                    pop()
                }
                token.startsWith('*') -> {
                    pushStyle(SpanStyle(fontStyle = FontStyle.Italic))
                    append(token.substring(1, token.length - 1))
                    pop()
                }
                token.startsWith("~~") -> {
                    pushStyle(SpanStyle(color = mdDim, textDecoration = TextDecoration.LineThrough))
                    append(token.substring(2, token.length - 2))
                    pop()
                }
                token.startsWith("==") -> {
                    pushStyle(SpanStyle(background = HIGHLIGHT, color = HIGHLIGHT_INK))
                    append(token.substring(2, token.length - 2))
                    pop()
                }
                token.startsWith('[') -> {
                    val matcher = Regex("^\\[([^]]+)]\\(([^)\\s]+)\\)$").matchEntire(token)
                    val target = matcher?.groupValues?.get(2).orEmpty()
                    if (allowed(target)) {
                        pushStringAnnotation(TAG_URL, target)
                        pushStyle(SpanStyle(color = palette.red, textDecoration = TextDecoration.Underline))
                        append(matcher?.groupValues?.get(1).orEmpty())
                        pop() // style
                        pop() // annotation
                    } else if (httpsOnly && (target.startsWith("http://") || target.startsWith("https://"))) {
                        // A disallowed target keeps the text it was written as,
                        // brackets and all, rather than silently losing the link.
                        append(token)
                    } else {
                        append(matcher?.groupValues?.get(1).orEmpty())
                    }
                }
                else -> { // bare URL
                    // The pattern ends a bare URL at whitespace, `<>`, brackets and
                    // parens, so punctuation left on the token belongs to the
                    // sentence around it: `see https://x.` loses the full stop.
                    val trimmed = token.trimEnd('.', ',', ':', ';', '!', '?', ')')
                    val trailing = token.substring(trimmed.length)
                    if (!allowed(trimmed)) {
                        // A link this screen may not open is still text, written
                        // exactly as the server sent it.
                        append(token)
                    } else {
                        pushStringAnnotation(TAG_URL, trimmed)
                        pushStyle(SpanStyle(color = palette.red, textDecoration = TextDecoration.Underline))
                        append(trimmed)
                        pop() // style
                        pop() // annotation
                        if (trailing.isNotEmpty()) append(trailing)
                    }
                }
            }
            cursor = match.range.last + 1
        }
        if (cursor < source.length) append(source.substring(cursor))
        if (persianBody) pop()
        if (baseStyle != null) pop()
    }
}
