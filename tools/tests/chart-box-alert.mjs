/**
 * Tapping a drawing opens its menu: a rectangle reports its box, a horizontal
 * level reports its price, and a vertical level reports its time — the last one
 * is a different kind of alert (a clock, not a quote).
 */
import assert from 'node:assert/strict';
import {JSDOM} from 'jsdom';
const dom=new JSDOM('<!doctype html><body></body>',{url:'http://phone.test'});
for(const k of ['window','document','navigator']) Object.defineProperty(globalThis,k,{value:dom.window[k],configurable:true});
globalThis.ResizeObserver=class{observe(){}disconnect(){}};
window.requestAnimationFrame=fn=>window.setTimeout(fn,1);window.cancelAnimationFrame=window.clearTimeout;
const fills=[]; const raw={measureText:()=>({width:30}),getImageData:()=>({data:[0,0,0,255]}),fillRect(x,y,w,h){fills.push({x,y,w,h,color:this.fillStyle})}};
dom.window.HTMLCanvasElement.prototype.getContext=()=>new Proxy(raw,{get:(o,k)=>o[k]??(()=>{}),set:(o,k,v)=>(o[k]=v,true)});
dom.window.HTMLCanvasElement.prototype.setPointerCapture=()=>{};
const {createChart,timeAlertLabel}=await import('../../app/src/main/assets/remote/js/chart.js');
const root=document.createElement('div');Object.defineProperties(root,{clientWidth:{value:900},clientHeight:{value:500}});document.body.append(root);
const boxes=[];const levels=[];const boxPoints=[];const levelPoints=[];const chart=createChart(root,{onBoxAlert:(box,point)=>{boxes.push(box);boxPoints.push(point)},onLevel:(level,point)=>{levels.push(level);levelPoints.push(point)}});const canvas=root.querySelector('canvas');
const bars=Array.from({length:100},(_,i)=>({t:1700000000000+i*60000,o:100,c:101,h:110,l:90,v:1}));
const wait=()=>new Promise(r=>setTimeout(r,35));
function pointer(type,x,y){const e=new window.MouseEvent(type,{button:0,clientX:x,clientY:y,bubbles:true});Object.defineProperty(e,'pointerId',{value:1});canvas.dispatchEvent(e)}
function clickBox(rect){const x=rect.x+rect.w/2,y=rect.y+rect.h/2;pointer('pointerdown',x,y);pointer('pointerup',x,y)}
chart.update({symbol:'XAUUSD',interval:'1',candles:bars});chart.setDrawings([{id:'r',tool:'rect',t1:bars[70].t,t2:bars[80].t,p1:105,p2:95,fillColor:'#123456',fillOpacity:.2}]);await wait();

// The first tap selects a new drawing; a second deliberate tap opens its menu.
let rect=fills.findLast(f=>f.color==='#123456');assert(rect&&rect.w>0);clickBox(rect);
assert.equal(boxes.length,0,'first tap selects the box without opening its menu');
clickBox(rect);
const drawn=boxes.pop();
assert.deepEqual(boxPoints.pop(),{x:rect.x+rect.w/2,y:rect.y+rect.h/2},'box menus receive the actual chart-local interaction point');
assert.deepEqual({top:drawn.top,bottom:drawn.bottom,source:drawn.source,id:drawn.id,tool:drawn.tool},
  {top:105,bottom:95,source:'drawing',id:'r',tool:'rect'});
assert.equal(levels.length,0,'a box is not a level');

// An indicator box is still a box, but owns no drawing.
fills.length=0;chart.setDrawings([]);chart.setInsights({boxes:[{leftTime:bars[70].t,rightTime:bars[80].t,top:104,bottom:96,fill:'#abcdef',fillAlpha:.2}]});await wait();
rect=fills.findLast(f=>f.color==='#abcdef');assert(rect&&rect.w>0);clickBox(rect);
const indicator=boxes.pop();
assert.deepEqual({top:indicator.top,bottom:indicator.bottom,source:indicator.source,id:indicator.id},
  {top:104,bottom:96,source:'indicator',id:null});

// Empty space answers with nothing at all — no phantom menu.
chart.setInsights(null);await wait();
pointer('pointerdown',10,10);pointer('pointerup',10,10);
assert.equal(boxes.length,0,'empty space opens no box menu');
assert.equal(levels.length,0,'empty space opens no level menu');

