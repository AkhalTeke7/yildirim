/** npm install --no-save --package-lock=false jsdom@24
 * node tools/tests/menu-mark.mjs
 *
 * The menu is the supplied seal, drawn by the kit itself: a 64-unit, 240-point,
 * four-fold-symmetric sixteen-lobed seal in `--accent` with three `--on-accent`
 * bars on top — two full and one shorter. No badge behind it, and the drawing is
 * the same at every size a menu button asks for.
 */
import assert from 'node:assert/strict';
import { JSDOM } from 'jsdom';

const dom = new JSDOM('<!doctype html><html><body></body></html>', { url: 'http://phone.test' });
for (const key of ['window', 'document', 'navigator']) {
  Object.defineProperty(globalThis, key, { value: dom.window[key], configurable: true });
}

const { icon, menuMark } = await import('../../app/src/main/assets/remote/js/bento/icons.js');

const mark = icon('menu', 28);
document.body.append(mark);
assert.equal(mark.getAttribute('viewBox'), '0 0 64 64', 'the mark keeps the artwork’s own 64-unit box');
assert.equal(mark.getAttribute('class'), 'b-menu-mark');
assert.equal(mark.getAttribute('width'), '28');
assert.equal(mark.getAttribute('height'), '28');

const [seal, bars] = mark.children;
assert.equal(mark.children.length, 2, 'the seal and the bars — no badge drawn behind them');
assert.equal(seal.getAttribute('fill'), 'var(--accent)', 'the seal takes the palette’s accent, not a fixed hex');
assert.equal(seal.getAttribute('stroke'), null, 'the seal is a silhouette, not an outline');
assert.equal(bars.getAttribute('fill'), 'none');
assert.equal(bars.getAttribute('stroke'), 'var(--on-accent)', 'the bars take the ink that is legible on the accent');
assert.equal(bars.getAttribute('stroke-width'), '5', 'the supplied five-unit weight on the 64 box');
assert.equal(bars.getAttribute('stroke-linecap'), 'round');
assert.equal(bars.getAttribute('d'), 'M20 23h24M20 32h24M20 41h15');

// The supplied icon's bars, not three equal lines: the third stops short.
const lengths = [...bars.getAttribute('d').matchAll(/h(\d+)/g)].map((match) => Number(match[1]));
assert.deepEqual(lengths, [24, 24, 15], 'the third bar is shorter, as drawn');

// The seal: 240 points on the 64 box, four-fold symmetric, never pinching in.
const points = [...seal.getAttribute('d').matchAll(/([ML])\s*([\d.]+)\s+([\d.]+)/g)]
  .map(([, command, x, y]) => ({ command, x: Number(x), y: Number(y) }));
assert.equal(points.length, 240, 'the seal is the supplied 240-point outline');
assert.equal(points[0].command, 'M');
assert.ok(points.slice(1).every((point) => point.command === 'L'), 'one closed polygon, no sub-paths');
const radii = points.map(({ x, y }) => Math.hypot(x - 32, y - 32));
assert.ok(Math.min(...radii) > 24 && Math.max(...radii) < 31, 'the seal stays inside its box');
const keys = new Set(points.map(({ x, y }) => `${x.toFixed(2)},${y.toFixed(2)}`));
for (const { x, y } of points) {
  for (const [mx, my] of [[y, x], [64 - x, y], [x, 64 - y]]) {
    assert.ok(keys.has(`${mx.toFixed(2)},${my.toFixed(2)}`), `the seal lost its four-fold symmetry at ${x},${y}`);
  }
}

// Name, not size, is the switch: every menu button gets this drawing.
for (const size of [18, 20, 22, 28, 32]) {
  const other = icon('menu', size);
  assert.equal(other.getAttribute('viewBox'), '0 0 64 64');
  assert.equal(other.getAttribute('width'), String(size));
  assert.equal(other.children.length, 2);
}
assert.equal(menuMark(26).getAttribute('width'), '26');

// A line glyph is untouched — this is a menu-only exception, not a new global.
const close = icon('close', 20);
assert.notEqual(close.getAttribute('viewBox'), '0 0 64 64');
assert.equal(close.querySelector('.b-menu-mark'), null);

console.log('OK — the menu is the seal: accent fill, three ink bars, the same drawing at every size');
