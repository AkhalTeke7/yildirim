/**
 * Trade card — presentation only. Draws a 1200×934 card from a real trade.
 *
 * No full-card background photo, and no free colour picker either: the card is a
 * fixed press — serif display type, monospace labels, one green accent, an optional
 * ink artwork that bleeds in from the right edge and the trade's own journal chart
 * along the bottom — printed on one of a handful of paper stocks. A stock changes
 * the paper and the ink together, never one alone, so every theme is contrast
 * checked (tools/tests/check-share-presets.py) instead of trusting the eye.
 *
 * The chart fills the width of its plate, and the plate is the card's full width: a fitted
 * chart left a small card floating in the middle of the paper, and a letterboxed one left
 * the black shoulders that were crossed out. The plate carries the chart alone — the
 * caption strip above it ("JOURNAL CHART · 1M") cost the tallest block on the card 46px
 * for a label the setup line already prints.
 *
 * Which journal blocks the card prints — strategies, tags, levels, notes — is the
 * trader's choice in every sheet (`SHARE_SECTIONS`); date, pair, result and PnL stay.
 *
 * Every text block comes from a journal field, so a block with no data is simply
 * skipped. Tokens and geometry are mirrored in `JournalShareCard.kt`; keep the
 * two renderers in sync.
 */

import { api } from './api.js';
import { journalPnl } from './journal-values.js';
import { button, chip, el, field, modal, mono, render, sectionLabel } from './ui.js';
import { layoutPoint } from './viewport.js';

export const CARD = Object.freeze({ width: 1200, height: 934 });

/**
 * Paper stocks. One object per stock — the keys are the same in `JournalShareCard.kt`,
 * and the parser in `check-share-presets.py` reads one stock per line.
 */
export const CARD_THEMES = Object.freeze({
  ink: { id: 'ink', label: 'Ink on cream', paper: '#ECE4D0', card: '#F6F1E4', border: '#D5CCB4', ink: '#1B1A17', muted: '#6B665A', body: '#3C382F', win: '#0F7A47', winPill: '#D6E7D0', winInk: '#0D7142', loss: '#A6312B', lossPill: '#F1DAD3', even: '#57523F', evenPill: '#E7DEC8', chart: '#1B1A17', chartRule: '#34322C', chartLabel: '#B9B19C', chartInk: '#F6F1E4', chartEmpty: '#8C8574' },
  oxblood: { id: 'oxblood', label: 'Oxblood', paper: '#EFE3DC', card: '#F8EFE9', border: '#D9C3B7', ink: '#2A1414', muted: '#7A5A52', body: '#4A2A26', win: '#0F6B43', winPill: '#D2E4D8', winInk: '#0C5C39', loss: '#A13A2E', lossPill: '#F0D6CE', even: '#6B4A42', evenPill: '#E9D6CC', chart: '#2A1414', chartRule: '#4A2A26', chartLabel: '#CDA99E', chartInk: '#F8EFE9', chartEmpty: '#B08D82' },
  forest: { id: 'forest', label: 'Forest', paper: '#E4E8DF', card: '#F1F4EC', border: '#C7D1C1', ink: '#16211A', muted: '#5A6A5F', body: '#33413A', win: '#157A4B', winPill: '#CFE6D6', winInk: '#10603A', loss: '#A83A31', lossPill: '#EEDAD3', even: '#4E5C50', evenPill: '#DCE4D8', chart: '#16211A', chartRule: '#33413A', chartLabel: '#A9BBAA', chartInk: '#F1F4EC', chartEmpty: '#8CA08F' },
  slate: { id: 'slate', label: 'Slate', paper: '#E8E7E1', card: '#F4F3EE', border: '#CFCDC2', ink: '#1C1E20', muted: '#64665F', body: '#3A3C39', win: '#0E7550', winPill: '#D3E6DC', winInk: '#0B5C3E', loss: '#A2362F', lossPill: '#EFD9D3', even: '#565A55', evenPill: '#E2E0D8', chart: '#23262A', chartRule: '#35393E', chartLabel: '#B4B8BC', chartInk: '#F4F3EE', chartEmpty: '#93989B' },
});

/** The stock the card starts on, and the one every other module refers to. */
export const DEFAULT_THEME = 'ink';

/** The colors of one stock; unknown ids fall back to `ink` rather than a random card. */
export function cardTheme(id) {
  return CARD_THEMES[id] || CARD_THEMES[DEFAULT_THEME];
}

/** Backwards-compatible alias: the default stock's tokens. */
export const CARD_COLORS = CARD_THEMES[DEFAULT_THEME];

/**
 * The journal blocks the card may print, and the switch each sheet offers for
 * them. The card is the trader's to compose: a dossier shared as a clean chart
 * and a result does not have to carry its notes or its tag list. Everything
 * else — date, pair, result, PnL — is the card's reason to exist and stays.
 */
export const SHARE_SECTIONS = Object.freeze([
  { id: 'strategies', label: 'Strategies' },
  { id: 'tags', label: 'Tags' },
  { id: 'levels', label: 'Entry · stop · exit' },
  { id: 'notes', label: 'Notes' },
]);

const SECTIONS_KEY = 'yildirim.shareCardSections';

/** The sections the user left on last time; unknown or absent means all of them. */
export function loadShareSections() {
  let saved = null;
  try { saved = JSON.parse(localStorage.getItem(SECTIONS_KEY) || 'null'); } catch { /* private mode */ }
  const on = new Set(SHARE_SECTIONS.map((entry) => entry.id));
  if (Array.isArray(saved)) {
    const known = saved.filter((id) => on.has(id));
    return new Set(known.length || saved.length === 0 ? known : [...on]);
  }
  return on;
}

export function saveShareSections(sections) {
  try { localStorage.setItem(SECTIONS_KEY, JSON.stringify([...(sections || [])])); } catch { /* private mode */ }
}

