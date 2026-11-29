package com.pricealert.dossier.remote

import android.util.Log
import java.io.ByteArrayOutputStream
import java.net.DatagramPacket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.MulticastSocket
import java.net.NetworkInterface
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean

/**
 * A small, RFC 6762-compliant mDNS A/NSEC responder for the chosen `<name>.local`.
 *
 * JmDNS still owns DNS-SD service registration/probing, but on some Android
 * builds its multicast socket does not answer every client query (OEM Wi-Fi
 * filtering, a system responder already on 5353, or an interface selection
 * mismatch). This responder binds 5353 with SO_REUSEADDR *before* bind, pins
 * outgoing multicast to the advertised interface, joins the mDNS group on every
 * up/multicast interface, and answers queries for the configured name with the
 * phone's advertised IPv4 address.
 *
 * Four RFC 6762 details decide whether `x.local` resolves quickly:
 *
 *  - **One address, the advertised one.** Only the address the server and UI
 *    actually advertise is answered, so the browser never stalls trying a dead
 *    hotspot, USB or carrier address first.
 *  - **Real NSEC negative caching (RFC 6762 §6.1).** Dual-stack and modern
 *    browsers ask `A`, `AAAA` and `HTTPS` (type 65) together. In mDNS an empty
 *    answer (`ANCOUNT = 0`) is ignored and leaves the resolver waiting out a
 *    1–5 s timeout on every miss. Answering non-`A` queries — and attaching an
 *    additional `NSEC` record to `A` answers and announcements — with a valid
 *    `NSEC` (type 47) whose bitmap lists only `A` lets every resolver stop
 *    waiting immediately and cache the absence of `AAAA`/`HTTPS`.
 *  - **Multi-question packets & clean mDNS framing (RFC 6762 §6).** OS resolvers
 *    routinely pack `A` and `AAAA` into one packet (`QDCOUNT > 1`) using DNS
 *    name-compression pointers. Every question is parsed, standard multicast
 *    replies carry `ID = 0` and `QDCOUNT = 0` (no echoed question section), and
 *    legacy unicast queries (source port != 5353) follow RFC 6762 §6.7.
 *  - **Unicast replies when requested (RFC 6762 §5.4).** When the querier sets
 *    the `QU` bit (`0x8000` in `QCLASS`), replying via unicast avoids Wi-Fi
 *    multicast DTIM buffering and packet loss while still periodically
 *    refreshing peer caches on multicast.
 */
class LocalMdnsResponder {
    private val running = AtomicBoolean(false)
    private var socket: MulticastSocket? = null
    private var worker: Thread? = null
    @Volatile private var hostName: String = ""
    @Volatile private var addresses: List<Inet4Address> = emptyList()
    @Volatile private var lastMulticastAtMs: Long = 0L

    internal data class Reply(val payload: ByteArray, val unicast: Boolean)

    private data class Question(
        val name: String,
        val qtype: Int,
        val qclass: Int,
        val unicastRequested: Boolean,
    )

    private data class ParsedName(val name: String, val nextOffset: Int)

