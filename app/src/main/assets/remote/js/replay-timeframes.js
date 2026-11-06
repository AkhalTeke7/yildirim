/**
 * Replay choices that must agree with the phone's `ChartTimeframe` rail.
 *
 * HistData is M1 in fixed UTC−5. Second-resolution chips therefore resolve to
 * M1 (the archive has no finer bars); `1D` is 1440 minutes. The dashboard and
 * the phone use the same wire values, labels and bucket boundaries.
 */
export const MINUTE_MS = 60_000;
export const OFFSET_MS = 5 * 60 * MINUTE_MS;
export const MAX_MINUTES = 24 * 60;
export const REPLAY_LOOKBACK_MONTHS = 3;
export const REPLAY_MAX_LOOKBACK_MONTHS = 12;
export const REPLAY_SEED_BARS = 6;
export const REPLAY_CONTEXT_MAX_BARS = 5_000;
export const REPLAY_STEP_MS = 80;
export const REPLAY_SPEEDS = [1, 2, 5, 10, 20, 60, 120];
export const SUPPORTED_MINUTES = [1, 2, 3, 5, 10, 15, 30, 45, 60, 120, 180, 240, 300, MAX_MINUTES];

/** Wire value -> minutes of one replay candle. */
export const INTERVAL_MINUTES = {
  '1S': 1, '5S': 1, '10S': 1,
  '1': 1, '2': 2, '3': 3, '5': 5, '10': 10, '15': 15, '30': 30,
  '45M': 45, '1H': 60, '2H': 120, '3H': 180, '4H': 240, '5H': 300,
  '1D': MAX_MINUTES,
};

const MINUTES_INTERVAL = {
  1: '1', 2: '2', 3: '3', 5: '5', 10: '10', 15: '15', 30: '30',
  45: '45M', 60: '1H', 120: '2H', 180: '3H', 240: '4H', 300: '5H',
  [MAX_MINUTES]: '1D',
};

const INTERVAL_LABELS = {
  '1S': '1S', '5S': '5S', '10S': '10S',
  '1': '1M', '2': '2M', '3': '3M', '5': '5M', '10': '10M', '15': '15M', '30': '30M',
  '45M': '45M', '1H': '1H', '2H': '2H', '3H': '3H', '4H': '4H', '5H': '5H',
  '1D': '1D',
};

export function normalizeMinutes(minutes) {
  const value = Number(minutes);
  return SUPPORTED_MINUTES.includes(value) ? value : 1;
}

export function minutesForInterval(value) {
  return normalizeMinutes(INTERVAL_MINUTES[String(value)] ?? 1);
}

export function intervalForMinutes(minutes) {
  return MINUTES_INTERVAL[normalizeMinutes(minutes)] || '1';
}

export function labelForMinutes(minutes) {
  return INTERVAL_LABELS[intervalForMinutes(minutes)] || '1M';
}

export function clampLookbackMonths(months) {
  const value = Math.round(Number(months));
  if (!Number.isFinite(value)) return REPLAY_LOOKBACK_MONTHS;
  return Math.min(REPLAY_MAX_LOOKBACK_MONTHS, Math.max(1, value));
}

/** Fixed UTC−5 bucket, without DST. */
export function bucketStart(time, minutes) {
  const span = normalizeMinutes(minutes) * MINUTE_MS;
  return Math.floor((time - OFFSET_MS) / span) * span + OFFSET_MS;
}

export function bucketEnd(time, minutes) {
  return bucketStart(time, minutes) + normalizeMinutes(minutes) * MINUTE_MS;
}

export function nextSpeed(speed) {
  const index = REPLAY_SPEEDS.indexOf(speed);
  return REPLAY_SPEEDS[(index + 1) % REPLAY_SPEEDS.length];
}
