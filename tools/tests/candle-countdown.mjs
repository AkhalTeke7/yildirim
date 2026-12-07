import assert from 'node:assert/strict';
import { candleCountdown, candleCountdownDelay, candleIntervalMs, snapshotIntervalMs } from '../../app/src/main/assets/remote/js/candle-countdown.js';

// Every intraday chip in ChartTimeframe.pairs, including the synthetic 2M,
// 10M, 45M and multi-hour bars. 1D is the one deliberate exception.
const intervals = [
  ['1S', 1_000], ['5S', 5_000], ['10S', 10_000],
  ['1', 60_000], ['2', 120_000], ['3', 180_000], ['5', 300_000],
  ['10M', 600_000], ['15', 900_000], ['30', 1_800_000], ['45M', 2_700_000],
  ['1H', 3_600_000], ['2H', 7_200_000], ['3H', 10_800_000],
  ['4H', 14_400_000], ['5H', 18_000_000], ['1D', 0],
];
for (const [tf, duration] of intervals) {
  assert.equal(candleIntervalMs(tf), duration, `${tf} interval duration`);
  assert.equal(snapshotIntervalMs({ interval: tf }), duration, `${tf} fallback duration`);
  assert.equal(snapshotIntervalMs({ interval: tf, intervalMs: duration }), duration, `${tf} wire duration`);
  if (duration > 0) {
    assert.notEqual(candleCountdown(1_000_000, duration, 1_000_000), null, `${tf} live clock`);
    assert.equal(candleCountdownDelay(1_000_000, duration, 999_999), 1, `${tf} future-start wake`);
  } else assert.equal(candleCountdown(1_000_000, duration, 1_000_000), null, `${tf} no clock`);
}
assert.equal(candleIntervalMs('bogus'), 0);
assert.equal(candleIntervalMs('1W'), 0);
assert.equal(snapshotIntervalMs({ interval: '2', intervalMs: 60_000 }), 120_000, 'stale wire is ignored');
assert.equal(snapshotIntervalMs({ interval: '1D', intervalMs: 86_400_000 }), 0, 'daily is never guessed');
assert.equal(candleCountdown(1_000_000, 60_000, 1_000_000), '01:00');
assert.equal(candleCountdown(1_000_000, 60_000, 1_000_001), '01:00');
assert.equal(candleCountdown(1_000_000, 60_000, 1_001_000), '00:59');
assert.equal(candleCountdown(1_000_000, 60_000, 1_059_999), '00:01');
assert.equal(candleCountdown(1_000_000, 60_000, 1_060_000), null);
assert.equal(candleCountdown(1_000_000, 60_000, 999_999), null);
assert.equal(candleCountdown(1_000_000, 1_000, 1_000_000), '00:01');
assert.equal(candleCountdown(1_000_000, 1_000, 1_001_000), null);
assert.equal(candleCountdownDelay(1_000_000, 5_000, 999_500), 500);
assert.equal(candleCountdownDelay(1_000_000, 5_000, 1_000_000), 1_000);
assert.equal(candleCountdownDelay(1_000_000, 5_000, 1_000_250), 750);
assert.equal(candleCountdownDelay(1_000_000, 5_000, 1_005_000), null);
assert.equal(candleCountdownDelay(NaN, 5_000, 1_000_000), null);
assert.equal(candleCountdown(1_000_000, 120_000, 1_000_000), '02:00');
assert.equal(candleCountdown(1_000_000, 2_700_000, 1_000_000), '45:00');
assert.equal(candleCountdown(1_000_000, 3_600_000, 1_000_000), '1:00:00');
assert.equal(candleCountdown(1_000_000, 18_000_000, 1_000_000), '5:00:00');
assert.equal(candleCountdown(NaN, 60_000, 1_000_000), null);
console.log('OK — candle clock for every live intraday interval, expiry, stale wire and invalid input');
