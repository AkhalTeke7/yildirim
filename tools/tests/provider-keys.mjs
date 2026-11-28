/** npm install --no-save --package-lock=false jsdom@24
 * node tools/tests/provider-keys.mjs
 *
 * The Bento keys page, exercised against a fake phone: two OpenAI keys are
 * listed under their own names, "Add a key" opens a single-key editor whose save
 * POSTs `newKey: true` (never overwriting the first), the editor closes, and the
 * list repaints with the new name on it. "Use" activates by key id.
 */
import assert from 'node:assert/strict';
import { JSDOM } from 'jsdom';

const dom = new JSDOM('<!doctype html><html data-bento-theme="night"><body></body></html>', { url: 'http://phone.test', pretendToBeVisual: true });
for (const key of ['window', 'document', 'navigator', 'localStorage', 'location', 'Node', 'HTMLElement', 'CustomEvent', 'Event']) {
  Object.defineProperty(globalThis, key, { value: dom.window[key], configurable: true });
}
window.matchMedia = (query) => ({ matches: true, media: query, addEventListener() {}, removeEventListener() {} });
globalThis.requestAnimationFrame = window.requestAnimationFrame.bind(window);
globalThis.cancelAnimationFrame = window.cancelAnimationFrame.bind(window);

const { api } = await import('../../app/src/main/assets/remote/js/api.js');
const { closeSheet } = await import('../../app/src/main/assets/remote/js/bento/kit.js');
const { openKeys } = await import('../../app/src/main/assets/remote/js/bento/views/settings.js');

/* ------------------------------------------------------------------ the phone */
let keys = [
  { id: 'openai', providerId: 'openai', name: 'OpenAI', hasKey: true, apiKey: 'sk-••••••ab12', model: 'gpt-4o', baseUrl: '', active: true },
  { id: 'openai-2', providerId: 'openai', name: 'OpenAI 2', hasKey: true, apiKey: 'sk-••••••cd34', model: 'gpt-4o-mini', baseUrl: '', active: false },
];
const provider = () => ({
  id: 'openai', name: 'OpenAI', hint: 'GPT models', kind: 'openai', keyless: false,
  baseUrl: 'https://api.openai.com/v1', requiresBaseUrl: false, defaultModel: 'gpt-4o',
  saved: true, hasKey: true, active: true, model: 'gpt-4o', customBaseUrl: '',
  keyCount: keys.length, keys,
});
const posted = [];
const activated = [];
const deleted = [];
api.get = async (path) => {
  if (path === '/api/ai/providers') return { active: 'openai', activeKey: 'openai', providers: [provider()] };
  throw Error(`unexpected GET ${path}`);
};
api.post = async (path, body) => {
  if (path === '/api/ai/providers') {
    posted.push(body);
    // What the phone does: a new named credential, appended, nothing replaced.
    if (body.newKey) {
      keys = [...keys, { id: 'openai-3', providerId: 'openai', name: body.name || 'OpenAI 3', hasKey: Boolean(body.apiKey), apiKey: 'sk-••••••ef56', model: body.model, baseUrl: body.baseUrl || '', active: false }];
    }
    return { ok: true };
  }
  if (path === '/api/ai/providers/activate') { activated.push(body); return { ok: true }; }
  throw Error(`unexpected POST ${path}`);
};
api.del = async (path) => { deleted.push(path); return { ok: true }; };

const toasts = [];
let reloads = 0;
const ctx = { go() {}, toast(message) { toasts.push(message); }, closeSheet };
const reload = async () => { reloads += 1; };

const button = (root, text) => [...root.querySelectorAll('button')].find((node) => node.textContent.trim() === text);
const names = () => [...document.querySelectorAll('.b-provider-key__name')].map((node) => node.textContent.trim());

/* ------------------------------------------- 0. the provider tile, on the page */
const settingsView = (await import('../../app/src/main/assets/remote/js/bento/views/settings.js')).default;
const page = await settingsView({ parts: ['ai'], go() {}, toast() {}, closeSheet });
assert.match(page.textContent, /2 keys saved on phone/, 'the page says how many credentials a provider holds');
const keysButton = button(page, 'Keys · 2');
assert.ok(keysButton, 'the tile opens the key list instead of an unnamed editor');
assert.match(page.textContent, /2 keys stored/, 'the page total counts credentials, not providers');

