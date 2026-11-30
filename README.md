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
| Browser dashboard | The hosted website | Served by the phone itself — Ktor + CIO on the local network, paired per device |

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
  bot-message tests, alarm test, AI provider key management, and a **Remote
  access** pane that starts/stops the local server, shows the address and a
  pairing QR, sets the port and lists or revokes paired devices.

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

### Files from an older version (`Unresolved reference 'chartHistory'`)

Extracting a new archive over an old folder never deletes anything, so code from a
feature that has since been removed stays behind and is still compiled. That is
how a healthy tree suddenly failed on `ui/terminal/OpenChartsBridge.kt`.

`./gradlew purgeRetiredSources` runs as part of `preBuild` and fixes it: every path
listed in [`tools/retired-sources.txt`](tools/retired-sources.txt) is **moved** to
`build/stale-sources/<timestamp>/` (never deleted) and the build continues. The
list is kept up to date with everything the project has removed, and
`tools/check-symbols.py` fails if one of those paths is ever shipped again.

Run it on its own at any time:

```bash
./gradlew purgeRetiredSources
```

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

## Chart look (two surfaces)

The chart is the app's own Compose canvas (`ui/markets/PriceChart.kt`) and it is
painted from one palette object, `OpenChartSkin` in `ui/markets/ChartStyle.kt`.
`PRICE CHART → palette` switches surface (and the candle pair that goes with it):

| surface | plot | grid | candles | for |
| --- | --- | --- | --- | --- |
| **Steel** (default) | `#B9BCBF` grey | dotted black at 28% | `#0AB312` / `#0F0F0F` | the crisp TradingView look: green against ink, maximum contrast |
| Night | `#0B0E14` | dotted `#151923` | `#0ECB81` / `#F6465D` | dark app, terminal skin |

What the canvas draws, in both surfaces:

* **Horizontal dotted grid** only (no vertical lines — the vertical belongs to the
  crosshair), a sliver of air above the candles and a volume lane under them.
* **Legend, top-left** — symbol, timeframe, `O H L C` (muted labels, values in the
  candle colour, `C` bold), change %, volume, and a bar-close countdown on the
  right (`−04:32`) for every shared intraday timeframe; `1D` has none because a
  daily timestamp does not identify the exchange session close.
* **Tap the plot** — full-bleed dashed crosshair: the lines run edge to edge like
  the reference, in black on Steel and slate on Night, with a price chip on the
  price scale and a time chip on the time scale. The legend follows that bar.
  Tap again to dismiss; a drag pans; a double tap resets the scale.
* **Last price** — a dotted line in the candle colour plus a rounded chip on the
  scale (the scale label under it is suppressed so it is not printed twice).
* **Alert line** — `Draw alert line` arms the plot: a tap or drag reports the price
  under the finger and the line is drawn at that price with the chart's own
  transform (`priceBand`), so the chip, the line and the field in the panel are
  always the same number.
* **Time scale** — tick text is centred per bar and skipped where it would collide
  with the edge.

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
* **Split view**: every Android pane owns its own indicator view model, collapsible
  quick list, hidden eyes and overlays; the indicator panel edits the focused
  pane's chart rather than one list shared by the whole grid.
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
* **Landscape *is* full screen.** Turning the phone sideways opens the chart
  edge to edge — no sheet margins, no insets cutting into the plot, and the
  status/navigation bars are hidden (a swipe from the edge brings them back
  temporarily). Only the toolbar keeps the display-cutout padding, so a notch
  can never cover the close button. Rotating back to portrait restores the
  normal screen and the bars.

Drawings are stored per symbol + timeframe (`{"XAUUSD|15":[…]}` in DataStore) and
anchored in data space (bar time + price), so they stay glued to the chart while
you pan, zoom or receive new candles. The drawing tool **stays armed**: draw as
many shapes as you like, one after another — each new stroke is added to the
existing list instead of replacing it. The strip's cursor (✕) and the pencil
icon in the header switch back to panning. A Fibonacci retracement starts at
**100% on the first anchor** and ends at **0% on the second**, with the standard
78.6 / 61.8 / 50 / 38.2 / 23.6 levels in between, on both the phone and the
dashboard.

## Remote Access — the phone as a local web server

The app can host its own dashboard: a Ktor server (CIO engine) binds a port on the
phone's local address and serves a plain HTML/CSS/JS client to any browser on the
same Wi‑Fi or hotspot — `http://yildirim.local:8080`, with the current IP such as
`http://192.168.1.10:8080` always kept as a fallback. There is no VPS, no tunnel,
no Cloudflare Worker and no third party in the path; the phone is the server and
the PC is the client. It is **off by default** and only runs while the foreground
service is alive.

