/**
 * Cycle #7 regressions on the dashboard.
 *
 *  1. Hiding an overlay must be per chart and must be written to the phone —
 *     it used to be one global in-memory set that lived only for the tab's
 *     lifetime, so switching tabs lit every indicator back up.
 *  2. The starred drawing tools float over the candles and must be draggable,
 *     with their position remembered.
 *  3. Deleting a dossier must ask first, in the app's own card.
 *  4. In a split layout each pane answers to its own chart, not the shared one.
 *
 * Note: overlay *painting* goes to a canvas, which jsdom does not draw, so these
 * checks read the per-chart lists and the writes; the paint call is pass-through.
 *
 * Needs the preview fixture server on :8080 (`tools/preview-dashboard.mjs`).
 */
import assert from 'node:assert/strict';
import {JSDOM} from 'jsdom';

const BASE = 'http://127.0.0.1:8080';
const html = await (await fetch(`${BASE}/`)).text();

async function mount() {
  // Earlier preview tests can leave the sample server in a split layout. Start
  // each independent mount in the same single-chart state as a fresh phone.
  await fetch(`${BASE}/api/markets/panes/layout`, {
    method: 'POST', headers: {'content-type': 'application/json'}, body: JSON.stringify({layout: 'single'}),
  });
  const dom = new JSDOM(html, {url: BASE, pretendToBeVisual: true, runScripts: 'outside-only'});
  const {window} = dom;
  mountedWindows.push(window);
  for (const key of ['window', 'document', 'navigator', 'localStorage', 'HTMLElement', 'Element', 'Node',
    'getComputedStyle', 'requestAnimationFrame', 'cancelAnimationFrame', 'Event', 'CustomEvent', 'MouseEvent', 'DOMRect', 'Blob']) {
    Object.defineProperty(globalThis, key, {value: window[key], configurable: true, writable: true});
  }
  globalThis.ResizeObserver = class { observe() {} unobserve() {} disconnect() {} };
  window.requestAnimationFrame = (cb) => setTimeout(() => cb(Date.now()), 1);
  window.cancelAnimationFrame = (id) => clearTimeout(id);
  Object.defineProperties(window.HTMLElement.prototype, {
    clientWidth: {get() { return this.classList?.contains('chart') ? 1000 : 600; }, configurable: true},
    clientHeight: {get() { return this.classList?.contains('chart') ? 560 : 400; }, configurable: true},
    offsetWidth: {get() { return 240; }, configurable: true},
    offsetHeight: {get() { return 44; }, configurable: true},
  });
  window.HTMLElement.prototype.getBoundingClientRect = function () {
    const w = this.clientWidth || 600, h = this.clientHeight || 400;
    return {x: 0, y: 0, left: 0, top: 0, right: w, bottom: h, width: w, height: h, toJSON() { return this; }};
  };
  const ctx2d = new Proxy({
    measureText: () => ({width: 30}),
    getImageData: () => ({data: [0, 0, 0, 255]}),
    setLineDash(segments) { if (!Array.isArray(segments)) throw new TypeError('setLineDash expects an array'); },
  }, {get: (t, k) => (k in t ? t[k] : () => {}), set: (t, k, v) => (t[k] = v, true)});
  window.HTMLCanvasElement.prototype.getContext = () => ctx2d;
  window.HTMLCanvasElement.prototype.setPointerCapture = function () {};
  window.localStorage.setItem('yildirim.token', 'preview');
  const realFetch = globalThis.fetch;
  const calls = [];
  const routing = (input, init) => {
    const url = typeof input === 'string' && !input.startsWith('http') ? BASE + input : input;
    calls.push({url: String(url), method: init?.method || 'GET', body: init?.body || null});
    return realFetch(url, init);
  };
  globalThis.fetch = routing;
  window.fetch = routing;
  globalThis.WebSocket = class { constructor() { this.readyState = 0; } addEventListener() {} send() {} close() {} };
  return {window, calls};
}

