/** Box-alert hit tests cover manual rectangles and indicator-generated boxes. */
import assert from 'node:assert/strict';
import {JSDOM} from 'jsdom';
const dom=new JSDOM('<!doctype html><body></body>',{url:'http://phone.test'});
for(const k of ['window','document','navigator']) Object.defineProperty(globalThis,k,{value:dom.window[k],configurable:true});
globalThis.ResizeObserver=class{observe(){}disconnect(){}};
window.requestAnimationFrame=fn=>window.setTimeout(fn,1);window.cancelAnimationFrame=window.clearTimeout;
const fills=[]; const raw={measureText:()=>({width:30}),getImageData:()=>({data:[0,0,0,255]}),fillRect(x,y,w,h){fills.push({x,y,w,h,color:this.fillStyle})}};
dom.window.HTMLCanvasElement.prototype.getContext=()=>new Proxy(raw,{get:(o,k)=>o[k]??(()=>{}),set:(o,k,v)=>(o[k]=v,true)});
dom.window.HTMLCanvasElement.prototype.setPointerCapture=()=>{};
const {createChart}=await import('../../app/src/main/assets/remote/js/chart.js');
const root=document.createElement('div');Object.defineProperties(root,{clientWidth:{value:900},clientHeight:{value:500}});document.body.append(root);
const hits=[];const chart=createChart(root,{onBoxAlert:box=>hits.push(box)});const canvas=root.querySelector('canvas');
const bars=Array.from({length:100},(_,i)=>({t:1700000000000+i*60000,o:100,c:101,h:110,l:90,v:1}));
const wait=()=>new Promise(r=>setTimeout(r,35));
function pointer(type,x,y){const e=new window.MouseEvent(type,{button:0,clientX:x,clientY:y,bubbles:true});Object.defineProperty(e,'pointerId',{value:1});canvas.dispatchEvent(e)}
function clickBox(rect){const x=rect.x+rect.w/2,y=rect.y+rect.h/2;pointer('pointerdown',x,y);pointer('pointerup',x,y)}
chart.update({symbol:'XAUUSD',interval:'1',candles:bars});chart.setDrawings([{id:'r',tool:'rect',t1:bars[70].t,t2:bars[80].t,p1:105,p2:95,fillColor:'#123456',fillOpacity:.2}]);await wait();
let rect=fills.findLast(f=>f.color==='#123456');assert(rect&&rect.w>0);chart.setBoxAlertMode(true);clickBox(rect);
assert.deepEqual(hits.pop(),{top:105,bottom:95,source:'drawing'});
fills.length=0;chart.setDrawings([]);chart.setInsights({boxes:[{leftTime:bars[70].t,rightTime:bars[80].t,top:104,bottom:96,fill:'#abcdef',fillAlpha:.2}]});await wait();
rect=fills.findLast(f=>f.color==='#abcdef');assert(rect&&rect.w>0);chart.setBoxAlertMode(true);clickBox(rect);
assert.deepEqual(hits.pop(),{top:104,bottom:96,source:'indicator'});
chart.setBoxAlertMode(true);pointer('pointerdown',10,10);pointer('pointerup',10,10);assert.equal(hits.pop(),null,'miss keeps selection mode and reports no box');
chart.destroy();console.log('OK — box alert hit testing for drawn and indicator boxes');
