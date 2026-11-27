import { isPosition } from './geometry.js';

// Multiple boxes are one journal result in R, assuming the same risk unit.
// An unfilled or open box must not be silently counted as a closed result.
export function journalPositionVerdict(drawings, verdicts) {
  const positions = drawings.filter((d) => isPosition(d.tool));
  if (positions.length <= 1) return positions.length ? verdicts[positions[0].id] || null : null;
  const traces = positions.map((d) => verdicts[d.id]);
  if (traces.some((v) => !v || !v.closed || !Number.isFinite(v.rMultiple))) {
    return { closed: false, outcome: 'open', rMultiple: null, price: null, combined: true };
  }
  const total = traces.reduce((sum, v) => sum + v.rMultiple, 0);
  const rMultiple = Math.abs(total) < 1e-9 ? 0 : total;
  return { closed: true, outcome: 'combined', rMultiple, price: null, combined: true };
}
