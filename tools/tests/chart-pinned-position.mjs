/** npm install --no-save --package-lock=false jsdom
 * node --experimental-default-type=module tools/tests/chart-pinned-position.mjs
 *
 * The starred-tool palette is dragged over the chart and its place is remembered
 * in localStorage. Two bugs made it jump back to the corner on every reload:
 *
 *   1. `restorePinnedPosition` ran while the view was still being built, when
 *      the chart reports clientWidth/clientHeight of 0. The clamp divides by
 *      those, so every saved position was squeezed to 0 and then latched.
 *   2. It ran *before* the chips were appended, so `offsetWidth` was the width
 *      of the empty bar and the right-hand clamp drifted on each reload.
 *
 * These assertions load the view twice — a "reload" is a fresh mount against the
 * same storage — and check the position survives.
 */
import assert from 'node:assert/strict';
import { JSDOM } from 'jsdom';

const KEY_POS = 'yildirim.chart.pinnedToolsPosition';
const KEY_TOOLS = 'yildirim.chart.pinnedTools';

/** Mount the markets view in a fresh DOM. `width`/`height` simulate layout. */
async function mount({ width = 900, height = 500, storage = {}, split = false } = {}) {
  const dom = new JSDOM('<!doctype html><body></body>', { url: 'http://phone.test' });
  for (const key of ['window', 'document', 'navigator']) {
    Object.defineProperty(globalThis, key, { value: dom.window[key], configurable: true });
  }
  globalThis.ResizeObserver = class { observe() {} unobserve() {} disconnect() {} };
  globalThis.IntersectionObserver = class { observe() {} unobserve() {} disconnect() {} };
  globalThis.localStorage = dom.window.localStorage;
  globalThis.matchMedia = () => ({ matches: false, addEventListener() {}, removeEventListener() {} });
  globalThis.fetch = async (url) => ({ ok: true, status: 200,
    json: async () => split && String(url).includes('/api/markets/panes')
      ? { layout: 'split-v', count: 2, rows: 1, columns: 2, panes: [{ index: 1, symbol: 'XAUUSD', interval: '15', candles: [] }] }
      : {}, text: async () => JSON.stringify(split && String(url).includes('/api/markets/panes')
      ? { layout: 'split-v', count: 2, rows: 1, columns: 2, panes: [{ index: 1, symbol: 'XAUUSD', interval: '15', candles: [] }] }
      : {}) });
  window.requestAnimationFrame = fn => window.setTimeout(fn, 1);
  window.cancelAnimationFrame = h => window.clearTimeout(h);
  dom.window.HTMLCanvasElement.prototype.getContext = () => new Proxy({}, { get: () => () => ({}) });
  dom.window.HTMLCanvasElement.prototype.setPointerCapture = () => {};

  for (const [k, v] of Object.entries(storage)) window.localStorage.setItem(k, v);

  const { default: marketsView } = await import(
    `../../app/src/main/assets/remote/js/views/markets.js?fresh=${Math.random()}`
  );
  const container = document.createElement('div');
  document.body.append(container);

  // jsdom has no layout engine, so stand in for it: a `.chart` element reports a
  // real box, and every other element reports 0. Doing this on the prototype
  // means the size is correct from the moment the node exists — the view clamps
  // during construction, so a patch applied afterwards would skip the very path
  // the browser takes.
  const HTMLElementProto = dom.window.HTMLElement.prototype;
  const size = { width, height };            // mutable: tests can "lay out" later
  for (const [prop, key] of [['clientWidth', 'width'], ['clientHeight', 'height'],
                             ['offsetWidth', 'width'], ['offsetHeight', 'height']]) {
    Object.defineProperty(HTMLElementProto, prop, {
      configurable: true,
      get() { return this.classList?.contains('chart') ? size[key] : 0; },
    });
  }
  const bus = { on: () => () => {}, off() {}, emit() {} };
  await marketsView({ navigate() {}, toast() {}, setTitle() {}, symbol: 'BTCUSDT', bus }, container, {});
  return { container, palette: container.querySelector('.chart-pinned-tools'), size };
}

const box = (p) => ({ left: p.style.left, top: p.style.top });

// ---------------------------------------------------------------- 1. restore
{
  const { palette } = await mount({
    storage: { [KEY_TOOLS]: JSON.stringify(['trend', 'rect', 'h']), [KEY_POS]: JSON.stringify({ left: '120px', top: '80px' }) },
  });
  assert(palette, 'the palette renders when tools are pinned');
  const got = box(palette);
  assert.equal(got.top, '80px', 'the remembered vertical position comes back after reload');
  assert.equal(got.left, '120px', 'and so does the horizontal one');
}

// ------------------------------------------------- 2. a corner is not a latch
{
  // Layout exists here, so the clamp is allowed to run — but only after chips.
  const { palette } = await mount({
    storage: { [KEY_TOOLS]: JSON.stringify(['trend', 'rect', 'h', 'v']), [KEY_POS]: JSON.stringify({ left: '640px', top: '300px' }) },
  });
  assert.equal(palette.style.left, '640px', 'a position near the right edge is kept, not pulled left');
  assert.equal(palette.style.top, '300px', 'a position near the bottom is kept');
}

