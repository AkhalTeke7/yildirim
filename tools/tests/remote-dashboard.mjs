/** Run: npm install --no-save --package-lock=false jsdom
 *       node --experimental-default-type=module tools/tests/remote-dashboard.mjs
 * Fixtures below are test-only: the production dashboard always uses the phone API.
 */
import assert from 'node:assert/strict';
import { JSDOM } from 'jsdom';
const dom = new JSDOM('<!doctype html><body></body>', { url: 'http://phone.test' });
for (const key of ['window', 'document', 'navigator', 'localStorage', 'location']) {
  Object.defineProperty(globalThis, key, { value: dom.window[key], configurable: true });
}
globalThis.ResizeObserver = class { observe() {} disconnect() {} };
window.requestAnimationFrame = (fn) => window.setTimeout(fn, 1);
window.cancelAnimationFrame = window.clearTimeout;
const rects = [];
const canvasText = [];
const contexts = new WeakMap();
const makeCanvasContext = (canvas) => {
  const drawing = {
    measureText: () => ({ width: 30 }),
    fillRect: (...args) => rects.push({ canvas, fill: drawing.fillStyle, alpha: drawing.globalAlpha, args }),
    fillText: (text) => canvasText.push(text),
    setLineDash: () => {},
  };
  return new Proxy(drawing, { get: (obj, key) => obj[key] ?? (() => {}), set: (obj, key, value) => { obj[key] = value; return true; } });
};
dom.window.HTMLCanvasElement.prototype.getContext = function () {
  if (!contexts.has(this)) contexts.set(this, makeCanvasContext(this));
  return contexts.get(this);
};
dom.window.HTMLCanvasElement.prototype.setPointerCapture = () => {};
const { api } = await import('../../app/src/main/assets/remote/js/api.js');
const journal = (await import('../../app/src/main/assets/remote/js/views/journal.js')).default;
const news = (await import('../../app/src/main/assets/remote/js/views/news.js')).default;
const ai = (await import('../../app/src/main/assets/remote/js/views/ai.js')).default;
const settingsView = (await import('../../app/src/main/assets/remote/js/views/settings.js')).default;
const markets = (await import('../../app/src/main/assets/remote/js/views/markets.js')).default;
const alertsView = (await import('../../app/src/main/assets/remote/js/views/alerts.js')).default;
const sessionsView = (await import('../../app/src/main/assets/remote/js/views/sessions.js')).default;
const checklistView = (await import('../../app/src/main/assets/remote/js/views/checklist.js')).default;
const listeners = new Map();
const ctx = { bus: { on: (name, handler) => { if (!listeners.has(name)) listeners.set(name, new Set()); listeners.get(name).add(handler); return () => listeners.get(name).delete(handler); } }, features: [] };
const emit = (name, payload) => listeners.get(name)?.forEach((handler) => handler(payload));
const root = document.createElement('main'); document.body.append(root);
const trade = { id: 1, pair: 'Gold / USD', direction: 'Long', outcome: 'WIN', result: 'WIN', pnlValue: 25, strategies: ['Breakout'], note: 'test note', createdAt: 123, images: [{ url: '/api/journal/images/chart.jpg', caption: 'Entry chart' }] };
api.get = async (path) => {
  if (path.includes('/api/journal/folders')) return { folders: [
    { id: 'live', name: 'Live', builtin: true },
    { id: 'backtest', name: 'Backtest', builtin: true },
  ] };
  if (path.endsWith('/trades')) return { trades: [trade] };
  if (path.endsWith('/strategies')) return { strategies: [{ name: 'Breakout' }] };
  if (path.includes('/stats')) return { trades: 1, wins: 1, losses: 0, breakeven: 0, net: 25, winRate: 100 };
  return { pairs: [] };
};
let dispose = await journal(ctx, root, {});
assert(!root.textContent.includes('Loading the journal'));
assert.equal(root.querySelectorAll('.journal-trade').length, 1);
const scopeStrip = root.querySelector('.journal-scope__track');
assert(scopeStrip, 'the journal offers its folders as chips');
assert([...scopeStrip.querySelectorAll('.chip')].some((chip) => chip.textContent === 'Live'), 'Live is on the scope strip');
assert([...scopeStrip.querySelectorAll('.chip')].some((chip) => chip.textContent === 'Backtest'), 'Backtest is on the scope strip');
// The numbers moved to their own page: the journal keeps a link, not a mode.
assert(!root.querySelector('.journal-analysis'));
assert(!root.querySelector('.analysis-workspace'));
const openAnalysis = [...root.querySelectorAll('button')].find((b) => b.textContent.trim() === 'Open analysis');
assert(openAnalysis, 'the journal points at the analysis page');
window.location.hash = '#/journal';
openAnalysis.click();
assert.equal(window.location.hash, '#/analysis');
const search = root.querySelector('input[placeholder^="Search a pair"]');
assert(search, 'the journal carries a search box');
search.value = 'no-match'; search.dispatchEvent(new window.Event('input'));
assert.equal(root.querySelectorAll('.journal-trade').length, 0);
assert(root.textContent.includes('No trade matches'));
search.value = ''; search.dispatchEvent(new window.Event('input'));
assert.equal(root.querySelectorAll('.journal-trade').length, 1);
assert(!root.textContent.includes('No trade matches'));

// The query is a grammar, not one substring of everything: a field narrows it, and a
// leading minus takes a match away. `Breakout` here is a strategy, not a tag — which is
// exactly the distinction the old single substring could not make.
const typed = (value) => { search.value = value; search.dispatchEvent(new window.Event('input')); };
typed('strategy:breakout');
assert.equal(root.querySelectorAll('.journal-trade').length, 1, 'a strategy field finds it');
typed('tag:breakout');
assert.equal(root.querySelectorAll('.journal-trade').length, 0, 'but it is not tagged breakout');
typed('pair:gold');
assert.equal(root.querySelectorAll('.journal-trade').length, 1, 'a pair field finds it');
typed('breakout -win');
assert.equal(root.querySelectorAll('.journal-trade').length, 0, 'a minus takes the winner away');
typed('"test note"');
assert.equal(root.querySelectorAll('.journal-trade').length, 1, 'a phrase in quotes stays whole');
typed('');
assert.equal(root.querySelectorAll('.journal-trade').length, 1);

// The filters are selects, and the count says what they left.
const selects = [...root.querySelectorAll('.journal-filters__grid select')];
assert.equal(selects.length, 5, 'pair, outcome, direction, strategy and sort');
const [pairSelect, outcomeSelect, directionSelect, strategySelect, sortSelect] = selects;
const pick = (select, value) => { select.value = value; select.dispatchEvent(new window.Event('change')); };
pick(pairSelect, 'Gold / USD');
assert.equal(root.querySelectorAll('.journal-trade').length, 1, 'the pair filter keeps it');
pick(outcomeSelect, 'LOSS');
assert.equal(root.querySelectorAll('.journal-trade').length, 0, 'a losing-only filter drops a winner');
assert(root.textContent.includes('0 of 1'), 'and the count says so');
pick(outcomeSelect, '');
pick(directionSelect, 'Short');
assert.equal(root.querySelectorAll('.journal-trade').length, 0, 'the direction filter works too');
pick(directionSelect, '');
pick(strategySelect, 'Breakout');
assert.equal(root.querySelectorAll('.journal-trade').length, 1, 'as does the strategy filter');
pick(strategySelect, '');
pick(sortSelect, 'best');
assert.equal(root.querySelectorAll('.journal-trade').length, 1);
assert(root.textContent.includes('1 of 1'));
pick(pairSelect, '');
const clear = [...root.querySelectorAll('button')].find((b) => b.textContent.trim() === 'Clear filters');
assert(clear, 'the bar can be cleared in one go');
clear.click();
assert.equal(root.querySelectorAll('.journal-trade').length, 1);
assert.equal(search.value, '', 'clearing empties the box too');
// Dossier image opens the stored, authenticated image, not a thumbnail rendition.
const dossierButton = [...root.querySelectorAll('button')].find((b) => b.textContent.trim() === 'View dossier');
dossierButton.focus(); dossierButton.click();
const dossier = document.querySelector('.modal-backdrop');
const dossierHeader = dossier.querySelector('.modal__head');
assert(dossierHeader.querySelector(':scope > button[aria-label="Close"]'));
assert(!dossierHeader.querySelector('.section-label button'));
const imageButton = dossier.querySelector('.trade-images button');
imageButton.focus(); imageButton.click();
assert.equal(document.querySelectorAll('.modal-backdrop').length, 2);
const viewer = document.querySelector('.modal--image');
assert.equal(viewer.querySelector('.journal-image-viewer img').getAttribute('src'), api.url('/api/journal/images/chart.jpg'));
const sizeToggle = [...viewer.querySelectorAll('button')].find((b) => b.textContent === 'Actual size');
sizeToggle.click();
assert.equal(sizeToggle.getAttribute('aria-pressed'), 'true');
assert(viewer.querySelector('.journal-image-viewer--actual'));
sizeToggle.click();
assert(!viewer.querySelector('.journal-image-viewer--actual'));
document.dispatchEvent(new window.KeyboardEvent('keydown', { key: 'Escape', cancelable: true }));
assert.equal(document.querySelectorAll('.modal-backdrop').length, 1, 'Escape closes viewer, not the dossier beneath');
assert.equal(document.activeElement, imageButton);
imageButton.click();
const failedViewer = document.querySelector('.modal--image');
failedViewer.querySelector('img').dispatchEvent(new window.Event('error'));
assert(failedViewer.textContent.includes('Could not load the image'));
failedViewer.querySelector('[aria-label="Close"]').click();
dossierHeader.querySelector('[aria-label="Close"]').click();
assert.equal(document.querySelectorAll('.modal-backdrop').length, 0);
assert.equal(document.activeElement, dossierButton);
root.querySelector('.journal-thumb').click();
assert(document.querySelector('.modal--image'), 'List thumbnails also open the image directly');
document.querySelector('.modal--image [aria-label="Close"]').click();

