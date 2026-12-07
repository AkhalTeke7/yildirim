/**
 * Web candle chart — the phone chart's viewport rules, drawn on a browser canvas.
 *
 * The native chart is the reference: fractional bar offsets with empty-space
 * slack, an explicit price window once the user moves it, separate price/time
 * axis gestures, and filled candle bodies. This file does not change the phone;
 * it mirrors its geometry so a zoomed chart can still be dragged in X and Y.
 */

import { DrawingHistory, sameDrawings } from './drawing/history.js';
import { editDrawing, isPosition, positionLevels, positionRatio } from './drawing/geometry.js';
import { positionTrace } from './drawing/position-trace.js';
import { tableLayout } from './pine-table-layout.js';
import { candleCountdown, candleCountdownDelay, snapshotIntervalMs } from './candle-countdown.js';
import { REPLAY_STEP_MS, replayFrame } from './replay-timeframes.js';
import { unitIds, expandSelection, toggleUnit, groupSelection, ungroupSelection, drawingBounds, resizeGroup, duplicateDrawings } from './drawing/groups.js';
import { TEXT_NOTE_LIMIT, createTextEditor } from './drawing/text-editor.js';
import { lineNoteCenter } from './drawing/note-layout.js';
import { createColorPicker } from './color-picker.js';
import { canvasPixelRatio, layoutPoint, layoutRect } from './viewport.js';

/** The chart's own editor uses the same bare paths in both UI styles. */
function chartIcon(_name, paths, size, filled = false, strokeWidth = 1.6) {
  const svg = document.createElementNS('http://www.w3.org/2000/svg', 'svg');
  svg.setAttribute('viewBox', '0 0 24 24');
  svg.setAttribute('width', String(size));
  svg.setAttribute('height', String(size));
  svg.setAttribute('fill', filled ? 'currentColor' : 'none');
  svg.setAttribute('stroke', filled ? 'none' : 'currentColor');
  svg.setAttribute('stroke-width', String(strokeWidth));
  svg.setAttribute('stroke-linecap', 'round');
  svg.setAttribute('stroke-linejoin', 'round');
  svg.setAttribute('aria-hidden', 'true');
  paths.forEach((d) => {
    const path = document.createElementNS('http://www.w3.org/2000/svg', 'path');
    path.setAttribute('d', d);
    svg.appendChild(path);
  });
  return svg;
}

const TOP_MARGIN = 0.06;
const BOTTOM_MARGIN = 0.04;
const AXIS_WIDTH = 70;
const TIME_HEIGHT = 24;
// Display at the actual device-pixel ratio to avoid browser resampling of the
// bitmap. PNG export is rendered independently at its requested higher scale.
const MAX_RESOLUTION = 4;
const FONT_STACK = '"Trebuchet MS", -apple-system, BlinkMacSystemFont, Roboto, "Segoe UI", "Helvetica Neue", Arial, sans-serif';
const font = (size, weight = 400) => `${weight} ${size}px ${FONT_STACK}`;
const lumaCache = new Map();
let lumaContext = null;
/** Relative luminance 0..1 of any CSS colour, so light and dark themes can both be labelled. */
function luminance(css) {
  if (lumaCache.has(css)) return lumaCache.get(css);
  let value = 0.5;
  try {
    lumaContext = lumaContext || document.createElement('canvas').getContext('2d', { willReadFrequently: true });
    lumaContext.clearRect(0, 0, 1, 1);
    lumaContext.fillStyle = '#000';
    lumaContext.fillStyle = css;
    lumaContext.fillRect(0, 0, 1, 1);
    const [r, g, b] = lumaContext.getImageData(0, 0, 1, 1).data;
    const lin = (c) => { const v = c / 255; return v <= 0.03928 ? v / 12.92 : ((v + 0.055) / 1.055) ** 2.4; };
    value = 0.2126 * lin(r) + 0.7152 * lin(g) + 0.0722 * lin(b);
  } catch { /* keep the neutral default */ }
  lumaCache.set(css, value);
  return value;
}
/** Black or white label, whichever reads on [background]. */
const onColor = (background) => (luminance(background) > 0.4 ? '#0b0e14' : '#ffffff');
const HOUR = 3600000;
const DAY = 24 * HOUR;
const TIME_STEPS = [
  60000, 3 * 60000, 5 * 60000, 15 * 60000, 30 * 60000, HOUR, 2 * HOUR, 4 * HOUR, 6 * HOUR, 12 * HOUR,
  DAY, 2 * DAY, 7 * DAY, 30 * DAY, 90 * DAY, 365 * DAY,
];
const MONTHS = ['Jan', 'Feb', 'Mar', 'Apr', 'May', 'Jun', 'Jul', 'Aug', 'Sep', 'Oct', 'Nov', 'Dec'];
// Time alerts are a separate kind: a vertical level has no price, so its alert
// fires on the clock, not on a quoted value.
const TIME_ALERT_COLOR = '#e0a63a';
/**
 * A moment in time, written the way the axis would write it: a short clock for
 * an intraday alert and a date once the alert is a day or more away.
 */
export function timeAlertLabel(time, interval = '') {
  const value = Number(time);
  if (!Number.isFinite(value)) return '';
  const date = new Date(value);
  if (Number.isNaN(date.getTime())) return '';
  const pad = (n) => String(n).padStart(2, '0');
  const clock = `${pad(date.getHours())}:${pad(date.getMinutes())}`;
  const seconds = String(interval || '').toUpperCase().endsWith('S');
  const stamp = seconds ? `${clock}:${pad(date.getSeconds())}` : clock;
  const midnight = date.getHours() === 0 && date.getMinutes() === 0 && (!seconds || date.getSeconds() === 0);
  const sameDay = date.toDateString() === new Date().toDateString();
  if (sameDay && !midnight) return stamp;
  return `${MONTHS[date.getMonth()]} ${date.getDate()} · ${stamp}`;
}
const RIGHT_GAP_BARS = 9;
const MIN_BARS = 4;
const MAX_TIME_SLOTS = 10000;

// `key` is the letter shown as "Alt + <KEY>" in the tool panel and wired to a
// real handler by `onToolShortcut`, so the hint can never claim a shortcut that
// does not work. Tools without a letter (Cursor, Eraser) simply have none.
export const DRAWING_TOOLS = [
  { id: 'none', label: 'Cursor', icon: 'cursor' },
  { id: 'trend', label: 'Trend line', icon: 'trend', key: 'T' },
  { id: 'ray', label: 'Ray', icon: 'ray', key: 'R' },
  { id: 'line', label: 'Extended line', icon: 'extended', key: 'L' },
  { id: 'h', label: 'Horizontal level', icon: 'hline', key: 'H' },
  { id: 'v', label: 'Vertical level', icon: 'vline', key: 'V' },
  { id: 'rect', label: 'Box', icon: 'rect', key: 'B' },
  { id: 'ellipse', label: 'Ellipse', icon: 'ellipse', key: 'E' },
  { id: 'fib', label: 'Fibonacci retracement', icon: 'fib', key: 'F' },
  { id: 'channel', label: 'Parallel channel', icon: 'channel', key: 'P' },
  { id: 'brush', label: 'Freehand', icon: 'brush', key: 'D' },
  { id: 'text', label: 'Text note', icon: 'text', key: 'X' },
  { id: 'measure', label: 'Measure', icon: 'measure', key: 'M' },
  { id: 'long', label: 'Long Position', icon: 'longPosition', key: 'G' },
  { id: 'short', label: 'Short Position', icon: 'shortPosition', key: 'S' },
  { id: 'erase', label: 'Eraser', icon: 'eraser' },
];
/** Alt+<letter> → tool id. A Map keeps lookup O(1) and the order irrelevant. */
export const TOOL_SHORTCUTS = new Map(
  DRAWING_TOOLS.filter(tool => tool.key).map(tool => [tool.key.toLowerCase(), tool.id]),
);
const SUPPORTED_SYNC = new Set(['trend', 'h', 'v', 'rect', 'long', 'short']);
// Retracement fractions measured from the *second* anchor (0%) back to the
// first (100%). Drawing therefore starts at 100% and ends at 0%, with the
// standard 78.6 / 61.8 / 50 / 38.2 / 23.6 levels in between.
export const FIB_LEVELS = [0, 0.236, 0.382, 0.5, 0.618, 0.786, 1];

