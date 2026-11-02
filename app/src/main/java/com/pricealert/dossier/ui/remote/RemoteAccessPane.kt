package com.pricealert.dossier.ui.remote

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Icon
import com.pricealert.dossier.ui.i18n.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pricealert.dossier.remote.HostnameState
import com.pricealert.dossier.remote.LocalNetwork
import com.pricealert.dossier.remote.PairedDevice
import com.pricealert.dossier.remote.PairingCode
import com.pricealert.dossier.remote.RemoteHostname
import com.pricealert.dossier.remote.RemoteStore
import com.pricealert.dossier.remote.ServerState
import com.pricealert.dossier.remote.ServerStatus
import com.pricealert.dossier.ui.components.ButtonVariant
import com.pricealert.dossier.ui.components.DossierButton
import com.pricealert.dossier.ui.components.DossierTextField
import com.pricealert.dossier.ui.components.MonoLabel
import com.pricealert.dossier.ui.components.PulseDot
import com.pricealert.dossier.ui.components.SectionLabel
import com.pricealert.dossier.ui.theme.Dossier
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Settings → Remote Access.
 *
 * The phone becomes the server: this pane starts and stops it, shows the address a
 * browser on the same network has to type, the QR that carries it together with a
 * one-time pairing code, and every device that is allowed in — with a way to take
 * that access away again.
 *
 * It is deliberately explicit about the trust model, because that is the part a
 * user has to understand: the listener is local-network only, pairing is a code
 * shown on this screen, tokens are stored hashed, and revoking a device drops its
 * sockets at once.
 */
