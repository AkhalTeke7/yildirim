/** npm install --no-save --package-lock=false jsdom@24
 * node tools/tests/bento-equity-hero.mjs */
import assert from 'node:assert/strict';
import { JSDOM } from 'jsdom';

const dom = new JSDOM('<!doctype html><html><body></body></html>', { url: 'http://phone.test' });
for (const key of ['window', 'document', 'Node', 'HTMLElement', 'location', 'localStorage']) {
  globalThis[key] = dom.window[key];
}
let observed, disconnected = false;
globalThis.ResizeObserver = class {
  constructor(cb) { this.cb = cb; observed = this; }
  observe(node) { this.node = node; }
  disconnect() { disconnected = true; }
  resize(width, height) { this.cb([{ contentRect: { width, height } }]); }
};

const { equityModel, createEquityChart } = await import('../../app/src/main/assets/remote/js/bento/journal-equity.js');
const trade = (id, date, time, result, pnl) => ({
  id, journalDate: date, createdAt: time, result, pnl,
  pair: `Pair ${id}`, direction: id % 2 ? 'Long' : 'Short',
});
const rows = [
  trade(3, '2026-11-19', 30, 'LOSS', '-2'), trade(1, '2026-11-18', 10, 'WIN', '3'),
  trade(2, '2026-11-19', 20, 'OPEN', '999'), trade(4, '2026-11-19', 40, 'WIN', '1'),
  trade(5, '2026-11-19', 50, 'BE', '0'), trade(6, '2026-11-19', 60, 'WIN', '2'),
  trade(7, '2026-11-19', 70, 'LOSS', '-1'),
];
const model = equityModel(rows);
assert.deepEqual(model.points.map(point => point.date), ['2026-11-18', '2026-11-19']);
assert.deepEqual(model.points.map(point => point.tradeCount), [1, 6]);
assert.deepEqual(model.points.map(point => point.value), [3, 0]);
assert.deepEqual(model.points.map(point => point.cumulative), [3, 3]);
assert.deepEqual(model.points.map(point => point.outcome), ['WIN', 'BE']);
assert.deepEqual(model.days.get('2026-11-19').map(point => point.trade.id), [2, 3, 4, 5, 6, 7]);
assert.equal(model.days.get('2026-11-19').find(point => point.trade.id === 7).rank, 1);
assert.equal(model.tradeCount, 7);
assert.equal(model.won, 6);
assert.equal(model.lost, -3);
assert.equal(model.total, 3);
assert.equal(model.winRate, 60);
assert.equal(model.noResult, 2);
const mixedDay = equityModel([
  trade(1, '2026-01-01', 1, 'WIN', '1'),
  trade(2, '2026-01-01', 2, 'LOSS', '-1'),
  trade(3, '2026-01-01', 3, 'LOSS', '-1'),
]);
assert.equal(mixedDay.points.length, 1, 'multiple trades on one date share one point');
assert.equal(mixedDay.points[0].value, -1, 'the daily point uses the day net');
assert.equal(mixedDay.points[0].tradeCount, 3);
assert.equal(mixedDay.winRate, 33);
assert.equal(equityModel([]).winRate, null);
const single = equityModel([trade(9, '2026-01-01', 1, 'LOSS', '-2')]);
assert.equal(single.total, -2);
assert.equal(single.points.length, 1);

let opened = null;
const chart = createEquityChart(model, (row, rank) => { opened = [row.id, rank]; });
document.body.append(chart.node);
const plot = chart.node.querySelector('.b-equity__plot');
const svg = plot.querySelector('svg');
const tip = plot.querySelector('.b-equity__tooltip');
Object.defineProperties(plot, { clientWidth: { value: 600 }, clientHeight: { value: 270 } });
Object.defineProperty(tip, 'scrollHeight', { value: 210 });
svg.getBoundingClientRect = () => ({ left: 0, width: 600 });
observed.resize(600, 270);

assert.equal(svg.querySelectorAll('.b-equity__point').length, 2, 'one marker per day');
assert.equal(svg.querySelectorAll('.b-equity__point.is-win').length, 1);
assert.equal(svg.querySelectorAll('.b-equity__point.is-loss').length, 0, 'the mixed day nets to flat');
assert.equal(svg.querySelectorAll('.b-equity__point.is-neutral').length, 1);
assert.equal(tip.tabIndex, 0, 'the scrollable panel can receive keyboard focus');
assert(!tip.classList.contains('is-visible'));
svg.dispatchEvent(new window.MouseEvent('pointermove', { bubbles: true, clientX: 200, clientY: 100 }));
assert(!tip.classList.contains('is-visible'), 'blank plot must not activate a point');

const last = svg.querySelectorAll('.b-equity__point')[1];
last.dispatchEvent(new window.MouseEvent('pointerenter'));
assert(tip.classList.contains('is-visible'), 'hovering a daily marker activates it');
const touchLeave = new window.Event('pointerleave');
Object.defineProperty(touchLeave, 'pointerType', { value: 'touch' });
plot.dispatchEvent(touchLeave);
await new Promise(resolve => setTimeout(resolve, 210));
assert(tip.classList.contains('is-visible'), 'touch pointerleave must not close the scrollable panel');
last.focus();
assert(tip.classList.contains('is-visible'));
assert.equal(tip.getAttribute('aria-hidden'), 'false');
assert(tip.getAttribute('aria-label').includes('Scroll to review every trade'));
assert(tip.textContent.includes('2026-11-19'));
assert(tip.textContent.includes('6 trades'));
assert(tip.textContent.includes('Scroll to see all trades'));
assert.equal(tip.querySelectorAll('.b-equity__trade').length, 6, 'all trades are rendered, not truncated');
for (let id = 2; id <= 7; id++) assert(tip.textContent.includes(`Pair ${id}`));
assert(!tip.textContent.includes('more'), 'there is no hidden-trade count');
assert(tip.textContent.includes('DAY +0.00%'));
assert(tip.textContent.includes('TOTAL +3.00%'));
assert(Number.parseFloat(tip.style.left) + 270 < 590, 'tooltip flips away from right edge');
assert.equal(last.querySelector('circle:not(.b-equity__hit)').getAttribute('r'), '8');
last.dispatchEvent(new window.MouseEvent('click', { bubbles: true }));
assert.equal(opened, null, 'selecting a day does not open an arbitrary trade');
last.dispatchEvent(new window.KeyboardEvent('keydown', { key: 'Enter', bubbles: true }));
assert.equal(opened, null, 'Enter selects the day rather than a single trade');
assert.equal(document.activeElement, tip, 'keyboard activation moves into the scrollable day list');

tip.querySelectorAll('.b-equity__trade')[5].dispatchEvent(new window.MouseEvent('click', { bubbles: true }));
assert.deepEqual(opened, [7, 1], 'a row opens its own trade and rank');
tip.scrollTop = 80;
last.dispatchEvent(new window.KeyboardEvent('keydown', { key: 'ArrowLeft', bubbles: true }));
assert.equal(document.activeElement, svg.querySelectorAll('.b-equity__point')[0]);
assert.equal(tip.scrollTop, 0, 'changing days resets the tooltip scroll position');
chart.dispose();
assert(disconnected);
const empty = createEquityChart(equityModel([]), () => {});
assert(empty.node.textContent.includes('No trades match'));
empty.dispose();
console.log('OK — daily nodes, day net P&L, scrollable full trade lists, rank/open, keyboard, markers and empty data');
