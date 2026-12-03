package com.pricealert.dossier.ui.markets
import com.pricealert.dossier.data.CandleAppearance

/**
 * Bento's lime/rose pair stands in for "nothing chosen yet" — and for nothing else.
 *
 * The regression this guards is the one the trader reported: picking a preset (or
 * one swatch) in Bento was overridden by the kit's automatic pair on the next
 * redraw, because "chosen" was inferred from the six colours being different from
 * the Classic defaults. Ink *is* the Classic default pair, so choosing it read as
 * "not chosen".
 */
fun checkAutomaticCandles() {
    val ink = CANDLE_THEMES.single { it.id == "ink" }

    // A fresh install: Bento paints its own pair.
    check(automaticBentoCandles(CandleAppearance())) { "an untouched install is automatic" }
    check(resolvedCandleAppearance(CandleAppearance()).bodyUp == BENTO_CANDLE_THEME.bull)
    check(resolvedCandleAppearance(null).bodyUp == BENTO_CANDLE_THEME.bull) { "no saved appearance is automatic too" }

    // Ink is the same six colours as the defaults, but it was chosen: it stays.
    val chosenInk = ink.applyTo(CandleAppearance()).copy(custom = true)
    check(!automaticBentoCandles(chosenInk)) { "a chosen Ink preset is a choice" }
    check(resolvedCandleAppearance(chosenInk).bodyUp == ink.bull) { "chosen Ink survives the stand-in" }
    check(resolvedCandleAppearance(chosenInk).bodyDown == ink.bear)

    // Every preset that is not the default pair keeps itself with or without the
    // marker, because its own colours are proof enough (payloads written before the
    // marker existed).
    CANDLE_THEMES.filter { it.id != "ink" }.forEach { theme ->
        val chosen = theme.applyTo(CandleAppearance())
        check(!automaticBentoCandles(chosen)) { "${theme.id} is a choice" }
        check(resolvedCandleAppearance(chosen) == chosen) { "${theme.id} is untouched" }
    }

    // Ink without the marker is the one case the colours cannot answer: it is the
    // default pair, so an old payload that happens to hold it is read as "nothing
    // chosen". That is the intended trade-off — it is only ever a payload from
    // before the marker, and every picker now writes the marker.

    // One edited swatch is a partial customisation: the rest of the automatic pair
    // stays on screen, but the edited half is never repainted over.
    val partial = resolvedCandleAppearance(CandleAppearance()).copy(wickUp = 0xFFFF0000L, custom = true)
    val painted = resolvedCandleAppearance(partial)
    check(painted.wickUp == 0xFFFF0000L) { "an edited wick keeps its colour" }
    check(painted.bodyUp == BENTO_CANDLE_THEME.bull) { "the untouched body keeps the automatic pair" }
    check(painted.bodyDown == BENTO_CANDLE_THEME.bear)

    // Neither side of the payload can be exercised here: `JsonStub` answers every
    // read with its fallback and drops every write, so encode/decode of the marker
    // is held by `check-candle-custom.py` against the production source instead.

    println("OK — Bento's automatic candle pair never overrides a preset or a partial customisation")
}
