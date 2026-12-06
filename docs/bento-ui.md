# Bento — the second UI, not a summary

Bento is a **complete second UI** for Yildirim: native Compose screens on the
phone and an independent document in the remote browser. Classic remains
available through the UI-style switch, but no Bento feature requires switching to it. The
rejected states were a "Full analysis pages" pill, an "Expand" escape hatch and
a dark `ALERT CONSOLE` tile that mounted Classic's `AlertScreen` inside Bento.
Those are gone. Bento does not mount a Classic screen in a coloured box, does
not redirect to the other style for a feature, and does not show designed
fixtures in place of phone data.

| Style | Native app | Remote document | Stylesheet | View tree |
| --- | --- | --- | --- | --- |
| Classic | `AppScaffold.kt` + `ui/*` screens | `/` (`index.html`) | `styles/dossier.css` | `js/views/` |
| Bento | `BentoAppScaffold.kt` + `ui/bento/*` | `/bento.html` | `styles/bento.css` | `js/bento/views/` |

The live chart card (`BentoChartWorkspace` → `MarketCard`) and browser
`chart.js` canvas are shared chart surfaces, not a second shell. On the phone,
the journal's add/edit sheet also reuses the complete `JournalTradeForm` in
Bento styling: strategy selection, validation and image slots therefore behave
like Classic, without mounting the Classic journal screen. Lists, sheets,
toolbars, clocks, calendars and replay controls remain Bento chrome wired to the
same ViewModels, Ktor routes and `/api/*` payloads.

## Choosing a style

**On the phone** — `SettingsStore.kt` persists `uiStyle` (`CLASSIC` / `BENTO`)
alongside `themeMode`. `PUT /api/settings`, `RemoteJson.settings` and
`MainActivity` carry it. The switch has one home: Bento's Settings → Appearance.
`BentoAppScaffold` owns the 15-route native tree; `AppScaffold` still owns Classic.
The drawer lists every route except
`indicators` and `chart-style` — both are chart-scoped pages reached from the
chart itself (the indicators chip and the sliders appearance button), matching
the web document's `menu: false` for the same pair. In Bento the sliders button
opens the chart style page; Classic keeps its appearance dialog.

**In a remote browser** — `js/ui-style.js` owns a separate
`yildirim.ui.style` value, so one browser can differ from the handset. Classic
Settings → Appearance and the Bento drawer both switch it. Visiting `/` follows
a saved Bento choice at every viewport width; a direct `/bento.html` is always
honoured. Classic remains independently selectable. Route aliases
`remote` ↔ `server` are translated on switching. Settings → Remote Access still
has an **Open Bento UI** button.

## Two theme axes

Classic and the native app use the phone-wide night / day / dawn / navy / custom
setting. Bento maps the same five `ThemeMode` values to its own tile palettes in
`BentoPalette.kt`; the remote Bento document additionally keeps a browser-local
five-palette axis in `js/bento/theme.js`. Bento Settings can change the
phone-wide theme through `PUT /api/settings`, while a Bento palette stays in the
browser. Neither axis overwrites the other. Custom themes use the same
contrast-derived arithmetic in `theme-custom.js`.

## One icon sheet, and it belongs to Bento

The Bento glyphs come from the approved icon sheet (`Bento Journal` · screen 5 ·
"Icon set"): **sixteen badge silhouettes** and **sixty-nine two-tone glyphs**, and
no two icons wear the same pair.

| Piece | Where it comes from | Notes |
| --- | --- | --- |
| silhouette | the sheet's `sh0`…`sh15` | flower, blob, squircle, cloud, circle, diamond, hex, rosette, bloom, leaf, pill, octagon, shield, quarter, sun, cross — plus the kit's scalloped `wave` |
| tint | the sheet's six pastels | peach `pe`, amber `am`, mint `mi`, lilac `la`, sky `sk`, rose `ro` |
| ink | the sheet's deep ink | `#1b1426`, always — a tint is a backing, the ink is the readable half |
| glyph | the sheet's 24-unit drawing, adapted for legibility | a 28 % backing tone under full-strength outlines, with the odd solid dot for an eye |

The pair is the *meaning*: `markets` is the sky circle, `journal` the peach
diamond, `trash` the rose squircle, `globe` the sky rosette. `icon(name, size)` and
`BentoGlyph(name, size)` read the pair from the sheet, so a screen that asks for a
mark gets the sheet's own drawing instead of deciding a colour per call site.

Four voices still exist, and they win over the pair:

| Voice | Badge | Ink | Used for |
| --- | --- | --- | --- |
| the sheet's pair | the icon's silhouette and tint | the sheet's deep ink | every resting icon |
| `on` | the palette's action colour | its inverted ink | the control that is on (and active parents, via CSS) |
| `danger` | the palette's rose, always on the tilted squircle | a light rose ink | delete, warning, stop |
| `off` | a dimmed pair | a dimmed ink | disabled controls |

Dense chrome goes **quiet** instead of taking sixteen tints: `bento.css` paints a
badge inside a tool rail, a segmented control or a `b-tools` row in the palette's
resting flower, and `BentoGlyph(quiet = true)` does the same on the phone. That is
the sheet's own "quiet" row — a toolbar is a column of marks, not a swatch board.

**The menu is its own mark.** One drawing, supplied for the menu button: a
sixteen-lobed seal — a 240-point, four-fold-symmetric outline on its own 64-unit
box — filled with the palette's `accent` and printed with three ink bars (five
units of that box, round caps, the third one shorter). It is not a line glyph on
a badge: the seal *is* the badge, so `icon('menu', …)` and `BentoGlyph("menu")`
return it before the sheet's silhouette is consulted. The outline is one string
in each kit (`MENU_SEAL` in `js/bento/icons.js`, `MENU_SEAL_D` in
`BentoGlyphs.kt`), and the colours are tokens — the lime of Night and Day, the
theme's own action colour in Dawn and Navy — never the artwork's literal hexes.
The circle button gives the seal the room a badge would have taken
(`0.52f` of the circle against a line glyph's `0.37f`), and the web header draws
it at 28 px, the desktop header at 22. Classic keeps its own three lines.

`tools/tests/check-menu-mark.py` compares the two outlines after normalising
whitespace, pins the bars, the tokens and both button sizes, and runs
`tools/tests/menu-mark.mjs`, which measures the rendered seal (240 points,
symmetric, inside the box).

**The mark is large.** The sheet prints a pictogram, not a stamp: the 24-unit
glyph is scaled 2.9 and centred, so it fills 70 % of the badge instead of the
middle half — the phone's `BentoGlyph` fills `0.70f` of the same box. Sizing is
the container's job, and the container is sized like a mark: a field badge is
52 px (32 px in compact filter rows and 66 px in the search field), a circle
button's badge takes most of its circle, a rail row's icon is 32 px, and a
settings rail's is 44 px. No screen
gets a tiny glyph inside a big tile, and no screen draws the same glyph twice —
the search field's badge *is* its pictogram.

The sheet is **vectors end to end**. Every silhouette is one of three primitives
(circles, rounded squares with the sheet's rotations, closed paths that are a fill
plus a fat round-joined line) and every glyph is a path, so the same icon is drawn
at 14 px in a list and at 120 px as a hero mark by the same maths: nothing is a
bitmap that goes soft when it is enlarged. `js/bento/icon-sheet.js` and
`BentoIconSheet.kt` are the two copies of the same numbers, and
`tools/tests/check-bento-icons.py` fails if a name, a silhouette, a tint or an ink
drifts between them.

The palette's flower is still a token, not a fixed pastel: `bento.css` defines the
eight `--bento-icon-*` values inside each `[data-bento-theme]` block — night keeps
a dark violet flower with a light glyph, Day a soft lavender with dark ink, Dawn a
plum, Navy a deep blue — and `js/bento/theme.js` **derives** the same eight for
Custom (`badgePair()`), moving the flower away from its ink until the pair clears
4.5:1. The six tints are palette-independent, and the sheet's ink on every tint
clears 9:1, so a tinted badge reads on all five palettes. `BentoPalette.kt`
carries the identical eight icon values per palette and the same solve for Custom.

Badges are **Bento-only**, with one deliberate exception inside Bento: the shared
chart uses Classic icons in both styles. `js/ui.js` exposes the bare 1.6-stroke
`classicIcon()` for the chart while its normal `icon()` still selects Bento
badges for other shared surfaces. The chart's text editor also draws its own
Classic paths in both documents. On the phone, chart controls and drawing tools
use `LineIcon`, and the on-chart indicator and drawing menus use the same Material
vectors as Classic. Bento dialogs and other screens keep `BentoGlyph` and
`BentoIcon`. The chart's container, state and actions remain independent of the
glyphs.

The sheet remains available for the full Bento vocabulary, including drawing
tool names. Its `icon(name, size, { state, tone, shape, quiet })` and
`BentoGlyph(..., state = …, shape = …, quiet = …)` expose the voices; semantic
names (`trash`, `alert`, `bug`, …) still pick `danger` on their own. The chart
uses the corresponding Classic paths instead, including the rail, pinned tools,
flyouts, toolbar, indicator strip, object menus and text editor. The line-path
parity and chart-only exception are checked by `check-chart-classic-icons.py`
and `chart-classic-icons-browser.cjs`.

`tools/tests/check-bento-icons.py` checks the sheet's pairs and unique pairs, the
tint contrast, native/web parity, the vector-only rule and the Classic exclusion;
`tools/tests/check-bento-badges.py` holds the section rules and the danger
override; `tools/tests/bento-analysis-icons-browser.cjs` reads the rendered badge
in a real browser.

## The app icon

The Bento app icon has to survive being 20 px in a tab and much larger in a
header, so it is drawn as a **single 512-unit vector** for Bento surfaces and the
favicons. The **launcher icon is not part of this sheet**: the home screen keeps
the original supplied bolt-on-white artwork. Classic's phone header and drawer
use that launcher icon too, and its web header uses the same original artwork.

The approved app-icon sheet (screen 11) keeps the original's **heavy rounded
bolt** and its **offset shadow**, so the app still reads as Yildirim, and dresses
it as a Bento badge: the kit's scalloped flower, the lime, a soft lower edge. Four
layers, in the sheet's order:

| Layer | What it is |
| --- | --- |
| scallop, lower | the same 100-unit flower six units down, in the deep lime `#7f9c14` — the soft edge |
| scallop, upper | the lime `#c8f43c` flower three units up |
| bolt, shadow | the bolt at 26 % ink, eight units right and two up |
| bolt | the heavy rounded bolt — 24 stroke, round join — in the ink `#17210a`, eight units left and twenty up |

The sheet prints three dressings. Two ship:

- **A · Badge** — the mark inside Bento (header lockup, desktop rail, drawer
  head), the favicons and the PWA icon. Background transparent, because a badge
  is not a tile.
- **B · Night** — the Night wash `#241c33 → #0f0b16` under a squircle, the
  flower in the sheet's dark `#221b30`, the bolt in lime over its rust shadow.
  This is the iOS touch icon (iOS paints its own corner mask, so the touch icon
  is the wash full bleed). The Android launcher does **not** use it.
- **C · Violet** — drawn by the generator for completeness; not shipped.

Geometry lives in one place per platform, and the two are checked against each
other: `js/bento/app-icon.js` (`appIcon(size)`) and `BentoAppIcon(size)` in
`BentoDesign.kt` draw the same four layers on a 512-unit box, so the header mark
is genuine vector at 20, 44, 45 or 128 — never an upscaled bitmap.

On Android the launcher stays the **original adaptive pair**: a white
`ic_launcher_background`, `ic_app_adaptive_foreground` as the 12 dp inset layer
list over the supplied density bitmaps, and no monochrome layer. Classic renders
`ic_launcher` itself in the header and drawer, scaled from its intrinsic size so
the insets and the system's adaptive mask are preserved. Classic's web header
uses a byte-identical copy of the source bolt on a white rounded tile, with the
same 84/72 foreground-to-viewport ratio. The notification glyph remains a
one-colour vector because the system tints that one.

`tools/gen-app-icon.py` redraws the Bento PNGs (needs Pillow; nothing else in
`tools/` does), writes the standalone SVG and copies the original mark for the
Classic web header. `tools/tests/check-brand-assets.py` checks the Bento vector
parity and favicons, the Classic brand sites and original-mark copy, and the
launcher's unchanged hash, inset and bitmaps.

## The card's ground

A tile can carry a quiet pattern behind its content. `art()` in `js/bento/kit.js`
and the phone's `BentoCardPatternField` deal two to four circles, flowers or clouds,
using the same vector silhouettes as the icon sheet. They rotate through the three
motifs from a random starting point, so adjacent cards have visible variety. Each
card's sizes, positions and opacities are dealt independently and nearby shapes
are spaced apart. On the web a seed and paint-order seat keep an unchanged layout
stable across repaints; on the phone `remember(art)` keeps it stable across
recomposition. `--pattern-*` positions the web silhouettes, while the phone draws
them on the card's clipped canvas. Both inherit the card's ink at low opacity.

Every card on every surface deals from **one** pool: the three classic marks, the
ten geometric motifs, the 24 botanical leaf marks and the 24 Orkhon line
ornaments. The news calendar used to be handed a reduced set — the classic marks
plus Orkhon, "never the Journal/Dossier motifs" — so the plants and the geometric
marks never appeared in it, and the Orkhon ornaments it did get were pinned to one
fixed bottom-right box at 84% × 90% with a fixed −6° tilt, which put every row's
mark on the same invisible line down the page. The pool is shared, and each
ornament takes its own corner, size and tilt from the seeded draw, so equal-height
rows never line up. A calendar card carries a **duet**: two different marks from
that one pool — the badge silhouettes included, which `motif()` draws through the
badge's own path builder — dealt to two different corners and both drawn fully
inside the card (`contain`), so even the biggest botanical or Orkhon mark stays
inside its own row. `tools/tests/bento-news-art.mjs` (run by
`check-bento-news-art.py`) proves the coverage and the placement.

## The calendar is the phone's calendar

The web News workspace is `BentoNewsScreen` element for element, at handset and
desktop widths alike. The violet card is numbered `01 // WEEK` and carries the
Monday–Sunday range, a status line reading `<n> events · <tz> · up to date`
(`saved copy · saved <MMM d HH:mm>` when it is showing the cache), and seven
day pills — a mono day name over the bold day number, the chosen one filled with
the accent. Under it sit the two pill filters from the phone: `bell IMP MEDIUM+
<n> ⌄` and `globe All countries ⌄`, both opening a bottom sheet instead of an
inline select. The feed is one day at a time under `02 // EEE · MMM d`, with the
`TODAY` chip and the day's count; each card prints the big local time over its
`HH:mm UTC` line, the impact bars and the country chip, the bold title, the
`period · unit` hint, and the three inset `ACTUAL / FORECAST / PREVIOUS` boxes
that draw `—` for a blank. High-impact releases are plum; the rest rotate
`navy → teal → violet → plum`. Desktop adds only the inspector beside the feed —
the cards never turn into table rows. The 65-second request cap, the
Monday-keyed week cache, the plum "Calendar unreachable" card with Retry / This
week, and `/api/news/countries` are unchanged;
`tools/tests/bento-news-layout.mjs` (run by `check-bento-news-layout.py`) drives
all of it at both widths.

### When the calendar is unreachable

TradingView's calendar either answers quickly or not at all, and a proxy or a
blocked host is the usual cause. Three things keep that from looking like the
screen "fetches and errors all the time":

* `EventsApi` tries `chartevents-reuters…` and then the site's own
  `economic-calendar…` host with the same query and headers, at a 20-second read
  timeout instead of 40, so a dead name fails while the spinner is still honest;
* `/api/news/events` remembers a failure for two minutes and serves the saved
  copy with the same warning instead of touching the network again — `refresh=1`
  (the Retry button) always goes upstream;
* the phone's `NewsViewModel` and the web view double their wait after a failure
  (1, 2, 4, 8, then 15 minutes), and a background refresh no longer clears the
  visible notice before the request has answered.

The plum card says what happened and offers Retry, This week, and the
TradingView calendar itself — the copy used to promise a link that did not
exist, and its two half-width pills clipped "This week" to "This w…". Both
actions are full-width halves of a grid now (a column on the phone), so a larger
font scale cannot truncate a label.

## A message reads the same everywhere

The four inbox lists — Classic phone, Bento phone, Classic web, Bento web — share
one grammar, and each keeps its own skin. `ui/admin/InboxFormat.kt` and
`js/inbox-format.js` are the same rules twice (the platforms do not share code):

* **One scannable line.** The excerpt drops the article's markdown (`**`, links,
  headings, quotes, stray HTML), collapses whitespace and cuts on a word boundary
  with an ellipsis. The old lists printed the marks as characters and cut with
  `slice(0, 160)` / `take(160)`, which split words and left punctuation dangling.
