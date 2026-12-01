import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { JSDOM } from 'jsdom';

const dom = new JSDOM('<!doctype html><body></body>', { url: 'http://phone.test', pretendToBeVisual: true });
for (const key of ['window', 'document', 'navigator', 'Node', 'HTMLElement', 'Element', 'Event', 'localStorage', 'location', 'CustomEvent', 'requestAnimationFrame']) {
  Object.defineProperty(globalThis, key, { value: dom.window[key], configurable: true });
}
window.matchMedia = () => ({ matches: false, addEventListener() {}, removeEventListener() {}, addListener() {}, removeListener() {} });

const { dossierContent } = await import('../../app/src/main/assets/remote/js/bento/dossier.js');
const { dossierBadge } = await import('../../app/src/main/assets/remote/js/bento/dossier-art.js');
const { desktopHeader } = await import('../../app/src/main/assets/remote/js/bento/desktop.js');

let shared = 0, edited = 0, copied = 0, deleted = 0, closed = 0;
const host = dossierContent({
  id: 't1',
  pair: 'Gold / USD',
  direction: 'LONG',
  outcome: 'WIN',
  pnlValue: 2.5,
  journalDate: '2026-12-01',
  timeframe: '15M',
  entry: '2640',
  stop: '2630',
  target: '2665',
  exit: '2664',
  risk: '1 : 2.5',
  strategies: ['Breakout'],
  tags: 'London, Gold',
  note: 'Clean breakout retest.',
}, {
  folderName: 'Live',
  rank: '#01',
  close: () => { closed += 1; },
  share: () => { shared += 1; },
  edit: () => { edited += 1; },
  copy: () => { copied += 1; },
  delete: () => { deleted += 1; },
});

// 1. Only Close (x) button in .b-dossier-top, no Back button.
const topButtons = [...host.querySelectorAll('.b-dossier-top button')];
assert.equal(topButtons.length, 1, 'Dossier top header should only keep Close button');
assert(topButtons[0].classList.contains('b-corner-close'));
assert(host.querySelector('.b-dossier-top__spacer'));

// 2. Bottom actions match image-3.png (Share result, Edit, Copy summary, Delete) without Duplicate.
const actionButtons = [...host.querySelectorAll('.b-dossier-actions .b-dossier-action')];
assert.deepEqual(
  actionButtons.map((btn) => btn.textContent.trim()),
  ['Share result', 'Edit', 'Copy summary', 'Delete'],
);
assert(!host.textContent.includes('Duplicate'));
actionButtons[0].click();
actionButtons[1].click();
actionButtons[2].click();
actionButtons[3].click();
topButtons[0].click();
assert.deepEqual([shared, edited, copied, deleted, closed], [1, 1, 1, 1, 1]);

// 3. Dossier badge wave shape has centering transform and centered note glyph lines.
const noteBadge = dossierBadge('notes', 46);
const shapePath = noteBadge.querySelector('.b-dossier-badge__shape path');
assert.equal(shapePath.getAttribute('transform'), 'translate(0.5 5.5)');
const noteGlyphPaths = [...noteBadge.querySelectorAll('svg:not(.b-dossier-badge__shape) path')].map((p) => p.getAttribute('d'));
assert(noteGlyphPaths.includes('M9 8h6M9 12h6M9 16h3'));

// 4. Desktop header has no Search or jump Ctrl K button.
const header = desktopHeader('checklist', [], () => {}, [], () => {});
assert.equal(header.querySelector('.b-desktop-search'), null);
assert(!header.textContent.includes('Search or jump'));

// 5. Flows and Classic journal have no Duplicate buttons.
const flowsSrc = readFileSync('app/src/main/assets/remote/js/bento/flows.js', 'utf8');
assert(!flowsSrc.includes('duplicateTrade'));
const classicJournalSrc = readFileSync('app/src/main/assets/remote/js/views/journal.js', 'utf8');
assert(!classicJournalSrc.includes('data-act="dup"'));

console.log('OK — Dossier actions grid, Close-only top bar, centered badge icons, no Duplicate, no desktop Search');
