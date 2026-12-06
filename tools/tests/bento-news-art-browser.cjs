/** Real CSS geometry, including the inset:0 default that jsdom cannot catch.
 * npm install --no-save --package-lock=false playwright-core @sparticuz/chromium
 * node tools/tests/bento-news-art-browser.cjs
 */
const assert = require('node:assert/strict');
const { createServer } = require('node:http');
const { readFile } = require('node:fs/promises');
const { resolve } = require('node:path');
const { chromium } = require('playwright-core');
(async () => {
  const root = resolve('app/src/main/assets/remote');
  const server = createServer(async (req, res) => {
    try {
      if (req.url === '/') {
        res.setHeader('Content-Type', 'text/html');
        return res.end('<!doctype html><link rel="stylesheet" href="/styles/bento.css"><main></main>');
      }
      const path = resolve(root, '.' + req.url.split('?')[0]);
      if (!path.startsWith(root + '/')) { res.writeHead(403); return res.end(); }
      res.setHeader('Content-Type', path.endsWith('.js') ? 'text/javascript' : path.endsWith('.css') ? 'text/css' : 'application/octet-stream');
      res.end(await readFile(path));
    } catch { res.writeHead(404); res.end(); }
  });
  await new Promise(resolve => server.listen(0, '127.0.0.1', resolve));
  let browser;
  try {
    const executablePath = process.env.CHROMIUM_PATH || await (await import('@sparticuz/chromium')).default.executablePath();
    browser = await chromium.launch({ executablePath, args: ['--no-sandbox'], headless: true });
    const page = await browser.newPage();
    await page.goto(`http://127.0.0.1:${server.address().port}`);
    await page.evaluate(async () => {
      const { tile, el } = await import('/js/bento/kit.js');
      for (let i = 0; i < 80; i++) document.querySelector('main').append(tile({ art: 'news', class: 'b-news-event', wide: true, tone: 'plum' },
        el('h3', { text: `Economic event ${i}` })));
    });
    await page.addStyleTag({ content: '.b-news-event {height:220px;margin:12px 0;width:100%;box-sizing:border-box;} body{margin:0;padding:4px;}' });
    for (const width of [320, 390, 720, 1298, 1920]) {
      await page.setViewportSize({ width, height: 900 });
      const boxes = await page.locator('.b-news-event').evaluateAll(cards => cards.map(card => {
        const rect = node => node.getBoundingClientRect().toJSON();
        return { card: rect(card), marks: [...card.querySelectorAll('.b-motif')].map(rect) };
      }));
      const placements = new Set();
      for (const { card, marks } of boxes) {
        assert.equal(marks.length, 2);
        const [a, b] = marks;
        for (const m of marks) {
          assert(m.width > 0 && m.height > 0);
          assert(m.left >= card.left && m.right <= card.right + 1 && m.top >= card.top && m.bottom <= card.bottom + 1, `${width}: contained`);
        }
        assert(a.right <= b.left || b.right <= a.left || a.bottom <= b.top || b.bottom <= a.top, `${width}: ornaments must not overlap`);
        placements.add(`${Math.round((a.left-card.left)/card.width*100)},${Math.round((a.top-card.top)/card.height*100)}`);
      }
      assert(placements.size >= 4, `${width}: placement varies between cards`);
    }
    console.log('OK — news artwork has non-overlapping, varied, contained boxes at phone and desktop widths');
  } finally {
    await browser?.close();
    await new Promise(resolve => server.close(resolve));
  }
})().catch(error => { console.error(error); process.exitCode = 1; });
