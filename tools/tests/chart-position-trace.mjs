import assert from 'node:assert/strict';
import { JSDOM } from 'jsdom';
import { positionTrace } from '../../app/src/main/assets/remote/js/drawing/position-trace.js';

// ── The engine, on its own ───────────────────────────────────────────────────
// Candle = 1000ms. Entry 100, target 110, stop 90 around it.
const sample = [{ t: 1000, o: 98, h: 105, l: 95, c: 101 }, { t: 2000, o: 101, h: 98, l: 94, c: 96 }, { t: 3000, o: 96, h: 99, l: 94, c: 97 }];
const trace = (bars, start, entry = 100, target = 110, stop = 90, end) => positionTrace(bars, start, entry, target, stop, 1000, end);

assert.equal(trace(sample, 2000), null, 'old touch before position does not activate it');
assert.equal(trace(sample, 4000), null, 'future position is not activated');
assert.deepEqual(trace(sample, 1500), {
  touchTime: 1500, priceTime: 3000, price: 97, closed: false, outcome: 'open', rMultiple: -0.3,
});
assert.equal(trace([], 1000), null);
assert.equal(trace(sample, 1000, NaN), null);
assert.equal(trace(sample.slice(1), 1000), null, 'missing history does not invent an entry touch');

// ── The box has a clock: nothing past the right edge counts ──────────────────
// The candle that pierces the stop starts *after* the box ended. A trade closed
// at 2600 cannot be stopped by a wick at 3000.
const late = [...sample.slice(0, 2), { t: 3000, o: 96, h: 99, l: 80, c: 85 }, { t: 4000, o: 85, h: 86, l: 80, c: 82 }];
const expiredTrace = trace(late, 1500, 100, 110, 90, 2600);
assert.equal(expiredTrace.outcome, 'expired', 'a stop after the right edge is not this trade');
assert.equal(expiredTrace.price, 101, 'an expired box is marked at the last price it could know (the straddling candle\'s open)');
assert.equal(expiredTrace.closed, true, 'the clock decides the trade');
assert.equal(expiredTrace.priceTime, 2600);

// ── A stop crossed inside the box is a stop, and reads −1.00R ───────────────
const stopBar = { t: 4000, o: 96, h: 103, l: 89, c: 91 };
const stopped = trace([...sample, stopBar], 1500);
assert.deepEqual(stopped, {
  touchTime: 1500, priceTime: 4000, price: 90, closed: true, outcome: 'stop', rMultiple: -1,
});

// The user's case: stopped inside the box, price then walks all the way to the
// target. The trade is a stop — the target came after the risk was taken.
const recovers = [...sample, stopBar, { t: 5000, o: 91, h: 112, l: 100, c: 111 }, { t: 6000, o: 111, h: 120, l: 111, c: 118 }];
const stoppedThenTarget = trace(recovers, 1500);
assert.equal(stoppedThenTarget.outcome, 'stop', 'a later target cannot rewrite an earlier stop');
assert.equal(stoppedThenTarget.rMultiple, -1);
assert.equal(stoppedThenTarget.priceTime, 4000, 'the exit time is the candle that stopped it');

// Target first, stop later — a win, and the R is the plan's own reward.
const targetBar = { t: 4000, o: 96, h: 112, l: 101, c: 108 };
const hit = trace([...sample, targetBar, { t: 5000, o: 108, h: 120, l: 85, c: 86 }], 1500);
assert.equal(hit.outcome, 'target');
assert.equal(hit.price, 110);
assert.equal(hit.rMultiple, 1);

// ── One candle touching both levels books the risk (OHLC has no order) ─────
const ambiguous = trace([...sample, { t: 4000, o: 96, h: 112, l: 89, c: 100 }], 1500);
assert.equal(ambiguous.outcome, 'stop');
assert.equal(ambiguous.rMultiple, -1);

