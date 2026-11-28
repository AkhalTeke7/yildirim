#!/usr/bin/env python3
"""Source guards for the local-name feature (no Android SDK required).

A pretty hostname is only useful if its A record is actually published, follows
the current IPv4, survives a rename, and never replaces a working IP fallback
with an unregistered name. These checks guard those boundaries across Kotlin,
the manifest, the API registry and both settings surfaces.
"""
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
SRC = ROOT / "app/src/main/java/com/pricealert/dossier"
read = lambda path: (ROOT / path).read_text(encoding="utf-8")

name = read("app/src/main/java/com/pricealert/dossier/remote/RemoteHostname.kt")
advertiser = read("app/src/main/java/com/pricealert/dossier/remote/HostnameAdvertiser.kt")
manager = read("app/src/main/java/com/pricealert/dossier/remote/ServerManager.kt")
store = read("app/src/main/java/com/pricealert/dossier/remote/RemoteStore.kt")
routes = read("app/src/main/java/com/pricealert/dossier/remote/ServerRoutes.kt")
pane = read("app/src/main/java/com/pricealert/dossier/ui/remote/RemoteAccessPane.kt")
viewmodel = read("app/src/main/java/com/pricealert/dossier/ui/remote/RemoteAccessViewModel.kt")
browser = read("app/src/main/assets/remote/js/views/server.js")
manifest = read("app/src/main/AndroidManifest.xml")
gradle = read("app/build.gradle.kts")

assert 'const val DEFAULT = "yildirim"' in name
assert 'const val SUFFIX = ".local"' in name
assert "lowercase(Locale.ROOT)" in name and "MAX_LENGTH" in name
assert "require(name != \"localhost\")" in name
# NsdManager names a service instance, not the A record. Do not regress to a
# service-only advertisement that makes x.local look valid but not resolve.
assert "NsdManager" not in advertiser.split("*/", 1)[-1].split("class HostnameAdvertiser", 1)[-1]
assert "JmDNS.create(InetAddress.getByName(next.address), next.name)" in advertiser
assert "org.jmdns:jmdns:3.5.12" in gradle
assert "android.permission.CHANGE_WIFI_MULTICAST_STATE" in manifest
assert "createMulticastLock" in advertiser and "release()" in advertiser
# The responder answers with the *advertised* address only. Answering with every
# private IPv4 a phone holds (hotspot, USB tether, the carrier's NAT address) made
# a browser try a dead address first, which is why x.local felt slower than the IP.
assert "aResponder.start(next.name, next.port, next.address)" in advertiser
responder = read("app/src/main/java/com/pricealert/dossier/remote/LocalMdnsResponder.kt")
assert "created.reuseAddress = true" in responder and "created.bind(InetSocketAddress(MDNS_PORT))" in responder
assert "joinGroup(InetSocketAddress(group, MDNS_PORT), iface)" in responder
assert "name != hostName" in responder and "qtype != 1 && qtype != 255" in responder
assert "fun start(name: String, port: Int, address: String" in responder
assert "val ipv4 = LocalNetworkAddresses.of(address)" in responder
assert "fun of(address: String): List<Inet4Address>" in responder
# A dual-stack resolver asks AAAA too; silence makes it wait or retry, so the
# phone answers "no such record" authoritatively and the A record is used at once.
assert "if (qtype == 28) return emptyAnswer(query, offset)" in responder
assert "private fun emptyAnswer(" in responder and "// QR + AA" in responder
# Unsolicited announcements carry no question section, and unique records set the
# cache-flush bit so a stale address cannot sit next to the current one.
assert "return header + answers" in responder
assert responder.count("0x80.toByte(), 1") >= 2
assert "waitForAnnounced" in advertiser and "HostnameState.READY" in advertiser
assert "actualHost != RemoteHostname.host(next.name)" in advertiser
assert "@Volatile private var desired" in advertiser
assert "if (desired != next) closeActive()" in advertiser

# Persistence and lifecycle: a rename is not an HTTP restart.
assert 'stringPreferencesKey("server_hostname")' in store
assert "suspend fun setHostname" in store and "hostname: String = RemoteHostname.DEFAULT" in store
assert "configMutex.withLock" in manager
assert "store.setHostname(name)" in manager
assert "restartEngine" not in manager.split("suspend fun setHostname", 1)[1].split("private fun advertiseCurrentAddress", 1)[0]
assert "firstOrNull { !it.ipv6 }" in manager
assert "onLinkPropertiesChanged" in manager
assert "hostnames.stop()" in manager
assert "url = current.ipUrl" in manager
assert 'put("hostnameState"' in manager and 'put("ipUrl"' in manager
assert 'val base = current.ipUrl ?: return null' in manager

# The endpoint is authenticated, validated, registered, and used by the browser.
hostname_route = routes.split('put("hostname")', 1)[1].split('get("qr.png")', 1)[0]
assert "call.require(deps)" in hostname_route
assert "HttpStatusCode.BadRequest" in hostname_route
assert '"/api/remote/hostname", "write"' in read("app/src/main/java/com/pricealert/dossier/remote/RemoteFeatures.kt")
assert "api.put('/api/remote/hostname'" in browser
assert "Save name" in pane and "Save name" in browser
assert "viewModel.applyHostname" in pane and "manager.setHostname" in viewmodel
assert ".teke" in pane and ".teke" in browser
assert "router DNS" not in pane, "the Desktop Mode pane no longer carries the chat-style filler"
assert "ADDRESSES ON THIS DEVICE" not in pane and "ON THIS PHONE · LOOPBACK" not in pane
assert 'status.ipUrl?.takeIf { it != status.url }' in pane, "the direct IP fallback remains available"
assert "location.hostname" in browser and "This phone only" in browser
assert "status?.ipUrl && status.ipUrl !== status.url" in browser

assert "CacheControl, \"no-store\"" in routes
print("OK — local hostname validation, real A-record advertisement, IPv4 refresh, fallback, lifecycle, API and both UIs")
