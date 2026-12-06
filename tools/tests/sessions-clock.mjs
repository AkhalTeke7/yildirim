/**
 * The sessions clock's hand, and the marks a tapped session leaves.
 *
 * Three complaints from the screen:
 *
 *  1. the hand was a 38–52 stub with a 3-unit dot on its tip — it floated
 *     between the second and third session ring and read as a speck on the
 *     dial, not as a clock hand telling you where "now" is;
 *  2. tapping a session card drew a white inset rectangle on the tile;
 *  3. the hand was the tile's own ink, so it never read as the reference's red
 *     hand against the violet dial.
 *
 * The hand is now a rose needle from the dial's hub (20) out to 72, where the
 * rings run 46 / 56 / 66 / 76 with a 7-unit stroke, tipped with a solid
 * arrowhead whose point reaches 80 — past the outer ring's edge at 79.5, short
 * of the hour numerals at 84. `check-sessions-clock.py` holds the stylesheet and
 * the phone's mirror to the same geometry and runs this file.
 *
 * npm install --no-save --package-lock=false jsdom@24
 */
import assert from 'node:assert/strict';
import {JSDOM} from 'jsdom';

const dom = new JSDOM('<!doctype html><html><body></body></html>', {url: 'http://phone.test'});
for (const key of ['window', 'document', 'Node', 'HTMLElement', 'Element', 'SVGElement',
  'Event', 'MutationObserver', 'localStorage', 'location', 'navigator', 'NodeFilter']) {
  Object.defineProperty(globalThis, key, {value: dom.window[key], configurable: true});
}
globalThis.requestAnimationFrame = (fn) => setTimeout(fn, 0);
globalThis.cancelAnimationFrame = clearTimeout;
globalThis.ResizeObserver = class { observe() {} unobserve() {} disconnect() {} };
window.matchMedia = () => ({matches: false, addEventListener() {}, removeEventListener() {}});

const {radialClock} = await import('../../app/src/main/assets/remote/js/bento/kit.js');

const sessions = [
  {id: 'syd', city: 'Sydney', opensAt: '00:30', closesAt: '09:30', segments: [{start: 30, end: 570}]},
  {id: 'tyo', city: 'Tokyo', opensAt: '03:30', closesAt: '12:30', segments: [{start: 210, end: 750}]},
  {id: 'ldn', city: 'London', opensAt: '11:30', closesAt: '20:30', segments: [{start: 690, end: 1230}]},
  {id: 'nyc', city: 'New York', opensAt: '16:30', closesAt: '01:30', segments: [{start: 990, end: 1440}, {start: 0, end: 90}]},
];
const clock = radialClock(sessions, '18:23');

const CENTER = 100;
const RINGS = [76, 66, 56, 46];   // outermost first, as drawn
const STROKE = 7;
const num = (node, name) => Number(node.getAttribute(name));
const radiusAt = (node, xName, yName) =>
  Math.hypot(num(node, xName) - CENTER, num(node, yName) - CENTER);

// ------------------------------------------------------------------- the hand
const needle = clock.querySelector('.b-clock__hand');
const halo = clock.querySelector('.b-clock__hand-halo');
const head = clock.querySelector('.b-clock__hand-tip');
assert(needle && halo && head, 'the dial draws a needle, its halo and an arrowhead');

const start = radiusAt(needle, 'x1', 'y1');
const end = radiusAt(needle, 'x2', 'y2');
assert.equal(start, radiusAt(halo, 'x1', 'y1'), 'the halo rides the needle');
assert.equal(end, radiusAt(halo, 'x2', 'y2'));
assert(end > start, 'the needle points outwards');

const inner = Math.min(...RINGS) - STROKE / 2;
const outer = Math.max(...RINGS) + STROKE / 2;
// The shaft leaves the hub, not the middle of the band: a hand that starts at the
// centre is what reads as a clock hand, and the old mid-band stub read as a speck.
assert(Math.abs(start - 20) <= 0.5, `the shaft starts at the dial's hub (${start})`);
assert(Math.abs(end - 72) <= 0.5, `and runs out to 72, where the arrowhead takes over (${end})`);
assert(start < inner && end > inner, 'it crosses the innermost ring instead of floating inside it');
assert(end < outer, 'the shaft itself stops short of the outer rim');

