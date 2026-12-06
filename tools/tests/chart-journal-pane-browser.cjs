/** Exercise the chart-to-journal handoff through both actual dashboard shells. */
const assert = require('node:assert/strict');
const {spawn} = require('node:child_process');
const {chromium} = require('playwright-core');
let browser, server;
(async () => {
  const base = 'http://127.0.0.1:18098';
  server = spawn(process.execPath, ['tools/preview-dashboard.mjs'], {env:{...process.env,PORT:'18098'}});
  await new Promise((resolve,reject) => { server.stdout.on('data', d => { if (String(d).includes('serving ')) resolve(); }); server.once('exit',reject); });
  const binary = (await import('@sparticuz/chromium')).default;
  browser = await chromium.launch({executablePath:await binary.executablePath(),args:binary.args.filter(a=>a!=='--single-process')});
  for (const skin of ['index','bento']) {
    const page = await browser.newPage({viewport:{width:1440,height:900}});
    page.setDefaultTimeout(7500);
    const post = (path,data) => page.request.post(base+'/api/markets/'+path,{data});
    await post('panes/layout',{layout:'split-v'});
    await post('chart/open',{symbol:'XAUUSD',interval:'5'});
    await post('panes/open',{index:1,symbol:'EURUSD',interval:'30'});
    await page.goto(`${base}/${skin}.html#/markets`);
    await page.locator('.chart-grid[data-layout="split-v"] [data-pane="1"] canvas').waitFor();
    const send = page.getByRole('button',{name:'Send to journal',exact:true});
    const pin = page.getByRole('button',{name:'Pin to journal',exact:true});
    await send.click();
    assert.equal(await pin.count(),0);
    await page.getByRole('button',{name:'Cancel',exact:true}).click();
    assert.equal(await pin.count(),0);
    await send.click();
    const expected = await page.locator('[data-pane="1"] canvas').first().evaluate(canvas => {
      const png = canvas.toDataURL(); canvas.toDataURL = () => png; return png;
    });
    await page.getByRole('button',{name:/Chart 2 · EURUSD · 30M/}).click();
    const posted = page.waitForRequest(r=>r.method()==='POST' && r.url().endsWith('/api/journal/trades'));
    await pin.click();
    const payload = (await posted).postDataJSON();
    assert.equal(payload.timeframe,'30M');
    assert.match(payload.pair,/EUR.*USD/);
    assert(payload.images[0].src === expected, 'the cover must be the selected canvas, not the whole grid');
    await post('panes/layout',{layout:'single'});
    await page.reload(); await page.locator('.chart-grid[data-layout="single"]').waitFor();
    await send.click(); await pin.waitFor();
    assert.equal(await page.locator('.journal-pane-picker').count(),0);
    console.log(`${skin}: split selection, cancel, selected pane payload and direct single-chart send OK`);
    await page.close();
  }
})().catch(e=>{console.error(e);process.exitCode=1}).finally(async()=>{await browser?.close();server?.kill()});
