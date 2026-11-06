import { t } from '../i18n.js';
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
  button, el, field, icon, mono, pill, render, state, toast,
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
  const filterRow = el('div', { class: 'news-head__filters' });
  const navRow = el('div', { class: 'news-nav', role: 'group', 'aria-label': 'Week navigation' });
  const weekKicker = el('span', { class: 'news-kicker', text: 'WEEK' });
  const weekTitle = el('h1', { class: 'news-title', text: 'This week' });
  const weekMeta = el('p', { class: 'news-meta', text: 'Requesting the calendar…' });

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
  let savedCopy = false;

  // The week is the page's own header, like the app's News screen: kicker, title,
  // meta line, the Previous/Today/Next switch and then the two filters.
  const workspace = el('div', { class: 'news-workspace stack' },
    el('header', { class: 'news-head' },
      el('div', { class: 'news-head__top' },
        el('div', { class: 'news-head__titles' }, weekKicker, weekTitle, weekMeta),
        navRow),
      el('div', { class: 'news-head__rule' }),
      filterRow),
    listRoot);
  render(container, workspace);

  async function load(forceRefresh = false) {
    request?.abort();
    const version = ++generation;
    const controller = new AbortController();
    request = controller;
    const timeout = window.setTimeout(() => controller.abort(), 65000);
    phase = 'loading';
    failure = null;
    savedCopy = false;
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
      savedCopy = Boolean(payload.stale);
      failure = savedCopy ? savedNotice('Showing saved calendar events', 'Saved copy · refresh to request the latest updates.') : null;
      renderWeek(payload);
      renderFilters();
      renderList();
    } catch (error) {
      if (disposed || version !== generation) return;
      phase = 'failed';
      const cached = weekCache.get(week);
      events = cached?.events || [];
      savedCopy = Boolean(cached);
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
    const currentWeek = week == null || week === 0;
    render(navRow,
      el('button', {
        class: 'news-nav__btn news-nav__btn--prev', type: 'button', 'aria-label': 'Previous week',
        onClick: () => move(-1),
      }, icon('chevron'), el('span', { text: 'Previous' })),
      el('button', {
        class: `news-nav__btn news-nav__btn--today${currentWeek ? ' news-nav__btn--on' : ''}`,
        type: 'button', 'aria-pressed': String(currentWeek),
        onClick: () => { week = null; load(); },
      }, el('span', { text: 'Today' })),
      el('button', {
        class: 'news-nav__btn', type: 'button', 'aria-label': 'Next week',
        onClick: () => move(1),
      }, el('span', { text: 'Next' }), icon('chevron')));
    if (payload.from == null) {
      weekKicker.textContent = t('WEEK');
      weekTitle.textContent = t('This week');
      weekMeta.textContent = t('Requesting the calendar…');
      return;
    }
    weekKicker.textContent = t(`WEEK ${String(weekNumber(payload.from)).padStart(2, '0')}`);
    // The range ends on the last day the feed actually returned, so a Tehran user
    // never sees the week run into the following Monday.
    const lastDay = dayStarts.length ? dayStarts[dayStarts.length - 1] : payload.to - 1;
    weekTitle.textContent = t(`${dateLabel(payload.from, { month: 'short', day: 'numeric' })} – ${dateLabel(lastDay, { month: 'short', day: 'numeric', year: 'numeric' })}`);
    weekMeta.textContent = t(metaLine(payload.count ?? 0));
  }

  /** `158 EVENTS · ASIA/TEHRAN · SAVED COPY`, the line under the week title. */
  function metaLine(count) {
    return [ `${count} event${count === 1 ? '' : 's'}`, timeZone, savedCopy ? 'saved copy' : '' ]
      .filter(Boolean).join(' · ').toUpperCase();
  }

  /** ISO-8601 week number, so `WEEK 44` is the same number the calendar uses. */
  function weekNumber(time) {
    const date = new Date(time);
    const target = new Date(Date.UTC(date.getFullYear(), date.getMonth(), date.getDate()));
    const day = target.getUTCDay() || 7;
    target.setUTCDate(target.getUTCDate() + 4 - day);
    const yearStart = new Date(Date.UTC(target.getUTCFullYear(), 0, 1));
    return Math.ceil(((target - yearStart) / 86400000 + 1) / 7);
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
    importanceSelect.classList.add('news-importance-filter', 'field--select');
    // The week comes from a five-minute on-phone cache; this button always asks the
    // phone to go upstream, so a stale page is never a dead end.
    const refresh = button(phase === 'loading' ? 'Refreshing…' : 'Refresh', {
      variant: 'ghost',
      icon: 'refresh',
      disabled: phase === 'loading',
      title: 'Request the latest calendar, ignoring the saved copy',
      onClick: () => load(true),
    });
    refresh.classList.add('news-refresh');
    render(filterRow, importanceSelect, countrySelect(), refresh);
  }

  function countrySelect() {
    const select = field({
      label: 'Country', value: countryFilter,
      options: [['', 'All countries'], ...countries.map((country) => [country, country])],
      onChange: (value) => { countryFilter = value; renderFilters(); renderList(); },
    });
    select.classList.add('news-country', 'field--select');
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
    weekMeta.textContent = t(metaLine(rows.length));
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
      el('div', { class: 'news-event__clock' }, mono(dateLabel(event.time, { hour: '2-digit', minute: '2-digit', hour12: false }), 'bone'), mono(`${utc4} UTC-4`)),
      importanceDot(event.importance),
      countryTag(event.country),
      released ? pill('Released', 'pill--released') : null,
      el('div', { class: 'news-event__title' },
        el('span', { text: event.title }), event.period ? el('em', { text: event.period }) : null),
      stats.some((key) => String(event[key] ?? '').trim()) ? el('div', { class: 'news-event__values' }, stats.map((key) =>
        el('div', {}, mono(key), el('span', { class: 'news-event__value', text: eventValue(event[key], event.unit) })))) : null);
  }

  /** The phone's own flag rule: regional-indicator glyphs, with ERL drawn as EU. */
  function countryParts(code) {
    const raw = String(code ?? '').trim().toUpperCase();
    if (!raw) return { flag: '', iso: '—' };
    const iso = raw === 'ERL' ? 'EU' : raw;
    const flag = /^[A-Z]{2}$/.test(iso)
      ? [...iso].map((letter) => String.fromCodePoint(0x1F1E6 + letter.charCodeAt(0) - 65)).join('')
      : '';
    return { flag, iso };
  }

  function countryLabel(code) {
    const { flag, iso } = countryParts(code);
    return [flag, iso].filter(Boolean).join(' ');
  }

  /**
   * The country's flag plus its code, the way `countryLabel` draws it on the phone.
   * The bundled SVG is used where the platform has one (Windows has no flag emoji),
   * and the regional-indicator glyph is the fallback.
   */
  function countryTag(code) {
    const { flag, iso } = countryParts(code);
    const src = iso === '—' ? '' : `/images/flags/${iso.toLowerCase()}.svg`;
    const glyph = flag
      ? el('span', { class: 'news-flag', text: flag, 'aria-hidden': 'true' })
      : null;
    const image = src
      ? el('img', {
        class: 'news-flagimg', src, alt: '', width: '20', height: '15', loading: 'lazy',
        onError: (event) => {
          const img = event.currentTarget;
          img.replaceWith(glyph || el('span', { class: 'news-flag', text: iso }));
        },
      })
      : glyph;
    return el('span', { class: 'mono mono--bone news-country-tag' },
      image, el('span', { text: ` ${iso}` }));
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
      style: { background: level >= 1 ? 'var(--red)' : level === 0 ? 'var(--filled)' : 'var(--line-strong)' },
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
