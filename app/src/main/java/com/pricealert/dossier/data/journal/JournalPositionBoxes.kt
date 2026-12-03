package com.pricealert.dossier.data.journal

import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.abs

/**
 * One position box exactly as the journal filed it.
 *
 * A chart can carry several position tools, and each one is a trade of its own:
 * its own entry, target, stop and clock. Filing only the first box's levels
 * (which is what `entry` / `stop` / `target` hold) made the journal settle a
 * multi-position entry against one box and lose what happened to the others, so
 * every box is stored here with the result the candles already decided for it.
 *
 * [filled] is false for a box the price never reached — or one drawn without a
 * stop — and such a box cannot be settled by a quote: there is no position to
 * stop or to take profit on.
 *
 * [outcome] is `open`, `stop`, `target` or `expired`; [rMultiple] is the move in
 * units of that box's own risk (`|entry − stop|`), so a stop is always −1R.
 */
data class JournalPositionBox(
    val t1: Long,
    val t2: Long,
    val entry: Double,
    val target: Double,
    val stop: Double,
    val filled: Boolean = true,
    val closed: Boolean = false,
    val outcome: String = OPEN,
    val rMultiple: Double? = null,
    val price: Double? = null,
    val priceTime: Long? = null,
) {
    /**
     * The box's side, read from its own risk: a stop below the entry is a long.
     *
     * The stop is the reliable hint, exactly as it is for a hand-typed row — a
     * target drawn on the wrong side of the entry must not flip the side and turn
     * the stop into a level the price is already past.
     */
    val isLong: Boolean get() = stop < entry

    /** How far the entry may run before the idea is wrong. */
    val risk: Double get() = abs(entry - stop)

    /** A box without a real entry, stop and target has no risk to measure. */
    val hasLevels: Boolean
        get() = entry.isFinite() && entry > 0.0 && stop.isFinite() && stop > 0.0 &&
            target.isFinite() && target > 0.0 && risk > 0.0

    /**
     * A target drawn on the wrong side of the entry is not a plan: a short with
     * its target above the entry would "win" the moment price moved at all. Such
     * a target is ignored and the box settles on its stop alone.
     */
    val targetUsable: Boolean get() = if (isLong) target > entry else target < entry

    /** [level] in units of this box's own risk; null when the risk is unusable. */
    fun rOf(level: Double): Double? =
        if (risk > 0.0 && level.isFinite()) (level - entry) * (if (isLong) 1 else -1) / risk else null

    companion object {
        const val OPEN = "open"
        const val STOP = "stop"
        const val TARGET = "target"
        const val EXPIRED = "expired"
    }
}

/**
 * The R the boxes that already closed earned together, or null while none has.
 *
 * Boxes are summed in R because that is the only unit they share: a box's R is
 * its own move over its own risk, so the sum is the equivalent result of the
 * group only when every box carries the same risk — the same assumption the
 * chart's combined verdict makes.
 */
fun List<JournalPositionBox>.realisedR(): Double? {
    val closed = filter { it.closed && it.rMultiple?.isFinite() == true }
    if (closed.isEmpty()) return null
    val sum = closed.sumOf { it.rMultiple!! }
    return if (abs(sum) < 1e-9) 0.0 else sum
}

/** Every box stored in [raw]; an unreadable column is no boxes, never a guess. */
fun journalPositionBoxes(raw: String?): List<JournalPositionBox> {
    if (raw.isNullOrBlank()) return emptyList()
    val array = runCatching { JSONArray(raw) }.getOrNull() ?: return emptyList()
    return journalPositionBoxes(array)
}

/**
 * Boxes read from a JSON array — the stored column or a request body.
 *
 * A box without a numeric entry is dropped: it is not a position, and keeping it
 * would block the whole entry from ever settling. A box with an entry but no
 * stop is kept, because it is a real position the journal cannot settle.
 */
fun journalPositionBoxes(array: JSONArray): List<JournalPositionBox> =
    (0 until array.length()).mapNotNull { index ->
        val item = array.optJSONObject(index) ?: return@mapNotNull null
        val entry = item.optDouble("entry")
        if (!entry.isFinite()) return@mapNotNull null
        JournalPositionBox(
            t1 = item.optLong("t1"),
            t2 = item.optLong("t2"),
            entry = entry,
            target = item.optDouble("target"),
            stop = item.optDouble("stop"),
            filled = item.optBoolean("filled", true),
            closed = item.optBoolean("closed", false),
            outcome = item.optString("outcome", JournalPositionBox.OPEN),
            rMultiple = item.optDouble("rMultiple").takeIf { it.isFinite() },
            price = item.optDouble("price").takeIf { it.isFinite() },
            priceTime = item.optLong("priceTime", 0L).takeIf { it > 0L },
        )
    }

/** The canonical column text for [boxes]; always a JSON array, `[]` when empty. */
fun encodeJournalPositionBoxes(boxes: List<JournalPositionBox>): String {
    val array = JSONArray()
    boxes.forEach { box ->
        val item = JSONObject()
            .put("t1", box.t1)
            .put("t2", box.t2)
            .putNumber("entry", box.entry)
            .putNumber("target", box.target)
            .putNumber("stop", box.stop)
            .put("filled", box.filled)
            .put("closed", box.closed)
            .put("outcome", box.outcome)
        box.rMultiple?.let { item.putNumber("rMultiple", it) }
        box.price?.let { item.putNumber("price", it) }
        box.priceTime?.let { item.put("priceTime", it) }
        array.put(item)
    }
    return array.toString()
}

/** The same boxes as a JSON array for the API and the backup file. */
fun journalPositionBoxesArray(boxes: List<JournalPositionBox>): JSONArray =
    runCatching { JSONArray(encodeJournalPositionBoxes(boxes)) }.getOrDefault(JSONArray())

/** org.json refuses NaN and infinities, which is exactly how a missing stop reads. */
private fun JSONObject.putNumber(key: String, value: Double): JSONObject =
    if (value.isFinite()) put(key, value) else put(key, JSONObject.NULL)
