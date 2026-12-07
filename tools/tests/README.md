# Remote dashboard regression smoke tests

Install the test-only DOM dependency (not shipped in the Android assets):

```sh
npm install --no-save --package-lock=false jsdom
node --experimental-default-type=module tools/tests/remote-dashboard.mjs
```

Covers successful journal loading (spinner removal), search/filter empty-state
cleanup, news failure handling with usable week navigation, chart instrument
search, chart canvas rendering/wheel handling, and the AI console layout mounts.
All API data in the test is fixture data, never production fallback data.
These are DOM smoke tests, not Android builds or pixel-level browser tests.
Regression coverage also includes the grouped Markets icon controls, styled
history-select wrapper, AI icon-button labels and persisted HH:mm message
timestamps (including midnight), numeric epoch strings and invalid input.

The AI console stylesheet is adapted from AkhalTeke7/Trading-Alert-System
(`Public/css/ai.css`, master), under its MIT license preserved in
`app/src/main/assets/remote/licenses/Trading-Alert-System.txt`. It retains the
existing phone-side AI runner, skills, provider vault and tool authorization;
it does not import the reference project's backend or external CDN dependencies.

Additional regression coverage: failed news requests stay visible when filters
change; Markdown tables, notes, code and unsafe input; selectable chart-history
sizes; normal chart panning does not create alerts, but an explicit alert-line
gesture emits a target price for human review before saving.

News and Markets follow the two header mocks: the calendar week is the page
header (red `WEEK 44` kicker, serif range, `N EVENTS · ASIA/TEHRAN · SAVED COPY`
meta line, a Previous/Today/Next switch and the two roomy filters under a
hairline), and the candle chart is a rounded panel with a `CANDLE CHART` header,
a `NO BARS`/`RELOAD CANDLES` pair, the instrument row, a segmented interval rail
with the candle-count select and icon tools, the `DRAW ALERT LINE` action and a
dot status line. Country rows use the same flag the phone draws: the bundled
`images/flags/<iso>.svg` (flag-icons, MIT, licensed in `licenses/`) with the
regional-indicator glyph as the fallback — Windows browsers have no flag emoji.
`news-calendar.mjs` covers the header, the flag element and its error fallback.

The PDF settings/console redesign tests also check that exactly one settings
section stays open, session/watchlist and remote access remain reachable,
suggested prompts populate (but do not submit) the composer, and consecutive
streaming chunks continue rendering safe Markdown.

Analyze regression coverage: all three tabs mount, Overview uses server stats,
Calendar marks/selects a real fixture day and opens its dossier, and pair filters
are forwarded to `/api/journal/stats`. The endpoint uses the native
`analyzeJournal` function for both platforms, including optional pair, outcome,
strategy and search filters; monthly display derives from its daily aggregates.

Run `python3 tools/tests/check-navy-theme.py` for the Navy theme's Android/CSS
palette parity, registration and key text-contrast checks. UI accent (turquoise)
is deliberately separate from loss/error (coral) and profit (mint).

Run `python3 tools/tests/check-themed-surfaces.py` for Night/Day/Dawn/Navy
surface-token parity and WCAG AA contrast checks for filled button text,
performance card text, profit/loss figures, alpha-composited secondary labels,
and danger buttons. It also enforces the **status pill** rule: a session badge
(`NEW YORK SESSION`, `OPEN`/`CLOSED`), the checklist verdict and the `N LEFT` chip
are an opaque tint of their own state mixed into `panel-2` with `bone` writing and
a tone border — never a translucent wash of the hairline colour with `muted`
writing, which is a grey box with grey text (~3:1 on the day palette) and was
reported twice. Both the Compose `StatusPill` and the CSS `.session-badge` are
asserted per theme. Card and filled-control surfaces are independent of body
text (`bone`). Day now uses black fills/light text, Night white fills/dark
text, Dawn cream/forest and Navy turquoise/navy. Profit/loss colors on the
white Night cards have darker, contrast-safe counterparts.

Run `python3 tools/tests/check-bento-custom-parity.py` for **custom Bento
themes**. A custom page is two hex colours and everything else is derived, so the
two platforms each carry a derivation that can silently disagree. This guard
reads the mix constants straight out of `BentoPalette.kt`, re-derives the palette,
runs the browser's `deriveBentoTheme` through Node, and asserts 25 tokens match
for the Night defaults and for a light page. The browser used to rotate the
action colour's hue while the phone mixed each voice's kit colour, so `#C9FF36`
gave a violet of `#2abc1a` on the page and `#98a489` on the phone — the custom
Alerts page did not look like the phone's at all. The guard also pins the
empty-state art geometry (116 px mark, 40/26 px satellites in a 172 px box): a
too-weak `.b-empty__art .b-flower` rule was letting both satellites grow to
116 px on every page except Alerts, which is the "two fat flowers" the Alerts
screen was reported for.

Run `node tools/tests/settings-single-home.mjs` for **where the UI-style switch
lives**. It used to live in four places at once — the Bento drawer, the settings
index, the Desktop-mode page and both web Settings documents — and the owner
asked for the repeats to go ("why does Desktop mode need an interface style").
The guard renders the settings index and Appearance in jsdom and asserts the
switch and the theme swatches survive in Appearance and nowhere else, that the
index is back to being a list of panes, and that the classic page points at
Appearance instead of silently dropping the control. It also reads the drawer,
the classic page and `BentoServerScreen` directly, since those need a live shell
or a paired phone to render. Reintroducing the old index tile fails it with
"the settings index repeats Interface style".

Run `python3 tools/tests/check-brand-assets.py` for the original launcher's
hash, white background, inset and density assets, Bento badge parity and favicons,
and the Classic header's launcher wiring. Classic's web mark is checked against
the untouched 1024px source byte for byte; no AI-generated/retraced artwork is
used. The adaptive foreground has a 12dp inset and five density-specific rasters.
Android small notification icons intentionally keep the existing monochrome
vector; the OS treats those as alpha masks, not full-colour brand images.

For a browser check of the Classic header on sample APIs:

```sh
npm install --no-save --package-lock=false playwright-core @sparticuz/chromium
node tools/tests/classic-launcher-brand-browser.cjs
```

It checks the original black/rust mark, white backing, accessible label,
responsive LTR/RTL header geometry and themes, menu operation and unchanged
Bento badge. Set `CLASSIC_PREVIEW_URL` to reuse a server or
`CLASSIC_BRAND_SCREENSHOTS` to save captures. Chromium's system libraries must be
installed (or on `LD_LIBRARY_PATH`). The source guard is not an Android build or
a device test; check the adaptive mask on a real launcher and in the app.

Run `python3 tools/tests/check-native-layout.py` for source-level guards on the
responsive calendar summary and edge-to-edge IME handling. This is not a Compose
layout test. On-device checks still required:
- On a narrow phone, Calendar summary has two columns/two rows and `+25.00`
  stays on one line. On wider content it uses four columns. Repeat with larger
  system font sizes and a large negative net value (single-line ellipsis rather
  than wrapping when a value cannot fit).
- Focus AI input with Persian/English keyboards, type multiline text and send;
  the composer should stay above the keyboard, with conversation space shrinking.
  Bottom navigation hides while the keyboard is present and returns on dismissal.
  Check keyboard opening/closing in portrait and landscape and with gesture/3-button
  navigation; hardware keyboards must leave bottom navigation visible.

### The journal list is one line per dossier

```sh
python3 tools/tests/check-journal-form-parity.py
node --experimental-default-type=module tools/tests/remote-dashboard.mjs
```

**A dossier's number is its place in the journal**, not its database row. The list
numbers the journal newest-date-first, so a trade deleted from the middle of the
journal leaves no gap: ids 2, 5 and 9 print `#01`, `#02`, `#03`. Both surfaces
derive that map from the trade list (`journalRanks` in `JournalModels.kt`,
`dossierNumbers` in `views/journal.js`) over the *whole* journal, so filtering or
searching never renumbers a card. Before this, the phone printed the last five
characters of a UUID and the browser printed `#<row id>` — after one delete the
journal visibly started again at 02.

**One row per dossier, charts side by side.** `.journal-trades` is a single
column now, `.journal-trade__line` carries the number, pair, outcome, direction,
strategies, date and PnL on one header row, and the trade's charts share a
`repeat(auto-fit, minmax(200px, 1fr))` row as 16:9 previews up to 260px tall
(fitted, `object-fit: contain`, so the list never crops the chart either) with
their slot name and caption under each. The phone's card keeps its stacked
layout — the user asked for the web's layout to change and the app's not to.

Journal image/detail regression checks: list and dossier thumbnails open a large
viewer using the authenticated stored-image URL; its Actual size/Fit toggle
switches sizing without re-encoding the image. Nested Escape closes the image
viewer only, restores focus to the thumbnail, and leaves the dossier open. Image
load failures show an error, and dialog close buttons are direct header actions
rather than part of the title label. On a real desktop/mobile browser, still
check large-image sharpness, scrolling at actual size, fit sizing and the sticky
upper-right close button while scrolling a long dossier.

### The journal's search is a grammar, and strategies sit under the analysis

```sh
python3 tools/tests/check-journal-search.py
node --experimental-default-type=module tools/tests/remote-dashboard.mjs
```

**Strategies moved up.** They were the last card on the page, under every dossier —
a reader checking which buckets the numbers use had to scroll past the whole journal
to find the names they were looking at. The card now sits directly under the net
result, above the list. On the phone the block was already there; both surfaces
list them in the same place now.

**The search is a grammar, not one substring.** A query is split into tokens —
spaces separate, `"quotes"` keep a phrase whole, a leading `-` excludes, and
`key:value` narrows a token to a field (`pair`, `note`, `tag`/`tags`,
`strategy`/`strategies`, `out`/`outcome`, `dir`/`direction`, `date`). So
`tag:breakout -news` means *tagged breakout and not a mention of news*, which one
`haystack.includes(query)` over note + tags + pair + strategy could not say. Both
clients read the same grammar: `matchesSearch` in `views/journal.js`,
`journalMatchesSearch` in `JournalModels.kt` — and `check-journal-search.py`
compares the two field lists, so one cannot quietly grow a field the other lacks.

**The filters are every field a dossier carries**: pair, outcome, direction,
strategy, a date range, and a sort (newest, oldest, best, worst, pair A–Z), with
the count of what they left ("3 of 12") in the card header and a `Clear` that
empties the box as well as the selects. The bar redraws on its own and only the
list is re-rendered under it, so typing never rebuilds the input the caret is in.
The quick-add editor still uses the same strategy list, so a name typed in one
place is choosable in the other.

