#!/usr/bin/env python3
"""Source guard for the Inbox Article Sheet.

The article is written by the admin panel and drawn by both clients, so the rules
that keep it safe are spread over four files that cannot see each other: the
parser the phone runs, the parser the dashboard runs, the sheet that draws it and
the nav host whose routes `route` actions are allowed to reach. This test pins the
agreements.

Gradle is not available here, so the Kotlin half checks structure and constants
rather than behaviour; the JS half is exercised for real by
`tools/tests/inbox-article.mjs`.
"""
from pathlib import Path
import re

ROOT = Path(__file__).resolve().parents[2]


def read(rel):
    return (ROOT / rel).read_text(encoding="utf-8")


model = read("app/src/main/java/com/pricealert/dossier/data/admin/ArticleModel.kt")
accent = read("app/src/main/java/com/pricealert/dossier/ui/admin/ArticleAccent.kt")
sheet = read("app/src/main/java/com/pricealert/dossier/ui/admin/InboxArticleSheet.kt")
screen = read("app/src/main/java/com/pricealert/dossier/ui/admin/InboxScreen.kt")
bento_screen = read("app/src/main/java/com/pricealert/dossier/ui/bento/BentoSystemScreens.kt")
store = read("app/src/main/java/com/pricealert/dossier/data/admin/InboxStore.kt")
sync = read("app/src/main/java/com/pricealert/dossier/data/admin/AdminSync.kt")
nav = read("app/src/main/java/com/pricealert/dossier/data/admin/AdminNav.kt")
routes = read("app/src/main/java/com/pricealert/dossier/remote/FeatureRoutes.kt")
scaffold = read("app/src/main/java/com/pricealert/dossier/ui/nav/AppScaffold.kt")
js_model = read("app/src/main/assets/remote/js/views/inbox-article.js")
js_inbox = read("app/src/main/assets/remote/js/views/inbox.js")

failures = []


def check(condition, message):
    if not condition:
        failures.append(message)


# --------------------------------------------------------------- the data path

check('val article: String = ""' in store,
      "InboxItem must carry the article, defaulting to empty")
check('optString("article")' in store,
      "decoding must read `article`, and must tolerate rows written before it existed")
check('put("article", i.article)' in store,
      "encoding must write `article` back")
check("rawArticle(m)" in sync,
      "the sync parser must lift the article off the payload")
check("is JSONObject -> value.toString()" in sync and "is String ->" in sync,
      "the article must be accepted both as an inline object and as a JSON string")
store_src = read("app/src/main/java/com/pricealert/dossier/data/admin/InboxStore.kt")
check("withoutArticles(" in store_src and "budgeted(" in store_src,
      "an oversized stored blob must degrade to messages-without-articles, not an empty inbox")
check("ARTICLE_BUDGET" in store_src,
      "the stored article text needs a budget: one SharedPreferences value is capped near 1 MB")
check('.put("article", item.article)' in routes,
      "GET /api/inbox must expose the article to the dashboard")

# --------------------------------------------------------------- the parser

check("fun parseArticle(raw: String?): Article?" in model,
      "parseArticle must be nullable — a message without an article is legal")
check("runCatching { parse(JSONObject(raw)) }.getOrNull()" in model,
      "parseArticle must never throw: broken JSON returns null")
for cap in ("MAX_BLOCKS = 100", "MAX_TEXT = 20_000"):
    check(re.sub(r"_", "", cap) in model.replace("_", ""),
          f"missing hard cap {cap}")
check("else -> null" in model,
      "an unknown block type must parse to null (dropped), not to a fallback block")
check('startsWith("https://")' in model,
      "only https links may survive parsing")
check("AdminImages.absolute(" in model,
      "every image URL must pass through AdminImages.absolute()")
for field in ("imageUrl", "avatarUrl", "iconUrl", "url"):
    check(field in model, f"the parser must handle the `{field}` image/link field")

