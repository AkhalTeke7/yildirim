/** Decorative badge shapes and the ten distinct 24-unit glyphs from the
 * supplied Bento dossier design. The marks are not data or interactive. */
import { el, icon, svgEl } from './kit.js';

import { appendBadgeShape } from './icon-badge.js';

/**
 * The dossier's eight cells, each with its own backing silhouette — the one
 * place in the app where the shape is part of the meaning. The geometry now
 * comes from the shared badge set (`icon-badge.js`) instead of a second copy
 * that could drift: the artifact's scallop is the kit's `wave`, its rosette is
 * the `diamond`.
 */
const BADGES = {
  date: ['wave', 'dossierDate'], time: ['squircle', 'dossierTime'],
  entry: ['flower', 'dossierEntry'], stop: ['squircle', 'dossierStop'],
  target: ['wave', 'dossierTarget'], risk: ['flower', 'dossierRisk'],
  strategy: ['cloud', 'dossierStrategy'], tags: ['diamond', 'dossierTag'],
  chart: ['squircle', 'dossierChart'], notes: ['wave', 'dossierNote'],
};

export function dossierBadge(kind, size = 46) {
  const [shape, glyph] = BADGES[kind] || BADGES.date;
  const frame = svgEl('svg', { viewBox: '0 0 100 100', class: 'b-dossier-badge__shape' });
  appendBadgeShape(frame, shape, 'currentColor');
  return el('span', { class: `b-dossier-badge b-dossier-badge--${kind}`,
    dataset: { shape, glyph }, 'aria-hidden': 'true', style: { width: `${size}px`, height: `${size}px` } },
    frame,
    icon(glyph, Math.round(size * .48), { bare: true }));
}

/** Low-contrast ornaments, modelled on the design's eight different cells. */
export function dossierMotif(kind) {
  const line = (d, extra = {}) => svgEl('path', { d, fill: 'none', stroke: 'currentColor',
    'stroke-width': 3, 'stroke-linecap': 'round', 'stroke-linejoin': 'round', ...extra });
  const circle = (cx, cy, r, extra = {}) => svgEl('circle', { cx, cy, r, ...extra });
  const outline = { fill: 'none', stroke: 'currentColor', 'stroke-width': 3 };
  const shapes = {
    date: Array.from({ length: 21 }, (_, i) => circle(12 + (i % 7) * 20, 14 + Math.floor(i / 7) * 20, 3.5, { fill: 'currentColor' })),
    time: [circle(100, 48, 39, outline), line('M100 22v26l18 11', { 'stroke-width': 4 })],
    entry: [line('M0 55H140', { 'stroke-dasharray': '6 5' }), circle(105, 55, 11, outline),
      circle(105, 55, 4, { fill: 'currentColor' }), line('M60 24v16m-8-8 8 8 8-8')],
    stop: [line('M8 24h125', { 'stroke-dasharray': '7 5' }), line('M105 35v35m-12-12 12 12 12-12')],
    target: [circle(105, 60, 40, outline), circle(105, 60, 26, outline), circle(105, 60, 11, { fill: 'currentColor' })],
    risk: [line('M15 76A55 55 0 0 1 125 76', { 'stroke-width': 12, opacity: '.5' }),
      line('M15 76A55 55 0 0 1 97.5 28.369', { 'stroke-width': 12 }),
      line('M70 76 91 39.627', { 'stroke-width': 3 }), circle(70, 76, 6, { fill: 'currentColor' })],
    strategy: [line('M10 75C40 75 40 26 75 26S110 18 132 18', { 'stroke-dasharray': '2 7' }),
      circle(10, 75, 5, { fill: 'currentColor' }), circle(75, 26, 5, { fill: 'currentColor' }),
      circle(132, 18, 7, { fill: 'var(--accent)' })],
    tags: [svgEl('g', { transform: 'rotate(-10 70 45)', ...outline },
      svgEl('rect', { x: 25, y: 8, width: 100, height: 22, rx: 11 }),
      svgEl('rect', { x: 43, y: 36, width: 82, height: 22, rx: 11 }),
      svgEl('rect', { x: 15, y: 64, width: 70, height: 22, rx: 11 }))],
  };
  return el('div', { class: `b-dossier-motif b-dossier-motif--${kind}`, 'aria-hidden': 'true' },
    svgEl('svg', { viewBox: '0 0 140 90' }, ...(shapes[kind] || [])));
}