/** The renderer takes a plain on/off map; a sheet holds a set of enabled ids. */
export function shareSectionsObject(sections) {
  const state = {};
  for (const entry of SHARE_SECTIONS) state[entry.id] = sections?.has?.(entry.id) ?? true;
  return state;
}

const FONT = Object.freeze({
  display: 'Fraunces, Georgia, serif',
  mono: "'JetBrains Mono', ui-monospace, monospace",
  sans: 'Inter, system-ui, sans-serif',
  persian: 'Vazirmatn, Inter, sans-serif',
});

/** Card geometry in export pixels — same numbers in the Android renderer. */
const BOX = Object.freeze({
  cardX: 24, cardY: 24, cardW: 1152, cardH: 886, radius: 40,
  left: 76, right: 1124, contentW: 1048,
  headerTop: 68, pairTop: 96, setupTop: 176, pillTop: 204, pillHeight: 34,
  pnlLabelTop: 252, pnlTop: 268,
  metaLabelTop: 386, metaTop: 406, metaHeight: 38, metaGap: 20,
  commentLabelTop: 448, commentTop: 462, commentLine: 20, commentLines: 2,
  chartTop: 508, chartHeight: 340, chartRadius: 26,
  footerTop: 854,
  artW: 470, artH: 506,
});

/** Chart slot → timeframe, matching the 1m / 15m / 1h image slots in the editor. */
export const CHART_SLOTS = Object.freeze(['1m', '15m', '1h']);

const RTL_TEXT = /[\u0590-\u08FF\uFB50-\uFDFF\uFE70-\uFEFF]/;

export function isRtlText(value) {
  return RTL_TEXT.test(String(value ?? ''));
}

function clean(value) {
  return String(value ?? '').replace(/\s+/g, ' ').trim();
}

function strategyList(trade) {
  const fromArray = Array.isArray(trade.strategies) ? trade.strategies : [];
  const list = fromArray.length ? fromArray : String(trade.strategy || '').split(',');
  return [...new Set(list.map(clean).filter(Boolean))];
}

function outcomeOf(trade, value) {
  const raw = clean(trade.outcome || trade.result).toUpperCase();
  if (raw === 'WIN' || raw === 'LOSS' || raw === 'BE') return raw;
  if (raw === 'BREAKEVEN' || raw === 'BREAK EVEN') return 'BE';
  if (raw === 'OPEN' || raw === 'RUNNING' || raw === 'ACTIVE') return 'OPEN';
  if (raw === 'ANALYSIS' || raw === 'IDEA' || raw === 'PLAN') return 'ANALYSIS';
  // Older rows without a status still use the legacy sign-based fallback.
  if (value == null) return 'OPEN';
  return value > 0 ? 'WIN' : value < 0 ? 'LOSS' : 'BE';
}

/**
 * Everything the card prints, derived from a trade. Missing fields become empty
 * strings so the renderer can hide their blocks without reflowing the card.
 */
export function shareCardModel(trade, { timeframe = '', chartLabel = '', name = '', sections = null } = {}) {
  const on = { strategies: true, tags: true, levels: true, notes: true, ...(sections || {}) };
  const recorded = journalPnl(trade);
  const result = outcomeOf(trade, recorded);
  // A plan may store a projected number, but it is not realised profit or loss.
  const closed = result === 'WIN' || result === 'LOSS' || result === 'BE';
  const value = closed ? recorded : null;
  const strategies = on.strategies ? strategyList(trade) : [];
  const timeframeText = clean(trade.timeframe) || clean(timeframe);
  const direction = clean(trade.direction).toUpperCase();
  const amount = value == null
    ? ''
    : `${value > 0 ? '+' : ''}${value.toLocaleString('en-US', { minimumFractionDigits: 2, maximumFractionDigits: 2 })}`;
  const meta = [
    { label: 'STRATEGIES', value: on.strategies ? strategies.join(' · ') : '' },
    { label: 'TAGS', value: on.tags ? clean(trade.tags) : '' },
    { label: 'ENTRY', value: on.levels ? clean(trade.entry) : '' },
    { label: 'STOP', value: on.levels ? clean(trade.stop) : '' },
    { label: closed ? 'EXIT' : 'TARGET', value: on.levels ? clean(closed ? trade.exit : trade.target) : '' },
  ].filter((cell) => cell.value).slice(0, 3);
  return {
    date: clean(trade.journalDate),
    pair: clean(trade.pair).toUpperCase(),
    setup: [strategies.join(' · '), timeframeText].filter(Boolean).join(' · '),
    result,
    direction: direction === 'LONG' || direction === 'SHORT' ? direction : '',
    amount,
    pnlText: amount ? `${amount} %` : '—',
    meta,
    comment: on.notes ? clean(trade.note) : '',
    chartLabel: clean(chartLabel) || timeframeText,
    name: clean(name),
  };
}

// ------------------------------------------------------------------ primitives

function roundRect(x, left, top, width, height, radius) {
  x.beginPath();
  x.moveTo(left + radius, top);
  x.arcTo(left + width, top, left + width, top + height, radius);
  x.arcTo(left + width, top + height, left, top + height, radius);
  x.arcTo(left, top + height, left, top, radius);
  x.arcTo(left, top, left + width, top, radius);
  x.closePath();
}

