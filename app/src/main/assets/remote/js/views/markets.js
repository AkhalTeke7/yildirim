/**
 * Markets — live quotes, the shared candle chart and chart appearance.
 *
 * Everything on this page is the phone's own state: the watchlist rows are
 * `TRACKED_PAIRS` with the quotes the TradingView feed holds, the chart is the
 * *shared* chart feed (opening a symbol here moves the phone's chart too), and the
 * skin/candle/hidden/drawing writes go through the same settings store. Updates
 * arrive over the WebSocket; the page never polls.
 */

import { api } from '../api.js';
import {
  button, chip, clear, el, field, fmt, iconButton, modal, mono, pill, render, sectionLabel, state, toast,
} from '../ui.js';
import { createChart } from '../chart.js';

export default async function marketsView(ctx, container, feature) {
  const { bus } = ctx;
  const off = [];

  const pairsRoot = el('div');
  const chartRoot = el('div', { class: 'chart' });
  const chartLegend = el('div', { class: 'chart__legend' });
  const chartCrosshair = el('div', { class: 'chart__crosshair' });
  const chartBusy = el('div', { class: 'chart__busy', style: { display: 'none' } },
    el('div', { class: 'spinner' }), el('span', { text: 'requesting candles' }));
  chartRoot.append(chartLegend, chartCrosshair, chartBusy);

  const intervalRow = el('div', { class: 'chart-intervals', role: 'group', 'aria-label': 'Candle interval' });
  const chartActions = el('div', { class: 'row row--wrap' });
  const appearanceRoot = el('div', { class: 'stack' });
  const indicatorRoot = el('div');
  let indicatorDispose = null;
  let indicatorDialog = null;
  let queryText = '';
  const instrumentSelect = el('select', { 'aria-label': 'Chart instrument', onChange: (e) => openChart({ symbol: e.target.value }) });
  const instrumentField = el('label', { class: 'field field--select' },
    el('span', { class: 'field__label', text: 'Instrument' }), instrumentSelect);
  const search = field({ label: 'Find instrument', placeholder: 'Search symbol or currency…', onInput: (value) => { queryText = value; renderPairs(); } });
  const chartStatus = el('div', { class: 'chart-status', role: 'status' });
  const appearanceButton = iconButton('brush', { title: 'Chart appearance', onClick: () => modal({ title: 'Appearance', body: appearanceRoot }) });
  const indicatorButton = iconButton('indicators', { title: 'Chart indicators', onClick: async () => {
    if (indicatorDialog) return;
    let closed = false;
    indicatorDialog = modal({ title: 'Indicators', body: indicatorRoot, onClose: () => { closed = true; indicatorDispose?.(); indicatorDispose = null; indicatorDialog = null; } });
    try {
      const module = await import('./indicators.js');
      const dispose = await module.default(ctx, indicatorRoot, ctx.features.find((f) => f.id === 'indicators') || {});
      if (closed) dispose?.(); else indicatorDispose = dispose;
    } catch (error) { if (!closed) render(indicatorRoot, state({ title: 'Could not load indicators', text: error.message, tone: 'error' })); }
  } });
  const drawingRow = el('div', { class: 'row row--wrap' });

  let pairs = [];
  let quotes = new Map();
  let snapshot = { symbol: '', interval: '', candles: [], status: 'Idle', loading: false };
  let intervals = [];
  let skins = [];
  let themes = [];
  let activeSkin = '';
  let candleColors = { bull: '', bear: '' };
  let hidden = [];
  let alertDialog = null;
  let alertPicking = false;
  let alertLevels = [];
  let alertChannels = ['Phone'];
  const historySelect = el('select', { 'aria-label': 'Requested candle history', onChange: () => openChart({ symbol: snapshot.symbol }, snapshot.interval) },
    [300, 1000, 2000, 5000].map((count) => el('option', { value: String(count), text: `${count} candles` })));
  const historyWrap = el('span', { class: 'chart-select' }, historySelect);
  const alertButton = button('Draw alert line', { variant: 'ghost', icon: 'alert', onClick: () => {
    alertPicking = !alertPicking;
    chart.setAlertMode(alertPicking);
    alertButton.setAttribute('aria-pressed', String(alertPicking));
    toast(alertPicking ? 'Drag a horizontal level on the chart, then release to review the alert.' : 'Alert drawing cancelled');
  } });
  async function loadAlerts() {
    try {
      const payload = await api.get('/api/alerts');
      alertLevels = payload.alerts || [];
      alertChannels = payload.channels?.length ? payload.channels : ['Phone'];
      chart.setAlerts(alertLevels.filter((a) => a.enabled && a.symbol === snapshot.symbol));
    } catch (error) { toast(error.message, { tone: 'error', title: 'Alert levels could not load' }); }
  }
  function reviewAlert(price) {
    alertPicking = false;
    alertButton.setAttribute('aria-pressed', 'false');
    const sourceSymbol = snapshot.symbol;
    const pair = pairs.find((entry) => entry.symbol === sourceSymbol);
    if (!pair) { chart.setAlertMode(false); return; }
    const draft = { pair: pair.pair, target: price.toFixed(pair.fixed ?? 5), channel: alertChannels[0], note: '' };
    const dialog = modal({ title: 'Create price alert', onClose: () => { alertDialog = null; chart.setAlertMode(false); }, body: [
      mono(pair.pair), field({ label: 'Target price', value: draft.target, onInput: (v) => { draft.target = v; } }),
      field({ label: 'Channel', value: draft.channel, options: alertChannels.map((c) => [c, c]), onChange: (v) => { draft.channel = v; } }),
      field({ label: 'Note', value: '', onInput: (v) => { draft.note = v; } }),
    ], actions: [button('Cancel', { variant: 'ghost', onClick: () => dialog.close() }), button('Save alert', { icon: 'check', onClick: async (event) => {
      const target = Number(draft.target);
      if (!Number.isFinite(target) || target <= 0) { toast('Enter a positive target price', { tone: 'error' }); return; }
      event.currentTarget.disabled = true;
      try { await api.post('/api/alerts', draft); dialog.close(); await loadAlerts(); toast('Alert saved and armed on the phone', { tone: 'ok' }); }
      catch (error) { event.currentTarget.disabled = false; toast(error.message, { tone: 'error' }); }
    } })] });
    alertDialog = dialog;
  }

  const chart = createChart(chartRoot, {
    onAlert: reviewAlert,
    onHover: (hover) => {
      if (!hover) {
        render(chartCrosshair, '');
        return;
      }
      const { candle, price } = hover;
      render(chartCrosshair,
        el('div', { text: new Date(candle.t).toLocaleString('en-GB', { hour12: false }) }),
        el('div', { text: `O ${candle.o} · H ${candle.h}` }),
        el('div', { text: `L ${candle.l} · C ${candle.c}` }),
        el('div', { text: `cursor ${price.toFixed(5)}` }));
    },
  });

  render(container,
    header(feature),
    el('section', { class: 'card chart-card' },
      el('div', { class: 'chart-card__head' },
        el('span', { class: 'chart-card__title', text: 'Candle chart' }),
        chartActions),
      el('div', { class: 'chart-toolbar' }, search, instrumentField),
      el('div', { class: 'chart-controls' }, intervalRow, historyWrap,
        el('div', { class: 'chart-toolbar__tools' }, appearanceButton, indicatorButton), alertButton),
      chartStatus,
      chartRoot,
      drawingRow));

  // ------------------------------------------------------------------ loading

  async function loadAll() {
    showPairsLoading();
    try {
      const [pairsPayload, chartPayload, skinsPayload, themesPayload] = await Promise.all([
        api.get('/api/markets/pairs'),
        api.get('/api/markets/chart'),
        api.get('/api/markets/skins'),
        api.get('/api/markets/candle-themes'),
      ]);
      pairs = pairsPayload.pairs || [];
      hidden = pairs.filter((pair) => pair.hidden).map((pair) => pair.pair);
      pairs.forEach((pair) => {
        if (pair.price !== null && pair.price !== undefined) {
          quotes.set(pair.symbol, { price: pair.price, change: pair.change, display: pair.display });
        }
      });
      intervals = chartPayload.intervals || [];
      applyChart(chartPayload);
      skins = skinsPayload.skins || [];
      activeSkin = skinsPayload.active || 'steel';
      themes = themesPayload.themes || [];
      candleColors = {
        bull: chartPayload.candleColors?.bull || themesPayload.bull,
        bear: chartPayload.candleColors?.bear || themesPayload.bear,
      };
      paintChartStyle();
      renderPairs();
      renderIntervals();
      renderAppearance();
      renderDrawings(chartPayload.drawings || []);
    } catch (error) {
      render(pairsRoot, state({ title: 'Could not load the watchlist', text: error.message, tone: 'error' }));
    }
  }

  function refreshButton() {
    return button('Refresh prices', {
      variant: 'ghost',
      icon: 'refresh',
      onClick: async (event) => {
        const target = event.currentTarget;
        target.disabled = true;
        try {
          const result = await api.post('/api/markets/refresh');
          (result.quotes || []).forEach((quote) => quotes.set(quote.symbol, quote));
          renderPairs();
          toast(result.message || `Snapshot pulled · ${result.count} markets`, { tone: 'ok' });
        } catch (error) {
          toast(error.message, { tone: 'error', title: 'Refresh failed' });
        } finally {
          target.disabled = false;
        }
      },
    });
  }

  function showPairsLoading() {
    render(pairsRoot, state({ title: 'Loading instruments', spin: true }));
  }

  // ------------------------------------------------------------------- tables

  function renderPairs() {
    const matching = pairs.filter((pair) => `${pair.pair} ${pair.symbol}`.toLowerCase().includes(queryText.toLowerCase()));
    render(instrumentSelect, !matching.length ? el('option', { text: 'No matching instrument', disabled: true }) : matching.map((pair) => el('option', { value: pair.symbol, selected: pair.symbol === snapshot.symbol, text: pair.pair })));
    instrumentSelect.disabled = !matching.length;
  }

  function renderIntervals() {
    render(intervalRow, intervals.map((entry) => chip(entry.label, {
      active: entry.value === snapshot.interval,
      onClick: () => openChart({ symbol: snapshot.symbol, pair: null }, entry.value),
    })));
    renderStatus();
  }

  /** The dot line under the controls: instrument, then what the feed is doing. */
  function renderStatus() {
    const bars = snapshot.candles?.length || 0;
    render(chartStatus,
      el('span', { class: `chart-status__dot${bars ? ' chart-status__dot--live' : ''}` }),
      mono(`${snapshot.symbol || 'no instrument'} · ${snapshot.status || 'idle'}${bars ? ` · ${bars} bars` : ''}`));
  }

  function renderChartActions() {
    clear(chartActions);
    chartActions.append(
      mono(snapshot.candles?.length ? `${snapshot.candles.length} bars` : 'no bars'),
      button('Reload candles', {
        variant: 'ghost',
        icon: 'refresh',
        onClick: () => openChart({ symbol: snapshot.symbol }, snapshot.interval),
        disabled: !snapshot.symbol,
      }));
  }

  function renderDrawings(drawings) {
    clear(drawingRow);
    render(drawingRow,
      mono(`drawings · ${drawings.length}`),
      drawings.slice(0, 6).map((drawing) => pill(`${drawing.label || drawing.tool} ${fmt.dateTime(drawing.t1)}`)),
      drawings.length
        ? button('Clear drawings', {
          variant: 'quiet',
          icon: 'trash',
          onClick: async () => {
            try {
              await api.put('/api/markets/drawings', {
                symbol: snapshot.symbol,
                interval: snapshot.interval,
                drawings: [],
              });
              toast('Drawings cleared for this chart', { tone: 'ok' });
            } catch (error) {
              toast(error.message, { tone: 'error' });
            }
          },
        })
        : null);
  }

  function renderAppearance() {
    render(appearanceRoot,
      sectionLabel('', 'Chart skin'),
      el('div', { class: 'row row--wrap' }, skins.map((skin) => chip(skin.label, {
        active: skin.id === activeSkin,
        onClick: () => applySkin(skin),
      }))),
      sectionLabel('', 'Candle colours'),
      el('div', { class: 'row row--wrap' }, themes.map((theme) => {
        const active = theme.bull === candleColors.bull && theme.bear === candleColors.bear;
        return el('button', {
          class: `chip chip--button${active ? ' chip--active' : ''}`,
          type: 'button',
          title: `${theme.bull} / ${theme.bear}`,
          onClick: () => applyCandles(theme),
        },
        el('span', { style: { width: '9px', height: '9px', borderRadius: '2px', background: theme.bull } }),
        el('span', { style: { width: '9px', height: '9px', borderRadius: '2px', background: theme.bear } }),
        el('span', { text: theme.label }));
      })),
      sectionLabel('', 'Hidden instruments'),
      el('div', { class: 'row row--wrap' }, pairs.map((pair) => chip(pair.pair, { active: pair.hidden, onClick: () => toggleHidden(pair) }))),
      el('div', { class: 'row' },
        mono(`${hidden.length} hidden`),
        button(hidden.length ? 'Show all' : 'Nothing hidden', {
          variant: 'quiet',
          onClick: () => setHidden([]),
          disabled: hidden.length === 0,
        })),
      el('div', { class: 'hint hint--dim' },
        'A skin also sets its own candle pair, exactly like picking it on the phone. ',
        'Hidden instruments stay in the tracked list — they are only folded away.'));
  }

  // ------------------------------------------------------------------- actions

  async function openChart(row, interval) {
    const symbol = row?.symbol || snapshot.symbol;
    if (!symbol) {
      toast('Pick an instrument first', { tone: 'error' });
      return;
    }
    chartBusy.style.display = 'flex';
    try {
      const result = await api.post('/api/markets/chart/open', {
        symbol,
        interval: interval || snapshot.interval || '15',
        bars: Number(historySelect.value || 300),
      });
      applyChart(result);
      toast(`${symbol} · ${result.interval} — the phone follows this chart`, { tone: 'ok' });
    } catch (error) {
      toast(error.message, { tone: 'error', title: 'Chart' });
    } finally {
      chartBusy.style.display = 'none';
    }
  }

  async function toggleHidden(row) {
    const next = row.hidden ? hidden.filter((pair) => pair !== row.pair) : [...hidden, row.pair];
    await setHidden(next);
  }

  async function setHidden(list) {
    try {
      const result = await api.put('/api/markets/hidden', { pairs: list });
      hidden = result.hidden || list;
      pairs = pairs.map((pair) => ({ ...pair, hidden: hidden.includes(pair.pair) }));
      renderPairs();
      renderAppearance();
      toast(`${hidden.length} instrument(s) hidden`, { tone: 'ok' });
    } catch (error) {
      toast(error.message, { tone: 'error' });
    }
  }

  async function applySkin(skin) {
    try {
      const result = await api.put('/api/markets/skin', { id: skin.id });
      activeSkin = skin.id;
      if (result.skin) {
        candleColors = { bull: result.skin.bull, bear: result.skin.bear };
      }
      paintChartStyle();
      renderAppearance();
      toast(`Skin '${skin.label}' applied on the phone too`, { tone: 'ok' });
    } catch (error) {
      toast(error.message, { tone: 'error' });
    }
  }

  async function applyCandles(theme) {
    try {
      const result = await api.put('/api/markets/candles', { theme: theme.id });
      candleColors = { bull: result.bull, bear: result.bear };
      paintChartStyle();
      renderAppearance();
      toast('Candle colours updated everywhere', { tone: 'ok' });
    } catch (error) {
      toast(error.message, { tone: 'error' });
    }
  }

  function paintChartStyle() {
    const skin = skins.find((entry) => entry.id === activeSkin) || skins[0] || {};
    chart.setStyle({
      background: skin.background || '#101010',
      grid: skin.grid || 'rgba(233,228,214,0.08)',
      axisText: skin.axisText || '#8b877b',
      crosshair: skin.crosshair || 'rgba(233,228,214,0.4)',
      crosshairChip: skin.crosshairChip || '#2b2e31',
      chipText: skin.chipText || '#f7f8f9',
      legendTitle: skin.legendTitle || '#e9e4d6',
      legendLabel: skin.legendLabel || '#8b877b',
      accent: skin.accent || '#3bc47a',
      bull: candleColors.bull || skin.bull || '#0ab312',
      bear: candleColors.bear || skin.bear || '#0f0f0f',
    });
    chart.redraw();
  }

  function applyChart(payload) {
    snapshot = { ...snapshot, ...payload };
    if (payload.requestedBars) historySelect.value = String(payload.requestedBars);
    chart.setAlerts(alertLevels.filter((a) => a.enabled && a.symbol === snapshot.symbol));
    chart.update(snapshot);
    chart.setDrawings(payload.drawings || []);
    renderIntervals();
    renderChartActions();
    renderDrawings(payload.drawings || []);
    renderPairs();
  }

  // ---------------------------------------------------------------- live events

  off.push(bus.on('quotes.update', (data) => {
    (data?.quotes || []).forEach((quote) => quotes.set(quote.symbol, quote));
    renderPairs();
  }));

  off.push(bus.on('chart.update', (data) => {
    if (!data) return;
    snapshot = { ...snapshot, ...data };
    if (data.requestedBars) historySelect.value = String(data.requestedBars);
    chart.update(snapshot);
    chart.setAlerts(alertLevels.filter((a) => a.enabled && a.symbol === snapshot.symbol));
    renderIntervals();
    renderChartActions();
    renderStatus();
    renderPairs();
  }));

  off.push(bus.on('settings.changed', (data) => {
    if (!data) return;
    activeSkin = data.chartSkin || activeSkin;
    candleColors = { bull: data.candleBull || candleColors.bull, bear: data.candleBear || candleColors.bear };
    hidden = data.hiddenPairs || hidden;
    pairs = pairs.map((pair) => ({ ...pair, hidden: hidden.includes(pair.pair) }));
    paintChartStyle();
    renderPairs();
    renderAppearance();
  }));

  off.push(bus.on('alerts.changed', () => loadAlerts()));
  await loadAll();
  await loadAlerts();
  if (snapshot.symbol) chart.update(snapshot);

  return () => {
    off.forEach((dispose) => dispose());
    alertDialog?.close();
    indicatorDialog?.close();
    chart.destroy();
  };
}

function header(feature) {
  return el('div', { class: 'stack', style: { gap: '4px' } },
    sectionLabel(feature.rune || '𐱅', feature.title || 'Markets'),
    el('div', { class: 'row row--wrap' },
      el('span', { class: 'hint grow', text: feature.summary || '' }),
      pill(`mirrors ${feature.screen || 'MarketsScreen'}`)));
}
