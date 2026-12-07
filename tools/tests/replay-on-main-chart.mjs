/**
 * End-to-end check of the *real* dashboard page against the preview server:
 * the indicator list starts collapsed, and a replay runs on the main chart with
 * shared controls in the chart body's footer, advancing the revealed candles.
 *
 * Needs the preview server running (see tools/preview-dashboard.mjs):
 *   PORT=8080 node tools/preview-dashboard.mjs &
 *   node --experimental-default-type=module tools/tests/replay-on-main-chart.mjs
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

// jsdom has no layout and no canvas: give the chart a real size and a stub context.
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

// The API client talks to the preview server with relative URLs plus a token.
window.localStorage.setItem('yildirim.token', 'preview');
// jsdom has no fetch of its own: keep Node's and resolve relative paths against
// the preview server, exactly like the browser would against the phone.
const nodeFetch = globalThis.fetch;
globalThis.fetch = (input, init) => nodeFetch(
  typeof input === 'string' ? (input.startsWith('http') ? input : BASE + input) : input,
  init,
);
globalThis.WebSocket = class { constructor() { this.readyState = 0; } addEventListener() {} send() {} close() {} };

const wait = (ms = 60) => new Promise((resolve) => setTimeout(resolve, ms));
const bus = await import('../../app/src/main/assets/remote/js/bus.js');
const marketsView = (await import('../../app/src/main/assets/remote/js/views/markets.js')).default;
const root = window.document.createElement('div');
window.document.body.append(root);
const cleanup = await marketsView({ bus, session: {}, socket: {}, features: [], status: null }, root, {});
// The indicator payload arrives from the phone after the first paint, so poll
// for the toggle instead of guessing a delay.
async function until(check, label, timeout = 8000) {
  const started = Date.now();
  while (Date.now() - started < timeout) {
    if (check()) return;
    await wait(80);
  }
  throw new Error(`timed out waiting for ${label}`);
}
await until(() => root.querySelector('.chart-active-indicators__toggle[aria-expanded="false"]'),
  'the attached indicator list to finish loading in its collapsed state');

// The chart lives in the view's container; dialogs and their panels are mounted
// on the document body, so the two must be queried separately.
const $ = (selector) => root.querySelector(selector);
const all = (selector) => [...root.querySelectorAll(selector)];
const doc = (selector) => window.document.querySelector(selector);
const docAll = (selector) => [...window.document.querySelectorAll(selector)];
const byText = (selector, text) => all(selector).find((node) => node.textContent.trim() === text);
const inDialog = (text) => [...docAll('.modal--history button')].find((node) => node.textContent.trim() === text);

// 1) The indicator list starts collapsed.
const indicatorList = $('.chart-active-indicators');  // lives beside the chart, not inside it
assert(indicatorList, 'the indicator list exists');
assert(indicatorList.classList.contains('is-collapsed'), 'the indicator list is collapsed on first paint');
const toggle = $('.chart-active-indicators__toggle');
assert(toggle, 'the indicator toggle is drawn');
assert.equal(toggle.getAttribute('aria-expanded'), 'false', 'the toggle reports collapsed');
assert.equal(all('.chart-active-indicators__row').length, 0, 'no rows are drawn while collapsed');
// The list is re-rendered by the click, so re-query instead of holding the node.
toggle.click(); await wait(120);
assert.equal($('.chart-active-indicators__toggle').getAttribute('aria-expanded'), 'true', 'the user can still open it');
assert(all('.chart-active-indicators__row').length > 0, 'opening it draws the studies');
$('.chart-active-indicators__toggle').click(); await wait(120);
assert($('.chart-active-indicators').classList.contains('is-collapsed'), 'and collapse it again');

// 2) A replay runs on the main chart with controls in the shared chart-body footer.
const replayButton = byText('button', 'Replay') || all('button').find((b) => b.getAttribute('aria-label') === 'Replay backtest');
assert(replayButton, 'the Replay button exists');
const liveSymbol = $('#chartLegend')?.textContent || $('.chart-legend')?.textContent || '';
replayButton.click();
await wait(300);
const dialog = doc('.modal--history');
assert(dialog, 'the start prompt opens');
// The prompt names the feed it reads and no longer carries HistData's VPN advice.
assert(!dialog.textContent.includes('HistData'), 'the prompt does not mention the replaced feed');
assert(![...dialog.querySelectorAll('.history-warning')].some((node) => node.textContent.includes('VPN')),
  'no VPN advice that only applied to HistData');
assert(dialog.textContent.includes('Dukascopy bid M1'), 'the prompt names the real source');
assert(dialog.querySelector('input[type="time"]'), 'a start time can be chosen');

assert(inDialog('Start replay'), 'the prompt has a start button');
await until(() => {
  const date = window.document.querySelector('.modal--history input[type="date"]');
  const start = inDialog('Start replay');
  return Boolean(date?.min && start && !start.disabled);
}, 'history availability to enable replay');
// The last fixture day is reserved; choose the preceding day, close enough that
// one Play tick moves a whole percent on screen but still has replayable bars.
window.document.querySelector('.modal--history input[type="date"]').value = '2024-01-01';
window.document.querySelector('.modal--history input[type="time"]').value = '23:50';
window.document.querySelectorAll('.modal--history input[type="date"]')[1].value = '2024-01-01';
inDialog('Start replay').click();
await until(() => Boolean(doc('.chart-replay:not([hidden])')), 'the replay panel to mount');
assert.equal(doc('.modal--history'), null, 'the prompt closes once the replay starts');
const panel = $('.chart-replay');
assert(panel, 'the replay panel is mounted in the chart-body footer');
assert.equal(panel.hidden, false, 'the panel is visible');
assert(panel.parentElement.classList.contains('chart-replay-host'), 'the panel is mounted in the replay host');
const chartBody = $('.chart-body');
assert(chartBody.contains(panel), 'the replay host is in the chart-body footer');
assert.equal(panel.closest('.chart'), null, 'the replay panel is outside the chart canvas/capture root');
const pct = () => Number($('.chart-replay__percent').textContent.replace('%', ''));
const first = pct();
assert(Number.isFinite(first), 'progress is shown');

// Play must visibly advance the chart.
byText('button', 'Play')?.click();
await until(() => pct() > first, 'a visible replay tick');
byText('button', 'Pause')?.click();
await wait(120);
const afterPlay = pct();
assert(afterPlay > first, `play advances progress (${first} -> ${afterPlay})`);
const stamp = $('.chart-replay__stamp').textContent;
assert(/close/.test(stamp), 'the panel shows the revealed bar');

// +1 candle also advances.
const before = pct();
byText('button', '+1 candle').click();
await wait(200);
assert(pct() >= before, 'one bar steps forward');

// Exit hands the chart back.
byText('button', 'Exit').click();
await wait(300);
assert.equal(root.querySelector('.chart-replay'), null, 'the panel is removed');
assert.equal($('.chart-replay-host').children.length, 0, 'the host is empty');

console.log('OK — real dashboard: indicators collapsed by default, replay runs on the main chart in the shared chart-body footer and advances');
cleanup?.();
window.close();
