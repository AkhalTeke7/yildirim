package com.pricealert.dossier.ui.markets
import com.pricealert.dossier.data.CandleAppearance
fun main() {
    val initial = CandleAppearance(showBody = false, showWick = false, previousClose = true)
    val theme = CANDLE_THEMES.single { it.id == "green-charcoal" }
    val selected = theme.applyTo(initial)
    check(selected.bodyUp == 0xff0ab312L && selected.bodyDown == 0xff2e2e2eL) {
        "body ${selected.bodyUp.toString(16)} / ${selected.bodyDown.toString(16)}"
    }
    check(selected.borderUp == 0xff1b5e20L && selected.borderDown == 0xff0f0f0fL) { "border" }
    // Green / Charcoal states its own wick pair; only the legacy presets fall back
    // to their border colour. The old expectation here was the border pair, so the
    // check could never pass against the preset it names.
    check(selected.wickUp == 0xff124318L && selected.wickDown == 0xff080808L) { "wick" }
    check(!selected.showBody && !selected.showWick && selected.previousClose) { "visibility" }
    check(theme.matches(selected) && !theme.matches(selected.copy(borderUp = selected.bodyUp))) { "matches" }
    check(!CANDLE_THEMES.single { it.id == "ink" }.matches(selected)) { "ink" }
    // A pair-only theme (the pre-six-colour shape a saved payload can still be)
    // takes its borders and wicks from the body. Every shipped preset now names all
    // six, so this has to be built rather than read out of the list — the old check
    // looked for that shape in "classic", which has stated six colours for a while.
    val pairOnly = CandleTheme("pair", "Pair", 0xFF123456, 0xFF654321).applyTo(initial)
    check(pairOnly.bodyUp == pairOnly.borderUp && pairOnly.bodyUp == pairOnly.wickUp) { "pair-only" }
    // Bento's automatic pair must not repaint a choice; the second entry point is
    // its own file so each claim keeps its own message.
    checkAutomaticCandles()
    println("OK — six-color preset, full matching and preserved visibility settings")
}