| | |
| --- | --- |
| Engine | Ktor `2.3.12`, `ktor-server-cio` (no Netty, no extra services) |
| Bind | `0.0.0.0`, default port `8080`, configurable `1024…65535`, up to five fallback probes when the port is taken |
| Client | `app/src/main/assets/remote/` — 15 ES modules, one stylesheet, no framework, no Tailwind, no CDN, no build step |
| Live channel | `GET /ws` (WebSocket), 25 s ping, up to 8 concurrent browsers |
| Registry | `remote/RemoteFeatures.kt` — 11 feature groups, 90 operations, served by `GET /api/features` |

### Starting and stopping it

`MainActivity` never touches the server. `PriceAlertApp` owns a
`ServerManager` (`by lazy`), and the only thing that binds a port is
`remote/ServerService.kt` — a foreground service (`foregroundServiceType="dataSync"`,
channel `pa_remote_access`, notification `4431`) with a persistent notification
showing the address and a **Stop** action. `onDestroy` calls
`ServerManager.shutdown()`, which stops the engine on the manager's own scope, so
teardown still runs when the service scope is already cancelled. Because the
existing `BootReceiver` constructs the application class, an enabled server also
comes back after a reboot or a process death: `onCreate` ends with
`server.resumeIfEnabled(this)`.

Start, stop, port, auto-start, QR and the device list live in
**Settings → Remote access** (pane `06`), built with the app's own dossier
components (`ui/remote/RemoteAccessPane.kt` + `RemoteAccessViewModel.kt`).

### Which address it serves on

The listener binds `0.0.0.0`, so it is reachable on *every* interface the phone
has; the job of `remote/LocalNetwork.kt` is to say which of those addresses is
worth showing.

* **A public address is never offered.** On mobile data the phone's own IP is a
  carrier address behind NAT — no browser anywhere can open it, and advertising
  it hides the address that does work. Only local ranges are candidates: `10/8`,
  `172.16/12`, `192.168/16`, `100.64/10`, `169.254/16` and unique-local IPv6
  (`fc00::/7`; `fe80::` is skipped because a plain URL cannot carry its zone id).
* Cellular interfaces (`rmnet*`, `ccmni*`) are dropped by name too, so a
  private-looking carrier address cannot slip through either.
* What is left is ranked by how a computer is likely to be attached: **Wi-Fi**,
  then the phone's own **hotspot** (`ap0`, `swlan0`), then **USB tethering**
  (`rndis0`, `usb0`, `ncm0` — Android hands itself `192.168.42.129` there), then **Ethernet**, then
  anything else, with a self-assigned `169.254.x` last. The first one is the
  address in the direct-IP list; the pane lists all of them, so a laptop on the
  cable can pick the tethering address. Once the local name is ready, that name
  becomes the primary URL in the pane, notification and QR.
* The list is re-read whenever Android attaches or drops a network (a
  `NetworkCallback` registered while the engine is up, including link-property
  changes), so switching on USB tethering *after* starting the server fixes the
  URL by itself. The mDNS A record is rebound when the primary IPv4 changes.
* On the phone itself the dashboard is at `http://127.0.0.1:<port>` — never
  `localhost`, which Chrome resolves to `::1` first while the listener is IPv4.
  That URL is the quickest way to tell "the server is not serving" from "that
  address is not reachable from here".

### Language and RTL

**Settings → Appearance → Language** offers **English** and **فارسی** in both the
phone app and the browser dashboard. The choice is persisted on the phone and
shared through the settings API/WebSocket, so changing it on either surface
updates the other. Persian uses the bundled variable **Vazirmatn** font (SIL OFL),
right-to-left layout, mirrored drawers and logical spacing. Market symbols,
prices, URLs, pairing codes and chart coordinates remain left-to-right technical
islands. The shared catalog is `app/src/main/assets/remote/i18n/fa.json`; user
notes and unknown strings are never sent to a translation service.

### A local name instead of an IP

**Settings → Remote access → Local name** defaults to `yildirim`. Save `x` to use
`http://x.local:8080` (or the actual bound port). The name is persisted, can be
changed from the phone or the browser dashboard, and does not restart HTTP or
remove pairings. `HostnameAdvertiser` uses JmDNS `3.5.12` to publish and probe the
actual `x.local` A record plus an `_http._tcp` service. Android's `NsdManager`
alone is not enough: naming a service instance does not name the host.

