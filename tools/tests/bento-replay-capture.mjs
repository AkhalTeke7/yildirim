/**
 * Bento replay → Journal: the Bento replay sheet runs on the shared chart, and
 * its overlay's Journal action opens the Bento send sheet. During a backtest
 * that sheet must offer ALSO CAPTURE chips (the revealed tape is what a capture
 * may read), file the selected timeframe captioned `REPLAY`, and ask the
 * archive for that timeframe's context — never the live candle feed.
 *
 *   PORT=8080 node tools/preview-dashboard.mjs &
 *   npm install --no-save --package-lock=false jsdom
 *   node --experimental-default-type=module tools/tests/bento-replay-capture.mjs
 */
import assert from 'node:assert/strict';
import { JSDOM } from 'jsdom';

const BASE = 'http://127.0.0.1:8080';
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
// Bento's shell asks the viewport how it is being viewed; jsdom has no media queries.
if (typeof window.matchMedia !== 'function') {
  window.matchMedia = (query) => ({
    media: query, matches: false, onchange: null,
    addEventListener() {}, removeEventListener() {}, addListener() {}, removeListener() {}, dispatchEvent: () => false,
  });
  globalThis.matchMedia = window.matchMedia;
}
window.localStorage.setItem('yildirim.token', 'preview');
window.localStorage.setItem('yildirim.remote.token', 'preview');

const nodeFetch = globalThis.fetch;
const posted = [];
const historyCalls = [];
const liveFeedCalls = [];
globalThis.fetch = async (input, init) => {
  const url = typeof input === 'string' ? (input.startsWith('http') ? input : BASE + input) : input;
  const body = init?.body ? String(init.body) : '';
  if (String(url).includes('/api/markets/history')) historyCalls.push({ method: init?.method || 'GET', url: String(url), body });
  if (/\/api\/markets\/candles\?/.test(String(url))) liveFeedCalls.push(String(url));
  if (init?.body && /\/api\/journal\/trades$/.test(String(url))) {
    try { posted.push(JSON.parse(init.body)); } catch { posted.push(init.body); }
  }
  // First replay day: no earlier daily candles. Only the revealed minutes
  // may supply the selected daily attachment.
  if (body && String(url).endsWith('/api/markets/history')) {
    const msg = JSON.parse(body);
    if (msg.action === 'context' && msg.timeframeMinutes === 1440) return Response.json({context:[]});
  }
  const response = await nodeFetch(url, init);
  if (!init?.body && /\/api\/markets\/history\?symbol=/.test(String(url))) {
    const info = await response.json();
    // Only two days saved: Open must not download an extra month for context.
    return Response.json({ ...info, first: info.last - 2 * 86400000 });
  }
  return response;
};
globalThis.WebSocket = class { constructor() { this.readyState = 0; } addEventListener() {} send() {} close() {} };

const wait = (ms = 60) => new Promise((resolve) => setTimeout(resolve, ms));
const bus = await import('../../app/src/main/assets/remote/js/bus.js');
const { createChartDialogs } = await import('../../app/src/main/assets/remote/js/bento/chart-dialogs.js');
const marketsView = (await import('../../app/src/main/assets/remote/js/views/markets.js')).default;

const toasts = [];
const ctx = { toast: (text, opts) => toasts.push({ text, tone: opts?.tone }), go: () => {}, on: bus.on,
  features: [], parts: [], chartSheets: true };
const chartUi = createChartDialogs(ctx);
const root = window.document.createElement('div');
window.document.body.append(root);
const cleanup = await marketsView({ ...ctx, chartUi, bus, socket: {}, status: null }, root, {});

async function until(check, label, timeout = 12000) {
  const started = Date.now();
  while (Date.now() - started < timeout) {
    if (check()) return;
    await wait(80);
  }
  throw new Error(`timed out waiting for ${label}`);
}
const docAll = (selector) => [...window.document.querySelectorAll(selector)];
const text = (node) => (node.textContent || '').trim();

// ---- Replay from the chart rail, through Bento's replay sheet.
await until(() => root.querySelector('button[aria-label="Replay backtest"]'), 'the Replay button');
root.querySelector('button[aria-label="Replay backtest"]').click();
const openButton = await (async () => {
  await until(() => docAll('button').some((b) => /open replay/i.test(text(b))), 'the Bento replay sheet');
  return docAll('button').find((b) => /open replay/i.test(text(b)));
})();
// The Bento sheet picks a legal start date from the availability probe itself.
await until(() => !openButton.disabled, 'Open replay to enable', 8000);
const sheetStart = window.document.querySelector('[aria-label="Choose replay start date"]');
const sheetEnd = window.document.querySelector('[aria-label="Choose replay end date"]');
assert(sheetEnd, 'the archive offers an end date');
// Bento's picker shows its two days as text, not as `<input type="date">`.
const shown = (field) => (field.querySelector('strong')?.textContent || '').trim();
assert(shown(sheetStart) && shown(sheetEnd), 'both seeded days are on screen');
assert.equal(shown(sheetEnd), shown(sheetStart),
  'a fresh sheet seeds a one-day session, as the classic panel and both phone prompts do');