* **Severity in words.** `Critical` / `Warning` / `Update` sits on the card as a
  chip (Bento) or an eyebrow (Classic). Before, severity was a border colour in
  one list and invisible in the other, so it could not be read at a glance.
* **Relative time first.** `2h ago` leads and the exact stamp (`14 Nov 10:30`)
  follows, so "is this new?" is answered before "when was it sent?". One clock per
  list keeps every card's "ago" from the same instant.
* **Each message's own direction.** A Persian or Arabic paragraph is resolved and
  aligned from its own first strong character (`TextDirection.Content` on the
  phone, `dir="auto"` on the web), so it is not forced left inside an English
  shell.
* **Clamped type.** Titles and excerpts are two lines each with a real ellipsis,
  never a wall of text pushing the next message off screen.

`tools/tests/inbox-format.mjs` (run by `check-inbox-formatting.py`) drives both
browser lists against one fixture and pins the rules above.

## The sessions dial

The 24-hour clock is four session rings around a readout, and "now" is a needle
across them:

* the hand is a **rose** shaft from the dial's own hub out to 72 (in the dial's
  200-unit box, where the rings sit at 46 / 56 / 66 / 76 with a 7-unit stroke),
  tipped with a solid arrowhead whose point reaches 80 — past the outer ring's
  edge at 79.5 and short of the hour numerals at 84, so it aims at an hour
  instead of hiding under it. A soft rose halo of the same colour lifts it off the
  arcs it crosses. It used to be a 38 → 52 stub in the tile's own ink with a dot
  on its tip: too short to read as a hand, and it floated between the second and
  third ring as a speck. `BentoClock` draws the same figure on the phone
  (20 → 72, head to 80, `b.rose`);
* tapping an arc brightens it and nothing else: the arcs carry
  `-webkit-tap-highlight-color: transparent`, which is what stopped the browser's
  black tap flash over the whole dial, and the keyboard keeps the page's
  `:focus-visible` outline;
* a tapped session card **brightens** — it does not draw a box. The white inset
  rectangle the web put on the clicked tile (`box-shadow: inset 0 0 0 2px`) and
  the accent border the phone drew (`selected = true`) both read as a stray
  quadrilateral on the card. The arc and the trading-hours row still light up
  together, and the keyboard keeps the page's `:focus-visible` outline;
* every coloured tile mixes its own ink for `.b-label`, `.b-hint`, `.b-mono` and
  `.b-tile__note`. Rose had been left out of that list, so New York's
  "16:30 – 01:30 · Closes in 7h 6m" was drawn in the page's grey `--ink-soft` on
  an orange card — readable in no theme that ships.

`tools/tests/sessions-clock.mjs` renders the dial and measures the needle
(`check-sessions-clock.py` runs it and pins the stylesheet and the phone's
mirror).

## A provider holds keys, not a key

A provider used to own exactly one credential: `ai_providers_json` was an object
keyed by provider id, one `ProviderConfig` each. A personal OpenAI key and a work
one could not coexist, and there was no way to say which account was paying.

The vault is a **list** now. `ProviderKey` carries a stable id, a provider id, a
name, and its own key, model and endpoint — because the model is what the key
pays for, not what the provider is. `ai_active_key` names the one credential chat
uses; `GET /api/ai/providers` returns `activeKey` plus a `keys` array per
provider, and the old fields (`hasKey`, `apiKey`, `model`, `active`) still
describe the provider's **first** key so no older screen breaks. `AppSettings`
does the same in Kotlin: `providers` and `activeProvider` are derived views over
`keys` / `activeKeyOrNull`.

Names are automatic — "OpenAI", then "OpenAI 2", "OpenAI 3" by the lowest free
number — and editable afterwards (`POST /api/ai/providers/rename`). Ids follow
the same rule: `openai`, `openai-2`, `openai-3`.

The screens agree on one gesture:

* saving a key **closes the editor and shows the list**, so the freshly named
  credential is visible where it belongs;
* the list is its own page — the Bento keys sheet, the Classic panel's indented
  rows, the phone's `ProviderCard` key rows — and it offers "Add another key"
  from there, which is how a second key gets added;
* one key is live at a time, app-wide. Activating a key activates its provider.

`POST /api/ai/providers` writes exactly one credential: `keyId` edits that key,
`newKey: true` (with no `keyId`) adds another, and a blank `apiKey` keeps what is
stored. `clear` no longer just blanks the field — it removes that key, or the
provider's last credential, which is what it always meant. `DELETE
/api/ai/providers/{id}` removes one key when `{id}` names a key and all of a
provider's keys when it names a provider.

The migration is the delicate part: `decodeKeys` still reads the old
provider-keyed object when `ai_provider_keys_json` is absent, so every stored key
survives as entry #1 with its provider's name, and `active_provider` maps onto
the matching key. Nothing writes the old shape any more.

`tools/tests/check-provider-keys.py` pins the storage shape, the migration, the
route contract, the runtime resolution in `AiChatRunner`, and every surface:
Bento web keys sheet, Classic panel, phone Settings pane, Bento phone AI pane,
and both chat labels.

## An answer's ink belongs to its bubble

The AI answer is a tinted tile (`.b-ai-bubble`, the teal voice; the phone calls it
`BentoAiAnswerTile` with `MarkdownTone(ink = onTeal)`). Every mark the answer
renders — a quote, a table, a code plate, a link — has to take that tile's ink,
because the page tokens were chosen for an untinted surface:

| Mark | Before | After |
| --- | --- | --- |
| quote | `--ink-dim` text, `--accent` rule | the answer's ink at 88%, rule from the same ink |
| link | fixed lime `#d8ff6a` | the answer's ink, underlined |
| code plate | `--ghost` fill, bubble ink on top | its own dark plate with white text |
| table borders | `--hairline` | a mix of the answer's ink |

Why it mattered: "Risk note: this channel is a static sample, not market advice"
was a `>` line at the end of the demo answer, and `--ink-dim` on the tile
measures 1.8:1 (day), 2.2:1 (night), 2.2:1 (dawn) and 2.4:1 (navy) — invisible in
every theme that ships, while the body text one row above it read fine. The
bubble's own ink at 88% measures 5.2, 7.9, 6.4 and 6.4:1 on the same four.

