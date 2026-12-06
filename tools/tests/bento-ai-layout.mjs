/** npm install --no-save --package-lock=false jsdom@24
 *  node tools/tests/bento-ai-layout.mjs */
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { JSDOM } from 'jsdom';

const dom = new JSDOM('<!doctype html><body><header><span data-desktop-connection></span><div data-header-actions></div></header><main></main></body>', { url: 'http://phone.test', pretendToBeVisual: true });
for (const key of ['window', 'document', 'navigator', 'localStorage', 'location', 'Node', 'HTMLElement', 'FileReader', 'CustomEvent']) {
  Object.defineProperty(globalThis, key, { value: dom.window[key], configurable: true });
}
window.matchMedia = (query) => ({ matches: true, media: query, addEventListener() {}, removeEventListener() {} });
globalThis.requestAnimationFrame = window.requestAnimationFrame.bind(window);
globalThis.cancelAnimationFrame = window.cancelAnimationFrame.bind(window);
const { api } = await import('../../app/src/main/assets/remote/js/api.js');
const ai = (await import('../../app/src/main/assets/remote/js/bento/views/ai.js')).default;
let sent;
api.get = async (path) => {
  if (path === '/api/ai/skills') return { skills: [{ id: 'daily-brief', name: 'Daily Brief' }] };
  if (path === '/api/ai/providers') return { active: 'demo', providers: [{ id: 'demo', name: 'Demo', keyless: true }] };
  if (path.startsWith('/api/ai/threads/')) return { messages: [] };
  return {};
};
api.post = async (path, body) => { if (path === '/api/ai/chat') sent = body; return { messages: [], proposals: [] }; };
const headerActions = document.querySelector('[data-header-actions]');
const ctx = { parts: [], headerActions, on: () => () => {}, go() {}, closeSheet() {}, toast() {} };
const view = await ai(ctx);
document.querySelector('main').append(view.node);
assert(headerActions.querySelector('button[aria-label="AI tools"]'), 'AI tools are available in the desktop header');
assert(view.node.querySelector('.b-region--heading button[aria-label="AI tools"]'), 'mobile retains AI tools');
headerActions.querySelector('button').click();
assert(document.querySelector('[role="dialog"]'), 'header control opens the AI tools sheet');
const tools = document.querySelector('.b-ai-tools');
assert(tools, 'tools use a compact grouped layout');
assert.equal(tools.querySelectorAll('button').length, 3, 'one provider action, export and delete only');
assert(!tools.textContent.includes('Custom API endpoint'), 'no duplicate custom-provider shortcut');
assert(!tools.querySelector('.b-tile--violet'), 'no oversized promotional provider tile');
assert(tools.textContent.includes('Delete all history'), 'destructive action names its full scope');
const message = view.node.querySelector('[role="textbox"][aria-label="Message"]');
assert(message && message.getAttribute('contenteditable') === 'plaintext-only', 'composer uses a multiline plain-text chat editor');
assert.equal(message.getAttribute('aria-multiline'), 'true');
assert.equal(view.node.querySelector('.b-ai-composer textarea'), null);
message.value = 'Hello';
message.dispatchEvent(new dom.window.Event('input', { bubbles: true }));
const range = document.createRange();
range.selectNodeContents(message); range.collapse(false);
window.getSelection().removeAllRanges(); window.getSelection().addRange(range);
const paste = new dom.window.Event('paste', { bubbles: true, cancelable: true });
Object.defineProperty(paste, 'clipboardData', { value: { files: [], items: [], getData: () => '\nworld' } });
message.dispatchEvent(paste);
assert.equal(message.value, 'Hello\nworld', 'paste preserves plain-text line breaks');
assert.equal(message.dataset.empty, 'false');
const shiftEnter = new dom.window.KeyboardEvent('keydown', { key: 'Enter', shiftKey: true, bubbles: true, cancelable: true });
message.dispatchEvent(shiftEnter);
assert.equal(shiftEnter.defaultPrevented, false, 'Shift+Enter remains available for a new line');
view.node.querySelector('.b-ai-composer__send').click();
await new Promise((resolve) => setTimeout(resolve, 10));
assert.equal(sent?.message, 'Hello\nworld', 'send button submits multiline content');
view.dispose();
assert.equal(headerActions.children.length, 0, 'header control is removed on navigation');
const css = readFileSync('app/src/main/assets/remote/styles/bento-desktop.css', 'utf8');
assert(css.includes('.b-workspace--ai.b-chat-workspace > .b-region--heading,\n.b-workspace--ai.b-chat-workspace > .b-region--provider { display: none; }'));
assert(css.includes('position: absolute; right: 16px; top: 50%'));
assert(css.includes('grid-template-rows: minmax(0, 1fr);'));
console.log('OK — desktop AI header, composer and send');
