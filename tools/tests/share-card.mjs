/** DOM/canvas-command tests. This is not an actual PNG rasterization test. */
import assert from 'node:assert/strict';
import { readFile } from 'node:fs/promises';
import { JSDOM } from 'jsdom';
const dom = new JSDOM('<body></body>', { url: 'http://phone.test' });
for (const key of ['window', 'document', 'navigator', 'localStorage', 'location'])
  Object.defineProperty(globalThis, key, { value: dom.window[key], configurable: true });
const presets = JSON.parse(await readFile(new URL('../../app/src/main/assets/remote/share-presets.json', import.meta.url)));
const calls = [], texts = [], urls = [], downloads = [];
// A tiny server: the manifest is JSON, everything else is image bytes.
globalThis.fetch = async (url) => {
  calls.push(String(url));
  if (String(url) === '/share-presets.json') return { ok: true, json: async () => presets };
  // A third-party image host that sends no CORS headers: the browser cannot read it.
  if (String(url).startsWith('https://')) throw new Error('no CORS headers');
  return { ok: true, blob: async () => new window.Blob(['fixture bytes'], { type: 'image/png' }) };
};
globalThis.Image = class {
  constructor() { this.naturalWidth = 640; this.naturalHeight = 640; }
  set src(value) { urls.push(value); queueMicrotask(() => (value.includes('broken') ? this.onerror() : this.onload())); }
};
const drawing = new Proxy({
  measureText: (text) => ({ width: String(text).length * 8 }),
  fillText: (text) => texts.push(String(text)),
  strokeText: (text) => texts.push(String(text)),
  createLinearGradient: () => ({ addColorStop() {} }),
  // Tainted-canvas path: the card must survive without pixel access.
  getImageData: () => { throw new Error('not readable'); },
}, { get: (obj, key) => obj[key] ?? (() => {}), set: (obj, key, value) => { obj[key] = value; return true; } });
dom.window.HTMLCanvasElement.prototype.getContext = () => drawing;
dom.window.HTMLCanvasElement.prototype.toBlob = function (fn, type) { fn(new window.Blob(['test only'], { type })); };
dom.window.HTMLAnchorElement.prototype.click = function () { downloads.push(this.download); };
URL.createObjectURL = () => `blob:fixture-${downloads.length}`;
URL.revokeObjectURL = () => {};
globalThis.File = window.File;
const { CARD_THEMES, drawShareCard, openShareCard, shareCardModel, wrapLines } = await import('../../app/src/main/assets/remote/js/share-card.js');

const trade = {
  id: 19, pair: 'GOLD / USD', journalDate: '2026-11-01', outcome: 'LOSS', direction: 'Short',
  pnlValue: -37.5, pnl: '-37.5', tags: 'london, retest', strategies: ['BOS retest', 'Supply zone'],
  note: 'A real note', images: [{ src: '/phone/chart.png', url: '/api/journal/images/chart.png', caption: 'My chart', slot: 1 }],
};
const unchanged = JSON.stringify(trade);

// ---------------------------------------------------------------- the model
assert.deepEqual(shareCardModel(trade, { timeframe: '15m' }), {
  date: '2026-11-01',
  pair: 'GOLD / USD',
  setup: 'BOS retest · Supply zone · 15m',
  result: 'LOSS',
  direction: 'SHORT',
  amount: '-37.50',
  pnlText: '-37.50 %',
  meta: [
    { label: 'STRATEGIES', value: 'BOS retest · Supply zone' },
    { label: 'TAGS', value: 'london, retest' },
  ],
  comment: 'A real note',
  chartLabel: '15m',
  name: '',
});
// Only journal fields are printed: no entry/exit row unless the trade really has them.
assert.deepEqual(shareCardModel({ ...trade, tags: '', entry: '3990', exit: '4015' }).meta.map((cell) => cell.label), ['STRATEGIES', 'ENTRY', 'EXIT']);
assert.deepEqual(shareCardModel({ pair: 'EUR / USD' }).meta, [], 'A bare trade prints no empty cells');
assert.equal(shareCardModel({ pair: 'EUR / USD' }).pnlText, '—', 'Do not fabricate a missing PnL');
assert.equal(shareCardModel({ pair: 'EUR / USD', pnl: '+12' }).pnlText, '+12.00 %');
assert.equal(shareCardModel({ pair: 'EUR / USD', pnl: '-8' }).result, 'LOSS');
assert.equal(shareCardModel({ pair: 'EUR / USD', pnl: '0' }).result, 'BE');
for (const outcome of ['OPEN', 'ANALYSIS']) {
  const plan = shareCardModel({ outcome, pnlValue: 100, pnl: '+100%', entry: '1', target: '2' });
  assert.equal(plan.result, outcome, 'a plan never changes into a realised win');
  assert.equal(plan.pnlText, '—', 'a projected P&L is not shared as a realised result');
  assert.deepEqual(plan.meta.map((cell) => cell.label), ['ENTRY', 'TARGET']);
}
assert.equal(shareCardModel({ outcome: 'WIN', pnlValue: null, pnl: '1:2' }).pnlText, '—');
assert.equal(shareCardModel({ pair: 'EUR / USD', direction: 'Long' }).direction, 'LONG');
assert.equal(shareCardModel({ note: '  spaced   out  ' }).comment, 'spaced out');
assert.equal(wrapLines((text) => text.length, 'one two three four five six', 10, 2).length, 2);

