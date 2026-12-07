/**
 * Settings → Appearance is the ONE place the Bento/Classic switch and the theme
 * swatches live.
 *
 * They used to appear in four places at once: the Bento drawer, the settings
 * index, the Desktop-mode page and (on the web) both Settings documents. The
 * owner asked for the repeats to be removed — "why do you write the same thing
 * a hundred times, why does Desktop mode need an interface style". This asserts
 * the single home and the deletions, on the rendered DOM rather than on source
 * text, so a control that moves does not silently reappear.
 */
import assert from 'node:assert/strict';
import { JSDOM } from 'jsdom';

const BASE = process.env.PREVIEW || 'http://127.0.0.1:8080';
const html = await (await fetch(`${BASE}/bento.html`)).text();
const dom = new JSDOM(html, { url: BASE, pretendToBeVisual: true, runScripts: 'outside-only' });
const { window } = dom;
for (const key of ['window', 'document', 'navigator', 'localStorage', 'HTMLElement', 'Element', 'Node',
  'getComputedStyle', 'requestAnimationFrame', 'cancelAnimationFrame', 'Event', 'CustomEvent',
  'MouseEvent', 'PointerEvent', 'DOMRect', 'Blob', 'SVGElement', 'DOMParser']) {
  Object.defineProperty(globalThis, key, { value: window[key], configurable: true, writable: true });
}
globalThis.ResizeObserver = class { observe() {} unobserve() {} disconnect() {} };
globalThis.IntersectionObserver = class { observe() {} unobserve() {} disconnect() {} };
window.ResizeObserver = globalThis.ResizeObserver;
window.IntersectionObserver = globalThis.IntersectionObserver;
window.matchMedia = () => ({ matches: false, addListener() {}, removeListener() {}, addEventListener() {}, removeEventListener() {} });
window.localStorage.setItem('yildirim.token', 'preview');
globalThis.WebSocket = class { constructor() { this.readyState = 0; } addEventListener() {} send() {} close() {} };
const nodeFetch = globalThis.fetch;
globalThis.fetch = (input, init) => nodeFetch(
  typeof input === 'string' && input.startsWith('/') ? BASE + input : input, init);
window.fetch = globalThis.fetch;

const settingsView = await import('../../app/src/main/assets/remote/js/bento/views/settings.js');
const ctx = (parts) => ({ parts, go() {}, toast() {}, applyTheme() {}, status: { paired: true } });
const textOf = (node) => (node?.textContent || '').replace(/\s+/g, ' ');

// ---------------------------------------------------------------- the index
const index = await settingsView.default(ctx([]));
const indexText = textOf(index);
assert(!/Interface style/i.test(indexText), 'the settings index repeats Interface style');
assert(!/Bento theme/i.test(indexText), 'the settings index repeats the theme swatches');
assert(!/\bClassic\b/.test(indexText), 'the settings index repeats the Classic chip');
assert(/Appearance/.test(indexText), 'the settings index lost its Appearance pane');
assert(!/Every endpoint/.test(indexText) && !/Inbox & team/.test(indexText),
  'the two navigation buttons are back on the settings index');

// ------------------------------------------------------------- appearance
// The surviving home still carries both controls.
const appearance = await settingsView.default(ctx(['appearance']));
const appearanceText = textOf(appearance);
assert(/Interface style/i.test(appearanceText), 'Appearance lost the Interface style switch');
assert(/Classic/.test(appearanceText) && /Bento/i.test(appearanceText),
  'Appearance lost one of the two style cards');
assert(/Bento theme/i.test(appearanceText), 'Appearance lost the Bento theme strip');
assert(/Custom Bento theme/i.test(appearanceText), 'Appearance lost the custom theme fields');
assert(!/Two colours run the whole Bento page/i.test(appearanceText), 'the crossed-out custom-theme hint returned');
const customFields = [...appearance.querySelectorAll('.b-custom-color .b-field')];
assert.equal(customFields.length, 2, 'both custom colours stay in their own input boxes');
assert(customFields.every((field) => field.querySelector('.color-picker-trigger')),
  'each colour picker stays inside its matching HEX field');
const bentoCss = readFileSync(new URL('../../app/src/main/assets/remote/styles/bento.css', import.meta.url), 'utf8');
assert(/\.b-custom-color \.b-field > \.color-picker-trigger \{ width: 34px; height: 34px;/.test(bentoCss),
  'custom colour pickers stay compact');
assert(/\.b-custom-colors \+ \.b-btn \{ margin-top: 14px;/.test(bentoCss),
  'the apply action has breathing room after the colour fields');

// ------------------------------------------------- the drawer and classic
// Both are source-level: neither renders without the full shell / an API pair.
import { readFileSync } from 'node:fs';
const root = new URL('../../app/src/main/assets/remote/js/', import.meta.url);
const drawerSource = readFileSync(new URL('bento/app.js', root), 'utf8');
const buildDrawer = drawerSource.split('function buildDrawer(')[1].split('\nasync function unpair')[0];
assert(!/Interface style/.test(buildDrawer), 'the drawer repeats Interface style');
assert(!/switchUi\(/.test(buildDrawer), 'the drawer repeats the UI switch');
assert(!/BENTO_THEMES/.test(buildDrawer), 'the drawer repeats the theme swatches');
assert(/Live connection/.test(buildDrawer), 'the drawer lost its connection chip');

const classicSource = readFileSync(new URL('views/settings.js', root), 'utf8');
const classicCss = readFileSync(new URL('../styles/dossier.css', root), 'utf8');
assert(!/Two colours drive the whole page/i.test(classicSource), 'the matching custom-theme helper copy returned');
assert(/\.custom-theme-row__picks > \.color-picker-trigger \{ width: 34px; height: 34px;/.test(classicCss),
  'Classic colour pickers stay compact inside their custom-theme row');
assert(!/switchUi\(/.test(classicSource), 'the classic settings page repeats the UI switch');
assert.equal((classicSource.match(/Interface style/g) || []).length, 1,
  'the Classic switch appears once, only inside the Appearance renderer');
const classicAppearance = classicSource.split('function renderTheme() {')[1]?.split('function renderWatchlist()')[0] || '';
assert(classicAppearance.includes("sectionLabel('', 'Interface style')"),
  'the surviving Classic switch stays in its Appearance renderer');

// Desktop mode, phone and web, must not carry it either.
const phoneServer = readFileSync(
  new URL('../../../java/com/pricealert/dossier/ui/bento/BentoSystemScreens.kt', root), 'utf8');
const serverScreen = phoneServer.split('fun BentoServerScreen(')[1];
assert(!/Interface style/.test(serverScreen.split('fun BentoCapabilitiesScreen(')[0]),
  'Desktop mode repeats Interface style');

console.log('OK — the UI-style switch and theme swatches live only in Settings → Appearance, '
  + 'and the drawer, the settings index, the classic page and Desktop mode are clear of them');
