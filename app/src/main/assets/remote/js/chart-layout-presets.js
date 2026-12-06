// Preferences only: retain the ordered feeds, never candles or drawing data.
const KEY = 'yildirim.chart.layoutPresets.v1';
const validPane = p => p && typeof p.symbol === 'string' && p.symbol.trim() &&
  typeof p.interval === 'string' && p.interval.trim() && Number.isInteger(p.bars) && p.bars > 0;
export function readPresets() {
  const items = JSON.parse(localStorage.getItem(KEY) || '[]');
  if (!Array.isArray(items)) throw new Error('Invalid saved layouts');
  return items.filter(item => item && typeof item.id === 'string' && typeof item.name === 'string' &&
    typeof item.layout === 'string' && Array.isArray(item.panes) && item.panes.length >= 2 &&
    item.panes.length <= 9 && item.panes.every(validPane));
}
export function savePreset(layout, snapshots, focus, name) {
  const panes = snapshots.map(s => ({ symbol: s?.symbol, interval: s?.interval, bars: Number(s?.requestedBars || 300) }));
  if (panes.length !== layout.count || panes.length < 2 || !panes.every(validPane)) throw new Error('Wait for every pane to have an instrument and timeframe.');
  const id = `${Date.now().toString(36)}-${Math.random().toString(36).slice(2)}`;
  const label = name?.trim().slice(0, 80) || `${layout.label} · ${new Date().toLocaleString()}`;
  const item = { id, layout: layout.id, name: label, focus, panes };
  localStorage.setItem(KEY, JSON.stringify([item, ...readPresets()]));
  return item;
}
export function removePreset(id) {
  localStorage.setItem(KEY, JSON.stringify(readPresets().filter(item => item.id !== id)));
}