// ── Shorts mirror everything ────────────────────────────────────────────────
const shortTouched = sample.map((b, i) => (i === 2 ? { ...b, o: 96, l: 97, h: 101, c: 98 } : b));
const shortStop = trace([...shortTouched, { t: 4000, o: 98, h: 111, l: 99, c: 110 }], 2000, 100, 90, 110);
assert.deepEqual(shortStop, {
  touchTime: 3000, priceTime: 4000, price: 110, closed: true, outcome: 'stop', rMultiple: -1,
});
const shortTarget = trace([...shortTouched, { t: 4000, o: 98, h: 101, l: 89, c: 90 }], 2000, 100, 90, 110);
assert.equal(shortTarget.outcome, 'target');
assert.equal(shortTarget.rMultiple, 1);

// ── The candle holding the right edge: its stop counts, its target does not ──
// The box's right edge sits mid-candle, so that candle is only partly inside
// the window. A stop is a resting order: a wick through it stopped the
// position even though the edge sits before the candle's end.
const straddle = trace([...sample.slice(0, 2), { t: 3000, o: 99, h: 103, l: 80, c: 101 }], 1500, 100, 110, 90, 3500);
assert.equal(straddle.outcome, 'stop', 'a wick through the stop in the edge candle is a stop');
assert.equal(straddle.price, 90);
assert.equal(straddle.rMultiple, -1);
assert.equal(straddle.closed, true);

// A target inside the same candle is still refused: taking profit is a decision
// that could have been made after the box ended, so the box expires at its open.
const edgeTarget = trace([...sample.slice(0, 2), { t: 3000, o: 99, h: 115, l: 97, c: 112 }], 1500, 100, 110, 90, 3500);
assert.equal(edgeTarget.outcome, 'expired', 'a target in the edge candle is not a fill');
assert.equal(edgeTarget.price, 99, 'the box is marked at the last price it could know: the straddling open');
assert.equal(edgeTarget.closed, true);

// A short mirrors the edge rule: the edge candle's high reaching the stop is a stop.
const shortEdge = trace([...shortTouched.slice(0, 2), { t: 3000, o: 101, h: 112, l: 99, c: 100 }], 2000, 100, 90, 110, 3500);
assert.equal(shortEdge.outcome, 'stop', 'the short stop in the edge candle counts too');
assert.equal(shortEdge.rMultiple, -1);

// A close *after* the box ended cannot claim the target either.
const closeAfterEnd = trace([...sample.slice(0, 2), { t: 3000, o: 100, h: 111, l: 99, c: 110.5 }], 1500, 100, 110, 90, 3500);
assert.notEqual(closeAfterEnd.outcome, 'target', 'a close after the right edge is not a fill');
assert.equal(closeAfterEnd.outcome, 'expired');

// A completed candle that reaches the target *before* the right edge does count.
const reachedInside = trace([...sample.slice(0, 2), { t: 3000, o: 96, h: 111, l: 99, c: 108 }, { t: 4000, o: 108, h: 112, l: 107, c: 109 }], 1500, 100, 110, 90, 99_000);
assert.equal(reachedInside.outcome, 'target');
assert.equal(reachedInside.price, 110);
assert.equal(reachedInside.rMultiple, 1);

// ── Still running when the box has not closed ───────────────────────────────
const running = trace(sample, 1500, 100, 110, 90, 99_000);
assert.equal(running.outcome, 'open');
assert.equal(running.closed, false);

// An entry that was never touched has no trade to describe.
assert.equal(trace([{ t: 1000, o: 96, h: 99, l: 95, c: 97 }], 1000), null);

