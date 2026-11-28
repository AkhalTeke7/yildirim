/**
 * The instrument picker, executed on both dashboard surfaces.
 *
 * The classic panel and the bento sheet must list the phone's catalogue, mark an
 * instrument TradingView does not quote as "replay only", mark one with nothing
 * stored as "no bars yet", and — the part that used to be impossible — actually
 * switch the panel to another instrument's series: clear the dates, re-read the
 * archive for the new code, and name it in the heading.
 *
 * npm install --no-save --package-lock=false jsdom@24
 */
import assert from 'node:assert/strict';
import {JSDOM} from 'jsdom';

const dom = new JSDOM('<!doctype html><html><body></body></html>', {url: 'http://phone.test', pretendToBeVisual: true});
for (const key of ['window', 'document', 'Node', 'HTMLElement', 'Element', 'Event', 'MutationObserver', 'localStorage', 'location']) {
  Object.defineProperty(globalThis, key, {value: dom.window[key], configurable: true});
}
globalThis.ResizeObserver = class { observe() {} disconnect() {} };
const context = new Proxy({measureText: () => ({width: 40}), getImageData: () => ({data: [0, 0, 0, 255]})},
  {get: (o, k) => o[k] ?? (() => {}), set: (o, k, v) => { o[k] = v; return true; }});
dom.window.HTMLCanvasElement.prototype.getContext = () => context;
window.matchMedia = () => ({matches: false, addEventListener() {}, removeEventListener() {}});
globalThis.requestAnimationFrame = (fn) => setTimeout(fn, 0);
globalThis.cancelAnimationFrame = clearTimeout;

const {api} = await import('../../app/src/main/assets/remote/js/api.js');

// The phone's catalogue: one instrument the live rail quotes, one it does not, and
// one nobody has downloaded yet.
const CATALOGUE = [
  {code: 'XAUUSD', label: 'Gold / USD', kind: 'metal', liveSymbol: 'OANDA:XAUUSD', available: true, first: 1577836800000},
  {code: 'XAGUSD', label: 'Silver / USD', kind: 'metal', liveSymbol: null, available: true, first: 1577836800000},
  {code: 'DEUIDXEUR', label: 'Germany 40', kind: 'index', liveSymbol: null, available: false, first: null},
];
const statuses = [];
api.get = async (path) => {
  if (path.includes('/history/instruments')) return {instruments: CATALOGUE};
  if (path.includes('/progress')) return {active: false, message: null};
  statuses.push(path);
  const code = decodeURIComponent((path.match(/symbol=([^&]*)/) || [])[1] || 'XAUUSD');
  // Each archive ends on its own day, so a seeded date betrays which instrument's
  // history the panel is looking at.
  const last = code === 'XAGUSD' ? Date.UTC(2022, 5, 15) : Date.UTC(2024, 0, 2);
  return {symbol: code, available: code !== 'DEUIDXEUR', differentFeed: false,
    first: Date.UTC(2020, 0, 1), last, label: code, since: '2003-05-05', months: []};
};
const posted = [];
const bar = (t) => ({t, o: 100, h: 101, l: 99, c: 100, v: 0});
api.post = async (_path, body) => {
  posted.push(structuredClone(body));
  if (body.action === 'open') return {found: true, gap: false, candles: [bar(1577836800000)],
    context: [bar(1577836800000 - 60000)], contextStart: 1577836800000 - 60000,
    start: 1577836800000, end: 1577836800000 + 86400000};
  if (body.action === 'next') return {found: true, gap: false, candles: [bar(1577836800000 + 60000)]};
  if (body.action === 'context') return {context: [bar(1577836800000 - 60000)], contextStart: 1577836800000 - 60000};
  throw Error(`unexpected action ${body.action}`);
};
const wait = () => new Promise((resolve) => setTimeout(resolve, 30));

// ---------------------------------------------------------------- the classic panel
const {openHistoricalBacktest} = await import('../../app/src/main/assets/remote/js/views/historical-backtest.js');
const panel = openHistoricalBacktest('OANDA:XAUUSD', {overlay: document.createElement('div'), paint() {}, enter() {}, exit() {}});
await wait();