// A horizontal level is a price alert. The first tap selects it; the second
// deliberate tap opens its menu, matching the drawing-box interaction above.
chart.setDrawings([{id:'h1',tool:'h',t1:bars[60].t,t2:bars[60].t,p1:104,p2:104}]);
chart.setInsights(null);await wait();
const hPoint=chart.drawingPoint('h1');assert(hPoint,'the level reports a screen position for its menu');
pointer('pointerdown',hPoint.x,hPoint.y);pointer('pointerup',hPoint.x,hPoint.y);
assert.equal(levels.length,0,'the first tap selects the level without opening its menu');
assert.equal(chart.findDrawing('h1').id,'h1');
pointer('pointerdown',hPoint.x,hPoint.y);pointer('pointerup',hPoint.x,hPoint.y);
assert.deepEqual(levels.pop(),{kind:'horizontal',price:104,id:'h1',tool:'h',locked:false});
assert.deepEqual(levelPoints.pop(),hPoint,'level menus receive the actual chart-local interaction point');

// A vertical level is a different kind: it carries the moment, not a price.
chart.setDrawings([{id:'v1',tool:'v',t1:bars[70].t,t2:bars[70].t,p1:100,p2:100}]);
await wait();
const vPoint=chart.drawingPoint('v1');
pointer('pointerdown',vPoint.x,vPoint.y);pointer('pointerup',vPoint.x,vPoint.y);
assert.equal(levels.length,0,'the first tap selects a vertical level');
pointer('pointerdown',vPoint.x,vPoint.y);pointer('pointerup',vPoint.x,vPoint.y);
const vertical=levels.pop();
assert.deepEqual(levelPoints.pop(),vPoint,'vertical-level menus preserve their chart-local tap position');
assert.equal(vertical.kind,'vertical');
assert.equal(vertical.time,bars[70].t,'a vertical level reports its time');
assert.equal(vertical.price,undefined,'and never pretends to have a price');
assert.equal(timeAlertLabel(bars[70].t,'1').length>0,true);

// Dragging from a drawing is a pan, not a menu.
levels.length=0;
pointer('pointerdown',vPoint.x,vPoint.y);pointer('pointermove',vPoint.x+60,vPoint.y+20);pointer('pointerup',vPoint.x+60,vPoint.y+20);
assert.equal(levels.length,0,'dragging pans instead of opening the menu');

// Armed time alerts are painted as vertical rules, with their clock label.
const labels=[];
dom.window.HTMLCanvasElement.prototype.getContext=function(){
  if(!this.__ctx){const c={measureText:()=>({width:30}),fillText:(v)=>labels.push(v)};this.__ctx=new Proxy(c,{get:(o,k)=>o[k]??(()=>{}),set:(o,k,v)=>(o[k]=v,true)});}
  return this.__ctx;
};
const secondRoot=document.createElement('div');Object.defineProperties(secondRoot,{clientWidth:{value:900},clientHeight:{value:500}});document.body.append(secondRoot);
const second=createChart(secondRoot,{});
second.update({symbol:'XAUUSD',interval:'1',candles:bars});
second.setTimeAlerts([{id:'t1',triggerTime:bars[85].t,label:'London open'}]);
await wait();
assert(labels.some((text)=>String(text).includes('London open')),'an armed time alert is labelled on the chart');

// Menu actions address one drawing without disturbing a multi-selection.
second.setDrawings([
  {id:'a',tool:'v',t1:bars[70].t,t2:bars[70].t,p1:100,p2:100},
  {id:'b',tool:'v',t1:bars[75].t,t2:bars[75].t,p1:100,p2:100},
]);
second.setSelectionById('a');
second.setSelectionById('b');
assert.equal(second.deleteDrawingById('a'),true);
assert.equal(second.findDrawing('a'),null);
assert(second.findDrawing('b'),'the other drawing survives');
assert.equal(second.toggleLockById('b'),true);
assert.equal(second.findDrawing('b').locked,true);
assert.equal(second.setNoteById('b','sweep high'),true);
assert.equal(second.findDrawing('b').note,'sweep high');

chart.destroy();second.destroy();
console.log('OK — box and level hit testing, vertical levels as time alerts, and per-drawing menu actions');