/** Monospace and label type is tracked by hand so the export never depends on `letterSpacing`. */
function makeWriter(x) {
  const setFont = (size, family, weight) => { x.font = `${weight} ${size}px ${family}`; };
  const measure = (text, tracking = 0) => {
    if (!tracking) return x.measureText(text).width;
    let width = 0;
    for (const char of String(text)) width += x.measureText(char).width + tracking;
    return Math.max(0, width - tracking);
  };
  const drawTracked = (text, left, top, tracking, align, halo = null) => {
    const width = measure(text, tracking);
    const start = align === 'right' ? left - width : align === 'center' ? left - width / 2 : left;
    const place = (draw) => {
      let cursor = start;
      for (const char of String(text)) {
        draw(char, cursor);
        cursor += x.measureText(char).width + tracking;
      }
    };
    if (halo) {
      x.strokeStyle = halo.color;
      x.lineWidth = halo.width;
      x.lineJoin = 'round';
      place((char, cursor) => x.strokeText(char, cursor, top));
    }
    place((char, cursor) => x.fillText(char, cursor, top));
  };
  const trim = (text, maxWidth, tracking) => {
    let fitted = String(text);
    while (fitted.length > 1 && measure(`${fitted}…`, tracking) > maxWidth) fitted = [...fitted].slice(0, -1).join('');
    return `${fitted.trimEnd()}…`;
  };
  /** Draw text from its top edge, shrinking (then ellipsising) to respect maxWidth. */
  const text = (value, left, top, options = {}) => {
    const {
      size = 14, family = FONT.mono, weight = 500, color = CARD_COLORS.ink, halo = null,
      tracking = 0, align = 'left', maxWidth = Infinity, minSize = null,
      rtl = false,
    } = options;
    const original = String(value ?? '');
    if (!original.trim()) return 0;
    let px = size;
    const floor = minSize ?? Math.max(11, Math.round(size * 0.52));
    setFont(px, family, weight);
    while (px > floor && maxWidth !== Infinity && measure(original, tracking) > maxWidth) {
      px -= 1;
      setFont(px, family, weight);
    }
    const fitted = maxWidth !== Infinity && measure(original, tracking) > maxWidth ? trim(original, maxWidth, tracking) : original;
    x.textBaseline = 'top';
    x.direction = rtl ? 'rtl' : 'ltr';
    x.textAlign = tracking ? 'left' : align;
    x.fillStyle = color;
    if (tracking) drawTracked(fitted, left, top, tracking, align, halo);
    else {
      if (halo) {
        x.strokeStyle = halo.color;
        x.lineWidth = halo.width;
        x.lineJoin = 'round';
        x.strokeText(fitted, left, top);
      }
      x.fillStyle = color;
      x.fillText(fitted, left, top);
    }
    x.textAlign = 'left';
    x.direction = 'ltr';
    return measure(fitted, tracking);
  };
  return { text, measure, setFont, trim };
}

/** Wrap into at most `maxLines` lines, ellipsising the remainder. */
export function wrapLines(measure, text, maxWidth, maxLines) {
  const words = clean(text).split(' ').filter(Boolean);
  const lines = [];
  let index = 0;
  while (index < words.length && lines.length < maxLines) {
    let line = words[index++];
    while (index < words.length && measure(`${line} ${words[index]}`) <= maxWidth) line += ` ${words[index++]}`;
    lines.push(line);
  }
  if (index < words.length && lines.length) {
    let last = lines[lines.length - 1];
    while (last && measure(`${last}…`) > maxWidth) last = [...last].slice(0, -1).join('').trimEnd();
    lines[lines.length - 1] = `${last}…`;
  }
  return lines.map((line) => (measure(line) > maxWidth ? wrapSingle(measure, line, maxWidth) : line));
}

function wrapSingle(measure, line, maxWidth) {
  let fitted = line;
  while (fitted.length > 1 && measure(`${fitted}…`) > maxWidth) fitted = [...fitted].slice(0, -1).join('');
  return `${fitted}…`;
}

/** Browser canvas, or a canvas of the same flavour when drawing outside a DOM (tests). */
function offscreenCanvas(like, width, height) {
  if (typeof document !== 'undefined' && typeof document?.createElement === 'function') {
    const canvas = document.createElement('canvas');
    canvas.width = width;
    canvas.height = height;
    return canvas;
  }
  return new (like.constructor)(width, height);
}

/**
 * Pre-process artwork: grayscale with the paper lifted to pure white, so the
 * card background (not a pasted box) shows through the multiply blend.
 */
function inkPixels(data) {
  const luma = new Float32Array(data.length / 4);
  const histogram = new Uint32Array(256);
  let visible = 0;
  for (let i = 0, p = 0; i < data.length; i += 4, p++) {
    if (data[i + 3] < 24) { luma[p] = 255; continue; }
    const value = 0.299 * data[i] + 0.587 * data[i + 1] + 0.114 * data[i + 2];
    luma[p] = value;
    histogram[Math.min(255, Math.max(0, Math.round(value)))]++;
    visible++;
  }
  // White point = 95th percentile of the ink: black art on paper, so the paper is the top.
  let seen = 0, white = 236;
  for (let level = 255; level >= 0; level--) {
    seen += histogram[level];
    if (seen >= visible * 0.95) { white = Math.min(252, Math.max(176, level)); break; }
  }
  const black = 10;
  for (let i = 0, p = 0; i < data.length; i += 4, p++) {
    if (data[i + 3] < 24) { data[i] = data[i + 1] = data[i + 2] = 255; continue; }
    const ratio = Math.min(1, Math.max(0, (luma[p] - black) / (white - black)));
    const lifted = Math.round(ratio * 255);
    data[i] = data[i + 1] = data[i + 2] = lifted;
  }
}

