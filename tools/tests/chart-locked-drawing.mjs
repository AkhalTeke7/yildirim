/** npm install --no-save --package-lock=false jsdom
 * node --experimental-default-type=module tools/tests/chart-locked-drawing.mjs
 *
 * A locked drawing is still reachable, and a tap opens the menu of the drawing
 * that was tapped.
 *
 * "Lock position" sits right above "Delete" in the drawing menu. Once a drawing
 * was locked, a press on it selected it and then started no gesture at all — and
 * the menu only ever opened at the end of a gesture. So the one row that could
 * unlock it was unreachable: the drawing could not be dragged, the Delete key,
 * the eraser and "Clear drawings" all skip locked drawings, and nothing on the
 * canvas shows a lock. A text note locked by one stray click was stuck for good
 * (notes live only in this browser, so the phone could not rescue it either).
 *
 * The second half is the same complaint from another direction: a note or a line
 * lying over a rectangle opened the *rectangle's* menu and handed it the
 * selection, so "Delete" removed the box and never the note.
 *
 * This pins:
 *   - one tap on a locked drawing opens its menu (selection reason `tap`, or the
 *     box / level callback where the page uses those)
 *   - a locked drawing still resists dragging, Delete, the eraser and clear-all
 *   - dragging from a locked drawing pans the chart instead of freezing it
 *   - after unlocking, the same drawing moves and deletes again
 *   - a tap on a note over a rectangle belongs to the note, not to the box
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

const raw = {
  measureText: (text) => ({ width: String(text).length * 10 }),
  getImageData: () => ({ data: [0, 0, 0, 255] }),
};
const ctx = new Proxy(raw, {
  get: (target, key) => target[key] ?? (() => {}),
  set: (target, key, value) => { target[key] = value; return true; },
});
dom.window.HTMLCanvasElement.prototype.getContext = () => ctx;
dom.window.HTMLCanvasElement.prototype.setPointerCapture = () => {};

const { createChart } = await import('../../app/src/main/assets/remote/js/chart.js');

const wait = (ms = 20) => new Promise((resolve) => setTimeout(resolve, ms));
const bars = Array.from({ length: 300 }, (_, i) => ({ t: 1700000000000 + i * 60000, o: 100, c: 100, h: 110, l: 90, v: 0 }));
const at = (index) => bars[index].t;

async function mount({ objectMenus = true } = {}) {
  const workspace = document.createElement('div');
  workspace.className = 'chart-card';
  const root = document.createElement('div');
  Object.defineProperties(root, { clientWidth: { value: 900 }, clientHeight: { value: 500 } });
  workspace.append(root);
  document.body.append(workspace);
  const log = { changes: [], selections: [], boxes: [], levels: [] };
  const chart = createChart(root, {
    onDrawingsChange: (list) => log.changes.push(list),
    onSelectionChange: (drawing, selection, reason) => log.selections.push({ id: drawing?.id || null, ids: selection.map((d) => d.id), reason }),
    // A split pane has no level menu (and a bare chart has neither).
    ...(objectMenus ? { onBoxAlert: (box) => log.boxes.push(box), onLevel: (level) => log.levels.push(level) } : {}),
  });
  chart.update({ symbol: 'XAUUSD', interval: '1', candles: bars });
  const canvas = root.querySelector('canvas');
  const pointer = (type, x, y) => {
    const event = new window.MouseEvent(type, { button: 0, clientX: x, clientY: y, bubbles: true, cancelable: true });
    Object.defineProperty(event, 'pointerId', { value: 1 });
    canvas.dispatchEvent(event);
    return event;
  };
  const tap = (point) => { pointer('pointerdown', point.x, point.y); pointer('pointerup', point.x, point.y); };
  const drag = (from, dx, dy) => {
    pointer('pointerdown', from.x, from.y);
    for (let step = 1; step <= 4; step += 1) pointer('pointermove', from.x + (dx * step) / 4, from.y + (dy * step) / 4);
    pointer('pointerup', from.x + dx, from.y + dy);
  };
  const key = (name) => {
    const event = new window.KeyboardEvent('keydown', { key: name, bubbles: true, cancelable: true });
    canvas.dispatchEvent(event);
    return event;
  };
  // A Persian note is right-to-left: it is painted to the left of its anchor.
  const onNote = (id) => { const point = chart.drawingPoint(id); return { x: point.x - 20, y: point.y - 6 }; };
  const close = () => { chart.destroy(); workspace.remove(); };
  // At the live edge the first bars of a pan only close the gap right of the
  // last candle, so the candles stand still. Step back into history once, so
  // every pan measured below moves the chart one to one.
  await wait();
  drag({ x: 120, y: 60 }, 160, 0);
  await wait();
  return { chart, canvas, log, pointer, tap, drag, key, onNote, close };
}

// Bars 235…295 and prices 92…108 are on screen in this 900×500 harness.
const NOTE_BAR = 262;
const note = (extra = {}) => ({ id: 'note', tool: 'text', text: 'سلام خوبی', t1: at(NOTE_BAR), t2: at(NOTE_BAR), p1: 100, p2: 100,
  color: '#111111', fontFamily: 'Vazirmatn', fontSize: 16, fontWeight: 700, fontStyle: 'italic', ...extra });
const empty = { x: 120, y: 60 };

// ------------------------------------------- 1. the stuck note: locked text
{
  const { chart, log, tap, drag, key, onNote, close } = await mount();
  // Exactly what the browser had stored: a note that was locked in an earlier visit.
  chart.setDrawings([note({ locked: true })]);
  await wait();
  const spot = onNote('note');
  assert(spot.x > 150 && spot.x < 700 && spot.y > 100 && spot.y < 400, 'the note is on screen');

  // One tap opens its menu. The press only selects; the release is the tap.
  log.selections.length = 0;
  tap(spot);
  assert.deepEqual(log.selections.map((entry) => `${entry.id}:${entry.reason}`), ['note:tap'],
    'a completed click on a locked note selects it and opens its menu once');
  assert.equal(log.boxes.length + log.levels.length, 0);
  // And it keeps answering: the menu is not a one-off.
  tap(empty);
  log.selections.length = 0;
  tap(spot);
  assert.equal(log.selections.at(-1).reason, 'tap', 'the menu can be reopened after it was dismissed');

  // It is still locked: nothing moves or removes it.
  const changes = log.changes.length;
  const before = chart.drawingPoint('note');
  log.selections.length = 0;
  drag(spot, 80, 0);
  await wait();
  assert.equal(log.changes.length, changes, 'dragging a locked note does not edit it');
  assert.deepEqual({ t1: chart.findDrawing('note').t1, p1: chart.findDrawing('note').p1 }, { t1: at(NOTE_BAR), p1: 100 });
  assert(!log.selections.some((entry) => entry.reason === 'tap'), 'a drag is not a tap: no menu pops up at the end');
  // …but the chart is not frozen under it: the drag pans, like empty space does.
  const after = chart.drawingPoint('note');
  assert(Math.abs(after.x - before.x - 80) < 12, `dragging from a locked note pans the chart with the pointer (moved ${after.x - before.x}px)`);

  const moved = onNote('note');
  tap(moved);
  key('Delete');
  key('Backspace');
  chart.deleteSelected();
  assert(chart.findDrawing('note'), 'Delete does not remove a locked note');
  chart.setTool('erase');
  tap(moved);
  assert(chart.findDrawing('note'), 'the eraser does not remove a locked note');
  chart.setTool('none');
  chart.clearDrawings();
  await wait();
  assert(chart.findDrawing('note'), '"Clear drawings" keeps a locked note');
  assert.equal(log.changes.length, changes, 'and none of that was reported as a change');

  // The way out: tap, then "Unlock position".
  tap(moved);
  assert.equal(log.selections.at(-1).reason, 'tap');
  chart.toggleSelectedLock();
  await wait();
  assert.equal(chart.findDrawing('note').locked, false, 'the menu row unlocks it');
  assert.equal(log.changes.at(-1).find((d) => d.id === 'note').locked, false, 'and the unlock is saved');

  // Unlocked, it behaves like any note again: it drags…
  drag(moved, 60, -40);
  await wait();
  const dragged = chart.findDrawing('note');
  assert(dragged.t1 !== at(NOTE_BAR) && dragged.p1 !== 100, 'an unlocked note follows the drag');
  // …and it deletes.
  tap(onNote('note'));
  key('Delete');
  await wait();
  assert.equal(chart.findDrawing('note'), null, 'an unlocked note can be deleted');
  close();
}

// ------------------------------ 2. every locked tool answers, with the right menu
{
  const { chart, log, tap, drag, close } = await mount();
  chart.setDrawings([
    { id: 'box', tool: 'rect', t1: at(238), t2: at(254), p1: 108, p2: 103, locked: true },
    { id: 'level', tool: 'h', t1: at(238), t2: at(238), p1: 94, p2: 94, locked: true },
    { id: 'moment', tool: 'v', t1: at(282), t2: at(282), p1: 100, p2: 100, locked: true },
    { id: 'line', tool: 'trend', t1: at(260), t2: at(276), p1: 99, p2: 99, locked: true },
  ]);
  await wait();

  // A rectangle and the two levels have their own menus on the page.
  tap(chart.drawingPoint('box'));
  assert.deepEqual(log.boxes.pop(), { top: 108, bottom: 103, source: 'drawing', id: 'box', tool: 'rect', locked: true },
    'a locked rectangle publishes its box, flagged as locked');
  tap(chart.drawingPoint('level'));
  assert.deepEqual(log.levels.pop(), { kind: 'horizontal', price: 94, id: 'level', tool: 'h', locked: true });
  const moment = chart.drawingPoint('moment');
  tap({ x: moment.x, y: 60 });
  assert.deepEqual(log.levels.pop(), { kind: 'vertical', time: at(282), id: 'moment', tool: 'v', locked: true });

  // Anything else opens the selection menu.
  log.selections.length = 0;
  tap(chart.drawingPoint('line'));
  assert.deepEqual(log.selections.at(-1), { id: 'line', ids: ['line'], reason: 'tap' });
  assert.equal(log.boxes.length + log.levels.length, 0);

  // A locked box does not swallow the pan either, and a pan publishes nothing.
  const before = chart.drawingPoint('box');
  drag(before, 70, 0);
  await wait();
  assert(Math.abs(chart.drawingPoint('box').x - before.x - 70) < 12, 'dragging inside a locked rectangle pans the chart');
  assert.equal(log.boxes.length, 0, 'a pan is not a tap');
  assert.equal(chart.findDrawing('box').t1, at(238), 'and the rectangle stays where it is');

  // Unlocking by id — what the box menu does — makes it draggable again.
  chart.toggleLockById('box');
  await wait();
  tap(chart.drawingPoint('box')); // selecting is a click; only the next drag moves it
  await wait();
  drag(chart.drawingPoint('box'), 30, 0);
  await wait();
  assert.notEqual(chart.findDrawing('box').t1, at(238), 'an unlocked rectangle moves');
  close();
}

// A chart without box / level menus (a split pane has no level menu) must not
// leave those tools trapped: they fall back to the selection menu.
{
  const { chart, log, tap, close } = await mount({ objectMenus: false });
  chart.setDrawings([
    { id: 'box', tool: 'rect', t1: at(238), t2: at(254), p1: 108, p2: 103, locked: true },
    { id: 'level', tool: 'h', t1: at(238), t2: at(238), p1: 94, p2: 94, locked: true },
  ]);
  await wait();
  tap(chart.drawingPoint('level'));
  assert.deepEqual(log.selections.at(-1), { id: 'level', ids: ['level'], reason: 'tap' });
  tap(chart.drawingPoint('box'));
  assert.deepEqual(log.selections.at(-1), { id: 'box', ids: ['box'], reason: 'tap' });
  close();
}

// A group with a locked member: the tap still opens the menu (it offers Ungroup).
{
  const { chart, log, tap, close } = await mount();
  chart.setDrawings([
    { id: 'a', tool: 'trend', t1: at(245), t2: at(275), p1: 104, p2: 104, groupId: 'g', locked: true },
    { id: 'b', tool: 'trend', t1: at(245), t2: at(275), p1: 96, p2: 96, groupId: 'g' },
  ]);
  await wait();
  tap(chart.drawingPoint('b'));
  const last = log.selections.at(-1);
  assert.equal(last.reason, 'tap', 'a group that holds a locked drawing opens its menu');
  assert.deepEqual(last.ids.slice().sort(), ['a', 'b']);
  close();
}

// ------------------------------ 3. the menu belongs to the drawing that was tapped
{
  const { chart, log, tap, key, onNote, close } = await mount();
  chart.setDrawings([
    { id: 'box', tool: 'rect', t1: at(240), t2: at(285), p1: 108, p2: 92 },
    note(),                       // unlocked, lying inside the rectangle
  ]);
  await wait();
  const spot = onNote('note');

  // First tap selects the visible topmost note (a drag may follow).
  tap(spot);
  assert.equal(log.boxes.length, 0, 'a tap on a note inside a rectangle is not a tap on the rectangle');
  assert.deepEqual(log.selections.at(-1), { id: 'note', ids: ['note'], reason: 'press' });
  // The same spot cycles to the rectangle below, then back to the note above.
  tap(spot);
  assert.equal(log.selections.at(-1).id, 'box', 'overlap click cycles to the next drawing below');
  tap(spot);
  assert.equal(log.boxes.length, 0);
  assert.deepEqual(log.selections.at(-1), { id: 'note', ids: ['note'], reason: 'press' }, 'cycling back selects the note again');
  // So Delete removes the note — it used to remove the rectangle.
  key('Delete');
  await wait();
  assert.equal(chart.findDrawing('note'), null, 'Delete removes the tapped note');
  assert(chart.findDrawing('box'), 'and leaves the rectangle under it alone');

  // The rectangle itself still answers where nothing lies on it.
  const centre = chart.drawingPoint('box');
  const openBox = { x: centre.x + 60, y: centre.y + 40 };
  tap(openBox); // first click selects
  tap(openBox); // second click opens the existing object menu
  assert.equal(log.boxes.pop()?.id, 'box', 'the selected rectangle still opens its menu');

  // The same holds for a locked note over a rectangle: its menu, at once.
  chart.setDrawings([{ id: 'box', tool: 'rect', t1: at(240), t2: at(285), p1: 108, p2: 92 }, note({ locked: true })]);
  await wait();
  log.selections.length = 0;
  tap(onNote('note'));
  assert.equal(log.boxes.length, 0);
  assert.deepEqual(log.selections.at(-1), { id: 'note', ids: ['note'], reason: 'tap' });
  close();
}

console.log('OK — a locked drawing opens its menu on a tap, pans on a drag and moves again once unlocked; a note over a box owns its tap');
