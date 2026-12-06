/** Browser coverage for shared named confirmation controls.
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
    for (const skin of ['classic', 'bento']) {
      await page.setContent('<!doctype html><main></main>');
      const stylesheet = skin === 'classic' ? '/styles/dossier.css' : '/styles/bento.css';
      await page.addStyleTag({ url: `http://127.0.0.1:${server.address().port}${stylesheet}` });
      await page.addStyleTag({ content: 'body{margin:0;padding:10px;} main{max-width:560px;min-width:0;} *{box-sizing:border-box;}' });
      await page.evaluate(async skin => {
        const { DEFAULT_CONFIRMATION_CONFIG, buildConfirmationFields } = await import('/js/alert-condition.js');
        const { bentoConfirmation } = await import('/js/bento/confirmation.js');
        const draft = { confirmationMode: 'mss1m', confirmationConfig: { ...DEFAULT_CONFIRMATION_CONFIG,
          enableFvg: true, enableIfvg: true, enableRsi: true, enableCandle: true } };
        const form = skin === 'classic' ? buildConfirmationFields(draft) : bentoConfirmation(draft).node;
        document.querySelector('main').append(form);
        window.testDraft = draft;
      }, skin);
      for (const width of [320, 390, 720, 1298]) {
        await page.setViewportSize({ width, height: 900 });
        for (const label of ['MSS sensitivity', 'Minimum FVG size', 'Minimum iFVG size', 'RSI response', 'RSI confirmation', 'Candle pattern']) {
          const selects = page.locator(`select[aria-label="${label}"]`);
          assert(await selects.count() > 0);
          for (const select of await selects.all()) {
            if (!await select.isVisible()) continue;
            const box = await select.boundingBox();
            assert(box.width > 60 && box.x >= 0 && box.x + box.width <= width, `${skin}/${width}/${label}: control fits`);
          }
        }
      }
      await page.locator('select[aria-label="Minimum FVG size"]').last().selectOption('Very large');
      assert.equal(await page.evaluate(() => window.testDraft.confirmationConfig.minFvgAtr), 1);
      await page.locator('select[aria-label="Candle pattern"]').selectOption('Pin bar');
      assert.equal(await page.evaluate(() => window.testDraft.confirmationConfig.candlePattern), 'pin');
      await page.locator('select[aria-label="MSS sensitivity"]').selectOption('Strict');
      assert.equal(await page.evaluate(() => window.testDraft.confirmationConfig.pivotLength), 8);
    }
    console.log('OK — named confirmation controls fit phone/desktop widths in Classic/Bento and mutate real drafts');
  } finally {
    await browser?.close();
    await new Promise(resolve => server.close(resolve));
  }
})().catch(error => { console.error(error); process.exitCode = 1; });
