package com.pricealert.dossier.journal

import android.content.Context
import com.pricealert.dossier.data.TRACKED_PAIRS
import com.pricealert.dossier.data.db.TradeEntity
import com.pricealert.dossier.data.journal.JournalRepository
import com.pricealert.dossier.data.local.Candle
import com.pricealert.dossier.data.sessions.MarketSessions
import com.pricealert.dossier.ui.journal.JournalImageRef
import com.pricealert.dossier.ui.journal.encodeJournalImages
import com.pricealert.dossier.ui.journal.encodeJournalStrategies
import com.pricealert.dossier.ui.markets.ChartDrawing
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * What the user is looking at when they press **Send to journal**.
 *
 * [note] is the only thing they type; the session, clock, direction and levels are
 * read off the chart and the calendar in [JournalCaptureService].
 */
data class JournalCapture(
    val symbol: String,
    val pair: String,
    val timeframeLabel: String,
    val candles: List<Candle>,
    val drawings: List<ChartDrawing>,
    val note: String = "",
    val strategies: List<String> = emptyList(),
    /** Bars per candle — 15 for the 15m replay, 1 for live. Powers the `tf:` tag. */
    val timeframeMinutes: Int = 0,
)

/** The outcome of a send, so the button reports it instead of guessing. */
sealed interface JournalSendResult {
    data class Saved(val tradeId: Long, val session: String, val time: String) : JournalSendResult
    data class Failed(val message: String) : JournalSendResult
}

/**
 * Files the chart on screen as a journal entry.
 *
 * Everything the user would otherwise type is derived here: the direction, entry,
 * target and stop come from the position tool, the session and the clock come from
 * [MarketSessions] and the press instant, and the picture comes from
 * [JournalChartRenderer]. The note is the only free text, and it is optional.
 *
 * Lives outside the composable for the same reason [JournalRepository] does: the
 * phone and the Remote Access dashboard must file the same entry from the same
 * rules, and this is the one place those rules are written.
 */
object JournalCaptureService {

    private val clockFormat = DateTimeFormatter.ofPattern("HH:mm", Locale.US)
    private val dateFormat = DateTimeFormatter.ofPattern("yyyy-MM-dd", Locale.US)

    /**
     * Builds, renders and stores the entry.
     *
     * @param moment the instant the user pressed the button — passed in so the
     *        session label and the clock describe the same second, and so the
     *        behaviour can be verified without freezing system time.
     * @param zone the trader's zone: the market floors are read against the
     *        trader's day, exactly as the Sessions screen shows them.
     */
    suspend fun send(
        context: Context,
        repository: JournalRepository,
        capture: JournalCapture,
        moment: Instant = Instant.now(),
        zone: ZoneId = ZoneId.systemDefault(),
    ): JournalSendResult {
        val session = MarketSessions.labelAt(moment, zone)
        val time = moment.atZone(zone).format(clockFormat)
        val position = capture.drawings.firstNotNullOfOrNull { it.positionSummary() }
        val precision = TRACKED_PAIRS.firstOrNull { it.symbol == capture.symbol }?.fixed ?: 2

        // Encoding a 2400x1360 PNG and writing it is tens of milliseconds of real
        // work; it must not run on the frame the button was tapped on.
        val imagePath = withContext(Dispatchers.IO) { JournalChartRenderer.render(
            context = context,
            candles = capture.candles,
            drawings = capture.drawings,
            symbol = capture.symbol,
            timeframeLabel = capture.timeframeLabel,
            session = session,
            note = capture.note,
            directions = listOfNotNull(position?.direction),
        ) }

        // A chart with a position tool is an idea in progress, not a closed trade:
        // the result stays blank and `pnl` carries the reward the tool measured, so
        // the analyze pages do not count an unfinished idea as a win.
        val trade = TradeEntity(
            pair = capture.pair,
            direction = position?.direction ?: "Analysis",
            strategy = capture.strategies.firstOrNull() ?: "",
            entry = position?.entry?.let { format(it, precision) } ?: "",
            exit = position?.target?.let { format(it, precision) } ?: "",
            pnl = position?.let { format(absoluteDistance(it.entry, it.target), precision) } ?: "",
            result = if (position == null) "ANALYSIS" else "OPEN",
            note = noteText(capture.note, session, time),
            imagePath = imagePath,
            createdAt = moment.toEpochMilli(),
            timeframe = capture.timeframeLabel,
            risk = position?.riskReward?.let { String.format(Locale.US, "1:%.2f", it) } ?: "",
            journalDate = moment.atZone(zone).format(dateFormat),
            strategiesJson = encodeJournalStrategies(capture.strategies),
            tags = tagsFor(position?.direction, session, capture.timeframeMinutes),
            imagesJson = encodeJournalImages(
                listOfNotNull(
                    imagePath?.let { JournalImageRef(src = it, caption = capture.timeframeLabel, slot = 0) }
                )
            ),
        )

        return try {
            val saved = repository.saveTrade(trade)
            JournalSendResult.Saved(saved.id, session, time)
        } catch (error: Exception) {
            imagePath?.let(JournalChartRenderer::discard)
            JournalSendResult.Failed(error.message ?: "Could not save the entry")
        }
    }

    /**
     * The note the journal shows: the user's own words, then the session line.
     *
     * The session and the clock are precisely what the user asked not to type, and
     * `TradeEntity` has no column for either, so they are written where the trader
     * actually reads them — the note itself.
     */
    fun noteText(note: String, session: String, time: String): String {
        val head = note.trim()
        val stamp = "$session · $time"
        return if (head.isBlank()) stamp else "$head\n$stamp"
    }

    /**
     * Tags double as the journal's filters. The session goes in as
     * `session:LONDON` so the chips stay groupable, and each overlapping floor
     * gets its own tag (London + New York), which is the overlap the trader saw.
     */
    fun tagsFor(direction: String?, session: String, timeframeMinutes: Int): String {
        val parts = buildList {
            session.split(" + ").filter { it.isNotBlank() }.forEach { floor ->
                add("session:" + floor.trim().uppercase(Locale.US))
            }
            if (direction != null && direction != "Analysis") add(direction.lowercase(Locale.US))
            if (timeframeMinutes > 0) add("tf:${timeframeMinutes}m")
        }
        return parts.distinct().joinToString(", ")
    }

    private fun absoluteDistance(a: Double, b: Double): Double = kotlin.math.abs(b - a)

    private fun format(value: Double, precision: Int): String =
        String.format(Locale.US, "%.${precision.coerceIn(0, 8)}f", value)
}
