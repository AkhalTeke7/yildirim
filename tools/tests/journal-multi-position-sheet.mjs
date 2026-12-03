/**
 * The Send to journal sheets with several position boxes on the chart.
 *
 * `journal-position-result.mjs` pins the combined verdict; this drives the two
 * real sheets (Classic's `views/send-to-journal.js` and Bento's
 * `bento/flows.js`) with a chart carrying two position tools and reads what
 * they show and what they POST. The phone settles a multi-position entry from
 * the `boxes` that ride along, so a sheet that dropped them would file an entry
 * the journal settles against one box's levels only.
 *
 *   node tools/tests/journal-multi-position-sheet.mjs
 */
import assert from 'node:assert/strict';
import { JSDOM } from 'jsdom';

const dom = new JSDOM('<!doctype html><html><body></body></html>', { url: 'http://127.0.0.1:8080/', pretendToBeVisual: true });
const { window } = dom;
for (const key of ['window', 'document', 'navigator', 'localStorage', 'HTMLElement', 'Element', 'Node', 'getComputedStyle',
  'requestAnimationFrame', 'cancelAnimationFrame', 'Event', 'CustomEvent', 'MouseEvent', 'PointerEvent', 'KeyboardEvent',
  'DOMRect', 'Blob', 'File', 'FileReader', 'Image', 'HTMLCanvasElement', 'HTMLImageElement']) {
  Object.defineProperty(globalThis, key, { value: window[key], configurable: true, writable: true });
}
globalThis.ResizeObserver = class { observe() {} unobserve() {} disconnect() {} };
globalThis.IntersectionObserver = globalThis.ResizeObserver;
window.ResizeObserver = globalThis.ResizeObserver;
window.IntersectionObserver = globalThis.ResizeObserver;
window.requestAnimationFrame = (cb) => setTimeout(() => cb(Date.now()), 16);
window.cancelAnimationFrame = (id) => clearTimeout(id);
// jsdom cannot rasterise, so stand in for the PNG the browser would produce.
const ctx = new Proxy({ measureText: () => ({ width: 32 }) }, {
  get: (target, key) => (key in target ? target[key] : () => {}),
  set: (target, key, value) => { target[key] = value; return true; },
});
window.HTMLCanvasElement.prototype.getContext = () => ctx;
window.HTMLCanvasElement.prototype.toDataURL = () => 'data:image/png;base64,iVBORw0KGgo=';
window.HTMLCanvasElement.prototype.toBlob = (cb) => cb(new window.Blob([]));

const posted = [];
globalThis.fetch = async (input, init = {}) => {
  const path = typeof input === 'string' ? input : String(input?.url || '');
  if (init.body && /\/api\/journal\/trades$/.test(path)) posted.push(JSON.parse(init.body));
  const body = /\/api\/sessions/.test(path) ? { now: 'London' }
    : /\/api\/journal\/strategies/.test(path) ? { strategies: ['Breakout'] }
      : /\/api\/journal\/folders/.test(path) ? { folders: [] }
        : { id: 7 };
  return { ok: true, status: 200, statusText: 'OK', text: async () => JSON.stringify(body) };
};

const wait = (ms = 40) => new Promise((resolve) => setTimeout(resolve, ms));
const { positionTrace } = await import('../../app/src/main/assets/remote/js/drawing/position-trace.js');
const { openSendToJournal } = await import('../../app/src/main/assets/remote/js/views/send-to-journal.js');
const { openSendToJournalSheet } = await import('../../app/src/main/assets/remote/js/bento/flows.js');

const BAR = 60_000;
/** The chart module's own contract, with the verdicts read exactly as chart.js reads them. */
function chartOf(drawings, candles) {
  return {
    getDrawings: () => drawings.map((d) => ({ ...d })),
    getPositionVerdicts() {
      const out = {};
      for (const d of drawings) {
        if (!Number.isFinite(d.stopPrice)) continue;
        const trace = positionTrace(candles, d.t1, d.p1, d.p2, d.stopPrice, BAR, d.t2);
        if (trace) out[d.id] = trace;
      }
      return out;
    },
    toImageDataUrl: () => 'data:image/png;base64,iVBORw0KGgo=',
  };
}
const snapshotOf = (candles) => ({
  symbol: 'OANDA:XAUUSD', pair: 'Gold / USD', interval: '1', intervalLabel: 'M1',
  precision: 2, candles, replay: false,
});

const openers = [
  { name: 'Classic', open: (chart, snapshot) => openSendToJournal({ chart, snapshot }) },
  { name: 'Bento', open: (chart, snapshot) => openSendToJournalSheet({ toast: () => {} }, { chart, snapshot }) },
];

/** Opens the sheet, reads what it shows, pins it, and returns the posted entry. */
async function file(opener, drawings, candles) {
  const before = posted.length;
  opener.open(chartOf(drawings, candles), snapshotOf(candles));
  await wait(120);
  const pins = [...window.document.querySelectorAll('button')]
    .filter((b) => b.textContent.trim() === 'Pin to journal' && !b.disabled);
  const pin = pins[pins.length - 1];
  assert(pin, `${opener.name}: the sheet has a save button`);
  // What this sheet shows — not the toasts earlier cases left on the page.
  let panel = pin;
  while (panel.parentElement && panel.parentElement !== window.document.body) panel = panel.parentElement;
  const text = panel.textContent;
  pin.click();
  const started = Date.now();
  while (posted.length === before) {
    if (Date.now() - started > 5000) throw new Error(`${opener.name}: nothing was posted`);
    await wait(40);
  }
  return { text, payload: posted[posted.length - 1] };
}

