# Price-Alert Dossier — Fully Local Native Android App (Kotlin)

A native Jetpack Compose rebuild of the Price-Alert experience that runs
**entirely on the phone — no Cloudflare Worker, no server, no Firebase**. It
keeps the same "dossier" design language, fonts and animations, and talks
directly to the public upstreams the website used behind its proxy.

> راهنمای فارسی: [README.fa.md](./README.fa.md)

## Where each feature runs now

| Feature | Website (Cloudflare) | This app (on-device) |
| --- | --- | --- |
| Live prices | Worker → TradingView | Direct TradingView widgetdata WebSocket; scanner snapshot is a manual fallback |
| Economic calendar | Worker proxy | Direct call to `chartevents-reuters.tradingview.com`, dispatched on IO |
| Alerts | Durable Object | Local Room database + per-tick WebSocket evaluation |
| Alarm | FCM push | Local looping alarm, vibration, full-screen notification |
| AI keys | Stored server-side | App-private DataStore on the phone |
| AI chat | Proxied `/api/ai/chat` | Direct provider calls from the device |
| Journal | Browser localStorage | Local Room database |

## Screens

- **Markets** — one chart at a time, with a market selector covering 47 Forex,
  crypto, metals, and index symbols. Live quotes come from TradingView's internal,
  undocumented quote WebSocket; the scanner snapshot is a manual fallback and
  reports errors without blocking the UI. This protocol may change without notice;
  TradingView does not expose a supported public data API. The selected chart has
  the website's **Draw alert line** overlay: drag or tap a horizontal line to set
  a target, with a synced numeric field, channel, and note.
- **Alert** — full local CRUD, Persian/Arabic digit normalization, 500-character
  note counter, Phone/Telegram/Bale channels, triggered history, and test alarm.
  On a crossing the app renders a chart image from recent live quotes with the
  target line: Phone shows it on the alarm screen/expanded notification, while
  Telegram and Bale receive it as a photo captioned with the alert details.
- **AI Console + local tools** — the model can issue fenced `tool` calls to read
  on-device data: live prices, pending alerts, triggered history, journal summary
  and the weekly calendar. A `draft_alert` call renders a confirmation card; the
  alert is only saved when you press Save — the AI can never create one itself.
- **Journal** — native Room-backed trade dossiers following the website Journal's
  fields and local-only workflow: pair, date, Long/Short, WIN/LOSS/BE, multiple
  strategies, USD PnL, tags, notes, and up to three chart images with captions.
  Includes pair/outcome/strategy/search filters; Overview, Strategy Lab, and
  Calendar & Equity analysis; and JSON v2 import/export. Imports merge strategy
  names and add only unseen trade IDs. Export embeds compressed JPEG data URLs for
  local images; imported data URLs are stored in app-private files.
- **News** — weekly economic calendar with importance and country filters.
- **AI Console** — six built-in skills plus custom skills, real SSE streaming
  (OpenAI-compatible, Anthropic, Gemini), ambient animated backdrop, animated
  hero, per-skill local history, and an offline Demo channel.
- **Settings** — night/day/dawn themes, Telegram and Bale bot credentials,
  bot-message tests, alarm test, and AI provider key management.

## API keys

Keys are entered in **Settings → AI provider keys** and stored in app-private
DataStore. They are sent only to the provider's own API — there is no middleman.
Use **Test** to validate a key and **Use in chat** to activate the provider. The
built-in Demo channel works without any key or network.

## Local alert engine

While enabled alerts exist and the foreground monitoring service is running,
the engine evaluates each incoming TradingView quote tick; there is no polling
interval. On a crossing it writes a triggered event, removes the alert, and
sends a Telegram/Bale notification when configured. A failed bot delivery falls
back to the local looping alarm, vibration, and full-screen STOP activity.
TradingView's quote protocol is undocumented, so real-world availability must
be verified on the target device and network.

## Build

Android Studio Hedgehog+ and JDK 17. `minSdk 26`, `targetSdk 34`.

```bash
./gradlew assembleDebug
```

No backend, no Firebase, no `google-services.json` required.
