import com.pricealert.dossier.pine.*

private val bars = (0..2).map { PineBar(it * 60_000L, 10.0, 12.0, 9.0, 11.0) }
private fun execute(src: String) = PineEngine.execute(src.trimIndent(), bars, emptyMap(), "1", "TEST")
private fun run(src: String): PineTable {
    val out = execute(src)
    check(out.error == null) { out.error!!.pretty }
    return checkNotNull(out.result!!.drawings.table)
}

fun main() {
    for (version in listOf(5, 6)) {
        val table = run("""
            //@version=$version
            indicator("merge table", overlay=true)
            var table dash = table.new(position.top_right, 4, 3)
            if barstate.isfirst
                table.merge_cells(dash, 0, 0, 2, 1)
                dash.merge_cells(start_column=3, start_row=1, end_column=3, end_row=2)
            if barstate.islast
                table.cell(dash, 0, 0, "Header", text_color=color.white, bgcolor=color.red)
                table.cell(dash, 1, 0, "Hidden", bgcolor=color.green)
                table.cell(dash, 0, 1, "Also hidden")
                table.cell(dash, 3, 0, "Outside")
                table.cell(dash, 3, 1, "Side")
        """)
        check(table.merges == listOf(PineTableMerge(0,0,2,1), PineTableMerge(3,1,3,2)))
        check(table.cells.first { it.text == "Header" }.backgroundColor == 0xFFFF5252L)
        val grid = PineTableLayout(table)
        check(!grid.covered(0, 0) && grid.covered(1, 0) && grid.covered(0, 1) && !grid.covered(3, 0))
        check(grid.hideVertical(1, 0) && grid.hideVertical(2, 1) && !grid.hideVertical(3, 0))
        check(grid.hideHorizontal(1, 1) && !grid.hideHorizontal(0, 2) && grid.hideHorizontal(3, 2))
        check(grid.anchor(0,0) == table.merges.first())
    }
    val after = run("""
        indicator("after")
        var table t = table.new(position.top_right, 3, 2)
        if barstate.islast
            table.cell(t, 0, 0, "first")
            table.cell(t, 1, 0, "covered")
            table.merge_cells(table_id=t, end_row=0, end_column=2, start_row=0, start_column=0)
    """)
    check(after.merges == listOf(PineTableMerge(0,0,2,0)))
    check(PineTableLayout(after).covered(1,0))
    val recreated = run("""
        indicator("new table clears state")
        t = table.new(position.top_right, 2, 1)
        if barstate.isfirst
            table.cell(t, 1, 0, "old")
            table.merge_cells(t, 0, 0, 1, 0)
        if barstate.islast
            table.cell(t, 0, 0, "new")
    """)
    check(recreated.merges.isEmpty() && recreated.cells.single().text == "new")
    val cases = listOf(
        "table.merge_cells(t, 2, 0, 1, 0)",
        "table.merge_cells(t, 0, 0, 3, 0)",
        "table.merge_cells(t, -1, 0, 1, 0)",
        "table.merge_cells(t, 0.5, 0, 1, 0)",
        "table.merge_cells(t, na, 0, 1, 0)",
        "table.merge_cells(t, true, 0, 1, 0)",
        "table.merge_cells(na, 0, 0, 1, 0)",
        "table.merge_cells(t, 0, 0, 1, 1)\n    table.merge_cells(t, 1, 1, 2, 1)",
    )
    for (op in cases) {
        val result = execute("indicator(\"invalid\")\nvar table t = table.new(position.top_right, 3, 2)\nif barstate.isfirst\n    $op")
        check(result.error != null && result.error!!.pretty.contains("table.merge_cells")) { "Expected error: $op" }
    }
    // Reproduce the reported line number, without inventing the user's actual script.
    val source = "//@version=5\nindicator(\"line test\")\n" + "// padding\n".repeat(479) +
        "var table t = table.new(position.top_right, 3, 1)\nif barstate.islast\n    table.merge_cells(t, 0, 0, 2, 0)\n"
    check(run(source).merges.size == 1)
    println("OK — Pine v5/v6 table merge, method/named calls, layout, recreation and invalid ranges")
}
