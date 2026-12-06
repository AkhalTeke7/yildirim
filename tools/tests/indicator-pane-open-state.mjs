/** npm install --no-save --package-lock=false jsdom
 * node --experimental-default-type=module tools/tests/indicator-pane-open-state.mjs
 *
 * A pane added by a layout change must not show its indicators open.
 *
 * The list starts collapsed, and the panel's open/closed state is shared by every
 * pane. A new pane, though, is built the instant the layout changes while its
 * indicators are only listed after the next insights round trip (a debounce plus
 * an HTTP call to the phone). Its list was created with neither `is-collapsed`
 * nor `hidden`, so for that whole window it painted the *expanded* panel — an
 * empty white card where the collapsed pill belongs. Switching to a 3×3 grid did
 * it eight times over.
 *
 * This switches layout with the indicator round trip deliberately slow, and looks
 * at the panes before it can have answered.
 */
import assert from 'node:assert/strict';
import { JSDOM } from 'jsdom';

const dom = new JSDOM('<!doctype html><body></body>', { url: 'http://phone.test' });
for (const key of ['window', 'document', 'navigator', 'localStorage', 'location']) {
  Object.defineProperty(globalThis, key, { value: dom.window[key], configurable: true });
}
globalThis.ResizeObserver = class { observe() {} disconnect() {} };
window.requestAnimationFrame = (fn) => window.setTimeout(fn, 1);
window.cancelAnimationFrame = (id) => window.clearTimeout(id);
dom.window.HTMLCanvasElement.prototype.getContext = function () {
  const ctx = { measureText: () => ({ width: 30 }), fillText: () => {}, getImageData: () => ({ data: [0, 0, 0, 255] }) };
  return new Proxy(ctx, { get: (target, key) => target[key] ?? (() => {}), set: (t, k, v) => { t[k] = v; return true; } });
};

const { api } = await import('../../app/src/main/assets/remote/js/api.js');
const markets = (await import('../../app/src/main/assets/remote/js/views/markets.js')).default;

const bars = Array.from({ length: 100 }, (_, i) => ({ t: 1700000000000 + i * 60000, o: 100, c: 101, h: 110, l: 90, v: 1 }));
const onePane = [{ index: 0, symbol: 'XAUUSD', interval: '1', candles: bars }];
const fourPanes = [0, 1, 2, 3].map((index) => ({ index, symbol: index ? 'EURUSD' : 'XAUUSD', interval: '1', candles: bars }));
const layouts = [
  { id: 'single', label: 'One chart', count: 1, rows: 1, columns: 1 },
  { id: 'grid', label: 'Four panels', count: 4, rows: 2, columns: 2 },
];
let layout = 'single';
let noStudies = false;

const payload = () => ({
  layout,
  label: layouts.find((option) => option.id === layout).label,
  count: layout === 'single' ? 1 : 4,
  rows: layout === 'single' ? 1 : 2,
  columns: layout === 'single' ? 1 : 2,
  layouts,
  panes: layout === 'single' ? onePane : fourPanes,
});

const listeners = new Map();
const ctx = { features: [], bus: { on: (name, fn) => { listeners.set(name, fn); return () => listeners.delete(name); } } };
api.get = async (path) => {
  if (path === '/api/markets/panes') return payload();
  if (path.startsWith('/api/indicators/chart')) return { attached: noStudies ? [] : [{ id: 'ob', title: 'Order Block', visible: true }] };
  if (path.endsWith('/pairs')) return { pairs: [{ pair: 'Gold', symbol: 'XAUUSD' }] };
  if (path.endsWith('/chart')) return { ...onePane[0], status: 'Live', intervals: [{ value: '1', label: '1M' }] };
  if (path.endsWith('/skins')) return { skins: [] };
  if (path.endsWith('/alerts')) return { alerts: [] };
  return { themes: [] };
};
api.put = async () => ({});
api.post = async (path, body) => {
  if (path === '/api/markets/panes/layout') {
    layout = body.layout;
    return payload();
  }
  if (path === '/api/indicators/run') {
    // A real phone answers in tens to hundreds of milliseconds; hold the reply
    // open so the window between "pane appears" and "list is painted" is visible.
    await new Promise((resolve) => setTimeout(resolve, 400));
    return { inputs: [], result: { overlay: true, boxes: [], plots: [], lines: [], labels: [], hlines: [], bgcolors: [] } };
  }
  return {};
};

const host = document.createElement('main');
document.body.append(host);
const dispose = await markets(ctx, host, {});
await new Promise((resolve) => setTimeout(resolve, 900));

