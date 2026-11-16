import com.pricealert.dossier.pine.*
import java.io.File

private fun discover(source: String) = PineEngine.collectInputs(source.trimIndent())

fun main() {
    val source = """
        //@version=5
        indicator("Input test", overlay=true)
        groupName = "Controls"
        length = input.int(14, "Length", minval=1, maxval=100, group=groupName)
        enabled = input.bool(true, "Enabled", group=groupName)
        shade = input.color(#ff3366, "Shade", group=groupName)
        mode = input.string("Slow", "Mode", options=["Slow", "Fast"])
        plot(close, "price")
    """.trimIndent()
    val specs = discover(source)
    check(specs.map { it.title } == listOf("Length", "Enabled", "Shade", "Mode")) { specs.toString() }
    check(specs.map { it.kind } == listOf(PineInputKind.INT, PineInputKind.BOOL, PineInputKind.COLOR, PineInputKind.STRING))
    check(specs[0].defaultValue == "14" && specs[0].min == 1.0 && specs[0].max == 100.0 && specs[0].group == "Controls")
    check(specs[1].defaultValue == "true" && specs[2].defaultValue == "#ff3366")
    check(specs[3].options == listOf("Slow", "Fast")) { specs[3].toString() }

    val bar = PineBar(0L, 1.0, 1.0, 1.0, 1.0)
    val run = PineEngine.execute(source, listOf(bar), emptyMap(), "60", "TEST")
    check(run.error == null) { run.error!!.pretty }
    check(specs == run.inputSpecs) { "discovery keys or metadata differ from a real run" }
    val changed = PineEngine.execute(source, listOf(bar), mapOf(specs[0].id to "25"), "60", "TEST")
    check(changed.error == null && changed.inputSpecs == specs)

    // A valid but unrelated runtime error before a declaration must not leave
    // the settings screen empty when there is no chart data to probe.
    val failing = """
        //@version=5
        indicator("Failure before inputs")
        plot(hour(time), "bad")
        length = input.int(21, "Later length", minval=1)
        enabled = input.bool(false, "Later switch")
    """.trimIndent()
    val failedRun = PineEngine.execute(failing, listOf(bar), emptyMap(), "60", "TEST")
    check(failedRun.error != null && failedRun.inputSpecs.isEmpty())
    check(discover(failing).map { it.title } == listOf("Later length", "Later switch"))

    val script = File("app/src/main/assets/pine/smc_order_blocks_v5_confirmed.pine").readText()
    val orderBlocks = discover(script)
    check(orderBlocks.size == 17) { "bundled script: ${orderBlocks.map { it.title }}" }
    check(orderBlocks.any { it.title == "Max Legs" && it.max == 15.0 })
    check(orderBlocks.any { it.title == "Show Invalidated OBs" && it.kind == PineInputKind.BOOL })
    check(orderBlocks.any { it.title == "Tier A color" && it.kind == PineInputKind.COLOR })

    check(discover("//@version=4\nindicator(\"unsupported\")\na = input.int(1, \"X\")").isEmpty())
    check(discover("indicator(\"invalid\")\na = input.int(").isEmpty())
    println("OK — Pine input discovery, metadata, saved keys, unrelated failures and bundled study")
}
