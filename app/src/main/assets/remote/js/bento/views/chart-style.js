/**
 * Chart style — kit 10 (surface) and kit 11 (candles).
 * Two redraws of the same sheet: a live preview on top, then the surface cards
 * or the candle presets. Selection writes the same endpoints the classic
 * chart toolbar calls, so the phone's canvas changes too.
 */

import { SAMPLE, write } from '../data.js';
import {
  btn, candleChart, chip, circleBtn, el, eyebrow, flower, hint, icon, label, render,
  segment, swatch, tile, toggle, toast,
} from '../kit.js';

const BACKGROUNDS = [
  ['auto', 'Auto'], ['#ffffff', 'White'], ['#f5ead9', 'Cream'], ['#e7ecfa', 'Ice'], ['#c3c8d0', 'Steel'],
  ['#ead9b8', 'Sand'], ['#26343d', 'Slate'], ['#141414', 'Ink'], ['#080f0a', 'Forest'], ['#10243a', 'Navy'],
  ['#123c2f', 'Pine'], ['#3a1c22', 'Wine'],
];

const PRESETS = [
  { id: 'classic', label: 'Green / Ink', up: '#0ab312', down: '#1b1b1b' },
  { id: 'charcoal', label: 'Green / Charcoal', up: '#0ab312', down: '#5a5f63' },
  { id: 'terminal', label: 'Terminal Green / Red', up: '#0ecb81', down: '#f6465d' },
  { id: 'greenred', label: 'Green / Red', up: '#22c98a', down: '#ff6b6b' },
  { id: 'teal', label: 'Teal / Coral', up: '#2ec4b6', down: '#ff7b54' },
  { id: 'blue', label: 'Blue / Orange', up: '#3b82f6', down: '#ff9f43' },
  { id: 'lime', label: 'Lime / Crimson', up: '#c9ff36', down: '#ff5f7e' },
];

