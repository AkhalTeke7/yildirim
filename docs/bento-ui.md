# Bento — the second UI

Bento is a **second, coexisting UI** for Yildirim — both on the phone's own
Compose screens and on the remote dashboard it serves. It is not a reskin of the
classic UI and it does not replace `index.html` or `AppScaffold`.

| Style | Native app | Remote document | Stylesheet | View tree |
| --- | --- | --- | --- | --- |
| Classic | `AppScaffold.kt` + classic `Dossier` components | `/` (`index.html`) | `styles/dossier.css` | `js/views/` |
| Bento | `BentoAppScaffold.kt` + `BentoKit.kt` | `/bento.html` | `styles/bento.css` | `js/bento/views/` |

Both styles have their own themes. Classic keeps the phone-wide night / day /
dawn / navy / custom setting. Bento maps the *same* five `ThemeMode` values to
its own violet / lime / teal / plum / navy tile palettes in `BentoPalette.kt`;
the remote Bento document additionally keeps a browser-local five-palette axis
in `js/bento/theme.js`. Changing a Bento theme never recolours Classic, and
vice versa.

## Choosing a style

There are two switches, because there are two surfaces:

**On the phone itself** — `SettingsStore.kt` persists `uiStyle`
(`CLASSIC` / `BENTO`) alongside `themeMode`, with Bento as the phone's default.
`PUT /api/settings` accepts it, `RemoteJson.settings` broadcasts it, and
`MainActivity` passes it to `PriceAlertTheme`. The switch is in three obvious
places: the Bento Settings index and Appearance page, the Desktop-mode page,
and the left drawer (which also carries the five theme swatches). Classic
`SettingsScreen → Appearance` still has its two style cards. Choosing Bento
mounts `BentoAppScaffold` for **all ten native destinations** and the full
15-route mobile document. Classic remains one tap away and is never removed.

**In a remote browser** — `js/ui-style.js` owns a separate
`yildirim.ui.style` value, so one browser can differ from the handset. Classic
**Settings → Appearance** and the Bento drawer both switch it. On a window
≤ 720px, visiting classic `/` follows a saved Bento choice; desktop keeps
Classic until Bento has a desktop shape; a direct `/bento.html` is always
honoured. Route names `remote` ↔ `server` are translated on switching.
Settings → Remote Access still has an **Open Bento UI** button that opens
`/bento.html` on the loopback address.

## Mobile-only scope, for now

`styles/bento.css` is phone-first: the document is the handset, with a 480px
maximum plate, floating bottom navigation, sheets and dense two-column tile
grids. On a wide window it is presented as a phone-sized plate rather than
claiming a desktop layout. No Bento desktop or tablet navigation was invented.

The native side is phone-sized too, and is now built from the same document
rather than from a recoloured Classic screen. `ui/bento/` owns the 9-lobe polar
flower, literal `bento.css` palettes, 28dp tiles, 19/22px padding, 12px grid
gaps, pill segments/chips/buttons, 62×34 toggles, 34px-radius bottom sheets,
the left drawer and the fixed pill bottom nav. `BentoAppScaffold` mounts native
tile pages for all 15 web routes and their nested chart, indicator, analysis,
settings, inbox, feedback, server and capabilities surfaces. The old
`Dossier.bentoMode` bridge now gives the shared capability components Bento ink
inside each route's own **capability tile**; it is no longer a separate Classic
page. Native business logic, ViewModels, gates, charts and data are reused, not
replaced.

## Kit source

The visual source is `bento_ui_kit_all_screens.zip` at the repository root on
`main`: 25 screens at 1170×2532, one 2156×4865 overview and `philosophy.md`.
The screenshots — near-black page, violet / lime / teal / plum / navy / rose
tiles, scalloped flower marks, clipped organic blobs, oversized headings, mono
micro-labels, real charts, donuts, radial clocks and calendars — are the
practical reference. `philosophy.md` describes a pale sage "Quiet Instrument"
concept that the supplied screens do not follow; where the two disagree, the
screens win.

