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
| Phone | `MarketsScreen.kt` → `CHART_INTERVALS` | 1M, 3M, 5M, 15M, 30M, 1H, 4H, 1D (8) |
| Browser | `FeatureRoutes.kt` → `REMOTE_CHART_INTERVALS` | 1S, 5S, 10S, 1M, 2M, 3M, 5M, 10M, 15M, 30M, 45M, 1H, 2H, 3H, 4H, 5H, 1D (17) |

The comment above `REMOTE_CHART_INTERVALS` calls it "the same list the phone's
chart offers"; it is not. Consequences of that gap, all from code:

* a browser-selected `10M` **does** reach the phone — the feed reopens and the
  candles are 10-minute candles — but the phone's rail only lists the 8 above, so
  none of its chips is highlighted and the user cannot select or return to `5M`
  without picking another listed timeframe;
* the phone's bar-close countdown is disabled for anything missing from
  `intervalMillis()` (`10M`, `2H`, `3H`, `5H`, the second-based ones, and `1D` by
  design), so the countdown silently disappears;
* the browser's star favourites (`yildirim.chart.starredIntervals`) are
  localStorage only — the phone has no favourites, and nothing syncs them.

Everything else about the timeframe control is presentation: the phone scrolls a
one-row rail, the browser opens a modal list.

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
| line style (solid / dashed / dotted) | — | yes (`dash`) |
| parallel-channel width | — (fixed at 50 % of the drag) | yes (`channelWidth`) |
| draggable position-text anchor | — (labels sit at a fixed spot) | yes (`textAnchorT/P`) |

The phone's `ChartDrawing` has no field for these, so they are simply dropped on
the way to the phone and the phone keeps drawing solid, half-width, fixed-text
shapes. The browser keeps its own copy in localStorage, so it still looks right
there.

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

## 6. If this should be closed

Cheap and self-contained:

1. **one timeframe list** — derive the phone's rail from `REMOTE_CHART_INTERVALS`
   (or shrink the remote list to the phone's 8) and extend `intervalMillis()`;
2. **line style / channel width on the phone** — add the two optional fields to
   `ChartDrawing`, its codec, the drawings route and `PriceChart`'s painters.

Expensive:

3. **split view** — §2, a new feed/layout layer plus UI on both surfaces.

None of this is compiled here: there is no JDK/Android SDK in this checkout, so
Kotlin changes can only be checked statically (`tools/check-symbols.py`,
`tools/check-remote-endpoints.py`) until a build runs.
