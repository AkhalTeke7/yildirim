/** Intraday durations only. Daily timestamps may not identify session close. */
export function candleIntervalMs(interval) {
  const code = String(interval || '').toUpperCase();
  // A daily bar's timestamp does not identify the exchange session close, so
  // there is no honest countdown for it. The phone's ChartTimeframe.barMs is 0
  // for 1D for exactly the same reason.
  if (/^\d+D$/.test(code)) return 0;
  const seconds = /^(\d+)S$/.exec(code);
  if (seconds && Number(seconds[1]) > 0) return Number(seconds[1]) * 1000;
  const hours = /^(\d+)H$/.exec(code);
  if (hours && Number(hours[1]) > 0) return Number(hours[1]) * 3_600_000;
  const minutes = /^(\d+)M$/.exec(code);
  if (minutes && Number(minutes[1]) > 0) return Number(minutes[1]) * 60_000;
  const plain = Number(code);
  return Number.isFinite(plain) && plain > 0 ? plain * 60_000 : 0;
}

/**
 * The phone sends the nominal bar length with every chart snapshot. Use it only
 * when it agrees with the interval string, so a stale value can never survive a
 * timeframe change in a payload that omitted the field.
 */
export function snapshotIntervalMs(snapshot) {
  const fallback = candleIntervalMs(snapshot?.interval);
  const wire = Number(snapshot?.intervalMs);
  if (snapshot?.intervalMs != null && Number.isFinite(wire) && wire >= 0 && wire === fallback) return wire;
  return fallback;
}

/** Stale/future bars are not current; do not show a misleading clock. */
export function candleCountdown(start, intervalMs, now) {
  if (![start, intervalMs, now].every(Number.isFinite) || intervalMs <= 0 || now < start) return null;
  const elapsed = now - start;
  if (elapsed >= intervalMs) return null;
  const seconds = Math.ceil((intervalMs - elapsed) / 1000);
  const h = Math.floor(seconds / 3600), m = Math.floor(seconds % 3600 / 60), s = seconds % 60;
  const pad = n => String(n).padStart(2, '0');
  return h ? `${h}:${pad(m)}:${pad(s)}` : `${pad(m)}:${pad(s)}`;
}

/**
 * Schedule a redraw when a future-dated bar becomes current, then tick the
 * countdown each second. Future bars remain clock-free until their open time;
 * expired bars need no further work.
 */
export function candleCountdownDelay(start, intervalMs, now) {
  if (![start, intervalMs, now].every(Number.isFinite) || intervalMs <= 0) return null;
  if (now < start) return Math.max(1, start - now);
  const elapsed = now - start;
  if (elapsed >= intervalMs) return null;
  return 1000 - (now % 1000);
}
