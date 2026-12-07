/**
 * The Bento kit — a small design system, drawn from the kit's 25 screens.
 *
 * No framework and no classic components: `el()` makes real DOM nodes and the
 * kit provides the composition primitives the screens are built from. Tiles,
 * flower marks, the big-number type, the card patterns, the donut/spark/candle/clock
 * figures and the bottom sheet are all here, so a screen added later inherits
 * the same graphics instead of inventing a new shade of the same idea.
 */

import { flower, icon, tickSvg } from './icons.js';
import { appendBadgeShape } from './icon-badge.js';
import { appIcon } from './app-icon.js';
import { LEAF_MOTIF_MARKUP } from './leaf-motifs.js';
import { ORKHON_MOTIFS } from './orkhon-motifs.js';
import { uiZoom } from '../viewport.js';

export { flower, icon, tickSvg, appIcon };

const SVG_NS = 'http://www.w3.org/2000/svg';

/* ------------------------------------------------------------------ DOM core */

export function el(tag, props = null, ...children) {
  const node = document.createElement(tag);
  Object.entries(props || {}).forEach(([key, value]) => {
    if (value === null || value === undefined || value === false) return;
    if (key === 'class') node.className = value;
    else if (key === 'text') node.textContent = String(value ?? '');
    else if (key === 'html') node.innerHTML = String(value ?? '');
    else if (key === 'style' && typeof value === 'object') {
      Object.entries(value).forEach(([prop, raw]) => {
        if (prop.startsWith('--')) node.style.setProperty(prop, String(raw));
        else node.style[prop] = raw;
      });
    } else if (key === 'style') node.setAttribute('style', String(value));
    else if (key.startsWith('on') && typeof value === 'function') {
      node.addEventListener(key.slice(2).toLowerCase(), value);
    } else if (key === 'dataset') Object.assign(node.dataset, value);
    else node.setAttribute(key, value === true ? '' : String(value));
  });
  append(node, children);
  return node;
}

export function append(node, children) {
  const flat = (items) => items.forEach((item) => {
    if (item === null || item === undefined || item === false) return;
    if (Array.isArray(item)) { flat(item); return; }
    node.appendChild(item instanceof Node ? item : document.createTextNode(String(item)));
  });
  flat(children);
  return node;
}

export function render(node, ...children) {
  node.replaceChildren();
  return append(node, children);
}

export function svgEl(tag, attrs = {}, ...children) {
  const node = document.createElementNS(SVG_NS, tag);
  Object.entries(attrs).forEach(([key, value]) => {
    if (value !== null && value !== undefined && value !== false) node.setAttribute(key, String(value));
  });
  append(node, children);
  return node;
}

/* ------------------------------------------------------------- text helpers */

export const label = (text, cls = '') => el('span', { class: `b-label ${cls}`.trim(), text });
export const mono = (text, cls = '') => el('span', { class: `b-mono ${cls}`.trim(), text });
export const hint = (text, cls = '') => el('p', { class: `b-hint ${cls}`.trim(), text });
export const eyebrow = (text) => el('span', { class: 'b-eyebrow', text });
export const stack = (...children) => el('div', { class: 'b-stack' }, ...children);
export const row = (...children) => el('div', { class: 'b-row' }, ...children);
export const grid = (...children) => el('div', { class: 'b-grid' }, ...children);
export const scrollRow = (...children) => el('div', { class: 'b-scroll-x' }, ...children);
/** A single continuous field with its action at the trailing edge. */
export const continuous = (field, action) => el('div', { class: 'b-continuous' }, field, action);

export const pct = (value, digits = 2) => `${Number(value) >= 0 ? '+' : ''}${Number(value).toFixed(digits)}%`;
export const signed = (value, digits = 2) => `${Number(value) >= 0 ? '+' : ''}${Number(value).toFixed(digits)}`;
export const num = (value, digits = 2) => Number(value || 0).toLocaleString('en-US', { minimumFractionDigits: digits, maximumFractionDigits: digits });
export const shortDate = (value) => {
  const date = new Date(value);
  return Number.isNaN(date.getTime()) ? String(value || '—')
    : date.toLocaleDateString('en-US', { month: 'short', day: 'numeric' });
};
export const clockNow = () => new Date().toLocaleTimeString('en-GB', { hour: '2-digit', minute: '2-digit' });

/* --------------------------------------------------------------- brand/head */

export function brand(subtitle, onMenu) {
  return el('header', { class: 'b-brand' },
    el('button', { class: 'b-menu', type: 'button', 'aria-label': 'Open the menu', onClick: onMenu }, icon('menu', 28)),
    appIcon(48),
    el('div', { class: 'b-grow' },
      el('div', { class: 'b-brand__name', text: 'Yildirim' }),
      el('span', { class: 'b-brand__sub', text: subtitle })),
  );
}

export function crumb(text, onBack) {
  return el('div', { class: 'b-crumb' },
    onBack ? circleBtn('chevronLeft', { onClick: onBack, size: 'sm' }) : null,
    el('span', { text }));
}

export function titleRow(title, opts = {}) {
  return el('div', { class: 'b-title-row' },
    opts.back ? circleBtn('chevronLeft', { onClick: opts.back, size: 'sm' }) : null,
    el('h1', { class: `b-title${opts.serif ? ' b-title--serif' : ''}`, text: title }),
    opts.right ? el('div', { class: 'b-title__right' }, opts.right) : null);
}

/* ------------------------------------------------------------------- shapes */

/**
 * A card's background is dealt from one pool, on every surface: the original
 * circle/flower/cloud marks, the ten geometric motifs, the 24 botanical leaf
 * marks and the 24 Orkhon line ornaments.
 *
 * The calendar used to be handed a reduced set — the classic marks plus Orkhon
 * only, "never the Journal/Dossier motifs" — so the plants and the geometric
 * marks every other tile draws never appeared in it, and the 24 Orkhon ornaments
 * it did get were pinned to one fixed bottom-right box, which put every news row's
 * mark on the same invisible line. Both are gone: the pool is shared, and every
 * ornament (Orkhon included) takes its corner, size and slight rotation from the
 * same seeded draw.
 *
 * A page gets a random starting selection and each card in a paint takes the next
 * design, so adjacent cards stay varied.
 */
const CARD_PATTERNS = ['circle', 'flower', 'cloud'];
const EXTENDED_CARD_MOTIFS = [
  'rings', 'grid', 'bars', 'fall', 'dots', 'clock', 'arrow', 'target', 'notes', 'plain',
  ...LEAF_MOTIF_MARKUP.map((_, index) => `leaf-${String(index + 1).padStart(2, '0')}`),
];
const ORKHON_MOTIF_NAMES = ORKHON_MOTIFS.map(({ number }) => `orkhon-${number}`);
/** Everything `motif()` can draw by name, minus the multi-shape classic marks. */
const MOTIF_POOL = [...EXTENDED_CARD_MOTIFS, ...ORKHON_MOTIF_NAMES];
/** The full dealing order for a card's background art. */
const CARD_ART_POOL = [...CARD_PATTERNS, ...MOTIF_POOL];
const ART_SEED = (() => {
  try {
    if (globalThis.crypto?.getRandomValues) {
      const buffer = new Uint32Array(1);
      globalThis.crypto.getRandomValues(buffer);
      if (buffer[0]) return buffer[0];
    }
  } catch { /* WebCrypto is optional on a local phone connection. */ }
  return Math.floor(Math.random() * 0xffffffff) || 1;
})();

let artPass = false;
let artCursor = 0;

function artRandom(seat) {
  let state = (ART_SEED ^ Math.imul(seat + 1, 0x9e3779b1)) >>> 0;
  return () => {
    state = (state + 0x6d2b79f5) >>> 0;
    let t = state;
    t = Math.imul(t ^ (t >>> 15), t | 1);
    t ^= t + Math.imul(t ^ (t >>> 7), t | 61);
    return ((t ^ (t >>> 14)) >>> 0) / 4294967296;
  };
}

/** A synchronous paint is one pass; the same seat gets the same pattern. */
function artSeat() {
  if (!artPass) {
    artPass = true;
    artCursor = 0;
    const reset = () => { artPass = false; };
    if (typeof queueMicrotask === 'function') queueMicrotask(reset);
    else Promise.resolve().then(reset);
  }
  return artCursor++;
}

function artSpots(count, random) {
  const spots = [];
  for (let index = 0; index < count; index += 1) {
    // Keep one shape mostly in view; the others can peep from the edges.
    let x, y, width, tries = 0;
    do {
      x = index === 0 ? 68 + random() * 14 : 12 + random() * 76;
      y = index === 0 ? 28 + random() * 18 : 12 + random() * 76;
      width = index === 0 ? 38 + random() * 10 : 20 + random() * 20;
      tries += 1;
    } while (tries < 20 && spots.some((spot) => Math.hypot(spot.x - x, spot.y - y) < (spot.width + width) * 0.42));
    spots.push({ x, y, width, rotate: Math.round(-12 + random() * 24), opacity: 0.07 + random() * 0.05 });
  }
  return spots;
}

