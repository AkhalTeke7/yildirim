/** CSS regression: a hover filter used to change the badge's containing block.
 * npm install --no-save --package-lock=false playwright-core @sparticuz/chromium
 * node tools/tests/chart-alert-badge-browser.cjs
 */
const assert = require('node:assert/strict');
const fs = require('node:fs');
const { chromium } = require('playwright-core');
(async () => {
  const executablePath = process.env.CHROMIUM_PATH || await (await import('@sparticuz/chromium')).default.executablePath();
  const browser = await chromium.launch({ executablePath, args: ['--no-sandbox'], headless: true });
  try {
    const page = await browser.newPage({ viewport: { width: 1568, height: 882 } });
    const classic = fs.readFileSync('app/src/main/assets/remote/styles/dossier.css', 'utf8');
    const bento = fs.readFileSync('app/src/main/assets/remote/styles/bento.css', 'utf8');
    for (const skin of ['classic', 'bento']) for (const full of [false, true]) {
      await page.setContent(`<div class="${skin === 'bento' ? 'b-classic-chart' : ''}"><div class="chart-card ${full ? 'chart-card--full' : ''}"><div class="chart-commandbar"><div class="chart-controls"><div class="chart-toolbar__tools"><button class="button button--ghost" aria-label="Alert">Alert<span class="button__badge">1</span></button></div></div></div></div></div>`);
      if (skin === 'bento') await page.addStyleTag({ content: bento });
      await page.addStyleTag({ content: skin === 'bento' ? `@scope (.b-classic-chart) {${classic.replace(/:root\b/g, ':scope')}}` : classic });
      await page.addStyleTag({ content: '.chart-card{position:relative; margin:30px; width:1200px; height:300px;} .chart-commandbar{padding-top:110px;justify-content:flex-end;}' });
      const button = page.getByRole('button', { name: 'Alert', exact: true });
      const badge = button.locator('.button__badge');
      await page.mouse.move(1, 1);
      const before = await badge.boundingBox();
      const control = await button.boundingBox();
      assert(Math.abs(before.x + before.width - (control.x + control.width)) <= 9 && Math.abs(before.y - control.y) <= 9, `${skin}/${full}: badge must rest on Alert, not on chart corner`);
      await button.hover();
      await page.waitForTimeout(250);
      const after = await badge.boundingBox();
      assert(Math.abs(before.x - after.x) < 1 && Math.abs(before.y - after.y) < 1, `${skin}/${full}: no hover jump`);
      assert.equal(await badge.evaluate(el => getComputedStyle(el).pointerEvents), 'none');
      await page.mouse.move(before.x + before.width / 2, before.y + before.height / 2);
      await page.waitForTimeout(250);
      const still = await badge.boundingBox();
      assert(Math.abs(before.x - still.x) < 1 && Math.abs(before.y - still.y) < 1, 'hovering the count cannot cause oscillation');
      await badge.evaluate(el => { el.hidden = true; });
      assert.equal(await badge.isVisible(), false, 'zero-count hidden behavior remains');
    }
    console.log('OK — alert count stays anchored before/during hover in Classic and Bento, normal and fullscreen');
  } finally { await browser.close(); }
})().catch(error => { console.error(error); process.exitCode = 1; });
