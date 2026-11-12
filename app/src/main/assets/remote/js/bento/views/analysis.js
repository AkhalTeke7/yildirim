import { region, renderWorkspace } from '../desktop.js';
/**
 * Analyze — Classic's `GET /api/journal/stats` result, Bento's tiles.
 *
 * Range, journal scope, pair/outcome/strategy/search filters, all phone-computed
 * figures, breakdown buckets, the daily calendar and its day dossier sheet are
 * here. No number is recomputed from sample data.
 */

import { getStats, getTrades, getFolders, getStrategies, getJournalPairs, query } from '../actions.js';
import { openCalendarDaySheet } from '../flows.js';
import {
  bar, btn, calendarGrid, chip, circleBtn, donut, el, hbars, heroResult, histogram,
  hint, input, label, mono, pct, render, scrollRow, select, sparkline, streak, tile, titleRow,
} from '../kit.js';

const RANGES = [{ id: 7, label: '7D' }, { id: 30, label: '30D' }, { id: 90, label: '90D' }, { id: 0, label: 'ALL' }];
const OUTCOMES = ['WIN', 'LOSS', 'BE', 'OPEN', 'ANALYSIS'];

export default async function analysisView(ctx) {
  const page = el('div', { class: 'b-stack' });
  let days = 30;
  let journal = 'live';
  let pair = '';
  let outcome = '';
  let strategy = '';
  let search = '';
  let stats = {};
  let trades = [];
  let folders = [];
  let strategies = [];
  let pairs = [];
  let month = new Date().getMonth();
  let year = new Date().getFullYear();
  let off = [];

  async function reload() {
    const [statsPayload, tradePayload, folderPayload, strategyPayload, pairPayload] = await Promise.all([
      getStats({ days: days || '', journal, pair, outcome, strategy, search }),
      getTrades(), getFolders(), getStrategies(), getJournalPairs(),
    ]);
    stats = statsPayload || {};
    trades = tradePayload.trades || [];
    folders = folderPayload.folders || [];
    strategies = (strategyPayload.strategies || []).map((entry) => typeof entry === 'string' ? entry : entry.name);
    pairs = pairPayload.pairs || [];
    paint();
  }

  function tradeDate(trade) {
    return trade.journalDate || (trade.createdAt ? new Date(trade.createdAt).toISOString().slice(0, 10) : '');
  }
  function matchingTrades() {
    const since = days ? new Date(Date.now() - (days - 1) * 86400000).toISOString().slice(0, 10) : '';
    return trades.filter((trade) => {
      if (journal !== 'all' && (trade.journal || 'live') !== journal) return false;
      if (since && tradeDate(trade) < since) return false;
      if (pair && trade.pair !== pair) return false;
      if (outcome && (trade.outcome || trade.result) !== outcome) return false;
      if (strategy && !(trade.strategies || [trade.strategy]).includes(strategy)) return false;
      if (search) {
        const haystack = [trade.pair, trade.note, trade.tags, trade.strategy, (trade.strategies || []).join(' ')]
          .join(' ').toLowerCase();
        if (!haystack.includes(search.toLowerCase())) return false;
      }
      return true;
    });
  }
  const bucketItems = (list) => (list || []).map((entry) => ({
    name: entry.label, value: Number(entry.pnl || 0), sub: `${entry.count} trades`,
    accent: Number(entry.pnl || 0) >= 0,
  }));
  const figure = (name, value, suffix = '') => tile({ pad: 'sm' }, label(name),
    el('span', { class: 'b-tile__value b-tile__value--md', text: `${Number(value || 0).toFixed(2)}${suffix}` }));

  function paint() {
    const equity = stats.equity || [];
    const daily = stats.daily || [];
    const monthKeyStr = `${year}-${String(month + 1).padStart(2, '0')}`;
    const monthDays = daily.filter((entry) => String(entry.date).startsWith(monthKeyStr))
      .map((entry) => ({ day: Number(entry.date.slice(-2)), pnl: Number(entry.pnl || 0) }));
    const histogramItems = (stats.histogram || []).map((count, index) => ({ count, label: `${index + 1}` }));
    const streakList = (stats.outcomeStreaks || []).flatMap((entry) =>
      Array.from({ length: Math.min(40, Number(entry.count) || 0) }, () => entry.code === 'W' ? 'W' : 'L'));
    renderWorkspace(page, 'analysis',
      region('heading', titleRow('Analyze', { right: circleBtn('refresh', { size: 'sm', variant: 'plain', label: 'Reload', onClick: reload }) })),
      region('intro', hint('Performance workspace · filter the sample, inspect the curve, then compare your edge by strategy and session. Figures are computed on the phone.')),
      region('scope', scrollRow(...RANGES.map((entry) => chip(entry.label, { active: days === entry.id,
        onClick: () => { days = entry.id; reload(); } })),
      chip('All', { active: journal === 'all', onClick: () => { journal = 'all'; reload(); } }),
      ...folders.map((folder) => chip(folder.name, { active: journal === folder.id,
        onClick: () => { journal = folder.id; reload(); } })))),
      region('filters', tile({ wide: true, pad: 'lg' }, label('Filters'),
        input({ value: search, label: 'Search', placeholder: 'pair, note, strategy…',
          onInput: (value) => { search = value; reload(); } }),
        el('div', { class: 'b-grid' },
          tile({ pad: 'sm' }, label('Pair'), select([{ id: '', label: 'All' }, ...pairs.map((p) => ({ id: p, label: p }))], pair,
            (value) => { pair = value; reload(); })),
          tile({ pad: 'sm' }, label('Outcome'), select([{ id: '', label: 'All' }, ...OUTCOMES.map((o) => ({ id: o, label: o }))], outcome,
            (value) => { outcome = value; reload(); })),
          tile({ pad: 'sm' }, label('Strategy'), select([{ id: '', label: 'All' }, ...strategies.map((s) => ({ id: s, label: s }))], strategy,
            (value) => { strategy = value; reload(); }))))),
      region('hero', heroResult({ value: Number(stats.net ?? 0), label: `Net result · ${stats.trades ?? 0} trades`,
        badge: days ? `${days}D` : 'All time', values: equity, tone: 'violet' })),
      region('metrics', el('div', { class: 'b-grid b-grid--three' },
        figure('Win rate', stats.winRate, '%'), figure('Profit factor', stats.profitFactor),
        figure('Expectancy', stats.expectancy), figure('Average R', stats.avgR),
        figure('Max drawdown', stats.maxDrawdown), figure('Gross profit', stats.grossProfit))),
      region('equity', tile({ wide: true, pad: 'lg' }, label('Equity curve'),
        equity.length > 1 ? sparkline(equity, { height: 130 }) : hint('No equity points yet.'),
        el('div', { class: 'b-grid' },
          tile({ flat: true, pad: 'sm' }, label('W / L / BE'), mono(`${stats.wins ?? 0}/${stats.losses ?? 0}/${stats.breakeven ?? 0}`)),
          tile({ flat: true, pad: 'sm' }, label('Long / short'), mono(`${stats.longCount ?? 0}/${stats.shortCount ?? 0}`))))),
      region('strategies', tile({ wide: true, pad: 'lg' }, label('Strategies'),
        (stats.strategyBuckets || []).length ? hbars(bucketItems(stats.strategyBuckets), { sub: true }) : hint('No strategy buckets.'))),
      region('pairs', tile({ wide: true, pad: 'lg' }, label('Pairs'),
        (stats.pairBuckets || []).length ? hbars(bucketItems(stats.pairBuckets), { sub: true }) : hint('No pair buckets.'))),
      region('weekdays', tile({ wide: true, pad: 'lg' }, label('Weekdays'),
        (stats.weekdayBuckets || []).length ? hbars(bucketItems(stats.weekdayBuckets), { sub: true }) : hint('No weekday buckets.'))),
      region('sessions', tile({ wide: true, pad: 'lg' }, label('Sessions'),
        (stats.sessionBuckets || []).length ? hbars(bucketItems(stats.sessionBuckets), { sub: true }) : hint('No session buckets.'))),
      region('distribution', tile({ wide: true, pad: 'lg' }, label('Distribution'),
        histogramItems.length ? histogram(histogramItems) : hint('No distribution.'),
        label('Streaks'), streakList.length ? streak(streakList.slice(0, 40)) : hint('No streak yet.'))),
      region('extremes', tile({ wide: true, pad: 'lg' }, label('Extremes'),
        el('div', { class: 'b-grid' },
          tile({ flat: true, pad: 'sm' }, label('Best'), mono(stats.best ? `${stats.best.pair} ${pct(stats.best.pnl)}` : '—')),
          tile({ flat: true, pad: 'sm' }, label('Worst'), mono(stats.worst ? `${stats.worst.pair} ${pct(stats.worst.pnl)}` : '—'))),
        hint(`Current streak ${stats.currentStreak ?? 0} · best win ${stats.bestWinStreak ?? 0} · worst loss ${stats.worstLossStreak ?? 0}`))),
      region('calendar', tile({ wide: true, pad: 'lg' },
        el('div', { class: 'b-row b-row--between' }, label(`${new Date(year, month).toLocaleString('en', { month: 'long', year: 'numeric' })}`),
          el('div', { class: 'b-row' },
            btn('‹', { sm: true, variant: 'ghost', onClick: () => { month -= 1; if (month < 0) { month = 11; year -= 1; } paint(); } }),
            btn('›', { sm: true, variant: 'ghost', onClick: () => { month += 1; if (month > 11) { month = 0; year += 1; } paint(); } }))),
        calendarGrid({ year, month, days: monthDays, today: new Date().getDate(), onPick: (dayNum) => {
          const date = `${year}-${String(month + 1).padStart(2, '0')}-${String(dayNum).padStart(2, '0')}`;
          openCalendarDaySheet(ctx, date, matchingTrades, reload);
        } }),
        hint('Tap a day to open its dossiers, edit, duplicate or delete.'))),
      region('footer', btn('Open the dossiers', { icon: 'book', wide: true, variant: 'ghost', onClick: () => ctx.go('journal') })));
  }

  await reload();
  off = [ctx.on?.('journal.changed', () => reload())].filter(Boolean);
  return { node: page, dispose: () => off.forEach((dispose) => dispose()) };
}
