package com.pricealert.dossier.remote

import android.util.Log
import com.pricealert.dossier.PriceAlertApp
import com.pricealert.dossier.R
import com.pricealert.dossier.ui.theme.UiStyle
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.Application
import io.ktor.server.application.ApplicationCall
import io.ktor.server.application.ApplicationCallPipeline
import io.ktor.server.application.call
import io.ktor.server.application.install
import io.ktor.server.plugins.origin
import io.ktor.server.plugins.statuspages.StatusPages
import io.ktor.server.request.path
import io.ktor.server.request.receiveText
import io.ktor.server.response.respond
import io.ktor.server.response.respondBytes
import io.ktor.server.response.respondText
import io.ktor.server.routing.Route
import io.ktor.server.routing.delete
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.put
import io.ktor.server.routing.route
import io.ktor.server.routing.routing
import io.ktor.server.websocket.WebSockets
import io.ktor.server.websocket.webSocket
import io.ktor.util.pipeline.PipelineContext
import io.ktor.websocket.CloseReason
import io.ktor.websocket.close
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import java.util.Locale
import org.json.JSONArray
import org.json.JSONObject

/**
 * What the routes are allowed to touch: the application graph the Android screens
 * use, and the manager that owns the server itself.
 *
 * There is deliberately no second data layer here — `app.db`, `app.settings`,
 * `app.indicators`, `app.alertEngine`, `app.priceApi`, `app.eventsApi`,
 * `app.aiEngine`, `app.aiChat` and `app.journal` are the same instances the UI
 * holds, so a write from a browser and a write from a finger land in the same
 * place and both interfaces observe the same flows.
 */
class ServerDeps(val app: PriceAlertApp, val manager: ServerManager) {
    val auth: AuthManager get() = manager.auth
    val sockets: WebSocketManager get() = manager.sockets
}

/**
 * Installs the Remote Access application: WebSocket support, JSON error pages,
 * the local-network/rate-limit guard, then every route.
 *
 * Called once per engine start from [LocalServer.buildEngine].
 */
fun Application.remoteModule(deps: ServerDeps) {

    install(WebSockets) {
        // Keeps a background browser tab connected through NAT/proxy idle timers;
        // a dead socket is noticed within ~35 s instead of hanging forever.
        pingPeriodMillis = 25_000L
        timeoutMillis = 35_000L
        maxFrameSize = 2_000_000L
        masking = false
    }

    install(StatusPages) {
        // Only exceptions get a page of their own. Status handlers are deliberately
        // not registered: the routes below answer 401/403/404/429 with their own
        // JSON, and a StatusPages `status(...)` handler would rewrite that body.
        exception<Throwable> { call, cause ->
            if (cause is CancellationException) throw cause
            Log.e("Yildirim.Remote", "request failed: ${call.request.path()}", cause)
            if (call.wantsHtml()) {
                call.errorPage(deps, ServerErrorPages.State.SERVER_FAULT, call.request.path())
            } else {
                call.fail(
                    HttpStatusCode.InternalServerError,
                    cause.message?.take(300) ?: cause::class.java.simpleName,
                )
            }
        }
    }

    // Runs before routing: nothing at all is served to a peer that is not on the
    // local network, nothing is served to a cross-origin browser page, and no
    // address may issue more than its share of requests.
    intercept(ApplicationCallPipeline.Plugins) { guard(deps) }

    routing {
        serverRoutes(deps)
        featureRoutes(deps)
        liveSocket(deps)
        dashboardAssets(deps)
    }
}

// --------------------------------------------------------------------- the guard

