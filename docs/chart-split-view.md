# Split view: several charts on one screen

**Status: implemented** on both surfaces — the phone's chart card and the
dashboard's chart card now support one, two, four, six or nine panes, each with
its own instrument and timeframe. Written down first because the change is not a
UI tweak: it touches the feed, the wire format and both surfaces.

The Compose half has never been compiled in this checkout (no JDK, no Android SDK);
the Kotlin is guarded by `tools/tests/check-split-view.py` and the browser half by
`tools/tests/remote-dashboard.mjs`.

## Why it is a feature and not a port

Today every surface reads **one** snapshot:

```
TradingViewChartFeed.open(symbol, interval)
        │
        ├── MarketsScreen (Compose)      ← draws it
        ├── dashboard (views/markets.js) ← draws it
        └── alerts / AlertChartRenderer  ← reads its candles
```

`ChartSnapshot` holds one symbol, one interval, one candle list, and one
`chart.update` WebSocket topic carries it to every paired browser. Alerts, drafts
and drawings are keyed `symbol|*` on the assumption that the user watches one
instrument at a time. A second chart therefore needs a second feed, not a second
view.

## Data model

```kotlin
// data/local/ChartPanes.kt
enum class ChartPaneLayout(val id: String, val count: Int) {
    SINGLE("single", 1, 1), SPLIT_V("split-v", 1, 2), SPLIT_H("split-h", 2, 1),
    GRID("grid", 2, 2), SIX("six", 2, 3), NINE("nine", 3, 3);  // count = rows * columns

    companion object { fun of(id: String?) = entries.firstOrNull { it.id == id } ?: SINGLE }
}

class ChartPanes(http: OkHttpClient, val primary: TradingViewChartFeed) {
    val layout: StateFlow<ChartPaneLayout>      // persisted in SettingsStore
    val panes: StateFlow<List<ChartPaneState>>  // index 0 is the primary feed
    fun setLayout(layout: ChartPaneLayout)      // grows/shrinks the extra feeds
    fun open(index: Int, symbol: String, interval: String)   // index 0 keeps using primary
    fun closeAll()
    class ChartPaneState(val index: Int, val snapshot: ChartSnapshot)
}
```

Rules that keep the existing behaviour intact:

* **pane 0 is the primary feed** — `app.chartFeed` stays the object the alert
  renderer, the alert line and today's dashboard routes use, so nothing that
  exists today changes meaning;
* extra panes are `TradingViewChartFeed` instances with their own socket,
  backoff and cache. Each costs one socket, and the ceiling is nine panes because
  is what the layout can show;
* panes 1..n stay **read-only** for drawings and alerts on the phone: candles,
  axes, crosshair, countdown. Drawing tools, the alert line and the floating
  toolbars stay with pane 0. Indicators are different: every pane owns one
  `IndicatorsViewModel` per pane, bound to that pane's `symbol|interval` and
  candle feed, so its attachments, overlays, hidden eyes, Order Blocks table
  controls and collapsible quick list belong to that chart alone. The panel edits
  the focused pane's view model.

## Wire format

```
GET  /api/markets/panes
     → { layout: "split-v", panes: [ {index, symbol, interval, status, candles…} ] }

POST /api/markets/panes/layout   { layout: "split-v" }
POST /api/markets/panes/open     { index: 1, symbol: "EURUSD", interval: "15" }
```

`chart.update` keeps its meaning (pane 0). Extra panes publish
`panes.update` with the same envelope shape the socket already sends, so
`bus.js` and the views need no new transport. Snapshot payloads reuse
`RemoteJson.chart`, which is what the dashboard already parses.

## Phone UI

* a layout button in the chart header that opens a **menu** of arrangements
  (one chart, two columns, two rows, four, six, nine panes) with the active one
  marked — a cycle would need several presses to land on the shape you want;
