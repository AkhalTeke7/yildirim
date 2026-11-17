/** Analyze uses the phone's statistics, presented in the phone's Bento cards.
 * The browser never invents a curve, strategy, result or calendar entry. */
import { region, renderWorkspace } from '../desktop.js';
import { getStats, getTrades, getFolders, getStrategies, getJournalPairs } from '../actions.js';
import { openCalendarDaySheet } from '../flows.js';
import { finiteNumber, tradeOutcome } from '../../journal-values.js';
import {
  bar, btn, calendarGrid, chip, circleBtn, donut, el, histogram, hint, input, label,
  mono, scrollRow, select, svgEl, streak, tile, titleRow,
} from '../kit.js';

const RANGES = [{ id: 7, label: '7D' }, { id: 30, label: '30D' }, { id: 90, label: '90D' }, { id: 0, label: 'ALL' }];
const OUTCOMES = ['WIN', 'LOSS', 'BE', 'OPEN', 'ANALYSIS'];
const TABS = [{ id: 'overview', label: 'Overview' }, { id: 'calendar', label: 'Calendar' }, { id: 'breakdown', label: 'Breakdown' }];
const normalTab = (id) => id === 'outcomes' ? 'overview' : id === 'patterns' ? 'breakdown'
  : TABS.some((item) => item.id === id) ? id : 'overview';
const number = (value) => finiteNumber(value);
const count = (value) => Math.max(0, number(value) ?? 0);
const percent = (value, digits = 2) => {
  const n = number(value);
  return n === null ? '—' : `${n >= 0 ? '+' : ''}${n.toFixed(digits)}%`;
};
const fixed = (value, digits = 2, suffix = '') => {
  const n = number(value);
  return n === null ? '—' : `${n.toFixed(digits)}${suffix}`;
};
const localDate = (date) => `${date.getFullYear()}-${String(date.getMonth() + 1).padStart(2, '0')}-${String(date.getDate()).padStart(2, '0')}`;

function statCard(tone, name, value, detail, decoration = null) {
  return tile({ tone, pad: 'lg', class: 'b-analysis-metric' },
    el('div', { class: 'b-analysis-metric__head' }, label(name), decoration),
    el('strong', { class: 'b-analysis-metric__value', text: value, title: value }),
    detail ? el('span', { class: 'b-analysis-metric__detail', text: detail }) : null);
}

/** One point per filtered journal record, taken from the phone's realised P&L
 * series. Values are percentage points, not an invented account balance. */
function realisedCurve(values) {
  if (values.length < 2) return hint('No journal entries in this selection.');
  const low = Math.min(0, ...values), high = Math.max(0, ...values);
  const padding = high === low ? 0.5 : (high - low) * 0.08;
  const bottom = low - padding, top = high + padding;
  const ticks = high === low ? [0] : [...new Set([high, 0, low])];
  const chart = svgEl('svg', { class: 'b-realised-curve__svg', viewBox: '0 0 600 130',
    role: 'img', 'aria-label': `Cumulative realised P and L in percentage points, ${values.length - 1} journal records, ending ${percent(values.at(-1))}` });

  // The old fixed viewBox was stretched to every desktop width with
  // preserveAspectRatio="none". That also stretched SVG text and distorted the
  // curve. Redraw in the chart's measured CSS-pixel coordinate space instead:
  // it keeps the same full-width plot and height while preserving glyph shape,
  // stroke weight, and the data's actual vertical scale at every breakpoint.
  const draw = (width, height) => {
    const left = 46, right = Math.max(left + 1, width - 10);
    const topY = 10, bottomY = Math.max(topY + 1, height - 10);
    const x = (index) => left + index / (values.length - 1) * (right - left);
    const y = (value) => topY + (top - value) / (top - bottom) * (bottomY - topY);
    const path = values.map((value, index) => `${index ? 'L' : 'M'}${x(index).toFixed(2)},${y(value).toFixed(2)}`).join(' ');
    chart.setAttribute('viewBox', `0 0 ${width} ${height}`);
    chart.replaceChildren(
      ...ticks.flatMap((tick) => [
        svgEl('line', { x1: left, y1: y(tick), x2: right, y2: y(tick), stroke: 'currentColor',
          'stroke-opacity': tick === 0 ? '.48' : '.18', 'stroke-dasharray': tick === 0 ? '4 4' : null }),
        svgEl('text', { x: left - 6, y: y(tick) + 3, 'text-anchor': 'end', fill: 'currentColor', 'font-size': '10' }, `${tick.toFixed(2)}`),
      ]),
      svgEl('path', { d: path, fill: 'none', stroke: 'var(--accent)', 'stroke-width': 2.5,
        'stroke-linecap': 'round', 'stroke-linejoin': 'round' }),
      svgEl('circle', { cx: x(values.length - 1), cy: y(values.at(-1)), r: 3.5, fill: 'var(--accent)' }));
  };
  draw(600, 130);
  if (typeof ResizeObserver === 'function') {
    const observer = new ResizeObserver(([entry]) => {
      const { width, height } = entry.contentRect;
      if (width > 0 && height > 0) draw(width, height);
    });
    observer.observe(chart);
  }
  return el('div', { class: 'b-realised-curve' },
    el('div', { class: 'b-realised-curve__heading' }, mono('CUMULATIVE REALISED P&L · % POINTS'), mono(`END ${percent(values.at(-1))}`)),
    chart,
    el('div', { class: 'b-realised-curve__axis' }, mono('START · 0'), mono(`${values.length - 1} JOURNAL RECORDS`)));
}