private suspend fun PipelineContext<Unit, ApplicationCall>.guard(deps: ServerDeps) {
    // API bodies include account and phone state, so let the UI's short-lived
    // in-memory memo be the only cache; browsers and proxies must not persist them.
    if (call.request.path() == "/api" || call.request.path().startsWith("/api/")) {
        call.response.headers.append(HttpHeaders.CacheControl, "no-store")
    }
    val address = call.request.origin.remoteHost
    // A VPN can block LAN traffic; its presence never makes a public peer local.
    if (!LocalNetwork.isLocalClient(address)) {
        Log.w("Yildirim.Remote", "refused non-local peer $address")
        call.fail(HttpStatusCode.Forbidden, "This server only accepts connections from the local network")
        finish()
        return
    }
    val origin = call.request.headers[HttpHeaders.Origin]
    val host = call.request.headers[HttpHeaders.Host]
    if (origin != null && host != null && !sameOrigin(origin, host)) {
        Log.w("Yildirim.Remote", "refused cross-origin request from $origin")
        call.fail(HttpStatusCode.Forbidden, "Cross-origin requests are not accepted")
        finish()
        return
    }
    if (!deps.auth.allowRequest(address)) {
        call.fail(HttpStatusCode.TooManyRequests, "Too many requests — slow down")
        finish()
        return
    }
    // The request reached the phone, the token in it is fine, and the answer to the
    // question "can anything but this device reach me" is now no: the phone has no
    // address on a shared link, so this is the last request that will arrive from
    // where it came. That means "the handset is out of reach", and a browser asking
    // for a page should be told so in the page's own words.
    if (!deps.manager.status.value.joinable && !isOnThisPhone(address)) {
        val path = call.request.path()
        // Only a *page* is the phone being out of reach. A lost stylesheet, an icon
        // or an API call arriving after Wi-Fi dropped is an ordinary failure, and
        // answering it with a full document would either break the caller or paint
        // the 503 into a page that is already loaded.
        if (call.wantsDocument(path)) {
            // The page is built by the same path that just reported the failure, so
            // it must not be able to take the process down with it: a throw here is
            // the 503 quietly turning into a 500 about a missing template.
            val written = runCatching {
                call.errorPage(deps, ServerErrorPages.State.PHONE_UNREACHABLE, path)
                true
            }.getOrElse { error ->
                Log.e("Yildirim.Remote", "the 503 answer itself failed for $path", error)
                false
            }
            if (!written) {
                // Nothing has been sent yet, so the status goes out without a body
                // rather than with a page that lies about what happened.
                call.response.status(HttpStatusCode.ServiceUnavailable)
            }
            finish()
            return
        }
    }
    val path = call.request.path()
    val directRedirect = directIpRedirectUrl(
        hostHeader = host,
        method = call.request.local.method,
        path = path,
        rawUri = call.request.local.uri,
        wantsDocument = call.wantsDocument(path),
        remoteAddress = address,
        status = deps.manager.status.value,
    )
    if (directRedirect != null) {
        deps.manager.noteRequest()
        call.response.headers.append(HttpHeaders.CacheControl, "no-store")
        call.response.headers.append(HttpHeaders.Location, directRedirect)
        call.respond(HttpStatusCode.Found)
        finish()
        return
    }
    deps.manager.noteRequest()
}

/**
 * Rewrites a top-level browser visit on a `.local` hostname (such as
 * `http://yildirim.local:8080`) into a temporary redirect to the phone's
 * current direct IPv4 URL (`http://192.168.x.y:8080`).
 *
 * mDNS only needs to resolve the name once for the initial navigation; handing
 * the browser off to the direct IP keeps every subsequent ES-module, stylesheet,
 * font, API request and WebSocket frame off `.local` so mDNS re-lookups, IPv6
 * retries and proxy `.local` rules never slow the dashboard down. The response
 * is `302 Found` with `Cache-Control: no-store` so a DHCP IP change tomorrow is
 * picked up automatically on the next visit to `yildirim.local`.
 */
internal fun directIpRedirectUrl(
    hostHeader: String?,
    method: HttpMethod,
    path: String,
    rawUri: String,
    wantsDocument: Boolean,
    remoteAddress: String?,
    status: ServerStatus,
): String? {
    if (method != HttpMethod.Get && method != HttpMethod.Head) return null
    if (!wantsDocument || path == "/ws" || path.startsWith("/ws/")) return null
    val requestHost = hostHeader?.let(::authorityHost)?.lowercase(Locale.ROOT)?.removeSuffix(".")
        ?: return null
    if (requestHost.length <= RemoteHostname.SUFFIX.length || !requestHost.endsWith(RemoteHostname.SUFFIX)) {
        return null
    }
    if (rawUri.contains('\r') || rawUri.contains('\n')) return null
    val port = status.boundPort.takeIf { it > 0 } ?: status.configuredPort
    val targetIp = directTargetIp(remoteAddress, status) ?: return null
    val safeUri = if (rawUri.startsWith("/")) rawUri else "/$rawUri"
    return "http://$targetIp:$port$safeUri"
}

private fun directTargetIp(remoteAddress: String?, status: ServerStatus): String? {
    if (isOnThisPhone(remoteAddress)) return "127.0.0.1"
    val candidates = status.addresses.filter { !it.ipv6 }.map { it.host }
    val peerPrefix = ipv4Slash24(remoteAddress)
    if (peerPrefix != null) {
        candidates.firstOrNull { ipv4Slash24(it) == peerPrefix }?.let { return it }
    }
    return status.address?.takeIf { it.isNotBlank() && !it.contains(':') }
        ?: candidates.firstOrNull()
}

