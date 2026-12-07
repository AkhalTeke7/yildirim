import { readPresets, savePreset, removePreset } from '../chart-layout-presets.js';
import { indicatorInputName, indicatorInputHelp } from '../indicator-input-labels.js';
import { t } from '../i18n.js';
/**
 * Markets — live quotes, the shared candle chart and chart appearance.
 *
 * Everything on this page is the phone's own state: the watchlist rows are
 * `TRACKED_PAIRS` with the quotes the TradingView feed holds, the chart is the
 * *shared* chart feed (opening a symbol here moves the phone's chart too), and the
 * skin/candle/hidden/drawing writes go through the same settings store. Updates
 * arrive over the WebSocket; the page never polls.
 */

import { api, query } from '../api.js';
import { openSendToJournal } from './send-to-journal.js';
import {
  SUPPORTED_MINUTES, intervalForMinutes, labelForMinutes, minutesForInterval,
} from '../replay-timeframes.js';
import {
  ALERT_CONDITIONS, applyConditionSelect, buildConfirmationFields,
  conditionHelp, DEFAULT_CONFIRMATION_CONFIG, selectValueForDraft,
} from '../alert-condition.js';
import {
  button, chartBarIcon, chip, clear, el, field, fmt, classicIcon as icon, toolIcon, icon as themedIcon, iconButton as sharedIconButton, modal as classicModal, mono, pill, render, sectionLabel, state, toast as classicToast,
} from '../ui.js';
import { createChart, DRAWING_TOOLS, TOOL_SHORTCUTS, timeAlertLabel } from '../chart.js';
import { createIndicatorListState } from '../indicator-list-state.js';
import { layoutPoint, layoutRect, viewportHeight, viewportWidth } from '../viewport.js';
import { createColorPicker } from '../color-picker.js';
import { openHistoricalBacktest } from './historical-backtest.js';

// These controls belong to the shared chart, even when it is hosted by Bento.
// Other shared UI still follows the document's normal icon style.
const iconButton = (name, options = {}) => sharedIconButton(name, { ...options, iconFactory: chartBarIcon });

const NOTE_POSITION_CHOICES = ['top-left', 'top-center', 'top-right', 'middle-left', 'middle-center', 'middle-right', 'bottom-left', 'bottom-center', 'bottom-right'];
const NOTE_POSITION_LABELS = Object.fromEntries(NOTE_POSITION_CHOICES.map(value => [value, value.split('-').map(part => part.toUpperCase()).join(' ')]));
const TEXT_FONT_CHOICES = ['Vazirmatn', 'Inter', 'JetBrains Mono', 'Serif'];
const TEXT_SIZE_CHOICES = [12, 14, 16, 18, 22, 26, 32];

