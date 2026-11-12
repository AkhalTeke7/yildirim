/** Behavioral coverage for the Bento workspace revisions. Preview data is sample-only.
 * npm install --no-save --package-lock=false playwright-core @sparticuz/chromium
 * LD_LIBRARY_PATH=/tmp/chromium-libs/lib node tools/tests/bento-revisions-browser.cjs
 */
const assert = require('node:assert/strict');
const { spawn } = require('node:child_process');
const { chromium } = require('playwright-core');
let browser, server, page;
async function main() {
  const base = 'http://127.0.0.1:18084';
  server = spawn(process.execPath, ['tools/preview-dashboard.mjs'], { env: { ...process.env, PORT: '18084' }, stdio: ['ignore', 'pipe', 'inherit'] });
  await new Promise((resolve, reject) => {
    const timer = setTimeout(() => reject(Error('preview timeout')), 15000);
    server.stdout.on('data', (data) => { if (String(data).includes('serving ')) { clearTimeout(timer); resolve(); } });
    server.once('error', reject);
  });
  const { default: binary } = await import('@sparticuz/chromium');
  browser = await chromium.launch({ executablePath: await binary.executablePath(), args: binary.args, headless: true });
  page = await browser.newPage({ viewport: { width: 1440, height: 1000 } });
  const errors = []; page.on('pageerror', (error) => errors.push(error.message));
  const go = async (route) => { await page.goto(`${base}/bento.html#/${route}`); await page.waitForSelector(`.b-route-view--${route.split('/')[0]}`); };
  await go('alerts');
  assert.equal(await page.locator('.b-alert-editor').isVisible(), false);
  // Keep the original Bento quick tiles/list and editor palette; only the
  // requested controls change (New replaces the removed phone-test action).
  assert.equal(await page.locator('.b-alert-engine-summary').count(), 0);
  assert.equal(await page.locator('.b-alert-quick > .b-tile').count(), 2);
  assert(await page.locator('.b-alert-quick > .b-tile--lime').isVisible());
  assert(await page.locator('.b-alert-quick > .b-tile--plum').isVisible());
  assert.equal(await page.locator('.b-region--engine').isVisible(), false);
  assert.equal(await page.locator('.b-region--heading button').count(), 0);

  assert.equal(await page.getByText('Triggered history', { exact: true }).count(), 0);
  assert.equal(await page.getByRole('button', { name: /Ring the phone|Test/ }).count(), 0);
  await page.getByRole('button', { name: 'New alert', exact: true }).first().click();
  const editor = page.locator('.b-alert-editor');
  assert.equal(await editor.locator(':scope > .b-tile--violet > .b-tile__art').count(), 1);
  assert.equal(await editor.locator(':scope > .b-tile--teal').count(), 1);
  const proportions = await page.locator('.b-workspace--alerts').evaluate((page) => ({
    width: page.clientWidth, editor: page.querySelector('.b-region--editor').getBoundingClientRect().width,
  }));
  assert(Math.abs(proportions.editor / proportions.width - .32) < .02, JSON.stringify(proportions));

  await editor.locator('.cond-pill').filter({ hasText: 'Market structure shift' }).click();
  assert.equal(await editor.locator('.cond-pill[data-active="true"]').count(), 1);
  await editor.locator('.cond-pill').filter({ hasText: 'Fair Value Gap (FVG)' }).click();
  await editor.getByLabel('Target price').fill('4321');
  const save = page.waitForRequest((r) => r.url().endsWith('/api/alerts') && r.method() === 'POST');
  await editor.getByRole('button', { name: 'Arm alert', exact: true }).click();
  const payload = (await save).postDataJSON();
  assert.equal(payload.confirmationMode, 'mss1m');
  assert.equal(payload.confirmationConfig.enableMss, true);
  assert.equal(payload.confirmationConfig.enableFvg, true);
  await editor.waitFor({ state: 'hidden' });
  await page.getByRole('button', { name: 'New alert', exact: true }).click();
  await editor.getByRole('button', { name: 'Cancel', exact: true }).click();
  assert.equal(await editor.isVisible(), false);
  await page.setViewportSize({ width: 390, height: 844 });
  assert.equal(await page.locator('.b-alert-quick').isVisible(), false);
  assert(await page.locator('.b-region--engine > .b-tile--violet').isVisible());
  await page.getByRole('button', { name: 'New alert', exact: true }).click();
  await page.locator('.b-sheet .cond-pills').waitFor();
  await page.locator('.b-sheet').getByRole('button', { name: 'Cancel', exact: true }).click();
  assert.equal(await page.locator('.b-sheet').count(), 0);
  assert(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth));
  await page.setViewportSize({ width: 1440, height: 1000 });
  console.log('OK - restored alert tiles, original editor palette/width, mobile sheet, initially hidden alert editor, shared Classic multi-condition builder, save payload and dismissal');

  await go('settings/engine');
  const engineTiles = await page.locator('.b-settings-engine > .b-tile').evaluateAll((nodes) => nodes.map((n) => n.getBoundingClientRect().toJSON()));
  assert(engineTiles.length >= 2 && Math.abs(engineTiles[0].x - engineTiles[1].x) < 1 && engineTiles[1].y > engineTiles[0].y);
  await go('settings/bots');
  await page.route('**/api/settings/messaging', (route) => route.fulfill({ json: { ok: true } }));
  const botSave = page.waitForRequest((r) => r.url().endsWith('/api/settings/messaging') && r.method() === 'PUT');
  await page.getByLabel('Telegram chat id').fill('telegram-test');
  await page.getByRole('button', { name: 'Save Telegram', exact: true }).click();
  assert.deepEqual((await botSave).postDataJSON(), { telegramBotToken: '', telegramChatId: 'telegram-test' });
  assert.equal(await page.locator('.b-settings-nav').getByText('Hidden instruments', { exact: true }).count(), 0);
  assert.equal(await page.locator('.b-settings-nav').getByText('Desktop mode', { exact: true }).count(), 0);
  await go('settings/appearance');
  assert.equal(await page.getByText('Phone-wide theme', { exact: true }).count(), 0);
  console.log('OK - full-width engine rows, bot-specific saves and removed settings entries');

  await go('markets');
  await page.getByRole('button', { name: 'Indicators · 0', exact: true }).waitFor();
  assert.equal(await page.locator('.b-desktop-link[data-route="indicators"]').count(), 0);
  await page.getByRole('button', { name: /Indicators ·/ }).click();
  const overlay = page.getByRole('dialog', { name: 'Chart indicators', exact: true });
  await overlay.getByRole('button', { name: 'Attach', exact: true }).first().waitFor();
  assert(page.url().endsWith('#/markets'), 'opening studies must preserve the mounted chart');
  await overlay.getByRole('button', { name: 'Close chart indicators', exact: true }).click();
  await overlay.waitFor({ state: 'hidden' });
  await page.getByRole('button', { name: 'Lines tools', exact: true }).click();
  await page.getByRole('button', { name: 'Favorite Ray', exact: true }).click();
  await page.keyboard.press('Escape');
  const ray = page.getByRole('toolbar', { name: 'Favorite drawing tools' }).getByRole('button', { name: 'Ray', exact: true });
  await ray.click();
  assert((await ray.getAttribute('class')).includes('b-circle--accent'));
  const favorites = page.locator('.b-tool-favorites');
  const before = await favorites.boundingBox();
  const grip = await page.getByRole('button', { name: 'Move favorite tools' }).boundingBox();
  await page.mouse.move(grip.x + 5, grip.y + 5); await page.mouse.down();
  await page.mouse.move(grip.x + 65, grip.y + 45, { steps: 5 }); await page.mouse.up();
  assert((await favorites.boundingBox()).x > before.x + 30);
  await page.getByRole('button', { name: 'Fullscreen chart', exact: true }).click();
  assert((await page.locator('.b-workspace--markets').boundingBox()).y === 0);
  await page.keyboard.press('Escape');
  assert.equal(await page.locator('.b-workspace--markets.is-fullscreen').count(), 0);
  await page.setViewportSize({ width: 390, height: 844 });
  await page.locator('.b-market-instrument').getByRole('button').click();
  await page.getByLabel('Search instruments', { exact: true }).fill('BTC');
  assert.equal(await page.locator('.b-instrument-results .b-btn').count(), 1);
  await page.keyboard.press('Escape');
  assert(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth));
  console.log('OK - in-chart indicator overlay, grouped/starred/draggable tools, fullscreen escape and mobile instrument search');

  await page.setViewportSize({ width: 1440, height: 1000 });
  const longMarkdown = '# Conversational answer\n\n**Bold** and *italic*, `code`.\n\n| Pair | Value |\n| --- | --- |\n| Gold | 42 |\n\n> Verify independently\n\n```js\nconst test = true;\n```\n\n' + 'A real paragraph in a long conversation.\n\n'.repeat(15);
  await page.route('**/api/ai/threads/*', (route) => route.fulfill({ json: { messages: Array.from({ length: 12 }, (_, i) => ({ role: i % 2 ? 'assistant' : 'user', content: i % 2 ? longMarkdown : 'Question ' + i, time: i === 0 ? 'invalid' : String(Date.now()) })) } }));
  await go('ai');
  assert.equal(await page.getByText('Invalid Date', { exact: true }).count(), 0);
  assert.equal(await page.locator('.b-ai-report').count(), 0);
  assert(await page.locator('.b-ai-message .markdown table').count() > 0);
  assert(await page.locator('.b-ai-message .markdown pre').count() > 0);
  const thread = page.locator('.b-chat-thread');
  const metrics = await thread.evaluate((node) => ({ height: node.clientHeight, scroll: node.scrollHeight }));
  assert(metrics.scroll > metrics.height + 100 && metrics.height > 200, JSON.stringify(metrics));
  const contextBefore = await page.locator('.b-region--skills').boundingBox();
  await thread.evaluate((node) => { node.scrollTop = node.scrollHeight; });
  const contextAfter = await page.locator('.b-region--skills').boundingBox();
  assert(Math.abs(contextBefore.y - contextAfter.y) < 1);
  const composer = await page.getByLabel('Message', { exact: true }).boundingBox();
  assert(composer.y >= 0 && composer.y + composer.height <= 1000, JSON.stringify(composer));
  await page.screenshot({ path: '/tmp/bento-chat-long.png' });
  await page.setViewportSize({ width: 390, height: 844 });
  const mobileChat = await thread.evaluate((node) => ({ height: node.clientHeight, scroll: node.scrollHeight }));
  assert(mobileChat.height < 500 && mobileChat.scroll > mobileChat.height + 100);
  assert(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth));
  await page.setViewportSize({ width: 1440, height: 1000 });
  await page.unroute('**/api/ai/threads/*');
  console.log('OK - long chat scroll containment, persistent context, safe Markdown tables/code, numeric and invalid timestamps');

  await go('news');
  await page.locator('.b-news-event').nth(1).click();
  await page.locator('.b-news-selection').getByRole('button', { name: 'Close', exact: true }).click();
  assert((await page.locator('.b-news-selection').innerText()).includes('Select an event'));
  assert.equal(await page.locator('.b-news-event.is-selected').count(), 0);
  await go('journal');
  const overlap = await page.locator('.b-trade-row').first().evaluate((row) => {
    const img = row.querySelector('.b-dossier-preview').getBoundingClientRect();
    const text = row.querySelector('.b-grow').getBoundingClientRect();
    return img.right > text.left;
  });
  assert.equal(overlap, false);
  assert.equal(await page.locator('.b-result-card .b-spark circle').count(), 0);
  assert.deepEqual(errors, []);
  console.log('OK - news detail dismissal, journal evidence/text separation and no stretched endpoint marker; no browser errors');
}
main().catch(async (error) => { console.error(error); if (page) await page.screenshot({ path: '/tmp/bento-revisions-failure.png', fullPage: true }).catch(() => {}); process.exitCode = 1; }).finally(async () => { await browser?.close(); server?.kill(); });
