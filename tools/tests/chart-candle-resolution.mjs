/** Canvas geometry checks; install jsdom and run with --experimental-default-type=module. */
import assert from 'node:assert/strict';
import { JSDOM } from 'jsdom';
const dom = new JSDOM('<!doctype html><body></body>', { url: 'http://phone.test' });
for (const key of ['window', 'document', 'navigator']) Object.defineProperty(globalThis, key, { value: dom.window[key], configurable: true });
Object.defineProperty(window, 'devicePixelRatio', { value: 1, configurable: true });
globalThis.ResizeObserver = class { observe() {} disconnect() {} };
let queue = []; window.requestAnimationFrame = (fn) => { queue.push(fn); return queue.length; };
window.cancelAnimationFrame = () => {};
const fills = [];
const painter = { measureText: () => ({ width: 20 }), getImageData: () => ({ data: [0, 0, 0, 255] }),
  fillRect: (...args) => fills.push({ color: painter.fillStyle, args }) };
const context = new Proxy(painter, { get: (obj, key) => obj[key] ?? (() => {}), set: (obj, key, val) => { obj[key] = val; return true; } });
dom.window.HTMLCanvasElement.prototype.getContext = () => context;
const { createChart } = await import('../../app/src/main/assets/remote/js/chart.js');
const root = document.createElement('div');
Object.defineProperties(root, { clientWidth: { value: 1200 }, clientHeight: { value: 500 } });
document.body.append(root);
const chart = createChart(root);
chart.setStyle({ background: '#111111', bull: '#00ee00', bear: '#ff0000' });
chart.update({ symbol: 'XAUUSD', interval: '1', candles: Array.from({length: 200}, (_, i) => ({t: 1700000000000+i*60000,o: 100,c: 101,h: 102,l: 99,v: 0})) });
const cv = root.querySelector('canvas');
function draw() { const next = queue; queue = []; fills.length = 0; next.forEach(fn => fn(window.performance.now())); }
draw();
assert.equal(cv.width, 2400, '1x screens use a 2x backing canvas');
for (let i = 0; i < 23; i++) { cv.dispatchEvent(new window.WheelEvent('wheel', {clientX: 550, clientY: 200, deltaY: -100, cancelable: true})); draw(); }
const bodies = fills.filter(f => f.color === '#00ee00' && f.args[2] > 5).map(f => f.args);
assert(bodies.length >= 4, 'zoomed candles have visible filled bodies');
const bodyWidth = bodies[0][2], centres = bodies.map(a => a[0] + a[2]/2).sort((a,b) => a-b);
const slot = centres[1] - centres[0];
assert(bodyWidth > 18, `zoomed bodies scale beyond old 18px cap: ${bodyWidth}`);
assert(bodyWidth / slot > 0.7 && bodyWidth / slot < 0.8, `body occupies roughly 74% of slot: ${bodyWidth}/${slot}`);
for (const body of bodies) for (const value of body) assert(Math.abs(value * 2 - Math.round(value * 2)) < 1e-7, 'body edges use backing-pixel precision');
chart.destroy();
console.log('OK — high-resolution backing pixels and proportional zoomed candle bodies');
