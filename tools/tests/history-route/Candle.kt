package com.pricealert.dossier.data.local
data class Candle(val time:Long, val open:Double=100.0, val high:Double=100.0,
                  val low:Double=100.0, val close:Double=100.0, val volume:Double=0.0)
