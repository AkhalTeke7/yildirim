/** Every endpoint — generated from the phone's /api/features registry, as Classic is. */
import { getFeatures } from '../actions.js';
import { chip, el, flower, hint, mono, tile, titleRow } from '../kit.js';

const TONES = ['violet', 'teal', 'navy', 'plum', 'rust', 'slate', 'olive', 'rose'];

// Runes often fall back to a different font, whose baseline can sit visibly
// below the flower's centre. Measure the actual ink after fonts load rather
// than shifting every badge (or assuming one font's metrics for all runes).
export function centerCapabilityMark(svg, context) {
  const text = svg.querySelector('text');
  if (!text || !context) return;
  const size = Number(text.getAttribute('font-size')) || 32;
  context.font = `700 ${size}px ${text.getAttribute('font-family') || 'sans-serif'}`;
  const m = context.measureText(text.textContent || '');
  if (![m.width, m.actualBoundingBoxLeft, m.actualBoundingBoxRight, m.actualBoundingBoxAscent, m.actualBoundingBoxDescent].every(Number.isFinite) ||
      m.actualBoundingBoxAscent + m.actualBoundingBoxDescent <= 0) return;
  text.setAttribute('dominant-baseline', 'alphabetic');
  text.setAttribute('x', String(50 + (m.width + m.actualBoundingBoxLeft - m.actualBoundingBoxRight) / 2));
  text.setAttribute('y', String(50 + (m.actualBoundingBoxAscent - m.actualBoundingBoxDescent) / 2));
}

export default async function capabilitiesView(ctx) {
  const payload = await getFeatures();
  const features = payload.features || [];
  const operations = features.flatMap((feature) => (feature.capabilities || [])
    .flatMap((capability) => (capability.operations || []).map((op) => ({ ...op, feature: feature.title || feature.id }))));
  const page = el('div', { class: 'b-stack' },
    titleRow('Every endpoint'),
    hint(`${features.length} feature groups · ${operations.length} live operations · served by GET /api/features`),
    // One column-flowing board rather than a row-aligned grid: a tile is as tall
    // as its endpoints, so a short group no longer leaves a page-coloured hole
    // under it while the longest tile in the row sets the height.
    el('div', { class: 'b-capabilities' },
      ...features.map((feature, index) => {
        const ops = (feature.capabilities || [])
          .flatMap((capability) => (capability.operations || []).map((op) => ({ ...op, capability })));
        return tile({ tone: TONES[index % TONES.length], art: 'ab', pad: 'lg', class: 'b-capability' },
          // The group wears its letter mark at 54 px — the largest mark on the
          // page, because it is the only thing naming the group before the rows.
          el('div', { class: 'b-capability__head' },
            flower({ glyph: feature.rune || String(feature.id || '·').slice(0, 1).toUpperCase(),
              size: 54, color: 'var(--accent)', glyphColor: 'var(--on-accent)' }),
            el('div', { class: 'b-capability__title' },
              el('strong', { class: 'b-tile__value b-tile__value--md', text: feature.title || feature.id }),
              hint(feature.summary || '')),
            chip(String(ops.length), { sm: true, active: true })),
          ...ops.map((op) => el('div', { class: 'b-row b-row--wrap b-capability__op' },
            mono(op.method || 'GET'), mono(op.path || '', 'b-capability__path'), hint(op.title || op.id || ''))));
      })));
  // Wait until the page is mounted and webfonts have settled; the fallback font
  // used for runes can have very different ascent and descent from Latin text.
  const center = () => {
    if (!page.isConnected) return;
    const context = document.createElement('canvas').getContext('2d');
    page.querySelectorAll('.b-capability__head > .b-flower').forEach((mark) => centerCapabilityMark(mark, context));
  };
  const schedule = () => requestAnimationFrame(center);
  schedule();
  document.fonts?.ready?.then(schedule);
  return page;
}
