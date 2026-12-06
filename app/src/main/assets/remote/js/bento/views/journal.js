import { journalDate } from '../../journal-date.js';
import { journalImageUrl } from '../dossier.js';
import { finiteNumber, formatPartialPnl, formatRealisedPnl, isDecidedTrade, partialPnl, realisedPnl, tradeOutcome } from '../../journal-values.js';
import { region, renderWorkspace } from '../desktop.js';
import { journalFilterBar, journalFilterSelect } from '../journal-filter-bar.js';
import { journalResultDirection } from '../journal-result-direction.js';
/**
 * Journal — Bento tiles, Classic's dossier behaviour.
 *
 * The same search grammar, filters, folder/strategy management, import/export,
 * CRUD, duplicate, share and day sheets as `js/views/journal.js`. Editors and
 * details are Bento sheets from `flows.js`; every mutation uses the shared
 * `/api/journal/*` contract in `actions.js`.
 */

import {
  report, getTrades, getStats, getFolders, getStrategies, getJournalPairs,
  createFolder, deleteFolder,
  createStrategy, deleteStrategy, importJournal, getJournalExport, clearTrades,
} from '../actions.js';
import { openTradeDetailSheet, openTradeEditorSheet } from '../flows.js';
import {
  btn, chip, continuous, donut, el, heroResult, hint, icon, input, label, mono, motif,
  openSheet, render, scrollRow, tile, titleRow,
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
function strategyNames(trade) {
  const list = Array.isArray(trade.strategies) && trade.strategies.length
    ? trade.strategies : String(trade.strategy || '').split(',');
  return [...new Set(list.map((name) => String(name).trim()).filter(Boolean))];
}
function searchRecord(trade) {
  const tags = String(trade.tags || '').split(',').map((tag) => tag.trim()).filter(Boolean);
  const names = strategyNames(trade);
  const outcome = tradeOutcome(trade);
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
  let disposed = false;
  let journal = 'all';
  let search = '';
  let pair = '';
  let outcome = '';
  let direction = '';
  let strategy = '';
  let sort = 'newest';
  let from = '', to = '';
  let pageLimit = INITIAL_CARDS;
  let data = { trades: [], stats: {}, folders: [], strategies: [], pairs: [] };
  let ranks = new Map();
  let off = [];
  let loadSerial = 0;

  async function reload() {
    const ticket = ++loadSerial;
    const scope = journal;
    const [trades, stats, folders, strategies, pairs] = await Promise.all([
      getTrades(), getStats({ journal: scope === 'all' ? 'all' : scope }),
      getFolders(), getStrategies(), getJournalPairs(),
    ]);
    // A slower previous folder request must not repaint stats for a newer one.
    if (disposed || ticket !== loadSerial) return;
    data = {
      trades: trades.trades || [], stats: stats || {},
      folders: folders.folders || [],
      strategies: (strategies.strategies || []).map((entry) => typeof entry === 'string' ? { id: entry, name: entry } : entry),
      pairs: pairs.pairs || [],
    };
    // Number over the whole journal once per reload, not once per rendered card.
    ranks = new Map(ordered().map((trade, index) =>
      [String(trade.id), `#${String(index + 1).padStart(2, '0')}`]));
    if (!disposed) paint();
  }

  function ordered() {
    return [...data.trades].sort((a, b) => {
      const numericIds = Number(b.id) - Number(a.id);
      return String(b.journalDate || '').localeCompare(String(a.journalDate || '')) ||
        (b.createdAt || 0) - (a.createdAt || 0) ||
        (Number.isFinite(numericIds) ? numericIds : String(b.id).localeCompare(String(a.id), undefined, { numeric: true }));
    });
  }
  function rankFor(trade) {
    return ranks.get(String(trade.id)) || '#01';
  }
  function visible() {
    const tokens = searchTokens(search);
    const rows = ordered().filter((trade) => {
      const record = searchRecord(trade);
      const date = String(trade.journalDate || '').slice(0, 10);
      if (from && date < from || to && date > to) return false;
      if (pair && trade.pair !== pair) return false;
      if (outcome && tradeOutcome(trade) !== outcome) return false;
      if (direction && String(record.dir).toLowerCase() !== direction.toLowerCase()) return false;
      if (strategy && !strategyNames(trade).includes(strategy)) return false;
      if (journal !== 'all' && (trade.journal || 'live') !== journal) return false;
      return matchesSearch(trade, tokens);
    });
    // Undecided and unreadable results sort after realised values in either
    // direction; a plan's projected P&L is not a winning trade.
    const byPnl = (sign) => (a, b) => {
      const left = realisedPnl(a), right = realisedPnl(b);
      if (left === null || right === null) return left === null ? (right === null ? 0 : 1) : -1;
      return sign * (left - right);
    };
    if (sort === 'oldest') return rows.reverse();
    if (sort === 'best') return rows.sort(byPnl(-1));
    if (sort === 'worst') return rows.sort(byPnl(1));
    if (sort === 'pair') return rows.sort((a, b) => String(a.pair).localeCompare(String(b.pair)));
    return rows;
  }
  const scopedTrades = () => journal === 'all' ? data.trades
    : data.trades.filter((trade) => (trade.journal || 'live') === journal);
  function equitySeries(rows) {
    const reported = Array.isArray(data.stats.equity)
      ? data.stats.equity.map(finiteNumber).filter((number) => number !== null) : [];
    if (reported.length) return reported;
    const chronological = [...rows].sort((a, b) =>
      String(a.journalDate || '').localeCompare(String(b.journalDate || '')) ||
      (a.createdAt || 0) - (b.createdAt || 0));
    let running = 0;
    return [0, ...chronological.map((trade) => (running += realisedPnl(trade) ?? 0))];
  }
  function summary() {
    const rows = scopedTrades();
    const decided = rows.filter(isDecidedTrade);
    const values = decided.map(realisedPnl).filter((number) => number !== null);
    const gains = values.filter((value) => value > 0).reduce((sum, value) => sum + value, 0);
    const losses = -values.filter((value) => value < 0).reduce((sum, value) => sum + value, 0);
    const wins = rows.filter((trade) => tradeOutcome(trade) === 'WIN').length;
    const lost = rows.filter((trade) => tradeOutcome(trade) === 'LOSS').length;
    // A null ratio is intentional in the phone API when no losses have been
    // recorded; only compute fallbacks when an older response omits the field.
    const rawFactor = data.stats.profitFactor === undefined
      ? (losses > 0 ? gains / losses : null) : finiteNumber(data.stats.profitFactor);
    const factor = rawFactor !== null && rawFactor >= 0 ? rawFactor : null;
    const rate = data.stats.winRate === undefined
      ? (wins + lost ? wins * 100 / (wins + lost) : null) : finiteNumber(data.stats.winRate);
    return {
      net: finiteNumber(data.stats.net) ?? values.reduce((sum, value) => sum + value, 0),
      profitFactor: factor,
      winRate: rate === null ? null : Math.max(0, Math.min(100, rate)),
      trades: finiteNumber(data.stats.trades) ?? decided.length,
      equity: equitySeries(rows),
    };
  }
  const resetCards = () => { pageLimit = INITIAL_CARDS; };
  const refine = () => { pageLimit = INITIAL_CARDS; paint(); };
  const openNew = () => openTradeEditorSheet(ctx, null, reload, { journal: journal === 'all' ? 'live' : journal });
  const openDetail = (trade) => openTradeDetailSheet(ctx, trade, null, reload, {
    rank: rankFor(trade), getRank: rankFor,
    getFolderName: (item) => data.folders.find((folder) => folder.id === item.journal)?.name || item.journal,
  });

  function dossierCard(trade) {
    const result = tradeOutcome(trade);
    // Choose a rich motif and card placement once per trade, so rerenders keep
    // the same art while the journal still gets a varied, randomized gallery.
    const cardArt = motif('random', { seed: trade.id });
    const tone = result === 'ANALYSIS' ? 'navy' : result === 'WIN' ? 'teal'
      : result === 'LOSS' ? 'plum' : 'violet';
    const badge = result.startsWith('ANAL') ? 'ANAL' : result.slice(0, 4);
    const amount = realisedPnl(trade);
    const pnlText = formatRealisedPnl(trade);
    const directionText = String(trade.direction || '—');
    const directionGlyph = directionText.toLowerCase() === 'short' ? 'trendDown'
      : directionText.toLowerCase() === 'long' ? 'trendUp' : null;
    const pairedResult = journalResultDirection(result, directionText);
    const directionIcon = el('span', { class: 'b-journal-card__direction b-chip b-chip--active b-chip--sm' },
      directionGlyph ? icon(directionGlyph, 13, { shape: 'diamond' }) : null, el('span', { text: directionText }));
    const strategies = strategyNames(trade);
    const tags = String(trade.tags || '').split(',').map((tag) => tag.trim()).filter(Boolean);
    const preview = (trade.images || []).find((image) => journalImageUrl(image));
    const imageUrl = preview ? journalImageUrl(preview) : '';
    const levels = [['ENTRY', trade.entry], ['SL', trade.stop], ['TP', trade.target], ['EXIT', trade.exit]]
      .filter(([, raw]) => raw);
    return tile({
      tone, pad: 'lg', class: `b-journal-card b-journal-card--${result.toLowerCase()} b-list-row`,
      click: () => openDetail(trade),
      attrs: { dataset: { motif: cardArt.dataset.motif }, 'aria-label': `View dossier ${trade.pair || 'trade'} ${rankFor(trade)}` },
    },
      cardArt,
      el('div', { class: 'b-journal-card__top' },
        imageUrl ? el('span', { class: 'b-journal-card__preview' },
          el('img', { src: imageUrl, alt: `Saved chart for ${trade.pair || 'this trade'}`, loading: 'lazy' }))
          : el('span', { class: 'b-journal-card__preview b-journal-card__preview--empty', 'aria-hidden': 'true' }, icon('image', 25)),
        el('div', { class: 'b-journal-card__main' },
          el('div', { class: 'b-journal-card__meta' },
            pairedResult || el('span', { class: 'b-journal-card__badge', text: badge }),
            mono(trade.journalDate || '')),
          el('div', { class: 'b-journal-card__identity' },
            el('strong', { text: trade.pair || '—' }), pairedResult ? null : directionIcon)),
        el('strong', { class: `b-journal-card__pnl${amount < 0 ? ' is-negative' : ''}`, text: pnlText })),
      el('div', { class: 'b-journal-card__chips' },
        ...strategies.map((name) => chip(name, { sm: true })),
        ...tags.map((name) => chip(name, { sm: true, class: 'b-journal-card__tag' })),
        // A partly closed group of boxes already has a realised figure: what the
        // closed boxes earned. The P&L above stays a dash until the group is decided.
        ...(formatPartialPnl(trade) === null ? [] : [chip(formatPartialPnl(trade), {
          sm: true, class: `b-journal-card__tag${partialPnl(trade).rMultiple < 0 ? ' is-negative' : ''}`,
        })])),
      el('div', { class: 'b-journal-card__details' },
        levels.length ? el('div', { class: 'b-journal-card__levels' }, ...levels.map(([name, raw]) =>
          el('span', { class: 'b-journal-card__level' }, label(name), el('strong', { text: String(raw) })))) : null),
      trade.note ? el('div', { class: 'b-journal-card__level journal-note-row' }, label('Note'),
        el('p', { class: 'b-journal-card__note', dir: 'auto', text: trade.note })) : null,
      el('div', { class: 'b-journal-card__foot' },
        mono(String(trade.timeframe || '—').toUpperCase()),
        mono(String(data.folders.find((folder) => folder.id === trade.journal)?.name || trade.journal || 'live').toUpperCase())));
  }

  function metricTiles(info) {
    const ratio = info.profitFactor;
    const factorBars = ratio === null ? [] : [ratio / (ratio + 1), 1 / (ratio + 1)]
      .map((share) => Math.max(18, share * 100));
    const win = tile({ tone: 'lime', pad: 'lg', class: 'b-journal-metric b-journal-metric--win' },
      label('WIN RATE'),
      el('strong', { class: 'b-journal-metric__value', text: info.winRate === null ? '—' : `${Math.round(info.winRate)}%` }),
      el('div', { class: 'b-journal-metric__donut' },
        donut(info.winRate ?? 0, { value: '', thickness: 10, gap: 2,
          track: 'color-mix(in srgb, var(--on-accent) 18%, transparent)',
          parts: info.winRate === null ? [] : [{ value: info.winRate, color: 'var(--on-accent)' },
            { value: 100 - info.winRate, color: 'transparent' }] })));
    const factor = tile({ tone: 'navy', pad: 'lg', class: 'b-journal-metric b-journal-metric--factor' },
      label('PROFIT FACTOR'),
      el('strong', { class: 'b-journal-metric__value', text: ratio === null ? '—' : ratio.toFixed(2) }),
      factorBars.length ? el('div', { class: 'b-journal-metric__bars', 'aria-hidden': 'true' },
        ...factorBars.map((height, index) => el('span', {
          style: { height: `${height}%` }, class: index === 0 ? 'is-accent' : '',
        }))) : null);
    return el('div', { class: 'b-journal-metrics' }, win, factor);
  }

  function paint() {
    const oldTabs = page.querySelector('.b-journal-menu__tabs');
    const folderScroll = oldTabs?.scrollLeft ?? 0;
    const active = document.activeElement;
    const focusedSearch = page.querySelector('.b-filter-bar__search-input');
    const restoreSearch = focusedSearch === active ? [focusedSearch.selectionStart, focusedSearch.selectionEnd] : null;
    const restoreSelect = active?.closest?.('.b-region--filterbar') && active.tagName === 'SELECT'
      ? active.getAttribute('aria-label') : null;
    const restoreFolder = active?.classList?.contains('b-journal-menu__tab')
      ? active.textContent : null;
    const restoreMore = active?.classList?.contains('b-journal-more') ? page.querySelectorAll('.b-journal-card').length : null;
    const rows = visible();
    const shownRows = rows.slice(0, pageLimit);
    const hidden = Math.max(0, rows.length - shownRows.length);
    const info = summary();
    const folderName = data.folders.find((entry) => entry.id === journal)?.name;
    const folderBadge = journal === 'all' ? 'All time' : (folderName || journal);
    const moreTile = hidden ? tile({ dashed: true, pad: 'lg', class: 'b-journal-more',
      click: () => { pageLimit = rows.length; paint(); } },
      icon('plus', 18), label(`SHOW ${hidden} MORE DOSSIERS`)) : null;
    renderWorkspace(page, 'journal',
      region('heading', titleRow('Trade dossiers')),
      region('menu', tile({ wide: true, class: 'b-journal-menu' },
        el('div', { class: 'b-journal-menu__folder-row' },
          el('div', { class: 'b-journal-menu__tabs', role: 'group', tabindex: '0', 'aria-label': 'Journal folders, scroll horizontally' },
            ...[{ id: 'all', name: 'All' }, ...data.folders].map((entry) => el('button', {
              type: 'button', class: `b-journal-menu__tab${journal === entry.id ? ' is-active' : ''}`,
              'aria-pressed': String(journal === entry.id), text: entry.name,
              onClick: () => { journal = entry.id; resetCards(); reload(); },
            }))),
          el('button', { type: 'button', class: 'b-journal-menu__add-folder', 'aria-label': 'Add folder', onClick: manageSheet }, icon('plus', 19, { bare: true }))),
        btn('New trade', { icon: 'plus', bareIcon: true, wide: true, class: 'b-journal-menu__new', onClick: openNew }),
        btn('Analyze', { icon: 'journalAnalyze', bareIcon: true, variant: 'violet', wide: true, class: 'b-journal-menu__analyze', onClick: () => ctx.go('analysis') }),
        el('button', { type: 'button', class: 'b-journal-menu__manage', onClick: manageSheet },
          icon('sliders', 18, { bare: true }), el('span', { text: 'Manage' }), icon('chevronRight', 18, { bare: true })),
        el('div', { class: 'b-journal-menu__transfer' },
          btn('Export JSON', { icon: 'upload', bareIcon: true, variant: 'quiet', onClick: async () => {
            const answer = await report(ctx, () => getJournalExport(journal === 'all' ? '' : journal), 'Journal exported');
            if (answer.ok) download(`yildirim-journal-${new Date().toISOString().slice(0, 10)}.json`, answer.result);
          } }),
          btn('Import JSON', { icon: 'download', bareIcon: true, variant: 'quiet', onClick: () => importSheet() })))),
      region('hero', heroResult({
        value: info.net, label: `Net result · ${info.trades} trades`,
        badge: folderBadge, values: info.equity, tone: 'violet',
      })),
      region('metrics', metricTiles(info)),
      region('filterbar', el('div', { class: 'b-journal-filter-area' },
        journalFilterBar({ search, onSearch: value => { search = value; refine(); }, filters: [
          { label: 'Pair', options: [{ id: '', label: 'All pairs' }, ...[...new Set(data.trades.map(t => t.pair).filter(Boolean))].map(p => ({ id: p, label: p }))], value: pair, onChange: v => { pair = v; refine(); } },
          { label: 'Outcome', options: [{ id: '', label: 'All outcomes' }, ...['WIN', 'LOSS', 'BE', 'OPEN', 'ANALYSIS'].map(o => ({ id: o, label: o }))], value: outcome, onChange: v => { outcome = v; refine(); } },
          { label: 'Strategy', options: [{ id: '', label: 'All strategies' }, ...[...new Set([...data.strategies.map(s => s.name), ...data.trades.flatMap(strategyNames)])].filter(Boolean).map(name => ({ id: name, label: name }))], value: strategy, onChange: v => { strategy = v; refine(); } },
        ] }),
        el('div', { class: 'b-filter-bar b-journal-filter-area__extra' },
          journalDate('From', from, day => { from = day; refine(); }, { max: to }),
          journalDate('To', to, day => { to = day; refine(); }, { min: from }),
          journalFilterSelect({ label: 'Direction', options: [{ id: '', label: 'All directions' }, ...['Long', 'Short', 'Analysis'].map(d => ({ id: d, label: d }))], value: direction, onChange: v => { direction = v; refine(); } }),
          journalFilterSelect({ label: 'Sort', options: [{ id: 'newest', label: 'Newest' }, { id: 'oldest', label: 'Oldest' }, { id: 'best', label: 'Best' }, { id: 'worst', label: 'Worst' }, { id: 'pair', label: 'Pair' }], value: sort, onChange: v => { sort = v; refine(); } }),
          el('button', { type: 'button', class: 'b-filter-bar__select journal-filter-reset', text: 'Clear filters', onClick: () => {
            search = pair = outcome = direction = strategy = from = to = ''; sort = 'newest'; refine();
          } })))),
      region('dossiers', rows.length ? el('div', { class: 'b-list b-journal-list' },
        ...shownRows.map(dossierCard), moreTile)
        : tile({ wide: true, pad: 'lg' }, label('No dossiers match'), hint('Clear a filter or file the first one.'))));
    const newTabs = page.querySelector('.b-journal-menu__tabs');
    if (newTabs) {
      newTabs.scrollLeft = folderScroll;
      const updateScrollHint = () => {
        newTabs.classList.toggle('has-more', newTabs.scrollLeft + newTabs.clientWidth < newTabs.scrollWidth - 1);
      };
      newTabs.addEventListener('scroll', updateScrollHint, { passive: true });
      newTabs.addEventListener('keydown', event => {
        if (event.target !== newTabs || !['ArrowLeft', 'ArrowRight'].includes(event.key)) return;
        event.preventDefault();
        newTabs.scrollBy({ left: event.key === 'ArrowRight' ? 100 : -100, behavior: 'smooth' });
      });
      newTabs.addEventListener('wheel', event => {
        if (Math.abs(event.deltaY) <= Math.abs(event.deltaX)) return;
        const before = newTabs.scrollLeft;
        newTabs.scrollLeft += event.deltaY;
        if (newTabs.scrollLeft !== before) event.preventDefault();
      }, { passive: false });
      updateScrollHint();
    }
    if (restoreSearch) {
      const field = page.querySelector('.b-filter-bar__search-input');
      field?.focus(); field?.setSelectionRange(...restoreSearch);
    } else if (restoreSelect) {
      [...page.querySelectorAll('.b-region--filterbar select')]
        .find((field) => field.getAttribute('aria-label') === restoreSelect)?.focus();
    } else if (restoreFolder) {
      [...page.querySelectorAll('.b-region--menu button')]
        .find((button) => button.textContent === restoreFolder)?.focus();
    } else if (restoreMore != null) {
      page.querySelectorAll('.b-journal-card')[restoreMore]?.focus();
    }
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
        tile({ wide: true, pad: 'lg', class: 'b-manage-list' }, label('Folders'),
          continuous(folderName, btn('Add folder', { sm: true, icon: 'plus', onClick: () => act(() => createFolder(folderName.value.trim()), 'Folder created') })),
          ...data.folders.map((folder) => el('div', { class: 'b-row b-row--between' },
            el('span', { text: folder.name }),
            folder.builtin || folder.id === 'live' || folder.id === 'backtest' ? label('Built-in')
              : btn('Delete', { sm: true, variant: 'quiet', ariaLabel: `Delete folder ${folder.name}`, onClick: () => {
                if (!window.confirm(`Delete ${folder.name}? Its trades move to Live; no entries are deleted.`)) return;
                act(() => deleteFolder(folder.id), 'Folder deleted', () => {
                  if (journal === folder.id) { journal = 'live'; resetCards(); }
                });
              } })))),
        tile({ wide: true, pad: 'lg', class: 'b-manage-list' }, label('Strategies'),
          continuous(strategyName, btn('Add strategy', { sm: true, icon: 'plus', onClick: () => act(() => createStrategy(strategyName.value.trim()), 'Strategy added') })),
          ...data.strategies.map((entry) => el('div', { class: 'b-row b-row--between' },
            el('span', { text: entry.name }),
            btn('Delete', { sm: true, variant: 'quiet', ariaLabel: `Remove strategy ${entry.name}`, onClick: () => {
              if (!window.confirm(`Remove ${entry.name}? Existing trades keep this strategy name.`)) return;
              act(() => deleteStrategy(entry.name), 'Strategy deleted');
            } })))),
        tile({ tone: 'plum', wide: true, pad: 'lg' }, label('All dossiers'),
          hint('Deletes every trade on the phone. Export a backup first.'),
          btn('Clear all dossiers', { wide: true, variant: 'quiet', onClick: async () => {
            if (!window.confirm('Delete every trade dossier on the phone? This cannot be undone.')) return;
            await act(clearTrades, 'All dossiers deleted');
          } })));
    }
    async function act(call, message, afterSuccess = null) {
      const answer = await report(ctx, call, message);
      if (answer.ok) { afterSuccess?.(); await reload(); if (sheet.panel.isConnected) repaint(); }
    }
    repaint();
    return sheet;
  }

  await reload();
  if (ctx.parts[0] === 'new' || ctx.params?.new === '1') openTradeEditorSheet(ctx, null, reload);
  if (ctx.parts[0] === 'trade' && ctx.parts[1]) {
    const trade = data.trades.find((entry) => String(entry.id) === decodeURIComponent(ctx.parts[1]));
    if (trade) openDetail(trade);
  }
  off = [ctx.on?.('journal.changed', () => reload())].filter(Boolean);
  return { node: page, dispose: () => { disposed = true; off.forEach((dispose) => dispose()); } };
}
