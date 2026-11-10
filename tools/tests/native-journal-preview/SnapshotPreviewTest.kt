package com.pricealert.dossier.ui.journal

import android.content.Context
import android.graphics.BitmapFactory
import android.util.Log
import androidx.compose.runtime.Composition
import com.pricealert.dossier.data.local.Candle
import com.pricealert.dossier.journal.JournalChartRenderer
import com.pricealert.dossier.journal.JournalFiles
import com.pricealert.dossier.journal.JournalWebExporter
import com.pricealert.dossier.ui.markets.ChartDrawing
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import kotlin.system.exitProcess

/**
 * Compiles and runs the real JournalSnapshotPreview.kt — the composable and the
 * pipeline under it — against the stand-ins in this folder.
 *
 * The first scenario is the bug as it was reported: the send sheet's SNAPSHOT box
 * said "Rendering…" for as long as the market was open, because the preview was
 * keyed on the candles and every tick restarted it. The rest pin down what the
 * replacement promises: a tick restarts nothing, the native picture goes up
 * first, a chart that cannot be drawn says so, and no PNG outlives its decode.
 */
private var failures = 0

/** Enough repeats for the early-result path of `withContext` to be taken many times over. */
private const val LATE_PICTURE_ROUNDS = 400

private fun check(label: String, condition: Boolean, detail: String = "") {
    if (!condition) {
        failures++
        println("  FAIL $label $detail".trimEnd())
    }
}

private fun <T> eq(label: String, got: T, want: T) {
    if (got != want) {
        failures++
        println("  FAIL $label: got <$got> want <$want>")
    }
}

private fun bars(count: Int, close: Double = 4142.0): List<Candle> = (0 until count).map { index ->
    Candle(index * 60_000L, 4140.0, 4145.0, 4138.0, if (index == count - 1) close else 4141.0)
}

/** A live tick: a new list, equal to the old one except for where the last bar closed. */
private fun List<Candle>.ticked(): List<Candle> = dropLast(1) + last().let { it.copy(close = it.close + 0.01) }

/** A replay step: the same bars and one more. */
private fun List<Candle>.revealed(): List<Candle> =
    this + last().let { it.copy(time = it.time + 60_000L, close = it.close + 0.5) }

/** The send sheet, as far as its SNAPSHOT box goes: the inputs it is recomposed with and what it shows. */
private class Sheet(scope: CoroutineScope) {
    val composition = Composition(scope)
    val context = Context()
    var symbol = "OANDA:XAUUSD"
    var timeframeLabel = "M15"
    var candles: List<Candle> = bars(40)
    var drawings: List<ChartDrawing> = emptyList()
    var replay = false

    fun recompose(): SnapshotPreview = composition.compose {
        rememberSnapshotPreview(context, symbol, timeframeLabel, candles, drawings, replay)
    }

    /** What the box reads, in the words of the sheet's own `if`. */
    fun box(): String = recompose().let { preview ->
        preview.image?.label ?: if (preview.settled) "not paintable" else "Rendering…"
    }

    fun close() = composition.dispose()
}

/** A scenario that waited in vain has said what it had to say; the rest of it would only repeat it. */
private class Abandoned : RuntimeException()

/** Runs the event loop and the IO threads until [done]. Never getting there is a failure, not a hang. */
private suspend fun until(what: String, done: () -> Boolean) {
    val deadline = System.nanoTime() + 10_000_000_000L
    while (!done()) {
        if (System.nanoTime() > deadline) {
            failures++
            println("  FAIL timed out waiting for $what")
            throw Abandoned()
        }
        delay(2)
    }
}

private suspend fun Sheet.settled(): SnapshotPreview {
    until("the preview to settle") { recompose().settled }
    return recompose()
}

private suspend fun scenario(name: String, effects: CoroutineScope, body: suspend (Sheet) -> Unit) {
    val before = failures
    JournalChartRenderer.reset()
    JournalWebExporter.reset()
    JournalFiles.clear()
    BitmapFactory.failure = null
    Log.warnings.clear()
    val sheet = Sheet(effects)
    try {
        body(sheet)
        sheet.close()
        until("every render to return") { JournalChartRenderer.calls.get() == JournalChartRenderer.finished.get() }
        until("journal/ to be empty again") { JournalFiles.left().isEmpty() }
    } catch (abandoned: Abandoned) {
        sheet.close()
        JournalChartRenderer.releaseAll()
    }
    println("${if (failures == before) "ok  " else "FAIL"}  $name")
}

