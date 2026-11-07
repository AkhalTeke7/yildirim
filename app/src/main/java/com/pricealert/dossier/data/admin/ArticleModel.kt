package com.pricealert.dossier.data.admin

import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

/**
 * A server-authored article, rendered inside the inbox sheet.
 *
 * The admin panel decides the whole body: an ordered list of typed [Block]s, an
 * optional hero, a lead, CTAs and a few display options. Nothing here is HTML —
 * the app only ever draws the block types it knows, so a message can be rich
 * without giving the server a way to run code or inject markup.
 *
 * Parsing is deliberately forgiving in one direction only: anything unreadable is
 * dropped, never thrown. A message written for a newer build than this one must
 * still open, showing the blocks it can understand. [parseArticle] is the single
 * entry point and it never fails.
 */
data class Article(
    /** Schema version the server wrote. Kept so a future format can be branched on. */
    val version: Int = 1,
    val lang: String = "",
    /** `rtl`, `ltr` or `auto` (empty). */
    val dir: String = "",
    val category: Category? = null,
    val readMinutes: Int = 0,
    val author: Author? = null,
    val hero: Hero? = null,
    val lead: String = "",
    val blocks: List<Block> = emptyList(),
    val cta: List<Cta> = emptyList(),
    val options: Options = Options(),
) {
    /** True when there is nothing worth opening a sheet for. */
    val isEmpty: Boolean
        get() = blocks.isEmpty() && lead.isBlank() && hero == null

    data class Category(val label: String = "", val tone: String = "")

    data class Author(val name: String = "", val avatarUrl: String = "")

    /**
     * The picture at the top. `style = "image"` draws [imageUrl]; `"banner"` skips
     * the picture and paints a colour band instead, which is what a `critical`
     * message gets so it reads as urgent before a single word is read.
     */
    data class Hero(
        val imageUrl: String = "",
        val caption: String = "",
        val aspect: String = "",
        val fit: String = "",
        val style: String = "image",
    )

    data class Cta(
        val label: String = "",
        val action: Action = Action.None,
        val style: String = "primary",
    )

    /**
     * What a button does. [None] is a type this build does not know — the button is
     * dropped rather than shown dead, so a newer server cannot leave a control that
     * does nothing.
     */
    sealed interface Action {
        data class Url(val url: String) : Action
        data class Route(val route: String) : Action
        data object Update : Action
        data object Dismiss : Action
        data object None : Action
    }

    data class Options(
        val ctaSticky: Boolean = true,
        val showShare: Boolean = true,
        val showReadTime: Boolean = true,
        /** `auto`, `dark` or `light`. */
        val theme: String = "auto",
        /** A hex colour the server would like to accent with, or null. */
        val accent: String? = null,
        val expiresAt: Long? = null,
    )
}

/** One piece of an article body. Unknown types never reach the renderer. */
sealed interface Block {
    data class Heading(val text: String, val level: Int = 2) : Block
    data class Paragraph(val text: String) : Block
    data class Bullets(val style: String, val items: List<String>) : Block
    data class Image(
        val url: String,
        val caption: String,
        val aspect: String,
        val fit: String,
        val link: String,
    ) : Block
    data class Gallery(val images: List<GalleryImage>) : Block
    data class Callout(val tone: String, val title: String, val text: String) : Block
    data class Quote(val text: String, val by: String) : Block
    data class Stats(val items: List<Stat>) : Block
    data class LinkCard(val title: String, val subtitle: String, val url: String, val iconUrl: String) : Block
    data class Button(val label: String, val action: Article.Action, val style: String) : Block
    data object Divider : Block
    data class Spacer(val size: String) : Block
    data class Code(val text: String) : Block

    data class GalleryImage(val url: String, val caption: String)
    data class Stat(val value: String, val label: String, val tone: String)
}

object ArticleParser {
    /** Hard caps. A runaway payload must not be able to stall the UI thread. */
    const val MAX_BLOCKS = 100
    const val MAX_TEXT = 20_000
    const val MAX_IMAGES = 24
    private const val MAX_BLOCK_TEXT = 4_000