// One dossier is one line: number, pair and the trade's facts on the header row, then
// its charts side by side. The number is the dossier's place in the journal — never its
// database row, which kept counting after a delete and left the journal starting at #02.
assert.equal(root.querySelector('.journal-trade__number').textContent.trim(), '#01', 'the first dossier is #01');
assert(!root.textContent.includes('#1 '), 'the row id is not printed as the number');
assert.equal(root.querySelectorAll('.journal-trade .journal-chart').length, 1, 'one figure per chart');
assert.equal(root.querySelector('.journal-chart__label .mono').textContent.trim(), '01 · 1 MIN', 'a chart names its slot');
assert(root.querySelector('.journal-trade__line .journal-trade__pair'), 'the pair sits on the header row');
assert(root.querySelector('.journal-trade__line .journal-trade__pnl'), 'and so does the PnL');
dispose();

// Ids 2, 5 and 9: 1, 3, 4, 6, 7 and 8 were deleted. The journal still numbers 01..N.
const numbered = (id, journalDate, createdAt, pair) => ({
  id, journalDate, createdAt, pair, direction: 'Long', outcome: 'WIN', result: 'WIN',
  pnlValue: 10, strategies: ['Breakout'], note: '', images: [],
});
const journalFixture = async (path) => {
  if (path.endsWith('/trades')) {
    return { trades: [numbered(9, '2026-10-03', 999, 'GBP / USD'), numbered(5, '2026-10-02', 555, 'EUR / USD'), numbered(2, '2026-10-01', 222, 'Gold / USD')] };
  }
  if (path.includes('/api/journal/folders')) return { folders: [
    { id: 'live', name: 'Live', builtin: true },
    { id: 'backtest', name: 'Backtest', builtin: true },
  ] };
  if (path.endsWith('/strategies')) return { strategies: [{ name: 'Breakout' }] };
  if (path.includes('/stats')) return { trades: 3, wins: 3, losses: 0, breakeven: 0, net: 30, winRate: 100 };
  return { pairs: [] };
};
api.get = journalFixture;
dispose = await journal(ctx, root, {});
assert.deepEqual(
  [...root.querySelectorAll('.journal-trade__number')].map((node) => node.textContent.trim()),
  ['#01', '#02', '#03'],
  'a deleted dossier leaves no gap: the journal counts 01..N',
);
assert.deepEqual(
  [...root.querySelectorAll('.journal-trade__pair')].map((node) => node.textContent),
  ['GBP / USD', 'EUR / USD', 'Gold / USD'],
  'and the newest journal date is #01',
);
dispose();
// Scope round-trip: a backtest trade hides behind the Live default, an All chip
// shows it, and the stats call follows the scope.
let scopedStatsRequest = '';
api.get = async (path) => {
  if (path.includes('/api/journal/folders')) return { folders: [
    { id: 'live', name: 'Live', builtin: true },
    { id: 'backtest', name: 'Backtest', builtin: true },
  ] };
  if (path.endsWith('/trades')) return { trades: [
    { ...numbered(21, '2026-10-05', 21, 'Gold / USD'), journal: 'live' },
    { ...numbered(22, '2026-10-06', 22, 'GBP / USD'), journal: 'backtest' },
  ] };
  if (path.endsWith('/strategies')) return { strategies: [{ name: 'Breakout' }] };
  if (path.includes('/stats')) { scopedStatsRequest = path; return { trades: 1, wins: 1, losses: 0, breakeven: 0, net: 10, winRate: 100 }; }
  return { pairs: [] };
};
let disposeScope = await journal(ctx, root, {});
assert.equal(root.querySelectorAll('.journal-trade').length, 1, 'the Live scope hides the backtest dossier');
[...root.querySelectorAll('.journal-scope__track .chip')].find((chip) => chip.textContent === 'Backtest').click();
await new Promise((resolve) => setTimeout(resolve, 20));
assert.equal(root.querySelectorAll('.journal-trade').length, 1, 'the Backtest scope shows it');
assert(root.querySelector('.journal-trade__pair').textContent.includes('GBP'), 'the right dossier is listed');
assert(scopedStatsRequest.includes('journal=backtest'), 'the stats call follows the scope');
[...root.querySelectorAll('.journal-scope__track .chip')].find((chip) => chip.textContent === 'All').click();
await new Promise((resolve) => setTimeout(resolve, 20));
assert.equal(root.querySelectorAll('.journal-trade').length, 2, 'All shows every journal');
assert(scopedStatsRequest.includes('journal=all'), 'All passes journal=all');
disposeScope();
api.get = async (path) => {
  if (path.includes('/events')) throw new Error('Calendar fetch failed: Read timed out');
  return { countries: ['US'] };
};
dispose = await news(ctx, root, {});
await new Promise((resolve) => setTimeout(resolve, 10));
assert(!root.textContent.includes('Loading the calendar'));
assert(root.textContent.includes('The calendar did not answer'));
const allFilter = root.querySelector('.news-importance-filter select');
allFilter.value = 'ALL'; allFilter.dispatchEvent(new window.Event('change'));
assert(root.textContent.includes('The calendar did not answer'), 'filters must not hide a fetch failure');
assert(!root.textContent.includes('No events match'));
assert([...root.querySelectorAll('button')].some((b) => b.textContent.includes('Try again')), 'the failure state offers a retry');
dispose();
let completeNews;
api.get = (path) => path.includes('/events') ? new Promise((resolve) => { completeNews = resolve; }) : Promise.resolve({ countries: ['US'] });
dispose = await news(ctx, root, {});
const loadingImportance = root.querySelector('.news-importance-filter select');
loadingImportance.value = 'ALL'; loadingImportance.dispatchEvent(new window.Event('change'));
assert(root.textContent.includes('Loading the calendar'), 'filters must not hide loading');
completeNews({ from: 1, to: 2, count: 1, events: [{ title: 'Test event', time: 123, country: 'US', importance: 1 }] });
await new Promise((resolve) => setTimeout(resolve, 10));
assert(root.textContent.includes('Test event'));
assert(!root.textContent.includes('Loading the calendar'));
dispose();
api.get = async (path) => {
  if (path.endsWith('/pairs')) return { pairs: [{ pair: 'Gold / USD', symbol: 'XAUUSD' }, { pair: 'EUR / USD', symbol: 'EURUSD' }] };
  if (path.endsWith('/chart')) return { symbol: 'XAUUSD', interval: '5', intervals: [
    { value: '1S', label: '1S' }, { value: '5S', label: '5S' }, { value: '10S', label: '10S' },
    { value: '1', label: '1M' }, { value: '2', label: '2M' }, { value: '3', label: '3M' }, { value: '5', label: '5M' },
    { value: '10M', label: '10M' }, { value: '15', label: '15M' }, { value: '30', label: '30M' }, { value: '45M', label: '45M' },
    { value: '1H', label: '1H' }, { value: '2H', label: '2H' }, { value: '3H', label: '3H' }, { value: '4H', label: '4H' }, { value: '5H', label: '5H' },
    { value: '1D', label: '1D' },
  ], drawings: MARKET_DRAWINGS, candles: Array.from({ length: 200 }, (_, i) => ({ t: i * 60000, o: 10, c: 11, h: 12, l: 9, v: 10 })) };
  if (path.endsWith('/skins')) return { active: 'steel', skins: [{ id: 'steel', background: '#dce1e6ff' }], background: 'default', style: { background: '#dce1e6ff' }, backgrounds: [{ id: 'default', label: 'Skin default', color: '' }, { id: 'navy', label: 'Navy', color: '#10243a' }] };
  return { themes: [] };
};
const backgroundCalls = [];
api.put = async (path, body) => {
  if (path === '/api/markets/background') {
    backgroundCalls.push(body);
    return { background: body.id || 'custom', style: { background: body.color || '#10243a' } };
  }
  return {};
};
const runCalls = [];
const orderBlock = { leftTime: 600000, rightTime: 1200000, top: 12, bottom: 9, fill: '#26A69A', fillAlpha: 0.2, border: '#26A69A', borderAlpha: 1, borderWidth: 1, dashed: false, extendRight: true };
api.post = async (path, body) => {
  runCalls.push({ path, body });
  if (path === '/api/indicators/run') return { result: { overlay: true, boxes: [orderBlock], plots: [], hlines: [], lines: [], labels: [],
    bgcolors: [{ time: 600000, color: '#123456', alpha: 0.4 }],
    table: { position: 'top_right', columns: 1, rows: 1, border: '#eeeeee', cells: [{ column: 0, row: 0, text: 'OB Dashboard', color: '#ffffff' }] } } };
  if (path === '/api/markets/chart/open') return { symbol: body.symbol, interval: body.interval, status: 'Live · 200 bars', loading: false, failed: false, candles: Array.from({ length: 200 }, (_, i) => ({ t: i * 60000, o: 10, c: 11, h: 12, l: 9, v: 10 })) };
  if (path === '/api/markets/panes/layout') {
    const [count, rows, columns] = PANE_SHAPES[body.layout] || [1, 1, 1];
    return {
      layout: body.layout, label: PANE_LABELS[body.layout] || 'One chart', count, rows, columns,
      layouts: paneLayoutsPayload(body.layout),
      panes: Array.from({ length: count }, (_, index) => ({ index, symbol: 'XAUUSD', interval: '5', loading: false, candles: [] })),
    };
  }
  if (path === '/api/markets/panes/open') {
    return {
      index: body.index, symbol: body.symbol, interval: body.interval,
      chart: { index: body.index, symbol: body.symbol, interval: body.interval, loading: false, candles: [] },
    };
  }
  return {};
};
const getMarket = api.get;
const alertPosts = [];
const marketPost = api.post;
api.post = async (path, body) => {
  if (path === '/api/alerts') { alertPosts.push(body); return { saved: true, id: 'posted' }; }
  return marketPost(path, body);
};
// A box and a vertical level the chart can hit-test. The box covers bars 150-170
// at 9..11; the vertical level sits on bar 180.
const MARKET_DRAWINGS = [
  { id: 'menu-box', tool: 'rect', color: '#f0b90b', width: 1.6, t1: 150 * 60000, t2: 170 * 60000, p1: 11, p2: 9, fillColor: '#f0b90b', fillOpacity: 0.16 },
  { id: 'menu-vline', tool: 'v', color: '#f0b90b', width: 1.6, t1: 180 * 60000, t2: 180 * 60000, p1: 10, p2: 10 },
];
let panesAvailable = true;
const PANE_SHAPES = { single: [1, 1, 1], 'split-v': [2, 1, 2], 'split-h': [2, 2, 1], grid: [4, 2, 2], six: [6, 2, 3], nine: [9, 3, 3] };
const PANE_LABELS = { single: 'One chart', 'split-v': 'Two columns', 'split-h': 'Two rows', grid: 'Four panes', six: 'Six panes', nine: 'Nine panes' };
const paneLayoutsPayload = (active) => Object.keys(PANE_SHAPES).map((id) => ({
  id, label: PANE_LABELS[id], count: PANE_SHAPES[id][0], rows: PANE_SHAPES[id][1], columns: PANE_SHAPES[id][2], active: id === active,
}));
api.get = async (path) => {
  if (path === '/api/markets/panes') {
    if (!panesAvailable) throw new Error('404 · no preview route');
    return {
      layout: 'single', label: 'One chart', count: 1, rows: 1, columns: 1,
      layouts: paneLayoutsPayload('single'),
      panes: [{ index: 0, symbol: 'XAUUSD', interval: '5', loading: false, candles: [] }],
    };
  }
  if (path.startsWith('/api/indicators/chart')) {
    return { attached: [{ id: 'a1', scriptId: 'builtin-ict_order_block', title: 'ICT Order Block', visible: true, overlay: true, settings: {} }] };
  }
  return getMarket(path);
};
// jsdom has no layout: give chart roots a real box so hit-testing (and therefore
// the drawing menus) works on true pixel distances instead of a 1×1 sliver.
Object.defineProperty(dom.window.Element.prototype, 'clientWidth', {
  configurable: true,
  get() { return this.classList?.contains('chart') ? 900 : 0; },
});
Object.defineProperty(dom.window.Element.prototype, 'clientHeight', {
  configurable: true,
  get() { return this.classList?.contains('chart') ? 500 : 0; },
});
// A persisted favorite should render immediately, before the chart instance exists.
localStorage.setItem('yildirim.chart.pinnedTools', '["trend"]');
dispose = await markets(ctx, root, {});
assert(!root.textContent.includes('Watchlist'));
assert.equal(root.querySelector('select').options.length, 2);
assert(root.querySelectorAll('.chart-toolbar__tools > .button--icon').length >= 4, 'compact top-row chart actions remain available');
assert(!root.querySelector('.chart-toolbar__tools [title="Select multiple"]'), 'drawing selection is kept in the drawing rail');
assert(!root.querySelector('[title="Candle look"]'), 'duplicate candle look control is removed');
// Drawing tools live in a compact rail beside the chart, in normal and fullscreen modes.
assert.equal(root.querySelector('.chart-head__ticker').textContent, 'XAUUSD');
assert(root.querySelector('.chart-commandbar .chart-topbar'));
assert(root.querySelector('.chart-commandbar .chart-controls'));
assert.equal(root.querySelector('.history-open').textContent.trim(), 'Replay');
assert.equal(root.querySelector('.history-open').getAttribute('aria-label'), 'Replay backtest');
root.querySelector('.history-open').click();
await new Promise((resolve) => setTimeout(resolve, 10));
assert(document.querySelector('.modal--history'), 'Replay opens the historical backtest/replay panel');
document.querySelector('.modal--history [aria-label="Close"]').click();
const drawingRail = root.querySelector('.chart-body .chart-tool-sidebar .chart-drawing-rail');
assert(drawingRail, 'drawing rail is beside the plot');
assert.equal(drawingRail.getAttribute('aria-orientation'), 'vertical');
assert.equal(drawingRail.querySelectorAll('[data-tool]').length, 16, 'all drawing tools remain available');
assert(drawingRail.querySelector('[data-tool="long"]') && drawingRail.querySelector('[data-tool="short"]'), 'position tools are present');
assert(!root.querySelector('[title="Select multiple"]'), 'Select multiple button is removed from web');
assert(root.querySelector('.chart-tool-sidebar [aria-label="Choose drawing colour"]'));
// Box alerts moved onto the drawings themselves: no toolbar mode, no top-of-chart button.
assert(!root.querySelector('[title="Create box alert"]'), 'the box-alert toolbar button is gone');
assert(root.querySelector('.chart-object-menu'), 'the floating object menu is mounted inside the chart');
assert(root.querySelector('.chart-object-menu').hidden, 'and it starts closed');
const drawingMenu = root.querySelector('.chart-dmenu');
assert(drawingMenu, 'the phone-style drawing menu is mounted too');
assert.equal(drawingMenu.style.display, 'none', 'and it starts closed');

