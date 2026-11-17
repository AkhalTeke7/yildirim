/** Phone-style chart surface and candle controls, backed by the phone's APIs. */
import { region, renderWorkspace } from '../desktop.js';
import { report, getSkins, getCandleThemes, getChart, setSkin, setBackground, setCandles } from '../actions.js';
import { btn, candlesSvg, crumb, el, hint, icon, input, label, mono, render, tile, titleRow, toggle } from '../kit.js';
import { createColorPicker } from '../../color-picker.js';

const color = (value, fallback = '') => /^#[\da-f]{6}(?:[\da-f]{2})?$/i.test(String(value || '')) ? value : fallback;
const displayName = (value) => String(value || '').replace(/[-_]/g, ' ').replace(/^\w/, (letter) => letter.toUpperCase());
const inkOn = (background) => {
  if (!color(background)) return 'var(--ink)';
  const hex = background.slice(1, 7);
  const [r, g, b] = [0, 2, 4].map((index) => parseInt(hex.slice(index, index + 2), 16));
  return (r * 299 + g * 587 + b * 114) / 1000 > 150 ? '#14171c' : '#f7f8fb';
};

function miniCandles(bull, bear, appearance = {}) {
  return el('span', { class: 'b-style-mini', 'aria-hidden': 'true' },
    ...[14, 24, 12, 26, 18].map((height, index) => {
      const up = index % 2 === 0;
      const body = up ? bull : bear;
      return el('span', { style: {
        height: `${height}px`, background: body,
        '--mini-edge': color(appearance[up ? 'borderUp' : 'borderDown'], body),
        '--mini-wick': color(appearance[up ? 'wickUp' : 'wickDown'], body),
      } });
    }));
}