    /**
     * Parse the raw `article` blob off a sync payload.
     *
     * Returns null for an absent, empty or unparseable blob — the caller then
     * falls back to a simple sheet built from the message itself, which is what
     * every message predating this feature will do.
     */
    fun parseArticle(raw: String?): Article? {
        if (raw.isNullOrBlank()) return null
        return runCatching { parse(JSONObject(raw)) }.getOrNull()?.takeIf { !it.isEmpty }
    }

    private fun parse(o: JSONObject): Article {
        val blocks = parseBlocks(o.optJSONArray("blocks"))
        return Article(
            version = o.optInt("v", 1),
            lang = o.optString("lang").take(12),
            dir = o.optString("dir").lowercase(Locale.ROOT).let { if (it == "rtl" || it == "ltr") it else "" },
            category = o.optJSONObject("category")?.let {
                Article.Category(
                    label = it.optString("label").clip(64),
                    tone = it.optString("tone").take(16),
                )
            }?.takeIf { it.label.isNotBlank() },
            readMinutes = o.optInt("readMinutes", 0).coerceIn(0, 240),
            author = o.optJSONObject("author")?.let {
                Article.Author(
                    name = it.optString("name").clip(80),
                    avatarUrl = AdminImages.absolute(it.optString("avatarUrl")),
                )
            }?.takeIf { it.name.isNotBlank() || it.avatarUrl.isNotBlank() },
            hero = o.optJSONObject("hero")?.let(::parseHero),
            lead = o.optString("lead").clip(MAX_TEXT),
            blocks = blocks,
            cta = parseCtas(o.optJSONArray("cta")),
            options = o.optJSONObject("options")?.let(::parseOptions) ?: Article.Options(),
        )
    }

    private fun parseHero(o: JSONObject): Article.Hero? {
        val image = AdminImages.absolute(o.optString("imageUrl"))
        val style = o.optString("style", "image").lowercase(Locale.ROOT)
        if (image.isBlank() && style != "banner") return null
        return Article.Hero(
            imageUrl = image,
            caption = o.optString("caption").clip(200),
            aspect = normaliseAspect(o.optString("aspect")),
            fit = if (o.optString("fit") == "contain") "contain" else "cover",
            style = if (style == "banner") "banner" else "image",
        )
    }

    private fun parseOptions(o: JSONObject): Article.Options = Article.Options(
        ctaSticky = o.optBoolean("ctaSticky", true),
        showShare = o.optBoolean("showShare", true),
        showReadTime = o.optBoolean("showReadTime", true),
        theme = o.optString("theme", "auto").lowercase(Locale.ROOT)
            .let { if (it == "dark" || it == "light") it else "auto" },
        accent = o.optString("accent").takeIf { it.isNotBlank() && ServerColor.isUsable(it) }?.let(ServerColor::canonical),
        expiresAt = o.optLong("expiresAt", 0L).takeIf { it > 0L },
    )

    private fun parseCtas(array: JSONArray?): List<Article.Cta> {
        if (array == null) return emptyList()
        // At most two: the spec allows exactly two, and a third would push the
        // sticky bar past what a phone can show without wrapping.
        return (0 until minOf(array.length(), 2)).mapNotNull { index ->
            val o = array.optJSONObject(index) ?: return@mapNotNull null
            val action = parseAction(o.optJSONObject("action"))
            if (action is Article.Action.None) return@mapNotNull null
            val label = o.optString("label").clip(40)
            if (label.isBlank()) return@mapNotNull null
            Article.Cta(label = label, action = action, style = styleOf(o.optString("style")))
        }
    }

    private fun parseBlocks(array: JSONArray?): List<Block> {
        if (array == null) return emptyList()
        val out = ArrayList<Block>(minOf(array.length(), ArticleParser.MAX_BLOCKS))
        var budget = ArticleParser.MAX_TEXT
        for (index in 0 until array.length()) {
            if (out.size >= ArticleParser.MAX_BLOCKS || budget <= 0) break
            val o = array.optJSONObject(index) ?: continue
            val block = runCatching { parseBlock(o) }.getOrNull() ?: continue
            budget -= textLength(block)
            out += block
        }
        return out
    }

