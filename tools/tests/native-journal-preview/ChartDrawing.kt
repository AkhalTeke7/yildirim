package com.pricealert.dossier.ui.markets

/** Value equality is the only thing the preview needs from a drawing. */
data class ChartDrawing(val id: String, val p1: Double = 0.0, val p2: Double = 0.0, val note: String = "")
