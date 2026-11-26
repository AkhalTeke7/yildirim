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
for (const key of ['window', 'document', 'navigator', 'localStorage', 'location', 'Node']) {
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
const input = root.querySelector(".b-ai-composer textarea");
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
const input2 = root2.querySelector('.b-ai-composer textarea, .b-ai-composer input');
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
console.log('bento-ai-motion: OK — thinking-only for greetings, tool phase only during fetch, newest card covers, deck unmounts to plain Bento chat');
process.exit(0);
