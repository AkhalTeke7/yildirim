/** Bento visual polish and interaction regression, with a sample phone API.
 * npm install --no-save --package-lock=false playwright-core @sparticuz/chromium
 * node tools/tests/bento-visual-polish-browser.cjs
 * Set BENTO_SCREENSHOTS to save captures outside Git.
 */
const assert = require('node:assert/strict');
const { spawn } = require('node:child_process');
const { mkdir } = require('node:fs/promises');
const { chromium } = require('playwright-core');
let server, browser;

function luminance(color) {
  const channels = color.match(/[\d.]+/g).slice(0, 3).map(Number).map((n) => n / 255)
    .map((n) => n <= 0.04045 ? n / 12.92 : ((n + 0.055) / 1.055) ** 2.4);
  return channels[0] * 0.2126 + channels[1] * 0.7152 + channels[2] * 0.0722;
}
function contrast(a, b) {
  const x = luminance(a), y = luminance(b);
  return (Math.max(x, y) + 0.05) / (Math.min(x, y) + 0.05);
}

async function main() {
  const base = process.env.BENTO_PREVIEW_URL || 'http://127.0.0.1:18087';
  if (!process.env.BENTO_PREVIEW_URL) {
    server = spawn(process.execPath, ['tools/preview-dashboard.mjs'], {
      env: { ...process.env, PORT: '18087' }, stdio: ['ignore', 'pipe', 'inherit'],
    });
    await new Promise((resolve, reject) => {
      const timer = setTimeout(() => reject(Error('preview timeout')), 15000);
      server.stdout.on('data', (chunk) => { if (String(chunk).includes('serving ')) { clearTimeout(timer); resolve(); } });
      server.once('error', reject);
      server.once('exit', (code) => { clearTimeout(timer); reject(Error(`preview exited ${code}`)); });
    });
  }
  const binary = (await import('@sparticuz/chromium')).default;
  browser = await chromium.launch({ executablePath: await binary.executablePath(), args: binary.args, headless: true });
  const page = await browser.newPage({ viewport: { width: 1440, height: 1000 }, reducedMotion: 'reduce' });
  const errors = [], actions = [], alerts = [], feedback = [], hostnames = [];
  page.on('pageerror', (error) => errors.push(error.stack || error.message));
  await page.route('**/api/alerts', (route) => {
    if (route.request().method() === 'GET') {
      return route.fulfill({ json: { alerts: [], pairs: ['Gold / USD', 'EUR / USD'], channels: ['Phone', 'Telegram'] } });
    }
    if (route.request().method() === 'POST') {
      alerts.push(route.request().postDataJSON());
      return route.fulfill({ json: { ok: true } });
    }
    return route.continue();
  });
  for (const action of ['check', 'test-sound']) {
    await page.route(`**/api/alerts/${action}`, (route) => {
      actions.push({ action, method: route.request().method() });
      return route.fulfill({ json: { ok: true } });
    });
  }
  await page.route('**/api/feedback', (route) => {
    feedback.push(route.request().postDataJSON());
    return route.fulfill({ json: { ok: true } });
  });
  await page.route('**/api/remote/hostname', (route) => {
    hostnames.push(route.request().postDataJSON());
    return route.fulfill({ json: { ok: true } });
  });
  const go = async (route) => {
    await page.goto(`${base}/bento.html#/${route}`);
    await page.waitForSelector(`.b-route-view--${route}`);
  };
  const screenshot = async (name) => {
    if (!process.env.BENTO_SCREENSHOTS) return;
    await mkdir(process.env.BENTO_SCREENSHOTS, { recursive: true });
    await page.screenshot({ path: `${process.env.BENTO_SCREENSHOTS}/${name}.png`, fullPage: true });
  };
  const checkViewport = async () => assert(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth + 1), 'no horizontal page overflow');
  const checkFilterLabels = async (container, width) => {
    const fields = await page.locator(`${container} .b-field--pick`).evaluateAll((nodes) => nodes.map((field) => {
      const text = field.querySelector('.b-field__value');
      const value = text.getBoundingClientRect();
      const badge = field.querySelector('.b-field__badge').getBoundingClientRect();
      const chevron = field.querySelector('.b-field__chev').getBoundingClientRect();
      return { label: text.textContent, width: text.clientWidth, scrollWidth: text.scrollWidth,
        height: text.clientHeight, scrollHeight: text.scrollHeight,
        separated: badge.right <= value.left + 1 && value.right <= chevron.left + 1 };
    }));
    assert(fields.length > 0);
    for (const field of fields) {
      assert(
        field.label && field.width > 0 && field.height > 0 && field.scrollWidth <= field.width + 1 &&
          field.scrollHeight <= field.height + 1 && field.separated,
        `${container} at ${width}px must show its filter label without clipping or icon overlap: ${JSON.stringify(field)}`,
      );
    }
  };

  await go('alerts');
  await page.locator('.b-armed-alerts .b-empty').waitFor();
  const patterns = await page.evaluate(async () => {
    const { art } = await import('/js/bento/kit.js');
    await Promise.resolve(); // begin a fresh synchronous paint
    const sample = () => Array.from({ length: 3 }, () => art('ab'));
    const first = sample();
    await Promise.resolve();
    const second = sample();
    return { names: first.map((node) => node.dataset.artPattern),
      first: first.map((node) => node.outerHTML), second: second.map((node) => node.outerHTML),
      hidden: first.every((node) => node.getAttribute('aria-hidden') === 'true'),
      counts: first.map((node) => node.querySelectorAll('svg.b-card-pattern__shape').length) };
  });
  assert.deepEqual(new Set(patterns.names), new Set(['circle', 'flower', 'cloud']));
  assert.deepEqual(patterns.first, patterns.second, 'the same paint seats retain their artwork');
  assert(patterns.hidden && patterns.counts.every((n) => n >= 2 && n <= 4));

  // Every badge must contrast with both its own glyph and its card, including
  // custom hues where a fixed peach badge could vanish into the plum tile.
  const themes = [
    ['night'], ['day'], ['dawn'], ['navy'],
    ['custom', '#f5f5f5', '#00ff00'], ['custom', '#f5f5f5', '#00ffff'],
    ['custom', '#080808', '#ffcc00'], ['custom', '#080808', '#ff00ff'],
  ];
  for (const [theme, bg, fill] of themes) {
    await page.evaluate(async ([id, background, accent]) => {
      const palette = await import('/js/bento/theme.js');
      if (id === 'custom') palette.previewBentoCustom(background, accent);
      else palette.applyBentoTheme(id);
    }, [theme, bg, fill]);
    // Let theme colour transitions settle before reading the rendered colours.
    await page.waitForTimeout(300);
    const icons = await page.locator('.b-alert-quick__icons > .b-icon-badge').evaluateAll((nodes) => nodes.map((node) => ({
      name: node.dataset.icon,
      width: node.getBoundingClientRect().width,
      badge: getComputedStyle(node.querySelector('.b-icon-badge__shape')).color,
      ink: getComputedStyle(node.querySelector('.b-icon-badge__glyph')).color,
      card: getComputedStyle(node.closest('.b-tile')).backgroundColor,
    })));
    assert.deepEqual(icons.map((item) => item.name), ['target', 'ring']);
    for (const item of icons) {
      assert(item.width >= 42, `${theme}: ${item.name} should be large enough to read`);
      assert(contrast(item.badge, item.card) >= 3, `${theme}: ${item.name} badge blends into its card`);
      assert(contrast(item.ink, item.badge) >= 4.5, `${theme}: ${item.name} glyph blends into its badge`);
    }
    const phone = await page.locator('.b-empty__main').evaluate((node) => ({
      paths: [...node.querySelectorAll('g path')].map((path) => path.getAttribute('d')),
      bg: getComputedStyle(node).color,
      ink: getComputedStyle(node.querySelector('g:last-child')).stroke,
    }));
    assert(phone.paths.some((path) => path.startsWith('M6 17V11')), 'empty state draws the ringing bell from the phone design');
    assert(phone.paths.some((path) => path.startsWith('M3.5 7.5')), 'bell includes ringing marks');
    assert(contrast(phone.ink, phone.bg) >= 4, `${theme}: phone glyph must contrast with the flower`);
  }
  await page.evaluate(async () => (await import('/js/bento/theme.js')).setBentoTheme('day'));
  await page.getByRole('button', { name: 'Check targets now', exact: true }).click();
  await page.getByRole('button', { name: 'Ring the phone alarm', exact: true }).click();
  assert.deepEqual(actions, [{ action: 'check', method: 'POST' }, { action: 'test-sound', method: 'POST' }]);

  // No overlap or viewport overflow for the new larger quick-action badges.
  for (const width of [320, 390, 720, 768, 1024, 1440, 2560]) {
    await page.setViewportSize({ width, height: 1000 });
    await checkViewport();
    const fits = await page.locator('.b-alert-quick > .b-tile').evaluateAll((tiles) => tiles.map((tile) => {
      const card = tile.getBoundingClientRect();
      const [first, arrow] = [...tile.querySelector('.b-alert-quick__icons').children].map((node) => node.getBoundingClientRect());
      return first.left >= card.left && first.right <= arrow.left + 1 && arrow.right <= card.right;
    }));
    assert(fits.every(Boolean), `${width}px alert icons must not overlap or escape their cards`);
  }
  await page.setViewportSize({ width: 1440, height: 1000 });
  await screenshot('alerts-day-desktop');
  await page.setViewportSize({ width: 390, height: 844 });
  await screenshot('alerts-day-mobile');
  await page.getByRole('button', { name: 'New alert', exact: true }).first().click();
  const mobileAlert = page.locator('.b-sheet:visible');
  await mobileAlert.getByLabel('Instrument', { exact: true }).selectOption('EUR / USD');
  await mobileAlert.getByRole('button', { name: 'Cancel', exact: true }).click();
  assert.equal(alerts.length, 0, 'cancelling the mobile sheet must not create an alert');
  await page.setViewportSize({ width: 1440, height: 1000 });
  await page.getByRole('button', { name: 'New alert', exact: true }).first().click();
  const editor = page.locator('.b-alert-editor');
  const instrument = editor.getByLabel('Instrument', { exact: true });
  await instrument.selectOption('EUR / USD');
  assert.equal(await instrument.locator('xpath=ancestor::label').locator('.b-field__value').textContent(), 'EUR / USD');
  await editor.getByLabel('Target price', { exact: true }).fill('1.25');
  await editor.getByLabel('Note', { exact: true }).fill('Watch this level');
  await editor.getByRole('button', { name: 'Telegram', exact: true }).click();
  await editor.getByRole('button', { name: 'MSS', exact: true }).click();
  await editor.getByRole('button', { name: 'FVG', exact: true }).click();
  await editor.getByRole('button', { name: 'Arm alert', exact: true }).click();
  await editor.waitFor({ state: 'hidden' });
  assert.equal(alerts.length, 1);
  assert.equal(alerts[0].pair, 'EUR / USD');
  assert.equal(alerts[0].target, '1.25');
  assert.equal(alerts[0].channel, 'Telegram');
  assert.equal(alerts[0].note, 'Watch this level');
  assert(alerts[0].confirmationConfig.enableMss && alerts[0].confirmationConfig.enableFvg);

  // The navigation uses the newly outlined monitor, and the hostname has a
  // network mark and exactly one editable value rather than a stale duplicate.
  await page.getByRole('button', { name: 'Open the menu', exact: true }).click();
  const desktop = page.locator('.b-desktop-link[data-route="server"] [data-icon="desktop"]');
  assert(await desktop.isVisible());
  assert((await desktop.locator('.b-icon-badge__glyph path[stroke="currentColor"]').count()) >= 3);
  const deskColors = await desktop.evaluate((node) => ({
    shape: getComputedStyle(node.querySelector('.b-icon-badge__shape')).color,
    ink: getComputedStyle(node.querySelector('.b-icon-badge__glyph')).color,
  }));
  assert(contrast(deskColors.shape, deskColors.ink) >= 4.5);
  await page.locator('.b-desktop-sidebar').getByRole('button', { name: 'Close the menu', exact: true }).click();
  await go('server');
  const localName = page.getByLabel('Local name (.local)', { exact: true });
  await localName.waitFor();
  const localBadge = localName.locator('xpath=ancestor::div[contains(@class,"b-field")]').locator('.b-field__badge [data-icon]');
  assert.equal(await localBadge.getAttribute('data-icon'), 'globe');
  assert((await localBadge.locator('.b-icon-badge__glyph path[stroke="currentColor"]').count()) >= 2);
  assert.equal(await localName.locator('xpath=ancestor::div[contains(@class,"b-field")]').locator('.b-field__value').count(), 0);
  await localName.fill(' desk-node ');
  await page.getByRole('button', { name: 'Save local name', exact: true }).click();
  await page.waitForFunction(() => document.querySelector('.b-toast-layer')?.textContent.includes('Local name saved'));
  assert.equal(hostnames.at(-1).hostname, 'desk-node');
  await screenshot('desktop-mode');

  // Selects show a label, send the ID, and update the visible label after both
  // a user change and a programmatic value write (including deferred options).
  const picker = await page.evaluate(async () => {
    const { select, el } = await import('/js/bento/kit.js');
    const changes = [];
    const field = select([{ id: '', label: 'Everything' }, { id: 'wire-id', label: 'Friendly label' }], '',
      (value) => changes.push(value), { ariaLabel: 'Example', icon: 'tag' });
    document.body.appendChild(field);
    const display = () => field.querySelector('.b-field__value').textContent;
    const initial = display();
    field.value = 'wire-id';
    const written = display();
    field.inputEl.value = '';
    field.inputEl.dispatchEvent(new Event('change', { bubbles: true }));
    const changed = display();
    const deferred = select([], 'live', null, { ariaLabel: 'Deferred' });
    deferred.inputEl.appendChild(el('option', { value: 'live', text: 'Live folder' }));
    deferred.value = 'live';
    const later = deferred.querySelector('.b-field__value').textContent;
    field.remove();
    return { initial, written, changed, later, changes };
  });
  assert.deepEqual(picker, { initial: 'Everything', written: 'Friendly label', changed: 'Everything', later: 'Live folder', changes: [''] });

  await go('journal');
  await page.locator('.b-journal-filters select').first().waitFor();
  const filterIcons = { Pair: 'markets', Outcome: 'tick', Direction: 'posup', Strategy: 'tag', Sort: 'sort' };
  for (const [name, icon] of Object.entries(filterIcons)) {
    const control = page.getByLabel(name, { exact: true });
    assert.equal(await control.count(), 1, `${name} has one accessible control`);
    const badge = control.locator('xpath=ancestor::label').locator('.b-field__badge [data-icon]');
    assert.equal(await badge.getAttribute('data-icon'), icon);
    assert((await badge.locator('.b-icon-badge__glyph path[stroke="currentColor"]').count()) > 0, `${name} has a visible icon outline`);
  }
  const outcome = page.getByLabel('Outcome', { exact: true });
  await outcome.focus();
  await outcome.selectOption('LOSS');
  assert.equal(await page.evaluate(() => document.activeElement.getAttribute('aria-label')), 'Outcome');
  assert.equal(await page.getByLabel('Outcome', { exact: true }).locator('xpath=ancestor::label').locator('.b-field__value').textContent(), 'LOSS');
  await page.getByLabel('Outcome', { exact: true }).selectOption('');
  assert.equal(await page.getByLabel('Outcome', { exact: true }).locator('xpath=ancestor::label').locator('.b-field__value').textContent(), 'All');
  await page.getByLabel('Sort', { exact: true }).selectOption('best');
  assert.equal(await page.getByLabel('Sort', { exact: true }).locator('xpath=ancestor::label').locator('.b-field__value').textContent(), 'Best');
  await page.getByLabel('Sort', { exact: true }).selectOption('newest');
  const filterWidths = [320, 360, 370, 390, 420, 600, 720, 721, 768, 900, 901, 1024, 1200, 1440, 2560];
  for (const width of filterWidths) {
    await page.setViewportSize({ width, height: 1000 });
    await page.waitForTimeout(100); // settle the desktop stylesheet at its breakpoint
    await checkViewport();
    await checkFilterLabels('.b-journal-filters', width);
  }
  await page.setViewportSize({ width: 390, height: 844 });
  await screenshot('journal-filters-mobile');
  await page.setViewportSize({ width: 1440, height: 1000 });
  await screenshot('journal-filters');

  await go('analysis');
  await page.locator('.b-analysis-filters select').first().waitFor();
  for (const [name, icon] of Object.entries({ Pair: 'markets', Outcome: 'tick', Strategy: 'tag' })) {
    assert.equal(await page.getByLabel(name, { exact: true }).locator('xpath=ancestor::label').locator('.b-field__badge [data-icon]').getAttribute('data-icon'), icon);
  }
  const search = page.getByLabel('Search trades', { exact: true });
  await search.fill('Gold');
  await search.evaluate((node) => { node.focus(); node.setSelectionRange(1, 3); window.__oldAnalysisSearch = node; });
  await page.waitForFunction(() => window.__oldAnalysisSearch !== document.activeElement &&
    document.activeElement?.getAttribute('aria-label') === 'Search trades' &&
    document.activeElement.selectionStart === 1 && document.activeElement.selectionEnd === 3);
  assert.equal(await page.getByLabel('Search trades', { exact: true }).inputValue(), 'Gold');
  for (const width of filterWidths) {
    await page.setViewportSize({ width, height: 1000 });
    await page.waitForTimeout(100);
    await checkViewport();
    await checkFilterLabels('.b-analysis-filters', width);
  }
  await page.setViewportSize({ width: 390, height: 844 });
  await screenshot('analysis-filters-mobile');
  await page.setViewportSize({ width: 1440, height: 1000 });
  await screenshot('analysis-filters');

  await go('news');
  await page.getByLabel('Impact', { exact: true }).waitFor();
  await page.locator('select[aria-label="Country"] option[value="US"]').waitFor({ state: 'attached' });
  for (const [name, icon] of Object.entries({ Impact: 'bell', Country: 'globe' })) {
    const badge = page.getByLabel(name, { exact: true }).locator('xpath=ancestor::label').locator('.b-field__badge [data-icon]');
    assert.equal(await badge.getAttribute('data-icon'), icon);
    assert((await badge.locator('.b-icon-badge__glyph path[stroke="currentColor"]').count()) >= 2, `${name} has a visible icon outline`);
  }
  await page.getByLabel('Impact', { exact: true }).selectOption('HIGH');
  assert.match(await page.getByLabel('Impact', { exact: true }).locator('xpath=ancestor::label').locator('.b-field__value').textContent(), /^High · /);
  await page.getByLabel('Country', { exact: true }).selectOption('US');
  assert.equal(await page.getByLabel('Country', { exact: true }).locator('xpath=ancestor::label').locator('.b-field__value').textContent(), 'US');

  await go('feedback');
  const kinds = page.locator('.b-feedback-kind');
  await kinds.first().waitFor();
  const kindPatterns = await kinds.locator('.b-tile__art').evaluateAll((nodes) => nodes.map((node) => node.dataset.artPattern));
  assert.equal(new Set(kindPatterns).size, 2, 'neighbouring feedback cards wear distinct patterns');
  await page.getByRole('button', { name: 'Feature request', exact: true }).click();
  assert.deepEqual(await kinds.locator('.b-tile__art').evaluateAll((nodes) => nodes.map((node) => node.dataset.artPattern)), kindPatterns);
  const send = page.getByRole('button', { name: 'Send to the team', exact: true });
  assert(await send.isDisabled());
  const sendIcon = send.locator('svg.b-sheet-glyph');
  assert(await sendIcon.isVisible());
  assert((await sendIcon.boundingBox()).width >= 20);
  assert((await sendIcon.locator('path[stroke="currentColor"]').count()) >= 3);
  await page.getByLabel('Your feedback', { exact: true }).fill('A clearer layout would help.');
  assert(await send.isEnabled());
  const sendColors = await send.evaluate((node) => ({ fg: getComputedStyle(node.querySelector('svg')).color, bg: getComputedStyle(node).backgroundColor }));
  assert(contrast(sendColors.fg, sendColors.bg) >= 4.5, 'enabled feedback glyph must contrast with its button');
  await screenshot('feedback-enabled');
  await send.click();
  await page.getByText('Sent to the team', { exact: true }).waitFor();
  assert.equal(feedback.at(-1).kind, 'feature');
  assert.equal(feedback.at(-1).message, 'A clearer layout would help.');
  assert(await send.isDisabled());
  assert.deepEqual(errors, []);
  console.log('OK — Bento visual polish: contrast on preset/custom themes, responsive alert art/actions, distinct stable patterns, desktop/hostname, accessible filters and feedback send');
}
main().then(async () => { await browser?.close(); server?.kill(); }).catch(async (error) => {
  console.error(error); await browser?.close(); server?.kill(); process.exitCode = 1;
});