const marketCanvas = root.querySelector('.chart-grid > .chart canvas');
const tap = (x, y) => {
  for (const type of ['pointerdown', 'pointerup']) {
    marketCanvas.dispatchEvent(new window.MouseEvent(type, { button: 0, clientX: x, clientY: y, bubbles: true }));
  }
};
// jsdom has no layout, so the chart is a sliver wide; the drawing's own reported
// point is the only honest place to tap.
const boxFill = rects.findLast((entry) => entry.canvas === marketCanvas && entry.fill === '#f0b90b' && entry.args[2] > 0);
assert(boxFill, 'the fixture box is painted');
const tapX = boxFill.args[0] + boxFill.args[2] / 2;
const tapY = boxFill.args[1] + boxFill.args[3] / 2;
tap(tapX, tapY);
const objectMenu = root.querySelector('.chart-object-menu');
assert(objectMenu.hidden, 'a tap on a drawing does not open the small object menu');
assert.equal(drawingMenu.style.display, 'none', 'the first tap selects without covering the plot');
tap(tapX, tapY);
assert(objectMenu.hidden, 'the selected drawing uses the phone-style menu, not the small object menu');
assert.equal(drawingMenu.style.display, 'flex', 'a second deliberate tap opens the phone-style drawing menu');
assert(drawingMenu.textContent.includes('Alert from box'), 'the drawing menu offers the box alert');
assert(drawingMenu.textContent.includes('Delete'), 'and acts on the drawing it belongs to');
const dashRow = [...drawingMenu.querySelectorAll('.chart-dmenu__row--wheel')]
  .find((row) => row.querySelector('.chart-dmenu__label')?.textContent === 'Line style');
assert(dashRow, 'drawing style opens an explicit wheel menu rather than cycling through taps');
dashRow.querySelector('.chart-dmenu__item').click();
assert.equal(dashRow.querySelectorAll('.chart-dmenu__choice').length, 3, 'solid, dash, and dot are visible choices');
assert(dashRow.textContent.includes('SOLID') && dashRow.textContent.includes('DASH') && dashRow.textContent.includes('DOT'));
dashRow.querySelector('.chart-dmenu__choice[data-selected="false"]')?.dispatchEvent(new window.Event('pointerenter'));
dashRow.querySelectorAll('.chart-dmenu__choice')[2].click();
assert(!dashRow.classList.contains('open'), 'choosing a line style closes the small wheel');
assert(drawingMenu.textContent.includes('DOT'), 'the chosen dotted style is reflected immediately');
// An empty tap clears the selection, so the drawing menu closes.
tap(5, 250);
assert.equal(drawingMenu.style.display, 'none', 'an empty tap closes the drawing menu');

// A vertical level is a different kind of alert: its menu offers a time alert.
// The vertical line sits at a fixed x, mid-plot in y.
let opened = false;
for (let y = 60; y < 420 && !opened; y += 20) {
  tap(533, y);
  if (drawingMenu.style.display === 'flex' && drawingMenu.textContent.includes('New time alert')) { opened = true; break; }
  if (drawingMenu.style.display === 'flex') document.dispatchEvent(new window.MouseEvent('pointerdown', { bubbles: true }));
}
assert(opened, 'a vertical level opens the drawing menu too');
assert(drawingMenu.textContent.includes('New time alert'), 'a vertical level offers a time alert');
assert(objectMenu.hidden, 'and no second menu stacks on top of it');
assert(!drawingMenu.textContent.includes('New price alert'), 'never a price alert for a moment');

