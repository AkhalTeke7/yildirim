/** Run with the preview API and real Chromium, including touch long-press. */
const assert = require('node:assert/strict');
const { spawn } = require('node:child_process');
const { chromium } = require('playwright-core');
let browser, fixture;
(async () => {
  fixture = spawn(process.execPath, ['tools/preview-dashboard.mjs'], { env: { ...process.env, PORT: '18091' }, stdio: ['ignore','pipe','inherit'] });
  await new Promise((ok, fail) => { fixture.stdout.on('data', data => { if (String(data).includes('serving ')) ok(); }); fixture.once('exit', fail); });
  const binary = (await import('@sparticuz/chromium')).default;
  browser = await chromium.launch({ executablePath: await binary.executablePath(), args: binary.args.filter(a => a !== '--single-process') });
  for (const mobile of [false,true]) {
    const page = await browser.newPage({ hasTouch: mobile, viewport: mobile ? {width:390,height:844} : {width:1440,height:900} });
    page.setDefaultTimeout(5000);
    for (const skin of ['index','bento']) {
      const url = `http://127.0.0.1:18091/${skin}.html#`;
      const activate = control => mobile ? control.tap() : control.click();
      await page.goto(url+'/journal');
      const from = page.locator('.journal-date-trigger').first();
      await activate(from);
      const dialog = page.locator('dialog[open]');
      await dialog.getByLabel('Year', {exact:true}).selectOption('2024');
      await dialog.getByLabel('Month', {exact:true}).selectOption('2');
      await activate(dialog.getByRole('button',{name:'2024-02-29',exact:true}));
      assert.match(await from.textContent(), /2024-02-29/);
      await activate(page.locator('.journal-date-trigger').nth(1));
      await dialog.getByLabel('Year',{exact:true}).selectOption('2024');
      await dialog.getByLabel('Month',{exact:true}).selectOption('2');
      assert(await dialog.getByRole('button',{name:'2024-02-28'}).isDisabled());
      await page.keyboard.press('Escape');
      await activate(page.locator(skin === 'bento' ? '.journal-filter-reset' : '.journal-filters__foot button'));
      assert.match(await from.textContent(), /Choose date/);
      await page.evaluate(() => localStorage.setItem('yildirim.chart.pinnedTools', JSON.stringify(['ray','fib','rect'])));
      await page.goto(url+'/markets');
      const chip = name => page.locator(`.chart-pinned-tool[data-tool="${name}"] .chart-pinned-tool__action`);
      await chip('ray').scrollIntoViewIfNeeded();
      await page.waitForTimeout(350); // route entrance
      const center = async n => { const r=await chip(n).boundingBox(); return {x:r.x+r.width/2,y:r.y+r.height/2}; };
      const a=await center('ray'), b=await center('rect');
      if (mobile) {
        const dev = await page.context().newCDPSession(page);
        const touch = (type,pt) => dev.send('Input.dispatchTouchEvent',{type,touchPoints:pt?[pt]:[]});
        await touch('touchStart',a); await page.waitForSelector('.is-reordering'); await touch('touchMove',b); await touch('touchEnd'); await dev.detach();
      } else {
        await page.mouse.move(a.x,a.y); await page.mouse.down(); await page.waitForSelector('.is-reordering'); await page.mouse.move(b.x,b.y); await page.mouse.up();
      }
      assert.deepEqual(await page.evaluate(()=>JSON.parse(localStorage.getItem('yildirim.chart.pinnedTools'))), ['fib','rect','ray']);
      assert.equal(await chip('ray').getAttribute('aria-pressed'),'false');
      await page.reload(); await chip('ray').waitFor();
      assert.equal(await page.locator('.chart-pinned-tool').last().getAttribute('data-tool'),'ray');
      await activate(chip('ray')); assert.equal(await chip('ray').getAttribute('aria-pressed'),'true');
    }
    for (const [route,name] of [['server','Reload'],['news','Refresh calendar']]) {
      await page.goto('http://127.0.0.1:18091/bento.html#/'+route);
      const refresh = page.getByRole('button',{name,exact:true}); await refresh.waitFor();
      assert.equal(await refresh.count(),1);
      if (!mobile) assert(await refresh.evaluate(el => el.closest('.b-desktop-header__actions')?.nextElementSibling.matches('.b-desktop-live')));
      await refresh.click();
    }
    await page.close();
  }
  console.log('OK — custom range, leap day, reset, long-press order, reload persistence and refresh placement across both viewport sizes');
})().catch(e=>{ console.error(e); process.exitCode=1; }).finally(async()=>{await browser?.close();fixture?.kill();});
