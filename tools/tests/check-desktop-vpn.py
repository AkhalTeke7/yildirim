#!/usr/bin/env python3
"""Source guards for network selection and pairing lifecycle; not a device test."""
from pathlib import Path
root = Path(__file__).resolve().parents[2] / 'app/src/main/java/com/pricealert/dossier'
network = (root/'remote/LocalNetwork.kt').read_text()
manager = (root/'remote/ServerManager.kt').read_text()
routes = (root/'remote/ServerRoutes.kt').read_text()
vm = (root/'ui/remote/RemoteAccessViewModel.kt').read_text()
bento = (root/'ui/bento/BentoSystemScreens.kt').read_text()
assert 'manager.allNetworks.toList()' in network
assert 'it.transport == TRANSPORT_CELLULAR || it.transport == TRANSPORT_VPN' in network and 'it.interfaceName in excludedInterfaces' in network
assert network.index('hasTransport(NetworkCapabilities.TRANSPORT_VPN)') < network.index('hasTransport(NetworkCapabilities.TRANSPORT_WIFI)')
assert 'return tunnelActive' not in network and 'LocalNetwork.isLocalClient(address)' in routes
assert 'val base = current.ipUrl ?: return null' in manager and 'if (!current.running) return null' in manager
assert 'url = current.ipUrl' in manager and 'url = ipUrl' in manager
assert '.distinctUntilChanged().collect' in vm
assert 'pairingMutex.withLock' in vm and 'manager.refreshNetwork()' not in vm.split('init {', 1)[1].split('fun clearFlash', 1)[0]
assert 'status.error?.let' in bento and 'status.vpnActive' in bento and 'status.ipUrl' in bento
assert 'Android could not start Desktop Mode' in manager
assert 'reportServiceStartFailure' in (root/'remote/ServerService.kt').read_text()
pane = (root/'ui/remote/RemoteAccessPane.kt').read_text()
for screen in (pane, bento):
    assert 'status.loopbackUrl?.let { loopback ->' in screen and 'openPhoneDashboard(context, loopback)' in screen
assert 'if (!current.running) null' in vm and 'manager.auth.ensurePairingCode()' in vm
assert 'NET_CAPABILITY_NOT_VPN' in manager
print('OK — IPv4-only LAN URLs, safe VPN guard, pairing updates and diagnostics')
