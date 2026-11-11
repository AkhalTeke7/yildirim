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
(`CLASSIC` / `BENTO`) alongside `themeMode`. `PUT /api/settings` accepts it,
`RemoteJson.settings` broadcasts it, and `MainActivity` passes it to
`PriceAlertTheme`. `SettingsScreen → Appearance` has two Bento-style cards;
`BentoMoreSheet` has the same switch plus five theme swatches. Choosing Bento
mounts `BentoAppScaffold` for **all ten native destinations**. Classic remains
one tap away and is never removed.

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

The native side is phone-sized too: `BentoAppScaffold` replaces the classic
hidden drawer with a flower header, a floating pill nav and a bottom sheet of
tiled destinations. `Dossier.bentoMode` makes the *existing* shared components
(`DossierCard`, `DossierButton`, `DossierTextField`, `SectionLabel`,
`MonoLabel`) draw 28dp tiles, pill controls, rounded fields and flower section
marks instead of hairline 4dp cards — so every screen inherits the second
graphic language, not just a new palette. Native business logic, ViewModels,
gates, charts and data are untouched.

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

### Native Compose

- `ui/theme/BentoPalette.kt` — `UiStyle`, five Bento palettes, custom derivation
  and the `bentoDossierColors()` bridge.
- `ui/theme/Theme.kt` — `LocalBentoMode` / `LocalBentoColors`; `Dossier.colors`
  returns the bridge in Bento mode. It also supplies `Dossier.corner()`,
  `Dossier.corners()`, Bento Material `Shapes`, and the Bento font faces.
- `ui/components/BentoKit.kt` — flower, tile, label, value, chip, circle button,
  header, floating nav, style cards, theme swatches and destination sheet.
- `ui/components/BentoIcons.kt` + `LineIcons.kt` — one `BentoIcon()` call site per
  icon: Material's filled glyph in Classic, a 1.6-stroke line glyph in Bento.
- `ui/nav/BentoAppScaffold.kt` — the second shell for all ten destinations.
- `ui/components/DossierComponents.kt` — shared cards / buttons / fields /
  labels switch to Bento shapes under `Dossier.bentoMode`.
- `data/SettingsStore.kt`, `remote/RemoteJson.kt`, `remote/FeatureRoutes.kt`,
  `ui/settings/SettingsScreen.kt`, `MainActivity.kt` — the phone-wide
  `uiStyle` axis, its API and its switch.

## Nested sections

The ten destinations are only the top of the tree. Every screen underneath them
answers the same style axis, so a nested indicator editor, chart control, article
sheet or dialog cannot fall back to a Classic hairline card:

- **Shapes / fonts / icons** — all `RoundedCornerShape(...)` call sites in the app
  go through `Dossier.corner()` / `Dossier.corners()`, all Material `Icon(...)`
  call sites go through `BentoIcon()`, Material `Shapes` and the six named fonts
  swap to Bento voices. That covers the indicator panel, alert condition picker,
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
`RoundedCornerShape(` or bare `Icon(` remains outside the theme/icon helpers,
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
`journal/analyze` in both shells, Classic's hidden drawer, the persisted style
switch, the API, the theme bridge and the shared components' Bento branch.
`tools/tests/check-bento-nested.py` guards the nested trees above. Both are part
of `run-guards.py`; the rest of the repository's source guards and the
balanced-delimiter inspection also pass. This sandbox has no Android SDK or
`kotlinc`, so a Gradle/Compose compile is the one check that still has to run on
a machine with the Android toolchain.
