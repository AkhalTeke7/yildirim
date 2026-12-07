import assert from 'node:assert/strict';
import { JSDOM } from 'jsdom';
import { editDrawing, positionLevels, positionRatio } from '../../app/src/main/assets/remote/js/drawing/geometry.js';
import { drawingBounds, resizeGroup, duplicateDrawings } from '../../app/src/main/assets/remote/js/drawing/groups.js';
import { sameDrawings } from '../../app/src/main/assets/remote/js/drawing/history.js';

const long = {id:'l',tool:'long',t1:100,t2:200,p1:100,p2:110,stopPrice:95};
const short = {id:'s',tool:'short',t1:100,t2:200,p1:100,p2:90,stopPrice:105};
assert.deepEqual(positionLevels('long',100,90,1),{p2:110,stopPrice:90});
assert.deepEqual(positionLevels('short',100,110,1),{p2:90,stopPrice:110});
assert.deepEqual(positionLevels('long',100,100,5),{p2:105,stopPrice:95});
assert.equal(positionRatio(long),2);assert.equal(positionRatio({...long,stopPrice:100}),null);
assert.equal(editDrawing(long,'position-target',{t:100,p:100},{t:100,p:115}).p2,115);
assert.equal(editDrawing(short,'position-stop',{t:100,p:100},{t:100,p:110}).stopPrice,110);
assert(editDrawing(long,'position-stop',{t:100,p:100},{t:100,p:120}).stopPrice < 100);
assert(editDrawing(short,'position-target',{t:100,p:100},{t:100,p:120}).p2 < 100);
assert.deepEqual(editDrawing(long,'position-entry',{t:100,p:100},{t:100,p:102}),{...long,p1:102}); // entry handle changes only entry price
assert.deepEqual(editDrawing(long,'move',{t:100,p:100},{t:110,p:102}),{...long,t1:110,t2:210,p1:102,p2:112,stopPrice:97});
assert.equal(editDrawing(long,'position-end',{t:100,p:100},{t:250,p:102}).t2,250);
for (const d of [long, short]) for (const level of ['target','stop']) for (const edge of ['start','end']) {
 const next=editDrawing(d,`position-${level}-${edge}`,{t:100,p:100},{t:150,p:level==='target'?d.p2+(d.tool==='long'?2:-2):d.stopPrice+(d.tool==='long'?-2:2)});
 assert.equal(next[edge==='start'?'t1':'t2'],150);
 assert.notEqual(next[level==='target'?'p2':'stopPrice'],d[level==='target'?'p2':'stopPrice']);
 assert.equal(next.p1,d.p1);
}
const bounds=drawingBounds([long,short]);assert.deepEqual(bounds,{minT:100,maxT:200,minP:90,maxP:110});
const resized=resizeGroup([long,short],bounds,'group-top',{t:0,p:130});
assert.equal(resized[0].p1,110);assert.equal(resized[0].p2,130);assert.equal(resized[0].stopPrice,100);
assert(!sameDrawings([long],[{...long,stopPrice:96}]));
const clone=duplicateDrawings([{...long,groupId:'g'}, {...short,groupId:'g'}],(()=>{let id=0;return()=>`copy${++id}`})());
assert.equal(clone[0].stopPrice,95);assert.notEqual(clone[0].id,'l');assert.equal(clone[0].groupId,clone[1].groupId);

