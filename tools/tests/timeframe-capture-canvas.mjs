/**
 * ALSO CAPTURE, drawn for real: the same flow as timeframe-capture.mjs, but the
 * chart's canvas is backed by a real rasteriser (@napi-rs/canvas), so
 * `toImageDataUrl()` returns an actual PNG instead of a stub. The filed 15M
 * capture is decoded and inspected: 1280x720, candles present, and the chart's
 * tools (gold trend/box, blue position) actually drawn into it.
 *
 * Needs the preview server and two local packages:
 *   PORT=8080 node tools/preview-dashboard.mjs &
 *   npm install --no-save --package-lock=false jsdom @napi-rs/canvas
 *   node --experimental-default-type=module tools/tests/timeframe-capture-canvas.mjs
 */
import assert from 'node:assert/strict';
import { JSDOM } from 'jsdom';
import { GlobalFonts, Image as CanvasImage, createCanvas } from '@napi-rs/canvas';

const BASE = 'http://127.0.0.1:8080';
const html = await (await fetch(`${BASE}/`)).text();
const dom = new JSDOM(html, { url: BASE, pretendToBeVisual: true, runScripts: 'outside-only' });
const { window } = dom;

for (const key of ['window', 'document', 'navigator', 'localStorage', 'HTMLElement', 'Element', 'Node', 'getComputedStyle',
  'requestAnimationFrame', 'cancelAnimationFrame', 'Event', 'CustomEvent', 'MouseEvent', 'PointerEvent', 'DOMRect', 'Blob']) {
  Object.defineProperty(globalThis, key, { value: window[key], configurable: true, writable: true });
}
// jsdom ships no fontconfig; point the rasteriser at the repo box's DejaVu.
for (const [file, family] of [
  ['/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf', 'DejaVu Sans'],
  ['/usr/share/fonts/truetype/dejavu/DejaVuSansMono.ttf', 'DejaVu Sans Mono'],
]) {
  try { GlobalFonts.registerFromPath(file, family); } catch { /* the browser test covers real fonts */ }
}
globalThis.ResizeObserver = class { observe() {} unobserve() {} disconnect() {} };
globalThis.IntersectionObserver = class { observe() {} unobserve() {} disconnect() {} };
window.ResizeObserver = globalThis.ResizeObserver;
window.IntersectionObserver = globalThis.IntersectionObserver;
window.requestAnimationFrame = (cb) => setTimeout(() => cb(Date.now()), 16);
window.cancelAnimationFrame = (id) => clearTimeout(id);

const size = { width: 1000, height: 560 };
Object.defineProperties(window.HTMLElement.prototype, {
  clientWidth: { get() { return this.classList?.contains('chart') ? size.width : (parseFloat(this.style?.width) || 600); }, configurable: true },
  clientHeight: { get() { return this.classList?.contains('chart') ? size.height : (parseFloat(this.style?.height) || 400); }, configurable: true },
  offsetWidth: { get() { return 180; }, configurable: true },
  offsetHeight: { get() { return 32; }, configurable: true },
});
window.HTMLElement.prototype.getBoundingClientRect = function rect() {
  const width = this.clientWidth || 600; const height = this.clientHeight || 400;
  return { x: 0, y: 0, left: 0, top: 0, right: width, bottom: height, width, height, toJSON() { return this; } };
};
// Back every <canvas> element with a real @napi-rs/canvas surface. The chart
// sets canvas.width/height directly, so those mirror onto the raster and the
// element keeps its own 2D context.
{
  const backing = new WeakMap();
  const ensure = (element) => {
    let canvas = backing.get(element);
    if (!canvas) {
      canvas = createCanvas(300, 150);
      backing.set(element, canvas);
    }
    return canvas;
  };
  const proto = window.HTMLCanvasElement.prototype;
  proto.getContext = function getContext(type, attrs) { return ensure(this).getContext(type, attrs); };
  proto.toDataURL = function toDataURL(type) { return ensure(this).toDataURL(type || 'image/png'); };
  Object.defineProperties(proto, {
    width: { get() { return backing.get(this)?.width ?? 300; }, set(value) { ensure(this).width = value; }, configurable: true },
    height: { get() { return backing.get(this)?.height ?? 150; }, set(value) { ensure(this).height = value; }, configurable: true },
  });
}

