/** npm install --no-save --package-lock=false jsdom
 * node --experimental-default-type=module tools/tests/chart-text-editor.mjs
 *
 * The text tool types its note in the chart, not in a browser prompt.
 *
 * Placing a note used to call `window.prompt('Text note')`: a dialog that froze
 * the page, ignored the theme, hid the spot being labelled and offered none of
 * the note's styling. The tool now opens a card beside the click
 * (`js/drawing/text-editor.js`) and the chart paints the note live behind it.
 *
 * This pins the behaviour a user can feel:
 *   - a click opens the editor, focused, and stores nothing yet
 *   - Enter / Place / a press elsewhere keep the note; Escape drops it
 *   - nothing typed in the card reaches the chart's own shortcuts
 *   - the card's font, size, weight, slant and colour land on the drawing and
 *     become the next note's starting style
 *   - "Edit text" reopens the same card on a stored note and writes only what
 *     the user changed, as one undo step
 *   - a half-typed note never leaks into another instrument's drawings
 */
import assert from 'node:assert/strict';
import { JSDOM } from 'jsdom';

const dom = new JSDOM('<!doctype html><body></body>', { url: 'http://phone.test' });
for (const key of ['window', 'document', 'navigator']) {
  Object.defineProperty(globalThis, key, { value: dom.window[key], configurable: true });
}
globalThis.ResizeObserver = class { observe() {} disconnect() {} };
window.requestAnimationFrame = (fn) => window.setTimeout(fn, 1);
window.cancelAnimationFrame = (id) => window.clearTimeout(id);
let prompts = 0;
window.prompt = () => { prompts += 1; return 'from a browser prompt'; };

// A canvas that remembers the text it was asked to paint and the frames it stroked.
const painted = { texts: [], rects: [] };
const raw = {
  measureText: (text) => ({ width: String(text).length * 10 }),
  getImageData: () => ({ data: [0, 0, 0, 255] }),
  fillText: (text, x, y) => { painted.texts.push({ text: String(text), x, y, font: raw.font, direction: raw.direction, color: raw.fillStyle }); },
  rect: (x, y, width, height) => { painted.rects.push({ x, y, width, height, dash: raw._dash || [] }); },
  setLineDash: (value) => { raw._dash = Array.isArray(value) ? value.slice() : []; },
};
const ctx = new Proxy(raw, {
  get: (target, key) => target[key] ?? (() => {}),
  set: (target, key, value) => { target[key] = value; return true; },
});
dom.window.HTMLCanvasElement.prototype.getContext = () => ctx;
dom.window.HTMLCanvasElement.prototype.setPointerCapture = () => {};

const { createChart } = await import('../../app/src/main/assets/remote/js/chart.js');
const { TEXT_NOTE_LIMIT } = await import('../../app/src/main/assets/remote/js/drawing/text-editor.js');

const wait = (ms = 20) => new Promise((resolve) => setTimeout(resolve, ms));
const bars = Array.from({ length: 300 }, (_, i) => ({ t: 1700000000000 + i * 60000, o: 100, c: 100, h: 110, l: 90, v: 0 }));

function mount({ overlayHost = null } = {}) {
  // `.chart-card` is the workspace the chart's keyboard shortcuts listen in.
  const workspace = document.createElement('div');
  workspace.className = 'chart-card';
  const root = document.createElement('div');
  Object.defineProperties(root, { clientWidth: { value: 900 }, clientHeight: { value: 500 } });
  workspace.append(root);
  document.body.append(workspace);
  const log = { tools: [], changes: [], selections: [] };
  const chart = createChart(root, {
    overlayHost,
    onToolChange: (tool) => log.tools.push(tool),
    onDrawingsChange: (list) => log.changes.push(list),
    onSelectionChange: (drawing, selection, reason) => log.selections.push({ id: drawing?.id || null, reason }),
  });
  chart.update({ symbol: 'XAUUSD', interval: '1', candles: bars });
  const canvas = root.querySelector('canvas');
  const pointer = (type, x, y, extra = {}) => {
    const event = new window.MouseEvent(type, { button: 0, clientX: x, clientY: y, bubbles: true, cancelable: true });
    Object.defineProperty(event, 'pointerId', { value: 1 });
    for (const [key, value] of Object.entries(extra)) Object.defineProperty(event, key, { value });
    canvas.dispatchEvent(event);
    return event;
  };
  const press = (x, y, extra) => { const down = pointer('pointerdown', x, y, extra); pointer('pointerup', x, y, extra); return down; };
  return { root, workspace, chart, canvas, log, pointer, press };
}

