/**
 * The sidebar is the one piece of the dashboard every page goes through, and it
 * is drawn from the phone's registry — so the things worth testing are that it
 * lists what the phone actually serves, in the registry's own order, with one
 * icon and one operation count per destination, and that the open page is the
 * only filled pill.
 *
 * The shapes are the mock's, not free choices:
 *
 *   · a line icon per row — never the Orkhon rune the app uses for decoration,
 *   · a mono label that names the feature,
 *   · a count chip with the number of operations behind it,
 *   · `THE APP` and `THIS SERVER` as the two groups, in that order,
 *   · `Every endpoint` last, carrying the sum.
 *
 * Usage: node --experimental-default-type=module tools/tests/nav-sidebar.mjs
 */
import { JSDOM } from 'jsdom';
import assert from 'node:assert/strict';

const dom = new JSDOM('<!doctype html><div id="root"></div>', { url: 'http://phone.test/#/alerts' });
for (const key of ['window', 'document', 'localStorage', 'location', 'history', 'HTMLElement', 'Event']) {
  Object.defineProperty(globalThis, key, { value: dom.window[key], configurable: true });
}
dom.window.localStorage.setItem('yildirim.remote.token', 'token-under-test');

const route = (operations) => [
  { id: 'ops', title: 'ops', operations: Array.from({ length: operations }, (_, index) => ({ id: `op${index}` })) },
];
const features = [
  { id: 'markets', title: 'Markets', rune: '𐰃', summary: 'quotes', capabilities: route(13) },
  { id: 'alerts', title: 'Alerts', rune: '𐰔', summary: 'levels', capabilities: route(12) },
  { id: 'journal', title: 'Journal', rune: '𐰉', summary: 'trades', capabilities: route(15) },
  { id: 'news', title: 'News', rune: '𐰚', summary: 'calendar', capabilities: route(2) },
  { id: 'sessions', title: 'Market sessions', rune: '𐰖', summary: 'hours', capabilities: route(1) },
  { id: 'checklist', title: 'Pre-trade checklist', rune: '𐰵', summary: 'sheet', capabilities: route(2) },
  { id: 'ai', title: 'AI Console', rune: '𐰗', summary: 'models', capabilities: route(11) },
  { id: 'settings', title: 'Settings', rune: '𐰑', summary: 'config', capabilities: route(5) },
  { id: 'remote', title: 'Remote Access', rune: '𐱅', summary: 'server', capabilities: route(14) },
];
const payload = {
  '/api/status': { paired: true, url: '192.168.1.7:8080', device: { name: 'Studio desktop' }, devices: 1, maxDevices: 24 },
  '/api/features': { features },
  '/api/settings': { themeMode: 'day' },
};
const body = (url) => {
  const path = String(url).split('?')[0];
  const key = Object.keys(payload).find((candidate) => path.endsWith(candidate));
  return JSON.stringify(key ? payload[key] : {});
};
const fakeFetch = async (url) => ({
  ok: true,
  status: 200,
  headers: { get: () => 'application/json' },
  json: async () => JSON.parse(body(url)),
  text: async () => body(url),
});
globalThis.fetch = fakeFetch;
window.fetch = fakeFetch;

// The shell opens a live channel on boot. Nothing here is about the socket, and an
// unroutable one would reconnect forever, so it is a silent stub that never opens.
class SilentSocket {
  static CONNECTING = 0;
  static OPEN = 1;
  static CLOSING = 2;
  static CLOSED = 3;
  readyState = 0;
  send() {}
  close() {}
}
globalThis.WebSocket = SilentSocket;
window.WebSocket = SilentSocket;

process.on('unhandledRejection', (error) => {
  console.log('unhandled rejection:', error?.message || error);
  process.exit(1);
});

await import('../../app/src/main/assets/remote/js/app.js');
await new Promise((resolve) => setTimeout(resolve, 250));

const nav = document.querySelector('.nav');
assert(nav, 'the shell mounts a sidebar');

