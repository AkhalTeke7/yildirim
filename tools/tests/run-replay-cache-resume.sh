#!/usr/bin/env bash
# Exercise the production cache scan, bounded fetch loop and Stop checks with
# an in-memory day source (no Android SDK or provider network required).
set -euo pipefail
cd "$(dirname "$0")/../.."
tmp="$(mktemp -d)"; trap 'rm -rf "$tmp"' EXIT
src=app/src/main/java/com/pricealert/dossier/backtest/DukascopyDownload.kt
{
cat <<'KOTLIN'
import java.io.IOException
import java.time.LocalDate
import java.util.concurrent.*
typealias Candle = Int
KOTLIN
sed -n '/^internal data class DukascopyImportResult/p' "$src"
cat <<'KOTLIN'
internal class Walk(val day: (String, LocalDate) -> List<Candle>) {
    val fanOut = 2
    @Volatile var cancelled = false
    class CancellationSignal : IOException()
    class DayUnavailable : IOException()
    fun checkpoint() { if (cancelled) throw CancellationSignal() }
    fun cancel() { cancelled = true }
KOTLIN
grep "^    private class Fetched(" "$src"
sed -n '/^    private fun download(/,/^    \/\*\*$/ { /^    \/\*\*$/!p; }' "$src" | sed 's/private fun download(/fun download(/'
cat <<'KOTLIN'
}
fun main() {
    val days = (1..3).map { LocalDate.of(2025, 4, it) }
    val cache = days.take(2).map { it.toString() }.toMutableSet()
    val progress = mutableListOf<Pair<Int, Int>>()
    val messages = mutableListOf<String>()
    var calls = 0
    fun run(fetch: (LocalDate) -> List<Int>) = Walk { _, day -> calls++; fetch(day) }
        .download("XAUUSD", days, cache::contains, { label, _ -> check(cache.add(label)) },
            { messages.add(it) }, {}, {}, { n, total -> progress.add(n to total) })
    check(run { check(it == days.last()); listOf(1) }.imported == 1)
    check(messages.first().startsWith("Downloading ${days.last()}"))
    check(progress == listOf(2 to 3, 3 to 3))
    progress.clear()
    check(run { error("cache hit fetched again") }.imported == 0)
    check(calls == 1 && progress == listOf(3 to 3))
    cache.remove(days.last().toString())
    check(run { emptyList() }.emptyDays == 1)
    check(run { throw IOException("offline") }.missing == listOf(days.last().toString()))
    // Stop while blocked in the last read: the completed days stay untouched.
    val entered = CountDownLatch(1)
    val walk = Walk { _, _ -> entered.countDown(); Thread.sleep(10_000); listOf(1) }
    val failure = runCatching {
        walk.download("XAUUSD", days, cache::contains, { _, _ -> error("cancelled import") }, {},
            { if (entered.count == 0L) throw CancellationException() }, {}, { _, _ -> })
    }.exceptionOrNull()
    check(failure is CancellationException && walk.cancelled && cache.size == 2)
    println("OK — partial cache, last pending day, fully cached range, empty/error days and cancellation")
}
KOTLIN
} > "$tmp/Test.kt"
compiler="${KOTLINC:-node_modules/kotlin-compiler/bin/kotlinc}"
bash "$compiler" -nowarn "$tmp/Test.kt" -include-runtime -d "$tmp/test.jar"
"${JAVA_HOME:+$JAVA_HOME/bin/}java" -jar "$tmp/test.jar"