export function art(variant = 'ab') {
  const seat = artSeat();
  const newsCard = variant === 'news';
  // The calendar's cards carry a duet: exactly two ornaments per card, always two
  // different marks from the pool every other card deals from, each anchored to
  // its own corner. The corners are
  // dealt from the card's seat, so one card's pair sits top-right/bottom-left
  // and the next card's pair lands somewhere else — never the same spot down
  // the column. Both are drawn fully inside the card (`contain`), so even the
  // biggest botanical or Orkhon mark cannot stick out of the tile.
  if (newsCard) {
    const random = artRandom(seat);
    const corners = [0, 1, 2, 3];
    for (let index = corners.length - 1; index > 0; index -= 1) {
      const swap = Math.floor(random() * (index + 1));
      [corners[index], corners[swap]] = [corners[swap], corners[index]];
    }
    // The whole pool, exactly as the single-mark cards deal it: a duet that drew
    // only from MOTIF_POOL would quietly drop the circle/flower/cloud silhouettes
    // from the calendar, which is the reduced pool this card once had.
    const first = CARD_ART_POOL[Math.floor(random() * CARD_ART_POOL.length)];
    const firstIndex = CARD_ART_POOL.indexOf(first);
    const second = CARD_ART_POOL[(firstIndex + 1 + Math.floor(random() * (CARD_ART_POOL.length - 1))) % CARD_ART_POOL.length];
    return el('div', { class: 'b-tile__art b-tile__art--duet', 'aria-hidden': 'true' },
      motif(first, { seed: `tile-${ART_SEED}-${seat}-a`, corner: corners[0], contain: true }),
      motif(second, { seed: `tile-${ART_SEED}-${seat}-b`, corner: corners[0] ^ 3, contain: true }));
  }
  // One pool for every card, so the calendar draws the plants, the geometric
  // marks and the Orkhon line art exactly as often as the rest of Bento does.
  const pattern = CARD_ART_POOL[(ART_SEED + seat) % CARD_ART_POOL.length];
  if (!CARD_PATTERNS.includes(pattern)) {
    return motif(pattern, { seed: `tile-${ART_SEED}-${seat}` });
  }
  const count = Math.min(4, Math.max(2, String(variant || 'ab').length + 1));
  const shapes = artSpots(count, artRandom(seat)).map((spot) => {
    const shape = svgEl('svg', { class: 'b-card-pattern__shape', viewBox: '0 0 100 100',
      'data-motif': pattern, 'aria-hidden': 'true' });
    shape.style.setProperty('--pattern-x', `${spot.x.toFixed(2)}%`);
    shape.style.setProperty('--pattern-y', `${spot.y.toFixed(2)}%`);
    shape.style.setProperty('--pattern-size', `${spot.width.toFixed(2)}%`);
    shape.style.setProperty('--pattern-rotation', `${spot.rotate}deg`);
    shape.style.setProperty('--pattern-opacity', spot.opacity.toFixed(3));
    appendBadgeShape(shape, pattern, 'currentColor');
    return shape;
  });
  return el('div', { class: 'b-tile__art', 'data-art-pattern': pattern, 'aria-hidden': 'true' }, ...shapes);
}

/*
 * Large, wide cards often have a generous quiet area but the botanical source
 * drawings are narrow portrait sprigs. Measure the actual text/controls after
 * layout, find the largest clear rectangle, then compose a small cluster of
 * leaves inside that rectangle. Small cards and busy cards keep their original
 * single ornament unchanged.
 */
function largestQuietArea(tileNode) {
  const box = tileNode.getBoundingClientRect();
  if (box.width < 320 || box.height < 170) return null;
  const inset = 14;
  const left = box.left + inset, top = box.top + inset;
  const width = box.width - inset * 2, height = box.height - inset * 2;
  if (width < 140 || height < 110) return null;
  const obstacles = [];
  const walker = document.createTreeWalker(tileNode, globalThis.NodeFilter?.SHOW_TEXT ?? 4);
  let textNode;
  while ((textNode = walker.nextNode())) {
    if (!textNode.nodeValue?.trim()) continue;
    const parent = textNode.parentElement;
    if (!parent || parent.closest('.b-tile__art, .b-motif, [aria-hidden="true"], [hidden]')) continue;
    const range = document.createRange();
    range.selectNodeContents(textNode);
    for (const rect of range.getClientRects()) {
      if (rect.width > 0 && rect.height > 0) obstacles.push({
        left: rect.left - 18, right: rect.right + 18,
        top: rect.top - 14, bottom: rect.bottom + 14,
      });
    }
  }
  tileNode.querySelectorAll('button, input, select, textarea, img, canvas, svg, .b-chip, .b-icon-badge').forEach((item) => {
    if (item.closest('.b-tile__art, .b-motif, [aria-hidden="true"]')) return;
    const rect = item.getBoundingClientRect();
    if (rect.width > 0 && rect.height > 0) obstacles.push({
      left: rect.left - 16, right: rect.right + 16,
      top: rect.top - 14, bottom: rect.bottom + 14,
    });
  });

  const columns = 24, rows = 12;
  const cellW = width / columns, cellH = height / rows;
  const blocked = Array.from({ length: rows }, () => Array(columns).fill(false));
  obstacles.forEach((obstacle) => {
    const x0 = Math.max(0, Math.floor((obstacle.left - left) / cellW));
    const x1 = Math.min(columns - 1, Math.floor((obstacle.right - left) / cellW));
    const y0 = Math.max(0, Math.floor((obstacle.top - top) / cellH));
    const y1 = Math.min(rows - 1, Math.floor((obstacle.bottom - top) / cellH));
    for (let y = y0; y <= y1; y += 1) for (let x = x0; x <= x1; x += 1) blocked[y][x] = true;
  });

  let best = null;
  for (let y0 = 0; y0 < rows; y0 += 1) {
    const free = Array(columns).fill(true);
    for (let y1 = y0; y1 < rows; y1 += 1) {
      for (let x = 0; x < columns; x += 1) free[x] = free[x] && !blocked[y1][x];
      for (let x0 = 0; x0 < columns;) {
        if (!free[x0]) { x0 += 1; continue; }
        let x1 = x0;
        while (x1 + 1 < columns && free[x1 + 1]) x1 += 1;
        const candidate = { x: left + x0 * cellW, y: top + y0 * cellH,
          width: (x1 - x0 + 1) * cellW, height: (y1 - y0 + 1) * cellH };
        candidate.area = candidate.width * candidate.height;
        if (!best || candidate.area > best.area) best = candidate;
        x0 = x1 + 1;
      }
    }
  }
  return best && best.width >= 120 && best.height >= 90
    && best.area >= width * height * 0.13 ? best : null;
}

function fitLeafCluster(tileNode, ornament) {
  const firstLeaf = ornament.querySelector('svg');
  const match = ornament.dataset.motif?.match(/^leaf-(\d{2})$/);
  if (!firstLeaf || !match) return;
  if (!ornament.dataset.baseStyle) ornament.dataset.baseStyle = ornament.getAttribute('style') || '';
  if (!firstLeaf.dataset.baseStyle) firstLeaf.dataset.baseStyle = firstLeaf.getAttribute('style') || '';
  ornament.querySelectorAll('.b-motif__cluster-leaf').forEach((leaf) => leaf.remove());

  const area = largestQuietArea(tileNode);
  if (!area) {
    ornament.setAttribute('style', ornament.dataset.baseStyle);
    firstLeaf.setAttribute('style', firstLeaf.dataset.baseStyle);
    ornament.classList.remove('b-motif--cluster');
    return;
  }

  const tileRect = tileNode.getBoundingClientRect();
  const x = area.x - tileRect.left, y = area.y - tileRect.top;
  const landscape = area.width / area.height > 1.2;
  const count = landscape ? Math.min(4, Math.max(2, Math.floor(area.width / (area.height * 0.58)))) : 2;
  const leafHeight = area.height * (landscape ? 0.82 : 0.64);
  const leafWidth = leafHeight * 0.75;
  const startIndex = Number(match[1]) - 1;
  const angles = [-20, 16, -9, 23];
  ornament.classList.add('b-motif--cluster');
  Object.assign(ornament.style, {
    inset: '0', left: '0', top: '0', right: '0', bottom: '0',
    width: `${tileRect.width}px`, height: `${tileRect.height}px`, opacity: '1',
  });

  for (let index = 0; index < count; index += 1) {
    const leaf = index === 0 ? firstLeaf : svgEl('svg', {
      class: 'b-motif__cluster-leaf', viewBox: '0 0 120 160',
      preserveAspectRatio: 'xMidYMid meet', 'aria-hidden': 'true',
    });
    if (index > 0) {
      leaf.innerHTML = LEAF_MOTIF_MARKUP[(startIndex + index * 7) % LEAF_MOTIF_MARKUP.length];
      ornament.appendChild(leaf);
    }
    let leafX, leafY, height = leafHeight;
    if (landscape) {
      const step = count === 1 ? 0 : (area.width - leafWidth) / (count - 1);
      leafX = x + index * step + (leafWidth - leafWidth) / 2;
      leafY = y + (area.height - height) / 2;
    } else {
      height = Math.min(leafHeight, area.width * 0.92 / 0.75);
      leafX = x + (area.width - height * 0.75) / 2 + (index ? area.width * 0.13 : -area.width * 0.13);
      leafY = y + (area.height - height) * (index ? 0.72 : 0.18);
    }
    Object.assign(leaf.style, {
      position: 'absolute', left: `${leafX}px`, top: `${leafY}px`,
      width: `${height * 0.75}px`, height: `${height}px`,
      opacity: index === 0 ? '0.18' : '0.14',
      transform: `rotate(${angles[index]}deg)`, transformOrigin: '50% 50%',
    });
  }
}

let tileArtworkFrame = 0;
const pendingArtworkTiles = new Set();
const requestArtworkFrame = (callback) => globalThis.requestAnimationFrame
  ? globalThis.requestAnimationFrame(callback) : setTimeout(callback, 16);
function queueTileArtwork(tileNode) {
  pendingArtworkTiles.add(tileNode);
  if (tileArtworkFrame) return;
  tileArtworkFrame = requestArtworkFrame(() => {
    tileArtworkFrame = 0;
    const batch = [...pendingArtworkTiles];
    pendingArtworkTiles.clear();
    batch.forEach((tile) => {
      // The news duet's two ornaments stay exactly two: a leaf inside a duet is
      // never re-clustered across the tile (that would grow it to four marks).
      if (tile.isConnected) tile.querySelectorAll('.b-motif[data-motif^="leaf-"]').forEach((ornament) => {
        if (!ornament.closest('.b-tile__art--duet')) fitLeafCluster(tile, ornament);
      });
    });
  });
}

