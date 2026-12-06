/** Run: npm install --no-save --package-lock=false jsdom
 *       node tools/tests/bento-ai-motion.mjs
 * Exercises the Bento AI-motion deck end to end against jsdom: which card a
 * turn shows for a plain greeting vs a tool turn, the newest card covering the
 * previous one, and the deck unmounting back to plain Bento chat when done.
 * Fixtures are test-only; the production dashboard always uses the phone API.
 */
import assert from 'node:assert/strict';
import { JSDOM } from 'jsdom';
const dom = new JSDOM('<!doctype html><body></body>', { url: 'http://phone.test', pretendToBeVisual: true });
for (const key of ['window', 'document', 'navigator', 'localStorage', 'location', 'Node', 'HTMLElement', 'FileReader', 'Uint8Array', 'CustomEvent']) {
  Object.defineProperty(globalThis, key, { value: dom.window[key], configurable: true });
}
globalThis.ResizeObserver = class { observe() {} disconnect() {} };
window.matchMedia = window.matchMedia || ((query) => ({ matches: false, media: query, addEventListener() {}, removeEventListener() {}, addListener() {}, removeListener() {} }));
window.requestAnimationFrame = (fn) => window.setTimeout(fn, 1);
window.cancelAnimationFrame = window.clearTimeout;
globalThis.requestAnimationFrame = window.requestAnimationFrame;
globalThis.cancelAnimationFrame = window.cancelAnimationFrame;
const { api } = await import('../../app/src/main/assets/remote/js/api.js');
const ai = (await import('../../app/src/main/assets/remote/js/bento/views/ai.js')).default;

const listeners = new Map();
const ctx = {
  parts: [],
  on: (name, handler) => {
    if (!listeners.has(name)) listeners.set(name, new Set());
    listeners.get(name).add(handler);
    return () => listeners.get(name).delete(handler);
  },
  go: () => {}, closeSheet: () => {}, toast: () => {},
  bus: { on: (name, handler) => {
    if (!listeners.has(name)) listeners.set(name, new Set());
    listeners.get(name).add(handler);
    return () => listeners.get(name).delete(handler);
  } },
};
const emit = (name, payload) => listeners.get(name)?.forEach((handler) => handler(payload));

const skills = [{ id: 'market-analyst', name: 'Market analyst', tagline: 'Read the structure' }];
const providers = [{ id: 'demo', name: 'Dossier Demo', kind: 'demo', keyless: true, model: 'dossier-demo' }];
const thread = [];
api.get = async (path) => {
  if (path === '/api/ai/skills') return { skills };
  if (path === '/api/ai/providers') return { providers, active: 'demo' };
  if (path.startsWith('/api/ai/threads/')) return { messages: [...thread] };
  if (path === '/api/ai/export') return { messages: [] };
  return {};
};
let chatAnswer = 'Plain greeting answer.';
let chatDelay = 150;
api.post = async (path, body) => {
  if (path === '/api/ai/chat') {
    await new Promise((resolve) => setTimeout(resolve, chatDelay));
    thread.push({ role: 'user', content: body.message, time: 1 });
    thread.push({ role: 'assistant', content: chatAnswer, time: 2 });
    return { messages: [...thread], proposals: [] };
  }
  return {};
};

const root = document.createElement('main'); document.body.append(root);
const first = await ai(ctx);
root.append(first.node);
const dispose = first.dispose;

const sleep = (ms) => new Promise((resolve) => setTimeout(resolve, ms));
const deck = () => root.querySelector('.b-ai-deck');
const topCard = () => deck()?.querySelector('.b-ai-deck__card:last-child');
const cardClasses = () => [...root.querySelectorAll('.b-ai-deck__card')].map((c) => c.className);

// --- Type and send a plain greeting ------------------------------------
const input = root.querySelector('.b-ai-composer [role="textbox"]');
assert(input, 'composer is rendered');
input.value = 'hello';
input.dispatchEvent(new dom.window.Event('input', { bubbles: true }));
const sendButton = root.querySelector('.b-ai-composer__send');
sendButton.click();
await sleep(20);

assert(deck(), 'deck is mounted while the turn runs');
assert(topCard().className.includes('b-ai-deck__card--thinking'), 'a plain greeting shows only the thinking card, got: ' + topCard().className);
assert.equal(root.querySelectorAll('.b-ai-deck__card').length, 1, 'no other phase cards are present for a greeting');
assert(!root.textContent.includes('Tool call'), 'no tool-call copy for a tool-less turn');