export default async function chartStyleView(ctx) {
  const page = el('div', { class: `b-stack b-chart-style${ctx.embeddedChart ? ' b-chart-embedded' : ''}` });
  const previewHost = el('div', { class: 'b-style-preview-host' });
  let skins = { skins: [], backgrounds: [], style: {}, active: '', background: '' };
  let candles = { themes: [], appearance: {} };
  let backgroundDraft = null, candleDraft = null;
  let chart = ctx.chartTarget || {};
  const paneIndex = Number.isInteger(ctx.chartTarget?.paneIndex) ? ctx.chartTarget.paneIndex : 0;
  let tab = ctx.parts?.includes('candles') ? 'candles' : 'surface';
  let disposed = false;
  let generation = 0;

  async function reload() {
    const ticket = ++generation;
    const result = await Promise.all([getSkins(), getCandleThemes(), getChart().catch(() => ({}))]);
    if (disposed || ticket !== generation) return;
    [skins, candles] = result;
    backgroundDraft = null;
    candleDraft = null;
    if (!ctx.chartTarget || paneIndex === 0) chart = result[2];
    paint();
  }
  async function act(call, message) {
    const answer = await report(ctx, call, message);
    if (answer.ok && !disposed) { await reload(); await ctx.onChartStyleChange?.(); }
    else if (!disposed) {
      backgroundDraft = null; candleDraft = null;
      paint(); // discard the optimistic colour/toggle preview on failure
    }
  }

  function paintPreview() {
    const style = skins.style || {};
    const appearance = Object.fromEntries(Object.entries({ ...(candles.appearance || {}), ...(candleDraft || {}) }).map(([key, value]) => [key,
      typeof value === 'string' ? color(value) : value]));
    const bars = (Array.isArray(chart.candles) ? chart.candles : [])
      .filter((bar) => ['o', 'h', 'l', 'c'].every((key) => Number.isFinite(bar[key]))).slice(-44);
    const high = bars.length ? Math.max(...bars.map((bar) => bar.h)) : null;
    const low = bars.length ? Math.min(...bars.map((bar) => bar.l)) : null;
    const surface = el('div', { class: 'b-style-preview', role: 'img',
      'aria-label': bars.length ? `Chart preview for ${chart.symbol || 'the current instrument'}` : 'No chart candles available',
      style: { background: color(backgroundDraft, color(style.background, 'var(--surface-2)')) } },
      bars.length ? candlesSvg(bars, { height: 150, width: 500, right: 60, timeAxis: false,
        up: color(candles.bull, 'var(--accent)'), down: color(candles.bear, 'var(--rose)'),
        grid: color(style.grid, 'var(--hairline)'), appearance }) : hint('No candles available for this chart yet.'),
      bars.length ? el('div', { class: 'b-style-preview__axis', 'aria-hidden': 'true',
        style: { color: color(style.axisText, 'var(--ink-dim)') } },
        ...[high, (high + low) / 2, low].map((value) => el('span', { text: value.toFixed(2) }))) : null);
    render(previewHost,
      el('div', { class: 'b-style-preview__caption' }, el('span', { class: 'b-style-live-dot', 'aria-hidden': 'true' }),
        label('Live preview'), mono(`${chart.symbol || 'No chart open'} · ${chart.interval || '—'}`)), surface);
  }

  function skinTile() {
    const choices = (skins.skins || []).map((skin) => {
      const active = skin.id === skins.active;
      const name = skin.label?.split(' ·')[0] || displayName(skin.id);
      const bull = color(skin.bull, '#4dcf7e');
      const bear = color(skin.bear, skin.id === 'steel' ? '#252a32' : '#f36d85');
      return tile({ pad: 'lg', class: 'b-style-skin', selected: active,
        style: { '--skin-bg': color(skin.background, 'var(--surface)'), '--skin-ink': inkOn(skin.background) },
        attrs: { 'aria-label': name, 'aria-pressed': String(active) },
        click: () => act(() => setSkin(skin.id), 'Skin applied') },
      miniCandles(bull, bear), el('strong', { text: name }),
      el('span', { class: 'b-style-skin__note', text: skin.id === 'steel' ? 'green & ink' : 'green & red' }),
      active ? el('span', { class: 'b-style-check' }, icon('check', 15)) : null);
    });
    return el('div', { class: 'b-stack b-style-section' }, label('Surface'),
      choices.length ? el('div', { class: 'b-style-skin-grid' }, ...choices) : hint('No skins reported by the phone.'));
  }

  function backgroundTile() {
    const currentHex = color(skins.style?.background, '#10243a');
    let picker;
    const hex = input({ value: currentHex, label: 'Custom hex', placeholder: '#10243a', mono: true,
      onInput: (next) => {
        backgroundDraft = next.trim();
        if (/^#[\da-f]{6}$/i.test(backgroundDraft)) picker.setValue(backgroundDraft);
        paintPreview();
      } });
    const hexControl = hex.querySelector('.b-input');
    picker = createColorPicker({ value: currentHex.length === 9 ? `#${currentHex.slice(3)}` : currentHex,
      label: 'Chart background', variant: 'bento',
      onChange: (next) => { backgroundDraft = next; hexControl.value = next; paintPreview(); },
      onApply: (next) => { backgroundDraft = next; act(() => setBackground({ color: next }), 'Background applied'); },
    });
    const all = skins.backgrounds || [];
    const presets = all.some((entry) => entry.id === 'default') ? all : [{ id: 'default', label: 'Default', color: '' }, ...all];
    const buttons = presets.map((entry) => {
      const active = entry.id === skins.background;
      const text = entry.id === 'default' ? 'Default' : entry.label || displayName(entry.id);
      return el('button', { class: `b-style-swatch${active ? ' is-selected' : ''}`,
        type: 'button', 'aria-label': text, 'aria-pressed': String(active), title: text,
        style: { background: color(entry.color, 'var(--surface-2)') },
        onClick: () => act(() => setBackground({ id: entry.id }), 'Background applied') },
      entry.id === 'default' ? el('span', { text: 'AUTO' }) : null,
      active ? el('span', { class: 'b-style-check' }, icon('check', 14)) : null);
    });
    return el('div', { class: 'b-stack b-style-section' }, label('Background'),
      el('div', { class: 'b-style-swatches' }, ...buttons),
      hint('The surface sets the plot; the background sits behind the candles.'),
      el('div', { class: 'b-style-custom' }, hex, picker.trigger,
        btn('Apply colour', { sm: true, variant: 'ghost', onClick: () => {
          const next = hexControl.value.trim();
          if (/^#[\da-f]{6}(?:[\da-f]{2})?$/i.test(next)) {
            backgroundDraft = next;
            paintPreview();
            act(() => setBackground({ color: next }), 'Background applied');
          }
        } })));
  }

  function candlesTile() {
    const a = { ...(candles.appearance || {}), ...(candleDraft || {}) };
    const bull = color(candles.bull, '#4dcf7e'), bear = color(candles.bear, '#f36d85');
    const previous = toggle(Boolean(a.previousClose), (value) => act(() => setCandles({ previousClose: value }), 'Candles updated'));
    previous.setAttribute('aria-label', 'Color bars by previous close');
    const parts = [
      ['Body', 'showBody', 'bodyUp', 'bodyDown'],
      ['Borders', 'showBorder', 'borderUp', 'borderDown'],
      ['Wick', 'showWick', 'wickUp', 'wickDown'],
    ].map(([name, key, up, down]) => {
      const control = toggle(a[key] !== false, (value) => act(() => setCandles({ [key]: value }), 'Candles updated'));
      control.setAttribute('aria-label', name);
      const chooseColor = (field, fallback, side) => {
        const picker = createColorPicker({
          value: color(a[field], fallback), label: `${side} ${name.toLowerCase()}`, variant: 'bento',
          onChange: (next) => { candleDraft = { ...(candleDraft || {}), [field]: next }; paintPreview(); },
          onApply: (next) => act(() => setCandles({ [field]: next }), `${name} colour updated`),
        });
        picker.trigger.classList.add('b-style-part__swatch');
        picker.trigger.setAttribute('aria-label', `Choose ${side.toLowerCase()} ${name.toLowerCase()} colour`);
        return picker.trigger;
      };
      return el('div', { class: 'b-style-part' },
        el('strong', { text: name }),
        el('span', { class: 'b-style-part__colours' },
          chooseColor(up, bull, 'Bullish'), chooseColor(down, bear, 'Bearish')),
        control);
    });
    const themes = (candles.themes || []).map((theme) => tile({ pad: 'sm', tone: theme.active ? 'violet' : '',
      selected: Boolean(theme.active), class: 'b-style-preset', attrs: { 'aria-label': theme.label || displayName(theme.id),
        'aria-pressed': String(Boolean(theme.active)) }, click: () => act(() => setCandles({ theme: theme.id }), 'Candles applied') },
    miniCandles(color(theme.bull, bull), color(theme.bear, bear), theme.appearance || {}),
    el('strong', { text: theme.label || displayName(theme.id) }), theme.active ? icon('check', 15) : null));
    return el('div', { class: 'b-stack b-style-section' },
      el('div', { class: 'b-style-part' }, el('strong', { text: 'Color bars by previous close' }), previous),
      ...parts, label('Candle presets'),
      themes.length ? el('div', { class: 'b-style-preset-grid' }, ...themes) : hint('No presets reported.'));
  }

  function selectTab(next) {
    tab = next;
    paint();
    page.querySelector('[role="tab"][aria-selected="true"]')?.focus({ preventScroll: true });
  }

  function paint() {
    paintPreview();
    page.classList.toggle('b-style-show-candles', tab === 'candles');
    const tabs = el('div', { class: 'b-segment b-style-tabs', role: 'tablist', 'aria-label': 'Chart style' },
      ...[['surface', 'Surface'], ['candles', 'Candles']].map(([id, name]) => el('button', {
        type: 'button', role: 'tab', class: `b-segment__item${tab === id ? ' is-active' : ''}`,
        'aria-selected': String(tab === id), text: name, onClick: () => selectTab(id),
        onKeydown: (event) => {
          if (event.key === 'ArrowLeft' || event.key === 'ArrowRight' || event.key === 'Home' || event.key === 'End') {
            event.preventDefault();
            selectTab(event.key === 'Home' ? 'surface' : event.key === 'End' ? 'candles' : id === 'surface' ? 'candles' : 'surface');
          }
        },
      })));
    const surfaces = region('skins', skinTile()); surfaces.hidden = tab !== 'surface';
    const background = region('background', backgroundTile()); background.hidden = tab !== 'surface';
    const parts = region('candles', candlesTile()); parts.hidden = tab !== 'candles';
    renderWorkspace(page, 'chart-style',
      region('crumb', crumb('Markets', () => ctx.go('markets'))),
      region('heading', titleRow('Chart style')),
      region('intro', hint('Choose a surface and candle colours for the chart on your phone.')),
      region('preview', previewHost), region('tabs', tabs),
      surfaces, background, parts,
      region('footer', btn('Back to markets', { wide: true, variant: 'ghost', onClick: () => ctx.go('markets') })));
  }

  await reload();
  const off = [
    ctx.on?.('settings.changed', () => reload().catch(() => {})),
    ctx.on?.('chart.update', (next) => { if (!disposed && paneIndex === 0 && next) { chart = { ...chart, ...next }; paintPreview(); } }),
    ctx.on?.('panes.update', (next) => { if (!disposed && paneIndex > 0 && next?.index === paneIndex) { chart = { ...chart, ...next }; paintPreview(); } }),
  ].filter(Boolean);
  return { node: page, dispose: () => { disposed = true; ++generation; off.forEach((dispose) => dispose()); } };
}
