package com.pricealert.dossier.remote

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkRequest
import android.os.Build
import android.util.Log
import androidx.core.content.ContextCompat
import com.pricealert.dossier.BuildConfig
import com.pricealert.dossier.PriceAlertApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.atomic.AtomicLong

/** Where the embedded server is in its lifecycle. */
enum class ServerState { STOPPED, STARTING, RUNNING, FAILED }

/**
 * Everything the Remote Access pane, the notification and the browser need to
 * know about the running server.
 */
data class ServerStatus(
    val state: ServerState = ServerState.STOPPED,
    val configuredPort: Int = RemoteStore.DEFAULT_PORT,
    /** Port actually bound — may differ from [configuredPort] after a conflict. */
    val boundPort: Int = 0,
    val address: String? = null,
    val addresses: List<LocalNetwork.Address> = emptyList(),
    val url: String? = null,
    val transport: String = "",
    val startedAt: Long = 0L,
    val error: String? = null,
    val clients: Int = 0,
    val devices: Int = 0,
    val autoStart: Boolean = false,
    val requestsServed: Long = 0L,
) {
    val running: Boolean get() = state == ServerState.RUNNING
    val uptimeMs: Long get() = if (startedAt <= 0L) 0L else System.currentTimeMillis() - startedAt
}

/** What a start attempt produced. */
sealed class StartOutcome {
    data class Started(val port: Int, val url: String?) : StartOutcome()
    data class Failed(val message: String) : StartOutcome()
}

/**
 * Owns the embedded server: configuration, lifecycle, the local address shown to
 * the user and the collaborators the routes need (auth, WebSocket hub, sync).
 *
 * It is created once in [PriceAlertApp.onCreate] and *not* started there — the
 * server only runs while [ServerService] is alive, so the OS decides when it may
 * hold a foreground service, and nothing in `MainActivity` touches it.
 */
class ServerManager(private val app: PriceAlertApp) {

    val store = RemoteStore(app)
    val auth = AuthManager(app, store)
    val sockets = WebSocketManager()
    val sync = RemoteSync(app, sockets, store)

    private val server = LocalServer(app, this)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val requestCount = AtomicLong()

    /** Live while the engine is up: a network change re-reads the address list. */
    private var networkWatcher: ConnectivityManager.NetworkCallback? = null

    private val _status = MutableStateFlow(ServerStatus())
    val status: StateFlow<ServerStatus> = _status.asStateFlow()

    /** Called by the route interceptor for every request that reaches the app. */
    fun noteRequest() {
        requestCount.incrementAndGet()
    }

    val requestsServed: Long get() = requestCount.get()

    // ---------------------------------------------------------------- lifecycle

    /**
     * Binds the HTTP listener. Called from [ServerService] on a worker thread —
     * CIO's `start()` blocks until the socket is bound and must never run on the
     * main thread.
     */
    suspend fun startEngine(portOverride: Int? = null): StartOutcome = withContext(Dispatchers.IO) {
        if (_status.value.state == ServerState.RUNNING) {
            val current = _status.value
            return@withContext StartOutcome.Started(current.boundPort, current.url)
        }
        val config = runCatching { store.configOnce() }.getOrDefault(RemoteConfig())
        val requested = (portOverride ?: config.port).coerceIn(RemoteStore.PORT_RANGE.first, RemoteStore.PORT_RANGE.last)
        _status.update {
            it.copy(
                state = ServerState.STARTING,
                configuredPort = requested,
                error = null,
                autoStart = config.autoStart,
                addresses = LocalNetwork.addresses(app),
            )
        }
        val outcome = server.start(requested)
        outcome.fold(
            onSuccess = { boundPort ->
                val primary = LocalNetwork.primary(app)
                val url = primary?.url(boundPort)
                _status.update {
                    it.copy(
                        state = ServerState.RUNNING,
                        configuredPort = requested,
                        boundPort = boundPort,
                        address = primary?.host,
                        addresses = LocalNetwork.addresses(app),
                        transport = primary?.transport.orEmpty(),
                        url = url,
                        startedAt = System.currentTimeMillis(),
                        error = if (boundPort != requested) {
                            "Port $requested was busy — serving on $boundPort instead"
                        } else null,
                        devices = runCatching { auth.devices().size }.getOrDefault(0),
                    )
                }
                sync.start()
                watchNetwork()
                Log.i(TAG, "remote server listening on ${url ?: "port $boundPort"}")
                StartOutcome.Started(boundPort, url)
            },
            onFailure = { error ->
                val message = describe(error)
                _status.update { it.copy(state = ServerState.FAILED, boundPort = 0, url = null, error = message) }
                Log.e(TAG, "remote server failed to start", error)
                StartOutcome.Failed(message)
            },
        )
    }

