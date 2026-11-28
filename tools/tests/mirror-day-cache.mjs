/**
 * The edge cache in `tools/mirror/worker.js`, executed.
 *
 * The Worker is the only piece of this repository that a trader is expected to
 * deploy themselves, and what it must never do is become a second source of
 * candles. So this test stubs the network and asserts, from outside:
 *
 *   1. only a Dukascopy day path is served — everything else 404s *before* a
 *      subrequest is made, so it cannot be used as an open proxy;
 *   2. the path is forwarded byte for byte to `datafeed.dukascopy.com`, with the
 *      provider's own zero-based month, and the response body is passed through
 *      untouched (a cache that rewrites is a provider);
 *   3. a closed UTC day is cached for a year, the trailing days are not;
 *   4. a 404 from the provider stays a 404 — the app reads that as "no file for
 *      this day", never as an error, and a cache that turned it into 200 with an
 *      empty body would be inventing bars.
 *
 * Run with
 *   node --experimental-default-type=module tools/tests/mirror-day-cache.mjs
 */
import assert from 'node:assert/strict';
import worker, { parseDayPath, cacheTtl } from '../mirror/worker.js';

const DAY_MS = 86_400_000;

/* ------------------------------------------------------- 1. path validation */
const asked = [];
function stubFetch(reply = () => new Response(new Uint8Array([0x5d, 0, 0, 0]), { status: 200 })) {
  asked.length = 0;
  globalThis.fetch = async (url, init) => {
    asked.push({ url: String(url), init });
    return reply(String(url), init);
  };
}

stubFetch();
for (const pathname of [
  '/',
  '/datafeed',
  '/datafeed/EURUSD/2016/03/15/BID_ticks.bi5',
  '/datafeed/EURUSD/2016/03/15/ASK_candles_min_1.csv',
  '/datafeed/EURUSD/2016/3/15/BID_candles_min_1.bi5',
  '/admin',
]) {
  const response = await worker.fetch(new Request(`https://feed.example${pathname}`));
  assert.equal(response.status, 404, `${pathname} must not be served`);
}
assert.equal(asked.length, 0, 'a rejected path must not reach the provider');

const post = await worker.fetch(new Request('https://feed.example/datafeed/EURUSD/2016/03/15/BID_candles_min_1.bi5', { method: 'POST' }));
assert.equal(post.status, 405, 'only GET and HEAD are proxied');
assert.equal(asked.length, 0, 'a POST must not reach the provider');

/* ------------------------------------------- 2. forwarded verbatim, unchanged */
stubFetch();
const original = new Uint8Array([0x5d, 0x00, 0x00, 0x10, 0x00, 0xde, 0xad, 0xbe, 0xef]);
stubFetch(() => new Response(original, { status: 200, headers: { 'content-type': 'application/octet-stream' } }));
// 2016-03-15 is written by the app as year 2016, month 02 (zero-based), day 15.
const served = await worker.fetch(new Request('https://feed.example/datafeed/EURUSD/2016/02/15/BID_candles_min_1.bi5'));
assert.equal(served.status, 200);
assert.equal(asked.length, 1, 'one request, one subrequest');
assert.equal(asked[0].url,
  'https://datafeed.dukascopy.com/datafeed/EURUSD/2016/02/15/BID_candles_min_1.bi5',
  'the provider path is forwarded unchanged, zero-based month and all');
assert.deepEqual(new Uint8Array(await served.arrayBuffer()), original,
  'the body is the provider bytes, not a re-encoding');
assert.equal(served.headers.get('x-feed-mirror'), 'dukascopy-day');
assert.equal(asked[0].init.cf.cacheEverything, true, 'the edge must actually cache the day');

/* -------------------------------------------------- 3. a closed day is final */
const now = Date.UTC(2026, 10, 28, 12, 0, 0);
assert.equal(cacheTtl(Date.UTC(2016, 2, 15), now), 31_536_000, 'a closed day is cached for a year');
assert.equal(cacheTtl(now - 1 * DAY_MS, now), 300, 'yesterday may still change: five minutes');
assert.equal(cacheTtl(now, now), 300, 'today may still change: five minutes');
assert.equal(cacheTtl(now - 3 * DAY_MS, now), 31_536_000, 'three days back is closed');
assert.deepEqual(parseDayPath('/datafeed/XAUUSD/2026/10/27/BID_candles_min_1.bi5'),
  { symbol: 'XAUUSD', year: 2026, month: 10, day: 27 });
assert.equal(parseDayPath('/datafeed/EURUSD/2016/12/15/BID_candles_min_1.bi5'), null,
  'month 12 does not exist in the zero-based path');

/* ------------------------------------ 4. "no file for this day" stays a 404 */
stubFetch(() => new Response('Not Found', { status: 404 }));
const missing = await worker.fetch(new Request('https://feed.example/datafeed/EURUSD/2016/02/13/BID_candles_min_1.bi5'));
assert.equal(missing.status, 404, 'a weekend or holiday is still a 404, never an empty 200');
assert.equal(await missing.text(), 'Not Found');

/* ------------------------------------- 5. the cron warms what it was given */
stubFetch();
await worker.scheduled({}, { WARM_SYMBOLS: 'XAUUSD,eurusd, not a symbol' });
assert.equal(asked.length, 10, 'two symbols × five trailing days');
assert(asked.every(({ url }) => url.startsWith('https://datafeed.dukascopy.com/datafeed/')),
  'warm-up asks the provider, never itself');
assert(asked.some(({ url }) => url.includes('/XAUUSD/')) && asked.some(({ url }) => url.includes('/EURUSD/')),
  'the warm list is uppercased, not dropped');
assert(asked.every(({ init }) => init.cf.cacheEverything === true), 'warm-up fills the same cache');

stubFetch();
await worker.scheduled({}, {});
assert.equal(asked.length, 0, 'no warm list, no requests');

console.log('OK — the mirror serves only day files, forwards them unchanged, and keeps no verdict of its own');
