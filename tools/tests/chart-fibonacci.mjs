/** npm install --no-save --package-lock=false jsdom
 * node --experimental-default-type=module tools/tests/chart-fibonacci.mjs
 *
 * A Fibonacci retracement starts at 100% on the first anchor and ends at 0%
 * on the second. The old painter labelled the first anchor 0% and the second
 * 100%, so a drag from a high to a low read backwards. This runs the real web
 * canvas renderer and checks both the labels and where the standard levels sit.
 */
import assert from 'node:assert/strict';
import { JSDOM } from 'jsdom';

const dom = new JSDOM('<!doctype html><body></body>', { url: 'http://phone.test' });
for (const key of ['window', 'document', 'navigator', 'localStorage', 'location']) {
  Object.defineProperty(globalThis, key, { value: dom.window[key], configurable: true });
}
globalThis.ResizeObserver = class { observe() {} disconnect() {} };
window.requestAnimationFrame = (fn) => window.setTimeout(fn, 1);
window.cancelAnimationFrame = (id) => window.clearTimeout(id);

const fills = [];
const raw = {
  measureText: () => ({ width: 40 }),
  getImageData: () => ({ data: [0, 0, 0, 255] }),
  fillText: (text, _x, y) => fills.push({ text: String(text), y }),
};
const ctx = new Proxy(raw, {
  get: (target, key) => target[key] ?? (() => {}),
  set: (target, key, value) => { target[key] = value; return true; },
});
dom.window.HTMLCanvasElement.prototype.getContext = () => ctx;
dom.window.HTMLCanvasElement.prototype.setPointerCapture = () => {};
dom.window.HTMLCanvasElement.prototype.getBoundingClientRect = function () {
  return { width: 900, height: 500, left: 0, top: 0, right: 900, bottom: 500 };
};

const { createChart, FIB_LEVELS, fibLevelY } = await import('../../app/src/main/assets/remote/js/chart.js');
const root = document.createElement('div');
Object.defineProperties(root, {
  clientWidth: { value: 900 },
  clientHeight: { value: 500 },
});
root.getBoundingClientRect = () => ({ width: 900, height: 500, left: 0, top: 0, right: 900, bottom: 500 });
document.body.append(root);

const chart = createChart(root, {});
const wait = () => new Promise((resolve) => setTimeout(resolve, 30));
const bars = Array.from({ length: 300 }, (_, i) => ({
  t: 1700000000000 + i * 60000, o: 100, c: 100, h: 120, l: 80, v: 0,
}));
chart.update({ symbol: 'XAUUSD', interval: '1', candles: bars });
chart.setDrawings([{
  id: 'fib-1', tool: 'fib',
  t1: bars[260].t, p1: 110,
  t2: bars[290].t, p2: 90,
  color: '#f0b90b', width: 1.6,
}]);
await wait();

const labels = fills.filter(({ text }) => /^\d+\.\d%$/.test(text));
assert.equal(labels.length, 7, 'all seven Fibonacci levels are painted');
const byLabel = new Map(labels.map(({ text, y }) => [text, y - 3]));
const y100 = byLabel.get('100.0%');
const y0 = byLabel.get('0.0%');
assert(Number.isFinite(y100) && Number.isFinite(y0), 'the 100% and 0% anchors are labelled');
assert(y100 < y0, '100% is on the first (high) anchor and 0% on the second (low) anchor');

const close = (a, b) => Math.abs(a - b) < 0.01;
for (const level of FIB_LEVELS) {
  const text = `${(level * 100).toFixed(1)}%`;
  assert(close(byLabel.get(text), fibLevelY(y100, y0, level)), `${text} sits at its retracement position`);
}
const topToBottom = [...labels]
  .sort((a, b) => a.y - b.y)
  .map(({ text }) => text);
assert.deepEqual(topToBottom, ['100.0%', '78.6%', '61.8%', '50.0%', '38.2%', '23.6%', '0.0%'],
  'the standard levels run from 100% at the first anchor down to 0% at the second');
console.log('OK — Fibonacci is drawn from 100% to 0% on the web chart');
