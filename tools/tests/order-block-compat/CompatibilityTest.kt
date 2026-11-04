package com.pricealert.dossier.data.indicators

import com.pricealert.dossier.pine.*
import java.io.File
import java.util.Random

fun main() {
    val original = File("tools/tests/order-block-script/user-original.pine").readText()
    val repaired = File("app/src/main/assets/pine/smc_order_blocks_v5_confirmed.pine").readText()
    check(OrderBlockCompatibility.isOriginal(original))
    val random = Random(0)
    var price = 100.0
    val bars = (0 until 400).map { i ->
        val open = price
        val trend = if ((i / 24) % 2 == 0) 0.17 else -0.17
        val jump = when (i % 24) { 6, 7, 8 -> trend * 5; 16 -> -trend * 2; else -> 0.0 }
        val close = open + trend + jump + (random.nextDouble() - 0.5) * 0.9
        price = close
        PineBar(1_600_000_000_000L + i * 900_000L, open, maxOf(open, close) + random.nextDouble() * 0.08,
            minOf(open, close) - random.nextDouble() * 0.08, close, 100 + random.nextDouble() * 40, i != 399)
    }
    val originalRun = PineEngine.execute(original, bars, emptyMap(), "15", "TEST")
    check(originalRun.error == null) { originalRun.error!!.pretty }
    val repairedRun = PineEngine.execute(repaired, bars, emptyMap(), "15", "TEST")
    check(repairedRun.error == null) { repairedRun.error!!.pretty }
    val oldTable = originalRun.inputSpecs.single { it.title == "Show Info Table" }.id
    val newTable = repairedRun.inputSpecs.single { it.title == "Show Info Table" }.id
    val oldLegs = originalRun.inputSpecs.single { it.title == "Max Legs" }.id
    val mapped = OrderBlockCompatibility.settings(original, mapOf(oldTable to "false", oldLegs to "3"))
    check(mapped[newTable] == "false" && mapped[oldLegs] == "3")
    val result = PineEngine.execute(repaired, bars, mapped, "15", "TEST")
    check(result.error == null) { result.error!!.pretty }
    check(result.result!!.drawings.table == null && result.result!!.drawings.lines.isEmpty())
    check(!OrderBlockCompatibility.isOriginal(original + "\n// custom edit"))
    println("OK — original v5 inputs map to corrected execution without mutating source")
}
