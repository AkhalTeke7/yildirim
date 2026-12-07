/** npm install --no-save --package-lock=false jsdom
 * node --experimental-default-type=module tools/tests/chart-level-style.mjs
 *
 * A level is styled like every other drawing.
 *
 * The canvas used to paint horizontal and vertical levels with a `[5, 4]` dash
 * fallback, so a level was dashed whatever the toolbar said. The toolbar reads a
 * stored `null` dash as "Solid" and the phone draws an unstyled level solid, so
 * the canvas was the one surface disagreeing with both: the user picked Solid /
 * 1px in the panel and the line stayed dashed and wrong.
 *
 * This pins the contract on all three: a level with no dash is solid, the style
 * controls reach it, and the things a level can do (its alert, its note, lock,
 * duplicate) are still there.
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

// Every stroke, with the style in force when it was painted.
let strokes = [];
const raw = {
  _saved: [],
  measureText: (text) => ({ width: String(text).length * 10 }),
  getImageData: () => ({ data: [0, 0, 0, 255] }),
  strokeRect: (x, y, width, height) => {
    strokes.push({ dash: raw._dash || [], width: raw.lineWidth, color: raw.strokeStyle, extent: Math.max(width, height) });
  },
  fillRect: () => {},
  arc: () => {},
  fillText: (text, x, y) => { (raw._texts ||= []).push({ text: String(text), x, y, font: raw.font, direction: raw.direction }); },
  setLineDash: (value) => { raw._dash = Array.isArray(value) ? value.slice() : []; },
  // Track the path's extent so a handle (an arc, no moveTo) is not mistaken for
  // the line itself — both are painted in the drawing's colour.
  beginPath: () => { raw._path = null; },
  moveTo: (x, y) => { raw._path = { minX: x, maxX: x, minY: y, maxY: y }; },
  lineTo: (x, y) => {
    if (!raw._path) { raw._path = { minX: x, maxX: x, minY: y, maxY: y }; return; }
    raw._path.minX = Math.min(raw._path.minX, x); raw._path.maxX = Math.max(raw._path.maxX, x);
    raw._path.minY = Math.min(raw._path.minY, y); raw._path.maxY = Math.max(raw._path.maxY, y);
  },
  stroke: () => {
    const path = raw._path;
    const extent = path ? Math.max(path.maxX - path.minX, path.maxY - path.minY) : 0;
    strokes.push({ dash: raw._dash || [], width: raw.lineWidth, color: raw.strokeStyle, extent });
  },
  // A real canvas restores the pen on restore(); a no-op would let one drawing's
  // width leak into the next one painted, which is not a thing the chart does.
  save: () => { raw._saved.push({ lineWidth: raw.lineWidth, strokeStyle: raw.strokeStyle, fillStyle: raw.fillStyle, globalAlpha: raw.globalAlpha, _dash: raw._dash }); },
  restore: () => { Object.assign(raw, raw._saved.pop() || {}); },
};
const ctx = new Proxy(raw, {
  get: (target, key) => target[key] ?? (() => {}),
  set: (target, key, value) => { target[key] = value; return true; },
});
dom.window.HTMLCanvasElement.prototype.getContext = () => ctx;
dom.window.HTMLCanvasElement.prototype.setPointerCapture = () => {};

const { createChart } = await import('../../app/src/main/assets/remote/js/chart.js');
const root = document.createElement('div');
Object.defineProperties(root, { clientWidth: { value: 900 }, clientHeight: { value: 500 } });
document.body.append(root);

const levels = [];
const toolChanges = [];
const chart = createChart(root, { onLevel: (target) => levels.push(target), onToolChange: (tool) => toolChanges.push(tool) });
const wait = () => new Promise((resolve) => setTimeout(resolve, 20));
const bars = Array.from({ length: 300 }, (_, i) => ({
  t: 1700000000000 + i * 60000, o: 100, c: 100, h: 110, l: 90, v: 0,
}));
chart.update({ symbol: 'XAUUSD', interval: '1', candles: bars });

const COLOUR = '#123456';
const level = (tool, extra = {}) => ({
  id: `level-${tool}`, tool,
  t1: bars[260].t, p1: 101, t2: bars[260].t, p2: 101,
  color: COLOUR, width: 3.2, ...extra,
});

/**
 * The dash the canvas used for the drawing we just painted: the longest path in
 * its colour, so a short label box stroked in the same colour is not picked up.
 */
