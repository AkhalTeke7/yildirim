/** npm install --no-save --package-lock=false jsdom
 * node --experimental-default-type=module tools/tests/chart-tool-rail.mjs
 *
 * The drawing rail's families are built at render time, so a plain import tells
 * us nothing: the `ReferenceError: flyout is not defined` that took the whole
 * chart page down passed `node --check` and every import-only smoke test. These
 * assertions render the real view and drive the real controls.
 */
import assert from 'node:assert/strict';
import { JSDOM } from 'jsdom';

const dom = new JSDOM('<!doctype html><body></body>', { url: 'http://phone.test' });
for (const key of ['window', 'document', 'navigator']) {
  Object.defineProperty(globalThis, key, { value: dom.window[key], configurable: true });
}
globalThis.ResizeObserver = class { observe() {} unobserve() {} disconnect() {} };
globalThis.IntersectionObserver = class { observe() {} unobserve() {} disconnect() {} };
globalThis.localStorage = dom.window.localStorage;
globalThis.matchMedia = () => ({ matches: false, addEventListener() {}, removeEventListener() {} });
globalThis.fetch = async () => ({ ok: true, status: 200, json: async () => ({}), text: async () => '' });
window.requestAnimationFrame = fn => window.setTimeout(fn, 1);
window.cancelAnimationFrame = window.clearTimeout;
dom.window.HTMLCanvasElement.prototype.getContext = () => new Proxy({}, { get: () => () => ({}) });
dom.window.HTMLCanvasElement.prototype.setPointerCapture = () => {};

const { default: marketsView } = await import('../../app/src/main/assets/remote/js/views/markets.js');

const bus = { on: () => () => {}, off() {}, emit() {} };
const toast = [];
const container = document.createElement('div');
document.body.append(container);

// The render itself is the regression: this threw before the fix.
await marketsView({ navigate() {}, toast: m => toast.push(m), setTitle() {}, symbol: 'BTCUSDT', bus }, container, {});

const all = () => [...container.querySelectorAll('*')];
const byClass = c => all().filter(n => n.classList.contains(c));
const walk = n => [...n.querySelectorAll('*')];

const triggers = byClass('chart-drawing-group__trigger');
const sheets = byClass('chart-tool-flyout');
assert(triggers.length > 0, 'the rail renders a family row per drawing family');
assert.equal(sheets.length, triggers.length, 'each family owns one flyout sheet');

// Every sheet starts closed. `hidden` is the only thing keeping them off screen.
for (const s of sheets) assert.equal(s.hidden, true, 'a flyout starts hidden');

// Opening a family shows exactly one sheet.
triggers[0].dispatchEvent(new dom.window.MouseEvent('click', { bubbles: true }));
assert.equal(sheets.filter(s => !s.hidden).length, 1, 'pressing a family opens exactly one sheet');
assert.equal(sheets[0].hidden, false, 'the pressed family sheet is visible');
assert.equal(triggers[0].getAttribute('aria-expanded'), 'true', 'the trigger reports it is open');

// Opening a second family closes the first.
triggers[1].dispatchEvent(new dom.window.MouseEvent('click', { bubbles: true }));
assert.equal(sheets[0].hidden, true, 'the previously open sheet closes');
assert.equal(sheets[1].hidden, false, 'the newly pressed sheet opens');
assert.equal(triggers[0].getAttribute('aria-expanded'), 'false');

// Choosing a tool arms it, paints aria-pressed and closes the sheet.
const tools = walk(sheets[1]).filter(n => n.classList.contains('chart-tool-flyout__tool'));
assert(tools.length > 0, 'an open family lists its tools');
const picked = tools.find(t => t.dataset.tool !== 'none') || tools[0];
picked.dispatchEvent(new dom.window.MouseEvent('click', { bubbles: true }));
assert.equal(sheets[1].hidden, true, 'choosing a tool closes the sheet');
const pressed = byClass('chart-tool-flyout__tool').filter(n => n.getAttribute('aria-pressed') === 'true');
assert.equal(pressed.length, 1, 'exactly one tool is armed');
assert.equal(pressed[0].dataset.tool, picked.dataset.tool, 'the armed tool is the one chosen');

// Every family can be opened, so no family is dead.
let opened = 0;
for (let i = 0; i < triggers.length; i += 1) {
  triggers[i].dispatchEvent(new dom.window.MouseEvent('click', { bubbles: true }));
  if (sheets.filter(s => !s.hidden).length === 1) opened += 1;
  triggers[i].dispatchEvent(new dom.window.MouseEvent('click', { bubbles: true }));
}
assert.equal(opened, triggers.length, 'every family opens its own sheet');

// Pinning toggles both ways from inside a flyout.
triggers[0].dispatchEvent(new dom.window.MouseEvent('click', { bubbles: true }));
const pin = walk(sheets[0]).find(n => n.classList.contains('chart-drawing-pin'));
const labelBefore = pin.getAttribute('aria-label');
pin.dispatchEvent(new dom.window.MouseEvent('click', { bubbles: true }));
const pinAfter = walk(sheets[0]).find(n => n.classList.contains('chart-drawing-pin'));
assert.notEqual(pinAfter.getAttribute('aria-label'), labelBefore, 'pressing the star flips the pin state');

// An outside tap closes the open sheet.
document.dispatchEvent(new dom.window.MouseEvent('pointerdown', { bubbles: true }));
assert.equal(sheets[0].hidden, true, 'a tap outside closes the open sheet');

console.log(`OK — ${triggers.length} families, ${byClass('chart-tool-flyout__tool').length} tools, all reachable`);
