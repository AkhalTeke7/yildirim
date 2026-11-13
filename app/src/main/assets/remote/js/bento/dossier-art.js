/** Decorative badge shapes and the ten distinct 24-unit glyphs from the
 * supplied Bento dossier design. The marks are not data or interactive. */
import { el, icon, svgEl } from './kit.js';

const SCALLOP = 'M50 3c6 0 9 6 14 8s12-1 16 4 1 11 3 16 8 8 8 14-6 9-8 14 1 12-4 16-11 1-16 3-8 8-14 8-9-6-14-8-12 1-16-4-1-11-3-16-8-8-8-14 6-9 8-14-1-12 4-16 11-1 16-3 8-8 14-8z';
const BADGES = {
  date: ['scallop', 'dossierDate'], time: ['squircle', 'dossierTime'],
  entry: ['flower', 'dossierEntry'], stop: ['squircle', 'dossierStop'],
  target: ['scallop', 'dossierTarget'], risk: ['flower', 'dossierRisk'],
  strategy: ['cloud', 'dossierStrategy'], tags: ['rosette', 'dossierTag'],
  chart: ['squircle', 'dossierChart'], notes: ['scallop', 'dossierNote'],
};

function badgeShape(shape) {
  const rect = (attrs) => svgEl('rect', { fill: 'currentColor', ...attrs });
  const circle = (cx, cy, r) => svgEl('circle', { cx, cy, r, fill: 'currentColor' });
  if (shape === 'scallop') return [svgEl('path', { d: SCALLOP, fill: 'currentColor' })];
  if (shape === 'squircle') return [rect({ x: 12, y: 12, width: 76, height: 76, rx: 28, transform: 'rotate(14 50 50)' })];
  if (shape === 'flower') return [circle(50, 50, 31),
    ...Array.from({ length: 8 }, (_, i) => {
      const a = i * Math.PI / 4;
      return circle(50 + 33 * Math.cos(a), 50 + 33 * Math.sin(a), 16);
    })];
  if (shape === 'cloud') return [circle(30, 58, 22), circle(52, 42, 26), circle(74, 58, 20),
    rect({ x: 30, y: 56, width: 44, height: 24, rx: 12 })];
  return [rect({ x: 18, y: 18, width: 64, height: 64, rx: 18 }),
    rect({ x: 18, y: 18, width: 64, height: 64, rx: 18, transform: 'rotate(45 50 50)' })];
}

export function dossierBadge(kind, size = 46) {
  const [shape, glyph] = BADGES[kind];
  return el('span', { class: `b-dossier-badge b-dossier-badge--${kind}`,
    dataset: { shape, glyph }, 'aria-hidden': 'true', style: { width: `${size}px`, height: `${size}px` } },
    svgEl('svg', { viewBox: '0 0 100 100', class: 'b-dossier-badge__shape' }, ...badgeShape(shape)),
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
      line('M15 76A55 55 0 0 1 58 22', { 'stroke-width': 12 }),
      line('M70 76 95 38', { 'stroke-width': 3 }), circle(70, 76, 6, { fill: 'currentColor' })],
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
