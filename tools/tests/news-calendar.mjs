/** Browser DOM/API-contract fixtures only; no live feed or Android runtime. */
import assert from 'node:assert/strict';
import { JSDOM } from 'jsdom';
const dom = new JSDOM('<body><main></main>', { url: 'http://phone.test' });
for (const key of ['window', 'document', 'navigator', 'localStorage', 'location'])
  Object.defineProperty(globalThis, key, { value: dom.window[key], configurable: true });
const { api } = await import('../../app/src/main/assets/remote/js/api.js');
const news = (await import('../../app/src/main/assets/remote/js/views/news.js')).default;
const root = document.querySelector('main');
const calls = [];
let fail = false;
const payload = { timeZone: 'Asia/Tehran', serverTime: 1793800000000, days: Array.from({ length: 5 }, (_, i) => 1793577600000 + i * 86400000), weekOffset: 1, defaultWeekOffset: 1, from: 1793577600000, to: 1794182400000, cached: true, stale: true,
  warning: 'Showing previously saved events for this week. Refresh to request the latest calendar.',
  events: [
    { id: 'us', country: 'US', title: 'US fixture event', time: 1793700000000, importance: 1, actual: '1234.5678', forecast: '1200', previous: 'null', unit: '%' },
    { id: 'gb', country: 'GB', title: 'GB fixture event', time: 1793700000000, importance: 0 },
  ], count: 2 };
api.get = async (path) => {
  calls.push(path);
  if (path.includes('/countries')) return { countries: ['US', 'GB'] };
  if (fail) throw new Error('Calendar fetch failed: Read timed out');
  return payload;
};
const tick = () => new Promise((resolve) => setTimeout(resolve, 0));
const button = (text) => [...root.querySelectorAll('button')].find((b) => b.textContent.trim() === text);
const dispose = await news({}, root, {}); await tick();
assert(calls.includes('/api/news/events'), 'Initial week is chosen by the phone, not browser zero');
assert(!calls.some((p) => p.includes('week=0')));
assert(root.textContent.includes('+1 week(s)'));
assert(root.textContent.includes('US fixture event') && root.textContent.includes('GB fixture event'));
assert(root.textContent.includes('Showing saved calendar events'));
assert(root.querySelector('.news-notice[role="status"]'));
assert(!root.querySelector('.news-notice .state'));
assert.equal(root.querySelectorAll('.news-day').length, 5);
assert(!root.querySelector('table'));
assert.equal(root.querySelectorAll('.news-event').length, 2);
assert(root.querySelector('.news-event--released'));
assert(root.textContent.includes('1,234.568%'));
assert(root.textContent.includes('06:00 UTC-4'));
assert(root.textContent.includes('13:30'));
assert(root.querySelector('[aria-label="High importance"]'));
const select = root.querySelector('.news-country select');
assert(select.closest('label').textContent.includes('Country'));
assert.deepEqual([...select.options].map((o) => o.value), ['', 'US', 'GB']);
assert(!button('US') && !button('GB'), 'Countries are dropdown options, not chips');
const beforeFilter = calls.length;
select.value = 'US'; select.dispatchEvent(new window.Event('change'));
assert(root.textContent.includes('US fixture event'));
assert(!root.textContent.includes('GB fixture event'));
assert(root.textContent.includes('Showing saved calendar events'));
const importance = root.querySelector('.news-importance-filter select');
importance.value = 'ALL'; importance.dispatchEvent(new window.Event('change'));
assert.equal(root.querySelector('.news-country select').value, 'US');
assert.equal(calls.length, beforeFilter, 'Country/importance filtering never refetches the feed');
const country = root.querySelector('.news-country select');
country.value = ''; country.dispatchEvent(new window.Event('change'));
assert(root.textContent.includes('GB fixture event'));
fail = true;
button('Refresh calendar').click(); await tick();
assert(calls.some((p) => p.includes('week=1') && p.includes('refresh=1')));
assert(root.textContent.includes('Showing the last successful calendar'));
assert(root.textContent.includes('US fixture event'));
button('Next').click(); await tick();
assert(calls.some((p) => p.includes('week=2')));
assert(root.textContent.includes('The calendar did not answer'));
assert(!root.textContent.includes('US fixture event'), 'Never show another week as fallback');
button('Today').click(); await tick();
assert.equal(calls.at(-1), '/api/news/events', 'Today restores the phone default, including weekends');
fail = false;
payload.weekOffset = 0; payload.defaultWeekOffset = 0;
payload.serverTime = Date.parse('2026-11-04T10:00:00Z');
button('Try again').click(); await tick();
assert.equal(root.querySelectorAll('.news-day').length, 3, 'Current week starts at today, like native NewsScreen');
assert(root.querySelector('.news-day h2').textContent.includes('Wednesday'));
assert.equal(root.querySelectorAll('.news-event').length, 0, 'Past weekdays are not rendered as upcoming events');
assert(root.querySelector('.news-week-title').textContent.includes('0 events'));
dispose();
console.log('OK — country dropdown/filter persistence, phone-selected default week, explicit stale cache warning, force refresh and week-safe fallback');
