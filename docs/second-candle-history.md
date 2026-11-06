# Locally collected second candles

The chart's second intervals are synthesized from live TradingView quote updates;
the server does not provide historical one-second candles. While a symbol is open
in a chart pane, the app subscribes to its quotes even on longer timeframes and
stores observed one-second OHLC buckets in the app-private `second-candles.db`.
The 1S, 5S and 10S views restore and aggregate those buckets on a background
thread when opened. No candles are invented for periods without quotes.

Buckets older than 24 hours are deleted for all symbols at app startup, at most a
minute after expiry while the app is running, and on incoming quotes. While the
process is stopped, cleanup runs next time the app starts. History can only be
collected while the relevant chart feed is connected; it cannot backfill periods
when the app/feed was stopped or disconnected.

The existing chart display and transport limit remains 5,000 candles per pane.
Thus the database can retain up to 24 hours, but the chart currently loads only
its requested latest 300–5,000 candles, not the full 24-hour window for 1S. A
paged history interface is needed to browse the entire retained period without
broadcasting tens of thousands of candles on every live update.
