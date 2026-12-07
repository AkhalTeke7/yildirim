# ⚡ Yildirim

<p align="center">English · <a href="./README.md">فارسی</a></p>

### An Android trading workspace for market monitoring, chart analysis, and trade journaling

<p align="center">
  <a href="https://github.com/AkhalTeke7/yildirim/releases">
    <img alt="Download releases" src="https://img.shields.io/badge/Android-Download%20APK-7B61FF?style=for-the-badge&amp;logo=android&amp;logoColor=white">
  </a>
  <img alt="Android 8+" src="https://img.shields.io/badge/Android-8%2B-3DDC84?style=for-the-badge&amp;logo=android&amp;logoColor=white">
  <img alt="Kotlin and Jetpack Compose" src="https://img.shields.io/badge/Kotlin-Jetpack%20Compose-7F52FF?style=for-the-badge&amp;logo=kotlin&amp;logoColor=white">
  <img alt="Up to 9 chart panels" src="https://img.shields.io/badge/Charts-Up%20to%209%20panels-21B8A6?style=for-the-badge">
</p>

<p align="center">
  <a href="https://github.com/AkhalTeke7/yildirim/releases">📦 Get the installable app from GitHub Releases</a>
</p>

## 🎬 Intro video

<p align="center">
  <img src="./docs/assets/intro.gif" alt="Animated preview of Yildirim's features" width="100%">
</p>

<p align="center"><sub>This GIF is a short highlight preview from the intro video. The full <a href="./intro.mp4">MP4 file</a> is also in the repository.</sub></p>

Yildirim brings core trading tools into one workspace: **live charts, conditional alerts, historical replay, a trade journal, a checklist, and desktop mode**. Review the market, replay ideas against historical data, and keep track of your trading — without juggling scattered tools or relying on promises of profit.

## 🎛️ Key features

### 📊 Live charts and multi-chart layouts

- Follow live prices and candles on the app's native chart; customize the chart appearance, candle colors, and layout.
- View **1, 2, 4, 6, or 9 charts** at once. Each panel can use its own symbol and timeframe.
- Choose common timeframes or use **1-, 5-, and 10-second** views.
- Draw trend lines, Fibonacci levels, channels, rectangles, measurements, and long/short positions. Group, edit, lock, and undo drawings.
- Configure built-in indicators and add custom scripts supported by the app's Pine features.

### 🔔 Conditional alerts with phone notifications

- Set a target price or combine confirmation conditions such as **MSS, FVG, iFVG, RSI**, and candlestick patterns.
- Get notified with an **alarm sound, vibration, and full-screen notification** when an alert triggers.
- Optionally send notifications through configured Telegram or Bale bots; triggered alerts remain available in the app's history.

### 🧪 Historical replay and manual backtesting

- Replay more than **100 instruments** across forex, metals, energy, indices, and crypto using Dukascopy one-minute data, from each instrument's earliest available date through the latest complete day.
- Forex-pair and metal histories start in **2003**; the available start date varies by instrument.
- Step through complete days candle by candle, simulate long or short trades with stops and targets, and send replay results to the journal.

> Replay is for **manual practice and review**. It does not run strategies automatically or place real orders.

### 📒 Trade journal and performance review

- Record trades, ideas, strategies, tags, notes, and chart images in a local journal.
- For eligible open trades, follow live prices until a stop or target is reached and automatically record the result and percentage P&L.
- Review performance with filters, a trading calendar, an equity chart, and strategy reports; send simulated replay trades straight to the journal.
- Keep notes and chart images with each trade, and import or export journal data as JSON.

### 🖥️ Desktop mode: your phone as the host

- Start desktop mode on your phone to serve the Yildirim dashboard in a browser.
- Connect from a laptop, tablet, or browser-equipped TV on the **same local network or Wi-Fi**. QR pairing makes connecting devices easier.
- Desktop mode is designed for local-network access; it is not cloud hosting or automatic access from anywhere on the internet.

### ✅ Checklist and market sessions

- Complete a personal pre-trade checklist and keep your trading plan organized.
- See the main market sessions in your local timezone and spot session overlaps.

### 🗞️ Economic calendar and helpful tools

- Follow economic events with impact and country filters.
- The optional AI console includes built-in and custom skills. Add a provider key for online models, or use the offline demo channel without a key.
- Themes, responsive layouts, and subtle animations make the different workspaces easier to navigate.

## 📦 Get a released version

Installable Android packages and release notes are published on **[GitHub Releases](https://github.com/AkhalTeke7/yildirim/releases)**. If no release is listed yet, the APK will appear there when a version is published.

- **Minimum Android version:** Android 8.0 (API 26)
- **Internet required for:** live prices and historical data.

## 📜 License

Copyright notice: **Akhal Teke**. This project is licensed under the **GNU General Public License v3.0 only (`GPL-3.0-only`)**. See [LICENSE](./LICENSE) for the full terms. Third-party components, fonts, and assets may have separate licenses.

## 🔐 Privacy and important notes

- Alerts, settings, and journal data are stored in the app's private storage on the device; these features do not require an account or a dedicated backend.
- Live prices, the economic calendar, and historical data depend on an internet connection and the availability of their data providers.
- **1-, 5-, and 10-second candles** are built from live ticks collected while the chart feed is connected; second-level history is not downloaded in advance.
- Historical replay coverage varies by instrument and provider; some dates may have no available data.

> Yildirim is a tool for analysis and trade tracking, not investment advice. Financial markets involve risk, and past results do not guarantee future returns.
