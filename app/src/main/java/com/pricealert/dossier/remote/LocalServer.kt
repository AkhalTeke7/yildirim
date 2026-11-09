package com.pricealert.dossier.remote

import android.util.Log
import com.pricealert.dossier.PriceAlertApp
import io.ktor.server.cio.CIO
import io.ktor.server.engine.ApplicationEngine
import io.ktor.server.engine.embeddedServer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableJob
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.isActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.net.BindException
import java.net.InetSocketAddress
import java.net.StandardSocketOptions
import java.nio.channels.ServerSocketChannel

/**
 * The embedded HTTP server: one Ktor CIO engine bound to the local network.
 *
 * Kept separate from [ServerManager] on purpose — this class only knows how to
 * build a Ktor application, bind a port and release it again. State, pairing and
 * the foreground service live outside, so the engine can be restarted (a port
 * change, a Wi-Fi change) without touching anything else.
 *
 * Lifecycle notes that matter on Android:
 *  - `CIO.start()` blocks until the socket is bound and `stop()` blocks while
 *    connections drain, so both are serialized under [lifecycleMutex] on
 *    [Dispatchers.IO] and never run on the main thread;
 *  - Ktor CIO's internal `serverJob` is a `LazyStandaloneCoroutine` that both
 *    completes `startupJob` exceptionally *and* rethrows on bind failure; without
 *    a [CoroutineExceptionHandler] in its parent context, a `BindException`
 *    during fallback probing reaches Android's uncaught handler and kills the
 *    process even when `start()` is wrapped in `runCatching`;
 *  - a busy port is detected *before* Ktor is constructed using the same NIO
 *    [ServerSocketChannel] and `SO_REUSEADDR` option CIO uses, and the next free
 *    port is tried so the phone ends up serving something reachable;
 *  - `stop()` always clears the engine reference and joins its root job, so a
 *    failed or slow stop cannot leave a dead or duplicate listener behind.
 */