@Composable
fun RemoteAccessPane(
    viewModel: RemoteAccessViewModel = androidx.lifecycle.viewmodel.compose.viewModel(),
) {
    val palette = Dossier.colors
    val context = LocalContext.current
    val status by viewModel.status.collectAsState()
    val devices by viewModel.devices.collectAsState()
    val busy by viewModel.busy.collectAsState()
    val flash by viewModel.flash.collectAsState()
    val pairing by viewModel.pairing.collectAsState()
    val qr by viewModel.qr.collectAsState()
    val pairingUrl by viewModel.pairingUrl.collectAsState()
    var port by remember(status.configuredPort) { mutableStateOf(status.configuredPort.toString()) }
    var hostname by remember(status.hostname) { mutableStateOf(status.hostname) }

    LaunchedEffect(Unit) { viewModel.refresh() }
    LaunchedEffect(flash) {
        if (flash != null) {
            kotlinx.coroutines.delay(3_800)
            viewModel.clearFlash()
        }
    }

    fun copy(label: String, value: String) {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        clipboard?.setPrimaryClip(ClipData.newPlainText("Yildirim Remote Access", value))
        viewModel.note("Copied $label")
    }

    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {

        Text(
            "Serve this phone's own dashboard to a browser on the same Wi-Fi. No cloud, " +
                "no tunnel, no account: the listener is local-network only and every " +
                "request needs a token minted by a pairing code shown here.",
            fontFamily = Dossier.fonts.inter,
            fontSize = 12.sp,
            color = palette.muted,
            lineHeight = 18.sp,
        )

        StatusBlock(status)

        status.error?.let { message ->
            Box(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(4.dp))
                    .background(palette.panel2)
                    .border(1.dp, palette.red, RoundedCornerShape(4.dp))
                    .padding(12.dp),
            ) {
                Text(
                    message,
                    fontFamily = Dossier.fonts.jetbrainsMono,
                    fontSize = 10.5.sp,
                    color = palette.red,
                    lineHeight = 16.sp,
                )
            }
        }

        val url = status.url
        if (url != null) {
            CopyRow(
                label = "Dashboard address",
                value = url,
                hint = "${status.clients} browser(s) connected · ${status.requestsServed} requests served",
                onCopy = { copy("the address", url) },
            )
        }

        if (status.running) {
            PairingBlock(
                pairing = pairing,
                qr = qr,
                pairingUrl = pairingUrl,
                busy = busy,
                onNewCode = viewModel::newPairingCode,
                onCopy = { label, value -> copy(label, value) },
            )
        }

        AddressBlock(
            status = status,
            onCopyAddress = { address, addressPort -> copy("the address", address.url(addressPort)) },
            onCopyLoopback = { value -> copy("the address", value) },
        )

        HostnameBlock(
            hostname = hostname,
            status = status,
            busy = busy,
            onHostnameChange = { hostname = it.lowercase(Locale.ROOT).take(RemoteHostname.MAX_LENGTH + RemoteHostname.SUFFIX.length) },
            onApply = { viewModel.applyHostname(hostname) },
            onCopyHosts = { entry -> copy("the .teke hosts entry", entry) },
        )

        PortBlock(
            port = port,
            running = status.running,
            busy = busy,
            onPortChange = { raw -> port = raw.filter { it.isDigit() }.take(5) },
            onApply = { viewModel.applyPort(port) },
        )

        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                MonoLabel(text = "AUTO-START", color = palette.dim)
                Spacer(Modifier.height(3.dp))
                Text(
                    if (status.autoStart) {
                        "Starts whenever the app starts, as a foreground service"
                    } else {
                        "Off — the server only runs while you leave it on"
                    },
                    fontFamily = Dossier.fonts.inter,
                    fontSize = 11.sp,
                    color = palette.muted,
                    lineHeight = 16.sp,
                )
            }
            Spacer(Modifier.width(10.dp))
            DossierButton(
                text = if (status.autoStart) "On" else "Off",
                onClick = { viewModel.setAutoStart(!status.autoStart) },
                variant = if (status.autoStart) ButtonVariant.BONE else ButtonVariant.GHOST,
                enabled = !busy,
            )
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (status.running) {
                DossierButton(
                    text = "Stop server",
                    onClick = viewModel::stop,
                    variant = ButtonVariant.RED,
                    enabled = !busy,
                    leadingIcon = Icons.Filled.Stop,
                    modifier = Modifier.weight(1f),
                )
            } else {
                DossierButton(
                    text = if (status.boundPort > 0) "Restart" else "Start server",
                    onClick = viewModel::start,
                    variant = ButtonVariant.BONE,
                    enabled = !busy,
                    leadingIcon = Icons.Filled.PlayArrow,
                    modifier = Modifier.weight(1f),
                )
            }
            DossierButton(
                text = "Refresh",
                onClick = viewModel::refresh,
                variant = ButtonVariant.GHOST,
                enabled = !busy,
                leadingIcon = Icons.Filled.Refresh,
            )
        }

        DeviceBlock(
            devices = devices,
            sessions = status.clients,
            busy = busy,
            onRevoke = viewModel::revoke,
            onRevokeAll = viewModel::revokeAll,
        )

        flash?.let { message ->
            MonoLabel(text = message.uppercase(Locale.ROOT), color = palette.up)
        }
    }
}

// --------------------------------------------------------------------- sections

@Composable
private fun StatusBlock(status: ServerStatus) {
    val palette = Dossier.colors
    val dot = when {
        status.running -> palette.up
        status.error != null -> palette.red
        else -> palette.dim
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        PulseDot(color = dot)
        Spacer(Modifier.width(8.dp))
        Text(
            when (status.state) {
                ServerState.RUNNING ->
                    "Serving on port ${status.boundPort} · up ${uptime(status.uptimeMs)}"

                ServerState.STARTING -> "Starting the listener…"
                ServerState.FAILED -> "Not serving"
                ServerState.STOPPED -> "Stopped"
            },
            fontFamily = Dossier.fonts.jetbrainsMono,
            fontSize = 11.sp,
            color = palette.bone,
        )
    }
}

