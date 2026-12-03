package com.pricealert.dossier.journal

import android.content.Context
import android.graphics.Bitmap
import com.pricealert.dossier.data.TRACKED_PAIRS
import com.pricealert.dossier.data.db.TradeEntity
import com.pricealert.dossier.data.journal.DEFAULT_JOURNAL_STRATEGIES
import com.pricealert.dossier.data.journal.JournalRepository
import com.pricealert.dossier.data.journal.encodeJournalPositionBoxes
import com.pricealert.dossier.data.local.Candle
import com.pricealert.dossier.data.sessions.MarketSessions
import com.pricealert.dossier.ui.journal.JournalImageRef
import com.pricealert.dossier.ui.journal.encodeJournalImages
import com.pricealert.dossier.ui.journal.encodeJournalStrategies
import com.pricealert.dossier.ui.markets.ChartDrawing
import com.pricealert.dossier.ui.markets.PositionOutcome
import com.pricealert.dossier.ui.markets.positionBarIntervalMs
import com.pricealert.dossier.ui.markets.positionTrace
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * One extra timeframe the trader asked to have captured automatically — the
 * candles and the label for the picture (`15M`, `1H`, `30M REPLAY`). The
 * candles are prepared by the caller, because the honest source differs: the
 * live one-shot feed on the main chart, the replay's own aggregated bars in a
 * backtest. [JournalCaptureService] renders the picture with the same drawings.
 */
data class JournalTimeframeImage(
    val label: String,
    val candles: List<Candle>,
)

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
    /** Exact pixel crop of the native chart as it looked when Send to journal was tapped. */
    val chartSnapshot: Bitmap? = null,
    /** User-selected theme and candle palette used only if a redraw fallback is necessary. */
    val chartStyle: JournalChartStyle = JournalChartStyle(),
    val note: String = "",
    val strategies: List<String> = emptyList(),
    /** A P&L the trader typed. Blank means "derive it from the plan's R:R". */
    val pnl: String = "",
    /** Bars per candle — 15 for the 15m replay, 1 for live. Powers the `tf:` tag. */
    val timeframeMinutes: Int = 0,
    /**
     * Extra pictures the trader attached on the send sheet (slot 1..). The chart
     * snapshot the service renders stays slot 0. Stored paths are local to this
     * device, exactly like the snapshot's.
     */
    val extraImages: List<JournalImageRef> = emptyList(),
    /**
     * Extra timeframes the trader asked to have captured automatically (slot
     * after the attached photos). The service renders each with
     * [JournalChartRenderer] against the shared drawings — the tools ride along,
     * they are never dropped and the candles never arrive bare.
     */
    val extraTimeframes: List<JournalTimeframeImage> = emptyList(),
    /** The journal folder this entry is filed under — `live`, `backtest` or a custom one. */
    val journal: String = "live",
)

/** The outcome of a send, so the button reports it instead of guessing. */
sealed interface JournalSendResult {
    data class Saved(val tradeId: Long, val session: String, val time: String, val extraTimeframes: Int = 0) : JournalSendResult
    data class Failed(val message: String) : JournalSendResult
}