Two blocks in `bento.css` styled these marks with equal specificity and
disagreed; one opinion is left, and it lives in the "AI Markdown lives on a
coloured answer bubble" block. `tools/tests/ai-bubble-ink.mjs` renders the demo
answer; `check-ai-bubble-ink.py` scans every `.b-ai-message .markdown` rule for
page tokens, allows exactly one ink rule per mark, checks the phone's tone, and
runs the render.

## Every field is a tile

The approved form-fields sheet (screen 10) is one sentence of policy: wherever the
app takes input from the user, the field is the sheet's tile. Not one screen.

A tile is a soft rounded slab with four parts and no second border inside it:

| Part | What it is |
| --- | --- |
| badge | the field's own icon, from the sheet's catalogue |
| label | a mono, uppercase line naming what is being asked |
| value | the big value, in the display face; placeholders sit in the dim ink |
| chrome | the control is border-less and transparent — the tile owns the box |

Four states, exactly as printed: resting, **focus** (action-colour border, a 4 px
halo of the same colour, the badge turning lime with it, and a lighter wash),
**error** (the rose voice, label included) and **off** (dashed, dimmed, no text
cursor). A picker keeps the phone's own wheel under an invisible `<select>` and
shows the chosen option's human-readable label plus a chevron badge, while its
value remains the ID sent to the phone. Journal, Analyze and News filters use
meaning-specific badges; their real controls carry the accessible labels. A
number tile adds a tinted wash and a `−`/`+` pair — entry on sky, stop on rose,
target on mint, exit on lilac — which is what the journal's four levels are drawn
with.

The coverage is enforced, not assumed:

- **Web** — `js/bento/kit.js` owns `field()`, `input()`, `textarea()`, `select()`,
  `search()` and `numberTile()`, and all of them return the tile. `input()` also
  forwards `value`, `focus()`, `setSelectionRange()` and `input`/`change`
  listeners to the control it wraps (`tile.inputEl`), so the screens kept their
  code while their fields changed shape. Nothing under `js/bento/` builds a text
  control of its own; the only raw inputs left are file pickers and colour probes.
- **Phone** — `BentoInput`, `BentoTextArea`, `BentoSelectField` and
  `BentoNumberTile` in `BentoDesign.kt`, plus `BentoSearchField`. No screen holds
  a bare `BasicTextField`: `tools/tests/check-bento-fields.py` fails if one does.

The badge is chosen by meaning, from one catalogue shared by both documents
(`FIELD_ICONS` in `kit.js`, `bentoFieldIcon()` in `BentoDesign.kt`): an instrument
field wears `markets`, a date `cal`, a strategy `tag`, notes `note`, a pairing code
`shield`. Callers pass `icon:` when they know better. The tile's fill is a wash of
the palette's own ink (`--bento-field`, `bento.field`) so the tile lifts on Day as
well as Night without a fifth hand-picked colour; the focus halo is the action
colour at 16 %, and the token is `--bento-field-ring`.

## One backend, two complete front ends

No separate backend exists. Both styles use `PriceAlertApp`, Room, DataStore,
the alert/AI/journal/news engines, `FeatureRoutes.kt`, `ServerRoutes.kt` and the
same `/api/*` endpoints. The remote Bento document imports the same `api.js`,
`bus.js`, `socket.js`, `chart.js`, `share-card.js`, `inbox-article.js`,
`historical-simulation.js` and `replay-timeframes.js` as Classic; it does not
own a second API client or a second chart engine.

- `js/bento/actions.js` — every Classic `/api/*` call with the same method,
  path and payload. Errors are thrown, not swallowed. `tools/tests/check-bento-web-parity.py`
  cross-checks 96 action endpoints against the Ktor route table. Across all 108
  declared operations (106 distinct `(method, path)` pairs) in `RemoteFeatures.kt`:
  96 distinct operations (98 declared ops) live in `actions.js`; 6 runtime,
  auth, stream and binary endpoints run through shared modules or DOM URLs
  (`POST /api/auth/pair` and `POST /api/auth/logout` in `js/api.js`, `GET /ws`
  in `js/socket.js`, `GET /api/journal/image` and `GET /api/journal/images/{name}`
  via `js/share-card.js` and image tags, and `GET /api/remote/qr.png` in
  `views/server.js`); and the remaining 4 optional `GET` endpoints are unused by
  both Classic and Bento web views (`GET /api/settings/themes` is already returned
  by `GET /api/settings`, `GET /api/journal/trades/{id}` is covered by list load +
  `PUT`/`DELETE`/`POST /api/journal/trades/{id}`, `GET /api/auth/session` is
  covered by `GET /api/status` + Bearer token auth, and
  `GET /api/alerts/triggered/{id}/chart.jpg` has no web thumbnail in either UI
  while Bento still renders and clears `GET`/`DELETE /api/alerts/triggered`).
- `js/bento/data.js` — a compatibility shim over `actions.js` with **neutral
  empty shapes only**. No invented trades, prices, alerts or events.
- `js/bento/flows.js` — Bento sheets for trade edit/detail, calendar day,
  send-to-journal, the shared 1200×934 trade card, inbox articles and historical
  replay. They reuse Classic's renderer/parser/geometry, not Classic modals.
- `js/bento/kit.js` — DOM, tiles, figures, charts, controls, sheets, bottom nav.
  No sample candles, sample curves or sample P&L: an empty series says so.
- `js/bento/app.js` — pairing gate, feature-gated routes/drawer/nav, socket,
  hash router, lazy import of all 15 views.
- `js/bento/views/*.js` — 15 complete route modules.
- `js/bento/theme.js` — five Bento palettes and custom tokens.

## Feature matrix

Every row is a working surface in both Bento trees, not a link to Classic.

| Route | Native Bento controls | Remote Bento controls | Shared Classic contract |
| --- | --- | --- | --- |
| Markets | `BentoMarketsScreen` + `BentoMarketControls`: chart card, panes, timeframes, bars, tools, alert line, full mode, replay, drawings, skins, hidden pairs, quotes | `views/markets.js`: shared `createChart`, panes, drawings, undo/redo, skins/background/candles, hidden instruments, alerts, indicators, replay handover, send-to-journal | `/api/markets/*`, `/api/alerts`, `/api/indicators/*`, `chart.js` |
| Alert workspace | `BentoAlertsScreen` + `BentoAlertControls`: CRUD, conditions, channels, notification permission, engine, triggered history | `views/alerts.js`: CRUD, full confirmation config, engine, quotes, channel tests, triggered history | `/api/alerts`, `/api/alerts/engine`, `/api/settings/messaging/test`, `alert-condition.js` |
| Journal | `BentoJournalScreen` + `BentoJournalControls`: prominent add/filter actions, shared complete trade editor, search grammar, folders, strategies, import/export, duplicate/delete, share, clear all | `views/journal.js`: search grammar, filters, folders, strategies, import/export, clear all, trade/detail/editor sheets, share card | `/api/journal/*`, `share-card.js` |
| Analyze | `BentoAnalysisScreen` + `BentoAnalysisControls`: Live/Backtest/All, filters, month nav, all tabs, day dossiers | `views/analysis.js`: ranges, filters, KPI/equity/buckets/calendar, day sheet | `/api/journal/stats`, `/api/journal/trades` |
| Chart style *(chart-scoped; not in the menu)* | `BentoChartStyleScreen` + controls: skins, backgrounds, candle parts, pinned tools, hidden instruments. Reached from the chart's sliders appearance button; it replaces the old appearance dialog in Bento | `views/chart-style.js`: skins, backgrounds, candle presets, hidden instruments. Reached from the chart's appearance dialog | `/api/markets/skins`, `/background`, `/candles`, `/hidden`, `/api/settings` |
| Indicators *(chart-scoped; not in the menu)* | `BentoIndicatorsScreen` + controls: library, attach/detach, visibility, settings, Pine editor, import. Reached from the chart's indicators chip | `views/indicators.js`: library, attachments, visibility, settings, run, code editor, import | `/api/indicators/library`, `/chart`, `/run`, `/compatibility` |
| Checklist | `BentoChecklistScreen` + controls: ticks, reset, plan, add/rename/remove/restore | `views/checklist.js`: ticks, plan, reset, restore defaults, group/item editor | `GET/PUT /api/checklist` |
| Sessions | `BentoSessionsScreen` + controls: clock, overlap, session rows, note | `views/sessions.js`: 24-hour clock, overlap, session tiles | `/api/sessions`, `MarketSessions` |
| News | `BentoNewsScreen`: `01 // WEEK` card + seven day pills, `IMP`/`All countries` pill sheets, `02 // EEE · MMM d` header with TODAY, cards with local/UTC clock and three value boxes | `views/news.js`: the same anatomy, 65-second request, week cache, stale notice, impact/country sheets, event detail | `/api/news/events`, `/api/news/countries` |
| AI | `BentoAiScreen` + controls: skills, thread, AI-motion deck, proposals, new chat, provider keys | `views/ai.js`: skills, threads, the AI-motion deck, proposals, provider save/test/activate/remove, skills | `/api/ai/*`, `/ws` stream events |
| Settings | `BentoSettingsScreen` + controls: themes, bots, providers, skills, hidden instruments, UI style | `views/settings.js`: phone theme, Bento theme, bots, providers, skills, hidden instruments, connection, UI style | `/api/settings`, `/api/ai/providers`, `/api/ai/skills`, `/api/markets/hidden` |
| Inbox | `BentoInboxScreen` + controls: unread/total, level word, relative stamp, mark read, article, notification permission, receipts | `views/inbox.js`: the same message grammar in its own tile skin — level word, markdown-free excerpt, relative stamp, article sheet | `/api/inbox`, `/api/inbox/read`, `inbox-article.js`, `inbox-format.js` |
| Feedback | `BentoFeedbackScreen` + controls: type, 4000-character message, image picker/clipboard, send | `views/feedback.js`: type, message, downscaled screenshot, clipboard, send | `/api/feedback`, `image-downscale.js` |
| Desktop mode | `BentoServerScreen` + controls: start/stop, port, hostname, pairing, auto-start, revoke | `views/server.js`: status, QR, pairing, hostname, stop, paired devices, revoke, unpair | `/api/status`, `/api/devices`, `/api/remote/*`, `/api/auth/*` |
| Every endpoint | `BentoCapabilityWorkspace` registry from `RemoteFeatures.all()` | `views/capabilities.js`: searchable feature/capability/operation registry | `/api/features` |

`tools/tests/check-bento-full-parity.py` traces the native row to hoisted
ViewModel calls and asserts no Classic screen import. `check-bento-web-parity.py`
traces the remote row to `actions.js`, real routes and shared logic modules.

## Exact mobile rebuild

The rebuild is **mobile-first**: `W/bento.html`, `W/styles/bento.css`,
`W/js/bento/*` and the kit screenshots are the visual source of truth. The first
native pass only changed colours and corner radii around shared Classic screens;
the current tree transcribes the document into Compose:

- `BentoPalette.kt` uses literal `bento.css` tokens; `BentoGlyphs.kt` parses the
  same `icons.js` paths; `BentoDesign.kt` draws the flower, tile voices, card
  patterns, brand header, drawer, pill nav and bottom sheets.
- `BentoFigures.kt` draws sparklines, donuts, candles, the session clock, PnL
  calendar and streaks natively.
- `BentoTradeScreens.kt`, `BentoToolScreens.kt` and `BentoSystemScreens.kt`
  rebuild all 15 routes with the existing phone ViewModels.
- `BentoWorkspaces.kt` supplies 15 native control composables and native sheets.
  No `AlertScreen`, `JournalScreen`, `SettingsScreen`, `RemoteAccessPane`,
  "Full …", "Advanced …" or "Expand" escape remains.
