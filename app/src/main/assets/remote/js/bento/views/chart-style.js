import { region, renderWorkspace } from '../desktop.js';
/**
 * Chart style — the same skins, backgrounds, candle appearance and hidden
 * instrument endpoints Classic's Markets panel uses. No SAMPLE palettes.
 */
import {
  report, getSkins, getCandleThemes, getPairs, getChart, setSkin, setBackground,
  setCandles, setHiddenPairs,
} from '../actions.js';
import {
  btn, chip, crumb, el, hint, input, label, mono, render, scrollRow, tile, titleRow, toggle,
} from '../kit.js';

export default async function chartStyleView(ctx) {
  const page = el('div', { class: 'b-stack' });
  let skins = { skins: [], backgrounds: [], style: {}, active: '', background: '' };
  let candles = { themes: [], appearance: {} };
  let hidden = { hidden: [], pairs: [] };
  let chart = {};

  async function reload() {
    [skins, candles, hidden, chart] = await Promise.all([
      getSkins(), getCandleThemes(), getPairs(), getChart().catch(() => ({})),
    ]);
    paint();
  }
  async function act(call, message) {
    const answer = await report(ctx, call, message);
    if (answer.ok) await reload();
  }

  function skinTile() {
    const chips = (skins.skins || []).map((skin) => chip(skin.label, {
      active: skin.id === skins.active,
      onClick: () => act(() => setSkin(skin.id), 'Skin applied'),
    }));
    return tile({ tone: 'violet', wide: true, art: 'ab', pad: 'lg' }, label('Skin'),
      chips.length ? scrollRow(...chips) : hint('No skins reported by the phone.'));
  }

  function backgroundTile() {
    const hex = input({ label: 'Custom hex', placeholder: '#10243a', mono: true });
    const presets = [
      chip('Default', { active: skins.background === 'default',
        onClick: () => act(() => setBackground({ id: 'default' }), 'Background applied') }),
      ...(skins.backgrounds || []).filter((entry) => entry.id !== 'default').map((entry) => chip(entry.label, {
        active: entry.id === skins.background,
        onClick: () => act(() => setBackground({ id: entry.id }), 'Background applied'),
      })),
    ];
    return tile({ wide: true, pad: 'lg' }, label('Background'),
      scrollRow(...presets), hex,
      btn('Apply colour', { sm: true, variant: 'ghost', onClick: () => {
        if (hex.value.trim()) act(() => setBackground({ color: hex.value.trim() }), 'Background applied');
      } }));
  }

  function candlesTile() {
    const themes = (candles.themes || []).map((theme) => chip(theme.label, {
      active: theme.active,
      onClick: () => act(() => setCandles({ theme: theme.id }), 'Candles applied'),
    }));
    const parts = ['showBody', 'showBorder', 'showWick', 'previousClose'].map((key) => tile({ pad: 'sm' },
      label(key),
      toggle(candles.appearance?.[key] !== false,
        (value) => act(() => setCandles({ [key]: value }), 'Candles updated'))));
    return tile({ wide: true, pad: 'lg' }, label('Candle presets'),
      themes.length ? scrollRow(...themes) : hint('No presets reported.'),
      label('Candle parts'), ...parts);
  }

  function hiddenTile() {
    const chips = (hidden.pairs || []).map((pair) => chip(pair, {
      active: (hidden.hidden || []).includes(pair),
      onClick: () => {
        const has = (hidden.hidden || []).includes(pair);
        const next = has ? hidden.hidden.filter((entry) => entry !== pair) : [...(hidden.hidden || []), pair];
        act(() => setHiddenPairs(next), `${next.length} instrument(s) hidden`);
      },
    }));
    return tile({ wide: true, pad: 'lg' }, label('Hidden instruments'),
      chips.length ? scrollRow(...chips) : hint('No tracked instruments reported.'),
      btn('Show everything', { sm: true, variant: 'ghost',
        onClick: () => act(() => setHiddenPairs([]), 'Every instrument visible') }));
  }

  function paint() {
    renderWorkspace(page, 'chart-style',
      region('crumb', crumb('Markets', () => ctx.go('markets'))),
      region('heading', titleRow('Chart style')),
      region('intro', hint(`${chart.symbol || 'No chart open'} · ${chart.interval || '—'} · ${(hidden.hidden || []).length} hidden instruments`)),
      region('skins', skinTile()),
      region('background', backgroundTile()),
      region('candles', candlesTile()),
      region('hidden', hiddenTile()),
      region('footer', btn('Back to markets', { wide: true, variant: 'ghost', onClick: () => ctx.go('markets') })));
  }

  await reload();
  const off = [ctx.on?.('settings.changed', () => reload().catch(() => {}))].filter(Boolean);
  return { node: page, dispose: () => off.forEach((dispose) => dispose()) };
}
