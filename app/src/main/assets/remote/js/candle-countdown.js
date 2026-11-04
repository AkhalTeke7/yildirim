/** Intraday durations only. Daily timestamps may not identify session close. */
export function candleIntervalMs(interval) {
  return ({ '1': 60000, '3': 180000, '5': 300000, '15': 900000, '30': 1800000,
    '1H': 3600000, '4H': 14400000 })[String(interval || '').toUpperCase()] || 0;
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
