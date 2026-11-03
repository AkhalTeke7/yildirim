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
chart.update({symbol:'XAUUSD',interval:'1',candles:bars});await wait();
strokes=[]; fills=[]; texts=[];
chart.setInsights({tables:[{position:'top_left',columns:3,rows:2,border:'#aabbcc',merges:[{startColumn:0,startRow:0,endColumn:1,endRow:1}],cells:[
  {column:0,row:0,text:'Header',color:'#ffffff',background:'#ff0000',backgroundAlpha:0.5},
  {column:1,row:0,text:'Hidden1',color:'#fff',background:'#00ff00'},
  {column:0,row:1,text:'Hidden2',color:'#fff'},
  {column:2,row:0,text:'Visible',color:'#fff'},
]}]});await wait();
assert(texts.some(t=>t.text==='Header')); assert(texts.some(t=>t.text==='Visible'));
assert(!texts.some(t=>t.text==='Hidden1'||t.text==='Hidden2'));
const red=fills.find(f=>f.color==='#ff0000');assert(red && red.alpha===0.5 && red.h===36 && red.w>=52);
assert(!fills.some(f=>f.color==='#00ff00'));
const stroke=strokes.findLast(s=>s.color==='#aabbcc');assert(stroke);
const {x,y}=red; const commands=stroke.path;
const segments=[];for(let i=0;i<commands.length;i+=2) if(commands[i]?.[0]==='M' && commands[i+1]?.[0]==='L') segments.push([commands[i],commands[i+1]]);
const interiorX=x+red.w/2, interiorY=y+18;
assert(!segments.some(([a,b])=>a[1]===interiorX && b[1]===interiorX && a[2]>=y && b[2]<=y+36),'vertical merged border is hidden');
assert(!segments.some(([a,b])=>a[2]===interiorY && b[2]===interiorY && a[1]>=x && b[1]<=x+red.w),'horizontal merged border is hidden');
assert(segments.some(([a,b])=>a[2]===interiorY && a[1]===x+red.w && b[1]>a[1]),'nonmerged boundary remains');
chart.destroy();console.log('OK — web chart paints merged cells, background and interrupted grid lines');
