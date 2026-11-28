/**
 * An announcement reads the same way on all four surfaces, and each surface
 * keeps its own skin.
 *
 * The lists used to print the message body as stored: `**bold**` and
 * `[label](url)` showed up as characters, the excerpt was a hard
 * `slice(0, 160)` that cut words in half, a Persian message sat left-aligned in
 * an English shell, and the only hint of severity was a border colour. This test
 * drives the two browser lists (Classic and Bento) against one fixture and pins
 * the shared formatting rules from `js/inbox-format.js`; the phone's
 * `InboxFormat` mirrors them, and `check-inbox-formatting.py` holds both to it.
 *
 * npm install --no-save --package-lock=false jsdom@24
 */
import assert from 'node:assert/strict';
import {JSDOM} from 'jsdom';

const dom = new JSDOM('<!doctype html><html><body><main></main></body></html>',
  {url: 'http://phone.test', pretendToBeVisual: true});
for (const key of ['window', 'document', 'Node', 'HTMLElement', 'Element', 'Event', 'MutationObserver',
  'localStorage', 'location', 'navigator', 'NodeFilter', 'SVGElement']) {
  Object.defineProperty(globalThis, key, {value: dom.window[key], configurable: true});
}
globalThis.requestAnimationFrame = (fn) => setTimeout(fn, 0);
globalThis.cancelAnimationFrame = clearTimeout;
globalThis.ResizeObserver = class { observe() {} unobserve() {} disconnect() {} };
window.matchMedia = () => ({matches: false, addEventListener() {}, removeEventListener() {}});

const {ago, direction, excerpt, levelLabel, levelTone, timeText} = await import(
  '../../app/src/main/assets/remote/js/inbox-format.js');

const text = (node) => node.textContent.replace(/\s+/g, ' ').trim();

// ------------------------------------------------------------- 1. the rules
const BODY = '**Heads up** — leverage on FX pairs moves to [1:20](https://example.com/x) '
  + 'from Monday, and the margin call level follows it. See the [full note](https://example.com/y) '
  + 'before you trade, because the old ratio is not grandfathered.';
const plain = excerpt(BODY, 400);
assert(!plain.includes('**'), 'emphasis marks are stripped, not printed');
assert(!plain.includes(']('), 'links lose their URL and keep their words');
assert(plain.includes('1:20'), 'the linked words survive');
assert.equal(plain, BODY.replace(/\*\*/g, '').replace(/\[([^\]]+)]\([^)]*\)/g, '$1').replace(/\s+/g, ' ').trim(),
  'the transforms are the documented ones and nothing else');

const cut = excerpt(BODY, 60);
assert(cut.endsWith('…'), 'a shortened excerpt ends in an ellipsis');
assert(cut.length <= 61, `the cut respects the limit (${cut.length})`);
const head = cut.slice(0, -1);
assert(!/[ ,.;:،؛-]$/u.test(head), 'no dangling punctuation before the ellipsis');
const cutWord = head.split(' ').pop();
assert(BODY.replace(/[*[\]]|\([^)]*\)/g, '').includes(cutWord),
  'the cut lands after a whole word, never in the middle of one');
assert(BODY.length > 60, 'the fixture really is longer than the limit');

assert.equal(excerpt('', 20), '', 'an empty body stays empty');
assert.equal(excerpt('<p>Hello <b>there</b></p>'), 'Hello there', 'stray HTML tags are not shown');

assert.equal(levelLabel('critical'), 'Critical');
assert.equal(levelLabel('warning'), 'Warning');
assert.equal(levelLabel('info'), 'Update');
assert.equal(levelTone('critical'), 'critical');
assert.equal(levelTone(''), 'info');

const now = Date.UTC(2026, 10, 28, 12, 0, 0);
const seconds = (value) => Math.floor(value / 1000);
assert.equal(ago(seconds(now - 20_000), now), 'just now');
assert.equal(ago(seconds(now - 5 * 60_000), now), '5m ago');
assert.equal(ago(seconds(now - 2 * 3_600_000), now), '2h ago');
assert.equal(ago(seconds(now - 3 * 86_400_000), now), '3d ago');
assert.match(ago(seconds(now - 30 * 86_400_000), now), /^\w{3} \d{1,2}$/, 'older messages name the day');
assert.equal(ago(0, now), '', 'a message with no timestamp shows none');
const time = timeText(seconds(now - 2 * 3_600_000), now);
assert.equal(time.relative, '2h ago');
assert(time.exact.length > 0 && time.label.startsWith('2h ago · '), 'the exact stamp rides along');

assert.equal(direction('این یک پیام فارسی است'), 'rtl', 'a Persian message declares its own direction');
assert.equal(direction('iPhone، عرض شد'), 'auto',
  'and an English message that quotes Persian keeps English direction — first strong character, not "contains"');
