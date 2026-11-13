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
  btn, chip, donut, el, heroResult, hint, icon, input, label, mono, motif,
  openSheet, render, scrollRow, select, tile, titleRow,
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

const INITIAL_CARDS = 5;

export default async function journalView(ctx) {
  const page = el('div', { class: 'b-stack b-journal-page' });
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
  let pageLimit = INITIAL_CARDS;
  let data = { trades: [], stats: {}, folders: [], strategies: [], pairs: [] };
  let off = [];

  async function reload() {
    const [trades, stats, folders, strategies, pairs] = await Promise.all([
      getTrades(), getStats({ journal: journal === 'all' ? 'all' : journal }),
      getFolders(), getStrategies(), getJournalPairs(),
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
  function rankFor(trade) {
    const index = ordered().findIndex((entry) => String(entry.id) === String(trade.id));
    return `#${String((index < 0 ? 0 : index) + 1).padStart(2, '0')}`;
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
  function pnlNumber(trade) {
    const direct = Number(trade.pnlValue);
    if (Number.isFinite(direct)) return direct;
    const parsed = Number.parseFloat(String(trade.pnl || '0').replace(/[%\s,]/g, ''));
    return Number.isFinite(parsed) ? parsed : 0;
  }
  function equitySeries() {
    const reported = (data.stats.equity || []).map(Number).filter(Number.isFinite);
    if (reported.length > 1) return reported;
    const chronological = [...data.trades].sort((a, b) =>
      String(a.journalDate || '').localeCompare(String(b.journalDate || '')) ||
      (a.createdAt || 0) - (b.createdAt || 0));
    let running = 0;
    return chronological.map((trade) => (running += pnlNumber(trade)));
  }
  function computedProfitFactor() {
    let gains = 0, losses = 0;
    for (const trade of data.trades) {
      const amount = pnlNumber(trade);
      if (amount >= 0) gains += amount; else losses += Math.abs(amount);
    }
    return losses ? gains / losses : gains;
  }
  function summary() {
    const reportedNet = Number(data.stats.net);
    const net = Number.isFinite(reportedNet)
      ? reportedNet : data.trades.reduce((sum, trade) => sum + pnlNumber(trade), 0);
    const reportedFactor = Number(data.stats.profitFactor);
    const profitFactor = Number.isFinite(reportedFactor) && reportedFactor > 0
      ? reportedFactor : computedProfitFactor();
    return {
      net,
      profitFactor,
      winRate: Math.max(0, Math.min(100, Number(data.stats.winRate ?? 0))),
      trades: Number(data.stats.trades ?? data.trades.length),
      equity: equitySeries(),
    };
  }
  const resetCards = () => { pageLimit = INITIAL_CARDS; };
  // Any change to the result set re-opens the first dossier; closing the
  // inspector explicitly keeps it closed until the next query change.
  const refine = () => { pageLimit = INITIAL_CARDS; detailDismissed = false; paint(); };

  function dossierCard(trade) {
    const result = String(trade.outcome || trade.result || 'OPEN').toUpperCase();
    const art = result === 'ANALYSIS' ? 'grid' : result === 'WIN' ? 'bars'
      : result === 'LOSS' ? 'fall' : 'rings';
    const tone = result === 'ANALYSIS' ? 'navy' : result === 'WIN' ? 'teal'
      : result === 'LOSS' ? 'plum' : 'violet';
    const badge = result.startsWith('ANAL') ? 'ANAL' : result.slice(0, 4);
    const amount = pnlNumber(trade);
    const pnlText = trade.pnl || `${amount >= 0 ? '+' : ''}${amount.toFixed(2)}%`;
    const directionText = String(trade.direction || 'Long');
    const directionIcon = el('span', { class: 'b-journal-card__direction b-chip b-chip--active b-chip--sm' },
      icon('trend', 13), el('span', { text: directionText }));
    const strategies = [...new Set([...(trade.strategies || []), trade.strategy].filter(Boolean))];
    const tags = String(trade.tags || '').split(',').map((tag) => tag.trim()).filter(Boolean);
    const preview = (trade.images || [])[0];
    const imageUrl = preview ? journalImageUrl(preview) : '';
    const levels = [['ENTRY', trade.entry], ['SL', trade.stop], ['TP', trade.target || trade.exit]]
      .filter(([, raw]) => raw);
    const open = () => {
      selectedId = trade.id; detailDismissed = false;
      if (window.matchMedia('(min-width: 721px)').matches) paint();
      else openTradeDetailSheet(ctx, trade, null, reload, { rank: rankFor(trade) });
    };
    return tile({
      tone, pad: 'lg', class: 'b-journal-card b-list-row',
      selected: String(selectedId) === String(trade.id), click: open,
      attrs: {
        dataset: { motif: art },
        'aria-pressed': String(String(selectedId) === String(trade.id)),
      },
    },
      motif(art),
      el('div', { class: 'b-journal-card__top' },
        imageUrl ? el('span', { class: 'b-journal-card__preview' },
          el('img', { src: imageUrl, alt: `Saved chart for ${trade.pair || 'this trade'}`, loading: 'lazy' }))
          : null,
        el('span', { class: 'b-journal-card__badge', text: badge }),
        mono(trade.journalDate || ''),
        el('strong', { class: `b-journal-card__pnl${amount < 0 ? ' is-negative' : ''}`, text: pnlText }),
        mono(rankFor(trade), 'b-journal-card__rank')),
      el('div', { class: 'b-journal-card__identity' },
        el('strong', { text: trade.pair || '—' }), directionIcon),
      el('div', { class: 'b-journal-card__chips' },
        ...strategies.map((name) => chip(name, { sm: true })),
        ...tags.map((name) => chip(name, { sm: true, class: 'b-journal-card__tag' }))),
      el('p', { class: 'b-journal-card__note', text: trade.note || '—' }),
      levels.length ? el('div', { class: 'b-journal-card__levels' }, ...levels.map(([name, raw]) =>
        el('span', { class: 'b-journal-card__level' }, label(name), el('strong', { text: String(raw) }))))
        : null,
      el('div', { class: 'b-journal-card__foot' },
        mono(String(trade.timeframe || '1M').toUpperCase()),
        mono(String(trade.journal || 'live').toUpperCase())));
  }

  function metricTiles(info) {
    const ratio = Number.isFinite(info.profitFactor) ? info.profitFactor : 0;
    const factorBars = [1, .55, .8, .38].map((share) =>
      Math.min(100, Math.max(12, ratio * 20 * share)));
    const win = tile({ tone: 'lime', pad: 'lg', class: 'b-journal-metric b-journal-metric--win' },
      label('WIN RATE'),
      el('strong', { class: 'b-journal-metric__value', text: `${Math.round(info.winRate)}%` }),
      el('div', { class: 'b-journal-metric__donut' },
        donut(info.winRate, { value: '', thickness: 10, color: 'var(--on-accent)',
          track: 'color-mix(in srgb, var(--on-accent) 18%, transparent)' })));
    const factor = tile({ tone: 'navy', pad: 'lg', class: 'b-journal-metric b-journal-metric--factor' },
      label('PROFIT FACTOR'),
      el('strong', { class: 'b-journal-metric__value', text: Number.isFinite(info.profitFactor)
        ? info.profitFactor.toFixed(2) : '—' }),
      el('div', { class: 'b-journal-metric__bars' },
        ...factorBars.map((height, index) => el('span', {
          style: { height: `${height}%` }, class: index === 0 ? 'is-accent' : '',
        }))));
    return el('div', { class: 'b-journal-metrics' }, win, factor);
  }

  function paint() {
    const focusedSearch = page.querySelector('.b-region--search input');
    const restoreSearch = focusedSearch === document.activeElement ? focusedSearch.selectionStart : null;
    const rows = visible();
    const shownRows = rows.slice(0, pageLimit);
    const hidden = Math.max(0, rows.length - shownRows.length);
    if (selectedId && !rows.some((trade) => String(trade.id) === String(selectedId))) selectedId = null;
    if (!selectedId && !detailDismissed) selectedId = rows[0]?.id ?? null;
    const info = summary();
    const folderName = data.folders.find((entry) => entry.id === journal)?.name;
    const folderBadge = journal === 'all' ? 'All time' : (folderName || journal);
    const moreTile = hidden ? tile({ dashed: true, pad: 'lg', class: 'b-journal-more',
      click: () => { pageLimit = rows.length; paint(); } },
      icon('plus', 18), label(`SHOW ${hidden} MORE DOSSIERS`)) : null;
    renderWorkspace(page, 'journal',
      region('heading', titleRow('Trade dossiers')),
      region('folders', scrollRow(
        chip('+ New', { onClick: () => openTradeEditorSheet(ctx, null, reload) }),
        chip('All', { active: journal === 'all', onClick: () => { journal = 'all'; detailDismissed = false; resetCards(); reload(); } }),
        ...data.folders.map((entry) => chip(entry.name, {
          active: journal === entry.id, onClick: () => { journal = entry.id; detailDismissed = false; resetCards(); reload(); },
        })))),
      region('hero', heroResult({
        value: info.net, label: `Net result · ${info.trades} trades`,
        badge: folderBadge, values: info.equity, tone: 'violet',
      })),
      region('metrics', metricTiles(info)),
      region('search', tile({ wide: true, pad: 'lg', class: 'b-journal-search-tile' },
        label('FIND A DOSSIER'),
        el('div', { class: 'b-journal-search' }, icon('search', 16),
          input({ value: search, placeholder: 'Search a pair, strategy, tag, note…', label: 'Search',
            onInput: (value) => { search = value; refine(); } })),
        hint(`${shownRows.length} of ${data.trades.length} shown · field:value, "phrase", -exclude`))),
      region('filters', el('div', { class: 'b-journal-filters' },
        tile({ pad: 'lg' }, label('PAIR'), select([{ id: '', label: 'All pairs' },
          ...[...new Set(data.trades.map((t) => t.pair))].map((p) => ({ id: p, label: p }))], pair,
          (v) => { pair = v; refine(); })),
        tile({ pad: 'lg' }, label('OUTCOME'), select([{ id: '', label: 'All' },
          ...['WIN', 'LOSS', 'BE', 'OPEN', 'ANALYSIS'].map((o) => ({ id: o, label: o }))], outcome,
          (v) => { outcome = v; refine(); })),
        tile({ pad: 'lg' }, label('DIRECTION'), select([{ id: '', label: 'All' },
          ...['Long', 'Short', 'Analysis'].map((d) => ({ id: d, label: d }))], direction,
          (v) => { direction = v; refine(); })),
        tile({ pad: 'lg' }, label('STRATEGY'), select([{ id: '', label: 'All' },
          ...data.strategies.map((s) => ({ id: s.name, label: s.name }))], strategy,
          (v) => { strategy = v; refine(); })),
        tile({ pad: 'lg' }, label('SORT'), select([{ id: 'newest', label: 'Newest' }, { id: 'oldest', label: 'Oldest' },
          { id: 'best', label: 'Best' }, { id: 'worst', label: 'Worst' }, { id: 'pair', label: 'Pair' }], sort,
          (v) => { sort = v; refine(); })))),
      region('actions', el('div', { class: 'b-journal-action-grid' },
        btn('New trade', { icon: 'plus', wide: true, onClick: () => openTradeEditorSheet(ctx, null, reload) }),
        btn('Manage', { icon: 'sliders', variant: 'ghost', wide: true, onClick: manageSheet }))),
      region('transfer', el('div', { class: 'b-journal-transfer' },
        btn('Export JSON', { sm: true, variant: 'ghost', wide: true, onClick: async () => {
          const answer = await report(ctx, () => getJournalExport(journal === 'all' ? '' : journal), 'Journal exported');
          if (answer.ok) download(`yildirim-journal-${new Date().toISOString().slice(0, 10)}.json`, answer.result);
        } }),
        btn('Import JSON', { sm: true, variant: 'ghost', wide: true, onClick: () => importSheet() }),
        btn('Analyze', { sm: true, variant: 'violet', wide: true, onClick: () => ctx.go('analysis') }))),
      region('dossiers', rows.length ? el('div', { class: 'b-list b-journal-list' },
        ...shownRows.map(dossierCard), moreTile)
        : tile({ wide: true, pad: 'lg' }, label('No dossiers match'), hint('Clear a filter or file the first one.'))),
      region('detail', detailHost));
    paintDetail();
    if (restoreSearch != null) {
      const field = page.querySelector('.b-region--search input');
      field?.focus(); field?.setSelectionRange(restoreSearch, restoreSearch);
    }
  }

  function paintDetail() {
    const trade = data.trades.find((entry) => String(entry.id) === String(selectedId));
    const desktop = window.matchMedia('(min-width: 721px)').matches;
    page.classList.toggle('has-dossier', Boolean(trade && desktop));
    if (!detailDismissed && !trade) detailHost.replaceChildren();
    render(detailHost, desktop && trade ? tradeDetailContent(ctx, trade, {
      rank: rankFor(trade),
      close: () => { selectedId = null; detailDismissed = true; paint(); }, reload,
      onDeleted: () => { selectedId = null; detailDismissed = false; },
    }) : null);
  }
  function importSheet() {
    const picker = el('input', { type: 'file', accept: 'application/json,.json', hidden: true });
    picker.addEventListener('change', async () => {
      const file = picker.files?.[0]; if (!file) return;
      try {
        const payload = JSON.parse(await file.text());
        const answer = await report(ctx, () => importJournal(payload), 'Imported');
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
    if (trade && !window.matchMedia('(min-width: 721px)').matches) {
      openTradeDetailSheet(ctx, trade, null, reload, { rank: rankFor(trade) });
    }
  }
  off = [onDesktopEnter(paint),
    ctx.on?.('journal.changed', () => reload()),
  ].filter(Boolean);
  return { node: page, dispose: () => { disposed = true; off.forEach((dispose) => dispose()); } };
}