    private fun parseBlock(o: JSONObject): Block? = when (o.optString("type").lowercase(Locale.ROOT)) {
        "heading" -> {
            val text = o.optString("text").clip(MAX_BLOCK_TEXT)
            if (text.isBlank()) null else Block.Heading(text, o.optInt("level", 2).coerceIn(2, 3))
        }
        "paragraph" -> o.optString("text").clip(MAX_BLOCK_TEXT).takeIf { it.isNotBlank() }?.let(Block::Paragraph)
        "list" -> {
            val items = o.optJSONArray("items")?.let { array ->
                (0 until minOf(array.length(), 50)).mapNotNull { i ->
                    array.optString(i).clip(MAX_BLOCK_TEXT).takeIf { it.isNotBlank() }
                }
            }.orEmpty()
            if (items.isEmpty()) null else {
                Block.Bullets(if (o.optString("style") == "number") "number" else "bullet", items)
            }
        }
        "image" -> {
            val url = AdminImages.absolute(o.optString("url"))
            if (url.isBlank()) null else Block.Image(
                url = url,
                caption = o.optString("caption").clip(200),
                aspect = normaliseAspect(o.optString("aspect")),
                fit = if (o.optString("fit") == "contain") "contain" else "cover",
                link = httpsOrEmpty(o.optString("link")),
            )
        }
        "gallery" -> {
            val images = o.optJSONArray("images")?.let { array ->
                (0 until minOf(array.length(), ArticleParser.MAX_IMAGES)).mapNotNull { i ->
                    val image = array.optJSONObject(i) ?: return@mapNotNull null
                    val url = AdminImages.absolute(image.optString("url"))
                    if (url.isBlank()) null else Block.GalleryImage(url, image.optString("caption").clip(200))
                }
            }.orEmpty()
            if (images.isEmpty()) null else Block.Gallery(images)
        }
        "callout" -> {
            val text = o.optString("text").clip(MAX_BLOCK_TEXT)
            val title = o.optString("title").clip(80)
            if (text.isBlank() && title.isBlank()) null else {
                Block.Callout(toneOf(o.optString("tone")), title, text)
            }
        }
        "quote" -> {
            val text = o.optString("text").clip(MAX_BLOCK_TEXT)
            if (text.isBlank()) null else Block.Quote(text, o.optString("by").clip(80))
        }
        "stats" -> {
            val items = o.optJSONArray("items")?.let { array ->
                (0 until minOf(array.length(), 6)).mapNotNull { i ->
                    val stat = array.optJSONObject(i) ?: return@mapNotNull null
                    val value = stat.optString("value").clip(24)
                    val label = stat.optString("label").clip(40)
                    if (value.isBlank() && label.isBlank()) null else {
                        Block.Stat(value, label, toneOf(stat.optString("tone")))
                    }
                }
            }.orEmpty()
            if (items.isEmpty()) null else Block.Stats(items)
        }
        "linkcard" -> {
            val url = httpsOrEmpty(o.optString("url"))
            val title = o.optString("title").clip(120)
            if (url.isBlank() || title.isBlank()) null else Block.LinkCard(
                title = title,
                subtitle = o.optString("subtitle").clip(200),
                url = url,
                iconUrl = AdminImages.absolute(o.optString("iconUrl")),
            )
        }
        "button" -> {
            val label = o.optString("label").clip(40)
            val action = parseAction(o.optJSONObject("action"))
            if (label.isBlank() || action is Article.Action.None) null else {
                Block.Button(label, action, styleOf(o.optString("style")))
            }
        }
        "divider" -> Block.Divider
        "spacer" -> Block.Spacer(o.optString("size").lowercase(Locale.ROOT).let {
            if (it == "s" || it == "l") it else "m"
        })
        "code" -> o.optString("text").clip(MAX_BLOCK_TEXT).takeIf { it.isNotBlank() }?.let(Block::Code)
        // Forward compatibility: a block this build does not know is skipped, not
        // rendered as an error and never a reason to reject the article.
        else -> null
    }

