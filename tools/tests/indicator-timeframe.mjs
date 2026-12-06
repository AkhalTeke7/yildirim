/** Run with jsdom installed: the same stored attachment runs on the selected timeframe. */
import assert from 'node:assert/strict';
import { JSDOM } from 'jsdom';
const dom = new JSDOM('<!doctype html><body></body>', { url: 'http://phone.test' });
for (const key of ['window', 'document', 'navigator', 'location', 'localStorage']) Object.defineProperty(globalThis, key, { value: dom.window[key], configurable: true });
const { api } = await import('../../app/src/main/assets/remote/js/api.js');
const view = (await import('../../app/src/main/assets/remote/js/views/indicators.js')).default;
const handlers = new Map();
const ctx = { bus: { on: (event, cb) => { handlers.set(event, cb); return () => handlers.delete(event); } } };
let interval = '5';
const attachment = { id: 'saved', scriptId: 'v5', symbol: 'XAU', interval: '*', title: 'ICT Order Block', visible: true, overlay: true, settings: {} };
api.get = async (path) => {
  if (path === '/api/markets/chart') return { symbol: 'XAU', interval };
  if (path.startsWith('/api/indicators/chart?')) return { attached: [attachment] };
  if (path === '/api/indicators/library') return { scripts: [{ id: 'v5', name: 'ICT Order Block', version: 5, lines: 518, builtIn: false, updatedAt: 1 }] };
  if (path === '/api/indicators/compatibility') return { supported: [], notSupported: [], versions: [5, 6] };
  return {};
};
const runs = [];
api.post = async (path, body) => { runs.push(body); return { result: { title: 'ICT Order Block' } }; };
const root = document.createElement('main'); document.body.append(root);
const dispose = await view(ctx, root, {});
assert(!root.textContent.includes('What the interpreter really supports'), 'technical compatibility is not rendered');
assert(!root.textContent.includes('Not implemented'), 'unsupported features stay out of the UI');
assert.equal(root.querySelectorAll('.indicator-workspace .section-label > svg').length, 2, 'library/run have distinct SVG section icons');
const clickRun = async () => {
  const button = root.querySelector('[aria-label="Run it now"]');
  assert(button); button.click(); await new Promise((resolve) => setTimeout(resolve, 10));
};
await clickRun();
assert.equal(runs.at(-1).interval, '5');
interval = '60';
handlers.get('chart.update')({ symbol: 'XAU', interval });
await new Promise((resolve) => setTimeout(resolve, 10));
await clickRun();
assert.equal(runs.at(-1).interval, '60');
assert.equal(runs.at(-1).attachmentId, 'saved');
dispose();
console.log('OK — indicator panel runs the saved attachment on the selected timeframe');