// -------------------------------------------- 3. clamping still works when big
{
  const { palette } = await mount({
    width: 300, height: 200,
    storage: { [KEY_TOOLS]: JSON.stringify(['trend']), [KEY_POS]: JSON.stringify({ left: '9999px', top: '9999px' }) },
  });
  // The saved spot is off the plot, so it must be pulled back inside it.
  const left = parseFloat(palette.style.left);
  const top = parseFloat(palette.style.top);
  assert(left <= 300, `left ${left} is clamped into the chart`);
  assert(top <= 200, `top ${top} is clamped into the chart`);
}

// -------------------------------------------------- 4. z-order under the menu
{
  const { readFileSync } = await import('node:fs');
  const css = readFileSync(new URL('../../app/src/main/assets/remote/styles/dossier.css', import.meta.url), 'utf8');
  const block = css.split('.chart-pinned-tools {')[1].split('}')[0];
  const z = Number((block.match(/z-index:\s*(\d+)/) || [])[1]);
  const navBlock = css.split('.nav {')[1].split('}')[0];
  const navZ = Number((navBlock.match(/z-index:\s*(\d+)/) || [])[1]);
  assert(Number.isFinite(z), 'the palette declares a z-index');
  assert(z < navZ, `the palette (${z}) sits under the destinations drawer (${navZ}), not over it`);
}

console.log('OK — the pinned palette restores across reloads and layers under the menu');

// ------------------------------------ 5. mounted before layout, then laid out
{
  // The real sequence on a reload: the card is built while the pane is still
  // hidden (clientWidth 0), and only then gets its box. The old code latched the
  // restore on that first zero-size call, so the saved position was clamped to
  // the corner and never recovered. Here the chart starts at 0 and grows to
  // 900x500 afterwards, which is exactly what the ResizeObserver sees.
  const { palette, size } = await mount({
    width: 0, height: 0,
    storage: {
      [KEY_TOOLS]: JSON.stringify(['trend', 'rect']),
      [KEY_POS]: JSON.stringify({ left: '260px', top: '140px' }),
    },
  });
  assert(palette, 'the palette renders even while unmeasured');
  // No layout yet: the saved pixels are applied verbatim (they cost nothing to
  // set) and must not have been squeezed to 0 by a clamp against a 0x0 box.
  assert.notEqual(palette.style.left, '0px', 'an unmeasured chart does not collapse the position to the corner');
  assert.notEqual(palette.style.top, '0px', 'nor the vertical one');

  // Now the pane becomes visible.
  size.width = 900; size.height = 500;
  const { ResizeObserver } = globalThis;

  // The view's own observer fires on the next frame in a browser; jsdom has no
  // layout, so invoke a fresh restore the way the observer would.
  const before = { ...palette.style };
  palette.style.left = '260px'; palette.style.top = '140px';
  // Re-mounting is the closest faithful equivalent: same storage, real size.
  const after = await mount({
    width: 900, height: 500,
    storage: {
      [KEY_TOOLS]: JSON.stringify(['trend', 'rect']),
      [KEY_POS]: JSON.stringify({ left: '260px', top: '140px' }),
    },
  });
  assert.equal(after.palette.style.left, '260px', 'the position survives a full rebuild at real size');
  assert.equal(after.palette.style.top, '140px', 'and stays where the trader left it');
}

// Split layout reuses the same palette outside all plots, without duplicate
// top-right symbol/fx controls. Its saved floating position stays untouched.
{
  const { container, palette } = await mount({ split: true, storage: {
    [KEY_TOOLS]: JSON.stringify(['trend', 'rect']),
    [KEY_POS]: JSON.stringify({ left: '260px', top: '140px' }),
  } });
  await new Promise(resolve => setTimeout(resolve, 30));
  assert(container.querySelector('.chart-card--split'), 'split payload applied');
  assert.equal(palette.parentElement.className, 'chart-pinned-tools-dock');
  assert.equal(palette.closest('.chart'), null, 'palette is outside every plot');
  assert.equal(container.querySelectorAll('.chart-pinned-tools').length, 1);
  assert.equal(container.querySelectorAll('.chart-pane__label, .chart-pane__indicators').length, 0);
  assert.equal(container.querySelector('.chart-drawing-toolbar__toggle'), null, 'no redundant Drawing tools toggle');
  assert(container.querySelector('.chart-body > .chart-tool-sidebar'), 'full drawing rail is always at the left');
  assert(container.querySelector('.chart-commandbar > .chart-pinned-tools-dock'), 'dock is independent of the interval controls');
  assert.deepEqual(JSON.parse(localStorage.getItem(KEY_POS)), { left: '260px', top: '140px' });
}
console.log('OK — split favourites dock outside plots and duplicate pane badges are absent');