function bucketList(entries, empty = 'No results yet.') {
  const rows = Array.isArray(entries) ? entries : [];
  if (!rows.length) return hint(empty);
  const maximum = Math.max(1, ...rows.map((entry) => Math.abs(number(entry.pnl) ?? 0)));
  return el('div', { class: 'b-analysis-buckets' }, ...rows.map((entry) => {
    const pnl = number(entry.pnl);
    return el('div', { class: 'b-analysis-bucket' },
      el('div', { class: 'b-analysis-bucket__line' },
        el('strong', { text: entry.label || '—' }),
        el('span', { class: pnl !== null && pnl < 0 ? 'is-negative' : 'is-positive', text: percent(pnl) })),
      el('div', { class: 'b-analysis-bucket__track', 'aria-hidden': 'true' },
        el('span', { class: pnl !== null && pnl < 0 ? 'is-negative' : 'is-positive',
          style: { width: `${pnl === null ? 0 : Math.min(100, Math.abs(pnl) / maximum * 100)}%` } })),
      el('small', { text: `${count(entry.count)} trades · ${count(entry.wins)}W ${count(entry.losses)}L ${count(entry.breakeven)}BE` }));
  }));
}

export default async function analysisView(ctx) {
  const page = el('div', { class: 'b-stack b-analysis-page' });
  // The phone's Analyze starts with all-time Live trades. Shorter ranges remain
  // available here, but must be an explicit choice rather than a hidden mismatch.
  let days = 0;
  let journal = 'live';
  let pair = '', outcome = '', strategy = '', search = '';
  let tab = normalTab(ctx.parts?.[0]);
  let stats = {}, trades = [], folders = [], strategies = [], pairs = [];
  let month = new Date().getMonth(), year = new Date().getFullYear();
  let searchTimer = 0, generation = 0, disposed = false, searchInput = null;
  let off = [];

  async function reload() {
    const ticket = ++generation;
    page.setAttribute('aria-busy', 'true');
    try {
      const [statsPayload, tradePayload, folderPayload, strategyPayload, pairPayload] = await Promise.all([
        getStats({ days: days || '', journal, pair, outcome, strategy, search }),
        getTrades(), getFolders(), getStrategies(), getJournalPairs(),
      ]);
      if (disposed || ticket !== generation) return;
      stats = statsPayload || {};
      trades = tradePayload.trades || [];
      folders = folderPayload.folders || [];
      strategies = (strategyPayload.strategies || []).map((entry) => typeof entry === 'string' ? entry : entry.name).filter(Boolean);
      pairs = pairPayload.pairs || [];
      paint();
    } finally {
      if (!disposed && ticket === generation) page.removeAttribute('aria-busy');
    }
  }
  function requestReload(delay = 0) {
    generation += 1; // Invalidate an older request immediately, including during debounce.
    window.clearTimeout(searchTimer);
    const run = () => reload().catch((error) => ctx.toast?.(error?.message || String(error), { tone: 'error' }));
    if (delay) searchTimer = window.setTimeout(run, delay); else run();
  }
  function tradeDate(trade) {
    if (trade.journalDate) return String(trade.journalDate).slice(0, 10);
    const date = trade.createdAt ? new Date(trade.createdAt) : null;
    return date && !Number.isNaN(date.getTime()) ? localDate(date) : '';
  }
  function matchingTrades() {
    // The same phone-side selection that produced the stats, including its
    // timezone and search grammar. Older endpoints omit IDs, so keep their
    // original substring/date fallback for backwards compatibility.
    if (Array.isArray(stats.tradeIds)) {
      const ids = new Set(stats.tradeIds.map(String));
      return trades.filter((trade) => ids.has(String(trade.id)));
    }
    const threshold = new Date();
    threshold.setDate(threshold.getDate() - Math.max(0, days - 1));
    const since = days ? localDate(threshold) : '';
    return trades.filter((trade) => {
      if (journal !== 'all' && trade.journal !== journal) return false;
      if (since && tradeDate(trade) < since) return false;
      if (pair && trade.pair !== pair) return false;
      if (outcome && tradeOutcome(trade) !== outcome) return false;
      const names = Array.isArray(trade.strategies) && trade.strategies.length
        ? trade.strategies : String(trade.strategy || '').split(',').map((name) => name.trim());
      if (strategy && !names.includes(strategy)) return false;
      if (search && ![trade.pair, trade.note, trade.tags, trade.strategy, names.join(' ')]
        .join(' ').toLowerCase().includes(search.toLowerCase())) return false;
      return true;
    });
  }
  function filterSelect(text, options, value, onChange) {
    const icons = { Pair: 'markets', Outcome: 'tick', Strategy: 'tag' };
    const control = select(options, value, (next) => { onChange(next); requestReload(); },
      { ariaLabel: text, icon: icons[text] });
    control.inputEl.dataset.focusKey = `filter-${text}`;
    return el('div', { class: 'b-analysis-filter' }, label(text), control);
  }
  function scopeChip(text, key, active, onClick) {
    const control = chip(text, { active, onClick });
    control.dataset.focusKey = key;
    control.setAttribute('aria-pressed', String(active));
    return control;
  }
  function navigation() {
    return el('div', { class: 'b-segment b-analysis-tabs', role: 'tablist', 'aria-label': 'Analysis pages' },
      ...TABS.map((item) => el('button', { type: 'button', role: 'tab', class: `b-segment__item${tab === item.id ? ' is-active' : ''}`,
        'aria-selected': String(tab === item.id), dataset: { focusKey: `tab-${item.id}` }, text: item.label,
        onClick: () => { tab = item.id; paint(); page.querySelector(`[data-focus-key="tab-${item.id}"]`)?.focus({ preventScroll: true }); },
      })));
  }
  function filters() {
    searchInput = input({ value: search, label: 'Search trades', placeholder: 'Pair, strategy, notes…', onInput: (value) => {
      search = value; requestReload(300);
    } });
    searchInput.inputEl.dataset.focusKey = 'analysis-search';
    return tile({ wide: true, pad: 'lg', class: 'b-analysis-filters' },
      el('div', { class: 'b-analysis-filter' }, label('Search'), searchInput),
      filterSelect('Pair', [{ id: '', label: 'All pairs' }, ...pairs.map((p) => ({ id: p, label: p }))], pair, (value) => { pair = value; }),
      filterSelect('Outcome', [{ id: '', label: 'All outcomes' }, ...OUTCOMES.map((o) => ({ id: o, label: o }))], outcome, (value) => { outcome = value; }),
      filterSelect('Strategy', [{ id: '', label: 'All strategies' }, ...strategies.map((s) => ({ id: s, label: s }))], strategy, (value) => { strategy = value; }));
  }
  function overview() {
    const wins = count(stats.wins), losses = count(stats.losses), even = count(stats.breakeven);
    const decided = wins + losses + even, winRate = number(stats.winRate);
    const equity = Array.isArray(stats.equity) ? stats.equity.map(number).filter((n) => n !== null) : [];
    const factor = number(stats.profitFactor);
    const hero = tile({ tone: 'violet', wide: true, art: 'ab', pad: 'lg', class: 'b-analysis-hero' },
      el('div', { class: 'b-analysis-hero__head' }, label(`Net result · ${days ? `${days} days` : 'all time'}`),
        chip(`${count(stats.totalTrades ?? stats.trades)} trades`, { active: true, sm: true })),
      el('strong', { class: 'b-analysis-hero__value', text: percent(stats.net) }),
      realisedCurve(equity));
    const ring = donut(winRate ?? 0, { value: '', thickness: 10, track: 'color-mix(in srgb, var(--on-accent) 20%, transparent)',
      parts: winRate === null ? [] : [{ value: winRate, color: 'var(--on-accent)' }, { value: Math.max(0, 100 - winRate), color: 'transparent' }] });
    const metrics = el('div', { class: 'b-analysis-metrics' },
      statCard('lime', 'Win rate', winRate === null ? '—' : `${Math.round(winRate)}%`, `${wins}W · ${losses}L · ${even}BE`,
        el('div', { class: 'b-analysis-metric__ring' }, ring)),
      statCard('navy', 'Profit factor', fixed(factor), `${percent(stats.grossProfit, 0)} won · ${percent(number(stats.grossLoss) === null ? null : -Number(stats.grossLoss), 0)} lost`,
        factor === null ? null : bar(Math.min(100, Math.max(0, factor / 5 * 100)))),
      statCard('teal', 'Expectancy', percent(stats.expectancy), '% per trade'),
      statCard('plum', 'Average R', fixed(stats.avgR, 2, '×'), `${count(stats.rTrades)} trades with risk`));
    const outcomes = tile({ wide: true, pad: 'lg', art: 'a', class: 'b-analysis-outcomes' },
      el('div', { class: 'b-row b-row--between' }, label('Outcomes'), mono(`${decided} decided`)),
      el('div', { class: 'b-analysis-outcomes__body' },
        donut(0, { value: String(decided), label: 'DECIDED', parts: [
          { value: wins, color: 'var(--accent)' }, { value: losses, color: 'var(--rose)' }, { value: even, color: 'var(--ink-dim)' },
        ] }),
        el('div', { class: 'b-analysis-outcomes__legend' }, ...[['WIN', wins, 'win'], ['LOSS', losses, 'loss'], ['BE', even, 'even']].map(([name, value, color]) =>
          el('div', { class: 'b-analysis-outcome' }, el('i', { class: `b-analysis-outcome__dot is-${color}` }),
            el('span', { text: name }), el('strong', { text: value }),
            el('small', { text: decided ? `${Math.round(value / decided * 100)}%` : '—' }))))));
    const directions = tile({ wide: true, tone: 'teal', art: 'ab', pad: 'lg', class: 'b-analysis-direction' }, label('Long / short'),
      ...[['LONG', stats.longCount, stats.longWinRate, stats.longPnl], ['SHORT', stats.shortCount, stats.shortWinRate, stats.shortPnl]].map(([name, total, rate, pnl]) =>
        el('div', { class: 'b-analysis-direction__row' },
          el('div', { class: 'b-row b-row--between' }, mono(`${name} · ${count(total)} TRADES`), mono(rate == null ? '— WIN' : `${Math.round(rate)}% WIN`)),
          rate == null ? null : bar(Math.min(100, Math.max(0, Number(rate)))),
          el('span', { class: 'b-analysis-direction__pnl', text: `NET ${percent(pnl)}` }))));
    const extremes = el('div', { class: 'b-analysis-extremes' },
      statCard('lime', 'Best trade', stats.best ? percent(stats.best.pnl) : '—', stats.best?.pair || '—'),
      statCard('plum', 'Worst trade', stats.worst ? percent(stats.worst.pnl) : '—', stats.worst?.pair || '—'));
    const extras = tile({ wide: true, pad: 'lg', class: 'b-analysis-extra' }, label('More performance'),
      el('div', { class: 'b-analysis-extra__grid' },
        ...[['Max drawdown', percent(stats.maxDrawdown)], ['Gross profit', percent(stats.grossProfit)],
          ['Gross loss', percent(number(stats.grossLoss) === null ? null : -Number(stats.grossLoss))]].map(([name, value]) =>
          el('div', {}, label(name), el('strong', { text: value }))),
      ));
    return el('div', { class: 'b-analysis-overview' },
      el('div', { class: 'b-analysis-overview__hero' }, hero), metrics, outcomes, directions, extremes, extras);
  }
  function calendar() {
    const key = `${year}-${String(month + 1).padStart(2, '0')}`;
    const daily = (Array.isArray(stats.daily) ? stats.daily : []).filter((entry) => String(entry.date).startsWith(key));
    const monthDays = daily.map((entry) => ({ day: Number(String(entry.date).slice(-2)), pnl: number(entry.pnl), count: count(entry.count) }));
    const validDays = monthDays.filter((entry) => entry.pnl !== null);
    const net = validDays.reduce((sum, entry) => sum + entry.pnl, 0);
    const best = validDays.length ? validDays.reduce((a, b) => b.pnl > a.pnl ? b : a) : null;
    const summary = el('div', { class: 'b-analysis-calendar-summary' },
      statCard('lime', 'Net · month', percent(net), ''),
      statCard('teal', 'Green', String(validDays.filter((day) => day.pnl > 0).length), ''),
      statCard('plum', 'Red', String(validDays.filter((day) => day.pnl < 0).length), ''),
      statCard('navy', 'Best day', best ? percent(best.pnl) : '—', ''));
    const now = new Date();
    const isCurrentMonth = now.getFullYear() === year && now.getMonth() === month;
    const monthButton = (direction) => {
      const next = direction > 0;
      const control = circleBtn(next ? 'chevronRight' : 'chevronLeft', {
        size: 'sm', label: next ? 'Next month' : 'Previous month', onClick: () => {
          month += direction;
          if (month < 0) { month = 11; year -= 1; }
          if (month > 11) { month = 0; year += 1; }
          paint();
        },
      });
      control.dataset.focusKey = next ? 'month-next' : 'month-previous';
      return control;
    };
    const view = tile({ wide: true, pad: 'lg', art: 'a', class: 'b-analysis-calendar-card' },
      el('div', { class: 'b-analysis-calendar-header' },
        monthButton(-1),
        el('div', {}, el('strong', { text: new Date(year, month, 1).toLocaleString('en', { month: 'long', year: 'numeric' }) }),
          mono(isCurrentMonth ? `TODAY · ${now.getDate()}` : 'TAP A DAY')),
        monthButton(1)),
      calendarGrid({ year, month, days: monthDays, today: isCurrentMonth ? now.getDate() : null, onPick: (day) => {
        const date = `${key}-${String(day).padStart(2, '0')}`;
        openCalendarDaySheet(ctx, date, matchingTrades, reload);
      } }),
      el('div', { class: 'b-analysis-calendar-legend' }, mono('Loss'), el('span', { 'aria-hidden': 'true' }), mono('Win')),
      hint('Select a day to open its dossiers. The month reflects the current filters and range.'));
    return el('div', { class: 'b-analysis-calendar-layout' }, summary, view);
  }
  function breakdown() {
    const byPnl = (items) => [...(Array.isArray(items) ? items : [])].sort((a, b) => (number(b.pnl) ?? 0) - (number(a.pnl) ?? 0));
    const byStrategy = byPnl(stats.strategyBuckets), best = byStrategy[0];
    const bestStrategy = best ? tile({ wide: true, tone: 'lime', art: 'bc', pad: 'lg', class: 'b-analysis-best' },
      el('div', { class: 'b-row b-row--between' }, chip('#1 · BEST EDGE', { sm: true }),
        mono(`${count(best.count)} trades · ${best.winRate == null ? '—' : `${Math.round(best.winRate)}%`} WR`)),
      el('div', { class: 'b-analysis-best__line' }, el('strong', { text: best.label || '—' }), el('b', { text: percent(best.pnl) })))
      : tile({ wide: true, pad: 'lg' }, label('Strategies'), hint('No strategy results yet.'));
    const strategyCards = el('div', { class: 'b-analysis-strategy-grid' }, ...byStrategy.slice(1).map((entry, index) =>
      statCard(['teal', 'navy', 'violet', 'plum'][index % 4], entry.label || '—', percent(entry.pnl),
        `${count(entry.count)} trades · ${count(entry.wins)}W ${count(entry.losses)}L`)));
    const pairsTile = tile({ wide: true, tone: 'navy', art: 'ab', pad: 'lg', class: 'b-analysis-break-card' }, label('PnL by pair'),
      bucketList(byPnl(stats.pairBuckets), 'No pair results yet.'));
    const weekdayTile = tile({ wide: true, tone: 'violet', art: 'ab', pad: 'lg', class: 'b-analysis-break-card' }, label('Weekday edge'),
      bucketList(stats.weekdayBuckets, 'No weekday results yet.'));
    const sessionTile = tile({ wide: true, tone: 'teal', art: 'ab', pad: 'lg', class: 'b-analysis-break-card' }, label('Sessions'),
      bucketList(stats.sessionBuckets, 'No session results yet.'), hint('Sessions are attributed by the phone.'));
    const values = Array.isArray(stats.histogram) ? stats.histogram : [];
    const distribution = tile({ wide: true, pad: 'lg', class: 'b-analysis-break-card' }, label('PnL distribution · per trade'),
      values.some((n) => Number(n) > 0) ? histogram(values.map((n, i) => ({ count: Number(n) || 0, label: String(i + 1) }))) : hint('No distribution yet.'));
    const runs = (Array.isArray(stats.outcomeStreaks) ? stats.outcomeStreaks : []).flatMap((entry) =>
      Array.from({ length: Math.min(40, count(entry.count)) }, () => ['W', 'L', 'B'].includes(entry.code) ? entry.code : 'B')).slice(-40);
    const streakTile = tile({ wide: true, tone: 'lime', art: 'ac', pad: 'lg', class: 'b-analysis-break-card' },
      label('PnL streaks · oldest → newest'),
      el('strong', { class: 'b-analysis-metric__value', text: `${count(stats.bestWinStreak)}×` }),
      hint('Best win run'), runs.length ? streak(runs) : hint('No decided trades yet.'),
      hint(`Current ${stats.currentStreak ?? '—'} · best win run ${count(stats.bestWinStreak)} · worst loss run ${count(stats.worstLossStreak)}`));
    return el('div', { class: 'b-analysis-breakdown' },
      el('div', { class: 'b-analysis-strategies' }, label(`PnL by strategy · ${byStrategy.length}`), bestStrategy, strategyCards),
      pairsTile, weekdayTile, sessionTile, distribution, streakTile);
  }
  function paint() {
    const focused = page.contains(document.activeElement) ? document.activeElement : null;
    const focusKey = focused?.dataset?.focusKey;
    const selection = focused && focused === searchInput?.inputEl ? [searchInput.selectionStart, searchInput.selectionEnd] : null;
    const scope = el('div', { class: 'b-analysis-scope' },
      el('div', { class: 'b-analysis-scope__row' }, label('Range'), scrollRow(...RANGES.map((entry) =>
        scopeChip(entry.label, `range-${entry.id}`, days === entry.id, () => { days = entry.id; requestReload(); })))),
      el('div', { class: 'b-analysis-scope__row' }, label('Journal'), scrollRow(
        scopeChip('All', 'journal-all', journal === 'all', () => { journal = 'all'; requestReload(); }),
        ...folders.map((folder) => scopeChip(folder.name, `journal-${folder.id}`, journal === folder.id,
          () => { journal = folder.id; requestReload(); })))),
      circleBtn('refresh', { size: 'sm', variant: 'plain', label: 'Reload analysis', onClick: () => requestReload() }));
    renderWorkspace(page, 'analysis',
      region('heading', titleRow('Analyze', { back: () => ctx.go('journal') })),
      region('scope', scope), region('tabs', navigation()), region('filters', filters()),
      region('content', tab === 'calendar' ? calendar() : tab === 'breakdown' ? breakdown() : overview()),
      region('footer', btn('Open the dossiers', { icon: 'book', wide: true, variant: 'ghost', onClick: () => ctx.go('journal') })));
    if (focusKey) {
      const next = [...page.querySelectorAll('[data-focus-key]')].find((node) => node.dataset.focusKey === focusKey);
      next?.focus({ preventScroll: true });
      if (selection && next === searchInput?.inputEl) searchInput.setSelectionRange(...selection);
    }
  }

  await reload();
  off = [ctx.on?.('journal.changed', () => requestReload())].filter(Boolean);
  return { node: page, dispose: () => { disposed = true; generation += 1; window.clearTimeout(searchTimer); off.forEach((dispose) => dispose()); } };
}
