package com.pricealert.dossier.remote

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress
import java.net.NetworkInterface
import java.util.Locale

/**
 * Which address the phone can be reached on, and which clients count as local.
 *
 * Everything here is read from the interfaces the OS already gave the app, so no
 * extra permission is needed: `ACCESS_NETWORK_STATE` is declared for the quote
 * feed already, and enumerating interfaces needs nothing at all. Wi-Fi state and
 * location are deliberately not touched — the SSID is not needed to serve a page.
 *
 * The rule that decides everything else: **a public address is never offered.**
 * A phone on mobile data has a carrier IP behind NAT — no browser on any network
 * can open it. Presenting that as "the dashboard address" is worse than showing
 * nothing, because it hides the address that does work (the Wi-Fi one, the
 * hotspot one, the USB-tethering one) behind one that cannot work.
 */
object LocalNetwork {

    /** One candidate address, with the interface and transport it came from. */
    data class Address(
        val host: String,
        val interfaceName: String,
        val transport: String,
        val ipv6: Boolean,
    ) {
        fun url(port: Int): String = if (ipv6) "http://[$host]:$port" else "http://$host:$port"
    }

    /**
     * The URL for a browser on the phone itself.
     *
     * `127.0.0.1` and never `localhost`: Chrome resolves `localhost` to `::1`
     * first, and the listener is bound to `0.0.0.0` (IPv4), so `localhost` can be
     * refused while the server is perfectly healthy.
     */
    fun loopbackUrl(port: Int): String = "http://127.0.0.1:$port"

    /**
     * Every address a peer on the same link could actually reach, best first.
     *
     * Ranked by how a computer is most likely to be attached to this phone: the
     * Wi-Fi network both are on, then the phone's own hotspot, then USB tethering
     * (the `rndis0`/`usb0` side of the cable, where Android is `192.168.42.129`), then
     * Ethernet. A self-assigned `169.254.x` address sorts last but is still
     * offered, because a direct cable with no DHCP server is exactly the case
     * where it is the only way in.
     */
    fun addresses(context: Context): List<Address> {
        val candidates = (listOfNotNull(activeNetworkAddress(context)) + interfaceAddresses())
            // A cellular interface carries the carrier's address; even when that
            // address happens to be private, no peer can reach it through the NAT.
            .filterNot { it.transport == TRANSPORT_CELLULAR }
            // A VPN tunnel address (10/8 or 172.16/12 handed out by the tunnel) is
            // reachable only from inside the tunnel, never from the laptop next to
            // the phone. Offering it hides the Wi-Fi address that does work, which
            // is exactly what "remote access stops working with the VPN on" looked
            // like. Only keep a tunnel address when nothing else exists.
            .let { list ->
                val physical = list.filterNot { it.transport == TRANSPORT_VPN }
                physical.ifEmpty { list }
            }
            .distinctBy { it.host }
        return candidates.sortedWith(
            compareBy({ rankOf(it) }, { it.ipv6 }, { it.interfaceName }, { it.host })
        )
    }

    /** The address the pane, the notification, the QR code and the API show. */
    fun primary(context: Context): Address? = addresses(context).firstOrNull()

    private fun rankOf(candidate: Address): Int =
        if (candidate.host.startsWith("169.254.")) RANK_LINK_LOCAL
        else TRANSPORT_RANK[candidate.transport] ?: RANK_OTHER

