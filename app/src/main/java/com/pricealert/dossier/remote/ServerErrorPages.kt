package com.pricealert.dossier.remote

import com.pricealert.dossier.ui.theme.UiStyle
import java.security.MessageDigest
import java.util.Locale

/**
 * The two error surfaces of the desktop dashboard, filled in and sent as one page.
 *
 * Classic and Bento are separate documents with separate stylesheets, so an error
 * has to pick one before it can be drawn. The browser records its choice in
 * `localStorage` — the key `js/ui-style.js` writes — which a navigation request
 * carries in a `Cookie` header, because a request for a document has no other way
 * of saying who it is. When the cookie says nothing the phone's own [UiStyle]
 * decides, so one person sees the style they chose in the app.
 *
 * Everything on the page is decided here:
 *
 *  - the code and its name, and the copy the reference design defines for it
 *    ([State]);
 *  - the real path that failed and the handset's real state, read from
 *    [ServerDeps] at the moment the status is chosen — the design's sample values
 *    (`req_7c1a · 4f92`, `paired · online`) are placeholders, not copy;
 *  - one request id per failure, so the id in the browser matches the app's log.
 *
 * The markup lives in `assets/remote/error-classic.html` and `error-bento.html`,
 * and every rule in `styles/error-pages.css` comes from the reference pages, so the
 * design stays the specification instead of being re-typed in Kotlin.
 */
internal object ServerErrorPages {

    /** The `localStorage` key `js/ui-style.js` uses; this cookie mirrors it. */
    const val STYLE_COOKIE = "yildirim_ui_style"

    private const val STYLE_MAX_AGE_SECONDS = 60 * 60 * 24 * 365

    /** `?style=` — what the dashboard's own style switch links to. */
    internal const val STYLE_QUERY = "style"

    /** What the dashboard's `fetch` may set when it has no cookie to rely on. */
    internal const val STYLE_HEADER = "x-yildirim-ui-style"

    /**
     * The four codes that get a page of their own.
     *
     * The words are the reference design's, with the two claims the server cannot
     * keep corrected: a pairing code lasts [RemoteStore.DEFAULT_PAIRING_TTL_SECONDS]
     * seconds and the phone's screen says "New code", not "New pairing code". The
     * unauthenticated `/api/status` answer never says a token expired — only that
     * this browser is not paired — so the copy sticks to that.
     */
    enum class State(
        val code: Int,
        val name: String,
        val kicker: String,
        val title: String,
        val lede: String,
        val primary: String,
        val secondary: String,
        val footLeft: String,
        val footRight: String,
        val note: String,
        val helpLabel: String = "",
        val steps: List<String> = emptyList(),
    ) {
        NOT_FOUND(
            404,
            name = "Not found",
            kicker = "Route not found",
            title = "Nothing is served at this path.",
            lede = "The address does not match a route in this build. It may be a link " +
                "from an older version, or a typo in the bar.",
            primary = "Open the dashboard",
            secondary = "Back to markets",
            footLeft = "No route",
            footRight = "No match",
            note = "Your journal, alerts and drawings are untouched.",
        ),
        UNAUTHORISED(
            401,
            name = "Pairing required",
            kicker = "Pairing required",
            title = "Pair this browser.",
            lede = "The desk has no valid token for this browser. Open Desktop mode in the " +
                "phone's Settings, tap “New code”, and type the six digits here.",
            primary = "Enter pairing code",
            secondary = "How pairing works",
            footLeft = "Token",
            footRight = "Missing",
            note = "The code is single-use and lasts five minutes by default. Pairing stores " +
                "a 256-bit token in this browser only.",
            helpLabel = "On the phone",
            steps = listOf(
                "Settings → Desktop mode",
                "Tap “New code”",
                "Type the six digits, then Pair",
            ),
        ),
        SERVER_FAULT(
            500,
            name = "Server fault",
            kicker = "Server fault",
            title = "The request failed.",
            lede = "The server answered with an internal error before it could finish the " +
                "request. Retry the action, then report the request id if it repeats.",
            primary = "Try again",
            secondary = "Open the dashboard",
            footLeft = "Trace",
            footRight = "Failed",
            note = "No data was written. The request id identifies the failed call.",
        ),
        PHONE_UNREACHABLE(
            503,
            name = "Phone unreachable",
            kicker = "Phone unreachable",
            title = "The phone is not answering.",
            lede = "No response from the local server. The desk is running, but the handset " +
                "did not answer before the request timed out.",
            primary = "Try again",
            secondary = "Open the dashboard",
            footLeft = "Handset",
            footRight = "No reply",
            note = "Alerts keep running on the phone while this tab waits.",
            helpLabel = "Check on the phone",
            steps = listOf(
                "Desktop mode shows Serving and the address",
                "The browser must be on the same Wi-Fi or hotspot",
                "The address in the bar must be the phone's IP, not localhost",
            ),
        ),
        ;
    }