@Composable
private fun CopyRow(label: String, value: String, hint: String?, onCopy: () -> Unit) {
    val palette = Dossier.colors
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(4.dp))
            .background(palette.panel2)
            .border(1.dp, palette.line, RoundedCornerShape(4.dp))
            .clickable(onClick = onCopy)
            .padding(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            MonoLabel(text = label.uppercase(Locale.ROOT), color = palette.dim)
            Spacer(Modifier.weight(1f))
            Icon(
                Icons.Filled.ContentCopy,
                contentDescription = "Copy $label",
                tint = palette.muted,
                modifier = Modifier.size(14.dp),
            )
        }
        Spacer(Modifier.height(6.dp))
        Text(
            value,
            fontFamily = Dossier.fonts.jetbrainsMono,
            fontSize = 13.sp,
            color = palette.bone,
        )
        if (hint != null) {
            Spacer(Modifier.height(4.dp))
            Text(
                hint,
                fontFamily = Dossier.fonts.inter,
                fontSize = 10.5.sp,
                color = palette.dim,
            )
        }
    }
}

/** The QR and the code it carries — the only way a browser gets in. */
@Composable
private fun PairingBlock(
    pairing: PairingCode?,
    qr: androidx.compose.ui.graphics.ImageBitmap?,
    pairingUrl: String?,
    busy: Boolean,
    onNewCode: () -> Unit,
    onCopy: (String, String) -> Unit,
) {
    val palette = Dossier.colors
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(4.dp))
            .background(palette.panel2)
            .border(1.dp, palette.line, RoundedCornerShape(4.dp))
            .padding(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        SectionLabel(rune = "𐱅", text = "Pair a browser")
        if (qr != null) {
            Box(
                Modifier
                    .size(184.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(palette.bone)
                    .padding(10.dp),
            ) {
                Image(
                    bitmap = qr,
                    contentDescription = "QR code carrying the dashboard address and pairing code",
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            Spacer(Modifier.height(10.dp))
        }
        val code = pairing?.code
        if (code != null) {
            Text(
                code,
                fontFamily = Dossier.fonts.spaceGrotesk,
                fontSize = 30.sp,
                letterSpacing = 8.sp,
                color = palette.bone,
            )
            Spacer(Modifier.height(4.dp))
            MonoLabel(
                text = "EXPIRES ${stamp(pairing.expiresAt)} · SINGLE USE",
                color = palette.dim,
            )
            Spacer(Modifier.height(10.dp))
        }
        Text(
            "Open the address above in a browser on the same network, then type this " +
                "code — or scan the QR, which carries both. Five wrong attempts burn " +
                "the code; the browser then keeps a token that stays valid until you " +
                "revoke it below.",
            fontFamily = Dossier.fonts.inter,
            fontSize = 11.sp,
            color = palette.muted,
            lineHeight = 17.sp,
        )
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            DossierButton(
                text = "New code",
                onClick = onNewCode,
                variant = ButtonVariant.GHOST,
                enabled = !busy,
            )
            if (pairingUrl != null) {
                DossierButton(
                    text = "Copy link",
                    onClick = { onCopy("the pairing link", pairingUrl) },
                    variant = ButtonVariant.GHOST,
                    enabled = !busy,
                )
            }
        }
    }
}

/**
 * Every LAN address the phone currently has, best first. Cellular is listed too
 * when it is the only network — the guard still refuses anything that is not a
 * local-network peer.
 */
@Composable
private fun AddressBlock(
    status: ServerStatus,
    onCopyAddress: (LocalNetwork.Address, Int) -> Unit,
    onCopyLoopback: (String) -> Unit,
) {
    val palette = Dossier.colors
    val port = if (status.boundPort > 0) status.boundPort else status.configuredPort
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        MonoLabel(text = "ADDRESSES ON THIS DEVICE", color = palette.dim)

        // Always offered first: it works even with no network at all, which is how
        // you tell "the server is down" from "that address is not reachable from
        // here". 127.0.0.1 and not "localhost" — Chrome resolves localhost to ::1
        // first and the listener is IPv4, so localhost can be refused while the
        // server is healthy.
        AddressRow(
            url = LocalNetwork.loopbackUrl(port),
            label = "ON THIS PHONE · LOOPBACK",
            highlighted = true,
            onClick = { onCopyLoopback(LocalNetwork.loopbackUrl(port)) },
        )

        if (status.addresses.isEmpty()) {
            Text(
                "No address another device can reach yet. Put this phone on the same Wi-Fi " +
                    "as the computer, or turn on USB tethering / hotspot — a mobile-data " +
                    "address is never listed, because a carrier IP sits behind NAT and no " +
                    "browser can open it. This list fills in by itself the moment Android " +
                    "brings a network up.",
                fontFamily = Dossier.fonts.inter,
                fontSize = 11.5.sp,
                color = palette.muted,
                lineHeight = 17.sp,
            )
            return@Column
        }

        status.addresses.forEach { address ->
            AddressRow(
                url = address.url(port),
                label = "${address.transport.uppercase(Locale.ROOT)} · ${address.interfaceName}",
                highlighted = address.host == status.address,
                onClick = { onCopyAddress(address, port) },
            )
        }
    }
}

