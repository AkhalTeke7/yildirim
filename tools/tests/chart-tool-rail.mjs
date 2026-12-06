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

const all = () => [...document.body.querySelectorAll('*')];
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

// ---------------------------------------------------------------------------
// Panel shape (the "it never opens" report). Two separate faults made the panel
// invisible: the sheet was clipped by a scrolling ancestor, and the rows were a
// two-column grid instead of the icon/name/shortcut/star list the design calls
// for. Both are asserted here so neither can regress silently.

// 1. Every row carries icon + label + star, in that order.
triggers[0].dispatchEvent(new dom.window.MouseEvent('click', { bubbles: true }));
const rows = [...sheets[0].querySelectorAll('.chart-tool-flyout__row')];
assert(rows.length > 0, 'the panel is built from rows');
for (const row of rows) {
  assert(row.querySelector('.chart-tool-flyout__icon'), 'a row shows the tool glyph');
  assert(row.querySelector('.chart-tool-flyout__label')?.textContent?.trim(), 'a row names the tool');
  assert(row.querySelector('.chart-drawing-pin'), 'a row ends with its pin star');
}
// The star is the last thing in the row, matching the reference panel.
assert.equal(rows[0].lastElementChild.className, 'chart-drawing-pin', 'the star closes the row');

// 2. Shortcuts are printed for the tools that have one, and absent otherwise.
//    Family 0 is Pointer (Cursor + Eraser) — neither has a shortcut, so the
//    assertions below deliberately look at the Lines family instead.
triggers[0].dispatchEvent(new dom.window.MouseEvent('click', { bubbles: true })); // close
const linesIndex = triggers.findIndex(t => t.getAttribute('aria-label').startsWith('Lines'));
assert(linesIndex >= 0, 'the rail has a Lines family');
triggers[linesIndex].dispatchEvent(new dom.window.MouseEvent('click', { bubbles: true }));
const linesSheet = sheets[linesIndex];
const lineRows = [...linesSheet.querySelectorAll('.chart-tool-flyout__row')];
const withKey = lineRows.filter(r => r.querySelector('.chart-tool-flyout__key'));
assert(withKey.length > 0, 'line tools advertise a shortcut');
for (const r of withKey) {
  assert.match(r.querySelector('.chart-tool-flyout__key').textContent, /^Alt \+ \w$/, 'shortcut reads "Alt + X"');
}
// The cursor is the one tool with no key at all, so its row shows none.
const pointerRows = [...sheets[0].querySelectorAll('.chart-tool-flyout__row')];
const cursorRow = pointerRows.find(r => r.querySelector('.chart-tool-flyout__tool')?.dataset.tool === 'none');
assert(cursorRow && !cursorRow.querySelector('.chart-tool-flyout__key'), 'the cursor has no shortcut');

// 3. The panel is fixed-positioned, so the scrolling rail cannot clip it away.
const styles = (await import('node:fs')).readFileSync(
  new URL('../../app/src/main/assets/remote/styles/dossier.css', import.meta.url), 'utf8');
const flyoutBlock = styles.split('.chart-tool-flyout {')[1].split('}')[0];
assert.match(flyoutBlock, /position:\s*fixed/, 'the sheet is fixed, escaping the rail clip box');
assert.doesNotMatch(flyoutBlock, /inset-inline-start:\s*calc\(100%/,
  'and no longer positioned off the edge of the clipped box');

// 4. Opening places it. jsdom does no layout, so offsetWidth is 0 and the sheet
//    lands at the margin — the point is that a position is written at all,
//    rather than the sheet relying on static flow inside a clipped box.
assert(sheets[linesIndex].style.left !== '',
  'opening writes a position rather than relying on static layout');

console.log('OK — panel rows carry icon, name, shortcut and star; sheet escapes the rail clip');

// 5. Alt+<letter> arms the matching tool. The unit is exported from chart.js, so
//    assert the mapping and that a synthetic keydown changes the armed tool.
const { TOOL_SHORTCUTS, DRAWING_TOOLS } = await import('../../app/src/main/assets/remote/js/chart.js');
assert(TOOL_SHORTCUTS.get('h') === 'h', 'Alt+H maps to the horizontal level');
assert(TOOL_SHORTCUTS.get('t') === 'trend', 'Alt+T maps to the trend line');
assert(TOOL_SHORTCUTS.get('v') === 'v', 'Alt+V maps to the vertical level');
for (const tool of DRAWING_TOOLS) {
  if (!tool.key) continue;
  assert.equal(TOOL_SHORTCUTS.get(tool.key.toLowerCase()), tool.id,
    `${tool.label} advertises Alt+${tool.key} and resolves to its own id`);
}
console.log('OK — every advertised shortcut resolves to the tool it labels');

// 6. A real Alt+letter keydown arms the tool. The map existing is not enough —
//    the handler has to be attached to the canvas the user actually types on.
const canvas = container.querySelector('canvas');
assert(canvas, 'the chart renders a canvas');
const chord = (letter) => new dom.window.KeyboardEvent('keydown', {
  key: letter, altKey: true, bubbles: true, cancelable: true,
});
for (const [letter, expected] of [['t', 'trend'], ['h', 'h'], ['v', 'v'], ['b', 'rect']]) {
  const event = chord(letter);
  canvas.dispatchEvent(event);
  assert(event.defaultPrevented, `Alt+${letter.toUpperCase()} is claimed, not left to the browser`);
  const armed = byClass('chart-tool-flyout__tool')
    .filter(n => n.getAttribute('aria-pressed') === 'true')
    .map(n => n.dataset.tool);
  assert.deepEqual(armed, [expected], `Alt+${letter.toUpperCase()} arms ${expected}`);
}
console.log('OK — Alt+letter chords arm the tool they advertise');
