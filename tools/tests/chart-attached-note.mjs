/** npm install --no-save --package-lock=false jsdom@24
 * node tools/tests/chart-attached-note.mjs */
import assert from 'node:assert/strict';
import { JSDOM } from 'jsdom';
const dom = new JSDOM('<!doctype html><body></body>', { url: 'http://chart.test' });
for (const key of ['window','document','navigator']) Object.defineProperty(globalThis,key,{value:dom.window[key],configurable:true});
globalThis.ResizeObserver = class { observe() {} disconnect() {} };
window.requestAnimationFrame = fn => window.setTimeout(fn, 1); window.cancelAnimationFrame = id => window.clearTimeout(id);
let paints = [];
window.HTMLCanvasElement.prototype.getContext = () => new Proxy({
  measureText: text => ({width:String(text).length * 6}),
  strokeRect: (...args) => paints.push(['rect', ...args]),
  fillText: (...args) => paints.push(['text', ...args]),
}, {get: (target,key) => target[key] || (() => {}), set:(target,key,value) => (target[key]=value,true)});
const { createChart } = await import('../../app/src/main/assets/remote/js/chart.js');
const root = document.createElement('div'); root.className = 'chart';
let w = 800, h = 400;
Object.defineProperties(root,{clientWidth:{get:()=>w},clientHeight:{get:()=>h}});
root.getBoundingClientRect = () => ({left:0,top:0,width:w,height:h,right:w,bottom:h});
document.body.append(root);
const bars = Array.from({length:100},(_,i) => ({t:1700000000000+i*60000,o:100,c:100,h:110,l:90,v:0}));
let changes = [];
const chart = createChart(root,{onDrawingsChange: value => changes.push(value)});
chart.update({ symbol:'X',interval:'1',candles:bars });
const canvas = root.querySelector('canvas');
canvas.getBoundingClientRect = root.getBoundingClientRect;
const line = {id:'line',tool:'trend',t1:bars[65].t,p1:100,t2:bars[85].t,p2:104,notePosition:'middle-center'};
chart.setDrawings([line]);
await new Promise(resolve => setTimeout(resolve,30));
const point = chart.drawingPoint('line');
assert(point && Number.isFinite(point.x));
const move = (p) => canvas.dispatchEvent(new window.MouseEvent('pointermove',{clientX:p.x,clientY:p.y,bubbles:true}));
const add = root.querySelector('.chart-note-add');
move({x:point.x + 45, y:point.y});
await new Promise(resolve => setTimeout(resolve, 320));
assert(add.hidden, 'hover away from configured position does not reveal the target');
move(point);
assert.equal(add.hidden,false,'hovering the configured note location exposes its action');
const marker = root.querySelector('.chart-note-marker');
assert(marker.hidden, 'no marker on hover alone');
chart.setSelectionById('line');
await new Promise(resolve => setTimeout(resolve, 30));
assert(!marker.hidden && marker.textContent === '' && marker.hasAttribute('aria-label'), 'selecting the tool reveals its note anchor without hovering it');
marker.click();
assert(root.querySelector('.chart-attached-note textarea'));
root.querySelector('.chart-attached-note [aria-label="Cancel"]').click();
move(point);
const position = [add.style.left, add.style.top];
move({x:point.x + 5, y:point.y + 3});
assert.deepEqual([add.style.left, add.style.top], position, 'the note target stays at its anchor as the mouse moves');
assert.equal(add.textContent, '', 'the target is a text cursor, not a moving plus');
add.click();
const input = root.querySelector('.chart-attached-note textarea');
assert(input,'the note target opens an inline editor');
input.value = 'بررسی روند'; input.dispatchEvent(new window.Event('input'));
root.querySelector('.chart-attached-note [aria-label=Bold]').click();
root.querySelector('.chart-attached-note [aria-label=Italic]').click();
root.querySelector('.chart-attached-note [aria-label="Larger text"]').click();
root.querySelector('[aria-label="Vertical text position"]').value = 'bottom';
root.querySelector('[aria-label="Horizontal text position"]').value = 'right';
assert.equal(changes.length, 0, 'format preview does not commit a drawing');
root.querySelector('.chart-attached-note .chart-text-editor__submit').click();
assert.deepEqual(changes.at(-1)[0].noteStyle, { fontFamily: 'Vazirmatn', fontSize: 14, fontWeight: 700, fontStyle: 'italic' });
assert.equal(changes.at(-1)[0].color, undefined, 'typing style never changes the stroke');
assert.equal(changes.at(-1)[0].note, 'بررسی روند');
assert.equal(changes.at(-1)[0].notePosition, 'bottom-right');
assert.equal(root.querySelector('.chart-attached-note'),null);
chart.undo();
assert(!changes.at(-1)[0].note,'note edit is undoable');
// The label stays centered on its rectangle in both orientations; the Persian
// and English lines use the same drawing-relative anchor instead of viewport pixels.
const rect = {...line, id:'box', tool:'rect', note:'آزمایش\nTest', notePosition:'middle-center'};
async function rectangleFrame() {
  paints = []; window.dispatchEvent(new window.Event('resize'));
  await new Promise(resolve => setTimeout(resolve,30));
  const box = paints.filter(p => p[0] === 'rect').at(-1);
  const text = paints.filter(p => p[0] === 'text' && p[1] === 'آزمایش').at(-1);
  assert(box && text, 'rectangle and Persian text were painted');
  const textWidth = 'آزمایش'.length * 6;
  assert(Math.abs((text[2] + textWidth/2) - (box[1] + box[3]/2)) < 0.01, 'label remains horizontally centered on rectangle');
  assert(paints.some(p => p[0] === 'text' && p[1] === 'Test'), 'multiline labels are drawn as separate lines');
}
chart.setDrawings([rect]); await rectangleFrame();
// The interactive area must cover the actual painted glyphs for all nine
// positions, including a long label, not just the shape's corner or centre.
for (const vertical of ['top', 'middle', 'bottom']) {
  for (const horizontal of ['left', 'center', 'right']) {
    const label = 'Long text label';
    chart.setDrawings([{...rect, note: label, notePosition: `${vertical}-${horizontal}`}]);
    paints = [];
    await new Promise(resolve => setTimeout(resolve, 25));
    const text = paints.filter(p => p[0] === 'text' && p[1] === label).at(-1);
    assert(text, `painted ${vertical}-${horizontal}`);
    const width = label.length * 6;
    move({x:text[2] + width - 3, y:text[3] - 6});
    assert(!add.hidden, `hover on text at ${vertical}-${horizontal} exposes target`);
    assert.equal(canvas.style.cursor, 'text', 'the first hover uses the text insertion cursor');
    const left = parseFloat(add.style.left), top = parseFloat(add.style.top);
    assert(left <= text[2] && left + parseFloat(add.style.width) >= text[2] + width,
      `target covers full rendered text at ${vertical}-${horizontal}`);
    assert(top <= text[3] - 6 && top + parseFloat(add.style.height) >= text[3] - 6);
    assert(!add.hasAttribute('title'), 'no native tooltip obscures text');
  }
}
chart.setDrawings([rect]);
w = 400; h = 800; await rectangleFrame();
w = 800; h = 400; window.dispatchEvent(new window.Event('resize'));
await new Promise(resolve => setTimeout(resolve,30));
chart.setDrawings([line]); await new Promise(resolve => setTimeout(resolve,30));
const touchAt = chart.drawingPoint('line');
for (const type of ['pointerdown', 'pointerup']) {
  const event = new window.MouseEvent(type, {clientX:touchAt.x, clientY:touchAt.y, bubbles:true, button:0});
  Object.defineProperties(event, {pointerType:{value:'touch'}, pointerId:{value:1}});
  canvas.dispatchEvent(event);
}
assert(root.querySelector('.chart-attached-note textarea'), 'a touch at the configured anchor opens the editor directly');
root.querySelector('.chart-attached-note textarea').value = 'discarded';
root.querySelector('.chart-attached-note textarea').dispatchEvent(new window.Event('input'));
root.querySelector('.chart-attached-note [aria-label=Bold]').click();
root.querySelector('.chart-attached-note button[type=button]').click();
assert.equal(chart.getDrawings()[0].note || '', '', 'cancel preserves the original note');
chart.setDrawings([{...line,id:'brush',tool:'brush',points:[{t:bars[65].t,p:100},{t:bars[85].t,p:104}]}]);
await new Promise(resolve => setTimeout(resolve,20));
move(point);
await new Promise(resolve => setTimeout(resolve,350));
assert(add.hidden,'freehand has no note action');
assert.equal(chart.setNoteById('brush', 'not allowed'), false, 'freehand cannot acquire a note through the chart API');
chart.destroy(); assert.equal(root.querySelector('.chart-note-add'), null);
console.log('OK — fixed-position note target, touch editing, inline save/undo, no freehand note');
