package com.pricealert.dossier.data.ai
fun main() {
    check(AppGuide.answer("How do I enable FVG?").contains("0.25"))
    check(AppGuide.answer("تایم فریم FVG را چجوری تنظیم کنم؟").contains("۵ دقیقه"))
    check(AppGuide.answer("اف وی جی چیه؟").contains("گپ FVG"))
    check(AppGuide.answer("iFVG چیست؟").contains("گپ معکوس"))
    check(AppGuide.answer("RSI چطور فعال میشه؟").contains("۳۰"))
    check(AppGuide.answer("انگالف چیه؟").contains("Candles"))
    check(AppGuide.answer("چطور فعال کنم؟", "FVG چیست؟").contains("گپ FVG"))
    check(AppGuide.answer("What is tomorrow's gold price?").contains("Which section"))
    check(AppGuide.answer("تنظیمات حافظه").contains("Clear data"))
    check(AppGuide.systemContext().contains("All enabled sections"))
    check(AppGuide.systemContext().contains("Never paste API keys"))
    println("OK — offline Persian/English app help, follow-up, unknown-question fallback and keyed model reference")
}