/** Pre-process artwork and fade its left/bottom edges so it melts into the card. */
function inkLayer(like, image, width, height) {
  if (!image) return null;
  const layer = offscreenCanvas(like, Math.max(1, Math.round(width)), Math.max(1, Math.round(height)));
  const g = layer.getContext('2d');
  if (!g) return null;
  const iw = image.naturalWidth || image.width;
  const ih = image.naturalHeight || image.height;
  const scale = Math.max(layer.width / iw, layer.height / ih);
  const sw = layer.width / scale;
  const sh = layer.height / scale;
  g.drawImage(image, (iw - sw) / 2, (ih - sh) / 2, sw, sh, 0, 0, layer.width, layer.height);
  let dark = false;
  try {
    const pixels = g.getImageData(0, 0, layer.width, layer.height);
    inkPixels(pixels.data);
    g.putImageData(pixels, 0, 0);
    dark = sample ? meanLuma(pixels.data, layer.width, sample.left, sample.top, sample.width, sample.height) < 140 : false;
  } catch {
    /* A cross-origin artwork cannot be read back; the multiply blend still works. */
  }
  g.globalCompositeOperation = 'destination-in';
  const horizontal = g.createLinearGradient(0, 0, layer.width, 0);
  horizontal.addColorStop(0, 'rgba(0,0,0,0)');
  horizontal.addColorStop(0.4, 'rgba(0,0,0,1)');
  horizontal.addColorStop(1, 'rgba(0,0,0,1)');
  g.fillStyle = horizontal;
  g.fillRect(0, 0, layer.width, layer.height);
  const vertical = g.createLinearGradient(0, 0, 0, layer.height);
  vertical.addColorStop(0, 'rgba(0,0,0,1)');
  vertical.addColorStop(0.32, 'rgba(0,0,0,1)');
  vertical.addColorStop(0.88, 'rgba(0,0,0,0)');
  g.fillStyle = vertical;
  g.fillRect(0, 0, layer.width, layer.height);
  g.globalCompositeOperation = 'source-over';
  return layer;
}

/**
 * Fills [width] with [image] and keeps its proportions — never squashing the candles and
 * never cropping the price axis along the right edge, which is where MT5 prints it. The
 * height follows the screenshot: a taller one is cropped from the middle down to the
 * band, and a wider one is centred on the plate's own colour, which is the same colour
 * the plate is already painted.
 */
function fillWidth(x, image, left, top, width, height) {
  const iw = image.naturalWidth || image.width;
  const ih = image.naturalHeight || image.height;
  if (!iw || !ih) return;
  const drawn = (ih * width) / iw;
  const visible = Math.min(drawn, height);
  const sourceHeight = (visible * iw) / width;
  x.drawImage(
    image, 0, (ih - sourceHeight) / 2, iw, sourceHeight,
    left, top + Math.max(0, (height - visible) / 2), width, visible,
  );
}

function toneOf(result, colors) {
  // `text` paints the PnL on the card, `pill` the smaller badge on its tint.
  if (result === 'WIN') return { text: colors.win, pill: colors.winInk, fill: colors.winPill };
  if (result === 'LOSS') return { text: colors.loss, pill: colors.loss, fill: colors.lossPill };
  return { text: colors.even, pill: colors.even, fill: colors.evenPill };
}

/** Pill: result badge, or an outlined pill with a small diagonal arrow for direction. */
function drawPill(x, writer, left, top, { label, fill = null, outline = null, color, arrow = false }) {
  const size = 13, tracking = 1.4, padX = 17, arrowWidth = arrow ? 19 : 0, height = BOX.pillHeight;
  writer.setFont(size, FONT.mono, 500);
  const textWidth = writer.measure(label, tracking);
  const width = Math.round(padX * 2 + arrowWidth + textWidth);
  roundRect(x, left, top, width, height, height / 2);
  if (fill) { x.fillStyle = fill; x.fill(); }
  if (outline) { x.lineWidth = 1.5; x.strokeStyle = outline; x.stroke(); }
  let cursor = left + padX;
  if (arrow) {
    const cy = top + height / 2, cx = cursor + 5;
    x.strokeStyle = color;
    x.lineWidth = 1.7;
    x.lineCap = 'round';
    x.beginPath();
    x.moveTo(cx - 4, cy + 4);
    x.lineTo(cx + 4, cy - 4);
    x.moveTo(cx - 1, cy - 4);
    x.lineTo(cx + 4, cy - 4);
    x.lineTo(cx + 4, cy + 1);
    x.stroke();
    x.lineCap = 'butt';
    cursor += arrowWidth;
  }
  writer.text(label, cursor, top + (height - size) / 2 - 1, { size, tracking, color, family: FONT.mono, weight: 500 });
  return width;
}

// --------------------------------------------------------------------- drawing

