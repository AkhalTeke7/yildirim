import { isReleased } from '../../news-status.js';
import { region, renderWorkspace } from '../desktop.js';
/**
 * News — the phone's weekly economic calendar, drawn as Bento tiles.
 *
 * The layout is the phone's `BentoNewsScreen`, not a web reinterpretation of
 * it: the violet week card carries `01 // WEEK`, the Monday–Sunday range and
 * seven day pills; two pill filters sit directly under it; the day header is
 * `02 // EEE · MMM d` with a TODAY chip and the day's count; and every event
 * card is the phone's card — the local time over a `HH:mm UTC` line, signal
 * bars with a country chip, then three inset ACTUAL / FORECAST / PREVIOUS
 * boxes that print `—` for a blank.
 *
 * The data rules are unchanged: the same 65-second request cap, the week cache
 * keyed by the phone's Monday, the stale-copy notice in the week card's status
 * line, the plum "Calendar unreachable" card with Retry / This week, and
 * `/api/news/countries` for the country sheet.
 */
import { getNews, getNewsCountries } from '../actions.js';
import { btn, chip, circleBtn, closeSheet, el, hint, icon, input, label, mono, openSheet, render, tickSvg, tile, titleRow } from '../kit.js';

// The phone's three buckets, in its order and with its wording.
const IMPORTANCE = [
  { id: 'ALL', pill: 'ALL', label: 'All events', matches: () => true },
  { id: 'MEDIUM_PLUS', pill: 'MEDIUM+', label: 'Medium+', matches: (value) => value >= 0 },
  { id: 'HIGH', pill: 'HIGH', label: 'High impact only', matches: (value) => value >= 1 },
];
const CALENDAR_URL = 'https://www.tradingview.com/economic-calendar/';
const FAILURE_BACKOFF_MS = [60_000, 120_000, 240_000, 480_000, 900_000];
// `plum` for high-impact, then the phone's rotation for everything else.
const EVENT_TONES = ['navy', 'teal', 'violet', 'plum'];
// The phone's country sheet spells the code out; unknown codes keep the code.
const COUNTRY_NAMES = {
  US: 'United States', EU: 'Euro Area', GB: 'United Kingdom', JP: 'Japan', AU: 'Australia',
  CA: 'Canada', CN: 'China', DE: 'Germany', FR: 'France', IT: 'Italy', KR: 'South Korea',
  NZ: 'New Zealand', CH: 'Switzerland', SE: 'Sweden', NO: 'Norway', BR: 'Brazil', IN: 'India',
};
function countryName(code) {
  const iso = String(code || '').toUpperCase() === 'ERL' ? 'EU' : String(code || '').toUpperCase();
  let name = COUNTRY_NAMES[iso];
  try { name ||= new Intl.DisplayNames(['en'], { type: 'region' }).of(iso); } catch {}
  return name ? `${name} (${iso})` : iso;
}
const VALUE_BOXES = [['ACTUAL', 'actual'], ['FORECAST', 'forecast'], ['PREVIOUS', 'previous']];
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
  let savedStamp = 0;
  let controller = null;
  let timeout = 0;
  let generation = 0;
  let disposed = false;
  let lastAttempt = 0;
  // A host that just failed is not asked again every five minutes: the wait
  // doubles to fifteen minutes, and Retry always goes straight upstream.
  let failures = 0;
  let backoffUntil = 0;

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
    savedStamp = Number(previous?.savedAt) || 0;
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
      failures = 0;
      backoffUntil = 0;
      savedCopy = Boolean(payload.stale);
      savedStamp = Number(payload.savedAt) || 0;
      const savedAt = Number(payload.savedAt);
      const age = Number.isFinite(savedAt) && savedAt > 0 ? ` Last saved ${new Date(savedAt).toLocaleString()}.` : '';
      failure = savedCopy ? `${payload.warning || 'Showing saved calendar events because the refresh failed.'}${age}` : null;
      paint();
    } catch (error) {
      if (disposed || version !== generation) return;
      phase = 'failed';
      failures += 1;
      backoffUntil = Date.now() + FAILURE_BACKOFF_MS[Math.min(failures, FAILURE_BACKOFF_MS.length) - 1];
      // Only a cache entry for the same absolute week is a safe fallback.
      const cached = previous;
      events = cached?.events || [];
      savedCopy = Boolean(cached);
      savedStamp = Number(cached?.savedAt) || 0;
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
  // Day pills are calendar days in the phone's zone, so their labels are read
  // back on the same UTC calendar date — no hour drift across a DST change.
  function utcLabel(time, options) {
    return new Date(time).toLocaleString('en-US', { timeZone: 'UTC', ...options });
  }
  function isDesktop() { return window.matchMedia('(min-width: 721px)').matches; }
  function mondayKey() {
    const today = Date.parse(`${localDay(currentTime(), timeZone)}T12:00:00Z`);
    const weekday = new Date(today).getUTCDay();
    const monday = today - ((weekday + 6) % 7) * DAY_MS + (Number(week ?? 0) || 0) * 7 * DAY_MS;
    return new Date(monday).toISOString().slice(0, 10);
  }
  /** The phone's seven Monday→Sunday pills, from the feed's week when it has one. */
  function stripDays() {
    const anchor = dayStarts.length ? localDay(Number(dayStarts[0]), timeZone) : mondayKey();
    let base = Date.parse(`${anchor}T12:00:00Z`);
    // The strip always starts on Monday, whatever day the feed anchors to.
    base -= ((new Date(base).getUTCDay() + 6) % 7) * DAY_MS;
    if (!Number.isFinite(base)) return [];
    const today = localDay(currentTime(), timeZone);
    return Array.from({ length: 7 }, (_, index) => {
      const time = base + index * DAY_MS;
      const key = new Date(time).toISOString().slice(0, 10);
      return {
        time,
        key,
        dow: utcLabel(time, { weekday: 'short' }).toUpperCase(),
        dayNum: utcLabel(time, { day: 'numeric' }),
        fullLabel: `${utcLabel(time, { weekday: 'short' })} · ${utcLabel(time, { month: 'short', day: 'numeric' })}`.toUpperCase(),
        isToday: key === today,
      };
    });
  }
  function stripe(days) {
    return days.find((day) => day.key === selectedDay) || days.find((day) => day.isToday) || days[0] || null;
  }
  function sameCountry(value, wanted) {
    const left = String(value || '').toUpperCase();
    const right = String(wanted || '').toUpperCase();
    return left === right || (right === 'EU' && left === 'ERL');
  }
  /** The phone's `filtered`: impact bucket + country, over the whole week. */
  function filteredEvents() {
    const level = IMPORTANCE.find((entry) => entry.id === importance) || IMPORTANCE[1];
    return events.filter((event) => level.matches(Number(event.importance) || 0)
      && (!country || sameCountry(event.country, country)));
  }
  function dayEvents(day) {
    if (!day) return [];
    return filteredEvents()
      .filter((event) => dayKey(event.time) === day.key)
      .sort((left, right) => left.time - right.time);
  }
  function eventValue(raw) {
    const text = String(raw ?? '').trim();
    if (!text || text.toLowerCase() === 'null') return '—';
    const number = Number(text.split(',').join('').replace('−', '-'));
    return Number.isFinite(number) ? number.toLocaleString('en-US', { maximumFractionDigits: 3 }) : text;
  }
  function impactBars(importanceValue) {
    const value = Number(importanceValue) || 0;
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

  /* ------------------------------------------------------- week card + pills */

  function dayPill(day, active) {
    const selected = active?.key === day.key;
    return el('button', {
      class: `b-news-week__day${selected ? ' is-active' : ''}`, type: 'button',
      'aria-pressed': selected ? 'true' : 'false',
      'aria-label': `${day.fullLabel}${day.isToday ? ' · today' : ''}`,
      onClick: () => { selectedDay = day.key; paint(); },
    },
    mono(day.dow, 'b-news-week__dow'),
    el('span', { class: 'b-news-week__num', text: day.dayNum }));
  }

  function impactPill(count) {
    const level = IMPORTANCE.find((entry) => entry.id === importance) || IMPORTANCE[1];
    return el('button', {
      class: 'b-news-pill b-news-pill--impact', type: 'button', 'aria-label': `Impact filter · ${level.label}`,
      onClick: () => openImpactSheet(),
    },
    el('span', { class: 'b-news-pill__icon' }, icon('bell', 14, { bare: true })),
    mono('IMP', 'b-news-pill__kicker'),
    el('span', { class: 'b-news-pill__value', text: level.pill }),
    mono(String(count), 'b-news-pill__count'),
    el('span', { class: 'b-news-pill__chev' }, icon('chevronDown', 13, { bare: true, quiet: true })));
  }

  function countryPill() {
    return el('button', {
      class: 'b-news-pill b-news-pill--country', type: 'button',
      'aria-label': `Country filter · ${country || 'All countries'}`,
      onClick: () => openCountrySheet(),
    },
    el('span', { class: 'b-news-pill__icon' }, icon('globe', 14, { bare: true })),
    el('span', { class: 'b-news-pill__value', text: country || 'All countries' }),
    el('span', { class: 'b-news-pill__chev' }, icon('chevronDown', 13, { bare: true, quiet: true })));
  }

  function sheetRow(text, active, onPick) {
    return el('button', {
      class: `b-news-sheet-row${active ? ' is-active' : ''}`,
      type: 'button',
      'aria-pressed': active ? 'true' : 'false',
      onClick: onPick,
    },
    el('span', {
      class: `b-news-sheet-row__check${active ? '' : ' is-empty'}`,
      'aria-hidden': 'true',
    }, active ? tickSvg(36) : null),
    el('span', { class: 'b-news-sheet-row__label', text }));
  }

  function openImpactSheet() {
    openSheet({ eyebrow: 'Weekly events', title: 'Impact filter', body: el('div', { class: 'b-stack b-news-sheet' },
      ...IMPORTANCE.map((entry) => sheetRow(entry.label, entry.id === importance, () => {
        importance = entry.id;
        closeSheet();
        paint();
      }))) });
  }

  function openCountrySheet() {
    const options = [{ id: '', label: 'All countries' },
      ...countries.map((code) => ({ id: code, label: countryName(code) }))];
    const list = el('div', { class: 'b-stack b-news-sheet__options' });
    function filter(query = '') {
      render(list, ...options.filter(option => option.label.toLowerCase().includes(query.toLowerCase().trim()))
        .map(option => sheetRow(option.label, option.id === country, () => {
          country = option.id;
          closeSheet();
          paint();
        })));
    }
    filter();
    openSheet({ eyebrow: 'Weekly events', title: 'Country filter', body: el('div', { class: 'b-stack b-news-sheet' },
      input({ label: 'Search countries', placeholder: 'Name or code', onInput: filter }), list) });
  }

  function backToThisWeek() {
    followCalendar = true; week = null; selectedDay = null; selectedEvent = null;
    load();
  }

  /* --------------------------------------------------------------- the cards */

  function eventCard(event, index) {
    const level = Number(event.importance) || 0;
    const tone = level >= 1 ? 'plum' : EVENT_TONES[index % EVENT_TONES.length];
    const period = [event.period, event.unit].filter((part) => String(part ?? '').trim()).join(' · ');
    return tile({ tone, wide: true, art: 'news', pad: 'lg', class: 'b-news-event',
      attrs: { 'data-event': `${event.time}:${event.title}` },
      click: () => eventSheet(event) },
    el('div', { class: 'b-news-event__head' },
      el('div', { class: 'b-news-event__clock' },
        el('span', { class: 'b-news-event__time', text: dateLabel(event.time, { hour: '2-digit', minute: '2-digit', hour12: false }) }),
        mono(`${utcLabel(event.time, { hour: '2-digit', minute: '2-digit', hour12: false })} UTC`, 'b-news-event__utc')),
      el('div', { class: 'b-news-event__marks' },
        impactBars(level),
        el('span', { class: 'b-news-event__country', text: String(event.country || '—').toUpperCase() }))),
    el('strong', { class: 'b-news-event__title', text: event.title || 'Economic release' }),
    isReleased(event, serverNow ? serverNow + Math.max(0, Date.now() - serverReceivedAt) : Date.now()) ? el('span', { class: 'b-news-released', text: '✓ Released' }) : null,
    period ? hint(period, 'b-news-event__period') : null,
    el('div', { class: 'b-news-event__values' },
      ...VALUE_BOXES.map(([keyLabel, key]) => el('div', { class: 'b-news-event__value' },
        mono(keyLabel, 'b-news-event__value-key'),
        el('span', { class: 'b-news-event__value-num', text: eventValue(event[key]) })))));
  }

  function eventBody(event) {
    const period = [event.period, event.unit].filter((part) => String(part ?? '').trim()).join(' ') || 'Scheduled macro release';
    return el('div', { class: 'b-stack b-news-detail__body' },
      hint(period),
      el('div', { class: 'b-grid b-grid--three b-news-detail__values' },
        ...[['Actual', 'actual', 'lime'], ['Forecast', 'forecast', 'violet'], ['Previous', 'previous', 'navy']].map(([title, key, tone]) =>
          tile({ tone, pad: 'sm', class: 'b-news-detail__value' }, label(title.toUpperCase()),
            mono(eventValue(event[key]), 'b-news-detail__value-num')))),
      hint(`${isReleased(event) ? 'Released' : 'Scheduled'} ${dateLabel(event.time, { hour: '2-digit', minute: '2-digit', hour12: false })} local · ${utcLabel(event.time, { hour: '2-digit', minute: '2-digit', hour12: false })} UTC`));
  }

  function noteSelection() {
    selectedEvent = null;
    render(selectionHost, hint('Select an event to see its release details.'));
    page.querySelectorAll('[data-event]').forEach((node) => {
      node.classList.remove('b-tile--selected', 'is-selected');
      node.setAttribute('aria-pressed', 'false');
    });
  }

  function showDetail(event) {
    render(selectionHost, tile({ tone: 'navy', wide: true, pad: 'lg', class: 'b-news-detail' },
      label(`WEEKLY EVENTS · ${String(event.country || 'EVENT').toUpperCase()} · Impact ${Number(event.importance) || 0}`),
      titleRow(event.title || 'Economic release', { serif: true }),
      eventBody(event),
      btn('Close', { wide: true, variant: 'ghost', onClick: () => { selectedEvent = null; noteSelection(); } })));
  }

  function eventSheet(event) {
    selectedEvent = event;
    page.querySelectorAll('[data-event]').forEach((node) => {
      const chosen = node.dataset.event === `${event.time}:${event.title}`;
      node.classList.toggle('b-tile--selected', chosen);
      node.classList.toggle('is-selected', chosen);
      node.setAttribute('aria-pressed', chosen ? 'true' : 'false');
    });
    const eyebrow = `${String(event.country || 'EVENT').toUpperCase()} · Impact ${Number(event.importance) || 0}`;
    const title = event.title || 'Economic release';
    if (isDesktop()) showDetail(event);
    else openSheet({ eyebrow, title, body: eventBody(event) });
  }

  /* ------------------------------------------------------------------ paint */

  function paint() {
    const days = stripDays();
    const active = stripe(days);
    const filtered = filteredEvents();
    const rows = dayEvents(active);
    const rangeLabel = days.length > 6
      ? `${utcLabel(days[0].time, { month: 'short', day: 'numeric' })} – ${utcLabel(days[6].time, { month: 'short', day: 'numeric', year: 'numeric' })}`
      : `Week ${String(week ?? 0).padStart(2, '0')}`;
    const status = phase === 'loading' ? 'syncing' : savedCopy ? 'saved copy' : failure ? 'unavailable' : 'up to date';
    const saved = savedCopy && savedStamp > 0
      ? ` · saved ${dateLabel(savedStamp, { month: 'short', day: 'numeric' })} ${dateLabel(savedStamp, { hour: '2-digit', minute: '2-digit', hour12: false })}`
      : '';
    const loading = phase === 'loading' && !events.length;

    const headingActions = () => el('div', { class: 'b-row b-row--tight' },
          followCalendar ? null : btn('This week', { sm: true, variant: 'ghost', icon: 'refresh', onClick: backToThisWeek }),
          circleBtn('refresh', { label: 'Refresh calendar', size: 'sm', onClick: () => { if (phase !== 'loading') load(true); } }));
    ctx.headerActions?.replaceChildren(headingActions());
    renderWorkspace(page, 'news',
      region('heading', titleRow('Weekly events', {
        // The three-dot "Calendar tools" kebab is gone: its refresh row was a
        // twin of the refresh circle, and jumping back to the live week is a
        // single honest button that only appears while another week is open.
        right: el('span', { class: ctx.headerActions ? 'b-handset-heading-actions' : '' }, headingActions()),
      })),
      region('week', tile({ tone: 'violet', wide: true, art: 'news', pad: 'lg', class: 'b-news-week-card' },
        mono('01 // WEEK', 'b-news-week__kicker'),
        el('span', { class: 'b-news-week__range', text: rangeLabel }),
        hint(`${filtered.length} events · ${timeZone} · ${status}${saved}`, 'b-news-week__status'),
        el('div', { class: 'b-news-week' }, ...days.map((day) => dayPill(day, active))))),
      region('filters', el('div', { class: 'b-news-pills' }, impactPill(filtered.length), countryPill())),
      region('notice', failure
        ? tile({ tone: 'plum', wide: true, art: 'news', pad: 'lg', class: 'b-news-error' },
          el('div', { class: 'b-news-error__head' },
            el('span', { class: 'b-news-error__mark' }, icon('alert', 20, { bare: true })),
            el('div', { class: 'b-news-error__copy' },
              el('span', { class: 'b-news-error__title', text: 'Calendar unreachable' }),
              hint(failure, 'b-news-error__hint'))),
          el('div', { class: 'b-news-error__actions' },
            btn('Retry', { sm: true, icon: 'refresh', onClick: () => { failures = 0; backoffUntil = 0; load(true); } }),
            btn('This week', { sm: true, variant: 'ghost', icon: 'calendar', onClick: () => {
              followCalendar = true; week = null; selectedDay = null; selectedEvent = null;
              failures = 0; backoffUntil = 0; load();
            } })),
          // The notice used to say "open the TradingView calendar below" and
          // then offer nothing; the way out is a link, so it is one.
          el('a', { class: 'b-news-error__link', href: CALENDAR_URL, target: '_blank',
            rel: 'noreferrer noopener', text: 'Open the TradingView calendar ↗' })
        )
        : null),
      region('selection', selectionHost),
      region('events',
        el('div', { class: 'b-news-day-head' },
          mono(`02 // ${active ? active.fullLabel : 'THIS WEEK'}`),
          active?.isToday ? chip('TODAY', { sm: true, class: 'b-news-today' }) : null,
          el('span', { class: 'b-grow' }),
          mono(String(rows.length), 'b-news-day-head__count')),
        loading
          ? tile({ wide: true, pad: 'lg', class: 'b-news-empty' }, label('Loading the week'),
            hint('Reading the phone’s calendar cache…'))
          : rows.length
            ? rows.map((event, index) => eventCard(event, index))
            : tile({ wide: true, pad: 'lg', class: 'b-news-empty' },
              label(`No events on ${active ? active.fullLabel : 'this day'}`),
              hint('Pick another day in the week strip or relax the impact filter.'))));
    if (isDesktop()) syncSelection();
  }

  /** The inspector holds a pick until it leaves the day or is dismissed. */
  function syncSelection() {
    const rows = dayEvents(stripe(stripDays()));
    const event = rows.find((entry) => entry === selectedEvent) || null;
    if (event) showDetail(event);
    else noteSelection();
  }

  getNewsCountries().then((payload) => { if (!disposed) { countries = payload.countries || []; paint(); } }).catch(() => {});
  // Mount the loading state immediately, so week navigation stays usable even
  // while an upstream feed is slow. Keep an open calendar fresh without
  // stacking requests, and stop both the timer and request on navigation.
  load();
  const refreshTimer = window.setInterval(() => {
    if (disposed || phase === 'loading') return;
    if (Date.now() < backoffUntil) return;
    if (Date.now() - lastAttempt >= 300_000) load();
  }, 60_000);
  return { node: page, dispose: () => {
    disposed = true; ++generation; controller?.abort();
    window.clearTimeout(timeout); window.clearInterval(refreshTimer);
  } };
}
