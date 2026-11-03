import assert from 'node:assert/strict';
import { candleCountdown, candleIntervalMs } from '../../app/src/main/assets/remote/js/candle-countdown.js';
for (const [tf, duration] of [['1',60000],['3',180000],['5',300000],['15',900000],['30',1800000],['1H',3600000],['4H',14400000]]) {
  assert.equal(candleIntervalMs(tf),duration);
  assert.notEqual(candleCountdown(1000000,duration,1000000),null);
}
assert.equal(candleIntervalMs('1D'),0);
assert.equal(candleIntervalMs('bogus'),0);
assert.equal(candleCountdown(1000000,60000,1000000),'01:00');
assert.equal(candleCountdown(1000000,60000,1000001),'01:00');
assert.equal(candleCountdown(1000000,60000,1001000),'00:59');
assert.equal(candleCountdown(1000000,60000,1059999),'00:01');
assert.equal(candleCountdown(1000000,60000,1060000),null);
assert.equal(candleCountdown(1000000,60000,999999),null);
assert.equal(candleCountdown(1000000,3600000,1000000),'1:00:00');
assert.equal(candleCountdown(1000000,14400000,1000000),'4:00:00');
assert.equal(candleCountdown(NaN,60000,1000000),null);
console.log('OK — candle clock for live intraday bars, expiry and invalid input');
