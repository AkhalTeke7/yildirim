import { el } from './ui.js';
import { createChart } from './chart.js';

// A private viewport in the journal draft. Panning or switching its timeframe
// never changes the market feed. Each Add freezes pixels, not chart settings.
export function journalViewPicker({ chart, snapshot, timeframeOptions, fetchTimeframeCandles, views, room, onChange }) {
  const root = el('div', { class: 'journal-view-picker' });
  const controls = el('div', { class: 'journal-view-picker__controls journal-view-picker__controls--actions' });
  const list = el('div', { class: 'journal-view-picker__controls journal-view-picker__controls--views' });
  const status = el('small', { role: 'status' });
  const host = el('div', { class: 'chart journal-view-picker__chart' });
  const action = (text, onClick, className = '') => el('button', {
    type: 'button', class: `journal-view-picker__action ${className}`.trim(), text, onClick,
  });
  const options = [{ interval: snapshot.interval, label: snapshot.intervalLabel || snapshot.interval }, ...(typeof fetchTimeframeCandles === 'function' ? timeframeOptions : [])];
  const select = el('select', {
    class: 'journal-view-picker__timeframe', 'aria-label': 'View timeframe',
  }, ...options.map(o => el('option', { value: o.interval, text: o.label })));
  let preview = null, version = 0, caption = '';
  const drawings = chart.getDrawings?.() || [], style = chart.getStyle?.(), viewport = chart.captureViewSize?.();
  const insights = chart.getInsights?.();
  function showList() {
    onChange?.();
    list.replaceChildren(...views.map((v, i) => {
      const remove = action(`${v.caption} ×`, () => { views.splice(i, 1); showList(); }, 'journal-view-picker__remove');
      remove.setAttribute('aria-label', `Remove view ${i + 1}: ${v.caption}`);
      return remove;
    }));
  }
  const add = action('Add view', () => {
    if (!room()) { status.textContent = 'Up to five extra views, photos and timeframes.'; return; }
    const src = preview?.toImageDataUrl();
    if (src) { views.push({ src, caption }); status.textContent = 'View added to this entry.'; showList(); }
    else status.textContent = 'Could not capture this view.';
  }, 'journal-view-picker__action--primary');
  async function load() {
    const token = ++version, interval = select.value;
    add.disabled = true;
    status.textContent = 'Loading view…';
    try {
      const candles = interval === snapshot.interval ? snapshot.candles : await fetchTimeframeCandles(interval);
      if (token !== version) return;
      if (!candles?.length) throw new Error('No candles available for this view.');
      caption = options.find(o => o.interval === interval).label;
      if (snapshot.replay && !/REPLAY/i.test(caption)) caption += ' REPLAY';
      preview.update({ ...snapshot, interval, intervalLabel: caption, candles });
      preview.setDrawings(drawings); preview.fitJournalView(viewport);
      preview.setInsights(interval === snapshot.interval ? insights : null);
      // The canvas repaints on the next frame. Never file the previous interval
      // with the new caption, even when a warm feed responds immediately.
      await new Promise(resolve => requestAnimationFrame(resolve));
      if (token !== version) return;
      status.textContent = 'Pan or zoom this preview, then add the view.';
      add.disabled = false;
    } catch (err) { if (token === version) status.textContent = err.message; }
  }
  select.addEventListener('change', load);
  function destroy() { version++; preview?.destroy(); preview = null; host.replaceChildren(); }
  const open = action('Capture views', () => {
    host.hidden = false; open.hidden = true;
    preview = createChart(host); if (style) preview.setStyle(style);
    controls.replaceChildren(select, add, action('Cancel', () => {
      destroy(); host.hidden = true; open.hidden = false; controls.replaceChildren(); status.textContent = '';
    }, 'journal-view-picker__action--cancel'));
    load();
  }, 'journal-view-picker__action--primary');
  host.hidden = true;
  root.append(open, controls, host, status, list);
  return { root, destroy };
}
