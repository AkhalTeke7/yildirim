const assert = require('node:assert/strict');
const fs = require('node:fs');
const { chromium } = require('playwright-core');
(async () => {
 const executablePath = await (await import('@sparticuz/chromium')).default.executablePath();
 const browser = await chromium.launch({ executablePath, args: ['--no-sandbox'], headless: true });
 try {
  const page = await browser.newPage();
  for (const width of [320, 390, 1568]) {
   await page.setViewportSize({ width, height: 800 });
   await page.setContent('<main style="padding:22px"><div class="feedback-page"><section class="feedback-card"><textarea class="feedback-message"></textarea><button>Send to the team</button></section></div></main>');
   await page.addStyleTag({ content: fs.readFileSync('app/src/main/assets/remote/styles/dossier.css', 'utf8') });
   const outer = await page.locator('.feedback-page').boundingBox();
   const card = await page.locator('.feedback-card').boundingBox();
   assert(Math.abs(card.x + card.width / 2 - outer.x - outer.width / 2) < 1);
   assert(card.width <= 720 && card.width <= outer.width + 1);
  }
  console.log('OK — Classic feedback is centred and fits 320/390/1568px');
 } finally { await browser.close(); }
})().catch(error => { console.error(error); process.exit(1); });
