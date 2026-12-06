import { journalDate } from '../journal-date.js';
import { t } from '../i18n.js';
/**
 * Journal — trades, strategies, the Analyze numbers and the JSON backup.
 *
 * Reads and writes go through `JournalRepository` on the phone: the same table,
 * the same image folder, the same export shape. A trade added here appears in the
 * app's journal (and vice versa) because both sides observe the same Room flow —
 * the `journal.changed` push this page listens to is that flow firing.
 */

import { openShareCard } from '../share-card.js';
import { api, query } from '../api.js';
import { formatPartialPnl, partialPnl } from '../journal-values.js';
import {
  button, card, chip, confirmAction, download, el, field, fmt, icon, iconButton, meter, modal, mono,
  pill, render, sectionLabel, state, toast,
} from '../ui.js';

// Decided results first, then the two undecided states. `OPEN` is a plan still on
// the chart and `ANALYSIS` a snapshot with no levels; mapping either of them to
// `BE` (which is a *closed* flat trade) is what made every idea from the chart
// read as a breakeven in the calendar and the win/loss split.
const OUTCOMES = ['WIN', 'LOSS', 'BE', 'OPEN', 'ANALYSIS'];
const DECIDED_OUTCOMES = ['WIN', 'LOSS', 'BE'];
const DIRECTIONS = ['Long', 'Short'];

