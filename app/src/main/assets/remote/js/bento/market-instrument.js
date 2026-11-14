/** Bento's instrument presentation; the shared chart still owns pane/feed writes. */
import { el, flower, hint, icon, label, mono, openSheet, render } from './kit.js';

/**
 * The mark on a market row. A metal or a currency reads as its sign; an index
 * that has none reads as its own letters — "SPX", "Fr", "C$" — because a bare
 * `+` (what CHF used to show) or a lone diagonal (what the S&P used to show)
 * named nothing at all. When even that is unknown, the instrument's own first
 * three characters stand in, never a generic globe.
 */
const MARKS = [
  [/XAU|GOLD/, 'Au'], [/XAG|SILVER/, 'Ag'],
  [/^BTC|BTC$/, '₿'], [/^ETH|ETH$/, 'Ξ'],
  [/EUR/, '€'], [/GBP/, '£'], [/^JPY|JPY$/, '¥'],
  [/CHF/, 'Fr'], [/CAD/, 'C$'], [/AUD/, 'A$'], [/NZD/, 'NZ$'],
  [/SPX|SP500|US500/, 'SPX'], [/NAS|NDX/, 'NAS'], [/DOW|DJI|US30/, 'DJ'],
  [/USD/, '$'],
];
function identity(pair = {}) {
  const symbol = String(pair.symbol || '').split(':').at(-1).toUpperCase();
  const hit = MARKS.find(([pattern]) => pattern.test(symbol));
  if (hit) return { glyph: hit[1] };
  if (!symbol) return { glyphIcon: 'globe' };
  return { glyph: symbol.slice(0, 3) };
}
function mark(pair, selected = false, size = 48) {
  // Markets wear the tilted squircle, not the flower: the shape says which
  // part of the journal you are looking at before the label is read.
  return flower({ ...identity(pair), shape: 'squircle', color: selected ? 'var(--accent)' : 'var(--violet-soft)',
    glyphColor: selected ? 'var(--on-accent)' : 'var(--ink)', size });
}
function priceFor(pair, quotes) {
  const quote = quotes.get(pair.symbol);
  const raw = quote?.price ?? pair.price;
  if (raw == null || !Number.isFinite(Number(raw))) return '—';
  return quote?.display || Number(raw).toFixed(pair.fixed ?? 5);
}
function feedState(current, replay) {
  if (replay) return { text: 'Replay', id: 'replay' };
  if (current.failed) return { text: 'Feed issue', id: 'issue' };
  if (current.loading || !current.symbol) return { text: 'Sync', id: 'sync' };
  if (/^live\b/i.test(current.status || '')) return { text: 'Live', id: 'live' };
  return { text: current.candles?.length ? 'Cached' : 'Waiting', id: 'cached' };
}

export function createMarketInstrument({ onSelect }) {
  let state = { pairs: [], quotes: new Map(), current: {}, replay: false };
  let sheet = null, list = null, rows = new Map(), keys = '', busy = false, disposed = false;
  let selectedSymbol = null;
  const badge = el('span', { class: 'b-market-picker__status', 'aria-live': 'polite' });
  const name = el('strong', { class: 'b-market-picker__name', text: 'Choose an instrument' });
  const art = el('span', { class: 'b-market-picker__mark' });
  const node = el('button', { class: 'b-market-picker', type: 'button', 'aria-label': 'Choose chart instrument',
    'aria-haspopup': 'dialog', 'aria-expanded': 'false', onClick: () => open() },
    el('span', { class: 'b-market-picker__art', 'aria-hidden': 'true' }), art,
    el('span', { class: 'b-market-picker__copy' }, label('Market'), name), badge,
    el('span', { class: 'b-market-picker__arrow', 'aria-hidden': 'true' }, icon('chevronDown', 20)));

  function paintRows() {
    if (!list) return;
    const nextKeys = state.pairs.map((pair) => pair.symbol).join('|');
    if (keys !== nextKeys) {
      keys = nextKeys; rows = new Map();
      render(list, ...state.pairs.map((pair) => {
        const marker = el('span', { class: 'b-instrument-option__mark' });
        const price = mono(''); price.classList.add('b-instrument-option__price');
        const button = el('button', { class: 'b-instrument-option', type: 'button', 'data-symbol': pair.symbol,
          'aria-label': `Select ${pair.pair || pair.symbol}`, onClick: async () => {
            if (busy || disposed) return;
            if (pair.symbol === state.current.symbol) { sheet?.close(); return; }
            const owner = sheet;
            busy = true; paintRows();
            try {
              const saved = await onSelect(pair.symbol);
              if (!disposed && saved === true && sheet === owner) owner?.close();
            } finally { busy = false; if (!disposed) paintRows(); }
          } }, marker,
          el('span', { class: 'b-instrument-option__copy' },
            el('strong', { text: pair.pair || pair.symbol }), mono(pair.symbol)), price,
          el('span', { class: 'b-instrument-option__check', 'aria-hidden': 'true' }, icon('check', 18)));
        rows.set(pair.symbol, { button, marker, price, selected: null }); return button;
      }));
    }
    for (const pair of state.pairs) {
      const row = rows.get(pair.symbol), selected = pair.symbol === state.current.symbol;
      row.button.disabled = busy || state.replay;
      row.button.setAttribute('aria-current', String(selected));
      if (selected !== row.selected) { render(row.marker, mark(pair, selected)); row.selected = selected; }
      row.price.textContent = priceFor(pair, state.quotes);
    }
  }
  function open() {
    if (disposed || sheet || !state.pairs.length || state.replay) return;
    keys = ''; list = el('div', { class: 'b-instrument-list' });
    sheet = openSheet({ chart: true, title: 'Instrument', eyebrow: 'Markets · watchlist',
      body: el('div', { class: 'b-stack' }, hint('Choose a market for the focused chart.'), list),
      onClose: () => { sheet = null; list = null; rows.clear(); node.setAttribute('aria-expanded', 'false'); } });
    sheet.panel.classList.add('b-instrument-sheet');
    node.setAttribute('aria-expanded', 'true'); paintRows();
  }
  function update(next) {
    if (disposed) return;
    state = next;
    const pair = state.pairs.find((entry) => entry.symbol === state.current.symbol) || { symbol: state.current.symbol };
    if (selectedSymbol !== pair.symbol) { render(art, mark(pair, true)); selectedSymbol = pair.symbol; }
    name.textContent = pair.pair || pair.symbol || 'Choose an instrument';
    node.dataset.symbol = state.current.symbol || '';
    const feed = feedState(state.current, state.replay);
    badge.textContent = feed.text; badge.dataset.state = feed.id;
    node.disabled = !state.pairs.length || state.replay;
    node.title = state.replay ? 'Exit replay to change instrument' : `${pair.pair || pair.symbol || 'Market'} · ${state.current.status || feed.text}`;
    paintRows();
  }
  return { node, update, dispose: () => { disposed = true; sheet?.close(); } };
}
