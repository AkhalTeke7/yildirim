# Yildirim — Fully Local Native Android App (Kotlin)

Yildirim is a native Jetpack Compose rebuild of the Price-Alert website that runs
**entirely on the phone — no Cloudflare Worker, no server, no Firebase**. It
keeps the same "dossier" design language, fonts and animations, and talks
directly to the public upstreams the website used behind its proxy.

> راهنمای فارسی: [README.fa.md](./README.fa.md)

## Where each feature runs now

| Feature | Website (Cloudflare) | This app (on-device) |
| --- | --- | --- |
| Live prices | Worker → TradingView | Direct TradingView widgetdata WebSocket; scanner snapshot is a manual fallback |
| Chart candles | TradingView embed iframe | Native chart drawn by the app from TradingView's chart socket (`data.tradingview.com`); the embed iframe stays available as an optional view |
| Economic calendar | Worker proxy | Direct call to `chartevents-reuters.tradingview.com`, dispatched on IO |
| Alerts | Durable Object | Local Room database + per-tick WebSocket evaluation |
| Alarm | FCM push | Local looping alarm, vibration, full-screen notification |
| AI keys | Stored server-side | App-private DataStore on the phone |
| AI chat | Proxied `/api/ai/chat` | Direct provider calls from the device |
| Journal | Browser localStorage | Local Room database |

## Screens

- **Markets** — one chart at a time, with a market selector covering 47 Forex,
  crypto, metals, and index symbols. Live quotes come from TradingView's internal,
  undocumented quote WebSocket; the scanner snapshot is a manual fallback and
  reports errors without blocking the UI. This protocol may change without notice;
  TradingView does not expose a supported public data API.
  The chart itself is drawn **natively** from TradingView's chart socket
  (`chart_create_session → resolve_symbol → create_series`), so it no longer
  depends on the embeddable widget iframe that fails to load on many networks:
  candles, 5m/15m/1h/4h/1d timeframes, price axis, last-price tag, and a live tick
  line as the fallback when no candles arrive. A `NATIVE / EMBED` toggle still
  offers the official TradingView widget when the iframe is reachable.
  The card keeps the website's **Draw alert line** overlay: drag or tap a
  horizontal line to set a target, with a synced numeric field, channel, and note.
- **Alert** — full local CRUD, Persian/Arabic digit normalization, 500-character
  note counter, Phone/Telegram/Bale channels, triggered history, and test alarm.
  On a crossing the app renders a chart image from recent live quotes with the
  target line: Phone shows it on the alarm screen/expanded notification, while
  Telegram and Bale receive it as a photo captioned with the alert details.
- **AI Console + local tools** — the model can issue fenced `tool` calls to read
  on-device data: live prices, pending alerts, triggered history, journal summary
  and the weekly calendar. A `draft_alert` call renders a confirmation card; the
  alert is only saved when you press Save — the AI can never create one itself.
- **Journal** — native Room-backed trade dossiers following the website Journal's
  fields and local-only workflow: pair, date, Long/Short, WIN/LOSS/BE, multiple
  strategies, USD PnL, tags, notes, and up to three chart images with captions.
  Includes pair/outcome/strategy/search filters; Overview, Strategy Lab, and
  Calendar & Equity analysis; and JSON v2 import/export. Imports merge strategy
  names and add only unseen trade IDs. Export embeds compressed JPEG data URLs for
  local images; imported data URLs are stored in app-private files.
- **News** — weekly economic calendar rebuilt to match `news.html`: the
  `01 // WEEK` toolbar card with the range in Fraunces, `All / High / Medium+`
  chips with the inset red rule, a country selector, and one bordered day card
  per weekday (`02 // MON` …) with corner brackets, the `TODAY` badge, and event
  rows that show the local clock plus `UTC-4`, importance dot, country flag,
  `RELEASED` pill, and Actual/Forecast/Previous columns. Days are always listed
  Monday → Friday in chronological order, times parse every ISO-8601 offset, and
  the day grouping uses the device's local timezone, so an event can no longer
  drift into the wrong day or appear out of order.
