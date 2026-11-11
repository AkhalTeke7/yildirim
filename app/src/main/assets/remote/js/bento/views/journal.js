/**
 * Trade dossiers — kit 18 (the list) and kit 19 (one dossier).
 * The "new dossier" screen is not in the kit, so it is composed here in the
 * same language: a hero form tile, two-column fields, tags and a lime action.
 */

import { getJournal, saveTrade, deleteTrade, SAMPLE } from '../data.js';
import {
  bar, btn, candlesSvg, chip, circleBtn, donut, el, flower, heroResult,
  hint, input, label, render, scrollRow, textarea, tile, titleRow, crumb, signed,
} from '../kit.js';

export default async function journalView(ctx) {
  const sub = ctx.parts[0];
  if (sub === 'trade') return tradeView(ctx);
  if (sub === 'new') return newTradeView(ctx);
  return listView(ctx);
}

async function listView(ctx) {
  const data = await getJournal('live');
  const stats = data.stats;
  const page = el('div', { class: 'b-stack' });
  const content = el('div', { class: 'b-stack' });
  let folder = 'all';
  let strategy = 'all';
  const trades = data.trades;
  const equity = stats.equity?.length ? stats.equity : SAMPLE.stats.equity;

  function tradeRow(trade, index) {
    const positive = Number(trade.pnlValue ?? Number.parseFloat(trade.pnl)) >= 0;
    return el('button', {
      class: 'b-list-row', type: 'button',
      onClick: () => ctx.go(`journal/trade/${encodeURIComponent(trade.id || String(index))}`),
    },
      el('span', { class: 'b-tag', style: { background: positive ? 'var(--accent-deep)' : 'var(--plum)',
        color: positive ? 'var(--on-accent)' : 'var(--on-plum)' },
        text: (trade.outcome || trade.result || (positive ? 'WIN' : 'LOSS')).slice(0, 4) }),
      el('div', { class: 'b-grow' },
        el('div', { class: 'b-list-row__title', text: trade.pair || 'Gold / USD' }),
        el('div', { class: 'b-list-row__sub', text: `${trade.strategy || '—'} · ${trade.journalDate || ''}` })),
      el('div', { class: 'b-list-row__value', style: { color: positive ? 'var(--accent)' : 'var(--rose)' },
        text: trade.pnl || `${signed(Number(trade.pnlValue || 0))}%` }));
  }

  function repaint() {
    const shown = trades.filter((trade) =>
      (folder === 'all' || (trade.journal || 'live') === folder)
      && (strategy === 'all' || (trade.strategy || '').includes(strategy)));
    render(page,
      titleRow('Trade dossiers', { right: circleBtn('more', { size: 'sm', variant: 'plain', label: 'Dossier options' }) }),
      scrollRow(
        chip('+ New', { onClick: () => ctx.go('journal/new') }),
        ...data.folders.map((entry) => chip(entry.name, {
          active: folder === entry.id, onClick: () => { folder = entry.id; repaint(); },
        })),
        chip('All', { active: folder === 'all', onClick: () => { folder = 'all'; repaint(); } })),
      heroResult({ value: Number(stats.net ?? 4.74), label: `Net result · ${stats.trades ?? 7} trades`,
        badge: 'All time', values: equity, tone: 'violet' }),
      el('div', { class: 'b-grid b-grid--three' },
        tile({ tone: 'lime', art: 'c', pad: 'sm' },
          el('div', { style: { maxWidth: '92px', margin: '4px auto' } },
            donut(Number(stats.winRate ?? 71), { value: `${Math.round(Number(stats.winRate ?? 71))}%`, thickness: 11 })),
          label('Win rate')),
        tile({ tone: 'teal', art: 'b', pad: 'sm' },
          label('W / L / BE'),
          el('span', { class: 'b-tile__value b-tile__value--md', text: `${stats.wins ?? 5}/${stats.losses ?? 2}/0` }),
          bar(70, { color: 'var(--accent)' })),
        tile({ tone: 'navy', art: 'a', pad: 'sm' },
          label('Trades'),
          el('span', { class: 'b-tile__value', text: String(stats.trades ?? trades.length) }))),
      el('div', { class: 'b-grid' },
        btn('New trade', { icon: 'plus', wide: true, onClick: () => ctx.go('journal/new') }),
        btn('Analyze', { icon: 'activity', variant: 'ghost', wide: true, onClick: () => ctx.go('analysis') })),
      el('div', { class: 'b-row b-row--between' }, label(`Strategies · ${data.strategies.length}`),
        chip('Manage', { sm: true, onClick: () => ctx.go('settings') })),
      scrollRow(
        chip('All', { active: strategy === 'all', onClick: () => { strategy = 'all'; repaint(); } }),
        ...data.strategies.slice(0, 8).map((entry, index) => chip(entry.name || entry, {
          active: strategy === (entry.name || entry),
          onClick: () => { strategy = entry.name || entry; repaint(); },
          dot: index % 3 === 0,
        }))),
      content);
    render(content, shown.length
      ? el('div', { class: 'b-list' }, ...shown.map(tradeRow))
      : tile({ wide: true, pad: 'lg' }, label('No dossiers in this folder'), hint('File the first one with + New.')));
  }

  repaint();
  return page;
}

