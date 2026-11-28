/**
 * What one "Download range" asks the phone for — on every surface.
 *
 * The download unit is the provider *month*: the phone's store records a day as
 * `periods(symbol, 'YYYY-MM-DD')` and a month is what the catalogue lists, so a
 * partial month would make "already saved?" answer wrong. This test pins the two
 * shared helpers both dashboards use, so the classic panel, the bento panel and
 * the phone's Kotlin `YearMonth` loop cannot drift into three different answers:
 *
 *   1. `rangeMonths` covers the two chosen dates with no month before the start
 *      and none after the end, in calendar order;
 *   2. a range inside one month is one label (the classic panel used to ask for
 *      the whole archive instead, ~280 months for an FX pair);
 *   3. a reversed or unparsable range is empty, never a guess;
 *   4. `lastCompleteDay` is the previous UTC day, matching
 *      `DukascopyProtocol.lastCompleteDay()`, so an untouched prompt asks for a
 *      day the feed actually has.
 *
 * Pure modules only. Run with
 *   node --experimental-default-type=module tools/tests/replay-download-range.mjs
 */
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import {
  DAY_MS, rangeMonths, lastCompleteDay,
} from '../../app/src/main/assets/remote/js/replay-timeframes.js';

/* ------------------------------------------------------- 1. month coverage */
assert.deepEqual(rangeMonths('2024-01-02', '2024-01-10'), ['202401'],
  'a range inside one month is one month, not the archive');
assert.deepEqual(rangeMonths('2024-01-01', '2024-01-31'), ['202401']);
assert.deepEqual(rangeMonths('2023-11-30', '2024-02-01'), ['202311', '202312', '202401', '202402'],
  'month ends and year ends are covered, in order');
assert.deepEqual(rangeMonths('2016-03-15', '2016-03-15'), ['201603'], 'a single day is its own month');
assert.deepEqual(rangeMonths('2003-05-05', '2003-06-01'), ['200305', '200306'],
  'the feed starts mid-month and the first label is that month');

// Every day of a long range falls inside one of the returned labels.
const first = Date.parse('2015-12-31T00:00:00Z');
const last = Date.parse('2016-03-02T00:00:00Z');
const labels = rangeMonths('2015-12-31', '2016-03-02');
const covered = new Set(labels);
for (let at = first; at <= last; at += DAY_MS) {
  const day = new Date(at).toISOString().slice(0, 7).replace('-', '');
  assert(covered.has(day), `${new Date(at).toISOString().slice(0, 10)} must be inside a requested month`);
}
assert.equal(labels.length, 4, 'Dec, Jan, Feb, Mar');
assert.equal(labels.at(-1), '201603', 'the end month is included');

/* --------------------------------------------------- 2. nothing it cannot do */
assert.deepEqual(rangeMonths('2024-03-05', '2024-01-01'), [], 'a reversed range asks for nothing');
assert.deepEqual(rangeMonths('', '2024-01-01'), [], 'an empty start asks for nothing');
assert.deepEqual(rangeMonths('nonsense', '2024-01-01'), [], 'an unparsable start asks for nothing');
assert.deepEqual(rangeMonths('2024-01-01', 'nonsense'), [], 'an unparsable end asks for nothing');
assert.equal(rangeMonths('2024-01-01', '2024-01-01').length, 1, 'the smallest range is one month');

/* ------------------------------------------------ 3. the newest usable day */
assert.equal(lastCompleteDay(Date.UTC(2024, 2, 15, 0, 0)), '2024-03-14',
  'midnight UTC: yesterday');
assert.equal(lastCompleteDay(Date.UTC(2024, 2, 15, 23, 59)), '2024-03-14',
  'late in the UTC day: still yesterday, not today');
assert.equal(lastCompleteDay(Date.UTC(2024, 0, 1, 12)), '2023-12-31',
  'the year boundary is a calendar day, not arithmetic on the day number');

/* ------------------------- 4. the phone's Kotlin loop and this agree exactly */
const kotlin = readFileSync('app/src/main/java/com/pricealert/dossier/backtest/DukascopyProtocol.kt', 'utf8');
assert(/fun lastCompleteDay\(today: LocalDate = LocalDate\.now\(ZoneOffset\.UTC\)\): LocalDate = today\.minusDays\(1\)/
  .test(kotlin), 'DukascopyProtocol.lastCompleteDay must stay "the previous UTC day"');
const replay = readFileSync('app/src/main/java/com/pricealert/dossier/ui/markets/ChartReplay.kt', 'utf8');
assert(/generateSequence\(java\.time\.YearMonth\.from\((?:from|first)\)\) \{ it\.plusMonths\(1\) \}/.test(replay)
  && replay.includes('.takeWhile { !it.isAfter(java.time.YearMonth.from(to)) }'),
  'the phone must walk whole calendar months, the same unit as rangeMonths');
// The range may be clipped to the instrument's first day, so the walk starts at
// `first`, not at the raw `from`; the clip must never skip the whole range.
assert(!/generateSequence\(java\.time\.YearMonth\.from\(from\)\)/.test(replay)
  || replay.includes('val first = if (since != null && from.isBefore(since)) since else from'),
  'a clipped range must still be walked month by month');

console.log('OK — one month list for every surface, and a default date the feed really has');