* the chart card becomes a `Column`/`Row` of `PriceChart` composables. Only pane 0
  receives drawings, `alertLine`, `onPlaceAlert` and the drawing toolbars. Every
  pane receives its own `PaneIndicatorUi` with `layers` plus a collapsible
  `QuickIndicatorList`; the others otherwise get `candles`, `precision`, `skinId`,
  `backgroundColor`, `timeframeLabel` and `intervalMs` — the same defaults
  `PriceChart` already declares, so no new parameters are needed there;
* each pane header carries its own instrument + timeframe selector, reusing the
  existing `InstrumentPicker`/interval rail composables;
* the landscape full-screen dialog shows the same layout instead of one chart;
* a replay owns every pane: pane 0's timeframe rail drives the replay's own
  timeframe (`railInterval`), and an extra pane of the replayed instrument only
  re-points its interval — `FeedPane` re-aggregates the revealed tape through
  `replay.candlesAt`. It never opens a live feed beside a historical one, so
  several timeframes of one moment can be watched at once.

## Dashboard UI

* the layout toggle writes `POST /api/markets/panes/layout` and re-renders the
  chart card as a CSS grid (`grid-template-columns/rows`), one `chart.js`
  instance per pane — `createChart` is already per-element, so this is a second
  `createChart(chartRootN, …)` plus its own `update(snapshot)`;
* pane 0 keeps the interval dropdown, alert button and Chart settings; drawing
  tools are inside the settings disclosure rather than a permanent rail beside
  the plot. Extra panes show a compact header only;
* every chart shares pane 0's current skin, background, candle colours and
  appearance settings; the dashboard applies those settings both to mounted panes
  and to panes created later;
* `bus.on('panes.update')` feeds the extra charts, `chart.update` keeps feeding
  pane 0;
* while a replay runs, `openChart` never posts `panes/open` for a pane of the
  replayed instrument: it re-points that pane's interval and lets
  `paintReplayPanes()` re-aggregate the same revealed moment to it, which is how
  one session can be watched on several timeframes at once;
* one sheet per instrument across the panes: a commit on any pane
  (`onDrawingsChange`) is replayed onto every chart of the same symbol — the
  main chart included, which used to miss a sibling's commit until something
  refetched its own interval (a fib drawn on the 5m pane never appeared on the
  1m chart beside it). While a gesture is still moving, `onDrawingsLive`
  streams the in-progress sheet — draft included — to the siblings once per
  animation frame, so a fib grows on every timeframe as it is drawn, and a
  cancelled gesture owes them one final draft-free list;
* the crosshair travels the same way: the hovered pane reports its timestamp
  and price through `onHover`, and every sibling of the same symbol paints the
  guide with `setCrosshairMirror` — a vertical at the same moment, a horizontal
  at the same price, each with both axis chips on its own scale, so one glance
  reads where the cursor sits on every timeframe at once.

## What was actually built

Kotlin:

* `data/local/ChartPanes.kt` — `ChartPaneLayout` (`single`/`split-v`/`split-h`/`grid`/`six`/`nine`
  with `count`, `rows`, `columns`, `next()`, `of(id)`) and `ChartPanes`, which owns
  the extra `TradingViewChartFeed`s around the primary one. `setLayout` allocates
  the panes the new layout needs and closes the ones it drops; pane 0 is always
  `app.chartFeed`, so alerts, drawings and `chart.update` keep their meaning.
* `FeatureRoutes.kt` — `GET /api/markets/panes` (layout + every visible pane),
  `POST /api/markets/panes/layout` (grow/shrink), `POST /api/markets/panes/open`
  (symbol + interval for one pane, rejecting a pane that is not on screen). All
  three are declared in `RemoteFeatures.kt` under the `panes` capability.
* `RemoteSync.kt` — `collectPanes()` broadcasts each extra feed as `panes.update`
  with its `index`; `collectLatest` cancels a pane's collector when the layout
  shrinks.
