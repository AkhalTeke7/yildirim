import assert from 'node:assert/strict';
import { journalPositionVerdict } from '../../app/src/main/assets/remote/js/drawing/journal-position-result.js';
const drawings = [
  { id: 'a', tool: 'long', t1: 1, t2: 2, p1: 100, p2: 110, stopPrice: 90 },
  { id: 'b', tool: 'short', t1: 3, t2: 4, p1: 100, p2: 90, stopPrice: 110 },
];
const win = { closed: true, outcome: 'target', rMultiple: 2, price: 102, priceTime: 5 };
const loss = { closed: true, outcome: 'stop', rMultiple: -1, price: 101, priceTime: 6 };
const running = { closed: false, outcome: 'open', rMultiple: 0.4, price: 99, priceTime: 7 };
const combined = journalPositionVerdict(drawings, { a: win, b: loss });
assert.equal(combined.rMultiple, 1);
assert.equal(combined.outcome, 'combined');
assert.equal(combined.price, null);
assert.equal(combined.closedCount, 2);
assert.equal(combined.openCount, 0);

// A stopped box beside one that is still running: the entry stays open, and the
// stop is not lost — the closed box's R rides along and the box list says which.
const partial = journalPositionVerdict(drawings, { a: loss, b: running });
assert.equal(partial.closed, false, 'the group is not decided while a box runs');
assert.equal(partial.outcome, 'partial');
assert.equal(partial.rMultiple, -1, 'the closed box keeps its −1R');
assert.equal(partial.closedCount, 1);
assert.equal(partial.openCount, 1);
assert.deepEqual(partial.boxes.map((box) => [box.id, box.closed, box.outcome, box.rMultiple]),
  [['a', true, 'stop', -1], ['b', false, 'open', null]]);
assert.deepEqual(partial.boxes.map((box) => [box.entry, box.target, box.stop, box.long]),
  [[100, 110, 90, true], [100, 90, 110, false]]);

// A box the price never reached (no verdict at all) is not filled, and does not
// throw away what its sibling already earned either.
const unfilled = journalPositionVerdict(drawings, { a: loss });
assert.equal(unfilled.closed, false);
assert.equal(unfilled.outcome, 'partial');
assert.equal(unfilled.rMultiple, -1);
assert.equal(unfilled.boxes[1].filled, false);

// Nothing closed yet is the plain open group.
const open = journalPositionVerdict(drawings, { a: running, b: running });
assert.equal(open.closed, false);
assert.equal(open.outcome, 'open');
assert.equal(open.rMultiple, null);

// A closed trace whose R cannot be read is not a decided box.
const unreadable = journalPositionVerdict(drawings, { a: { ...win, rMultiple: null }, b: loss });
assert.equal(unreadable.closed, false);
assert.equal(unreadable.rMultiple, -1);

assert.equal(journalPositionVerdict(drawings, { a: win }).closed, false);
assert.equal(journalPositionVerdict(drawings, { a: win, b: { closed: false, rMultiple: -1 } }).closed, false);
assert.equal(journalPositionVerdict(drawings, { a: { ...win, rMultiple: 1 }, b: loss }).rMultiple, 0);
assert.equal(journalPositionVerdict([drawings[0]], { a: win }), win);
assert.equal(journalPositionVerdict([], {}), null);
console.log('OK — combined R, partial group, breakeven, open and single position');
