/**
 * The Share result card, on both surfaces, against a phone that guards its files.
 *
 * `GET /api/journal/images/{name}` answers 401 unless the request carries the
 * pairing token (`ServerRoutes.kt`: `call.require(deps)`; `api.url()` is what
 * appends `?token=`). A trade's chart is therefore only readable through
 * `api.url`, and a sheet that hands `readImage` the bare path fails the whole
 * preview with "Preview unavailable." — the chart is not optional once it is
 * attached to the trade.
 *
 *   node tools/tests/share-card-sheet.mjs
 */
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { fileURLToPath } from 'node:url';
import { JSDOM } from 'jsdom';

const here = fileURLToPath(new URL('.', import.meta.url));
const presets = readFileSync(`${here}../../app/src/main/assets/remote/share-presets.json`, 'utf8');

const dom = new JSDOM('<!doctype html><html><body></body></html>', { url: 'http://127.0.0.1:8080/', pretendToBeVisual: true });
const { window } = dom;
for (const key of ['window', 'document', 'navigator', 'localStorage', 'HTMLElement', 'Element', 'Node', 'getComputedStyle',
  'requestAnimationFrame', 'cancelAnimationFrame', 'Event', 'CustomEvent', 'MouseEvent', 'PointerEvent', 'KeyboardEvent',
  'DOMRect', 'Blob', 'File', 'FileReader', 'HTMLCanvasElement', 'HTMLImageElement', 'MutationObserver']) {
  Object.defineProperty(globalThis, key, { value: window[key], configurable: true, writable: true });
}
globalThis.ResizeObserver = class { observe() {} unobserve() {} disconnect() {} };
globalThis.IntersectionObserver = globalThis.ResizeObserver;
window.ResizeObserver = globalThis.ResizeObserver;
window.IntersectionObserver = globalThis.ResizeObserver;
window.requestAnimationFrame = (cb) => setTimeout(() => cb(Date.now()), 16);
window.cancelAnimationFrame = (id) => clearTimeout(id);
window.localStorage.setItem('yildirim.remote.token', 'pairing-token');

// jsdom cannot rasterise, so every drawing call is a no-op that still answers.
const gradient = { addColorStop() {} };
const ctx = new Proxy({ measureText: () => ({ width: 32 }) }, {
  get: (target, key) => {
    if (key in target) return target[key];
    if (key === 'createLinearGradient' || key === 'createRadialGradient' || key === 'createPattern') return () => gradient;
    if (key === 'getImageData') return (x, y, w, h) => ({ data: new Uint8ClampedArray(Math.max(4, w * h * 4)), width: w, height: h });
    return () => {};
  },
  set: (target, key, value) => { target[key] = value; return true; },
});
window.HTMLCanvasElement.prototype.getContext = () => ctx;
window.HTMLCanvasElement.prototype.toDataURL = () => 'data:image/png;base64,iVBORw0KGgo=';
window.HTMLCanvasElement.prototype.toBlob = (cb) => cb(new window.Blob([]));

// An image element that "loads" whatever it is given, the way a browser would
// once the bytes are in hand.
let imageCount = 0;
globalThis.Image = window.Image = class {
  constructor() { this.naturalWidth = 600; this.naturalHeight = 400; this.width = 600; this.height = 400; imageCount += 1; }
  set src(value) { this._src = value; setTimeout(() => this.onload?.(), 0); }
  get src() { return this._src; }
};
let blobCount = 0;
globalThis.URL.createObjectURL = () => `blob:http://127.0.0.1:8080/${(blobCount += 1)}`;
globalThis.URL.revokeObjectURL = () => {};

