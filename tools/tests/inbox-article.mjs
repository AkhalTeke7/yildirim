/**
 * Run: npm install --no-save --package-lock=false jsdom
 *       node --experimental-default-type=module tools/tests/inbox-article.mjs
 *
 * The inbox article is the first place where the admin panel decides what an app
 * screen draws. That makes the parser the security boundary: it runs on whatever
 * the Worker sends, on a device, and a crash there is an inbox that will not open
 * until the message expires.
 *
 * These tests write the hostile cases out — broken JSON, a block type from a
 * future build, an action nobody implements, a non-https link, an image on
 * somebody else's host, a payload far over the cap — and assert that each one
 * degrades into "this piece is missing", never into a throw or an unsafe element.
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

const dom = new JSDOM('<!doctype html><body></body>', { url: 'https://admin.example.workers.dev/' });
const { window } = dom;
globalThis.window = window;
globalThis.document = window.document;
globalThis.CustomEvent = window.CustomEvent;

const { parseArticle, articleModal, workerImageUrl, workerImageSrc } = await import('../../app/src/main/assets/remote/js/views/inbox-article.js');

const ORIGIN = 'https://admin.example.workers.dev';

/* ------------------------------------------------- parsing is never fatal */

ok(parseArticle(null) === null, 'absent article -> null (fallback path)');
ok(parseArticle('') === null, 'empty article -> null');
ok(parseArticle('{not json') === null, 'broken JSON -> null, not a throw');
ok(parseArticle('[]') === null, 'JSON array instead of object -> null');
ok(parseArticle('null') === null, 'JSON null -> null');
ok(parseArticle('{}') === null, 'empty object -> null, so the sheet falls back');

{
  const article = parseArticle({
    v: 1,
    blocks: [{ type: 'paragraph', text: 'hello' }],
  });
  ok(article?.blocks.length === 1, 'minimum viable article parses');
}

/* ------------------------------------------------- unknown things are dropped */

{
  const article = parseArticle(JSON.stringify({
    blocks: [
      { type: 'paragraph', text: 'kept' },
      { type: 'hologram', text: 'from a newer build' },
      { type: 'paragraph', text: 'also kept' },
    ],
  }));
  ok(article.blocks.length === 2, 'unknown block type is skipped, neighbours survive');
  ok(article.blocks.every((b) => b.type === 'paragraph'), 'no placeholder block is invented');
}

{
  // Every block type the spec lists must survive a round trip, or "the server
  // controls the article" is not true for that type.
  const types = ['heading', 'paragraph', 'list', 'image', 'gallery', 'callout', 'quote',
    'stats', 'linkcard', 'button', 'divider', 'spacer', 'code'];
  const article = parseArticle({
    blocks: [
      { type: 'heading', text: 'h', level: 3 },
      { type: 'paragraph', text: 'p' },
      { type: 'list', style: 'number', items: ['a', 'b'] },
      { type: 'image', url: `${ORIGIN}/api/img/1`, caption: 'c', aspect: '16:9', fit: 'contain' },
      { type: 'gallery', images: [{ url: `${ORIGIN}/api/img/2`, caption: 'g' }] },
      { type: 'callout', tone: 'warning', title: 't', text: 'x' },
      { type: 'quote', text: 'q', by: 'someone' },
      { type: 'stats', items: [{ value: '1', label: 'l', tone: 'up' }] },
      { type: 'linkcard', title: 't', subtitle: 's', url: 'https://example.com/x' },
      { type: 'button', label: 'go', action: { type: 'dismiss' } },
      { type: 'divider' },
      { type: 'spacer', size: 'l' },
      { type: 'code', text: 'let a = 1;' },
    ],
  }, { workerOrigin: ORIGIN });
  ok(article.blocks.length === types.length, `all ${types.length} block types parse`);
  ok(article.blocks.map((b) => b.type).join() === types.join(), 'and keep the server’s order');
}

/* ------------------------------------------------- actions are whitelisted */

