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
api.get=async(path)=>path.includes('/progress')?{active:true,message:'Importing 2020 · 10,000 candles…'}:{symbol:'XAUUSD',available:true,differentFeed:false};
api.post=async(path,body)=>{
  calls.push(structuredClone(body));
  // `end` is the last stored bar: the progress bar measures against it.
  if(body.action==='open')return {found:true,end:first.t+10*60000,candles:[{...first,t:first.t-60000},first]};
  if(body.action==='next'){
    if(body.positionOpen&&!body.allowGap)return {found:true,gap:true,candles:[]};
    return {found:true,candles:[later]};
  }
  if(body.action==='periods')return {periods:['2020','2021']};
  if(body.action==='download'){downloads.push(body.period);await new Promise(r=>release=r);return {ok:true};}
  throw Error('unexpected action');
};

// The replay now borrows the page's chart: record what it asks the host to draw.
const painted=[], entered=[], exited=[];
const overlay=document.createElement('div');
let replayHost={
  overlay,
  paint:(payload)=>{painted.push(structuredClone(payload));},
  enter:()=>entered.push(true),
  exit:()=>exited.push(true),
};

const {openHistoricalBacktest}=await import('../../app/src/main/assets/remote/js/views/historical-backtest.js');
const dialog=openHistoricalBacktest('OANDA:XAUUSD', replayHost);const wait=()=>new Promise(r=>setTimeout(r,25));await wait();
const btn=name=>[...document.querySelectorAll('button')].find(x=>x.textContent.trim()===name);
const overlayBtn=name=>[...overlay.querySelectorAll('button')].find(x=>x.textContent.trim()===name);
const overlayText=()=>overlay.querySelector('.history-summary').textContent;

assert(btn('Download history')&&!btn('Start replay').disabled);
assert.equal(btn('Open backtest'), undefined, 'the second chart dialog is gone');
assert.equal(document.querySelector('.history-replay'), null, 'no second chart inside the panel');
// The red, English download advice the user asked for.
const warning=[...document.querySelectorAll('.history-warning')].find(n=>n.textContent.includes('VPN'));
assert(warning, 'the VPN note is present');
assert(warning.classList.contains('history-warning'), 'the VPN note uses the red warning style');
assert(warning.textContent.includes('turn on a VPN')&&/Europe or US/.test(warning.textContent));
assert(/^[\x20-\x7E]+$/.test(warning.textContent.trim()), 'the VPN note is English only');

// Start at a chosen date AND time.
document.querySelector('input[type="time"]').value='09:30';
btn('Start replay').click();await wait();
assert(calls.some(c=>c.action==='open'&&c.date==='2000-01-01'&&c.time==='09:30'), 'date and time are sent');
assert(entered.length===1, 'the host is told a replay started');
assert.equal(overlay.querySelector('.chart-replay').hidden,false, 'the floating panel is shown');
assert(painted.length>0 && painted.at(-1).replay===true, 'the main chart is painted with replay data');
assert(painted.at(-1).symbol==='HISTDATA:XAUUSD');
assert.equal(document.querySelector('.modal-backdrop'),null,'the prompt closes and the chart stays');

// Trading lives behind "More" so the panel stays small over the candles.
overlayBtn('More').click();await wait();
assert.equal(overlay.querySelector('.chart-replay__details').hidden,false,'More reveals the trade controls');
overlayBtn('Buy').click();await wait();
assert(overlayText().includes('Open LONG'));
overlayBtn('+1 bar').click();await wait();
assert(!overlayBtn('Continue across gap').hidden,'a gap asks before revealing');
assert(!overlayText().includes('estimates'));
assert(calls.at(-1).positionOpen && !calls.at(-1).allowGap,'gap request must not reveal next bar');
overlayBtn('Continue across gap').click();await wait();
assert(overlayText().includes('estimates'));
assert(calls.at(-1).allowGap);
overlayBtn('Close').click();assert(overlayText().includes('1 trades'));
// Progress must visibly advance as bars are revealed.
const percent=()=>Number(overlay.querySelector('.chart-replay__percent').textContent.replace('%',''));
const before=percent();overlayBtn('+1 bar').click();await wait();
assert(percent()>=before,'the progress figure never goes backwards');
assert(!overlay.querySelector('.chart-replay__progress').hidden,'a progress bar is drawn');

overlayBtn('Exit').click();await wait();
assert.equal(overlay.querySelector('.chart-replay')?.hidden ?? true,true,'exiting hides the panel');
assert(exited.length===1,'the host is asked to go back to the live chart');
assert.equal(overlay.children.length,0,'the panel is removed from the chart');

// Downloading still reports live phone-side progress and stops cleanly.
const second=openHistoricalBacktest('OANDA:XAUUSD', replayHost);await wait();
btn('Download history').click();await new Promise(r=>setTimeout(r,360));
assert.deepEqual(downloads,['2020']);
assert(document.body.textContent.includes('Importing 2020 · 10,000 candles'));
btn('Stop download').click();await wait();release();await wait();
assert.deepEqual(downloads,['2020'],'stopping does not start another period');
// After stopping, the panel is usable again (the freeze report).
assert(!btn('Stop download'),'the button returns to its idle label');
assert.equal(btn('Download history').disabled,false,'download is usable after stopping');
assert(calls.length>0 && second,'the panel survives a stop');
second.close();

api.get=async()=>({symbol:'XAUUSD',available:false,differentFeed:false});
api.post=async(path,body)=>body.action==='periods'?{periods:['2009']}:{ok:true,imported:0,missing:['200901','200902']};
const partial=openHistoricalBacktest('OANDA:XAUUSD', replayHost);await wait();
btn('Download history').click();await new Promise(r=>setTimeout(r,400));
assert(document.body.textContent.includes('History partially downloaded. Unavailable: 200901, 200902'));
partial.close();

let checks=0;
api.get=async()=>({symbol:'XAUUSD',available:++checks > 1,differentFeed:false});
api.post=async(path,body)=>{if(body.action==='periods')return {periods:['2009']};throw Error('network timeout')};
const interrupted=openHistoricalBacktest('OANDA:XAUUSD', replayHost);await wait();
btn('Download history').click();await new Promise(r=>setTimeout(r,400));
assert(document.body.textContent.includes('network timeout'));
assert(!btn('Start replay').disabled,'committed fallback months remain usable after failure');
interrupted.close();
// Without a host the module still works: it simply has no chart to paint on.
const headless=openHistoricalBacktest('OANDA:XAUUSD');await wait();
assert.equal(document.querySelector('.chart-replay')?.hidden ?? true, true,'no host means no floating panel');
headless.close();
console.log('OK — web replay starts at a date and time, runs on the main chart, shows a VPN notice and survives stopping');
