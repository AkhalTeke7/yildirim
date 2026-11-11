/**
 * Analyze — kit 03 (overview), 04 (outcomes), 05 (calendar), 06 (strategies)
 * and 07 (patterns). One page, five composed tabs, all drawn from
 * /api/journal/stats with the kit's own missing-field shapes behind it.
 */

import { getAnalysis, SAMPLE } from '../data.js';
import {
  bar, btn, calendarGrid, chip, circleBtn, donut, el, eyebrow, flower, hbars, heroResult,
  histogram, hint, icon, label, render, scrollRow, segment, sparkline, statTile, streak,
  tile, titleRow, pct, signed, num,
} from '../kit.js';

const TABS = [
  { id: 'overview', label: 'Overview' },
  { id: 'outcomes', label: 'Outcomes' },
  { id: 'calendar', label: 'Calendar' },
  { id: 'breakdown', label: 'Breakdown' },
  { id: 'patterns', label: 'Patterns' },
];

export default async function analysisView(ctx) {
  const { stats, trades } = await getAnalysis();
  let tab = TABS.some((entry) => entry.id === ctx.parts[0]) ? ctx.parts[0] : 'overview';
  let scope = 'live';

  const page = el('div', { class: 'b-stack' });
  const content = el('div', { class: 'b-stack' });
  const net = Number(stats.net ?? 0);
  const winRate = Number(stats.winRate ?? 0);
  const wins = Number(stats.wins ?? 0);
  const losses = Number(stats.losses ?? 0);
  const decided = wins + losses + Number(stats.breakeven || 0);
  const equity = stats.equity?.length ? stats.equity : SAMPLE.stats.equity;
  const buckets = stats.strategyBuckets?.length ? stats.strategyBuckets : SAMPLE.stats.strategyBuckets;
  const weekdays = stats.weekdayBuckets?.length ? stats.weekdayBuckets : SAMPLE.stats.weekdayBuckets;
  const hist = stats.histogram?.length ? stats.histogram : SAMPLE.stats.histogram;
  const streaks = stats.outcomeStreaks?.length ? stats.outcomeStreaks : SAMPLE.stats.outcomeStreaks;

  function head() {
    return el('div', { class: 'b-stack b-stack--tight' },
      titleRow('Analyze', { back: () => ctx.go('journal'), right: chip(`${stats.trades ?? trades.length} trades`, { sm: true }) }),
      scrollRow(...['Live', 'Backtest', 'All'].map((name) => chip(name, {
        active: scope === name.toLowerCase(), sm: true,
        onClick: () => { scope = name.toLowerCase(); repaint(); },
      }))),
      segment(TABS, tab, (next) => {
        tab = next;
        history.replaceState(null, '', `#/analysis/${next}`);
        repaint();
      }, { scroll: true }),
      scrollRow(
        circleBtn('search', { size: 'sm', variant: 'plain', label: 'Search dossiers', onClick: () => ctx.toast('Search is on the dossiers page') }),
        chip('All pairs', { onClick: () => ctx.go('journal') }),
        chip('All outcomes'), chip('All strategies'), chip('All sessions')));
  }

  function overview() {
    const avg = Number(stats.avgR ?? stats.profitFactor ?? 0);
    return el('div', { class: 'b-stack' },
      heroResult({ value: net, label: 'Net result · all time', badge: `${stats.trades ?? 8} trades`, values: equity }),
      el('div', { class: 'b-grid' },
        tile({ tone: 'lime', art: 'bc', pad: 'lg' },
          label('Win rate'),
          el('div', { style: { maxWidth: '118px', margin: '8px 0 -4px' } },
            donut(winRate, { value: `${Math.round(winRate)}%`, label: `${wins}W · ${losses}L`, thickness: 11 })),
          hint('% per decided trade')),
        tile({ tone: 'navy', art: 'ab', pad: 'lg' },
          label('Profit factor'),
          el('span', { class: 'b-tile__value', text: num(stats.profitFactor ?? 3.87) }),
          bar(72, { color: '#8ec5ff' }),
          hint(`${signed(Number(stats.grossProfit ?? 17.74))} won · ${signed(Number(stats.grossLoss ?? -2))} lost`)),
        tile({ tone: 'teal', art: 'c', pad: 'lg' },
          label('Expectancy'),
          el('span', { class: 'b-tile__value', text: `${signed(Number(stats.expectancy ?? .72))}%` }),
          hint('% per trade')),
        tile({ tone: 'plum', art: 'b', pad: 'lg' },
          label('Avg win / loss'),
          bar(68, { color: 'var(--rose)' }),
          el('span', { class: 'b-tile__value', text: `${num(avg, 2)}×` }),
          hint(`${pct(Number(stats.averageWin ?? 1.29))} / ${pct(Number(stats.averageLoss ?? -1))}`))),
      tile({ wide: true, pad: 'lg', art: 'a' },
        el('div', { class: 'b-row b-row--between' }, label('Equity curve'), chip('All time', { sm: true })),
        el('div', { style: { height: '84px', marginTop: '14px' } }, sparkline(equity, { color: 'var(--accent)', fill: true })),
        hint(`${trades.length} dossiers · best run ${stats.bestWinStreak ?? 6} wins`)));
  }

  function outcomes() {
    const long = stats.longShort?.long || SAMPLE.stats.longShort.long;
    const short = stats.longShort?.short || SAMPLE.stats.longShort.short;
    return el('div', { class: 'b-stack' },
      tile({ wide: true, art: 'a', pad: 'lg' },
        label('Outcomes'),
        el('div', { class: 'b-row', style: { gap: '18px', marginTop: '16px' } },
          el('div', { style: { width: '46%' } },
            donut(winRate, { value: String(decided || 8), label: 'Decided', thickness: 13,
              parts: [
                { value: wins, color: 'var(--accent)' },
                { value: losses, color: 'var(--rose)' },
                { value: Number(stats.breakeven || 0), color: 'var(--violet-soft)' },
              ] })),
          el('div', { class: 'b-grow b-stack b-stack--tight' },
            ...[
              ['Win', 'var(--accent)', wins, decided ? Math.round((wins / decided) * 100) : 0],
              ['Loss', 'var(--rose)', losses, decided ? Math.round((losses / decided) * 100) : 0],
              ['BE', 'var(--violet-soft)', Number(stats.breakeven || 0), 0],
            ].map(([name, color, value, share]) => el('div', { class: 'b-row b-row--between' },
              el('span', { class: 'b-row', style: { gap: '8px' } },
                el('span', { style: { width: '14px', height: '14px', borderRadius: '6px', background: color } }),
                label(name)),
              el('strong', { text: String(value) }),
              hint(`${share}%`))))),
        chip(`${decided || 8} decided`, { sm: true, active: true })),
      tile({ tone: 'teal', wide: true, art: 'ab', pad: 'lg' },
        label('Long / short'),
        el('div', { class: 'b-stack', style: { marginTop: '16px', gap: '18px' } },
          ...[['LONG', long], ['SHORT', short]].map(([name, entry]) => el('div', {},
            el('div', { class: 'b-row b-row--between' },
              label(`${name} · ${entry.trades} trades`),
              el('span', { class: 'b-mono', style: { color: 'var(--accent)' }, text: `${entry.winRate}% win` })),
            bar(Number(entry.winRate), { color: 'var(--accent)' }))))),
      el('div', { class: 'b-grid' },
        statTile({ tone: 'lime', art: 'c', label: 'Best trade', value: pct(Number(stats.best?.pnl ?? 2.74)),
          note: `${stats.best?.pair || 'Gold / USD'} · ${stats.best?.date || '2026-11-09'}` }),
        statTile({ tone: 'plum', art: 'b', label: 'Worst trade', value: pct(Number(stats.worst?.pnl ?? -1)),
          note: `${stats.worst?.pair || 'Gold / USD'} · ${stats.worst?.date || '2026-10-19'}` })));
  }

  function calendar() {
    const days = (stats.daily?.length ? stats.daily : SAMPLE.stats.daily).map((entry) => ({
      day: Number(String(entry.date).slice(-2)), pnl: Math.round(Number(entry.pnl || 0)),
    }));
    const greens = days.filter((entry) => entry.pnl > 0).length;
    const reds = days.filter((entry) => entry.pnl < 0).length;
    return el('div', { class: 'b-stack' },
      el('div', { class: 'b-grid b-grid--four' },
        statTile({ tone: 'lime', label: 'Net', value: pct(net), md: true }),
        statTile({ tone: 'teal', label: 'Green', value: String(greens), md: true }),
        statTile({ tone: 'plum', label: 'Red', value: String(reds), md: true }),
        statTile({ tone: 'navy', label: 'Best day', value: String(days[0]?.day || '09').padStart(2, '0'), md: true })),
      tile({ wide: true, pad: 'lg', art: 'a' },
        el('div', { class: 'b-row b-row--between', style: { marginBottom: '16px' } },
          circleBtn('chevronLeft', { size: 'sm', variant: 'plain', label: 'Previous month' }),
          el('div', { class: 'b-center' },
            el('div', { class: 'b-tile__value b-tile__value--md', text: 'November 2026' }),
            hint('● Today · Tue 10')),
          circleBtn('chevronRight', { size: 'sm', variant: 'plain', label: 'Next month' })),
        calendarGrid({ days, today: 10, onPick: (dayNum, entry) => ctx.toast(entry ? `${dayNum} Nov · ${pct(entry.pnl, 0)}` : `${dayNum} Nov · no dossier`) }),
        el('div', { class: 'b-row b-row--between', style: { marginTop: '18px' } },
          label('Loss'), label('Win')),
        el('div', { class: 'b-bar', style: { height: '8px' } },
          el('div', { class: 'b-bar__fill', style: { width: '100%', background: 'linear-gradient(90deg, var(--rose), var(--violet), var(--accent))' } }))));
  }

  function breakdown() {
    const top = buckets[0];
    return el('div', { class: 'b-stack' },
      label(`PnL by strategy · ${buckets.length}`),
      tile({ tone: 'lime', wide: true, art: 'ac', pad: 'lg' },
        el('div', { class: 'b-row b-row--between' },
          chip('#1 · best edge', { sm: true, outline: true }),
          hint(`${top.trades} trades · ${Math.round((top.wins / (top.trades || 1)) * 100)}% WR`)),
        el('div', { class: 'b-row b-row--between', style: { marginTop: '18px' } },
          el('span', { class: 'b-tile__value', text: top.name }),
          el('span', { class: 'b-tile__value', text: pct(top.pnl) }))),
      el('div', { class: 'b-grid' },
        ...buckets.slice(1, 9).map((entry, index) => tile({ tone: ['teal', 'navy', 'violet', 'plum', 'teal', 'violet', 'navy', 'ink'][index % 8], art: 'b', pad: 'lg' },
          el('div', { class: 'b-row b-row--between' },
            el('strong', { text: entry.name }),
            hint(`0${index + 2}`)),
          el('span', { class: 'b-tile__value', text: pct(entry.pnl) }),
          hint(`${entry.trades} tr · ${entry.wins}W ${entry.losses}L`),
          bar(Math.max(12, Math.min(100, (entry.pnl / (top.pnl || 1)) * 100)), { color: 'var(--accent)' })))),
      tile({ tone: 'violet', wide: true, art: 'ab', pad: 'lg' },
        label('Weekday edge'),
        chip(`Best · Mon +4%`, { sm: true, active: true }),
        el('div', { style: { marginTop: '20px' } }, hbars(weekdays.map((entry, index) => ({
          name: String(entry.name).slice(0, 3), value: Number(entry.pnl || 0), sub: `${entry.trades} tr`,
          accent: index === 0, muted: !(entry.pnl > 0),
        })), { caps: false, sub: true }))),
      tile({ wide: true, pad: 'lg' },
        label('PnL distribution · per trade'),
        el('div', { style: { marginTop: '20px' } }, histogram(hist))),
      tile({ tone: 'lime', wide: true, art: 'ac', pad: 'lg' },
        label('PnL streaks · oldest → newest'),
        el('div', { class: 'b-row', style: { gap: '8px', alignItems: 'baseline' } },
          el('span', { class: 'b-tile__value', text: `${stats.bestWinStreak ?? 6}×` }),
          el('span', { class: 'b-tile__value b-tile__value--md', text: 'win' }),
          hint('now')),
        el('div', { style: { margin: '14px 0' } }, streak(streaks)),
        hint(`Best win run ${stats.bestWinStreak ?? 6} · worst loss run ${stats.worstLossStreak ?? 2}`)));
  }

  /** Not in the kit: the pair/session/timeframe cuts, drawn in the same voice. */
  function patterns() {
    const sessions = stats.sessionBuckets?.length ? stats.sessionBuckets : SAMPLE.stats.sessionBuckets;
    const pairBuckets = stats.pairBuckets?.length ? stats.pairBuckets : SAMPLE.stats.pairBuckets;
    return el('div', { class: 'b-stack' },
      tile({ tone: 'navy', wide: true, art: 'ab', pad: 'lg' },
        el('div', { class: 'b-row', style: { gap: '14px' } },
          flower({ glyph: 'Au', color: 'var(--accent)', size: 56 }),
          el('div', { class: 'b-grow' },
            label('PnL by pair'),
            el('span', { class: 'b-tile__value b-tile__value--md', text: pairBuckets[0]?.name || 'Gold / USD' }),
            hint(`${pairBuckets[0]?.trades || 8} trades · ${pairBuckets[0]?.wins || 6}W ${losses}L`))),
        el('span', { class: 'b-tile__value b-tile__value--xl', text: pct(pairBuckets[0]?.pnl ?? net) })),
      tile({ tone: 'violet', wide: true, art: 'ac', pad: 'lg' },
        label('Session edge'),
        chip('Best · London', { sm: true, active: true }),
        el('div', { style: { marginTop: '20px' } }, hbars(sessions.map((entry) => ({
          name: String(entry.name).slice(0, 3), value: Number(entry.pnl || 0), sub: `${entry.trades} tr`, accent: true,
        })), { sub: true }))),
      el('div', { class: 'b-grid' },
        statTile({ tone: 'teal', art: 'c', label: 'Avg R', value: `${num(avgR(), 2)}×`, note: 'Per decided trade' }),
        statTile({ tone: 'plum', art: 'b', label: 'Max drawdown', value: pct(Number(stats.maxDrawdown ?? -1)), note: 'Peak to trough' }),
        statTile({ tone: 'lime', art: 'a', label: 'Best run', value: `${stats.bestWinStreak ?? 6}W`, note: 'Consecutive wins' }),
        statTile({ tone: 'navy', art: 'bc', label: 'Decided', value: String(decided || 8), note: 'Wins + losses + BE' })),
      tile({ wide: true, pad: 'lg', art: 'a' },
        label('Equity · oldest to newest'),
        el('div', { style: { height: '96px', marginTop: '14px' } }, sparkline(equity, { color: 'var(--accent)', fill: true })),
        hint('The line is the same curve the dossier page reads.')),
      btn('Open the dossiers', { icon: 'book', variant: 'ghost', wide: true, onClick: () => ctx.go('journal') }));
  }

  function avgR() { return Number(stats.avgR ?? stats.profitFactor ?? 1.3); }

  function repaint() {
    render(page, head(), content);
    render(content, {
      overview: overview, outcomes: outcomes, calendar: calendar, breakdown: breakdown, patterns: patterns,
    }[tab]());
  }

  repaint();
  return page;
}
