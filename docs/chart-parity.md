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

Not every listed interval is a native TradingView series. `TradingViewChartFeed`
subscribes to live quote updates on the same socket for 1S/5S/10S, builds OHLC
bars and caches them by symbol/timeframe; they start collecting when the feed
opens, so there is no fabricated pre-subscription tick history. The other
synthetic intervals use native source bars: 2M from 1M × 2, 45M from 15M × 3,
and 5H from 1H × 5. Each source update rebuilds its enclosing target bucket,
including the one currently forming, rather than asking `create_series` for a
target resolution TradingView may reject with `series_error`.

Both surfaces read `data/local/ChartTimeframes.kt`, so the two lists cannot drift
again. Before that file existed they were separate literals — the browser offered
17 and the phone 8 — and a browser-chosen `10M` reached the phone without any of
its chips lighting up. The enum also carries the nominal bar length: the phone
passes `ChartTimeframe.barMillis` straight to `PriceChart`, and the browser now
receives the same `intervalMs` in every chart snapshot while `candleIntervalMs`
parses all 17 shared codes as a fallback. `2M`, `10M`, `45M`, seconds and
multi-hour bars all get a live countdown; `1D` stays 0 because a daily bar's
timestamp does not identify the exchange session close.

`tools/preview-dashboard.mjs` (the sample-data dashboard the browser preview
serves) keeps its own list as a literal, so `tools/tests/check-live-chart.py`
compares it with the enum: a stale preview used to show only eight timeframes and
made the app look like it had lost the seconds.

Starring a timeframe (the browser's favourites, `yildirim.chart.starredIntervals`)
is still browser-local. The phone's rail scrolls to the active interval instead.

## 2. Several charts on one screen (split view)

**Implemented on both surfaces.** `data/local/ChartPanes.kt` owns the extra
`TradingViewChartFeed`s around the shared one, `ChartPaneLayout` names four
arrangements (`single`, `split-v`, `split-h`, `grid`, `six`, `nine` =
1/2/2/4/6/9 charts), and a layout button in both chart headers opens that list.

* pane 0 is always `app.chartFeed`, so the alert line, the drawings,
  `chart.update` and the alert renderer keep following the same instrument;
* extra panes have their own socket and cache and are read-only (candles, axes,
  crosshair, countdown); on the dashboard they use the same skin, background and
  candle appearance as pane 0;
* the dashboard learns the layout from `GET /api/markets/panes`, changes it with
  `POST /api/markets/panes/layout`, points a pane with
  `POST /api/markets/panes/open`, and receives the extra panes as `panes.update`;
* on both surfaces, tapping a pane focuses it: the instrument menu and the
  timeframe rail then drive that pane;
* both surfaces carry a collapsible quick indicator list on every pane, and each
  pane's eye hides an overlay on that chart only. Android uses one indicator view model per pane,
  keyed by pane index: its attachments, overlays, hidden eyes, Order Blocks table
  controls and list state follow that pane's own `symbol|interval`. The dashboard
  still runs the primary chart's attachments
  against each pane's feed, with per-chart hidden state. A pane added by a layout
  change starts collapsed and empty rather than inheriting an open panel: it has
  no indicators to show until the next run answers.

The design and the implementation notes live in `docs/chart-split-view.md`.

## 3. Drawing tools

| Tool | Phone | Browser | Crosses the wire |
| --- | --- | --- | --- |
| Cursor, Trend, Ray, Extended line, Horizontal, Vertical, Box, Ellipse, Fibonacci, Parallel channel, Measure, Long, Short, Eraser | yes | yes | only Trend, Horizontal, Vertical, Box, Long, Short |
| Freehand brush | — | yes | local to the browser |
| Text note tool | note editing on a drawing only | yes (`text`, typed in a card on the chart) | local to the browser |

`sharedDrawingTools` in `FeatureRoutes.kt` is the six-tool whitelist; the browser
mirrors it as `SUPPORTED_SYNC` in `chart.js` (`mergeDrawings` keeps everything else
in localStorage). So a Fibonacci or a channel drawn in the browser is invisible on
the phone and vice versa — the phone paints them, but the gallery never crosses.

A Fibonacci retracement starts at **100% on the first anchor** and ends at **0%
on the second** on both surfaces, with the standard 78.6 / 61.8 / 50 / 38.2 /
23.6 levels measured back from the 0% end. `FIB_LEVELS` keeps the retracement
fractions; `fibLevelY()` places level 1 on the first anchor and level 0 on the
second, and both the painter and the hit test use it. `chart-fibonacci.mjs` and
the native drawing harness pin the direction.

## 4. Per-drawing properties

| Property | Phone (`ChartDrawing`) | Browser |
| --- | --- | --- |
| colour, width, fill colour, fill opacity, lock, group, note, position entry/target/stop | yes | yes |
| line style (solid / dashed / dotted) | yes (`dash`, cycled from the selection toolbar) | yes |
| parallel-channel width | yes (`channelWidth`, cycled 25/50/100/150 % of the drag) | yes |
| draggable position-text anchor | — (labels sit at a fixed spot) | yes (`textAnchorT/P`) |

`dash` and `channelWidth` round-trip through `/api/markets/drawings` and the stored
drawing codec, so a dashed box or a wide channel chosen on either surface keeps its
shape on the other one.

Solid means solid for a horizontal or vertical level too. The canvas used to paint
both with a `[5, 4]` dash fallback, so a level stayed dashed however the toolbar was
set — the panel reads a stored `null` dash as "Solid" and the phone draws an
unstyled level solid, so the browser canvas was the one surface disagreeing with
both. A level is now styled like every other drawing (no stored dash is solid), and
`tools/tests/chart-level-style.mjs` pins that down along with the alert, note and
lock a level still carries. The phone only stores what it can draw: the width is kept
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
| Bar-close countdown | yes for all 16 intraday intervals (§1) | yes for all 16 intraday intervals (§1) |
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

Done: one timeframe list and bar-close countdown duration for every intraday
interval (§1), the split view on both surfaces (§2), per-pane indicator lists and
overlays on the phone (§2), Fibonacci drawn from 100% to 0% on both surfaces
(§3), and line style / channel width on both surfaces (§4). `1D` and replay
remain deliberately clock-free.

Open:

* **split view follow-ups** (§2): drawings and the alert line are pane-0 only,
  the layout is per session rather than persisted, and the full-screen dialog
  still shows one chart; the dashboard still runs the primary chart's indicator
  attachments on every pane rather than each pane's own;
* more than nine panes: each extra pane is another chart session on the phone's
  TradingView login, so the grid stops at 3×3;
* the browser-only conveniences: starred timeframes, pinned tools (a small
  icon-only palette on the chart; the rail's star and the chip's own cross both
  unpin it), custom background colour, the movable position-text anchor.

No Kotlin here is compiled: this checkout has no JDK or Android SDK, so changes
are checked statically (`tools/check-symbols.py`, `tools/check-remote-endpoints.py`,
`tools/tests/check-live-chart.py`, `tools/tests/check-split-view.py`) until a
real build runs.