### Native-led Add/Edit trade contract

The reference is `JournalTradeForm` in Android `JournalScreen.kt`; the web form
must follow it, not expand the native form to match old web-only fields.

```sh
node --experimental-default-type=module tools/tests/journal-editor.mjs
python3 tools/tests/check-journal-form-parity.py
```

The DOM/payload suite covers Pair/Date, Long/Short and WIN/LOSS/BE choices,
WIN and first-strategy defaults, multi-select strategies with inline quick-add,
PnL (USD), Tags, Notes and three 1min/15min/1h chart slots with file/link/caption/
clear controls. Invalid dates, no strategies, pending file reads, and no notes
or chart prevent submission. New trade dates use local time and creation time
is the save time, like Android. Edits omit legacy-only entry/exit/timeframe/risk/
reasons/emotion/mistake fields so the existing partial-PUT contract preserves
them, and extra pre-existing image references are retained like the native form.

Each slot's uploaded data URL is decoded/stored by the existing phone repository
image writer (same as native picker); no base64 is persisted in the trade row.
The existing single `imageDataUrl` request shape remains compatible. Per-image
upload limit remains 4,000,000 base64 characters; oversized web files show an
error. No schema or new API endpoint was introduced.

These tests use fixtures and source guards, not a running phone API or Android
build. Before merging, save a web trade with three real images, open/edit it in
Android, then edit it in Android and reopen in web; compare date, outcome,
strategies, captions, slot positions and Notes. Verify old fields/extra images
survive editing, and check narrow-screen horizontal chart-card scrolling.

### Shared native/web economic calendar

```sh
node --experimental-default-type=module tools/tests/news-calendar.mjs
python3 tools/tests/check-news-sharing.py
```

Native and web now read/write the SAME existing `news_events_cache` preferences
and `v2_week_<Monday timestamp>` keys through `NewsEventCache`. Existing native
cached weeks remain readable. Native still refreshes as before; Remote Access
returns that saved week immediately instead of blocking on a second feed fetch.
Saved rows older than five minutes (or without a legacy timestamp) are explicitly
labeled as saved/stale. Refresh sends `refresh=1` to bypass the saved response;
a failed refresh returns same-week saved events with a warning, or a real 502
when no saved week exists. Custom country-set requests do not read/write the
canonical native cache. There is no new database or fabricated news data.

Both callers use `EventsApi.fetchCalendarWeek` for the -1/HTTP-rejection fallback
policy. The web's initial/Today requests let the PHONE choose its default week,
including next week on weekends. Country selection is a labeled dropdown;
filtering stays local and preserves error/stale notices.

DOM fixtures cover default-week selection, country filtering/selection persistence,
stale warnings, force-refresh requests and week-safe failure states. Python checks
are source guards only. On-device verification still required: load news in
Android, open web and compare the same week; disable upstream access and confirm
saved rows + warning survive Refresh; select another week with no saved rows and
confirm an honest error, then restore connectivity and Refresh for current data.
The sandbox cannot reach TradingView and has no Android SDK: upstream availability,
actual timeout recovery and SharedPreferences behavior have not been runtime tested.


### Journal chart zoom fidelity

Run `python3 tools/tests/check-journal-image-quality.py` for source-level guards.
The image writer now keeps a bounded high-detail decode (longest edge at most
4096px using power-of-two sampling) and stores PNG losslessly instead of resizing
to 1280px and applying JPEG quality 62. The full-screen viewer separately decodes
the detail bitmap in ARGB_8888 and bypasses the 1280px/RGB_565 preview memory cache.
Thumbnail lists still use the cheap preview path; large detail bitmaps are held
only by the visible lightbox, not retained in the thumbnail LRU. PNG/JPEG MIME
handling is preserved in authenticated image serving and self-contained backups.
No original is upscaled; files larger than the safety bound may still be sampled.
New images/backups can be substantially larger than before.

These guards are NOT Android decoder/rendering or memory tests. Validate on a
phone: upload a known 1920px/4K chart, zoom the lightbox and compare axis text to
the source; open thumbnails before zooming to ensure they do not downgrade the
viewer; repeatedly open/close large images and monitor memory on a low-RAM device.
Check both Android picker and web upload, PNG/legacy-JPEG web display, and backup
export/import. Existing low-resolution JPEG files cannot regain discarded detail;
re-attach the original source. Zoom beyond an image's real pixel resolution still
shows pixels, and the bounded decoder does not invent missing detail.

News presentation now follows native `NewsScreen` day dossiers rather than a
full-width table: numbered weekday cards, date heading/Today badge, importance
dot, device-local and UTC-4 times, a soft red Released badge and Actual/Forecast/Previous
values. The API exposes the existing native weekday midnights and device timezone
so grouping/weekday labels do not depend on the laptop timezone. Current-week
cards omit past weekdays like Android; empty visible days remain explicit.
Importance and Country are matching 34px compact dropdowns; importance counts
respect country and visible weekdays. Saved data is a small neutral status strip,
not a red empty/error panel. Failed refresh with a usable saved response also
keeps this neutral strip; only an unavailable calendar without a saved response
uses the full error state. These changes do not remove stale-data disclosure.
The news DOM tests cover card grouping, empty weekdays, released/numeric values,
local/UTC-4 clocks and neutral status behavior. Actual desktop/mobile styling still
requires browser verification; DOM/source checks do not validate pixel fidelity.

### Trade result sharing — the paper trade card

The user-supplied reference card is the design source, not a source of demo
trade values or its example artwork. Both platforms draw the same **1200×934**
paper card from one shared catalog, `remote/share-presets.json`:

- outer sheet `#ECE4D0`, card `#F6F1E4` (radius 40, 2px `#D5CCB4` border,
  24px outer padding, 44/52/36 inner padding), ink `#1B1A17`, muted labels
  `#6B665A`, one green accent (`#0F7A47`, pill ink `#0D7142`), loss red
  `#A6312B`;
- Fraunces for the pair, the PnL, the field values and the chart caption;
  JetBrains Mono for every uppercase label; Vazirmatn for Persian notes.

There is **no full-card background any more**: no photo, no colour theme, no
"colour only" mode. The three bundled nature JPGs (`alpine`, `forest`, `coast`)
were deleted from the APK assets and the manifest now carries only the eleven
supplied ink artworks.

What the card prints, all of it from the trade's own journal fields:

| Block | Source |
| --- | --- |
| `YILDIRIM / JOURNAL`, date | brand, `journalDate` |
| pair, setup line | `pair`; `strategies` joined with ` · ` plus the timeframe |
| WIN/LOSS/BE pill, LONG/SHORT pill | outcome/result, `direction` |
| realized PnL | `pnl` (never fabricated; `—` when empty) |
| field row (up to 3) | `STRATEGIES`, `TAGS`, `ENTRY`, `EXIT` — only the cells this trade has |
| `NOTES` | `note`, two lines, right-aligned and shaped when Persian |
| `JOURNAL CHART` plate | the selected journal image, covering the plate at the card's full width, plus its caption or timeframe |
| footer | the optional name, otherwise `TRADE DOSSIER` |

The field row replaced the old `ENTRY / EXIT / STRATEGY` trio, which printed
`—` for every trade created in the app or the web editor, and the notes block is
new. A missing field hides its own block; the layout does not shift. The name is
optional now (the footer falls back to `TRADE DOSSIER`), so Share is enabled as
soon as the preview is drawn.

Artwork bleeds in from the right edge behind the text column: it is converted to
grayscale with its paper lifted to pure white (95th-percentile white point),
masked with a 0–34% left fade and a 32–88% bottom fade (intersected), then drawn
with a multiply blend, so it ends before the chart panel and never reads as a
pasted box. The date keeps a paper halo where artwork sits under it. The chart
panel is always the largest element; a trade without an image shows the panel
with `NO CHART ATTACHED` rather than a generated graph.

**The chart plate is always the card's full width, and the screenshot covers it.** The
plate used to be sized to the image and the image fitted inside it, to keep every pixel
of a screenshot — which is right until a chart is taller than the 1048×294 band: the
card then printed a small chart floating in the middle of the paper, and that is the
"it is broken" the user sent twice (web and Android). Before that, the image was
letterboxed in a full-width band, which left the two black shoulders that were crossed
out. Covering is the shape that answers both: the plate is the content box, so the chart
is the largest thing on the card at every screenshot shape, and the image keeps its own
proportions, so the candles are never squashed. A screenshot much taller than the band
is cropped top and bottom, centre first — where the price action sits — and the trade's
own chart is a screen recording of one window, so the centre is the part worth keeping.
No `fit`/`fill` switch comes back: the card decides, the same way on both surfaces.

`share-card-raster.mjs` renders a 900×800 fixture with a green tile at its centre and a
16:9 one, and requires the plate to reach both content edges and the full band on both,
with the tile still on the card. `check-share-presets.py` fails if either renderer sizes
the plate to the image again, or scales the chart by the smaller axis.

The field row and the notes were also tight — the `NOTES` label sat on the descenders of
the field values. The row moved up 8px and the notes down 4px, with 20px lines, on both
surfaces (the geometry table in `check-share-presets.py` keeps the two in step).

The card is printed on one of four paper stocks — `ink`, `oxblood`, `forest`,
`slate` — chosen from `Card stock` / `CARD STOCK` chips. There is deliberately no
black stock: the user's artwork is black, and a night card swallowed it. A stock
must be paper, and `check-share-presets.py` fails on any stock whose card or sheet
is darker than paper, as well as on a table that drifts between the two renderers. A stock moves paper,
ink and chart panel together; every text pair is contrast checked in
`check-share-presets.py`, which also fails if the web table and the Kotlin
`TradeCard.themes` list drift apart. The artwork catalog and the journal-chart
strip are single rows that scroll sideways with snap points, and every artwork
tile has a fixed cell, so a tall piece cannot stretch the dialog.

Native (`JournalShareCard.kt`) and web (`js/share-card.js`) share the palette,
the geometry constants, the field labels and the wording; `check-share-presets.py`
fails when either side drifts. Native keeps its FileProvider/`ACTION_SEND` PNG
flow and adds **Save image**, which writes the PNG into `Pictures/Yildirim`
through MediaStore (app-private Pictures folder below Android 10, so no storage
permission is ever requested); the web dialog keeps Save PNG (works without Web
Share) and Share PNG (system sheet when files are supported, PNG download
otherwise).