const lists = () => [...host.querySelectorAll('.chart-active-indicators')];
assert.equal(lists().length, 1, 'one list to begin with');
assert(lists()[0].classList.contains('is-collapsed'), 'the single chart starts collapsed');

// Switch to four panes through the menu, exactly as a user does.
const layoutButton = [...host.querySelectorAll('button')]
  .find((button) => /Chart layout/.test(button.title || button.getAttribute('aria-label') || ''));
assert(layoutButton, 'the layout button exists');
layoutButton.click();
await new Promise((resolve) => setTimeout(resolve, 60));
const fourOption = [...document.querySelectorAll('.chart-layout-item')]
  .find((button) => /Four/.test(button.textContent || ''));
assert(fourOption, 'the four-pane option exists');
fourOption.click();

// The assertion that matters: inspect the panes *before* the indicators can have
// come back, which is exactly when the old code showed them open.
await new Promise((resolve) => setTimeout(resolve, 60));
const fresh = lists();
assert.equal(fresh.length, 4, 'four panes, four lists');
for (const [index, list] of fresh.entries()) {
  assert(
    list.classList.contains('is-collapsed') || list.hidden,
    `pane ${index} must not paint an open indicators panel while it waits for its list`,
  );
  assert.equal(list.querySelector('[aria-label="Collapse indicators"]'), null,
    `pane ${index} must not offer an open panel`);
}

// And once the answers land, everything is still collapsed and usable.
await new Promise((resolve) => setTimeout(resolve, 900));
for (const list of lists()) {
  assert(list.classList.contains('is-collapsed'), 'every pane settles collapsed');
  assert(list.querySelector('[aria-label="Expand indicators"]'), 'every pane can still be expanded');
}

// Each pane remembers its own preference, even after the timeframe changes,
// the layout destroys and recreates a pane, and the view is mounted again.
lists()[0].querySelector('[aria-label="Expand indicators"]').click();
lists()[2].querySelector('[aria-label="Expand indicators"]').click();
assert(lists()[1].classList.contains('is-collapsed'), 'other panes remain independent');
listeners.get('chart.update')({ interval:'5', candles:bars });
listeners.get('panes.update')({ index:2, interval:'15', candles:bars });
await new Promise(resolve => setTimeout(resolve, 700));
assert(!lists()[0].classList.contains('is-collapsed'), 'primary survives timeframe change');
assert(!lists()[2].classList.contains('is-collapsed'), 'other pane survives timeframe change');
async function chooseLayout(label) {
  layoutButton.click(); await new Promise(resolve => setTimeout(resolve, 40));
  const option = [...document.querySelectorAll('.chart-layout-item')].find(node => node.textContent.includes(label));
  assert(option, `layout ${label}`); option.click(); await new Promise(resolve => setTimeout(resolve, 800));
}
await chooseLayout('One chart');
assert(!lists()[0].classList.contains('is-collapsed'), 'primary survives single layout');
await chooseLayout('Four');
assert(!lists()[0].classList.contains('is-collapsed'));
assert(!lists()[2].classList.contains('is-collapsed'), 'removed pane restores its own preference');
assert(lists()[1].classList.contains('is-collapsed'));
dispose(); host.replaceChildren();
const disposeAgain = await markets(ctx, host, {});
await new Promise(resolve => setTimeout(resolve, 900));
assert(!lists()[0].classList.contains('is-collapsed'), 'navigation restores primary state');
assert(!lists()[2].classList.contains('is-collapsed'), 'navigation restores pane state');
assert(lists()[1].classList.contains('is-collapsed'));
lists()[0].querySelector('[aria-label="Collapse indicators"]').click();
disposeAgain(); host.replaceChildren();
const disposeThird = await markets(ctx, host, {});
await new Promise(resolve => setTimeout(resolve, 900));
assert(lists()[0].classList.contains('is-collapsed'), 'closed state is also persisted');
assert(!lists()[2].classList.contains('is-collapsed'), 'closing primary does not change another pane');
noStudies = true;
listeners.get('indicators.changed')();
await new Promise(resolve => setTimeout(resolve, 900));
for (const list of lists()) {
  assert(list.querySelector('[aria-label^="Add indicators"]'));
  assert(list.classList.contains('is-collapsed'), 'even an expanded pane shrinks when its last indicator disappears');
}
disposeThird();
console.log('OK — indicator list state survives timeframe, layout changes and navigation per pane');