// ── The canvas prints the verdict ───────────────────────────────────────────
const dom = new JSDOM('<!doctype html><body></body>', { url: 'http://phone.test' });
for (const key of ['window', 'document', 'navigator']) Object.defineProperty(globalThis, key, { value: dom.window[key], configurable: true });
globalThis.ResizeObserver = class { observe() {} disconnect() {} };
window.requestAnimationFrame = (fn) => window.setTimeout(fn, 1);
window.cancelAnimationFrame = window.clearTimeout;
let fills = [], strokes = [], texts = [], dash = [], stack = [], path = [];
const raw = {
  fillStyle: '', strokeStyle: '', globalAlpha: 1, lineWidth: 1, font: '10px monospace', textAlign: 'left', textBaseline: 'alphabetic',
  measureText: (t) => ({ width: String(t).length * 6 }), getImageData: () => ({ data: [0, 0, 0, 255] }),
  fillRect(x, y, w, h) { fills.push({ x, y, w, h, color: this.fillStyle, alpha: this.globalAlpha }); },
  fillText(t, x, y) { texts.push({ t, x, y, color: this.fillStyle }); },
  beginPath() { path = []; }, moveTo(x, y) { path.push(['M', x, y]); }, lineTo(x, y) { path.push(['L', x, y]); },
  setLineDash(a) { dash = [...a]; },
  stroke() { strokes.push({ color: this.strokeStyle, dash: [...dash], path: [...path] }); },
  save() { stack.push({ fillStyle: this.fillStyle, strokeStyle: this.strokeStyle, globalAlpha: this.globalAlpha, lineWidth: this.lineWidth, dash: [...dash] }); },
  restore() { const s = stack.pop(); if (s) { Object.assign(this, s); dash = s.dash; } },
};
const ctx = new Proxy(raw, { get: (o, k) => (k in o ? o[k] : () => {}), set: (o, k, v) => { o[k] = v; return true; } });
dom.window.HTMLCanvasElement.prototype.getContext = () => ctx;
dom.window.HTMLCanvasElement.prototype.setPointerCapture = () => {};
const { createChart } = await import('../../app/src/main/assets/remote/js/chart.js');
const root = document.createElement('div');
Object.defineProperties(root, { clientWidth: { value: 900 }, clientHeight: { value: 500 } });
document.body.append(root);
const chart = createChart(root, {});
const wait = () => new Promise((r) => setTimeout(r, 40));
const start = 1700000000000, step = 60000;
// 280 flat bars, then a stop inside the box, then a recovery all the way up.
const bars = Array.from({ length: 300 }, (_, i) => (i < 280
  ? { t: start + i * step, o: 95, c: 95, h: 110, l: 90 }
  : i === 285 ? { t: start + i * step, o: 100, c: 92, h: 101, l: 88 }
    : i < 295 ? { t: start + i * step, o: 92, c: 96, h: 99, l: 91 }
      : { t: start + i * step, o: 96, c: 112, h: 115, l: 96 }));
const box = {
  id: 'long', tool: 'long', t1: bars[280].t, t2: bars[295].t,
  p1: 100, p2: 110, stopPrice: 90, color: '#123456',
  targetColor: '#14b8a6', stopColor: '#a855f7',
};
chart.update({ symbol: 'XAUUSD', interval: '1', candles: bars });
chart.setDrawings([box]);
texts = []; fills = [];
await wait();
const badges = texts.filter((n) => /^(STOP|TARGET|CLOSED|OPEN)/.test(n.t));
assert.equal(badges.length, 1, 'exactly one verdict chip per position');
assert.match(badges[0].t, /^STOP 90\.00 · -1\.00R$/, 'the box says it was stopped, in R');
// The chosen colors tint their own box zones, while the outcome badge keeps
// the fixed semantic stop tone rather than stealing the user-selected color.
assert(fills.some((f) => f.color === '#14b8a6' && f.alpha === 0.10), 'target color fills the reward zone');
assert(fills.some((f) => f.color === '#a855f7' && f.alpha === 0.10), 'stop color fills the risk zone');
assert(fills.some((f) => f.color === '#e34f57' && f.w > 20), 'verdict chip keeps the semantic stop tone');

