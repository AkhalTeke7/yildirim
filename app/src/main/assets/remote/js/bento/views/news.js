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
  btn, chip, circleBtn, el, hint, label, mono, openSheet, render,
  scrollRow, select, tile, titleRow,
} from '../kit.js';

const IMPORTANCE = [
  { id: 'ALL', label: 'All', matches: () => true },
  { id: 'MEDIUM_PLUS', label: 'Medium+', matches: (value) => value >= 0 },
  { id: 'HIGH', label: 'High', matches: (value) => value >= 1 },
  { id: 'MEDIUM', label: 'Medium', matches: (value) => value === 0 },
  { id: 'LOW', label: 'Low', matches: (value) => value < 0 },
];
const weekCache = new Map();

export default async function newsView(ctx) {
  const page = el('div', { class: 'b-stack' });
  const selectionHost = el('div', { class: 'b-desktop-only b-news-selection' });
  let selectedEvent = null;
  let selectedDay = null;
  let week = ctx.params?.week == null ? null : Number(ctx.params.week);
  let timeZone = Intl.DateTimeFormat().resolvedOptions().timeZone;
  let dayStarts = [];
  let serverNow = 0;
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

  async function load(force = false) {
    controller?.abort();
    const version = ++generation;
    controller = new AbortController();
    const request = controller;
    timeout = window.setTimeout(() => request.abort(), 65_000);
    phase = 'loading'; failure = null; savedCopy = false; events = []; selectedDay = null;
    paint();
    try {
      const payload = await getNews({ week, refresh: force ? 1 : null }, { signal: request.signal });
      if (disposed || version !== generation) return;
      week = Number.isInteger(payload.weekOffset) ? payload.weekOffset : (week ?? 0);
      timeZone = payload.timeZone || timeZone;
      dayStarts = payload.days || [];
      serverNow = payload.serverTime || Date.now();
      events = payload.events || [];
      weekCache.set(week, payload);
      if (weekCache.size > 17) weekCache.delete(weekCache.keys().next().value);
      phase = 'ready';
      savedCopy = Boolean(payload.stale);
      failure = savedCopy ? 'Showing saved calendar events · refresh to request the latest updates.' : null;
      paint();
    } catch (error) {
      if (disposed || version !== generation) return;
      phase = 'failed';
      const cached = weekCache.get(week);
      events = cached?.events || [];
      savedCopy = Boolean(cached);
      failure = cached ? 'Refresh unavailable · showing the saved copy for this week.'
        : (request.signal.aborted ? 'Request timed out. Check the phone’s internet connection and retry.' : error.message);
      if (cached) { timeZone = cached.timeZone || timeZone; dayStarts = cached.days || []; serverNow = cached.serverTime || Date.now(); }
      paint();
    } finally { window.clearTimeout(timeout); }
  }

  function dayKey(time) {
    const parts = new Intl.DateTimeFormat('en-US', { timeZone, year: 'numeric', month: '2-digit', day: '2-digit' })
      .formatToParts(new Date(time));
    const pick = (type) => parts.find((part) => part.type === type)?.value;
    return `${pick('year')}-${pick('month')}-${pick('day')}`;
  }
  function dateLabel(time, options) {
    return new Date(time).toLocaleString('en-US', { timeZone, ...options });
  }
  function calendarDays() {
    const days = dayStarts.map((time) => ({ time, key: dayKey(time) }));
    if (week !== 0 || window.matchMedia('(min-width: 721px)').matches) return days;
    const today = dayKey(serverNow || Date.now());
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
  function eventCard(event, index) {
    const actual = String(event.actual ?? '').trim();
    const released = event.time <= (serverNow || Date.now()) && actual && !['-', '—', 'n/a', 'null'].includes(actual.toLowerCase());
    const utc4 = new Date(Number(event.time) - 4 * 3600000).toISOString().slice(11, 16);
    const level = Number(event.importance) || 0;
    return tile({ tone: level >= 1 ? 'plum' : ['navy', 'teal', 'violet'][index % 3], wide: true, pad: 'lg', class: 'b-news-event',
      attrs: { 'data-event': `${event.time}:${event.title}` },
      click: () => eventSheet(event, released, utc4) },
      el('div', { class: 'b-row b-row--wrap' },
        el('span', { class: 'b-tile__value', text: dateLabel(event.time, { hour: '2-digit', minute: '2-digit', hour12: false }) }),
        hint(`${utc4} UTC-4`), el('div', { class: 'b-grow' }),
        chip(`${flag(event.country)} ${event.country || '—'}`, { sm: true }),
        released ? chip('Released', { sm: true, active: true }) : null),
      el('div', { style: { marginTop: '12px' } },
        el('strong', { class: 'b-tile__value b-tile__value--md', text: event.title || 'Economic release' }),
        event.period ? hint(event.period) : null),
      el('div', { class: 'b-grid b-grid--three', style: { marginTop: '16px' } },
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
    renderWorkspace(page, 'news',
      region('heading', titleRow('Weekly events', { right: circleBtn('refresh', { size: 'sm', variant: 'plain', label: 'Refresh the week',
        onClick: () => load(true) }) })),
      region('week', tile({ tone: 'violet', wide: true, art: 'ab', pad: 'lg' },
        label(`Week ${String(week ?? 0).padStart(2, '0')}`),
        el('span', { class: 'b-tile__value b-tile__value--xl', text: weekTitle }),
        hint(`${rows.length} visible · ${events.length} fetched · ${timeZone}${savedCopy ? ' · saved copy' : ''}`),
        scrollRow(
          btn('← Previous', { sm: true, variant: 'ghost', onClick: () => { week = (week ?? 0) - 1; load(); } }),
          btn('This week', { sm: true, variant: 'ghost', onClick: () => { week = 0; load(); } }),
          btn('Next →', { sm: true, variant: 'ghost', onClick: () => { week = (week ?? 0) + 1; load(); } }),
          ...days.map((day) => chip(dateLabel(day.time, { weekday: 'short', day: 'numeric' }), { sm: true,
            active: selectedDay ? day.key === selectedDay : day.key === dayKey(serverNow || Date.now()), onClick: () => {
              if (window.matchMedia('(min-width: 721px)').matches) { selectedDay = selectedDay === day.key ? null : day.key; paint(); }
              else ctx.toast(dateLabel(day.time, { weekday: 'long', month: 'long', day: 'numeric' }));
            } }))))),
      region('filters', tile({ wide: true, pad: 'lg' }, label('Filters'),
        el('div', { class: 'b-row b-row--wrap' },
          select([...IMPORTANCE.map((entry) => ({ id: entry.id,
            label: `${entry.label} · ${countryEvents().filter((event) => entry.matches(Number(event.importance) || 0)).length}` }))],
          importance, (value) => { importance = value; paint(); }, { ariaLabel: 'Impact', icon: 'bell' }),
          select([{ id: '', label: 'All countries' }, ...countries.map((entry) => ({ id: entry, label: entry }))],
            country, (value) => { country = value; paint(); }, { ariaLabel: 'Country', icon: 'globe' })),
        btn('Refresh', { sm: true, disabled: phase === 'loading', onClick: () => load(true) }))),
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
    eventSheet(event, event.time <= (serverNow || Date.now()) && Boolean(String(event.actual ?? '').trim()), utc4);
  }

  getNewsCountries().then((payload) => { if (!disposed) { countries = payload.countries || []; paint(); } }).catch(() => {});
  await load();
  return { node: page, dispose: () => { disposed = true; ++generation; controller?.abort(); window.clearTimeout(timeout); } };
}
