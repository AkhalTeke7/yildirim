/**
 * "New time alert" must actually open its dialog.
 *
 * The vertical-level menu lives inside the chart root, and the chart root closed
 * the menu on any pointerdown — including the press on the item itself. The menu
 * was emptied before the browser could dispatch `click`, so the item only ever
 * dismissed the dropdown. This drives the real Markets view against the preview
 * server: place a level, open its menu, press and click "New time alert", and
 * require the dialog to open and arm.
 *
 * Needs the preview fixture server on :8080 (`tools/preview-dashboard.mjs`).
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
for (const key of ['window', 'document', 'navigator', 'localStorage', 'HTMLElement', 'Element', 'Node',
  'getComputedStyle', 'requestAnimationFrame', 'cancelAnimationFrame', 'Event', 'CustomEvent', 'MouseEvent', 'DOMRect', 'Blob']) {
  Object.defineProperty(globalThis, key, { value: window[key], configurable: true, writable: true });
}
globalThis.ResizeObserver = class { observe() {} unobserve() {} disconnect() {} };
window.requestAnimationFrame = (cb) => setTimeout(() => cb(Date.now()), 1);
window.cancelAnimationFrame = (id) => clearTimeout(id);

Object.defineProperties(window.HTMLElement.prototype, {
  clientWidth: { get() { return this.classList?.contains('chart') ? 1000 : 600; }, configurable: true },
  clientHeight: { get() { return this.classList?.contains('chart') ? 560 : 400; }, configurable: true },
  offsetWidth: { get() { return 214; }, configurable: true },
  offsetHeight: { get() { return 160; }, configurable: true },
});
window.HTMLElement.prototype.getBoundingClientRect = function () {
  const w = this.clientWidth || 600, h = this.clientHeight || 400;
  return { x: 0, y: 0, left: 0, top: 0, right: w, bottom: h, width: w, height: h, toJSON() { return this; } };
};
const painted = [];
const ctx2d = new Proxy({
  measureText: () => ({ width: 30 }),
  getImageData: () => ({ data: [0, 0, 0, 255] }),
  setLineDash(segments) {
    if (!Array.isArray(segments)) throw new TypeError('setLineDash expects an array');
    painted.push({ dash: segments.slice() });
  },
}, { get: (t, k) => (k in t ? t[k] : () => {}), set: (t, k, v) => (t[k] = v, true) });
window.HTMLCanvasElement.prototype.getContext = () => ctx2d;
window.HTMLCanvasElement.prototype.setPointerCapture = function () {};
window.localStorage.setItem('yildirim.token', 'preview');

const posted = [];
const realFetch = globalThis.fetch;
// api.js calls the bare global `fetch`, so the stub must live there.
const captureFetch = async (input, init) => {
  const url = typeof input === 'string' ? (input.startsWith('http') ? input : BASE + input) : input;
  if (init?.method === 'POST' && String(url).includes('/api/alerts')) {
    posted.push(JSON.parse(init.body));
    return new Response(JSON.stringify({ ok: true }), { status: 200, headers: { 'content-type': 'application/json' } });
  }
  return realFetch(url, init);
};
globalThis.fetch = captureFetch;
window.fetch = captureFetch;
globalThis.WebSocket = class { constructor() { this.readyState = 0; } addEventListener() {} send() {} close() {} };

const wait = (ms = 60) => new Promise((r) => setTimeout(r, ms));
const { default: marketsView } = await import('../../app/src/main/assets/remote/js/views/markets.js');
const bus = await import('../../app/src/main/assets/remote/js/bus.js');
const root = window.document.createElement('div');
window.document.body.append(root);
const cleanup = await marketsView({ bus, session: {}, socket: {}, features: [], status: null }, root, {});
await wait(1500);
const canvasEl = root.querySelector('.chart canvas');
// console.log('canvas present:', !!canvasEl, '| head text:', JSON.stringify(root.querySelector('.chart-card__head')?.textContent?.slice(0,80) || ''));

const chartRoot = root.querySelector('.chart');
const drawingMenu = chartRoot.querySelector('.chart-dmenu');
const menu = chartRoot.querySelector('.chart-object-menu');
const canvas = chartRoot.querySelector('canvas');

// Place a vertical level, select it, then deliberately tap again to open its menu.
// Drawing a line returns to cursor mode; its first tap selects, the next opens.
const vTool = [...root.querySelectorAll('button')].find((b) => b.getAttribute('aria-label') === 'Vertical level');
vTool.click();
await wait(60);
const fire = (type, x, y) => canvas.dispatchEvent(new window.MouseEvent(type, { bubbles: true, cancelable: true, clientX: x, clientY: y, button: 0 }));
for (let tap = 0; tap < 3; tap += 1) {
  fire('pointerdown', 420, 240);
  fire('pointerup', 420, 240);
  await wait(80);
}

// One menu, not two: the tap that placed (or taps) a vertical level opens the
// phone-style drawing menu; the small object menu stays closed for drawings.
assert.equal(drawingMenu.style.display, 'flex', 'a tap on the level opens the drawing menu');
assert(menu.hidden, 'and not a second menu stacked on top of it');
const items = [...drawingMenu.querySelectorAll('.chart-dmenu__item')].map((b) => b.textContent.trim());
assert(items.some((t) => t.includes('New time alert')), 'a vertical level offers its time alert');
assert(items.some((t) => t.includes('Edit note')), 'alongside the drawing actions');
assert(items.some((t) => t.includes('Delete')), 'alongside the drawing actions');
assert(!items.some((t) => t.includes('New price alert')), 'never a price alert for a moment');
// THE BUG: a press on the item must not empty the menu.
const timeItem = [...drawingMenu.querySelectorAll('.chart-dmenu__item')].find((b) => b.textContent.includes('New time alert'));
timeItem.dispatchEvent(new window.MouseEvent('pointerdown', { bubbles: true, cancelable: true, clientX: 430, clientY: 250, button: 0 }));
assert(drawingMenu.contains(timeItem), 'the press on an item must not empty the menu before the click');

timeItem.dispatchEvent(new window.MouseEvent('click', { bubbles: true, cancelable: true, clientX: 430, clientY: 250, button: 0 }));
await wait(120);
const dialog = window.document.querySelector('.modal-backdrop .modal');
const title = dialog?.querySelector('.modal__head')?.textContent?.trim();
assert(dialog, 'clicking "New time alert" opens a dialog at all');
assert.match(String(title), /Create time alert/i, 'and it is the time-alert dialog, not another one');

assert.deepEqual([...dialog.querySelectorAll('input, select')].map((n) => n.type || n.tagName.toLowerCase()),
  ['datetime-local', 'select-one', 'text'], 'the time alert asks for a moment, a channel and a note');

// Arm it: the default time is "now", so nudge it one hour ahead first.
const dt = dialog.querySelector('input[type="datetime-local"]');
const ahead = new Date(Date.now() + 3600_000);
const pad = (n) => String(n).padStart(2, '0');
const local = `${ahead.getFullYear()}-${pad(ahead.getMonth() + 1)}-${pad(ahead.getDate())}T${pad(ahead.getHours())}:${pad(ahead.getMinutes())}`;
dt.value = local;
dt.dispatchEvent(new window.Event('input', { bubbles: true }));
dt.dispatchEvent(new window.Event('change', { bubbles: true }));
await wait(40);
const arm = [...dialog.querySelectorAll('button')].find((b) => /Arm time alert/i.test(b.textContent));
assert(arm, 'the dialog can arm the alert');
arm.click();
await wait(200);
const body = posted.at(-1);
assert(body, 'arming sends the alert to the phone');
assert.equal(body.kind, 'time', 'as a time alert, not a price alert');
assert(Number.isFinite(body.triggerTime), 'with the moment it should ring');
assert(body.pair, 'and the instrument the menu was talking about');
console.log('OK — the tap opens the single drawing menu, "New time alert" reaches its dialog and arms it');
cleanup?.();
window.close();
