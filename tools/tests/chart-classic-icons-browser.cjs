/** Real Chromium + sample preview API. No live-phone or native-device claims.
 *
 * node tools/tests/chart-classic-icons-browser.cjs
 * CHART_ICON_PREVIEW_URL may point to an already-running preview instead.
 */
const assert = require('node:assert/strict');
const { spawn } = require('node:child_process');
const net = require('node:net');
const { chromium } = require('playwright-core');

let server;
let browser;

async function freePort() {
  const listener = net.createServer();
  await new Promise((resolve, reject) => listener.once('error', reject).listen(0, '127.0.0.1', resolve));
  const port = listener.address().port;
  await new Promise((resolve) => listener.close(resolve));
  return port;
}

async function preview() {
  if (process.env.CHART_ICON_PREVIEW_URL) return process.env.CHART_ICON_PREVIEW_URL.replace(/\/$/, '');
  const port = await freePort();
  server = spawn(process.execPath, ['tools/preview-dashboard.mjs'], {
    env: { ...process.env, PORT: String(port) }, stdio: ['ignore', 'pipe', 'inherit'],
  });
  await new Promise((resolve, reject) => {
    const timer = setTimeout(() => reject(new Error('preview server timeout')), 15000);
    server.stdout.on('data', (chunk) => {
      if (String(chunk).includes('serving ')) { clearTimeout(timer); resolve(); }
    });
    server.once('error', reject);
    server.once('exit', (code) => { if (code) reject(new Error(`preview exited: ${code}`)); });
  });
  return `http://127.0.0.1:${port}`;
}

async function svgMarkup(page, selector) {
  return page.locator(selector).evaluateAll((nodes) => nodes.map((node) => node.outerHTML));
}

async function assertIndicatorGeometry(page) {
  const geometry = await page.locator('.chart-active-indicators__toggle').evaluate((button) => {
    const glyph = button.querySelector(':scope > svg');
    const arrow = button.querySelector('.chart-active-indicators__chevron');
    const box = glyph.getBoundingClientRect(), margins = getComputedStyle(glyph), arrowBox = arrow.getBoundingClientRect();
    return {
      glyphWidth: box.width + parseFloat(margins.marginLeft) + parseFloat(margins.marginRight),
      glyphHeight: box.height + parseFloat(margins.marginTop) + parseFloat(margins.marginBottom),
      arrowWidth: arrowBox.width, arrowHeight: arrowBox.height, buttonHeight: button.getBoundingClientRect().height,
    };
  });
  for (const side of ['glyphWidth', 'glyphHeight', 'arrowWidth', 'arrowHeight']) {
    assert(Math.abs(geometry[side] - 22) < 0.1, `indicator ${side} keeps its original badge slot`);
  }
  assert(Math.abs(geometry.buttonHeight - 32) < 0.1, 'indicator toggle retains its original hit area');
}

