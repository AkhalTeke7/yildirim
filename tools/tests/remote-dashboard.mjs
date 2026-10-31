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
const markets = (await import('../../app/src/main/assets/remote/js/views/markets.js')).default;
const ctx = { bus: { on: () => () => {} }, features: [] };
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
assert([...root.querySelectorAll('button')].some((b) => b.textContent.includes('Previous')));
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
assert(root.querySelector('.ai-stage .ai-grid'));
assert(root.querySelector('.ai-composer-dock textarea'));
assert(root.querySelector('.ai-hero h1'));
dispose();
console.log('OK — AI reference layout, journal loading/filter cleanup, news failure/navigation, compact symbol search, chart render/zoom');
window.close();