/** Screen y for a retracement level: level 1 is the first anchor, 0 the second. */
export function fibLevelY(y1, y2, level) {
  return y1 + (y2 - y1) * (1 - level);
}
const DRAWING_STYLE_KEY = 'yildirim.chart.drawingStyles.v1';
const STYLE_TOOLS = new Set(DRAWING_TOOLS.map(({ id }) => id).filter(id => id !== 'none' && id !== 'erase'));
const TEXT_FONTS = ['Vazirmatn', 'Inter', 'JetBrains Mono', 'Serif'];
const TEXT_SIZES = [12, 14, 16, 18, 22, 26, 32];
const TEXT_STYLE_KEYS = ['fontFamily', 'fontSize', 'fontWeight', 'fontStyle', 'color'];
/** Persian, Arabic and Hebrew notes are painted (and measured) right-to-left. */
const isRtlText = (text) => /[\u0590-\u08ff]/.test(String(text || ''));
const hexColor = (value) => (typeof value === 'string' && /^#[0-9a-f]{6}$/i.test(value) ? value.toLowerCase() : null);
/** A text drawing's typeface, with every missing or stale field defaulted. */
function textStyle(drawing) {
  return {
    fontFamily: TEXT_FONTS.includes(drawing?.fontFamily) ? drawing.fontFamily : 'Vazirmatn',
    fontSize: Math.min(48, Math.max(10, Number(drawing?.fontSize) || 16)),
    fontWeight: [400, 500, 600, 700].includes(Number(drawing?.fontWeight)) ? Number(drawing.fontWeight) : 500,
    fontStyle: drawing?.fontStyle === 'italic' ? 'italic' : 'normal',
  };
}
function textFont(drawing) {
  const { fontFamily, fontSize, fontWeight, fontStyle } = textStyle(drawing);
  return `${fontStyle === 'italic' ? 'italic ' : ''}${fontWeight} ${fontSize}px "${fontFamily}", sans-serif`;
}
function cleanDrawingStyle(value) {
  if (!value || typeof value !== 'object' || Array.isArray(value)) return {};
  const out = {};
  for (const key of ['color', 'fillColor', 'targetColor', 'stopColor']) {
    if (typeof value[key] === 'string' && /^#[0-9a-f]{6}$/i.test(value[key])) out[key] = value[key].toLowerCase();
  }
  if (Number.isFinite(value.width)) out.width = Math.min(6, Math.max(1, value.width));
  if (TEXT_FONTS.includes(value.fontFamily)) out.fontFamily = value.fontFamily;
  if (Number.isFinite(value.fontSize)) out.fontSize = Math.min(48, Math.max(10, value.fontSize));
  if ([400, 500, 600, 700].includes(Number(value.fontWeight))) out.fontWeight = Number(value.fontWeight);
  if (value.fontStyle === 'italic' || value.fontStyle === 'normal') out.fontStyle = value.fontStyle;
  if (Number.isFinite(value.fillOpacity)) out.fillOpacity = Math.min(1, Math.max(0, value.fillOpacity));
  if (value.dash === null || value.dash === undefined) out.dash = null;
  else if (value.dash === 'dashed') out.dash = [5, 3];
  else if (value.dash === 'dotted') out.dash = [2, 2];
  else if (Array.isArray(value.dash)) out.dash = value.dash;
  out.midLine = isMidLine(value.midLine);
  if (['top-left', 'top-center', 'top-right', 'middle-left', 'middle-center', 'middle-right', 'bottom-left', 'bottom-center', 'bottom-right'].includes(value.notePosition)) out.notePosition = value.notePosition;
  return out;
}
/**
 * Canvas-safe dash: `setLineDash` only accepts an array of numbers, and a stray
 * string throws and kills the rest of the frame. Every paint goes through here.
 */
function dashOf(value, fallback = []) {
  return Array.isArray(value) && value.length ? value : fallback;
}

/** Equilibrium-line dash preset for the rectangle tool (`midLine`). */
function midLineDash(value) {
  // A short, round-capped dash reads as a dot at every canvas pixel ratio. The
  // old 2:3 square pattern merged into a continuous hairline in compact panes.
  return value === 'dot' ? [1, 4] : value === 'dash' ? [8, 6] : [];
}

/** Only the three supported values survive a round trip; anything else is "off". */
function isMidLine(value) {
  return value === 'solid' || value === 'dash' || value === 'dot' ? value : null;
}

/**
 * Zone fill for a position drawing: honors a per-drawing target/stop color when
 * it is a valid #RRGGBB string, otherwise the theme-dependent default.
 */
function zoneFillOf(value, fallback) {
  return typeof value === 'string' && /^#[0-9a-f]{6}$/i.test(value) ? value : fallback;
}
/**
 * A style name from the toolbar to the dash the canvas wants. Mirrors the phone's
 * `ChartStyle.dashOf`: 'solid' means no dash at all, and an unknown name falls
 * back to solid instead of to a string that would throw mid-frame.
 */
function dashFromStyle(value) {
  if (Array.isArray(value)) return value.length ? value : null;
  const key = typeof value === 'string' ? value.toLowerCase() : '';
  if (key === 'dashed' || key === 'dash') return [5, 3];
  if (key === 'dotted' || key === 'dot') return [2, 2];
  return null;
}
function loadDrawingStyles() {
  try {
    const stored = JSON.parse(window.localStorage.getItem(DRAWING_STYLE_KEY) || '{}');
    const tools = {};
    for (const [id, value] of Object.entries(stored?.tools || {})) if (STYLE_TOOLS.has(id)) tools[id] = cleanDrawingStyle(value);
    return { defaults: cleanDrawingStyle(stored?.defaults), tools };
  } catch { return { defaults: {}, tools: {} }; }
}


// Visual-only interpolation: the feed, OHLC legend, indicators and alerts use
// the unmodified candle. Retarget from the current frame, not the previous tick.
export class LiveCandleTransition {
  constructor(duration = 220) { this.duration = duration; this.reset(); }
  reset() { this.time = null; this.from = 0; this.target = 0; this.started = 0; }
  update(time, close, now, snap = false) {
    if (!Number.isFinite(close) || time == null) { this.reset(); return; }
    if (snap || this.time !== time) {
      this.time = time; this.from = close; this.target = close; this.started = now;
    } else if (this.target !== close) {
      this.from = this.value(now); this.target = close; this.started = now;
    }
  }
  value(now) {
    if (this.time == null) return null;
    const progress = Math.max(0, Math.min(1, (now - this.started) / Math.max(1, this.duration)));
    const eased = 1 - (1 - progress) ** 2;
    return this.from + (this.target - this.from) * eased;
  }
  running(now) { return this.time != null && this.from !== this.target && now - this.started < this.duration; }
}

export function createChart(root, { onHover = null, onAlert = null, onBoxAlert = null, onLevel = null, onDrawingsChange = null, onDrawingsLive = null, onToolChange = null, onSelectionChange = null, overlayHost = null } = {}) {
  const canvas = document.createElement('canvas');
  canvas.style.width = '100%';
  canvas.style.height = '100%';
  // Keep bitmap sizing out of the grid's intrinsic layout to avoid resize loops.
  canvas.style.position = 'absolute';
  canvas.style.touchAction = 'none';
  canvas.style.cursor = 'grab';
  canvas.setAttribute('aria-label', 'Candle chart');
  canvas.tabIndex = 0;
  root.appendChild(canvas);
  const ctx = canvas.getContext('2d');

  let snapshot = { symbol: '', interval: '', candles: [], status: 'Idle' };
  const liveTransition = new LiveCandleTransition();
  let revealStarted = -Infinity, revealDuration = 1;
  const reduceMotion = () => window.matchMedia?.('(prefers-reduced-motion: reduce)')?.matches === true;
  function revealRunning() {
    return snapshot.replay && !reduceMotion() && window.performance.now() - revealStarted < revealDuration;
  }
  let style = defaultStyle();
  /** Right edge of the painted legend, in px, mirrored to CSS as a custom property. */
  let legendRight = -1;
  let drawings = [];
  let draft = null;
  let awaitingSecondPoint = false;
  let selectedId = null;
  // Attached notes belong to geometric tools, never freehand strokes or text.
  const noteTools = new Set(['trend', 'ray', 'line', 'h', 'v', 'rect', 'ellipse', 'channel']);
  const angledNoteTools = new Set(['trend', 'ray', 'line', 'channel']);
  const noteButton = document.createElement('button');
  noteButton.type = 'button'; noteButton.className = 'chart-note-add';
  noteButton.setAttribute('aria-label', 'Add or edit drawing note');
  noteButton.hidden = true;
  root.append(noteButton);
  // Separate from the transparent hover target: selection must reveal the
  // note anchor even when the pointer is nowhere near it.
  const noteMarker = document.createElement('button');
  noteMarker.type = 'button'; noteMarker.className = 'chart-note-marker';
  noteMarker.hidden = true;
  noteMarker.setAttribute('aria-label', 'Edit note on selected drawing');
  noteMarker.addEventListener('pointerdown', e => e.stopPropagation());
  noteMarker.addEventListener('click', e => { e.stopPropagation(); if (selectedId) editAttachedNote(selectedId); });
  root.append(noteMarker);
  function syncNoteMarker() {
    const d = selectedIds.size === 1 && tool === 'none' && !attachedTarget && selectedDrawing();
    const anchor = d && noteLayout(d);
    noteMarker.hidden = !anchor;
    if (!anchor) return;
    noteMarker.style.color = style.legendTitle || style.axisText;
    const { hit } = anchor, { plot } = geometry;
    // Don't cover an existing label: sit at its trailing edge instead.
    const x = d.note ? (hit.right + 24 <= plot.right ? hit.right + 12 : hit.left - 12) : anchor.x;
    noteMarker.style.left = `${clamp(x, plot.left + 11, plot.right - 11)}px`;
    noteMarker.style.top = `${clamp(anchor.y, plot.top + 11, plot.bottom - 11)}px`;
  }
  let noteTarget = null, noteTimer = null, attachedTarget = null;
  const attachedStyle = d => textStyle({ fontSize: 13, fontWeight: 400, ...d.noteStyle });
  function hideNote() { window.clearTimeout(noteTimer); noteButton.hidden = true; noteTarget = null; }
  function delayHideNote() { window.clearTimeout(noteTimer); noteTimer = window.setTimeout(hideNote, 300); }
  // One layout for both painted text and its interaction area. Bounds are in
  // chart CSS pixels, including the whole label (and all lines), not a point
  // offset from the shape. Empty labels reserve a small caret-sized area.
  function noteLayout(d) {
    if (!geometry || !d || !noteTools.has(d.tool)) return null;
    const { plot, xOfTime, yAt } = geometry;
    const x1 = xOfTime(d.t1), x2 = xOfTime(d.t2), y1 = yAt(d.p1), y2 = yAt(d.p2);
    if (![x1, x2, y1, y2].every(Number.isFinite)) return null;
    const [vertical = 'top', horizontal = 'left'] = String(d.notePosition || 'top-left').split('-');
    const left = d.tool === 'h' ? x1 : Math.min(x1, x2);
    const right = d.tool === 'h' ? x1 : Math.max(x1, x2);
    const top = d.tool === 'v' ? y1 : Math.min(y1, y2);
    const bottom = d.tool === 'v' ? y1 : Math.max(y1, y2);
    const lines = String(d.note || '').split(/\r?\n/);
    const face = attachedStyle(d);
    const lineHeight = face.fontSize + 4, height = lines.length * lineHeight;
    ctx.save();
    ctx.font = textFont(face);
    const widths = lines.map(line => ctx.measureText(line).width);
    ctx.restore();
    const width = d.note ? Math.max(1, ...widths) : 28;
    const box = d.tool === 'rect' || d.tool === 'ellipse';
    let defaultNoteX = horizontal === 'center' ? (left + right - width) / 2
      : horizontal === 'right' ? right - width - 4 : left + 4;
    if (d.tool === 'v' || d.tool === 'h') defaultNoteX = horizontal === 'left' ? x1 - width - 6 : horizontal === 'right' ? x1 + 6 : x1 - width / 2;
    const defaultNoteY = box
      ? (vertical === 'top' ? top + face.fontSize + 2 : vertical === 'bottom' ? bottom - height + 12 : (top + bottom - height) / 2 + 12)
      : (vertical === 'top' ? top - 6 - (height - lineHeight) : vertical === 'bottom' ? bottom + 14 : (top + bottom - height) / 2 + 12);
    const textBlockHeight = face.fontSize + Math.max(0, lines.length - 1) * lineHeight;
    const lineCenter = angledNoteTools.has(d.tool) ? lineNoteCenter({
      x1, y1, x2, y2, horizontal, vertical, width, height: textBlockHeight, gap: 6,
    }) : null;
    const noteX = lineCenter ? lineCenter.x - width / 2 : defaultNoteX;
    const noteY = lineCenter
      ? lineCenter.y - textBlockHeight / 2 + face.fontSize * 0.8
      : defaultNoteY;
    const textHorizontal = lineCenter ? 'center' : horizontal;
    const hit = { left: Math.max(plot.left, noteX - 2), right: Math.min(plot.right, noteX + width + 2),
      top: Math.max(plot.top, noteY - face.fontSize), bottom: Math.min(plot.bottom, noteY + height - lineHeight + 4) };
    if (hit.right <= hit.left || hit.bottom <= hit.top) return null;
    return { noteX, noteY, width, lines, widths, lineHeight, horizontal: textHorizontal, hit,
      x: (hit.left + hit.right) / 2, y: (hit.top + hit.bottom) / 2 };
  }
  function noteAnchor(d) { return noteLayout(d); }
  function positionNoteButton(d) {
    const layout = noteLayout(d);
    if (!layout) return false;
    const { hit } = layout;
    noteButton.style.left = `${hit.left}px`;
    noteButton.style.top = `${hit.top}px`;
    noteButton.style.width = `${hit.right - hit.left}px`;
    noteButton.style.height = `${hit.bottom - hit.top}px`;
    return true;
  }
  function noteTargetAt(point) {
    for (const drawing of drawings.slice().reverse()) {
      const layout = noteLayout(drawing);
      if (layout && point.x >= layout.hit.left && point.x <= layout.hit.right &&
          point.y >= layout.hit.top && point.y <= layout.hit.bottom) return drawing;
    }
    return null;
  }
  function showNote(d) {
    if (!d || !noteTools.has(d.tool) || attachedTarget || !positionNoteButton(d)) { delayHideNote(); return; }
    window.clearTimeout(noteTimer); noteTarget = d.id;
    noteButton.hidden = false;
  }
  noteButton.addEventListener('pointerenter', () => window.clearTimeout(noteTimer));
  noteButton.addEventListener('pointerdown', (event) => event.stopPropagation());
  noteButton.addEventListener('click', (event) => {
    event.stopPropagation();
    editAttachedNote(noteTarget);
  });
  function attachedPoint(target) {
    const anchor = noteAnchor(target) || { x: root.clientWidth / 2, y: root.clientHeight / 2 };
    return hostPoint(anchor.x, anchor.y);
  }
  function editAttachedNote(id) {
    const target = drawings.find(d => d.id === id);
    if (!target || !noteTools.has(target.tool)) return false;
    finishText();
    attachedTarget = id; attachedPreview = null; noteMarker.hidden = true;
    hideNote();
    attachedEditor.open({ ...attachedPoint(target), mode: 'edit', text: target.note,
      notePosition: target.notePosition || 'top-left', ...attachedStyle(target), color: noteInk(target) });
    return true;
  }
  const noteInk = d => hexColor(d.noteStyle?.color) || hexColor(d.color) || hexColor(style.axisText) || '#444444';
  root.addEventListener('pointerleave', event => { if (event.pointerType !== 'touch') delayHideNote(); });
  let selectedIds = new Set();
  let multiSelectMode = false;
  let editDraft = null;
  let tool = 'none';
  const drawingStyles = loadDrawingStyles();
let drawColor = drawingStyles.defaults.color || '#f0b90b';
let drawWidth = drawingStyles.defaults.width || 1.6;
let drawDash = drawingStyles.defaults.dash || null;
const DASH_STYLES = { solid: null, dashed: [5, 3], dotted: [2, 2] };
function saveDrawingStyles() {
  try { window.localStorage.setItem(DRAWING_STYLE_KEY, JSON.stringify(drawingStyles)); }
  catch { /* Private browsing or storage denied: keep the choice for this session. */ }
  }
  const drawingHistory = new DrawingHistory();
  // ---- Text notes ------------------------------------------------------------
  // A note is typed in the card from `drawing/text-editor.js`, which replaced the
  // browser's blocking prompt. While the card is open the note lives here and not
  // in `drawings`: the chart paints it as a preview, and nothing is stored, sent
  // to the phone or put on the undo stack until the user confirms it.
  //   mode      'new' while placing a note, 'edit' while changing a stored one
  //   draft     the note as typed so far — a complete text drawing
  //   initial   what the card showed when it opened, to tell what was changed
  //   ownColor  the colour stored on the note itself (none: it follows the theme)
  //
  // The card is mounted on `overlayHost` when the page offers one — the grid of
  // split panes, so a note typed in a small pane is not squeezed into it — and
  // on the chart's own root otherwise.
  let textSession = null;
  const textHost = overlayHost || root;
  const textEditor = createTextEditor(textHost, {
    fonts: TEXT_FONTS,
    sizes: TEXT_SIZES,
    limit: TEXT_NOTE_LIMIT,
    focusTarget: canvas,
    iconFactory: chartIcon,
    colorPickerFactory: createColorPicker,
    isRtl: isRtlText,
    onInput: (value) => { if (textSession) { applyTextValue(textSession, value); schedule(); } },
    onCommit: (value) => commitText(value),
    onCancel: () => { textSession = null; schedule(); },
  });
  let attachedPreview = null;
  const attachedEditor = createTextEditor(textHost, {
    attached: true, fonts: TEXT_FONTS, sizes: TEXT_SIZES, focusTarget: canvas,
    iconFactory: chartIcon, colorPickerFactory: createColorPicker,
    onInput: value => { attachedPreview = value; schedule(); },
    onCancel: () => { attachedTarget = null; attachedPreview = null; schedule(); },
    onCommit: value => {
      const d = drawings.find(item => item.id === attachedTarget);
      attachedTarget = null; attachedPreview = null; schedule();
      if (!d) return;
      const next = textStyle(value), original = attachedStyle(d);
      const changed = Object.keys(next).some(k => original[k] !== next[k]) || value.color !== noteInk(d);
      if (!changed && value.text === (d.note || '') && value.notePosition === (d.notePosition || 'top-left')) return;
      if (value.color !== noteInk(d) || d.noteStyle?.color) next.color = value.color;
      pushHistory();
      drawings = drawings.map(item => item !== d ? item : { ...d, note: value.text, notePosition: value.notePosition,
        ...(changed ? { noteStyle: next } : {}) });
      notifySelection(); emitDrawings();
    },
  });
  let cursor = null;
  // The crosshair of whichever sibling pane the pointer is on: a timestamp and
  // a price, repainted on this chart's own scale while the pointer is away.
  let mirrorCross = null;
  const positionTraceCache = new Map();
  let ratio = 1;
  let forcedRatio = 0;
  let frame = 0;
  let geometry = null;
  let barsVisible = 70;
  let manualTimeScale = false;
  let offsetBars = 0;
  // Keep a temporarily clipped pan until a loading timeframe has enough data.
  let pendingOffset = null;
  let userSpan = null;
  let userMid = null;
  // Offscreen captures turn this on: the fitted window must hold the drawings'
  // price anchors too, so a journal picture never crops the tools the trader
  // asked to keep. The visible chart never sets it.
  let fitDrawings = false;
  let alertMode = false;
  let draftPrice = null;
  let alerts = [];
  // Time alerts stand on a vertical level instead of a price, so they cannot
  // live in `alerts` (which is a list of price levels drawn across the plot).
  let timeAlerts = [];
  let insights = { boxes: [], hlines: [], lines: [], plots: [], labels: [], bgcolors: [], tables: [] };
  const pointers = new Map();
  let gesture = null;
  let pinch = null;
  // Repeated taps at the same overlap cycle drawings from front to back.
  let hitCycle = null;

  const clamp = (v, lo, hi) => Math.min(hi, Math.max(lo, v));
  const total = () => snapshot.candles?.length || 0;
  const intervalMs = () => {
    const interval = String(snapshot.interval || '').toUpperCase();
    const seconds = interval.match(/^(\d+)S$/);
    if (seconds && Number(seconds[1]) > 0) return Number(seconds[1]) * 1000;
    const hours = interval.match(/^(\d+)H$/);
    if (hours && Number(hours[1]) > 0) return Number(hours[1]) * HOUR;
    const days = interval.match(/^(\d+)D$/);
    if (days && Number(days[1]) > 0) return Number(days[1]) * 24 * HOUR;
    const mins = interval.match(/^(\d+)M?$/);
    if (mins && Number(mins[1]) > 0) return Number(mins[1]) * 60_000;
    const all = snapshot.candles || [];
    return all.length > 1 ? Math.max(1, all[all.length - 1].t - all[all.length - 2].t) : 900_000;
  };

  // Use the requested timeframe, not the gap between the two newest candles
  // (which can span a weekend), to decide whether a bar overlaps entry time.
  function positionIntervalMs() {
    const interval = String(snapshot.interval || '').toUpperCase();
    const seconds = interval.match(/^(\d+)S$/);
    if (seconds && Number(seconds[1]) > 0) return Number(seconds[1]) * 1000;
    const hours = interval.match(/^(\d+)H$/);
    if (hours) return Number(hours[1]) * HOUR;
    const days = interval.match(/^(\d+)D$/);
    if (days && Number(days[1]) > 0) return Number(days[1]) * 24 * HOUR;
    const mins = interval.match(/^(\d+)M?$/);
    return mins && Number(mins[1]) > 0 ? Number(mins[1]) * 60_000 : intervalMs();
  }

  function visibleCount() {
    const n = total();
    if (!n) return 0;
    const requested = barsVisible > 0 ? barsVisible : n;
    return clamp(Math.ceil(requested), Math.min(MIN_BARS, n), n);
  }
  // Slots may exceed loaded candles: the extra space is empty, not fake data.
  // Before the first gesture, partial feeds retain the old fit-to-data behavior.
  function timeSlots() {
    const n = total();
    if (!n) return 0;
    return manualTimeScale ? Math.max(1, Math.ceil(barsVisible)) : visibleCount();
  }
  function timeScaleValue() { return manualTimeScale ? barsVisible : Math.min(barsVisible, total()); }
  function windowRange() {
    const n = total();
    const count = visibleCount();
    if (!n || !count) return [0, 0];
    const end = clamp(Math.round(n - offsetBars), count, n);
    return [end - count, end];
  }
  function clampOffset(count = visibleCount()) {
    const n = total();
    const maxOffset = Math.max(0, n - count);
    const slack = Math.max(count, timeSlots()) * 0.75;
    offsetBars = clamp(offsetBars, -slack, maxOffset + slack);
  }
  function gapBars() {
    return RIGHT_GAP_BARS * (1 - clamp(offsetBars / RIGHT_GAP_BARS, 0, 1));
  }
  function priceBand(plot) {
    const frameHeight = Math.max(1, plot.bottom - plot.top);
    const area = frameHeight;
    const top = plot.top + area * TOP_MARGIN;
    const bottom = Math.max(top + 1, plot.bottom - area * BOTTOM_MARGIN);
    return { top, bottom, height: Math.max(1, bottom - top) };
  }
  function fittedRange(start, end) {
    const all = snapshot.candles || [];
    let low = Infinity;
    let high = -Infinity;
    for (let i = start; i < end; i += 1) {
      const c = all[i];
      if (!c) continue;
      if (Number.isFinite(c.l)) low = Math.min(low, c.l);
      if (Number.isFinite(c.h)) high = Math.max(high, c.h);
    }
    if (!Number.isFinite(low) || !Number.isFinite(high)) return null;
    if (high - low < 1e-9) {
      const pad = high !== 0 ? Math.abs(high) * 0.001 : 1e-4;
      low -= pad; high += pad;
    }
    const margin = (high - low) * 0.08;
    return { low: low - margin, high: high + margin };
  }
  /** Lowest and highest price the drawn tools anchor to, or null when nothing does. */
  function drawingAnchorRange() {
    let low = Infinity;
    let high = -Infinity;
    for (const d of drawings) {
      if (!d || d.tool === 'v') continue;
      const prices = [d.p1, d.p2, d.stopPrice];
      if (Array.isArray(d.points)) for (const pt of d.points) prices.push(pt.p);
      if (d.tool === 'channel' && Number.isFinite(d.channelWidth)) prices.push(d.p1 - d.channelWidth, d.p2 - d.channelWidth);
      for (const price of prices) {
        if (Number.isFinite(price)) { low = Math.min(low, price); high = Math.max(high, price); }
      }
    }
    return Number.isFinite(low) ? { low, high } : null;
  }
  function activeRange() {
    const [start, end] = windowRange();
    const fitted = fittedRange(start, end) || { low: 0, high: 1 };
    if (fitDrawings) {
      const anchors = drawingAnchorRange();
      if (anchors) {
        let low = Math.min(fitted.low, anchors.low);
        let high = Math.max(fitted.high, anchors.high);
        if (high - low < 1e-9) {
          const pad = Math.abs(high) * 0.001 || 1e-4;
          low -= pad; high += pad;
        } else {
          const pad = (high - low) * 0.04;
          low -= pad; high += pad;
        }
        fitted.low = low; fitted.high = high;
      }
    }
    const span = userSpan ?? Math.max(1e-9, fitted.high - fitted.low);
    const mid = userMid ?? (fitted.low + fitted.high) / 2;
    return { low: mid - span / 2, span, fitted };
  }
  function resetView() {
    // Keep the requested default even if the first feed is empty or partial.
    barsVisible = 70;
    manualTimeScale = false;
    offsetBars = 0;
    pendingOffset = null;
    userSpan = null;
    userMid = null;
  }

  function makeGeometry(width, height) {
    const plot = {
      left: 8,
      right: Math.max(20, width - AXIS_WIDTH),
      top: 8,
      bottom: Math.max(20, height - TIME_HEIGHT),
    };
    plot.width = Math.max(10, plot.right - plot.left);
    plot.height = Math.max(10, plot.bottom - plot.top);
    const [start, end] = windowRange();
    const count = Math.max(1, end - start);
    const slots = Math.max(count, timeSlots());
    const slot = plot.width / (slots + gapBars());
    const shift = start - (total() - slots - offsetBars);
    const band = priceBand(plot);
    const { low, span, fitted } = activeRange();
    const xAt = (index) => plot.left + slot * (index - start + 0.5 + shift);
    const yAt = (price) => band.bottom - ((price - low) / span) * band.height;
    const indexForTime = (time) => {
      const all = snapshot.candles || [];
      if (!all.length) return 0;
      if (time <= all[0].t) return (time - all[0].t) / intervalMs();
      const last = all.length - 1;
      if (time >= all[last].t) return last + (time - all[last].t) / intervalMs();
      let lo = 0; let hi = last;
      while (lo < hi) {
        const mid = (lo + hi + 1) >> 1;
        if (all[mid].t <= time) lo = mid; else hi = mid - 1;
      }
      const a = all[lo]; const b = all[Math.min(last, lo + 1)];
      const frac = b.t === a.t ? 0 : (time - a.t) / (b.t - a.t);
      return lo + clamp(frac, 0, 1);
    };
    const timeForIndex = (index) => {
      const all = snapshot.candles || [];
      if (!all.length) return 0;
      const i = clamp(Math.floor(index), 0, all.length - 1);
      const j = clamp(i + 1, 0, all.length - 1);
      const frac = index - i;
      if (index < 0) return all[0].t + index * intervalMs();
      if (index > all.length - 1) return all[all.length - 1].t + (index - (all.length - 1)) * intervalMs();
      return all[i].t + (all[j].t - all[i].t) * frac;
    };
    const xOfTime = (time) => xAt(indexForTime(time));
    return { plot, band, start, end, count, slot, shift, low, span, fitted, xAt, yAt, xOfTime, timeForIndex, indexForTime };
  }

  function pointOf(x, y) {
    if (!geometry || total() < 2) return null;
    const { plot, band, start, slot, shift, low, span, timeForIndex } = geometry;
    const index = start + (x - plot.left) / slot - 0.5 - shift;
    const price = low + ((band.bottom - clamp(y, plot.top, plot.bottom)) / band.height) * span;
    return { t: Math.round(timeForIndex(index)), p: price };
  }
  function regionOf(x, y) {
    if (!geometry) return 'plot';
    if (x >= geometry.plot.right) return 'price';
    if (y >= geometry.plot.bottom) return 'time';
    return 'plot';
  }

  function applyTimeScale(newCountRaw, anchorBar, pivotFraction) {
    pendingOffset = null; // The user's new zoom supersedes any pending pan.
    const n = total();
    if (!n) return;
    const { low, span } = activeRange();
    userSpan = span; userMid = low + span / 2;
    barsVisible = clamp(newCountRaw, Math.min(MIN_BARS, n), Math.max(MAX_TIME_SLOTS, n));
    manualTimeScale = true;
    const count = timeSlots();
    // xAt() also includes the half-slot and a right-hand gap that shrinks as
    // the user pans away from the latest bar. Solve for the new offset in all
    // three gap regions so the candle under the pointer stays anchored.
    const base = n - count - 0.5 + pivotFraction * count - anchorBar;
    if (base + pivotFraction * RIGHT_GAP_BARS <= 0) {
      offsetBars = base + pivotFraction * RIGHT_GAP_BARS;
    } else if (base >= RIGHT_GAP_BARS) {
      offsetBars = base;
    } else {
      offsetBars = (base + pivotFraction * RIGHT_GAP_BARS) / (1 + pivotFraction);
    }
    clampOffset(visibleCount());
  }
  function pivotOf(x) {
    const count = timeSlots();
    const fraction = clamp((x - geometry.plot.left) / geometry.plot.width, 0, 1);
    const anchor = total() - count - offsetBars - 0.5 + fraction * (count + gapBars());
    return { anchor, fraction };
  }
  function zoomTime(ratio, pivotX) {
    if (!geometry || !(ratio > 0)) return;
    const { anchor, fraction } = pivotOf(pivotX);
    applyTimeScale(timeScaleValue() / ratio, anchor, fraction);
  }
  function zoomTimeFromDrag(dx, pivotX) {
    if (!geometry || !dx) return;
    const { anchor, fraction } = pivotOf(pivotX);
    applyTimeScale(timeScaleValue() * Math.exp(dx * 0.006), anchor, fraction);
  }
  function scalePrice(dy, pivotY) {
    if (!geometry || dy === 0) return;
    const { low, span, fitted } = activeRange();
    const fittedSpan = Math.max(1e-9, fitted.high - fitted.low);
    const factor = Math.exp(dy * 0.006);
    const newSpan = clamp(span * factor, fittedSpan * 0.02, fittedSpan * 10000);
    const fraction = (geometry.band.bottom - clamp(pivotY, geometry.plot.top, geometry.plot.bottom)) / geometry.band.height;
    const pivotPrice = low + fraction * span;
    const newLow = pivotPrice - fraction * newSpan;
    userSpan = newSpan;
    userMid = newLow + newSpan / 2;
  }
  function pan(dx, dy) {
    if (!geometry) return;
    if (dx !== 0) {
      pendingOffset = null;
      const count = visibleCount();
      const n = total();
      const maxOffset = Math.max(0, n - count);
      const slack = Math.max(count, timeSlots()) * 0.75;
      offsetBars = clamp(offsetBars + dx / geometry.slot, -slack, maxOffset + slack);
    }
    if (dy !== 0) {
      const { low, span } = activeRange();
      const newLow = low + (dy * span) / geometry.band.height;
      userSpan = span;
      userMid = newLow + span / 2;
    }
  }

  function localPoint(event) {
    // In layout px, the space the drawing code speaks. A UI scale (a
    // television's CSS zoom) makes the window's px and the stylesheet's px
    // differ; `layoutPoint` converts the pointer into the canvas's own px.
    return layoutPoint(event, canvas);
  }
  function pushHistory() { drawingHistory.record(drawings); }
  /**
   * What the canvas paints right now: stored drawings with an in-flight edit
   * applied, the note being typed, and the draft being drawn. Split view mirrors
   * exactly this list onto the sibling panes while a gesture is still moving.
   */
  function visualDrawings() {
    const changed = editDraft ? new Map(editDraft.map(d => [d.id, d])) : null;
    let base = changed ? drawings.map(d => changed.get(d.id) || d) : drawings;
    const typing = textSession?.draft || null;
    if (typing && textSession.mode === 'edit') {
      base = base.map(d => (d.id === typing.id ? { ...d, text: typing.text, ...textStyle(typing), color: typing.color } : d));
    } else if (typing && typing.text.trim()) base = [...base, typing];
    return draft ? [...base, draft] : base;
  }
  // A drag reports itself once per animation frame, not once per pointermove:
  // the sibling panes only ever paint at frame rate anyway.
  let liveActive = false;
  let liveQueued = false;
  function queueLiveDrawings() {
    if (!onDrawingsLive || liveQueued) return;
    liveActive = true;
    liveQueued = true;
    window.requestAnimationFrame(() => {
      liveQueued = false;
      if (!liveActive) return;
      onDrawingsLive(visualDrawings().map((d) => ({ ...d })));
    });
  }
  /** A cancelled gesture still owes the mirrors their final, draft-free list. */
  function endLiveDrawings() {
    if (!liveActive) return;
    liveActive = false;
    onDrawingsLive?.(drawings.map((d) => ({ ...d })));
  }
  function emitDrawings() {
    dropOrphanText();
    liveActive = false;
    onDrawingsChange?.(drawings.map((d) => ({ ...d })));
    schedule();
  }
  function newId() {
    return `web-${Date.now().toString(36)}-${Math.random().toString(36).slice(2, 8)}`;
  }
function buildDrawing(kind, a, b) {
  const base = { id: newId(), tool: kind, color: drawColor, width: drawWidth, dash: drawDash, ...drawingStyles.tools[kind], t1: a.t, p1: a.p, t2: b.t, p2: b.p };
    if (isPosition(kind)) return { ...base, ...positionLevels(kind, a.p, b.p, geometry.span * 0.12) };
    if (kind === 'h') return { ...base, t2: a.t, p1: b.p, p2: b.p };
    if (kind === 'v') return { ...base, t1: b.t, t2: b.t };
    return base;
  }

  /** The start of a note's baseline, in the coordinates of the editor's host. */
  function textAnchor(d) {
    if (!geometry) return null;
    const x = geometry.xOfTime(d.t1), y = geometry.yAt(d.p1);
    if (!Number.isFinite(x) || !Number.isFinite(y)) return null;
    return hostPoint(x, y);
  }
  function hostPoint(x, y) {
    // Both rects in layout px, so the anchor lands on the note under any UI scale.
    const box = layoutRect(canvas), frame = layoutRect(textHost);
    return {
      x: x + box.left - frame.left - textHost.clientLeft + textHost.scrollLeft,
      y: y + box.top - frame.top - textHost.clientTop + textHost.scrollTop,
    };
  }
  /** Copies what the card holds onto the note being typed. */
  function applyTextValue(session, value) {
    const d = session.draft;
    d.text = String(value.text ?? '').slice(0, TEXT_NOTE_LIMIT);
    Object.assign(d, textStyle(value));
    // The swatch has to show some colour for a note that only follows the theme
    // accent. Showing it is not choosing it: the colour is stored only once the
    // user picks a different one.
    const picked = hexColor(value.color);
    if (picked && picked !== session.initial.color) d.color = picked;
    else if (session.ownColor === undefined) delete d.color;
    else d.color = session.ownColor;
  }
  /** A fresh session around `draft` (a copy the card is free to change). */
  function textSessionFor(mode, draft) {
    const color = hexColor(draft.color) || hexColor(style.accent) || hexColor(drawColor) || '#f0b90b';
    return { mode, id: draft.id, draft, ownColor: draft.color, initial: { text: String(draft.text || ''), ...textStyle(draft), color } };
  }
  /** Opens the card on `session`; a note still being typed is kept first. */
  function beginText(session, { autofocus = true } = {}) {
    finishText();
    const at = textAnchor(session.draft);
    if (!at) return false;
    textSession = session;
    textEditor.open({ ...session.initial, x: at.x, y: at.y, mode: session.mode, autofocus });
    schedule();
    return true;
  }
  /** Keeps the note being typed, or drops it when it is still blank. */
  function finishText() {
    if (textEditor.isOpen()) textEditor.finish();
    textSession = null;
  }
  /** Drops the note being typed without storing anything. */
  function discardText() {
    if (!textSession && !textEditor.isOpen()) return;
    textSession = null;
    textEditor.dismiss();
    schedule();
  }
  /** An edit cannot outlive its note (deleted, undone, or replaced by a sync). */
  function dropOrphanText() {
    if (textSession?.mode === 'edit' && !drawings.some(d => d.id === textSession.id && d.tool === 'text')) discardText();
  }
  function commitText(value) {
    const session = textSession;
    textSession = null;
    if (!session) return;
    applyTextValue(session, value);
    const typed = session.draft;
    const next = { text: typed.text.trim(), ...textStyle(typed), color: hexColor(value.color) || session.initial.color };
    // Only what the user actually changed is written — onto the note, and as the
    // style the next note starts with (the same rule as the drawing menu).
    const patch = {};
    for (const key of ['text', ...TEXT_STYLE_KEYS]) if (next[key] !== session.initial[key]) patch[key] = next[key];
    const remembered = Object.fromEntries(TEXT_STYLE_KEYS.filter(key => key in patch).map(key => [key, patch[key]]));
    if (Object.keys(remembered).length) {
      drawingStyles.tools.text = { ...drawingStyles.tools.text, ...remembered };
      saveDrawingStyles();
    }
    if (session.mode === 'new') {
      if (!next.text) { schedule(); return; }
      pushHistory();
      const drawing = { ...typed, text: next.text };
      drawings.push(drawing);
      setSelection([drawing.id], drawing.id, 'draw');
      emitDrawings();
      return;
    }
    const current = drawings.find(d => d.id === session.id && d.tool === 'text');
    if (!current || !next.text || !Object.keys(patch).length) { schedule(); return; }
    pushHistory();
    drawings = drawings.map(d => (d.id === current.id ? { ...d, ...patch } : d));
    // `edit`, not `tap`: the note changed, but nobody asked for its menu.
    if (selectedIds.has(current.id)) notifySelection('edit');
    emitDrawings();
  }
  /** Opens the card on a stored note. */
  function editTextById(id) {
    const target = drawings.find(d => d.id === id && d.tool === 'text');
    if (!target) return false;
    return beginText(textSessionFor('edit', { ...target }));
  }

  function selectedDrawing() { return drawings.find((drawing) => drawing.id === selectedId) || null; }
  function selectedDrawings() { return drawings.filter(d => selectedIds.has(d.id)); }
  /**
   * Why the selection changed, so the floating drawing menu knows whether to
   * open. `press` is a pointer going down on a drawing (which may still turn
   * into a drag or a resize), `edit` is a finished move/resize, `draw` is a
   * freshly placed tool and `tap` is the deliberate single click on a tool.
   * Only `tap` opens the menu: the menu used to pop up on every first draw and
   * on every resize, covering the candles the user was dragging.
   */
  function notifySelection(reason = 'tap', anchor = null) { onSelectionChange?.(selectedDrawing(), selectedDrawings(), reason, anchor); }
  function setSelection(ids, preferred = null, reason = 'tap', anchor = null) {
    selectedIds = expandSelection(drawings, ids);
    selectedId = preferred && selectedIds.has(preferred) ? preferred : [...selectedIds][0] || null;
    notifySelection(reason, anchor);
    schedule();
  }
  function selectDrawing(drawing, additive = false, reason = 'tap', anchor = null) {
    if (!drawing) return setSelection([]);
    if (additive) return setSelection(toggleUnit(drawings, selectedIds, drawing.id), drawing.id, reason, anchor);
    if (!selectedIds.has(drawing.id)) return setSelection(unitIds(drawings, drawing.id), drawing.id, reason, anchor);
    selectedId = drawing.id;
    notifySelection(reason, anchor); schedule();
  }
  function handles(d, includeLocked = false) {
    if (!geometry || !d || (d.locked && !includeLocked)) return [];
    const { xOfTime, yAt, plot } = geometry;
    const x1 = xOfTime(d.t1), x2 = xOfTime(d.t2), y1 = yAt(d.p1), y2 = yAt(d.p2);
    if (d.tool === 'h') return [{ part: 'h', x: clamp(x1, plot.left + 10, plot.right - 10), y: y1 }];
    if (d.tool === 'v') return [{ part: 'v', x: x1, y: clamp(y1, plot.top + 10, plot.bottom - 10) }];
    if (isPosition(d.tool) && Number.isFinite(d.stopPrice)) return [
      ...[['target', y2], ['stop', yAt(d.stopPrice)]].flatMap(([level, y]) => [
        { part: `position-${level}-start`, x: x1, y }, { part: `position-${level}-end`, x: x2, y },
      ]),
      { part: 'position-target', x: (x1 + x2) / 2, y: y2 },
      { part: 'position-stop', x: (x1 + x2) / 2, y: yAt(d.stopPrice) },
      { part: 'position-start', x: x1, y: y1 }, { part: 'position-end', x: x2, y: y1 },
    ];
    if (d.tool === 'text') {
      ctx.save(); ctx.font = textFont(d);
      const width = ctx.measureText(d.text || '').width;
      ctx.restore();
      const rtl = /[\u0590-\u08ff]/.test(d.text || '');
      return [{ part: 'move', x: x1 + (rtl ? -width / 2 : width / 2), y: y1 - (Number(d.fontSize) || 16) / 2 }];
    }
    if (d.tool === 'brush') {
      const points = d.points || [];
      if (!points.length) return [];
      const xs = points.map(pt => xOfTime(pt.t)), ys = points.map(pt => yAt(pt.p));
      return [{ part: 'brush-nw', x: Math.min(...xs), y: Math.min(...ys) },
        { part: 'brush-se', x: Math.max(...xs), y: Math.max(...ys) }];
    }
    const corners = d.tool === 'rect' || d.tool === 'ellipse' || d.tool === 'fib';
    const result = [];
    if (d.tool === 'rect') result.push(
      { part: 'edge-left', x: Math.min(x1, x2), y: (y1 + y2) / 2 },
      { part: 'edge-right', x: Math.max(x1, x2), y: (y1 + y2) / 2 },
      { part: 'edge-top', x: (x1 + x2) / 2, y: Math.min(y1, y2) },
      { part: 'edge-bottom', x: (x1 + x2) / 2, y: Math.max(y1, y2) },
    );
    if (d.tool === 'channel') {
      const offset = Number.isFinite(d.channelWidth) ? d.channelWidth : (y2 - y1) * 0.5 || 24;
      const midX = (x1 + x2) / 2, midY = (y1 + y2) / 2;
      result.push(
        { part: 'channel-up', x: midX, y: midY - offset },
        { part: 'channel-down', x: midX, y: midY + offset },
      );
    }
    result.push({ part: 'a', x: x1, y: y1 }, { part: 'b', x: x2, y: y2 });
    if (corners) result.push({ part: 'ab', x: x1, y: y2 }, { part: 'ba', x: x2, y: y1 });
    return result;
  }

  /**
   * The full Target/Stop edge of a position under the pointer — a drag target in any
   * state, not just the midpoint handle of a selected drawing. Returns the nearest
   * edge within a finger-sized band, top edge (target) or bottom edge (stop).
   */
  function positionLineAt(x, y) {
    if (!geometry) return null;
    const tolerance = 11;
    let best = null;
    let bestDistance = tolerance;
    for (const d of drawings.slice().reverse()) {
      if (!selectedIds.has(d.id) || !isPosition(d.tool) || d.locked || !Number.isFinite(d.stopPrice)) continue;
      const x1 = geometry.xOfTime(d.t1), x2 = geometry.xOfTime(d.t2);
      const left = Math.min(x1, x2) - 2, right = Math.max(x1, x2) + 2;
      if (x < left || x > right) continue;
      for (const [part, price] of [['position-target', d.p2], ['position-stop', d.stopPrice]]) {
        const distance = Math.abs(y - geometry.yAt(price));
        if (distance <= bestDistance) { bestDistance = distance; best = { drawing: d, part }; }
      }
    }
    return best;
  }

  // A time-space rectangle may occupy less than one screen pixel after it is
  // mirrored onto a coarser timeframe. Keep a small on-screen footprint so the
  // shared drawing remains visible and its outline does not collapse to a dot.
  const MIN_VISIBLE_RECT_WIDTH = 4;
  function rectXBounds(d) {
    const x1 = geometry.xOfTime(d.t1), x2 = geometry.xOfTime(d.t2);
    let left = Math.min(x1, x2), right = Math.max(x1, x2);
    if (!Number.isFinite(left) || !Number.isFinite(right) || right - left >= MIN_VISIBLE_RECT_WIDTH) return { left, right };
    const center = (left + right) / 2;
    left = center - MIN_VISIBLE_RECT_WIDTH / 2;
    right = center + MIN_VISIBLE_RECT_WIDTH / 2;
    return { left, right };
  }

  /**
   * The whole top/bottom/left/right edge of a rectangle under the pointer — the
   * same finger-sized drag target the position bands get, in any state and not
   * only when the drawing is selected. Returns the nearest edge part.
   */
  function rectEdgeAt(x, y) {
    if (!geometry) return null;
    const tolerance = 10;
    let best = null;
    let bestDistance = tolerance;
    for (const d of drawings.slice().reverse()) {
      if (!selectedIds.has(d.id) || d.locked || d.tool !== 'rect') continue;
      const { left, right } = rectXBounds(d);
      const y1 = geometry.yAt(d.p1), y2 = geometry.yAt(d.p2);
      const top = Math.min(y1, y2), bottom = Math.max(y1, y2);
      // Which edges are within reach on each axis. A point near a corner is
      // within reach of one vertical *and* one horizontal edge, and that pair is
      // what makes a corner drag resize both ways at once.
      const nearTop = Math.abs(y - top) <= tolerance;
      const nearBottom = Math.abs(y - bottom) <= tolerance;
      const nearLeft = Math.abs(x - left) <= tolerance;
      const nearRight = Math.abs(x - right) <= tolerance;
      const inX = x >= left - tolerance && x <= right + tolerance;
      const inY = y >= top - tolerance && y <= bottom + tolerance;
      // Corners first: they are the only handles that move two axes, so they
      // must win over the single-edge answer they would otherwise produce.
      // `left`/`right` name the *time* ends of the first anchor, matching the
      // `edge-left requires t1 <= t2` convention in editDrawing.
      const corners = [];
      if (inX && inY) {
        if (nearTop && nearLeft) corners.push(['rect-top-left', Math.hypot(x - left, y - top)]);
        if (nearTop && nearRight) corners.push(['rect-top-right', Math.hypot(x - right, y - top)]);
        if (nearBottom && nearLeft) corners.push(['rect-bottom-left', Math.hypot(x - left, y - bottom)]);
        if (nearBottom && nearRight) corners.push(['rect-bottom-right', Math.hypot(x - right, y - bottom)]);
      }
      for (const [part, distance] of corners) {
        if (distance <= bestDistance) { bestDistance = distance; best = { drawing: d, part }; }
      }
      if (corners.length) continue;
      if (inX) {
        for (const [part, distance] of [['edge-top', Math.abs(y - top)], ['edge-bottom', Math.abs(y - bottom)]]) {
          if (distance <= bestDistance) { bestDistance = distance; best = { drawing: d, part }; }
        }
      }
      if (inY) {
        for (const [part, distance] of [['edge-left', Math.abs(x - left)], ['edge-right', Math.abs(x - right)]]) {
          if (distance <= bestDistance) { bestDistance = distance; best = { drawing: d, part }; }
        }
      }
    }
    return best;
  }


  /**
   * The whole left/right time edge of a LONG/SHORT position under the pointer —
   * the same finger-sized drag target the rectangle's vertical edges get, in any
   * state and not only when the drawing is selected. Drags start the existing
   * 'position-start' (t1) / 'position-end' (t2) edit gesture.
   */
  function positionXEdgeAt(x, y) {
    if (!geometry) return null;
    const tolerance = 10;
    let best = null;
    let bestDistance = tolerance;
    for (const d of drawings.slice().reverse()) {
      if (!selectedIds.has(d.id) || !isPosition(d.tool) || d.locked || !Number.isFinite(d.stopPrice)) continue;
      const x1 = geometry.xOfTime(d.t1), x2 = geometry.xOfTime(d.t2);
      const ys = [geometry.yAt(d.p1), geometry.yAt(d.p2), geometry.yAt(d.stopPrice)];
      const top = Math.min(...ys) - tolerance, bottom = Math.max(...ys) + tolerance;
      if (y < top || y > bottom) continue;
      for (const [part, candidate] of [['position-start', x1], ['position-end', x2]]) {
        const distance = Math.abs(x - candidate);
        if (distance <= bestDistance) { bestDistance = distance; best = { drawing: d, part }; }
      }
    }
    return best;
  }

  /**
   * Edges resize; the interior (including the entry line) moves the entire box.
   * Never remap an interior press to a distant resize edge.
   */
  function positionAreaAt(x, y) {
    if (!geometry) return null;
    const selected = drawings.slice().reverse().filter((d) =>
      selectedIds.has(d.id) && isPosition(d.tool) && !d.locked && Number.isFinite(d.stopPrice));
    for (const d of selected) {
      const x1 = geometry.xOfTime(d.t1), x2 = geometry.xOfTime(d.t2);
      const left = Math.min(x1, x2), right = Math.max(x1, x2);
      const levels = [
        ['position-target', geometry.yAt(d.p2)],
        ['position-entry', geometry.yAt(d.p1)],
        ['position-stop', geometry.yAt(d.stopPrice)],
      ];
      const top = Math.min(...levels.map(([, levelY]) => levelY));
      const bottom = Math.max(...levels.map(([, levelY]) => levelY));
      if (x < left || x > right || y < top || y > bottom) continue;
      return { drawing: d, part: 'move' };
    }
    return null;
  }

  /**
   * The cursor shown while hovering a draggable handle. The handles themselves
   * are invisible on the web — the cursor is the only affordance — so every
   * hit-tested part maps to a direction-aware resize cursor.
   */
  function resizeCursor(part, d) {
    if (/^position-(target|stop)-(start|end)$/.test(part)) {
      if (!geometry || !d) return 'nwse-resize';
      const [, level, edge] = part.split('-');
      const leftEdge = (d.t1 <= d.t2) === (edge === 'start');
      const aboveEntry = (level === 'target' ? d.p2 : d.stopPrice) > d.p1;
      return leftEdge === aboveEntry ? 'nwse-resize' : 'nesw-resize';
    }
    if (part === 'move') return 'move';
    if (part === 'edge-left' || part === 'edge-right' || part === 'position-start' || part === 'position-end' || part === 'v' ||
        part === 'group-left' || part === 'group-right') return 'ew-resize';
    if (part === 'edge-top' || part === 'edge-bottom' || part === 'h' || part.startsWith('position-') || part === 'channel-up' || part === 'channel-down' ||
        part === 'group-top' || part === 'group-bottom') return 'ns-resize';
    // Corner handles resize on both axes, so they get the diagonal cursor that
    // says so — a box's own corners, not just a group frame's.
    if (part === 'rect-top-left' || part === 'rect-bottom-right') return 'nwse-resize';
    if (part === 'rect-top-right' || part === 'rect-bottom-left') return 'nesw-resize';
    if (part === 'brush-nw' || part === 'brush-se') return 'nwse-resize';
    if (part === 'group-top-left' || part === 'group-bottom-right') return 'nwse-resize';
    if (part === 'group-top-right' || part === 'group-bottom-left') return 'nesw-resize';
    if (part === 'a' || part === 'b' || part === 'ab' || part === 'ba') {
      if (!geometry || !d) return 'nwse-resize';
      const { xOfTime, yAt } = geometry;
      const sameDiagonal = (xOfTime(d.t2) - xOfTime(d.t1)) * (yAt(d.p2) - yAt(d.p1)) >= 0;
      const aIsFirst = part === 'a' || part === 'b';
      return (sameDiagonal === aIsFirst) ? 'nwse-resize' : 'nesw-resize';
    }
    return 'move';
  }

  /** The resize cursor for the handle under p, or null when none is hovered. Mirrors the pointerdown hit-test. */
  function handleCursorAt(p, shiftKey) {
    if (tool !== 'none' || multiSelectMode || shiftKey) return null;
    const chosen = selectedDrawings();
    if (chosen.some(d => d.locked)) return null;
    if (chosen.length > 1) {
      const frame = groupFrame(chosen);
      const groupHandle = frame?.anchors.map(h => ({ ...h, distance: Math.hypot(p.x - h.x, p.y - h.y) }))
        .filter(h => h.distance <= 13).sort((a, b) => a.distance - b.distance)[0];
      if (groupHandle) return resizeCursor(groupHandle.part, null);
      return null;
    }
    if (chosen.length === 1) {
      const selected = chosen[0];
      const handle = handles(selected).map(h => ({ ...h, distance: Math.hypot(p.x - h.x, p.y - h.y) }))
        .filter(h => h.distance <= 13).sort((a, b) => a.distance - b.distance)[0];
      if (handle) return resizeCursor(handle.part, selected);
      const edge = positionLineAt(p.x, p.y) || positionXEdgeAt(p.x, p.y);
      if (edge) return resizeCursor(edge.part, selected);
      if (positionAreaAt(p.x, p.y)) return 'move';
    }
    return null;
  }
  // The frame is calculated in time/price, then projected with the candle viewport.
  function groupFrame(items) {
    if (!geometry || items.length < 2) return null;
    const bounds = drawingBounds(items);
    if (!bounds) return null;
    const left = geometry.xOfTime(bounds.minT), right = geometry.xOfTime(bounds.maxT);
    const top = geometry.yAt(bounds.maxP), bottom = geometry.yAt(bounds.minP);
    const x = (left + right) / 2, y = (top + bottom) / 2;
    const horizontal = bounds.maxT > bounds.minT, vertical = bounds.maxP - bounds.minP > 1e-12;
    const anchors = [];
    if (horizontal) anchors.push({ part: 'group-left', x: left, y }, { part: 'group-right', x: right, y });
    if (vertical) anchors.push({ part: 'group-top', x, y: top }, { part: 'group-bottom', x, y: bottom });
    if (horizontal && vertical) anchors.push(
      { part: 'group-top-left', x: left, y: top }, { part: 'group-top-right', x: right, y: top },
      { part: 'group-bottom-left', x: left, y: bottom }, { part: 'group-bottom-right', x: right, y: bottom },
    );
    return { bounds, left, right, top, bottom, anchors };
  }
  function deleteSelected() {
    const chosen = selectedDrawings();
    if (!chosen.length || chosen.some(d => d.locked)) return;
    pushHistory();
    drawings = drawings.filter(d => !selectedIds.has(d.id));
    selectDrawing(null);
    emitDrawings();
  }

  /**
   * The box under the pointer, with everything a floating alert menu needs.
   *
   * `id`/`tool`/`locked` identify a drawn rectangle so the menu can act on it
   * (alert, lock, delete) without guessing from price levels; indicator boxes
   * have no drawing behind them and only expose their levels.
   */
  const boxOf = (d) => ({ top: Math.max(d.p1, d.p2), bottom: Math.min(d.p1, d.p2), source: 'drawing',
    id: d.id, tool: d.tool, locked: !!d.locked });
  const levelOf = (d) => (d.tool === 'h'
    ? { kind: 'horizontal', price: d.p1, id: d.id, tool: 'h', locked: !!d.locked }
    : { kind: 'vertical', time: d.t1, id: d.id, tool: 'v', locked: !!d.locked });
  function boxAtPoint(x, y) {
    if (!geometry || regionOf(x, y) !== 'plot') return null;
    const { xOfTime, yAt, plot } = geometry;
    const contains = (left, right, top, bottom) =>
      x >= Math.min(left, right) && x <= Math.max(left, right) && y >= Math.min(top, bottom) && y <= Math.max(top, bottom);
    for (const d of [...drawings].reverse()) {
      if (d.tool !== 'rect') continue;
      const { left, right } = rectXBounds(d);
      if (contains(left, right, yAt(d.p1), yAt(d.p2))) return boxOf(d);
    }
    for (const box of [...(insights.boxes || [])].reverse()) {
      const right = box.extendRight || box.rightTime >= Number.MAX_SAFE_INTEGER / 8 ? plot.right : xOfTime(box.rightTime);
      if (Number.isFinite(box.top) && Number.isFinite(box.bottom) && contains(xOfTime(box.leftTime), right, yAt(box.top), yAt(box.bottom)))
        return { top: Math.max(box.top, box.bottom), bottom: Math.min(box.top, box.bottom), source: 'indicator',
          id: null, tool: 'rect', locked: true };
    }
    return null;
  }

  /**
   * The level under the pointer: a horizontal level is a price, a vertical level
   * is a moment in time. Neither is a box, so both come back through `onLevel`;
   * the menu that opens decides which kind of alert the level can carry.
   */
  function levelAtPoint(x, y) {
    if (!geometry || regionOf(x, y) !== 'plot') return null;
    const { xOfTime, yAt } = geometry;
    const near = 10;
    for (const d of [...drawings].reverse()) {
      if (d.tool === 'h') {
        const ly = yAt(d.p1);
        if (Math.abs(y - ly) <= near) return levelOf(d);
      } else if (d.tool === 'v') {
        const lx = xOfTime(d.t1);
        if (Math.abs(x - lx) <= near) return levelOf(d);
      }
    }
    return null;
  }

  /** Draw the armed time alerts as vertical rules in the plot. */
  function drawTimeAlerts() {
    if (!geometry) return;
    const { plot, xOfTime } = geometry;
    ctx.save();
    ctx.beginPath(); ctx.rect(plot.left, plot.top, plot.width, plot.height); ctx.clip();
    ctx.font = font(10.5, 600);
    timeAlerts.forEach((entry) => {
      const time = Number(entry.triggerTime);
      if (!Number.isFinite(time)) return;
      const x = xOfTime(time);
      if (!Number.isFinite(x) || x < plot.left - 1 || x > plot.right + 1) return;
      const color = entry.color || style.timeAlert || TIME_ALERT_COLOR;
      ctx.strokeStyle = color;
      ctx.fillStyle = color;
      ctx.lineWidth = 1;
      ctx.setLineDash([3, 3]);
      ctx.beginPath(); ctx.moveTo(x, plot.top); ctx.lineTo(x, plot.bottom); ctx.stroke();
      ctx.setLineDash([]);
      const label = `⏱ ${entry.label || timeAlertLabel(time, snapshot.interval)}`;
      const width = ctx.measureText(label).width + 10;
      const left = clamp(x + 3, plot.left, Math.max(plot.left, plot.right - width));
      ctx.globalAlpha = 0.14;
      ctx.fillRect(left, plot.top + 4, width, 15);
      ctx.globalAlpha = 1;
      ctx.fillText(label, left + 5, plot.top + 15);
    });
    ctx.restore();
  }

  function drawingEndPrice(d, anchor, shiftKey) {
    return shiftKey && ['trend', 'ray', 'line'].includes(d.tool) ? d.p1 : anchor.p;
  }

  canvas.addEventListener('pointerdown', (event) => {
    if (event.button !== undefined && event.button !== 0) return;
    canvas.focus({ preventScroll: true });
    const p = localPoint(event);
    pointers.set(event.pointerId, p);
    canvas.setPointerCapture?.(event.pointerId);
    if (pointers.size === 2) {
      const [a, b] = [...pointers.values()];
      pinch = { span: Math.max(1, Math.abs(a.x - b.x)), pivot: (a.x + b.x) / 2 };
      gesture = null;
      draft = null;
      awaitingSecondPoint = false;
      editDraft = null;
      return;
    }
    if (!geometry) return;
    if (alertMode) {
      const anchor = pointOf(p.x, p.y);
      if (anchor) draftPrice = anchor.p;
      gesture = { mode: 'alert' };
      schedule();
      return;
    }
    if (tool === 'erase') {
      const hit = hitTest(p.x, p.y);
      const unit = hit ? unitIds(drawings, hit.id) : [];
      if (unit.length && !drawings.some(d => unit.includes(d.id) && d.locked)) {
        pushHistory();
        drawings = drawings.filter(d => !unit.includes(d.id));
        setSelection([...selectedIds].filter(id => !unit.includes(id)));
        emitDrawings();
      }
      return;
    }
    if (tool === 'text') {
      const anchor = pointOf(p.x, p.y);
      const resetTextTool = () => {
        tool = 'none';
        awaitingSecondPoint = false;
        onToolChange?.('none');
      };
      // Text is a one-shot placement tool: this click always returns it to the
      // cursor, whether the note that follows is kept or cancelled. The reset
      // comes first on purpose — the tool rail answers it by putting every chart
      // back on the cursor, which must not happen to an editor that is open.
      resetTextTool();
      canvas.style.cursor = 'grab';
      if (!anchor) return;
      // The note is typed in a card beside this spot, not in a browser dialog.
      // The press must not hand the keyboard to the canvas behind that card.
      event.preventDefault();
      const blank = buildDrawing('text', anchor, anchor);
      const session = textSessionFor('new', { ...blank, text: '', ...textStyle(blank) });
      // A finger gets the keyboard on release: browsers only raise it from a
      // completed tap, and a caret that opens under a moving finger is useless.
      session.awaitingRelease = true;
      beginText(session, { autofocus: event.pointerType !== 'touch' });
      return;
    }
    if (tool !== 'none') {
      const anchor = pointOf(p.x, p.y);
      if (!anchor) return;
      const secondClick = awaitingSecondPoint && draft?.tool === tool;
      if (secondClick) {
        draft.t2 = anchor.t; draft.p2 = drawingEndPrice(draft, anchor, event.shiftKey);
        if (isPosition(draft.tool)) Object.assign(draft, positionLevels(draft.tool, draft.p1, anchor.p, geometry.span * 0.12));
      } else {
        draft = buildDrawing(tool, anchor, anchor);
        if (tool === 'brush') draft.points = [{ t: anchor.t, p: anchor.p }];
      }
      gesture = { mode: 'draw', x: p.x, y: p.y, moved: false, secondClick };
      schedule();
      return;
    }
    const noteHit = event.pointerType === 'touch' && !event.shiftKey && !multiSelectMode && !alertMode && !attachedTarget ? noteTargetAt(p) : null;
    if (noteHit) {
      gesture = { mode: 'note-anchor', x: p.x, y: p.y, moved: false, pressed: noteHit.id };
      return;
    }
    const region = regionOf(p.x, p.y);
    if (region === 'plot') {
      const selected = selectedDrawing();
      const originals = selectedDrawings();
      const canEditSelection = !event.shiftKey && !multiSelectMode && !originals.some(d => d.locked);
      const group = canEditSelection && originals.length > 1 ? groupFrame(originals) : null;
      const groupHandle = group?.anchors.map(h => ({ ...h, distance: Math.hypot(p.x - h.x, p.y - h.y) }))
        .filter(h => h.distance <= (event.pointerType === 'touch' ? 24 : 12)).sort((a, b) => a.distance - b.distance)[0];
      const threshold = event.pointerType === 'touch' ? 8 : 4;
      if (groupHandle) {
        gesture = { mode: 'edit', originals, part: groupHandle.part, bounds: group.bounds,
          start: pointOf(p.x, p.y), x: p.x, y: p.y, moved: false, threshold };
        schedule();
        return;
      }
      // Selected handles outrank every drawing body. They are the only way to
      // edit a tool; an unselected edge is just part of its body and can pan.
      const selectedHandle = canEditSelection && originals.length === 1
        ? handles(selected).map(h => ({ ...h, distance: Math.hypot(p.x - h.x, p.y - h.y) }))
          .filter(h => h.distance <= (event.pointerType === 'touch' ? 24 : 12))
          .sort((a, b) => a.distance - b.distance)[0]
        : null;
      if (selectedHandle) {
        gesture = { mode: 'edit', originals, part: selectedHandle.part,
          start: pointOf(p.x, p.y), x: p.x, y: p.y, moved: false, threshold };
        schedule();
        return;
      }
      const resizeHit = canEditSelection && originals.length === 1
        ? positionLineAt(p.x, p.y) || positionXEdgeAt(p.x, p.y) || rectEdgeAt(p.x, p.y) || positionAreaAt(p.x, p.y)
        : null;
      if (resizeHit) {
        gesture = { mode: 'edit', originals, part: resizeHit.part,
          start: pointOf(p.x, p.y), x: p.x, y: p.y, moved: false, threshold };
        schedule();
        return;
      }
      const stack = hitTest(p.x, p.y, true);
      // A note is painted over its containing rectangle. Its text is the visible
      // hit surface, so let it win even though the filled rectangle contains the
      // same point everywhere.
      const noteHit = !event.shiftKey && !multiSelectMode ? noteTargetAt(p) : null;
      if (noteHit) {
        const noteIndex = stack.findIndex(d => d.id === noteHit.id);
        if (noteIndex >= 0) stack.splice(noteIndex, 1);
        stack.unshift(noteHit);
      }
      const hit = stack[0] || null;
      if (hit) {
        const isSelected = selectedIds.has(hit.id);
        const editable = isSelected && !hit.locked && !multiSelectMode && !originals.some(d => d.locked);
        gesture = {
          mode: 'pending-drawing', hit, stack, x: p.x, y: p.y,
          threshold, action: editable ? 'move' : 'pan', moved: false,
          additive: event.shiftKey || multiSelectMode,
          originals: editable ? (originals.length ? originals : [hit]) : null,
          start: editable ? pointOf(p.x, p.y) : null,
        };
        canvas.focus({ preventScroll: true });
        canvas.style.cursor = editable ? 'move' : 'grab';
        schedule();
        return;
      }
      // Indicator boxes are not drawings, so they have no selection pass. Keep
      // their own hit target actionable: a deliberate tap opens the same object
      // menu as a drawn box, while pointermove still turns a drag into a pan.
      const box = boxAtPoint(p.x, p.y);
      const level = levelAtPoint(p.x, p.y);
      if (box || level) {
        const target = box || level;
        gesture = { mode: 'pick', x: p.x, y: p.y, locked: !!target.locked, pressed: target.id, box, level };
        canvas.style.cursor = 'grab';
        schedule();
        return;
      }
      // Defer deselection until pointer-up: an empty-space drag is a pan and
      // must preserve the current selection. A click alone clears it.
      gesture = { mode: 'pending-empty', x: p.x, y: p.y, threshold, moved: false };
      canvas.style.cursor = 'grab';
      return;
    }
    gesture = { mode: region, x: p.x, y: p.y };
    canvas.style.cursor = region === 'price' ? 'ns-resize' : region === 'time' ? 'ew-resize' : 'grabbing';
  });

  canvas.addEventListener('pointermove', (event) => {
    const p = localPoint(event);
    if (pointers.has(event.pointerId)) pointers.set(event.pointerId, p);
    cursor = p;
    if (pinch && pointers.size >= 2) {
      const [a, b] = [...pointers.values()];
      const span = Math.max(1, Math.abs(a.x - b.x));
      const pivot = (a.x + b.x) / 2;
      const ratio = clamp(span / pinch.span, 0.5, 2);
      if (Math.abs(ratio - 1) > 0.002) {
        zoomTime(ratio, pivot);
        pinch = { span, pivot };
      }
      schedule();
      return;
    }
    if (!geometry) { schedule(); return; }
    if (!gesture) {
      const noteHover = tool === 'none' && event.pointerType !== 'touch' ? noteTargetAt(p) : null;
      if (noteHover) showNote(noteHover);
      else delayHideNote();
      if (awaitingSecondPoint && draft && pointOf(p.x, p.y)) {
        const anchor = pointOf(p.x, p.y);
        draft.t2 = anchor.t; draft.p2 = drawingEndPrice(draft, anchor, event.shiftKey);
        if (isPosition(draft.tool)) Object.assign(draft, positionLevels(draft.tool, draft.p1, anchor.p, geometry.span * 0.12));
        queueLiveDrawings();
        schedule();
      }
      const region = regionOf(p.x, p.y);
      const handleCursor = handleCursorAt(p, event.shiftKey);
      const drawingHover = region === 'plot' && tool === 'none' ? hitTest(p.x, p.y) : null;
      const bodyCursor = drawingHover && selectedIds.has(drawingHover.id) && !drawingHover.locked ? 'move' : 'grab';
      canvas.style.cursor = noteHover ? 'text' : tool !== 'none' ? 'crosshair' : handleCursor ?? (region === 'price' ? 'ns-resize' : region === 'time' ? 'ew-resize' : bodyCursor);
      schedule();
      return;
    }
    if (gesture.mode === 'pending-drawing' || gesture.mode === 'pending-empty') {
      const distance = Math.hypot(p.x - gesture.x, p.y - gesture.y);
      if (distance < gesture.threshold) return;
      gesture.moved = true;
      if (gesture.mode === 'pending-drawing' && gesture.action === 'move' && gesture.start) {
        gesture = { ...gesture, mode: 'edit', part: 'move', moved: true };
        const point = pointOf(p.x, p.y);
        if (point) editDraft = gesture.originals.map(d => editDrawing(d, 'move', gesture.start, point));
        canvas.style.cursor = 'move';
      } else {
        const dx = p.x - gesture.x, dy = p.y - gesture.y;
        gesture = { mode: 'pan', x: p.x, y: p.y };
        pan(dx, dy);
        canvas.style.cursor = 'grabbing';
      }
      schedule();
      return;
    }
    if (gesture.mode === 'note-anchor') {
      if (Math.hypot(p.x - gesture.x, p.y - gesture.y) > 8) gesture.moved = true;
      return;
    }
    if (gesture.mode === 'pick') {
      // Dragging away from the drawing turns the tap into a normal chart pan.
      if (Math.hypot(p.x - gesture.x, p.y - gesture.y) > 5) {
        gesture = { mode: regionOf(gesture.x, gesture.y), x: gesture.x, y: gesture.y };
        canvas.style.cursor = 'grabbing';
      }
      return;
    }
    if (gesture.mode === 'edit') {
      if (Math.hypot(p.x - gesture.x, p.y - gesture.y) >= (gesture.threshold || 4)) gesture.moved = true;
      const point = pointOf(p.x, p.y);
      if (gesture.moved && point && gesture.start) {
        editDraft = gesture.part.startsWith('group-')
          ? resizeGroup(gesture.originals, gesture.bounds, gesture.part, point)
          : gesture.originals.map(d => editDrawing(d, gesture.part, gesture.start, point));
        queueLiveDrawings();
      }
      schedule();
      return;
    }
    if (gesture.mode === 'alert') {
      const anchor = pointOf(p.x, p.y);
      if (anchor) draftPrice = anchor.p;
      schedule();
      return;
    }
    if (gesture.mode === 'draw' && draft) {
      if (Math.hypot(p.x - gesture.x, p.y - gesture.y) >= (gesture.threshold || 4)) gesture.moved = true;
      const anchor = pointOf(p.x, p.y);
      if (anchor) {
        if (draft.tool === 'brush') draft.points.push({ t: anchor.t, p: anchor.p });
        else {
          draft.t2 = anchor.t; draft.p2 = drawingEndPrice(draft, anchor, event.shiftKey);
          if (isPosition(draft.tool)) Object.assign(draft, positionLevels(draft.tool, draft.p1, anchor.p, geometry.span * 0.12));
          if (draft.tool === 'h') { draft.p1 = anchor.p; draft.t2 = draft.t1; }
          if (draft.tool === 'v') { draft.t1 = anchor.t; draft.t2 = anchor.t; }
        }
        queueLiveDrawings();
      }
      schedule();
      return;
    }
    const dx = p.x - gesture.x;
    const dy = p.y - gesture.y;
    if (gesture.mode === 'price') scalePrice(dy, p.y);
    else if (gesture.mode === 'time') zoomTimeFromDrag(dx, p.x);
    else pan(dx, dy);
    gesture.x = p.x; gesture.y = p.y;
    schedule();
  });

  function cancelGesture() {
    pointers.clear();
    gesture = null;
    pinch = null;
    draft = null;
    awaitingSecondPoint = false;
    editDraft = null;
    draftPrice = null;
    endLiveDrawings();
  }

  function endPointer(event) {
    // A secondary-button release is not the end of a primary drawing drag.
    if (event.button !== undefined && event.button !== 0) return;
    pointers.delete(event.pointerId);
    if (pointers.size < 2) pinch = null;
    // Touch has no hover: a deliberate tap at the configured anchor opens
    // its editor, but a drag or multi-touch never edits the note.
    if (event.pointerType === 'touch' && gesture?.mode === 'note-anchor') {
      const target = drawings.find(item => item.id === gesture.pressed);
      if (!gesture.moved && !pinch && pointers.size === 0 && target) {
        showNote(target);
        if (!noteButton.hidden) noteButton.click();
      }
      gesture = null;
      schedule();
      return;
    }
    if (gesture?.mode === 'pending-drawing' || gesture?.mode === 'pending-empty') {
      const pending = gesture;
      const released = localPoint(event);
      if (Math.hypot(released.x - pending.x, released.y - pending.y) >= pending.threshold) {
        // A final pointer-up can be the first event beyond the threshold on
        // some touch engines. Classify it as a drag too; never turn it into a tap.
        if (pending.mode === 'pending-drawing' && pending.action === 'move' && pending.start) {
          gesture = { ...pending, mode: 'edit', part: 'move', moved: true };
          const point = pointOf(released.x, released.y);
          if (point) editDraft = gesture.originals.map(d => editDrawing(d, 'move', gesture.start, point));
        } else {
          pan(released.x - pending.x, released.y - pending.y);
          gesture = { mode: 'pan', x: released.x, y: released.y };
        }
      } else {
        gesture = null;
        if (pending.mode === 'pending-empty') {
          selectDrawing(null);
        } else {
          const stack = pending.stack || hitTest(pending.x, pending.y, true);
          const ids = stack.map(d => d.id);
          const now = window.performance.now();
          const sameStack = hitCycle && now - hitCycle.time < 1200
            && Math.hypot(pending.x - hitCycle.x, pending.y - hitCycle.y) <= (event.pointerType === 'touch' ? 12 : 5)
            && ids.length === hitCycle.ids.length && ids.every((id, i) => id === hitCycle.ids[i]);
          const index = ids.length > 1 && sameStack ? (hitCycle.index + 1) % ids.length : 0;
          hitCycle = { x: pending.x, y: pending.y, ids, index, time: now };
          const drawing = stack[index];
          if (drawing) {
            const interaction = { x: released.x, y: released.y };
            const wasSelected = selectedIds.has(drawing.id);
            // First click selects without opening a floating menu over the body;
            // a second deliberate click is the existing menu gesture. Shift-click
            // remains the explicit multi-select path; a drag never toggles it.
            const groupHasLock = unitIds(drawings, drawing.id).some(id => drawings.some(item => item.id === id && item.locked));
            selectDrawing(drawing, pending.additive, (wasSelected || groupHasLock || pending.additive) ? 'tap' : 'press', interaction);
            if ((wasSelected || drawing.locked) && drawing.tool === 'rect') onBoxAlert?.(boxOf(drawing), interaction);
            else if ((wasSelected || drawing.locked) && (drawing.tool === 'h' || drawing.tool === 'v')) onLevel?.(levelOf(drawing), interaction);
          }
        }
        canvas.style.cursor = 'grab';
        schedule();
        return;
      }
    }
    // The press that placed a note is over: the caret belongs in its editor.
    if (textSession?.awaitingRelease) textEditor.focus();
    if (gesture?.mode === 'edit' && editDraft) {
      pushHistory();
      const changed = new Map(editDraft.map(d => [d.id, d]));
      drawings = drawings.map(d => changed.get(d.id) || d);
      editDraft = null;
      notifySelection('edit');
      emitDrawings();
    }
    // A selected handle or position area also accepts a stationary tap. Use
    // the gesture's original selection, not a fresh hit-test through it.
    if (gesture?.mode === 'edit' && !gesture.moved && !multiSelectMode) {
      const pressed = gesture.originals?.length === 1 ? gesture.originals[0] : null;
      const at = localPoint(event);
      const tapped = Math.hypot(at.x - gesture.x, at.y - gesture.y) < gesture.threshold;
      gesture = null;
      canvas.style.cursor = 'grab';
      if (tapped) {
        if (pressed?.tool === 'rect' && onBoxAlert) onBoxAlert(boxOf(pressed), at);
        else if (['h', 'v'].includes(pressed?.tool) && onLevel) onLevel(levelOf(pressed), at);
        else notifySelection('tap', at);
      }
      schedule();
      return;
    }
    if (gesture?.mode === 'alert') {
      if (draftPrice != null) onAlert?.(draftPrice);
      draftPrice = null;
    }
    if (gesture?.mode === 'pick') {
      const held = gesture.locked ? drawings.find(d => d.id === gesture.pressed) : null;
      const { level, box } = gesture;
      const at = localPoint(event);
      gesture = null;
      canvas.style.cursor = 'grab';
      if (held) {
        // The tap on a locked selection: a box or a level opens its object menu
        // where the page has one, everything else opens the selection menu —
        // at once, because there is no drag for a first tap to wait for.
        if (held.tool === 'rect' && onBoxAlert) onBoxAlert(boxOf(held), at);
        else if ((held.tool === 'h' || held.tool === 'v') && onLevel) onLevel(levelOf(held), at);
        else if (!multiSelectMode) notifySelection('tap', at);
      } else if (level) onLevel?.(level, at);
      else if (box) onBoxAlert?.(box, at);
      schedule();
      return;
    }
    if (gesture?.mode === 'draw' && draft) {
      const end = pointOf(localPoint(event).x, localPoint(event).y);
      if (end && ['trend', 'ray', 'line'].includes(draft.tool)) { draft.t2 = end.t; draft.p2 = drawingEndPrice(draft, end, event.shiftKey); }
      const singlePoint = draft.tool === 'v' || draft.tool === 'h' || isPosition(draft.tool);
      const moved = draft.tool === 'brush' ? (draft.points?.length || 0) > 2
        : Math.abs(draft.t2 - draft.t1) > 0 || Math.abs(draft.p2 - draft.p1) > 1e-12;
      const complete = singlePoint || (moved && (gesture.moved || gesture.secondClick));
      if (complete) {
        if (isPosition(draft.tool) && !gesture.moved) {
          Object.assign(draft, positionLevels(draft.tool, draft.p1, draft.p1, geometry.span * 0.12));
          draft.t2 = draft.t1 + positionIntervalMs() * 14;
        } else if (isPosition(draft.tool) && draft.t1 === draft.t2) draft.t2 = draft.t1 + positionIntervalMs() * 14;
        pushHistory();
        drawings.push(draft);
        const placedPosition = isPosition(draft.tool);
        if (placedPosition) setSelection([draft.id], draft.id, 'draw');
        emitDrawings();
        const reusableBrush = draft.tool === 'brush';
        draft = null;
        awaitingSecondPoint = false;
        if (!reusableBrush) {
          tool = 'none';
          onToolChange?.('none');
        }
      } else if (!gesture.moved && !gesture.secondClick && draft.tool !== 'brush') {
        // First click: preview follows the cursor until the second click.
        awaitingSecondPoint = true;
      } else {
        draft = null;
        awaitingSecondPoint = false;
        endLiveDrawings();
      }
    }
    gesture = null;
    canvas.style.cursor = tool !== 'none' ? 'crosshair' : 'grab';
    schedule();
  }
  canvas.addEventListener('contextmenu', (event) => {
    if (tool === 'none') return;
    // Right-click is a cancellation, never a drawing or a deletion. Preserve
    // completed drawings, discard only the draft, and return to cursor mode.
    event.preventDefault();
    for (const id of pointers.keys()) {
      if (canvas.hasPointerCapture?.(id)) canvas.releasePointerCapture(id);
    }
    cancelGesture();
    tool = 'none';
    canvas.style.cursor = 'grab';
    onToolChange?.('none');
    schedule();
  });
  function undoDrawings() {
    const previous = drawingHistory.undo(drawings);
    if (!previous) return;
    drawings = previous;
    setSelection([...selectedIds], selectedId);
    emitDrawings();
  }
  function redoDrawings() {
    const next = drawingHistory.redo(drawings);
    if (!next) return;
    drawings = next;
    setSelection([...selectedIds], selectedId);
    emitDrawings();
  }
  function onChartKey(event) {
    if (event.defaultPrevented) return;
    const target = event.target;
    if (target?.isContentEditable || /^(INPUT|TEXTAREA|SELECT)$/.test(target?.tagName || '')) return;
    const key = /^Key[A-Z]$/.test(event.code || '') ? event.code.slice(3).toLowerCase() : event.key.toLowerCase();
    if ((event.ctrlKey || event.metaKey) && !event.altKey && (key === 'z' || key === 'y')) {
      event.preventDefault();
      if (key === 'y' || event.shiftKey) redoDrawings(); else undoDrawings();
    } else if (event.altKey && !event.ctrlKey && !event.metaKey && TOOL_SHORTCUTS.has(key)) {
      // Alt+<letter> arms the matching drawing tool, exactly what the panel's
      // "Alt + X" hint promises. `preventDefault` stops the browser's own
      // Alt-chord menu handling from stealing it.
      event.preventDefault();
      const next = TOOL_SHORTCUTS.get(key);
      tool = next;
      canvas.style.cursor = next === 'none' ? 'grab' : 'crosshair';
      onToolChange?.(next);
      selectDrawing(null);
      schedule();
    } else if ((event.key === 'Delete' || event.key === 'Backspace') && selectedDrawing()) {
      event.preventDefault(); deleteSelected();
    } else if (event.key === 'Escape' && (textSession || gesture || draft || selectedId || tool !== 'none')) {
      event.preventDefault();
      discardText();
      for (const id of pointers.keys()) if (canvas.hasPointerCapture?.(id)) canvas.releasePointerCapture(id);
      cancelGesture();
      if (tool !== 'none') { tool = 'none'; onToolChange?.('none'); }
      selectDrawing(null);
      canvas.style.cursor = 'grab';
      schedule();
    }
  }
  canvas.addEventListener('keydown', onChartKey);
  canvas.addEventListener('pointerup', endPointer);
  // Some browsers move focus to the canvas only when the click completes.
  canvas.addEventListener('click', () => {
    if (!textSession?.awaitingRelease) return;
    textSession.awaitingRelease = false;
    textEditor.focus();
  });
  canvas.addEventListener('pointercancel', () => { cancelGesture(); schedule(); });
  canvas.addEventListener('lostpointercapture', (event) => {
    pointers.delete(event.pointerId);
    if (!pointers.size && gesture) { cancelGesture(); schedule(); }
  });
  canvas.addEventListener('mouseleave', () => { cursor = null; onHover?.(null); schedule(); });
  canvas.addEventListener('wheel', (event) => {
    event.preventDefault();
    if (!geometry) return;
    const p = localPoint(event);
    if (!event.deltaY) return;
    if (p.y < geometry.plot.bottom && p.x >= geometry.plot.right) {
      // Price axis: wheel up stretches the price scale, down contracts it.
      scalePrice(Math.sign(event.deltaY) * 18, p.y);
    } else {
      // Plot and time axis: zoom time around the pointer, keeping price fixed.
      // Otherwise auto-fit can unexpectedly change Y when the visible bars change.
      const { low, span } = activeRange();
      userSpan = span;
      userMid = low + span / 2;
      zoomTime(Math.exp(-Math.sign(event.deltaY) * 0.108), p.x);
    }
    schedule();
  }, { passive: false });

  function hitTest(x, y, returnStack = false) {
    if (!geometry) return returnStack ? [] : null;
    const threshold = 14;
    const candidates = [];
    let best = null;
    let bestDistance = Infinity;
    const distanceToSegment = (px, py, x1, y1, x2, y2) => {
      const dx = x2 - x1; const dy = y2 - y1;
      const len = dx * dx + dy * dy;
      const t = len ? clamp(((px - x1) * dx + (py - y1) * dy) / len, 0, 1) : 0;
      return Math.hypot(px - (x1 + t * dx), py - (y1 + t * dy));
    };
    drawings.slice().reverse().forEach((d) => {
      const x1 = geometry.xOfTime(d.t1); const y1 = geometry.yAt(d.p1);
      const x2 = geometry.xOfTime(d.t2); const y2 = geometry.yAt(d.p2);
      let distance = Infinity;
      if (d.tool === 'h') distance = Math.abs(y - y1);
      else if (d.tool === 'v') distance = Math.abs(x - x1);
      else if (isPosition(d.tool) && Number.isFinite(d.stopPrice)) {
        const left = Math.min(x1, x2), right = Math.max(x1, x2);
        const top = Math.min(y2, geometry.yAt(d.stopPrice)), bottom = Math.max(y2, geometry.yAt(d.stopPrice));
        distance = x >= left && x <= right && y >= top && y <= bottom ? 0 : Math.min(
          distanceToSegment(x, y, left, top, right, top), distanceToSegment(x, y, left, bottom, right, bottom),
          distanceToSegment(x, y, left, top, left, bottom), distanceToSegment(x, y, right, top, right, bottom));
      } else if (d.tool === 'channel') {
        const offset = (y2 - y1) * 0.5 || 24;
        distance = Math.min(distanceToSegment(x, y, x1, y1, x2, y2),
          distanceToSegment(x, y, x1, y1 + offset, x2, y2 + offset));
      } else if (d.tool === 'rect') {
        const { left, right } = rectXBounds(d);
        const top = Math.min(y1, y2); const bottom = Math.max(y1, y2);
        distance = x >= left && x <= right && y >= top && y <= bottom ? 0 : Math.min(
          distanceToSegment(x, y, left, top, right, top),
          distanceToSegment(x, y, left, bottom, right, bottom),
          distanceToSegment(x, y, left, top, left, bottom),
          distanceToSegment(x, y, right, top, right, bottom),
        );
      } else if (d.tool === 'ellipse') {
        const cx = (x1 + x2) / 2; const cy = (y1 + y2) / 2;
        const rx = Math.max(1, Math.abs(x2 - x1) / 2); const ry = Math.max(1, Math.abs(y2 - y1) / 2);
        distance = Math.abs(Math.hypot((x - cx) / rx, (y - cy) / ry) - 1) * Math.min(rx, ry);
      } else if (d.tool === 'fib') {
        distance = Math.min(...FIB_LEVELS.map((level) => {
          const lineY = fibLevelY(y1, y2, level);
          return distanceToSegment(x, y, x1, lineY, x2, lineY);
        }));
      } else if (d.tool === 'brush') {
        const pts = d.points || [];
        for (let i = 1; i < pts.length; i += 1) {
          distance = Math.min(distance, distanceToSegment(x, y,
            geometry.xOfTime(pts[i - 1].t), geometry.yAt(pts[i - 1].p),
            geometry.xOfTime(pts[i].t), geometry.yAt(pts[i].p)));
        }
      } else if (d.tool === 'text') {
        ctx.save(); ctx.font = textFont(d);
        const width = ctx.measureText(d.text || '').width;
        ctx.restore();
        const rtl = /[\u0590-\u08ff]/.test(d.text || '');
        const textLeft = rtl ? x1 - width : x1;
        const textRight = rtl ? x1 : x1 + width;
        const textTop = y1 - (Number(d.fontSize) || 16);
        const textBottom = y1 + 5;
        const dx = Math.max(textLeft - x, 0, x - textRight);
        const dy = Math.max(textTop - y, 0, y - textBottom);
        distance = Math.hypot(dx, dy);
      } else if (d.tool === 'ray' || d.tool === 'line') {
        const dx = x2 - x1, dy = y2 - y1;
        const reach = Math.max(geometry.plot.width, geometry.plot.height) / Math.max(1, Math.hypot(dx, dy));
        const startX = d.tool === 'line' ? x1 - dx * reach : x1;
        const startY = d.tool === 'line' ? y1 - dy * reach : y1;
        distance = distanceToSegment(x, y, startX, startY, x2 + dx * reach, y2 + dy * reach);
      } else {
        distance = distanceToSegment(x, y, x1, y1, x2, y2);
      }
      if (distance < threshold) {
        candidates.push(d);
        if (distance < bestDistance) { best = d; bestDistance = distance; }
      }
    });
    return returnStack ? candidates : best;
  }

  // Prefer the browser's exact physical-pixel content box where available.
  // Observe the root as well: older browsers may silently ignore the box option.
  let devicePixels = null;
  const observer = new ResizeObserver((entries) => {
    const entry = entries.find(item => item.target === canvas);
    if (entry) {
      const sizes = entry.devicePixelContentBoxSize;
      const box = Array.isArray(sizes) ? sizes[0] : sizes;
      devicePixels = box && box.inlineSize > 0 && box.blockSize > 0
        ? { width: box.inlineSize, height: box.blockSize } : null;
    } else if (entries.length) devicePixels = null;
    schedule();
  });
  observer.observe(root);
  try { observer.observe(canvas, { box: 'device-pixel-content-box' }); }
  catch { observer.observe(canvas); }

  // A fixed-size chart can retain its CSS size when zoom/DPR changes. Re-arm a
  // media query for each new ratio, rather than relying on a resize alone.
  let resolutionQuery = null;
  const onResolutionChange = () => {
    devicePixels = null;
    watchResolution();
    schedule();
  };
  function watchResolution() {
    resolutionQuery?.removeEventListener?.('change', onResolutionChange);
    resolutionQuery?.removeListener?.(onResolutionChange);
    resolutionQuery = window.matchMedia?.(`(resolution: ${canvasPixelRatio()}dppx)`) || null;
    if (resolutionQuery?.addEventListener) resolutionQuery.addEventListener('change', onResolutionChange);
    else resolutionQuery?.addListener?.(onResolutionChange);
  }
  watchResolution();
  const onViewportResize = () => { devicePixels = null; watchResolution(); schedule(); };
  window.addEventListener('resize', onViewportResize, { passive: true });
  window.visualViewport?.addEventListener('resize', onViewportResize, { passive: true });
  // Scrolling an ancestor can move the canvas to a different fractional device
  // pixel even when its dimensions have not changed.
  const onScroll = () => schedule();
  window.addEventListener('scroll', onScroll, { passive: true, capture: true });
  window.visualViewport?.addEventListener('scroll', onScroll, { passive: true });
  function schedule() {
    if (frame) return;
    frame = window.requestAnimationFrame(() => {
      frame = 0;
      draw();
      if (liveTransition.running(window.performance.now()) || revealRunning()) schedule();
    });
  }
  let countdownTimer = null;
  function refreshCountdownTimer() {
    if (countdownTimer != null) window.clearTimeout(countdownTimer);
    countdownTimer = null;
    const last = snapshot.candles?.[snapshot.candles.length - 1];
    if (document.hidden || snapshot.loading || snapshot.failed || snapshot.replay) return;
    const delay = candleCountdownDelay(last?.t, snapshotIntervalMs(snapshot), Date.now());
    if (delay == null) return;
    countdownTimer = window.setTimeout(() => {
      countdownTimer = null;
      schedule();
      refreshCountdownTimer();
    }, delay);
  }
  const onVisibilityChange = () => { refreshCountdownTimer(); schedule(); };
  document.addEventListener('visibilitychange', onVisibilityChange);
  let rootInsets = null;
  function rootContentSize() {
    const rect = layoutRect(root);
    if (rootInsets == null) {
      const computed = window.getComputedStyle?.(root);
      const px = (name) => {
        const value = Number.parseFloat(computed?.[name] || '0');
        return Number.isFinite(value) ? value : 0;
      };
      rootInsets = {
        width: px('borderLeftWidth') + px('borderRightWidth') + px('paddingLeft') + px('paddingRight'),
        height: px('borderTopWidth') + px('borderBottomWidth') + px('paddingTop') + px('paddingBottom'),
        left: px('borderLeftWidth') + px('paddingLeft'),
        top: px('borderTopWidth') + px('paddingTop'),
      };
    }
    const canvasRect = layoutRect(canvas);
    const width = rect.width ? rect.width - rootInsets.width : root.clientWidth || canvasRect.width;
    const height = rect.height ? rect.height - rootInsets.height : root.clientHeight || canvasRect.height;
    return { width: Math.max(1, width || 1), height: Math.max(1, height || 1),
      left: rect.left + rootInsets.left, top: rect.top + rootInsets.top };
  }
  function resize() {
    // Device pixels per layout px. That is the window's own ratio, times the UI
    // scale when a television's CSS zoom is on: the canvas is displayed at
    // `zoom ×` its stylesheet size, and a backing store without the factor
    // would be upscaled — soft lines on the one screen that shows them largest.
    const deviceRatio = canvasPixelRatio();
    const displayRatio = Math.min(MAX_RESOLUTION, deviceRatio);
    ratio = forcedRatio || displayRatio;
    // Measure the responsive parent, not the canvas: its CSS dimensions are
    // snapped below, so reading its rect after a pane resize would freeze width.
    const { width, height, left, top } = rootContentSize();
    // For ratios above the cap, scale the reported size too: never allocate an
    // uncapped bitmap or make the chart geometry larger than its CSS box.
    // Some browsers (and some device emulators) report CSS pixels instead of
    // physical pixels, or briefly deliver the previous size during a zoom.
    const validDevicePixels = devicePixels
      && Math.abs(devicePixels.width - width * deviceRatio) <= 2
      && Math.abs(devicePixels.height - height * deviceRatio) <= 2;
    const displayPixelsW = validDevicePixels
      ? Math.round(devicePixels.width * displayRatio / deviceRatio) : Math.round(width * displayRatio);
    const displayPixelsH = validDevicePixels
      ? Math.round(devicePixels.height * displayRatio / deviceRatio) : Math.round(height * displayRatio);
    const logicalWidth = displayPixelsW / displayRatio;
    const logicalHeight = displayPixelsH / displayRatio;
    const pixelsW = forcedRatio ? Math.round(logicalWidth * forcedRatio) : displayPixelsW;
    const pixelsH = forcedRatio ? Math.round(logicalHeight * forcedRatio) : displayPixelsH;
    if (canvas.width !== pixelsW || canvas.height !== pixelsH) {
      canvas.width = pixelsW;
      canvas.height = pixelsH;
    }
    // Align both size AND origin to the physical pixel grid. An integer-sized
    // bitmap can still be resampled if its parent puts it between screen pixels.
    // Hit testing uses the canvas rect, so it follows this subpixel adjustment.
    if (!forcedRatio) {
      const cssWidth = `${logicalWidth.toFixed(4)}px`;
      const cssHeight = `${logicalHeight.toFixed(4)}px`;
      const cssLeft = `${(Math.round(left * deviceRatio) / deviceRatio - left).toFixed(4)}px`;
      const cssTop = `${(Math.round(top * deviceRatio) / deviceRatio - top).toFixed(4)}px`;
      if (canvas.style.width !== cssWidth) canvas.style.width = cssWidth;
      if (canvas.style.height !== cssHeight) canvas.style.height = cssHeight;
      if (canvas.style.left !== cssLeft) canvas.style.left = cssLeft;
      if (canvas.style.top !== cssTop) canvas.style.top = cssTop;
    }
    ctx.setTransform(ratio, 0, 0, ratio, 0, 0);
    ctx.imageSmoothingEnabled = true;
    ctx.imageSmoothingQuality = 'high';
    ctx.lineJoin = 'miter';
    ctx.textRendering = 'optimizeLegibility';
    return { width: logicalWidth, height: logicalHeight };
  }

  /** Snap a CSS coordinate so a [w]-wide line lands exactly on device pixels. */
  function crisp(value, w = 1) {
    const dev = Math.max(1, Math.round(w * ratio));
    const half = (dev % 2) / 2;
    return (Math.round(value * ratio - half) + half) / ratio;
  }

  /** Snap an edge (for fills) to the device pixel grid. */
  function edge(value) {
    return Math.round(value * ratio) / ratio;
  }

  // ------------------------------------------------------------ tick helpers

  function decimalsOf(value) {
    if (!Number.isFinite(value)) return 0;
    const text = value.toFixed(6).replace(/0+$/, '');
    const dot = text.indexOf('.');
    return dot < 0 ? 0 : text.length - dot - 1;
  }

  /** Decimals the instrument actually quotes, read off the newest candles. */
  function dataDecimals() {
    const all = snapshot.candles || [];
    let decimals = 0;
    for (let index = Math.max(0, all.length - 30); index < all.length; index += 1) {
      decimals = Math.max(decimals, decimalsOf(Number(all[index].c)));
    }
    // Keep about six significant digits: 3913.36, 152.341, 1.12033.
    const price = Math.abs(Number(all[all.length - 1]?.c)) || 0;
    const cap = price >= 1000 ? 2 : price >= 100 ? 3 : price >= 10 ? 4 : 5;
    return Math.min(cap, decimals);
  }

  /** 1-2-5 price ticks, roughly one every 44px, the way a terminal spaces them. */
  function priceTicks(low, high, pixels) {
    const target = Math.max(3, Math.floor(pixels / 44));
    const raw = (high - low) / target;
    const magnitude = 10 ** Math.floor(Math.log10(raw));
    const norm = raw / magnitude;
    const step = (norm < 1.5 ? 1 : norm < 3.5 ? 2 : norm < 7.5 ? 5 : 10) * magnitude;
    const values = [];
    for (let price = Math.ceil(low / step) * step; price <= high + step * 1e-9; price += step) {
      values.push(Number(price.toPrecision(12)));
    }
    const decimals = Math.min(6, Math.max(decimalsOf(step), dataDecimals()));
    return { values, step, decimals };
  }

  /** Time ticks on round clock values (18:00, 06:00, day numbers) not on every Nth candle. */
  function timeTicks(candles, barWidth) {
    if (candles.length < 2) return [];
    const barMs = Math.max(1, candles[1].t - candles[0].t);
    const pxPerMs = barWidth / barMs;
    const step = TIME_STEPS.find((value) => value * pxPerMs >= 96) || TIME_STEPS[TIME_STEPS.length - 1];
    const offset = new Date(candles[0].t).getTimezoneOffset() * 60000;
    const ticks = [];
    let cursorIndex = 0;
    let last = -1;
    const first = Math.ceil((candles[0].t - offset) / step) * step + offset;
    for (let time = first; time <= candles[candles.length - 1].t; time += step) {
      while (cursorIndex < candles.length && candles[cursorIndex].t < time) cursorIndex += 1;
      if (cursorIndex >= candles.length) break;
      if (cursorIndex === last || candles[cursorIndex].t - time >= step) continue;
      last = cursorIndex;
      // Label the actual candle under the tick, even when the chosen clock
      // interval is not a multiple of the chart's candle interval (e.g. 3m).
      const date = new Date(candles[cursorIndex].t);
      const midnight = date.getHours() === 0 && date.getMinutes() === 0;
      let label;
      let strong = false;
      if (step >= DAY || midnight) {
        strong = true;
        label = date.getDate() === 1 ? MONTHS[date.getMonth()] : String(date.getDate());
        if (step >= 365 * DAY) label = String(date.getFullYear());
      } else {
        label = `${String(date.getHours()).padStart(2, '0')}:${String(date.getMinutes()).padStart(2, '0')}`;
      }
      ticks.push({ index: cursorIndex, label, strong });
    }
    return ticks;
  }

  function draw() {
    const { width, height } = resize();
    ctx.clearRect(0, 0, width, height);
    ctx.fillStyle = style.background;
    ctx.fillRect(0, 0, width, height);
    if (!total()) {
      noteMarker.hidden = true;
      geometry = null;
      watermark(width, height, snapshot.status || 'Waiting for candles…');
      // Keep the requested instrument and interval visible while an empty pane
      // is loading; otherwise a newly opened split pane is indistinguishable
      // from an unconfigured cell until its first candle arrives.
      drawLegend(width);
      return;
    }
    clampOffset();
    geometry = makeGeometry(width, height);
    if (!forcedRatio) syncNoteMarker();
    if (attachedTarget && !forcedRatio) {
      const target = drawings.find(d => d.id === attachedTarget);
      if (!target) attachedEditor.cancel();
      else { const { x, y } = attachedPoint(target); attachedEditor.moveTo(x, y); }
    }
    if (!forcedRatio && noteTarget && !noteButton.hidden &&
        !positionNoteButton(drawings.find(item => item.id === noteTarget))) hideNote();
    // The note's editor stays beside its anchor through a zoom or a resize.
    if (textSession && !forcedRatio) {
      const at = textAnchor(textSession.draft);
      if (at) textEditor.moveTo(at.x, at.y);
    }
    const { plot, start, end, slot, low, span, xAt, yAt } = geometry;
    const candles = snapshot.candles.slice(start, end);
    // One bad drawing must not end the frame half-painted. The layer helpers
    // apply clips with save()/restore(); a throw between them left the clip (and
    // the dash) applied, which is the stray outline the user saw around the
    // chart after changing a line style. Always restore, and keep painting.
    ctx.save();
    try {
      drawInsightBackgrounds();
      const last = snapshot.candles[snapshot.candles.length - 1];
      const forming = last && revealRunning() ? replayFrame(last, (window.performance.now() - revealStarted) / revealDuration) : last;
      if (snapshot.replay && end === total() && forming) candles[candles.length - 1] = forming;
      const liveClose = snapshot.replay ? forming?.c : liveTransition.value(window.performance.now());
      drawCandles(candles, slot, xAt, yAt, liveClose);
      drawInsights();
      try { drawDrawings(liveClose); } catch (error) { reportDrawError(error); }
      drawAlerts();
      drawTimeAlerts();
      drawAxis(width, low, span, yAt, liveClose);
      drawTimeAxis(candles, xAt, plot, height, slot);
      drawLegend(width);
      drawCrosshair(width);
    } finally {
      ctx.restore();
    }
  }

  // A drawing that cannot be painted should degrade to "not drawn", not to a
  // half-painted frame. Reported once per shape so the console stays readable.
  const reportedDrawErrors = new Set();
  function reportDrawError(error) {
    const key = String(error?.message || error);
    if (reportedDrawErrors.has(key)) return;
    reportedDrawErrors.add(key);
    console.warn('A drawing could not be painted:', error);
  }

  function drawCandles(candles, slot, xAt, yAt, liveClose) {
    // 1m-5m replay looked gapped with 26% white; tighten to ~14% for dense low-TF.
    const bodyWidth = Math.max(1 / ratio, slot * 0.86);
    ctx.save();
    ctx.beginPath();
    ctx.rect(geometry.plot.left, geometry.plot.top, geometry.plot.width, geometry.plot.height);
    ctx.clip();
    // Wick = 1 CSS px, body parity matched to it so the wick sits dead centre and
    // every edge lands on a backing pixel (no blurry half-covered columns).
    const wickDev = Math.max(1, Math.round(ratio));
    candles.forEach((candle, index) => {
      const absolute = index + geometry.start;
      const shownClose = absolute === total() - 1 && liveClose != null ? liveClose : candle.c;
      const previous = snapshot.candles?.[absolute - 1];
      const reference = style.previousClose && previous && Number.isFinite(previous.c) ? previous.c : candle.o;
      const up = shownClose >= reference;
      const body = (up ? style.bodyUp : style.bodyDown) || (up ? style.bull : style.bear);
      const border = (up ? style.borderUp : style.borderDown) || body;
      const wick = (up ? style.wickUp : style.wickDown) || body;
      let bodyDev = Math.max(wickDev, Math.round(bodyWidth * ratio));
      if ((bodyDev - wickDev) % 2) bodyDev += 1;
      const half = (wickDev % 2) / 2;
      const centre = Math.round(xAt(absolute) * ratio - half) + half;
      const wickTop = Math.round(yAt(Math.max(candle.h, candle.o, shownClose)) * ratio);
      const wickBottom = Math.max(wickTop + 1, Math.round(yAt(Math.min(candle.l, candle.o, shownClose)) * ratio));
      const bodyTop = Math.round(yAt(Math.max(candle.o, shownClose)) * ratio);
      const bodyBottom = Math.max(bodyTop + 1, Math.round(yAt(Math.min(candle.o, shownClose)) * ratio));
      if (style.showWick !== false) {
        ctx.fillStyle = wick;
        ctx.fillRect((centre - wickDev / 2) / ratio, wickTop / ratio, wickDev / ratio, (wickBottom - wickTop) / ratio);
      }
      const left = (centre - bodyDev / 2) / ratio, top = bodyTop / ratio;
      const width = bodyDev / ratio, height = (bodyBottom - bodyTop) / ratio, edge = 1 / ratio;
      if (style.showBody !== false) { ctx.fillStyle = body; ctx.fillRect(left, top, width, height); }
      if (style.showBorder !== false && (style.showBody === false || border !== body)) {
        ctx.fillStyle = border;
        ctx.fillRect(left, top, width, Math.min(edge, height));
        ctx.fillRect(left, top + Math.max(0, height - edge), width, Math.min(edge, height));
        ctx.fillRect(left, top, Math.min(edge, width), height);
        ctx.fillRect(left + Math.max(0, width - edge), top, Math.min(edge, width), height);
      }
    });
    ctx.restore();
  }


  function drawInsightBackgrounds() {
    if (!geometry) return;
    const { plot, slot, xOfTime } = geometry;
    ctx.save();
    ctx.beginPath(); ctx.rect(plot.left, plot.top, plot.width, plot.height); ctx.clip();
    (insights.bgcolors || []).forEach((bg) => {
      const x = xOfTime(bg.time);
      if (!Number.isFinite(x) || !bg.color) return;
      ctx.globalAlpha = Number.isFinite(bg.alpha) ? clamp(bg.alpha, 0, 1) : 1;
      ctx.fillStyle = bg.color;
      ctx.fillRect(x - slot / 2, plot.top, slot, plot.height);
    });
    ctx.restore();
  }

  // The phone shows indicator tables over the plot (including the OB dashboard).
  function drawInsightTables(plot) {
    (insights.tables || []).forEach((table) => {
      const cols = Math.min(20, Math.max(0, Number(table.columns) || 0));
      const rows = Math.min(100, Math.max(0, Number(table.rows) || 0));
      if (!Number.isInteger(cols) || !Number.isInteger(rows) || !cols || !rows || !Array.isArray(table.cells)) return;
      const grid = tableLayout(table, cols, rows);
      const visible = table.cells.filter((cell) => Number.isInteger(cell.column) && Number.isInteger(cell.row) &&
        cell.column >= 0 && cell.column < cols && cell.row >= 0 && cell.row < rows && !grid.covered(cell.column, cell.row));
      ctx.font = font(10);
      ctx.textAlign = 'left'; ctx.textBaseline = 'middle';
      const widths = Array(cols).fill(26);
      visible.forEach((cell) => {
        const merge = grid.anchor(cell.column, cell.row);
        if (!merge || merge.endColumn === cell.column) widths[cell.column] = Math.max(widths[cell.column], ctx.measureText(String(cell.text || '')).width + 8);
      });
      visible.forEach((cell) => {
        const merge = grid.anchor(cell.column, cell.row);
        if (!merge) return;
        const oldWidth = widths.slice(merge.startColumn, merge.endColumn + 1).reduce((sum, item) => sum + item, 0);
        const deficit = ctx.measureText(String(cell.text || '')).width + 8 - oldWidth;
        if (deficit > 0) for (let col = merge.startColumn; col <= merge.endColumn; col += 1) widths[col] += deficit / (merge.endColumn - merge.startColumn + 1);
      });
      const offsets = [0]; widths.forEach((width) => offsets.push(offsets[offsets.length - 1] + width));
      const width = offsets[offsets.length - 1];
      const height = rows * 18;
      const position = table.position || '';
      const x = position.includes('left') ? plot.left + 6 : position.includes('center') ? plot.left + (plot.width - width) / 2 : plot.right - width - 6;
      const y = position.includes('bottom') ? plot.bottom - height - 6 : position.includes('middle') ? plot.top + (plot.height - height) / 2 : plot.top + 6;
      ctx.fillStyle = 'rgba(20,17,13,0.9)'; ctx.fillRect(x, y, width, height);
      visible.forEach((cell) => {
        if (!cell.background) return;
        const merge = grid.anchor(cell.column, cell.row);
        const endColumn = merge?.endColumn ?? cell.column;
        const endRow = merge?.endRow ?? cell.row;
        ctx.fillStyle = cell.background;
        ctx.globalAlpha = Number.isFinite(cell.backgroundAlpha) ? clamp(cell.backgroundAlpha, 0, 1) : 1;
        ctx.fillRect(x + offsets[cell.column], y + cell.row * 18, offsets[endColumn + 1] - offsets[cell.column], (endRow - cell.row + 1) * 18);
      });
      ctx.strokeStyle = table.border || '#5b584f';
      ctx.globalAlpha = Number.isFinite(table.borderAlpha) ? clamp(table.borderAlpha, 0, 1) : 1;
      ctx.lineWidth = 1; ctx.beginPath();
      for (let boundary = 0; boundary <= cols; boundary += 1) for (let row = 0; row < rows; row += 1) {
        if (grid.hideVertical(boundary, row)) continue;
        ctx.moveTo(x + offsets[boundary], y + row * 18); ctx.lineTo(x + offsets[boundary], y + (row + 1) * 18);
      }
      for (let boundary = 0; boundary <= rows; boundary += 1) for (let col = 0; col < cols; col += 1) {
        if (grid.hideHorizontal(col, boundary)) continue;
        ctx.moveTo(x + offsets[col], y + boundary * 18); ctx.lineTo(x + offsets[col + 1], y + boundary * 18);
      }
      ctx.stroke(); ctx.globalAlpha = 1;
      visible.forEach((cell) => {
        ctx.fillStyle = cell.color || '#fff';
        ctx.fillText(String(cell.text || ''), x + offsets[cell.column] + 4, y + cell.row * 18 + 9);
      });
    });
  }


  function drawInsights() {
    if (!geometry) return;
    const { plot, xOfTime, yAt } = geometry;
    ctx.save();
    ctx.beginPath(); ctx.rect(plot.left, plot.top, plot.width, plot.height); ctx.clip();
    (insights.boxes || []).forEach((box) => {
      const x1 = xOfTime(box.leftTime);
      const open = box.extendRight || box.rightTime >= Number.MAX_SAFE_INTEGER / 8;
      const x2 = open ? plot.right : xOfTime(box.rightTime);
      const left = Math.min(x1, x2); const right = Math.max(x1, x2);
      const top = yAt(Math.max(box.top, box.bottom));
      const bottom = yAt(Math.min(box.top, box.bottom));
      if (!Number.isFinite(left) || !Number.isFinite(top) || right - left < 1) return;
      const fillAlpha = Number.isFinite(box.fillAlpha) ? box.fillAlpha : 0.18;
      if (fillAlpha > 0.01 && box.fill) {
        ctx.globalAlpha = Math.min(1, fillAlpha);
        ctx.fillStyle = box.fill;
        ctx.fillRect(left, top, right - left, Math.max(1, bottom - top));
        ctx.globalAlpha = 1;
      }
      if (box.border) {
        ctx.globalAlpha = Number.isFinite(box.borderAlpha) ? Math.min(1, box.borderAlpha) : 1;
        ctx.strokeStyle = box.border;
        // Stroke centres and widths must land on physical pixels, not on a
        // hard-coded half CSS pixel (which blurs on high-DPR displays).
        ctx.lineWidth = Math.max(1, Math.round(Math.max(1, Math.min(4, box.borderWidth || 1)) * ratio)) / ratio;
        const half = ctx.lineWidth / 2;
        const l = crisp(left + half, ctx.lineWidth), t = crisp(top + half, ctx.lineWidth);
        const r = crisp(right - half, ctx.lineWidth), b = crisp(bottom - half, ctx.lineWidth);
        ctx.setLineDash(box.dashed ? [5, 3] : []);
        ctx.strokeRect(l, t, Math.max(0, r - l), Math.max(0, b - t));
        ctx.setLineDash([]);
        ctx.globalAlpha = 1;
      }
      if (box.text && bottom - top >= 13 && right - left >= 10) {
        ctx.save();
        ctx.beginPath(); ctx.rect(left, top, right - left, bottom - top); ctx.clip();
        ctx.fillStyle = box.textColor || '#fff';
        ctx.globalAlpha = Number.isFinite(box.textAlpha) ? clamp(box.textAlpha, 0, 1) : 1;
        ctx.font = '11px sans-serif'; ctx.textAlign = 'right'; ctx.textBaseline = 'top';
        const textRight = Math.min(right, plot.right) - 4;
        String(box.text).split('\n').forEach((line, index) => {
          if (top + 2 + index * 13 + 11 <= bottom) ctx.fillText(line, textRight, top + 2 + index * 13);
        });
        ctx.restore();
      }
    });
    (insights.hlines || []).forEach((line) => {
      const y = yAt(line.price);
      if (!Number.isFinite(y)) return;
      ctx.strokeStyle = line.color || style.grid;
      ctx.lineWidth = 1;
      ctx.setLineDash(line.dashed ? [5, 3] : []);
      ctx.beginPath(); ctx.moveTo(plot.left, y); ctx.lineTo(plot.right, y); ctx.stroke();
      ctx.setLineDash([]);
    });
    (insights.lines || []).forEach((line) => {
      const x1 = xOfTime(line.startTime); const y1 = yAt(line.startPrice);
      const open = line.endTime >= Number.MAX_SAFE_INTEGER / 8;
      const x2 = open ? plot.right : xOfTime(line.endTime); const y2 = yAt(line.endPrice);
      if (![x1, y1, x2, y2].every(Number.isFinite)) return;
      ctx.strokeStyle = line.color || style.accent;
      ctx.lineWidth = Math.max(1, Math.min(4, line.width || 1));
      ctx.setLineDash(line.dashed ? [5, 3] : []);
      ctx.beginPath(); ctx.moveTo(x1, y1); ctx.lineTo(x2, y2); ctx.stroke();
      ctx.setLineDash([]);
    });
    (insights.plots || []).forEach((series) => {
      const values = series.values || [];
      if (!values.length) return;
      ctx.strokeStyle = series.color || style.accent;
      ctx.lineWidth = Math.max(1, Math.min(4, series.width || 1));
      ctx.beginPath();
      let started = false;
      values.forEach((value, index) => {
        if (!Number.isFinite(value)) { started = false; return; }
        const x = geometry.xAt(index); const y = yAt(value);
        if (x < plot.left - 2 || x > plot.right + 2) { started = false; return; }
        if (!started) { ctx.moveTo(x, y); started = true; } else ctx.lineTo(x, y);
      });
      ctx.stroke();
    });
    (insights.labels || []).forEach((label) => {
      const x = xOfTime(label.time); const y = yAt(label.price);
      if (!Number.isFinite(x) || !Number.isFinite(y) || !label.text) return;
      ctx.font = font(10.5, 600);
      const width = ctx.measureText(label.text).width + 8;
      const top = label.above === false ? y + 4 : y - 16;
      ctx.fillStyle = style.crosshairChip;
      ctx.fillRect(x - width / 2, top, width, 13);
      ctx.fillStyle = label.color || style.chipText;
      ctx.fillText(label.text, x - width / 2 + 4, top + 10);
    });
    drawInsightTables(plot);
    ctx.restore();
  }

  function drawDrawings(liveClose) {
    if (!geometry) return;
    const changed = editDraft ? new Map(editDraft.map(d => [d.id, d])) : null;
    let base = changed ? drawings.map(d => changed.get(d.id) || d) : drawings;
    // The note in the editor is painted as it is typed: in place of the stored
    // one while it is edited, as one more drawing while it is placed.
    const typing = textSession?.draft || null;
    if (typing && textSession.mode === 'edit') {
      base = base.map(d => (d.id === typing.id ? { ...d, text: typing.text, ...textStyle(typing), color: typing.color } : d));
    } else if (typing && typing.text.trim()) base = [...base, typing];
    if (attachedPreview && attachedTarget && !forcedRatio) {
      const v = attachedPreview;
      base = base.map(d => d.id === attachedTarget ? { ...d, note: v.text, notePosition: v.notePosition,
        noteStyle: { ...textStyle(v), color: v.color } } : d);
    }
    const all = draft ? [...base, draft] : base;
    if (!all.length && !typing) return;
    const { plot, xOfTime, yAt } = geometry;
    ctx.save();
    ctx.beginPath(); ctx.rect(plot.left, plot.top, plot.width, plot.height); ctx.clip();
    all.forEach((d) => {
      const x1 = xOfTime(d.t1); const y1 = yAt(d.p1);
      const x2 = xOfTime(d.t2); const y2 = yAt(d.p2);
      ctx.strokeStyle = d.color || style.accent;
      ctx.fillStyle = d.color || style.accent;
      const selected = selectedIds.has(d.id);
      ctx.lineWidth = (d.width || 1.6) + (selected ? 1.3 : 0);
      ctx.globalAlpha = selected ? 1 : 0.95;
      ctx.beginPath();
      switch (d.tool) {
        // A level is styled like any other drawing: no stored dash means solid.
        // The `[5, 4]` fallback these two cases used to carry made a level dashed
        // whatever the toolbar said — the panel already reads `null` as "Solid",
        // and the phone has always drawn an unstyled level solid, so the canvas was
        // the one surface disagreeing with both.
        case 'h':
          ctx.setLineDash(dashOf(d.dash));
          ctx.moveTo(plot.left, y1); ctx.lineTo(plot.right, y1);
          break;
        case 'v':
          ctx.setLineDash(dashOf(d.dash));
          ctx.moveTo(x1, plot.top); ctx.lineTo(x1, plot.bottom);
          break;
        case 'rect': {
          const { left, right } = rectXBounds(d);
          const top = Math.min(y1, y2), bottom = Math.max(y1, y2);
          ctx.globalAlpha = Number.isFinite(d.fillOpacity) ? clamp(d.fillOpacity, 0, 1) : 0.16;
          ctx.fillStyle = d.fillColor || d.color || style.accent;
          ctx.fillRect(left, top, right - left, bottom - top);
          ctx.fillStyle = d.color || style.accent;
          ctx.globalAlpha = 0.95;
          ctx.setLineDash(dashOf(d.dash));
          ctx.strokeRect(left, top, right - left, bottom - top);
          ctx.setLineDash([]);
          // Optional equilibrium line through the middle of the box, in three
          // dash styles — the bit an FVG or a range actually wants marked.
          if (d.midLine) {
            const midY = (y1 + y2) / 2;
            ctx.save();
            ctx.globalAlpha = 0.85;
            ctx.lineCap = d.midLine === 'dot' ? 'round' : 'butt';
            ctx.setLineDash(midLineDash(d.midLine));
            ctx.beginPath();
            ctx.moveTo(left, midY);
            ctx.lineTo(right, midY);
            ctx.stroke();
            ctx.restore();
          }
          break;
        }
        case 'ellipse':
          ctx.ellipse((x1 + x2) / 2, (y1 + y2) / 2, Math.max(1, Math.abs(x2 - x1) / 2), Math.max(1, Math.abs(y2 - y1) / 2), 0, 0, Math.PI * 2);
          if (d.fillOpacity > 0) {
            ctx.fillStyle = d.fillColor || d.color || style.accent;
            ctx.globalAlpha = clamp(d.fillOpacity, 0, 1); ctx.fill();
            ctx.globalAlpha = 0.95; ctx.fillStyle = d.color || style.accent;
          }
          break;
        case 'fib': {
          const left = Math.min(x1, x2); const right = Math.max(x1, x2);
          ctx.setLineDash(dashOf(d.dash));
          FIB_LEVELS.forEach((level) => {
            const y = fibLevelY(y1, y2, level);
            ctx.globalAlpha = level === 0.5 ? 0.95 : 0.6;
            ctx.beginPath(); ctx.moveTo(left, y); ctx.lineTo(right, y); ctx.stroke();
            ctx.font = '10px "JetBrains Mono", monospace';
            const fibLabel = `${(level * 100).toFixed(1)}%`;
            ctx.fillText(fibLabel, clamp(right + 4, plot.left, plot.right - ctx.measureText(fibLabel).width - 6), y + 3);
          });
          ctx.globalAlpha = 0.95;
          break;
        }
        case 'channel': {
          const centerP = (d.p1 + d.p2) / 2;
          const offset = Number.isFinite(d.channelWidth)
            ? Math.abs(yAt(centerP - d.channelWidth) - yAt(centerP))
            : (y2 - y1) * 0.5 || 24;
          ctx.setLineDash(dashOf(d.dash));
          ctx.moveTo(x1, y1); ctx.lineTo(x2, y2);
          ctx.moveTo(x1, y1 + offset); ctx.lineTo(x2, y2 + offset);
          ctx.globalAlpha = Number.isFinite(d.fillOpacity) ? clamp(d.fillOpacity, 0, 1) : 0.12;
          ctx.fillStyle = d.fillColor || d.color || style.accent;
          ctx.beginPath();
          ctx.moveTo(x1, y1); ctx.lineTo(x2, y2); ctx.lineTo(x2, y2 + offset); ctx.lineTo(x1, y1 + offset); ctx.closePath();
          ctx.fill();
          ctx.fillStyle = d.color || style.accent;
          ctx.globalAlpha = 0.95;
          break;
        }
        case 'brush': {
          const pts = d.points || [];
          pts.forEach((pt, i) => {
            const x = xOfTime(pt.t); const y = yAt(pt.p);
            if (i === 0) ctx.moveTo(x, y); else ctx.lineTo(x, y);
          });
          break;
        }
        case 'text': {
          const text = String(d.text || '');
          ctx.font = textFont(d);
          const rtl = isRtlText(text);
          ctx.direction = rtl ? 'rtl' : 'ltr';
          ctx.textAlign = 'start';
          ctx.textBaseline = 'alphabetic';
          ctx.fillText(text, x1, y1);
          ctx.textAlign = 'left';
          ctx.direction = 'inherit';
          break;
        }
        case 'long': case 'short': {
          if (!Number.isFinite(d.stopPrice)) break;
          const ys = yAt(d.stopPrice), left = Math.min(x1, x2), right = Math.max(x1, x2), width = right - left;
          const active = selectedIds.has(d.id);
          const zoneAlpha = active ? 0.14 : 0.10;
          ctx.globalAlpha = zoneAlpha;
          ctx.fillStyle = zoneFillOf(d.targetColor, '#22a86d');
          ctx.fillRect(left, Math.min(y1, y2), width, Math.abs(y2 - y1));
          ctx.fillStyle = zoneFillOf(d.stopColor, '#e34f57');
          ctx.fillRect(left, Math.min(y1, ys), width, Math.abs(ys - y1));
          const traceStart = snapshot.replay ? Math.min(d.t1, d.t2) : d.t1;
          const traceEnd = snapshot.replay ? undefined : d.t2;
          const cacheKey = `${traceStart}|${traceEnd ?? ''}|${d.p1}|${d.p2}|${d.stopPrice}`;
          if (positionTraceCache.size > 512) positionTraceCache.clear();
          if (!positionTraceCache.has(cacheKey)) positionTraceCache.set(cacheKey, positionTrace(snapshot.candles, traceStart, d.p1, d.p2, d.stopPrice, positionIntervalMs(), traceEnd));
          const trace = d === draft ? null : positionTraceCache.get(cacheKey);
          if (trace) {
            const shownPrice = !trace.closed && Number.isFinite(liveClose) ? liveClose : trace.price;
            // A position is a box: entry, target and stop define its two edges. The
            // progress marker belongs *inside* it. `shownPrice` follows the live
            // close, so before the target is reached it is only ever somewhere
            // between the entry and the level — but once price runs past a level
            // the raw value put the arrow head outside the box entirely, which is
            // what looked like a stray marker following price around the chart.
            // Clamp once and use the same value for the fill and the arrow.
            const lo = Math.min(d.p2, d.stopPrice);
            const hi = Math.max(d.p2, d.stopPrice);
            const markedPrice = clamp(shownPrice, lo, hi);
            const progressY = yAt(markedPrice);
            ctx.globalAlpha = 0.16; ctx.fillStyle = '#20242a';
            ctx.fillRect(left, Math.min(y1, progressY), width, Math.abs(progressY - y1));
            const ax = xOfTime(trace.touchTime), ay = y1, bx = xOfTime(trace.priceTime), by = yAt(markedPrice);
            const angle = Math.atan2(by - ay, bx - ax);
            ctx.save(); ctx.globalAlpha = 0.95; ctx.strokeStyle = '#ffffff'; ctx.lineWidth = 1.2;
            ctx.setLineDash([4, 4]); ctx.beginPath(); ctx.moveTo(ax, ay); ctx.lineTo(bx, by); ctx.stroke();
            ctx.setLineDash([]); ctx.beginPath();
            ctx.moveTo(bx - 7 * Math.cos(angle - 0.5), by - 7 * Math.sin(angle - 0.5)); ctx.lineTo(bx, by);
            ctx.lineTo(bx - 7 * Math.cos(angle + 0.5), by - 7 * Math.sin(angle + 0.5)); ctx.stroke(); ctx.restore();
          }
          ctx.globalAlpha = 0.95; ctx.strokeStyle = d.color || style.accent; ctx.fillStyle = d.color || style.axisText;
          // The entry line remains visible; no outer border or stop/target borders.
          // It carries the line style the panel offers for a position.
          ctx.setLineDash(dashOf(d.dash));
          ctx.beginPath(); ctx.moveTo(left, y1); ctx.lineTo(right, y1); ctx.stroke();
          // ── Outcome, printed at the box's own right edge ───────────────────
          // The box ends at `t2`. The candle closing there decides whether the
          // stop or the target was reached first; when neither was, the trade is
          // marked at that close and reads CLOSED. Printing it on the drawing is
          // the point — "was I stopped?" has to be readable off the chart instead
          // of inferred from a stray arrow. Only a position still running (or one
          // with no clock) says OPEN.
          if (trace) {
            const prec = axisPrecision(geometry.span);
            const verdict = trace.outcome === 'stop' ? `STOP ${d.stopPrice.toFixed(prec)}`
              : trace.outcome === 'target' ? `TARGET ${d.p2.toFixed(prec)}`
                : trace.outcome === 'expired' ? `CLOSED ${trace.price.toFixed(prec)}`
                  : 'OPEN';
            const rText = Number.isFinite(trace.rMultiple)
              ? ` · ${trace.rMultiple >= 0 ? '+' : ''}${trace.rMultiple.toFixed(2)}R` : '';
            // Custom zone colors belong to the reward/risk fills, not the
            // outcome labels; keep the badge on its fixed semantic tone.
            const tone = trace.outcome === 'stop' ? '#e34f57'
              : trace.outcome === 'target' ? '#22a86d'
                : trace.outcome === 'expired' ? '#20242a' : (d.color || style.accent);
            const text = `${verdict}${rText}`;
            ctx.save();
            ctx.font = '10px "JetBrains Mono", monospace';
            ctx.textAlign = 'left'; ctx.textBaseline = 'middle'; ctx.globalAlpha = 1;
            const w = ctx.measureText(text).width + 10;
            // Sit the chip *outside* the right edge when there is room, else just
            // inside it, so it never covers the box it is describing.
            const x = right + 10 + w <= plot.right ? right + 10 : clamp(right - w - 4, plot.left, plot.right - w);
            const row = clamp(yAt(trace.price), plot.top + 8, plot.bottom - 8);
            ctx.fillStyle = tone; ctx.globalAlpha = 0.92;
            ctx.fillRect(x, row - 8, w, 16);
            ctx.globalAlpha = 1;
            ctx.fillStyle = onColor(tone);
            ctx.fillText(text, x + 5, row);
            ctx.restore();
          }
          // Handles are painted once by the shared selection code below. Labels
          // use an opaque backing so they stay readable on light and dark charts.
          if (active) {
            const prec = axisPrecision(geometry.span), ratio = positionRatio(d);
            ctx.save();
            ctx.font = '11px "JetBrains Mono", monospace';
            ctx.textAlign = 'left'; ctx.textBaseline = 'alphabetic'; ctx.globalAlpha = 1;
            // Each label sits on its own line, whatever the direction is; sorting
            // by line Y and forcing a minimum gap keeps them apart when the levels
            // are close, then the ladder is clamped inside the plot.
            const minGap = 17;
            const clampCenter = (value) => clamp(value, plot.top + 10, plot.bottom - 4);
            const labels = [
              { text: `Target ${d.p2.toFixed(prec)}`, cy: clampCenter(y2) },
              { text: `Entry ${d.p1.toFixed(prec)} · R:R ${ratio == null ? '—' : ratio.toFixed(2)}`, cy: clampCenter(y1) },
              { text: `Stop ${d.stopPrice.toFixed(prec)}`, cy: clampCenter(ys) },
            ].sort((a, b) => a.cy - b.cy);
            for (let i = 1; i < labels.length; i += 1) {
              if (labels[i].cy - labels[i - 1].cy < minGap) labels[i].cy = labels[i - 1].cy + minGap;
            }
            const ladderOverflow = labels[labels.length - 1].cy - (plot.bottom - 4);
            if (ladderOverflow > 0) labels.forEach((label) => { label.cy -= ladderOverflow; });
            ctx.textBaseline = 'middle';
            labels.forEach(({ text, cy }) => {
              const w = Math.min(plot.width, ctx.measureText(text).width + 8);
              const x = clamp(right + 8, plot.left, Math.max(plot.left, plot.right - w));
              ctx.fillStyle = '#20242a'; ctx.fillRect(x, cy - 8, w, 16);
              ctx.fillStyle = '#ffffff'; ctx.fillText(text, x + 4, cy, Math.max(0, w - 8));
            });
            ctx.restore();
          }
          ctx.beginPath(); // Do not stroke a label path as if it were the entry line.
          break;
        }
        case 'measure': {
          // The panel offers a line style for a measurement too, so a stored
          // `null` dash has to mean solid here as well.
          ctx.setLineDash(dashOf(d.dash));
          ctx.moveTo(x1, y1); ctx.lineTo(x2, y2);
          const bars = Math.round((d.t2 - d.t1) / intervalMs());
          const pct = d.p1 ? ((d.p2 - d.p1) / d.p1) * 100 : 0;
          ctx.font = '11px "JetBrains Mono", monospace';
          const measureLabel = `${bars} bars · ${(d.p2 - d.p1).toFixed(axisPrecision(geometry.span))} · ${pct.toFixed(2)}%`;
          ctx.fillText(measureLabel, clamp(x2 + 6, plot.left, plot.right - ctx.measureText(measureLabel).width - 6), y2 - 6);
          break;
        }
        case 'ray': {
          const dx = x2 - x1; const dy = y2 - y1;
          const scale = dx === 0 && dy === 0 ? 1 : Math.max(plot.width, plot.height) / Math.max(1, Math.hypot(dx, dy));
          ctx.setLineDash(dashOf(d.dash));
          ctx.moveTo(x1, y1); ctx.lineTo(x1 + dx * Math.max(1, scale), y1 + dy * Math.max(1, scale));
          break;
        }
        case 'line': {
          const dx = x2 - x1; const dy = y2 - y1;
          const scale = Math.max(plot.width, plot.height) / Math.max(1, Math.hypot(dx, dy));
          ctx.setLineDash(dashOf(d.dash));
          ctx.moveTo(x1 - dx * scale, y1 - dy * scale); ctx.lineTo(x2 + dx * scale, y2 + dy * scale);
          break;
        }
        default:
          ctx.setLineDash(dashOf(d.dash));
          ctx.moveTo(x1, y1); ctx.lineTo(x2, y2);
      }
      ctx.stroke();
      ctx.setLineDash([]);
      if (d.note && noteTools.has(d.tool)) {
        ctx.save();
        ctx.font = textFont(attachedStyle(d));
        ctx.fillStyle = d.noteStyle?.color || d.color || style.axisText;
        ctx.globalAlpha = 1;
        ctx.textAlign = 'left'; ctx.textBaseline = 'alphabetic';
        const layout = noteLayout(d);
        if (!layout) { ctx.restore(); return; }
        const { noteX, noteY, width, lines, widths, lineHeight, horizontal } = layout;
        for (let i = 0; i < lines.length; i++) {
          // Canvas direction shapes Persian text while x remains a physical left edge.
          ctx.direction = /[\u0590-\u08ff]/.test(lines[i]) ? 'rtl' : 'ltr';
          const lineX = horizontal === 'center' ? noteX + (width - widths[i]) / 2
            : horizontal === 'right' ? noteX + width - widths[i] : noteX;
          ctx.fillText(lines[i], lineX, noteY + i * lineHeight);
        }
        ctx.restore();
      }
    });
    const chosen = all.filter(d => selectedIds.has(d.id));
    const frame = tool === 'none' ? groupFrame(chosen) : null;
    if (frame) {
      ctx.globalAlpha = 0.9;
      ctx.strokeStyle = style.accent; ctx.lineWidth = 1; ctx.setLineDash([4, 3]);
      ctx.beginPath(); ctx.rect(frame.left, frame.top, frame.right - frame.left, frame.bottom - frame.top); ctx.stroke();
      ctx.setLineDash([]);
    }
    // Never in an exported picture: the marker is an editing aid, not a drawing.
    if (typing && !forcedRatio) drawTextMarker(typing);
    ctx.restore();
  }

  /**
   * Marks the note in the editor: a caret where the text will start while it is
   * blank, a dashed frame around it once there is something to frame.
   */
  function drawTextMarker(d) {
    const x = geometry.xOfTime(d.t1), y = geometry.yAt(d.p1);
    if (!Number.isFinite(x) || !Number.isFinite(y)) return;
    const { fontSize } = textStyle(d);
    const text = String(d.text || '');
    ctx.save();
    ctx.globalAlpha = 0.9;
    ctx.strokeStyle = style.accent;
    ctx.beginPath();
    if (!text.trim()) {
      ctx.lineWidth = 1.5;
      ctx.setLineDash([]);
      ctx.moveTo(x, y - fontSize * 0.92); ctx.lineTo(x, y + fontSize * 0.24);
    } else {
      const rtl = isRtlText(text);
      ctx.font = textFont(d);
      ctx.direction = rtl ? 'rtl' : 'ltr';
      ctx.textAlign = 'start';
      ctx.textBaseline = 'alphabetic';
      const metrics = ctx.measureText(text);
      // Ink bounds where the browser reports them (italics lean past the advance).
      const before = Number.isFinite(metrics.actualBoundingBoxLeft) ? metrics.actualBoundingBoxLeft : (rtl ? metrics.width : 0);
      const after = Number.isFinite(metrics.actualBoundingBoxRight) ? metrics.actualBoundingBoxRight : (rtl ? 0 : metrics.width);
      ctx.lineWidth = 1;
      ctx.setLineDash([4, 3]);
      ctx.rect(x - before - 6, y - fontSize * 1.05 - 2, before + after + 12, fontSize * 1.5 + 4);
    }
    ctx.stroke();
    ctx.setLineDash([]);
    ctx.restore();
  }

  function drawAlerts() {
    if (!geometry) return;
    const { plot, band, yAt, span } = geometry;
    const levels = alerts.map((a) => ({ price: Number(a.targetPrice ?? a.target), label: 'Alert', color: style.accent }));
    if (draftPrice != null) levels.push({ price: draftPrice, label: 'New alert', color: '#000000' });
    ctx.save();
    ctx.font = font(11.5, 600);
    levels.forEach(({ price, label, color }) => {
      if (!Number.isFinite(price)) return;
      const y = yAt(price);
      if (y < plot.top || y > plot.bottom) return;
      ctx.strokeStyle = color;
      ctx.fillStyle = color;
      ctx.setLineDash([6, 4]);
      ctx.beginPath(); ctx.moveTo(plot.left, y); ctx.lineTo(plot.right, y); ctx.stroke();
      ctx.setLineDash([]);
      ctx.fillText(`${label} · ${price.toFixed(priceTicks(geometry.low, geometry.low + span, band.height).decimals)}`, plot.left + 8, y - 6);
    });
    ctx.restore();
  }
  function drawAxis(width, low, span, yAt, liveClose) {
    const { plot, band } = geometry;
    const high = low + span;
    ctx.save();
    ctx.fillStyle = style.axisText;
    ctx.font = font(12);
    ctx.textAlign = 'left';
    ctx.textBaseline = 'middle';
    const { values, decimals } = priceTicks(low, high, band.height);
    const last = snapshot.candles?.[snapshot.candles.length - 1];
    const close = Number(last?.c);
    const clock = !snapshot.loading && !snapshot.failed && !snapshot.replay
      ? candleCountdown(last?.t, snapshotIntervalMs(snapshot), Date.now()) : null;
    let chip = null;
    if (Number.isFinite(close) && close >= low && close <= high) {
      const shownClose = liveClose == null ? close : liveClose;
      const y = crisp(yAt(clamp(shownClose, low, high)));
      const height = clock ? 34 : 20;
      const top = clamp(y - 10, plot.top, Math.max(plot.top, plot.bottom - height));
      chip = { top, height, colour: shownClose >= last.o ? style.bull : style.bear };
    }
    values.forEach((price) => {
      const y = Math.round(yAt(price)) + 0.5;
      if (chip && y >= chip.top - 6 && y <= chip.top + chip.height + 6) return;
      ctx.fillText(price.toFixed(decimals), width - AXIS_WIDTH + 8, y);
    });
    // No horizontal price guide; keep the current price and its timer together.
    if (chip) {
      const boxX = width - AXIS_WIDTH;
      ctx.fillStyle = chip.colour;
      ctx.beginPath();
      if (typeof ctx.roundRect === 'function') ctx.roundRect(boxX, chip.top, AXIS_WIDTH - 2, chip.height, 3);
      else ctx.rect(boxX, chip.top, AXIS_WIDTH - 2, chip.height);
      ctx.fill();
      ctx.fillStyle = onColor(chip.colour);
      ctx.font = font(12, 600);
      ctx.fillText(close.toFixed(decimals), boxX + 8, chip.top + 10);
      if (clock) {
        ctx.font = font(10);
        ctx.fillText(clock, boxX + 8, chip.top + 25);
      }
    }
    ctx.restore();
  }

  function drawTimeAxis(candles, xAt, plot, height, barWidth) {
    ctx.save();
    ctx.fillStyle = style.axisText;
    ctx.textAlign = 'center';
    ctx.textBaseline = 'middle';
    const y = plot.bottom + TIME_HEIGHT / 2 + 1;
    timeTicks(candles, barWidth).forEach(({ index, label, strong }) => {
      const x = xAt(index + geometry.start);
      if (x < plot.left + 14 || x > plot.right - 14) return;
      ctx.font = font(12, strong ? 700 : 400);
      ctx.fillText(label, x, y);
    });
    void height;
    ctx.restore();
  }

  function drawLegend(width) {
    ctx.save();
    ctx.textAlign = 'left';
    ctx.textBaseline = 'top';
    ctx.fillStyle = style.legendTitle;
    ctx.font = font(13, 700);
    const title = snapshot.displaySymbol || snapshot.symbol || '\u2014';
    ctx.fillText(title, 14, 11);
    const titleWidth = ctx.measureText(title).width;
    ctx.fillStyle = style.legendLabel;
    ctx.font = font(11.5);
    const subtitle = `${snapshot.interval || ''} \u00b7 ${snapshot.candles?.length || 0} bars`;
    ctx.fillText(subtitle, 14, 29);
    const subWidth = ctx.measureText(subtitle).width;
    // The legend is painted here, but the indicators pill is a DOM element and
    // cannot measure canvas text. Publish where the legend ends so the pill can
    // sit on this row, right after the name, instead of guessing a width.
    const right = Math.round(14 + Math.max(titleWidth, subWidth));
    if (legendRight !== right) {
      legendRight = right;
      root.style.setProperty('--chart-legend-right', `${right}px`);
    }
    void width;
    ctx.restore();
  }

  function crosshairChipRect(rx, ry, rw, rh) {
    ctx.beginPath();
    if (typeof ctx.roundRect === 'function') ctx.roundRect(rx, ry, rw, rh, 3);
    else ctx.rect(rx, ry, rw, rh);
    ctx.fill();
  }

  /**
   * The guide of the pane the pointer is on, repeated on its siblings: the same
   * timestamp and the same price, each chart on its own scale — so one glance
   * says where the cursor sits on every timeframe at once.
   */
  function drawMirroredCrosshair(width) {
    if (!mirrorCross || !geometry) return;
    const { plot, band, low, span, xOfTime, yAt } = geometry;
    const rawX = xOfTime(mirrorCross.t);
    const price = mirrorCross.p;
    const hasPrice = Number.isFinite(price);
    const rawY = hasPrice ? yAt(price) : null;
    // A narrower/zoomed sibling may not contain the source coordinate. Keep
    // its guide at the nearest edge and mark the chip as off-screen rather
    // than dropping one axis (or suggesting the edge is the actual value).
    const showX = Number.isFinite(rawX);
    const showY = Number.isFinite(rawY);
    const x = clamp(rawX, plot.left, plot.right - 1);
    const y = clamp(rawY, plot.top, plot.bottom - 1);
    if (!showX && !showY) return;
    ctx.save();
    ctx.strokeStyle = style.crosshair;
    ctx.lineWidth = 1;
    ctx.setLineDash([4, 4]);
    ctx.beginPath();
    if (showX) { ctx.moveTo(crisp(x), plot.top); ctx.lineTo(crisp(x), plot.bottom); }
    if (showY) { ctx.moveTo(plot.left, crisp(y)); ctx.lineTo(plot.right, crisp(y)); }
    ctx.stroke();
    ctx.setLineDash([]);
    ctx.font = font(12);
    ctx.textBaseline = 'middle';
    if (showY) {
      const { decimals } = priceTicks(low, low + span, band.height);
      ctx.fillStyle = style.crosshairChip;
      const chipY = clamp(y, plot.top + 10, plot.bottom - 10);
      crosshairChipRect(width - AXIS_WIDTH, chipY - 10, AXIS_WIDTH - 2, 20, 3);
      ctx.fillStyle = style.chipText;
      ctx.textAlign = 'left';
      const arrow = rawY < plot.top ? '↑' : rawY > plot.bottom ? '↓' : '';
      ctx.fillText(arrow + price.toFixed(decimals), width - AXIS_WIDTH + 5, chipY + 0.5, AXIS_WIDTH - 10);
    }
    if (showX) {
      const arrow = rawX < plot.left ? '← ' : rawX > plot.right ? '→ ' : '';
      const stamp = arrow + new Date(mirrorCross.t).toLocaleString('en-GB', {
        weekday: 'short', day: '2-digit', month: 'short', hour: '2-digit', minute: '2-digit', hour12: false,
      }).replace(',', '');
      const chipW = ctx.measureText(stamp).width + 16;
      const chipX = Math.max(plot.left, Math.min(plot.right - chipW, x - chipW / 2));
      ctx.fillStyle = style.crosshairChip;
      crosshairChipRect(chipX, plot.bottom + 2, chipW, TIME_HEIGHT - 3);
      ctx.fillStyle = style.chipText;
      ctx.textAlign = 'center';
      ctx.fillText(stamp, chipX + chipW / 2, plot.bottom + TIME_HEIGHT / 2 + 1);
    }
    ctx.restore();
  }

  function drawCrosshair(width) {
    if (!geometry) return;
    if (!cursor) { drawMirroredCrosshair(width); return; }
    const { plot, band, start, slot, low, span, timeForIndex } = geometry;
    if (cursor.x < plot.left || cursor.x > plot.right || cursor.y < plot.top || cursor.y > plot.bottom) {
      onHover?.(null);
      return;
    }
    const cursorIndex = start + (cursor.x - plot.left) / slot - 0.5 - geometry.shift;
    const index = Math.round(cursorIndex);
    const candle = index >= start && index < geometry.end ? snapshot.candles[index] : null;
    const cursorTime = Math.round(timeForIndex(cursorIndex));
    const price = low + ((band.bottom - clamp(cursor.y, plot.top, plot.bottom)) / band.height) * span;
    const x = crisp(cursor.x);
    const y = crisp(cursor.y);
    ctx.save();
    ctx.strokeStyle = style.crosshair;
    ctx.lineWidth = 1;
    ctx.setLineDash([4, 4]);
    ctx.beginPath();
    // Both guides follow the pointer, including the blank space past the last bar.
    ctx.moveTo(x, plot.top);
    ctx.lineTo(x, plot.bottom);
    ctx.moveTo(plot.left, y);
    ctx.lineTo(plot.right, y);
    ctx.stroke();
    ctx.setLineDash([]);

    const { decimals } = priceTicks(low, low + span, band.height);
    ctx.font = font(12);
    ctx.textBaseline = 'middle';
    ctx.fillStyle = style.crosshairChip;
    crosshairChipRect(width - AXIS_WIDTH, y - 10, AXIS_WIDTH - 2, 20, 3);
    ctx.fillStyle = style.chipText;
    ctx.textAlign = 'left';
    ctx.fillText(price.toFixed(decimals), width - AXIS_WIDTH + 8, y + 0.5);

    // Time chip on the time axis under the vertical line.
    const stamp = new Date(cursorTime).toLocaleString('en-GB', {
      weekday: 'short', day: '2-digit', month: 'short', hour: '2-digit', minute: '2-digit', hour12: false,
    }).replace(',', '');
    const chipW = ctx.measureText(stamp).width + 16;
    const chipX = Math.max(plot.left, Math.min(plot.right - chipW, x - chipW / 2));
    ctx.fillStyle = style.crosshairChip;
    crosshairChipRect(chipX, plot.bottom + 2, chipW, TIME_HEIGHT - 3);
    ctx.fillStyle = style.chipText;
    ctx.textAlign = 'center';
    ctx.fillText(stamp, chipX + chipW / 2, plot.bottom + TIME_HEIGHT / 2 + 1);
    ctx.restore();
    onHover?.({ time: cursorTime, candle, price, index });
  }

  function watermark(width, height, text) {
    ctx.save();
    ctx.fillStyle = style.axisText;
    ctx.font = font(12);
    ctx.textAlign = 'center';
    ctx.textBaseline = 'middle';
    ctx.fillText(text, width / 2, height / 2);
    ctx.restore();
  }
  function axisPrecision(span) {
    if (span >= 1000) return 0;
    if (span >= 100) return 1;
    if (span >= 10) return 2;
    if (span >= 1) return 3;
    return 5;
  }

  schedule();
  return {
    update(next) {
      const previousTail = snapshot.replay ? snapshot.candles?.[snapshot.candles.length - 1]?.t : null;
      const symbolChanged = next && next.symbol !== snapshot.symbol;
      const changed = next && (symbolChanged || next.interval !== snapshot.interval);
      if (changed) {
        if (!symbolChanged && pendingOffset === null) pendingOffset = offsetBars;
        // Never carry an unfinished gesture into another set of candles — nor a
        // half-typed note: storing it now could file it under the wrong chart.
        discardText();
        cancelGesture();
        selectDrawing(null);
        cursor = null;
        // A mirrored guide belongs to one instrument; never carry it across.
        if (attachedTarget) attachedEditor.cancel();
        if (symbolChanged) mirrorCross = null;
        onHover?.(null);
      }
      snapshot = next || snapshot;
      const tailTime = snapshot.candles?.[snapshot.candles.length - 1]?.t;
      if (!snapshot.replay || changed || previousTail == null || tailTime < previousTail) revealStarted = -Infinity;
      else if (tailTime > previousTail) {
        revealStarted = window.performance.now();
        revealDuration = 0.85 * REPLAY_STEP_MS / (snapshot.replaySpeed || 1);
      }
      refreshCountdownTimer();
      positionTraceCache.clear();
      const latest = snapshot.candles?.[snapshot.candles.length - 1];
      if (latest && Number.isFinite(latest.c)) {
        liveTransition.update(latest.t, latest.c, window.performance.now(), changed || !!snapshot.loading || !!snapshot.failed);
      } else liveTransition.reset();
      // Changing timeframe must retain the user's candle width, pan and manual
      // price scale. A different instrument still starts with a fresh view.
      if (symbolChanged) { drawingHistory.clear(); resetView(); }
      else if (pendingOffset !== null && total() > 1) {
        // A partial initial feed may be too short for the old pan. Use the
        // available range for now and retry until the feed completes.
        const wanted = pendingOffset;
        offsetBars = wanted;
        clampOffset();
        if (offsetBars === wanted || !snapshot.loading) pendingOffset = null;
      }
      schedule();
    },
    setStyle(next) { style = { ...style, ...(next || {}) }; schedule(); },
    getStyle() { return { ...style }; },
    /** Offscreen captures: fit the price window to the drawings as well. */
    setFitDrawings(next) { fitDrawings = next === true; schedule(); },
    captureViewSize() {
      const { width, height } = rootContentSize();
      return { bars: timeSlots(), width, height };
    },
    // Frame the target timeframe at the source chart's scale. Expand the
    // window for drawings; never crop everything but the position box.
    fitJournalView(view) {
      if (!total()) return;
      const g = makeGeometry(1280, 720);
      const right = total() - 1;
      const count = Math.max(1, view?.bars || Math.min(total(), 300));
      let lo = Math.max(0, right - count + 1), hi = right;
      for (const drawing of drawings) {
        const times = [drawing.t1, drawing.t2];
        if (Array.isArray(drawing.points)) for (const pt of drawing.points) times.push(pt.t);
        for (const t of times) if (Number.isFinite(t)) {
          const index = g.indexForTime(t);
          lo = Math.min(lo, index); hi = Math.max(hi, index);
        }
      }
      barsVisible = Math.max(total() === 1 ? 8 : count, Math.ceil((hi - lo + 1) * 1.06));
      manualTimeScale = true;
      const center = (lo + hi) / 2;
      const base = total() - Math.ceil(barsVisible) / 2 - 0.5 - center;
      if (base + 0.5 * RIGHT_GAP_BARS <= 0) offsetBars = base + 0.5 * RIGHT_GAP_BARS;
      else if (base >= RIGHT_GAP_BARS) offsetBars = base;
      else offsetBars = (base + 0.5 * RIGHT_GAP_BARS) / 1.5;
      userSpan = null; userMid = null;
      schedule();
    },
    setAlertMode(enabled) {
      cancelGesture();
      alertMode = enabled;
      canvas.style.cursor = enabled ? 'crosshair' : 'grab';
      schedule();
    },
    setAlerts(next) { alerts = Array.isArray(next) ? next : []; schedule(); },
    /**
     * Armed time alerts for the instrument on screen. Each entry is
     * `{ id, triggerTime, label? }`; they are drawn as vertical rules so a time
     * alert is visibly a different kind from a price line.
     */
    setTimeAlerts(next) { timeAlerts = Array.isArray(next) ? next : []; schedule(); },
    /** The drawing behind an id, for a menu that must act on what was tapped. */
    findDrawing(id) { return drawings.find(d => d.id === id) || null; },
    /** Select one drawing by id (the menu needs a selection to edit its note). */
    setSelectionById(id, anchor = null) {
      const target = drawings.find(d => d.id === id);
      if (!target) return false;
      selectDrawing(target, false, 'tap', anchor);
      return true;
    },
    /** Replace the note on one drawing by id. */
    editAttachedNote,
    setNoteById(id, note) {
      const target = drawings.find(d => d.id === id);
      if (!target || !noteTools.has(target.tool)) return false;
      pushHistory();
      drawings = drawings.map(d => (d.id === id ? { ...d, note: String(note || '').slice(0, 160) } : d));
      notifySelection(); emitDrawings();
      return true;
    },
    /**
     * Where a drawing sits on screen, relative to the plot, so a menu can open
     * beside it. A box anchors at its centre, a level at its visible middle.
     */
    drawingPoint(id) {
      const d = drawings.find(entry => entry.id === id);
      if (!geometry || !d) return null;
      const { plot, xOfTime, yAt } = geometry;
      let x; let y;
      if (d.tool === 'h') { x = (plot.left + plot.right) / 2; y = yAt(d.p1); }
      else if (d.tool === 'v') { x = xOfTime(d.t1); y = (plot.top + plot.bottom) / 2; }
      else { x = (xOfTime(d.t1) + xOfTime(d.t2)) / 2; y = (yAt(d.p1) + yAt(d.p2)) / 2; }
      if (!Number.isFinite(x) || !Number.isFinite(y)) return null;
      return { x, y };
    },
    /** Delete one drawing by id, used by the box menu without changing selection. */
    deleteDrawingById(id) {
      if (!drawings.some(d => d.id === id)) return false;
      pushHistory();
      drawings = drawings.filter(d => d.id !== id);
      setSelection([...selectedIds].filter(key => selectedIds.has(key) && key !== id), selectedId === id ? null : selectedId);
      emitDrawings();
      return true;
    },
    /** Lock or unlock one drawing by id; locked shapes resist every edit. */
    toggleLockById(id) {
      const target = drawings.find(d => d.id === id);
      if (!target) return false;
      pushHistory();
      drawings = drawings.map(d => (d.id === id ? { ...d, locked: !d.locked } : d));
      setSelection([...selectedIds], selectedId);
      emitDrawings();
      return true;
    },
    getInsights() { return insights; },
    setInsights(next) { insights = { boxes: [], hlines: [], lines: [], plots: [], labels: [], bgcolors: [], tables: [], ...(next || {}) }; schedule(); },
    setDrawings(next) {
      // Never replace the underlying object halfway through a drag.
      if (gesture?.mode === 'edit') return;
      const incoming = Array.isArray(next) ? next.map((d) => ({ ...d })) : [];
      // Undo snapshots must never overwrite newer changes from another device.
      if (!sameDrawings(incoming, drawings)) drawingHistory.clear();
      drawings = incoming;
      dropOrphanText();
      setSelection([...selectedIds], selectedId);
      schedule();
    },
    /**
     * A sibling pane's copy of the shared sheet: repaint what is drawn without
     * touching this chart's undo history, selection or note editor — those
     * belong to whoever holds the pointer.
     */
    setMirrorDrawings(next) {
      if (gesture?.mode === 'edit') return;
      drawings = Array.isArray(next) ? next.map((d) => ({ ...d })) : [];
      schedule();
    },
    /** Mirror another pane's crosshair: a timestamp and, when known, a price. */
    setCrosshairMirror(point) {
      const next = point && Number.isFinite(point.t)
        ? { t: point.t, p: Number.isFinite(point.p) ? point.p : null }
        : null;
      const unchanged = (next === null && mirrorCross === null)
        || (next && mirrorCross && next.t === mirrorCross.t && next.p === mirrorCross.p);
      // Touch panes need not receive a mouseleave. A sibling taking ownership
      // supersedes any leftover local cursor, including on the next chart tick.
      if (unchanged && !(next && cursor)) return;
      if (next) cursor = null;
      mirrorCross = next;
      schedule();
    },
    setTool(next) {
      // Arming another tool keeps the note being typed. Returning to the cursor
      // must not touch it: placing a note is exactly what sends the rail there.
      if ((next || 'none') !== 'none') finishText();
      cancelGesture(); tool = next || 'none'; if (tool !== 'none') selectDrawing(null); canvas.style.cursor = tool === 'none' ? 'grab' : 'crosshair'; schedule();
    },
    getTool() { return tool; },
    deleteSelected,
    setMultiSelectMode(active) { multiSelectMode = !!active; },
    groupSelected() {
      const selected = selectedDrawings();
      if (selected.length < 2) return false;
      // Avoid a group whose other members cannot travel to the phone.
      if (new Set(selected.map(d => SUPPORTED_SYNC.has(d.tool))).size > 1) return false;
      pushHistory();
      drawings = groupSelection(drawings, selectedIds, newId());
      setSelection([...selectedIds], selectedId); emitDrawings(); return true;
    },
    ungroupSelected() {
      if (!selectedDrawings().some(d => d.groupId)) return false;
      pushHistory();
      drawings = ungroupSelection(drawings, selectedIds);
      setSelection([...selectedIds], selectedId); emitDrawings(); return true;
    },
    toggleSelectedLock() {
      const selected = selectedDrawing();
      if (!selected || selectedIds.size !== 1) return;
      pushHistory();
      const next = { ...selected, locked: !selected.locked };
      drawings = drawings.map(d => d.id === selected.id ? next : d);
      notifySelection(); emitDrawings();
    },
    duplicateSelected() {
      const chosen = selectedDrawings();
      if (!chosen.length) return false;
      // The shared endpoint has a 400-item limit. Do not send a lossy list.
      if (drawings.filter(d => SUPPORTED_SYNC.has(d.tool)).length + chosen.filter(d => SUPPORTED_SYNC.has(d.tool)).length > 400) return false;
      pushHistory();
      const copies = duplicateDrawings(chosen, newId);
      drawings.push(...copies);
      setSelection(copies.map(d => d.id), copies[0].id);
      emitDrawings(); return true;
    },
    setSelectedPosition({ entry, target, stop } = {}) {
      const d = selectedDrawing();
      if (!d || d.locked || selectedIds.size !== 1 || !isPosition(d.tool) ||
          ![entry, target, stop].every(Number.isFinite) ||
          (d.tool === 'long' ? !(stop < entry && entry < target) : !(target < entry && entry < stop))) return false;
      if (entry === d.p1 && target === d.p2 && stop === d.stopPrice) return true;
      pushHistory();
      drawings = drawings.map(item => item.id === d.id ? { ...item, p1: entry, p2: target, stopPrice: stop } : item);
      notifySelection(); emitDrawings(); return true;
    },
    setSelectedNote(text) {
      const selected = selectedDrawing();
      if (!selected || !noteTools.has(selected.tool) || selectedIds.size !== 1) return;
      const note = String(text ?? '').trim().slice(0, 160);
      if (note === (selected.note || '')) return;
      pushHistory();
      drawings = drawings.map(d => d.id === selectedId ? { ...d, note } : d);
      notifySelection(); emitDrawings();
    },
    /**
     * Open the in-chart editor on a stored text note: the same card that places
     * a new one, beside the note, with its text, typeface and colour.
     */
    editText(id) { return editTextById(id); },
    editSelectedText() {
      const selected = selectedDrawing();
      return !!selected && selectedIds.size === 1 && editTextById(selected.id);
    },
    /** True while a note is being typed in the editor. */
    isEditingText() { return textEditor.isOpen(); },
    setSelectedText(text) {
      const selected = selectedDrawing();
      if (!selected || selected.tool !== 'text' || selectedIds.size !== 1) return;
      const value = String(text ?? '').trim().slice(0, TEXT_NOTE_LIMIT);
      if (value === (selected.text || '')) return;
      pushHistory();
      drawings = drawings.map(d => d.id === selectedId ? { ...d, text: value } : d);
      notifySelection(); emitDrawings();
    },
    setSelectedStyle({ color, width, dash, fillColor, fillOpacity, channelWidth, targetColor, stopColor, midLine, notePosition, fontFamily, fontSize, fontWeight, fontStyle } = {}) {
      const selected = selectedDrawings();
      if (!selected.length) return;
      // `dash` arrives as a style name ('solid' | 'dashed' | 'dotted') from the
      // toolbar. Storing that string made every later frame call
      // `ctx.setLineDash('dashed')`, which throws (setLineDash wants an array of
      // lengths) and aborted the rest of the frame — that is the stray outline
      // and the frozen canvas the user saw after changing a line style.
      const hasDash = dash !== undefined;
      const dashValue = hasDash ? dashFromStyle(dash) : null;
      const changed = new Map();
      for (const d of selected) {
        const next = { ...d };
        if (typeof color === 'string' && /^#[0-9a-f]{6}$/i.test(color)) next.color = color.toLowerCase();
        if (Number.isFinite(width)) next.width = clamp(width, 1, 6);
        if (hasDash) next.dash = dashValue;
        const supportsFill = ['rect', 'ellipse', 'channel'].includes(d.tool);
        if (supportsFill && typeof fillColor === 'string' && /^#[0-9a-f]{6}$/i.test(fillColor)) {
          next.fillColor = fillColor.toLowerCase();
          if (d.tool === 'ellipse' && d.fillOpacity == null && !Number.isFinite(fillOpacity)) next.fillOpacity = 0.16;
        }
        if (supportsFill && Number.isFinite(fillOpacity)) next.fillOpacity = clamp(fillOpacity, 0, 1);
        if (d.tool === 'channel' && Number.isFinite(channelWidth)) next.channelWidth = clamp(channelWidth, 4, 400);
        const isPositionTool = d.tool === 'long' || d.tool === 'short';
        if (isPositionTool && typeof targetColor === 'string' && /^#[0-9a-f]{6}$/i.test(targetColor)) next.targetColor = targetColor.toLowerCase();
        if (isPositionTool && typeof stopColor === 'string' && /^#[0-9a-f]{6}$/i.test(stopColor)) next.stopColor = stopColor.toLowerCase();
        if (d.tool === 'rect' && midLine !== undefined) next.midLine = isMidLine(midLine);
        if (['top-left', 'top-center', 'top-right', 'middle-left', 'middle-center', 'middle-right', 'bottom-left', 'bottom-center', 'bottom-right'].includes(notePosition)) next.notePosition = notePosition;
        if (d.tool === 'text') {
          if (TEXT_FONTS.includes(fontFamily)) next.fontFamily = fontFamily;
          if (Number.isFinite(fontSize)) next.fontSize = clamp(fontSize, 10, 48);
          if ([400, 500, 600, 700].includes(Number(fontWeight))) next.fontWeight = Number(fontWeight);
          if (fontStyle === 'normal' || fontStyle === 'italic') next.fontStyle = fontStyle;
        }
        const keys = ['color', 'width', 'dash', 'fillColor', 'fillOpacity', 'channelWidth', 'targetColor', 'stopColor', 'midLine', 'notePosition', 'fontFamily', 'fontSize', 'fontWeight', 'fontStyle'];
        const patch = {};
        for (const key of keys) if (next[key] !== d[key]) patch[key] = next[key];
        if (!Object.keys(patch).length) continue;
        changed.set(d.id, next);
        if (STYLE_TOOLS.has(d.tool)) drawingStyles.tools[d.tool] = { ...drawingStyles.tools[d.tool], ...patch };
      }
      if (!changed.size) return;
      saveDrawingStyles();
      pushHistory();
      drawings = drawings.map(d => changed.get(d.id) || d);
      notifySelection(); emitDrawings();
    },
    getDrawingStyle() { return { color: drawColor, width: drawWidth, dash: drawDash }; },
    setDrawingStyle({ color, width, dash } = {}) {
      const changes = cleanDrawingStyle({ color, width, dash });
      if (changes.color) drawColor = changes.color;
      if (changes.width != null) drawWidth = changes.width;
      // Same rule as a selected drawing: a style name must never be stored raw.
      if (dash !== undefined) { drawDash = dashFromStyle(dash); changes.dash = drawDash; }
      Object.assign(drawingStyles.defaults, changes);
      // The main toolbar explicitly sets the global default for future shapes.
      // Drop the corresponding per-tool overrides so that choice is visible.
      for (const value of Object.values(drawingStyles.tools)) for (const key of Object.keys(changes)) delete value[key];
      saveDrawingStyles();
      schedule();
    },
    undo: undoDrawings,
    redo: redoDrawings,
    /**
     * The drawings as they are right now, for features that file the chart
     * somewhere (Send to journal). Copies, so a caller cannot mutate the chart.
     */
    getDrawings() { return drawings.map((d) => ({ ...d })); },
    /**
     * The verdict for every position on the chart, keyed by drawing id.
     *
     * `getDrawings()` returns geometry only; whether a setup was stopped is read
     * from the candles and the box's own clock, which is work this module already
     * does for the canvas. Exposing it means "Send to journal" files the same
     * verdict the chart is showing instead of re-deriving it — the two can never
     * disagree about a trade being OPEN.
     */
    getPositionVerdicts() {
      const out = {};
      for (const d of drawings) {
        if (!isPosition(d.tool) || !Number.isFinite(d.stopPrice)) continue;
        const traceStart = snapshot.replay ? Math.min(d.t1, d.t2) : d.t1;
        const traceEnd = snapshot.replay ? undefined : d.t2;
        const trace = positionTrace(snapshot.candles, traceStart, d.p1, d.p2, d.stopPrice, positionIntervalMs(), traceEnd);
        if (trace) out[d.id] = trace;
      }
      return out;
    },
    /**
     * A PNG data URL of exactly what the canvas shows. Encoding happens here
     * because the canvas lives here; the caller only decides where it goes.
     */
    toImageDataUrl(type = 'image/png') {
      try { return canvas.toDataURL(type); } catch { return null; }
    },
    clearDrawings() {
      cancelGesture();
      if (tool === 'v') { tool = 'none'; canvas.style.cursor = 'grab'; onToolChange?.('none'); }
      const protectedGroups = new Set(drawings.filter(d => d.locked && d.groupId).map(d => d.groupId));
      const keep = d => d.locked || (d.groupId && protectedGroups.has(d.groupId));
      if (!drawings.some(d => !keep(d))) { schedule(); return; }
      pushHistory();
      drawings = drawings.filter(keep);
      setSelection([...selectedIds], selectedId);
      emitDrawings();
    },
    supportedSyncTools: SUPPORTED_SYNC,
    redraw: schedule,
    /** Render the current view at [scale]x (default 3x) and resolve a PNG blob. */
    exportImage(scale = 3) {
      const savedCursor = cursor;
      cursor = null;
      forcedRatio = Math.max(1, Math.min(6, scale));
      draw();
      return new Promise((resolve, reject) => {
        canvas.toBlob((blob) => {
          forcedRatio = 0;
          cursor = savedCursor;
          draw();
          if (blob) resolve(blob); else reject(new Error('PNG export failed.'));
        }, 'image/png');
      });
    },
    /**
     * Restore the default viewport (fit the latest bars). The double-click
     * shortcut is gone at the user's request; this stays for scripted callers.
     */
    resetView() { resetView(); schedule(); },
    /** Internal: screen positions of the single-selection draw handles. Tests drag by these; nothing is painted. */
    handlePoints() {
      if (tool !== 'none') return [];
      if (selectedIds.size > 1) {
        const frame = groupFrame(selectedDrawings());
        return frame ? frame.anchors.map(({ part, x, y }) => ({ part, x, y })) : [];
      }
      const selected = selectedDrawing();
      return selected ? handles(selected).map(({ part, x, y }) => ({ part, x, y })) : [];
    },
    destroy() {
      textSession = null;
      textEditor.destroy();
      window.clearTimeout(noteTimer); attachedEditor.destroy(); noteButton.remove(); noteMarker.remove();
      root.removeEventListener('pointerleave', delayHideNote);
      observer.disconnect();
      document.removeEventListener('visibilitychange', onVisibilityChange);
      if (countdownTimer != null) window.clearTimeout(countdownTimer);
      resolutionQuery?.removeEventListener?.('change', onResolutionChange);
      resolutionQuery?.removeListener?.(onResolutionChange);
      window.removeEventListener('resize', onViewportResize);
      window.visualViewport?.removeEventListener('resize', onViewportResize);
      window.removeEventListener('scroll', onScroll, true);
      window.visualViewport?.removeEventListener('scroll', onScroll);
      if (frame) window.cancelAnimationFrame(frame);
      canvas.remove();
    },
  };
}

function defaultStyle() {
  return {
    background: '#101010',
    grid: 'rgba(233, 228, 214, 0.08)',
    axisText: '#8b877b',
    crosshair: 'rgba(233, 228, 214, 0.4)',
    crosshairChip: '#2b2e31',
    chipText: '#f7f8f9',
    legendTitle: '#e9e4d6',
    legendLabel: '#8b877b',
    accent: '#3bc47a',
    timeAlert: '#e0a63a',
    bull: '#0ab312',
    bear: '#0f0f0f',
  };
}
