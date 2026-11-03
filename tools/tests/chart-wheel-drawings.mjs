/** npm install --no-save --package-lock=false jsdom
 * Run: node --experimental-default-type=module tools/tests/chart-wheel-drawings.mjs
 */
import assert from 'node:assert/strict';
import { JSDOM } from 'jsdom';
const dom = new JSDOM('<!doctype html><body></body>', { url: 'http://phone.test' });
for (const key of ['window', 'document', 'navigator']) Object.defineProperty(globalThis, key, { value: dom.window[key], configurable: true });
globalThis.ResizeObserver = class { observe() {} disconnect() {} };
window.requestAnimationFrame = (fn) => window.setTimeout(fn, 1);
window.cancelAnimationFrame = window.clearTimeout;
const strokes = [];
let path = [];
const drawing = {
  measureText: () => ({ width: 40 }),
  getImageData: () => ({ data: [0, 0, 0, 255] }),
  beginPath: () => { path = []; },
  moveTo: (x, y) => path.push(['move', x, y]),
  lineTo: (x, y) => path.push(['line', x, y]),
  stroke: () => strokes.push({ style: drawing.strokeStyle, path: path.slice() }),
};
const context = new Proxy(drawing, { get: (obj, key) => obj[key] ?? (() => {}), set: (obj, key, value) => { obj[key] = value; return true; } });
dom.window.HTMLCanvasElement.prototype.getContext = () => context;
dom.window.HTMLCanvasElement.prototype.setPointerCapture = () => {};
const { createChart } = await import('../../app/src/main/assets/remote/js/chart.js');
const root = document.createElement('div');
Object.defineProperties(root, { clientWidth: { value: 900 }, clientHeight: { value: 500 } });
document.body.append(root);
let hover = null; let lastDrawings = []; const toolChanges = [];
const chart = createChart(root, { onHover: (value) => { hover = value; }, onDrawingsChange: (list) => { lastDrawings = list; }, onToolChange: (id) => toolChanges.push(id) });
const candles = Array.from({ length: 240 }, (_, i) => ({ t: 1700000000000 + 300000 * i, o: 100 + i / 20, c: 100.5 + i / 20, h: 101 + i / 20, l: 99 + i / 20, v: 10 }));
chart.update({ symbol: 'XAUUSD', interval: '5', candles });
const cv = root.querySelector('canvas');
const wait = () => new Promise((resolve) => setTimeout(resolve, 15));
function pointer(type, x, y) {
  const event = new window.MouseEvent(type, { button: 0, clientX: x, clientY: y, bubbles: true });
  Object.defineProperty(event, 'pointerId', { value: 1 });
  cv.dispatchEvent(event);
}
const wheel = (x, y, deltaY) => cv.dispatchEvent(new window.WheelEvent('wheel', { clientX: x, clientY: y, deltaY, cancelable: true }));
async function probe() {
  pointer('pointermove', 250, 120); await wait(); const top = hover;
  pointer('pointermove', 250, 240); await wait(); const bottom = hover;
  return { span: top.price - bottom.price, index: top.index, top: top.price, bottom: bottom.price };
}
await wait();
// Pan first: wheel must not reset the time viewport or move it forwards.
pointer('pointerdown', 300, 200); pointer('pointermove', 390, 200); pointer('pointerup', 390, 200); await wait();
for (const [x, y] of [[300, 200], [870, 200], [300, 490]]) {
  const before = await probe();
  wheel(x, y, -100); await wait(); const zoomed = await probe();
  assert(zoomed.span < before.span, 'wheel up zooms in vertically');
  assert.equal(zoomed.index, before.index, 'wheel up keeps the time viewport fixed');
  wheel(x, y, 100); await wait(); const restored = await probe();
  assert(restored.span > zoomed.span, 'wheel down zooms out vertically');
  assert.equal(restored.index, before.index, 'wheel down must not jump forwards');
  assert(Math.abs(restored.top - before.top) < 1e-8 && Math.abs(restored.bottom - before.bottom) < 1e-8, 'opposite wheel steps reverse each other');
}
chart.setTool('v');
pointer('pointerdown', 320, 200); pointer('pointerup', 320, 200); await wait();
assert.equal(lastDrawings.length, 1, 'a single click places a vertical level');
assert.equal(lastDrawings[0].tool, 'v');
assert.deepEqual(toolChanges, ['none'], 'placement returns to cursor mode');
const placedTime = lastDrawings[0].t1;
strokes.length = 0;
pointer('pointermove', 500, 250); await wait();
assert.equal(lastDrawings[0].t1, placedTime, 'placed level stays anchored when the mouse moves');
const crosshair = strokes.filter((stroke) => stroke.style === 'rgba(233, 228, 214, 0.4)').at(-1);
assert(crosshair && crosshair.path.length === 2 && crosshair.path[0][2] === crosshair.path[1][2], 'normal hover has no vertical guide resembling a stuck level');
chart.clearDrawings(); await wait();
assert.equal(lastDrawings.length, 0);
chart.setTool('v');
pointer('pointerdown', 300, 200); pointer('pointermove', 410, 200); pointer('pointerup', 410, 200); await wait();
assert.equal(lastDrawings.length, 1, 'a horizontally dragged vertical level is committed');
assert.equal(lastDrawings[0].t1, lastDrawings[0].t2);
chart.clearDrawings(); await wait();
chart.setTool('v');
pointer('pointerdown', 350, 200); pointer('pointermove', 410, 200); chart.setTool('none');
pointer('pointerup', 410, 200); pointer('pointermove', 450, 220); await wait();
assert.equal(lastDrawings.length, 0, 'changing tools cancels an unfinished level');
chart.setTool('v');
pointer('pointerdown', 350, 200); pointer('pointermove', 410, 200); pointer('pointercancel', 410, 200); await wait();
assert.equal(lastDrawings.length, 0, 'pointer cancellation must not commit a level');
chart.setTool('v');
pointer('pointerdown', 350, 200); pointer('pointermove', 410, 200); chart.clearDrawings(); pointer('pointerup', 410, 200); await wait();
assert.equal(lastDrawings.length, 0, 'clear cancels a draft even when no saved drawings exist');
chart.destroy();
console.log('OK — reversible vertical wheel zoom without time jumps; vertical levels place once and cancel cleanly');
