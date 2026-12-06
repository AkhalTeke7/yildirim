/**
 * The component kit — the browser twin of `ui/components/DossierComponents.kt`.
 *
 * Same pieces, same names, same shapes: `DossierCard` -> `card`, `DossierButton`
 * -> `button` with `BONE | GHOST | RED`, `SectionLabel(rune, text)`,
 * `MonoLabel`, `PulseDot`. Views are built out of these and nothing else, so the
 * dashboard cannot drift away from the app's visual language.
 *
 * No framework: `el()` creates real nodes, and a view that re-renders replaces
 * the children of its own container. That is enough for tables of a few hundred
 * rows, which is the scale this app has.
 */

import { t } from './i18n.js';
import { layoutRect, viewportHeight, viewportWidth } from './viewport.js';
import { iconBadge } from './bento/icon-badge.js';
import { SHEET } from './bento/icon-sheet.js';
import { BAR_ART, TOOL_ART, TOOL_ART_EXTRA, iconArt } from './icon-art.js';

const ICONS = {
  inbox: ['M3 13l3-8h12l3 8', 'M3 13v6h18v-6', 'M3 13h5l1 3h6l1-3h5'],
  sun: ['M12 8a4 4 0 1 0 0 8 4 4 0 0 0 0-8', 'M12 2v2M12 20v2M2 12h2M20 12h2M5 5l2 2M17 17l2 2M5 19l2-2M17 7l2-2'],
  activity: ['M2 12h5l3-8 4 16 3-8h5'],
  key: ['M14 6a4 4 0 1 0 0 8 4 4 0 0 0 0-8', 'M11 13l-8 8M5 19l-2-2M8 16l-2-2'],
  sparkles: ['M12 2l3 7 7 3-7 3-3 7-3-7-7-3 7-3z'],
  bug: ['M12 9.5a3.5 4 0 0 1 3.5 4v3a3.5 4 0 0 1-7 0v-3a3.5 4 0 0 1 3.5-4z', 'M12 9.5V7', 'M9.6 6.2L8 3.8', 'M14.4 6.2L16 3.8', 'M8.5 12.5H5', 'M19 12.5h-3.5', 'M9 16.5l-2.4 2.4', 'M15 16.5l2.4 2.4'],
  brush: ['M3 19c2.3-4.5 4.5-3.7 6-1.7 1.7 2.2 3.8.5 4.7-2.3', 'M12 11.8 18.3 5.5a2.1 2.1 0 0 1 3 3L15 14.8l-3 .8z', 'M16.8 7l3 3'],
  indicators: ['M3 17l5-8 5 5 8-11', 'M3 21h18'],
  function: ['M4 19c2 0 3-1 3-4V9c0-3 1-4 3-4', 'M5 11h6', 'M14 9l6 6', 'M20 9l-6 6'],
  attach: ['M12 3v10', 'M8 9l4 4 4-4', 'M5 15v4h14v-4'],
  cursor: ['M5 3l14 8-6 2-2 6z'],
  trend: ['M6.8 17.2 17.2 6.8', 'M3.8 18.7a2.1 2.1 0 1 0 4.2 0 2.1 2.1 0 0 0-4.2 0z', 'M16 5.3a2.1 2.1 0 1 0 4.2 0 2.1 2.1 0 0 0-4.2 0z'],
  ray: ['M6 18L20 5', 'M16 5h4v4', 'M3 19a2 2 0 1 0 4 0 2 2 0 0 0-4 0'],
  extended: ['M3 20L21 4', 'M3 16v4h4', 'M17 4h4v4'],
  hline: ['M3 12h18', 'M7 9v6', 'M17 9v6'],
  vline: ['M12 3v18', 'M9 7h6', 'M9 17h6'],
  rect: ['M4 6h16v12H4z'],
  ellipse: ['M12 5c4.4 0 8 3.1 8 7s-3.6 7-8 7-8-3.1-8-7 3.6-7 8-7z'],
  fib: ['M5 4h14', 'M5 8h10', 'M5 11h14', 'M5 14h10', 'M5 17h14', 'M5 20h10'],
  channel: ['M4 14L19 5', 'M5 20l15-9', 'M4 14l1 6', 'M19 5l1 6'],
  text: ['M5 6h14', 'M12 6v13', 'M9 19h6'],
  longPosition: ['M4 4h16v16H4z', 'M4 13h16', 'M12 11V6', 'M9.5 8.5L12 6l2.5 2.5'],
  shortPosition: ['M4 4h16v16H4z', 'M4 11h16', 'M12 13v5', 'M9.5 15.5L12 18l2.5-2.5'],
  measure: ['M4 18L18 4', 'M4 18h5', 'M4 18v-5', 'M18 4h-5', 'M18 4v5'],
  eraser: ['M4 14l9-9a2 2 0 0 1 2.8 0l3.2 3.2a2 2 0 0 1 0 2.8L12 18H8z', 'M9 9l6 6', 'M12 18h8'],
  undo: ['M8 5L3 10l5 5', 'M3 10h11a6 6 0 0 1 0 12h-3'],
  redo: ['M16 5l5 5-5 5', 'M21 10H10a6 6 0 0 0 0 12h3'],
  copy: ['M9 9h11v11H9z', 'M4 15V4h11'],
  group: ['M3 3h8v8H3z', 'M13 13h8v8h-8z', 'M13 7h4v4M7 13v4h4'],
  ungroup: ['M3 3h8v8H3z', 'M13 13h8v8h-8z', 'M14 5l5 5M19 5l-5 5'],
  multiselect: ['M3 4h8v8H3z', 'M13 12h8v8h-8z', 'M6 8h3M7.5 6.5v3'],
  lock: ['M5 10h14v11H5z', 'M8 10V7a4 4 0 0 1 8 0v3'],
  unlock: ['M5 10h14v11H5z', 'M8 10V7a4 4 0 0 1 7-2'],
  trash: ['M3 6h18', 'M8 6V4h8v2', 'M6 6l1 14h10l1-14'],
  play: ['M7 4l13 8-13 8z'],
  rewind: ['M11 5 3 12l8 7z', 'M21 5l-8 7 8 7z'],
  stop: ['M6 6h12v12H6z'],
  refresh: ['M20 12a8 8 0 1 1-2.6-5.9', 'M20 4v5h-5'],
  save: ['M4 3h13l4 4v14H3V3z', 'M7 3v6h9V3', 'M7 21v-8h10v8'],
  plus: ['M12 5v14', 'M5 12h14'],
  arrowUpBar: ['M4 4h16', 'M12 21V9', 'M6.5 14.5L12 9l5.5 5.5'],
  arrowDownBar: ['M4 20h16', 'M12 3v12', 'M6.5 9.5L12 15l5.5-5.5'],
  playTrail: ['M8 5l11 7-11 7z'],
  pencil: ['M4 20h4L20 8l-4-4L4 16z', 'M14 6l4 4'],
  check: ['M4 12l6 6L20 6'],
  close: ['M6 6l12 12', 'M18 6L6 18'],
  download: ['M12 3v12', 'M7 11l5 5 5-5', 'M4 21h16'],
  upload: ['M12 21V9', 'M7 13l5-5 5 5', 'M4 3h16'],
  chevron: ['M9 6l6 6-6 6'],
  menu: ['M4 7h16', 'M4 12h16', 'M4 17h16'],
  share: ['M18 8a3 3 0 1 0 0-6 3 3 0 0 0 0 6', 'M6 15a3 3 0 1 0 0-6 3 3 0 0 0 0 6', 'M18 22a3 3 0 1 0 0-6 3 3 0 0 0 0 6', 'M8.6 10.5l6.8-4M8.6 13.5l6.8 4'],
  send: ['M4 12l16-8-6 16-2.5-7.5z'],
  arrowUp: ['M12 19V5', 'M5 12l7-7 7 7'],
  paperclip: ['M21 11.5l-8.2 8.2a5.5 5.5 0 0 1-7.8-7.8l8.2-8.2a3.7 3.7 0 0 1 5.2 5.2l-8.2 8.2a1.9 1.9 0 0 1-2.6-2.6l7.6-7.6'],
  columns: ['M4 5h16v14H4z', 'M12 5v14'],
  globe: ['M12 21a9 9 0 1 0 0-18 9 9 0 0 0 0 18', 'M3 12h18', 'M12 3a15 15 0 0 1 0 18', 'M12 3a15 15 0 0 0 0 18'],
  alert: ['M12 4l9 16H3z', 'M12 10v4', 'M12 17.5v.5'],
  chart: ['M4 20V8', 'M10 20V4', 'M16 20v-8', 'M22 20H2'],
  link: ['M10 14a4 4 0 0 0 5.7 0l2.3-2.3a4 4 0 1 0-5.7-5.7L11 7.3', 'M14 10a4 4 0 0 0-5.7 0L6 12.3a4 4 0 1 0 5.7 5.7l1.2-1.2'],
  device: ['M4 5h11v11H4z', 'M18 8h2v9h-6v-2', 'M7 19h5'],
  eye: ['M2 12s3.6-6 10-6 10 6 10 6-3.6 6-10 6-10-6-10-6z', 'M12 9.5a2.5 2.5 0 1 0 0 5 2.5 2.5 0 0 0 0-5z'],
  eyeOff: ['M3 3l18 18', 'M10.6 6.1A11.8 11.8 0 0 1 12 6c6.4 0 10 6 10 6a16 16 0 0 1-3.1 3.4', 'M6.2 7.7A16.6 16.6 0 0 0 2 12s3.6 6 10 6c1.6 0 3-.4 4.2-1', 'M10 10a2.8 2.8 0 0 0 4 4'],
  grid: ['M4 5h16v14H4z', 'M4 10h16', 'M10 10v9'],
  book: ['M4 5h7v15H4z', 'M13 5h7v15h-7z'],
  clock: ['M12 3a9 9 0 1 0 0 18 9 9 0 0 0 0-18z', 'M12 7v5l3 2'],
  bolt: ['M13 3L5 14h6l-1 7 8-11h-6z'],
  sliders: ['M4 8h10', 'M18 8h2', 'M4 16h4', 'M12 16h8', 'M14 5.5v5', 'M8 13.5v5'],
  smile: ['M12 3a9 9 0 1 0 0 18 9 9 0 0 0 0-18z', 'M8.5 10v.5', 'M15.5 10v.5', 'M8.5 14.5c1 1.4 2.2 2 3.5 2s2.5-.6 3.5-2'],
  expand: ['M9 4H4v5', 'M15 4h5v5', 'M15 20h5v-5', 'M9 20H4v-5'],
  candle: ['M4 7l6 4 6-4 4 3', 'M4 17l5-3 6 4 5-3'],
  bell: ['M12 3a6 6 0 0 0-6 6c0 5-2 6.5-2 6.5h16S18 14 18 9a6 6 0 0 0-6-6z', 'M10 20a2.2 2.2 0 0 0 4 0'],
  news: ['M4 5h12v14.5H5.5A1.5 1.5 0 0 1 4 18z', 'M16 8.5h4v9a1.5 1.5 0 0 1-1.5 1.5H16', 'M7 9h6', 'M7 12h6', 'M7 15.5h4'],
  image: ['M3 5h18v14H3z', 'M8.5 10.5v.01', 'M3.5 16.5l5-4.5 4 3.5 3.5-3 4.5 4'],
  monitor: ['M3 5h18v11H3z', 'M9 20h6', 'M12 16v4'],
  code: ['M9 7l-5 5 5 5', 'M15 7l5 5-5 5'],
  checklist: ['M4 6.5l2 2 3-3.5', 'M4 13l2 2 3-3.5', 'M13 7h7', 'M13 15h7', 'M4 19.5h16'],
  droplet: ['M12 3s6.2 6.6 6.2 10.9a6.2 6.2 0 1 1-12.4 0C5.8 9.6 12 3 12 3z'],
  lineWeight: ['M5 9h14', 'M5 15h14', 'M3 5v4', 'M21 5v4', 'M3 13v4', 'M21 13v4'],
  lineStyle: ['M3 12h5', 'M10 12h4', 'M16 12h5'],
  channelWidth: ['M4 19L16 7', 'M8 22L20 10', 'M14 5l2.5-2.5', 'M17 13l2.5-2.5'],
};