export default async function journalView(ctx, container, feature) {
  const off = [];

  let trades = [];
  let strategies = [];
  let pairOptions = [];
  let stats = null;
  let filterPair = '';
  let filterOutcome = '';
  let filterDirection = '';
  let filterStrategy = '';
  let filterFrom = '';
  let filterTo = '';
  let sortOrder = 'newest';
  let searchText = '';
  // Scope: the live journal by default; 'all' means every journal. Matches
  // the phone list's folder tabs and the Analyze default.
  let journal = 'live';
  let folders = [];
  let creating = false;
  let exportScope = '';
  const tradeRows = el('div', { class: 'journal-trades' });
  const countLabel = mono('');
  const searchField = field({
    label: 'Search trades',
    placeholder: 'Search a pair, a note, a tag or a strategy — try tag:breakout -news',
    onInput: (value) => { searchText = value.toLowerCase().trim(); renderTrades(); },
  });

  const statsRoot = el('div', { class: 'stack' });
  const listRoot = el('div', { class: 'stack' });
  const strategyRoot = el('div', { class: 'stack' });
  const filterRoot = el('div', { class: 'journal-filters' });
  const backupRoot = el('div', { class: 'row row--wrap' });
  // The journal switch sits inline on the heading row, right after the
  // title — '+ New journal' leads, then the Live/Backtest/All track. The
  // create-a-journal row renders just below the heading.
  const scopeRoot = el('div', { class: 'journal-scope-bar' });
  const scopeCreateRoot = el('div', { class: 'stack journal-scope__create-wrap' });

  // Strategies belong beside the analysis, not under the last trade: the buckets the
  // numbers use are the same names the dossiers carry, so they are read together.
  render(container,
    el('div', { class: 'journal-heading' },
      sectionLabel('—', 'Journal'),
      el('div', { class: 'journal-heading__row' },
        el('h1', { class: 'display', text: 'Trade dossiers' }),
        scopeRoot)),
    scopeCreateRoot,
    card({ title: 'Net result · All time', rune: '𐰴' }, statsRoot),
    card({ title: 'Strategies', rune: '𐰴', actions: addStrategyButton() }, strategyRoot),
    card({ title: 'Find a dossier', rune: '𐰴', actions: countLabel }, searchField, filterRoot),
    card({ title: 'Trades', rune: '𐰴', actions: el('div', { class: 'row' }, backupRoot, addButton()) }, listRoot));

  async function load() {
    render(listRoot, state({ title: 'Loading the journal', spin: true }));
    try {
      const [tradePayload, strategyPayload, pairPayload, statsPayload, foldersPayload] = await Promise.all([
        api.get('/api/journal/trades'),
        api.get('/api/journal/strategies'),
        api.get('/api/journal/pairs'),
        api.get('/api/journal/stats' + query({ journal })),
        api.get('/api/journal/folders').catch(() => ({ folders: [] })),
      ]);
      trades = tradePayload.trades || [];
      strategies = (strategyPayload.strategies || []).map((strategy) => strategy.name);
      pairOptions = pairPayload.pairs || [];
      stats = statsPayload;
      folders = Array.isArray(foldersPayload) ? foldersPayload : (foldersPayload?.folders || []);
      paint();
    } catch (error) {
      render(listRoot, state({ title: 'Could not load the journal', text: error.message, tone: 'error' }));
    }
  }

  function paint() {
    render(listRoot, tradeRows);
    renderScope();
    renderStats();
    renderFilters();
    renderTrades();
    renderStrategies();
    renderBackup();
  }

  // ------------------------------------------------------------------ scope

  /** Rows of the journal currently in view — the scope chip narrows them. */
  function scopedTrades() {
    return journal === 'all' ? trades : trades.filter((trade) => (trade.journal || 'live') === journal);
  }

  function journalLabelOf(id) {
    if (id === 'all') return 'All journals';
    return folders.find((entry) => entry.id === id)?.name || id || 'Live';
  }

  function renderScope() {
    const list = folders.length ? folders : [{ id: 'live', name: 'Live' }, { id: 'backtest', name: 'Backtest' }];
    const segment = (entry) => chip(entry.name, {
      active: journal === entry.id,
      onClick: () => { if (journal !== entry.id) applyJournal(entry.id); },
    });
    const track = el('div', { class: 'journal-scope__track', role: 'tablist', 'aria-label': 'Journal' },
      ...list.map(segment),
      chip('All', { active: journal === 'all', onClick: () => { if (journal !== 'all') applyJournal('all'); } }));
    const selected = list.find((entry) => entry.id === journal);
    // '+ New journal' leads the track inline — the single-line heading row
    // reads: Trade dossiers  [ + New journal ][ Live | Backtest | All ]
    // (a custom journal also offers a trailing red Delete).
    const row = [chip(creating ? 'Cancel' : '+ New journal', { onClick: () => { creating = !creating; renderScope(); } }), track];
    if (selected && Number(selected.builtin) !== 1) {
      row.push(chip('Delete journal', { tone: 'red', onClick: deleteJournal }));
    }
    scopeRoot.replaceChildren(el('div', { class: 'journal-scope-bar__row' }, ...row));
    if (creating) {
      const nameField = field({ label: 'New journal', placeholder: 'e.g. Scalp live' });
      const addJournal = button('Add', { variant: 'ghost', icon: 'plus', onClick: async () => {
        const name = nameField.input.value.trim();
        if (!name) return;
        try {
          const created = await api.post('/api/journal/folders', { name });
          if (!folders.some((entry) => entry.id === created.id)) folders = [...folders, created];
          creating = false;
          applyJournal(created.id);
        } catch (error) { toast(error.message || 'Could not create the journal', { tone: 'error' }); }
      } });
      scopeCreateRoot.replaceChildren(el('div', { class: 'row row--wrap journal-scope__create' }, nameField, addJournal));
    } else {
      scopeCreateRoot.replaceChildren();
    }
  }

  async function applyJournal(id) {
    journal = id;
    renderScope();
    renderTrades();
    renderBackup();
    try {
      stats = await api.get('/api/journal/stats' + query({ journal: id }));
    } catch (error) {
      toast(error.message || 'Could not refresh the Analyze numbers', { tone: 'error' });
    }
    renderStats();
  }

  async function deleteJournal() {
    const target = folders.find((entry) => entry.id === journal);
    if (!target) return;
    const confirmed = await confirmAction({
      title: `Delete “${target.name}”?`,
      message: `Trades filed in “${target.name}” move to Live — no entries are deleted.`,
      confirmLabel: 'Delete journal',
      tone: 'danger',
    });
    if (!confirmed) return;
    try {
      await api.del(`/api/journal/folders/${encodeURIComponent(target.id)}`);
      folders = folders.filter((entry) => entry.id !== target.id);
      toast(`“${target.name}” deleted — its trades moved to Live`, { tone: 'ok' });
      applyJournal('live');
    } catch (error) {
      toast(error.message || 'Could not delete the journal', { tone: 'error' });
    }
  }

  // ------------------------------------------------------------------ stats

  function renderStats() {
    if (!stats) return;
    const decided = (stats.wins || 0) + (stats.losses || 0);
    const scopedTotal = scopedTrades().length;
    render(statsRoot,
      el('div', { class: 'journal-summary' },
        mono(`Net result · ${scopedTotal} trades · ${journalLabelOf(journal)}`),
        // The journal is percentage-denominated — net is a sum of percentages.
        el('div', { class: `journal-summary__net ${toneOfValue(stats.net)}`, text: `${fmt.signed(stats.net)}%` }),
        meter(decided ? stats.wins / decided : 0, 'up'),
        el('div', { class: 'grid grid--3' }, statCell('Trades', String(scopedTotal)), statCell('Win rate', stats.winRate == null ? '—' : `${stats.winRate}%`), statCell('W / L / BE', `${stats.wins || 0} / ${stats.losses || 0} / ${stats.breakeven || 0}`))),
      // The numbers live on their own page, so this is a link, not a mode: one
      // analysis in the dashboard, and the journal stays a table of trades.
      button('Open analysis', { icon: 'chart', onClick: () => { location.hash = '#/analysis'; } }));
  }

  function statCell(label, value, tone = '') {
    return el('div', { class: 'stat' },
      mono(label),
      el('span', { class: `stat__value${tone ? ` ${tone}` : ''}`, text: String(value) }));
  }

  /** The journal is percentage-denominated; a stored bare number is a percent. */
function formatPnlRaw(raw) {
  const text = String(raw == null ? '' : raw).trim();
  if (!text) return '—';
  const num = Number(text.replace(/[%٪\s,]/g, ''));
  const signed = /^[+-]/.test(text) ? text : (Number.isFinite(num) && num > 0 ? `+${text}` : text);
  return /[%٪]\s*$/.test(signed) ? signed : `${signed}%`;
}

/** The P&L to print for a trade: only a decided one has a realised result. */
function decidedPnl(trade) {
  const outcome = String(trade.outcome || trade.result || '').toUpperCase();
  if (!DECIDED_OUTCOMES.includes(outcome)) return null;
  const value = trade.pnlValue;
  return typeof value === 'number' && Number.isFinite(value) ? value : null;
}

function toneOfValue(value) {
    const number = Number(value);
    if (!Number.isFinite(number) || number === 0) return '';
    return number > 0 ? 'up' : 'down';
  }

  // ------------------------------------------------------------------ trades

  /**
   * The journal's search bar: a free-text query that understands a small grammar, and
   * the filters that used to be two rows of chips — now every field a dossier carries.
   * The counts and the list below it are the only things a change redraws, so typing
   * never rebuilds the inputs and the caret stays where it was.
   */
  function renderFilters() {
    const pairs = [...new Set(trades.map((trade) => trade.pair).filter(Boolean))].sort();
    const names = [...new Set([
      ...strategies,
      ...trades.flatMap((trade) => (trade.strategies || []).concat(trade.strategy ? [trade.strategy] : [])),
    ].filter(Boolean))].sort();

    const pick = (label, options, value, onPick) => field({ label, options, value, onChange: onPick });
    const date = (label, value, onPick) => journalDate(label, value, day => { onPick(day); renderFilters(); }, label === 'From' ? { max: filterTo } : { min: filterFrom });

    render(filterRoot,
      el('div', { class: 'journal-filters__grid' },
        pick('Pair', [['', 'All pairs'], ...pairs.map((pair) => [pair, pair])], filterPair, (value) => {
          filterPair = value; renderTrades();
        }),
        pick('Outcome', [['', 'Any outcome'], ...OUTCOMES.map((outcome) => [outcome, outcome])], filterOutcome, (value) => {
          filterOutcome = value; renderTrades();
        }),
        pick('Direction', [['', 'Both sides'], ...DIRECTIONS.map((side) => [side, side])], filterDirection, (value) => {
          filterDirection = value; renderTrades();
        }),
        pick('Strategy', [['', 'Any strategy'], ...names.map((name) => [name, name])], filterStrategy, (value) => {
          filterStrategy = value; renderTrades();
        }),
        date('From', filterFrom, (value) => { filterFrom = value; renderTrades(); }),
        date('To', filterTo, (value) => { filterTo = value; renderTrades(); }),
        pick('Sort', [['newest', 'Newest first'], ['oldest', 'Oldest first'], ['best', 'Best result'],
          ['worst', 'Worst result'], ['pair', 'Pair A–Z']], sortOrder, (value) => {
          sortOrder = value; renderTrades();
        })),
      el('div', { class: 'journal-filters__foot' },
        mono('pair: eurusd · tag: breakout · strategy: retest · dir: long · note: "two words" · -news'),
        button('Clear filters', {
          variant: 'quiet',
          onClick: () => {
            filterPair = ''; filterOutcome = ''; filterDirection = ''; filterStrategy = '';
            filterFrom = ''; filterTo = ''; sortOrder = 'newest'; searchText = '';
            searchField.input.value = '';
            renderFilters();
            renderTrades();
          },
        })));
  }

  /** The fields a `key:value` token may name. Anything else is part of the query text. */
  const SEARCH_FIELDS = ['pair', 'note', 'tag', 'tags', 'strategy', 'strategies', 'out', 'outcome', 'dir', 'direction', 'date'];

  /**
   * Split a query into tokens: spaces separate them, "quotes" keep a phrase whole, a
   * leading - excludes, and `key:value` narrows to one field. So `tag:breakout -news`
   * reads as "tagged breakout, and not the word news" — the two things a journal is
   * searched for, instead of one substring of everything.
   */
  function searchTokens() {
    return (searchText.match(/-?"[^"]*"|\S+/g) || [])
      .map((raw) => raw.replace(/"/g, ''))
      .map((raw) => {
        const negate = raw.startsWith('-') && raw.length > 1;
        let text = negate ? raw.slice(1) : raw;
        let field = null;
        const split = text.indexOf(':');
        if (split > 0) {
          const key = text.slice(0, split).toLowerCase();
          if (SEARCH_FIELDS.includes(key)) { field = key; text = text.slice(split + 1); }
        }
        return { text: text.toLowerCase(), negate, field };
      })
      .filter((token) => token.text);
  }

  /** Everything a dossier can be found by, once, with the tagged fields named. */
  function searchRecord(trade) {
    const tags = String(trade.tags || '').split(',').map((tag) => tag.trim()).filter(Boolean);
    const names = [...(trade.strategies || [])];
    if (trade.strategy && !names.includes(trade.strategy)) names.push(trade.strategy);
    const outcome = trade.outcome || trade.result || '';
    const direction = trade.direction || trade.side || '';
    const when = String(trade.journalDate || fmt.date(trade.createdAt) || '');
    return {
      pair: trade.pair || '',
      note: trade.note || '',
      tag: tags.join(' '),
      tags: tags.join(' '),
      strategy: names.join(' '),
      strategies: names.join(' '),
      out: outcome,
      outcome,
      dir: direction,
      direction,
      date: when,
      all: [trade.pair, trade.note, tags.join(' '), names.join(' '), outcome, direction, when]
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

  /** The order the list is read in. The dossier numbers never follow it. */
  function sortRows(rows) {
    const money = (trade) => {
      const parsed = Number(trade.pnlValue);
      if (Number.isFinite(parsed)) return parsed;
      const fallback = Number(String(trade.pnl ?? '').replace(/[%٪\s,]/g, ''));
      return Number.isFinite(fallback) ? fallback : 0;
    };
    switch (sortOrder) {
      case 'oldest': return [...rows].reverse();
      case 'best': return [...rows].sort((a, b) => money(b) - money(a));
      case 'worst': return [...rows].sort((a, b) => money(a) - money(b));
      case 'pair': return [...rows].sort((a, b) => String(a.pair || '').localeCompare(String(b.pair || '')));
      default: return rows;
    }
  }

  /**
   * The journal's own order, and the same one the phone uses: newest journal date first.
   * The number on a dossier is its place in this list, never its database row — a row id
   * keeps counting after a delete, which is why a journal that had one trade removed
   * started its next trade at #02.
   */
  function orderedTrades() {
    const effectiveDate = (trade) => trade.journalDate || fmt.date(trade.createdAt) || '';
    return [...trades].sort((a, b) =>
      String(effectiveDate(b)).localeCompare(String(effectiveDate(a))) ||
      (b.createdAt || 0) - (a.createdAt || 0) ||
      (b.id || 0) - (a.id || 0));
  }

  /** Dossier numbers for the whole journal: filtering never renumbers a trade. */
  function dossierNumbers() {
    return new Map(orderedTrades().map((trade, index) => [trade.id, index + 1]));
  }

  function dossierNumber(numbers, trade) {
    return String(numbers.get(trade.id) || 0).padStart(2, '0');
  }

  function visibleTrades() {
    const tokens = searchTokens();
    const rows = orderedTrades().filter((trade) => {
      const record = searchRecord(trade);
      if (filterPair && trade.pair !== filterPair) return false;
      if (filterOutcome && (trade.outcome || trade.result) !== filterOutcome) return false;
      if (filterDirection && record.dir !== filterDirection) return false;
      if (filterStrategy && !record.strategy.split(' ').includes(filterStrategy)) return false;
      if (journal !== 'all' && (trade.journal || 'live') !== journal) return false;
      if (filterFrom && record.date < filterFrom) return false;
      if (filterTo && record.date > filterTo) return false;
      return matchesSearch(trade, tokens);
    });
    return sortRows(rows);
  }

  function renderTrades() {
    const rows = visibleTrades();
    const scopedTotal = scopedTrades().length;
    countLabel.textContent = t(scopedTotal ? `${rows.length} of ${scopedTotal}` : '');
    render(tradeRows);
    if (!rows.length) {
      render(tradeRows, state({ title: trades.length ? 'No trade matches that filter' : 'The journal is empty', action: button('New trade', { icon: 'plus', onClick: () => openEditor(null) }) }));
      return;
    }
    // One dossier is one line of the journal: number, pair and the trade's own facts on
    // the header row, then its charts side by side across the full width — big enough to
    // read without opening the trade. The styles are the page's own; only the layout moved.
    const numbers = dossierNumbers();
    render(tradeRows, rows.map((trade) => tradeRow(trade, numbers)));
  }

  /** One dossier, on one line: the number and the trade's facts, then its charts. */
  function tradeRow(trade, numbers) {
    const images = trade.images || [];
    return el('article', { class: 'journal-trade' },
      el('div', { class: 'journal-trade__line' },
        el('span', { class: 'journal-trade__number', text: `#${dossierNumber(numbers, trade)}` }),
        el('h2', { class: 'journal-trade__pair', text: trade.pair }),
        pill(trade.outcome || trade.result),
        chip(trade.direction, { tone: trade.direction === 'Short' ? 'red' : 'up' }),
        journal === 'all' ? pill(journalLabelOf(trade.journal || 'live')) : null,
        el('span', { class: 'journal-trade__strategies', text: (trade.strategies || []).join(' · ') || trade.strategy || '—' }),
        mono(trade.journalDate || fmt.date(trade.createdAt)),
        el('span', { class: 'grow' }),
        // A P&L is only money once the trade closed. An entry still OPEN can carry
        // a number — older builds filed the plan's R:R here as a percent — and
        // printing it beside OPEN is what made a stopped trade look like a profit.
        // An entry made of several boxes that has partly closed already has a
        // realised figure — what the closed boxes earned — so it is printed beside
        // OPEN instead of a bare dash. The row's own P&L stays out of it.
        formatPartialPnl(trade) === null ? null : el('span', {
          class: `journal-trade__pnl journal-trade__pnl--partial ${toneOfValue(partialPnl(trade).rMultiple)}`,
          text: formatPartialPnl(trade),
        }),
        el('span', { class: `journal-trade__pnl ${toneOfValue(decidedPnl(trade))}`, text: decidedPnl(trade) == null ? '—' : `${fmt.signed(decidedPnl(trade))}%` })),
      el('div', { class: `journal-charts${images.length ? '' : ' journal-charts--empty'}` },
        images.length
          ? images.map((image, index) => chartFigure(image, index))
          : mono('No charts attached — Edit adds the 1m / 15m / 1h screenshots')),
      trade.note ? el('div', { class: 'journal-note', dir: 'auto' }, mono('Notes'), el('p', { text: trade.note, dir: 'auto' })) : null,
      el('div', { class: 'row row--wrap' },
        button('Share', { variant: 'ghost', icon: 'share', onClick: () => openShareCard(trade) }),
        button('View dossier', { icon: 'eye', onClick: () => openTrade(trade) }),
        button('Edit', { variant: 'ghost', icon: 'copy', onClick: () => openEditor(trade) }),
        button('Add image', { variant: 'ghost', icon: 'plus', onClick: () => openEditor(trade) }),
        button('Delete', { variant: 'ghost', icon: 'trash', onClick: () => remove(trade) })),
    );
  }

  /** One chart of a dossier row: the picture, then its slot and caption. */
  function chartFigure(image, index) {
    return el('figure', { class: 'journal-chart' },
      el('button', {
        class: 'journal-thumb', type: 'button', title: 'View full-size chart',
        onClick: () => openImage(image),
      }, el('img', { src: imageUrl(image), alt: image.caption || 'Chart', loading: 'lazy' })),
      el('figcaption', { class: 'journal-chart__label' },
        mono(chartSlotLabel(image, index)),
        image.caption ? el('span', { class: 'journal-chart__caption', text: image.caption, dir: 'auto' }) : null));
  }

  /** `01 · 1 MIN` — the same slot names the phone's card prints. */
  function chartSlotLabel(image, index) {
    const names = ['1 MIN', '15 MIN', '1 H'];
    const slot = Number.isInteger(image?.slot) && image.slot >= 0 ? image.slot : index;
    return `${String(slot + 1).padStart(2, '0')} · ${names[slot] || 'CHART'}`;
  }

  function imageUrl(image) {
    const source = image.url || image.src || '';
    return source.startsWith('/') ? api.url(source) : source;
  }

  function openImage(image) {
    const source = imageUrl(image);
    if (!source) return;
    const picture = el('img', { src: source, alt: image.caption || 'Journal chart' });
    const viewport = el('div', { class: 'journal-image-viewer' }, picture);
    const sizeButton = button('Actual size', { variant: 'ghost', onClick: () => {
      const actual = viewport.classList.toggle('journal-image-viewer--actual');
      sizeButton.querySelector('span').textContent = t(actual ? 'Fit to window' : 'Actual size');
      sizeButton.setAttribute('aria-pressed', String(actual));
    } });
    sizeButton.setAttribute('aria-pressed', 'false');
    picture.addEventListener('error', () => {
      render(viewport, state({ title: 'Could not load the image', text: 'Close this viewer and try again.', tone: 'error' }));
      sizeButton.disabled = true;
    }, { once: true });
    const viewer = modal({
      title: image.caption || 'Journal chart',
      body: [el('div', { class: 'row row--wrap' }, sizeButton), viewport],
    });
    viewer.node.querySelector('.modal').classList.add('modal--image');
  }

  function openTrade(trade) {
    const images = (trade.images || []).map((image) => el('button', {
      class: 'journal-thumb', type: 'button',
      title: 'View full-size chart', 'aria-label': image.caption || 'View full-size chart',
      onClick: () => openImage(image),
    }, el('img', { src: imageUrl(image), alt: image.caption || 'Journal image', loading: 'lazy' })));
    modal({
      title: `${trade.pair} · ${trade.direction}`,
      rune: '𐰴',
      body: [
        el('div', { class: 'trade-detail' },
          kvCell('Date', trade.journalDate),
          kvCell('Timeframe', trade.timeframe || '—'),
          kvCell('Entry', trade.entry || '—'),
          kvCell('Stop', trade.stop || '—'),
          // A plan has a target; only a settled trade has an exit. Printing
          // "Exit" for a number the price never reached is what made one entry
          // read as a take-profit that had already filled.
          ['WIN', 'LOSS', 'BE'].includes(trade.outcome || trade.result)
            ? kvCell('Exit', trade.exit || '—')
            : kvCell('Target', trade.target || '—'),
          // Same rule as the row: an undecided entry has no realised P&L, so the
          // cell shows a dash rather than a plan's own reward restated as money.
          kvCell('P/L', DECIDED_OUTCOMES.includes(String(trade.outcome || trade.result || '').toUpperCase())
            ? formatPnlRaw(trade.pnl)
            : '—'),
          kvCell('Risk', trade.risk || '—'),
          kvCell('Result', trade.result),
          kvCell('Strategies', (trade.strategies || []).join(', ') || '—'),
          kvCell('Tags', trade.tags || '—'),
          kvCell('Note', trade.note || '—')),
        images.length ? el('div', { class: 'trade-images' }, images) : null,
        mono(`stored ${fmt.dateTime(trade.createdAt)} · id ${trade.id}`),
      ],
      actions: [
        button('Share', { variant: 'ghost', icon: 'share', onClick: () => openShareCard(trade) }),
        button('Edit', { icon: 'copy', onClick: () => openEditor(trade) }),
      ],
    });
  }

  function kvCell(key, value) {
    return el('div', { class: 'kv' }, el('span', { class: 'kv__k', text: key }), el('span', { class: 'kv__v', text: value }));
  }

  async function remove(trade) {
    // A dossier carries screenshots and notes that cannot be recovered, so the
    // delete asks first — in the app's own card, not the browser's dialog.
    const confirmed = await confirmAction({
      title: 'Delete this trade?',
      message: `${trade.pair || 'This trade'}${trade.date ? ` · ${trade.date}` : ''} and its saved charts will be removed from the phone. This cannot be undone.`,
      confirmLabel: 'Delete',
    });
    if (!confirmed) return;
    try {
      await api.del(`/api/journal/trades/${trade.id}`);
      toast(`Deleted the ${trade.pair} trade`, { tone: 'ok' });
    } catch (error) {
      toast(error.message, { tone: 'error' });
    }
  }

  function addButton() {
    return button('Add trade', { icon: 'plus', onClick: () => openEditor(null) });
  }

  function openEditor(trade) {
    // JournalTradeForm on Android is the source of truth for fields and defaults.
    const now = new Date();
    const localDate = `${now.getFullYear()}-${String(now.getMonth() + 1).padStart(2, '0')}-${String(now.getDate()).padStart(2, '0')}`;
    const draft = {
      pair: trade?.pair || pairOptions[0] || '',
      journal: trade?.journal || (journal !== 'all' ? journal : 'live'),
      journalDate: trade?.journalDate || localDate,
      direction: trade?.direction || 'Long',
      // A new entry is undecided, not a win. Defaulting to WIN filed every
      // hand-typed trade as a profit, which is what made the journal count
      // everything as a win.
      result: trade?.outcome || trade?.result || 'OPEN',
      entry: trade?.entry || '', stop: trade?.stop || '',
      target: trade?.target || '', exit: trade?.exit || '',
      risk: trade?.risk || '', pnl: trade?.pnl || '', tags: trade?.tags || '', note: trade?.note || '',
    };
    const selected = new Set(trade ? (trade.strategies || []) : strategies.slice(0, 1));
    const slots = [null, null, null], overflow = [];
    (trade?.images || []).forEach((image, index) => {
      const slot = image.slot ?? index;
      if (slot >= 0 && slot < 3 && !slots[slot]) slots[slot] = { ...image, slot };
      else overflow.push({ ...image });
    });
    const revisions = [0, 0, 0];
    const pending = new Set();
    const error = el('div', { class: 'journal-editor__error', role: 'alert' });
    const fail = (text) => { error.textContent = t(text); };
    const choiceRow = (names, key) => {
      const row = el('div', { class: 'row row--wrap' });
      const paint = () => render(row, names.map((name) => chip(name, {
        active: draft[key] === name, onClick: () => { draft[key] = name; paint(); },
      })));
      paint(); return row;
    };
    const strategyRow = el('div', { class: 'row row--wrap' });
    const paintStrategies = () => render(strategyRow, [...new Set([...strategies, ...selected])].map((name) => chip(name, {
      active: selected.has(name), onClick: () => {
        if (selected.has(name)) selected.delete(name); else selected.add(name);
        paintStrategies();
      },
    })));
    paintStrategies();
    const journalList = folders.length ? folders : [{ id: 'live', name: 'Live' }, { id: 'backtest', name: 'Backtest' }];
    const journalRow = el('div', { class: 'row row--wrap' });
    const paintJournals = () => render(journalRow, journalList.map((entry) => chip(entry.name, {
      active: draft.journal === entry.id,
      onClick: () => { draft.journal = entry.id; paintJournals(); },
    })));
    paintJournals();
    // `.row--end` aligns this row's children on their bottom edge and gives the
    // field the leftover width, so the button sits on the input's baseline instead
    // of floating above it (the label line above the input was the whole offset).
    const quickStrategy = field({ label: 'Quick add strategy', placeholder: 'e.g. Supply zone' });
    quickStrategy.classList.add('journal-quick-add__field');
    const addStrategy = button('+ Add', { variant: 'ghost', onClick: async () => {
      const name = quickStrategy.input.value.trim();
      if (!name) return;
      addStrategy.disabled = true;
      try {
        await api.post('/api/journal/strategies', { name });
        if (!strategies.includes(name)) strategies.push(name);
        selected.add(name); quickStrategy.input.value = ''; fail('');
        paintStrategies(); renderStrategies();
      } catch (err) { fail(err.message); }
      finally { addStrategy.disabled = false; }
    } });
    const attachers = [];
    const imageCards = slots.map((_, index) => {
      const preview = el('div', { class: 'journal-editor__preview' });
      const caption = field({ label: 'Caption · 0/120', value: slots[index]?.caption || '', onInput: (value) => {
        const clean = value.slice(0, 120);
        caption.input.value = clean;
        caption.querySelector('.field__label').textContent = t(`Caption · ${clean.length}/120`);
        if (slots[index]) slots[index].caption = clean;
      } });
      caption.input.maxLength = 120;
      caption.querySelector('.field__label').textContent = t(`Caption · ${caption.input.value.length}/120`);
      const paintPreview = () => render(preview, slots[index]
        ? el('button', { class: 'journal-thumb', type: 'button', title: 'View full-size chart', onClick: () => openImage(slots[index]) },
          el('img', { src: imageUrl(slots[index]), alt: caption.input.value || 'Journal chart' }))
        : mono('no image'));
      const link = field({ label: 'Or paste image link', placeholder: 'https://…',
        value: /^https?:\/\//i.test(slots[index]?.src || '') ? slots[index].src : '',
        onInput: (value) => {
          revisions[index]++;
          const source = value.trim();
          slots[index] = /^https?:\/\//i.test(source) ? { src: source, caption: caption.input.value, slot: index } : null;
          paintPreview();
        },
      });
      // Icon + action only: the box is self-explanatory; extra prose used to
      // wrap into a clipped tower of text inside a tiny button.
      const dropAction = el('span', { class: 'journal-drop__action', text: 'Browse' });
      const drop = el('label', { class: 'journal-drop', 'aria-label': 'Choose chart image' },
        el('span', { class: 'journal-drop__icon' }, icon('upload', 16)),
        dropAction);
      const file = el('input', {
        type: 'file',
        class: 'journal-drop__input',
        accept: 'image/*',
        'aria-label': `Choose file for chart ${index + 1}`,
        onChange: (event) => readImage(event.target.files?.[0]),
      });
      drop.appendChild(file);
      const readImage = (picked) => {
        if (!picked) return;
        const revision = ++revisions[index];
        const reader = new FileReader(); pending.add(reader);
        reader.onload = () => {
          if (revisions[index] !== revision) return;
          const src = String(reader.result || '');
          if (src.length > 4_000_000) { fail('Image too large — choose a file smaller than 3 MB.'); return; }
          slots[index] = { src, caption: caption.input.value, slot: index };
          link.input.value = ''; paintPreview(); paintDrop(picked.name); fail('');
        };
        reader.onerror = () => fail('Could not read the selected image. Try again.');
        reader.onloadend = () => pending.delete(reader);
        reader.readAsDataURL(picked);
      };
      const paintDrop = (name = '') => {
        const filled = Boolean(slots[index]?.src);
        drop.dataset.state = filled ? 'filled' : 'empty';
        dropAction.textContent = t(filled ? 'Replace' : 'Browse');
      };
      ['dragenter', 'dragover'].forEach((type) => drop.addEventListener(type, (event) => {
        event.preventDefault();
        drop.classList.add('journal-drop--over');
      }));
      ['dragleave', 'drop'].forEach((type) => drop.addEventListener(type, (event) => {
        event.preventDefault();
        drop.classList.remove('journal-drop--over');
      }));
      drop.addEventListener('drop', (event) => readImage(event.dataTransfer?.files?.[0]));
      attachers[index] = readImage;
      paintPreview();
      paintDrop();
      return el('section', { class: 'journal-editor__image' },
        sectionLabel('', ['01 — 1MIN CHART', '02 — 15MIN CHART', '03 — 1H CHART'][index]),
        preview, drop, link, caption,
        button('Clear image', { variant: 'ghost', onClick: () => {
          revisions[index]++; slots[index] = null; link.input.value = ''; file.value = ''; caption.input.value = '';
          caption.querySelector('.field__label').textContent = t('Caption · 0/120'); paintPreview(); paintDrop();
        } }));
    });
    const body = el('div', { class: 'stack journal-editor' },
      mono('Images optional · saved locally'),
      sectionLabel('', 'Journal'), journalRow,
      field({ label: 'Pair', value: draft.pair, options: [...new Set([...pairOptions, draft.pair])].map((pair) => [pair, pair]), onChange: (value) => { draft.pair = value; } }),
      field({ label: 'Date', value: draft.journalDate, placeholder: 'YYYY-MM-DD', onInput: (value) => { draft.journalDate = value; } }),
      sectionLabel('', 'Direction'), choiceRow(DIRECTIONS, 'direction'),
      sectionLabel('', 'Outcome'), choiceRow(OUTCOMES, 'result'),
      sectionLabel('', 'Strategies · pick one or more'), strategyRow,
      mono('Tap to select multiple — at least one required.'),
      el('div', { class: 'row row--end' }, quickStrategy, addStrategy),
      el('div', { class: 'row' },
        field({ label: 'Entry', value: draft.entry, placeholder: '4140.25', onInput: (value) => { draft.entry = value; } }),
        field({ label: 'Stop', value: draft.stop, placeholder: '4130.00', onInput: (value) => { draft.stop = value; } })),
      el('div', { class: 'row' },
        field({ label: 'Target', value: draft.target, placeholder: '4162.50', onInput: (value) => { draft.target = value; } }),
        field({ label: 'Exit', value: draft.exit, placeholder: '4162.50', onInput: (value) => { draft.exit = value; } }),
        field({ label: 'Risk', value: draft.risk, placeholder: '1:2', onInput: (value) => { draft.risk = value; } })),
      field({ label: 'PnL', value: draft.pnl, placeholder: '+2, -1.5', onInput: (value) => { draft.pnl = value; } }),
      field({ label: 'Tags', value: draft.tags, placeholder: 'breakout, london, retest', onInput: (value) => { draft.tags = value; } }),
      field({ label: 'Notes', value: draft.note, rows: 3, placeholder: 'Plan, execution, mistake, lesson… text-only trades need notes', onInput: (value) => { draft.note = value; } }),
      el('div', { class: 'journal-editor__images' }, imageCards),
      mono('Images are local. Backups embed image data so the JSON stays self-contained.'), error);
    // Clipboard images paste into the first free chart slot — the same path as
    // the file picker. Text pastes fall through to the focused field as usual.
    body.addEventListener('paste', (event) => {
      const items = Array.from(event.clipboardData?.items || [])
        .filter((item) => item.type && item.type.startsWith('image/'));
      if (!items.length) return;
      const picked = items.map((item) => item.getAsFile?.()).find(Boolean);
      if (!picked) return;
      event.preventDefault();
      const free = slots.findIndex((slot) => !slot);
      const target = free === -1 ? 0 : free;
      attachers[target]?.(picked);
    });
    const dialog = modal({
      title: trade ? 'Edit trade dossier' : 'New trade dossier', rune: '𐰴', body,
      actions: [button('Cancel', { variant: 'quiet', onClick: () => dialog.close() }),
        button('Save dossier', { icon: 'check', onClick: async (event) => {
          const date = draft.journalDate.trim();
          const parsed = new Date(`${date}T00:00:00Z`);
          if (!/^\d{4}-\d{2}-\d{2}$/.test(date) || !Number.isFinite(parsed.getTime()) || parsed.toISOString().slice(0, 10) !== date) return fail('Enter a valid date in YYYY-MM-DD format');
          if (!selected.size) return fail('Pick at least one strategy — or Quick add one.');
          if (pending.size) return fail('Wait for the selected images to finish loading.');
          if (!draft.note.trim() && !slots.some((image) => image?.src)) return fail('Add notes or at least one chart — text-only trades need notes.');
          const target = event.currentTarget; target.disabled = true; fail('');
          const payload = {
            ...draft, journalDate: date, pnl: draft.pnl.trim(), tags: draft.tags.trim(), note: draft.note.trim(),
            strategies: [...selected],
            images: [...slots.filter(Boolean), ...overflow].map((image) => ({ src: image.src, caption: image.caption || '', slot: image.slot ?? null })),
          };
          if (!trade) payload.createdAt = Date.now();
          // Omitted legacy fields and original creation time are preserved on PUT.
          try {
            if (trade) await api.put(`/api/journal/trades/${trade.id}`, payload);
            else await api.post('/api/journal/trades', payload);
            dialog.close(); toast(trade ? 'Trade saved' : 'Trade added', { tone: 'ok' });
          } catch (err) { fail(err.message); target.disabled = false; }
        } }),
      ],
    });
  }

  // -------------------------------------------------------------- strategies

  function renderStrategies() {
    // One capsule per strategy: the name and its own delete action. They used to
    // be a chip plus a separate round icon, so each name looked like two controls
    // and the row's baseline wandered between them.
    render(strategyRoot,
      strategies.length
        ? el('div', { class: 'row row--wrap' }, strategies.map((name) => el('span', { class: 'strategy-chip' },
          el('span', { class: 'strategy-chip__name', dir: 'auto', text: name }),
          iconButton('trash', { title: `Delete ${name}`, danger: true, onClick: () => deleteStrategy(name) }))))
        : state({ title: 'No strategies yet', text: 'Strategies group trades in the Analyze buckets.' }));
  }

  function addStrategyButton() {
    return button('Add strategy', {
      variant: 'ghost',
      icon: 'plus',
      onClick: () => {
        const name = window.prompt('Strategy name');
        if (!name) return;
        api.post('/api/journal/strategies', { name: name.trim() })
          .then(() => toast(`Strategy '${name.trim()}' added`, { tone: 'ok' }))
          .catch((error) => toast(error.message, { tone: 'error' }));
      },
    });
  }

  async function deleteStrategy(name) {
    const confirmed = await confirmAction({
      title: 'Remove this strategy?',
      message: `Trades filed under “${name}” keep the name — the list just stops offering it.`,
      confirmLabel: 'Remove',
    });
    if (!confirmed) return;
    try {
      await api.del(`/api/journal/strategies/${encodeURIComponent(name)}`);
      toast(`Strategy '${name}' deleted`, { tone: 'ok' });
    } catch (error) {
      toast(error.message, { tone: 'error' });
    }
  }

  // ------------------------------------------------------------------ backup

  const scopeExportOptions = () => [['', 'All journals'], ...folders.map((folder) => [folder.id, folder.name])];
  // A bare toolbar select, not a labelled field — the label made the control
  // sit taller than the Export/Import buttons next to it and broke the row.
  const exportScopeSelect = el('select', { class: 'journal-export-scope', 'aria-label': 'Export scope' },
    ...scopeExportOptions().map(([value, label]) => el('option', { value, text: label })));
  exportScopeSelect.addEventListener('change', () => { exportScope = exportScopeSelect.value; });
  const syncExportScope = () => { exportScopeSelect.value = exportScope; };
  const exportButton = button('Export', {
    variant: 'quiet',
    icon: 'download',
    onClick: async (event) => {
      event.currentTarget.disabled = true;
      const scoped = exportScope.trim();
      const suffix = scoped ? `?journal=${encodeURIComponent(scoped)}` : '';
      const tag = scoped ? `-${scoped.replace(/[^a-z0-9-]+/gi, '-').replace(/^-+|-+$/g, '').toLowerCase()}` : '';
      try {
        const text = await api.text('/api/journal/export' + suffix);
        download(`yildirim-journal${tag}-${new Date().toISOString().slice(0, 10)}.json`, text);
        toast('Journal exported', { tone: 'ok' });
      } catch (error) {
        toast(error.message, { tone: 'error' });
      } finally {
        event.currentTarget.disabled = false;
      }
    },
  });
  const importButton = 
    button('Import', {
      variant: 'quiet',
      icon: 'upload',
      onClick: () => {
        const input = el('input', {
          type: 'file',
          accept: 'application/json,.json',
          style: { display: 'none' },
          onChange: async (event) => {
            const file = event.target.files?.[0];
            if (!file) return;
            try {
              const text = await file.text();
              const result = await api.post('/api/journal/import', JSON.parse(text));
              toast(result.message || 'Imported', { tone: 'ok' });
              await load();
            } catch (error) {
              toast(error.message, { tone: 'error', title: 'Import failed' });
            }
          },
        });
        document.body.appendChild(input);
        input.click();
        input.remove();
      },
    });
  const renderBackup = () => {
    // The toolbar select is rebuilt only to follow the journal list; the
    // selection itself lives in `exportScope`.
    exportScopeSelect.replaceChildren(...scopeExportOptions().map(([value, label]) => el('option', { value, text: label })));
    syncExportScope();
    render(backupRoot, exportScopeSelect, exportButton, importButton);
  };

  off.push(ctx.bus.on('journal.changed', async (data) => {
    if (!data) return;
    trades = data.trades || trades;
    renderFilters();
    renderTrades();
    try {
      stats = await api.get('/api/journal/stats');
      renderStats();
    } catch {
      /* the list is already up to date; stats follow on the next change */
    }
  }));

  off.push(ctx.bus.on('strategies.changed', (data) => {
    if (!data) return;
    strategies = (data.strategies || []).map((strategy) => strategy.name);
    renderStrategies();
  }));

  await load();

  return () => off.forEach((dispose) => dispose());
}

function header(feature) {
  return el('div', { class: 'stack', style: { gap: '4px' } },
    sectionLabel(feature.rune || '𐰴', feature.title || 'Journal'),
    el('div', { class: 'row row--wrap' },
      el('span', { class: 'hint grow', text: feature.summary || '' }),
      pill(`mirrors ${feature.screen || 'JournalScreen'}`)));
}
