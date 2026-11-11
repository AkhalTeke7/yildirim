/**
 * Indicators — kit 08 (the Pine sheet) and kit 09 (its settings page).
 * Tiles carry the flower mark with the study's own glyph, the queued tag, the
 * visibility switch and the edit/settings pair, exactly as the kit draws them.
 */

import { getIndicators, write } from '../data.js';
import {
  btn, chip, circleBtn, el, eyebrow, flower, hint, icon, input, label, render, search,
  segment, stepper, swatch, tile, toggle, toast, crumb, titleRow,
} from '../kit.js';

const STYLE_GROUPS = [
  { name: 'Bullish Break (BOS/MSS)', hex: '#2962FF', colors: ['#2ec4b6', '#ff6f61', '#2962ff', '#ff9f0a', '#f3efe2', '#8c929b', '#b84dff', '#12b5cb'], active: 2 },
  { name: 'Bearish Break (BOS/MSS)', hex: '#FF5252', colors: ['#2ec4b6', '#ff6f61', '#2962ff', '#ff9f0a', '#f3efe2', '#8c929b', '#b84dff', '#12b5cb'], active: 1 },
  { name: 'Liquidity Sweep', hex: '#00ACD6', colors: ['#2ec4b6', '#ff6f61', '#2962ff', '#ff9f0a', '#f3efe2', '#8c929b', '#b84dff', '#12b5cb'], active: 7 },
];

export default async function indicatorsView(ctx) {
  const { attached, library } = await getIndicators();
  const settings = ctx.parts[0] === 'settings';
  const active = attached[0];

  if (settings) return settingsPage(ctx, active);

  const page = el('div', { class: 'b-stack' });
  const content = el('div', { class: 'b-stack' });
  let tab = 'chart';
  let term = '';

  function scriptTile(item, index) {
    return tile({ tone: item.tone, wide: true, art: 'ab', pad: 'lg' },
      el('div', { class: 'b-row b-row--between' },
        el('div', { class: 'b-row', style: { gap: '12px' } },
          flower({ glyphIcon: 'trend', color: index % 2 ? 'var(--mint)' : 'var(--accent)', size: 52, glyphColor: 'var(--on-accent)' }),
          el('span', { class: 'b-tile__value b-tile__value--md', text: item.title })),
        toggle(item.visible !== false, (next) => {
          item.visible = next;
          write(`/api/indicators/chart/${encodeURIComponent(item.id)}`, 'put', { visible: next }).catch(() => {});
        })),
      el('div', { class: 'b-row b-row--wrap', style: { marginTop: '14px' } },
        chip(item.version, { sm: true }), chip('Pane', { sm: true }), chip('◌ Queued', { sm: true })),
      el('div', { class: 'b-row', style: { marginTop: '14px', gap: '8px' } },
        btn('Edit code', { icon: 'pencil', variant: 'quiet', sm: true, onClick: () => toast('Code editor opened') }),
        btn('Settings', { icon: 'sun', variant: 'quiet', sm: true, onClick: () => ctx.go('indicators/settings') }),
        circleBtn('trash', { size: 'sm', variant: 'plain', label: 'Remove study', onClick: () => {
          write(`/api/indicators/chart/${encodeURIComponent(item.id)}`, 'del').catch(() => {});
          toast('Study removed from the chart', { tone: 'ok' });
        } })));
  }

  function chartTab() {
    const shown = attached.filter((item) => item.title.toLowerCase().includes(term.toLowerCase()));
    return el('div', { class: 'b-stack' },
      search('Search indicators', (value) => { term = value; render(content, chartTab()); }),
      ...shown.map(scriptTile),
      tile({ wide: true, dashed: true, click: () => { tab = 'library'; render(content, libraryTab()); } },
        el('div', { class: 'b-row', style: { justifyContent: 'center', gap: '14px', padding: '10px 0' } },
          flower({ glyphIcon: 'plus', color: 'var(--accent)', size: 44 }),
          el('div', {},
            el('span', { class: 'b-tile__value b-tile__value--md', text: 'Add from library' }),
            hint(`${library.length} available`)))));
  }

  function libraryTab() {
    return el('div', { class: 'b-stack' },
      search('Search the library', (value) => { term = value; }),
      ...library.filter((item) => item.title.toLowerCase().includes(term.toLowerCase())).map((item, index) =>
        tile({ tone: ['violet', 'teal', 'navy'][index % 3], wide: true, art: 'bc', pad: 'lg' },
          el('div', { class: 'b-row b-row--between' },
            el('div', { class: 'b-row' }, flower({ glyphIcon: 'code', color: 'var(--accent)', size: 46 }),
              el('span', { class: 'b-tile__value b-tile__value--md', text: item.title })),
            circleBtn('plus', { variant: 'accent', size: 'sm', label: 'Attach', onClick: () => {
              write('/api/indicators/chart', 'post', { scriptId: item.id }).catch(() => {});
              toast(`${item.title} attached`, { tone: 'ok' });
            } })),
          hint(`${item.version} · Pine platform`))),
      btn('Back to on chart', { variant: 'ghost', wide: true, icon: 'back', onClick: () => { tab = 'chart'; render(content, chartTab()); } }));
  }

  render(page,
    el('div', { class: 'b-row b-row--between' },
      btn('Close', { variant: 'quiet', sm: true, icon: 'close', onClick: () => ctx.go('markets') }),
      eyebrow('Pine platform')),
    titleRow('Indicators'),
    hint('OANDA:XAUUSD · 2 · 2 on chart'),
    segment([
      { id: 'chart', label: `On chart · ${attached.length}` },
      { id: 'library', label: `Library · ${library.length}` },
      { id: 'add', label: 'Add' },
    ], tab, (next) => {
      tab = next;
      render(content, next === 'library' ? libraryTab() : chartTab());
    }),
    content);
  render(content, chartTab());
  return page;
}

