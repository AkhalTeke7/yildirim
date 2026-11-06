/** npm install --no-save --package-lock=false jsdom
 * node --experimental-default-type=module tools/tests/chart-device-resolution.mjs */
import assert from 'node:assert/strict';
import { JSDOM } from 'jsdom';
const dom = new JSDOM('<!doctype html><body></body>', { url: 'http://chart.test' });
for (const key of ['window','document','navigator']) Object.defineProperty(globalThis, key, { value: dom.window[key], configurable: true });
let dpr = 1; Object.defineProperty(window, 'devicePixelRatio', { get: () => dpr, configurable: true });
const observers = [];
globalThis.ResizeObserver = class {
  constructor(cb) { this.cb = cb; this.targets = []; observers.push(this); }
  observe(target, options) { this.targets.push({ target, options }); }
  disconnect() { this.disconnected = true; }
};
const queries = [];
window.matchMedia = query => {
  const item = { media: query, addEventListener: (_name, fn) => { item.change = fn; }, removeEventListener: (_name, fn) => { if (item.change === fn) item.change = null; } };
  queries.push(item); return item;
};
let frames = []; window.requestAnimationFrame = fn => (frames.push(fn), frames.length); window.cancelAnimationFrame = () => {};
let transforms = [], fills = [], borders = [];
const raw = { measureText: () => ({width: 20}), getImageData: () => ({data: [0,0,0,255]}),
  setTransform: (...a) => transforms.push(a), strokeRect: (...args) => borders.push({color:raw.strokeStyle, width:raw.lineWidth,args}), fillRect: (...a) => fills.push({color: raw.fillStyle, args: a}) };
