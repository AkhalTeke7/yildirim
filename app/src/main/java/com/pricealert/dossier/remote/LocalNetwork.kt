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
    fun addresses(context: Context): List<Address> =
        selectAddresses(networkAddresses(context) + interfaceAddresses())

    /** Only advertise addresses the IPv4 listener can actually serve on a local link. */
    internal fun selectAddresses(candidates: List<Address>): List<Address> {
        // The raw-interface scan can rediscover an OS-classified tunnel under a
        // vendor-specific name. Do not re-advertise it as an unknown LAN link.
        val excludedInterfaces = candidates.filter { it.transport == TRANSPORT_CELLULAR || it.transport == TRANSPORT_VPN }
            .mapTo(mutableSetOf()) { it.interfaceName }
        return candidates.filterNot { it.ipv6 || it.interfaceName in excludedInterfaces }
            .distinctBy { it.host }
            .sortedWith(compareBy({ rankOf(it) }, { it.interfaceName }, { it.host }))
    }

    /** The address the pane, the notification, the QR code and the API show. */
    fun primary(context: Context): Address? = addresses(context).firstOrNull()

    private fun rankOf(candidate: Address): Int =
        if (candidate.host.startsWith("169.254.")) RANK_LINK_LOCAL
        else TRANSPORT_RANK[candidate.transport] ?: RANK_OTHER

    /** Inspect all visible networks: the default network may be a VPN tunnel. */
    private fun networkAddresses(context: Context): List<Address> = runCatching {
        val manager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return@runCatching emptyList()
        manager.allNetworks.toList().flatMap { network ->
            val link = manager.getLinkProperties(network) ?: return@flatMap emptyList()
            val capabilities = manager.getNetworkCapabilities(network)
            val interfaceName = link.interfaceName.orEmpty()
            val transport = when {
                capabilities == null -> transportOf(interfaceName)
                capabilities.hasTransport(NetworkCapabilities.TRANSPORT_VPN) -> TRANSPORT_VPN
                capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> TRANSPORT_WIFI
                capabilities.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> TRANSPORT_ETHERNET
                capabilities.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> TRANSPORT_CELLULAR
                else -> transportOf(interfaceName)
            }
            link.linkAddresses.mapNotNull { item ->
                val address = item.address
                if (address !is Inet4Address || !isShareable(address)) null
                else address.hostAddress?.let { Address(it, interfaceName, transport, false) }
            }
        }
    }.getOrDefault(emptyList())

    private fun interfaceAddresses(): List<Address> = runCatching {
        val found = mutableListOf<Address>()
        val interfaces = NetworkInterface.getNetworkInterfaces()?.toList().orEmpty()
        interfaces.forEach { iface ->
            if (!iface.isUp || iface.isLoopback) return@forEach
            val name = iface.name ?: iface.displayName ?: "?"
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
            name.startsWith("tun") || name.startsWith("utun") || name.startsWith("tap") ||
                name.startsWith("ppp") || name.startsWith("wg") || name.startsWith("ipsec") ||
                name.startsWith("vpn") || name.startsWith("tailscale") -> TRANSPORT_VPN
            name.startsWith("rmnet") || name.startsWith("ccmni") || name.startsWith("cc") ||
                name.startsWith("clat") || name.startsWith("vsnet") -> TRANSPORT_CELLULAR

            else -> TRANSPORT_OTHER
        }
    }

    /**
     * Whether an address of *this phone* can be opened by a peer on the same link.
     *
     * Local ranges only: private IPv4 (10/8, 172.16/12, 192.168/16), shared
     * address space (100.64/10) and IPv4 link-local (169.254/16). Unique-local
     * IPv6 is recognised here but filtered out of advertised URLs because the
     * listener is IPv4-only. Everything else — a carrier's public IP, a loopback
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

    /** A VPN being active is not evidence that an arbitrary public peer is local. */
    fun isLocalClient(host: String?): Boolean {
        val text = host?.trim().orEmpty()
        if (text.isEmpty()) return false
        val clean = text.removePrefix("[").substringBefore(']').substringBefore('%')
        val address = runCatching { InetAddress.getByName(clean) }.getOrNull() ?: return false
        if (address.isAnyLocalAddress || address.isMulticastAddress) return false
        if (address.isLoopbackAddress || address.isLinkLocalAddress || address.isSiteLocalAddress) return true
        if (address is Inet4Address) {
            val bytes = address.address
            val first = bytes[0].toInt() and 0xFF
            val second = bytes[1].toInt() and 0xFF
            return first == 100 && second in 64..127
        }
        if (address is Inet6Address) return (address.address[0].toInt() and 0xFE) == 0xFC
        return false
    }

    /** Report VPN state for diagnostics, including tunnels that are not the default network. */
    fun tunnelUp(context: Context): Boolean {
        val activeVpn = runCatching {
            val manager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            val network = manager?.activeNetwork
            network != null && manager?.getNetworkCapabilities(network)?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true
        }.getOrDefault(false)
        return activeVpn || interfaceAddresses().any { it.transport == TRANSPORT_VPN }
    }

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
