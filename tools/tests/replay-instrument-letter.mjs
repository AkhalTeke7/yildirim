/**
 * The Bento replay instrument picker, driven for real.
 *
 * Two things used to be wrong with it and are pinned here:
 *   - `flower(40, {…})` passed the size as a positional argument, so every option
 *     was dropped: the mark fell back to a blank 48 px silhouette in the page's ink
 *     and no instrument could be told from another;
 *   - the glyph was an icon *name* handed to `flower({ glyph })`, which prints text.
 * A mark now wears the first letter of the instrument's own name.
 *
 *   node tools/tests/replay-instrument-letter.mjs
 */
import assert from 'node:assert/strict';
import { JSDOM } from 'jsdom';

const dom = new JSDOM('<!doctype html><html><body></body></html>', { url: 'http://127.0.0.1:8080/', pretendToBeVisual: true });
const { window } = dom;
for (const key of ['window', 'document', 'navigator', 'localStorage', 'HTMLElement', 'Element', 'Node', 'getComputedStyle',
  'requestAnimationFrame', 'cancelAnimationFrame', 'Event', 'CustomEvent', 'MouseEvent', 'PointerEvent', 'KeyboardEvent',
  'DOMRect', 'Blob', 'File', 'FileReader', 'Image', 'HTMLCanvasElement', 'HTMLImageElement', 'MutationObserver']) {
  Object.defineProperty(globalThis, key, { value: window[key], configurable: true, writable: true });
}
globalThis.ResizeObserver = class { observe() {} unobserve() {} disconnect() {} };
globalThis.IntersectionObserver = globalThis.ResizeObserver;
window.ResizeObserver = globalThis.ResizeObserver;
window.IntersectionObserver = globalThis.ResizeObserver;
window.requestAnimationFrame = (cb) => setTimeout(() => cb(Date.now()), 16);
window.cancelAnimationFrame = (id) => clearTimeout(id);

const INSTRUMENTS = [
  { code: 'EURUSD', label: 'EUR / USD', liveSymbol: 'FX_IDC:EURUSD', available: false, kind: 'fx', since: '2003-05-05' },
  { code: 'XAUUSD', label: 'Gold / USD', liveSymbol: 'OANDA:XAUUSD', available: true, kind: 'metal', since: '2003-05-05' },
  { code: 'DE40', label: 'Germany 40', liveSymbol: null, available: false, kind: 'index', since: '2003-05-05' },
];
globalThis.fetch = async (input) => {
  const path = typeof input === 'string' ? input : String(input?.url || '');
  const body = path.startsWith('/api/markets/history/instruments') ? { instruments: INSTRUMENTS }
    : path.startsWith('/api/markets/history?')
      ? { available: true, symbol: 'XAUUSD', first: Date.UTC(2025, 6, 24), last: Date.UTC(2025, 10, 9), since: '2003-05-05' }
      : {};
  return { ok: true, status: 200, statusText: 'OK', text: async () => JSON.stringify(body), json: async () => body };
};

const wait = (ms = 40) => new Promise((resolve) => setTimeout(resolve, ms));
const { openHistoricalBacktestSheet } = await import('../../app/src/main/assets/remote/js/bento/flows.js');

const failures = [];
const check = (name, fn) => {
  try { fn(); console.log(`ok   ${name}`); } catch (error) { failures.push(name); console.log(`FAIL ${name} — ${error.message}`); }
};
const markOf = (node) => {
  const svg = node.querySelector('svg.b-flower');
  assert.ok(svg, 'no flower mark');
  return { width: svg.getAttribute('width'), letter: svg.querySelector('text')?.textContent, shape: svg.getAttribute('data-badge-shape') };
};

const sheet = openHistoricalBacktestSheet({ toast: () => {} }, 'XAUUSD');
await wait(80);

