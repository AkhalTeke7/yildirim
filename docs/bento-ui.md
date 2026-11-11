# Bento — the second UI

Bento is a **second, coexisting UI** for Yildirim's remote dashboard. It is not a
reskin of the classic dashboard and it does not replace `index.html`. The two
documents are served side by side from the phone:

| Style | Document | Stylesheet | View tree | Theme store |
| --- | --- | --- | --- | --- |
| Classic | `/` (`index.html`) | `styles/dossier.css` | `js/views/` | phone `themeMode` / custom pair, via `/api/settings` |
| Bento | `/bento.html` | `styles/bento.css` | `js/bento/views/` | `yildirim.ui.bento.theme` / `.custom`, browser-local |

Both styles have their own themes. Classic keeps the phone-wide night / day /
dawn / navy / custom setting. Bento keeps five independent palettes in this
browser; `js/bento/theme.js` never writes `/api/settings`, so switching a Bento
theme never recolours the classic dashboard, and vice versa.

## Choosing a style

`js/ui-style.js` owns a browser-local `yildirim.ui.style` value:

- Classic **Settings → Appearance** has Classic / Bento chips.
- The Bento drawer has the same chips plus its five theme swatches.
- On a window ≤ 720px, visiting classic `/` follows a saved Bento choice and
  redirects to `/bento.html`. Desktop keeps Classic until Bento has a desktop
  shape. A direct visit to `/bento.html` is always honoured.
- Route names `remote` ↔ `server` are translated when switching documents, so
  the destination survives the change.
- Settings → Remote Access on the phone has an **Open Bento UI** button that
  opens `/bento.html` on the loopback address in the phone's browser.

The choice is deliberately per browser, not phone-wide: it describes how *this
screen* is drawn. The phone's data and both themes are unaffected by it.

## Mobile-only scope, for now

`styles/bento.css` is phone-first: the document is the handset, with a 480px
maximum plate, floating bottom navigation, sheets and dense two-column tile
grids. On a wide window it is presented as a phone-sized plate rather than
claiming a desktop layout. No Bento desktop or tablet navigation was invented.
The native Compose screens are unchanged; the only native addition is the
Remote Access link above, so the second UI is reachable from the phone itself.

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
`i18n.js`) are shared because both UIs talk to the same phone; no view or
stylesheet is shared.

## Verification

```
node tools/tests/check-modules.mjs
python3 tools/check-remote-endpoints.py
python3 tools/tests/run-guards.py
PORT=8080 node tools/preview-dashboard.mjs
```

`tools/preview-dashboard.mjs` serves both documents and answers the endpoints
Bento reads. A real Chromium mobile pass covers all 15 routes and the five
themes; `tools/tests/guards-baseline.txt` still records the ten pre-existing
guard failures, none introduced here. The inbox read route was corrected from
the accidental absolute `POST /read` to the declared `POST /api/inbox/read`,
and four served-but-undeclared AI / indicator operations were added to
`RemoteFeatures.kt` so the capabilities page matches the real registry.
