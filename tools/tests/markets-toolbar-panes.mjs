/** The markets view boots with the drawing rail beside the pane grid, split
 * panes carry their own indicators button, provider aliases hydrate one shared
 * drawing sheet, and canvas legends show bare instrument codes.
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
const paintedText = [];
const paintedLegends = new Map();

// No real canvas in jsdom: every 2d call is a no-op, every read a neutral value.
// Capture legend labels per chart so provider-prefix assertions cover the pixels
// the primary and extra canvases paint, not a hidden DOM label.
const ctx2d = (chartName) => new Proxy({}, {
  get(target, prop) {
    if (prop === 'canvas') return { width: 600, height: 400 };
    if (prop === 'measureText') return (text) => ({ width: String(text ?? '').length * 6 });
    if (prop === 'fillText') return (text) => {
      const label = String(text);
      paintedText.push(label);
      if (['XAUUSD', 'OANDA:XAUUSD', 'DUKASCOPY:XAUUSD'].includes(label)) paintedLegends.set(chartName, label);
    };
    if (prop === 'getImageData') return (x, y, w, h) => ({ data: new Uint8ClampedArray(Math.max(4, w * h * 4)), width: w, height: h });
    if (prop === 'createLinearGradient' || prop === 'createRadialGradient' || prop === 'createPattern') return () => ({ addColorStop() {} });
    if (!(prop in target)) target[prop] = () => {};
    return target[prop];
  },
  set(target, prop, value) { target[prop] = value; return true; },
});
dom.window.HTMLCanvasElement.prototype.getContext = function getContext() {
  const chartName = this.closest('.chart')?.dataset.pane || 'primary';
  return ctx2d(chartName);
};

const LAST = 1700000000000;
const candles = (count, stepMs) => Array.from({ length: count }, (_, n) => ({
  t: LAST - (count - 1 - n) * stepMs, o: 100, c: 101, h: 110, l: 90, v: 10,
}));
const splitDrawing = {
  id: 'pane-drawing', tool: 'text', text: 'mirrored-note',
  t1: LAST - 60_000, t2: LAST - 60_000, p1: 100, p2: 100, color: '#cc3344',
};
const legacyProviderDrawing = {
  id: 'legacy-provider-drawing', tool: 'text', text: 'migrated-note',
  t1: LAST - 120_000, t2: LAST - 120_000, p1: 102, p2: 102, color: '#4477cc',
};
localStorage.setItem('yildirim.webDrawings.OANDA:XAUUSD|5', JSON.stringify([legacyProviderDrawing]));
const chartPayload = () => ({
  symbol: 'DUKASCOPY:XAUUSD', liveSymbol: 'DUKASCOPY:XAUUSD', interval: '5', status: 'Live',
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
const drawingRequests = [];
const payloadFor = (path) => {
  const url = String(path);
  if (url.includes('/markets/drawings')) drawingRequests.push(url);
  if (url.includes('/markets/pairs')) return { pairs: [{ pair: 'Gold', symbol: 'XAUUSD', fixed: 2 }] };
  if (url.includes('/markets/chart')) return chartPayload();
  if (url.includes('/markets/panes')) return panesPayload();
  if (url.includes('/markets/skins')) return { skins: [], backgrounds: [] };
  if (url.includes('/candle-themes')) return { bull: '#0c0', bear: '#c00', themes: [] };
  if (url.includes('/markets/drawings')) return { drawings: [splitDrawing] };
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

// --- 6. the drawing rail occupies the chart body's left column -------------
const topbar = container.querySelector('.chart-topbar');
assert.ok(topbar, 'the command row renders');
assert.deepEqual([...topbar.children].map((node) => node.className), ['chart-full-symbol-slot', 'chart-intervals', 'chart-select'],
  'the topbar starts with the fullscreen-only symbol slot, then timeframe and bars-count controls');
assert.equal(topbar.querySelector('.chart-drawing-toolbar'), null, 'the drawing rail is not duplicated in the command row');
const chartCard = container.querySelector('.chart-card');
const symbolSlot = topbar.querySelector('.chart-full-symbol-slot');
const expandChart = container.querySelector('.chart-expand-button');
assert.ok(symbolSlot && expandChart, 'fullscreen has its own compact instrument slot');
assert.equal(symbolSlot.children.length, 0, 'Classic keeps its regular picker in the header outside fullscreen');
expandChart.click();
assert(chartCard.classList.contains('chart-card--full'), 'the chart enters fullscreen styling');
const compactSymbol = symbolSlot.querySelector('.chart-instrument__trigger');
assert.ok(compactSymbol, 'Classic moves its existing picker into the fullscreen toolbar');
assert.equal(compactSymbol.textContent.trim(), 'XAUUSD', 'fullscreen shows only the bare symbol name');
compactSymbol.click();
assert.equal(symbolSlot.querySelector('.chart-instrument__picker').open, true, 'the compact control opens the normal symbol menu');
expandChart.click();
assert(!chartCard.classList.contains('chart-card--full'), 'the chart exits fullscreen');
assert(container.querySelector('.chart-instrument__control .chart-instrument__picker'), 'the Classic picker returns to its normal header');
const commandbar = container.querySelector('.chart-commandbar');
const commandKids = [...commandbar.children];
assert.equal(commandKids[0], topbar, 'the topbar leads the command bar');
assert.deepEqual(commandKids.map((node) => node.className), ['chart-topbar', 'chart-pinned-tools-dock', 'chart-controls'],
  'command order: chart controls, pinned-tools dock, settings');
const body = container.querySelector('.chart-body');
assert.ok(body, 'the chart body renders');
assert.equal(body.children.length, 3, 'the body owns the left rail, pane grid and replay footer');
assert.ok(body.children[0].classList.contains('chart-tool-sidebar'), 'the drawing rail is the first body column');
assert.ok(body.children[1].classList.contains('chart-grid'), 'the pane grid occupies the second body column');
assert.ok(body.children[2].classList.contains('chart-replay-host'), 'the replay controls are a sibling below the chart');

// --- 4/5. panes: bare canvas legend, own indicators control ----------------
const pane = container.querySelector('.chart--pane[data-pane="1"]');
assert.ok(pane, 'the split pane renders');
const paneGrid = container.querySelector('.chart-grid');
assert.equal(container.querySelector('.chart-dmenu').parentElement, paneGrid,
  'the drawing menu overlays the whole pane grid instead of being clipped to pane zero');
assert.equal(container.querySelector('.chart-object-menu').parentElement, paneGrid,
  'the box/level menu can open over the pane that received the interaction');
assert.equal(pane.querySelector('.chart-pane__label'), null, 'the canvas legend is not duplicated by a detached pane label');
assert.equal(paintedLegends.get('primary'), 'XAUUSD', 'the primary canvas legend uses the bare instrument code');
assert.equal(paintedLegends.get('1'), 'XAUUSD', 'the split-pane canvas legend uses the bare instrument code');
assert(!paintedText.some((text) => text.includes('OANDA:') || text.includes('DUKASCOPY:')),
  `no canvas legend advertises a provider prefix (got ${paintedText.filter((text) => text.includes('OANDA:') || text.includes('DUKASCOPY:')).join(', ')})`);
assert.equal(paintedText.filter((text) => text === 'mirrored-note').length, 2,
  'a drawing loaded from a provider-qualified pane is painted on every pane showing that instrument');
assert.equal(paintedText.filter((text) => text === 'migrated-note').length, 2,
  'a legacy provider-scoped browser drawing migrates and paints on every matching pane');
assert(drawingRequests.length >= 1, 'the provider-qualified split pane hydrates its drawing sheet');
for (const request of drawingRequests) {
  const url = new URL(request, 'http://phone.test');
  assert.equal(url.searchParams.get('symbol'), 'XAUUSD',
    `drawing hydration uses the catalogue identity, not a provider-qualified alias (${request})`);
}
const canonicalCache = JSON.parse(localStorage.getItem('yildirim.webDrawings.XAUUSD|*') || '[]');
assert(canonicalCache.some((drawing) => drawing.id === legacyProviderDrawing.id),
  'the legacy provider-scoped drawing is migrated into the canonical cache');
assert.equal(localStorage.getItem('yildirim.webDrawings.OANDA:XAUUSD|*'), null,
  'a provider alias does not create a duplicate local drawing cache');
const paneButton = pane.querySelector('.chart-active-indicators__toggle');
assert.ok(paneButton, 'the pane carries its own active-indicator list control');
assert.match(paneButton.getAttribute('aria-label') || '', /pane 2/i, 'the button says which pane it serves');

// The pane control opens the dialog scoped to that pane.
paneButton.dispatchEvent(new dom.window.MouseEvent('click', { bubbles: true }));
for (let i = 0; i < 12; i += 1) await new Promise((resolve) => setTimeout(resolve, 25));
const modal = document.querySelector('.modal');
assert.ok(modal, 'the pane control opens the indicators dialog');
assert.match(modal.textContent, /pane 2/i, 'the dialog is scoped to the pane that opened it');

console.log('OK — live boot: left drawing rail, bare pane canvas legend, per-pane indicator list and dialog');