/** One tappable line in the address list: the URL, and the link it belongs to. */
@Composable
private fun AddressRow(url: String, label: String, highlighted: Boolean, onClick: () -> Unit) {
    val palette = Dossier.colors
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(4.dp))
            .clickable { onClick() }
            .padding(vertical = 6.dp, horizontal = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            url,
            fontFamily = Dossier.fonts.jetbrainsMono,
            fontSize = 11.5.sp,
            color = if (highlighted) palette.bone else palette.muted,
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(8.dp))
        MonoLabel(text = label, color = palette.dim)
    }
}

/** A saved name is not a reachable name: show readiness separately from the URL. */
@Composable
private fun HostnameBlock(
    hostname: String,
    status: ServerStatus,
    busy: Boolean,
    onHostnameChange: (String) -> Unit,
    onApply: () -> Unit,
    onCopyHosts: (String) -> Unit,
) {
    val palette = Dossier.colors
    val port = status.boundPort.takeIf { it > 0 } ?: status.configuredPort
    val preview = runCatching { RemoteHostname.url(hostname, port) }.getOrNull()
    val savedHost = runCatching { RemoteHostname.normalize(hostname) }.getOrNull()
    val hostsEntry = status.address?.let { address ->
        savedHost?.let { name -> "$address $name.teke" }
    }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        DossierTextField(
            value = hostname,
            onValueChange = onHostnameChange,
            label = "LOCAL NAME (.LOCAL)",
            placeholder = RemoteHostname.DEFAULT,
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    preview ?: "Use letters, numbers and hyphens; the port is set separately below.",
                    fontFamily = Dossier.fonts.jetbrainsMono,
                    fontSize = 11.sp,
                    color = palette.bone,
                    lineHeight = 16.sp,
                )
                Spacer(Modifier.height(3.dp))
                Text(
                    when (status.hostnameState) {
                        HostnameState.READY -> "Name advertised · follows this phone’s current local IP"
                        HostnameState.REGISTERING -> "Advertising the name on this network…"
                        HostnameState.UNAVAILABLE -> status.hostnameError ?: "Name unavailable — use the IP address"
                        HostnameState.STOPPED -> "Saved here; advertised when the server is running"
                    },
                    fontFamily = Dossier.fonts.inter,
                    fontSize = 10.5.sp,
                    color = if (status.hostnameState == HostnameState.UNAVAILABLE) palette.red else palette.muted,
                    lineHeight = 15.sp,
                )
            }
            Spacer(Modifier.width(10.dp))
            DossierButton(
                text = "Save name",
                onClick = onApply,
                variant = ButtonVariant.GHOST,
                enabled = !busy && savedHost != null,
            )
        }
        Text(
            "Changing the name does not restart the server or remove pairings. Use the same Wi-Fi " +
                "and a browser/OS with mDNS (Bonjour) support; guest-network isolation or a VPN can block it. " +
                "The IP address below remains the fallback.",
            fontFamily = Dossier.fonts.inter,
            fontSize = 10.5.sp,
            color = palette.dim,
            lineHeight = 15.sp,
        )
        Text(
            "Want ${savedHost ?: "yildirim"}.teke? That suffix needs a router DNS record or a hosts entry " +
                "on each computer — the app cannot register it globally. A hosts entry is a snapshot: " +
                "update it when the phone’s IP changes. .local updates automatically.",
            fontFamily = Dossier.fonts.inter,
            fontSize = 10.5.sp,
            color = palette.dim,
            lineHeight = 15.sp,
        )
        if (hostsEntry != null) {
            DossierButton(
                text = "Copy .teke hosts entry",
                onClick = { onCopyHosts(hostsEntry) },
                variant = ButtonVariant.GHOST,
                enabled = !busy,
            )
        }
    }
}