// The menu opens the time-alert form in place: a moment, a channel and a note —
// no price field, and the whole draft is posted as a time alert.
alertPosts.length = 0;
[...drawingMenu.querySelectorAll('button')].find((b) => b.textContent.includes('New time alert')).click();
let timeDialog = document.querySelector('.modal-backdrop');
assert(timeDialog, 'the time alert form opens');
assert(![...timeDialog.querySelectorAll('.field__label')].some((l) => /Target price/.test(l.textContent)),
  'a time alert has no target price');
const whenField = [...timeDialog.querySelectorAll('.field')].find((f) => f.textContent.startsWith('When')).querySelector('input');
assert.equal(whenField.type, 'datetime-local', 'the moment is chosen on a date-and-time control');
const futureMoment = new Date(Date.now() + 24 * 60 * 60 * 1000);
const futureLocal = new Date(futureMoment.getTime() - futureMoment.getTimezoneOffset() * 60_000).toISOString().slice(0, 16);
whenField.value = futureLocal;
whenField.dispatchEvent(new window.Event('input'));
[...timeDialog.querySelectorAll('button')].find((b) => b.textContent.includes('Arm time alert')).click();
await new Promise((resolve) => setTimeout(resolve, 10));
const posted = alertPosts.find((entry) => entry.kind === 'time');
assert(posted, 'the alert is posted to the phone');
assert.equal(posted.kind, 'time', 'and is a time alert, not a price alert');
assert.equal(posted.triggerTime, new Date(futureLocal).getTime(), 'carrying the chosen epoch');
assert(!('target' in posted), 'with no price attached');
document.dispatchEvent(new window.MouseEvent('pointerdown', { bubbles: true }));
const settingsButton = root.querySelector('[title="Chart settings"]');
settingsButton.click();
let settingsDialog = document.querySelector('.modal-backdrop');
assert(settingsDialog?.textContent.includes('Candles'), 'chart settings contain candle options');
assert(!settingsDialog.querySelector('.chart-drawing-rail'), 'drawing tools are not inside chart settings');
settingsDialog.querySelector('[aria-label="Close"]').click();
drawingRail.querySelector('[data-tool="v"]').click();
assert.equal(drawingRail.querySelector('[data-tool="v"]').getAttribute('aria-pressed'), 'true');
assert.equal(drawingRail.querySelector('[data-tool="none"]').getAttribute('aria-pressed'), 'false');
root.querySelector('[aria-label="Full screen chart"]').click();
assert(root.querySelector('.chart-card--full .chart-body .chart-drawing-rail'), 'fullscreen keeps the rail');
settingsButton.click();
settingsDialog = document.querySelector('.modal-backdrop');
assert(!settingsDialog.querySelector('.chart-drawing-rail'), 'fullscreen settings do not contain drawing tools');
settingsDialog.querySelector('[aria-label="Close"]').click();
root.querySelector('[aria-label="Leave full screen"]').click();
assert(!root.querySelector('.chart-card--full'), 'leaving fullscreen restores the page layout');

const instrument = root.querySelector('[aria-label="Chart instrument"]');
assert.equal(instrument.closest('.chart-instrument').querySelector('.chart-instrument__label').textContent, 'Instrument');
assert.equal(instrument.selectedOptions[0].textContent, 'Gold / USD');
assert(root.querySelector('.chart-head__market').contains(root.querySelector('.chart-head__feed')), 'status is grouped with the instrument');
assert.equal(root.querySelector('.chart-head__feed').textContent, 'Cached', 'loaded bars alone do not imply a live feed');
emit('chart.update', { symbol: 'XAUUSD', interval: '5', status: 'Live · 200 bars', loading: false, failed: false });
assert.equal(root.querySelector('.chart-head__feed').textContent, 'Live');
assert.equal(root.querySelector('.chart-head__dot').dataset.state, 'live');
emit('chart.update', { symbol: 'XAUUSD', interval: '5', status: 'Cached · refreshing…', loading: true, failed: false });
assert.equal(root.querySelector('.chart-head__feed').textContent, 'Updating');
assert.notEqual(root.querySelector('.chart-head__dot').dataset.state, 'live');
emit('chart.update', { symbol: 'XAUUSD', interval: '5', status: 'Disconnected', loading: false, failed: true });
assert.equal(root.querySelector('.chart-head__feed').textContent, 'Feed issue');
emit('chart.update', { symbol: 'XAUUSD', interval: '5', status: 'Live · 200 bars', loading: false, failed: false });
assert(!root.querySelector('.chart-head__pair'), 'the big pair heading is gone');
assert(!root.querySelector('.chart-head__quote'), 'the big quote is gone');
assert(!root.querySelector('.chart-strip__label'), 'the PRICE CHART strip is gone');
assert(!root.querySelector('.chart-drawer'), 'the Find/feed/drawings drawer is gone');
assert(root.querySelector('.chart-topbar [aria-label="Requested candle history"]'));

// Split view: the layout button opens a list and the user picks the shape.
const layoutButton = root.querySelector('[aria-label^="Chart layout"]');
assert(layoutButton, 'the chart header offers a layout menu');
assert.equal(layoutButton.getAttribute('aria-haspopup'), 'menu');
assert.equal(root.querySelectorAll('.chart-grid > .chart').length, 1, 'one chart until a layout is chosen');
const pickLayout = async (label) => {
  layoutButton.click();
  await new Promise((resolve) => setTimeout(resolve, 10));
  const item = [...document.querySelectorAll('.chart-layout-item')]
    .find((entry) => entry.querySelector('.chart-layout-item__label').textContent === label);
  assert(item, `the layout menu lists ${label}`);
  item.click();
  await new Promise((resolve) => setTimeout(resolve, 10));
};
layoutButton.click();
await new Promise((resolve) => setTimeout(resolve, 10));
assert.equal(document.querySelectorAll('.chart-layout-item').length, 6, 'every arrangement is listed at once');
assert.equal(document.querySelector('.chart-layout-item.is-active .chart-layout-item__label').textContent, 'One chart',
  'the active layout is marked');
document.querySelector('.chart-layout-item.is-active').click();
await new Promise((resolve) => setTimeout(resolve, 10));
await pickLayout('Two columns');
assert.equal(root.querySelector('.chart-grid').dataset.layout, 'split-v');
assert.equal(root.querySelectorAll('.chart-grid > .chart').length, 2, 'two columns means two charts');
assert(root.querySelector('.chart--pane'), 'the extra pane is its own canvas');
assert.equal(root.querySelector('.chart-grid').dataset.focused, '0', 'the shared chart starts focused');
const extraPane = root.querySelector('.chart--pane');
extraPane.dispatchEvent(new window.Event('pointerdown', { bubbles: true }));
assert.equal(root.querySelector('.chart-grid').dataset.focused, '1', 'the extra chart can be selected');
assert(extraPane.classList.contains('chart--pane-focused'));
const paneInstrument = root.querySelector('[aria-label="Chart instrument"]');
paneInstrument.value = 'EURUSD'; paneInstrument.dispatchEvent(new window.Event('change', { bubbles: true }));
await new Promise((resolve) => setTimeout(resolve, 10));
assert.deepEqual(runCalls.filter(c => c.path === '/api/markets/panes/open').at(-1).body, { index: 1, symbol: 'EURUSD', interval: '5', bars: 300 });
assert.equal(paneInstrument.value, 'EURUSD', 'the selector reflects the focused pane');
root.querySelector('.chart-interval-select').click();
[...document.querySelectorAll('.chart-interval-item')].find(item => item.querySelector('.chart-interval-item__label').textContent === '15M')
  .querySelector('.chart-interval-item__pick').click();
await new Promise((resolve) => setTimeout(resolve, 10));
assert.equal(runCalls.filter(c => c.path === '/api/markets/panes/open').at(-1).body.symbol, 'EURUSD', 'changing timeframe keeps the pane instrument');
assert.equal(runCalls.filter(c => c.path === '/api/markets/panes/open').at(-1).body.interval, '15');
root.querySelector('.chart-grid > .chart:not(.chart--pane)').dispatchEvent(new window.Event('pointerdown', { bubbles: true }));
assert.equal(root.querySelector('.chart-grid').dataset.focused, '0', 'the shared chart can be selected again');
assert.equal(paneInstrument.value, 'XAUUSD', 'the selector returns to the primary chart');
assert.equal(root.querySelector('.chart-interval-select__label').textContent, '5M');
const paneBackgrounds = () => [...root.querySelectorAll('.chart-grid > .chart canvas')].map((canvas) =>
  rects.findLast((entry) => entry.canvas === canvas && entry.args[0] === 0 && entry.args[1] === 0)?.fill);
const assertPaneBackgrounds = (expected) => {
  const canvases = root.querySelectorAll('.chart-grid > .chart canvas');
  assert.deepEqual(paneBackgrounds(), Array(canvases.length).fill(expected),
    `all ${canvases.length} panes paint the shared ${expected} background`);
};
await new Promise((resolve) => setTimeout(resolve, 10));
assertPaneBackgrounds('#dce1e6ff');
emit('panes.update', { index: 1, symbol: 'EURUSD', interval: '15' });
await new Promise((resolve) => setTimeout(resolve, 10));
assert(canvasText.includes('EURUSD') && canvasText.some((text) => text.startsWith('15 \u00b7')),
  'each pane paints its own instrument and timeframe in its legend');