class LocalServer(
    private val app: PriceAlertApp,
    private val manager: ServerManager,
) {

    private data class RunningEngine(
        val engine: ApplicationEngine,
        val job: CompletableJob,
        val port: Int,
    )

    private val lock = Any()
    private val lifecycleMutex = Mutex()
    private var active: RunningEngine? = null

    /**
     * Absorbs uncaught exceptions rethrown by CIO's internal `LazyStandaloneCoroutine`
     * (such as a `BindException` in `HttpServer.acceptJob`) after `startupJob` has
     * already delivered the same failure to [start]'s caller.
     */
    private val engineExceptionHandler = CoroutineExceptionHandler { _, error ->
        if (error !is CancellationException) {
            Log.w(TAG, "CIO engine coroutine reported an error: ${error.message}")
        }
    }

    val running: Boolean get() = synchronized(lock) { active != null }

    /** Binds [requestedPort] (or the next free one) and returns the port in use. */
    suspend fun start(requestedPort: Int): Result<Int> = lifecycleMutex.withLock {
        withContext(Dispatchers.IO) {
            releaseEngine()
            val candidates = candidatePorts(requestedPort)
            var lastFailure: Throwable? = null
            for (port in candidates) {
                if (!isActive) throw CancellationException("Server start cancelled")
                val probeError = probePort(port)
                if (probeError != null) {
                    Log.w(TAG, "port $port unavailable: $probeError")
                    lastFailure = BindException(probeError)
                    continue
                }
                val engineJob = SupervisorJob()
                var built: ApplicationEngine? = null
                val attempt = runCatching {
                    val candidate = buildEngine(port, engineJob)
                    built = candidate
                    candidate.start(wait = false)
                }
                attempt.fold(
                    onSuccess = { started ->
                        if (!isActive) {
                            shutdownEngine(RunningEngine(started, engineJob, port))
                            throw CancellationException("Server start cancelled")
                        }
                        synchronized(lock) {
                            active = RunningEngine(started, engineJob, port)
                        }
                        return@withContext Result.success(port)
                    },
                    onFailure = { error ->
                        val failed = built
                        if (failed != null) {
                            shutdownEngine(RunningEngine(failed, engineJob, port))
                        } else {
                            withContext(NonCancellable) {
                                engineJob.cancel()
                                withTimeoutOrNull(SHUTDOWN_JOIN_MS) { engineJob.join() }
                            }
                        }
                        // Only propagate CancellationException when *our* caller was
                        // cancelled. Ktor CIO's `startupJob.await()` throws its own
                        // internal `JobCancellationException` (wrapping `BindException`)
                        // when `acceptJob` fails to bind while our scope is still active.
                        if (!isActive && error is CancellationException) throw error
                        val rootFailure = generateSequence(error) { it.cause }
                            .firstOrNull { it !is CancellationException }
                            ?: error
                        Log.w(TAG, "could not start on port $port", rootFailure)
                        lastFailure = rootFailure
                    },
                )
            }
            Result.failure(
                lastFailure ?: BindException("No free port in ${candidates.first()}..${candidates.last()}"),
            )
        }
    }

    /**
     * Constructs the Ktor engine for one candidate port.
     *
     * Uses the `CoroutineScope.embeddedServer` overload on an explicit scope
     * backed by [job] (a standalone [SupervisorJob], *not* the caller's
     * `withContext` scope) plus [engineExceptionHandler]. That keeps the engine
     * alive after [start] returns while ensuring CIO's internal root coroutine
     * never forwards a bind or socket error to `Thread.defaultUncaughtExceptionHandler`.
     */
    private fun buildEngine(port: Int, job: CompletableJob): ApplicationEngine {
        val engineScope = CoroutineScope(job + Dispatchers.IO + engineExceptionHandler)
        return engineScope.embeddedServer(
            CIO,
            port = port,
            host = BIND_HOST,
            watchPaths = emptyList(),
            configure = {
                // Reclaim our port immediately when closed client sockets from an
                // earlier session are still in TIME_WAIT; Linux still rejects an
                // active LISTEN conflict with EADDRINUSE.
                reuseAddress = true
                // Long-lived dashboard tabs must not be cut off by the engine's 45 s
                // idle default; WebSockets keep themselves alive with plugin pings.
                connectionIdleTimeoutSeconds = 300
            },
        ) {
            remoteModule(ServerDeps(app, manager))
        }
    }

    /** Stops the engine and closes every connection it still holds. */
    suspend fun stop() = withContext(NonCancellable + Dispatchers.IO) {
        lifecycleMutex.withLock {
            releaseEngine()
        }
    }

    private suspend fun releaseEngine() {
        val current = synchronized(lock) {
            val existing = active
            active = null
            existing
        } ?: return
        shutdownEngine(current)
    }

    private suspend fun shutdownEngine(target: RunningEngine) = withContext(NonCancellable) {
        runCatching { target.engine.stop(GRACE_MS, TIMEOUT_MS) }
            .onFailure { Log.w(TAG, "engine shutdown reported an error", it) }
        target.job.cancel()
        withTimeoutOrNull(SHUTDOWN_JOIN_MS) { target.job.join() }
    }

    /** The requested port plus neighbours, so a local conflict is survivable. */
    private fun candidatePorts(requested: Int): List<Int> {
        val safe = requested.coerceIn(RemoteStore.PORT_RANGE.first, RemoteStore.PORT_RANGE.last)
        return (0..PORT_FALLBACKS)
            .map { safe + it }
            .filter { it <= RemoteStore.PORT_RANGE.last }
    }

    /**
     * Cheap pre-flight using the exact NIO [ServerSocketChannel] and
     * `SO_REUSEADDR` option that Ktor CIO binds with.
     *
     * Returns null when the port can be bound and listened on right now,
     * otherwise the reason it cannot.
     */
    private fun probePort(port: Int): String? = runCatching {
        ServerSocketChannel.open().use { probe ->
            probe.setOption(StandardSocketOptions.SO_REUSEADDR, true)
            probe.bind(InetSocketAddress(BIND_HOST, port), 8)
        }
        null
    }.getOrElse { error -> error.message ?: error::class.java.simpleName }

    private companion object {
        const val TAG = "Yildirim.Remote"

        /**
         * All interfaces. The phone has no public interface to speak of, and
         * [AuthManager] additionally refuses any peer that is not on a local
         * network, so this stays a LAN-only server.
         */
        const val BIND_HOST = "0.0.0.0"
        const val PORT_FALLBACKS = 16
        const val GRACE_MS = 400L
        const val TIMEOUT_MS = 1_500L
        const val SHUTDOWN_JOIN_MS = 2_000L
    }
}
