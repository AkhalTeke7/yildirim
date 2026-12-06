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
    return { symbol: 'OANDA:XAUUSD', liveSymbol: 'XAUUSD', interval: '5', status: 'Live', candles, drawings: [], requestedBars: 300 };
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

// --- search: the classic field narrows the grouped select --------------------
const searchBox = container.querySelector('.chart-instrument__search');
assert.ok(searchBox, 'the classic instrument control carries its own search field');
const classicPicker = searchBox.closest('details');
assert.ok(classicPicker, 'search lives inside the instrument dropdown');
assert.equal(classicPicker.open, false, 'search is concealed until the picker opens');
assert.ok(select.hidden, 'the native compatibility select is not a duplicate visible control');
assert.equal(classicPicker.querySelectorAll('[role="option"]').length, PAIRS.length, 'the custom menu exposes every market');
const type = (node, value) => {
  node.value = value;
  node.dispatchEvent(new dom.window.Event('input', { bubbles: true }));
};
type(searchBox, 'sek');
let options = [...select.querySelectorAll('option:not([disabled])')];
assert.deepEqual(options.map((node) => node.value), ['OANDA:XAUUSD', 'FX_IDC:USDSEK'],
  'a query keeps the open instrument and the matches, nothing else');
assert.deepEqual([...select.querySelectorAll('optgroup')].map((node) => node.getAttribute('label')),
  ['Metals', 'Forex'], 'empty families disappear while filtering');
type(searchBox, 'oanda');
options = [...select.querySelectorAll('option:not([disabled])')];
assert.deepEqual([...options.map((node) => node.value)].sort(),
  ['OANDA:DE30EUR', 'OANDA:NAS100USD', 'OANDA:XAGUSD', 'OANDA:XAUUSD'],
  'the provider prefix is searchable too');
// Each part of the haystack has to answer on its own, or the field is only a
// name filter wearing a symbol's placeholder.
type(searchBox, 'brent');
assert.deepEqual([...select.querySelectorAll('option:not([disabled])')].map((node) => node.value),
  ['OANDA:XAUUSD', 'TVC:UKOIL'], 'the display name alone finds a market');
type(searchBox, 'ukoil');
assert.deepEqual([...select.querySelectorAll('option:not([disabled])')].map((node) => node.value),
  ['OANDA:XAUUSD', 'TVC:UKOIL'], 'the symbol alone finds it, prefix and all');
type(searchBox, 'energy');
assert.deepEqual([...select.querySelectorAll('optgroup')].map((node) => node.getAttribute('label')),
  ['Metals', 'Energy'], 'and so does the family');
type(searchBox, 'zzz');
assert.equal(select.querySelector('option[disabled]')?.textContent, 'No matching instrument',
  'a dead end says so instead of showing a blank control');
assert.equal([...select.querySelectorAll('option:not([disabled])')].length, 1, 'and the open instrument stays reachable');
type(searchBox, '');
assert.equal(select.querySelectorAll('option:not([disabled])').length, PAIRS.length, 'clearing brings every market back');

// --- search: the Bento sheet narrows its sections ----------------------------
type(document.querySelector('.b-instrument-search'), 'sek');
let sheetSections = [...document.querySelectorAll('.b-instrument-group')];
assert.equal(sheetSections.length, 1, 'the sheet keeps only the families with a match');
assert.equal(sheetSections[0].querySelector('.b-instrument-group__label').textContent, 'Forex', 'the surviving family is the right one');
assert.equal(document.querySelectorAll('.b-instrument-option').length, 1, 'and holds exactly its match');
type(document.querySelector('.b-instrument-search'), 'xau');
assert.deepEqual([...document.querySelectorAll('.b-instrument-option strong')].map((node) => node.textContent),
  ['Gold / USD'], 'a code finds its market without typing the provider prefix');
type(document.querySelector('.b-instrument-search'), 'brent');
assert.deepEqual([...document.querySelectorAll('.b-instrument-option strong')].map((node) => node.textContent),
  ['Brent crude / USD'], 'the name alone finds it in the sheet too');
type(document.querySelector('.b-instrument-search'), 'crypto');
assert.deepEqual([...document.querySelectorAll('.b-instrument-group__label')].map((node) => node.textContent),
  ['Crypto'], 'and so does the family');
type(document.querySelector('.b-instrument-search'), 'zzz');
assert.equal(document.querySelector('.b-instrument-empty')?.textContent, 'No matching instruments.',
  'the sheet answers a dead end in words');
type(document.querySelector('.b-instrument-search'), '');
assert.equal(document.querySelectorAll('.b-instrument-group').length, EXPECTED.length, 'clearing restores every family');

console.log('OK — one merged catalog, two grouped pickers, one search each: name, symbol or family narrows both skins');
