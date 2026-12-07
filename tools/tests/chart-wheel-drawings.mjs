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
const lineState = [];
const drawing = {
  lineDash: [], lineCap: 'butt',
  measureText: () => ({ width: 40 }),
  getImageData: () => ({ data: [0, 0, 0, 255] }),
  beginPath: () => { path = []; },
  moveTo: (x, y) => path.push(['move', x, y]),
  lineTo: (x, y) => path.push(['line', x, y]),
  strokeRect: (...rect) => strokes.push({ style: drawing.strokeStyle, rect, dash: [...drawing.lineDash], cap: drawing.lineCap }),
  setLineDash: (dash) => { drawing.lineDash = [...dash]; },
  save: () => lineState.push({ dash: [...drawing.lineDash], cap: drawing.lineCap }),
  restore: () => {
    const saved = lineState.pop();
    if (saved) { drawing.lineDash = saved.dash; drawing.lineCap = saved.cap; }
  },
  stroke: () => strokes.push({ style: drawing.strokeStyle, path: path.slice(), dash: [...drawing.lineDash], cap: drawing.lineCap }),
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
// Pan first: zoom the time scale over the plot and the bottom time axis.
pointer('pointerdown', 300, 200); pointer('pointermove', 390, 200); pointer('pointerup', 390, 200); await wait();
async function timeSpan() {
  pointer('pointermove', 100, 200); await wait(); const left = hover.index;
  pointer('pointermove', 600, 200); await wait(); const right = hover.index;
  return right - left;
}
for (const [x, y] of [[300, 200], [300, 490], [870, 490]]) {
  const before = await probe(); const countBefore = await timeSpan();
  wheel(x, y, -100); await wait();
  const zoomed = await probe(); const countZoomed = await timeSpan();
  assert(countZoomed < countBefore, 'wheel up over plot/time zooms in horizontally');
  assert(Math.abs(zoomed.top - before.top) < 1e-8 && Math.abs(zoomed.bottom - before.bottom) < 1e-8, 'time zoom preserves the price window');
  wheel(x, y, 100); await wait();
  const countRestored = await timeSpan();
  assert(countRestored > countZoomed, 'wheel down over plot/time zooms out horizontally');
}
// The same candle stays under the mouse, even in the shrinking right-gap
// region and after panning into the future; opposite steps restore the view.
for (const panDx of [0, 55, -240]) {
  cv.dispatchEvent(new window.MouseEvent('dblclick', { clientX: 300, clientY: 200 })); await wait();
  if (panDx) { pointer('pointerdown', 300, 200); pointer('pointermove', 300 + panDx, 200); pointer('pointerup', 300 + panDx, 200); await wait(); }
  pointer('pointermove', 300, 200); await wait(); const anchorBefore = hover.index;
  wheel(300, 200, -100); await wait(); pointer('pointermove', 300, 200); await wait();
  assert.equal(hover.index, anchorBefore, 'time zoom is anchored under the cursor');
  wheel(300, 200, 100); await wait(); pointer('pointermove', 300, 200); await wait();
  assert.equal(hover.index, anchorBefore, 'opposite time zoom returns to the anchor');
}
// Price-axis wheel scales Y without changing the time viewport.
cv.dispatchEvent(new window.MouseEvent('dblclick', { clientX: 300, clientY: 200 })); await wait();
const beforeVertical = await probe();
wheel(870, 200, -100); await wait(); const zoomedVertical = await probe();
assert(zoomedVertical.span < beforeVertical.span, 'wheel up on price axis stretches prices');
assert.equal(zoomedVertical.index, beforeVertical.index, 'price-axis wheel keeps time viewport fixed');
wheel(870, 200, 100); await wait(); const restoredVertical = await probe();
assert(restoredVertical.span > zoomedVertical.span, 'wheel down on price axis contracts prices');
assert.equal(restoredVertical.index, beforeVertical.index);
assert(Math.abs(restoredVertical.top - beforeVertical.top) < 1e-8 && Math.abs(restoredVertical.bottom - beforeVertical.bottom) < 1e-8, 'opposite wheel steps reverse price zoom');
// Deep price-axis compression is not stopped at the old 40x ceiling, and
// remains anchored at the pointer. Opposite steps restore the original scale.
cv.dispatchEvent(new window.MouseEvent('dblclick', { clientX: 300, clientY: 200 })); await wait();
const baseline = await probe();
pointer('pointermove', 250, 200); await wait(); const anchor = hover.price;
for (let i = 0; i < 55; i++) wheel(870, 200, 100);
await wait(); const compressed = await probe();
assert(compressed.span / baseline.span > 100, 'price axis can compress well beyond the old 40x limit');
pointer('pointermove', 250, 200); await wait(); assert(Math.abs(hover.price - anchor) < 1e-7, 'price pivot stays anchored during deep compression');
for (let i = 0; i < 55; i++) wheel(870, 200, -100);
await wait(); const expanded = await probe();
assert(Math.abs(expanded.span - baseline.span) < 1e-7, 'price scale can zoom back in');

// The margin is part of the visible price plot, not a dead zone where
// crosshair prices or drawing anchors are clamped to the former candle band.
cv.dispatchEvent(new window.MouseEvent('dblclick', { clientX: 300, clientY: 200 })); await wait();
pointer('pointermove', 250, 450); await wait(); const aboveMargin = hover.price;
pointer('pointermove', 250, 470); await wait(); const marginPrice = hover.price;
assert(marginPrice < aboveMargin, 'crosshair price continues changing through the bottom margin');
chart.setTool('h');pointer('pointerdown', 250, 470);pointer('pointerup', 250, 470);await wait();
assert(Math.abs(lastDrawings.at(-1).p1 - marginPrice) < 1e-8, 'drawing anchor agrees with crosshair in the bottom margin');
chart.clearDrawings();chart.setTool('none');

// The crosshair follows the pointer beyond the last candle instead of sticking to it.
cv.dispatchEvent(new window.MouseEvent('dblclick', { clientX: 300, clientY: 200 })); await wait();
for (const x of [770, 810]) {
  strokes.length = 0;
  pointer('pointermove', x, 250); await wait();
  const crosshair = strokes.filter((stroke) => stroke.style === 'rgba(233, 228, 214, 0.4)').at(-1);
  assert(crosshair && crosshair.path.length === 4, 'both crosshair guides are visible');
  assert(Math.abs(crosshair.path[0][1] - x) <= 1 && crosshair.path[0][1] === crosshair.path[1][1], 'vertical guide follows pointer in empty future space');
  assert.equal(hover.candle, null, 'future space does not report a stale last candle');
  assert(hover.time > candles.at(-1).t && Number.isFinite(hover.price), 'future space still supplies a guide to siblings');
}
// With no mouse, alerts or drawings, no price grid or last-price line is painted.
cv.dispatchEvent(new window.MouseEvent('mouseleave')); strokes.length = 0;
chart.redraw(); await wait();
assert(!strokes.some(({ path }) => path.some((p, i) => i > 0 && p[0] === 'line' && path[i - 1][0] === 'move' && p[2] === path[i - 1][2] && Math.abs(p[1] - path[i - 1][1]) > 500)), 'plot has no full-width horizontal guides');
chart.setDrawings([{ id: 'h1', tool: 'h', color: '#abcdef', t1: candles[200].t, t2: candles[200].t, p1: 111, p2: 111 }]);
chart.setAlerts([{ target: 111.5 }]); strokes.length = 0; await wait();
assert(strokes.some((stroke) => stroke.style === '#abcdef' && stroke.path.length === 2), 'user-drawn horizontal lines are preserved');
assert(strokes.some((stroke) => stroke.style === '#3bc47a' && stroke.path.length === 2), 'existing alert levels are preserved');
chart.setAlertMode(true); strokes.length = 0; pointer('pointerdown', 350, 210); await wait();
assert(strokes.some((stroke) => stroke.style === '#000000' && stroke.path.length === 2), 'the new alert placement line is black');
assert(strokes.some((stroke) => stroke.style === '#3bc47a' && stroke.path.length === 2), 'a saved alert keeps its original style during placement');
chart.setStyle({ accent: '#abcdef' }); strokes.length = 0; await wait();
assert(strokes.some((stroke) => stroke.style === '#000000' && stroke.path.length === 2), 'alert placement remains black across themes');
pointer('pointerup', 350, 210); chart.setAlertMode(false); chart.setStyle({ accent: '#3bc47a' });
chart.setDrawings([]); chart.setAlerts([]); await wait();
chart.setTool('v');
pointer('pointerdown', 320, 200); pointer('pointerup', 320, 200); await wait();
assert.equal(lastDrawings.length, 1, 'a single click places a vertical level');
assert.equal(lastDrawings[0].tool, 'v');
assert(toolChanges.length > 0 && toolChanges.every((id) => id === 'none'), 'one-shot line tools still return to cursor mode');
// Freehand is a continuous drawing tool: commit a stroke without switching back
// to cursor, then immediately draw a second stroke with the same selected tool.
chart.setTool('brush');
const brushToolChanges = toolChanges.length;
async function drawBrush(x, y) {
  pointer('pointerdown', x, y);
  pointer('pointermove', x + 24, y + 12);
  pointer('pointermove', x + 48, y + 20);
  pointer('pointerup', x + 48, y + 20);
  await wait();
}
await drawBrush(220, 160);
assert.equal(lastDrawings.at(-1).tool, 'brush', 'the freehand stroke is saved');
assert.equal(toolChanges.length, brushToolChanges, 'freehand remains selected after a completed stroke');
await drawBrush(280, 190);
assert.equal(lastDrawings.filter((item) => item.tool === 'brush').length, 2, 'a second stroke can be drawn without reselecting Freehand');
assert.equal(toolChanges.length, brushToolChanges, 'the second stroke also keeps Freehand active');
const brushRightClick = new window.MouseEvent('contextmenu', {
  button: 2, clientX: 280, clientY: 190, bubbles: true, cancelable: true,
});
cv.dispatchEvent(brushRightClick);
assert(brushRightClick.defaultPrevented, 'right-click cancels Freehand instead of opening the browser menu');
assert.equal(toolChanges.at(-1), 'none', 'right-click exits Freehand to cursor mode');
assert.equal(lastDrawings.filter((item) => item.tool === 'brush').length, 2, 'right-click keeps completed freehand strokes');
chart.setTool('none');
const placedTime = lastDrawings[0].t1;
strokes.length = 0;
pointer('pointermove', 500, 250); await wait();
assert.equal(lastDrawings[0].t1, placedTime, 'placed level stays anchored when the mouse moves');
const crosshair = strokes.filter((stroke) => stroke.style === 'rgba(233, 228, 214, 0.4)').at(-1);
assert(crosshair && crosshair.path.length === 4 && Math.abs(crosshair.path[0][1] - 500) <= 1, 'crosshair follows the mouse independently of the placed level');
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
// Right-click cancels a selected tool and any incomplete draft, without losing
// already placed drawings or hijacking the browser menu when no tool is active.
chart.setDrawings([{ id: 'keep', tool: 'h', color: '#abcdef', t1: candles[200].t, t2: candles[200].t, p1: 111, p2: 111 }]);
lastDrawings = null; chart.setTool('trend'); pointer('pointerdown', 350, 200); pointer('pointermove', 420, 240);
// Some browsers dispatch contextmenu after the secondary button release.
const rightUp = new window.MouseEvent('pointerup', { button: 2, clientX: 420, clientY: 240, bubbles: true });
Object.defineProperty(rightUp, 'pointerId', { value: 1 }); cv.dispatchEvent(rightUp);
assert.equal(lastDrawings, null, 'secondary release cannot commit the primary draft');
const rightClick = new window.MouseEvent('contextmenu', { button: 2, clientX: 420, clientY: 240, bubbles: true, cancelable: true });
cv.dispatchEvent(rightClick); assert(rightClick.defaultPrevented, 'right-click cancels the active drawing tool');
assert.equal(toolChanges.at(-1), 'none'); pointer('pointerup', 420, 240); await wait();
assert.equal(lastDrawings, null, 'draft cancellation emits no drawing changes');
strokes.length = 0; chart.redraw(); await wait();
assert(strokes.some((stroke) => stroke.style === '#abcdef'), 'existing drawing remains');
const normalMenu = new window.MouseEvent('contextmenu', { button: 2, bubbles: true, cancelable: true });
cv.dispatchEvent(normalMenu); assert(!normalMenu.defaultPrevented, 'normal context menu remains available when no tool is selected');
chart.setDrawings([{ id: 'midline-dotted', tool: 'rect', color: '#abcdef', dash: [2, 2], midLine: 'dot',
  t1: candles[180].t, p1: 118, t2: candles[220].t, p2: 106 }]);
strokes.length = 0; chart.redraw(); await wait();
const midline = strokes.find((stroke) => stroke.style === '#abcdef' && stroke.path?.length === 2 &&
  stroke.path[0][0] === 'move' && stroke.path[1][0] === 'line' && stroke.path[0][2] === stroke.path[1][2]);
assert(midline, 'the rectangle equilibrium line is painted');
assert.deepEqual(midline.dash, [1, 4], 'dot midline uses a short, clearly separated dash pattern');
assert.equal(midline.cap, 'round', 'dot midline renders as round dots instead of a solid hairline');
chart.setDrawings([{ id: 'midline-dashed', tool: 'rect', color: '#abcdef', dash: [5, 3], midLine: 'dash',
  t1: candles[180].t, p1: 118, t2: candles[220].t, p2: 106 }]);
strokes.length = 0; chart.redraw(); await wait();
const dashedOutline = strokes.find((stroke) => stroke.style === '#abcdef' && stroke.rect);
assert(dashedOutline, 'the rectangle outline is painted');
assert.deepEqual(dashedOutline.dash, [5, 3], 'the rectangle keeps its own dashed outline style');
const dashedMidline = strokes.find((stroke) => stroke.style === '#abcdef' && stroke.path?.length === 2 &&
  stroke.path[0][0] === 'move' && stroke.path[1][0] === 'line' && stroke.path[0][2] === stroke.path[1][2]);
assert(dashedMidline, 'the rectangle midline is painted');
assert.deepEqual(dashedMidline.dash, [8, 6], 'dash midline has a clear on/off gap');
assert.equal(dashedMidline.cap, 'butt', 'dash midline stays square-ended, distinct from dot mode');
chart.destroy();
console.log('OK — wheel controls, crosshair, level placement/cancellation, and rectangle dot/dash rendering');
