# Historical data and backtesting: groundwork (not yet integrated)

The existing TradingView connection, chart and live alerts remain unchanged. The historical chart, seamless history paging, replay controls and simulated trading UI do **not** exist yet. The code added so far is isolated preparation/simulation groundwork, not a usable backtest feature or a replacement for the live feed.

## Source and constraints

HistData's M1 prices are **bid** OHLC, with fixed EST (UTC−05:00, no daylight saving) timestamps and no actual aggregate forex volume. It does not guarantee the data; data gaps and differences from TradingView providers must be visible, not interpolated away. The raw M1 files cannot give tick ordering, actual ask, or spread. TradingView data must take precedence in any overlap and a future chart must clearly mark the historical source and boundary. Mapping between providers does not imply identical quotes. Source: https://www.histdata.com/f-a-q/ and https://www.histdata.com/f-a-q/data-files-detailed-specification/.

The app's 28 forex pairs and XAUUSD are accepted by the preparer. HistData also lists NSX/USD and SPX/USD but their relation to the current OANDA index feeds must be verified before mapping. Its published catalog does not list the app's crypto markets; do not invent their history or silently map them to a different instrument. Source: https://www.histdata.com/download-free-forex-data/?/ninjatrader/1-minute-bar-quotes . Starting dates vary by symbol. Availability, gaps and endpoint must be checked against actual files, not assumed from a catalog entry.

The environment cannot download archives from HistData. No complete dataset is included in the repository or APK. A public 66-symbol archive for 2000–2024 reports 3 GB **compressed**; the actual size of the requested subset and of any device-ready database is not yet measured (https://github.com/philipperemy/FX-1-Minute-Data). Do not commit large datasets to Git. Distribution rights and an actual data delivery mechanism need verification before bundling. In particular, the current script does not create a shipping-ready package or install data on the phone.

## Preparing an offline M1 database

After separately obtaining files with appropriate rights, run for example:

```sh
python3 tools/histdata/prepare_history.py --output /outside/git/history.sqlite /path/to/HISTDATA_COM_NT_EURUSD_M1_2025.zip /path/to/DAT_ASCII_EURUSD_M1_2000.csv
python3 tools/tests/histdata-prepare.py
```

The preparer streams the official NinjaTrader/Generic ASCII M1 CSV layout from ZIP or CSV, checks filenames/periods/strict ordering/finite valid OHLC, converts fixed UTC−5 to UTC epoch milliseconds, records source metadata, and inserts keyed rows. Identical duplicate bars are idempotent; conflicting duplicates fail the current file and roll it back. A failure preserves earlier completed files. The program reports the actual range and row count but does **not** certify completeness or inspect HistData status reports. Keep the output and original files outside Git. This SQLite schema is preliminary and no Android history reader uses it yet.

## Trading simulation primitives

`backtest/SimulatedPosition.kt` is a pure tested building block only: a position opens at an already revealed bar's close, uses a user-specified fixed spread and per-side fee, checks future closed bid bars, and settles gaps at the bar open. If target and stop both occur inside the same bar, the conservative stop is assumed first; actual tick order is unknowable. Longs enter at bid plus spread and exit at bid; shorts enter at bid and exit at bid plus spread. Quantity is in base units and profit/loss and fees are in the quote currency, with no conversion to account currency. This is neither an exchange fill nor an automated strategy engine. The eventual product still needs replay control, isolation from live alerts, persistence, result reporting and an Android and web interface. Changing timeframe in replay must not reveal future bars or reuse complete higher-timeframe bars that include the future.