The archive is a design source, not a runtime dependency, so it is not
duplicated inside the web asset tree. The implementation is self-contained.

### Screen → module map

| Kit screen | Bento module / route |
| --- | --- |
| 01 N1 markets | `views/markets.js` `#/markets` |
| 02 N2 markets fullscreen | `views/markets.js` `#/markets/fullscreen` |
| 03 J1 analyze overview | `views/analysis.js` `#/analysis` |
| 04 J2 analyze outcomes | `views/analysis.js` `#/analysis/outcomes` |
| 05 J3 analyze calendar | `views/analysis.js` `#/analysis/calendar` |
| 06 J4 analyze strategies | `views/analysis.js` `#/analysis/breakdown` |
| 07 J5 analyze patterns | `views/analysis.js` `#/analysis/patterns` |
| 08 I1 indicators | `views/indicators.js` `#/indicators` |
| 09 I2 indicator settings | `views/indicators.js` `#/indicators/settings` |
| 10 C1 chart surface | `views/chart-style.js` `#/chart-style` |
| 11 C2 chart candles | `views/chart-style.js` `#/chart-style/candles` |
| 12 A1 alerts empty | `views/alerts.js` empty state |
| 13 A2 alerts list | `views/alerts.js` armed state |
| 14 A3 alerts new | `views/alerts.js` new-alert sheet |
| 15 P4 checklist | `views/checklist.js` |
| 16 P5 sessions | `views/sessions.js` |
| 17 P6 events | `views/news.js` |
| 18 P7 journal | `views/journal.js` |
| 19 P8 trade | `views/journal.js` `#/journal/trade` |
| 20 P3 console | `views/ai.js` |
| 21 S1 settings appearance | `views/settings.js` `#/settings/appearance` |
| 22 S2 settings overview | `views/settings.js` |
| 23 S3 settings AI | `views/settings.js` `#/settings/ai` |
| 24 P2 inbox | `views/inbox.js` |
| 25 P1 feedback | `views/feedback.js` |

Sections the kit did **not** supply were composed in the same graphic language
rather than recoloured: the new-dossier form, alert engine, Telegram / Bale
bots, custom skills, connection pane, `#/server` desktop-mode page and
`#/capabilities` endpoint registry. They reuse `js/bento/kit.js` tiles, flowers,
blob art, figures, control pills and sheets.

## Architecture

- `bento.html` — independent shell: `#bento-root`, Bento CSS, favicons, one module.
- `js/bento/app.js` — status / features boot, pairing gate, socket, hash router,
  drawer, bottom nav, lazy import of all 15 views.
- `js/bento/kit.js` — DOM, tile, figure, control, sheet and nav primitives.
- `js/bento/icons.js` — line glyphs and the scalloped flower.
- `js/bento/data.js` — the same phone API as Classic, with designed fixtures
  filling fields a phone or preview omits.
- `js/bento/theme.js` — five palettes, contrast-derived custom tokens, meta sync.
- `js/bento/views/*.js` — 15 route modules.

Transport primitives (`js/api.js`, `bus.js`, `socket.js`, `router.js`,
`i18n.js`) are shared because both UIs talk to the same phone; no remote view or
stylesheet is shared.

## One backend, two front ends

**No separate backend was written for Bento.** Classic and Bento — both the
native phone tree and the remote browser document — use the same
`PriceAlertApp` service locator, Room database, DataStore settings, alert/AI/
journal engines, `FeatureRoutes.kt` Ktor routes and `/api/*` endpoints. The
remote Bento document imports the same `js/api.js` as Classic; the native Bento
document uses the same `AndroidViewModel` classes and `PriceAlertApp` container.
`ServerRoutes.kt` deliberately documents this as "no second data layer".

The first exact-mobile pass nevertheless felt static because of **front-end
state and measurement**, not a missing backend:

