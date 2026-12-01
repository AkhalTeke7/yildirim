/** npm install --no-save --package-lock=false jsdom@24
 * node tools/tests/bento-calendar-board.mjs
 *
 * The Analyze › Calendar board: header, nav, result fills, trend marks, the
 * WEEK column, the legend, and the pick ring with its status line — the
 * structure the stylesheet in bento.css ("Trading calendar") is written for.
 * Native twin: BentoCalendarBoard in BentoFigures.kt. */
import assert from 'node:assert/strict';
import { JSDOM } from 'jsdom';
const dom = new JSDOM('<!doctype html><html><body></body></html>', { url: 'http://phone.test', pretendToBeVisual: true });
for (const name of ['window', 'document', 'Node', 'location', 'localStorage', 'HTMLElement', 'Element', 'CustomEvent']) globalThis[name] = dom.window[name];
window.matchMedia = () => ({ matches: false, addEventListener() {}, removeEventListener() {} });
globalThis.requestAnimationFrame = window.requestAnimationFrame.bind(window);
globalThis.cancelAnimationFrame = window.cancelAnimationFrame.bind(window);
globalThis.getComputedStyle = window.getComputedStyle.bind(window);
const { api } = await import('../../app/src/main/assets/remote/js/api.js');

// Results land in the current month so "today" and the eyebrow are exercised too.
const now = new Date();
const pad = (n) => String(n).padStart(2, '0');
const date = (day) => `${now.getFullYear()}-${pad(now.getMonth() + 1)}-${pad(day)}`;
const inMonth = (day) => day <= new Date(now.getFullYear(), now.getMonth() + 1, 0).getDate();
const trades = [];
const daily = [];
const seed = (day, pnl, count) => {
  if (!inMonth(day)) return;
  daily.push({ date: date(day), pnl, count });
  for (let i = 0; i < count; i += 1) trades.push({ id: trades.length + 1, pair: `Pair ${i}`, result: pnl < 0 ? 'LOSS' : 'WIN', direction: 'Long', strategy: 'Breakout', journal: 'live', pnl: String(pnl / count), journalDate: date(day) });
};
seed(5, 1.5, 2); seed(7, 12345.67, 1); seed(9, -3.25, 1); seed(12, 0, 1); seed(20, 4.5, 3);
api.get = async (path) => {
  if (path.startsWith('/api/journal/trades')) return { trades };
  if (path.startsWith('/api/journal/stats')) return { daily, tradeIds: trades.map((t) => t.id) };
  if (path.startsWith('/api/journal/folders')) return { folders: [{ id: 'live', name: 'Live' }] };
  if (path.startsWith('/api/journal/strategies')) return { strategies: ['Breakout'] };
  if (path.startsWith('/api/journal/pairs')) return { pairs: ['Pair 0'] };
  throw Error(path);
};
const ctx = { on: () => () => {}, go() {}, parts: ['calendar'], toast(message) { throw Error(message); } };
const { default: analysis } = await import('../../app/src/main/assets/remote/js/bento/views/analysis.js');
const view = await analysis(ctx);
document.body.append(view.node);
const page = view.node;
const $ = (selector) => page.querySelector(selector);
const $$ = (selector) => [...page.querySelectorAll(selector)];
const dayCell = (day) => $$('.b-calendar__day').find((cell) => cell.querySelector('.b-calendar__date')?.textContent === String(day));
const monthName = now.toLocaleString('en', { month: 'long' });

// Header: eyebrow, "Month YYYY" with the year as its own span, and the two nav buttons.
assert.equal($('[role="tab"][aria-selected="true"]').textContent, 'Calendar');
assert.equal($('.b-calendar__title h2').textContent, `${monthName} ${now.getFullYear()}`);
assert.equal($('.b-calendar__year').textContent, String(now.getFullYear()));
assert.match($('.b-calendar__eyebrow').textContent, new RegExp(`^CALENDAR · TODAY ${now.getDate()}$`));
const prev = $('[aria-label="Previous month"]'), next = $('[aria-label="Next month"]');
assert(prev.classList.contains('b-calendar__nav') && prev.classList.contains('b-calendar__nav--prev'));
assert(next.classList.contains('b-calendar__nav--next'));
assert.equal(prev.dataset.focusKey, 'month-previous');
assert.equal(next.dataset.focusKey, 'month-next');
assert(prev.querySelector('svg') && next.querySelector('svg'), 'nav buttons carry a chevron glyph');

