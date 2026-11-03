/** Infer entry and the first stop/target touch from loaded OHLC bars.
 * Intrabar ordering (including touches before a start inside a bar) is unknown. */
export function positionTrace(bars, startTime, entry, target, stop, intervalMs) {
  if (!Array.isArray(bars) || !bars.length || ![startTime, entry, target, stop, intervalMs].every(Number.isFinite) || intervalMs <= 0 ||
      !((stop < entry && entry < target) || (target < entry && entry < stop))) return null;
  const last = bars.at(-1);
  if (!Number.isFinite(last?.t) || !Number.isFinite(last?.c) || startTime >= last.t + intervalMs) return null;
  const long = target > entry;
  let touchTime = null;
  for (const bar of bars) {
    if (!Number.isFinite(bar.t) || bar.t + intervalMs <= startTime || !Number.isFinite(bar.h) || !Number.isFinite(bar.l) || bar.h < bar.l) continue;
    if (touchTime == null) {
      if (!(bar.l <= entry && entry <= bar.h)) continue;
      touchTime = Math.max(startTime, bar.t);
    }
    // OHLC cannot order intrabar events. If both are reached, conservatively
    // assume the stop first; the entry bar is approximate for the same reason.
    const stopHit = long ? bar.l <= stop : bar.h >= stop;
    const targetHit = long ? bar.h >= target : bar.l <= target;
    if (stopHit || targetHit) return { touchTime, priceTime: Math.max(touchTime, bar.t), price: stopHit ? stop : target, closed: true };
  }
  return touchTime == null ? null : { touchTime, priceTime: Math.max(last.t, touchTime), price: last.c, closed: false };
}