const dom=new JSDOM('<!doctype html><body></body>',{url:'http://phone.test'});
for(const k of ['window','document','navigator'])Object.defineProperty(globalThis,k,{value:dom.window[k],configurable:true});
globalThis.ResizeObserver=class{observe(){} disconnect(){}};
window.requestAnimationFrame=fn=>window.setTimeout(fn,1);window.cancelAnimationFrame=window.clearTimeout;
let texts=[],arcs=[],fills=[],textPaint=[];
const raw={measureText:()=>({width:40}),getImageData:()=>({data:[0,0,0,255]}),fillText:s=>{texts.push(s);textPaint.push({text:s,color:raw.fillStyle});},arc:(x,y)=>arcs.push({x,y}),fillRect:(x,y,w,h)=>fills.push({x,y,w,h,color:raw.fillStyle})};
const ctx=new Proxy(raw,{get:(o,k)=>o[k]??(()=>{}),set:(o,k,v)=>{o[k]=v;return true}});
dom.window.HTMLCanvasElement.prototype.getContext=()=>ctx;dom.window.HTMLCanvasElement.prototype.setPointerCapture=()=>{};
const {createChart}=await import('../../app/src/main/assets/remote/js/chart.js');
const root=document.createElement('div');Object.defineProperties(root,{clientWidth:{value:900},clientHeight:{value:500}});document.body.append(root);
let changes=[],selected=null,tools=[];const chart=createChart(root,{onDrawingsChange:d=>changes.push(structuredClone(d)),onSelectionChange:d=>selected=d,onToolChange:t=>tools.push(t)});
const canvas=root.querySelector('canvas');const wait=()=>new Promise(r=>setTimeout(r,30));
function p(type,x,y){const e=new window.MouseEvent(type,{button:0,clientX:x,clientY:y,bubbles:true});Object.defineProperty(e,'pointerId',{value:1});canvas.dispatchEvent(e)}
const candles=Array.from({length:300},(_,i)=>({t:1700000000000+i*60000,o:100,c:100,h:110,l:90}));
chart.update({symbol:'XAUUSD',interval:'1',candles});await wait();
chart.setTool('long');p('pointerdown',220,220);p('pointermove',420,160);p('pointerup',420,160);await wait();
let saved=changes.at(-1)[0];assert.equal(saved.tool,'long');assert(saved.stopPrice<saved.p1 && saved.p1<saved.p2);
assert.equal(selected.id,saved.id,'drag placement selected');
p('pointermove',50,50);p('pointerdown',50,50);p('pointerup',50,50);await wait();
assert(fills.some(f=>f.color==='#22a86d'),'unselected position tints the target zone');
assert(fills.some(f=>f.color==='#e34f57'),'unselected position tints the stop zone');
assert(!fills.some(f=>f.color==='#676a6e'),'position zones are not one neutral gray');
chart.setTool('none');p('pointerdown',320,220);p('pointerup',320,220);await wait();assert.equal(selected.id,saved.id);
assert(texts.some(x=>x.startsWith('Entry '))&&texts.some(x=>x.startsWith('Target '))&&texts.some(x=>x.startsWith('Stop '))&&texts.some(x=>x.includes('R:R')));
assert(fills.some(f=>f.color==='#22a86d')&&fills.some(f=>f.color==='#e34f57'),'selected reward and risk zones retain their separate colors');
// A position exposes all four corners plus edge midpoints, without painted dots.
for (const background of ['#f0f0f0','#101010']) {
  arcs.length=0;fills.length=0;textPaint.length=0;chart.setStyle({background});await wait();
  assert.equal(arcs.length,0,'resize targets are not painted as visible dots');assert.equal(chart.handlePoints().length,8,'all corners and edge midpoints remain available');
  for(const prefix of ['Target ','Entry ','Stop ']) assert(textPaint.some(x=>x.text.startsWith(prefix)&&x.color==='#ffffff'),'position labels have readable white text');
  assert(fills.filter(f=>f.color==='#20242a').length>=3,'labels have opaque high-contrast backgrounds');
}
const targetHandle=chart.handlePoints().find(h=>h.part==='position-target');
p('pointerdown',targetHandle.x,targetHandle.y);p('pointermove',targetHandle.x,targetHandle.y-25);p('pointerup',targetHandle.x,targetHandle.y-25);await wait();
assert(changes.at(-1)[0].p2>saved.p2);saved=changes.at(-1)[0];
// Move from the selected fill area, well away from every edge/legacy handle.
const areaHandles=chart.handlePoints();const startHandle=areaHandles.find(h=>h.part==='position-start'),endHandle=areaHandles.find(h=>h.part==='position-end');
const entryHandle=startHandle,targetPoint=areaHandles.find(h=>h.part==='position-target');
const areaX=(startHandle.x+endHandle.x)/2,areaY=(entryHandle.y+targetPoint.y)/2;
const interiorBefore=changes.at(-1)[0];p('pointerdown',areaX,areaY);p('pointermove',areaX,areaY-24);p('pointerup',areaX,areaY-24);await wait();
const interiorAfter=changes.at(-1)[0];assert.equal(['t1','t2','p1','p2','stopPrice'].filter(key=>interiorAfter[key]!==interiorBefore[key]).length,3,'position body drag translates all three price levels');
saved=interiorAfter;
for (const part of ['position-target-start','position-target-end','position-stop-start','position-stop-end']) {
 const h=chart.handlePoints().find(h=>h.part===part), before=structuredClone(changes.at(-1)[0]);
 p('pointerdown',h.x,h.y);p('pointermove',h.x+16,h.y+(part.includes('target')?-16:16));p('pointerup',h.x+16,h.y+(part.includes('target')?-16:16));await wait();
 const after=changes.at(-1)[0];
 assert.notEqual(after[part.endsWith('start')?'t1':'t2'],before[part.endsWith('start')?'t1':'t2'],'corner resizes time');
 assert.notEqual(after[part.includes('target')?'p2':'stopPrice'],before[part.includes('target')?'p2':'stopPrice'],'corner resizes price too');
 assert.equal(after.p1,before.p1,'corner never moves entry');
}
saved=changes.at(-1)[0];

