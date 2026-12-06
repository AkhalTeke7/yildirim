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
    val ema = """//@version=5
indicator("EMA Cross Signal", overlay=true)
fastEMA = ta.ema(close, 9)
slowEMA = ta.ema(close, 21)
plot(fastEMA, color=color.blue, title="Fast EMA")
plot(slowEMA, color=color.orange, title="Slow EMA")
buySignal = ta.crossover(fastEMA, slowEMA)
sellSignal = ta.crossunder(fastEMA, slowEMA)
plotshape(buySignal, style=shape.triangleup, location=location.belowbar, color=color.green, size=size.small, title="Buy Signal")
plotshape(sellSignal, style=shape.triangledown, location=location.abovebar, color=color.red, size=size.small, title="Sell Signal")"""
    val emaRun = AiIndicatorValidation.run(ema, bars, "1", "TEST")
    check(emaRun.error == null) { emaRun.error!!.pretty }
    check(emaRun.result!!.barsEvaluated == bars.size)
    check(emaRun.result!!.drawings.plots.size >= 2)
    val linked = AiIndicatorValidation.run(ema.replace("color.blue", "[color.blue](http://color.blue)"), bars, "1", "TEST")
    check(linked.error != null && linked.result == null) { "Markdown-corrupted code must not be installed" }
    val syntax = AiIndicatorValidation.run("indicator(\"x\")\nplot(", bars, "1", "TEST")
    check(syntax.error != null && syntax.result == null)
    val unsupported = AiIndicatorValidation.run("//@version=4\nindicator(\"x\")\nplot(close)", bars, "1", "TEST")
    check(unsupported.error != null && unsupported.result == null)
    val runtime = AiIndicatorValidation.run("indicator(\"x\")\nplot(hour(time))", bars, "1", "TEST")
    check(runtime.error != null && runtime.result == null)
    println("OK — indicator intent, source limits and real Pine success/parse/runtime/version failures")
}
