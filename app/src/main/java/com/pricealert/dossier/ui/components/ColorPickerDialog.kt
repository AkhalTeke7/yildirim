package com.pricealert.dossier.ui.components

import com.pricealert.dossier.ui.theme.corner

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.pricealert.dossier.ui.theme.Dossier
import com.pricealert.dossier.ui.bento.BentoCornerClose
import com.pricealert.dossier.ui.bento.BentoCornerCutoutShape
import java.util.Locale
import kotlin.math.roundToInt

/** ARGB swatch row item with a spoken hex value. */
@Composable
fun ColorSwatch(value: Long, description: String, onClick: () -> Unit, size: Dp = 38.dp) {
    val palette = Dossier.colors
    Box(
        Modifier.size(size).clip(Dossier.corner(7.dp)).border(1.dp, palette.lineStrong, Dossier.corner(7.dp))
            .semantics { contentDescription = description }.clickable(onClick = onClick).padding(4.dp)
            .background(Color(value), Dossier.corner(4.dp)),
    )
}

/**
 * A shared HSB picker for both interfaces. Bento gets the pill/tile language;
 * Classic keeps its compact, squared dossier treatment. Values remain ARGB
 * longs, and valid edits are sent to [onLivePreview] immediately.
 */
@Composable
fun ColorPickerDialog(
    value: Long,
    onDismiss: () -> Unit,
    title: String = "Candle color",
    onPick: (Long) -> Unit,
    onLivePreview: (Long) -> Unit = onPick,
) {
    val palette = Dossier.colors
    val bento = Dossier.bentoMode
    val b = Dossier.bento
    val accent = if (bento) b.action else palette.filled
    val dialogBackground = if (bento) b.surface else palette.panel
    val dialogStroke = if (bento) b.hairline else palette.line
    val shape = if (bento) remember { BentoCornerCutoutShape(topStart = 26.dp, bottomCorners = 26.dp) } else Dossier.corner(10.dp)
    val hsv = remember(value) {
        FloatArray(3).also { android.graphics.Color.colorToHSV(value.toInt(), it) }
    }
    var hue by remember(value) { mutableFloatStateOf(hsv[0]) }
    var saturation by remember(value) { mutableFloatStateOf(hsv[1] * 100f) }
    var brightness by remember(value) { mutableFloatStateOf(hsv[2] * 100f) }
    var hex by remember(value) { mutableStateOf(String.format(Locale.US, "%06X", value and 0xFFFFFF)) }
    val parsed = hex.removePrefix("#").takeIf { it.matches(Regex("[0-9a-fA-F]{6}")) }
        ?.toLongOrNull(16)?.or(0xFF000000L)
    val previewArgb = android.graphics.Color.HSVToColor(floatArrayOf(hue, saturation / 100f, brightness / 100f)).toLong() and 0xFFFFFFFFL
    val headingColor = if (bento) b.ink else palette.bone
    val hintColor = if (bento) b.inkDim else palette.muted
    val sliderColors = SliderDefaults.colors(
        thumbColor = accent,
        activeTrackColor = accent,
        inactiveTrackColor = if (bento) b.hairline else palette.line,
        activeTickColor = accent,
        inactiveTickColor = Color.Transparent,
    )

    fun publish(nextHue: Float = hue, nextSaturation: Float = saturation, nextBrightness: Float = brightness) {
        hue = nextHue.coerceIn(0f, 360f)
        saturation = nextSaturation.coerceIn(0f, 100f)
        brightness = nextBrightness.coerceIn(0f, 100f)
        val color = android.graphics.Color.HSVToColor(floatArrayOf(hue, saturation / 100f, brightness / 100f))
        hex = String.format(Locale.US, "%06X", color and 0xFFFFFF)
        onLivePreview(color.toLong() and 0xFFFFFFFFL)
    }

    Dialog(onDismissRequest = onDismiss) {
        Box(Modifier.fillMaxWidth()) {
            // The close button sits outside the concave surface, not in a
            // preview-colour square. Keep the backdrop separate from scrolling.
            Spacer(Modifier.matchParentSize().background(dialogBackground, shape).border(1.dp, dialogStroke, shape))
            Column(
                Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(if (bento) 20.dp else 16.dp),
                verticalArrangement = Arrangement.spacedBy(if (bento) 12.dp else 10.dp),
            ) {
                Row(Modifier.fillMaxWidth().then(if (bento) Modifier.padding(end = 52.dp) else Modifier), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(
                            "COLOUR PICKER",
                            fontFamily = Dossier.fonts.jetbrainsMono,
                            fontSize = 9.sp,
                            letterSpacing = 2.sp,
                            color = hintColor,
                        )
                        Text(title, fontFamily = Dossier.fonts.spaceGrotesk, fontWeight = FontWeight.Bold,
                            fontSize = if (bento) 20.sp else 18.sp, color = headingColor)
                    }
                }
                Column(
                    Modifier.fillMaxWidth().clip(Dossier.corner(if (bento) 17.dp else 7.dp))
                        .background(if (bento) b.surface2 else palette.panel2)
                        .border(1.dp, dialogStroke, Dossier.corner(if (bento) 17.dp else 7.dp)).padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Box(Modifier.size(32.dp).clip(CircleShape).background(Color(previewArgb)).border(1.dp, dialogStroke, CircleShape))
                        Text("#${hex.removePrefix("#").uppercase(Locale.US)}", fontFamily = Dossier.fonts.jetbrainsMono,
                            fontWeight = FontWeight.Bold, fontSize = 13.sp, color = headingColor)
                    }
                    DossierTextField(
                        value = hex,
                        onValueChange = { text ->
                            val next = text.trim().removePrefix("#").take(6)
                            hex = next
                            next.takeIf { it.matches(Regex("[0-9a-fA-F]{6}")) }?.toLongOrNull(16)?.let { raw ->
                                val argb = raw or 0xFF000000L
                                val nextHsv = FloatArray(3)
                                android.graphics.Color.colorToHSV(argb.toInt(), nextHsv)
                                hue = nextHsv[0]
                                saturation = nextHsv[1] * 100f
                                brightness = nextHsv[2] * 100f
                                onLivePreview(argb)
                            }
                        },
                        label = "HEX colour",
                        placeholder = "RRGGBB",
                    )
                }
                ColorSlider("HUE", hue, 0f..360f, "°", sliderColors) { publish(nextHue = it) }
                ColorSlider("SATURATION", saturation, 0f..100f, "%", sliderColors) { publish(nextSaturation = it) }
                ColorSlider("BRIGHTNESS", brightness, 0f..100f, "%", sliderColors) { publish(nextBrightness = it) }
                listOf(
                    listOf(0xFF00C853L, 0xFF0ECB81L, 0xFFF6465DL, 0xFFFF9800L, 0xFFFFEB3BL),
                    listOf(0xFF2196F3L, 0xFF9C27B0L, 0xFFFFFFFFL, 0xFF808080L, 0xFF111111L),
                ).forEach { colors ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        colors.forEach { color ->
                            ColorSwatch(
                                value = color,
                                description = String.format(Locale.US, "#%06X", color and 0xFFFFFF),
                                onClick = {
                                    val nextHsv = FloatArray(3)
                                    android.graphics.Color.colorToHSV(color.toInt(), nextHsv)
                                    publish(nextHsv[0], nextHsv[1] * 100f, nextHsv[2] * 100f)
                                },
                            )
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    DossierButton("Cancel", onDismiss, variant = ButtonVariant.GHOST, modifier = Modifier.weight(1f))
                    DossierButton("Apply", { parsed?.let(onPick) }, enabled = parsed != null, modifier = Modifier.weight(1f))
                }
            }
            if (bento) BentoCornerClose(onDismiss, Modifier.align(Alignment.TopEnd), label = "Close colour picker")
        }
    }
}

@Composable
private fun ColorSlider(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    suffix: String,
    colors: androidx.compose.material3.SliderColors,
    onChange: (Float) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(0.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text(label, fontFamily = Dossier.fonts.jetbrainsMono, fontSize = 9.sp, letterSpacing = 1.7.sp,
                color = if (Dossier.bentoMode) Dossier.bento.inkDim else Dossier.colors.muted)
            Text("${value.roundToInt()}$suffix", fontFamily = Dossier.fonts.jetbrainsMono, fontSize = 10.sp,
                color = if (Dossier.bentoMode) Dossier.bento.inkSoft else Dossier.colors.bone)
        }
        Slider(value = value, onValueChange = onChange, valueRange = range, colors = colors)
    }
}