* The client must be on the same local network and support mDNS/Bonjour. Guest
  isolation, multicast filtering and some VPNs can prevent discovery. The pane
  says **READY** only after announcement; until then, and on failure, it keeps
  the direct IP. Name conflicts are reported rather than silently pointing at a
  different device. Client DNS caches may take a moment to notice an IP change.
* `yildirim.teke` is **not a public domain and is not registered by this app**.
  To use that exact suffix, create a router/local-DNS record pointing at the
  phone's current IP, or add a hosts entry on each computer. The pane/dashboard
  offers **Copy .teke hosts entry** with the current IP. A hosts entry is a
  snapshot and must be updated after an IP change; `.local` follows the phone.
  For a stable router-DNS record, reserve the phone's DHCP address in the router.
* The browser treats a name and an IP as different origins. Open the new name
  and pair that browser origin once; existing device revocations are untouched.
* `CHANGE_WIFI_MULTICAST_STATE` is a normal (non-runtime-dialog) permission. Its
  multicast lock is held only while the name is advertised and released on stop.
* The name answers with **one** address: the one the pane, the QR code and the
  API advertise. Hotel Wi-Fi, a hotspot, USB tethering and the carrier's own
  interface can all give the phone a private IPv4 at once; publishing them all
  made a browser try a dead address before the reachable one, which is why
  `yildirim.local` felt slower than the plain IP. The A-record fallback
  (`LocalMdnsResponder`) now answers only that address, sets the cache-flush bit
  so a stale address cannot linger beside it, sends its unsolicited announcement
  with no question section (the old packet had `QDCOUNT = 0` *and* a question,
  which caches read as a broken answer), and answers `AAAA` with an authoritative
  empty answer so a dual-stack browser does not wait out an IPv6 timeout before
  using the IPv4 record.

### Security

* **Pairing, not passwords.** The phone mints a one-time 6-digit code (five-minute
  TTL, single use). A browser posts it to `POST /api/auth/pair {code, name}` and
  receives a 256-bit token; five wrong attempts burn the code, and repeated
  failures block the source address for a while. The QR the phone shows encodes
  `http://<ready-local-name-or-ip>:<port>/#pair=<code>`, so a new device lands on the gate with the
  code already filled in.
* **Tokens are stored hashed** (SHA-256) in the `remote_access` DataStore, never
  in Room and never in the response to a list call. The browser keeps its token in
  `localStorage`. Accepted as `Authorization: Bearer …`, `X-Yildirim-Token`, or
  `?token=` (the last one only exists so `<img src>` and the WebSocket can
  authenticate).
* **Local network only.** Before routing, every request must come from a local
  peer (`LocalNetwork.isLocalClient`) and, when an `Origin` header is present, its
  authority must equal the `Host` header. CORS is treated as a nuisance guard, not
  as authentication: every protected route still requires a valid token.
* **Rate limited** per source address, and revoking a device closes its sockets
  immediately. Up to 24 pairings.
* **Local discovery only.** Addresses come from `NetworkInterface` enumeration
  (IPv4 + unique-local IPv6 only, `fe80::` skipped). The QR is drawn with
  `com.google.zxing:core`; JmDNS serves the `.local` A record on the LAN. The
  server remains `exported="false"`; only the normal multicast permission is
  added for Wi-Fi discovery. No cloud, tunnel or public DNS is involved.
* There is deliberately **no TLS**: the token crosses the LAN in clear. That is the
  trade-off for this local-only server — use it on a network you trust.

### One implementation, two interfaces

The routes call the same singletons the screens call — `app.db`, `app.settings`,
`app.indicators`, `app.alertEngine`, `app.priceApi`, `app.eventsApi`,
`app.aiEngine`, `app.aiChat`, `app.journal`, `app.chartFeed`,
`app.tradingViewFeed`, `AlertFactory`, `PineEngine`. There is no second database
and no parallel business logic. Two pieces were lifted out of the UI so both
interfaces share one copy:

* `data/journal/JournalRepository.kt` — trade CRUD, image handling, stats,
  strategies, JSON v2 import/export (was inside `JournalScreen`/its ViewModel);
* `data/ai/AiChatRunner.kt` — provider calls, tool rounds, `draft_alert`
  proposals, thread persistence (was inside `AiScreen`/its ViewModel).

A trade saved from a browser appears in the phone's Journal immediately, and the
reverse: `remote/RemoteSync.kt` collects the app's own flows and broadcasts
coalesced events (`quotes.update`, `chart.update`, `alerts.changed`,
`triggered.changed`, `journal.changed`, `strategies.changed`, `skills.changed`,
`messages.changed`, `indicators.changed`, `settings.changed`, `devices.changed`,
`server.status`) over `/ws`. Quote bursts are coalesced at 700 ms, chart candles at
300 ms, everything else at 250 ms — the dashboard never polls.