// Bar 1 stops the first box (99) and fills the second; nothing reaches the
// second box's own levels, so it is still running at the newest candle.
const bars = [
  { t: 0, o: 100, h: 100.5, l: 99.5, c: 100 },
  { t: BAR, o: 100, h: 100.8, l: 98.5, c: 99 },
  { t: 2 * BAR, o: 99, h: 100.2, l: 98.8, c: 99.5 },
];
const stopped = { id: 'a', tool: 'long', t1: 0, t2: 3 * BAR, p1: 100, p2: 110, stopPrice: 99 };
const running = { id: 'b', tool: 'long', t1: BAR, t2: 10 * BAR, p1: 99, p2: 108, stopPrice: 95 };

for (const opener of openers) {
  // ---- a stopped box beside a running one
  {
    const { text, payload } = await file(opener, [stopped, running], bars);
    assert.match(text, /1 of 2 boxes closed/, `${opener.name}: the sheet says how many boxes closed`);
    assert.match(text, /-1\.00R so far/, `${opener.name}: the sheet says what the closed box earned`);
    assert.equal(payload.result, 'OPEN', `${opener.name}: a partly closed group files as OPEN`);
    assert.equal(payload.exit, '', `${opener.name}: no exit is invented for an open entry`);
    assert.equal(payload.pnl, '', `${opener.name}: no P&L is filed for an open entry`);
    assert.equal(payload.direction, 'Long');
    assert.equal(payload.entry, '100.00');
    assert.equal(payload.stop, '99.00');
    assert.equal(payload.target, '110.00');
    assert.equal(payload.boxes.length, 2, `${opener.name}: every box rides along`);
    const [a, b] = payload.boxes;
    assert.deepEqual(
      { closed: a.closed, outcome: a.outcome, rMultiple: a.rMultiple, price: a.price, filled: a.filled },
      { closed: true, outcome: 'stop', rMultiple: -1, price: 99, filled: true },
      `${opener.name}: the stopped box keeps its own result`,
    );
    assert.deepEqual(
      { closed: b.closed, outcome: b.outcome, rMultiple: b.rMultiple, filled: b.filled },
      { closed: false, outcome: 'open', rMultiple: null, filled: true },
      `${opener.name}: the running box is still open`,
    );
  }

  // ---- the rest of the group closes: the entry is the sum of both boxes
  {
    const both = [bars[0], bars[1], { t: 2 * BAR, o: 99, h: 108.5, l: 98.8, c: 108 }];
    const { text, payload } = await file(opener, [stopped, running], both);
    assert.match(text, /1\.25R/, `${opener.name}: the combined R is shown`);
    assert.equal(payload.result, 'WIN', `${opener.name}: +1.25R in total is a win`);
    assert.equal(payload.pnl, '+1.25%', `${opener.name}: the P&L is the combined R at 1R = 1%`);
    assert.equal(payload.exit, '', `${opener.name}: a group has no single exit price`);
    assert.equal(payload.boxes.length, 2);
    assert.deepEqual(payload.boxes.map((box) => [box.closed, box.outcome, box.rMultiple]),
      [[true, 'stop', -1], [true, 'target', 2.25]], `${opener.name}: both boxes keep their own result`);
  }

  // ---- one box is the trade itself: the columns are enough, no box list
  {
    const { payload } = await file(opener, [stopped], bars);
    assert.equal(payload.result, 'LOSS');
    assert.equal(payload.exit, '99.00');
    assert.equal(payload.pnl, '-1.00%');
    assert.equal('boxes' in payload, false, `${opener.name}: a single box files no box list`);
  }

  // ---- a sibling the price never reached: the entry is still not decided (a box
  //      that never filled has no trade to settle), and the stop is still not lost
  {
    const never = { ...running, p1: 120, p2: 130, stopPrice: 115 };
    const { text, payload } = await file(opener, [stopped, never], bars);
    assert.match(text, /1 of 2 boxes closed/, `${opener.name}: the stopped box is still counted`);
    assert.match(text, /-1\.00R so far/, `${opener.name}: and still earns its -1R`);
    assert.equal(payload.result, 'OPEN', `${opener.name}: an unfilled sibling keeps the entry open`);
    assert.equal(payload.pnl, '', `${opener.name}: nothing is filed as a result`);
    assert.equal(payload.boxes.length, 2);
    assert.equal(payload.boxes[1].filled, false, `${opener.name}: the unfilled box is filed as unfilled`);
    assert.equal(payload.boxes[1].closed, false);
    assert.equal(payload.boxes[0].closed, true, `${opener.name}: the stopped box is still recorded`);
  }
}

console.log('OK — both sheets file every box of a multi-position entry, and a partly closed group as OPEN');
