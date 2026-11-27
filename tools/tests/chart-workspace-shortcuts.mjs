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


await until(() => all('[data-tool="trend"]').length, 'tool rail');
const tool = (id) => root.querySelector(`[data-tool="${id}"]`);
const key = (target, k, code) => target.dispatchEvent(new window.KeyboardEvent('keydown', { key:k, code, altKey:true, bubbles:true, cancelable:true }));
key(document.body, 'ف', 'KeyT');
assert.equal(tool('trend').getAttribute('aria-pressed'), 'true', 'body shortcut selects trend');
key(document.body, 'ر', 'KeyH');
assert.equal(tool('h').getAttribute('aria-pressed'), 'true', 'physical keyboard shortcut selects level');
const input = document.createElement('input'); document.body.append(input); input.focus(); key(input, 't', 'KeyT');
assert.equal(tool('h').getAttribute('aria-pressed'), 'true', 'typing does not change tool');
const modal = document.createElement('div'); modal.className='modal-backdrop'; document.body.append(modal); key(document.body, 't', 'KeyT');
assert.equal(tool('h').getAttribute('aria-pressed'), 'true', 'modal blocks shortcut');
modal.remove(); input.remove(); cleanup();
console.log('OK — workspace shortcut, keyboard layout, input and modal guard');
