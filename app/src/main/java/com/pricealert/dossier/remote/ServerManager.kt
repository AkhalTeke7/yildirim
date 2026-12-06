package com.pricealert.dossier.remote

import android.content.Context
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.Build
import android.util.Log
import androidx.core.content.ContextCompat
import com.pricealert.dossier.BuildConfig
import com.pricealert.dossier.PriceAlertApp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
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
    /** Direct local IPv4 address, used as the primary dashboard URL. */
    val ipUrl: String? = null,
    val hostname: String = RemoteHostname.DEFAULT,
    val hostnameState: HostnameState = HostnameState.STOPPED,
    val hostnameUrl: String? = null,
    val hostnameError: String? = null,
    val addresses: List<LocalNetwork.Address> = emptyList(),
    /** Primary dashboard URL, using IP; the optional hostname is exposed separately. */
    val url: String? = null,
    val transport: String = "",
    val vpnActive: Boolean = false,
    val startedAt: Long = 0L,
    val error: String? = null,
    val clients: Int = 0,
    val devices: Int = 0,
    val autoStart: Boolean = false,
    val requestsServed: Long = 0L,
    /**
     * True when the phone holds an address on a network a peer could share. It lives
     * in the constructor because every write is a `copy`, and `copy` only knows
     * constructor properties.
     *
     * `false` means "reachable by nobody", and is only ever set from the live status:
     * a freshly built [ServerStatus] has not looked at the network yet, and reading
     * "not joinable" from a default would answer 503 to everything.
     */
    val joinable: Boolean = true,
) {
    /** Loopback address for the browser on this very phone. Loopback never enters a VPN tunnel, so unlike the LAN address it works with a VPN switched on. */
    val loopbackUrl: String? get() = if (running) LocalNetwork.loopbackUrl(boundPort.takeIf { it > 0 } ?: configuredPort) else null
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
    private val scopeGuard = CoroutineExceptionHandler { _, error ->
        if (error !is CancellationException) {
            Log.e(TAG, "remote server background job failed", error)
        }
    }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO + scopeGuard)
    private val requestCount = AtomicLong()
    private val engineMutex = Mutex()
    private val configMutex = Mutex()

    /** Live while the engine is up: a network change re-reads the address list. */
    private var networkWatcher: ConnectivityManager.NetworkCallback? = null

    private val _status = MutableStateFlow(ServerStatus())
    val status: StateFlow<ServerStatus> = _status.asStateFlow()

    private val hostnames = HostnameAdvertiser(app, ::onHostnameChanged)

    /** Called by the route interceptor for every request that reaches the app. */
    fun noteRequest() {
        requestCount.incrementAndGet()
    }

    val requestsServed: Long get() = requestCount.get()

    // ---------------------------------------------------------------- lifecycle

    /**
     * Binds the HTTP listener. Called from [ServerService] on a worker thread —
     * CIO's `start()` blocks until the socket is bound and must never run on the
     * main thread. Serialized under [engineMutex] so overlapping service intents
     * (`START_STICKY` + `resumeIfEnabled`, rapid start/stop taps) never race two
     * engines onto the same port.
     */
    suspend fun startEngine(portOverride: Int? = null): StartOutcome = withContext(Dispatchers.IO) {
        engineMutex.withLock {
            startEngineLocked(portOverride)
        }
    }

    private suspend fun startEngineLocked(portOverride: Int?): StartOutcome {
        if (!com.pricealert.dossier.data.admin.FeatureGate.isEnabled("remote_access")) {
            return StartOutcome.Failed(com.pricealert.dossier.data.admin.FeatureGate.message("remote_access"))
        }
        val existing = _status.value
        if (existing.state == ServerState.RUNNING && server.running) {
            val target = portOverride?.coerceIn(RemoteStore.PORT_RANGE.first, RemoteStore.PORT_RANGE.last)
            if (target == null || target == existing.configuredPort || target == existing.boundPort) {
                return StartOutcome.Started(existing.boundPort, existing.url)
            }
            stopEngineLocked("Restarting on port $target")
        }
        val config = runCatching { store.configOnce() }.getOrDefault(RemoteConfig())
        val requested = (portOverride ?: config.port).coerceIn(RemoteStore.PORT_RANGE.first, RemoteStore.PORT_RANGE.last)
        _status.update {
            it.copy(
                state = ServerState.STARTING,
                configuredPort = requested,
                error = null,
                autoStart = config.autoStart,
                hostname = config.hostname,
                hostnameUrl = null,
                hostnameError = null,
                hostnameState = HostnameState.STOPPED,
                addresses = LocalNetwork.addresses(app),
            )
        }
        return try {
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
                            ipUrl = url,
                            addresses = LocalNetwork.addresses(app),
                            transport = primary?.transport.orEmpty(),
                            vpnActive = LocalNetwork.tunnelUp(app),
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
                    // The engine is up, so the phone is reachable until the network
                    // says otherwise. `refreshNetwork` is synchronous but reaches
                    // Android's connectivity services, which can refuse; a refusal
                    // must not be read as "no address".
                    _status.update { it.copy(joinable = true) }
                    refreshNetwork()
                    Log.i(TAG, "remote server listening on ${url ?: "port $boundPort"}")
                    StartOutcome.Started(boundPort, url)
                },
                onFailure = { error ->
                    if (!currentCoroutineContext().isActive && error is CancellationException) throw error
                    val message = describe(error)
                    hostnames.stop()
                    _status.update {
                        it.copy(
                            state = ServerState.FAILED, boundPort = 0, url = null, ipUrl = null,
                            hostnameUrl = null, hostnameError = null, hostnameState = HostnameState.STOPPED,
                            error = message,
                        )
                    }
                    Log.e(TAG, "remote server failed to start", error)
                    StartOutcome.Failed(message)
                },
            )
        } catch (cancelled: CancellationException) {
            if (!currentCoroutineContext().isActive) {
                withContext(NonCancellable) {
                    stopEngineLocked("Start cancelled")
                }
                throw cancelled
            }
            val message = describe(cancelled)
            hostnames.stop()
            _status.update {
                it.copy(
                    state = ServerState.FAILED, boundPort = 0, url = null, ipUrl = null,
                    hostnameUrl = null, hostnameError = null, hostnameState = HostnameState.STOPPED,
                    error = message,
                )
            }
            Log.e(TAG, "remote server failed to start", cancelled)
            StartOutcome.Failed(message)
        }
    }

    /** Releases the socket, the WebSocket clients and every collector. */
    suspend fun stopEngine(reason: String = "Server stopped") = withContext(NonCancellable + Dispatchers.IO) {
        engineMutex.withLock {
            stopEngineLocked(reason)
        }
    }

    private suspend fun stopEngineLocked(reason: String) {
        unwatchNetwork()
        hostnames.stop()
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
                ipUrl = null,
                hostnameUrl = null,
                hostnameError = null,
                hostnameState = HostnameState.STOPPED,
                startedAt = 0L,
                clients = 0,
                error = null,
            )
        }
        Log.i(TAG, "remote server stopped")
    }

    /** Restarts on a new port (used by the Remote Access pane after a port change). */
    suspend fun restartEngine(port: Int): StartOutcome = withContext(Dispatchers.IO) {
        engineMutex.withLock {
            stopEngineLocked("Restarting on port $port")
            store.setPort(port)
            startEngineLocked(port)
        }
    }

    // ------------------------------------------------------- foreground service

    /** Asks Android to run the server in a foreground service. */
    fun requestStart(context: Context, port: Int? = null) {
        val intent = ServerService.intent(context, ServerService.ACTION_START)
        port?.let { intent.putExtra(ServerService.EXTRA_PORT, it) }
        runCatching { ContextCompat.startForegroundService(context, intent) }
            .onFailure { error ->
                Log.e(TAG, "could not start the server service", error)
                _status.update { it.copy(state = ServerState.FAILED, error = "Android could not start Desktop Mode: ${error.message ?: "try opening the app and retrying"}") }
            }
    }

    /** Foreground-service promotion can be denied after Android accepted the request. */
    fun reportServiceStartFailure(message: String) {
        _status.update { it.copy(state = ServerState.FAILED, error = message) }
    }

    fun requestStop(context: Context) {
        runCatching {
            context.startService(ServerService.intent(context, ServerService.ACTION_STOP))
        }.onFailure {
            // The service was not running; make sure the engine is down anyway.
            shutdown("Stopped from the Desktop Mode pane")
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
            runCatching { refreshConfiguration() }.getOrNull() ?: return@launch
            val config = runCatching { store.configOnce() }.getOrNull() ?: return@launch
            if (config.autoStart) requestStart(context, config.port)
        }
    }

    fun setAutoStart(enabled: Boolean) {
        scope.launch {
            store.setAutoStart(enabled)
            _status.update { it.copy(autoStart = enabled) }
            // Start now as well as on future launches. The listener stays bound
            // without a network and watchNetwork updates its address on return.
            if (enabled && !_status.value.running) requestStart(app)
        }
    }

    // ------------------------------------------------------------------- helpers

    /** Reads saved settings without restarting a healthy listener. */
    suspend fun refreshConfiguration() = configMutex.withLock {
        val config = store.configOnce()
        _status.update {
            val changed = it.hostname != config.hostname
            it.copy(
                autoStart = config.autoStart,
                configuredPort = if (it.running) it.configuredPort else config.port,
                hostname = config.hostname,
                hostnameUrl = if (changed) null else it.hostnameUrl,
                hostnameError = if (changed) null else it.hostnameError,
                hostnameState = if (changed) HostnameState.STOPPED else it.hostnameState,
                url = if (changed) it.ipUrl else it.url,
            )
        }
        advertiseCurrentAddress()
    }

    /** Changes only the local name: no socket restart and no paired-device loss. */
    suspend fun setHostname(raw: String): String = configMutex.withLock {
        val name = RemoteHostname.normalize(raw)
        store.setHostname(name)
        _status.update {
            it.copy(
                hostname = name,
                hostnameUrl = null,
                hostnameError = null,
                hostnameState = HostnameState.STOPPED,
                url = it.ipUrl,
            )
        }
        advertiseCurrentAddress()
        publishStatus()
        name
    }

    private fun advertiseCurrentAddress() {
        val current = _status.value
        val ipv4 = current.addresses.firstOrNull { !it.ipv6 }?.host
        if (current.running && current.boundPort > 0 && ipv4 != null) {
            hostnames.update(current.hostname, current.boundPort, ipv4)
        } else {
            hostnames.stop()
        }
    }

    private fun onHostnameChanged(advertisement: HostnameAdvertisement) {
        _status.update { current ->
            // A late callback from an old name/port must not replace the new one.
            if (!current.running || advertisement.port != current.boundPort ||
                advertisement.name != current.hostname
            ) return@update current
            current.copy(
                hostnameState = advertisement.state,
                hostnameUrl = advertisement.url,
                hostnameError = advertisement.error,
                url = current.ipUrl,
            )
        }
        publishStatus()
    }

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
        val all = LocalNetwork.addresses(app)
        val primary = all.firstOrNull()
        val vpnActive = LocalNetwork.tunnelUp(app)
        _status.update { current ->
            val port = if (current.boundPort > 0) current.boundPort else current.configuredPort
            val ipUrl = if (current.running) primary?.url(port) else null
            val reachable = current.running && all.any { !it.ipv6 }
            // Only the address actually advertised matters. A secondary USB/VPN
            // interface appearing must not leave the healthy Wi-Fi name "registering".
            val addressChanged = current.addresses.firstOrNull { !it.ipv6 }?.host !=
                all.firstOrNull { !it.ipv6 }?.host
            val hostnameUrl = current.hostnameUrl.takeIf { reachable && !addressChanged }
            // Whether this phone is on a network someone else could be on. It is
            // separate from `url`, which is cleared when no local link remains.
            val joinable = primary != null
            current.copy(
                addresses = all,
                joinable = joinable,
                address = primary?.host,
                ipUrl = ipUrl,
                transport = primary?.transport.orEmpty(),
                vpnActive = vpnActive,
                hostnameUrl = hostnameUrl,
                hostnameState = when {
                    !reachable -> HostnameState.STOPPED
                    addressChanged -> HostnameState.REGISTERING
                    else -> current.hostnameState
                },
                hostnameError = if (reachable) current.hostnameError else null,
                url = ipUrl,
                clients = sockets.clientCount,
                devices = current.devices,
                requestsServed = requestsServed,
            )
        }
        advertiseCurrentAddress()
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
            override fun onLinkPropertiesChanged(network: Network, linkProperties: LinkProperties) = refreshNetwork()
        }
        // NetworkRequest otherwise excludes VPNs, so toggling one while Wi-Fi
        // stays connected would not refresh the pane.
        val request = NetworkRequest.Builder().removeCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN).build()
        runCatching { manager.registerNetworkCallback(request, callback) }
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
            .put("vpnActive", current.vpnActive)
            // Unreachable means reachable-by-nobody: the listener is up, but this
            // phone has no address on a shared link, so the next request can only
            // arrive from this device.
            .put("reachable", current.running && current.joinable)
            .put("port", port)
            .put("loopbackUrl", LocalNetwork.loopbackUrl(port))
            .put("ipUrl", current.ipUrl ?: JSONObject.NULL)
            .put("hostname", current.hostname)
            .put("localHostname", RemoteHostname.host(current.hostname))
            .put("hostnameState", current.hostnameState.name)
            .put("hostnameUrl", current.hostnameUrl ?: JSONObject.NULL)
            .put("hostnameError", current.hostnameError ?: JSONObject.NULL)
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
        val current = _status.value
        if (!current.running) return null
        // mDNS often fails on Windows, VPNs and guest Wi-Fi even after announcing.
        // Encode the direct LAN IPv4 so a QR does not depend on name resolution.
        val base = current.ipUrl ?: return null
        val code = auth.ensurePairingCode().code
        return "$base/#pair=$code"
    }

    private fun describe(error: Throwable): String {
        val message = error.message ?: error::class.java.simpleName
        val chain = generateSequence(error) { it.cause }.map { it.message ?: it::class.java.simpleName }
        return when {
            chain.any { it.contains("Address already in use", true) || it.contains("EADDRINUSE", true) } ->
                "Port is already in use on this device — pick another port in Desktop Mode"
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
        .put("discovery", "DNS-SD / mDNS (.local)")
        .put("maxClients", WebSocketManager.MAX_CLIENTS)

    companion object {
        private const val TAG = "Yildirim.Remote"
        const val KTOR_VERSION = "2.3.12"
    }
}