function settingsPage(ctx, active) {
  const page = el('div', { class: 'b-stack' });
  const content = el('div', { class: 'b-stack' });
  let tab = 'inputs';

  function inputsTab() {
    return el('div', { class: 'b-stack' },
      label('Structure settings', 'b-label--red'),
      el('div', { class: 'b-grid' },
        ...(active?.inputs || []).map((entry, index) => tile({ art: 'a', pad: 'lg' },
          label(entry.label),
          stepper(entry.value, (next) => { entry.value = next; }, { digits: 0, step: 1 }),
          hint(index === 0 ? 'Swing pivot detection' : 'Displacement window')))),
      label('Visual styling', 'b-label--red'),
      ...STYLE_GROUPS.map((group) => tile({ wide: true, pad: 'lg' },
        el('div', { class: 'b-row b-row--between' },
          el('strong', { text: group.name }),
          chip(group.hex, { sm: true })),
        el('div', { class: 'b-grid b-grid--four', style: { marginTop: '16px' } },
          ...group.colors.map((color, index) => el('button', {
            class: 'b-swatch b-swatch--round', type: 'button',
            style: { background: color, outline: index === group.active ? '2px solid var(--accent)' : 'none',
              outlineOffset: '2px' },
            'aria-label': color,
            onClick: () => { group.active = index; group.hex = color; render(content, inputsTab()); },
          }, index === group.active ? el('span', { class: 'b-swatch__check' }, icon('check', 16)) : null))))),
      btn('Save study settings', { icon: 'check', wide: true, onClick: () => {
        write(`/api/indicators/chart/${encodeURIComponent(active?.id || 'i1')}`, 'put', {
          settings: Object.fromEntries((active?.inputs || []).map((entry) => [entry.key, entry.value])),
        }).catch(() => {});
        toast('Study settings saved', { tone: 'ok' });
      } }));
  }

  function codeTab() {
    return tile({ wide: true, pad: 'lg' },
      label('Pine source'),
      el('pre', { class: 'b-hint', style: { whiteSpace: 'pre-wrap', lineHeight: '1.8', marginTop: '14px', fontFamily: 'JetBrains Mono, monospace', fontSize: '11px' },
        text: '//@version=5\nindicator("ICT Market Structure Mechanics", overlay=true)\npivotLength = input.int(4, "Pivot length")\ndisplacement = input.int(10, "Displacement lookback")\n\nplotshape(ta.pivothigh(pivotLength, pivotLength), style=shape.triangleup)' }));
  }

  function hideTab() {
    return el('div', { class: 'b-stack' },
      tile({ tone: 'plum', wide: true, art: 'ab', pad: 'lg' },
        label('Hidden on this chart'),
        el('span', { class: 'b-tile__value', text: 'Hide' }),
        hint('The overlay stays attached; only its drawing is folded away.')),
      btn('Hide the study', { variant: 'ghost', wide: true, icon: 'eye', onClick: () => toast('Study hidden on XAUUSD · 2M', { tone: 'ok' }) }));
  }

  render(page,
    crumb('Settings', () => ctx.go('indicators')),
    tile({ tone: 'violet', wide: true, art: 'ab', pad: 'lg' },
      el('div', { class: 'b-row', style: { gap: '12px' } },
        flower({ glyphIcon: 'trend', color: 'var(--accent)', size: 52 }),
        el('div', { class: 'b-grow' },
          el('span', { class: 'b-tile__value b-tile__value--md', text: active?.title || 'ICT Market Structure Mechanics' }),
          hint('v6 · overlay · 0 boxes · 0 plots'))),
      el('div', { class: 'b-row', style: { marginTop: '14px' } },
        segment([{ id: 'inputs', label: '☼ Inputs' }, { id: 'code', label: '✎ Code' }, { id: 'hide', label: 'Hide' }], tab, (next) => {
          tab = next;
          render(content, next === 'code' ? codeTab() : next === 'hide' ? hideTab() : inputsTab());
        }))),
    content);
  render(content, inputsTab());
  return page;
}
