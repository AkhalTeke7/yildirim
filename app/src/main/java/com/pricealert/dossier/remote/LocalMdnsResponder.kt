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
 *
 * Two details decide whether `x.local` feels as fast as the bare address:
 *
 *  - **One address, the advertised one.** The responder used to answer with every
 *    private IPv4 the phone held — Wi-Fi, the phone's own hotspot, USB tethering
 *    and a carrier `rmnet` address behind NAT. A browser that resolved the name
 *    then tried those addresses in record order, and each unreachable one cost a
 *    connection timeout before the working one was tried. Only the address the
 *    server and the UI actually advertise is answered now, so the first answer
 *    is the reachable one.
 *  - **An answer for every query family.** A dual-stack resolver asks A and AAAA
 *    together and waits for both; a name that never answers AAAA makes it wait
 *    out the timeout or retry. The phone publishes no IPv6 address (the listener
 *    is IPv4), so the AAAA answer is the authoritative empty one and the A record
 *    is used immediately.
 */
class LocalMdnsResponder {
    private val running = AtomicBoolean(false)
    private var socket: MulticastSocket? = null
    private var worker: Thread? = null
    @Volatile private var hostName: String = ""
    @Volatile private var addresses: List<Inet4Address> = emptyList()

    /**
     * [address] is the address the server advertises (the one the pane, the QR code
     * and the API show). It is the only A record published; the interface scan is
     * used only when the caller has no address yet.
     */
    fun start(name: String, port: Int, address: String = "") {
        stop()
        val host = RemoteHostname.host(name).lowercase(java.util.Locale.ROOT)
        val ipv4 = LocalNetworkAddresses.of(address)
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
        // An unsolicited announcement has no question section: QDCOUNT is 0 and
        // the answers start right after the header. Echoing the name with
        // QDCOUNT left at 0 made the first answer bytes look like a question to
        // every cache on the network, which is why some clients kept waiting for
        // a record they had already been sent.
        val header = ByteArray(12)
        header[2] = 0x84.toByte() // QR + AA
        header[7] = ips.size.toByte()
        val answers = ips.fold(ByteArray(0)) { acc, ip ->
            // 0x80 0x01 is the class with the cache-flush bit: this A record is
            // unique to this host, so a stale address must not linger next to it.
            // Name compression cannot point at 0x0C here: with no question
            // section, offset 12 is the first answer. The full name is written.
            acc + encodeName(host) +
                byteArrayOf(0, 1, 0x80.toByte(), 1, 0, 0, 0, 120, 0, 4) + ip.address
        }
        return header + answers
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
        if ((qclass and 0x7FFF) != 1) return null
        // AAAA: this host publishes no IPv6 address, so answer "no such record"
        // authoritatively instead of staying silent — that is what lets a
        // dual-stack browser use the A record without waiting for a timeout.
        if (qtype == 28) return emptyAnswer(query, offset)
        if (qtype != 1 && qtype != 255) return null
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
            acc + byteArrayOf(0xC0.toByte(), 0x0C, 0, 1, 0x80.toByte(), 1, 0, 0, 0, 120, 0, 4) + ip.address
        }
        return header + question + answers
    }

    /** Authoritative "record does not exist": the question echoed, zero answers. */
    private fun emptyAnswer(query: ByteArray, questionEnd: Int): ByteArray {
        val header = query.copyOfRange(0, 12)
        header[2] = 0x84.toByte() // QR + AA
        header[3] = 0x00
        header[6] = 0 // ANCOUNT
        header[7] = 0
        header[8] = 0 // NSCOUNT
        header[9] = 0
        header[10] = 0 // ARCOUNT
        header[11] = 0
        return header + query.copyOfRange(12, questionEnd)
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

    /**
     * The single advertised address, or the interface scan when it is unknown.
     *
     * Anything that is not a plain IPv4 literal (a host name, an IPv6 address, an
     * empty string) falls back to the scan rather than publishing a bogus record.
     */
    fun of(address: String): List<Inet4Address> {
        val trimmed = address.trim()
        if (trimmed.isEmpty()) return ipv4()
        val parsed = runCatching { InetAddress.getByName(trimmed) }.getOrNull()
        if (parsed is Inet4Address && trimmed.count { it == '.' } == 3) return listOf(parsed)
        return ipv4()
    }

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
