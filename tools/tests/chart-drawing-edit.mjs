/** npm install --no-save --package-lock=false jsdom
 * node --experimental-default-type=module tools/tests/chart-drawing-edit.mjs */
import assert from 'node:assert/strict';
import { JSDOM } from 'jsdom';
const dom = new JSDOM('<!doctype html><body></body>', { url: 'http://phone.test' });
for (const key of ['window','document','navigator']) Object.defineProperty(globalThis,key,{value:dom.window[key],configurable:true});
globalThis.ResizeObserver = class { observe() {} disconnect() {} };
window.requestAnimationFrame = fn => window.setTimeout(fn,1); window.cancelAnimationFrame = window.clearTimeout;
let rects=[], arcs=[], texts=[], fills=[];
const raw={measureText:()=>({width:40}), getImageData:()=>({data:[0,0,0,255]}), strokeRect:(x,y,w,h)=>rects.push({x,y,w,h}), fillRect:(x,y,w,h)=>fills.push({x,y,w,h,color:raw.fillStyle,alpha:raw.globalAlpha}), arc:(x,y)=>arcs.push({x,y}), fillText:(s)=>texts.push(s)};
const ctx=new Proxy(raw,{get:(o,k)=>o[k]??(()=>{}),set:(o,k,v)=>{o[k]=v;return true}});
dom.window.HTMLCanvasElement.prototype.getContext=()=>ctx;dom.window.HTMLCanvasElement.prototype.setPointerCapture=()=>{};
const {createChart}=await import('../../app/src/main/assets/remote/js/chart.js');
const root=document.createElement('div');Object.defineProperties(root,{clientWidth:{value:900},clientHeight:{value:500}});document.body.append(root);
let changes=[],selected=null;const chart=createChart(root,{onDrawingsChange:d=>changes.push(structuredClone(d)),onSelectionChange:d=>selected=d});
const cv=root.querySelector('canvas');const wait=()=>new Promise(r=>setTimeout(r,20));
function p(type,x,y){const e=new window.MouseEvent(type,{button:0,clientX:x,clientY:y,bubbles:true});Object.defineProperty(e,'pointerId',{value:1});cv.dispatchEvent(e)}
const bars=Array.from({length:300},(_,i)=>({t:1700000000000+i*60000,o:100,c:100,h:110,l:90,v:0}));
chart.update({symbol:'XAUUSD',interval:'1',candles:bars});
const box={id:'box',tool:'rect',t1:bars[255].t,p1:106,t2:bars[275].t,p2:96};
const other={id:'other',tool:'h',t1:bars[260].t,p1:108,t2:bars[260].t,p2:108};
chart.setDrawings([box,other]);await wait();let r=rects.at(-1);assert(r&&r.w>0&&r.h>0);
// Click the border to select without changing data; the four corner handles appear.
p('pointerdown',r.x+r.w/2,r.y+r.h);p('pointerup',r.x+r.w/2,r.y+r.h);await wait();assert.equal(selected.id,'box');assert.equal(changes.length,0);assert(arcs.length>=4);
chart.setSelectedStyle({color:'#112233', width:3.2, fillColor:'#aabbcc', fillOpacity:0.35});await wait();
assert.equal(changes.at(-1).find(d=>d.id==='box').fillColor,'#aabbcc');
assert.equal(changes.at(-1).find(d=>d.id==='box').fillOpacity,0.35);
assert(fills.some(f=>f.color==='#aabbcc'&&f.alpha===0.35&&f.w>1&&f.h>1),'independent fill color and opacity are painted');
assert.equal(changes.at(-1).find(d=>d.id==='other').color,undefined);
chart.undo();await wait();assert.equal(changes.at(-1).find(d=>d.id==='box').color,undefined);
chart.redo();await wait();assert.equal(changes.at(-1).find(d=>d.id==='box').color,'#112233');
// Drag the first corner and check the second corner remains fixed.
let h=arcs.at(-4);p('pointerdown',h.x,h.y);p('pointermove',h.x-35,h.y-30);p('pointerup',h.x-35,h.y-30);await wait();let changed=changes.at(-1).find(d=>d.id==='box');assert.notEqual(changed.t1,box.t1);assert.notEqual(changed.p1,box.p1);assert.equal(changed.t2,box.t2);assert.equal(changed.p2,box.p2);assert.equal(changed.color,'#112233');assert.equal(changed.fillColor,'#aabbcc');
chart.setSelectedNote('Breakout setup');await wait();assert.equal(changes.at(-1).find(d=>d.id==='box').note,'Breakout setup');assert(texts.includes('Breakout setup'),'note is painted on drawing');
chart.undo();await wait();assert.equal(changes.at(-1).find(d=>d.id==='box').note,undefined);chart.redo();await wait();assert.equal(changes.at(-1).find(d=>d.id==='box').note,'Breakout setup');
chart.deleteSelected();await wait();assert.deepEqual(changes.at(-1).map(d=>d.id),['other']);assert.equal(selected,null);
chart.undo();await wait();assert.equal(changes.at(-1).length,2,'undo recovers the deleted drawing');
chart.clearDrawings();await wait();assert.deepEqual(changes.at(-1),[],'clear-all still removes everything');
chart.destroy();console.log('OK — select, resize, drawing text, undo/redo, single delete and clear-all');