private fun ipv4Slash24(raw: String?): String? {
    val clean = raw?.trim()
        ?.removePrefix("[")
        ?.substringBefore(']')
        ?.substringBefore('%')
        ?.let { if (it.startsWith("::ffff:", ignoreCase = true)) it.substring(7) else it }
        ?: return null
    val parts = clean.split('.')
    if (parts.size != 4 || parts.any { it.toIntOrNull() !in 0..255 }) return null
    return "${parts[0]}.${parts[1]}.${parts[2]}."
}

/**
 * True when the peer is this very device.
 *
 * The dashboard is browsable on the phone itself, and there the loopback address is
 * all that is needed — losing Wi-Fi does not make the phone out of reach of its own
 * browser, and a page saying so would be nonsense.
 */
private fun isOnThisPhone(host: String?): Boolean = runCatching {
    java.net.InetAddress.getByName(host?.trim().orEmpty()).isLoopbackAddress
}.getOrDefault(false)

/**
 * A browser page may only talk to the server it was served from. This is not
 * authentication — every protected route still needs a bearer token — it just
 * stops a random website the user visits from driving the phone's API.
 */
private fun sameOrigin(origin: String, host: String): Boolean {
    val originAuthority = origin.substringAfter("://", "").substringBefore('/').substringBefore('?')
    if (originAuthority.isBlank()) return false
    return authorityHost(originAuthority).equals(authorityHost(host), ignoreCase = true)
}

/** Host without the port, IPv6 brackets included ("[fe80::1]:8080" -> "fe80::1"). */
private fun authorityHost(authority: String): String {
    val trimmed = authority.trim()
    return if (trimmed.startsWith("[")) trimmed.substringBefore(']').removePrefix("[")
    else trimmed.substringBefore(':')
}

// ------------------------------------------------------- server & pairing routes