// -------------------------------------------------------------- the drawing
function draw(options = {}, card = trade) {
  texts.length = 0;
  const canvas = drawShareCard(document.createElement('canvas'), card, options);
  assert.equal(canvas.width, 1200);
  assert.equal(canvas.height, 934);
  return texts.join('');
}

const drawn = draw();
for (const expected of ['YILDIRIM / JOURNAL', '2026-11-01', 'GOLD / USD', 'BOS retest · Supply zone', 'LOSS', 'SHORT', 'REALIZED PNL', '-37.50 %', 'STRATEGIES', 'london, retest', 'NOTES', 'A real note', 'TRADE DOSSIER']) {
  assert(drawn.includes(expected), `Card should print ${expected}`);
}
assert(!drawn.includes('JOURNAL CHART'), 'the caption strip is gone: the plate carries the chart alone');
assert(draw({ name: 'Trader' }).includes('Trader'));
assert(!draw({ name: 'Trader' }).includes('TRADE DOSSIER'), 'The footer shows the name instead of the label');
assert(!draw({ chartLabel: 'برقرار' }).includes('برقرار'), 'the strip caption is no longer printed');
// The trader chooses which journal blocks the card prints; the rest stay.
assert(!draw({ sections: { notes: false } }).includes('A real note'), 'Notes off hides the note block');
assert(draw({ sections: { notes: false } }).includes('STRATEGIES'), 'Notes off leaves the other blocks');
assert(!draw({ sections: { strategies: false } }).includes('STRATEGIES'), 'Strategies off hides its cell');
assert(!draw({ sections: { strategies: false } }).includes('BOS retest · Supply zone'), 'Strategies off leaves the setup line to the timeframe');
assert(!draw({ sections: { tags: false } }).includes('london, retest'), 'Tags off hides its cell');
assert(!draw({ sections: { levels: false } }).includes('ENTRY'), 'Levels off hides entry/stop/exit');
assert(draw({ sections: { strategies: false, tags: false, levels: false, notes: false } }).includes('REALIZED PNL'), 'the result and PnL are the card itself');
assert(draw({}, { pair: 'EUR / USD', note: '' }).includes('NO CHART ATTACHED'));
assert(!draw({}, { pair: 'EUR / USD', note: '' }).includes('NOTES'), 'Empty notes hide the block');
assert(draw({}, { pair: 'EUR / USD', journalDate: '' }).startsWith('YILDIRIM / JOURNAL'), 'Missing date hides just the date');