// --- what it lists -------------------------------------------------------

const items = [...nav.querySelectorAll('.nav__item')];
assert.deepEqual(
  items.map((item) => item.dataset.route),
  ['markets', 'alerts', 'journal', 'news', 'sessions', 'checklist', 'ai', 'settings', 'remote', 'capabilities'],
  'the registry order, the server group, and Every endpoint last',
);
assert.deepEqual(
  items.map((item) => item.querySelector('.nav__label').textContent),
  ['Markets', 'Alerts', 'Journal', 'News', 'Market sessions', 'Pre-trade checklist', 'AI Console', 'Settings',
    'Remote Access', 'Every endpoint'],
  'the phone names the destinations',
);

// --- one icon, no runes --------------------------------------------------

assert.equal(nav.querySelectorAll('.nav__item .nav__icon svg').length, items.length, 'every row has a line icon');
assert.equal(nav.querySelectorAll('.nav__rune, .nav__tag').length, 0, 'no runes and no bare tags in the sidebar');
const runes = nav.textContent.match(/[\u{10C00}-\u{10CFF}]/gu) || [];
assert.deepEqual(runes, [], 'an Orkhon glyph in the menu would be decoration pretending to be a label');
const paths = [...nav.querySelectorAll('.nav__icon svg')].map((svg) => svg.querySelectorAll('path').length);
assert(paths.every((count) => count > 0), 'each icon draws at least one path');
assert(paths[0] !== paths[6], 'the icons differ from each other rather than repeating one drawing');

// --- the count chip is the feature's own operations ----------------------

const counts = [...nav.querySelectorAll('.nav__count')].map((node) => Number(node.textContent));
assert.deepEqual(counts, [13, 12, 15, 2, 1, 2, 11, 5, 14, 75], 'operation counts, and Every endpoint as the sum');
assert.equal(counts.at(-1), features.reduce((sum, feature) =>
  sum + feature.capabilities.reduce((inner, capability) => inner + capability.operations.length, 0), 0));

// --- two groups, in the mock's order -------------------------------------

const groups = [...nav.querySelectorAll('.nav__group')];
assert.equal(groups.length, 2, 'THE APP, then THIS SERVER');
assert.deepEqual(
  groups.map((group) => group.querySelector('.section-label__text').textContent.trim().toLowerCase()),
  ['the app', 'this server'],
);
assert.equal(groups[0].querySelectorAll('.nav__item').length, 8);
assert.equal(groups[1].querySelectorAll('.nav__item').length, 2);

// --- the open page is the only filled pill -------------------------------

const current = [...nav.querySelectorAll('.nav__item[aria-current="page"]')];
assert.deepEqual(current.map((item) => item.dataset.route), ['alerts'], 'the hash decides the pill');
items[0].dispatchEvent(new dom.window.MouseEvent('click', { bubbles: true, cancelable: true }));
await new Promise((resolve) => setTimeout(resolve, 120));
assert.deepEqual(
  [...nav.querySelectorAll('.nav__item[aria-current="page"]')].map((item) => item.dataset.route),
  ['markets'],
  'clicking a row moves the pill without a page load',
);
assert.equal(location.hash, '#/markets');

// --- the menu is a drawer, closed until it is pulled in -------------------
// Hidden, and never merely narrowed: an off-canvas menu that is still laid out in
// the page would push the content around at every width.

const handle = document.querySelector('.nav-handle');
const scrim = document.querySelector('.nav-scrim');
assert(handle, 'the window carries a handle: a hidden menu needs a visible grip');
assert.equal(handle.tagName, 'BUTTON', 'and it is a control, not a decoration');
assert.equal(handle.getAttribute('aria-expanded'), 'false');
assert(!nav.classList.contains('is-open'), 'the drawer starts closed');
assert.equal(nav.getAttribute('aria-hidden'), 'true', 'closed means closed to a screen reader too');
assert(scrim && !scrim.classList.contains('is-open'));

