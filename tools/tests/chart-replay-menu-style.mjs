/**
 * Cycle #6 regressions, all four from the same complaint list:
 *
 *  1. The floating drawing-tools palette must wear the object menu's surface
 *     (theme panel + icon/label row), not the old hard-coded dark strip.
 *  2. "New time alert" must open its dialog. It used to only close the menu,
 *     because `chartRoot`'s pointerdown listener emptied the menu — and the menu
 *     is a child of `chartRoot` — before the browser could dispatch `click`.
 *  3. A replay must start at the chosen date instead of the tail of the phone's
 *     5000-bar window, and live ticks must not yank the chart back.
 *  4. Changing a line style must never hand a string to `ctx.setLineDash`, which
 *     throws mid-frame (stray outline, dead canvas), and must not make the
 *     selection toolbar jump to the chart corner.
 */
import assert from 'node:assert/strict';
import {JSDOM} from 'jsdom';

const dom = new JSDOM('<!doctype html><body></body>', {url: 'http://phone.test'});
for (const k of ['window', 'document', 'navigator']) Object.defineProperty(globalThis, k, {value: dom.window[k], configurable: true});
globalThis.ResizeObserver = class { observe() {} disconnect() {} };
window.requestAnimationFrame = (fn) => window.setTimeout(fn, 1);
window.cancelAnimationFrame = window.clearTimeout;

// The canvas stub records what the painter asked for and, like a real canvas,
// rejects a non-array dash instead of accepting it quietly.
const dashCalls = [];
const ctxRaw = {
  measureText: () => ({width: 30}),
  getImageData: () => ({data: [0, 0, 0, 255]}),
  setLineDash(segments) {
    if (!Array.isArray(segments)) throw new TypeError('setLineDash expects an array');
    dashCalls.push(segments.slice());
  },
  getLineDash: () => [],
};
dom.window.HTMLCanvasElement.prototype.getContext = () => new Proxy(ctxRaw, {
  get: (o, k) => (k in o ? o[k] : (o[k] ??= () => {})),
  set: (o, k, v) => (o[k] = v, true),
});
dom.window.HTMLCanvasElement.prototype.setPointerCapture = () => {};

const {createChart} = await import('../../app/src/main/assets/remote/js/chart.js');
const wait = () => new Promise((r) => setTimeout(r, 35));

// ---------------------------------------------------------------- 4. line style
{
  const root = document.createElement('div');
  Object.defineProperties(root, {clientWidth: {value: 900}, clientHeight: {value: 500}});
  document.body.append(root);
  const chart = createChart(root, {});
  const bars = Array.from({length: 100}, (_, i) => ({t: 1700000000000 + i * 60000, o: 100, c: 101, h: 110, l: 90, v: 1}));
  chart.update({symbol: 'XAUUSD', interval: '1', candles: bars});
  chart.setDrawings([{id: 't', tool: 'trend', t1: bars[70].t, p1: 100, t2: bars[85].t, p2: 108}]);
  await wait();
  chart.setSelectionById('t');
  await wait();

  // The toolbar's select sends the style *name*, exactly as markets.js does.
  chart.setSelectedStyle({dash: 'dashed'});
  await wait();
  const dashed = chart.getDrawings().find((d) => d.id === 't');
  assert.deepEqual(dashed.dash, [5, 3], 'a style name is stored as dash lengths, never as a string');

  chart.setSelectedStyle({dash: 'dotted'});
  await wait();
  assert.deepEqual(chart.getDrawings().find((d) => d.id === 't').dash, [2, 2], 'dotted maps to its own pattern');

  chart.setSelectedStyle({dash: 'solid'});
  await wait();
  assert.equal(chart.getDrawings().find((d) => d.id === 't').dash, null, 'solid clears the pattern again');

  // Every dash the painter emitted was a real array — the stub would have thrown.
  assert(dashCalls.length, 'the chart painted the drawing');
  assert(dashCalls.every(Array.isArray), 'no paint ever passed a string to setLineDash');

  // A raw array still passes through, so stored phone data keeps working.
  chart.setSelectedStyle({dash: [6, 2]});
  await wait();
  assert.deepEqual(chart.getDrawings().find((d) => d.id === 't').dash, [6, 2], 'a stored pattern is kept as-is');
  root.remove();
}

