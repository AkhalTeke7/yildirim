/**
 * The bento web News page is the phone's `BentoNewsScreen`, element for element.
 *
 * The two surfaces had drifted: the web showed a `Week NN` label with a row of
 * "This week"/"Refresh"/day *chips* and a separate Filters card of two selects,
 * while the phone shows a violet `01 // WEEK` card with the Monday–Sunday range
 * and seven day *pills*, two pill filters under it, a `02 // EEE · MMM d`
 * section header with a TODAY chip and the day's count, and event cards whose
 * three inset boxes print `—` for a blank. The phone is the design source, so
 * this test drives the web view at handset width and asserts that anatomy —
 * then does the same at desktop width, where the detail column must stay.
 *
 * npm install --no-save --package-lock=false jsdom@24
 */
import assert from 'node:assert/strict';
import {JSDOM} from 'jsdom';

const dom = new JSDOM('<!doctype html><html><body><main></main></body></html>',
  {url: 'http://phone.test', pretendToBeVisual: true});
for (const key of ['window', 'document', 'Node', 'HTMLElement', 'Element', 'Event', 'MutationObserver',
  'localStorage', 'location', 'navigator', 'NodeFilter', 'SVGElement']) {
  Object.defineProperty(globalThis, key, {value: dom.window[key], configurable: true});
}
globalThis.requestAnimationFrame = (fn) => setTimeout(fn, 0);
globalThis.cancelAnimationFrame = clearTimeout;
globalThis.ResizeObserver = class { observe() {} unobserve() {} disconnect() {} };

/** Handset first, then the same page as a desktop. */
let desktop = false;
window.matchMedia = (query) => ({
  matches: desktop && /min-width: (721|1024)px/.test(query),
  media: query, addEventListener() {}, removeEventListener() {},
});

const MONDAY = Date.UTC(2026, 10, 30);
const HOUR = 3_600_000;

function fixture() {
  const events = [
    {id: 'e0', country: 'KR', title: 'Industrial Output YY', time: MONDAY + 10 * HOUR,
      importance: 0, actual: null, forecast: '1.2', previous: '2.4', period: 'Oct. 2026', unit: '%'},
    {id: 'e1', country: 'KR', title: 'Trade Balance', time: MONDAY + 11 * HOUR,
      importance: 1, actual: '3.1', forecast: '2.8', previous: '1.9', period: 'Nov. 2026', unit: 'B'},
    {id: 'e2', country: 'JP', title: 'Retail Sales MM', time: MONDAY + 26 * HOUR,
      importance: 0, actual: '0.4', forecast: '0.2', previous: '−0.1', period: 'Oct. 2026', unit: '%'},
  ];
  return {
    payload: {
      timeZone: 'Asia/Tehran', serverTime: MONDAY + HOUR, weekOffset: 0, defaultWeekOffset: 0,
      days: Array.from({length: 7}, (_, index) => MONDAY + index * 24 * HOUR),
      from: MONDAY, to: MONDAY + 6 * 24 * HOUR,
      events, count: events.length, stale: false,
    },
    events,
  };
}

const {api} = await import('../../app/src/main/assets/remote/js/api.js');
const newsView = (await import('../../app/src/main/assets/remote/js/bento/views/news.js')).default;

async function mount() {
  const {payload, events} = fixture();
  api.get = async (path) => (path.includes('/countries')
    ? {countries: ['KR', 'JP', 'US']}
    : payload);
  const view = await newsView({params: {}, toast() {}, closeSheet() {}});
  await new Promise((resolve) => setTimeout(resolve, 60));
  return {view, payload, events};
}

const text = (node) => node.textContent.replace(/\s+/g, ' ').trim();
const all = (root, selector) => [...root.querySelectorAll(selector)];

// --------------------------------------------------------- 1. the phone, exactly
const phone = await mount();
const page = phone.view.node;

const week = page.querySelector('.b-news-week-card');
assert(week, 'the week card must exist');
assert(week.classList.contains('b-tile--violet'), 'the week card is the phone\'s violet card');
assert.equal(text(week.querySelector('.b-news-week__kicker')), '01 // WEEK',
  'the week card is numbered `01 // WEEK`, like the phone');
assert.equal(text(week.querySelector('.b-news-week__range')), 'Nov 30 – Dec 6, 2026',
  'the range is the phone\'s Monday–Sunday rangeLabel, in UTC calendar days');