export function drawShareCard(canvas, trade, options = {}) {
  const { artwork = null, chart = null, name = '', timeframe = '', chartLabel = '', theme = DEFAULT_THEME, sections = null } = options;
  const colors = cardTheme(theme);
  canvas.width = CARD.width;
  canvas.height = CARD.height;
  const x = canvas.getContext('2d');
  if (!x) throw new Error('Image export is not supported by this browser.');
  const model = shareCardModel(trade, { timeframe, chartLabel, name, sections });
  const writer = makeWriter(x);
  const tone = toneOf(model.result, colors);

  x.clearRect(0, 0, CARD.width, CARD.height);
  x.fillStyle = colors.paper;
  x.fillRect(0, 0, CARD.width, CARD.height);
  roundRect(x, BOX.cardX, BOX.cardY, BOX.cardW, BOX.cardH, BOX.radius);
  x.fillStyle = colors.card;
  x.fill();

  // Artwork: inside the card edge, behind the text column, faded before the chart.
  if (artwork) {
    const layer = inkLayer(canvas, artwork, BOX.artW, BOX.artH);
    if (layer) {
      x.save();
      roundRect(x, BOX.cardX, BOX.cardY, BOX.cardW, BOX.cardH, BOX.radius);
      x.clip();
      x.globalCompositeOperation = 'multiply';
      x.drawImage(layer, BOX.cardX + BOX.cardW - BOX.artW, BOX.cardY, BOX.artW, BOX.artH);
      x.globalCompositeOperation = 'source-over';
      x.restore();
    }
  }
  roundRect(x, BOX.cardX, BOX.cardY, BOX.cardW, BOX.cardH, BOX.radius);
  x.lineWidth = 2;
  x.strokeStyle = colors.border;
  x.stroke();

  // 1 — header
  writer.text('YILDIRIM / JOURNAL', BOX.left, BOX.headerTop, { size: 14, tracking: 1.5, color: colors.muted });
  if (model.date) {
    // The date sits on the artwork's corner: a paper halo keeps it readable on ink.
    writer.text(model.date, BOX.right, BOX.headerTop, {
      size: 14, tracking: 1.5, align: 'right', color: colors.muted,
      halo: artwork ? { color: colors.card, width: 6 } : null,
    });
  }

  // 2 — left column: pair, setup, pills, realized PnL
  if (model.pair) {
    writer.text(model.pair, BOX.left, BOX.pairTop, { size: 64, family: FONT.display, weight: 700, color: colors.ink, maxWidth: 640 });
  }
  if (model.setup) {
    writer.text(model.setup, BOX.left, BOX.setupTop, { size: 17, weight: 400, tracking: 0.6, color: colors.muted, maxWidth: 640 });
  }
  let pillCursor = BOX.left;
  if (model.result) {
    pillCursor += drawPill(x, writer, pillCursor, BOX.pillTop, { label: model.result, fill: tone.fill, color: tone.pill }) + 12;
  }
  if (model.direction) {
    drawPill(x, writer, pillCursor, BOX.pillTop, { label: model.direction, outline: colors.ink, color: colors.ink, arrow: true });
  }
  writer.text('REALIZED PNL', BOX.left, BOX.pnlLabelTop, { size: 13, tracking: 1.6, color: colors.muted });
  writer.text(model.pnlText, BOX.left, BOX.pnlTop, {
    size: 100, family: FONT.display, weight: 700,
    color: model.amount ? tone.text : colors.muted,
    maxWidth: 640, minSize: 46,
  });

  // 3 — journal fields row (strategies, tags, entry, exit): only the ones this trade has
  if (model.meta.length) {
    const gap = BOX.metaGap;
    const width = (BOX.contentW - gap * (model.meta.length - 1)) / model.meta.length;
    model.meta.forEach((cell, index) => {
      const left = BOX.left + (width + gap) * index;
      writer.text(cell.label, left, BOX.metaLabelTop, { size: 13, tracking: 1.6, color: colors.muted });
      writer.text(cell.value, left, BOX.metaTop, {
        size: 28, family: isRtlText(cell.value) ? FONT.persian : FONT.display, weight: 700,
        color: colors.ink, maxWidth: width, minSize: 14, rtl: isRtlText(cell.value),
      });
    });
  }

  // 4 — notes: the trade's own journal note, two lines, Persian aware
  if (model.comment) {
    const rtl = isRtlText(model.comment);
    writer.text('NOTES', rtl ? BOX.right : BOX.left, BOX.commentLabelTop, {
      size: 12, tracking: 1.6, color: colors.muted, align: rtl ? 'right' : 'left',
    });
    writer.setFont(15, rtl ? FONT.persian : FONT.sans, 400);
    const measure = (text) => writer.measure(text, 0);
    const lines = wrapLines(measure, model.comment, BOX.contentW, BOX.commentLines);
    lines.forEach((line, index) => {
      writer.text(line, rtl ? BOX.right : BOX.left, BOX.commentTop + index * BOX.commentLine, {
        size: 15, family: rtl ? FONT.persian : FONT.sans, weight: 400,
        color: colors.body, align: rtl ? 'right' : 'left', rtl, maxWidth: BOX.contentW,
      });
    });
  }

  // 5 — journal chart plate (the largest element on the card)
  //
  // The plate is always the card's full width and the screenshot covers it. Two earlier
  // shapes were wrong in the user's hands: hugging the image left a small chart floating
  // in the middle of the paper ("the card is broken"), and letterboxing it left the two
  // black shoulders that were crossed out. Covering keeps the plate the widest thing on
  // the card and keeps the chart's own proportions, so the candles are never squashed; a
  // screenshot much taller than the band is cropped top and bottom, centre first, which
  // is where the price action is.
  // The plate carries the chart alone: a caption strip above it ("JOURNAL CHART ·
  // 1M") ate 46px of the tallest block on the card for a label the setup line
  // already prints, so the screenshot now covers the plate from edge to edge.
  const imageTop = BOX.chartTop;
  const imageHeight = BOX.chartHeight;
  const plateLeft = BOX.left;
  const plateWidth = BOX.contentW;
  roundRect(x, plateLeft, BOX.chartTop, plateWidth, BOX.chartHeight, BOX.chartRadius);
  x.fillStyle = colors.chart;
  x.fill();
  x.save();
  roundRect(x, plateLeft, BOX.chartTop, plateWidth, BOX.chartHeight, BOX.chartRadius);
  x.clip();
  if (chart) {
    fillWidth(x, chart, plateLeft, imageTop, plateWidth, imageHeight);
  } else {
    writer.text('NO CHART ATTACHED', plateLeft + plateWidth / 2, imageTop + imageHeight / 2 - 8, {
      size: 12, tracking: 1.6, color: colors.chartEmpty, align: 'center',
    });
  }
  x.restore();

  // 6 — footer
  if (model.name) {
    writer.text(model.name, BOX.right, BOX.footerTop, {
      size: 20, family: FONT.display, weight: 700, color: colors.ink, align: 'right', maxWidth: 460, minSize: 12,
    });
  } else {
    writer.text('TRADE DOSSIER', BOX.right, BOX.footerTop, { size: 13, tracking: 1.8, color: colors.muted, align: 'right' });
  }
  return canvas;
}

// ---------------------------------------------------------------------- dialog

function loadImageElement(src, crossOrigin) {
  return new Promise((resolve, reject) => {
    const image = new Image();
    if (crossOrigin) image.crossOrigin = 'anonymous';
    image.onload = () => resolve(image);
    image.onerror = () => reject(new Error('unusable'));
    image.src = src;
  });
}