export default async function chartStyleView(ctx) {
  const bars = SAMPLE.chart.candles;
  let tab = ctx.parts[0] === 'candles' ? 'candles' : 'surface';
  let surface = 'night';
  let background = 'auto';
  let preset = 'lime';
  let previousClose = false;
  const parts = { body: true, borders: true, wick: true };

  const page = el('div', { class: 'b-stack' });
  const content = el('div', { class: 'b-stack' });

  function preview() {
    return tile({ wide: true, pad: 'sm' },
      el('div', { class: 'b-row', style: { padding: '4px 6px 12px' } },
        el('span', { style: { width: '8px', height: '8px', borderRadius: '50%', background: 'var(--accent)' } }),
        label('Live preview')),
      candleChart(bars.slice(-46), { height: 130, price: 4023.02, symbol: 'XAUUSD', interval: '2M', countdown: '' }));
  }

  function candlesGlyph(up, down) {
    return el('div', { class: 'b-row', style: { gap: '4px', height: '34px', alignItems: 'flex-end' } },
      ...[18, 26, 14, 30, 22, 12].map((height, index) => el('span', {
        style: {
          width: '7px', height: `${height}px`, borderRadius: '4px',
          background: index % 2 === 0 ? up : down,
        },
      })));
  }

  function surfaceTab() {
    const surfaceCard = (id, name, note) => tile({
      tone: id === 'steel' ? 'flat' : '', selected: surface === id, click: () => {
        surface = id;
        write('/api/markets/skin', 'put', { id }).catch(() => {});
        repaint();
      }, art: id === 'night' ? 'b' : '', pad: 'lg',
      style: id === 'steel' ? { background: '#e9edf2', color: '#14121c' } : null,
    },
      candlesGlyph(id === 'steel' ? '#0ab312' : '#c9ff36', id === 'steel' ? '#151515' : '#ff5f7e'),
      el('span', { class: 'b-tile__value b-tile__value--md', text: name }),
      hint(note));

    return el('div', { class: 'b-stack' },
      label('Surface'),
      el('div', { class: 'b-grid' },
        surfaceCard('steel', 'Steel', 'green & ink'),
        surfaceCard('night', 'Night', 'green & red')),
      label('Background'),
      el('div', { class: 'b-grid b-grid--four' },
        ...BACKGROUNDS.map(([id, name]) => el('button', {
          class: `b-swatch${background === id ? ' is-selected' : ''}`,
          type: 'button', 'aria-label': name,
          style: id === 'auto' ? { background: 'var(--surface)', color: 'var(--ink)' } : { background: id },
          onClick: () => {
            background = id;
            write('/api/markets/background', 'put', id === 'auto' ? 'default' : id).catch(() => {});
            repaint();
          },
        }, id === 'auto' ? el('span', { class: 'b-mono', text: 'AUTO' })
          : background === id ? el('span', { class: 'b-swatch__check' }, icon('check', 16)) : null))),
      hint('The surface sets the plot; the background is the colour behind the candles. Both are the phone\'s own chart settings.'));
  }

  function colorRow(title, key) {
    return tile({ wide: true, pad: 'sm' },
      el('div', { class: 'b-row b-row--between' },
        el('button', {
          class: `b-chip b-chip--active b-chip--sm`, type: 'button',
          onClick: () => { parts[key] = !parts[key]; repaint(); },
        }, icon('check', 14), el('span', { text: title })),
        el('div', { class: 'b-row', style: { gap: '8px' } },
          el('span', { style: { width: '38px', display: 'block' } }, swatch('#c9ff36', { round: true, label: 'Bull' })),
          el('span', { style: { width: '38px', display: 'block' } }, swatch('#ff5f7e', { round: true, label: 'Bear' })))));
  }

  function candlesTab() {
    return el('div', { class: 'b-stack' },
      tile({ wide: true, pad: 'sm' },
        el('div', { class: 'b-row b-row--between' },
          el('span', { class: 'b-tile__value b-tile__value--md', text: 'Color bars by previous close' }),
          toggle(previousClose, (next) => { previousClose = next; }))),
      colorRow('Body', 'body'), colorRow('Borders', 'borders'), colorRow('Wick', 'wick'),
      label('Candle presets'),
      el('div', { class: 'b-grid' },
        ...PRESETS.map((entry, index) => tile({
          selected: preset === entry.id, wide: index === 6, click: () => {
            preset = entry.id;
            write('/api/markets/candles', 'put', { theme: entry.id }).catch(() => {});
            repaint();
          },
          class: index === 6 ? 'b-tile--violet' : '',
          style: index === 6 ? { background: 'var(--violet)', color: 'var(--on-violet)' } : null,
        },
          el('div', { class: 'b-row', style: { gap: '12px' } },
            candlesGlyph(entry.up, entry.down),
            el('span', {
              class: 'b-tile__value b-tile__value--sm', text: entry.label,
              style: { minWidth: '0', overflowWrap: 'anywhere' },
            })),
          preset === entry.id ? el('span', { class: 'b-tile__corner' },
            circleBtn('check', { variant: 'accent', size: 'sm', label: 'Selected' })) : null))),
      hint('Presets are shared with the phone. The lime / crimson pair is the Bento voice.'));
  }

  function repaint() {
    render(page,
      el('div', { class: 'b-row b-row--between' },
        btn('Close', { variant: 'quiet', sm: true, icon: 'close', onClick: () => ctx.go('markets') }),
        eyebrow('Chart style')),
      el('h1', { class: 'b-title', text: tab === 'surface' ? 'Chart surface' : 'Candles' }),
      preview(),
      segment([{ id: 'surface', label: 'Surface' }, { id: 'candles', label: 'Candles' }], tab, (next) => {
        tab = next;
        history.replaceState(null, '', `#/chart-style/${next}`);
        repaint();
      }),
      content);
    render(content, tab === 'surface' ? surfaceTab() : candlesTab());
  }

  repaint();
  return page;
}