const card = (scope = document) => scope.querySelector('.chart-text-editor');
const input = (scope = document) => scope.querySelector('.chart-text-editor__input');
function type(text, scope = document) {
  const field = input(scope);
  field.value = text;
  field.dispatchEvent(new window.Event('input', { bubbles: true }));
}
function key(target, name, init = {}) {
  const event = new window.KeyboardEvent('keydown', { key: name, bubbles: true, cancelable: true, ...init });
  target.dispatchEvent(event);
  return event;
}
const click = (selector) => document.querySelector(selector).dispatchEvent(new window.MouseEvent('click', { bubbles: true, cancelable: true }));
const texts = (chart) => chart.getDrawings().filter((drawing) => drawing.tool === 'text');
function pressOutside() {
  const event = new window.MouseEvent('pointerdown', { button: 0, bubbles: true, cancelable: true });
  document.body.dispatchEvent(event);
}

// ---------------------------------------------------------------- 1. placing
{
  const { root, chart, canvas, log, press } = mount();
  await wait();
  chart.setTool('text');
  const down = press(300, 200);
  await wait();

  assert.equal(prompts, 0, 'the browser prompt is never opened');
  assert(card(root), 'the click opens the editor inside the chart');
  assert.equal(card(root).getAttribute('role'), 'dialog');
  assert.equal(card(root).getAttribute('aria-label'), 'Text note');
  assert.equal(document.activeElement, input(root), 'the caret is in the note, ready to type');
  assert.equal(down.defaultPrevented, true, 'the press does not hand the keyboard to the canvas');
  assert.equal(log.tools.at(-1), 'none', 'text is one-shot: the click returns the tool to the cursor');
  assert.equal(chart.getTool(), 'none');
  assert.equal(chart.isEditingText(), true);
  assert.equal(texts(chart).length, 0, 'nothing is stored while the note is being typed');
  assert.equal(log.changes.length, 0, 'and nothing is sent to the phone');
  assert.equal(document.querySelector('.chart-text-editor__submit').getAttribute('aria-disabled'), 'true', 'Place waits for some text');

  // Enter on an empty note is not a way to lose the editor.
  key(input(root), 'Enter');
  await wait();
  assert(card(root), 'Enter on an empty note keeps the editor open');

  // The note is painted as it is typed — Persian right-to-left — with a frame around it.
  painted.texts.length = 0; painted.rects.length = 0;
  type('سلام بازار');
  await wait();
  const preview = painted.texts.filter((entry) => entry.text === 'سلام بازار').at(-1);
  assert(preview, 'the chart paints the note while it is typed');
  assert.equal(preview.direction, 'rtl', 'a Persian note is previewed right-to-left');
  assert.match(preview.font, /500 16px "Vazirmatn"/, 'in the font it will be stored with');
  assert(painted.rects.some((frame) => frame.dash.join() === '4,3'), 'a dashed frame marks the note being typed');
  assert.equal(document.querySelector('.chart-text-editor__count').textContent, `10/${TEXT_NOTE_LIMIT}`);
  assert.equal(texts(chart).length, 0, 'typing alone still stores nothing');

  // An IME confirms its composition with Enter; that must not place the note.
  key(input(root), 'Enter', { isComposing: true });
  await wait();
  assert(card(root), 'Enter that belongs to an IME composition does not place the note');

  key(input(root), 'Enter');
  await wait();
  assert.equal(card(root), null, 'Enter closes the editor');
  const [note] = texts(chart);
  assert(note, 'Enter places the note');
  assert.equal(note.text, 'سلام بازار');
  assert.deepEqual([note.fontFamily, note.fontSize, note.fontWeight, note.fontStyle], ['Vazirmatn', 16, 500, 'normal']);
  assert.equal(log.changes.length, 1, 'the placed note is reported once');
  assert.deepEqual(log.selections.at(-1), { id: note.id, reason: 'draw' }, 'the new note is selected without opening its menu');
  assert.equal(document.activeElement, canvas, 'the keyboard goes back to the chart');

  // …so Ctrl+Z, pressed straight away, takes the note back.
  key(canvas, 'z', { ctrlKey: true });
  await wait();
  assert.equal(texts(chart).length, 0, 'placing a note is one undo step');
  key(canvas, 'y', { ctrlKey: true });
  await wait();
  assert.equal(texts(chart).length, 1, 'and one redo step');
  chart.destroy(); root.remove();
}

