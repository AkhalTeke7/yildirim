/** Classic header uses the original Android launcher artwork, not Bento's badge.
 * npm install --no-save --package-lock=false playwright-core @sparticuz/chromium
 * node tools/tests/classic-launcher-brand-browser.cjs
 * Set CLASSIC_PREVIEW_URL to reuse a sample server, or CLASSIC_BRAND_SCREENSHOTS
 * to save header captures. These APIs are fixtures, not a paired phone.
 */
const assert = require('node:assert/strict');
const { spawn } = require('node:child_process');
const { mkdir } = require('node:fs/promises');
const { chromium } = require('playwright-core');
let server, browser;

async function main() {
  const base = process.env.CLASSIC_PREVIEW_URL || 'http://127.0.0.1:18091';
  if (!process.env.CLASSIC_PREVIEW_URL) {
    server = spawn(process.execPath, ['tools/preview-dashboard.mjs'], {
      env: { ...process.env, PORT: '18091' }, stdio: ['ignore', 'pipe', 'inherit'],
    });
    await new Promise((resolve, reject) => {
      const timer = setTimeout(() => reject(Error('preview startup timed out')), 15000);
      server.stdout.on('data', (chunk) => { if (String(chunk).includes('serving ')) { clearTimeout(timer); resolve(); } });
      server.once('error', reject);
      server.once('exit', (code) => { clearTimeout(timer); reject(Error(`preview exited ${code}`)); });
    });
  }
  const binary = (await import('@sparticuz/chromium')).default;
  browser = await chromium.launch({ executablePath: await binary.executablePath(), args: binary.args, headless: true });
  const page = await browser.newPage({ viewport: { width: 1440, height: 900 }, reducedMotion: 'reduce' });
  const errors = [];
  page.on('pageerror', (error) => errors.push(error.message));
  await page.goto(`${base}/#/alerts`);
  const logo = page.locator('.topbar .brand__logo');
  const image = logo.getByRole('img', { name: 'Yildirim', exact: true });
  await image.waitFor();
  await image.evaluate((node) => node.decode());

  // The source must be a real, transparent bolt with both black and rust ink;
  // check-brand-assets.py independently compares its bytes to the launcher.
  const art = await image.evaluate((node) => {
    const canvas = document.createElement('canvas');
    canvas.width = canvas.height = 128;
    const ctx = canvas.getContext('2d');
    ctx.drawImage(node, 0, 0, 128, 128);
    const pixels = ctx.getImageData(0, 0, 128, 128).data;
    let dark = 0, rust = 0;
    for (let i = 0; i < pixels.length; i += 4) {
      const [r, g, b, a] = pixels.slice(i, i + 4);
      if (a > 200 && r < 55 && g < 55 && b < 55) dark++;
      if (a > 200 && r > 70 && r > g * 1.6 && r > b * 1.6) rust++;
    }
    return { src: new URL(node.currentSrc).pathname, width: node.naturalWidth, height: node.naturalHeight,
      transparentCorner: pixels[3] === 0, dark, rust };
  });
  assert.deepEqual([art.src, art.width, art.height], ['/images/launcher-mark.png', 1024, 1024]);
  assert(art.transparentCorner && art.dark > 100 && art.rust > 20, `expected the original black/rust bolt: ${JSON.stringify(art)}`);

  // Keep the white tile, its image, and the menu/name separate in both text
  // directions at phone and desktop widths; the surrounding Classic layout is
  // outside the scope of this check.
  const intersects = (a, b) => a.left < b.right - 0.5 && a.right > b.left + 0.5 &&
    a.top < b.bottom - 0.5 && a.bottom > b.top + 0.5;
  for (const width of [320, 360, 390, 600, 720, 768, 1024, 1440]) {
    await page.setViewportSize({ width, height: 900 });
    for (const dir of ['ltr', 'rtl']) {
      await page.evaluate((direction) => { document.documentElement.dir = direction; }, dir);
      const box = await logo.evaluate((node) => {
        const rect = (element) => {
          const r = element.getBoundingClientRect();
          return { left: r.left, right: r.right, top: r.top, bottom: r.bottom, width: r.width, height: r.height };
        };
        return { icon: rect(node), menu: rect(document.querySelector('.topbar__menu')),
          name: rect(document.querySelector('.brand__name')) };
      });
      assert.equal(box.icon.width, 36);
      assert.equal(box.icon.height, 36);
      assert(box.icon.left >= 0 && box.icon.right <= width, `${dir} ${width}: logo remains visible`);
      assert(!intersects(box.icon, box.menu) && !intersects(box.icon, box.name), `${dir} ${width}: logo does not overlap the header`);
    }
  }
  await page.evaluate(() => { document.documentElement.dir = 'ltr'; });
  for (const theme of ['night', 'day', 'dawn', 'navy', 'custom']) {
    await page.evaluate((value) => { document.documentElement.dataset.theme = value; }, theme);
    const styles = await logo.evaluate((node) => {
      const container = getComputedStyle(node), art = getComputedStyle(node.firstElementChild);
      return { bg: container.backgroundColor, overflow: container.overflow, radius: container.borderRadius,
        filter: art.filter, opacity: art.opacity, transform: art.transform };
    });
    assert.equal(styles.bg, 'rgb(255, 255, 255)', `${theme}: launcher remains white`);
    assert.equal(styles.overflow, 'hidden');
    assert.equal(styles.radius, '10px');
    assert.equal(styles.filter, 'none');
    assert.equal(styles.opacity, '1');
    assert.match(styles.transform, /^matrix\(1\.1666/, `${theme}: the adaptive viewport ratio is preserved`);
  }
  await page.setViewportSize({ width: 390, height: 900 });
  if (process.env.CLASSIC_BRAND_SCREENSHOTS) {
    await mkdir(process.env.CLASSIC_BRAND_SCREENSHOTS, { recursive: true });
    await page.locator('.topbar').screenshot({ path: `${process.env.CLASSIC_BRAND_SCREENSHOTS}/classic-header.png` });
  }
  const menu = page.getByRole('button', { name: 'Open the menu' });
  await menu.click();
  assert.equal(await page.locator('.topbar__menu').getAttribute('aria-expanded'), 'true');
  await page.locator('.topbar__menu').click();
  assert.equal(await page.locator('.topbar__menu').getAttribute('aria-expanded'), 'false');

  // This request concerns Classic only: Bento keeps its own vector badge.
  await page.goto(`${base}/bento.html#/alerts`);
  await page.locator('.b-brand svg.b-app-icon').waitFor({ state: 'attached' });
  assert.equal(await page.locator('.b-app img[src*="launcher-mark.png"]').count(), 0);
  assert.deepEqual(errors, []);
  console.log('OK — Classic launcher artwork, accessibility, themes and responsive header; Bento badge retained');
}
main().catch((error) => { console.error(error); process.exitCode = 1; })
  .finally(async () => { await browser?.close(); server?.kill('SIGTERM'); });
