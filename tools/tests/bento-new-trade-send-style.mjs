/** npm install --no-save --package-lock=false jsdom@24
 * node tools/tests/bento-new-trade-send-style.mjs */
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { JSDOM } from 'jsdom';
const dom = new JSDOM('<!doctype html><html><body></body></html>', { url: 'http://phone.test' });
for (const name of ['window', 'document', 'Node', 'HTMLElement', 'location', 'localStorage']) globalThis[name] = dom.window[name];
globalThis.requestAnimationFrame = cb => setTimeout(cb, 0);
window.matchMedia = () => ({ matches: false, addEventListener() {}, removeEventListener() {} });
const { api } = await import('../../app/src/main/assets/remote/js/api.js');
const writes = [];
api.get = async path => path.includes('strategies') ? { strategies: ['Breakout'] } : { folders: [{id:'live',name:'Live'}, {id:'backtest',name:'Backtest'}] };
api.post = async (path, payload) => { writes.push({ path, payload }); return {}; };
api.put = async (path, payload) => { writes.push({ path, payload }); return {}; };
const { openTradeEditorSheet } = await import('../../app/src/main/assets/remote/js/bento/flows.js');
let reloaded = 0;
const ctx = { toast() {} };
const sheet = openTradeEditorSheet(ctx, null, () => { reloaded++; }, {journal:'backtest'});
await new Promise(r => setTimeout(r, 0));
assert(sheet.panel.classList.contains('b-send-sheet'));
// Field's shared row flex-basis must not turn into a 220px height in a
// vertically stacked card. Verify the scoped override against the real DOM.
const css = readFileSync(new URL('../../app/src/main/assets/remote/styles/bento.css', import.meta.url), 'utf8');
const style = document.createElement('style');
// jsdom's CSS parser does not support all modern rules in the full stylesheet.
const sizingRules = css.match(/^\.b-field\s*\{[^}]*\}/m)?.[0] + '\n' + css.match(/\.b-new-trade-sheet \.b-send-card > \.b-field\s*\{[^}]*\}/)?.[0];
style.textContent = sizingRules; document.head.append(style);
const stackedField = sheet.root.querySelector('.b-send-card > .b-field');
assert(stackedField); assert.equal(window.getComputedStyle(stackedField).flex, '0 0 auto');
assert.equal(window.getComputedStyle(stackedField).minHeight, '74px');
assert.deepEqual([...sheet.root.querySelectorAll('.b-send-card__label')].map(n => n.textContent),
  ['Instrument & date', 'Trade setup', 'Result', 'Send journal to', 'Strategies · pick one or more', 'Note', 'Photos · up to six']);
const field = label => sheet.root.querySelector(`[aria-label="${label}"]`);
function type(label, value) { const el = field(label); assert(el, label); el.value = value; el.dispatchEvent(new window.Event('input', { bubbles: true })); }
const save = [...sheet.root.querySelectorAll('button')].find(b => b.textContent.includes('Pin to journal'));
save.click(); assert(sheet.root.textContent.includes('Enter an instrument')); assert.equal(writes.length, 0);
type('Instrument', 'Gold / USD'); type('Notes', 'Manual trade note');
field('Direction').value = 'Short'; field('Direction').dispatchEvent(new window.Event('change', {bubbles:true}));
type('Entry', '3613'); type('Stop', '3630'); type('Target', '3559');
save.click(); await new Promise(r => setTimeout(r, 0));
assert.equal(writes[0].path, '/api/journal/trades');
assert.equal(writes[0].payload.journal, 'backtest');
assert.equal(writes[0].payload.direction, 'Short');
assert.equal(writes[0].payload.result, 'OPEN');
assert.equal(writes[0].payload.entry, '3613');
assert.deepEqual(writes[0].payload.strategies, ['Breakout']);
assert.equal(writes[0].payload.note, 'Manual trade note');
assert.deepEqual(writes[0].payload.images, []); assert.equal(reloaded, 1);
const edit = openTradeEditorSheet(ctx, {id: 7, pair:'Gold', journalDate:'2026-11-27', direction:'Long', result:'OPEN', note:'existing', strategies:['Breakout']});
// Editing uses the same Send-to-journal card language as a new trade: the
// trader asked for the same UI on both paths, not a second bare form.
assert(edit.panel.classList.contains('b-new-trade-sheet'));
assert(edit.panel.classList.contains('b-send-sheet'));
assert.equal(edit.root.querySelector('.b-send-topbar__title').textContent, 'Edit trade');
assert.deepEqual([...edit.root.querySelectorAll('.b-send-card__label')].map(n => n.textContent),
  ['Instrument & date', 'Trade setup', 'Result', 'Send journal to', 'Strategies · pick one or more', 'Note', 'Photos · up to six']);
assert(edit.root.textContent.includes('Save dossier'));
edit.close();
const native = readFileSync(new URL('../../app/src/main/java/com/pricealert/dossier/ui/journal/JournalScreen.kt', import.meta.url), 'utf8');
assert(native.includes('JournalEditorCard(includeBentoFields, BentoTone.VIOLET'));
assert(native.includes('JournalEditorCard(includeBentoFields, BentoTone.RUST'));
assert(native.includes('if (initial == null) "File the dossier" else "Save dossier"'));
console.log('OK — manual Bento trade cards, validation, real data and unchanged edit flow');
