package com.pricealert.dossier.data.local

data class Candle(val time: Long, val open: Double = 0.0, val high: Double, val low: Double, val close: Double)
