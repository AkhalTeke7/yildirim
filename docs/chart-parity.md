# Chart parity: phone vs. browser dashboard

What the Markets page in the dashboard can do, and what the native chart in
`ui/markets/` can do. Written against the code as it stands, not against the
intent, so every row names the file that decides it.

The two views are **one chart, not two**: `data/local/TradingViewChartFeed.kt`
holds a single `ChartSnapshot` (symbol + interval), the phone's `MarketsScreen`
renders it, the browser renders it, and both can drive it. A browser click on a
symbol or timeframe retargets the phone (`POST /api/markets/chart/open`), and the
phone's `LaunchedEffect(chart.symbol, chart.interval)` follows it. That is why
there is no "second chart" anywhere — see §2.

## 1. Timeframes

| | Where | Offered |
| --- | --- | --- |
| Phone | `MarketsScreen.kt` → `ChartTimeframe.pairs` | 17 |
| Browser | `FeatureRoutes.kt` → `ChartTimeframe.pairs` | 17 |

1S, 5S, 10S, 1M, 2M, 3M, 5M, 10M, 15M, 30M, 45M, 1H, 2H, 3H, 4H, 5H, 1D.

Both surfaces read `data/local/ChartTimeframes.kt`, so the two lists cannot drift
again. Before that file existed they were separate literals — the browser offered
17 and the phone 8 — and a browser-chosen `10M` reached the phone without any of
its chips lighting up. The enum also carries the nominal bar length, so the
bar-close countdown knows `10M`, `45M` and the second-based intervals instead of
going quiet; `1D` stays 0 because a daily bar's timestamp does not identify the
exchange session close.

Starring a timeframe (the browser's favourites, `yildirim.chart.starredIntervals`)
is still browser-local. The phone's rail scrolls to the active interval instead.

## 2. Several charts on one screen (split view)

**Not implemented on either side.** Neither `MarketsScreen.kt` nor
`views/markets.js` contains a pane, grid or tab layout; each renders exactly one
`PriceChart` / one chart card. This is architectural, not cosmetic:

* `TradingViewChartFeed` exposes one `StateFlow<ChartSnapshot>` with one symbol and
  one interval; there is no per-chart session object to multiply;
* one [TradingView] socket and one `chart.update` WebSocket topic carry those
  candles, so a second chart would need its own subscription and its own
  reconnect/backoff (`TradingViewStreamService.kt`);
* alerts, drawings and indicators are keyed by `symbol|*` on the assumption that
  the user is looking at one instrument at a time.

A split view is therefore a feature, not a port: N chart sessions in the feed
layer, N subscriptions, a layout container on both surfaces, and a decision about
which pane the alert line and drawing tools belong to.

## 3. Drawing tools

| Tool | Phone | Browser | Crosses the wire |
| --- | --- | --- | --- |
| Cursor, Trend, Ray, Extended line, Horizontal, Vertical, Box, Ellipse, Fibonacci, Parallel channel, Measure, Long, Short, Eraser | yes | yes | only Trend, Horizontal, Vertical, Box, Long, Short |
| Freehand brush | — | yes | local to the browser |
| Text note tool | note editing on a drawing only | yes (`text`) | local to the browser |

`sharedDrawingTools` in `FeatureRoutes.kt` is the six-tool whitelist; the browser
mirrors it as `SUPPORTED_SYNC` in `chart.js` (`mergeDrawings` keeps everything else
in localStorage). So a Fibonacci or a channel drawn in the browser is invisible on
the phone and vice versa — the phone paints them, but the gallery never crosses.

## 4. Per-drawing properties

| Property | Phone (`ChartDrawing`) | Browser |
| --- | --- | --- |
| colour, width, fill colour, fill opacity, lock, group, note, position entry/target/stop | yes | yes |
| line style (solid / dashed / dotted) | yes (`dash`, cycled from the selection toolbar) | yes |
| parallel-channel width | yes (`channelWidth`, cycled 25/50/100/150 % of the drag) | yes |
| draggable position-text anchor | — (labels sit at a fixed spot) | yes (`textAnchorT/P`) |

`dash` and `channelWidth` round-trip through `/api/markets/drawings` and the stored
drawing codec, so a dashed box or a wide channel chosen on either surface keeps its
shape on the other one. The phone only stores what it can draw: the width is kept
in price units (the same unit the browser uses), and the painter converts it back
to pixels with the chart's own price scale.

The movable position-text anchor is still browser-only: the phone paints the
entry/target/stop labels at a fixed column.

## 5. The rest of the chart page

| Feature | Phone | Browser |
| --- | --- | --- |
| Skins and the 15 named backgrounds | yes | yes |
| Custom background colour | presets only | yes (stored on the phone, applied to both) |
| Candle appearance (body / borders / wicks / previous close / colours) | yes | yes |
| Bar-close countdown | yes (hidden for unsupported intervals, §1) | yes |
| Requested history (300 / 1000 / 2000 / 5000 bars) | yes | yes |
| Alert line drawn on the chart | yes | yes |
| Attached indicators and their tables | yes | yes + an "indicator issue" banner |
| Full screen | yes (and automatically in landscape) | yes |
| Drawing undo | yes | yes |
| Multi-select, group, ungroup, duplicate, delete, lock | yes | yes |
| Group frame resize handles | yes | yes |
| Historical replay / backtest | yes (`HistoricalBacktest.kt`) | yes (separate view) |
| Pinned floating tools | — | yes |
| Starred timeframes | — | yes |
| Draggable / clampable selection toolbar | — | yes |

## 6. What is left

Done: one timeframe list (§1) and line style / channel width on both surfaces (§4).

Open:

* **split view** (§2) — the feature, not a port: N chart sessions in the feed
  layer, one subscription each, a layout container on both surfaces, and a rule
  for which pane owns the alert line and the drawing tools;
* the browser-only conveniences: starred timeframes, pinned tools, custom
  background colour, the movable position-text anchor.

No Kotlin here is compiled: this checkout has no JDK or Android SDK, so changes
are checked statically (`tools/check-symbols.py`, `tools/check-remote-endpoints.py`,
`tools/tests/check-live-chart.py`) until a real build runs.