- `BentoNativeScreen` created its ViewModels inside every NavHost destination,
  so each route got a fresh screen-state instance. They are now hoisted into one
  `rememberBentoViewModels()` above the NavHost and shared with the in-page
  capability workspaces (`SettingsScreen`, `MarketsScreen`, `JournalScreen`,
  `JournalAnalysisScreen`, `RemoteAccessPane`, etc.);
- `BentoWorkspaceSheet` measured shared `LazyColumn` screens with an unbounded
  height. It now gives them a finite, weighted box;
- the native pane-layout sheet now writes `MarketsViewModel.setPaneLayout()` and
  reflects `paneLayout`, instead of only changing a tile highlight;
- the Analysis Live / Backtest / All chips now filter `JournalViewModel.trades`
  by `TradeEntity.journal` before computing `analyzeJournal()`, instead of
  repainting the same unfiltered statistics;
- Markets' decorative Day range / Volume tiles were removed altogether after
  the follow-up report (see the chart parity section below);
- Feedback's screenshot tiles now open the real image picker / clipboard and
  send an encoded `FeedbackRelay` image, instead of setting a boolean that was
  never sent.

`tools/tests/check-bento-backend.py` guards the single application graph, the
shared `api.js`, the hoisted ViewModels, the bounded workspace sheet and these
real state writes. A jsdom smoke check also renders all 15 remote Bento views
from the shared `api.js`; this is evidence of one transport, not a change to the
web files. The compact tiles are no longer summaries with a Classic escape
hatch: every route carries its complete shared surface in a Bento capability
tile, audited one by one below. **The web remains untouched** in accordance with
the standing instruction; contract mismatches in the remote Bento views are
deferred until later instructions.

## Bento Markets chart: Classic parity, one by one

The follow-up report was specific: "the chart section is not good at all; the
boxed tile section is extra; the first hero is too big; it has none of the
Classic features — no tools, the alert line does not work, no full mode, no
journal document. Check one by one."

**Visual fixes**

- The 218dp `hero = true` instrument card (which clipped `Gold / USD` at the
  right edge) is now a `heightIn(max = 96.dp)` header with a 42dp flower, a
  single ellipsised instrument line and the live quote.
- Everything inside the first screenshot's red box is gone: the duplicate
  watchlist chips, the Day range / Volume tiles, `Refresh quotes`, `Chart
  style`, `Advanced chart tools`, the long `Steel surface · 0 bars ·
  TradingView socket unavailable…` paragraph and the fake full-screen tool rail.
- The bottom pill nav is the shell's global 15-route navigation, so it stays;
  the immersive full-screen dialog covers it while full mode is open.

**Functional fixes — one chart, not a lookalike**

`BentoMarketsScreen` now mounts `BentoChartWorkspace(viewModel)`, which calls
Classic's own `MarketCard` against the same hoisted `MarketsViewModel`. While
Bento is active `Dossier.colors` and `DossierCard` resolve to the Bento palette
and tile, so this is the shared chart in Bento chrome, not a second chart. A
`ChartCommand` `SharedFlow` on the view model lets Bento's compact quick-action
row drive that card's own states without hoisting twenty local variables.

| Classic chart feature | Bento implementation |
| --- | --- |
| Real candles, crosshair, pinch/drag, price scale | `PriceChart` inside `MarketCard` (no `BentoCandleChart` / `sampleBentoCandles`) |
| Drawing tools: pinned tools, trend, rectangle, horizontal/vertical levels, long/short, text, eraser, undo, redo, clear | `ChartToolRail` + `Tools` chip → `ChartCommand.OPEN_TOOLS` |
| Alert line: arm it, tap/drag the plot to place the price, type a price, create the alert | `alertLine` / `onPlaceAlert` / `AlertSheet` + `Alert line` chip → `ChartCommand.ARM_ALERT_LINE`; creation goes through `MarketsViewModel.createChartAlert` |
| Full mode | `FullscreenChartDialog` (immersive window, its own rail and alert line) + `Full` chip → `ChartCommand.OPEN_FULLSCREEN`; `markets/fullscreen` shows the chart without chrome |
| Journal document | `SendToJournalSheet` → `JournalCaptureService.send` with the chart snapshot, drawings and live/backtest journal + `Journal` chip → `ChartCommand.OPEN_JOURNAL` |
| Chart appearance | `ChartLookDialog` (skins, candle colours, background) + `Style` chip |
| Historical replay | `ReplayStartDialog` / `ReplayOverlay` + `Replay` chip |
| Split panes | `SplitChartGrid` and `viewModel.setPaneLayout()` in the card's layout dropdown |
| Timeframes, bars, indicators | `ChartTimeframeRow`, `ChartBarsSelect`, `ChartIndicatorsChip`; the indicators panel opens on Bento's own `indicators` route because a full-window `IndicatorsPanel` cannot be measured inside Bento's scrolling page |
| Instrument selection | `ChartMarketSelect` and the Bento watchlist sheet both call `viewModel.selectChart()` on the shared feed |