handle.click();
assert(nav.classList.contains('is-open'), 'the handle opens it');
assert.equal(handle.getAttribute('aria-expanded'), 'true');
assert(scrim.classList.contains('is-open'), 'and the page behind it dims');
document.dispatchEvent(new dom.window.KeyboardEvent('keydown', { key: 'Escape', bubbles: true }));
assert(!nav.classList.contains('is-open'), 'Escape closes it');

// The gesture: press the left edge, pull right, let go past the halfway point.
const pointer = (target, type, clientX) => target.dispatchEvent(
  new dom.window.MouseEvent(type, { clientX, bubbles: true, cancelable: true }),
);
pointer(document, 'pointerdown', 6);
pointer(window, 'pointermove', 180);
pointer(window, 'pointerup', 180);
await new Promise((resolve) => setTimeout(resolve, 40));
assert(nav.classList.contains('is-open'), 'a pull from the left edge opens it');
assert(!nav.style.transform, 'and the inline drag transform is handed back to the stylesheet');

// Pulling it most of the way back closed is a close, not a wobble.
pointer(nav, 'pointerdown', 200);
pointer(window, 'pointermove', 20);
pointer(window, 'pointerup', 20);
await new Promise((resolve) => setTimeout(resolve, 40));
assert(!nav.classList.contains('is-open'), 'dragging it back left closes it');
assert.equal(nav.getAttribute('aria-hidden'), 'true');


// A pull that starts on the handle opens the drawer, and the click the browser sends
// after it must not also toggle — that is a tap that does nothing, or a drawer that
// opens and shuts in the same breath. The handle is wider than the 20px edge band, so
// pressing at 24 is unambiguously a press on the handle itself.
const handlePointer = (type, clientX) => handle.dispatchEvent(
  new dom.window.MouseEvent(type, { clientX, bubbles: true, cancelable: true }),
);
handlePointer('pointerdown', 24);
pointer(window, 'pointermove', 260);
pointer(window, 'pointerup', 260);
handle.click();
await new Promise((resolve) => setTimeout(resolve, 40));
assert(nav.classList.contains('is-open'), 'a drag that ends on the handle is not undone by the click after it');

// --- the header button, and a menu that shuts behind a chosen page --------
// A drawer you can only find by dragging the window edge is not navigation. The header
// carries a real button, and choosing a destination has to put the drawer away: it used
// to stay open over the page the tap had just opened.

const menuButton = document.querySelector('.topbar__menu');
assert(menuButton, 'the header carries a drawer button');
assert.equal(menuButton.tagName, 'BUTTON', 'the drawer button is a control');
assert.equal(menuButton.getAttribute('aria-controls'), 'app-nav');
assert.equal(menuButton.getAttribute('aria-expanded'), 'true', 'it agrees with the open drawer it mounted beside');
const drawerOpen = () => nav.classList.contains('is-open');

menuButton.click();
assert(!drawerOpen(), 'the header button closes an open drawer');
assert.equal(menuButton.getAttribute('aria-expanded'), 'false');
assert.equal(handle.getAttribute('aria-expanded'), 'false', 'the grip agrees with the button');
assert.equal(scrim.classList.contains('is-open'), false, 'and the scrim goes with it');

menuButton.click();
assert(drawerOpen(), 'and opens a closed one');
assert.equal(menuButton.getAttribute('aria-expanded'), 'true');
assert.equal(handle.getAttribute('aria-expanded'), 'true', 'both toggles say the same thing');

items[3].dispatchEvent(new dom.window.MouseEvent('click', { bubbles: true, cancelable: true }));
await new Promise((resolve) => setTimeout(resolve, 120));
assert(!drawerOpen(), 'choosing a destination closes the drawer');
assert.equal(location.hash, '#/news', 'and the destination it chose is the page');
assert.equal(nav.getAttribute('aria-hidden'), 'true', 'a closed drawer is closed to a screen reader');
assert.equal(menuButton.getAttribute('aria-expanded'), 'false');

