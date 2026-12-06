package com.pricealert.dossier.remote
import android.content.Context
import android.net.*
import java.net.InetAddress

fun main() {
    val candidates = listOf(
        LocalNetwork.Address("10.5.0.2", "tun0", "VPN", false),
        LocalNetwork.Address("fd00::1", "wlan0", "Wi-Fi", true),
        LocalNetwork.Address("192.168.10.4", "wlan0", "Wi-Fi", false),
        LocalNetwork.Address("192.168.42.1", "rndis0", "USB tethering", false),
        LocalNetwork.Address("10.22.0.2", "rmnet0", "Cellular", false),
    )
    check(LocalNetwork.selectAddresses(candidates).map { it.host } == listOf("192.168.10.4", "192.168.42.1"))
    check(LocalNetwork.selectAddresses(candidates.take(2)).isEmpty())
    val tunnel = LocalNetwork.Address("10.8.0.2", "vendor0", "VPN", false)
    val wifi = candidates[2]
    check(LocalNetwork.selectAddresses(listOf(tunnel, tunnel.copy(transport = "network"), wifi)) == listOf(wifi))
    check(LocalNetwork.selectAddresses(listOf(tunnel, wifi.copy(host = tunnel.host))) == listOf(wifi.copy(host = tunnel.host)))
    for (peer in listOf("127.0.0.1", "192.168.10.2", "10.0.0.8", "172.16.2.1", "100.64.4.2", "fd00::3")) check(LocalNetwork.isLocalClient(peer)) { peer }
    for (peer in listOf("8.8.8.8", "1.1.1.1", "2001:4860:4860::8888", "0.0.0.0", "224.0.0.1", "")) check(!LocalNetwork.isLocalClient(peer)) { peer }
    val network = Network()
    val caps = NetworkCapabilities(setOf(NetworkCapabilities.TRANSPORT_WIFI, NetworkCapabilities.TRANSPORT_VPN))
    val manager = ConnectivityManager(network, LinkProperties("tun0", listOf(LinkAddress(InetAddress.getByName("10.8.0.2")))), caps)
    val context = object : Context() { override fun getSystemService(name: String): Any = manager }
    check(LocalNetwork.tunnelUp(context))
    check(LocalNetwork.addresses(context).none { it.host == "10.8.0.2" })
    check(!LocalNetwork.isLocalClient("8.8.8.8"))
    println("OK — VPN interface selection, IPv4-only listener addresses and local peer security")
}