/** True for a link on another origin — the only kind the browser cannot read itself. */
function isRemoteLink(src) {
  try {
    return /^https?:/i.test(src) && new URL(src).origin !== location.origin;
  } catch {
    return false;
  }
}

/**
 * Loads a card image **without ever tainting the canvas**.
 *
 * The card is a canvas, and one cross-origin image drawn without CORS headers makes
 * the whole canvas unexportable — `toBlob` then throws and the dialog says "This
 * external image cannot be exported". So an image is only drawn once its bytes are
 * in hand as a blob URL:
 *
 *   1. same-origin paths (`/api/journal/images/…?token=…`, the bundled artwork) are
 *      fetched directly;
 *   2. a third-party link is fetched directly when it allows it, and otherwise the
 *      **phone** fetches it and answers a PNG (`GET /api/journal/image?url=…`), which
 *      is same-origin and therefore safe to draw;
 *   3. if neither can read it, the block fails with a reason and a next step instead
 *      of silently poisoning the export.
 */
async function readImage(src, label, objectUrls) {
  if (!src) return null;
  const failed = (detail) => new Error(`The ${label} could not be read. ${detail}`);
  const fromBlob = async (response) => {
    const url = URL.createObjectURL(await response.blob());
    objectUrls.add(url);
    try {
      return await loadImageElement(url, false);
    } catch {
      throw failed('It is not an image the browser can display.');
    }
  };

  if (/^(blob|data):/i.test(src)) {
    try {
      return await loadImageElement(src, false);
    } catch {
      throw failed('Pick another image.');
    }
  }

  // 1 — the bytes, straight from whoever serves them.
  try {
    const response = await fetch(src, { credentials: 'same-origin' });
    if (response?.ok) return await fromBlob(response);
  } catch {
    /* no CORS headers: the phone relays it below */
  }

  // 2 — the phone reads the link and answers PNG, so the canvas stays clean.
  if (isRemoteLink(src)) {
    try {
      const relayed = await fetch(api.url(`/api/journal/image?url=${encodeURIComponent(src)}`));
      if (relayed?.ok) return await fromBlob(relayed);
    } catch {
      /* the phone could not reach it either */
    }
    throw failed(
      'That link does not allow a browser to read it and the phone could not fetch it. '
      + 'Attach the chart to the trade, or use Save image in the app.',
    );
  }

  throw failed('Pick another image.');
}

function slotTimeframe(slot, index) {
  const number = Number.isInteger(slot) ? slot : index;
  return CHART_SLOTS[number] || '';
}

/**
 * The URL one journal image can be read from.
 *
 * A chart stored on the phone is served by `/api/journal/images/<name>`, and that
 * route answers 401 without the pairing token (`ServerRoutes.kt`), so a local path
 * always goes through `api.url`. Everything else — a `data:`/`blob:` capture, a
 * link — is already readable and passes through untouched.
 *
 * Both surfaces call this one function: the card fails whole ("Preview
 * unavailable.") when the chart cannot be read, so a sheet that dropped the token
 * looked like a broken preview rather than a missing chart.
 */
export function shareChartSrc(image) {
  const url = image?.url || image?.src || '';
  return url.startsWith('/') ? api.url(url) : url;
}

/**
 * A horizontal artwork rail that works with touch swipes, trackpads, arrow
 * buttons, keyboard focus, and mouse drag. Native overflow scrolling remains the
 * primary gesture; the buttons make the same content discoverable on a mouse
 * without pretending desktop browsers drag-scroll by default.
 */
