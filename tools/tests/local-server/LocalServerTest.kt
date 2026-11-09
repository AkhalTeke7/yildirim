package com.pricealert.dossier.remote

import com.pricealert.dossier.PriceAlertApp
import io.ktor.server.cio.CIO
import io.ktor.server.engine.embeddedServer
import kotlinx.coroutines.*
import java.net.BindException
import java.net.InetSocketAddress
import java.net.Socket
import java.net.StandardSocketOptions
import java.nio.channels.ServerSocketChannel
import java.util.concurrent.CopyOnWriteArrayList

private fun occupyPort(port: Int = 0): ServerSocketChannel {
    val ch = ServerSocketChannel.open()
    ch.setOption(StandardSocketOptions.SO_REUSEADDR, true)
    ch.bind(InetSocketAddress("0.0.0.0", port), 8)
    return ch
}

private fun freeBasePort(span: Int = 24): Int {
    // Pick a high ephemeral port block that is currently free.
    for (base in listOf(39120, 41200, 43500, 45800)) {
        val opened = mutableListOf<ServerSocketChannel>()
        val allFree = runCatching {
            for (offset in 0 until span) {
                opened += occupyPort(base + offset)
            }
            true
        }.getOrDefault(false)
        opened.forEach { runCatching { it.close() } }
        if (allFree) return base
    }
    error("Could not find a contiguous block of $span free ports for testing")
}

private fun buildBareEngine(port: Int) = embeddedServer(CIO, port = port, host = "0.0.0.0") {}

