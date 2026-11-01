/**
 * Market sessions — the trading day as the phone computes it.
 *
 * The four floors keep their own hours, so nothing here is a fixed UTC offset:
 * `GET /api/sessions` returns each city's window already converted into the
 * phone's timezone, with the London/New York overlap and the countdown to the next
 * open or close. The page re-reads it once a minute — the windows are the phone's,
 * only the clock moves.
 */

import { api } from '../api.js';
import { el, mono, pill, render, sectionLabel, state } from '../ui.js';

const REFRESH_MS = 30_000;

/**
 * The palette slot each floor is painted with. Written as whole class names so the
 * stylesheet's own checker can see them, and so a new tone is one line here.
 */
const TONES = {
  muted: { dot: 'session-dot--muted', bar: 'session-bar session-bar--muted' },
  red: { dot: 'session-dot--red', bar: 'session-bar session-bar--red' },
  up: { dot: 'session-dot--up', bar: 'session-bar session-bar--up' },
  bone: { dot: 'session-dot--bone', bar: 'session-bar session-bar--bone' },
};

const toneOf = (tone) => TONES[tone] || TONES.muted;

export default async function sessionsView(ctx, container, feature) {
  const off = [];
  const page = el('div', { class: 'sessions-page' });
  let timer = 0;

  render(container, header(feature), page);

  async function load({ quiet = false } = {}) {
    if (!quiet) render(page, state({ title: 'Reading the trading day', spin: true }));
    try {
      const view = await api.get('/api/sessions');
      paint(view);
    } catch (error) {
      render(page, state({ title: 'Could not read the trading day', text: error.message, tone: 'error' }));
    }
  }

  function paint(view) {
    const nowMinute = minuteOf(view.clock);
    render(page,
      el('div', { class: 'sessions-layout' },
        el('div', { class: 'sessions-hero' },
          sectionLabel('', 'Market sessions'),
          el('h1', { class: 'sessions-title', text: 'Trading hours' }),
          mono(`All times in ${view.zone} · ${view.utcOffset}`),
          el('div', { class: 'session-clock-card' },
            el('div', { class: 'session-clock-row' },
              el('span', { class: 'session-clock', text: view.clock }),
              el('span', {
                class: `session-badge${view.overlap.active ? ' session-badge--peak' : ''}`,
              },
              el('span', { class: 'session-badge__dot' }),
              el('span', { class: 'session-badge__text', text: view.overlap.label }))),
            el('p', { class: 'session-clock-note', text: view.overlap.note }))),
        el('div', { class: 'session-map-card' },
          el('div', { class: 'session-map-head' },
            mono('24-hour view'),
            el('div', { class: 'session-legend' },
              el('span', { class: 'session-legend__swatch' }),
              el('span', { class: 'session-legend__text', text: 'London + New York overlap' }))),
          map(view, nowMinute),
          el('div', { class: 'session-cards' }, view.sessions.map(card)))),
      el('p', { class: 'sessions-note', text: view.note }));
  }

  /**
   * One track per floor. The overlap band and the "now" rule are drawn inside every
   * track rather than once over the map, so they share the bars' own scale and stay
   * continuous through the gaps between rows.
   */
  function map(view, nowMinute) {
    return el('div', { class: 'session-map' },
      view.sessions.map((session, index) => el('div', { class: 'session-map__row' },
        el('span', { class: `session-map__name${session.open ? ' is-open' : ''}`, text: session.city }),
        el('span', { class: 'session-map__track' },
          view.overlap.segments.map((segment) => el('span', {
            class: 'session-overlap',
            style: {
              left: percent(segment.start, 1440),
              width: percent(segment.end - segment.start, 1440),
            },
          })),
          el('span', {
            class: `session-now${index === 0 ? ' session-now--first' : ''}`,
            style: { left: percent(nowMinute, 1440) },
          }),
          session.segments.map((segment) => el('span', {
            class: `${toneOf(session.tone).bar}${session.open ? '' : ' is-closed'}`,
            style: {
              left: percent(segment.start, 1440),
              width: percent(segment.end - segment.start, 1440),
            },
            title: `${session.city} ${session.opensAt} – ${session.closesAt}`,
          }))))),
      el('div', { class: 'session-map__hours' },
        ['00:00', '03:00', '06:00', '09:00', '12:00', '15:00', '18:00', '21:00', '24:00']
          .map((label) => el('span', { text: label }))));
  }

  function card(session) {
    return el('article', { class: `session-card${session.open ? ' is-open' : ''}` },
      el('div', { class: 'session-card__head' },
        el('span', { class: `session-dot ${toneOf(session.tone).dot}` }),
        el('h2', { class: 'session-card__city', text: session.city })),
      mono(`${session.opensAt} – ${session.closesAt}`, 'muted'),
      el('div', { class: 'session-card__foot' },
        el('span', {
          class: `session-state${session.open ? ' is-open' : ''}`,
          text: session.open ? 'OPEN' : 'CLOSED',
        })),
      mono(session.hint, 'muted'));
  }

  function minuteOf(clock) {
    const [hours, minutes] = String(clock || '00:00').split(':').map((part) => Number(part) || 0);
    return Math.max(0, Math.min(1439, hours * 60 + minutes));
  }

  function percent(part, whole) {
    return `${(Math.max(0, Math.min(whole, part)) / whole) * 100}%`;
  }

  await load();
  timer = window.setInterval(() => load({ quiet: true }), REFRESH_MS);
  off.push(() => window.clearInterval(timer));

  return () => off.forEach((dispose) => dispose());
}

function header(feature) {
  return el('div', { class: 'stack', style: { gap: '4px' } },
    sectionLabel(feature.rune || '𐰖', feature.title || 'Sessions'),
    el('div', { class: 'row row--wrap' },
      el('span', { class: 'hint grow', text: feature.summary || '' }),
      pill(`mirrors ${feature.screen || 'SessionsScreen'}`)));
}
