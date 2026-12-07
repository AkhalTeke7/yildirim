/** DOM/payload parity tests only; no Android runtime or phone API is exercised. */
import assert from 'node:assert/strict';
import { JSDOM } from 'jsdom';
const dom = new JSDOM('<body><main></main>', { url: 'http://phone.test' });
for (const key of ['window', 'document', 'navigator', 'localStorage', 'location'])
  Object.defineProperty(globalThis, key, { value: dom.window[key], configurable: true });
const readers = [];
globalThis.FileReader = class extends window.FileReader { constructor() { super(); readers.push(this); } };
const { api } = await import('../../app/src/main/assets/remote/js/api.js');
const journal = (await import('../../app/src/main/assets/remote/js/views/journal.js')).default;
const storedImages = [
  { src: '/phone/chart-a.jpg', url: '/api/journal/images/chart-a.jpg', caption: 'one', slot: 0 },
  { src: 'https://example.test/b.jpg', url: 'https://example.test/b.jpg', caption: 'three', slot: 2 },
  { src: '/phone/legacy.jpg', url: '/api/journal/images/legacy.jpg', caption: 'legacy overflow', slot: 2 },
];
const legacy = { id: 7, pair: 'Gold / USD', journalDate: '2026-10-25', direction: 'Short', result: 'LOSS',
  strategies: ['Breakout'], pnl: '-25', note: 'existing note', tags: 'tag', images: storedImages,
  entry: '123', exit: '124', timeframe: '15m', risk: '1%', entryReason: 'preserve', exitReason: 'preserve', emotion: 'calm', mistake: 'none' };
api.get = async (path) => {
  if (path.endsWith('/trades')) return { trades: [legacy] };
  if (path.endsWith('/strategies')) return { strategies: [{ name: 'Breakout' }] };
  if (path.endsWith('/pairs')) return { pairs: ['Gold / USD', 'EUR / USD'] };
  return { trades: 1, net: -25, wins: 0, losses: 1, breakeven: 0 };
};
const requests = [];
api.post = async (path, payload) => { requests.push({ method: 'POST', path, payload }); return {}; };
api.put = async (path, payload) => { requests.push({ method: 'PUT', path, payload }); return {}; };
const root = document.querySelector('main');
const dispose = await journal({ bus: { on: () => () => {} } }, root, {});
const clickText = (node, text) => {
  const b = [...node.querySelectorAll('button')].find((b) => b.textContent.trim() === text);
  assert(b, `Missing button: ${text}`); b.click(); return b;
};
const field = (node, label) => {
  const f = [...node.querySelectorAll('.field')].find((f) => f.querySelector('.field__label')?.textContent === label);
  assert(f, `Missing field: ${label}`); return f.querySelector('input,textarea,select');
};
const type = (node, value) => { node.value = value; node.dispatchEvent(new window.Event('input')); };
const tick = () => new Promise((resolve) => setTimeout(resolve, 0));
const openNew = () => { clickText(root, 'Add trade'); return document.querySelector('.modal'); };
let editor = openNew();
assert.equal(field(editor, 'Pair').value, 'Gold / USD');
const directionHeading = [...editor.querySelectorAll('.section-label')]
  .find((node) => node.querySelector('.section-label__text')?.textContent === 'Direction');
assert(directionHeading, 'the editor has a Direction section');
assert.equal(directionHeading.nextElementSibling.querySelector('button[aria-pressed="true"]')?.textContent.trim(), 'Long',
  'a new trade defaults to Long independently of the selected journal folder');
assert([...editor.querySelectorAll('button[aria-pressed="true"]')].some((b) => b.textContent.trim() === 'OPEN'),
  'a new trade stays undecided instead of being filed as a win');
assert([...editor.querySelectorAll('button[aria-pressed="true"]')].some((b) => b.textContent === 'Breakout'));
assert.equal(editor.querySelectorAll('.journal-editor__image').length, 3);
assert.deepEqual([...editor.querySelectorAll('.journal-editor__image .section-label__text')].map((n) => n.textContent),
  ['01 — 1MIN CHART', '02 — 15MIN CHART', '03 — 1H CHART']);
// Entry, stop, exit and risk are what a chart's position tool carries, so the
// editor collects them now. Everything the Add-Trade flow never defined — emotion,
// mistake, the two reason fields, the old free-text strategy line — must stay out.
for (const label of ['Entry', 'Stop', 'Exit', 'Risk'])
  assert([...editor.querySelectorAll('.field__label')].some((n) => n.textContent === label), label);
