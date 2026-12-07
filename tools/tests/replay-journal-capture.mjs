/**
 * Full replay loop: Replay → Start replay → overlay Journal → ALSO CAPTURE picks
 * 1H → Pin to journal. The filed entry must carry the replay snapshot plus the
 * 1H capture aggregated from the revealed tape, and the replay's context route
 * must have been asked for 1H bars (never the live feed).
 */
import assert from 'node:assert/strict';
import { JSDOM } from 'jsdom';

const BASE = 'http://127.0.0.1:8080';
// Other fixture tests may have left the in-memory server split; this scenario
// exercises the replay's single main chart and must start from that state.
await fetch(`${BASE}/api/markets/panes/layout`, {
  method: 'POST', headers: {'content-type': 'application/json'}, body: JSON.stringify({layout: 'single'}),
});
const html = await (await fetch(`${BASE}/`)).text();
const dom = new JSDOM(html, { url: BASE, pretendToBeVisual: true, runScripts: 'outside-only' });
const { window } = dom;
for (const key of ['window', 'document', 'navigator', 'localStorage', 'HTMLElement', 'Element', 'Node', 'getComputedStyle',
  'requestAnimationFrame', 'cancelAnimationFrame', 'Event', 'KeyboardEvent', 'CustomEvent', 'MouseEvent', 'PointerEvent', 'DOMRect', 'Blob']) {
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
window.localStorage.setItem('yildirim.remote.token', 'preview');

const nodeFetch = globalThis.fetch;
const posted = [];
const historyCalls = [];
globalThis.fetch = async (input, init) => {
  const url = typeof input === 'string' ? (input.startsWith('http') ? input : BASE + input) : input;
  const body = init?.body ? String(init.body) : '';
  if (String(url).includes('/api/markets/history')) historyCalls.push({ method: init?.method || 'GET', url: String(url), body });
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

async function until(check, label, timeout = 9000) {
  const started = Date.now();
  while (Date.now() - started < timeout) {
    if (check()) return;
    await wait(80);
  }
  throw new Error(`timed out waiting for ${label}`);
}
const all = (s) => [...root.querySelectorAll(s)];
const docAll = (s) => [...window.document.querySelectorAll(s)];

await until(() => all('button').some((b) => b.getAttribute('aria-label') === 'Replay backtest'), 'the Replay button');
all('button').find((b) => b.getAttribute('aria-label') === 'Replay backtest').click();
await wait(400);
// The replay dialog: set a valid date, wait for Start replay to enable.
const dateInput = docAll('input[type="date"]')[0];
assert(dateInput, 'the replay date picker is shown');
await until(() => Boolean(dateInput.min), 'the availability check to clamp the picker');
dateInput.value = '2024-01-01';
dateInput.dispatchEvent(new window.Event('input', { bubbles: true }));
const startButton = docAll('button').find((b) => /start replay/i.test(b.textContent));
const enableWait = Date.now();
while (startButton.disabled && Date.now() - enableWait < 5000) await wait(50);
assert(!startButton.disabled, 'Start replay enables');
startButton.click();
// The floating overlay takes over the chart.
await until(() => Boolean(window.document.querySelector('.chart-replay:not([hidden])')), 'the replay overlay');
await wait(200);
const journalOverlayButton = [...window.document.querySelectorAll('.chart-replay button')].find((b) => /journal/i.test(b.textContent));
assert(journalOverlayButton, 'the overlay offers Journal');
journalOverlayButton.click();
await wait(300);
const dialog = docAll('.modal').pop();
assert(dialog, 'the journal dialog opens from the replay');
const label = [...dialog.querySelectorAll('.field__label')].find((n) => /ALSO CAPTURE/.test(n.textContent));
assert(label, 'ALSO CAPTURE renders in the replay journal dialog');
const tfRow = label.parentElement.querySelector('.row--wrap');
const offered = [...tfRow.querySelectorAll('.chip')].map((c) => c.textContent);
console.log('  replay offers:', offered.join(' '));
assert(!offered.some((t) => /^(1S|5S|10S)$/.test(t)), 'no second-resolution captures in a replay');
assert(offered.includes('1H') && offered.includes('1D'), 'aggregatable timeframes are offered');
const oneHour = [...tfRow.querySelectorAll('.chip')].find((c) => c.textContent === '1H');
oneHour.click();
await wait(60);
const pin = docAll('.modal button').find((b) => b.textContent.trim() === 'Pin to journal');
pin.click();
await until(() => posted.length > 0, 'the journal POST', 12000);
const entry = posted[0];
const captions = entry.images.map((img) => img.caption);
console.log('  image captions:', JSON.stringify(captions));
assert(captions[0].includes('REPLAY'), 'the snapshot is the replay');
assert(captions[1] === '1H REPLAY', 'the 1H capture is labelled as replay');
assert(entry.images.length === 2, 'snapshot + 1H capture');
const contextCalls = historyCalls.filter((c) => c.method === 'POST' && /"action"\s*:\s*"context"/.test(c.body));
console.log('  context calls:', contextCalls.map((c) => c.body.match(/"timeframeMinutes":\s*\d+/)?.[0]).join(' | '));
assert(contextCalls.some((c) => /"timeframeMinutes"\s*:\s*60/.test(c.body)), 'the 1H context was requested from the archive, not the live feed');
console.log('OK — replay journal: automatic 1H capture from the revealed tape + archive context, filed with the tools');
await cleanup?.();
process.exit(0);
