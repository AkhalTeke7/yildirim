/** Stateful browser regression for the redesigned system/chart screens.
 * Uses the preview server and fake phone data; it does not contact a Worker or Android device.
 * npm install --no-save --package-lock=false playwright-core @sparticuz/chromium
 * LD_LIBRARY_PATH=/tmp/chromium-libs/lib node tools/tests/bento-system-browser.cjs
 */
const assert = require('node:assert/strict');
const { spawn } = require('node:child_process');
const { readFileSync } = require('node:fs');
const { chromium } = require('playwright-core');
const PNG = readFileSync('app/src/main/assets/remote/images/favicon-32.png');
const ORIGIN = 'https://admin.akhal-teke.ir';
let browser, server, page, feedbackGate;
const state = {
  items: [], receipts: [], imagePaths: [], feedback: [], feedbackFails: true,
  scripts: [{ id: 'built', name: 'Trend sample', builtIn: true, code: 'indicator("Trend")\nplot(close)' },
    { id: 'custom', name: 'Custom RSI', builtIn: false, code: 'indicator("RSI")\nplot(close)' }],
  attached: [{ id: 'study', scriptId: 'built', title: 'Trend sample', symbol: 'XAUUSD', interval: 'shared',
    visible: true, overlay: true, settings: { mode: 'Slow', enabled: 'true', length: '14', legacy: 'kept' }, code: 'indicator("Trend")\nplot(close)' }],
  hidden: [], indicatorRequests: [], failVisible: false,
  active: 'slate', background: 'default', style: { background: '#101820', grid: '#334455', axisText: '#eeeeee' },
  appearance: { bodyUp: '#22cc77', bodyDown: '#dd4477', borderUp: '#22cc77', borderDown: '#dd4477',
    wickUp: '#22cc77', wickDown: '#dd4477', showBody: true, showBorder: true, showWick: true, previousClose: false },
  styleRequests: [], failWick: false,
};
function resetInbox() {
  state.items = [
    { id: 101, title: 'Illustrated update', body: 'The first announcement', level: 'info', publishedAt: 1700000000, read: false,
      imageUrl: '/api/img/cover_1', url: '', article: JSON.stringify({ hero: { imageUrl: '/api/img/hero_1', caption: 'Hero' },
        lead: 'An update from the team', blocks: [
          { type: 'paragraph', text: 'Article content' },
          { type: 'image', url: '/api/img/inside_1', caption: 'Linked image', link: 'https://example.com/image' },
          { type: 'image', url: 'https://evil.example/api/img/tracker' },
          { type: 'linkcard', title: 'Read the guide', url: 'https://example.com/guide' },
        ], cta: [{ label: 'Open website', action: { type: 'url', url: 'https://example.com/site' } }] }) },
    { id: 102, title: 'Unsafe image', body: 'Still readable', level: 'warning', publishedAt: 'bad timestamp', read: true,
      imageUrl: 'https://evil.example/api/img/tracker', article: JSON.stringify({ lead: 'Safe text', hero: { imageUrl: '//evil.example/api/img/nope' } }) },
    { id: 103, title: 'Legacy notice', body: 'A plain older message', level: 'info', publishedAt: 1700000100, read: false,
      imageUrl: '/api/img/legacy_1', url: 'https://example.com/status', article: '' },
    { id: 104, title: 'Hero fallback', body: 'Safe artwork', level: 'info', publishedAt: 1700000200, read: true,
      imageUrl: 'https://evil.example/api/img/nope', article: JSON.stringify({ lead: 'Hero fallback', hero: { imageUrl: '/api/img/hero_fallback' } }) },
  ];
  state.receipts = []; state.imagePaths = [];
}
function inbox() { return { enabled: true, workerOrigin: ORIGIN, unread: state.items.filter((i) => !i.read).length, items: state.items }; }
function json(route, payload, status = 200) { return route.fulfill({ status, contentType: 'application/json', body: JSON.stringify(payload) }); }
async function main() {
  server = spawn(process.execPath, ['tools/preview-dashboard.mjs'], { env: { ...process.env, PORT: '18086' }, stdio: ['ignore', 'pipe', 'inherit'] });
  await new Promise((resolve, reject) => {
    const timer = setTimeout(() => reject(Error('preview timeout')), 15000);
    server.stdout.on('data', (data) => { if (String(data).includes('serving ')) { clearTimeout(timer); resolve(); } });
    server.once('error', reject); server.once('exit', (code) => reject(Error(`preview exited ${code}`)));
  });
  const { default: binary } = await import('@sparticuz/chromium');
  browser = await chromium.launch({ executablePath: await binary.executablePath(), args: binary.args, headless: true });
  page = await browser.newPage({ viewport: { width: 390, height: 844 }, reducedMotion: 'reduce' });
  const errors = [], external = [];
  page.on('pageerror', (error) => errors.push(error.stack || error.message));
  page.on('request', (request) => { if (/^https:\/\/(?:admin\.akhal-teke\.ir|evil\.example)/.test(request.url())) external.push(request.url()); });
  await page.addInitScript(() => {
    localStorage.setItem('yildirim.remote.token', 'paired-test-token');
    localStorage.setItem('yildirim.ui.style', 'classic');
    window.open = (...args) => { window.__opened = args; return null; };
  });
  await page.route('**/api/inbox**', async (route) => {
    const req = route.request(), u = new URL(req.url()), path = u.pathname;
    if (path.startsWith('/api/inbox/image/')) {
      state.imagePaths.push({ path, token: u.searchParams.get('token'), headers: req.headers() });
      return route.fulfill({ status: 200, contentType: 'image/png', body: PNG });
    }
    if (path === '/api/inbox' && req.method() === 'GET') return json(route, inbox());
    if (path === '/api/inbox/read' && req.method() === 'POST') {
      const body = req.postDataJSON(); state.receipts.push({ kind: 'read', body, authorization: req.headers().authorization });
      for (const item of state.items) if (body.all || body.ids?.includes(item.id)) item.read = true;
      return json(route, inbox());
    }
    if (path === '/api/inbox/clicked' && req.method() === 'POST') {
      state.receipts.push({ kind: 'clicked', body: req.postDataJSON(), authorization: req.headers().authorization }); return json(route, { ok: true });
    }
    if (path === '/api/inbox' && req.method() === 'DELETE') { state.items = []; return json(route, inbox()); }
    return route.continue();
  });
  await page.route('**/api/feedback', async (route) => {
    if (route.request().method() !== 'POST') return route.continue();
    state.feedback.push(route.request().postDataJSON());
    if (state.feedbackFails) { state.feedbackFails = false; return json(route, { error: 'Phone unavailable' }, 503); }
    if (feedbackGate) await feedbackGate;
    return json(route, { ok: true });
  });
  await page.route('**/api/indicators/**', async (route) => {
    const req = route.request(), path = new URL(req.url()).pathname, method = req.method();
    const body = req.postData() ? req.postDataJSON() : null;
    if (method !== 'GET') state.indicatorRequests.push({ path, method, body });
    if (path === '/api/indicators/compatibility') return json(route, { engine: 'test', versions: [6] });
    if (path === '/api/indicators/library' && method === 'GET') return json(route, { scripts: state.scripts.map(({ code, ...rest }) => rest) });
    if (path === '/api/indicators/library' && method === 'POST') {
      const script = { id: body.id || `saved-${state.scripts.length}`, name: body.name, code: body.code, builtIn: false };
      state.scripts = [...state.scripts.filter((s) => s.id !== script.id), script]; return json(route, script);
    }
    if (path.startsWith('/api/indicators/library/')) {
      const id = decodeURIComponent(path.split('/').at(-1)), script = state.scripts.find((s) => s.id === id);
      if (method === 'GET') return json(route, script || {}, script ? 200 : 404);
      if (method === 'PUT') { if (script) script.name = body.name; return json(route, script || {}); }
      if (method === 'DELETE') { state.scripts = state.scripts.filter((s) => s.id !== id); return json(route, { ok: true }); }
    }
    if (path === '/api/indicators/chart' && method === 'GET') return json(route, { attached: state.attached, hidden: state.hidden });
    if (path === '/api/indicators/chart' && method === 'POST') {
      const script = state.scripts.find((s) => s.id === body.scriptId);
      const item = { id: `attached-${state.attached.length}`, scriptId: body.scriptId, title: script?.name || body.title,
        symbol: body.symbol, interval: 'shared', visible: true, overlay: true, settings: {}, code: script?.code || body.code };
      state.attached.push(item); return json(route, item);
    }
    if (path === '/api/indicators/run' && method === 'POST') return json(route, { result: { overlay: true }, inputs: [
      { id: 'mode', kind: 'STRING', title: 'Mode', default: 'Slow', options: ['Slow', 'Fast'] },
      { id: 'enabled', kind: 'BOOL', title: 'Enabled', default: 'false', options: [] },
      { id: 'length', kind: 'INT', title: 'Length', default: '10', options: [] },
    ] });
    if (path.startsWith('/api/indicators/chart/')) {
      const parts = path.split('/'), id = decodeURIComponent(parts[4]), item = state.attached.find((i) => i.id === id);
      if (parts[5] === 'hidden' && method === 'PUT') {
        state.hidden = body.hidden ? [...new Set([...state.hidden, id])] : state.hidden.filter((x) => x !== id); return json(route, { ok: true });
      }
      if (method === 'GET') return json(route, item || {}, item ? 200 : 404);
      if (method === 'PUT') {
        if (state.failVisible && Object.hasOwn(body, 'visible')) { state.failVisible = false; return json(route, { error: 'Visibility refused' }, 503); }
        if (item) Object.assign(item, body); return json(route, item || {});
      }
      if (method === 'DELETE') { state.attached = state.attached.filter((i) => i.id !== id); return json(route, { ok: true }); }
    }
    return route.continue();
  });
  const themes = [{ id: 'classic', label: 'Classic', bull: '#22cc77', bear: '#dd4477' },
    { id: 'ocean', label: 'Ocean', bull: '#1188bb', bear: '#ee7755' }];
  await page.route('**/api/markets/*', async (route) => {
    const req = route.request(), path = new URL(req.url()).pathname, method = req.method();
    if (path === '/api/markets/skins' && method === 'GET') return json(route, { active: state.active, background: state.background,
      style: state.style, skins: [{ id: 'slate', label: 'Slate', background: '#101820', bull: '#22cc77', bear: '#dd4477' },
        { id: 'steel', label: 'Steel', background: '#e9eef4', bull: '#22cc77', bear: '#111111' }],
      backgrounds: [{ id: 'default', label: 'Default', color: '' }, { id: 'navy', label: 'Navy', color: '#112244' }] });
    if (path === '/api/markets/candle-themes' && method === 'GET') return json(route, { bull: state.appearance.bodyUp, bear: state.appearance.bodyDown,
      appearance: state.appearance, themes: themes.map((t) => ({ ...t, active: t.id === 'classic' })) });
    if (method === 'PUT' && ['/api/markets/skin', '/api/markets/background', '/api/markets/candles'].includes(path)) {
      const body = req.postDataJSON(); state.styleRequests.push({ path, body });
      if (path.endsWith('/candles') && state.failWick && Object.hasOwn(body, 'showWick')) { state.failWick = false; return json(route, { error: 'Wick refused' }, 503); }
      if (path.endsWith('/skin')) { state.active = body.id; state.style.background = body.id === 'steel' ? '#e9eef4' : '#101820'; }
      if (path.endsWith('/background')) { state.background = body.id || 'custom'; state.style.background = body.color || (body.id === 'navy' ? '#112244' : '#101820'); }
      if (path.endsWith('/candles')) Object.assign(state.appearance, body);
      return json(route, { ok: true });
    }
    return route.continue();
  });
  const base = 'http://127.0.0.1:18086';
  const go = async (route) => { await page.goto(`${base}/bento.html#/${route}`); await page.waitForSelector(`.b-route-view--${route}`); };
  const noOverflow = async () => assert(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth + 1));

  // Feedback: selection keeps keyboard focus, failed send retains the attachment and can retry.
  await go('feedback');
  const feature = page.getByRole('button', { name: 'Feature request', exact: true });
  await feature.focus(); await page.keyboard.press('Enter');
  assert.equal(await feature.getAttribute('aria-pressed'), 'true');
  assert(await feature.evaluate((n) => n === document.activeElement));
  const message = page.getByLabel('Your feedback');
  const send = page.getByRole('button', { name: 'Send to the team', exact: true });
  await message.fill('ab'); assert(await send.isDisabled());
  await message.fill('Please improve the chart');
  await page.locator('.b-feedback-attachment input[type=file]').setInputFiles({ name: 'test.png', mimeType: 'image/png', buffer: PNG });
  await page.getByAltText('Attached screenshot').waitFor();
  await send.click(); await page.getByText('Phone unavailable', { exact: true }).waitFor();
  assert.equal(await message.inputValue(), 'Please improve the chart');
  assert(await page.getByAltText('Attached screenshot').isVisible());
  await send.click(); await page.getByText('Sent to the team', { exact: true }).waitFor();
  assert.equal(state.feedback.length, 2); assert.equal(state.feedback[1].kind, 'feature');
  assert(state.feedback[1].imageDataUrl.startsWith('data:image/jpeg;base64,'));
  assert.equal(await message.inputValue(), ''); assert(await page.getByAltText('Attached screenshot').isHidden());

  // A second draft and replacement screenshot must survive a slow successful send.
  await message.fill('First report');
  const imageInput = page.locator('.b-feedback-attachment input[type=file]');
  await imageInput.setInputFiles({ name: 'first.png', mimeType: 'image/png', buffer: PNG });
  const preview = page.getByAltText('Attached screenshot'); await preview.waitFor();
  const firstImage = await preview.getAttribute('src');
  let releaseFeedback;
  feedbackGate = new Promise((resolve) => { releaseFeedback = resolve; });
  const pendingReport = page.waitForRequest((request) => new URL(request.url()).pathname === '/api/feedback' && request.method() === 'POST');
  await send.click(); await pendingReport;
  await message.fill('A new draft while sending');
  await page.getByRole('button', { name: 'Bug report', exact: true }).click();
  assert(await send.isDisabled(), 'sending cannot be duplicated');
  await page.getByRole('button', { name: 'Remove screenshot', exact: true }).click();
  const otherPng = readFileSync('app/src/main/assets/remote/images/favicon-192.png');
  await imageInput.setInputFiles({ name: 'second.png', mimeType: 'image/png', buffer: otherPng });
  await page.waitForFunction((original) => {
    const preview = document.querySelector('.b-feedback-preview');
    return preview && !preview.hidden && preview.getAttribute('src') !== original;
  }, firstImage);
  releaseFeedback(); feedbackGate = null;
  await page.getByText('Sent to the team', { exact: true }).waitFor();
  assert.equal(state.feedback[2].kind, 'feature');
  assert.equal(state.feedback[2].message, 'First report');
  assert.equal(state.feedback[2].imageDataUrl, firstImage);
  assert.equal(await message.inputValue(), 'A new draft while sending');
  assert(await preview.isVisible()); assert(await send.isEnabled());
  await noOverflow(); console.log('OK - feedback keyboard, validation, screenshot, failed-send retry, in-flight edits and payload');

  // Populated Bento inbox: card/hero/gallery images are relayed, never sent to a foreign host.
  resetInbox(); await go('inbox');
  await page.getByRole('button', { name: 'Open Illustrated update, unread', exact: true }).waitFor();
  await page.waitForFunction(() => document.querySelector('.b-inbox-card__image')?.naturalWidth > 0);
  assert.equal(await page.locator('.b-inbox-card').nth(1).locator('img').count(), 0);
  const bentoFallback = page.locator('.b-inbox-card').nth(3).locator('img');
  assert.match(await bentoFallback.getAttribute('src'), /^\/api\/inbox\/image\/hero_fallback\?/);
  await bentoFallback.scrollIntoViewIfNeeded();
  await page.waitForFunction(() => document.querySelectorAll('.b-inbox-card')[3]?.querySelector('img')?.naturalWidth > 0);
  const first = page.getByRole('button', { name: 'Open Illustrated update, unread', exact: true });
  await first.focus(); await page.keyboard.press('Enter');
  await page.locator('.b-sheet').getByText('Article content', { exact: true }).waitFor();
  await page.waitForFunction(() => document.querySelector('.b-sheet .b-article-image img')?.naturalWidth > 0);
  assert.deepEqual(state.receipts.find((r) => r.kind === 'read').body, { ids: [101] });
  assert.equal(await page.locator('.b-sheet .b-article-image img').count(), 2, 'foreign article image dropped');
  const imageLink = page.locator('.b-sheet .b-article-image a');
  await imageLink.evaluate((node) => node.addEventListener('click', (event) => event.preventDefault(), { once: true }));
  let clickedReceipt = page.waitForResponse((response) => new URL(response.url()).pathname === '/api/inbox/clicked');
  await imageLink.click(); await clickedReceipt;
  clickedReceipt = page.waitForResponse((response) => new URL(response.url()).pathname === '/api/inbox/clicked');
  await page.locator('.b-sheet').getByRole('button', { name: 'Read the guide', exact: true }).click();
  await clickedReceipt;
  await page.waitForFunction(() => window.__opened?.[0] === 'https://example.com/guide');
  assert.equal(state.receipts.filter((r) => r.kind === 'clicked' && r.body.id === 101).length, 2);
  assert(state.receipts.every((r) => r.authorization === 'Bearer paired-test-token'));
  await page.keyboard.press('Escape');
  await page.waitForSelector('.b-sheet', { state: 'hidden' });
  assert(await page.getByRole('button', { name: 'Open Illustrated update', exact: true }).evaluate((n) => n === document.activeElement));
  const legacy = page.getByRole('button', { name: 'Open Legacy notice, unread', exact: true });
  await legacy.click(); await page.locator('.b-sheet').getByText('A plain older message', { exact: true }).waitFor();
  await page.locator('.b-sheet').getByRole('button', { name: 'Open link', exact: true }).click();
  await page.waitForFunction(() => window.__opened?.[0] === 'https://example.com/status');
  await page.keyboard.press('Escape');
  assert(state.receipts.some((r) => r.kind === 'clicked' && r.body.id === 103));
  assert(state.imagePaths.every((request) => request.token === 'paired-test-token' && !request.path.includes('evil')));
  assert.deepEqual(external, []); assert(!(await page.locator('.b-inbox-page').innerText()).includes('Invalid Date'));
  await page.getByRole('button', { name: 'Clear all', exact: true }).click();
  await page.getByText('Messages from the Yildirim team show up here.', { exact: true }).waitFor();
  await noOverflow(); console.log('OK - Bento inbox read-on-open, article/legacy actions, queued click receipts and trusted image relay');

  // Classic inbox exercises the very same security and receipt path.
  resetInbox(); await page.goto(`${base}/#/inbox`); await page.locator('.inbox-card').first().waitFor();
  await page.waitForFunction(() => document.querySelector('.inbox-card__image')?.naturalWidth > 0);
  assert.equal(await page.locator('.inbox-card').nth(1).locator('img').count(), 0);
  const classicFallback = page.locator('.inbox-card').nth(3).locator('img');
  assert.match(await classicFallback.getAttribute('src'), /^\/api\/inbox\/image\/hero_fallback\?/);
  await classicFallback.scrollIntoViewIfNeeded();
  await page.waitForFunction(() => document.querySelectorAll('.inbox-card')[3]?.querySelector('img')?.naturalWidth > 0);
  const classicCard = page.locator('.inbox-card').first(); await classicCard.focus(); await page.keyboard.press('Enter');
  await page.locator('.modal .article__paragraph').filter({ hasText: 'Article content' }).waitFor();
  await page.waitForFunction(() => document.querySelector('.modal .article__hero img')?.naturalWidth > 0);
  assert.deepEqual(state.receipts.find((r) => r.kind === 'read').body, { ids: [101] });
  const classicImageLink = page.locator('.modal .article__figure a');
  await classicImageLink.evaluate((node) => node.addEventListener('click', (event) => event.preventDefault(), { once: true }));
  clickedReceipt = page.waitForResponse((response) => new URL(response.url()).pathname === '/api/inbox/clicked');
  await classicImageLink.click(); await clickedReceipt;
  const link = page.locator('.article__linkcard');
  await link.evaluate((node) => node.addEventListener('click', (event) => event.preventDefault(), { once: true }));
  clickedReceipt = page.waitForResponse((response) => new URL(response.url()).pathname === '/api/inbox/clicked');
  await link.click(); await clickedReceipt;
  assert.equal(state.receipts.filter((r) => r.kind === 'clicked' && r.body.id === 101).length, 2);
  assert(state.receipts.every((r) => r.authorization === 'Bearer paired-test-token'));
  await page.keyboard.press('Escape');
  assert(await page.locator('.inbox-card').first().evaluate((n) => n === document.activeElement));
  assert.deepEqual(external, []); console.log('OK - Classic inbox keyboard, read receipt, clickable link receipt and relay images');

  // Indicator operations use the phone's actual contract and active timeframe, not the attachment's shared marker.
  await go('indicators');
  const card = page.locator('.b-region--attachments .b-indicator-card').first(); await card.waitFor();
  let toggle = card.getByRole('switch', { name: 'Show Trend sample' });
  await toggle.click(); await page.waitForFunction(() => document.querySelector('.b-indicator-card .b-toggle')?.getAttribute('aria-checked') === 'false');
  assert.deepEqual(state.indicatorRequests.find((r) => r.path === '/api/indicators/chart/study' && r.method === 'PUT').body, { visible: false });
  state.failVisible = true; toggle = page.locator('.b-region--attachments .b-indicator-card').first().getByRole('switch');
  await toggle.click(); await page.getByText('Visibility refused', { exact: true }).waitFor();
  await page.waitForFunction(() => document.querySelector('.b-indicator-card .b-toggle')?.getAttribute('aria-checked') === 'false');
  await page.locator('.b-region--attachments .b-indicator-card').first().getByRole('button', { name: 'Settings', exact: true }).click();
  const sheet = page.locator('.b-sheet-layer:not([hidden]) .b-sheet');
  await page.waitForFunction(() => document.activeElement?.closest('.b-sheet-layer:not([hidden])'));
  const fast = sheet.getByRole('button', { name: 'Fast', exact: true });
  assert.equal(await sheet.getByRole('button', { name: 'Slow', exact: true }).getAttribute('aria-pressed'), 'true');
  assert.equal(await sheet.getByRole('switch', { name: 'Enabled' }).getAttribute('aria-checked'), 'true');
  assert.equal(await sheet.getByLabel('Length').inputValue(), '14');
  await fast.focus(); await page.keyboard.press('Enter');
  assert.equal(await fast.getAttribute('aria-pressed'), 'true');
  assert(await fast.evaluate((node) => node === document.activeElement), 'option focus survives repaint');
  await sheet.getByRole('switch', { name: 'Enabled' }).click();
  await sheet.getByLabel('Length').fill('21');
  await sheet.getByRole('button', { name: 'Save settings', exact: true }).click();
  await sheet.waitFor({ state: 'hidden' });
  const savedSettings = state.indicatorRequests.find((r) => r.path === '/api/indicators/chart/study' && r.body?.settings);
  assert.deepEqual(savedSettings.body.settings, { mode: 'Fast', enabled: 'false', length: '21', legacy: 'kept' });
  assert(state.indicatorRequests.filter((r) => r.path === '/api/indicators/run').every((r) => r.body.interval === '5' && r.body.paneIndex === 0));
  await page.locator('.b-region--attachments .b-indicator-card').first().getByRole('button', { name: 'Settings', exact: true }).click();
  assert.equal(await sheet.getByRole('button', { name: 'Fast', exact: true }).getAttribute('aria-pressed'), 'true');
  assert.equal(await sheet.getByRole('switch', { name: 'Enabled' }).getAttribute('aria-checked'), 'false');
  assert.equal(await sheet.getByLabel('Length').inputValue(), '21');
  assert.equal(await sheet.getByLabel('legacy').inputValue(), 'kept');
  await sheet.getByRole('button', { name: 'Hide on this chart', exact: true }).click(); await sheet.waitFor({ state: 'hidden' });
  const hide = state.indicatorRequests.find((r) => r.path.endsWith('/study/hidden'));
  assert.deepEqual(hide.body, { symbol: 'XAUUSD', interval: '5', hidden: true });
  // Resume the globally paused switch so per-chart hiding is represented separately.
  await page.locator('.b-region--attachments .b-indicator-card').first().getByRole('switch').click();
  await page.getByText('Hidden on chart', { exact: true }).waitFor();
  await page.locator('.b-region--attachments .b-indicator-card').first().getByRole('button', { name: 'Settings', exact: true }).click();
  await sheet.getByRole('button', { name: 'Show on this chart', exact: true }).click(); await sheet.waitFor({ state: 'hidden' });
  const chartTab = page.getByRole('tab', { name: /^On chart/ }); await chartTab.focus(); await page.keyboard.press('ArrowRight');
  const libTab = page.getByRole('tab', { name: /^Library/ });
  assert.equal(await libTab.getAttribute('aria-selected'), 'true'); assert(await libTab.evaluate((n) => n === document.activeElement));
  await page.getByLabel('Search indicators').fill('custom');
  assert.equal(await page.locator('.b-region--library .b-indicator-card').count(), 1);
  await page.locator('.b-region--library .b-indicator-card').getByRole('button', { name: 'Attach', exact: true }).click();
  await page.getByRole('tab', { name: /^On chart/ }).waitFor();
  assert(state.indicatorRequests.some((r) => r.path === '/api/indicators/chart' && r.body?.scriptId === 'custom' && r.body.interval === '5'));
  await page.getByRole('tab', { name: 'Add', exact: true }).click();
  await page.getByLabel('Study title').fill('Imported study');
  await page.locator('.b-indicator-add-form input[type=file]').setInputFiles({ name: 'sample.pine', mimeType: 'text/plain', buffer: Buffer.from('indicator("Imported")\nplot(close)') });
  await page.waitForFunction(() => document.querySelector('[aria-label="Pine source"]')?.value.includes('Imported'));
  await page.getByRole('button', { name: 'Attach to chart', exact: true }).click();
  await page.getByText('Imported study', { exact: true }).first().waitFor();
  assert(state.indicatorRequests.some((r) => r.path === '/api/indicators/library' && r.body.name === 'Imported study'));
  await page.locator('.b-indicator-card').filter({ hasText: 'Imported study' }).getByRole('button', { name: 'Detach Imported study' }).click();
  await page.waitForFunction(() => !document.querySelector('.b-indicator-card')?.textContent.includes('Imported study'));
  await noOverflow(); console.log('OK - indicator visibility failure, inputs, shared-scope hiding, search, attach, import and detach');

  // Chart style uses live bars, real API mutations and reverts a failed switch.
  await go('chart-style');
  assert(await page.locator('.b-style-preview svg rect').count() > 0);
  await page.getByRole('button', { name: 'Steel', exact: true }).click();
  await page.waitForFunction(() => document.querySelector('[aria-label="Steel"]')?.getAttribute('aria-pressed') === 'true');
  assert(state.styleRequests.some((r) => r.path.endsWith('/skin') && r.body.id === 'steel'));
  await page.getByRole('button', { name: 'Navy', exact: true }).click();
  await page.waitForFunction(() => document.querySelector('[aria-label="Navy"]')?.getAttribute('aria-pressed') === 'true');
  await page.getByLabel('Custom hex').fill('#223344'); await page.getByRole('button', { name: 'Apply colour', exact: true }).click();
  await page.waitForFunction(() => document.querySelector('.b-style-preview')?.style.background === 'rgb(34, 51, 68)');
  const surfaceTab = page.getByRole('tab', { name: 'Surface', exact: true }); await surfaceTab.focus(); await page.keyboard.press('ArrowRight');
  const candlesTab = page.getByRole('tab', { name: 'Candles', exact: true });
  assert.equal(await candlesTab.getAttribute('aria-selected'), 'true'); assert(await candlesTab.evaluate((n) => n === document.activeElement));
  state.failWick = true; await page.getByRole('switch', { name: 'Wick', exact: true }).click();
  await page.getByText('Wick refused', { exact: true }).waitFor();
  await page.waitForFunction(() => document.querySelector('[aria-label="Wick"]')?.getAttribute('aria-checked') === 'true');
  await page.getByRole('switch', { name: 'Wick', exact: true }).click();
  await page.waitForFunction(() => document.querySelector('[aria-label="Wick"]')?.getAttribute('aria-checked') === 'false');
  assert(state.styleRequests.filter((r) => r.body.showWick === false).length === 2);
  await page.getByRole('button', { name: 'Ocean', exact: true }).click();
  assert(state.styleRequests.some((r) => r.body.theme === 'ocean'));
  await page.evaluate(async () => (await import('/js/bus.js')).emit('chart.update', {
    symbol: 'TEST', interval: '1', candles: [{ o: 90, h: 99, l: 80, c: 95 }],
  }));
  await page.locator('.b-style-preview__axis').getByText('99.00', { exact: true }).waitFor();
  await noOverflow(); console.log('OK - chart-style skin/background/candle mutations, failure recovery, live preview and keyboard tabs');

  // Shared timeframe picker: stable favorite focus, persisted localStorage and real open payload.
  await go('markets'); await page.locator('.b-market-picker[data-symbol="XAUUSD"]').waitFor();
  for (const width of [320, 390, 1440]) {
    await page.setViewportSize({ width, height: 900 });
    await page.getByRole('button', { name: 'Select candle interval', exact: true }).click();
    const list = page.locator('.chart-interval-list'); await list.waitFor();
    await page.waitForFunction(() => document.activeElement?.closest('.b-chart-sheet'));
    assert.deepEqual(await list.locator('.chart-interval-family__label').allTextContents(), ['SECONDS', 'MINUTES', 'HOURS', 'DAYS']);
    const star = list.getByRole('button', { name: /45M (to|from) favourites/ });
    const before = await star.getAttribute('aria-pressed'); await star.focus(); await page.keyboard.press('Space');
    assert.equal(await star.getAttribute('aria-pressed'), before === 'true' ? 'false' : 'true');
    assert(await star.evaluate((n) => n === document.activeElement), 'favorite must retain keyboard focus');
    assert.equal((await page.evaluate(() => JSON.parse(localStorage.getItem('yildirim.chart.starredIntervals')))).includes('45M'), before !== 'true');
    await noOverflow(); await page.keyboard.press('Escape');
  }
  await page.getByRole('button', { name: 'Select candle interval', exact: true }).click();
  const currentStar = page.locator('.chart-interval-list').getByRole('button', { name: /45M (to|from) favourites/ });
  assert.equal(await currentStar.getAttribute('aria-pressed'), 'true');
  const select = page.waitForRequest((r) => new URL(r.url()).pathname === '/api/markets/chart/open' && r.method() === 'POST');
  await page.locator('.chart-interval-item__pick').filter({ hasText: /^15M$/ }).click();
  assert.equal((await select).postDataJSON().interval, '15');
  assert.deepEqual(errors, []); assert.deepEqual(external, []);
  console.log('OK - grouped timeframe layout at three widths, favorite persistence/focus and actual interval payload');
}
main().catch(async (error) => {
  console.error(error); if (page) await page.screenshot({ path: '/tmp/bento-system-failure.png', fullPage: true }).catch(() => {}); process.exitCode = 1;
}).finally(async () => { await browser?.close(); server?.kill(); });
