/**
 * The AI answer's marks are drawn in the answer's ink.
 *
 * The answer sits on a tinted bubble (`.b-ai-bubble`, the teal gradient tile),
 * so a mark inside it has to take the bubble's own `currentColor`. It did not:
 * a later block in `bento.css` re-styled the same elements with page tokens —
 * `--ink-dim` for a quote, `--accent` for its rule, `--hairline` for table
 * borders, `--ghost` for a code plate — and on a coloured tile those tokens are
 * the page's greys. The demo channel's closing line
 *
 *     > Risk note: this channel is a static sample, not market advice.
 *
 * was dim grey on green, i.e. absent, one row under body text that read fine.
 *
 * `check-ai-bubble-ink.py` holds the stylesheet to `currentColor`; this file
 * renders the demo answer and pins the structure that rule depends on: the
 * markdown lives inside the bubble, and the quote is a real blockquote.
 *
 * npm install --no-save --package-lock=false jsdom@24
 */
import assert from 'node:assert/strict';
import {JSDOM} from 'jsdom';

const dom = new JSDOM('<!doctype html><html><body></body></html>', {url: 'http://phone.test'});
for (const key of ['window', 'document', 'Node', 'HTMLElement', 'Element', 'SVGElement', 'Event',
  'MutationObserver', 'localStorage', 'location', 'navigator', 'NodeFilter']) {
  Object.defineProperty(globalThis, key, {value: dom.window[key], configurable: true});
}
globalThis.requestAnimationFrame = (fn) => setTimeout(fn, 0);
globalThis.cancelAnimationFrame = clearTimeout;
globalThis.ResizeObserver = class { observe() {} unobserve() {} disconnect() {} };
window.matchMedia = () => ({matches: false, addEventListener() {}, removeEventListener() {}});

const {el} = await import('../../app/src/main/assets/remote/js/ui.js');
const {markdown} = await import('../../app/src/main/assets/remote/js/markdown.js');

// The demo channel's own reply, as `AiEngine.runDemo` streams it.
const DEMO = [
  '# Dossier demo · offline channel',
  '',
  'You are reading the built-in **demo response** — no network or API key is used.',
  'Save a provider key in **Settings → AI provider keys** to stream live model answers.',
  '',
  '| Section | What to do |',
  '| --- | --- |',
  '| Bias | Pick a tracked pair and ask for bull / bear / neutral bias |',
  '| Levels | Request support, resistance and invalidation levels |',
  '| Alerts | Turn an idea into a target-price alert ladder |',
  '| Journal | Paste a trade summary for a process review |',
  '',
  '> Risk note: this channel is a static sample, not market advice.',
].join('\n');

// The thread's own nesting (`bento/views/ai.js`), reduced to what the cascade needs.
const message = el('article', {class: 'b-ai-message b-ai-message--assistant'},
  el('div', {class: 'b-ai-bubble'}, markdown(DEMO)));

const quote = message.querySelector('blockquote');
assert(quote, 'a "> …" line renders as a blockquote, not as literal ">" text');
assert.equal(quote.textContent.trim(), 'Risk note: this channel is a static sample, not market advice.');

// `currentColor` only equals the answer's ink if the quote sits inside the bubble.
const bubble = quote.closest('.b-ai-bubble');
assert(bubble, 'the quote is inside the tinted bubble — that is where its ink comes from');
assert.equal(bubble.closest('.b-ai-message'), message, 'and the bubble is inside the answer message');
assert(quote.closest('.markdown'), 'the blockquote is part of the rendered markdown, so the markdown rules apply');

// The same for the other marks that had page tokens: the demo's table, and a code plate.
const cells = [...message.querySelectorAll('td')];
assert.equal(cells.length, 8, 'the demo table renders four rows of two cells');
assert(cells.every((cell) => cell.closest('.b-ai-bubble')), 'table cells keep the bubble as their ink source');
const withCode = el('div', {class: 'b-ai-message b-ai-message--assistant'},
  el('div', {class: 'b-ai-bubble'}, markdown('Try this:\n\n```js\nconst x = 1;\n```\n\nand `inline` too.')));
assert(withCode.querySelector('pre'), 'a fenced block is a <pre>');
assert(withCode.querySelector(':not(pre) > code'), 'and an inline span is its own <code>');

console.log('OK — the AI answer renders its quote, table and code inside the bubble, '
  + 'where `currentColor` is the answer\'s own ink');
