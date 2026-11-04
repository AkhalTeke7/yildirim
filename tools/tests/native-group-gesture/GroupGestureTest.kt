package com.pricealert.dossier.ui.markets

data class ChartDrawing(val id: String, val groupId: String = "", val value: Float = 0f, val locked: Boolean = false)
data class Position(val x: Float, val y: Float) {
    operator fun minus(other: Position) = Position(x - other.x, y - other.y)
    fun getDistance() = kotlin.math.sqrt(x * x + y * y)
}
data class Change(val id: Int, val position: Position, val pressed: Boolean, val previousPressed: Boolean) { fun consume() = Unit }
data class Event(val changes: List<Change>)
class Config(val touchSlop: Float = 3f)
class Box
class Frame(val bounds: Int = 1)
var groupEditDraft: List<ChartDrawing>? = null
var selected: String? = null
var toggled: String? = null
var updates: List<ChartDrawing>? = null
var events = ArrayDeque<Event>()
fun toggleSelectionState(id: String) { toggled = id }
fun selectDrawingState(id: String?) { selected = id }
fun updateDrawingGroupState(current: List<ChartDrawing>) { updates = current }
fun pointOf(position: Position, box: Box): Pair<Long, Double>? = 0L to position.y.toDouble()
fun drawingUnitIds(drawings: List<ChartDrawing>, id: String): Set<String> {
    val d = drawings.firstOrNull { it.id == id } ?: return emptySet()
    return if (d.groupId.isEmpty()) setOf(id) else drawings.filter { it.groupId == d.groupId }.map { it.id }.toSet()
}
fun expandDrawingSelection(drawings: List<ChartDrawing>, selected: Set<String>) = selected.flatMap { drawingUnitIds(drawings, it) }.toSet()
fun moveDrawingUnit(items: List<ChartDrawing>, start: Pair<Long, Double>, end: Pair<Long, Double>) =
    if (items.any { it.locked }) items else items.map { it.copy(value = it.value + (end.second - start.second).toFloat()) }
fun resizeDrawingUnit(items: List<ChartDrawing>, bounds: Int?, part: String, end: Pair<Long, Double>) =
    if (items.any { it.locked }) items else items.map { it.copy(value = end.second.toFloat()) }
fun awaitPointerEvent(): Event = events.removeFirst()
inline fun awaitEachGesture(block: () -> Unit) = block()

fun main() {
    val items = listOf(ChartDrawing("a", "g"), ChartDrawing("b", "g"), ChartDrawing("c"))
    fun event(y: Float, pressed: Boolean, previous: Boolean = true, multi: Boolean = false): Event {
        val changes = mutableListOf(Change(1, Position(0f, y), pressed, previous))
        if (multi) changes.add(Change(2, Position(0f, y), true, true))
        return Event(changes)
    }
    fun run(input: List<ChartDrawing>, mode: Boolean, vararg sequence: Event) {
        events = ArrayDeque(sequence.toList()); selected = null; toggled = null; updates = null; groupEditDraft = null
        exerciseGroupGesture(input, mode)
    }
    run(items, true, event(0f, false)); check(toggled == "a" && updates == null)
    run(items, false, event(10f, true), event(10f, false));
    check(selected == "a" && updates == listOf(items[0].copy(value = 10f), items[1].copy(value = 10f)))
    check(groupEditDraft == null)
    run(items.map { if (it.id == "b") it.copy(locked = true) else it }, false, event(10f, true), event(10f, false));
    check(updates == null)
    run(items, false, event(10f, true, multi = true), event(10f, false)); check(updates == null)
    events = ArrayDeque(listOf(event(10f, true), event(10f, false))); updates = null
    exerciseGroupGesture(items, false, true)
    check(updates == listOf(items[0].copy(value = 10f), items[1].copy(value = 10f)))
    run(items, false, event(0f, false, previous = false)); check(updates == null)
    println("OK — native multi-select and group gesture compile, lock, multitouch and cancellation")
}