`tools/tests/check-bento-chart-parity.py` audits all eleven rows and assert that
the removed decorative elements stay removed; `check-bento-backend.py` pins the
shared graph, hoisted ViewModels and the `ChartCommand` bridge. The web files
remain untouched.

## Bento capability parity: all 15 sections, one by one

The next report showed a dark "Full analysis pages" pill and rejected the idea of
leaving a half-built Bento section under every route with a link back to the
Classic style: why should this style not be complete, and why not check each part
one by one? Those pills are gone. `BentoCapabilityWorkspace` is now a Bento tile
at the bottom of every route. It mounts the complete shared surface in the Bento
palette against `BentoWorkspaceScope`'s hoisted ViewModels, and `Expand` reopens
the same surface in a Bento `BentoWorkspaceSheet`. While Bento is active,
`Dossier.colors`, `Dossier.corner()` and Material shapes already resolve to
Bento, so these are shared capabilities inside Bento chrome, not a style switch.

| Bento route | Complete surface inside the Bento tile | Native controls checked one by one |
| --- | --- | --- |
| Markets | `BentoChartWorkspace` → `MarketCard`, plus `BentoMarketDesk`'s watchlist and `SessionsSection` | Watchlist chip, instrument picker, `ChartCommand` tools/alert line/full mode/journal/style/replay, split panes, timeframes, indicators |
| Alerts | `AlertScreen(viewModels.alerts)` | Armed list, enable/delete, check targets, test alarm, new-alert sheet, channels, notification permission, trigger history |
| Journal | `JournalScreen(viewModels.journal)` | New dossier, native search/folder/strategy sheets, strategy and folder management, row edit/duplicate/delete, import/export in the shared surface |
| Analysis | `JournalAnalysisScreen(viewModels.journal)` | Live / Backtest / All, `JournalFilters` search/pair/outcome/strategy, month navigation, all five analysis tabs, trade detail |
| Chart style | `MarketsScreen(viewModels.markets)` + Bento surface/candle presets | Skins, background swatches, candle presets, persisted previous-close/body/border/wick switches, full chart look dialog |
| Indicators | `IndicatorsPanel(viewModels.indicators, chart symbol, interval)` | Library, attach/detach, visibility, per-study settings, native Pine code editor and save-to-library |
| Checklist | `ChecklistSection(viewModels.checklist)` | Ticks, reset, pair/setup/timeframe, native add/rename/remove/restore editor |
| Sessions | `SessionsSection(showHeader = false)` | Clock, overlap, 24-hour bars, every session row and the Bento clock tile |
| News | `NewsScreen(viewModels.news)` | Week navigation, impact/country filters, day detail sheet, refresh and cached calendar |
| AI | `AiScreen(viewModels.ai)` | Skills, thread, prompt, streaming answer, proposed alerts, new chat, settings shortcut |
| Settings | `SettingsScreen(viewModels.settings)` | First-paint UI-style switch, themes, Telegram/Bale bots, provider save/test/activate/remove, custom skills, hidden instruments |
| Inbox | `InboxScreen()` | Unread/total, clear all, article sheet, mark-as-read, notification permission and receipt tracking |
| Feedback | `FeedbackScreen()` | Bug/feature choice, 4000-character message, image picker, clipboard paste, encoded screenshot, send |
| Server | `RemoteAccessPane(viewModels.remote)` | Start/stop, port, hostname, pairing code/QR, paired browsers, revoke, UI-style cards |
| Capabilities | `BentoEndpointRegistry()` from `RemoteFeatures.all()` | Search every GET/POST/PUT endpoint, method, title, path and feature group |