function scheduleTileArtwork(tileNode) {
  queueTileArtwork(tileNode);
  if (!globalThis.__bentoTileArtworkResizeBound && typeof window !== 'undefined') {
    globalThis.__bentoTileArtworkResizeBound = true;
    window.addEventListener('resize', () => {
      document.querySelectorAll('.b-tile[data-art-space-aware]').forEach(queueTileArtwork);
    }, { passive: true });
  }
}

/**
 * A tile. `tone` picks one of the kit's voices; `art` adds decorative
 * silhouettes; everything else is content. Buttons get `click` and stay real buttons.
 */
export function tile(opts = {}, ...children) {
  const classes = [
    'b-tile', opts.tone ? `b-tile--${opts.tone}` : '', opts.wide ? 'b-span-2' : '',
    opts.pad === 'sm' ? 'b-tile--pad-sm' : opts.pad === 'lg' ? 'b-tile--pad-lg' : '',
    opts.tall ? 'b-tile--tall' : '', opts.hero ? 'b-tile--hero' : '',
    opts.flat ? 'b-tile--flat' : '', opts.dashed ? 'b-tile--dashed' : '',
    opts.selected ? 'b-tile--selected' : '', opts.click ? 'b-tile--click' : '',
    opts.class || '',
  ].filter(Boolean).join(' ');
  const props = { class: classes };
  if (opts.click) {
    props.type = 'button';
    props.onClick = opts.click;
  }
  if (opts.style) props.style = opts.style;
  if (opts.attrs) Object.assign(props, opts.attrs);
  const artwork = opts.art ? art(opts.art) : null;
  const node = el(opts.click ? 'button' : 'div', props, artwork, ...children);
  if (artwork && (opts.wide || opts.hero || opts.tall)) {
    node.dataset.artSpaceAware = 'true';
    scheduleTileArtwork(node);
  }
  return node;
}

/** The workhorse card: a whisper label, one big number, one quiet note. */
export function statTile(opts = {}) {
  return tile(opts,
    el('div', { class: 'b-tile__head' }, label(opts.label || '')),
    el('span', { class: `b-tile__value${opts.xl ? ' b-tile__value--xl' : opts.md ? ' b-tile__value--md' : ''}` },
      String(opts.value ?? '—'),
      opts.unit ? el('span', { class: 'b-tile__unit', text: opts.unit }) : null),
    opts.note ? el('span', { class: 'b-tile__note', text: opts.note }) : null,
    opts.children || null);
}

/** A wide hero: eyebrow + huge result + a lime equity line. */
export function heroResult(opts = {}) {
  const values = (opts.values || []).map(Number).filter(Number.isFinite);
  const value = Number(opts.value ?? 0);
  return tile({ tone: opts.tone || 'violet', wide: true, hero: true, pad: 'lg', class: 'b-result-card' },
    el('div', { class: 'b-tile__head' },
      label(opts.label || 'Net result · all time'),
      opts.badge ? el('span', { class: 'b-chip b-chip--active b-chip--sm', text: opts.badge }) : null),
    values.length > 1 ? el('div', { class: 'b-tile__spark' },
      sparkline(values, { color: 'var(--accent)', fill: true, dot: false })) : null,
    el('span', { class: 'b-tile__value b-tile__value--xl' },
      Number.isFinite(value) ? signed(value) : '—',
      el('span', { class: 'b-tile__unit', text: opts.unit || '%' })));
}

/* ----------------------------------------------------------------- controls */

export function segment(items, active, onChange, opts = {}) {
  const list = items.map((item) => (typeof item === 'string' ? { id: item, label: item } : item));
  const root = el('div', { class: `b-segment${opts.scroll ? ' b-segment--scroll' : ''}` });
  const repaint = (current) => {
    render(root, ...list.map((item) => el('button', {
      class: `b-segment__item${item.id === current ? ' is-active' : ''}`,
      type: 'button', text: item.label,
      onClick: () => { repaint(item.id); onChange?.(item.id, item); },
    })));
  };
  repaint(active);
  return root;
}

export function chip(text, opts = {}) {
  const classes = ['b-chip', opts.active ? 'b-chip--active' : '', opts.outline ? 'b-chip--outline' : '',
    opts.dot ? 'b-chip--dot' : '', opts.sm ? 'b-chip--sm' : '', opts.class || ''].filter(Boolean).join(' ');
  return el(opts.onClick ? 'button' : 'span', {
    class: classes, type: opts.onClick ? 'button' : null, text, onClick: opts.onClick,
  });
}

export function btn(text, opts = {}) {
  // 'accent' is the bare `.b-btn`; every other variant names its own class.
  const classes = ['b-btn', opts.wide ? 'b-btn--wide' : '',
    opts.variant === 'ghost' ? 'b-btn--ghost' : opts.variant === 'quiet' ? 'b-btn--quiet'
      : opts.variant === 'violet' ? 'b-btn--violet' : opts.variant === 'dark' ? 'b-btn--dark'
      : opts.variant === 'danger' ? 'b-btn--danger' : '',
    opts.sm ? 'b-btn--sm' : '', opts.class || ''].filter(Boolean).join(' ');
  return el('button', {
    class: classes, type: 'button', disabled: opts.disabled,
    onClick: opts.onClick, 'aria-label': opts.ariaLabel || null,
  }, opts.icon ? icon(opts.icon, opts.bareIcon ? 19 : 17, { bare: Boolean(opts.bareIcon), plain: Boolean(opts.plainIcon), seal: opts.art || null }) : null, el('span', { text }));
}

export function circleBtn(name, opts = {}) {
  const classes = ['b-circle', name === 'close' ? 'b-corner-close' : '', opts.size === 'sm' ? 'b-circle--sm' : '',
    opts.variant === 'accent' ? 'b-circle--accent' : opts.variant === 'violet' ? 'b-circle--violet'
      : opts.variant === 'plain' ? 'b-circle--plain' : '',
    opts.class || ''].filter(Boolean).join(' ');
  return el('button', {
    class: classes, type: 'button', 'aria-label': opts.label || name,
    onClick: opts.onClick,
  }, typeof name === 'string'
    // A circle is a button's mark, not its frame: the badge takes most of the
    // circle, so an arrow reads as an arrow instead of a dot in a ring.
    // Corner close buttons carry a crisp plain stroke X (no backing circle).
    ? icon(name, opts.iconSize || (name === 'close' ? (opts.size === 'sm' ? 24 : 28) : (opts.size === 'sm' ? 22 : 26)),
      name === 'close' ? { bare: true, plain: true } : {}) : name);
}

export function toggle(on, onChange) {
  const node = el('button', { class: `b-toggle${on ? ' is-on' : ''}`, type: 'button', role: 'switch',
    'aria-checked': String(Boolean(on)), 'aria-label': on ? 'On' : 'Off' });
  node.addEventListener('click', () => {
    const next = !node.classList.contains('is-on');
    node.classList.toggle('is-on', next);
    node.setAttribute('aria-checked', String(next));
    onChange?.(next);
  });
  return node;
}

/* ------------------------------------------------------------------ fields */

/**
 * The badge a field wears, chosen from the sheet's own catalogue.
 *
 * A field is a tile with a pictogram in it — the form-fields sheet prints the
 * instrument field on the markets badge, the date on the calendar, the levels
 * on the entry/stop/target/exit marks — so the badge is the field's meaning,
 * not decoration. Callers can always say `icon:` and get exactly what they
 * meant; this table is only the answer for the ones that do not.
 */
const FIELD_ICONS = [
  // Alert confirmation settings each show the concept their number measures.
  [/zone radius/i, 'circle'],
  [/pivot length/i, 'candles'],
  [/min pivot separation.*atr/i, 'trend'],
  [/min pivot separation.*bars/i, 'levels'],
  [/min break distance/i, 'arrowUpRight'],
  [/fvg.*lookback|displacement lookback/i, 'clock'],
  [/rsi period/i, 'activity'],
  [/rsi buy|buy at/i, 'trendUp'],
  [/rsi sell|sell at/i, 'trendDown'],
  // Order matters: a pairing code is not an instrument, and an endpoint is not
  // a market. The narrow meanings come first.
  [/pairing|token|secret|passcode/i, 'ring'],
  [/endpoint|webhook|api ?key|\burl\b|host/i, 'db'],
  [/search|filter/i, 'search'],
  [/instrument|\bpair\b|symbol|market/i, 'markets'],
  [/\bdate\b|day|calendar|start/i, 'cal'],
  [/\btime\b|hour|timeframe/i, 'timer'],
  [/entry|open price/i, 'entry'],
  [/stop|risk/i, 'stop'],
  [/target|take ?profit/i, 'target'],
  [/exit|close price/i, 'exit'],
  [/strategy/i, 'tag'],
  [/tag|label/i, 'tag'],
  [/note|reason|journal|comment|message/i, 'note'],
  [/emotion|feeling/i, 'journal'],
  [/mistake|lesson/i, 'warn'],
  [/size|amount|quantity|lots/i, 'posup'],
  [/p&l|profit|pnl|result|outcome/i, 'tick'],
  [/import|code|pine|script/i, 'fx'],
  [/name|title|group|question/i, 'note'],
  [/caption|image|photo/i, 'image'],
  [/sort|order/i, 'sort'],
  [/country|globe|language|region/i, 'globe'],
  [/direction/i, 'posup'],
  [/alert|ring|channel|delivery/i, 'bolt'],
  [/prompt|system|tagline|rune/i, 'ai'],
  [/folder|journal/i, 'journal'],
];

function fieldIcon(opts = {}) {
  if (opts.icon) return opts.icon;
  const haystack = `${opts.label || ''} ${opts.placeholder || ''}`;
  const hit = FIELD_ICONS.find(([pattern]) => pattern.test(haystack));
  return hit ? hit[1] : 'note';
}

/**
 * Let a tile stand in for the control inside it.
 *
 * Every caller in the document treats the return value of `input()` as the
 * input itself — `fields.pair.value`, `field.focus()`, a `dataset` marker that
 * is restored after a repaint. The tile is a real element around the control,
 * so those call sites are handed the tile and it forwards the small surface
 * they use. Nothing about the control's own behaviour is reimplemented.
 */