const FILLED = new Set(['play', 'rewind', 'stop', 'bolt']);

/**
 * Classic's drawing names that the sheet also has, word for word.
 *
 * The Classic kit and the sheet grew up separately, so a tool can mean the same
 * thing under two names (`longPosition` is the sheet's `long`, `brush` its
 * `pen`). Where the two do not obviously agree the Classic drawing stands, in a
 * badge: a wrong pictogram is worse than an unfamiliar one.
 */
const SHEET_NAMES = {
  cursor: 'cursor', trend: 'trend', ray: 'ray', rect: 'rect', text: 'text',
  eraser: 'eraser', longPosition: 'long', shortPosition: 'short', brush: 'pen',
  extended: 'expand', copy: 'copy', undo: 'undo', redo: 'redo', trash: 'trash',
  plus: 'plus', minus: 'minus', check: 'check', close: 'close', refresh: 'sync',
  search: 'search', sparkles: 'ray', bug: 'warn', image: 'image', share: 'share',
  send: 'send', clock: 'clock', globe: 'globe', inbox: 'inbox', book: 'journal',
  news: 'news', activity: 'live', device: 'desktop', code: 'fx', stop: 'stop',
  rewind: 'replay', bolt: 'bolt', menu: 'menu', sun: 'sun', moon: 'moon', star: 'star',
};

