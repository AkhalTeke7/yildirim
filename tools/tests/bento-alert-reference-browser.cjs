/** Supplied alert reference: real browser, fixture phone responses, no live-device claims.
 * LD_LIBRARY_PATH=/tmp/chromium-libs/lib node tools/tests/bento-alert-reference-browser.cjs
 */
const assert = require('node:assert/strict');
const { spawn } = require('node:child_process');
const { mkdir } = require('node:fs/promises');
const { chromium } = require('playwright-core');
let server, browser, page;
async function main() {
  server = spawn(process.execPath, ['tools/preview-dashboard.mjs'], { env: { ...process.env, PORT: '18086' }, stdio: ['ignore', 'pipe', 'inherit'] });
  await new Promise((resolve, reject) => {
    const timer = setTimeout(() => reject(Error('preview timeout')), 15000);
    server.stdout.on('data', (data) => { if (String(data).includes('serving ')) { clearTimeout(timer); resolve(); } });
    server.once('error', reject);
  });
  const binary = (await import('@sparticuz/chromium')).default;
  browser = await chromium.launch({ executablePath: await binary.executablePath(), args: binary.args, headless: true });
  page = await browser.newPage({ viewport: { width: 1440, height: 1000 }, reducedMotion: 'reduce' });
  const errors = []; page.on('pageerror', (error) => errors.push(error.message));
  const base = 'http://127.0.0.1:18086';
  let alerts = [], posts = [], fail = false;
  const pairs = ['Gold / USD', 'EUR / USD', 'GBP / USD', 'Bitcoin / USD'];
  await page.route('**/api/alerts', async (route) => {
    const request = route.request();
    if (request.method() === 'POST') {
      const draft = request.postDataJSON(); posts.push(draft);
      if (fail) return route.fulfill({ status: 503, json: { error: 'Fixture phone unavailable' } });
      alerts.push({ ...draft, id: 'reference-alert', enabled: true, symbol: draft.pair === 'Gold / USD' ? 'XAUUSD' : 'EURUSD', target: Number(draft.target), state: 'up' });
      return route.fulfill({ json: { saved: true } });
    }
    return route.fulfill({ json: { alerts, pairs, channels: ['Phone', 'Telegram', 'Bale'] } });
  });
  await page.route('**/api/alerts/reference-alert', async (route) => {
    if (route.request().method() === 'DELETE') alerts = [];
    else Object.assign(alerts[0], route.request().postDataJSON());
    return route.fulfill({ json: { saved: true } });
  });
  const go = async () => { await page.goto(`${base}/bento.html#/alerts`); await page.locator('.b-armed-alerts').waitFor(); };
  const screenshot = async (name) => {
    if (!process.env.BENTO_SCREENSHOTS) return;
    await mkdir(process.env.BENTO_SCREENSHOTS, { recursive: true });
    await page.screenshot({ path: `${process.env.BENTO_SCREENSHOTS}/${name}.png`, fullPage: true });
  };
  const open = async () => { await page.getByRole('button', { name: 'New alert', exact: true }).first().click(); };
  const editor = page.locator('.b-alert-editor');
  await go();
  await page.evaluate(async () => (await import('/js/bento/theme.js')).setBentoTheme('day'));
  await page.getByText('No alerts armed', { exact: true }).waitFor();
  assert.equal(await page.getByRole('button', { name: 'New alert', exact: true }).count(), 1,
    'the header plus is the only create-alert action in the empty state');
  assert.equal(await page.locator('.b-armed-alerts .b-empty .b-hint').count(), 0, 'empty alert state has no instructional copy');
  assert.equal(await page.locator('.b-region--channels, .b-region--engine').count(), 0);
  assert.equal(await editor.isVisible(), false);
  assert.equal(await page.locator('.b-alert-quick > button').count(), 2);
  const check = page.waitForRequest((r) => r.url().endsWith('/api/alerts/check') && r.method() === 'POST');
  await page.getByRole('button', { name: 'Check targets now', exact: true }).click(); await check;
  const ring = page.waitForRequest((r) => r.url().endsWith('/api/alerts/test-sound') && r.method() === 'POST');
  await page.getByRole('button', { name: 'Ring the phone alarm', exact: true }).click(); await ring;
  const history = page.waitForRequest((r) => r.url().endsWith('/api/alerts/triggered'));
  await page.getByRole('button', { name: 'History', exact: true }).click(); await history;
  await page.getByText('No triggered alerts yet.', { exact: true }).waitFor();
  await page.keyboard.press('Escape');
  await screenshot('alerts-empty-desktop');

  await open();
  const instrument = editor.getByLabel('Instrument', { exact: true });
  const initial = await instrument.inputValue();
  await instrument.focus(); await page.keyboard.press('Space'); await page.keyboard.press('Escape');
  assert.equal(await instrument.inputValue(), initial, 'Opening/dismissing a picker must not cycle the instrument');
  assert.equal(await instrument.locator('option').count(), 4);
  await instrument.selectOption('EUR / USD');
  assert.equal(await instrument.inputValue(), 'EUR / USD');
  const target = editor.getByLabel('Target price', { exact: true });
  const current = Number(await target.inputValue());
  assert(current > 0 && current < 10, 'The selected instrument uses its own real quote');
  await editor.getByRole('button', { name: 'Increase level', exact: true }).click();
  assert(Math.abs(Number(await target.inputValue()) - current - .001) < .000001);
  assert.equal(await editor.getByRole('button', { name: /^(Above|Below|Crosses|High|Low)$/ }).count(), 0);
  await editor.getByRole('button', { name: 'Telegram', exact: true }).click();
  assert.equal(await editor.getByRole('button', { name: 'Telegram', exact: true }).getAttribute('aria-pressed'), 'true');
  await editor.getByRole('button', { name: 'RSI', exact: true }).click();
  assert.equal(await editor.getByRole('button', { name: 'Immediate', exact: true }).getAttribute('aria-pressed'), 'false');
  await editor.getByRole('button', { name: 'Immediate', exact: true }).click();
  assert.equal(await editor.getByRole('button', { name: 'Immediate', exact: true }).getAttribute('aria-pressed'), 'true');
  await editor.getByRole('button', { name: 'Market structure shift', exact: true }).click();
  await editor.getByRole('button', { name: 'Fair Value Gap (FVG)', exact: true }).click();
  const note = 'Watch the retest before entry.\nیادداشت آلارم باید در لیست دیده شود. ' + 'Long note stays readable. '.repeat(8);
  await editor.getByLabel('Note', { exact: true }).fill(note);
  await screenshot('alerts-new-desktop');
  await target.fill('0');
  await editor.getByRole('button', { name: 'Arm alert', exact: true }).click();
  assert.equal(posts.length, 0);
  await target.fill('1.10000'); fail = true;
  await editor.getByRole('button', { name: 'Arm alert', exact: true }).click();
  await page.getByText('Fixture phone unavailable', { exact: true }).waitFor();
  assert.equal(await editor.getByLabel('Note', { exact: true }).inputValue(), note);
  assert(await editor.getByRole('button', { name: 'Arm alert', exact: true }).isEnabled());
  fail = false;
  await editor.getByRole('button', { name: 'Arm alert', exact: true }).click();
  await editor.waitFor({ state: 'hidden' });
  assert.equal(posts.length, 2);
  const draft = posts.at(-1);
  assert.equal(draft.pair, 'EUR / USD'); assert.equal(draft.channel, 'Telegram'); assert.equal(draft.note, note);
  assert.equal(draft.confirmationMode, 'mss1m');
  assert(draft.confirmationConfig.enableMss && draft.confirmationConfig.enableFvg);
  for (const key of ['direction', 'state', 'above', 'below', 'crosses']) assert(!(key in draft), `Client must not send ${key}`);
  await page.locator('.b-alert-note').filter({ hasText: 'Watch the retest' }).waitFor();
  assert.equal(await page.locator('.b-alert-note').textContent(), note);
  assert.equal(await page.getByRole('button', { name: 'New alert', exact: true }).count(), 1,
    'the header plus remains the only create-alert action with alerts armed');
  await screenshot('alerts-armed-desktop');
  const arm = page.getByRole('switch', { name: 'Arm EUR / USD', exact: true });
  await arm.click();
  await page.waitForFunction(() => document.querySelector('[aria-label="Arm EUR / USD"]')?.getAttribute('aria-checked') === 'false');
  await page.getByRole('button', { name: 'Edit EUR / USD', exact: true }).click();
  assert.equal(await editor.getByLabel('Note', { exact: true }).inputValue(), note);
  await editor.getByLabel('Note', { exact: true }).fill('Edited note on armed card');
  await editor.getByRole('button', { name: 'Save changes', exact: true }).click();
  await page.getByText('Edited note on armed card', { exact: true }).waitFor();

  for (const width of [390, 720, 768, 1024, 1440, 1920, 2560]) {
    await page.setViewportSize({ width, height: 1000 });
    assert(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth));
    await open();
    const form = width > 720 ? editor : page.locator('.b-sheet');
    await form.getByLabel('Instrument', { exact: true }).selectOption('Gold / USD');
    assert.equal(await form.getByRole('button', { name: /^(Above|Below|Crosses)$/ }).count(), 0);
    assert(await form.getByLabel('Note', { exact: true }).isVisible());
    if (width >= 1440) {
      const box = await editor.boundingBox();
      assert(box.width > width * .35, `Desktop editor must not be a phone-width column: ${JSON.stringify(box)}`);
    }
    if (width === 390 || width === 1920) await screenshot(`alerts-new-${width}`);
    await form.getByRole('button', { name: 'Cancel', exact: true }).click();
  }
  await page.setViewportSize({ width: 1440, height: 1000 });
  await page.getByRole('button', { name: 'Delete EUR / USD', exact: true }).click();
  await page.getByText('No alerts armed', { exact: true }).waitFor();
  await open();
  await editor.getByLabel('Note', { exact: true }).fill('Draft survives quote refresh');
  await editor.getByLabel('Note', { exact: true }).evaluate((node) => { node.focus(); node.setSelectionRange(5, 10); });
  alerts = [{ id: 'refresh-only', pair: 'Gold / USD', symbol: 'XAUUSD', target: 4200, enabled: true, note: 'Quote refresh fixture' }];
  await page.evaluate(async () => { const bus = await import('/js/bus.js'); bus.emit('quotes.update', {}); });
  await page.getByText('Quote refresh fixture', { exact: true }).waitFor();
  assert.equal(await editor.getByLabel('Note', { exact: true }).inputValue(), 'Draft survives quote refresh');
  assert(await editor.getByLabel('Note', { exact: true }).evaluate((node) => document.activeElement === node && node.selectionStart === 5 && node.selectionEnd === 10));
  await page.evaluate(() => { location.hash = '#/journal'; });
  await page.locator('.b-route-view--journal').waitFor();
  assert.equal(await page.locator('.b-alert-editor, .b-sheet').count(), 0);
  // Offline quotes must not resurrect the old hardcoded gold price, or use
  // another instrument's quote as a placeholder.
  await page.route('**/api/markets/quotes', (route) => route.fulfill({ json: { quotes: [] } }));
  await page.route('**/api/markets/pairs', (route) => route.fulfill({ json: { pairs: pairs.map((pair, i) => ({ pair, symbol: ['XAUUSD', 'EURUSD', 'GBPUSD', 'BTCUSD'][i], fixed: i === 0 ? 2 : 5 })) } }));
  await go(); await open();
  assert.equal(await editor.getByLabel('Target price', { exact: true }).inputValue(), '');
  await editor.getByText('Live quote unavailable', { exact: true }).waitFor();
  await editor.getByLabel('Instrument', { exact: true }).selectOption('EUR / USD');
  assert.equal(await editor.getByLabel('Target price', { exact: true }).inputValue(), '');
  assert.deepEqual(errors, []);
  console.log('OK - reference alert tiles/empty and armed states; real check/alarm/history requests; picker/stepper, inferred-direction payload, note create/edit, failed save retry, quote refresh and 7 responsive widths');
}
main().catch(async (error) => { console.error(error); if (page) await page.screenshot({ path: '/tmp/bento-alert-reference-failure.png', fullPage: true }).catch(() => {}); process.exitCode = 1; }).finally(async () => { await browser?.close(); server?.kill(); });