function forwardControl(host, control) {
  // `label.control` is a native read-only property, so the raw element is
  // published as `inputEl`: a caller that needs the real control asks for it
  // by that name instead of guessing what the tile returned.
  host.inputEl = control;
  ['value', 'type', 'files', 'checked', 'disabled', 'readOnly', 'min', 'max', 'step',
    'selectionStart', 'selectionEnd', 'name', 'maxLength'].forEach((key) => {
    Object.defineProperty(host, key, {
      configurable: true,
      get: () => control[key],
      set: (next) => { control[key] = next; },
    });
  });
  host.focus = (...args) => control.focus(...args);
  host.blur = () => control.blur();
  host.select = () => control.select?.();
  host.setSelectionRange = (...args) => control.setSelectionRange?.(...args);
  host.addEventListener = (type, handler, options) => {
    // Events belong to the control, not to its chrome.
    if (type === 'input' || type === 'change' || type === 'keydown' || type === 'focus' || type === 'blur') {
      control.addEventListener(type, handler, options);
      return undefined;
    }
    return HTMLElement.prototype.addEventListener.call(host, type, handler, options);
  };
  return host;
}

/**
 * A field tile: badge, mono label, big value.
 *
 * `opts.label` is the mono line above the value, `opts.value` a static value
 * (a picker shows one instead of a control), `opts.control` the thing the user
 * types into, `opts.chevron` adds the picker's mini badge, `opts.key` a keyboard
 * hint, `opts.hint` a line under the value and `opts.error` / `opts.off` the two
 * non-default states from the sheet.
 */
export function field(opts = {}) {
  const badge = fieldIcon(opts);
  const classes = ['b-field',
    opts.variant === 'search' ? 'b-field--search' : '',
    opts.variant === 'notes' ? 'b-field--notes' : '',
    opts.variant === 'inline' ? 'b-field--inline' : '',
    opts.variant === 'row' ? 'b-field--row' : '',
    opts.pick ? 'b-field--pick' : '',
    opts.off ? 'is-off' : '', opts.error ? 'is-error' : '',
    opts.class || ''].filter(Boolean).join(' ');
  const wrap = el(opts.pick ? 'label' : 'div', { class: classes });
  if (opts.tone) wrap.dataset.tone = opts.tone;
  const text = el('div', { class: 'b-field__text' });
  if (opts.label) text.appendChild(el('span', { class: 'b-field__label', text: opts.label }));
  if (opts.value !== undefined) {
    text.appendChild(el('span', {
      class: `b-field__value${opts.mono ? ' b-field__value--mono' : ''}`,
      text: opts.value,
    }));
  }
  if (opts.control) text.appendChild(opts.control);
  if (opts.hint) text.appendChild(el('span', { class: 'b-field__hint', text: opts.hint }));
  wrap.appendChild(el('span', { class: 'b-field__badge' }, icon(badge, opts.badgeSize || 34, { bare: !!opts.plainIcon })));
  wrap.appendChild(text);
  if (opts.key) wrap.appendChild(el('span', { class: 'b-field__key', text: opts.key }));
  if (opts.chevron) wrap.appendChild(el('span', { class: 'b-field__chev' }, icon('chevd', 30, { bare: false })));
  if (opts.control) forwardControl(wrap, opts.control);
  return wrap;
}

export function input(opts = {}) {
  const control = el('input', {
    class: `b-input${opts.mono ? ' b-input--mono' : ''}${opts.class ? ` ${opts.class}` : ''}`,
    type: opts.type || 'text', value: opts.value ?? '', placeholder: opts.placeholder || '',
    maxlength: opts.maxlength, 'aria-label': opts.label || opts.placeholder || 'Value',
  });
  if (opts.onInput) control.addEventListener('input', (event) => opts.onInput(event.target.value));
  // The editable control already displays its value; printing a static copy as
  // well would leave stale duplicate text when the user edits the field.
  const tile = field({ ...opts, value: undefined, control });
  if (opts.error) tile.classList.add('is-error');
  return tile;
}

export function textarea(opts = {}) {
  const control = el('textarea', {
    class: 'b-textarea', placeholder: opts.placeholder || '', maxlength: opts.maxlength || 4000,
    'aria-label': opts.label || 'Message',
  });
  control.value = opts.value || '';
  if (opts.onInput) control.addEventListener('input', (event) => opts.onInput(event.target.value));
  return field({ icon: 'note', variant: 'notes', label: opts.label, ...opts, value: undefined, control });
}

/**
 * A picker: the tile, its badge, the chosen value and a chevron badge, over a
 * transparent native `<select>` — so the phone's own wheel does the choosing
 * while the field stays the sheet's tile.
 */
export function select(options, value, onChange, opts = {}) {
  const control = el('select', { class: 'b-select', 'aria-label': opts.ariaLabel || opts.label || 'Pick one' },
    ...options.map((option) => {
      const entry = typeof option === 'string' ? { id: option, label: option } : option;
      return el('option', { value: entry.id, text: entry.label, selected: entry.id === value ? 'selected' : null });
    }));
  control.value = value;
  if (onChange) control.addEventListener('change', () => onChange(control.value));
  // IDs are sent to the phone; people should see the option's label instead
  // (including labels such as "All pairs" whose ID is the empty string).
  const selectedLabel = () => control.options[control.selectedIndex]?.textContent || '';
  const tile = field({
    ...opts,
    icon: opts.icon || fieldIcon({ label: opts.label || opts.ariaLabel }),
    pick: true,
    value: selectedLabel(),
    chevron: true,
  });
  // The tile prints the chosen label; the transparent select keeps the native
  // picker. Keep the display in sync for user changes and programmatic writes.
  const valueNode = tile.querySelector('.b-field__value');
  const updateLabel = () => { if (valueNode) valueNode.textContent = selectedLabel(); };
  control.addEventListener('change', updateLabel);
  tile.querySelector('.b-field__text').appendChild(control);
  forwardControl(tile, control);
  Object.defineProperty(tile, 'value', {
    configurable: true,
    get: () => control.value,
    set: (next) => { control.value = next; updateLabel(); },
  });
  return tile;
}

/**
 * The sheet's number tile — a tinted wash, its own badge, a mono value and a
 * −/+ pair. Entry, stop, target and exit are the four it is printed for.
 */
export function numberTile(opts = {}) {
  const control = el('input', {
    class: 'b-numtile__input',
    inputmode: 'decimal',
    placeholder: opts.placeholder || '0.00',
    value: opts.value ?? '',
    'aria-label': opts.label || 'Level',
  });
  const step = Number(opts.step || 0.5);
  const bump = (delta) => {
    const base = Number.parseFloat(control.value) || 0;
    control.value = (base + delta).toFixed(opts.digits ?? 2);
    control.dispatchEvent(new Event('input', { bubbles: true }));
    opts.onInput?.(control.value);
  };
  const iconName = opts.icon || fieldIcon({ label: opts.label, placeholder: opts.placeholder });
  const host = el('div', {
    class: 'b-numtile',
    style: { '--tint': `var(--bento-tint-${opts.tone || 'la'})` },
  });
  host.appendChild(el('div', { class: 'b-numtile__top' },
    el('span', { class: 'b-numtile__badge' }, icon(iconName, 24)),
    el('span', { class: 'b-numtile__label', text: opts.label || '' })));
  host.appendChild(control);
  if (opts.stepper !== false) {
    host.appendChild(el('div', { class: 'b-numtile__step' },
      el('button', { class: 'b-numtile__btn', type: 'button', 'aria-label': 'Decrease', text: '−', onClick: () => bump(-step) }),
      el('button', { class: 'b-numtile__btn', type: 'button', 'aria-label': 'Increase', text: '+', onClick: () => bump(step) })));
  }
  if (opts.onInput) control.addEventListener('input', (event) => opts.onInput(event.target.value));
  return forwardControl(host, control);
}

export function stepper(value, onChange, opts = {}) {
  const valueNode = el('span', { class: 'b-tile__value b-tile__value--xl', text: num(value, opts.digits ?? 2) });
  const step = (delta) => {
    const next = Number((Number(value) + delta).toFixed(opts.digits ?? 2));
    value = next;
    valueNode.textContent = num(value, opts.digits ?? 2);
    onChange?.(next);
  };
  return el('div', { class: 'b-stepper' },
    el('button', { class: 'b-stepper__btn', type: 'button', 'aria-label': 'Decrease', text: '−', onClick: () => step(-(opts.step || 0.1)) }),
    el('button', { class: 'b-stepper__btn b-stepper__btn--accent', type: 'button', 'aria-label': 'Increase', text: '+', onClick: () => step(opts.step || 0.1) }),
    valueNode);
}

export function swatch(color, opts = {}) {
  return el('button', {
    class: `b-swatch${opts.round ? ' b-swatch--round' : ''}${opts.selected ? ' is-selected' : ''}`,
    type: 'button', style: { background: color }, 'aria-label': opts.label || color,
    onClick: opts.onClick,
  }, opts.selected && opts.check ? el('span', { class: 'b-swatch__check' }, tickSvg(24)) : null);
}

export function search(placeholder, onInput, opts = {}) {
  return input({
    variant: 'search', icon: 'search', badgeSize: 30, placeholder, label: opts.label,
    hint: opts.hint, key: opts.key, onInput, class: 'b-field--row',
  });
}

export function bar(percent, opts = {}) {
  return el('div', { class: 'b-bar' },
    el('div', { class: `b-bar__fill${opts.down ? ' b-bar__fill--down' : ''}`,
      style: { width: `${Math.max(0, Math.min(100, percent))}%`, background: opts.color || null } }));
}

export function listRow(opts = {}, ...children) {
  return el(opts.onClick ? 'button' : 'div', {
    class: `b-list-row${opts.dead ? ' b-list-row--dead' : ''}${opts.class ? ` ${opts.class}` : ''}`,
    type: opts.onClick ? 'button' : null, onClick: opts.onClick,
  }, ...children);
}

/* ------------------------------------------------------------------- figures */

