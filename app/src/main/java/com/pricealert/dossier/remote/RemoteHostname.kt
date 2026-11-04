package com.pricealert.dossier.remote

import java.util.Locale

/**
 * The stable, local-network name of this phone.
 *
 * The mDNS responder owns the A record and follows the phone's current IPv4
 * address. The app chooses the host name, not a hard-coded IP: `yildirim`
 * becomes `yildirim.local`. A custom suffix such as `.teke` needs a DNS record on
 * the router (or a hosts entry on each client); an Android app cannot make that
 * suffix resolvable on other devices by itself.
 */
object RemoteHostname {
    const val DEFAULT = "yildirim"
    const val SUFFIX = ".local"
    const val MAX_LENGTH = 63

    /** Accepts `x` or `x.local`, never a URL, port, IP address or arbitrary suffix. */
    fun normalize(raw: String): String {
        val text = raw.trim().lowercase(Locale.ROOT).removeSuffix(".")
        val name = if (text.endsWith(SUFFIX)) text.dropLast(SUFFIX.length) else text
        require(name.isNotEmpty()) { "Enter a local name, for example yildirim" }
        require(name.length <= MAX_LENGTH) { "A local name can contain at most $MAX_LENGTH characters" }
        require(name.all { it in 'a'..'z' || it in '0'..'9' || it == '-' }) {
            "Use English letters, numbers and hyphens only. Enter the name without a port; " +
                "for example x becomes x.local. A .teke name needs router DNS or a client hosts entry."
        }
        require(!name.startsWith('-') && !name.endsWith('-')) {
            "A local name cannot start or end with a hyphen"
        }
        require(name != "localhost") { "localhost is reserved — choose a name such as yildirim" }
        return name
    }

    fun host(raw: String): String = normalize(raw) + SUFFIX

    fun url(raw: String, port: Int): String = "http://${host(raw)}:$port"
}
