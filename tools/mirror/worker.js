/*
 * Dukascopy day files, cached at the Cloudflare edge.
 *
 * The phone asks this Worker for the provider's own path —
 *
 *   /datafeed/EURUSD/2016/03/15/BID_candles_min_1.bi5
 *
 * — and nothing else. It is a cache in front of `datafeed.dukascopy.com`, not a
 * second source: the path is forwarded unchanged and the bytes are the provider's
 * own, so the app's parser, its days and its "already saved?" answers cannot tell
 * the difference. Anything that is not a day file answers 404, so the Worker is
 * never an open proxy.
 *
 * Why it is faster than calling the provider from the phone:
 *
 *   1. distance — the phone's round trip to the nearest Cloudflare PoP is a few
 *      milliseconds where the round trip to the provider is tens, and with six
 *      days in flight that difference is paid six times per batch;
 *   2. reuse — a closed UTC day never changes, so it is cached for a year at the
 *      edge and served to every device and every reinstall without touching the
 *      provider at all;
 *   3. freshness — only the last two UTC days may still change, so only those
 *      carry a short TTL.
 *
 * The free Workers plan is 100,000 requests a day, far more than a phone's whole
 * archive (2003→now is ~5,900 days, once per install).
 */

const ORIGIN = 'https://datafeed.dukascopy.com';

/** `/datafeed/CODE/YYYY/MM/DD/{BID,ASK}_candles_min_1.bi5` — the only shape served. */
const DAY_FILE = /^\/datafeed\/([A-Za-z0-9._]{2,20})\/(\d{4})\/(\d{2})\/(\d{2})\/(?:BID|ASK)_candles_min_1\.bi5$/;

const USER_AGENT =
  'Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0 Safari/537.36';

const ONE_YEAR = 31_536_000;
const TRAILING = 300;
const DAY_MS = 86_400_000;

/**
 * The day a path names, or null when the path is not a day file.
 *
 * `MM` is the provider's zero-based month in the file path; this Worker forwards
 * paths verbatim, so it only checks the shape and the number ranges.
 */
export function parseDayPath(pathname) {
  const match = DAY_FILE.exec(pathname);
  if (!match) return null;
  const year = Number(match[2]);
  const month = Number(match[3]);
  const day = Number(match[4]);
  if (month < 0 || month > 11 || day < 0 || day > 31) return null;
  return { symbol: match[1], year, month, day };
}

/**
 * How long the edge may keep a response.
 *
 * A UTC day that ended more than two days ago is final — the provider never
 * rewrites it — so it is cached for a year. The trailing days are still being
 * written, so they are re-checked every five minutes.
 */
export function cacheTtl(dayUtcMidnight, now = Date.now()) {
  const today = Math.floor(now / DAY_MS) * DAY_MS;
  return today - dayUtcMidnight <= 2 * DAY_MS ? TRAILING : ONE_YEAR;
}

function originResponse(pathname, dayUtcMidnight, method, now = Date.now()) {
  const ttl = cacheTtl(dayUtcMidnight, now);
  return fetch(ORIGIN + pathname, {
    method,
    headers: { 'user-agent': USER_AGENT, accept: '*/*' },
    cf: {
      cacheEverything: true,
      cacheKey: ORIGIN + pathname,
      cacheTtl: ttl,
      cacheTtlByStatus: { '200-299': ttl, '404-410': 86_400, '429': 0, '500-599': 0 },
    },
  });
}

export default {
  async fetch(request) {
    if (request.method !== 'GET' && request.method !== 'HEAD') {
      return new Response('only GET and HEAD', { status: 405 });
    }
    const { pathname } = new URL(request.url);
    const day = parseDayPath(pathname);
    if (!day) return new Response('not a Dukascopy day file', { status: 404 });

    const dayUtcMidnight = Date.UTC(day.year, day.month, day.day);
    const response = await originResponse(pathname, dayUtcMidnight, request.method);
    const out = new Response(response.body, response);
    out.headers.set('x-feed-mirror', 'dukascopy-day');
    out.headers.set('cache-control', `public, max-age=${cacheTtl(dayUtcMidnight)}`);
    return out;
  },

  /**
   * Optional warm-up of the trailing days the replay prompt asks for most.
   *
   * Set `WARM_SYMBOLS` to a comma-separated list (`XAUUSD,EURUSD,…`) in
   * `wrangler.toml` and the cron keeps those days in the edge cache, so the
   * prompt's newest days are a cache hit instead of a cold fetch.
   */
  async scheduled(event, env) {
    const symbols = String(env?.WARM_SYMBOLS ?? '')
      .split(',')
      .map((s) => s.trim().toUpperCase())
      .filter((s) => /^[A-Z0-9._]{2,20}$/.test(s));
    if (!symbols.length) return;

    const now = Date.now();
    const today = Math.floor(now / DAY_MS) * DAY_MS;
    const jobs = [];
    for (const symbol of symbols) {
      for (let back = 1; back <= 5; back += 1) {
        const at = new Date(today - back * DAY_MS);
        const month = String(at.getUTCMonth()).padStart(2, '0');
        const day = String(at.getUTCDate()).padStart(2, '0');
        const pathname = `/datafeed/${symbol}/${at.getUTCFullYear()}/${month}/${day}/BID_candles_min_1.bi5`;
        jobs.push(
          originResponse(pathname, today - back * DAY_MS, 'GET', now).catch(() => undefined),
        );
      }
    }
    await Promise.all(jobs);
  },
};
