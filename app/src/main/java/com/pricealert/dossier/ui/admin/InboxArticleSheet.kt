package com.pricealert.dossier.ui.admin

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pricealert.dossier.data.admin.AdminImages
import com.pricealert.dossier.data.admin.AdminNav
import com.pricealert.dossier.data.admin.Article
import com.pricealert.dossier.data.admin.ArticleParser
import com.pricealert.dossier.data.admin.Block
import com.pricealert.dossier.data.admin.InboxItem
import com.pricealert.dossier.data.admin.InboxStore
import com.pricealert.dossier.ui.ai.MarkdownContent
import com.pricealert.dossier.ui.i18n.Text
import com.pricealert.dossier.ui.theme.AppFonts
import com.pricealert.dossier.ui.theme.DayPalette
import com.pricealert.dossier.ui.theme.Dossier
import com.pricealert.dossier.ui.theme.DossierColors
import com.pricealert.dossier.ui.theme.LocalDossier
import com.pricealert.dossier.ui.theme.NightPalette
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.launch

/**
 * The full announcement, opened by tapping a card in the inbox.
 *
 * The admin panel sends the article as typed blocks (see `ArticleParser`), so what
 * this draws is decided entirely by the server: which sections exist, in what
 * order, whether there is a hero picture, how many buttons and where they sit.
 * Nothing here interprets HTML and nothing is loaded from a host that is not the
 * admin Worker — a message can be urgent and rich without being a way into the app.
 *
 * A message with no article at all still opens; [fallbackArticle] synthesises one
 * from the title, body and link the card already had, so older announcements keep
 * working exactly as they did.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InboxArticleSheet(item: InboxItem, onDismiss: () -> Unit) {
    val scope = rememberCoroutineScope()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val close = {
        // Animate it down first so ✕ and a drag feel like the same gesture.
        scope.launch { sheetState.hide() }.invokeOnCompletion { onDismiss() }
        Unit
    }
    val context = LocalContext.current
    val parsed = remember(item.id, item.article) { ArticleParser.parseArticle(item.article) }
    val article = parsed ?: fallbackArticle(item)
    val accent = remember(article.options.accent) { article.options.accent }

    // The spec's receipt rule: opening the sheet *is* reading the message. Doing it
    // here rather than on leaving the screen also means a trader who opens one and
    // force-quits still counted as having read it.
    LaunchedEffect(item.id) { InboxStore.markRead(context, listOf(item.id)) }

    val direction = layoutDirectionFor(article.dir, article.lang)
    // Resolved from the options, not the ambient theme: `theme: "light"` means the
    // sheet is light even when the app is dark, which is what makes a screenshot of
    // a message look the same for everyone.
    val fixedPalette = remember(article.options.theme) { paletteForTheme(article.options.theme) }
    val palette = if (article.options.theme == "auto") Dossier.colors else (fixedPalette ?: Dossier.colors)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = palette.panel,
        contentColor = palette.bone,
        scrimColor = Color.Black.copy(alpha = 0.62f),
        dragHandle = { SheetDragHandle() },
        modifier = Modifier.statusBarsPadding(),
    ) {
        CompositionLocalProvider(
            LocalLayoutDirection provides direction,
            // A server-chosen theme pins the palette for this sheet only; `auto`
            // inherits whatever the app is already wearing.
            LocalDossier provides palette,
        ) {
            ArticleBody(item = item, article = article, accentHex = accent, onClose = close)
        }
    }
}

/**
 * The sheet's content, split out of the modal so a preview or a test can compose
 * it without the overlay machinery.
 */
