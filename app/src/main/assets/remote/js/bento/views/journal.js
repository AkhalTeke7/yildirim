import { journalImageUrl } from '../dossier.js';
import { region, renderWorkspace, onDesktopEnter } from '../desktop.js';
/**
 * Journal — Bento tiles, Classic's dossier behaviour.
 *
 * The same search grammar, filters, folder/strategy management, import/export,
 * CRUD, duplicate, share and day sheets as `js/views/journal.js`. Editors and
 * details are Bento sheets from `flows.js`; every mutation uses the shared
 * `/api/journal/*` contract in `actions.js`.
 */

import {
  api, report, getTrades, getStats, getFolders, getStrategies, getJournalPairs,
  saveTrade, deleteTrade, duplicateTrade, createFolder, deleteFolder,
  createStrategy, deleteStrategy, importJournal, getJournalExport, clearTrades,
} from '../actions.js';
import { openTradeDetailSheet, openTradeEditorSheet, tradeDetailContent } from '../flows.js';
import {
  bar, btn, chip, circleBtn, crumb, donut, el, heroResult, hint, input, label,
  mono, openSheet, render, scrollRow, select, signed, tile, titleRow,
} from '../kit.js';

const SEARCH_FIELDS = ['pair', 'note', 'tag', 'tags', 'strategy', 'strategies', 'out', 'outcome', 'dir', 'direction', 'date'];