const context = new Proxy(raw, { get: (o,k) => o[k] ?? (()=>{}), set: (o,k,v) => (o[k]=v,true) });
dom.window.HTMLCanvasElement.prototype.getContext = () => context;
let exported; dom.window.HTMLCanvasElement.prototype.toBlob = function(cb) { exported = [this.width, this.height]; cb(new Uint8Array([1])); };
const {createChart} = await import('../../app/src/main/assets/remote/js/chart.js');
const root = document.createElement('div'); Object.defineProperties(root, {clientWidth:{value:800},clientHeight:{value:400}}); document.body.append(root);
const chart = createChart(root), canvas = root.querySelector('canvas');
let cssWidth = 800.4, cssHeight = 400.2, rootLeft = 0, rootTop = 0;
root.getBoundingClientRect = () => ({left:rootLeft,top:rootTop,width:cssWidth,height:cssHeight,right:rootLeft+cssWidth,bottom:rootTop+cssHeight});
canvas.getBoundingClientRect = () => ({left:0,top:0,width:cssWidth,height:cssHeight,right:cssWidth,bottom:cssHeight});
const observer = observers[0]; assert(observer.targets.some(t => t.target === canvas && t.options?.box === 'device-pixel-content-box'));
chart.setStyle({bull:'#00ee00'}); chart.update({symbol:'X',interval:'1',candles:Array.from({length:1000},(_,i)=>({t:1700000000000+i*60000,o:100,c:101,h:102,l:99,v:0}))});
function flush() { let pending=frames;frames=[];fills=[];borders=[];pending.forEach(fn=>fn(window.performance.now())); }
chart.setInsights({boxes:[{leftTime:1700000000000+50*60000,rightTime:1700000000000+70*60000,top:101.5,bottom:99.5,border:'#abcdef',borderWidth:1,fillAlpha:0}],hlines:[],lines:[],plots:[],labels:[],bgcolors:[],tables:[]});
function notify(width,height) { observer.cb([{ target:canvas, devicePixelContentBoxSize:[{inlineSize:width,blockSize:height}] }]); }
flush(); assert.equal(canvas.width,800); assert.equal(canvas.height,400); assert.equal(transforms.at(-1)[0],1);
// Exact device-pixel content size wins over rounded CSS sizes.
notify(801,401);flush();assert.equal(canvas.width,801);assert.equal(canvas.height,401);
// A fixed-size chart redraws on zoom even when ResizeObserver does not fire.
for (const value of [0.8,1.25,1.5,2,3,5]) {
  const previous = queries.at(-1); dpr=value; previous.change(); assert.equal(previous.change,null,'old media query is detached'); flush();
  const ratio=Math.min(4,value); assert.equal(transforms.at(-1)[0],ratio);assert.equal(canvas.width,Math.round(cssWidth*ratio));
  notify(Math.round(cssWidth*value),Math.round(cssHeight*value));flush();
  assert.equal(canvas.width,Math.round(Math.round(cssWidth*value)*ratio/value));
  const body=fills.find(f=>f.color==='#00ee00'&&f.args[2]>1);assert(body,`candle painted at DPR ${value}`);
  for(const coordinate of body.args) assert(Math.abs(coordinate*ratio-Math.round(coordinate*ratio))<1e-6,`candle aligns to backing grid at DPR ${value}`);
  const border=borders.find(b=>b.color==='#abcdef');assert(border,`indicator box painted at DPR ${value}`);
  const [x,y,w,h]=border.args;for(const edge of [x-border.width/2,x+w+border.width/2,y-border.width/2,y+h+border.width/2]) assert(Math.abs(edge*ratio-Math.round(edge*ratio))<1e-6,`box border edges align to backing pixels at DPR ${value}`);
}
// Resizing to a split pane at fractional Chrome zoom keeps the backing bitmap
// device-pixel sized and aligns the CSS box to the backing pixel grid.
dpr=0.9;cssWidth=800.4;cssHeight=400.2;queries.at(-1).change();flush();
notify(Math.round(cssWidth*dpr),Math.round(cssHeight*dpr));flush();
const fullBody=fills.find(f=>f.color==='#00ee00'&&f.args[2]>1);assert(fullBody,'full-width candles still render at 90% zoom');
cssWidth/=2;cssHeight/=2;window.dispatchEvent(new window.Event('resize'));flush();
notify(Math.round(cssWidth*dpr),Math.round(cssHeight*dpr));flush();
const splitBody=fills.find(f=>f.color==='#00ee00'&&f.args[2]>1);assert(splitBody,'split-pane candles render after the viewport resize');
assert.equal(canvas.width,Math.round(cssWidth*dpr),'split canvas backing width follows the current DPR');
assert(Math.abs(Number.parseFloat(canvas.style.width)*dpr-canvas.width)<0.01,'CSS width lands on the integer backing-pixel grid');
assert(canvas.width<=Math.ceil(cssWidth*4),'DPR above cap does not allocate an uncapped bitmap');
// At 100% zoom, a fractional layout origin can still make an integer-sized
// canvas blurry. Check both axes, then move it as a scrolling parent would.
dpr=1; rootLeft=30.37; rootTop=41.68; queries.at(-1).change(); flush();
for (const [origin, offset] of [[rootLeft,canvas.style.left],[rootTop,canvas.style.top]])
  assert(Math.abs(origin+parseFloat(offset)-Math.round(origin))<0.0001,'canvas origin aligns at 100% zoom');
rootLeft=30.72; rootTop=41.14; window.dispatchEvent(new window.Event('scroll')); flush();
for (const [origin, offset] of [[rootLeft,canvas.style.left],[rootTop,canvas.style.top]])
  assert(Math.abs(origin+parseFloat(offset)-Math.round(origin))<0.0001,'scroll updates the canvas origin');
await chart.exportImage(3);assert.deepEqual(exported,[Math.round(Number.parseFloat(canvas.style.width)*3),Math.round(Number.parseFloat(canvas.style.height)*3)]);assert.equal(transforms.at(-1)[0],dpr,'display transform restored after export');
const query=queries.at(-1);chart.destroy();assert(observer.disconnected);assert.equal(query.change,null);
console.log('OK — device-pixel sizing, zoom/DPR changes, split-pane sizing, crisp drawing and independent PNG export');