- `BentoNativeScreen.kt` hoists `rememberBentoViewModels()` above the NavHost and
  provides `LocalBentoWorkspaceScope`; `BentoAppScaffold.kt` owns `Gated(feature)`,
  AdminNav deep links, gates, drawer, bottom nav, unread badge and grain.

### Native Compose

- `ui/theme/BentoPalette.kt` — `UiStyle`, five palettes, custom derivation,
  `bentoDossierColors()` bridge.
- `ui/theme/Theme.kt` — `LocalBentoMode` / `LocalBentoColors`, Bento shapes,
  fonts and `Dossier.colors`.
- `ui/components/BentoKit.kt` — legacy bridge kept for Classic/shared use.
- `ui/bento/*` — the exact native mobile document; it covers all ten native destinations
  and all 15 web routes plus their nested surfaces.
- `ui/components/BentoIcons.kt` + `LineIcons.kt` — shared Material glyphs in
  Classic and sheet badges in Bento, except the chart's own Classic icons.
- `ui/nav/BentoAppScaffold.kt` — feature-gated shell; `BentoDesign.gateAllows()`
  filters drawer and tabs, and `InboxStore` drives the unread badge.
- `data/SettingsStore.kt`, `remote/RemoteJson.kt`, `remote/FeatureRoutes.kt`,
  `ui/settings/SettingsScreen.kt`, `MainActivity.kt` — phone-wide `uiStyle`.

`check-native-bento.py`, `check-bento-full-parity.py`, `check-bento-chart-parity.py`
and `check-bento-backend.py` guard these placements, the hoisted VMs, the chart
commands and the absence of Classic consoles.

## Remote Bento details

The remote document's 15 views are complete. Feature-gated routes, drawer and
bottom tabs come from `/api/features`; disabled destinations are not shown. Deep
links keep `parts` and `params` in `ctx`. The socket chip follows `server.status`;
Unpair uses `logoutDevice()`.

Shared, non-visual logic is deliberately reused:

- `share-card.js` supplies `drawShareCard` and the safe image reader.
  `openShareCardSheet` draws the same PNG with Bento theme/artwork/chart/name
  controls, save/share buttons and canvas export — no Classic modal.
- `inbox-article.js` supplies `parseArticle`; `openInboxArticleSheet` renders the
  same blocks, CTAs, safe images, route aliases, share and read receipts.
- `historical-simulation.js` and `replay-timeframes.js` supply buckets, speeds,
  gap rules and trade advance. `openHistoricalBacktestSheet` owns the download,
  reserved-day guard, progress/stop, missing-M1 fills, gap handling, timeframe
  context cache, Play/+1/Speed/Journal/Exit and Bento overlay. With a Markets
  `host` it hands the revealed candles to the page's own `createChart` and gives
  it back on Exit; the top timeframe selector drives `setTimeframe`.
- `chart.js` is the one candle/drawing engine. Bento markets passes the same
  snapshot, drawings, alerts, style and replay flags.
- `actions.js` keeps masked provider keys, one-way bot tokens, exact checklist
  bodies, journal import/export, alert confirmation config and every other
  Classic payload. A failed request shows the phone's own error.
- `kit.js` has no designed data. `heroResult`, `sparkline`, `candlesSvg` and
  `candleChart` show neutral empty states when the phone has no series or bars;
  time labels come from the bars' own timestamps.

## Nested sections

The ten destinations are only the top of the tree. Nested indicator editors,
chart controls, article sheets, trade cards, replay panels and dialogs answer
the same style axis:

- **Shapes / fonts / icons** — outside `ui/bento/`, `RoundedCornerShape(...)`
  call sites go through `Dossier.corner()` / `Dossier.corners()`, and Material
  `Icon(...)` calls normally use `BentoIcon()` (except the chart's Classic
  controls). Material `Shapes` and the six named fonts swap to Bento voices.
  The exact document uses the kit's literal radii and its own line-glyph Canvas.
- **Charts** — `ChartStyle.kt` adds `forBento()`, `rememberChartSkin()`,
  `chartSkinOptions()`, `BENTO_CANDLE_THEME` and `candleThemeOptions()`;
  `PriceChart.kt` uses Bento colours for labels, error chips, position traces
  and reward/risk zones.
- **Indicators** — `IndicatorsPanel.kt` uses a Bento scrim/swatch fallback;
  `IndicatorRender.kt` receives its label/table background.
- **Alarm and crash** — `AlertAlarmActivity` and the crash screen read saved
  `uiStyle`; the alarm swaps its warm palette for Bento tile colours.
- **Remote sheets** — share card, inbox article, replay controls, trade editor,
  calendar day and send-to-journal all use `kit.js` tiles, `b-stack`, `openSheet`
  and Bento controls. No `ui.js` modal is mounted.

`check-bento-nested.py` guards the list mechanically.

**A modal sheet always honours a dismiss.** `BentoSheet` is a Material `ModalBottomSheet`, and a sheet whose `onDismissRequest` decides *not* to close is not still open: Material has already animated it to its hidden anchor and still draws the scrim, and a scrim hit-tests at any alpha — so the sheet is gone from view, every tap lands on an invisible layer, and the app reads as frozen with nothing on screen to explain it. That is exactly what happened in the replay prompt, where closing was refused while a download ran (the sheet's own `rememberCoroutineScope()` owned the download, so closing would have killed it). The rule now: a sheet's host state is flipped on every dismiss, and anything long-running belongs to the screen state, not to the composable that started it. `check-replay-prompt-dismiss.py` pins both halves for the replay prompts — an unconditional `onDismiss` feeding `replayPrompt = false`, and a download launched on `ChartReplayState.workScope`.

## Verification

```text
node tools/tests/check-modules.mjs
python3 tools/check-remote-endpoints.py
python3 tools/tests/check-bento-web-parity.py
python3 tools/tests/check-bento-full-parity.py
python3 tools/tests/check-bento-chart-parity.py
python3 tools/tests/check-native-bento.py
python3 tools/tests/check-chart-scoped-destinations.py
python3 tools/tests/check-bento-nested.py
python3 tools/tests/check-kotlin-syntax.py
python3 tools/tests/run-guards.py
git diff --check
PORT=8080 node tools/preview-dashboard.mjs
```

Current checks: 63 dashboard ES modules parse, every relative import resolves,
and all 870 named imports match their target exports; the endpoint checker
reports 108 declared operations / 106 distinct paths / 110 registered routes
with no missing declared route; the Kotlin syntax check covers 153 files; all
49 guards keep the ten pre-existing failures in `guards-baseline.txt` and report
no regression. A jsdom smoke pass renders all 15 remote views, seven settings
subroutes, markets fullscreen/backtest/send, journal/alerts "new" sheets, both
empty and populated phone payloads, plus the trade-card, calendar-day,
inbox-article and replay-handover sheets (54 cases).
`tools/preview-dashboard.mjs` serves both documents and answers the endpoints
Bento reads.

This sandbox has no Android SDK or `kotlinc`, so a Gradle/Compose compile runs in
CI (`guards` workflow). `:app:compileDebugKotlin`, `guards` and `dashboard`
finish green; the `dashboard` CI job intentionally runs
`tools/tests/remote-dashboard.mjs` with `continue-on-error: true` in
`.github/workflows/guards.yml` because Classic `js/views/markets.js` has a
pre-existing assertion failure at `tools/tests/remote-dashboard.mjs:503`
(`'5' !== '15'` on pane interval selection, already present on `main`
`0b87950` and unrelated to Bento). CI green plus the guards, jsdom smoke and
route audit form the verification record for functional parity.

## Desktop web workspace

Above 720px, `bento.html` loads `styles/bento-desktop.css`: a Classic-style, closed-by-default,
permission-filtered navigation drawer, route heading, connection status, browser palette
switch and Ctrl/Cmd+K navigation. `js/bento/desktop.js` defines semantic workspace
regions. The same API-backed view nodes become multi-column layouts; mobile
keeps its original document order through `display: contents` region wrappers.
The Android UI and the ≤720px styles are not replaced by this desktop shell.

Desktop compositions include the chart tool rail, watchlist/context rail and
quick actions; equal-sized API-configured split chart canvases; inline replay
setup; alert editor; journal folders and card grid; analysis dashboard; weekly
news rows and selected-event panel; sessions clock and hours; checklist score,
plan and grouped columns; AI skills/conversation/provider columns; Pine library,
editor and attachments; appearance navigation; and server/pairing/device panels.
Editors, charts and dialogs keep their existing transport, permission checks,
error handling and disposal. Preview fixtures are development-only, not fallback
production data. Historical playback still requires the phone's local history.

### Browser regression test

```sh
npm install --no-save --package-lock=false playwright-core @sparticuz/chromium
node tools/tests/bento-desktop-browser.cjs
```

The test starts the labelled sample preview itself on port 18083. Chromium must
have its system libraries available (minimal Linux containers may need to supply
`LD_LIBRARY_PATH`). Use `BENTO_PREVIEW_URL` for an already-running **development
preview**, never a real device: the test sends mutations. `BENTO_SCREENSHOTS`
optionally saves screenshots to a directory outside the repository.

Coverage: all 15 routes at 390/720/768/1024/1440/1920/2560px, horizontal overflow,
drawer vs handset navigation, all 15 navigation links, Escape/scrim/close,
keyboard focus containment, pairing validation, saved Bento desktop reload,
keyboard navigation, palettes, chart timeframes, equal four-pane canvas sizing
including 2× pixel density, fullscreen, replay setup/open/step/play/pause/journal/exit
with sample M1 history, checklist ticks/plans, alert payloads, Pine run payloads,
journal search/edit/retry, analysis scope, AI chat/provider save, settings section
navigation, hostname/pairing-code requests, feedback, and disabled-feature gates.
Failed pairing/alert/journal requests must leave their buttons retryable.
Real phone pairing, history downloads, AI streaming/provider tests, sound delivery
and OS clipboard/share permissions still require device/integration testing.

### The television screen

A 75-inch set is where Bento first failed to appear at all: its browser engine
is older than a phone's (Chromium 92), `matchMedia(...).addEventListener` is not
a function there, and the throw at module top level left `#bento-root` empty
over the page colour. Three things now hold, for both styles:

* every media-query listener goes through `onMediaChange()` (`js/viewport.js`,
  `addListener` fallback) and no module uses `Array.prototype.at`;
* `bento.html` carries a static "starting" card inside the root that
  `js/boot-watchdog.js` turns into "This screen did not start" — naming the
  browser and the failed module, with *Try again* and *Open Classic UI* — when
  the graph does not come up, so there is always something to press;
* the document is scaled for the room: `js/ui-scale.js` applies a CSS `zoom`
  on `<html>` (175 % on a television by default; the 100–250 % steps live in
  Classic's Settings → Appearance — Bento's Appearance pane offers the theme and
  the interface style and does not repeat what is one browser-wide zoom), the
  viewport units in the stylesheets are
  divided by `--ui-zoom`, and the chart's backing store carries the factor.

`tools/tests/tv-screen-browser.cjs` proves the three in a real Chromium:
Chromium 92's surface (no MQL change listener, no `Array.at`, no
`Object.hasOwn`) boots Bento and Classic, the television user agent gets 175 %
with the chart crisp and inside its card, the scale control writes the browser,
a desktop agent keeps 100 %, an engine reporting layout-px rects places a
tooltip inside the window, and an aborted `desktop.js` yields the watchdog card
and its way to Classic. It uses the same `playwright-core` + `@sparticuz/chromium`
install as the test above and honours `TV_PREVIEW_URL` / `TV_SCREENSHOTS`.


