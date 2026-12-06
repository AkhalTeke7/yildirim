package com.pricealert.dossier.ui.remote

import android.app.Application
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.pricealert.dossier.PriceAlertApp
import com.pricealert.dossier.remote.PairedDevice
import com.pricealert.dossier.remote.PairingCode
import com.pricealert.dossier.remote.QrCode
import com.pricealert.dossier.remote.RemoteHostname
import com.pricealert.dossier.remote.RemoteStore
import com.pricealert.dossier.remote.ServerStatus
import com.pricealert.dossier.remote.StartOutcome
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The Remote Access pane's state.
 *
 * It owns no server logic: everything is [com.pricealert.dossier.remote.ServerManager],
 * the same object the foreground service drives. This class only translates taps
 * into manager calls and manager state into something Compose can draw, which is
 * why the pane and the notification can never disagree about what is running.
 */
class RemoteAccessViewModel(app: Application) : AndroidViewModel(app) {

    private val container = app as PriceAlertApp
    private val manager get() = container.server

    val status: StateFlow<ServerStatus> = manager.status

    /** Paired devices, live: a revocation from a browser lands here too. */
    val devices: StateFlow<List<PairedDevice>> = manager.store.pairedDevices
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    private val _busy = MutableStateFlow(false)
    val busy = _busy.asStateFlow()

    private val _flash = MutableStateFlow<String?>(null)
    val flash = _flash.asStateFlow()

    private val _pairing = MutableStateFlow<PairingCode?>(null)
    val pairing = _pairing.asStateFlow()

    private val _pairingUrl = MutableStateFlow<String?>(null)
    val pairingUrl = _pairingUrl.asStateFlow()

    private val _qr = MutableStateFlow<ImageBitmap?>(null)
    val qr = _qr.asStateFlow()

    private val pairingMutex = Mutex()

    init {
        refresh()
        // A status update (client count, hostname or request count) must not
        // trigger another network refresh or an unbounded QR-generation loop.
        viewModelScope.launch {
            manager.status.map { it.running to it.ipUrl }.distinctUntilChanged().collect { (running, _) ->
                if (running && _flash.value == "Asking Android to start the server…") {
                    _flash.value = null
                }
                updatePairing()
            }
        }
    }

    fun clearFlash() { _flash.value = null }

    /** Message line under the pane; the Compose side clears it after a few seconds. */
    fun note(message: String) { _flash.value = message }

    private suspend fun updatePairing(rotate: Boolean = false) = pairingMutex.withLock {
        val current = manager.status.value
        val code = if (!current.running) null else try {
            if (rotate) manager.auth.newPairingCode() else manager.auth.ensurePairingCode()
        } catch (_: java.io.IOException) {
            note("Could not read pairing settings")
            null
        }
        // A browser on this phone can redeem the code over loopback without Wi-Fi.
        // Only generate something to share (link / QR) when another device can use it.
        val url = current.ipUrl?.let { base -> code?.let { "$base/#pair=${it.code}" } }
        _pairing.value = code
        _pairingUrl.value = url
        renderQr(url)
        if (rotate && code != null) note("Pairing code ${code.code} — it is single use")
        if (rotate && !current.running) note("Start Desktop Mode before pairing")
    }

    fun refresh() = viewModelScope.launch {
        runCatching { manager.refreshConfiguration() }
            .onFailure { note("Could not read Desktop Mode settings") }
        manager.refreshNetwork()
        updatePairing()
    }

    fun newPairingCode() = viewModelScope.launch {
        _busy.value = true
        try {
            updatePairing(rotate = true)
        } finally {
            _busy.value = false
        }
    }

    /**
     * Asks Android to run the server in a foreground service. Whether that is
     * allowed right now is the OS's decision, and the answer arrives through
     * [status] — the pane never assumes a socket is open because a button was tapped.
     */
    fun start() = viewModelScope.launch {
        _busy.value = true
        try {
            manager.refreshNetwork()
            manager.requestStart(getApplication())
            _flash.value = "Asking Android to start the server…"
        } finally {
            _busy.value = false
        }
    }

    fun stop() = viewModelScope.launch {
        _busy.value = true
        try {
            manager.requestStop(getApplication())
            _flash.value = "Stopping the server"
        } finally {
            _busy.value = false
        }
    }

    /**
     * Stores a new port. While the server is running it restarts the engine on
     * that port (the service stays up, so the notification follows); otherwise the
     * value is simply what the next start will use.
     */
    fun applyPort(raw: String) = viewModelScope.launch {
        val port = raw.trim().toIntOrNull()
        if (port == null || port !in RemoteStore.PORT_RANGE) {
            _flash.value =
                "Port must be a number between ${RemoteStore.PORT_RANGE.first} and ${RemoteStore.PORT_RANGE.last}"
            return@launch
        }
        _busy.value = true
        try {
            if (manager.status.value.running) {
                val outcome = manager.restartEngine(port)
                _flash.value = when (outcome) {
                    is StartOutcome.Started ->
                        outcome.url?.let { "Serving on $it" } ?: "Serving on port ${outcome.port}"

                    is StartOutcome.Failed -> outcome.message
                }
            } else {
                manager.store.setPort(port)
                manager.refreshNetwork()
                _flash.value = "Port $port saved — start the server to use it"
            }
        } finally {
            _busy.value = false
        }
    }

    /** Renames the mDNS advertisement without restarting the HTTP listener. */
    fun applyHostname(raw: String) = viewModelScope.launch {
        _busy.value = true
        try {
            val name = manager.setHostname(raw)
            val port = manager.status.value.boundPort.takeIf { it > 0 }
                ?: manager.status.value.configuredPort
            _flash.value = "Saved ${RemoteHostname.url(name, port)} — Android is updating the local name"
        } catch (error: IllegalArgumentException) {
            _flash.value = error.message ?: "Enter a valid local name"
        } finally {
            _busy.value = false
        }
    }

    fun setAutoStart(enabled: Boolean) {
        manager.setAutoStart(enabled)
        _flash.value = if (enabled) {
            "Auto-start enabled — starting the server and restoring it after reboot"
        } else {
            "Auto-start is off — the server only runs when you start it"
        }
    }

    /** Revokes one pairing and drops its sockets immediately. */
    fun revoke(device: PairedDevice) = viewModelScope.launch {
        _busy.value = true
        try {
            val removed = manager.auth.revoke(device.id)
            if (removed) manager.sockets.disconnectDevice(device.id, "Access revoked on the phone")
            manager.publishStatus()
            _flash.value = if (removed) "'${device.name}' can no longer connect" else "That device was already gone"
        } finally {
            _busy.value = false
        }
    }

    /** Revokes every pairing, including the browser that asked for it. */
    fun revokeAll() = viewModelScope.launch {
        _busy.value = true
        try {
            manager.auth.revokeAll()
            manager.sockets.closeAll("Every pairing was revoked on the phone")
            manager.publishStatus()
            _flash.value = "All pairings revoked"
        } finally {
            _busy.value = false
        }
    }

    private suspend fun renderQr(url: String?) {
        if (url.isNullOrBlank()) {
            _qr.value = null
            return
        }
        _qr.value = withContext(Dispatchers.Default) {
            QrCode.bitmap(url, QR_SIZE_PX)?.asImageBitmap()
        }
    }

    private companion object {
        /** Rendered at 4x the display size so it stays crisp on dense screens. */
        const val QR_SIZE_PX = 640
    }
}
