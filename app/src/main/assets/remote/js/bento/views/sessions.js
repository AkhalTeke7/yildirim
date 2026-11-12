/** Sessions — the phone's `/api/sessions` clock in Bento tiles. */
import { getSessions } from '../actions.js';
import { el, hint, label, mono, radialClock, tile, titleRow } from '../kit.js';

export default async function sessionsView(ctx) {
  const view = await getSessions();
  const sessions = view.sessions || [];
  const tones = ['navy', 'plum', 'teal', 'ink'];
  return el('div', { class: 'b-stack' },
    titleRow('Market sessions'),
    hint(`${view.zone || 'Local time'} · ${view.utcOffset || ''} · ${view.date || ''}`),
    tile({ tone: 'violet', wide: true, art: 'ab', pad: 'lg' },
      label('Now'), el('span', { class: 'b-tile__value', text: view.clock || '—' }),
      radialClock(sessions, view.clock || '00:00'),
      hint(view.note || 'Hours follow each city’s daylight-saving shift.')),
    view.overlap ? tile({ tone: 'teal', wide: true, pad: 'lg' },
      label(view.overlap.label || 'Overlap'), mono(view.overlap.times || ''),
      hint(view.overlap.active ? 'Open now' : 'Closed')) : null,
    ...(sessions.length ? sessions.map((session, index) => tile({ tone: tones[index % tones.length], wide: true, art: 'bc', pad: 'lg' },
      el('div', { class: 'b-row b-row--between' },
        el('strong', { class: 'b-tile__value b-tile__value--md', text: session.city || session.name || 'Session' }),
        mono(session.open ? 'OPEN' : 'CLOSED')),
      hint(`${session.opensAt || ''} – ${session.closesAt || ''} · ${session.hint || ''}`))) : [tile({ wide: true, pad: 'lg' }, label('No sessions reported'))]));
}