# The route whitelist must be exactly what the nav host declares, or a server
# button can point at a screen that does not exist.
declared = set(re.findall(r'composable\("([^"]+)"\)', scaffold))
whitelist_block = re.search(r"NAV_ROUTES = setOf\((.*?)\)", model, re.S)
check(whitelist_block is not None, "the route whitelist must exist")
if whitelist_block:
    allowed = set(re.findall(r'"([^"]+)"', whitelist_block.group(1)))
    check(allowed == declared,
          f"route whitelist drifted from AppScaffold: only-in-parser={sorted(allowed - declared)} "
          f"only-in-nav={sorted(declared - allowed)}")

check("fun open(route: String)" in nav,
      "AdminNav needs an in-app entry point for `route` actions")

# --------------------------------------------------------------- the sheet

check("ModalBottomSheet(" in sheet, "the article must open in a ModalBottomSheet")
check("rememberModalBottomSheetState(skipPartiallyExpanded = true)" in sheet,
      "the sheet opens full height, not as a half sheet")
check("InboxStore.markRead(context, listOf(item.id))" in sheet,
      "opening the sheet is what marks the message read")
check("LaunchedEffect(item.id)" in sheet,
      "the opened receipt must fire once per message, not per recomposition")
check("Dossier.colors" in sheet, "the sheet must use the shared palette")
check(not re.search(r"Color\(0x", sheet),
      "no hard-coded colours in the sheet")
check("else -> Unit" in sheet,
      "every `when (block)` needs an else branch so a new block cannot crash the screen")
check("ctaSticky" in sheet, "the sticky CTA option must be honoured")
check("ArticleAccent.usable(" in sheet,
      "a server accent must be contrast-checked before use")
check("maxDim = 1280" in sheet, "article images load at the spec's size")
check("contentDescription" in sheet, "icon buttons and images need spoken labels")
check("heightIn(min = 48.dp)" in sheet, "buttons must be at least 48 dp tall")
check('startsWith("https://")' in sheet, "the sheet must not open a non-https link")
check("runCatching" in sheet, "opening an intent must be wrapped — no browser is a real state")
check("httpsOnly = true" in sheet,
      "article text must use MarkdownContent's https-only mode, not the AI screen's http(s) rule")

# The card must open the sheet, and must not still carry its own link button.
check("InboxArticleSheet(" in screen, "the inbox screen must show the sheet")
check("onOpen = {" in screen, "a card tap must open the article")
# Comments still mention the button that used to live here; the code must not.
check('"Open link"' not in re.sub(r"//[^\n]*", "", screen),
      "the card's own link button moved into the sheet")
check("InboxArticleSheet(item = item" in bento_screen and "val selected = items.firstOrNull { it.id == selectedId }" in bento_screen,
      "the Bento inbox must open the shared sheet for the current stored message")
check("LaunchedEffect(selectedId, selected)" in bento_screen and "selectedId = null" in bento_screen,
      "a revoked message must close the Bento sheet instead of leaving stale content")

# --------------------------------------------------------------- receipts

check('queueReceipt(context, "clicked"' in sheet,
      "pressing an article button should queue a `clicked` receipt")
check('"clicked"' in sync, "the receipt flush must send the clicked bucket")
check('"clicked"' in store, "the store must know the clicked bucket")

# --------------------------------------------------------------- contrast

check("MIN_RATIO = 3.0" in accent,
      "the accent threshold must be explicit (WCAG AA, large text/UI)")
check("contrast(" in accent and "luminance(" in accent,
      "contrast must be computed, not guessed")

# --------------------------------------------------------------- the dashboard

for needle in ("textContent", "noopener noreferrer", "parseArticle(item.article"):
    pass
check("el(" in js_model and "innerHTML" not in js_model,
      "the dashboard article must never use innerHTML")
check("'noopener noreferrer'" in js_model or "noopener noreferrer" in js_model,
      "dashboard links must carry rel=noopener noreferrer")
check("workerImage(" in js_model,
      "the dashboard must refuse images from a host that is not the Worker")
check("articleModal(item" in js_inbox, "a dashboard card must open the article panel")
check('Open link' not in re.sub(r"//[^\n]*", "", js_inbox),
      "the dashboard card's own link button moved into the panel")

if failures:
    print("FAIL — Inbox Article Sheet")
    for failure in failures:
        print("  -", failure)
    raise SystemExit(1)

print("OK — Inbox Article Sheet: data path, parser caps, route whitelist, "
      "sheet behaviour, receipts and dashboard all agree")
