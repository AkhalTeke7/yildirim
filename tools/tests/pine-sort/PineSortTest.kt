import com.pricealert.dossier.pine.*

private val bars = (0..2).map { PineBar(it * 60_000L, 10.0, 12.0, 9.0, 11.0) }
private fun execute(source: String) = PineEngine.execute(source.trimIndent(), bars, emptyMap(), "1", "TEST")
private fun run(source: String): PineRunResult {
    val result = execute(source)
    check(result.error == null) { result.error!!.pretty }
    return result.result!!
}
private fun PineRunResult.values(title: String) = drawings.plots.single { it.title == title }.values
private fun PineRunResult.all(title: String, value: Double) = check(values(title) == List(bars.size) { value })

fun main() {
    for (version in listOf(5, 6)) {
        val result = run("""
            //@version=$version
            indicator("sort")
            a = array.from(3, -2, 7, 1)
            alias = a
            array.sort(a, order.descending)
            plot(array.get(alias, 0), "alias")
            plot(array.get(a, 0), "desc-first")
            plot(array.get(a, 3), "desc-last")
            array.sort(a)
            plot(array.get(a, 0), "asc-first")
            plot(array.get(a, 3), "asc-last")
            a.sort(order = order.descending)
            plot(array.get(a, 1), "method")
            array.sort(order = order.ascending, id = a)
            plot(array.get(a, 1), "named")
        """)
        result.all("alias", 7.0); result.all("desc-first", 7.0); result.all("desc-last", -2.0)
        result.all("asc-first", -2.0); result.all("asc-last", 7.0)
        result.all("method", 3.0); result.all("named", 1.0)
    }
    val indices = run("""
        //@version=5
        indicator("indices")
        a = array.from(8, 3, 6)
        descending = array.sort_indices(order = order.descending, id = a)
        ascending = a.sort_indices()
        plot(array.get(descending, 0), "descending-first")
        plot(array.get(descending, 2), "descending-last")
        plot(array.get(ascending, 0), "ascending-first")
        plot(array.get(ascending, 2), "ascending-last")
        plot(array.get(a, 0), "original-first")
    """)
    indices.all("descending-first", 0.0); indices.all("descending-last", 1.0)
    indices.all("ascending-first", 1.0); indices.all("ascending-last", 0.0); indices.all("original-first", 8.0)
    val special = run("""
        //@version=5
        indicator("special")
        n = array.from(na, -1, 5, na, 0)
        array.sort(n)
        plot(array.get(n, 0), "number-first")
        plot(na(array.get(n, 4)) ? 1 : 0, "na-last")
        array.sort(n, order.descending)
        plot(na(array.get(n, 0)) ? 1 : 0, "na-first-desc")
        plot(array.get(n, 2), "number-first-desc")
        strings = array.from("z", "", "a")
        strings.sort()
        plot(array.get(strings, 0) == "a" ? 1 : 0, "string-first")
        plot(array.get(strings, 2) == "" ? 1 : 0, "empty-last")
        strings.sort(order.descending)
        plot(array.get(strings, 0) == "" ? 1 : 0, "empty-first-desc")
        empty = array.from()
        empty.sort(order.descending)
        plot(array.size(empty.sort_indices()), "empty")
    """)
    special.all("number-first", -1.0); special.all("na-last", 1.0); special.all("na-first-desc", 1.0)
    special.all("number-first-desc", 5.0); special.all("string-first", 1.0); special.all("empty-last", 1.0)
    special.all("empty-first-desc", 1.0); special.all("empty", 0.0)

    // Reproduce the reported line without pretending we have the user's private indicator.
    val report = "//@version=5\nindicator(\"test\")\n" + "// padding\n".repeat(449) +
        "a = array.from(1, 3, 2)\narray.sort(a, order.descending)\nplot(array.get(a, 0), \"sorted\")"
    run(report).all("sorted", 3.0)
    for (bad in listOf(
        "array.sort(array.from(1, 2), \"descending\")",
        "array.sort(array.from(1, 2), na)",
        "array.sort(array.from(1, \"a\"))",
        "array.sort(array.from(true, false))",
        "array.sort(array.from(color.red, color.green))",
        "array.sort(array.from(1), order.ascending, 0)",
    )) {
        val failure = execute("indicator(\"invalid\")\n$bad")
        check(failure.error != null) { "Expected an error for $bad" }
    }
    val runaway = "indicator(\"limited\")\na = array.from(4,3,2,1)\narray.sort(a)"
    val program = PineParser(PineLexer(runaway).tokenize(), 5).parseProgram()
    val failure = runCatching { PineInterpreter(bars, emptyMap(), "1", "TEST", maxSteps=15).run(program) }.exceptionOrNull()
    check(failure is PineError && failure.message!!.contains("Execution limit") && failure.line == 3)
    println("OK — Pine array sorting, orders, indices, missing values, validation and limits")
}