// ------------------------------------------------- 2. cancelling and leaving
{
  const { root, chart, canvas, log, press } = mount();
  await wait();

  // Escape drops the note.
  chart.setTool('text'); press(300, 200); await wait();
  type('never placed');
  const escape = key(input(root), 'Escape');
  await wait();
  assert.equal(card(root), null, 'Escape closes the editor');
  assert.equal(escape.defaultPrevented, true, 'Escape is consumed (it must not also leave fullscreen)');
  assert.equal(texts(chart).length, 0, 'Escape stores nothing');
  assert.equal(log.changes.length, 0);
  assert.equal(document.activeElement, canvas);

  // The close button is the same as Escape.
  chart.setTool('text'); press(300, 200); await wait();
  type('also never placed');
  click('.chart-text-editor__close');
  await wait();
  assert.equal(card(root), null);
  assert.equal(texts(chart).length, 0, 'the close button stores nothing');

  // A press anywhere else keeps what was typed…
  chart.setTool('text'); press(300, 200); await wait();
  type('  kept by clicking away  ');
  pressOutside();
  await wait();
  assert.equal(card(root), null, 'a press outside closes the editor');
  assert.deepEqual(texts(chart).map((drawing) => drawing.text), ['kept by clicking away'], 'and keeps the note, trimmed');

  // …but an empty note is simply dropped.
  chart.setTool('text'); press(500, 300); await wait();
  pressOutside();
  await wait();
  assert.equal(card(root), null);
  assert.equal(texts(chart).length, 1, 'a press outside with nothing typed places nothing');

  // The Place button.
  chart.setTool('text'); press(500, 300); await wait();
  click('.chart-text-editor__submit');
  await wait();
  assert(card(root), 'Place does nothing while the note is empty');
  type('placed with the button');
  click('.chart-text-editor__submit');
  await wait();
  assert.equal(card(root), null);
  assert.equal(texts(chart).length, 2, 'Place stores the note');

  // The length limit holds however the text arrives (paste, autofill).
  chart.setTool('text'); press(600, 150); await wait();
  type('x'.repeat(TEXT_NOTE_LIMIT + 40));
  assert.equal(input(root).value.length, TEXT_NOTE_LIMIT, 'the field is cut at the limit');
  assert(document.querySelector('.chart-text-editor__count').hasAttribute('data-full'), 'and the counter says so');
  key(input(root), 'Enter');
  await wait();
  assert.equal(texts(chart).at(-1).text.length, TEXT_NOTE_LIMIT);
  chart.destroy(); root.remove();
}

