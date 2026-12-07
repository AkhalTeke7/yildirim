/**
 * End-to-end check of Send to journal on the *real* dashboard page:
 * the button sits in the chart topbar, the dialog previews the canvas, and saving
 * posts a journal entry whose note carries a session and a clock — the two fields
 * the trader is not asked to type.
 *
 * Needs the preview server running (see tools/preview-dashboard.mjs):
 *   PORT=8080 node tools/preview-dashboard.mjs &
 *   node --experimental-default-type=module tools/tests/send-to-journal.mjs
 */
import assert from 'node:assert/strict';
import { JSDOM } from 'jsdom';

const BASE = 'http://127.0.0.1:8080';
await fetch(`${BASE}/api/markets/panes/layout`, {
  method: 'POST', headers: {'content-type': 'application/json'}, body: JSON.stringify({layout: 'single'}),
});
const html = await (await fetch(`${BASE}/`)).text();
const dom = new JSDOM(html, { url: BASE, pretendToBeVisual: true, runScripts: 'outside-only' });
const { window } = dom;

for (const key of ['window', 'document', 'navigator', 'localStorage', 'HTMLElement', 'Element', 'Node', 'getComputedStyle',
  'requestAnimationFrame', 'cancelAnimationFrame', 'Event', 'CustomEvent', 'MouseEvent', 'PointerEvent', 'DOMRect', 'Blob']) {
  Object.defineProperty(globalThis, key, { value: window[key], configurable: true, writable: true });
}
globalThis.ResizeObserver = class { observe() {} unobserve() {} disconnect() {} };
globalThis.IntersectionObserver = class { observe() {} unobserve() {} disconnect() {} };
window.ResizeObserver = globalThis.ResizeObserver;
window.IntersectionObserver = globalThis.IntersectionObserver;
window.requestAnimationFrame = (cb) => setTimeout(() => cb(Date.now()), 16);
window.cancelAnimationFrame = (id) => clearTimeout(id);

const size = { width: 1000, height: 560 };
Object.defineProperties(window.HTMLElement.prototype, {
  clientWidth: { get() { return this.classList?.contains('chart') ? size.width : 600; }, configurable: true },
  clientHeight: { get() { return this.classList?.contains('chart') ? size.height : 400; }, configurable: true },
  offsetWidth: { get() { return 180; }, configurable: true },
  offsetHeight: { get() { return 32; }, configurable: true },
});
window.HTMLElement.prototype.getBoundingClientRect = function rect() {
  const width = this.clientWidth || 600; const height = this.clientHeight || 400;
  return { x: 0, y: 0, left: 0, top: 0, right: width, bottom: height, width, height, toJSON() { return this; } };
};
const ctx = new Proxy({ measureText: () => ({ width: 32 }), getImageData: () => ({ data: [0, 0, 0, 255] }) }, {
  get: (target, key) => (key in target ? target[key] : () => {}),
  set: (target, key, value) => { target[key] = value; return true; },
});
window.HTMLCanvasElement.prototype.getContext = () => ctx;
window.HTMLCanvasElement.prototype.toBlob = (cb) => cb(new window.Blob([]));
// jsdom cannot rasterise, so stand in for the PNG the browser would produce.
window.HTMLCanvasElement.prototype.toDataURL = () => 'data:image/png;base64,iVBORw0KGgo=';

window.localStorage.setItem('yildirim.token', 'preview');
const nodeFetch = globalThis.fetch;
// Every request is recorded so the test can assert what was posted, not merely
// that a toast appeared.
const posted = [];
globalThis.fetch = async (input, init) => {
  const url = typeof input === 'string' ? (input.startsWith('http') ? input : BASE + input) : input;
  if (init?.body && /\/api\/journal\/trades$/.test(String(url))) {
    try { posted.push(JSON.parse(init.body)); } catch { posted.push(init.body); }
  }
  return nodeFetch(url, init);
};
globalThis.WebSocket = class { constructor() { this.readyState = 0; } addEventListener() {} send() {} close() {} };

const wait = (ms = 60) => new Promise((resolve) => setTimeout(resolve, ms));
const bus = await import('../../app/src/main/assets/remote/js/bus.js');
const marketsView = (await import('../../app/src/main/assets/remote/js/views/markets.js')).default;
const root = window.document.createElement('div');
window.document.body.append(root);
const cleanup = await marketsView({ bus, session: {}, socket: {}, features: [], status: null }, root, {});

async function until(check, label, timeout = 8000) {
  const started = Date.now();
  while (Date.now() - started < timeout) {
    if (check()) return;
    await wait(80);
  }
  throw new Error(`timed out waiting for ${label}`);
}
const all = (selector) => [...root.querySelectorAll(selector)];
const docAll = (selector) => [...window.document.querySelectorAll(selector)];

// The button exists beside Replay, in the chart's own topbar.
await until(() => all('button').some((b) => b.getAttribute('aria-label') === 'Send to journal'), 'the Send to journal button');
const journalButton = all('button').find((b) => b.getAttribute('aria-label') === 'Send to journal');
assert(journalButton, 'the Journal button is drawn');
assert(journalButton.classList.contains('chart-journal-button'), 'it carries its own class');
// It belongs with the chart's action buttons, next to Replay — that is where the
// phone puts it too (the chart rail, beside the alert line).
assert(root.querySelector('.chart-toolbar__tools').contains(journalButton), 'it lives in the chart action bar');
assert(root.querySelector('.chart-toolbar__tools').contains(all('button').find((b) => b.getAttribute('aria-label') === 'Replay backtest')),
  'and the Replay button is its neighbour');
assert(/journal/i.test(journalButton.title), 'the tooltip names the action');

