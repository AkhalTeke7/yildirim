# Order Blocks v5: user-derived confirmed-bar copy

`tools/tests/order-block-script/user-original.pine` is the user's supplied v5
source. The separately named bundled study
`app/src/main/assets/pine/smc_order_blocks_v5_confirmed.pine` is based on that
source, not on the retired v6 study. Installing the new asset creates its own
library entry **SMC Order Blocks v5 | Confirmed 15m**. It does not replace a
user's library script or existing chart attachment snapshot. On the chart,
hide/remove the old attachment and explicitly attach the new study. Original
settings are not migrated into the separate copy.

Use a **15-minute chart**; this engine does not implement `request.security`, so
it cannot compute 15-minute legs from another chart timeframe. Other intervals
show a switch-to-15m message instead. `Max Legs` is configurable from 1 to 15
(default 2). Leg/equilibrium lines are not drawn. The premium/discount zones
remain optional and off by default; the table is optional and on by default.

The modified copy calculates pivot/BOS updates and mitigation/invalidation from
confirmed candles. The feed has no definitive close flag. Both native and remote
execution conservatively mark the newest supplied candle unconfirmed until a
newer candle arrives; a stale last candle therefore remains excluded even when
its nominal interval has passed. Historical bars are treated as confirmed. This
policy also affects other Pine scripts using `barstate.isconfirmed`. The checked
source keeps the last 1,998 bar indices of pivots to stay inside its declared
2,000-bar series history. A long leg whose start falls outside this window is
not processed. Only the candle data actually loaded on the chart can be used.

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
