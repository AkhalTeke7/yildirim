package com.pricealert.dossier.remote

import android.content.Context
import android.net.wifi.WifiManager
import android.util.Log
import java.net.InetAddress
import java.util.concurrent.Executors
import javax.jmdns.JmDNS
import javax.jmdns.ServiceInfo

/** Whether the local name has actually been advertised, not merely saved. */
enum class HostnameState { STOPPED, REGISTERING, READY, UNAVAILABLE }

data class HostnameAdvertisement(
    val name: String = RemoteHostname.DEFAULT,
    val port: Int = 0,
    val state: HostnameState = HostnameState.STOPPED,
    val error: String? = null,
) {
    val url: String?
        get() = if (state == HostnameState.READY && port > 0) RemoteHostname.url(name, port) else null
}

/**
 * Publishes the chosen A record (`yildirim.local`) and an HTTP DNS-SD service.
 *
 * Android NsdManager is deliberately not used here: its registration API names
 * a *service instance*, not the phone's multicast hostname. It cannot promise
 * that `yildirim.local` resolves. JmDNS owns and probes the actual host record,
 * binds it to the current local IPv4 address, and renegotiates on a new network.
 * The HTTP listener is IPv4, so a link-local/ULA IPv6-only advertisement would
 * be misleading. The address list remains available as the direct-IP fallback.
 *
 * All socket work and blocking announcement waits stay on one serial worker.
 * A generation check prevents a slow, old registration from publishing a URL
 * after a rename, port change or stop. The Wi-Fi multicast lock is held only
 * while an advertisement is active, so Wi-Fi power saving does not drop queries.
 */
class HostnameAdvertiser(
    context: Context,
    private val onChange: (HostnameAdvertisement) -> Unit,
) {
    private val appContext = context.applicationContext
    private val worker = Executors.newSingleThreadExecutor { task ->
        Thread(task, "Yildirim-mDNS").apply { isDaemon = true }
    }
    @Volatile private var desired: Target? = null
    private var active: Publication? = null
    private var multicastLock: WifiManager.MulticastLock? = null
    private var wifiLock: WifiManager.WifiLock? = null
    private val aResponder = LocalMdnsResponder()

    private data class Target(val name: String, val port: Int, val address: String)
    private data class Publication(val target: Target, val dns: JmDNS)

    /** Called only while HTTP is running; [address] is the current local IPv4. */
    fun update(name: String, port: Int, address: String) {
        require(port in RemoteStore.PORT_RANGE)
        val target = Target(RemoteHostname.normalize(name), port, address)
        // Publish intent before queueing: a rename/stop interrupts an in-flight
        // announcement poll instead of waiting behind its full timeout.
        desired = target
        worker.execute { reconcile() }
    }

    fun stop() {
        val name = desired?.name ?: RemoteHostname.DEFAULT
        desired = null
        worker.execute {
            closeActive()
            onChange(HostnameAdvertisement(name = name))
        }
    }

    private fun reconcile() {
        val next = desired
        if (active?.target == next && next != null) return
        closeActive()
        if (next == null) return
        onChange(HostnameAdvertisement(next.name, next.port, HostnameState.REGISTERING))
        try {
            acquireMulticastLock()
            val created = JmDNS.create(InetAddress.getByName(next.address), next.name)
            active = Publication(next, created)
            val service = ServiceInfo.create(
                SERVICE_TYPE, next.name, next.port, 0, 0, "path=/",
            )
            created.registerService(service)
            // registerService is asynchronous. Do not show a working URL while
            // the host/service records are still probing or announcing. The
            // public ServiceInfo interface hides this wait; the impl exposes it.
            var announced = false
            for (attempt in 0 until ANNOUNCE_POLLS) {
                if (desired != next) return
                if ((service as javax.jmdns.impl.ServiceInfoImpl).waitForAnnounced(ANNOUNCE_POLL_MS)) {
                    announced = true
                    break
                }
            }
            if (desired != next) return
            val actualHost = created.hostName.removeSuffix(".").lowercase(java.util.Locale.ROOT)
            when {
                !announced -> {
                    closeActive()
                    fail(next, "The local name did not finish announcing. Refresh to retry; the IP address still works.")
                }
                actualHost != RemoteHostname.host(next.name) -> {
                    closeActive()
                    fail(
                        next,
                        "Another device is already using ${RemoteHostname.host(next.name)}. " +
                            "Choose another name; the IP address still works.",
                    )
                }
                else -> {
                    // Start the explicit A-record fallback only after JmDNS has
                    // finished probing, so it cannot answer JmDNS's own probe and
                    // force a rename. Some Android builds drop JmDNS replies even
                    // while the service announcement reports READY.
                    // Only the address this server is actually reached on is
                    // published: a name that also answers with the hotspot or a
                    // carrier address makes the browser try a dead one first.
                    aResponder.start(next.name, next.port, next.address)
                    onChange(HostnameAdvertisement(next.name, next.port, HostnameState.READY))
                }
            }
        } catch (error: Exception) {
            closeActive()
            if (desired == next) {
                Log.w(TAG, "local-name advertisement failed", error)
                fail(next, "Local-name discovery could not start on this network. The IP address still works.")
            }
        } finally {
            // A rename/stop publishes new intent immediately. When the current
            // poll notices it, release this responder before the queued task runs.
            if (desired != next) closeActive()
        }
    }

    private fun fail(target: Target, message: String) {
        onChange(HostnameAdvertisement(target.name, target.port, HostnameState.UNAVAILABLE, message))
    }

    private fun acquireMulticastLock() {
        if (multicastLock != null) return
        val wifi = appContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
            ?: throw IllegalStateException("Wi-Fi multicast service unavailable")
        val lock = wifi.createMulticastLock("Yildirim.RemoteHostname")
        lock.setReferenceCounted(false)
        lock.acquire()
        multicastLock = lock
        // High-perf Wi-Fi lock keeps the radio out of power-save while the
        // responder is active; multicast lock alone is not enough on some OEMs.
        val wifiLock = wifi.createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "Yildirim.RemoteHostnameWifi")
        wifiLock.setReferenceCounted(false)
        wifiLock.acquire()
        this.wifiLock = wifiLock
    }

    private fun closeActive() {
        aResponder.stop()
        val current = active
        active = null
        runCatching { current?.dns?.close() }
            .onFailure { Log.w(TAG, "local-name shutdown reported an error", it) }
        runCatching { multicastLock?.takeIf { it.isHeld }?.release() }
            .onFailure { Log.w(TAG, "multicast lock release failed", it) }
        multicastLock = null
        runCatching { wifiLock?.takeIf { it.isHeld }?.release() }
        wifiLock = null
    }

    private companion object {
        const val TAG = "Yildirim.Remote"
        const val SERVICE_TYPE = "_http._tcp.local."
        const val ANNOUNCE_POLL_MS = 500L
        const val ANNOUNCE_POLLS = 16
    }
}
