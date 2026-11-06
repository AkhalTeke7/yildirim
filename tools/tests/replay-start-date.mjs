/**
 * A replay must start at the moment the user picked, with months of context
 * behind it. The phone answers `open` with an aggregated lookback (`context`)
 * plus a short revealed tip (`candles`). This drives the real Markets view
 * against the preview fixture server, starts a replay, and reads back what the
 * chart was actually handed.
 *
 * Needs the preview fixture server on :8080 (`tools/preview-dashboard.mjs`).
 */
import assert from 'node:assert/strict';
import { JSDOM } from 'jsdom';

const BASE = 'http://127.0.0.1:8080';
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
const ctx2d = new Proxy({
  measureText: () => ({ width: 30 }),
  getImageData: () => ({ data: [0, 0, 0, 255] }),
  setLineDash(segments) {
    if (!Array.isArray(segments)) throw new TypeError('setLineDash expects an array');
  },
}, { get: (t, k) => (k in t ? t[k] : () => {}), set: (t, k, v) => (t[k] = v, true) });
window.HTMLCanvasElement.prototype.getContext = () => ctx2d;
window.HTMLCanvasElement.prototype.setPointerCapture = function () {};
window.localStorage.setItem('yildirim.token', 'preview');

// api.js asks for relative paths and the bare global `fetch` needs absolute ones.
const realFetch = globalThis.fetch;
const resolvingFetch = (input, init) => realFetch(typeof input === 'string' && !input.startsWith('http') ? BASE + input : input, init);
globalThis.fetch = resolvingFetch;
window.fetch = resolvingFetch;

// Learn what the fixture server sends for `open`, so the assertion is about the
// The fixture answers with months of context plus a short revealed tip.
const openProbe = await (await fetch(`${BASE}/api/markets/history`, {
  method: 'POST', headers: { 'content-type': 'application/json' },
  body: JSON.stringify({ symbol: 'XAUUSD', action: 'open', date: '2024-01-01', time: '09:30',
    lookbackMonths: 3, timeframeMinutes: 1 }),
})).json();
assert(openProbe.found && openProbe.context.length > 10, 'months of context are preloaded');
assert(openProbe.candles.length >= 4, 'a short revealed tip starts at the chosen date');
const startMs = Number(openProbe.start || openProbe.candles[0].t);
const contextLast = openProbe.context.at(-1).t;
assert(contextLast < startMs, 'the context ends before the chosen start');

const wait = (ms = 60) => new Promise((r) => setTimeout(r, ms));
const { default: marketsView } = await import('../../app/src/main/assets/remote/js/views/markets.js');
const bus = await import('../../app/src/main/assets/remote/js/bus.js');

// Spy on what the replay hands the chart, through the page's own chart object.
const root = window.document.createElement('div');
window.document.body.append(root);
await marketsView({ bus, session: {}, socket: {}, features: [], status: null }, root, {});
await wait(1500);

const replayButton = [...root.querySelectorAll('button')].find((b) => /Replay/i.test(b.textContent));
assert(replayButton, 'the chart offers Replay');
replayButton.click();
await wait(900);

const dialog = window.document.querySelector('.modal-backdrop .modal--history');
assert(dialog, 'Replay opens the historical panel');
const start = [...dialog.querySelectorAll('button')].find((b) => /Start replay/i.test(b.textContent));
assert(start, 'the panel can start a replay');
// Availability is fetched when the panel opens; the button enables only then.
const enabledBy = Date.now() + 4000;
while (start.disabled && Date.now() < enabledBy) await wait(100);
assert.equal(start.disabled, false, 'the panel enables Start replay once history is known');
window.document.querySelector('.modal--history input[type="date"]').value = '2024-01-01';
window.document.querySelector('.modal--history input[type="time"]').value = '09:30';
start.click();
await wait(1500);

// The floating replay panel appears only once the chart has been handed over.
const host = root.querySelector('.chart-replay-host');
const panel = host?.querySelector('.chart-replay');
assert(panel && !panel.hidden, 'starting a replay puts its controls over the chart');
const stamp = panel.querySelector('.chart-replay__stamp')?.textContent || '';
assert(/\d{4}-\d{2}-\d{2} \d{2}:\d{2}/.test(stamp), `the replay reports a timestamp (got ${JSON.stringify(stamp)})`);

// The decisive assertion: the revealed bar is at the chosen start, not at the
// end of a 5000-bar window. The panel stamps bars in the archive's UTC−5 clock.
const shown = Date.parse(`${stamp.slice(0, 10)}T${stamp.slice(11, 16)}:00Z`) + 5 * 3600_000;
assert(shown - startMs >= 0 && shown - startMs <= 10 * 60_000,
  `the replay begins at the chosen start, not the tail (shown ${stamp}; start ${new Date(startMs).toISOString()}, context ends ${new Date(contextLast).toISOString()})`);

// And a live tick must not yank the chart back to the present.
const before = host.querySelector('.chart-replay__stamp').textContent;
bus.emit?.('chart.update', { symbol: 'XAUUSD', interval: '5', candles: [{ t: Date.now(), o: 1, c: 1, h: 1, l: 1, v: 1 }], status: 'Live' });
await wait(200);
assert.equal(host.querySelector('.chart-replay__stamp').textContent, before,
  'a live chart tick leaves the replay alone');

console.log('OK — a replay starts at its chosen date and survives live ticks');
