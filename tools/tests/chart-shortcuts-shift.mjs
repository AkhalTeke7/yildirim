import assert from 'node:assert/strict';
import { JSDOM } from 'jsdom';
const dom = new JSDOM('<!doctype html><body></body>', {url:'http://phone.test'});
for (const key of ['window','document','navigator']) Object.defineProperty(globalThis,key,{value:dom.window[key],configurable:true});
globalThis.ResizeObserver = class { observe() {} disconnect() {} };
window.requestAnimationFrame = fn => window.setTimeout(fn,1); window.cancelAnimationFrame = window.clearTimeout;
const ctx = new Proxy({measureText:()=>({width:40})},{get:(o,k)=>o[k]??(()=>{}),set:(o,k,v)=>{o[k]=v;return true}});
window.HTMLCanvasElement.prototype.getContext=()=>ctx;
window.HTMLCanvasElement.prototype.setPointerCapture=()=>{};
const {createChart}=await import('../../app/src/main/assets/remote/js/chart.js');
const root=document.createElement('div'); Object.defineProperties(root,{clientWidth:{value:900},clientHeight:{value:500}}); document.body.append(root);
let changes=[]; const chart=createChart(root,{onDrawingsChange:d=>changes.push(structuredClone(d))});
const cv=root.querySelector('canvas'); const wait=()=>new Promise(r=>setTimeout(r,20));
function point(type,x,y,shift=false) {const e=new window.MouseEvent(type,{button:0,clientX:x,clientY:y,shiftKey:shift,bubbles:true});Object.defineProperty(e,'pointerId',{value:1});cv.dispatchEvent(e);}
const bars=Array.from({length:300},(_,i)=>({t:1700000000000+i*60000,o:100,c:100,h:110,l:90,v:0}));
chart.update({symbol:'TEST',interval:'1',candles:bars}); await wait();
for (const tool of ['trend','ray','line']) {
 chart.setTool(tool); point('pointerdown',300,160);point('pointermove',450,260,true);point('pointerup',450,260,true);await wait();
 const d=changes.at(-1).at(-1);assert.equal(d.tool,tool);assert.equal(d.p1,d.p2,`${tool} horizontal`);assert.notEqual(d.t1,d.t2);
}
chart.setTool('trend');point('pointerdown',300,160);point('pointerup',300,160);point('pointermove',450,260,true);point('pointerdown',450,260,true);point('pointerup',450,260,true);await wait();
assert.equal(changes.at(-1).at(-1).p1,changes.at(-1).at(-1).p2,'two clicks lock horizontally');
chart.setTool('trend');point('pointerdown',300,160);point('pointermove',450,260,false);point('pointerup',450,260,false);await wait();
assert.notEqual(changes.at(-1).at(-1).p1,changes.at(-1).at(-1).p2,'without Shift drawing is free');
cv.dispatchEvent(new window.KeyboardEvent('keydown',{key:'ف',code:'KeyT',altKey:true,bubbles:true,cancelable:true}));assert.equal(chart.getTool(),'trend','physical keyboard layout works');
chart.destroy();console.log('OK — Shift drag and two-click lines; unrestricted draw; Alt shortcut with non-English layout');