{
  const article = parseArticle({
    cta: [
      { label: 'Read more', action: { type: 'url', url: 'https://example.com/a' } },
      { label: 'Journal', action: { type: 'route', route: 'journal' } },
    ],
    blocks: [
      { type: 'button', label: 'Bad', action: { type: 'url', url: 'http://insecure.example' } },
      { type: 'button', label: 'Script', action: { type: 'url', url: 'javascript:alert(1)' } },
      { type: 'button', label: 'Nowhere', action: { type: 'route', route: 'admin/secret' } },
      { type: 'button', label: 'Future', action: { type: 'teleport' } },
      { type: 'button', label: 'Fine', action: { type: 'update' } },
    ],
  });

  ok(article.cta.length === 2, 'both valid CTAs parse');
  ok(article.cta[0].action.type === 'url', 'https CTA stays a url action');
  ok(article.cta[1].action.route === 'journal', 'whitelisted route survives');

  const labels = article.blocks.filter((b) => b.type === 'button').map((b) => b.label);
  ok(!labels.includes('Bad'), 'http:// link drops the button');
  ok(!labels.includes('Script'), 'javascript: link drops the button');
  ok(!labels.includes('Nowhere'), 'a route the nav host does not declare drops the button');
  ok(!labels.includes('Future'), 'an unknown action type drops the button');
  ok(labels.includes('Fine'), 'a known action survives — the drops are not blanket');
}

{
  const article = parseArticle({
    cta: [
      { label: '1', action: { type: 'dismiss' } },
      { label: '2', action: { type: 'dismiss' } },
      { label: '3', action: { type: 'dismiss' } },
    ],
    blocks: [{ type: 'paragraph', text: 'x' }],
  });
  ok(article.cta.length === 2, 'a third CTA is dropped: only two fit a sticky bar');
}

/* ------------------------------------------------- images stay on the Worker */

{
  const article = parseArticle({
    hero: { imageUrl: 'https://evil.example/tracker.png' },
    blocks: [
      { type: 'image', url: 'https://evil.example/x.png' },
      { type: 'image', url: `${ORIGIN}/api/img/ok` },
      { type: 'gallery', images: [{ url: 'https://evil.example/y.png' }] },
      { type: 'gallery', images: [{ url: `${ORIGIN}/api/img/ok2` }] },
      { type: 'linkcard', title: 't', url: 'https://example.com', iconUrl: 'https://evil.example/i.png' },
    ],
  }, { workerOrigin: ORIGIN });
  ok(!article.hero, 'a hero on a foreign host is dropped entirely');
  ok(article.blocks.filter((b) => b.type === 'image').length === 1, 'foreign image block dropped, Worker image kept');
  ok(article.blocks.filter((b) => b.type === 'gallery').length === 1, 'foreign gallery dropped');
  ok(article.blocks.find((b) => b.type === 'linkcard').iconUrl.endsWith('/api/img/ok2') === false, 'icon handled separately');
}

/* -------------------------------------------- the shape the Worker actually sends */

// The Worker stores `/api/img/<token>` — a path, not a URL — and that is what
// reaches both clients. Rejecting it would drop every picture the panel uploaded.
{
  const article = parseArticle({
    hero: { imageUrl: '/api/img/a535aabcb495e1798cce6a9f' },
    blocks: [
      { type: 'image', url: '/api/img/a535aabcb495e1798cce6a9f' },
      { type: 'gallery', images: [{ url: '/api/img/bbbbbbbbbbbbbbbbbbbbbbbb' }] },
    ],
  }, { workerOrigin: ORIGIN });
  ok(article.hero?.imageUrl === '/api/img/a535aabcb495e1798cce6a9f', 'a relative Worker image path is kept for the hero');
  ok(article.blocks.filter((b) => b.type === 'image').length === 1, 'and for an image block');
  ok(article.blocks.filter((b) => b.type === 'gallery').length === 1, 'and for a gallery');
}

