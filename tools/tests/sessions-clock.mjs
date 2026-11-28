/**
 * The sessions clock's hand, and the marks a tapped session leaves.
 *
 * Two complaints from the screen:
 *
 *  1. the hand was a 38–52 stub with a 3-unit dot on its tip — it floated
 *     between the second and third session ring and read as a speck on the
 *     dial, not as a clock hand telling you where "now" is;
 *  2. tapping a session card drew a white inset rectangle on the tile.
 *
 * The hand is now a needle across the whole band of rings (43 → 79, where the
 * rings run 46 / 56 / 66 / 76 with a 7-unit stroke), with a soft halo and a bead
 * on the outer rim. `check-sessions-clock.py` holds the stylesheet and the
 * phone's mirror to the same geometry and runs this file.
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
const bead = clock.querySelector('.b-clock__hand-tip');
assert(needle && halo && bead, 'the dial draws a needle, its halo and a tip bead');

const start = radiusAt(needle, 'x1', 'y1');
const end = radiusAt(needle, 'x2', 'y2');
assert.equal(start, radiusAt(halo, 'x1', 'y1'), 'the halo rides the needle');
assert.equal(end, radiusAt(halo, 'x2', 'y2'));
assert(end > start, 'the needle points outwards');

const inner = Math.min(...RINGS) - STROKE / 2;
const outer = Math.max(...RINGS) + STROKE / 2;
assert(Math.abs(start - inner) <= 1,
  `the needle starts on the innermost ring's inner edge (${start} vs ${inner})`);
// The tip stops at the outer ring's outer edge: the bead caps the needle on the
// rim instead of poking out into the ring of hour numerals.
assert(Math.abs(end - outer) <= 1, `and ends on the outer rim (${end} vs ${outer})`);
assert.equal(Math.round(end - start), 36, 'it spans the band as one stroke, not a stub between two rings');

const beadRadius = radiusAt(bead, 'cx', 'cy');
assert(Math.abs(beadRadius - end) < 0.5, 'the bead sits on the needle’s tip');

// 18:23 is three quarters of the way round from 00 at the top, which is left.
assert(Number(needle.getAttribute('x2')) < CENTER, 'the 18:23 tip points left of centre');
assert(Number(needle.getAttribute('y2')) < CENTER, 'and tips just below the horizontal, as 23 past the hour should');
assert(Number(needle.getAttribute('y2')) > CENTER - 12, 'close to it, because it is only 23 minutes past');

// A hand at 00:00 must not hide under the numerals that sit at the four points.
const midnight = radialClock(sessions, '00:00').querySelector('.b-clock__hand');
assert.equal(Math.round(Number(midnight.getAttribute('y1'))), 57, 'a midnight needle starts above the centre');
assert.equal(Math.round(Number(midnight.getAttribute('y2'))), 21, 'and stops below the "00" label');
assert(Number(midnight.getAttribute('y2')) > 10 + 3, 'leaving the label clear');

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
