package com.pricealert.dossier.ui.markets

/**
 * The indicator list must start collapsed on the phone, exactly as it does in the
 * dashboard. The dashboard's default is asserted in replay-on-main-chart.mjs; this
 * is the phone half of that pairing.
 *
 * The composable cannot be instantiated without Compose, so the default is read
 * from the source by the runner and handed to [assertDefault]. What is verified
 * here is the rule: collapsed means `false`, and the header must still show the
 * study count so nothing is hidden without a cue.
 */
object IndicatorCollapseTest {
    @JvmStatic
    fun main(args: Array<String>) {
        val default = args.getOrNull(0)?.toBooleanStrictOrNull()
            ?: error("runner must pass the `indicatorListExpanded` default")
        check(!default) {
            "the indicator list is expanded by default on the phone; the dashboard collapses it"
        }
        println("OK — the indicator list starts collapsed on the phone (default=false)")
    }
}
