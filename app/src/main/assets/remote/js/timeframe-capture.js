import { createChart } from './chart.js';
import { candleIntervalMs } from './candle-countdown.js';
import { isPosition } from './drawing/geometry.js';

/**
 * Automatic "also capture" pictures for Send to journal.
 *
 * The hidden chart below is the *same* renderer the trader is looking at — a
 * second, offscreen instance of it fed with another timeframe's candles and the
 * chart's current drawings. The tools ride along; the candles never arrive
 * bare, and nobody takes a manual screenshot.
 */

/**
 * Render an offscreen PNG for one timeframe.
 * @returns {Promise<string|null>} a data URL, or null when it cannot be drawn.
 */
export async function renderTimeframeImage({ symbol, interval, intervalLabel, precision, replay = false, candles, drawings, style, view }) {
  const bars = Array.isArray(candles) ? candles.filter((c) => c && Number.isFinite(c.c) && c.c > 0) : [];
  if (!bars.length) return null;
  const tools = Array.isArray(drawings) ? drawings : [];
  // Position anchors within the final candle belong to that candle, even
  // when a replay has revealed just one partial daily bucket.
  const barMs = interval === '1D' ? 86_400_000 : candleIntervalMs(interval);
  const elsewhere = (d) => Math.max(d.t1, d.t2) < bars[0].t || Math.min(d.t1, d.t2) >= bars[bars.length - 1].t + (barMs || 1);
  const stranded = (d) => isPosition(d.tool) && elsewhere(d);
  // A recent-only feed cannot honestly render a historical position elsewhere, so
  // that picture is refused rather than drawn with a tool parked off-screen.
  // A replay inverts the case: the tape *is* the past, and a position drawn on
  // today's live feed does not belong to it. Dropping those tools keeps the
  // revealed session drawable instead of costing the trader the capture.
  if (replay !== true && tools.some(stranded)) return null;
  const kept = tools.filter((d) => !stranded(d));
  const host = document.createElement('div');
  host.setAttribute('aria-hidden', 'true');
  host.style.cssText = 'position:fixed;left:-10000px;top:0;width:1280px;height:720px;pointer-events:none;overflow:hidden;';
  if (view?.width > 0 && view?.height > 0) {
    const scale = 1280 / Math.max(view.width, view.height);
    host.style.width = `${Math.max(1, Math.round(view.width * scale))}px`;
    host.style.height = `${Math.max(1, Math.round(view.height * scale))}px`;
  }
  document.body.appendChild(host);
  const chart = createChart(host, {});
  try {
    chart.update({
      symbol, interval, candles: bars, status: '', precision,
      replay: replay === true, intervalLabel: intervalLabel || '',
    });
    if (style) chart.setStyle(style);
    chart.setFitDrawings?.(true);
    chart.setDrawings(kept.map((d) => ({ ...d })));
    chart.fitJournalView(view);
    // Two frames: the first lays the canvas out and paints, the second catches
    // anything scheduled by the drawing pass.
    await new Promise((resolve) => requestAnimationFrame(() => requestAnimationFrame(resolve)));
    return chart.toImageDataUrl();
  } finally {
    chart.destroy();
    host.remove();
  }
}

/**
 * Render every picked timeframe. Failures are skipped, not fatal — the journal
 * entry files with whatever could be drawn — but each pick is tried twice
 * before it is given up on.
 *
 * The first attempt of a timeframe the phone has not served yet can come back
 * empty: `/api/markets/candles` waits for a fresh feed and answers "empty" when
 * that feed has not filled in yet. That one missing picture is what the toast
 * reported as "1 timeframe could not be rendered", so a short retry (the phone's
 * feed is cached by then) is worth more than a second failure message.
 *
 * @param {(label: string, error?: Error) => void} [onSkipped] told which label
 *   could not be drawn, so the caller can name it instead of only counting it.
 * @returns {Promise<Array<{src: string, caption: string, slot: number}>>}
 */
export async function captureTimeframeImages({
  chart, snapshot, picked, fetchCandles, onSkipped = null, attempts = 2,
}) {
  const drawings = typeof chart?.getDrawings === 'function' ? chart.getDrawings() : [];
  const style = typeof chart?.getStyle === 'function' ? chart.getStyle() : null;
  const view = chart?.captureViewSize?.();
  const total = Math.max(1, attempts);
  const out = [];
  for (const pick of picked) {
    let captured = null;
    let failure = null;
    for (let attempt = 0; attempt < total && !captured; attempt += 1) {
      try {
        const candles = await fetchCandles(pick.interval);
        captured = await renderTimeframeImage({
          symbol: snapshot.symbol,
          interval: pick.interval,
          intervalLabel: pick.label + (snapshot.replay ? ' REPLAY' : ''),
          precision: snapshot.precision,
          replay: snapshot.replay === true,
          candles,
          drawings,
          style, view,
        });
        if (!captured) failure = new Error(`${pick.label} had nothing the chart could draw`);
      } catch (error) {
        failure = error;
      }
      // A feed that has only just been opened needs a moment to fill; the retry
      // then reads the same cached feed instead of opening a second one.
      if (!captured && attempt + 1 < total) {
        await new Promise((resolve) => setTimeout(resolve, 350));
      }
    }
    if (captured) {
      out.push({ src: captured, caption: pick.label + (snapshot.replay ? ' REPLAY' : ''), slot: -1 });
    } else {
      // eslint-disable-next-line no-console
      console.warn(`Could not capture ${pick.label} for the journal`, failure);
      if (typeof onSkipped === 'function') onSkipped(pick.label, failure || undefined);
    }
  }
  return out;
}
