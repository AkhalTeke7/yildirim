import { region, renderWorkspace } from '../desktop.js';
/**
 * News — the phone's weekly economic calendar, drawn as Bento tiles.
 *
 * The request, 65-second timeout, week cache, stale-copy notice, importance
 * buckets and `/api/news/countries` filter are the same rules Classic uses.
 * Nothing is designed locally: an empty feed is shown as an empty feed.
 */
import { getNews, getNewsCountries } from '../actions.js';
import {
  btn, chip, el, hint, icon, label, mono, openSheet, render,
  scrollRow, select, tile, titleRow,
} from '../kit.js';

const IMPORTANCE = [
  { id: 'ALL', label: 'All', matches: () => true },
  { id: 'MEDIUM_PLUS', label: 'Medium+', matches: (value) => value >= 0 },
  { id: 'HIGH', label: 'High', matches: (value) => value >= 1 },
  { id: 'MEDIUM', label: 'Medium', matches: (value) => value === 0 },
  { id: 'LOW', label: 'Low', matches: (value) => value < 0 },
];
// A relative offset such as 0 is not a durable key: on Monday it denotes a
// different week. Cache by the phone's actual Monday and only reuse an entry if
// it still matches the requested calendar week in the phone's time zone.
const weekCache = new Map();
const DAY_MS = 86_400_000;
function localDay(time, zone) {
  const parts = new Intl.DateTimeFormat('en-US', { timeZone: zone, year: 'numeric', month: '2-digit', day: '2-digit' })
    .formatToParts(new Date(time));
  const pick = (type) => parts.find((part) => part.type === type)?.value;
  return `${pick('year')}-${pick('month')}-${pick('day')}`;
}
function matchingWeek(entry, following, offset) {
  const zone = entry.timeZone || 'UTC';
  const first = Number(entry.from ?? entry.days?.[0]);
  if (!Number.isFinite(first) || !entry.receivedAt) return false;
  const now = (Number(entry.serverTime) || entry.receivedAt) + Math.max(0, Date.now() - entry.receivedAt);
  const today = Date.parse(`${localDay(now, zone)}T00:00:00Z`);
  const weekday = new Date(today).getUTCDay();
  const wantedOffset = following ? (weekday === 0 || weekday === 6 ? 1 : 0) : (offset ?? 0);
  const monday = today - ((weekday + 6) % 7) * DAY_MS + wantedOffset * 7 * DAY_MS;
  return localDay(first, zone) === new Date(monday).toISOString().slice(0, 10);
}

