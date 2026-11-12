/** Real Chromium regression test for the web-only Bento desktop composition.
 * npm install --no-save --package-lock=false playwright-core @sparticuz/chromium
 * node tools/tests/bento-desktop-browser.cjs
 * Optional: BENTO_PREVIEW_URL, BENTO_SCREENSHOTS (outside the repository).
 * Uses only the development preview's explicitly labelled sample API data.
 */
const assert = require('node:assert/strict');
const { spawn } = require('node:child_process');
const { mkdir } = require('node:fs/promises');
const path = require('node:path');
const { chromium } = require('playwright-core');
const ROOT = path.resolve(__dirname, '../..');
const ROUTES = ['markets', 'alerts', 'journal', 'analysis', 'checklist', 'sessions', 'news',
  'ai', 'indicators', 'settings', 'server', 'inbox', 'feedback', 'chart-style', 'capabilities'];
let server, browser, debugPage;

async function main() {
  let base = process.env.BENTO_PREVIEW_URL;
  if (!base) {
    const port = 18083;
    server = spawn(process.execPath, ['tools/preview-dashboard.mjs'], {
      cwd: ROOT, env: { ...process.env, PORT: String(port) }, stdio: ['ignore', 'pipe', 'pipe'],
    });
    await new Promise((resolve, reject) => {
      const timeout = setTimeout(() => reject(Error('Preview startup timed out')), 15000);
      server.stdout.on('data', (data) => { if (String(data).includes('serving ')) { clearTimeout(timeout); resolve(); } });
      server.once('error', reject);
      server.once('exit', (code) => { clearTimeout(timeout); reject(Error(`Preview exited ${code}`)); });
    });
    base = `http://127.0.0.1:${port}`;
  }
  const { default: binary } = await import('@sparticuz/chromium');
  browser = await chromium.launch({ executablePath: await binary.executablePath(), args: binary.args, headless: true });
  let context = await browser.newContext({ viewport: { width: 1440, height: 1000 }, reducedMotion: 'reduce' });
  let page = await context.newPage();
  debugPage = page;
  const errors = [];
  page.on('pageerror', (error) => errors.push(error.stack || error.message));
  // Keep the Lambda single-process Chromium's document churn bounded. Each
  // interaction group still uses real pointer/keyboard events, not forced clicks.
  async function freshBrowser() {
    await browser.close();
    browser = await chromium.launch({ executablePath: await binary.executablePath(), args: binary.args, headless: true });
    context = await browser.newContext({ viewport: { width: 1440, height: 1000 }, reducedMotion: 'reduce' });
    page = await context.newPage(); debugPage = page;
    page.on('pageerror', (error) => errors.push(error.stack || error.message));
  }
  const screenshots = process.env.BENTO_SCREENSHOTS;
  if (screenshots) await mkdir(screenshots, { recursive: true });
  async function go(route) {
    await page.goto(`${base}/bento.html#/${route}`);
    await page.waitForSelector(`.b-route-view--${route.split('/')[0]}`, { timeout: 15000 });
    assert(!(await page.locator('.b-screen').innerText()).includes('This page could not be drawn'), route);
    await page.evaluate(() => document.fonts.ready);
  }
  for (const width of [768, 1024, 1440, 1920, 2560, 390, 720]) {
    await page.setViewportSize({ width, height: 1000 });
    for (const route of ROUTES) {
      await go(route);
      const geometry = await page.evaluate(() => {
        const rect = (selector) => document.querySelector(selector)?.getBoundingClientRect().toJSON();
        const visible = (selector) => { const style = getComputedStyle(document.querySelector(selector)); return style.display !== 'none' && style.visibility !== 'hidden'; };
        return { scroll: document.documentElement.scrollWidth, app: rect('.b-app'), main: rect('.b-screen'),
          sidebar: visible('.b-desktop-sidebar'), tabs: visible('.b-bottom-nav'),
          stylesheet: document.querySelector('link[href="/styles/bento-desktop.css"]').media };
      });
      assert(geometry.scroll <= width + 1, `${route} at ${width}px overflows horizontally (${geometry.scroll})`);
      assert.equal(geometry.stylesheet, '(min-width: 721px)');
      if (width > 720) {
        assert.equal(geometry.app.width, width, `${route} must not retain the 480px phone plate`);
        assert(geometry.main.width > width * .65, `${route} must use the available desktop workspace`);
        assert(!geometry.sidebar && !geometry.tabs, `${route} starts with the desktop drawer closed and no handset tabs`);
        assert(geometry.main.width >= width - 65, `${route} reclaims the sidebar column`);
        assert.equal(await page.locator('.b-desktop-menu-toggle').getAttribute('aria-expanded'), 'false');
        await page.locator(`.b-desktop-link[data-route="${route}"][aria-current="page"]`).waitFor({ state: 'attached' });
      } else {
        assert(geometry.app.width <= 480, `${route} retains the original handset width`);
        assert(!geometry.sidebar && geometry.tabs, `${route} retains handset navigation`);
      }
      if (width === 1440 && screenshots) await page.screenshot({ path: path.join(screenshots, `${route}.png`), fullPage: true });
    }
    console.log(`OK - all ${ROUTES.length} routes at ${width}px`);
  }

  await freshBrowser();
  // Classic-style drawer: closed by default, no layout shift, complete route
  // navigation, keyboard containment, scrim / close / Escape and resize.
  await page.setViewportSize({ width: 1440, height: 1000 });
  await go('markets');
  const chartWidth = (await page.locator('.b-region--plot').boundingBox()).width;
  const openMenu = async () => {
    await page.getByRole('button', { name: 'Open the menu', exact: true }).click();
    await page.waitForSelector('.b-desktop-sidebar.is-open');
    assert.equal(await page.locator('.b-desktop-menu-toggle').getAttribute('aria-expanded'), 'true');
    assert(!(await page.locator('.b-desktop-sidebar').evaluate((node) => node.inert)));
  };
  await openMenu();
  assert.equal((await page.locator('.b-region--plot').boundingBox()).width, chartWidth);
  await page.locator('.b-desktop-connection').focus();
  await page.keyboard.press('Tab');
  assert(await page.locator('.b-desktop-brand').evaluate((node) => node === document.activeElement));
  await page.keyboard.press('Shift+Tab');
  assert(await page.locator('.b-desktop-connection').evaluate((node) => node === document.activeElement));
  await page.keyboard.press('Escape');
  assert(await page.locator('.b-desktop-sidebar').evaluate((node) => node.inert));
  assert(await page.locator('.b-desktop-menu-toggle').evaluate((node) => node === document.activeElement));
  await openMenu();
  await page.locator('.b-scrim').click({ position: { x: 700, y: 100 } });
  await page.waitForSelector('.b-desktop-sidebar.is-open', { state: 'hidden' });
  await openMenu();
  await page.locator('.b-desktop-sidebar').getByRole('button', { name: 'Close the menu', exact: true }).click();
  for (const route of ROUTES) {
    await openMenu();
    await page.locator(`.b-desktop-link[data-route="${route}"]`).click();
    await page.waitForSelector(`.b-route-view--${route}`);
    assert.equal(await page.locator('.b-desktop-menu-toggle').getAttribute('aria-expanded'), 'false');
  }
  await openMenu();
  await page.setViewportSize({ width: 390, height: 844 });
  assert(!(await page.locator('.b-scrim').evaluate((node) => node.classList.contains('is-open'))));
  await page.setViewportSize({ width: 1440, height: 1000 });
  assert(await page.locator('.b-desktop-sidebar').evaluate((node) => node.inert));
  console.log('OK - collapsible desktop drawer, all navigation links, focus, scrim, Escape and resize');

  await freshBrowser();
  // Pairing retains one real token form; only desktop gains the large intro.
  await page.route('**/api/status', (route) => route.fulfill({ json: { paired: false, url: 'http://phone.local:8080' } }));
  await page.setViewportSize({ width: 1440, height: 1000 });
  await page.goto(`${base}/bento.html`);
  await page.waitForSelector('.b-pairing');
  assert(await page.locator('.b-pairing-intro').isVisible());
  assert((await page.locator('.b-pairing-form').boundingBox()).width > 420);
  assert(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth));
  if (screenshots) await page.screenshot({ path: path.join(screenshots, 'pairing.png'), fullPage: true });
  await page.setViewportSize({ width: 390, height: 844 });
  assert(!(await page.locator('.b-pairing-intro').isVisible()));
  await page.getByLabel('Pairing code').fill('12');
  await page.getByRole('button', { name: 'Pair this browser' }).click();
  assert((await page.locator('.b-pairing-form').innerText()).includes('The code is six digits'));
  await page.route('**/api/auth/pair', (route) => route.fulfill({ status: 503, json: { error: 'Audit pairing unavailable' } }));
  await page.getByLabel('Pairing code').fill('123456');
  await page.getByRole('button', { name: 'Pair this browser' }).click();
  await page.getByText('Audit pairing unavailable', { exact: true }).waitFor();
  assert(await page.getByRole('button', { name: 'Pair this browser' }).isEnabled());
  await page.unroute('**/api/auth/pair');
  await page.unroute('**/api/status');
  await page.reload();
  await page.setViewportSize({ width: 1440, height: 1000 });
  await go('markets');
  await page.bringToFront();
  await page.getByRole('tab', { name: '15M', exact: true }).click();
  await page.waitForSelector('.b-market-desktop-controls [role="tab"][aria-selected="true"]:text-is("15M")');
  await page.getByRole('button', { name: 'Chart layout', exact: true }).click();
  await page.locator('.b-sheet').getByRole('button', { name: 'Four panes', exact: true }).click();
  await page.waitForSelector('.b-workspace--markets.is-split[data-pane-count="4"]');
  await page.keyboard.press('Escape');
  const panes = await page.locator('.b-chart-frame').evaluateAll((nodes) => nodes.map((node) => {
    const box = node.getBoundingClientRect(), canvas = node.querySelector('canvas');
    return { x: box.x, y: box.y, w: box.width, h: box.height, pixels: canvas?.width, css: canvas?.getBoundingClientRect().width };
  }));
  assert.equal(panes.length, 4);
  assert(Math.abs(panes[0].y - panes[1].y) < 2 && panes[2].y > panes[0].y, 'all four charts must share a proper two-by-two grid');
  for (const pane of panes) {
    assert(Math.abs(pane.w - panes[0].w) < 2, 'split charts have equal widths');
    assert(Math.abs(pane.h - panes[0].h) < 2, 'split charts have equal heights');
    assert(Math.abs(pane.pixels - pane.css) <= 1, 'canvas backing store follows the expanded layout');
  }
  if (screenshots) await page.screenshot({ path: path.join(screenshots, 'split.png'), fullPage: true });
  const cdp = await context.newCDPSession(page);
  await cdp.send('Emulation.setDeviceMetricsOverride', { width: 1440, height: 1000, deviceScaleFactor: 2, mobile: false });
  await page.waitForFunction(() => [...document.querySelectorAll('.b-chart-frame canvas')].every((canvas) =>
    Math.abs(canvas.width - Math.round(canvas.getBoundingClientRect().width * devicePixelRatio)) <= 1));
  await cdp.send('Emulation.clearDeviceMetricsOverride');
  await cdp.detach();
  await page.locator('.b-market-layouts').getByRole('button', { name: 'One chart', exact: true }).click();
  await page.waitForSelector('.b-workspace--markets:not(.is-split)');
  await page.getByRole('button', { name: 'Fullscreen chart', exact: true }).click();
  await page.waitForSelector('.b-workspace--markets.is-fullscreen');
  assert(!(await page.locator('.b-region--quotes').isVisible()));
  await page.getByRole('button', { name: 'Exit fullscreen', exact: true }).click();
  await page.waitForSelector('.b-workspace--markets:not(.is-fullscreen)');

  // Desktop replay setup is alongside the original chart, never a fake chart.
  await page.locator('.b-market-quick-actions').getByRole('button', { name: /Replay backtest/ }).click();
  await page.waitForSelector('.b-market-replay-prompt input[type="date"]');
  assert.equal(await page.locator('.b-sheet').count(), 0);
  if (screenshots) await page.screenshot({ path: path.join(screenshots, 'replay-setup.png'), fullPage: true });
  await page.getByRole('button', { name: 'Close replay setup' }).click();
  await page.waitForSelector('.b-workspace--markets:not(.is-replay-setup)');
  // The fixture has local M1 history from Sep 2023 to Jan 2024. Exercise the
  // actual replay engine rather than stopping at its setup form.
  await page.locator('.b-market-quick-actions').getByRole('button', { name: /Replay backtest/ }).click();
  await page.waitForFunction(() => !document.querySelector('.b-market-replay-prompt input[type="date"]')?.disabled
    && document.querySelector('.b-market-replay-prompt')?.innerText.includes('Local history ready'));
  await page.locator('.b-market-replay-prompt input[type="date"]').fill('2023-12-15');
  await page.locator('.b-market-replay-prompt').getByRole('button', { name: 'Open replay', exact: true }).click();
  await page.waitForSelector('.b-workspace--markets.is-replaying');
  const next = page.waitForRequest((r) => r.url().endsWith('/api/markets/history') && r.postDataJSON()?.action === 'next');
  await page.locator('.b-replay-host').getByRole('button', { name: '+1 candle', exact: true }).click();
  await next;
  await page.locator('.b-replay-host').getByRole('button', { name: 'Play', exact: true }).click();
  await page.locator('.b-replay-host').getByRole('button', { name: 'Pause', exact: true }).click();
  const inspector = page.locator('.b-replay-inspector');
  await inspector.getByLabel('Simulated quantity', { exact: true }).fill('2');
  await inspector.getByLabel('Simulated fee', { exact: true }).fill('0.10');
  await inspector.getByLabel('Simulated spread', { exact: true }).fill('0.20');
  await inspector.getByRole('button', { name: 'Open long', exact: true }).click();
  await inspector.getByText('Simulated position · LONG', { exact: true }).waitFor();
  const entryBefore = await inspector.locator('.b-replay-levels').innerText();
  const simStep = page.waitForRequest((r) => r.url().endsWith('/api/markets/history') && r.postDataJSON()?.action === 'next');
  await page.locator('.b-replay-host').getByRole('button', { name: '+1 candle', exact: true }).click();
  assert.equal((await simStep).postDataJSON().positionOpen, true);
  await inspector.getByRole('button', { name: 'Move levels', exact: true }).click();
  assert((await inspector.locator('.b-replay-levels').innerText()).includes(entryBefore.split('\n')[0]));
  await inspector.getByRole('button', { name: 'Close now', exact: true }).click();
  await inspector.getByText('Last simulated trade · MANUAL', { exact: true }).waitFor();
  if (screenshots) await page.screenshot({ path: path.join(screenshots, 'replay-position.png'), fullPage: true });
  await inspector.getByRole('button', { name: 'Send simulation to journal', exact: true }).click();
  await page.waitForSelector('.b-sheet');
  assert(/send to journal/i.test(await page.locator('.b-sheet').innerText()));
  await page.locator('.b-sheet').getByLabel('Note', { exact: true }).fill('Desktop replay journal test');
  const replaySave = page.waitForRequest((r) => r.url().endsWith('/api/journal/trades') && r.method() === 'POST');
  await page.locator('.b-sheet').getByRole('button', { name: 'Pin to journal', exact: true }).click();
  const replayPayload = (await replaySave).postDataJSON();
  assert.equal(replayPayload.journal, 'backtest');
  assert.equal(replayPayload.direction, 'Long');
  assert(replayPayload.note.includes('SIMULATED ONLY'));
  assert(replayPayload.note.includes('fee 0.1'));
  assert(replayPayload.entry && replayPayload.exit);
  await page.waitForSelector('.b-sheet', { state: 'hidden' });
  await page.keyboard.press('Escape');
  await page.locator('.b-replay-host').getByRole('button', { name: 'Exit', exact: true }).click();
  await page.waitForSelector('.b-workspace--markets:not(.is-replaying)');
  console.log('OK - timeframes, four real split canvases, fullscreen, replay open / step / play / journal / exit');

  await go('checklist');
  const before = await page.locator('.b-checklist-desktop-plan .b-donut__value').innerText();
  await page.locator('.b-region--groups .b-list-row').first().click();
  await page.waitForFunction((value) => document.querySelector('.b-checklist-desktop-plan .b-donut__value').textContent !== value, before);
  await go('alerts');
  await page.locator('.b-alert-editor').getByLabel('Target price').fill('4200');
  await page.route('**/api/alerts', (route) => route.request().method() === 'POST'
    ? route.fulfill({ status: 503, json: { error: 'Audit alert unavailable' } }) : route.continue());
  await page.locator('.b-alert-editor').getByRole('button', { name: 'Arm alert', exact: true }).click();
  await page.getByText('Audit alert unavailable', { exact: true }).waitFor();
  assert(await page.locator('.b-alert-editor').getByRole('button', { name: 'Arm alert', exact: true }).isEnabled());
  await page.unroute('**/api/alerts');
  const alertRequest = page.waitForRequest((request) => request.url().endsWith('/api/alerts') && request.method() === 'POST');
  await page.locator('.b-alert-editor').getByRole('button', { name: 'Arm alert', exact: true }).click();
  assert.equal((await alertRequest).postDataJSON().target, '4200');
  await go('indicators');
  await page.locator('.b-pine-editor').getByLabel('Pine Script').fill('//@version=6\nindicator("Desktop test")\nplot(close)');
  const runRequest = page.waitForRequest((request) => request.url().endsWith('/api/indicators/run') && request.method() === 'POST');
  await page.getByRole('button', { name: 'Run it now' }).click();
  assert((await runRequest).postDataJSON().code.includes('Desktop test'));
  console.log('OK - real checklist mutation, inline alert API payload and Pine execution payload');

  // Wider wiring audit. Assert request bodies (not just a toast) for the
  // remaining major workspaces, and keep destructive calls on sample data.
  const requestFor = (path, method) => page.waitForRequest((r) => new URL(r.url()).pathname === path && r.method() === method);
  await go('checklist');
  await page.locator('.b-checklist-desktop-plan').getByRole('button', { name: 'Edit plan', exact: true }).click();
  await page.locator('.b-sheet').getByLabel('Setup', { exact: true }).fill('Desktop plan audit');
  const planRequest = requestFor('/api/checklist', 'PUT');
  await page.locator('.b-sheet').getByRole('button', { name: 'Save plan', exact: true }).click();
  assert.equal((await planRequest).postDataJSON().setup, 'Desktop plan audit');
  await page.waitForSelector('.b-sheet', { state: 'hidden' });
  await go('journal');
  await page.locator('.b-region--search input').fill('pair:EUR');
  assert.equal(await page.locator('.b-region--dossiers .b-list-row').count(), 1);
  await page.locator('.b-region--dossiers .b-list-row').click();
  assert.equal(await page.locator('.b-sheet').count(), 0);
  await page.locator('.b-journal-inspector').getByRole('button', { name: 'Edit dossier', exact: true }).click();
  await page.locator('.b-sheet').getByLabel('Notes', { exact: true }).fill('Edited from desktop audit');
  // A failed save must stay editable and retryable (DOM event.currentTarget
  // no longer exists after await, so handlers must retain the button itself).
  await page.route('**/api/journal/trades/*', (route) => route.request().method() === 'PUT'
    ? route.fulfill({ status: 503, json: { error: 'Audit save unavailable' } }) : route.continue());
  await page.locator('.b-sheet').getByRole('button', { name: 'Save dossier', exact: true }).click();
  await page.getByText('Audit save unavailable', { exact: true }).waitFor();
  assert(await page.locator('.b-sheet').getByRole('button', { name: 'Save dossier', exact: true }).isEnabled());
  await page.unroute('**/api/journal/trades/*');
  const editRequest = page.waitForRequest((r) => /\/api\/journal\/trades\//.test(r.url()) && r.method() === 'PUT');
  await page.locator('.b-sheet').getByRole('button', { name: 'Save dossier', exact: true }).click();
  assert.equal((await editRequest).postDataJSON().note, 'Edited from desktop audit');
  await go('analysis');
  const scopeRequest = page.waitForRequest((r) => new URL(r.url()).pathname === '/api/journal/stats' && new URL(r.url()).searchParams.get('days') === '7');
  await page.locator('.b-region--scope').getByRole('button', { name: '7D', exact: true }).click();
  await scopeRequest;
  await go('ai');
  await page.getByLabel('Message', { exact: true }).fill('Desktop wiring audit');
  const chatRequest = requestFor('/api/ai/chat', 'POST');
  await page.getByRole('button', { name: 'Send', exact: true }).click();
  assert.equal((await chatRequest).postDataJSON().message, 'Desktop wiring audit');
  await page.waitForFunction(() => document.querySelector('.b-region--conversation')?.innerText.includes('Preview console'));
  await page.locator('.b-ai-provider-details').getByRole('button', { name: 'Provider keys', exact: true }).click();
  const providerRequest = requestFor('/api/ai/providers', 'POST');
  await page.locator('.b-sheet').getByRole('button', { name: 'Save', exact: true }).click();
  assert.equal((await providerRequest).postDataJSON().apiKey, '', 'a masked key is not echoed back');
  await page.keyboard.press('Escape');
  await go('settings');
  for (const section of ['engine', 'bots', 'ai', 'skills', 'hidden', 'remote', 'appearance']) {
    await page.locator(`.b-settings-nav a[href="#/settings/${section}"]`).click();
    await page.waitForSelector(`.b-route-view--settings[data-subroute="${section}"]`);
    assert(!(await page.locator('.b-screen').innerText()).includes('This page could not be drawn'));
  }
  await go('server');
  await page.getByLabel('Local name (.local)', { exact: true }).fill('desktop-audit');
  const hostnameRequest = requestFor('/api/remote/hostname', 'PUT');
  await page.getByRole('button', { name: 'Save local name', exact: true }).click();
  assert.equal((await hostnameRequest).postDataJSON().hostname, 'desktop-audit');
  const pairRequest = requestFor('/api/remote/pairing-code', 'POST');
  await page.getByRole('button', { name: 'New pairing code', exact: true }).click();
  await pairRequest;
  await go('feedback');
  await page.getByRole('button', { name: 'Feature request', exact: true }).click();
  await page.getByLabel('Your feedback', { exact: true }).fill('Desktop sample feedback audit');
  const feedbackRequest = requestFor('/api/feedback', 'POST');
  await page.getByRole('button', { name: 'Send to the team', exact: true }).click();
  assert.deepEqual((await feedbackRequest).postDataJSON(), { kind: 'feature', message: 'Desktop sample feedback audit' });
  console.log('OK - checklist plan, journal edit/search, analysis scope, AI chat/provider save, all settings tabs, hostname, pairing code and feedback');

  await go('news');
  await page.locator('.b-news-event').nth(1).click();
  assert(await page.locator('.b-news-event').nth(1).evaluate((node) => node.classList.contains('is-selected')));
  assert((await page.locator('.b-news-selection').innerText()).includes('CPI'));
  assert.equal(await page.locator('.b-sheet').count(), 0);
  console.log('OK - inline economic event selection');

  await page.keyboard.press('Control+k');
  await page.locator('.b-sheet').getByLabel('Search destinations').fill('Trading hours');
  // Search is by the destination name (Sessions), not its editorial heading.
  await page.locator('.b-sheet').getByLabel('Search destinations').fill('Sessions');
  await page.keyboard.press('Enter');
  await page.waitForSelector('.b-route-view--sessions');
  await page.getByRole('button', { name: 'Next Bento theme' }).click();
  assert.equal(await page.locator('html').getAttribute('data-bento-theme'), 'day');
  assert.equal(await page.locator('.b-app').evaluate((node) => node.getBoundingClientRect().width), 1440);
  await page.evaluate(() => localStorage.setItem('yildirim.ui.style', 'bento'));
  await page.goto(`${base}/#/news`);
  await page.waitForSelector('.b-route-view--news');
  assert(new URL(page.url()).pathname.endsWith('/bento.html'), 'desktop reload honours the saved Bento choice');
  await page.setViewportSize({ width: 390, height: 844 });
  assert(!(await page.locator('.b-desktop-sidebar').isVisible()));
  assert(await page.locator('.b-bottom-nav').isVisible());
  await page.setViewportSize({ width: 1440, height: 1000 });
  await go('journal');
  await page.setViewportSize({ width: 390, height: 844 });
  await page.locator('.b-region--dossiers .b-list-row').first().click();
  await page.waitForSelector('.b-dossier-sheet .b-dossier');
  assert(!(await page.locator('.b-journal-inspector').isVisible()));
  assert(await page.locator('.b-dossier-sheet').getByText('Execution · planned vs filled', { exact: true }).isVisible());
  assert(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth));
  if (screenshots) await page.screenshot({ path: path.join(screenshots, 'mobile-dossier.png'), fullPage: true });
  await page.locator('.b-dossier-sheet').getByRole('button', { name: 'Close dossier', exact: true }).click();
  await page.setViewportSize({ width: 1440, height: 1000 });
  console.log('OK - native-style mobile dossier evidence, execution, thesis and actions; desktop inline inspector');
  await page.route('**/api/features', async (route) => {
    const response = await route.fetch(), registry = await response.json();
    await route.fulfill({ json: { ...registry, features: registry.features.filter((entry) => entry.id !== 'alerts') } });
  });
  await page.goto(`${base}/bento.html#/alerts`);
  await page.reload(); // a hash-only navigation does not refetch the feature registry
  await page.getByText('Feature turned off', { exact: true }).waitFor();
  assert.equal(await page.locator('.b-desktop-link[data-route="alerts"]').count(), 0);
  await page.unroute('**/api/features');
  console.log('OK - failed pairing / alert / journal saves can retry; disabled features stay gated');
  assert.deepEqual(errors, [], 'no browser runtime errors across any route or resize');
  console.log('OK - keyboard navigation, theme switching and resize back to handset');
  await context.close();
}
main().catch(async (error) => { console.error(error); if (process.env.BENTO_SCREENSHOTS) await debugPage?.screenshot({ path: path.join(process.env.BENTO_SCREENSHOTS, 'failure.png'), fullPage: true }).catch(() => {}); process.exitCode = 1; }).finally(async () => {
  if (browser) await browser.close();
  if (server) server.kill('SIGTERM');
});
