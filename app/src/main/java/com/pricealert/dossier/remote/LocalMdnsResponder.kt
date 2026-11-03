package com.pricealert.dossier.remote

import android.util.Log
import java.net.DatagramPacket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.MulticastSocket
import java.net.NetworkInterface
import java.util.concurrent.atomic.AtomicBoolean

/**
 * A small, explicit mDNS A-record responder for the chosen `<name>.local`.
 *
 * JmDNS still owns DNS-SD service registration/probing, but on some Android
 * builds its multicast socket does not answer every client query (OEM Wi-Fi
 * filtering, a system responder already on 5353, or an interface selection
 * mismatch). This responder binds 5353 with SO_REUSEADDR *before* bind, joins
 * the mDNS group on every up/multicast interface, and answers A/ANY queries for
 * the configured name with the phone's current local IPv4 addresses. It is a
 * fallback, not a replacement for the direct-IP URL.
 */
class LocalMdnsResponder {
    private val running = AtomicBoolean(false)
    private var socket: MulticastSocket? = null
    private var worker: Thread? = null
    @Volatile private var hostName: String = ""
    @Volatile private var addresses: List<Inet4Address> = emptyList()

    fun start(name: String, port: Int) {
        stop()
        val host = RemoteHostname.host(name).lowercase(java.util.Locale.ROOT)
        val ipv4 = LocalNetworkAddresses.ipv4()
        if (ipv4.isEmpty()) return
        hostName = host
        addresses = ipv4
        try {
            val created = MulticastSocket(null)
            created.reuseAddress = true
            created.bind(InetSocketAddress(MDNS_PORT))
            created.timeToLive = 255
            val group = InetAddress.getByName(MDNS_GROUP)
            runCatching {
                NetworkInterface.getNetworkInterfaces()?.toList().orEmpty().forEach { iface ->
                    if (iface.isUp && !iface.isLoopback && iface.supportsMulticast()) {
                        runCatching { created.joinGroup(InetSocketAddress(group, MDNS_PORT), iface) }
                    }
                }
            }
            socket = created
            running.set(true)
            val thread = Thread({ receiveLoop(created, group) }, "Yildirim-mDNS-A")
            thread.isDaemon = true
            worker = thread
            thread.start()
            // Unsolicited announcement so caches learn the record without waiting
            // for the first query. The HTTP port is carried by JmDNS's SRV record.
            announce(created, group)
        } catch (error: Exception) {
            Log.w(TAG, "local mDNS A responder could not start", error)
            runCatching { socket?.close() }
            socket = null
            running.set(false)
        }
    }

    fun stop() {
        running.set(false)
        runCatching { socket?.close() }
        socket = null
        worker = null
        addresses = emptyList()
        hostName = ""
    }

    private fun receiveLoop(created: MulticastSocket, group: InetAddress) {
        val buffer = ByteArray(1500)
        while (running.get()) {
            try {
                val packet = DatagramPacket(buffer, buffer.size)
                created.receive(packet)
                val data = packet.data.copyOfRange(packet.offset, packet.offset + packet.length)
                val response = buildResponse(data) ?: continue
                val target = if (packet.port == MDNS_PORT) InetSocketAddress(group, MDNS_PORT)
                else InetSocketAddress(packet.address, packet.port)
                created.send(DatagramPacket(response, response.size, target))
            } catch (error: Exception) {
                if (running.get()) Log.w(TAG, "local mDNS A responder receive failed", error)
            }
        }
    }

    private fun announce(created: MulticastSocket, group: InetAddress) {
        val response = buildAnnouncement() ?: return
        repeat(2) {
            runCatching {
                created.send(DatagramPacket(response, response.size, InetSocketAddress(group, MDNS_PORT)))
            }
        }
    }