async function tradeView(ctx) {
  const data = await getJournal('all');
  const id = ctx.parts[1] ? decodeURIComponent(ctx.parts[1]) : '';
  const trade = data.trades.find((entry) => String(entry.id) === id) || data.trades[0] || SAMPLE.trades[0];
  const positive = Number(trade.pnlValue ?? Number.parseFloat(trade.pnl)) >= 0;
  const bars = SAMPLE.chart.candles.slice(-34);
  return el('div', { class: 'b-stack' },
    crumb('Trade dossier', () => ctx.go('journal')),
    el('div', { class: 'b-row b-row--wrap' },
      chip(String(trade.outcome || (positive ? 'WIN' : 'LOSS')).toUpperCase(), { active: true }),
      chip(`↗ ${trade.direction || 'Long'}`.toUpperCase()),
      el('div', { class: 'b-grow' }),
      chip(`#01`, { sm: true }),
      circleBtn('copy', { size: 'sm', variant: 'plain', label: 'Duplicate' })),
    tile({ tone: positive ? 'teal' : 'plum', wide: true, art: 'ab', pad: 'lg' },
      label(trade.pair || 'Gold / USD'),
      el('span', { class: 'b-tile__value b-tile__value--xl', text: trade.pnl || `${signed(Number(trade.pnlValue || 0))}%` }),
      el('div', { class: 'b-row b-row--between' },
        hint(trade.journalDate || '2026-11-09'),
        el('span', { class: 'b-mono', text: trade.session || 'NEW YORK' }))),
    tile({ wide: true, pad: 'sm' },
      el('div', { class: 'b-row b-row--wrap', style: { marginBottom: '12px' } },
        chip('1 Min', { sm: true, active: true }), chip('15 Min', { sm: true }),
        circleBtn('plus', { size: 'sm', variant: 'plain', label: 'Add timeframe' })),
      el('div', { class: 'b-candle-wrap' }, candleChartSlim(bars)),
      el('div', { class: 'b-row b-row--between', style: { padding: '4px 8px 0' } },
        hint('Entry → exit'), circleBtn('fullscreen', { size: 'sm', variant: 'plain', label: 'Expand' }))),
    el('div', { class: 'b-grid' },
      tile({ tone: 'violet', art: 'b', pad: 'lg' }, label('Strategy'),
        el('span', { class: 'b-tile__value b-tile__value--md', text: trade.strategy || 'BOS retest 15m' })),
      tile({ tone: 'navy', art: 'c', pad: 'lg' }, label('TF'),
        el('span', { class: 'b-tile__value', text: trade.timeframe || '15m' }))),
    scrollRow(
      chip(`session:${trade.session || 'NEW YORK'}`), chip(trade.direction || 'Long'),
      chip(`tf:${trade.timeframe || '15m'}`), chip(`#${(trade.id || '01').slice(-2)}`)),
    tile({ wide: true, pad: 'lg' }, label('Notes'),
      el('p', { class: 'b-hint', style: { marginTop: '10px' }, text: trade.note || 'New York · 23:27' })),
    el('div', { class: 'b-row', style: { gap: '8px' } },
      btn('View dossier', { icon: 'eye', onClick: () => ctx.toast('Dossier opened', { tone: 'ok' }) }),
      circleBtn('share', { label: 'Share' }), circleBtn('pencil', { label: 'Edit', onClick: () => ctx.go('journal/new') }),
      circleBtn('trash', { variant: 'plain', label: 'Delete', onClick: async () => {
        const result = await deleteTrade(trade.id);
        ctx.toast(result.error || 'Dossier deleted', { tone: result.error ? 'error' : 'ok' });
        if (!result.error) ctx.go('journal');
      } })));
}