function searchTokens(text) {
  return (text.toLowerCase().match(/-?"[^"]*"|\S+/g) || [])
    .map((raw) => raw.replace(/"/g, ''))
    .map((raw) => {
      const negate = raw.startsWith('-') && raw.length > 1;
      let value = negate ? raw.slice(1) : raw;
      let field = null;
      const split = value.indexOf(':');
      if (split > 0) {
        const key = value.slice(0, split).toLowerCase();
        if (SEARCH_FIELDS.includes(key)) { field = key; value = value.slice(split + 1); }
      }
      return { text: value.toLowerCase(), negate, field };
    }).filter((token) => token.text);
}
function searchRecord(trade) {
  const tags = String(trade.tags || '').split(',').map((tag) => tag.trim()).filter(Boolean);
  const names = [...(trade.strategies || [])];
  if (trade.strategy && !names.includes(trade.strategy)) names.push(trade.strategy);
  const outcome = trade.outcome || trade.result || '';
  const direction = trade.direction || '';
  const date = String(trade.journalDate || '');
  return {
    pair: trade.pair || '', note: trade.note || '', tag: tags.join(' '), tags: tags.join(' '),
    strategy: names.join(' '), strategies: names.join(' '), out: outcome, outcome,
    dir: direction, direction, date,
    all: [trade.pair, trade.note, tags.join(' '), names.join(' '), outcome, direction, date]
      .filter(Boolean).join(' ').toLowerCase(),
  };
}
function matchesSearch(trade, tokens) {
  if (!tokens.length) return true;
  const record = searchRecord(trade);
  return tokens.every((token) => {
    const source = token.field ? String(record[token.field] || '').toLowerCase() : record.all;
    const hit = source.includes(token.text);
    return token.negate ? !hit : hit;
  });
}
function download(name, text) {
  const url = URL.createObjectURL(new Blob([text], { type: 'application/json' }));
  const link = el('a', { href: url, download: name });
  document.body.append(link); link.click(); link.remove();
  window.setTimeout(() => URL.revokeObjectURL(url), 10_000);
}

export default async function journalView(ctx) {
  const page = el('div', { class: 'b-stack' });
  let selectedId = ctx.parts[0] === 'trade' ? ctx.parts[1] : null;
  let detailDismissed = false;
  let disposed = false;
  const detailHost = el('aside', { class: 'b-journal-inspector', 'aria-label': 'Selected trade dossier' });
  let journal = 'all';
  let search = '';
  let pair = '';
  let outcome = '';
  let direction = '';
  let strategy = '';
  let sort = 'newest';
  let data = { trades: [], stats: {}, folders: [], strategies: [], pairs: [] };
  let off = [];

  async function reload() {
    const [trades, stats, folders, strategies, pairs] = await Promise.all([
      getTrades(), getStats(), getFolders(), getStrategies(), getJournalPairs(),
    ]);
    data = {
      trades: trades.trades || [], stats: stats || {},
      folders: folders.folders || [],
      strategies: (strategies.strategies || []).map((entry) => typeof entry === 'string' ? { id: entry, name: entry } : entry),
      pairs: pairs.pairs || [],
    };
    if (!disposed) paint();
  }

  function ordered() {
    return [...data.trades].sort((a, b) =>
      String(b.journalDate || '').localeCompare(String(a.journalDate || '')) ||
      (b.createdAt || 0) - (a.createdAt || 0));
  }
  function visible() {
    const tokens = searchTokens(search);
    const rows = ordered().filter((trade) => {
      const record = searchRecord(trade);
      if (pair && trade.pair !== pair) return false;
      if (outcome && (trade.outcome || trade.result) !== outcome) return false;
      if (direction && record.dir !== direction) return false;
      if (strategy && ![...(trade.strategies || []), trade.strategy].includes(strategy)) return false;
      if (journal !== 'all' && (trade.journal || 'live') !== journal) return false;
      return matchesSearch(trade, tokens);
    });
    const money = (trade) => Number(trade.pnlValue ?? Number.parseFloat(String(trade.pnl || '0').replace(/[%\s,]/g, ''))) || 0;
    if (sort === 'oldest') return rows.reverse();
    if (sort === 'best') return rows.sort((a, b) => money(b) - money(a));
    if (sort === 'worst') return rows.sort((a, b) => money(a) - money(b));
    if (sort === 'pair') return rows.sort((a, b) => String(a.pair).localeCompare(String(b.pair)));
    return rows;
  }

  function tradeRow(trade) {
    const positive = Number(trade.pnlValue ?? Number.parseFloat(trade.pnl)) >= 0;
    return el('button', { class: 'b-list-row b-trade-row', type: 'button',
      'aria-pressed': String(String(selectedId) === String(trade.id)),
      onClick: () => {
        selectedId = trade.id; detailDismissed = false;
        if (window.matchMedia('(min-width: 721px)').matches) paint();
        else openTradeDetailSheet(ctx, trade, null, reload);
      } },
      (trade.images || [])[0] ? el('img', { class: 'b-dossier-preview b-desktop-only',
        src: journalImageUrl(trade.images[0]), alt: 'Trade snapshot', loading: 'lazy' })
        : el('span', { class: 'b-dossier-preview b-dossier-preview--empty b-desktop-only', text: 'No snapshot attached' }),
      el('span', { class: 'b-tag', style: { background: positive ? 'var(--accent-deep)' : 'var(--plum)',
        color: positive ? 'var(--on-accent)' : 'var(--on-plum)' },
      text: String(trade.outcome || trade.result || (positive ? 'WIN' : 'LOSS')).slice(0, 4) }),
      el('div', { class: 'b-grow' },
        el('div', { class: 'b-list-row__title', text: trade.pair || '—' }),
        el('div', { class: 'b-list-row__sub', text: `${(trade.strategies || []).join(', ') || trade.strategy || 'No strategy'} · ${trade.journalDate || ''}` }),
        el('div', { class: 'b-trade-metadata', text: [trade.side || trade.direction, trade.entry ? `Entry ${trade.entry}` : '', trade.stop ? `SL ${trade.stop}` : '', trade.target ? `TP ${trade.target}` : '', trade.note].filter(Boolean).join(' · ') })),
      el('div', { class: 'b-list-row__value', style: { color: positive ? 'var(--accent)' : 'var(--rose)' },
        text: trade.pnl || `${signed(Number(trade.pnlValue || 0))}%` }));
  }

  function paint() {
    const focusedSearch = page.querySelector('.b-region--search input');
    const restoreSearch = focusedSearch === document.activeElement ? focusedSearch.selectionStart : null;
    const rows = visible();
    if (!rows.some((trade) => String(trade.id) === String(selectedId))) selectedId = detailDismissed ? null : rows[0]?.id;
    const stats = data.stats;
    const equity = stats.equity || [];
    renderWorkspace(page, 'journal',
      region('heading', titleRow('Trade dossiers')),
      region('folders', scrollRow(
        chip('+ New', { onClick: () => openTradeEditorSheet(ctx, null, reload) }),
        chip('All', { active: journal === 'all', onClick: () => { journal = 'all'; paint(); } }),
        ...data.folders.map((entry) => chip(entry.name, { active: journal === entry.id, onClick: () => { journal = entry.id; paint(); } })))),
      region('hero', heroResult({ value: Number(stats.net ?? 0), label: `Net result · ${stats.trades ?? data.trades.length} trades`,
        badge: journal === 'all' ? 'All time' : journal, values: equity, tone: 'violet' })),
      region('metrics', el('div', { class: 'b-grid b-grid--three' },
        tile({ tone: 'lime', pad: 'sm' }, el('div', { style: { maxWidth: '92px', margin: '4px auto' } },
          donut(Number(stats.winRate ?? 0), { value: `${Math.round(Number(stats.winRate ?? 0))}%`, thickness: 11 })), label('Win rate')),
        tile({ tone: 'teal', pad: 'sm' }, label('W / L / BE'),
          el('span', { class: 'b-tile__value b-tile__value--md', text: `${stats.wins ?? 0}/${stats.losses ?? 0}/${stats.breakeven ?? 0}` }),
          bar(Number(stats.winRate ?? 0), { color: 'var(--accent)' })),
        tile({ tone: 'navy', pad: 'sm' }, label('Trades'), el('span', { class: 'b-tile__value', text: String(stats.trades ?? data.trades.length) })))),
      region('search', tile({ wide: true, pad: 'lg' }, label('Find a dossier'),
        input({ value: search, placeholder: 'Search a pair, strategy, tag, note…', label: 'Search',
          onInput: (value) => { search = value; paint(); } }),
        hint(`${rows.length} of ${data.trades.length} shown · field:value, "phrase", -exclude`))),
      region('filters', el('div', { class: 'b-grid' },
        tile({ pad: 'lg' }, label('Pair'), select([{ id: '', label: 'All pairs' }, ...[...new Set(data.trades.map((t) => t.pair))].map((p) => ({ id: p, label: p }))], pair, (v) => { pair = v; paint(); })),
        tile({ pad: 'lg' }, label('Outcome'), select([{ id: '', label: 'All' }, ...['WIN', 'LOSS', 'BE', 'OPEN', 'ANALYSIS'].map((o) => ({ id: o, label: o }))], outcome, (v) => { outcome = v; paint(); })),
        tile({ pad: 'lg' }, label('Direction'), select([{ id: '', label: 'All' }, ...['Long', 'Short', 'Analysis'].map((d) => ({ id: d, label: d }))], direction, (v) => { direction = v; paint(); })),
        tile({ pad: 'lg' }, label('Strategy'), select([{ id: '', label: 'All' }, ...data.strategies.map((s) => ({ id: s.name, label: s.name }))], strategy, (v) => { strategy = v; paint(); })),
        tile({ pad: 'lg' }, label('Sort'), select([{ id: 'newest', label: 'Newest' }, { id: 'oldest', label: 'Oldest' }, { id: 'best', label: 'Best' }, { id: 'worst', label: 'Worst' }, { id: 'pair', label: 'Pair' }], sort, (v) => { sort = v; paint(); })))),
      region('actions', el('div', { class: 'b-grid' },
        btn('New trade', { icon: 'plus', wide: true, onClick: () => openTradeEditorSheet(ctx, null, reload) }),
        btn('Manage', { icon: 'sliders', variant: 'ghost', wide: true, onClick: manageSheet }))),
      region('transfer', el('div', { class: 'b-row b-row--wrap' },
        btn('Export JSON', { sm: true, variant: 'ghost', onClick: async () => {
          const answer = await report(ctx, () => getJournalExport(journal === 'all' ? '' : journal), 'Journal exported');
          if (answer.ok) download(`yildirim-journal-${new Date().toISOString().slice(0, 10)}.json`, answer.result);
        } }),
        btn('Import JSON', { sm: true, variant: 'ghost', onClick: () => importSheet() }),
        btn('Analyze', { sm: true, variant: 'ghost', onClick: () => ctx.go('analysis') }))),
      region('dossiers', rows.length ? el('div', { class: 'b-list' }, ...rows.map(tradeRow))
        : tile({ wide: true, pad: 'lg' }, label('No dossiers match'), hint('Clear a filter or file the first one.'))),
      region('detail', detailHost));
    paintDetail();
    if (restoreSearch != null) { const field = page.querySelector('.b-region--search input'); field?.focus(); field?.setSelectionRange(restoreSearch, restoreSearch); }
  }


  function paintDetail() {
    const trade = data.trades.find((entry) => String(entry.id) === String(selectedId));
    const desktop = window.matchMedia('(min-width: 721px)').matches;
    page.classList.toggle('has-dossier', Boolean(trade && desktop));
    render(detailHost, desktop && trade ? tradeDetailContent(ctx, trade, {
      close: () => { selectedId = null; detailDismissed = true; paint(); }, reload,
      onDeleted: () => { selectedId = null; detailDismissed = false; },
    }) : null);
  }
  function importSheet() {
    const picker = el('input', { type: 'file', accept: 'application/json,.json', hidden: true });
    picker.addEventListener('change', async () => {
      const file = picker.files?.[0]; if (!file) return;
      try {
        const document = JSON.parse(await file.text());
        const answer = await report(ctx, () => importJournal(document), 'Imported');
        if (answer.ok) await reload();
      } catch (error) { ctx.toast(error.message, { tone: 'error' }); }
    });
    document.body.append(picker); picker.click();
    window.setTimeout(() => picker.remove(), 1000);
  }

  function manageSheet() {
    const sheet = openSheet({ eyebrow: 'Journal', title: 'Folders & strategies', body: el('div', { class: 'b-stack' }) });
    const root = sheet.body.firstElementChild;
    const folderName = input({ label: 'New folder', placeholder: 'Scalp live' });
    const strategyName = input({ label: 'New strategy', placeholder: 'Breakout' });
    function repaint() {
      render(root,
        titleRow('Folders & strategies'),
        tile({ wide: true, pad: 'lg' }, label('Folders'), folderName,
          btn('Add folder', { sm: true, onClick: () => act(() => createFolder(folderName.value.trim()), 'Folder created') }),
          ...data.folders.map((folder) => el('div', { class: 'b-row b-row--between' },
            el('span', { text: folder.name }),
            btn('Delete', { sm: true, variant: 'quiet', onClick: () => act(() => deleteFolder(folder.id), 'Folder deleted') })))),
        tile({ wide: true, pad: 'lg' }, label('Strategies'), strategyName,
          btn('Add strategy', { sm: true, onClick: () => act(() => createStrategy(strategyName.value.trim()), 'Strategy added') }),
          ...data.strategies.map((entry) => el('div', { class: 'b-row b-row--between' },
            el('span', { text: entry.name }),
            btn('Delete', { sm: true, variant: 'quiet', onClick: () => act(() => deleteStrategy(entry.name), 'Strategy deleted') })))),
        tile({ tone: 'plum', wide: true, pad: 'lg' }, label('All dossiers'),
          hint('Deletes every trade on the phone. Export a backup first.'),
          btn('Clear all dossiers', { wide: true, variant: 'quiet', onClick: async () => {
            if (!window.confirm('Delete every trade dossier on the phone? This cannot be undone.')) return;
            await act(clearTrades, 'All dossiers deleted');
          } })));
    }
    async function act(call, message) {
      const answer = await report(ctx, call, message);
      if (answer.ok) { await reload(); repaint(); }
    }
    repaint();
    return sheet;
  }

  await reload();
  if (ctx.parts[0] === 'new' || ctx.params?.new === '1') openTradeEditorSheet(ctx, null, reload);
  if (ctx.parts[0] === 'trade' && ctx.parts[1]) {
    const trade = data.trades.find((entry) => String(entry.id) === decodeURIComponent(ctx.parts[1]));
    if (trade && !window.matchMedia('(min-width: 721px)').matches) openTradeDetailSheet(ctx, trade, null, reload);
  }
  off = [onDesktopEnter(paint),
    ctx.on?.('journal.changed', () => reload()),
  ].filter(Boolean);
  return { node: page, dispose: () => { disposed = true; off.forEach((dispose) => dispose()); } };
}