async function runViewport(base, mobile) {
  const binary = (await import('@sparticuz/chromium')).default;
  // The single-process Lambda flag can terminate Chromium when switching its
  // emulated viewport/context. A normal headless process is steadier here.
  browser = await chromium.launch({
    executablePath: await binary.executablePath(),
    args: binary.args.filter((arg) => arg !== '--single-process'),
    headless: true,
  });
  const context = await browser.newContext({
    viewport: mobile ? { width: 390, height: 844 } : { width: 1440, height: 1000 },
    isMobile: mobile, hasTouch: mobile, reducedMotion: 'reduce',
  });
  // A saved palette exercises the same pinned icons in each document. The
  // desktop case also unpins and re-pins one tool through the real flyout.
  await context.addInitScript(() => {
    if (!location.protocol.startsWith('http')) return;
    localStorage.setItem('yildirim.chart.pinnedTools', JSON.stringify(['ray', 'fib', 'text', 'rect']));
    // Keep the user's movable palette clear of the indicator control.
    localStorage.setItem('yildirim.chart.pinnedToolsPosition', JSON.stringify({ left: '10px', top: '75px' }));
    localStorage.removeItem('yildirim.webDrawings.XAUUSD|*');
  });
  const page = await context.newPage();
  page.setDefaultTimeout(12000);
  const errors = [];
  page.on('pageerror', (error) => errors.push(error.message));
  const activate = (locator) => mobile ? locator.tap() : locator.click();
  let classic;

  for (const bento of [false, true]) {
    const reset = await page.request.put(`${base}/api/markets/drawings`, { data: { drawings: [] } });
    assert(reset.ok(), 'preview fixture drawings reset');
    await page.goto(`${base}/${bento ? 'bento.html' : ''}#/markets`);
    await page.locator('.chart canvas').waitFor();
    await page.locator('.chart-active-indicators__toggle').waitFor();
    await page.locator('.chart-pinned-tool__action[aria-label="Ray"]').waitFor();

    const defaults = await page.evaluate(async () => {
      const ui = await import('/js/ui.js');
      return [ui.icon('undo'), ui.iconButton('undo'), ui.button('Action', { icon: 'undo' })]
        .map((node) => node.matches('.b-icon-badge') || Boolean(node.querySelector('.b-icon-badge')));
    });
    assert.deepEqual(defaults, [bento, bento, bento], 'other shared UI still follows its document style');
    if (bento) {
      assert.equal(await page.locator('.b-market-picker__arrow .b-icon-badge').count(), 0);
      const arrow = await page.locator('.b-market-picker__arrow svg').evaluate((svg) => ({
        path: svg.querySelector('path').getAttribute('d'), transform: getComputedStyle(svg).transform,
      }));
      assert.equal(arrow.path, 'M9 6l6 6-6 6');
      assert.match(arrow.transform, /^matrix\(0, 1, -1, 0, 0, 0\)$/);
      const slots = await page.locator('.chart-toolbar__tools > .button:not(.button--icon) > svg').evaluateAll((nodes) =>
        nodes.map((svg) => {
          const style = getComputedStyle(svg);
          return svg.getBoundingClientRect().width + parseFloat(style.marginLeft) + parseFloat(style.marginRight);
        }));
      assert.equal(slots.length, 3);
      assert(slots.every((width) => Math.abs(width - 20) < 0.1), 'labeled actions retain their original icon slot and width');
      await assertIndicatorGeometry(page);
      await activate(page.getByRole('button', { name: 'Select candle interval', exact: true }));
      const timeframe = page.locator('.b-chart-sheet');
      await timeframe.waitFor();
      assert((await timeframe.locator('.chart-interval-family__label .b-icon-badge').count()) > 0,
        'the Bento timeframe sheet retains its own badges');
      await activate(timeframe.getByRole('button', { name: 'Close', exact: true }));
      await timeframe.waitFor({ state: 'hidden' });
    }

    // Reload is recreated after the chart response, rather than mounted once
    // with the toolbar. Check its actual request and its replacement glyph.
    const reload = page.getByRole('button', { name: 'Reload candles', exact: true });
    assert(await reload.isEnabled(), 'reload is available for the current instrument');
    const previousReload = await reload.elementHandle();
    const reloaded = page.waitForResponse((response) =>
      new URL(response.url()).pathname === '/api/markets/chart/open' && response.request().method() === 'POST');
    await activate(reload);
    assert((await reloaded).ok(), 'reload still requests candles');
    await page.waitForFunction((oldButton) => !oldButton.isConnected, previousReload);
    await previousReload.dispose();
    const reloadGlyph = await svgMarkup(page, '.chart-toolbar__tools button[aria-label="Reload candles"] svg');
    assert.equal(reloadGlyph.length, 1);
    assert(reloadGlyph[0].includes('M20 12a8 8 0 1 1-2.6-5.9'), 'replacement uses the Classic refresh path');

    const ray = page.locator('.chart-pinned-tool__action[aria-label="Ray"]');
    await activate(ray);
    assert.equal(await ray.getAttribute('aria-pressed'), 'true', 'saved favorite still arms its tool');
    const lines = page.getByRole('button', { name: 'Lines · 5 tools', exact: true });
    await activate(lines);
    assert.equal(await lines.getAttribute('aria-expanded'), 'true');
    const panel = page.locator('.chart-tool-flyout:not([hidden])');
    if (!mobile) {
      await panel.getByRole('button', { name: 'Unpin Ray', exact: true }).click();
      assert.equal(await page.locator('.chart-pinned-tool__action[aria-label="Ray"]').count(), 0);
      await panel.getByRole('button', { name: 'Pin Ray', exact: true }).click();
      assert.equal(await page.locator('.chart-pinned-tool__action[aria-label="Ray"]').count(), 1);
    } else if (bento) {
      // Classic's narrow mobile flyout already has a hit-target issue on the
      // baseline. Bento's real touch interaction can still be checked here.
      await panel.getByRole('button', { name: 'Pin Trend line', exact: true }).tap();
      assert.equal(await page.locator('.chart-pinned-tool__action[aria-label="Trend line"]').count(), 1);
      await panel.getByRole('button', { name: 'Unpin Trend line', exact: true }).tap();
      assert.equal(await page.locator('.chart-pinned-tool__action[aria-label="Trend line"]').count(), 0);
    }
    await activate(lines);
    assert.equal(await lines.getAttribute('aria-expanded'), 'false');

    await activate(page.locator('.chart-active-indicators__toggle'));
    await page.locator('.chart-active-indicators__row').first().waitFor();
    const hide = page.getByRole('button', { name: 'Hide EMA 21 / 55', exact: true });
    await activate(hide);
    const show = page.getByRole('button', { name: 'Show EMA 21 / 55', exact: true });
    await show.waitFor();
    const hiddenGlyph = await svgMarkup(page, '.chart-active-indicators__row:first-child .chart-active-indicators__action:first-of-type svg');
    await activate(show);
    await hide.waitFor();
    if (bento) {
      // The chart's surrounding Bento sheets are not part of the icon swap.
      // The sample server exposes the list but not this individual study.
      const studyUrl = '**/api/indicators/chart/preview-ema';
      await page.route(studyUrl, (route) => route.fulfill({
        status: 200, json: { id: 'preview-ema', title: 'EMA 21 / 55', settings: {} },
      }));
      await activate(page.getByRole('button', { name: 'Settings for EMA 21 / 55', exact: true }));
      const sheet = page.locator('.b-chart-sheet');
      await sheet.waitFor();
      assert.equal(await sheet.getByRole('button', { name: 'Save', exact: true }).locator('.b-icon-badge').count(), 1,
        'the Bento indicator settings sheet retains its own badge');
      await activate(sheet.getByRole('button', { name: 'Cancel', exact: true }));
      await sheet.waitFor({ state: 'hidden' });
      await page.unroute(studyUrl);
    }

    const snapshot = {
      toolbar: await svgMarkup(page, '.chart-toolbar__tools button svg'),
      reload: reloadGlyph,
      railAndFlyouts: await svgMarkup(page, '.chart-drawing-rail svg'),
      railActions: await svgMarkup(page, '.chart-tool-sidebar__actions button svg'),
      pinned: await svgMarkup(page, '.chart-pinned-tools svg'),
      indicators: await svgMarkup(page, '.chart-active-indicators svg'),
      hiddenGlyph,
    };
    assert.equal(snapshot.toolbar.length, 8);
    assert.equal(snapshot.railAndFlyouts.length, 21, 'five family glyphs and sixteen flyout tools');
    assert.equal(snapshot.railActions.length, 3);
    assert.equal(snapshot.pinned.length, 4);
    assert(snapshot.indicators.length >= 6);
    assert.equal(snapshot.hiddenGlyph.length, 1);
    assert.equal(await page.locator('.chart-card .b-icon-badge').count(), 0);

    // Draw and select a real box so the generated drawing menu is covered too.
    await activate(page.locator('.chart-pinned-tool__action[aria-label="Box"]'));
    const canvas = page.locator('.chart canvas');
    await canvas.scrollIntoViewIfNeeded();
    let plot = await canvas.boundingBox();
    const x = plot.x + plot.width * 0.28;
    const y = plot.y + plot.height * 0.34;
    const dx = plot.width * 0.20;
    const dy = plot.height * 0.20;
    const saved = page.waitForRequest((request) => new URL(request.url()).pathname === '/api/markets/drawings' && request.method() === 'PUT');
    if (mobile) {
      const cdp = await context.newCDPSession(page);
      await cdp.send('Input.dispatchTouchEvent', { type: 'touchStart', touchPoints: [{ x, y }] });
      await cdp.send('Input.dispatchTouchEvent', { type: 'touchMove', touchPoints: [{ x: x + dx, y: y + dy }] });
      await cdp.send('Input.dispatchTouchEvent', { type: 'touchEnd', touchPoints: [] });
      await cdp.detach();
    } else {
      await page.mouse.move(x, y); await page.mouse.down();
      await page.mouse.move(x + dx, y + dy, { steps: 6 }); await page.mouse.up();
    }
    assert((await saved).postDataJSON().drawings.some((drawing) => drawing.tool === 'rect'));
    if (mobile) await page.touchscreen.tap(x + dx / 2, y + dy / 2);
    else await page.mouse.click(x + dx / 2, y + dy / 2);
    await page.locator('.chart-dmenu').waitFor({ state: 'visible' });
    snapshot.drawingMenu = await svgMarkup(page, '.chart-dmenu svg');
    assert(snapshot.drawingMenu.length >= 8, 'selected drawing shows its working action menu');

    // The text editor has its own factory and a different Classic stroke width.
    await activate(page.locator('.chart-pinned-tool__action[aria-label="Text note"]'));
    await canvas.scrollIntoViewIfNeeded();
    plot = await canvas.boundingBox();
    if (mobile) await page.touchscreen.tap(plot.x + plot.width * 0.7, plot.y + plot.height * 0.4);
    else await page.mouse.click(plot.x + plot.width * 0.7, plot.y + plot.height * 0.4);
    await page.locator('.chart-text-editor').waitFor({ state: 'visible' });
    snapshot.editor = await svgMarkup(page, '.chart-text-editor svg');
    assert.equal(snapshot.editor.length, 4);
    assert(snapshot.editor.every((svg) => svg.includes('stroke-width="1.8"')));
    await activate(page.locator('.chart-text-editor__close'));
    await page.locator('.chart-text-editor').waitFor({ state: 'hidden' });

    // The screenshot is fullscreen; exercise the real fullscreen transition
    // and compare those glyphs as well as the ordinary chart card.
    await activate(page.getByRole('button', { name: 'Full screen chart', exact: true }));
    await page.locator('.chart-card--full').waitFor();
    await page.waitForFunction(() => document.fullscreenElement === document.documentElement);
    snapshot.fullToolbar = await svgMarkup(page, '.chart-toolbar__tools button svg');
    snapshot.fullRail = await svgMarkup(page, '.chart-drawing-rail svg');
    snapshot.fullPinned = await svgMarkup(page, '.chart-pinned-tools svg');
    snapshot.fullIndicators = await svgMarkup(page, '.chart-active-indicators svg');
    assert.equal(snapshot.fullToolbar.length, 8);
    if (bento) {
      await assertIndicatorGeometry(page);
      const widths = await page.locator('.chart-toolbar__tools > .button:not(.button--icon)').evaluateAll((nodes) =>
        nodes.map((node) => node.getBoundingClientRect().width));
      assert.equal(widths.length, 3);
      assert(widths.every((width) => Math.abs(width - 38) < 0.1), 'fullscreen actions retain their original width');
    }
    await activate(page.getByRole('button', { name: 'Leave full screen', exact: true }));
    await page.locator('.chart-card--full').waitFor({ state: 'hidden' });
    await page.waitForFunction(() => !document.fullscreenElement);

    for (const [name, icons] of Object.entries(snapshot)) {
      assert(icons.every((svg) => svg.includes('viewBox="0 0 24 24"') && !svg.includes('b-icon-badge')),
        `${name} must contain only bare Classic icons`);
    }
    if (!bento) classic = snapshot;
    else {
      assert.deepEqual(snapshot, classic, 'rendered chart glyphs, sizes and paths must exactly match Classic');
      for (const theme of ['night', 'day', 'dawn', 'navy']) {
        await page.evaluate(async (id) => (await import('/js/bento/theme.js')).setBentoTheme(id), theme);
        assert.equal(await page.locator('.chart-card .b-icon-badge').count(), 0, `${theme}: chart stays Classic`);
        assert.deepEqual(await svgMarkup(page, '.chart-toolbar__tools button svg'), classic.toolbar);
      }
      await page.evaluate(() => { location.hash = '#/alerts'; });
      await page.locator('.b-route-view--alerts').waitFor();
      assert((await page.locator('.b-route-view--alerts .b-icon-badge').count()) > 0,
        'Bento alerts keep their badge icons outside the chart');
    }
  }
  assert.deepEqual(errors, [], 'no browser errors');
  console.log(`OK — ${mobile ? 'touch/mobile' : 'desktop'} chart card/fullscreen Classic icons, reload, drawing tools and indicators; Bento badges retained elsewhere`);
  await browser.close();
  browser = null;
}

(async () => {
  const base = await preview();
  await runViewport(base, false);
  await runViewport(base, true);
})().catch((error) => { console.error(error); process.exitCode = 1; })
  .finally(async () => { await browser?.close(); server?.kill('SIGTERM'); });
