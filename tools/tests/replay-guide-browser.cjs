/** Replay guide containment with the real Bento CSS.
 * npm install --no-save --package-lock=false playwright-core @sparticuz/chromium
 * node tools/tests/replay-guide-browser.cjs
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
    for (const width of [320,390,768,945,1568]) for (const dir of ['ltr','rtl']) {
      await page.setViewportSize({width,height:900});
      await page.evaluate(({dir})=>{
        document.documentElement.dir=dir;
        document.querySelector('main').innerHTML=`<section style="margin:24px;padding:24px;border:1px solid #555;max-width:900px;box-sizing:border-box"><div class="b-title-row b-replay-title-row"><h1 class="b-title">Historical replay · OANDA:XAUUSD</h1><div class="b-replay-help"><button class="b-replay-help__btn" aria-label="Replay guide">?</button><div class="b-replay-help__popover" role="tooltip"><div class="b-replay-help__head">REPLAY GUIDE · UTC−5<button>×</button></div><p>Download archive history, then open replay. This guide should remain inside the sheet.</p></div></div></div><p>Archive controls</p></section>`;
      },{dir});
      const noOverflow=()=>page.evaluate(()=>document.documentElement.scrollWidth<=document.documentElement.clientWidth);
      assert(await noOverflow(),`${width}/${dir}: closed guide must not create horizontal scrolling`);
      const guide=page.locator('.b-replay-help__popover');
      assert.equal(await guide.isVisible(),false);
      await page.getByRole('button',{name:'Replay guide'}).hover();
      assert(await guide.isVisible(),'hover shows guide without horizontal scrolling first');
      const bounds=await guide.boundingBox();
      const row=await page.locator('.b-replay-title-row').boundingBox();
      assert(bounds.x>=row.x-1 && bounds.x+bounds.width<=row.x+row.width+1,`${width}/${dir}: guide fits title row`);
      assert(await noOverflow(),`${width}/${dir}: visible guide must not create horizontal scrolling`);
      await guide.hover();
      assert(await guide.isVisible(),'pointer can enter the guide without a hover gap');
      await page.mouse.move(0,890);
      await page.getByRole('button',{name:'Replay guide'}).focus();
      assert(await guide.isVisible(),'keyboard focus opens guide too');
    }
    console.log('OK — replay guide stays within its sheet, with no horizontal overflow before/after hover or focus, LTR/RTL at 320/390/768/945/1568px');
  } finally {
    await browser?.close();
    await new Promise(resolve => server.close(resolve));
  }
})().catch(error => { console.error(error); process.exitCode = 1; });
