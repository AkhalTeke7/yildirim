package com.pricealert.dossier.ui.markets

/**
 * How tall the price chart should be, in dp, for a window of this size.
 *
 * The chart used to sit at a flat 336dp (300dp in landscape) whatever the screen
 * was. On a large phone it filled barely a third of the window and the page below
 * it looked unfinished; on a small one the toolbar, the timeframe rail and the
 * indicator list were squeezed into whatever the chart had left over. It now takes
 * a share of the window's height and is bounded at both ends, so it can neither
 * swallow the rest of the screen nor collapse into a strip.
 *
 * [paneCount] is how many panes the split layout shows. A wall of candles needs
 * more height than one chart, or every cell is a stamp, so layouts with more than
 * two panes add [PANE_BONUS_DP].
 *
 * Pure arithmetic, deliberately kept out of the composable so it can be compiled
 * and exercised on its own (see run-native-chart-sizing.sh).
 */
fun chartHeightDp(screenWidthDp: Int, screenHeightDp: Int, paneCount: Int): Int {
    val landscape = screenWidthDp > screenHeightDp
    val share = if (landscape) LANDSCAPE_SHARE else PORTRAIT_SHARE
    val ceiling = if (landscape) LANDSCAPE_MAX_DP else PORTRAIT_MAX_DP
    val base = (screenHeightDp * share).toInt().coerceIn(MIN_DP, ceiling)
    val withPanes = base + if (paneCount > 2) PANE_BONUS_DP else 0
    return withPanes.coerceIn(MIN_DP, MAX_DP)
}

/** Never smaller than this, so the chart is still a chart on a tiny window. */
private const val MIN_DP = 240

/** Never taller than this, even on a tablet. */
private const val MAX_DP = 620

/** Share of the window height a single portrait chart takes. */
private const val PORTRAIT_SHARE = 0.55f

/** A landscape window is short, so the chart takes more of it. */
private const val LANDSCAPE_SHARE = 0.62f

/** The portrait chart stops growing once it reaches this. */
private const val PORTRAIT_MAX_DP = 520

/** The landscape chart stops growing much earlier — there is little room to give. */
private const val LANDSCAPE_MAX_DP = 360

/** Extra height for a layout that stacks more than two panes. */
private const val PANE_BONUS_DP = 110
