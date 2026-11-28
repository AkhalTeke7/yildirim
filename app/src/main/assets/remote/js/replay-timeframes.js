/**
 * Replay choices that must agree with the phone's `ChartTimeframe` rail.
 *
 * Dukascopy is M1 in fixed UTC−5. Second-resolution chips therefore resolve to
 * M1 (the archive has no finer bars); `1D` is 1440 minutes. The dashboard and
 * the phone use the same wire values, labels and bucket boundaries.
 */
export const MINUTE_MS = 60_000;
export const OFFSET_MS = 5 * 60 * MINUTE_MS;
export const MAX_MINUTES = 24 * 60;
export const REPLAY_LOOKBACK_MONTHS = 1;
export const REPLAY_MAX_LOOKBACK_MONTHS = 12;
export const REPLAY_SEED_BARS = 6;
export const REPLAY_CONTEXT_MAX_BARS = 5_000;
/**
 * One Play tick every second, on both surfaces.
 *
 * 80 ms meant twelve candles a second at 1×: the panel repainted twelve times a
 * second, so a tap on Pause (or on any control) could land between two repaints
 * and be swallowed, and a "1×" replay of M1 history ran at 750× wall time.
 * Speed multiplies the candles *per tick*, not the tick rate.
 */
export const REPLAY_STEP_MS = 1000;
export const REPLAY_SPEEDS = [1, 2, 5, 10, 20, 60, 120];

/**
 * The one sentence that describes what Download range does.
 *
 * Written once because it is shown on four surfaces — the classic and bento
 * panels of both the phone and the dashboard. The two Kotlin prompts carry the
 * same words literally; `check-replay-download-parity.py` compares them.
 */
export const DOWNLOAD_SENTENCE = 'Downloading fetches exactly the months between the start and end dates — no more. Stopping keeps completed days.';

/**
 * The day the provider has finished publishing: the previous UTC day.
 *
 * Dukascopy writes one file per finished day, so today's is still growing. This
 * mirrors `DukascopyProtocol.lastCompleteDay()`; the download range and the
 * phone's default prompt date both come from it, so neither surface can ask for
 * a day the feed does not have yet.
 */
export const DAY_MS = 86_400_000;
export function lastCompleteDay(now = Date.now()) {
  return new Date(now - DAY_MS).toISOString().slice(0, 10);
}

/**
 * Month labels (`YYYYMM`) covering `[fromDay, toDay]` inclusive, oldest first.
 *
 * One provider month is the download unit on every surface (the phone's
 * `YearMonth` sequence, the dashboard's request list): a month file list is what
 * the catalogue counts, so a partial month would make "is it downloaded?" lie.
 * A range that begins and ends inside one month is therefore one label, and a
 * reversed or unparsable range is empty rather than a guess.
 */
export function rangeMonths(fromDay, toDay) {
  const from = Date.parse(`${fromDay}T00:00:00Z`);
  const to = Date.parse(`${toDay || fromDay}T00:00:00Z`);
  if (!Number.isFinite(from) || !Number.isFinite(to) || to < from) return [];
  const out = [];
  const first = new Date(from);
  const last = new Date(to);
  // Iterating on the first of the month avoids the 31st-of-February overflow
  // that `setUTCMonth` alone would silently turn into March.
  for (let at = Date.UTC(first.getUTCFullYear(), first.getUTCMonth(), 1),
    end = Date.UTC(last.getUTCFullYear(), last.getUTCMonth(), 1), guard = 0;
    at <= end && guard < 1200;
    at = Date.UTC(new Date(at).getUTCFullYear(), new Date(at).getUTCMonth() + 1, 1), guard += 1) {
    const month = new Date(at);
    out.push(`${month.getUTCFullYear()}${String(month.getUTCMonth() + 1).padStart(2, '0')}`);
  }
  return out;
}

/**
 * The reveal cadence for a burst of [count] candles — shared by the chart and the
 * replay view so "one candle at a time" means the same thing on both sides.
 *
 * A speed burst hands the chart many bars in one snapshot. The chart reveals them
 * one after another instead of as a block: each bar starts its own ease-out,
 * offset by `stagger`. The stagger is never allowed below one 60 Hz frame — a
 * 2 ms offset puts several bars in the *same* painted frame, which is exactly the
 * "many candles at once" the report is about.
 */
export const REVEAL_PER_BAR_MS = 220;
export const REVEAL_MIN_FRAME_MS = 16;
export const REVEAL_MAX_STAGGER_MS = 34;
export function revealStagger(count) {
  if (count <= 1) return 0;
  const even = Math.round(REVEAL_PER_BAR_MS / count);
  return Math.min(REVEAL_MAX_STAGGER_MS, Math.max(REVEAL_MIN_FRAME_MS, even));
}
/** Total wall time a [count]-bar burst takes, stagger + the last bar's own ease. */
export function revealDuration(count) {
  return REVEAL_PER_BAR_MS + revealStagger(count) * Math.max(0, count - 1);
}
export const SUPPORTED_MINUTES = [1, 2, 3, 5, 10, 15, 30, 45, 60, 120, 180, 240, 300, MAX_MINUTES];

/** Wire value -> minutes of one replay candle. */
export const INTERVAL_MINUTES = {
  '1S': 1, '5S': 1, '10S': 1,
  // The rail's wire value for ten minutes is `10M` (see ChartTimeframes.kt), not
  // `10`: keyed only as `10`, a 10M replay fell through the `?? 1` default and
  // played one-minute candles while the rail said 10M. `10` is kept for older
  // clients that send the bare number.
  '1': 1, '2': 2, '3': 3, '5': 5, '10M': 10, '10': 10, '15': 15, '30': 30,
  '45M': 45, '1H': 60, '2H': 120, '3H': 180, '4H': 240, '5H': 300,
  '1D': MAX_MINUTES,
};

const MINUTES_INTERVAL = {
  1: '1', 2: '2', 3: '3', 5: '5', 10: '10M', 15: '15', 30: '30',
  45: '45M', 60: '1H', 120: '2H', 180: '3H', 240: '4H', 300: '5H',
  [MAX_MINUTES]: '1D',
};

const INTERVAL_LABELS = {
  '1S': '1S', '5S': '5S', '10S': '10S',
  '1': '1M', '2': '2M', '3': '3M', '5': '5M', '10M': '10M', '10': '10M', '15': '15M', '30': '30M',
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