window.localStorage.setItem('yildirim.token', 'preview');
const nodeFetch = globalThis.fetch;
const posted = [];
const requested = [];
globalThis.fetch = async (input, init) => {
  const url = typeof input === 'string' ? (input.startsWith('http') ? input : BASE + input) : input;
  if (/\/api\/markets\/candles\?/.test(String(url))) requested.push(String(url));
  if (init?.body && /\/api\/journal\/trades$/.test(String(url))) {
    try { posted.push(JSON.parse(init.body)); } catch { posted.push(init.body); }
  }
  return nodeFetch(url, init);
};
globalThis.WebSocket = class { constructor() { this.readyState = 0; } addEventListener() {} send() {} close() {} };

const wait = (ms = 60) => new Promise((resolve) => setTimeout(resolve, ms));

// The preview anchors its sample tools to the newest bar, so they sit inside the
// visible window. Nothing is written: the capture must carry whatever the chart
// is actually showing.
const live = await (await nodeFetch(`${BASE}/api/markets/chart?symbol=XAUUSD&interval=5`)).json();
const visibleDrawings = Array.isArray(live.drawings) ? live.drawings : [];
const toolIds = visibleDrawings.map((d) => d.id);
console.log('  tools on the chart:', toolIds.join(' ') || '(none)');
assert(visibleDrawings.some((d) => d.color === '#f0b90b'), 'a gold tool is on the chart');
assert(visibleDrawings.some((d) => d.color === '#4aa3ff'), 'a blue position tool is on the chart');

const bus = await import('../../app/src/main/assets/remote/js/bus.js');
const marketsView = (await import('../../app/src/main/assets/remote/js/views/markets.js')).default;
const root = window.document.createElement('div');
window.document.body.append(root);
const cleanup = await marketsView({ bus, session: {}, socket: {}, features: [], status: null }, root, {});

async function until(check, label, timeout = 8000) {
  const started = Date.now();
  while (Date.now() - started < timeout) {
    if (check()) return;
    await wait(80);
  }
  throw new Error(`timed out waiting for ${label}`);
}
const all = (selector) => [...root.querySelectorAll(selector)];
const docAll = (selector) => [...window.document.querySelectorAll(selector)];

await until(() => all('button').some((b) => b.getAttribute('aria-label') === 'Send to journal'), 'the Send to journal button');
all('button').find((b) => b.getAttribute('aria-label') === 'Send to journal').click();
await wait(200);
const dialog = docAll('.modal').pop();
assert(dialog, 'the Send to journal dialog opens');

// The ALSO CAPTURE section exists and offers every timeframe but the one on screen.
const label = [...dialog.querySelectorAll('.field__label')].find((n) => /ALSO CAPTURE/.test(n.textContent));
assert(label, 'the ALSO CAPTURE section renders');
const tfRow = label.parentElement.querySelector('.row--wrap:not(.send-journal__strategies)');
assert(tfRow, 'its chip row renders');
const chipTexts = [...tfRow.querySelectorAll('.chip')].map((c) => c.textContent);
console.log('  offered:', chipTexts.join(' '));
assert(chipTexts.includes('15M') && chipTexts.includes('30M') && chipTexts.includes('1H'), 'timeframe chips are offered');

// Pick 15M and 30M.
for (const want of ['15M', '30M']) {
  const chip = [...tfRow.querySelectorAll('.chip')].find((c) => c.textContent === want);
  chip.click();
  await wait(40);
}
const active = [...tfRow.querySelectorAll('.chip--active')].map((c) => c.textContent);
assert.deepEqual(active.sort(), ['15M', '30M'], 'both timeframes are picked');

const pin = docAll('.modal button').find((b) => b.textContent.trim() === 'Pin to journal');
assert(pin, 'the dialog has a save button');
pin.click();
await until(() => posted.length > 0, 'the journal POST', 12000);