/** A lime line with a soft gradient apron, drawn to the tile's own box. */
export function sparkline(values, opts = {}) {
  const list = (values || []).map(Number).filter(Number.isFinite);
  if (list.length < 2) {
    return el('div', { class: 'b-spark b-spark--empty', text: opts.empty || 'No series yet.' });
  }
  const data = list;
  const min = Math.min(...data), max = Math.max(...data);
  const span = (max - min) || 1;
  const points = data.map((value, index) => [
    (index / (data.length - 1)) * 100,
    38 - ((value - min) / span) * 30,
  ]);
  const line = points.map(([x, y], i) => `${i ? 'L' : 'M'}${x.toFixed(2)},${y.toFixed(2)}`).join(' ');
  const color = opts.color || 'var(--accent)';
  const id = `spark-${Math.random().toString(36).slice(2, 9)}`;
  return svgEl('svg', { class: 'b-spark', viewBox: '0 0 100 40', preserveAspectRatio: 'none', style: opts.height ? `height:${opts.height}px` : null, 'aria-hidden': 'true' },
    svgEl('defs', {}, svgEl('linearGradient', { id, x1: '0', y1: '0', x2: '0', y2: '1' },
      svgEl('stop', { offset: '0%', 'stop-color': color, 'stop-opacity': '.34' }),
      svgEl('stop', { offset: '100%', 'stop-color': color, 'stop-opacity': '0' }))),
    opts.fill ? svgEl('path', { d: `${line} L100,40 L0,40 Z`, fill: `url(#${id})` }) : null,
    svgEl('path', { d: line, fill: 'none', stroke: color, 'stroke-width': opts.width || 1.8,
      'stroke-linejoin': 'round', 'stroke-linecap': 'round', 'vector-effect': 'non-scaling-stroke' }),
    opts.dot !== true ? null : svgEl('circle', {
      cx: points[points.length - 1][0], cy: points[points.length - 1][1], r: 1.6, fill: color,
    }));
}

/** Ring chart — the outcomes and win-rate cards. */
export function donut(percent, opts = {}) {
  const pctValue = Math.max(0, Math.min(100, Number(percent) || 0));
  const radius = 40, circumference = 2 * Math.PI * radius;
  const parts = opts.parts || [{ value: pctValue, color: opts.color || 'var(--accent)' }];
  // A lone percentage is part of a full ring, not 100% of itself.
  const total = opts.parts ? (parts.reduce((sum, part) => sum + Math.max(0, part.value), 0) || 100) : 100;
  let offset = 0;
  const root = svgEl('svg', { viewBox: '0 0 100 100', 'aria-hidden': 'true' },
    svgEl('circle', { cx: 50, cy: 50, r: radius, fill: 'none',
      stroke: opts.track || 'var(--ghost)', 'stroke-width': opts.thickness || 12 }),
    ...parts.map((part) => {
      const length = (Math.max(0, part.value) / total) * circumference;
      const circle = svgEl('circle', {
        cx: 50, cy: 50, r: radius, fill: 'none', stroke: part.color,
        'stroke-width': opts.thickness || 12, 'stroke-linecap': opts.gap ? 'round' : 'butt',
        'stroke-dasharray': `${Math.max(0, length - (opts.gap || 0))} ${circumference}`,
        'stroke-dashoffset': -offset,
      });
      offset += length;
      return circle;
    }));
  return el('div', { class: 'b-donut' }, root,
    el('div', { class: 'b-donut__center' },
      el('div', { class: 'b-donut__value', text: opts.value ?? String(Math.round(pctValue)) }),
      opts.label ? el('span', { class: 'b-donut__label', text: opts.label }) : null));
}

/** Seven vertical bars with caps — the weekday edge card. */
export function hbars(items, opts = {}) {
  const max = Math.max(1, ...items.map((item) => Math.abs(Number(item.value) || 0)));
  return el('div', { class: 'b-hbars' },
    ...items.map((item) => {
      const height = Math.max(6, (Math.abs(Number(item.value) || 0) / max) * 96);
      return el('div', { class: 'b-hbars__col' },
        item.value > 0 && opts.caps ? el('span', { class: 'b-hbars__cap', text: `+${item.value}%` }) : null,
        el('span', {
          class: `b-hbars__bar${item.accent ? ' b-hbars__bar--accent' : item.muted ? ' b-hbars__bar--soft' : ''}`,
          style: { height: `${height}%`, background: item.color || null },
        }),
        el('span', { class: 'b-hbars__name', text: item.name || '' }),
        opts.sub ? el('span', { class: 'b-hbars__sub', text: `${item.sub ?? ''}` }) : null);
    }));
}

export function histogram(items) {
  const max = Math.max(1, ...items.map((item) => Number(item.count) || 0));
  return el('div', { class: 'b-hbars' },
    ...items.map((item) => el('div', { class: 'b-hbars__col' },
      el('span', { class: 'b-hbars__cap', text: String(item.count || '0') }),
      el('span', {
        class: `b-hbars__bar${item.tone === 'up' ? ' b-hbars__bar--accent' : item.tone === 'down' ? '' : ' b-hbars__bar--soft'}`,
        style: {
          height: `${Math.max(3, (Number(item.count) / max) * 82)}%`,
          background: item.tone === 'up' ? 'var(--accent)' : item.tone === 'down' ? 'var(--rose)' : null,
          opacity: item.count ? 1 : .3,
        },
      }),
      el('span', { class: 'b-hbars__name', text: item.label || '' }))));
}

export function streak(list) {
  return el('div', { class: 'b-streak' },
    ...list.map((entry) => el('span', {
      class: `b-streak__cell${entry === 'W' ? ' b-streak__cell--w' : entry === 'L' ? ' b-streak__cell--l' : ' b-streak__cell--b'}`,
      text: entry === 'W' ? 'W' : entry === 'L' ? 'L' : 'B',
    })));
}

/**
 * A card/tile's own background language. These are decorative marks drawn from
 * the tile's ink — never illustrative candles standing in for a saved chart.
 */
