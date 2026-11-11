/**
 * Markets — the live chart (kit 01) and the fullscreen tool rail (kit 02).
 * The candle plot is drawn from /api/markets/chart, not pasted as an image.
 */

import { getMarkets, SAMPLE, PAIRS, refreshMarkets } from '../data.js';
import {
  candleChart, candlesSvg, chip, circleBtn, el, eyebrow, flower, hint, icon, label,
  openSheet, render, scrollRow, segment, tile, titleRow, btn, toast,
} from '../kit.js';
import { api } from '../../api.js';

export default async function marketsView(ctx) {
  const { chart, pairs, quotes } = await getMarkets();
  const fullscreen = ctx.parts[0] === 'fullscreen';
  const page = el('div', { class: 'b-stack' });
  let interval = chart.interval || '2';
  let symbol = chart.symbol || 'XAUUSD';
  let selectedPair = PAIRS[0];
  const bars = chart.candles?.length ? chart.candles : SAMPLE.chart.candles;
  const lastPrice = Number(bars.at(-1)?.c || 4023.02);

  const intervals = (chart.intervals?.length ? chart.intervals : SAMPLE.intervals)
    .map((entry) => ({ id: entry.value, label: entry.label }))
    .slice(0, 9);

  function heroTile() {
    return tile({ tone: 'violet', wide: true, art: 'ab', pad: 'lg', class: 'b-market-hero' },
      el('div', { class: 'b-market-hero' },
        flower({ glyph: selectedPair.glyph || 'Au', color: 'var(--accent)', size: 58 }),
        el('div', { class: 'b-grow' },
          label('Market'),
          el('div', { class: 'b-market-hero__name', text: selectedPair.pair })),
        el('div', { class: 'b-market-hero__right' },
          el('span', { class: 'b-live', text: 'Live' }),
          circleBtn('chevronDown', { size: 'sm', label: 'Choose instrument', onClick: choosePair }))));
  }

  function choosePair() {
    const { body } = openSheet({
      eyebrow: 'Watchlist', title: 'Instrument',
      body: el('div', { class: 'b-list' },
        ...pairs.map((pair) => {
          const quote = quotes.find((entry) => entry.symbol === pair.symbol);
          return el('button', { class: 'b-list-row', type: 'button', onClick: () => {
            selectedPair = pair; symbol = pair.symbol || symbol;
            repaint(); ctx.closeSheet();
          } },
          flower({ glyph: pair.glyph || pair.pair.slice(0, 2), color: 'var(--accent)', size: 42 }),
          el('div', { class: 'b-grow' },
            el('div', { class: 'b-list-row__title', text: pair.pair }),
            el('div', { class: 'b-list-row__sub', text: pair.symbol || '' })),
          el('div', { class: 'b-list-row__value', text: quote ? String(quote.display ?? quote.price) : '—' }));
        })),
    });
    void body;
  }

  function timeframeStrip(count = 9) {
    return el('div', { class: 'b-timeframes' },
      ...intervals.slice(0, count).map((entry) => el('button', {
        class: `b-timeframes__item${entry.id === interval ? ' is-active' : ''}`,
        type: 'button', text: entry.label,
        onClick: () => {
          interval = entry.id;
          api.post('/api/markets/chart/open', { interval: entry.id }).catch(() => {});
          repaint();
        },
      })));
  }

  function toolbar() {
    return el('div', { class: 'b-chart-tools' },
      el('div', { class: 'b-chart-tools__group' },
        circleBtn('levels', { size: 'sm', variant: 'plain', label: 'Bars', onClick: () => toast('5,000 bars in view') }),
        circleBtn('sliders', { size: 'sm', variant: 'plain', label: 'Chart setup', onClick: () => ctx.go('chart-style') })),
      el('div', { class: 'b-chart-tools__group' },
        circleBtn('undo', { size: 'sm', variant: 'plain', label: 'Undo' }),
        circleBtn('redo', { size: 'sm', variant: 'plain', label: 'Redo' }),
        circleBtn('pencil', { size: 'sm', variant: 'accent', label: 'Draw', onClick: () => ctx.go('markets/fullscreen') })),
      el('div', { class: 'b-chart-tools' },
        el('div', { class: 'b-chart-tools__group' },
          chip(`Indicators · 2`, { onClick: () => ctx.go('indicators') }),
          circleBtn('chevronDown', { size: 'sm', variant: 'plain', label: 'Studies', onClick: () => ctx.go('indicators') })),
        el('div', { class: 'b-chart-tools__group' },
          circleBtn('rect', { size: 'sm', variant: 'plain', label: 'Split view', onClick: openSplit }),
          circleBtn('image', { size: 'sm', variant: 'plain', label: 'Snapshot', onClick: () => toast('Snapshot ready in the journal') }),
          circleBtn('fullscreen', { size: 'sm', variant: 'plain', label: 'Fullscreen', onClick: () => ctx.go('markets/fullscreen') }))));
  }

  function openSplit() {
    openSheet({
      eyebrow: 'Live market chart', title: 'Split view',
      body: el('div', { class: 'b-grid' },
        ...['One chart', 'Two columns', 'Two rows', 'Four panes', 'Six panes', 'Nine panes'].map((name, index) =>
          tile({ tone: index === 0 ? 'lime' : '', selected: index === 0, click: () => { toast(`${name} selected`, { tone: 'ok' }); ctx.closeSheet(); } },
            label(`0${index + 1}`), el('span', { class: 'b-tile__value b-tile__value--md', text: name.split(' ')[0] }),
            hint(name)))),
    });
  }

  function watchlist() {
    return scrollRow(
      ...pairs.slice(0, 6).map((pair) => {
        const quote = quotes.find((entry) => entry.symbol === pair.symbol);
        const change = Number(quote?.change || 0);
        return chip(`${pair.pair}  ${change >= 0 ? '+' : ''}${change.toFixed(2)}%`, {
          active: pair.pair === selectedPair.pair,
          onClick: () => { selectedPair = pair; symbol = pair.symbol || symbol; repaint(); },
        });
      }));
  }

  function toolRail() {
    const tools = [
      ['arrowUp', 'long'], ['arrowDown', 'short'], ['arrowUp', 'level'], ['arrowDown', 'level'],
      ['hline', 'hline'], ['cursor', 'cursor'], ['line', 'trend'], ['rect', 'box'],
      ['pencil', 'draw'], ['bell', 'alert'], ['undo', 'undo'], ['redo', 'redo'], ['trash', 'trash'],
    ];
    return el('div', { class: 'b-tool-rail' },
      ...tools.map(([glyph], index) => el(index === 4 || index === 9 ? 'span' : 'button',
        index === 4 || index === 9
          ? { class: 'b-tool-rail__sep' }
          : { class: `b-tool-rail__btn${index === 5 ? ' is-active' : ''}${index === 8 ? ' b-tool-rail__btn--violet is-active' : ''}`,
              type: 'button', 'aria-label': glyph, onClick: () => toast(`${glyph} tool armed`) },
        index === 4 || index === 9 ? null : icon(glyph, 19))));
  }

  function repaint() {
    const strip = timeframeStrip(fullscreen ? 7 : 9);
    if (fullscreen) strip.classList.add('b-grow');
    render(page,
      fullscreen ? el('div', { class: 'b-row b-row--between' },
        strip, circleBtn('close', { onClick: () => ctx.go('markets'), label: 'Close fullscreen' }))
        : heroTile(),
      fullscreen ? null : el('div', { class: 'b-market-actions' },
        btn('Alert line', { icon: 'bell', variant: 'violet', onClick: () => ctx.go('alerts/new') }),
        btn('Backtest', { icon: 'clock', onClick: openReplay })),
      fullscreen ? null : timeframeStrip(),
      fullscreen ? tile({ wide: true, pad: 'sm' }, el('div', { class: 'b-chart-frame__legend' },
        el('b', { text: symbol }), el('span', { text: `· ${intervals.find((i) => i.id === interval)?.label || '2M'}` }),
        el('span', { text: 'O 4023.10' }), el('span', { text: 'H 4024.38' }), el('span', { text: 'L 4022.57' })))
        : tile({ wide: true, pad: 'sm' }, toolbar()),
      el('div', { class: fullscreen ? 'b-fullscreen' : '' },
        fullscreen ? toolRail() : null,
        candleChart(bars, { symbol, interval: intervals.find((i) => i.id === interval)?.label || '2M',
          price: lastPrice, height: fullscreen ? 330 : 216 })),
      fullscreen
        ? el('div', { class: 'b-row b-row--between' },
            circleBtn('close', { variant: 'accent', onClick: () => ctx.go('markets'), label: 'Leave fullscreen' }),
            chip('XAUUSD · 2M', { sm: true }))
        : watchlist(),
      fullscreen ? null : el('div', { class: 'b-grid' },
        tile({ tone: 'teal', art: 'b' }, label('Day range'),
          el('span', { class: 'b-tile__value', text: '1.84%' }), hint('High 4024 · Low 4012')),
        tile({ tone: 'navy', art: 'c' }, label('Volume'),
          el('span', { class: 'b-tile__value', text: '868' }), hint('Above the 20-bar mean'))),
      fullscreen ? null : el('div', { class: 'b-row b-row--wrap' },
        btn('Refresh quotes', { icon: 'refresh', variant: 'ghost', sm: true, onClick: async () => {
          const result = await refreshMarkets();
          toast(result.error || 'Quotes refreshed', { tone: result.error ? 'error' : 'ok' });
        } }),
        btn('Chart style', { icon: 'palette', variant: 'quiet', sm: true, onClick: () => ctx.go('chart-style') })));
  }

  function openReplay() {
    openSheet({
      eyebrow: 'Historical simulation', title: 'Replay a session',
      body: el('div', { class: 'b-stack' },
        tile({ tone: 'violet', wide: true, art: 'ab', pad: 'lg' },
          label('One bar at a time'),
          el('span', { class: 'b-tile__value', text: '2 Jan 2024' }),
          hint('The chart walks the phone\'s stored candles. Every replay bar is the real feed, replayed.')),
        el('div', { class: 'b-grid' },
          tile({ tone: 'lime' }, label('Timeframe'), el('span', { class: 'b-tile__value', text: '15M' })),
          tile({ tone: 'navy' }, label('Lookback'), el('span', { class: 'b-tile__value', text: '3 mo' }))),
        el('div', { class: 'b-row b-row--wrap' },
          chip('1M', { active: true }), chip('5M'), chip('15M'), chip('1H')),
        btn('Open the replay', { icon: 'play', wide: true, onClick: () => { ctx.closeSheet(); toast('Replay opened on the chart', { tone: 'ok' }); } })),
    });
  }

  repaint();
  return page;
}