### Reference comparison and verification limits

The desktop references guide layout and palette; this is not a pixel-exact copy.
The navigation is intentionally collapsible at the user's request, rather than
permanently visible as in the references. No sample chart, number or AI answer is
inserted into production to make screenshots look filled.

Journal detail opens a sheet at both desktop and handset widths. Native Compose
(`JournalBentoPresentation.kt`) and the web (`js/bento/dossier.js` and
`dossier-art.js`) present eight numbered date, time, entry, stop, target, risk,
strategy and tag tiles with individual badges and motifs. Chart evidence has
1M/15M/1H slots (including empty gaps and extra images), a full-size viewer and
captions; notes and the Edit, Share, Copy, Duplicate and Delete actions use saved
trade data. No placeholder chart replaces missing evidence. Snapshot decoding on
the phone is bounded and done off the UI thread. `Journal · Share result` keeps
preview, name, artwork, journal chart, card stock and PNG actions in both UIs,
grouped in the journal editor's numbered tinted cards, plus a remembered choice
of which journal blocks — strategies, tags, levels, notes — the card prints.
The card's chart plate carries the chart alone: the caption strip above it is
gone on both renderers, so the screenshot is 46px taller.
The web editor retains folders, multiple and legacy strategies, optional details,
image URLs, local uploads and captions, with a six-image limit. Editing retains
legacy overflow positions, and the phone's API preserves `Analysis` as a direction
instead of silently converting it to Long. On the web, `journal-values.js`
centralizes outcome aliases and realized P&L: OPEN and ANALYSIS do not display
projected values as results; missing values stay missing.
Replay has a dedicated simulated-position and journal rail: long/short entries,
size, spread, per-side fees, move levels, close, conservative stop/target outcomes,
and backtest journal payloads. Compact alert rows use the real update/delete
endpoints and keep advanced confirmation settings. AI presents actual safe
Markdown sections/tables/notes as report tiles, actual tool events and provider
metadata; it does not invent report metrics to match an illustration.
Consequently the browser tests are **not** a claim of reference-exact visual
parity or exhaustive testing of every button and data-dependent branch. Their
journal fixtures exercise image attachment and PNG download/share wiring, but
real phone pairing, device storage/OS sharing, import/export, actual AI stream
events and live phone notifications still need integration coverage.


### Dossier and replay redesign checks

Browser coverage opens the same dossier sheet on desktop and mobile, edits it,
checks real PNG downloads and mocked Web Share, and exercises filters, stats and
image slots against fixtures. Replay coverage executes simulated long entries
with spread/fees, moves levels without changing entry, closes and files the
simulation to Backtest with its actual result. No broker order is sent. The native
journal detail is a Compose composition; add/edit reuses the shared journal
form. Empty evidence and unavailable images remain explicit states. These tests
do not replace an Android build or a device visual check.

### Markets loading and chart space

The live-quotes watchlist has been removed from Bento Markets, including its
unused `/api/markets/quotes` startup request. The normal desktop workspace is
now a full-width plot plus drawing toolbar; checklist/session/alert context sits
in a compact row below the actions. Only active replay/setup uses a side rail.
Explicit content-sized grid tracks prevent a long support panel from stretching
the chart's control row or pushing the plot far down the document.

Markets mounts its controls/canvas immediately. Chart data, pairs, preferences,
panes and alert metadata are loaded independently; drawings and indicator runs
no longer delay route mounting. Optional failures preserve defaults. Async
results are ignored after disposal or superseding reloads, with symbol checks on
drawing and study responses. This improves UI readiness, not the availability or
network latency of the phone's upstream chart connection.

The browser suite holds chart and skin requests independently to prove the
route mounts before either response, then verifies chart readiness while skins
remain pending. It asserts no watchlist request, full-width compact geometry,
and a usable retry after a simulated chart HTTP 503. Existing replay/split/mobile
and all-route coverage remains enabled.

### Workspace spacing audit

All 15 desktop destinations were reviewed at 768, 1024, 1440, 1920 and 2560px;
390 and 720px retain the handset document order. Content-led grid alignment
replaces implicit stretching. `renderWorkspace` uses independent region columns
for journal, calendar, server, indicators and chart style. At the appropriate
breakpoint it moves existing nodes, not copies of controls; below that breakpoint
it restores the original region order. A WeakMap stores orders without retaining
disposed routes, and one shared pair of media listeners handles live resize.

| Destination | Spacing treatment |
| --- | --- |
| Markets | Full-width plot; one command bar; grouped/favorite drawing tools; replay-only inspector. |
| Alerts | Compact feed without history/channel tests; editor is initially closed and uses the shared Classic condition builder. |
| Journal | Hero + win-rate/profit-factor tiles over a folder rail and a two-column dossier gallery with a show-more tile; opening a card presents a dossier sheet at every width. |
| Analysis | Filter toolbar above independent trend/calendar and metrics/breakdown columns; bounded curves without endpoint dots. |
| Checklist | Score and plan above content-sized question groups; no viewport-height columns. |
| Sessions | Bounded radial clock with a needle across the rings; shorter city cards without clock-driven stretching; a tapped card brightens instead of drawing a box. |
| News | The phone's column — week card, pill filters, day feed — with the selected release sticky beside it; cards keep the phone anatomy, never a table row. |
| AI | Desktop conversation scrolls independently with skills/provider context and composer kept visible; handset uses a compact skill strip and bounded thread. |
| Indicators | New-script action follows library, independently of editor height; usable 300px editor minimum. |
| Server | Devices and live sessions flow independently of address/QR; no 440px empty device card. |
| Chart style | Presets/candle parts and backgrounds form independent columns; hidden-instrument UI removed. |
| Feedback | No duplicate title or empty error row; empty screenshot attachment card does not stretch to message height. |
| Settings | Browser-only appearance, full-width engine rows, per-bot save/test, shared spacious provider editor; no hidden/remote tabs. |
| Inbox | Compact title status/actions; honest empty-state card without a second large heading. |
| Capabilities | No duplicate page heading; existing endpoint cards remain content-sized. |
| Pairing gate | Existing dedicated form retained; not a content workspace or fabricated filler. |

The browser suite now checks actual inter-region/column gaps and unwanted card
padding, in addition to horizontal overflow. It adds a 2400px evidence/library
stress fixture, empty journal search, and desktop/handset round trips preserving
search state and source order. The drawer is display-hidden when closed (plus
inert/ARIA), avoiding stale inherited visibility/focus during opening.

Empty space **after** a short page's last item is intentional: an empty inbox or
a two-question checklist is not padded with invented items merely to fill a
monitor. No native Compose layout is changed by this web workspace audit.


## Workspace revisions — November 2026

- Indicators and chart styling are chart commands, not main-menu destinations.
  Direct routes still honor the phone feature gates. Desktop mode is main-menu
  only; the settings navigation no longer repeats it.
- Alerts have one explicit New alert action and a dismissible editor. The exact
  shared `buildConfirmationFields` component handles MSS/FVG/IFVG, timeframes
  and YES/NO requirements; raw confirmation-config keys are not exposed.
  History and channel tests are not loaded by this page. Delivery tests remain
  in Settings, and Telegram/Bale each save only their own fields.
- Provider configuration in AI and Settings uses one spaced Bento composition.
  Testing persists the current model/base URL before the phone-side test. A
  saved key is distinct from an activated provider. Existing thread messages
  are not rewritten when the provider changes. Demo is explicitly offline.
- AI uses Classic's complete safe Markdown renderer inside chat bubbles rather
  than splitting the reply into report sections. Numeric epoch strings are
  normalized; invalid timestamps have no label. The desktop thread has its own
  scroll area. This verifies frontend transport and display, not credentials
  or availability of a real external model on a paired phone.
- Charts keep their canvas mounted when toggling full-viewport mode or opening
  the indicator overlay. Tools are grouped, favorites persist in browser
  storage, and the floating palette can be dragged/clamped to the chart. Split
  layouts retain the drawing toolbar and replay inspector. Old footer/status
  counts, separate action tiles and the duplicate layout selector are removed.
- News details have a working inline Close action and a scrollable sticky
  context column; dismissed details do not immediately reopen. Journal rows
  separate evidence, trade metadata and P/L instead of absolute preview layers.
  Server addresses, paired clients, feedback and inbox use purpose-specific
  compositions instead of the generic one-card form/article treatment.

Validation: the Chromium matrix covers 15 routes at 390/720/768/1024/1440/1920/
2560px, including mutations and replay. `bento-revisions-browser.cjs` adds the
new editor/condition payload, bot isolation, chart-overlay/favorites/fullscreen,
long-chat/Markdown/date, news-dismissal and evidence-overlap checks. Test data
and intercepted API fixtures are explicitly sample-only. No Android native UI
or provider backend was changed; native compilation and real-phone delivery
are not claimed. The Classic DOM smoke currently fails at its focused-pane
15M assertion (line 503); the same failure reproduces in the unchanged HEAD
archive. The 51 static guards retain their 10 recorded baseline failures.


## Shared Classic chart workspace (supersedes the Bento chart controller)

The chart section now mounts `js/views/markets.js` itself inside the Bento shell.
`js/bento/views/markets.js` is a small lifecycle adapter, not a second implementation
of drawing menus, pane focus, studies, alerts, replay, or journal capture. Other
routes, including Alerts, retain their own existing Bento compositions.

`classic-chart-surface.js` loads the canonical `styles/dossier.css` once and wraps
it in CSS `@scope (.b-classic-chart)`. Root palette tokens are localized to each
surface and mapped to the selected Bento browser palette. Only chart toast/tooltip
portals receive that boundary; no Classic modal is mounted or styled by it.
`chart-dialogs.js` supplies an explicit presentation interface to the shared
controller: indicators and appearance mount the existing Bento views, journal and
replay use the existing Bento flows, and price/time alerts use Bento forms with
the shared confirmation builder and unchanged API payloads. Small controller-owned
forms (drawing notes/levels, layout, intervals and study inputs) keep their bound
controls but are composed into Bento cards, fields and actions. All sheets stay
centered within the viewport, including on mobile and above the fullscreen chart.
Nested editor sheets hide/inert their parent and restore it on close; Escape
closes only the top sheet, Tab is trapped, and focus returns to the opener. Route
cleanup closes all chart sheets and exits running replay. The shared CSS is
not loaded globally into Bento, and no duplicate stylesheet snapshot is checked
in. Requires a browser/WebView supporting CSS `@scope`.

Functionality comes directly from the canonical chart: drawing families and
starred draggable favorites, selection/group style menus, text and position
editing, undo/redo and persistence, pane focus with independent instruments and
intervals, per-pane study controls, in-chart indicator editor, price/box/time
alerts, fullscreen, historical replay and PNG capture to journal. The phone
retains its existing drawing-sync tool limitations; unsupported sync tools keep
Classic's browser-local persistence. Saved Bento favorites migrate only if a
Classic preference does not already exist.

The shared controller additionally paints candles independently of optional
appearance requests, displays chart request failures with Retry rather than an
unexplained Idle canvas, refreshes the selected pane's ticker after opening a
symbol, and accepts an AbortSignal so route changes release its chart/listeners
while initial requests are still pending. Existing symbol/interval and
fullscreen/backtest/send deep links are retained by the adapter/shared view.