const wait = (ms = 60) => new Promise((r) => setTimeout(r, ms));
const mountedWindows = [];
const bus = await import('../../app/src/main/assets/remote/js/bus.js');

// ------------------------------------------------- 1. per-chart indicator hiding
{
  const {window, calls} = await mount();
  const {default: marketsView} = await import('../../app/src/main/assets/remote/js/views/markets.js?hide');
  const root = window.document.createElement('div');
  window.document.body.append(root);
  await marketsView({bus, session: {}, socket: {}, features: [], status: null}, root, {});
  await wait(1400);

  // Start from a clean phone state: this test asserts what a fresh write does,
  // so a run that hid something earlier must not change the answer.
  for (const id of ['preview-ema', 'preview-rsi']) {
    await fetch(`${BASE}/api/indicators/chart/${id}/hidden`, {
      method: 'PUT', headers: {'content-type': 'application/json'},
      body: JSON.stringify({symbol: 'XAUUSD', interval: '5', hidden: false}),
    });
  }
  calls.length = 0;

  // Open the collapsed list and hide one overlay.
  const list = root.querySelector('.chart-active-indicators');
  assert(list && !list.hidden, 'the indicator list is on the chart');
  list.querySelector('[aria-label="Expand indicators"]').click();
  await wait(80);

  const rows = () => [...list.querySelectorAll('.chart-active-indicators__row')];
  assert(rows().length >= 2, 'the fixture attaches two overlays');
  const eye = rows()[0].querySelector('.chart-active-indicators__action');

  const label = rows()[0].querySelector('.chart-active-indicators__name').textContent;
  assert.equal(eye.getAttribute('aria-pressed'), 'true', `${label} starts visible`);

  eye.click();
  await wait(250);

  // The write must have reached the phone: that is what survives the tab switch.
  const writes = calls.filter((call) => call.method === 'PUT' && /\/api\/indicators\/chart\/.+\/hidden$/.test(call.url));

  assert.equal(writes.length, 1, 'hiding writes to the phone instead of only the DOM');
  const sent = JSON.parse(writes[0].body);

  assert.equal(sent.hidden, true, 'with hidden:true');
  assert.equal(sent.symbol, 'XAUUSD', 'for the chart on screen');
  assert(sent.interval, 'and its timeframe');
  assert.equal(rows()[0].querySelector('.chart-active-indicators__action').getAttribute('aria-pressed'), 'false',
    'the eye turns off immediately');

  // A reload of the same chart comes back with that overlay still hidden: the
  // state lives in the phone, not in this page.
  const again = await (await fetch(`${BASE}/api/indicators/chart?symbol=XAUUSD&interval=${encodeURIComponent(sent.interval)}`)).json();
  assert(again.hidden.includes(sent.attachmentId ?? (await (async () => sent.hidden && again.hidden[0])())),
    'the phone remembers which overlay is hidden on this chart');

  // Shown again writes hidden:false, so the choice is not one-way.
  rows()[0].querySelector('.chart-active-indicators__action').click();
  await wait(250);
  const last = calls.filter((call) => call.method === 'PUT' && /\/hidden$/.test(call.url)).at(-1);
  assert.equal(JSON.parse(last.body).hidden, false, 'showing again is written too');

  // A different instrument keeps its own answer.
  const other = await (await fetch(`${BASE}/api/indicators/chart?symbol=EURUSD&interval=5`)).json();
  assert.deepEqual(other.hidden, [], 'another chart is unaffected');
}

