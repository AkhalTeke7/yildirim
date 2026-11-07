// Regressions reported against the drawing rail and its tool flyout.
//
// These are all *visual* faults that the DOM alone does not show, so each case
// resolves the real stylesheet in jsdom and asserts the computed value that the
// user actually sees. A rule that stops matching, or gets outranked by a later
// one, fails here even though the markup is unchanged.
import { readFileSync } from 'node:fs';
import { JSDOM } from 'jsdom';
import assert from 'node:assert/strict';

const CSS = readFileSync(new URL('../../app/src/main/assets/remote/styles/dossier.css', import.meta.url), 'utf8');

/** Resolve `html` against the shipped stylesheet and hand back a computed-style getter. */
function styled(html) {
  const dom = new JSDOM(
    `<!doctype html><html data-theme="night"><head><style>${CSS}</style></head><body>${html}</body></html>`,
    { pretendToBeVisual: true },
  );
  const { window } = dom;
  return { window, style: (selector) => window.getComputedStyle(window.document.querySelector(selector)) };
}

// ------------------------------------------------------- 1. tooltips show their label
{
  // The bubble used to render `String(t)` — the translation *function* — instead
  // of the tooltip's own text, so hovering any control produced
  // "function t(source, values = null) { let …". Some controls then appeared to
  // have no tooltip at all, because the bubble was empty or nonsense.
  const source = readFileSync(new URL('../../app/src/main/assets/remote/js/ui.js', import.meta.url), 'utf8');
  const fn = source.slice(source.indexOf('function showTip'));
  const body = fn.slice(0, fn.indexOf('\n}'));
  assert.match(body, /const text = target\?\.dataset\?\.tip/, 'showTip still reads the tooltip text');
  assert.match(body, /String\(text\)/, 'and shortens *that* text');
  assert.doesNotMatch(body, /String\(t\)\s*\.split/, 'it must not stringify the translation function');
}

// ---------------------------------------------- 2. a flyout row is a row, not a chip
{
  const html = `<div class="chart-tool-flyout"><div class="chart-tool-flyout__row chart-drawing-tool-wrap">
      <button class="chart-tool-flyout__tool">
        <span class="chart-tool-flyout__icon"><svg></svg></span>
        <span class="chart-tool-flyout__label">Trend line</span>
        <kbd class="chart-tool-flyout__key">Alt + T</kbd>
      </button>
      <button class="chart-drawing-pin" aria-pressed="false">☆</button>
    </div></div>`;
  const { window, style } = styled(html);
  const row = style('.chart-tool-flyout__row');

  // `chart-drawing-tool-wrap` says 36x36 for the rail's square chip. The row
  // carries that class too, so without an explicit override every row collapsed
  // to a 36px square: the name had no room and the star covered the icon.
  assert.equal(row.width, 'auto', 'a flyout row is as wide as the panel, not a 36px chip');
  assert.notEqual(row.height, '36px', 'nor is it clamped to the chip height');
  assert.equal(row.display, 'flex', 'icon, name, shortcut and star sit on one line');

  // Reading order is the design: icon, name, shortcut, then the star at the end.
  const kids = [...window.document.querySelector('.chart-tool-flyout__row').children];
  assert.equal(kids.at(-1).className, 'chart-drawing-pin', 'the star is the last thing in the row');
  assert.equal(kids[0].className, 'chart-tool-flyout__tool', 'the tool itself comes first');
}

// ------------------------------------------------- 3. the star is white, and stays put
{
  const html = `<div class="chart-tool-flyout__row chart-drawing-tool-wrap">
      <button class="chart-tool-flyout__tool"><span class="chart-tool-flyout__label">Ray</span></button>
      <button class="chart-drawing-pin" aria-pressed="true">★</button>
    </div>`;
  const { style } = styled(html);

  // A pinned star is a bright mark, not a red alarm badge.
  assert.equal(normalise(style('.chart-drawing-pin[aria-pressed="true"]').color), 'rgb(255, 255, 255)',
    'a starred tool shows a white star');
  // It must not scale up over the tool's icon on hover/press.
  assert.equal(style('.chart-drawing-pin').transform, 'none', 'the star does not grow over the icon');
  // And it sits in the row rather than being pinned to a corner by the rail rule.
  assert.equal(style('.chart-drawing-pin').position, 'static', 'the star is laid out in the row');
}

// --------------------------------- 4. quiet icon buttons are not painted as solid chips
{
  const html = `<aside class="chart-tool-sidebar"><div class="chart-tool-sidebar__scroll">
      <div class="chart-tool-sidebar__actions">
        <button class="button button--icon" id="undo"><svg></svg></button>
        <button class="button button--icon" id="clear"><svg></svg></button>
      </div></div></aside>
    <button class="button" id="solid">Save</button>
    <button class="button button--red" id="red">Delete</button>`;
  const { style } = styled(html);

  // A bare `.button--icon` has no variant class, so the "solid surface" rule used
  // to sweep it up and give undo / redo / clear / multi-select a white fill —
  // four bright blocks under a column of quiet glyphs.
  assert.equal(style('#undo').backgroundColor, 'rgba(0, 0, 0, 0)', 'undo is a quiet glyph, not a white chip');
  assert.equal(style('#clear').backgroundColor, 'rgba(0, 0, 0, 0)', 'so is clear');

  // The rule that was fixed still has to do its real job for actual buttons.
  assert.notEqual(style('#solid').backgroundColor, 'rgba(0, 0, 0, 0)', 'a plain button is still a solid surface');
  assert.equal(normalise(style('#red').backgroundColor), 'rgb(209, 59, 47)', 'a red button is still red');
}

/** jsdom reports colours as written; compare on normalised whitespace. */
function normalise(value) {
  return String(value).replace(/\s+/g, ' ').trim();
}

console.log('OK — tooltips show their label, flyout rows keep their name and a white end star, and the rail\'s icon buttons stay quiet');
