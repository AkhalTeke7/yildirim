/** Real canvas regression for candle clipping and hidden built-in volume. */
import assert from 'node:assert/strict';
import {JSDOM} from 'jsdom';
import {createCanvas} from '@napi-rs/canvas';
const dom=new JSDOM('<!doctype html><body></body>',{url:'http://chart.test'});
for(const key of ['window','document','navigator'])Object.defineProperty(globalThis,key,{value:dom.window[key],configurable:true});
Object.defineProperty(window,'devicePixelRatio',{value:1,configurable:true});
globalThis.ResizeObserver=class{observe(){}disconnect(){}};let queue=[];window.requestAnimationFrame=fn=>(queue.push(fn),queue.length);window.cancelAnimationFrame=()=>{};
const backings=new WeakMap();
function state(el){let c=backings.get(el);if(!c){c=createCanvas(el.width,el.height);backings.set(el,c)}if(c.width!==el.width)c.width=el.width;if(c.height!==el.height)c.height=el.height;return c}
let clips=[], currentRect;
dom.window.HTMLCanvasElement.prototype.getContext=function(){const el=this;return new Proxy({}, {get(_,k){let ctx=state(el).getContext('2d'),v=ctx[k];if(k==='rect')return (...a)=>{currentRect=a;return v.apply(ctx,a)};if(k==='clip')return (...a)=>{clips.push(currentRect);return v.apply(ctx,a)};return typeof v==='function'?v.bind(ctx):v},set(_,k,v){state(el).getContext('2d')[k]=v;return true}})};
dom.window.HTMLCanvasElement.prototype.setPointerCapture=()=>{};
const {createChart}=await import('../../app/src/main/assets/remote/js/chart.js');
const root=document.createElement('div');Object.defineProperties(root,{clientWidth:{value:900},clientHeight:{value:500}});document.body.append(root);const chart=createChart(root);const cv=root.querySelector('canvas');
chart.setStyle({background:'#111111',bull:'#00ff00',bear:'#ff0000',bodyUp:'#00ff00',borderUp:'#00ff00',wickUp:'#00ff00'});
const candles=Array.from({length:100},(_,i)=>({t:1700000000000+i*60000,o:100,c:101,h:102,l:99,v:1000+i}));
chart.update({symbol:'X',interval:'1',candles});
function draw(){let q=queue;queue=[];clips=[];q.forEach(f=>f(window.performance.now()))}
function image(){return Buffer.from(state(cv).getContext('2d').getImageData(0,0,900,500).data)}
function p(type,x,y){const e=new window.MouseEvent(type,{button:0,clientX:x,clientY:y,bubbles:true});Object.defineProperty(e,'pointerId',{value:1});cv.dispatchEvent(e)}
draw();const withVolume=image();chart.update({symbol:'X',interval:'1',candles:candles.map(c=>({...c,v:0}))});draw();assert.deepEqual(image(),withVolume,'built-in volume has no visual effect or reserved pane');
chart.setDrawings([{id:'box',tool:'rect',color:'#abcdef',t1:candles[70].t,t2:candles[80].t,p1:102,p2:99}]);chart.setInsights({boxes:[{leftTime:candles[75].t,rightTime:candles[85].t,top:102,bottom:99,fill:'#226688',fillAlpha:0.2}]});draw();
assert(clips.length>=3);for(const clip of clips)assert.deepEqual(clip,[8,8,822,468],'candles, boxes and drawings share the full price-plot clip');
// Pan candles into the bottom part of the plot, formerly reserved for volume.
p('pointerdown',400,200);p('pointermove',400,250);p('pointerup',400,250);draw();
const pixels=state(cv).getContext('2d').getImageData(0,430,830,46).data;let green=0;for(let i=0;i<pixels.length;i+=4)if(pixels[i]===0&&pixels[i+1]===255&&pixels[i+2]===0)green++;
assert(green>0,'candles remain visible near the bottom of the price plot after panning');
chart.destroy();console.log('OK — candles and boxes use the same full plot; built-in volume is absent');