// ------------------------------------- 3. the card's keys stay in the card
{
  const { root, chart, canvas, press } = mount();
  await wait();
  chart.setDrawings([{ id: 'line', tool: 'trend', t1: bars[100].t, p1: 100, t2: bars[160].t, p2: 104, color: '#123456' }]);
  await wait();
  chart.setTool('text');
  press(300, 200); await wait();
  // Arming a tool cleared the selection; select again so a stray Delete would show.
  chart.setSelectionById('line');
  type('typing');
  // The page listens for keys too (Escape closes panels, leaves fullscreen).
  const heard = [];
  const eavesdrop = (event) => heard.push(event.key);
  document.addEventListener('keydown', eavesdrop);
  // The chart's shortcuts skip text fields on their own, so press the keys on a
  // button of the card as well: Tab can put the focus there.
  const bold = document.querySelector('.chart-text-editor__toggle--bold');
  for (const target of [input(root), bold]) {
    for (const name of ['Backspace', 'Delete']) {
      const event = key(target, name);
      assert.equal(event.defaultPrevented, false, `${name} keeps its own meaning inside the card`);
    }
    key(target, 'z', { ctrlKey: true });
    key(target, 'x', { altKey: true });
  }
  await wait();
  document.removeEventListener('keydown', eavesdrop);
  assert.deepEqual(heard, [], 'no key pressed in the card reaches the page');
  assert(chart.findDrawing('line'), 'Backspace and Delete in the card do not delete the selected drawing');
  assert.equal(chart.getTool(), 'none', 'Alt+letter in the card does not arm a tool');
  assert(card(root), 'and the editor is still open');

  // Escape pressed on the canvas (focus left the card) still drops the note.
  canvas.focus();
  key(canvas, 'Escape');
  await wait();
  assert.equal(card(root), null, 'Escape on the chart closes the editor too');
  assert.equal(texts(chart).length, 0);
  chart.destroy(); root.remove();
}

// ------------------------------------------------------- 4. styling the note
{
  window.localStorage.clear();
  const { root, chart, press } = mount();
  await wait();
  chart.setTool('text'); press(300, 200); await wait();
  type('Styled');
  click('.chart-text-editor__toggle--bold');
  click('.chart-text-editor__toggle--italic');
  click('.chart-text-editor__step[aria-label="Larger text"]');
  click('.chart-text-editor__step[aria-label="Larger text"]');
  const family = document.querySelector('.chart-text-editor__family');
  family.value = 'Inter';
  family.dispatchEvent(new window.Event('change', { bubbles: true }));
  const swatch = document.querySelector('.chart-text-editor__color');
  swatch.click();
  const hex = document.querySelector('.color-picker-hex input');
  hex.value = '#ff3366';
  hex.dispatchEvent(new window.Event('input', { bubbles: true }));
  document.querySelector('.color-picker-apply').click();
  await wait();
  assert.equal(document.querySelector('.chart-text-editor__toggle--bold').getAttribute('aria-pressed'), 'true');
  assert.equal(document.querySelector('.chart-text-editor__size').textContent, '22', 'the size steps through the presets (16 → 18 → 22)');
  const preview = painted.texts.filter((entry) => entry.text === 'Styled').at(-1);
  assert.match(preview.font, /italic 700 22px "Inter"/, 'every control is previewed on the chart at once');
  assert.equal(preview.color, '#ff3366');
  assert.equal(preview.direction, 'ltr');
  key(input(root), 'Enter');
  await wait();
  const [note] = texts(chart);
  assert.deepEqual(
    [note.fontFamily, note.fontSize, note.fontWeight, note.fontStyle, note.color],
    ['Inter', 22, 700, 'italic', '#ff3366'], 'the style chosen in the card is stored on the note');

  // The next note starts where this one ended, like any other tool's style.
  chart.setTool('text'); press(500, 300); await wait();
  assert.equal(document.querySelector('.chart-text-editor__family').value, 'Inter');
  assert.equal(document.querySelector('.chart-text-editor__size').textContent, '22');
  assert.equal(document.querySelector('.chart-text-editor__color').value, '#ff3366');
  // The stepper stops at the ends of the preset list.
  for (let i = 0; i < 6; i += 1) click('.chart-text-editor__step[aria-label="Larger text"]');
  assert.equal(document.querySelector('.chart-text-editor__size').textContent, '32');
  assert.equal(document.querySelector('.chart-text-editor__step[aria-label="Larger text"]').getAttribute('aria-disabled'), 'true');
  key(input(root), 'Escape');
  await wait();
  const stored = JSON.parse(window.localStorage.getItem('yildirim.chart.drawingStyles.v1'));
  assert.equal(stored.tools.text.fontSize, 22, 'a cancelled note does not change the remembered style');
  chart.destroy(); root.remove();
  window.localStorage.clear();
}

