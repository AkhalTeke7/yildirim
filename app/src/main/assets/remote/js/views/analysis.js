import { journalDate } from '../journal-date.js';
/**
 * Analysis — the journal's performance, on its own page.
 *
 * Everything on this page comes from `GET /api/journal/stats`, which is
 * `analyzeJournal()` on the phone: win rate, profit factor, expectancy, average R,
 * max drawdown, the equity curve, and the weekday / session / strategy / pair
 * buckets. Nothing is recomputed here. The browser formats numbers and draws
 * shapes; it does not decide what a win rate is, or the dashboard and the phone
 * would slowly disagree.
 *
 * The page is one document, not tabs: the headline, six figures, the curve with
 * its win/loss and long/short companions, three breakdowns, the strategy table
 * with the sentence-long reading of it, and — below that — the cuts the phone's
 * Analyze pages already had (by pair, distribution, streaks, extremes, and the
 * day the calendar is on). A filter changes all of it at once, because one
 * request answers all of it.
 *
 * Sessions deserve a word: a trade stores a date, not the hour it was taken, so
 * the phone attributes it to the floor that was open when the record was written
 * (`MarketSessions.openAt`). The panel says so rather than implying more.
 */

import { api, query } from '../api.js';
import {
  button, download, el, field, fmt, iconButton, mono, render, renderKeepingPlace, state, toast,
} from '../ui.js';
import { openCalendarDayModal } from './calendar-day-modal.js';
import { equityModel } from '../bento/journal-equity.js';

/** The ranges the header offers; `0` means all time. */
const RANGES = [[7, '7D'], [30, '30D'], [90, '90D'], [0, 'ALL']];
const WEEK_HEAD = ['M', 'T', 'W', 'T', 'F', 'S', 'S'];
const WEEK_FULL = { Mon: 'Monday', Tue: 'Tuesday', Wed: 'Wednesday', Thu: 'Thursday', Fri: 'Friday', Sat: 'Saturday', Sun: 'Sunday' };
const SESSION_DOTS = { Sydney: 'muted', Tokyo: 'red', London: 'up', 'New York': 'bone' };

/** Joins class names, dropping the falsy ones: `cls('a', on && 'is-on')`. */
const cls = (...names) => names.filter(Boolean).join(' ');