// Grid: weekday header, a cell per day, and the WEEK column.
assert.deepEqual($$('.b-calendar__weekday').map((node) => node.textContent), ['MON', 'TUE', 'WED', 'THU', 'FRI', 'SAT', 'SUN', 'WEEK']);
const totalDays = new Date(now.getFullYear(), now.getMonth() + 1, 0).getDate();
const mondayOffset = (new Date(now.getFullYear(), now.getMonth(), 1).getDay() + 6) % 7;
const weekCount = Math.ceil((mondayOffset + totalDays) / 7);
assert.equal($$('.b-calendar__day:not(.b-calendar__day--blank)').length, totalDays);
assert.equal($$('.b-calendar__day--blank').length, weekCount * 7 - totalDays);
assert.equal($$('.b-calendar__week').length, weekCount);

// Result fills follow the tone, and a decided day wears a direction mark.
if (inMonth(20)) { assert(dayCell(20).classList.contains('is-big-win')); assert(dayCell(20).querySelector('.b-calendar__trend.is-up')); }
if (inMonth(5)) { assert(dayCell(5).classList.contains('is-win')); assert.equal(dayCell(5).querySelector('.b-calendar__pnl').textContent, '+1.5%'); }
if (inMonth(7)) { assert.equal(dayCell(7).querySelector('.b-calendar__pnl').textContent, '+12.3K%'); assert.match(dayCell(7).getAttribute('aria-label'), /\+12345\.67%/); }
if (inMonth(9)) { assert(dayCell(9).classList.contains('is-loss')); assert(dayCell(9).querySelector('.b-calendar__trend.is-down')); assert(!dayCell(9).querySelector('.b-calendar__trend.is-up')); }
if (inMonth(12)) { assert(dayCell(12).classList.contains('is-flat')); assert(!dayCell(12).querySelector('.b-calendar__trend'), 'a flat day has no arrow'); }
const todayCell = $('.b-calendar__day.is-today');
assert(todayCell, 'the current month marks today');
assert.equal(todayCell.querySelector('.b-calendar__today').textContent, 'TODAY');
const untraded = $$('.b-calendar__day:not(.b-calendar__day--blank)').find((cell) => !/is-(big-win|win|loss|flat)/.test(cell.className));
assert(untraded && !untraded.querySelector('.b-calendar__pnl') && !untraded.querySelector('.b-calendar__trend'), 'a day without results stays empty');
const firstWeek = $('.b-calendar__week');
assert.equal(firstWeek.querySelector('.b-calendar__week-label').textContent, 'W1');

// Legend and the resting status line.
assert.deepEqual($$('.b-calendar__legend-item').map((node) => node.textContent), ['BIG WIN', 'WIN', 'LOSS', 'FLAT']);
assert.deepEqual($$('.b-calendar__legend-item i').map((node) => node.className), ['is-big-win', 'is-win', 'is-loss', 'is-flat']);
const status = $('.b-calendar__hint');
assert.equal(status.getAttribute('aria-live'), 'polite');
assert.equal(status.textContent, 'Select a day to open its dossiers.');

// A pick rings the day, flips aria-pressed, and the status says what the day holds.
if (inMonth(5)) {
  dayCell(5).click();
  assert(dayCell(5).classList.contains('is-picked'));
  assert.equal(dayCell(5).getAttribute('aria-pressed'), 'true');
  assert($$('.b-calendar__day.is-picked').every((cell) => cell === dayCell(5)), 'only one day is picked');
  assert.equal(status.textContent, `${monthName.slice(0, 3)} 5 · +1.50% · 2 trades`);
}
// Changing month clears the pick and keeps focus on the pressed control.
prev.focus();
prev.click();
assert.equal($$('.b-calendar__day.is-picked').length, 0);
assert.equal($('.b-calendar__day.is-today'), null, 'another month has no today');
assert.equal(document.activeElement.getAttribute('aria-label'), 'Previous month');
assert.equal($('.b-calendar__hint').textContent, 'Select a day to open its dossiers.');
next.click();
assert.equal($('.b-calendar__title h2').textContent, `${monthName} ${now.getFullYear()}`);
assert($('.b-calendar__day.is-today'), 'back on the current month, today is marked again');

// The stylesheet carries the board the markup above is written for.
const css = await import('node:fs').then((fs) => fs.readFileSync(new URL('../../app/src/main/assets/remote/styles/bento.css', import.meta.url), 'utf8'));
for (const selector of ['.b-calendar__nav--next', '.b-calendar__board', '.b-calendar__trend', '.b-calendar__today', '.b-calendar__day.is-picked', '.b-calendar__week.is-empty', '.b-calendar__year']) {
  assert(css.includes(selector), `bento.css styles ${selector}`);
}
view.dispose();
console.log('OK — Analyze calendar board: header, nav, fills, trend marks, WEEK column, legend, pick ring');