// The head is one solid triangle on the shaft's own ray: its point reaches past
// the outer ring's edge and stops short of the hour numerals at 84.
const coords = (head.getAttribute('d').match(/-?\d+(?:\.\d+)?/g) || []).map(Number);
assert.equal(coords.length, 6, 'the arrowhead is one triangle');
const radii = [0, 1, 2].map((i) => Math.hypot(coords[i * 2] - CENTER, coords[i * 2 + 1] - CENTER));
const point = Math.max(...radii);
assert(Math.abs(point - 80) <= 0.5, `the point aims from 80 (${point})`);
assert(point > outer, 'past the outer ring’s outer edge, so it aims at the hour');
assert(point < 84, 'and never under the hour numerals, which sit at 84');
assert(Math.max(radii[1], radii[2]) < end, 'the head straddles the shaft it tips');
assert(Math.abs(radii[1] - radii[2]) < 0.5, 'symmetrically');

// 18:23 is three quarters of the way round from 00 at the top, which is left.
assert(Number(needle.getAttribute('x2')) < CENTER, 'the 18:23 tip points left of centre');
assert(Number(needle.getAttribute('y2')) < CENTER, 'and tips just below the horizontal, as 23 past the hour should');
assert(Number(needle.getAttribute('y2')) > CENTER - 12, 'close to it, because it is only 23 minutes past');

// A hand at 00:00 must not hide under the numerals that sit at the four points.
const midnightDial = radialClock(sessions, '00:00');
const midnight = midnightDial.querySelector('.b-clock__hand');
assert.equal(Math.round(Number(midnight.getAttribute('y1'))), 80, 'a midnight needle leaves the hub above the centre');
assert.equal(Math.round(Number(midnight.getAttribute('y2'))), 28, 'and its shaft stops below the "00" label');
const midnightPoint = Math.max(...(midnightDial.querySelector('.b-clock__hand-tip').getAttribute('d')
  .match(/-?\d+(?:\.\d+)?/g) || []).map(Number).filter((_, i) => i % 2 === 1).map((y) => CENTER - y));
assert.equal(Math.round(midnightPoint), 80, 'only the arrowhead reaches up towards it');
assert(midnightPoint < 84 - 3, 'leaving the label clear');

// --------------------------------------------------------------- the dial
const arcs = [...clock.querySelectorAll('.b-session-arc')];
assert.equal(arcs.length, 5, 'one arc per session segment, midnight tails included');
assert.deepEqual(arcs.map((arc) => arc.getAttribute('data-session-index')), ['0', '1', '2', '3', '3'],
  'each arc still belongs to its session');
assert([...clock.querySelectorAll('.b-session-arc')].every((arc) => arc.getAttribute('role') === 'button'),
  'and stays tappable');
assert.equal(clock.querySelectorAll('.b-clock__hand').length, 1, 'exactly one hand');

console.log('OK — the sessions clock points with a needle across the ring band, not a speck, '
  + 'and every session keeps its arcs');

// The city title and state get separate lines, so a longer city name cannot
// squeeze the badge down to its decorative dot (e.g. New York on a phone).
const {api} = await import('../../app/src/main/assets/remote/js/api.js');
api.get = async () => ({clock:'18:23', sessions:sessions.map(s => ({...s, open:s.id === 'nyc'}))});
const {default: sessionsView} = await import('../../app/src/main/assets/remote/js/bento/views/sessions.js');
const page = await sessionsView({});
try {
  const cards = [...page.node.querySelectorAll('.b-session-card')];
  const badges = cards.map(card => card.querySelector(':scope > .b-session-status'));
  assert.deepEqual(badges.map(b => b.textContent), ['Closed','Closed','Closed','Open']);
  cards[0].click();
  assert.deepEqual(badges.map(b => b.classList.contains('is-open')), [false,false,false,true]);
} finally { page.dispose(); }
