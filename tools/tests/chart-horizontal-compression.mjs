/** Horizontal zoom can compress beyond loaded history, with no invented candles. */
import assert from 'node:assert/strict';
import {JSDOM} from 'jsdom';
const dom=new JSDOM('<!doctype html><body></body>',{url:'http://phone.test'});
for(const k of ['window','document','navigator'])Object.defineProperty(globalThis,k,{value:dom.window[k],configurable:true});
globalThis.ResizeObserver=class{observe(){}disconnect(){}};let frames=[];window.requestAnimationFrame=fn=>(frames.push(fn),frames.length);window.cancelAnimationFrame=()=>{};
let fills=[];const raw={measureText:()=>({width:20}),getImageData:()=>({data:[0,0,0,255]}),fillRect:(...a)=>fills.push({color:raw.fillStyle,a})};dom.window.HTMLCanvasElement.prototype.getContext=()=>new Proxy(raw,{get:(o,k)=>o[k]??(()=>{}),set:(o,k,v)=>(o[k]=v,true)});
const {createChart}=await import('../../app/src/main/assets/remote/js/chart.js');const root=document.createElement('div');Object.defineProperties(root,{clientWidth:{value:900},clientHeight:{value:500}});document.body.append(root);
const chart=createChart(root);chart.setStyle({bull:'#00ee00',bear:'#ff0000'});const candles=Array.from({length:20},(_,i)=>({t:1700000000000+i*60000,o:100,c:101,h:102,l:99}));chart.update({symbol:'X',interval:'1',candles});const cv=root.querySelector('canvas');
function frame(){let q=frames;frames=[];fills=[];q.forEach(fn=>fn(window.performance.now()));}
function centres(){return fills.filter(f=>f.color==='#00ee00'&&f.a[2]>2&&f.a[3]>2).map(f=>f.a[0]+f.a[2]/2).sort((a,b)=>a-b)}
function slot(){const c=centres();assert(c.length>=2);return c.at(-1)-c.at(-2)}
const wheel=d=>{cv.dispatchEvent(new window.WheelEvent('wheel',{clientX:650,clientY:200,deltaY:d,cancelable:true}));frame()};
frame();const initial=slot();for(let i=0;i<10;i++)wheel(100);const compressed=slot();assert(compressed<initial*.5,`compression past the ${candles.length} loaded bars: ${initial} -> ${compressed}`);assert(centres().length<=candles.length,'no synthetic candles');
for(let i=0;i<10;i++)wheel(-100);assert(Math.abs(slot()-initial)<2,'opposite wheel zoom restores initial scale');
function pointer(type,x,y,id=1){const e=new window.MouseEvent(type,{button:0,clientX:x,clientY:y,bubbles:true});Object.defineProperty(e,'pointerId',{value:id});cv.dispatchEvent(e)}
pointer('pointerdown',400,490);for(let i=1;i<=80;i++){pointer('pointermove',400+i*.2,490);frame()}pointer('pointerup',416,490);frame();assert(slot()<initial,'small repeated axis-drag movements accumulate');
cv.dispatchEvent(new window.MouseEvent('dblclick',{clientX:400,clientY:200}));frame();const beforePinch=slot();pointer('pointerdown',200,200,1);pointer('pointerdown',700,200,2);for(let i=1;i<=150;i++){pointer('pointermove',200+i*.2,200,1);frame()}pointer('pointerup',230,200,1);pointer('pointerup',700,200,2);frame();assert(slot()<beforePinch-0.5,'sub-threshold touch movements accumulate into a pinch');chart.destroy();console.log('OK — horizontal wheel and fine axis drags compress beyond loaded candles and reverse');
