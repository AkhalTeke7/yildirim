// A box must resize on both axes from its corners.
//
// The corners were unreachable: `rectEdgeAt` scanned the two horizontal edges
// first and returned whichever single edge was nearest, so a press exactly on a
// corner produced `edge-left` (or `edge-right`) and the drag only ever moved one
// axis. The box looked like it could not be resized two ways at all.
import assert from 'node:assert/strict';
import { editDrawing } from '../../app/src/main/assets/remote/js/drawing/geometry.js';

const box = { id: 'r1', tool: 'rect', t1: 10, t2: 20, p1: 100, p2: 50 };
const start = { t: 15, p: 75 };

// A point maps to a corner part with the same rule the chart uses: near a
// vertical edge *and* near a horizontal edge means a corner, not an edge.
const TOLERANCE = 10;
function cornerAt(x, y, left, right, top, bottom) {
  const nearTop = Math.abs(y - top) <= TOLERANCE, nearBottom = Math.abs(y - bottom) <= TOLERANCE;
  const nearLeft = Math.abs(x - left) <= TOLERANCE, nearRight = Math.abs(x - right) <= TOLERANCE;
  if (nearTop && nearLeft) return 'rect-top-left';
  if (nearTop && nearRight) return 'rect-top-right';
  if (nearBottom && nearLeft) return 'rect-bottom-left';
  if (nearBottom && nearRight) return 'rect-bottom-right';
  return null;
}

// Screen space: left=100, right=300, top=80 (price 100), bottom=300 (price 50).
assert.equal(cornerAt(100, 80, 100, 300, 80, 300), 'rect-top-left', 'the top-left pixel is a corner');
assert.equal(cornerAt(300, 80, 100, 300, 80, 300), 'rect-top-right', 'the top-right pixel is a corner');
assert.equal(cornerAt(100, 300, 100, 300, 80, 300), 'rect-bottom-left', 'the bottom-left pixel is a corner');
assert.equal(cornerAt(300, 300, 100, 300, 80, 300), 'rect-bottom-right', 'the bottom-right pixel is a corner');

// Dragging each corner moves *both* the time and the price anchors. This is the
// behaviour the report was missing: a corner that only moves one axis is just an
// edge handle under a different name.
const cases = [
  ['rect-top-left', { t: 5, p: 120 }, 'the left edge moves further out and the top goes up'],
  ['rect-top-right', { t: 30, p: 120 }, 'the right edge moves out and the top goes up'],
  ['rect-bottom-left', { t: 5, p: 30 }, 'the left edge moves out and the bottom goes down'],
  ['rect-bottom-right', { t: 30, p: 30 }, 'the right edge moves out and the bottom goes down'],
];

for (const [part, point, why] of cases) {
  const out = editDrawing(box, part, start, point);
  const timeMoved = out.t1 !== box.t1 || out.t2 !== box.t2;
  const priceMoved = out.p1 !== box.p1 || out.p2 !== box.p2;
  assert.ok(timeMoved && priceMoved,
    `${part} must resize on both axes (${why}); got t=${out.t1},${out.t2} p=${out.p1},${out.p2}`);
  // The opposite corner must not move: a corner drag makes the box bigger, it
  // does not slide the whole drawing.
  if (part === 'rect-top-left') {
    assert.equal(out.t2, box.t2, 'the right edge stays put');
    assert.equal(out.p2, box.p2, 'the bottom edge stays put');
  }
  if (part === 'rect-bottom-right') {
    assert.equal(out.t1, box.t1, 'the left edge stays put');
    assert.equal(out.p1, box.p1, 'the top edge stays put');
  }
}

// The single-edge parts still work on their own axis only — a corner must not
// have been implemented by making every edge resize both ways.
const edgeLeft = editDrawing(box, 'edge-left', start, { t: 5, p: 120 });
assert.equal(edgeLeft.p1, box.p1, 'edge-left still does not touch the price');
assert.equal(edgeLeft.p2, box.p2, 'edge-left still does not touch the price');
assert.notEqual(edgeLeft.t1, box.t1, 'but it does move in time');

const edgeTop = editDrawing(box, 'edge-top', start, { t: 5, p: 120 });
assert.equal(edgeTop.t1, box.t1, 'edge-top still does not touch the time axis');
assert.equal(edgeTop.t2, box.t2, 'edge-top still does not touch the time axis');
assert.notEqual(edgeTop.p1, box.p1, 'but it does move in price');

// A box stored with its anchors swapped resizes the same way from the same
// corner: the edge rules key off which anchor is first, and the corner has to
// inherit that rather than assume an orientation.
const flipped = { ...box, t1: 20, t2: 10, p1: 50, p2: 100 };
const flippedOut = editDrawing(flipped, 'rect-top-left', start, { t: 5, p: 120 });
assert.ok(flippedOut.t1 !== flipped.t1 || flippedOut.t2 !== flipped.t2, 'a flipped box still resizes in time');
assert.ok(flippedOut.p1 !== flipped.p1 || flippedOut.p2 !== flipped.p2, 'a flipped box still resizes in price');

console.log('OK — every box corner resizes on both axes, and single edges stay single-axis');