`tools/tests/check-bento-full-parity.py` audits all 15 rows, the exact shared
composable behind each tile, the hoisted scope and the absence of any `Full …`,
`Advanced …` or `onOpenAdvanced` redirect. `check-bento-chart-parity.py` still
audits the 11 chart features. Classic remains available through the phone's
UI-style switch, but no Bento feature depends on switching to it. The web files
remain untouched.

## Exact mobile rebuild

The rebuild is **native mobile only**: `W/bento.html`, `W/styles/bento.css`,
`W/js/bento/*` and the kit screenshots are the source of truth, and the web
assets remain untouched while the native tree is transcribed into Compose. The
first native pass only changed colours and corner radii around shared Classic
screens, which is why the phone looked awful next to the web. The rebuild
transcribes the web composition into Compose:

- `ui/bento/BentoPalette.kt`'s five palettes are literal `bento.css` tokens
  (night page `#0b0a10`, lime `#c9ff36`, violet `#5b34ee`, etc.).
- `ui/bento/BentoGlyphs.kt` parses all 74 exact `js/bento/icons.js` paths.
- `ui/bento/BentoDesign.kt` draws the nine-lobe polar-wave flower, tile voices,
  organic blobs, brand header, 15-route left drawer, pill nav and bottom sheets.
- `ui/bento/BentoFigures.kt` draws sparklines, donuts, candles, the 24-hour
  session clock, the PnL calendar and win/loss streaks natively.
- `BentoTradeScreens.kt`, `BentoToolScreens.kt` and `BentoSystemScreens.kt`
  rebuild Markets, Alerts, Journal, Analyze, News, Sessions, Checklist, AI,
  Indicators, Chart style, Settings, Inbox, Feedback, Desktop mode and Every
  endpoint with the existing phone ViewModels and data.
- `BentoNativeScreen.kt` routes the tree and provides `BentoWorkspaceScope`;
  `BentoAppScaffold.kt` owns the shell, AdminNav deep links, bottom nav,
  drawer and grain. `BentoWorkspaces.kt` owns the per-route capability tiles.

The earlier "there is no button" complaint came from the first native pass:
`AppScaffold` early-returns into `BentoAppScaffold` when `uiStyle == BENTO`, so
the Classic `SettingsScreen` holding the only native switch was never mounted.
The exact Bento document now puts the switch on its first-paint Settings index,
Appearance and Desktop-mode pages and in the drawer. A jsdom smoke check also
renders both web Settings documents and finds their Classic/Bento chips on first
paint; `check-native-bento.py` guards all of these placements. The backend was
not forked and no web file was changed by the functional-parity pass.

### Native Compose

- `ui/theme/BentoPalette.kt` — `UiStyle`, the exact five Bento palettes, custom
  derivation and the `bentoDossierColors()` bridge for shared capability panels.
- `ui/theme/Theme.kt` — `LocalBentoMode` / `LocalBentoColors`; `Dossier.colors`
  returns the bridge in Bento mode. It also supplies `Dossier.corner()`,
  `Dossier.corners()`, Bento Material `Shapes`, and the Bento font faces.
- `ui/components/BentoKit.kt` — the legacy bridge's flower, tile, header,
  floating nav, style cards and theme swatches (kept for Classic/shared use).
- `ui/bento/*` — the exact native mobile document described above.
- `ui/components/BentoIcons.kt` + `LineIcons.kt` — one `BentoIcon()` call site per
  icon: Material's filled glyph in Classic, a 1.6-stroke line glyph in Bento.