// Every chart uses the primary pane's skin. Theme changes update mounted panes,
// and panes created afterwards inherit the currently selected background.
root.querySelector('[aria-label="Chart settings"]').click();
const backgroundGroup = document.querySelector('[aria-label="Chart background"]');
assert(backgroundGroup, 'appearance includes shared background presets');
[...backgroundGroup.querySelectorAll('button')].find((b) => b.textContent.includes('Navy')).click();
await new Promise((resolve) => setTimeout(resolve, 10));
assert.deepEqual(backgroundCalls.at(-1), { id: 'navy' });
assert.equal(document.querySelector('[aria-label="Chart background"] button[aria-pressed="true"]').textContent.trim(), 'Navy');
assertPaneBackgrounds('#10243a');
document.querySelector('[aria-label="Choose custom chart background colour"]').click();
const colorHex = document.querySelector('.color-picker-hex input');
colorHex.value = '#254b70'; colorHex.dispatchEvent(new window.Event('input'));
document.querySelector('.color-picker-apply').click();
await new Promise((resolve) => setTimeout(resolve, 10));
assert.deepEqual(backgroundCalls.at(-1), { color: '#254B70' });
assert(document.querySelector('[aria-label="Choose custom chart background colour"]').closest('.chip').classList.contains('chip--active'));
assertPaneBackgrounds('#254B70');
document.querySelector('.modal-backdrop button[aria-label="Close"]').click();

await pickLayout('Four panes');
assert.equal(root.querySelectorAll('.chart-grid > .chart').length, 4, 'the 2x2 wall holds four charts');
await pickLayout('Nine panes');
assert.equal(root.querySelectorAll('.chart-grid > .chart').length, 9, 'and the 3x3 wall holds nine');
await new Promise((resolve) => setTimeout(resolve, 10));
assertPaneBackgrounds('#254B70');
await pickLayout('One chart');
assert.equal(root.querySelectorAll('.chart-grid > .chart').length, 1, 'picking one chart returns to the shared chart');
assert.equal(root.querySelector('.chart--pane'), null, 'the extra panes are removed with their layout');

// Pinned tools become real SVG icons in a single horizontal floating toolbar.
// The star and each toolbar unpin control remain synchronized in both directions.
const trendWrap = drawingRail.querySelector('[data-tool="trend"]').closest('.chart-drawing-tool-wrap');
const trendPin = trendWrap.querySelector('.chart-drawing-pin');
assert.equal(trendPin.getAttribute('aria-pressed'), 'true', 'a saved favorite restores its star');
assert(root.querySelector('.chart-pinned-tool__icon svg'), 'saved favorites render before chart initialization');
trendPin.click();
await new Promise((resolve) => setTimeout(resolve, 10));
assert.equal(trendPin.getAttribute('aria-pressed'), 'false', 'the star unpins its restored favorite');
assert.equal(root.querySelectorAll('.chart-pinned-tool').length, 0);
trendPin.click();
await new Promise((resolve) => setTimeout(resolve, 10));
assert.equal(trendPin.getAttribute('aria-pressed'), 'true', 'the star records the new pin');
const chips = [...root.querySelectorAll('.chart-pinned-tool')];
assert.equal(chips.length, 1, 'the pinned tool floats on the chart');
assert(chips[0].querySelector('.chart-pinned-tool__icon svg'), 'the floating chip draws the real tool icon');
// The strip is a compact icon-only palette: no text beside the tool icon, but
// the button still carries the tool name for assistive technology.
assert(!chips[0].querySelector('.chart-pinned-tool__label'), 'the floating chip is icon-only');
assert.equal(chips[0].querySelector('.chart-pinned-tool__action').getAttribute('aria-label'), 'Trend line', 'the icon keeps its accessible name');
const pinnedToolbar = root.querySelector('.chart-pinned-tools');
assert.equal(pinnedToolbar.getAttribute('aria-orientation'), 'horizontal');
assert(root.querySelector('.chart').contains(chips[0]), 'the palette lives inside the chart, not the page');
chips[0].querySelector('.chart-pinned-tool__action').click();
assert.equal(drawingRail.querySelector('[data-tool="trend"]').getAttribute('aria-pressed'), 'true', 'the floating icon selects the drawing tool');
root.querySelector('.chart-pinned-tool__remove').click();
await new Promise((resolve) => setTimeout(resolve, 10));
assert.equal(root.querySelectorAll('.chart-pinned-tool').length, 0, 'the chip unpins itself');
assert.equal(trendPin.getAttribute('aria-pressed'), 'false', 'and the star follows it');
trendPin.click();
await new Promise((resolve) => setTimeout(resolve, 10));
trendPin.click();
await new Promise((resolve) => setTimeout(resolve, 10));
assert.equal(root.querySelectorAll('.chart-pinned-tool').length, 0, 'a second press of the star unpins as well');
assert.deepEqual([...root.querySelector('[aria-label="Requested candle history"]').options].map((o) => o.value), ['300', '1000', '2000', '5000']);
assert.equal(root.querySelector('select').options.length, 2);
assert(!root.textContent.includes('null'));
const canvas = root.querySelector('canvas');
canvas.dispatchEvent(new window.WheelEvent('wheel', { deltaY: -100, cancelable: true }));
await new Promise((resolve) => setTimeout(resolve, 10));
assert.equal(canvas.getContext('2d').fillStyle !== undefined, true);
// Attached studies are run on the phone and painted here: an order block has to
// reach the canvas, otherwise the web chart silently drops what the app draws.
await new Promise((resolve) => setTimeout(resolve, 1200));
const run = runCalls.find((entry) => entry.path === '/api/indicators/run');
assert(run, 'the attached order-block study is run');
assert.equal(run.body.symbol, 'XAUUSD');
assert.equal(run.body.interval, '5');
assert.equal(run.body.attachmentId, 'a1');
const box = rects.find((entry) => entry.fill === '#26A69A' && Math.abs((entry.alpha ?? 1) - 0.2) < 0.001);
assert(box, 'the order block is filled with its own colour and alpha');
assert(rects.some((entry) => entry.fill === '#123456' && entry.alpha === 0.4), 'indicator backgrounds reach the canvas');
assert(canvasText.includes('OB Dashboard'), 'the returned indicator table reaches the canvas');
// Quick timeframe chips use the shared phone list; the adjacent select still
// opens the full list when the user wants its star-management controls.
const intervalSelect = root.querySelector('.chart-intervals .chart-interval-select');
assert(intervalSelect, 'the timeframe rail is a single select button');
const activeTimeframe = () => intervalSelect.querySelector('.chart-interval-select__label').textContent.trim();
assert.equal(activeTimeframe(), '5M', 'the button names the active timeframe');
const openTimeframes = () => {
  intervalSelect.click();
  const dialog = [...document.querySelectorAll('.modal-backdrop')].at(-1);
  assert(dialog, 'the timeframe list opens');
  const items = [...dialog.querySelectorAll('.chart-interval-item')];
  return { dialog, items, label: (item) => item.querySelector('.chart-interval-item__label').textContent.trim() };
};
const timeframeList = openTimeframes();
assert.deepEqual(timeframeList.items.map(timeframeList.label), [
  '1S', '5S', '10S', '1M', '2M', '3M', '5M', '10M', '15M', '30M', '45M',
  '1H', '2H', '3H', '4H', '5H', '1D',
], 'every timeframe the phone offers is listed in its natural family order');
assert.equal(root.querySelectorAll('.chart-interval-quick__item').length, 0,
  'without favorites, the quick rail is empty and the full list remains available');
timeframeList.dialog.querySelector('button[aria-label="Close"]').click();
assert.equal(document.querySelectorAll('.modal-backdrop').length, 0, 'closing the list leaves the chart alone');
for (const [label, interval] of [['1M', '1'], ['3M', '3'], ['30M', '30']]) {
  const { items, label: text } = openTimeframes();
  const item = items.find((candidate) => text(candidate) === label);
  assert(item, `${label} is offered`);
  item.querySelector('.chart-interval-item__pick').click();
  await new Promise((resolve) => setTimeout(resolve, 20));
  assert.equal(document.querySelectorAll('.modal-backdrop').length, 0, `choosing ${label} closes the list`);
  assert.equal(runCalls.findLast((entry) => entry.path === '/api/markets/chart/open').body.interval, interval, `${label} requests the correct candle series`);
  assert.equal(activeTimeframe(), label, `${label} becomes the active timeframe`);
}
const retainedLabel = intervalSelect.querySelector('.chart-interval-select__label');
emit('chart.update', { symbol: 'XAUUSD', interval: '30', status: 'Live · 200 bars', loading: false, failed: false });
assert.equal(intervalSelect.querySelector('.chart-interval-select__label'), retainedLabel, 'live ticks do not rebuild the timeframe control');
// Starring a timeframe remembers it and floats it to the top of the next list.
const starList = openTimeframes();
starList.items.find((item) => starList.label(item) === '15M').querySelector('.chart-interval-item__star').click();
await new Promise((resolve) => setTimeout(resolve, 20));
assert.equal(starList.dialog.querySelector('.chart-interval-family__items .chart-interval-item__label').textContent.trim(), '15M',
  'starring a minute timeframe promotes its family and item above the seconds group immediately');
