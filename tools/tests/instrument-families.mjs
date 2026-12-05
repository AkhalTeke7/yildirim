/** The merged catalog stays navigable: both web pickers group ~100 markets by family.
 * npm install --no-save --package-lock=false jsdom
 * node --experimental-default-type=module tools/tests/instrument-families.mjs */
import assert from 'node:assert/strict';
import { JSDOM } from 'jsdom';

const dom = new JSDOM('<!doctype html><html><body></body></html>', { url: 'http://phone.test', pretendToBeVisual: true });
for (const key of ['window', 'document', 'Node', 'HTMLElement', 'MouseEvent', 'localStorage',
  'requestAnimationFrame', 'cancelAnimationFrame', 'getComputedStyle']) {
  globalThis[key] = dom.window[key];
}
Object.defineProperty(globalThis, 'navigator', { value: dom.window.navigator, configurable: true });
globalThis.ResizeObserver = class { observe() {} disconnect() {} };
globalThis.WebSocket = class { constructor() {} close() {} addEventListener() {} };
dom.window.HTMLCanvasElement.prototype.getContext = () => new Proxy({}, {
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

// A slice of the real merged list: every family, in the order the phone sends it.
const PAIRS = [
  { pair: 'Gold / USD', symbol: 'OANDA:XAUUSD', fixed: 2, kind: 'metal' },
  { pair: 'Silver / USD', symbol: 'OANDA:XAGUSD', fixed: 3, kind: 'metal' },
  { pair: 'NASDAQ / USD', symbol: 'OANDA:NAS100USD', fixed: 2, kind: 'index' },
  { pair: 'DAX / EUR', symbol: 'OANDA:DE30EUR', fixed: 1, kind: 'index' },
  { pair: 'EUR / USD', symbol: 'FX_IDC:EURUSD', fixed: 5, kind: 'fx' },
  { pair: 'USD / SEK', symbol: 'FX_IDC:USDSEK', fixed: 5, kind: 'fx' },
  { pair: 'Brent crude / USD', symbol: 'TVC:UKOIL', fixed: 2, kind: 'energy' },
  { pair: 'BTC / USD', symbol: 'BITSTAMP:BTCUSD', fixed: 2, kind: 'crypto' },
];
const EXPECTED = ['Metals', 'Indices', 'Forex', 'Energy', 'Crypto'];
const LAST = 1700000000000;
const candles = Array.from({ length: 60 }, (_, n) => ({ t: LAST - (59 - n) * 60000, o: 100, c: 101, h: 110, l: 90, v: 10 }));
const payloadFor = (path) => {
  const url = String(path);
  if (url.includes('/markets/pairs')) return { pairs: PAIRS };
  if (url.includes('/markets/chart')) {
    return { symbol: 'XAUUSD', liveSymbol: 'OANDA:XAUUSD', interval: '5', status: 'Live', candles, drawings: [], requestedBars: 300 };
  }
  if (url.includes('/markets/panes')) return { layout: 'single', count: 1, panes: [] };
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

// --- the classic picker: one <optgroup> per family, in family order ----------
const { default: marketsView } = await import('../../app/src/main/assets/remote/js/views/markets.js');
const container = document.createElement('div');
document.body.append(container);
await marketsView({ bus: { on: () => () => {}, emit: () => {} }, features: [] }, container, {});
for (let i = 0; i < 10; i += 1) await new Promise((resolve) => setTimeout(resolve, 25));

const select = container.querySelector('select[aria-label="Chart instrument"]');
assert.ok(select, 'the classic instrument picker renders');
const groups = [...select.querySelectorAll('optgroup')];
assert.deepEqual(groups.map((node) => node.getAttribute('label')), EXPECTED,
  'the classic select groups every family, in the watchlist order');
assert.equal(select.querySelectorAll('option').length, PAIRS.length, 'no market is lost by the grouping');
assert.deepEqual([...groups[0].querySelectorAll('option')].map((node) => node.value),
  ['OANDA:XAUUSD', 'OANDA:XAGUSD'], 'a family holds exactly its own markets');
// A picker with no family on the wire still lists every market (an older phone).
assert.ok(select.querySelector('optgroup option[value="FX_IDC:USDSEK"]'), 'a new exotic is reachable');

// --- the Bento sheet: one labelled section per family ------------------------
const { createMarketInstrument } = await import('../../app/src/main/assets/remote/js/bento/market-instrument.js');
const picker = createMarketInstrument({ onSelect: async () => true });
document.body.append(picker.node);
picker.update({ pairs: PAIRS, quotes: new Map(), current: { symbol: 'OANDA:XAUUSD', status: 'Live', candles }, replay: false });
picker.node.dispatchEvent(new dom.window.MouseEvent('click', { bubbles: true }));
await new Promise((resolve) => setTimeout(resolve, 0));
const sections = [...document.querySelectorAll('.b-instrument-group')];
assert.equal(sections.length, EXPECTED.length, 'the Bento sheet builds one section per family');
assert.deepEqual(sections.map((node) => node.querySelector('.b-instrument-group__label')?.textContent), EXPECTED,
  'and labels them in the same order as the classic picker');
assert.equal(document.querySelectorAll('.b-instrument-option').length, PAIRS.length,
  'every market is a row in its own family');
const metals = sections[0].querySelectorAll('.b-instrument-option');
assert.equal(metals.length, 2, 'the metals family holds the two metals');

console.log('OK — one merged catalog, two grouped pickers: metals · indices · forex · energy · crypto in both skins');