- **AI Console** — six built-in skills plus custom skills, real SSE streaming
  (OpenAI-compatible, Anthropic, Gemini), ambient animated backdrop, animated
  hero, per-skill local history, and an offline Demo channel.
- **Settings** — night/day/dawn themes, Telegram and Bale bot credentials,
  bot-message tests, alarm test, and AI provider key management.

## API keys

Keys are entered in **Settings → AI provider keys** and stored in app-private
DataStore. They are sent only to the provider's own API — there is no middleman.
Use **Test** to validate a key and **Use in chat** to activate the provider. The
built-in Demo channel works without any key or network.

## Local alert engine

While enabled alerts exist and the foreground monitoring service is running,
the engine evaluates each incoming TradingView quote tick; there is no polling
interval. On a crossing it writes a triggered event, removes the alert, and
sends a Telegram/Bale notification when configured. A failed bot delivery falls
back to the local looping alarm, vibration, and full-screen STOP activity.
TradingView's quote protocol is undocumented, so real-world availability must
be verified on the target device and network.

## Build

Android Studio Hedgehog+ and JDK 17. `minSdk 26`, `targetSdk 34`.

```bash
./gradlew assembleDebug        # debug APK
./gradlew assembleRelease      # release APK (lint is not part of this task)
```

No backend, no Firebase, no `google-services.json` required.

Release builds do **not** run lint as part of assembling the APK
(`checkReleaseBuilds = false` in `app/build.gradle.kts`). The release-only lint
pass pulls `com.android.tools.lint:lint-gradle` at build time; on networks or
mirrors where that artifact is unreachable the whole release build fails with
`Could not find com.android.tools.lint:lint-gradle:<version>` even though the
code compiled. Run static analysis explicitly when you want it:

```bash
./gradlew :app:lintRelease
```

### Editing `app/build.gradle.kts`

Inside a Gradle Kotlin DSL script the bare name `java` resolves to Gradle's
`java { }` extension, so fully qualified names such as `java.text.SimpleDateFormat`
or `java.util.Date` fail with `Unresolved reference: text / util`. Import those
classes at the top of the file and use the simple names instead — that is what
`repairSources` does.

### "Expecting a top level declaration" sprayed over one file

That log shape is not a compiler problem — it means the file on disk is
corrupted: either git merge markers (`<<<<<<<` / `>>>>>>>`) survived a conflict,
or an old copy of the file is followed by a new one (re-extracting a zip over an
existing folder does exactly this, and the file ends up twice as long).

`checkSourceIntegrity` runs before every build, names the offending files with
their marker count, and prints a ready-to-run repair command:

```
> Task :app:checkSourceIntegrity FAILED
Corrupted source files in this working copy (2):
  app/src/main/java/.../NewsScreen.kt - 6 merge markers (first at line 412)
  app/src/main/java/.../MarketsScreen.kt - the file was written twice (more than one 'package' line)

Fix the checkout instead of editing around it. Any of these works:
  1) Restore only the files listed above, from the main branch:
     git checkout origin/main -- app/src/main/java/.../NewsScreen.kt app/src/main/java/.../MarketsScreen.kt
  2) Re-sync the whole tree (drops uncommitted edits):
     git fetch origin && git reset --hard origin/main
  3) Not a git checkout? Extract/clone into an EMPTY folder instead of
     over the existing one, or overwrite exactly the files listed above
     with the copies from the archive.
```

Option 1 is the least destructive: it repairs only the broken files and leaves
the rest of your working copy alone. Back up uncommitted work before option 2.

### Repair it from the build

You do not need to do the above by hand — let Gradle restore the files from git:

```bash
./gradlew repairSources
```

It lists what is broken, copies each file it is about to replace into
`build/source-backup/<timestamp>/`, restores exactly those files from
`origin/main` (falling back to `main`, then `HEAD`), re-scans, and only then
declares success. Healthy files are never touched, and a second run is a no-op.
In a folder that is not a git checkout it refuses to guess and tells you to
extract the archive into an empty folder instead.


### `checkNamedArguments` — catch renamed parameters before the compiler