private fun Route.serverRoutes(deps: ServerDeps) {

    route("/api") {

        /** Reachability probe; says nothing about the app beyond "it is there". */
        get("health") {
            call.json(JSONObject().put("ok", true).put("at", System.currentTimeMillis()))
        }

        /**
         * Server state. The unauthenticated answer is the minimum a browser needs
         * to show the pairing screen; addresses, device counts and uptime need a
         * token.
         */
        get("status") {
            val device = deps.auth.deviceFor(call.bearerToken())
            val status = deps.manager.statusJson()
            val payload = if (device == null) {
                JSONObject()
                    .put("state", status.optString("state"))
                    .put("running", status.optBoolean("running"))
                    .put("authRequired", true)
                    .put("paired", false)
                    .put("server", SERVER_NAME)
                    .put("pairingHint", PAIR_HINT)
            } else {
                status.put("paired", true)
                    .put("device", RemoteJson.device(device))
                    .put("sessions", JSONArray(deps.sockets.clients().map(RemoteJson::client)))
            }
            call.json(payload)
        }

        get("app/info") {
            val device = call.require(deps) ?: return@get
            // appInfoJson() already uses "device" for the handset itself (Build.MODEL);
            // the paired client that asked goes under its own key.
            call.json(deps.manager.appInfoJson().put("client", RemoteJson.device(device)))
        }

        get("features") {
            call.require(deps) ?: return@get
            call.json(
                JSONObject()
                    .put("server", SERVER_NAME)
                    .put("features", RemoteFeatures.json())
                    .put("topics", JSONArray(RemoteSync.TOPICS)),
            )
        }

        route("auth") {
            /** The only way in: a one-time code from the phone, exchanged for a token. */
            post("pair") {
                val body = call.bodyObject()
                val address = call.request.origin.remoteHost
                val code = body.text("code", 16)
                val name = body.text("name", 60).ifBlank { defaultDeviceName(address) }
                val result = deps.auth.redeem(code, name, address)
                when (result) {
                    is PairingResult.Paired -> {
                        deps.sockets.broadcast(
                            "devices.changed",
                            JSONObject().put("devices", deviceArray(deps)),
                            topic = "devices",
                        )
                        call.json(
                            JSONObject()
                                .put("token", result.token)
                                .put("device", RemoteJson.device(result.device))
                                .put("url", deps.manager.status.value.url ?: "")
                                .put("note", "Store this token in this browser; it is shown only once."),
                        )
                    }

                    is PairingResult.Refused -> {
                        val status = when (result.status) {
                            429 -> HttpStatusCode.TooManyRequests
                            410 -> HttpStatusCode.Gone
                            423 -> HttpStatusCode.Locked
                            else -> HttpStatusCode.Unauthorized
                        }
                        call.fail(status, result.message)
                    }
                }
            }

            get("session") {
                val device = call.require(deps) ?: return@get
                call.json(
                    JSONObject()
                        .put("device", RemoteJson.device(device))
                        .put("server", deps.manager.statusJson())
                        .put("clients", deps.sockets.clientCount),
                )
            }

            /** "Forget this browser" — revokes only the token that asked. */
            post("logout") {
                val device = call.require(deps) ?: return@post
                deps.auth.revoke(device.id)
                deps.sockets.disconnectDevice(device.id, "Access revoked")
                deps.sockets.broadcast(
                    "devices.changed",
                    JSONObject().put("devices", deviceArray(deps)),
                    topic = "devices",
                )
                call.ok("This browser is no longer paired")
            }
        }

        /** Paired devices: list, revoke one, revoke all. */
        get("devices") {
            call.require(deps) ?: return@get
            call.json(
                JSONObject()
                    .put("devices", deviceArray(deps))
                    .put("sessions", JSONArray(deps.sockets.clients().map(RemoteJson::client)))
                    .put("maxDevices", RemoteStore.MAX_DEVICES),
            )
        }

        delete("devices/{id}") {
            val device = call.require(deps) ?: return@delete
            val target = call.parameters["id"].orEmpty()
            if (target == device.id) {
                call.fail(HttpStatusCode.BadRequest, "Use POST /api/auth/logout to revoke your own access")
                return@delete
            }
            val removed = deps.auth.revoke(target)
            if (!removed) {
                call.fail(HttpStatusCode.NotFound, "No device with that id")
                return@delete
            }
            deps.sockets.disconnectDevice(target, "Access revoked on the phone")
            deps.sockets.broadcast(
                "devices.changed",
                JSONObject().put("devices", deviceArray(deps)),
                topic = "devices",
            )
            call.ok("Device revoked")
        }

        delete("devices") {
            call.require(deps) ?: return@delete
            deps.auth.revokeAll()
            deps.sockets.closeAll("Every pairing was revoked on the phone")
            call.ok("All devices revoked — this browser included")
        }

        route("remote") {
            /** Rename the mDNS service without restarting HTTP or dropping pairings. */
            put("hostname") {
                call.require(deps) ?: return@put
                val name = try {
                    deps.manager.setHostname(call.bodyObject().text("hostname", 256))
                } catch (error: IllegalArgumentException) {
                    call.fail(HttpStatusCode.BadRequest, error.message ?: "Invalid local name")
                    return@put
                }
                call.ok("Local name saved") {
                    put("hostname", name)
                    put("localHostname", RemoteHostname.host(name))
                    put("status", deps.manager.statusJson())
                }
            }

            /** The same QR the phone shows, for pairing yet another device. */
            get("qr.png") {
                call.require(deps) ?: return@get
                val url = deps.manager.pairingUrl()
                if (url == null) {
                    call.fail(HttpStatusCode.ServiceUnavailable, "No local address available yet")
                    return@get
                }
                val size = call.request.queryParameters["size"]?.toIntOrNull() ?: 512
                val png = QrCode.png(url, size.coerceIn(160, 1024))
                if (png == null) {
                    call.fail(HttpStatusCode.InternalServerError, "QR rendering failed")
                    return@get
                }
                call.respondBytes(png, ContentType.Image.PNG)
            }

            /** Burn the code on screen and mint a new one. */
            post("pairing-code") {
                call.require(deps) ?: return@post
                val code = deps.auth.newPairingCode()
                call.json(
                    JSONObject()
                        .put("code", code.code)
                        .put("expiresAt", code.expiresAt)
                        .put("remainingSeconds", code.remainingSeconds)
                        .put("url", deps.manager.pairingUrl() ?: ""),
                )
            }

            get("pairing-code") {
                call.require(deps) ?: return@get
                val code = deps.auth.ensurePairingCode()
                call.json(
                    JSONObject()
                        .put("code", code.code)
                        .put("expiresAt", code.expiresAt)
                        .put("remainingSeconds", code.remainingSeconds)
                        .put("url", deps.manager.pairingUrl() ?: ""),
                )
            }

            /** A paired browser may shut the server down (it is its own host). */
            post("stop") {
                call.require(deps) ?: return@post
                call.ok("Server stopping")
                deps.manager.requestStop(deps.app)
            }
        }
    }
}

// ------------------------------------------------------------------- live socket

