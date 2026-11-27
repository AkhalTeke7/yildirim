/** The joined status/direction badge used on both a dossier and its journal card. */
import { el, icon } from './kit.js';

export function journalResultDirection(result, direction) {
  const side = String(direction || '').toLowerCase();
  const glyph = side === 'short' ? 'trendDown' : side === 'long' ? 'trendUp' : null;
  if (!glyph) return null;
  const status = String(result || '');
  const badge = status.startsWith('ANAL') ? 'ANAL' : status.slice(0, 4);
  return el('span', { class: `b-journal-card__result-direction b-journal-card--${status.toLowerCase()}` },
    el('span', { class: 'b-journal-card__result-half', text: badge }),
    el('span', { class: `b-journal-card__direction-half is-${side}` },
      icon(glyph, 14, { bare: true }), el('span', { text: side.toUpperCase() })));
}
