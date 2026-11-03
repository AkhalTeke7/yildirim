package com.pricealert.dossier.data
data class PriceQuote(val symbol: String, val price: Double)

data class PairMeta(val pair: String, val symbol: String)
val TRACKED_PAIRS = listOf(PairMeta("Gold / USD", "XAUUSD"))
fun normalizeNumber(value: String) = value.trim()