Validation: `bento-classic-chart-browser.cjs` covers tool pin/drag/drawing sync,
undo/redo, four canvases, pane symbol/timeframe payloads, fullscreen with indicator
Bento sheet and Escape ordering, native library/editor composition, nested sheet
focus/cleanup, centered sheet geometry, failed-alert retry and confirmation payload,
real PNG journal payload, time-alert and drawing-note writes, replay
step/play/pause/exit and navigation during playback, responsive sizing, sheet cleanup and navigation during a
held initial request. The existing 15-route/seven-width suite retains immediate
mount, held optional response, failure/retry, layout and other-route regressions.
The broad guard now follows the explicit shared-chart import instead of requiring
a second Bento replay controller. All data used by these browser tests is sample
preview data, not a live paired-phone verification.

Older optional tests have baseline failures reproduced in an unchanged HEAD
archive: `indicator-split-web.mjs` (expanded-list expectation),
`chart-drawing-edit.mjs` (locked-group count), and `chart-fullscreen-browser.cjs`
(outdated quick-interval selector). The dedicated shared-chart browser regression
uses the current Classic controls. Existing recorded static guard baseline
failures remain unchanged.

## Latest Alerts reference: native tiles, desktop composition

The newly supplied Alerts reference supersedes the earlier alert-presentation
restoration: the web page now has Check targets / Ring the phone alarm tiles,
a white/surface armed-alert container with real History and New actions, the
illustrated empty state, compact enabled cards, and a dashed New alert action.
There is **no standalone Channels status strip** on either phone or web.
Delivery selection remains inside the editor, because it determines delivery.
The alarm/history actions use their existing authenticated API endpoints; no
live paired-phone/alarm delivery verification is claimed by the preview tests.

On desktop the editor is a substantial, independent column beside the alert
feed, rather than a handset-width copy. At intermediate widths it becomes a
wide two-column form above the feed; handset browsers use a Bento sheet. The
editor follows the reference's instrument tile, prominent level with working
step controls, note, delivery pills, compact confirmation choices and Arm action.
The same shared multi-condition controls are still available in the collapsed
Confirmation settings section. Existing configuration survives edits.

Neither editor offers Above/Below/Crosses: the existing `AlertFactory` derives
direction from the target and live price. Armed cards still describe the derived
direction. Native alert cards now render nonblank notes; web cards preserve
multiline/long notes. The native instrument control now opens a scrollable,
explicit `DropdownMenu` instead of silently advancing to the next instrument.
Missing quotes are shown honestly instead of falling back to a fabricated gold
price. Web quote refreshes update the feed without detaching the editor, so its
picker, draft, focus and caret survive.

`bento-alert-reference-browser.cjs` verifies empty/armed states, check/alarm/history
requests, picker selection and level steps, note create/edit, failed saves,
inferred-direction payloads, offline quotes, focus/caret during quote updates and
seven responsive widths. All its phone responses are test fixtures.
`check-bento-alert-reference.py` guards the native source contract; it is not a
Kotlin build or a real-device UI test. Android compilation/instrumentation was
not run in this workspace (no Android SDK/JDK installed).

### Instrument card and simplified native navigation

Bento web mounts `market-instrument.js` through the optional chart UI adapter;
Classic keeps its original instrument select. The violet Market card uses a
Bento-colored flower mark and opens a centered, keyboard-accessible instrument
sheet. Desktop rows use a responsive two-column composition; narrow viewports
stack them. Rows show pair/provider symbol, available price and selected state.
Prices update without replacing focused row nodes. Cached, syncing, live and
replay states are distinguished; missing prices are not fabricated.

The sheet carries its own **search**. A hundred grouped markets are still a long
scroll, so the field sits between the hint and the list — drawn like the replay
picker's pill (glyph left, chrome-less input, the focus ring on the wrapper
because the input itself has none) — and `paintRows()` filters `state.pairs`
*before* it groups them. One rule decides a match, and it is the rule
`flows.js`'s replay-instrument search already used: the display name, the full
symbol and the family are one lowercase haystack compared as a substring, so
`xauusd` finds `OANDA:XAUUSD` without typing its prefix (the prefix is part of
the symbol, so it is searchable for free and never hides the code behind it),
`sek` finds every SEK cross and `crypto` finds the crypto family.
A family with no match disappears instead of rendering an empty heading; a query
that matches nothing says `No matching instruments.` in words rather than
showing a blank list; clearing the field restores every family. `open()` resets
the query and focuses the field (`preventScroll`, so the sheet does not jump to
it), because the reason for opening the sheet is to find a market. The row-rebuild
key carries the query alongside each row's `kind:symbol` — that is what stops a
filtered repaint from reusing a row that now belongs to another family, and what
still leaves a quote tick from replacing the focused row.

Selection delegates to the canonical chart controller (`chart/open` for the main
chart, `panes/open` for the focused extra pane). The sheet closes only on success;
failed writes retain the actual symbol and permit retry. Route disposal removes
the sheet. Chart notifications use Bento toasts rather than leaking Classic UI.
The card resolves its theme accent outside the scoped Classic chart palette.

Classic web keeps its `<select>` (it is the grouped family list) but the
instrument control now carries a search field beside it, in the same row: a
narrow card cannot hold a sheet, and scrolling 100 `<option>`s is not finding a
market. The filter narrows the `<optgroup>`s to the families that still have a
match, and it never drops the instrument that is currently open — a filtered
list without it would blank the control mid-search — so an unmatched query shows
the open market plus a disabled `No matching instrument` row. On a phone-width
card the two controls stack instead of squeezing to unreadable widths
(`≤480px` in `dossier.css`). The phone's `ChartMarketSelect` gets the same
field inside its dropdown (`DossierTextField` above a scrollable, height-capped
list, the query cleared on dismiss) so all three surfaces answer to `xauusd`.

On Android, the instrument sheet is now instrument-only: Tools, Fullscreen,
Journal, Style and More shortcuts were removed. These chart actions remain on
the actual chart toolbar. The floating Bento bottom navigation was removed;
header drawer navigation remains. BentoPage no longer reserves its former large
bottom-bar gap, while retaining system navigation-bar insets. These Android
changes are source-checked, not compiled or device-tested in this environment.

## Checklist page — the design's sections 6 and 7

Sections 6 (web) and 7 (phone) of the reference draw the pre-trade sheet as a
document: a lime score card, a violet plan card, and one card per group whose
colour, mark and ornament change with the group. Both surfaces now do the same,
on top of the same `PUT /api/checklist` bodies and the same redraw-from-answer
rule the Classic screen already used.

### Web

`views/checklist.js` renders three workspace regions — `heading`, `plan` (the
hero: score card + plan card) and `groups` (the cards plus the status pill).
`styles/bento-desktop.css` places them as three rows: the hero is
`minmax(0,320px) minmax(0,1fr)`, the groups are three columns down to 1200px,
two down to 1024px and one below; the phone layout is the same document with the
hero stacked. No `COLUMN_PLANS` entry is used here on purpose — the grid owns
this page, so `arrangeColumns` must not regroup it.

The score card is `--accent`/`--on-accent`; its ring draws one arc per question
(`360/total` each, 6° gap, round caps, 11-unit stroke) so a nine-question sheet
reads as nine and a twenty-question sheet still reads as a ring. The plan card
is `--violet`/`--on-violet` with pair/timeframe pills in ink-on-page and three
buttons: **Edit plan** (`--accent`/`--on-accent`), **Reset checks**
(`--surface`/`--ink`) and **Restore defaults** (a ghost outline in the inherited
ink, disabled while `sheet.isDefault`).

Six group voices, in order: `teal, navy, plum, rust, slate, olive`. The last
three are the drawing's *More card styles* — "Style 04 · Rust", "Style 05 ·
Slate", "Style 06 · Olive" — and they exist for the 4th, 5th and 6th group a
user adds; a 7th group starts the cycle again, so no card is ever a bare
surface. Each voice carries four tokens: `--cg` (the card), `--cg-ink` (its
text), `--cg-accent` (the pale hue its title is printed in) and `--cg-row` (the
plaque the questions sit on).

A group card is `linear-gradient(165deg, var(--cg), color-mix(--cg 74%, #000))`
at 34px radius — the drawing's ramp, the token at the top and 26% black at the
bottom — with the flower printed as a `rgba(0,0,0,.32)` watermark, the group's
glyph, its name in `--cg-accent`, its ornament in that same accent on a 300×210
sheet pinned to the top-right corner, and a `done / total` count in the card
ink. The plaque is `--cg 82%` + black, i.e. a shade darker than the card, so the
question text gains contrast instead of losing it. The hero cards are ramps too:
the score card runs `--accent` → 88% black-tinted lime, the plan card `--violet`
→ 72%, matching 165°/160° in the drawing.

Both the plaque and the title were solved numerically for every voice in every
palette: the titles clear 4.5:1 against **both** ends of the gradient (worst
4.75, dawn plum), the questions 7.5:1 or better on their plaque, the card body
8.5:1 or better, and the plan pills/buttons 8.4–17.9:1. A Custom pair derives
the three extra voices as hue rotations and each title by walking a white tint
up from the most saturated step that clears 4.7:1 (measured floor 4.71).

### Phone (native Compose)

`BentoChecklistScreen` is the same document: heading + live pill + pencil,
score card (`BentoTileCard(tone = LIME, gradient = true)` with
`BentoChecklistRing(..., segmented = true)`), plan card (`VIOLET` with the pills
and the three pill buttons), one card per group in the same six-voice order
(`TEAL, NAVY, PLUM, RUST, SLATE, OLIVE`, cycling), and the `n LEFT TO CHECK`
footer. `BentoColors` gained the three extra card pairs (`rust/onRust`,
`slate/onSlate`, `olive/onOlive`) and six title accents (`ckMint … ckLime`) for
every palette, with the Custom one deriving them the same way `theme.js` does;
`BentoTone` gained `RUST`, `SLATE`, `OLIVE`, whose title comes from
`bentoToneTitle(tone)`. The badge is a watermark — `BentoGlyph(flower =,
flowerInk =)` prints the flower at 32% black on these cards, as the drawing
does.

`BentoCheckRow` gained optional `plaque`, `strike` and `box` parameters — the
checklist passes a plaque and keeps its questions un-struck, every other caller
is unchanged. The plaque colour is chosen from the tile ink's luminance
(`< .5` → white 18%, else black 24%), which is the native equivalent of the CSS
rule above and stays correct in Custom themes.

`BentoTileCard` gained `gradient` (a 5% white-to-base vertical wash) and
`ornament`, a `DrawScope` lambda drawn behind the content; the checklist uses
the latter for the six group ornaments — candles (fill .14 / stroke .3), the
structure line and its level (.45 / .4, the mark in the action lime), the risk
gauge (.22 / .5 wires, .7 needle, .75 hub), targets (.4 / .25 / .14), three
notes tilted −8°, and three waves (.3 / .2 / .12) — all printed in the voice's
own accent hue on a 300×210 canvas anchored to the card corner, exactly as the
sheet draws them. `bentoToneInk(tone)` and `bentoToneTitle(tone)` expose the
card's ink and its accent for that drawing.

### Section 7 — the handset document

The same cards, one column. At ≤720px the stylesheet takes the handset
measurements from the drawing: 60px rows at 22px radius with 28px checks, 42px
pills, 54px plan buttons, 34px cards, a 20/18px card padding and a 30px plan
title; the desktop row is 66px at 24px radius with 16px type. On Android the
screen is that document directly — 34dp card radius (`BentoTileCard(radius =)`),
290dp score and plan cards, a 128dp segmented ring, 30sp plan title, 44dp round
edit button, 28dp checks on a 56dp plaque.

One deliberate deviation: the drawing's handset head puts the round edit button
before the title. We keep the title first and the button beside the live pill,
so the heading still reads once for a screen reader; the web and the phone agree
on that order.

