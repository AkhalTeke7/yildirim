# Drawing tools: architecture and Phase 1 audit

## Existing architecture and contract

- Both charts are custom canvases: `remote/js/chart.js` in the browser and the Compose `PriceChart` in Android. Neither uses, embeds, or copies the TradingView chart library. Price/time coordinates are transformed using the same viewport that paints candles, with geometry re-evaluated on pan, zoom, resize, and new bars.
- The persisted native model is `ChartDrawing` in `ChartStyle.kt`: ID, tool, two time/price points, note, and optional stroke/fill style. Times are UTC milliseconds; prices are numeric. It does not yet implement the proposed full schema (visibility, locking, groups, creation/update timestamps and a separate originating timeframe).
- `ChartDrawings.key` stores one sheet per instrument (`symbol|*`). Drawings intentionally remain visible across timeframes: they retain their timestamps/prices, while their pixel positions are recalculated against the active bars. Weekends/feed gaps are interpolated between actual bars; outside the loaded history positions are extrapolated by the selected interval. A timeframe is therefore not an isolation boundary.
- Android persists the drawing JSON through a DataStore transaction. The dashboard stores a browser-local copy and queues a debounced HTTP PUT; the shared tools are trend, horizontal, vertical, rectangle, long position and short position. Existing browser-only tools and older native tools remain in place, not newly introduced phases.
- The current PUT replaces all shared drawings for that symbol. Serializing browser requests avoids reordering within a tab, but does **not** prevent simultaneous edits from a phone or another tab from overwriting one another. Until an atomic revision/merge protocol and conflict UI are implemented and tested, use only one editor at a time. Old local pending queues also need a safe migration strategy. Local-only drawing types are not cross-device synced.

## Changes in this work

- Web data-space edits and bounded history are separate pure modules. Rectangle selection exposes four corners and four edge handles; moving an edge changes just its corresponding time or price. Canvas supports drag or first-click/second-click with a preview, cancellation, deletion, Ctrl/Cmd+Z, Ctrl/Cmd+Y and Ctrl/Cmd+Shift+Z. History is discarded on symbol switch or a differing server update; a semantically equivalent server echo does not erase it.
- Android uses matching data-space edge/corner math, fractional time interpolation (including the empty space beyond the bars), two-tap or drag placement, and per-symbol bounded undo/redo. A DataStore transaction checks the last expected state before using an undo snapshot; if another editor changed the data, it clears stale history instead of reverting that edit. Completed touch placement still turns the drawing tool off.
- The web drawing menu groups the existing tools, and the Android chart has undo/redo actions. Existing advanced tools are retained for compatibility; grouping and multi-selection have not been implemented. Locking and duplication were added in subsequent work (see `drawing-phase2.md`).

## Verification and release blockers

Pure JVM tests exercise the actual native editing, interpolation and history modules with stand-in models; source-extraction tests exercise the native edit gesture. JS tests cover geometry, selection, eight handles, two-click placement, history, deletion, and symbol/remote history invalidation. Mocked Chromium runs cover desktop and mobile touch placement, the inspector and fullscreen behavior. These are not a live feed, DataStore/HTTP end-to-end test, Android build, or device test.

**Phase 1 is not yet release-verified:** Android SDK/build/device testing is unavailable here, and the concurrent whole-list PUT issue above is unresolved. Before signing off, implement and test conflict-safe web/phone sync including offline/retry/migration cases, build/install Android, and exercise touch gestures, drawing persistence and timeframe changes on a device. The user subsequently requested work on the next phase; those blockers still apply.