assert(!window.document.body.textContent.includes('Months of context'), 'context is fixed, not an editable field');
openButton.click();
// Bento's own replay panel, mounted into the shared chart's replay host.
await until(() => Boolean(window.document.querySelector('.b-replay-panel:not([hidden])')), 'the Bento replay panel');
await wait(300);
const openCall = historyCalls.map(call => { try { return JSON.parse(call.body); } catch { return null; } }).find(call => call?.action === 'open');
assert(!historyCalls.some(call => /"action"\s*:\s*"download"/.test(call.body)), "a replayable start does not initiate a download");
assert.equal(openCall.lookbackMonths, 1, 'one month of prior context is sent to the phone');
assert(Number.isFinite(openCall.endExclusive) && openCall.endExclusive > 0, 'the chosen inclusive end is sent as an exclusive UTC-5 boundary');
const nextButton = [...window.document.querySelectorAll('.b-replay-panel button')].find((b) => /\+1 candle/i.test(text(b)));
nextButton.click();
await until(() => historyCalls.some(call => /"action"\s*:\s*"next"/.test(call.body)), 'bounded next request');
const nextCall = historyCalls.map(call => { try { return JSON.parse(call.body); } catch { return null; } }).find(call => call?.action === 'next');
assert.equal(nextCall.endExclusive, openCall.endExclusive, 'the server receives the same end boundary for every step');

// ---- Journal, from the replay panel — the real Bento route.
const journalButton = [...window.document.querySelectorAll('.b-replay-panel button')].find((b) => /journal/i.test(text(b)));
assert(journalButton, 'the replay overlay offers Journal');
journalButton.click();
await wait(400);

const sheet = docAll('.b-sheet').pop();
assert(sheet, 'the Bento send-to-journal sheet opened over the chart');
const captureLabel = [...sheet.querySelectorAll('.b-send-card__label, .b-tile__label, .b-label, div')]
  .find((node) => node.children.length === 0 && /ALSO CAPTURE/i.test(text(node)));
assert(captureLabel, 'ALSO CAPTURE renders in the Bento replay journal sheet');
const tile = captureLabel.closest('.b-tile') || captureLabel.parentElement;
const chipTexts = [...tile.querySelectorAll('.b-chip')].map(text);
console.log('  replay offers:', chipTexts.join(' '));
assert(chipTexts.length > 0, 'the replay offers other timeframes to capture');
assert(!chipTexts.some((label) => /^(1S|5S|10S)$/.test(label)), 'no second-resolution captures in a replay');
assert(chipTexts.includes('1H'), '1H is offered — the revealed tape can be aggregated to it');
assert(!chipTexts.includes('1M'), 'the replay\'s own timeframe is not offered again');

const chipIn = (label) => [...tile.querySelectorAll('.b-chip')].find((node) => text(node) === label);
chipIn('1H').click();
await wait(80);
assert(chipIn('1H').classList.contains('b-chip--active'), 'the 1H chip turns on');
chipIn('1D').click();
const pin = [...sheet.querySelectorAll('button')].find((node) => text(node) === 'Pin to journal');
assert(pin, 'the sheet has a save button');
pin.click();
await until(() => posted.length > 0, 'the journal POST', 15000);

const entry = posted[0];
const captions = entry.images.map((image) => image.caption);
console.log('  image captions:', JSON.stringify(captions), '· slots:', entry.images.map((i) => i.slot).join(','));
assert.equal(entry.images.length, 3, 'the replay snapshot plus both selected captures');
assert(captions[0].includes('REPLAY'), 'the replay snapshot says so');
assert.equal(captions[1], '1H REPLAY', 'the automatic capture is captioned as a replay');
assert.equal(captions[2], '1D REPLAY', 'one partial daily candle files with the selected label');
assert.deepEqual(entry.images.map((i) => i.slot), [0, 1, 2], 'slots stay dense');
assert(entry.images.every((image) => String(image.src).startsWith('data:image/png')), 'both pictures are PNGs');
assert.equal(liveFeedCalls.length, 0, 'a replay capture never reads the live candle feed');
const contextCalls = historyCalls.filter((call) => call.method === 'POST' && /"action"\s*:\s*"context"/.test(call.body));
console.log('  context calls:', contextCalls.map((call) => call.body.match(/"timeframeMinutes":\s*\d+/)?.[0]).join(' | ') || '(none)');
assert(contextCalls.some((call) => /"timeframeMinutes"\s*:\s*60/.test(call.body)), 'the 1H bars came from the archive context, not the live feed');
console.log('OK — Bento replay ALSO CAPTURE: chips offered from the replay, 1H filed as "1H REPLAY" from revealed tape + archive context');
await cleanup?.();
process.exit(0);
