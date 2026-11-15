/** Every endpoint — generated from the phone's /api/features registry, as Classic is. */
import { getFeatures } from '../actions.js';
import { chip, el, flower, hint, mono, tile, titleRow } from '../kit.js';

const TONES = ['violet', 'teal', 'navy', 'plum'];

export default async function capabilitiesView(ctx) {
  const payload = await getFeatures();
  const features = payload.features || [];
  const operations = features.flatMap((feature) => (feature.capabilities || [])
    .flatMap((capability) => (capability.operations || []).map((op) => ({ ...op, feature: feature.title || feature.id }))));
  return el('div', { class: 'b-stack' },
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
            mono(op.method || 'GET'), mono(op.path || ''), hint(op.title || op.id || ''))));
      })));
}
