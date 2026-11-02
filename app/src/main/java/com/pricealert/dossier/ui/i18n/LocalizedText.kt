package com.pricealert.dossier.ui.i18n

import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text as MaterialText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.TextUnit
import com.pricealert.dossier.ui.theme.AppFonts

private val PERSIAN = Regex("[\\u0600-\\u06FF\\uFB50-\\uFDFF\\uFE70-\\uFEFF]")

/**
 * Drop-in Material Text that localizes only known UI strings. Persian copy uses
 * Vazirmatn, zero Latin tracking and a taller line box; user data and technical
 * identifiers keep their requested face. Layout direction comes from the theme.
 */
@Composable
fun Text(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    fontSize: TextUnit = TextUnit.Unspecified,
    fontStyle: FontStyle? = null,
    fontWeight: FontWeight? = null,
    fontFamily: FontFamily? = null,
    letterSpacing: TextUnit = TextUnit.Unspecified,
    textDecoration: TextDecoration? = null,
    textAlign: TextAlign? = null,
    lineHeight: TextUnit = TextUnit.Unspecified,
    overflow: TextOverflow = TextOverflow.Clip,
    softWrap: Boolean = true,
    maxLines: Int = Int.MAX_VALUE,
    onTextLayout: (TextLayoutResult) -> Unit = {},
    style: TextStyle = LocalTextStyle.current,
) {
    val language = LocalAppLanguage.current
    val localized = AppStrings.translate(text, language)
    val isPersian = language == AppLanguage.FA && PERSIAN.containsMatchIn(localized)
    val resolvedFamily = if (isPersian) AppFonts.vazirmatn else fontFamily
    val resolvedTracking = if (isPersian) 0.sp else letterSpacing
    val technical = !isPersian && Regex("^(?:https?://|\\d|[A-Z0-9]{2,}[/._-]).*").containsMatchIn(localized)
    val resolvedStyle = if (technical) style.copy(textDirection = TextDirection.Ltr) else style
    val resolvedLineHeight = when {
        lineHeight != TextUnit.Unspecified -> lineHeight
        isPersian && fontSize != TextUnit.Unspecified -> fontSize * 1.7f
        else -> TextUnit.Unspecified
    }
    MaterialText(
        text = localized, modifier = modifier, color = color, fontSize = fontSize,
        fontStyle = fontStyle, fontWeight = fontWeight, fontFamily = resolvedFamily,
        letterSpacing = resolvedTracking, textDecoration = textDecoration,
        textAlign = textAlign, lineHeight = resolvedLineHeight, overflow = overflow,
        softWrap = softWrap, maxLines = maxLines, onTextLayout = onTextLayout, style = resolvedStyle,
    )
}

/** Markdown and other already-styled content is user data, not a catalog key. */
@Composable
fun Text(
    text: AnnotatedString,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    fontSize: TextUnit = TextUnit.Unspecified,
    fontStyle: FontStyle? = null,
    fontWeight: FontWeight? = null,
    fontFamily: FontFamily? = null,
    letterSpacing: TextUnit = TextUnit.Unspecified,
    textDecoration: TextDecoration? = null,
    textAlign: TextAlign? = null,
    lineHeight: TextUnit = TextUnit.Unspecified,
    overflow: TextOverflow = TextOverflow.Clip,
    softWrap: Boolean = true,
    maxLines: Int = Int.MAX_VALUE,
    onTextLayout: (TextLayoutResult) -> Unit = {},
    style: TextStyle = LocalTextStyle.current,
) {
    MaterialText(text, modifier, color, fontSize, fontStyle, fontWeight, fontFamily,
        letterSpacing, textDecoration, textAlign, lineHeight, overflow, softWrap,
        maxLines, onTextLayout = onTextLayout, style = style)
}
