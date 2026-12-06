/**
 * One replay step is one displayed candle, at any main-chart timeframe.
 *
 * Pure-module guard: no browser or preview server needed. Run with
 *   node --experimental-default-type=module tools/tests/replay-web-behavior.mjs
 */
import assert from 'node:assert/strict';
import {
  INTERVAL_MINUTES, SUPPORTED_MINUTES, REPLAY_SPEEDS, REPLAY_STEP_MS, replayFrame,
  REPLAY_LOOKBACK_MONTHS, REPLAY_MAX_LOOKBACK_MONTHS,
  minutesForInterval, intervalForMinutes, labelForMinutes,
  bucketStart, bucketEnd, clampLookbackMonths, nextSpeed,
} from '../../app/src/main/assets/remote/js/replay-timeframes.js';
import { aggregateHistory, mergeAggregated, appendAggregated } from '../../app/src/main/assets/remote/js/historical-simulation.js';

// The 17 shared chips all map to an M1-reproducible bucket, and back again.
const expected = {
  '1S': 1, '5S': 1, '10S': 1, '1': 1, '2': 2, '3': 3, '5': 5,
  // The rail's wire value for ten minutes is `10M`; `10` stays for older clients.
  '10M': 10, '10': 10,
  '15': 15, '30': 30, '45M': 45, '1H': 60, '2H': 120, '3H': 180,
  '4H': 240, '5H': 300, '1D': 1440,
};
assert.deepEqual(INTERVAL_MINUTES, expected, 'every main chart interval has a replay bucket');
for (const [interval, minutes] of Object.entries(expected)) {
  assert.equal(minutesForInterval(interval), minutes, `${interval} resolves to ${minutes} minutes`);
}
for (const minutes of SUPPORTED_MINUTES) {
  assert.equal(minutesForInterval(intervalForMinutes(minutes)), minutes, `${minutes} minutes round-trip`);
}
assert.equal(labelForMinutes(300), '5H');
assert.equal(labelForMinutes(1440), '1D');
assert.equal(labelForMinutes(1), '1M');
assert.equal(REPLAY_LOOKBACK_MONTHS, 1);
assert.equal(REPLAY_MAX_LOOKBACK_MONTHS, 12);
assert.equal(clampLookbackMonths(0), 1);
assert.equal(clampLookbackMonths(99), 12);
assert.equal(clampLookbackMonths('not a number'), 1);
assert.deepEqual(REPLAY_SPEEDS, [1, 2, 5, 10, 20, 60, 120]);
assert.equal(nextSpeed(1), 2);
assert.equal(nextSpeed(120), 1);
// Base display interval (speed divides it, not the bucket size).
assert.equal(REPLAY_STEP_MS, 1000);

// Rendered wicks retain visited extremes, body turns, and the exact archive
// values survive both the animation and reduced-motion final frame.
for (const close of [95, 100, 105]) {
  const bar = Object.freeze({ o: 100, h: 110, l: 90, c: close });
  let prev = replayFrame(bar, 0);
  assert.deepEqual(prev, { o: 100, h: 100, l: 100, c: 100 });
  for (let i = 1; i <= 90; i++) {
    const frame = replayFrame(bar, i / 90);
    assert(frame.h >= prev.h && frame.l <= prev.l && frame.c >= frame.l && frame.c <= frame.h);
    if (i === 30) assert.equal(frame.c, close >= 100 ? 90 : 110);
    if (i === 60) assert.equal(frame.c, close >= 100 ? 110 : 90);
    prev = frame;
  }
  assert.equal(prev, bar);
}

// Fixed UTC−5: 05:00 UTC is 00:00 EST, so 06:01 UTC belongs to the 01:00 EST hour.
const minute = 60_000, offset = 5 * 3600_000;
assert.equal(bucketStart(offset + 61 * minute, 60), offset + 60 * minute);
assert.equal(bucketEnd(offset + 61 * minute, 60), offset + 120 * minute);
assert.equal(bucketStart(offset + 25 * 3600_000, 1440), offset + 24 * 3600_000);

// A 1H step reveals 60 M1 bars but paints exactly one hourly candle.
const hour = Array.from({ length: 60 }, (_, i) => ({
  t: offset + 60 * minute + i * minute,
  o: 100 + i, h: 102 + i, l: 99 + i, c: 101 + i, v: 0,
}));
const hourly = aggregateHistory(hour, 60);
assert.equal(hourly.length, 1, 'a 1H step is one displayed candle');
assert.equal(hourly[0].t, offset + 60 * minute);
assert.equal(hourly[0].h, 161);
assert.equal(hourly[0].l, 99);
assert.equal(hourly[0].c, 160);

// A 1D step reveals 1440 M1 bars but paints exactly one daily candle.
const day = Array.from({ length: 1440 }, (_, i) => ({
  t: offset + 24 * 3600_000 + i * minute,
  o: 100, h: 101, l: 99, c: 100, v: 0,
}));
assert.equal(aggregateHistory(day, 1440).length, 1, 'a 1D step is one displayed candle');

// Context and a fresh chunk can share one partial bucket; it is merged.
const context = [{ t: offset + 60 * minute, o: 99, h: 103, l: 98, c: 102, v: 0 }];
const merged = mergeAggregated(context, hourly);
assert.equal(merged.length, 1, 'no duplicate candle at the boundary');
assert.equal(merged[0].h, 161);
assert.equal(merged[0].c, 160);
assert.equal(appendAggregated(context, hour, 60).length, 1);

// A 1M step is still one M1 bar, and a higher timeframe never paints a partial
// bucket from the future: only the supplied bars are aggregated.
assert.equal(aggregateHistory([hour[0]], 1).length, 1);
assert.equal(aggregateHistory([hour[0]], 60)[0].c, hour[0].c);
assert.throws(() => aggregateHistory(hour, 7), /Invalid timeframe/);

console.log('OK — replay uses every main chart timeframe, steps one displayed candle and has speed/lookback limits');