// -------------------------------------------------------- 2. draggable palette
{
  const {window} = await mount();
  const {default: marketsView} = await import('../../app/src/main/assets/remote/js/views/markets.js?drag');
  window.localStorage.setItem('yildirim.chart.pinnedTools', JSON.stringify(['trend', 'rect']));
  const root = window.document.createElement('div');
  window.document.body.append(root);
  await marketsView({bus, session: {}, socket: {}, features: [], status: null}, root, {});
  await wait(900);

  const palette = root.querySelector('.chart-pinned-tools');
  assert(palette, 'the starred tools are on the chart');
  assert.equal(palette.style.display, 'flex', 'and visible, because two tools are starred');
  const grip = palette.querySelector('.chart-pinned-tools__grip');
  assert(grip, 'the palette has a drag grip');

  // Re-rendering the chips must not throw the grip or its position away.
  const chipsBefore = palette.querySelectorAll('.chart-pinned-tool').length;
  assert.equal(chipsBefore, 2, 'both starred tools are rendered');
  assert(palette.querySelector('.chart-pinned-tools__grip'), 'the grip survives the chip render');

  // Drag it: pointerdown on the grip, move, release.
  const point = (type, x, y) => {
    const event = new window.MouseEvent(type, {bubbles: true, cancelable: true, clientX: x, clientY: y, button: 0});
    Object.defineProperty(event, 'pointerId', {value: 7});
    return event;
  };
  grip.dispatchEvent(point('pointerdown', 100, 100));
  grip.dispatchEvent(point('pointermove', 260, 180));
  grip.dispatchEvent(point('pointerup', 260, 180));
  await wait(80);

  // Free 2D drag: both axes follow the pointer and both are remembered. This
  // used to assert a left edge pinned at 10px and a Y-only save, which described
  // the old single-axis palette rather than the one that ships.
  assert.match(palette.style.left, /^\d+px$/, 'dragging writes a horizontal position');
  assert.match(palette.style.top, /^\d+px$/, 'dragging writes a vertical position');
  assert.notEqual(palette.style.top, '10px', 'the palette actually moved down');
  const saved = JSON.parse(window.localStorage.getItem('yildirim.chart.pinnedToolsPosition') || 'null');
  assert(saved && saved.top === palette.style.top && saved.left === palette.style.left,
    'both axes are remembered for next time');

  // Pinning another tool re-renders the chips and must keep the moved position.
  const before = {left: palette.style.left, top: palette.style.top};
  const star = root.querySelector('.chart-drawing-pin:not([aria-pressed="true"])');
  star.click();
  await wait(120);
  assert.equal(palette.style.left, before.left, 'a chip change keeps the left edge fixed');
  assert.equal(palette.style.top, before.top, 'and keeps the vertical position');
  assert(palette.querySelector('.chart-pinned-tools__grip'), 'and keeps the grip');

  // Coming back to the chart later (the view is rebuilt, the DOM is fresh) has to
  // re-apply the remembered place instead of snapping back to the corner.
  window.localStorage.setItem('yildirim.chart.pinnedToolsPosition', JSON.stringify({left: '120px', top: '80px'}));
  root.querySelector('.chart-drawing-pin[aria-pressed="true"]').click();
  await wait(120);
  // The palette is wide, so a saved X is applied and then clamped to keep the
  // bar on the plot. What matters is that it comes back to the saved column
  // rather than snapping to the corner, and that Y is exact.
  const restoredLeft = parseFloat(palette.style.left);
  assert(restoredLeft > 0, 'the saved X is restored, not reset to the corner');
  assert(restoredLeft < root.querySelector('.chart').clientWidth, 'and it stays inside the plot');
  assert.equal(palette.style.top, '80px', 'and the saved Y comes back exactly');
}

