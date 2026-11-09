#!/usr/bin/env python3
"""Source guards for the embedded Ktor CIO bind/crash fix (no Android SDK required).

Covers the four defects behind `java.net.BindException: Address already in use`
at `HttpServerKt$httpServer$acceptJob$1` (`LazyStandaloneCoroutine` uncaught crash):

  1. Ktor CIO's `serverJob` is a `LazyStandaloneCoroutine` that both completes
     `startupJob` exceptionally and rethrows on bind failure; `LocalServer` must
     parent it on an explicit `SupervisorJob` + `CoroutineExceptionHandler` via
     `CoroutineScope.embeddedServer`, never bare top-level `embeddedServer`
     (`GlobalScope` + `EmptyCoroutineContext`).
  2. Ktor CIO's `startupJob.await()` surfaces an `acceptJob` `BindException` as a
     `JobCancellationException` (a `CancellationException` subclass) even while the
     caller scope is still active; `LocalServer` must check `!isActive` before
     treating `CancellationException` as caller cancellation, so TOCTOU conflicts
     still advance to the next candidate port.
  3. `probePort` and CIO must both use NIO `ServerSocketChannel` + `SO_REUSEADDR`
     so `TIME_WAIT` sockets from a previous session are reclaimed while active
     `LISTEN` conflicts are caught cleanly.
  4. `LocalServer`, `ServerManager` and `ServerService` must serialize start/stop/
     restart under mutexes and install `CoroutineExceptionHandler`s on their scopes
     so `START_STICKY` + `resumeIfEnabled` redeliveries never race two engines onto
     the same port.
"""
from __future__ import annotations

import re
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
read = lambda rel: (ROOT / rel).read_text(encoding="utf-8")

local_server = read("app/src/main/java/com/pricealert/dossier/remote/LocalServer.kt")
server_manager = read("app/src/main/java/com/pricealert/dossier/remote/ServerManager.kt")
server_service = read("app/src/main/java/com/pricealert/dossier/remote/ServerService.kt")

# 1. Explicit SupervisorJob + CoroutineExceptionHandler passed into CoroutineScope.embeddedServer
assert "CoroutineExceptionHandler" in local_server
assert "SupervisorJob()" in local_server
assert "engineScope.embeddedServer(" in local_server
assert not re.search(r"=\s*embeddedServer\s*\(", local_server), (
    "bare top-level embeddedServer uses GlobalScope + EmptyCoroutineContext and crashes the process on BindException"
)
assert "watchPaths = emptyList()" in local_server

# 2. CIO JobCancellationException vs caller cancellation
assert "!isActive && error is CancellationException" in local_server
assert "lifecycleMutex.withLock" in local_server

# 3. Matching NIO ServerSocketChannel + SO_REUSEADDR in probePort and CIO config
assert "reuseAddress = true" in local_server
assert "ServerSocketChannel.open()" in local_server
assert "StandardSocketOptions.SO_REUSEADDR" in local_server

# 4. Serialized lifecycle + scope exception handlers in ServerManager & ServerService
assert "engineMutex.withLock" in server_manager
assert "CoroutineExceptionHandler" in server_manager
assert "CoroutineExceptionHandler" in server_service
assert "startJob?.cancel()" in server_service

print("OK — Ktor CIO bind exception handling, SO_REUSEADDR probing and serialized server lifecycle verified")
