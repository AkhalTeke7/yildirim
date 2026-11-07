/**
 * The article editor, in a DOM.
 *
 *   npm install --no-save --package-lock=false jsdom
 *   node test/editor.mjs
 *
 * The panel is where articles are written, so the two things that matter are that
 * the blocks an admin typed are what gets sent, and that a half-filled block is
 * refused *here* — naming the field — instead of as an opaque 400 from the Worker
 * (or, worse, dropped silently and published missing its screenshot).
 */
import { JSDOM } from 'jsdom';

const dom = new JSDOM(`<!doctype html><body><div id="articleEditor"></div></body>`, { url: 'https://admin.example/' });
globalThis.window = dom.window;
globalThis.document = dom.window.document;
globalThis.Node = dom.window.Node;
globalThis.HTMLElement = dom.window.HTMLElement;

const { installArticleEditor } = await import('../public/article-editor.js');
const { document } = dom.window;
const $ = (id) => document.getElementById(id);
const el = (tag, props = {}, ...kids) => {
  const n = document.createElement(tag);
  for (const [k, v] of Object.entries(props)) {
    if (k === 'class') n.className = v;
    else if (k.startsWith('on')) n.addEventListener(k.slice(2), v);
    else if (v !== false) n.setAttribute(k, v);
  }
  for (const kid of kids.flat()) n.append(kid instanceof dom.window.Node ? kid : document.createTextNode(kid ?? ''));
  return n;
};
let pass = 0;
const ok = (c, n) => { if (!c) throw new Error('FAIL ' + n); pass++; console.log('PASS ' + n); };

const editor = installArticleEditor({ post: async () => ({}), guard: async (f) => f(), el, toast: () => {}, $, document });

ok($('articleEditor').querySelector('.ae'), 'the editor mounts');
ok($('articleEditor').querySelectorAll('.ae-add option').length === 13, '13 block types offered');
ok(editor.value() === null, 'an untouched editor sends no article');

// Add a paragraph block, type into it.
const select = $('articleEditor').querySelector('.ae-add');
select.value = 'paragraph';
[...$('articleEditor').querySelectorAll('button')].find((b) => b.textContent.includes('افزودن')).click();
const rows = $('articleEditor').querySelectorAll('.ae-row');
ok(rows.length === 1, 'a block row appears');
const field = rows[0].querySelector('textarea');
field.value = 'متن آزمایشی';
field.dispatchEvent(new dom.window.Event('input'));

const built = editor.value();
ok(built && built.blocks.length === 1, 'the block is in the payload');
ok(built.blocks[0].type === 'paragraph' && built.blocks[0].text === 'متن آزمایشی', 'and carries the typed text');

// Reorder and delete.
[...rows[0].querySelectorAll('button')].find((b) => b.textContent === '↑').click();
ok($('articleEditor').querySelectorAll('.ae-row').length === 1, 'moving the only block is a no-op, not a crash');

// An empty new block is dropped (the admin just opened the row)...
select.value = 'image';
[...$('articleEditor').querySelectorAll('button')].find((b) => b.textContent.includes('افزودن')).click();
const paragraphsOnly = editor.value();
ok(paragraphsOnly && paragraphsOnly.blocks.length === 1 && paragraphsOnly.blocks[0].type === 'paragraph',
  'a completely empty block is dropped, the filled one is kept');

// ...but a block that was started and not finished is an error, not silence.
const imageRow = [...$('articleEditor').querySelectorAll('.ae-row')].at(-1);
const caption = [...imageRow.querySelectorAll('input')].find((i) => i.getAttribute('dir') !== 'ltr' && i.type === 'text');
caption.value = 'نمودار هفتگی';
caption.dispatchEvent(new dom.window.Event('input'));
let refused = '';
try { editor.value(); } catch (e) { refused = e.message; }
ok(refused.includes('عکس'), 'a caption with no picture is caught in the panel: ' + refused);
[...imageRow.querySelectorAll('button')].find((b) => b.textContent === '✕').click();

// A CTA with a route action built from the UI.
[...$('articleEditor').querySelectorAll('button')].find((b) => b.textContent === '+ دکمه').click();
const ctaBox = $('articleEditor').querySelector('.ae-cta');
const labelInput = ctaBox.querySelector('input[type=text]');
labelInput.value = 'بازکردن ژورنال';
labelInput.dispatchEvent(new dom.window.Event('input'));
const actionSelect = ctaBox.querySelectorAll('select')[1];
actionSelect.value = 'route';
actionSelect.dispatchEvent(new dom.window.Event('change'));
ok(ctaBox.textContent.includes('journal') || ctaBox.querySelector('input[dir=ltr]'), 'choosing a route action shows its field');

const withCta = editor.value();
ok(withCta.cta.length === 1 && withCta.cta[0].action.type === 'route', 'the CTA is in the payload');

// Reset clears everything.
editor.reset();
ok(editor.value() === null, 'reset returns the editor to empty');

console.log(`\n${pass} checks passed`);
