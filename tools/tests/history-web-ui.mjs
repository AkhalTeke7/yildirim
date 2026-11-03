import assert from 'node:assert/strict';
import {JSDOM} from 'jsdom';
const dom=new JSDOM('<!doctype html><body></body>',{url:'http://phone.test',pretendToBeVisual:true});
for(const k of ['window','document','navigator','localStorage'])Object.defineProperty(globalThis,k,{value:dom.window[k],configurable:true});
globalThis.ResizeObserver=class{observe(){} disconnect(){}};
const context=new Proxy({measureText:()=>({width:40}),getImageData:()=>({data:[0,0,0,255]})},{get:(o,k)=>o[k]??(()=>{}),set:(o,k,v)=>{o[k]=v;return true}});
dom.window.HTMLCanvasElement.prototype.getContext=()=>context;
const {api}=await import('../../app/src/main/assets/remote/js/api.js');
let calls=[], downloads=[], release=null;
const first={t:1700000000000,o:100,h:102,l:99,c:101,v:0}, later={t:first.t+180000,o:102,h:112,l:101,c:108,v:0};
api.get=async()=>({symbol:'XAUUSD',available:true,differentFeed:false});
api.post=async(path,body)=>{
  calls.push(structuredClone(body));
  if(body.action==='open')return {found:true,candles:[{...first,t:first.t-60000},first]};
  if(body.action==='next'){
    if(body.positionOpen&&!body.allowGap)return {found:true,gap:true,candles:[]};
    return {found:true,candles:[later]};
  }
  if(body.action==='periods')return {periods:['2020','2021']};
  if(body.action==='download'){downloads.push(body.period);await new Promise(r=>release=r);return {ok:true};}
  throw Error('unexpected action');
};
const {openHistoricalBacktest}=await import('../../app/src/main/assets/remote/js/views/historical-backtest.js');
const dialog=openHistoricalBacktest('OANDA:XAUUSD');const wait=()=>new Promise(r=>setTimeout(r,25));await wait();
const btn=name=>[...document.querySelectorAll('button')].find(x=>x.textContent.trim()===name);
assert(btn('Download history')&&!btn('Open backtest').disabled);
assert(document.querySelector('.history-replay').hidden);
btn('Open backtest').click();await wait();assert(!document.querySelector('.history-replay').hidden);
assert(calls.some(c=>c.action==='open'&&c.date==='2000-01-01'));
btn('Buy').click();assert(document.querySelector('.history-summary').textContent.includes('Open LONG'));
btn('Next bar').click();await wait();assert(!btn('Continue across gap').hidden);
assert(!document.querySelector('.history-summary').textContent.includes('estimates'));
assert(calls.at(-1).positionOpen && !calls.at(-1).allowGap,'gap request must not reveal next bar');
btn('Continue across gap').click();await wait();
assert(document.querySelector('.history-summary').textContent.includes('estimates'));
assert(calls.at(-1).allowGap);btn('Close trade').click();assert(document.querySelector('.history-summary').textContent.includes('1 trades'));
btn('Download history').click();await new Promise(r=>setTimeout(r,360));assert.deepEqual(downloads,['2020']);
btn('Stop after this period').click();release();await wait();assert.deepEqual(downloads,['2020'],'stopping does not start another period');
dialog.close();assert.equal(document.querySelector('.modal-backdrop'),null);
console.log('OK — historical web panel, replay, gap confirmation, trade and resumable download controls');