    /** Where the two buttons go. Both are server-relative paths. */
    data class Action(
        val primaryHref: String = "/",
        val secondaryHref: String = "/#/markets",
    ) {
        companion object {
            /** Try the same URL again, with the dashboard as the second door. */
            fun retry(path: String): Action = Action(path, "/")
        }
    }

    /**
     * Everything one failure knows about itself. The style is not in here: the
     * template for it is chosen before the report is built, so a report is only ever
     * filled into the document it belongs to.
     */
    data class Report(
        val state: State,
        val path: String,
        val requestId: String,
        val handset: String,
        val action: Action = Action(),
    )

    // ------------------------------------------------------------------ the style

    /**
     * Which of the two documents this browser last chose.
     *
     * Order: an explicit `?style=` (the dashboard's own switch links to it), then the
     * cookie a navigation sends, then the header a fetch may set, then the phone's
     * own [UiStyle]. A request that says nothing gets the phone's style — one person,
     * one choice.
     */
    fun styleFor(query: String?, cookie: String?, header: String?, fallback: UiStyle): UiStyle {
        val candidates = listOf(query, header, cookie)
        for (raw in candidates) {
            when (raw?.trim()?.lowercase(Locale.ROOT)) {
                "bento" -> return UiStyle.BENTO
                "classic" -> return UiStyle.CLASSIC
            }
        }
        return fallback
    }

    /** Reads `yildirim_ui_style` out of a `Cookie` header. */
    fun styleCookieValue(cookieHeader: String?): String? {
        if (cookieHeader.isNullOrBlank()) return null
        return cookieHeader.split(';')
            .asSequence()
            .map { it.trim() }
            .firstOrNull { it.startsWith("$STYLE_COOKIE=") }
            ?.substringAfter('=')
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
    }

    /** `Set-Cookie` value that remembers [style] for the next document request. */
    fun styleCookie(style: UiStyle): String {
        val value = if (style == UiStyle.BENTO) "bento" else "classic"
        return "$STYLE_COOKIE=$value; Path=/; Max-Age=$STYLE_MAX_AGE_SECONDS; SameSite=Strict"
    }

    // ------------------------------------------------------------------ the page

    /**
     * Fills every `@name@` in [template] from [values].
     *
     * One pass, left to right, so a value that itself contains `@` — a path with an
     * `@` in it, a message quoting this syntax — is never expanded a second time. An
     * unknown name stays as written, which makes a typo visible instead of silent.
     */
    internal fun render(template: String, values: Map<String, String>): String {
        val out = StringBuilder(template.length + 512)
        var i = 0
        while (i < template.length) {
            val at = template.indexOf('@', i)
            if (at < 0) {
                out.append(template, i, template.length)
                break
            }
            val end = template.indexOf('@', at + 1)
            val value = if (end < 0) null else values[template.substring(at + 1, end)]
            if (value == null) {
                out.append(template, i, at + 1)   // not a placeholder: keep the '@'
                i = at + 1
            } else {
                out.append(template, i, at).append(value)
                i = end + 1
            }
        }
        return out.toString()
    }

