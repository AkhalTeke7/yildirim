package io.ktor.server.cio

import io.ktor.server.application.Application
import io.ktor.server.engine.ApplicationEngine
import io.ktor.server.engine.ApplicationEngineFactory
import kotlinx.coroutines.*
import java.net.InetSocketAddress
import java.net.StandardSocketOptions
import java.nio.channels.AsynchronousCloseException
import java.nio.channels.ClosedChannelException
import java.nio.channels.ServerSocketChannel
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger
import kotlin.coroutines.CoroutineContext

/**
 * Faithful reproduction of Ktor 2.3.12's `CIOApplicationEngine` + `HttpServer.httpServer`:
 *  1. Launches `serverJob` via `CoroutineScope(parentCoroutineContext + Dispatchers.IO).launch(start = CoroutineStart.LAZY)`
 *     (producing the exact `LazyStandaloneCoroutine` from the Xiaomi M2006C3LG crash trace).
 *  2. Launches child `acceptJob` that binds a real `ServerSocketChannel` (setting `SO_REUSEADDR`
 *     only when `configuration.reuseAddress` is true, matching Ktor's `JavaSocketOptions.kt`).
 *  3. On bind failure, completes `startupJob` exceptionally *and* rethrows `cause` from the
 *     `LazyStandaloneCoroutine`, reproducing Ktor 2.3.12 lines 219-224 verbatim.
 */
object CIO : ApplicationEngineFactory<CIOApplicationEngine, CIOApplicationEngine.Configuration> {
    /** Optional hook to simulate a TOCTOU conflict after `LocalServer.probePort` succeeds. */
    @Volatile
    var beforeBindHook: ((Int) -> Unit)? = null

    val startAttempts = AtomicInteger(0)
    val activeEngines = AtomicInteger(0)

    override fun create(
        parentCoroutineContext: CoroutineContext,
        host: String,
        port: Int,
        watchPaths: List<String>,
        configure: CIOApplicationEngine.Configuration.() -> Unit,
        module: Application.() -> Unit,
    ): CIOApplicationEngine = CIOApplicationEngine(parentCoroutineContext, host, port, configure, module)
}

class CIOApplicationEngine(
    parentCoroutineContext: CoroutineContext,
    private val host: String,
    private val port: Int,
    configure: Configuration.() -> Unit,
    private val module: Application.() -> Unit,
) : ApplicationEngine {

    class Configuration : ApplicationEngine.Configuration() {
        var connectionIdleTimeoutSeconds: Int = 45
        var reuseAddress: Boolean = false
    }

    private val configuration = Configuration().apply(configure)
    private val startupJob = CompletableDeferred<Unit>()
    private val stopRequest: CompletableJob = Job()
    private val acceptedClients = CopyOnWriteArrayList<java.nio.channels.SocketChannel>()

    private val serverJob: Job = CoroutineScope(parentCoroutineContext + Dispatchers.IO)
        .launch(start = CoroutineStart.LAZY) {
            val socket = CompletableDeferred<ServerSocketChannel>()
            val serverLatch: CompletableJob = Job()
            val rootServerJob = launch(CoroutineName("server-root-$port"), start = CoroutineStart.UNDISPATCHED) {
                serverLatch.join()
            }
            var acceptJob: Job? = null
            try {
                withContext(Dispatchers.IO) {
                    Application().module()
                }
                acceptJob = launch(rootServerJob + CoroutineName("accept-$port")) {
                    CIO.startAttempts.incrementAndGet()
                    CIO.beforeBindHook?.invoke(port)
                    val channel = ServerSocketChannel.open()
                    var counted = false
                    try {
                        if (configuration.reuseAddress) {
                            channel.setOption(StandardSocketOptions.SO_REUSEADDR, true)
                        }
                        channel.bind(InetSocketAddress(host, port), 50)
                        CIO.activeEngines.incrementAndGet()
                        counted = true
                        socket.complete(channel)
                        while (isActive) {
                            val client = try {
                                runInterruptible(Dispatchers.IO) { channel.accept() }
                            } catch (_: java.io.IOException) {
                                break
                            }
                            acceptedClients += client
                        }
                    } finally {
                        acceptedClients.forEach { runCatching { it.close() } }
                        acceptedClients.clear()
                        runCatching { channel.close() }
                        if (counted) CIO.activeEngines.decrementAndGet()
                    }
                }
                acceptJob.invokeOnCompletion { cause ->
                    cause?.let { socket.completeExceptionally(it) }
                    serverLatch.complete()
                }
                socket.await()
            } catch (cause: Throwable) {
                rootServerJob.cancel()
                stopRequest.completeExceptionally(cause)
                startupJob.completeExceptionally(cause)
                throw cause
            }

            startupJob.complete(Unit)
            stopRequest.join()
            acceptJob?.cancel()
            rootServerJob.cancel()
        }

    override fun start(wait: Boolean): ApplicationEngine {
        serverJob.start()
        runBlocking {
            startupJob.await()
            if (wait) serverJob.join()
        }
        return this
    }

    override fun stop(gracePeriodMillis: Long, timeoutMillis: Long) {
        stopRequest.complete()
        runBlocking {
            val done = withTimeoutOrNull(gracePeriodMillis) {
                serverJob.join()
                true
            }
            if (done == null) {
                serverJob.cancel()
                withTimeoutOrNull(timeoutMillis - gracePeriodMillis) {
                    serverJob.join()
                }
            }
        }
    }
}
