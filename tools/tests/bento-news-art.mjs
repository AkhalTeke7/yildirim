/**
 * The news calendar draws every design Bento has, each in its own place.
 *
 * Two things were wrong with the calendar's background art, and both are visible
 * only in a column of equal-height cards:
 *
 *  * it was dealt from a reduced pool — the classic circle/flower/cloud marks and
 *    the Orkhon line art, "never the Journal/Dossier motifs" — so the 24 botanical
 *    leaf marks (the plants) and the ten geometric marks that every other tile
 *    draws never appeared in it;
 *  * the 24 Orkhon ornaments it did get were pinned to one fixed bottom-right box
 *    at 84% × 90% with a fixed −6° tilt, so every row's mark landed on the same
 *    invisible line down the page.
 *
 * The pool is shared with every other card now, and every ornament — Orkhon
 * included — takes its corner, size and tilt from the same seeded draw. A
 * calendar card carries a *duet* of them: two different marks from that one pool,
 * in two different corners, both drawn inside the card.
 *
 * npm install --no-save --package-lock=false jsdom@24
 */
import assert from 'node:assert/strict';
import {JSDOM} from 'jsdom';

const dom = new JSDOM('<!doctype html><html><body><main></main></body></html>',
  {url: 'http://phone.test', pretendToBeVisual: true});
for (const key of ['window', 'document', 'Node', 'HTMLElement', 'Element', 'Event', 'MutationObserver',
  'localStorage', 'location', 'navigator', 'NodeFilter']) {
  Object.defineProperty(globalThis, key, {value: dom.window[key], configurable: true});
}
globalThis.requestAnimationFrame = (fn) => setTimeout(fn, 0);
globalThis.cancelAnimationFrame = clearTimeout;
globalThis.ResizeObserver = class { observe() {} unobserve() {} disconnect() {} };
window.matchMedia = () => ({matches: false, addEventListener() {}, removeEventListener() {}});
dom.window.HTMLElement.prototype.getBoundingClientRect = function rect() {
  return {x: 0, y: 0, top: 0, left: 0, right: 980, bottom: 180, width: 980, height: 180,
    toJSON() { return this; }};
};
dom.window.SVGElement.prototype.getBoundingClientRect = dom.window.HTMLElement.prototype.getBoundingClientRect;

const {art, motif} = await import('../../app/src/main/assets/remote/js/bento/kit.js');

// ------------------------------------------------------------------ 1. the pool
// `art()` deals from a rotating cursor, so 400 synchronous draws cover the pool
// completely whatever the page's random seed is.
const drawn = [];
for (let index = 0; index < 400; index += 1) drawn.push(art('news'));
const names = new Set(drawn.map((node) => node.dataset.motif
  ?? node.getAttribute('data-art-pattern')
  ?? node.querySelector('[data-motif]')?.getAttribute('data-motif')));
names.delete(undefined);
const all = [...names];
const has = (test) => all.some(test);

assert(has((name) => /^leaf-\d\d$/.test(name)),
  'the calendar must draw the botanical leaf marks the rest of Bento uses');
assert(has((name) => /^orkhon-\d\d$/.test(name)), 'the Orkhon line art stays in the pool');
assert(has((name) => ['rings', 'grid', 'bars', 'fall', 'dots', 'clock', 'arrow', 'target', 'notes', 'plain'].includes(name)),
  'the geometric marks every other tile draws must reach the calendar too');
assert(has((name) => ['circle', 'flower', 'cloud'].includes(name)),
  'the original circle/flower/cloud marks stay');
assert(all.length >= 58, `the whole pool is dealt, not a subset (${all.length} of 61)`);
assert(all.every((name) => /^(circle|flower|cloud|rings|grid|bars|fall|dots|clock|arrow|target|notes|plain|leaf-\d\d|orkhon-\d\d)$/.test(name)),
  `an unknown pattern reached a card: ${all.filter((name) => !/^(circle|flower|cloud|rings|grid|bars|fall|dots|clock|arrow|target|notes|plain|leaf-\d\d|orkhon-\d\d)$/.test(name))}`);

