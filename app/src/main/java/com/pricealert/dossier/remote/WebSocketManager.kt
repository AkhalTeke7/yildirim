package com.pricealert.dossier.remote

import android.util.Log
import io.ktor.websocket.CloseReason
import io.ktor.websocket.Frame
import io.ktor.websocket.WebSocketSession
import io.ktor.websocket.close
import io.ktor.websocket.readText
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.CopyOnWriteArrayList

/** One authenticated browser connected over `/ws`. */
class RemoteClient(
    val session: WebSocketSession,
    val deviceId: String,
    val deviceName: String,
    val address: String,
    val connectedAt: Long = System.currentTimeMillis(),
) {
    /** Topics this client asked for; empty means "everything". */
    val topics: MutableSet<String> = java.util.concurrent.ConcurrentHashMap.newKeySet()

    fun wants(topic: String): Boolean = topics.isEmpty() || topic in topics
}

/**
 * Live channel between the app and every connected browser.
 *
 * The browser never polls: [RemoteSync] watches the same Room flows, the settings
 * DataStore and the price/chart feeds the Android screens watch, and pushes a
 * frame here whenever one of them changes. Changes made *in* the browser travel
 * the same way back to the phone, because both sides read and write the same
 * repositories.
 *
 * Sending is serialized with a mutex and every failure drops only the dead
 * session, so one closed tab can never stall a broadcast to the others.
 */
class WebSocketManager {

    private val clients = CopyOnWriteArrayList<RemoteClient>()
    private val sendLock = Mutex()

    val clientCount: Int get() = clients.size

    fun clients(): List<RemoteClient> = clients.toList()

    /** Registers a session; returns null when the client limit is reached. */
    suspend fun register(
        session: WebSocketSession,
        deviceId: String,
        deviceName: String,
        address: String,
    ): RemoteClient? {
        if (clients.size >= MAX_CLIENTS) {
            runCatching {
                session.close(CloseReason(CloseReason.Codes.TRY_AGAIN_LATER, "Client limit reached"))
            }
            return null
        }
        val client = RemoteClient(session, deviceId, deviceName, address)
        clients += client
        Log.i(TAG, "web client connected: '$deviceName' from $address (${clients.size} online)")
        return client
    }

    fun unregister(client: RemoteClient) {
        val removed = clients.remove(client)
        if (removed) Log.i(TAG, "web client disconnected: '${client.deviceName}' (${clients.size} online)")
    }

    fun unregisterSession(session: WebSocketSession) {
        clients.removeAll { it.session === session }
    }

    /** Removes a device's sessions after its access was revoked. */
    suspend fun disconnectDevice(deviceId: String, reason: String) {
        val doomed = clients.filter { it.deviceId == deviceId }
        clients.removeAll(doomed.toSet())
        sendLock.withLock {
            doomed.forEach { client ->
                runCatching { client.session.close(CloseReason(CloseReason.Codes.VIOLATED_POLICY, reason)) }
            }
        }
    }

    /**
     * Sends one event to every client interested in [topic].
     *
     * @param topic coarse channel name ("quotes", "alerts", …); null means always send.
     */
    suspend fun broadcast(type: String, payload: JSONObject? = null, topic: String? = null) {
        val targets = clients.filter { topic == null || it.wants(topic) }
        if (targets.isEmpty()) return
        val frame = envelope(type, payload)
        sendLock.withLock {
            targets.forEach { client ->
                val delivered = runCatching { client.session.send(Frame.Text(frame)) }.isSuccess
                if (!delivered) clients.remove(client)
            }
        }
    }

    suspend fun sendTo(client: RemoteClient, type: String, payload: JSONObject? = null) {
        val frame = envelope(type, payload)
        val delivered = runCatching { sendLock.withLock { client.session.send(Frame.Text(frame)) } }.isSuccess
        if (!delivered) clients.remove(client)
    }

    suspend fun closeAll(reason: String) {
        val current = clients.toList()
        clients.clear()
        sendLock.withLock {
            current.forEach { client ->
                runCatching { client.session.close(CloseReason(CloseReason.Codes.GOING_AWAY, reason)) }
            }
        }
    }

    /**
     * Handles a frame sent by the browser. Only three commands exist: a keep-alive
     * ping, a topic subscription and a request to re-send the client count.
     * Anything else is answered with an error instead of being ignored silently.
     */
    suspend fun handleIncoming(client: RemoteClient, frame: Frame) {
        if (frame !is Frame.Text) return
        val text = runCatching { frame.readText() }.getOrNull() ?: return
        val message = runCatching { JSONObject(text) }.getOrNull()
        if (message == null) {
            sendTo(client, "error", JSONObject().put("message", "Expected a JSON object"))
            return
        }
        when (val type = message.optString("type")) {
            "ping" -> sendTo(
                client, "pong",
                JSONObject()
                    .put("serverTime", System.currentTimeMillis())
                    .put("clients", clientCount),
            )

            "subscribe" -> {
                val wanted = message.optJSONArray("topics")
                client.topics.clear()
                if (wanted != null) {
                    for (index in 0 until wanted.length()) {
                        wanted.optString(index).takeIf(String::isNotBlank)?.let(client.topics::add)
                    }
                }
                sendTo(
                    client, "subscribed",
                    JSONObject().put("topics", JSONArray(client.topics.toList())),
                )
            }

            "status" -> sendTo(
                client, "clients",
                JSONObject()
                    .put("count", clientCount)
                    .put("devices", JSONArray(clientSummary())),
            )

            else -> sendTo(client, "error", JSONObject().put("message", "Unknown command: $type"))
        }
    }

    private fun clientSummary(): List<JSONObject> = clients.map { client ->
        JSONObject()
            .put("name", client.deviceName)
            .put("address", client.address)
            .put("connectedAt", client.connectedAt)
    }

    private fun envelope(type: String, payload: JSONObject?): String {
        val event = JSONObject()
            .put("type", type)
            .put("at", System.currentTimeMillis())
        if (payload != null) event.put("data", payload)
        return event.toString()
    }

    companion object {
        private const val TAG = "Yildirim.Remote"

        /** A phone is not a chat server: eight browsers is already generous. */
        const val MAX_CLIENTS = 8
    }
}