fun main() {
    runBlocking {
        val supervisor = SupervisorJob(coroutineContext[Job])
        // An exception that escapes a LaunchedEffect is a crash of the whole app.
        val crash = CoroutineExceptionHandler { _, error ->
            failures++
            println("  FAIL an effect threw — the sheet would have crashed: $error")
        }
        val effects = CoroutineScope(coroutineContext + supervisor + crash)

        // ------------------------------------------------------------ the bug

        scenario("a live tick restarts nothing", effects) { sheet ->
            val render = JournalChartRenderer.hold(1)
            val opened = sheet.candles
            eq("the box opens on", sheet.box(), "Rendering…")
            until("the first render to start") { JournalChartRenderer.calls.get() == 1 }

            // The market keeps trading while the picture is being drawn.
            repeat(300) {
                sheet.candles = sheet.candles.ticked()
                sheet.recompose()
                yield()
            }
            check("the ticks really are different candle lists", sheet.candles != opened)
            eq("300 ticks start the effect", sheet.composition.launches, 1)
            eq("300 ticks start renders", JournalChartRenderer.calls.get(), 1)
            eq("still drawing", sheet.box(), "Rendering…")

            render.countDown()
            val preview = sheet.settled()
            eq(
                "the picture is the chart the sheet opened on",
                preview.image?.label,
                "native#1 OANDA:XAUUSD M15 bars=40 close=${opened.last().close} drawings=0",
            )

            // And it stays put once it is up.
            repeat(100) {
                sheet.candles = sheet.candles.ticked()
                sheet.recompose()
                yield()
            }
            eq("ticks after the picture start the effect", sheet.composition.launches, 1)
            eq("ticks after the picture start renders", JournalChartRenderer.calls.get(), 1)
            eq("a live chart asks the web once", JournalWebExporter.calls.get(), 1)
            eq("the picture stays", sheet.recompose(), preview)
        }

        scenario("a replay left playing restarts nothing", effects) { sheet ->
            sheet.replay = true
            sheet.timeframeLabel = "M1 REPLAY"
            val render = JournalChartRenderer.hold(1)
            sheet.recompose()
            until("the first render to start") { JournalChartRenderer.calls.get() == 1 }
            repeat(200) {
                sheet.candles = sheet.candles.revealed()
                sheet.recompose()
                yield()
            }
            eq("200 revealed bars start the effect", sheet.composition.launches, 1)
            eq("200 revealed bars start renders", JournalChartRenderer.calls.get(), 1)
            render.countDown()
            eq("the replay picture", sheet.settled().image?.label, "native#1 OANDA:XAUUSD M1 REPLAY bars=40 close=4142.0 drawings=0")
            eq("a replay never asks the web: it would paint the live feed", JournalWebExporter.calls.get(), 0)
        }

        // ------------------------------------------------- what does restart it

        scenario("a different picture is redrawn, and the old one stays up meanwhile", effects) { sheet ->
            eq("first picture", sheet.settled().image?.label?.substringBefore(' '), "native#1")

            // The same drawings in a new list are the same picture.
            sheet.drawings = sheet.drawings.toList()
            sheet.recompose()
            eq("equal drawings start the effect", sheet.composition.launches, 1)

            val second = JournalChartRenderer.hold(2)
            sheet.drawings = listOf(ChartDrawing("line-1", p1 = 4150.0))
            sheet.recompose()
            eq("a new drawing restarts the effect", sheet.composition.launches, 2)
            until("the second render to start") { JournalChartRenderer.calls.get() == 2 }
            val during = sheet.recompose()
            eq("the old picture stays up while the new one is drawn", during.image?.label?.substringBefore(' '), "native#1")
            eq("…and the pass is not settled", during.settled, false)
            second.countDown()
            eq("the new picture has the drawing", sheet.settled().image?.label?.substringAfterLast(' '), "drawings=1")

            // Picking the Backtest journal turns the sheet into a replay send.
            val webBefore = JournalWebExporter.calls.get()
            sheet.replay = true
            sheet.recompose()
            eq("switching to a replay send restarts the effect", sheet.composition.launches, 3)
            eq("third picture", sheet.settled().image?.label?.substringBefore(' '), "native#3")
            eq("…without asking the web", JournalWebExporter.calls.get(), webBefore)

            sheet.symbol = "OANDA:EURUSD"
            sheet.recompose()
            eq("another symbol restarts the effect", sheet.composition.launches, 4)
            // …and is superseded in the same frame, before it drew anything.
            sheet.timeframeLabel = "H1"
            sheet.recompose()
            eq("another timeframe restarts the effect", sheet.composition.launches, 5)
            eq("last picture", sheet.settled().image?.label, "native#4 OANDA:EURUSD H1 bars=40 close=4142.0 drawings=1")
            eq("a pass superseded before it started rendered nothing", JournalChartRenderer.calls.get(), 4)
        }

        scenario("a superseded render cannot overwrite the newer picture", effects) { sheet ->
            val first = JournalChartRenderer.hold(1)
            sheet.recompose()
            until("the first render to start") { JournalChartRenderer.calls.get() == 1 }
            sheet.drawings = listOf(ChartDrawing("line-1"))
            sheet.recompose()
            eq("second picture", sheet.settled().image?.label?.substringBefore(' '), "native#2")
            // The first render only finishes now, long after it stopped mattering.
            first.countDown()
            until("the late render to return and its file to go") {
                JournalChartRenderer.finished.get() == 2 && JournalFiles.left().isEmpty()
            }
            repeat(20) { yield() }
            eq("the newer picture is still the one shown", sheet.recompose().image?.label?.substringBefore(' '), "native#2")
        }

        // ----------------------------------------------------- nothing to draw

        scenario("a chart that cannot be drawn says so, and draws when the bars arrive", effects) { sheet ->
            sheet.candles = emptyList()
            eq("opens on", sheet.box(), "Rendering…")
            eq("no bars", sheet.settled(), SnapshotPreview(image = null, settled = true))
            eq("the box says", sheet.box(), "not paintable")

            sheet.candles = bars(1)
            sheet.recompose()
            eq("one bar is still nothing to draw: the effect is not restarted", sheet.composition.launches, 1)

            sheet.candles = bars(40)
            sheet.recompose()
            eq("the bars arriving restart the effect", sheet.composition.launches, 2)
            eq("and the chart is drawn", sheet.settled().image?.label?.substringBefore(' '), "native#2")

            // The feed was reset under the open sheet.
            sheet.candles = emptyList()
            sheet.recompose()
            eq("losing the bars restarts the effect", sheet.composition.launches, 3)
            eq("the stale picture is taken down", sheet.settled(), SnapshotPreview(image = null, settled = true))
        }

        // ------------------------------------------------- native first, then web

        scenario("live: the native picture goes up first and the web's replaces it", effects) { sheet ->
            val page = CompletableDeferred<String?>()
            JournalWebExporter.behaviour = { page.await() }
            sheet.recompose()
            until("the native picture") { sheet.recompose().image != null }
            val first = sheet.recompose()
            eq("native first", first.image?.label?.substringBefore(' '), "native#1")
            eq("…while the page is still loading", first.settled, false)
            eq("the web was asked", JournalWebExporter.calls.get(), 1)
            page.complete("the dashboard's own canvas")
            eq("then the web's picture", sheet.settled().image?.label, "web#1 the dashboard's own canvas")
        }

        scenario("live: a web capture with nothing to give leaves the native picture", effects) { sheet ->
            // No server, an unpaired page or the capture's own timeout: all of them are a null.
            JournalWebExporter.behaviour = { null }
            val preview = sheet.settled()
            eq("the native picture stays", preview.image?.label?.substringBefore(' '), "native#1")
            eq("the web was asked", JournalWebExporter.calls.get(), 1)
        }

        // --------------------------------------------------------------- failures

        scenario("a web capture that throws does not take the sheet down", effects) { sheet ->
            JournalWebExporter.behaviour = { throw IllegalStateException("MissingWebViewPackageException") }
            val preview = sheet.settled()
            eq("the native picture stays", preview.image?.label?.substringBefore(' '), "native#1")
            check("the failure is logged", Log.warnings.any { "web" in it }, "log: ${Log.warnings}")
        }

        scenario("a native render that throws still lets the web's picture through", effects) { sheet ->
            JournalChartRenderer.failure = { IllegalStateException("could not encode chart image") }
            JournalWebExporter.behaviour = { "canvas" }
            eq("the web's picture", sheet.settled().image?.label, "web#1 canvas")
            check("the failure is logged", Log.warnings.any { "native" in it }, "log: ${Log.warnings}")
        }

        scenario("a picture that cannot be decoded is no picture, and its file still goes", effects) { sheet ->
            BitmapFactory.failure = { OutOfMemoryError("bitmap") }
            JournalWebExporter.behaviour = { "canvas" }
            eq("nothing to show", sheet.settled(), SnapshotPreview(image = null, settled = true))
            eq("both sources were tried", JournalChartRenderer.calls.get() to JournalWebExporter.calls.get(), 1 to 1)
        }

        // ------------------------------------------------------------- lifecycle

        scenario("closing the sheet mid-render leaves no file behind", effects) { sheet ->
            val render = JournalChartRenderer.hold(1)
            sheet.recompose()
            until("the render to start") { JournalChartRenderer.calls.get() == 1 }
            sheet.close()
            render.countDown()
            // The render cannot be interrupted, so it still writes its PNG — which must not survive it.
            until("the cancelled render's file to be deleted") {
                JournalChartRenderer.finished.get() == 1 && JournalFiles.left().isEmpty()
            }
            eq("a closed sheet does not ask the web", JournalWebExporter.calls.get(), 0)
        }

        scenario("a web picture that lands on a cancelled pass is deleted, and not shown", effects) { first ->
            // The page finished painting in the very moment the sheet moved on: the
            // path comes back to a coroutine that is already cancelled. Whether
            // `withContext` then throws or hands the decoded picture straight back
            // is a race inside the coroutines runtime, so the moment is replayed
            // until both outcomes have had their chance.
            JournalWebExporter.behaviour = {
                currentCoroutineContext()[Job]?.cancel()
                "late canvas"
            }
            var shownLate = 0
            for (round in 0 until LATE_PICTURE_ROUNDS) {
                val sheet = if (round == 0) first else Sheet(effects)
                val asked = JournalWebExporter.calls.get()
                sheet.recompose()
                until("the web capture to be asked") { JournalWebExporter.calls.get() == asked + 1 }
                until("the late picture's file to be deleted") { JournalFiles.left().isEmpty() }
                repeat(5) { yield() }
                if (sheet.recompose().image?.label?.startsWith("native#") != true) shownLate++
                sheet.close()
                if (shownLate > 0) break
            }
            eq("cancelled passes that still put their picture up", shownLate, 0)
            eq("a cancelled pass is not a failure, and is not logged as one", Log.warnings.toList(), emptyList())
        }

        scenario("going back to the previous picture is a redraw like any other", effects) { sheet ->
            val before = listOf(ChartDrawing("line-1"))
            sheet.drawings = before
            eq("first picture", sheet.settled().image?.label?.substringBefore(' '), "native#1")
            // The drawing is moved and, before that picture is ready, moved back.
            val moved = JournalChartRenderer.hold(2)
            sheet.drawings = listOf(ChartDrawing("line-1", p1 = 4150.0))
            sheet.recompose()
            until("the second render to start") { JournalChartRenderer.calls.get() == 2 }
            sheet.drawings = before
            eq("back on the first key, the pass is still running", sheet.recompose().settled, false)
            moved.countDown()
            eq("and ends on a fresh picture", sheet.settled().image?.label?.substringBefore(' '), "native#3")
        }

        // ------------------------------------------------------------------ the key

        run {
            val before = failures
            val live = bars(40)
            val key = snapshotPreviewKey("OANDA:XAUUSD", "M15", live, emptyList(), replay = false)
            eq("a tick keeps the key", snapshotPreviewKey("OANDA:XAUUSD", "M15", live.ticked(), emptyList(), false), key)
            eq("a new bar keeps the key", snapshotPreviewKey("OANDA:XAUUSD", "M15", live.revealed(), emptyList(), false), key)
            check("no bars change it", snapshotPreviewKey("OANDA:XAUUSD", "M15", emptyList(), emptyList(), false) != key)
            check("one bar is not drawable", snapshotPreviewKey("OANDA:XAUUSD", "M15", bars(1), emptyList(), false) != key)
            eq("two bars are", snapshotPreviewKey("OANDA:XAUUSD", "M15", bars(2), emptyList(), false), key)
            check("a drawing changes it", snapshotPreviewKey("OANDA:XAUUSD", "M15", live, listOf(ChartDrawing("a")), false) != key)
            check("a moved drawing changes it",
                snapshotPreviewKey("OANDA:XAUUSD", "M15", live, listOf(ChartDrawing("a", p1 = 1.0)), false) !=
                    snapshotPreviewKey("OANDA:XAUUSD", "M15", live, listOf(ChartDrawing("a", p1 = 2.0)), false))
            check("replay changes it", snapshotPreviewKey("OANDA:XAUUSD", "M15", live, emptyList(), true) != key)
            check("the symbol changes it", snapshotPreviewKey("OANDA:EURUSD", "M15", live, emptyList(), false) != key)
            check("the timeframe changes it", snapshotPreviewKey("OANDA:XAUUSD", "H1", live, emptyList(), false) != key)
            println("${if (failures == before) "ok  " else "FAIL"}  the key holds everything but the ticks")
        }

        supervisor.cancel()
    }
    JournalFiles.directory.parentFile.deleteRecursively()
    if (failures > 0) {
        println("\n$failures check(s) failed")
        exitProcess(1)
    }
    println("\nOK — the journal snapshot preview draws once, native first, and leaves no file behind")
}
