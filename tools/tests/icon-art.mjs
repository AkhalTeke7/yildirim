/** npm install --no-save --package-lock=false jsdom@24
 * node tools/tests/icon-art.mjs
 *
 * The supplied sets, drawn by the UI plumbing instead of by hand. Three claims,
 * each of which broke at some point in this app's history:
 *
 *   1. a drawing tool wears the mono glyph in *both* documents — one drawing,
 *      `currentColor`, so the palette decides the ink;
 *   2. only Bento's action strip wears the coloured seals, and Classic gets the
 *      line glyphs it was designed with;
 *   3. a destination's seal is handed straight to the drawing with no badge
 *      composed around it, because the seal already *is* the badge.
 */
import assert from 'node:assert/strict';
import { JSDOM } from 'jsdom';

const dom = new JSDOM('<!doctype html><html><body></body></html>', { url: 'http://phone.test' });
for (const key of ['window', 'document', 'navigator', 'DOMParser', 'Element']) {
  Object.defineProperty(globalThis, key, { value: dom.window[key], configurable: true });
}
globalThis.document.documentElement.dataset.bentoUi = 'bento';

const ui = await import('../../app/src/main/assets/remote/js/ui.js');
const bento = await import('../../app/src/main/assets/remote/js/bento/icons.js');

const strokeOf = (svg) => svg.getAttribute('stroke');
const box = (svg) => svg.getAttribute('viewBox');

// ------------------------------------------------- a tool, in both documents
const tools = ['cursor', 'trend', 'ray', 'extended', 'hline', 'vline', 'rect', 'ellipse',
  'fib', 'channel', 'brush', 'text', 'measure', 'longPosition', 'shortPosition', 'eraser'];
for (const name of tools) {
  const icon = ui.toolIcon(name, 18);
  document.body.append(icon);
  assert.equal(box(icon), '8 8 48 48', `${name} keeps the mono set's own 48-unit box`);
  assert.equal(icon.getAttribute('width'), '18');
  assert.equal(strokeOf(icon), 'currentColor', `${name} takes the palette's ink, not a fixed hex`);
  assert.ok(icon.querySelector('path, circle, rect, ellipse, line, polyline, polygon'),
    `${name} keeps its drawing`);
  if (icon.querySelector('[fill-opacity]')) {
    assert.ok(icon.querySelector('[fill-opacity]').getAttribute('stroke') !== null
      || icon.querySelector('[fill-opacity]').getAttribute('fill') !== null,
    `${name} keeps the supplied accent shape as a filled shape`);
  }
  assert.equal(icon.getAttribute('aria-hidden'), 'true', 'the button around it carries the label');
  assert.ok(icon.classList.contains('icon-art'));
}

// The set's 25 % accent shapes survive the copy (not every glyph has one).
const accented = ['cursor', 'rect', 'ellipse', 'measures', 'lines'].filter(
  (name) => name !== 'measures' && ui.toolIcon(name, 18).querySelector('[fill-opacity]'));
assert.ok(accented.length >= 3, 'the mono set keeps its translucent accent shapes');

// The parallel channel is the set's one gap: it must be its own drawing, not a
// neighbour wearing a second meaning.
const channel = ui.toolIcon('channel', 18);
const expand = ui.toolIcon('expand', 18);
assert.equal(box(channel), '8 8 48 48', 'the authored channel sits on the set’s 48-unit box');
assert.equal(strokeOf(channel), 'currentColor');
assert.ok(channel.querySelector('[fill-opacity]'), 'the channel keeps the family’s 25 % band');
assert.notEqual(channel.innerHTML, expand.innerHTML,
  'the channel is not the expand drawing: two tools must never share one mark');

// Two tools never share one drawing, and the sixteenth is not a hole.
const drawn = new Set(tools.map((name) => ui.toolIcon(name, 18).innerHTML));
assert.equal(drawn.size, tools.length, 'every tool has its own glyph');

// An unknown tool name still gets a mark instead of an empty box.
const unknown = ui.toolIcon('nonesuch', 18);
assert.equal(box(unknown), '0 0 24 24', 'an unknown tool falls back to Classic’s line, never to nothing');

// --------------------------------------- the action strip: Bento only, by design
const strip = ['refresh', 'sliders', 'function', 'alert', 'rewind', 'image', 'columns', 'expand'];
for (const name of strip) {
  const seal = ui.chartBarIcon(name, 22);
  document.body.append(seal);
  assert.equal(box(seal), '0 0 64 64', `${name} wears a supplied seal in Bento`);
  assert.ok(seal.querySelector('linearGradient'), `${name} keeps the supplied gradient`);
  assert.ok(seal.querySelector('stop[stop-color]'), `${name} keeps both gradient stops`);
  assert.equal(seal.querySelector('linearGradient').getAttribute('gradientUnits'), 'userSpaceOnUse');
  const stops = [...seal.querySelectorAll('linearGradient stop')];
  assert.equal(stops.length, 2, `${name} keeps both gradient stops`);
  for (const stop of stops) {
    assert.ok(/^#[0-9A-F]{6}$/i.test(stop.getAttribute('stop-color')),
      `${name}'s stops are the supplied colours`);
  }
}

// The same control in Classic is the line glyph it always was.
document.documentElement.dataset.bentoUi = 'classic';
for (const name of strip) {
  const line = ui.chartBarIcon(name, 22);
  assert.equal(box(line), '0 0 24 24', `Classic keeps its own drawing for ${name}`);
  // Classic's own set fills a couple of glyphs (Replay's rewind triangle is one),
  // so the ink is either the stroke or the fill — never a supplied colour.
  assert.ok(['currentColor', 'none'].includes(strokeOf(line)), `${name} is inked by the palette`);
  assert.equal(line.querySelector('linearGradient'), null, 'no seal leaks into Classic');
}
// …and so is a control outside the strip, in either document.
document.documentElement.dataset.bentoUi = 'bento';
for (const name of ['undo', 'redo', 'trash']) {
  assert.equal(box(ui.chartBarIcon(name, 20)), '0 0 24 24', `${name} is not part of the strip and must not change`);
}
document.documentElement.dataset.bentoUi = 'classic';

// ----------------------------------------------------- a destination's seal
const destinations = {
  markets: 'Markets', alerts: 'Alerts', journal: 'Journal', analyze: 'Analyze',
  checklist: 'Checklist', sessions: 'Sessions', news: 'News', 'ai-console': 'AI console',
  settings: 'Settings', inbox: 'Inbox', feedback: 'Feedback', desktop: 'Desktop mode',
  endpoints: 'Every endpoint',
};
for (const [key, expected] of Object.entries(destinations)) {
  const seal = bento.icon('info', 24, { seal: key });
  document.body.append(seal);
  assert.equal(box(seal), '0 0 64 64', `${expected} wears its supplied seal`);
  assert.equal(seal.getAttribute('width'), '24');
  assert.equal(seal.querySelectorAll('.b-icon-badge').length, 0, 'a seal is never wrapped in a second badge');
  assert.equal(seal.querySelectorAll('circle, rect, path').length >= 2, true, `${expected} keeps its silhouette and glyph`);
}
// A name the set does not have still gets a kit badge, not a blank slot.
assert.equal(box(bento.icon('markets', 24)), '0 0 100 100', 'without a named seal the kit composes its own badge');

console.log('the supplied sets are wired: mono tools in both documents, seals on Bento’s strip, '
  + 'seals on the destinations, Classic untouched');
