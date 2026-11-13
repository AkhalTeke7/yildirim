/** Reference dossier + journal regression in real Chromium, using a mock phone.
 * npm install --no-save --package-lock=false playwright-core @sparticuz/chromium
 * node tools/tests/bento-dossier-browser.cjs
 * Optional BENTO_PREVIEW_URL uses an already running sample preview.
 */
const assert = require('node:assert/strict');
const { spawn } = require('node:child_process');
const { readFile } = require('node:fs/promises');
const { chromium } = require('playwright-core');
let browser, server, page;

async function main() {
  let base = process.env.BENTO_PREVIEW_URL;
  if (!base) {
    base = 'http://127.0.0.1:18085';
    server = spawn(process.execPath, ['tools/preview-dashboard.mjs'], {
      env: { ...process.env, PORT: '18085' }, stdio: ['ignore', 'pipe', 'inherit'],
    });
    await new Promise((resolve, reject) => {
      const timeout = setTimeout(() => reject(Error('Preview startup timed out')), 15000);
      server.stdout.on('data', (data) => { if (String(data).includes('serving ')) { clearTimeout(timeout); resolve(); } });
      server.once('error', reject);
      server.once('exit', (code) => { clearTimeout(timeout); reject(Error(`Preview exited ${code}`)); });
    });
  }
  const { default: binary } = await import('@sparticuz/chromium');
  browser = await chromium.launch({ executablePath: await binary.executablePath(), args: binary.args, headless: true });
  const context = await browser.newContext({ viewport: { width: 1440, height: 1000 }, reducedMotion: 'reduce' });
  await context.addInitScript(() => {
    Object.defineProperty(navigator, 'clipboard', {
      configurable: true, value: { writeText: async (text) => { window.__copiedDossier = text; } },
    });
    Object.defineProperty(navigator, 'canShare', { configurable: true, value: () => true });
    Object.defineProperty(navigator, 'share', { configurable: true, value: async ({ files }) => {
      const file = files[0]; window.__sharedPng = { name: file.name, type: file.type, size: file.size };
    } });
  });
  page = await context.newPage();
  const errors = [];
  page.on('pageerror', (error) => errors.push(error.stack || error.message));
  const picture = (color, width = 240, height = 90) => `data:image/svg+xml;base64,${Buffer.from(`<svg xmlns="http://www.w3.org/2000/svg" width="${width}" height="${height}" viewBox="0 0 240 90"><rect width="240" height="90" fill="${color}"/><path d="M0 70 L55 30 100 55 180 12 240 25" fill="none" stroke="white" stroke-width="3"/></svg>`).toString('base64')}`;
  const localPath = '/data/user/0/com.pricealert.dossier/files/chart.jpg';
  const localUrl = picture('#4374c9', 1600, 600);
  const images = [
    // The phone returns a local source path and a separate browser-safe URL.
    { src: localPath, url: localUrl, caption: 'One minute', slot: 0 },
    { src: picture('#428a68'), caption: 'One hour', slot: 2 },
    { src: picture('#884a78'), caption: 'Overflow evidence', slot: 4 },
  ];
  let trades = Array.from({ length: 7 }, (_, i) => ({
    id: `ref-${i + 1}`, pair: i ? `Pair ${i}` : 'Gold / USD', direction: i === 1 ? 'short' : 'Long',
    outcome: i === 1 ? 'LOSS' : 'WIN', result: i === 1 ? 'LOSS' : 'WIN',
    pnl: i === 1 ? '-2%' : '+3%', pnlValue: i === 1 ? -2 : 3,
    journalDate: `2026-11-${String(12 - i).padStart(2, '0')}`, createdAt: 1000 - i,
    journal: i === 0 ? 'scalp' : i % 2 ? 'backtest' : 'live', timeframe: '1M',
    entry: '931.53', stop: '920', target: '950', exit: '945', risk: '1:3',
    strategies: i === 0 ? ['Breakout', 'Range', 'Legacy setup'] : i === 6 ? [] : ['Breakout', 'Range'],
    strategy: i === 6 ? 'Breakout, Legacy comma' : 'Breakout, Range', tags: 'chart, analysis, London, fourth',
    note: `Original notes ${i}`, entryReason: 'Saved entry reason', exitReason: 'Saved exit reason',
    emotion: 'Calm', mistake: 'Wait for confirmation', images: i === 0 ? images : [],
  }));
  let failEdit = false, putCount = 0, deletes = 0, duplicates = 0, created = 0, removedFolders = 0, statsMode = 'reported';
  let lastPayload = null, lastCreated = null, releaseSlow, markSlow;
  let folders = [
    { id: 'live', name: 'Live', builtin: true }, { id: 'backtest', name: 'Backtest', builtin: true },
    { id: 'scalp', name: 'Scalp', builtin: false },
  ];
  const slowStarted = new Promise((resolve) => { markSlow = resolve; });
  await page.route('**/api/journal/folders**', async (route) => {
    const request = route.request(), path = new URL(request.url()).pathname;
    if (path === '/api/journal/folders' && request.method() === 'GET') return route.fulfill({ json: { folders } });
    if (path === '/api/journal/folders/scalp' && request.method() === 'DELETE') {
      removedFolders++; folders = folders.filter((folder) => folder.id !== 'scalp');
      trades.forEach((trade) => { if (trade.journal === 'scalp') trade.journal = 'live'; });
      return route.fulfill({ json: { ok: true } });
    }
    return route.continue();
  });
  await page.route('**/api/journal/trades**', async (route) => {
    const request = route.request(), url = new URL(request.url()), method = request.method();
    const path = url.pathname;
    if (path === '/api/journal/trades' && method === 'GET') return route.fulfill({ json: { trades } });
    if (path === '/api/journal/trades' && method === 'POST') {
      lastCreated = request.postDataJSON(); created++;
      const trade = { ...lastCreated, id: `created-${created}`, outcome: lastCreated.result, pnlValue: null };
      trades.push(trade);
      return route.fulfill({ json: { ok: true, trade } });
    }
    const parts = path.split('/').filter(Boolean), id = decodeURIComponent(parts[3] || '');
    const index = trades.findIndex((item) => item.id === id);
    if (index < 0) return route.continue();
    if (method === 'PUT') {
      putCount++;
      if (failEdit) return route.fulfill({ status: 503, json: { error: 'Mock edit failed' } });
      lastPayload = request.postDataJSON();
      // Model the phone's returned URL while keeping its original local path.
      const returnedImages = (lastPayload.images || []).map((image) => ({
        ...image, url: image.src === localPath ? localUrl : image.src,
      }));
      trades[index] = { ...trades[index], ...lastPayload, images: returnedImages };
      return route.fulfill({ json: { ok: true, trade: trades[index] } });
    }
    if (method === 'POST' && parts[4] === 'duplicate') {
      duplicates++;
      trades.push({ ...trades[index], id: `copy-${duplicates}` });
      return route.fulfill({ json: { ok: true } });
    }
    if (method === 'DELETE') {
      deletes++; trades = trades.filter((item) => item.id !== id);
      return route.fulfill({ json: { ok: true } });
    }
    return route.continue();
  });
  await page.route('**/api/journal/stats**', async (route) => {
    const scope = new URL(route.request().url()).searchParams.get('journal');
    if (statsMode === 'race' && scope === 'live') {
      await new Promise((resolve) => { releaseSlow = resolve; markSlow(); });
    }
    const json = statsMode === 'missing' ? {}
      : statsMode === 'undefined' ? { net: 3, trades: 1, winRate: null, profitFactor: null, equity: [0, 3] }
        : statsMode === 'empty' ? { net: 0, trades: 0, winRate: null, profitFactor: null, equity: [0] }
          : statsMode === 'race' ? { net: scope === 'live' ? 777 : 42, trades: 1, winRate: 100, profitFactor: null, equity: [0, 1] }
            : { trades: 7, net: 16, winRate: 75, profitFactor: 3.87, equity: [0, -1, 1, 2, 5, 6] };
    await route.fulfill({ json });
  });
  await page.route('https://example.test/**', (route) => route.fulfill({
    contentType: 'image/svg+xml', body: '<svg xmlns="http://www.w3.org/2000/svg" width="120" height="60"/>',
  }));
  const open = async () => {
    await page.getByRole('button', { name: 'View dossier Gold / USD #01' }).click();
    await page.locator('.b-dossier-sheet').waitFor();
  };
  const dossier = () => page.locator('.b-dossier-sheet');
  const goJournal = async (route = 'journal') => {
    await page.goto(`${base}/bento.html#/${route}`);
    await page.waitForSelector('.b-route-view--journal .b-journal-card');
  };
  await goJournal();
  assert.equal(await page.locator('.b-journal-inspector').count(), 0);
  assert.equal(await page.locator('.b-dossier-sheet').count(), 0, 'a detail is never auto-opened');
  assert.equal(await page.locator('.b-journal-card').count(), 5);
  assert.equal(await page.locator('.b-journal-metric--win .b-journal-metric__value').innerText(), '75%');
  assert.equal(await page.locator('.b-journal-metric--factor .b-journal-metric__value').innerText(), '3.87');
  assert((await page.locator('.b-region--hero .b-tile__value').innerText()).includes('+16.00%'));
  assert(await page.getByText('SHOW 2 MORE DOSSIERS', { exact: true }).isVisible());
  const geometry = await page.evaluate(() => {
    const rect = (s) => document.querySelector(s).getBoundingClientRect();
    const cards = [...document.querySelectorAll('.b-journal-card')].map((n) => n.getBoundingClientRect());
    const hero = rect('.b-region--hero'), metrics = rect('.b-region--metrics');
    return { hero: hero.height, metrics: metrics.height, firstY: cards[0].y, secondY: cards[1].y,
      firstX: cards[0].x, secondX: cards[1].x };
  });
  assert(Math.abs(geometry.hero - geometry.metrics) < 1, 'summary columns share a height');
  assert(Math.abs(geometry.firstY - geometry.secondY) < 1 && geometry.secondX > geometry.firstX, 'gallery has two columns');
  await page.getByText('SHOW 2 MORE DOSSIERS', { exact: true }).click();
  assert.equal(await page.locator('.b-journal-card').count(), 7);
  assert(await page.locator('.b-journal-card').nth(5).evaluate((node) => node === document.activeElement),
    'show more moves keyboard focus to the first newly revealed dossier');
  await page.locator('.b-region--search input').fill('pair:Gold');
  assert.equal(await page.locator('.b-journal-card').count(), 1);
  await page.locator('.b-region--search input').fill('');
  await page.getByLabel('Outcome', { exact: true }).focus();
  await page.getByLabel('Outcome', { exact: true }).selectOption('LOSS');
  assert.equal(await page.locator('.b-journal-card').count(), 1);
  assert.equal(await page.evaluate(() => document.activeElement.getAttribute('aria-label')), 'Outcome',
    'filter repaint retains keyboard focus');
  assert((await page.locator('.b-journal-card').innerText()).includes('Pair 1'));
  await page.getByLabel('Pair', { exact: true }).selectOption('Gold / USD');
  assert.equal(await page.locator('.b-journal-card').count(), 0, 'filters combine instead of replacing one another');
  await page.getByLabel('Pair', { exact: true }).selectOption('');
  await page.getByLabel('Outcome', { exact: true }).selectOption('');
  await page.getByLabel('Direction', { exact: true }).selectOption('Short');
  assert.equal(await page.locator('.b-journal-card').count(), 1);
  await page.getByLabel('Direction', { exact: true }).selectOption('');
  await page.getByLabel('Strategy', { exact: true }).selectOption('Legacy setup');
  assert.equal(await page.locator('.b-journal-card').count(), 1, 'deleted strategies remain filterable');
  await page.getByLabel('Strategy', { exact: true }).selectOption('Legacy comma');
  assert.equal(await page.locator('.b-journal-card').count(), 1, 'comma-delimited legacy strategies remain filterable');
  await page.getByLabel('Strategy', { exact: true }).selectOption('');

  await open();
  assert.equal(await dossier().getAttribute('role'), 'dialog');
  assert.equal(await dossier().getAttribute('aria-modal'), 'true');
  await page.waitForFunction(() => document.activeElement?.getAttribute('aria-label') === 'Back');
  assert.equal(await page.evaluate(() => document.body.style.overflow), 'hidden');
  await dossier().getByRole('button', { name: 'Copy summary', exact: true }).focus();
  await page.keyboard.press('Tab');
  assert.equal(await page.evaluate(() => document.activeElement?.getAttribute('aria-label')), 'Back');
  await page.keyboard.press('Shift+Tab');
  assert.equal(await page.evaluate(() => document.activeElement?.textContent.trim()), 'Copy summary');
  const tiles = dossier().locator('.b-dossier-tile');
  assert.equal(await tiles.count(), 8);
  const marks = await tiles.evaluateAll((nodes) => nodes.map((node) => ({
    number: node.querySelector('.b-dossier-tile__index').textContent,
    glyph: node.querySelector('.b-dossier-badge').dataset.glyph,
    shape: node.querySelector('.b-dossier-badge').dataset.shape,
    motifPosition: getComputedStyle(node.querySelector('.b-dossier-motif')).position,
  })));
  assert.deepEqual(marks.map((m) => m.number), ['01', '02', '03', '04', '05', '06', '07', '08']);
  assert.equal(new Set(marks.map((m) => m.glyph)).size, 8);
  assert.equal(new Set(marks.map((m) => m.shape)).size, 5);
  assert(marks.every((m) => m.motifPosition === 'absolute'));
  assert.equal(await dossier().locator('.b-dossier-tile--tags .b-chip').count(), 4);
  assert(await dossier().getByText('Saved entry reason', { exact: true }).isVisible());
  assert((await dossier().locator('.b-dossier-exit').innerText()).includes('945'));
  assert((await dossier().locator('.b-dossier-tile--target').innerText()).includes('950'));
  assert.equal(await dossier().locator('.b-dossier-chart img').getAttribute('alt'), 'One minute');
  await dossier().locator('.b-dossier-chart__image').click();
  const viewer = page.locator('.b-dossier-lightbox');
  await viewer.waitFor();
  assert(await dossier().evaluate((node) => node.closest('.b-sheet-layer').hidden));
  assert.equal(await viewer.locator('img').getAttribute('alt'), 'One minute');
  assert.equal(await viewer.getAttribute('role'), 'dialog');
  await viewer.getByRole('button', { name: 'Actual size', exact: true }).click();
  assert.equal(await viewer.getByRole('button', { name: 'Fit to window', exact: true }).getAttribute('aria-pressed'), 'true');
  const actualImage = await viewer.locator('.b-dossier-lightbox__viewport').evaluate((node) => ({
    actual: node.classList.contains('is-actual'), width: node.scrollWidth,
    natural: node.querySelector('img').naturalWidth,
    left: node.querySelector('img').getBoundingClientRect().left - node.getBoundingClientRect().left,
  }));
  assert(actualImage.actual && actualImage.width === actualImage.natural && Math.abs(actualImage.left) <= 1,
    'actual size is scrollable from the entire left edge');
  await page.keyboard.press('Escape');
  assert(await dossier().isVisible(), 'the image viewer closes back to the dossier');
  assert(await dossier().locator('.b-dossier-chart__image').evaluate((node) => node === document.activeElement));
  await dossier().getByRole('button', { name: 'Next chart', exact: true }).click();
  assert.equal(await page.evaluate(() => document.activeElement?.getAttribute('aria-label')), 'Next chart');
  assert(await dossier().getByText('No chart snapshot', { exact: true }).isVisible(), 'empty slot remains empty');
  await dossier().getByRole('button', { name: 'Next chart', exact: true }).click();
  assert.equal(await dossier().locator('.b-dossier-chart img').getAttribute('alt'), 'One hour');
  await dossier().getByRole('button', { name: 'Next chart', exact: true }).click();
  assert.equal(await dossier().locator('.b-dossier-chart img').getAttribute('alt'), 'Overflow evidence');
  assert((await dossier().locator('.b-dossier-chart').innerText()).includes('04 / 04'));
  await dossier().getByRole('button', { name: 'Copy summary', exact: true }).click();
  const copied = await page.evaluate(() => window.__copiedDossier);
  assert(copied.includes('Entry 931.53 / Stop 920 / Target 950 / Exit 945'));
  assert(copied.includes('Result +3.00%'));
  await dossier().getByRole('button', { name: 'Share result', exact: true }).click();
  const share = page.locator('.b-share-sheet');
  await share.waitFor();
  assert(await dossier().evaluate((node) => node.closest('.b-sheet-layer').hidden));
  await share.locator('canvas').waitFor({ timeout: 60000 });
  const [download] = await Promise.all([
    page.waitForEvent('download'), share.getByRole('button', { name: 'Save image', exact: true }).click(),
  ]);
  assert.equal(download.suggestedFilename(), 'trade-ref-1.png');
  const pngBytes = await readFile(await download.path());
  assert.deepEqual(pngBytes.subarray(0, 8), Buffer.from([137, 80, 78, 71, 13, 10, 26, 10]));
  await share.getByRole('button', { name: 'Share PNG', exact: true }).click();
  await page.waitForFunction(() => window.__sharedPng?.size > 0);
  assert.deepEqual(await page.evaluate(() => window.__sharedPng),
    { name: 'trade-ref-1.png', type: 'image/png', size: pngBytes.length });
  await page.keyboard.press('Escape');
  assert(await dossier().isVisible(), 'share closes back to the dossier');
  await dossier().getByRole('button', { name: 'Close dossier', exact: true }).click();
  assert.equal(await page.evaluate(() => document.body.style.overflow), '');
  assert(await page.getByRole('button', { name: 'View dossier Gold / USD #01' }).evaluate((n) => n === document.activeElement));

  await open();
  await page.locator('.b-sheet-layer__scrim').click({ position: { x: 4, y: 4 } });
  await dossier().waitFor({ state: 'hidden' });
  assert(await page.getByRole('button', { name: 'View dossier Gold / USD #01' }).evaluate((n) => n === document.activeElement));
  await open();
  await dossier().getByRole('button', { name: 'Edit dossier', exact: true }).click();
  const editor = page.locator('.b-sheet-layer:not([hidden]) .b-sheet:not(.b-dossier-sheet)');
  await editor.getByLabel('Journal folder').locator('option[value="scalp"]').waitFor({ state: 'attached' });
  assert.equal(await editor.getByLabel('Journal folder').inputValue(), 'scalp');
  assert.equal(await editor.locator('.b-journal-editor-image img').first().getAttribute('src'), localUrl,
    'local images are previewed via the phone URL, not the private file path');
  assert(await editor.getByRole('button', { name: 'Legacy setup', exact: true }).isVisible());
  await editor.getByRole('button', { name: 'Legacy setup', exact: true }).click();
  await editor.getByLabel('Journal folder').selectOption('backtest');
  await editor.getByLabel('Timeframe').fill('15M');
  await editor.getByLabel('Notes', { exact: true }).fill('Notes after editing');
  await editor.locator('summary').click();
  await editor.getByLabel('Entry reason', { exact: true }).fill('Updated entry reason');
  await editor.getByLabel('Caption 1', { exact: true }).fill('Updated caption');
  await editor.getByLabel('Chart image URL').fill('https://example.test/chart.png');
  await editor.getByRole('button', { name: 'Add link', exact: true }).click();
  await editor.locator('input[type=file]').setInputFiles({ name: 'attached.png', mimeType: 'image/png', buffer: pngBytes });
  await editor.getByRole('button', { name: 'Remove chart 5', exact: true }).waitFor();
  await editor.getByLabel('Chart image URL').fill('file:///not-a-web-image.png');
  await editor.getByRole('button', { name: 'Add link', exact: true }).click();
  assert(await editor.getByText('Enter an HTTP or HTTPS image URL.', { exact: true }).isVisible());
  await editor.getByLabel('Chart image URL').fill('https://example.test/sixth.png');
  await editor.getByRole('button', { name: 'Add link', exact: true }).click();
  assert.equal(await editor.locator('.b-journal-editor-image').count(), 6);
  await editor.getByLabel('Chart image URL').fill('https://example.test/seventh.png');
  await editor.getByRole('button', { name: 'Add link', exact: true }).click();
  assert(await editor.getByText('A dossier can contain up to six images.', { exact: true }).isVisible());
  await editor.locator('input[type=file]').setInputFiles({ name: 'seventh.png', mimeType: 'image/png', buffer: pngBytes });
  assert.equal(await editor.locator('.b-journal-editor-image').count(), 6, 'uploads also respect the six-image limit');
  await editor.getByRole('button', { name: 'Remove chart 6', exact: true }).click();
  await editor.locator('input[type=file]').setInputFiles([
    { name: 'sixth.png', mimeType: 'image/png', buffer: pngBytes },
    { name: 'seventh.png', mimeType: 'image/png', buffer: pngBytes },
  ]);
  await editor.getByRole('button', { name: 'Remove chart 6', exact: true }).waitFor();
  assert.equal(await editor.locator('.b-journal-editor-image').count(), 6, 'a multi-file selection admits only remaining capacity');
  assert(await editor.getByText('A dossier can contain up to six images.', { exact: true }).isVisible());
  await editor.getByRole('button', { name: 'Remove chart 6', exact: true }).click();
  await editor.locator('input[type=file]').setInputFiles({ name: 'bad.jpg', mimeType: 'image/jpeg', buffer: Buffer.from('not an image') });
  await page.waitForFunction(() => !document.querySelector('.b-sheet-layer:not([hidden]) input[type=file]')?.disabled);
  assert.equal(await editor.locator('.b-journal-editor-image').count(), 5, 'failed uploads do not occupy a slot');
  failEdit = true;
  await editor.getByRole('button', { name: 'Save dossier', exact: true }).click();
  await page.getByText('Mock edit failed', { exact: true }).waitFor();
  assert(await editor.getByRole('button', { name: 'Save dossier', exact: true }).isEnabled());
  failEdit = false;
  await editor.getByRole('button', { name: 'Save dossier', exact: true }).click();
  await dossier().getByText('Notes after editing', { exact: true }).waitFor();
  await page.waitForFunction(() => document.activeElement?.getAttribute('aria-label') === 'Edit dossier');
  assert.equal(putCount, 2);
  assert.equal(trades[0].entryReason, 'Updated entry reason');
  assert.equal(trades[0].exitReason, 'Saved exit reason');
  assert(!Object.hasOwn(lastPayload, 'exitReason'), 'unchanged legacy details are not overwritten');
  assert.equal(trades[0].journal, 'backtest');
  assert((await dossier().locator('.b-dossier-top__eyebrow').innerText()).includes('BACKTEST'));
  assert((await dossier().locator('.b-dossier-tile--time').innerText()).includes('15M'));
  assert(!lastPayload.strategies.includes('Legacy setup'));
  assert.equal(trades[0].images.length, 5);
  assert.equal(lastPayload.images[0].src, localPath);
  assert.equal(lastPayload.images[0].caption, 'Updated caption');
  assert.deepEqual(lastPayload.images.map((image) => image.slot), [0, 2, 4, 1, 3]);
  assert(!Object.hasOwn(lastPayload, 'direction'), 'unchanged direction is not rewritten');
  assert(lastPayload.images.every((image) => !Object.hasOwn(image, 'url')));
  await dossier().getByRole('button', { name: 'Duplicate', exact: true }).click();
  await page.waitForFunction(() => document.querySelector('.b-toast-layer')?.textContent.includes('Trade duplicated'));
  assert.equal(duplicates, 1);
  assert(await dossier().isVisible());
  page.once('dialog', (dialog) => dialog.dismiss());
  await dossier().getByRole('button', { name: 'Delete dossier', exact: true }).click();
  assert.equal(deletes, 0);
  assert(await dossier().isVisible(), 'cancel keeps the dossier');
  page.once('dialog', (dialog) => dialog.accept());
  await dossier().getByRole('button', { name: 'Delete dossier', exact: true }).click();
  await dossier().waitFor({ state: 'hidden' });
  assert.equal(deletes, 1);
  assert(!trades.some((trade) => trade.id === 'ref-1'));

  // A legacy extra without a slot must stay extra when the three named images
  // are removed, rather than silently moving into the empty 1M slot.
  const legacy = trades.find((trade) => trade.id === 'ref-2');
  legacy.direction = 'Analysis'; legacy.outcome = 'ANALYSIS'; legacy.result = 'ANALYSIS';
  legacy.images = [0, 1, 2].map((slot) => ({ src: picture('#235975'), caption: `Named ${slot}`, slot }));
  legacy.images.push({ src: picture('#8a4368'), caption: 'Legacy extra', slot: null });
  await goJournal('journal/trade/ref-2');
  await dossier().getByRole('button', { name: 'Edit dossier', exact: true }).click();
  await editor.getByLabel('Direction', { exact: true }).waitFor();
  assert.equal(await editor.getByLabel('Direction', { exact: true }).inputValue(), 'Analysis');
  for (let i = 0; i < 3; i++) await editor.getByRole('button', { name: 'Remove chart 1', exact: true }).click();
  await editor.getByRole('button', { name: 'Save dossier', exact: true }).click();
  await editor.waitFor({ state: 'hidden' });
  await dossier().getByText('No chart snapshot', { exact: true }).waitFor();
  await page.waitForFunction(() => document.querySelector('.b-dossier-sheet') &&
    document.activeElement?.getAttribute('aria-label') === 'Edit dossier');
  assert(!Object.hasOwn(lastPayload, 'direction'));
  assert.equal(trades.find((trade) => trade.id === 'ref-2').direction, 'Analysis');
  assert.deepEqual(lastPayload.images.map((image) => image.slot), [3]);
  for (let i = 0; i < 3; i++) await dossier().getByRole('button', { name: 'Next chart', exact: true }).click();
  assert.equal(await dossier().locator('.b-dossier-chart img').getAttribute('alt'), 'Legacy extra');
  await page.keyboard.press('Escape');

  // Creating from a selected folder submits that folder and the Analysis
  // direction rather than silently defaulting to Live/Long.
  await goJournal();
  await page.getByRole('button', { name: 'Backtest', exact: true }).click();
  await page.getByRole('button', { name: 'New trade', exact: true }).click();
  await editor.getByRole('button', { name: 'Breakout', exact: true }).waitFor();
  assert.equal(await editor.getByLabel('Journal folder').inputValue(), 'backtest');
  await editor.getByRole('button', { name: 'File the dossier', exact: true }).click();
  assert(await editor.getByText('Enter an instrument', { exact: true }).isVisible());
  await editor.getByLabel('Instrument').fill('New analysis');
  await editor.getByLabel('Direction', { exact: true }).selectOption('Analysis');
  await editor.getByLabel('Outcome', { exact: true }).selectOption('ANALYSIS');
  await editor.getByRole('button', { name: 'File the dossier', exact: true }).click();
  assert(await editor.getByText('Add notes or at least one chart', { exact: true }).isVisible());
  await editor.getByLabel('Notes', { exact: true }).fill('A real analysis note');
  await editor.getByRole('button', { name: 'File the dossier', exact: true }).click();
  await editor.waitFor({ state: 'hidden' });
  assert.equal(created, 1);
  assert.equal(lastCreated.journal, 'backtest');
  assert.equal(lastCreated.direction, 'Analysis');
  assert.equal(lastCreated.result, 'ANALYSIS');
  assert.equal(lastCreated.note, 'A real analysis note');

  // Removing a selected custom folder returns to Live and keeps its entries.
  // Built-in folders cannot be deleted; cancellation must be harmless.
  const relocated = trades.find((trade) => trade.id === 'ref-4');
  relocated.journal = 'scalp';
  await page.getByRole('button', { name: 'Scalp', exact: true }).click();
  await page.getByRole('button', { name: 'Manage', exact: true }).click();
  const manage = page.getByRole('dialog', { name: 'Folders & strategies' });
  assert.equal(await manage.getByRole('button', { name: 'Delete folder Live' }).count(), 0);
  assert.equal(await manage.getByRole('button', { name: 'Delete folder Backtest' }).count(), 0);
  page.once('dialog', (dialog) => dialog.dismiss());
  await manage.getByRole('button', { name: 'Delete folder Scalp' }).click();
  assert.equal(removedFolders, 0);
  page.once('dialog', (dialog) => dialog.accept());
  await manage.getByRole('button', { name: 'Delete folder Scalp' }).click();
  await manage.getByRole('button', { name: 'Delete folder Scalp' }).waitFor({ state: 'detached' });
  assert.equal(removedFolders, 1);
  assert.equal(relocated.journal, 'live');
  await manage.getByRole('button', { name: 'Close', exact: true }).click();
  await page.locator('.b-journal-card').filter({ hasText: relocated.pair }).waitFor();
  assert.match(await page.locator('.b-region--hero').innerText(), /Live/);
  assert.equal(await page.locator('.b-journal-card').count(), 4);

  // Direct links and resizing use the same sheet rather than a desktop inspector.
  for (const width of [320, 390, 720, 721, 768, 1024, 1440]) {
    await page.setViewportSize({ width, height: 844 });
    // Changing only a hash to itself does not navigate after Escape.
    await goJournal();
    await goJournal('journal/trade/ref-2');
    await dossier().waitFor();
    assert.equal(await dossier().locator('.b-dossier-tile').count(), 8);
    assert.equal(await page.locator('.b-journal-inspector').count(), 0);
    const size = await page.evaluate(() => ({ scroll: document.documentElement.scrollWidth,
      width: innerWidth, dialog: document.querySelector('.b-dossier-sheet').getBoundingClientRect().width }));
    assert(size.scroll <= width + 1 && size.dialog <= width, JSON.stringify(size));
    if (width === 320) {
      for (let i = 0; i < 3; i++) await dossier().getByRole('button', { name: 'Next chart', exact: true }).click();
      await dossier().locator('.b-dossier-chart__image').click();
      await viewer.waitFor();
      const viewerWidth = await viewer.evaluate((node) => node.getBoundingClientRect().width);
      assert(viewerWidth <= width, `mobile chart viewer fits ${width}px`);
      await page.keyboard.press('Escape');
      assert(await dossier().isVisible());
    }
    await page.keyboard.press('Escape');
    await dossier().waitFor({ state: 'hidden' });
  }
  await page.route('https://example.test/missing.png', (route) => route.fulfill({ status: 404, body: 'Missing' }));
  trades.find((trade) => trade.id === 'ref-2').images = [{ src: 'https://example.test/missing.png', slot: 0 }];
  await goJournal();
  await goJournal('journal/trade/ref-2');
  await dossier().getByText('Could not load this chart', { exact: true }).waitFor();
  assert.equal(await dossier().locator('.b-dossier-chart__frame img').count(), 0,
    'an unavailable saved image is an explicit state, not a fabricated chart');
  await page.keyboard.press('Escape');

  // Missing statistics are derived only from realised results, in the selected
  // folder. The fixture deliberately stores large projections on open plans.
  const row = (id, result, pnl, pnlValue, journal = 'live') => ({
    id, pair: id, result, outcome: result, pnl, pnlValue, journal, direction: 'Long',
    journalDate: '2026-11-12', createdAt: Number(id.split('-').at(-1)) || 0,
    note: 'Saved note', strategies: ['Breakout'], tags: '', images: [], timeframe: '',
  });
  trades = [row('Missing-6', 'WIN', '', null), row('Open-5', 'RUNNING', '+1000%', 1000),
    row('Analysis-4', 'ANALYSIS', '+500%', 500, 'backtest'), row('Win-3', 'WIN', '+3%', 3),
    row('Flat-2', 'BE', '0%', 0), row('Loss-1', 'LOSS', '-2%', -2)];
  statsMode = 'missing';
  await goJournal('journal?case=fallback');
  assert((await page.locator('.b-region--hero .b-tile__value').innerText()).includes('+1.00%'));
  assert((await page.locator('.b-region--hero .b-tile__head').innerText()).includes('4 TRADES'));
  assert.equal(await page.locator('.b-journal-metric--win .b-journal-metric__value').innerText(), '67%');
  assert.equal(await page.locator('.b-journal-metric--factor .b-journal-metric__value').innerText(), '1.50');
  for (const name of ['Missing-6', 'Open-5', 'Analysis-4']) {
    assert.equal(await page.locator('.b-journal-card').filter({ hasText: name }).locator('.b-journal-card__pnl').innerText(), '—');
  }
  assert((await page.locator('.b-journal-card').filter({ hasText: 'Open-5' }).locator('.b-journal-card__foot').innerText()).includes('—'));
  await page.getByLabel('Outcome', { exact: true }).selectOption('OPEN');
  assert.equal(await page.locator('.b-journal-card').count(), 1, 'running aliases match the Open filter');
  assert((await page.locator('.b-journal-card').innerText()).includes('Open-5'));
  await page.getByLabel('Outcome', { exact: true }).selectOption('');
  await page.getByLabel('Search', { exact: true }).fill('out:open');
  assert.equal(await page.locator('.b-journal-card').count(), 1, 'fielded search uses the normalized outcome');
  await page.getByLabel('Search', { exact: true }).fill('');
  await page.getByRole('button', { name: /View dossier Open-5/ }).click();
  await dossier().getByRole('button', { name: 'Edit dossier', exact: true }).click();
  await editor.getByLabel('Outcome', { exact: true }).waitFor();
  assert.equal(await editor.getByLabel('Outcome', { exact: true }).inputValue(), 'OPEN');
  await editor.getByRole('button', { name: 'Save dossier', exact: true }).click();
  await editor.waitFor({ state: 'hidden' });
  assert(!Object.hasOwn(lastPayload, 'result'), 'an unchanged legacy outcome is not rewritten');
  assert.equal(trades.find((trade) => trade.id === 'Open-5').result, 'RUNNING');
  await page.keyboard.press('Escape');
  await page.getByLabel('Sort', { exact: true }).selectOption('best');
  assert.equal(await page.locator('.b-journal-card__identity > strong').first().innerText(), 'Win-3');
  await page.getByRole('button', { name: 'Backtest', exact: true }).click();
  await page.waitForFunction(() => document.querySelector('.b-region--hero .b-tile__value')?.textContent.includes('+0.00%'));
  assert.equal(await page.locator('.b-journal-card').count(), 1);
  assert.equal(await page.locator('.b-journal-metric--win .b-journal-metric__value').innerText(), '—');
  assert.equal(await page.locator('.b-journal-metric--factor .b-journal-metric__value').innerText(), '—');
  assert.equal(await page.locator('.b-journal-metric__bars').count(), 0, 'an undefined ratio has no invented bars');
  await page.getByRole('button', { name: /View dossier Analysis-4/ }).click();
  assert.equal(await dossier().locator('.b-dossier-chips__pnl').innerText(), '—');
  assert.equal(await dossier().locator('.b-dossier-tile--time .b-dossier-tile__value').innerText(), '—');
  await page.keyboard.press('Escape');

  // Explicit null has a meaning too: no losses means factor is undefined, not
  // the sum of wins; the phone can also report a zero factor for only losses.
  trades = [row('Win-3', 'WIN', '+3%', 3)];
  statsMode = 'undefined';
  await goJournal('journal?case=undefined');
  assert.equal(await page.locator('.b-journal-metric--win .b-journal-metric__value').innerText(), '—');
  assert.equal(await page.locator('.b-journal-metric--factor .b-journal-metric__value').innerText(), '—');
  statsMode = 'missing';
  await goJournal('journal?case=only-wins');
  assert.equal(await page.locator('.b-journal-metric--win .b-journal-metric__value').innerText(), '100%');
  assert.equal(await page.locator('.b-journal-metric--factor .b-journal-metric__value').innerText(), '—');
  trades = [row('Loss-1', 'LOSS', '-2%', -2)];
  await goJournal('journal?case=only-losses');
  assert.equal(await page.locator('.b-journal-metric--factor .b-journal-metric__value').innerText(), '0.00');
  trades = [];
  statsMode = 'empty';
  await page.goto(`${base}/bento.html#/journal?case=empty`);
  await page.getByText('No dossiers match', { exact: true }).waitFor();
  assert.equal(await page.locator('.b-journal-metric--win .b-journal-metric__value').innerText(), '—');
  assert.equal(await page.locator('.b-journal-metric--factor .b-journal-metric__value').innerText(), '—');
  assert.equal(await page.locator('.b-region--hero .b-tile__spark').count(), 0);

  trades = [row('Win-3', 'WIN', '+3%', 3), row('Analysis-4', 'ANALYSIS', '+500%', 500, 'backtest')];
  statsMode = 'race';
  await goJournal('journal?case=race');
  await page.getByRole('button', { name: 'Live', exact: true }).click();
  await slowStarted;
  await page.getByRole('button', { name: 'Backtest', exact: true }).click();
  await page.waitForFunction(() => document.querySelector('.b-region--hero .b-tile__value')?.textContent.includes('+42.00%'));
  const slowResponse = page.waitForResponse((response) => response.url().includes('/api/journal/stats?journal=live'));
  releaseSlow();
  await (await slowResponse).finished();
  await page.evaluate(() => new Promise(requestAnimationFrame));
  assert((await page.locator('.b-region--hero .b-tile__value').innerText()).includes('+42.00%'),
    'a late response for Live cannot replace Backtest statistics');
  assert.deepEqual(errors, []);
  console.log('OK — reference gallery, accessible sheet/deep links at seven widths, actual image upload/slots, PNG share, editing/retry/CRUD, filters and realised statistics');
}
main().catch(async (error) => {
  console.error(error);
  if (page) await page.screenshot({ path: '/tmp/bento-dossier-failure.png', fullPage: true }).catch(() => {});
  process.exitCode = 1;
}).finally(async () => { await browser?.close(); server?.kill('SIGTERM'); });