/** The phone: journal images need the token, bundled artwork and the relay do not. */
const requests = [];
globalThis.fetch = async (input, init = {}) => {
  const path = typeof input === 'string' ? input : String(input?.url || '');
  requests.push(path);
  const answer = (ok, status, body, type = 'application/json') => ({
    ok, status, statusText: ok ? 'OK' : 'Error',
    text: async () => (typeof body === 'string' ? body : JSON.stringify(body)),
    json: async () => (typeof body === 'string' ? JSON.parse(body) : body),
    blob: async () => new window.Blob([typeof body === 'string' ? body : JSON.stringify(body)], { type }),
  });
  if (path.startsWith('/share-presets.json')) return answer(true, 200, presets);
  const image = path.match(/^\/api\/journal\/images\/([^?]+)/);
  if (image) {
    const token = new URL(path, 'http://127.0.0.1:8080').searchParams.get('token')
      || String(init.headers?.Authorization || '').replace(/^Bearer\s+/i, '');
    if (token !== 'pairing-token') return answer(false, 401, { error: 'Pair this device first' }, 'text/html');
    return answer(true, 200, 'PNG', 'image/png');
  }
  if (path.startsWith('/api/journal/image')) return answer(true, 200, 'PNG', 'image/png');
  if (path.startsWith('/images/')) return answer(true, 200, 'PNG', 'image/png');
  return answer(true, 200, {});
};

const wait = (ms = 60) => new Promise((resolve) => setTimeout(resolve, ms));
const { createArtworkScroller, openShareCard } = await import('../../app/src/main/assets/remote/js/share-card.js');
const { openShareCardSheet } = await import('../../app/src/main/assets/remote/js/bento/flows.js');

const trade = {
  id: 42, pair: 'XAUUSD', direction: 'Long', result: 'WIN', pnl: '+1.50%', rr: '1:1.5',
  journalDate: '2025-07-24', entry: '2400.00', stop: '2390.00', target: '2415.00', exit: '2415.00',
  strategies: ['BOS retest'], tags: ['replay'], notes: 'Clean break.',
  images: [{ src: '/data/user/0/app/journal_images/shot.png', url: '/api/journal/images/shot.png', slot: 0, caption: '' }],
};

const failures = [];
const check = (name, fn) => {
  try { fn(); console.log(`ok   ${name}`); } catch (error) { failures.push(name); console.log(`FAIL ${name} — ${error.message}`); }
};

const dragTrack = document.createElement('div');
Object.defineProperties(dragTrack, {
  clientWidth: { configurable: true, value: 100 },
  scrollWidth: { configurable: true, value: 500 },
  scrollLeft: { configurable: true, writable: true, value: 0 },
});
const dragChoice = document.createElement('button');
let accidentalSelection = 0;
dragChoice.addEventListener('click', () => { accidentalSelection += 1; });
dragTrack.append(dragChoice);
const dragBrowser = createArtworkScroller(dragTrack);
document.body.append(dragBrowser.node);
const pointer = (type, x) => {
  const event = new window.MouseEvent(type, { bubbles: true, cancelable: true, button: 0, clientX: x, clientY: 20 });
  Object.defineProperties(event, { pointerId: { value: 71 }, pointerType: { value: 'mouse' }, isPrimary: { value: true } });
  return event;
};
dragChoice.dispatchEvent(pointer('pointerdown', 100));
document.dispatchEvent(pointer('pointermove', 48));
document.dispatchEvent(pointer('pointerup', 48));
dragChoice.dispatchEvent(new window.MouseEvent('click', { bubbles: true, cancelable: true }));
await wait();
check('mouse dragging scrolls the artwork rail without selecting a card', () => {
  assert.equal(dragTrack.scrollLeft, 52);
  assert.equal(accidentalSelection, 0);
});
dragBrowser.node.querySelector('.share-artwork-browser__arrow--next').click();
check('the forward arrow advances to more artwork', () => assert.ok(dragTrack.scrollLeft > 52));
dragBrowser.dispose();
dragBrowser.node.remove();

