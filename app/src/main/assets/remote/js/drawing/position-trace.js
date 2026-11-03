/** Infer the first entry touch from the currently loaded OHLC bars.
 * Intrabar order is unavailable; an overlapping start bar is only approximate. */
export function positionTrace(bars, startTime, entry, intervalMs) {
  if (!Array.isArray(bars) || !bars.length || !Number.isFinite(startTime) || !Number.isFinite(entry) || !Number.isFinite(intervalMs) || intervalMs <= 0) return null;
  const last = bars.at(-1);
  if (!Number.isFinite(last?.t) || !Number.isFinite(last?.c) || startTime >= last.t + intervalMs) return null;
  for (const bar of bars) {
    if (!Number.isFinite(bar.t) || bar.t + intervalMs <= startTime || !Number.isFinite(bar.h) || !Number.isFinite(bar.l)) continue;
    if (bar.l <= entry && entry <= bar.h) {
      const touchTime = Math.max(startTime, bar.t);
      return { touchTime, priceTime: Math.max(last.t, touchTime), price: last.c };
    }
  }
  return null;
}
