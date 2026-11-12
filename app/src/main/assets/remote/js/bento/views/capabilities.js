/** Every endpoint — generated from the phone's /api/features registry, as Classic is. */
import { getFeatures } from '../actions.js';
import { chip, el, hint, label, mono, tile, titleRow } from '../kit.js';

export default async function capabilitiesView(ctx) {
  const payload = await getFeatures();
  const features = payload.features || [];
  const operations = features.flatMap((feature) => (feature.capabilities || [])
    .flatMap((capability) => (capability.operations || []).map((op) => ({ ...op, feature: feature.title || feature.id }))));
  return el('div', { class: 'b-stack' },
    titleRow('Every endpoint'),
    hint(`${features.length} feature groups · ${operations.length} live operations · served by GET /api/features`),
    ...features.map((feature, index) => tile({ tone: ['violet', 'teal', 'navy', 'plum'][index % 4], wide: true, art: 'ab', pad: 'lg' },
      el('div', { class: 'b-row b-row--between' },
        el('strong', { class: 'b-tile__value b-tile__value--md', text: feature.title || feature.id }),
        chip(String((feature.capabilities || []).reduce((sum, c) => sum + (c.operations || []).length, 0)), { sm: true, active: true })),
      hint(feature.summary || ''),
      ...(feature.capabilities || []).flatMap((capability) => (capability.operations || []).map((op) => el('div', { class: 'b-row b-row--wrap' },
        mono(op.method || 'GET'), mono(op.path || ''), hint(op.title || op.id || '')))))));
}