- `ui/nav/BentoAppScaffold.kt` — the exact mobile shell for all ten classic
  destinations, all 15 web routes and their nested surfaces.
- `ui/components/DossierComponents.kt` — shared cards / buttons / fields /
  labels switch to Bento shapes under `Dossier.bentoMode`.
- `data/SettingsStore.kt`, `remote/RemoteJson.kt`, `remote/FeatureRoutes.kt`,
  `ui/settings/SettingsScreen.kt`, `MainActivity.kt` — the phone-wide
  `uiStyle` axis, its API and its switch.

## Nested sections

The ten destinations are only the top of the tree. Every screen underneath them
answers the same style axis, so a nested indicator editor, chart control, article
sheet or dialog cannot fall back to a Classic hairline card:

- **Shapes / fonts / icons** — outside the exact `ui/bento/` document, all
  `RoundedCornerShape(...)` call sites go through `Dossier.corner()` /
  `Dossier.corners()`, all Material `Icon(...)` call sites go through
  `BentoIcon()`, Material `Shapes` and the six named fonts swap to Bento voices.
  The exact document uses the kit's literal radii and its own line-glyph Canvas. That covers the indicator panel, alert condition picker,
  chart mode strips, drawing toolbars, replay overlay, AI markdown, inbox article
  sheet, journal share/export/send sheets, settings panes, remote access rows,
  confirm dialogs and the crash screen.
- **Charts** — `ChartStyle.kt` adds `forBento()`, `rememberChartSkin()`,
  `chartSkinOptions()`, `BENTO_CANDLE_THEME` and `candleThemeOptions()`. Grid,
  scale, crosshair, legend, chips, candle pair and background swatches come from
  the active Bento palette; `PriceChart.kt` uses Bento tile colours for indicator
  labels/tables, error chips, position traces and default reward/risk zones.
- **Indicators** — `IndicatorsPanel.kt` uses a Bento page scrim and Bento swatch
  fallback; `IndicatorRender.kt` receives the label/table background instead of
  painting a fixed brown rectangle.
- **Alarm and crash** — `AlertAlarmActivity` and the crash screen read the saved
  `uiStyle` too, and the alarm swaps its whole warm palette for Bento tile colours.

`tools/tests/check-bento-nested.py` guards this list mechanically: no
`RoundedCornerShape(` or bare `Icon(` remains outside the theme/icon helpers
and the exact mobile document,
all ten screen trees and the named nested panels carry a Bento adaptation, and
the chart / indicator / alarm / crash paths are wired.

## Verification

```
node tools/tests/check-modules.mjs
python3 tools/check-remote-endpoints.py
python3 tools/tests/check-native-bento.py
python3 tools/tests/check-bento-nested.py
python3 tools/tests/run-guards.py
PORT=8080 node tools/preview-dashboard.mjs
```

`tools/preview-dashboard.mjs` serves both documents and answers the endpoints
Bento reads, including the new `uiStyle` sample. A real Chromium mobile pass
covers all 15 remote routes, the five remote themes and the Classic↔Bento style
round trip; `tools/tests/guards-baseline.txt` still records the ten pre-existing
guard failures, none introduced here. The inbox read route was corrected from
the accidental absolute `POST /read` to the declared `POST /api/inbox/read`,
and four served-but-undeclared AI / indicator operations were added to
`RemoteFeatures.kt` so the capabilities page matches the real registry.

`tools/tests/check-native-bento.py` guards the ten native destinations plus
`journal/analyze` in both shells, all 15 web routes, the exact glyph/flower
document, Classic's hidden drawer, the persisted style switch, the API, the
theme bridge and the shared components' Bento branch.
`tools/tests/check-bento-nested.py` guards the nested trees above. Both are part
of `run-guards.py`; the rest of the repository's source guards and the
balanced-delimiter inspection also pass. This sandbox has no Android SDK or
`kotlinc`, so a Gradle/Compose compile is the one check that still has to run on
a machine with the Android toolchain.