fun main() = runBlocking {
    val uncaught = CopyOnWriteArrayList<Throwable>()
    val previousHandler = Thread.getDefaultUncaughtExceptionHandler()
    Thread.setDefaultUncaughtExceptionHandler { _, error ->
        uncaught += error
    }

    try {
        val base = freeBasePort(24)

        // 1. Control check: top-level embeddedServer(CIO, ...) WITHOUT a CoroutineExceptionHandler
        //    DOES forward BindException to Thread.defaultUncaughtExceptionHandler even inside runCatching!
        occupyPort(base).use {
            val caught = runCatching {
                buildBareEngine(base).start(wait = false)
            }
            val chain = generateSequence(caught.exceptionOrNull()) { it.cause }.toList()
            check(caught.isFailure && chain.any { it is BindException }) {
                "Expected BindException in CIO.start failure chain, got $caught ($chain)"
            }
            delay(80)
            check(uncaught.any { err -> generateSequence(err) { it.cause }.any { it is BindException } }) {
                "Control failed: bare embeddedServer should have delivered BindException to uncaught handler"
            }
            uncaught.clear()
        }

        val app = PriceAlertApp()
        val manager = app.server

        // 2. Busy port pre-flight fallback: ports base and base+1 are occupied -> binds base+2 cleanly,
        //    with ZERO uncaught coroutine exceptions!
        occupyPort(base).use {
            occupyPort(base + 1).use {
                val outcome = manager.startEngine(base)
                check(outcome is StartOutcome.Started && outcome.port == base + 2) {
                    "Expected fallback to ${base + 2}, got $outcome"
                }
                check(manager.status.value.state == ServerState.RUNNING)
                check(manager.status.value.boundPort == base + 2)
                check(manager.status.value.error?.contains("${base + 2}") == true)
                delay(80)
                check(uncaught.isEmpty()) { "Unexpected uncaught exceptions on conflict fallback: $uncaught" }
                manager.stopEngine("test 2 cleanup")
                check(manager.status.value.state == ServerState.STOPPED)
                check(CIO.activeEngines.get() == 0) { "Engine leaked: active=${CIO.activeEngines.get()}" }
            }
        }

        // 3. TOCTOU race: probePort(base) succeeds, then another process binds `base` right before
        //    CIO's acceptJob calls channel.bind() -> CIO throws BindException inside LazyStandaloneCoroutine!
        //    LocalServer must absorb LazyStandaloneCoroutine's rethrow (ZERO uncaught exceptions)
        //    and seamlessly fall back to base + 1!
        var racedSocket: ServerSocketChannel? = null
        CIO.beforeBindHook = { candidatePort ->
            if (candidatePort == base && racedSocket == null) {
                racedSocket = occupyPort(base)
            }
        }
        try {
            val outcome = manager.startEngine(base)
            check(outcome is StartOutcome.Started && outcome.port == base + 1) {
                "Expected TOCTOU fallback to ${base + 1}, got $outcome"
            }
            delay(100)
            check(uncaught.isEmpty()) {
                "CRASH REGRESSION: TOCTOU BindException escaped to uncaught handler: $uncaught"
            }
            manager.stopEngine("test 3 cleanup")
            check(CIO.activeEngines.get() == 0)
        } finally {
            CIO.beforeBindHook = null
            runCatching { racedSocket?.close() }
        }

        // 4. TIME_WAIT port reclamation: connect a real TCP client, close the server while client was
        //    connected (putting the server's port into TIME_WAIT), then restart on the SAME port ->
        //    must bind the exact same port (`base`), not bump to `base + 1`!
        val firstStart = manager.startEngine(base)
        check(firstStart is StartOutcome.Started && firstStart.port == base) {
            "Expected clean start on $base, got $firstStart"
        }
        val client = Socket("127.0.0.1", base)
        delay(40)
        // Server closes first -> server side enters TIME_WAIT on `base`!
        manager.stopEngine("creating TIME_WAIT")
        runCatching { client.close() }
        val reclaimed = manager.startEngine(base)
        check(reclaimed is StartOutcome.Started && reclaimed.port == base) {
            "Expected SO_REUSEADDR to reclaim TIME_WAIT port $base, got $reclaimed"
        }
        manager.stopEngine("test 4 cleanup")

        // 5. Concurrent startEngine storm (simulating START_STICKY null-intent + resumeIfEnabled + UI taps):
        //    8 concurrent callers must serialize on engineMutex, bind ONE listener, and never throw BindException!
        manager.store.setPort(base)
        CIO.startAttempts.set(0)
        val outcomes = (0 until 8).map { index ->
            async(Dispatchers.IO) {
                manager.startEngine(if (index % 2 == 0) null else base)
            }
        }.awaitAll()
        check(outcomes.all { it is StartOutcome.Started && it.port == base }) {
            "All concurrent startEngine calls should succeed on $base, got $outcomes"
        }
        check(CIO.startAttempts.get() == 1) {
            "Expected exactly 1 CIO bind attempt across 8 concurrent startEngine calls, got ${CIO.startAttempts.get()}"
        }
        check(CIO.activeEngines.get() == 1) {
            "Expected 1 active engine, got ${CIO.activeEngines.get()}"
        }
        check(uncaught.isEmpty()) { "Unexpected uncaught exceptions during concurrent starts: $uncaught" }

        // 6. Atomic restartEngine onto a new port while running:
        val restarted = manager.restartEngine(base + 3)
        check(restarted is StartOutcome.Started && restarted.port == base + 3) {
            "Expected restart on ${base + 3}, got $restarted"
        }
        check(CIO.activeEngines.get() == 1)
        manager.stopEngine("test 6 cleanup")
        check(CIO.activeEngines.get() == 0)

        // 7. All candidate ports occupied -> returns StartOutcome.Failed cleanly, ZERO uncaught exceptions!
        val blockers = (0..16).map { offset -> occupyPort(base + offset) }
        try {
            val failed = manager.startEngine(base)
            check(failed is StartOutcome.Failed && failed.message.contains("already in use", ignoreCase = true)) {
                "Expected friendly already-in-use failure, got $failed"
            }
            check(manager.status.value.state == ServerState.FAILED)
            delay(80)
            check(uncaught.isEmpty()) { "Unexpected uncaught exceptions when all ports busy: $uncaught" }
        } finally {
            blockers.forEach { runCatching { it.close() } }
        }

        // 8. ServerService redelivery race: START_STICKY null intent + explicit ACTION_START + ACTION_STOP
        manager.store.setPort(base)
        val service = ServerService().also { it.testApplication = app }
        CIO.startAttempts.set(0)
        service.onStartCommand(null, 0, 1)
        service.onStartCommand(ServerService.intent(app, ServerService.ACTION_START).putExtra(ServerService.EXTRA_PORT, base), 0, 2)
        withTimeout(5_000) {
            while (manager.status.value.state != ServerState.RUNNING) delay(20)
        }
        delay(80)
        check(manager.status.value.boundPort == base)
        check(CIO.startAttempts.get() == 1) {
            "ServerService redelivery should only bind once, got ${CIO.startAttempts.get()}"
        }
        service.onStartCommand(ServerService.intent(app, ServerService.ACTION_STOP), 0, 3)
        withTimeout(5_000) {
            while (manager.status.value.state != ServerState.STOPPED) delay(20)
        }
        check(CIO.activeEngines.get() == 0)
        check(uncaught.isEmpty()) { "Unexpected uncaught exceptions in ServerService lifecycle: $uncaught" }

        println("OK — LocalServer, ServerManager & ServerService survive port conflicts, TOCTOU races, TIME_WAIT and concurrent starts without uncaught exceptions")
    } finally {
        Thread.setDefaultUncaughtExceptionHandler(previousHandler)
    }
}
