/** npm install --no-save --package-lock=false jsdom@24
 * node tools/tests/bento-journal-filter-bar.mjs */
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { JSDOM } from 'jsdom';
const dom = new JSDOM('<!doctype html><html><body></body></html>', { url: 'http://phone.test' });
for (const name of ['window', 'document', 'Node', 'location', 'localStorage']) globalThis[name] = dom.window[name];
window.matchMedia = () => ({ matches: false, addEventListener() {}, removeEventListener() {} });
const { api } = await import('../../app/src/main/assets/remote/js/api.js');
const calls = [];
api.get = async path => {
  calls.push(path);
  if (path.startsWith('/api/journal/trades')) return { trades: [
    { id: 1, pair: 'Gold', result: 'WIN', direction: 'Long', strategy: 'Breakout', journal: 'live', pnl: '3', journalDate: '2026-11-27' },
    { id: 2, pair: 'Silver', result: 'LOSS', direction: 'Short', strategy: 'Swing', journal: 'backtest', pnl: '-1', journalDate: '2026-11-27' },
  ] };
  if (path.startsWith('/api/journal/stats')) return {};
  if (path.startsWith('/api/journal/folders')) return { folders: [{id:'live',name:'Live'}, {id:'backtest',name:'Backtest'}] };
  if (path.startsWith('/api/journal/strategies')) return { strategies: ['Breakout', 'Swing'] };
  if (path.startsWith('/api/journal/pairs')) return { pairs: ['Gold','Silver'] };
  throw Error(path);
};
const ctx = { on: () => () => {}, go() {}, parts: [], toast(message) { throw Error(message); } };
const { default: journal } = await import('../../app/src/main/assets/remote/js/bento/views/journal.js');
const journalView = await journal(ctx); document.body.append(journalView.node);
let bar = () => journalView.node.querySelector('.b-filter-bar');
assert.deepEqual([...bar().querySelectorAll('select')].map(el => el.getAttribute('aria-label')), ['Pair', 'Outcome', 'Strategy']);
let search = bar().querySelector('input'); search.focus(); search.value = 'Gold'; search.dispatchEvent(new dom.window.Event('input', { bubbles: true }));
assert.equal(journalView.node.querySelectorAll('.b-journal-card').length, 1);
assert.equal(document.activeElement.value, 'Gold', 'search focus and text survive repaint');
search = bar().querySelector('input'); search.value = ''; search.dispatchEvent(new dom.window.Event('input', { bubbles: true }));
let select = bar().querySelector('[aria-label="Outcome"]'); select.value = 'LOSS'; select.dispatchEvent(new dom.window.Event('change', { bubbles: true }));
assert.equal(journalView.node.querySelectorAll('.b-journal-card').length, 1);
assert(journalView.node.querySelector('.b-journal-card').textContent.includes('Silver'));
assert.deepEqual([...journalView.node.querySelectorAll('.b-journal-filter-area__extra select')].map(el => el.getAttribute('aria-label')), ['Direction', 'Sort']);
select = journalView.node.querySelector('[aria-label="Direction"]'); select.value = 'Short'; select.dispatchEvent(new dom.window.Event('change', { bubbles: true }));
assert.equal(journalView.node.querySelectorAll('.b-journal-card').length, 1);
assert.equal(journalView.node.querySelector('[aria-label="Direction"]').value, 'Short');
dom.window.HTMLDialogElement.prototype.showModal = function () { this.open = true; };
dom.window.HTMLDialogElement.prototype.close = function () { this.open = false; };
journalView.node.querySelector('button[aria-label="From: Choose date"]').click();
const calendar = journalView.node.querySelector('dialog[open]');
for (const [label,value] of [['Year','2026'],['Month','11']]) {
  const control = calendar.querySelector(`select[aria-label="${label}"]`);
  control.value = value; control.dispatchEvent(new dom.window.Event('change'));
}
calendar.querySelector('[aria-label="2026-11-28"]').click();
assert.equal(journalView.node.querySelectorAll('.b-journal-card').length, 0, 'date bound filters the records');
[...journalView.node.querySelectorAll('button')].find(node => node.textContent === 'Clear filters').click();
assert.equal(journalView.node.querySelectorAll('.b-journal-card').length, 2, 'clear resets dates and the other filters');
journalView.dispose(); journalView.node.remove();
const { default: analysis } = await import('../../app/src/main/assets/remote/js/bento/views/analysis.js');
const av = await analysis(ctx); document.body.append(av.node);
assert.equal(av.node.querySelectorAll('.b-filter-bar select').length, 3);
assert(!av.node.querySelector('[aria-label="Back"]'), 'analysis has no back button');
assert.equal(av.node.querySelector('[role="tab"][aria-selected="true"]').textContent, 'Overview');
av.node.querySelector('[data-focus-key="tab-calendar"]').click();
assert.equal(av.node.querySelector('[role="tab"][aria-selected="true"]').textContent, 'Calendar');
av.node.querySelector('[data-focus-key="range-7"]').click();
await new Promise(resolve => setTimeout(resolve, 0));
assert(calls.some(path => path.includes('/api/journal/stats?') && path.includes('days=7')));
select = av.node.querySelector('.b-filter-bar [aria-label="Pair"]'); select.value = 'Gold'; select.dispatchEvent(new dom.window.Event('change', { bubbles:true }));
await new Promise(resolve => setTimeout(resolve, 0));
assert(calls.some(path => path.includes('/api/journal/stats?') && path.includes('pair=Gold')));
search = av.node.querySelector('.b-filter-bar input'); search.focus(); search.value = 'breakout'; search.dispatchEvent(new dom.window.Event('input', { bubbles:true }));
await new Promise(resolve => setTimeout(resolve, 350));
assert(calls.some(path => path.includes('/api/journal/stats?') && path.includes('search=breakout')));
assert.equal(document.activeElement.value, 'breakout');
av.dispose();
const native = readFileSync(new URL('../../app/src/main/java/com/pricealert/dossier/ui/bento/BentoToolScreens.kt', import.meta.url), 'utf8');
assert(native.includes('rangeDays == 0 || journalTradeDate(it) >= LocalDate.now().minusDays'));
console.log('OK — shared journal/analysis filters, focus, range and navigation');
