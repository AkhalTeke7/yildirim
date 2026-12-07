/** Real Chromium regression test for the living-room screen.
 *
 *   npm install --no-save --package-lock=false playwright-core @sparticuz/chromium
 *   node tools/tests/tv-screen-browser.cjs
 *   Optional: TV_PREVIEW_URL, TV_SCREENSHOTS (outside the repository).
 *
 * The report this answers: on a 75-inch television Classic came up small, and
 * switching to Bento left a black-and-violet page with nothing to press. Two
 * things are proved here, against the development preview's sample API only:
 *
 *  1. a television browser's older engine boots both documents. A Chrome 83-era
 *     surface is emulated by removing later APIs — `replaceChildren` (86),
 *     `replaceAll` (85), `Array.prototype.at` (92), `MediaQueryList
 *     .addEventListener` / `Object.hasOwn` (93) — and Bento, Classic Markets,
 *     Journal and the AI workspace must all draw;
 *  2. the UI scale is a CSS zoom on the root that a television user agent
 *     gets by default: viewport-sized boxes stay one screen tall, the chart's
 *     backing store carries the factor (crisp, not upscaled) and its CSS box
 *     still fits the card; a desktop agent keeps 100 %;
 *
 *  3. an engine that reports `getBoundingClientRect()` in layout px (Chromium
 *     before 128, which is what a television runs) is recognised by
 *     `js/viewport.js`, so a tooltip is placed inside the window rather than
 *     off it.
 *
 * A module graph that fails to load is answered by the boot watchdog with an
 * explanation and the way to Classic, never a blank root.
 */
const assert = require('node:assert/strict');
const { spawn } = require('node:child_process');
const { mkdir } = require('node:fs/promises');
const path = require('node:path');
const { chromium } = require('playwright-core');
const ROOT = path.resolve(__dirname, '../..');
const TV_UA = 'Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/83.0.4103.120 Safari/537.36';
const TV_PLATFORM = "Object.defineProperty(navigator, 'platform', { configurable: true, value: 'Linux armv8l' });";
let server, browser, debugPage;

/** Chrome 83-era API surface: no modern media listener, Array.at, replaceChildren or replaceAll. */
const OLD_ENGINE = `
  MediaQueryList.prototype.addEventListener = undefined;
  MediaQueryList.prototype.removeEventListener = undefined;
  delete Array.prototype.at; delete String.prototype.at; delete Uint8Array.prototype.at;
  delete Object.hasOwn;
  Element.prototype.replaceChildren = undefined;
  DocumentFragment.prototype.replaceChildren = undefined;
  Document.prototype.replaceChildren = undefined;
  String.prototype.replaceAll = undefined;
`;

