import com.pricealert.dossier.ui.markets.chartHeightDp

/**
 * The chart height is a share of the window, not a fixed number. These are the
 * properties that keep it honest: it grows with the window, it is bounded at both
 * ends, it treats landscape differently, and the split layouts get more room than
 * a single chart.
 */
fun main() {
    var checks = 0
    fun check(name: String, ok: Boolean) {
        if (!ok) error("FAILED: $name")
        checks += 1
    }

    // The point of the change: the height follows the window.
    check(
        "a taller window gets a taller chart",
        chartHeightDp(390, 640, 1) < chartHeightDp(390, 844, 1),
    )
    check(
        "a shorter window gets a shorter chart",
        chartHeightDp(390, 500, 1) < chartHeightDp(390, 844, 1),
    )
    // ...and it is not secretly the old constant again.
    val across = (320..1280 step 64).map { chartHeightDp(390, it, 1) }.distinct()
    check("the height is not one fixed number", across.size > 3)

    // Bounded: it can neither swallow the screen nor collapse into a strip.
    check("a window that is very tall is capped", chartHeightDp(800, 1280, 1) == 520)
    check("a window that is even taller is still capped", chartHeightDp(900, 2000, 1) == 520)
    check("a very short window is floored", chartHeightDp(240, 300, 1) == 240)
    check("the total is capped with the pane bonus", chartHeightDp(800, 1280, 9) == 620)

    // Landscape windows are short, so the chart takes a larger share of them.
    check("landscape uses more of a short window", chartHeightDp(1280, 800, 1) == 360)
    check(
        "landscape does not grow past its ceiling",
        chartHeightDp(2200, 1080, 1) == 360,
    )
    check(
        "landscape is still floored",
        chartHeightDp(1000, 200, 1) == 240,
    )
    check(
        "a landscape phone is under the old flat 300dp",
        chartHeightDp(844, 390, 1) <= 300,
    )

    // The split layouts stack more than one chart, so they need more height.
    check("two panes take the same height as one", chartHeightDp(390, 844, 2) == chartHeightDp(390, 844, 1))
    check(
        "a wall of panes is taller than a single chart",
        chartHeightDp(390, 844, 6) > chartHeightDp(390, 844, 1),
    )
    check(
        "the pane bonus is the same at every wall size",
        chartHeightDp(390, 844, 4) == chartHeightDp(390, 844, 9),
    )

    // Monotonic while it is free to grow: a phone twice as tall is never shorter.
    var previous = chartHeightDp(320, 400, 1)
    for (height in 400..1000 step 40) {
        val now = chartHeightDp(320, height, 1)
        if (now < previous) error("FAILED: the chart shrank from $previous to $now at $height")
        previous = now
    }
    checks += 1

    // Regressions against the flat value it replaced: a big phone used to look
    // unfinished, a small one used to be crowded.
    check(
        "a large phone gets more than the old flat 336dp",
        chartHeightDp(390, 844, 1) > 336,
    )
    check(
        "a small phone gets no more than the old flat 336dp",
        chartHeightDp(320, 568, 1) <= 336,
    )
    check(
        "a middling phone is close to the old value",
        kotlin.math.abs(chartHeightDp(360, 640, 1) - 336) <= 24,
    )

    println(
        "OK - $checks checks: the chart height follows the window, is bounded, and is not a fixed number"
    )
}
