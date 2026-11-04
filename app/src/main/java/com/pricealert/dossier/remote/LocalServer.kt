package com.pricealert.dossier.remote

import android.util.Log
import com.pricealert.dossier.PriceAlertApp
import io.ktor.server.cio.CIO
import io.ktor.server.engine.ApplicationEngine
import io.ktor.server.engine.embeddedServer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.BindException
import java.net.InetSocketAddress
import java.net.ServerSocket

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
 *    connections drain, so both are called on [Dispatchers.IO] and never from the
 *    main thread;
 *  - a busy port is detected *before* Ktor is constructed, and the next free port
 *    is tried, so the phone always ends up serving something reachable;
 *  - `stop()` always nulls the engine reference, even when shutdown threw, so a
 *    failed stop cannot leave the manager believing a dead socket is live.
 */
class LocalServer(
    private val app: PriceAlertApp,
    private val manager: ServerManager,
) {

    private val lock = Any()
    private var engine: ApplicationEngine? = null
    private var boundPort: Int = 0

    val running: Boolean get() = synchronized(lock) { engine != null }

    /** Binds [requestedPort] (or the next free one) and returns the port in use. */
    suspend fun start(requestedPort: Int): Result<Int> = withContext(Dispatchers.IO) {
        releaseEngine()
        val candidates = candidatePorts(requestedPort)
        var lastFailure: Throwable? = null
        for (port in candidates) {
            val probeError = probePort(port)
            if (probeError != null) {
                Log.w(TAG, "port $port unavailable: $probeError")
                lastFailure = BindException(probeError)
                continue
            }
            val attempt = runCatching { buildEngine(port).start(wait = false) }
            attempt.fold(
                onSuccess = { started ->
                    synchronized(lock) {
                        engine = started
                        boundPort = port
                    }
                    return@withContext Result.success(port)
                },
                onFailure = { error ->
                    Log.w(TAG, "could not start on port $port", error)
                    lastFailure = error
                    runCatching { synchronized(lock) { engine }?.stop(GRACE_MS, TIMEOUT_MS) }
                    synchronized(lock) {
                        engine = null
                        boundPort = 0
                    }
                },
            )
        }
        Result.failure(lastFailure ?: BindException("No free port in ${candidates.first()}..${candidates.last()}"))
    }

    /**
     * Constructs the Ktor engine for one candidate port.
     *
     * This is a plain function on purpose. `embeddedServer` also exists as a
     * `CoroutineScope` extension that parents the engine's jobs to the calling
     * scope; inside `withContext(Dispatchers.IO)` that overload would win and the
     * server would be cancelled the moment `start()` returned. Called from here,
     * with no scope in scope, the top-level overload is selected and the engine
     * lives until [stop] releases it.
     */
    private fun buildEngine(port: Int): ApplicationEngine = embeddedServer(
        CIO,
        port = port,
        host = BIND_HOST,
        configure = {
            // Long-lived dashboard tabs must not be cut off by the engine's 45 s
            // idle default; WebSockets keep themselves alive with plugin pings.
            connectionIdleTimeoutSeconds = 300
        },
    ) {
        remoteModule(ServerDeps(app, manager))
    }

    /** Stops the engine and closes every connection it still holds. */
    suspend fun stop() = withContext(Dispatchers.IO) { releaseEngine() }

    private fun releaseEngine() {
        val current = synchronized(lock) {
            val existing = engine
            engine = null
            boundPort = 0
            existing
        } ?: return
        runCatching { current.stop(GRACE_MS, TIMEOUT_MS) }
            .onFailure { Log.w(TAG, "engine shutdown reported an error", it) }
    }

    /** The requested port plus a few neighbours, so a conflict is survivable. */
    private fun candidatePorts(requested: Int): List<Int> {
        val safe = requested.coerceIn(RemoteStore.PORT_RANGE.first, RemoteStore.PORT_RANGE.last)
        return (0..PORT_FALLBACKS)
            .map { safe + it }
            .filter { it <= RemoteStore.PORT_RANGE.last }
    }

    /**
     * Cheap pre-flight: can anything bind this port right now?
     *
     * Returns null when the port looks free, otherwise the reason it does not. The
     * socket is closed immediately; CIO then binds it for real.
     */
    private fun probePort(port: Int): String? = runCatching {
        ServerSocket().use { probe ->
            probe.reuseAddress = false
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
        const val PORT_FALLBACKS = 5
        const val GRACE_MS = 400L
        const val TIMEOUT_MS = 1_500L
    }
}
