import indicatorsView from './indicators.js';
import { region, renderWorkspace } from '../desktop.js';
/**
 * Markets — Bento's chart document, Classic's chart behaviour.
 *
 * The canvas, drawing engine, replay helpers and alert-condition grammar are the
 * shared `chart.js` / `replay-timeframes.js` / `alert-condition.js` modules — not
 * a second implementation. Bento draws the controls as tiles and sheets. It uses
 * the same open/panes/drawings/skins/background/candles/hidden/alerts/indicator
 * endpoints with the same payloads as `js/views/markets.js`.
 */

import {
  api, report, getChart, getMarketPairs, getSkins, getCandleThemes, getPanes,
  getDrawings, openChart, setPaneLayout, openPane, refreshMarkets, setSkin,
  setBackground, setCandles, setDrawings,
  getAlerts, saveAlert, getAttached, runIndicator, query,
} from '../actions.js';
import { openSendToJournalSheet, openHistoricalBacktestSheet } from '../flows.js';
import { createChart, DRAWING_TOOLS, timeAlertLabel } from '../../chart.js';
import {
  ALERT_CONDITIONS, applyConditionSelect, conditionHelp, DEFAULT_CONFIRMATION_CONFIG,
  selectValueForDraft, buildConfirmationFields,
} from '../../alert-condition.js';
import {
  btn, chip, circleBtn, crumb, el, hint, input, label, mono, openSheet, render,
  scrollRow, select, tile, titleRow, toggle, flower, icon, donut,
} from '../kit.js';

const BAR_OPTIONS = [300, 500, 1000, 2000, 5000];