// Back, forward and a deep link are destination changes too: none of them may leave the
// drawer lying over the new page.
menuButton.click();
assert(drawerOpen());
location.hash = '#/journal';
await new Promise((resolve) => setTimeout(resolve, 120));
assert(!drawerOpen(), 'a hash change closes the drawer');
assert.equal(location.hash, '#/journal');

// --- a press on a control is not a pull on the edge -----------------------
// The header button starts 22px from the left, and the edge band that starts a drag is
// 20px wide: a press inside the band began a drag, and the drag's deferred state write
// landed after the click and put the drawer back. It read as "press the button, nothing
// opens; only dragging works".

const press = (target, type, clientX) => target.dispatchEvent(
  new dom.window.MouseEvent(type, { clientX, bubbles: true, cancelable: true }),
);
if (drawerOpen()) { menuButton.click(); }
assert(!drawerOpen(), 'closed before the button press');
press(menuButton, 'pointerdown', 18);
window.dispatchEvent(new dom.window.MouseEvent('pointerup', { bubbles: true }));
menuButton.click();
await new Promise((resolve) => setTimeout(resolve, 30));
assert(drawerOpen(), 'a press on the header button opens the drawer, even inside the edge band');

press(menuButton, 'pointerdown', 18);
window.dispatchEvent(new dom.window.MouseEvent('pointerup', { bubbles: true }));
menuButton.click();
await new Promise((resolve) => setTimeout(resolve, 30));
assert(!drawerOpen(), 'and the same press closes it again');

// --- the panel shuts itself ------------------------------------------------
// The drawer hangs under the header and covers the left of the page; its own close
// button is the way out that never depends on the header staying reachable.
const closeButton = nav.querySelector('.nav__close');
assert(closeButton, 'the panel carries its own close button');
assert.equal(closeButton.tagName, 'BUTTON');
assert.equal(closeButton.getAttribute('aria-label'), 'Close the menu');
menuButton.click();
assert(drawerOpen());
closeButton.click();
assert(!drawerOpen(), 'the panel closes itself');
assert.equal(menuButton.getAttribute('aria-expanded'), 'false', 'and the header button agrees');

// A tap on the page edge with no movement must not decide anything: only a drag does.
menuButton.click();
assert(drawerOpen());
press(document, 'pointerdown', 4);
window.dispatchEvent(new dom.window.MouseEvent('pointerup', { bubbles: true }));
await new Promise((resolve) => setTimeout(resolve, 30));
assert(drawerOpen(), 'a press on the edge that never moved leaves the drawer alone');
menuButton.click();
assert(!drawerOpen());

// --- a tap on the grip is a tap, not a drag ---------------------------------
// The grip is drag-and-press, so it is the one control the edge guard lets through. Pressing
// it starts a drag; the drag's state write ran on the next frame, after the click, and put
// the drawer back — the handle never opened or closed anything in the browser. Only a drag
// that moved may write the state now.
await new Promise((resolve) => setTimeout(resolve, 420)); // past the drag-click guard
if (drawerOpen()) menuButton.click();
assert(!drawerOpen(), 'closed before the grip tap');
const tapGrip = () => {
  press(handle, 'pointerdown', 24);
  window.dispatchEvent(new dom.window.MouseEvent('pointerup', { clientX: 24, bubbles: true }));
  handle.click();
};
tapGrip();
await new Promise((resolve) => setTimeout(resolve, 30));
assert(drawerOpen(), 'a tap on the grip opens the drawer');
tapGrip();
await new Promise((resolve) => setTimeout(resolve, 30));
assert(!drawerOpen(), 'and a tap on the grip closes it again');

console.log('OK — a hidden drawer from the registry: icons instead of runes, mono labels, operation counts, two groups, one filled pill, a left-edge pull to open it, a handle a tap reaches, a header button that is not eaten by the edge band, a panel that shuts itself, a grip a tap reaches, and a drawer that closes behind the page it opened');
process.exit(0);
