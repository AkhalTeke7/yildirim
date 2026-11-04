package com.pricealert.dossier.pine

/** Geometry-independent helpers used by the native renderer. */
class PineTableLayout(private val table: PineTable) {
    private val merges = table.merges.filter {
        it.startColumn >= 0 && it.startRow >= 0 && it.startColumn <= it.endColumn && it.startRow <= it.endRow &&
            it.endColumn < table.columns && it.endRow < table.rows
    }

    fun anchor(column: Int, row: Int): PineTableMerge? = merges.firstOrNull { it.startColumn == column && it.startRow == row }
    fun covered(column: Int, row: Int): Boolean = merges.any {
        column in it.startColumn..it.endColumn && row in it.startRow..it.endRow &&
            (column != it.startColumn || row != it.startRow)
    }
    fun hideVertical(boundary: Int, row: Int): Boolean = merges.any {
        boundary > it.startColumn && boundary <= it.endColumn && row in it.startRow..it.endRow
    }
    fun hideHorizontal(column: Int, boundary: Int): Boolean = merges.any {
        boundary > it.startRow && boundary <= it.endRow && column in it.startColumn..it.endColumn
    }
}
