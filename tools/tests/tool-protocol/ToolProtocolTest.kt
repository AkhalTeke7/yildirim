package com.pricealert.dossier.data.ai

fun main() {
    for (request in listOf("برای بیتکوین زیر ۴۰۰۰۰ هشدار بساز", "Set an alert for BTC below 40000", "هشدار قیمت رو ثبت کن")) check(AiAlertIntent.requestsCreation(request))
    for (request in listOf("How do I create an alert?", "چطور هشدار بسازم", "فقط پیشنهاد هشدار بده", "Don't create an alert", "List my alerts", "What does this page say?")) check(!AiAlertIntent.requestsCreation(request))
    val allowed = setOf("create_test_indicator", "get_candles")
    val args = """{"name":"EMA Cross Signal","code":"//@version=5\nindicator(\"EMA {}\", overlay=true)\nplot(ta.ema(close, 9), color=color.blue)","paneIndex":0}"""
    for (header in listOf("call:create_test_indicator ", "call:create*test*indicator ", "```call:create_test_indicator ")) {
        val text = header + args
        val invocation = ToolProtocol.invocations(text, allowed).single()
        check(invocation.name == "create_test_indicator")
        check(invocation.args.optString("code").contains("EMA {}"))
        check(ToolProtocol.clean(text, allowed).isBlank())
    }
    for (fence in listOf("tool", "json", "")) {
        val text = "Before\n```$fence\n{\"tool\":\"create_test_indicator\",\"args\":$args}\n```\nAfter"
        check(ToolProtocol.invocations(text, allowed).single().args.optString("name") == "EMA Cross Signal")
        check(ToolProtocol.clean(text, allowed) == "Before\n\nAfter")
    }
    check(ToolProtocol.invocations("call:unknown $args", allowed).isEmpty())
    check(ToolProtocol.invocations("call:create_test_indicator {\"code\":", allowed).isEmpty())
    check(ToolProtocol.attempted("call:create_test_indicator {\"code\":"))
    check(ToolProtocol.invocations("Ordinary answer", allowed).isEmpty())
    check(ToolProtocol.clean("Normal **Markdown**", allowed) == "Normal **Markdown**")
    val partial = "```tool {\"tool\":\"create_test_indicator\",\"args\":{"
    for (i in 1..partial.length) check(com.pricealert.dossier.ui.ai.readableStream(partial.take(i)).isBlank())
    check(com.pricealert.dossier.ui.ai.readableStream("call:create*test*indicator " + args).isBlank())
    check(com.pricealert.dossier.ui.ai.readableStream("## Title\n**Readable**").contains("Readable"))
    println("OK — production Kotlin tool protocol: call/fences, decorated names, balanced JSON strings, prose cleanup, malformed and unknown calls")
}
