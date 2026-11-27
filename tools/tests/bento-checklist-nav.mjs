/** npm install --no-save --package-lock=false jsdom@24
 * node tools/tests/bento-checklist-nav.mjs */
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { JSDOM } from 'jsdom';
const dom = new JSDOM('<!doctype html><html><body></body></html>', { url: 'http://phone.test' });
globalThis.window = dom.window;
globalThis.document = dom.window.document;
globalThis.Node = dom.window.Node;
globalThis.location = dom.window.location;
globalThis.localStorage = dom.window.localStorage;
window.matchMedia = () => ({ addEventListener() {}, removeEventListener() {} });
const { desktopSidebar } = await import('../../app/src/main/assets/remote/js/bento/desktop.js');
const sidebar = desktopSidebar([{ id: 'checklist', icon: 'checklist', group: 'Journal', title: 'Checklist' }], () => {}, {}, '', () => {});
const badge = sidebar.querySelector('[data-route="checklist"] > .b-icon-badge:first-child');
assert.equal(badge.dataset.badgeTone, 'mi', 'checklist has a coloured resting badge');
assert.equal(badge.dataset.icon, 'checklist', 'keep the existing check glyph');
const css = readFileSync(new URL('../../app/src/main/assets/remote/styles/bento-desktop.css', import.meta.url), 'utf8');
assert.match(css, /\.b-desktop-link:is\(:hover, \.is-active\) > \.b-icon-badge:first-child\s*\{[^}]*--i-badge-fill:\s*var\(--bento-icon-flower\)/s, 'hover changes the badge to the shared resting flower');
console.log('OK — checklist rail badge changes on hover like the other destinations');