    private fun parseAction(o: JSONObject?): Article.Action {
        if (o == null) return Article.Action.None
        return when (o.optString("type").lowercase(Locale.ROOT)) {
            "url" -> httpsOrEmpty(o.optString("url")).takeIf { it.isNotBlank() }
                ?.let(Article.Action::Url) ?: Article.Action.None
            "route" -> serverRouteOrNull(o.optString("route"))?.let(Article.Action::Route) ?: Article.Action.None
            "update" -> Article.Action.Update
            "dismiss" -> Article.Action.Dismiss
            else -> Article.Action.None
        }
    }

    private fun textLength(block: Block): Int = when (block) {
        is Block.Heading -> block.text.length
        is Block.Paragraph -> block.text.length
        is Block.Bullets -> block.items.sumOf { it.length }
        is Block.Quote -> block.text.length
        is Block.Callout -> block.text.length + block.title.length
        is Block.Code -> block.text.length
        is Block.Image -> block.caption.length
        is Block.Gallery -> block.images.sumOf { it.caption.length }
        is Block.Stats -> block.items.sumOf { it.value.length + it.label.length }
        is Block.LinkCard -> block.title.length + block.subtitle.length
        is Block.Button -> block.label.length
        else -> 0
    }

    /** `16:9` -> `16:9`; anything malformed falls back to empty (renderer decides). */
    private fun normaliseAspect(raw: String): String {
        val match = Regex("^\\s*(\\d{1,2})\\s*[:/x]\\s*(\\d{1,2})\\s*$").find(raw) ?: return ""
        val w = match.groupValues[1].toIntOrNull() ?: return ""
        val h = match.groupValues[2].toIntOrNull() ?: return ""
        if (w <= 0 || h <= 0) return ""
        return "$w:$h"
    }

    private fun toneOf(raw: String): String = raw.lowercase(Locale.ROOT)
        .let { if (it in setOf("info", "warning", "critical", "success")) it else "info" }

    private fun styleOf(raw: String): String = raw.lowercase(Locale.ROOT)
        .let { if (it in setOf("primary", "secondary", "ghost")) it else "primary" }

    /**
     * A page this build can actually navigate to.
     *
     * The whitelist is the set of `composable(...)` destinations the nav host
     * really declares — `markets`, `alerts`, `journal`, `inbox`, `news`,
     * `sessions`, `checklist`, `ai`, `settings`, `feedback`. A route the server
     * invents would be a button that closes the sheet and does nothing, so it is
     * dropped instead.
     */
    private fun serverRouteOrNull(raw: String): String? {
        val route = raw.trim().lowercase(Locale.ROOT).removePrefix("/").removePrefix("#/")
        if (route.isBlank() || route.length > 40) return null
        return route.takeIf { it in NAV_ROUTES }
    }

    internal val NAV_ROUTES = setOf(
        "markets",
        "alerts",
        "journal",
        "journal/analyze",
        "inbox",
        "feedback",
        "news",
        "sessions",
        "checklist",
        "ai",
        "settings",
    )

    /** Only https is ever opened. A `javascript:` or `http:` link is not a link. */
    internal fun httpsOrEmpty(raw: String): String {
        val url = raw.trim()
        return if (url.startsWith("https://") && url.length <= 2_048) url else ""
    }

    private fun String.clip(limit: Int): String = if (length <= limit) this else substring(0, limit).trimEnd()
}

/**
 * A colour the server proposed for accents.
 *
 * Only the shape is validated here (`#rgb` / `#rrggbb`); whether it actually has
 * enough contrast against the current panel is decided in the UI, where the theme
 * is known. See `ArticleAccent`.
 */
object ServerColor {
    private val HEX = Regex("^#([0-9a-fA-F]{3}|[0-9a-fA-F]{6})$")

    fun isUsable(raw: String): Boolean = HEX.matches(raw.trim())

    fun canonical(raw: String): String {
        val hex = raw.trim()
        if (hex.length == 4) {
            // #abc -> #aabbcc, so downstream only has one shape to parse.
            return "#" + hex.substring(1).map { "$it$it" }.joinToString("")
        }
        return hex
    }
}
