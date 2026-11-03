import assert from 'node:assert/strict';
import { JSDOM } from 'jsdom';
import { tableLayout } from '../../app/src/main/assets/remote/js/pine-table-layout.js';
const grid=tableLayout({merges:[{startColumn:0,startRow:0,endColumn:1,endRow:1},{startColumn:-1,startRow:0,endColumn:2,endRow:0}]},3,2);
assert(grid.covered(1,1)); assert(!grid.covered(0,0)); assert(grid.hideVertical(1,1)); assert(grid.hideHorizontal(0,1));
assert(!grid.hideHorizontal(2,1));
const dom=new JSDOM('<!doctype html><body></body>',{url:'http://phone.test'});
for(const key of ['window','document','navigator'])Object.defineProperty(globalThis,key,{value:dom.window[key],configurable:true});
globalThis.ResizeObserver=class {observe(){} disconnect(){}};
window.requestAnimationFrame=fn=>window.setTimeout(fn,1); window.cancelAnimationFrame=window.clearTimeout;
let strokes=[], fills=[], texts=[], path=[], stack=[];
const raw={fillStyle:'',strokeStyle:'',globalAlpha:1,lineWidth:1,
  measureText:()=>({width:20}),getImageData:()=>({data:[0,0,0,255]}),
  fillRect(x,y,w,h){fills.push({x,y,w,h,color:this.fillStyle,alpha:this.globalAlpha})},
  fillText(text,x,y){texts.push({text,x,y,color:this.fillStyle})},
  beginPath(){path=[]},moveTo(x,y){path.push(['M',x,y])},lineTo(x,y){path.push(['L',x,y])},
  stroke(){strokes.push({path:structuredClone(path),color:this.strokeStyle})},
  save(){stack.push({fillStyle:this.fillStyle,strokeStyle:this.strokeStyle,globalAlpha:this.globalAlpha,lineWidth:this.lineWidth})},
  restore(){const s=stack.pop();if(s)Object.assign(this,s)},
};
const ctx=new Proxy(raw,{get:(o,k)=>o[k]??(()=>{}),set:(o,k,v)=>{o[k]=v;return true}});
dom.window.HTMLCanvasElement.prototype.getContext=()=>ctx;
const {createChart}=await import('../../app/src/main/assets/remote/js/chart.js');
const root=document.createElement('div');Object.defineProperties(root,{clientWidth:{value:900},clientHeight:{value:500}});document.body.append(root);
const chart=createChart(root,{}); const wait=()=>new Promise(r=>setTimeout(r,35));
const bars=Array.from({length:100},(_,i)=>({t:1700000000000+i*60000,o:95,c:95,h:100,l:90}));
bars[99].t += 72 * 60 * 60 * 1000; // Last two bars straddle a market closure.
chart.update({symbol:'XAUUSD',interval:'1',candles:bars});await wait();
strokes=[]; fills=[]; texts=[];
chart.setInsights({boxes:[{leftTime:bars[90].t,rightTime:bars[99].t+30*60000,top:99,bottom:91,fill:'#ed4567',fillAlpha:0.3,border:'#123456',text:'Bull OB B | 75\nfresh',textColor:'#fefefe'}]});await wait();
const textRows=texts.filter(t=>t.color==='#fefefe');
assert.deepEqual(textRows.map(t=>t.text),['Bull OB B | 75','fresh']);
assert(textRows.every(t=>t.x < 900), 'box text stays inside the visible plot when the right edge is offscreen');
const rect=fills.find(f=>f.color==='#ed4567');
assert(rect && rect.w>200 && rect.h>20, 'box paints past final candle');
chart.destroy(); console.log('OK — Pine box label, multiline text, color and future extension');
