/**
 * A replay in split view: every pane shows the same moment, not the live feed.
 *
 * Split view is several timeframes of one instrument. When the replay takes the
 * card over it used to fill only pane 0: the other cells kept their live feed, so
 * a four-chart screen read as one chart from 2009 next to three from today, and a
 * pane that had not loaded yet sat on "Requesting candles…" beside a running
 * replay. This test drives the real `views/markets.js` under jsdom and asserts:
 *
 *   1. a replay paint reaches the extra panes, at *their* interval, through the
 *      same `host.candlesAt(minutes)` the journal's timeframe capture uses;
 *   2. a live `panes.update` that arrives mid-replay does not drag a following
 *      pane back to today (the cell keeps the revealed tape, marked REPLAY);
 *   3. changing a focused extra pane to 15M requests that feed interval and a
 *      delayed update from its old 5M feed cannot revert the selection;
 *   4. a pane on a different instrument keeps its own live feed;
 *   5. `host.exit()` gives the panes back to the feed at the selected interval,
 *      with live candles and without the REPLAY marker.
 *
 * Run with
 *   node --experimental-default-type=module tools/tests/replay-split-web.mjs
 */
import assert from 'node:assert/strict';
import { JSDOM } from 'jsdom';

const dom = new JSDOM('<!doctype html><body></body>', { url: 'http://phone.test' });
for (const k of ['window', 'document', 'navigator', 'localStorage', 'location']) {
  Object.defineProperty(globalThis, k, { value: dom.window[k], configurable: true });
}
globalThis.ResizeObserver = class { observe() {} disconnect() {} };
window.requestAnimationFrame = (fn) => window.setTimeout(fn, 1);
window.cancelAnimationFrame = window.clearTimeout;

/** Every string the charts drew, with the canvas it was drawn on. */
const drawn = [];
dom.window.HTMLCanvasElement.prototype.getContext = function () {
  const canvas = this;
  const ctx = {
    measureText: () => ({ width: 30 }),
    fillText: (text) => drawn.push({ canvas, text: String(text) }),
    getImageData: () => ({ data: [0, 0, 0, 255] }),
  };
  return new Proxy(ctx, { get: (o, k) => o[k] ?? (() => {}), set: (o, k, v) => ((o[k] = v), true) });
};

const { api } = await import('../../app/src/main/assets/remote/js/api.js');
const markets = (await import('../../app/src/main/assets/remote/js/views/markets.js')).default;

const DAY_MS = 86_400_000;
const bar = (t, o, c, h, l) => ({ t, o, c, h, l, v: 1 });
// Live tape around 100, revealed history around 4029 — impossible to confuse.
const live = (base) => Array.from({ length: 60 }, (_, i) => bar(1700000000000 + i * 300000, base, base + 0.5, base + 2, base - 2));
const liveMain = live(100);
const livePane = live(101);
const revealed = (minutes) => Array.from({ length: 40 }, (_, i) => bar(
  1260000000000 + i * minutes * 60000, 4020, 4029.725, 4033, 4014,
));

const panes = [
  { index: 0, symbol: 'XAUUSD', interval: '1', candles: liveMain },
  { index: 1, symbol: 'OANDA:XAUUSD', interval: '5', candles: livePane },
  { index: 2, symbol: 'FX_IDC:EURUSD', interval: '5', candles: livePane },
];
const handlers = new Map();
let capturedHost = null;
const askedMinutes = [];
const ctx = {
  features: [],
  bus: { on: (name, fn) => { handlers.set(name, fn); return () => handlers.delete(name); } },
  // The page's replay dialog is the module under test's hook: capture the host.
  chartUi: { replay: (symbol, host) => { capturedHost = host; return { close() {} }; } },
};

api.get = async (path) => {
  if (path === '/api/markets/panes') return { layout: 'split-h', label: 'Two rows', count: 3, rows: 2, columns: 2, panes };
  if (path.startsWith('/api/indicators/chart')) return { attached: [{ id: 'study', title: 'Test study', visible: true }] };
  if (path.endsWith('/pairs')) return { pairs: [{ pair: 'Gold', symbol: 'XAUUSD' }] };
  if (path.endsWith('/chart')) return { ...panes[0], status: 'Live', intervals: [{ value: '1', label: '1M' }, { value: '5', label: '5M' }, { value: '15', label: '15M' }] };
  if (path.endsWith('/skins')) return { skins: [] };
  if (path.endsWith('/alerts')) return { alerts: [] };
  return { themes: [] };
};
api.put = async () => ({});
const runs = [], scopes = [], paneOpenCalls = [];
const originalGet = api.get;
api.get = async path => { if(path.startsWith('/api/indicators/chart')) scopes.push(path); return originalGet(path); };
api.post = async (path, body) => {
  if (path === '/api/indicators/run') { runs.push(body); return { result: { overlay: true, labels: [] } }; }
  if (path === '/api/markets/panes/open') {
    paneOpenCalls.push({ ...body });
    panes[body.index] = { ...panes[body.index], symbol: body.symbol, interval: body.interval, candles: livePane };
    return { chart: panes[body.index] };
  }
  return {};
};

const root = document.createElement('main');
document.body.append(root);
const dispose = await markets(ctx, root, {});
await new Promise((r) => setTimeout(r, 1200));

const paneCanvas = (index) => {
  const paneRoot = root.querySelector(`[data-pane="${index}"]`);
  return paneRoot ? [...paneRoot.querySelectorAll('canvas')] : [];
};
const textsOn = (index) => {
  const canvases = new Set(paneCanvas(index));
  return drawn.filter((entry) => canvases.has(entry.canvas)).map((entry) => entry.text);
};
const paneLabel = (index) => { const pane = root.querySelector(`[data-pane="${index}"]`); return `${pane?.dataset.source || ''} ${pane?.dataset.replay === 'true' ? 'REPLAY' : ''}`; };
const showsReplay = (index) => textsOn(index).some((text) => /40\d\d\.\d/.test(text));
const showsLive = (index) => textsOn(index).some((text) => /10[0-9]\.\d/.test(text));

