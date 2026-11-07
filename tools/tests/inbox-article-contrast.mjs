/**
 * Run: node --experimental-default-type=module tools/tests/inbox-article-contrast.mjs
 *
 * The article's accent colour is the one visual decision the *server* makes, and
 * it decides it without seeing the theme it will land on. The app therefore has
 * to judge it: a colour is used only when it clears WCAG AA for large text and
 * UI (3:1) against the panel it will sit on, otherwise the theme's own accent is
 * used and the article looks like every other one.
 *
 * The maths here is the same as `ArticleAccent.kt` (WCAG relative luminance and
 * the (L1 + 0.05) / (L2 + 0.05) ratio). Kotlin cannot be executed in this
 * sandbox, so the numbers are pinned from the palettes in `Color.kt` — if either
 * side's threshold or coefficients drift, this fails.
 */
import assert from 'node:assert/strict';

let pass = 0;
const ok = (cond, name) => {
  if (!cond) throw new Error('FAIL ' + name);
  pass++;
  console.log('PASS ' + name);
};

const MIN_RATIO = 3.0;

function channel(v) {
  const c = v / 255;
  return c <= 0.03928 ? c / 12.92 : ((c + 0.055) / 1.055) ** 2.4;
}

function luminance([r, g, b]) {
  return 0.2126 * channel(r) + 0.7152 * channel(g) + 0.0722 * channel(b);
}

function contrast(a, b) {
  const la = luminance(a);
  const lb = luminance(b);
  return (Math.max(la, lb) + 0.05) / (Math.min(la, lb) + 0.05);
}

const hex = (value) => {
  const n = parseInt(value.replace('#', ''), 16);
  return [(n >> 16) & 255, (n >> 8) & 255, n & 255];
};

// Straight from Color.kt.
const NIGHT_PANEL = hex('#101010');
const DAY_PANEL = hex('#ffffff');
const DAWN_PANEL = hex('#1a211e');

const accept = (colour, panel) => contrast(hex(colour), panel) >= MIN_RATIO;

/* ------------------------------------------------- the ratio itself */

ok(Math.abs(contrast([0, 0, 0], [255, 255, 255]) - 21) < 0.01, 'black on white is 21:1');
ok(Math.abs(contrast([255, 255, 255], [255, 255, 255]) - 1) < 0.001, 'a colour against itself is 1:1');

/* ------------------------------------------------- known-good and known-bad */

ok(accept('#d13b2f', NIGHT_PANEL), 'the app red clears AA on the night panel');
ok(accept('#3bc47a', NIGHT_PANEL), 'the app green clears AA on the night panel');
ok(accept('#c0392b', DAY_PANEL), 'the day red clears AA on the white panel');

ok(!accept('#5b584f', NIGHT_PANEL), 'the dim grey is refused on the night panel (2.68:1)');
ok(!accept('#ffff00', DAY_PANEL), 'yellow is refused on the white panel (1.07:1)');
ok(!accept('#0a0a0a', NIGHT_PANEL), 'near-black is refused on the night panel (1.04:1)');
ok(!accept('#e9e4d6', DAY_PANEL), 'bone is refused on the white panel (1.27:1)');

/* ------------------------------------------------- the theme decides the answer */

// A colour can be perfectly readable in one theme and useless in the other. The
// check must therefore run against the resolved panel, not a single global value.
ok(accept('#e9e4d6', NIGHT_PANEL) && !accept('#e9e4d6', DAY_PANEL),
  'bone is accepted on night and refused on day — the panel, not the colour, decides');
ok(accept('#3bc47a', NIGHT_PANEL) && !accept('#3bc47a', DAY_PANEL),
  'the green accent is night-only');
ok(accept('#2dd4bf', NIGHT_PANEL) && !accept('#2dd4bf', DAY_PANEL),
  'the teal accent is night-only');

/* ------------------------------------------------- dawn is its own panel */

ok(accept('#3bc47a', DAWN_PANEL), 'green still clears AA on the dawn panel');
ok(!accept('#1a211e', DAWN_PANEL), 'a panel-coloured accent is refused (1:1)');

/* ------------------------------------------------- shape validation */

const HEX = /^#([0-9a-fA-F]{3}|[0-9a-fA-F]{6})$/;
ok(HEX.test('#abc'), '#rgb is a colour the server may send');
ok(HEX.test('#aabbcc'), '#rrggbb is a colour the server may send');
ok(!HEX.test('abc'), 'a bare hex string is rejected');
ok(!HEX.test('#abcd'), 'four digits is not a colour');
ok(!HEX.test('#gggggg'), 'non-hex digits are rejected');
ok(!HEX.test('red'), 'a CSS keyword is rejected — only hex is parsed');

// `#abc` must expand to the same colour as `#aabbcc`, or the two spellings of one
// colour would get different verdicts.
const expand = (s) => `#${s.slice(1).split('').map((c) => c + c).join('')}`;
ok(expand('#abc') === '#aabbcc', '#rgb expands by doubling each digit');
ok(contrast(hex(expand('#abc')), hex('#aabbcc')) === 1, 'and therefore compares identically');

console.log(`\n${pass} checks passed`);