Renaming a composable parameter (say `country` → `selected` on `CountrySelector`)
leaves the call sites behind, and the compiler then prints the paired errors
`No parameter with name 'country' found` and `No value passed for parameter
'selected'` — usually only after Gradle has already pulled the whole Android and
Compose toolchain. `checkNamedArguments` runs on every `preBuild` and needs no
Android SDK at all, so it fails in seconds instead:

```
> Task :app:checkNamedArguments FAILED
Call sites do not match their declarations (1):
  app/src/main/java/.../NewsScreen.kt:443 - CountrySelector() has no parameter 'country' — declared as (selected, countries, onSelect)

Fix the call site (or rename the parameter). This check needs no
Android SDK, so it also catches the mistake behind
'no parameter with name' / 'no value passed for parameter'.
To skip it: ./gradlew assembleDebug -x checkNamedArguments
```

It compares named arguments against the declaration in the same file, splits
arguments with bracket awareness (so trailing lambdas and default values are not
mistaken for arguments), ignores comments and string literals, and skips any
function that is declared more than once — overrides and overloads are never
reported. To silence a genuine exception, run the build with
`-x checkNamedArguments`.

## Live data: what each screen does when TradingView is unhappy

**Markets / chart.** The card draws the native renderer by default, so it never
ends up as an empty rectangle: candles from TradingView's chart socket, or the
live price line (seeded with the last known quote) when only quotes are
available. It supports pinch to zoom, drag sideways to walk through history and
double-tap to snap back. The `WIDGET` chip swaps in TradingView's own Advanced
Chart embed (full quality, crosshair, tools) and returns to native automatically
if that iframe cannot load — on filtered networks it used to render as a blank
box, which is why it is no longer the default.

**Quotes.** Live prices come from TradingView's widget socket. When that socket
is down — blocked network, proxy, sleeping radio — the feed falls back to the
REST scanner snapshot every ~12 s and publishes those prices through exactly the
same streams. The market card therefore keeps a price instead of "NO QUOTE YET",
and the status line says which path is in use.

**Alerts.** Crossings are evaluated by the foreground monitor *and* inside the
app process, against both socket ticks and the REST fallback, so an armed target
still fires when the socket died hours ago. Opening the Alerts screen re-checks
one snapshot immediately and then once a minute while it is visible.

## News and the economic calendar

* The calendar always follows the device clock: if a week rolls over while the
  app is in memory the list reloads itself instead of freezing on the old week.
* The card for **today** is drawn first (the site does the same), so on a Friday
  the screen opens on Friday rather than on Monday.
* `‹` / `›` walk to the previous or next week and `THIS WEEK` jumps back; each
  week is cached separately.
* The All / High / Medium / Low chips are exact importance levels (>=1, 0, <0,
  the same buckets the reference site uses) and each shows how many events it
  matches. The feed is requested with `minImportance=-1`, so `All` really is
  everything — including low-importance news the server used to trim away.

### Interaction notes (latest pass)

