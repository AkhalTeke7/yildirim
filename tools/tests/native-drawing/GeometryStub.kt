package com.pricealert.dossier.ui.markets

import kotlin.math.sqrt

data class Offset(val x: Float, val y: Float) {
    operator fun plus(other: Offset) = Offset(x + other.x, y + other.y)
    operator fun minus(other: Offset) = Offset(x - other.x, y - other.y)
    operator fun times(scale: Float) = Offset(x * scale, y * scale)
    fun getDistance() = sqrt(x * x + y * y)
}

enum class DrawingTool { NONE, TREND, RAY, LINE, MEASURE }