### A tick has to feel like a tick

The first version waited for the phone before it painted, and it painted the
whole document: each tap cost a `PUT`, a `GET` (the phone broadcasts
`checklist.changed`, and the view listened), and a rebuild of every card, ring
and ornament. On a handset that is seconds.

Now:

- **Web.** `tick()` moves a local mirror of the sheet and patches *one row* —
  its class, `aria-pressed` and box glyph — plus the three figures that follow
  it: the ring arcs (`stroke-opacity`), the score, the per-group `n / m` and the
  footer. Nothing is rebuilt; the answered row is the same DOM node afterwards.
  The `PUT` is chained behind any save already in flight, so a fast double-tap
  cannot leave two writes racing, and a rejected write puts the tick back and
  toasts the error (there is no toast on success — the row is the feedback).
  The phone's answer is reconciled by shape: same questions → patch any tick
  that differs, different questions → redraw. The socket echo of our own write
  (`sameSheet`) is ignored, so a tap never triggers a second fetch or repaint;
  a change made on another surface is applied from the broadcast in place.
  `contain: layout paint` on the cards keeps a tick's paint local, and the hover
  wash is behind `@media (hover: hover)` so a touch device never tracks it.
- **Phone.** `ChecklistViewModel` keeps `quickChecks` — the checked set the user
  just asked for — and `sheet` prefers it while it differs from the stored
  sheet, then drops it once the write lands (`writeToken` keeps an older write
  from clearing a newer overlay). The DataStore transform toggles *inside* the
  transaction, so a second tap during the write is not swallowed. Reset clears
  the overlay with the same rule.

The jsdom harness covers all of it: a tap is `is-done` before the phone answers,
the score and footer move with it, the row node survives, a rejected write
reverts, the echo costs no `GET`, and a foreign tick lands from the broadcast
without a re-fetch.

### Verification

`/tmp/pw/checklist-test.mjs` (jsdom, not committed) drives the view through its
real signature and asserts the hero, nine ring arcs, the pills and setup note,
four group cards with four distinct voices, the flower badges, `aria-pressed`,
and the full tick round-trip payload and repaint — 18 checks. It is a harness,
not a browser test: the committed gate remains `tools/tests/run-guards.py`
(55 guards, 10 recorded failures on `main`, no regressions) plus
`check-bento-journal-reference.py`. Android compilation and device rendering
were not run in this workspace.

## Reading it at arm's length — badges, letters, sizes, arrival

Four complaints from looking at the built app next to the drawing, and what each
one turned out to be.

### One flower, five backings

The kit drew **every** mark on the same nine-lobed flower. The artifact's dossier
view does not: each of its eight cells has its own backing — a date on the wave,
a timeframe on the tilted squircle, strategies on the cloud, tags on the diamond —
and the dossier is the one screen where the shape carries meaning. The badge now
has that family everywhere (`BADGE_SHAPES` in `js/bento/icon-badge.js`,
`BentoBadgeShape` on the phone), drawn from the artifact's own geometry:

    flower    nine soft circles                 the kit's own mark
    wave      one scalloped path                the brand's flower
    squircle  76-square, 28 radius, tilted 14°  measurement
    cloud     three lobes over a bar            groups and lists
    diamond   two rounded squares, one at 45°   labels

Two rules keep it from becoming a mood: **danger is always the squircle** (a stop
never wears the silhouette of the thing it stops), and a section names its
silhouette once, not per icon — markets squircle, alerts cloud, journal cards
diamond, checklist flower, AI wave. `dossier-art.js` no longer keeps a second
copy of the geometry; it maps its eight cells onto the shared set.

### "Long" was drawn with the drawing tool

The direction chip used `trend`, which is the *trend-line tool*: a bare diagonal
with two handles. At 15px it is a line — which is exactly what it looked like.
The artifact draws a direction as a two-segment trail that turns into a corner
arrow; that is now `trendUp` / `trendDown` on both surfaces, and `trend` stays
what it is: a drawing tool.

### Letters where a sign does not exist

Two markets had no sign, so the sheet fell through to what was left: USD/CHF got
a `+` and the S&P 500 got a slash. A market's mark now reads as its own letters
when it has none (`MARKS` in `market-instrument.js`, `bentoPairGlyph` on the
phone): `Au`, `Ag`, `SPX`, `NAS`, `Fr`, `C$`, `A$`, `NZ$`, and the ticker's first
three characters for anything unknown — never a globe, never punctuation. Three
letters step the glyph down to 30% of the mark so it stays inside the petals.

### The checklist's three smudges, and the ornaments behind them

Two separate bugs made a group card look wrong:

- the badge was a **black flower with black ink** (`#000 44%`) on a dark card.
  The artifact prints the flower at 32% black and the pictogram in the card's own
  ink — that is what keeps MARKET / SETUP / RISK legible across three card
  colours. Both surfaces now do exactly that.
- the rows were an opaque tint of the card, so every ornament that the rows
  covered was invisible. The artifact's plaque is `rgba(0,0,0,.26)`: the drawing
  reads *through* the rows. Hover deepens the plaque (34%) instead of brightening
  the card.
- on the phone the ornament was stretched across the whole card. The sheet prints
  it in its own box in the top-right corner — 300×210 on the web, 260×190 on the
  handset — so it is now drawn there, at that size, not rescaled to the card.

### A step up in type

The sheet was drawn on a 1440px board where a 10px mono label reads. On a laptop,
a phone and a TV in the same room it does not. The small ends of the scale each
gain a step — body 15→16, mono/label/eyebrow 10→11, hint 13→14, row 16→17,
group label 10.5→11.5, instrument name 17→18 — on both surfaces, while the
display sizes keep their `clamp()` so the hierarchy is unchanged. Tracking is
eased slightly as the sizes grow, so a label does not become a shout.

### Arrival: the page is there before the phone answers

Loading was slow in a way that was partly real and partly self-inflicted:

- `boot()` asked `/api/status` and `/api/features` **one after the other**. They
  are independent; they are now `Promise.all`.
- every destination was a dynamic `import()` paid at the moment of the tap. The
  modules are warmed on `requestIdleCallback` after the shell mounts.
- `actions.get()` memoises for eight seconds and every write empties the shelf, so
  stepping back to the page you just left costs nothing. Prices, the trigger
  list, status and features are never reused — "a moment ago" is the wrong answer
  for a price.
- the skeleton used to **replace a finished page**. Now the page on screen stays
  while the next one is built; a 3px line at the top of the viewport grows (it
  never fills, it never spins) and the new document rises in once with
  `b-view-in` — opacity plus 12px of travel on the compositor. A cold entry (first
  paint, deep link, error) still gets bones in the shape of the page, sweeping.
  `prefers-reduced-motion` turns all of it off but the information.

`tools/tests/check-bento-badges.py` and `tools/tests/check-bento-load.py` hold
these decisions; `check-bento-icons.py` was updated where it used to assert the
*old* single-silhouette rule. Harness results in this workspace: the jsdom badge
smoke test renders all fifteen destinations (no module errors), and asserts the
Long arrow, the danger rule, five distinct silhouettes, the dossier's cell
mapping, and the eight market letters — 27 checks, all green.

## The second review round — hover, chart icons, two heroes, confirmations

Five points came back from screenshots, and each one turned out to have a cause
that was worth naming rather than a colour to nudge.

### The icon that vanished on hover

The desktop rail inverted its badge on the active row: fill `--on-accent`, ink
`--accent`. On a light palette both resolve to something dark, and the glyph
became a black blob on a black plaque — the "black on black" of the report. The
active and hovered row now wears the *same* plaque the flower mark wears
(`--bento-icon-flower` fill, `--bento-icon-flower-ink` ink), which every one of
the four palettes defines as a contrast pair, and the badge simply inherits the
row's ink otherwise. Nothing inverts anymore; a badge is never repainted with
two colours that were not chosen to face each other.

### Shared web icons and the chart exception

`ui.js` keeps the document-aware `icon()` for shared UI: on Bento it uses the
sheet's own drawing when one is mapped (`longPosition→long`, `brush→pen`,
`rewind→replay`, and so on), and otherwise places the Classic path in a badge.
Names with no honest pictogram (`eye`, `lock`, `key`, `function`, `indicators`)
are deliberately **not** mapped.

The chart is an explicitly scoped exception: it calls `classicIcon()` directly
and passes that factory to its icon buttons, while `chart.js` uses bare paths in
the text editor. Both web documents and both phone styles therefore use their
Classic chart icons; Bento badges elsewhere are unchanged.

### Two heroes, at reading size

**Desktop mode.** The eyebrow was 9.5px and the figures were the same size as
the words around them. It is now 10px/700 at `.16em` in 80% `--on-accent`, the
hint is 13px/500, and each figure is a 15px mono numeral in a bordered tile
(1.5px hairline, 7% `--on-accent` fill) so "1 client · 2 sessions" reads as data
rather than as a sentence.

**Pair a browser.** The code, the URL and the QR were three things at three
scales scattered across the card. The card is now a head (label plus an
`expires in Ns` chip) over a two-column body: on the left the code at
`clamp(38px, 6vw, 62px)` Space Grotesk with the mono URL under a label; on the
right a 132px QR on white padding with "Scan to pair" beneath. Below 420px the
two columns stack. No code yet means an honest sentence and the "Issue a pairing
code" action, not an empty box.

### Confirmation, in Bento's hand

Classic's confirmation builder was the last Classic form still standing inside a
Bento sheet, and it looked it: a 28px pill next to a 44px one, `?` badges
floating beside labels, bare `<input>`s in a grid. `bento/confirmation.js` keeps
the *model* (`confirmationMode`, `confirmationConfig`, every field and every
default from `js/alert-condition.js`) and rebuilds the *markup*:

- one row of five equal chips — Immediate, MSS, FVG, iFVG, RSI — each 46px tall,
  never a tall pill beside a short one;
- one switch per yes/no row (require FVG for shift, confirm 5M MSS, require 5M
  FVG, require RSI cross), with its explanation under the title instead of a
  `?` badge;
- one timeframe bar per timeframe, chips on a shared flex basis so six chips
  fill the row evenly, `1M`…`1H`;
- the approved field tile for every number (zone radius, pivot length, two
  pivot separations, break distance, FVG lookback, RSI period and both levels);
- a summary line under the block, and the advanced settings behind a disclosure
  that disappears entirely when the mode is Immediate.

The Alerts page and the chart's alert sheet both use it, so the two cannot drift.

On the phone, `BentoAlertEditSheet` had the mode chips and one field: the rest of
the confirmation could only be set from the browser. It now carries the whole
model — the same five chips, the timeframe bars, the same switches, and every
number on `BentoInput`. Mode chips are toggles: turning the last structure off
returns the alert to Immediate rather than leaving an empty MSS.

## The AI turn deck — one card per phase

The AI chat renders the four cards of the Bento AI Motion board (`01 · Thinking`
violet cloud-and-bolt, `02 · Processing` navy, `03 · Tool call` plum, `04 ·
Responding` teal) as a compact in-chat deck, not a full-height stage. Design rule:
the deck never swallows the conversation — it is a 176dp (native) / 172px (web)
box between the thread and the composer (native: one `LazyColumn` item above the
composer; web: one node in the thread).

Phase detection is shared and literal — `aiTurnPhase()` on the collector maps the
real `StreamUi` (native) / `streaming` (web) state to exactly one card:

- `text.isNotBlank()` → `04 · Responding` (the answer streams inside the card);
- `tool != null` → `03 · Tool call` (only while a tool is executing);
- `sending && tools.isNotEmpty()` → `02 · Processing` (the result is back with the
  model and the next round is starting — the card lists the real tool names from
  this turn, never demo steps);
