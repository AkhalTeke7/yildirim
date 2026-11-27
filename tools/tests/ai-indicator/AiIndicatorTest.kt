package com.pricealert.dossier.data.ai

import com.pricealert.dossier.pine.PineBar

fun main() {
    check(AiIndicatorValidation.userRequestedIndicator("یک اندیکاتور میانگین بساز"))
    check(AiIndicatorValidation.userRequestedIndicator("Create a Pine Script indicator"))
    check(!AiIndicatorValidation.userRequestedIndicator("What is the gold price?"))
    check(AiIndicatorValidation.sourceError("") != null)
    check(AiIndicatorValidation.sourceError("strategy(\"x\")") != null)
    check(AiIndicatorValidation.sourceError("// indicator(\"fake\")\nplot(close)") != null)
    check(AiIndicatorValidation.sourceError("indicator(\"x\")\n" + "x".repeat(64_000)) != null)
    val bars = List(50) { i -> PineBar(1700000000000L + i * 60000, 100.0 + i, 102.0 + i, 99.0 + i, 101.0 + i, 1.0, true) }
    val valid = """//@version=5
indicator("AI test", overlay=true)
plot(ta.sma(close, 5), "SMA")"""
    check(AiIndicatorValidation.sourceError(valid) == null)
    val run = AiIndicatorValidation.run(valid, bars, "1", "TEST")
    check(run.error == null) { run.error!!.pretty }
    check(run.result!!.barsEvaluated == 50)
    check(run.result!!.drawings.plots.isNotEmpty())
    val syntax = AiIndicatorValidation.run("indicator(\"x\")\nplot(", bars, "1", "TEST")
    check(syntax.error != null && syntax.result == null)
    val unsupported = AiIndicatorValidation.run("//@version=4\nindicator(\"x\")\nplot(close)", bars, "1", "TEST")
    check(unsupported.error != null && unsupported.result == null)
    val runtime = AiIndicatorValidation.run("indicator(\"x\")\nplot(hour(time))", bars, "1", "TEST")
    check(runtime.error != null && runtime.result == null)
    println("OK — indicator intent, source limits and real Pine success/parse/runtime/version failures")
}