@Composable
private fun ArticleBody(
    item: InboxItem,
    article: Article,
    accentHex: String?,
    onClose: () -> Unit,
) {
    val p = Dossier.colors
    val context = LocalContext.current
    // A server accent is only obeyed when it is readable on this panel.
    val accent = ArticleAccent.usable(accentHex, p.panel) ?: accentFor(item.level, p)
    // Read outside the lazy scope: `LazyListScope` is not composable, so anything
    // the block builders need has to be decided here.
    val critical = item.level == "critical"

    Column(Modifier.fillMaxSize().background(p.panel)) {
        SheetTopBar(
            title = item.title,
            accent = accent,
            showShare = article.options.showShare,
            shareText = shareText(item, article),
            onClose = onClose,
        )

        // The scrollable part and the pinned CTA are siblings: the buttons never
        // slide away, so a long article still ends on its call to action.
        LazyColumn(
            Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(bottom = 18.dp),
        ) {
            val hero = article.hero
            if (hero != null) {
                item { HeroBlock(hero = hero, level = item.level) }
            } else if (critical) {
                // Critical messages get their band even when the server sent no hero,
                // so an urgent message is unmistakable before the first word.
                item { CriticalBanner() }
            }

            item {
                ArticleHeaderBlock(
                    item = item,
                    article = article,
                    accent = accent,
                )
            }

            items(article.blocks.size) { index ->
                val block = article.blocks[index]
                Box(Modifier.padding(horizontal = 20.dp, vertical = 5.dp)) {
                    BlockView(
                        block = block,
                        accent = accent,
                        onOpen = { openTarget(context, item, it) },
                        onAction = { handleAction(context, item, it) },
                    )
                }
            }

            item { ArticleFooter(item) }
        }

        if (article.options.ctaSticky && article.cta.isNotEmpty()) {
            CtaRow(
                cta = article.cta,
                accent = accent,
                onAction = { action -> handleAction(context, item, action) },
            )
        } else if (article.cta.isNotEmpty()) {
            // Not sticky: the buttons belong at the end of the article instead.
            CtaRow(
                cta = article.cta,
                accent = accent,
                onAction = { action -> handleAction(context, item, action) },
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
            )
        }
    }
}

// ---------------------------------------------------------------- chrome

@Composable
private fun SheetDragHandle() {
    val p = Dossier.colors
    Box(Modifier.fillMaxWidth().padding(vertical = 10.dp), contentAlignment = Alignment.Center) {
        Box(Modifier.width(36.dp).height(4.dp).clip(CircleShape).background(p.lineStrong))
    }
}

@Composable
private fun SheetTopBar(
    title: String,
    accent: Color,
    showShare: Boolean,
    shareText: String,
    onClose: () -> Unit,
) {
    val p = Dossier.colors
    val context = LocalContext.current
    Row(
        Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 2.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(accent))
        Spacer(Modifier.width(10.dp))
        Text(
            title,
            Modifier.weight(1f),
            style = TextStyle(color = p.muted, fontSize = 12.sp),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (showShare) {
            TapTarget(description = "Share", onClick = { shareArticle(context, shareText) }) {
                Text("⤴", style = TextStyle(color = p.bone, fontSize = 17.sp))
            }
        }
        TapTarget(description = "Close", onClick = onClose) {
            Text("✕", style = TextStyle(color = p.bone, fontSize = 16.sp))
        }
    }
}

/**
 * A 48 dp square that is comfortable to hit and carries a spoken label.
 *
 * The spec requires buttons at least 48 dp; the icons here are typographic, so
 * without an explicit size the row would be about 30 dp tall and awkward on a
 * phone in one hand.
 */