**Images never taint the card.** The card is a canvas: one cross-origin `<img>`
drawn without CORS headers makes `toBlob` throw, which is what produced
*"This external image cannot be exported"*. So an image is only drawn once its
bytes are in hand as a blob URL — same-origin paths are fetched directly, and a
third-party link is fetched directly when it allows it, otherwise the **phone**
fetches it and answers a PNG (`GET /api/journal/image?url=…`, re-encoded at a
2400px long edge, behind the same bearer token). If neither can read the link,
the block fails with a reason and a next step instead of poisoning the export.

Vazirmatn Regular (SIL OFL, `licenses/Vazirmatn-OFL.txt`) is bundled in
`res/font`, served to the dashboard at `/fonts/vazirmatn.ttf` and used by both
renderers, so Persian notes look the same in the APK and in the browser.

```sh
node --experimental-default-type=module tools/tests/share-card.mjs
node --experimental-default-type=module tools/tests/share-card-raster.mjs   # needs @napi-rs/canvas
node tools/tests/share-card-sheet.mjs
python3 tools/tests/check-share-presets.py
```

`share-card-sheet.mjs` drives both Share result surfaces against a phone that
guards `GET /api/journal/images/{name}` with the pairing token. A chart stored on
the phone is only readable through `api.url`, and the Bento sheet used to hand
`readImage` the bare path — the fetch answered 401 and the whole preview failed
with "Preview unavailable.". Both surfaces now go through `shareChartSrc()`.

Coverage: model derivation (journal-only fields, no fabricated PnL, sign →
result), canvas commands for every block, hidden empty blocks, 1200×934 export,
artwork catalog, the Levi entry, no upload picker, the filled chart panel, card
stocks, the relayed third-party chart, optional name, PNG save/system-share fallback,
manifest/asset hashes, WCAG AA contrast for every text token, matched JS/Kotlin
geometry and wording, and the Vazirmatn wiring. The raster test draws the real
card for all eleven artworks plus the empty card with the bundled fonts.

The **preview** is fitted, not poured into the dialog: at full width a 1200×934
card is taller than the window it is shown in, so its bottom edge — the last of the
chart and the footer — fell below the fold and the card had to be scrolled to be
believed. The web caps it (`max-height`, `width: auto`); the app fits it
(`heightIn(max = cap)`, `aspectRatio`, a share of the screen height).
`share-card-raster.mjs` also asserts the rows under the chart are still card and not
panel, so the block cannot grow out of its 508+340 slot without a failure.

DOM tests mock the canvas and the artwork pixel pass: they do NOT verify real
PNG pixels, font metrics, browser downloads or Android rendering. Device checks
are still required: compare native and web exports, switch artwork and chart,
enter long Latin/Persian notes and names, negative/missing PnL, and verify
share-target permissions. No Android build or real share intent has been
exercised in the sandbox.

Replacement artwork regression: `tools/tests/share-artwork-hashes.json` records
the original bytes of all eleven requested images. The asset guard checks the
catalog, file set and SHA-256 for each image, ensuring no generated character
remains and no supplied artwork/signature is silently modified. The same shared
catalog feeds both Android and web without changing export logic.

## Market sessions and the pre-trade sheet

```sh
node --experimental-default-type=module tools/tests/remote-dashboard.mjs
python3 tools/tests/check-sessions-checklist.py
```

Both screens are new, and neither is a picture: the hours are read from each
city's own zone (`Australia/Sydney`, `Asia/Tokyo`, `Europe/London`,
`America/New_York`) at the request instant, so London's clocks change without a
code change, and the `24-HOUR VIEW` bars, the "now" rule and the overlap band
are all placed from the same minute offsets — 690/1440 of the track for London's
11:30, 80.5% for a 19:19 clock. New York wraps past midnight, which is why it
draws two bars and why the overlap is an intersection of segments rather than of
a start/close pair.

The sheet is one store: Android `SettingsStore` (`pre_trade_checklist_json`)
persists `{checked, pair, setup, timeframe, items}`, `PUT /api/checklist`
writes the whole ticked set on every change (so two open tabs cannot merge their
way into a wrong score), `RESET` is an explicit `{reset:true}`, and every write
broadcasts `checklist.changed` to the open browsers.

In the app both are **destinations of their own**, with their own icons in the
menu, in the order the website's sidebar lists them: Markets, Alert, Journal, News,
**Sessions** (`clock`), **Checklist** (`checklist`), AI, Settings. They spent a
while as chapters at the bottom of Markets, divided by `MarketsFeatureBreak` — a
hairline rule and a 36sp Fraunces heading — and came back out for a simple reason:
a heading inside a scrolling list is not a place you can link to, remember or
return to, and the phone had drifted away from the browser, which never stopped
treating both as pages.

The sections themselves still bring **no scroll container**: `SessionsSection()`
and `ChecklistSection()` are rendered whole inside a `verticalScroll` Column that
the destination supplies, which is what keeps them usable in either position. The
header names them the way the browser does — `Market Sessions`, `Pre-trade
Checklist` — and `check-sessions-checklist.py` asserts the pair is a destination
*and* absent from Markets, so neither can appear twice.

The sheet is **editable on both surfaces, and visibly so**. The phone used to put
that behind a 9.5sp `EDIT` written in the muted colour — it read as part of the
label. It now has a bordered `EDIT` / `DONE` button beside the title, a pencil and
a red bin on every question while it is on, and an in-place field for rewording the
label where it stands. **Remove is immediate and undoable** (a six-second
`UNDO` strip beside the list, `insertItem` puts the question back in its slot).

**Adding** is not behind the toggle at all: `ADD A QUESTION` is a card between the
score and the questions it feeds — one field, the heading the question is filed
under, and `SUGGESTED`, a bank of eighteen questions a tap each. The bank lives in
`PreTradeChecklist.SUGGESTIONS` and is **filtered against the sheet**, so it never
offers a duplicate; the phone sends the filtered list as `suggestions` in
`GET /api/checklist` and the browser renders exactly what it is given rather than
keeping a second copy. The nine shipped defaults are untouched.

`check-sessions-checklist.py` guards the zone table, the nine default ids in three
groups, `READY` at 9/9, the editable list (add / rename / remove / restore / undo),
the suggestion bank (unique, real groups, no overlap with the nine), the
always-open add section on both surfaces, the two Markets-section headings, the
nav *not* carrying them twice, and the absence of a second copy of the sheet in
the browser.

Still device-only: real DST transition days, the phone's 24-hour clock setting
(the sheet follows the phone's zone but prints 24-hour labels), and the sticky
`N LEFT TO CHECK` bar under a keyboard plus the navigation bar.

## The sidebar

```sh
node --experimental-default-type=module tools/tests/nav-sidebar.mjs
```

The menu is the one piece every page goes through, and it is drawn from the
phone's registry rather than written by hand: `nav-sidebar.mjs` boots the real
shell against a stubbed phone and asserts that the rows are the registry's own
order (then `Every endpoint`, last), that each row carries a line icon from the
button set and a mono label naming the feature — no Orkhon runes, which are
decoration and cannot be read at 13px — that each count chip is that feature's
operation count with the total on `Every endpoint`, that the two groups are
`THE APP` and `THIS SERVER` in that order, and that clicking a row moves the one
filled pill without reloading the page.

The shapes come from the sidebar mock: a 300px column, 46px pills with a 10px
radius, the group title aligned to the icons, and the open page as the only
filled pill — the same ink a button uses. There is one layout at every width now,
because there is one drawer: the phone-width strip that used to replace the column
is gone with the column itself.

## The menu

```sh
python3 tools/tests/check-nav-icons.py
node --experimental-default-type=module tools/tests/nav-sidebar.mjs
```

**The menu is hidden, on both surfaces, and opens from one button in the header.**
The phone lost its bottom bar (a horizontally scrolling strip with a 62dp floor per
item, so six destinations needed 372dp on a 360dp phone — it slid under the thumb
and the selected item could sit half off screen) and its wide-screen rail. Both are
replaced by one drawer hung off the left edge: open it is a 268dp panel of the
eight destinations, dragged back past the middle (or flicked) to dismiss. The
website is the same object: `.nav` is `position: fixed` and `translateX(-100%)`
until `.is-open`, and `Escape` closes it.

**There is no tab, no grip and no invisible band — only the button.** The history
is a straight line of rejections: a 46×78dp handle with a chevron standing on the
page at mid-height (*this part is too big*), then an invisible 24dp band that could
only be dragged, and now nothing on the page at all — a square button in the
top-left of the header, styled like the one circled in the screenshot the user
sent: the `menu` icon, `38dp`, rounded `10dp`, a `1px` outline on the panel colour,
left of the logo. Both clients draw it from the same `menu` path in `ICONS` /
`LineIcons.kt`. The phone gets it from `MenuButton` in `AppScaffold.kt`, placed in
both header variants (AI and Settings return early with their own row and would
otherwise have no way back); the browser gets it from `.topbar__menu`, which also
carries `aria-expanded` and `aria-controls="app-nav"`.

The drawer's open flag lives in the scaffold (`var menuOpen by remember`), not
inside the panel: the header owns one end of it and `AppDrawer(open, onOpenChange)`
the other, so the button, a settled drag and a chosen destination all move one
state and the panel follows with `LaunchedEffect(open)` — there is no second copy to
drift. The browser's version of that is `setMenu`, which updates the toggle and is
called by the route change as well as the button.

**Choosing a destination closes the menu** on both surfaces: `settle(false)` runs
before `onSelect` on the phone, and `navItem` calls `setMenu(false)` before
`router.go(id)` in the browser. A hash change from back, forward or a deep link
closes it too — it used to stay open over the page the tap had just opened.

Two things made the browser's button look dead, and both are still guarded. A press
that landed inside the 20px edge pull started a drag — the button sits 22px in, so
a phone width put it inside the band — and the drag's state write ran on the next
frame, *after* the click that followed it, so the drawer opened and shut in the same
instant. Now a press on a control belongs to that control, and only a drag that
actually moved writes the drawer's state (a flag cleared on the next tick was
already gone by the time the click arrived — timing is the only reliable test). And
the panel used to hang off a hardcoded `57px` header: when the header wrapped it
covered the very button that opens it, so it could not be closed. The panel and its
scrim now hang off `--topbar-h`, measured from the real header, and the panel
carries its own close button, so closing never depends on the header being
reachable.

Nothing scrolls sideways and nothing is left laid out in place of the menu: an
off-canvas menu that is still a grid column would push the page around at every
width.

