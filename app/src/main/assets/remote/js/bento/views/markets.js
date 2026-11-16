import { createChartDialogs } from '../chart-dialogs.js';
/** Bento shell, the actual Classic chart workspace. No second chart controller.
 * Drawings/selection editing, pane focus, indicators, alerts, replay and journal
 * capture all run through the same implementation and phone API as Classic.
 */
import classicMarketsView from '../../views/markets.js';
import { mountClassicChartSurface } from '../classic-chart-surface.js';
import { btn, el, hint, render, tile } from '../kit.js';

export default async function marketsView(ctx) {
  const page = el('div', { class: 'b-classic-chart-workspace' });
  let unmountSurface = () => {};
  render(page, hint('Loading chart…'));
  const controller = new AbortController();
  const chartUi = createChartDialogs(ctx);
  let disposed = false;
  let classicDispose = null;
  // Preserve explicitly saved Bento favorites on first use of the shared rail;
  // never overwrite an existing Classic preference.
  try {
    if (localStorage.getItem('yildirim.chart.pinnedTools') == null) {
      const legacy = JSON.parse(localStorage.getItem('bento.pinnedTools') || 'null');
      if (Array.isArray(legacy)) localStorage.setItem('yildirim.chart.pinnedTools', JSON.stringify(legacy));
    }
  } catch { /* private mode or malformed old preference */ }
  const ready = mountClassicChartSurface(page).then((unmount) => {
    if (disposed) { unmount(); return null; }
    unmountSurface = unmount;
    return classicMarketsView({ ...ctx, bus: { on: ctx.on }, chartUi, signal: controller.signal }, page,
      ctx.features.find((feature) => feature.id === 'markets') || {});
  });
  // The shared view mounts its real chart synchronously. Do not hold the Bento
  // route behind optional phone settings or candle requests.
  ready.then((dispose) => {
    classicDispose = dispose;
    if (disposed) { dispose?.(); return; }
    const actions = { fullscreen: 'Full screen chart', backtest: 'Replay backtest', send: 'Send to journal' };
    const action = actions[ctx.parts[0]];
    if (action) page.querySelector(`button[aria-label="${action}"]`)?.click();
  }).catch((error) => {
    if (disposed) return;
    render(page, tile({ wide: true, pad: 'lg' }, hint(error.message || 'Chart unavailable'),
      btn('Retry chart', { onClick: () => ctx.go('markets') })));
  });
  return { node: page, dispose: () => {
    disposed = true;
    controller.abort();
    classicDispose?.();
    chartUi.dispose();
    unmountSurface();
    document.body.classList.remove('is-chart-full');
    document.documentElement.classList.remove('is-chart-full');
    if (document.fullscreenElement) document.exitFullscreen?.().catch(() => {});
  } };
}