@Composable
private fun TapTarget(description: String, onClick: () -> Unit, content: @Composable () -> Unit) {
    Box(
        Modifier
            .size(48.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) { content() }
}

// ---------------------------------------------------------------- header

@Composable
private fun HeroBlock(hero: Article.Hero, level: String) {
    val p = Dossier.colors
    if (hero.style == "banner" || hero.imageUrl.isBlank()) {
        if (level == "critical") CriticalBanner() else Spacer(Modifier.height(4.dp))
        if (hero.caption.isNotBlank()) HeroCaption(hero.caption)
        return
    }
    val ratio = ratioOf(hero.aspect)
    // The placeholder is the same size as the picture, so nothing jumps when it lands.
    val picture by produceState<ImageBitmap?>(null, hero.imageUrl) {
        value = AdminImages.load(hero.imageUrl, maxDim = 1280)?.asImageBitmap()
    }
    Box(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp).clip(RoundedCornerShape(16.dp))
            .then(if (ratio != null) Modifier.aspectRatio(ratio) else Modifier.heightIn(min = 180.dp, max = 260.dp))
            .background(p.panel2),
    ) {
        picture?.let {
            Image(
                it,
                contentDescription = hero.caption.ifBlank { null },
                contentScale = if (hero.fit == "contain") ContentScale.Fit else ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
    if (hero.caption.isNotBlank()) HeroCaption(hero.caption)
}

@Composable
private fun HeroCaption(text: String) {
    val p = Dossier.colors
    Text(
        text,
        Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp),
        style = TextStyle(color = p.muted, fontSize = 11.5.sp, lineHeight = 16.sp),
    )
}

/** The colour band a critical message gets in place of a picture. */
@Composable
private fun CriticalBanner() {
    val p = Dossier.colors
    Box(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)
            .clip(RoundedCornerShape(16.dp)).background(p.red.copy(alpha = 0.16f))
            .border(1.dp, p.red.copy(alpha = 0.45f), RoundedCornerShape(16.dp))
            .padding(horizontal = 16.dp, vertical = 14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(8.dp).clip(CircleShape).background(p.red))
            Spacer(Modifier.width(10.dp))
            Text(
                "Important",
                style = TextStyle(color = p.bone, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.6.sp),
            )
        }
    }
}

@Composable
private fun ArticleHeaderBlock(item: InboxItem, article: Article, accent: Color) {
    val p = Dossier.colors
    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            ArticleChips(item = item, article = article, accent = accent)
        }
        Spacer(Modifier.height(10.dp))
        Text(
            item.title,
            style = TextStyle(
                color = p.bone,
                fontFamily = AppFonts.spaceGrotesk,
                fontSize = 25.sp,
                lineHeight = 31.sp,
                fontWeight = FontWeight.SemiBold,
            ),
        )
        if (article.lead.isNotBlank()) {
            Spacer(Modifier.height(10.dp))
            Text(
                article.lead,
                style = TextStyle(color = p.bone.copy(alpha = 0.82f), fontSize = 15.sp, lineHeight = 23.sp),
            )
        }
        if (article.author != null) {
            Spacer(Modifier.height(14.dp))
            AuthorRow(article.author)
        }
        Spacer(Modifier.height(14.dp))
        Box(Modifier.fillMaxWidth().height(1.dp).background(p.line))
    }
}

@Composable
private fun ArticleChips(item: InboxItem, article: Article, accent: Color) {
    val p = Dossier.colors
    val category = article.category?.label?.takeIf { it.isNotBlank() }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        if (category != null) {
            SheetChip(category, tint = accent, on = accent.copy(alpha = 0.14f))
        }
        article.publishedAtLabel(item)?.let { SheetChip(it, tint = p.muted, on = p.panel2) }
        if (article.options.showReadTime && article.readMinutes > 0) {
            SheetChip("${article.readMinutes} min read", tint = p.muted, on = p.panel2)
        }
    }
}

@Composable
private fun SheetChip(text: String, tint: Color, on: Color) {
    Box(Modifier.clip(RoundedCornerShape(7.dp)).background(on).padding(horizontal = 8.dp, vertical = 4.dp)) {
        Text(text, style = TextStyle(color = tint, fontSize = 10.5.sp, fontWeight = FontWeight.Medium, letterSpacing = 0.3.sp))
    }
}

@Composable
private fun AuthorRow(author: Article.Author) {
    val p = Dossier.colors
    val avatar by produceState<ImageBitmap?>(null, author.avatarUrl) {
        value = AdminImages.load(author.avatarUrl, maxDim = 128)?.asImageBitmap()
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(26.dp).clip(CircleShape).background(p.panel2), contentAlignment = Alignment.Center) {
            val picture = avatar
            if (picture != null) {
                Image(picture, contentDescription = author.name.ifBlank { null }, modifier = Modifier.fillMaxSize().clip(CircleShape))
            } else {
                Text(
                    author.name.take(1).uppercase().ifBlank { "•" },
                    style = TextStyle(color = p.muted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold),
                )
            }
        }
        if (author.name.isNotBlank()) {
            Spacer(Modifier.width(9.dp))
            Text(author.name, style = TextStyle(color = p.muted, fontSize = 12.5.sp))
        }
    }
}

