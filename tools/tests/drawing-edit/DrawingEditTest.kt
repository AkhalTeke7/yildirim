package com.pricealert.dossier.ui.markets

fun main() {
    val key = ChartDrawings.key("XAUUSD", "15")
    check(key == ChartDrawings.key("XAUUSD", "5"))
    val legacy = """{"XAUUSD|15":[{"id":"box","tool":"rect","t1":1000,"p1":20.0,"t2":2000,"p2":10.0}],"OTHER|1":[]}"""
    val box = ChartDrawings.decode(legacy, key).single()
    check(box.note.isEmpty() && box.color == null && box.width == null)
    val labeled = box.copy(note = "Entry zone", color = "#123456", width = 3.2f, fillColor = "#ccaa44", fillOpacity = 0.35f)
    val encoded = ChartDrawings.encode(legacy, key, listOf(labeled))
    check(ChartDrawings.decode(encoded, key) == listOf(labeled))
    check(encoded.contains("3.2"))
    check(ChartDrawings.color("#FF00aA") == "#ff00aa")
    check(ChartDrawings.color("red") == null && ChartDrawings.width(Double.NaN) == null && ChartDrawings.width(100.0) == null)
    check(encoded.contains("OTHER|1") && !encoded.contains("XAUUSD|15"))
    val multiple = """{"XAUUSD|5":[{"id":"x","tool":"rect","t1":1000,"p1":20,"t2":2000,"p2":10}],"XAUUSD|15":[{"id":"y","tool":"h","t1":1000,"p1":15,"t2":1000,"p2":15},{"id":"x","tool":"rect","t1":1000,"p1":25,"t2":2000,"p2":10}]}"""
    val combined = ChartDrawings.decode(multiple, key)
    check(combined.size == 3 && combined.map { it.id }.distinct().size == 3)
    val migrated = ChartDrawings.encode(multiple, key, combined.drop(1))
    check(ChartDrawings.decode(migrated, key).size == 2 && !migrated.contains("XAUUSD|5"))
    check(ChartDrawings.decode(ChartDrawings.encode(migrated, key, emptyList()), key).isEmpty())
    val origin = 1000L to 20.0
    val target = 1500L to 25.0
    val a = editChartDrawing(labeled, "a", origin, target)
    check(a.t1 == 1500L && a.p1 == 25.0 && a.t2 == 2000L && a.p2 == 10.0 && a.note == "Entry zone")
    val corner = editChartDrawing(labeled, "ab", origin, target)
    check(corner.t1 == 1500L && corner.p2 == 25.0 && corner.p1 == 20.0 && corner.t2 == 2000L)
    val moved = editChartDrawing(labeled, "move", origin, target)
    check(moved.t1 == 1500L && moved.t2 == 2500L && moved.p1 == 25.0 && moved.p2 == 15.0)
    check(moved.color == "#123456" && moved.width == 3.2f && moved.fillColor == "#ccaa44" && moved.fillOpacity == 0.35f)
    val h = labeled.copy(tool = DrawingTool.HLINE, p2 = 20.0)
    val hm = editChartDrawing(h, "move", origin, target)
    check(hm.t1 == h.t1 && hm.t2 == h.t2 && hm.p1 == 25.0 && hm.p2 == 25.0)
    val v = labeled.copy(tool = DrawingTool.VLINE, t2 = 1000L)
    val vm = editChartDrawing(v, "move", origin, target)
    check(vm.t1 == 1500L && vm.t2 == 1500L && vm.p1 == v.p1 && vm.p2 == v.p2)
    check(ChartDrawings.decode(ChartDrawings.encode(encoded, key, emptyList()), key).isEmpty())
    println("OK — legacy drawings, note persistence, individual geometry edits, and clear")
}
