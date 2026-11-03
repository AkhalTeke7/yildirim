package com.pricealert.dossier.ui.alerts

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pricealert.dossier.alert.StructureConfirmationConfig
import com.pricealert.dossier.ui.components.MonoLabel
import com.pricealert.dossier.ui.i18n.Text
import com.pricealert.dossier.ui.theme.Dossier

/** The same explicit, optional alert condition is available on every phone form. */
@Composable
fun AlertConditionPicker(mode: String, onMode: (String) -> Unit) {
    val palette = Dossier.colors
    Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
        MonoLabel("Condition", palette.dim)
        listOf(
            StructureConfirmationConfig.MODE_NONE to "None · alert at target",
            StructureConfirmationConfig.MODE_MSS_1M to "Market structure shift · 1M",
        ).forEach { (value, label) ->
            val active = mode == value
            Row(
                Modifier.fillMaxWidth().border(1.dp, if (active) palette.bone else palette.lineStrong, RoundedCornerShape(6.dp))
                    .background(if (active) palette.panel2 else palette.panel, RoundedCornerShape(6.dp))
                    .semantics { role = Role.RadioButton; selected = active }
                    .clickable { onMode(value) }.padding(horizontal = 10.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                androidx.compose.foundation.layout.Box(
                    Modifier.size(12.dp).background(if (active) palette.bone else palette.panel, RoundedCornerShape(50))
                        .border(1.dp, if (active) palette.bone else palette.muted, RoundedCornerShape(50)),
                )
                Text(label, fontFamily = Dossier.fonts.inter, fontSize = 12.sp, color = palette.bone)
            }
        }
        Text(
            if (mode == StructureConfirmationConfig.MODE_MSS_1M)
                "After the target zone is reached, wait for an opposite-direction MSS on a closed 1-minute candle."
            else "The alert triggers when price reaches the target.",
            fontFamily = Dossier.fonts.inter, fontSize = 11.sp, color = palette.muted,
        )
    }
}
