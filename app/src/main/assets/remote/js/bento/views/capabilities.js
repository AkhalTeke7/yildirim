/**
 * Every endpoint — NOT in the kit, so it is composed from the registry in the
 * kit's own language: a violet summary hero, one tile per feature, flower runes
 * and method/path rows. Nothing here is a table copied from the classic page.
 */

import { getFeatures } from '../data.js';
import {
  chip, el, flower, hint, label, tile, titleRow,
} from '../kit.js';

const TONES = ['violet', 'teal', 'navy', 'plum', 'lime', 'ink'];

export default async function capabilitiesView(ctx) {
  const features = await getFeatures();
  const operations = features.reduce((sum, feature) => sum + (feature.operations?.length || 0), 0);
  return el('div', { class: 'b-stack' },
    ctx.routeId !== 'capabilities'
      ? tile({ wide: true, pad: 'lg' }, label('Unknown destination'),
          hint('That page is not in this UI yet. The phone\'s own endpoint registry is below.'))
      : null,
    titleRow('Every endpoint'),
    hint('Generated on the phone from RemoteFeatures.kt. Every row is a live endpoint, not documentation.'),
    tile({ tone: 'violet', wide: true, art: 'ab', pad: 'lg' },
      label('Registry'),
      el('span', { class: 'b-tile__value b-tile__value--xl', text: String(operations) }),
      hint(`${features.length} feature groups · served by GET /api/features`)),
    ...features.map((feature, index) => tile({
      tone: index === 0 ? 'violet' : '', wide: true, art: index % 2 ? 'bc' : 'ab', pad: 'lg',
    },
      el('div', { class: 'b-row', style: { gap: '12px' } },
        flower({ glyph: feature.rune || '𐰀', color: 'var(--accent)', size: 46, glyphColor: 'var(--on-accent)' }),
        el('div', { class: 'b-grow' },
          el('span', { class: 'b-tile__value b-tile__value--md', text: feature.title || feature.id }),
          hint(feature.summary || `${feature.operations?.length || 0} operations`)),
        chip(String(feature.operations?.length || 0), { sm: true, active: true })),
      el('div', { class: 'b-stack b-stack--tight', style: { marginTop: '16px' } },
        ...(feature.operations || []).slice(0, 6).map((op) => el('div', { class: 'b-kv' },
          el('div', { class: 'b-row', style: { gap: '8px' } },
            chip(op.method || 'GET', { sm: true, outline: (op.method === 'POST' || op.method === 'PUT') }),
            el('span', { text: op.title || op.id })),
          el('span', { class: 'b-kv__v', text: op.path || '' })))))),
    hint('The classic dashboard builds its navigation from the same registry. Bento draws it as tiles.'));
}