### What the browser can actually do

Every page is full control, not a read-only mirror:

* **Markets** — switch the shared chart to any of the 47 tracked instruments,
  change timeframe, refresh quotes, pick chart skin and candle colours, hide or
  unhide instruments, add/move/delete trend, horizontal, vertical and rectangle
  drawings (the same DataStore entries the phone's chart reads), and watch candles
  arrive live on a canvas chart that mirrors `OpenChartSkin`'s layout.
* **Alerts** — arm, edit, arm/disarm, delete one or all; check every target now;
  ring the phone's alarm; read the engine state and the crossing history, including
  the chart image a crossing produced.
* **Journal** — add, edit, duplicate and delete trades with every field the phone
  stores (multiple strategies, USD PnL, timeframe, risk, entry/exit reasons,
  emotion, mistake, tags, up to three captioned images, image upload), manage
  strategies, read the performance stats and equity curve, export and import the
  JSON v2 backup.
* **News** — walk the economic calendar ±8 weeks, filter by the same importance
  buckets the News screen uses and by country.
* **AI Console** — pick a skill (six built-ins plus custom skills stored in Room),
  watch the answer stream token by token over the WebSocket with its tool calls and
  rounds, save or dismiss `draft_alert` proposals (the model still cannot create an
  alert by itself), and manage provider keys — masked on the way out, blank to keep,
  the literal word `clear` to remove.
* **Indicators** — read/edit the Pine Script library, rename and delete scripts,
  attach one to the open chart, toggle visibility and overlay, edit inputs, replace
  the attachment's code snapshot, and run a script over the loaded candles to see
  its plots, lines, boxes, labels, table cells and warnings — or the interpreter's
  own error with line, column and hint.
* **Settings** — theme, chart skin, watchlist, Telegram/Bale credentials with real
  delivery tests, and the active AI provider.
* **Remote Access** — server state, uptime, addresses, QR pairing, paired devices
  and live sessions, and stopping the server.

A ninth page, **Every endpoint**, prints the registry itself: capability, operation,
method, path and note for all 90 operations, generated on the phone. A feature
group with no dedicated page renders that table instead of a stub, so the dashboard
can never advertise an endpoint that does not exist.

### Files

| Path | Role |
| --- | --- |
| `remote/LocalServer.kt` | builds the engine: WebSockets, StatusPages, the guard, the routes, the asset handler |
| `remote/ServerManager.kt` | lifecycle, port probing, status flow, notification text, QR/pairing URL |
| `remote/ServerService.kt` | the foreground service that owns the running engine |
| `remote/ServerRoutes.kt` | status/info/features/settings/devices/auth/QR + `ApplicationCall.json/fail/ok/require`, limits, JSON helpers |
| `remote/FeatureRoutes.kt` | the 69 feature endpoints (markets 13, alerts 12, journal 15, news 2, ai 11, indicators 11, settings 5) |
| `remote/AuthManager.kt` | pairing codes, tokens, device list, per-address rate limiting |
| `remote/WebSocketManager.kt` | sessions, topics, broadcast/sendTo/closeAll, the incoming-frame vocabulary |
| `remote/RemoteSync.kt` | flow collectors → coalesced WebSocket events |
| `remote/RemoteFeatures.kt` | the registry `GET /api/features` serves and the nav is built from |
| `remote/RemoteJson.kt` | the single encoder for every entity that crosses the wire |
| `remote/RemoteStore.kt` | DataStore: port, local name, auto-start, paired devices, pairing TTL |
| `remote/LocalNetwork.kt`, `remote/QrCode.kt` | interface enumeration; ZXing QR bitmap/PNG |
| `remote/RemoteHostname.kt`, `remote/HostnameAdvertiser.kt` | name validation; the actual `.local` A record and HTTP service advertisement |
| `ui/remote/RemoteAccessPane.kt`, `ui/remote/RemoteAccessViewModel.kt` | the Settings pane |
| `assets/remote/` | `index.html`, `styles/dossier.css`, `js/*.js`, `js/views/*.js` |

### Checking it without an Android SDK

```bash
python3 tools/check-symbols.py            # icons, fonts, palette, R.*, retired sources
python3 tools/check-remote-endpoints.py   # every declared operation has a route
python3 tools/check-dashboard.py          # dashboard imports, icons, asset references
```

`check-remote-endpoints.py` fails the build check when `RemoteFeatures.kt` declares
an operation no route serves (a button that would 404) and reports the reverse case
(a route the browser cannot discover). `check-dashboard.py` fails when a module
imports a name another module does not export, when an icon name is missing from
the icon map, when `index.html` points at an asset that is not there, or when a
module does not balance its braces / returns outside a function — the shapes that
make a browser refuse the whole page with **Illegal return statement**.

```bash
node tools/tests/check-modules.mjs        # parses every dashboard file as an ES module
node tools/preview-dashboard.mjs          # the dashboard in a desktop browser, sample data
python3 tools/tests/run-guards.py         # every check-*.py, and did any of them regress?
```

`run-guards.py` exists because the individual `check-*.py` scripts were not run by
anything. Ten of them fail on `main` and long have; the habit that grew around that
was to read a red result, call it "pre-existing", and merge. That is how
`color = menuMuted` — a name declared nowhere, which no Kotlin compiler accepts —
reached the default branch in #134 and broke `:app:compileDebugKotlin` downstream.

So it does not ask "did everything pass", which never happened. It asks **did this
change make a passing guard start failing**, against `tools/tests/guards-baseline.txt`:

```bash
python3 tools/tests/run-guards.py            # compare with the baseline, exit 1 on a regression
python3 tools/tests/run-guards.py --all      # every result, pass or fail
python3 tools/tests/run-guards.py --update   # re-record after fixing one of the ten
```

A guard failing that is not in the baseline fails the run; a baseline entry that now
passes also fails it, so the list can only shrink. `.github/workflows/guards.yml`
runs this on every push and pull request, next to `:app:compileDebugKotlin` — the
compiler being the only real judge, and the guards being what keeps a mistake from
reaching it.

`check-modules.mjs` is the exact check the browser performs: `node --check file.js`
is *not* enough, because Node reads a bare `.js` file as CommonJS, where a top-level
`return` is legal. `preview-dashboard.mjs` serves `assets/remote/` plus the handful
of endpoints the Markets page calls, which is how a chart that will not mount can be
seen — and fixed — without an Android build or a phone.

```bash
node tools/tests/tv-screen-browser.cjs      # the living-room television, in a real Chromium
python3 tools/zoom-aware-viewport-units.py --check   # every vh/vw/dvh is divided by the UI scale
```

A television is the one screen the dashboard has that is *bigger* than a phone
and *older* than one: its browser is often Chromium 92, where
`matchMedia(...).addEventListener` throws and one throw at module top level is
an empty page. `tv-screen-browser.cjs` (same `playwright-core` +
`@sparticuz/chromium` install as the Bento test, `TV_PREVIEW_URL` to reuse a
running development preview) emulates that engine and boots both documents,
then checks the automatic television scale (`data-ui-scale="175"`, one-screen-tall
panels, a chart backing store that carries the factor), the manual Display scale
setting, the pre-Chromium-128 rect space, and that a module graph that cannot
load shows the boot watchdog's card instead of a blank root. The scale itself is
`js/ui-scale.js`; `docs/responsive-layout.md` explains the mechanism.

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

Two more checks cover the Remote Access module and cost about a second each:
`tools/check-remote-endpoints.py` (registry ↔ routes, see that section) and
`tools/check-dashboard.py` (the web client's module graph, icon names and asset
references — the dashboard has no bundler, so a typo would otherwise only show up
as a blank page in a browser).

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

### Remote chart history and alert-line workflow

The browser's history selector requests 300, 1,000, 2,000 or 5,000 candles from
the **shared** phone chart feed. `POST /api/markets/chart/open` accepts optional
`bars` (clamped to 300–5,000); the snapshot reports `requestedBars` separately
from the actual candle count. Omit it to keep the current request size. History
is not unlimited: TradingView may supply fewer bars for a market or session.
Pan/zoom the canvas to inspect older received candles.

Choose **Draw alert line**, drag a horizontal price level and release. Review
the target, delivery channel and note, then explicitly **Save alert**. This uses
the existing `/api/alerts` validation, database and phone monitoring service;
normal chart dragging never creates an alert. Armed levels for the current
symbol are drawn on the chart.

The remote AI console uses a top skills strip and safe local Markdown rendering
(headings, emphasis, lists, code blocks, pipe tables and quote/note blocks).
Raw HTML is displayed as text, and unsafe link schemes are not made clickable.
News failures remain failures when filters change; a genuinely empty successful
response is labelled separately. Live upstream calendar availability still
requires the phone's internet connection and is not verified by DOM smoke tests.
