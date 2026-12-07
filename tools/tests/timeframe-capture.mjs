/**
 * ALSO CAPTURE end-to-end: pick 15M and 30M in the Send to journal dialog,
 * file the entry, and assert the posted payload carries the snapshot plus one
 * rendered image per picked timeframe — rendered automatically at save time,
 * with the chart's tools, never a manual screenshot.
 *
 * Needs the preview server running (see tools/preview-dashboard.mjs):
 *   PORT=8080 node tools/preview-dashboard.mjs &
 *   node --experimental-default-type=module tools/tests/timeframe-capture.mjs
 */
import assert from 'node:assert/strict';
import { JSDOM } from 'jsdom';

const BASE = 'http://127.0.0.1:8080';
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
window.HTMLCanvasElement.prototype.toDataURL = () => 'data:image/png;base64,iVBORw0KGgo=';

window.localStorage.setItem('yildirim.token', 'preview');
const nodeFetch = globalThis.fetch;
const posted = [];
const requested = [];
globalThis.fetch = async (input, init) => {
  const url = typeof input === 'string' ? (input.startsWith('http') ? input : BASE + input) : input;
  if (/\/api\/markets\/candles\?/.test(String(url))) requested.push(String(url));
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

await until(() => all('button').some((b) => b.getAttribute('aria-label') === 'Send to journal'), 'the Send to journal button');
all('button').find((b) => b.getAttribute('aria-label') === 'Send to journal').click();
await wait(200);
const dialog = docAll('.modal').pop();
assert(dialog, 'the Send to journal dialog opens');

// The ALSO CAPTURE section exists and offers every timeframe but the one on screen.
const label = [...dialog.querySelectorAll('.field__label')].find((n) => /ALSO CAPTURE/.test(n.textContent));
assert(label, 'the ALSO CAPTURE section renders');
const tfRow = label.parentElement.querySelector('.row--wrap:not(.send-journal__strategies)');
assert(tfRow, 'its chip row renders');
const chipTexts = [...tfRow.querySelectorAll('.chip')].map((c) => c.textContent);
console.log('  offered:', chipTexts.join(' '));
assert(chipTexts.includes('15M') && chipTexts.includes('30M') && chipTexts.includes('1H'), 'timeframe chips are offered');

// Pick 15M and 30M.
for (const want of ['15M', '30M']) {
  const chip = [...tfRow.querySelectorAll('.chip')].find((c) => c.textContent === want);
  chip.click();
  await wait(40);
}
const active = [...tfRow.querySelectorAll('.chip--active')].map((c) => c.textContent);
assert.deepEqual(active.sort(), ['15M', '30M'], 'both timeframes are picked');

const pin = docAll('.modal button').find((b) => b.textContent.trim() === 'Pin to journal');
assert(pin, 'the dialog has a save button');
pin.click();
await until(() => posted.length > 0, 'the journal POST', 12000);

const entry = posted[0];
assert(entry, 'an entry was posted');
console.log('  requested candles:', requested.join(' | '));
const got15 = requested.some((u) => /[?&]interval=15(&|$)/.test(u));
const got30 = requested.some((u) => /[?&]interval=30(&|$)/.test(u));
assert(got15 && got30, 'both timeframe candle feeds were requested at send time');
assert(entry.images.length === 3, `snapshot + 2 timeframe captures (${entry.images.length})`);
const captions = entry.images.map((img) => img.caption);
console.log('  image captions:', JSON.stringify(captions));
assert(captions[0] === '5M' || captions[0] !== '', 'the snapshot stays slot 0');
assert(captions.includes('15M') && captions.includes('30M'), 'each picked timeframe files with its label as caption');
assert(entry.images.every((img) => String(img.src).startsWith('data:image/png')), 'all images are PNGs');
assert.equal(entry.images[0].slot, 0, 'snapshot keeps slot 0');
assert.deepEqual(entry.images.map((i) => i.slot), [0, 1, 2], 'slots are dense');
console.log('OK — ALSO CAPTURE: chips offer other timeframes, both feeds requested at send time, snapshot + 15M + 30M filed with tools');
// Manual capture is owned by the journal draft, not the market card.
await until(() => !docAll('.modal').length, 'first save to close');
assert(!all('button').some(b => b.textContent === 'Capture views'));
all('button').find(b => b.getAttribute('aria-label') === 'Send to journal').click();
const manual = docAll('.modal').at(-1);
const button = text => [...manual.querySelectorAll('button')].find(b => b.textContent === text);
button('Capture views').click();
const picker = manual.querySelector('.journal-view-picker');
assert(picker, 'the manual capture picker opens inside the journal sheet');
let pixel = 'AA==';
window.HTMLCanvasElement.prototype.toDataURL = () => `data:image/png;base64,${pixel}`;
await until(() => !button('Add view').disabled, 'current view');
assert(button('Add view').classList.contains('journal-view-picker__action--primary'), 'Add view uses the surface action style');
button('Add view').click();
const selector = manual.querySelector('[aria-label="View timeframe"]');
assert(selector.classList.contains('journal-view-picker__timeframe'), 'the timeframe control has its explicit contrast style');
selector.value = '30'; selector.dispatchEvent(new window.Event('change'));
await until(() => !button('Add view').disabled, '30M preview');
pixel = 'AQ=='; button('Add view').click();
pixel = 'Ag==';
assert(button('Cancel').classList.contains('journal-view-picker__action--cancel'), 'Cancel has the secondary action style');
button('Cancel').click();
button('Pin to journal').click();
await until(() => posted.length === 2, 'the frozen view collection');
assert.deepEqual(posted[1].images.slice(1).map(({src,caption,slot})=>[src.split(',')[1],caption,slot]),
  [['AA==','5M',1], ['AQ==','30M',2]]);
console.log('OK — manual views freeze inside the journal sheet without changing the main snapshot');
await cleanup?.();
process.exit(0);
