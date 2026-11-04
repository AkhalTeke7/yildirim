import assert from 'node:assert/strict';
import { JSDOM } from 'jsdom';
import { positionTrace } from '../../app/src/main/assets/remote/js/drawing/position-trace.js';

const sample=[{t:1000,h:105,l:95,c:101},{t:2000,h:98,l:94,c:96},{t:3000,h:99,l:94,c:97}];
const trace=(bars,start,entry=100,target=110,stop=90)=>positionTrace(bars,start,entry,target,stop,1000);
assert.equal(trace(sample,2000),null,'old touch before position does not activate it');
assert.equal(trace(sample,4000),null,'future position is not activated');
assert.deepEqual(trace(sample,1500),{touchTime:1500,priceTime:3000,price:97,closed:false});
assert.equal(trace([],1000),null);assert.equal(trace(sample,1000,NaN),null);
assert.equal(trace(sample.slice(1),1000),null,'missing history does not invent an entry touch');
const touched=sample.map((b,i)=>i===2?{...b,h:103,c:102}:b);
assert.deepEqual(trace(touched,2000),{touchTime:3000,priceTime:3000,price:102,closed:false});
const targetBar={t:4000,h:112,l:101,c:108};
const closed=trace([...touched,targetBar],2000);
assert.deepEqual(closed,{touchTime:3000,priceTime:4000,price:110,closed:true});
assert.deepEqual(trace([...touched,targetBar,{t:5000,h:120,l:90,c:95}],2000),closed,'closed target cannot follow later candles');
assert.deepEqual(trace([...touched,{t:4000,h:103,l:89,c:91}],2000),{touchTime:3000,priceTime:4000,price:90,closed:true});
assert.equal(trace([...touched,{t:4000,h:112,l:89,c:100}],2000).price,90,'ambiguous same candle picks stop');
assert.deepEqual(trace([...touched,{t:4000,h:111,l:89,c:100}],2000,100,90,110),{touchTime:3000,priceTime:4000,price:110,closed:true},'short stop first when both hit');
assert.equal(trace([...touched,targetBar],2000,100,120,90).closed,false,'editing target recalculates outcome');
assert.deepEqual(trace([...touched,{t:4000,h:101,l:89,c:90}],2000,100,90,110),{touchTime:3000,priceTime:4000,price:90,closed:true},'short target');
assert.deepEqual(trace([...touched,{t:4000,h:111,l:99,c:110}],2000,100,90,110),{touchTime:3000,priceTime:4000,price:110,closed:true},'short stop');
assert.deepEqual(trace([{t:1000,h:111,l:99,c:105}],1000),{touchTime:1000,priceTime:1000,price:110,closed:true},'entry and target in one bar');
assert.deepEqual(trace([...touched,{t:9000,h:120,l:115,c:118}],2000),{touchTime:3000,priceTime:9000,price:110,closed:true},'gap beyond target assumes level price');
assert.equal(trace([{t:1000,h:112,l:108,c:110},...sample.slice(1)],1000),null,'target before entry does not close');

