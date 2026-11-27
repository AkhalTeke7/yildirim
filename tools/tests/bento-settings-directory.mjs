/** npm install --no-save --package-lock=false jsdom@24
 * node tools/tests/bento-settings-directory.mjs */
import assert from 'node:assert/strict';
import { JSDOM } from 'jsdom';
const dom = new JSDOM('<!doctype html><html data-bento-theme="night"><body></body></html>', { url: 'http://phone.test', pretendToBeVisual: true });
for (const key of ['window', 'document', 'navigator', 'localStorage', 'location', 'Node', 'HTMLElement', 'CustomEvent']) {
  Object.defineProperty(globalThis, key, { value: dom.window[key], configurable: true });
}
window.matchMedia = (query) => ({ matches: true, media: query, addEventListener() {}, removeEventListener() {} });
globalThis.requestAnimationFrame = window.requestAnimationFrame.bind(window);
globalThis.cancelAnimationFrame = window.cancelAnimationFrame.bind(window);
const { api } = await import('../../app/src/main/assets/remote/js/api.js');
const { closeSheet } = await import('../../app/src/main/assets/remote/js/bento/kit.js');
const settings = (await import('../../app/src/main/assets/remote/js/bento/views/settings.js')).default;
const providers = [
  { id: 'demo', name: 'Demo', keyless: true, active: true },
  { id: 'saved', name: 'Saved provider', hasKey: true, saved: true, apiKey: 'abc••••••', defaultModel: 'model' },
  { id: 'new', name: 'New provider', hasKey: false, saved: false, defaultModel: 'model' },
  { id: 'custom', name: 'Custom endpoint', requiresBaseUrl: true, hasKey: false },
];
let saved;
api.get = async (path) => {
  if (path === '/api/settings') return { telegramConfigured: true, baleConfigured: false };
  if (path === '/api/ai/providers') return { providers };
  if (path === '/api/ai/skills') return { skills: [{ builtin: true }, { builtin: false }] };
  throw Error(path);
};
api.post = async (path, body) => { if (path === '/api/ai/providers') saved = body; return {}; };
const routes = [];
const ctx = { parts: [], go: (route) => routes.push(route), toast() {}, closeSheet };
const overview = await settings(ctx); document.body.append(overview);
assert.equal(overview.querySelectorAll('.b-settings-index__card').length, 5);
assert.equal(overview.querySelectorAll('.b-settings-index__card.b-span-2').length, 1);
assert.match(overview.textContent, /1 linked/);
assert.match(overview.textContent, /1 with keys/);
assert.match(overview.textContent, /1 saved/);
overview.querySelector('[data-settings-section="ai"]').click();
assert.deepEqual(routes, ['settings/ai']);
ctx.parts = ['ai'];
const list = await settings(ctx); document.body.append(list);
for (const provider of providers) assert(list.textContent.includes(provider.name), `${provider.name} is listed`);
const newCard = [...list.querySelectorAll('.b-tile')].find((tile) => tile.textContent.includes('New provider'));
assert(newCard.textContent.includes('no key'));
assert(![...newCard.querySelectorAll('button')].some((btn) => btn.textContent === 'Activate'), 'unconfigured provider cannot be activated');
[...newCard.querySelectorAll('button')].find((btn) => btn.textContent === 'Configure').click();
const key = document.querySelector('.b-sheet input[aria-label="API key"]');
assert(key, 'unconfigured provider can be configured without switching UI');
key.value = 'new-secret'; key.dispatchEvent(new window.Event('input', { bubbles: true }));
[...document.querySelectorAll('.b-sheet button')].find((btn) => btn.textContent === 'Save key').click();
await new Promise((resolve) => setTimeout(resolve, 10));
assert.equal(saved.id, 'new'); assert.equal(saved.apiKey, 'new-secret'); assert.equal(saved.makeActive, false);
console.log('OK — settings directory and all provider configuration');