const status = text(week.querySelector('.b-news-week__status'));
assert.match(status, /^\d+ events · Asia\/Tehran · (syncing|up to date|saved copy|unavailable)$/,
  `the week hint is "<n> events · <tz> · <status>", not a visible/fetched tally — got "${status}"`);
assert(status.startsWith('3 events'), 'the hint counts the filtered week, not the loaded rows');

const pills = all(week, '.b-news-week__day');
assert.equal(pills.length, 7, 'the phone\'s strip is exactly seven day pills');
assert.deepEqual(pills.map((pill) => text(pill.querySelector('.b-news-week__dow'))),
  ['MON', 'TUE', 'WED', 'THU', 'FRI', 'SAT', 'SUN'], 'the pills run Monday → Sunday');
assert.deepEqual(pills.map((pill) => text(pill.querySelector('.b-news-week__num'))),
  ['30', '1', '2', '3', '4', '5', '6'], 'the pills carry the day numbers');
const selected = all(week, '.b-news-week__day.is-active');
assert.equal(selected.length, 1, 'exactly one pill is the accent-selected day');
assert.equal(text(selected[0].querySelector('.b-news-week__dow')), 'MON', 'today is the pill selected on open');
assert.equal(text(selected[0].querySelector('.b-news-week__num')), '30');

const filters = all(page, '.b-news-pills');
assert.equal(filters.length, 1, 'the two filters are one pill row, not a Filters tile');
const [impactPill, countryPill] = all(page, '.b-news-pill');
assert(impactPill.classList.contains('b-news-pill--impact'), 'the impact filter is the first pill');
assert(text(impactPill).includes('IMP'), 'the impact pill is labelled `IMP`, like the phone');
assert(text(impactPill).includes('MEDIUM+'), 'the default impact bucket is MEDIUM+');
assert(text(impactPill).includes('3'), 'the impact pill carries the filtered count');
assert(countryPill.classList.contains('b-news-pill--country'), 'the country filter is the second pill');
assert(text(countryPill).includes('All countries'), 'the country pill starts at All countries');
assert(!page.querySelector('.b-news-filters'), 'the old Filters card and its two selects are gone');

const head = page.querySelector('.b-news-day-head');
assert(head, 'the day section keeps the phone\'s header');
assert.equal(text(head.querySelector('.b-mono')), '02 // MON · NOV 30',
  'the header is `02 // EEE · MMM d` on one line, not `NN // DOW` plus a separate date');
assert.equal(text(head.querySelector('.b-news-today')), 'TODAY', 'today carries the phone\'s TODAY chip');
assert.equal(text(head.querySelector('.b-news-day-head__count')), '2',
  'the header counts the events of the selected day');

const cards = all(page, '.b-news-event');
assert.equal(cards.length, 2, 'only the selected day\'s cards are drawn, like the phone');
assert(cards[0].classList.contains('b-tile--navy'), 'a quiet event keeps the phone\'s tone rotation');
assert(cards[1].classList.contains('b-tile--plum'), 'a high-impact event is toned plum');
assert(cards.every((card) => card.classList.contains('b-tile--click')), 'each card opens its detail');

const first = cards[0];
assert.match(text(first.querySelector('.b-news-event__time')), /^\d{2}:\d{2}$/,
  'the card opens with the big local time');
assert.equal(text(first.querySelector('.b-news-event__time')), '13:30',
  'the big time is the phone\'s local clock (Asia/Tehran)');
assert.equal(text(first.querySelector('.b-news-event__utc')), '10:00 UTC',
  'under it sits the `HH:mm UTC` line');
assert(text(first).includes('Industrial Output YY'), 'the title is the card\'s headline');
assert(text(first).includes('Oct. 2026 · %'), 'period and unit meet in the phone\'s `period · unit` hint');
const boxes = all(first, '.b-news-event__value');
assert.deepEqual(boxes.map((box) => text(box.querySelector('.b-news-event__value-key'))),
  ['ACTUAL', 'FORECAST', 'PREVIOUS'], 'three inset boxes, in the phone\'s order');
assert.deepEqual(boxes.map((box) => text(box.querySelector('.b-news-event__value-num'))),
  ['—', '1.2', '2.4'], 'a blank actual prints `—`, never `null`');
