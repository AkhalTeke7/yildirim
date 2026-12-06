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
const {lastCompleteDay} = await import('../../app/src/main/assets/remote/js/replay-timeframes.js');

// The phone's catalogue: one instrument the live rail quotes, one it does not, and
// one nobody has downloaded yet.
const CATALOGUE = [
  {code: 'XAUUSD', label: 'Gold / USD', kind: 'metal', liveSymbol: 'OANDA:XAUUSD', available: true, first: 1577836800000},
  {code: 'XAGUSD', label: 'Silver / USD', kind: 'metal', liveSymbol: null, available: true, first: 1577836800000},
  {code: 'DEUIDXEUR', label: 'Germany 40', kind: 'index', liveSymbol: null, available: false, first: null},
];
const statuses = [];
// Each archive ends on its own day, so a seeded date betrays which instrument's
// history the panel is looking at. A download widens it, as the real route does.
const stored = {
  XAUUSD: {first: Date.UTC(2020, 0, 1), last: Date.UTC(2024, 0, 2)},
  XAGUSD: {first: Date.UTC(2020, 0, 1), last: Date.UTC(2022, 5, 15)},
  DEUIDXEUR: {first: 0, last: 0},
};
api.get = async (path) => {
  if (path.includes('/history/instruments')) return {instruments: CATALOGUE};
  if (path.includes('/progress')) return {active: false, message: null};
  statuses.push(path);
  const code = decodeURIComponent((path.match(/symbol=([^&]*)/) || [])[1] || 'XAUUSD');
  const {first, last} = stored[code] || stored.XAUUSD;
  return {symbol: code, available: code !== 'DEUIDXEUR', differentFeed: false,
    first, last, label: code, since: '2003-05-05', months: []};
};
const posted = [];
const bar = (t) => ({t, o: 100, h: 101, l: 99, c: 100, v: 0});
api.post = async (_path, body) => {
  posted.push(structuredClone(body));
  if (body.action === 'download') {
    // A fetched month widens the stored range for that symbol.
    const year = Number(body.period.slice(0, 4));
    const month = Number(body.period.slice(4, 6)) - 1;
    const box = stored[body.symbol] || (stored[body.symbol] = {first: 0, last: 0});
    const start = Date.UTC(year, month, 1);
    const end = Date.UTC(year, month + 1, 0, 23, 59);
    box.first = box.first ? Math.min(box.first, start) : start;
    box.last = Math.max(box.last, end);
    return {imported: 20, missing: []};
  }
  if (body.action === 'cancel') return {ok: true, cancelled: true};
  if (body.action === 'open') {
    const start = Date.parse(`${body.date}T${body.time}:00-05:00`);
    const {first, last} = stored[body.symbol];
    if (start < first || start > last) return {found:false, reason:'no-data-for-date'};
    return {found:true, candles:[bar(start)], start, end:last, context:[], contextStart:start};
  }
  if (body.action === 'next') return {found: true, gap: false, candles: [bar(1577836800000 + 60000)]};
  if (body.action === 'context') return {context: [bar(1577836800000 - 60000)], contextStart: 1577836800000 - 60000};
  throw Error(`unexpected action ${body.action}`);
};
const wait = () => new Promise((resolve) => setTimeout(resolve, 30));
async function waitFor(test, ms = 2000) {
  const until = Date.now() + ms;
  while (Date.now() < until) {
    if (test()) return;
    await wait();
  }
  assert.fail('timed out waiting for the panel');
}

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
// The window is the provider's whole archive, not the phone's cache — the bounds
// the bento sheet and both phone prompts use. A cache-bounded picker trapped a
// one-year store in that year, so Download could only answer "Nothing new".
assert.equal(startField.min, '2003-05-05', "the provider's first day floors the window");
assert.equal(startField.max, lastCompleteDay(), 'the newest complete day caps it');
// The seed is the newest *replayable* start: the day before the archive's reserved
// day. The oldest start made a first Download tap ask for the whole archive, and
// the newest complete day is the reserved day itself, which Start must refuse.
assert.equal(goldStart, '2023-12-31', `gold seeds its newest replayable start (${goldStart})`);
assert(panel.node.textContent.includes('Saved history through 2024-01-01'),
  'the range note names the stored range, as the bento sheet does');
// The end follows the start, so a fresh prompt offers one day of session — not
// every month between the archive's last bar and yesterday, which Start would
// download before opening a session the server clamps to the reserved day anyway
// (and `open` and `next` would then post different end boundaries).
const endField = [...panel.node.querySelectorAll('input[type="date"]')][1];
assert.equal(endField.value, goldStart, 'the seeded end is the seeded start: one day');

// Switch to the replay-only instrument.
picker.value = 'XAGUSD';
picker.dispatchEvent(new dom.window.Event('change'));
await wait();
assert.equal(heading.textContent, 'Historical replay · XAGUSD', 'the heading follows the pick');
// The range is re-seeded from the *new* archive: silver ends in 2022, so a date
// still sitting in 2024 would mean the old range silently carried over.
assert(startField.value && startField.value !== goldStart,
  'the dates are rebuilt for the picked instrument: one range is not another');
assert.equal(startField.value, '2022-06-13',
  `the seeded start follows silver's archive (${startField.value})`);
assert(panel.node.textContent.includes('Saved history through 2022-06-14'),
  'the range note follows the picked archive');
assert.equal(endField.value, '2022-06-13', 'the seeded end follows the picked archive too');
assert(statuses.at(-1).includes('symbol=XAGUSD'), 'the archive is re-read for the new instrument');
assert(panel.node.textContent.includes('Instrument set to XAGUSD'), 'the panel says what it did');

// ... and the replay itself goes to that series. A date the phone has never
// stored is replayable too: after a local miss Start downloads the session
// first, then opens — the bento sheet's behaviour, and the phone's
// `openWithArchive`. One click covers both, because a started replay hands the
// prompt over and its button is spent.
const openButton = [...panel.node.querySelectorAll('button')].find((b) => b.textContent.trim() === 'Start replay');
assert(openButton && !openButton.disabled, 'the replay can start on the picked instrument');
startField.value = '2010-05-05';
endField.value = '2010-06-05';
posted.length = 0;
openButton.click();
await waitFor(() => posted.filter((c) => c.action === 'open').length === 2);
assert.deepEqual(posted.filter((c) => c.action === 'download').map((c) => c.period),
  ['201005', '201006'],
  'Start fetches only the chosen months, in order');
const started = posted.find((c) => c.action === 'open');
assert.equal(started.symbol, 'XAGUSD', 'open posts the picked code, not the chart symbol');
assert.equal(started.date, '2010-05-05',
  'the replay then opens on the date that was picked, not on a stored one');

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