async function main() {
  let base = process.env.TV_PREVIEW_URL;
  if (!base) {
    const port = 18089;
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
  // `--single-process` is for the Lambda image; a desktop Chromium crashed on
  // the Bento document with it, so the test runs the normal process model.
  const args = binary.args.filter((arg) => arg !== '--single-process');
  browser = await chromium.launch({ executablePath: await binary.executablePath(), args, headless: true });
  const screenshots = process.env.TV_SCREENSHOTS;
  if (screenshots) await mkdir(screenshots, { recursive: true });
  const errors = [];

  async function open(contextOptions, initScript) {
    const context = await browser.newContext(contextOptions);
    if (initScript) await context.addInitScript(initScript);
    const page = await context.newPage();
    page.on('pageerror', (error) => errors.push(`${contextOptions.userAgent ? 'tv' : 'desktop'}: ${error.message}`));
    return { context, page };
  }
  const settle = (page) => page.waitForTimeout(1200);

  // ------------------------------------------------- 1. the older engine boots
  {
    const { context, page } = await open({ viewport: { width: 1920, height: 1080 } }, OLD_ENGINE);
    debugPage = page;
    await page.goto(`${base}/bento.html`, { waitUntil: 'load' });
    await page.waitForSelector('#bento-root .b-app', { timeout: 15000 });
    await page.waitForSelector('.b-route-view--markets', { timeout: 15000 });
    const compat = await page.evaluate(() => {
      const host = document.createElement('div');
      const moved = document.createElement('strong');
      moved.textContent = 'moved';
      host.appendChild(document.createTextNode('old'));
      host.appendChild(moved);
      host.replaceChildren('left', moved, 'right');
      const fragment = document.createDocumentFragment();
      fragment.replaceChildren('fragment');
      return {
        element: host.textContent,
        fragment: fragment.textContent,
        elementMethod: typeof Element.prototype.replaceChildren,
        fragmentMethod: typeof DocumentFragment.prototype.replaceChildren,
        documentMethod: typeof Document.prototype.replaceChildren,
      };
    });
    assert.deepEqual(compat, {
      element: 'leftmovedright', fragment: 'fragment',
      elementMethod: 'function', fragmentMethod: 'function', documentMethod: 'function',
    }, 'the Chrome 83 compatibility layer provides replaceChildren on both parent types');
    const text = await page.locator('.b-screen').innerText();
    assert(!/could not be drawn|did not start/i.test(text), 'Bento markets drew without the newer APIs');
    assert.equal(await page.locator('[data-boot-placeholder]').count(), 0, 'the application replaced its placeholder');
    assert(await page.evaluate(() => typeof Array.prototype.at === 'undefined'
      && typeof String.prototype.replaceAll === 'undefined'), 'the pre-Chrome-92 API removals held');
    if (screenshots) await page.screenshot({ path: path.join(screenshots, 'old-engine-bento.png') });
    await page.goto(`${base}/`, { waitUntil: 'load' });
    await page.waitForSelector('#root .chart-card, #root .chart-body, #root canvas', { timeout: 15000 });
    const classic = await page.locator('#root').innerText();
    assert(!/could not be rendered/i.test(classic), 'Classic markets drew without the newer APIs');

    await page.goto(`${base}/#/journal`, { waitUntil: 'load' });
    await page.waitForSelector('#root .journal-scope-bar__row', { timeout: 15000 });
    assert(!/could not be rendered/i.test(await page.locator('#root').innerText()), 'Classic Journal rendered');

    await page.goto(`${base}/#/ai`, { waitUntil: 'load' });
    await page.waitForSelector('#root .remote-ai .ai-compose-row', { timeout: 15000 });
    const aiLayout = await page.evaluate(() => {
      const workspace = document.querySelector('.remote-ai').getBoundingClientRect();
      const header = document.querySelector('.topbar').getBoundingClientRect();
      return { top: workspace.top, bottom: workspace.bottom, headerBottom: header.bottom, viewport: innerHeight };
    });
    assert(Math.abs(aiLayout.top - aiLayout.headerBottom) <= 3, `AI starts directly below the app header (${JSON.stringify(aiLayout)})`);
    assert(Math.abs(aiLayout.bottom - aiLayout.viewport) <= 3, `AI fills the available screen height (${JSON.stringify(aiLayout)})`);
    await context.close();
    console.log('OK - Chrome 83-era API surface: Bento, Classic Markets, Journal and full-height AI render');
  }

  // ------------------------------------------------- 2. the scale on a television
  {
    const { context, page } = await open({ viewport: { width: 1920, height: 1080 }, userAgent: TV_UA }, TV_PLATFORM);
    debugPage = page;
    await page.goto(`${base}/bento.html`, { waitUntil: 'load' });
    await page.waitForSelector('.b-route-view--markets', { timeout: 15000 });
    await page.waitForSelector('.b-market-picker[data-symbol="XAUUSD"]', { timeout: 15000 });
    // The chart sizes its canvas on the first frame after layout; wait for a
    // pixel width rather than the stylesheet's initial 100%.
    await page.waitForFunction(() => {
      const canvas = document.querySelector('.b-route-view--markets canvas');
      return Boolean(canvas && /px/.test(canvas.style.width) && canvas.width > 0);
    }, null, { timeout: 15000 });
    const scale = await page.evaluate(() => {
      const root = document.documentElement;
      return {
        attribute: root.getAttribute('data-ui-scale'),
        zoom: root.style.zoom,
        variable: root.style.getPropertyValue('--ui-zoom'),
        innerWidth, innerHeight,
        viewportHeight: parseFloat(root.style.getPropertyValue('--ui-viewport-height')),
        scrollHeight: root.scrollHeight, scrollWidth: root.scrollWidth,
      };
    });
    assert.equal(scale.attribute, '175', 'a television user agent gets the 175 % step automatically');
    assert.equal(scale.zoom, '1.75');
    assert.equal(scale.variable, '1.75');
    assert(Math.abs(scale.viewportHeight * 1.75 - scale.innerHeight) <= 1,
      `the measured CSS viewport height follows the scaled window (${scale.viewportHeight} × 1.75 vs ${scale.innerHeight})`);
    // Viewport-sized boxes are one screen tall, not 1.75 screens: the document
    // may scroll for content but never for a doubled 100dvh.
    assert(scale.scrollHeight < scale.innerHeight * 3, `no doubled viewport heights (${scale.scrollHeight} of ${scale.innerHeight})`);
    assert(scale.scrollWidth <= scale.innerWidth, 'nothing is 100vw wide and zoomed past the window');
    // The chart: a backing store that carries the factor, in a box the card still fits.
    const chart = await page.evaluate(() => {
      const canvas = document.querySelector('.b-route-view--markets canvas');
      if (!canvas) return null;
      const rect = canvas.getBoundingClientRect();
      const frame = canvas.closest('.b-chart-frame, .chart-card, .chart, .b-tile') || canvas.parentElement;
      const frameRect = frame.getBoundingClientRect();
      return {
        backing: canvas.width, css: parseFloat(canvas.style.width) || canvas.clientWidth,
        client: canvas.clientWidth, dpr: devicePixelRatio,
        visual: rect.width, frame: frameRect.width, frameLeft: frameRect.left, right: rect.right,
      };
    });
    assert(chart, 'the markets chart canvas exists');
    const zoom = 1.75;
    assert(Math.abs(chart.css - chart.client) <= 1.5, `the canvas keeps its layout width in style px (${chart.css} vs clientWidth ${chart.client})`);
    assert(chart.backing >= Math.round(chart.client * chart.dpr * zoom) - 2,
      `the backing store carries the scale (${chart.backing} for ${chart.client} css px × dpr ${chart.dpr} × zoom ${zoom})`);
    assert(chart.visual <= chart.frame + 2 && chart.right <= chart.frameLeft + chart.frame + 2,
      `the zoomed canvas stays inside its card (${chart.visual.toFixed(0)} of ${chart.frame.toFixed(0)})`);
    // Text grows on screen: a label's visual height (rect, window px) is its
    // layout height (clientHeight, stylesheet px) times the scale.
    const label = await page.evaluate(() => {
      const node = document.querySelector('.b-screen .b-tile__note, .b-screen p, .b-screen span');
      const rect = node.getBoundingClientRect();
      return { visual: rect.height, layout: node.clientHeight || rect.height };
    });
    assert(label.visual >= label.layout * zoom - 2, `text grew with the scale (${label.visual} visual px for ${label.layout} layout px)`);
    if (screenshots) await page.screenshot({ path: path.join(screenshots, 'tv-bento-175.png') });
    // Exercise the same screen-local setting API; the scale buttons are not
    // currently placed in Bento's Appearance sheet.
    const after = await page.evaluate(() => {
      window.YildirimScale.set(200);
      return { attribute: document.documentElement.getAttribute('data-ui-scale'), stored: localStorage.getItem('yildirim.ui.scale') };
    });
    assert.deepEqual(after, { attribute: '200', stored: '200' });
    await page.evaluate(() => window.YildirimScale.set('auto'));
    assert.equal(await page.evaluate(() => localStorage.getItem('yildirim.ui.scale')), 'auto');
    await page.goto(`${base}/#/ai`, { waitUntil: 'load' });
    await page.waitForSelector('#root .remote-ai .ai-compose-row', { timeout: 15000 });
    const aiLayout = await page.evaluate(() => {
      const workspace = document.querySelector('.remote-ai').getBoundingClientRect();
      const header = document.querySelector('.topbar').getBoundingClientRect();
      return { scale: document.documentElement.getAttribute('data-ui-scale'), top: workspace.top,
        bottom: workspace.bottom, headerBottom: header.bottom, viewport: innerHeight };
    });
    assert.equal(aiLayout.scale, '175', 'the Classic AI route keeps the TV scale');
    assert(Math.abs(aiLayout.top - aiLayout.headerBottom) <= 4, `AI starts below the header (${JSON.stringify(aiLayout)})`);
    assert(Math.abs(aiLayout.bottom - aiLayout.viewport) <= 4, `AI fills the TV screen (${JSON.stringify(aiLayout)})`);
    await context.close();
    console.log('OK - television user agent: 175 % by default, full-height AI, crisp chart backing store, scale setting persists per browser');
  }

  // ------------------------------------------------- 3. a desktop agent is untouched
  {
    const { context, page } = await open({ viewport: { width: 1920, height: 1080 } });
    await page.goto(`${base}/`, { waitUntil: 'load' });
    await page.waitForSelector('#root canvas', { timeout: 15000 });
    const scale = await page.evaluate(() => ({
      attribute: document.documentElement.getAttribute('data-ui-scale'),
      zoom: document.documentElement.style.zoom,
    }));
    assert.deepEqual(scale, { attribute: '100', zoom: '' });
    await context.close();
    console.log('OK - a desktop agent keeps 100 %');
  }

  // ------------------------------------------------- 4. a dead module graph explains itself
  {
    const { context, page } = await open({ viewport: { width: 1920, height: 1080 } });
    debugPage = page;
    await page.route('**/js/bento/desktop.js', (route) => route.abort());
    await page.goto(`${base}/bento.html`, { waitUntil: 'load' });
    await page.getByText('This screen did not start', { exact: true }).waitFor({ timeout: 8000 });
    const card = await page.locator('[data-boot-card]').innerText();
    assert(/Browser: Mozilla/.test(card), 'the card names the browser for the report');
    assert(/Could not load|desktop\.js|Failed to fetch/i.test(card), 'the card names what failed');
    if (screenshots) await page.screenshot({ path: path.join(screenshots, 'watchdog.png') });
    await page.unroute('**/js/bento/desktop.js');
    await page.getByRole('button', { name: 'Open Classic UI', exact: true }).click();
    await page.waitForURL((url) => new URL(url).pathname === '/', { timeout: 10000 });
    assert.equal(await page.evaluate(() => localStorage.getItem('yildirim.ui.style')), 'classic', 'the way out also switches the saved style');
    await page.waitForSelector('#root canvas', { timeout: 15000 });
    await context.close();
    console.log('OK - a module graph that cannot load shows the watchdog card, names the browser, and opens Classic on request');
  }

  // ------------------------------------------------- 5. an engine whose rects are in layout px
  // Chromium changed `getBoundingClientRect()` under CSS zoom in version 128:
  // older engines (most televisions) report the rect with the zoom already
  // divided out, newer ones include it. `layoutRect()` tells the two apart by
  // comparing the rect with `clientWidth`; the emulation here makes the modern
  // engine report the old way, so the old branch is exercised for real.
  {
    const { context, page } = await open({ viewport: { width: 1920, height: 1080 }, userAgent: TV_UA }, `
      ${TV_PLATFORM}
      (function () {
        var native = Element.prototype.getBoundingClientRect;
        Element.prototype.getBoundingClientRect = function () {
          var rect = native.call(this);
          var zoom = window.YildirimScale && window.YildirimScale.factor ? window.YildirimScale.factor() : 1;
          if (zoom === 1) return rect;
          var out = {};
          ['x', 'y', 'left', 'top', 'right', 'bottom', 'width', 'height'].forEach(function (key) { out[key] = rect[key] / zoom; });
          return Object.assign(out, { toJSON: function () { return out; } });
        };
      })();
    `);
    debugPage = page;
    await page.goto(`${base}/`, { waitUntil: 'load' });
    await page.waitForSelector('#root canvas', { timeout: 15000 });
    const probe = await page.evaluate(async () => {
      const { layoutRect, viewportWidth } = await import('/js/viewport.js');
      const node = document.querySelector('[data-tip]') || document.body;
      const rect = node.getBoundingClientRect();
      const layout = layoutRect(node);
      return {
        zoom: window.YildirimScale.factor(),
        rectWidth: rect.width, clientWidth: node.clientWidth, layoutWidth: layout.width,
        viewportWidth: viewportWidth(), innerWidth,
        hasTip: Boolean(node.closest('[data-tip]')),
      };
    });
    assert.equal(probe.zoom, 1.75, 'the television scale is applied');
    assert(Math.abs(probe.rectWidth - probe.clientWidth) <= 1, `the emulation reports rects in layout px (${probe.rectWidth} vs clientWidth ${probe.clientWidth})`);
    assert(Math.abs(probe.layoutWidth - probe.clientWidth) <= 1, `layoutRect() recognises the layout-px rect and leaves it alone (${probe.layoutWidth} vs ${probe.clientWidth})`);
    assert(Math.abs(probe.viewportWidth * probe.zoom - probe.innerWidth) <= 1, `viewportWidth() is the window in layout px (${probe.viewportWidth} × ${probe.zoom} vs ${probe.innerWidth})`);
    assert(probe.hasTip, 'a tooltip control exists to hover');
    await page.locator('[data-tip]').first().hover();
    await page.locator('.tooltip-layer[role="tooltip"]').waitFor({ state: 'visible', timeout: 3000 });
    const bubble = await page.evaluate(() => {
      // The tooltip is placed with `style.left/top` in layout px; its *visual*
      // box is those times the zoom, which is what the user sees. Measure both
      // spaces and compare each with its own window.
      const layer = document.querySelector('.tooltip-layer[role="tooltip"]');
      const rect = layer.getBoundingClientRect();
      const zoom = window.YildirimScale.factor();
      return {
        left: parseFloat(layer.style.left), top: parseFloat(layer.style.top),
        width: rect.width, height: rect.height,
        viewportWidth: innerWidth / zoom, viewportHeight: innerHeight / zoom,
        text: layer.textContent,
      };
    });
    assert(bubble.text && bubble.text.length > 0, 'the tooltip has text');
    assert(bubble.left >= 0 && bubble.top >= 0 && bubble.left + bubble.width <= bubble.viewportWidth + 1 && bubble.top + bubble.height <= bubble.viewportHeight + 1,
      `the tooltip lands inside the window in layout px (${JSON.stringify(bubble)})`);
    await context.close();
    console.log('OK - an engine reporting layout-px rects: layoutRect() detects the space and a tooltip stays inside the window');
  }

  assert.deepEqual(errors.filter((entry) => !/Failed to fetch dynamically imported module|error loading dynamically imported module|Importing a module script failed/i.test(entry)), [],
    'no runtime errors beyond the deliberately aborted module');
  console.log('OK - the living-room screen: both styles boot on an older engine, the scale is automatic on a television and honest about what it does');
}

main().catch(async (error) => {
  console.error(error);
  if (process.env.TV_SCREENSHOTS) await debugPage?.screenshot({ path: path.join(process.env.TV_SCREENSHOTS, 'failure.png'), fullPage: true }).catch(() => {});
  process.exitCode = 1;
}).finally(async () => {
  if (browser) await browser.close();
  if (server) server.kill('SIGTERM');
});