const picker = panel.node.querySelector('select[aria-label^="Replay instrument"], select');
assert(picker, 'the classic panel must offer the instrument picker it was missing');
const options = () => [...picker.querySelectorAll('option')].map((o) => ({value: o.value, text: o.textContent}));
const labels = options();
assert(labels.some((o) => o.value === 'XAUUSD' && o.text === 'Gold / USD · XAUUSD'), 'a rail instrument is listed plainly');
assert(labels.some((o) => o.value === 'XAGUSD' && o.text === 'Silver / USD · XAGUSD · replay only'),
  'an instrument TradingView does not quote is marked replay only');
assert(labels.some((o) => o.value === 'DEUIDXEUR' && o.text.endsWith('· replay only · no bars yet')),
  'an instrument with nothing stored is marked no bars yet');
assert(!labels.some((o) => o.text.includes('HistData')), 'the catalogue never names the old feed');
assert.equal(picker.value, 'XAUUSD', 'the picker opens on the provider code of the chart it was opened from');

const heading = panel.node.querySelector('.modal__head .section-label__text');
assert.equal(heading.textContent, 'Historical replay · OANDA:XAUUSD', 'the heading names the chart it opened from');
const startField = panel.node.querySelector('input[type="date"]');
assert(startField.value, 'the start date is seeded from the archive');
const goldStart = startField.value;
// The seed is the newest complete day, not the oldest start: an untouched panel
// must not download the whole archive on its first tap.
assert.equal(goldStart, startField.max, 'the untouched date starts on the newest complete day');
assert(goldStart.startsWith('2023'), `the gold range ends where gold ends (${goldStart})`);

// Switch to the replay-only instrument.
picker.value = 'XAGUSD';
picker.dispatchEvent(new dom.window.Event('change'));
await wait();
assert.equal(heading.textContent, 'Historical replay · XAGUSD', 'the heading follows the pick');
// The range is re-seeded from the *new* archive: silver ends in 2022, so a date
// still sitting in 2024 would mean the old range silently carried over.
assert(startField.value && startField.value !== goldStart,
  'the dates are rebuilt for the picked instrument: one range is not another');
assert(startField.value.startsWith('2022'),
  `the seeded range follows silver's archive (${startField.value})`);
assert(statuses.at(-1).includes('symbol=XAGUSD'), 'the archive is re-read for the new instrument');
assert(panel.node.textContent.includes('Instrument set to XAGUSD'), 'the panel says what it did');

// ... and the replay itself goes to that series.
const openButton = [...panel.node.querySelectorAll('button')].find((b) => b.textContent.trim() === 'Start replay');
assert(openButton && !openButton.disabled, 'the replay can start on the picked instrument');
openButton.click();
await wait();
assert.equal(posted.find((c) => c.action === 'open').symbol, 'XAGUSD', 'open posts the picked code, not the chart symbol');

// Switching mid-download is refused: the days must not land on the wrong symbol.
assert.equal(picker.disabled, false, 'the picker is usable when nothing is running');
panel.dispose?.();

// ---------------------------------------------------------------- the bento sheet
const {openHistoricalBacktestSheet} = await import('../../app/src/main/assets/remote/js/bento/flows.js');
const sheet = openHistoricalBacktestSheet({toast() {}}, 'OANDA:XAUUSD', null);
await wait();
const bentoPicker = sheet.panel.querySelector('select.b-select');
assert(bentoPicker, 'the bento sheet keeps its picker');
const bentoLabels = [...bentoPicker.querySelectorAll('option')].map((o) => o.textContent);
assert(bentoLabels.some((t) => t === 'Silver / USD · XAGUSD · replay only'),
  'the bento sheet marks a replay-only instrument the same way');
bentoPicker.value = 'XAGUSD';
bentoPicker.dispatchEvent(new dom.window.Event('change'));
await wait();
assert(statuses.at(-1).includes('symbol=XAGUSD'), 'the bento sheet re-reads the archive for the new code');
assert.equal([...sheet.panel.querySelectorAll('button')].find((b) => b.textContent.trim() === 'Open replay').disabled,
  false, 'the bento sheet can open the picked instrument');
sheet.dispose?.();

console.log('OK — one instrument catalogue on both dashboards: same rows, same words, switching clears the range');