export function motif(name = 'random', options = {}) {
  const ink = 'currentColor';
  const circles = (radii, cx, cy, opacity = '.18') => radii.map((r) => svgEl('circle', {
    cx, cy, r, fill: 'none', stroke: ink, 'stroke-width': 1.5, 'stroke-opacity': opacity,
  }));
  const shapes = {
    rings: circles([48, 78, 108, 138], 340, 46),
    grid: [
      ...[80, 160, 240, 320].map((x) => svgEl('line', { x1: x, y1: 0, x2: x, y2: 240, stroke: ink, 'stroke-opacity': '.12', 'stroke-width': 1 })),
      ...[60, 120, 180].map((y) => svgEl('line', { x1: 0, y1: y, x2: 400, y2: y, stroke: ink, 'stroke-opacity': '.12', 'stroke-width': 1 })),
      svgEl('rect', { x: 260, y: 52, width: 110, height: 58, rx: 12, fill: 'none', stroke: ink, 'stroke-opacity': '.22', 'stroke-width': 1.5, 'stroke-dasharray': '7 6' }),
      svgEl('path', { d: 'M210 168 L262 140 L298 148 L350 72', fill: 'none', stroke: ink, 'stroke-opacity': '.26', 'stroke-width': 2, 'stroke-dasharray': '7 7' }),
    ],
    bars: [46, 76, 108, 142, 178].map((h, i) => svgEl('rect', {
      x: 210 + i * 38, y: 210 - h, width: 24, height: h, rx: 12,
      fill: ink, 'fill-opacity': '.13',
    })),
    fall: [
      svgEl('path', { d: 'M210 48 L260 82 L305 76 L374 158', fill: 'none', stroke: ink, 'stroke-opacity': '.24', 'stroke-width': 2 }),
      svgEl('circle', { cx: 374, cy: 158, r: 8, fill: ink, 'fill-opacity': '.16' }),
    ],
    dots: Array.from({ length: 21 }, (_, i) => svgEl('circle', {
      cx: 90 + (i % 7) * 38, cy: 72 + Math.floor(i / 7) * 28,
      r: i === 10 ? 5 : 3, fill: ink, 'fill-opacity': i === 10 ? '.32' : '.14',
    })),
    clock: [
      svgEl('circle', { cx: 310, cy: 112, r: 54, fill: 'none', stroke: ink, 'stroke-opacity': '.28', 'stroke-width': 4 }),
      svgEl('line', { x1: 310, y1: 112, x2: 310, y2: 76, stroke: ink, 'stroke-opacity': '.45', 'stroke-width': 4, 'stroke-linecap': 'round' }),
      svgEl('line', { x1: 310, y1: 112, x2: 338, y2: 132, stroke: ink, 'stroke-opacity': '.45', 'stroke-width': 4, 'stroke-linecap': 'round' }),
    ],
    arrow: [
      svgEl('line', { x1: 220, y1: 110, x2: 380, y2: 110, stroke: ink, 'stroke-opacity': '.25', 'stroke-width': 2, 'stroke-dasharray': '10 8' }),
      svgEl('path', { d: 'M330 120 L330 184 M330 184 L314 166 M330 184 L346 166', fill: 'none', stroke: ink, 'stroke-opacity': '.38', 'stroke-width': 3, 'stroke-linecap': 'round' }),
    ],
    target: circles([18, 34, 50], 200, 140, '.32'),
    notes: [0, 1, 2].map((i) => svgEl('rect', {
      x: 250 + i * 8, y: 54 + i * 20, width: 110 - i * 24, height: 6, rx: 3,
      fill: ink, 'fill-opacity': '.18',
    })),
    plain: [svgEl('rect', { x: 44, y: 184, width: 42, height: 5, rx: 3, fill: ink, 'fill-opacity': '.2' })],
  };

  // Stable per card when a seed is supplied; otherwise each ornament gets a
  // fresh arrangement. All 24 hand-drawn botanical/weather marks join the
  // original Bento patterns in the same equally weighted random pool.
  let state = options.seed === undefined ? Math.floor(Math.random() * 0xffffffff)
    : Array.from(String(options.seed)).reduce((hash, char) => Math.imul(hash ^ char.charCodeAt(0), 16777619), 2166136261) >>> 0;
  const random = () => {
    state = (state + 0x6D2B79F5) | 0;
    let value = state;
    value = Math.imul(value ^ (value >>> 15), value | 1);
    value ^= value + Math.imul(value ^ (value >>> 7), value | 61);
    return ((value ^ (value >>> 14)) >>> 0) / 4294967296;
  };
  const selected = name === 'random' ? MOTIF_POOL[Math.floor(random() * MOTIF_POOL.length)] : name;
  // The three badge silhouettes are part of the same pool every card deals from,
  // so an ornament can be one of them: drawn by the badge's own path builder into
  // its 100-unit box, then watermarked by the motif's own opacity like any other.
  const isBadge = CARD_PATTERNS.includes(selected);
  const isLeaf = /^leaf-(?:0[1-9]|1\d|2[0-4])$/.test(selected);
  const leafIndex = isLeaf ? Number(selected.slice(5)) - 1 : -1;
  const orkhonMatch = selected.match(/^orkhon-(0[1-9]|1\d|2[0-4])$/);
  const orkhon = orkhonMatch ? ORKHON_MOTIFS[Number(orkhonMatch[1]) - 1] : null;
  const isOrkhon = Boolean(orkhon);
  const drawnCorner = Math.floor(random() * 4);
  const [rotation, mirror, scale] = [Math.round((random() * 28 - 14) * 10) / 10,
    random() > .52, .88 + random() * .3];
  // `contain` keeps the whole ornament inside the card: no negative bleed and a
  // size budget that leaves room for the seeded tilt, so a big motif can never
  // stick out of the tile it decorates (the news duet relies on this).
  const width = Math.round(options.contain ? 34 + random() * 8 : 62 + random() * 26);
  const height = Math.round(options.contain ? 46 + random() * 20 : 76 + random() * 28);
  const anchors = options.contain
    ? [
      { top: '4%', right: '4%', bottom: 'auto', left: 'auto' },
      { top: '4%', right: 'auto', bottom: 'auto', left: '4%' },
      { top: 'auto', right: '4%', bottom: '4%', left: 'auto' },
      { top: 'auto', right: 'auto', bottom: '4%', left: '4%' },
    ]
    : [
      { top: '-8%', right: '-7%', bottom: 'auto', left: 'auto' },
      { top: '-8%', right: 'auto', bottom: 'auto', left: '-7%' },
      { top: 'auto', right: '-7%', bottom: '-12%', left: 'auto' },
      { top: 'auto', right: 'auto', bottom: '-12%', left: '-7%' },
    ];
  const corner = Number.isInteger(options.corner) ? ((options.corner % 4) + 4) % 4 : drawnCorner;
  // Every ornament is dealt a corner, a size and a rotation from the same seeded
  // draw. Orkhon used to be pinned (`right: -10%; bottom: -13%`, 84% × 90%) with a
  // fixed −6° tilt, so on a column of equal-height cards — the news calendar —
  // every mark landed on one fixed line.
  const ornamentStyle = isOrkhon
    ? { ...anchors[corner], width: `${Math.round(options.contain ? 34 + random() * 8 : 44 + random() * 22)}%`,
        height: `${Math.round(options.contain ? 46 + random() * 18 : 58 + random() * 26)}%`, opacity: (.09 + random() * .05).toFixed(3) }
    : { ...anchors[corner], width: `${width}%`, height: `${height}%`, opacity: isLeaf ? '.18' : '.2' };
  const ornament = el('div', {
    class: `b-motif b-motif--${selected}${isOrkhon ? ' b-motif--orkhon' : ''}`,
    dataset: { motif: selected },
    'aria-hidden': 'true',
    style: ornamentStyle,
  });
  const svg = svgEl('svg', {
    viewBox: isLeaf || isOrkhon ? '0 0 120 160' : isBadge ? '0 0 100 100' : '0 0 400 240',
    preserveAspectRatio: isLeaf || isOrkhon || isBadge ? 'xMidYMid meet' : 'xMidYMid slice',
    ...(isOrkhon ? {
      fill: 'none', stroke: 'currentColor', 'stroke-width': 2.2,
      'stroke-linecap': 'round', 'stroke-linejoin': 'round',
    } : {}),
    ...(!isOrkhon ? {
      style: { transform: `rotate(${rotation}deg) scale(${scale})${mirror ? ' scaleX(-1)' : ''}`, transformOrigin: '50% 50%' },
    } : {}),
  });
  if (isOrkhon) {
    // The same seeded tilt and optional mirror the other motifs get.
    svg.style.transform = `rotate(${rotation}deg)${mirror ? ' scaleX(-1)' : ''}`;
    svg.style.transformOrigin = '50% 50%';
  }
  if (isLeaf) svg.innerHTML = LEAF_MOTIF_MARKUP[leafIndex];
  else if (isOrkhon) svg.innerHTML = orkhon.markup;
  else if (isBadge) appendBadgeShape(svg, selected, ink);
  else (shapes[selected] || shapes.plain).forEach((shape) => svg.appendChild(shape));
  ornament.appendChild(svg);
  return ornament;
}

/**
 * Candles — the live chart itself, not a picture of one. Grid, bodies, wicks,
 * the dashed last price and a dashed alert level are all drawn from the bars.
 */
export function candlesSvg(candles, opts = {}) {
  const list = (candles || []).filter((bar) => Number.isFinite(bar.h) && Number.isFinite(bar.l));
  const width = opts.width || 320, height = opts.height || 210;
  const left = opts.left ?? 8, right = opts.right ?? (opts.labels || opts.priceLabels ? 54 : 8);
  if (!list.length) {
    return svgEl('svg', { class: 'b-candle-svg', viewBox: `0 0 ${width} ${height}`,
      preserveAspectRatio: 'none', role: 'img', 'aria-label': 'No candles yet' },
      svgEl('text', { x: width / 2, y: height / 2, fill: 'var(--ink-dim)', 'font-size': 11,
        'text-anchor': 'middle', 'font-family': 'JetBrains Mono, monospace' }, 'No candles yet'));
  }
  const data = list;
  const top = 8, bottom = height - (opts.timeAxis === false ? 8 : 22);
  const hi = Math.max(...data.map((bar) => bar.h));
  const lo = Math.min(...data.map((bar) => bar.l));
  const pad = (hi - lo) * .12 || 1;
  const max = hi + pad, min = lo - pad;
  const plotW = width - left - right;
  const step = plotW / data.length;
  const toY = (price) => top + ((max - price) / (max - min)) * (bottom - top);
  const upColor = opts.up || 'var(--accent)';
  const downColor = opts.down || 'var(--rose)';
  const appearance = opts.appearance || {};

  const gridLines = [];
  for (let i = 0; i <= 4; i += 1) {
    const y = top + (i / 4) * (bottom - top);
    gridLines.push(svgEl('line', { x1: left, y1: y, x2: width - right, y2: y,
      stroke: opts.grid || 'var(--hairline)', 'stroke-width': 1 }));
    if (opts.priceLabels) {
      const price = max - (i / 4) * (max - min);
      gridLines.push(svgEl('text', { x: width - right + 6, y: y + 3, fill: opts.axisText || 'var(--ink-dim)',
        'font-size': 8, 'font-family': 'JetBrains Mono, monospace' }, String(price.toFixed(2))));
    }
  }

  const bars = data.flatMap((bar, index) => {
    const x = left + index * step + step / 2;
    const rising = appearance.previousClose && index > 0 ? bar.c >= data[index - 1].c : bar.c >= bar.o;
    const color = rising ? upColor : downColor;
    const suffix = rising ? 'Up' : 'Down';
    const bodyTop = toY(Math.max(bar.o, bar.c));
    const bodyBottom = toY(Math.min(bar.o, bar.c));
    return [
      appearance.showWick === false ? null : svgEl('line', { x1: x, y1: toY(bar.h), x2: x, y2: toY(bar.l),
        stroke: appearance[`wick${suffix}`] || color, 'stroke-width': 1 }),
      appearance.showBody === false && appearance.showBorder === false ? null : svgEl('rect', {
        x: x - Math.max(1, step * .28), y: bodyTop,
        width: Math.max(2, step * .56), height: Math.max(1.5, bodyBottom - bodyTop),
        rx: Math.min(1.5, step * .18),
        fill: appearance.showBody === false ? 'none' : appearance[`body${suffix}`] || color,
        stroke: appearance.showBorder === false ? 'none' : appearance[`border${suffix}`] || color,
        'stroke-width': appearance.showBorder === false ? 0 : .7,
      }),
    ];
  });

  const last = data[data.length - 1];
  const formatTime = (value) => typeof opts.timeFormatter === 'function'
    ? opts.timeFormatter(value) : candleTime(value, opts.timeZone);
  const lastY = toY(last.c);
  const dashed = svgEl('line', { x1: left, y1: lastY, x2: width - right, y2: lastY,
    stroke: 'var(--accent)', 'stroke-width': 1, 'stroke-dasharray': '4 4', opacity: .9 });
  const alertY = opts.alertLevel ? toY(opts.alertLevel) : null;
  return svgEl('svg', {
    class: 'b-candle-svg', viewBox: `0 0 ${width} ${height}`,
    preserveAspectRatio: 'none', 'aria-hidden': 'true',
  },
    ...gridLines,
    alertY !== null ? svgEl('line', { x1: left, y1: alertY, x2: width - right, y2: alertY,
      stroke: 'var(--violet)', 'stroke-width': 1, 'stroke-dasharray': '5 4' }) : null,
    ...bars,
    dashed,
    opts.timeAxis === false ? null : svgEl('text', { x: left + 8, y: height - 5, fill: 'var(--ink-dim)',
      'font-size': 9, 'font-family': 'JetBrains Mono, monospace' },
      formatTime(data[0]?.t)),
    opts.timeAxis === false ? null : svgEl('text', { x: width / 2 - 12, y: height - 5, fill: 'var(--ink-dim)',
      'font-size': 9, 'font-family': 'JetBrains Mono, monospace' },
      formatTime(data[Math.floor(data.length / 2)]?.t)));
}