// ---------------------------------------------------------------- blocks

/**
 * One block. Every type the parser can produce has a branch; anything the parser
 * rejected never arrives. The `else` is not dead code: it is the promise that a
 * block added by a newer panel closes over the app instead of crashing it.
 */
@Composable
private fun BlockView(
    block: Block,
    accent: Color,
    onOpen: (String) -> Unit,
    onAction: (Article.Action) -> Unit,
) {
    when (block) {
        is Block.Heading -> HeadingBlock(block)
        is Block.Paragraph -> ParagraphBlock(block)
        is Block.Bullets -> BulletsBlock(block, accent)
        is Block.Image -> ImageBlock(block, onOpen)
        is Block.Gallery -> GalleryBlock(block, onOpen)
        is Block.Callout -> CalloutBlock(block, accent)
        is Block.Quote -> QuoteBlock(block, accent)
        is Block.Stats -> StatsBlock(block, accent)
        is Block.LinkCard -> LinkCardBlock(block, accent, onOpen)
        is Block.Button -> SheetButton(block.label, block.style, accent, Modifier.fillMaxWidth()) {
            onAction(block.action)
        }
        Block.Divider -> Box(Modifier.fillMaxWidth().height(1.dp).background(Dossier.colors.line))
        is Block.Spacer -> Spacer(
            Modifier.height(when (block.size) { "s" -> 6.dp; "l" -> 22.dp; else -> 13.dp }),
        )
        is Block.Code -> CodeBlock(block.text)
        else -> Unit
    }
}

@Composable
private fun HeadingBlock(block: Block.Heading) {
    val p = Dossier.colors
    Text(
        block.text,
        Modifier.padding(top = 8.dp),
        style = TextStyle(
            color = p.bone,
            fontFamily = AppFonts.spaceGrotesk,
            fontWeight = FontWeight.SemiBold,
            fontSize = if (block.level <= 2) 18.sp else 15.5.sp,
            lineHeight = if (block.level <= 2) 24.sp else 21.sp,
        ),
    )
}

@Composable
private fun ParagraphBlock(block: Block.Paragraph) {
    // The shared renderer already understands the limited markdown the spec allows
    // (bold, italic, links). `httpsOnly` is the article rule: this text comes from
    // whoever holds the admin key, so a plaintext link is not made tappable.
    MarkdownContent(block.text, httpsOnly = true)
}

@Composable
private fun BulletsBlock(block: Block.Bullets, accent: Color) {
    val p = Dossier.colors
    Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
        block.items.forEachIndexed { index, item ->
            Row {
                Text(
                    if (block.style == "number") "${index + 1}." else "•",
                    Modifier.width(18.dp),
                    style = TextStyle(color = accent, fontSize = 13.sp, fontWeight = FontWeight.SemiBold),
                )
                Box(Modifier.weight(1f)) { MarkdownContent(item, httpsOnly = true) }
            }
        }
    }
}

