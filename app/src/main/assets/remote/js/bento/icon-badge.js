/**
 * Bento's icon badge — the sheet's sixteen silhouettes, four voices.
 *
 * Every icon on the approved sheet owns a **pair**: one of the sixteen badge
 * silhouettes and one of the six soft tints, and no two icons share a pair. The
 * glyph is the sheet's two-tone drawing in the sheet's deep ink, so the
 * pictogram can never sink into the shape behind it — a tint is a backing, the
 * ink is always the readable half.
 *
 *   (a tone) the sheet's own pair for that icon: its silhouette, its tint
 *   on       the palette's action colour: the icon that is currently chosen
 *   danger   the rose voice: delete, warning, stop (and always the squircle)
 *   off      the dimmed pair for a disabled control
 *
 * Dense chrome — a tool rail, a segmented control — goes quiet instead: bento.css
 * paints those badges in the palette's resting flower, which is the sheet's own
 * "quiet" row. This module is Bento-only: Classic keeps its line set in
 * js/ui.js and `bentoIconFactory()` in chart.js picks the style per document.
 */
import { SHEET_SHAPES, SHAPE_PARTS } from './icon-sheet.js';

const NS = 'http://www.w3.org/2000/svg';

/**
 * The silhouettes a caller may name.
 *
 * The first sixteen are the sheet's (`sh0`…`sh15`) in its own order; `wave` is
 * the kit's one-line scalloped flower, kept because the brand marks and the
 * dossier's date cells were drawn with it and a silhouette is a meaning, not a
 * decoration to swap out from under them.
 */
export const BADGE_SHAPES = [...SHEET_SHAPES, 'wave'];

/** Which silhouette a section wears. Danger overrides all of them. */
export const SHAPE_FOR_SECTION = {
  markets: 'squircle', alerts: 'cloud', journal: 'diamond', checklist: 'flower',
  ai: 'wave', analysis: 'squircle', settings: 'flower', tools: 'squircle',
  navigation: 'flower', dossier: 'flower',
};

/** The nine soft circles from the kit's icon sheet (100-unit box). */
const PETALS = [
  [50, 50, 31],
  [83, 50, 16],
  [73.3, 73.3, 16],
  [50, 83, 16],
  [26.7, 73.3, 16],
  [17, 50, 16],
  [26.7, 26.7, 16],
  [50, 17, 16],
  [73.3, 26.7, 16],
];

/** Four states, in the order the kit's swatch row shows them. */
export const BADGE_STATES = ['default', 'on', 'danger', 'off'];

const DANGER = new Set([
  'trash', 'delete', 'alert', 'warning', 'warn', 'bug', 'stop', 'dossierRisk', 'linkOff', 'eyeOff',
]);

const STATE_CLASS = {
  on: 'is-on',
  danger: 'is-danger',
  off: 'is-off',
};

function node(tag, attrs = {}) {
  const element = document.createElementNS(NS, tag);
  Object.entries(attrs).forEach(([key, value]) => {
    // A null means "the sheet does not set this" — never the string "null".
    if (value === null || value === undefined || value === false) return;
    element.setAttribute(key, String(value));
  });
  return element;
}

/**
 * The state an icon earns from its meaning. `state` wins when a caller knows
 * better (a selected tool is "on", a disabled button is "off").
 */
export function iconBadgeState(name, state = null) {
  if (state && BADGE_STATES.includes(state)) return state;
  return DANGER.has(name) ? 'danger' : 'default';
}

/**
 * The scalloped flower as one closed path (the artifact's own `#sh` wave).
 * Kept here, next to the circles, so both flowers are the kit's — never a
 * hand-traced approximation.
 */
const WAVE_D = 'M50 3c6 0 9 6 14 8s12-1 16 4 1 11 3 16 8 8 8 14-6 9-8 14 1 12-4 16'
  + '-11 1-16 3-8 8-14 8-9-6-14-8-12 1-16-4-1-11-3-16-8-8-8-14 6-9 8-14-1-12 4-16'
  + ' 11-1 16-3 8-8 14-8z';

