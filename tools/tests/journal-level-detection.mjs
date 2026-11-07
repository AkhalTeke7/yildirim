// A plan read off the chart must say what it is: a target, a stop, and a
// direction — in the language the trader actually writes in.
//
// Reported: the journal "still cannot tell TP from stop, and counts everything as
// a win". Three separate faults produced that:
//
//   1. The level keywords were English-only. A note is the trader's own text, and
//      `حد سود` / `حد ضرر` matched nothing, so a chart of labelled lines filed no
//      TP and no SL at all.
//   2. With no entry, the direction compared the target against the *lower* of
//      target and stop — which is just the stop whenever the target is above it.
//      That answered "long" for every such setup, including a short, whose stop
//      is drawn on top. Every level-only plan came out Long.
//   3. A plan's reward was written into the P&L column as a positive percent, so
//      anything deriving a result from the P&L sign called it a win.
//
// (1) and (2) are checked here on the browser parser; the phone's `tradePlan` is
// asserted to agree by `journal-level-keywords.py`, and (3) there too.
import assert from 'node:assert/strict';
import { detectTradePlan } from '../../app/src/main/assets/remote/js/drawing/geometry.js';

const line = (id, price, note) => ({ id, tool: 'h', t1: 1, p1: price, t2: 1, p2: price, note });

// ------------------------------------------------- 1. Persian and English labels
{
  const english = detectTradePlan([line('a', 4170, 'TP 4170'), line('b', 4140, 'SL 4140')]);
  assert.equal(english.target, 4170, 'an English TP line is read as the target');
  assert.equal(english.stop, 4140, 'and an English SL line as the stop');

  // The same two levels, labelled the way this trader labels them.
  const persian = detectTradePlan([line('a', 4170, 'حد سود 4170'), line('b', 4140, 'حد ضرر 4140')]);
  assert.ok(persian, 'a Persian-labelled chart is detected at all');
  assert.equal(persian.target, 4170, 'حد سود is the target');
  assert.equal(persian.stop, 4140, 'حد ضرر is the stop');

  const bare = detectTradePlan([line('a', 4170, 'سود'), line('b', 4140, 'ضرر')]);
  assert.equal(bare.target, 4170, 'the bare words work too');
  assert.equal(bare.stop, 4140);

  // Spacing and separators a human treats as the same label.
  for (const note of ['TP: 4170', 'TP=4170', 'tp4170', 'Take profit 4170', '4170 TP']) {
    const plan = detectTradePlan([line('a', 4170, note), line('b', 4140, 'SL')]);
    assert.equal(plan.target, 4170, `"${note}" is a target label`);
  }
}

// --------------------------------------------- 2. direction follows the levels
{
  // A long: target above, stop below.
  const long = detectTradePlan([line('a', 4170, 'TP'), line('b', 4140, 'SL')]);
  assert.equal(long.direction, 'Long', 'a target above the stop is a long');

  // A short: the stop is drawn on top, the target underneath. This is the case
  // that always answered Long.
  const short = detectTradePlan([line('a', 4140, 'TP'), line('b', 4170, 'SL')]);
  assert.equal(short.direction, 'Short', 'a target below the stop is a short');

  // With an entry named, that is the reference, in both directions.
  const longEntry = detectTradePlan([line('a', 4170, 'TP'), line('b', 4140, 'SL'), line('c', 4152, 'entry')]);
  assert.equal(longEntry.direction, 'Long', 'a target above the entry is a long');
  assert.equal(longEntry.entry, 4152, 'and the entry is picked up');

  const shortEntry = detectTradePlan([line('a', 4140, 'TP'), line('b', 4170, 'SL'), line('c', 4152, 'entry')]);
  assert.equal(shortEntry.direction, 'Short', 'a target below the entry is a short');

  // Persian, same setup as the failing case.
  const persianShort = detectTradePlan([line('a', 4140, 'حد سود'), line('b', 4170, 'حد ضرر')]);
  assert.equal(persianShort.direction, 'Short', 'the Persian short reads as a short');
}

// ---------------------------------------------- 3. no false positives introduced
{
  assert.equal(detectTradePlan([line('a', 4170, 'support'), line('b', 4140, 'resistance')]), null,
    'chart jargon is not a level label');
  assert.equal(detectTradePlan([line('a', 4152, 're-entry fee')]), null,
    '`re-entry` is not an entry level');
  assert.equal(detectTradePlan([line('a', 4152, 'requirement')]), null,
    '`requirement` does not contain a `re` match');
}

// ------------------------------------- 4. a position tool still wins, and is whole
{
  const position = { id: 'p', tool: 'long', t1: 1, p1: 100, t2: 2, p2: 110, stopPrice: 95 };
  const plan = detectTradePlan([position, line('x', 4170, 'TP')]);
  assert.equal(plan.source, 'position', 'a position tool beats labelled lines');
  assert.equal(plan.entry, 100);
  assert.equal(plan.target, 110);
  assert.equal(plan.stop, 95);
  assert.equal(plan.riskReward, 2, 'R:R is reward over risk');
}

console.log('OK — TP and stop are read in Persian and English, and direction follows the levels');
