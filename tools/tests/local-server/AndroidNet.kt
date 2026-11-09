package android.net

class Network
class LinkProperties
class NetworkRequest {
    class Builder {
        fun build(): NetworkRequest = NetworkRequest()
    }
}

class ConnectivityManager {
    abstract class NetworkCallback {
        open fun onAvailable(network: Network) {}
        open fun onLost(network: Network) {}
        open fun onLinkPropertiesChanged(network: Network, linkProperties: LinkProperties) {}
    }
    fun registerNetworkCallback(request: NetworkRequest, callback: NetworkCallback) {}
    fun unregisterNetworkCallback(callback: NetworkCallback) {}
}
