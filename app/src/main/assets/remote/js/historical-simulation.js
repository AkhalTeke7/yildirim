/** Replay uses only revealed Dukascopy bid bars; the logic mirrors SimulatedPosition.kt. */
import { bucketStart, normalizeMinutes, SUPPORTED_MINUTES } from './replay-timeframes.js';

export function aggregateHistory(bars, minutes) {
  if (!SUPPORTED_MINUTES.includes(Number(minutes))) throw new Error('Invalid timeframe');
  const m = normalizeMinutes(minutes);
  if (m === 1) return bars;
  const out = [];
  for (const b of bars) {
    const t = bucketStart(b.t, m);
    const prev = out[out.length - 1];
    if (!prev || prev.t !== t) {
      if (prev && prev.t >= t) throw new Error('Bars must be ordered');
      out.push({ ...b, t });
    } else {
      prev.h = Math.max(prev.h, b.h);
      prev.l = Math.min(prev.l, b.l);
      prev.c = b.c;
      prev.v = (prev.v || 0) + (b.v || 0);
    }
  }
  return out;
}

/**
 * Merge a complete bucket into the revealed M1 tape. A timeframe change can
 * return older minutes for chart aggregation, but those must not be duplicated
 * or replayed through an open position. Both lists are ordered by timestamp.
 */
export function mergeReplayBars(revealed, bucket) {
  const out = [];
  let left = 0, right = 0;
  while (left < revealed.length && right < bucket.length) {
    if (revealed[left].t < bucket[right].t) out.push(revealed[left++]);
    else if (revealed[left].t > bucket[right].t) out.push(bucket[right++]);
    else { out.push(revealed[left++]); right += 1; }
  }
  return out.concat(revealed.slice(left), bucket.slice(right));
}

/** Joins two ordered aggregated candle lists, merging one shared bucket. */
export function mergeAggregated(left, right) {
  if (!left.length) return right.slice();
  if (!right.length) return left.slice();
  const out = left.slice();
  const last = out[out.length - 1];
  const first = right[0];
  if (last.t === first.t) {
    out[out.length - 1] = {
      ...last,
      h: Math.max(last.h, first.h),
      l: Math.min(last.l, first.l),
      c: first.c,
      v: (last.v || 0) + (first.v || 0),
    };
    out.push(...right.slice(1));
  } else {
    if (last.t > first.t) throw new Error('Replay candles must be ordered');
    out.push(...right);
  }
  return out;
}

/** Adds one freshly revealed M1 chunk to the chart's aggregated candles. */
export function appendAggregated(display, chunk, minutes) {
  return mergeAggregated(display, aggregateHistory(chunk, minutes));
}

export function openHistoryTrade(side, bar, quantity, stop, target, spread, fee) {
  if (!['LONG','SHORT'].includes(side) || ![bar.c,quantity,spread,fee].every(Number.isFinite) || bar.c<=0 || quantity<=0 || spread<0 || fee<0) throw new Error('Invalid quantity, spread or fee');
  const entry=bar.c+(side==='LONG'?spread:0), exitQuote=bar.c+(side==='SHORT'?spread:0);
  if (!Number.isFinite(entry) || !Number.isFinite(exitQuote) || entry<=0 ||
      (stop!=null && (!Number.isFinite(stop) || stop<=0 || (side==='LONG'?stop>=exitQuote:stop<=exitQuote))) ||
      (target!=null && (!Number.isFinite(target) || target<=0 || (side==='LONG'?target<=entry:target>=entry)))) throw new Error('Stop or target is on the wrong side of the current price');
  return {side,quantity,entry,stop,target,spread,fee,openedTime:bar.t,lastProcessedTime:bar.t};
}
function closed(p,price,time,reason,ambiguous=false) {
  const gross=(p.side==='LONG'?price-p.entry:p.entry-price)*p.quantity, net=gross-2*p.fee;
  if (![gross,net].every(Number.isFinite)) throw new Error('Trade result is not finite');
  return {position:p,exitPrice:price,exitTime:time,reason,gross,net,ambiguous};
}
export function advanceHistoryTrade(p,bar) {
  if (bar.t<=p.lastProcessedTime || ![bar.o,bar.h,bar.l,bar.c].every(x=>Number.isFinite(x)&&x>0) || bar.h<Math.max(bar.o,bar.c) || bar.l>Math.min(bar.o,bar.c) || bar.h<bar.l) throw new Error('Invalid replay bar');
  const shift=p.side==='SHORT'?p.spread:0, o=bar.o+shift,h=bar.h+shift,l=bar.l+shift,long=p.side==='LONG';
  if (![o,h,l].every(Number.isFinite)) throw new Error('Invalid spread');
  // Within one candle the order of the high and the low is unknowable from a
  // bid OHLC bar, so when the range covers *both* levels the result is genuinely
  // ambiguous. It is still booked as a STOP — the conservative answer, and the
  // one a bar-by-bar replay must give rather than invent a win — but the trade
  // is marked so the journal can say so instead of presenting a coin flip as a
  // clean loss.
  const stopsOut = p.stop!=null && (long?o<=p.stop:o>=p.stop);
  const targetsOut = p.target!=null && (long?o>=p.target:o<=p.target);
  if (stopsOut && targetsOut) return {trade:closed(p,o,bar.t,'STOP',true)};
  if (stopsOut) return {trade:closed(p,o,bar.t,'STOP')};
  if (targetsOut) return {trade:closed(p,o,bar.t,'TARGET')};
  const stopTouched = p.stop!=null && (long?l<=p.stop:h>=p.stop);
  const targetTouched = p.target!=null && (long?h>=p.target:l<=p.target);
  const bothTouched = stopTouched && targetTouched;
  if (stopTouched) return {trade:closed(p,p.stop,bar.t,'STOP',bothTouched)};
  if (targetTouched) return {trade:closed(p,p.target,bar.t,'TARGET')};
  return {position:{...p,lastProcessedTime:bar.t}};
}
export function closeHistoryTrade(p,bar) {
  if (bar.t!==p.lastProcessedTime || !Number.isFinite(bar.c) || bar.c<=0) throw new Error('Cannot close at this bar');
  return closed(p,bar.c+(p.side==='SHORT'?p.spread:0),bar.t,'MANUAL');
}
