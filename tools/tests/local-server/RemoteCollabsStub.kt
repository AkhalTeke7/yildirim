package com.pricealert.dossier.remote

import android.content.Context
import com.pricealert.dossier.PriceAlertApp
import io.ktor.server.application.Application
import org.json.JSONObject

data class RemoteConfig(
    val port: Int = RemoteStore.DEFAULT_PORT,
    val hostname: String = RemoteHostname.DEFAULT,
    val autoStart: Boolean = false,
)

data class PairedDevice(val id: String, val name: String)
data class PairingCode(val code: String)

class RemoteStore(context: Context) {
    @Volatile var savedPort: Int = DEFAULT_PORT
    @Volatile var savedHostname: String = RemoteHostname.DEFAULT
    @Volatile var savedAutoStart: Boolean = false

    suspend fun configOnce(): RemoteConfig = RemoteConfig(savedPort, savedHostname, savedAutoStart)
    suspend fun setPort(port: Int) { savedPort = port.coerceIn(PORT_RANGE.first, PORT_RANGE.last) }
    suspend fun setHostname(raw: String) { savedHostname = RemoteHostname.normalize(raw) }
    suspend fun setAutoStart(enabled: Boolean) { savedAutoStart = enabled }

    companion object {
        const val DEFAULT_PORT = 8080
        val PORT_RANGE = 1024..65535
        const val MAX_DEVICES = 24
    }
}

class AuthManager(app: PriceAlertApp, store: RemoteStore) {
    suspend fun devices(): List<PairedDevice> = emptyList()
    suspend fun ensurePairingCode(): PairingCode = PairingCode("123456")
}

class WebSocketManager {
    val clientCount: Int = 0
    suspend fun closeAll(reason: String) {}
    suspend fun broadcast(type: String, payload: JSONObject? = null, topic: String? = null) {}
    companion object {
        const val MAX_CLIENTS = 8
    }
}

class RemoteSync(app: PriceAlertApp, sockets: WebSocketManager, store: RemoteStore) {
    fun start() {}
    fun stop() {}
}

enum class HostnameState { STOPPED, REGISTERING, READY, UNAVAILABLE }

data class HostnameAdvertisement(
    val name: String = RemoteHostname.DEFAULT,
    val port: Int = 0,
    val state: HostnameState = HostnameState.STOPPED,
    val error: String? = null,
) {
    val url: String?
        get() = if (state == HostnameState.READY && port > 0) RemoteHostname.url(name, port) else null
}

class HostnameAdvertiser(context: Context, private val onChange: (HostnameAdvertisement) -> Unit) {
    fun update(name: String, port: Int, address: String) {}
    fun stop() {}
}

object LocalNetwork {
    data class Address(
        val host: String,
        val interfaceName: String,
        val transport: String,
        val ipv6: Boolean,
    ) {
        fun url(port: Int): String = if (ipv6) "http://[$host]:$port" else "http://$host:$port"
    }

    fun tunnelUp(context: Context): Boolean = false
    fun loopbackUrl(port: Int): String = "http://127.0.0.1:$port"
    fun addresses(context: Context): List<Address> = listOf(Address("192.168.1.42", "wlan0", "Wi-Fi", false))
    fun primary(context: Context): Address? = addresses(context).firstOrNull()
}

object RemoteFeatures {
    fun json(): JSONObject = JSONObject()
}

class ServerDeps(val app: PriceAlertApp, val manager: ServerManager)

fun Application.remoteModule(deps: ServerDeps) {}