// Opening it previews the chart and promises the auto-filled stamp.
journalButton.click();
await wait(200);
const dialog = docAll('.modal').pop();
assert(dialog, 'the Send to journal dialog opens');
assert(/Send to journal/.test(dialog.textContent), 'the dialog is titled for the action');
const preview = dialog.querySelector('.send-journal__preview img');
assert(preview, 'the chart snapshot is previewed');
assert(preview.getAttribute('src').startsWith('data:image/png'), 'the preview is the canvas image, not a placeholder');
assert(/Session and time are filled in/i.test(dialog.textContent), 'the dialog says the stamp is automatic');

// No date, time or session field is asked for: that is the whole point.
assert.equal(dialog.querySelector('input[type="date"]'), null, 'no date field is asked for');
assert.equal(dialog.querySelector('input[type="time"]'), null, 'no time field is asked for');
assert.equal(dialog.querySelector('select'), null, 'no session picker is asked for');

// A note is the only optional input, and it is optional.
const note = dialog.querySelector('textarea');
assert(note, 'a note can be typed');
note.value = 'Waiting for the retest';

// The strategy picker is filled from the phone's own list when the dialog opens.
await until(() => dialog.querySelectorAll('.send-journal__strategies .chip').length > 0, 'the strategy chips');
const chips = [...dialog.querySelectorAll('.send-journal__strategies .chip')];
assert(chips.length > 0, 'strategies are offered');
assert(chips.some((chip) => chip.textContent.includes('BOS retest')), "the journal's own list is used");
// Picking one is what gets posted. The row re-renders on click, so re-query.
const pickedName = chips[0].textContent;
chips[0].click();
await wait(80);
const after = [...dialog.querySelectorAll('.send-journal__strategies .chip')];
assert(after.some((chip) => chip.textContent === pickedName && chip.classList.contains('chip--active')),
  'a chip toggles on');

const pin = docAll('.modal button').find((b) => b.textContent.trim() === 'Pin to journal');
assert(pin, 'the dialog has a save button');
pin.click();
await until(() => posted.length > 0, 'the journal POST');

const entry = posted[0];
assert(entry, 'an entry was posted');
// The fixture chart carries a position tool, so the direction and its levels come
// off that tool — never from a form field.
assert(['Long', 'Short', 'Analysis'].includes(entry.direction), `a direction is derived (${entry.direction})`);
// The fixture's box has already reached its target inside the box, so the sheet
// files the verdict the chart shows. A box still running files as OPEN with an
// empty exit and an empty P&L; neither is ever a win or a loss.
assert(['OPEN', 'ANALYSIS', 'WIN', 'LOSS', 'BE'].includes(entry.result), `the result is stated (${entry.result})`);
if (entry.result === 'OPEN' || entry.result === 'ANALYSIS') {
  assert.equal(entry.exit, '', 'an open idea files no exit');
  assert.equal(entry.pnl, '', 'an open idea files no P&L');
} else {
  assert(entry.exit, 'a decided trade files the price it closed at');
  assert(/^[+-]?\d/.test(entry.pnl), `a decided trade files a P&L (${entry.pnl})`);
}
if (entry.direction !== 'Analysis') {
  assert(entry.entry, 'the entry price comes off the position tool');
  assert(entry.target, 'the target comes off the position tool');
  assert(/^\d+(\.\d+)?$/.test(entry.target), `the target is a number, not a placeholder (${entry.target})`);
}
assert(/^Waiting for the retest\n/.test(entry.note), 'the typed note is kept, first line');
// The session and the clock are appended by the dashboard, not typed by anyone.
const stampLine = entry.note.split('\n')[1] || '';
assert(/^(Sydney|Tokyo|London|New York|Closed)( \+ (Sydney|Tokyo|London|New York))* · \d{2}:\d{2}$/.test(stampLine),
  `the note ends with a session and a clock (${JSON.stringify(stampLine)})`);
assert(/^\d{4}-\d{2}-\d{2}$/.test(entry.journalDate), 'the date is filled in too');
// The stop is posted as its own field, not only drawn on the picture.
if (entry.direction !== 'Analysis') {
  assert(entry.stop, 'the stop price is filed with the entry');
  assert(/^\d+(\.\d+)?$/.test(entry.stop), `the stop is a number (${entry.stop})`);
  // With no number typed, the plan's R:R becomes the percentage.
  if (entry.pnl) assert(/%$/.test(entry.pnl) || /^[+\-]?\d/.test(entry.pnl), `pnl is a value (${entry.pnl})`);
  if (entry.pnl) assert(entry.pnl.endsWith('%'), `a plan without a typed pnl files as a percent (${entry.pnl})`);
}
assert(entry.strategies && entry.strategies.length > 0, 'a strategy is always filed, so Analyze can group it');
assert.equal(entry.strategies[0], pickedName, 'the picked strategy is the one filed');
assert.equal(entry.images.length, 1, 'the snapshot rides along with the entry');
assert(entry.images[0].src.startsWith('data:image/png'), 'as an image, not a path');
// Tags carry the session for the journal filters.
if (!/^Closed · /.test(stampLine)) {
  assert(/session:[A-Z]/.test(entry.tags), `the session is tagged for filtering (${entry.tags})`);
}
// Printed so the values are reviewable, not merely asserted.
console.log('  filed:', JSON.stringify({
  direction: entry.direction, entry: entry.entry, stop: entry.stop, exit: entry.exit,
  risk: entry.risk, pnl: entry.pnl, strategies: entry.strategies,
}));
console.log('OK — Send to journal: action-bar button, canvas preview, note kept, session and clock filled in, levels + strategy filed');
await cleanup?.();
window.close();