const dom=new JSDOM('<!doctype html><body></body>',{url:'http://phone.test'});
for(const key of ['window','document','navigator'])Object.defineProperty(globalThis,key,{value:dom.window[key],configurable:true});
globalThis.ResizeObserver=class {observe(){} disconnect(){}};
window.requestAnimationFrame=fn=>window.setTimeout(fn,1);window.cancelAnimationFrame=window.clearTimeout;
let fills=[], strokes=[], path=[], dash=[], stack=[];
const raw={fillStyle:'',strokeStyle:'',globalAlpha:1,lineWidth:1,
  measureText:()=>({width:40}),getImageData:()=>({data:[0,0,0,255]}),
  fillRect(x,y,w,h){fills.push({x,y,w,h,color:this.fillStyle,alpha:this.globalAlpha})},
  beginPath(){path=[]}, moveTo(x,y){path.push(['M',x,y])}, lineTo(x,y){path.push(['L',x,y])},
  setLineDash(a){dash=[...a]}, stroke(){strokes.push({path:structuredClone(path),color:this.strokeStyle,dash:[...dash]})},
  save(){stack.push({fillStyle:this.fillStyle,strokeStyle:this.strokeStyle,globalAlpha:this.globalAlpha,lineWidth:this.lineWidth,dash:[...dash]})},
  restore(){const s=stack.pop();if(s){Object.assign(this,s);dash=s.dash}},
};
const ctx=new Proxy(raw,{get:(o,k)=>o[k]??(()=>{}),set:(o,k,v)=>{o[k]=v;return true}});
dom.window.HTMLCanvasElement.prototype.getContext=()=>ctx;dom.window.HTMLCanvasElement.prototype.setPointerCapture=()=>{};
const {createChart}=await import('../../app/src/main/assets/remote/js/chart.js');
const root=document.createElement('div');Object.defineProperties(root,{clientWidth:{value:900},clientHeight:{value:500}});document.body.append(root);
const chart=createChart(root,{}), canvas=root.querySelector('canvas');
const wait=()=>new Promise(r=>setTimeout(r,35));
function p(type,x,y){const e=new window.MouseEvent(type,{button:0,clientX:x,clientY:y,bubbles:true});Object.defineProperty(e,'pointerId',{value:1});canvas.dispatchEvent(e)}
const start=1700000000000, step=60000;
const bars=Array.from({length:300},(_,i)=>({t:start+i*step,o:95,c:95,h:i<280?110:99,l:i<280?90:98}));
const long={id:'long',tool:'long',t1:bars[280].t,t2:bars[295].t,p1:100,p2:108,stopPrice:94,color:'#123456'};
chart.update({symbol:'XAUUSD',interval:'1',candles:bars});chart.setDrawings([long]);await wait();
const neutral=fills.filter(f=>f.color==='#676a6e');assert(neutral.length>=2,'neutral reward and risk fills');
assert(!fills.some(f=>f.color==='#22a86d'||f.color==='#e34f57'),'not coloured before hover');
const arrow=()=>strokes.findLast(s=>s.color==='#ffffff' && s.dash.join(',')==='4,4');
assert(!arrow(),'no arrow before entry is touched');
const reward=neutral.at(-2), risk=neutral.at(-1), x=reward.x+reward.w/2, y=risk.y+risk.h/2;
// No perimeter: the only stroke in the chosen color is the entry line.
const border=strokes.filter(s=>s.color==='#123456');assert(border.some(s=>s.path.length===2));
assert(border.every(s=>s.path.length<=2),'position has no enclosing border');
fills=[];p('pointermove',x,y);await wait();
assert(fills.some(f=>f.color==='#22a86d')&&fills.some(f=>f.color==='#e34f57'),'hover shows risk/reward colors');
p('pointerdown',x,y);p('pointerup',x,y);p('pointermove',100,40);await wait();fills=[];
chart.redraw();await wait();assert(fills.some(f=>f.color==='#22a86d')&&fills.some(f=>f.color==='#e34f57'),'selected position keeps colors after hover leaves');
// An observed touch activates the trace; current candle price is used as endpoint.
const after=bars.map((b,i)=>i===285?{...b,h:101}:i===299?{...b,c:102,h:103}:b);
strokes=[];fills=[];chart.update({symbol:'XAUUSD',interval:'1',candles:after});await wait();
assert(arrow(),'dashed arrow appears after touch');assert(fills.some(f=>f.color==='#20242a'&&f.h>0),'entry-to-price area is shaded');
const firstEnd=arrow().path.at(-1);
const next=[...after,{t:start+300*step,o:102,c:93,h:103,l:92}];
strokes=[];chart.update({symbol:'XAUUSD',interval:'1',candles:next});await wait();
assert(arrow(),'trace stays visible on the next candle');const nextEnd=arrow().path.at(-1);
assert.notEqual(nextEnd[2],firstEnd[2],'arrow moves to stop when hit');
const later=next.map((b,i)=>i===300?{...b,c:99}:b);
strokes=[];chart.update({symbol:'XAUUSD',interval:'1',candles:later});await wait();
assert.equal(arrow().path.at(-1)[2],nextEnd[2],'closed endpoint is not overridden by animated live price');
strokes=[];chart.setDrawings([{...long,stopPrice:91}]);await wait();
assert.notEqual(arrow().path.at(-1)[2],nextEnd[2],'changing the stop invalidates the trace cache');
// Short positions follow the same touch and hover rules with reversed levels.
chart.setDrawings([{...long,id:'short',tool:'short',p2:94,stopPrice:108}]);
p('pointermove',100,40);fills=[];strokes=[];await wait();
const shortNeutral=fills.filter(f=>f.color==='#676a6e');assert(shortNeutral.length>=2);assert(arrow(),'short position also tracks live price');
const shortReward=shortNeutral.at(-2);fills=[];
p('pointermove',shortReward.x+shortReward.w/2,shortReward.y+shortReward.h/2);await wait();
assert(fills.some(f=>f.color==='#22a86d')&&fills.some(f=>f.color==='#e34f57'),'short hover shows both colors');
p('pointermove',100,40);fills=[];await wait();assert(!fills.some(f=>f.color==='#22a86d'||f.color==='#e34f57'),'hover colors clear when not selected');
chart.destroy();console.log('OK — entry-touch trace, live arrow, hover/selection colors and borderless positions');