export default async function newsView(ctx) {
  const page = el('div', { class: 'b-stack' });
  const selectionHost = el('div', { class: 'b-desktop-only b-news-selection' });
  let selectedEvent = null;
  let selectedDay = null;
  let followCalendar = ctx.params?.week == null;
  const requestedWeek = Number(ctx.params?.week);
  let week = followCalendar ? null : Number.isFinite(requestedWeek) ? Math.max(-52, Math.min(8, Math.trunc(requestedWeek))) : 0;
  let timeZone = Intl.DateTimeFormat().resolvedOptions().timeZone;
  let dayStarts = [];
  let serverNow = 0;
  let serverReceivedAt = 0;
  let events = [];
  let countries = [];
  let importance = 'MEDIUM_PLUS';
  let country = '';
  let phase = 'loading';
  let failure = null;
  let savedCopy = false;
  let controller = null;
  let timeout = 0;
  let generation = 0;
  let disposed = false;
  let lastAttempt = 0;

  async function load(force = false) {
    controller?.abort();
    const version = ++generation;
    controller = new AbortController();
    const request = controller;
    const requestTimeout = window.setTimeout(() => request.abort(), 65_000);
    timeout = requestTimeout;
    const previous = [...weekCache.values()].reverse().find((entry) => matchingWeek(entry, followCalendar, week));
    lastAttempt = Date.now();
    phase = 'loading'; failure = null;
    events = previous?.events || [];
    savedCopy = Boolean(previous?.stale);
    if (previous) {
      timeZone = previous.timeZone || timeZone; dayStarts = previous.days || [];
      serverNow = Number(previous.serverTime) || previous.receivedAt; serverReceivedAt = previous.receivedAt;
    } else { dayStarts = []; }
    paint();
    try {
      const payload = await getNews({ week: followCalendar ? null : week, refresh: force ? 1 : null }, { signal: request.signal });
      if (disposed || version !== generation) return;
      week = Number.isInteger(payload.weekOffset) ? payload.weekOffset : (week ?? 0);
      timeZone = payload.timeZone || timeZone;
      dayStarts = payload.days || [];
      serverNow = Number(payload.serverTime) || Date.now(); serverReceivedAt = Date.now();
      events = payload.events || [];
      if (selectedDay && !dayStarts.some((day) => localDay(day, timeZone) === selectedDay)) selectedDay = null;
      if (selectedEvent) selectedEvent = events.find((event) => event.time === selectedEvent.time && event.title === selectedEvent.title) || null;
      const first = Number(payload.from ?? dayStarts[0]);
      if (Number.isFinite(first)) weekCache.set(`${timeZone}:${localDay(first, timeZone)}`, { ...payload, receivedAt: serverReceivedAt });
      if (weekCache.size > 17) weekCache.delete(weekCache.keys().next().value);
      phase = 'ready';
      savedCopy = Boolean(payload.stale);
      const savedAt = Number(payload.savedAt);
      const age = Number.isFinite(savedAt) && savedAt > 0 ? ` Last saved ${new Date(savedAt).toLocaleString()}.` : '';
      failure = savedCopy ? `${payload.warning || 'Showing saved calendar events because the refresh failed.'}${age}` : null;
      paint();
    } catch (error) {
      if (disposed || version !== generation) return;
      phase = 'failed';
      // Only a cache entry for the same absolute week is a safe fallback.
      const cached = previous;
      events = cached?.events || [];
      savedCopy = Boolean(cached);
      const reason = request.signal.aborted ? 'Request timed out. Check the phone’s internet connection and retry.' : error.message;
      failure = cached ? `${reason} Showing the saved copy for this week.` : reason;
      if (cached) {
        timeZone = cached.timeZone || timeZone; dayStarts = cached.days || [];
        serverNow = Number(cached.serverTime) || cached.receivedAt; serverReceivedAt = cached.receivedAt;
      }
      paint();
    } finally { window.clearTimeout(requestTimeout); }
  }

  function dayKey(time) { return localDay(time, timeZone); }
  function currentTime() { return serverNow ? serverNow + Math.max(0, Date.now() - serverReceivedAt) : Date.now(); }
  function dateLabel(time, options) {
    return new Date(time).toLocaleString('en-US', { timeZone, ...options });
  }
  function calendarDays() {
    const days = dayStarts.map((time) => ({ time, key: dayKey(time) }));
    if (week !== 0 || window.matchMedia('(min-width: 721px)').matches) return days;
    const today = dayKey(currentTime());
    const upcoming = days.filter((day) => day.key >= today);
    return upcoming.length ? upcoming : days.slice(-1);
  }
  function countryEvents() {
    const allowed = new Set(calendarDays().map((day) => day.key));
    return events.filter((event) =>
      (!dayStarts.length || allowed.has(dayKey(event.time))) &&
      (!country || event.country === country));
  }
  function visible() {
    const level = IMPORTANCE.find((entry) => entry.id === importance) || IMPORTANCE[0];
    return countryEvents().filter((event) => level.matches(Number(event.importance) || 0)
      && (!selectedDay || dayKey(event.time) === selectedDay));
  }
  function flag(code) {
    const iso = String(code || '').toUpperCase() === 'ERL' ? 'EU' : String(code || '').toUpperCase();
    return /^[A-Z]{2}$/.test(iso)
      ? [...iso].map((letter) => String.fromCodePoint(0x1F1E6 + letter.charCodeAt(0) - 65)).join('') : '';
  }
  function eventValue(raw, unit) {
    const text = String(raw ?? '').trim();
    if (!text || text.toLowerCase() === 'null') return '—';
    const number = Number(text.replaceAll(',', '').replace('−', '-'));
    return Number.isFinite(number)
      ? number.toLocaleString('en-US', { maximumFractionDigits: 3 }) + (unit?.trim().length <= 3 ? unit.trim() : '')
      : text;
  }
  function impactBars(importance) {
    const value = Number(importance) || 0;
    const level = Math.max(1, Math.min(3, value + 2));
    const labelText = value >= 1 ? 'High' : value === 0 ? 'Medium' : 'Low';
    return el('span', {
      class: 'b-news-impact', 'data-level': String(level),
      'aria-label': `${labelText} impact`, title: `${labelText} impact`,
      style: { '--impact-active': value >= 1 ? 'var(--rose)' : 'var(--accent)' },
    }, ...[7, 10, 13].map((height, index) => el('i', {
      class: index < level ? 'is-on' : '', style: { height: `${height}px` },
    })));
  }

  function eventCard(event, index) {
    const actual = String(event.actual ?? '').trim();
    const released = event.time <= (currentTime()) && actual && !['-', '—', 'n/a', 'null'].includes(actual.toLowerCase());
    const utc4 = new Date(Number(event.time) - 4 * 3600000).toISOString().slice(11, 16);
    const level = Number(event.importance) || 0;
    return tile({ tone: level >= 1 ? 'plum' : ['navy', 'teal', 'violet'][index % 3], wide: true, art: 'news', pad: 'lg', class: 'b-news-event',
      attrs: { 'data-event': `${event.time}:${event.title}` },
      click: () => eventSheet(event, released, utc4) },
      el('div', { class: 'b-row b-row--wrap' },
        el('span', { class: 'b-tile__value', text: dateLabel(event.time, { hour: '2-digit', minute: '2-digit', hour12: false }) }),
        hint(`${utc4} UTC-4`), el('div', { class: 'b-grow' }),
        chip(`${flag(event.country)} ${event.country || '—'}`, { sm: true }),
        released ? chip('Released', { sm: true, active: true }) : null),
      el('div', { class: 'b-news-event__copy' },
        el('div', { class: 'b-news-event__name' },
          el('strong', { class: 'b-tile__value b-tile__value--md', text: event.title || 'Economic release' }),
          impactBars(level)),
        event.period ? hint(event.period) : null),
      el('div', { class: 'b-grid b-grid--three b-news-event__values' },
        ...['actual', 'forecast', 'previous'].map((key) => tile({ flat: true, pad: 'sm' },
          label(key), el('span', { class: 'b-tile__value b-tile__value--md', text: eventValue(event[key], event.unit) })))));
  }
  function eventSheet(event, released, utc4) {
    selectedEvent = event;
    const details = { eyebrow: `${event.country || 'EVENT'} · ${dateLabel(event.time, { weekday: 'long', month: 'short', day: 'numeric' })}`,
      title: event.title || 'Economic release', body: el('div', { class: 'b-stack' },
        tile({ tone: released ? 'lime' : 'violet', wide: true, pad: 'lg' }, label('Impact'),
          el('span', { class: 'b-tile__value', text: Number(event.importance) >= 1 ? 'HIGH' : Number(event.importance) === 0 ? 'MEDIUM' : 'LOW' }),
          hint(`${dateLabel(event.time, { hour: '2-digit', minute: '2-digit', hour12: false })} · ${utc4} UTC-4 · ${timeZone}`)),
        tile({ wide: true, pad: 'lg' }, label('Release'),
          ...['actual', 'forecast', 'previous'].map((key) => el('div', { class: 'b-row b-row--between' },
            mono(key), mono(eventValue(event[key], event.unit)))),
          event.period ? hint(`Period: ${event.period}`) : null,
          event.unit ? hint(`Unit: ${event.unit}`) : null),
        btn('Close', { wide: true, variant: 'ghost', onClick: () => { selectedEvent = null; render(selectionHost, hint('Select an event to see its release details.')); page.querySelectorAll('[data-event]').forEach((node) => node.classList.remove('is-selected')); ctx.closeSheet(); } })) };
    if (window.matchMedia('(min-width: 721px)').matches) {
      page.querySelectorAll('[data-event]').forEach((node) => node.classList.toggle('is-selected', node.dataset.event === `${event.time}:${event.title}`));
      render(selectionHost, tile({ tone: 'navy', wide: true, pad: 'lg' },
        label(details.eyebrow), titleRow(details.title), details.body));
    } else openSheet(details);
  }
  function paint() {
    const rows = visible();
    const weekTitle = dayStarts.length
      ? `${dateLabel(dayStarts[0], { month: 'short', day: 'numeric' })} – ${dateLabel(dayStarts[dayStarts.length - 1], { month: 'short', day: 'numeric', year: 'numeric' })}`
      : `Week ${week ?? 0}`;
    const grouped = new Map();
    for (const event of rows) {
      const key = dayKey(event.time);
      if (!grouped.has(key)) grouped.set(key, []);
      grouped.get(key).push(event);
    }
    const days = dayStarts.length ? calendarDays() : [...grouped].map(([key, entries]) => ({ time: entries[0].time, key }));
    const impactFilter = select([...IMPORTANCE.map((entry) => ({ id: entry.id,
      label: `${entry.label} · ${countryEvents().filter((event) => entry.matches(Number(event.importance) || 0)).length}` }))],
    importance, (value) => { importance = value; paint(); }, { ariaLabel: 'Impact', icon: 'bell' });
    const countryFilter = select([{ id: '', label: 'All countries' }, ...countries.map((entry) => ({ id: entry, label: entry }))],
      country, (value) => { country = value; paint(); }, { ariaLabel: 'Country', icon: 'globe' });
    [impactFilter, countryFilter].forEach((field) => {
      field.classList.add('b-news-filter');
      field.querySelector('.b-field__chev')?.replaceChildren(icon('chevronDown', 13));
    });
    renderWorkspace(page, 'news',
      region('heading', titleRow('Weekly events')),
      region('week', tile({ tone: 'violet', wide: true, art: 'news', pad: 'lg' },
        label(`Week ${String(week ?? 0).padStart(2, '0')}`),
        el('span', { class: 'b-tile__value b-tile__value--xl', text: weekTitle }),
        hint(`${rows.length} visible · ${events.length} fetched · ${timeZone}${savedCopy ? ' · saved copy' : ''}`),
        scrollRow(
          btn('This week', { sm: true, variant: 'ghost', onClick: () => { followCalendar = false; week = 0; selectedDay = selectedEvent = null; load(); } }),
          btn('Refresh', { sm: true, icon: 'refresh', disabled: phase === 'loading', onClick: () => load(true) }),
          ...days.map((day) => chip(dateLabel(day.time, { weekday: 'short', day: 'numeric' }), { sm: true,
            active: selectedDay ? day.key === selectedDay : day.key === dayKey(currentTime()), onClick: () => {
              if (window.matchMedia('(min-width: 721px)').matches) { selectedDay = selectedDay === day.key ? null : day.key; paint(); }
              else ctx.toast(dateLabel(day.time, { weekday: 'long', month: 'long', day: 'numeric' }));
            } }))))),
      region('filters', tile({ wide: true, pad: 'lg', class: 'b-news-filters' }, label('Filters'),
        el('div', { class: 'b-row b-row--wrap' }, impactFilter, countryFilter))),
      region('notice', phase === 'loading' ? tile({ wide: true, pad: 'lg' }, label('Loading the calendar'),
        hint('The phone is requesting the feed. This request is limited to 65 seconds.')) : null,
        failure ? tile({ tone: 'plum', wide: true, pad: 'lg' }, label('Calendar notice'), hint(failure),
        btn('Retry', { sm: true, onClick: () => load(true) })) : null,
        ...(phase !== 'loading' && !rows.length ? [tile({ wide: true, pad: 'lg' }, label('No visible events'),
        hint(events.length ? 'Try another importance or country filter.' : 'The feed returned no events for this week.'),
        btn('Refresh calendar', { sm: true, onClick: () => load(true) }))] : [])),
      region('selection', selectionHost),
      region('events', ...days.map((day, index) => tile({ wide: true, pad: 'lg' },
        el('div', { class: 'b-row b-row--between' }, label(`${String(index + 2).padStart(2, '0')} // ${dateLabel(day.time, { weekday: 'short' })}`),
          mono(dateLabel(day.time, { month: 'short', day: 'numeric' }))),
        ...((grouped.get(day.key) || []).sort((a, b) => a.time - b.time).map(eventCard))))));
    if (window.matchMedia('(min-width: 721px)').matches) selectFirstEvent();
  }

  function selectFirstEvent() {
    const rows = visible();
    const event = rows.find((entry) => entry === selectedEvent);
    if (!event) { render(selectionHost, hint('Select an event to see its release details.')); return; }
    const utc4 = new Date(Number(event.time) - 4 * 3600000).toISOString().slice(11, 16);
    eventSheet(event, event.time <= (currentTime()) && Boolean(String(event.actual ?? '').trim()), utc4);
  }

  getNewsCountries().then((payload) => { if (!disposed) { countries = payload.countries || []; paint(); } }).catch(() => {});
  // Mount the loading state immediately, so week navigation stays usable even
  // while an upstream feed is slow. Keep an open calendar fresh without
  // stacking requests, and stop both the timer and request on navigation.
  load();
  const refreshTimer = window.setInterval(() => {
    if (!disposed && phase !== 'loading' && Date.now() - lastAttempt >= 300_000) load();
  }, 60_000);
  return { node: page, dispose: () => {
    disposed = true; ++generation; controller?.abort();
    window.clearTimeout(timeout); window.clearInterval(refreshTimer);
  } };
}
