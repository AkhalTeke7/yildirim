package com.pricealert.dossier.ui.bento

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.runtime.Composable

enum class BentoTone { VIOLET, TEAL, INK, RUST }

@Composable
fun BentoGradientCard(
    tone: BentoTone,
    number: String,
    glyph: String,
    title: String,
    wide: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
}
