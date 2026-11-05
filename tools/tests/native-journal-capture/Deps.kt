package com.pricealert.dossier.data

data class PairMeta(val pair: String, val symbol: String, val fixed: Int)
val TRACKED_PAIRS = listOf(PairMeta("Gold / USD", "OANDA:XAUUSD", 2))