// ------------------------------------- 4b. a bad drawing cannot leak a clip
{
  // `drawDrawings` applies its plot clip with save()/restore(). If a stroke throws
  // between them the canvas stays clipped, which paints exactly the halo the user
  // pointed at. Two layers stop it: the painter never hands a string to
  // setLineDash, and the frame restores the canvas even when a layer throws.
  const canvasDepth = { depth: 0, clipAt: -1, clips: 0 };
  const root = document.createElement('div');
  Object.defineProperties(root, {clientWidth: {value: 900}, clientHeight: {value: 500}});
  document.body.append(root);
  // Re-create the chart on a canvas that tracks the state stack.
  const previous = dom.window.HTMLCanvasElement.prototype.getContext;
  dom.window.HTMLCanvasElement.prototype.getContext = () => new Proxy({
    measureText: () => ({width: 30}),
    getImageData: () => ({data: [0, 0, 0, 255]}),
    save() { canvasDepth.depth += 1; },
    restore() { canvasDepth.depth -= 1; },
    clip() { canvasDepth.clips += 1; canvasDepth.clipAt = canvasDepth.depth; },
    setLineDash(segments) {
      if (!Array.isArray(segments)) throw new TypeError('setLineDash expects an array');
    },
  }, { get: (o, k) => (k in o ? o[k] : (o[k] ??= () => {})), set: (o, k, v) => (o[k] = v, true) });

  const {createChart: fresh} = await import('../../app/src/main/assets/remote/js/chart.js?stack=1');
  const scratch = document.createElement('div');
  Object.defineProperties(scratch, {clientWidth: {value: 900}, clientHeight: {value: 500}});
  document.body.append(scratch);
  const chart2 = fresh(scratch, {});
  const bars = Array.from({length: 100}, (_, i) => ({t: 1700000000000 + i * 60000, o: 100, c: 101, h: 110, l: 90, v: 1}));
  chart2.update({symbol: 'XAUUSD', interval: '1', candles: bars});
  chart2.setDrawings([{id: 'bad', tool: 'trend', t1: bars[70].t, p1: 100, t2: bars[85].t, p2: 108, dash: 'dashed'}]);
  await wait();
  assert(canvasDepth.clips > 0, 'the drawings layer really was clipped while painting');
  assert.equal(canvasDepth.depth, 0,
    'the frame leaves the canvas unclipped even with a corrupt dash stored on a drawing');
  scratch.remove();
  root.remove();
  dom.window.HTMLCanvasElement.prototype.getContext = previous;
}

// ------------------------------------------------------------ 2. menu survives
{
  // The menu is a child of the chart root, and the root closes the menu on a
  // pointerdown that lands outside it. Read the shipped listener, then run it
  // against a real nesting so a regression to the old blanket handler fails.
  const source = await import('node:fs').then((fs) => fs.readFileSync(
    new URL('../../app/src/main/assets/remote/js/views/markets.js', import.meta.url), 'utf8'));
  const listener = source.split("chartRoot.addEventListener('pointerdown'")[1].split('});')[0] + '});';
  assert.match(listener, /objectMenu\.contains\(event\.target\)/,
    'the chart-level dismiss ignores presses that land on the menu itself');
  // `menuItem` must run its action even though `closeObjectMenu()` precedes it.
  const itemBody = source.split('function menuItem(')[1].split('function menuHeader(')[0];
  assert.match(itemBody, /closeObjectMenu\(\);\s*\n\s*onClick\?\.\(\);/, 'the item still calls its action');

  // Build the shipped structure: the menu lives inside the chart root, and the
  // page also has a document-level dismiss. Then run the *shipped* listener body
  // with `objectMenu` / `closeObjectMenu` bound, so the test cannot drift from
  // the source it is meant to protect.
  const chartRoot = document.createElement('div');
  const menu = document.createElement('div');
  chartRoot.append(menu);
  document.body.append(chartRoot);
  let opened = 0;
  const openMenu = () => {
    menu.hidden = false;
    menu.replaceChildren();
    const item = document.createElement('button');
    item.textContent = 'New time alert';
    item.addEventListener('click', () => { opened += 1; });
    menu.append(item);
    return item;
  };
  const closeObjectMenu = () => { menu.hidden = true; menu.replaceChildren(); };
  // eslint-disable-next-line no-new-func
  new Function('chartRoot', 'objectMenu', 'closeObjectMenu', `chartRoot.addEventListener('pointerdown', ${listener.slice(listener.indexOf('('), listener.lastIndexOf(');'))});`)(chartRoot, menu, closeObjectMenu);

  const item = openMenu();
  item.dispatchEvent(new window.MouseEvent('pointerdown', {bubbles: true, clientX: 5, clientY: 5}));
  // A browser only dispatches `click` at the press point. If the press already
  // emptied the menu the button is gone and the dialog never opens.
  assert(menu.contains(item), 'a press on an item leaves the menu standing for the click');
  item.dispatchEvent(new window.MouseEvent('click', {bubbles: true, clientX: 5, clientY: 5}));
  assert.equal(opened, 1, 'so "New time alert" reaches its dialog');

  // Pressing the bare chart still dismisses the menu.
  const bare = document.createElement('div');
  chartRoot.append(bare);
  bare.dispatchEvent(new window.MouseEvent('pointerdown', {bubbles: true, clientX: 300, clientY: 300}));
  assert.equal(menu.hidden, true, 'a press outside the menu closes it');
  assert.equal(menu.children.length, 0, 'and empties it');
  chartRoot.remove();
}