{
  const article = parseArticle({ hero: { imageUrl: 'https://admin.akhal-teke.ir/api/img/default_origin' } });
  ok(article.hero?.imageUrl.endsWith('/api/img/default_origin'), 'default origin is the Worker, not the phone dashboard');
}

{
  const article = parseArticle({
    hero: { imageUrl: '//evil.example/x.png' },
    blocks: [{ type: 'image', url: '/api/img/../../etc/passwd' }, { type: 'image', url: '/other/path.png' }],
  }, { workerOrigin: ORIGIN });
  ok(article?.hero == null, 'a protocol-relative host is not a path');
  ok((article?.blocks ?? []).length === 0, 'a traversal attempt and a non-image path are both refused');
}

/* Both document types resolve through the authenticated phone image relay.
 * Its native loader rejects redirects; no pairing token is sent to the Worker. */
{
  globalThis.localStorage = window.localStorage;
  localStorage.setItem('yildirim.remote.token', 'paired-token');
  ok(workerImageUrl('/api/img/valid_12-A', ORIGIN) === `${ORIGIN}/api/img/valid_12-A`, 'relative image resolves against Worker origin');
  ok(workerImageUrl(`${ORIGIN}/api/img/valid_12-A`, ORIGIN) === `${ORIGIN}/api/img/valid_12-A`, 'absolute Worker image remains valid');
  for (const invalid of [
    'https://evil.example/api/img/id', `${ORIGIN}.evil.example/api/img/id`,
    `${ORIGIN}/api/redirect/id`, `${ORIGIN}/api/img/id?next=https://evil.example`,
    `${ORIGIN}/api/img/id#fragment`, `${ORIGIN}/api/img/id/more`, '//evil.example/api/img/id',
    '/api/img/../id', '/api/img/id?url=https://evil.example', 'data:image/png;base64,AAAA',
    'https://user:pass@admin.example.workers.dev/api/img/id',
  ]) ok(workerImageUrl(invalid, ORIGIN) === '', `unsafe image refused: ${invalid}`);
  const proxy = workerImageSrc('/api/img/valid_12-A', ORIGIN);
  ok(proxy === '/api/inbox/image/valid_12-A?token=paired-token', 'image points to paired phone relay, not Worker');
  ok(workerImageSrc('https://evil.example/api/img/id', ORIGIN) === '', 'an invalid source never becomes a relay URL');
  localStorage.removeItem('yildirim.remote.token');
}

/* ------------------------------------------------- caps and truncation */

{
  const blocks = Array.from({ length: 250 }, (_, i) => ({ type: 'paragraph', text: `p${i}` }));
  const article = parseArticle({ blocks });
  ok(article.blocks.length <= 100, `the 100-block cap holds (got ${article.blocks.length})`);
}

{
  const huge = 'x'.repeat(80_000);
  const article = parseArticle({ blocks: [{ type: 'paragraph', text: huge }] });
  ok(article.blocks[0].text.length <= 4000, 'one paragraph is clipped, not echoed whole');
}

{
  const many = Array.from({ length: 40 }, () => ({ type: 'paragraph', text: 'y'.repeat(2000) }));
  const article = parseArticle({ blocks: many });
  const total = article.blocks.reduce((sum, b) => sum + JSON.stringify(b).length, 0);
  ok(total <= 21_000, `total payload is capped near 20k chars (got ${total})`);
}

{
  const article = parseArticle({
    blocks: [{ type: 'spacer', size: 'xxxxl' }],
  });
  ok(article.blocks[0].size === 'm', 'an unknown spacer size falls back instead of breaking layout');
}

/* ------------------------------------------------- options and direction */

{
  const article = parseArticle({
    lang: 'fa',
    dir: 'rtl',
    options: { theme: 'neon', ctaSticky: false, showShare: false },
    blocks: [{ type: 'paragraph', text: 'سلام' }],
  });
  ok(article.dir === 'rtl', 'rtl is honoured');
  ok(article.options.theme === 'auto', 'an unknown theme falls back to auto');
  ok(article.options.ctaSticky === false, 'explicit false is respected, not defaulted away');
  ok(article.options.showShare === false, 'showShare false is respected');
}