for (const label of ['Timeframe', 'Emotion', 'Mistake', 'Entry reason', 'Exit reason', 'Strategies (comma separated)'])
  assert(![...editor.querySelectorAll('.field__label')].some((n) => n.textContent === label), label);
clickText(editor, 'Save dossier');
assert(editor.textContent.includes('text-only trades need notes'));
assert.equal(requests.length, 0);
type(field(editor, 'Notes'), '  Native-compatible note  ');
clickText(editor, 'Breakout'); clickText(editor, 'Save dossier');
assert(editor.textContent.includes('Pick at least one strategy'));
type(field(editor, 'Quick add strategy'), 'Retest');
clickText(editor, '+ Add'); await tick();
assert.equal(requests[0].path, '/api/journal/strategies');
assert(editor.querySelector('.chip--active').textContent);
type(field(editor, 'Date'), '2026-02-30'); clickText(editor, 'Save dossier');
assert(editor.textContent.includes('Enter a valid date'));
assert.equal(requests.length, 1);
type(field(editor, 'Date'), '2026-10-31');
clickText(editor, 'WIN'); // an outcome is decided only after the user chooses one
const cards = editor.querySelectorAll('.journal-editor__image');
type(field(cards[2], 'Or paste image link'), 'https://example.test/1h.png');
type(field(cards[2], 'Caption · 0/120'), 'a'.repeat(130));
clickText(editor, 'Save dossier'); await tick();
let saved = requests.at(-1).payload;
assert.equal(saved.result, 'WIN'); assert.equal(saved.direction, 'Long');
assert.deepEqual(saved.strategies, ['Retest']);
assert.equal(saved.note, 'Native-compatible note');
assert(Math.abs(saved.createdAt - Date.now()) < 5000);
assert.equal(saved.images[0].slot, 2); assert.equal(saved.images[0].caption.length, 120);
assert(!document.querySelector('.modal'));
// Three independent file slots, preserving captions and blocking saves during reads.
editor = openNew();
const fileInputs = editor.querySelectorAll('input[type="file"]');
for (let i = 0; i < 3; i++) {
  const file = new window.File(['test image bytes'], `chart-${i}.png`, { type: 'image/png' });
  Object.defineProperty(fileInputs[i], 'files', { value: [file], configurable: true });
  fileInputs[i].dispatchEvent(new window.Event('change'));
}
const completed = readers.map((r) => new Promise((resolve) => r.addEventListener('loadend', resolve, { once: true })));
clickText(editor, 'Save dossier');
assert(editor.textContent.includes('Wait for the selected images'));
await Promise.all(completed);
clickText(editor, 'Save dossier'); await tick();
saved = requests.at(-1).payload;
assert.deepEqual(saved.images.map((i) => i.slot), [0, 1, 2]);
assert(saved.images.every((i) => i.src.startsWith('data:image/png;base64,')));
assert(!('imageDataUrl' in saved));
// Editing does not clear legacy-only fields; PUT omits them and retains overflow images.
clickText(root, 'Edit'); editor = document.querySelector('.modal');
assert.equal(field(editor, 'Pair').value, legacy.pair);
assert.equal(field(editor, 'Date').value, legacy.journalDate);
assert([...editor.querySelectorAll('.chip--active')].some((b) => b.textContent === 'LOSS'));
clickText(editor, 'Save dossier'); await tick();
assert.equal(requests.at(-1).method, 'PUT'); assert.equal(requests.at(-1).path, '/api/journal/trades/7');
saved = requests.at(-1).payload;
// The editor owns these four now, so they ride along on an edit — empty when the
// legacy row had none, which is what the server's `initial?.x ?: ""` keeps.
for (const key of ['entry', 'stop', 'exit', 'risk']) assert(key in saved, key);
// Fields the Add-Trade flow never defined stay untouched on a legacy edit.
for (const key of ['timeframe', 'entryReason', 'exitReason', 'emotion', 'mistake', 'createdAt', 'externalId']) assert(!(key in saved), key);
assert.deepEqual(saved.images, storedImages.map(({ src, caption, slot }) => ({ src, caption, slot })));
assert.deepEqual(saved.strategies, legacy.strategies);
dispose();
console.log('OK — native-led web editor fields/defaults, validation, strategy creation, three uploads/captions/slots and legacy-preserving PUT payload');