    /** Releases the socket, the WebSocket clients and every collector. */
    suspend fun stopEngine(reason: String = "Server stopped") = withContext(Dispatchers.IO) {
        unwatchNetwork()
        sync.stop()
        runCatching { sockets.closeAll(reason) }
        runCatching { server.stop() }
            .onFailure { Log.w(TAG, "server shutdown reported an error", it) }
        _status.update {
            it.copy(
                state = ServerState.STOPPED,
                boundPort = 0,
                address = null,
                url = null,
                startedAt = 0L,
                clients = 0,
                error = null,
            )
        }
        Log.i(TAG, "remote server stopped")
    }

    /** Restarts on a new port (used by the Remote Access pane after a port change). */
    suspend fun restartEngine(port: Int): StartOutcome {
        stopEngine("Restarting on port $port")
        store.setPort(port)
        return startEngine(port)
    }

    // ------------------------------------------------------- foreground service

    /** Asks Android to run the server in a foreground service. */
    fun requestStart(context: Context, port: Int? = null) {
        val intent = ServerService.intent(context, ServerService.ACTION_START)
        port?.let { intent.putExtra(ServerService.EXTRA_PORT, it) }
        runCatching { ContextCompat.startForegroundService(context, intent) }
            .onFailure { Log.e(TAG, "could not start the server service", it) }
    }

    fun requestStop(context: Context) {
        runCatching {
            context.startService(ServerService.intent(context, ServerService.ACTION_STOP))
        }.onFailure {
            // The service was not running; make sure the engine is down anyway.
            shutdown("Stopped from the Remote Access pane")
        }
    }

    /**
     * Tears the engine down from a caller that cannot suspend — the service's
     * `onDestroy`, or a stop request the OS refused to deliver. The work runs on
     * the manager's own scope, so it survives the caller being destroyed.
     */
    fun shutdown(reason: String) {
        scope.launch {
            runCatching { stopEngine(reason) }
                .onFailure { Log.w(TAG, "shutdown failed", it) }
        }
    }

    /** Called when a browser connects or disconnects, so the status stays honest. */
    fun noteClients() {
        _status.update { it.copy(clients = sockets.clientCount, devices = it.devices) }
        publishStatus()
    }

    /** Republishes the current status to every connected browser. */
    fun publishStatus() {
        scope.launch { sockets.broadcast("server.status", statusJson(), topic = "server") }
    }

    /** Brings the server back after a process restart, if the user left it on. */
    fun resumeIfEnabled(context: Context) {
        scope.launch {
            val config = runCatching { store.configOnce() }.getOrNull() ?: return@launch
            _status.update { it.copy(autoStart = config.autoStart, configuredPort = config.port) }
            if (config.autoStart) requestStart(context, config.port)
        }
    }

    fun setAutoStart(enabled: Boolean) {
        scope.launch {
            store.setAutoStart(enabled)
            _status.update { it.copy(autoStart = enabled) }
        }
    }

    // ------------------------------------------------------------------- helpers

    /**
     * Refreshes the address list and republishes the status.
     *
     * Called when the pane opens, when the engine binds, and by [watchNetwork]
     * whenever Android attaches or drops a network — so switching on USB
     * tethering or a hotspot *after* the server started fixes the address by
     * itself. When no reachable address is left the URL is cleared rather than
     * kept: a dead address in the pane is what sends a browser to a timeout.
     */
    fun refreshNetwork() {
        val primary = LocalNetwork.primary(app)
        val all = LocalNetwork.addresses(app)
        _status.update { current ->
            val port = if (current.boundPort > 0) current.boundPort else current.configuredPort
            current.copy(
                addresses = all,
                address = primary?.host,
                transport = primary?.transport.orEmpty(),
                url = if (current.running) primary?.url(port) else null,
                clients = sockets.clientCount,
                devices = current.devices,
                requestsServed = requestsServed,
            )
        }
        publishStatus()
    }

