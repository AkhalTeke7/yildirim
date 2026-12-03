import { isPosition } from './geometry.js';

/**
 * One position box as the journal stores it: the box's own levels plus what the
 * candles already decided for it.
 *
 * A box the price never reached (or one drawn without a stop) has no trace, and
 * a trace whose R cannot be read is not a decided box either: both stay open.
 */
function boxOf(drawing, trace) {
  const entry = Number(drawing?.p1);
  const target = Number(drawing?.p2);
  const stop = Number(drawing?.stopPrice);
  const closed = !!trace && trace.closed === true && Number.isFinite(trace.rMultiple);
  return {
    id: drawing?.id,
    t1: Number(drawing?.t1),
    t2: Number(drawing?.t2),
    entry: Number.isFinite(entry) ? entry : null,
    target: Number.isFinite(target) ? target : null,
    stop: Number.isFinite(stop) ? stop : null,
    // The stop is the reliable hint for the side, as it is for a hand-typed row.
    long: stop < entry,
    filled: !!trace,
    closed,
    outcome: closed ? trace.outcome : 'open',
    rMultiple: closed ? trace.rMultiple : null,
    price: closed && Number.isFinite(trace.price) ? trace.price : null,
    priceTime: closed && Number.isFinite(trace.priceTime) ? trace.priceTime : null,
  };
}

// Multiple boxes are one journal result in R, assuming the same risk unit.
// The entry is only decided once every box is closed: while one is still open —
// or was never filled — the result stays open. What the closed boxes already
// earned rides along as `rMultiple` instead of being thrown away, so a stopped
// box is not lost behind a sibling that is still running.
export function journalPositionVerdict(drawings, verdicts) {
  const positions = drawings.filter((d) => isPosition(d.tool));
  if (positions.length <= 1) return positions.length ? verdicts[positions[0].id] || null : null;
  const boxes = positions.map((d) => boxOf(d, verdicts[d.id]));
  const closed = boxes.filter((box) => box.closed);
  const total = closed.reduce((sum, box) => sum + box.rMultiple, 0);
  const realised = closed.length ? (Math.abs(total) < 1e-9 ? 0 : total) : null;
  const allClosed = closed.length === boxes.length;
  return {
    closed: allClosed,
    outcome: allClosed ? 'combined' : closed.length ? 'partial' : 'open',
    rMultiple: realised,
    price: null,
    combined: true,
    boxes,
    closedCount: closed.length,
    openCount: boxes.length - closed.length,
  };
}