The icons are the browser's. `LineIcons.kt` holds the same 24-unit path strings as
`ICONS` in `js/ui.js` (1.6 stroke, round caps, no fill) and parses them once with
`PathParser`, so `markets` is `indicators` on both surfaces instead of Material's
filled bolt. `check-nav-icons.py` compares the two tables name for name and path
for path — a divergence is a failure, not a style note.

**Every tab is built from zero.** `TabReveal` wraps each destination; it fades the
page up from nothing and hands the cards and section labels in it a queue number,
so they arrive 45 ms apart to a cap of 12 steps (540 ms) and rise 28px into place.
A `LazyColumn` hands out its own items, so the page-level fade is what covers
markets; the card stagger is what makes the rest read top to bottom. Because the
NavHost disposes the destination it leaves, the counters start at zero on every
visit.

**The lesson the three handles left behind**: the control you can see has to be the
thing under the finger. The phone's first handle was 24dp wide with the transparent
edge band emitted *after* it, so 20 of its 24dp belonged to a box with no click
handler — the chevron you could aim at did nothing. Both later shapes were rejected
for standing on the page at all, which is why the button now lives in the header
where a thumb looks for navigation. What is left of the gesture is a pull on the
window's left edge in the browser and a drag on the panel itself: neither draws
anything, so neither can be aimed at by mistake.

Still device-only: how the header button feels at 38dp next to the 34dp logo on a
narrow phone, and whether a menu with no visible edge handle is discoverable enough
on a phone — the button is the answer to that, but it is not measured on hardware.

## The analysis page

```sh
node --experimental-default-type=module tools/tests/remote-dashboard.mjs
python3 tools/tests/check-analysis.py
python3 tools/tests/check-scroll-anchors.py
```

**Stepping the calendar must not move the page.** Every control on this page
repaints it — a range, a filter, a month. `render()` empties the container before
it refills it, an empty document has no height, and the window clamps its scroll
to zero: pressing `›` on the calendar threw the reader to the top of a page they
had scrolled down to reach it. The repaint now goes through
`renderKeepingPlace` (`ui.js`), which records `scrollX`/`scrollY` and the focused
control's `data-place`, renders, then puts both back — focus with
`{ preventScroll: true }` so restoring it cannot undo the restore above it. The
month chevrons mark themselves `calendar-prev` / `calendar-next`, so focus returns
to the one that was pressed. The checklist's tick had the identical defect and the
same fix; `check-scroll-anchors.py` guards both, and the smoke test proves the
focus half at runtime (the scroll half needs a real window).