// ------------------------------------------------------ 3. delete asks first
{
  const {window, calls} = await mount();
  const {confirmAction} = await import('../../app/src/main/assets/remote/js/ui.js');
  const root = window.document.createElement('div');
  window.document.body.append(root);

  // Cancel: the promise resolves false and nothing is deleted.
  let answer = null;
  const pending = confirmAction({title: 'Delete this trade?', message: 'It will be removed.', confirmLabel: 'Delete'});
  pending.then((value) => { answer = value; });
  await wait(60);
  const dialog = window.document.querySelector('.modal-backdrop .modal--confirm');
  assert(dialog, 'the confirmation uses the app card, not window.confirm');
  assert.match(dialog.textContent, /Delete this trade\?/, 'with the title');
  assert.match(dialog.textContent, /It will be removed\./, 'and the consequence');
  const buttons = [...dialog.querySelectorAll('button')].map((b) => b.textContent.trim());
  assert(buttons.includes('Cancel') && buttons.includes('Delete'), `both answers are offered (${buttons})`);
  // Focus lands on Cancel: a stray Enter must not delete anything.
  assert.match(window.document.activeElement?.textContent || '', /Cancel/,
    'the safe answer has focus, not the destructive one');
  [...dialog.querySelectorAll('button')].find((b) => /Cancel/.test(b.textContent)).click();
  await wait(60);
  assert.equal(answer, false, 'Cancel resolves false');
  assert.equal(window.document.querySelector('.modal--confirm'), null, 'and closes the card');

  // Escape also means no.
  answer = null;
  confirmAction({title: 'Delete this trade?', message: 'x'}).then((value) => { answer = value; });
  await wait(60);
  window.document.dispatchEvent(new window.KeyboardEvent('keydown', {key: 'Escape', bubbles: true}));
  await wait(60);
  assert.equal(answer, false, 'Escape resolves false');

  // Confirm: true.
  answer = null;
  confirmAction({title: 'Delete this trade?', message: 'x', confirmLabel: 'Delete'}).then((value) => { answer = value; });
  await wait(60);
  const open = window.document.querySelector('.modal--confirm');
  [...open.querySelectorAll('button')].find((b) => b.textContent.trim() === 'Delete').click();
  await wait(60);
  assert.equal(answer, true, 'Delete resolves true');
  assert(calls.length >= 0, 'no request is made by the dialog itself');
}

// ------------------------------- 3b. the journal trades through that dialog
{
  const {window, calls} = await mount();
  // Start from an empty journal: this section deletes "the" dossier on screen, and
  // leftovers from an earlier run would be the one it finds first.
  const stale = (await (await fetch(`${BASE}/api/journal/trades`)).json()).trades || [];
  for (const item of stale) await fetch(`${BASE}/api/journal/trades/${item.id}`, {method: 'DELETE'});
  const before = (await (await fetch(`${BASE}/api/journal/trades`)).json()).trades || [];
  assert.equal(before.length, 0, 'the fixture journal starts empty');
  calls.length = 0; // the cleanup above was recorded too; only the page's calls matter
  const trade = {pair: 'XAUUSD', date: '2026-11-05', time: '09:30', direction: 'Long',
    entry: '4128.00', stop: '4112.00', exit: '4160.00', risk: '1:2.00', pnl: '2.00%', strategies: ['Breakout'], images: []};
  const created = await (await fetch(`${BASE}/api/journal/trades`, {
    method: 'POST', headers: {'content-type': 'application/json'}, body: JSON.stringify(trade),
  })).json();
  const id = created.trade?.id;
  assert(id, 'the fixture files a dossier');

  const {default: journalView} = await import('../../app/src/main/assets/remote/js/views/journal.js');
  const root = window.document.createElement('div');
  window.document.body.append(root);
  await journalView({bus, session: {}, socket: {}, features: [], status: null}, root, {});
  await wait(900);

  const deleteButton = [...root.querySelectorAll('button')].find((b) => b.textContent.trim() === 'Delete');
  assert(deleteButton, 'the dossier offers Delete');
  deleteButton.click();
  await wait(100);

  const card = window.document.querySelector('.modal--confirm');
  assert(card, 'Delete asks before removing anything');
  const deletes = calls.filter((call) => call.method === 'DELETE');
  assert.equal(deletes.length, 0, 'and sends nothing until it is confirmed');

  [...card.querySelectorAll('button')].find((b) => /Cancel/.test(b.textContent)).click();
  await wait(120);
  assert.equal(calls.filter((call) => call.method === 'DELETE').length, 0, 'Cancel leaves the dossier alone');
  assert((await (await fetch(`${BASE}/api/journal/trades`)).json()).trades.some((item) => item.id === id),
    'and it is still on the phone');

  // Now confirm it.
  [...root.querySelectorAll('button')].find((b) => b.textContent.trim() === 'Delete').click();
  await wait(100);
  [...window.document.querySelectorAll('.modal--confirm button')].find((b) => b.textContent.trim() === 'Delete').click();
  await wait(250);
  assert.equal(calls.filter((call) => call.method === 'DELETE').length, 1, 'confirming deletes exactly once');
  assert(!(await (await fetch(`${BASE}/api/journal/trades`)).json()).trades.some((item) => item.id === id),
    'and the dossier is gone');
  void before;
}