export default async function analysisView(ctx, container, feature) {
  const off = [];
  const page = el('div', { class: 'analysis-page' });

  let days = 30;
  let importing = false;
  let importInput = null;
  // Analyze scope: the Live journal by default; pick Backtest, a custom journal,
  // or All from the journal chips. Matches the phone's Analyze page.
  let journal = 'live';
  let folders = [];
  let pair = '';
  let outcome = '';
  let strategy = '';
  let search = '';
  let direction = '', from = '', to = '';
  let stats = null;
  let trades = [];
  let month = monthKey(new Date());
  let selectedDay = '';
  let activeDayModal = null;
  let generation = 0;
  let disposed = false;

  function openDayDossiers(dayKeyStr) {
    activeDayModal?.close();
    activeDayModal = openCalendarDayModal({
      date: dayKeyStr,
      getDayTrades: () => matchingTrades().filter((trade) => tradeDate(trade) === dayKeyStr),
      getAllTrades: () => trades,
      getFolders: () => folders,
      getJournal: () => journal,
      bus: ctx.bus,
      onChanged: () => load({ quiet: true }),
    });
  }

  render(container, page);

  // ------------------------------------------------------------------- data

  async function load({ quiet = false } = {}) {
    const ticket = ++generation;
    if (!quiet) render(page, state({ title: 'Reading the journal', text: 'analyzeJournal() on the phone', spin: true }));
    try {
      const [statsPayload, tradePayload, foldersPayload] = await Promise.all([
        api.get(`/api/journal/stats${query({ days: days || '', journal, pair, outcome, strategy, search, direction, from, to })}`),
        api.get('/api/journal/trades'),
        api.get('/api/journal/folders').catch(() => ({ folders: [] })),
      ]);
      if (disposed || ticket !== generation) return;
      stats = statsPayload;
      trades = tradePayload.trades || [];
      folders = foldersPayload?.folders || [];
      ensureMonth();
      paint();
    } catch (error) {
      if (disposed || ticket !== generation) return;
      render(page, state({
        title: 'Could not read the analysis',
        text: error.message,
        tone: 'error',
        action: button('Try again', { icon: 'refresh', onClick: () => load() }),
      }));
    }
  }

  /**
   * The rows the page can list for a day. Filtering a list for display is not the
   * same as computing statistics, which is why this is allowed to happen here.
   */
  // A P&L is only money once the trade closed. An entry still OPEN can carry a
  // number — older builds filed the plan's R:R in the P&L column — and printing
  // it would count a plan's own reward as a result.
  function realisedPnl(trade) {
    const outcome = String(trade.outcome || trade.result || '').toUpperCase();
    if (!['WIN', 'LOSS', 'BE'].includes(outcome)) return null;
    const value = Number(trade.pnlValue);
    return Number.isFinite(value) ? value : null;
  }

  function matchingTrades() {
    const since = days ? dayKey(new Date(Date.now() - (days - 1) * 86400000)) : '';
    return trades.filter((trade) => {
      if (journal !== 'all' && (trade.journal || 'live') !== journal) return false;
      const date = trade.journalDate || (trade.createdAt ? new Date(trade.createdAt).toISOString().slice(0, 10) : '');
      if (since && date < since) return false;
      if (from && date < from || to && date > to) return false;
      if (direction && String(trade.direction).toLowerCase() !== direction.toLowerCase()) return false;
      if (pair && trade.pair !== pair) return false;
      if (outcome && trade.outcome !== outcome) return false;
      if (strategy && !(trade.strategies || [trade.strategy]).includes(strategy)) return false;
      if (search) {
        const haystack = [trade.pair, trade.note, trade.tags, trade.strategy, (trade.strategies || []).join(' ')]
          .join(' ').toLowerCase();
        if (!haystack.includes(search.toLowerCase())) return false;
      }
      return true;
    });
  }

  function tradeDate(trade) {
    return trade.journalDate || (trade.createdAt ? new Date(trade.createdAt).toISOString().slice(0, 10) : '');
  }

  // ------------------------------------------------------------------ paint

  function paint() {
    if (disposed || !stats) return;
    if (!stats.trades) {
      render(page, head(), filters(), state({
        title: 'No trades in this range',
        text: 'Widen the range, clear a filter, or add a trade in the journal — the numbers are computed from real records only.',
        action: button('All time', { icon: 'refresh', onClick: () => { days = 0; paint(); load({ quiet: true }); } }),
      }));
      return;
    }
    // Every control on this page repaints it — a range, a filter, a month. Repainting with
    // `render` collapsed the document and threw the page to the top, so stepping the
    // calendar jumped away from the calendar. The place is kept.
    renderKeepingPlace(page,
      head(),
      filters(),
      kpis(),
      el('div', { class: 'analysis-row analysis-row--hero' },
        equityCard(),
        el('div', { class: 'analysis-col' }, donutCard(), directionsCard())),
      el('div', { class: 'analysis-row analysis-row--three' }, weekdayCard(), sessionCard(), calendarCard()),
      el('div', { class: 'analysis-row analysis-row--two' }, strategiesCard(), insightsCard()),
      el('div', { class: 'analysis-row analysis-row--three' },
        pairCard(), distributionCard(), streaksCard()),
      el('div', { class: 'analysis-row analysis-row--two' }, extremesCard(), dayCard()));
  }

  // ------------------------------------------------------------------- head

  function head() {
    return el('header', { class: 'analysis-head' },
      el('div', { class: 'analysis-head__titles' },
        el('div', { class: 'analysis-kicker', text: 'PERFORMANCE ANALYSIS' }),
        el('h1', { class: 'analysis-title', text: 'Your edge, in numbers' }),
        el('div', { class: 'analysis-meta' }, metaParts().map((part) => el('span', { class: 'analysis-meta__part', text: part })))),
      el('div', { class: 'analysis-controls' },
        el('div', { class: 'analysis-range', role: 'group', 'aria-label': 'Journal' },
          scopeEntries().map(([value, label]) => el('button', {
            type: 'button',
            class: cls('analysis-range__chip', value === journal && 'is-on'),
            'aria-pressed': String(value === journal),
            text: label,
            onClick: () => { if (journal === value) return; journal = value; load(); },
          }))),
        el('div', { class: 'analysis-range', role: 'group', 'aria-label': 'Date range' },
          RANGES.map(([value, label]) => el('button', {
            type: 'button',
            class: cls('analysis-range__chip', value === days && 'is-on'),
            'aria-pressed': String(value === days),
            text: label,
            onClick: () => { if (days === value) return; days = value; load(); },
          }))),
        el('div', { class: 'analysis-strategy' },
          field({
            label: 'Strategy',
            value: strategy,
            options: [['', 'All strategies'], ...strategyOptions().map((name) => [name, name])],
            onChange: (value) => { strategy = value; load(); },
          })),
        button('Export CSV', { icon: 'download', variant: 'ghost', onClick: exportCsv }),
        button('Import JSON', { icon: 'upload', variant: 'ghost', onClick: importBackup, disabled: importing })));
  }

  // The scope chips: every journal the phone knows, plus an "All" bookend.
  function scopeEntries() {
    const list = folders.length ? folders : [{ id: 'live', name: 'Live' }, { id: 'backtest', name: 'Backtest' }];
    return [...list.map((folder) => [folder.id, folder.name]), ['all', 'All']];
  }

  function journalLabel() {
    if (journal === 'all') return 'All journals';
    return folders.find((folder) => folder.id === journal)?.name || journal;
  }

  function metaParts() {
    const parts = [journalLabel(), pair || 'All pairs', days ? `Last ${days} days` : 'All time', `${stats.trades} trades`];
    if (outcome) parts.push(outcome);
    if (strategy) parts.push(strategy);
    return parts;
  }

  function strategyOptions() {
    return [...new Set(trades.flatMap(trade => [...(trade.strategies || []), trade.strategy]).filter(Boolean))].sort();
  }

  /** The extra filters the journal already had; the mock only shows the strategy one. */
  function filters() {
    return el('div', { class: 'analysis-filters' },
      el('span', { class: 'analysis-filters__label', text: 'FILTER' }),
      field({
        label: 'Pair',
        value: pair,
        options: [['', 'All pairs'], ...[...new Set(trades.map((trade) => trade.pair).filter(Boolean))].map((name) => [name, name])],
        onChange: (value) => { pair = value; load(); },
      }),
      field({
        label: 'Outcome',
        value: outcome,
        options: [['', 'All outcomes'], ['WIN', 'Wins'], ['LOSS', 'Losses'], ['BE', 'Break-even'], ['OPEN', 'Open'], ['ANALYSIS', 'Analysis']],
        onChange: (value) => { outcome = value; load(); },
      }),
      field({ label: 'Direction', value: direction, options: [['', 'All directions'], ['Long', 'Long'], ['Short', 'Short'], ['Analysis', 'Analysis']],
        onChange: value => { direction = value; load(); } }),
      ...[['From', from], ['To', to]].map(([label, value]) => journalDate(label, value, next => { if (label === 'From') from = next; else to = next; load(); }, label === 'From' ? { max: to } : { min: from })),
      field({
        label: 'Search',
        value: search,
        placeholder: 'Note, tag or strategy',
        onInput: (value) => {
          search = value;
          window.clearTimeout(filters.timer);
          filters.timer = window.setTimeout(() => load({ quiet: true }), 300);
        },
      }),
      button('Clear filters', { variant: 'quiet', onClick: () => {
        pair = outcome = strategy = search = direction = from = to = ''; load();
      } }));
  }

  // ------------------------------------------------------------------- kpis

  function kpi(label, value, foot, tone = '') {
    return el('section', { class: 'analysis-kpi' },
      el('span', { class: 'analysis-kpi__label', text: label }),
      el('strong', { class: cls('analysis-kpi__value', tone && 'is-' + tone), text: value }),
      foot ? el('span', { class: 'analysis-kpi__foot', text: foot }) : null);
  }

  function kpis() {
    const s = stats;
    const bestDay = (s.daily || []).reduce((best, day) => (best == null || day.pnl > best.pnl ? day : best), null);
    const factor = s.profitFactor == null ? (s.grossProfit > 0 ? '∞' : '—') : decimal(s.profitFactor);
    return el('section', { class: 'analysis-kpis' },
      kpi('NET PNL', pct(s.net), bestDay ? `Best day ${pct(bestDay.pnl)}` : 'No closed day yet', toneOf(s.net)),
      kpi('WIN RATE', s.winRate == null ? '—' : `${s.winRate}%`, `${s.wins || 0} W · ${s.losses || 0} L`),
      kpi('PROFIT FACTOR', factor, `Avg win ${pct(s.averageWin)} · loss ${pct(s.averageLoss)}`),
      kpi('AVG R', s.avgR == null ? '—' : `${decimal(s.avgR)}R`,
        s.avgR == null ? 'No trade carried a risk' : `Expectancy ${pct(s.expectancy)} / trade`),
      kpi('MAX DRAWDOWN', s.maxDrawdown ? pct(-s.maxDrawdown) : '—', 'Peak to trough', s.maxDrawdown ? 'down' : ''),
      kpi('TRADES', String(s.trades), `Longest win streak ${s.bestWinStreak || 0}`));
  }

  // ------------------------------------------------------------ the big card

  function equityCard() {
    const values = Array.isArray(stats.equity) ? stats.equity : [];
    // The hero is the journal itself here too: one closing node per date, drawn
    // from the shared model (Bento web and both phone skins). The server's
    // `stats.equity` remains the fallback for an empty cut.
    const model = equityModel(matchingTrades(), trades);
    const points = model.points;
    const tradeCount = model.tradeCount || Math.max(values.length - 1, 0);
    const curveCount = points.length ? `${points.length} days` : 'server curve';
    const data = points.length ? [0, ...points.map((point) => point.cumulative)] : values;
    return el('section', { class: 'analysis-card analysis-equity' },
      el('div', { class: 'analysis-card__head' },
        el('span', { class: 'analysis-card__label', text: 'EQUITY CURVE' }),
        el('span', { class: 'analysis-card__aside', text: 'Cumulative PnL, %' })),
      curve(data, points),
      el('div', { class: 'analysis-equity__foot' },
        mono(`${tradeCount} trades · ${curveCount} · closed in order`),
        points.length ? mono('tap a day node · the day opens as dossier cards') : null,
        mono(`now ${pct(stats.net)}`)));
  }

  /** The curve as an area, with the zero line dashed so below-zero is visible. */
  function curve(values, points = []) {
    const NS = 'http://www.w3.org/2000/svg';
    const width = 1000;
    const height = 300;
    const data = values.length ? values : [0];
    const low = Math.min(0, ...data);
    const high = Math.max(0, ...data);
    const span = high - low || 1;
    const x = (index) => (data.length === 1 ? 0 : (index / (data.length - 1)) * width);
    const y = (value) => height - ((value - low) / span) * (height - 16) - 8;

    const svg = document.createElementNS(NS, 'svg');
    svg.setAttribute('class', 'analysis-curve');
    svg.setAttribute('viewBox', `0 0 ${width} ${height}`);
    svg.setAttribute('preserveAspectRatio', 'none');
    svg.setAttribute('role', 'img');
    svg.setAttribute('aria-label', points.length
      ? `Equity curve by day, ${points.length} ${points.length === 1 ? 'day' : 'days'}, ending at ${pct(stats.net)}`
      : `Equity curve from server statistics, ending at ${pct(stats.net)}`);

    const add = (name, attrs, parent = svg) => {
      const node = document.createElementNS(NS, name);
      Object.entries(attrs).forEach(([key, value]) => node.setAttribute(key, String(value)));
      parent.appendChild(node);
      return node;
    };

    // Three hairlines give the eye something to read the height against.
    [0.25, 0.5, 0.75].forEach((fraction) => {
      add('line', {
        x1: 0, x2: width, y1: height * fraction, y2: height * fraction,
        class: 'analysis-curve__grid', 'vector-effect': 'non-scaling-stroke',
      });
    });
    add('line', {
      x1: 0, x2: width, y1: y(0), y2: y(0),
      class: 'analysis-curve__zero', 'vector-effect': 'non-scaling-stroke',
    });

    const line = data.map((value, index) => `${index ? 'L' : 'M'}${x(index).toFixed(2)} ${y(value).toFixed(2)}`).join(' ');
    add('path', {
      d: `${line} L${width} ${y(0)} L0 ${y(0)} Z`,
      class: 'analysis-curve__area',
    });
    add('path', {
      d: line, class: 'analysis-curve__line', 'vector-effect': 'non-scaling-stroke',
    });
    const last = data[data.length - 1];
    if (!points.length) {
      const dot = add('circle', { cx: width, cy: y(last), r: 5, class: 'analysis-curve__dot' });
      dot.setAttribute('vector-effect', 'non-scaling-stroke');
      return svg;
    }
    // The nodes live in an HTML layer over the stretched svg: a circle inside a
    // preserveAspectRatio="none" viewBox scales into an ellipse, while a
    // positioned button stays round, stays a click target and stays reachable
    // by keyboard. Squares are net-negative days; circles are positive or flat,
    // the shared marker language used by the Bento hero and phone.
    const plot = el('div', { class: 'analysis-curve__plot' }, svg);
    const nodes = points.map((point, index) => {
      const datum = index + 1; // datum 0 is the leading zero
      const result = point.outcome === 'WIN' ? 'net positive' : point.outcome === 'LOSS' ? 'net negative' : 'flat';
      const node = el('button', {
        type: 'button',
        class: `analysis-curve__node ${point.outcome === 'LOSS' ? 'is-loss' : point.outcome === 'WIN' ? 'is-win' : 'is-none'}`,
        title: `${point.date || 'date unavailable'} · ${point.tradeCount} trades · day ${pct(point.value)}`,
        'aria-label': `Day ${index + 1} of ${points.length}, ${point.date || 'date unavailable'}, `
          + `${point.tradeCount} trades, ${result}, day PnL ${pct(point.value)}. Open that day's trades.`,
        onClick: () => {
          nodes.forEach((other) => other.classList.toggle('is-active', other === node));
          openDayDossiers(point.date);
        },
      });
      node.style.left = `${(x(datum) / width) * 100}%`;
      node.style.top = `${(y(point.cumulative) / height) * 100}%`;
      return node;
    });
    plot.append(...nodes);
    return plot;
  }

  function donutCard() {
    const s = stats;
    const total = (s.wins || 0) + (s.losses || 0) + (s.breakeven || 0);
    const win = total ? (s.wins || 0) / total * 100 : 0;
    const loss = total ? (s.losses || 0) / total * 100 : 0;
    const be = Math.max(0, 100 - win - loss);
    // One conic gradient: wins, losses, then whatever is left over as break-even.
    const dial = `conic-gradient(var(--up) 0 ${win}%, var(--red) ${win}% ${win + loss}%, `
      + `color-mix(in srgb, var(--muted) 45%, transparent) ${win + loss}% ${win + loss + be}%)`;
    const head = el('div', { class: 'analysis-card__head' },
      el('span', { class: 'analysis-card__label', text: 'WIN / LOSS' }),
      el('span', { class: 'analysis-card__aside', text: `${total} trades` }));
    const legend = el('div', { class: 'analysis-mix__legend' },
      legendRow('Wins', s.wins, 'up'),
      legendRow('Losses', s.losses, 'red'),
      legendRow('Break-even', s.breakeven, 'muted'),
      el('div', { class: 'analysis-mix__rule' }),
      legendRow('Avg win', pct(s.averageWin)),
      legendRow('Avg loss', pct(s.averageLoss)));
    const mix = el('div', { class: 'analysis-mix' },
      el('div', { class: 'analysis-donut', style: { background: dial } }),
      legend);
    return el('section', { class: 'analysis-card analysis-donut-card' }, head, mix);
  }

  function legendRow(label, value, tone = '') {
    return el('div', { class: 'analysis-legend__row' },
      el('span', { class: 'row', style: { gap: '8px' } },
        tone ? el('span', { class: `analysis-dot analysis-dot--${tone}` }) : null,
        el('span', { class: 'analysis-legend__label', text: label })),
      el('span', { class: 'analysis-legend__value', text: value == null ? '—' : String(value) }));
  }

  function directionsCard() {
    const s = stats;
    const bars = [
      { label: 'Long', count: s.longCount || 0, win: s.longWinRate, pnl: s.longPnl },
      { label: 'Short', count: s.shortCount || 0, win: s.shortWinRate, pnl: s.shortPnl },
    ];
    return el('section', { class: 'analysis-card analysis-directions' },
      el('div', { class: 'analysis-card__head' },
        el('span', { class: 'analysis-card__label', text: 'LONG VS SHORT' })),
      bars.map((bar) => el('div', { class: 'analysis-direction' },
        el('div', { class: 'analysis-direction__top' },
          el('span', { class: 'analysis-direction__name', text: `${bar.label} · ${bar.count} trades` }),
          el('span', { class: cls('analysis-direction__pnl', toneOf(bar.pnl) && 'is-' + toneOf(bar.pnl)), text: pct(bar.pnl) })),
        el('div', { class: 'analysis-track' }, el('span', { style: { width: `${Math.max(2, Math.min(100, bar.win || 0))}%` } })),
        el('span', { class: 'analysis-direction__win', text: bar.win == null ? '—' : `${bar.win}% win rate` }))));
  }

  // ---------------------------------------------------------- three columns

  function weekdayCard() {
    const buckets = stats.weekdayBuckets || [];
    const max = Math.max(1, ...buckets.map((bucket) => Math.abs(bucket.pnl)));
    return el('section', { class: 'analysis-card analysis-weekday' },
      el('div', { class: 'analysis-card__head' },
        el('span', { class: 'analysis-card__label', text: 'PNL BY WEEKDAY' }),
        el('span', { class: 'analysis-card__aside', text: '%' })),
      el('div', { class: 'analysis-columns' },
        buckets.map((bucket) => el('div', { class: cls('analysis-column', !bucket.pnl && 'is-flat') },
          el('span', {
            class: cls('analysis-column__bar', bucket.pnl < 0 && 'is-down'),
            style: { height: `${Math.max(bucket.pnl ? 6 : 2, Math.abs(bucket.pnl) / max * 100)}%` },
            title: `${bucket.label}: ${pct(bucket.pnl)} over ${bucket.count} trades`,
          }),
          el('span', { class: 'analysis-column__tick', text: bucket.label.slice(0, 1).toUpperCase() })))));
  }

  function sessionCard() {
    const buckets = stats.sessionBuckets || [];
    const max = Math.max(1, ...buckets.map((bucket) => Math.abs(bucket.pnl)));
    return el('section', { class: 'analysis-card analysis-sessions' },
      el('div', { class: 'analysis-card__head' },
        el('span', { class: 'analysis-card__label', text: 'PNL BY SESSION' }),
        el('span', { class: 'analysis-card__aside', text: '%' })),
      el('div', { class: 'analysis-sessions__list' },
        !buckets.length ? el('p', { class: 'analysis-empty', text: 'No trades to place in a session.' })
          : buckets.map((bucket) => el('div', { class: 'analysis-session' },
          el('span', { class: 'analysis-session__name' },
            el('span', { class: cls('analysis-dot', 'analysis-dot--' + (SESSION_DOTS[bucket.label] || 'muted')) }),
            el('span', { text: bucket.label })),
          el('span', { class: 'analysis-session__track' },
            el('span', {
              class: cls('analysis-session__bar', bucket.pnl < 0 && 'is-down'),
              style: { width: `${Math.max(2, Math.abs(bucket.pnl) / max * 100)}%` },
            })),
            el('span', { class: cls('analysis-session__pnl', toneOf(bucket.pnl) && 'is-' + toneOf(bucket.pnl)), text: pct(bucket.pnl) })))),
      el('p', { class: 'analysis-note', text: 'Sessions read from the time each record was written.' }));
  }

  function calendarCard() {
    const [year, monthIndex] = month.split('-').map(Number);
    const first = new Date(Date.UTC(year, monthIndex - 1, 1));
    const dayCount = new Date(Date.UTC(year, monthIndex, 0)).getUTCDate();
    const byDay = new Map((stats.daily || []).map((day) => [day.date, day]));
    const daysInMonth = [...byDay.keys()].filter((key) => key.startsWith(month)).sort();
    const min = Math.max(1, ...(stats.daily || []).map((day) => Math.abs(day.pnl)));
    const pad = (first.getUTCDay() + 6) % 7;

    const grid = el('div', { class: 'analysis-calendar' });
    WEEK_HEAD.forEach((letter) => grid.appendChild(el('span', { class: 'analysis-calendar__head', text: letter })));
    for (let index = 0; index < pad; index++) grid.appendChild(el('span', { class: 'analysis-calendar__blank' }));
    for (let day = 1; day <= dayCount; day++) {
      const key = `${month}-${String(day).padStart(2, '0')}`;
      const data = byDay.get(key);
      const level = data ? Math.min(1, Math.abs(data.pnl) / min) : 0;
      grid.appendChild(el('button', {
        type: 'button',
        class: cls('analysis-calendar__cell', data ? (data.pnl > 0 ? 'is-up' : data.pnl < 0 ? 'is-down' : 'is-flat') : 'is-empty', selectedDay === key && 'is-selected'),
        disabled: !data,
        'aria-pressed': String(selectedDay === key),
        'aria-label': `${key}: ${data ? `${pct(data.pnl)} over ${data.count} trades` : 'no trades'}`,
        style: data ? calendarTint(data.pnl, level) : null,
        onClick: () => {
          selectedDay = key;
          paint();
          openDayDossiers(key);
        },
      },
      el('span', { class: 'analysis-calendar__day', text: String(day) }),
      data ? el('span', { class: 'analysis-calendar__pnl', text: fmt.signed(data.pnl, 0) }) : null));
    }

    const range = daysInMonth.length
      ? `${label(daysInMonth[0])} – ${label(daysInMonth[daysInMonth.length - 1])}`
      : '—';

    return el('section', { class: 'analysis-card analysis-calendar-card' },
      el('div', { class: 'analysis-card__head' },
        el('span', { class: 'analysis-card__label', text: 'DAILY PNL' }),
        el('span', { class: 'row', style: { gap: '6px', alignItems: 'center' } },
          monthButton('chevron', 'Previous month', -1),
          el('span', { class: 'analysis-card__aside', text: range }),
          monthButton('chevron', 'Next month', 1))),
      grid);
  }

  /** The cell's own green or red, deeper with the size of the day. */
  function calendarTint(pnl, level) {
    const share = `${Math.round(18 + level * 46)}%`;
    const base = pnl < 0 ? 'var(--red)' : 'var(--up)';
    return { background: `color-mix(in srgb, ${base} ${share}, var(--panel))` };
  }

  /**
   * The page opens on the current month, but a journal can be a month behind: if
   * this month has no numbers, land on the newest month that does rather than
   * showing an empty grid.
   */
  function ensureMonth() {
    const dates = (stats.daily || []).map((day) => day.date).sort();
    if (!dates.length) return;
    const hasThisMonth = dates.some((date) => date.startsWith(month));
    if (!hasThisMonth) month = dates[dates.length - 1].slice(0, 7);
  }

  /**
   * A month step. It carries a place so the repaint can hand focus back to the same
   * chevron — stepping a month must not move the page under the finger.
   */
  function monthButton(icon, title, delta) {
    const node = iconButton(icon, { title, onClick: () => shiftMonth(delta) });
    node.dataset.place = delta > 0 ? 'calendar-next' : 'calendar-prev';
    return node;
  }

  function shiftMonth(delta) {
    const [year, monthIndex] = month.split('-').map(Number);
    const next = new Date(Date.UTC(year, monthIndex - 1 + delta, 1));
    month = monthKey(next);
    selectedDay = '';
    paint();
  }

  // ------------------------------------------------------------- the bottom

  function strategiesCard() {
    const buckets = (stats.strategyBuckets || []).filter((bucket) => bucket.count)
      .slice().sort((left, right) => (right.pnl || 0) - (left.pnl || 0));
    const head = el('div', { class: 'analysis-card__head' },
      el('span', { class: 'analysis-card__label', text: 'STRATEGIES' }),
      el('span', { class: 'analysis-card__aside', text: `${buckets.length} in play` }));

    const columns = ['NAME', 'TRADES', 'WIN RATE', '', 'NET PNL', 'PF'];
    const headRow = el('div', { class: 'analysis-table__head', role: 'row' },
      columns.map((label) => el('span', { role: 'columnheader', text: label })));

    const rows = buckets.map((bucket) => {
      const tone = toneOf(bucket.pnl);
      const factor = bucket.profitFactor == null ? (bucket.grossProfit ? '∞' : '—') : decimal(bucket.profitFactor);
      return el('div', { class: 'analysis-table__row', role: 'row' },
        el('strong', { role: 'cell', text: bucket.label }),
        el('span', { role: 'cell', text: String(bucket.count) }),
        el('span', { role: 'cell', text: bucket.winRate == null ? '—' : `${bucket.winRate}%` }),
        el('span', { class: 'analysis-table__meter' },
          el('span', { style: { width: `${Math.max(4, Math.min(100, bucket.winRate || 0))}%` } })),
        el('span', { role: 'cell', class: cls('analysis-table__pnl', tone && 'is-' + tone), text: pct(bucket.pnl) }),
        el('span', { role: 'cell', text: factor }));
    });

    return el('section', { class: 'analysis-card analysis-strategies' },
      head,
      buckets.length ? null : el('p', { class: 'analysis-empty', text: 'No strategy filed against a trade in this range.' }),
      el('div', { class: 'analysis-table', role: 'table' }, headRow, rows));
  }

  function insightsCard() {
    return el('section', { class: 'analysis-card analysis-insights' },
      el('div', { class: 'analysis-card__head' },
        el('span', { class: 'analysis-card__label', text: 'WHAT THE NUMBERS SAY' })),
      el('ul', { class: 'analysis-insights__list' },
        insights().map((item) => el('li', {},
          el('span', { class: cls('analysis-dot', 'analysis-dot--' + (item.tone || 'muted')) }),
          el('span', { text: item.text })))));
  }

  /**
   * Sentences, not new arithmetic: every clause is read off a figure the phone
   * already computed, and a claim is dropped when its sample is too thin to make.
   */
  function insights() {
    const s = stats;
    const out = [];
    const sessions = (s.sessionBuckets || []).filter((bucket) => bucket.count);
    if (sessions.length) {
      const best = sessions.slice().sort((left, right) => right.pnl - left.pnl)[0];
      const worst = sessions.slice().sort((left, right) => left.pnl - right.pnl)[0];
      if (best.pnl > 0) out.push({ tone: 'up', text: `${best.label} is your strongest session: ${pct(best.pnl)} across ${best.count} trades.` });
      if (worst !== best && worst.pnl < 0) out.push({ tone: 'down', text: `${worst.label} is your weakest session: ${pct(worst.pnl)} across ${worst.count} trades.` });
    }
    const weekdays = (s.weekdayBuckets || []).filter((bucket) => bucket.count);
    if (weekdays.length) {
      const best = weekdays.slice().sort((left, right) => right.pnl - left.pnl)[0];
      if (best.pnl > 0) out.push({ tone: 'up', text: `${WEEK_FULL[best.label] || best.label} is your best weekday at ${pct(best.pnl)}.` });
    }
    const ranked = (s.strategyBuckets || []).filter((bucket) => bucket.profitFactor != null)
      .sort((left, right) => right.profitFactor - left.profitFactor);
    if (ranked.length) {
      out.push({
        tone: ranked[0].pnl >= 0 ? 'up' : 'down',
        text: `${ranked[0].label} leads your strategies with a profit factor of ${decimal(ranked[0].profitFactor)} over ${ranked[0].count} trades.`,
      });
    }
    if (s.maxDrawdown > 0) {
      out.push({ tone: 'down', text: `Your deepest drawdown was ${pct(-s.maxDrawdown)} from peak to trough.` });
    }
    if (s.currentStreak && s.currentStreak !== '—') {
      out.push({ tone: 'muted', text: `Current run: ${s.currentStreak.toLowerCase()}.` });
    }
    if (!out.length) out.push({ tone: 'muted', text: 'Not enough trades in this range to read a pattern yet.' });
    return out;
  }

  function pairCard() {
    const buckets = (stats.pairBuckets || []).filter((bucket) => bucket.count)
      .slice().sort((left, right) => (right.pnl || 0) - (left.pnl || 0)).slice(0, 5);
    const max = Math.max(1, ...buckets.map((bucket) => Math.abs(bucket.pnl)));
    return el('section', { class: 'analysis-card analysis-pairs' },
      el('div', { class: 'analysis-card__head' },
        el('span', { class: 'analysis-card__label', text: 'PNL BY PAIR' }),
        el('span', { class: 'analysis-card__aside', text: '%' })),
      !buckets.length ? el('p', { class: 'analysis-empty', text: 'No pairs in this range.' })
        : buckets.map((bucket) => el('div', { class: 'analysis-session' },
          el('span', { class: 'analysis-session__name' }, el('span', { text: bucket.label })),
          el('span', { class: 'analysis-session__track' },
            el('span', {
              class: cls('analysis-session__bar', bucket.pnl < 0 && 'is-down'),
              style: { width: `${Math.max(2, Math.abs(bucket.pnl) / max * 100)}%` },
            })),
          el('span', { class: `analysis-session__pnl${toneOf(bucket.pnl) ? ` is-${toneOf(bucket.pnl)}` : ''}`, text: pct(bucket.pnl) }))));
  }

  function distributionCard() {
    const histogram = stats.histogram || [];
    const max = Math.max(1, ...histogram);
    const values = matchingTrades().map(realisedPnl).filter((value) => value != null);
    const low = values.length ? Math.min(...values) : 0;
    const high = values.length ? Math.max(...values) : 0;
    const step = (high - low) / 8 || 1;
    return el('section', { class: 'analysis-card analysis-histogram' },
      el('div', { class: 'analysis-card__head' },
        el('span', { class: 'analysis-card__label', text: 'PNL DISTRIBUTION · PER TRADE' }),
        el('span', { class: 'analysis-card__aside', text: 'count' })),
      el('div', { class: 'analysis-columns analysis-columns--wide' },
        histogram.map((count, index) => el('div', { class: 'analysis-column' },
          el('span', { class: 'analysis-column__count', text: count ? String(count) : '' }),
          el('span', {
            class: 'analysis-column__bar',
            style: { height: `${Math.max(2, count / max * 100)}%` },
            title: `${fmt.price(low + index * step, 0)} … ${fmt.price(low + (index + 1) * step, 0)}`,
          }),
          // Every other label only: eight price ticks cannot be read at this width.
          el('span', { class: 'analysis-column__tick', text: index % 2 ? '' : fmt.price(low + index * step, 0) })))));
  }

  function streaksCard() {
    const runs = expandStreaks(stats.outcomeStreaks || []);
    return el('section', { class: 'analysis-card analysis-streaks' },
      el('div', { class: 'analysis-card__head' },
        el('span', { class: 'analysis-card__label', text: 'OUTCOME STREAKS' }),
        el('span', { class: 'analysis-card__aside', text: 'oldest → newest' })),
      el('div', { class: 'analysis-streaks__cells' },
        runs.map((code) => el('span', {
          class: cls('analysis-streaks__cell', code === 'W' ? 'is-up' : code === 'L' ? 'is-down' : ''),
          text: code,
        }))),
      mono(`current ${stats.currentStreak || '—'} · best win run ${stats.bestWinStreak || 0} · worst loss run ${stats.worstLossStreak || 0}`));
  }

  function expandStreaks(runs) {
    const out = [];
    runs.forEach((run) => {
      for (let index = 0; index < Math.min(60, run.count); index++) out.push(run.code);
    });
    return out.slice(-120);
  }

  function extremesCard() {
    const cell = (label, trade) => el('div', { class: 'analysis-extreme' },
      el('span', { class: 'analysis-kpi__label', text: label }),
      el('strong', {
        class: cls('analysis-kpi__value', trade ? ((realisedPnl(trade) ?? 0) >= 0 ? 'is-up' : 'is-down') : ''),
        text: trade && realisedPnl(trade) != null ? pct(realisedPnl(trade)) : '—',
      }),
      el('span', { class: 'analysis-kpi__foot', text: trade ? `${trade.pair} · ${trade.date}` : 'No trade with a result' }));
    return el('section', { class: 'analysis-card analysis-extremes' },
      el('div', { class: 'analysis-card__head' },
        el('span', { class: 'analysis-card__label', text: 'EXTREMES' })),
      el('div', { class: 'analysis-extremes__row' },
        cell('BEST TRADE', stats.best && stats.best.pnl != null ? stats.best : null),
        cell('WORST TRADE', stats.worst && stats.worst.pnl != null ? stats.worst : null)));
  }

  function dayCard() {
    const list = selectedDay
      ? matchingTrades().filter((trade) => tradeDate(trade) === selectedDay)
      : [];
    return el('section', { class: 'analysis-card analysis-day' },
      el('div', { class: 'analysis-card__head' },
        el('span', { class: 'analysis-card__label', text: selectedDay ? `TRADES · ${selectedDay}` : 'DAY DETAIL' }),
        selectedDay ? el('span', { class: 'analysis-card__aside', text: `${list.length} trades` })
          : el('span', { class: 'analysis-card__aside', text: 'pick a day in DAILY PNL' })),
      !selectedDay ? el('p', { class: 'analysis-empty', text: 'The calendar above is the fastest way into a single day.' })
        : !list.length ? el('p', { class: 'analysis-empty', text: 'The phone has no trade filed under that date.' })
          : list.map((trade) => el('div', {
            class: 'analysis-day__row',
            style: { cursor: 'pointer' },
            onClick: () => openDayDossiers(selectedDay),
          },
            el('div', { class: 'analysis-day__main' },
              el('strong', { text: trade.pair }),
              mono(`${trade.direction || ''}${trade.strategy ? ` · ${trade.strategy}` : ''}`)),
            el('div', { class: 'analysis-day__side' },
              el('span', {
                class: cls('analysis-day__pnl', toneOf(realisedPnl(trade)) && 'is-' + toneOf(realisedPnl(trade))),
                text: realisedPnl(trade) == null ? '—' : pct(realisedPnl(trade)),
              }),
              el('span', { class: 'analysis-day__result', text: trade.outcome || '' })))),
      selectedDay ? el('div', { class: 'row row--wrap' },
        button('Open day dossiers', { icon: 'eye', variant: 'ghost', onClick: () => openDayDossiers(selectedDay) }),
        button('Open the journal', { icon: 'book', variant: 'quiet', onClick: () => { location.hash = '#/journal'; } })) : null);
  }

  // ----------------------------------------------------------------- export

  // Analysis exports a report CSV, but restores the journal's JSON backups.
  // Keep the file input attached until selection/cancellation (important on mobile).
  function importBackup() {
    if (importing) return;
    importInput?.remove();
    const input = el('input', { type: 'file', accept: 'application/json,.json', hidden: true,
      'aria-label': 'Import journal JSON backup',
      onCancel: () => { input.remove(); if (importInput === input) importInput = null; },
      onChange: async () => {
        const file = input.files?.[0];
        if (!file) return;
        importing = true;
        page.querySelectorAll('button').forEach(node => { if (node.textContent.includes('Import JSON')) node.disabled = true; });
        try {
          const payload = JSON.parse(await file.text());
          if (disposed) return;
          const result = await api.post('/api/journal/import', payload);
          if (disposed) return;
          toast(result.message || 'Journal imported', { tone: 'ok' });
          await load({ quiet: true });
        } catch (error) {
          if (!disposed) toast(error.message, { tone: 'error', title: 'Import failed' });
        } finally {
          importing = false;
          input.remove();
          if (importInput === input) importInput = null;
          if (!disposed) page.querySelectorAll('button').forEach(node => { if (node.textContent.includes('Import JSON')) node.disabled = false; });
        }
      },
    });
    importInput = input;
    document.body.append(input);
    input.click();
  }

  /** A CSV of what is on the page: the figures first, then the trades behind them. */
  function exportCsv() {
    const s = stats;
    if (!s) return;
    const rows = [
      ['Range', days ? `Last ${days} days` : 'All time'],
      ['Pair', pair || 'All pairs'],
      ['Outcome', outcome || 'All outcomes'],
      ['Strategy', strategy || 'All strategies'],
      ['Trades', String(s.trades)],
      ['Net PnL', String(s.net)],
      ['Win rate', s.winRate == null ? '' : `${s.winRate}%`],
      ['Profit factor', s.profitFactor == null ? '' : String(s.profitFactor)],
      ['Expectancy', s.expectancy == null ? '' : String(s.expectancy)],
      ['Average R', s.avgR == null ? '' : String(s.avgR)],
      ['Max drawdown', String(s.maxDrawdown || 0)],
      [],
      ['Date', 'Pair', 'Direction', 'Strategy', 'Result', 'PnL'],
      ...matchingTrades().map((trade) => [
        tradeDate(trade),
        trade.pair || '',
        trade.direction || '',
        (trade.strategies || [trade.strategy]).filter(Boolean).join(' / '),
        trade.outcome || '',
        trade.pnlValue == null ? '' : String(trade.pnlValue),
      ]),
    ];
    const csv = rows.map((row) => row.map((cell) => `"${String(cell ?? '').replace(/"/g, '""')}"`).join(',')).join('\n');
    download(`analysis-${days ? `${days}d` : 'all'}.csv`, csv, 'text/csv');
    toast('Exported the figures and the trades behind them', { tone: 'ok' });
  }

  // ------------------------------------------------------------------ utils

  function pct(value) {
    const number = Number(value);
    if (!Number.isFinite(number)) return '—';
    const rounded = Math.round(Math.abs(number)) === Math.abs(number) ? Math.abs(number) : Number(Math.abs(number).toFixed(2));
    const sign = number > 0 ? '+' : number < 0 ? '−' : '';
    return `${sign}${rounded}%`;
  }

  function decimal(value) {
    const number = Number(value);
    return Number.isFinite(number) ? number.toFixed(2) : '—';
  }

  function toneOf(value) {
    const number = Number(value);
    if (!Number.isFinite(number) || number === 0) return '';
    return number > 0 ? 'up' : 'down';
  }

  function label(dateKey) {
    const [, monthPart, dayPart] = dateKey.split('-');
    return `${monthName(Number(monthPart) - 1)} ${Number(dayPart)}`;
  }

  load();
  // A trade written in the app (or a JSON import) moves every figure on the page,
  // so the same invalidation that updates the journal refreshes this one too.
  off.push(ctx.bus.on('journal.changed', () => load({ quiet: true })));
  return () => {
    disposed = true;
    generation++;
    activeDayModal?.close();
    activeDayModal = null;
    importInput?.remove();
    importInput = null;
    window.clearTimeout(filters.timer);
    off.forEach((dispose) => dispose());
  };
}

function monthKey(date) {
  return `${date.getUTCFullYear()}-${String(date.getUTCMonth() + 1).padStart(2, '0')}`;
}

function dayKey(date) {
  return `${monthKey(date)}-${String(date.getUTCDate()).padStart(2, '0')}`;
}

function monthName(index) {
  return ['Jan', 'Feb', 'Mar', 'Apr', 'May', 'Jun', 'Jul', 'Aug', 'Sep', 'Oct', 'Nov', 'Dec'][index] || '';
}