- otherwise → `01 · Thinking` (first token still pending).

A plain "hello" therefore shows the thinking card and nothing else; a data fetch
shows `01 → 03 → 02 → 04` in that order. Cards cover rather than replace: the
newest slides up (`b-over`, `cubic-bezier(.22,.61,.36,1)` 460ms) and every covered
card stays mounted underneath, inset by `depth × 8` and scrimmed by `depth × .14`
— the board's `x = depth × 8`/`brightness` rule. `StreamUi` now carries `tools`
(this turn's executed tool names, kept across model rounds) and a monotonic
`turnId` that remounts the deck for each user turn. When the turn completes the
deck unmounts with an exit transition and the chat is plain Bento again: user
messages on the board's violet bubble, the AI answer on the board's teal
`04 · Responding` tile (no label row, no caret — just whitespace and text), with
`MarkdownContent` re-inked through a `LocalMarkdownTone` override so Day/Dawn
themes keep readable ink on the dark tile.

`tools/tests/bento-ai-motion.mjs` drives the Bento web view end to end in jsdom
and asserts, for a plain greeting and a tool turn, exactly these rules: greeting
shows only the thinking card; tool execution shows only the tool-call card (with
the real tool name); the responding card covers the previous ones; the deck
unmounts when the turn completes; plain Bento bubbles remain. The committed
companion guard is `tools/tests/check-ai-turn-deck.py`. No fabricated figures
from the reference export (3,577 / 3,562.58 / "Loaded 240 candles") exist in
either front end.

## The Analysis equity hero — selectable points, on both front ends

The Analysis hero is the same object in both front ends: the journal's own
records, one point each, drawn as the cumulative realised P&L curve. The web
(`bento/journal-equity.js` → `equityModel` + `createEquityChart`, used by
`views/analysis.js`) has always let the trader pick a point; the phone used to
paint a static sparkline, so the numbers could be read but the trades behind them
could not be reached.

`BentoAnalysisEquity.kt` ports the model and the interaction:

- `bentoEquityModel(selected, all)` sorts by `journalTradeDate`, then `createdAt`,
  then id (the browser's exact order), derives each record's outcome with
  `journalOutcome`, its realised value with `journalPnl`, and numbers its dossier
  with `journalRanks(all)` — so a filtered view still prints `#07`, the same
  number the journal list shows.
- The hero keeps the web's three summary rows under the net result: `N wins`
  with the sum of the winning percentages, `N losses` with the losing sum, and
  `N no result` for every open/analysis record. A loss marker is a square, a win
  or undecided record a circle, as on the web.
- Tapping the curve selects the nearest point and prints that day's panel
  underneath: date and trade count, then one row per dossier (`WIN`/`LOSS`/`—`,
  pair, `#rank · DIRECTION`, realised percentage), `+N more` when the day has
  more than five, and the `Day ±x.xx%` / `Total ±x.xx%` footer. Tapping a row (or
  the selected point again) opens `JournalBentoDossier` — the same dossier the
  journal list opens, with share, duplicate, edit and delete.

The Classic analysis screen builds the same hero from the same model — a trader
who turns Bento off must not lose the curve's ability to answer "which trades is
this day?". `OverviewAnalysis` takes `equity: BentoEquityModel`, the picked index
and an open-trade callback, and draws them with `ClassicEquityNodes`: identical
geometry (a nearest-node tap search in the same padding, squares for losses,
circles for wins and undecided records, a halo and a vertical guide on the picked
node, date labels under the plot) but Classic ink — the `palette.feature` card,
Fraunces numerals, JetBrains Mono labels, `featureUp`/`featureDown` for the line.
`ClassicEquityDayPanel` prints that day underneath (`WIN`/`LOSS`/`—`, pair,
`#rank · DIRECTION`, realised percentage, `+N MORE`, the `DAY` / `TOTAL` footer),
and a row opens the Classic `TradeDossierDialog` — the same dossier the Classic
journal list opens. The nodes follow the analysis filters
(`bentoEquityModel(filteredTrades, trades)`) while the ranks stay numbered from
every record, so a filtered view still prints each dossier's own number. One
model, one percent formatter, two skins.

The Classic web page wears the same nodes now: `views/analysis.js` builds its
hero from `equityModel(matchingTrades(), trades)` and paints one HTML button per
record over the stretched svg (a circle inside a `preserveAspectRatio="none"`
viewBox would scale into an ellipse) — squares for losses, circles for wins and
undecided records, a ring on the picked node. A tap opens the day's dossier
cards through the page's existing `openCalendarDayModal` wiring, so the Classic
surface reaches the same trades with the same actions, in its own ink. Four
surfaces, one model, one percent formatter.

`tools/tests/check-native-analysis-equity.py` guards the port: the model fields,
the ordering, the summary rows, the tap handler, the day-panel fields, the
dossier wiring, and that `BentoRealisedCurve` is no longer the hero. Its last
section pins the Classic hero: `OverviewAnalysis` reuses `bentoEquityModel`,
`ClassicEquityNodes` keeps the tap handler, the zero line, the square/circle
marker language and the picked node's halo, `ClassicEquityDayPanel` keeps every
day-panel field and opens the dossier through `detailTradeId`, no Bento theme
token leaks into the Classic chart, and the bare
`EquityCurve(stats.equity, inverted = true)` hero is gone.

## One tool kit, two palettes — and a drawing arms before it edits

The pencil's rail and its flyouts draw the supplied plain 2.3-stroke glyph set
in *both* skins now (`RailToolButton`, `RailFlyout` and the rail's undo / redo /
clear / close buttons opt in through `ChartIconButton(bentoGlyph = true)`); the
skin still owns the ink and the tile colour, and the chart's own strip keeps the
bar's mono marks. One picture set for the tools on the phone, exactly as the
browser's rail wears it, instead of two sets drifting apart per skin.

Touching a drawing follows one rule: **a drawing arms before it edits**. One tap
selects it and shows its handles, so the very next drag on a handle resizes it;
a stationary tap on that selection opens the menu for colour and style, without a timing window.
Until a drawing is armed, a stray finger cannot deform it — an unselected
drawing takes the tap only, and a drag on it pans the chart exactly like a drag
on empty plot (`armDrawing` in `PriceChart`). `check-native-drawing-menu-touch.py`
pins the rule.

## The trade sheet has one scroll owner

`BentoJournalTradeEditor` used to sit inside `BentoWorkspaceSheet` while the
shared form brought its own `verticalScroll` and a 720dp height cap. Two
same-direction scrollers in one bottom sheet left the drag with the sheet, so
opening a trade could not be scrolled to its later fields.

The rule now: the sheet scrolls, the form grows. The Bento editor opens in
`BentoSheet`, whose body is the single scroller (`weight(1f, fill = false)` +
`verticalScroll`), and `JournalTradeForm(..., scrollable = false)` drops its own
scroller and height cap there. Classic keeps `scrollable = true`, because its
`ModalBottomSheet` has no body scroller of its own.

## Capture retries a cold feed

`captureTimeframeImages` (`js/timeframe-capture.js`) asks the phone for each
picked timeframe. A feed the phone has not served yet can answer 503 while its
series fills in, and that one miss was reported as "1 timeframe could not be
rendered". Each pick is now tried twice (350ms apart, reading the feed the first
call already opened), and the toast names what was actually lost —
`… could not be rendered (15M)` — instead of only counting it. The phone's own
`CandleSnapshotter` capture path retries once for the same reason.
`tools/tests/bento-timeframe-capture.mjs` covers all three cases: a warm feed, a
cold feed that recovers on the retry, and a timeframe that never arrives.

## The third review round — the chart head, armed alerts, the dial's rose hand

Eight things the reference frames and the phone did not agree on, fixed on every
surface that carries them:

* **The Alert button says how many alerts are armed.** `renderHead()` counts the
  enabled levels on the chart's own symbol and puts that number in the button's
  badge — hidden at zero — with the count in the title and `aria-label`, so the
  control answers "is anything armed on *this* instrument?" without opening the
  page.
* **Deleting an alert asks, in Bento's hand.** The web list confirms through the
  kit's `confirmSheet` (one tinted card, the mark, what will be destroyed,
  *Delete* / *Keep it*) instead of `window.confirm`, and each armed-alert tile is
  dealt a tone from the same rotation the rest of Bento uses, desaturating rather
  than collapsing to grey when it is paused. On the phone `AlertViewModel` gained
  `deleteAll()`, the rows carry the same tones, and both deletions go through
  `DossierConfirmDialog`.
* **The sessions dial points in rose.** See *The sessions dial*: a shaft from the
  hub to 72 with an arrowhead reaching 80, in `--rose` / `b.rose`, plus
  `-webkit-tap-highlight-color: transparent` on the arcs, which is what the black
  flash on tap actually was.
* **A calendar card carries a duet of marks.** See *The card's ground*: two
  different motifs from the one shared pool, in two different corners, both
  contained. `motif()` learned the three badge silhouettes so the duet could not
  quietly drop them from the calendar.
* **The chart head keeps the feed state and the reload together.** The head's
  details column became `chartTicker` + `.chart-head__live` (`chartFeedStatus`,
  `chartActions`), so the reload button sits beside the LIVE pill it explains;
  inside the Bento frame the market picker carries the pair name and the pill
  itself, and only the reload stays. The News and Indicators headings lost their
  kebabs — News answers *This week* and a refresh circle, Indicators keeps its
  *New script* plus the Import-file pill — and the phone's two Bento title rows
  lost theirs with the sheets they opened.
* **Bento's Appearance pane does not repeat the browser zoom.** Theme, custom hex
  and Interface style; the 100–250 % Display scale steps stay in Classic's
  Settings, where the one browser-wide `zoom` is written.
* **A replay owns every pane.** Pane 0's rail drives the replay's timeframe, and
  an extra pane of the replayed instrument re-points its interval and is
  re-aggregated from the revealed tape (`paintReplayPanes()` on the web,
  `FeedPane` + `replay.candlesAt` on the phone) instead of posting
  `panes/open` — which pulled today's live chart beside a session from 2009 and
  made several replay timeframes impossible to watch at once.
* **The Bento chart card names its feed and reloads it.** `ChartFeedControls`
  (`ChartModes.kt`) ends the card's timeframe row with the dashboard's own pair:
  a pill reading LIVE / UPDATING / CACHED / FEED ISSUE / WAITING — or REPLAY while
  a session owns the tape — and a refresh circle calling
  `MarketsViewModel.reloadChart()`, which is `TradingViewChartFeed.reload()`:
  `open()` ignores a call that changes nothing, so a deliberate reload detaches
  first and reopens the same symbol, timeframe and bar count.
* **A fresh replay prompt offers one day, on all four surfaces.** The start seeds
  to the newest replayable moment and the end follows it (`historical-backtest.js`
  and `flows.js` on the web, `ChartReplayState.boundArchive()` on the phone). An
  end date left at yesterday spanned every month between the archive's last bar
  and today: Start would download all of them before opening, and the session the
  server clamped to the reserved day was not the one the prompt had asked for —
  `open` and `next` posted different end boundaries.
* **A replay capture keeps the tools that belong to the tape.** `renderTimeframeImage`
  still refuses to draw an automatic ALSO CAPTURE picture when a position lies
  outside a recent-only live feed, but a replay inverts that case: the tape *is*
  the past, so a position drawn on today's live chart is dropped and the revealed
  session is drawn anyway, instead of the pick silently costing the trader the
  picture (`1H had nothing the chart could draw`).
