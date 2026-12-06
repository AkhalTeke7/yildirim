/** Browser regression for the shared Classic/Bento chart and the empty Bento journal.
 * npm install --no-save --package-lock=false playwright-core @sparticuz/chromium
 * node tools/tests/responsive-chart-journal-browser.cjs
 */
const assert = require('node:assert/strict');
const { spawn } = require('node:child_process');
const { chromium } = require('playwright-core');
let server, browser;
(async () => {
  server = spawn(process.execPath, ['tools/preview-dashboard.mjs'], { env: { ...process.env, PORT: '18086' }, stdio: ['ignore', 'pipe', 'inherit'] });
  await new Promise((resolve, reject) => {
    const timer = setTimeout(() => reject(Error('preview timeout')), 15000);
    server.stdout.on('data', (data) => { if (String(data).includes('serving ')) { clearTimeout(timer); resolve(); } });
    server.once('error', reject);
  });
  const { default: binary } = await import('@sparticuz/chromium');
  browser = await chromium.launch({ executablePath: await binary.executablePath(), args: binary.args.filter(arg => arg !== '--single-process'), headless: true });
  const page = await browser.newPage();
  const base = 'http://127.0.0.1:18086';
  // Exercise real touch hit testing (visibility alone does not catch a sheet
  // clipped by the rail or underneath the mobile navigation).
  const touch = await browser.newPage({ viewport: { width: 390, height: 844 }, hasTouch: true, isMobile: true });
  for (const doc of ['index.html', 'bento.html']) {
    await touch.goto(`${base}/${doc}#/markets`);
    for (const full of [false, true]) {
      if (full) await touch.getByRole('button', { name: 'Full screen chart', exact: true }).tap();
      const lines = touch.getByRole('button', { name: 'Lines · 5 tools', exact: true });
      const ray = touch.locator('.chart-tool-flyout:not([hidden]) [data-tool="ray"]');
      await lines.tap();
      await ray.tap({ timeout: 3000 });
      assert.equal(await lines.getAttribute('aria-expanded'), 'false');
      await lines.tap();
      assert.equal(await ray.getAttribute('aria-pressed'), 'true');
      await ray.tap();
    }
  }
  await touch.close();
  for (const [width, height] of [[320, 568], [360, 740], [844, 390], [720, 900], [768, 1024], [1280, 720], [1920, 1080], [2560, 1440], [3440, 1440], [3840, 2160]]) {
    await page.setViewportSize({ width, height });
    for (const document of ['index.html', 'bento.html']) {
      await page.goto(`${base}/${document}#/markets`);
      const chart = page.locator('.chart-grid > .chart').first();
      await chart.locator('canvas').waitFor({ state: 'visible' });
      const sample = async () => chart.evaluate(el => {
        const r = el.getBoundingClientRect(), c = el.querySelector('canvas').getBoundingClientRect();
        return { width: r.width, height: r.height, canvasWidth: c.width, canvasHeight: c.height, pageHeight: document.documentElement.scrollHeight, scrollWidth: document.documentElement.scrollWidth, viewportWidth: innerWidth };
      });
      await page.evaluate(() => document.fonts.ready);
      // getBoundingClientRect includes ancestor transforms. Measure layout after
      // the finite route entrance, not halfway through its scale animation.
      await chart.evaluate(async el => {
        const entering = [];
        for (let n = el; n; n = n.parentElement) {
          entering.push(...n.getAnimations().filter(a => a.effect?.getComputedTiming().endTime < Infinity));
        }
        await Promise.allSettled(entering.map(a => a.finished));
      });
      const first = await sample();
      await page.waitForTimeout(1500);
      const second = await sample();
      assert(first.width > 100 && first.height > 100, `${document} ${width}: visible chart`);
      assert(Math.abs(first.height - second.height) < 2 && Math.abs(first.pageHeight - second.pageHeight) < 2, `${document} ${width}: no growing resize loop`);
      assert(Math.abs(second.canvasWidth - second.width) < 5 && Math.abs(second.canvasHeight - second.height) < 5, `${document} ${width}: canvas fills chart`);
      assert(second.scrollWidth <= second.viewportWidth + 2, `${document} ${width}: no page-wide overflow`);
      await page.getByRole('button', { name: 'Full screen chart', exact: true }).click();
      await page.waitForSelector('.chart-card--full');
      const close = page.getByRole('button', { name: 'Leave full screen', exact: true });
      const full = await page.locator('.chart-card--full').boundingBox();
      const exit = await close.boundingBox();
      assert(full && Math.abs(full.width - width) <= 2 && Math.abs(full.height - height) <= 2,
        `${document} ${width}×${height}: fullscreen uses the viewport`);
      assert(exit && exit.x >= 0 && exit.y >= 0 && exit.x + exit.width <= width + 1 && exit.y + exit.height <= height + 1,
        `${document} ${width}×${height}: exit stays on screen`);
      await close.click();
      await page.waitForFunction(() => !document.fullscreenElement && !document.querySelector('.chart-card--full,html.is-chart-full,body.is-chart-full'));
      // If the normal page is taller than the viewport, it accepts wheel input
      // immediately after leaving fullscreen (not just programmatic scrollTo).
      if (second.pageHeight > height + 5) {
        await page.evaluate(() => window.scrollTo(0, 0));
        await page.mouse.move(2, height / 2);
        await page.mouse.wheel(0, 150);
        await page.waitForFunction(() => window.scrollY > 0, null, { timeout: 3000 });
        await page.mouse.wheel(0, -250);
        await page.waitForFunction(() => window.scrollY === 0, null, { timeout: 3000 });
      }
    }
  }
  await page.route('**/api/journal/trades**', route => route.fulfill({ json: { count: 0, trades: [] } }));
  await page.route('**/api/journal/stats**', route => route.fulfill({ json: { totalTrades: 0, trades: 0, wins: 0, losses: 0, net: 0 } }));
  for (const width of [768, 1280, 1920, 2560]) {
    await page.setViewportSize({ width, height: 900 });
    await page.goto(`${base}/bento.html#/journal`);
    const hero = page.locator('.b-region--hero .b-result-card');
    await hero.waitFor({ state: 'visible' });
    const rects = await hero.evaluate(el => {
      const box = el.getBoundingClientRect(), value = el.querySelector('.b-tile__value').getBoundingClientRect();
      return { height: box.height, top: box.top, bottom: box.bottom, valueTop: value.top, valueBottom: value.bottom };
    });
    assert(rects.height >= 140 && rects.valueTop >= rects.top && rects.valueBottom <= rects.bottom, `${width}: empty journal result stays within its card`);
  }
  console.log('OK — Classic and Bento charts fit phone through 4K viewports, exit fullscreen and restore page scroll; empty journal hero is visible');
})().catch(error => { console.error(error); process.exitCode = 1; }).finally(async () => { await browser?.close(); server?.kill(); });
