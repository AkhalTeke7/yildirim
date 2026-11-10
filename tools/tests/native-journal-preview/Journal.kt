// The two picture sources, scripted. Each writes a real file into a real
// `journal/` folder and `discard` deletes it by the production rule, so "nothing
// is left behind" is checked against the file system rather than against a counter.
package com.pricealert.dossier.journal

import android.content.Context
import com.pricealert.dossier.data.local.Candle
import com.pricealert.dossier.ui.markets.ChartDrawing
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

object JournalFiles {
    val directory: File = File(System.getProperty("java.io.tmpdir"), "journal-preview-test-${ProcessHandle.current().pid()}/journal")
        .apply { deleteRecursively(); mkdirs() }

    fun left(): List<String> = directory.list()?.sorted().orEmpty()

    fun clear() {
        directory.listFiles()?.forEach { it.delete() }
    }

    fun write(name: String, label: String): String =
        File(directory, name).apply { writeText(label) }.absolutePath
}

object JournalChartRenderer {
    /** Renders entered so far. */
    val calls = AtomicInteger()
    /** Renders that returned (or threw). */
    val finished = AtomicInteger()
    /** Render #n blocks on the IO thread until the test opens its gate: a slow render, made deterministic. */
    private val gates = ConcurrentHashMap<Int, CountDownLatch>()
    @Volatile var failure: (() -> Throwable)? = null

    /** Closes the gate of render #[call] and hands it back. */
    fun hold(call: Int): CountDownLatch = CountDownLatch(1).also { gates[call] = it }

    fun releaseAll() {
        gates.values.forEach { it.countDown() }
    }

    fun render(
        context: Context,
        candles: List<Candle>,
        drawings: List<ChartDrawing>,
        symbol: String,
        timeframeLabel: String,
    ): String? {
        val call = calls.incrementAndGet()
        try {
            gates[call]?.let { check(it.await(20, TimeUnit.SECONDS)) { "the test never released render #$call" } }
            failure?.let { throw it() }
            // The production renderer's own rule.
            if (candles.size < 2) return null
            return JournalFiles.write(
                "j_native_$call.png",
                "native#$call $symbol $timeframeLabel bars=${candles.size} close=${candles.last().close} drawings=${drawings.size}",
            )
        } finally {
            finished.incrementAndGet()
        }
    }

    fun discard(path: String) {
        runCatching { File(path).takeIf { it.parentFile?.name == "journal" }?.delete() }
    }

    fun reset() {
        releaseAll()
        calls.set(0); finished.set(0); gates.clear(); failure = null
    }
}

object JournalWebExporter {
    val calls = AtomicInteger()
    /** What the offscreen page does this time. Null result: no server, no pairing, or a timeout. */
    @Volatile var behaviour: suspend () -> String? = { null }

    suspend fun capture(context: Context): String? {
        val call = calls.incrementAndGet()
        return behaviour()?.let { label -> JournalFiles.write("j_web_$call.png", "web#$call $label") }
    }

    fun reset() {
        calls.set(0); behaviour = { null }
    }
}
