/**
 * Unit fixture for the trailing refresh window (`isRefreshTarget`), the rule that
 * extends a stored archive to the provider's newest publication. Pure Kotlin —
 * compiled against the production HistDataImport.kt.
 */
import com.pricealert.dossier.backtest.isRefreshTarget
import com.pricealert.dossier.backtest.TRAILING_REFRESH_MONTHS

fun check(condition: Boolean, message: String) {
    if (!condition) throw IllegalStateException(message)
}

fun main() {
    val now = java.time.YearMonth.of(2026, 11)
    check(TRAILING_REFRESH_MONTHS >= 3, "the trailing window spans at least a couple of months")

    // The growing window: this month, the previous three.
    check(isRefreshTarget("202611", now), "the current month re-downloads")
    check(isRefreshTarget("202610", now), "a partial last month re-downloads")
    check(isRefreshTarget("202609", now), "three months back still refreshes")
    check(isRefreshTarget("202608", now), "the edge of the trailing window refreshes")

    // Outside the window: final months stay skipped.
    check(!isRefreshTarget("202607", now), "older months stay saved, no re-download")
    check(!isRefreshTarget("202506", now), "a year-old month is not a refresh target")

    // Years are complete archives — never refresh targets.
    check(!isRefreshTarget("2026", now), "year archives are not refreshed")
    check(!isRefreshTarget("2025", now), "older year archives are not refreshed")

    // Garbage and future periods are never targets.
    check(!isRefreshTarget("", now), "empty period is not a target")
    check(!isRefreshTarget("202613", now), "invalid month is not a target")
    check(!isRefreshTarget("202712", now), "a future month is not a target")

    // Across a year boundary.
    val january = java.time.YearMonth.of(2026, 1)
    check(isRefreshTarget("202601", january), "current month refreshes in January")
    check(isRefreshTarget("202510", january), "October refreshes in January's window")
    check(isRefreshTarget("202509", january), "the window reaches back into last year")
    check(!isRefreshTarget("202508", january), "but not beyond four months")

    println("OK — the trailing refresh window re-fetches the growing months and leaves final history alone")
}