@Composable
private fun PortBlock(
    port: String,
    running: Boolean,
    busy: Boolean,
    onPortChange: (String) -> Unit,
    onApply: () -> Unit,
) {
    val palette = Dossier.colors
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        DossierTextField(
            value = port,
            onValueChange = onPortChange,
            label = "PORT",
            placeholder = RemoteStore.DEFAULT_PORT.toString(),
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                if (running) {
                    "Applying a new port restarts the listener; connected browsers have to reload."
                } else {
                    "Used the next time the server starts. ${RemoteStore.PORT_RANGE.first}–${RemoteStore.PORT_RANGE.last}; " +
                        "a busy port falls back to the next free one."
                },
                fontFamily = Dossier.fonts.inter,
                fontSize = 10.5.sp,
                color = palette.dim,
                lineHeight = 15.sp,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(10.dp))
            DossierButton(
                text = if (running) "Apply & restart" else "Save port",
                onClick = onApply,
                variant = ButtonVariant.GHOST,
                enabled = !busy && port.isNotBlank(),
            )
        }
    }
}

@Composable
private fun DeviceBlock(
    devices: List<PairedDevice>,
    sessions: Int,
    busy: Boolean,
    onRevoke: (PairedDevice) -> Unit,
    onRevokeAll: () -> Unit,
) {
    val palette = Dossier.colors
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            MonoLabel(
                text = "PAIRED DEVICES · ${devices.size}/${RemoteStore.MAX_DEVICES}",
                color = palette.dim,
            )
            Spacer(Modifier.weight(1f))
            MonoLabel(text = "$sessions LIVE", color = if (sessions > 0) palette.up else palette.dim)
        }
        if (devices.isEmpty()) {
            Text(
                "Nothing is paired yet. A browser becomes a device only by redeeming " +
                    "the code above, and its token is stored hashed — never readable, " +
                    "here or on disk.",
                fontFamily = Dossier.fonts.inter,
                fontSize = 11.sp,
                color = palette.muted,
                lineHeight = 17.sp,
            )
            return@Column
        }
        devices.forEach { device ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(4.dp))
                    .background(palette.panel2)
                    .border(1.dp, palette.line, RoundedCornerShape(4.dp))
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        device.name,
                        fontFamily = Dossier.fonts.inter,
                        fontSize = 12.5.sp,
                        color = palette.bone,
                    )
                    Spacer(Modifier.height(3.dp))
                    MonoLabel(
                        text = buildString {
                            if (device.lastAddress.isNotBlank()) append(device.lastAddress).append(" · ")
                            append(
                                if (device.lastSeenAt > 0L) "seen ${stamp(device.lastSeenAt)}"
                                else "never used",
                            )
                            append(" · ").append(device.requests).append(" req")
                        },
                        color = palette.dim,
                    )
                }
                Spacer(Modifier.width(8.dp))
                Box(
                    Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .clickable(enabled = !busy) { onRevoke(device) }
                        .padding(6.dp),
                ) {
                    Icon(
                        Icons.Filled.Delete,
                        contentDescription = "Revoke ${device.name}",
                        tint = palette.red,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
        }
        DossierButton(
            text = "Revoke every device",
            onClick = onRevokeAll,
            variant = ButtonVariant.RED,
            enabled = !busy,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

// ---------------------------------------------------------------------- helpers

private fun uptime(millis: Long): String {
    if (millis <= 0L) return "0s"
    val seconds = millis / 1_000L
    val hours = seconds / 3_600L
    val minutes = (seconds % 3_600L) / 60L
    return when {
        hours > 0L -> "${hours}h ${minutes}m"
        minutes > 0L -> "${minutes}m ${seconds % 60L}s"
        else -> "${seconds}s"
    }
}

private fun stamp(millis: Long): String =
    SimpleDateFormat("HH:mm:ss", Locale.US).format(Date(millis))
