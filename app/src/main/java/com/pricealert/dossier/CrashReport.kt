package com.pricealert.dossier

import android.content.Context
import android.os.Build
import android.util.Log
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.system.exitProcess

/**
 * Last-resort crash capture.
 *
 * The app is a single-activity Compose build, so any uncaught exception during
 * the first composition only shows as a black window that closes instantly — the
 * user has nothing to report and no log to read. This handler writes the full
 * stack trace (plus device/build details) to a small file inside the app's own
 * files directory *before* the process dies, and the next launch renders it on
 * screen with copy / share buttons.
 *
 * It never swallows the crash: the previous handler is always invoked afterwards,
 * so logcat and the system crash dialog keep working exactly as before.
 */
object CrashReport {

    private const val TAG = "Yildirim"
    private const val FILE_NAME = "last_crash.txt"
    private const val HEALTH_FILE = "last_start_ok.txt"
    private const val MAX_BYTES = 60_000

    @Volatile private var installed = false

    /** Installs the handler once, from [PriceAlertApp.onCreate]. */
    fun install(context: Context) {
        if (installed) return
        installed = true
        val app = context.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            runCatching { write(app, thread, error) }
                .onFailure { Log.e(TAG, "could not persist crash report", it) }
            previous?.uncaughtException(thread, error) ?: exitProcess(10)
        }
    }

    /** Persists [error] immediately (used by the composition guard). */
    fun writeNow(context: Context, error: Throwable) {
        runCatching { write(context.applicationContext, Thread.currentThread(), error) }
    }

    private fun write(context: Context, thread: Thread, error: Throwable) {
        val trace = StringWriter().also { writer ->
            PrintWriter(writer).use { error.printStackTrace(it) }
        }.toString()
        val report = buildString {
            appendLine("YILDIRIM CRASH REPORT")
            appendLine("=====================")
            appendLine("time      : ${timestamp()}")
            appendLine("app       : ${BuildConfig.APPLICATION_ID} ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
            appendLine("device    : ${Build.MANUFACTURER} ${Build.MODEL}")
            appendLine("android   : ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
            appendLine("thread    : ${thread.name}")
            appendLine()
            appendLine(trace)
        }
        val clipped = if (report.length > MAX_BYTES) report.take(MAX_BYTES) + "\n… truncated" else report
        val file = File(context.filesDir, FILE_NAME)
        file.writeText(clipped)
        Log.e(TAG, clipped)
    }

    /**
     * Marks the moment the app reached its first drawn frame.
     *
     * A saved crash older than this is from a build that has since started fine
     * (typically: the user installed the fix), so it must not block the launch —
     * only a crash that happened *after* the last healthy start is surfaced.
     */
    fun markHealthy(context: Context) {
        runCatching {
            File(context.filesDir, HEALTH_FILE).writeText(System.currentTimeMillis().toString())
        }
    }

    private fun lastHealthyStart(context: Context): Long = runCatching {
        File(context.filesDir, HEALTH_FILE).readText().trim().toLong()
    }.getOrDefault(0L)

    /** The crash captured by the previous run, or null when there is none (or it is stale). */
    fun read(context: Context): String? = runCatching {
        val file = File(context.filesDir, FILE_NAME)
        if (!file.exists()) return@runCatching null
        if (file.lastModified() <= lastHealthyStart(context)) {
            // Already superseded by a successful launch: keep the phone quiet.
            file.delete()
            return@runCatching null
        }
        val text = file.readText().trim()
        if (text.isEmpty()) null else text
    }.getOrNull()

    fun clear(context: Context) {
        runCatching { File(context.filesDir, FILE_NAME).delete() }
    }

    private fun timestamp(): String =
        SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())
}
