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
  button, card, chip, el, field, fmt, mono, pill, render, sectionLabel, state, table, toast,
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
  const listRoot = el('div', { class: 'stack' });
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

  render(container,
    header(feature),
    card({ title: 'Week', rune: '𐰉', actions: weekRow }, filterRow),
    card({ title: 'Calendar', rune: '𐰉' }, listRoot));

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
      weekCache.set(week, payload);
      if (weekCache.size > 17) weekCache.delete(weekCache.keys().next().value);
      events = payload.events || [];
      phase = 'ready';
      failure = payload.stale ? state({
        title: 'Showing saved calendar events',
        text: payload.warning || 'The latest refresh failed. These are previously saved events for this week.',
        tone: 'error', action: button('Refresh calendar', { icon: 'refresh', onClick: () => load(true) }),
      }) : null;
      renderWeek(payload);
      renderFilters();
      renderList();
    } catch (error) {
      if (disposed || version !== generation) return;
      phase = 'failed';
      const cached = weekCache.get(week);
      events = cached?.events || [];
      failure = state({
        title: cached ? 'Showing the last successful calendar' : 'The calendar did not answer',
        text: controller.signal.aborted ? 'Request timed out. Check the phone’s internet connection and retry.' : error.message,
        tone: 'error',
        action: button('Try again', { icon: 'refresh', onClick: () => load(true) }),
      });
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
    const from = fmt.date(payload.from);
    const to = fmt.date(payload.to);
    weekRow.appendChild(mono(`${from} → ${to} · ${payload.count} events`));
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
    render(filterRow,
      mono('importance'),
      IMPORTANCE.map((level) => chip(level.label, {
        active: importance === level.id,
        onClick: () => { importance = level.id; renderFilters(); renderList(); },
      })),
      countrySelect());
  }

  function countrySelect() {
    const select = field({
      label: 'Country', value: countryFilter,
      options: [['', 'All countries'], ...countries.map((country) => [country, country])],
      onChange: (value) => { countryFilter = value; renderList(); },
    });
    select.classList.add('news-country');
    return select;
  }

  function visible() {
    const level = IMPORTANCE.find((entry) => entry.id === importance) || IMPORTANCE[0];
    return events.filter((event) =>
      level.matches(event.importance) && (!countryFilter || event.country === countryFilter));
  }

  function renderList() {
    if (phase === 'loading' || phase === 'idle') return;
    if (phase === 'failed' && !events.length) { render(listRoot, failure); return; }
    const rows = visible();
    if (!rows.length) {
      render(listRoot, state({
        title: events.length ? 'No events match this filter' : 'The feed returned no events for this week',
        text: events.length ? 'Try another importance or country filter.' : 'Try the previous week or refresh. No events were supplied by the phone for this date range.',
        action: button('Refresh calendar', { icon: 'refresh', onClick: () => load(true) }),
      }));
      if (failure) listRoot.prepend(failure);
      return;
    }
    let lastDay = '';
    render(listRoot, table({
      columns: [
        { key: 'time', label: 'When' },
        { key: 'country', label: '' },
        { key: 'title', label: 'Event' },
        { key: 'actual', label: 'Actual', numeric: true },
        { key: 'forecast', label: 'Forecast', numeric: true },
        { key: 'previous', label: 'Previous', numeric: true },
        { key: 'level', label: 'Level' },
      ],
      rows,
      render: (event) => {
        const day = new Date(event.time).toDateString();
        const showDay = day !== lastDay;
        lastDay = day;
        return {
          time: el('div', { class: 'stack', style: { gap: '2px' } },
            showDay ? mono(new Date(event.time).toLocaleDateString('en-GB', { weekday: 'short', day: '2-digit', month: 'short' }), 'bone') : null,
            el('span', { class: 'mono mono--bone', text: fmt.clock(event.time) })),
          country: pill(event.country || '—'),
          title: el('div', { class: 'stack', style: { gap: '2px' } },
            el('span', { text: event.title }),
            event.period ? mono(event.period) : null),
          actual: value(event.actual),
          forecast: value(event.forecast),
          previous: value(event.previous),
          level: importanceDot(event.importance),
        };
      },
    }));
    if (failure) listRoot.prepend(failure);
  }

  function levelLabel() {
    return (IMPORTANCE.find((entry) => entry.id === importance) || IMPORTANCE[0]).label.toLowerCase();
  }

  function value(text) {
    return text ? el('span', { class: 'mono-cell', text }) : mono('—');
  }

  /** The same three-level dot the calendar rows carry on the phone. */
  function importanceDot(level) {
    const tone = level >= 1 ? 'red' : level === 0 ? 'bone' : 'dim';
    return el('span', { class: 'row', style: { gap: '6px', justifyContent: 'flex-end' } },
      el('span', {
        style: {
          width: '7px',
          height: '7px',
          borderRadius: '50%',
          background: level >= 1 ? 'var(--red)' : level === 0 ? 'var(--muted)' : 'var(--line-strong)',
        },
      }),
      mono(level >= 1 ? 'high' : level === 0 ? 'medium' : 'low', tone === 'bone' ? '' : tone));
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

function header(feature) {
  return el('div', { class: 'stack', style: { gap: '4px' } },
    sectionLabel(feature.rune || '𐰉', feature.title || 'News'),
    el('div', { class: 'row row--wrap' },
      el('span', { class: 'hint grow', text: feature.summary || '' }),
      pill(`mirrors ${feature.screen || 'NewsScreen'}`)));
}
