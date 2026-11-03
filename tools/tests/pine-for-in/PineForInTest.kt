import com.pricealert.dossier.pine.*

private val bars = (0..2).map { PineBar(it * 60_000L, 10.0, 12.0, 9.0, 11.0) }
private fun run(source: String): PineRunResult {
    val result = PineEngine.execute(source.trimIndent(), bars, emptyMap(), "1", "TEST")
    check(result.error == null) { result.error!!.pretty }
    return result.result!!
}
private fun PineRunResult.values(title: String) = drawings.plots.single { it.title == title }.values

fun main() {
    val basic = run("""
        //@version=5
        indicator("for in", overlay=true)
        a = array.from(2, 3, 4)
        total = 0
        weighted = 0
        item = 99
        for item in a
            total += item
        for [i, value] in a
            weighted += i * value
        plot(total, "total")
        plot(weighted, "weighted")
        plot(item, "outer")
    """)
    check(basic.values("total") == listOf(9.0, 9.0, 9.0))
    check(basic.values("weighted") == listOf(11.0, 11.0, 11.0))
    check(basic.values("outer") == listOf(99.0, 99.0, 99.0))
    val v6 = run("""
        //@version=6
        indicator("v6")
        total = 0
        for value in array.from(2, 3)
            total += value
        plot(total, "v6")
    """)
    check(v6.values("v6") == listOf(5.0, 5.0, 5.0))
    // Reproduce the location reported by the user without replacing their script.
    val reportedLine = "//@version=5\nindicator(\"test\")\n" + "// padding\n".repeat(368) +
        "for block in array.from(1)\n    plot(block, \"loop\")"
    val reported = run(reportedLine)
    check(reported.values("loop") == listOf(1.0, 1.0, 1.0))

    val nested = run("""
        //@version=5
        indicator("nested")
        a = array.from(1, 2)
        sum = 0
        for value in a
            for value in a
                sum += value
            sum += value * 10
        plot(sum, "nested")
    """)
    check(nested.values("nested") == listOf(36.0, 36.0, 36.0))

    val flow = run("""
        //@version=5
        indicator("flow")
        a = array.from(1, 2, 3, 4)
        result = 0
        for [i, value] in a
            if i == 1
                continue
            if value == 4
                break
            result += value
        empty = array.new_int()
        for unused in empty
            result := 999
        for [_, val] in array.from(5)
            result += val
        for [idx, _] in array.from(10, 20)
            result += idx
        plot(result, "flow")
    """)
    check(flow.values("flow") == listOf(10.0, 10.0, 10.0))

    val mutation = run("""
        //@version=5
        indicator("mutable")
        a = array.from(1, 2)
        sum = 0
        for [i, val] in a
            sum += val
            if i == 0
                array.push(a, 3)
        plot(sum, "append")
        b = array.from(1, 2, 3)
        total = 0
        for [i, val] in b
            total += val
            if i == 0
                array.remove(b, 0)
        plot(total, "remove")
    """)
    check(mutation.values("append") == listOf(6.0, 6.0, 6.0))
    check(mutation.values("remove") == listOf(4.0, 4.0, 4.0))

    val drawings = run("""
        //@version=5
        indicator("box loop", overlay=true)
        var boxes = array.new_box()
        if bar_index == 0
            array.push(boxes, box.new(0, 12, 0, 9))
            array.push(boxes, box.new(0, 11, 0, 10))
        for currentBox in boxes
            box.set_right(currentBox, bar_index)
    """)
    check(drawings.drawings.boxes.size == 2)
    check(drawings.drawings.boxes.all { it.rightTime == bars.last().time })

    val bad = PineEngine.execute("indicator(\"bad\")\nfor item in 42\n    plot(item)", bars, emptyMap(), "1", "TEST")
    check(bad.error?.message?.contains("expects an array") == true)
    val invalid = PineEngine.execute("indicator(\"bad\")\nfor [i, i] in array.from(1)\n    plot(i)", bars, emptyMap(), "1", "TEST")
    check(invalid.error?.line == 2)
    val runaway = "indicator(\"loop\")\na = array.from(1)\nfor item in a\n    array.push(a, item)"
    val program = PineParser(PineLexer(runaway).tokenize(), 5).parseProgram()
    val error = runCatching { PineInterpreter(bars, emptyMap(), "1", "TEST", maxSteps=100).run(program) }.exceptionOrNull()
    check(error is PineError && error.message!!.contains("Execution limit"))
    println("OK — Pine for...in values, index, scope, flow, array mutations, boxes, errors and limits")
}
