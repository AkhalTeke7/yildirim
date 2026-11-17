/** Sessions — the phone's `/api/sessions` clock in Bento tiles. */
import { getSessions } from '../actions.js';
import { region, renderWorkspace } from '../desktop.js';
import { el, hint, label, mono, radialClock, tile, titleRow } from '../kit.js';

export default async function sessionsView(ctx) {
  let view = await getSessions();
  let disposed = false, refreshing = false;
  const sessionStyles = {
    syd: { tone: 'navy', color: 'var(--navy)' },
    tokyo: { tone: 'plum', color: 'var(--plum)' }, tyo: { tone: 'plum', color: 'var(--plum)' },
    ldn: { tone: 'teal', color: 'var(--teal)' },
    nyc: { tone: 'rose', color: 'var(--rose)' },
  };
  const sessionStyle = (session, index) => sessionStyles[String(session.id || '').toLowerCase()]
    || [{ tone: 'navy', color: 'var(--navy)' }, { tone: 'plum', color: 'var(--plum)' },
      { tone: 'teal', color: 'var(--teal)' }, { tone: 'rose', color: 'var(--rose)' }][index % 4];
  const page = el('div', { class: 'b-stack' });

  function paint(stale = false) {
    const sessions = view.sessions || [];
    renderWorkspace(page, 'sessions',
      region('heading', titleRow('Market sessions')),
      region('intro', hint(`${view.zone || 'Local time'} · ${view.utcOffset || ''} · ${view.date || ''}`)),
      region('clock', tile({ tone: 'violet', wide: true, art: 'ab', pad: 'lg' },
        label('Now'), el('span', { class: 'b-tile__value', text: view.clock || '—' }),
        radialClock(sessions, view.clock || '00:00'),
        hint(stale ? 'Could not refresh the phone clock; showing the last available reading.'
          : (view.note || 'Hours follow each city’s daylight-saving shift.')))),
      region('overlap', view.overlap ? tile({ tone: 'teal', wide: true, pad: 'lg' },
        label(view.overlap.label || 'Overlap'), mono(view.overlap.times || ''),
        hint(view.overlap.active ? 'Open now' : 'Closed')) : null),
      region('cities', ...(sessions.length ? sessions.map((session, index) => tile({ tone: sessionStyle(session, index).tone, wide: true, art: 'bc', pad: 'lg' },
        el('div', { class: 'b-row b-row--between' },
          el('strong', { class: 'b-tile__value b-tile__value--md', text: session.city || session.name || 'Session' }),
          mono(session.open ? 'OPEN' : 'CLOSED')),
        hint(`${session.opensAt || ''} – ${session.closesAt || ''} · ${session.hint || ''}`))) : [tile({ wide: true, pad: 'lg' }, label('No sessions reported'))])),
      region('hours', el('div', { class: 'b-desktop-only' }, tile({ wide: true, pad: 'lg' },
        label('Trading hours · Today'),
        el('div', { class: 'b-session-hours' }, ...sessions.map((session, index) => {
          // These are the phone's clipped local-day intervals, including tails
          // crossing midnight and DST. Do not recompute them from clock labels.
          const segments = (Array.isArray(session.segments) ? session.segments : [])
            .map(({ start, end }) => [Math.max(0, Number(start)), Math.min(1440, Number(end))])
            .filter(([start, end]) => Number.isFinite(start) && Number.isFinite(end) && end > start);
          return el('div', { class: 'b-session-hours__row' },
            el('span', { text: session.city || session.name }),
            segments.length ? el('div', { class: 'b-session-hours__track', 'aria-label': `${session.opensAt} – ${session.closesAt}` },
              ...segments.map(([from, to]) => el('span', { class: 'b-session-hours__segment', style: {
                left: `${from / 14.4}%`, width: `${(to - from) / 14.4}%`, background: sessionStyle(session, index).color,
              } }))) : hint('No hours reported'));
        }))))));
  }

  paint();
  const timer = window.setInterval(async () => {
    if (disposed || refreshing) return;
    refreshing = true;
    try {
      const latest = await getSessions();
      if (!disposed) { view = latest; paint(); }
    } catch {
      if (!disposed) paint(true);
    } finally { refreshing = false; }
  }, 30_000);
  return { node: page, dispose: () => { disposed = true; window.clearInterval(timer); } };
}