* `MarketsScreen.kt` — a `GridView` button in the chart header opens the layout menu;
  `SplitChartGrid` arranges `RowScope.PaneChart` / `RowScope.FeedPane` cells;
  tapping a pane focuses it and the instrument menu plus the timeframe rail then
  act on that pane (`selectPane`). Pane 0 keeps the drawings and the alert line;
  `rememberPaneIndicators(index, snapshot)` gives each cell its own view model,
  overlays and quick list, and `DisposableEffect` unbinds a view model when its
  pane leaves the layout. The cells stay read-only for drawings and alerts.

Browser:

* `markets.js` — `.chart-grid` wrapper around the existing chart root, one
  `createChart` per extra pane, `applyPanes()` for the layout payload,
  `panes.update` per pane, and `openChart` routing to `/api/markets/panes/open`
  while an extra pane is focused;
* `dossier.css` — grid columns/rows per layout, a focus ring, a pane label — and
  the wrapper claims the card cell the bare chart used to span (`grid-column: 1 / -1`),
  or the chart collapses into the card's left column;
* `chart.js` — the receiving end of both mirrors: `onDrawingsLive` reports the
  sheet mid-gesture, `setMirrorDrawings` wears a sibling's sheet without
  touching history or selection, and `setCrosshairMirror` paints a sibling's
  guide when the pointer is elsewhere.

## Tests

* `tools/tests/check-split-view.py` — source guard for all of the above (both
  surfaces, the routes, the capability declaration, the broadcast, that extra
  panes carry no drawings or alert line, and that each pane receives its own
  indicator layers and quick list);
* `tools/tests/check-native-pane-indicators.py` — the Android wiring on its own:
  one keyed view model per pane, bound to that pane's feed, unbound on disposal,
  and passed through `SplitChartGrid` to `PaneChart`;
* `tools/tests/remote-dashboard.mjs` — jsdom: the layout button opens a menu of
  six arrangements, picking one mounts the right number of `.chart-grid > .chart`
  canvases (1, 2, 4, 9), `panes.update` labels its own pane, and each canvas keeps
  the shared appearance when the theme changes or new panes are added;
* `tools/tests/chart-split-mirror.mjs` — jsdom: a drag mirrors live (the draft
  visible before release, one commit on release, a draft-free list on cancel),
  a mirrored crosshair paints both chips with no local pointer, and a mirrored
  sheet leaves the undo stack and the commit stream alone.

## Still open

* the layout is per session (in memory), not persisted in `SettingsStore`;
* drawings and the alert line stay on pane 0; an extra pane cannot yet be drawn
  on. Every pane already shows its own indicator overlays and quick list;
* the full-screen chart dialog still shows the single shared chart.

### Dashboard indicators in split view

The dashboard takes the visible attachments from the primary chart and runs each
one separately against every loaded pane's feed. The indicator run route accepts
an optional `paneIndex` (default 0) and verifies the requested symbol and interval
against that feed; it does not switch the shared live chart or alerts. Each pane
shows a collapsible active-indicator list. Show/Hide is per chart (`symbol|interval`)
on both surfaces and is written to the phone (`PUT /api/indicators/chart/{id}/hidden`,
stored in `SettingsStore.hiddenIndicators` via `HiddenIndicators`), so a switch-off
survives a tab switch or an app restart; dashboard expansion stays a browser-session
display control and does not modify the saved attachment settings. Recognized
Order Blocks tables start hidden, while the indicator's drawings stay visible; use
Show table to expand them. Non-overlay studies are not drawn on the price chart.

Click or focus a chart pane to target it with the instrument, timeframe and bar
count controls. The selected pane is outlined; its values are reflected in the
controls. Selecting pane 0 restores the shared chart controls and route. Changes to
other panes use `panes/open`, including the optional requested bar count, without
changing the primary feed.

### Android indicators in split view