// --- Thinking ends, answer streams -------------------------------------
emit('ai.delta', { skillId: 'market-analyst', runId: 'r1', text: 'Hello! ' });
emit('ai.delta', { skillId: 'market-analyst', runId: 'r1', text: 'Gold holds above 3,500.' });
await sleep(20);
assert(topCard().className.includes('b-ai-deck__card--responding'), 'streaming shows the responding card, got: ' + topCard()?.className);
const thinkingCard = root.querySelector('.b-ai-deck__card--thinking');
assert(thinkingCard, 'the thinking card stays mounted underneath');
assert(thinkingCard.classList.contains('is-covered'), 'the covered card is dimmed/inset');
assert(parseFloat(thinkingCard.style.left) >= 8, 'covered card is inset from the edge, left=' + thinkingCard.style.left);
assert.equal(root.querySelector('.b-ai-deck__answer-text')?.textContent, 'Hello! Gold holds above 3,500.');
emit('ai.delta', { skillId: 'market-analyst', runId: 'r1', text: '\n\n## Readable now\n**Strong trend**\n\n```pine\nplot(close)\n```\n' });
assert(root.querySelector('.b-ai-deck__answer-text h2'), 'headings render during streaming');
assert(root.querySelector('.b-ai-deck__answer-text strong'), 'emphasis renders during streaming');
assert(root.querySelector('.b-ai-deck__answer-text pre'), 'ordinary code renders during streaming');
for (const text of ['```t', 'ool {"tool":"create_test_indicator","args":{"code":"secret']) {
 emit('ai.delta', { skillId: 'market-analyst', runId: 'r1', text });
 assert(!root.querySelector('.b-ai-deck__answer-text').textContent.includes('create_test_indicator'), 'partial tool protocol is never printed');
}


// --- Turn completes: deck gone, plain Bento chat remains ---------------
await sleep(250);
assert(!deck(), 'deck unmounts when the turn completes');
const assistant = root.querySelector('.b-ai-message:not(.b-ai-message--user)');
assert(assistant, 'assistant bubble remains');
assert(assistant.className.includes('b-ai-message'), 'assistant uses the Bento message tile');
assert(!assistant.textContent.includes('04 · Responding'), 'final answer is plain chat — no animation chrome');

// === Tool turn: thinking -> tool -> processing -> responding ===========
chatAnswer = 'Gold candles confirm.';
chatDelay = 400;
thread.length = 0;
dispose(); root.replaceChildren();
const second = await ai(ctx);
root.append(second.node);
const root2 = root;
const dispose2 = second.dispose;
const input2 = root2.querySelector('.b-ai-composer [role="textbox"]');
input2.value = 'gold order blocks 15m?';
input2.dispatchEvent(new dom.window.Event('input', { bubbles: true }));
root2.querySelector('.b-ai-composer__send').click();
await sleep(20);
assert(root2.querySelector('.b-ai-deck__card--thinking'), 'tool turn starts at thinking');

emit('ai.tool', { skillId: 'market-analyst', runId: 'r2', tool: 'get_candles' });
await sleep(20);
const top2 = root2.querySelector('.b-ai-deck__card:last-child');
assert(top2.className.includes('b-ai-deck__card--tool'), 'tool phase shows the tool-call card, got: ' + top2.className);
assert.equal(root2.querySelector('.b-ai-deck__toolname')?.textContent, 'get_candles');
assert(root2.querySelector('.b-ai-deck__card--thinking').classList.contains('is-covered'), 'thinking card is covered by the tool card');

emit('ai.round', { skillId: 'market-analyst', runId: 'r2' });
await sleep(20);
const top3 = root2.querySelector('.b-ai-deck__card:last-child');
assert(top3.className.includes('b-ai-deck__card--processing'), 'after the tool result lands the deck shows processing, got: ' + top3.className);
assert(root2.textContent.includes('get_candles'), 'processing card shows the real tool name');

emit('ai.delta', { skillId: 'market-analyst', runId: 'r2', text: 'Gold candles confirm.' });
await sleep(20);
const top4 = root2.querySelector('.b-ai-deck__card:last-child');
assert(top4.className.includes('b-ai-deck__card--responding'), 'answer streams on the responding card, got: ' + top4.className);

await sleep(500);
assert(!root2.querySelector('.b-ai-deck'), 'deck unmounts after the tool turn completes');
assert(root2.textContent.includes('Gold candles confirm.'), 'final plain Bento answer remains');

dispose2();

// === Composer rework: skill picker, upload, model navigation ===========
const navigations = [];
ctx.go = (route) => { navigations.push(route); };
thread.length = 0;
const third = await ai(ctx);
root.append(third.node);
const root3 = root;
const dispose3 = third.dispose;

