package com.pricealert.dossier.data.ai

/** Only the user's current message can authorize a write, never a tool result. */
internal object AiAlertIntent {
    fun requestsCreation(text: String): Boolean {
        if (!Regex("alert|هشدار|آلارم", RegexOption.IGNORE_CASE).containsMatchIn(text)) return false
        if (Regex("\\bhow\\b|explain|tutorial|do not|don't|چطور|چگونه|نحوه|آموزش|نساز|نکن|فقط.*پیشنهاد", RegexOption.IGNORE_CASE).containsMatchIn(text)) return false
        return Regex("\\b(create|add|set|arm|save)\\b|بساز|بذار|بزار|بگذار|ایجاد|ثبت|تنظیم|فعال", RegexOption.IGNORE_CASE).containsMatchIn(text)
    }
}
