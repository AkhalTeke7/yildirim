import assert from 'node:assert/strict';
import {
  finiteNumber, formatPartialPnl, formatRealisedPnl, journalPnl, partialPnl, realisedPnl, tradeOutcome,
} from '../../app/src/main/assets/remote/js/journal-values.js';

assert.equal(journalPnl({ pnlValue: -2.5, pnl: '-2.5%' }), -2.5);
assert.equal(journalPnl({ pnlValue: null, pnl: '1:2' }), null, 'the phone explicitly rejected a risk ratio');
assert.equal(journalPnl({ pnl: '1:2' }), null, 'a legacy ratio is not parsed as a profit');
assert.equal(journalPnl({ pnl: '-۲٫۵٪' }), -2.5);
assert.equal(journalPnl({ pnl: '١٬٢٣٤.٥%' }), 1234.5);
assert.equal(journalPnl({ pnl: '7abc' }), null);
assert.equal(journalPnl({ pnl: '' }), null);
assert.equal(finiteNumber(null), null);
assert.equal(finiteNumber(' '), null);
assert.equal(finiteNumber(0), 0);
assert.equal(tradeOutcome({ result: 'break even' }), 'BE');
assert.equal(realisedPnl({ outcome: 'OPEN', pnlValue: 100 }), null);
assert.equal(realisedPnl({ outcome: 'ANALYSIS', pnlValue: 100 }), null);
assert.equal(formatRealisedPnl({ outcome: 'WIN', pnlValue: 2.5 }), '+2.50%');
assert.equal(formatRealisedPnl({ outcome: 'LOSS', pnlValue: -2 }), '-2.00%');
assert.equal(formatRealisedPnl({ outcome: 'WIN', pnlValue: null }), '—');
// A partly closed group of position boxes: what the closed ones earned, beside an
// entry that is still OPEN. Never a figure for a decided row, a single box or a
// group with nothing closed.
const boxes = [
  { closed: true, outcome: 'stop', rMultiple: -1 },
  { closed: false, outcome: 'open', rMultiple: null },
];
assert.deepEqual(partialPnl({ outcome: 'OPEN', boxes }), { closed: 1, total: 2, rMultiple: -1 });
assert.equal(formatPartialPnl({ outcome: 'OPEN', boxes }), '-1.00% · 1/2 boxes');
assert.equal(
  partialPnl({ outcome: 'OPEN', boxes: [{ closed: true, rMultiple: 2 }, { closed: true, rMultiple: -2 }] }),
  null,
  'two closed boxes are the whole group, not a partial one',
);
assert.equal(formatPartialPnl({ outcome: 'OPEN', boxes: [{ closed: true, rMultiple: 2 }, { closed: true, rMultiple: -2 }] }), null);
assert.equal(formatPartialPnl({ outcome: 'OPEN', boxes: [{ closed: true, rMultiple: -1 }] }), null, 'one box is not a group');
assert.equal(formatPartialPnl({ outcome: 'OPEN', boxes: [{ closed: false }, { closed: false }] }), null, 'nothing closed, nothing earned');
assert.equal(formatPartialPnl({ outcome: 'OPEN' }), null);
assert.equal(formatPartialPnl({ outcome: 'LOSS', boxes }), null, 'a decided row is the trader\'s record');
assert.equal(
  formatPartialPnl({ outcome: 'OPEN', boxes: [{ closed: true, rMultiple: 1.5 }, { closed: true, rMultiple: 'x' }, { closed: false }] }),
  '+1.50% · 1/3 boxes',
  'a box whose R cannot be read is not a closed box',
);
assert.equal(
  formatPartialPnl({ outcome: 'OPEN', boxes: [{ closed: true, rMultiple: null }, { closed: false }] }),
  null,
  'a null R is not a breakeven box',
);
console.log('OK — validated P&L, localised digits, decided-only journal results and partly closed groups');