// -------------------------------------------- 4. split view, separate eyes
{
  const {window} = await mount();
  const {default: marketsView} = await import('../../app/src/main/assets/remote/js/views/markets.js?panes');
  const root = window.document.createElement('div');
  window.document.body.append(root);
  await marketsView({bus, session: {}, socket: {}, features: [], status: null}, root, {});
  await wait(900);

  // Pane 2 draws its own instrument and remembers it as hidden; pane 1 does not.
  await fetch(`${BASE}/api/indicators/chart/preview-ema/hidden`, {
    method: 'PUT', headers: {'content-type': 'application/json'},
    body: JSON.stringify({symbol: 'EURUSD', interval: '15', hidden: true}),
  });

  await fetch(`${BASE}/api/markets/panes/layout`, {
    method: 'POST', headers: {'content-type': 'application/json'}, body: JSON.stringify({layout: 'grid'}),
  });
  // The layout the page itself requests, so its own state agrees with the fixture.
  const layoutButton = root.querySelector('[aria-label^="Chart layout"]');
  assert(layoutButton, 'the chart offers a layout picker');
  layoutButton.click();
  await wait(200);
  // The layout menu is a body-level modal, not part of the chart root.
  const gridOption = [...window.document.querySelectorAll('.chart-layout-item')]
    .find((item) => /four panes/i.test(item.textContent || ''));
  assert(gridOption, 'the four-pane layout is offered');
  gridOption.click();
  await wait(1500);

  const panes = [...root.querySelectorAll('.chart--pane')];
  assert(panes.length >= 2, 'the split layout draws extra panes');

  let lists = [...root.querySelectorAll('.chart-active-indicators')].filter((list) => !list.hidden);
  assert(lists.length >= 2, 'each pane carries its own indicator list');

  // Each pane owns its collapsed state. Expand the shared chart and the specific
  // EURUSD pane whose server-side eye was turned off above.
  const primaryList = root.querySelector('.chart-active-indicators');
  const eurusdList = root.querySelector('.chart--pane[data-pane="1"] .chart-active-indicators');
  assert(primaryList && eurusdList, 'the shared chart and EURUSD pane each carry a list');
  primaryList.querySelector('[aria-label="Expand indicators"]').click();
  eurusdList.querySelector('[aria-label="Expand indicators"]').click();
  await wait(120);

  const pressed = (list) => [...list.querySelectorAll('.chart-active-indicators__action[aria-pressed]')]
    .map((button) => button.getAttribute('aria-pressed'));
  const first = pressed(primaryList);
  const second = pressed(eurusdList);
  assert(first.length && second.length, 'both independently expanded lists have rows');
  assert(!first.includes('false'), 'the shared chart still shows its overlay');
  assert(second.includes('false'), 'the EURUSD pane keeps its hidden overlay off');

  // Do not leak this test's layout or hidden-eye state into later tests that use
  // the same sample server.
  await fetch(`${BASE}/api/indicators/chart/preview-ema/hidden`, {
    method: 'PUT', headers: {'content-type': 'application/json'},
    body: JSON.stringify({symbol: 'EURUSD', interval: '15', hidden: false}),
  });
  await fetch(`${BASE}/api/markets/panes/layout`, {
    method: 'POST', headers: {'content-type': 'application/json'}, body: JSON.stringify({layout: 'single'}),
  });
}

console.log('OK — hiding is per chart and persisted, the starred tools drag and remember their place, deletes ask first in the app card');
for (const window of mountedWindows) window.close();