    /**
     * [address] is the address the server advertises (the one the pane, the QR code
     * and the API show). It is the only A record published; the interface scan is
     * used only when the caller has no address yet.
     */
    fun start(name: String, port: Int, address: String = "") {
        stop()
        val host = RemoteHostname.host(name).lowercase(Locale.ROOT)
        val ipv4 = LocalNetworkAddresses.of(address)
        if (ipv4.isEmpty()) return
        hostName = host
        addresses = ipv4
        lastMulticastAtMs = 0L
        try {
            val created = MulticastSocket(null)
            created.reuseAddress = true
            created.bind(InetSocketAddress(MDNS_PORT))
            created.timeToLive = 255
            val primaryInterface = runCatching {
                NetworkInterface.getByInetAddress(ipv4.first())
            }.getOrNull()?.takeIf { it.isUp && !it.isLoopback && it.supportsMulticast() }
            if (primaryInterface != null) {
                runCatching { created.setNetworkInterface(primaryInterface) }
            }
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
            // Unsolicited announcement so caches learn both the A record and
            // its A-only NSEC bitmap without waiting for the first query.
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
        lastMulticastAtMs = 0L
    }

    private fun receiveLoop(created: MulticastSocket, group: InetAddress) {
        val buffer = ByteArray(1500)
        while (running.get()) {
            try {
                val packet = DatagramPacket(buffer, buffer.size)
                created.receive(packet)
                val data = packet.data.copyOfRange(packet.offset, packet.offset + packet.length)
                val legacyUnicast = packet.port != MDNS_PORT
                val reply = buildReply(data, legacyUnicast) ?: continue
                val peer = packet.address
                val canUnicast = peer != null && !peer.isMulticastAddress
                if (legacyUnicast) {
                    if (canUnicast) {
                        created.send(DatagramPacket(reply.payload, reply.payload.size, InetSocketAddress(peer, packet.port)))
                    }
                } else if (reply.unicast && canUnicast) {
                    // Instant unicast delivery bypasses Wi-Fi multicast DTIM delay.
                    created.send(DatagramPacket(reply.payload, reply.payload.size, InetSocketAddress(peer, packet.port)))
                    val now = System.currentTimeMillis()
                    if (now - lastMulticastAtMs >= MULTICAST_REFRESH_MS) {
                        lastMulticastAtMs = now
                        runCatching {
                            created.send(DatagramPacket(reply.payload, reply.payload.size, InetSocketAddress(group, MDNS_PORT)))
                        }
                    }
                } else {
                    lastMulticastAtMs = System.currentTimeMillis()
                    created.send(DatagramPacket(reply.payload, reply.payload.size, InetSocketAddress(group, MDNS_PORT)))
                }
            } catch (error: Exception) {
                if (running.get()) Log.w(TAG, "local mDNS A responder receive failed", error)
            }
        }
    }

    private fun announce(created: MulticastSocket, group: InetAddress) {
        val response = buildAnnouncement() ?: return
        lastMulticastAtMs = System.currentTimeMillis()
        repeat(2) {
            runCatching {
                created.send(DatagramPacket(response, response.size, InetSocketAddress(group, MDNS_PORT)))
            }
        }
    }

    internal fun buildAnnouncement(): ByteArray? {
        val host = hostName
        val ips = addresses
        if (host.isBlank() || ips.isEmpty()) return null
        val encodedHost = encodeName(host)
        val out = ByteArrayOutputStream(128)
        // Unsolicited mDNS response: ID=0, QR+AA, QDCOUNT=0, ANCOUNT=A records, ARCOUNT=1 NSEC.
        writeHeader(out, id = 0, qdcount = 0, ancount = ips.size, arcount = 1)
        ips.forEach { ip ->
            writeARecord(out, encodedHost, ip, cacheFlush = true, ttlSeconds = MDNS_TTL_SECONDS)
        }
        writeNsecAOnlyRecord(out, encodedHost, cacheFlush = true, ttlSeconds = MDNS_TTL_SECONDS)
        return out.toByteArray()
    }

    internal fun buildReply(query: ByteArray, legacyUnicast: Boolean = false): Reply? {
        if (query.size < 12) return null
        val flags = readU16(query, 2)
        if ((flags and 0x8000) != 0) return null // response, not a query
        if (((flags ushr 11) and 0x0F) != 0) return null // standard query only
        val qdcount = readU16(query, 4)
        if (qdcount < 1) return null
        val host = hostName
        val ips = addresses
        if (host.isBlank() || ips.isEmpty()) return null

        val matched = mutableListOf<Question>()
        var offset = 12
        for (index in 0 until qdcount) {
            val parsed = readName(query, offset) ?: return null
            offset = parsed.nextOffset
            if (offset + 4 > query.size) return null
            val qtype = readU16(query, offset)
            val rawClass = readU16(query, offset + 2)
            offset += 4
            val qclass = rawClass and 0x7FFF
            val unicast = (rawClass and 0x8000) != 0
            if (parsed.name == host && (qclass == CLASS_IN || qclass == CLASS_ANY)) {
                matched += Question(parsed.name, qtype, qclass, unicast)
            }
        }
        if (matched.isEmpty()) return null

        val encodedHost = encodeName(host)
        if (legacyUnicast) {
            val primary = matched.firstOrNull { it.qtype == TYPE_A || it.qtype == TYPE_ANY }
                ?: matched.firstOrNull { isNegativeType(it.qtype) }
                ?: return null
            val includeA = primary.qtype == TYPE_A || primary.qtype == TYPE_ANY
            val out = ByteArrayOutputStream(128)
            // RFC 6762 §6.7: legacy unicast echoes ID and a single question, clears
            // cache-flush, caps TTL at 10 s, and uses NODATA (ANCOUNT=0) for missing types.
            writeHeader(out, id = readU16(query, 0), qdcount = 1, ancount = if (includeA) ips.size else 0, arcount = 0)
            out.write(encodedHost, 0, encodedHost.size)
            writeU16(out, primary.qtype)
            writeU16(out, primary.qclass)
            if (includeA) {
                ips.forEach { ip ->
                    writeARecord(out, encodedHost, ip, cacheFlush = false, ttlSeconds = LEGACY_UNICAST_TTL_SECONDS)
                }
            }
            return Reply(out.toByteArray(), unicast = true)
        }

        val wantsA = matched.any { it.qtype == TYPE_A || it.qtype == TYPE_ANY }
        val wantsNegative = matched.any { isNegativeType(it.qtype) }
        if (!wantsA && !wantsNegative) return null

        // Standard mDNS response (RFC 6762 §6): ID=0, QDCOUNT=0 (no question section).
        // Negative queries (AAAA, HTTPS, SVCB, ...) receive an authoritative NSEC record
        // in the Answer section; pure A/ANY queries carry it in the Additional section so
        // dual-stack caches immediately learn no IPv6/HTTPS records exist.
        val answerCount = (if (wantsA) ips.size else 0) + (if (wantsNegative) 1 else 0)
        val additionalCount = if (wantsA && !wantsNegative) 1 else 0
        val out = ByteArrayOutputStream(160)
        writeHeader(out, id = 0, qdcount = 0, ancount = answerCount, arcount = additionalCount)
        if (wantsA) {
            ips.forEach { ip ->
                writeARecord(out, encodedHost, ip, cacheFlush = true, ttlSeconds = MDNS_TTL_SECONDS)
            }
        }
        if (wantsNegative || additionalCount > 0) {
            writeNsecAOnlyRecord(out, encodedHost, cacheFlush = true, ttlSeconds = MDNS_TTL_SECONDS)
        }
        val respondUnicast = matched.all { it.unicastRequested }
        return Reply(out.toByteArray(), unicast = respondUnicast)
    }

    /** Record types other than A/ANY that can legitimately be asked on the host name. */
    private fun isNegativeType(qtype: Int): Boolean =
        qtype in 1..248 && qtype != TYPE_A && qtype != TYPE_OPT

    private fun readName(packet: ByteArray, startOffset: Int): ParsedName? {
        val labels = mutableListOf<String>()
        var pos = startOffset
        var nextOffset = -1
        var jumps = 0
        while (pos < packet.size) {
            val len = packet[pos].toInt() and 0xFF
            if (len == 0) {
                if (nextOffset < 0) nextOffset = pos + 1
                break
            }
            if ((len and 0xC0) == 0xC0) {
                if (pos + 1 >= packet.size) return null
                val pointer = ((len and 0x3F) shl 8) or (packet[pos + 1].toInt() and 0xFF)
                if (pointer >= packet.size || ++jumps > MAX_NAME_JUMPS) return null
                if (nextOffset < 0) nextOffset = pos + 2
                pos = pointer
                continue
            }
            if ((len and 0xC0) != 0) return null
            pos += 1
            if (pos + len > packet.size) return null
            labels += String(packet, pos, len, Charsets.US_ASCII)
            pos += len
        }
        if (nextOffset < 0) return null
        return ParsedName(labels.joinToString(".").lowercase(Locale.ROOT), nextOffset)
    }

    private fun writeHeader(
        out: ByteArrayOutputStream,
        id: Int,
        qdcount: Int,
        ancount: Int,
        arcount: Int,
    ) {
        writeU16(out, id)
        out.write(0x84) // QR + AA
        out.write(0x00)
        writeU16(out, qdcount)
        writeU16(out, ancount)
        writeU16(out, 0) // NSCOUNT
        writeU16(out, arcount)
    }

    private fun writeARecord(
        out: ByteArrayOutputStream,
        encodedHost: ByteArray,
        ip: Inet4Address,
        cacheFlush: Boolean,
        ttlSeconds: Int,
    ) {
        out.write(encodedHost, 0, encodedHost.size)
        writeU16(out, TYPE_A)
        writeU16(out, if (cacheFlush) CLASS_IN or CACHE_FLUSH_BIT else CLASS_IN)
        writeU32(out, ttlSeconds)
        writeU16(out, 4)
        val raw = ip.address
        out.write(raw, 0, raw.size)
    }

    /**
     * RFC 6762 §6.1 NSEC record whose type bit map contains only `A` (type 1),
     * asserting that `AAAA` (28), `HTTPS` (65) and other types do not exist.
     */
    private fun writeNsecAOnlyRecord(
        out: ByteArrayOutputStream,
        encodedHost: ByteArray,
        cacheFlush: Boolean,
        ttlSeconds: Int,
    ) {
        out.write(encodedHost, 0, encodedHost.size)
        writeU16(out, TYPE_NSEC)
        writeU16(out, if (cacheFlush) CLASS_IN or CACHE_FLUSH_BIT else CLASS_IN)
        writeU32(out, ttlSeconds)
        writeU16(out, encodedHost.size + NSEC_A_ONLY_BITMAP.size)
        out.write(encodedHost, 0, encodedHost.size)
        out.write(NSEC_A_ONLY_BITMAP, 0, NSEC_A_ONLY_BITMAP.size)
    }

    private fun encodeName(name: String): ByteArray {
        val out = ByteArrayOutputStream(name.length + 2)
        name.trimEnd('.').split('.').forEach { label ->
            if (label.isNotEmpty()) {
                val bytes = label.toByteArray(Charsets.US_ASCII)
                out.write(bytes.size and 0xFF)
                out.write(bytes, 0, bytes.size)
            }
        }
        out.write(0)
        return out.toByteArray()
    }

    private fun readU16(bytes: ByteArray, offset: Int): Int =
        ((bytes[offset].toInt() and 0xFF) shl 8) or (bytes[offset + 1].toInt() and 0xFF)

    private fun writeU16(out: ByteArrayOutputStream, value: Int) {
        out.write((value ushr 8) and 0xFF)
        out.write(value and 0xFF)
    }

    private fun writeU32(out: ByteArrayOutputStream, value: Int) {
        out.write((value ushr 24) and 0xFF)
        out.write((value ushr 16) and 0xFF)
        out.write((value ushr 8) and 0xFF)
        out.write(value and 0xFF)
    }

    private companion object {
        const val TAG = "Yildirim.Remote"
        const val MDNS_GROUP = "224.0.0.251"
        const val MDNS_PORT = 5353
        const val MDNS_TTL_SECONDS = 120
        const val LEGACY_UNICAST_TTL_SECONDS = 10
        const val MULTICAST_REFRESH_MS = 30_000L
        const val MAX_NAME_JUMPS = 16

        const val CLASS_IN = 1
        const val CLASS_ANY = 255
        const val CACHE_FLUSH_BIT = 0x8000

        const val TYPE_A = 1
        const val TYPE_OPT = 41
        const val TYPE_NSEC = 47
        const val TYPE_ANY = 255

        /** Window 0, length 1, bit 1 set (MSB=0) => RR type 1 (A) only. */
        val NSEC_A_ONLY_BITMAP = byteArrayOf(0x00, 0x01, 0x40)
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
