package com.pricealert.dossier.ui.journal


/**
 * The journal's P&L parser, compiled and run for real.
 *
 * `journalPnl` decides the win/loss split and every number on the Analyze page,
 * so a wrong parse is not a cosmetic bug. It used to filter the string down to
 * `[0-9.-]` first, which read `1:2` as **12** and `2.5%` as 2.5 (it kept the value but the journal dealt in dollars then).
 */
// normalizeNumber is supplied by the extracted production file.
object JournalPnlTest {
    private var failures = 0

    private fun expect(raw: String, want: Double?, label: String = "") {
        val got = journalPnl(raw)
        if (got != want) {
            failures++
            println("  FAIL %-10s -> %s, wanted %s  %s".format(raw, got, want, label))
        }
    }

    private fun expectPercent(raw: String, want: Boolean) {
        val got = journalPnlIsPercent(raw)
        if (got != want) {
            failures++
            println("  FAIL percent(%s) = %s, wanted %s".format(raw, got, want))
        }
    }

    @JvmStatic
    fun main(args: Array<String>) {
        // Currency amounts, the common case.
        expect("+42", 42.0)
        expect("-18", -18.0)
        expect("42", 42.0)
        expect("-18.5", -18.5)
        expect("", null)

        // Percentages keep their numeric value…
        expect("2%", 2.0)
        expect("2.5%", 2.5)
        expect("-1%", -1.0)
        expect("۲%", 2.0, "Persian digit")
        expect("2٫5٪", 2.5, "Persian decimal + percent sign")
        // …and are reported as percentages.
        expectPercent("2%", true)
        expectPercent("2.5٪", true)
        expectPercent("+42", false)

        // A risk ratio is never a P&L. This is the bug that mattered.
        expect("1:2", null, "risk ratio must not become 12")
        expect("1 : 2.5", null)
        expect("1/2", null)

        // Junk is null, not zero.
        expect("abc", null)
        expect("%", null)
        expect("—", null)

        if (failures > 0) {
            println("\n$failures failure(s)")
            kotlin.system.exitProcess(1)
        }
        println("OK — journal P&L: currency, percent, Persian digits, and 1:2 rejected as a ratio")
    }
}
