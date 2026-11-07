/**
 * Unit tests for the article validator — no Worker, no D1, no network.
 *
 *   node test/article.mjs
 *
 * This is the boundary that decides what an admin is allowed to publish, so the
 * cases here are the ones that would otherwise reach a stranger's phone: an
 * unknown block from a newer editor, a `javascript:` link, an image pointed at
 * somebody else's host, a thousand blocks, a `<script>` typed into a paragraph.
 */
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { fileURLToPath } from 'node:url';
import { dirname, join } from 'node:path';
import { validateArticle, ArticleError } from '../src/article.js';

const root = join(dirname(fileURLToPath(import.meta.url)), '..');
const read = (rel) => readFileSync(join(root, rel), 'utf8');

let pass = 0;
const ok = (cond, name) => {
  if (!cond) throw new Error('FAIL ' + name);
  pass++;
  console.log('PASS ' + name);
};
const rejects = (value, name, origin = '') => {
  try {
    validateArticle(value, origin);
  } catch (err) {
    ok(err instanceof ArticleError, name);
    return err;
  }
  throw new Error('FAIL (accepted) ' + name);
};

const ORIGIN = 'https://admin.akhal-teke.ir';

/* --------------------------------------------------------------- empties */

ok(validateArticle(null) === null, 'no article -> null');
ok(validateArticle('') === null, 'empty string -> null');
ok(validateArticle('   ') === null, 'whitespace -> null');
ok(validateArticle(undefined) === null, 'undefined -> null');
rejects('{broken', 'broken JSON is refused');
rejects([], 'an array is not an article');
rejects({ blocks: [] }, 'an empty article is refused rather than stored');

/* --------------------------------------------------------------- a real one */

const minimal = validateArticle({ blocks: [{ type: 'paragraph', text: 'سلام' }] }, ORIGIN);
ok(typeof minimal === 'string', 'a valid article comes back as JSON text');
ok(JSON.parse(minimal).v === 1, 'version is stamped');
ok(JSON.parse(minimal).blocks[0].text === 'سلام', 'Persian text survives');

/* --------------------------------------------------------------- block types */

const everyType = [
  { type: 'heading', text: 'h', level: 3 },
  { type: 'paragraph', text: 'p' },
  { type: 'list', style: 'number', items: ['a'] },
  { type: 'image', url: `${ORIGIN}/api/img/abc`, caption: 'c', aspect: '16:9', fit: 'contain' },
  { type: 'gallery', images: [{ url: '/api/img/abc' }] },
  { type: 'callout', tone: 'warning', title: 't', text: 'x' },
  { type: 'quote', text: 'q', by: 'by' },
  { type: 'stats', items: [{ value: '1', label: 'l', tone: 'up' }] },
  { type: 'linkcard', title: 't', url: 'https://example.com' },
  { type: 'button', label: 'go', action: { type: 'dismiss' } },
  { type: 'divider' },
  { type: 'spacer', size: 'l' },
  { type: 'code', text: 'x=1' },
];
const all = JSON.parse(validateArticle({ blocks: everyType }, ORIGIN));
ok(all.blocks.length === everyType.length, 'every block type the app draws is accepted');
ok(all.blocks.find((b) => b.type === 'image').url === '/api/img/abc',
  'an absolute Worker image is reduced to its path');

/* --------------------------------------------------------------- refusals */

rejects({ blocks: [{ type: 'hologram', text: 'x' }] }, 'unknown block type is a 400, not a silent drop');
rejects({ blocks: [{ type: 'paragraph', text: '<b>bold</b>' }] }, 'HTML in a paragraph is refused');
rejects({ blocks: [{ type: 'paragraph', text: '<script>alert(1)</script>' }] }, 'a script tag is refused');
rejects({ blocks: [{ type: 'paragraph', text: '' }] }, 'an empty paragraph is refused');
rejects({ blocks: [{ type: 'image', url: 'https://evil.example/x.png' }] }, 'a foreign-host image is refused');
rejects({ blocks: [{ type: 'image', url: 'http://example.com/x.png' }] }, 'a non-https image is refused');
rejects({ blocks: [{ type: 'linkcard', title: 't', url: 'http://x.com' }] }, 'an http link card is refused');
rejects({ blocks: [{ type: 'linkcard', title: 't', url: 'javascript:alert(1)' }] }, 'javascript: is refused');
rejects({ blocks: [{ type: 'button', label: 'x', action: { type: 'teleport' } }] }, 'an unknown action is refused');
rejects({ blocks: [{ type: 'button', label: 'x', action: { type: 'route', route: 'admin/secret' } }] },
  'a route the app does not declare is refused');
rejects({ blocks: [{ type: 'image', url: '/api/img/abc', aspect: 'wide' }] }, 'a malformed aspect is refused');
rejects({ blocks: [{ type: 'spacer', size: 'xxl' }] }, 'an unknown spacer size is refused');
rejects({ blocks: [{ type: 'callout', tone: 'purple', text: 'x' }] }, 'an unknown callout tone is refused');
rejects({ cta: [1, 2, 3].map(() => ({ label: 'x', action: { type: 'dismiss' } })), blocks: [{ type: 'divider' }] },
  'a third CTA is refused');

/* --------------------------------------------------------------- caps */

rejects({ blocks: Array.from({ length: 101 }, () => ({ type: 'divider' })) }, 'more than 100 blocks is refused');
ok(JSON.parse(validateArticle({ blocks: Array.from({ length: 100 }, () => ({ type: 'divider' })) })).blocks.length === 100,
  'exactly 100 blocks is allowed');
rejects({ blocks: [{ type: 'code', text: 'x'.repeat(4001) }] }, 'a single over-long block is refused');
rejects({ blocks: Array.from({ length: 20 }, () => ({ type: 'paragraph', text: 'y'.repeat(3900) })) },
  'the 20 000-character budget is enforced');

/* --------------------------------------------------------------- receipts/report shape */

const withOptions = JSON.parse(validateArticle({
  blocks: [{ type: 'divider' }],
  options: { theme: 'light', ctaSticky: false, accent: '#d13b2f' },
}, ORIGIN));
ok(withOptions.options.theme === 'light', 'a known theme is kept');
ok(withOptions.options.ctaSticky === false, 'ctaSticky false is kept');
ok(withOptions.options.accent === '#d13b2f', 'a valid accent is kept');
ok(withOptions.options.showShare === true, 'unset options default to on');

const badAccent = JSON.parse(validateArticle({ blocks: [{ type: 'divider' }], options: { accent: 'red' } }, ORIGIN));
ok(badAccent.options.accent === '', 'a non-hex accent is dropped rather than stored');

/* --------------------------------------------------------------- the app agrees */

// The Worker's route list and the app's must be the same set, or a button saves
// here and does nothing there.
const appModel = read('../app/src/main/java/com/pricealert/dossier/data/admin/ArticleModel.kt');
const appRoutes = new Set([...appModel.matchAll(/^\s+"([a-z/]+)",$/gm)].map((m) => m[1]));
const { ROUTES } = await import('../src/article.js');
ok(appRoutes.size > 0, 'the app route list was found');
ok([...ROUTES].every((route) => appRoutes.has(route)) && [...appRoutes].every((route) => ROUTES.has(route)),
  `the Worker's routes match the app's (${[...ROUTES].join(', ')})`);

console.log(`\n${pass} checks passed`);
