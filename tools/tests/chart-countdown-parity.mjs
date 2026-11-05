import assert from 'node:assert/strict';
import fs from 'node:fs';
import { candleCountdown, candleIntervalMs, snapshotIntervalMs } from '../../app/src/main/assets/remote/js/candle-countdown.js';

const read = (path) => fs.readFileSync(new URL(path, import.meta.url), 'utf8');
const enumSource = read('../../app/src/main/java/com/pricealert/dossier/data/local/ChartTimeframes.kt');
const shared = [...enumSource.matchAll(/[A-Z0-9]+\("([^"]+)", "([^"]+)", ([0-9_]+)L\)/g)]
  .map(([, value, label, ms]) => [value, label, Number(ms.replace(/_/g, ''))]);
assert.equal(shared.length, 17, 'every shared phone timeframe is checked');

for (const [value, label, ms] of shared) {
  assert.equal(candleIntervalMs(value), ms, `${label}: web duration must match ChartTimeframe.barMs`);
  assert.equal(snapshotIntervalMs({ interval: value }), ms, `${label}: fallback duration`);
  assert.equal(snapshotIntervalMs({ interval: value, intervalMs: ms }), ms, `${label}: phone-supplied duration`);
  if (ms > 0) {
    assert.notEqual(candleCountdown(1_000_000, ms, 1_000_000), null, `${label}: live bar has a clock`);
  } else {
    assert.equal(value, '1D', 'only the daily bar may have no honest session close');
    assert.equal(candleCountdown(1_000_000, ms, 1_000_000), null, '1D stays clock-free');
  }
}

// A stale wire value must not survive a timeframe change in an older payload.
assert.equal(snapshotIntervalMs({ interval: '2', intervalMs: 60_000 }), 120_000);
assert.equal(snapshotIntervalMs({ interval: '1D', intervalMs: 24 * 3_600_000 }), 0);
assert.equal(candleIntervalMs('1W'), 0, 'weekly is not a shared timeframe');
assert.equal(candleIntervalMs('bogus'), 0);

const routes = read('../../app/src/main/java/com/pricealert/dossier/remote/FeatureRoutes.kt');
const remote = read('../../app/src/main/java/com/pricealert/dossier/remote/RemoteJson.kt');
const preview = read('../../tools/preview-dashboard.mjs');
const chart = read('../../app/src/main/assets/remote/js/chart.js');
assert.match(routes, /\.put\("barMs", ChartTimeframe\.barMillis\(entry\.first\)\)/);
assert.match(remote, /\.put\("intervalMs", ChartTimeframe\.barMillis\(snapshot\.interval\)\)/);
assert.match(preview, /barMs: entry\.value === '1D' \? 0 : entry\.ms/);
assert.match(preview, /intervalMs: INTERVALS\.find/);
assert.match(preview, /\(\{ value, label, barMs \}\)/);
assert.match(chart, /snapshotIntervalMs\(snapshot\)/);
assert.doesNotMatch(chart, /candleIntervalMs\(snapshot\.interval\)/);
console.log('OK — web countdown parity for all 17 shared phone timeframes (1D intentionally clock-free)');