// --------------------------------------------------------------- the dialog
const dialog = await openShareCard(trade);
assert(dialog.node.querySelector('canvas'));
assert.equal(dialog.node.querySelectorAll('.share-card-characters .share-card-photo').length, 11);
assert(dialog.node.querySelector('.share-card-characters').classList.contains('share-card-photos'), 'The artwork is a swipe row');
assert.equal(dialog.node.querySelectorAll('.share-card-charts .share-card-photo').length, 2, 'No chart + the one journal chart');
// One chip per paper stock. The chart has no fit switch any more: it fills its
// panel, because the letterboxed version left two black shoulders on the card.
const chips = [...dialog.node.querySelectorAll('.share-card-themes .chip')];
assert.deepEqual(chips.map((chip) => chip.textContent), Object.values(CARD_THEMES).map((t) => t.label));
assert.equal(chips.length, 4, 'Four printed stocks — no black one');
assert.equal(chips[0].getAttribute('aria-pressed'), 'true', 'The card starts on ink');
assert(!dialog.node.textContent.includes('Fill panel'), 'The fill-panel switch is gone');
assert(dialog.node.textContent.includes('Card stock'));
assert(!dialog.node.textContent.toLowerCase().includes('background'), 'No full-card background picker');
assert.equal(dialog.node.querySelectorAll('input[type="file"]').length, 0, 'No raw file picker in the dialog');
assert(calls.includes('/images/share/characters/supplied-26.png'), 'The bundled artwork is fetched');
assert(urls.filter((url) => url.startsWith('blob:')).length >= 2, 'Both images are drawn from blob URLs, so the canvas is never tainted');
assert.deepEqual(calls.filter((url) => url.startsWith('/api/') && !url.includes('/images/')), [], 'No API mutation needed for sharing');
assert(calls.includes('/api/journal/images/chart.png?token='), 'Image bytes are fetched so the canvas is never tainted');
const button = (text) => [...dialog.node.querySelectorAll('button')].find((b) => b.textContent === text);
const tick = () => new Promise((resolve) => setTimeout(resolve, 0));
assert(!button('Share PNG').disabled, 'The card is complete without a name');
const themeChip = (label) => [...dialog.node.querySelectorAll('.share-card-themes .chip')]
  .find((chip) => chip.textContent === label);
// The black stock is gone: the user's artwork is black and a black card ate it.
assert.equal(themeChip('Night ledger'), undefined, 'no black stock is offered');
assert.equal(dialog.node.querySelectorAll('.share-card-themes .chip').length, 4, 'four paper stocks');
themeChip('Oxblood').click(); await tick();
assert(themeChip('Oxblood').getAttribute('aria-pressed'), 'A stock can be chosen');
assert(themeChip('Oxblood').classList.contains('chip--active'));
assert.equal(themeChip('Ink on cream').getAttribute('aria-pressed'), 'false', 'Only one stock at a time');
button('Levi').click(); await tick();
assert(calls.includes('/images/share/characters/supplied-anime.png'), 'The Levi artwork is on the card');
button('No artwork').click(); await tick();
assert(!button('Share PNG').disabled);
document.querySelector('.modal input:not([type="file"])').value = 'Trader';
document.querySelector('.modal input:not([type="file"])').dispatchEvent(new window.Event('input'));
await tick();
button('Save PNG').click(); await tick(); assert.equal(downloads.at(-1), 'trade-19.png');
button('Share PNG').click(); await tick(); assert.equal(downloads.length, 2, 'Local HTTP falls back to PNG download');
let shared = null;
Object.defineProperty(navigator, 'canShare', { value: () => true, configurable: true });
Object.defineProperty(navigator, 'share', { value: async (payload) => { shared = payload; }, configurable: true });
button('Share PNG').click(); await tick(); assert.equal(shared.files[0].type, 'image/png');
assert.equal(JSON.stringify(trade), unchanged);
dialog.close(); assert(!document.querySelector('.modal-backdrop'));
// A chart that lives on someone else's server used to be drawn straight onto the
// card, which tainted the canvas and made "Save PNG" refuse with "This external image
// cannot be exported". The phone now fetches the link and answers a PNG, so the card
// is drawn from blob bytes and stays exportable.
const external = {
  ...trade,
  images: [{ src: 'https://cdn.example.com/chart.png', url: 'https://cdn.example.com/chart.png', caption: 'Shared chart', slot: 0 }],
};
calls.length = 0;
const relayDialog = await openShareCard(external);
const relayed = calls.find((url) => url.startsWith('/api/journal/image?url='));
assert(relayed, 'a third-party chart is relayed through the phone');
assert(relayed.includes(encodeURIComponent('https://cdn.example.com/chart.png')), 'the link is passed along encoded');
assert(!relayDialog.node.querySelector('.share-card-error')?.textContent, 'the card is drawn, not rejected');
const relaySave = [...relayDialog.node.querySelectorAll('button')].find((b) => b.textContent === 'Save PNG');
assert(relaySave && !relaySave.disabled, 'the card with a relayed chart is still exportable');
relaySave.click(); await tick();
assert.equal(downloads.at(-1), 'trade-19.png', 'and the PNG is produced');
relayDialog.close();

console.log('OK — journal-only fields, notes block, 1200×934 drawing, one swipe artwork catalog, four paper stocks (no black), the relayed chart and PNG export');