const entry = posted[0];
assert(entry, 'an entry was posted');
console.log('  requested candles:', requested.join(' | '));
const got15 = requested.some((u) => /[?&]interval=15(&|$)/.test(u));
const got30 = requested.some((u) => /[?&]interval=30(&|$)/.test(u));
assert(got15 && got30, 'both timeframe candle feeds were requested at send time');
assert(entry.images.length === 3, `snapshot + 2 timeframe captures (${entry.images.length})`);
const captions = entry.images.map((img) => img.caption);
console.log('  image captions:', JSON.stringify(captions));
assert(captions[0] === '5M' || captions[0] !== '', 'the snapshot stays slot 0');
assert(captions.includes('15M') && captions.includes('30M'), 'each picked timeframe files with its label as caption');
assert(entry.images.every((img) => String(img.src).startsWith('data:image/png')), 'all images are PNGs');
assert.equal(entry.images[0].slot, 0, 'snapshot keeps slot 0');
assert.deepEqual(entry.images.map((i) => i.slot), [0, 1, 2], 'slots are dense');
// ---- The filed PNGs are real renders, not stubs.
function decodePixels(dataUrl, expectedHeight = 720) {
  const image = new CanvasImage();
  image.src = Buffer.from(dataUrl.split(',')[1], 'base64');
  assert.equal(image.width, 1280, 'the offscreen capture is 1280px wide');
  assert.equal(image.height, expectedHeight, 'the offscreen capture preserves the source aspect ratio');
  const surface = createCanvas(image.width, image.height);
  const surfaceCtx = surface.getContext('2d');
  surfaceCtx.drawImage(image, 0, 0);
  return surfaceCtx.getImageData(0, 0, image.width, image.height).data;
}
function countNear(pixels, [r, g, b], tolerance) {
  let hits = 0;
  for (let i = 0; i < pixels.length; i += 4) {
    if (Math.abs(pixels[i] - r) <= tolerance
      && Math.abs(pixels[i + 1] - g) <= tolerance
      && Math.abs(pixels[i + 2] - b) <= tolerance) hits += 1;
  }
  return hits;
}
// A replay may have revealed only one day's OHLC. Test the real PNG, not
// merely that toDataURL returned a non-empty waiting-for-candles watermark.
const { renderTimeframeImage } = await import('../../app/src/main/assets/remote/js/timeframe-capture.js');
const day = Date.UTC(2025, 0, 6, 5), hour = 3_600_000;
const daily = { symbol: 'XAUUSD', interval: '1D', precision: 2,
  candles: [{ t: day, o: 100, h: 106, l: 98, c: 105 }],
  drawings: [{ ...visibleDrawings.find(d => d.tool === 'long'), t1: day + hour, t2: day + 19 * hour,
    p1: 101, p2: 105, stopPrice: 99 }] };
for (const replay of [false, true]) {
  const png = await renderTimeframeImage({ ...daily, replay });
  assert(png, 'an intraday position inside the last daily candle is in range');
  const raster = decodePixels(png);
  assert(countNear(raster, [10, 179, 18], 26) > 100, 'the single daily candle is painted');
  assert(countNear(raster, [74, 163, 255], 26) > 10, 'the intraday position is retained');
}
assert.equal(await renderTimeframeImage({ ...daily, candles: [] }), null);
assert.equal(await renderTimeframeImage({ ...daily, drawings: [{ ...daily.drawings[0], t1: day + 24 * hour, t2: day + 25 * hour }] }), null,
  'the next day is not covered by the last live candle');
const timeframeImage = entry.images.find((img) => img.caption === '15M');
assert(timeframeImage.src.length > 15000, `the 15M PNG is a real render (${timeframeImage.src.length} base64 chars)`);
assert(entry.images[0].src.length > 15000, 'the snapshot PNG is a real render too');
const pixels = decodePixels(timeframeImage.src, Math.round(1280 * size.height / size.width));
const gold = countNear(pixels, [240, 185, 11], 26);
const blue = countNear(pixels, [74, 163, 255], 26);
const candles = countNear(pixels, [10, 179, 18], 26) + countNear(pixels, [227, 79, 87], 26);
console.log(`  15M PNG at chart aspect · gold tools: ${gold} px · blue position: ${blue} px · candles: ${candles} px`);
assert(candles > 500, 'the 15M candles rendered');
assert(gold > 150, `the gold trend/box tools drew into the capture (${gold} px)`);
assert(blue > 40, `the blue position tool drew into the capture (${blue} px)`);
console.log('OK — ALSO CAPTURE drawn for real: the automatic 15M PNG keeps the source aspect with candles and the chart tools in it');
await cleanup?.();
process.exit(0);
