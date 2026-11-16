/**
 * Run: node --experimental-default-type=module tools/tests/replay-bucket-integrity.mjs
 *
 * Replay candles at 2m and 5m had holes that 1m did not.
 *
 * The server built each displayed candle from `range(after, bucketEnd)`, where
 * `after` was the cursor — the last bar it had served. That only equals the
 * bucket start when the cursor happens to sit on a boundary. Switch timeframe
 * mid-replay, or resume from a saved cursor, and the cursor is somewhere inside
 * the bucket: the first chunk then contained only the *remainder* of it.
 *
 * The client aggregates whatever M1 bars it receives into one candle labelled
 * with the bucket start, so a 2-of-5 bucket became a candle whose high and low
 * were wrong, and the five minutes that never arrived showed as a gap. 1m was
 * unaffected because at 1m every bucket is a single minute — there is no
 * remainder to lose. That is exactly why the report says "1m has gaps, and 2m
 * to 5m are the same".
 *
 * The rule: a displayed candle is a whole bucket, always.
 */
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { fileURLToPath } from 'node:url';
import { dirname, join } from 'node:path';

import { aggregateHistory } from '../../app/src/main/assets/remote/js/historical-simulation.js';
import {
  bucketStart, bucketEnd, MINUTE_MS, OFFSET_MS, SUPPORTED_MINUTES,
} from '../../app/src/main/assets/remote/js/replay-timeframes.js';

const root = join(dirname(fileURLToPath(import.meta.url)), '..', '..');
const read = (rel) => readFileSync(join(root, rel), 'utf8');

let pass = 0;
const ok = (cond, name) => {
  if (!cond) throw new Error('FAIL ' + name);
  pass++;
  console.log('PASS ' + name);
};

/** A bar at an absolute minute index from an offset-aligned base. */
const BASE = 1_704_103_200_000 - ((1_704_103_200_000 - OFFSET_MS) % (60 * MINUTE_MS));
const bar = (minute) => ({
  t: BASE + minute * MINUTE_MS, o: 100, h: 101, l: 99, c: 100, v: 1,
});

/* -------------------------------------- the server's window arithmetic */

// Mirrors the fixed Kotlin: from = min(cursor, bucketStart - 1m), until = bucketEnd.
function serve(cursorMinute, minutes) {
  const next = bar(cursorMinute + 1);
  const opens = bucketStart(next.t, minutes);
  const from = Math.min(bar(cursorMinute).t, opens - MINUTE_MS);
  const until = bucketEnd(next.t, minutes);
  const served = [];
  for (let t = from + MINUTE_MS; t < until; t += MINUTE_MS) served.push((t - BASE) / MINUTE_MS);
  return { served, opens: (opens - BASE) / MINUTE_MS, until: (until - BASE) / MINUTE_MS };
}

ok(serve(4, 5).served.join() === '5,6,7,8,9',
  'an aligned 5m cursor serves the whole next bucket');

// The reported case: the cursor is mid-bucket, which is where the bug lived.
const mid = serve(7, 5);
ok(mid.served.join() === '5,6,7,8,9',
  `a mid-bucket 5m cursor still serves the whole bucket (got ${mid.served.join()})`);
ok(mid.served.length === 5, 'no minutes are lost from the bucket');

const mid2 = serve(7, 2);
ok(mid2.served.join() === '8,9', `a mid-bucket 2m cursor serves its bucket (got ${mid2.served.join()})`);

// The old behaviour, kept as a guard: it served the remainder only.
function serveOld(cursorMinute, minutes) {
  const next = bar(cursorMinute + 1);
  const until = bucketEnd(next.t, minutes);
  const served = [];
  for (let t = bar(cursorMinute).t + MINUTE_MS; t < until; t += MINUTE_MS) served.push((t - BASE) / MINUTE_MS);
  return served;
}
ok(serveOld(7, 5).join() === '8,9',
  'the old arithmetic really did serve a 2-of-5 remainder');

/* ------------------------------ aggregation of a partial vs whole bucket */

const whole = aggregateHistory([5, 6, 7, 8, 9].map(bar), 5);
const partial = aggregateHistory([8, 9].map(bar), 5);
ok(whole.length === 1 && partial.length === 1, 'both forms produce a single candle');
ok(whole[0].t === partial[0].t,
  'and both claim the SAME bucket — so the partial one is silently wrong, not visibly broken');
ok(whole[0].t === bucketStart(bar(5).t, 5), 'the candle is labelled with its bucket start');

// A bucket with a real interior hole must not be able to hide.
const holed = aggregateHistory([5, 6, 9].map(bar), 5);
ok(holed.length === 1 && holed[0].t === whole[0].t, 'an interior hole still yields one candle');

/* --------------------------------------------- whole-bucket iteration */

// Walking with the fixed cursor must visit every bucket exactly once, with
// complete contents — this is the burst loop.
function walk(minutes, count) {
  let cursor = -1;
  const buckets = [];
  for (let i = 0; i < count; i++) {
    const { served, opens, until } = serve(cursor, minutes);
    if (!served.length) break;
    buckets.push({ opens, bars: served });
    cursor = until - 1;
  }
  return buckets;
}
for (const minutes of SUPPORTED_MINUTES.filter((m) => m >= 1 && m <= 5)) {
  const buckets = walk(minutes, 4);
  const contiguous = buckets.every((b, i) => i === 0 || b.opens === buckets[i - 1].opens + minutes);
  const complete = buckets.every((b) => b.bars.length === minutes
    || minutes === 1);
  ok(contiguous, `${minutes}m: consecutive buckets do not overlap or skip`);
  ok(complete, `${minutes}m: every bucket carries all ${minutes} minutes`);
}

/* ------------------------------------------------- and the Kotlin agrees */

const routes = read('app/src/main/java/com/pricealert/dossier/remote/FeatureRoutes.kt');
ok(/ReplayClock\.bucketStart\(next\.time, minutes\)/.test(routes),
  'the server anchors the window to the bucket start');
ok((routes.match(/val from = minOf\(/g) || []).length === 2,
  'both the single-step and burst branches use it');
ok(/cursor = fresh\.last\(\)\.time/.test(routes),
  'the burst cursor stays on the last real minute, preserving missing-tail gaps');
ok(!/cursor = until - ReplayClock\.MINUTE_MS/.test(routes),
  'the burst no longer advances through unobserved trailing minutes');

// The response still contains M1 bars even when the chart groups them into 5m.
const view = read('app/src/main/assets/remote/js/views/historical-backtest.js');
ok(/const expectedStep = 60000/.test(view),
  'the client measures gaps between real M1 bars');
ok(!/const expectedStep = timeframe \* 60000/.test(view),
  'a higher display timeframe cannot hide a one-minute data gap');

console.log(`\n${pass} checks passed`);