assert.equal(paneCanvas(1).length, 1, 'the split layout mounted the extra pane');
assert.equal(showsReplay(1), false, 'before the replay the pane is live');

/* --------------------------------------------------- 1. the replay fills panes */
const replayButton = [...root.querySelectorAll('button')].find((node) => node.getAttribute('aria-label') === 'Replay backtest');
assert(replayButton, 'the rail offers the replay');
replayButton.click();
assert(capturedHost, 'the replay dialog received its host');
assert.equal(capturedHost.overlay.parentElement.className, 'chart-body', 'one shared footer belongs to the whole workspace');
assert.equal(capturedHost.overlay.closest('.chart'), null, 'replay controls never belong to a single pane');

capturedHost.candlesAt = async (minutes) => {
  askedMinutes.push(minutes);
  return revealed(minutes);
};
capturedHost.paint({
  symbol: 'DUKASCOPY:XAUUSD',
  interval: '1',
  candles: revealed(1),
  replay: true,
  timeframeLabel: '1M REPLAY',
});
await new Promise((r) => setTimeout(r, 60));

assert(askedMinutes.includes(5), 'the pane asked the replay for its own interval');
assert.equal(showsReplay(1), true, 'the extra pane shows the replay’s moment, not today');
assert.match(paneLabel(1), /DUKASCOPY:XAUUSD.*REPLAY/, 'the pane names the actual source, without a duplicate label');
assert(textsOn(1).includes('XAUUSD'), 'the canvas legend shows the bare instrument code');
assert(!textsOn(1).some((text) => text.includes('DUKASCOPY:')),
  'the provider-qualified replay symbol stays an identity, not visible legend text');
await new Promise(r => setTimeout(r, 1200));
assert(runs.some(b => b.replay && b.symbol === 'DUKASCOPY:XAUUSD' && b.interval === '1' && b.candles.every(c => c.c > 4000)), 'primary study uses revealed history');
assert(runs.some(b => b.replay && b.paneIndex === 1 && b.interval === '5' && b.candles.every(c => c.c > 4000)), 'extra study uses its own aggregated revealed tape');
assert(runs.some(b => b.paneIndex === 2 && !b.replay && !b.candles), 'different-instrument pane remains on its live feed');
assert(!scopes.some(path => decodeURIComponent(path).includes('DUKASCOPY:')), 'attachment storage remains on the original chart scope');
assert.equal(showsReplay(2), false, 'a pane on another instrument stays live');

/* ---------------- 2. changing an extra pane's interval survives a stale tick */
root.querySelector('[data-pane="1"]').dispatchEvent(new window.MouseEvent('pointerdown', { bubbles: true }));
assert.equal(root.querySelector('.chart-grid').dataset.focused, '1', 'the extra pane receives focus');
drawn.length = 0;
root.querySelector('.chart-interval-select').click();
const fifteenMinuteItem = [...document.querySelectorAll('.chart-interval-item')]
  .find((item) => item.dataset.interval === '15');
assert(fifteenMinuteItem, 'the timeframe menu offers 15M');
fifteenMinuteItem.querySelector('.chart-interval-item__pick').click();
await new Promise((r) => setTimeout(r, 100));
assert(paneOpenCalls.some((request) => request.index === 1 && request.interval === '15'),
  'a replay timeframe change also opens the pane feed at the selected interval');
assert(askedMinutes.includes(15), 'the extra pane asks the replay for its selected interval');
assert.equal(root.querySelector('.chart-interval-select__label').textContent, '15M', 'the rail reflects the focused pane');
assert.equal(showsReplay(1), true, 'the pane still shows replay candles at its selected interval');
assert.equal(showsLive(1), false, 'the new live feed candles are not painted over replay');

// A delayed update from the old 5M socket used to overwrite the local 15M
// snapshot here, which is why the selection appeared to stick for about a second.
await new Promise((r) => setTimeout(r, 1100));
drawn.length = 0;
handlers.get('panes.update')({ index: 1, symbol: 'OANDA:XAUUSD', interval: '5', candles: live(103) });
await new Promise((r) => setTimeout(r, 60));
assert.equal(root.querySelector('.chart-interval-select__label').textContent, '15M',
  'a stale live update cannot revert the focused timeframe');
assert.equal(askedMinutes.at(-1), 15, 'the delayed update re-aggregates replay candles at the chosen interval');
assert.equal(showsReplay(1), true, 'a delayed live pane update keeps painting the revealed tape');
assert.equal(showsLive(1), false, 'the delayed live candles are not painted over replay');

/* --------------------------------------------- 3. exit gives the panes back */
capturedHost.exit();
await new Promise((r) => setTimeout(r, 120));
drawn.length = 0;
handlers.get('panes.update')({ index: 1, symbol: 'OANDA:XAUUSD', interval: '15', candles: live(104) });
await new Promise((r) => setTimeout(r, 60));
assert.equal(showsReplay(1), false, 'after the replay the pane is live again');
assert.equal(showsLive(1), true, 'and it paints the feed it belongs to');
assert.equal(root.querySelector('.chart-interval-select__label').textContent, '15M', 'the selected live pane interval survives replay exit');
assert.doesNotMatch(paneLabel(1), /REPLAY/, 'the marker is gone with the replay');

dispose();
console.log('OK — a replay in split view reveals the same moment on every pane, at each pane’s own timeframe');
dom.window.close();