assert.equal(chart.setSelectedPosition({entry:100,target:90,stop:95}),false);
assert(chart.setSelectedPosition({entry:100,target:112,stop:96}));await wait();
assert.equal(changes.at(-1)[0].stopPrice,96);assert(texts.some(x=>x.includes('R:R 3.00')));chart.undo();await wait();assert.equal(changes.at(-1)[0].stopPrice,saved.stopPrice);
chart.toggleSelectedLock();await wait();assert.equal(chart.setSelectedPosition({entry:100,target:112,stop:96}),false);
chart.setTool('short');const count=changes.length;p('pointerdown',240,210);p('pointerup',240,210);await wait();
assert.equal(changes.length,count+1,'one click places short');const placed=changes.at(-1).at(-1);
assert.equal(placed.tool,'short');assert(placed.p2<placed.p1 && placed.p1<placed.stopPrice);
assert(Math.abs(positionRatio(placed)-1)<1e-9);assert.equal(placed.t2-placed.t1,14*60000);assert.equal(selected.id,placed.id,'placed position is selected for editing');
chart.setTool('long');let unchanged=changes.length;p('pointerdown',300,180);p('pointercancel',300,180);await wait();assert.equal(changes.length,unchanged,'cancelled position is not saved');
chart.setTool('long');p('pointerdown',300,180);p('pointerup',300,180);await wait();
const clickedLong=changes.at(-1).at(-1);assert.equal(clickedLong.tool,'long');assert(Math.abs(positionRatio(clickedLong)-1)<1e-9);
assert.equal(selected.id,clickedLong.id);assert.equal(tools.at(-1),'none','tool returns to cursor after placement');assert(chart.setSelectedPosition({entry:100,target:112,stop:96}),'placed position can be edited immediately');
chart.setTool('short');unchanged=changes.length;
function multi(type,id,x,y){const e=new window.MouseEvent(type,{button:0,clientX:x,clientY:y,bubbles:true});Object.defineProperty(e,'pointerId',{value:id});canvas.dispatchEvent(e)}
multi('pointerdown',1,300,180);multi('pointerdown',2,400,180);multi('pointerup',1,300,180);multi('pointerup',2,400,180);await wait();assert.equal(changes.length,unchanged,'pinch cancels position draft');
chart.update({symbol:'XAUUSD',interval:'3',candles});await wait();assert.equal(changes.at(-1).at(-1).stopPrice,96);
chart.destroy();console.log('OK — long/short levels, drag handles, locking, group resize, history and canvas placement');