const trigger = sheet.panel.querySelector('.b-replay-instrument__trigger');
check('the trigger shows the chosen instrument', () => {
  assert.match(trigger.textContent, /Gold \/ USD · XAUUSD/);
  assert.match(trigger.textContent, /LIVE \+ REPLAY/);
  assert.match(trigger.textContent, /SAVED/);
});
check('the trigger mark is a 46 px squircle wearing G', () => {
  assert.deepEqual(markOf(trigger.querySelector('.b-replay-instrument__badge')), { width: '46', letter: 'G', shape: 'squircle' });
});

trigger.click();
await wait();
const modal = document.querySelector('.b-replay-instrument-modal');
check('the picker opens with a close button', () => {
  assert.ok(modal && !modal.hidden, 'the modal stayed hidden');
  assert.ok(modal.querySelector('.b-replay-picker__modal-close'), 'no close button');
  assert.match(modal.querySelector('.b-replay-picker__modal-title').textContent, /Select instrument/);
});

const rows = () => [...modal.querySelectorAll('.b-replay-instrument-option')];
const rowFor = (code) => rows().find((row) => row.textContent.includes(code));
check('every row wears the first letter of its own name', () => {
  assert.deepEqual(rows().map((row) => markOf(row)), [
    { width: '40', letter: 'E', shape: 'squircle' },
    { width: '40', letter: 'G', shape: 'squircle' },
    { width: '40', letter: 'G', shape: 'squircle' },
  ]);
});
check('rows say what the instrument is and what is stored', () => {
  assert.match(rowFor('EURUSD').textContent, /EUR \/ USD/);
  assert.match(rowFor('EURUSD').textContent, /LIVE \+ REPLAY/);
  assert.match(rowFor('EURUSD').textContent, /NO BARS YET/);
  assert.match(rowFor('DE40').textContent, /REPLAY ONLY/);
  assert.match(rowFor('XAUUSD').textContent, /SAVED/);
});
check('the chosen instrument is the one ticked', () => {
  assert.ok(rowFor('XAUUSD').classList.contains('is-selected'));
  assert.ok(rowFor('XAUUSD').querySelector('.b-replay-instrument-option__check svg'));
  assert.ok(!rowFor('EURUSD').classList.contains('is-selected'));
});

const chips = () => [...modal.querySelectorAll('.b-replay-instrument-modal__filters .b-chip')].map((node) => node.textContent);
const chip = (text) => [...modal.querySelectorAll('.b-replay-instrument-modal__filters .b-chip')].find((node) => node.textContent === text);
check('the four filters are offered', () => assert.deepEqual(chips(), ['All', 'Saved', 'Live + Replay', 'Replay only']));
chip('Replay only').click();
check('"Replay only" keeps what TradingView does not quote', () => assert.deepEqual(rows().map((row) => markOf(row).letter), ['G']));
chip('Saved').click();
const codeOf = (row) => row.querySelector('.b-replay-instrument-option__sub .b-mono')?.textContent;
check('"Saved" keeps what is on the phone', () => assert.deepEqual(rows().map(codeOf), ['XAUUSD']));
chip('All').click();

const search = modal.querySelector('.b-replay-instrument-modal__search-input');
search.value = 'gold';
search.dispatchEvent(new window.Event('input', { bubbles: true }));
check('the search matches a name', () => assert.deepEqual(rows().map((row) => markOf(row).letter), ['G']));
search.value = 'de40';
search.dispatchEvent(new window.Event('input', { bubbles: true }));
check('the search matches a code', () => assert.deepEqual(rows().map(codeOf), ['DE40']));
search.value = 'nothing at all';
search.dispatchEvent(new window.Event('input', { bubbles: true }));
check('an empty result says so', () => {
  assert.equal(rows().length, 0);
  assert.match(modal.querySelector('.b-replay-instrument-modal__empty').textContent, /No matching instruments/);
});

search.value = '';
search.dispatchEvent(new window.Event('input', { bubbles: true }));
modal.querySelector('.b-replay-picker__modal-close').click();
check('the close button closes the picker', () => assert.ok(modal.hidden));

sheet.close();

if (failures.length) {
  console.log(`\n${failures.length} failed: ${failures.join('; ')}`);
  process.exit(1);
}
console.log('\nall replay instrument picker checks passed');
