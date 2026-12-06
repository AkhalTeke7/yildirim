import { journalDate } from '../../journal-date.js';
/** Analyze uses the phone's statistics, presented in the phone's Bento cards.
 * The browser never invents a curve, strategy, result or calendar entry. */
import { region, renderWorkspace } from '../desktop.js';
import { journalFilterBar } from '../journal-filter-bar.js';
import { getStats, getTrades, getFolders, getStrategies, getJournalPairs } from '../actions.js';
import { openCalendarDaySheet, openTradeDetailSheet } from '../flows.js';
import { equityModel, createEquityChart } from '../journal-equity.js';
import { finiteNumber, tradeOutcome } from '../../journal-values.js';
import {
  bar, btn, chip, donut, el, histogram, hint, input, label,
  mono, scrollRow, select, svgEl, streak, tile, titleRow, icon,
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
  let pair = '', outcome = '', strategy = '', search = '', from = '', to = '';
  let tab = normalTab(ctx.parts?.[0]);
  let stats = {}, trades = [], folders = [], strategies = [], pairs = [];
  let month = new Date().getMonth(), year = new Date().getFullYear();
  let pickedDay = null; // the calendar day wearing the pick ring; cleared on month change
  let searchTimer = 0, generation = 0, disposed = false, searchInput = null;
  let off = [], chartDispose = null;

  async function reload() {
    const ticket = ++generation;
    page.setAttribute('aria-busy', 'true');
    try {
      const [statsPayload, tradePayload, folderPayload, strategyPayload, pairPayload] = await Promise.all([
        getStats({ days: days || '', journal, pair, outcome, strategy, search, from, to }),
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
      const date = tradeDate(trade);
      if ((since && date < since) || (from && date < from) || (to && date > to)) return false;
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
    const bar = journalFilterBar({ search, onSearch: value => { search = value; requestReload(300); }, filters: [
      { label: 'Pair', options: [{ id: '', label: 'All pairs' }, ...pairs.map(p => ({ id: p, label: p }))], value: pair, onChange: value => { pair = value; requestReload(); } },
      { label: 'Outcome', options: [{ id: '', label: 'All outcomes' }, ...OUTCOMES.map(o => ({ id: o, label: o }))], value: outcome, onChange: value => { outcome = value; requestReload(); } },
      { label: 'Strategy', options: [{ id: '', label: 'All strategies' }, ...strategies.map(name => ({ id: name, label: name }))], value: strategy, onChange: value => { strategy = value; requestReload(); } },
    ] });
    searchInput = bar.inputEl;
    return el('div', { class: 'b-journal-filter-area' }, bar,
      el('div', { class: 'b-filter-bar b-journal-filter-area__extra' },
        journalDate('From', from, day => { from = day; requestReload(); }, { max: to }),
        journalDate('To', to, day => { to = day; requestReload(); }, { min: from }),
        el('button', { type: 'button', class: 'b-filter-bar__select journal-filter-reset', text: 'Clear filters', onClick: () => {
          pair = outcome = strategy = search = from = to = ''; requestReload();
        } })));
  }
  function overview() {
    const model = equityModel(matchingTrades(), trades);
    const wins = model.wins, losses = model.losses, even = count(stats.breakeven);
    const decided = wins + losses + even, winRate = model.winRate;
    const factor = number(stats.profitFactor);
    const chart = createEquityChart(model, (trade, rank) => openTradeDetailSheet(ctx, trade, null, reload,
      { rank: rank == null ? '' : `#${String(rank).padStart(2, '0')}` }));
    chartDispose = chart.dispose;
    const stat = (name, amount, color) => el('div', { class: 'b-equity-summary__row' },
      el('span', { text: name }), el('strong', { class: color, text: amount }));
    const hero = el('section', { class: 'b-analysis-hero b-analysis-hero--equity' },
      el('div', { class: 'b-equity-summary' },
        el('span', { class: 'b-equity-summary__label', text: `Net result · ${days ? `${days} days` : 'all time'}` }),
        el('strong', { class: `b-equity-summary__value${model.total < 0 ? ' is-loss' : ''}`, text: percent(model.total) }),
        el('span', { class: 'b-equity-summary__count', text: `${model.points.length} ${model.points.length === 1 ? 'trade' : 'trades'}` }),
        el('div', { class: 'b-equity-summary__stats' },
          stat(`${model.wins} wins`, percent(model.won), 'is-win'),
          stat(`${model.losses} losses`, percent(model.lost), 'is-loss'),
          stat(`${model.noResult} no result`, '—', ''))), chart.node);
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
    const byDay = new Map(daily.map((entry) => [Number(String(entry.date).slice(-2)), {
      pnl: number(entry.pnl), count: count(entry.count),
    }]));
    const now = new Date();
    const isCurrentMonth = now.getFullYear() === year && now.getMonth() === month;
    const totalDays = new Date(year, month + 1, 0).getDate();
    const mondayOffset = (new Date(year, month, 1).getDay() + 6) % 7;
    const weekCount = Math.ceil((mondayOffset + totalDays) / 7);
    const monthName = new Date(year, month, 1).toLocaleString('en', { month: 'long' });
    // The footer line: what a pick means until a day is opened ("Nov 27 · +4%").
    const status = hint('Select a day to open its dossiers.', 'b-calendar__hint');
    status.setAttribute('aria-live', 'polite');
    const monthButton = (step) => {
      const forward = step > 0;
      const control = el('button', {
        type: 'button', class: `b-calendar__nav b-calendar__nav--${forward ? 'next' : 'prev'}`,
        'aria-label': forward ? 'Next month' : 'Previous month', dataset: { focusKey: forward ? 'month-next' : 'month-previous' },
        onClick: () => {
          pickedDay = null;
          month += step;
          if (month < 0) { month = 11; year -= 1; }
          if (month > 11) { month = 0; year += 1; }
          paint();
        },
      }, icon(forward ? 'chevronRight' : 'chevronLeft', 22, { bare: true, plain: true }));
      return control;
    };
    const weekdays = ['MON', 'TUE', 'WED', 'THU', 'FRI', 'SAT', 'SUN'];
    const cells = weekdays.map((day) => el('span', { class: 'b-calendar__weekday', text: day }));
    cells.push(el('span', { class: 'b-calendar__weekday b-calendar__weekday--week', text: 'WEEK' }));
    for (let week = 0; week < weekCount; week += 1) {
      let weekTotal = 0, hasResult = false;
      for (let dayOfWeek = 0; dayOfWeek < 7; dayOfWeek += 1) {
        const day = week * 7 + dayOfWeek - mondayOffset + 1;
        if (day < 1 || day > totalDays) {
          cells.push(el('span', { class: 'b-calendar__day b-calendar__day--blank', 'aria-hidden': 'true' }));
          continue;
        }
        const result = byDay.get(day);
        const pnl = result?.pnl ?? null;
        if (pnl !== null) { weekTotal += pnl; hasResult = true; }
        const today = isCurrentMonth && day === now.getDate();
        const tone = pnl === null ? '' : pnl >= 4 ? 'big-win' : pnl > 0 ? 'win' : pnl < 0 ? 'loss' : 'flat';
        const date = `${key}-${String(day).padStart(2, '0')}`;
        const compactPnl = pnl === null ? '' : new Intl.NumberFormat('en', { notation: 'compact', maximumFractionDigits: 1 }).format(Math.abs(pnl));
        const value = pnl === null ? '' : `${pnl > 0 ? '+' : pnl < 0 ? '−' : ''}${compactPnl}%`;
        const accessibleValue = pnl === null ? '' : `${pnl > 0 ? '+' : pnl < 0 ? '−' : ''}${Math.abs(pnl).toFixed(2)}%`;
        // The arrow is decoration; the result's sign is already in the value and the label.
        // Today's corner belongs to its badge.
        const trend = pnl === null || pnl === 0 || today ? null : el('span', { class: `b-calendar__trend is-${pnl > 0 ? 'up' : 'down'}`, 'aria-hidden': 'true' },
          svgEl('svg', { viewBox: '0 0 24 24', fill: 'none', stroke: 'currentColor', 'stroke-width': 2.4, 'stroke-linecap': 'round', 'stroke-linejoin': 'round' },
            svgEl('path', { d: pnl > 0 ? 'M5 19L19 5M9 5h10v10' : 'M5 5l14 14M19 9v10H9' })));
        const cell = el('button', { type: 'button', class: `b-calendar__day${tone ? ` is-${tone}` : ''}${today ? ' is-today' : ''}`,
          'aria-label': `${monthName} ${day}${pnl === null ? ', no result' : `, result ${accessibleValue}`}${result?.count ? `, ${result.count} trades` : ''}${today ? ', today' : ''}`,
          'aria-pressed': 'false', title: result?.count ? `${result.count} trades` : undefined,
          onClick: () => {
            // Ring the pick and say what it holds, then open the day's dossiers.
            pickedDay = day;
            grid.querySelectorAll('.b-calendar__day.is-picked').forEach((node) => { node.classList.remove('is-picked'); node.setAttribute('aria-pressed', 'false'); });
            cell.classList.add('is-picked');
            cell.setAttribute('aria-pressed', 'true');
            status.textContent = `${monthName.slice(0, 3)} ${day} · ${pnl === null ? 'no result' : accessibleValue}${result?.count ? ` · ${result.count} trades` : ''}`;
            openCalendarDaySheet(ctx, date, matchingTrades, reload);
          } },
          el('span', { class: 'b-calendar__date', text: String(day) }),
          today ? el('span', { class: 'b-calendar__today', text: 'TODAY' }) : null,
          trend,
          value ? el('strong', { class: 'b-calendar__pnl', text: value }) : null);
        if (pickedDay === day) { cell.classList.add('is-picked'); cell.setAttribute('aria-pressed', 'true'); }
        cells.push(cell);
      }
      const weekValue = hasResult ? `${weekTotal > 0 ? '+' : weekTotal < 0 ? '−' : ''}${Math.abs(weekTotal).toFixed(0)}%` : '—';
      cells.push(el('div', { class: `b-calendar__week${hasResult && weekTotal > 0 ? ' is-positive' : hasResult && weekTotal < 0 ? ' is-negative' : ''}${hasResult ? '' : ' is-empty'}` },
        el('span', { class: 'b-calendar__week-label', text: `W${week + 1}` }),
        el('strong', { class: 'b-calendar__pnl', text: weekValue })));
    }
    const legend = el('div', { class: 'b-calendar__legend' },
      ...[['BIG WIN', 'big-win'], ['WIN', 'win'], ['LOSS', 'loss'], ['FLAT', 'flat']].map(([name, tone]) =>
        el('span', { class: 'b-calendar__legend-item' }, el('i', { class: `is-${tone}` }), mono(name))));
    const grid = el('div', { class: 'b-calendar__grid', role: 'grid', 'aria-label': `${monthName} ${year}` }, ...cells);
    return el('section', { class: 'b-calendar', 'aria-label': 'Trading performance calendar' },
      el('header', { class: 'b-calendar__header' },
        el('div', { class: 'b-calendar__title' },
          mono(isCurrentMonth ? `CALENDAR · TODAY ${now.getDate()}` : 'CALENDAR', 'b-calendar__eyebrow'),
          el('h2', { class: 'b-calendar__month' }, monthName, ' ', el('span', { class: 'b-calendar__year', text: String(year) }))),
        el('div', { class: 'b-calendar__controls' }, monthButton(-1), monthButton(1))),
      el('div', { class: 'b-calendar__board' }, grid,
        el('footer', { class: 'b-calendar__footer' }, status, legend)));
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
    chartDispose?.(); chartDispose = null;
    const focused = page.contains(document.activeElement) ? document.activeElement : null;
    const focusKey = focused?.dataset?.focusKey;
    const selection = focused && focused === searchInput ? [searchInput.selectionStart, searchInput.selectionEnd] : null;
    const scope = el('div', { class: 'b-analysis-scope' },
      navigation(),
      el('div', { class: 'b-analysis-scope__row' }, label('Range'), scrollRow(...RANGES.map((entry) =>
        scopeChip(entry.label, `range-${entry.id}`, days === entry.id, () => { days = entry.id; requestReload(); })))),
      el('div', { class: 'b-analysis-scope__row' }, label('Journal'), scrollRow(
        scopeChip('All', 'journal-all', journal === 'all', () => { journal = 'all'; requestReload(); }),
        ...folders.map((folder) => scopeChip(folder.name, `journal-${folder.id}`, journal === folder.id,
          () => { journal = folder.id; requestReload(); })))),
      el('button', { type: 'button', class: 'b-analysis-scope__refresh', 'aria-label': 'Reload analysis', onClick: () => requestReload() }, icon('refresh', 20, { bare: true })));
    renderWorkspace(page, 'analysis',
      region('heading', titleRow('Analyze')),
      region('scope', scope), region('filters', filters()),
      region('content', tab === 'calendar' ? calendar() : tab === 'breakdown' ? breakdown() : overview()));
    if (focusKey) {
      const next = [...page.querySelectorAll('[data-focus-key]')].find((node) => node.dataset.focusKey === focusKey);
      next?.focus({ preventScroll: true });
      if (selection && next === searchInput) searchInput.setSelectionRange(...selection);
    }
  }

  await reload();
  off = [ctx.on?.('journal.changed', () => requestReload())].filter(Boolean);
  return { node: page, dispose: () => { disposed = true; generation += 1; chartDispose?.(); chartDispose = null; window.clearTimeout(searchTimer); off.forEach((dispose) => dispose()); } };
}
