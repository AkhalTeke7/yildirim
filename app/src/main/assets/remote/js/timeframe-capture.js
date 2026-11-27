import { createChart } from './chart.js';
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
export async function renderTimeframeImage({ symbol, interval, intervalLabel, precision, replay = false, candles, drawings, style }) {
  const bars = Array.isArray(candles) ? candles.filter((c) => c && Number.isFinite(c.c) && c.c > 0) : [];
  if (bars.length < 2) return null;
  const positions = (Array.isArray(drawings) ? drawings : []).filter((d) => isPosition(d.tool));
  // A recent-only feed cannot honestly render a historical position elsewhere.
  if (positions.some((d) => Math.max(d.t1, d.t2) < bars[0].t || Math.min(d.t1, d.t2) > bars[bars.length - 1].t)) return null;
  const host = document.createElement('div');
  host.setAttribute('aria-hidden', 'true');
  host.style.cssText = 'position:fixed;left:-10000px;top:0;width:1280px;height:720px;pointer-events:none;overflow:hidden;';
  document.body.appendChild(host);
  const chart = createChart(host, {});
  try {
    chart.update({
      symbol, interval, candles: bars, status: '', precision,
      replay: replay === true, intervalLabel: intervalLabel || '',
    });
    if (style) chart.setStyle(style);
    chart.setFitDrawings?.(true);
    chart.setDrawings(Array.isArray(drawings) ? drawings.map((d) => ({ ...d })) : []);
    chart.focusPositionsForCapture?.();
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
 * entry files with whatever could be drawn.
 * @returns {Promise<Array<{src: string, caption: string, slot: number}>>}
 */
export async function captureTimeframeImages({ chart, snapshot, picked, fetchCandles }) {
  const drawings = typeof chart?.getDrawings === 'function' ? chart.getDrawings() : [];
  const style = typeof chart?.getStyle === 'function' ? chart.getStyle() : null;
  const out = [];
  for (const pick of picked) {
    try {
      const candles = await fetchCandles(pick.interval);
      const src = await renderTimeframeImage({
        symbol: snapshot.symbol,
        interval: pick.interval,
        intervalLabel: pick.label + (snapshot.replay ? ' REPLAY' : ''),
        precision: snapshot.precision,
        replay: snapshot.replay === true,
        candles,
        drawings,
        style,
      });
      if (src) out.push({ src, caption: pick.label + (snapshot.replay ? ' REPLAY' : ''), slot: -1 });
    } catch (error) {
      // eslint-disable-next-line no-console
      console.warn(`Could not capture ${pick.label} for the journal`, error);
    }
  }
  return out;
}
