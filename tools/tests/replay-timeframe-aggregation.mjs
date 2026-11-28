/**
 * Every chart timeframe, replayed from M1 — nothing else.
 *
 * The replay has exactly one source of candles: Dukascopy's
 * `BID_candles_min_1.bi5`, one file per instrument-day of one-minute bars. A
 * 2M, 3M, 45M, 5H or 1D candle is therefore *built* from those minutes, and this
 * test proves it for every timeframe the rail can select:
 *
 *   1. the Kotlin rail's wire values map to the same minutes as the browser's,
 *   2. `aggregateHistory` folds the right number of M1 bars into each bucket,
 *   3. every bucket starts on a fixed UTC−5 boundary, exactly where the phone's
 *      SQL bucket (`(time - offset) / span * span + offset`) puts it,
 *   4. nothing is invented: open/close are the first/last minute, high/low are
 *      the extremes, volume is the sum, and no minute is used twice.
 *
 * Pure modules only. Run with
 *   node --experimental-default-type=module tools/tests/replay-timeframe-aggregation.mjs
 */
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import {
  SUPPORTED_MINUTES, MINUTE_MS, OFFSET_MS, MAX_MINUTES,
  bucketStart, bucketEnd, minutesForInterval, intervalForMinutes, labelForMinutes,
} from '../../app/src/main/assets/remote/js/replay-timeframes.js';
import { aggregateHistory } from '../../app/src/main/assets/remote/js/historical-simulation.js';

/* ------------------------------------------------ 1. rail values -> minutes */
const kotlin = readFileSync('app/src/main/java/com/pricealert/dossier/data/local/ChartTimeframes.kt', 'utf8');
const rail = [...kotlin.matchAll(/^\s{4}([A-Z]\d+)\(\s*"([^"]+)",\s*"([^"]+)",\s*([\d_]+)L\s*\)/gm)].map((m) => ({
  value: m[2],
  label: m[3],
  barMs: Number(m[4].replace(/_/g, '')),
}));
assert.equal(rail.length, 17, `expected the 17 chart timeframes, parsed ${rail.length}`);

const minutesOfRail = (barMs) => (barMs === 0 ? MAX_MINUTES : barMs < MINUTE_MS ? 1 : barMs / MINUTE_MS);
for (const { value, label, barMs } of rail) {
  const expected = minutesOfRail(barMs);
  assert(SUPPORTED_MINUTES.includes(expected), `${value} must be a supported replay timeframe`);
  assert.equal(minutesForInterval(value), expected, `the browser must read rail value ${value} as ${expected} minutes`);
  // …and hand a rail value back to the chart when it asks for an interval. The
  // three second-resolution chips are the one exception: the archive has no
  // sub-minute bars, so they all resolve to `1` and report themselves as 1M.
  const mapped = intervalForMinutes(expected);
  assert.equal(labelForMinutes(expected), mapped === '1' ? '1M' : label, `${expected} minutes must be labelled from ${mapped}`);
  assert(rail.some((row) => row.value === mapped), `${expected} minutes must map back to a rail value, got ${mapped}`);
  assert.equal(minutesForInterval(mapped), expected, `rail value ${mapped} must resolve back to ${expected} minutes`);
  if (expected > 1) assert.equal(mapped, value, `${expected} minutes must keep the rail value ${value}`);
}

// A bare number is still accepted (older clients), and unknown values fall back
// to one minute instead of guessing.
assert.equal(minutesForInterval('10'), 10);
assert.equal(minutesForInterval('2'), 2);
assert.equal(minutesForInterval('nonsense'), 1);

/* -------------------------------------- 2. three days of continuous M1 tape */
const day = 86_400_000;
const firstBucket = OFFSET_MS; // 05:00 UTC = midnight EST
const bars = [];
for (let minute = 0; minute < 3 * 1440; minute += 1) {
  const t = firstBucket + minute * MINUTE_MS;
  const base = 100 + minute * 0.01;
  bars.push({ t, o: base, h: base + 0.5, l: base - 0.4, c: base + 0.2, v: 1 + (minute % 7) });
}
assert.equal(bars.length, 3 * 1440);

/** The phone's SQL bucket expression, mirrored exactly (floor division). */
const sqlBucket = (time, minutes) => {
  const span = minutes * MINUTE_MS;
  return Math.floor((time - OFFSET_MS) / span) * span + OFFSET_MS;
};

