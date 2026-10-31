/** DOM/canvas-command tests. This is not an actual PNG rasterization test. */
import assert from 'node:assert/strict';
import { readFile } from 'node:fs/promises';
import { JSDOM } from 'jsdom';
const dom = new JSDOM('<body></body>', { url: 'http://phone.test' });
for (const key of ['window', 'document', 'navigator', 'localStorage', 'location'])
  Object.defineProperty(globalThis, key, { value: dom.window[key], configurable: true });
const presets = JSON.parse(await readFile(new URL('../../app/src/main/assets/remote/share-presets.json', import.meta.url)));
const calls = [], texts = [], urls = [], revoked = [], downloads = [];
globalThis.fetch = async (url) => { calls.push(url); return { ok: true, json: async () => presets }; };
globalThis.Image = class {
  constructor() { this.naturalWidth = 1600; this.naturalHeight = 1000; }
  set src(value) { urls.push(value); queueMicrotask(() => value.includes('broken') ? this.onerror() : this.onload()); }
};
const drawing = new Proxy({ measureText: (text) => ({ width: String(text).length * 14 }),
  fillText: (text) => texts.push(text), createLinearGradient: () => ({ addColorStop() {} }),
}, { get: (obj, key) => obj[key] ?? (() => {}), set: (obj, key, value) => { obj[key] = value; return true; } });
dom.window.HTMLCanvasElement.prototype.getContext = () => drawing;
dom.window.HTMLCanvasElement.prototype.toBlob = function (fn, type) { fn(new window.Blob(['test only'], { type })); };
dom.window.HTMLAnchorElement.prototype.click = function () { downloads.push(this.download); };
URL.createObjectURL = () => `blob:fixture-${downloads.length}`;
URL.revokeObjectURL = (url) => revoked.push(url);
globalThis.File = window.File;
const { drawShareCard, openShareCard } = await import('../../app/src/main/assets/remote/js/share-card.js');
const trade = { id: 19, pair: 'EUR / USD', journalDate: '2026-11-01', outcome: 'LOSS', direction: 'Short',
  pnlValue: -37.5, pnl: '-37.5', entry: '1.17', exit: '1.18', strategies: ['Retest'], note: 'A real note', images: [{ src: '/phone/chart.png', url: '/api/journal/images/chart.png', caption: 'My chart' }] };
const unchanged = JSON.stringify(trade);
for (const theme of presets.themes) {
  const canvas = drawShareCard(document.createElement('canvas'), trade, 'Trader', theme, null);
  assert.equal(canvas.width, 1440); assert.equal(canvas.height, 960);
  assert(texts.includes('-37.50 USD')); assert(texts.includes('LOSS')); assert(texts.includes('EUR / USD'));
  assert(texts.includes('SHORT · Retest')); assert(texts.includes('Trader')); assert(texts.includes('A real note'));
}
texts.length = 0;
drawShareCard(document.createElement('canvas'), { ...trade, pnlValue: null, pnl: '' }, '', presets.themes[0], null);
assert(texts.includes('— USD')); assert(!texts.includes('0.00 USD'), 'Do not fabricate missing PnL or R-multiple');
const dialog = await openShareCard(trade);
assert(dialog.node.querySelector('canvas'));
assert.equal(dialog.node.querySelectorAll('.share-card-photos:not(.share-card-characters) .share-card-photo').length, 3);
assert.equal(dialog.node.querySelectorAll('.share-card-characters .share-card-photo').length, 11);
assert(urls.some((url) => url.startsWith('/api/journal/images/chart.png?token=')));
assert(urls.includes('/images/share/characters/supplied-26.png'));
assert.equal(dialog.node.querySelectorAll('.chip').length, 5);
assert(urls.includes('/images/share/alpine.jpg'));
assert.deepEqual(calls, ['/share-presets.json'], 'No API mutation needed for sharing');
const button = (text) => [...dialog.node.querySelectorAll('button')].find((b) => b.textContent === text);
assert(button('Share PNG').disabled);
const input = dialog.node.querySelector('input:not([type="file"])');
input.value = 'Trader'; input.dispatchEvent(new window.Event('input'));
const tick = () => new Promise((resolve) => setTimeout(resolve, 0));
await tick(); assert(!button('Save PNG').disabled);
button('Your anime artwork').click(); await tick();
assert(urls.includes('/images/share/characters/supplied-anime.png'));
const chartSelect = dialog.node.querySelector('select');
assert(chartSelect.closest('label').textContent.includes('Small journal chart'));
chartSelect.value = ''; chartSelect.dispatchEvent(new window.Event('change')); await tick();
button('Navy').click(); await tick();
assert(button('Navy').classList.contains('chip--active'));
button('Color only').click(); await tick(); assert(!button('Share PNG').disabled);
button('Save PNG').click(); await tick(); assert.equal(downloads.at(-1), 'trade-19.png');
button('Share PNG').click(); await tick(); assert.equal(downloads.length, 2, 'Local HTTP falls back to PNG download');
let shared = null;
Object.defineProperty(navigator, 'canShare', { value: () => true, configurable: true });
Object.defineProperty(navigator, 'share', { value: async (payload) => { shared = payload; }, configurable: true });
button('Share PNG').click(); await tick(); assert.equal(shared.files[0].type, 'image/png');
assert.equal(JSON.stringify(trade), unchanged);
dialog.close(); assert(!document.querySelector('.modal-backdrop'));
console.log('OK — real-data drawing, five themes, three nature defaults, color-only, required name, PNG save/system-share fallback and no trade mutation');
