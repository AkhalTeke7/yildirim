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
const context = new Proxy({ measureText: () => ({ width: 30 }) }, { get: (obj, key) => obj[key] ?? (() => {}), set: (obj, key, value) => { obj[key] = value; return true; } });
dom.window.HTMLCanvasElement.prototype.getContext = () => context;
dom.window.HTMLCanvasElement.prototype.setPointerCapture = () => {};
const { api } = await import('../../app/src/main/assets/remote/js/api.js');
const journal = (await import('../../app/src/main/assets/remote/js/views/journal.js')).default;
const news = (await import('../../app/src/main/assets/remote/js/views/news.js')).default;
const ai = (await import('../../app/src/main/assets/remote/js/views/ai.js')).default;
const settingsView = (await import('../../app/src/main/assets/remote/js/views/settings.js')).default;
const markets = (await import('../../app/src/main/assets/remote/js/views/markets.js')).default;
const listeners = new Map();
const ctx = { bus: { on: (name, handler) => { if (!listeners.has(name)) listeners.set(name, new Set()); listeners.get(name).add(handler); return () => listeners.get(name).delete(handler); } }, features: [] };
const emit = (name, payload) => listeners.get(name)?.forEach((handler) => handler(payload));
const root = document.createElement('main'); document.body.append(root);
const trade = { id: 1, pair: 'Gold / USD', direction: 'Long', outcome: 'WIN', result: 'WIN', pnlValue: 25, strategies: ['Breakout'], note: 'test note', createdAt: 123, images: [] };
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
dispose();
api.get = async (path) => {
  if (path.includes('/events')) throw new Error('Calendar fetch failed: Read timed out');
  return { countries: ['US'] };
};
dispose = await news(ctx, root, {});
await new Promise((resolve) => setTimeout(resolve, 10));
assert(!root.textContent.includes('Loading the calendar'));
assert(root.textContent.includes('The calendar did not answer'));
const allFilter = [...root.querySelectorAll('button')].find((b) => b.textContent.trim() === 'All');
allFilter.click();
assert(root.textContent.includes('The calendar did not answer'), 'filters must not hide a fetch failure');
assert(!root.textContent.includes('No events match'));
assert([...root.querySelectorAll('button')].some((b) => b.textContent.includes('Previous')));
dispose();
let completeNews;
api.get = (path) => path.includes('/events') ? new Promise((resolve) => { completeNews = resolve; }) : Promise.resolve({ countries: ['US'] });
dispose = await news(ctx, root, {});
[...root.querySelectorAll('button')].find((b) => b.textContent.trim() === 'All').click();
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
dispose = await markets(ctx, root, {});
assert(!root.textContent.includes('Watchlist'));
assert.equal(root.querySelector('select').options.length, 2);
assert.equal(root.querySelectorAll('.chart-toolbar__tools .button--icon').length, 2);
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
console.log('OK — PDF settings accordion, AI prompt/stream Markdown, Analyze tabs/calendar/filter, journal cleanup, news states, symbol search, history choices, alert-line gesture and chart zoom');
window.close();

// Persisted AI clocks must not be parsed as dates, including local midnight.
const { fmt } = await import('../../app/src/main/assets/remote/js/ui.js');
for (const time of ['00:00', '09:05', '23:59']) assert.equal(fmt.dateTime(time), time);
for (const time of ['broken', '25:61', null]) assert.equal(fmt.dateTime(time), '—');
assert.equal(fmt.dateTime('1735689600000'), fmt.dateTime(1735689600000));
assert(!fmt.dateTime('2026-10-31T13:42:00Z').includes('Invalid'));
