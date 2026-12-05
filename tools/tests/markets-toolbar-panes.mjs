/** Round eight, live: the markets view boots with the drawing toolbar in the top
 * command row, split panes carry their own indicators button, and pane labels
 * never show a foreign broker prefix.
 * npm install --no-save --package-lock=false jsdom
 * node --experimental-default-type=module tools/tests/markets-toolbar-panes.mjs */
import assert from 'node:assert/strict';
import { JSDOM } from 'jsdom';

const dom = new JSDOM('<!doctype html><html><body></body></html>', { url: 'http://phone.test', pretendToBeVisual: true });
for (const key of ['window', 'document', 'Node', 'HTMLElement', 'MouseEvent', 'localStorage']) {
  globalThis[key] = dom.window[key];
}
Object.defineProperty(globalThis, 'navigator', { value: dom.window.navigator, configurable: true });
globalThis.ResizeObserver = class { observe() {} disconnect() {} };
globalThis.WebSocket = class { constructor() {} close() {} addEventListener() {} };

// No real canvas in jsdom: every 2d call is a no-op, every read a neutral value.
const ctx2d = () => new Proxy({}, {
  get(target, prop) {
    if (prop === 'canvas') return { width: 600, height: 400 };
    if (prop === 'measureText') return (text) => ({ width: String(text ?? '').length * 6 });
    if (prop === 'getImageData') return (x, y, w, h) => ({ data: new Uint8ClampedArray(Math.max(4, w * h * 4)), width: w, height: h });
    if (prop === 'createLinearGradient' || prop === 'createRadialGradient' || prop === 'createPattern') return () => ({ addColorStop() {} });
    if (!(prop in target)) target[prop] = () => {};
    return target[prop];
  },
  set(target, prop, value) { target[prop] = value; return true; },
});
dom.window.HTMLCanvasElement.prototype.getContext = () => ctx2d();

const LAST = 1700000000000;
const candles = (count, stepMs) => Array.from({ length: count }, (_, n) => ({
  t: LAST - (count - 1 - n) * stepMs, o: 100, c: 101, h: 110, l: 90, v: 10,
}));
const chartPayload = () => ({
  symbol: 'XAUUSD', liveSymbol: 'DUKASCOPY:XAUUSD', interval: '5', status: 'Live',
  candles: candles(300, 60000), drawings: [], requestedBars: 300,
  intervals: [{ value: '5', label: '5M' }, { value: '15', label: '15M' }, { value: '1S', label: '1S' }],
});
// The split the user photographed: one instrument, one pane per timeframe, and
// the pane feed answers under a *different* provider prefix than the live head.
const panesPayload = () => ({
  layout: 'split-v', label: 'Two charts', count: 2, rows: 1, columns: 2,
  layouts: [{ id: 'single', label: 'One chart', count: 1 }, { id: 'split-v', label: 'Two charts', count: 2 }],
  panes: [{ index: 1, symbol: 'OANDA:XAUUSD', interval: '1S', candles: candles(120, 1000), status: 'Live', requestedBars: 300 }],
});
const payloadFor = (path) => {
  const url = String(path);
  if (url.includes('/markets/pairs')) return { pairs: [{ pair: 'Gold', symbol: 'XAUUSD', fixed: 2 }] };
  if (url.includes('/markets/chart')) return chartPayload();
  if (url.includes('/markets/panes')) return panesPayload();
  if (url.includes('/markets/skins')) return { skins: [], backgrounds: [] };
  if (url.includes('/candle-themes')) return { bull: '#0c0', bear: '#c00', themes: [] };
  if (url.includes('/markets/drawings')) return { drawings: [] };
  if (url.includes('/indicators/chart')) return { attached: [], hidden: [] };
  if (url.includes('/alerts')) return { alerts: [] };
  return {};
};
globalThis.fetch = async (path) => ({
  ok: true, status: 200,
  json: async () => payloadFor(path),
  text: async () => JSON.stringify(payloadFor(path)),
});

const { default: marketsView } = await import('../../app/src/main/assets/remote/js/views/markets.js');
const container = document.createElement('div');
document.body.append(container);
const ctx = { bus: { on: () => () => {}, emit: () => {} }, features: [{ id: 'indicators' }] };
await marketsView(ctx, container, {});
for (let i = 0; i < 12; i += 1) await new Promise((resolve) => setTimeout(resolve, 25));

// --- 6. the drawing toolbar lives in the top command row -------------------
const topbar = container.querySelector('.chart-topbar');
assert.ok(topbar, 'the command row renders');
const slot = topbar.querySelector('.chart-drawing-toolbar');
assert.ok(slot, 'the drawing toolbar slot sits in the top row');
assert.ok(slot.querySelector('.chart-tool-sidebar'), 'and it carries the drawing sidebar');
const kids = [...topbar.children];
assert.deepEqual(kids.map((node) => node.className), ['chart-intervals', 'chart-select', 'chart-drawing-toolbar'],
  'row order: intervals · bars-count select · drawing toolbar');
const commandbar = container.querySelector('.chart-commandbar');
const commandKids = [...commandbar.children];
assert.equal(commandKids[0], topbar, 'the topbar leads the command bar');
assert.ok(commandKids[1].querySelector('.chart-toolbar__tools'), 'the chart-settings group follows it');
const body = container.querySelector('.chart-body');
assert.ok(body, 'the chart body renders');
assert.equal(body.children.length, 1, 'the body has no rail column left');
assert.ok(body.firstElementChild.classList.contains('chart-grid'), 'the pane grid is its only child');

// --- 4/5. panes: bare label, own indicators button -------------------------
const pane = container.querySelector('.chart--pane[data-pane="1"]');
assert.ok(pane, 'the split pane renders');
const label = pane.querySelector('.chart-pane__label').textContent;
assert.ok(label.includes('XAUUSD'), 'the pane label names the instrument');
assert.ok(!label.includes('OANDA'), `the pane label never carries the feed's broker prefix (got "${label}")`);
const paneButton = pane.querySelector('.chart-pane__indicators');
assert.ok(paneButton, 'the pane carries its own indicators button');
assert.match(paneButton.getAttribute('title') || '', /pane 2/i, 'the button says which pane it serves');

// The pane button opens the dialog scoped to that pane.
paneButton.dispatchEvent(new dom.window.MouseEvent('click', { bubbles: true }));
for (let i = 0; i < 12; i += 1) await new Promise((resolve) => setTimeout(resolve, 25));
const modal = document.querySelector('.modal');
assert.ok(modal, 'the pane button opens the indicators dialog');
assert.match(modal.textContent, /pane 2/i, 'the dialog is scoped to the pane that opened it');

console.log('OK — live boot: drawing toolbar in the top row between bars-count and chart settings, split pane labels bare, every pane opens its own indicators dialog');
