package com.pricealert.dossier.data.ai

import com.pricealert.dossier.pine.PineBar
import com.pricealert.dossier.pine.PineEngine

/** Pure validation; this only demonstrates that the supported interpreter ran,
 * not that the indicator's trading logic is correct or profitable. */
internal object AiIndicatorValidation {
    const val MAX_SOURCE = 64_000
    const val MAX_BARS = 1_000

    fun userRequestedIndicator(text: String): Boolean =
        Regex("indicator|pine\\s*script|اندیکاتور|اندیکیتور|ایندیکاتور|اسکریپت", RegexOption.IGNORE_CASE).containsMatchIn(text)

    fun sourceError(code: String): String? = when {
        code.isBlank() -> "Pine source is required."
        code.length > MAX_SOURCE -> "Pine source exceeds $MAX_SOURCE characters."
        !Regex("(?m)^\\s*indicator\\s*\\(").containsMatchIn(code) -> "A Pine indicator(...) declaration is required; strategies are not supported."
        else -> null
    }

    fun run(code: String, bars: List<PineBar>, timeframe: String, symbol: String): PineEngine.Outcome =
        PineEngine.execute(code, bars.takeLast(MAX_BARS), emptyMap(), timeframe, symbol)
}