/** A bar's own timestamp, or nothing. No clock is invented for missing data. */
function candleTime(value, timeZone) {
  if (!Number.isFinite(value)) return '';
  const ms = value < 1e12 ? value * 1000 : value;
  const date = new Date(ms);
  if (Number.isNaN(date.getTime())) return '';
  return date.toLocaleTimeString('en-GB', {
    hour: '2-digit', minute: '2-digit', ...(timeZone ? { timeZone } : {}),
  });
}

/** The framed live chart, with the price chips the kit puts on the right edge. */
export function candleChart(candles, opts = {}) {
  const bars = (candles || []).filter((bar) => Number.isFinite(bar.h) && Number.isFinite(bar.l));
  if (!bars.length) {
    return tile({ wide: true, pad: 'lg' }, label(opts.title || 'Chart'),
      hint(opts.empty || 'No candles were returned for this instrument.'));
  }
  const last = bars[bars.length - 1];
  const price = Number(opts.price ?? last?.c);
  const level = Number(opts.alertLevel);
  const high = Math.max(...bars.map((bar) => bar.h));
  const low = Math.min(...bars.map((bar) => bar.l));
  const frame = el('div', { class: 'b-chart-frame' },
    el('div', { class: 'b-chart-frame__legend' },
      el('b', { text: opts.symbol || '—' }), el('span', { text: `· ${opts.interval || ''}` }),
      el('span', { text: `H ${num(high, 2)}` }), el('span', { text: `L ${num(low, 2)}` })),
    el('div', { class: 'b-chart-watermark', text: opts.symbol || '' }),
    el('div', { class: 'b-candle-wrap' },
      candlesSvg(bars, { priceLabels: true, alertLevel: Number.isFinite(level) ? level : null,
        height: opts.height || 210, timeZone: opts.timeZone, timeFormatter: opts.timeFormatter }),
      Number.isFinite(level) ? el('div', { class: 'b-price-chip b-price-chip--violet',
        style: { top: '42%' }, text: num(level, 2) }) : null,
      Number.isFinite(price) ? el('div', { class: 'b-price-chip', style: { top: '66%' } },
        num(price, 2), opts.countdown ? el('span', { class: 'b-price-chip__sub', text: opts.countdown }) : null) : null));
  return frame;
}

/** The 24-hour session clock: three arcs plus a needle at the current hour. */
export function radialClock(sessions = [], clock = clockNow()) {
  const [hours, minutes] = clock.split(':').map(Number);
  const current = (Number.isFinite(hours) ? hours : 15) + (Number.isFinite(minutes) ? minutes : 0) / 60;
  const angle = (current / 24) * Math.PI * 2 - Math.PI / 2;
  // Radii of the drawn rings are 76 / 66 / 56 / 46 with a 7-unit stroke, so the
  // band spans 42.5 to 79.5: the shaft starts at the hub and stops where the
  // arrowhead takes over, just inside the outer rim and its hour labels.
  const hand = (radius) => ({
    x1: 100 + Math.cos(angle) * radius, y1: 100 + Math.sin(angle) * radius,
    x2: 100 + Math.cos(angle) * 72, y2: 100 + Math.sin(angle) * 72,
  });
  // The point stops at 80: the outermost ring's outer edge is 79.5 and the hour
  // numerals sit at 84, so the head still crosses the whole band without touching
  // the "00" it aims at.
  const arrowHead = (a) => {
    const tip = 80, back = 68, half = 5.2;
    const px = Math.cos(a + Math.PI / 2), py = Math.sin(a + Math.PI / 2);
    const bx = 100 + Math.cos(a) * back, by = 100 + Math.sin(a) * back;
    return `M ${100 + Math.cos(a) * tip} ${100 + Math.sin(a) * tip} `
      + `L ${bx + px * half} ${by + py * half} L ${bx - px * half} ${by - py * half} Z`;
  };
  // Stable city colors: the same palette is used by each city card and the
  // trading-hours strip, so an arc can always be traced back to its session.
  const sessionColors = {
    syd: 'var(--navy)', tokyo: 'var(--plum)', tyo: 'var(--plum)',
    ldn: 'var(--teal)', nyc: 'var(--rose)',
  };
  const colors = ['var(--navy)', 'var(--plum)', 'var(--teal)', 'var(--rose)'];
  const arcs = sessions.slice(0, 4).flatMap((session, index) => {
    const color = sessionColors[String(session.id || '').toLowerCase()]
      || colors[index % colors.length];
    const radius = 76 - index * 10;
    const segments = Array.isArray(session.segments) ? session.segments : [];
    return segments.map((segment) => {
      const from = Math.max(0, Math.min(1440, Number(segment.start) || 0));
      const to = Math.max(from, Math.min(1440, Number(segment.end) || 0));
      const circumference = 2 * Math.PI * radius;
      return svgEl('circle', {
        cx: 100, cy: 100, r: radius, fill: 'none', stroke: color,
        'stroke-width': 7, 'stroke-linecap': 'round',
        'stroke-dasharray': `${(to - from) / 1440 * circumference} ${circumference}`,
        transform: `rotate(${from / 1440 * 360 - 90} 100 100)`, opacity: .95,
        class: 'b-session-arc', 'data-session-index': index, tabindex: '0', role: 'button',
        'aria-label': `${session.city || session.name || 'Session'} ${session.opensAt || ''} – ${session.closesAt || ''}`,
      });
    });
  });
  return el('div', { class: 'b-clock' },
    svgEl('svg', { viewBox: '0 0 200 200', role: 'group', 'aria-label': 'Market sessions clock' },
      svgEl('circle', { cx: 100, cy: 100, r: 88, fill: 'none', stroke: 'var(--ghost)', 'stroke-width': 1 }),
      ...[76, 66, 56, 46].map((radius) => svgEl('circle', { cx: 100, cy: 100, r: radius, fill: 'none', stroke: 'var(--ghost)', 'stroke-width': 7 })),
      ...arcs,
      // The hand is a needle from the dial's own centre out to the rim, tipped
      // with an arrowhead — the shape drawn on the reference: a shaft that
      // starts at the hub (not mid-band) and a point that aims at the hour it
      // reads, instead of a bead that could be read as a speck on the rim.
      // A soft halo lifts the shaft off the coloured arcs it crosses.
      svgEl('line', { ...hand(20), class: 'b-clock__hand-halo', 'pointer-events': 'none' }),
      svgEl('line', { ...hand(20), class: 'b-clock__hand', 'pointer-events': 'none' }),
      svgEl('path', { d: arrowHead(angle), class: 'b-clock__hand-tip', 'pointer-events': 'none' }),
      svgEl('text', { x: 100, y: 16, fill: 'var(--on-violet)', 'font-size': 10, 'text-anchor': 'middle', 'font-family': 'JetBrains Mono' }, '00'),
      svgEl('text', { x: 188, y: 104, fill: 'var(--on-violet)', 'font-size': 10, 'text-anchor': 'middle', 'font-family': 'JetBrains Mono' }, '06'),
      svgEl('text', { x: 100, y: 194, fill: 'var(--on-violet)', 'font-size': 10, 'text-anchor': 'middle', 'font-family': 'JetBrains Mono' }, '12'),
      svgEl('text', { x: 12, y: 104, fill: 'var(--on-violet)', 'font-size': 10, 'text-anchor': 'middle', 'font-family': 'JetBrains Mono' }, '18')),
    el('div', { class: 'b-clock__center' },
      el('div', {}, label('24H'), el('div', { class: 'b-clock__time', text: clock }))));
}

/** Month grid; empty data is genuinely empty, and full values stay accessible. */
export function calendarGrid(opts = {}) {
  const now = new Date();
  const { year = now.getFullYear(), month = now.getMonth(), days = [], today = null, onPick = null } = opts;
  const first = new Date(year, month, 1).getDay();
  const offset = (first + 6) % 7;
  const count = new Date(year, month + 1, 0).getDate();
  const cells = [];
  for (let i = 0; i < offset; i += 1) cells.push(el('div', { class: 'b-calendar__day b-calendar__day--empty', 'aria-hidden': 'true' }));
  for (let dayNum = 1; dayNum <= count; dayNum += 1) {
    const entry = days.find((item) => item.day === dayNum);
    const pnl = entry && entry.pnl != null && entry.pnl !== '' ? Number(entry.pnl) : null;
    const valid = pnl !== null && Number.isFinite(pnl);
    const date = `${year}-${String(month + 1).padStart(2, '0')}-${String(dayNum).padStart(2, '0')}`;
    const full = valid ? `${pnl >= 0 ? '+' : ''}${pnl.toFixed(2)}%` : '';
    const magnitude = Math.abs(pnl ?? 0);
    const sign = pnl >= 0 ? '+' : '';
    const compact = !valid ? '' : magnitude >= 1_000_000 ? `${sign}${(pnl / 1_000_000).toFixed(1)}M%`
      : magnitude >= 1_000 ? `${sign}${(pnl / 1_000).toFixed(1)}k%`
        : magnitude > 0 && magnitude < 0.1 ? `${sign}${pnl.toFixed(2)}%`
          : magnitude > 0 && magnitude < 1 ? `${sign}${pnl.toFixed(1)}%` : `${sign}${pnl.toFixed(0)}%`;
    const description = valid ? `${date}, ${full}, ${entry.count ?? 0} trades`
      : entry ? `${date}, ${entry.count ?? 0} trades, PnL unavailable` : `${date}, no trades`;
    const cell = el('button', {
      class: `b-calendar__day${valid && pnl > 0 ? ' b-calendar__day--win' : valid && pnl < 0 ? ' b-calendar__day--loss' : ''}${dayNum === today ? ' b-calendar__day--today' : ''}`,
      type: 'button', 'aria-label': description, title: description,
      onClick: () => onPick?.(dayNum, entry),
    },
      el('span', { text: String(dayNum) }),
      valid ? el('small', { text: compact }) : null,
      dayNum === today ? el('span', { class: 'b-calendar__dot', 'aria-hidden': 'true' }) : null);
    cells.push(cell);
  }
  return el('div', { class: 'b-calendar' },
    ...['MON', 'TUE', 'WED', 'THU', 'FRI', 'SAT', 'SUN'].map((name) => el('span', { class: 'b-calendar__head', text: name })),
    ...cells);
}

