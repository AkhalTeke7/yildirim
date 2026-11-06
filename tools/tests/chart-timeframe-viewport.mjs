/** npm install --no-save --package-lock=false jsdom
 * node --experimental-default-type=module tools/tests/chart-timeframe-viewport.mjs
 */
import assert from 'node:assert/strict';
import { JSDOM } from 'jsdom';
const dom = new JSDOM('<!doctype html><body></body>', { url: 'http://phone.test' });
for (const key of ['window', 'document', 'navigator']) Object.defineProperty(globalThis, key, { value: dom.window[key], configurable: true });
globalThis.ResizeObserver = class { observe() {} disconnect() {} };
window.requestAnimationFrame = (fn) => window.setTimeout(fn, 1);
window.cancelAnimationFrame = window.clearTimeout;
const ctx = new Proxy({ measureText: () => ({ width: 40 }), getImageData: () => ({ data: [0, 0, 0, 255] }) }, {
  get: (obj, key) => obj[key] ?? (() => {}), set: (obj, key, value) => { obj[key] = value; return true; },
});
dom.window.HTMLCanvasElement.prototype.getContext = () => ctx;
dom.window.HTMLCanvasElement.prototype.setPointerCapture = () => {};
const { createChart } = await import('../../app/src/main/assets/remote/js/chart.js');
const root = document.createElement('div');
Object.defineProperties(root, { clientWidth: { value: 900 }, clientHeight: { value: 500 } });
document.body.append(root);
let hover = null;
const chart = createChart(root, { onHover: (value) => { hover = value; } });
const cv = root.querySelector('canvas');
const wait = () => new Promise((resolve) => setTimeout(resolve, 20));
function pointer(type, x, y) {
  const event = new window.MouseEvent(type, { button: 0, clientX: x, clientY: y, bubbles: true });
  Object.defineProperty(event, 'pointerId', { value: 1 });
  cv.dispatchEvent(event);
}
function wheel(x, y, deltaY) { cv.dispatchEvent(new window.WheelEvent('wheel', { clientX: x, clientY: y, deltaY, cancelable: true })); }
const candles = (interval, n = 300) => Array.from({ length: n }, (_, i) => ({ t: 1700000000000 + interval * 60000 * i, o: 100, c: 100.5, h: 102, l: 98, v: 10 }));
async function sample(n) {
  pointer('pointermove', 150, 150); await wait(); const left = hover;
  pointer('pointermove', 650, 150); await wait(); const right = hover;
  pointer('pointermove', 150, 250); await wait(); const bottom = hover;
  assert(left && right && bottom, 'probe is within the loaded candles');
  return { bars: right.index - left.index, relative: left.index - n, top: left.price, bottom: bottom.price };
}
chart.update({ symbol: 'XAUUSD', interval: '15', candles: candles(15) }); await wait();
for (let i = 0; i < 6; i++) wheel(400, 200, -100);
pointer('pointerdown', 400, 200); pointer('pointermove', 480, 220); pointer('pointerup', 480, 220);
wheel(870, 200, -100); await wait();
const before = await sample(300);
chart.update({ symbol: 'XAUUSD', interval: '5', candles: [], loading: true }); await wait();
chart.update({ symbol: 'XAUUSD', interval: '3', candles: [], loading: true }); await wait();
chart.update({ symbol: 'XAUUSD', interval: '3', candles: candles(3), loading: false }); await wait();
const after = await sample(300);
assert.deepEqual(after, before, 'timeframe changes, including empty loading states, preserve zoom, relative pan and manual price scale');
chart.update({ symbol: 'XAUUSD', interval: '1', candles: candles(1, 180), loading: false }); await wait();
const shorter = await sample(180);
assert.deepEqual(shorter, before, 'preserves the same view when the history length differs but is sufficient');
// Fewer bars may temporarily limit the visible width, but must not discard the requested zoom.
chart.update({ symbol: 'XAUUSD', interval: '30', candles: candles(30, 10), loading: true }); await wait();
chart.update({ symbol: 'XAUUSD', interval: '30', candles: candles(30), loading: false }); await wait();
const reloaded = await sample(300);
assert.deepEqual(reloaded, before, 'zoom, pan and manual price scale survive a short initial feed');
// If the user changes the horizontal view while data is still loading, their
// new gesture wins over the saved offset rather than being overwritten later.
chart.update({ symbol: 'XAUUSD', interval: '5', candles: candles(5, 10), loading: true }); await wait();
pointer('pointerdown', 400, 200); pointer('pointermove', 370, 200); pointer('pointerup', 370, 200); await wait();
chart.update({ symbol: 'XAUUSD', interval: '5', candles: candles(5), loading: false }); await wait();
assert.notEqual((await sample(300)).relative, before.relative, 'a newer horizontal gesture overrides the pending offset');
chart.update({ symbol: 'EURUSD', interval: '30', candles: [], loading: true }); await wait();
chart.update({ symbol: 'EURUSD', interval: '30', candles: candles(30), loading: false }); await wait();
const fresh = await sample(300);
assert(fresh.bars > before.bars, 'new instrument restores default zoom even if first snapshot was empty');
wheel(400, 200, -100); await wait();
const zoomed = await sample(300);
cv.dispatchEvent(new window.MouseEvent('dblclick', { clientX: 400, clientY: 200 })); await wait();
assert.deepEqual(await sample(300), zoomed, 'double-click no longer jumps or resets the viewport');
chart.destroy();
console.log('OK — zoom, relative pan and price scale survive timeframe changes; instrument changes restore the zoom; double-click is a no-op');
