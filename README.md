# Price-Alert Dossier — Fully Local Native Android App (Kotlin)

A native Jetpack Compose rebuild of the Price-Alert experience that runs
**entirely on the phone — no Cloudflare Worker, no server, no Firebase**. It
keeps the same "dossier" design language, fonts and animations, and talks
directly to the public upstreams the website used behind its proxy.

> راهنمای فارسی: [README.fa.md](./README.fa.md)

## Where each feature runs now

| Feature | Website (Cloudflare) | This app (on-device) |
| --- | --- | --- |
| Live prices | Worker → TradingView | TradingView scanner snapshots plus an on-device foreground WebSocket quote monitor for enabled alerts (TradingView's internal, undocumented quote protocol) |
| Economic calendar | Worker proxy | Direct call to `chartevents-reuters.tradingview.com` |
| Alerts | Durable Object | Local Room database + WorkManager |
| Alarm | FCM push | Local looping alarm, vibration, full-screen notification |
| AI keys | Stored server-side | App-private DataStore on the phone |
| AI chat | Proxied `/api/ai/chat` | Direct provider calls from the device |
| Journal | Browser localStorage | Local Room database |

## Screens

- **Markets** — TradingView scanner snapshots for six symbols, 10-second refresh,
  up/down flash and sparklines. Whenever any alert is enabled, a foreground service
  subscribes all six markets to TradingView's internal quote WebSocket; the existing
  WorkManager scanner remains as a fallback. This quote protocol is undocumented and
  may change without notice; the public widget does not expose a supported data API.
  Each card has the website's **Draw alert line** overlay: drag or tap a horizontal
  line on the chart and the target price is read from the line position (the same
  `rangePct` mapping as main.html), with a synced numeric field, channel and note.
- **Alert** — full local CRUD, Persian/Arabic digit normalization, 500-character
  note counter, Phone/Telegram/Bale channels, triggered history, test alarm.
- **AI Console + local tools** — the model can issue fenced `tool` calls to read
  on-device data: live prices, pending alerts, triggered history, journal summary
  and the weekly calendar. A `draft_alert` call renders a confirmation card; the
  alert is only saved when you press Save — the AI can never create one itself.
- **Journal** — on-device ledger with win-rate / P/L stats, compressed images,
  JSON export/import.
- **News** — weekly economic calendar with importance and country filters.
- **AI Console** — six built-in skills plus custom skills, real SSE streaming
  (OpenAI-compatible, Anthropic, Gemini), ambient animated backdrop, animated
  hero, per-skill local history, and an offline Demo channel.
- **Settings** — night/day/dawn themes, alert check interval, alarm test,
  provider key management.

## API keys

Keys are entered in **Settings → AI provider keys** and stored in app-private
DataStore. They are sent only to the provider's own API — there is no middleman.
Use **Test** to validate a key and **Use in chat** to activate the provider. The
built-in Demo channel works without any key or network.

## Local alert engine

A WorkManager periodic job (15–180 minutes, configurable) fetches the scanner
feed and applies the same crossing rule as the website. On a crossing it writes
a triggered event, removes the alert, and plays a looping system alarm with
vibration and a full-screen STOP activity. The schedule is re-armed after reboot.

## Build

Android Studio Hedgehog+ and JDK 17. `minSdk 26`, `targetSdk 34`.

```bash
./gradlew assembleDebug
```

No backend, no Firebase, no `google-services.json` required.