assert.equal(text(cards[1].querySelector('.b-news-pill, .b-news-event__country')), 'KR',
  'the country chip is the card\'s only badge');
assert(first.querySelector('.b-news-impact'), 'impact bars stay on the card');
assert.equal(all(first, '.b-news-impact > i.is-on').length, 2,
  'importance 0 draws two of the three signal bars, as the phone does');

// ------------------------------------------------------ 2. the strip drives it
pills[1].click();
assert.equal(text(page.querySelector('.b-news-day-head .b-mono')), '02 // TUE · DEC 1',
  'picking a pill moves the day section');
assert.equal(text(page.querySelector('.b-news-day-head__count')), '1');
assert.equal(all(page, '.b-news-event').length, 1, 'the section shows that day\'s events only');
pills[3].click();
assert.equal(text(page.querySelector('.b-news-day-head .b-mono')), '02 // THU · DEC 3');
const empty = page.querySelector('.b-news-empty');
assert(empty, 'an empty day still draws the phone\'s empty card');
assert(text(empty).includes('No events on THU · DEC 3'), 'the empty card names the day');
assert(text(empty).includes('Pick another day in the week strip'),
  'the empty copy points at the week strip and the impact filter');
pills[0].click();

// ----------------------------------------------------- 3. the two pill sheets
impactPill.click();
const impactRows = all(document.body, '.b-news-sheet-row');
assert.deepEqual(impactRows.map((row) => text(row.querySelector('.b-news-sheet-row__label'))),
  ['All events', 'Medium+', 'High impact only'], 'the impact sheet uses the phone\'s three buckets');
assert(impactRows[1].classList.contains('is-active'), 'the live bucket is ticked');
assert.equal(impactRows[1].getAttribute('aria-pressed'), 'true', 'the selected option exposes pressed state');
assert.equal(impactRows[1].children[0].classList.contains('b-news-sheet-row__check'), true,
  'the selection mark is the leading option element');
assert.equal(impactRows[1].children[1].classList.contains('b-news-sheet-row__label'), true,
  'the option label follows the leading selection mark');
for (const row of [impactRows[0], impactRows[2]]) {
  assert.equal(row.getAttribute('aria-pressed'), 'false', 'unselected options expose pressed state');
  assert(row.querySelector('.b-news-sheet-row__check.is-empty'), 'unselected options reserve the leading mark slot');
  assert.equal(row.querySelector('.b-news-sheet-row__check svg'), null, 'unselected rows have no visible tick');
}
const impactTick = impactRows[1].querySelector('.b-news-sheet-row__check svg');
assert(impactTick, 'the tick is a real check glyph');
assert.equal(impactTick.getAttribute('width'), '36', 'impact filter tick is 36px wide');
assert.equal(impactTick.getAttribute('height'), '36', 'impact filter tick is 36px high');
assert.equal(impactTick.getAttribute('viewBox'), '0 0 52 52', 'impact filter tick uses the 52x52 flower viewBox');
assert.equal(impactTick.querySelectorAll('g[fill="#B9E92B"] > circle').length, 9, '8 outer petals + 1 center circle');
assert.equal(impactTick.querySelector('path')?.getAttribute('d'), 'M16 27l7 7 14-15', 'tick checkmark path');
impactRows[2].click();
assert(text(page.querySelector('.b-news-week__status')).startsWith('1 events'),
  'High impact only filters the week count');
assert.equal(all(page, '.b-news-event').length, 1, 'and the day list');
assert(all(page, '.b-news-event')[0].classList.contains('b-tile--plum'),
  'the survivor is the high-impact event');
assert(text(all(page, '.b-news-pill')[0]).includes('HIGH'), 'the pill reads back the chosen bucket');

all(page, '.b-news-pill')[1].click();
const countryOptionRows = all(document.body, '.b-news-sheet-row');
const countryRows = countryOptionRows.map((row) => text(row.querySelector('.b-news-sheet-row__label')));
assert.equal(countryRows[0], 'All countries', 'the country sheet starts with all countries');
assert(countryRows.includes('Japan (JP)'), 'and spells the code out the way the phone does');
assert(countryRows.includes('United States (US)'), 'for every code `/api/news/countries` returned');
assert.equal(countryOptionRows[0].children[0].classList.contains('b-news-sheet-row__check'), true,
  'the country selection mark leads its option');
assert.equal(countryOptionRows[0].children[1].classList.contains('b-news-sheet-row__label'), true,
  'the country label follows the leading selection mark');
