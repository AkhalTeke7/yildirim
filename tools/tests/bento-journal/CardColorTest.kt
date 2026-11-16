package com.pricealert.dossier.ui.journal

import androidx.compose.ui.graphics.Color
import com.pricealert.dossier.ui.theme.contrastRatio

fun checkCardColors() {
    val inks = listOf(Color(0.96f, 0.95f, 1f), Color(0.90f, 1f, 0.96f), Color(1f, 0.90f, 0.94f))
    val grounds = listOf(Color.White, Color(0.75f, 0.64f, 0.92f), Color(0.5f, 0.72f, 0.64f), Color.Black)
    val accents = listOf(Color.Black, Color.White, Color(0.08f, 0.12f, 0.09f), Color(0.9f, 0.3f, 0.5f))
    for (ink in inks) for (ground in grounds) {
        val readableGround = journalReadableGround(ground, ink)
        check(contrastRatio(ink, readableGround) >= 7f) { "Card text must be legible on $ground" }
        for (accent in accents) {
            val readableAccent = journalReadableAccent(accent, readableGround)
            check(contrastRatio(readableAccent, readableGround) >= 4.5f) {
                "Action colour $accent must be legible on $readableGround"
            }
        }
    }
    // The default purple already has sufficient contrast: keep its reference hue.
    val purple = Color(0.274f, 0.204f, 0.647f)
    check(journalReadableGround(purple, inks.first()) == purple)
}
