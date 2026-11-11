/**
 * Trading hours — kit 16. The 24-hour radial clock is drawn from the session
 * arcs, so a theme or a different timezone changes the drawing, not a PNG.
 */

import { getSessions, SAMPLE } from '../data.js';
import {
  chip, circleBtn, el, hint, label, radialClock, render, tile, titleRow, clockNow,
} from '../kit.js';

export default async function sessionsView(ctx) {
  const view = await getSessions();
  const page = el('div', { class: 'b-stack' });
  const sessions = view.sessions?.length ? view.sessions : SAMPLE.sessions.sessions;
  const clock = view.clock || clockNow();
  const open = sessions.find((entry) => entry.open) || sessions[2];
  const overlap = view.overlap || SAMPLE.sessions.overlap;

  const nowValue = el('span', { class: 'b-tile__value b-tile__value--xl', text: clock });
  const timer = window.setInterval(() => { nowValue.textContent = clockNow(); }, 30000);

  render(page,
    titleRow('Trading hours'),
    hint(`All times in ${view.zone || 'Asia/Tehran'} · ${view.utcOffset || 'UTC+3:30'}`),
    el('div', { class: 'b-grid' },
      tile({ tone: 'lime', art: 'abc', pad: 'lg' },
        label('Now'), nowValue, hint(view.date || 'Tuesday, 10 November')),
      tile({ tone: 'violet', art: 'b', pad: 'lg' },
        chip(`● ${String(open?.city || 'London').toUpperCase()} OPEN`, { active: true, sm: true }),
        el('span', { class: 'b-tile__value b-tile__value--md', text: overlap.label || 'NY overlap' }),
        hint(overlap.times || '16:30 – 20:30'))),
    tile({ tone: 'violet', wide: true, art: 'ab', pad: 'lg' },
      el('div', { style: { maxWidth: '300px', margin: '0 auto' } }, radialClock(sessions, clock))),
    el('div', { class: 'b-grid' },
      ...sessions.map((session) => tile({
        tone: session.tone || 'ink', art: 'bc', pad: 'lg',
      },
        el('div', { class: 'b-row b-row--between' },
          el('strong', { class: 'b-tile__value b-tile__value--md', text: session.city }),
          chip(session.open ? '● Open' : 'Closed', { sm: true, active: session.open })),
        hint(`${session.opensAt || '—'} – ${session.closesAt || '—'}`),
        el('span', { class: 'b-mono', style: { color: 'var(--accent)' }, text: session.hint || '' })))),
    hint(view.note || 'Hours move by 1h when daylight saving changes in each city.'),
    tile({ wide: true, pad: 'lg' },
      label('Overlap'),
      el('span', { class: 'b-tile__value b-tile__value--md', text: overlap.label || 'London / New York' }),
      hint(overlap.active ? 'Both floors are trading — the liquid window.' : 'No overlap right now.')));

  return { node: page, dispose: () => window.clearInterval(timer) };
}
