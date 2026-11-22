/**
 * Bento's Send to journal sheet: ALSO CAPTURE renders automatically at save time.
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
const ctx2d = new Proxy({ measureText: () => ({ width: 32 }), getImageData: () => ({ data: [0, 0, 0, 255] }) }, {
  get: (target, key) => (key in target ? target[key] : () => {}),
  set: (target, key, value) => { target[key] = value; return true; },
});
window.HTMLCanvasElement.prototype.getContext = () => ctx2d;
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

const { openSendToJournalSheet } = await import('../../app/src/main/assets/remote/js/bento/flows.js');
const { fetchJournalTimeframeCandlesStub } = {};

const fakeDrawings = [
  { id: 'd1', tool: 'trend', color: '#f0b90b', width: 1.6, dash: null,
    t1: Date.now() - 3600_000, p1: 4100, t2: Date.now(), p2: 4150 },
  { id: 'd2', tool: 'h', color: '#4aa3ff', width: 1.6, dash: null,
    t1: Date.now() - 3600_000, p1: 4125, t2: 0, p2: 4125 },
];
const fakeChart = {
  getDrawings: () => fakeDrawings.map((d) => ({ ...d })),
  getStyle: () => ({ background: '#101010' }),
  getPositionVerdicts: () => ({}),
  toImageDataUrl: () => 'data:image/png;base64,iVBORw0KGgo=',
};
const bars = [];
for (let i = 0; i < 40; i += 1) {
  const t = Date.now() - (40 - i) * 300_000;
  bars.push({ t, o: 4140, h: 4150, l: 4130, c: 4145, v: 100 });
}
const snapshot = {
  symbol: 'XAUUSD', interval: '5', intervalLabel: '5M', precision: 2,
  candles: bars, status: 'Live', replay: false,
};
const tfOptions = [
  { interval: '15', label: '15M' },
  { interval: '30', label: '30M' },
  { interval: '1H', label: '1H' },
];
const fetchTimeframeCandles = async (interval) => {
  const payload = await (await fetch(`${BASE}/api/markets/candles?symbol=XAUUSD&interval=${interval}`)).json();
  return payload.candles;
};
const ctx = { toast: () => {}, chartSheets: true };
const sheet = openSendToJournalSheet(ctx, {
  chart: fakeChart, snapshot,
  timeframeOptions: tfOptions, fetchTimeframeCandles,
});
const doc = window.document;
const journalCard = doc.querySelector('.b-send-card--rose');
assert(journalCard && !/Add journal/i.test(journalCard.textContent), 'Send journal to only selects an existing journal');
const plus = doc.querySelector('.b-send-attach');
const filePicker = doc.querySelector('.b-send-card--amber input[type="file"]');
assert(plus && plus.getAttribute('contenteditable') === 'true', 'the compact plus target accepts clipboard paste');
assert(filePicker && filePicker.accept === 'image/*', 'the same card has an image file picker');
let pickerOpened = false;
filePicker.click = () => { pickerOpened = true; };
plus.click();
assert(pickerOpened, 'clicking the plus opens the image file picker');
const pasteEvent = new window.Event('paste', { bubbles: true, cancelable: true });
Object.defineProperty(pasteEvent, 'clipboardData', { value: { items: [] } });
plus.dispatchEvent(pasteEvent);
assert(pasteEvent.defaultPrevented, 'the plus target handles paste instead of inserting clipboard text');
const label = [...doc.querySelectorAll('.b-send-card__label, .b-label, .b-tile__label, label, div')]
  .find((n) => n.children.length === 0 && /ALSO CAPTURE/i.test(n.textContent || ''));
assert(label, 'the ALSO CAPTURE tile renders in the Bento sheet');
const tile = label.closest('.b-tile') || label.parentElement;
const chip = [...tile.querySelectorAll('.b-chip, button')].find((n) => n.textContent.trim() === '30M');
assert(chip, 'the 30M chip renders');
chip.click();
await wait(80);
const pin = [...doc.querySelectorAll('button')].find((b) => b.textContent.trim() === 'Pin to journal');
assert(pin, 'the save button renders');
pin.click();
const started = Date.now();
while (posted.length === 0 && Date.now() - started < 12000) await wait(100);
assert(posted.length === 1, 'the entry posted');
const entry = posted[0];
console.log('  requested candles:', requested.join(' | '));
assert(requested.some((u) => /[?&]interval=30(&|$)/.test(u)), 'the 30M feed was requested at send time');
const captions = entry.images.map((img) => img.caption);
console.log('  image captions:', JSON.stringify(captions), 'slots:', entry.images.map((i) => i.slot).join(','));
assert.equal(entry.images.length, 2, 'snapshot + 1 timeframe capture');
assert(captions[0] === '5M' && captions[1] === '30M', 'snapshot slot 0, 30M slot 1');
assert.deepEqual(entry.images.map((i) => i.slot), [0, 1], 'dense slots');
assert(entry.images.every((img) => String(img.src).startsWith('data:image/png')), 'PNGs only');
console.log('OK — Bento ALSO CAPTURE files snapshot + 30M with tools drawn');
process.exit(0);