function levelStroke() {
  const painted = strokes.filter((stroke) => stroke.color === COLOUR && stroke.extent > 40);
  assert(painted.length, 'the drawing was painted');
  return painted.reduce((longest, stroke) => (stroke.extent >= longest.extent ? stroke : longest));
}

// 1. No stored dash means a solid line, for every tool whose line style the
//    panel offers (markets.js `supportsDash`).
const STYLEABLE = ['h', 'v', 'rect', 'trend', 'ray', 'line', 'measure', 'fib', 'channel', 'long', 'short'];
for (const tool of STYLEABLE) {
  strokes = [];
  const drawing = level(tool, { dash: null, p2: 109, t2: bars[290].t });
  // A position needs a stop to paint at all.
  if (tool === 'long' || tool === 'short') drawing.stopPrice = 97;
  chart.setDrawings([drawing]);
  await wait();
  const stroke = levelStroke();
  assert.deepEqual(stroke.dash, [], `${tool} without a dash paints solid`);
  assert.equal(stroke.width, 3.2, `${tool} keeps its width`);

  strokes = [];
  chart.setDrawings([{ ...drawing, dash: [5, 3] }]);
  await wait();
  assert.deepEqual(levelStroke().dash, [5, 3], `${tool} with a dash paints dashed`);
}

// 2. The style panel reaches the level: Solid clears the dash, the others set it.
strokes = [];
chart.setDrawings([level('v', { dash: [5, 3] })]);
await wait();
assert.deepEqual(levelStroke().dash, [5, 3], 'a dashed level paints dashed');

chart.setSelectionById('level-v');
await wait();
chart.setSelectedStyle({ dash: 'solid' });
await wait();
assert.deepEqual(levelStroke().dash, [], 'choosing Solid on a level really clears the dash');

chart.setSelectedStyle({ dash: 'dotted' });
await wait();
assert.deepEqual(levelStroke().dash, [2, 2], 'choosing Dotted on a level paints dotted');

chart.setSelectedStyle({ width: 6, color: '#654321' });
await wait();
const restyled = strokes.filter((stroke) => stroke.color === '#654321' && stroke.extent > 40)
  .reduce((longest, stroke) => (stroke.extent >= longest.extent ? stroke : longest), { extent: -1 });
assert(restyled, 'the colour reached the level');
assert.equal(chart.getDrawings().find((drawing) => drawing.id === 'level-v').width, 6,
  'the chosen width is stored at the selected 6px maximum');
assert.equal(restyled.width, 7.3,
  'the selected level adds its deliberate 1.3px emphasis above the stored width');

// 3. A note's position is a persisted 3×3 setting on the line, not a fixed
//    attachment to its first anchor. Moving it from top-left to bottom-right
//    visibly moves it across and below the horizontal line.
const noteLine = level('h', { id: 'note-line', note: 'POSITION', notePosition: 'top-left', p2: 101, t2: bars[290].t });
raw._texts = [];
chart.setDrawings([noteLine]);
await wait();
const topLeftText = raw._texts.find((entry) => entry.text === 'POSITION');
assert(topLeftText, 'the drawing note is rendered');
chart.setSelectionById('note-line');
chart.setSelectedStyle({ notePosition: 'bottom-right' });
await wait();
assert.equal(chart.getDrawings()[0].notePosition, 'bottom-right', 'the chosen note position is stored on the drawing');
const bottomRightText = raw._texts.filter((entry) => entry.text === 'POSITION').at(-1);
assert(bottomRightText.x > topLeftText.x, 'right alignment moves the label to the line’s right');
assert(bottomRightText.y > topLeftText.y, 'bottom alignment moves the label below the line');