assert.equal(countryOptionRows[0].getAttribute('aria-pressed'), 'true', 'All countries is initially selected');
const us = countryOptionRows
  .find((row) => text(row).includes('(US)'));
us.click();
assert.equal(all(page, '.b-news-event').length, 0, 'a country with no event empties the day');
assert(text(page.querySelector('.b-news-week__status')).startsWith('0 events'));
phone.view.dispose?.();

// ----------------------------------------------- 4. desktop keeps the inspector
desktop = true;
document.body.innerHTML = '';
const wide = await mount();
const widePage = wide.view.node;
assert(widePage.querySelector('.b-news-week'), 'the week strip is drawn at desktop width too');
assert(widePage.querySelector('.b-news-day-head'), 'and the `02 //` header with it');
const selection = widePage.querySelector('.b-news-selection');
assert(selection, 'the desktop detail column survives the rewrite');
assert(!document.body.querySelector('.b-sheet'), 'desktop opens no sheet on mount');
assert.equal(all(widePage, '.b-news-event').length, 2, 'the calendar column keeps the selected day');
assert(selection.textContent.includes('Select an event'), 'the inspector waits for a pick, as before');
all(widePage, '.b-news-event')[0].click();
assert(selection.textContent.includes('Industrial Output YY'), 'clicking a card fills the inspector');
assert(selection.textContent.includes('ACTUAL'), 'with the phone\'s three value boxes');
assert(selection.textContent.includes('—'), 'and the em dash for a blank actual');
all(widePage, '.b-news-event')[1].click();
assert(selection.textContent.includes('Trade Balance'), 'another card swaps the inspector');
assert(selection.textContent.includes('3.1'), 'and shows its released value');
assert(all(widePage, '[data-event]').some((card) => card.classList.contains('is-selected')),
  'the chosen card is marked in the feed');
selection.querySelector('.b-btn')?.click();
assert(selection.textContent.includes('Select an event'), 'Close empties the inspector again');
assert(!all(widePage, '[data-event]').some((card) => card.classList.contains('is-selected')),
  'and the dismissed card does not immediately reselect');
wide.view.dispose?.();

// -------------------------------------- 5. the failure path stays the phone's
// The week cache is module-level, so a second mount of the same week can fail
// the request and still hold the saved copy: the plum card keeps its Retry and
// This week actions, and the week hint says so.
desktop = false;
api.get = async () => { throw new Error('Feed offline'); };
const failed = await newsView({params: {}, toast() {}, closeSheet() {}});
await new Promise((resolve) => setTimeout(resolve, 60));
const errorCard = failed.node.querySelector('.b-news-error');
assert(errorCard, 'a failed refresh still draws the phone\'s plum calendar card');
assert(errorCard.classList.contains('b-tile--plum'), 'and it is toned plum');
assert(text(errorCard).includes('Calendar unreachable'), 'with the phone\'s title');
assert(text(errorCard).includes('Showing the saved copy for this week.'),
  'and the stale-copy explanation, not a bare error');
const errorButtons = [...errorCard.querySelectorAll('.b-news-error__actions .b-btn')];
assert.equal(errorButtons.length, 2, 'Retry and This week stay reachable');
assert.deepEqual(errorButtons.map((button) => button.textContent.trim()), ['Retry', 'This week'],
  'and both labels are whole — the old row clipped "This week" to "This w…"');
const calendarLink = errorCard.querySelector('.b-news-error__link');
assert(calendarLink, 'the notice\'s promise of the TradingView calendar is a real link');
assert.equal(calendarLink.getAttribute('href'), 'https://www.tradingview.com/economic-calendar/');
assert.equal(calendarLink.getAttribute('target'), '_blank');
assert(text(failed.node.querySelector('.b-news-week__status')).includes('saved copy'),
  'the week hint says the week is a saved copy, as the phone does');
assert.equal(all(failed.node, '.b-news-event').length, 2, 'the saved copy is still drawn');
assert.equal(text(failed.node.querySelector('.b-news-week__range')), 'Nov 30 – Dec 6, 2026',
  'and the week is still the week that was asked for');
failed.dispose?.();

console.log('OK — bento news follows the phone: 01 // WEEK + 7 day pills, pill filters, '
  + '02 // day header with TODAY, big time over UTC, and three inset value boxes');
