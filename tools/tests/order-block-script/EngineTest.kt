import com.pricealert.dossier.pine.*

private fun run(source: String, bars: List<PineBar>): PineEngine.Outcome =
    PineEngine.execute(source.trimIndent(), bars, emptyMap(), "15", "TEST")
private fun PineEngine.Outcome.values(title: String): List<Double?> {
    check(error == null) { error!!.pretty }
    return result!!.drawings.plots.single { it.title == title }.values
}
fun main() {
    val bars = (0..1700).map { PineBar(it * 900_000L, it.toDouble(), it.toDouble()+2, it.toDouble()-2, it.toDouble()+1) }
    val history = run("""
        //@version=5
        indicator("history", max_bars_back=2000)
        value = close * 2
        plot(value[1500], "old")
    """, bars)
    check(history.values("old").last() == 402.0) { "history: ${history.values("old").last()}" }
    val clock = run("""
        //@version=5
        indicator("hour")
        plot(hour(time, "UTC"), "utc")
        plot(hour(time=time, timezone="America/New_York"), "ny")
    """, listOf(PineBar(java.time.Instant.parse("2020-07-06T16:00:00Z").toEpochMilli(), 1.0, 2.0, 0.0, 1.0))) // 2020-07-06 16:00 UTC
    check(clock.values("utc").last() == 16.0 && clock.values("ny").last() == 12.0) { "$clock" }
    val missing = run("indicator(\"hour\")\nplot(hour(time))", bars.take(1))
    check(missing.error?.message?.contains("explicit timezone") == true)
    val invalid = run("indicator(\"hour\")\nplot(hour(time, \"not-a-zone\"))", bars.take(1))
    check(invalid.error?.message?.contains("Invalid timezone") == true)
    val confirmed = run("""
        //@version=5
        indicator("confirmed")
        plot(barstate.isconfirmed ? 1 : 0, "confirmed")
    """, listOf(bars[0], bars[1].copy(confirmed=false)))
    check(confirmed.values("confirmed") == listOf(1.0, 0.0))
    val atrBars = listOf(
        PineBar(0, 10.0, 11.0, 9.0, 10.0),
        PineBar(900_000, 10.0, 12.0, 9.0, 11.0),
        PineBar(1_800_000, 11.0, 13.0, 9.0, 12.0),
        PineBar(2_700_000, 12.0, 14.0, 12.0, 13.0),
    )
    val atr = run("indicator(\"ATR\")\nplot(ta.atr(3), \"atr\")", atrBars).values("atr")
    check(atr[0]!!.isNaN() && atr[1]!!.isNaN() && atr[2] == 3.0 && kotlin.math.abs(atr[3]!! - 8.0/3.0) < 1e-9) { "ATR: $atr" }
    val scope = run("""
        //@version=5
        indicator("scope")
        f(x, y) =>
            x * 10 + y
        x = 1
        y = 2
        i = 42
        sum = 0
        for i = 1 to 2
            for i = 1 to 2
                sum += i
            sum += i * 10
        plot(f(y, x), "call")
        plot(x, "outer x")
        plot(y, "outer y")
        plot(i, "outer i")
        plot(sum, "nested")
    """, bars.take(1))
    check(scope.values("call").last() == 21.0)
    check(scope.values("outer x").last() == 1.0 && scope.values("outer y").last() == 2.0)
    check(scope.values("outer i").last() == 42.0 && scope.values("nested").last() == 36.0)
    val method = run("""
        //@version=5
        indicator("method")
        type Foo
            float val
        method Foo calc(Foo self, float n)
            self.val * 10 + n
        item = Foo.new(3)
        plot(item.calc(7), "method")
    """, bars.take(1))
    check(method.values("method").last() == 37.0)
    println("OK — hour timezone, requested series history, call arguments and numeric-loop scope")
}
