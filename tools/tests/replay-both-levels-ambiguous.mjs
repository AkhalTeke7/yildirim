// A candle that covers both the stop and the target has no knowable order.
//
// Report: the journal showed a trade as stop *and* take-profit while still open.
// Two separate faults fed that. One was in filing (an open entry was given the
// target as its exit — see journal-open-entry-levels.py). The other is here: a
// single bar whose range spans both levels can only be booked one way, and the
// replay used to book the stop and say nothing, so a coin flip read as a clean,
// definite loss.
import assert from 'node:assert/strict';
import { openHistoryTrade, advanceHistoryTrade } from '../../app/src/main/assets/remote/js/historical-simulation.js';

// A long from 100 with a stop 10 below and a target 10 above.
const long = () => openHistoryTrade('LONG', { t: 1, c: 100 }, 1, 90, 110, 0, 0);

// The low reaches the stop and the high reaches the target inside one candle.
{
  const { trade } = advanceHistoryTrade(long(), { t: 2, o: 100, h: 115, l: 85, c: 105 });
  assert.ok(trade, 'the trade closes inside that candle');
  assert.equal(trade.reason, 'STOP', 'the worst case is booked, not the win');
  assert.equal(trade.ambiguous, true, 'and it is marked as an unknowable order');
}

// One level only: nothing is ambiguous, and the right level is reported.
{
  const target = advanceHistoryTrade(long(), { t: 2, o: 100, h: 115, l: 95, c: 105 }).trade;
  assert.equal(target.reason, 'TARGET', 'a candle that only reaches the target is a target');
  assert.equal(target.ambiguous, false, 'and it is not flagged');

  const stop = advanceHistoryTrade(long(), { t: 2, o: 100, h: 105, l: 85, c: 95 }).trade;
  assert.equal(stop.reason, 'STOP', 'a candle that only reaches the stop is a stop');
  assert.equal(stop.ambiguous, false, 'and it is not flagged either');
}

// Gapping straight through the stop books the open, and that is not ambiguous:
// the price never traded at the target on the way down.
{
  const { trade } = advanceHistoryTrade(long(), { t: 2, o: 88, h: 95, l: 85, c: 90 });
  assert.equal(trade.reason, 'STOP');
  assert.equal(trade.exitPrice, 88, 'a gap through the stop fills at the open');
  assert.equal(trade.ambiguous, false, 'a gap down cannot have hit the target first');
}

// A short mirrors it: up to the stop, down to the target.
{
  const short = openHistoryTrade('SHORT', { t: 1, c: 100 }, 1, 110, 90, 0, 0);
  const { trade } = advanceHistoryTrade(short, { t: 2, o: 100, h: 115, l: 85, c: 95 });
  assert.equal(trade.reason, 'STOP', 'the short is stopped out too');
  assert.equal(trade.ambiguous, true, 'and flagged the same way');
}

// An unflagged close must still carry the field, so callers can read it without
// a null check on every trade — only the ambiguous path used to set it.
{
  const plain = advanceHistoryTrade(long(), { t: 2, o: 100, h: 115, l: 95, c: 105 }).trade;
  assert.equal(typeof plain.ambiguous, 'boolean', 'ambiguous is always a boolean');
}

console.log('OK — a candle covering both levels is booked as a stop and marked ambiguous');