    /**
     * Follows the OS's networks while the engine is up.
     *
     * An empty [NetworkRequest] matches every network, not just the default one:
     * USB tethering and a hotspot are local-only networks that `registerDefault-
     * NetworkCallback` would never report, and those are exactly the links a
     * computer uses to reach this phone.
     */
    private fun watchNetwork() {
        if (networkWatcher != null) return
        val manager = app.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) = refreshNetwork()
            override fun onLost(network: Network) = refreshNetwork()
        }
        runCatching { manager.registerNetworkCallback(NetworkRequest.Builder().build(), callback) }
            .onSuccess { networkWatcher = callback }
            .onFailure { Log.w(TAG, "could not watch network changes", it) }
    }

    private fun unwatchNetwork() {
        val callback = networkWatcher ?: return
        networkWatcher = null
        val manager = app.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return
        runCatching { manager.unregisterNetworkCallback(callback) }
            .onFailure { Log.w(TAG, "could not stop watching network changes", it) }
    }

    /** Status as the browser and the notification see it. */
    fun statusJson(): JSONObject {
        val current = _status.value
        val port = if (current.boundPort > 0) current.boundPort else current.configuredPort
        val addresses = JSONArray()
        current.addresses.forEach { candidate ->
            addresses.put(
                JSONObject()
                    .put("host", candidate.host)
                    .put("interface", candidate.interfaceName)
                    .put("transport", candidate.transport)
                    .put("ipv6", candidate.ipv6)
                    .put("url", candidate.url(port)),
            )
        }
        return JSONObject()
            .put("state", current.state.name)
            .put("running", current.running)
            .put("port", port)
            .put("loopbackUrl", LocalNetwork.loopbackUrl(port))
            .put("configuredPort", current.configuredPort)
            .put("address", current.address ?: JSONObject.NULL)
            .put("url", current.url ?: JSONObject.NULL)
            .put("transport", current.transport)
            .put("startedAt", current.startedAt)
            .put("uptimeMs", current.uptimeMs)
            .put("error", current.error ?: JSONObject.NULL)
            .put("clients", sockets.clientCount)
            .put("devices", current.devices)
            .put("maxDevices", RemoteStore.MAX_DEVICES)
            .put("requestsServed", requestsServed)
            .put("addresses", addresses)
            .put("autoStart", current.autoStart)
            .put("authRequired", true)
    }

    /** Application facts for `GET /api/app/info`. */
    fun appInfoJson(): JSONObject = JSONObject()
        .put("name", app.getString(com.pricealert.dossier.R.string.app_name))
        .put("applicationId", BuildConfig.APPLICATION_ID)
        .put("versionName", BuildConfig.VERSION_NAME)
        .put("versionCode", BuildConfig.VERSION_CODE)
        .put("debugBuild", BuildConfig.DEBUG)
        .put("androidSdk", Build.VERSION.SDK_INT)
        .put("androidRelease", Build.VERSION.RELEASE)
        .put("device", "${Build.MANUFACTURER} ${Build.MODEL}".trim())
        .put("server", serverInfoJson())
        .put("features", RemoteFeatures.json())

    /** What the pairing QR encodes: the dashboard URL plus the code to type in. */
    suspend fun pairingUrl(): String? {
        val port = _status.value.boundPort.takeIf { it > 0 } ?: store.configOnce().port
        val host = _status.value.address ?: LocalNetwork.primary(app)?.host ?: return null
        val code = auth.ensurePairingCode().code
        val base = if (host.contains(':')) "http://[$host]:$port" else "http://$host:$port"
        return "$base/#pair=$code"
    }

    private fun describe(error: Throwable): String {
        val message = error.message ?: error::class.java.simpleName
        val chain = generateSequence(error) { it.cause }.map { it.message ?: it::class.java.simpleName }
        return when {
            chain.any { it.contains("Address already in use", true) || it.contains("EADDRINUSE", true) } ->
                "Port is already in use on this device — pick another port in Remote Access"
            chain.any { it.contains("Permission denied", true) || it.contains("EACCES", true) } ->
                "Android refused to open this port — choose a port above 1024"
            chain.any { it.contains("Cannot assign requested address", true) } ->
                "No usable network address — connect the phone to Wi-Fi and try again"
            else -> message
        }
    }

    private fun serverInfoJson(): JSONObject = JSONObject()
        .put("engine", "Ktor CIO")
        .put("ktor", KTOR_VERSION)
        .put("defaultPort", RemoteStore.DEFAULT_PORT)
        .put("portRange", "${RemoteStore.PORT_RANGE.first}-${RemoteStore.PORT_RANGE.last}")
        .put("localOnly", true)
        .put("maxClients", WebSocketManager.MAX_CLIENTS)

    companion object {
        private const val TAG = "Yildirim.Remote"
        const val KTOR_VERSION = "2.3.12"
    }
}
