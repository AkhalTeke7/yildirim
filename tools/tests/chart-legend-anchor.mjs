/** npm install --no-save --package-lock=false jsdom
 * node --experimental-default-type=module tools/tests/chart-legend-anchor.mjs
 *
 * The indicators pill belongs on the legend row, right after the symbol name.
 *
 * The legend ("OANDA:XAUUSD" / "1 · 300 bars") is painted on the canvas, so the
 * pill — a DOM button — has no way to measure it: a fixed `left` either covers a
 * long pair name or floats in the middle of nowhere on a short one. The chart
 * therefore publishes the legend's right edge as `--chart-legend-right`, and CSS
 * places the collapsed pill from that value.
 *
 * This checks both halves: the chart measures and publishes, and the stylesheet
 * actually uses the anchor for the whole list — the open panel unfolds on the
 * legend row, right where the collapsed pill sat, instead of at a lower offset.
 */
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { fileURLToPath } from 'node:url';
import { dirname, join } from 'node:path';
import { JSDOM } from 'jsdom';

const here = dirname(fileURLToPath(import.meta.url));
const root = join(here, '../..');
const CSS = readFileSync(join(root, 'app/src/main/assets/remote/styles/dossier.css'), 'utf8');

const dom = new JSDOM('<!doctype html><body></body>', { url: 'http://phone.test' });
for (const key of ['window', 'document', 'navigator']) {
  Object.defineProperty(globalThis, key, { value: dom.window[key], configurable: true });
}
globalThis.ResizeObserver = class { observe() {} disconnect() {} };
window.requestAnimationFrame = (fn) => window.setTimeout(fn, 1);
window.cancelAnimationFrame = (id) => window.clearTimeout(id);

// The legend is measured with the canvas pen, so a wider glyph run must widen the
// anchor. 1px per character keeps the arithmetic obvious.
const raw = {
  measureText: (text) => ({ width: String(text ?? '').length }),
  getImageData: () => ({ data: [0, 0, 0, 255] }),
};
const ctx = new Proxy(raw, { get: (target, key) => target[key] ?? (() => {}), set: (t, k, v) => { t[k] = v; return true; } });
dom.window.HTMLCanvasElement.prototype.getContext = () => ctx;
dom.window.HTMLCanvasElement.prototype.setPointerCapture = () => {};

const { createChart } = await import('../../app/src/main/assets/remote/js/chart.js');
const host = document.createElement('div');
Object.defineProperties(host, { clientWidth: { value: 900 }, clientHeight: { value: 500 } });
document.body.append(host);

const chart = createChart(host);
const wait = () => new Promise((resolve) => setTimeout(resolve, 20));
const bars = Array.from({ length: 300 }, (_, i) => ({ t: 1700000000000 + i * 60000, o: 100, c: 100, h: 110, l: 90, v: 0 }));

const anchor = () => host.style.getPropertyValue('--chart-legend-right');

chart.update({ symbol: 'OANDA:XAUUSD', interval: '1', candles: bars });
await wait();
const short = anchor();
assert(/^\d+px$/.test(short), `the chart publishes the legend edge as px, got ${JSON.stringify(short)}`);
assert.equal(short, `${14 + '1 · 300 bars'.length}px`, 'the anchor is the legend padding plus its widest line');

chart.update({ symbol: 'BINANCE:BTCUSDT.PERPETUAL', interval: '15', candles: bars });
await wait();
const long = parseInt(anchor(), 10);
assert(long > parseInt(short, 10), 'a longer pair name pushes the anchor further right');
assert.equal(anchor(), `${14 + 'BINANCE:BTCUSDT.PERPETUAL'.length}px`, 'the title line now sets the width');

// The stylesheet half: the collapsed pill and the open panel both anchor to the
// measured end of the canvas legend, on the legend row itself — the list unfolds
// in place instead of jumping to a lower, stale offset.
const block = (selector) => {
  const at = CSS.indexOf(selector + ' {');
  assert(at >= 0, `${selector} exists`);
  const end = CSS.indexOf('}', at);
  return CSS.slice(at, end);
};
const base = block('.chart-active-indicators');
assert(base.includes('var(--chart-legend-right'), 'the open panel is anchored to the measured legend');
const baseTop = /top:\s*(\d+)px/.exec(base);
assert(baseTop && Number(baseTop[1]) < 20, `the open panel unfolds on the legend row, got ${baseTop?.[0]}`);
assert(base.includes('position: absolute'), 'the panel is positioned');
const collapsed = block('.chart-active-indicators.is-collapsed');
assert(/width:\s*fit-content/.test(collapsed), 'the collapsed pill hugs the toggle row');

console.log('OK — the pill is anchored to the measured legend, so it follows the symbol name');