// A target reached by a different box uses its custom tint for the zone, while
// the badge continues to use the standard semantic target green.
texts = []; fills = [];
chart.setDrawings([{ ...box, id: 'target', t1: bars[290].t, t2: bars[299].t }]);
await wait();
const targetBadge = texts.filter((n) => /^(STOP|TARGET|CLOSED|OPEN)/.test(n.t)).at(-1);
assert(targetBadge?.t.startsWith('TARGET'), 'the second box reaches its target');
assert(fills.some((f) => f.color === '#14b8a6' && f.alpha === 0.10), 'the custom target tint remains on its zone');
assert(fills.some((f) => f.color === '#22a86d' && f.w > 20), 'the target badge remains semantic green');

// The same box, retimed so it ends before the stop candle: the stop that
// happens after the right edge can no longer be this trade's exit.
texts = [];
chart.setDrawings([{ ...box, t2: bars[284].t }]);
await wait();
const after = texts.filter((n) => /^(STOP|TARGET|CLOSED|OPEN)/.test(n.t)).at(-1);
assert(!after || !after.t.startsWith('STOP'), 'a stop after the box ended is not a stop on that box');

// ── Canvas behaviour that predates the clock still holds ────────────────────
// Reward and risk zones are always shaded; the box carries no perimeter border.
const canvas = root.querySelector('canvas');
// A quiet market that never reaches either level, with a box that runs on.
const openBars = Array.from({ length: 300 }, (_, i) => ({ t: start + i * step, o: 100, c: 101, h: 104, l: 96 }));
fills = []; strokes = []; texts = [];
chart.update({ symbol: 'XAUUSD', interval: '1', candles: openBars });
chart.setDrawings([{ ...box, t1: openBars[260].t, t2: 99_000 }]);
await wait();
assert(fills.some(f => f.color === '#14b8a6' && f.alpha === 0.10), 'the open target zone stays tinted');
assert(fills.some(f => f.color === '#a855f7' && f.alpha === 0.10), 'the open stop zone stays tinted');
assert(!fills.some(f => f.color === '#676a6e'), 'the position zones no longer collapse to one neutral gray');
// A perimeter would be a stroked rect path in the drawing's own colour. Only the
// entry line may be that long, so every stroke in that colour is a 2-point line.
const ownColorStrokes = strokes.filter((s) => s.color === '#123456');
assert(ownColorStrokes.length > 0, 'the entry line is drawn');
assert(ownColorStrokes.every((s) => s.path.length <= 2), 'a position has no enclosing border');
assert(texts.filter((n) => /^(STOP|TARGET|CLOSED|OPEN)/.test(n.t)).at(-1).t.startsWith('OPEN'), 'an unbounded box is still running');

// The live arrow still follows price until the box decides the trade.
const live = openBars.map((b, i) => (i === 299 ? { ...b, o: 101, c: 104, h: 105, l: 101 } : b));
fills = []; strokes = [];
chart.setDrawings([{ ...box, t1: openBars[260].t, t2: 99_000 }]);
chart.update({ symbol: 'XAUUSD', interval: '1', candles: live });
await wait();
const arrow = strokes.filter((s) => s.color === '#ffffff' && s.dash.join(',') === '4,4').at(-1);
assert(arrow, 'an open position tracks the live price');
assert(fills.some((f) => f.color === '#20242a' && f.h > 0), 'entry-to-price area is shaded');
const openVerdict = texts.filter((n) => /^OPEN/.test(n.t)).at(-1);
assert(openVerdict, 'a running position reads OPEN');

// Closing the box keeps the arrow at its decision and never past it.
strokes = []; texts = [];
chart.setDrawings([box]);
chart.update({ symbol: 'XAUUSD', interval: '1', candles: bars });
await wait();
const closedArrow = strokes.filter((s) => s.color === '#ffffff' && s.dash.join(',') === '4,4').at(-1);
assert(closedArrow, 'a decided box still shows where it ended');

chart.destroy();
console.log('OK — position clock decides stop/target/expired, R multiples, and the on-chart verdict chip');
