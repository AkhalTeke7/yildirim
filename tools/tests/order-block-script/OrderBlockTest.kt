import com.pricealert.dossier.pine.*
import java.io.File
import java.util.Random
import java.util.zip.ZipInputStream
import java.time.*
import java.time.format.DateTimeFormatter

private val source = File("app/src/main/assets/pine/smc_order_blocks_v5_confirmed.pine").readText()
private val original = File("tools/tests/order-block-script/user-original.pine").readText()
private fun bars(seed: Long, count: Int = 400): List<PineBar> {
    val random = Random(seed)
    var price = 100.0
    return (0 until count).map { i ->
        val open = price
        val trend = if ((i / 24) % 2 == 0) 0.17 else -0.17
        val jump = when (i % 24) { 6, 7, 8 -> trend * 5; 16 -> -trend * 2; else -> 0.0 }
        val close = open + trend + jump + (random.nextDouble() - 0.5) * 0.9
        price = close
        PineBar(1_600_000_000_000L + i * 900_000L, open,
            maxOf(open, close) + random.nextDouble() * 0.08,
            minOf(open, close) - random.nextDouble() * 0.08,
            close, 100 + random.nextDouble() * 40, i < count - 1)
    }
}
private val permissive = mapOf(
    "Swing Length" to "2", "Min Leg Size (x ATR)" to "0.5", "Max Legs" to "15",
    "Min Displacement (x ATR)" to "0.5", "Strict Side (Bull=Discount, Bear=Premium)" to "false",
    "Min Score to Show" to "0", "Show Invalidated OBs" to "true", "OB Merge Distance (x ATR)" to "0"
)
private fun run(src: String, candles: List<PineBar>, inputs: Map<String, String> = emptyMap(), tf: String = "15"): PineRunResult {
    val first = PineEngine.execute(src, candles, emptyMap(), tf, "TEST")
    check(first.error == null) { first.error!!.pretty }
    val ids = first.inputSpecs.filter { it.title in inputs }.associate { it.id to inputs.getValue(it.title) }
    check(ids.size == inputs.size) { "missing input: $inputs, found ${first.inputSpecs.map { it.title }}" }
    val out = if (ids.isEmpty()) first else PineEngine.execute(src, candles, ids, tf, "TEST")
    check(out.error == null) { out.error!!.pretty }
    return out.result!!
}
private fun tableRows(result: PineRunResult): List<List<String>> {
    val cells = result.drawings.table!!.cells
    return (0 until result.drawings.table!!.rows).map { row ->
        (0 until 6).map { col -> cells.firstOrNull { it.row == row && it.column == col }?.text ?: "" }
    }
}
fun main() {
    val sample = bars(0)
    val initial = run(source, sample, permissive)
    val drawings = initial.drawings
    val rows = tableRows(initial)
    val obHeader = rows.indexOfFirst { it[0].startsWith("ORDER BLOCKS (") }
    val legs = rows.drop(2).take(obHeader - 2)
    val obs = rows.drop(obHeader + 2).filter { it[0] == "Bull" || it[0] == "Bear" }
    check(legs.size == 15 && legs.zipWithNext().all { it.first[1] != it.second[1] }) { "legs=$legs" }
    check(obs.map { it[0] }.toSet() == setOf("Bull", "Bear")) { "obs=$obs" }
    check(obs.any { it[3] == "fresh" } && obs.any { it[3] == "invalidated" })
    check(drawings.boxes.size == obs.size && drawings.boxes.all { it.text.contains(" OB ") && it.top > it.bottom })
    check(drawings.lines.isEmpty() && drawings.labels.isEmpty())
    check(drawings.boxes.all { it.rightTime == sample.last().time + 30 * 900_000L })
    val limits = initial.inputs.single { it.title == "Max Legs" }
    check(limits.max == 15.0 && limits.defaultValue == "10")
    val fewer = run(source, sample, permissive + ("Max Legs" to "2"))
    val fewRows = tableRows(fewer)
    check(fewRows.indexOfFirst { it[0].startsWith("ORDER BLOCKS (") } == 4)
    val noInvalid = run(source, sample, permissive + ("Show Invalidated OBs" to "false"))
    check(noInvalid.drawings.boxes.size < drawings.boxes.size)
    check(noInvalid.drawings.boxes.none { it.text.contains("invalidated") })
    val core = run(source, bars(4), permissive)
    check(core.drawings.boxes.any { it.text.contains("mitigated_core") })
    val noDisplacement = run(source, sample, permissive + ("Min Displacement (x ATR)" to "1000"))
    check(noDisplacement.drawings.boxes.isEmpty())
    val strict = run(source, sample, permissive + ("Strict Side (Bull=Discount, Bear=Premium)" to "true"))
    val strictRows = tableRows(strict)
    val strictStart = strictRows.indexOfFirst { it[0].startsWith("ORDER BLOCKS (") }
    check(strictRows.drop(strictStart+2).all { row -> row[0] !in setOf("Bull", "Bear") || row[5] == if (row[0] == "Bull") "discount" else "premium" })
    val mutatedLive = sample.dropLast(1) + sample.last().copy(open=500.0, high=600.0, low=1.0, close=5.0)
    val later = run(source, mutatedLive, permissive)
    check(later.drawings.boxes == drawings.boxes && tableRows(later) == rows) { "forming bar changed closed-bar results" }
    val longRun = run(source, bars(0, 5000), permissive)
    check(longRun.drawings.lines.isEmpty() && longRun.drawings.table != null)
    val one = run(source, sample, permissive, "1")
    check(one.drawings.boxes.isEmpty() && one.drawings.lines.isEmpty())
    check(one.drawings.labels.single().text.contains("15 minutes"))
    val plain = List(60) { i -> PineBar(i * 900_000L, 100.0, 100.1, 99.9, 100.0, 0.0, i != 59) }
    check(run(source, plain).drawings.boxes.isEmpty())
    // Expose raw candidates without changing detection, then independently check
    // their source candles, close-based break, gap, displacement, status and score.
    val hook = "    OB[] cand = array.new<OB>()"
    val instrumented = source.replace(hook, """
    for probe in all
        int refBar = probe.bull ? bullRef[bar_index - probe.cBar] : bearRef[bar_index - probe.cBar]
        string data = (probe.bull ? "B" : "S") + "|" + str.tostring(probe.oBar) + "|" + str.tostring(probe.cBar) + "|" + str.tostring(refBar) + "|" + probe.status + "|" + str.tostring(probe.score) + "|" + str.tostring(probe.sweep) + "|" + probe.session + "|" + str.tostring(probe.legTs) + "|" + str.tostring(probe.eq) + "|" + str.tostring(probe.distPct)
        label.new(probe.oBar, probe.top, data)
    OB[] cand = array.new<OB>()
""".trimIndent().prependIndent("    "))
    check(instrumented != source)
    val raw = run(instrumented, sample, permissive).drawings.labels
    check(raw.size >= drawings.boxes.size)
    val trueRanges = sample.mapIndexed { i, b ->
        if (i == 0) b.high-b.low else maxOf(b.high-b.low, kotlin.math.abs(b.high-sample[i-1].close), kotlin.math.abs(b.low-sample[i-1].close))
    }
    var average = trueRanges.take(14).average()
    val atr = DoubleArray(sample.size)
    atr[13] = average
    for (i in 14 until sample.size) { average = (average*13 + trueRanges[i])/14; atr[i] = average }
    for (label in raw) {
        val p = label.text.split('|'); check(p.size == 11) { label.text }
        val bull = p[0] == "B"; val origin = p[1].toInt(); val event = p[2].toInt(); val ref = p[3].toInt()
        val status = p[4]; val score = p[5].toInt(); val sweep = p[6] == "true"; val session=p[7]
        val legStrength = p[8].toDouble(); val eq = p[9].toDouble(); val dist = p[10].toDouble()
        val ob = sample[origin]; val bos = sample[event]
        check(origin < event && ref < event && (if (bull) ob.close < ob.open else ob.close > ob.open))
        check(if (bull) bos.close > sample[ref].high else bos.close < sample[ref].low)
        val gap = (origin+2..event).any { b -> if (bull) sample[b].low > sample[b-2].high else sample[b].high < sample[b-2].low }
        check(gap)
        val displacement = if (bull) (origin+1..event).maxOf { sample[it].high } - ob.low
            else ob.high - (origin+1..event).minOf { sample[it].low }
        check(displacement >= 0.5*atr[event] - 1e-9)
        val mid=(ob.high+ob.low)/2
        check(kotlin.math.abs(mid-eq) > 0.2*atr[sample.lastIndex-1] - 1e-9)
        var rank=0; var dead=false
        for (b in event+1 until sample.lastIndex) {
            val candle=sample[b]
            if (if (bull) candle.close < ob.low else candle.close > ob.high) { dead=true; break }
            if (candle.close >= minOf(ob.open,ob.close) && candle.close <= maxOf(ob.open,ob.close)) rank=maxOf(rank,2)
            else if (if (bull) candle.low <= ob.high else candle.high >= ob.low) rank=maxOf(rank,1)
        }
        val expected=if(dead) "invalidated" else if(rank==2) "mitigated_core" else if(rank==1) "mitigated_shadow" else "fresh"
        check(status==expected) { "status $status != $expected" }
        val expectedScore=30 + (if(displacement >= atr[event]) 5 else 0) + (if(sweep) 10 else 0) +
            (if(session=="london" || session=="new_york") 5 else 0) +
            (if(legStrength>=75) 30 else if(legStrength>=50) 20 else 10) +
            (if(dist<=10) 20 else if(dist<=20) 15 else if(dist<=30) 10 else 5)
        check(score == expectedScore) { "score $score != $expectedScore: ${label.text}" }
    }
    val originalOutput = run(original, sample)
    check(originalOutput.drawings.lines.isNotEmpty())
    check(initial.inputs.none { it.title == "Show ZigZag Legs" || it.title == "Show Equilibrium Lines" })

    // Optional independent historical sample already supplied by the user. No
    // dataset is checked into this fixture; the synthetic checks always run.
    val zip = File("HISTDATA_COM_NT_EURUSD_M12000.zip")
    if (zip.exists()) {
        val mins = mutableListOf<PineBar>()
        val format = DateTimeFormatter.ofPattern("yyyyMMdd HHmmss")
        ZipInputStream(zip.inputStream()).use { stream ->
            stream.nextEntry
            stream.bufferedReader().forEachLine { line ->
                if (mins.size < 12000) {
                    val p = line.split(';')
                    if (p.size == 6) {
                        val t = LocalDateTime.parse(p[0], format).toInstant(ZoneOffset.ofHours(-5)).toEpochMilli()
                        mins.add(PineBar(t,p[1].toDouble(),p[2].toDouble(),p[3].toDouble(),p[4].toDouble()))
                    }
                }
            }
        }
        val chunks = mins.groupBy { Math.floorDiv(it.time, 900_000L) * 900_000L }.values
        val hist = chunks.map { b -> PineBar(b.first().time / 900_000L * 900_000L,
            b.first().open, b.maxOf { it.high }, b.minOf { it.low }, b.last().close) }
            .mapIndexed { i, b -> b.copy(confirmed = i < chunks.size - 1) }
        val result = run(source, hist)
        check(result.drawings.boxes.isNotEmpty() && result.drawings.lines.isEmpty())
        // In this independent 300-bar historical window, the original default
        // of two legs finds nothing; ten finds valid OBs without relaxing filters.
        val window = hist.subList(300, 600).mapIndexed { i, bar -> bar.copy(confirmed = i < 299) }
        check(run(source, window, mapOf("Max Legs" to "2")).drawings.boxes.isEmpty())
        check(run(source, window).drawings.boxes.isNotEmpty())
        println("OK — optional historical EURUSD: ${hist.size} 15-minute bars, ${result.drawings.boxes.size} boxes")
    }
    println("OK — user-derived v5: both directions, filters, scores/status, 15 legs, no lines, closed-bar isolation, timeframe guard")
}