/* ---------------------------------------------------------- sheets & toasts */

let activeSheet = null;
const sheetStack = [];
let sheetSerial = 0;
let savedBodyOverflow = '';
let savedBodyPaddingRight = '';
function sheetKey(event) {
  if (!activeSheet) return;
  if (event.key === 'Escape') {
    event.preventDefault(); event.stopPropagation(); closeSheet(); return;
  }
  if (event.key !== 'Tab') return;
  const items = [...activeSheet.panel.querySelectorAll('button:not(:disabled), input:not(:disabled), select:not(:disabled), textarea:not(:disabled), a[href], [tabindex="0"]')]
    .filter((node) => node.getClientRects().length);
  const first = items[0], last = items[items.length - 1];
  if (event.shiftKey && (document.activeElement === first || !activeSheet.panel.contains(document.activeElement))) {
    event.preventDefault(); last?.focus();
  } else if (!event.shiftKey && (document.activeElement === last || !activeSheet.panel.contains(document.activeElement))) {
    event.preventDefault(); first?.focus();
  }
}
export function openSheet(opts = {}) {
  const chart = opts.chart === true || Boolean(activeSheet?.panel.classList.contains('b-chart-sheet'));
  if (!opts.stack && !chart) while (activeSheet) closeSheet();
  const previousFocus = document.activeElement;
  if (activeSheet) { activeSheet.layer.hidden = true; activeSheet.layer.inert = true; }
  if (!sheetStack.length) {
    savedBodyOverflow = document.body.style.overflow;
    savedBodyPaddingRight = document.body.style.paddingRight;
    // `innerWidth` and the root's `clientWidth` are both window px (the scrollbar's
    // width is what differs); the padding it compensates is written in layout
    // px, which is what a UI scale divides.
    const clientWidth = document.documentElement?.clientWidth || 0;
    const gap = clientWidth > 0 ? Math.max(0, (window.innerWidth || 0) - clientWidth) / uiZoom() : 0;
    if (gap > 0) {
      const base = typeof window.getComputedStyle === 'function'
        ? parseFloat(window.getComputedStyle(document.body).paddingRight) || 0
        : 0;
      document.body.style.paddingRight = `${base + gap}px`;
    }
    document.body.style.overflow = 'hidden';
    document.addEventListener('keydown', sheetKey, true);
  }
  const body = el('div', { class: 'b-stack' }, opts.body || null, opts.actions || null);
  const titleId = `b-sheet-title-${++sheetSerial}`;
  const panel = el('div', { class: `b-sheet${chart ? ' b-chart-sheet' : ''}`, tabindex: '-1', role: 'dialog', 'aria-modal': 'true', 'aria-labelledby': titleId },
    el('div', { class: 'b-sheet__handle' }),
    el('div', { class: 'b-sheet__head' },
      el('div', {}, opts.eyebrow ? el('div', { class: 'b-sheet__eyebrow', text: opts.eyebrow }) : null,
        el('h2', { id: titleId, class: 'b-title', text: opts.title || '' })),
      circleBtn('close', { onClick: () => closeSheet(sheet), label: 'Close' })), body);
  const layer = el('div', { class: `b-sheet-layer${chart ? ' b-chart-sheet-layer' : ''}`, style: { zIndex: String(1200 + sheetStack.length * 10) } },
    el('div', { class: 'b-sheet-layer__scrim', onClick: () => closeSheet(sheet) }), panel);
  const sheet = { layer, panel, body, previousFocus, onClose: opts.onClose };
  document.body.appendChild(layer);
  sheetStack.push(sheet); activeSheet = sheet;
  requestAnimationFrame(() => {
    if (activeSheet !== sheet) return;
    // Some specialised sheets hide the stock header; do not focus its hidden
    // close button and leave keyboard focus behind the modal.
    const first = [...panel.querySelectorAll('button:not(:disabled)')].find((node) => node.getClientRects().length);
    (first || panel).focus({ preventScroll: true });
  });
  return { node: layer, layer, panel, body, close: () => closeSheet(sheet) };
}

export function closeSheet(target = activeSheet) {
  // DOM event handlers sometimes pass their click event directly to closeSheet.
  if (target instanceof Event) target = activeSheet;
  if (!target || !sheetStack.includes(target)) return;
  const removed = sheetStack.splice(sheetStack.indexOf(target));
  activeSheet = sheetStack[sheetStack.length - 1] || null;
  for (const sheet of removed.reverse()) { sheet.layer.remove(); sheet.onClose?.(); }
  if (activeSheet) { activeSheet.layer.hidden = false; activeSheet.layer.inert = false; }
  else {
    document.body.style.overflow = savedBodyOverflow;
    document.body.style.paddingRight = savedBodyPaddingRight;
    document.removeEventListener('keydown', sheetKey, true);
  }
  if (target.previousFocus?.isConnected) target.previousFocus.focus({ preventScroll: true });
}
export function closeAllSheets() { while (activeSheet) closeSheet(); }

/**
 * A destructive action's own sheet: one tinted card states exactly what will be
 * destroyed, one rose button does it, one ghost button keeps everything. The
 * browser's `window.confirm` is a grey system dialog in the middle of a Bento
 * document — this asks the same question in the kit's own language.
 */
export function confirmSheet(opts = {}) {
  const title = opts.title || 'Are you sure?';
  const sheet = openSheet({
    eyebrow: opts.eyebrow || 'Confirm',
    title,
    body: el('div', { class: 'b-stack b-confirm' },
      tile({ wide: true, tone: opts.tone || 'rose', art: 'bc', pad: 'lg', class: 'b-confirm__card' },
        el('div', { class: 'b-confirm__mark', 'aria-hidden': 'true' }, icon(opts.icon || 'alert', 30, { bare: true })),
        el('div', { class: 'b-grow' },
          el('strong', { class: 'b-confirm__title', text: title }),
          hint(opts.text || 'This cannot be undone.'))),
      btn(opts.confirmLabel || 'Delete', { wide: true, variant: 'danger', icon: opts.confirmIcon || 'trash',
        onClick: () => { sheet.close(); opts.onConfirm?.(); } }),
      btn(opts.cancelLabel || 'Keep it', { wide: true, variant: 'ghost', onClick: () => sheet.close() })),
  });
  return sheet;
}

let toastLayer = null;
export function toast(message, opts = {}) {
  if (!toastLayer || !toastLayer.isConnected) {
    toastLayer = el('div', { class: 'b-toast-layer' });
    document.body.appendChild(toastLayer);
  }
  const node = el('div', { class: `b-toast${opts.tone ? ` b-toast--${opts.tone}` : ''}`, text: message });
  toastLayer.appendChild(node);
  window.setTimeout(() => node.remove(), 3200);
}

/* --------------------------------------------------------------- bottom nav */

const TABS = [
  { id: 'markets', icon: 'markets', art: 'markets', label: 'Markets' },
  { id: 'alerts', icon: 'bell', art: 'alerts', label: 'Alerts' },
  { id: 'journal', icon: 'journal', art: 'journal', label: 'Journal' },
  { id: 'ai', icon: 'ai', art: 'ai-console', label: 'AI' },
];

export function bottomNav(active, go, allowed = null) {
  const visible = allowed ? TABS.filter((tab) => allowed.includes(tab.id)) : TABS;
  return el('nav', { class: 'b-bottom-nav', 'aria-label': 'Main destinations' },
    ...visible.map((tab) => el('button', {
      class: `b-bottom-nav__item${active === tab.id ? ' is-active' : ''}`,
      type: 'button', 'aria-label': tab.label,
      onClick: () => go(tab.id),
    }, icon(tab.icon, 19, { seal: tab.art }), el('span', { text: tab.label }))));
}

/* ------------------------------------------------------------------- empties */

export function emptyState(opts = {}) {
  // One composition, three sizes that add up: a 116 px mark with a glyph at
  // 1.9× its own grid — 46 % of the mark, the same proportion the phone's
  // `BentoFlowerMark` draws — a 40 px satellite and a 26 px one, laid out in a
  // fixed box the art can never leave.
  return el('div', { class: 'b-empty' },
    el('div', { class: 'b-empty__art' },
      flower({ glyphIcon: opts.icon || 'bell', shape: opts.shape, color: 'var(--violet)', size: 116,
        glyphScale: 1.9, glyphColor: opts.glyphColor || 'var(--accent)', class: 'b-empty__main' }),
      flower({ shape: opts.shape, color: 'var(--accent)', size: 40, class: 'b-empty__sat b-empty__sat--a' }),
      flower({ shape: opts.shape, color: 'var(--rose)', size: 26, class: 'b-empty__sat b-empty__sat--b' })),
    el('div', { class: 'b-empty__title', text: opts.title || 'Nothing here yet' }),
    opts.text ? hint(opts.text) : null,
    opts.action || null);
}

/**
 * The bones of the page that is arriving: the same three tiles the view will
 * paint, greyed and sweeping, with the destination's name already in place.
 * A real layout means the swap does not jump, and the label means the tap was
 * acknowledged before the phone has answered.
 */
export function loading(title = 'Reading the phone') {
  const shell = el('div', { class: 'b-stack b-boot-loading', style: { gap: '12px' },
    role: 'status', 'aria-live': 'polite', 'aria-label': `Loading ${title}` },
    tile({ wide: true, tall: true, art: 'a' }, label(title)),
    tile({ tone: 'violet', art: 'b' }, label('···')),
    tile({ tone: 'teal', art: 'c' }, label('···')));
  return shell;
}
