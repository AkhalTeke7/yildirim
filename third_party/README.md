# Third-party notices

Yildirim bundles the OpenCharts terminal as an offline web page
(`app/src/main/assets/opencharts/`, built from `web/opencharts/`). Two upstream
projects are distributed inside that bundle, and both must keep their notices.

## OpenCharts — MIT

- Source: <https://github.com/dylanpersonguy/OpenCharts>
- Version: 0.3.0, pinned at commit `d3fc63cc002e6e651801be6e952e7514e58fa5fe`
- Vendored as: `web/opencharts/vendor/dylanpersonguy-opencharts-0.3.0.tgz`
- Full text: [`third_party/OpenCharts-MIT.txt`](third_party/OpenCharts-MIT.txt)
- Upstream notice: [`third_party/OpenCharts-NOTICE.txt`](third_party/OpenCharts-NOTICE.txt)

OpenCharts is embedded unmodified except for the adapter in
`web/opencharts/src/` (data source, bridge, sizing CSS), which is this app's own
code. Re-vendoring instructions live in `web/opencharts/scripts/vendor-opencharts.sh`.

## TradingView Lightweight Charts™ — Apache-2.0

- Source: <https://github.com/tradingview/lightweight-charts>
- Version: 4.2.3 (a transitive dependency of OpenCharts)
- Full text: [`third_party/Lightweight-Charts-Apache-2.0.txt`](third_party/Lightweight-Charts-Apache-2.0.txt)

**Attribution stays on screen.** Lightweight Charts' licence requires the
TradingView attribution notice and link to remain visible in the app. Yildirim
never sets `attributionLogo: false`, never removes the logo link, and never
papers over it — doing so would put the whole distribution outside the licence.
The TradingView notice in `third_party/OpenCharts-NOTICE.txt` is shipped for the
same reason.

## TradingView market data

Prices and candles come from TradingView's own (undocumented) sockets —
`data.tradingview.com` and the widget socket — plus the scanner snapshot used as
a REST fallback. The data is not redistributed as a dataset and the app is not
affiliated with TradingView.
