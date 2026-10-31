/**
 * News — the weekly economic calendar.
 *
 * Same request the News screen makes: one Monday-to-Monday window, the app's own
 * country list, `minImportance=-1` with the documented fallback to `0` if the feed
 * rejects that level. Filtering by importance happens here, on the rows that came
 * back, exactly like the phone's chips do.
 */

import { api, query } from '../api.js';
import {
  button, card, el, field, mono, pill, render, sectionLabel, state, toast,
} from '../ui.js';

/** The app's own importance buckets (`ImpFilter`), with the same boundaries. */
const IMPORTANCE = [
  { id: 'ALL', label: 'All', matches: () => true },
  { id: 'MEDIUM_PLUS', label: 'Medium+', matches: (value) => value >= 0 },
  { id: 'HIGH', label: 'High', matches: (value) => value >= 1 },
  { id: 'MEDIUM', label: 'Medium', matches: (value) => value === 0 },
  { id: 'LOW', label: 'Low', matches: (value) => value < 0 },
];

const weekCache = new Map(); // Real successful responses only; bounded for this browser session.

export default async function newsView(ctx, container, feature, params) {
  const listRoot = el('div', { class: 'stack news-days' });
  let timeZone = Intl.DateTimeFormat().resolvedOptions().timeZone;
  let dayStarts = [];
  let serverNow = 0;
  const filterRow = el('div', { class: 'row row--wrap' });
  const weekRow = el('div', { class: 'row row--wrap' });

  let events = [];
  let countries = [];
  // Let the phone choose the same default week as NewsScreen (next week on weekends).
  let week = params?.week == null ? null : Number(params.week);
  let defaultWeek = null;
  let importance = 'MEDIUM_PLUS';
  let countryFilter = '';
  let request = null;
  let generation = 0;
  let disposed = false;
  let phase = 'idle';
  let failure = null;

  const workspace = el('div', { class: 'news-workspace stack' },
    sectionLabel('𐱅', 'Weekly Events'),
    card({ title: '01 // Week', rune: '𐰉' }, weekRow, filterRow), listRoot);
  render(container, workspace);

  async function load(forceRefresh = false) {
    request?.abort();
    const version = ++generation;
    const controller = new AbortController();
    request = controller;
    const timeout = window.setTimeout(() => controller.abort(), 65000);
    phase = 'loading';
    failure = null;
    events = [];
    renderWeek({});
    renderFilters();
    render(listRoot, state({ title: 'Loading the calendar', text: 'The phone is requesting the calendar feed. This request is limited to 65 seconds.', spin: true }));
    try {
      const payload = await api.get(`/api/news/events${query({ week, refresh: forceRefresh === true ? 1 : null })}`, { signal: controller.signal });
      if (disposed || version !== generation) return;
      if (Number.isInteger(payload.defaultWeekOffset)) defaultWeek = payload.defaultWeekOffset;
      week = Number.isInteger(payload.weekOffset) ? payload.weekOffset : (week ?? 0);
      timeZone = payload.timeZone || timeZone;
      dayStarts = payload.days || [];
      serverNow = payload.serverTime || Date.now();
      weekCache.set(week, payload);
      if (weekCache.size > 17) weekCache.delete(weekCache.keys().next().value);
      events = payload.events || [];
      phase = 'ready';
      failure = payload.stale ? savedNotice('Showing saved calendar events', 'Saved copy · refresh to request the latest updates.') : null;
      renderWeek(payload);
      renderFilters();
      renderList();
    } catch (error) {
      if (disposed || version !== generation) return;
      phase = 'failed';
      const cached = weekCache.get(week);
      events = cached?.events || [];
      failure = cached ? savedNotice('Showing the last successful calendar', 'Refresh unavailable · showing the saved copy for this week.') : state({
        title: 'The calendar did not answer',
        text: controller.signal.aborted ? 'Request timed out. Check the phone’s internet connection and retry.' : error.message,
        tone: 'error', action: button('Try again', { icon: 'refresh', onClick: () => load(true) }),
      });
      if (cached) { timeZone = cached.timeZone || timeZone; dayStarts = cached.days || []; serverNow = cached.serverTime || Date.now(); }
      if (cached) { renderWeek(cached); renderList(); } else render(listRoot, failure);

    } finally {
      window.clearTimeout(timeout);
    }
  }

  function renderWeek(payload) {
    render(weekRow,
      button('Previous', { variant: 'quiet', icon: 'chevron', onClick: () => move(-1) }),
      mono(week == null || week === 0 ? 'this week' : `${week > 0 ? '+' : ''}${week} week(s)`),
      button('Next', { variant: 'quiet', icon: 'chevron', onClick: () => move(1) }),
      button('Today', { variant: 'ghost', onClick: () => { week = null; load(); }, disabled: week == null || week === defaultWeek }));
    if (payload.from == null) return;
    const from = dateLabel(payload.from, { month: 'short', day: 'numeric' });
    const to = dateLabel(payload.to - 1, { month: 'short', day: 'numeric', year: 'numeric' });
    weekRow.prepend(el('div', { class: 'news-week-title' }, el('h1', { text: `${from} – ${to}` }), mono(`${payload.count} events · times in ${timeZone}`)));
  }

  function move(step) {
    const next = (week ?? 0) + step;
    if (next < -8 || next > 8) {
      toast('The calendar endpoint serves eight weeks either side', { tone: 'error' });
      return;
    }
    week = next;
    load();
  }

  function renderFilters() {
    const importanceSelect = field({
      label: 'Importance', value: importance,
      options: IMPORTANCE.map((level) => [level.id, `${level.label} · ${countryEvents().filter((event) => level.matches(event.importance)).length}`]),
      onChange: (value) => { importance = value; renderList(); },
    });
    importanceSelect.classList.add('news-importance-filter');
    render(filterRow, importanceSelect, countrySelect());
  }

  function countrySelect() {
    const select = field({
      label: 'Country', value: countryFilter,
      options: [['', 'All countries'], ...countries.map((country) => [country, country])],
      onChange: (value) => { countryFilter = value; renderFilters(); renderList(); },
    });
    select.classList.add('news-country');
    return select;
  }

  function countryEvents() {
    const allowed = new Set(calendarDays().map((day) => day.key));
    return events.filter((event) =>
      (!dayStarts.length || allowed.has(dayKey(event.time))) &&
      (!countryFilter || event.country === countryFilter));
  }

  function visible() {
    const level = IMPORTANCE.find((entry) => entry.id === importance) || IMPORTANCE[0];
    return countryEvents().filter((event) => level.matches(event.importance));
  }

  function renderList() {
    if (phase === 'loading' || phase === 'idle') return;
    if (phase === 'failed' && !events.length) { render(listRoot, failure); return; }
    const rows = visible();
    const subtitle = weekRow.querySelector('.news-week-title .mono');
    if (subtitle) subtitle.textContent = `${rows.length} events · times in ${timeZone}${failure ? ' · saved copy' : ''}`;
    if (!rows.length && !dayStarts.length) {
      render(listRoot, state({
        title: events.length ? 'No events match this filter' : 'The feed returned no events for this week',
        text: events.length ? 'Try another importance or country filter.' : 'Try the previous week or refresh. No events were supplied by the phone for this date range.',
        action: button('Refresh calendar', { icon: 'refresh', onClick: () => load(true) }),
      }));
      if (failure) listRoot.prepend(failure);
      return;
    }
    const grouped = new Map();
    for (const event of rows) {
      const key = dayKey(event.time);
      if (!grouped.has(key)) grouped.set(key, []);
      grouped.get(key).push(event);
    }
    const today = dayKey(serverNow || Date.now());
    const days = dayStarts.length ? calendarDays()
      : [...grouped].map(([key, entries]) => ({ time: entries[0].time, key }));
    render(listRoot, days.map((day, index) => {
      const entries = (grouped.get(day.key) || []).sort((a, b) => a.time - b.time);
      return el('section', { class: 'news-day' },
        el('div', { class: 'news-day__tag' }, mono(`${String(index + 2).padStart(2, '0')} // ${dateLabel(day.time, { weekday: 'short' })}`), el('span', { text: '𐰇', 'aria-hidden': 'true' })),
        el('div', { class: 'news-day__heading' }, el('h2', { text: dateLabel(day.time, { weekday: 'long', month: 'short', day: 'numeric' }) }), day.key === today ? pill('Today') : null),
        entries.length ? entries.map(eventCard) : mono('No events match the selected filters.'));
    }));
    if (failure) listRoot.prepend(failure);
  }

  function calendarDays() {
    const days = dayStarts.map((time) => ({ time, key: dayKey(time) }));
    if (week !== 0) return days;
    const today = dayKey(serverNow || Date.now());
    const upcoming = days.filter((day) => day.key >= today);
    return upcoming.length ? upcoming : days.slice(-1);
  }

  function dateLabel(time, options) {
    return new Date(time).toLocaleString('en-US', { timeZone, ...options });
  }

  function dayKey(time) {
    const parts = new Intl.DateTimeFormat('en-US', { timeZone, year: 'numeric', month: '2-digit', day: '2-digit' }).formatToParts(new Date(time));
    const part = (type) => parts.find((entry) => entry.type === type)?.value;
    return `${part('year')}-${part('month')}-${part('day')}`;
  }

  function eventCard(event) {
    const actual = String(event.actual ?? '').trim();
    const released = event.time <= (serverNow || Date.now()) && actual && !['-', '—', 'n/a', 'null'].includes(actual.toLowerCase());
    const utc4 = new Date(Number(event.time) - 4 * 3600000).toISOString().slice(11, 16);
    const stats = ['actual', 'forecast', 'previous'];
    return el('article', { class: `news-event${released ? ' news-event--released' : ''}` },
      el('div', { class: 'news-event__meta' }, importanceDot(event.importance),
        el('div', { class: 'news-event__clock' }, mono(dateLabel(event.time, { hour: '2-digit', minute: '2-digit', hour12: false }), 'bone'), mono(`${utc4} UTC-4`)),
        el('span', { class: 'grow' }), mono(event.country || '—', 'bone')),
      el('div', { class: 'news-event__title' }, released ? pill('Released') : null,
        el('span', { text: event.title }), event.period ? el('em', { text: event.period }) : null),
      stats.some((key) => String(event[key] ?? '').trim()) ? el('div', { class: 'news-event__values' }, stats.map((key) =>
        el('div', {}, mono(key), el('span', { class: 'news-event__value', text: eventValue(event[key], event.unit) })))) : null);
  }

  function eventValue(raw, unit) {
    const text = String(raw ?? '').trim();
    if (!text || text.toLowerCase() === 'null') return '—';
    const number = Number(text.replaceAll(',', '').replace('−', '-'));
    return Number.isFinite(number) ? number.toLocaleString('en-US', { maximumFractionDigits: 3 }) + (unit?.trim().length <= 3 ? unit.trim() : '') : text;
  }

  function savedNotice(title, text) {
    return el('div', { class: 'news-notice', role: 'status' },
      el('div', {}, mono(title, 'bone'), el('span', { text })),
      button('Refresh calendar', { variant: 'ghost', icon: 'refresh', onClick: () => load(true) }));
  }

  /** The same three-level dot the calendar rows carry on the phone. */
  function importanceDot(level) {
    const label = level >= 1 ? 'High importance' : level === 0 ? 'Medium importance' : 'Low importance';
    return el('span', { class: 'news-importance', role: 'img', 'aria-label': label, title: label,
      style: { background: level >= 1 ? 'var(--red)' : level === 0 ? 'var(--muted)' : 'var(--line-strong)' },
    });
  }

  // Country metadata must not prevent a successfully fetched calendar from rendering.
  api.get('/api/news/countries').then((payload) => {
    if (disposed) return;
    countries = payload.countries || [];
    renderFilters();
  }).catch(() => {});
  load();
  return () => { disposed = true; generation++; request?.abort(); };
}