assert.equal(direction('123 — سلام'), 'rtl', 'digits are not strong, so the Persian behind them still decides');
assert.equal(direction('Margin update'), 'auto', 'English stays resolved by the browser');
assert.equal(direction(''), 'auto');

// ------------------------------------------------------- 2. the Classic list
const {api} = await import('../../app/src/main/assets/remote/js/api.js');
// The views time their cards from the real clock, so the fixture does too.
const live = Date.now();
const fixture = () => ({
  enabled: true,
  workerOrigin: 'https://admin.test',
  unread: 1,
  items: [
    {id: 1, title: 'Margin update', body: BODY, level: 'critical', imageUrl: '',
      publishedAt: seconds(live - 2 * 3_600_000), read: false, article: ''},
    {id: 2, title: 'سلام، این یک پیام فارسی است', body: 'این پیام برای آزمایش چیدمان راستچین است و باید درست دیده شود.',
      level: 'warning', imageUrl: '', publishedAt: seconds(live - 3 * 86_400_000), read: true, article: ''},
  ],
});
api.get = async (path) => {
  if (path.includes('/api/inbox')) return fixture();
  return {};
};

const classic = (await import('../../app/src/main/assets/remote/js/views/inbox.js')).default;
const host = document.querySelector('main');
const feature = {rune: '𐰋', title: 'Inbox', summary: 'Announcements', screen: 'InboxScreen'};
const disposeClassic = await classic({go() {}}, host, feature);
await new Promise((resolve) => setTimeout(resolve, 60));
const cards = [...host.querySelectorAll('.inbox-card')];
assert.equal(cards.length, 2, 'one card per message');

const [first, second] = cards;
assert.equal(text(first.querySelector('.inbox-card__flag')), 'Critical', 'severity is a word on the Classic card');
assert.equal(text(second.querySelector('.inbox-card__flag')), 'Warning');
assert.equal(first.querySelector('.inbox-card__image'), null, 'a message without a picture draws none');

const classicExcerpt = text(first.querySelector('.inbox-card__text'));
assert(!classicExcerpt.includes('**') && !classicExcerpt.includes(']('),
  'the Classic excerpt is running text, not markdown');
assert(classicExcerpt.length > 0);
assert.equal(text(first.querySelector('.inbox-card__ago')), '2h ago', 'the meta line leads with how long ago');
assert(text(first.querySelector('.inbox-card__exact')).length > 0, 'and keeps the exact stamp beside it');
assert.equal(text(second.querySelector('.inbox-card__ago')), '3d ago');

assert.equal(first.querySelector('.inbox-card__title').getAttribute('dir'), 'auto');
assert.equal(second.querySelector('.inbox-card__title').getAttribute('dir'), 'rtl',
  'the Persian title declares RTL so it is not forced left');
assert.equal(second.querySelector('.inbox-card__text').getAttribute('dir'), 'rtl');
assert(first.classList.contains('is-new'), 'an unread message is marked, a read one is not');
assert(!second.classList.contains('is-new'));
assert(first.querySelector('.pill--inbox-new'), 'and the New pill is the marker');
disposeClassic?.();

// --------------------------------------------------------- 3. the Bento list
const bento = (await import('../../app/src/main/assets/remote/js/bento/views/inbox.js')).default;
const view = await bento({toast() {}, closeSheet() {}, on: () => () => {}});
await new Promise((resolve) => setTimeout(resolve, 60));
const bentoCards = [...view.node.querySelectorAll('.b-inbox-card')];
assert.equal(bentoCards.length, 2, 'Bento keeps one card per message');

const [bentoFirst, bentoSecond] = bentoCards;
assert.equal(text(bentoFirst.querySelector('.b-inbox-card__level')), 'CRITICAL',
  'Bento paints the same severity word in its own chip');
assert.equal(text(bentoSecond.querySelector('.b-inbox-card__level')), 'WARNING');
const bentoExcerpt = text(bentoFirst.querySelector('.b-inbox-excerpt'));
assert(!bentoExcerpt.includes('**') && !bentoExcerpt.includes(']('),
  'the Bento excerpt is stripped too — no more slice(0, 160)');
assert.equal(text(bentoFirst.querySelector('.b-inbox-card__ago')), '2h ago');
assert(text(bentoFirst.querySelector('.b-inbox-card__exact')).length > 0);
assert.equal(bentoFirst.querySelector('.b-inbox-card__title').getAttribute('dir'), 'auto');
assert.equal(bentoSecond.querySelector('.b-inbox-card__title').getAttribute('dir'), 'rtl');
assert(bentoFirst.querySelector('.b-chip--active'), 'unread keeps the NEW chip');
view.dispose?.();

console.log('OK — inbox messages read the same on both web lists: severity in words, '
  + 'markdown-free excerpts cut on word bounds, relative time, and per-message direction');