@Composable
private fun ImageBlock(block: Block.Image, onOpen: (String) -> Unit) {
    Column {
        val ratio = ratioOf(block.aspect)
        Box(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Dossier.colors.panel2)
                .then(if (ratio != null) Modifier.aspectRatio(ratio) else Modifier.heightIn(min = 150.dp, max = 240.dp))
                .then(if (block.link.isNotBlank()) Modifier.clickable { onOpen(block.link) } else Modifier),
        ) {
            val picture by produceState<ImageBitmap?>(null, block.url) {
                value = AdminImages.load(block.url, maxDim = 1280)?.asImageBitmap()
            }
            picture?.let {
                Image(
                    it,
                    contentDescription = block.caption.ifBlank { null },
                    contentScale = if (block.fit == "contain") ContentScale.Fit else ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
        if (block.caption.isNotBlank()) {
            Text(
                block.caption,
                Modifier.fillMaxWidth().padding(top = 6.dp),
                style = TextStyle(color = Dossier.colors.muted, fontSize = 11.5.sp, lineHeight = 16.sp),
            )
        }
    }
}

@Composable
private fun GalleryBlock(block: Block.Gallery, onOpen: (String) -> Unit) {
    val p = Dossier.colors
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        block.images.forEach { image ->
            val picture by produceState<ImageBitmap?>(null, image.url) {
                value = AdminImages.load(image.url, maxDim = 1280)?.asImageBitmap()
            }
            Column(Modifier.width(220.dp)) {
                Box(
                    Modifier.fillMaxWidth().height(140.dp).clip(RoundedCornerShape(12.dp))
                        .background(p.panel2).clickable { onOpen(image.url) },
                ) {
                    picture?.let {
                        Image(
                            it,
                            contentDescription = image.caption.ifBlank { null },
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
                if (image.caption.isNotBlank()) {
                    Text(
                        image.caption,
                        Modifier.padding(top = 5.dp),
                        style = TextStyle(color = p.muted, fontSize = 11.sp, lineHeight = 15.sp),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun CalloutBlock(block: Block.Callout, accent: Color) {
    val p = Dossier.colors
    val tint = when (block.tone) {
        "warning" -> p.accent
        "critical" -> p.red
        "success" -> p.up
        else -> accent
    }
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
            .background(tint.copy(alpha = 0.10f))
            .border(1.dp, tint.copy(alpha = 0.35f), RoundedCornerShape(12.dp))
            .padding(13.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (block.title.isNotBlank()) {
            Text(
                block.title,
                style = TextStyle(color = p.bone, fontSize = 13.sp, fontWeight = FontWeight.SemiBold),
            )
        }
        if (block.text.isNotBlank()) MarkdownContent(block.text, httpsOnly = true)
    }
}

@Composable
private fun QuoteBlock(block: Block.Quote, accent: Color) {
    val p = Dossier.colors
    Row(Modifier.fillMaxWidth()) {
        Box(Modifier.width(2.dp).heightIn(min = 24.dp).background(accent.copy(alpha = 0.65f)))
        Spacer(Modifier.width(12.dp))
        Column {
            Text(
                block.text,
                style = TextStyle(color = p.bone.copy(alpha = 0.9f), fontSize = 14.5.sp, lineHeight = 22.sp),
            )
            if (block.by.isNotBlank()) {
                Spacer(Modifier.height(5.dp))
                Text("— ${block.by}", style = TextStyle(color = p.muted, fontSize = 12.sp))
            }
        }
    }
}

@Composable
private fun StatsBlock(block: Block.Stats, accent: Color) {
    val p = Dossier.colors
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        block.items.take(3).forEach { stat ->
            val tint = when (stat.tone) {
                "up" -> p.up
                "down" -> p.red
                "critical" -> p.red
                "warning" -> p.accent
                else -> accent
            }
            Column(
                Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).background(p.panel2).padding(11.dp),
            ) {
                Text(
                    stat.value,
                    style = TextStyle(
                        color = tint,
                        fontFamily = AppFonts.spaceGrotesk,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.SemiBold,
                    ),
                )
                if (stat.label.isNotBlank()) {
                    Spacer(Modifier.height(3.dp))
                    Text(stat.label, style = TextStyle(color = p.muted, fontSize = 11.sp, lineHeight = 15.sp))
                }
            }
        }
    }
}

@Composable
private fun LinkCardBlock(block: Block.LinkCard, accent: Color, onOpen: (String) -> Unit) {
    val p = Dossier.colors
    val picture by produceState<ImageBitmap?>(null, block.iconUrl) {
        value = AdminImages.load(block.iconUrl, maxDim = 160)?.asImageBitmap()
    }
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(p.panel2)
            .border(1.dp, p.line, RoundedCornerShape(12.dp))
            .clickable { onOpen(block.url) }
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val icon = picture
        if (icon != null) {
            Box(Modifier.size(34.dp).clip(RoundedCornerShape(9.dp)).background(p.panel), contentAlignment = Alignment.Center) {
                Image(icon, contentDescription = null, modifier = Modifier.size(30.dp).clip(RoundedCornerShape(8.dp)))
            }
            Spacer(Modifier.width(11.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(
                block.title,
                style = TextStyle(color = p.bone, fontSize = 13.5.sp, fontWeight = FontWeight.Medium),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (block.subtitle.isNotBlank()) {
                Spacer(Modifier.height(2.dp))
                Text(
                    block.subtitle,
                    style = TextStyle(color = p.muted, fontSize = 11.5.sp, lineHeight = 16.sp),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Spacer(Modifier.width(8.dp))
        Text("›", style = TextStyle(color = accent, fontSize = 18.sp))
    }
}

@Composable
private fun CodeBlock(text: String) {
    val p = Dossier.colors
    Box(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(p.bg)
            .border(1.dp, p.line, RoundedCornerShape(10.dp)).padding(11.dp),
    ) {
        // A long line scrolls sideways instead of wrapping into an unreadable block.
        Box(Modifier.horizontalScroll(rememberScrollState())) {
            Text(text, style = TextStyle(color = p.bone, fontFamily = AppFonts.jetbrainsMono, fontSize = 12.sp, lineHeight = 18.sp))
        }
    }
}

// ---------------------------------------------------------------- actions

@Composable
private fun CtaRow(
    cta: List<Article.Cta>,
    accent: Color,
    onAction: (Article.Action) -> Unit,
    modifier: Modifier = Modifier,
) {
    val p = Dossier.colors
    Row(
        modifier.fillMaxWidth().background(p.panel)
            .navigationBarsPadding()
            .padding(horizontal = 20.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        cta.forEach { button ->
            SheetButton(button.label, button.style, accent, Modifier.weight(1f)) {
                onAction(button.action)
            }
        }
    }
}

/** A button in the article body or the CTA bar. Always at least 48 dp tall. */
@Composable
private fun SheetButton(
    label: String,
    style: String,
    accent: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val p = Dossier.colors
    val background = when (style) {
        "secondary" -> p.panel2
        "ghost" -> Color.Transparent
        else -> accent
    }
    val content = when (style) {
        "secondary" -> p.bone
        // Never `dim` here: ghost labels sit on the panel and must still clear 4.5:1.
        "ghost" -> p.muted
        else -> p.onAccent
    }
    Box(
        modifier.heightIn(min = 48.dp).clip(RoundedCornerShape(12.dp)).background(background)
            .then(if (style == "secondary" || style == "ghost") Modifier.border(1.dp, p.line, RoundedCornerShape(12.dp)) else Modifier)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            style = TextStyle(color = content, fontSize = 14.sp, fontWeight = FontWeight.Medium, textAlign = TextAlign.Center),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

// ---------------------------------------------------------------- footer

@Composable
private fun ArticleFooter(item: InboxItem) {
    val p = Dossier.colors
    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 16.dp)) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(p.line))
        Spacer(Modifier.height(10.dp))
        Text(
            "Message #${item.id}",
            style = TextStyle(color = p.muted, fontSize = 10.5.sp, letterSpacing = 0.3.sp),
        )
    }
}

// ---------------------------------------------------------------- behaviour

/**
 * Do what a button says, if this build can.
 *
 * Unknown actions never reach here — the parser turns them into `None` and drops
 * the button — so every branch is something that visibly happens. Links open in
 * the browser through `ACTION_VIEW`, wrapped because no browser installed is a
 * real state on a stripped-down phone and must not take the inbox down with it.
 */
private fun handleAction(context: Context, item: InboxItem, action: Article.Action) {
    when (action) {
        is Article.Action.Url -> openUrl(context, action.url)?.let { InboxStore.queueReceipt(context, "clicked", listOf(item.id)) }
        is Article.Action.Route -> {
            InboxStore.queueReceipt(context, "clicked", listOf(item.id))
            AdminNav.open(action.route)
        }
        Article.Action.Update -> {
            InboxStore.queueReceipt(context, "clicked", listOf(item.id))
            playStoreOrBrowser(context)
        }
        Article.Action.Dismiss -> Unit
        Article.Action.None -> Unit
    }
}

/** Returns the opened url, or null when there is nothing safe to open. */
private fun openUrl(context: Context, url: String): String? {
    if (!url.startsWith("https://")) return null
    val opened = runCatching {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }.isSuccess
    return url.takeIf { opened }
}

/** An image caption link or a gallery photo: always an external https page. */
private fun openTarget(context: Context, item: InboxItem, target: String) {
    if (openUrl(context, target) != null) InboxStore.queueReceipt(context, "clicked", listOf(item.id))
}

/** `update` means "get the new build"; the store listing is the only honest target. */
private fun playStoreOrBrowser(context: Context) {
    val id = context.packageName
    val market = Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$id"))
    val web = Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps/details?id=$id"))
    runCatching { context.startActivity(market.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        .recoverCatching { context.startActivity(web.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
}

private fun shareArticle(context: Context, text: String) {
    if (text.isBlank()) return
    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
    runCatching {
        context.startActivity(Intent.createChooser(send, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}

private fun shareText(item: InboxItem, article: Article): String = buildString {
    append(item.title)
    if (article.lead.isNotBlank()) append("\n\n").append(article.lead)
    val link = article.cta.firstNotNullOfOrNull { (it.action as? Article.Action.Url)?.url }
        ?: item.url.takeIf { it.startsWith("https://") }
    if (link != null) append("\n\n").append(link)
}

// ---------------------------------------------------------------- helpers

/**
 * What a plain message looks like in the same sheet.
 *
 * Every message that existed before this feature — and any newer one the admin
 * panel leaves without an article — takes this path, so the sheet is never empty
 * and the card keeps behaving the way it always did.
 */
internal fun fallbackArticle(item: InboxItem): Article {
    val blocks = buildList {
        if (item.body.isNotBlank()) add(Block.Paragraph(item.body))
    }
    // The link is a CTA, not a body block: it lands in the pinned bar, which is
    // exactly where the card's old "Open link" button now lives.
    val cta = if (item.url.startsWith("https://")) {
        listOf(Article.Cta(label = "Open link", action = Article.Action.Url(item.url), style = "primary"))
    } else {
        emptyList()
    }
    return Article(
        blocks = blocks,
        cta = cta,
        hero = item.imageUrl.takeIf { it.isNotBlank() }?.let { Article.Hero(imageUrl = it) },
    )
}

/** The named palettes an article may pin. `auto` is handled by the caller. */
private fun paletteForTheme(theme: String): DossierColors? = when (theme) {
    "dark" -> NightPalette
    "light" -> DayPalette
    else -> null
}

private fun accentFor(level: String, p: DossierColors): Color = when (level) {
    "critical" -> p.red
    "warning" -> p.accent
    else -> p.muted
}

private fun ratioOf(aspect: String): Float? {
    val parts = aspect.split(":")
    if (parts.size != 2) return null
    val w = parts[0].toFloatOrNull() ?: return null
    val h = parts[1].toFloatOrNull() ?: return null
    if (w <= 0f || h <= 0f) return null
    return (w / h).takeIf { it.isFinite() && it > 0f }
}

/**
 * The article's own direction, if the server set one; otherwise whatever the app's
 * language already chose. `auto` simply keeps the ambient direction.
 */
@Composable
private fun layoutDirectionFor(dir: String, lang: String): LayoutDirection {
    val ambient = LocalLayoutDirection.current
    return when (dir) {
        "rtl" -> LayoutDirection.Rtl
        "ltr" -> LayoutDirection.Ltr
        else -> when (lang) {
            "fa", "ar", "he", "ur" -> LayoutDirection.Rtl
            "" -> ambient
            else -> LayoutDirection.Ltr
        }
    }
}

private fun Article.publishedAtLabel(item: InboxItem): String? {
    if (item.publishedAt <= 0L) return null
    return runCatching {
        DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(item.publishedAt * 1000))
    }.getOrNull()
}
