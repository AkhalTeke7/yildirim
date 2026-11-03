# Order Blocks v5: user-derived confirmed-bar copy

`tools/tests/order-block-script/user-original.pine` is the user's supplied v5
source. The separately named bundled study
`app/src/main/assets/pine/smc_order_blocks_v5_confirmed.pine` is based on that
source, not on the retired v6 study. Installing the new asset creates its own
library entry **SMC Order Blocks v5 | Confirmed 15m**. If the library contains
an exact copy of the user-supplied v5 (apart from line endings or surrounding
whitespace), the library shows that saved entry instead of the bundled entry.
Other edited or unrelated scripts are never deduplicated by name. No user script
or chart snapshot is deleted or overwritten. An attachment with the exact user
source runs the corrected v5 asset instead; the original code remains visible
in the editor, and the indicator panel notes the execution substitution. If
its code is edited it is no longer automatically replaced. Existing input values
are mapped across known shifted input line numbers; the original settings are
retained. Multiple attachments of these exact known sources are presented as a
single indicator per symbol; their stored code and settings remain in Room. If
the user removes the displayed one, hidden duplicates are suppressed rather
than resurrected, and their snapshots are retained as backups. Re-adding the
indicator creates a new visible attachment. Different edited scripts are not
collapsed.

Use a **15-minute chart**; this engine does not implement `request.security`, so
it cannot compute 15-minute legs from another chart timeframe. Other intervals
show a switch-to-15m message instead. `Max Legs` is configurable from 1 to 15
(default 10, formerly 2). Explicitly saved values remain in force. This widens
the leg search without relaxing BOS, FVG, score, or side filters; it does not
guarantee a valid block. Leg/equilibrium lines are not drawn. The premium/discount zones
remain optional and off by default; the table is optional and on by default.

The modified copy calculates pivot/BOS updates and mitigation/invalidation from
confirmed candles. The feed has no definitive close flag. Both native and remote
execution conservatively mark the newest supplied candle unconfirmed until a
newer candle arrives; a stale last candle therefore remains excluded even when
its nominal interval has passed. Historical bars are treated as confirmed. This
policy also affects other Pine scripts using `barstate.isconfirmed`. The checked
source keeps the last 1,998 bar indices of pivots to stay inside its declared
2,000-bar series history. A long leg whose start falls outside this window is
not processed. Only the candle data actually loaded on the chart can be used. If there are no
valid blocks, too few candles, or the chart is not on 15 minutes, a diagnostic
is shown rather than implying that blocks were found. On other intervals the
indicator does not use separately fetched 15-minute data.

The user's filters are deliberately retained: minimum leg size, close-based
BOS, displacement, an FVG before or at BOS, neutral buffer and optional strict
side, minimum score, invalidation visibility and same-direction proximity
merge. Strict settings can legitimately result in no boxes. Default FX feed
volume may be zero; in that case the trend volume component contributes zero.
These rules are not an assurance that an OB is tradable or profitable.

## Important limitations of the supplied logic

The calculation is retrospective, not a no-lookahead trading signal. The leg's
extremes, midpoint and trend-strength score are computed from the complete leg
available at the time of rendering, including bars *after* an earlier BOS.
Pivots may be replaced by later extremes; the forming leg and derived OBs can
change after subsequent closed bars. A box positioned at its original candle
was not necessarily knowable there. This must not be used as an unbiased
historical signal/backtest. The original selects an opposite candle at or up to
five bars before the pullback extreme, not necessarily the final opposite
candle immediately before displacement. Sweep means a wick crossed the prior
swing; it does not require a reversal close. Merging preserves the highest
ranked member's status/score while expanding its bounds, so a merged box is not
a fresh independent lifecycle calculation for every constituent. Those choices
were not silently replaced with a different trading strategy.

The app interpreter now honours declared series history up to 5,000 bars,
supports `hour(timestamp, explicitTimezone)`, and warms up ATR over its full
period. Its Pine implementation remains a subset rather than TradingView's
engine. Future box coordinates use nominal chart interval; text is displayed
only where enough box space exists. Exchange-default timezones are unavailable.

## Verification

`bash tools/tests/run-pine-order-block.sh` executes the actual user-derived
study in the app interpreter with synthetic 15-minute bars. It checks both
sides, independent BOS/FVG/displacement/status/score calculations for raw
candidates, side and invalidation filters, leg count, unconfirmed-bar
isolation, missing signals, timeframe warning, 5,000 bars and absence of leg/EQ
lines. If the user-supplied EURUSD 2000 ZIP is locally present, it also runs a
15-minute aggregation from that file; this optional data is not part of Git.
`run-pine-order-block-engine.sh`, `run-pine-geometry.sh`,
`run-native-pine-box.sh`, and `chart-pine-ob-box.mjs` cover engine
prerequisites, future coordinates, native rendering stubs and mocked web
rendering respectively. `chart-pine-ob-browser.cjs desktop` and `mobile` run
against a Chromium canvas with fixture chart data. These do not establish parity
with TradingView, nor constitute an Android build, physical-device, live feed,
or trading test.

## Regression sample

On one 300-bar EURUSD window from the optional local sample, two legs produce no
boxes, while ten produce valid boxes with the same filters. This is a regression
fixture, not a claim about the user's current instrument or data. Exact-source
compatibility, saved input mapping, a single visible library/chart entry and
non-destructive duplicate suppression are tested with Room/Android stubs;
different edited scripts and stored duplicate snapshots are left untouched. Android build, real device, actual account data, and live feed were not
available for verification.