/** The sheet's `cloud`: three lobes over one bar, in the 100-unit box. */
function cloudGroup() {
  const group = node('g', {});
  [[28, 62, 20], [50, 44, 25], [73, 62, 19]].forEach(([cx, cy, r]) => group.appendChild(node('circle', { cx, cy, r })));
  group.appendChild(node('rect', { x: 28, y: 54, width: 45, height: 28 }));
  return group;
}

/**
 * Draw one of the sheet's silhouettes into `group`, in the 100-unit box.
 *
 * The three primitives are the three the sheet uses: circles (every lobed
 * flower), rounded squares (with the sheet's rotations) and one closed path
 * that is a fill plus a fat round-joined line — the hexagon, octagon and
 * shield, which the sheet draws that way so their corners come out soft.
 */
function appendShapeParts(group, parts, fill) {
  parts.forEach((part) => {
    if (part[0] === 'dot') {
      group.appendChild(node('circle', { cx: part[1], cy: part[2], r: part[3] }));
    } else if (part[0] === 'box') {
      const [, x, y, w, h, rx, rotate] = part;
      group.appendChild(node('rect', {
        x, y, width: w, height: h, rx,
        transform: rotate ? `rotate(${rotate} 50 50)` : null,
      }));
    } else {
      const [, d, stroke] = part;
      group.appendChild(node('path', {
        d,
        fill: 'currentColor',
        stroke: stroke ? 'currentColor' : null,
        'stroke-width': stroke || null,
        'stroke-linejoin': stroke ? 'round' : null,
      }));
    }
  });
  if (fill) group.style.fill = fill;
}

/** The silhouette [shape] in the caller's 100-unit box. Decorative, not semantic. */
export function appendBadgeShape(svg, shape = 'flower', fill = null) {
  const resolved = BADGE_SHAPES.includes(shape) ? shape : 'flower';
  const group = node('g', {
    class: `b-icon-badge__shape b-icon-badge__shape--${resolved}`,
    'data-badge-shape': resolved,
    'aria-hidden': 'true',
  });
  // A badge is painted by its own tokens in bento.css; a bare letter mark has
  // no badge around it, so it takes the colour it is handed.
  if (resolved === 'wave') {
    if (fill) group.style.fill = fill;
    group.appendChild(node('path', { d: WAVE_D, transform: 'translate(0.5 5.5)' }));
  } else if (resolved === 'cloud') {
    // The sheet's cloud is one group, so the bar stays under the three lobes.
    const inner = cloudGroup();
    if (fill) inner.style.fill = fill;
    group.appendChild(inner);
  } else if (SHAPE_PARTS[resolved]) {
    appendShapeParts(group, SHAPE_PARTS[resolved], fill);
  } else if (fill) {
    group.style.fill = fill;
  }
  svg.appendChild(group);
}

/**
 * Paint the sheet's two-tone glyph, large, inside the badge.
 *
 * The 24-unit box is scaled by 2.9 and centred (15.2, 15.2), so the drawing
 * fills 70 % of the badge instead of the middle half. The sheet prints a
 * pictogram you can read across the room; at a 46 px field badge the old
 * half-size glyph was a smudge. Keeping it a path — never a bitmap — is what
 * lets the same mark be honoured at 22 px and at 120 px.
 */
/** The badge's glyph fills 70 % of the 100-unit box, centred: large by design. */
const GLYPH_SCALE = 2.9;
const GLYPH_ORIGIN = Number(((100 - 24 * GLYPH_SCALE) / 2).toFixed(1));