// ---------------------------------------------------- 5. editing a stored note
{
  const { root, chart, canvas, log } = mount();
  await wait();
  chart.setDrawings([
    { id: 'note', tool: 'text', t1: bars[150].t, p1: 100, t2: bars[150].t, p2: 100, text: 'First', color: '#123456', fontFamily: 'Inter', fontSize: 18, fontWeight: 600, fontStyle: 'normal' },
    // A note saved before notes had a font or a colour of their own.
    { id: 'legacy', tool: 'text', t1: bars[200].t, p1: 102, t2: bars[200].t, p2: 102, text: 'Old' },
  ]);
  await wait();
  assert.equal(chart.editText('missing'), false, 'an unknown id opens nothing');
  assert.equal(card(root), null);

  chart.setSelectionById('note');
  assert.equal(chart.editSelectedText(), true, 'the selected note opens in the editor');
  await wait();
  assert.equal(card(root).getAttribute('aria-label'), 'Edit text');
  assert.equal(input(root).value, 'First', 'with its text');
  assert.equal(document.querySelector('.chart-text-editor__family').value, 'Inter', 'its font');
  assert.equal(document.querySelector('.chart-text-editor__size').textContent, '18', 'its size');
  assert.equal(document.querySelector('.chart-text-editor__toggle--bold').getAttribute('aria-pressed'), 'true', 'its weight');
  assert.equal(document.querySelector('.chart-text-editor__color').value, '#123456', 'and its colour');
  assert.equal(document.querySelector('.chart-text-editor__submit').textContent, 'Save');

  // The stored note is replaced on screen by what is being typed, not doubled.
  painted.texts.length = 0;
  type('Second');
  await wait();
  assert(painted.texts.some((entry) => entry.text === 'Second'), 'the edit is previewed in place');
  assert.equal(painted.texts.some((entry) => entry.text === 'First'), false, 'the old text is not painted under it');
  assert.equal(chart.findDrawing('note').text, 'First', 'the stored note is untouched until the edit is saved');

  const before = log.changes.length;
  key(input(root), 'Enter');
  await wait();
  assert.equal(card(root), null);
  assert.equal(chart.findDrawing('note').text, 'Second');
  assert.equal(chart.findDrawing('note').fontWeight, 600, 'a weight the card did not change is left as it was');
  assert.equal(log.changes.length, before + 1, 'the edit is reported once');
  assert.deepEqual(log.selections.at(-1), { id: 'note', reason: 'edit' }, 'saving does not pop the drawing menu open');
  key(canvas, 'z', { ctrlKey: true });
  await wait();
  assert.equal(chart.findDrawing('note').text, 'First', 'the whole edit is one undo step');

  // Saving without a change, or cancelling, writes nothing.
  chart.editText('note'); await wait();
  key(input(root), 'Enter'); await wait();
  chart.editText('note'); await wait();
  type('discarded');
  key(input(root), 'Escape'); await wait();
  assert.equal(chart.findDrawing('note').text, 'First');
  assert.equal(log.changes.length, before + 2, 'only the edit and its undo were ever reported');

  // Clearing the text is not a way to store an empty note.
  chart.editText('note'); await wait();
  type('   ');
  assert.equal(document.querySelector('.chart-text-editor__submit').getAttribute('aria-disabled'), 'true');
  pressOutside(); await wait();
  assert.equal(chart.findDrawing('note').text, 'First', 'an emptied note keeps its old text');

  // Only what the user changed is written: a legacy note gains the new text, but
  // not a font it never had, and not the colour the swatch merely displayed.
  // (Its colour is the theme's accent, which a swatch cannot always show: here
  // the accent is not a #rrggbb value, so the swatch falls back to another one.)
  chart.setStyle({ accent: 'rgb(1, 2, 3)' });
  chart.editText('legacy'); await wait();
  assert.match(document.querySelector('.chart-text-editor__color').value, /^#[0-9a-f]{6}$/);
  painted.texts.length = 0;
  type('Old, renamed');
  await wait();
  assert.equal(painted.texts.filter((entry) => entry.text === 'Old, renamed').at(-1).color, 'rgb(1, 2, 3)',
    'a note that follows the theme accent is previewed in the accent, not in the swatch colour');
  key(input(root), 'Enter'); await wait();
  const legacy = chart.findDrawing('legacy');
  assert.equal(legacy.text, 'Old, renamed');
  assert.equal('color' in legacy, false, 'an untouched swatch does not pin a colour on the note');
  assert.equal('fontFamily' in legacy, false, 'an untouched font is not written either');

  // The note disappears (deleted on another device, undone, cleared): so does its editor.
  chart.editText('note'); await wait();
  chart.setDrawings([]);
  await wait();
  assert.equal(card(root), null, 'an editor cannot outlive the note it edits');
  chart.destroy(); root.remove();
}

// ------------------------------------------- 6. tools, instruments, teardown
{
  const { root, chart, press, log } = mount();
  await wait();

  // The tool rail answers the click by putting every chart back on the cursor.
  // That must not close the editor the same click opened.
  chart.setTool('text'); press(300, 200); await wait();
  chart.setTool('none');
  await wait();
  assert(card(root), 'returning to the cursor leaves the editor open');

  // Arming another tool is leaving the note: what was typed is kept.
  type('kept when another tool is armed');
  chart.setTool('rect');
  await wait();
  assert.equal(card(root), null);
  assert.equal(texts(chart).length, 1, 'arming another tool keeps the note');
  chart.setTool('none');

  // Another instrument: the half-typed note belongs to the old one and is dropped,
  // never filed under the chart that is about to load.
  chart.setTool('text'); press(500, 300); await wait();
  type('typed on XAUUSD');
  const before = log.changes.length;
  chart.update({ symbol: 'EURUSD', interval: '1', candles: bars });
  await wait();
  assert.equal(card(root), null, 'changing instrument closes the editor');
  assert.equal(log.changes.length, before, 'and reports no drawing for the new instrument');

  // A destroyed chart leaves no card and no listener behind.
  chart.setTool('text'); press(300, 200); await wait();
  type('chart goes away');
  chart.destroy();
  assert.equal(card(), null, 'destroy removes the editor');
  pressOutside();
  assert.equal(log.changes.length, before, 'and a later press outside reaches nothing');
  root.remove();
}

// ---------------------------------------------------- 7. touch and the host
{
  // A split pane is small; the page lends the editor a larger host to float on.
  const host = document.createElement('div');
  Object.defineProperties(host, { clientWidth: { value: 1200 }, clientHeight: { value: 800 } });
  document.body.append(host);
  const { root, chart, pointer } = mount({ overlayHost: host });
  host.append(root);
  await wait();
  chart.setTool('text');
  // A finger: the keyboard is raised by the completed tap, not by the touch.
  pointer('pointerdown', 300, 200, { pointerType: 'touch' });
  await wait();
  assert.equal(card(host).parentElement, host, 'the editor is mounted on the host the page offers');
  assert.notEqual(document.activeElement, input(host), 'a touch does not focus the field while the finger is down');
  pointer('pointerup', 300, 200, { pointerType: 'touch' });
  await wait();
  assert.equal(document.activeElement, input(host), 'lifting the finger puts the caret in the note');
  type('from a phone');
  click('.chart-text-editor__submit');
  await wait();
  assert.equal(texts(chart).length, 1);
  chart.destroy(); host.remove();
}

assert.equal(prompts, 0, 'no path opens a browser prompt');
console.log('OK — the text tool types in its own editor: live preview, Enter/Esc/click-away, styling, in-place edit, no browser prompt');