assert.equal(localStorage.getItem('yildirim.chart.starredIntervals'), '["15"]', 'the starred timeframe is remembered');
const starredList = openTimeframes();
assert.equal(starredList.label(starredList.items[0]), '15M', 'starred timeframes float to the top of the list');
assert.equal(starredList.items[0].querySelector('.chart-interval-item__star').getAttribute('aria-pressed'), 'true', 'the star stays pressed');
assert.deepEqual([...root.querySelectorAll('.chart-interval-quick__item')].map(item => item.textContent.trim()), ['15M'],
  'only starred timeframes appear in the quick rail, even when another interval is active');
starredList.dialog.querySelector('button[aria-label="Close"]').click();
root.querySelector('[title="Show 15M"]').click();
await new Promise((resolve) => setTimeout(resolve, 20));
assert.equal(activeTimeframe(), '15M', 'a favorite remains directly selectable');
const unstarList = openTimeframes();
unstarList.items.find(item => unstarList.label(item) === '15M').querySelector('.chart-interval-item__star').click();
await new Promise((resolve) => setTimeout(resolve, 20));
assert.equal(unstarList.dialog.querySelector('.chart-interval-family__items .chart-interval-item__label').textContent.trim(), '1S',
  'removing the only favorite restores the seconds family to the top');
assert.equal(root.querySelectorAll('.chart-interval-quick__item').length, 0, 'removing the star removes even the active interval from the rail');
assert.equal(activeTimeframe(), '15M', 'the dropdown still shows the current interval');
document.querySelector('.modal-backdrop button[aria-label="Close"]').click();



// A timeframe switch must fetch the same attachment and execute it against the
// new chart feed, even while frequent live updates continue to arrive.
for (let i = 0; i < 7; i += 1) {
  emit('chart.update', { symbol: 'XAUUSD', interval: '15', candles: Array.from({ length: 40 }, (_, j) => ({ t: j * 900000, o: 10, c: 11, h: 12, l: 9, v: 10 })) });
  await new Promise((resolve) => setTimeout(resolve, 180));
}
await new Promise((resolve) => setTimeout(resolve, 500));
assert(runCalls.some((entry) => entry.path === '/api/indicators/run' && entry.body.attachmentId === 'a1' && entry.body.interval === '15'), 'indicator reruns on the new timeframe despite live ticks');
instrument.value = 'EURUSD'; instrument.dispatchEvent(new window.Event('change'));
await new Promise((resolve) => setTimeout(resolve, 20));
const open = runCalls.findLast((entry) => entry.path === '/api/markets/chart/open');
assert.equal(open.body.symbol, 'EURUSD', 'visible selector changes the shared chart instrument');
assert.equal(instrument.selectedOptions[0].textContent, 'EUR / USD');
assert.equal(root.querySelector('.chart-head__ticker').textContent, 'EURUSD');
emit('chart.update', { symbol: 'XAUUSD', interval: '15', status: 'Live', loading: false, failed: false });
assert.equal(root.querySelector('.chart-head__ticker').textContent, 'XAUUSD', 'phone chart updates also refresh the symbol');
assert.equal(instrument.value, 'XAUUSD');
api.post = async () => { throw new Error('network unavailable'); };
instrument.value = 'EURUSD'; instrument.dispatchEvent(new window.Event('change'));
await new Promise((resolve) => setTimeout(resolve, 20));
assert.equal(instrument.value, 'XAUUSD', 'failed selection returns to the actual instrument');
dispose();

// A phone build that predates the split view has no panes route. That must cost the
// layout button and nothing else: a missing endpoint cannot take the chart down.
panesAvailable = false;
api.post = async (path, body) => (path === '/api/markets/chart/open'
  ? { symbol: body.symbol, interval: body.interval, status: 'Live · 200 bars', loading: false, failed: false, candles: [] }
  : {});
dispose = await markets(ctx, root, {});
await new Promise((resolve) => setTimeout(resolve, 20));
assert.equal(root.querySelectorAll('.chart-grid > .chart').length, 1, 'the shared chart still mounts');
assert.equal(root.querySelector('.chart-head__ticker').textContent, 'XAUUSD', 'and still carries its instrument');
const olderLayoutButton = root.querySelector('[aria-label^="Chart layout"]');
assert(olderLayoutButton.disabled, 'the layout button explains itself instead of failing');
assert(olderLayoutButton.title.includes('newer phone build'));
dispose();
// Alerts is about what is armed now: the crossing archive is gone from the page
// and it must not even be requested.
const alertFetches = [];
api.get = async (path) => {
  alertFetches.push(path);
  if (path === '/api/alerts') return { alerts: [{ id: 'a1', pair: 'Gold / USD', symbol: 'XAUUSD', targetInput: '3900', target: 3900, enabled: true, channel: 'Phone' }], channels: ['Phone'], pairs: ['Gold / USD'] };
  if (path === '/api/alerts/engine') return { total: 1, enabled: 1, feed: 'live', quotes: 12 };
  if (path === '/api/markets/quotes') return { quotes: [] };
  return {};
};
dispose = await alertsView(ctx, root, {});
assert(root.textContent.includes('Gold / USD'));
assert(!alertFetches.some((path) => path.includes('/triggered')), 'no crossing archive request');
assert(!root.textContent.toLowerCase().includes('crossing'), 'no past/triggered alerts section');
assert(root.textContent.includes('waiting for target'), 'normal alerts wait for price');
root.querySelector('button[title="Edit alert"]').click();
const alertEditor = document.querySelector('.modal-backdrop');
const advanced = alertEditor.querySelector('.cond-advanced');
const condition = [...alertEditor.querySelectorAll('label')].find((l) => l.textContent.startsWith('Condition')).querySelector('select');
assert.equal(condition.value, 'none', 'ordinary alert is the default');
assert(advanced.hidden, 'confirmation controls stay out of an ordinary price alert');
pick(condition, 'mss1m');
assert(!advanced.hidden, 'choosing confirmation reveals its settings');
assert(advanced.querySelector('[aria-label="MSS sensitivity"]'), 'the MSS sensitivity preset is available');
assert(advanced.querySelector('[aria-label="Minimum FVG size"]'), 'the FVG threshold preset is available');
assert(alertEditor.textContent.includes('closed candles'));
alertEditor.querySelector('button[aria-label="Close"]').click();
emit('alerts.changed', { alerts: [{ id: 'a1', pair: 'Gold / USD', symbol: 'XAUUSD', target: 3900, enabled: true, phase: 'confirmation', channel: 'Phone', confirmationMode: 'mss1m' }] });
assert(root.textContent.includes('waiting for 1m MSS'), 'second stage is shown');
dispose();

// Market sessions: the windows and the overlap come from the phone, and every bar
// has to sit on the same 24-hour scale as the hour ruler.
const sessions = {
  zone: 'Tehran', utcOffset: 'UTC+3:30', clock: '19:19', date: 'Sunday, 1 November',
  note: 'Hours move by 1h when daylight saving changes in each city.',
  overlap: {
    label: 'PEAK OVERLAP', active: true, tone: 'up', start: 990, end: 1230, times: '16:30 – 20:30',
    note: 'London and New York are both open. The overlap ends in 1h 11m.', minutesLeft: 71,
    segments: [{ start: 990, end: 1230 }],
  },
  sessions: [
    { id: 'syd', city: 'Sydney', tone: 'muted', open: false, start: 30, end: 570, opensAt: '00:30', closesAt: '09:30', hint: 'Opens in 5h 11m', segments: [{ start: 30, end: 570 }] },
    { id: 'tyo', city: 'Tokyo', tone: 'red', open: false, start: 210, end: 750, opensAt: '03:30', closesAt: '12:30', hint: 'Opens in 8h 11m', segments: [{ start: 210, end: 750 }] },
    { id: 'ldn', city: 'London', tone: 'up', open: true, start: 690, end: 1230, opensAt: '11:30', closesAt: '20:30', hint: 'Closes in 1h 11m', segments: [{ start: 690, end: 1230 }] },
    { id: 'nyc', city: 'New York', tone: 'bone', open: true, start: 990, end: 1530, opensAt: '16:30', closesAt: '01:30', hint: 'Closes in 6h 11m', segments: [{ start: 0, end: 90 }, { start: 990, end: 1440 }] },
  ],
};
api.get = async (path) => (path === '/api/sessions' ? sessions : {});
dispose = await sessionsView(ctx, root, {});
assert.equal(root.querySelectorAll('.session-map__track').length, 4);
assert.equal(root.querySelectorAll('.session-map__name').length, 4, 'each track is named once, in its own column');
assert(root.querySelector('.session-map__lanes'), 'the tracks share one lane stack');
const bar = root.querySelector('.session-bar--up');
assert(bar.style.left.startsWith('47.916'), '11:30 lands at 690/1440 of the track');
// The overlap is a single window, so it is painted once across every lane instead of
// appearing as four disconnected boxes — that was the four-green-boxes confusion.
assert.equal(root.querySelectorAll('.session-overlap').length, 1, 'the overlap is one band, not one per track');
assert(root.querySelector('.session-overlap').style.left.startsWith('68.75'), '16:30 lands at 990/1440');
assert(root.querySelector('.session-overlap').style.width.startsWith('16.666'), '240 minutes wide');
assert(root.querySelectorAll('.session-now').length === 1, 'one now rule for the whole map');
assert(root.querySelector('.session-now').style.left.startsWith('80.486'), 'the now rule lands at 19:19');
assert(root.querySelector('.session-badge__dot--up'), 'the pill dot wears the tone of the floor it names');
assert(root.textContent.includes('PEAK OVERLAP'));
assert(root.textContent.includes('Closes in 1h 11m'), 'the countdown is the phone’s');
assert.equal(root.querySelectorAll('.session-card').length, 4);
assert.equal(root.querySelectorAll('.session-bar').length, 5, 'New York wraps past midnight into 2 bars');
dispose();

