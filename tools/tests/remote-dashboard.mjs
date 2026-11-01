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
const drawing = {
  measureText: () => ({ width: 30 }),
  fillRect: (...args) => rects.push({ fill: drawing.fillStyle, alpha: drawing.globalAlpha, args }),
  setLineDash: () => {},
};
const context = new Proxy(drawing, { get: (obj, key) => obj[key] ?? (() => {}), set: (obj, key, value) => { obj[key] = value; return true; } });
dom.window.HTMLCanvasElement.prototype.getContext = () => context;
dom.window.HTMLCanvasElement.prototype.setPointerCapture = () => {};
const { api } = await import('../../app/src/main/assets/remote/js/api.js');
const journal = (await import('../../app/src/main/assets/remote/js/views/journal.js')).default;
const news = (await import('../../app/src/main/assets/remote/js/views/news.js')).default;
const ai = (await import('../../app/src/main/assets/remote/js/views/ai.js')).default;
const settingsView = (await import('../../app/src/main/assets/remote/js/views/settings.js')).default;
const markets = (await import('../../app/src/main/assets/remote/js/views/markets.js')).default;
const alertsView = (await import('../../app/src/main/assets/remote/js/views/alerts.js')).default;
const listeners = new Map();
const ctx = { bus: { on: (name, handler) => { if (!listeners.has(name)) listeners.set(name, new Set()); listeners.get(name).add(handler); return () => listeners.get(name).delete(handler); } }, features: [] };
const emit = (name, payload) => listeners.get(name)?.forEach((handler) => handler(payload));
const root = document.createElement('main'); document.body.append(root);
const trade = { id: 1, pair: 'Gold / USD', direction: 'Long', outcome: 'WIN', result: 'WIN', pnlValue: 25, strategies: ['Breakout'], note: 'test note', createdAt: 123, images: [{ url: '/api/journal/images/chart.jpg', caption: 'Entry chart' }] };
api.get = async (path) => {
  if (path.endsWith('/trades')) return { trades: [trade] };
  if (path.endsWith('/strategies')) return { strategies: [{ name: 'Breakout' }] };
  if (path.endsWith('/stats')) return { trades: 1, wins: 1, losses: 0, breakeven: 0, net: 25, winRate: 100 };
  return { pairs: [] };
};
let dispose = await journal(ctx, root, {});
assert(!root.textContent.includes('Loading the journal'));
assert.equal(root.querySelectorAll('.journal-trade').length, 1);
assert(!root.querySelector('.journal-analysis'));
assert(!root.textContent.includes('Analyze · Detailed statistics'));
assert.equal([...root.querySelectorAll('button')].filter((b) => b.textContent.trim() === 'Analyze').length, 1);
[...root.querySelectorAll('button')].find((b) => b.textContent.trim() === 'Analyze').click();
assert(root.querySelector('.analysis-workspace'));
assert.equal(root.querySelectorAll('[role="tab"]').length, 3);
[...root.querySelectorAll('button')].find((b) => b.textContent.trim() === 'Back to journal').click();
assert(!root.querySelector('.analysis-workspace'));
assert.equal(root.querySelector('.journal-summary').closest('.card').style.display, '');
const search = root.querySelector('input[placeholder="Search note, tag or strategy"]');
search.value = 'no-match'; search.dispatchEvent(new window.Event('input'));
assert.equal(root.querySelectorAll('.journal-trade').length, 0);
assert(root.textContent.includes('No trade matches'));
search.value = ''; search.dispatchEvent(new window.Event('input'));
assert.equal(root.querySelectorAll('.journal-trade').length, 1);
assert(!root.textContent.includes('No trade matches'));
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
dispose();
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
assert([...root.querySelectorAll('button')].some((b) => b.textContent.includes('Previous')));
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
  if (path.endsWith('/chart')) return { symbol: 'XAUUSD', interval: '5', intervals: [{ value: '5', label: '5m' }], candles: Array.from({ length: 200 }, (_, i) => ({ t: i * 60000, o: 10, c: 11, h: 12, l: 9, v: 10 })) };
  if (path.endsWith('/skins')) return { active: 'steel', skins: [{ id: 'steel', background: '#dce1e6ff' }] };
  return { themes: [] };
};
const runCalls = [];
const orderBlock = { leftTime: 600000, rightTime: 1200000, top: 12, bottom: 9, fill: '#26A69A', fillAlpha: 0.2, border: '#26A69A', borderAlpha: 1, borderWidth: 1, dashed: false, extendRight: true };
api.post = async (path, body) => {
  runCalls.push({ path, body });
  if (path === '/api/indicators/run') return { result: { overlay: true, boxes: [orderBlock], plots: [], hlines: [], lines: [], labels: [] } };
  return {};
};
const getMarket = api.get;
api.get = async (path) => {
  if (path.startsWith('/api/indicators/chart')) {
    return { attached: [{ id: 'a1', scriptId: 'builtin-ict_order_block', title: 'ICT Order Block', visible: true, overlay: true, settings: {} }] };
  }
  return getMarket(path);
};
dispose = await markets(ctx, root, {});
assert(!root.textContent.includes('Watchlist'));
assert.equal(root.querySelector('select').options.length, 2);
assert.equal(root.querySelectorAll('.chart-toolbar__tools .button--icon').length, 3);
// The card names the instrument the way a terminal does: ticker, serif pair,
// huge quote, then the strip that says which chart you are looking at.
assert.equal(root.querySelector('.chart-head__ticker').textContent, 'XAUUSD');
assert.equal(root.querySelector('.chart-head__pair').textContent, 'Gold / USD');
assert.equal(root.querySelector('.chart-head__quote').textContent, '—', 'no quote yet, never a zero');
assert.equal(root.querySelector('.chart-strip__label').textContent, 'PRICE CHART · 5M');
assert(root.querySelector('.chart-draw .button'), 'the alert line button is full width under the chart');
assert(root.querySelector('.chart-drawer input'), 'the instrument search stays reachable');
assert(root.querySelector('.chart-controls [aria-label="Requested candle history"]'));
assert.deepEqual([...root.querySelector('[aria-label="Requested candle history"]').options].map((o) => o.value), ['300', '1000', '2000', '5000']);
const find = root.querySelector('input'); find.value = 'eur'; find.dispatchEvent(new window.Event('input'));
assert.equal(root.querySelector('select').options.length, 1);
assert.equal(root.querySelector('select').options[0].value, 'EURUSD');
assert(!root.textContent.includes('null'));
const canvas = root.querySelector('canvas');
canvas.dispatchEvent(new window.WheelEvent('wheel', { deltaY: -100, cancelable: true }));
await new Promise((resolve) => setTimeout(resolve, 10));
assert.equal(context.fillStyle !== undefined, true);
// Attached studies are run on the phone and painted here: an order block has to
// reach the canvas, otherwise the web chart silently drops what the app draws.
await new Promise((resolve) => setTimeout(resolve, 1200));
const run = runCalls.find((entry) => entry.path === '/api/indicators/run');
assert(run, 'the attached ICT Order Block study is run');
assert.equal(run.body.symbol, 'XAUUSD');
assert.equal(run.body.interval, '5');
assert.equal(run.body.scriptId, 'builtin-ict_order_block');
const box = rects.find((entry) => entry.fill === '#26A69A' && Math.abs((entry.alpha ?? 1) - 0.2) < 0.001);
assert(box, 'the order block is filled with its own colour and alpha');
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
dispose();
api.get = async (path) => {
  if (path.endsWith('/skills')) return { skills: [{ id: 'analyst', name: 'Market Analyst', builtin: true, tagline: 'Market context' }] };
  if (path.endsWith('/providers')) return { active: 'demo', providers: [{ id: 'demo', name: 'Demo', keyless: true }] };
  return { messages: [] };
};
dispose = await ai(ctx, root, {});
assert(root.querySelector('.ai-rail'));
assert.equal(root.querySelectorAll('.ai-rail > button[title]').length, 2);
assert(root.querySelector('.ai-stage'));
assert(root.querySelector('.ai-composer-dock textarea'));
assert(root.querySelector('.ai-hero h1'));
const promptButton = root.querySelector('.ai-suggestions button');
promptButton.click();
assert.equal(root.querySelector('.ai-composer-dock textarea').value, promptButton.textContent);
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
assert(root.textContent.includes('Manage remote access'));
assert(root.textContent.includes('Watchlist & session details'));
dispose();
const { markdown } = await import('../../app/src/main/assets/remote/js/markdown.js');
const md = markdown('# Heading\n\n| Asset | Price |\n| --- | ---: |\n| Gold | **25** |\n\n> [!NOTE]\n> A useful note\n\n```js\nalert(1)\n```\n<script>alert(1)</script>\n[unsafe](javascript:alert(1))');
assert.equal(md.querySelectorAll('table tbody tr').length, 1);
assert.equal(md.querySelector('td strong').textContent, '25');
assert(md.querySelector('blockquote'));
assert.equal(md.querySelector('pre code').textContent, 'alert(1)');
assert(!md.querySelector('script'));
assert(!md.querySelector('a[href^="javascript:"]'));
// Creating a level requires a deliberate draw gesture; normal pan must not create alerts.
const { createChart } = await import('../../app/src/main/assets/remote/js/chart.js');
const chartRoot = document.createElement('div');
Object.defineProperties(chartRoot, { clientWidth: { value: 900 }, clientHeight: { value: 500 } });
document.body.append(chartRoot);
let picked = null;
const chart = createChart(chartRoot, { onAlert: (price) => { picked = price; } });
chart.update({ symbol: 'XAUUSD', interval: '5', candles: [{ t: 1, o: 10, c: 11, h: 12, l: 9 }] });
await new Promise((resolve) => setTimeout(resolve, 10));
const cv = chartRoot.querySelector('canvas');
const pointer = (type, x, y) => cv.dispatchEvent(new window.MouseEvent(type, { button: 0, clientX: x, clientY: y }));
pointer('pointerdown', 200, 180); pointer('pointerup', 200, 180);
assert.equal(picked, null);
chart.setAlertMode(true);
pointer('pointerdown', 200, 180); pointer('pointermove', 200, 220); pointer('pointerup', 200, 220);
assert(Number.isFinite(picked) && picked > 9 && picked < 12);
chart.destroy();
// Analyze uses server statistics and exposes all three PDF views with working filters.
const { createAnalysis } = await import('../../app/src/main/assets/remote/js/analysis.js');
const localNow = new Date();
const thisMonth = `${localNow.getFullYear()}-${String(localNow.getMonth() + 1).padStart(2, '0')}`;
const day = `${thisMonth}-01`;
let statsRequest = '';
api.get = async (path) => {
  statsRequest = path;
  return { totalTrades: 1, wins: 1, losses: 0, breakeven: 0, net: 25, winRate: 100, grossProfit: 25, grossLoss: 0,
    averageWin: 25, averageLoss: null, expectancy: 25, profitFactor: null, longCount: 1, shortCount: 0,
    longWinRate: 100, shortWinRate: null, equity: [0, 25], daily: [{ date: day, count: 1, pnl: 25 }],
    histogram: [1, 0, 0, 0, 0, 0, 0, 0], strategyBuckets: [{ label: 'Breakout', count: 1, wins: 1, losses: 0, pnl: 25 }],
    pairBuckets: [{ label: 'Gold / USD', count: 1, wins: 1, losses: 0, pnl: 25 }], weekdayBuckets: [], outcomeStreaks: [{ code: 'W', count: 1 }], currentStreak: 'W1', bestWinStreak: 1, worstLossStreak: 0 };
};
let selectedTrade = null;
const analysis = createAnalysis(root, { trades: [{ ...trade, journalDate: day }], strategies: ['Breakout'], bus: ctx.bus, onBack: () => {}, onTrade: (t) => { selectedTrade = t; } });
await new Promise((resolve) => setTimeout(resolve, 10));
assert(root.textContent.includes('NET RESULT'));
assert.equal(root.querySelectorAll('[role="tab"]').length, 3);
assert.equal(root.querySelector('[aria-selected="true"]').textContent, 'Overview');
[...root.querySelectorAll('[role="tab"]')].find((b) => b.textContent === 'Calendar').click();
const dayButton = root.querySelector(`button[aria-label^="${day}:"]`);
assert(dayButton && !dayButton.disabled);
dayButton.click();
assert.equal(root.querySelector('.analysis-calendar [aria-pressed="true"]').textContent, '1+25');
root.querySelector('.analysis-day-trade').click();
assert.equal(selectedTrade.id, trade.id);
[...root.querySelectorAll('[role="tab"]')].find((b) => b.textContent === 'Breakdown').click();
assert(root.textContent.includes('PNL BY STRATEGY'));
assert(root.textContent.includes('PNL STREAKS'));
const analysisPair = root.querySelector('.analysis-filters select');
analysisPair.value = 'Gold / USD'; analysisPair.dispatchEvent(new window.Event('change'));
await new Promise((resolve) => setTimeout(resolve, 10));
assert(statsRequest.includes('pair=Gold'));
analysis.destroy();
console.log('OK — PDF settings accordion, AI prompt/stream Markdown, Analyze tabs/calendar/filter, journal cleanup, news states, symbol search, history choices, alert-line gesture, chart zoom and order-block painting');
window.close();

// Persisted AI clocks must not be parsed as dates, including local midnight.
const { fmt } = await import('../../app/src/main/assets/remote/js/ui.js');
for (const time of ['00:00', '09:05', '23:59']) assert.equal(fmt.dateTime(time), time);
for (const time of ['broken', '25:61', null]) assert.equal(fmt.dateTime(time), '—');
assert.equal(fmt.dateTime('1735689600000'), fmt.dateTime(1735689600000));
assert(!fmt.dateTime('2026-10-31T13:42:00Z').includes('Invalid'));
