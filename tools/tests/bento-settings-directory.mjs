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
  { id: 'google', name: 'Google Gemini', defaultModel: 'gemini-2.5-flash', freeModel: 'gemini-2.5-flash-lite', freeLabel: 'Choose free-tier model', baseUrl: 'https://generativelanguage.googleapis.com/v1beta', freeNote: 'A paid project is billed; verify your billing tier.' },
  { id: 'openrouter', name: 'OpenRouter', hasKey: false, defaultModel: 'openrouter/free', freeModel: 'openrouter/free', baseUrl: 'https://openrouter.ai/api/v1', customBaseUrl: 'https://other.example/v1', freeNote: 'The free router selects an available free model.' },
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
const art = [...overview.querySelectorAll('.b-settings-index__art')];
assert.equal(art.length, 5, 'each settings card has an ornament');
assert.equal(new Set(art.map((item) => item.dataset.motif)).size, 5, 'drawings do not repeat on the same visit');
for (const item of art) {
  assert.match(item.dataset.motif, /^leaf-(0[1-9]|1[0-9]|2[0-4])$/);
  assert.equal(item.getAttribute('aria-hidden'), 'true');
  assert.equal(item.getAttribute('style'), null, 'generic clipped positioning is removed');
  const svg = item.querySelector('svg');
  assert.equal(svg.getAttribute('preserveAspectRatio'), 'xMidYMid meet');
  assert.equal(svg.getAttribute('style'), null, 'random transforms do not crop the art');
}

const realRandom = Math.random;
Math.random = () => 0;
const firstDeal = await settings(ctx);
Math.random = () => 0.999;
const secondDeal = await settings(ctx);
Math.random = realRandom;
assert.notDeepEqual([...firstDeal.querySelectorAll('.b-settings-index__art')].map((item) => item.dataset.motif),
  [...secondDeal.querySelectorAll('.b-settings-index__art')].map((item) => item.dataset.motif),
  'different random deals give different artwork');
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
const addKey = [...newCard.querySelectorAll('button')].find((btn) => btn.textContent === 'Add a key');
assert(addKey, 'an unconfigured provider offers the key editor');
addKey.click();
const key = document.querySelector('.b-sheet input[aria-label="API key"]');
assert(key, 'unconfigured provider can be configured without switching UI');
key.value = 'new-secret'; key.dispatchEvent(new window.Event('input', { bubbles: true }));
[...document.querySelectorAll('.b-sheet button')].find((btn) => btn.textContent === 'Save key').click();
await new Promise((resolve) => setTimeout(resolve, 10));
assert.equal(saved.id, 'new'); assert.equal(saved.apiKey, 'new-secret'); assert.equal(saved.makeActive, true, 'the first key becomes the configured provider’s active key');
const routerCard = [...list.querySelectorAll('.b-provider-card')].find((tile) => tile.textContent.includes('OpenRouter'));
[...routerCard.querySelectorAll('button')].find((btn) => btn.textContent === 'Add a key').click();
const sheet = document.querySelector('.b-sheet');
assert(sheet.textContent.includes('free router selects'));
const endpoint = sheet.querySelector('input[aria-label*="base URL"]');
assert.equal(endpoint.value, 'https://other.example/v1');
[...sheet.querySelectorAll('button')].find((btn) => btn.textContent === 'Choose free-tier model').click();
assert.equal(sheet.querySelector('input[aria-label="Model"]').value, 'openrouter/free');
assert.equal(endpoint.value, 'https://openrouter.ai/api/v1', 'free router resets an overridden endpoint');
[...sheet.querySelectorAll('button')].find((btn) => btn.textContent === 'Save key').click();
await new Promise((resolve) => setTimeout(resolve, 10));
assert.equal(saved.model, 'openrouter/free');
assert.equal(saved.baseUrl, 'https://openrouter.ai/api/v1');
const googleCard = [...list.querySelectorAll('.b-provider-card')].find((tile) => tile.textContent.includes('Google Gemini'));
[...googleCard.querySelectorAll('button')].find((btn) => btn.textContent === 'Add a key').click();
const googleSheet = document.querySelector('.b-sheet');
assert(googleSheet.textContent.includes('paid project is billed'));
[...googleSheet.querySelectorAll('button')].find((btn) => btn.textContent === 'Choose free-tier model').click();
assert.equal(googleSheet.querySelector('input[aria-label="Model"]').value, 'gemini-2.5-flash-lite');
closeSheet();
console.log('OK — settings directory and all provider configuration');
