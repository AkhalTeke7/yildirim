/** Bento mounts the actual Classic Markets controller, with scoped styles.
 * Real Chromium + explicitly sample preview API; no real phone/provider claims.
 */
const assert = require('node:assert/strict');
const { spawn } = require('node:child_process');
const { mkdir } = require('node:fs/promises');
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
  const dialog = page.locator('.b-sheet-layer:not([hidden]) > .b-chart-sheet');
  const checkDialog = async (name) => {
    await dialog.waitFor();
    await page.waitForFunction(() => {
      const node = document.querySelector('.b-sheet-layer:not([hidden]) > .b-chart-sheet');
      if (!node) return false;
      const r = node.getBoundingClientRect();
      return Math.abs(r.x + r.width / 2 - innerWidth / 2) < 3 && Math.abs(r.y + r.height / 2 - innerHeight / 2) < 3;
    });
    assert.equal(await page.locator('.modal-backdrop').count(), 0, `${name} must not mount a Classic modal`);
    assert.equal(await dialog.locator('.b-classic-chart').count(), 0);
    assert(await dialog.evaluate((node) => {
      const r = node.getBoundingClientRect();
      return r.x >= 0 && r.y >= 0 && r.right <= innerWidth && r.bottom <= innerHeight
        && node.scrollWidth <= node.clientWidth + 1
        && node.contains(document.elementFromPoint(r.x + r.width / 2, r.y + Math.min(r.height / 2, 60)));
    }), `${name} must fit and be on top of the chart`);
    if (process.env.BENTO_SCREENSHOTS) {
      await mkdir(process.env.BENTO_SCREENSHOTS, { recursive: true });
      await page.screenshot({ path: `${process.env.BENTO_SCREENSHOTS}/${name}.png`, timeout: 90000 });
    }
  };
  const request = (path, method = 'POST') => page.waitForRequest((r) => new URL(r.url()).pathname === path && r.method() === method);
  await go('markets');
  await page.waitForSelector('.b-market-picker[data-symbol="XAUUSD"]');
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
  await checkDialog('layout-desktop');
  await page.locator('.chart-layout-item').filter({ hasText: 'Four panes' }).click();
  await page.waitForSelector('.chart-grid[data-layout="grid"]');
  await page.waitForFunction(() => document.querySelectorAll('.chart-grid > .chart canvas').length === 4);
  await page.locator('.chart-grid > .chart').nth(1).click({ position: { x: 100, y: 100 } });
  assert.equal(await page.locator('.chart-grid').getAttribute('data-focused'), '1');
  const paneOpen = request('/api/markets/panes/open');
  await page.getByRole('button', { name: 'Choose chart instrument', exact: true }).click();
  await page.getByRole('button', { name: 'Select GBP / USD', exact: true }).click();
  assert.equal((await paneOpen).postDataJSON().index, 1);
  await page.waitForFunction(() => document.querySelector('.chart-head__ticker')?.textContent === 'GBPUSD');
  await page.getByRole('button', { name: 'Select candle interval', exact: true }).click();
  await checkDialog('intervals-desktop');
  const timeframe = request('/api/markets/panes/open');
  await page.locator('.chart-interval-item').filter({ has: page.locator('.chart-interval-item__label:text-is("15M")') }).click();
  const panePayload = (await timeframe).postDataJSON();
  assert.equal(panePayload.symbol, 'GBPUSD'); assert.equal(panePayload.interval, '15');
  await page.getByRole('button', { name: 'Indicators', exact: true }).click();
  await dialog.locator('.b-region--intro').filter({ hasText: 'GBPUSD 15' }).waitFor({ state: 'attached' });
  const paneRun = page.waitForRequest((r) => new URL(r.url()).pathname === '/api/indicators/run'
    && r.method() === 'POST' && r.postDataJSON()?.attachmentId === 'preview-ema' && r.postDataJSON()?.paneIndex === 1);
  await dialog.locator('.b-indicator-card').first().getByRole('button', { name: 'Run', exact: true }).click();
  const runPayload = (await paneRun).postDataJSON();
  assert.equal(runPayload.symbol, 'GBPUSD'); assert.equal(runPayload.interval, '15');
  await page.keyboard.press('Escape');
  await page.getByRole('button', { name: /^Chart settings/ }).click();
  await dialog.locator('.b-style-preview__caption').filter({ hasText: 'GBPUSD · 15' }).waitFor();
  await page.evaluate(async () => (await import('/js/bus.js')).emit('panes.update', {
    index: 1, symbol: 'GBPUSD', interval: '15', candles: [{ o: 5, h: 7, l: 4, c: 6 }],
  }));
  await dialog.locator('.b-style-preview__axis').getByText('7.00', { exact: true }).waitFor();
  await page.keyboard.press('Escape');
  await page.getByRole('button', { name: /^Chart layout/ }).click();
  await page.locator('.chart-layout-item').filter({ hasText: 'One chart' }).click();
  await page.waitForSelector('.chart-grid[data-layout="single"]');
  await page.getByRole('button', { name: 'Full screen chart', exact: true }).click();
  await page.waitForSelector('.chart-card--full');
  await page.waitForFunction(() => {
    const card = document.querySelector('.chart-card--full');
    if (!card) return false;
    const r = card.getBoundingClientRect();
    return Math.abs(r.x) < 1 && Math.abs(r.y) < 1
      && Math.abs(r.width - innerWidth) < 1 && Math.abs(r.height - innerHeight) < 1;
  });
  const fullscreenStack = await page.evaluate(() => {
    const card = document.querySelector('.chart-card--full');
    const route = card.closest('.b-route-view');
    const sidebarPoint = document.elementFromPoint(20, Math.min(500, innerHeight - 1));
    return {
      routeAnimation: getComputedStyle(route).animationName,
      routeTransform: getComputedStyle(route).transform,
      chartAboveSidebar: card.contains(sidebarPoint),
    };
  });
  assert.equal(fullscreenStack.routeAnimation, 'none', 'Bento route animation must not trap the fixed chart');
  assert.equal(fullscreenStack.routeTransform, 'none');
  assert(fullscreenStack.chartAboveSidebar, 'fullscreen chart must stack above the Bento desktop rail');
  assert(await canvas.evaluate((node) => node.isConnected));
  await page.getByRole('button', { name: 'Indicators', exact: true }).click();
  await page.locator('.b-sheet-layer:not([hidden]) .b-chart-sheet').waitFor();
  assert(page.url().includes('#/markets'));
  await page.locator('.b-sheet-layer:not([hidden]) .b-sheet').getByRole('button', { name: 'New script', exact: true }).first().waitFor();
  await dialog.locator('.b-region--attachments .b-indicator-card').first().waitFor();
  await dialog.getByRole('tab', { name: /^Library/ }).click();
  await dialog.locator('.b-region--library .b-indicator-card').first().waitFor();
  await checkDialog('indicators-fullscreen');
  const close = dialog.getByRole('button', { name: 'Close', exact: true });
  await close.focus();
  await page.keyboard.press('Shift+Tab');
  assert(await dialog.evaluate((node) => node.contains(document.activeElement) && document.activeElement !== node.querySelector('.b-sheet__head button')));
  await page.keyboard.press('Tab');
  assert(await close.evaluate((node) => document.activeElement === node), 'Tab wraps inside the top dialog');
  const rename = dialog.getByRole('button', { name: 'Rename', exact: true }).first();
  await rename.click();
  await checkDialog('indicator-rename');
  assert.equal(await page.locator('.b-sheet-layer[hidden][inert]').count(), 1);
  await page.keyboard.press('Escape');
  assert.equal(await page.locator('.b-sheet-layer').count(), 1);
  assert(await rename.evaluate((node) => document.activeElement === node), 'Nested sheet restores focus to its opener');
  await page.keyboard.press('Escape');
  assert.equal(await page.locator('.chart-card--full').count(), 1);
  assert(await page.getByRole('button', { name: 'Indicators', exact: true }).evaluate((node) => document.activeElement === node));
  await page.keyboard.press('Escape');
  await page.waitForSelector('.chart-card--full', { state: 'hidden' });

  // The mobile Bento shell has a fixed bottom nav above its animated route. The
  // chart must still cover the viewport and receive taps where that nav used to sit.
  await page.setViewportSize({ width: 390, height: 844 });
  await page.getByRole('button', { name: 'Full screen chart', exact: true }).click();
  await page.waitForSelector('.chart-card--full');
  await page.waitForFunction(() => {
    const card = document.querySelector('.chart-card--full');
    if (!card) return false;
    const r = card.getBoundingClientRect();
    return Math.abs(r.x) < 1 && Math.abs(r.y) < 1
      && Math.abs(r.width - innerWidth) < 1 && Math.abs(r.height - innerHeight) < 1;
  });
  assert(await page.evaluate(() => {
    const card = document.querySelector('.chart-card--full');
    const nav = document.querySelector('.b-bottom-nav');
    const hit = document.elementFromPoint(innerWidth / 2, innerHeight - 2);
    return nav && getComputedStyle(nav).display !== 'none' && card.contains(hit);
  }), 'fullscreen chart must cover and receive input above the mobile Bento bottom nav');
  await page.keyboard.press('Escape');
  await page.waitForSelector('.chart-card--full', { state: 'hidden' });
  await page.setViewportSize({ width: 1440, height: 1000 });
  console.log('OK - independent pane focus/instrument/timeframe, fullscreen above Bento navigation, and in-chart indicator dialog');

  await page.getByRole('button', { name: 'Alert', exact: true }).click();
  const alertPlot = await page.locator('.chart canvas').boundingBox();
  await page.mouse.move(alertPlot.x + alertPlot.width * .5, alertPlot.y + alertPlot.height * .5);
  await page.mouse.down(); await page.mouse.move(alertPlot.x + alertPlot.width * .5, alertPlot.y + alertPlot.height * .45); await page.mouse.up();
  await page.locator('.b-sheet-layer:not([hidden]) .b-sheet').getByText('Price alert', { exact: true }).waitFor();
  await checkDialog('price-alert-desktop');
  const saveAlert = dialog.getByRole('button', { name: 'Save alert', exact: true });
  const target = dialog.getByLabel('Target price', { exact: true });
  const initialTarget = await target.inputValue();
  let attempts = 0;
  await page.route('**/api/alerts', (route) => {
    if (route.request().method() !== 'POST') return route.continue();
    attempts++;
    return route.fulfill({ status: 503, contentType: 'application/json', body: JSON.stringify({ error: 'Sample phone offline' }) });
  });
  await target.fill('0'); await saveAlert.click();
  assert.equal(attempts, 0, 'Invalid targets must not be posted');
  await target.fill(initialTarget);
  await dialog.getByLabel('Confirmation condition').selectOption('ifvg');
  await dialog.getByLabel('Note', { exact: true }).fill('Bento chart confirmation');
  await saveAlert.click();
  await page.waitForFunction(() => ![...document.querySelectorAll('.b-sheet button')].find((node) => node.textContent === 'Save alert')?.disabled);
  assert.equal(attempts, 1); assert(await dialog.isVisible(), 'A failed save keeps the editor open');
  await page.unroute('**/api/alerts');
  const alertRequest = request('/api/alerts');
  await saveAlert.click();
  const alertPayload = (await alertRequest).postDataJSON();
  assert(Number(alertPayload.target) > 0);
  assert.equal(alertPayload.note, 'Bento chart confirmation');
  assert.equal(alertPayload.confirmationMode, 'mss1m');
  assert.equal(alertPayload.confirmationConfig.enableIfvg, true);
  await page.locator('.b-sheet-layer').waitFor({ state: 'hidden' });
  // Software Chromium can take a while to read the canvas back from its GPU.
  await page.getByRole('button', { name: 'Send to journal', exact: true }).click({ timeout: 90000 });
  await page.getByAltText('Chart snapshot', { exact: true }).waitFor();
  await checkDialog('journal-desktop');
  const journalSave = request('/api/journal/trades');
  await page.getByRole('button', { name: 'Pin to journal', exact: true }).click();
  const dossier = (await journalSave).postDataJSON();
  assert(dossier.images[0].src.startsWith('data:image/png'));
  assert(['OPEN', 'ANALYSIS'].includes(dossier.result));
  assert.equal(dossier.pnl, '', 'An unclosed snapshot must not invent realized profit');
  console.log('OK - centered Bento price alert, validation/failed-save retry, confirmation payload and real PNG journal capture');

  await page.locator('.b-sheet-layer').waitFor({ state: 'hidden' });
  await page.getByRole('button', { name: 'Lines · 5 tools', exact: true }).click();
  await page.locator('.chart-tool-flyout').getByRole('button', { name: 'Vertical level', exact: true }).click();
  const timePlot = await page.locator('.chart canvas').boundingBox();
  await page.mouse.click(timePlot.x + timePlot.width * .8, timePlot.y + timePlot.height * .25);
  await page.mouse.click(timePlot.x + timePlot.width * .8, timePlot.y + timePlot.height * .25);
  await page.getByRole('menuitem', { name: 'New time alert', exact: true }).click({ position: { x: 18, y: 18 } });
  await checkDialog('time-alert-desktop');
  const tomorrow = new Date(Date.now() + 86400000).toISOString().slice(0, 16);
  await dialog.getByLabel('When', { exact: true }).fill(tomorrow);
  const timeAlert = request('/api/alerts');
  await dialog.getByRole('button', { name: 'Arm time alert', exact: true }).click();
  const timePayload = (await timeAlert).postDataJSON();
  assert.equal(timePayload.kind, 'time'); assert(timePayload.triggerTime > Date.now());
  assert.equal(typeof timePayload.triggerTime, 'number');
  await page.locator('.b-sheet-layer').waitFor({ state: 'hidden' });
  await page.mouse.click(timePlot.x + timePlot.width * .8, timePlot.y + timePlot.height * .25);
  await page.getByRole('menuitem', { name: 'Edit note', exact: true }).click();
  await checkDialog('drawing-note-desktop');
  await dialog.getByLabel('Text on drawing', { exact: true }).fill('Bento vertical level');
  const noteSave = request('/api/markets/drawings', 'PUT');
  await dialog.getByRole('button', { name: 'Save text', exact: true }).click();
  assert((await noteSave).postDataJSON().drawings.some((drawing) => drawing.note === 'Bento vertical level'));
  console.log('OK - native time-alert payload and Bento drawing-note form with persisted edit');

  await page.getByRole('button', { name: 'Replay backtest', exact: true }).click();
  const history = page.locator('.b-sheet-layer:not([hidden]) .b-chart-sheet');
  await history.waitFor();
  await checkDialog('replay-desktop');
  await history.locator('input[type="date"]').fill('2023-12-15');
  await history.getByRole('button', { name: 'Open replay', exact: true }).click();
  await page.locator('.b-replay-panel').waitFor();
  const step = page.waitForRequest((r) => new URL(r.url()).pathname === '/api/markets/history' && r.postDataJSON()?.action === 'next');
  await page.locator('.b-replay-panel').getByRole('button', { name: '+1 candle', exact: true }).click(); await step;
  await page.locator('.b-replay-panel').getByRole('button', { name: 'Play', exact: true }).click();
  await page.locator('.b-replay-panel').getByRole('button', { name: 'Pause', exact: true }).click();
  await page.locator('.b-replay-panel').getByRole('button', { name: 'Exit', exact: true }).click();
  await page.locator('.b-replay-panel').waitFor({ state: 'hidden' });
  console.log('OK - shared replay on original chart, candle stepping, play/pause and exit');

  for (const width of [390, 720, 1024, 1920]) {
    await page.setViewportSize({ width, height: 900 });
    assert(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth));
    assert(await page.getByRole('button', { name: 'Select candle interval', exact: true }).isVisible());
    await page.getByRole('button', { name: /^Chart settings/ }).click();
    await dialog.locator('.b-region--skins').waitFor();
    await checkDialog(`chart-style-${width}`);
    if (width === 1024) {
      const styleSave = request('/api/markets/background', 'PUT');
      await dialog.getByRole('button', { name: 'Default', exact: true }).click();
      assert.equal((await styleSave).postDataJSON().id, 'default');
    }
    await page.keyboard.press('Escape');
  }
  // Chart sheets must not outlive navigation or leak chart styles into Bento.
  await page.getByRole('button', { name: /^Chart settings/ }).click();
  await page.locator('.b-sheet-layer:not([hidden]) .b-chart-sheet').waitFor();
  await page.evaluate(() => { location.hash = '#/alerts'; });
  await page.waitForSelector('.b-route-view--alerts');
  assert.equal(await page.locator('.b-sheet-layer').count(), 0);
  assert.equal(await page.evaluate(() => document.body.style.overflow), '');
  assert.equal(await page.locator('.modal-backdrop').count(), 0);
  assert.equal(await page.locator('.b-classic-chart').count(), 0);
  assert.equal(await page.locator('.b-alert-editor').isVisible(), false);
  assert.equal(await page.evaluate(() => document.body.classList.contains('is-chart-full')), false);
  assert.deepEqual(errors, []);
  console.log('OK - responsive shared chart and navigation cleanup/style isolation; no browser errors');

  // Replay continues after its prompt closes, but must still exit with the
  // chart route instead of leaking its overlay, playback timer or listeners.
  await go('markets');
  await page.locator('.b-market-picker[data-symbol="XAUUSD"]').waitFor();
  await page.getByRole('button', { name: 'Replay backtest', exact: true }).click();
  await history.locator('input[type="date"]').fill('2023-12-15');
  await history.getByRole('button', { name: 'Open replay', exact: true }).click();
  await page.locator('.b-replay-panel').getByRole('button', { name: 'Play', exact: true }).click();
  await page.evaluate(() => { location.hash = '#/alerts'; });
  await page.waitForSelector('.b-route-view--alerts');
  assert.equal(await page.locator('.b-replay-panel, .b-sheet-layer, .b-classic-chart').count(), 0);
  assert.equal(await page.evaluate(async () => (await import('/js/bus.js')).listenerCount('chart.update')), 0);
  assert.deepEqual(errors, []);
  console.log('OK - navigation exits running Bento replay after its prompt has closed');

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
