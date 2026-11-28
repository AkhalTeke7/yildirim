package com.pricealert.dossier.ui.admin

import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * How one announcement reads in a list — shared by the Classic inbox, Bento's
 * inbox and the browser's two inboxes (`js/inbox-format.js` mirrors these rules).
 *
 * The list used to print the message body verbatim, `**bold**` and
 * `[label](url)` included, with a hard `take(160)` that cut words in half. And a
 * Persian message inherited the English screen's direction, so it sat
 * left-aligned with its punctuation on the wrong side. The rules here are the
 * four surfaces' agreement on what a message looks like at a glance:
 *
 *  * one collapsed line of running text, cut on a word boundary;
 *  * a severity a reader understands, in words;
 *  * "how long ago" before "when", with the exact stamp kept as the detail.
 */
object InboxFormat {

    /** Markdown/HTML marks that carry no meaning in a one-line preview. */
    private val IMAGE = Regex("!\\[[^]]*]\\([^)]*\\)")
    private val LINK = Regex("\\[([^]]+)]\\([^)]*\\)")
    private val TAG = Regex("<[^>]+>")
    private val HEADING = Regex("(?m)^\\s{0,3}#{1,6}\\s*")
    private val QUOTE = Regex("(?m)^\\s{0,3}[>|]\\s?")
    private val EMPHASIS = Regex("[*_`~]{1,3}")
    private val SPACES = Regex("\\s+")
    private val TRAILING = Regex("[\\s,.;:،؛\\-]+$")

    /**
     * A message body as one line of running text: pictures dropped, links keep
     * their words, emphasis marks removed, whitespace collapsed, and a cut made
     * on a word boundary with a trailing ellipsis.
     */
    fun excerpt(body: String, limit: Int = 180): String {
        val text = body
            .replace(IMAGE, " ")
            .replace(LINK, "$1")
            .replace(TAG, " ")
            .replace(HEADING, "")
            .replace(QUOTE, "")
            .replace(EMPHASIS, "")
            .replace(SPACES, " ")
            .trim()
        if (text.length <= limit) return text
        val cut = text.lastIndexOf(' ', limit)
        val head = text.substring(0, if (cut > limit / 2) cut else limit).replace(TRAILING, "")
        return "$head…"
    }

    private val RTL = Regex("[\\u0590-\\u05FF\\u0600-\\u06FF\\u0750-\\u077F\\uFB50-\\uFDFF\\uFE70-\\uFEFF]")

    /**
     * True when the *first* strong character is Persian/Arabic/Hebrew.
     * First-strong, not "contains": "iPhone عرض شد" is an English sentence that
     * happens to quote Persian, and must not be flipped because of it.
     */
    fun isRtl(text: String): Boolean {
        val first = text.firstOrNull { it.isLetter() } ?: return false
        return RTL.matches(first.toString())
    }

    /** The admin's level as a word a reader understands. */
    fun levelLabel(level: String): String = when (level.lowercase(Locale.US)) {
        "critical" -> "Critical"
        "warning" -> "Warning"
        else -> "Update"
    }

    /** Whether the level deserves a chip of its own; "info" is the quiet default. */
    fun hasLevel(level: String): Boolean = level.lowercase(Locale.US) != "info"

    /** "just now", "4m ago", "3h ago", "2d ago", then the day it was sent. */
    fun ago(now: Long, publishedAt: Long): String {
        if (publishedAt <= 0L) return ""
        val seconds = ((now / 1000L) - publishedAt).coerceAtLeast(0L)
        return when {
            seconds < 60L -> "just now"
            seconds < 3_600L -> "${seconds / 60L}m ago"
            seconds < 86_400L -> "${seconds / 3_600L}h ago"
            seconds < 7L * 86_400L -> "${seconds / 86_400L}d ago"
            else -> SimpleDateFormat("d MMM", Locale.US).format(Date(publishedAt * 1000L))
        }
    }

    /** The exact stamp, for "2h ago · 14 Nov 10:30". */
    fun stamp(publishedAt: Long): String =
        if (publishedAt <= 0L) "" else
            SimpleDateFormat("d MMM yyyy · HH:mm", Locale.US).format(Date(publishedAt * 1000L))

    /** The meta line under a card: relative first, exact second. */
    fun metaLine(now: Long, publishedAt: Long): String {
        val relative = ago(now, publishedAt)
        val exact = stamp(publishedAt)
        return when {
            relative.isBlank() -> exact
            exact.isBlank() -> relative
            else -> "$relative · $exact"
        }
    }
}

/**
 * Message copy resolves each paragraph's direction from its own first strong
 * character instead of inheriting the English screen's LTR. A Persian paragraph
 * is then right-aligned with its punctuation on the correct side, and an English
 * one is unchanged.
 */
val inboxTextDirection: TextDirection get() = TextDirection.Content

/** The per-message alignment that pairs with [inboxTextDirection]. */
fun inboxTextAlignFor(text: String): TextAlign =
    if (InboxFormat.isRtl(text)) TextAlign.Right else TextAlign.Left
