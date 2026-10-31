package com.pricealert.dossier.remote

import android.content.Context
import android.net.ConnectivityManager
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress
import java.net.NetworkInterface

/**
 * Which address the phone can be reached on, and which clients count as local.
 *
 * Everything here is read from the interfaces the OS already gave the app, so no
 * extra permission is needed: `ACCESS_NETWORK_STATE` is declared for the quote
 * feed already, and enumerating interfaces needs nothing at all. Wi-Fi state and
 * location are deliberately not touched — the SSID is not needed to serve a page.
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
     * Every usable LAN address, best first.
     *
     * The address of the network Android currently routes through comes first (that
     * is the one another device on the same Wi-Fi can reach), then the rest so a
     * phone on Wi-Fi + a hotspot + a VPN still shows something usable.
     */
    fun addresses(context: Context): List<Address> {
        val active = activeNetworkAddress(context)
        val all = interfaceAddresses()
        return (listOfNotNull(active) + all.filterNot { it.host == active?.host })
            .distinctBy { it.host }
    }

    fun primary(context: Context): Address? = addresses(context).firstOrNull()

    /** The routed network's own address, when the OS reports one. */
    private fun activeNetworkAddress(context: Context): Address? = runCatching {
        val manager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return@runCatching null
        val network = manager.activeNetwork ?: return@runCatching null
        val capabilities = manager.getNetworkCapabilities(network)
        val transport = when {
            capabilities == null -> "network"
            capabilities.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
            capabilities.hasTransport(android.net.NetworkCapabilities.TRANSPORT_ETHERNET) -> "Ethernet"
            capabilities.hasTransport(android.net.NetworkCapabilities.TRANSPORT_CELLULAR) -> "Cellular"
            capabilities.hasTransport(android.net.NetworkCapabilities.TRANSPORT_VPN) -> "VPN"
            else -> "network"
        }
        // A phone on cellular has no LAN address to offer; a hotspot/VPN one may.
        val link = manager.getLinkProperties(network) ?: return@runCatching null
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
            val transport = when {
                name.startsWith("wlan") -> "Wi-Fi"
                name.startsWith("rmnet") || name.startsWith("ccmni") -> "Cellular"
                name.startsWith("eth") -> "Ethernet"
                name.startsWith("ap") || name.startsWith("swlan") -> "Hotspot"
                name.startsWith("tun") || name.startsWith("ppp") -> "VPN"
                else -> "network"
            }
            iface.inetAddresses.toList().forEach { address ->
                if (isShareable(address)) {
                    address.hostAddress?.let { host ->
                        found += Address(host, name, transport, address is Inet6Address)
                    }
                }
            }
        }
        // IPv4 first: that is what a browser on the same Wi-Fi almost always uses.
        found.sortedWith(compareBy({ it.ipv6 }, { it.interfaceName }))
    }.getOrDefault(emptyList())

    /** Loopback, multicast and link-local IPv6 are never offered as a LAN address. */
    private fun isShareable(address: InetAddress): Boolean = when {
        address.isLoopbackAddress || address.isAnyLocalAddress -> false
        address.isMulticastAddress -> false
        address is Inet4Address -> !address.isLinkLocalAddress
        // Only unique-local IPv6 (fc00::/7); fe80:: needs a zone id a browser
        // cannot guess from a plain URL.
        else -> address.isSiteLocalAddress || (address.address.firstOrNull()?.toInt()?.and(0xFE)) == 0xFC
    }

    /**
     * Whether a peer address belongs to the local network.
     *
     * The server binds on every interface, so this is the check that keeps it a
     * *local* server: anything that is not loopback, private (10/8, 172.16/12,
     * 192.168/16), link-local, shared address space (100.64/10) or unique-local
     * IPv6 is refused before routing.
     */
    fun isLocalClient(host: String?): Boolean {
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
            return false
        }
        if (address is Inet6Address) {
            val first = address.address.firstOrNull()?.toInt()?.and(0xFE) ?: return false
            return first == 0xFC // fc00::/7 unique local
        }
        return false
    }
}