The phone now uses one `IndicatorsViewModel` per pane, keyed by pane index in
`rememberPaneIndicators`. Each instance binds to its own pane's `symbol|interval`
(the attachments and hidden eyes are already scoped that way in Room and
`SettingsStore`) and receives that pane's candles from `paneSnapshot`. Its
`runtimes` become that chart's `IndicatorLayer`s; its `hidden` set drives the
eye buttons; its expanded-table set is local to the pane; and its quick list is
painted inside `PaneChart`, not once over the whole grid. The `IndicatorsPanel`
edits the focused pane's view model, and a `DisposableEffect` calls `unbind()`
when a layout change removes a pane so a hidden pane cannot keep a Room
collector alive. The dashboard keeps its existing per-pane lists and hidden
state while running the primary chart's attachments against each pane's feed.

## Full screen is the same grid, and the page behind always comes back

`FullscreenChartDialog` used to paint one `PriceChart`, so a trader who opened
the window over a multi-chart lost every pane but the first. The dialog now
takes the card's `paneLayout`, `paneFeeds`, `paneUi`, `focusedPane` and
`onFocusPane` and draws the same `SplitChartGrid` inside its capture area: pane 0
keeps the rail and the alert line, the extra panes keep their own feeds and
their own indicator state, and a replay still owns every cell. One chart in the
layout still means one chart in the window.

The page behind the window hides while the window owns the screen
(`graphicsLayer { alpha = 0 }` on the page list). That flag used to be a mirror
the card only wrote on the way in and out through `setFullscreen`, and the
card's `fullscreen` state is keyed on the instrument — so a reset could leave
the mirror stuck and the chart page blank and untouchable until the trader left
it. The card now resyncs the mirror from the value itself
(`LaunchedEffect(fullscreen) { onFullscreenChange(fullscreen) }`), and the hidden
list consumes every touch while it is hidden, so a lingering flag can read as a
blank page but never as a ghost scroll.

## Round eight: panes are equals (web)

The split-view screenshot the user sent back listed six defects; all six are
fixed on the dashboard and pinned by `tools/tests/check-split-pane-parity.py`
(source needles) plus `tools/tests/check-markets-toolbar-panes.py` (a jsdom boot
of the real view).

- **Replay speed.** Every following pane used to `await candlesAt(...)` on its
  own, in series, and each call re-aggregated the whole revealed tape. Now one
  pass per paint shares a single window per timeframe across the panes
  (`sharedWindow` memo), the panes repaint in parallel (`Promise.all`), paints
  arriving mid-flight collapse into one queued follow-up, and the replay host
  itself memoises `candlesAt` per `(timeframe, revealed tape)` in
  `bento/flows.js` — the tape only grows while a run plays, so the pair
  identifies it exactly.
- **Crosshair mirroring.** The mirror demanded the exact same symbol string, so
  a pane fed under another provider prefix (`OANDA:XAUUSD` beside
  `DUKASCOPY:XAUUSD`) never showed the crosshair lines the user drew on the
  shared chart. `mirrorHover` now compares `bareCode(symbol)`.
- **Live drawing.** `mirrorDrawings` uses the same bare-code rule, and a pane
  created *while a drawing tool is armed* inherits that tool — the fan-out only
  ever reached charts that already existed, so a later pane sat on the cursor
  and refused every stroke.
- **Broker names.** `paneLabelText` shows the bare instrument (`XAUUSD · 1S`);
  storage keys keep the raw symbol so nothing on the phone moves.
- **Indicators per pane.** Every pane carries its own `chart-pane__indicators`
  button opening the shared dialog through `openIndicatorDialog(index)`, scoped
  to that pane's snapshot — attach, hide and settings stay per pane (the dialog
  module already keys everything on `chartTarget.paneIndex`).
- **Toolbar placement.** The drawing toolbar left the 50px rail beside the
  candles and moved into the top command row — between the bars-count select and
  the chart-settings icon — as a floating horizontal strip over the plot's
  top-left corner (`.chart-drawing-toolbar` wraps `.chart-tool-sidebar`). One
  view and one stylesheet serve both web skins, so the live chart wears it in
  Classic and in Bento alike; `.chart-body` is a single-column grid again and
  the pane grid takes the full width.