/* -------------------------------------------------------------- 1. the list */
const sheet = await openKeys(ctx, 'openai', reload);
assert.equal(sheet.panel.querySelector('.b-title').textContent, 'OpenAI keys');
assert.deepEqual(names(), ['OpenAI', 'OpenAI 2'], 'both named keys are listed, in the order they were added');
const metas = [...document.querySelectorAll('.b-provider-key__meta')].map((node) => node.textContent);
assert.match(metas[0], /sk-••••••ab12/, 'the list shows the mask, never the key');
assert.match(metas[1], /gpt-4o-mini/, 'each key shows its own model');
const activeRow = document.querySelector('.b-provider-key.is-active');
assert.ok(activeRow, 'the live key is marked');
assert.match(activeRow.textContent, /OpenAI/, 'the marked row is the active credential');
assert.ok(button(sheet.panel, 'Add a key'), 'the list offers adding another key');

/* ------------------------------------------------------------ 2. add a key */
button(sheet.panel, 'Add a key').click();
const editor = document.querySelector('.b-provider-dialog');
assert.ok(editor, 'Add a key opens the single-key editor');
const inputs = [...editor.querySelectorAll('.b-provider-dialog__input')];
assert.equal(inputs.length, 4, 'name, API key, model and endpoint');
const [nameInput, keyInput, modelInput, baseUrlInput] = inputs;
assert.equal(nameInput.value, '', 'a new key starts unnamed — it is named by the person adding it');
assert.equal(modelInput.value, 'gpt-4o', 'a new key starts from the provider default');
nameInput.value = 'Work';
nameInput.dispatchEvent(new window.Event('input', { bubbles: true }));
keyInput.value = 'sk-work-123';
keyInput.dispatchEvent(new window.Event('input', { bubbles: true }));

button(document, 'Save key').click();
await new Promise((resolve) => setTimeout(resolve, 20));

assert.equal(posted.length, 1, 'one save writes exactly one credential');
const body = posted[0];
assert.equal(body.id, 'openai', 'the save names the provider');
assert.equal(body.newKey, true, 'adding a key asks for a new credential, not an overwrite');
assert.equal(body.keyId, undefined, 'a new key carries no existing id');
assert.equal(body.name, 'Work', 'the name the person typed is what is stored');
assert.equal(body.apiKey, 'sk-work-123', 'the key is sent once, to be stored on the phone');

/* ------------------------------------- 3. the editor closes, the list returns */
assert.equal(document.querySelector('.b-provider-dialog'), null, 'saving closes the editor');
assert.ok(document.querySelector('.b-provider-keys'), 'the key list is what remains on screen');
assert.deepEqual(names(), ['OpenAI', 'OpenAI 2', 'Work'], 'the added key is listed under its own name');
assert.ok(toasts.some((message) => /Work/.test(message)), 'the toast names the key that was stored');

/* ------------------------------------------------------------- 4. rename it */
button(document, 'Rename').click();
const renameEditor = document.querySelector('.b-provider-dialog');
const renameName = renameEditor.querySelector('.b-provider-dialog__input');
assert.equal(renameName.value, 'OpenAI', 'the editor opens on that key, with its current name');
renameName.value = 'Personal';
renameName.dispatchEvent(new window.Event('input', { bubbles: true }));
button(document, 'Save key').click();
await new Promise((resolve) => setTimeout(resolve, 20));
assert.equal(posted[1].keyId, 'openai', 'an edit writes the key it was opened on');
assert.equal(posted[1].newKey, false, 'an edit never adds a second credential');
assert.equal(posted[1].name, 'Personal', 'the new name is saved');

/* ------------------------------------------------------- 5. use, then remove */
button(document, 'Use').click();
await new Promise((resolve) => setTimeout(resolve, 20));
assert.deepEqual(activated, [{ keyId: 'openai-2' }], 'Use activates exactly that credential');

// The second row is "OpenAI 2" — removing it must not touch the first key.
const secondRow = document.querySelectorAll('.b-provider-key')[1];
assert.match(secondRow.textContent, /OpenAI 2/);
button(secondRow, 'Remove').click();
await new Promise((resolve) => setTimeout(resolve, 20));
assert.deepEqual(deleted, ['/api/ai/providers/openai-2'], 'Remove deletes exactly that credential');
assert.equal(reloads, 4, 'every change (two saves, a use, a remove) repaints the provider page behind the sheet');

/* ------------------------------------------------------- 6. one key survives */
while (document.querySelector('.b-sheet-layer')) closeSheet();
keys = [keys[0]];
await openKeys(ctx, 'openai', reload);
assert.deepEqual(names(), ['OpenAI'], 'a provider with one key shows one named row');
assert.ok(button(document, 'Add a key'), 'and still offers the second');

console.log('OK — named keys: listed, added without overwriting, renamed, activated and removed one at a time');