export function appendSheetGlyph(svg, art, strokeWidth = 2.2) {
  const glyph = node('g', {
    class: 'b-icon-badge__glyph',
    transform: `translate(${GLYPH_ORIGIN} ${GLYPH_ORIGIN}) scale(${GLYPH_SCALE})`,
    'data-filled': (art.fill || []).length ? 'true' : 'false',
    fill: 'none',
    stroke: 'none',
    'stroke-linecap': 'round',
    'stroke-linejoin': 'round',
  });
  // The 28 % backing tone goes under the line, never over it.
  (art.fill || []).forEach((d) => glyph.appendChild(node('path', { d, fill: 'currentColor', 'fill-opacity': '.28' })));
  (art.solid || []).forEach((d) => glyph.appendChild(node('path', { d, fill: 'currentColor' })));
  (art.stroke || []).forEach((d, index) => glyph.appendChild(node('path', {
    d,
    fill: 'none',
    stroke: 'currentColor',
    'stroke-width': (art.widths && art.widths[index]) || strokeWidth,
  })));
  svg.appendChild(glyph);
}

/**
 * Wrap one 24-unit glyph in one of the sheet's silhouettes.
 *
 * `paths` stays the caller's own artwork for the ninety-odd marks the sheet
 * does not name (the poster has one picture per action); `art` is the sheet's
 * own two-tone drawing, and it wins when present. Only the surround and its
 * colours come from here.
 */
export function iconBadge(name, paths, size, filled = false, strokeWidth = 2.3, state = null, shape = null, art = null, tone = null) {
  const resolved = iconBadgeState(name, state);
  // Danger takes the tilted squircle whatever the section asked for: a stop is
  // never the same silhouette as the thing it stops.
  const silhouette = resolved === 'danger'
    ? 'squircle'
    : (shape || (art && art.shape) || 'flower');
  const tint = tone || (art && art.tone) || null;
  const svg = node('svg', {
    viewBox: '0 0 100 100',
    width: Math.round(size * 1.35),
    height: Math.round(size * 1.35),
    class: `b-icon-badge${resolved === 'default' ? '' : ` ${STATE_CLASS[resolved]}`}`,
    'aria-hidden': 'true',
    'data-icon': name,
    'data-badge-state': resolved,
    'data-badge-shape': BADGE_SHAPES.includes(silhouette) ? silhouette : 'flower',
    'data-badge-tone': tint,
  });
  svg.style.flexShrink = '0';
  appendBadgeShape(svg, silhouette);

  if (art) {
    appendSheetGlyph(svg, art, strokeWidth);
    return svg;
  }

  // A caller's own artwork: 24 units inside the middle half of the badge.
  const glyph = node('g', {
    class: 'b-icon-badge__glyph',
    transform: `translate(${GLYPH_ORIGIN} ${GLYPH_ORIGIN}) scale(${GLYPH_SCALE})`,
    'data-filled': filled ? 'true' : 'false',
    fill: filled ? 'currentColor' : 'none',
    stroke: filled ? 'none' : 'currentColor',
    'stroke-width': strokeWidth,
    'stroke-linecap': 'round',
    'stroke-linejoin': 'round',
  });
  paths.forEach((d) => glyph.appendChild(node('path', { d })));
  svg.appendChild(glyph);
  return svg;
}

/**
 * A sheet glyph with no badge at all — a bare 24-unit line for spinners and
 * inline marks. Exported so a caller that must keep a tight optical size does
 * not have to reach into a badge for its drawing.
 */
export function sheetGlyph(art, size = 18, strokeWidth = 2) {
  const svg = node('svg', {
    viewBox: '0 0 24 24',
    width: size,
    height: size,
    class: 'b-sheet-glyph',
    'aria-hidden': 'true',
    fill: 'none',
    stroke: 'none',
    'stroke-linecap': 'round',
    'stroke-linejoin': 'round',
  });
  (art.fill || []).forEach((d) => svg.appendChild(node('path', { d, fill: 'currentColor', 'fill-opacity': '.28' })));
  (art.solid || []).forEach((d) => svg.appendChild(node('path', { d, fill: 'currentColor' })));
  (art.stroke || []).forEach((d, index) => svg.appendChild(node('path', {
    d,
    fill: 'none',
    stroke: 'currentColor',
    'stroke-width': (art.widths && art.widths[index]) || strokeWidth,
  })));
  return svg;
}