for (const minutes of SUPPORTED_MINUTES) {
  const candles = aggregateHistory(bars, minutes);
  const expectedBuckets = new Map();
  for (const bar of bars) {
    const key = quantum(bar.t, minutes);
    const bucket = expectedBuckets.get(key);
    if (!bucket) expectedBuckets.set(key, { t: key, o: bar.o, h: bar.h, l: bar.l, c: bar.c, v: bar.v });
    else {
      bucket.h = Math.max(bucket.h, bar.h);
      bucket.l = Math.min(bucket.l, bar.l);
      bucket.c = bar.c;
      bucket.v += bar.v;
    }
  }
  const expected = [...expectedBuckets.values()].sort((a, b) => a.t - b.t);

  assert.equal(candles.length, expected.length, `${minutes}M: one candle per bucket`);
  candles.forEach((candle, index) => {
    const want = expected[index];
    assert.equal(candle.t, want.t, `${minutes}M: bucket ${index} timestamp`);
    assert.equal(candle.t, bucketStart(candle.t, minutes), `${minutes}M: bucket ${index} starts on its own boundary`);
    assert.equal(candle.t, sqlBucket(candle.t, minutes), `${minutes}M: the phone's SQL puts bucket ${index} at the same instant`);
    assert.equal(bucketEnd(candle.t, minutes) - candle.t, minutes * MINUTE_MS, `${minutes}M: bucket width`);
    assert.equal(candle.o, want.o, `${minutes}M: bucket ${index} opens with its first minute`);
    assert.equal(candle.c, want.c, `${minutes}M: bucket ${index} closes with its last minute`);
    assert.equal(candle.h, want.h, `${minutes}M: bucket ${index} high is the extreme`);
    assert.equal(candle.l, want.l, `${minutes}M: bucket ${index} low is the extreme`);
    assert.equal(candle.v, want.v, `${minutes}M: bucket ${index} volume is the sum`);
    assert(candle.h >= Math.max(candle.o, candle.c) && candle.l <= Math.min(candle.o, candle.c),
      `${minutes}M: bucket ${index} body stays inside its wick range`);
  });

  // Every minute lands in exactly one bucket: nothing dropped, nothing reused.
  // Buckets at the tape edges are honestly partial (a 5H bucket does not divide
  // three days), so the widths are clipped to the tape before summing.
  const tapeEnd = bars.at(-1).t + MINUTE_MS;
  const covered = candles.reduce((sum, candle) => sum
    + (Math.min(bucketEnd(candle.t, minutes), tapeEnd) - Math.max(candle.t, bars[0].t)) / MINUTE_MS, 0);
  assert.equal(covered, bars.length, `${minutes}M: every M1 bar is accounted for once`);

  // One replay step is one *displayed* candle: a bucket holds this many minutes.
  if (minutes === 2) {
    assert.equal(candles[0].v, bars[0].v + bars[1].v, '2M: a step folds two minutes into one candle');
    assert.equal(candles[0].o, bars[0].o);
    assert.equal(candles[0].c, bars[1].c);
  }
  if (minutes === 3) {
    assert.equal(candles[0].v, bars[0].v + bars[1].v + bars[2].v, '3M: a step folds three minutes into one candle');
  }
  if (minutes === 45) {
    assert.equal(candles[0].v, bars.slice(0, 45).reduce((sum, bar) => sum + bar.v, 0), '45M: 45 minutes per candle');
  }
  if (minutes === MAX_MINUTES) {
    assert.equal(candles.length, 3, '1D: three days of minutes make three candles');
  }
}

/** The bucket a timestamp belongs to, computed independently of the module. */
function quantum(time, minutes) {
  const span = minutes * MINUTE_MS;
  return Math.floor((time - OFFSET_MS) / span) * span + OFFSET_MS;
}

/* ---------------------------- 3. a gap in the tape is never papered over */
const holed = bars.filter((bar) => bar.t < firstBucket + 500 * MINUTE_MS || bar.t >= firstBucket + 560 * MINUTE_MS);
const holedTwo = aggregateHistory(holed, 2);
const folded = holedTwo.filter((candle) => candle.t >= firstBucket + 480 * MINUTE_MS && candle.t < firstBucket + 580 * MINUTE_MS);
// 480..499 (10 candles), 560..579 (10 candles) — the missing hour makes no candle.
assert.equal(folded.length, 20, 'a hole in the minutes leaves a hole in the candles');
assert(!folded.some((candle) => candle.t >= firstBucket + 500 * MINUTE_MS && candle.t < firstBucket + 560 * MINUTE_MS),
  'no 2M candle is invented inside the gap');
assert.equal(holedTwo.reduce((sum, candle) => sum + (bucketEnd(candle.t, 2) - candle.t) / MINUTE_MS, 0), holed.length,
  'the gap does not duplicate or drop a surviving minute');

/* --------------------------------- 4. day boundaries at fixed UTC−5 (no DST) */
const daily = aggregateHistory(bars, MAX_MINUTES);
daily.forEach((candle) => assert.equal((candle.t - OFFSET_MS) % day, 0, '1D buckets start at midnight UTC−5'));
assert.equal(daily[0].t, firstBucket, 'the first daily candle opens at the tape start');
assert.equal(new Date(daily[0].t).getUTCHours(), 5, 'midnight EST is 05:00 UTC, winter and summer alike');

console.log(`OK — ${rail.length} rail timeframes, ${SUPPORTED_MINUTES.length} replay timeframes, all aggregated from M1`);
