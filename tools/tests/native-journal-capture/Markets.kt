package com.pricealert.dossier.ui.markets

import kotlin.math.abs

enum class DrawingTool(val id: String) { NONE("none"), RECT("rect"), LONG("long"), SHORT("short") }

data class ChartDrawing(
    val id: String = "",
    val tool: DrawingTool = DrawingTool.LONG,
    val t1: Long = 0,
    val p1: Double = 0.0,
    val t2: Long = 0,
    val p2: Double = 0.0,
    val note: String = "",
    val stopPrice: Double? = null,
)

internal fun isPosition(tool: DrawingTool) = tool == DrawingTool.LONG || tool == DrawingTool.SHORT
