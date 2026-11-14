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

/** A flower silhouette in the caller's 100-unit box. Decorative, not semantic. */
export function appendBadgeShape(svg) {
  const group = node('g', { class: 'b-icon-badge__shape', 'aria-hidden': 'true' });
  PETALS.forEach(([cx, cy, r]) => group.appendChild(node('circle', { cx, cy, r })));
  svg.appendChild(group);
}

/**
 * Wrap one 24-unit glyph in the flower.
 *
 * `paths` stays the caller's own artwork (the poster has one picture per
 * action); only the surround and its colours come from here.
 */
export function iconBadge(name, paths, size, filled = false, strokeWidth = 2.3, state = null) {
  const resolved = iconBadgeState(name, state);
  const svg = node('svg', {
    viewBox: '0 0 100 100',
    width: Math.round(size * 1.35),
    height: Math.round(size * 1.35),
    class: `b-icon-badge${resolved === 'default' ? '' : ` ${STATE_CLASS[resolved]}`}`,
    'aria-hidden': 'true',
    'data-icon': name,
    'data-badge-state': resolved,
  });
  svg.style.flexShrink = '0';
  appendBadgeShape(svg);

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