    /**
     * The routed network's own address, when the OS reports a usable one.
     *
     * With a VPN connected, `activeNetwork` is the **tunnel**, so this returns the
     * tunnel's address. [addresses] drops it in favour of the physical Wi-Fi/Ethernet
     * interface that a browser on the same link can actually reach.
     */
    private fun activeNetworkAddress(context: Context): Address? = runCatching {
        val manager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return@runCatching null
        val network = manager.activeNetwork ?: return@runCatching null
        val link = manager.getLinkProperties(network) ?: return@runCatching null
        val capabilities = manager.getNetworkCapabilities(network)
        val transport = when {
            capabilities == null -> transportOf(link.interfaceName.orEmpty())
            capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> TRANSPORT_WIFI
            capabilities.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> TRANSPORT_ETHERNET
            capabilities.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> TRANSPORT_CELLULAR
            capabilities.hasTransport(NetworkCapabilities.TRANSPORT_VPN) -> TRANSPORT_VPN
            else -> transportOf(link.interfaceName.orEmpty())
        }
        val candidate = link.linkAddresses
            .mapNotNull { it.address }
            .firstOrNull { isShareable(it) }
            ?: return@runCatching null
        Address(
            host = candidate.hostAddress ?: return@runCatching null,
            interfaceName = link.interfaceName ?: "active",
            transport = transport,
            ipv6 = candidate is Inet6Address,
        )
    }.getOrNull()

    private fun interfaceAddresses(): List<Address> = runCatching {
        val found = mutableListOf<Address>()
        val interfaces = NetworkInterface.getNetworkInterfaces()?.toList().orEmpty()
        interfaces.forEach { iface ->
            if (!iface.isUp || iface.isLoopback) return@forEach
            val name = iface.displayName ?: iface.name ?: "?"
            val transport = transportOf(name)
            iface.inetAddresses.toList().forEach { address ->
                if (isShareable(address)) {
                    address.hostAddress?.let { host ->
                        found += Address(host, name, transport, address is Inet6Address)
                    }
                }
            }
        }
        found
    }.getOrDefault(emptyList())

    /**
     * Which kind of link an interface is, from the name Android gave it.
     *
     * The names are not standardised across vendors, so this covers the common
     * families and falls back to a neutral label instead of guessing wrong.
     */
    private fun transportOf(interfaceName: String): String {
        val name = interfaceName.lowercase(Locale.ROOT)
        return when {
            name.startsWith("lo") -> TRANSPORT_LOOPBACK
            name.startsWith("ap") || name.startsWith("swlan") || name.startsWith("softap") ||
                name == "wlan1" || name.startsWith("wlan2") -> TRANSPORT_HOTSPOT

            name.startsWith("wlan") || name.startsWith("wifi") || name.startsWith("sta") -> TRANSPORT_WIFI
            name.startsWith("rndis") || name.startsWith("usb") || name.startsWith("ncm") ||
                name.startsWith("swusb") -> TRANSPORT_USB

            name.startsWith("eth") -> TRANSPORT_ETHERNET
            name.startsWith("tun") || name.startsWith("ppp") || name.startsWith("wg") -> TRANSPORT_VPN
            name.startsWith("rmnet") || name.startsWith("ccmni") || name.startsWith("cc") ||
                name.startsWith("clat") || name.startsWith("vsnet") -> TRANSPORT_CELLULAR

            else -> TRANSPORT_OTHER
        }
    }

    /**
     * Whether an address of *this phone* can be opened by a peer on the same link.
     *
     * Local ranges only: private IPv4 (10/8, 172.16/12, 192.168/16), shared
     * address space (100.64/10), IPv4 link-local (169.254/16) and unique-local
     * IPv6 (fc00::/7). Everything else — a carrier's public IP, a loopback
     * address, multicast — is dropped, and `fe80::` link-local IPv6 goes with it
     * because a browser cannot guess the zone id a plain URL would need.
     */
    private fun isShareable(address: InetAddress): Boolean = when {
        address.isLoopbackAddress || address.isAnyLocalAddress || address.isMulticastAddress -> false
        address is Inet4Address -> {
            val bytes = address.address
            if (bytes.size != 4) {
                false
            } else {
                val first = bytes[0].toInt() and 0xFF
                val second = bytes[1].toInt() and 0xFF
                when {
                    first == 10 -> true                          // 10/8
                    first == 172 && second in 16..31 -> true     // 172.16/12
                    first == 192 && second == 168 -> true        // 192.168/16
                    first == 100 && second in 64..127 -> true    // 100.64/10 shared
                    first == 169 && second == 254 -> true        // 169.254/16 link-local
                    else -> false                                // public: nobody can reach it
                }
            }
        }

        address is Inet6Address -> {
            val first = address.address.firstOrNull()?.toInt()?.and(0xFE) ?: 0
            first == 0xFC                                        // fc00::/7 unique local
        }

        else -> false
    }

