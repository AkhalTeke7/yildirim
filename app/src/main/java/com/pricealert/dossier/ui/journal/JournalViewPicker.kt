package com.pricealert.dossier.ui.journal

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pricealert.dossier.data.local.Candle
import com.pricealert.dossier.ui.components.DossierButton
import com.pricealert.dossier.ui.i18n.Text
import com.pricealert.dossier.ui.markets.ChartSnapshotCaptureArea
import com.pricealert.dossier.ui.markets.ChartSnapshotCaptureController
import com.pricealert.dossier.ui.theme.Dossier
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
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        DossierButton(if (open) "Done" else "Capture views", { open = !open })
        if (open) {
            var option by remember { mutableStateOf(options.first()) }
            var busy by remember { mutableStateOf(false) }
            val scope = rememberCoroutineScope()
            val available by rememberUpdatedState(room)
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                options.forEach { choice ->
                    if (Dossier.bentoMode) LimeChip(choice.label, choice == option) { if (!busy) option = choice }
                    else DossierButton(choice.label, { option = choice }, enabled = !busy && choice != option)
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
                    DossierButton("Add view", {
                        busy = true
                        scope.launch {
                            try {
                                val png = controller.capturePng()
                                if (png != null && available > 0) { onAdd(option, png); notice = "View added to this entry." }
                                else notice = "Could not add this view."
                            } finally { busy = false }
                        }
                    }, enabled = room > 0 && !busy)
                }
                Text(notice, color = ink, fontSize = 12.sp)
            }
        }
        if (labels.isNotEmpty()) Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            labels.forEachIndexed { i, label -> DossierButton("$label ×", { onRemove(i) }, enabled = room >= 0) }
        }
    }
}
