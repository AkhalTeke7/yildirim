/**
 * Bento's icon badge — one flower, three voices.
 *
 * Every Bento icon sits in the same nine-lobed flower and the flower is the
 * *only* decoration: no second silhouette, no per-icon pastel. The petals are
 * filled from the palette (`--bento-icon-flower*` in bento.css, derived by
 * js/bento/theme.js for Custom) and the glyph is drawn in that flower's own ink
 * token, never in a tint of the page — so a small pictogram can never sink into
 * the shape behind it, on any of the five palettes.
 *
 *   default  the resting flower of this palette (dark violet at night, a soft
 *            lavender on the paper palette, plum at dawn, blue at sea)
 *   on       the palette's action colour: the icon that is currently chosen
 *   danger   the rose voice: delete, warning, stop
 *   off      the dimmed pair for a disabled control
 *
 * This module is Bento-only. Classic keeps its own line set in js/ui.js and the
 * shared chart draws bare glyphs there; see `bentoIconFactory()` in chart.js.
 */
const NS = 'http://www.w3.org/2000/svg';

/**
 * The five silhouettes the kit draws behind a glyph, each in its own 100-unit
 * box, taken from the artifact's dossier view — where the backing shape is part
 * of the meaning: a date sits on the flower, a timeframe on the tilted squircle,
 * strategies on the cloud, tags on the diamond.
 *
 *   flower    nine soft circles — the kit's own mark
 *   wave      the single scalloped path — the brand's flower, one line
 *   squircle  a 76-unit square, 28 radius, tilted 14° — measurement
 *   cloud     three lobes over a bar — groups and lists
 *   diamond   two rounded squares, one turned 45° — labels
 */
export const BADGE_SHAPES = ['flower', 'wave', 'squircle', 'cloud', 'diamond'];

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
  Object.entries(attrs).forEach(([key, value]) => element.setAttribute(key, String(value)));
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

/** An ellipse is not available in the kit's vocabulary; every lobe is a circle. */
function cloudGroup() {
  const group = node('g', {});
  [[30, 58, 22], [52, 42, 26], [74, 58, 20]].forEach(([cx, cy, r]) => group.appendChild(node('circle', { cx, cy, r })));
  group.appendChild(node('rect', { x: 30, y: 56, width: 44, height: 24, rx: 12 }));
  return group;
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
  if (fill) group.style.fill = fill;
  if (resolved === 'flower') PETALS.forEach(([cx, cy, r]) => group.appendChild(node('circle', { cx, cy, r })));
  else if (resolved === 'wave') group.appendChild(node('path', { d: WAVE_D }));
  else if (resolved === 'squircle') {
    group.appendChild(node('rect', {
      x: 12, y: 12, width: 76, height: 76, rx: 28, transform: 'rotate(14 50 50)',
    }));
  } else if (resolved === 'cloud') group.appendChild(cloudGroup());
  else {
    group.appendChild(node('rect', { x: 18, y: 18, width: 64, height: 64, rx: 18 }));
    group.appendChild(node('rect', { x: 18, y: 18, width: 64, height: 64, rx: 18, transform: 'rotate(45 50 50)' }));
  }
  svg.appendChild(group);
}

/**
 * Wrap one 24-unit glyph in the flower.
 *
 * `paths` stays the caller's own artwork (the poster has one picture per
 * action); only the surround and its colours come from here.
 */
export function iconBadge(name, paths, size, filled = false, strokeWidth = 2.3, state = null, shape = null) {
  const resolved = iconBadgeState(name, state);
  // Danger takes the tilted squircle whatever the section asked for: a stop is
  // never the same silhouette as the thing it stops.
  const silhouette = resolved === 'danger' ? 'squircle' : (shape || 'flower');
  const svg = node('svg', {
    viewBox: '0 0 100 100',
    width: Math.round(size * 1.35),
    height: Math.round(size * 1.35),
    class: `b-icon-badge${resolved === 'default' ? '' : ` ${STATE_CLASS[resolved]}`}`,
    'aria-hidden': 'true',
    'data-icon': name,
    'data-badge-state': resolved,
    'data-badge-shape': BADGE_SHAPES.includes(silhouette) ? silhouette : 'flower',
  });
  svg.style.flexShrink = '0';
  appendBadgeShape(svg, silhouette);

  // 24 units inside the middle half of the flower, exactly as in the sheet:
  // a 2.3 stroke at that scale is the kit's one icon weight.
  const glyph = node('g', {
    class: 'b-icon-badge__glyph',
    transform: 'translate(25 25) scale(2.0833)',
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
