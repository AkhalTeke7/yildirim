# Split view: several charts on one screen

Design for the feature `docs/chart-parity.md` §2 says does not exist yet: two (or
four) charts side by side, each with its own instrument and timeframe.

Nothing here is implemented. It is written down first because the change is not a
UI tweak — it touches the feed, the wire format and both surfaces, and this
checkout has no JDK or Android SDK, so the Compose half cannot be compiled here.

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
    SINGLE("single", 1), SPLIT_V("split-v", 2), SPLIT_H("split-h", 2), GRID("grid", 4);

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
  backoff and cache. Each costs one socket; the cap is [GRID] = 4 because that
  is what the layout can show;
* panes 1..n are **read-only** on the phone in the first pass: candles, axes,
  crosshair, countdown. Drawing tools, indicators, the alert line and the
  floating toolbars stay with pane 0. That keeps the toolbar plumbing untouched
  and makes the first release a layout feature rather than a state-machine
  rewrite.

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

* a layout button in the chart header cycling `single → split-v → split-h → grid`,
  hidden in portrait widths under ~400 dp for `grid`;
* the chart card becomes a `Column`/`Row` of `PriceChart` composables. Only pane 0
  receives drawings, indicators, `alertLine`, `onPlaceAlert` and the drawing
  toolbars; the others get `candles`, `precision`, `skinId`, `backgroundColor`,
  `timeframeLabel` and `intervalMs` — the same defaults `PriceChart` already
  declares, so no new parameters are needed there;
* each pane header carries its own instrument + timeframe selector, reusing the
  existing `InstrumentPicker`/interval rail composables;
* the landscape full-screen dialog shows the same layout instead of one chart.

## Dashboard UI

* the layout toggle writes `POST /api/markets/panes/layout` and re-renders the
  chart card as a CSS grid (`grid-template-columns/rows`), one `chart.js`
  instance per pane — `createChart` is already per-element, so this is a second
  `createChart(chartRootN, …)` plus its own `update(snapshot)`;
* pane 0 keeps the drawing rail, the interval dropdown with stars, the alert
  button and the appearance sheet; extra panes show a compact header only;
* `bus.on('panes.update')` feeds the extra charts, `chart.update` keeps feeding
  pane 0.

## Tests

* `tools/tests/chart-split-view.mjs` — jsdom: two panes mount, each `createChart`
  receives its own candles, `panes.update` only touches the matching pane, pane 0
  keeps its drawing rail;
* `tools/tests/check-split-view.py` — source guard: pane 0 still uses
  `app.chartFeed`, the dialog passes the extra panes, `ChartPanes` caps at 4;
* extend `check-live-chart.py` for the layout round-trip through the routes.

## Order of work

1. `ChartPanes` + `SettingsStore` key + routes + `panes.update` broadcast (Kotlin,
   no Compose — the part that can be reviewed without a device);
2. dashboard panes (JS + jsdom test — verifiable in this checkout);
3. phone layout (Compose — needs a build to verify);
4. drawings/indicators on a focused pane, if that is wanted next.