/* ------------------------------------------------- rendering never uses innerHTML */

{
  const item = {
    id: 7,
    title: 'Hello <img src=x onerror=alert(1)>',
    body: 'b',
    level: 'warning',
    url: '',
    imageUrl: '',
    publishedAt: 1_700_000_000,
    read: false,
    article: JSON.stringify({
      lead: '<script>alert(1)</script>',
      blocks: [
        { type: 'paragraph', text: '<b>not bold</b>' },
        { type: 'heading', text: '<script>x</script>' },
        { type: 'callout', tone: 'info', title: '<img>', text: 'safe' },
        { type: 'quote', text: '<i>q</i>' },
        { type: 'code', text: '<script>y()</script>' },
        { type: 'list', items: ['<script>z</script>'] },
      ],
    }),
  };
  const panel = articleModal(item, { workerOrigin: ORIGIN });
  const overlay = panel.node;
  ok(overlay.querySelectorAll('script').length === 0, 'no <script> element is ever created from content');
  ok(overlay.querySelectorAll('img[src="x"]').length === 0, 'no <img> from an injected string');
  ok(overlay.querySelector('.article__paragraph').textContent.includes('<b>not bold</b>'),
    'markup in a paragraph is shown as literal text, not parsed');
  ok(overlay.querySelector('.article__title').textContent.includes('<img'),
    'the title is text, not markup');
  panel.close();
}

/* ------------------------------------------------- links carry rel=noopener */

{
  const item = {
    id: 9, title: 't', body: '', level: 'info', url: '', imageUrl: '', publishedAt: 0, read: false,
    article: JSON.stringify({
      blocks: [{ type: 'linkcard', title: 'Card', subtitle: 's', url: 'https://example.com/a' }],
    }),
  };
  const panel = articleModal(item, { workerOrigin: ORIGIN });
  const link = panel.node.querySelector('.article__linkcard');
  ok(link?.getAttribute('rel') === 'noopener noreferrer', 'external link cards use rel=noopener noreferrer');
  ok(link?.getAttribute('target') === '_blank', 'and open in a new tab');
  panel.close();
}

/* ------------------------------------------------- fallback for legacy messages */

{
  const legacy = {
    id: 3,
    title: 'Scheduled maintenance',
    body: 'Tonight 22:00 UTC.',
    level: 'info',
    url: 'https://example.com/status',
    imageUrl: '',
    publishedAt: 1_700_000_000,
    read: true,
    article: '',
  };
  const panel = articleModal(legacy, { workerOrigin: ORIGIN });
  const overlay = panel.node;
  ok(overlay.querySelector('.article__paragraph')?.textContent === 'Tonight 22:00 UTC.',
    'a message with no article still shows its body');
  const buttons = [...overlay.querySelectorAll('.article__cta .button')].map((b) => b.textContent.trim());
  ok(buttons.includes('Open link'), 'and its link becomes the article’s button');
  panel.close();
}

{
  const noLink = { id: 4, title: 'Note', body: 'Just text.', level: 'info', url: '', imageUrl: '', publishedAt: 0, read: false, article: '' };
  const panel = articleModal(noLink, { workerOrigin: ORIGIN });
  ok(panel.node.querySelectorAll('.article__cta').length === 0, 'no link, no empty button row');
  panel.close();
}

/* ------------------------------------------------- a critical message reads as one */

{
  const item = {
    id: 11, title: 'Outage', body: '', level: 'critical', url: '', imageUrl: '', publishedAt: 0, read: false,
    article: JSON.stringify({ blocks: [{ type: 'paragraph', text: 'down' }] }),
  };
  const panel = articleModal(item, { workerOrigin: ORIGIN });
  ok(panel.node.querySelector('.article--critical'), 'critical level reaches the DOM as its own class');
  panel.close();
}

console.log(`\n${pass} checks passed`);
