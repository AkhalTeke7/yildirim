# Long and Short Position drawings

These are chart annotations, not broker orders. They do not place trades, calculate contract size or account-currency P&L, include commissions/slippage, or create alerts.

## Interaction

Select **Long Position** or **Short Position**, then click or tap the chart once. The position starts at that time and price, with a ten-bar width and equal target and stop distances (5% of the current price viewport), giving an initial `R:R` of 1:1. It is selected for editing and the tool returns to cursor mode. Alternatively, dragging from entry to a second point sets the initial width and equal risk/reward distance. Target and stop can then be changed independently.

An unselected position has neutral shading and no perimeter border. Selecting it (or hovering on the web) shows a green reward side and red risk side, together with entry, target, stop and `R:R` labels. The ratio is `abs(target - entry) / abs(entry - stop)` in price units, not a realized or monetary return. After entry is touched in loaded candle data, a dashed arrow and darker overlay follow the live price until the first inferred target or stop touch. The arrow then ends at that level on that candle, even when later prices move. Editing the position recalculates its inferred path from the available candles.

Drag the target, stop, entry (moving all three price levels), or either time endpoint; a body drag moves the complete position. **Edit position levels** allows precise numeric values. Long requires stop < entry < target; short requires target < entry < stop. Crossing a handle over entry clamps it to its permitted side. Position locking blocks geometry/level edits and deletion but still permits appearance and note changes.

The drawings participate in selection, copy, groups, group resize, undo/redo, locking, notes and deletion. Group bounds and resize include the stop. Data is anchored in time and price, not pixels, and stored per symbol across timeframes. The shared API and Android DataStore carry `tool`, `t1/t2`, entry (`p1`), target (`p2`), `stopPrice`, style, lock and group. Invalid position prices are rejected by the current server. The same 400 shared drawing cap and whole-list synchronization limitations apply.

## Verification and limitations

Entry and exit are inferred from loaded candle highs/lows, not execution events. OHLC cannot reveal intrabar order: if stop and target are both reached in one candle, the stop is assumed first. On the entry candle, or when the start falls inside a candle, a high/low could actually have occurred before entry or start; this is an approximation. A gap beyond a level is displayed at the level, not a realistic fill, and bid/ask, spread and slippage are not modeled. The visual width does not impose an expiry time.

Only currently loaded candles are used, and inferred exits are not saved as permanent fills. If entry or exit falls outside available history, the arrow or outcome may change or disappear on reload, timeframe changes, or history truncation. Different timeframes can yield different inferred results, especially for ambiguous bars. This annotation is not a trading or backtest ledger.

`chart-position-trace.mjs` and `chart-position-trace-browser.cjs` exercise the canvas with mocked data. `run-native-position-trace.sh` and `run-native-position-render.sh` compile the production trace and an extracted rendering branch with stubs. `chart-position.mjs` exercises one-click placement, editing, constraints, locking, cancellation, groups and history. The Chromium mocked-API test covers one-click/touch placement, numeric editing and reloading on desktop and mobile emulation. Kotlin/JVM tests compile the production model, JSON codec, geometry, groups and an extracted native placement builder, with source guards for native gesture wiring. They do not compile the Android/Compose application or test a real device, HTTP service or live synchronization.

As with other drawings, concurrent editors can overwrite each other because synchronization replaces the whole shared list; use one editor at a time until conflict-safe synchronization is implemented. Old app/server versions do not understand position drawings and can lose or omit them when writing the drawing sheet. Update the phone app before using these tools across devices and avoid editing the same sheet with an older client.