export function createArtworkScroller(track, { className = '' } = {}) {
  const previous = el('button', {
    class: 'share-artwork-browser__arrow share-artwork-browser__arrow--previous',
    type: 'button', 'aria-label': 'Previous artwork', title: 'Previous artwork', text: '‹',
    onClick: () => scroll(-1),
  });
  const next = el('button', {
    class: 'share-artwork-browser__arrow share-artwork-browser__arrow--next',
    type: 'button', 'aria-label': 'More artwork', title: 'More artwork', text: '›',
    onClick: () => scroll(1),
  });
  const browser = el('div', { class: `share-artwork-browser${className ? ` ${className}` : ''}` }, previous, track, next);
  track.tabIndex = 0;
  track.setAttribute('role', 'region');
  track.setAttribute('aria-label', 'Artwork choices. Swipe or scroll to browse.');

  let frame = null, disposed = false, drag = null, suppressClickUntil = 0, suppressionTimer = null;
  const requestFrame = (callback) => typeof window.requestAnimationFrame === 'function'
    ? window.requestAnimationFrame(callback) : window.setTimeout(callback, 0);
  const cancelFrame = (id) => typeof window.cancelAnimationFrame === 'function'
    ? window.cancelAnimationFrame(id) : window.clearTimeout(id);
  const update = () => {
    frame = null;
    if (disposed) return;
    const max = Math.max(0, track.scrollWidth - track.clientWidth);
    const hasOverflow = max > 1;
    previous.disabled = !hasOverflow || track.scrollLeft <= 1;
    next.disabled = !hasOverflow || track.scrollLeft >= max - 1;
    browser.classList.toggle('has-overflow', hasOverflow);
  };
  const refresh = () => {
    if (disposed || frame !== null) return;
    frame = requestFrame(update);
  };
  function scroll(direction) {
    const distance = Math.max(140, Math.round((track.clientWidth || track.offsetWidth || 220) * 0.78));
    const max = Math.max(0, track.scrollWidth - track.clientWidth);
    const left = Math.max(0, Math.min(max, track.scrollLeft + direction * distance));
    if (typeof track.scrollTo === 'function') track.scrollTo({ left, behavior: 'smooth' });
    else track.scrollLeft = left;
    refresh();
  }
  const onScroll = () => refresh();
  const onDragStart = (event) => event.preventDefault();
  const onKeydown = (event) => {
    if (event.target !== track || !['ArrowLeft', 'ArrowRight'].includes(event.key)) return;
    event.preventDefault();
    scroll(event.key === 'ArrowRight' ? 1 : -1);
  };
  const onPointerDown = (event) => {
    if (event.pointerType !== 'mouse' || event.button !== 0 || event.isPrimary === false) return;
    const point = layoutPoint(event, track);
    drag = { id: event.pointerId, x: point.x, y: point.y, scrollLeft: track.scrollLeft,
      scrollBehavior: track.style.scrollBehavior, moved: false };
  };
  const onPointerMove = (event) => {
    if (!drag || drag.id !== event.pointerId) return;
    const point = layoutPoint(event, track);
    const dx = point.x - drag.x, dy = point.y - drag.y;
    if (!drag.moved) {
      if (Math.hypot(dx, dy) < 5) return;
      if (Math.abs(dy) >= Math.abs(dx)) { drag = null; return; }
      drag.moved = true;
      track.style.scrollBehavior = 'auto';
      track.classList.add('is-dragging');
    }
    track.scrollLeft = drag.scrollLeft - dx;
    event.preventDefault();
    refresh();
  };
  const onPointerEnd = (event) => {
    if (!drag || drag.id !== event.pointerId) return;
    if (drag.moved) {
      suppressClickUntil = Date.now() + 500;
      track.style.scrollBehavior = drag.scrollBehavior;
      track.classList.remove('is-dragging');
      window.clearTimeout(suppressionTimer);
      suppressionTimer = window.setTimeout(() => { suppressClickUntil = 0; }, 500);
    }
    drag = null;
  };
  const onClickCapture = (event) => {
    if (!suppressClickUntil || Date.now() > suppressClickUntil) return;
    suppressClickUntil = 0;
    window.clearTimeout(suppressionTimer);
    event.preventDefault();
    event.stopPropagation();
    event.stopImmediatePropagation?.();
  };
  track.addEventListener('scroll', onScroll, { passive: true });
  track.addEventListener('dragstart', onDragStart);
  track.addEventListener('keydown', onKeydown);
  track.addEventListener('pointerdown', onPointerDown);
  track.addEventListener('click', onClickCapture, true);
  document.addEventListener('pointermove', onPointerMove, { passive: false });
  document.addEventListener('pointerup', onPointerEnd);
  document.addEventListener('pointercancel', onPointerEnd);
  const observer = typeof ResizeObserver === 'function' ? new ResizeObserver(refresh) : null;
  observer?.observe(track);
  const mutationObserver = typeof MutationObserver === 'function' ? new MutationObserver(refresh) : null;
  mutationObserver?.observe(track, { childList: true });
  refresh();

  return {
    node: browser,
    refresh,
    dispose: () => {
      if (disposed) return;
      disposed = true;
      if (frame !== null) cancelFrame(frame);
      if (drag?.moved) track.style.scrollBehavior = drag.scrollBehavior;
      drag = null;
      track.classList.remove('is-dragging');
      window.clearTimeout(suppressionTimer);
      observer?.disconnect();
      mutationObserver?.disconnect();
      track.removeEventListener('scroll', onScroll);
      track.removeEventListener('dragstart', onDragStart);
      track.removeEventListener('keydown', onKeydown);
      track.removeEventListener('pointerdown', onPointerDown);
      track.removeEventListener('click', onClickCapture, true);
      document.removeEventListener('pointermove', onPointerMove);
      document.removeEventListener('pointerup', onPointerEnd);
      document.removeEventListener('pointercancel', onPointerEnd);
    },
  };
}