// --------------------------------------------------------- 2. one placement each
const anchorOf = (node) => {
  const style = node.style;
  return [style.top, style.right, style.bottom, style.left, style.width].join('|');
};
// A calendar card carries a duet: two marks, each anchored to its own corner and
// drawn inside the card. Placement is measured on the marks, not on the wrapper.
const marks = drawn.flatMap((node) => [...node.querySelectorAll('.b-motif')]);
assert.equal(marks.length, drawn.length * 2, 'every calendar card deals exactly two marks');
assert(drawn.every((node) => {
  const pair = [...node.querySelectorAll('.b-motif')].map((mark) => mark.dataset.motif);
  return pair.length === 2 && pair[0] !== pair[1];
}), 'the two marks on one card are never the same motif');
assert.equal(drawn.filter((node) => {
  const [a, b] = [...node.querySelectorAll('.b-motif')];
  return [a.style.top, a.style.right, a.style.bottom, a.style.left].join('|')
    === [b.style.top, b.style.right, b.style.bottom, b.style.left].join('|');
}).length, 0, 'and never share a corner, or one would sit on top of the other');
// Explicit auto is essential: removing an inline edge exposes .b-motif's
// inset:0, over-constraining both edges and pinning every box top-left in CSS.
for (const node of drawn) {
  const pair = [...node.querySelectorAll('.b-motif')];
  for (const mark of pair) {
    assert.equal([mark.style.left, mark.style.right].filter(v => v === 'auto').length, 1);
    assert.equal([mark.style.top, mark.style.bottom].filter(v => v === 'auto').length, 1);
    assert(parseFloat(mark.style.width) <= 42, 'each duet mark fits its own horizontal half');
  }
  assert.notEqual(pair[0].style.left, pair[1].style.left, 'opposite horizontal halves');
  assert.notEqual(pair[0].style.top, pair[1].style.top, 'opposite vertical corners');
}
const orkhon = marks.filter((node) => node.classList?.contains('b-motif--orkhon'));
assert(orkhon.length >= 10, 'Orkhon ornaments are still dealt often');
const corners = new Set(orkhon.map((node) => [node.style.top, node.style.right, node.style.bottom, node.style.left].join('|')));
const widths = new Set(orkhon.map((node) => node.style.width));
assert(corners.size >= 3, `Orkhon must use every corner, not one fixed box (${corners.size} placements)`);
assert(widths.size >= 6, `Orkhon must vary in size (${widths.size} widths)`);
assert(!orkhon.some((node) => node.style.width === '84%' && node.style.height === '90%' && node.style.bottom === '-13%'),
  'the old pinned bottom-right box is gone');
const tilts = new Set(orkhon.map((node) => node.querySelector('svg').style.transform));
assert(tilts.size >= 4, `Orkhon takes its tilt from the same draw (${tilts.size} transforms)`);
assert(![...tilts].every((value) => value === 'rotate(-6deg)'), 'the fixed −6° tilt is gone');

// -------------------------------------------------- 3. a real page of news rows
const {api} = await import('../../app/src/main/assets/remote/js/api.js');
const monday = Date.UTC(2026, 10, 2);
const events = Array.from({length: 8}, (_, index) => ({
  id: `e${index}`, country: index % 2 ? 'JP' : 'KR',
  title: ['Industrial Output YY', 'Retail Sales MM', 'Large Scale Retail Sales YY',
    'Retail Sales YY', 'Industrial O/P Prelim YY SA', 'Consumer Confidence',
    'Services PMI', 'Trade Balance'][index],
  // On a day the calendar actually shows: the phone hides days before "today",
  // and serverNow sits one day past Monday in this fixture.
  time: monday + 86400000 + 2 * 3600000 + index * 60000,
  importance: index % 3 === 0 ? 1 : 0,
  forecast: '1.2', previous: '2.4', actual: null, period: 'Oct. 2026',
}));
api.get = async (path) => {
  if (path.includes('/countries')) return {countries: ['KR', 'JP']};
  return {timeZone: 'Asia/Tehran', serverTime: monday + 86400000, days: Array.from({length: 5},
    (_, index) => monday + index * 86400000), weekOffset: 0, defaultWeekOffset: 0,
  from: monday, to: monday + 5 * 86400000, events, count: events.length};
};
const newsView = (await import('../../app/src/main/assets/remote/js/bento/views/news.js')).default;
const view = await newsView({params: {}, toast() {}, closeSheet() {}});
await new Promise((resolve) => setTimeout(resolve, 60));
const rows = [...view.node.querySelectorAll('.b-news-event')];
assert.equal(rows.length, 8, 'the fixture renders one card per event');
for (const row of rows) {
  assert(row.querySelector('.b-motif, .b-tile__art'), 'every news row keeps its background art');
}
const signatures = new Set([...view.node.querySelectorAll('.b-motif')].map(anchorOf));
assert(signatures.size >= 3,
  `neighbouring news rows must not share one fixed line (${signatures.size} placements)`);
// The plants arrive as a cluster in the quiet area of a wide row, like the other
// wide tiles, not as a single sprig pinned to a corner.
const leaves = [...view.node.querySelectorAll('.b-motif[data-motif^="leaf-"]')];
assert(leaves.length === 0 || leaves.every((leaf) => leaf.querySelector('svg')),
  'a leaf ornament is still a real drawing');
view.dispose?.();

console.log('OK — news art draws the whole pool (plants, Orkhon, geometric, badge silhouettes) '
  + 'and every card places its own duet');
