/** npm install --no-save --package-lock=false jsdom
 * node --experimental-default-type=module tools/tests/chart-split-mirror.mjs
 *
 * Split view mirrors two things onto the sibling panes: the sheet while a
 * gesture is still moving (so a fib appears on every timeframe as it is drawn,
 * not only on release), and the hovered pane's crosshair (same timestamp, same
 * price, each pane on its own scale), and a narrow time box stays visible when
 * projected onto a much coarser interval. This drives the real canvas renderer
 * and checks the live draft/cancel callbacks, a visible/selectable narrow
 * rectangle and its left-edge resize on a coarse chart, plus a mirrored
 * crosshair's guide and axis chips without any local pointer.
 */
import assert from 'node:assert/strict';
import { JSDOM } from 'jsdom';
const dom = new JSDOM('<!doctype html><body></body>', { url: 'http://phone.test' });
for (const key of ['window', 'document', 'navigator']) Object.defineProperty(globalThis, key, { value: dom.window[key], configurable: true });
globalThis.ResizeObserver = class { observe() {} disconnect() {} };
window.requestAnimationFrame = fn => window.setTimeout(fn, 1); window.cancelAnimationFrame = window.clearTimeout;
let texts = [];
const mirroredBoxes = [];
const raw = {
  measureText: () => ({ width: 40 }),
  getImageData: () => ({ data: [0, 0, 0, 255] }),
  fillText: (s) => texts.push(String(s)),
  strokeRect: (x, y, width, height) => {
    if (ctx.strokeStyle === '#cc3344') mirroredBoxes.push({ x, y, width: Math.abs(width), height: Math.abs(height) });
  },
};
const ctx = new Proxy(raw, { get: (o, k) => o[k] ?? (() => {}), set: (o, k, v) => { o[k] = v; return true; } });
dom.window.HTMLCanvasElement.prototype.getContext = () => ctx;
dom.window.HTMLCanvasElement.prototype.setPointerCapture = () => {};
const { createChart } = await import('../../app/src/main/assets/remote/js/chart.js');
const root = document.createElement('div');
Object.defineProperties(root, { clientWidth: { value: 900 }, clientHeight: { value: 500 } });
document.body.append(root);
let commits = []; let live = []; let hover;
const chart = createChart(root, {
  onHover: value => { hover = value; },
  onDrawingsChange: (d) => commits.push(structuredClone(d)),
  onDrawingsLive: (d) => live.push(structuredClone(d)),
});
const cv = root.querySelector('canvas');
const wait = () => new Promise(r => setTimeout(r, 20));
function p(type, x, y) { const e = new window.MouseEvent(type, { button: 0, clientX: x, clientY: y, bubbles: true }); Object.defineProperty(e, 'pointerId', { value: 1 }); cv.dispatchEvent(e); }
const bars = Array.from({ length: 300 }, (_, i) => ({ t: 1700000000000 + i * 60000, o: 100, c: 100, h: 110, l: 90, v: 0 }));
chart.update({ symbol: 'XAUUSD', interval: '1', candles: bars });
await wait();

// The shared drawing remains visible on a much coarser sibling timeframe. A
// ten-minute rectangle spans less than one pixel on a five-hour chart unless
// the renderer preserves a small visual minimum.
const highRoot = document.createElement('div');
Object.defineProperties(highRoot, { clientWidth: { value: 900 }, clientHeight: { value: 500 } });
document.body.append(highRoot);
let highSelection = null;
let highCommits = [];
const highChart = createChart(highRoot, {
  onSelectionChange: drawing => { highSelection = drawing; },
  onDrawingsChange: drawings => { highCommits.push(structuredClone(drawings)); },
});
const fiveHourBars = Array.from({ length: 300 }, (_, i) => ({
  t: bars[0].t + i * 5 * 60 * 60_000, o: 100, c: 100, h: 110, l: 90, v: 0,
}));
const narrowBox = {
  id: 'narrow-box', tool: 'rect', t1: fiveHourBars[280].t, t2: fiveHourBars[280].t + 10 * 60_000,
  p1: 105, p2: 95, color: '#cc3344', fillColor: '#cc3344', fillOpacity: 0.16,
};
highChart.update({ symbol: 'XAUUSD', interval: '5H', candles: fiveHourBars });
highChart.setMirrorDrawings([narrowBox]);
await wait();
assert.ok(mirroredBoxes.some(box => box.width >= 4),
  `a shared rectangle has a visible minimum width on a coarse sibling timeframe (got ${mirroredBoxes.map(box => box.width.toFixed(2)).join(', ')})`);