export async function openShareCard(trade) {
  const preview = el('div', { class: 'share-card-preview' }, mono('Preparing preview…'));
  const controls = el('div', { class: 'stack' });
  const error = el('div', { class: 'share-card-error', role: 'alert' });
  let closed = false, version = 0, canvas = null;
  let disposeArtworkScroller = () => {};
  const objectUrls = new Set();
  const dialog = modal({ title: 'Trade card · Share result', body: [preview, controls, error], onClose: () => {
    closed = true; version++; disposeArtworkScroller(); objectUrls.forEach((url) => URL.revokeObjectURL(url));
  } });
  dialog.node.querySelector('.modal').classList.add('modal--share');
  try {
    const response = await fetch('/share-presets.json');
    if (!response.ok) throw new Error('Share artwork could not be loaded. Please reopen this dialog.');
    const presets = await response.json();
    if (closed) return;
    const artworkEntries = presets.artwork || [];
    const chartEntries = (trade.images || []).map((image, index) => ({
      label: image.caption || `${slotTimeframe(image.slot, index).toUpperCase()} chart`,
      timeframe: slotTimeframe(image.slot, index),
      caption: clean(image.caption),
      src: shareChartSrc(image),
    })).filter((entry) => entry.src);
    let artwork = artworkEntries[0]?.src || '';
    let chartEntry = chartEntries[0] || null;
    let theme = DEFAULT_THEME;
    let name = '';
    // One row each, scrolled sideways: the catalog is a strip you swipe through, not
    // a grid that grows taller with every artwork — and a strip cannot overflow.
    const artworkRow = el('div', { class: 'share-card-photos share-card-characters' });
    const artworkScroller = createArtworkScroller(artworkRow);
    disposeArtworkScroller = artworkScroller.dispose;
    const chartRow = el('div', { class: 'share-card-photos share-card-charts' });
    const themeRow = el('div', { class: 'row row--wrap share-card-themes' });
    const sectionsRow = el('div', { class: 'row row--wrap share-card-sections' });
    const sections = loadShareSections();
    const exportBlob = async () => {
      if (!canvas) throw new Error('Wait for the preview to finish, then try again.');
      return new Promise((resolve, reject) => {
        try { canvas.toBlob((blob) => (blob ? resolve(blob) : reject(new Error('PNG export failed.'))), 'image/png'); }
        catch {
          reject(new Error('The browser refused to export this card. Use Save image in the app, or pick a bundled artwork and a chart attached to the trade.'));
        }
      });
    };
    const saveBlob = (blob) => {
      const url = URL.createObjectURL(blob), link = el('a', { href: url, download: `trade-${trade.id || 'result'}.png` });
      document.body.append(link); link.click(); link.remove();
      window.setTimeout(() => URL.revokeObjectURL(url), 10000);
    };
    const save = button('Save PNG', { icon: 'download', onClick: async () => {
      try { saveBlob(await exportBlob()); } catch (e) { error.textContent = e.message; }
    } });
    const share = button('Share PNG', { icon: 'share', onClick: async () => {
      try {
        const blob = await exportBlob(), file = new File([blob], `trade-${trade.id || 'result'}.png`, { type: 'image/png' });
        if (navigator.canShare?.({ files: [file] }) && navigator.share) await navigator.share({ files: [file], title: 'Trade result' });
        else saveBlob(blob); // Web Share is often unavailable on local HTTP/desktop browsers.
      } catch (e) { if (e.name !== 'AbortError') error.textContent = e.message; }
    } });
    const paint = async () => {
      const generation = ++version;
      save.disabled = share.disabled = true; error.textContent = '';
      const artworkSource = artwork, chartSource = chartEntry?.src || '', enteredName = name;
      try {
        // The card draws on a canvas, so ask for the four faces explicitly.
        await Promise.all([
          document.fonts?.load?.('700 64px Fraunces'),
          document.fonts?.load?.('500 14px "JetBrains Mono"'),
          document.fonts?.load?.('400 15px Inter'),
          document.fonts?.load?.('400 15px Vazirmatn'),
        ]).catch(() => {});
        await document.fonts?.ready;
        const [artworkImage, chartImage] = await Promise.all([
          readImage(artworkSource, 'artwork', objectUrls),
          readImage(chartSource, 'chart', objectUrls),
        ]);
        if (closed || generation !== version) return;
        canvas = drawShareCard(el('canvas', { 'aria-label': 'Trade card preview' }), trade, {
          artwork: artworkImage, chart: chartImage, name: enteredName, theme,
          timeframe: chartEntry?.timeframe || '', chartLabel: chartEntry?.caption || '',
          sections: shareSectionsObject(sections),
        });
        render(preview, canvas);
        save.disabled = share.disabled = false;
      } catch (e) { if (!closed && generation === version) error.textContent = e.message; }
    };
    const paintChoices = () => {
      render(artworkRow, artworkEntries.map((entry) => el('button', {
        class: `share-card-photo${entry.src === artwork ? ' share-card-photo--selected' : ''}`,
        type: 'button', 'aria-pressed': String(entry.src === artwork),
        onClick: () => { artwork = entry.src; paintChoices(); paint(); },
      }, el('img', { src: entry.src, alt: entry.label }), el('span', { text: entry.label }))));
      artworkScroller.refresh();
      render(chartRow, [
        el('button', {
          class: `share-card-photo share-card-photo--chart${chartEntry ? '' : ' share-card-photo--selected'}`,
          type: 'button', 'aria-pressed': String(!chartEntry),
          onClick: () => { chartEntry = null; paintChoices(); paint(); },
        }, el('span', { class: 'share-card-photo__empty', text: 'No chart' })),
        ...chartEntries.map((entry) => el('button', {
          class: `share-card-photo share-card-photo--chart${entry.src === chartEntry?.src ? ' share-card-photo--selected' : ''}`,
          type: 'button', 'aria-pressed': String(entry.src === chartEntry?.src),
          onClick: () => { chartEntry = entry; paintChoices(); paint(); },
        }, el('img', { src: entry.src, alt: entry.label }), el('span', { text: entry.label }))),
      ]);
      // The stock is a short list of printed papers, not a colour wheel.
      render(themeRow, Object.values(CARD_THEMES).map((entry) => chip(entry.label, {
        active: theme === entry.id,
        onClick: () => { theme = entry.id; paintChoices(); paint(); },
      })));
      // Which journal blocks the card prints is the trader's call; the choice
      // persists, so a clean chart-and-result card stays clean next time.
      render(sectionsRow, SHARE_SECTIONS.map((entry) => chip(entry.label, {
        active: sections.has(entry.id),
        onClick: () => {
          if (sections.has(entry.id)) sections.delete(entry.id); else sections.add(entry.id);
          saveShareSections(sections); paintChoices(); paint();
        },
      })));
    };
    render(controls,
      field({ label: 'Name on card · optional', placeholder: 'Your name or handle', onInput: (value) => { name = value; paint(); } }),
      sectionLabel('', 'Card stock'), themeRow,
      sectionLabel('', 'Ink artwork · right side'), artworkScroller.node,
      el('div', { class: 'row row--wrap' },
        button('No artwork', { variant: 'ghost', onClick: () => { artwork = ''; paintChoices(); paint(); } })),
      sectionLabel('', 'Journal chart · bottom'), chartRow,
      sectionLabel('', 'Card sections · printed on the card'), sectionsRow,
      mono('Trade data — date, pair, result, PnL, strategies, tags and comments — is filled from the journal. Sharing never changes the trade. If system sharing is unavailable, Share PNG downloads the image.'),
      el('div', { class: 'row row--wrap' }, share, save));
    paintChoices(); await paint();
  } catch (e) { if (!closed) error.textContent = e.message; }
  return dialog;
}

/** Bento's card sheet reuses the exact canvas renderer and safe image reader. */
export { readImage as readShareImage, slotTimeframe as shareSlotTimeframe };
