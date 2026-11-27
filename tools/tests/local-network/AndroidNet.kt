package android.net
import java.net.InetAddress
class Network
class LinkAddress(val address: InetAddress)
class LinkProperties(val interfaceName: String?, val linkAddresses: List<LinkAddress>)
class NetworkCapabilities(private val transports: Set<Int>) {
    fun hasTransport(id: Int) = id in transports
    companion object { const val TRANSPORT_WIFI = 1; const val TRANSPORT_ETHERNET = 2; const val TRANSPORT_CELLULAR = 3; const val TRANSPORT_VPN = 4 }
}
class ConnectivityManager(val activeNetwork: Network?, private val link: LinkProperties?, private val capabilities: NetworkCapabilities?) {
    val allNetworks: Array<Network> get() = activeNetwork?.let { arrayOf(it) } ?: emptyArray()
    fun getLinkProperties(network: Network): LinkProperties? = link
    fun getNetworkCapabilities(network: Network): NetworkCapabilities? = capabilities
}
