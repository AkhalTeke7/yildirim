/** Run with jsdom and @napi-rs/canvas installed. This exercises the real web renderer. */
import assert from 'node:assert/strict';
import { JSDOM } from 'jsdom';
import { createCanvas, loadImage } from '@napi-rs/canvas';

const dom = new JSDOM('<!doctype html><body></body>', { url: 'http://phone.test' });
for (const key of ['window', 'document', 'navigator']) Object.defineProperty(globalThis, key, { value: dom.window[key], configurable: true });
globalThis.ResizeObserver = class { observe() {} disconnect() {} };
window.requestAnimationFrame = (fn) => window.setTimeout(fn, 1);
window.cancelAnimationFrame = window.clearTimeout;
Object.defineProperty(window, 'devicePixelRatio', { value: 1, configurable: true });
const backing = new WeakMap();
function state(element) {
  let item = backing.get(element);
  if (!item) { item = { canvas: createCanvas(element.width, element.height) }; backing.set(element, item); }
  if (item.canvas.width !== element.width) item.canvas.width = element.width;
  if (item.canvas.height !== element.height) item.canvas.height = element.height;
  return item.canvas;
}
dom.window.HTMLCanvasElement.prototype.getContext = function () {
  const element = this;
  return new Proxy({}, {
    get(_target, key) { const ctx = state(element).getContext('2d'); const value = ctx[key]; return typeof value === 'function' ? value.bind(ctx) : value; },
    set(_target, key, value) { state(element).getContext('2d')[key] = value; return true; },
  });
};
dom.window.HTMLCanvasElement.prototype.toBlob = function (callback, type) {
  assert.equal(type, 'image/png');
  callback(state(this).toBuffer('image/png'));
};

const { createChart } = await import('../../app/src/main/assets/remote/js/chart.js');
const root = document.createElement('div');
Object.defineProperties(root, { clientWidth: { value: 600 }, clientHeight: { value: 400 } });
document.body.append(root);
const chart = createChart(root);
const candles = Array.from({ length: 100 }, (_, i) => ({ t: 1700000000000 + i * 300000, o: 100 + i / 10, c: 100.5 + i / 10, h: 101 + i / 10, l: 99 + i / 10, v: 5 }));
chart.update({ symbol: 'XAUUSD', interval: '5', candles });
chart.setStyle({ background: '#ebf2f9', grid: '#999999', axisText: '#333333', bull: '#00a000', bear: '#f00000' });
await new Promise((resolve) => setTimeout(resolve, 30));
const cv = root.querySelector('canvas');
assert.equal(cv.width, 1200, 'normal rendering uses at least 2x backing resolution');
assert.equal(cv.height, 800);
assert.deepEqual([...state(cv).getContext('2d').getImageData(2, 2, 1, 1).data], [235, 242, 249, 255]);
const image = await loadImage(await chart.exportImage());
assert.equal(image.width, 1800, 'PNG export uses 3x resolution');
assert.equal(image.height, 1200);
assert.equal(cv.width, 1200, 'the canvas returns to the display resolution after export');
chart.setStyle({ background: '#10243a' });
await new Promise((resolve) => setTimeout(resolve, 30));
assert.deepEqual([...state(cv).getContext('2d').getImageData(2, 2, 1, 1).data], [16, 36, 58, 255]);
chart.destroy();
console.log('OK — web renderer paints light and dark backgrounds, with 2x display and 3x PNG export');