`Analysis` is a destination of its own — the journal links to it instead of
opening a workspace inside itself — and it is one page rather than three tabs:
the headline, six figures, the equity curve with its win/loss and long/short
companions, weekday / session / daily breakdowns, the strategy table beside the
reading of it, and the deeper cuts (pair, distribution, streaks, extremes, the
calendar's selected day) underneath.

Every number is printed from `GET /api/journal/stats`, which is
`analyzeJournal()` on the phone. The page formats and draws; it does not decide
what a win rate is. To hold that line the stats grew four fields — `maxDrawdown`,
`avgR` over the trades that recorded a risk, `longPnl`/`shortPnl`, and
`sessionBuckets` — plus `grossProfit`/`grossLoss` on every bucket, so a strategy
can print its own profit factor instead of a rate pretending to be one. The
buckets also gained `winRate`, which is what the table's meter shows.

Sessions deserve the footnote the panel carries: a trade stores a date, not the
hour it was taken, so the phone attributes it with `MarketSessions.openAt()` — the
first floor open when the record was written — rather than inventing a time. The
range chips send `?days=7|30|90`, filtered on the trade's own journal date; the
pair/outcome/search filters are the ones the journal already had.

`check-analysis.py` guards the arithmetic boundary (no `js/analysis.js`, no
`createAnalysis`, no rate or average computed in the browser), the four new
fields and their serialisation, the bucket gross legs, the session attribution,
the feature registration, and that the stats route answers `?days=`.

## English UI / Persian user text

```sh
python3 tools/tests/check-persian-rtl.py
node --experimental-default-type=module tools/tests/remote-language.mjs
```

The UI is English-only and LTR; there is no language switch or runtime catalog.
Persian and Arabic user-authored text remains supported with the bundled variable
Vazirmatn font (OFL) and per-text RTL direction. URLs, symbols, prices, codes,
charts, and the surrounding UI remain LTR. The guard checks that a translation
catalog is not wired into the app, while the browser test checks the fixed
English UI and technical LTR isolation.

## Remote Access local name

```sh
python3 tools/tests/check-remote-hostname.py
node --experimental-default-type=module tools/tests/remote-hostname.mjs
```

The source guard checks the real `.local` A-record advertiser (not a service-only
NsdManager registration), multicast permission/lock, persisted name, IPv4 network
refresh, authenticated rename endpoint, IP fallback and both settings surfaces.
The DOM test edits the name while heartbeats arrive, checks the actual fallback
port, pairing link/QR after readiness, a DHCP address change, and a name conflict.
These fixtures do not replace an on-device test: connect a computer and phone to
the same Wi-Fi, start Remote Access, wait for READY, open `http://yildirim.local:8080`,
then change the phone's IP and confirm the name follows. Also verify Stop releases
the multicast lock and the name stops resolving after the client's DNS cache expires.

## Kotlin without a compiler

```sh
python3 tools/tests/check-kotlin-syntax.py
```

There is no Gradle toolchain here, so a Kotlin slip — the kind that costs one
character, like a `}` dropped at the end of a function — is discovered by whoever
runs the build, and kotlinc reports it at end-of-file with a line number that
points nowhere near the mistake. This walks every `.kt` file and reports
unbalanced `{}`/`()`/`[]`, the line whose block never closed, and mismatched
closers.

The same pass also catches the other shape that produces a wall of errors in
files that are fine: a working copy out of sync with the repository. A file
written twice, still holding merge markers, emptied, or importing an internal
symbol nothing declares — each of those makes a whole file's declarations
disappear, and every file that imported them fails with "unresolved reference".
If the build ever reports dozens of those, run this first: it names the file.

It is a tokenizer, not a compiler: comments, `'c'`, `"..."`, `"""..."""` and the
`${...}` templates nested inside them are all handled, which is what keeps it
honest about Compose files (`"${if (x) "a" else "b"}"` would defeat a plain
character count). It will not tell you about a type error — only the build can.

**A PorterDuff xfermode is not a canvas blend mode.** The artwork is drawn with the
browser's `multiply` blend, and the app copied that as
`xfermode = PorterDuffXfermode(PorterDuff.Mode.MULTIPLY)`. PorterDuff's multiply is
`[Sa * Da, Sc * Dc]`: where the source is transparent it does not leave the destination
alone, it *erases* it. The artwork layer's transparent part is exactly the faded left and
bottom edge the whole effect depends on, so the phone printed a dark rectangle with a
hard edge that hid the notes, while the browser printed a drawing melting into the paper.
The multiply is done on the pixels now (`lifted * card / 255` against the card colour the
artwork sits on) and the layer is drawn with plain src-over, so its alpha fades blend the
way the browser's do. `check-share-presets.py` fails on a `MULTIPLY` xfermode.

**The first type error it could not see**, kept here because it cost a build:
`Canvas.drawBitmap` has three overloads and none of them takes a `RectF` as the
*source* rectangle — the source is whole pixels, `Rect`, and only the destination
may be `RectF`. Drawing the share card's cropped chart with
`RectF(0f, sourceTop, …)` reads perfectly and fails to compile with "None of the
following candidates is applicable". The chart's source rectangle is now a `Rect`
built from `roundToInt()`ed edges, and `check-share-presets.py` fails if it goes
back to a `RectF` source. Look up the overload list before trusting a Canvas call
that has one: the compiler is the only other reader of this code.

## Two-stage alert / market structure

With the local `kotlin-compiler` npm package and a Java runtime available, run:

```sh
npm install --no-save --package-lock=false kotlin-compiler
bash tools/tests/run-market-structure.sh
bash tools/tests/run-alert-engine.sh
python3 tools/tests/check-two-stage-alerts.py
node --experimental-default-type=module tools/tests/alert-conditions.mjs
```

The pure Kotlin fixture checks both MSS directions, sweep/invalid-break rejection,
FVG and break-distance filters, pivot separation, duplicate candles, and parity with
the bundled Pine study on seeded synthetic bars. It also checks the Pine smart-label
and descending-loop support. `run-alert-engine.sh` runs the production factory and
engine against in-memory adapters: ordinary crossings, conditional arming, both MSS
directions, no duplicate/stale firing, and partial-edit mode preservation. The
Python check exercises the 7→8→9 migration and claim SQL in SQLite and verifies
the supplied Pine file's hash. The jsdom test checks both web form choices and
create/edit payloads. These are not Android device, network-feed, Room
instrumentation, or notification delivery tests.

The library study is the supplied Pine source unchanged. Alerts use its market
structure and FVG rules plus additional alert-only filters: minimum spacing between
successive same-side pivots (ATR and bars), and minimum close distance past the
level (ATR). Condition defaults to none, so a normal price crossing fires without
structure confirmation. When selected, the alert starts after zone touch and uses
independent one-minute feeds, never the chart feed. It treats the candle containing
the touch as warm-up
and waits for the next bar as proof of a completed candle. A long feed outage that
exceeds the 5,000-bar history window is flagged instead of silently skipping bars;
editing an alert starts a new watch. Resuming a paused alert also starts a new watch.
The v8 release had no condition selector: at upgrade its alerts return to ordinary
price mode and any old five-minute checkpoint is cleared. Pre-v8 price alerts
upgrading directly also remain ordinary alerts. Existing targets that have already
been reached may therefore fire on the next price check.

## Indicator library and timeframe scope

`tools/tests/run-indicator-scope.sh` compiles the real store and migration with
in-memory Android/Room test doubles. It checks that the user's saved v5 script
survives, the retired bundled v6 is not re-seeded, legacy rows are retained,
partial migrations can retry, distinct configurations and intentional duplicates
survive, symbols remain isolated, and detachments do not reappear on another
interval. Install `kotlin-compiler` as above and set `JAVA_HOME` if needed.
`node --experimental-default-type=module tools/tests/indicator-timeframe.mjs`
checks that the browser runs an attachment on the selected interval; the dashboard
fixture also exercises timeframe changes under frequent chart updates. These are
not Android Room instrumentation or live-feed tests.

## Chart wheel and vertical drawing

`node --experimental-default-type=module tools/tests/chart-wheel-drawings.mjs`
checks horizontal wheel zoom on the plot/time axis (including anchoring and
preserving prices), vertical wheel zoom on the price axis, an unrestricted mouse
crosshair past the last candle, a clean plot, and preservation of user drawings
and alerts. It also checks placement and cancellation of vertical levels.
`chart-candle-resolution.mjs` checks backing-pixel alignment and proportional
candle widths at high zoom. `chart-device-resolution.mjs` exercises device-pixel
sizing, zoom/DPR changes, fallback, the resolution cap and 3x PNG export.
`chart-device-resolution-browser.cjs [dpr]` checks the real Chromium canvas and
PNG dimensions at a chosen device scale factor (e.g. 1, 1.25, 1.5, 2 or 3).
The JavaScript tests require jsdom; they are not physical-device tests.
`chart-fullscreen-browser.cjs [desktop|mobile] [real|fallback]` uses Playwright
and @sparticuz/chromium to exercise the fullscreen chart alert dialog, Escape and
saving with a mock API, both in browser fullscreen and the CSS fallback. System
libraries required by the Chromium package must be present; this is not an Android
app test or a live-backend test. `python3 tools/tests/check-chart-fullscreen.py`
checks the native dialog and alert overlay wiring at source level only; window
coverage, cutouts, keyboard and orientation still require an Android device.

## Market toolbar and Remote Access

`remote-dashboard.mjs` checks the vertical drawing rail beside the plot, including
normal and fullscreen layouts, plus the icon-only pinned-tool overlay (no text
labels), favorites-only quick timeframe chips and the full interval list, and Replay.
It also checks the responsive command bar, split panes and fullscreen layout.
`remote-hostname.mjs` and `check-remote-hostname.py` check that the direct IP
fallback remains available while the loopback and verbose connection descriptions
are removed.

- `JAVA_HOME=... tools/tests/run-native-drawing.sh` compiles the native extended-line and Fibonacci geometry with a small JVM Offset stub. This does not replace an Android build or touch/fullscreen test on a device.
- `node tools/tests/chart-background.mjs` checks indicator table text and per-bar background alpha in the real web canvas renderer, as well as the chart background/export resolution. `remote-dashboard.mjs` also checks these indicator outputs reach that renderer from the view's run response.

### Live chart and minute intervals

- `node tools/tests/chart-live-transition.mjs` runs the real canvas renderer on controlled animation frames, checking visual retargeting, actual price labels, rollover/timeframe snaps and idle cleanup.
- `JAVA_HOME=... tools/tests/run-live-candle.sh` tests the native interpolation math with Kotlin/JVM, including double precision and retargeting.
- `JAVA_HOME=... tools/tests/run-coalesced.sh` exercises the production coalescer with the real coroutines runtime and checks that live events stay ordered and the latest is flushed.
- `python3 tools/tests/check-live-chart.py` checks native/server interval and shared-selection wiring. `remote-dashboard.mjs` checks selection of 1M, 3M and 30M, and stability of the scrollable interval rail on live ticks.
- `node tools/tests/chart-3m-time-axis.mjs` checks that time-axis labels match the actual 3-minute candle times.

The JVM and source guards are not Android device, Compose rendering, or live TradingView feed tests.

### Editable checklist groups and drawing cancellation

- `JSON_CLASSES=/path/to/org-json-classes JAVA_HOME=... bash tools/tests/run-checklist.sh` exercises the production Kotlin model with a compiled org.json dependency: legacy/default/custom JSON, round trips, group deletion and ticks, empty groups and restore. Android provides org.json at runtime.
- `node tools/tests/checklist-browser.cjs` uses Playwright and Chromium with a mock API to test nested scrolling on tick/editor edits, group changes and confirmation, and save failure/retry.
- `chart-wheel-drawings.mjs` also exercises right-click cancellation and preservation of existing drawings. Native gesture behavior still requires an Android device.

### Timeframe viewport continuity

- `node --experimental-default-type=module tools/tests/chart-timeframe-viewport.mjs` exercises the real web renderer with mocked canvas, including zoom, relative pan, manual price scale, empty/partial loads, instrument changes and manual reset.
- `node tools/tests/chart-timeframe-browser.cjs [desktop|mobile]` exercises the actual canvas in Chromium, including normal and fullscreen chart viewports, with fixture data.
- `python3 tools/tests/check-chart-timeframe-viewport.py` checks the native normal/fullscreen Compose wiring at source level. On-device gesture and feed testing is still required. Pan is retained in candle slots relative to the latest data; different timeframes inherently represent different time ranges.

### Drawing selection, editing and notes

- `node --experimental-default-type=module tools/tests/chart-drawing-edit.mjs` tests the real web renderer's selection handles, resizing, per-object notes, undo/redo, single deletion and clear-all.
- `node tools/tests/chart-drawing-browser.cjs [desktop|mobile]` exercises normal/fullscreen selection, per-drawing line/fill/opacity/width persistence across reload, mouse/touch toolbar dragging, note editing, resize, single deletion and phone-side deletion refresh in Chromium using a fixture API.
- `JSON_CLASSES=... JAVA_HOME=... KOTLINC=... bash tools/tests/run-chart-drawing-edit.sh` exercises the native data-space editing function and production drawing JSON codec against legacy and new records, including style persistence and validation. Compose interaction, fullscreen/keyboard layout and real device synchronization still require Android tests.

### Cross-timeframe drawings and candle appearance

- `node --experimental-default-type=module tools/tests/candle-appearance.mjs` checks the canvas body, border and wick colors/visibility independently and previous-close direction.
- `node tools/tests/chart-appearance-browser.cjs [desktop|mobile] [pending]` tests the settings and presets in normal/fullscreen Chromium, legacy browser drawing migration, cross-timeframe boxes, and (with `pending`) offline legacy reconciliation against server additions and deletions. The API is mocked.
- `JSON_CLASSES=... JAVA_HOME=... KOTLINC=... bash tools/tests/run-candle-appearance.sh` tests the production native appearance JSON, legacy fallback and presets. `run-chart-drawing-edit.sh` tests migration and deletion with the native drawing codec. Android build, Compose and real device/feed/sync testing are still required.

### Native drawing edit compilation

- `JAVA_HOME=... KOTLINC=... bash tools/tests/run-native-edit-compile.sh` extracts and compiles the production selection/edit gesture block with Kotlin/JVM pointer stubs. It checks nullable drawing types and drag, tap, cancellation and multitouch behavior. This does not replace an Android build or device test.

### Price plot and vertical scale

- `node --experimental-default-type=module tools/tests/chart-price-area.mjs` checks real canvas clipping for candles, drawings and indicator boxes, bottom-of-plot panning, and the absence of the built-in volume histogram.
- `chart-wheel-drawings.mjs` checks deep price-axis compression, the anchored price, reversal, and crosshair/drawing alignment in the plot margins.
- `JAVA_HOME=... KOTLINC=... bash tools/tests/run-native-price-area.sh` compiles the production Kotlin price geometry and scaling with stubs, testing the optional indicator pane and deep zoom. This is not an Android build or device test.
- `node --experimental-default-type=module tools/tests/indicator-chart-errors.mjs` checks that chart indicator execution and connection errors are visible, other successful overlays still render, and errors clear after recovery or a timeframe change. These are mocked API tests, not tests of a user's Pine script.
- `node --experimental-default-type=module tools/tests/chart-drawing-preferences.mjs` verifies per-tool line/fill/opacity/width defaults across chart recreation, global overrides, and corrupt browser storage. `chart-drawing-browser.cjs desktop|mobile` exercises real selection, reload, new shape inheritance and a compact responsive toolbar. These preferences are local to the browser/origin, not phone settings.
- `chart-device-resolution.mjs` also checks indicator box borders against the physical pixel grid at fractional and high DPRs; `chart-device-resolution-browser.cjs` checks actual Chromium canvas sizing and export.

### Pine array iteration

`JAVA_HOME=/path/to/jdk KOTLINC=/path/to/kotlinc bash tools/tests/run-pine-for-in.sh` compiles the actual Pine engine and exercises v5/v6 `for value in array` and `for [index, value] in array` statement loops: empty arrays, nested/shadowed loop variables, break/continue, live array mutations, boxes, invalid inputs and execution limits. The test fixtures are not the user's Order Block script; they cannot establish that the rest of that script is supported.

### Horizontal chart compression and six-colour preset

- `node --experimental-default-type=module tools/tests/chart-horizontal-compression.mjs` and `node tools/tests/chart-horizontal-compression-browser.cjs desktop|mobile` test time-axis dragging, wheel, pinch, compression beyond the loaded data and reversal without creating candles.
- `JAVA_HOME=/path/to/jdk KOTLINC=/path/to/kotlinc bash tools/tests/run-native-time-scale.sh` compiles the production time-scale math and exercises incremental drag/pinch, anchor stability, bounds and price-scale preservation. This is not an Android UI/device test.
- `bash tools/tests/run-candle-theme.sh` tests the real preset/model with a JSON compile stub; `chart-appearance-browser.cjs desktop|mobile` checks the six swatches and active-state behavior using a mocked phone API. A real Android/DataStore/HTTP integration test remains necessary.
- `chart-wheel-drawings.mjs` checks that the in-progress alert placement line remains black across theme accents, without changing saved alert or drawing colours. `python3 tools/tests/check-alert-placement-color.py` guards native placement line/chip wiring; it is not an Android rendering test.

### Drawing Phase 1 additions

- `node --experimental-default-type=module tools/tests/drawing-phase1.mjs` tests the web data-space geometry and bounded history modules.
- `node --experimental-default-type=module tools/tests/chart-drawing-edit.mjs` exercises canvas interaction, eight rectangle handles, keyboard undo/redo and two-click placement using jsdom.
- `bash tools/tests/run-drawing-phase1-native.sh` compiles the real Android-free drawing geometry, timestamp mapping and history against a small Kotlin model stub. Set `KOTLINC` and `JAVA_HOME` as needed. This is not an Android build or device test.
- `node tools/tests/chart-drawing-browser.cjs [mobile]` exercises mocked desktop/mobile Chromium, including two-point mouse/touch placement. It does not test the real Android HTTP server or concurrent edits.

Architecture and outstanding Phase 1 release blockers are documented in `docs/drawing-phase1.md`.

### Drawing management (Phase 2 progress)

`chart-drawing-edit.mjs` checks position lock, protected deletion, duplicate IDs,
clear-unlocked and undo. `chart-drawing-browser.cjs` checks lock/unlock and
duplicate through the selection toolbar with mocked HTTP responses on desktop
and mobile. `run-native-edit-compile.sh` also tests the locked gesture guard.
These are not Android UI or live cross-device persistence tests; see
`docs/drawing-phase2.md`.

### Drawing multiple selection and groups

- `node --experimental-default-type=module tools/tests/drawing-phase1.mjs` covers group bounds, all eight resize directions, degenerate axes, clamping, lock, cloned IDs/group partition, brush data and history comparison.
- `node --experimental-default-type=module tools/tests/chart-drawing-edit.mjs` covers selection, group moves, resize and cancellation, duplicate and shared count limit, bulk style, protected locked groups, grouping, ungrouping, undo/redo and rejecting groups with mixed synchronization scopes.
- `node tools/tests/chart-drawing-browser.cjs [mobile]` exercises multi-select, resize, bulk style, duplication, grouping, mocked API payloads and reload in Chromium; mobile uses touch emulation.
- `bash tools/tests/run-drawing-phase1-native.sh` tests the production Kotlin group operations against model stubs. `bash tools/tests/run-native-group-gesture.sh` compiles and tests the production group/multi-select and resize gesture extracted with pointer stubs. Neither substitutes for an Android build/device test.

See `docs/drawing-phase3.md` for behavior, sync restrictions and verification limits.

### Long and short position drawings

- `node --experimental-default-type=module tools/tests/chart-position.mjs` covers one-click 1:1 long/short placement, level handles, clamping, locking, group resizing, history, cancellation and canvas labels.
- `node tools/tests/chart-drawing-browser.cjs [mobile]` additionally creates both position tools, tests numeric validation and mocked API reload in Chromium; mobile uses touch emulation.
- `bash tools/tests/run-drawing-phase1-native.sh` covers production position and group geometry; `bash tools/tests/run-native-position-placement.sh` compiles the native placement builder extracted from `PriceChart.kt`. `JSON_CLASSES=... bash tools/tests/run-chart-drawing-edit.sh` checks the real native JSON model, including long/short persistence and invalid position rejection. None of these is an Android build, device interaction, real HTTP/DataStore or broker test. See `docs/drawing-positions.md`.

### Pine array sorting

`JAVA_HOME=/path/to/jdk KOTLINC=/path/to/kotlinc bash tools/tests/run-pine-sort.sh` compiles the Pine engine and tests numeric/string `array.sort` and `array.sort_indices`, including both `order.*` constants, method/named calls, default order, missing/empty values, validation and execution budget. User-defined-type sorting/`sort_field` is not implemented. This fixture is not the user's device-stored indicator, and does not establish that the rest of it is supported.

### Position price-following display

`node --experimental-default-type=module tools/tests/chart-position-trace.mjs` tests entry and first stop/target touch inference, stop-first ambiguity, gaps, frozen exits, cache invalidation, live updates, neutral/hover/selected fills, and absence of a position perimeter using mocked canvas data. `node tools/tests/chart-position-trace-browser.cjs` exercises hover and tracking in real Chromium with fixture candles. `bash tools/tests/run-native-position-trace.sh` compiles the production touch helper and `bash tools/tests/run-native-position-render.sh` compiles the actual position-rendering branch with drawing stubs. None of these verifies an Android Compose build/device or the live feed. See `docs/drawing-positions.md` for OHLC/history limitations.

### Historical data / backtest groundwork

`bash tools/tests/run-backtest-simulation.sh` compiles and tests the pure Kotlin simulation with a stub Candle. Neither is connected to the chart; see `docs/backtest-history.md` for scope and assumptions.

### Android on-device historical replay

The HistData protocol/retry/refresh harnesses (`run-histdata-*.sh`, `histdata-sqlite.py`, `histdata-prepare.py`, `tools/histdata/`) were deleted with the provider itself: the replay now reads Dukascopy day files, and `check-replay-timeframes.py` pins that URL shape, the 24-byte record layout and the LZMA reader. Use `run-native-replay.sh` for the focused state/prompt JVM-stub test below. Neither is an Android build. See `docs/backtest-history.md` for limitations and unverified real-device/network behavior.

### Pine table merging

`bash tools/tests/run-pine-table-merge.sh` exercises the production v5/v6 interpreter with positional/named/method merges, rectangle validation, table recreation and layout semantics. `bash tools/tests/run-native-pine-table.sh` compiles the production drawing branch with stubs and checks covered cells and borders; it is not an Android build. `node --experimental-default-type=module tools/tests/chart-pine-table-merge.mjs` exercises the browser chart with a mocked canvas. The user's device-only indicator has not been executed by these fixtures.

### Candle-close clock and compact mobile count

`node --experimental-default-type=module tools/tests/candle-countdown.mjs` and `bash tools/tests/run-native-candle-countdown.sh` check the clock calculations, boundary, stale/future bars and every shared intraday interval. `node tools/tests/chart-countdown-parity.mjs` parses `ChartTimeframes.kt` and asserts that the web duration agrees with `ChartTimeframe.barMs` for all 17 chips, including `2M`, `10M`, `45M`, seconds and multi-hour bars. `node tools/tests/chart-countdown-browser.cjs` uses fixture candles in Chromium to check ticking for `1M`, `2M` and `5S`, a future-bar wake at its open, expiry, position on the price axis and the actual loaded Fraunces KPI font. `bash tools/tests/run-native-candle-render.sh` compiles the extracted price-chip rendering code against JVM stubs; `python3 tools/tests/check-chart-clock-ui.py` is a source guard for the compact count, all phone chart call sites and native clock wiring. They are not a Compose/Android device test. The countdown uses the device clock and the nominal intraday bar duration supplied by the phone (`intervalMs` / `barMs`). A future-dated latest bar stays clock-free until its start; the renderer schedules a wake-up at that boundary instead of waiting for another feed update. Expired bars remain clock-free. Daily bars and historical replay have no clock because exchange-session closes are not supplied, and gaps, interruptions and session boundaries can differ from nominal durations; `1D` is the only deliberate clock-free interval.


### Dashboard polish

`python3 tools/tests/check-dashboard-polish.py` guards the compact UI pass: the
redundant `Watchlist & session details` and chart-settings `Hidden instruments`
panels are gone from the DOM while their backing state/API remains, chart settings
section headings are bolder, the `Released` news badge is softly tinted, the AI
console's outer chrome is smaller so the chat stage is taller, and the starred
tools are icon-only, compact, glued to the left edge and draggable on Y only.
These are source guards, not a browser pixel test.

### Web historical replay

`history-web-simulation.mjs` exercises browser simulation. `history-web-ui.mjs` and `history-web-browser.cjs [desktop|mobile]` exercise the floating replay panel and fullscreen entry with mock APIs, including months of preloaded context, the main-chart timeframe selector, one-candle steps, speed control and polling live download/import status. `replay-web-behavior.mjs` checks every shared chart interval, fixed UTC−5 buckets and one-candle aggregation; `check-replay-timeframes.py` guards the same rules across phone Kotlin, browser JS and the extracted routes. `replay-download-range.mjs` pins the download range itself — one month label for a range inside a month, ordered coverage of month and year ends, an empty answer for a reversed or unparsable range, `lastCompleteDay()` as the previous UTC day and the phone's `YearMonth` walk matching the shared `rangeMonths` — and `check-replay-download-parity.py` runs it plus the four-surface comparison (labels, the shared download sentence, no HistData or VPN leftovers, no `2000-01-01` default, no browser surface fetching the catalogue's `periods`, the `cancel` action and the store's `RAISE(IGNORE)`). `replay-instrument-letter.mjs` opens the Bento prompt for real and pins its instrument picker: every mark wears the first letter of the instrument's own name (the old `flower(40, {…})` call dropped every option and left a blank silhouette), the four filters, the search and the tick on the chosen row. `check-bento-replay-sheet-parity.py` holds the phone's Bento prompt to the same pieces — the picker, the month/year calendar with the 36 px rounded-square close button, two full-width action tiles, and an Open that fetches the archive the chosen range still needs (`openWithArchive`). `run-history-route.sh` compiles extracted authenticated history routes with stubs and checks progress access/cleanup, lookback context, one-candle `next` chunks, gap confirmation and download resume. Dukascopy retries are bounded inside `DukascopyDownload.retry`. These do not constitute an Android build, a real device/Ktor integration or a live Dukascopy network test. See `docs/backtest-history.md`.

### User-derived Pine v5 Order Blocks

`JAVA_HOME=/path/to/jdk KOTLINC=/path/to/kotlinc bash tools/tests/run-pine-order-block.sh` executes the separate bundled adaptation of the user's supplied v5 script with synthetic candles and optional local historical EURUSD data. `run-pine-order-block-engine.sh`, `run-pine-geometry.sh` and `run-native-pine-box.sh` test the interpreter and extracted native rendering with JVM stubs. `node --experimental-default-type=module tools/tests/chart-pine-ob-box.mjs` tests web rendering with a mocked canvas. The original user source is retained at `order-block-script/user-original.pine`. See `docs/order-block-v5.md` for close-confirmation, retrospective/no-lookahead limitations, 15m chart requirement and device-test limitations.

### Order Block v5 identity and settings

`bash tools/tests/run-order-block-compat.sh` runs the actual Pine interpreter against the supplied original and the repaired copy, verifying source recognition and preservation of legacy input values. `run-indicator-scope.sh` also exercises one visible entry for the exact known originals, non-destructive attachment suppression, removal/re-addition, and preservation of unrelated scripts with Room/Android stubs. The optional historical sample regression in `run-pine-order-block.sh` checks that increasing the default processed leg count from two to ten finds valid blocks in a 300-bar EURUSD window without changing the filters. None of these are Android device or live-feed tests.

### Module loading (the “page could not be rendered” class)

```sh
node tools/tests/check-modules.mjs
```

Every dashboard file must parse as an **ES module**, because `index.html` loads
`js/app.js` with `type="module"`. `node --check file.js` does not prove that: Node
reads a bare `.js` file as CommonJS, whose body is wrapped in a function, so a
top-level `return` passes there and then fails in the browser. That is exactly how
`views/markets.js` shipped once: `renderIntervals()` was closed one brace too early,
which ended `marketsView`, made the cleanup `return () => {…}` module-level, and the
Markets page rendered “This page could not be rendered — Illegal return statement”
instead of the chart. The script also resolves every relative import against the
bundled assets.

`python3 tools/check-dashboard.py` reports the same two problems (`'}' does not
close anything`, `'return' outside a function`) with file:line, so a contributor
who only runs the Python checks is warned too.

To look at the page itself without a phone:

```sh
node tools/preview-dashboard.mjs        # http://localhost:8080 — sample data
```

It serves `app/src/main/assets/remote/` and the handful of endpoints the Markets
page calls, which makes “does the chart mount?” a browser question rather than an
Android one. The candles, drawings and alerts are generated, so they are a shape to
look at, not market data.

### Split-view indicators and Fibonacci direction

```sh
python3 tools/tests/check-split-view.py
python3 tools/tests/check-native-pane-indicators.py
node --experimental-default-type=module tools/tests/chart-fibonacci.mjs
JAVA_HOME=... tools/tests/run-native-drawing.sh
```

`check-split-view.py` now expects **every** Android pane to receive its own
indicator layers and quick list instead of gating overlays on the focused pane;
`check-native-pane-indicators.py` isolates that wiring (one keyed
`IndicatorsViewModel` per pane, bound to its own feed and unbound on disposal).
`chart-fibonacci.mjs` runs the real web canvas renderer and checks that a drag
starts at 100% and ends at 0%, with the standard retracement levels between.
`run-native-drawing.sh` compiles the same `fibLevelY()` math against a JVM stub;
neither is an Android build or an on-device test.

### Text notes typed on the chart

```sh
node --experimental-default-type=module tools/tests/chart-text-editor.mjs
python3 tools/tests/check-chart-text-tool.py
```

The text tool used to ask for its note with `window.prompt('Text note')` — a
browser dialog that froze the page, ignored the theme and covered the spot being
labelled. It now opens a small card beside the click (`js/drawing/text-editor.js`)
and the chart paints the note behind it as it is typed. `chart-text-editor.mjs`
drives the real `chart.js` in jsdom: a click opens the card and stores nothing
yet; Enter, **Place** and a press elsewhere keep the note, Escape drops it; keys
typed in the card never reach the chart's shortcuts; font, size, weight, slant
and colour land on the drawing and seed the next note; **Edit text** reopens the
same card on a stored note as one undo step; a half-typed note is dropped, not
moved, when the symbol or interval changes. `window.prompt` is replaced by a
counter and must stay at zero. jsdom has no layout, so where the card sits and
how it looks is a browser question — `node tools/preview-dashboard.mjs`.

### Locked drawings, and whose menu a tap opens

```sh
node --experimental-default-type=module tools/tests/chart-locked-drawing.mjs
```

**Lock position** sits right above **Delete** in the drawing menu. A locked
drawing then started no gesture at all, and the menu only opened at the end of a
gesture — so the one row that could unlock it was out of reach, while dragging,
the Delete key, the eraser and **Clear drawings** all skip locked drawings and
nothing on the canvas shows a lock. A note locked by one stray click was stuck
for good. The test pins the way back: one tap on a locked drawing opens its menu,
a drag from it pans the chart, it still resists move/Delete/eraser/clear-all
while locked, and it moves and deletes again once unlocked. The same file covers
the neighbouring complaint: a note lying over a rectangle used to open the
*rectangle's* menu, so **Delete** removed the box and left the note; the tap now
belongs to the drawing that was pressed.

Not covered here, and only checked in a real browser: in the split view the menu
rows of a side pane's drawing used to act on the main chart. `views/markets.js`
now sends them to the chart that owns the selection (`menuChart()`).

### Journal snapshot preview (the box that said “Rendering…”)

```sh
python3 tools/tests/check-journal-snapshot-preview.py
JAVA_HOME=... KOTLINC=... bash tools/tests/run-native-journal-preview.sh
```

On the phone, the SNAPSHOT box of **Send to journal** said “Rendering…” and never
showed the chart. (SEND is a separate path: it waits for the web capture once and
then files the native renderer's picture, so an entry could still get one.) Two
causes, both in Kotlin:

1. The preview was a `produceState` keyed on the sheet's `candles`. On a live
   chart that list is replaced on every tick, so the producer was cancelled and
   restarted several times a second and never reached the line that set the
   picture. (A replay left playing did the same, every 80 ms.)
2. The picture was asked of an offscreen web view first. Every dashboard route
   needs a pairing token, loopback included, and nothing pairs the app's own web
   view, so the page it loaded was the pairing gate; `CAPTURE_JS` polled twelve
   seconds for a hook that could not appear. With desktop mode on, that was
   twelve seconds a tick had to stay away for — and twelve seconds of “SAVING…”
   on every live send.

The preview now lives in `ui/journal/JournalSnapshotPreview.kt`: keyed on symbol,
timeframe, drawings, replay and *whether there are bars to draw* — nothing a tick
changes; the native picture goes up first and the web's replaces it if one ever
comes; every PNG is decoded and deleted in the same breath. `CAPTURE_JS` reports
null at once when the web view holds no token.

`run-native-journal-preview.sh` compiles that production file — not a copy —
against small stand-ins for Android and Compose (`native-journal-preview/`) and
runs it with real coroutines and real IO threads: 400 live ticks start one effect
and one render; a superseded render cannot paint over the newer picture; a chart
with no bars says so instead of promising a picture; a failing source does not
take the sheet down; closing the sheet mid-render, or just as the web picture
lands, leaves `files/journal/` empty. `LaunchedEffect` and `remember` in the
stand-in are a few lines that mimic the two rules the file relies on (restart on
key change, cancel on dispose) — it is **not** the Compose runtime, and none of
this has run on a device.

`check-journal-snapshot-preview.py` is the part that runs without a compiler: no
effect in the sheet or the preview may be keyed on the candles, the key may not
hold them, and the token key in `CAPTURE_JS` must be the one `js/api.js` stores
the token under. When `node` is on the path it also executes `CAPTURE_JS` itself
(unpaired → one null, no timer; paired → the hook's picture, once).

Still true after this change: on a live chart the picture that gets filed is the
native renderer's, because the web capture cannot succeed until something pairs
that web view. That is a product decision (an internal token for loopback), not
a bug fixed here.


## Bento desktop browser coverage

`bento-desktop-browser.cjs` uses real Chromium and the development preview API.
It checks desktop route compositions, seven viewport widths, a closed-by-default
drawer with all navigation links and keyboard focus handling, chart split sizing
and 2× backing stores, fullscreen, replay playback/journal/exit with sample
history, pairing validation, keyboard and palette controls. News checks its
dedicated Orkhon art pool, portrait proportions and foreground copy at each
viewport; Journal/Dossier motifs remain excluded from the calendar. Server status
checks the oversized lime hero, four-metric rail and narrow-screen wrapping. Preview request
payloads are checked for checklist/alerts/Pine/journal/AI/hostname/feedback; all
settings tabs and disabled-feature gates are exercised. Pairing, alert and
journal failure paths must remain retryable. This is not an exhaustive test of
every data-dependent action or a substitute for real-phone integration testing. See
[the Bento UI guide](../../docs/bento-ui.md#browser-regression-test) for setup and
optional screenshots. Do not point its mutation tests at a production phone.

Bento Markets regression coverage also holds chart/preferences responses to
verify immediate route mounting and independent chart readiness, asserts the
removed live-quotes endpoint is not fetched, checks plot/control/action gaps and
available width, and exercises chart 503/retry. Replay canvas CSS/backing height
is checked after resize settles. These are preview-fixture tests, not evidence
that the phone's external chart provider is reachable.

The all-route Bento browser matrix additionally asserts content-sized column
flows, journal search/filter/result gaps, checklist trailing padding, adjacency
of device/session and library/action panels, compact empty screenshot cards, and
absence of desktop wrapper nodes below 721px. Stress fixtures add tall evidence
and library content without mutating server data; viewport round trips verify
mobile source order/search state and empty-result recovery. Fresh browser groups
bound the memory cost of the single-process headless Chromium used in CI.


### Bento workspace revision interactions

```sh
npm install --no-save --package-lock=false playwright-core @sparticuz/chromium
node tools/tests/bento-revisions-browser.cjs
```

Uses the local sample preview and real Chromium. Checks initially closed alert
editing and Classic condition payloads; per-bot saves; removed settings/menu
entries; indicator overlay without route/canvas replacement; grouped/starred
and draggable drawing tools; fullscreen Escape; mobile instrument search;
long-thread independent chat scrolling with safe Markdown/code/tables and date
normalization; news Close; journal preview separation and dot-free curves.
For minimal Linux images, Chromium's bundled al2023 libraries may need extracting
and adding to `LD_LIBRARY_PATH`. No real phone/provider delivery is implied.
The existing `bento-desktop-browser.cjs` retains its 15-route × 7-width matrix
and now follows the revised chart command bar, explicit alert creation and
shared provider configuration flow.


### Canonical Classic chart inside Bento

```sh
npm install --no-save --package-lock=false playwright-core @sparticuz/chromium
node tools/tests/bento-classic-chart-browser.cjs
python3 tools/tests/check-chart-classic-icons.py
node tools/tests/chart-classic-icons-browser.cjs
```

`check-chart-classic-icons.py` compares the native and web Classic drawing-tool
paths and checks chart-only icon selection; it is a source guard, not an Android
build or device test. `chart-classic-icons-browser.cjs` compares the rendered
Classic and Bento chart SVGs on desktop and touch/mobile widths, in the card and
fullscreen. It checks the toolbar, dynamically recreated reload button, flyouts,
saved pins, indicators, drawing menu and text editor; draws a box and toggles an
indicator; checks control slots and four Bento themes; and verifies that badges
remain on other Bento pages and sheets. It uses sample APIs and can reuse a server via
`CHART_ICON_PREVIEW_URL`; do not use it against a real phone because it resets
the sample drawing list. On a real Android device, verify both UI styles in the
chart card and fullscreen, selected tools and long-press pinning, and light/dark
and custom themes.

Supersedes the old Bento-specific Markets interaction selectors. Exercises the
actual shared Classic controller through Bento: grouped/starred/draggable tools,
real drawing PUT, undo/redo, focused pane instrument and timeframe requests,
four split canvases, fullscreen and native Bento indicator sheet Escape ordering,
nested-sheet focus restoration, centered dialog geometry, failed-alert retry and
condition POST, real PNG journal capture, native Bento replay step/play/pause/exit,
responsive widths, sheet/stylesheet cleanup, and leaving during an outstanding initial request. Sample
preview data only. `bento-desktop-browser.cjs` still covers all routes at seven
widths plus chart loading/error/retry; `bento-revisions-browser.cjs` retains the
non-chart workspaces and restored Alerts checks. Additional shared tests passing:
`indicator-pane-open-state.mjs`, `chart-pinned-position.mjs`, `alert-conditions.mjs`,
and `history-web-browser.cjs` in desktop/mobile modes.

### Supplied Bento Alerts reference

```sh
LD_LIBRARY_PATH=/tmp/chromium-libs/lib node tools/tests/bento-alert-reference-browser.cjs
python3 tools/tests/check-bento-alert-reference.py
```

The browser test covers the new quick tiles, empty/armed composition, real
check/alarm/history endpoint requests, explicit instrument selection, precision-
aware level steps, no manual direction in the form or mutation payload, full
notes after create/edit, delivery/confirmation settings, failed-save retry,
quote-update draft/focus/caret preservation, offline quotes, and seven widths.
Optional `BENTO_SCREENSHOTS=/tmp/bento-alerts` saves Day-theme screenshots outside
Git. Uses fixture/sample APIs, not real phone alarms or messaging delivery.
The native source guard ensures removal of Channels and the direction selector,
real dropdown selection (no cycling), note rendering and shared factory state
inference. It does not compile Kotlin or exercise Compose on a device.

### Bento instrument picker

```sh
node tools/tests/bento-market-picker-browser.cjs
python3 tools/tests/check-bento-market-picker.py
```

The browser test starts a sample preview, checks the desktop card and row list,
honest cached state, quote updates without focus loss, failed-open retry, real
main-chart/focused-pane request payloads, seven viewport widths and disposal.
Its chart/open response adapter echoes the requested symbol because the generic
preview otherwise always returns the gold fixture. This verifies browser wiring,
not a paired phone or live market provider. Set `BENTO_SCREENSHOTS` for captures.
The Python guard checks native picker/nav removal and retained chart actions; it
is not an Android compile/device test.

### Bento journal actions, filters and card reference

```sh
python3 tools/tests/check-bento-journal-reference.py
# Requires a JDK and Kotlin compiler (or set KOTLINC to its path).
bash tools/tests/run-bento-journal.sh
```

The Kotlin test compiles the real journal filter/search/rank functions, editor
call and wrapper, Material-to-Bento icon-name resolver, contrast helpers, and
extracted native share model (using small Android/Compose and sRGB colour stubs).
It covers combined filters, folder scope, JSON and legacy strategies, search,
stable dossier numbers, editor callbacks, icon resolution, legacy chart slots,
direction preservation, and realized versus open/analysis share values.
The source guard checks that New trade and Filter precede the list, the add/edit
sheet uses the complete shared form with image handling and validation, and the
three card motifs are clipped to the header. Neither test is an Android UI test.

On a device, check both an empty journal and a long list: add a trade with a
custom pair, multiple strategies, levels and three local/linked screenshots;
edit it and verify images and extra details are retained. Exercise the combined
folder/pair/outcome/strategy/search filters, clear them, then change filters via
Analyze/backup and return to the journal. Check the card artwork, contrast and
icons at narrow widths in Night, Day and a custom theme, along with the image
lightbox and all three chart slots.

### Bento Dossier and web journal dashboard

```sh
node --experimental-default-type=module tools/tests/journal-values.mjs
node --experimental-default-type=module tools/tests/share-card.mjs
python3 tools/tests/check-bento-dossier.py
# Requires playwright-core and a Chromium executable. Set BENTO_PREVIEW_URL
# to use a running preview; otherwise the test starts its own sample server.
node tools/tests/bento-dossier-browser.cjs
```

The browser regression uses synthetic API responses, not a paired phone. It
checks desktop/mobile sheets and dimensions, full and empty image slots, local
paths versus browser URLs, lightbox/focus behaviour and actual-size scrolling,
broken images, filter/search/sort, reported and fallback statistics (including
null, zero and request races), add/edit/retry, folder/strategy preservation and
custom-folder removal, upload/URL/caption and six-image limits, copy, duplicate,
delete, an actual PNG download and a mocked Web Share call. It does not exercise
Android's storage or system share sheet. A Kotlin syntax check and the isolated
fixture above are also not a substitute for an Android build and visual check.

### Bento Analyze, system screens and announcement relay

```sh
npm install --no-save --package-lock=false jsdom playwright-core @sparticuz/chromium
node tools/tests/bento-analysis-icons-browser.cjs
node tools/tests/bento-system-browser.cjs
node --experimental-default-type=module tools/tests/inbox-article.mjs
python3 tools/tests/check-analysis.py
python3 tools/tests/check-inbox-article.py
# Requires a JDK and Kotlin compiler; set KOTLINC if it is not on PATH.
bash tools/tests/run-admin-images.sh
```

The browser tests use sample preview data or mock phone responses. They cover
shared icon contrast, Analyze filters and real-date calendar sheets at multiple
widths, Inbox image validation and relay requests, read/click receipts, feedback
retry and in-flight edits, indicator inputs and mutations, chart appearance, and
the timeframe picker. They do not contact the admin Worker or a paired phone.
The admin-images test compiles the production image loader and extracted receipt
queue/batching methods against small Android and HTTP stubs; it checks URL
allowlisting, redirect rejection, bounded reads, batch limits and retry behavior.
The Python checks are source guards, not Android compilation or UI tests.

A real-device pass is still required: build/install the APK; check the native
calendar and feedback layouts at large font scales; open a populated Inbox on the
phone and both dashboards; verify images, article actions and receipt delivery;
and exercise focused-pane indicator and chart-style changes over a real pairing.

### Bento visual polish

```sh
npm install --no-save --package-lock=false playwright-core @sparticuz/chromium
node tools/tests/bento-visual-polish-browser.cjs
python3 tools/tests/check-bento-visual-polish.py
```

The browser check uses sample/fixture phone APIs to verify the circle/flower/cloud
patterns, stable repaint, alert action and phone-illustration contrast across
preset and custom themes, responsive layout and filter-label visibility, alert
creation, the desktop and hostname marks, labeled filter selections/focus, and
the feedback send button. Chromium's system libraries must be installed (or
available on `LD_LIBRARY_PATH`). Set `BENTO_SCREENSHOTS` to save captures or
`BENTO_PREVIEW_URL` to reuse a server. The Python guard checks native/web glyph
path parity and native screen wiring; it is not a Kotlin compile or a visual test
on an Android device.

### Bento request: functional state and replay regressions

```sh
npm install --no-save --package-lock=false playwright-core @sparticuz/chromium
node tools/tests/bento-request-browser.cjs
JAVA_HOME=/path/to/jdk KOTLINC=/path/to/kotlinc bash tools/tests/run-sessions.sh
JAVA_HOME=/path/to/jdk KOTLINC=/path/to/kotlinc bash tools/tests/run-pine-input-discovery.sh
JAVA_HOME=/path/to/jdk KOTLINC=/path/to/kotlinc bash tools/tests/run-history-route.sh
JAVA_HOME=/path/to/jdk KOTLINC=/path/to/kotlinc bash tools/tests/run-native-replay.sh
```

The Chromium fixture covers queued checklist writes and rollback, sessions
refresh/disposal, News bounds and phone-zone week/cache rollover, instrument-
specific ticker marks, indicator input enrichment and failed-run/save retry,
nested chart sheets, AI skills, providers, history, ordering races and disposal,
the replay picker's bounds, calendar jumps, time validation and partial buckets,
and direct-link Appearance/style switching. All API responses are fixtures, not a
paired phone. `run-sessions.sh` compiles the production session
clock on the JVM and checks DST wall-clock segments and a cross-midnight
countdown. The Pine test compiles the input-discovery code in isolation. The
history route test extracts production replay routes with mocked Ktor, storage
and journal; the native replay test compiles the production state and prompt
sources against JVM-shaped Android/Compose stubs. It tests state only, not
actual Compose rendering. These checks are not an Android build, device test,
real feed download or live pairing. On Android and a paired browser, verify the
requested screens, keyboard/sheet behavior, shared persistence and replay with
real data before release.

### Automatic timeframe capture in Send to journal

```sh
PORT=8080 node tools/preview-dashboard.mjs &
npm install --no-save --package-lock=false jsdom
node --experimental-default-type=module tools/tests/timeframe-capture.mjs
```

Both Send-to-journal sheets (Classic `views/send-to-journal.js` and Bento
`bento/flows.js`) offer an **ALSO CAPTURE · TIMEFRAMES** row. The picked
timeframes are rendered offscreen at save time by a hidden instance of the real
chart (`timeframe-capture.js`) fed with that timeframe's candles and the chart's
current drawings — the tools ride along; bare candles never ship. Live candles
come from the phone's one-shot feed via `/api/markets/candles` (a new route;
the preview fakes it). During a replay the context and revealed M1 tape is
aggregated per timeframe (`host.candlesAt`, set by both replay modules), so a
backtest capture can never leak bars the replay has not revealed. Captures
share the five-extra-slot budget with attachments; the entry files
snapshot → attachments → timeframe images, captioned with the timeframe's
label (`REPLAY`-suffixed during a backtest), dense slots, six images max.
A position that lies outside the bars being drawn is handled per case: a live
capture refuses the picture rather than park a tool off-screen, while a replay
drops it and still draws the tape — the session *is* the past, so a position
from today's chart does not belong to it.
The phone files the same with `JournalCaptureService` rendering each asked-for
timeframe through `JournalChartRenderer` (all tool kinds, drawings included).
The manual Capture views panel keeps separate phone and web treatments for
Classic and Bento; its timeframe label/popup colors are explicit (not dependent
on a theme hover), and leaving the panel is labeled **Cancel**. The
`check-journal-view-picker.py` guard pins those style and contrast hooks.

Each branch has its own test, all against the preview:

- `bento-timeframe-capture.mjs` — the Bento sheet files snapshot + 30M.
- `timeframe-capture-canvas.mjs` — the same Classic flow, but the chart canvas is
  a real rasteriser (`npm install --no-save --package-lock=false jsdom
  @napi-rs/canvas`). It decodes the filed 15M PNG and asserts it is 1280×720 with
  candle pixels *and* the gold (trend/box) and blue (position) tool pixels drawn
  into it, so a capture that silently lost the drawings fails.
- `replay-timeframe-capture.mjs` — `host.candlesAt` serves ordered, UTC−5-bucketed
  context + revealed tape for 1M/15M/1H, never the live feed.
- `replay-journal-capture.mjs` — the full Classic replay → Journal loop: the
  sheet offers only aggregatable timeframes, and the filed 1H capture is
  captioned `1H REPLAY` with `timeframeMinutes: 60` read from the archive.
- `bento-replay-capture.mjs` — the same loop through Bento's own replay panel and
  Bento send sheet (the Bento replay path had code but no chip-level assertion).

None of these is a device run: they exercise the browser code in jsdom against
the preview's fake phone API. The real Android renderer and a paired phone still
need checking on hardware.