export default async function marketsView(ctx, container, feature) {
  const { bus } = ctx;
  // The chart controller stays shared; hosts own their dialog/view composition.
  const modal = ctx.chartUi?.modal || classicModal;
  const toast = ctx.chartUi?.toast || classicToast;
  const sendToJournal = ctx.chartUi?.sendToJournal || openSendToJournal;
  const replayDialog = ctx.chartUi?.replay || openHistoricalBacktest;
  const off = [];

  const pairsRoot = el('div');
  const chartRoot = el('div', { class: 'chart' });
  // Split view: pane 0 keeps this chart; extra panes get their own root, canvas
  // and feed on the phone, so nothing about the shared chart has to change.
  const paneGrid = el('div', { class: 'chart-grid', 'data-layout': 'single' }, chartRoot);
  const paneCharts = new Map();
  let hoverSource = null;
  const indicatorList = el('div', { class: 'chart-active-indicators' });
  // Hidden overlays are a per-chart decision, keyed by `symbol|interval`, and the
  // phone stores them. One global set made hiding an overlay on EURUSD also hide
  // it on XAUUSD, and switching tabs brought everything back.
  const hiddenByScope = new Map();
  const scopeKey = (pane, index = 0) => `${index}|${pane?.liveSymbol || pane?.symbol || ''}|${pane?.interval || ''}`;
  const hiddenFor = (pane, index = 0) => hiddenByScope.get(scopeKey(pane, index)) || new Set();
  const setHiddenFor = (pane, id, hidden, index = 0) => {
    const key = scopeKey(pane, index);
    const next = new Set(hiddenByScope.get(key) || []);
    if (hidden) next.add(id); else next.delete(id);
    if (next.size) hiddenByScope.set(key, next); else hiddenByScope.delete(key);
    return next;
  };
  const dashboardInputs = new Map();
  let activeIndicators = [];
  let primaryIndicatorResults = [];
  // Per-pane indicator state so multi-chart panes are fully independent:
  // collapsed/expanded, active lists and dashboard expansions must not leak
  // across panes (the bug was one global boolean + one global active list).
  const activeByPane = new Map(); // index -> attached[]
  const indicatorListOpenByPane = createIndicatorListState(); // index -> persisted boolean
  const expandedByPane = new Map(); // index -> Set<id>
  // The menu itself comes from the phone (GET /api/markets/panes → layouts); this
  // copy is only the fallback until the first payload lands.
  let paneLayouts = [
    { id: 'single', label: 'One chart', count: 1, rows: 1, columns: 1 },
    { id: 'split-v', label: 'Two columns', count: 2, rows: 1, columns: 2 },
    { id: 'split-h', label: 'Two rows', count: 2, rows: 2, columns: 1 },
    { id: 'grid', label: 'Four panes', count: 4, rows: 2, columns: 2 },
    { id: 'six', label: 'Six panes', count: 6, rows: 2, columns: 3 },
    { id: 'nine', label: 'Nine panes', count: 9, rows: 3, columns: 3 },
  ];
  let layoutDropdown = null;
  let paneLayout = { id: 'single', label: 'One chart', count: 1, rows: 1, columns: 1 };
  let focusedPane = 0;
  // A phone build that predates the split view has no panes route. The chart must
  // still load; only the layout button is unavailable.
  let panesSupported = true;
  const chartLegend = el('div', { class: 'chart__legend' });
  const chartCrosshair = el('div', { class: 'chart__crosshair' });
  const chartBusy = el('div', { class: 'chart__busy', style: { display: 'none' } },
    el('div', { class: 'spinner' }), el('span', { text: 'requesting candles' }));
  const indicatorIssueText = el('span');
  const indicatorIssue = el('div', { class: 'chart-indicator-issue', role: 'status', hidden: true }, indicatorIssueText,
    el('button', { type: 'button', class: 'chart-indicator-issue__open', text: 'Indicators', onClick: () => indicatorButton.click() }));
  // One floating menu for whatever was tapped on the plot: a box, a horizontal
  // level or a vertical level. It replaces the old toolbar button that put the
  // chart into a "click a box" mode, so the alert lives where the box is.
  const objectMenu = el('div', {
    class: 'chart-object-menu', role: 'menu', hidden: true, 'aria-label': 'Drawing actions',
  });
  let objectMenuTarget = null;
  let selectedDrawing = null;
  /** The chart (shared or pane) that reported `selectedDrawing`. */
  let selectedDrawingChart = null;
  // The drawing menu acts on the chart that owns the selection. A split pane
  // has a chart of its own: sent to the shared chart, "Delete" or "Unlock
  // position" on a pane's drawing did nothing — or hit another drawing.
  const menuChart = () => selectedDrawingChart || chart;
  const editDrawingNote = () => {
    if (!selectedDrawing) return;
    if (menuChart().editAttachedNote(selectedDrawing.id)) drawingMenu.style.display = 'none';
  };
  // A text note is edited where it sits, in the chart's own editor card — the
  // same one that places a new note — instead of a dialog over the chart. The
  // note may live on the shared chart or on a split pane, so ask whichever
  // chart reported the selection.
  const editDrawingText = () => {
    if (selectedDrawing?.tool !== 'text') return;
    const id = selectedDrawing.id;
    const charts = [selectedDrawingChart, chart, ...[...paneCharts.values()].map(entry => entry.chart)];
    const owner = charts.find(candidate => candidate?.findDrawing?.(id)?.tool === 'text');
    if (!owner) return;
    // The menu steps aside so it does not cover the note being rewritten.
    drawingMenu.style.display = 'none';
    owner.editText(id);
  };
  const editPosition = () => {
    if (!selectedDrawing || !['long', 'short'].includes(selectedDrawing.tool) || selectedDrawing.locked) return;
    const id = selectedDrawing.id;
    let entry = String(selectedDrawing.p1), target = String(selectedDrawing.p2), stop = String(selectedDrawing.stopPrice);
    const error = el('p', { role: 'alert', style: { color: 'var(--red)' } });
    const dialog = modal({ title: 'Position levels', body: el('div', {},
      field({ label: 'Entry price', value: entry, onInput: value => { entry = value; } }),
      field({ label: 'Target price', value: target, onInput: value => { target = value; } }),
      field({ label: 'Stop price', value: stop, onInput: value => { stop = value; } }), error),
      actions: [button('Cancel', { variant: 'quiet', onClick: () => dialog.close() }),
        button('Save levels', { onClick: () => {
          if (selectedDrawing?.id !== id || ![entry, target, stop].every(v => v.trim()) ||
              !menuChart().setSelectedPosition({ entry: Number(entry), target: Number(target), stop: Number(stop) })) {
            error.textContent = 'Enter finite prices with stop and target on the correct sides of entry.'; return;
          }
          dialog.close();
        } })] });
  };
  // Floating menu opened by tapping a placed drawing — the phone's
  // FloatingDrawingToolbar. The list rows are rebuilt on every selection
  // change (the phone rebuilds its card too); the drag handle on the header
  // mirrors the phone's header-drag, rows below stay tappable.
  const drawingMenu = el('div', { class: 'chart-dmenu', style: { display: 'none' }, role: 'menu', 'aria-label': 'Drawing actions' });
  const dmenuHead = el('div', { class: 'chart-dmenu__head', title: 'Drag to move' });
  const dmenuTitle = el('div', { class: 'chart-dmenu__title' });
  const dmenuSubtitle = el('div', { class: 'chart-dmenu__subtitle' });
  const dmenuList = el('div', { class: 'chart-dmenu__list' });
  dmenuHead.append(el('div', { class: 'chart-dmenu__heading' }, dmenuTitle, dmenuSubtitle),
    el('span', { class: 'chart-dmenu__grip', 'aria-hidden': 'true', text: '⠿' }));
  drawingMenu.append(dmenuHead, el('div', { class: 'chart-dmenu__sep' }), dmenuList);
  // The same picker as Appearance, including cancel and theme-specific styling.
  const chartColorPicker = (label, value, onApply) => {
    const picker = createColorPicker({ value, label,
      variant: document.documentElement.dataset.bentoUi === 'bento' ? 'bento' : 'classic', onApply });
    const trigger = picker.trigger;
    Object.defineProperty(trigger, 'value', { get: () => trigger.dataset.value || value,
      set: (next) => { trigger.dataset.value = next; picker.setValue(next); } });
    trigger.value = value;
    return trigger;
  };
  const selectedColor = chartColorPicker('Line color', '#f0b90b', color => menuChart().setSelectedStyle({ color }));
  const selectedFill = chartColorPicker('Fill color', '#f0b90b', fillColor => menuChart().setSelectedStyle({ fillColor }));
  const targetColorProbe = chartColorPicker('Target zone color', '#22a86d', targetColor => menuChart().setSelectedStyle({ targetColor }));
  const stopColorProbe = chartColorPicker('Stop zone color', '#e34f57', stopColor => menuChart().setSelectedStyle({ stopColor }));
  [selectedColor, selectedFill, targetColorProbe, stopColorProbe].forEach(node => { node.hidden = true; node.style.display = 'none'; drawingMenu.append(node); });

  const FILL_TOOLS = new Set(['rect', 'ellipse', 'channel']);
  const SHARED_TOOLS = new Set(['trend', 'h', 'v', 'rect', 'long', 'short']);
  const WIDTH_STEPS = [1, 1.6, 2, 2.4, 3.2, 4, 6];
  const OPACITY_STEPS = [0, 0.1, 0.15, 0.16, 0.3, 0.5, 0.75, 1];
  const CHANNEL_RATIOS = [0.25, 0.5, 1, 1.5];
  const cssColor = (value) => (typeof value === 'string' && /^#[0-9a-f]{6}$/i.test(value) ? value : null);
  const cssColorOrDefault = (value, fallback = '#f0b90b') => cssColor(value) || fallback;
  const fillDefault = (drawing) => (drawing?.tool === 'rect' ? 0.16 : drawing?.tool === 'channel' ? 0.12 : 0);
  const fillOpacityOf = (drawing) => (Number.isFinite(drawing?.fillOpacity) ? drawing.fillOpacity : fillDefault(drawing));
  const dashKey = (dash) => {
    if (dash == null) return 'solid';
    if (Array.isArray(dash)) return Number(dash[0]) >= 4 ? 'dashed' : 'dotted';
    const text = String(dash).toLowerCase();
    return (text === 'dashed' || text === 'dash') ? 'dashed' : (text === 'dotted' || text === 'dot') ? 'dotted' : 'solid';
  };
  const dashLabel = (dash) => ({ solid: 'SOLID', dashed: 'DASH', dotted: 'DOT' }[dashKey(dash)]);
  const dashArg = (key) => (key === 'solid' ? null : key);
  const MID_LINE_ORDER = ['none', 'solid', 'dash', 'dot'];
  const MID_LINE_LABEL = { none: 'OFF', solid: 'SOLID', dash: 'DASH', dot: 'DOT' };
  const midLineKey = (value) => (value === 'solid' || value === 'dash' || value === 'dot' ? value : 'none');
  const precision = () => pairs.find(entry => entry.symbol === snapshot.symbol)?.fixed ?? 5;
  const fmtPrice = (value) => Number(value).toFixed(precision());
  const mixed = (items, pick) => new Set(items.map(pick)).size > 1;

  function titleFor(drawing, selection) {
    return selection.length > 1 ? `${selection.length} SELECTED` : String(drawing?.tool || '').toUpperCase();
  }

  function subtitleFor(drawing, selection) {
    if (selection.length > 1) {
      const values = selection.flatMap(d => [d.p1, d.p2]).filter(Number.isFinite);
      return values.length ? `${fmtPrice(Math.max(...values))} - ${fmtPrice(Math.min(...values))}` : '';
    }
    if (!drawing) return '';
    if (drawing.tool === 'v') {
      return new Date(drawing.t1).toLocaleString('en-GB', { day: '2-digit', month: 'short', year: 'numeric', hour: '2-digit', minute: '2-digit', hour12: false });
    }
    if (drawing.tool === 'h') return fmtPrice(drawing.p1);
    return `${fmtPrice(Math.max(drawing.p1, drawing.p2))} - ${fmtPrice(Math.min(drawing.p1, drawing.p2))}`;
  }

  function dmenuRow({ icon: iconName, dot = null, label, trailing = '', danger = false, disabled = false, onClick, choices = null, selectedChoice = null, onChoose = null }) {
    const row = el('div', { class: `chart-dmenu__row${choices?.length ? ' chart-dmenu__row--wheel' : ''}` });
    const item = el('button', { class: `chart-dmenu__item${danger ? ' chart-dmenu__item--danger' : ''}`, type: 'button', role: 'menuitem',
      'aria-haspopup': choices?.length ? 'menu' : null,
      'aria-expanded': choices?.length ? 'false' : null,
      disabled, title: label,
      onClick: (event) => {
        event.stopPropagation();
        if (disabled) return;
        if (choices?.length && onChoose) {
          const willOpen = !row.classList.contains('open');
          drawingMenu.querySelectorAll('.chart-dmenu__row.open').forEach((other) => {
            if (other === row) return;
            other.classList.remove('open');
            other.querySelector('.chart-dmenu__item')?.setAttribute('aria-expanded', 'false');
          });
          row.classList.toggle('open', willOpen);
          item.setAttribute('aria-expanded', String(willOpen));
        } else onClick?.();
      } });
    if (dot) item.append(el('span', { class: 'chart-dmenu__dot', style: { background: dot } }));
    else item.append(el('span', { class: 'chart-dmenu__icon' }, icon(iconName)));
    item.append(el('span', { class: 'chart-dmenu__label', text: label }));
    if (trailing) item.append(el('span', { class: 'chart-dmenu__trailing', text: trailing }));
    if (choices?.length && onChoose) {
      item.append(el('span', { class: 'chart-dmenu__arrows', 'aria-hidden': 'true' },
        el('span', { text: '⌃' }), el('span', { text: '⌄' })));
      const list = el('div', { class: 'chart-dmenu__choices', role: 'menu' });
      choices.forEach((choice, choiceIndex) => {
        const option = el('button', {
          class: 'chart-dmenu__choice', type: 'button', role: 'menuitemradio',
          style: { '--i': choiceIndex },
          'aria-checked': String(choice.value === selectedChoice),
          'data-selected': String(choice.value === selectedChoice),
          onClick: (event) => {
            event.stopPropagation();
            onChoose(choice.value);
            row.classList.remove('open');
            item.setAttribute('aria-expanded', 'false');
          },
        },
        choice.preview ? el('span', { class: `chart-dmenu__preview chart-dmenu__preview--${choice.preview}` }) : null,
        el('span', { class: 'chart-dmenu__choice-label', text: choice.label }),
        choice.value === selectedChoice ? el('span', { class: 'chart-dmenu__choice-check', text: '✓' }) : null);
        list.append(option);
      });
      row.append(item, list);
    } else row.append(item);
    return row;
  }

  function buildDrawingMenu(drawing, selection) {
    dmenuTitle.textContent = titleFor(drawing, selection);
    dmenuSubtitle.textContent = subtitleFor(drawing, selection);
    const multi = selection.length > 1;
    const single = !multi && drawing;
    const fills = selection.filter(d => FILL_TOOLS.has(d.tool));
    const colorMixed = mixed(selection, d => String(d.color || '').toLowerCase());
    const widthMixed = mixed(selection, d => Number(d.width ?? 1.6));
    const fillMixed = fills.length > 1 && mixed(fills, d => String(d.fillColor || d.color || '').toLowerCase());
    const opacityMixed = fills.length > 1 && mixed(fills, d => fillOpacityOf(d).toFixed(2));
    const widthNow = Number(drawing?.width ?? selection[0]?.width ?? 1.6);
    const opacityNow = fillOpacityOf(fills[fills.length - 1] || drawing);
    const firstDashSource = selection[0];
    const rows = [];
    // One-tap alert, same as the phone: box boundary for rectangles, price level for hlines.
    if (single && drawing.tool === 'rect') {
      rows.push(dmenuRow({ icon: 'alert', label: 'Alert from box',
        onClick: () => reviewBoxAlert({ kind: 'box', source: 'drawing', id: drawing.id,
          top: Math.max(drawing.p1, drawing.p2), bottom: Math.min(drawing.p1, drawing.p2) }, 0) }));
    }
    if (single && drawing.tool === 'h') {
      rows.push(dmenuRow({ icon: 'alert', label: 'New price alert', onClick: () => reviewAlert(drawing.p1, snapshot.symbol) }));
    }
    if (single && drawing.tool === 'v') {
      rows.push(dmenuRow({ icon: 'clock', label: 'New time alert', onClick: () => reviewTimeAlert(drawing.t1) }));
    }
    // Line colour — a filled dot standing in for the phone's tinted circle icon.
    rows.push(dmenuRow({ dot: cssColorOrDefault(drawing?.color || selection[0]?.color), label: drawing?.tool === 'text' ? 'Text color' : colorMixed ? 'Line color (mixed)' : 'Line color', onClick: () => { selectedColor.value = cssColorOrDefault(drawing?.color || selection[0]?.color); selectedColor.click(); } }));
    // Fill colour + opacity, fillable tools only.
    if (fills.length) {
      rows.push(dmenuRow({ dot: cssColorOrDefault(fills[fills.length - 1]?.fillColor || fills[fills.length - 1]?.color), label: fillMixed ? 'Fill color (mixed)' : 'Fill color', onClick: () => { selectedFill.value = cssColorOrDefault(fills[fills.length - 1]?.fillColor || fills[fills.length - 1]?.color); selectedFill.click(); } }));
      rows.push(dmenuRow({ icon: 'droplet', label: 'Fill opacity', trailing: opacityMixed ? 'Mixed' : `${Math.round(opacityNow * 100)}%`,
        choices: OPACITY_STEPS.map(value => ({ value, label: `${Math.round(value * 100)}%` })),
        selectedChoice: opacityNow,
        onChoose: (value) => menuChart().setSelectedStyle({ fillOpacity: value }) }));
    }
    if (drawing?.tool !== 'text') {
      // Explicit vertical pickers make precise stroke selection quick on touch and desktop.
      rows.push(dmenuRow({ icon: 'lineWeight', label: 'Width', trailing: widthMixed ? 'Mixed' : `${widthNow}px`,
        choices: WIDTH_STEPS.map(value => ({ value, label: `${value}px`, preview: 'width' })),
        selectedChoice: widthNow,
        onChoose: (value) => menuChart().setSelectedStyle({ width: value }) }));
      // Freehand and ellipse paths are not suitable for a dash control.
      const supportsDashStyle = selection.some((item) => !['brush', 'ellipse', 'text'].includes(item.tool));
      if (supportsDashStyle) {
        rows.push(dmenuRow({ icon: 'lineStyle', label: 'Line style', trailing: dashLabel(firstDashSource?.dash),
          choices: [
            { value: 'solid', label: 'SOLID', preview: 'solid' },
            { value: 'dashed', label: 'DASH', preview: 'dashed' },
            { value: 'dotted', label: 'DOT', preview: 'dotted' },
          ],
          selectedChoice: dashKey(firstDashSource?.dash),
          onChoose: (value) => menuChart().setSelectedStyle({ dash: dashArg(value) }) }));
      }
    }
    if (single && drawing.tool === 'text') {
      const family = TEXT_FONT_CHOICES.includes(drawing.fontFamily) ? drawing.fontFamily : 'Vazirmatn';
      const size = TEXT_SIZE_CHOICES.includes(Number(drawing.fontSize)) ? Number(drawing.fontSize) : 16;
      const weight = Number(drawing.fontWeight) || 500;
      const italic = drawing.fontStyle === 'italic';
      rows.push(dmenuRow({ icon: 'text', label: 'Font family', trailing: family,
        choices: TEXT_FONT_CHOICES.map(value => ({ value, label: value })), selectedChoice: family,
        onChoose: value => menuChart().setSelectedStyle({ fontFamily: value }) }));
      rows.push(dmenuRow({ icon: 'lineWeight', label: 'Font size', trailing: `${size}px`,
        choices: TEXT_SIZE_CHOICES.map(value => ({ value, label: `${value}px` })), selectedChoice: size,
        onChoose: value => menuChart().setSelectedStyle({ fontSize: value }) }));
      rows.push(dmenuRow({ icon: 'lineStyle', label: 'Font style', trailing: italic ? (weight >= 600 ? 'BOLD ITALIC' : 'ITALIC') : (weight >= 600 ? 'BOLD' : 'REGULAR'),
        choices: [
          { value: 'regular', label: 'REGULAR' }, { value: 'bold', label: 'BOLD' },
          { value: 'italic', label: 'ITALIC' }, { value: 'bold-italic', label: 'BOLD ITALIC' },
        ],
        selectedChoice: italic ? (weight >= 600 ? 'bold-italic' : 'italic') : (weight >= 600 ? 'bold' : 'regular'),
        onChoose: value => menuChart().setSelectedStyle({ fontWeight: value.includes('bold') ? 700 : 500, fontStyle: value.includes('italic') ? 'italic' : 'normal' }) }));
    }
    // Equilibrium line through the box — tap cycles OFF → SOLID → DASH → DOT.
    if (single && drawing.tool === 'rect') {
      const midNow = midLineKey(drawing?.midLine);
      rows.push(dmenuRow({ icon: 'lineStyle', label: 'Mid line', trailing: MID_LINE_LABEL[midNow],
        choices: MID_LINE_ORDER.map(value => ({
          value,
          label: MID_LINE_LABEL[value],
          preview: value === 'none' ? null : value === 'dash' ? 'dashed' : value === 'dot' ? 'dotted' : 'solid',
        })),
        selectedChoice: midNow,
        onChoose: (value) => menuChart().setSelectedStyle({ midLine: value === 'none' ? null : value }) }));
    }
    // Channel width — ratio of the channel span, like the phone.
    if (selection.some(d => d.tool === 'channel')) {
      const channel = selection.find(d => d.tool === 'channel');
      const span = Math.abs((channel?.p2 ?? 0) - (channel?.p1 ?? 0)) || Math.abs(channel?.p1 ?? 1) * 0.002 || 1;
      const ratio = Number.isFinite(channel?.channelWidth) ? channel.channelWidth / span : null;
      rows.push(dmenuRow({ icon: 'channelWidth', label: 'Channel width', trailing: ratio == null ? 'CH 50%' : `CH ${Math.round(ratio * 100)}%`,
        choices: CHANNEL_RATIOS.map(value => ({ value, label: `CH ${Math.round(value * 100)}%` })),
        selectedChoice: ratio == null ? 0.5 : CHANNEL_RATIOS.reduce((nearest, value) => Math.abs(value - ratio) < Math.abs(nearest - ratio) ? value : nearest, CHANNEL_RATIOS[0]),
        onChoose: (value) => menuChart().setSelectedStyle({ channelWidth: Math.min(400, Math.max(4, Math.round(span * value))) }) }));
    }
    // Target / stop zone colors — single long/short only, like the phone toolbar.
    if (single && ['long', 'short'].includes(drawing.tool)) {
      rows.push(dmenuRow({ dot: cssColorOrDefault(drawing?.targetColor, '#22a86d'), label: 'Target color',
        onClick: () => { targetColorProbe.value = cssColorOrDefault(drawing?.targetColor, '#22a86d'); targetColorProbe.click(); } }));
      rows.push(dmenuRow({ dot: cssColorOrDefault(drawing?.stopColor, '#e34f57'), label: 'Stop color',
        onClick: () => { stopColorProbe.value = cssColorOrDefault(drawing?.stopColor, '#e34f57'); stopColorProbe.click(); } }));
    }
    // Edit position levels — single long/short, unlocked only.
    if (single && ['long', 'short'].includes(drawing.tool) && !drawing.locked) {
      rows.push(dmenuRow({ icon: 'sliders', label: 'Edit position levels', onClick: editPosition }));
    }
    // Attached labels can be positioned around lines/boxes; free text has its
    // own editor and is movable as a separate chart drawing.
    if (single && drawing.tool === 'text') {
      rows.push(dmenuRow({ icon: 'text', label: 'Edit text', onClick: editDrawingText }));
    } else if (single && ['trend', 'ray', 'line', 'h', 'v', 'rect', 'ellipse', 'channel'].includes(drawing.tool)) {
      rows.push(dmenuRow({ icon: 'text', label: 'Edit note', onClick: editDrawingNote }));
      const notePosition = NOTE_POSITION_CHOICES.includes(drawing.notePosition) ? drawing.notePosition : 'top-left';
      rows.push(dmenuRow({ icon: 'text', label: 'Text position', trailing: NOTE_POSITION_LABELS[notePosition],
        choices: NOTE_POSITION_CHOICES.map(value => ({ value, label: NOTE_POSITION_LABELS[value] })),
        selectedChoice: notePosition,
        onChoose: value => menuChart().setSelectedStyle({ notePosition: value }) }));
    }
    // Duplicate.
    rows.push(dmenuRow({ icon: 'copy', label: multi ? 'Duplicate all' : 'Duplicate',
      onClick: () => { if (!menuChart().duplicateSelected()) toast('The phone supports up to 400 shared drawings per instrument.', { tone: 'error' }); } }));
    // Ungroup — only when something in the selection is grouped.
    if (selection.some(d => d.groupId)) rows.push(dmenuRow({ icon: 'ungroup', label: 'Ungroup', onClick: () => menuChart().ungroupSelected() }));
    // Group — multi only, and only when every selected drawing lives in the same storage bucket.
    if (multi) {
      const buckets = new Set(selection.map(d => (SHARED_TOOLS.has(d.tool) ? 'shared' : 'local')));
      if (buckets.size <= 1) {
        rows.push(dmenuRow({ icon: 'group', label: 'Group',
          onClick: () => { if (!menuChart().groupSelected()) toast('Group shared tools together, or browser-only tools together.', { tone: 'error' }); } }));
      } else {
        rows.push(el('div', { class: 'chart-dmenu__hint', text: 'Group works on shared or local tools separately.' }));
      }
    }
    // A locked drawing looks like any other on the canvas, so the menu says why
    // it will not move and why Delete is greyed out.
    if (selection.some(d => d.locked)) {
      rows.push(el('div', { class: 'chart-dmenu__hint chart-dmenu__hint--locked', role: 'note',
        text: single ? 'Locked. Unlock to move or delete.' : 'Includes a locked drawing. Select it on its own to unlock it.' }));
    }
    // Lock — single selection only, like the phone.
    if (single) {
      rows.push(dmenuRow({ icon: drawing.locked ? 'unlock' : 'lock', label: drawing.locked ? 'Unlock position' : 'Lock position', onClick: () => menuChart().toggleSelectedLock() }));
    }
    // Delete — disabled while any locked drawing is selected (existing behaviour).
    rows.push(dmenuRow({ icon: 'trash', label: 'Delete', danger: true, disabled: selection.some(d => d.locked), onClick: () => menuChart().deleteSelected() }));
    dmenuList.replaceChildren(...rows);
  }

  let dmenuDrag = null;
  let dmenuRoot = chartRoot;
  let objectMenuRoot = chartRoot;
  let objectMenuAnchor = null;
  function paneMenuArea(root) {
    const grid = layoutRect(paneGrid), bounds = layoutRect(root);
    return {
      left: bounds.left - grid.left - paneGrid.clientLeft + root.clientLeft,
      top: bounds.top - grid.top - paneGrid.clientTop + root.clientTop,
      width: root.clientWidth,
      height: root.clientHeight,
    };
  }
  function placeMenuInPane(menu, root, point) {
    const area = paneMenuArea(root);
    const availableWidth = Math.max(0, area.width - 12);
    const availableHeight = Math.max(0, area.height - 12);
    if (menu === objectMenu) menu.style.minWidth = `${Math.min(214, availableWidth)}px`;
    menu.style.maxWidth = `${availableWidth}px`;
    menu.style.maxHeight = `${availableHeight}px`;
    const width = Math.min(menu.offsetWidth || 232, availableWidth);
    const height = Math.min(menu.offsetHeight || 160, availableHeight);
    const gap = 10;
    const x = Number.isFinite(point?.x) ? point.x : area.width / 2;
    const y = Number.isFinite(point?.y) ? point.y : area.height / 2;
    let left = x < area.width / 2 ? x + gap : x - width - gap;
    let top = y < area.height / 2 ? y + gap : y - height - gap;
    left = Math.max(6, Math.min(Math.max(6, area.width - width - 6), left));
    top = Math.max(6, Math.min(Math.max(6, area.height - height - 6), top));
    menu.style.left = `${Math.round(area.left + left)}px`;
    menu.style.top = `${Math.round(area.top + top)}px`;
    menu.style.right = 'auto';
    return area;
  }
  function positionDrawingMenu(drawing, root, anchor) {
    dmenuRoot = root || chartRoot;
    const target = anchor || selectedDrawingChart?.drawingPoint?.(drawing?.id) || null;
    placeMenuInPane(drawingMenu, dmenuRoot, target);
    dmenuObserver?.observe(dmenuRoot);
  }
  dmenuHead.addEventListener('pointerdown', event => {
    if (event.button !== 0) return;
    const menu = layoutRect(drawingMenu), grid = layoutRect(paneGrid);
    const point = layoutPoint(event, paneGrid);
    dmenuDrag = {
      id: event.pointerId,
      x: point.x - paneGrid.clientLeft,
      y: point.y - paneGrid.clientTop,
      left: menu.left - grid.left - paneGrid.clientLeft,
      top: menu.top - grid.top - paneGrid.clientTop,
    };
    dmenuHead.setPointerCapture?.(event.pointerId);
    event.preventDefault();
  });
  dmenuHead.addEventListener('pointermove', event => {
    if (!dmenuDrag || dmenuDrag.id !== event.pointerId) return;
    const area = paneMenuArea(dmenuRoot);
    const point = layoutPoint(event, paneGrid);
    const maxX = Math.max(area.left + 6, area.left + area.width - drawingMenu.offsetWidth - 6);
    const maxY = Math.max(area.top + 6, area.top + area.height - drawingMenu.offsetHeight - 6);
    drawingMenu.style.left = `${Math.max(area.left + 6, Math.min(maxX, dmenuDrag.left + point.x - paneGrid.clientLeft - dmenuDrag.x))}px`;
    drawingMenu.style.top = `${Math.max(area.top + 6, Math.min(maxY, dmenuDrag.top + point.y - paneGrid.clientTop - dmenuDrag.y))}px`;
    drawingMenu.style.right = 'auto';
    event.preventDefault();
  });
  const endDmenuDrag = event => { if (dmenuDrag?.id === event.pointerId) dmenuDrag = null; };
  dmenuHead.addEventListener('pointerup', endDmenuDrag);
  dmenuHead.addEventListener('pointercancel', endDmenuDrag);
  const clampDmenu = () => {
    if (!drawingMenu.style.left || drawingMenu.style.display === 'none') return;
    const area = paneMenuArea(dmenuRoot);
    const x = parseFloat(drawingMenu.style.left), y = parseFloat(drawingMenu.style.top);
    const maxX = Math.max(area.left + 6, area.left + area.width - drawingMenu.offsetWidth - 6);
    const maxY = Math.max(area.top + 6, area.top + area.height - drawingMenu.offsetHeight - 6);
    drawingMenu.style.left = `${Math.max(area.left + 6, Math.min(maxX, x))}px`;
    drawingMenu.style.top = `${Math.max(area.top + 6, Math.min(maxY, y))}px`;
  };
  const dmenuObserver = typeof ResizeObserver === 'undefined' ? null : new ResizeObserver(() => {
    clampDmenu();
    if (!objectMenu.hidden) placeMenuInPane(objectMenu, objectMenuRoot, objectMenuAnchor);
  });
  dmenuObserver?.observe(paneGrid);
  off.push(() => dmenuObserver?.disconnect());
  chartRoot.append(chartLegend, chartCrosshair, chartBusy, indicatorIssue, indicatorList);
  paneGrid.append(drawingMenu);

  const STARRED_INTERVALS_KEY = 'yildirim.chart.starredIntervals';
  let starredIntervals = new Set();
  try {
    const stored = JSON.parse(localStorage.getItem(STARRED_INTERVALS_KEY) || '[]');
    if (Array.isArray(stored)) starredIntervals = new Set(stored);
  } catch { /* private mode */ }
  let intervalDropdown = null;

  const PINNED_TOOLS_KEY = 'yildirim.chart.pinnedTools';
  let pinnedTools = new Set();
  try {
    const stored = JSON.parse(localStorage.getItem(PINNED_TOOLS_KEY) || '[]');
    if (Array.isArray(stored)) pinnedTools = new Set(stored);
  } catch { /* private mode */ }

  const quickIntervals = el('div', { class: 'chart-interval-quick', role: 'group', 'aria-label': 'Quick candle intervals' });
  const intervalButton = el('button', {
    class: 'chart-interval-select',
    type: 'button',
    'aria-label': 'Select candle interval',
    onClick: () => openIntervalList(),
  });
  const intervalRow = el('div', { class: 'chart-intervals', role: 'group', 'aria-label': 'Candle interval' }, quickIntervals, intervalButton);
  const chartActions = el('div', { class: 'row row--wrap' });
  const appearanceRoot = el('div', { class: 'stack chart-settings' });
  let appearanceDialog = null;
  const openAppearance = () => {
    if (ctx.chartUi?.appearance) { appearanceDialog = ctx.chartUi.appearance({ target: { ...focusedSnapshot(), paneIndex: focusedPane }, onChange: () => Promise.all([refreshStyle(), refreshCandles()]) }); return; }
    if (appearanceDialog?.node?.isConnected) return;
    appearanceDialog = modal({ title: 'Chart settings', body: appearanceRoot, onClose: () => { appearanceDialog = null; } });
  };
  const indicatorRoot = el('div');
  let indicatorDispose = null;
  let indicatorDialog = null;
  const instrumentSelect = el('select', { 'aria-label': 'Chart instrument', hidden: true, tabindex: '-1',
    onChange: (e) => { clearInstrumentQuery(); openChart({ symbol: e.target.value }); } });
  // ~100 markets grouped by family is navigable but still long, so the control
  // carries its own search: the name, the symbol and the family are one haystack
  // (`sek` finds every SEK cross, `xauusd` finds `OANDA:XAUUSD` without its
  // prefix), exactly the rule the replay picker's search already uses.
  let instrumentQuery = '';
  const instrumentSearchInput = el('input', { type: 'search', class: 'chart-instrument__search',
    placeholder: 'Search…', 'aria-label': 'Search instruments',
    onInput: (event) => { instrumentQuery = event.target.value || ''; renderPairs(); } });
  // Picking a market ends the search: leaving the filter on would hand the
  // trader a control that still shows one row of a hundred.
  const clearInstrumentQuery = () => { instrumentQuery = ''; instrumentSearchInput.value = ''; };
  const instrumentOptions = el('div', { class: 'chart-instrument__options', role: 'listbox', 'aria-label': 'Instruments' });
  const instrumentTrigger = el('summary', { class: 'chart-instrument__trigger', 'aria-label': 'Choose chart instrument' }, 'Select instrument');
  const instrumentPicker = el('details', { class: 'chart-instrument__picker',
    onToggle: () => { if (instrumentPicker.open) instrumentSearchInput.focus(); },
    onKeydown: (event) => {
      if (event.key === 'Escape') { event.preventDefault(); instrumentPicker.open = false; instrumentTrigger.focus(); }
      if (event.key === 'ArrowDown' || event.key === 'ArrowUp') {
        const options = [...instrumentOptions.querySelectorAll('[role="option"]')];
        if (!options.length) return;
        event.preventDefault();
        const index = options.indexOf(document.activeElement);
        options[(index + (event.key === 'ArrowDown' ? 1 : -1) + options.length) % options.length].focus();
      }
    },
  }, instrumentTrigger, el('div', { class: 'chart-instrument__menu' }, instrumentSearchInput, instrumentOptions), instrumentSelect);
  const dismissInstrumentPicker = (event) => { if (!instrumentPicker.contains(event.target)) instrumentPicker.open = false; };
  document.addEventListener('pointerdown', dismissInstrumentPicker, true);
  off.push(() => document.removeEventListener('pointerdown', dismissInstrumentPicker, true));
  const instrumentControl = ctx.chartUi?.instrument?.({ onSelect: (symbol) => openChart({ symbol }) });
  off.push(() => instrumentControl?.dispose());
  const classicInstrumentHolder = el('div', { class: 'chart-instrument__control' }, instrumentPicker);
  const classicInstrumentControl = el('div', { class: 'chart-instrument' },
    el('span', { class: 'chart-instrument__label', text: 'Instrument' }), classicInstrumentHolder);
  const fullSymbolName = el('span', { class: 'chart-full-symbol-button__name', text: 'Select symbol' });
  const fullSymbolButton = el('button', {
    class: 'chart-full-symbol-button', type: 'button', title: 'Choose chart symbol',
    'aria-label': 'Choose chart symbol', onClick: () => instrumentControl?.node?.click(),
  }, fullSymbolName, el('span', { class: 'chart-full-symbol-button__arrow', 'aria-hidden': 'true', text: '▾' }));
  const fullSymbolSlot = el('div', { class: 'chart-full-symbol-slot' });
  if (instrumentControl) fullSymbolSlot.append(fullSymbolButton);
  /**
   * One indicator dialog, opened *for a pane*.
   *
   * Indicators used to hang off the head button alone, which always targeted
   * whichever pane happened to hold the focus — a split pane had no way to open
   * its own list. Every pane now carries its own button, and the dialog is
   * built with that pane's symbol, interval and index, so attaching, hiding and
   * editing stay per-pane.
   */
  async function openIndicatorDialog(paneIndex = focusedPane) {
    if (indicatorDialog) return;
    if (paneIndex > 0 && focusedPane !== paneIndex) focusPane(paneIndex);
    const target = { ...(paneIndex > 0 ? (paneCharts.get(paneIndex)?.snapshot || {}) : snapshot), paneIndex };
    target.symbol = target.liveSymbol || target.symbol;
    if (ctx.chartUi?.indicators) { indicatorDialog = ctx.chartUi.indicators({ target, onClose: () => { indicatorDialog = null; scheduleInsights(0); } }); return; }
    let closed = false;
    indicatorDialog = modal({ title: 'Indicators', body: indicatorRoot, onClose: () => { closed = true; indicatorDispose?.(); indicatorDispose = null; indicatorDialog = null; scheduleInsights(0); } });
    try {
      const module = await import('./indicators.js');
      const dispose = await module.default({ ...ctx, chartTarget: target }, indicatorRoot, ctx.features.find((f) => f.id === 'indicators') || {});
      if (closed) dispose?.(); else indicatorDispose = dispose;
    } catch (error) { if (!closed) render(indicatorRoot, state({ title: 'Could not load indicators', text: error.message, tone: 'error' })); }
  }
  const indicatorButton = iconButton('function', { title: 'Indicators', onClick: () => openIndicatorDialog(focusedPane) });
  const chartCard = el('section', { class: 'card chart-card' });
  const chartTicker = el('span', { class: 'chart-head__ticker' });
  const chartFeedDot = el('span', { class: 'chart-head__dot', 'aria-hidden': 'true' });
  const chartFeedLabel = el('span', { text: 'Waiting' });
  const chartFeedStatus = el('span', { class: 'chart-head__feed', role: 'status' }, chartFeedDot, chartFeedLabel);
  const settingsButton = iconButton('sliders', { title: 'Chart settings', onClick: openAppearance });
  // The title is the one `toggleFullChart` restores when the window comes back, so
  // the control says the same thing before and after a round trip.
  const expandButton = iconButton('expand', { title: 'Full screen chart', onClick: () => toggleFullChart() });
  expandButton.classList.add('chart-expand-button');
  const layoutButton = iconButton('columns', { title: 'Chart layout · One chart', onClick: () => openLayoutMenu() });
  layoutButton.setAttribute('aria-label', 'Chart layout · One chart');
  layoutButton.setAttribute('aria-haspopup', 'menu');
  const saveLayoutButton = iconButton('save', { title: 'Save layout', onClick: () => saveCurrentLayout() });
  saveLayoutButton.classList.add('chart-layout-save');
  let restoringLayout = false;
  let historyDialog = null;
  let chart = null;
  // A replay borrows this chart instead of opening a second one. The overlay is
  // the floating control strip drawn over the candles; the module fills it.
  const replayOverlay = el('div', { class: 'chart-replay-host' });
  let replaying = false;
  /**
   * The provider code the running replay reveals (`XAUUSD`), and a stamp that
   * makes the newest pane repaint win — `candlesAt` is async, so two ticks can
   * have a request in flight at once and the older answer must not land last.
   */
  let replayCode = '';
  let replayPanePaint = 0;
  function snapshotForJournal(source) {
    const rawSymbol = source.liveSymbol || source.symbol || '';
    const bare = String(rawSymbol).split(':').pop().toUpperCase();
    const matched = pairs.find((entry) =>
      entry.symbol === source.symbol ||
      entry.symbol === rawSymbol ||
      String(entry.symbol || '').split(':').pop().toUpperCase() === bare
    );
    return {
      ...source,
      pair: matched?.pair || source.pair || rawSymbol || source.symbol,
      precision: Number.isInteger(matched?.fixed) ? matched.fixed : source.precision,
      intervalLabel: source.replay
        ? (source.timeframeLabel || `${intervals.find((entry) => entry.value === source.interval)?.label || source.interval} REPLAY`)
        : (intervals.find((entry) => entry.value === source.interval)?.label || source.interval),
      replay: source.replay === true,
    };
  }
  // The automatic "also capture" timeframes for Send to journal: everything the
  // rail offers except the one on screen (a replay only what its M1 tape can
  // honestly aggregate). The candles come from the phone — the live one-shot
  // feed, or the replay's own revealed bars via the host it fills in.
  let activeReplayHost = null;
  function journalTimeframeOptions(source) {
    if (source.replay) {
      return SUPPORTED_MINUTES
        .map((minutes) => ({ interval: intervalForMinutes(minutes), label: labelForMinutes(minutes) }))
        .filter((option) => option.interval !== source.interval);
    }
    return (Array.isArray(intervals) ? intervals : [])
      .map((entry) => ({ interval: entry.value, label: entry.label }))
      .filter((option) => option.interval !== source.interval);
  }
  function journalCandleSource(source) {
    // Bind the source when the draft opens, not when its timeframe selector is used.
    if (source.replay) {
      const host = activeReplayHost;
      return interval => host?.candlesAt?.(minutesForInterval(interval)) || [];
    }
    const symbol = source.liveSymbol || String(source.symbol || '').replace(/^(?:HISTDATA|DUKASCOPY):/i, '');
    return async interval => {
      const payload = await api.get(`/api/markets/candles?symbol=${encodeURIComponent(symbol)}&interval=${encodeURIComponent(interval)}`);
      return payload?.candles || [];
    };
  }
  const historyButton = button('Replay', { variant: 'ghost', icon: 'rewind', iconFactory: chartBarIcon, title: 'Replay', onClick: () => {
    if (!snapshot.symbol) { toast('Choose an instrument first'); return; }
    const liveSymbol = snapshot.liveSymbol || String(snapshot.symbol).replace(/^(?:HISTDATA|DUKASCOPY):/i, '');
    snapshot = { ...snapshot, symbol: liveSymbol, liveSymbol };
    historyDialog?.close();
    /** The host the replay fills in (candlesAt for other-timeframe captures). */
    const replayHost = {
      overlay: replayOverlay,
      /** The same send-to-journal the top rail offers — reachable from the replay. */
      onSendToJournal: (simulation) => requestJournal(simulation),
      /** Draw revealed history where the live feed normally goes. */
      paint: (payload) => {
        if (!snapshot.replay || (payload.candles?.[payload.candles.length - 1]?.t || 0) < (snapshot.candles?.[snapshot.candles.length - 1]?.t || 0)) {
          insightGeneration += 1;
          primaryIndicatorResults = [];
          chart.setInsights(null);
          for (const entry of paneCharts.values()) { entry.indicatorResults = []; entry.chart.setInsights(null); }
        }
        replaying = true;
        replayCode = bareCode(payload?.symbol) || replayCode;
        snapshot = { ...snapshot, ...payload, liveSymbol };
        chart.update(chartSnapshotForPane(snapshot));
        scheduleInsights(100);
        // Every other cell follows the same moment, at its own timeframe.
        paintReplayPanes();
        renderIntervals();
        renderHead();
      },
      /** The start prompt handed the chart over; keep the top rail in sync. */
      enter: () => { replaying = true; renderIntervals(); },
      /** Hand the chart back to the live feed when the replay closes. */
      exit: () => {
        replaying = false;
        snapshot = { ...snapshot, replay: false };
        insightGeneration += 1;
        primaryIndicatorResults = [];
        chart.setInsights(null);
        replayCode = '';
        replayPanePaint += 1;
        historyDialog = null;
        replayOverlay.replaceChildren();
        chart.update(chartSnapshotForPane(snapshot));
        // A pane that was showing revealed history still holds those candles;
        // drop them so the next live update repaints from the feed it belongs to.
        for (const [index, entry] of paneCharts.entries()) {
          delete entry.replaySnapshot;
          delete entry.replayIntervalOverride;
          delete entry.root.dataset.replay;
          entry.root.dataset.source = entry.snapshot.symbol;
          entry.indicatorResults = [];
          entry.chart.setInsights(null);
          entry.label.textContent = paneLabelText(entry.snapshot, index);
        }
        // Ask the phone for the live chart again: applyChart resets the symbol,
        // interval, candles and drawings to what the feed actually holds.
        api.get('/api/markets/chart').then((fresh) => applyChart(fresh)).catch(() => {});
        api.get('/api/markets/panes').then((fresh) => applyPanes(fresh)).catch(() => {});
      },
    };
    activeReplayHost = replayHost;
    historyDialog = replayDialog(snapshot.symbol, replayHost);
  } });
  historyButton.classList.add('history-open');
  historyButton.setAttribute('aria-label', 'Replay backtest');
  // Send to journal: the same action the phone puts on the chart rail. The chart
  // argument is resolved lazily because the canvas is created further down.
  let panePicker = null;
  function journalPane(index) {
    if (index === 0) return { chart, source: snapshot };
    const entry = paneCharts.get(index);
    if (!entry) return null;
    return { chart: entry.chart, source: paneFollowsReplay(entry.snapshot) ? entry.replaySnapshot : entry.snapshot };
  }
  function requestJournal(simulation = null) {
    function open(index) {
      const pane = journalPane(index);
      if (!pane?.source?.symbol || (paneLayout.count > 1 && !pane.source.candles?.length)) {
        toast('Wait for this chart to load.'); return;
      }
      panePicker?.close();
      const source = pane.source;
      sendToJournal({ chart: pane.chart, snapshot: snapshotForJournal(source),
        simulation: index === 0 ? simulation : null,
        timeframeOptions: journalTimeframeOptions(source), fetchTimeframeCandles: journalCandleSource(source) });
    }
    if (paneLayout.count === 1) { open(0); return; }
    if (panePicker) return;
    const choices = Array.from({ length: paneLayout.count }, (_, i) => {
      const source = journalPane(i)?.source;
      const label = source && snapshotForJournal(source);
      return button(`Chart ${i + 1} · ${label?.symbol || 'Loading'} · ${label?.intervalLabel || '—'}`, {
        variant: 'quiet', onClick: () => {
          const current = journalPane(i)?.source;
          if (source?.symbol !== current?.symbol || source?.interval !== current?.interval || source?.replay !== current?.replay) {
            panePicker?.close(); requestJournal(simulation); return;
          }
          open(i);
        },
      });
    });
    panePicker = modal({ title: 'Choose a chart to send to journal', body: el('div', { class: 'stack journal-pane-picker' }, ...choices),
      actions: [button('Cancel', { variant: 'quiet', onClick: () => panePicker?.close() })], onClose: () => { panePicker = null; } });
  }
  const journalButton = button('Journal', { variant: 'ghost', icon: 'image', iconFactory: chartBarIcon, title: 'Send to journal', onClick: () => requestJournal() });
  journalButton.classList.add('chart-journal-button');
  journalButton.setAttribute('aria-label', 'Send to journal');

  let pairs = [];
  let quotes = new Map();
  let snapshot = { symbol: '', interval: '', candles: [], status: 'Idle', loading: false };
  let intervals = [];
  let renderedIntervalKey = null;
  let skins = [];
  let themes = [];
  let activeSkin = '';
  let backgrounds = [];
  let activeBackground = 'default';
  let customBackground = '#101010';
  let activeStyle = null;
  let candleColors = { bull: '', bear: '' };
  let candleAppearance = {};
  let candleWrite = Promise.resolve();
  let hidden = [];
  let alertDialog = null;
  let alertPicking = false;
  let alertLevels = [];
  let alertChannels = ['Phone'];
  let insightTimer = 0;
  let insightGeneration = 0;
  let insightLoading = false;
  let insightPending = false;
  let disposed = false;
  const historySelect = el('select', { 'aria-label': 'Requested candle history', onChange: () => openChart() },
    [300, 1000, 2000, 5000].map((count) => el('option', { value: String(count), text: `${count} bars` })));
  const historyWrap = el('span', { class: 'chart-select' }, historySelect);
  const alertButton = button('Alert', { variant: 'ghost', icon: 'alert', iconFactory: chartBarIcon, onClick: () => {
    closeObjectMenu();
    alertPicking = !alertPicking;
    chart.setAlertMode(alertPicking);
    alertButton.setAttribute('aria-pressed', String(alertPicking));
    toast(alertPicking ? 'Drag a horizontal level on the chart, then release to review the alert.' : 'Alert drawing cancelled');
  } });
  // The armed-alert count belongs on the alert control itself: it used to ride
  // on the chart-settings icon, so the bell never said how many alerts watch
  // this instrument while an unrelated button carried the number.
  const alertBadge = el('span', { class: 'button__badge', hidden: true });
  alertButton.appendChild(alertBadge);


  // A dedicated rail keeps drawing tools close to the chart in normal and fullscreen views.
  const drawingButtons = new Map();
  const drawingRail = el('div', { class: 'chart-drawing-rail', role: 'toolbar', 'aria-label': 'Drawing tools', 'aria-orientation': 'vertical' });
  // Group the existing working tools; no placeholder controls for later phases.
  // A group is one icon that opens the family it belongs to (the phone's own
  // drawing rail behaves the same way), so the rail stays four rows tall instead
  // of one row per tool, and every tool in the family carries a star that pins
  // it to the floating palette over the chart.
  const drawingGroups = [
    ['Pointer', ['none', 'erase']],
    ['Lines', ['trend', 'ray', 'line', 'h', 'v']],
    ['Shapes', ['rect', 'ellipse', 'fib', 'channel']],
    ['Positions', ['long', 'short']],
    ['Annotate', ['brush', 'text', 'measure']],
  ];
  const pinnedToolsContainer = el('div', {
    class: 'chart-pinned-tools', role: 'toolbar', 'aria-label': 'Starred drawing tools',
    'aria-orientation': 'horizontal', style: { display: 'none' },
  });
  // Starred tools float over the chart; the grip drags the palette on BOTH axes.
  // The position is remembered across reloads in localStorage. The palette is
  // clamped to the chart on every rebuild, on resize, and when fullscreen
  // toggles (chartRoot's own ResizeObserver), so it can never get stuck
  // off-screen or behind an edge. Repositioning is not re-read from storage
  // mid-session — that used to snap the palette back while the user was
  // dragging it ("it feels locked").
  const PINNED_POS_KEY = 'yildirim.chart.pinnedToolsPosition';
  const PINNED_EDGE = 10;
  const pinnedGrip = el('div', { class: 'chart-pinned-tools__grip', title: 'Drag to move', 'aria-label': 'Drag the starred tools' }, '\u2807');
  pinnedToolsContainer.append(pinnedGrip);
  let pinnedDrag = null;
  let pinnedRestored = false;
  const parsePx = (value) => {
    const parsed = typeof value === 'string' ? parseFloat(value) : NaN;
    return Number.isFinite(parsed) ? parsed : null;
  };
  /**
   * Has the plot been laid out yet?
   *
   * `updatePinnedTools` runs while the view is still being assembled, and the
   * card may even be inside a `display: none` pane. `clientWidth`/`clientHeight`
   * are 0 until the first layout pass, and clamping against 0 is what snapped a
   * saved position back to the corner. A saved position is only meaningful once
   * there is a box to fit it in.
   */
  const hasLayout = () => chartRoot.clientWidth > 0 && chartRoot.clientHeight > 0;
  const clampPinned = () => {
    if (paneLayout.count > 1 || pinnedToolsContainer.style.display === 'none') return;
    // No layout yet: leave the stored pixels alone. The ResizeObserver below
    // re-runs this the moment the plot gets a real size.
    if (!hasLayout()) return;
    const maxX = Math.max(0, chartRoot.clientWidth - pinnedToolsContainer.offsetWidth);
    const maxY = Math.max(0, chartRoot.clientHeight - pinnedToolsContainer.offsetHeight);
    const x = parsePx(pinnedToolsContainer.style.left) ?? PINNED_EDGE;
    const y = parsePx(pinnedToolsContainer.style.top) ?? PINNED_EDGE;
    pinnedToolsContainer.style.left = `${Math.round(Math.max(0, Math.min(maxX, x)))}px`;
    pinnedToolsContainer.style.top = `${Math.round(Math.max(0, Math.min(maxY, y)))}px`;
  };
  const savePinnedPosition = () => {
    try {
      localStorage.setItem(PINNED_POS_KEY, JSON.stringify({ left: pinnedToolsContainer.style.left, top: pinnedToolsContainer.style.top }));
    } catch { /* private mode */ }
  };
  /**
   * Put the palette back where the trader left it.
   *
   * The saved pixels are applied on the first call regardless of layout — that
   * costs nothing and needs no measurement. What must wait for layout is the
   * *clamp*, because it divides by the chart's size: clamping against
   * `clientWidth === 0` forced every saved position to the corner, and because
   * the old code latched on that first call the position was lost for the whole
   * session no matter how many times the view re-measured. The latch now waits
   * for real dimensions, so a later call finishes the job.
   */
  const restorePinnedPosition = () => {
    // A drag in progress outranks storage: never yank the bar out from under the
    // finger just because a resize landed mid-gesture.
    if (paneLayout.count > 1 || pinnedDrag) return;
    if (!pinnedRestored) {
      let saved = null;
      try { saved = JSON.parse(localStorage.getItem(PINNED_POS_KEY) || 'null'); } catch { saved = null; }
      // Accepts {left, top} from this build and the legacy {top}-only shape;
      // tolerant of fractional pixels either way.
      const top = parsePx(saved?.top);
      const left = parsePx(saved?.left);
      pinnedToolsContainer.style.top = top != null ? `${top}px` : `${PINNED_EDGE}px`;
      pinnedToolsContainer.style.left = left != null ? `${left}px` : `${PINNED_EDGE}px`;
      // Only consider the restore settled once it can actually be validated
      // against the plot; until then every call re-applies and re-clamps.
      if (hasLayout()) pinnedRestored = true;
    }
    clampPinned();
  };
  // Every drag target of the palette listens on the container itself and the
  // pointer is captured by it. Listening for the move on the grip alone meant a
  // drag only tracked while the finger stayed inside the 14px grip — and because
  // the palette is a child of the plot, it read as "it only slides along the
  // axis" rather than floating over the chart.
  const startPinnedDrag = (event) => {
    if (paneLayout.count > 1) return;
    if (event.button !== 0 && event.pointerType === 'mouse') return;
    // The whole bar drags — grip and dead space both. Only the buttons (chips,
    // unpin crosses) keep their click: a press that lands on one is not a drag.
    if (event.target.closest?.('button')) return;
    const box = pinnedToolsContainer.getBoundingClientRect();
    // Bounds come from the chart surface, not from the palette: the chips float
    // over candles, axes and the legend, and only the plot's own rectangle stops
    // them. The plot is `chartRoot`, which carries the canvas plus every overlay.
    const root = chartRoot.getBoundingClientRect();
    pinnedDrag = {
      id: event.pointerId,
      x: event.clientX,
      y: event.clientY,
      left: box.left - root.left,
      top: box.top - root.top,
    };
    pinnedToolsContainer.setPointerCapture?.(event.pointerId);
    pinnedToolsContainer.classList.add('is-dragging');
    event.preventDefault();
    event.stopPropagation();
  };
  const movePinnedDrag = (event) => {
    if (!pinnedDrag || pinnedDrag.id !== event.pointerId) return;
    const root = chartRoot.getBoundingClientRect();
    const maxX = Math.max(0, chartRoot.clientWidth - pinnedToolsContainer.offsetWidth);
    const maxY = Math.max(0, chartRoot.clientHeight - pinnedToolsContainer.offsetHeight);
    pinnedToolsContainer.style.left = `${Math.round(Math.max(0, Math.min(maxX, pinnedDrag.left + event.clientX - pinnedDrag.x)))}px`;
    pinnedToolsContainer.style.top = `${Math.round(Math.max(0, Math.min(maxY, pinnedDrag.top + event.clientY - pinnedDrag.y)))}px`;
    event.preventDefault();
  };
  const endPinnedDrag = (event) => {
    if (pinnedDrag?.id !== event.pointerId) return;
    pinnedDrag = null;
    pinnedToolsContainer.classList.remove('is-dragging');
    savePinnedPosition();
  };
  pinnedToolsContainer.addEventListener('pointerdown', startPinnedDrag);
  pinnedToolsContainer.addEventListener('pointermove', movePinnedDrag);
  pinnedToolsContainer.addEventListener('pointerup', endPinnedDrag);
  pinnedToolsContainer.addEventListener('pointercancel', endPinnedDrag);
  if (typeof ResizeObserver !== 'undefined') {
    // When the view is built the chart has no size yet, so the saved position
    // cannot be clamped against it. The observer fires as soon as the plot has
    // real dimensions, and *then* does the clamp; calling `clampPinned` alone
    // would skip forever because the container never got a position applied.
    // Once the restore has settled, the observer's only job is the cheap clamp.
    // Calling the full restore on every resize re-reads storage and re-writes
    // inline styles, which can bounce against the observer itself (a style write
    // changes layout, which fires the observer again).
    const clampObserver = new ResizeObserver(() => {
      if (!hasLayout()) return;
      if (pinnedRestored) clampPinned();
      else restorePinnedPosition();
    });
    clampObserver.observe(chartRoot);
  }
  chartRoot.appendChild(pinnedToolsContainer);
  // The stars in the rail and the chips on the chart are two views of one set.
  const pinButtons = new Map();

  function persistPinned() {
    try {
      localStorage.setItem(PINNED_TOOLS_KEY, JSON.stringify([...pinnedTools]));
    } catch { /* private mode */ }
  }

  /** Puts the rail's star back in step with the set, wherever the change came from. */
  function syncPinButton(id) {
    const pin = pinButtons.get(id);
    if (!pin) return;
    const pinned = pinnedTools.has(id);
    pin.textContent = pinned ? '★' : '☆';
    pin.setAttribute('aria-pressed', String(pinned));
    pin.title = pinned ? 'Unpin tool' : 'Pin tool';
    pin.setAttribute('aria-label', `${pinned ? 'Unpin' : 'Pin'} ${DRAWING_TOOLS.find((item) => item.id === id)?.label || 'tool'}`);
  }

  function unpinTool(id) {
    if (!pinnedTools.delete(id)) return;
    persistPinned();
    syncPinButton(id);
    updatePinnedTools();
  }

  function togglePin(id) {
    if (pinnedTools.has(id)) pinnedTools.delete(id);
    else pinnedTools.add(id);
    persistPinned();
    syncPinButton(id);
    updatePinnedTools();
  }

  // Reorder individual favourites without changing the palette's plot position.
  let heldChip = null, suppressChipClick = false;
  const finishChip = (commit, restore = true) => {
    const held = heldChip;
    if (!held) return;
    heldChip = null;
    clearTimeout(held.timer);
    if (held.scrolling) {
      suppressChipClick = true;
      if (pinnedToolsContainer.hasPointerCapture?.(held.id)) pinnedToolsContainer.releasePointerCapture(held.id);
      return;
    }
    if (!held.active) return;
    held.chip.classList.remove('is-reordering');
    suppressChipClick = true;
    if (commit) {
      pinnedTools = new Set([...pinnedToolsContainer.querySelectorAll('.chart-pinned-tool')].map(node => node.dataset.tool));
      persistPinned();
    } else if (restore) updatePinnedTools();
    if (pinnedToolsContainer.hasPointerCapture?.(held.id)) pinnedToolsContainer.releasePointerCapture(held.id);
  };
  pinnedToolsContainer.addEventListener('pointerdown', event => {
    if (!event.isPrimary || event.button !== 0) return;
    suppressChipClick = false;
    const chip = event.target.closest('.chart-pinned-tool__action')?.parentElement;
    if (!chip) return;
    const held = heldChip = { chip, id: event.pointerId, x: event.clientX, y: event.clientY, scrollLeft: pinnedToolsContainer.scrollLeft };
    held.timer = setTimeout(() => {
      if (!chip.isConnected) { finishChip(false); return; }
      held.active = true;
      chip.classList.add('is-reordering');
      pinnedToolsContainer.setPointerCapture(held.id);
    }, 350);
  });
  pinnedToolsContainer.addEventListener('pointerleave', () => { if (heldChip && !heldChip.active && !heldChip.scrolling) finishChip(false); });
  pinnedToolsContainer.addEventListener('pointermove', event => {
    const held = heldChip;
    if (!held || held.id !== event.pointerId) return;
    if (!held.active) {
      const dx = event.clientX - held.x, dy = event.clientY - held.y;
      if (!held.scrolling && Math.hypot(dx, dy) <= 8) return;
      if (held.scrolling || (event.pointerType === 'touch' && paneLayout.count > 1 && Math.abs(dx) > Math.abs(dy)
          && pinnedToolsContainer.scrollWidth > pinnedToolsContainer.clientWidth)) {
        clearTimeout(held.timer);
        if (!held.scrolling) pinnedToolsContainer.setPointerCapture(held.id);
        held.scrolling = true;
        pinnedToolsContainer.scrollLeft = held.scrollLeft - dx;
      } else finishChip(false);
      return;
    }
    const over = document.elementFromPoint(event.clientX, event.clientY)?.closest('.chart-pinned-tool');
    if (!over || over === held.chip || over.parentElement !== pinnedToolsContainer) return;
    if (held.chip.compareDocumentPosition(over) & Node.DOCUMENT_POSITION_FOLLOWING) over.after(held.chip);
    else over.before(held.chip);
  });
  for (const type of ['pointerup','pointercancel','lostpointercapture']) pinnedToolsContainer.addEventListener(type, event => {
    if (event.pointerId === heldChip?.id && (type !== 'lostpointercapture' || event.target === pinnedToolsContainer)) finishChip(type === 'pointerup');
  });
  pinnedToolsContainer.addEventListener('click', event => {
    if (suppressChipClick && event.detail) { event.stopImmediatePropagation(); event.preventDefault(); suppressChipClick = false; }
  }, true);
  off.push(() => finishChip(false, false));

  /** Draw the starred tools as a horizontal icon palette over the chart. */
  function updatePinnedTools() {
    finishChip(false, false);
    // Only the chips are rebuilt; the drag grip lives in the container and would
    // be wiped by innerHTML = '' along with its drag position.
    for (const chip of [...pinnedToolsContainer.querySelectorAll('.chart-pinned-tool')]) chip.remove();
    pinnedToolsContainer.querySelector('.chart-pinned-tools__empty')?.remove();
    if (pinnedTools.size === 0) {
      pinnedToolsContainer.style.display = 'none';
      return;
    }
    pinnedToolsContainer.style.display = 'flex';
    [...pinnedTools].forEach((id) => {
      const entry = DRAWING_TOOLS.find(item => item.id === id);
      if (!entry) return;
      const active = chart?.getTool ? chart.getTool() === id : false;
      const chip = el('div', { dataset: { tool: id }, class: `chart-pinned-tool${active ? ' chart-pinned-tool--active' : ''}` },
        el('button', {
          class: 'chart-pinned-tool__action',
          type: 'button',
          title: entry.label,
          'aria-label': entry.label,
          'aria-pressed': String(active),
          onClick: (event) => {
            event.stopPropagation();
            selectDrawingTool(id);
          },
        }, el('span', { class: 'chart-pinned-tool__icon' }, toolIcon(entry.icon, 18))),
        el('button', {
          class: 'chart-pinned-tool__remove',
          type: 'button',
          title: `Unpin ${entry.label}`,
          'aria-label': `Unpin ${entry.label}`,
          onClick: (event) => {
            event.stopPropagation();
            unpinTool(id);
          },
        }, '×'),
      );
      pinnedToolsContainer.appendChild(chip);
    });
    // Restore *after* the chips exist. `clampPinned` narrows the position by
    // `offsetWidth`, and with an empty bar that width is just the grip, so a
    // position saved for a five-chip palette was clamped against a 14px one and
    // drifted left on every reload.
    restorePinnedPosition();
  }

  // One row per family: the family's own icon opens a flyout with every tool it
  // holds, each with the star that pins it over the chart. Built once, then only
  // the pressed/flyout state is repainted, so the rail never grows into a column
  // of every tool the chart owns.
  const groupButtons = new Map();
  const groupFlyouts = new Map();
  const drawingGroupsMap = new Map(drawingGroups.map(([label, ids]) => [label, ids]));
  let openGroup = null;

  // Desktop follows its trigger; narrow layouts use the CSS bottom sheet.
  const positionGroupSheet = ({ sheet, trigger }) => {
    if (window.innerWidth <= 700) {
      sheet.style.removeProperty('left');
      sheet.style.removeProperty('top');
      return;
    }
    const anchor = layoutRect(trigger);
    const viewWidth = viewportWidth();
    const viewHeight = viewportHeight();
    const rtl = document.documentElement.dir === 'rtl';
    const gap = 8;
    const margin = 8;

    const width = sheet.offsetWidth;
    const height = sheet.offsetHeight;

    let left = rtl ? anchor.left - width - gap : anchor.right + gap;
    // Not enough room beside the rail (narrow window): sit over the plot.
    if (left < margin || left + width > viewWidth - margin) {
      left = Math.min(Math.max(margin, anchor.left), viewWidth - width - margin);
    }
    let top = anchor.top;
    if (top + height > viewHeight - margin) {
      top = Math.max(margin, viewHeight - height - margin);
    }
    if (top < margin) top = margin;

    sheet.style.left = `${Math.round(left)}px`;
    sheet.style.top = `${Math.round(top)}px`;
  };

  const closeGroupSheet = () => {
    if (openGroup == null) return;
    const open = groupFlyouts.get(openGroup);
    openGroup = null;
    if (!open) return;
    open.sheet.hidePopover?.();
    open.sheet.hidden = true;
    if (open.sheet.parentNode !== open.wrap) open.wrap.appendChild(open.sheet);
    open.sheet.classList.remove('is-open');
    const trigger = groupButtons.get(open.id);
    trigger?.setAttribute('aria-expanded', 'false');
    trigger?.classList.remove('is-open');
  };
  const openGroupSheet = (id) => {
    const flyout = groupFlyouts.get(id);
    const trigger = groupButtons.get(id);
    if (!flyout || !trigger) return;
    closeGroupSheet();
    openGroup = id;
    // Fixed descendants can still be clipped or covered by a transformed chart,
    // its scrolling rail or phone navigation. Paint in the browser's top layer;
    // older WebViews get a body-level overlay for the duration of this open.
    flyout.sheet.hidden = false;
    if (flyout.sheet.showPopover) flyout.sheet.showPopover();
    else document.body.appendChild(flyout.sheet);
    flyout.sheet.classList.add('is-open');
    positionGroupSheet(flyout);
    trigger.setAttribute('aria-expanded', 'true');
    trigger.classList.add('is-open');
  };
  const paintGroupState = (activeTool) => {
    groupButtons.forEach((button, id) => {
      const ids = drawingGroupsMap.get(id) || [];
      button.setAttribute('aria-pressed', String(ids.includes(activeTool)));
    });
  };
  for (const [label, ids] of drawingGroups) {
    const tools = ids.map(id => DRAWING_TOOLS.find(item => item.id === id)).filter(Boolean);
    if (!tools.length) continue;
    const trigger = el('button', {
      class: 'chart-drawing-group__trigger',
      type: 'button',
      title: `${label} · ${tools.length} tools`,
      'aria-label': `${label} · ${tools.length} tools`,
      'aria-haspopup': 'menu',
      'aria-expanded': 'false',
      onClick: (event) => {
        event.stopPropagation();
        if (openGroup === label) closeGroupSheet();
        else openGroupSheet(label);
      },
    }, toolIcon(tools[0].icon, 18));
    groupButtons.set(label, trigger);
    const sheet = el('div', { class: 'chart-tool-flyout', popover: 'manual', role: 'menu', 'aria-label': `${label} tools` });
    // Header + one row per tool. Each row reads icon · name · shortcut · star,
    // the shape of the reference panel; the star sits at the end of the row
    // instead of floating in a corner, so pinning is a deliberate target.
    const toolsList = el('div', { class: 'chart-tool-flyout__tools' });
    tools.forEach((entry) => {
      const id = entry.id;
      const node = el('button', {
        class: 'chart-tool-flyout__tool',
        type: 'button',
        title: entry.label,
        'aria-label': entry.label,
        'aria-pressed': String(entry.id === 'none'),
        onClick: (event) => {
          event.stopPropagation();
          selectDrawingTool(entry.id);
          closeGroupSheet();
        },
      }, el('span', { class: 'chart-tool-flyout__icon' }, toolIcon(entry.icon, 17)),
         el('span', { class: 'chart-tool-flyout__label', text: entry.label }),
         entry.key
           ? el('kbd', { class: 'chart-tool-flyout__key', text: `Alt + ${entry.key}` })
           : null);
      node.dataset.tool = entry.id;
      drawingButtons.set(entry.id, node);
      // The handler reads the set, never a value captured at build time: that stale
      // copy made a second press repeat the first, so nothing could be unpinned.
      const pinBtn = el('button', {
        class: 'chart-drawing-pin',
        type: 'button',
        title: pinnedTools.has(id) ? 'Unpin tool' : 'Pin tool',
        'aria-pressed': String(pinnedTools.has(id)),
        'aria-label': `${pinnedTools.has(id) ? 'Unpin' : 'Pin'} ${entry.label}`,
        onClick: (event) => {
          event.stopPropagation();
          togglePin(entry.id);
        },
      }, pinnedTools.has(id) ? '★' : '☆');
      pinButtons.set(id, pinBtn);
      // Both classes: `chart-tool-flyout__row` is the list layout, while
      // `chart-drawing-tool-wrap` is the long-standing "tool + its pin" wrapper
      // that the existing tests and the rail styling already key off.
      toolsList.appendChild(
        el('div', { class: 'chart-tool-flyout__row chart-drawing-tool-wrap' }, node, pinBtn),
      );
    });
    sheet.append(el('div', { class: 'chart-tool-flyout__head' }, label), toolsList);
    const wrap = el('div', { class: 'chart-drawing-group' }, trigger, sheet);
    // Start closed. `.chart-tool-flyout` carries no `display` override, so the
    // `hidden` property is the only thing keeping a sheet off screen until its
    // family is opened. This used to say `flyout.hidden`, which named nothing in
    // this scope: the first render of the chart threw `ReferenceError: flyout is
    // not defined` and the page never came up.
    sheet.hidden = true;
    groupFlyouts.set(label, { id: label, sheet, wrap, trigger });
    drawingRail.appendChild(wrap);
  }
  // Any tap outside a flyout closes it, exactly like the rest of the page's menus.
  const onGroupDismiss = (event) => {
    if (openGroup == null) return;
    if (event.target.closest?.('.chart-tool-flyout, .chart-drawing-group__trigger')) return;
    closeGroupSheet();
  };
  document.addEventListener('pointerdown', onGroupDismiss, true);
  off.push(() => document.removeEventListener('pointerdown', onGroupDismiss, true));
  const onAnchorMove = () => {
    if (openGroup != null) positionGroupSheet(groupFlyouts.get(openGroup));
  };
  // Capture scroll on ancestors too: the rail is not attached yet, and the
  // entire page can scroll on phones. Ignore scrolling inside the menu.
  const onGroupScroll = event => {
    if (openGroup != null && !groupFlyouts.get(openGroup).sheet.contains(event.target)) onAnchorMove();
  };
  document.addEventListener('scroll', onGroupScroll, true);
  off.push(() => document.removeEventListener('scroll', onGroupScroll, true));
  window.addEventListener('resize', onAnchorMove);
  off.push(() => window.removeEventListener('resize', onAnchorMove));
  off.push(() => closeGroupSheet());
  updatePinnedTools();
  // The toolbar serves the focused cell: pane 0 is the shared chart, and a
  // split pane the user tapped owns its own drawing history and style. Undo,
  // clear, colour and width used to reach the shared chart only, so on a pane
  // they visibly did nothing.
  const drawingPaneChart = () => (focusedPane > 0 ? (paneCharts.get(focusedPane)?.chart || chart) : chart);
  const drawingColor = chartColorPicker('Drawing colour', '#f0b90b', color => drawingPaneChart().setDrawingStyle({ color }));
  drawingColor.classList.add('chart-drawing-color');
  const drawingWidth = el('select', {
    class: 'chart-drawing-width', title: 'Drawing width', 'aria-label': 'Drawing width',
    onChange: (event) => drawingPaneChart().setDrawingStyle({ width: Number(event.target.value) }),
  }, [1, 1.6, 2.4, 3.2].map((w) => el('option', { value: String(w), selected: w === 1.6, text: `${w}px` })));
  // Undo/redo/clear only: replay and send-to-journal live on the top rail, and
  // the left rail used to repeat them, which made the same action appear twice
  // on one screen.
  const undoButton = iconButton('undo', { title: 'Undo drawing', onClick: () => drawingPaneChart().undo() });
  const redoButton = iconButton('redo', { title: 'Redo drawing', onClick: () => drawingPaneChart().redo() });
  const clearDrawingsButton = iconButton('trash', { title: 'Clear drawings', onClick: () => drawingPaneChart().clearDrawings() });
  const drawingSidebar = el('aside', { class: 'chart-tool-sidebar', 'aria-label': 'Drawing tools' },
    el('div', { class: 'chart-tool-sidebar__scroll' },
      drawingRail,
      el('div', { class: 'chart-tool-sidebar__actions', role: 'group', 'aria-label': 'Drawing actions' },
        undoButton, redoButton, clearDrawingsButton,
        el('div', { class: 'chart-tool-sidebar__style', role: 'group', 'aria-label': 'Drawing style' }, drawingColor, drawingWidth))));
  // The complete drawing rail stays at the left in every layout. Favourites
  // are a separate palette: floating in single mode, centred above split panes.
  const pinnedToolsDock = el('div', { class: 'chart-pinned-tools-dock' });
  const chartBody = el('div', { class: 'chart-body' }, drawingSidebar, paneGrid, replayOverlay);
  function selectDrawingTool(id) {
    chart.setTool(id);
    for (const e of paneCharts.values()) e.chart.setTool(id);
    drawingButtons.forEach((node, key) => node.setAttribute('aria-pressed', String(key === id)));
    paintGroupState(id);
    if (id !== 'none') {
      closeObjectMenu();
      alertPicking = false;
      chart.setAlertMode(false);
      alertButton.setAttribute('aria-pressed', 'false');
    }
    appearanceDialog?.close();
  }
  function canonicalDrawingSymbol(symbol) {
    const code = bareCode(symbol);
    if (!code) return String(symbol || '');
    return pairs.find(pair => bareCode(pair.symbol) === code)?.symbol
      || (bareCode(snapshot.symbol) === code ? snapshot.symbol : code);
  }
  function drawingStorageKey() {
    const symbol = canonicalDrawingSymbol(snapshot.symbol || snapshot.liveSymbol);
    return `yildirim.webDrawings.${symbol}|*`;
  }
  function readLocalDrawings() {
    try {
      const key = drawingStorageKey();
      const storageSymbol = canonicalDrawingSymbol(snapshot.liveSymbol || snapshot.symbol);
      let raw = localStorage.getItem(key);
      if (raw === null && storageSymbol) {
        // Migrate every old interval/provider sheet once. Keep the originals as
        // backups; the canonical key (even when empty) prevents deleted drawings
        // from returning when a pane switches provider or resolution.
        const code = bareCode(storageSymbol);
        const prefix = 'yildirim.webDrawings.';
        const keys = Array.from({ length: localStorage.length }, (_, i) => localStorage.key(i))
          .filter(k => {
            if (!k?.startsWith(prefix) || k === key || k.endsWith('.synced') || k.endsWith('.pending') || k.endsWith('.migrationDeleted')) return false;
            const stored = k.slice(prefix.length);
            const separator = stored.lastIndexOf('|');
            return separator >= 0 && bareCode(stored.slice(0, separator)) === code;
          }).sort();
        const merged = [], known = new Set(), synced = new Set(), deleted = new Set();
        let pending = false;
        keys.forEach((oldKey, keyIndex) => {
          let rows; try { rows = JSON.parse(localStorage.getItem(oldKey) || '[]'); } catch { rows = []; }
          if (!Array.isArray(rows)) rows = [];
          let oldSynced; try { oldSynced = JSON.parse(localStorage.getItem(`${oldKey}.synced`) || '[]'); } catch { oldSynced = []; }
          if (Array.isArray(oldSynced)) oldSynced.forEach(id => synced.add(id));
          const wasPending = localStorage.getItem(`${oldKey}.pending`) === '1';
          if (wasPending && Array.isArray(oldSynced)) {
            const currentIds = new Set(rows.map(d => String(d.id)));
            oldSynced.forEach(id => { if (!currentIds.has(String(id))) deleted.add(String(id)); });
          }
          pending = pending || wasPending;
          rows.forEach((item, index) => {
            if (!item || typeof item !== 'object') return;
            let id = item.id || `legacy-${keyIndex}-${index}`;
            const existing = merged.find(d => d.id === id);
            if (existing && JSON.stringify(existing) === JSON.stringify(item)) return;
            if (known.has(id)) { let n = 0; do { id = `${item.id || 'legacy'}-legacy-${keyIndex}-${index}-${n++}`; } while (known.has(id)); }
            known.add(id); merged.push({ ...item, id });
          });
        });
        raw = JSON.stringify(merged);
        localStorage.setItem(key, raw);
        localStorage.setItem(`${key}.synced`, JSON.stringify([...synced]));
        if (pending) {
          localStorage.setItem(`${key}.pending`, '1');
          localStorage.setItem(`${key}.migrationDeleted`, JSON.stringify([...deleted]));
        }
      }
      const parsed = raw ? JSON.parse(raw) : [];
      return Array.isArray(parsed) ? parsed : [];
    } catch { return []; }
  }
  // Remember which browser copies have been acknowledged by the phone. A
  // drawing later removed on the phone must not be resurrected from localStorage.
  function syncedIds(key) {
    try { return new Set(JSON.parse(localStorage.getItem(`${key}.synced`) || '[]')); } catch { return new Set(); }
  }
  function rememberSynced(key, list) {
    const ids = syncedIds(key);
    (list || []).forEach(d => { if (d.id) ids.add(d.id); });
    try { localStorage.setItem(`${key}.synced`, JSON.stringify([...ids])); } catch { /* private mode */ }
  }
  function mergeDrawings(shared, local) {
    const key = drawingStorageKey(), known = syncedIds(key);
    const byId = new Map();
    (shared || []).forEach((d) => {
      const cached = (local || []).find(item => item.id === d.id);
      byId.set(d.id, { ...cached, ...d });
    });
    (local || []).forEach((d) => {
      // In split view the sheet is one per instrument: a drawing a sibling pane
      // synced stays on every pane, even though the phone files it under the
      // single interval it was drawn on.
      if (!byId.has(d.id) && (paneLayout.count > 1 || !chart.supportedSyncTools.has(d.tool) || !known.has(d.id))) byId.set(d.id, d);
    });
    return [...byId.values()];
  }
  const drawingSyncTimers = new Map();
  const drawingSyncInFlight = new Map();
  const pendingDrawings = new Map();
  let drawingFetchVersion = 0;
  let drawingRefreshTimer = 0;
  function persistDrawings(list) {
    const symbol = canonicalDrawingSymbol(snapshot.liveSymbol || snapshot.symbol);
    const interval = snapshot.interval;
    const key = drawingStorageKey();
    pendingDrawings.set(key, list);
    try {
      localStorage.setItem(key, JSON.stringify(list));
      localStorage.setItem(`${key}.pending`, '1');
    } catch { /* private mode */ }
    window.clearTimeout(drawingSyncTimers.get(key));
    drawingSyncTimers.set(key, window.setTimeout(async () => {
      drawingSyncTimers.delete(key);
      if (!symbol || !interval) return;
      const supported = list.filter((d) => chart.supportedSyncTools.has(d.tool));
      // Preserve write order when a slow PUT overlaps a later edit.
      const previous = drawingSyncInFlight.get(key) || Promise.resolve();
      const write = previous.catch(() => {}).then(() => api.put('/api/markets/drawings', { symbol, interval, drawings: supported }));
      drawingSyncInFlight.set(key, write);
      try {
        await write;
        rememberSynced(key, supported);
        if (pendingDrawings.get(key) === list) {
          pendingDrawings.delete(key);
          try { localStorage.removeItem(`${key}.pending`); } catch { /* private mode */ }
          if (!disposed && drawingStorageKey() === key) refreshDrawings();
        }
      } catch (error) {
        renderStatus(`Drawings saved in this browser; phone sync failed: ${error.message}`);
      } finally {
        if (drawingSyncInFlight.get(key) === write) drawingSyncInFlight.delete(key);
      }
    }, 350));
  }
  async function loadAlerts() {
    try {
      const payload = await api.get('/api/alerts');
      alertLevels = payload.alerts || [];
      alertChannels = payload.channels?.length ? payload.channels : ['Phone'];
      paintAlerts();
      renderHead();
    } catch (error) { toast(error.message, { tone: 'error', title: 'Alert levels could not load' }); }
  }

  /**
   * Price alerts are horizontal levels, time alerts are vertical rules: the
   * chart draws each kind in its own place, and a pane only shows its own symbol.
   */
  function paintAlerts() {
    const mine = alertLevels.filter((a) => a.enabled && a.symbol === snapshot.symbol);
    chart.setAlerts(mine.filter((a) => a.kind !== 'time' && !a.isTimeAlert));
    chart.setTimeAlerts(mine.filter((a) => a.kind === 'time' || a.isTimeAlert)
      .map((a) => ({
        id: a.id,
        triggerTime: Number(a.triggerTime),
        // The note is the label when there is one; otherwise the moment itself.
        label: (a.note || '').trim() || timeAlertLabel(Number(a.triggerTime), snapshot.interval),
      })));
    for (const [, entry] of paneCharts) {
      if (typeof entry.chart.setTimeAlerts !== 'function') continue;
      const own = alertLevels.filter((a) => a.enabled && a.symbol === entry.snapshot?.symbol
        && (a.kind === 'time' || a.isTimeAlert));
      entry.chart.setTimeAlerts(own.map((a) => ({
        id: a.id,
        triggerTime: Number(a.triggerTime),
        label: (a.note || '').trim() || timeAlertLabel(Number(a.triggerTime), entry.snapshot?.interval),
      })));
    }
  }
  function reviewBoxAlert(box, paneIndex) {
    if (!box) { toast('No box at that point. Select a box or cancel box alert mode.'); return; }
    const pane = paneIndex === 0 ? snapshot : paneCharts.get(paneIndex)?.snapshot;
    const symbol = pane?.symbol;
    const pair = pairs.find(entry => entry.symbol === symbol);
    if (!pair || !Number.isFinite(box.top) || !Number.isFinite(box.bottom) || box.bottom <= 0 || box.top < box.bottom) {
      toast('This box does not have valid alert levels.', { tone: 'error' }); return;
    }
    const quoted = Number(quotes.get(symbol)?.price);
    const lastClose = Number(pane.candles?.[pane.candles.length - 1]?.c);
    const price = Number.isFinite(quoted) && quoted > 0 ? quoted : lastClose;
    let edge = Number.isFinite(price) && price > box.top ? 'top' : Number.isFinite(price) && price < box.bottom ? 'bottom' : '';
    const precision = pair.fixed ?? 5;
    const choose = field({ label: 'Box boundary', value: edge,
      options: [['', 'Select a boundary'], ['top', `Upper · ${box.top.toFixed(precision)}`], ['bottom', `Lower · ${box.bottom.toFixed(precision)}`]],
      onChange: value => { edge = value; } });
    const dialog = modal({ title: 'Box alert', body: [mono(pair.pair),
      el('p', { text: Number.isFinite(price) && price > 0 ? `Last price: ${price.toFixed(precision)}` : 'Live price unavailable; select a boundary.' }),
      choose, el('p', { class: 'hint hint--dim', text: 'The alert uses this price level; later changes to the box do not move it.' })],
      actions: [button('Cancel', { variant: 'ghost', onClick: () => dialog.close() }),
        button('Continue', { onClick: () => {
          if (!edge) { toast('Select the upper or lower boundary.', { tone: 'error' }); return; }
          dialog.close();
          reviewAlert(edge === 'top' ? box.top : box.bottom, symbol);
        } })] });
  }

  function reviewAlert(price, sourceSymbol = snapshot.symbol) {
    alertPicking = false;
    alertButton.setAttribute('aria-pressed', 'false');
    const pair = pairs.find((entry) => entry.symbol === sourceSymbol);
    if (!pair) { chart.setAlertMode(false); return; }
    if (ctx.chartUi?.priceAlert) {
      alertDialog = ctx.chartUi.priceAlert({ pair, price, channels: alertChannels, onSaved: loadAlerts,
        onClose: () => { alertDialog = null; chart.setAlertMode(false); } });
      return;
    }
    const draft = {
      pair: pair.pair,
      target: price.toFixed(pair.fixed ?? 5),
      channel: alertChannels[0],
      note: '',
      confirmationMode: 'none',
      confirmationConfig: { ...DEFAULT_CONFIRMATION_CONFIG },
    };
    const help = el('div', { class: 'hint hint--dim', text: conditionHelp(draft.confirmationMode, draft.confirmationConfig) });
    const conditionField = field({
      label: 'Condition',
      value: selectValueForDraft(draft),
      options: ALERT_CONDITIONS,
      onChange: (v) => {
        applyConditionSelect(draft, v);
        configFields.sync?.();
        help.textContent = conditionHelp(draft.confirmationMode, draft.confirmationConfig);
      },
    });
    const configFields = buildConfirmationFields(draft, {
      selectNode: conditionField.input,
      onSummaryChange: () => {
        help.textContent = conditionHelp(draft.confirmationMode, draft.confirmationConfig);
      },
    });
    const dialog = modal({ title: 'Create price alert', onClose: () => { alertDialog = null; chart.setAlertMode(false); }, body: [
      mono(pair.pair), field({ label: 'Target price', value: draft.target, onInput: (v) => { draft.target = v; } }),
      field({ label: 'Channel', value: draft.channel, options: alertChannels.map((c) => [c, c]), onChange: (v) => { draft.channel = v; } }),
      conditionField,
      configFields,
      help,
      field({ label: 'Note', value: '', onInput: (v) => { draft.note = v; } }),
    ], actions: [button('Cancel', { variant: 'ghost', onClick: () => dialog.close() }), button('Save alert', { icon: 'check', onClick: async (event) => {
      const target = Number(draft.target);
      if (!Number.isFinite(target) || target <= 0) { toast('Enter a positive target price', { tone: 'error' }); return; }
      const buttonEl = event.currentTarget;
      buttonEl.disabled = true;
      try { await api.post('/api/alerts', draft); dialog.close(); await loadAlerts(); toast('Alert saved and armed on the phone', { tone: 'ok' }); }
      catch (error) { buttonEl.disabled = false; toast(error.message, { tone: 'error' }); }
    } })] });
    alertDialog = dialog;
  }

  // ------------------------------------------------------- floating object menu
  // Tapping a box or a level opens its own menu next to it. This replaces the
  // old "Create box alert" chart-toolbar button, which armed a click mode and
  // then sent the user to a dialog far away from the drawing they had picked.

  /** The target pane's local click point and root, before it is placed in the grid overlay. */
  function menuAnchor(target, interaction = null) {
    const host = target?.pane ? paneCharts.get(target.pane) : null;
    const root = host?.root || chartRoot;
    const owner = host?.chart || chart;
    const point = interaction && Number.isFinite(interaction.x) && Number.isFinite(interaction.y)
      ? interaction : owner?.drawingPoint?.(target.id);
    return { root, point: point || null };
  }

  function closeObjectMenu() {
    if (objectMenu.hidden) return;
    objectMenu.hidden = true;
    objectMenu.innerHTML = '';
    objectMenuTarget = null;
  }

  /** One entry in the menu: an icon, a label and an optional accent tone. */
  function menuItem(iconName, label, onClick, { tone = '', title = null, disabled = false } = {}) {
    const item = el('button', {
      class: `chart-object-menu__item${tone ? ` chart-object-menu__item--${tone}` : ''}`,
      type: 'button',
      role: 'menuitem',
      title: title || label,
      disabled,
      onClick: (event) => {
        event.stopPropagation();
        if (disabled) return;
        closeObjectMenu();
        onClick?.();
      },
    }, el('span', { class: 'chart-object-menu__icon' }, icon(iconName)),
      el('span', { class: 'chart-object-menu__label', text: label }));
    return item;
  }

  function menuHeader(title, subtitle = '') {
    return el('div', { class: 'chart-object-menu__head' },
      el('span', { class: 'chart-object-menu__title', text: title }),
      subtitle ? el('span', { class: 'chart-object-menu__sub', text: subtitle }) : null);
  }

  /** Place the actions beside the interaction, constrained to the pane that received it. */
  function placeObjectMenu(root, point) {
    objectMenu.hidden = false;
    objectMenuRoot = root || chartRoot;
    objectMenuAnchor = point || null;
    placeMenuInPane(objectMenu, objectMenuRoot, objectMenuAnchor);
    dmenuObserver?.observe(objectMenuRoot);
  }

  const openObjectMenu = (target, interaction = null) => {
    if (!target) return;
    // The shared chart already has its selection inspector, so route a known
    // drawing back through selection rather than stacking this alert menu on it.
    // Indicator boxes have no drawing behind them; extra panes also keep this
    // pane-aware quick-alert menu, positioned in the pane that was tapped.
    if (target.pane == null && target.id) {
      if (chart?.setSelectionById?.(target.id, interaction)) return;
    }
    objectMenuTarget = target;
    objectMenu.innerHTML = '';
    objectMenu.dataset.kind = target.kind || 'box';
    // A pane shows its own instrument, so the menu must speak about that pair.
    const pane = target.pane ? paneCharts.get(target.pane)?.snapshot : null;
    const symbol = pane?.symbol || snapshot.symbol;
    const interval = pane?.interval || snapshot.interval;
    const pair = pairs.find((entry) => entry.symbol === symbol);
    const precision = pair?.fixed ?? 5;
    const head = target.kind === 'vertical'
      ? menuHeader('Vertical level · time', timeAlertLabel(target.time, interval))
      : target.kind === 'horizontal'
        ? menuHeader('Horizontal level · price', Number(target.price).toFixed(precision))
        : menuHeader(target.source === 'indicator' ? 'Indicator box' : 'Box',
          `${Number(target.top).toFixed(precision)} – ${Number(target.bottom).toFixed(precision)}`);

    const items = [];
    if (target.kind === 'vertical') {
      // A vertical level is a moment, so its alert is a time alert — a distinct
      // kind from a price alert, armed from the clock rather than the quote.
      items.push(menuItem('clock', 'New time alert', () => reviewTimeAlert(target.time, symbol, interval),
        { title: 'Ring when this moment arrives' }));
    } else if (target.kind === 'horizontal') {
      items.push(menuItem('alert', 'New price alert', () => reviewAlert(target.price, symbol),
        { title: 'Ring when price reaches this level' }));
    } else {
      items.push(menuItem('alert', 'Alert from box', () => reviewBoxAlert(target, target.pane || 0),
        { title: 'Pick an edge of the box as the alert level' }));
    }

    const owner = target.pane ? paneCharts.get(target.pane)?.chart : chart;
    const known = target.id ? owner?.findDrawing?.(target.id) : null;
    if (known) {
      items.push(menuItem('pencil', 'Edit note', () => {
        owner.setSelectionById?.(known.id);
        if (owner.editAttachedNote(known.id)) drawingMenu.style.display = 'none';
      }));
      items.push(menuItem(known.locked ? 'lock' : 'lock',
        known.locked ? 'Unlock position' : 'Lock position',
        () => owner.toggleLockById(known.id),
        { tone: known.locked ? 'warn' : '' }));
      items.push(menuItem('trash', 'Delete', () => owner.deleteDrawingById(known.id), { tone: 'danger' }));
    }

    const node = el('div', { class: 'chart-object-menu__panel', role: 'none' }, head,
      el('div', { class: 'chart-object-menu__items', role: 'none' }, items));
    objectMenu.append(node);
    const anchor = menuAnchor(target, interaction);
    placeObjectMenu(anchor.root, anchor.point);
    objectMenu.querySelector('button:not([disabled])')?.focus?.({ preventScroll: true });
  };

  /**
   * A time alert: the moment, a channel and a note. No price, no box edge and
   * no market-structure condition — the clock is the whole trigger.
   */
  function reviewTimeAlert(when, sourceSymbol = snapshot.symbol, interval = snapshot.interval) {
    const time = Number(when);
    const pair = pairs.find((entry) => entry.symbol === sourceSymbol) || { pair: sourceSymbol, symbol: sourceSymbol };
    if (!Number.isFinite(time)) { toast('That vertical level has no valid time.', { tone: 'error' }); return; }
    if (ctx.chartUi?.timeAlert) {
      alertDialog = ctx.chartUi.timeAlert({ pair, time, channels: alertChannels, onSaved: loadAlerts,
        onClose: () => { alertDialog = null; } }); return;
    }
    const localInput = (value) => {
      const date = new Date(value);
      const pad = (n) => String(n).padStart(2, '0');
      return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())}T${pad(date.getHours())}:${pad(date.getMinutes())}`;
    };
    const draft = {
      pair: pair.pair, triggerTime: localInput(time), channel: alertChannels[0], note: '',
    };
    const preview = el('p', { class: 'hint hint--dim' });
    const paintPreview = () => {
      const value = new Date(draft.triggerTime).getTime();
      preview.textContent = Number.isFinite(value)
        ? `Rings ${new Date(value).toLocaleString('en-GB', { hour12: false })} — ${timeAlertLabel(value, interval)} on the chart.`
        : 'Pick a date and a time.';
    };
    paintPreview();
    const dialog = modal({ title: 'Create time alert', body: [mono(pair.pair),
      el('p', { class: 'hint hint--dim', text: 'A time alert is a moment, not a price: it rings when the clock reaches it, whatever the market is doing.' }),
      field({ label: 'When', type: 'datetime-local', value: draft.triggerTime,
        onInput: (value) => { draft.triggerTime = value; paintPreview(); } }),
      field({ label: 'Channel', value: draft.channel, options: alertChannels.map((c) => [c, c]), onChange: (value) => { draft.channel = value; } }),
      field({ label: 'Note', value: draft.note, onInput: (value) => { draft.note = value; } }),
      preview],
      actions: [button('Cancel', { variant: 'ghost', onClick: () => dialog.close() }),
        button('Arm time alert', { icon: 'clock', onClick: async (event) => {
          const value = new Date(draft.triggerTime).getTime();
          if (!Number.isFinite(value)) { toast('Pick the moment the alert should fire.', { tone: 'error' }); return; }
          if (value <= Date.now()) { toast('That moment has already passed.', { tone: 'error' }); return; }
          const buttonEl = event.currentTarget;
          buttonEl.disabled = true;
          try {
            await api.post('/api/alerts', { ...draft, kind: 'time', triggerTime: value });
            dialog.close();
            await loadAlerts();
            toast('Time alert armed on the phone', { tone: 'ok' });
          } catch (error) {
            buttonEl.disabled = false;
            toast(error.message, { tone: 'error', title: 'Rejected' });
          }
        } })] });
    alertDialog = dialog;
  }

  // A click anywhere that is not the menu closes it, and so does Escape.
  const onMenuDismiss = (event) => {
    if (objectMenu.hidden) return;
    if (objectMenu.contains(event.target)) return;
    closeObjectMenu();
  };
  document.addEventListener('pointerdown', onMenuDismiss, true);
  off.push(() => document.removeEventListener('pointerdown', onMenuDismiss, true));
  // Tapping inside the menu must not dismiss it. `objectMenu` is a child of
  // `chartRoot`, so this listener also saw the pointerdown of the very button the
  // user was aiming at: it emptied the menu before the browser could dispatch
  // `click`, which is why "New time alert" only closed the dropdown.
  chartRoot.addEventListener('pointerdown', (event) => {
    if (objectMenu.hidden || objectMenu.contains(event.target)) return;
    closeObjectMenu();
  });
  paneGrid.append(objectMenu);

  chart = createChart(chartRoot, {
    // The text-note editor floats over the whole pane grid, not one pane.
    overlayHost: paneGrid,
    onAlert: reviewAlert,
    onBoxAlert: (box, point) => openObjectMenu(box ? { ...box, kind: 'box' } : null, point),
    onLevel: (level, point) => openObjectMenu(level, point),
    onDrawingsChange: (list) => {
      mirrorDrawings(chart, snapshot.symbol, list, false);
      persistDrawings(list);
    },
    // A drag in progress repaints the siblings frame by frame, without touching
    // storage or the phone; only the committed sheet is persisted and synced.
    onDrawingsLive: (list) => mirrorDrawings(chart, snapshot.symbol, list, true),
    onToolChange: selectDrawingTool,
    onSelectionChange: (drawing, selection = [], reason = 'tap', anchor = null) => {
      selectedDrawing = drawing;
      if (drawing) selectedDrawingChart = chart;
      if (!drawing) { drawingMenu.style.display = 'none'; return; }
      // The menu is a deliberate-click affordance. A first draw, a drag or a
      // resize selects the tool but must not cover the candles mid-gesture;
      // only a tap (or reopening a tool that is already selected) shows it.
      if (reason !== 'tap') {
        if (drawingMenu.style.display !== 'none') drawingMenu.style.display = 'none';
        return;
      }
      buildDrawingMenu(drawing, selection);
      drawingMenu.style.display = 'flex';
      positionDrawingMenu(drawing, chartRoot, anchor);
      clampDmenu();
    },
    onHover: (hover) => {
      mirrorHover(chart, snapshot.symbol, hover);
      if (!hover?.candle) {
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
  // The journal's offscreen capture asks the live chart for exactly what the
  // web paints — one forced-ratio render of the main canvas, cursor hidden,
  // as a PNG data URL. The Kotlin side bridges to this at send time.
  window.yildirimJournalSnapshot = (scale = 2.5) => {
    try {
      return chart.exportImage(scale).then((blob) => new Promise((resolve) => {
        if (!blob) { resolve(null); return; }
        const reader = new FileReader();
        reader.onload = () => resolve(reader.result || null);
        reader.onerror = () => resolve(null);
        reader.readAsDataURL(blob);
      }));
    } catch { return Promise.resolve(null); }
  };
  // Pin floating buttons update when the active tool changes.
  const _originalSetTool = chart.setTool.bind(chart);
  chart.setTool = (id) => {
    _originalSetTool(id);
    updatePinnedTools();
  };
  updatePinnedTools();

  const initialDrawingStyle = chart.getDrawingStyle();
  drawingColor.value = initialDrawingStyle.color;
  if (![...drawingWidth.options].some(option => Number(option.value) === initialDrawingStyle.width)) {
    drawingWidth.appendChild(el('option', { value: String(initialDrawingStyle.width), text: `${initialDrawingStyle.width}px` }));
  }
  drawingWidth.value = String(initialDrawingStyle.width);

  render(chartCard,
    el('div', { class: 'chart-card__head' },
      el('div', { class: 'chart-head__market' },
        instrumentControl?.node || classicInstrumentControl,
        // Refresh lives beside the LIVE pill, not down in the toolbar: the
        // control that reloads the feed sits next to the feed's own status, in
        // Classic and in Bento (where the picker carries the pill and only the
        // button stays visible from this row).
        el('div', { class: 'chart-head__details' }, chartTicker,
          el('div', { class: 'chart-head__live' }, chartFeedStatus, chartActions)))),
    el('div', { class: 'chart-commandbar' },
      el('div', { class: 'chart-topbar' }, fullSymbolSlot, intervalRow, historyWrap),
      pinnedToolsDock,
      el('div', { class: 'chart-controls' },
        el('div', { class: 'chart-toolbar__tools', role: 'toolbar', 'aria-label': 'Chart actions' },
          settingsButton, indicatorButton, alertButton, historyButton, journalButton, layoutButton, saveLayoutButton, expandButton))),
    chartBody);
  render(container, chartCard);

  // ------------------------------------------------------------------ loading

  const chartLoadError = el('div', { class: 'chart-load-error', hidden: true, role: 'status' });
  chartRoot.append(chartLoadError);
  async function loadAll() {
    if (disposed) return;
    showPairsLoading();
    chartLoadError.hidden = true;
    chartBusy.style.display = 'flex';
    try {
      const [pairsPayload, chartPayload, skinsPayload, themesPayload, panesPayload] = await Promise.all([
        api.get('/api/markets/pairs'),
        api.get('/api/markets/chart').then((payload) => {
          if (disposed) return payload;
          chartBusy.style.display = 'none';
          intervals = payload.intervals || [];
          applyChart(payload);
          renderIntervals(); renderHead();
          return payload;
        }).catch((error) => {
          if (!disposed) {
            chartBusy.style.display = 'none';
            chartLoadError.hidden = false;
            render(chartLoadError, state({ title: 'Chart unavailable', text: error.message, tone: 'error' }),
              button('Retry chart', { variant: 'ghost', onClick: () => loadAll() }));
          }
          throw error;
        }),
        api.get('/api/markets/skins'),
        api.get('/api/markets/candle-themes'),
        api.get('/api/markets/panes').catch(() => {
          panesSupported = false;
          return null;
        }),
      ]);
      if (disposed) return;
      pairs = pairsPayload.pairs || [];
      hidden = pairs.filter((pair) => pair.hidden).map((pair) => pair.pair);
      pairs.forEach((pair) => {
        if (pair.price !== null && pair.price !== undefined) {
          quotes.set(pair.symbol, { price: pair.price, change: pair.change, display: pair.display });
        }
      });
      intervals = chartPayload.intervals || [];
      applyChart(chartPayload);
      applyPanes(panesPayload);
      if (!panesSupported) {
        layoutButton.disabled = true;
        layoutButton.title = 'Chart layout · needs a newer phone build';
        layoutButton.setAttribute('aria-label', 'Chart layout · needs a newer phone build');
      }
      skins = skinsPayload.skins || [];
      activeSkin = skinsPayload.active || 'steel';
      backgrounds = skinsPayload.backgrounds || [];
      activeBackground = skinsPayload.background || 'default';
      activeStyle = skinsPayload.style || null;
      if (skinsPayload.backgroundColor) customBackground = skinsPayload.backgroundColor;
      themes = themesPayload.themes || [];
      candleColors = {
        bull: chartPayload.candleColors?.bull || themesPayload.bull,
        bear: chartPayload.candleColors?.bear || themesPayload.bear,
      };
      candleAppearance = chartPayload.candleAppearance || themesPayload.appearance || {};
      paintChartStyle();
      renderPairs();
      renderIntervals();
      renderHead();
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

  function focusedSnapshot() {
    return focusedPane > 0 ? (paneCharts.get(focusedPane)?.snapshot || {}) : snapshot;
  }

  /**
   * The instrument families, in the order the watchlist itself is written.
   *
   * The catalog grew from 47 markets to ~100 when the replay catalog and the
   * live list were merged into one, and one flat `<select>` of a hundred rows is
   * a scroll hunt. Both pickers therefore group by the `kind` the phone sends:
   * a native `<optgroup>` here, a labelled section in the Bento sheet.
   */
  const INSTRUMENT_FAMILIES = ['metal', 'index', 'fx', 'energy', 'crypto'];
  const INSTRUMENT_FAMILY_LABELS = { metal: 'Metals', index: 'Indices', fx: 'Forex', energy: 'Energy', crypto: 'Crypto' };
  function instrumentFamilies(list) {
    const byKind = new Map();
    for (const pair of list) {
      const kind = String(pair?.kind || 'fx');
      if (!byKind.has(kind)) byKind.set(kind, []);
      byKind.get(kind).push(pair);
    }
    const rank = (kind) => { const at = INSTRUMENT_FAMILIES.indexOf(kind); return at < 0 ? INSTRUMENT_FAMILIES.length : at; };
    return [...byKind.entries()].sort((a, b) => rank(a[0]) - rank(b[0]));
  }

  function renderPairs() {
    const current = focusedSnapshot();
    const query = instrumentQuery.trim().toLowerCase();
    const matches = (pair) => !query
      || `${pair.pair || ''} ${pair.symbol || ''} ${pair.kind || ''}`.toLowerCase().includes(query);
    const matched = pairs.filter(matches);
    // A filter must never drop the instrument that is open: losing its option
    // would blank the control mid-search.
    const active = pairs.find((pair) => pair.symbol === current.symbol);
    const matching = active && !matched.some((pair) => pair.symbol === active.symbol)
      ? [active, ...matched] : matched;
    render(instrumentSelect,
      // A dead end is said, and the open instrument stays reachable either way.
      ...(matched.length ? [] : [el('option', { text: 'No matching instrument', disabled: true })]),
      ...instrumentFamilies(matching).map(([kind, group]) => el('optgroup',
        { label: INSTRUMENT_FAMILY_LABELS[kind] || kind },
        ...group.map((pair) => el('option', { value: pair.symbol, selected: pair.symbol === current.symbol, text: pair.pair })))));
    instrumentSelect.disabled = !matching.length;
    instrumentTrigger.textContent = chartCard.classList.contains('chart-card--full')
      ? bareCode(current.symbol || current.liveSymbol) || 'Select instrument'
      : active?.pair || current.symbol || 'Select instrument';
    render(instrumentOptions,
      ...(matched.length ? [] : [el('p', { class: 'hint', text: 'No matching instrument', role: 'status' })]),
      ...instrumentFamilies(matched).map(([kind, group]) => el('div', { class: 'chart-instrument__family', role: 'group', 'aria-label': INSTRUMENT_FAMILY_LABELS[kind] || kind },
        el('div', { class: 'chart-instrument__family-title', text: INSTRUMENT_FAMILY_LABELS[kind] || kind }),
        ...group.map(pair => el('button', { type: 'button', role: 'option', 'aria-selected': String(pair.symbol === current.symbol),
          class: 'chart-instrument__option', onClick: () => {
            instrumentPicker.open = false; clearInstrumentQuery(); renderPairs();
            instrumentTrigger.focus(); openChart({ symbol: pair.symbol });
          } }, el('span', { text: pair.pair }), el('small', { text: pair.symbol }))))));

    instrumentControl?.update({ pairs: matching, quotes, current, replay: replaying && focusedPane === 0 });
    fullSymbolButton.disabled = Boolean(instrumentControl?.node?.disabled);
  }

  function renderIntervals() {
    const current = focusedSnapshot();
    const key = JSON.stringify([current.interval, intervals, [...starredIntervals].sort()]);
    if (key !== renderedIntervalKey) {
      renderedIntervalKey = key;
      const activeEntry = intervals.find((entry) => entry.value === current.interval);
      const activeLabel = activeEntry ? activeEntry.label : current.interval;
      intervalButton.innerHTML = '';
      intervalButton.append(
        el('span', { class: 'chart-interval-select__label', text: activeLabel }),
        el('span', { class: 'chart-interval-select__arrow', text: '▼' }),
      );
      // The current interval is always shown in the dropdown. Only favorites
      // belong in the quick rail, including when a non-favorite is selected.
      const quick = intervals.filter((entry) => starredIntervals.has(entry.value));
      clear(quickIntervals);
      quick.forEach((entry) => {
        const active = entry.value === current.interval;
        quickIntervals.appendChild(el('button', {
          class: `chart-interval-quick__item${active ? ' is-active' : ''}`,
          type: 'button',
          'aria-pressed': String(active),
          title: `Show ${entry.label}`,
          onClick: () => openChart(null, entry.value),
          text: entry.label,
        }));
      });
    }
    // Do not rebuild or auto-scroll the rail on every incoming price tick.
    renderStatus();
  }

  /**
   * Which family a timeframe belongs to, for the grouped list.
   *
   * The panel is read the way a trader thinks about time: seconds, minutes,
   * hours, days. One alphabetical column of fifteen codes made `45M` sit next to
   * `4H` with nothing to say they are different magnitudes.
   */
  const intervalFamily = (entry) => {
    const value = String(entry.value || '');
    const label = String(entry.label || value).toLowerCase();
    if (/^\d+$/.test(value) && Number(value) <= 3 && label.includes('s') && !label.includes('m')) return 'Seconds';
    if (/s$/i.test(value) || /second/.test(label)) return 'Seconds';
    if (value === '1D' || /day/.test(label)) return 'Days';
    if (/^\d+h$/i.test(value) || /hour/.test(label) || /^\dH$/i.test(value)) return 'Hours';
    return 'Minutes';
  };
  const INTERVAL_FAMILY_ORDER = ['Seconds', 'Minutes', 'Hours', 'Days'];
  function sortIntervalItems(container) {
    if (!container) return;
    const rows = [...container.querySelectorAll('.chart-interval-item')];
    rows.sort((a, b) => Number(starredIntervals.has(b.dataset.interval)) - Number(starredIntervals.has(a.dataset.interval))
      || Number(a.dataset.order) - Number(b.dataset.order));
    rows.forEach((row) => container.appendChild(row));
  }
  function sortIntervalFamilies(container) {
    if (!container) return;
    const sections = [...container.children].filter((child) => child.classList.contains('chart-interval-family'));
    const hasStarred = (section) => [...section.querySelectorAll('.chart-interval-item')]
      .some((item) => starredIntervals.has(item.dataset.interval));
    sections.sort((a, b) => Number(hasStarred(b)) - Number(hasStarred(a))
      || Number(a.dataset.order) - Number(b.dataset.order));
    sections.forEach((section) => container.appendChild(section));
  }

  /** The star, as a real glyph so the fill can animate. */
  const starGlyph = (starred) => {
    const node = el('span', {
      class: `chart-interval-item__star-glyph${starred ? ' is-on' : ''}`,
      'aria-hidden': 'true',
    });
    // Classic draws the bare star; the Bento flower badge is Bento-only.
    const svg = document.createElementNS('http://www.w3.org/2000/svg', 'svg');
    svg.setAttribute('viewBox', '0 0 24 24');
    svg.setAttribute('width', '17');
    svg.setAttribute('height', '17');
    svg.setAttribute('fill', 'none');
    svg.setAttribute('stroke', 'currentColor');
    svg.setAttribute('stroke-width', '1.3');
    svg.setAttribute('stroke-linejoin', 'round');
    const path = document.createElementNS('http://www.w3.org/2000/svg', 'path');
    path.setAttribute('d', 'M12 2.6l2.9 5.9 6.5.9-4.7 4.6 1.1 6.5L12 17.4 6.2 20.5l1.1-6.5L2.6 9.4l6.5-.9z');
    svg.appendChild(path);
    node.append(svg);
    return node;
  };

  function openIntervalList() {
    const current = focusedSnapshot();
    if (intervalDropdown) return;
    const families = new Map();
    // Keep the seconds/minutes/hours/days groups, but raise groups with a saved
    // favorite and put that favorite first within its family.
    const orderedIntervals = intervals.slice().sort((a, b) =>
      Number(starredIntervals.has(b.value)) - Number(starredIntervals.has(a.value)));
    orderedIntervals.forEach((entry) => {
      const family = intervalFamily(entry);
      if (!families.has(family)) families.set(family, []);
      families.get(family).push(entry);
    });
    const familyOrder = INTERVAL_FAMILY_ORDER
      .filter((family) => families.has(family))
      .sort((a, b) => Number(families.get(b).some((entry) => starredIntervals.has(entry.value)))
        - Number(families.get(a).some((entry) => starredIntervals.has(entry.value)))
        || INTERVAL_FAMILY_ORDER.indexOf(a) - INTERVAL_FAMILY_ORDER.indexOf(b));
    const sections = familyOrder
      .map((family) => el('section', { class: 'chart-interval-family', dataset: { order: String(INTERVAL_FAMILY_ORDER.indexOf(family)) } },
        el('div', { class: 'chart-interval-family__label' }, themedIcon('clock', 15),
          el('span', { text: family.toUpperCase() })),
        el('div', { class: 'chart-interval-family__items' },
          ...families.get(family).map((entry) => {
            const starred = starredIntervals.has(entry.value);
            const active = entry.value === current.interval;
            const star = el('button', {
              class: `chart-interval-item__star${starred ? ' is-on' : ''}`,
              type: 'button',
              'aria-pressed': String(starred),
              'aria-label': starred ? `Remove ${entry.label} from favourites` : `Add ${entry.label} to favourites`,
              title: starred ? 'Unstar timeframe' : 'Star timeframe',
              onClick: (event) => {
                event.stopPropagation();
                const next = !starredIntervals.has(entry.value);
                if (next) starredIntervals.add(entry.value); else starredIntervals.delete(entry.value);
                try { localStorage.setItem(STARRED_INTERVALS_KEY, JSON.stringify([...starredIntervals])); } catch { /* private mode */ }
                const glyph = star.querySelector('.chart-interval-item__star-glyph');
                glyph?.classList.remove('is-pop', 'is-off');
                if (glyph) {
                  glyph.classList.toggle('is-on', next);
                  // Restart the pop without destroying the focused button or scroll position.
                  void glyph.offsetWidth;
                  glyph.classList.add(next ? 'is-pop' : 'is-off');
                }
                star.setAttribute('aria-pressed', String(next));
                star.setAttribute('aria-label', `${next ? 'Remove' : 'Add'} ${entry.label} ${next ? 'from' : 'to'} favourites`);
                star.title = next ? 'Unstar timeframe' : 'Star timeframe';
                star.classList.toggle('is-on', next);
                sortIntervalItems(star.closest('.chart-interval-family__items'));
                sortIntervalFamilies(star.closest('.chart-interval-list'));
                renderIntervals();
              },
            }, starGlyph(starred));
            return el('div', {
              class: `chart-interval-item${active ? ' chart-interval-item--active' : ''}`,
              dataset: { interval: String(entry.value), order: String(intervals.indexOf(entry)) },
              role: 'presentation',
            },
            el('button', {
              class: 'chart-interval-item__pick', type: 'button',
              'aria-current': active ? 'true' : 'false',
              onClick: () => {
                openChart(null, entry.value);
                intervalDropdown?.close();
                intervalDropdown = null;
              },
            }, el('span', { class: 'chart-interval-item__label', text: entry.label })), star);
          }))));
    intervalDropdown = modal({
      title: 'Timeframe',
      body: el('div', { class: 'chart-interval-list' }, ...sections),
      onClose: () => { intervalDropdown = null; },
    });
  }

  /** Explain the feed state beside the selected instrument, not in the middle of the header. */
  function renderStatus(message = '') {
    const current = focusedSnapshot();
    const status = current.status || '';
    const live = /^live\b/i.test(status) && !current.loading && !current.failed;
    const state = message || current.failed ? 'warn' : live ? 'live' : current.loading ? 'loading' : current.candles?.length ? 'cached' : 'idle';
    chartFeedDot.dataset.state = state;
    chartFeedLabel.textContent = message ? 'Issue' : { warn: 'Feed issue', live: 'Live', loading: 'Updating', cached: 'Cached', idle: 'Waiting' }[state];
    chartFeedStatus.title = message || status || 'Waiting for chart data';
  }

  function renderChartActions() {
    // The chart head keeps no reload button, on the web or the phone: the feed
    // lamp beside it already names the feed's state, candles re-fetch on every
    // instrument, timeframe and replay change, and a manual reload only invited
    // a tap that threw the tape away. The slot stays so the head's layout and
    // the guards' anchor keep their shape.
    clear(chartActions);
  }

  // ------------------------------------------------------------------- header

  function renderHead() {
    const current = focusedSnapshot();
    const symbolName = bareCode(current.symbol || current.liveSymbol);
    chartTicker.textContent = t(current.symbol || 'no instrument');
    fullSymbolName.textContent = symbolName || 'Select symbol';
    fullSymbolButton.setAttribute('aria-label', symbolName ? `Select symbol · ${symbolName}` : 'Select chart symbol');
    instrumentControl?.update({ pairs, quotes, current, replay: replaying && focusedPane === 0 });
    fullSymbolButton.disabled = Boolean(instrumentControl?.node?.disabled);
    const armed = alertLevels.filter((level) => level.enabled && level.symbol === snapshot.symbol).length;
    alertBadge.hidden = armed === 0;
    alertBadge.textContent = t(String(armed));
    alertButton.title = armed
      ? `Alert · ${armed} armed alert${armed === 1 ? '' : 's'} on ${snapshot.symbol || 'this instrument'}`
      : 'Alert';
    alertButton.setAttribute('aria-label', alertButton.title);
  }

  function toggleFullChart(force) {
    const active = typeof force === 'boolean' ? force : !chartCard.classList.contains('chart-card--full');
    chartCard.classList.toggle('chart-card--full', active);
    document.body.classList.toggle('is-chart-full', active);
    document.documentElement.classList.toggle('is-chart-full', active);
    if (!instrumentControl) {
      if (active) {
        instrumentPicker.open = false;
        fullSymbolSlot.append(instrumentPicker);
      } else {
        instrumentPicker.open = false;
        classicInstrumentHolder.append(instrumentPicker);
      }
    }
    renderPairs();
    renderHead();
    expandButton.setAttribute('aria-pressed', String(active));
    expandButton.title = active ? 'Leave full screen' : 'Full screen chart';
    expandButton.setAttribute('aria-label', expandButton.title);
    window.requestAnimationFrame(() => chart.redraw());
    const root = document.documentElement;
    if (active && root.requestFullscreen && !document.fullscreenElement) {
      root.requestFullscreen().catch(() => {});
    } else if (!active && document.fullscreenElement && document.exitFullscreen) {
      document.exitFullscreen().catch(() => {});
    }
  }

  function renderDrawings(drawings) {
    const key = drawingStorageKey();
    const local = readLocalDrawings();
    rememberSynced(key, drawings);
    let savedPending = false;
    try { savedPending = localStorage.getItem(`${key}.pending`) === '1'; } catch { /* private mode */ }
    let pending = pendingDrawings.get(key) || (savedPending ? local : null);
    // Legacy interval queues may only contain one timeframe's copy. Reconcile
    // them once against the phone before retrying a whole-list PUT, retaining
    // independent server additions and respecting locally deleted synced IDs.
    if (savedPending && !pendingDrawings.has(key)) {
      try {
        const marker = localStorage.getItem(`${key}.migrationDeleted`);
        if (marker !== null) {
          const deleted = new Set(JSON.parse(marker));
          const ids = new Set(local.map((d) => String(d.id)));
          pending = [...local, ...drawings.filter((d) => !deleted.has(String(d.id)) && !ids.has(String(d.id)))];
          localStorage.removeItem(`${key}.migrationDeleted`);
        }
      } catch { /* private mode */ }
    }
    const sheet = pending || mergeDrawings(drawings, local);
    if (paneLayout.count > 1) applySymbolDrawings(snapshot.symbol, sheet);
    else chart.setDrawings(sheet);
    // Retry an interrupted/failed write after the dashboard is reopened.
    if (savedPending && !pendingDrawings.has(key)) persistDrawings(pending || local);
  }

  async function refreshDrawings() {
    const symbol = canonicalDrawingSymbol(snapshot.liveSymbol || snapshot.symbol);
    const interval = snapshot.interval;
    const key = drawingStorageKey();
    const version = ++drawingFetchVersion;
    if (!symbol || !interval || pendingDrawings.has(key)) return;
    try {
      const result = await api.get(`/api/markets/drawings${query({ symbol, interval })}`);
      if (!disposed && version === drawingFetchVersion && drawingStorageKey() === key && !pendingDrawings.has(key) && Array.isArray(result.drawings)) {
        renderDrawings(result.drawings);
      }
    } catch { /* the next settings event or chart reload will retry */ }
  }

  function renderAppearance() {
    render(appearanceRoot,
      sectionLabel('', 'Chart skin'),
      el('div', { class: 'row row--wrap' }, skins.map((skin) => chip(skin.label, {
        active: skin.id === activeSkin,
        onClick: () => applySkin(skin),
      }))),
      sectionLabel('', 'Chart background'),
      el('div', { class: 'row row--wrap', role: 'group', 'aria-label': 'Chart background' }, [
        ...backgrounds.map((option) => {
          const active = option.id === activeBackground;
          const shown = option.color || activeStyle?.background || '#101010';
          return el('button', {
            class: `chip chip--button${active ? ' chip--active' : ''}`,
            type: 'button',
            'aria-pressed': String(active),
            title: option.label,
            onClick: () => applyBackground({ id: option.id }),
          },
          el('span', { style: { width: '14px', height: '14px', borderRadius: '3px', background: shown, border: '1px solid rgba(128,128,128,.6)' } }),
          el('span', { text: option.label }));
        }),
        el('div', { class: `chip chip--button${activeBackground === 'custom' ? ' chip--active' : ''}`, title: 'Pick any colour' },
          el('span', { text: 'Custom' }),
          chartColorPicker('Custom chart background', /^#[0-9a-f]{6}$/i.test(customBackground) ? customBackground : '#101010',
            color => applyBackground({ color }))),
      ]),
      sectionLabel('', 'Candles'),
      el('div', { class: 'candle-settings' },
        el('label', { class: 'candle-settings__previous' },
          el('input', { type: 'checkbox', checked: Boolean(candleAppearance.previousClose),
            onChange: event => updateCandles({ previousClose: event.target.checked }) }),
          el('span', { text: 'Color bars based on previous close' })),
        ...[['Body', 'showBody', 'bodyUp', 'bodyDown'], ['Borders', 'showBorder', 'borderUp', 'borderDown'], ['Wick', 'showWick', 'wickUp', 'wickDown']].map(([label, show, up, down]) =>
          el('div', { class: 'candle-settings__row' },
            el('label', { class: 'candle-settings__toggle' },
              el('input', { type: 'checkbox', checked: candleAppearance[show] !== false,
                onChange: event => updateCandles({ [show]: event.target.checked }) }), el('span', { text: label })),
            ...[[up, 'up'], [down, 'down']].map(([key, direction]) => el('div', { class: 'candle-settings__swatch' },
              chartColorPicker(`${label} ${direction}`, candleAppearance[key] || (direction === 'up' ? candleColors.bull : candleColors.bear) || '#000000',
                color => updateCandles({ [key]: color })))))),
      ),
      sectionLabel('', 'Candle presets'),
      el('div', { class: 'row row--wrap' }, themes.map((theme) => {
        const preset = theme.appearance || { bodyUp: theme.bull, bodyDown: theme.bear, borderUp: theme.bull, borderDown: theme.bear, wickUp: theme.bull, wickDown: theme.bear };
        const active = ['bodyUp', 'bodyDown', 'borderUp', 'borderDown', 'wickUp', 'wickDown']
          .every(key => (candleAppearance[key] || (key.endsWith('Up') ? candleColors.bull : candleColors.bear))?.toLowerCase() === preset[key]?.toLowerCase());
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
      el('div', { class: 'hint hint--dim' },
        'A skin also sets its own candle pair, exactly like picking it on the phone. ',
        'The background is separate: grid, scale text and labels follow its brightness.'));
  }

  // ------------------------------------------------------------------- actions

  // ------------------------------------------------------------- indicator paint
  //
  // The canvas never invents an indicator: every run below is the phone's own
  // interpreter over the candles it already loaded, so an order-block box here
  // is the same box the app draws.

  function scheduleInsights(delay = 900) {
    if (disposed || insightTimer) return;
    insightTimer = window.setTimeout(() => {
      insightTimer = 0;
      if (insightLoading) { insightPending = true; return; }
      loadInsights();
    }, delay);
  }

  function showIndicatorIssues(issues) {
    indicatorIssue.hidden = issues.length === 0;
    indicatorIssueText.textContent = issues.slice(0, 2).join(' · ') + (issues.length > 2 ? ` · +${issues.length - 2} more` : '');
  }

  function paintIndicatorResults(target, results, pane = snapshot, paneIndex = 0) {
    const merged = { boxes: [], hlines: [], lines: [], plots: [], labels: [], bgcolors: [], tables: [] };
    const hidden = hiddenFor(pane, paneIndex);
    const expandedSet = expandedByPane.get(paneIndex) ?? new Set();
    for (const { item, result } of results) {
      if (!result || result.overlay === false || hidden.has(item.id)) continue;
      for (const key of Object.keys(merged).filter(key => key !== 'tables')) merged[key].push(...(result[key] || []));
      if (result.table) {
        const isOrderBlock = (result.table.cells || []).some(cell => /^(LEGS|ORDER BLOCKS\s*\()/i.test(cell.text || ''));
        if (!isOrderBlock || expandedSet.has(item.id)) merged.tables.push(result.table);
      }
    }
    target.setInsights(merged);
  }

  function repaintIndicatorResults() {
    paintIndicatorResults(chart, primaryIndicatorResults, snapshot, 0);
    for (const [paneIndex, entry] of paneCharts.entries()) {
      paintIndicatorResults(entry.chart, entry.indicatorResults || [], entry.snapshot, paneIndex);
    }
  }

  /**
   * The overlay list, one per chart.
   *
   * Each pane draws its own instrument, so each pane carries its own list: the
   * eye hides an overlay on *that* chart only, and the choice is written to the
   * phone so it survives a tab switch.
   */
  function renderIndicatorList() {
    const targets = [
      { index: 0, list: indicatorList, pane: snapshot, results: primaryIndicatorResults },
      ...[...paneCharts.entries()].map(([paneIndex, entry]) => ({
        index: paneIndex, list: entry.indicatorList, pane: entry.snapshot, results: entry.indicatorResults || [],
      })),
    ];
    for (const target of targets) {
      const { index, list, pane, results } = target;
      const hidden = hiddenFor(pane, index);
      const items = activeByPane.get(index) ?? activeIndicators;
      const expandedSet = expandedByPane.get(index) ?? new Set();
      const isOpen = indicatorListOpenByPane.get(index) ?? false;
      list.classList.toggle('is-collapsed', !items.length || !isOpen);
      if (!items.length) {
        list.hidden = !pane?.symbol;
        render(list, el('button', { type: 'button', class: 'chart-active-indicators__toggle',
          'aria-label': `Add indicators to pane ${index + 1}`, onClick: () => openIndicatorDialog(index) },
          icon('indicators', 14), el('span', { text: 'Indicators +' })));
        continue;
      }
      list.hidden = false;
      const toggle = el('button', { type: 'button', class: 'chart-active-indicators__toggle',
        'aria-expanded': String(isOpen), 'aria-label': isOpen ? 'Collapse indicators' : 'Expand indicators',
        onClick: () => { indicatorListOpenByPane.set(index, !isOpen); renderIndicatorList(); } },
        icon('indicators', 14), el('span', { text: 'Indicators' }),
        el('span', { class: 'chart-active-indicators__count', text: String(items.length) }),
        el('span', { class: `chart-active-indicators__chevron${isOpen ? ' is-open' : ''}` }, icon('chevron', 13)));
      const rows = isOpen ? items.map(item => {
        const visible = !hidden.has(item.id);
        const hasDashboard = results.some(row => row.item.id === item.id
          && (row.result?.table?.cells || []).some(cell => /^(LEGS|ORDER BLOCKS\s*\()/i.test(cell.text || '')));
        return el('div', { class: `chart-active-indicators__row${visible ? '' : ' is-hidden'}` },
          el('span', { class: 'chart-active-indicators__name', title: item.title || 'Indicator', text: item.title || 'Indicator' }),
          el('button', { type: 'button', 'aria-label': `${visible ? 'Hide' : 'Show'} ${item.title || 'indicator'}`,
            class: 'chart-active-indicators__action', title: `${visible ? 'Hide' : 'Show'} ${item.title || 'indicator'}`,
            'aria-pressed': String(visible), onClick: () => toggleIndicator(pane, item, visible, index) },
            icon(visible ? 'eye' : 'eyeOff', 15)),
          el('button', { type: 'button', class: 'chart-active-indicators__action', title: 'Indicator settings', 'aria-label': `Settings for ${item.title || 'indicator'}`, onClick: () => openIndicatorSettings(item, pane, index) }, icon('sliders', 15)),
          hasDashboard ? el('button', { type: 'button', class: 'chart-active-indicators__action chart-active-indicators__table',
            'aria-expanded': String(expandedSet.has(item.id)),
            'aria-label': `${expandedSet.has(item.id) ? 'Collapse' : 'Show'} table for ${item.title || 'indicator'}`,
            title: `${expandedSet.has(item.id) ? 'Collapse' : 'Show'} table`, onClick: () => {
              const set = expandedByPane.get(index) ?? new Set();
              if (set.has(item.id)) set.delete(item.id); else set.add(item.id);
              expandedByPane.set(index, set);
              // Expansion must also request the script's detailed rows; merely
              // showing the already-collapsed table leaves the OB section empty.
              insightGeneration += 1;
              repaintIndicatorResults(); renderIndicatorList(); scheduleInsights(0);
            } }, icon('grid', 15)) : null);
      }) : [];
      render(list, toggle, rows.length ? el('div', { class: 'chart-active-indicators__rows' }, ...rows) : null);
    }
  }

  /**
   * Hide or show one overlay on one chart, then tell the phone. Painting happens
   * straight away so the eye feels immediate; the write is what makes the choice
   * survive leaving the tab, and it is the same store the phone's own list uses.
   */
  async function toggleIndicator(pane, item, hidden, index) {
    setHiddenFor(pane, item.id, hidden, index);
    repaintIndicatorResults();
    renderIndicatorList();
    if (!pane?.symbol || !pane?.interval) return;
    try {
      await api.put(`/api/indicators/chart/${encodeURIComponent(item.id)}/hidden`, {
        symbol: pane.liveSymbol || pane.symbol, interval: pane.interval, hidden,
      });
    } catch (error) {
      // Put the eye back: an unsaved hide would silently return on the next load.
      setHiddenFor(pane, item.id, !hidden, index);
      repaintIndicatorResults();
      renderIndicatorList();
      toast(error.message, { tone: 'error', title: 'Indicators' });
    }
  }

  /** Phone's AttachedRow twin: edit the stored input.* values for this chart indicator. */
  async function openIndicatorSettings(item, pane, paneIndex = 0) {
    let full = item;
    try { full = await api.get(`/api/indicators/chart/${encodeURIComponent(item.id)}`); } catch (e) { toast(e.message, { tone: 'error', title: 'Could not load indicator' }); return; }
    const draft = { settings: { ...(full.settings || {}) } };
    let specs = Array.isArray(full.inputs) ? full.inputs : [];
    const inputsRoot = el('div', { class: 'stack indicator-settings__groups' });
    const loading = mono('Reading the script inputs…');
    const paintInputs = () => {
      if (!specs.length) {
        const keys = Object.keys(draft.settings);
        render(inputsRoot, keys.length
          ? el('div', { class: 'grid grid--2' }, keys.map((key) => field({ label: key, value: String(draft.settings[key] ?? ''), onInput: (next) => { draft.settings[key] = next; } })))
          : el('p', { class: 'hint hint--dim', text: 'This indicator has no adjustable settings.' }));
        return;
      }
      const groups = new Map();
      specs.forEach((spec) => { const k = spec.group || 'Inputs'; if (!groups.has(k)) groups.set(k, []); groups.get(k).push(spec); });
      const declared = new Set(specs.map((spec) => spec.id));
      const extra = Object.keys(draft.settings).filter((key) => !declared.has(key));
      render(inputsRoot, [...groups.entries()].map(([group, entries]) => el('section', { class: 'indicator-settings__group' },
        el('div', { class: 'indicator-settings__group-label', text: indicatorInputName(group) }),
        el('div', { class: 'indicator-settings__grid' }, entries.map((spec) => inputControl(spec))))),
      extra.length ? el('section', { class: 'indicator-settings__group' },
        el('div', { class: 'indicator-settings__group-label', text: 'Other saved settings' }),
        el('div', { class: 'indicator-settings__grid' }, extra.map((key) => field({ label: key,
          value: String(draft.settings[key] ?? ''), onInput: (next) => { draft.settings[key] = next; } })))) : null);
    };
    const inputControl = (spec) => {
      const value = draft.settings[spec.id] ?? spec.default ?? '';
      const commit = (next) => { draft.settings[spec.id] = String(next); paintInputs(); };
      const label = el('div', { class: 'indicator-settings__label' }, el('span', { text: indicatorInputName(spec.title || spec.id) }), indicatorInputHelp(spec) ? el('button', { type: 'button', class: 'indicator-settings__help', title: indicatorInputHelp(spec), 'aria-label': `About ${indicatorInputName(spec.title || spec.id)}`, 'data-tip': indicatorInputHelp(spec) }, '?') : null);
      const kind = String(spec.kind || '').toUpperCase();
      if (kind === 'BOOL') {
        const on = String(value).toLowerCase() === 'true';
        return el('div', { class: 'indicator-settings__row' }, label, el('button', { class: `indicator-switch${on ? ' is-on' : ''}`, type: 'button', role: 'switch', 'aria-checked': String(on), 'aria-label': spec.title || spec.id, onClick: () => commit(on ? 'false' : 'true') }, el('i')));
      }
      if (kind === 'COLOR') {
        return el('div', { class: 'indicator-settings__row' }, label, el('div', { class: 'indicator-settings__colors' }, (spec.options || []).length
          ? spec.options.map((hex) => el('button', { class: `indicator-swatch${String(value).toLowerCase() === String(hex).toLowerCase() ? ' is-on' : ''}`, type: 'button', title: hex, 'aria-label': hex, style: { background: hex }, onClick: () => commit(hex) }))
          : [chartColorPicker(spec.title || spec.id, /^#[0-9a-f]{6}$/i.test(String(value)) ? String(value) : '#2962ff', color => commit(color))]));
      }
      if (kind === 'TIMEFRAME') {
        return el('div', { class: 'indicator-settings__row' }, label, el('div', { class: 'indicator-settings__chips' }, ['1','5','15','60','240','1D','1W'].map((tf) => el('button', { class: `indicator-chip${String(value) === tf ? ' is-on' : ''}`, type: 'button', text: tf, 'aria-pressed': String(String(value)===tf), onClick: () => commit(tf) }))));
      }
      if ((spec.options || []).length) {
        return el('div', { class: 'indicator-settings__row' }, label, el('div', { class: 'indicator-settings__chips' }, spec.options.map((option) => el('button', { class: `indicator-chip${String(value)===String(option) ? ' is-on' : ''}`, type: 'button', text: String(option), 'aria-pressed': String(String(value)===String(option)), onClick: () => commit(option) }))));
      }
      const numeric = kind === 'INT' || kind === 'FLOAT';
      return el('div', { class: 'indicator-settings__row' }, label, el('input', { class: 'indicator-settings__input', type: numeric ? 'number' : 'text', value: String(value), step: numeric ? String(spec.step ?? (kind==='INT'?1:0.1)) : null, 'aria-label': spec.title || spec.id, onInput: (e) => { draft.settings[spec.id] = e.target.value; } }));
    };
    paintInputs();
    const dialog = modal({ title: full.title || 'Indicator settings', rune: '◐', body: el('div', { class: 'stack indicator-settings' }, sectionLabel('', `${full.symbol || pane?.symbol || snapshot.symbol || ''} · all timeframes`), loading, inputsRoot), actions: [button('Cancel', { variant: 'quiet', onClick: () => dialog.close() }), button('Save', { icon: 'check', onClick: async (e) => { const buttonEl = e.currentTarget; buttonEl.disabled = true; try { await api.put(`/api/indicators/chart/${encodeURIComponent(item.id)}`, { settings: draft.settings }); dialog.close(); toast('Settings saved', { tone: 'ok' }); scheduleInsights(0); } catch (err) { toast(err.message, { tone: 'error' }); buttonEl.disabled = false; } } })] });
    try {
      const probe = await api.post('/api/indicators/run', { attachmentId: item.id, symbol: full.symbol || pane?.symbol || snapshot.symbol, interval: pane?.interval || snapshot.interval, paneIndex, settings: draft.settings });
      const combined = [...new Map([...specs, ...(probe.inputs || [])].map((spec) => [spec.id, spec])).values()];
      const changed = JSON.stringify(combined) !== JSON.stringify(specs);
      specs = combined;
      loading.remove();
      // Keep the caret and draft intact if the user started typing before the
      // run finished. Add any newly discovered controls once focus leaves.
      if (changed && inputsRoot.contains(document.activeElement)) {
        const onBlur = () => queueMicrotask(() => {
          if (!inputsRoot.isConnected || !inputsRoot.contains(document.activeElement)) {
            inputsRoot.removeEventListener('focusout', onBlur);
            if (inputsRoot.isConnected) paintInputs();
          }
        });
        inputsRoot.addEventListener('focusout', onBlur);
      } else if (changed && inputsRoot.isConnected) paintInputs();
    } catch {
      loading.textContent = specs.length ? 'Using declarations saved with this study.' : 'No live inputs available; saved values remain editable.';
    }
  }

  async function loadInsights() {
    // Per-pane insights: each pane fetches its own attached list so multi-chart
    // panes are fully independent (adding an indicator to pane 0 must not appear
    // in pane 1, and expanding one list must not expand all).
    const allPanes = [{ index: 0, chart, snapshot }, ...[...paneCharts.entries()].map(([paneIndex, entry]) => ({ index: paneIndex, chart: entry.chart, snapshot: entry.replaySnapshot || entry.snapshot, entry }))].filter(t => t.snapshot?.symbol && t.snapshot?.interval && (t.snapshot.candles || []).length);
    if (!allPanes.length) { chart.setInsights(null); showIndicatorIssues([]); return; }
    const version = ++insightGeneration;
    insightLoading = true;
    try {
      // Fetch attached lists per pane (could be same symbol, but each pane keeps its own copy)
      for (const paneTarget of allPanes) {
        const { index, snapshot: paneSnap } = paneTarget;
        try {
          const payload = await api.get(`/api/indicators/chart${query({ symbol: paneSnap.liveSymbol || paneSnap.symbol, interval: paneSnap.interval, paneIndex: index })}`);
          if (disposed || version !== insightGeneration) return;
          const attached = (payload.attached || []).filter(item => item.visible !== false);
          activeByPane.set(index, attached);
          if (index === 0) activeIndicators = attached;
          if (Array.isArray(payload.hidden)) {
            const key = scopeKey(paneSnap, index);
            if (payload.hidden.length) hiddenByScope.set(key, new Set(payload.hidden));
            else hiddenByScope.delete(key);
          }
        } catch { activeByPane.set(index, []); }
      }
      renderIndicatorList();
      const issues = [];
      for (const target of allPanes) {
        const pane = target.snapshot;
        const items = activeByPane.get(target.index) || [];
        const results = [];
        const expandedSet = expandedByPane.get(target.index) ?? new Set();
        for (const item of items) {
          const settings = { ...(item.settings || {}) };
          const dashboardInput = dashboardInputs.get(item.id);
          if (dashboardInput && expandedSet.has(item.id)) settings[dashboardInput] = 'true';
          const body = { attachmentId: item.id, symbol: pane.symbol, interval: pane.interval, settings };
          if (pane.replay) { body.replay = true; body.candles = (pane.candles || []).slice(-10000); }
          if (target.index) body.paneIndex = target.index;
          try {
            const answer = await api.post('/api/indicators/run', body);
            if (disposed || version !== insightGeneration) return;
            const dashInput = (answer?.inputs || []).find(input => input.title === 'Show Order Blocks Table' && input.kind === 'BOOL');
            if (dashInput?.id) dashboardInputs.set(item.id, dashInput.id);
            if (answer?.error) {
              const error = answer.error;
              const location = error.line > 0 ? ` (line ${error.line}${error.column > 0 ? `:${error.column}` : ''})` : '';
              issues.push(`${item.title || 'Indicator'}${location}: ${String(error.message || 'Run failed').slice(0, 200)}`);
            } else if (!answer?.result) issues.push(`${item.title || 'Indicator'}: No result returned`);
            else {
              results.push({ item, result: answer.result });
              for (const warning of answer.result.warnings || []) if (warning.startsWith('Order Blocks:')) issues.push(warning);
            }
          } catch (error) {
            if (disposed || version !== insightGeneration) return;
            issues.push(`${item.title || 'Indicator'}: ${String(error.message || 'Run failed').slice(0, 200)}`);
          }
        }
        const current = target.entry ? (target.entry.replaySnapshot || target.entry.snapshot) : snapshot;
        if (Boolean(current.replay) !== Boolean(pane.replay) || (pane.replay && current !== pane)) { insightPending = true; continue; }
        if (target.entry) target.entry.indicatorResults = results; else primaryIndicatorResults = results;
        paintIndicatorResults(target.chart, results, pane, target.index);
      }
      showIndicatorIssues(issues);
      renderIndicatorList();
    } catch (error) {
      if (!disposed && version === insightGeneration) {
        chart.setInsights(null);
        showIndicatorIssues([`Indicators: ${String(error.message || 'Could not load indicators').slice(0, 200)}`]);
      }
    } finally {
      insightLoading = false;
      if (insightPending) { insightPending = false; scheduleInsights(150); }
    }
  }

  // -------------------------------------------------------------- split view

  function paneLabelText(pane, index) {
    // The bare instrument, never the feed's broker prefix: a pane fed by a
    // second provider must not advertise another broker's name over the same
    // instrument the shared chart shows.
    return pane?.symbol ? `${bareCode(pane.symbol)} \u00b7 ${pane.interval}` : `Pane ${index + 1} \u00b7 empty`;
  }

  // Keep the provider-qualified symbol for API/drawing identity while painting
  // only its bare code in the canvas legend. Apply this to the shared chart too;
  // a provider-qualified feed symbol is not useful as visible chart chrome.
  function chartSnapshotForPane(pane) {
    return pane ? { ...pane, displaySymbol: pane.symbol ? bareCode(pane.symbol) : '' } : pane;
  }

  /** The bare code of a symbol (`OANDA:XAUUSD` -> `XAUUSD`). */
  const bareCode = (symbol) => String(symbol || '').split(':').pop().replace(/^(?:HISTDATA|DUKASCOPY):/i, '').toUpperCase();

  /** True when this pane shows the instrument the replay is revealing. */
  function paneFollowsReplay(pane) {
    if (!replaying || !replayCode) return false;
    const code = bareCode(pane?.symbol || snapshot.liveSymbol || snapshot.symbol);
    return !code || code === replayCode;
  }

  /**
   * Extra panes follow the replay.
   *
   * Split view is several timeframes of one instrument, so the panes have to show
   * the moment the replay is revealing — the replay's own tape aggregated to their
   * own interval, ending at the revealed bar. They used to keep the live feed,
   * which made a split chart with a replay read as one chart from 2009 and three
   * from today, and a pane that had not loaded yet sat on "Requesting candles…"
   * while the replay ran right next to it.
   *
   * The pane keeps its own symbol and interval: drawings are stored per
   * `symbol|interval`, and the label says REPLAY so the cell is never confused
   * with a live chart. The candles come from the replay's host, the same
   * `candlesAt` the journal's timeframe capture uses.
   */
  /**
   * One shared window per reveal, not one aggregation per pane.
   *
   * Every following pane used to await `candlesAt` on its own and then repaint
   * only when the previous pane's promise resolved, so a four-pane split ran the
   * whole revealed tape through the aggregator four times per tick and painted
   * the cells one after another — that is the slowness the user sees as the
   * replay dragging in multi-chart. One pass per timeframe now feeds every pane
   * that shares it, the panes repaint together, and paints that arrive while one
   * is still in flight collapse into a single follow-up.
   */
  let replayPaintInFlight = false;
  let replayPaintQueued = false;

  async function paintReplayPanes() {
    if (!replaying || typeof activeReplayHost?.candlesAt !== 'function') return;
    // Coalesced: a paint already in flight swallows this one and queues a
    // single follow-up, so a fast replay never stacks repaints of the same
    // panes on top of each other.
    if (replayPaintInFlight) { replayPaintQueued = true; return; }
    replayPaintInFlight = true;
    try {
      const stamp = ++replayPanePaint;
      const host = activeReplayHost;
      const targets = [...paneCharts.entries()].filter(([, entry]) => paneFollowsReplay(entry.snapshot));
      // One shared window per timeframe per pass: `candlesAt` hands back the
      // revealed tape (lookback context plus what the replay has shown), so its
      // own end is the reveal end — panes never slice future bars, and panes on
      // the same timeframe never aggregate twice. The panes then repaint in
      // parallel instead of one awaiting the previous.
      const memo = new Map();
      const cap = Math.max(60, Number(historySelect.value) || 300);
      const sharedWindow = async (minutes) => {
        if (memo.has(minutes)) return memo.get(minutes);
        const task = (async () => {
          const tape = await host.candlesAt(minutes);
          if (!Array.isArray(tape) || !tape.length) return [];
          return tape.length > cap ? tape.slice(tape.length - cap) : tape;
        })();
        memo.set(minutes, task);
        return task;
      };
      await Promise.all(targets.map(async ([index, entry]) => {
        const minutes = minutesForInterval(entry.snapshot?.interval || '1');
        let candles = [];
        try { candles = await sharedWindow(minutes); } catch { candles = []; }
        if (disposed || stamp !== replayPanePaint || !replaying || paneCharts.get(index) !== entry) return;
        entry.replaySnapshot = {
          ...(entry.snapshot || {}),
          symbol: snapshot.symbol,
          liveSymbol: entry.snapshot.symbol,
          candles,
          replay: true, replaySpeed: snapshot.replaySpeed,
          loading: false,
          failed: false,
          status: 'Replay',
          timeframeLabel: `${labelForMinutes(minutes)} REPLAY`,
        };
        entry.chart.update(chartSnapshotForPane(entry.replaySnapshot));
        entry.label.textContent = `${paneLabelText(entry.replaySnapshot, index)} · REPLAY`;
        entry.root.dataset.source = entry.replaySnapshot.symbol;
        entry.root.dataset.replay = 'true';
      }));
      scheduleInsights(100);
    } finally {
      replayPaintInFlight = false;
      if (replayPaintQueued) {
        replayPaintQueued = false;
        // One collapsed follow-up on the next frame, never a pile of repaints.
        window.requestAnimationFrame(() => { if (replaying) paintReplayPanes(); });
      }
    }
  }

  // Per-pane drawing persistence so extra panes can be drawn on, not just pane 0.
  function paneDrawingKey(pane) {
    const symbol = canonicalDrawingSymbol(pane?.liveSymbol || pane?.symbol);
    return `yildirim.webDrawings.${symbol}|*`;
  }
  function persistDrawingsForPane(pane, list) {
    const key = paneDrawingKey(pane);
    const symbol = canonicalDrawingSymbol(pane?.liveSymbol || pane?.symbol);
    const interval = pane?.interval;
    pendingDrawings.set(key, list);
    try { localStorage.setItem(key, JSON.stringify(list)); localStorage.setItem(`${key}.pending`, '1'); } catch {}
    window.clearTimeout(drawingSyncTimers.get(key));
    drawingSyncTimers.set(key, window.setTimeout(async () => {
      drawingSyncTimers.delete(key);
      if (!symbol || !interval) return;
      const supported = list.filter((d) => chart.supportedSyncTools.has(d.tool));
      const previous = drawingSyncInFlight.get(key) || Promise.resolve();
      const write = previous.catch(() => {}).then(() => api.put('/api/markets/drawings', { symbol, interval, drawings: supported }));
      drawingSyncInFlight.set(key, write);
      try {
        await write;
        rememberSynced(key, supported);
        if (pendingDrawings.get(key) === list) {
          pendingDrawings.delete(key);
          try { localStorage.removeItem(`${key}.pending`); } catch {}
          if (!disposed && paneDrawingKey(pane) === key) refreshDrawingsForPane(pane);
        }
      } catch (error) { renderStatus(`Drawings saved in this browser; phone sync failed: ${error.message}`); }
      finally { if (drawingSyncInFlight.get(key) === write) drawingSyncInFlight.delete(key); }
    }, 350));
  }
  async function refreshDrawingsForPane(pane) {
    const key = paneDrawingKey(pane);
    const symbol = canonicalDrawingSymbol(pane?.liveSymbol || pane?.symbol);
    const version = ++drawingFetchVersion;
    if (!symbol || !pane?.interval || pendingDrawings.has(key)) return;
    try {
      const result = await api.get(`/api/markets/drawings${query({ symbol, interval: pane.interval })}`);
      if (!disposed && version === drawingFetchVersion && paneDrawingKey(pane) === key && !pendingDrawings.has(key) && Array.isArray(result.drawings)) {
        const entry = [...paneCharts.values()].find(e => paneDrawingKey(e.snapshot) === key && e.snapshot?.interval === pane.interval);
        const local = (() => { try { const raw = localStorage.getItem(key); const arr = raw ? JSON.parse(raw) : []; return Array.isArray(arr) ? arr : []; } catch { return []; } })();
        const merged = (() => { const known = syncedIds(key); const byId = new Map(); (result.drawings || []).forEach((d) => { const cached = local.find(item => item.id === d.id); byId.set(d.id, { ...cached, ...d }); }); local.forEach((d) => { if (!byId.has(d.id) && (paneLayout.count > 1 || !chart.supportedSyncTools.has(d.tool) || !known.has(d.id))) byId.set(d.id, d); }); return [...byId.values()]; })();
        // One sheet per instrument: in split view every pane of that symbol —
        // the main chart included — shows the reconciled list.
        if (paneLayout.count > 1) applySymbolDrawings(pane.symbol, merged);
        else for (const e of paneCharts.values()) { if (paneDrawingKey(e.snapshot) === key) e.chart.setDrawings(merged); }
        rememberSynced(key, result.drawings);
      }
    } catch {}
  }
  /**
   * Split view is one instrument read at several timeframes, so a drawing sheet
   * belongs on every pane that shows that instrument — the main chart included,
   * which used to miss whatever a sibling pane committed until something
   * happened to refetch its own interval (a fib drawn on the 5m pane never
   * reached the 1m chart beside it).
   */
  function applySymbolDrawings(symbol, list) {
    if (!symbol || !Array.isArray(list)) return;
    // The same instrument can enter through different providers (for example,
    // the live OANDA feed and a DUKASCOPY replay). Hydration must use the same
    // instrument identity as live mirroring, not the provider-qualified ticker.
    const code = bareCode(symbol);
    if (!code) return;
    if (bareCode(snapshot.symbol) === code) chart.setDrawings(list);
    for (const entry of paneCharts.values()) {
      if (bareCode(entry.snapshot?.symbol) === code) entry.chart.setDrawings(list);
    }
  }
  /** Replay one chart's sheet onto its siblings; the owner keeps its own copy. */
  function mirrorDrawings(source, symbol, list, mirrorOnly) {
    if (!symbol || !Array.isArray(list)) return;
    // Same rule as the crosshair: panes of one instrument mirror each other
    // even when their symbols carry different provider prefixes. A symbol with
    // no code of its own (an empty cell) never mirrors.
    const code = bareCode(symbol);
    if (!code) return;
    if (source !== chart && code && bareCode(snapshot.symbol) === code) {
      if (mirrorOnly && typeof chart.setMirrorDrawings === 'function') chart.setMirrorDrawings(list);
      else chart.setDrawings(list);
    }
    for (const entry of paneCharts.values()) {
      if (entry.chart === source || !code || bareCode(entry.snapshot?.symbol) !== code) continue;
      if (mirrorOnly && typeof entry.chart.setMirrorDrawings === 'function') entry.chart.setMirrorDrawings(list);
      else entry.chart.setDrawings(list);
    }
  }
  /**
   * The crosshair travels with the pointer: whichever pane is hovered sends its
   * timestamp and price to every sibling of the same instrument, so the guide
   * lines and both axis chips answer on all of them at once, in real time.
   */
  function mirrorHover(source, symbol, hover) {
    if (!hover && source !== hoverSource) return; // a sibling was reloaded, not left
    const point = hover && Number.isFinite(hover.time) ? { t: hover.time, p: hover.price } : null;
    if (!point || source !== hoverSource) {
      chart?.setCrosshairMirror(null);
      for (const entry of paneCharts.values()) entry.chart?.setCrosshairMirror(null);
    }
    hoverSource = point ? source : null;
    if (!point || !symbol) return;
    // One instrument can reach the panes under different provider prefixes
    // (`DUKASCOPY:XAUUSD` on the shared chart, `OANDA:XAUUSD` on a pane). The
    // mirror used to demand the exact same symbol string, so the crosshair the
    // user drew on one chart never appeared on the others. Compare the bare
    // code: the same instrument mirrors, a different one never does.
    const code = bareCode(symbol);
    if (source !== chart && code && bareCode(snapshot.symbol) === code) chart.setCrosshairMirror?.(point);
    for (const entry of paneCharts.values()) {
      if (entry.chart !== source && code && bareCode(entry.snapshot?.symbol) === code) entry.chart.setCrosshairMirror?.(point);
    }
  }
  function ensurePane(index) {
    let entry = paneCharts.get(index);
    if (entry) return entry;
    // The canvas already draws the symbol and the per-pane Indicators menu.
    // Keep the label as state only; do not duplicate either in the top-right.
    const label = el('span', { text: `Pane ${index + 1}` });
    const paneIndicatorList = el('div', { class: 'chart-active-indicators' });
    paneIndicatorList.hidden = true;
    paneIndicatorList.classList.toggle('is-collapsed', !(indicatorListOpenByPane.get(index) ?? false));
    const root = el('div', { class: 'chart chart--pane', 'data-pane': String(index) }, paneIndicatorList);
    paneGrid.appendChild(root);
    entry = { root, label, chart: null, indicatorList: paneIndicatorList, snapshot: { symbol: '', interval: '' } };
    const paneChart = createChart(root, {
      overlayHost: paneGrid,
      onBoxAlert: (box, point) => openObjectMenu(box ? { ...box, kind: 'box', pane: index } : null, point),
      onLevel: (level, point) => openObjectMenu(level ? { ...level, pane: index } : null, point),
      onDrawingsChange: (list) => {
        mirrorDrawings(entry.chart, entry.snapshot?.symbol, list, false);
        persistDrawingsForPane(entry.snapshot, list);
      },
      onDrawingsLive: (list) => mirrorDrawings(entry.chart, entry.snapshot?.symbol, list, true),
      onHover: (hover) => mirrorHover(entry.chart, entry.snapshot?.symbol, hover),
      onToolChange: selectDrawingTool,
      onSelectionChange: (drawing, selection = [], reason = 'tap', anchor = null) => {
        // Share global selection but place the menu in the pane that reported it.
        selectedDrawing = drawing;
        if (drawing && entry.chart) selectedDrawingChart = entry.chart;
        if (!drawing) { drawingMenu.style.display = 'none'; return; }
        if (reason !== 'tap') { if (drawingMenu.style.display !== 'none') drawingMenu.style.display = 'none'; return; }
        buildDrawingMenu(drawing, selection);
        drawingMenu.style.display = 'flex';
        positionDrawingMenu(drawing, root, anchor);
        clampDmenu();
      },
    });
    paneChart.setStyle(currentChartStyle());
    // A pane born while a drawing tool is armed must be drawable straight away:
    // the tool fan-out only reaches charts that already exist, so a pane opened
    // afterwards sat on the cursor and refused every stroke.
    const armedTool = chart?.getTool ? chart.getTool() : 'none';
    if (armedTool && armedTool !== 'none') paneChart.setTool(armedTool);
    paneChart.redraw();
    entry.chart = paneChart;
    root.addEventListener('pointerdown', () => focusPane(index), true);
    root.addEventListener('focusin', () => focusPane(index));
    paneCharts.set(index, entry);
    return entry;
  }

  /**
   * Extra panes need their hidden set too.
   *
   * `loadInsights` only asks the phone about the shared chart, so a pane that
   * opens later (or is switched to another instrument) would paint every overlay
   * even though its chart remembers some of them as off.
   */
  async function hydratePaneHidden(index, pane) {
    if (!pane?.symbol || !pane?.interval) return;
    const key = scopeKey(pane, index);
    try {
      const payload = await api.get(`/api/indicators/chart${query({ symbol: pane.symbol, interval: pane.interval, paneIndex: index })}`);
      if (disposed || !paneCharts.has(index)) return;
      if (!Array.isArray(payload.hidden)) return;
      if (payload.hidden.length) hiddenByScope.set(key, new Set(payload.hidden));
      else hiddenByScope.delete(key);
      repaintIndicatorResults();
      renderIndicatorList();
    } catch (error) {
      // The overlay still works without the stored eyes; a later reload will
      // bring the answer back. Silence beats an error toast over the candles.
    }
  }

  function dropPane(index) {
    const entry = paneCharts.get(index);
    if (!entry) return;
    if (hoverSource === entry.chart) mirrorHover(entry.chart, entry.snapshot?.symbol, null);
    try {
      entry.chart.destroy?.();
    } catch (error) {
      // A pane that never finished building has nothing to release.
    }
    // The menu must not keep acting on a chart that is gone.
    if (selectedDrawingChart === entry.chart) {
      selectedDrawingChart = null;
      selectedDrawing = null;
      drawingMenu.style.display = 'none';
    }
    insightGeneration += 1;
    entry.root.remove();
    paneCharts.delete(index);
  }

  function paintPaneFocus() {
    chartRoot.classList.toggle('chart--pane-focused', paneLayout.count > 1 && focusedPane === 0);
    for (const [index, entry] of paneCharts) {
      entry.root.classList.toggle('chart--pane-focused', index === focusedPane);
    }
    paneGrid.dataset.focused = String(focusedPane);
    chartCard.classList.toggle('chart-card--split', paneLayout.count > 1);
    const split = paneLayout.count > 1;
    const host = split ? pinnedToolsDock : chartRoot;
    if (pinnedToolsContainer.parentElement !== host) {
      // Do not overwrite the single-chart floating position with dock pixels.
      if (pinnedDrag) {
        pinnedToolsContainer.releasePointerCapture?.(pinnedDrag.id);
        pinnedDrag = null;
        pinnedToolsContainer.classList.remove('is-dragging');
      }
      host.appendChild(pinnedToolsContainer);
      closeGroupSheet();
      if (!split) restorePinnedPosition();
    }
  }

  function focusPane(index) {
    if (index === focusedPane || index >= paneLayout.count) return;
    closeObjectMenu();
    focusedPane = index;
    paintPaneFocus();
    const current = focusedSnapshot();
    historySelect.value = String(current.requestedBars || 300);
    renderPairs();
    renderIntervals();
    renderChartActions();
    renderHead();
  }

  chartRoot.addEventListener('pointerdown', () => focusPane(0), true);
  chartRoot.addEventListener('focusin', () => focusPane(0));

  function applyPanes(payload) {
    if (!payload || !Array.isArray(payload.panes)) return;
    if (payload.layout !== paneLayout.id) panePicker?.close();
    if (Array.isArray(payload.layouts) && payload.layouts.length) paneLayouts = payload.layouts;
    paneLayout = {
      id: payload.layout || 'single',
      label: payload.label || 'One chart',
      count: Math.max(1, payload.count || 1),
      rows: payload.rows || 1,
      columns: payload.columns || 1,
    };
    if (focusedPane >= paneLayout.count) focusedPane = 0;
    paneGrid.dataset.layout = paneLayout.id;
    layoutButton.title = `Chart layout \u00b7 ${paneLayout.label}`;
    layoutButton.setAttribute('aria-label', `Chart layout \u00b7 ${paneLayout.label}`);
    layoutButton.setAttribute('aria-pressed', String(paneLayout.count > 1));
    for (let index = 1; index < paneLayout.count; index += 1) {
      const entry = ensurePane(index);
      const pane = payload.panes.find((item) => item.index === index);
      const replayPane = pane && entry.replayIntervalOverride && paneFollowsReplay(pane)
        ? { ...pane, interval: entry.replayIntervalOverride } : pane;
      entry.label.textContent = paneLabelText(replayPane, index);
      if (replayPane) {
        entry.snapshot = replayPane;
        entry.chart.update(chartSnapshotForPane(replayPane));
        hydratePaneHidden(index, replayPane);
        refreshDrawingsForPane(replayPane);
      }
    }
    for (const index of [...paneCharts.keys()]) {
      if (index >= paneLayout.count) dropPane(index);
    }
    // A layout opened during a replay gets the replay's moment, not the feed's.
    if (replaying) paintReplayPanes();
    paintPaneFocus();
    if (focusedSnapshot().requestedBars) historySelect.value = String(focusedSnapshot().requestedBars);
    renderPairs();
    renderIntervals();
    renderChartActions();
    renderHead();
    scheduleInsights(150);
  }

  /** One cell per pane, drawn at the layout's own shape, so the menu is readable. */
  function layoutMiniature(option) {
    const cells = [];
    for (let index = 0; index < option.count; index += 1) cells.push(el('span', { class: 'chart-layout-cell' }));
    return el('span', {
      class: 'chart-layout-mini',
      style: {
        gridTemplateColumns: `repeat(${option.columns}, minmax(0, 1fr))`,
        gridTemplateRows: `repeat(${option.rows}, minmax(0, 1fr))`,
      },
    }, ...cells);
  }

  function saveCurrentLayout(name = '') {
    if (replaying || restoringLayout) { toast('Finish replay or loading before saving a live layout.'); return false; }
    try {
      const panes = Array.from({ length: paneLayout.count }, (_, i) => i ? paneCharts.get(i)?.snapshot : snapshot);
      savePreset(paneLayout, panes, focusedPane, name);
      toast('Layout saved in this browser', { tone: 'ok' });
      return true;
    } catch (error) { toast(error.message, { tone: 'error', title: 'Save layout' }); return false; }
  }

  async function loadPreset(item) {
    if (restoringLayout || replaying) return;
    const shape = paneLayouts.find(p => p.id === item.layout && p.count === item.panes.length);
    if (!shape) { toast('Layout not supported by this phone', { tone: 'error' }); return; }
    restoringLayout = true;
    layoutDropdown?.close();
    chartCard.inert = true;
    chartBusy.style.display = 'flex';
    try {
      // Create the grid first; pane 0 is the phone's shared feed and has a
      // distinct API. Target the saved indices, never the currently focused cell.
      const next = await api.post('/api/markets/panes/layout', { layout: shape.id });
      if (disposed) return;
      if (next.layout !== shape.id) throw new Error('The phone could not open this arrangement');
      for (const [index, feed] of item.panes.entries()) {
        if (disposed || replaying) return;
        if (index === 0) {
          const main = await api.post('/api/markets/chart/open', feed);
          applyChart(main);
        } else {
          const result = await api.post('/api/markets/panes/open', { ...feed, index });
          if (!result.chart) throw new Error(`Pane ${index + 1} did not open`);
        }
      }
      if (disposed || replaying) return;
      const panes = await api.get('/api/markets/panes');
      if (disposed || replaying) return;
      applyPanes(panes);
      focusPane(Number.isInteger(item.focus) && item.focus >= 0 && item.focus < shape.count ? item.focus : 0);
      toast('Saved layout loaded', { tone: 'ok' });
    } catch (error) {
      if (!disposed) {
        try { const actual = await api.get('/api/markets/panes'); if (!disposed) applyPanes(actual); } catch { /* retain last confirmed state */ }
        toast(`Could not finish loading layout: ${error.message}`, { tone: 'error' });
      }
    } finally { restoringLayout = false; chartCard.inert = false; chartBusy.style.display = 'none'; }
  }

  function savedLayoutsSection() {
    const section = el('section', { class: 'chart-layout-presets', 'aria-label': 'Saved layouts' });
    const paint = () => {
      let items;
      try { items = readPresets(); } catch { render(section, mono('Saved layouts are unavailable in this browser.')); return; }
      const name = field({ label: 'Layout name (optional)', placeholder: paneLayout.label });
      name.input.maxLength = 80;
      render(section, el('strong', { text: 'Saved layouts' }),
        paneLayout.count > 1 && !replaying ? el('div', { class: 'chart-layout-presets__save' }, name,
          button('Save layout', { onClick: () => { if (saveCurrentLayout(name.input.value)) paint(); } })) : null,
        replaying ? mono('Exit replay to load a saved live layout.') : null,
        items.length ? null : mono('No layouts saved in this browser yet.'),
        ...items.map(item => {
          const option = paneLayouts.find(p => p.id === item.layout);
          const feeds = item.panes.map((pane, index) => {
            const label = intervals.find(tf => tf.value === pane.interval)?.label || (/^\d+$/.test(pane.interval) ? `${pane.interval}M` : pane.interval);
            return el('span', { class: 'chart-layout-preset__feed', dir: 'ltr' },
              el('b', { text: String(index + 1) }), `${pane.symbol} · ${label}`);
          });
          return el('div', { class: 'chart-layout-preset' }, el('button', { type: 'button', class: 'chart-layout-preset__load', disabled: replaying || !option,
            onClick: () => loadPreset(item) }, el('strong', { text: item.name }),
            el('span', { class: 'chart-layout-preset__meta', text: `${option?.label || item.layout} · ${item.panes.length} panes` }),
            el('span', { class: 'chart-layout-preset__feeds' }, ...feeds)),
            iconButton('trash', { title: `Remove saved layout: ${item.name}`, onClick: () => {
              if (!window.confirm(`Remove saved layout “${item.name}”?`)) return;
              try { removePreset(item.id); paint(); } catch (error) { toast(error.message, { tone: 'error' }); }
            } }));
        }));
    };
    paint(); return section;
  }

  /** A list, not a cycle: pick the arrangement instead of pressing until it appears. */
  function openLayoutMenu() {
    if (!panesSupported) {
      toast('This phone build cannot split the chart yet — update the app', { tone: 'error', title: 'Chart layout' });
      return;
    }
    layoutDropdown?.close();
    const rows = paneLayouts.map((option) => {
      const active = option.id === paneLayout.id;
      return el('button', {
        class: `chart-layout-item${active ? ' is-active' : ''}`,
        type: 'button',
        role: 'menuitemradio',
        'aria-checked': String(active),
        onClick: () => {
          layoutDropdown?.close();
          layoutDropdown = null;
          if (!active) chooseLayout(option.id);
        },
      },
        layoutMiniature(option),
        el('span', { class: 'chart-layout-item__label', text: option.label }),
        el('span', { class: 'chart-layout-item__count', text: String(option.count) }),
      );
    });
    layoutDropdown = modal({
      title: 'Chart layout',
      body: el('div', { class: 'stack' }, el('div', { class: 'chart-layout-list' }, ...rows), savedLayoutsSection()),
      onClose: () => { layoutDropdown = null; },
    });
  }

  async function chooseLayout(id) {
    try {
      applyPanes(await api.post('/api/markets/panes/layout', { layout: id }));
    } catch (error) {
      toast(error.message, { tone: 'error', title: 'Chart layout' });
    }
  }

  async function openChart(row, interval) {
    const current = focusedSnapshot();
    const symbol = row?.symbol || current.symbol;
    const chosen = interval || current.interval || '15';
    if (!symbol) {
      toast('Pick an instrument first', { tone: 'error' });
      return false;
    }
    // While a replay owns the main chart, its top rail selects the replay's
    // timeframe. There is no second timeframe panel and no live-feed request.
    if (replaying && focusedPane === 0) {
      historyDialog?.setTimeframe?.(chosen);
      snapshot = { ...snapshot, interval: historyDialog?.getTimeframe?.() || chosen };
      renderIntervals();
      return false;
    }
    // A focused extra pane takes the change; the shared chart keeps its route.
    if (focusedPane > 0) {
      const paneIndex = focusedPane;
      // While a replay owns the card, a pane of the replayed instrument is
      // another timeframe of the SAME historical moment: switching it used to
      // post /api/markets/panes/open and pull the live chart — a pane from
      // today next to a replay from 2009, and no way to view several replay
      // timeframes at once. Now it only re-points the pane's interval and lets
      // the replay host re-aggregate its own revealed tape to it.
      if (replaying) {
        const entry = paneCharts.get(paneIndex);
        if (entry && paneFollowsReplay(entry.snapshot)) {
          const liveSymbol = entry.snapshot?.liveSymbol || entry.snapshot?.symbol || snapshot.liveSymbol || snapshot.symbol;
          // Remember this replay-only interval locally so a delayed update from
          // the pane's previous live feed cannot snap the selector/candles back.
          entry.replayIntervalOverride = chosen;
          entry.snapshot = {
            ...(entry.snapshot || {}),
            symbol: entry.snapshot?.symbol || liveSymbol,
            interval: chosen,
          };
          entry.label.textContent = paneLabelText(entry.snapshot, paneIndex);
          if (focusedPane === paneIndex) { renderPairs(); renderIntervals(); renderChartActions(); renderHead(); }
          // Keep the real pane feed's interval in sync too. Its live candles are
          // intentionally ignored until replay exits, but without this request
          // a later panes.update (or replay exit) resurrected the old interval.
          api.post('/api/markets/panes/open', {
            index: paneIndex,
            symbol: liveSymbol,
            interval: chosen,
            bars: Number(historySelect.value || 300),
          }).catch(() => {});
          await paintReplayPanes();
          if (focusedPane === paneIndex) { renderPairs(); renderIntervals(); renderChartActions(); renderHead(); }
          return true;
        }
        if (entry) delete entry.replayIntervalOverride;
      }
      chartBusy.style.display = 'flex';
      try {
        const result = await api.post('/api/markets/panes/open', { index: paneIndex, symbol, interval: chosen, bars: Number(historySelect.value || 300) });
        const entry = paneCharts.get(paneIndex);
        if (!entry || disposed) return false;
        entry.label.textContent = paneLabelText(result.chart || { symbol, interval: chosen }, paneIndex);
        if (result.chart) {
          insightGeneration += 1;
          entry.indicatorResults = [];
          entry.chart.setInsights(null);
          entry.snapshot = result.chart;
          entry.chart.update(chartSnapshotForPane(result.chart));
          hydratePaneHidden(paneIndex, result.chart);
          scheduleInsights(150);
        }
        if (focusedPane === paneIndex) { renderPairs(); renderIntervals(); renderChartActions(); renderHead(); }
        toast(`${symbol} \u00b7 ${chosen} \u2014 pane ${paneIndex + 1}`, { tone: 'ok' });
        return true;
      } catch (error) {
        if (focusedPane === paneIndex) { renderPairs(); renderIntervals(); }
        toast(error.message, { tone: 'error', title: 'Chart' });
        return false;
      } finally {
        chartBusy.style.display = 'none';
      }
    }
    chartBusy.style.display = 'flex';
    try {
      const result = await api.post('/api/markets/chart/open', {
        symbol,
        interval: chosen,
        bars: Number(historySelect.value || 300),
      });
      if (disposed) return false;
      applyChart(result);
      toast(`${symbol} · ${result.interval} — the phone follows this chart`, { tone: 'ok' });
      return true;
    } catch (error) {
      renderPairs(); // Restore the actual instrument if opening the selection failed.
      toast(error.message, { tone: 'error', title: 'Chart' });
      return false;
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
        candleAppearance = { ...candleAppearance, bodyUp: result.skin.bull, bodyDown: result.skin.bear, borderUp: result.skin.bull, borderDown: result.skin.bear, wickUp: result.skin.bull, wickDown: result.skin.bear };
      }
      activeStyle = result.style || null;
      paintChartStyle();
      renderAppearance();
      toast(`Skin '${skin.label}' applied on the phone too`, { tone: 'ok' });
    } catch (error) {
      toast(error.message, { tone: 'error' });
    }
  }

  /** The phone changed skin or background: pull the style it is painting now. */
  async function refreshCandles() {
    try {
      const payload = await api.get('/api/markets/candle-themes');
      if (disposed) return;
      candleColors = { bull: payload.bull, bear: payload.bear };
      candleAppearance = payload.appearance || {};
      paintChartStyle();
    } catch { /* retain the last known candle appearance when the phone disconnects */ }
  }

  async function refreshStyle() {
    try {
      const payload = await api.get('/api/markets/skins');
      activeSkin = payload.active || activeSkin;
      backgrounds = payload.backgrounds || backgrounds;
      activeBackground = payload.background || 'default';
      activeStyle = payload.style || null;
      if (payload.backgroundColor) customBackground = payload.backgroundColor;
      paintChartStyle();
      renderAppearance();
    } catch { /* keep the style that is on screen */ }
  }

  async function applyBackground(choice) {
    try {
      const result = await api.put('/api/markets/background', choice);
      activeBackground = result.background || 'default';
      activeStyle = result.style || null;
      if (choice.color) customBackground = choice.color;
      paintChartStyle();
      renderAppearance();
      toast('Chart background updated on the phone too', { tone: 'ok' });
    } catch (error) {
      toast(error.message, { tone: 'error' });
    }
  }

  function updateCandles(patch) {
    // Serialize partial writes so rapid edits cannot overwrite each other.
    candleWrite = candleWrite.catch(() => {}).then(async () => {
      const result = await api.put('/api/markets/candles', patch);
      candleColors = { bull: result.bull || candleColors.bull, bear: result.bear || candleColors.bear };
      candleAppearance = result.appearance || { ...candleAppearance, ...patch };
      paintChartStyle();
      renderAppearance();
    }).catch(error => { toast(error.message, { tone: 'error' }); });
    return candleWrite;
  }

  function applyCandles(theme) { return updateCandles({ theme: theme.id }); }

  function currentChartStyle() {
    const skin = activeStyle || skins.find((entry) => entry.id === activeSkin) || skins[0] || {};
    return {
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
      ...candleAppearance,
    };
  }

  function paintChartStyle() {
    const style = currentChartStyle();
    for (const target of [chart, ...[...paneCharts.values()].map((entry) => entry.chart)]) {
      target.setStyle(style);
      target.redraw();
    }
  }

  function applyChart(payload) {
    if (disposed) return;
    // While a replay is on screen the chart belongs to revealed history; a live
    // tick must not repaint it. The replay's own paint() bypasses this.
    if (replaying && !payload.replay) return;
    const symbolChanged = Boolean(payload.symbol && payload.symbol !== snapshot.symbol);
    if ((payload.symbol && payload.symbol !== snapshot.symbol) || (payload.interval && payload.interval !== snapshot.interval)) {
      insightGeneration += 1;
      primaryIndicatorResults = [];
      chart.setInsights(null);
      if (symbolChanged) {
        activeIndicators = [];
        for (const entry of paneCharts.values()) { entry.indicatorResults = []; entry.chart.setInsights(null); }
        renderIndicatorList();
      }
      showIndicatorIssues([]);
    }
    snapshot = { ...snapshot, ...payload, replay: Boolean(payload.replay), liveSymbol: payload.replay ? snapshot.liveSymbol : (payload.symbol || snapshot.liveSymbol) };
    if (focusedPane === 0 && payload.requestedBars) historySelect.value = String(payload.requestedBars);
    paintAlerts();
    chart.update(chartSnapshotForPane(snapshot));
    if (Array.isArray(payload.drawings)) renderDrawings(payload.drawings);
    else if (symbolChanged) { chart.setDrawings([]); refreshDrawings(); }
    renderIntervals();
    renderHead();
    renderChartActions();
    renderPairs();
    scheduleInsights();
  }

  // ---------------------------------------------------------------- live events

  off.push(bus.on('quotes.update', (data) => {
    (data?.quotes || []).forEach((quote) => quotes.set(quote.symbol, quote));
    renderPairs();
    renderHead();
  }));

  off.push(bus.on('panes.update', (data) => {
    if (!data || !Number.isInteger(data.index) || data.index === 0) return;
    const entry = paneCharts.get(data.index);
    if (!entry) return;
    // While a replay owns the card, a live pane update may change which
    // instrument or timeframe the cell is on — but its candles belong to the
    // replay, so the feed's tape is dropped and the cell is re-aggregated. Keep
    // a user's in-replay interval choice over delayed updates from the prior
    // feed; otherwise the selector and candles jump back a moment after a tap.
    const updatedPane = { ...entry.snapshot, ...data };
    if (entry.replayIntervalOverride && !paneFollowsReplay(updatedPane)) delete entry.replayIntervalOverride;
    if (replaying && paneFollowsReplay(updatedPane)) {
      const liveMetadata = { ...data };
      delete liveMetadata.candles;
      entry.snapshot = { ...entry.snapshot, ...liveMetadata };
      if (entry.replayIntervalOverride) entry.snapshot.interval = entry.replayIntervalOverride;
      entry.label.textContent = paneLabelText(entry.snapshot, data.index);
      paintReplayPanes();
      scheduleInsights();
      return;
    }
    if ((data.symbol && data.symbol !== entry.snapshot?.symbol) || (data.interval && data.interval !== entry.snapshot?.interval)) {
      insightGeneration += 1; entry.indicatorResults = []; entry.chart.setInsights(null);
    }
    entry.snapshot = updatedPane;
    entry.chart.update(chartSnapshotForPane(entry.snapshot));
    entry.label.textContent = paneLabelText(entry.snapshot, data.index);
    if (focusedPane === data.index) {
      if (entry.snapshot.requestedBars) historySelect.value = String(entry.snapshot.requestedBars);
      renderPairs(); renderIntervals(); renderChartActions(); renderHead();
    }
    scheduleInsights();
  }));

  off.push(bus.on('chart.update', (data) => {
    if (!data) return;
    // While a replay owns the chart every live tick would yank the candles back
    // to today — that is the page flickering between the HistData archive and the
    // live feed. Only the replay's own paint may write to the chart then.
    if (replaying) return;
    const symbolChanged = Boolean(data.symbol && data.symbol !== snapshot.symbol);
    if ((data.symbol && data.symbol !== snapshot.symbol) || (data.interval && data.interval !== snapshot.interval)) {
      insightGeneration += 1;
      primaryIndicatorResults = [];
      chart.setInsights(null);
      if (symbolChanged) {
        activeIndicators = [];
        for (const entry of paneCharts.values()) { entry.indicatorResults = []; entry.chart.setInsights(null); }
        renderIndicatorList();
      }
      showIndicatorIssues([]);
    }
    snapshot = { ...snapshot, ...data };
    if (focusedPane === 0 && data.requestedBars) historySelect.value = String(data.requestedBars);
    chart.update(chartSnapshotForPane(snapshot));
    if (symbolChanged) { chart.setDrawings([]); refreshDrawings(); }
    paintAlerts();
    renderIntervals();
    renderChartActions();
    renderStatus();
    renderPairs();
    renderHead();
    scheduleInsights();
  }));

  off.push(bus.on('indicators.changed', () => {
    // An in-flight run may contain an attachment that was just hidden or removed.
    insightGeneration += 1;
    scheduleInsights(150);
  }));

  off.push(bus.on('settings.changed', (data) => {
    if (!data) return;
    activeSkin = data.chartSkin || activeSkin;
    candleColors = { bull: data.candleBull || candleColors.bull, bear: data.candleBear || candleColors.bear };
    if (data.candleAppearance) candleAppearance = data.candleAppearance;
    hidden = data.hiddenPairs || hidden;
    pairs = pairs.map((pair) => ({ ...pair, hidden: hidden.includes(pair.pair) }));
    paintChartStyle();
    window.clearTimeout(drawingRefreshTimer);
    drawingRefreshTimer = window.setTimeout(refreshDrawings, 150);
    renderPairs();
    renderAppearance();
    refreshStyle();
  }));

  off.push(bus.on('alerts.changed', () => loadAlerts()));

  // Choice wheels are click/tap menus. Dismiss them on outside input or Escape
  // before letting Escape leave fullscreen.
  const closeDrawingChoiceMenus = () => {
    drawingMenu.querySelectorAll('.chart-dmenu__row.open').forEach((row) => {
      row.classList.remove('open');
      row.querySelector('.chart-dmenu__item')?.setAttribute('aria-expanded', 'false');
    });
  };
  const onOutsideMenuPointer = (event) => {
    if (!drawingMenu.contains(event.target)) closeDrawingChoiceMenus();
  };
  const onKey = (event) => {
    const target = event.target;
    const typing = target?.closest?.('input, textarea, select, [contenteditable]:not([contenteditable="false"]), [role="textbox"]');
    const dialogOpen = document.querySelector('.modal-backdrop, .b-sheet-layer:not([hidden]), [role="dialog"][aria-modal="true"]');
    const key = /^Key[A-Z]$/.test(event.code || '') ? event.code.slice(3).toLowerCase() : event.key.toLowerCase();
    if (!event.defaultPrevented && !typing && !dialogOpen && event.altKey && !event.ctrlKey && !event.metaKey && !event.shiftKey && TOOL_SHORTCUTS.has(key)) {
      event.preventDefault();
      selectDrawingTool(TOOL_SHORTCUTS.get(key));
      closeGroupSheet();
      return;
    }
    if (event.defaultPrevented || event.key !== 'Escape' || document.querySelector('.modal-backdrop, .b-sheet-layer:not([hidden])')) return;
    if (openGroup != null) { closeGroupSheet(); return; }
    if (drawingMenu.querySelector('.chart-dmenu__row.open')) { closeDrawingChoiceMenus(); event.stopPropagation(); return; }
    if (!objectMenu.hidden) { closeObjectMenu(); return; }
    if (chartCard.classList.contains('chart-card--full')) toggleFullChart(false);
  };
  const onFullscreen = () => { if (!document.fullscreenElement) toggleFullChart(false); };
  document.addEventListener('pointerdown', onOutsideMenuPointer, true);
  off.push(() => document.removeEventListener('pointerdown', onOutsideMenuPointer, true));
  window.addEventListener('keydown', onKey);
  document.addEventListener('fullscreenchange', onFullscreen);
  off.push(() => window.removeEventListener('keydown', onKey));
  off.push(() => document.removeEventListener('fullscreenchange', onFullscreen));

  const dispose = () => {
    if (disposed) return;
    disposed = true;
    panePicker?.close();
    insightGeneration += 1;
    window.clearTimeout(insightTimer);
    window.clearTimeout(drawingRefreshTimer);
    drawingFetchVersion += 1;
    off.forEach((dispose) => dispose());
    ctx.signal?.removeEventListener('abort', dispose);
    alertDialog?.close();
    appearanceDialog?.close();
    indicatorDialog?.close();
    historyDialog?.close();
    layoutDropdown?.close();
    // The pinned palette is a chart overlay: it must not outlive the page.
    pinnedToolsContainer.remove();
    for (const index of [...paneCharts.keys()]) dropPane(index);
    if (window.yildirimJournalSnapshot) delete window.yildirimJournalSnapshot;
    chart.destroy();
  };

  // Embedded hosts can navigate away while initial phone requests are pending.
  // Abort releases canvases/listeners immediately, not only after HTTP returns.
  ctx.signal?.addEventListener('abort', dispose, { once: true });
  if (ctx.signal?.aborted) { dispose(); return dispose; }
  await loadAll();
  if (disposed) return dispose;
  if (ctx.params?.symbol) await openChart({ symbol: ctx.params.symbol }, ctx.params.interval);
  if (disposed) return dispose;
  await loadAlerts();
  if (!disposed && snapshot.symbol) chart.update(chartSnapshotForPane(snapshot));
  return dispose;
}