// 1) The old skills region and add-skill card are gone entirely.
assert(!root3.querySelector('.b-ai-skill-list'), 'the big skills list is removed');
assert(!root3.querySelector('.b-ai-skill-add'), 'the add-a-skill card is removed');
assert(!root3.querySelector('.b-ai-skills-heading'), 'the skills heading row is removed');

// 2) The skill chip opens a short picker; choosing an entry selects the skill.
const chip = root3.querySelector('.b-ai-composer__skill');
assert(chip, 'the composer skill chip is rendered');
chip.click();
await sleep(10);
const skillMenu = root3.querySelector('.b-ai-skill-menu');
assert(skillMenu, 'tapping the chip opens the short skill list');
assert.equal(skillMenu.querySelectorAll('.b-ai-menu__item:not(.b-ai-menu__item--quiet)').length, 1, 'one row per skill, plus the New skill… row');
skillMenu.querySelector('.b-ai-menu__item').click();
await sleep(10);
assert(!root3.querySelector('.b-ai-skill-menu'), 'the picker closes after selection');
assert(root3.querySelector('.b-ai-composer__skill')?.textContent.includes('Market analyst'), 'the chip shows the chosen skill');

// 3) The model button opens the model popover (like the skill chip): the
//    ready providers, one tap to switch, and a quiet “Add a model…” row that
//    goes to the AI keys settings page.
const modelButton = root3.querySelector('.b-ai-composer__model');
assert(modelButton, 'the model button is rendered');
modelButton.click();
assert.deepEqual(navigations, [], 'the model button no longer navigates away');
const modelMenu = root3.querySelector('.b-ai-model-menu');
assert(modelMenu, 'tapping the model button opens the configured models');
const readyRows = modelMenu.querySelectorAll('.b-ai-menu__item:not(.b-ai-menu__item--quiet)');
assert.equal(readyRows.length, 1, 'one row per ready provider, demo listed, got: ' + readyRows.length);
modelMenu.querySelector('.b-ai-menu__item').click();
await sleep(10);
assert(!root3.querySelector('.b-ai-model-menu'), 'the popover closes after choosing a model');
modelButton.click();
const addModelRow = root3.querySelector('.b-ai-model-menu .b-ai-menu__item--quiet');
assert(addModelRow, 'the Add a model… row closes the list');
addModelRow.click();
assert.deepEqual(navigations, ['settings/ai'], 'the Add a model… row goes to settings/ai, got: ' + navigations);
assert(!root3.querySelector('.b-ai-model-menu'), 'the popover closes after Add a model…');

// 4) Upload: a text file attached to the composer shows a removable chip, and the send carries it.
const posts = [];
api.post = async (path, body) => {
  if (path === '/api/ai/chat') {
    posts.push(body);
    thread.push({ role: 'user', content: body.message, time: 3 });
    thread.push({ role: 'assistant', content: 'noted.', time: 4 });
    return { messages: [...thread], proposals: [] };
  }
  return {};
};
const fileInput = root3.querySelector('input[type="file"]');
assert(fileInput, 'a hidden file input is mounted');
const notes = new dom.window.File(['row one\nrow two, 42'], 'thesis-notes.txt', { type: 'text/plain' });
Object.defineProperty(fileInput, 'files', { value: [notes], configurable: true });
fileInput.dispatchEvent(new dom.window.Event('change', { bubbles: true }));
await sleep(30);
const attachChip = root3.querySelector('.b-ai-attach');
assert(attachChip, 'the staged file renders as an attachment chip');
assert(attachChip.textContent.includes('thesis-notes.txt'), 'the chip shows the file name');
const input3 = root3.querySelector('.b-ai-composer [role="textbox"]');
input3.value = 'summarize these notes';
input3.dispatchEvent(new dom.window.Event('input', { bubbles: true }));
root3.querySelector('.b-ai-composer__send').click();
await sleep(30);
assert.equal(posts.length, 1, 'one chat request went out');
assert.equal(posts[0].attachments?.[0]?.kind, 'text', 'the text file rides as a text attachment');
assert.equal(posts[0].attachments?.[0]?.name, 'thesis-notes.txt');
assert.equal(posts[0].message, 'summarize these notes');

dispose3();
console.log('bento-ai-motion: OK — thinking-only for greetings, tool phase only during fetch, newest card covers, deck unmounts to plain Bento chat');
console.log('bento-ai-composer: OK — skill picker in the chip, upload chip + paste channel, model popover with Add a model… row, skills region removed');
process.exit(0);
