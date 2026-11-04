package com.pricealert.dossier.data.indicators

import com.pricealert.dossier.data.db.ChartIndicatorEntity

/** Legacy timeframe snapshots are retained; matching copies across timeframes are
 * represented once, while deliberate duplicates within one timeframe survive. */
internal fun scopeCopiesNeeded(
    legacy: List<ChartIndicatorEntity>,
    shared: List<ChartIndicatorEntity>,
    preferredInterval: String,
): List<ChartIndicatorEntity> {
    data class Identity(
        val scriptId: String?, val title: String, val code: String,
        val settings: String, val visible: Boolean, val overlay: Boolean,
    )
    fun identity(item: ChartIndicatorEntity) = Identity(
        item.scriptId, item.title, item.code, item.settingsJson, item.visible, item.overlay,
    )
    val existing = shared.groupingBy(::identity).eachCount().toMutableMap()
    val required = mutableMapOf<Identity, Int>()
    val copies = mutableListOf<ChartIndicatorEntity>()
    val intervals = legacy.groupBy { it.interval }.entries.sortedWith(
        compareBy<Map.Entry<String, List<ChartIndicatorEntity>>> { it.key != preferredInterval }.thenBy { it.key },
    )
    for ((_, items) in intervals) {
        val counts = mutableMapOf<Identity, Int>()
        for (item in items.sortedWith(compareBy<ChartIndicatorEntity> { it.sortOrder }.thenBy { it.createdAt })) {
            val key = identity(item)
            val count = (counts[key] ?: 0) + 1
            counts[key] = count
            required[key] = maxOf(required[key] ?: 0, count)
            if ((existing[key] ?: 0) < required.getValue(key)) {
                copies += item
                existing[key] = (existing[key] ?: 0) + 1
            }
        }
    }
    return copies
}