// 4. Text is one-shot, Persian-friendly and draggable. Its toolbar-facing style
//    properties change the canvas font without enabling any alert action.
//    The note is typed in the chart's own editor card (drawing/text-editor.js);
//    a browser prompt here would block the page, so it must never be asked for.
const canvas = root.querySelector('canvas');
window.prompt = () => { throw new Error('the text tool must not open a browser prompt'); };
chart.setTool('text');
press(300, 200);
await wait();
const noteInput = root.querySelector('.chart-text-editor__input');
assert(noteInput, 'one click opens the in-chart text editor');
assert.equal(chart.getDrawings().some((drawing) => drawing.tool === 'text'), false, 'nothing is stored until the note is confirmed');
assert.equal(toolChanges.at(-1), 'none', 'the click itself returns the tool to the cursor');
noteInput.value = 'سلام بازار';
noteInput.dispatchEvent(new window.Event('input', { bubbles: true }));
noteInput.dispatchEvent(new window.KeyboardEvent('keydown', { key: 'Enter', bubbles: true, cancelable: true }));
await wait();
assert.equal(root.querySelector('.chart-text-editor'), null, 'Enter closes the editor');
let textDrawing = chart.getDrawings().find((drawing) => drawing.tool === 'text');
assert(textDrawing, 'Enter places the text drawing');
assert.equal(textDrawing.text, 'سلام بازار');
assert.equal(textDrawing.fontFamily, 'Vazirmatn', 'Persian-friendly family is the default');
assert.equal(textDrawing.fontSize, 16, 'text starts at a readable size');
assert.equal(toolChanges.at(-1), 'none', 'placing one text item returns to cursor mode');
chart.setSelectionById(textDrawing.id);
chart.setSelectedStyle({ fontFamily: 'Vazirmatn', fontSize: 22, fontWeight: 700, fontStyle: 'italic' });
await wait();
textDrawing = chart.getDrawings().find((drawing) => drawing.id === textDrawing.id);
assert.equal(textDrawing.fontSize, 22);
assert.equal(textDrawing.fontWeight, 700);
assert.equal(textDrawing.fontStyle, 'italic');
const paintedPersian = raw._texts.filter((entry) => entry.text === 'سلام بازار').at(-1);
assert.match(paintedPersian.font, /italic 700 22px "Vazirmatn"/);
assert.equal(paintedPersian.direction, 'rtl', 'Persian text is painted right-to-left');
const originalTime = textDrawing.t1;
function dragText(fromX, fromY, toX, toY) {
  const event = (type, x, y) => {
    const value = new window.MouseEvent(type, { button: 0, clientX: x, clientY: y, bubbles: true });
    Object.defineProperty(value, 'pointerId', { value: 9 });
    canvas.dispatchEvent(value);
  };
  event('pointerdown', fromX, fromY);
  event('pointermove', toX, toY);
  event('pointerup', toX, toY);
}
dragText(300, 200, 350, 230);
await wait();
textDrawing = chart.getDrawings().find((drawing) => drawing.id === textDrawing.id);
assert.notEqual(textDrawing.t1, originalTime, 'dragging the label moves its chart anchor');
// 5. Nothing a level could do was taken away: it is still the thing the menu
//    finds under the pointer, with its own kind of alert.
function press(x, y) {
  const down = new window.MouseEvent('pointerdown', { button: 0, clientX: x, clientY: y, bubbles: true });
  Object.defineProperty(down, 'pointerId', { value: 1 });
  canvas.dispatchEvent(down);
  const up = new window.MouseEvent('pointerup', { button: 0, clientX: x, clientY: y, bubbles: true });
  Object.defineProperty(up, 'pointerId', { value: 1 });
  canvas.dispatchEvent(up);
}
function pressLevel(x, y) {
  press(x, y); // first tap selects the drawing
  press(x, y); // second deliberate tap opens its object menu
}

chart.setDrawings([{ ...level('v', { dash: null }), id: 'vertical', color: '#123456' }]);
await wait();
// The vertical rule runs the full height; its middle is inside the plot.
pressLevel(450 - 4, 250);
await wait();
if (!levels.length) {
  // Geometry depends on the sample data, so probe a few columns before giving up.
  for (let x = 40; x < 880 && !levels.length; x += 20) { pressLevel(x, 250); await wait(); }
}
assert(levels.length, 'a level can still be found under the pointer');
assert.equal(levels.at(-1).kind, 'vertical', 'a vertical level still reports itself as one');
assert(Number.isFinite(levels.at(-1).time), 'a vertical level still carries its time, so it can arm a time alert');

console.log(`OK — ${STYLEABLE.length} drawings are styled, notes retain their 3×3 anchor, and Persian text is one-shot, editable and draggable`);
