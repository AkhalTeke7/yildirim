import { region, renderWorkspace, onDesktopEnter } from '../desktop.js';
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
  setBackground, setCandles, setDrawings, setHiddenPairs, getPairs,
  getAlerts, saveAlert, getAttached, runIndicator, hideAttachment, query, getChecklist, getSessions,
} from '../actions.js';
import { openSendToJournalSheet, openHistoricalBacktestSheet } from '../flows.js';
import { createChart, DRAWING_TOOLS, timeAlertLabel } from '../../chart.js';
import {
  ALERT_CONDITIONS, applyConditionSelect, conditionHelp, DEFAULT_CONFIRMATION_CONFIG,
  selectValueForDraft,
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
  const desktopControls = el('div', { class: 'b-desktop-only b-market-desktop-controls' });
  const quickActions = el('div', { class: 'b-desktop-only b-market-quick-actions' });
  const contextHost = el('div', { class: 'b-desktop-only b-stack b-market-context' });
  const replayPromptHost = el('div', { class: 'b-desktop-only b-market-replay-prompt' });
  const replayInspector = el('div', { class: 'b-desktop-only b-replay-inspector' });
  const layoutHost = el('div', { class: 'b-desktop-only b-market-layouts' });
  let snapshot = { symbol: '', interval: '', candles: [], loading: true, status: 'Loading chart…' };
  let pairs = [];
  let intervals = [];
  let quotes = new Map();
  let skins = { skins: [], backgrounds: [], style: {} };
  let candleThemes = { themes: [], appearance: {} };
  let panes = { layouts: [], panes: [] };
  let alerts = [];
  let hidden = [];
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
    region('heading', titleRow('Markets', { right: circleBtn('refresh', { size: 'sm', variant: 'plain', label: 'Refresh', onClick: reload }) })),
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
    optional(getPairs(), (payload) => { hidden = payload.hidden || []; });
    if (window.matchMedia('(min-width: 721px)').matches) loadDesktopContext();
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

  async function loadDesktopContext() {
    const [checklist, sessions] = await Promise.all([getChecklist().catch(() => null), getSessions().catch(() => null)]);
    if (disposed) return;
    render(contextHost,
      checklist ? tile({ tone: 'lime', wide: true, art: 'bc', pad: 'sm', click: () => ctx.go('checklist') },
        el('div', { class: 'b-row' }, el('div', { class: 'b-market-check-ring' },
          donut(checklist.total ? 100 * checklist.done / checklist.total : 0, { value: String(checklist.done || 0), thickness: 10, parts: [{ value: checklist.done || 0, color: 'var(--on-accent)' }, { value: Math.max(0, (checklist.total || 0) - (checklist.done || 0)), color: '#0002' }] })),
        el('div', {}, label('Pre-trade checklist'), el('strong', { text: 'Before you enter' }), hint(`${Math.max(0, (checklist.total || 0) - (checklist.done || 0))} left to check`)))) : null,
      sessions ? tile({ tone: 'teal', wide: true, art: 'bc', pad: 'sm', click: () => ctx.go('sessions') },
        label(sessions.now || 'Market sessions'), el('strong', { class: 'b-tile__value', text: sessions.clock || '—' }),
        hint(sessions.overlap ? `${sessions.overlap.label} · ${sessions.overlap.times}` : sessions.zone || 'Local time')) : null,
      tile({ tone: 'plum', wide: true, pad: 'sm', click: () => ctx.go('alerts') }, label(`Armed alerts · ${alerts.filter((alert) => alert.enabled).length}`),
        ...alerts.filter((alert) => alert.enabled).slice(0, 3).map((alert) => hint(`${alert.pair || alert.symbol} · ${alert.targetInput ?? alert.target ?? '—'}`))));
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
    render(controls,
      tile({ tone: 'violet', wide: true, art: 'ab', pad: 'lg' },
        el('div', { class: 'b-row b-row--between' },
          el('strong', { class: 'b-tile__value', text: current?.pair || snapshot.symbol || 'No chart open' }),
          chip(snapshot.interval || '—', { sm: true, active: true })),
        el('div', { class: 'b-row b-row--between' },
          mono(price ? Number(price).toFixed(current?.fixed ?? 5) : '—'),
          mono(snapshot.status || (snapshot.loading ? 'Loading' : snapshot.failed ? 'Failed' : 'Idle'))),
        hint(`${snapshot.candles?.length || 0} bars · ${pairs.length} instruments · ${hidden.length} hidden`),
        el('div', { class: 'b-grid', style: { marginTop: '12px' } },
          tile({ flat: true, pad: 'sm' }, label('Instrument'),
            select(pairs.map((pair) => ({ id: pair.symbol, label: pair.pair })), snapshot.symbol, (value) => openSymbol(value))),
          tile({ flat: true, pad: 'sm' }, label('Timeframe'),
            select(intervals.map((entry) => ({ id: entry.value, label: entry.label })), snapshot.interval, chooseInterval)),
          tile({ flat: true, pad: 'sm' }, label('Bars'),
            select(BAR_OPTIONS.map((value) => ({ id: String(value), label: String(value) })), String(bars), (value) => { bars = Number(value); openSymbol(snapshot.symbol, snapshot.interval); })))),
      hint('The phone follows this chart. Drawings, skins and alerts are shared with the Classic dashboard.'));
    paintDesktopControls(current, price);
    paintTools();
    render(actionsHost,
      scrollRow(
        btn('Alert line', { sm: true, variant: 'violet', icon: 'bell', onClick: () => { chart.setAlertMode(true); ctx.toast('Tap the chart to set a price alert'); } }),
        btn('Indicators', { sm: true, icon: 'activity', onClick: () => ctx.go('indicators') }),
        btn('Split view', { sm: true, variant: 'ghost', icon: 'rect', onClick: panesSheet }),
        btn('Snapshot', { sm: true, variant: 'ghost', icon: 'image', onClick: sendJournal }),
        btn('Fullscreen', { sm: true, variant: 'ghost', icon: 'fullscreen', onClick: () => ctx.go('markets/fullscreen') }),
        btn('Replay', { sm: true, variant: 'ghost', icon: 'clock', onClick: startReplay }),
        btn('Chart style', { sm: true, variant: 'ghost', icon: 'palette', onClick: styleSheet }),
        btn('Hidden', { sm: true, variant: 'ghost', icon: 'eye', onClick: hiddenSheet }),
        btn('Refresh', { sm: true, variant: 'ghost', icon: 'refresh', onClick: () => report(ctx, refreshMarkets, 'Quotes refreshed').then(reload) })),
      el('div', { class: 'b-grid' },
        btn('Undo', { sm: true, variant: 'quiet', onClick: () => chart.undo() }),
        btn('Redo', { sm: true, variant: 'quiet', onClick: () => chart.redo() }),
        btn('Clear drawings', { sm: true, variant: 'quiet', onClick: () => chart.clearDrawings() }),
        btn('Reset view', { sm: true, variant: 'quiet', onClick: () => chart.resetView() })),
      btn('Send to journal', { icon: 'book', wide: true, onClick: sendJournal }));
    render(indicatorHost, label('On chart'),
      ...(indicators.length ? indicators.map((item) => el('div', { class: 'b-row b-row--between' },
        el('span', { text: item.title || item.name || 'Study' }),
        toggle(!hiddenIndicators.has(item.id), (visible) => toggleIndicator(item, !visible)))) : [hint('No indicators attached.')]));
    render(quickActions,
      desktopAction('Alert line', 'Drag a horizontal level on the chart, then release to create an alert.', 'violet', 'bell', () => { chart.setAlertMode(true); ctx.toast('Tap the chart to set a price alert'); }),
      desktopAction('Replay backtest', 'Local history · simulated trades only.', 'lime', 'clock', startReplay),
      desktopAction('Send to journal', 'Snapshot, notes, session and time are saved with your dossier.', 'teal', 'book', sendJournal));
    page.classList.toggle('is-replaying', replaying);
    render(footer,
      hint(`Serving ${snapshot.status || 'idle'} · ${panes.panes?.length || 1} pane(s) · ${alerts.length} alert(s).`),
      btn('Open the alerts', { wide: true, variant: 'ghost', onClick: () => ctx.go('alerts') }));
    chartRoot.style.height = ctx.parts[0] === 'fullscreen' ? '70vh' : '320px';
    chart.redraw();
  }

  function desktopAction(title, description, tone, glyph, action) {
    return tile({ tone, art: 'bc', pad: 'sm', click: action },
      el('div', { class: 'b-row b-row--between' }, flower({ glyphIcon: glyph, color: 'currentColor', size: 32 }), icon('chevronRight', 16)),
      el('strong', { text: title }), hint(description));
  }

  function paintDesktopControls(current, price) {
    render(desktopControls,
      el('div', { class: 'b-market-instrument' }, flower({ glyph: ({ XAUUSD: 'Au', XAGUSD: 'Ag', BTCUSD: '₿', EURUSD: 'Eu', GBPUSD: '£' })[String(snapshot.symbol).split(':').pop()] || current?.pair?.slice(0, 2) || '—', color: 'var(--accent)', size: 32 }),
        select(pairs.map((pair) => ({ id: pair.symbol, label: pair.pair })), snapshot.liveSymbol || snapshot.symbol, openSymbol),
        mono(price ? Number(price).toFixed(current?.fixed ?? 5) : '—')),
      el('div', { class: 'b-timeframes', role: 'tablist', 'aria-label': 'Chart timeframe' },
        ...intervals.map((entry) => el('button', { class: `b-timeframes__item${entry.value === snapshot.interval ? ' is-active' : ''}`,
          type: 'button', role: 'tab', 'aria-selected': String(entry.value === snapshot.interval), text: entry.label, onClick: () => chooseInterval(entry.value) }))),
      circleBtn('layers', { size: 'sm', label: 'Chart layout', onClick: panesSheet }),
      circleBtn('fullscreen', { variant: 'accent', size: 'sm', label: ctx.parts[0] === 'fullscreen' ? 'Exit fullscreen' : 'Fullscreen chart',
        onClick: () => ctx.go(ctx.parts[0] === 'fullscreen' ? 'markets' : 'markets/fullscreen') }),
      el('div', { class: 'b-market-commandbar' },
        select(BAR_OPTIONS.map((value) => ({ id: String(value), label: `${value} bars` })), String(bars), (value) => { bars = Number(value); openSymbol(snapshot.symbol, snapshot.interval); }),
        btn(`Indicators · ${indicators.length}`, { sm: true, variant: 'ghost', onClick: () => ctx.go('indicators') }),
        btn('Chart style', { sm: true, variant: 'ghost', icon: 'palette', onClick: styleSheet }),
        el('div', { class: 'b-grow' }),
        circleBtn('undo', { size: 'sm', label: 'Undo drawing', onClick: () => chart.undo() }),
        circleBtn('redo', { size: 'sm', label: 'Redo drawing', onClick: () => chart.redo() }),
        circleBtn('trash', { size: 'sm', label: 'Clear drawings', onClick: () => chart.clearDrawings() }),
        btn('Reset view', { sm: true, variant: 'quiet', onClick: () => chart.resetView() })));
    render(layoutHost, label('Chart layout'), ...(panes.layouts || []).map((layout) => chip(layout.label, {
      active: layout.active, sm: true, onClick: async () => {
        const answer = await report(ctx, () => setPaneLayout(layout.id), 'Layout changed');
        if (answer.ok) { panes = await getPanes(); mountPanes(); paint(); }
      },
    })));
    page.classList.toggle('is-split', (panes.panes?.length || 1) > 1);
    page.dataset.layout = panes.layout || panes.id || 'single';
    page.dataset.paneCount = String(panes.panes?.length || 1);
    page.style.setProperty('--pane-columns', String(Math.max(1, panes.columns || 2)));
    page.style.setProperty('--pane-rows', String(Math.max(1, panes.rows || 1)));
    if (replaying) desktopControls.prepend(chip('Historical replay · simulated only', { active: true, sm: true }));
  }

  function paintTools() {
    render(toolsHost, label('Drawing tools'),
      scrollRow(...DRAWING_TOOLS.map((tool) => chip(tool.label, {
        active: activeTool === tool.id, sm: true,
        onClick: () => { activeTool = tool.id; chart.setTool(tool.id); paintTools(); },
      }))),
      hint('Tap a drawing to edit its note, lock it, duplicate it or arm a time alert.'),
      el('div', { class: 'b-desktop-only b-market-toolrail', role: 'toolbar', 'aria-label': 'Drawing tools' },
        ...DRAWING_TOOLS.map((tool) => circleBtn(({ ray: 'arrowUpRight', line: 'line', h: 'hline', v: 'text', ellipse: 'target', fib: 'levels', channel: 'layers', measure: 'sliders', long: 'arrowUp', short: 'arrowDown', erase: 'trash', none: 'cursor' })[tool.id] || tool.icon, { size: 'sm', label: tool.label,
          variant: activeTool === tool.id ? 'accent' : 'plain',
          onClick: () => { activeTool = tool.id; chart.setTool(tool.id); paintTools(); } }))));
  }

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

  function hiddenSheet() {
    const sheet = openSheet({ eyebrow: 'Watchlist', title: 'Hidden instruments', body: el('div', { class: 'b-stack' }) });
    const root = sheet.body.firstElementChild;
    function repaint() {
      render(root,
        titleRow('Hidden instruments'),
        hint(`${hidden.length} of ${pairs.length} hidden. Hidden instruments stay tracked.`),
        scrollRow(...pairs.map((pair) => chip(pair.pair, { active: hidden.includes(pair.pair),
          onClick: () => choose(pair.pair) }))),
        btn('Show everything', { wide: true, variant: 'ghost', onClick: () => save([]) }));
    }
    async function save(next) {
      const answer = await report(ctx, () => setHiddenPairs(next), `${next.length} instrument(s) hidden`);
      if (answer.ok) { hidden = answer.result.hidden || next; paint(); repaint(); }
    }
    function choose(pair) {
      save(hidden.includes(pair) ? hidden.filter((entry) => entry !== pair) : [...hidden, pair]);
    }
    repaint();
    return sheet;
  }

  function panesSheet() {
    const sheet = openSheet({ eyebrow: 'Chart panes', title: 'Split view', body: el('div', { class: 'b-stack' }) });
    const root = sheet.body.firstElementChild;
    function repaint() {
      render(root,
        titleRow('Split view'),
        hint(`${panes.panes?.length || 1} pane(s) · ${panes.label || 'single'}`),
        scrollRow(...(panes.layouts || []).map((layout) => chip(layout.label, {
          active: layout.active, onClick: () => report(ctx, () => setPaneLayout(layout.id), 'Layout changed').then(async () => {
            panes = await getPanes(); mountPanes(); repaint(); paint();
          }),
        }))),
        ...(panes.panes || []).map((pane, index) => tile({ wide: true, pad: 'lg' }, label(`Pane ${index + 1}`),
          select(pairs.map((pair) => ({ id: pair.symbol, label: pair.pair })), pane.symbol, (symbol) => report(ctx,
            () => openPane({ index, symbol, interval: pane.interval || snapshot.interval, bars }), 'Pane opened').then(async () => {
              panes = await getPanes(); mountPanes(); repaint();
            })),
          select(intervals.map((entry) => ({ id: entry.value, label: entry.label })), pane.interval, (interval) => report(ctx,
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

  async function toggleIndicator(item, hiddenNow) {
    const next = new Set(hiddenIndicators);
    if (hiddenNow) next.add(item.id); else next.delete(item.id);
    hiddenIndicators = next;
    try {
      await hideAttachment(item.id, { symbol: snapshot.symbol, interval: snapshot.interval, hidden: hiddenNow });
      await loadInsights();
    } catch (error) { ctx.toast(error.message, { tone: 'error' }); await loadInsights(); }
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
    });
    const help = hint(conditionHelp(draft.confirmationMode, draft.confirmationConfig));
    const target = input({ value: draft.target, label: 'Target', mono: true, onInput: (value) => { draft.target = value; } });
    const note = input({ label: 'Note', onInput: (value) => { draft.note = value; } });
    const sheet = openSheet({ eyebrow: 'Price alert', title: pair.pair,
      body: el('div', { class: 'b-stack' },
        tile({ wide: true, pad: 'lg' }, label('Target'), target, label('Condition'), condition, help, label('Note'), note),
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

  off = [onDesktopEnter(() => { if (!disposed) loadDesktopContext(); }),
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
      disposed = true;
      historySheet?.exit?.();
      window.clearTimeout(drawingTimer);
      off.forEach((dispose) => dispose());
      paneCharts.forEach((entry) => entry.chart.destroy());
      chart.destroy();
    },
  };
}