private fun Route.liveSocket(deps: ServerDeps) {
    webSocket("/ws") {
        val address = call.request.origin.remoteHost
        val token = call.request.queryParameters["token"]
            ?: call.request.headers[HttpHeaders.Authorization]?.removePrefix("Bearer ")?.trim()
        val device = deps.auth.deviceFor(token)
        if (device == null) {
            close(CloseReason(CloseReason.Codes.VIOLATED_POLICY, PAIR_HINT))
            return@webSocket
        }
        val client = deps.sockets.register(this, device.id, device.name, address)
        if (client == null) {
            close(CloseReason(CloseReason.Codes.TRY_AGAIN_LATER, "Too many connected browsers"))
            return@webSocket
        }
        deps.auth.touch(device, address)
        try {
            deps.sockets.sendTo(client, "hello", helloPayload(deps, device))
            deps.manager.noteClients()
            deps.sockets.broadcast(
                "clients.changed",
                JSONObject().put("count", deps.sockets.clientCount),
                topic = "server",
            )
            for (frame in incoming) {
                deps.sockets.handleIncoming(client, frame)
            }
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (error: Throwable) {
            Log.w("Yildirim.Remote", "web socket ended with an error", error)
        } finally {
            deps.sockets.unregister(client)
            deps.manager.noteClients()
            deps.sockets.broadcast(
                "clients.changed",
                JSONObject().put("count", deps.sockets.clientCount),
                topic = "server",
            )
        }
    }
}

/** First frame a browser gets: everything it needs to render without a request. */
private suspend fun helloPayload(deps: ServerDeps, device: PairedDevice): JSONObject {
    val settings = runCatching { deps.app.settings.settings.first() }.getOrNull()
    return JSONObject()
        .put("server", deps.manager.statusJson())
        .put("app", deps.manager.appInfoJson())
        .put("device", RemoteJson.device(device))
        .put("settings", settings?.let(RemoteJson::settings) ?: JSONObject.NULL)
        .put("clients", deps.sockets.clientCount)
        .put("topics", JSONArray(RemoteSync.TOPICS))
}

// --------------------------------------------------------------- static assets

/** Font files shipped in `res/font`, served so the dashboard uses the app's faces. */
private val DASHBOARD_FONTS = mapOf(
    "inter.ttf" to R.font.inter_variable,
    "space-grotesk.ttf" to R.font.space_grotesk_variable,
    "jetbrains-mono.ttf" to R.font.jetbrains_mono_variable,
    "orkhon.ttf" to R.font.noto_sans_old_turkic,
    "fraunces.ttf" to R.font.fraunces_variable,
    "vazirmatn.ttf" to R.font.vazirmatn_variable,
)

private fun Route.dashboardAssets(deps: ServerDeps) {

    get("/fonts/{name}") {
        val name = call.parameters["name"].orEmpty()
        val resource = DASHBOARD_FONTS[name]
        if (resource == null) {
            call.fail(HttpStatusCode.NotFound, "No such font")
            return@get
        }
        val bytes = runCatching {
            deps.app.resources.openRawResource(resource).use { it.readBytes() }
        }.getOrNull()
        if (bytes == null) {
            call.fail(HttpStatusCode.InternalServerError, "Font could not be read")
            return@get
        }
        call.respondCachedAsset(bytes, ContentType("font", "ttf"), "public, max-age=86400")
    }

    get("/") { call.serveAsset(deps, "index.html") }

    /**
     * Everything else comes from `assets/remote/`. Paths without an extension fall
     * back to the dashboard shell so a deep link survives a reload; an unknown
     * endpoint under `api` never does, because it has to stay a visible error.
     */
    get("/{path...}") {
        val requested = call.parameters.getAll("path")?.joinToString("/").orEmpty()
        if (requested.startsWith("api/") || requested == "api" || requested.startsWith("ws")) {
            if (call.wantsHtml()) {
                call.errorPage(deps, ServerErrorPages.State.NOT_FOUND, "/$requested")
            } else {
                call.fail(HttpStatusCode.NotFound, "No such endpoint: /$requested")
            }
            return@get
        }
        call.serveAsset(deps, requested)
    }
}

private suspend fun ApplicationCall.respondCachedAsset(
    bytes: ByteArray,
    contentType: ContentType,
    cacheControl: String,
) {
    val etag = assetEntityTag(bytes)
    response.headers.append(HttpHeaders.CacheControl, cacheControl)
    response.headers.append(HttpHeaders.ETag, etag)
    val unchanged = request.headers[HttpHeaders.IfNoneMatch]
        ?.split(',')
        ?.any { candidate ->
            val tag = candidate.trim()
            tag == "*" || tag.removePrefix("W/") == etag
        } == true
    if (unchanged) respond(HttpStatusCode.NotModified)
    else respondBytes(bytes, contentType)
}

private fun assetEntityTag(bytes: ByteArray): String {
    val digest = java.security.MessageDigest.getInstance("SHA-256").digest(bytes)
    val hex = "0123456789abcdef"
    return buildString(digest.size * 2 + 2) {
        append('"')
        digest.forEach { byte ->
            val value = byte.toInt() and 0xff
            append(hex[value ushr 4])
            append(hex[value and 0x0f])
        }
        append('"')
    }
}

private suspend fun ApplicationCall.serveAsset(deps: ServerDeps, relativePath: String) {
    val clean = relativePath
        .trim()
        .removePrefix("/")
        .split('/')
        .filter { it.isNotEmpty() && it != "." && it != ".." }
        .joinToString("/")
        .ifBlank { "index.html" }
    if (clean.contains("..")) {
        fail(HttpStatusCode.BadRequest, "Invalid path")
        return
    }
    val bytes = runCatching {
        deps.app.assets.open("remote/$clean").use { it.readBytes() }
    }.getOrNull()

    if (bytes == null) {
        // A path with no extension ("/markets", "/journal") is a client-side route:
        // serve the shell and let the dashboard's router pick the view.
        if (clean.substringAfterLast('.', "").isEmpty()) {
            val shell = runCatching {
                deps.app.assets.open("remote/index.html").use { it.readBytes() }
            }.getOrNull()
            if (shell != null) {
                respondCachedAsset(shell, ContentType.Text.Html, "no-cache")
                return
            }
        }
        // A page asks for a document and a script asks for data: the Accept header
        // says which, so a browser gets the error surface and `fetch` keeps getting
        // the one JSON shape the dashboard parses.
        if (wantsHtml()) {
            errorPage(deps, ServerErrorPages.State.NOT_FOUND, "/$clean")
        } else {
            fail(HttpStatusCode.NotFound, "Not found: /$clean")
        }
        return
    }

    val cache = if (clean == "index.html") "no-cache" else "public, max-age=60"
    respondCachedAsset(bytes, contentTypeOf(clean), cache)
}

private fun contentTypeOf(path: String): ContentType =
    when (path.substringAfterLast('.', "").lowercase()) {
        "html" -> ContentType.Text.Html
        "css" -> ContentType.Text.CSS
        "js", "mjs" -> ContentType.Application.JavaScript
        "json", "webmanifest" -> ContentType.Application.Json
        "png" -> ContentType.Image.PNG
        "jpg", "jpeg" -> ContentType.Image.JPEG
        "gif" -> ContentType.Image.GIF
        "svg" -> ContentType.Image.SVG
        "ico" -> ContentType("image", "x-icon")
        "ttf", "otf" -> ContentType("font", "ttf")
        "woff", "woff2" -> ContentType("font", "woff2")
        "txt" -> ContentType.Text.Plain
        else -> ContentType.Application.OctetStream
    }

// --------------------------------------------------------------------- plumbing

internal const val SERVER_NAME = "Yildirim Desktop Mode"
internal const val PAIR_HINT =
    "Pair this browser first: open Settings → Desktop Mode on the phone and enter the 6-digit code"

/** Sends [payload] as `application/json`. */
internal suspend fun ApplicationCall.json(
    payload: JSONObject,
    status: HttpStatusCode = HttpStatusCode.OK,
) {
    respondText(payload.toString(), ContentType.Application.Json, status)
}

/** One error shape for the whole API, so the dashboard can show it verbatim. */
internal suspend fun ApplicationCall.fail(status: HttpStatusCode, message: String) {
    json(
        JSONObject()
            .put("error", message)
            .put("status", status.value)
            .put("description", status.description),
        status,
    )
}

/**
 * True when this request is a person asking for a page, rather than a page asking
 * for one of its parts.
 *
 * [wantsHtml] alone is not enough for the guard: a browser that lost Wi-Fi will
 * re-request the stylesheet and the favicon of the page it is showing, and those
 * carry `text/html` in their `Accept` like any navigation. The path is what tells
 * them apart — a document either has no extension (`/`, `/bento.html`, a deep link
 * that the shell answers) or is an `.html` — and an API call never qualifies, no
 * matter what it says it accepts.
 */
internal fun ApplicationCall.wantsDocument(path: String): Boolean {
    if (path == "/api" || path.startsWith("/api/")) return false
    if (!wantsHtml()) return false
    val file = path.substringAfterLast('/')
    val extension = file.substringAfterLast('.', "")
    return extension.isEmpty() || extension.equals("html", ignoreCase = true)
}

/**
 * True when the caller is a browser asking for a document rather than a script or a
 * test asking for data.
 *
 * The dashboard's own `api.js` always sends `Accept: application/json`, which is what
 * keeps a failed API call answering with the JSON shape it parses. A navigation sends
 * `text/html`, and anything that sends no preference at all gets the page, because a
 * message in a browser's address bar is read by a person.
 */
internal fun ApplicationCall.wantsHtml(): Boolean {
    // An upgrade is a socket, never a page.
    if (request.headers[HttpHeaders.Upgrade].equals("websocket", ignoreCase = true)) return false
    val accept = request.headers[HttpHeaders.Accept]?.lowercase(Locale.ROOT) ?: return true
    if (accept.contains("text/html")) return true
    if (accept.contains("application/json")) return false
    return true
}

/**
 * Sends one of the two error surfaces, in the style this browser last chose.
 *
 * The templates are read from `assets/remote/` every time rather than cached: this
 * path only runs after something already went wrong, the files are a few kilobytes,
 * and a stale copy of an error page is exactly the thing that would keep describing
 * a failure that has been fixed. A missing or unreadable asset is not allowed to
 * turn a 404 into a 500 — it falls back to the plain text the old page was.
 */
internal suspend fun ApplicationCall.errorPage(
    deps: ServerDeps,
    state: ServerErrorPages.State,
    path: String,
    action: ServerErrorPages.Action = ServerErrorPages.Action(),
) {
    val wanted = ServerErrorPages.styleFor(
        query = request.queryParameters[ServerErrorPages.STYLE_QUERY],
        cookie = ServerErrorPages.styleCookieValue(request.headers[HttpHeaders.Cookie]),
        header = request.headers[ServerErrorPages.STYLE_HEADER],
        fallback = currentUiStyle(deps),
    )
    val asset = if (wanted == UiStyle.BENTO) "error-bento.html" else "error-classic.html"
    val template = runCatching {
        deps.app.assets.open("remote/$asset").use { it.readBytes() }
    }.getOrNull()

    if (template == null) {
        Log.e("Yildirim.Remote", "error template $asset could not be read")
        (if (state == ServerErrorPages.State.UNAUTHORISED) {
            fail(HttpStatusCode.Unauthorized, PAIR_HINT)
        } else {
            fail(HttpStatusCode.NotFound, "Not found: $path")
        })
        return
    }

    // The page is the last thing this request does, so nothing here may throw: a
    // status read that fails would turn the 404 the reader needs into the 500 they
    // are already looking at.
    val handset = runCatching {
        val current = deps.manager.status.value
        ServerErrorPages.handsetLine(
            running = current.running,
            state = current.state.name,
            error = current.error,
            paired = deps.auth.deviceFor(bearerToken()) != null,
        )
    }.getOrDefault("paired · unknown")

    val report = ServerErrorPages.Report(
        state = state,
        path = path,
        requestId = ServerErrorPages.requestId(path),
        handset = handset,
        action = action,
    )
    val html = ServerErrorPages.page(template.decodeToString(), report)

    response.headers.append(HttpHeaders.CacheControl, "no-store")
    // Remember the choice for the next navigation: the page just told the browser
    // which style it drew, and a reload should not flip back to the phone's default.
    response.headers.append(HttpHeaders.SetCookie, ServerErrorPages.styleCookie(wanted))
    respondBytes(
        html.toByteArray(Charsets.UTF_8),
        ContentType.Text.Html,
        HttpStatusCode.fromValue(state.code),
    )
}

/**
 * The style the phone itself is drawing in.
 *
 * Settings are read once per page rather than observed: an error page is a snapshot
 * of one failure, and the flow's first value is the same one the app has been
 * showing. A failure to read settings is not worth failing the page over.
 */
private suspend fun currentUiStyle(deps: ServerDeps): UiStyle =
    runCatching { deps.app.settings.settings.first().uiStyle }.getOrDefault(UiStyle.BENTO)

/** One success shape for actions that have nothing to return but a message. */
internal suspend fun ApplicationCall.ok(message: String, extra: JSONObject.() -> Unit = {}) {
    json(JSONObject().put("ok", true).put("message", message).apply(extra))
}

/** The request body as JSON; a missing or malformed body becomes an empty object. */
internal suspend fun ApplicationCall.bodyObject(): JSONObject {
    val raw = runCatching { receiveText() }.getOrDefault("")
    if (raw.isBlank()) return JSONObject()
    return runCatching { JSONObject(raw) }.getOrDefault(JSONObject())
}

/** Resolves the caller's bearer token, or answers 401 and returns null. */
internal suspend fun ApplicationCall.require(deps: ServerDeps): PairedDevice? {
    val device = deps.auth.deviceFor(bearerToken())
    if (device == null) {
        // A document request has nowhere to show a JSON body: it gets the pairing
        // page instead, which is what the dashboard would have drawn anyway.
        if (wantsHtml()) {
            errorPage(deps, ServerErrorPages.State.UNAUTHORISED, request.path())
        } else {
            fail(HttpStatusCode.Unauthorized, PAIR_HINT)
        }
        return null
    }
    deps.auth.touch(device, request.origin.remoteHost)
    return device
}

/** Token from `Authorization: Bearer …`, `X-Yildirim-Token` or `?token=` (WebSockets). */
internal fun ApplicationCall.bearerToken(): String? {
    val header = request.headers[HttpHeaders.Authorization]?.trim()
    if (!header.isNullOrBlank()) {
        if (header.startsWith("Bearer ", ignoreCase = true)) return header.substring(7).trim()
        if (header.length >= 32 && !header.contains(' ')) return header
    }
    request.headers["X-Yildirim-Token"]?.trim()?.takeIf { it.isNotEmpty() }?.let { return it }
    return request.queryParameters["token"]?.trim()?.takeIf { it.isNotEmpty() }
}

internal fun ApplicationCall.query(name: String): String? =
    request.queryParameters[name]?.trim()?.takeIf { it.isNotEmpty() }

// ------------------------------------------------------------------- validation

/** Maximum lengths the API accepts; everything longer is cut before it is stored. */
internal object Limits {
    const val NAME = 60
    const val NOTE = 500
    const val TEXT = 4_000
    const val LONG_TEXT = 20_000
    const val CODE = 400_000
    const val PROMPT = 8_000
    const val ITEMS = 400

    /** One base64 journal image, or an AI-attached PDF (3 MB of bytes ≈ 4.2 M of base64). */
    const val IMAGE = 6_000_000

    /** A whole journal backup, images included. */
    const val BACKUP = 24_000_000
}

internal fun JSONObject.text(key: String, max: Int, fallback: String = ""): String {
    val value = if (isNull(key)) "" else optString(key, fallback)
    return value.trim().take(max)
}

internal fun JSONObject.rawText(key: String, max: Int, fallback: String = ""): String {
    val value = if (isNull(key)) "" else optString(key, fallback)
    return value.take(max)
}

internal fun JSONObject.int(key: String, range: IntRange, fallback: Int): Int {
    val parsed = when (val raw = opt(key)) {
        is Number -> raw.toInt()
        is String -> raw.trim().toIntOrNull()
        else -> null
    }
    return (parsed ?: fallback).coerceIn(range.first, range.last)
}

internal fun JSONObject.bool(key: String, fallback: Boolean): Boolean = when (val raw = opt(key)) {
    is Boolean -> raw
    is Number -> raw.toInt() != 0
    is String -> raw.trim().equals("true", ignoreCase = true) || raw.trim() == "1"
    else -> fallback
}

internal fun JSONObject.double(key: String, fallback: Double): Double = when (val raw = opt(key)) {
    is Number -> raw.toDouble()
    is String -> normalizeNumberLoose(raw).toDoubleOrNull()
    else -> null
} ?: fallback

/** Same digit/separator normalisation the alert form uses, without the app import. */
private fun normalizeNumberLoose(raw: String): String = raw
    .map { ch ->
        when (ch) {
            in '۰'..'۹' -> ('0' + (ch - '۰'))
            in '٠'..'٩' -> ('0' + (ch - '٠'))
            '٫' -> '.'
            ',', '٬', ' ' -> ""
            else -> ch
        }
    }
    .joinToString("")

internal fun JSONObject.stringList(key: String, maxItems: Int, maxChars: Int): List<String> {
    val array = optJSONArray(key) ?: return emptyList()
    return (0 until minOf(array.length(), maxItems))
        .mapNotNull { index -> array.optString(index)?.trim()?.take(maxChars)?.takeIf(String::isNotBlank) }
}

/** `{"a":1}` style object -> `Map<String,String>`, the shape indicator inputs use. */
internal fun JSONObject.stringMap(key: String, maxEntries: Int): Map<String, String> {
    val source = optJSONObject(key) ?: return emptyMap()
    val out = LinkedHashMap<String, String>()
    val keys = source.keys()
    while (keys.hasNext() && out.size < maxEntries) {
        val name = keys.next()
        out[name.take(64)] = source.optString(name).take(200)
    }
    return out
}

internal suspend fun deviceArray(deps: ServerDeps): JSONArray =
    JSONArray(deps.auth.devices().map(RemoteJson::device))

internal fun defaultDeviceName(address: String): String {
    val tail = address.substringAfterLast('.', address).take(12)
    return if (tail.isBlank() || tail == address) "Browser" else "Browser · $tail"
}