// ---------------------------------------------------------------- 3. replay seed
{
  const source = await import('node:fs').then((fs) => fs.readFileSync(
    new URL('../../app/src/main/assets/remote/js/views/historical-backtest.js', import.meta.url), 'utf8'));
  assert.match(source, /const REPLAY_SEED_BARS = \d+;/, 'the seed window is a named constant');
  assert.match(source, /bars = seed\.slice\(0, REPLAY_SEED_BARS\);/,
    'opening a replay keeps only the leading bars, so it starts at the chosen date');

  const {REPLAY_SEED_BARS} = await import('../../app/src/main/assets/remote/js/views/historical-backtest.js');
  assert(REPLAY_SEED_BARS >= 4 && REPLAY_SEED_BARS <= 40,
    'the seed is enough to build a price scale but far from the 5000-bar window');
  assert(!source.includes('history-timeframes'), 'no separate backtest timeframe row');
  assert.match(source, /context = Array\.isArray\(data\.context\)/, 'months of context are preloaded');
  assert.match(source, /lookbackMonths/, 'the lookback is configurable');
  assert.match(source, /setTimeframe/, 'the main chart can change the replay timeframe');
  assert.match(source, /\+1 candle/, 'a step is one displayed candle, not one M1 bar');
  assert.match(source, /Speed \$\{speed\}×/, 'playback speed is adjustable');
  assert.match(source, /REPLAY_STEP_MS/, 'play uses a named step delay');

  const markets = await import('node:fs').then((fs) => fs.readFileSync(
    new URL('../../app/src/main/assets/remote/js/views/markets.js', import.meta.url), 'utf8'));
  const socketHandler = markets.split("bus.on('chart.update'")[1].split("bus.on('indicators.changed'")[0];
  assert.match(socketHandler, /if \(replaying\) return;/,
    'live chart ticks are ignored while a replay owns the chart');
  assert.match(markets, /historyDialog\?\.setTimeframe\?\.\(chosen\)/,
    'the chart top rail drives the replay timeframe');
  assert.match(markets, /historyDialog\?\.getTimeframe\?\.\(\) \|\| chosen/,
    'the rail highlights the normalized replay timeframe');
}

// --------------------------- 4c. the jumpy native line-style select is gone
{
  const fs = await import('node:fs');
  const styles = fs.readFileSync(new URL('../../app/src/main/assets/remote/styles/dossier.css', import.meta.url), 'utf8');
  assert(!styles.includes('.history-timeframes'), 'the separate timeframe row is gone from the stylesheet too');
  // The native select whose width grew with its widest option — and shoved the
  // toolbar sideways — no longer exists. The phone-style menu cycles
  // SOLID → DASH → DOT on tap with a trailing mono label instead.
  assert(!styles.includes('.chart-drawing-linestyle'), 'the jumpy native line-style select is gone from the stylesheet');
  const markets = fs.readFileSync(new URL('../../app/src/main/assets/remote/js/views/markets.js', import.meta.url), 'utf8');
  assert.match(markets, /label: 'Line style'/, 'the drawing menu cycles the line style');
}

// --------------------------------------------------------------- 1. palette skin
{
  const fs = await import('node:fs');
  const styles = fs.readFileSync(new URL('../../app/src/main/assets/remote/styles/dossier.css', import.meta.url), 'utf8');
  const block = styles.split('.chart-pinned-tools {')[1].split('}')[0];
  assert.match(block, /background: var\(--toolbar-bg\);/, 'the palette uses the shared toolbar surface token');
  assert.match(block, /border: 1px solid var\(--toolbar-border\);/, 'with the shared toolbar border token');
  assert.doesNotMatch(block, /rgba\(12, 13, 16/, 'and is no longer a hard-coded dark strip');
  assert.doesNotMatch(styles, /\.chart-pinned-tool__label/, 'the floating chips are icon-only');
  assert.match(styles, /\.chart-pinned-tool__action \{[^}]*width: 32px; height: 32px;/s,
    'and each icon sits in a compact square');

  const markets = fs.readFileSync(new URL('../../app/src/main/assets/remote/js/views/markets.js', import.meta.url), 'utf8');
  assert.doesNotMatch(markets, /chart-pinned-tool__label/, 'the chip markup renders no tool name');
  assert.match(markets, /const PINNED_POS_KEY = 'yildirim.chart.pinnedToolsPosition';/,
    'the palette position is persisted');
  assert.match(markets, /JSON\.stringify\(\{ left: pinnedToolsContainer\.style\.left, top: pinnedToolsContainer\.style\.top \}\)/,
    'both axes are saved');
  assert.match(markets, /left: box\.left - root\.left,[\s\S]*top: box\.top - root\.top,/,
    'a drag starts from the palette position relative to the chart');
  assert.match(markets, /const maxX = Math\.max\(0, chartRoot\.clientWidth - pinnedToolsContainer\.offsetWidth\);[\s\S]*const maxY = Math\.max\(0, chartRoot\.clientHeight - pinnedToolsContainer\.offsetHeight\);/,
    'both axes are clamped to the plot');
}

console.log('OK — menu clicks survive, time alert path intact, replay starts at its date, line styles stay canvas-safe, a bad frame cannot leak the plot clip, the style control keeps its width, palette wears the menu surface');
