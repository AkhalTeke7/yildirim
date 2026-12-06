/** npm install --no-save --package-lock=false jsdom
 * node --experimental-default-type=module tools/tests/chart-split-mirror.mjs
 *
 * Split view mirrors two things onto the sibling panes: the sheet while a
 * gesture is still moving (so a fib appears on every timeframe as it is drawn,
 * not only on release), and the hovered pane's crosshair (same timestamp, same
 * price, each pane on its own scale). This drives the real canvas renderer and
 * checks both primitives: the live callback fires frame by frame with the draft
 * in it, a cancel owes the mirrors a draft-free list, and a mirrored crosshair
 * paints its guide and both axis chips without any local pointer.
 */
import assert from 'node:assert/strict';
import { JSDOM } from 'jsdom';
const dom = new JSDOM('<!doctype html><body></body>', { url: 'http://phone.test' });
for (const key of ['window', 'document', 'navigator']) Object.defineProperty(globalThis, key, { value: dom.window[key], configurable: true });
globalThis.ResizeObserver = class { observe() {} disconnect() {} };
window.requestAnimationFrame = fn => window.setTimeout(fn, 1); window.cancelAnimationFrame = window.clearTimeout;
let texts = [];
const raw = { measureText: () => ({ width: 40 }), getImageData: () => ({ data: [0, 0, 0, 255] }), fillText: (s) => texts.push(String(s)) };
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

console.log('OK — a drag mirrors live onto sibling panes and the hovered crosshair answers on them too');
