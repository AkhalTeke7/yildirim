/** Analysis calendar and equity statistics with the real Bento CSS.
 * npm install --no-save --package-lock=false playwright-core @sparticuz/chromium
 * node tools/tests/analysis-phone-visual-browser.cjs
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
    for (const width of [320,390,430,1568]) {
      await page.setViewportSize({width,height:900});
      await page.reload();
      await page.evaluate(async()=>{
        document.querySelector('main').className='b-app';
        const {api}=await import('/js/api.js');
        const analysis=(await import('/js/bento/views/analysis.js')).default;
        api.get=async path=>path.includes('/trades')?{trades:[]}:path.includes('/folders')?{folders:[]}:path.includes('/strategies')?{strategies:[]}:path.includes('/pairs')?{pairs:[]}:{daily:[]};
        window.analysisView=await analysis({parts:['calendar'],on(){return ()=>{}},go(){},toast(){}});
        document.querySelector('main').append(window.analysisView.node);
      });
      const cal=await page.locator('.b-calendar').boundingBox();
      const shell=await page.locator('.b-app').boundingBox();
      if(width<=600) {
        assert(Math.abs(cal.x-shell.x)<2 && Math.abs(cal.width-shell.width)<2,'calendar reclaims both handset gutters');
        const board=await page.locator('.b-calendar__board').evaluate(e=>({radius:getComputedStyle(e).borderRadius,bg:getComputedStyle(e).backgroundColor}));
        assert.equal(board.radius,'0px'); assert.equal(board.bg,'rgba(0, 0, 0, 0)');
        assert(await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth),'no page overflow');
      }
      await page.getByRole('tab',{name:'Overview',exact:true}).click();
      assert.equal(await page.locator('.b-equity__heading').count(),0,'redundant heading is removed');
      const rows=page.locator('.b-equity-summary__row');
      assert.equal(await rows.count(),3);
      const glass=await rows.first().evaluate(e=>({font:parseFloat(getComputedStyle(e).fontSize),radius:getComputedStyle(e).borderRadius,bg:getComputedStyle(e).backgroundColor}));
      assert(glass.font>=14); assert.notEqual(glass.radius,'0px'); assert.notEqual(glass.bg,'rgba(0, 0, 0, 0)');
      await page.evaluate(()=>window.analysisView.dispose());
    }
    console.log('OK — calendar full-width/frameless on phones, no overflow; three glass stats with larger type and no redundant chart heading');
  } finally {
    await browser?.close();
    await new Promise(resolve => server.close(resolve));
  }
})().catch(error => { console.error(error); process.exitCode = 1; });
