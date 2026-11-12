/** Sessions — the phone's `/api/sessions` clock in Bento tiles. */
import { getSessions } from '../actions.js';
import { region, renderWorkspace } from '../desktop.js';
import { el, hint, label, mono, radialClock, tile, titleRow } from '../kit.js';

export default async function sessionsView(ctx) {
  const view = await getSessions();
  const sessions = view.sessions || [];
  const tones = ['navy', 'plum', 'teal', 'ink'];
  const page = el('div', { class: 'b-stack' });
  renderWorkspace(page, 'sessions',
    region('heading', titleRow('Market sessions')),
    region('intro', hint(`${view.zone || 'Local time'} · ${view.utcOffset || ''} · ${view.date || ''}`)),
    region('clock', tile({ tone: 'violet', wide: true, art: 'ab', pad: 'lg' },
      label('Now'), el('span', { class: 'b-tile__value', text: view.clock || '—' }),
      radialClock(sessions, view.clock || '00:00'),
      hint(view.note || 'Hours follow each city’s daylight-saving shift.'))),
    region('overlap', view.overlap ? tile({ tone: 'teal', wide: true, pad: 'lg' },
      label(view.overlap.label || 'Overlap'), mono(view.overlap.times || ''),
      hint(view.overlap.active ? 'Open now' : 'Closed')) : null),
    region('cities', ...(sessions.length ? sessions.map((session, index) => tile({ tone: tones[index % tones.length], wide: true, art: 'bc', pad: 'lg' },
      el('div', { class: 'b-row b-row--between' },
        el('strong', { class: 'b-tile__value b-tile__value--md', text: session.city || session.name || 'Session' }),
        mono(session.open ? 'OPEN' : 'CLOSED')),
      hint(`${session.opensAt || ''} – ${session.closesAt || ''} · ${session.hint || ''}`))) : [tile({ wide: true, pad: 'lg' }, label('No sessions reported'))])),
    region('hours', el('div', { class: 'b-desktop-only' }, tile({ wide: true, pad: 'lg' },
      label('Trading hours · Today'),
      el('div', { class: 'b-session-hours' }, ...sessions.map((session, index) => {
        const parse = (text) => {
          const match = /^(\d{1,2}):(\d{2})/.exec(String(text || ''));
          return match ? Number(match[1]) * 60 + Number(match[2]) : null;
        };
        const start = parse(session.opensAt), end = parse(session.closesAt);
        const segments = start == null || end == null ? [] : end >= start ? [[start, end]] : [[start, 1440], [0, end]];
        return el('div', { class: 'b-session-hours__row' },
          el('span', { text: session.city || session.name }),
          segments.length ? el('div', { class: 'b-session-hours__track', 'aria-label': `${session.opensAt} – ${session.closesAt}` },
            ...segments.map(([from, to]) => el('span', { class: 'b-session-hours__segment', style: {
              left: `${from / 14.4}%`, width: `${(to - from) / 14.4}%`, background: ['var(--mint)', 'var(--rose)', '#c8b5ff', 'var(--accent)'][index % 4],
            } }))) : hint('Hours unavailable'));
      }))))));
  return page;
}
