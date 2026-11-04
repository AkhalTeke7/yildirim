package com.pricealert.dossier.ui.markets
import com.pricealert.dossier.data.CandleAppearance
fun main() {
    val initial = CandleAppearance(showBody = false, showWick = false, previousClose = true)
    val theme = CANDLE_THEMES.single { it.id == "green-charcoal" }
    val selected = theme.applyTo(initial)
    check(selected.bodyUp == 0xff0ab312L && selected.bodyDown == 0xff2e2e2eL)
    check(selected.borderUp == 0xff1b5e20L && selected.borderDown == 0xff0f0f0fL)
    check(selected.wickUp == 0xff1b5e20L && selected.wickDown == 0xff0f0f0fL)
    check(!selected.showBody && !selected.showWick && selected.previousClose)
    check(theme.matches(selected) && !theme.matches(selected.copy(borderUp = selected.bodyUp)))
    check(!CANDLE_THEMES.single { it.id == "ink" }.matches(selected))
    val legacy = CANDLE_THEMES.single { it.id == "classic" }.applyTo(initial)
    check(legacy.bodyUp == legacy.borderUp && legacy.bodyUp == legacy.wickUp)
    println("OK — six-color preset, full matching and preserved visibility settings")
}
