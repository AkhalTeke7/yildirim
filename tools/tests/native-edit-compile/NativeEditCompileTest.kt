package com.pricealert.dossier.ui.markets

// Minimal pointer stand-ins; the gesture block itself is extracted from PriceChart.kt.
data class ChartDrawing(val id: String, val value: Float = 0f, val locked: Boolean = false)
data class Position(val x: Float, val y: Float) {
    operator fun minus(other: Position) = Position(x - other.x, y - other.y)
    fun getDistance() = kotlin.math.sqrt(x * x + y * y)
}
data class Change(val id: Int, val position: Position, val pressed: Boolean, val previousPressed: Boolean) {
    fun consume() = Unit
}
data class Event(val changes: List<Change>)
class Config(val touchSlop: Float = 3f)
class Box
var editDraft: ChartDrawing? = null
var selectedId: String? = null
val updates = mutableListOf<ChartDrawing>()
var events = ArrayDeque<Event>()
fun selectDrawingState(id: String?) { selectedId = id }
fun updateDrawingState(drawing: ChartDrawing) { updates.add(drawing) }
fun pointOf(position: Position, box: Box): Pair<Long, Double>? = 0L to position.y.toDouble()
fun editChartDrawing(drawing: ChartDrawing, part: String, start: Pair<Long, Double>, point: Pair<Long, Double>) = drawing.copy(value = point.second.toFloat())
fun awaitPointerEvent(): Event = events.removeFirst()
inline fun awaitEachGesture(block: () -> Unit) = block()

fun main() {
    val drawing = ChartDrawing("one")
    fun run(input: ChartDrawing?, vararg sequence: Event) {
        events = ArrayDeque(sequence.toList()); updates.clear(); editDraft = null; selectedId = null
        exerciseProductionGesture(input)
    }
    fun event(x: Float, y: Float, pressed: Boolean, previous: Boolean = true, multi: Boolean = false): Event {
        val changes = mutableListOf(Change(1, Position(x, y), pressed, previous))
        if (multi) changes.add(Change(2, Position(x, y), true, true))
        return Event(changes)
    }
    run(drawing, event(20f, 10f, true), event(20f, 10f, false))
    check(updates == listOf(drawing.copy(value = 10f)) && selectedId == drawing.id && editDraft == null)
    run(drawing, event(0f, 0f, false))
    check(updates.isEmpty() && editDraft == null)
    run(drawing, event(20f, 10f, false, previous = false))
    check(updates.isEmpty() && editDraft == null)
    run(drawing, event(20f, 10f, true, multi = true), event(20f, 10f, false))
    check(updates.isEmpty() && editDraft == null)
    run(drawing.copy(locked = true), event(20f, 10f, true), event(20f, 10f, false))
    check(updates.isEmpty() && selectedId == drawing.id)
    run(null)
    check(updates.isEmpty() && selectedId == null)
    println("OK — production selection/edit gesture compiles and handles drag, tap, cancellation and multitouch")
}
