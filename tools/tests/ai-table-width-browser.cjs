const assert = require('node:assert/strict');
const fs = require('node:fs');
const { chromium } = require('playwright-core');
(async () => {
 const executablePath = await (await import('@sparticuz/chromium')).default.executablePath();
 const browser = await chromium.launch({ executablePath, args: ['--no-sandbox'], headless: true });
 try {
  const page = await browser.newPage();
  for (const skin of ['classic', 'bento']) for (const width of [390, 1044]) {
   await page.setViewportSize({ width, height: 800 });
   await page.setContent(`<div class="${skin === 'classic' ? 'msg-text' : 'b-ai-message'}" dir="rtl"><div class="markdown"><div class="markdown-table"><table><thead><tr><th>پارامتر</th><th>مقدار</th></tr></thead><tbody><tr><td>نماد</td><td>BTC / USD</td></tr><tr><td>سطح</td><td>40000</td></tr></tbody></table></div></div></div>`);
   for (const name of ['ai-console', skin === 'classic' ? 'dossier' : 'bento']) await page.addStyleTag({ content: fs.readFileSync(`app/src/main/assets/remote/styles/${name}.css`, 'utf8') });
   const result = await page.locator('table').evaluate(table => ({ display: getComputedStyle(table).display, table: table.getBoundingClientRect().width, row: table.rows[0].getBoundingClientRect().width, wrapper: table.parentElement.clientWidth }));
   assert.equal(result.display, 'table');
   assert(Math.abs(result.table - result.row) < 3, `${skin}/${width}: cells fill the table instead of clustering at one edge`);
   assert(Math.abs(result.table - result.wrapper) < 3, `${skin}/${width}: table fills its wrapper`);
  }
  console.log('OK — Classic/Bento RTL AI tables fill their wrappers at phone and desktop widths');
 } finally { await browser.close(); }
})().catch(error => { console.error(error); process.exit(1); });
