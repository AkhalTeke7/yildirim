/** Real browser + sample preview API. No paired-phone/live-feed claims. */
const assert = require('node:assert/strict');
const { spawn } = require('node:child_process');
const { mkdir } = require('node:fs/promises');
const { chromium } = require('playwright-core');
let server, browser, page;
async function main() {
  server = spawn(process.execPath, ['tools/preview-dashboard.mjs'], { env: { ...process.env, PORT: '18087' }, stdio: ['ignore', 'pipe', 'inherit'] });
  await new Promise((resolve, reject) => {
    const timer = setTimeout(() => reject(Error('preview timeout')), 15000);
    server.stdout.on('data', (data) => { if (String(data).includes('serving ')) { clearTimeout(timer); resolve(); } });
    server.once('error', reject);
  });
  const binary = (await import('@sparticuz/chromium')).default;
  browser = await chromium.launch({ executablePath: await binary.executablePath(), args: binary.args, headless: true });
  page = await browser.newPage({ viewport: { width: 1440, height: 1000 }, reducedMotion: 'reduce' });
  const errors = []; page.on('pageerror', (error) => errors.push(error.message));
  const card = page.getByRole('button', { name: 'Choose chart instrument', exact: true });
  const sheet = page.locator('.b-instrument-sheet');
  const pick = (name) => sheet.getByRole('button', { name: `Select ${name}`, exact: true });
  const request = (path) => page.waitForRequest((r) => new URL(r.url()).pathname === path && r.method() === 'POST');
  const screenshot = async (name) => {
    if (!process.env.BENTO_SCREENSHOTS) return;
    await mkdir(process.env.BENTO_SCREENSHOTS, { recursive: true });
    await page.screenshot({ path: `${process.env.BENTO_SCREENSHOTS}/${name}.png`, fullPage: true, timeout: 90000 });
  };
  await page.goto('http://127.0.0.1:18087/bento.html#/markets');
  await page.locator('.b-market-picker[data-symbol="XAUUSD"]').waitFor();
  await page.evaluate(async () => (await import('/js/bento/theme.js')).setBentoTheme('day'));
  assert.equal(await page.getByLabel('Chart instrument', { exact: true }).count(), 0, 'No duplicate native select');
  assert.equal(await card.locator('.b-market-picker__name').innerText(), 'Gold / USD');
  assert.equal(await card.locator('.b-market-picker__status').textContent(), 'Cached', 'Do not label sample history as live');
  assert(await card.evaluate((node) => getComputedStyle(node).getPropertyValue('--accent').trim() === getComputedStyle(document.documentElement).getPropertyValue('--accent').trim()), 'The card must use Bento lime, not Classic red');
  const cardBox = await card.boundingBox();
  assert(cardBox.width > 450 && cardBox.width < 650 && cardBox.height < 110);
  await screenshot('market-card-desktop');
  await card.click();
  assert.equal(await page.locator('.modal-backdrop').count(), 0);
  assert.equal(await sheet.locator('.b-instrument-option').count(), 4);
  assert.equal(await pick('Gold / USD').getAttribute('aria-current'), 'true');
  for (const title of ['Tools', 'Fullscreen', 'Journal', 'Style', 'More']) assert.equal(await sheet.getByRole('button', { name: title, exact: true }).count(), 0);
  await pick('EUR / USD').focus();
  const previousFocus = await page.evaluate(() => document.activeElement.dataset.symbol);
  const oldPrice = await pick('EUR / USD').locator('.b-instrument-option__price').innerText();
  await page.evaluate(async () => (await import('/js/bus.js')).emit('quotes.update', { quotes: [{ symbol: 'EURUSD', price: 1.12345, display: '1.12345' }] }));
  assert.notEqual(await pick('EUR / USD').locator('.b-instrument-option__price').innerText(), oldPrice);
  assert.equal(await page.evaluate(() => document.activeElement.dataset.symbol), previousFocus, 'Quote ticks must not replace the focused row');
  await screenshot('instrument-list-desktop');
  await page.keyboard.press('Escape');
  assert.equal(await sheet.count(), 0);
  assert(await card.evaluate((node) => node === document.activeElement));

  await page.route('**/api/markets/chart/open', (route) => route.fulfill({ status: 503, json: { error: 'Sample instrument open failed' } }));
  await card.click(); await pick('EUR / USD').click();
  await page.waitForFunction(() => !document.querySelector('.b-instrument-option')?.disabled);
  assert(await sheet.isVisible());
  assert.equal(await card.getAttribute('data-symbol'), 'XAUUSD');
  await page.unroute('**/api/markets/chart/open');
  // The generic preview always returns its gold fixture. Model the real
  // chart/open contract here: successful writes echo the selected symbol.
  await page.route('**/api/markets/chart/open', async (route) => {
    const response = await route.fetch();
    await route.fulfill({ json: { ...(await response.json()), symbol: route.request().postDataJSON().symbol } });
  });
  const select = request('/api/markets/chart/open');
  await pick('EUR / USD').click();
  const payload = (await select).postDataJSON();
  assert.equal(payload.symbol, 'EURUSD'); assert.equal(payload.interval, '5'); assert.equal(payload.bars, 300);
  await sheet.waitFor({ state: 'detached' });
  assert.equal(await card.getAttribute('data-symbol'), 'EURUSD');

  await page.getByRole('button', { name: /^Chart layout/ }).click();
  await page.locator('.chart-layout-item').filter({ hasText: 'Four panes' }).click();
  await page.locator('.chart-grid[data-layout="grid"]').waitFor();
  await page.waitForFunction(() => document.querySelectorAll('.chart-grid > .chart canvas').length === 4);
  await page.locator('.chart-grid > .chart').nth(1).click({ position: { x: 100, y: 100 } });
  await card.click();
  const paneOpen = request('/api/markets/panes/open');
  await pick('GBP / USD').click();
  const focused = (await paneOpen).postDataJSON();
  assert.equal(focused.index, 1); assert.equal(focused.symbol, 'GBPUSD');
  await sheet.waitFor({ state: 'detached' });
  assert.equal(await card.getAttribute('data-symbol'), 'GBPUSD');
  await page.getByRole('button', { name: /^Chart layout/ }).click();
  await page.locator('.chart-layout-item').filter({ hasText: 'One chart' }).click();
  await page.locator('.chart-grid[data-layout="single"]').waitFor();

  for (const width of [390, 720, 768, 1024, 1440, 1920, 2560]) {
    await page.setViewportSize({ width, height: 1000 });
    assert(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth));
    await card.click();
    const geometry = await sheet.evaluate((node) => {
      const r = node.getBoundingClientRect();
      return r.left >= 0 && r.right <= innerWidth && r.top >= 0 && r.bottom <= innerHeight && node.scrollWidth <= node.clientWidth + 1;
    });
    assert(geometry, `Picker must fit at ${width}`);
    if (width === 390) await screenshot('instrument-list-mobile-web');
    await page.keyboard.press('Escape');
  }
  await card.click();
  await page.evaluate(() => { location.hash = '#/alerts'; });
  await page.locator('.b-route-view--alerts').waitFor();
  assert.equal(await page.locator('.b-instrument-sheet, .b-sheet-layer').count(), 0);
  assert.deepEqual(errors, []);
  console.log('OK - Bento instrument card/list, honest feed state, quote focus preservation, failed-open retry, canonical feed/pane payloads, 7 widths and route cleanup');
}
main().catch(async (error) => { console.error(error); if (page) await page.screenshot({ path: '/tmp/bento-market-picker-failure.png', fullPage: true }).catch(() => {}); process.exitCode = 1; }).finally(async () => { await browser?.close(); server?.kill(); });