const SHEET_BY_NAME = Object.fromEntries(
  Object.keys(SHEET_NAMES).map((name) => [name, SHEET[name] || SHEET[SHEET_NAMES[name]] || null]),
);

/** True while the Bento document is the one being drawn. */
export const isBentoDocument = () => document.documentElement.dataset.bentoUi === 'bento';

/**
 * The chart's drawing names → the supplied mono set (`drawing-icons.zip`).
 *
 * Sixteen tools, sixteen glyphs, and the pairing is the one the drawings were
 * made for: the pointer is the cursor, the ray keeps its arrowhead, "Extended
 * line" is the double-headed line, a level is the line with the knob, and the
 * Fibonacci ladder is the stacked-lines glyph. Parallel channel is the one tool
 * the set has no drawing for — its spare is `expand`, which is chrome — so that
 * glyph is authored in `icon-art.js` on the set's own grid rather than borrowed
 * from a neighbour, and two tools never wear one mark.
 */
const TOOL_ART_NAMES = {
  cursor: 'cursor', trend: 'trend-line', ray: 'arrow', extended: 'extended-line',
  hline: 'horizontal-line', vline: 'vertical-line', rect: 'rectangle', ellipse: 'ellipse',
  fib: 'lines', channel: 'channel', brush: 'brush', text: 'text', measure: 'ruler',
  longPosition: 'long-position', shortPosition: 'short-position', eraser: 'eraser',
};

/**
 * A drawing tool's mark, in both documents.
 *
 * The mono set is one weight and one `currentColor`, so it is the same drawing
 * on Classic's dark panel and inside Bento's card; there is nothing to re-tint
 * and nothing that can fall out of step with the palette. A name the set does
 * not know still gets Classic's line, never an empty box.
 */
export function toolIcon(name, size = 18) {
  const key = TOOL_ART_NAMES[name];
  const art = TOOL_ART[key] || TOOL_ART_EXTRA[key];
  return iconArt(art, size) || classicIcon(name, size);
}

/**
 * The chart's action strip → the supplied seal badges (`toolbar-icons.zip`).
 *
 * Bento's top section wears the coloured seals; Classic keeps the plain line
 * glyphs it was designed with, which is the one place the two documents are
 * meant to disagree. The table is keyed by the names this strip's controls
 * already pass (Replay asks for `rewind`, Send to journal for `image`), and a
 * name it does not know stays Classic, so an action outside the strip — undo,
 * redo, clear — is untouched.
 */
const BAR_ART_NAMES = {
  refresh: 'refresh', sliders: 'settings', function: 'indicators', alert: 'alert',
  rewind: 'replay', history: 'replay', image: 'journal', journal: 'journal',
  columns: 'layout', expand: 'fullscreen',
};