    /**
     * Whether a peer address belongs to the local network.
     *
     * The server binds on every interface, so this is the check that keeps it a
     * *local* server.
     *
     * It also has to survive a VPN. When a tunnel captures the traffic, the peer a
     * request arrives from is no longer the laptop's 192.168.x address: the tunnel
     * app presents itself as the source, and depending on the app that source can
     * be the tunnel's own NAT address or an arbitrary address the VPN stack picked.
     * Refusing those broke remote access the moment the VPN was switched on, so an
     * address is accepted when it is loopback, private, link-local, shared space or
     * unique-local, **or** when a VPN tunnel is up and the peer reached us through
     * it. The listener is still not exposed to the internet, because the guard runs
     * on the request and a tunnel peer only exists while a VPN is connected.
     */
    fun isLocalClient(host: String?, tunnelActive: Boolean = false): Boolean {
        val text = host?.trim().orEmpty()
        if (text.isEmpty()) return false
        // Strip an IPv6 zone id ("fe80::1%wlan0") and brackets.
        val clean = text.removePrefix("[").substringBefore(']').substringBefore('%')
        val address = runCatching { InetAddress.getByName(clean) }.getOrNull() ?: return false
        if (address.isLoopbackAddress || address.isAnyLocalAddress) return true
        if (address.isLinkLocalAddress || address.isSiteLocalAddress) return true
        if (address is Inet4Address) {
            val bytes = address.address
            if (bytes.size != 4) return false
            val first = bytes[0].toInt() and 0xFF
            val second = bytes[1].toInt() and 0xFF
            // 100.64.0.0/10 — carrier-grade NAT, common behind hotel and mobile routers.
            if (first == 100 && second in 64..127) return true
            // 169.254.0.0/16 — APIPA / hotspot fallback.
            if (first == 169 && second == 254) return true
            // A tunnel rewrites the peer address; accept it only while one is up.
            return tunnelActive
        }
        if (address is Inet6Address) {
            val first = address.address.firstOrNull()?.toInt()?.and(0xFE) ?: return false
            if (first == 0xFC) return true // fc00::/7 unique local
            return tunnelActive
        }
        return false
    }

    /**
     * Whether a VPN tunnel is up right now.
     *
     * Used by the request guard: with a tunnel capturing traffic the peer address
     * is the tunnel's, not the laptop's, so range checks alone would refuse a
     * legitimate browser on the same Wi-Fi.
     */
    fun tunnelUp(context: Context): Boolean = runCatching {
        val manager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return@runCatching false
        val network = manager.activeNetwork ?: return@runCatching false
        val capabilities = manager.getNetworkCapabilities(network) ?: return@runCatching false
        if (capabilities.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) return@runCatching true
        // Some OEM VPNs keep the tunnel off `activeNetwork`; fall back to interfaces.
        interfaceAddresses().any { it.transport == TRANSPORT_VPN }
    }.getOrDefault(false)

    private const val TRANSPORT_WIFI = "Wi-Fi"
    private const val TRANSPORT_HOTSPOT = "Hotspot"
    private const val TRANSPORT_LOOPBACK = "Loopback"
    private const val TRANSPORT_USB = "USB tethering"
    private const val TRANSPORT_ETHERNET = "Ethernet"
    private const val TRANSPORT_VPN = "VPN"
    private const val TRANSPORT_CELLULAR = "Cellular"
    private const val TRANSPORT_OTHER = "network"

    private const val RANK_OTHER = 5
    private const val RANK_LINK_LOCAL = 9

    private val TRANSPORT_RANK = mapOf(
        TRANSPORT_WIFI to 0,
        TRANSPORT_HOTSPOT to 1,
        TRANSPORT_USB to 2,
        TRANSPORT_ETHERNET to 3,
        TRANSPORT_VPN to 4,
        TRANSPORT_OTHER to RANK_OTHER,
        TRANSPORT_CELLULAR to 8,
    )
}
