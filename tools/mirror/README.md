# An edge cache in front of Dukascopy

The replay download asks the provider for one file per instrument-day
(`/datafeed/EURUSD/2016/02/15/BID_candles_min_1.bi5`). Each file is ~20 KB and is
served in milliseconds, so what a download actually costs is the **waiting**: one
round trip per file, and with six days in flight (the phone's default) a month is
four waits and the whole 2003→now archive is ~5,900 files.

This Worker does not change the protocol, the paths or the bytes. It puts
Cloudflare's edge in front of the provider, which helps in three ways:

| | before | with the Worker |
|---|---|---|
| distance per request | phone → provider (tens of ms) | phone → nearest Cloudflare PoP (a few ms) + PoP → provider (a few ms) |
| a closed day | fetched again by every device and every reinstall | cached at the edge for a year, shared by all of them |
| the last two days | same file, changed under a cache | re-checked every five minutes |

Nothing about the candles becomes different: the Worker forwards the provider's
path unchanged and returns the provider's bytes. A 404 stays a 404 (the app reads
that as "no file for this weekend/holiday", never as an error), and anything that
is not a day path is refused **before** a subrequest is made, so it is not an open
proxy. `tools/tests/mirror-day-cache.mjs` runs the Worker against a stubbed network
and asserts exactly that.

## Deploy

```bash
cd tools/mirror
npx wrangler deploy
```

Cloudflare prints a URL like `https://dukascopy-feed.<account>.workers.dev`.
A custom domain (`wrangler.toml` → `routes`) is more reliable than `*.workers.dev`
on some networks, the same note the admin Worker carries.

### Optional: keep the trailing days warm

Set `WARM_SYMBOLS` in `wrangler.toml` (`"XAUUSD,EURUSD,GBPUSD,USDJPY"`) and
uncomment the `[triggers]` block. The cron re-fetches the last five days of those
symbols every six hours, so the prompt's newest dates — the ones a replay actually
asks for — are a cache hit instead of a cold fetch. Four symbols cost 20
subrequests per run; leave it empty and nothing is scheduled at all.

## Point the app at it

One line, in `DukascopyProtocol` (the seam already exists — it only swaps the
origin, never the path):

```kotlin
@Volatile
var mirrorFeed: String? = null   // "https://dukascopy-feed.acct.workers.dev"
```

Both the phone's replay prompt and the dashboard's download route go through
`DukascopyDownload(feed = DukascopyProtocol.feed)`, so one line moves every
surface. Anything that is not `https://` is ignored and the provider is used, so a
typo fails over instead of breaking downloads.

## What this cannot do

* **The first fetch is still a fetch.** The archive is ~5,900 files; the edge
  cannot pre-warm twenty-three years for every symbol on the free plan. What it
  removes is the repeated cost (second device, reinstall, retry) and the distance
  on every request.
* **It is a cache, not a source.** If the provider stops serving a day, the Worker
  serves the same 404. Nothing here invents bars.
* **Redistribution.** Caching files a user asked for is not the same as
  republishing a dataset; keep the Worker private to your own devices, which is
  also what the free plan's terms expect of an origin-fronting proxy.

## The next step, if the first backfill still feels slow

One file per *month* instead of one per day: a Worker + R2 bucket holding
`/months/EURUSD/201603.ndjson.gz` (~60–90 KB gzipped, ~22× fewer requests, one
round trip per month, and it can be built once from these same files by a cron).
That is a change to the app's protocol — a second reader next to
`decodeDay()` — so it is a separate decision, not a caching tweak.