    /**
     * Escapes text for an HTML body or attribute.
     *
     * A path arrives straight off the request line, so this is not decorative: an
     * unescaped `<` would let any URL on the local network decide what the page says.
     */
    internal fun escape(raw: String): String = buildString(raw.length + 8) {
        raw.forEach { c ->
            when (c) {
                '&' -> append("&amp;")
                '<' -> append("&lt;")
                '>' -> append("&gt;")
                '"' -> append("&quot;")
                '\'' -> append("&#39;")
                else -> append(c)
            }
        }
    }

    /**
     * A link target that cannot leave the page's own origin.
     *
     * The two actions are server-relative paths that this file chooses, but one of
     * them is the failed URL itself, so the rule is enforced rather than assumed: no
     * scheme, no `//`, no control characters.
     */
    internal fun safeHref(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return "/"
        val bad = trimmed.startsWith("//") ||
            trimmed.contains("://") ||
            trimmed.any { it.code < 0x20 || it == '\u007f' }
        return escape(if (bad) "/" else trimmed)
    }

    /** The `<ul>` of numbered steps, or nothing when the state has none. */
    private fun stepsHtml(steps: List<String>): String =
        if (steps.isEmpty()) "" else buildString {
            append("<ul>")
            steps.forEach { append("<li>").append(escape(it)).append("</li>") }
            append("</ul>")
        }

    /** The values both templates expect, in one place so a template and a `@name@` agree. */
    private fun valuesFor(report: Report): Map<String, String> {
        val state = report.state
        return mapOf(
            "code" to state.code.toString(),
            "name" to escape(state.name),
            "kicker" to escape(state.kicker),
            "title" to escape(state.title),
            "lede" to escape(state.lede),
            "primary" to escape(state.primary),
            "secondary" to escape(state.secondary),
            "primary_href" to safeHref(report.action.primaryHref),
            "secondary_href" to safeHref(report.action.secondaryHref),
            "path" to escape(report.path.ifBlank { "/" }),
            "request" to escape(report.requestId),
            "handset" to escape(report.handset),
            "note" to escape(state.note),
            "help_label" to escape(state.helpLabel),
            "help_hidden" to if (state.steps.isEmpty()) " hidden" else "",
            "steps" to stepsHtml(state.steps),
            "foot_l" to escape(state.footLeft),
            "foot_r" to escape(state.footRight),
        )
    }

    /** The finished document for [report], from the asset of its style. */
    fun page(template: String, report: Report): String = render(template, valuesFor(report))

    /**
     * One id per failure: a short stamp plus four hex digits of a digest over the
     * path, which is enough to find the matching line in `adb logcat` without being
     * a counter anybody has to persist.
     */
    fun requestId(path: String, now: Long = System.currentTimeMillis()): String {
        val digest = MessageDigest.getInstance("SHA-1").digest("$path|$now".toByteArray())
        val hex = digest.joinToString("") { "%02x".format(it) }
        return "req_%04x · %s".format(now and 0xffff, hex.substring(0, 4))
    }

    /**
     * The handset line under the code.
     *
     * After a failure the page's most useful fact is whether the other end is fine,
     * so it reports the phone's own [ServerStatus] rather than guessing. The server's
     * own error string, when there is one, is the reason it is not running.
     */
    fun handsetLine(running: Boolean, state: String, error: String?, paired: Boolean): String {
        val head = when {
            !paired -> "not paired"
            running -> "paired · online"
            state.isNotBlank() -> "paired · " + state.lowercase(Locale.ROOT)
            else -> "paired · offline"
        }
        return if (error.isNullOrBlank()) head else "$head — ${error.take(60)}"
    }
}