    private fun buildAnnouncement(): ByteArray? {
        val host = hostName
        val ips = addresses
        if (host.isBlank() || ips.isEmpty()) return null
        val question = encodeName(host) + byteArrayOf(0, 1, 0, 1)
        val header = ByteArray(12)
        header[2] = 0x84.toByte() // QR + AA
        header[7] = ips.size.toByte()
        val answers = ips.fold(ByteArray(0)) { acc, ip ->
            acc + byteArrayOf(0xC0.toByte(), 0x0C, 0, 1, 0, 1, 0, 0, 0, 120, 0, 4) + ip.address
        }
        return header + question + answers
    }

    private fun buildResponse(query: ByteArray): ByteArray? {
        if (query.size < 12) return null
        val flags = ((query[2].toInt() and 0xFF) shl 8) or (query[3].toInt() and 0xFF)
        if ((flags and 0x8000) != 0) return null // not a query
        val qdcount = ((query[4].toInt() and 0xFF) shl 8) or (query[5].toInt() and 0xFF)
        if (qdcount < 1) return null
        var offset = 12
        val labels = mutableListOf<String>()
        while (offset < query.size) {
            val len = query[offset].toInt() and 0xFF
            offset += 1
            if (len == 0) break
            if (len and 0xC0 != 0) { offset += 1; break }
            if (offset + len > query.size) return null
            labels += String(query, offset, len, Charsets.US_ASCII)
            offset += len
        }
        if (offset + 4 > query.size) return null
        val qtype = ((query[offset].toInt() and 0xFF) shl 8) or (query[offset + 1].toInt() and 0xFF)
        val qclass = ((query[offset + 2].toInt() and 0xFF) shl 8) or (query[offset + 3].toInt() and 0xFF)
        offset += 4
        val name = labels.joinToString(".").lowercase(java.util.Locale.ROOT)
        if (name != hostName) return null
        if (qtype != 1 && qtype != 255) return null
        if ((qclass and 0x7FFF) != 1) return null
        val ips = addresses
        if (ips.isEmpty()) return null
        val header = query.copyOfRange(0, 12)
        header[2] = 0x84.toByte()
        header[3] = 0x00
        header[6] = 0
        header[7] = ips.size.toByte()
        header[8] = 0
        header[9] = 0
        header[10] = 0
        header[11] = 0
        val question = query.copyOfRange(12, offset)
        val answers = ips.fold(ByteArray(0)) { acc, ip ->
            acc + byteArrayOf(0xC0.toByte(), 0x0C, 0, 1, 0, 1, 0, 0, 0, 120, 0, 4) + ip.address
        }
        return header + question + answers
    }

    private fun encodeName(name: String): ByteArray {
        val out = mutableListOf<Byte>()
        name.split('.').forEach { label ->
            out += label.length.toByte()
            label.forEach { out += it.code.toByte() }
        }
        out += 0
        return out.toByteArray()
    }

    private companion object {
        const val TAG = "Yildirim.Remote"
        const val MDNS_GROUP = "224.0.0.251"
        const val MDNS_PORT = 5353
    }
}

/** Local IPv4 addresses without needing a Context inside the responder. */
private object LocalNetworkAddresses {
    fun ipv4(): List<Inet4Address> = runCatching {
        NetworkInterface.getNetworkInterfaces()?.toList().orEmpty()
            .filter { it.isUp && !it.isLoopback }
            .flatMap { it.inetAddresses.toList() }
            .filterIsInstance<Inet4Address>()
            .filter { address ->
                if (address.isLoopbackAddress || address.isAnyLocalAddress || address.isMulticastAddress) return@filter false
                val bytes = address.address
                if (bytes.size != 4) return@filter false
                val first = bytes[0].toInt() and 0xFF
                val second = bytes[1].toInt() and 0xFF
                first == 10 ||
                    (first == 172 && second in 16..31) ||
                    (first == 192 && second == 168) ||
                    (first == 100 && second in 64..127) ||
                    (first == 169 && second == 254)
            }
            .distinctBy { it.hostAddress }
    }.getOrDefault(emptyList())
}
