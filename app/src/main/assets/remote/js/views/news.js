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
  button, card, chip, el, fmt, mono, pill, render, sectionLabel, state, table, toast,
} from '../ui.js';

/** The app's own importance buckets (`ImpFilter`), with the same boundaries. */
const IMPORTANCE = [
  { id: 'ALL', label: 'All', matches: () => true },
  { id: 'MEDIUM_PLUS', label: 'Medium+', matches: (value) => value >= 0 },
  { id: 'HIGH', label: 'High', matches: (value) => value >= 1 },
  { id: 'MEDIUM', label: 'Medium', matches: (value) => value === 0 },
  { id: 'LOW', label: 'Low', matches: (value) => value < 0 },
];

export default async function newsView(ctx, container, feature, params) {
  const listRoot = el('div', { class: 'stack' });
  const filterRow = el('div', { class: 'row row--wrap' });
  const weekRow = el('div', { class: 'row row--wrap' });

  let events = [];
  let countries = [];
  let week = Number(params?.week || 0);
  let importance = 'MEDIUM_PLUS';
  let countryFilter = '';

  render(container,
    header(feature),
    card({ title: 'Week', rune: '𐰉', actions: weekRow }, filterRow),
    card({ title: 'Calendar', rune: '𐰉' }, listRoot));

  async function load() {
    render(listRoot, state({ title: 'Loading the calendar', spin: true }));
    try {
      const payload = await api.get(`/api/news/events${query({ week })}`);
      events = payload.events || [];
      if (!countries.length) {
        const countryPayload = await api.get('/api/news/countries');
        countries = countryPayload.countries || [];
      }
      renderWeek(payload);
      renderFilters();
      renderList();
    } catch (error) {
      render(listRoot, state({
        title: 'The calendar did not answer',
        text: `${error.message} — the phone hits the same feed, so this is usually the feed itself.`,
        tone: 'error',
        action: button('Try again', { icon: 'refresh', onClick: load }),
      }));
    }
  }

  function renderWeek(payload) {
    render(weekRow,
      button('Previous', { variant: 'quiet', icon: 'chevron', onClick: () => move(-1) }),
      mono(week === 0 ? 'this week' : `${week > 0 ? '+' : ''}${week} week(s)`),
      button('Next', { variant: 'quiet', icon: 'chevron', onClick: () => move(1) }),
      button('Today', { variant: 'ghost', onClick: () => { week = 0; load(); }, disabled: week === 0 }));
    const from = fmt.date(payload.from);
    const to = fmt.date(payload.to);
    weekRow.appendChild(mono(`${from} → ${to} · ${payload.count} events`));
  }

  function move(step) {
    const next = week + step;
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
      el('span', { style: { width: '10px' } }),
      mono('country'),
      chip('All', {
        active: !countryFilter,
        onClick: () => { countryFilter = ''; renderFilters(); renderList(); },
      }),
      ...countries.map((country) => chip(country, {
        active: countryFilter === country,
        onClick: () => {
          countryFilter = countryFilter === country ? '' : country;
          renderFilters();
          renderList();
        },
      })));
  }

  function visible() {
    const level = IMPORTANCE.find((entry) => entry.id === importance) || IMPORTANCE[0];
    return events.filter((event) =>
      level.matches(event.importance) && (!countryFilter || event.country === countryFilter));
  }

  function renderList() {
    const rows = visible();
    if (!rows.length) {
      render(listRoot, state({
        title: `No ${levelLabel()} events`,
        text: 'The window is loaded — nothing in it matches this filter.',
      }));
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

  await load();

  return () => {};
}

function header(feature) {
  return el('div', { class: 'stack', style: { gap: '4px' } },
    sectionLabel(feature.rune || '𐰉', feature.title || 'News'),
    el('div', { class: 'row row--wrap' },
      el('span', { class: 'hint grow', text: feature.summary || '' }),
      pill(`mirrors ${feature.screen || 'NewsScreen'}`)));
}