export default async function marketsView(ctx) {
  const page = el('div', { class: 'b-stack' });
  const controls = el('div', { class: 'b-stack' });
  const actionsHost = el('div', { class: 'b-stack' });
  const toolsHost = el('div', { class: 'b-stack' });
  const chartRoot = el('div', { class: 'b-chart-frame', style: { height: '320px', padding: '0', overflow: 'hidden' } });
  const replayOverlay = el('div', { class: 'b-replay-host' });
  const paneHost = el('div', { class: 'b-grid' });
  const indicatorHost = el('div', { class: 'b-stack' });
  const footer = el('div', { class: 'b-stack' });
  const desktopControls = el('div', { class: 'b-market-desktop-controls' });
  const quickActions = el('div', { class: 'b-desktop-only b-market-quick-actions' });
  const contextHost = el('div', { class: 'b-desktop-only b-stack b-market-context' });
  const replayPromptHost = el('div', { class: 'b-desktop-only b-market-replay-prompt' });
  const replayInspector = el('div', { class: 'b-desktop-only b-replay-inspector' });
  const layoutHost = el('div', { class: 'b-desktop-only b-market-layouts' });
  const favoritesHost = el('div', { class: 'b-tool-favorites', role: 'toolbar', 'aria-label': 'Favorite drawing tools' });
  chartRoot.append(favoritesHost);
  let pinnedTools = [];
  try { pinnedTools = JSON.parse(localStorage.getItem('bento.pinnedTools') || '["trend","h","rect"]'); } catch {}
  if (!Array.isArray(pinnedTools)) pinnedTools = [];
  let indicatorPanel = null;
  let indicatorView = null;
  let fullscreen = ctx.parts[0] === 'fullscreen';
  const favoritesObserver = new ResizeObserver(() => {
    favoritesHost.style.left = `${Math.max(0, Math.min(parseFloat(favoritesHost.style.left) || 48, chartRoot.clientWidth - favoritesHost.offsetWidth))}px`;
    favoritesHost.style.top = `${Math.max(0, Math.min(parseFloat(favoritesHost.style.top) || 12, chartRoot.clientHeight - favoritesHost.offsetHeight))}px`;
  });
  favoritesObserver.observe(chartRoot);
  let snapshot = { symbol: '', interval: '', candles: [], loading: true, status: 'Loading chart…' };
  let pairs = [];
  let intervals = [];
  let quotes = new Map();
  let skins = { skins: [], backgrounds: [], style: {} };
  let candleThemes = { themes: [], appearance: {} };
  let panes = { layouts: [], panes: [] };
  let alerts = [];
  let indicators = [];
  let hiddenIndicators = new Set();
  let activeTool = 'none';
  let bars = 300;
  let disposed = false;
  let drawingTimer = 0;
  let off = [];
  let paneCharts = [];
  let historySheet = null;
  let replaying = false;
  let chart = createChart(chartRoot, {
    overlayHost: chartRoot,
    onAlert: (price, symbol) => alertSheet(price, symbol),
    onBoxAlert: (box) => box && objectSheet(box.id || box.drawing?.id, 'box'),
    onLevel: (level) => level && objectSheet(level.id || level.drawing?.id, 'level'),
    onDrawingsChange: persistDrawings,
    onToolChange: (tool) => { activeTool = tool; paintTools(); },
    onSelectionChange: (drawing, selection, reason) => {
      if (drawing && reason === 'tap') objectSheet(drawing.id, 'drawing');
    },
  });
  chartRoot.append(replayOverlay);

  renderWorkspace(page, 'markets',
    region('heading', titleRow('Markets')),
    region('controls', controls, desktopControls, layoutHost), region('plot', chartRoot),
    region('tools', toolsHost), region('actions', actionsHost, quickActions),
    region('panes', paneHost), region('indicators', indicatorHost), region('quotes', replayPromptHost, replayInspector), region('context', contextHost), region('footer', footer));
  page.classList.toggle('is-fullscreen', ctx.parts[0] === 'fullscreen');

  let reloadGeneration = 0;
  async function reload() {
    if (replaying || disposed) return;
    const generation = ++reloadGeneration;
    const current = () => !disposed && !replaying && generation === reloadGeneration;
    // Render the chart independently of optional settings, panes and studies.
    // A slow phone/upstream must not keep the route hidden behind Promise.all.
    const optional = (request, apply) => request.then((payload) => {
      if (!current()) return;
      apply(payload);
      paint();
    }).catch(() => {});
    optional(getMarketPairs(), (payload) => { pairs = payload.pairs || []; });
    optional(getSkins(), (payload) => { skins = payload; chart.setStyle(chartStyle()); });
    optional(getCandleThemes(), (payload) => { candleThemes = payload; chart.setStyle(chartStyle()); });
    optional(getPanes(), (payload) => { panes = payload; mountPanes(); });
    optional(getAlerts(), (payload) => { alerts = payload.alerts || []; chart.setAlerts(alerts.filter((alert) => alert.symbol === snapshot.symbol)); });
    try {
      const chartPayload = await getChart();
      if (!current()) return;
      intervals = chartPayload.intervals || [];
      applyChart(chartPayload);
      hydrateDrawings();
      loadInsights();
    } catch (error) {
      if (!current()) return;
      applyChart({ loading: false, failed: true, status: error.message || 'Chart unavailable' });
    }
  }

  function chartStyle() {
    const skin = skins.style || skins.skins?.[0] || {};
    const style = {
      background: skin.background || '#101010', grid: skin.grid, axisText: skin.axisText,
      crosshair: skin.crosshair, crosshairChip: skin.crosshairChip, chipText: skin.chipText,
      legendTitle: skin.legendTitle, legendLabel: skin.legendLabel, accent: skin.accent,
      bull: candleThemes.bull || skin.bull, bear: candleThemes.bear || skin.bear,
      ...(candleThemes.appearance || {}),
    };
    return Object.fromEntries(Object.entries(style).filter(([, value]) => value !== undefined));
  }
  function applyChart(payload) {
    const previousSymbol = snapshot.symbol;
    snapshot = { ...snapshot, ...payload };
    chart.setStyle(chartStyle());
    chart.update(snapshot);
    chart.setAlerts(alerts.filter((alert) => alert.symbol === snapshot.symbol));
    chart.setTimeAlerts(alerts.filter((alert) => alert.kind === 'time' || alert.isTimeAlert)
      .map((alert) => ({ id: alert.id, triggerTime: alert.triggerTime, label: alert.pair })));
    if (previousSymbol !== snapshot.symbol) chart.setDrawings([]);
    paint();
  }
  async function hydrateDrawings() {
    if (!snapshot.symbol) return;
    try {
      const symbol = snapshot.symbol, interval = snapshot.interval;
      const payload = await getDrawings({ symbol, interval });
      if (disposed || symbol !== snapshot.symbol || interval !== snapshot.interval) return;
      chart.setDrawings(payload.drawings || []);
    } catch (error) { if (!disposed) ctx.toast(error.message, { tone: 'error' }); }
  }
  function persistDrawings(list) {
    window.clearTimeout(drawingTimer);
    drawingTimer = window.setTimeout(() => {
      if (!snapshot.symbol) return;
      const supported = (list || []).filter((drawing) => chart.supportedSyncTools.has(drawing.tool));
      report(ctx, () => setDrawings({ symbol: snapshot.symbol, interval: snapshot.interval, drawings: supported }), 'Drawings synced');
    }, 350);
  }

  function paint() {
    const current = pairs.find((pair) => pair.symbol === (snapshot.liveSymbol || snapshot.symbol));
    const price = quotes.get(snapshot.symbol)?.price || snapshot.candles?.at(-1)?.c;
    paintDesktopControls(current, price);
    paintTools();
    page.classList.toggle('is-replaying', replaying);
    render(footer);
    chartRoot.style.height = fullscreen ? 'calc(100dvh - 160px)' : '420px';
    chart.redraw();
  }

  function paintDesktopControls(current, price) {
    render(desktopControls,
      el('div', { class: 'b-market-instrument' }, flower({ glyph: ({ XAUUSD: 'Au', XAGUSD: 'Ag', BTCUSD: '₿', EURUSD: 'Eu', GBPUSD: '£' })[String(snapshot.symbol).split(':').pop()] || current?.pair?.slice(0, 2) || '—', color: 'var(--accent)', size: 32 }),
        btn(current?.pair || snapshot.symbol || 'Choose instrument', { variant: 'quiet', onClick: instrumentPicker }),
        mono(price ? Number(price).toFixed(current?.fixed ?? 5) : '—')),
      el('div', { class: 'b-timeframes', role: 'tablist', 'aria-label': 'Chart timeframe' },
        ...intervals.map((entry) => el('button', { class: `b-timeframes__item${entry.value === snapshot.interval ? ' is-active' : ''}`,
          type: 'button', role: 'tab', 'aria-selected': String(entry.value === snapshot.interval), text: entry.label, onClick: () => chooseInterval(entry.value) }))),
      circleBtn('layers', { size: 'sm', label: 'Chart layout', onClick: panesSheet }),
      circleBtn('fullscreen', { variant: 'accent', size: 'sm', label: fullscreen ? 'Exit fullscreen' : 'Fullscreen chart',
        onClick: toggleFullscreen }),
      el('div', { class: 'b-market-commandbar' },
        select(BAR_OPTIONS.map((value) => ({ id: String(value), label: `${value} bars` })), String(bars), (value) => { bars = Number(value); openSymbol(snapshot.symbol, snapshot.interval); }),
        hint(snapshot.loading ? 'Loading chart…' : snapshot.failed ? snapshot.status : ''),
        btn(`Indicators · ${indicators.length}`, { sm: true, variant: 'ghost', onClick: openIndicators }),
        btn('Chart style', { sm: true, variant: 'ghost', icon: 'palette', onClick: styleSheet }),
        btn('Alert', { sm: true, icon: 'bell', onClick: () => { chart.setAlertMode(true); ctx.toast('Tap the chart to set a price alert'); } }),
        btn('Replay', { sm: true, variant: 'ghost', icon: 'clock', onClick: startReplay }),
        btn('Journal', { sm: true, variant: 'ghost', icon: 'book', onClick: sendJournal }),
        btn('Checklist', { sm: true, variant: 'quiet', onClick: () => ctx.go('checklist') }),
        btn('Sessions', { sm: true, variant: 'quiet', onClick: () => ctx.go('sessions') }),
        circleBtn('refresh', { size: 'sm', label: 'Refresh chart', onClick: () => report(ctx, refreshMarkets, 'Markets refreshed').then(reload) }),
        el('div', { class: 'b-grow' }),
        circleBtn('undo', { size: 'sm', label: 'Undo drawing', onClick: () => chart.undo() }),
        circleBtn('redo', { size: 'sm', label: 'Redo drawing', onClick: () => chart.redo() }),

        btn('Reset view', { sm: true, variant: 'quiet', onClick: () => chart.resetView() })));
    render(layoutHost);
    page.classList.toggle('is-split', (panes.panes?.length || 1) > 1);
    page.dataset.layout = panes.layout || panes.id || 'single';
    page.dataset.paneCount = String(panes.panes?.length || 1);
    page.style.setProperty('--pane-columns', String(Math.max(1, panes.columns || 2)));
    page.style.setProperty('--pane-rows', String(Math.max(1, panes.rows || 1)));
    if (replaying) desktopControls.prepend(chip('Historical replay · simulated only', { active: true, sm: true }));
  }

  function toolGlyph(tool) {
    return ({ ray: 'arrowUpRight', line: 'line', h: 'hline', v: 'text', ellipse: 'target', fib: 'levels', channel: 'layers', measure: 'sliders', long: 'arrowUp', short: 'arrowDown', erase: 'trash', none: 'cursor' })[tool.id] || tool.icon;
  }
  function useTool(id) { activeTool = id; chart.setTool(id); paintTools(); }
  function paintTools() {
    const groups = { Pointer: ['none', 'erase'], Lines: ['trend', 'ray', 'line', 'h', 'v'],
      Shapes: ['rect', 'ellipse', 'fib', 'channel'], Positions: ['long', 'short'], Annotate: ['brush', 'text', 'measure'] };
    render(toolsHost, el('div', { class: 'b-market-toolrail', role: 'toolbar', 'aria-label': 'Drawing tools' },
      ...Object.entries(groups).map(([name, ids]) => {
        const selected = DRAWING_TOOLS.find((tool) => ids.includes(activeTool) && tool.id === activeTool) || DRAWING_TOOLS.find((tool) => tool.id === ids[0]);
        return circleBtn(toolGlyph(selected), { size: 'sm', label: `${name} tools`, variant: ids.includes(activeTool) ? 'accent' : 'plain', onClick: () => {
          openSheet({ eyebrow: 'Drawing tools', title: name, body: el('div', { class: 'b-stack b-tool-choices' },
            ...DRAWING_TOOLS.filter((tool) => ids.includes(tool.id)).map((tool) => el('div', { class: 'b-row b-row--between' },
              btn(tool.label, { variant: activeTool === tool.id ? 'accent' : 'ghost', icon: toolGlyph(tool), onClick: () => { useTool(tool.id); ctx.closeSheet(); } }),
              circleBtn('star', { size: 'sm', label: `Favorite ${tool.label}`, variant: pinnedTools.includes(tool.id) ? 'accent' : 'plain', onClick: (event) => {
                pinnedTools = pinnedTools.includes(tool.id) ? pinnedTools.filter((id) => id !== tool.id) : [...pinnedTools, tool.id];
                try { localStorage.setItem('bento.pinnedTools', JSON.stringify(pinnedTools)); } catch {}
                event.currentTarget.classList.toggle('b-circle--accent', pinnedTools.includes(tool.id)); paintTools();
              } })))) });
        } });
      }), circleBtn('trash', { size: 'sm', label: 'Clear drawings', onClick: () => chart.clearDrawings() })));
    const grip = el('button', { type: 'button', class: 'b-favorites-grip', text: '⠿', 'aria-label': 'Move favorite tools' });
    grip.addEventListener('pointerdown', (event) => {
      event.preventDefault(); grip.setPointerCapture(event.pointerId);
      const box = favoritesHost.getBoundingClientRect(), parent = chartRoot.getBoundingClientRect();
      const dx = event.clientX - box.left, dy = event.clientY - box.top;
      grip.onpointermove = (move) => {
        favoritesHost.style.left = `${Math.max(0, Math.min(parent.width - box.width, move.clientX - parent.left - dx))}px`;
        favoritesHost.style.top = `${Math.max(0, Math.min(parent.height - box.height, move.clientY - parent.top - dy))}px`;
      };
      grip.onpointerup = grip.onpointercancel = () => { grip.onpointermove = null; };
    });
    render(favoritesHost, grip, ...DRAWING_TOOLS.filter((tool) => pinnedTools.includes(tool.id)).map((tool) => circleBtn(toolGlyph(tool), {
      size: 'sm', label: tool.label, variant: activeTool === tool.id ? 'accent' : 'plain', onClick: () => useTool(tool.id) })));
    favoritesHost.hidden = pinnedTools.length === 0;
  }
  function instrumentPicker() {
    const results = el('div', { class: 'b-stack b-instrument-results' });
    const search = input({ label: 'Search instruments', placeholder: 'Search instruments…', onInput: paintResults });
    function paintResults(value = '') {
      const rows = pairs.filter((pair) => `${pair.pair} ${pair.symbol}`.toLowerCase().includes(value.toLowerCase()));
      render(results, ...(rows.length ? rows.map((pair) => btn(pair.pair, { variant: pair.symbol === snapshot.symbol ? 'accent' : 'ghost',
        onClick: () => { ctx.closeSheet(); openSymbol(pair.symbol); } })) : [hint('No matching instruments.')]));
    }
    paintResults(); openSheet({ eyebrow: 'Markets', title: 'Choose instrument', body: el('div', { class: 'b-stack' }, search, results) }); search.focus();
  }
  async function openIndicators() {
    if (indicatorPanel) return;
    indicatorPanel = el('section', { class: 'b-chart-indicator-panel', role: 'dialog', 'aria-label': 'Chart indicators' });
    const close = () => { indicatorView?.dispose?.(); indicatorView = null; indicatorPanel?.remove(); indicatorPanel = null; loadInsights(); };
    const panel = indicatorPanel;
    const body = el('div', { class: 'b-indicator-panel-body' }, hint('Loading indicators…'));
    indicatorPanel.append(titleRow('Chart indicators', { right: circleBtn('close', { size: 'sm', label: 'Close chart indicators', onClick: close }) }), body);
    document.body.append(indicatorPanel);
    try {
      const view = await indicatorsView(ctx);
      if (indicatorPanel !== panel || disposed) { view.dispose?.(); return; }
      indicatorView = view; render(body, view.node || view);
    } catch (error) { render(body, hint(error.message)); }
  }
  function toggleFullscreen() {
    fullscreen = !fullscreen;
    page.classList.toggle('is-fullscreen', fullscreen);
    paint(); requestAnimationFrame(() => { chart.redraw(); paneCharts.forEach((entry) => entry.chart.redraw()); });
  }
  const exitFullscreen = (event) => {
    if (event.key !== 'Escape' || document.querySelector('.b-sheet')) return;
    if (indicatorPanel) { indicatorView?.dispose?.(); indicatorView = null; indicatorPanel.remove(); indicatorPanel = null; loadInsights(); }
    else if (fullscreen) toggleFullscreen();
  };
  document.addEventListener('keydown', exitFullscreen);

  async function chooseInterval(value) {
    if (replaying && historySheet?.setTimeframe) await historySheet.setTimeframe(value);
    else await openSymbol(snapshot.symbol, value);
  }

  async function openSymbol(symbol, interval = snapshot.interval) {
    if (!symbol) return;
    if (replaying && historySheet?.setTimeframe) {
      if (symbol !== snapshot.liveSymbol && symbol !== snapshot.symbol) {
        ctx.toast('Exit the replay before changing instruments', { tone: 'error' });
        return;
      }
      await historySheet.setTimeframe(interval);
      return;
    }
    const answer = await report(ctx, () => openChart({ symbol, interval, bars }), 'Chart opened');
    if (answer.ok) { applyChart(answer.result); await hydrateDrawings(); await loadInsights(); }
  }

  function snapshotForJournal(replayFlag = false) {
    const rawSymbol = snapshot.liveSymbol || snapshot.symbol || '';
    const bare = String(rawSymbol).split(':').pop().toUpperCase();
    const matched = pairs.find((entry) =>
      entry.symbol === snapshot.symbol || entry.symbol === rawSymbol ||
      String(entry.symbol || '').split(':').pop().toUpperCase() === bare);
    return {
      ...snapshot,
      pair: matched?.pair || snapshot.pair || rawSymbol || snapshot.symbol,
      precision: Number.isInteger(matched?.fixed) ? matched.fixed : snapshot.precision,
      intervalLabel: replayFlag
        ? (snapshot.timeframeLabel || `${intervals.find((entry) => entry.value === snapshot.interval)?.label || snapshot.interval} REPLAY`)
        : (intervals.find((entry) => entry.value === snapshot.interval)?.label || snapshot.interval),
      replay: replayFlag === true,
    };
  }

  function sendJournal() {
    openSendToJournalSheet(ctx, {
      chart,
      snapshot: snapshotForJournal(replaying),
      onSaved: () => ctx.toast('Saved to journal', { tone: 'ok' }),
    });
  }

  function inlineReplayPrompt() {
    const root = el('div', { class: 'b-stack' });
    const panel = tile({ wide: true, pad: 'lg' },
      el('div', { class: 'b-row b-row--between' }, label('Replay setup'),
        circleBtn('close', { size: 'sm', label: 'Close replay setup', onClick: () => historySheet?.exit?.() })), root);
    render(replayPromptHost, panel);
    page.classList.add('is-replay-setup');
    return { root, panel, repaint: (...children) => render(root, ...children),
      close: () => { panel.remove(); page.classList.remove('is-replay-setup'); } };
  }

  function startReplay() {
    if (!snapshot.symbol) { ctx.toast('Choose an instrument first', { tone: 'error' }); return; }
    const liveSymbol = snapshot.liveSymbol || String(snapshot.symbol).replace(/^HISTDATA:/i, '');
    snapshot = { ...snapshot, symbol: liveSymbol, liveSymbol };
    if (window.matchMedia('(min-width: 721px)').matches) historySheet?.exit?.();
    else historySheet?.close();
    historySheet = openHistoricalBacktestSheet(ctx, liveSymbol, {
      overlay: replayOverlay,
      ...(window.matchMedia('(min-width: 721px)').matches ? { createPrompt: inlineReplayPrompt, inspector: replayInspector } : {}),
      onSendToJournal: (simulation) => openSendToJournalSheet(ctx, {
        chart, simulation, snapshot: snapshotForJournal(true),
        onSaved: () => ctx.toast('Saved to journal', { tone: 'ok' }),
      }),
      paint: (payload) => {
        replaying = true;
        snapshot = { ...snapshot, ...payload, liveSymbol };
        chart.setStyle(chartStyle());
        chart.update(snapshot);
        paint();
      },
      enter: () => { replaying = true; paint(); },
      exit: () => {
        replaying = false;
        historySheet = null;
        replayOverlay.replaceChildren();
        if (!disposed) getChart().then(applyChart).catch(() => {});
      },
    });
  }

  function styleSheet() {
    const sheet = openSheet({ eyebrow: 'Chart style', title: 'Appearance', body: el('div', { class: 'b-stack' }) });
    const root = sheet.body.firstElementChild;
    function repaint() {
      render(root,
        titleRow('Chart appearance'),
        tile({ wide: true, pad: 'lg' }, label('Skin'),
          scrollRow(...(skins.skins || []).map((skin) => chip(skin.label, {
            active: skin.id === skins.active, onClick: () => report(ctx, () => setSkin(skin.id), 'Skin applied').then(async () => {
              skins = await getSkins(); applyChart(snapshot); repaint();
            }),
          })))),
        tile({ wide: true, pad: 'lg' }, label('Background'),
          scrollRow(chip('Default', { active: skins.background === 'default', onClick: () => chooseBackground({ id: 'default' }) }),
            ...(skins.backgrounds || []).filter((entry) => entry.id !== 'default').map((entry) => chip(entry.label, {
              active: entry.id === skins.background, onClick: () => chooseBackground({ id: entry.id }),
            }))),
          input({ label: 'Custom hex', placeholder: '#10243a', mono: true }),
          btn('Apply colour', { sm: true, variant: 'ghost', onClick: () => {
            const field = root.querySelector('input[aria-label="Custom hex"]');
            chooseBackground({ color: field?.value.trim() });
          } })),
        tile({ wide: true, pad: 'lg' }, label('Candles'),
          scrollRow(...(candleThemes.themes || []).map((theme) => chip(theme.label, {
            active: theme.active, onClick: () => chooseCandles({ theme: theme.id }),
          }))),
          ...['showBody', 'showBorder', 'showWick', 'previousClose'].map((key) => tile({ pad: 'sm' }, label(key),
            toggle(candleThemes.appearance?.[key] !== false, (value) => chooseCandles({ [key]: value }))))));
    }
    async function chooseBackground(choice) {
      const answer = await report(ctx, () => setBackground(choice), 'Background applied');
      if (answer.ok) { skins = await getSkins(); applyChart(snapshot); repaint(); }
    }
    async function chooseCandles(patch) {
      const answer = await report(ctx, () => setCandles(patch), 'Candles updated');
      if (answer.ok) { candleThemes = await getCandleThemes(); applyChart(snapshot); repaint(); }
    }
    repaint();
    return sheet;
  }

  function panesSheet() {
    const sheet = openSheet({ eyebrow: 'Chart panes', title: 'Split view', body: el('div', { class: 'b-stack' }) });
    const root = sheet.body.firstElementChild;
    function repaint() {
      render(root,
        hint(`${panes.panes?.length || 1} pane(s) · ${panes.label || 'single'}`),
        scrollRow(...(panes.layouts || []).map((layout) => chip(layout.label, {
          active: layout.active, onClick: () => report(ctx, () => setPaneLayout(layout.id), 'Layout changed').then(async () => {
            panes = await getPanes(); mountPanes(); repaint(); paint();
          }),
        }))),
        ...(panes.panes || []).map((pane, index) => tile({ wide: true, pad: 'lg', class: 'b-form-card' }, label(`Pane ${index + 1}`), label('Instrument'),
          select(pairs.map((pair) => ({ id: pair.symbol, label: pair.pair })), pane.symbol, (symbol) => report(ctx,
            () => openPane({ index, symbol, interval: pane.interval || snapshot.interval, bars }), 'Pane opened').then(async () => {
              panes = await getPanes(); mountPanes(); repaint();
            })),
          label('Timeframe'), select(intervals.map((entry) => ({ id: entry.value, label: entry.label })), pane.interval, (interval) => report(ctx,
            () => openPane({ index, symbol: pane.symbol || snapshot.symbol, interval, bars }), 'Pane opened').then(async () => {
              panes = await getPanes(); mountPanes(); repaint();
            })))));
    }
    repaint();
    return sheet;
  }

  function mountPanes() {
    const list = (panes.panes || []).slice(1);
    if (paneCharts.length === list.length) {
      list.forEach((pane, index) => {
        const entry = paneCharts[index];
        entry.snapshot = { ...entry.snapshot, ...pane };
        entry.chart.setStyle(chartStyle());
        entry.chart.update(entry.snapshot);
      });
      return;
    }
    paneCharts.forEach((entry) => entry.chart.destroy());
    paneCharts = [];
    render(paneHost);
    list.forEach((pane) => {
      const root = el('div', { class: 'b-chart-frame', style: { height: '240px', padding: '0', overflow: 'hidden' } });
      const paneChart = createChart(root, { overlayHost: root, onDrawingsChange: (drawings) => {
        report(ctx, () => setDrawings({ symbol: pane.symbol, interval: pane.interval,
          drawings: drawings.filter((drawing) => paneChart.supportedSyncTools.has(drawing.tool)) }), 'Pane drawings synced');
      } });
      paneChart.setStyle(chartStyle());
      paneChart.update(pane);
      paneHost.append(root);
      paneCharts.push({ root, chart: paneChart, snapshot: pane });
    });
  }

  let insightGeneration = 0;
  async function loadInsights() {
    if (disposed || !snapshot.symbol || !snapshot.interval || !snapshot.candles?.length) return;
    try {
      const generation = ++insightGeneration;
      const symbol = snapshot.symbol, interval = snapshot.interval;
      const current = () => !disposed && generation === insightGeneration && symbol === snapshot.symbol && interval === snapshot.interval;
      const payload = await getAttached({ symbol, interval });
      if (!current()) return;
      indicators = payload.attached || [];
      hiddenIndicators = new Set(payload.hidden || []);
      const merged = { boxes: [], hlines: [], lines: [], plots: [], labels: [], bgcolors: [], tables: [] };
      for (const item of indicators.filter((entry) => !hiddenIndicators.has(entry.id) && entry.visible !== false)) {
        try {
          const answer = await runIndicator({ attachmentId: item.id, symbol: snapshot.symbol,
            interval: snapshot.interval, settings: item.settings || {} });
          if (!current()) return;
          if (!answer?.result) continue;
          Object.keys(merged).forEach((key) => { if (Array.isArray(answer.result[key])) merged[key].push(...answer.result[key]); });
          if (answer.result.table) merged.tables.push(answer.result.table);
        } catch { /* one failing study must not blank the others */ }
      }
      if (!current()) return;
      chart.setInsights(merged);
      paint();
    } catch (error) { if (!disposed) ctx.toast(error.message, { tone: 'error' }); }
  }

  function alertSheet(price, sourceSymbol = snapshot.symbol) {
    chart.setAlertMode(false);
    const pair = pairs.find((entry) => entry.symbol === sourceSymbol);
    if (!pair) return;
    const draft = {
      pair: pair.pair, target: price.toFixed(pair.fixed ?? 5),
      channel: 'Phone', note: '', confirmationMode: 'none',
      confirmationConfig: { ...DEFAULT_CONFIRMATION_CONFIG },
    };
    const condition = select(ALERT_CONDITIONS.map(([id, title]) => ({ id, label: title })), 'none', (value) => {
      applyConditionSelect(draft, value);
      help.textContent = conditionHelp(draft.confirmationMode, draft.confirmationConfig);
      confirmation.sync();
    });
    const help = hint(conditionHelp(draft.confirmationMode, draft.confirmationConfig));
    const confirmation = buildConfirmationFields(draft, { selectNode: condition, onSummaryChange: () => { help.textContent = conditionHelp(draft.confirmationMode, draft.confirmationConfig); } });
    confirmation.classList.add('b-confirmation-fields');
    const target = input({ value: draft.target, label: 'Target', mono: true, onInput: (value) => { draft.target = value; } });
    const note = input({ label: 'Note', onInput: (value) => { draft.note = value; } });
    const sheet = openSheet({ eyebrow: 'Price alert', title: pair.pair,
      body: el('div', { class: 'b-stack' },
        tile({ wide: true, pad: 'lg' }, label('Target'), target, label('Condition'), condition, help, confirmation, label('Note'), note),
        btn('Arm alert', { icon: 'check', wide: true, onClick: async () => {
          const value = Number(draft.target);
          if (!Number.isFinite(value) || value <= 0) { ctx.toast('Enter a positive target price', { tone: 'error' }); return; }
          const answer = await report(ctx, () => saveAlert(draft), 'Alert armed');
          if (answer.ok) { ctx.closeSheet(); alerts = (await getAlerts()).alerts || []; applyChart(snapshot); }
        } })) });
    return sheet;
  }

  function timeAlertSheet(when, sourceSymbol = snapshot.symbol) {
    const time = Number(when);
    const pair = pairs.find((entry) => entry.symbol === sourceSymbol) || { pair: sourceSymbol };
    if (!Number.isFinite(time)) { ctx.toast('That vertical level has no valid time.', { tone: 'error' }); return; }
    const local = (value) => {
      const d = new Date(value), pad = (n) => String(n).padStart(2, '0');
      return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}T${pad(d.getHours())}:${pad(d.getMinutes())}`;
    };
    const draft = { pair: pair.pair, triggerTime: local(time), channel: 'Phone', note: '' };
    const whenField = input({ type: 'datetime-local', value: draft.triggerTime, label: 'When',
      onInput: (value) => { draft.triggerTime = value; } });
    const note = input({ label: 'Note', onInput: (value) => { draft.note = value; } });
    const preview = hint(timeAlertLabel(time, snapshot.interval));
    openSheet({ eyebrow: 'Time alert', title: pair.pair,
      body: el('div', { class: 'b-stack' },
        tile({ wide: true, pad: 'lg' }, label('When'), whenField, label('Note'), note, preview),
        btn('Arm time alert', { icon: 'clock', wide: true, onClick: async () => {
          const moment = new Date(draft.triggerTime).getTime();
          if (!Number.isFinite(moment) || moment <= Date.now()) { ctx.toast('Pick a future moment.', { tone: 'error' }); return; }
          const answer = await report(ctx, () => saveAlert({ ...draft, kind: 'time', triggerTime: moment }), 'Time alert armed');
          if (answer.ok) { ctx.closeSheet(); alerts = (await getAlerts()).alerts || []; applyChart(snapshot); }
        } })) });
  }

  function objectSheet(id, kind) {
    if (!id || !chart.findDrawing(id)) return;
    chart.setSelectionById(id);
    const drawing = chart.findDrawing(id);
    const note = input({ value: drawing.note || '', label: 'Note', onInput: () => {} });
    const sheet = openSheet({ eyebrow: 'Drawing', title: `${kind} · ${drawing.tool}`,
      body: el('div', { class: 'b-stack' },
        tile({ wide: true, pad: 'lg' }, label('Note'), note,
          btn('Save note', { sm: true, onClick: () => { chart.setNoteById(id, note.value); persistDrawings(chart.getDrawings()); ctx.closeSheet(); } })),
        btn('Time alert at this level', { wide: true, variant: 'ghost', onClick: () => { ctx.closeSheet(); timeAlertSheet(drawing.t1, snapshot.symbol); } }),
        btn('Duplicate', { wide: true, variant: 'ghost', onClick: () => { chart.duplicateSelected(); persistDrawings(chart.getDrawings()); ctx.closeSheet(); } }),
        btn('Lock / unlock', { wide: true, variant: 'ghost', onClick: () => { chart.toggleLockById(id); persistDrawings(chart.getDrawings()); ctx.closeSheet(); } }),
        btn('Delete', { wide: true, variant: 'quiet', onClick: () => { chart.deleteDrawingById(id); persistDrawings(chart.getDrawings()); ctx.closeSheet(); } })) });
    return sheet;
  }

  // Mount immediately, including on failed/slow chart connections. Subscribe
  // before the first response so live updates cannot be lost during startup.
  paint();
  async function initialise() {
    await reload();
    if (disposed) return;
    const params = ctx.params || {};
    if (params.symbol) await openSymbol(params.symbol, params.interval || snapshot.interval);
    if (disposed) return;
    if (ctx.parts[0] === 'backtest') startReplay();
    if (ctx.parts[0] === 'send') sendJournal();
  }
  initialise().catch((error) => { if (!disposed) ctx.toast(error.message, { tone: 'error' }); });

  off = [
    ctx.on?.('chart.update', (data) => { if (data && !replaying) applyChart(data); }),
    ctx.on?.('quotes.update', (data) => {
      (data?.quotes || []).forEach((quote) => quotes.set(quote.symbol, quote));
      paint();
    }),
    ctx.on?.('panes.update', (data) => {
      if (!data || data.index === 0) return;
      const entry = paneCharts[data.index - 1];
      if (entry) { entry.snapshot = { ...entry.snapshot, ...data }; entry.chart.update(entry.snapshot); }
    }),
    ctx.on?.('alerts.changed', () => reload()),
    ctx.on?.('settings.changed', () => reload()),
    ctx.on?.('indicators.changed', () => loadInsights()),
  ].filter(Boolean);
  return {
    node: page,
    dispose: () => {
    document.removeEventListener('keydown', exitFullscreen); indicatorView?.dispose?.(); indicatorPanel?.remove();
      disposed = true;
      favoritesObserver.disconnect();
      historySheet?.exit?.();
      window.clearTimeout(drawingTimer);
      off.forEach((dispose) => dispose());
      paneCharts.forEach((entry) => entry.chart.destroy());
      chart.destroy();
    },
  };
}
