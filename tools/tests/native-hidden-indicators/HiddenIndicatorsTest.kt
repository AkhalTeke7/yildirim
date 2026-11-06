import com.pricealert.dossier.data.indicators.HiddenIndicators

/**
 * The rules that make "hide an indicator, switch tabs, come back" behave:
 * the choice is stored per chart, a write only touches its own chart, and a
 * corrupt map never throws its way into the chart screen.
 */
fun main() {
    var checks = 0
    fun check(name: String, ok: Boolean) {
        if (!ok) error("FAILED: $name")
        checks += 1
    }

    // A fresh install hides nothing.
    check("empty map has no hidden ids", HiddenIndicators.idsFor("{}", "XAUUSD", "15").isEmpty())
    check("null map has no hidden ids", HiddenIndicators.idsFor(null, "XAUUSD", "15").isEmpty())

    // Hiding one id stores it for that chart only.
    val one = HiddenIndicators.setHidden("{}", "XAUUSD", "15", "ob", true)
    check("the chart reports the hidden id", HiddenIndicators.idsFor(one, "XAUUSD", "15") == setOf("ob"))
    check(
        "another timeframe is untouched",
        HiddenIndicators.idsFor(one, "XAUUSD", "60").isEmpty(),
    )
    check(
        "another instrument is untouched",
        HiddenIndicators.idsFor(one, "EURUSD", "15").isEmpty(),
    )

    // A second chart keeps its own set, and writing it does not clear the first.
    val two = HiddenIndicators.setHidden(one, "EURUSD", "5", "poc", true)
    check(
        "the first chart still hides its own id",
        HiddenIndicators.idsFor(two, "XAUUSD", "15") == setOf("ob"),
    )
    check(
        "the second chart hides its own id",
        HiddenIndicators.idsFor(two, "EURUSD", "5") == setOf("poc"),
    )

    // Showing again removes it, and leaves no empty scope behind.
    val shown = HiddenIndicators.setHidden(two, "XAUUSD", "15", "ob", false)
    check("showing removes the id", HiddenIndicators.idsFor(shown, "XAUUSD", "15").isEmpty())
    check(
        "the other chart is still hidden",
        HiddenIndicators.idsFor(shown, "EURUSD", "5") == setOf("poc"),
    )
    check("an emptied scope is dropped", !shown.contains("XAUUSD|15"))

    // Several ids on one chart survive together, and repeats collapse.
    var many = HiddenIndicators.withIds("{}", "XAUUSD", "15", setOf("a", "b", "b", "  "))
    check("ids are deduplicated and blanks dropped", HiddenIndicators.idsFor(many, "XAUUSD", "15") == setOf("a", "b"))
    many = HiddenIndicators.setHidden(many, "XAUUSD", "15", "c", true)
    check("a third id joins the set", HiddenIndicators.idsFor(many, "XAUUSD", "15") == setOf("a", "b", "c"))

    // A corrupt map reads as nothing hidden instead of throwing on the chart screen.
    check("corrupt json is ignored", HiddenIndicators.idsFor("{not json", "XAUUSD", "15").isEmpty())
    check("blank json is ignored", HiddenIndicators.idsFor("   ", "XAUUSD", "15").isEmpty())
    val repaired = HiddenIndicators.setHidden("{not json", "XAUUSD", "15", "ob", true)
    check("a write repairs a corrupt map", HiddenIndicators.idsFor(repaired, "XAUUSD", "15") == setOf("ob"))

    // Two writes in a row are both kept: the store applies each one inside its
    // own transaction, so the second edit sees what the first wrote instead of a
    // stale copy of the map.
    var sequential = "{}"
    sequential = HiddenIndicators.setHidden(sequential, "XAUUSD", "15", "a", true)
    sequential = HiddenIndicators.setHidden(sequential, "XAUUSD", "15", "b", true)
    check(
        "two quick hides both survive",
        HiddenIndicators.idsFor(sequential, "XAUUSD", "15") == setOf("a", "b"),
    )
    // Interleaved charts: a write for one never replays the other's old value.
    sequential = HiddenIndicators.setHidden(sequential, "XAUUSD", "15", "a", false)
    check(
        "showing one leaves the other hidden",
        HiddenIndicators.idsFor(sequential, "XAUUSD", "15") == setOf("b"),
    )

    // The scope key is stable for the pair that identifies a chart.
    check("scope is symbol|interval", HiddenIndicators.scope("XAUUSD", "15") == "XAUUSD|15")
    check(
        "the scope is case- and space-insensitive at the edges",
        HiddenIndicators.scope(" XAUUSD ", "15") == "XAUUSD|15",
    )

    println("OK - $checks checks: hidden indicators are per chart, survive writes, and never throw")
}