// The checklist writes the whole ticked set on every change, so two tabs cannot
// merge their way into a wrong score.
const groups = () => [
  { id: 'market', title: 'MARKET', done: 0, total: 3, items: [
    { id: 'trend', label: 'Higher-timeframe trend agrees', checked: false },
    { id: 'news', label: 'No high-impact news soon', checked: false },
    { id: 'session', label: 'Active session (London / NY)', checked: false }] },
  { id: 'setup', title: 'SETUP', done: 0, total: 3, items: [
    { id: 'bos', label: 'Break of structure confirmed', checked: false },
    { id: 'ob', label: 'Price retesting the order block', checked: false },
    { id: 'candle', label: 'Entry candle closed as expected', checked: false }] },
  { id: 'risk', title: 'RISK', done: 0, total: 3, items: [
    { id: 'stop', label: 'Stop loss placed', checked: false },
    { id: 'limit', label: 'Risk is within my per-trade limit', checked: false },
    { id: 'rr', label: 'Reward-to-risk at least 1:2', checked: false }] },
];
function sheet(checked = ['trend', 'news', 'bos', 'stop'], extra = {}) {
  const rows = groups().map((group) => ({
    ...group,
    items: group.items.map((item) => ({ ...item, checked: checked.includes(item.id) })),
    done: group.items.filter((item) => checked.includes(item.id)).length,
  }));
  const done = rows.reduce((sum, group) => sum + group.done, 0);
  return {
    done, total: 9, remaining: 9 - done, ready: done === 9,
    pair: 'Gold / USD', setup: 'BOS retest', timeframe: '15M',
    pairLabel: 'Gold / USD', setupLabel: 'BOS retest · 15M', groups: rows,
    pairs: ['Gold / USD', 'NASDAQ / USD'], setups: ['BOS retest', 'Breakout'],
    timeframes: ['5M', '15M', '1H', '4H', '1D'], limit: 40,
    // The phone filters and sends the bank; the browser only renders what it is given.
    suggestions: [
      { id: 's_dxy', label: 'Dollar index agrees with the direction', group: 'market' },
      { id: 's_volume', label: 'Volume agrees with the break', group: 'setup' },
    ],
    ...extra,
  };
}
const writes = [];
api.get = async (path) => (path === '/api/checklist' ? sheet() : {});
api.put = async (path, body) => {
  writes.push(body);
  if (body.reset) return sheet([]);
  if (body.checked) return sheet(body.checked);
  if (body.toggleItem) return sheet(['trend', 'news', 'bos', 'stop'].filter(id => id !== body.toggleItem));
  if (body.groups && body.items) return sheet(['news', 'bos', 'stop'], { groups: body.groups.map(g => ({...g, done: 0, total: body.items.filter(i => i.group === g.id).length, items: body.items.filter(i => i.group === g.id).map(i => ({...i, checked: false}))})) });
  return sheet(['trend', 'news', 'bos', 'stop'], body);
};
dispose = await checklistView(ctx, root, {});
assert.equal(root.querySelectorAll('.check-row').length, 9);
assert.equal(root.querySelectorAll('.check-row.is-checked').length, 4);
assert(root.textContent.includes('NOT READY'));
assert(root.textContent.includes('5 LEFT TO CHECK'));

// The external add section is gone: questions are added inside the Edit list
// dialog, the same structure the phone now uses.
assert(!root.querySelector('.check-add'), 'the outside add-question card is removed');
const editButton = [...root.querySelectorAll('button')].find((node) => node.textContent.trim() === 'Edit list');
assert(editButton, 'the score row carries the edit action');
editButton.click();
await new Promise((resolve) => setTimeout(resolve, 20));
// Dialogs live on document.body, above whatever page is mounted.
const dialog = document.querySelector('.modal-backdrop');
assert(dialog?.querySelector('.check-editor'), 'the editor opens as a dialog');
assert.equal(dialog.querySelectorAll('.check-editor__group').length, 3);
assert.equal(dialog.querySelectorAll('.check-editor__row').length, 9);
assert(dialog.querySelector('.check-editor__add input'), 'each group can take a new question');
assert(dialog.querySelectorAll('.check-editor__row input').length === 9, 'every question is editable in place');
const bins = [...dialog.querySelectorAll('.check-editor__row .button--icon')];
bins[0].click();
await new Promise((resolve) => setTimeout(resolve, 10));
assert.equal(dialog.querySelectorAll('.check-editor__row').length, 8, 'one question removed');
const addField = dialog.querySelector('.check-editor__add input');
addField.value = 'Volume agrees with the break';
addField.dispatchEvent(new window.Event('input'));
dialog.querySelector('.check-editor__add .button--icon').click();
await new Promise((resolve) => setTimeout(resolve, 10));
const saveList = [...dialog.querySelectorAll('button')].find((node) => node.textContent.trim() === 'Save list');
saveList.click();
await new Promise((resolve) => setTimeout(resolve, 30));
assert.equal(document.querySelectorAll('.modal-backdrop').length, 0, 'saving closes the dialog');
const saved = writes.at(-1);
assert(Array.isArray(saved.items), 'saving the list sends the whole sheet');
assert.equal(saved.items.length, 9, 'eight left, one added back');
assert(saved.items.every((item) => item.id && item.group && item.label));
assert(saved.items.some((item) => item.label === 'Volume agrees with the break'));
api.get = async (path) => {
  if (path.endsWith('/skills')) return { skills: [{ id: 'analyst', name: 'Market Analyst', builtin: true, tagline: 'Market context' }] };
  if (path.endsWith('/providers')) return { active: 'demo', providers: [{ id: 'demo', name: 'Demo', keyless: true }] };
  return { messages: [] };
};
dispose = await ai(ctx, root, {});
assert(root.querySelector('.ai-rail'));
assert(root.querySelector('.ai-rail .ai-skill-new[title]'));
assert(root.querySelector('.ai-rail .ai-newchat[title]'));
assert(!root.querySelector('.ai-rail .ai-cache-btn'), 'the rail keeps navigation only (New skill / New chat)');
assert.equal(root.querySelectorAll('.ai-dossier-chips .ai-chip').length, 2, 'skill and provider context stay beside the composer');
root.querySelector('.ai-sheet-head button').click();
const aiTools = document.querySelector('.modal-backdrop');
assert(aiTools?.textContent.includes('AI tools'));
assert.equal(aiTools.querySelectorAll('.ai-cache-btn[title]').length, 2, 'history export and wipe live in AI tools');
assert(!root.querySelector('.ai-composer-dock .ai-cache-btn'), 'utilities stay out of the composer');
aiTools.querySelector('button[aria-label="Close"]').click();
assert(root.querySelector('.ai-stage'));
assert(root.querySelector('.ai-composer-dock textarea'));
assert(root.querySelector('.ai-hero h1'));
const promptButton = root.querySelector('.ai-suggestions button');
promptButton.click();
assert.equal(root.querySelector('.ai-composer-dock textarea').value, promptButton.dataset.prompt);
emit('ai.delta', { skillId: 'analyst', runId: 'test', text: '**Hello' });
emit('ai.delta', { skillId: 'analyst', runId: 'test', text: '**' });
assert.equal(root.querySelector('.message--streaming strong').textContent, 'Hello');
emit('messages.changed', { skillId: 'analyst', messages: [{ role: 'assistant', content: 'Saved reply', time: '09:05' }] });
assert(root.querySelector('.msg-meta').textContent.includes('09:05'));
assert(!root.textContent.includes('Invalid Date'));
dispose();
api.get = async (path) => {
  if (path === '/api/settings') return { themeMode: 'DAY', themes: [{ id: 'DAY', label: 'Day', active: true }], skins: [], pairs: ['Gold / USD'], providers: {}, hiddenPairs: [], drawingKeys: [] };
  if (path === '/api/alerts/channels') return { channels: [] };
  return { skills: [] };
};
dispose = await settingsView(ctx, root, {});
assert(root.querySelector('.settings-heading h1').textContent === 'Settings');
const settingPanes = [...root.querySelectorAll('.settings-pane')];
assert.equal(settingPanes.length, 6);
assert(settingPanes[0].open);
settingPanes[3].open = true;
settingPanes[3].dispatchEvent(new window.Event('toggle'));
assert.equal(settingPanes.filter((p) => p.open).length, 1);
assert(root.textContent.includes('None yet'));
assert(root.textContent.includes('Manage desktop mode'));
assert(!root.textContent.includes('Watchlist & session details'), 'the redundant watchlist panel is gone');
dispose();
const { markdown } = await import('../../app/src/main/assets/remote/js/markdown.js');
const md = markdown('# Heading\n\n| Asset | Price |\n| --- | ---: |\n| Gold | **25** |\n\n> A useful note\n\n```js\nalert(1)\n```\n<script>alert(1)</script>\n[unsafe](javascript:alert(1))');
assert.equal(md.querySelectorAll('table tbody tr').length, 1);
assert.equal(md.querySelector('td strong').textContent, '25');
assert(md.querySelector('blockquote'));
assert.equal(md.querySelector('pre code').textContent, 'alert(1)');
assert(!md.querySelector('script'));
assert(!md.querySelector('a[href^="javascript:"]'));
// Obsidian grammar: meaning-mapped callouts with aliases, foldables, ==highlight==.
const md2 = markdown('> [!WARNING] Watch the Fed\n> this invalidates the setup\n\n> [!tldr]- Collapsed\n> hidden detail\n\n==4168== is the level');
assert(md2.querySelector('.callout--warning'), 'warning callout renders');
assert.equal(md2.querySelector('.callout__label').textContent, 'WARNING');
assert(md2.textContent.includes('Watch the Fed'));
assert(md2.querySelector('.callout--abstract'), 'tldr alias maps to abstract');
assert(md2.querySelector('details.callout'), '[ -] callout is a foldable');
assert(!md2.querySelector('details[open]'), '[ -] foldable starts collapsed');
assert.equal(md2.querySelector('.md-mark').textContent, '4168');
// Creating a level requires a deliberate draw gesture; normal pan must not create alerts.
const { createChart } = await import('../../app/src/main/assets/remote/js/chart.js');
const chartRoot = document.createElement('div');
Object.defineProperties(chartRoot, { clientWidth: { value: 900 }, clientHeight: { value: 500 } });
document.body.append(chartRoot);
let picked = null;
const chart = createChart(chartRoot, { onAlert: (price) => { picked = price; } });
chart.update({ symbol: 'XAUUSD', interval: '5', candles: [{ t: 1, o: 10, c: 11, h: 12, l: 9 }, { t: 60001, o: 11, c: 10.5, h: 12, l: 9.5 }] });
await new Promise((resolve) => setTimeout(resolve, 10));
const cv = chartRoot.querySelector('canvas');
const pointer = (type, x, y) => cv.dispatchEvent(new window.MouseEvent(type, { button: 0, clientX: x, clientY: y }));
pointer('pointerdown', 200, 180); pointer('pointerup', 200, 180);
assert.equal(picked, null);
chart.setAlertMode(true);
pointer('pointerdown', 200, 180); pointer('pointermove', 200, 220); pointer('pointerup', 200, 220);
assert(Number.isFinite(picked) && picked > 9 && picked < 12);
chart.destroy();
// Analysis: one page, every figure from the phone, and the cuts it also keeps.
const analysisView = (await import('../../app/src/main/assets/remote/js/views/analysis.js')).default;
const localNow = new Date();
const thisMonth = `${localNow.getFullYear()}-${String(localNow.getMonth() + 1).padStart(2, '0')}`;
const day = `${thisMonth}-01`;
const bucket = (label, count, wins, losses, pnl, grossProfit, grossLoss) => ({
  label, count, wins, losses, breakeven: 0, pnl, grossProfit, grossLoss,
  profitFactor: grossLoss > 0 ? grossProfit / grossLoss : null,
  winRate: wins + losses ? Math.round(wins * 100 / (wins + losses)) : null,
});
const statsPayload = {
  totalTrades: 24, trades: 24, wins: 15, losses: 9, breakeven: 0, winRate: 63,
  net: 550, grossProfit: 1050, grossLoss: 500, profitFactor: 2.86,
  averageWin: 56, averageLoss: -33, expectancy: 23, avgR: 0.76, rTrades: 21, maxDrawdown: 42,
  best: { id: 1, pair: 'Gold / USD', date: day, pnl: 84 },
  worst: { id: 2, pair: 'Gold / USD', date: day, pnl: -41 },
  longCount: 18, shortCount: 6, longWinRate: 61, shortWinRate: 67, longPnl: 373, shortPnl: 177,
  currentStreak: '2× WIN now', bestWinStreak: 3, worstLossStreak: 2,
  equity: [0, 8, 12, 30, 45, 60],
  histogram: [2, 4, 3, 5, 6, 2, 1, 1],
  weekdayBuckets: ['Mon', 'Tue', 'Wed', 'Thu', 'Fri'].map((label, index) => bucket(label, 2, 1, 1, index === 1 ? -22 : 20 + index * 10, 40, 20)),
  sessionBuckets: [
    bucket('Sydney', 5, 3, 2, 62, 150, 88),
    bucket('Tokyo', 4, 1, 3, -84, 40, 124),
    bucket('London', 8, 5, 3, 229, 340, 111),
    bucket('New York', 11, 7, 4, 343, 480, 137),
  ],
  strategyBuckets: [bucket('BOS retest', 11, 8, 3, 357, 470, 113), bucket('Order block', 9, 5, 4, 177, 300, 123)],
  pairBuckets: [bucket('Gold / USD', 18, 11, 7, 470, 800, 330)],
  outcomeStreaks: [{ code: 'W', count: 2 }, { code: 'L', count: 1 }],
  daily: [{ date: day, count: 1, pnl: 25 }, { date: `${thisMonth}-02`, count: 1, pnl: -12 }],
};
const analysisTrades = [
  { ...trade, id: 11, journalDate: day, pnlValue: 25, outcome: 'WIN', pair: 'Gold / USD' },
  { ...trade, id: 12, journalDate: day, pnlValue: -12, outcome: 'LOSS', pair: 'Gold / USD' },
];
let statsRequest = '';
api.get = async (path) => {
  if (path.includes('/api/journal/stats')) { statsRequest = path; return statsPayload; }
  if (path.includes('/api/journal/folders')) return { folders: [
    { id: 'live', name: 'Live', builtin: true },
    { id: 'backtest', name: 'Backtest', builtin: true },
  ] };
  if (path.endsWith('/trades')) return { trades: analysisTrades };
  return {};
};
let disposedAnalysis = null;
disposedAnalysis = await analysisView(ctx, root, { title: 'Analysis' });
await new Promise((resolve) => setTimeout(resolve, 20));