function candleChartSlim(bars) {
  // A quiet, chrome-free redraw for the dossier card: candles only, no scales.
  return el('div', { class: 'b-chart-frame', style: { border: '0', background: 'transparent', padding: '0' } },
    candlesSvg(bars, { height: 150, timeAxis: false, left: 4, right: 4 }));
}

function newTradeView(ctx) {
  const draft = { pair: 'Gold / USD', outcome: 'WIN', direction: 'Long', pnl: '1.00', strategy: 'BOS retest 15m', timeframe: '15m', note: '' };
  return el('div', { class: 'b-stack' },
    crumb('Settings / Journal', () => ctx.go('journal')),
    titleRow('New dossier'),
    hint('Filed into the phone\'s journal. Every field is one of the kit\'s big tiles.'),
    tile({ tone: 'violet', wide: true, art: 'ab', pad: 'lg' },
      label('Instrument'),
      el('div', { class: 'b-row', style: { gap: '12px' } },
        flower({ glyph: 'Au', color: 'var(--accent)', size: 52 }),
        input({ value: draft.pair, onInput: (value) => { draft.pair = value; }, label: 'Instrument' }))),
    el('div', { class: 'b-grid' },
      tile({ tone: 'lime', pad: 'lg' }, label('Outcome'),
        el('div', { class: 'b-row b-row--wrap', style: { marginTop: '10px' } },
          chip('WIN', { active: true, sm: true }), chip('LOSS', { sm: true, onClick: () => { draft.outcome = 'LOSS'; } }))),
      tile({ tone: 'navy', pad: 'lg' }, label('Direction'),
        el('div', { class: 'b-row b-row--wrap', style: { marginTop: '10px' } },
          chip('Long', { active: true, sm: true }), chip('Short', { sm: true, onClick: () => { draft.direction = 'Short'; } })))),
    tile({ wide: true, pad: 'lg', art: 'c' },
      label('Result · %'),
      input({ value: draft.pnl, mono: true, onInput: (value) => { draft.pnl = value; }, label: 'Result percent' }),
      hint('Positive for a win, negative for a loss.')),
    el('div', { class: 'b-grid' },
      tile({ pad: 'lg' }, label('Strategy'),
        input({ value: draft.strategy, onInput: (value) => { draft.strategy = value; }, label: 'Strategy' })),
      tile({ pad: 'lg' }, label('Timeframe'),
        input({ value: draft.timeframe, onInput: (value) => { draft.timeframe = value; }, label: 'Timeframe' }))),
    tile({ wide: true, pad: 'lg' }, label('Notes'),
      textarea({ placeholder: 'What did the chart say?', onInput: (value) => { draft.note = value; } })),
    btn('File the dossier', { icon: 'check', wide: true, onClick: async () => {
      const result = await saveTrade({
        pair: draft.pair, outcome: draft.outcome, direction: draft.direction,
        pnl: `${draft.outcome === 'WIN' ? '+' : '-'}${draft.pnl}%`, pnlValue: Number(draft.pnl) * (draft.outcome === 'WIN' ? 1 : -1),
        strategy: draft.strategy, timeframe: draft.timeframe, note: draft.note, journal: 'live',
        journalDate: new Date().toISOString().slice(0, 10),
      });
      ctx.toast(result.error || 'Dossier filed', { tone: result.error ? 'error' : 'ok' });
      if (!result.error) ctx.go('journal');
    } }));
}
