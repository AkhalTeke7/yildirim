# Long and Short Position drawings

These are chart annotations, not broker orders. They do not place trades, calculate contract size or account-currency P&L, include commissions/slippage, or create alerts.

## Interaction

Select **Long Position** or **Short Position** in the drawing tools. Drag from entry to a second point or use two taps/clicks. The first point fixes entry and start time; the second determines width and the initial distance from entry. Target and stop initially have equal absolute distance (if the second point has the same price, the default distance is 5% of the current price viewport). If both time points coincide, placement uses ten bars of width. The direction of the tool determines which side of entry the target and stop belong to, regardless of drag direction.

The green area is the target/reward side and red is the stop/risk side. Labels show entry, target, stop and `R:R`, calculated as `abs(target - entry) / abs(entry - stop)` in price units. This is not a realized or monetary return. Select the drawing to drag its target, stop, entry (moving all three price levels together), or either time endpoint. A body drag moves the complete position in time and price. **Edit position levels** in the selection toolbar allows precise numeric entry, target and stop; invalid or non-finite values are rejected. Long requires stop < entry < target; short requires target < entry < stop. Crossing a handle over entry clamps it to its permitted side. Position locking blocks all geometry/level edits and deletion but still permits appearance and note changes.

The drawings participate in selection, copy, groups, group resize, undo/redo, locking, notes and deletion. Group bounds and resize include the stop. Data is anchored in time and price, not pixels, and stored per symbol across timeframes. The shared API and Android DataStore carry `tool`, `t1/t2`, entry (`p1`), target (`p2`), `stopPrice`, style, lock and group. Invalid position prices are rejected by the current server. The same 400 shared drawing cap and whole-list synchronization limitations apply.

## Verification and limitations

`chart-position.mjs` tests price constraints, both directions, creation, target handles, exact values, locking, cancellation, group resizing, history and canvas labels. The Chromium mocked-API test creates both positions on desktop and mobile emulation, tests numeric validation and reloading. Kotlin/JVM tests compile the production model, JSON codec, geometry, groups and an extracted native placement builder. They do not compile the Android/Compose application or test a real device, real HTTP service or live synchronization.

As with other drawings, concurrent editors can overwrite each other because synchronization replaces the whole shared list; use one editor at a time until conflict-safe synchronization is implemented. Old app/server versions do not understand position drawings and can lose or omit them when writing the drawing sheet. Update the phone app before using these tools across devices and avoid editing the same sheet with an older client.
