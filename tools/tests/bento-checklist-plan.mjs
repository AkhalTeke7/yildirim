import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { JSDOM } from 'jsdom';
const dom = new JSDOM('<!doctype html><body></body>', {url:'http://phone.test', pretendToBeVisual:true});
for (const key of ['window','document','navigator','Node','HTMLElement','Element','Event','localStorage','location','CustomEvent','requestAnimationFrame']) Object.defineProperty(globalThis, key, {value:dom.window[key], configurable:true});
window.matchMedia = () => ({addEventListener(){}, removeEventListener(){}});
const {api} = await import('../../app/src/main/assets/remote/js/api.js');
let current = { pair:'EUR / USD', pairLabel:'EUR / USD', setup:'Original', setupLabel:'Original · 5M', timeframe:'5M', pairs:['EUR / USD','Gold / USD'], timeframes:['5M','1M','1H','1W'], groups:[{id:'g1',title:'فارسی',items:[{id:'q1',label:'بررسی روند',checked:false}]}], done:0,total:1,remaining:1 };
let sent;
api.get = async () => current;
api.put = async (_path, body) => { sent=body; current={...current,...body, pairLabel:body.pair}; return current; };
const view = await (await import('../../app/src/main/assets/remote/js/bento/views/checklist.js')).default({toast(){},on(){return () => {};}});
document.body.append(view.node);
// The plan card's ornament is the kit's own dealt artwork, from the same pool as
// every other card — not a second, private illustration. A bespoke candlestick
// diagram was repeated here, and replacing it with another one-off drawing left
// two drawing systems in a document built on one.
const planArt = view.node.querySelector('.b-check-plan > .b-tile__art, .b-check-plan > .b-motif');
assert(planArt, 'the plan card wears the kit artwork layer');
assert(planArt.dataset.motif || planArt.dataset.artPattern,
  'the artwork is a named kit motif, not an anonymous drawing');
assert.equal(view.node.querySelector('.b-check-plan__art'), null, 'the private illustration frame is gone');
assert.equal(view.node.querySelector('.b-check-plan .b-check-art'), null, 'no hand-drawn SVG is left in the plan card');
assert.equal(view.node.querySelector('.b-check-plan__title').textContent, 'Original');
assert.equal(view.node.querySelectorAll('.b-check-plan__pills, .b-check-plan__note').length, 0);
assert.equal(view.node.querySelectorAll('.b-check-head button').length, 0);
assert.equal(view.node.querySelector('.b-check-group__label').getAttribute('dir'), 'auto');
view.node.querySelector('.b-check-plan__edit-title').click();
const panel = document.querySelector('.b-plan-sheet');
assert(panel);
assert.equal(panel.querySelector('select'), null);
assert.equal(panel.querySelectorAll('.b-plan-editor__times').length, 0);
const setup = panel.querySelector('input[aria-label="Plan title"]');
setup.value = 'ستاپ دلخواه';
setup.dispatchEvent(new Event('input', { bubbles: true }));
panel.querySelector('.b-plan-editor__save').click();
await new Promise(resolve => setTimeout(resolve, 0));
assert.deepEqual(sent, { setup: 'ستاپ دلخواه' });
assert(!document.querySelector('.b-plan-sheet'));
assert.equal(view.node.querySelector('.b-check-plan__title').textContent, 'ستاپ دلخواه');
view.node.querySelector('.b-check-plan__edit').click();
assert(document.querySelector('.b-question-editor'));
document.querySelector('.b-sheet .b-corner-close').click();
view.dispose();
const css=readFileSync('app/src/main/assets/remote/styles/bento.css','utf8');
assert.match(css,/\.b-check-group__label\.b-check-text--fa, \.b-check-row__label\.b-check-text--fa \{ text-align: left;/);
const native=readFileSync('app/src/main/java/com/pricealert/dossier/data/checklist/PreTradeChecklist.kt','utf8');
assert.match(native,/"1W", "1MO"/);
console.log('OK — checklist plan title editor, Edit plan questions editor, and removed pair/timeframe pills');