export function chartBarIcon(name, size = 18) {
  if (isBentoDocument()) return iconArt(BAR_ART[BAR_ART_NAMES[name]], size) || classicIcon(name, size);
  return classicIcon(name, size);
}

/** Shared surfaces normally follow the document's icon style. */
export function icon(name, size = 15) {
  if (isBentoDocument()) {
    const paths = ICONS[name] || ICONS.link;
    const art = SHEET_BY_NAME[name] || null;
    return iconBadge(name, art ? [] : paths, size, FILLED.has(name), 2.3, null, null, art);
  }
  return classicIcon(name, size);
}

/** The chart deliberately uses Classic's bare glyphs in both documents. */
export function classicIcon(name, size = 15) {
  const paths = ICONS[name] || ICONS.link;
  const filled = FILLED.has(name);
  const svg = document.createElementNS('http://www.w3.org/2000/svg', 'svg');
  svg.setAttribute('viewBox', '0 0 24 24');
  svg.setAttribute('width', String(size));
  svg.setAttribute('height', String(size));
  svg.setAttribute('fill', filled ? 'currentColor' : 'none');
  svg.setAttribute('stroke', filled ? 'none' : 'currentColor');
  svg.setAttribute('stroke-width', '1.6');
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

/** Creates an element: `el('div', {class: 'card', onClick}, child, child)`. */
export function el(tag, props = null, ...children) {
  const node = document.createElement(tag);
  Object.entries(props || {}).forEach(([key, value]) => {
    if (value === null || value === undefined || value === false) return;
    if (key === 'class') node.className = value;
    else if (key === 'text') node.textContent = t(value);
    else if (key === 'html') node.innerHTML = value;
    else if (key === 'style' && typeof value === 'object') Object.assign(node.style, value);
    else if (key.startsWith('on') && typeof value === 'function') {
      node.addEventListener(key.slice(2).toLowerCase(), value);
    } else if (key === 'dataset') Object.assign(node.dataset, value);
    else if (['title', 'aria-label', 'placeholder'].includes(key)) node.setAttribute(key, t(value));
    else node.setAttribute(key, value === true ? '' : String(value));
  });
  append(node, children);
  return node;
}

/**
 * Fast, short tooltips.
 *
 * The browser's own `title` bubble is the wrong shape for this UI: it waits about
 * a second before it appears, it is styled by the OS, and once this app filled
 * `title` with descriptions ("Replay · Historical backtest, one bar at a time…")
 * the bubble grew into a paragraph that covered the very controls it described.
 *
 * This is a single shared layer: hover or focus any element with `data-tip` and
 * the bubble is there in ~120 ms, above the chart, clamped to the viewport, and
 * it reads only the short label. Touch gets it on press-and-hold via `data-tip`
 * too (the layer answers `pointerdown` with a hold timer), so a phone is not left
 * without a way to see a tool name.
 *
 * Every tooltip in the UI must be short: a name, or name plus one qualifier. No
 * sentences — see TOOLTIPS in this file.
 */
let tipLayer = null;
let tipTimer = 0;
let tipHold = 0;
let tipTarget = null;

function ensureTipLayer() {
  if (tipLayer && tipLayer.isConnected) return tipLayer;
  tipLayer = document.createElement('div');
  tipLayer.className = 'tooltip-layer';
  tipLayer.setAttribute('role', 'tooltip');
  tipLayer.hidden = true;
  document.body.append(tipLayer);
  return tipLayer;
}

function hideTip() {
  window.clearTimeout(tipTimer);
  window.clearTimeout(tipHold);
  tipTimer = 0;
  tipHold = 0;
  tipTarget = null;
  if (tipLayer) tipLayer.hidden = true;
}

function showTip(target) {
  const text = target?.dataset?.tip || target?.getAttribute?.('data-tip');
  if (!text) return;
  // A tooltip is a *label*, not documentation. Anything that reads like a
  // sentence is cut at the first clause so the bubble stays one line.
  const short = String(text).split(/[·—–]|\s(?:and|then|so)\s/)[0].trim().slice(0, 42);
  if (!short) return;
  tipTarget = target;
  const layer = ensureTipLayer();
  layer.textContent = short;
  layer.hidden = false;
  const side = target.dataset.tipSide || 'top';
  // Rects and the viewport both in layout px: `style.left/top` are written in
  // that space, and a UI scale (CSS zoom) makes the window's px a different one.
  const box = layoutRect(target);
  const tip = layoutRect(layer);
  let left = box.left + box.width / 2 - tip.width / 2;
  left = Math.max(6, Math.min(viewportWidth() - tip.width - 6, left));
  let top = side === 'bottom' ? box.bottom + 8 : box.top - tip.height - 8;
  // A tooltip that would leave the viewport flips to the other side of the
  // control rather than being clipped at the edge.
  if (top < 6) top = box.bottom + 8;
  if (top + tip.height > viewportHeight() - 6) top = Math.max(6, box.top - tip.height - 8);
  layer.style.left = `${Math.round(left)}px`;
  layer.style.top = `${Math.round(top)}px`;
  layer.dataset.side = side;
}

/** Installs the layer once; safe to call from every view mount. */
export function installTooltips() {
  if (installTooltips.installed) return;
  installTooltips.installed = true;
  const HOVER_DELAY = 120;
  document.addEventListener('pointerover', (event) => {
    const target = event.target.closest?.('[data-tip]');
    if (!target || target === tipTarget) return;
    if (event.pointerType === 'touch') return;
    window.clearTimeout(tipTimer);
    tipTimer = window.setTimeout(() => showTip(target), HOVER_DELAY);
  }, { passive: true });
  document.addEventListener('pointerout', (event) => {
    if (event.target.closest?.('[data-tip]')) hideTip();
  }, { passive: true });
  // Touch: press and hold names the control. A tap that becomes a scroll or a
  // click cancels it, so the bubble never blocks the gesture it describes.
  let tipDownX = 0; let tipDownY = 0;
  document.addEventListener('pointerdown', (event) => {
    const target = event.target.closest?.('[data-tip]');
    if (!target || event.pointerType !== 'touch') return;
    tipDownX = event.clientX; tipDownY = event.clientY;
    window.clearTimeout(tipHold);
    tipHold = window.setTimeout(() => showTip(target), 320);
  }, { passive: true });
  const TIP_MOVE_TOLERANCE = 10; // small finger jitter while holding should not kill the tip
  ['pointerup', 'pointercancel', 'scroll'].forEach((type) => {
    document.addEventListener(type, () => {
      window.clearTimeout(tipHold);
      hideTip();
    }, { passive: true });
  });
  document.addEventListener('pointermove', (event) => {
    if (!tipHold && !tipTarget) return;
    if (tipHold) {
      const dx = event.clientX - tipDownX; const dy = event.clientY - tipDownY;
      if (Math.hypot(dx, dy) < TIP_MOVE_TOLERANCE) return; // still holding in place
    }
    window.clearTimeout(tipHold);
    hideTip();
  }, { passive: true });
  document.addEventListener('focusin', (event) => {
    const target = event.target.closest?.('[data-tip]');
    if (target) window.setTimeout(() => showTip(target), 90);
  });
  document.addEventListener('focusout', hideTip);
  window.addEventListener('blur', hideTip);
  document.addEventListener('keydown', (event) => { if (event.key === 'Escape') hideTip(); });
}

/**
 * The one place tool labels are written, so every surface says the same short
 * thing. Anything not listed here uses its own visible label.
 */
export const TOOLTIPS = {
  replay: 'Replay',
  journal: 'Send to journal',
  indicators: 'Indicators',
  appearance: 'Chart settings',
  fullscreen: 'Full screen',
  layout: 'Chart layout',
  drawings: 'Drawings',
  refresh: 'Reload candles',
  multiselect: 'Select multiple',
  undo: 'Undo',
  redo: 'Redo',
  clear: 'Clear drawings',
  pin: 'Pin tool',
  unpin: 'Unpin tool',
  pointer: 'Pointer',
  lines: 'Lines',
  shapes: 'Shapes',
  positions: 'Positions',
  annotate: 'Annotate',
};

/**
 * Converts every legacy `title=` in a subtree into a `data-tip` label.
 *
 * The views were written with long `title` strings; rather than rewrite each
 * call site, a mount-time pass moves them onto the fast layer and shortens them.
 * A `title` that is still there keeps working for the browser's own bubble, but
 * the short `data-tip` is what the user actually sees.
 */
export function adoptTitles(root = document.body) {
  if (!root?.querySelectorAll) return;
  // The root itself counts too: a view can hand back a single button.
  const list = [...root.querySelectorAll('[title]')];
  if (root.getAttribute?.('title')) list.push(root);
  for (const node of list) {
    if (node.dataset.tip) {
      // A view re-rendering with the same label still leaves the OS bubble
      // behind if only `data-tip` was kept; strip it every time.
      node.removeAttribute('title');
      continue;
    }
    const text = node.getAttribute('title') || '';
    if (!text) continue;
    const short = text.split(/[·—–]/)[0].trim().slice(0, 42);
    if (short) node.dataset.tip = short;
    // Keep the long text for assistive tech, but stop the OS bubble from
    // competing with the app's own layer.
    node.setAttribute('aria-label', node.getAttribute('aria-label') || text);
    node.removeAttribute('title');
  }
}

/**
 * Adopt every `title` from now on, not only the ones present at mount.
 *
 * `adoptTitles` used to be called once per navigation, from `mountView`, inside
 * a `requestAnimationFrame`. A view that repaints itself afterwards — a sheet, a
 * redraw, a filter that swaps the toolbar — built new controls carrying `title`
 * that nothing had converted. Those fell back to the browser's own bubble, which
 * waits about a second: the control showed *no* tip on hover, then an old-looking
 * OS tooltip a second later, next to the app's instant one. Ten of the fourteen
 * views repaint this way, so it read as "tooltips are sometimes slow and
 * sometimes the old style".
 *
 * A MutationObserver over the UI root keeps the conversion permanent. It runs on
 * the same frame the node arrives, so there is no window in which the OS bubble
 * can win. Adopting a node that is already adapted is a no-op, so the mount-time
 * call is harmless and stays as a fast path for the initial paint.
 */
export function installTitleAdoption(root = document.body) {
  if (installTitleAdoption.observer) return installTitleAdoption.observer;
  if (typeof MutationObserver !== 'function') return null;
  const adopt = (node) => {
    if (!node || node.nodeType !== 1) return;
    if (node.hasAttribute?.('title')) adoptTitles(node.parentElement || node);
    else if (node.querySelector?.('[title]')) adoptTitles(node);
  };
  const observer = new MutationObserver((records) => {
    for (const record of records) {
      if (record.type === 'attributes') {
        adopt(record.target);
        continue;
      }
      for (const node of record.addedNodes) adopt(node);
    }
  });
  observer.observe(root, {
    childList: true,
    subtree: true,
    attributes: true,
    attributeFilter: ['title'],
  });
  installTitleAdoption.observer = observer;
  adoptTitles(root);
  return observer;
}

export function append(parent, children) {
  children.flat(Infinity).forEach((child) => {
    if (child === null || child === undefined || child === false) return;
    parent.appendChild(typeof child === 'object' ? child : document.createTextNode(t(String(child))));
  });
  return parent;
}

export function clear(node) {
  while (node.firstChild) node.removeChild(node.firstChild);
  return node;
}

/** Replaces a container's content in one step. */
export function render(node, ...children) {
  return append(clear(node), children);
}

/**
 * Replaces a container's content without losing the page's place.
 *
 * A full re-render empties the subtree and rebuilds it, so the document briefly has no
 * height: the window drops to the top and the control the finger was on is gone. Every
 * view that answers a tap by repainting the whole page — ticking a checklist question,
 * stepping the calendar a month — needs this instead of `render`.
 */
export function renderKeepingPlace(node, ...children) {
  const x = window.scrollX;
  const y = window.scrollY;
  const active = document.activeElement;
  const place = active?.dataset?.place || '';
  // A modal or the app shell may scroll independently of the window. Emptying
  // the node can clamp those scroll offsets just as it can clamp window.scrollY.
  const containers = [];
  for (let current = node; current; current = current.parentElement) {
    containers.push({ node: current, top: current.scrollTop, left: current.scrollLeft });
  }
  render(node, ...children);
  for (const saved of containers.reverse()) {
    saved.node.scrollTop = saved.top;
    saved.node.scrollLeft = saved.left;
  }
  if (place) {
    const again = [...node.querySelectorAll('[data-place]')].find((element) => element.dataset.place === place);
    if (again && typeof again.focus === 'function') again.focus({ preventScroll: true });
  }
  if (window.scrollX !== x || window.scrollY !== y) window.scrollTo(x, y);
  return node;
}

// -------------------------------------------------------------------- pieces

export function sectionLabel(rune, text, action = null) {
  return el('div', { class: 'section-label' },
    rune ? el('span', { class: 'section-label__rune', text: rune }) : null,
    el('span', { class: 'section-label__text', text }),
    el('span', { class: 'section-label__rule' }),
    action);
}

export function mono(text, tone = '') {
  return el('span', { class: `mono${tone ? ` mono--${tone}` : ''}`, dir: 'auto', text: String(text ?? '') });
}

export function pulse(tone = 'live') {
  const map = { live: '', idle: 'pulse--idle', alert: 'pulse--alert', busy: 'pulse--busy' };
  return el('span', { class: `pulse ${map[tone] ?? ''}`.trim() });
}

export function chip(label, { active = false, onClick = null, tone = '', title = '' } = {}) {
  const classes = ['chip'];
  if (onClick) classes.push('chip--button');
  if (active) classes.push('chip--active');
  if (tone) classes.push(`chip--${tone}`);
  return el(onClick ? 'button' : 'span', {
    class: classes.join(' '),
    type: onClick ? 'button' : null,
    'aria-pressed': onClick ? String(active) : null,
    title: title || null,
    onClick,
    text: String(label),
  });
}

export function pill(text, tone = '') {
  return el('span', { class: `pill${tone ? ` ${tone}` : ''}`, dir: 'auto', text: String(text ?? '') });
}

export function button(label, {
  variant = 'bone',
  icon: iconName = null,
  onClick = null,
  disabled = false,
  title = null,
  type = 'button',
  iconFactory = icon,
} = {}) {
  const variants = { bone: '', ghost: 'button--ghost', red: 'button--red', quiet: 'button--quiet' };
  return el('button', {
    class: `button ${variants[variant] ?? ''}`.trim(),
    type,
    disabled,
    title,
    onClick,
  }, iconName ? iconFactory(iconName) : null, label ? el('span', { text: label }) : null);
}

export function iconButton(iconName, { onClick = null, title = '', danger = false, iconFactory = icon } = {}) {
  return el('button', {
    class: 'button button--icon',
    type: 'button',
    title,
    'aria-label': title,
    onClick,
    style: danger ? { color: 'var(--red)' } : null,
  }, iconFactory(iconName));
}

export function card({ title = null, rune = null, actions = null, flush = false, raised = false } = {}, ...children) {
  const classes = ['card'];
  if (flush) classes.push('card--flush');
  if (raised) classes.push('card--raised');
  return el('div', { class: classes.join(' ') },
    title ? sectionLabel(rune, title, actions) : null,
    ...children);
}

export function field({
  label,
  value = '',
  placeholder = '',
  type = 'text',
  rows = 0,
  options = null,
  onInput = null,
  onChange = null,
  invalid = false,
  disabled = false,
  spellcheck = false,
  hint = '',
  tip = '',
}) {
  let input;
  if (options) {
    input = el('select', {
      disabled,
      onChange: (event) => {
        onInput?.(event.target.value);
        onChange?.(event.target.value);
      },
    }, options.map((option) => {
      const [optionValue, optionLabel] = Array.isArray(option) ? option : [option, option];
      return el('option', { value: optionValue, text: optionLabel, selected: String(optionValue) === String(value) });
    }));
    if (value) input.value = String(value);
  } else if (rows) {
    input = el('textarea', {
      rows: String(rows), placeholder, disabled, spellcheck: String(spellcheck),
      onInput: (event) => onInput?.(event.target.value),
      onChange: (event) => onChange?.(event.target.value),
    });
    input.value = value ?? '';
    input.dir = 'auto';
  } else {
    input = el('input', {
      type, placeholder, disabled, spellcheck: String(spellcheck),
      onInput: (event) => onInput?.(event.target.value),
      onChange: (event) => onChange?.(event.target.value),
    });
    input.value = value ?? '';
    input.dir = 'auto';
  }
  const node = el('label', { class: `field${invalid ? ' field--invalid' : ''}` },
    label ? el('span', { class: 'field__label', text: label }) : null,
    tip ? el('span', { class: 'cond-tip', tabindex: '0', 'data-tip': tip, text: '?' }) : null,
    input,
    hint ? el('span', { class: 'hint hint--dim', text: hint }) : null);
  node.input = input;
  return node;
}

export function kv(key, value) {
  return el('div', { class: 'kv' },
    el('span', { class: 'kv__k', text: key }),
    el('span', { class: 'kv__v', text: String(value ?? '—') }));
}

export function stat(label, value, tone = '') {
  return el('div', { class: 'stat' },
    el('span', { class: 'mono', text: label }),
    el('span', { class: `stat__value${tone ? ` ${tone}` : ''}`, text: String(value ?? '—') }));
}

export function meter(ratio, tone = '') {
  const pct = Math.max(0, Math.min(1, Number(ratio) || 0)) * 100;
  return el('div', { class: 'meter' },
    el('div', {
      class: `meter__fill${tone ? ` meter__fill--${tone}` : ''}`,
      style: { width: `${pct}%` },
    }));
}

/**
 * A table. `columns` are `{key, label, numeric}`; `render(row, index)` returns the
 * cells, so a view controls markup per column.
 */
export function table({ columns, rows, render, onRowClick = null, empty = null }) {
  if (!rows || rows.length === 0) return empty || state({ title: 'Nothing here yet', text: '' });
  const head = el('tr', null, columns.map((column) =>
    el('th', { class: column.numeric ? 'num' : null, text: column.label })));
  const body = el('tbody', null, rows.map((row, index) => {
    const cells = render(row, index);
    return el('tr', {
      onClick: onRowClick ? () => onRowClick(row, index) : null,
      style: onRowClick ? { cursor: 'pointer' } : null,
    }, columns.map((column, position) => {
      const cell = Array.isArray(cells) ? cells[position] : cells[column.key];
      if (cell && cell.nodeType) return el('td', { class: column.numeric ? 'num' : null }, cell);
      return el('td', { class: column.numeric ? 'num mono-cell' : null, text: String(cell ?? '—') });
    }));
  }));
  return el('div', { class: 'table-wrap' },
    el('table', { class: 'dossier' }, el('thead', null, head), body));
}

/** Loading / empty / error block — one shape for all three. */
export function state({ title, text = '', tone = '', action = null, spin = false }) {
  return el('div', { class: `state${tone === 'error' ? ' state--error' : ''}` },
    spin ? el('div', { class: 'spinner' }) : null,
    el('div', { class: 'state__title', text: title }),
    text ? el('div', { class: 'state__text', text }) : null,
    action);
}

export function skeletonRow(count = 4) {
  const box = el('div', { class: 'stack', style: { gap: '8px', padding: '4px 0' } });
  for (let index = 0; index < count; index += 1) {
    box.appendChild(el('div', { class: 'skeleton', style: { width: `${60 + ((index * 17) % 40)}%` } }));
  }
  return box;
}

// -------------------------------------------------------------------- overlays

let toastRoot = null;

export function installToasts() {
  if (toastRoot) return toastRoot;
  toastRoot = el('div', { class: 'toasts', role: 'status', 'aria-live': 'polite' });
  document.body.appendChild(toastRoot);
  return toastRoot;
}

export function toast(message, { tone = '', title = '', timeout = 4200 } = {}) {
  const root = installToasts();
  const node = el('div', { class: `toast${tone ? ` toast--${tone}` : ''}` },
    title ? el('div', { class: 'toast__title', text: title }) : null,
    el('div', { text: String(message ?? '') }));
  root.appendChild(node);
  window.setTimeout(() => node.remove(), timeout);
  while (root.children.length > 4) root.firstChild.remove();
  return node;
}

export function modal({ title, rune = null, body, actions = null, onClose = null }) {
  const previousFocus = document.activeElement;
  const backdrop = el('div', {
    class: 'modal-backdrop',
    onClick: (event) => {
      if (event.target === backdrop) close();
    },
  });
  const panel = el('div', { class: 'modal', role: 'dialog', 'aria-modal': 'true' },
    el('div', { class: 'modal__head' },
      sectionLabel(rune, title),
      iconButton('close', { onClick: () => close(), title: 'Close' })),
    el('div', { class: 'stack' }, body),
    actions ? el('div', { class: 'row row--wrap', style: { justifyContent: 'flex-end', marginTop: '6px' } }, actions) : null);
  backdrop.appendChild(panel);
  document.body.appendChild(backdrop);

  function close() {
    if (!backdrop.isConnected) return;
    backdrop.remove();
    document.removeEventListener('keydown', onKey);
    if (previousFocus?.isConnected) previousFocus.focus();
    onClose?.();
  }

  function onKey(event) {
    // A chart viewer can be stacked over a trade dossier: close only the top one.
    const backdrops = [...document.querySelectorAll('.modal-backdrop')];
    if (event.defaultPrevented || backdrops[backdrops.length - 1] !== backdrop) return;
    if (event.key === 'Escape') { event.preventDefault(); close(); }
  }

  document.addEventListener('keydown', onKey);
  panel.querySelector('button[aria-label="Close"]')?.focus();
  return { node: backdrop, close };
}

/**
 * Ask before something irreversible, in the app's own card rather than the
 * browser's confirm() dialog. Resolves true only when the action was confirmed;
 * Escape, the backdrop and Cancel all resolve false.
 */
export function confirmAction({ title, message, confirmLabel = 'Delete', cancelLabel = 'Cancel', tone = 'danger' }) {
  return new Promise((resolve) => {
    let answered = false;
    const settle = (value) => {
      if (answered) return;
      answered = true;
      resolve(value);
      dialog.close();
    };
    const dialog = modal({
      title,
      rune: '𐰔',
      body: el('p', { class: 'hint', text: message }),
      actions: [
        button(cancelLabel, { variant: 'quiet', onClick: () => settle(false) }),
        button(confirmLabel, { variant: tone === 'danger' ? 'red' : 'bone', icon: tone === 'danger' ? 'trash' : 'check', onClick: () => settle(true) }),
      ],
      // The close button and Escape come through here; the action must then be
      // treated as refused, never as accepted.
      onClose: () => settle(false),
    });
    dialog.node.querySelector('.modal').classList.add('modal--confirm');
    // Keyboard users land on Cancel, not on the destructive button: a stray
    // Enter must not delete a dossier.
    dialog.node.querySelector('.modal .row .button')?.focus();
  });
}

// ------------------------------------------------------------------- formatting

const NUMBER = new Intl.NumberFormat('en-US');

export const fmt = {
  /** Price with the instrument's own precision. */
  price(value, fixed = 2) {
    const number = Number(value);
    if (!Number.isFinite(number)) return '—';
    return number.toLocaleString('en-US', {
      minimumFractionDigits: fixed,
      maximumFractionDigits: Math.max(fixed, 2),
    });
  },
  number(value) {
    const number = Number(value);
    return Number.isFinite(number) ? NUMBER.format(number) : '—';
  },
  signed(value, fixed = 2) {
    const number = Number(value);
    if (!Number.isFinite(number)) return '—';
    const sign = number > 0 ? '+' : '';
    return `${sign}${fmt.price(number, fixed)}`;
  },
  percent(value, fixed = 2) {
    const number = Number(value);
    return Number.isFinite(number) ? `${number > 0 ? '+' : ''}${number.toFixed(fixed)}%` : '—';
  },
  clock(millis) {
    if (!millis) return '—';
    return new Date(millis).toLocaleTimeString('en-GB', { hour12: false });
  },
  dateTime(millis) {
    if (!millis) return '—';
    // AI messages store a local HH:mm clock, not an epoch/date. Preserve it as-is.
    if (typeof millis === 'string' && /^(?:[01]\d|2[0-3]):[0-5]\d$/.test(millis)) return millis;
    const parsed = new Date(typeof millis === 'string' && /^\d+$/.test(millis) ? Number(millis) : millis);
    if (!Number.isFinite(parsed.getTime())) return '—';
    return parsed.toLocaleString('en-GB', {
      month: 'short', day: '2-digit', hour: '2-digit', minute: '2-digit', hour12: false,
    });
  },
  date(millis) {
    if (!millis) return '—';
    return new Date(millis).toLocaleDateString('en-GB', { month: 'short', day: '2-digit' });
  },
  relative(millis) {
    if (!millis) return 'never';
    const seconds = Math.round((Date.now() - millis) / 1000);
    if (seconds < 5) return 'just now';
    if (seconds < 60) return `${seconds}s ago`;
    const minutes = Math.round(seconds / 60);
    if (minutes < 60) return `${minutes}m ago`;
    const hours = Math.round(minutes / 60);
    if (hours < 24) return `${hours}h ago`;
    return `${Math.round(hours / 24)}d ago`;
  },
  duration(millis) {
    const seconds = Math.floor((millis || 0) / 1000);
    const hours = Math.floor(seconds / 3600);
    const minutes = Math.floor((seconds % 3600) / 60);
    if (hours) return `${hours}h ${minutes}m`;
    if (minutes) return `${minutes}m ${seconds % 60}s`;
    return `${seconds}s`;
  },
};

/** Tone class for a change value, matching the app's up/red pair. */
export function toneOf(value) {
  const number = Number(value);
  if (!Number.isFinite(number) || number === 0) return '';
  return number > 0 ? 'up' : 'down';
}

export function download(filename, text, mime = 'application/json') {
  const blob = new Blob([text], { type: `${mime};charset=utf-8` });
  const url = URL.createObjectURL(blob);
  const link = el('a', { href: url, download: filename });
  document.body.appendChild(link);
  link.click();
  link.remove();
  window.setTimeout(() => URL.revokeObjectURL(url), 4000);
}

export async function copyText(value) {
  try {
    await navigator.clipboard.writeText(value);
    return true;
  } catch {
    return false;
  }
}

/** Keeps a scroll container pinned to the bottom while the user is already there. */
export function stickToBottom(node) {
  const near = node.scrollHeight - node.scrollTop - node.clientHeight < 60;
  if (near) node.scrollTop = node.scrollHeight;
}
