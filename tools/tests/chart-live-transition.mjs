/** Deterministic animation frames against the real web renderer. Requires jsdom. */
import assert from 'node:assert/strict';
import { JSDOM } from 'jsdom';

const dom = new JSDOM('<!doctype html><body></body>', { url: 'http://phone.test' });
for (const key of ['window', 'document', 'navigator']) Object.defineProperty(globalThis, key, { value: dom.window[key], configurable: true });
globalThis.ResizeObserver = class { observe() {} disconnect() {} };
let now = 0; let nextId = 1; const frames = new Map();
Object.defineProperty(window.performance, 'now', { value: () => now });
window.requestAnimationFrame = (fn) => { const id = nextId++; frames.set(id, fn); return id; };
window.cancelAnimationFrame = (id) => frames.delete(id);
const fills = []; const texts = [];
const drawing = {
  measureText: () => ({ width: 20 }),
  getImageData: () => ({ data: [0, 0, 0, 255] }),
  fillRect: (...args) => fills.push({ color: drawing.fillStyle, args }),
  fillText: (text) => texts.push(text),
};
const context = new Proxy(drawing, { get: (obj, key) => obj[key] ?? (() => {}), set: (obj, key, val) => { obj[key] = val; return true; } });
dom.window.HTMLCanvasElement.prototype.getContext = () => context;
const { createChart, LiveCandleTransition } = await import('../../app/src/main/assets/remote/js/chart.js');
const step = (time) => {
  now = time;
  const todo = [...frames.values()]; frames.clear(); fills.length = 0; texts.length = 0;
  todo.forEach((fn) => fn(time));
};
const t = new LiveCandleTransition(200);
t.update(1, 100, 0); assert.equal(t.value(0), 100); assert.equal(t.running(0), false);
t.update(1, 110, 0); assert.equal(t.value(0), 100); assert.equal(t.value(100), 107.5);
t.update(1, 90, 100); assert.equal(t.value(100), 107.5, 'retarget starts from the displayed frame');
assert.equal(t.value(300), 90); assert(!t.running(300));
t.update(2, 150, 301); assert.equal(t.value(301), 150, 'new candles snap instead of interpolating across bars');
t.update(2, 151, 302, true); assert.equal(t.value(302), 151, 'symbol/interval changes snap');
t.reset(); assert.equal(t.value(303), null);

const root = document.createElement('div');
Object.defineProperties(root, { clientWidth: { value: 800 }, clientHeight: { value: 400 } });
document.body.append(root);
const chart = createChart(root);
chart.setStyle({ background: '#111111', bull: '#00ee00', bear: '#ff0000' });
const candles = Array.from({ length: 80 }, (_, i) => ({ t: 1700000000000 + i * 60000, o: 100, c: 100, h: 130, l: 70, v: 0 }));
const original = { symbol: 'XAUUSD', interval: '1', candles };
chart.update(original); step(0);
const changed = candles.map((c, i) => i === candles.length - 1 ? { ...c, c: 110 } : c);
chart.update({ ...original, candles: changed });
const bodyY = () => fills.filter((item) => item.color === '#00ee00' && item.args[2] > 1).at(-1)?.args[1];
step(1); const startY = bodyY();
step(110); const middleY = bodyY();
assert(texts.some((text) => typeof text === 'string' && /^110(?:\.0+)?$/.test(text)), `axis label shows the actual latest close: ${texts}`);
step(230); const endY = bodyY();
assert(Number.isFinite(startY) && Number.isFinite(middleY) && Number.isFinite(endY), 'last candle is drawn');
assert(startY > middleY && middleY > endY, `last candle animates on successive frames: ${startY}, ${middleY}, ${endY}`);
assert.equal(frames.size, 0, 'animation stops scheduling frames at rest');
assert.equal(changed.at(-1).c, 110, 'incoming candle data is never modified');
const next = [...changed.slice(1), { t: changed.at(-1).t + 60000, o: 120, c: 120, h: 130, l: 70, v: 0 }];
chart.update({ ...original, candles: next }); step(240);
assert.equal(frames.size, 0, 'bar rollover does not animate from the preceding bar');
chart.update({ ...original, interval: '5', candles: changed }); step(250);
assert.equal(frames.size, 0, 'timeframe changes do not animate across series');
chart.destroy();
assert.equal(frames.size, 0, 'destroy cancels pending animation');
console.log('OK — live candle visual interpolation, retargeting, rollover, interval reset and frame cleanup');
