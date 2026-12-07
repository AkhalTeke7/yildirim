package com.pricealert.dossier.ui.journal

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pricealert.dossier.data.local.Candle
import com.pricealert.dossier.ui.bento.BentoButtonVariant
import com.pricealert.dossier.ui.bento.BentoPillButton
import com.pricealert.dossier.ui.components.ButtonVariant
import com.pricealert.dossier.ui.components.DossierButton
import com.pricealert.dossier.ui.i18n.Text
import com.pricealert.dossier.ui.markets.ChartSnapshotCaptureArea
import com.pricealert.dossier.ui.markets.ChartSnapshotCaptureController
import com.pricealert.dossier.ui.theme.Dossier
import com.pricealert.dossier.ui.theme.corner
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** An isolated chart in the journal composer; changing its view never reopens the market feed. */
@Composable
internal fun JournalViewPicker(
    options: List<JournalTimeframeOption>, room: Int, labels: List<String>,
    fetch: suspend (JournalTimeframeOption) -> List<Candle>,
    onAdd: (JournalTimeframeOption, ByteArray) -> Unit, onRemove: (Int) -> Unit,
    chart: @Composable (JournalTimeframeOption, List<Candle>) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    val ink = if (Dossier.bentoMode) Color(0xFF141806) else Dossier.colors.bone
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        CaptureActionButton(
            text = if (open) "Cancel" else "Capture views",
            onClick = { open = !open },
            primary = !open,
            modifier = Modifier.fillMaxWidth(),
        )
        if (open) {
            var option by remember { mutableStateOf(options.first()) }
            var busy by remember { mutableStateOf(false) }
            val scope = rememberCoroutineScope()
            val available by rememberUpdatedState(room)
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                options.forEach { choice ->
                    if (Dossier.bentoMode) {
                        LimeChip(
                            choice.label,
                            choice == option,
                            modifier = Modifier.heightIn(min = 44.dp),
                            enabled = !busy,
                        ) { if (!busy) option = choice }
                    } else {
                        DossierButton(
                            choice.label,
                            { option = choice },
                            variant = if (choice == option) ButtonVariant.BONE else ButtonVariant.GHOST,
                            enabled = !busy,
                        )
                    }
                }
            }
            key(option) {
                var bars by remember { mutableStateOf<List<Candle>?>(null) }
                var notice by remember { mutableStateOf("Loading view…") }
                LaunchedEffect(Unit) {
                    bars = try { fetch(option) } catch (e: CancellationException) { throw e } catch (_: Exception) { emptyList() }
                    notice = if (bars.isNullOrEmpty()) "No candles available for this view." else "Pan or zoom this preview, then add the view."
                }
                val candles = bars.orEmpty()
                if (candles.isNotEmpty()) {
                    val controller = remember { ChartSnapshotCaptureController() }
                    ChartSnapshotCaptureArea(controller, Modifier.fillMaxWidth().height(200.dp)) { chart(option, candles) }
                    CaptureActionButton(
                        text = "Add view",
                        onClick = {
                            busy = true
                            scope.launch {
                                try {
                                    val png = controller.capturePng()
                                    if (png != null && available > 0) { onAdd(option, png); notice = "View added to this entry." }
                                    else notice = "Could not add this view."
                                } finally { busy = false }
                            }
                        },
                        primary = true,
                        enabled = room > 0 && !busy,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                Text(notice, color = ink, fontSize = 12.sp)
            }
        }
        if (labels.isNotEmpty()) Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            labels.forEachIndexed { i, label ->
                if (Dossier.bentoMode) {
                    LimeChip(
                        "$label ×",
                        active = false,
                        modifier = Modifier.heightIn(min = 44.dp),
                        enabled = room >= 0,
                    ) { onRemove(i) }
                } else {
                    DossierButton(
                        "$label ×",
                        { onRemove(i) },
                        variant = ButtonVariant.GHOST,
                        enabled = room >= 0,
                    )
                }
            }
        }
    }
}

/** Native picker actions follow the containing sheet rather than using web styles. */
@Composable
private fun CaptureActionButton(
    text: String,
    onClick: () -> Unit,
    primary: Boolean,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    if (!Dossier.bentoMode) {
        DossierButton(
            text,
            onClick,
            modifier = modifier,
            variant = if (primary) ButtonVariant.BONE else ButtonVariant.GHOST,
            enabled = enabled,
        )
    } else if (primary) {
        // This picker sits on Bento's bright lime capture card; use a quiet
        // surface pill, not another accent-filled action that would disappear.
        BentoPillButton(
            text,
            onClick,
            modifier = modifier,
            variant = BentoButtonVariant.GHOST,
            enabled = enabled,
        )
    } else {
        val shape = Dossier.corner(999.dp)
        Box(
            modifier
                .heightIn(min = 52.dp)
                .clip(shape)
                .background(Color.Transparent)
                .border(1.dp, Color(0xFF141806).copy(alpha = 0.38f), shape)
                .alpha(if (enabled) 1f else 0.5f)
                .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
                .padding(horizontal = 18.dp, vertical = 14.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text,
                fontFamily = Dossier.fonts.inter,
                fontWeight = FontWeight.Bold,
                fontSize = 14.sp,
                color = Color(0xFF141806),
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
