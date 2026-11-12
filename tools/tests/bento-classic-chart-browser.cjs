/** Bento mounts the actual Classic Markets controller, with scoped styles.
 * Real Chromium + explicitly sample preview API; no real phone/provider claims.
 */
const assert = require('node:assert/strict');
const { spawn } = require('node:child_process');
const { chromium } = require('playwright-core');
let browser, server, page;
async function main() {
  server = spawn(process.execPath, ['tools/preview-dashboard.mjs'], { env: { ...process.env, PORT: '18085' }, stdio: ['ignore', 'pipe', 'inherit'] });
  await new Promise((resolve, reject) => {
    const timer = setTimeout(() => reject(Error('preview timeout')), 15000);
    server.stdout.on('data', (data) => { if (String(data).includes('serving ')) { clearTimeout(timer); resolve(); } });
    server.once('error', reject);
  });
  const { default: binary } = await import('@sparticuz/chromium');
  browser = await chromium.launch({ executablePath: await binary.executablePath(), args: binary.args, headless: true });
  page = await browser.newPage({ viewport: { width: 1440, height: 1000 } });
  const errors = []; page.on('pageerror', (error) => errors.push(error.message));
  const base = 'http://127.0.0.1:18085';
  const go = async (route) => { await page.goto(`${base}/bento.html#/${route}`); await page.waitForSelector(`.b-route-view--${route.split('/')[0]}`); };
  const request = (path, method = 'POST') => page.waitForRequest((r) => new URL(r.url()).pathname === path && r.method() === method);
  await go('markets');
  await page.waitForSelector('.chart-head__ticker:text-is("XAUUSD")');
  assert.equal(await page.locator('.b-market-commandbar').count(), 0);
  assert.equal(await page.locator('.chart-drawing-group').count(), 5);
  const canvas = await page.locator('.chart canvas').elementHandle();
  await page.getByRole('button', { name: 'Lines · 5 tools', exact: true }).click();
  await page.getByRole('button', { name: 'Pin Ray', exact: true }).click();
  await page.getByRole('button', { name: 'Ray', exact: true }).first().click();
  const favorite = page.locator('.chart-pinned-tools').getByRole('button', { name: 'Ray', exact: true });
  assert(await favorite.isVisible());
  const grip = await page.locator('.chart-pinned-tools__grip').boundingBox();
  const before = await page.locator('.chart-pinned-tools').boundingBox();
  await page.mouse.move(grip.x + 5, grip.y + 5); await page.mouse.down();
  await page.mouse.move(grip.x + 85, grip.y + 55, { steps: 6 }); await page.mouse.up();
  assert((await page.locator('.chart-pinned-tools').boundingBox()).x > before.x + 40);
  await page.getByRole('button', { name: 'Lines · 5 tools', exact: true }).click();
  await page.locator('.chart-tool-flyout').getByRole('button', { name: 'Trend line', exact: true }).click();
  const plot = await page.locator('.chart canvas').boundingBox();
  await page.mouse.move(plot.x + plot.width * .3, plot.y + plot.height * .3); await page.mouse.down();
  await page.mouse.move(plot.x + plot.width * .6, plot.y + plot.height * .55, { steps: 8 }); await page.mouse.up();
  const drawingSave = await page.waitForRequest((r) => r.url().includes('/api/markets/drawings') && r.method() === 'PUT');
  assert(drawingSave.postDataJSON().drawings.some((d) => d.tool === 'trend'));
  await page.getByRole('button', { name: 'Undo drawing', exact: true }).click();
  await page.getByRole('button', { name: 'Redo drawing', exact: true }).click();
  console.log('OK - Classic tool groups, persistent/draggable favorites, real drawing sync and undo/redo');

  await page.getByRole('button', { name: /^Chart layout/ }).click();
  await page.locator('.chart-layout-item').filter({ hasText: 'Four panes' }).click();
  await page.waitForSelector('.chart-grid[data-layout="grid"]');
  await page.waitForFunction(() => document.querySelectorAll('.chart-grid > .chart canvas').length === 4);
  await page.locator('.chart-grid > .chart').nth(1).click({ position: { x: 100, y: 100 } });
  assert.equal(await page.locator('.chart-grid').getAttribute('data-focused'), '1');
  const paneOpen = request('/api/markets/panes/open');
  await page.getByLabel('Chart instrument', { exact: true }).selectOption('GBPUSD');
  assert.equal((await paneOpen).postDataJSON().index, 1);
  await page.waitForFunction(() => document.querySelector('.chart-head__ticker')?.textContent === 'GBPUSD');
  await page.getByRole('button', { name: 'Select candle interval', exact: true }).click();
  const timeframe = request('/api/markets/panes/open');
  await page.locator('.chart-interval-item').filter({ has: page.locator('.chart-interval-item__label:text-is("15M")') }).click();
  const panePayload = (await timeframe).postDataJSON();
  assert.equal(panePayload.symbol, 'GBPUSD'); assert.equal(panePayload.interval, '15');
  await page.getByRole('button', { name: /^Chart layout/ }).click();
  await page.locator('.chart-layout-item').filter({ hasText: 'One chart' }).click();
  await page.waitForSelector('.chart-grid[data-layout="single"]');
  await page.getByRole('button', { name: 'Full screen chart', exact: true }).click();
  await page.waitForSelector('.chart-card--full');
  assert.equal((await page.locator('.chart-card').boundingBox()).y, 0);
  assert(await canvas.evaluate((node) => node.isConnected));
  await page.getByRole('button', { name: 'Indicators', exact: true }).click();
  await page.locator('.modal-backdrop.b-classic-chart .modal').waitFor();
  assert(page.url().includes('#/markets'));
  await page.locator('.modal').getByRole('button', { name: 'New script', exact: true }).first().waitFor();
  await page.keyboard.press('Escape');
  assert.equal(await page.locator('.chart-card--full').count(), 1);
  await page.keyboard.press('Escape');
  await page.waitForSelector('.chart-card--full', { state: 'hidden' });
  console.log('OK - independent pane focus/instrument/timeframe, four canvases, real fullscreen and in-chart Classic indicator dialog');

  await page.getByRole('button', { name: 'Alert', exact: true }).click();
  const alertPlot = await page.locator('.chart canvas').boundingBox();
  await page.mouse.move(alertPlot.x + alertPlot.width * .5, alertPlot.y + alertPlot.height * .5);
  await page.mouse.down(); await page.mouse.move(alertPlot.x + alertPlot.width * .5, alertPlot.y + alertPlot.height * .45); await page.mouse.up();
  await page.locator('.modal').getByText('Create price alert', { exact: true }).waitFor();
  const alertRequest = request('/api/alerts');
  await page.locator('.modal').getByRole('button', { name: 'Save alert', exact: true }).click();
  assert(Number((await alertRequest).postDataJSON().target) > 0);
  await page.getByRole('button', { name: 'Send to journal', exact: true }).click();
  await page.locator('.send-journal__preview img').waitFor();
  const journalSave = request('/api/journal/trades');
  await page.getByRole('button', { name: 'Pin to journal', exact: true }).click();
  const dossier = (await journalSave).postDataJSON();
  assert(dossier.images[0].src.startsWith('data:image/png'));
  assert(['OPEN', 'ANALYSIS'].includes(dossier.result));
  assert.equal(dossier.pnl, '', 'An unclosed snapshot must not invent realized profit');
  console.log('OK - chart-placed alert payload and real PNG journal capture');

  await page.getByRole('button', { name: 'Replay backtest', exact: true }).click();
  const history = page.locator('.modal--history');
  await history.waitFor();
  await history.locator('input[type="date"]').fill('2023-12-15');
  await history.getByRole('button', { name: 'Start replay', exact: true }).click();
  await page.locator('.chart-replay').waitFor();
  const step = page.waitForRequest((r) => new URL(r.url()).pathname === '/api/markets/history' && r.postDataJSON()?.action === 'next');
  await page.locator('.chart-replay').getByRole('button', { name: '+1 candle', exact: true }).click(); await step;
  await page.locator('.chart-replay').getByRole('button', { name: 'Play', exact: true }).click();
  await page.locator('.chart-replay').getByRole('button', { name: 'Pause', exact: true }).click();
  await page.locator('.chart-replay').getByRole('button', { name: 'Exit', exact: true }).click();
  await page.locator('.chart-replay').waitFor({ state: 'hidden' });
  console.log('OK - shared replay on original chart, candle stepping, play/pause and exit');

  for (const width of [390, 720, 1024, 1920]) {
    await page.setViewportSize({ width, height: 900 });
    assert(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth));
    assert(await page.getByRole('button', { name: 'Select candle interval', exact: true }).isVisible());
  }
  // A Classic modal must not style any Bento destination after navigation.
  await page.getByRole('button', { name: /^Chart settings/ }).click();
  await page.locator('.modal-backdrop.b-classic-chart').waitFor();
  await page.evaluate(() => { location.hash = '#/alerts'; });
  await page.waitForSelector('.b-route-view--alerts');
  assert.equal(await page.locator('.modal-backdrop').count(), 0);
  assert.equal(await page.locator('.b-classic-chart').count(), 0);
  assert.equal(await page.locator('.b-alert-editor').isVisible(), false);
  assert.equal(await page.evaluate(() => document.body.classList.contains('is-chart-full')), false);
  assert.deepEqual(errors, []);
  console.log('OK - responsive shared chart and navigation cleanup/style isolation; no browser errors');

  // Navigating during the initial request must release the canonical view's
  // listeners/canvas immediately, not after a slow phone eventually answers.
  let release;
  const gate = new Promise((resolve) => { release = resolve; });
  await page.route('**/api/markets/chart', async (route) => { await gate; await route.continue(); });
  await go('markets');
  await page.locator('.chart canvas').waitFor();
  const count = await page.evaluate(async () => (await import('/js/bus.js')).listenerCount('chart.update'));
  assert(count > 0);
  await page.evaluate(() => { location.hash = '#/alerts'; });
  await page.waitForSelector('.b-route-view--alerts');
  assert.equal(await page.evaluate(async () => (await import('/js/bus.js')).listenerCount('chart.update')), 0);
  const chartResponse = page.waitForResponse((response) => new URL(response.url()).pathname === '/api/markets/chart');
  release();
  await chartResponse;
  await page.unroute('**/api/markets/chart');
  assert.equal(await page.locator('.b-classic-chart').count(), 0);
  console.log('OK - navigation aborts shared chart lifecycle even with a held phone request');

}
main().catch(async (error) => { console.error(error); if (page) await page.screenshot({ path: '/tmp/bento-classic-chart-failure.png', fullPage: true }).catch(() => {}); process.exitCode = 1; }).finally(async () => { await browser?.close(); server?.kill(); });
