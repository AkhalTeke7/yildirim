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
    if (route.split('/')[0] === 'markets') await page.waitForSelector('.b-market-picker[data-symbol="XAUUSD"]');
  }
  // Neither the chart connection nor optional preferences may gate mounting.
  let releaseChart, releaseSkin;
  const chartGate = new Promise((resolve) => { releaseChart = resolve; });
  const skinGate = new Promise((resolve) => { releaseSkin = resolve; });
  await page.route('**/api/markets/chart', async (route) => { await chartGate; await route.continue(); });
  await page.route('**/api/markets/skins', async (route) => { await skinGate; await route.continue(); });
  let quoteRequests = 0;
  page.on('request', (request) => { if (new URL(request.url()).pathname === '/api/markets/quotes') quoteRequests++; });
  await page.goto(`${base}/bento.html#/markets`);
  await page.waitForSelector('.b-route-view--markets', { timeout: 5000 });
  await page.locator('.chart__busy').waitFor();
  assert(await page.locator('.chart__busy').isVisible());
  assert(await page.getByRole('button', { name: 'Open the menu', exact: true }).isVisible());
  releaseChart();
  await page.waitForSelector('.b-market-picker[data-symbol="XAUUSD"]');
  assert.equal(await page.getByText('Live quotes', { exact: true }).count(), 0);
  assert.equal(quoteRequests, 0, 'Removed watchlist must not fetch its unused quote endpoint');
  const plot = await page.locator('.chart-body').boundingBox();
  assert(plot.width > 1440 * .85);
  assert(await page.locator('.chart__busy').isHidden());
  releaseSkin();
  await page.unroute('**/api/markets/chart');
  await page.unroute('**/api/markets/skins');
  await page.route('**/api/markets/chart', (route) => route.fulfill({ status: 503, contentType: 'application/json', body: JSON.stringify({ error: 'Chart connection failed · test' }) }));
  await page.reload();
  await page.waitForSelector('.b-route-view--markets');
  await page.locator('.chart-load-error').getByText(/Chart connection failed · test/).waitFor();
  assert(await page.getByRole('button', { name: 'Retry chart', exact: true }).isVisible());
  await page.unroute('**/api/markets/chart');
  await page.getByRole('button', { name: 'Retry chart', exact: true }).click();
  await page.locator('.chart-load-error').waitFor({ state: 'hidden' });
  console.log('OK - immediate Markets mount with held chart/skin responses, no quotes fetch, compact full-width plot and failed chart retry');
  for (const width of [768, 1024, 1440, 1920, 2560, 390, 720]) {
    await page.setViewportSize({ width, height: 1000 });
    for (const route of ROUTES) {
      await go(route);
      if (route === 'news') {
        await page.locator('.b-region--events .b-news-event').first().waitFor();
        const patterns = await page.locator('.b-workspace--news [data-art-pattern], .b-workspace--news .b-motif[data-motif]')
          .evaluateAll((nodes) => nodes.map((node) => node.dataset.artPattern || node.dataset.motif));
        assert(patterns.length >= 2, 'News week and event tiles keep decorative artwork');
        assert(patterns.every((name) => name === 'circle' || name === 'flower' || name === 'cloud'
          || /^orkhon-(?:0[1-9]|1\d|2[0-4])$/.test(name)), `News must not use Journal/Dossier artwork (${patterns.join(', ')})`);
        assert(patterns.some((name) => name.startsWith('orkhon-')), 'News cards include the Orkhon set');
        const fit = await page.locator('.b-region--events .b-news-event .b-motif--orkhon').evaluateAll((nodes) => nodes.map((art) => {
          const card = art.closest('.b-news-event'), svg = art.querySelector('svg');
          const cardBox = card.getBoundingClientRect(), artBox = art.getBoundingClientRect();
          return { visibleWidth: Math.max(0, Math.min(cardBox.right, artBox.right) - Math.max(cardBox.left, artBox.left)),
            visibleHeight: Math.max(0, Math.min(cardBox.bottom, artBox.bottom) - Math.max(cardBox.top, artBox.top)),
            viewBox: svg?.getAttribute('viewBox'), aspect: svg?.getAttribute('preserveAspectRatio'),
            rotation: svg?.style.transform, stroke: svg?.getAttribute('stroke'),
            opacity: getComputedStyle(art).opacity,
            contentZ: getComputedStyle(card.querySelector('.b-news-event__copy')).zIndex };
        }));
        assert(fit.length > 0, 'At least one event card carries an Orkhon mark');
        for (const mark of fit) {
          assert(mark.visibleWidth > 0 && mark.visibleHeight > 0, 'Orkhon art is clipped only at the card edge, not lost');
          assert.equal(mark.viewBox, '0 0 120 160');
          assert.equal(mark.aspect, 'xMidYMid meet', 'Portrait glyphs preserve their proportions in wide cards');
          assert.equal(mark.rotation, 'rotate(-6deg)');
          assert.equal(mark.stroke, 'currentColor');
          assert.equal(mark.opacity, '0.11', 'Orkhon art stays ghosted under the card copy');
          assert.equal(mark.contentZ, '1', 'Event text stays above the decoration');
        }
      } else if (route === 'server') {
        await page.locator('.b-server-status').waitFor();
        const status = await page.evaluate(() => {
          const card = document.querySelector('.b-server-status');
          const stats = document.querySelector('.b-server-stats');
          const boxes = [...stats.children].map((node) => node.getBoundingClientRect().toJSON());
          return { text: card.innerText, kicker: document.querySelector('.b-server-kicker').textContent,
            kickerCase: getComputedStyle(document.querySelector('.b-server-kicker')).textTransform,
            borderRadius: getComputedStyle(card).borderRadius, art: card.querySelectorAll('.b-motif').length,
            columns: getComputedStyle(stats).gridTemplateColumns.split(' ').length, boxes,
            scroll: document.documentElement.scrollWidth, viewport: innerWidth };
        });
        assert(status.text.includes('Serving'));
        assert.equal(status.kicker, '02 · Server status');
        assert.equal(status.kickerCase, 'uppercase');
        assert.equal(status.borderRadius, width <= 560 ? '28px' : '40px');
        assert.equal(status.art, 0, 'The clean status hero does not get a random card ornament');
        assert.equal(status.columns, width <= 560 ? 2 : 4);
        assert(status.scroll <= status.viewport + 1, `Server status overflows at ${width}px`);
        if (width > 720) {
          assert(status.boxes.every((box) => Math.abs(box.y - status.boxes[0].y) < 1), 'Desktop counters share one rail');
        } else if (width <= 560) {
          assert(Math.abs(status.boxes[0].y - status.boxes[1].y) < 1
            && Math.abs(status.boxes[2].y - status.boxes[3].y) < 1, 'Mobile counters wrap into two balanced rows');
        }
      }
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
        if (!['indicators', 'chart-style'].includes(route)) await page.locator(`.b-desktop-link[data-route="${route}"][aria-current="page"]`).waitFor({ state: 'attached' });
      } else {
        assert(geometry.app.width <= 480, `${route} retains the original handset width`);
        assert(!geometry.sidebar && geometry.tabs, `${route} retains handset navigation`);
      }
      // Density is a geometry requirement, not merely a screenshot assertion.
      const densityErrors = await page.evaluate(({ route, width }) => {
        const failures = [];
        const box = (selector) => document.querySelector(selector)?.getBoundingClientRect();
        const gap = (a, b, limit = 24) => {
          const before = box(a), after = box(b);
          if (before?.height && after?.height && after.top - before.bottom > limit) failures.push(`${a} → ${b}: ${after.top - before.bottom}px`);
        };
        if (width <= 720) {
          if (document.querySelector('.b-workspace-column')) failures.push('Desktop columns leaked into handset DOM');
          return failures;
        }
        document.querySelectorAll('.b-workspace-column').forEach((column) => {
          const children = [...column.children].map((node) => node.getBoundingClientRect()).filter((r) => r.height > 0);
          children.slice(1).forEach((rect, i) => {
            if (rect.top - children[i].bottom > 24) failures.push(`Column gap: ${rect.top - children[i].bottom}px`);
          });
        });
        if (route === 'journal') {
          gap('.b-region--search', '.b-region--filters');
          gap('.b-region--filters', '.b-region--dossiers');
          gap('.b-region--folders', '.b-region--actions');
        }
        if (route === 'checklist') document.querySelectorAll('.b-region--groups > .b-tile').forEach((tile) => {
          const end = tile.lastElementChild?.getBoundingClientRect().bottom;
          if (end && tile.getBoundingClientRect().bottom - end > 32) failures.push('Checklist card forced empty height');
        });
        if (route === 'server' && width >= 1024) gap('.b-region--devices', '.b-region--sessions');
        if (route === 'indicators' && width >= 1024) gap('.b-region--library', '.b-region--actions');
        if (route === 'chart-style' && width >= 1024) gap('.b-region--skins', '.b-region--candles');
        if (route === 'feedback' && document.querySelectorAll('.b-route-view--feedback > .b-tile')[1]?.getBoundingClientRect().height > 180) failures.push('Empty screenshot card is stretched');
        return failures;
      }, { route, width });
      assert.deepEqual(densityErrors, [], `${route} at ${width}px must stay content-sized`);
      if (width === 1440 && screenshots) await page.screenshot({ path: path.join(screenshots, `${route}.png`), fullPage: true });
    }
    console.log(`OK - all ${ROUTES.length} routes at ${width}px`);
  }

  // A long overlay cannot stretch the independent search/filter/gallery flow.
  await page.setViewportSize({ width: 1440, height: 1000 });
  await go('journal');
  assert.equal(await page.locator('.b-journal-inspector').count(), 0);
  await page.locator('.b-region--dossiers .b-list-row').first().click();
  await page.locator('.b-dossier-sheet .b-dossier').waitFor();
  const denseJournal = await page.evaluate(() => {
    const dossier = document.querySelector('.b-dossier-sheet .b-dossier');
    const content = document.createElement('div');
    content.style.height = '2400px'; content.textContent = 'Long evidence fixture';
    dossier.append(content);
    const filters = document.querySelector('.b-region--filters').getBoundingClientRect();
    const dossiers = document.querySelector('.b-region--dossiers').getBoundingClientRect();
    return { gap: dossiers.top - filters.bottom };
  });
  assert(denseJournal.gap < 24, 'Long evidence cannot stretch the result flow');
  await page.locator('.b-dossier-sheet').getByRole('button', { name: 'Close dossier', exact: true }).click();
  await page.locator('.b-region--search input').fill('pair:EUR');
  for (const width of [390, 1024, 720, 1440]) {
    await page.setViewportSize({ width, height: 1000 });
    await page.waitForFunction((desktop) => document.querySelector('.b-workspace--journal').classList.contains('has-workspace-columns') === desktop, width > 720);
    assert.equal(await page.locator('.b-region--search input').inputValue(), 'pair:EUR');
    if (width <= 720) {
      assert.deepEqual(await page.locator('.b-workspace--journal > .b-region').evaluateAll((nodes) => nodes.map((node) => node.dataset.region)),
        ['heading', 'folders', 'hero', 'metrics', 'search', 'filters', 'actions', 'transfer', 'dossiers']);
    }
  }
  await page.locator('.b-region--search input').fill('no-such-pair-density-audit');
  await page.getByText('No dossiers match', { exact: true }).waitFor();
  assert.equal(await page.locator('.b-region--dossiers .b-list-row').count(), 0);
  await page.locator('.b-region--search input').fill('');
  assert((await page.locator('.b-region--dossiers .b-list-row').count()) > 0);
  await go('indicators');
  const longLibrary = await page.evaluate(() => {
    const library = document.querySelector('.b-region--library');
    const editor = document.querySelector('.b-region--editor');
    const before = editor.getBoundingClientRect().top;
    const fixture = document.createElement('div'); fixture.style.height = '2400px';
    library.append(fixture);
    return { before, after: editor.getBoundingClientRect().top,
      gap: document.querySelector('.b-region--actions').getBoundingClientRect().top - library.getBoundingClientRect().bottom };
  });
  assert.equal(longLibrary.before, longLibrary.after);
  assert(longLibrary.gap < 24, 'Long library keeps its New script action adjacent');
  console.log('OK - content-sized cards/column gaps on every route, long dossier overlay/library fixtures, empty journal filter and mobile DOM/input round trips');

  await freshBrowser();
  // Classic-style drawer: closed by default, no layout shift, complete route
  // navigation, keyboard containment, scrim / close / Escape and resize.
  await page.setViewportSize({ width: 1440, height: 1000 });
  await go('markets');
  const chartWidth = (await page.locator('.chart-body').boundingBox()).width;
  const openMenu = async () => {
    await page.getByRole('button', { name: 'Open the menu', exact: true }).click();
    await page.waitForSelector('.b-desktop-sidebar.is-open');
    await page.waitForFunction(() => document.activeElement?.closest('.b-desktop-sidebar'));
    assert.equal(await page.locator('.b-desktop-menu-toggle').getAttribute('aria-expanded'), 'true');
    assert(!(await page.locator('.b-desktop-sidebar').evaluate((node) => node.inert)));
  };
  await openMenu();
  assert.equal((await page.locator('.chart-body').boundingBox()).width, chartWidth);
  await page.locator('.b-desktop-connection').focus();
  await page.waitForFunction(() => document.activeElement?.matches('.b-desktop-connection'));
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
  for (const route of ROUTES.filter((id) => !['indicators', 'chart-style'].includes(id))) {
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
  await freshBrowser();
  // Shared chart split/fullscreen/replay behavior is exercised end-to-end by
  // bento-classic-chart-browser.cjs; the matrix above retains layout coverage.
  await go('checklist');
  const before = await page.locator('.b-checklist-desktop-plan .b-donut__value').innerText();
  await page.locator('.b-region--groups .b-list-row').first().click();
  await page.waitForFunction((value) => document.querySelector('.b-checklist-desktop-plan .b-donut__value').textContent !== value, before);
  await go('alerts');
  assert.equal(await page.locator('.b-alert-editor').isVisible(), false);
  await page.getByRole('button', { name: 'New alert', exact: true }).first().click();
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
  await page.locator('.b-dossier-sheet').getByRole('button', { name: 'Edit dossier', exact: true }).click();
  const journalEditor = page.locator('.b-sheet-layer:not([hidden]) .b-sheet:not(.b-dossier-sheet)');
  await journalEditor.getByLabel('Notes', { exact: true }).fill('Edited from desktop audit');
  // A failed save must stay editable and retryable (DOM event.currentTarget
  // no longer exists after await, so handlers must retain the button itself).
  await page.route('**/api/journal/trades/*', (route) => route.request().method() === 'PUT'
    ? route.fulfill({ status: 503, json: { error: 'Audit save unavailable' } }) : route.continue());
  await journalEditor.getByRole('button', { name: 'Save dossier', exact: true }).click();
  await page.getByText('Audit save unavailable', { exact: true }).waitFor();
  assert(await journalEditor.getByRole('button', { name: 'Save dossier', exact: true }).isEnabled());
  await page.unroute('**/api/journal/trades/*');
  const editRequest = page.waitForRequest((r) => /\/api\/journal\/trades\//.test(r.url()) && r.method() === 'PUT');
  await journalEditor.getByRole('button', { name: 'Save dossier', exact: true }).click();
  assert.equal((await editRequest).postDataJSON().note, 'Edited from desktop audit');
  await page.locator('.b-dossier-sheet .b-dossier-note').getByText('Edited from desktop audit', { exact: true }).waitFor();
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
  await page.locator('.b-sheet').getByRole('button', { name: 'Configure', exact: true }).first().click();
  await page.locator('.b-sheet').getByRole('button', { name: 'Save key', exact: true }).click();
  assert.equal((await providerRequest).postDataJSON().apiKey, '', 'a masked key is not echoed back');
  await page.keyboard.press('Escape');
  await go('settings');
  for (const section of ['engine', 'bots', 'ai', 'skills', 'appearance']) {
    await go('settings');
    await page.locator(`.b-settings-index__card[data-settings-section="${section}"]`).click();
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
  assert.equal(await page.locator('.b-journal-inspector').count(), 0);
  assert.equal(await page.locator('.b-dossier-sheet .b-dossier-tile').count(), 8);
  assert(await page.locator('.b-dossier-sheet').getByRole('group', { name: 'DATE', exact: true }).isVisible());
  assert(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth));
  if (screenshots) await page.screenshot({ path: path.join(screenshots, 'mobile-dossier.png'), fullPage: true });
  await page.locator('.b-dossier-sheet').getByRole('button', { name: 'Close dossier', exact: true }).click();
  await page.setViewportSize({ width: 1440, height: 1000 });
  console.log('OK - native-style mobile dossier evidence, execution, thesis and actions; desktop dossier overlay');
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