/**
 * Files the chart on screen as a journal entry.
 *
 * Everything the user would otherwise type is derived here: the direction, entry,
 * target and stop come from the position tool, the session and the clock come from
 * [MarketSessions] and the press instant, and the picture is the native chart's
 * captured on-screen pixels. [JournalChartRenderer] is only a styled fallback for
 * devices where a window snapshot is unavailable. The note is the only free text,
 * and it is optional.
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
        // A position tool first; otherwise the TP/SL levels the chart draws as
        // labelled lines. Filing an empty card because the trader drew lines
        // instead of a position box is what lost the target and the stop.
        val position = tradePlan(capture.drawings)
        // What the chart already decided. A position box carries its own clock
        // (`t1`..`t2`): the candles inside that window say whether the stop or the
        // target came first, and the price at the right edge is the mark when
        // neither did. In historical replay (`backtest` / `REPLAY`) the tape is
        // revealed forward bar-by-bar, so a position or labelled TP/SL setup stays
        // active past any initial 14-bar rectangle width until SL or TP hits.
        val isReplayCapture = capture.journal.equals("backtest", ignoreCase = true) ||
            capture.timeframeLabel.contains("REPLAY", ignoreCase = true)
        val barInterval = intervalMsOf(capture)
        val boxes = capture.drawings.filter { it.isPositionTool() }
        // Several position tools are one journal entry made of several trades:
        // the group keeps what each box already decided, so a stopped box is not
        // filed as nothing while a sibling is still running.
        val group = if (boxes.isNotEmpty()) {
            journalPositionGroup(capture.drawings, capture.candles, barInterval, isReplayCapture)
        } else null
        val verdict = when {
            group != null -> group.trace
            isReplayCapture && position != null && position.entry > 0.0 &&
                position.target > 0.0 && position.stop != null -> {
                val planStart = capture.drawings
                    .filter { it.note.isNotBlank() }
                    .minOfOrNull { minOf(it.t1, it.t2) }
                    ?: capture.candles.firstOrNull()?.time
                planStart?.let { start ->
                    positionTrace(
                        candles = capture.candles,
                        startTime = start,
                        entry = position.entry,
                        target = position.target,
                        stop = position.stop,
                        intervalMs = barInterval,
                    )
                }
            }
            else -> null
        }
        // The note may come from the sheet the trader typed in, or from the drawing
        // itself when the capture carried none. The position tool's own text wins,
        // because that is the note written next to the levels being filed.
        val note = capture.note.trim().ifBlank {
            capture.drawings.firstOrNull { it.isPositionTool() && it.note.isNotBlank() }?.note
                ?: capture.drawings.firstOrNull { it.note.isNotBlank() }?.note
                ?: ""
        }
        // Never silently turn an empty choice into every journal strategy. The
        // phone send sheet requires an explicit selection; older callers get one
        // legacy default rather than an accidental all-strategy assignment.
        val strategies = capture.strategies.filter { it.isNotBlank() }
            .ifEmpty { DEFAULT_JOURNAL_STRATEGIES.take(1) }
        val bareSymbol = capture.symbol.substringAfter(':')
        val precision = TRACKED_PAIRS.firstOrNull {
            it.symbol == capture.symbol ||
                it.symbol.substringAfter(':').equals(bareSymbol, ignoreCase = true) ||
                it.pair.equals(capture.pair, ignoreCase = true)
        }?.fixed ?: 2

        // Use the exact pixels captured from the chart window when available. The
        // renderer is a fallback only; it receives the same user-selected palette
        // and never adds the position's TP / entry / stop price chips.
        val renderFallback: suspend () -> String? = {
            withContext(Dispatchers.IO) {
                JournalChartRenderer.render(
                    context = context,
                    candles = capture.candles,
                    drawings = capture.drawings,
                    symbol = capture.symbol,
                    timeframeLabel = capture.timeframeLabel,
                    style = capture.chartStyle,
                )
            }
        }
        val imagePath = capture.chartSnapshot?.let { snapshot ->
            withContext(Dispatchers.IO) { JournalChartRenderer.saveSnapshot(context, snapshot) }
        } ?: renderFallback()

        // The automatic timeframe pictures: candles prepared by the caller, the
        // same drawings the chart carries — the tools ride along in every one,
        // never dropped and never replaced by bare candles. The labels (`15M`,
        // `1H REPLAY`) are what the gallery shows under the picture.
        val timeframeImages = capture.extraTimeframes.mapNotNull { tf ->
            if (tf.candles.count { it.close.isFinite() && it.close > 0.0 } < 2) return@mapNotNull null
            withContext(Dispatchers.IO) {
                JournalChartRenderer.render(
                    context = context,
                    candles = tf.candles,
                    drawings = capture.drawings,
                    symbol = capture.symbol,
                    timeframeLabel = tf.label,
                    style = capture.chartStyle,
                )
            }?.let { path -> JournalImageRef(src = path, caption = tf.label, slot = -1) }
        }
        // One snapshot + at most five extras, whatever the mix of photos and
        // timeframes. The overflow is dropped from the tail — the timeframe
        // captures — and its files removed, so nothing stranded on disk.
        val combined = buildList {
            imagePath?.let { add(JournalImageRef(src = it, caption = capture.timeframeLabel, slot = 0)) }
            addAll(capture.extraImages)
            addAll(timeframeImages)
        }
        val kept = if (combined.size > 6) {
            combined.drop(6).forEach { ref -> JournalChartRenderer.discard(ref.src) }
            combined.take(6)
        } else combined
        val keptTimeframes = kept.count { ref -> timeframeImages.any { tf -> tf.src == ref.src } }
        val savedImages = kept.mapIndexed { index, ref -> ref.copy(slot = index) }

        // A chart with a position tool is an idea in progress, not a closed trade:
        // the result stays blank and `pnl` carries the reward the tool measured, so
        // the analyze pages do not count an unfinished idea as a win.
        val trade = TradeEntity(
            pair = capture.pair,
            direction = position?.direction ?: "Analysis",
            strategy = strategies.firstOrNull() ?: "",
            entry = position?.entry?.let { format(it, precision) } ?: "",
            // An entry in progress has no exit: the trade has not closed, so
            // `exit` stays blank. The plan's target goes to its own field, where
            // the card can label it TARGET instead of claiming a take-profit
            // filled. Writing it here is what made one entry read as stop, TP and
            // open all at once.
            //
            // A box the chart *has* decided is the exception: the level that ended
            // it (or the mark it closed on) is a real fill, and filing it is what
            // stops a stopped trade from arriving as OPEN.
            exit = verdict?.takeIf { it.closed && it.price.isFinite() }?.let { format(it.price, precision) } ?: "",
            target = position?.target?.takeIf { it != 0.0 }?.let { format(it, precision) } ?: "",
            stop = position?.stop?.let { format(it, precision) } ?: "",
            // Only what the trader actually typed. A plan's reward is *not* a P&L:
            // the number used to be derived from the R:R and written here as a
            // positive percent ("2.00%"), which is indistinguishable from a +2%
            // result. Anything that fell back to the P&L sign then read every
            // position on the chart as a win. The reward already has a home — the
            // target column and the risk column both describe it.
            pnl = capture.pnl.trim().ifBlank {
                // Only a decided box earns a P&L, and at the journal's 1R = 1%
                // convention an R-multiple of 2.00R is +2.00% (never 2 * 100 = +200%).
                verdict?.takeIf { it.closed }?.rMultiple?.let { r -> String.format(Locale.US, "%+.2f%%", r) }.orEmpty()
            },
            // No levels at all is analysis; any plan (a position tool *or* labelled
            // TP/SL lines) is an entry in progress. Never a breakeven close — that
            // is only ever the trader's own choice.
            result = when {
                position == null -> "ANALYSIS"
                verdict?.closed != true -> "OPEN"
                verdict.outcome == PositionOutcome.STOP -> "LOSS"
                verdict.outcome == PositionOutcome.TARGET -> "WIN"
                (verdict.rMultiple ?: 0.0) < 0.0 -> "LOSS"
                (verdict.rMultiple ?: 0.0) > 0.0 -> "WIN"
                else -> "BE"
            },
            note = noteText(note, session, time),
            imagePath = imagePath,
            createdAt = moment.toEpochMilli(),
            timeframe = capture.timeframeLabel,
            risk = position?.riskReward?.let { String.format(Locale.US, "1:%.2f", it) } ?: "",
            journalDate = moment.atZone(zone).format(dateFormat),
            strategiesJson = encodeJournalStrategies(strategies),
            tags = tagsFor(position?.direction, session, capture.timeframeMinutes),
            imagesJson = encodeJournalImages(savedImages),
            journal = capture.journal,
            // Only a chart with several boxes needs the list: a single box's levels
            // are already the row's own entry / stop / target. With it the entry is
            // settled from every box, and the boxes that already closed keep their
            // result while the rest are still running.
            positionBoxesJson = group?.takeIf { it.combined }?.let { encodeJournalPositionBoxes(it.boxes) } ?: "[]",
        )

        return try {
            val saved = repository.saveTrade(trade)
            JournalSendResult.Saved(saved.id, session, time, keptTimeframes)
        } catch (error: Exception) {
            (listOfNotNull(imagePath) + savedImages.map { it.src })
                .distinct()
                .forEach(JournalChartRenderer::discard)
            JournalSendResult.Failed(error.message ?: "Could not save the entry")
        }
    }

    /**
     * Length of one bar in the capture's timeframe, in ms.
     *
     * `timeframeMinutes` is the bar length the capture already records (it powers
     * the `tf:` tag), but it cannot describe a sub-minute chart — the seconds
     * chips resolve to `1` — so the label the chart itself parses is read first.
     * See `positionBarIntervalMs`: with a one-minute bar a 5S box read its last
     * 55 seconds as the candle straddling the right edge, so a target reached
     * there was filed as an expiry at the wrong price.
     */
    private fun intervalMsOf(capture: JournalCapture): Long =
        positionBarIntervalMs(capture.timeframeLabel, capture.timeframeMinutes, capture.candles)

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

    private fun format(value: Double, precision: Int): String =
        String.format(Locale.US, "%.${precision.coerceIn(0, 8)}f", value)
}
