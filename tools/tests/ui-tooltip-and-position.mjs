/**
 * Run: npm install --no-save --package-lock=false jsdom
 *       node --experimental-default-type=module tools/tests/ui-tooltip-and-position.mjs
 *
 * Two reports that turned out to share a shape: something was configured once,
 * at mount, and never looked at again.
 *
 * 1. Tooltips were slow and sometimes showed the browser's own bubble.
 *    `adoptTitles` converts a long `title=` into the app's instant `data-tip`
 *    label, but it was called once per navigation, from `mountView`, inside a
 *    `requestAnimationFrame`. Ten of the fourteen views rebuild their controls
 *    afterwards — a sheet, a redraw, a filter that swaps the toolbar — and every
 *    control they built kept `title`, so the OS bubble came back alongside the
 *    app's own. That reads as "sometimes slow, sometimes the old tooltip".
 *
 * 2. The position marker followed price outside the position box.
 *    A position is a box bounded by its entry, target and stop. The progress
 *    fill clamped the live price into that range; the arrow head at the end of
 *    it did not, so once price ran past a level the marker sat outside the box.
 */
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { fileURLToPath } from 'node:url';
import { dirname, join } from 'node:path';
import { JSDOM } from 'jsdom';

const root = join(dirname(fileURLToPath(import.meta.url)), '..', '..');
const read = (rel) => readFileSync(join(root, rel), 'utf8');

let pass = 0;
const ok = (cond, name) => {
  if (!cond) throw new Error('FAIL ' + name);
  pass++;
  console.log('PASS ' + name);
};

/* ------------------------------------------------------- 1. tooltips */

const dom = new JSDOM('<!doctype html><body><main id="main"></main></body>', { url: 'http://localhost/' });
const { window } = dom;
globalThis.window = window;
globalThis.document = window.document;
globalThis.MutationObserver = window.MutationObserver;
globalThis.Element = window.Element;

const ui = await import('../../app/src/main/assets/remote/js/ui.js');
ok(typeof ui.adoptTitles === 'function', 'adoptTitles exists');
ok(typeof ui.installTitleAdoption === 'function', 'installTitleAdoption exists');

// The old behaviour: a title that arrives after the mount pass is untouched.
const later = document.createElement('button');
later.setAttribute('title', 'Replay · Historical backtest, one bar at a time');
document.getElementById('main').append(later);
ok(later.getAttribute('title') !== null,
  'without the observer a late control keeps its title (this is the bug)');

ui.installTitleAdoption(document.body);
ok(later.getAttribute('title') === null, 'the observer converts an already-present title');
ok(later.dataset.tip === 'Replay', 'and shortens it to the label, not the sentence');

// The report's case: a view repaints and builds brand-new controls.
const rebuilt = document.createElement('button');
rebuilt.setAttribute('title', 'Chart settings');
document.getElementById('main').append(rebuilt);
await new Promise((resolve) => window.setTimeout(resolve, 0));
ok(rebuilt.getAttribute('title') === null, 'a control built after mount is converted too');
ok(rebuilt.dataset.tip === 'Chart settings', 'with its own label');

// A title set on an existing node (a view re-rendering in place).
rebuilt.setAttribute('title', 'Drawings');
await new Promise((resolve) => window.setTimeout(resolve, 0));
ok(rebuilt.getAttribute('title') === null, 'a title re-added to a live node is stripped');

// Re-adopting must be idempotent, not destructive.
rebuilt.setAttribute('title', 'Ignored');
await new Promise((resolve) => window.setTimeout(resolve, 0));
ok(rebuilt.dataset.tip === 'Chart settings', 'an adapted node keeps its first short label');

const installed = ui.installTitleAdoption(document.body);
ok(installed && installed === ui.installTitleAdoption(document.body),
  'installing twice returns the same observer rather than stacking watchers');

// It is wired up at boot.
const app = read('app/src/main/assets/remote/js/app.js');
ok(/installTitleAdoption\(document\.body\)/.test(app), 'the app installs the observer');
ok(/installTitleAdoption,/.test(app) || /installTitleAdoption\s*,/.test(app),
  'and imports it');

/* ------------------------------------- 2. the position marker stays inside */

const chart = read('app/src/main/assets/remote/js/chart.js');
ok(/const markedPrice = clamp\(shownPrice, lo, hi\)/.test(chart),
  'the live price is clamped to the position range once');
ok(/\bby = yAt\(markedPrice\)/.test(chart),
  'the arrow head uses the clamped value — this is the fix');
ok(!/\bby = yAt\(shownPrice\)/.test(chart),
  'the arrow no longer uses the raw live price');
ok(/const progressY = yAt\(markedPrice\)/.test(chart),
  'the fill and the arrow share one value, so they cannot disagree');

// The clamp really is a clamp: mirror it and check the reported case.
const clamp = (v, lo, hi) => Math.min(Math.max(v, lo), Math.max(lo, hi));
const LONG = { entry: 4050, target: 4075, stop: 4040 };
const lo = Math.min(LONG.target, LONG.stop);
const hi = Math.max(LONG.target, LONG.stop);
ok(clamp(4070, lo, hi) === 4070, 'price between the levels moves the marker normally');
ok(clamp(4090, lo, hi) === 4075, 'price past the target pins the marker to the target edge');
ok(clamp(4030, lo, hi) === 4040, 'price below the stop pins it to the stop edge');
ok(clamp(4090, lo, hi) <= hi && clamp(4090, lo, hi) >= lo,
  'and it is never outside the box, which is the report');
// A short is the same box with the levels swapped; a single clamp covers both.
const SHORT = { entry: 4050, target: 4030, stop: 4060 };
const slo = Math.min(SHORT.target, SHORT.stop);
const shi = Math.max(SHORT.target, SHORT.stop);
ok(clamp(4080, slo, shi) === 4060, 'a short pins at its stop the same way');

console.log(`\n${pass} checks passed`);