* **News weeks** — days that are already over are not rendered for the week you
  are in: on a Friday you see Friday (and the weekend's absence), not Thursday
  and Monday behind it. `‹` / `›` still shows exactly one other week at a time.
* **Chart** — horizontal and vertical zoom are independent: a sideways pinch
  zooms the time axis, an up/down pinch zooms the price axis, one-finger drags
  pan whichever axis they started on, and a double-tap resets both.
* **Journal images** — the lightbox zooms from 1x to 6x with two fingers, pans
  with one, and a double-tap toggles fit / 2.5x.
* **Settings** — the page is an index of five collapsed panes (Appearance, Live
  alert engine, Telegram & Bale, AI provider keys, Custom skills). Tapping one
  opens it and closes the previous, so the page stays short and you only see the
  group you asked for.

### News behaviour, final shape

* The screen follows the calendar on its own: while the current week still has
  weekdays left it shows that week, and on Saturday/Sunday (or after a rollover
  while the app is open) it moves to the next week. There is no "next week"
  arrow — only `‹` to look back, plus `THIS WEEK` to drop a manual week again.
* Days that are already over are not rendered, so a Friday screen is Friday.
* Every number is counted over the days that are actually on screen, so the
  header and the filter counts always match the cards.
* The importance filter is a single expandable row (same pattern as the country
  picker) offering All / High / Medium+ / Medium / Low. The default is
  **Medium+**, which is exactly what the reference site requests
  (`minImportance=0`); `Low` is there when you want the low-importance noise.
* No fade-in animation on the cards: the tab renders instantly.

## Chart interaction (touch, TradingView-style)

The native chart now behaves like a real chart instead of a zoomable picture.
Three hit regions, each with a generous touch band, and the gesture type is
locked the moment a finger lands — it cannot change until every finger is up:

| Where you touch | What it does |
| --- | --- |
| Plot body, one finger | Pans. Horizontal moves walk through history, vertical moves the visible price band. Neither scale changes. |
| Plot body, two fingers | Pinch zooms the **time axis only**. The bar under your fingers stays under your fingers; price scale untouched. |
| Right-hand price axis (`PRICE ↕`) | Vertical drag rescales **price only** — candles get taller or shorter, the candle width and time scale do not move. |
| Bottom time axis (`TIME ↔`) | Horizontal drag changes **candle width only** — bars get wider or narrower, price scale does not move. |

* **No auto-lock, no snap-back.** Releasing a gesture leaves the chart exactly
  where you left it; nothing pulls the view back to the newest candle.
* **New candles never reset your view.** The candle count, the offset and the
  price scale live in Compose state that is keyed to the symbol/timeframe, not
  to the data list, so an incoming bar is simply appended.
* **Auto-scale steps aside.** While you have not touched the price axis the
  range follows the visible bars (TradingView's default). The first vertical
  drag on the axis or on the body switches to `MANUAL SCALE`, and from then on
  auto-fit never overrides you. Double-tap returns to `AUTO SCALE`.
* Drags are incremental (per-event deltas, never absolute positions), so there
  is no jump when a second finger arrives and no inverted movement on Android
  or iOS — the handler only uses pointer deltas and the canvas geometry.

## Trading terminal (OpenCharts)

`MARKETS → Open terminal` opens the full charting section: the
[OpenCharts](https://github.com/dylanpersonguy/OpenCharts) terminal, running
offline from `app/src/main/assets/opencharts/` inside a WebView. It is the same
application as upstream, with every feature switched on:

* candlesticks with volume, OHLC legend, bid/ask lines and a bar countdown
* timeframes 1m / 5m / 15m / 30m / 1h / 4h / 1d / 1w, infinite history
  scroll-back (each swipe back asks TradingView for older bars)
* indicators SMA, EMA, RSI, MACD, Bollinger Bands, ATR, Stochastic, VWAP
* the full drawing suite (trend/ray/extended/horizontal/vertical lines,
  parallel channel, Fib retracement and extension, rectangle/ellipse/triangle/
  arrow, long/short position, measure, text) with magnet mode, 45° snapping,
  multi-select, an object tree, per-symbol persistence and line-cross alerts
* chart settings dialog, context menu, templates, watchlist, DOM ladder, order
  ticket, trade journal and session replay (play/pause, 0.5×–10×, seek)
* a paper account ($100k, 100× leverage) that marks positions against the same
  live prices the chart draws

### How it is wired

```
WebView (assets/opencharts)          Kotlin
───────────────────────────          ──────────────────────────────────────────
YildirimNative.request(json)  ───▶   OpenChartsBridge
   ├─ symbols                  ◀──   TRACKED_PAIRS (46 TradingView symbols)
   ├─ candles {symbol,tf,       ◀──   ChartHistory — own chart socket, cache
   │   limit, fromMs}                  per SYMBOL|INTERVAL, request_more_data
   └─ connect / disconnect            shared TradingViewQuoteFeed
YildirimBridge.onTick         ◀──   quote feed ticks (shared with alerts)
YildirimBridge.onConnection   ◀──   feed status
YildirimBridge.onResponse     ◀──   {id, ok, result | error}
```

* The page is served from a virtual `https://appassets.local/` origin by a
  `WebViewClient.shouldInterceptRequest` that reads **only** `assets/opencharts/`.
  A `file://` origin was not an option: ES modules are blocked by CORS there, and
  `localStorage` (drawings, templates, journal) would be wiped with it.
* Nothing outside that bridge is exposed to the page — no files, no credentials,
  no arbitrary Kotlin calls, no navigation away from the bundle.
* Prices are the app's own TradingView feed, so an armed alert and the terminal
  can never disagree. Ticks are pushed only while the terminal is on screen.
* Candles come from `ChartHistory`, a request-driven chart socket with a bar
  cache, endpoint rotation and `request_more_data` pagination — the native
  `PriceChart` keeps using the long-lived `TradingViewChartFeed`.

### Rebuilding the bundle

```bash
cd web/opencharts
npm install --ignore-scripts --no-audit --no-fund
npx tsc --noEmit
npm run build
node scripts/copy-to-assets.mjs   # dist/ → app/src/main/assets/opencharts/
```

`npm run vendor:opencharts` re-clones OpenCharts at the pinned commit
`d3fc63cc002e6e651801be6e952e7514e58fa5fe` (v0.3.0 — it is not on npm), builds
its library and rewrites `vendor/dylanpersonguy-opencharts-0.3.0.tgz`.

Licences: OpenCharts is MIT, and the charts are TradingView Lightweight
Charts™ (Apache-2.0). **Both notices ship and the TradingView attribution logo
stays visible** — see [`third_party/README.md`](third_party/README.md).

## Pine Script indicators

`PRICE CHART → INDICATORS` opens the indicator platform. It is a real
interpreter, not an editor shell: `pine/` contains a lexer, a recursive-descent
parser and a bar-by-bar tree-walking interpreter with a step budget, and the
chart renders what the script actually produced.

* **Add**: paste code, load a `.pine`/`.txt` file, or pick a saved script from
  the library (two samples ship with the app: *ICT Order Blocks* v6 and
  *Momentum Suite* v5).
* **Per chart**: every attachment belongs to one symbol + timeframe, keeps its
  own code snapshot and its own `input.*` values, and can be hidden, removed,
  re-opened in the editor or re-attached later — removing it from the chart
  never deletes the library entry, and deleting a library entry never breaks a
  chart that already uses it.
* **Settings**: `input.bool/int/float/string/color/timeframe/source` become
  native controls (switch, stepper, text field, swatch row, timeframe chips)
  grouped exactly like the script's `group=` strings.
* **Outputs**: `plot`, `plotshape`, `plotchar`, `bgcolor`, `hline`, `line.new`,
  `box.new`, `label.new`, `table.new` are drawn at real price/time coordinates,
  so they stay pinned while panning, zooming or switching timeframe. Scripts
  with `overlay = false` get their own auto-scaled pane under the candles.
* **Errors** never crash the app: the panel shows the line, column, message and
  a hint (for example `request.* is not supported`), and the chart simply keeps
  drawing everything else.
* **Honest scope**: v5 and v6 syntax for the documented subset. `strategy.*`,
  `request.security()`, `import`/library code, maps and matrices are reported as
  unsupported rather than silently ignored. The full supported/unsupported list
  is in the panel under *Compatibility*.
* **Sandboxed**: the interpreter can only see the bars it is handed. It has no
  file, network, reflection or system access, loops are capped at 100,000
  iterations and every run at 3,000,000 operations.

## Bundled ICT Order Block study

The exact **ICT Order Block v1.0.0** Pine Script v6 study ships in
`app/src/main/assets/pine/ict_order_block.pine` and is attached to the chart
automatically the first time a chart is opened — every timeframe, until you
remove it once (then it stays gone). Open `INDICATORS → ON CHART → SETTINGS` to
edit its 25 inputs (calculation, filters, appearance, dashboard), `EDIT CODE` to
change the source, or the switch to hide it without deleting it.

It exercises the interpreter end to end: user-defined `type OrderBlock` with 16
fields, `array<OrderBlock>`, `switch`, descending `for` loops with `break`/`continue`,
`ta.pivothigh/pivotlow/atr`, history on variables (`s_bosUp[i]`, `bullishDisplacement[1]`),
`box.new/delete/set_bgcolor/set_border_color/set_border_style/set_extend/set_right`,
`label.new/delete/set_text/set_textcolor`, a `table.new` dashboard and six
`alertcondition` calls.

## Journal image lightbox

The Close / Open-link controls moved out of the window corners into proper rows
inside `WindowInsets.safeDrawing`, with 44dp touch targets. On phones with a
notch, status bar or gesture bar the buttons used to be pushed outside the
visible area (only a sliver was reachable); the picture now sits in its own
weighted region between a top bar and a bottom bar and can never cover the
controls.

## Chart toolbar, candle colours and drawings

The candle chart is rebuilt around four icons in its header, and every decorative
label is gone (no `LIVE`, `NATIVE`, `AUTO SCALE · N BARS`, `PRICE ↕` / `TIME ↔`,
no connection line while the feed is healthy):

| icon | what it does |
| --- | --- |
| sliders | opens the indicator panel, with the attached count as a badge |
| palette | picks a bull/bear colour pair (`CANDLE_THEMES`), stored in settings |
| pencil | opens the drawing strip: trend line, horizontal, vertical, box, eraser, clear |
| frame | full-screen chart — maximum plotting area, landscape included |

* **Nothing escapes the plot** anymore: the canvas is `clipToBounds()` and the
  candles, indicator overlays, script backgrounds, drawings and labels are drawn
  inside an explicit `clipRect` of the plot area; price labels are right-aligned
  when they would overflow the axis strip.
* **The chart follows the finger.** A one-finger drag moves the candles in the
  same direction the finger moves (the sign of the vertical pan was inverted), the
  price axis stretches when dragged down, and the time axis zooms when dragged
  sideways.
* **9 empty bars of headroom** are reserved at the right edge, so the live candle
  is never glued to the price axis. The gap melts away when you scroll back.
* **Rotation no longer restarts the app**: `MainActivity` declares
  `configChanges="orientation|screenSize|..."`, so landscape simply gives the
  chart more width instead of rebuilding the activity and its chart state.

Drawings are stored per symbol + timeframe (`{"XAUUSD|15":[…]}` in DataStore) and
anchored in data space (bar time + price), so they stay glued to the chart while
you pan, zoom or receive new candles.

## Symbol check before building

`tools/check-symbols.py` runs in about a second with no Android SDK and catches the
class of mistake that a plain `kotlinc` pass cannot see because the missing
dependencies drown it in noise:

* an `Icons.Filled.X` whose import is missing,
* a `Dossier.fonts.X` / `palette.X` that does not exist,
* an `R.font.X` / `R.drawable.X` / `R.mipmap.X` with no such file in `res/`,
* a Compose modifier or constructor used without its import.

```bash
python3 tools/check-symbols.py        # exit code 1 lists file:line for each problem
```

## Socket fallbacks (TradingView-API protocol)

The market feed talks to TradingView's own sockets, and every socket now has a
list of endpoint variants instead of one hard-coded URL. The shapes come from the
community Node client
[Mathieu2301/TradingView-API](https://github.com/Mathieu2301/TradingView-API)
(MIT) — `src/client/client.ts`, `src/chart/chart-session.ts`,
`src/quote/quote-session.ts` — which is the reference for the `?from=chart&type=chart`
query, the `www.tradingview.com` origin and the `data` / `prodata` / `widgetdata`
server split. The library is Node-only and cannot run on Android; what it
contributes here is the endpoint knowledge, applied to the app's own native
client (`data/local/TradingViewEndpoints.kt`).

| data | order tried |
| --- | --- |
| candles | `data` → `widgetdata` → `prodata` → legacy bare `data` URL |
| quotes | widget `widgetdata` (anonymous api_key) → `data` → `prodata` |
| REST snapshot | `scanner.tradingview.com/global/scan` → one call per market segment (`forex`, `crypto`, `america`) → per-symbol `scanner.tradingview.com/symbol` |

Rotation rules:

* a socket that closes, fails its handshake or connects but never delivers a bar /
  tick moves the index to the next endpoint, with the existing backoff;
* the endpoint that did work is remembered, so switching symbol or timeframe starts
  there instead of re-discovering a blocked host;
* the failure status names the endpoint being tried (`… · retrying over widgetdata`).

The live status line only appears while something is wrong, so a healthy feed stays
silent — the fallbacks are invisible when they are not needed.
