/**
 * Follow a position tool through its own time window and decide how it ended.
 *
 * A position box is a trade with a clock: it opens at `t1` (the entry line) and
 * closes at `t2` (the right edge). Everything that can happen to it happens
 * between those two times, and the price *at* the closing time is its mark. So
 * the rules are:
 *
 *  - the trade is only alive inside `[start, end]`; a level crossed after the
 *    right edge cannot stop a trade that had already been closed;
 *  - the entry is filled by the first candle whose range contains the entry
 *    price, at `max(start, candle.t)`;
 *  - a candle wholly inside the window stops the trade when its low reaches the
 *    stop (long) or high reaches it (short); a target is reached the other way;
 *  - a candle that *straddles* the right edge is read only for its **open** and
 *    for its **stop**: the open is the one price inside it that the box could
 *    have known before it closed, and a stop is a resting order that fills the
 *    moment price touches it, so a wick through the stop stopped the position
 *    even though the edge sits mid-candle. Its target and its close still may
 *    not decide the trade, because both can happen after the box ended;
 *  - if neither level is reached by the closing time, the trade is `expired` and
 *    is marked at that closing price — exactly the number the trader can read on
 *    the chart at the right edge of the box;
 *  - without a usable right edge (or when the box runs past the loaded candles)
 *    the trade is still `open` and follows the live price.
 *
 * `rMultiple` is the move in units of risk: a stopped trade is always −1.00R, a
 * target is its own reward ratio, and an expired one is whatever it earned or
 * gave back inside the window. That is the number a trader reads as "was I
 * stopped", not the raw price.
 *
 * @param {Array<{t:number,h:number,l:number,c:number}>} bars loaded candles
 * @param {number} startTime entry time (`t1`)
 * @param {number} entry entry price (`p1`)
 * @param {number} target target price (`p2`)
 * @param {number} stop stop price (`stopPrice`)
 * @param {number} intervalMs length of one bar
 * @param {number} [endTime] the box's right edge (`t2`); omitted = open ended
 * @returns {null | {touchTime:number, priceTime:number, price:number,
 *   closed:boolean, outcome:'open'|'stop'|'target'|'expired', rMultiple:number|null}}
 *   `closed` means the box decided the trade — a level was reached, or the clock
 *   ran out and marked it. Only an `open` trace still follows the live price.
 *   null when the entry was never touched inside the window (nothing to trace).
 */
export function positionTrace(bars, startTime, entry, target, stop, intervalMs, endTime) {
  if (!Array.isArray(bars) || !bars.length ||
      ![startTime, entry, target, stop, intervalMs].every(Number.isFinite) || intervalMs <= 0 ||
      !((stop < entry && entry < target) || (target < entry && entry < stop))) return null;
  const last = bars[bars.length - 1];
  if (!Number.isFinite(last?.t) || !Number.isFinite(last?.c) || startTime >= last.t + intervalMs) return null;

  const limit = last.t + intervalMs;
  // A zero-width or reversed box has no clock: treat it as open ended rather
  // than claiming the trade ended before it started.
  const windowEnd = Number.isFinite(endTime) && endTime > startTime ? endTime : null;
  const long = target > entry;
  const risk = Math.abs(entry - stop);
  const rOf = (price) => (risk > 0 && Number.isFinite(price) ? ((price - entry) * (long ? 1 : -1)) / risk : null);

  /** First candle inside the window that reaches either level. */
  let touchTime = null;
  /** Close of the newest candle the window has read — the mark if it expires. */
  let markPrice = null;
  let sawBar = false;

  for (const bar of bars) {
    if (!Number.isFinite(bar.t) || bar.t + intervalMs <= startTime) continue;
    if (windowEnd != null && bar.t >= windowEnd) break;
    if (!Number.isFinite(bar.h) || !Number.isFinite(bar.l) || bar.h < bar.l || !Number.isFinite(bar.c)) continue;
    sawBar = true;
    // The candle holding the right edge is *not* fully inside the window: its
    // close is a price the box could not have known before it closed, and a
    // target reached inside it would let a move after the box ended decide the
    // trade — the exact hindsight this whole function exists to refuse. The stop
    // is the one exception: it is a resting order, not a later decision, so a
    // wick through it inside this candle still stopped the position.
    const straddlesEnd = windowEnd != null && bar.t + intervalMs > windowEnd;
    // Without an open (synthetic bars), the last close the box could see stands in.
    markPrice = straddlesEnd ? (Number.isFinite(bar.o) ? bar.o : markPrice) : bar.c;
    if (touchTime == null) {
      if (!(bar.l <= entry && entry <= bar.h)) {
        if (straddlesEnd) break;
        continue;
      }
      touchTime = Math.max(startTime, bar.t);
    }
    // OHLC cannot order intrabar events. If both are reached, conservatively
    // assume the stop first; the entry bar is approximate for the same reason.
    const stopHit = long ? bar.l <= stop : bar.h >= stop;
    const targetHit = !straddlesEnd && (long ? bar.h >= target : bar.l <= target);
    if (stopHit || targetHit) {
      const price = stopHit ? stop : target;
      return {
        touchTime, priceTime: Math.max(touchTime, bar.t), price, closed: true,
        outcome: stopHit ? 'stop' : 'target', rMultiple: rOf(price),
      };
    }
  }

  // Never filled: a box whose entry was not touched has no trade to describe.
  if (touchTime == null || !sawBar) return null;

  // The clock ran out inside the loaded history: mark the trade at the price
  // the box ends on. This is the "was the target reached by the end?" check the
  // right edge exists for.
  if (windowEnd != null && windowEnd <= limit && Number.isFinite(markPrice)) {
    const mark = markPrice;
    const stopped = long ? mark <= stop : mark >= stop;
    const reached = long ? mark >= target : mark <= target;
    if (stopped || reached) {
      const price = stopped ? stop : target;
      return {
        touchTime, priceTime: windowEnd, price, closed: true,
        outcome: stopped ? 'stop' : 'target', rMultiple: rOf(price),
      };
    }
    // The clock decided this trade even though no level was reached: it is a
    // closed box marked at its right edge, not a running one.
    return { touchTime, priceTime: windowEnd, price: mark, closed: true, outcome: 'expired', rMultiple: rOf(mark) };
  }

  // Still running: the box (or the data) has not closed the trade yet.
  return { touchTime, priceTime: Math.max(last.t, touchTime), price: last.c, closed: false, outcome: 'open', rMultiple: rOf(last.c) };
}
