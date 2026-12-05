/** Bento's instrument presentation; the shared chart still owns pane/feed writes. */
import { el, flower, hint, icon, label, mono, openSheet, render, tickSvg } from './kit.js';
import { classicIcon } from '../ui.js';

/** Each instrument wears the first two letters of its own ticker, not the
 * quote currency's generic dollar sign. Shared with the native market picker. */
function identity(pair = {}) {
  const symbolParts = String(pair.symbol || '').split(':');
  const ticker = symbolParts[symbolParts.length - 1].replace(/[^a-z0-9]/gi, '').toUpperCase();
  const name = String(pair.pair || '').split('/')[0].replace(/[^a-z0-9]/gi, '').toUpperCase();
  const base = ticker || name;
  return base ? { glyph: base.slice(0, 2) } : { glyphIcon: 'globe' };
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
/** The catalog's families, in the order the watchlist is written. Merging the
 * replay catalog into the live list took it from 47 markets to ~100, so the
 * sheet reads as labelled families instead of one long scroll. */
const FAMILIES = ['metal', 'index', 'fx', 'energy', 'crypto'];
const FAMILY_LABELS = { metal: 'Metals', index: 'Indices', fx: 'Forex', energy: 'Energy', crypto: 'Crypto' };

function familiesOf(pairs) {
  const byKind = new Map();
  for (const pair of pairs) {
    const kind = String(pair?.kind || 'fx');
    if (!byKind.has(kind)) byKind.set(kind, []);
    byKind.get(kind).push(pair);
  }
  const rank = (kind) => { const at = FAMILIES.indexOf(kind); return at < 0 ? FAMILIES.length : at; };
  return [...byKind.entries()].sort((a, b) => rank(a[0]) - rank(b[0]));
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
  // The sheet holds ~100 markets, so it carries its own search: typing narrows
  // the families to whatever matches a name, a symbol or a bare code, without
  // leaving the sheet or losing the family sections.
  let query = '';
  const search = el('input', { type: 'search', class: 'b-instrument-search',
    placeholder: 'Search name or symbol (Gold, XAUUSD, SEK)…', 'aria-label': 'Search instruments',
    onInput: (event) => { query = event.target.value || ''; paintRows(); } });
  const badge = el('span', { class: 'b-market-picker__status', 'aria-live': 'polite' });
  const name = el('strong', { class: 'b-market-picker__name', text: 'Choose an instrument' });
  const art = el('span', { class: 'b-market-picker__mark' });
  const node = el('button', { class: 'b-market-picker', type: 'button', 'aria-label': 'Choose chart instrument',
    'aria-haspopup': 'dialog', 'aria-expanded': 'false', onClick: () => open() },
    el('span', { class: 'b-market-picker__art', 'aria-hidden': 'true' }), art,
    el('span', { class: 'b-market-picker__copy' }, label('Market'), name), badge,
    el('span', { class: 'b-market-picker__arrow', 'aria-hidden': 'true' }, classicIcon('chevron', 20)));

  function rowFor(pair) {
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
      el('span', { class: 'b-instrument-option__check', 'aria-hidden': 'true' }, tickSvg(36)));
    rows.set(pair.symbol, { button, marker, price, selected: null });
    return button;
  }

  /** Name, symbol or family — one haystack, one rule. The symbol keeps its
   * provider prefix, and a prefix never hides the code behind it, so `xauusd`
   * still finds `OANDA:XAUUSD` and `bitstamp` finds only the crypto rows. */
  function matchesQuery(pair, q) {
    if (!q) return true;
    return `${pair.pair || ''} ${pair.symbol || ''} ${pair.kind || ''}`.toLowerCase().includes(q);
  }

  function paintRows() {
    if (!list) return;
    const q = query.trim().toLowerCase();
    const shown = state.pairs.filter((pair) => matchesQuery(pair, q));
    // The key carries the query and the family: a row that moves family, or a
    // query that changes the set, must rebuild.
    const nextKeys = `${q}|` + shown.map((pair) => `${pair.kind || 'fx'}:${pair.symbol}`).join('|');
    if (keys !== nextKeys) {
      keys = nextKeys; rows = new Map();
      if (!shown.length) {
        render(list, el('div', { class: 'b-instrument-empty', role: 'status',
          text: state.pairs.length ? 'No matching instruments.' : 'Loading instruments…' }));
      } else {
        render(list, ...familiesOf(shown).map(([kind, group]) => el('section', { class: 'b-instrument-group' },
          el('h3', { class: 'b-instrument-group__label', text: FAMILY_LABELS[kind] || kind }),
          el('div', { class: 'b-instrument-group__rows' }, ...group.map(rowFor)))));
      }
    }
    for (const pair of shown) {
      const row = rows.get(pair.symbol), selected = pair.symbol === state.current.symbol;
      row.button.disabled = busy || state.replay;
      row.button.setAttribute('aria-current', String(selected));
      if (selected !== row.selected) { render(row.marker, mark(pair, selected)); row.selected = selected; }
      row.price.textContent = priceFor(pair, state.quotes);
    }
  }
  function open() {
    if (disposed || sheet || !state.pairs.length || state.replay) return;
    keys = ''; query = ''; search.value = ''; list = el('div', { class: 'b-instrument-list' });
    sheet = openSheet({ chart: true, title: 'Instrument', eyebrow: 'Markets · watchlist',
      body: el('div', { class: 'b-stack' }, hint('Choose a market for the focused chart.'),
        el('div', { class: 'b-instrument-search__wrap' }, icon('search', 18), search), list),
      onClose: () => { sheet = null; list = null; rows.clear(); node.setAttribute('aria-expanded', 'false'); } });
    sheet.panel.classList.add('b-instrument-sheet');
    node.setAttribute('aria-expanded', 'true'); paintRows();
    // The whole point of opening the sheet is to find a market, so the cursor
    // starts in the search box instead of at the top of a hundred rows.
    search.focus({ preventScroll: true });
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
