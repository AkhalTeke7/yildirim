/** npm install --no-save --package-lock=false jsdom@24
 * node tools/tests/bento-journal-result-direction.mjs */
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { JSDOM } from 'jsdom';
const dom = new JSDOM('<!doctype html><html><body></body></html>', { url: 'http://phone.test' });
for (const key of ['window', 'document', 'Node', 'location', 'localStorage']) globalThis[key] = dom.window[key];
window.matchMedia = () => ({ matches: false, addEventListener() {}, removeEventListener() {} });
const { api } = await import('../../app/src/main/assets/remote/js/api.js');
const cases = [['WIN','Long'], ['WIN','Short'], ['LOSS','Long'], ['LOSS','Short'], ['OPEN','Long']];
api.get = async path => {
  if (path.startsWith('/api/journal/trades')) return { trades: cases.map(([result, direction], index) => ({ id: index + 1, pair: `Pair ${index}`, result, direction, pnl: result === 'WIN' ? '3.01' : '-1', journalDate: '2026-11-27' })) };
  if (path.startsWith('/api/journal/stats')) return {};
  if (path.startsWith('/api/journal/folders')) return { folders: [] };
  if (path.startsWith('/api/journal/strategies')) return { strategies: [] };
  if (path.startsWith('/api/journal/pairs')) return { pairs: [] };
  throw Error(path);
};
const { default: journalView } = await import('../../app/src/main/assets/remote/js/bento/views/journal.js');
const view = await journalView({ on: () => () => {}, go() {}, parts: [] });
for (const [index, [outcome, direction]] of cases.entries()) {
  const card = [...view.node.querySelectorAll('.b-journal-card')].find(node => node.textContent.includes(`Pair ${index}`));
  assert(card, `card ${index} exists`);
  const group = card.querySelector('.b-journal-card__result-direction');
  if (outcome === 'OPEN') {
    assert(!group && card.querySelector('.b-journal-card__direction'), 'open cards retain their existing presentation');
    continue;
  }
  assert.equal(group.querySelector('.b-journal-card__result-half').textContent, outcome);
  const side = group.querySelector('.b-journal-card__direction-half');
  assert(side.classList.contains(`is-${direction.toLowerCase()}`));
  assert.equal(side.textContent, direction.toUpperCase());
  assert(side.querySelector('svg') && !side.querySelector('.b-icon-badge'), 'direction uses a bare arrow');
  assert(!card.querySelector('.b-journal-card__identity .b-journal-card__direction'));
  assert(card.querySelector('.b-journal-card__pnl') && card.querySelector('.b-journal-card__foot'));
}
view.dispose?.();
const css = readFileSync(new URL('../../app/src/main/assets/remote/styles/bento.css', import.meta.url), 'utf8');
for (const color of ['#b9e828', '#ff9d8e', '#0c3026', '#c4f03a']) assert(css.includes(color));
const native = readFileSync(new URL('../../app/src/main/java/com/pricealert/dossier/ui/journal/JournalBentoPresentation.kt', import.meta.url), 'utf8');
assert.match(native, /if \(\(outcome == "WIN" \|\| outcome == "LOSS"\) && \(short \|\| long\)\)/);
assert.match(native, /JournalResultDirection\(outcome, short\)/);
console.log('OK — four result/direction combinations and undecided fallback');