assert(root.textContent.includes('Your edge, in numbers'), 'the mock’s headline');
assert.equal(root.querySelectorAll('.analysis-kpi').length, 6, 'six figures across the top');
assert(root.querySelector('.analysis-kpi__value').textContent === '+550%', 'formatted like the mock: +550%');
assert.equal(root.querySelectorAll('.analysis-column').length >= 5, true, 'a weekday bar per bucket');
assert.equal(root.querySelectorAll('.analysis-sessions .analysis-session').length, 4, 'Sydney, Tokyo, London, New York');
assert(root.textContent.includes('Sessions read from the time each record was written'),
  'the session attribution says what it is');
assert.equal(root.querySelectorAll('.analysis-calendar__cell.is-up, .analysis-calendar__cell.is-down').length, 2,
  'only days with trades are tinted');
assert.equal(root.querySelectorAll('.analysis-table__row').length, 2, 'one row per strategy');
assert(root.textContent.includes('4.16'), 'the strategy table prints each bucket’s own profit factor');
assert(root.querySelectorAll('.analysis-insights__list li').length >= 3, 'the page reads its own numbers');
assert(root.textContent.includes('BOS retest leads your strategies'), 'and names the leader');
assert(root.querySelector('.analysis-curve__line'), 'the equity curve is drawn, not a table of numbers');
assert(statsRequest.includes('days=30'), 'the default range is 30 days');
assert(statsRequest.includes('journal=live'), 'the default scope is the Live journal');

// A range chip is a request, not a repaint: the phone recomputes the whole page.
const findRangeChip = (label) => [...root.querySelectorAll('.analysis-range__chip')].find((chip) => chip.textContent === label);
findRangeChip('90D').click();
await new Promise((resolve) => setTimeout(resolve, 20));
assert(statsRequest.includes('days=90'));
assert(findRangeChip('90D').getAttribute('aria-pressed') === 'true', 'the 90D chip stays pressed');

// The Analyze scope defaults to Live; switching to Backtest refetches through the phone.
[...root.querySelectorAll('.analysis-range__chip')].find((chip) => chip.textContent === 'Backtest').click();
await new Promise((resolve) => setTimeout(resolve, 20));
assert(statsRequest.includes('journal=backtest'), 'the Backtest scope refetches with journal=backtest');
[...root.querySelectorAll('.analysis-range__chip')].find((chip) => chip.textContent === 'Live').click();
await new Promise((resolve) => setTimeout(resolve, 20));
assert(statsRequest.includes('journal=live'), 'switching back lands on Live');

// A day in the calendar pops up a modal of that day's full journal cards, and also fills the day card.
root.querySelector('.analysis-calendar__cell.is-up').click();
await new Promise((resolve) => setTimeout(resolve, 20));
assert(root.querySelector('.analysis-day__row'), 'the selected day lists its trades');
assert.equal(root.querySelectorAll('.analysis-day__row').length, 2);
const dayModal = document.querySelector('.modal--day-dossiers');
assert(dayModal, 'clicking a calendar day with trades opens the day dossiers modal');
assert.equal(dayModal.querySelectorAll('.journal-trade').length, 2, 'only that day’s journal cards are shown inside the modal');
assert(dayModal.querySelector('.journal-trade .button')?.textContent, 'each day card carries the journal card actions');
disposedAnalysis();
window.close();

// Persisted AI clocks must not be parsed as dates, including local midnight.
const { fmt } = await import('../../app/src/main/assets/remote/js/ui.js');
for (const time of ['00:00', '09:05', '23:59']) assert.equal(fmt.dateTime(time), time);
for (const time of ['broken', '25:61', null]) assert.equal(fmt.dateTime(time), '—');
assert.equal(fmt.dateTime('1735689600000'), fmt.dateTime(1735689600000));
assert(!fmt.dateTime('2026-10-31T13:42:00Z').includes('Invalid'));

console.log('OK — PDF settings, AI and analysis flows, journal/news, split layouts with shared chart styling, timeframe and alert controls, drawings, indicators, market sessions and the pre-trade sheet');
