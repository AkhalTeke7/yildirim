package com.pricealert.dossier.ui.markets

/** Per-symbol history, guarded against stale snapshots from remote/device edits. */
internal class DrawingHistory(private val limit: Int = 100) {
    private val undo = ArrayDeque<List<ChartDrawing>>()
    private val redo = ArrayDeque<List<ChartDrawing>>()
    private var expected: List<ChartDrawing>? = null

    private fun reconcile(current: List<ChartDrawing>) {
        if (expected != null && expected != current) { undo.clear(); redo.clear() }
    }

    fun change(current: List<ChartDrawing>, transform: (List<ChartDrawing>) -> List<ChartDrawing>): List<ChartDrawing> {
        reconcile(current)
        val before = current.toList()
        val after = transform(before).toList()
        if (after != before) {
            undo.addLast(before)
            while (undo.size > limit) undo.removeFirst()
            redo.clear()
        }
        expected = after
        return after
    }

    fun undo(current: List<ChartDrawing>): List<ChartDrawing> {
        reconcile(current)
        val previous = undo.removeLastOrNull() ?: return current.also { expected = it.toList() }
        redo.addLast(current.toList())
        expected = previous
        return previous
    }

    fun redo(current: List<ChartDrawing>): List<ChartDrawing> {
        reconcile(current)
        val next = redo.removeLastOrNull() ?: return current.also { expected = it.toList() }
        undo.addLast(current.toList())
        expected = next
        return next
    }
}