const visibleBox = mirroredBoxes.at(-1);
const highCanvas = highRoot.querySelector('canvas');
const highPointer = (type, x, y) => {
  const event = new window.MouseEvent(type, { button: 0, clientX: x, clientY: y, bubbles: true });
  Object.defineProperty(event, 'pointerId', { value: 11 });
  highCanvas.dispatchEvent(event);
};
const boxCenterY = visibleBox.y + visibleBox.height / 2;
highPointer('pointerdown', visibleBox.x + visibleBox.width / 2, boxCenterY);
highPointer('pointerup', visibleBox.x + visibleBox.width / 2, boxCenterY);
await wait();
assert.equal(highSelection?.id, narrowBox.id, 'the visible minimum-width box remains selectable');
// A click on the displayed left edge must resize the left timestamp, not the
// coincident raw-coordinate edge on the right of a subpixel rectangle.
highPointer('pointerdown', visibleBox.x, boxCenterY);
highPointer('pointermove', visibleBox.x - 15, boxCenterY);
highPointer('pointerup', visibleBox.x - 15, boxCenterY);
await wait();
const resizedNarrowBox = highChart.getDrawings().find(drawing => drawing.id === narrowBox.id);
assert.notEqual(resizedNarrowBox.t1, narrowBox.t1, 'the displayed left edge targets the first time anchor');
assert.equal(resizedNarrowBox.t2, narrowBox.t2, 'left-edge resize does not move the opposite time anchor');
assert.equal(highCommits.length, 1, 'edge resize commits the selected drawing once');

// A sibling's sheet lands without touching history or the commit stream.
const sheet = [{ id: 'sib', tool: 'h', t1: bars[100].t, p1: 102, t2: bars[100].t, p2: 102 }];
chart.setMirrorDrawings(sheet);
await wait();
assert.equal(commits.length, 0, 'a mirrored sheet is not a local edit');
chart.undo();
await wait();
assert.equal(commits.length, 0, 'a mirrored sheet leaves the undo stack alone');
chart.setMirrorDrawings([]);
await wait();

// A drag reports itself while it moves: the mirrors see the fib before release.
chart.setTool('fib');
p('pointerdown', 300, 150);
p('pointermove', 420, 260);
await wait();
assert.ok(live.length >= 1, 'a moving gesture reports its draft live');
let draft = live.at(-1).find(d => d.tool === 'fib');
assert.ok(draft, 'the live list carries the fib being drawn');
assert.equal(commits.length, 0, 'nothing is committed mid-drag');
const first = { t2: draft.t2, p2: draft.p2 };
p('pointermove', 520, 320);
await wait();
draft = live.at(-1).find(d => d.tool === 'fib');
assert.notEqual(draft.t2, first.t2, 'the live draft follows the pointer');
assert.notEqual(draft.p2, first.p2);
p('pointerup', 520, 320);
await wait();
assert.equal(commits.length, 1, 'release commits exactly once');
assert.equal(commits.at(-1).length, 1);
assert.equal(commits.at(-1)[0].tool, 'fib');
assert.equal(commits.at(-1)[0].id, draft.id, 'the committed fib is the mirrored draft');

// A cancelled gesture owes the mirrors their final, draft-free list.
chart.setTool('fib');
const liveBefore = live.length;
p('pointerdown', 250, 160);
p('pointermove', 350, 200);
await wait();
assert.ok(live.length > liveBefore, 'the second drag reports live too');
cv.dispatchEvent(new window.KeyboardEvent('keydown', { key: 'Escape', bubbles: true }));
await wait();
assert.equal(commits.length, 1, 'Escape commits nothing');
assert.deepEqual(live.at(-1).map(d => d.id), commits.at(-1).map(d => d.id), 'the cancel leaves the mirrors on the committed sheet');

// A mirrored crosshair paints its guide and both chips with no local pointer.
chart.setTool('none');
cv.dispatchEvent(new window.MouseEvent('mouseleave', { bubbles: true }));
await wait();
texts = [];
await wait();
const painted = texts.length;
chart.setCrosshairMirror({ t: bars[260].t, p: 105 });
await wait();
assert.ok(texts.length > painted, 'the mirrored crosshair paints its chips');
assert.ok(texts.some(s => s.startsWith('105')), 'the mirrored price chip shows the mirrored price');
assert.ok(texts.some(s => /Nov/.test(s)), 'the mirrored time chip shows the mirrored timestamp');
// Cross-timeframe projection: the future gap has no OHLC, but it is a real
// cursor coordinate. An independently panned/zoomed sibling keeps both guides.
p('pointermove', 807, 100); await wait();
assert(hover.time > bars.at(-1).t && hover.candle === null);
const time = hover.time;
p('pointermove', 808, 100); await wait();
assert(hover.time > time, 'sub-bar movement reaches the mirror');
chart.update({ symbol: 'XAUUSD', interval: '1H', candles: bars.map((bar,i) => ({ ...bar, t: bars[0].t + i*3600000 })) });
texts = [];
chart.setCrosshairMirror({ t: time, p: 130 }); await wait();
assert(texts.some(s => s.startsWith('← ')) && texts.some(s => s.startsWith('↑130')), 'time and price outside the plot are identified on their respective edges');
chart.setCrosshairMirror(null);
await wait();

console.log('OK — narrow drawings stay visible, selectable and resizable across timeframes; drafts and crosshairs mirror');
