/** npm install --no-save --package-lock=false jsdom@24
 * node tools/tests/bento-checklist-replay-range.mjs */
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { JSDOM } from 'jsdom';
const dom = new JSDOM('<!doctype html><body></body>', { url: 'http://phone.test', pretendToBeVisual: true });
for (const key of ['window','document','navigator','Node','HTMLElement','Element','localStorage','location','CustomEvent']) {
  Object.defineProperty(globalThis, key, { value: dom.window[key], configurable: true });
}
window.matchMedia = () => ({ addEventListener() {}, removeEventListener() {} });
const { replayPicker } = await import('../../app/src/main/assets/remote/js/bento/replay-picker.js');
const picker = replayPicker('2024-01-10', '09:30');
document.body.append(picker.node);
picker.date.min = '2024-01-01'; picker.date.max = '2024-02-28';
picker.endDate.min = '2024-01-01'; picker.endDate.max = '2024-02-28';
picker.endDate.value = '2024-01-12';
assert.equal(picker.date.value, '2024-01-10');
picker.node.querySelector('[aria-label="Choose replay end date"]').click();
picker.node.querySelector('[aria-label="2024-01-20"]').click();
assert.equal(picker.endDate.value, '2024-01-20');
assert.equal(picker.date.value, '2024-01-10', 'choosing an end never changes the start');
picker.node.querySelector('[aria-label="Choose replay start date"]').click();
picker.node.querySelector('[aria-label="2024-01-15"]').click();
assert.equal(picker.date.value, '2024-01-15');
assert.equal(picker.endDate.value, '2024-01-20');
const { api } = await import('../../app/src/main/assets/remote/js/api.js');
api.get = async () => ({ groups: Array.from({ length: 4 }, (_, i) => ({ id: `g${i}`, title: i === 3 ? 'تست فارسی' : `Group ${i}`, items: [{ id: `q${i}`, label: i === 3 ? 'بررسی روند' : 'Check', checked: false }] })), total: 4, done: 0 });
const checklist = (await import('../../app/src/main/assets/remote/js/bento/views/checklist.js')).default;
const page = await checklist({ parts: [], toast() {}, on() { return () => {}; } });
document.body.append(page.node || page);
const card = document.querySelector('[data-group="g3"]');
assert(card.querySelector('.b-check-group__label.b-check-text--fa'));
assert(card.querySelector('.b-check-row__label.b-check-text--fa'));
assert.equal(card.querySelector('.b-check-group__label').dir, 'auto');
assert(card.querySelector('.b-check-group__badge > svg:not(.b-icon-badge)'), 'custom group icon uses the same simple circular container');
const art = card.querySelector('.b-check-group__art');
assert.equal(art.getAttribute('preserveAspectRatio'), 'xMidYMid meet');
assert.equal(art.getAttribute('viewBox'), '-10 -10 320 230');
const root = new URL('../../app/src/main/', import.meta.url);
const routes = readFileSync(new URL('java/com/pricealert/dossier/remote/FeatureRoutes.kt', root), 'utf8');
assert.equal((routes.match(/minOf\(ReplayClock\.reservedDayStart\(it\.time\), requestedEnd\)/g) || []).length, 2, 'both single and burst steps honor the boundary before settling');
assert(routes.includes('minOf(ReplayClock.reservedDayStart(it), requestedEnd)'), 'initial seed is also bounded');
console.log('OK — checklist Persian/art and replay start/end picker and server boundary guards');
