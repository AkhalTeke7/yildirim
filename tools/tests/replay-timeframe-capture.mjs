/**
 * Replay path: the replay host exposes candlesAt(minutes) — the revealed M1 tape
 * merged with the per-timeframe context — which is what the journal's automatic
 * other-timeframe capture reads during a backtest.
 */
import assert from 'node:assert/strict';
import { JSDOM } from 'jsdom';

const BASE = 'http://127.0.0.1:8080';
const html = await (await fetch(`${BASE}/`)).text();
const dom = new JSDOM(html, { url: BASE, pretendToBeVisual: true, runScripts: 'outside-only' });
const { window } = dom;
for (const key of ['window', 'document', 'navigator', 'localStorage', 'HTMLElement', 'Element', 'Node', 'getComputedStyle',
  'requestAnimationFrame', 'cancelAnimationFrame', 'Event', 'CustomEvent', 'MouseEvent', 'KeyboardEvent', 'PointerEvent', 'DOMRect', 'Blob']) {
  Object.defineProperty(globalThis, key, { value: window[key], configurable: true, writable: true });
}
globalThis.ResizeObserver = class { observe() {} unobserve() {} disconnect() {} };
globalThis.IntersectionObserver = class { observe() {} unobserve() {} disconnect() {} };
window.ResizeObserver = globalThis.ResizeObserver;
window.IntersectionObserver = globalThis.IntersectionObserver;
window.requestAnimationFrame = (cb) => setTimeout(() => cb(Date.now()), 16);
window.cancelAnimationFrame = (id) => clearTimeout(id);
window.HTMLCanvasElement.prototype.getContext = () => new Proxy({ measureText: () => ({ width: 32 }) }, {
  get: (t, k) => (k in t ? t[k] : () => {}), set: () => true,
});
window.localStorage.setItem('yildirim.token', 'preview');
const nodeFetch = globalThis.fetch;
globalThis.fetch = async (input, init) => {
  const url = typeof input === 'string' ? (input.startsWith('http') ? input : BASE + input) : input;
  return nodeFetch(url, init);
};

const wait = (ms = 60) => new Promise((resolve) => setTimeout(resolve, ms));
const painted = [];
const host = {
  overlay: window.document.createElement('div'),
  paint: (payload) => painted.push(payload),
  enter() {},
  exit() {},
  onSendToJournal() {},
};
const { openHistoricalBacktest } = await import('../../app/src/main/assets/remote/js/views/historical-backtest.js');
openHistoricalBacktest('XAUUSD', host);
const doc = window.document;
const openButton = [...doc.querySelectorAll('button')].find((b) => /start replay/i.test(b.textContent));
assert(openButton, 'the Start replay button renders');
// Wait for the availability check to set the earliest allowed start.
const availWait = Date.now();
while (!doc.querySelector('input[type="date"]')?.min && Date.now() - availWait < 8000) await wait(80);
const dateInput = doc.querySelector('input[type="date"]');
dateInput.value = '2024-01-01';
dateInput.dispatchEvent(new window.Event('input', { bubbles: true }));
const startWait = Date.now();
while (openButton.disabled && Date.now() - startWait < 5000) await wait(50);
assert(!openButton.disabled, 'the Start replay button enables');
openButton.click();
const paintWait = Date.now();
while (painted.length === 0 && Date.now() - paintWait < 8000) await wait(80);
assert(painted.length > 0, 'the replay painted revealed history');
const started = Date.now();
while (typeof host.candlesAt !== 'function' && Date.now() - started < 5000) await wait(50);
// candlesAt is installed at creation; `started` only flips after Open replay.
await wait(300);
assert.equal(typeof host.candlesAt, 'function', 'the replay exposes candlesAt for the journal capture');
const m15 = await host.candlesAt(15);
const m1 = await host.candlesAt(1);
const h1 = await host.candlesAt(60);
console.log('  bars 1M / 15M / 1H:', m1.length, m15.length, h1.length);
assert(m1.length > 10, 'M1 context + revealed bars are present');
assert(m15.length > 0 && h1.length > 0, 'aggregated timeframes return bars');
assert(m15.length < m1.length, '15M aggregates fewer bars than M1');
assert(h1.length <= Math.ceil(m15.length / 2) + 5, '1H is coarser than 15M');
for (const list of [m1, m15, h1]) {
  for (let i = 1; i < list.length; i += 1) assert(list[i].t > list[i - 1].t, 'bars stay ordered');
}
// Buckets align to fixed UTC−5 boundaries (15-minute buckets divide hour marks).
assert(m15.every((b) => b.t % (15 * 60_000) === (5 * 3600_000) % (15 * 60_000)), '15M buckets sit on the UTC−5 boundary');
console.log('OK — replay candlesAt serves ordered, UTC−5-bucketed context + revealed bars for other timeframes');
process.exit(0);