document.body.innerHTML = '';
requests.length = 0;
const sheet = await openShareCardSheet({ toast: () => {} }, trade);
await wait();
const bentoText = sheet.panel.textContent;
const bentoCanvas = sheet.panel.querySelector('canvas.b-share-canvas');
check('Bento draws the card', () => assert.ok(bentoCanvas, `no canvas; panel says: ${bentoText.slice(0, 200)}`));
check('Bento does not report a failed preview', () => assert.ok(!/Preview unavailable/.test(bentoText), bentoText.slice(0, 200)));
check('Bento artwork can be swiped, scrolled, or advanced with arrows', () => {
  const browser = sheet.panel.querySelector('.b-share-artwork-browser');
  const track = browser?.querySelector('.b-scroll-x');
  assert.ok(browser && track, 'the artwork strip has no scrolling browser');
  assert.equal(browser.querySelectorAll('.share-artwork-browser__arrow').length, 2);
  assert.equal(track.getAttribute('role'), 'region');
  assert.match(track.getAttribute('aria-label'), /swipe|scroll/i);
});
check('Bento reads the chart with the token', () => {
  const call = requests.find((path) => path.startsWith('/api/journal/images/shot.png'));
  assert.ok(call, 'the chart was never requested');
  assert.match(call, /[?&]token=pairing-token$/);
});
check('Bento lists the chart it can read', () => {
  const pill = [...sheet.panel.querySelectorAll('.b-share-pill')].map((node) => node.textContent).join('|');
  assert.match(pill, /01 – 1MIN chart/);
});
// The sheet is one more Bento surface: the journal editor's numbered tinted
// cards, not a flat form of labels beside one.
check('Bento groups the controls in numbered cards', () => {
  const cards = [...sheet.panel.querySelectorAll('.b-send-card')].map((node) => node.textContent);
  assert.ok(cards.length >= 4, `expected the numbered cards, got ${cards.length}`);
  const joined = cards.join('|');
  assert.match(joined, /Ink artwork/i);
  assert.match(joined, /Journal chart/i);
  assert.match(joined, /Card stock/i);
  assert.match(joined, /Card sections/i);
});
check('the section switches persist and repaint', () => {
  const find = () => [...sheet.panel.querySelectorAll('.b-send-card .b-share-pill')]
    .find((node) => node.textContent.trim() === 'Notes');
  const notes = find();
  assert.ok(notes, 'no Notes switch');
  assert.equal(notes.getAttribute('aria-pressed'), 'true');
  notes.click();
  const saved = JSON.parse(window.localStorage.getItem('yildirim.shareCardSections') || '[]');
  assert.ok(!saved.includes('notes'), `Notes should be off in ${saved.join(',')}`);
  const again = find();
  assert.equal(again.getAttribute('aria-pressed'), 'false');
  again.click();
  const back = JSON.parse(window.localStorage.getItem('yildirim.shareCardSections') || '[]');
  assert.ok(back.includes('notes'), 'Notes back on');
});
sheet.close();
await wait();

document.body.innerHTML = '';
requests.length = 0;
const dialog = await openShareCard(trade);
await wait();
const classicText = dialog.node.textContent;
const classicCanvas = dialog.node.querySelector('canvas');
check('Classic draws the card', () => assert.ok(classicCanvas, `no canvas; dialog says: ${classicText.slice(0, 200)}`));
check('Classic artwork can be swiped, scrolled, or advanced with arrows', () => {
  const browser = dialog.node.querySelector('.share-artwork-browser');
  const track = browser?.querySelector('.share-card-photos');
  assert.ok(browser && track, 'the artwork strip has no scrolling browser');
  assert.equal(browser.querySelectorAll('.share-artwork-browser__arrow').length, 2);
  assert.equal(track.getAttribute('role'), 'region');
  assert.match(track.getAttribute('aria-label'), /swipe|scroll/i);
});
check('Classic reads the chart with the token', () => {
  const call = requests.find((path) => path.startsWith('/api/journal/images/shot.png'));
  assert.ok(call, 'the chart was never requested');
  assert.match(call, /[?&]token=pairing-token$/);
});

// A trade with no chart still gets a card: the chart is an optional layer.
document.body.innerHTML = '';
const bare = await openShareCardSheet({ toast: () => {} }, { ...trade, images: [] });
await wait();
check('a chart-less trade still previews', () => assert.ok(bare.panel.querySelector('canvas.b-share-canvas'), bare.panel.textContent.slice(0, 200)));
bare.close();
await wait();

if (failures.length) {
  console.log(`\n${failures.length} failed: ${failures.join('; ')}`);
  process.exit(1);
}
console.log('\nall share-card checks passed');
