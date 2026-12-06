/** Real plan-title field geometry; shared column flex and SVG gauge regression.
 * npm install --no-save --package-lock=false playwright-core @sparticuz/chromium
 * node tools/tests/bento-checklist-visual-browser.cjs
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
      const { api } = await import('/js/api.js');
      const checklist = (await import('/js/bento/views/checklist.js')).default;
      api.get = async () => ({setup:'Golden-Strategy', groups:[{id:'risk',title:'Risk',items:[]}], total:0,done:0,remaining:0});
      window.view = await checklist({toast(){},on(){return ()=>{}}});
      document.querySelector('main').append(window.view.node);
      document.querySelector('.b-check-plan__edit-title').click();
    });
    for (const width of [320, 390, 768, 1568]) {
      await page.setViewportSize({ width, height: 900 });
      const field = page.locator('.b-plan-editor .b-field');
      const box = await field.boundingBox();
      assert(box.height >= 44 && box.height <= 90, `${width}: compact title field, got ${box.height}`);
      const badge = await field.locator('svg').boundingBox();
      assert(badge.width >= 20 && badge.width <= 24, 'crisp, unscaled pencil icon');
      assert.equal(await field.locator('svg.b-icon-badge').count(), 0, 'no decorative seal on a simple title input');
      assert.equal(await page.locator('.b-plan-editor .b-field__label').count(), 1, 'one title label, no duplicate headings');
      assert(await page.locator('.b-plan-editor').evaluate(e => e.scrollWidth <= e.clientWidth + 1), 'no horizontal overflow');
    }
    await page.evaluate(async () => {
      const {el,input} = await import('/js/bento/kit.js');
      const form = el('section',{id:'column-fields',style:'display:flex;flex-direction:column;gap:12px'},
        input({label:'Name'}),input({label:'Symbol'}));
      document.querySelector('main').append(form);
    });
    for (const box of await page.locator('#column-fields > .b-field').evaluateAll(nodes=>nodes.map(e=>e.getBoundingClientRect().height))) {
      assert(box < 100, 'shared fields do not inherit a 220px vertical flex basis');
    }
    const gauges = await page.evaluate(async () => {
      const { dossierMotif } = await import('/js/bento/dossier-art.js');
      const source = await (await fetch('/js/bento/views/checklist.js')).text();
      return [
        { path: source.match(/M80 180A90 90 0 0 1 215[^']+/)[0], needle: source.match(/M170 180 208[^']+/)[0], hub: [170,180], radius:90 },
        { path: dossierMotif('risk').querySelectorAll('path')[1].getAttribute('d'), needle:dossierMotif('risk').querySelectorAll('path')[2].getAttribute('d'), hub:[70,76], radius:55 }
      ];
    });
    for (const gauge of gauges) {
      const endpoint = gauge.path.split(' ').slice(-2).map(Number);
      const needle = gauge.needle.replace('M','').split(' ').map(Number);
      const [cx,cy] = gauge.hub;
      assert.equal(needle[0],cx); assert.equal(needle[1],cy);
      assert(Math.abs(Math.hypot(endpoint[0]-cx,endpoint[1]-cy)-gauge.radius)<.01,'active arc shares the dial centre');
      const a = Math.atan2(endpoint[1]-cy,endpoint[0]-cx);
      const b = Math.atan2(needle[3]-cy,needle[2]-cx);
      assert(Math.abs(a-b)<.001,'active arc ends on the needle bearing');
    }
    console.log('OK — real plan editor at 320/390/768/1568px: compact field, crisp pencil, single label; shared column fields no longer stretch');
  } finally {
    await browser?.close();
    await new Promise(resolve => server.close(resolve));
  }
})().catch(error => { console.error(error); process.exitCode = 1; });
