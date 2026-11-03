/** npm install --no-save --package-lock=false jsdom; node --experimental-default-type=module tools/tests/candle-appearance.mjs */
import assert from 'node:assert/strict';
import {JSDOM} from 'jsdom';
const dom=new JSDOM('<!doctype html><body></body>',{url:'http://phone.test'});for(const k of ['window','document','navigator'])Object.defineProperty(globalThis,k,{value:dom.window[k],configurable:true});
globalThis.ResizeObserver=class{observe(){}disconnect(){}};let queue=[];window.requestAnimationFrame=fn=>(queue.push(fn),queue.length);window.cancelAnimationFrame=()=>{};
const fills=[];const painter={measureText:()=>({width:20}),getImageData:()=>({data:[0,0,0,255]}),fillRect:(...args)=>fills.push({color:painter.fillStyle,args})};
dom.window.HTMLCanvasElement.prototype.getContext=()=>new Proxy(painter,{get:(o,k)=>o[k]??(()=>{}),set:(o,k,v)=>(o[k]=v,true)});
const {createChart}=await import('../../app/src/main/assets/remote/js/chart.js');const root=document.createElement('div');Object.defineProperties(root,{clientWidth:{value:900},clientHeight:{value:500}});document.body.append(root);const chart=createChart(root);
const bars=Array.from({length:80},(_,i)=>({t:1700000000000+i*60000,o:100,c:i===79?101:105,h:110,l:90,v:0}));
const colors={bodyUp:'#11aa11',bodyDown:'#aa1111',borderUp:'#22bb22',borderDown:'#bb2222',wickUp:'#33cc33',wickDown:'#cc3333'};
chart.update({symbol:'X',interval:'1',candles:bars});chart.setStyle({...colors,showBody:true,showBorder:true,showWick:true,previousClose:false});
function draw(){let q=queue;queue=[];fills.length=0;q.forEach(fn=>fn(window.performance.now()));return fills.slice()}
let all=draw();assert(all.some(f=>f.color===colors.bodyUp));assert(all.some(f=>f.color===colors.borderUp));assert(all.some(f=>f.color===colors.wickUp));assert(!all.some(f=>f.color===colors.bodyDown),'all closes exceed opens');
chart.setStyle({previousClose:true});all=draw();assert(all.some(f=>f.color===colors.bodyDown),'last candle is down versus previous close even though above open');assert(all.some(f=>f.color===colors.borderDown));assert(all.some(f=>f.color===colors.wickDown));
chart.setStyle({showBody:false,showBorder:false,showWick:true});all=draw();assert(!all.some(f=>[colors.bodyUp,colors.bodyDown,colors.borderUp,colors.borderDown].includes(f.color)));assert(all.some(f=>f.color===colors.wickUp));
chart.setStyle({showBody:true,showBorder:false,showWick:false});all=draw();assert(all.some(f=>f.color===colors.bodyUp));assert(!all.some(f=>[colors.borderUp,colors.borderDown,colors.wickUp,colors.wickDown].includes(f.color)));
chart.setStyle({showBody:false,showBorder:true,showWick:false});all=draw();assert(all.some(f=>f.color===colors.borderUp));assert(!all.some(f=>[colors.bodyUp,colors.bodyDown,colors.wickUp,colors.wickDown].includes(f.color)));
chart.destroy();console.log('OK — independent candle colors, visibility and previous-close direction');
