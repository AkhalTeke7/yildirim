import assert from 'node:assert/strict';
import {JSDOM} from 'jsdom';
const dom=new JSDOM('<!doctype html><body></body>',{url:'http://phone.test',pretendToBeVisual:true});
for(const k of ['window','document','navigator','localStorage'])Object.defineProperty(globalThis,k,{value:dom.window[k],configurable:true});
globalThis.ResizeObserver=class{observe(){} disconnect(){}};
const context=new Proxy({measureText:()=>({width:40}),getImageData:()=>({data:[0,0,0,255]})},{get:(o,k)=>o[k]??(()=>{}),set:(o,k,v)=>{o[k]=v;return true}});
dom.window.HTMLCanvasElement.prototype.getContext=()=>context;
const {api}=await import('../../app/src/main/assets/remote/js/api.js');
let calls=[], downloads=[], release=null;
const first={t:1700000000000,o:100,h:102,l:99,c:101,v:0};
const seed=[first,{t:first.t+60000,o:101,h:103,l:100,c:102,v:0}];
const later={t:first.t+180000,o:102,h:112,l:101,c:108,v:0};
const contextBars=Array.from({length:12},(_,i)=>({t:first.t-(12-i)*60000,o:99+i,h:101+i,l:98+i,c:100+i,v:0}));
const hourContext=[{t:first.t-10*3600000,o:99,h:103,l:98,c:102,v:0}];
api.get=async(path)=>path.includes('/progress')?{active:true,message:'Importing 2020 · 10,000 candles…'}:{symbol:'XAUUSD',available:true,differentFeed:false,first:Date.UTC(2020,0,1),last:first.t+30*86400000};
api.post=async(path,body)=>{
  calls.push(structuredClone(body));
  if(body.action==='open')return {
    found:true, gap:false, symbol:'XAUUSD',
    end:first.t+10*60000, start:first.t,
    context:contextBars, contextStart:contextBars[0].t,
    candles:seed,
  };
  if(body.action==='context')return {
    context:body.timeframeMinutes===60?hourContext:contextBars,
    contextStart:body.timeframeMinutes===60?hourContext[0].t:contextBars[0].t,
  };
  if(body.action==='next'){
    if(body.positionOpen && !body.allowGap)return {found:true,gap:true,candles:[]};
    if(body.timeframeMinutes===60){
      const from=Number(body.after)+60000;
      return {found:true,gap:false,candles:Array.from({length:60},(_,i)=>({t:from+i*60000,o:102,h:112,l:101,c:108,v:0}))};
    }
    if(body.allowGap)return {found:true,gap:false,candles:[later]};
    const t=Number(body.after)+60000;
    return {found:true,gap:false,candles:[{t,o:102,h:112,l:101,c:108,v:0}]};
  }
  if(body.action==='cancel')return {ok:true,cancelled:true};
  if(body.action==='download'){downloads.push(body.period);await new Promise(r=>release=r);return {ok:true,imported:1,missing:[]};}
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

assert(btn('Download range')&&!btn('Start replay').disabled);
assert.equal(btn('Open backtest'), undefined, 'the second chart dialog is gone');
assert.equal(document.querySelector('.history-replay'), null, 'no second chart inside the panel');
// The HistData-era advice is gone with HistData: the panel names the feed it
// actually reads, and no longer tells the user to hide behind a VPN.
assert(!document.body.textContent.includes('HistData'), 'no HistData text reaches the panel');
assert(![...document.querySelectorAll('.history-warning')].some(n=>n.textContent.includes('VPN')),
  'the HistData VPN note is not shown for Dukascopy');
assert(document.body.textContent.includes('Dukascopy bid M1'), 'the panel names the real source');
assert(document.body.textContent.includes('Up to one calendar month of saved earlier history is included automatically'),
  'the context month is fixed, not an editable field');
assert(document.body.textContent.includes('End date (inclusive, UTC−5)'), 'the end date is offered');

// Start at a chosen date AND time, with a lookback and a timeframe. The prompt closes
// once the replay starts, so read the picker before clicking.
const dateInput=document.querySelector('input[type="date"]');
document.querySelector('input[type="time"]').value='09:30';
btn('Start replay').click();await wait();
const opened=calls.find(c=>c.action==='open');
assert(opened && opened.date===dateInput.value && opened.time==='09:30','date and time are sent');
assert(dateInput.value!=='2000-01-01','the impossible 2000-01-01 default is clamped to what the archive serves');
assert(dateInput.min && opened.date>=dateInput.min,'the picker floor is the earliest start with context');
assert.equal(opened.lookbackMonths,1,'one month of context is requested');
assert.equal(opened.timeframeMinutes,1,'the replay starts at M1');
assert(entered.length===1, 'the host is told a replay started');
assert.equal(overlay.querySelector('.chart-replay').hidden,false, 'the floating panel is shown');
assert(painted.length>0 && painted.at(-1).replay===true, 'the main chart is painted with replay data');
assert(painted.at(-1).symbol==='DUKASCOPY:XAUUSD');
assert.equal(painted.at(-1).interval,'1','the main chart interval is the replay interval');
assert.equal(painted.at(-1).timeframeLabel,'1M REPLAY');
assert(painted.at(-1).candles.length>6,'months of context are visible behind the chosen start');
assert.equal(painted.at(-1).candles[0].t,contextBars[0].t,'the oldest context candle is behind the start');
assert.equal(document.querySelector('.modal-backdrop'),null,'the prompt closes and the chart stays');
assert.equal(overlay.querySelector('.history-timeframes'),null,'there is no separate timeframe panel');
assert(overlayBtn('+1 candle'),'one step is one displayed candle');
assert(overlayBtn('Speed 1×'),'playback speed can be increased');
assert.equal(overlayBtn('Speed 5×'),undefined,'speed starts at 1×');

// The order panel is gone; what the chart rail offers — Send to journal — lives
// here too, and reaches the host untouched.
assert(!overlayBtn('More'),'the collapsible order panel is gone');
assert.equal(overlay.querySelector('.chart-replay__details'),null,'with it the trade controls');
for (const name of ['Buy', 'Sell', 'Close']) assert(!overlayBtn(name), `no ${name} in the replay`);
let journalSends = 0;
replayHost.onSendToJournal = () => { journalSends += 1; };
const journalButton = overlayBtn('Journal');
assert(journalButton,'the replay carries Send to journal');
journalButton.click();
assert.equal(journalSends,1,'clicking it reaches the host');
// Progress must visibly advance as candles are revealed.
const percent=()=>Number(overlay.querySelector('.chart-replay__percent').textContent.replace('%',''));
const before=percent();overlayBtn('+1 candle').click();await wait();
assert(percent()>=before,'the progress figure never goes backwards');
assert(!overlay.querySelector('.chart-replay__progress').hidden,'a progress bar is drawn');
assert.equal(calls.at(-1).timeframeMinutes,1,'a step asks for one M1 candle');
assert.equal(calls.at(-1).steps,1,'a single step asks for one bucket');

// Speed cycles with every offered notch; the main chart rail is the only timeframe row.
overlayBtn('Speed 1×').click();await wait();
assert(overlayBtn('Speed 2×'),'speed increases to 2×');
overlayBtn('Speed 2×').click();await wait();
assert(overlayBtn('Speed 5×'),'and again to 5×');
overlayBtn('Speed 5×').click();await wait();
assert(overlayBtn('Speed 10×'),'and again to 10×');
overlayBtn('Speed 10×').click();await wait();
assert(overlayBtn('Speed 20×'),'and again to 20×');
overlayBtn('Speed 20×').click();await wait();
assert(overlayBtn('Speed 60×'),'and again to 60×');
overlayBtn('Speed 60×').click();await wait();
assert(overlayBtn('Speed 120×'),'and again to 120×');
const fastStart = calls.length;
overlayBtn('Play').click();
await new Promise(r => setTimeout(r, 72));
overlayBtn('Pause').click();
const fastSteps = calls.slice(fastStart).filter(call => call.action === 'next');
assert(fastSteps.length >= 2 && fastSteps.every(call => call.steps === 1), '120× spaces single buckets across frames');
overlayBtn('Speed 120×').click();await wait();
assert(overlayBtn('Speed 1×'),'then wraps back to 1×');
await dialog.setTimeframe('1H');await wait();
assert(calls.some(c=>c.action==='context'&&c.timeframeMinutes===60),'a new timeframe re-aggregates the lookback');
assert.equal(dialog.getTimeframe(),'1H');
assert.equal(painted.at(-1).interval,'1H','the main chart shows the selected timeframe');
assert.equal(painted.at(-1).timeframeLabel,'1H REPLAY');
assert(/1H/.test(overlay.querySelector('.chart-replay__title').textContent),'the floating panel reports the timeframe');
overlayBtn('+1 candle').click();await wait();
assert.equal(calls.at(-1).timeframeMinutes,60,'a 1H step asks for one hourly candle, not one minute');

overlayBtn('Exit').click();await wait();
assert.equal(overlay.querySelector('.chart-replay')?.hidden ?? true,true,'exiting hides the panel');
assert(exited.length===1,'the host is asked to go back to the live chart');
assert.equal(overlay.children.length,0,'the panel is removed from the chart');

// Downloading still reports live phone-side progress and stops cleanly.
const second=openHistoricalBacktest('OANDA:XAUUSD', replayHost);await wait();
btn('Download range').click();await new Promise(r=>setTimeout(r,360));
// Only the months between the two seeded dates are asked for — never the catalogue.
assert(downloads.length===1 && /^\d{6}$/.test(downloads[0]), `one month at a time, got ${downloads}`);
assert(downloads[0]===dateInput.value.slice(0,7).replace('-',''), 'the first month is the start date\'s month');
assert(document.body.textContent.includes('Importing 2020 · 10,000 candles'));
const firstMonth=downloads[0];
btn('Stop download').click();await wait();release();await wait();
assert.deepEqual(downloads,[firstMonth],'stopping does not start another month');
assert(calls.some(c=>c.action==='cancel'),'stopping tells the phone to stop the month in flight');
// After stopping, the panel is usable again (the freeze report).
assert(!btn('Stop download'),'the button returns to its idle label');
assert.equal(btn('Download range').disabled,false,'download is usable after stopping');
assert(calls.length>0 && second,'the panel survives a stop');
second.close();

// The reported range begins on a Saturday. The first stored Monday is a valid
// replay start, even with no October context at all. A real local miss retries
// the selected month only; a reserved day must not start a provider request.
const edge = Date.parse('2003-11-03T05:00:00Z');
api.get=async()=>({symbol:'XAUUSD',available:true,first:edge,last:Date.UTC(2026,10,30),since:'2003-05-05'});
for (const outcome of ['saved','missing','reserved-day']) {
  const actions=[];
  api.post=async(path,body)=>{
    actions.push(body.action === 'download' ? body.period : body.action);
    if (body.action==='download') return {ok:true,imported:1,missing:[]};
    if (body.action==='open' && (outcome==='reserved-day' || (outcome==='missing' && actions.length===1)))
      return {found:false,reason:outcome==='missing'?'no-data-for-date':outcome};
    return {found:true,symbol:'XAUUSD',start:edge,context:[],candles:[{...first,t:edge}]};
  };
  const local=openHistoricalBacktest('OANDA:XAUUSD', replayHost);await wait();
  const [from,to]=document.querySelectorAll('input[type="date"]');
  from.value='2003-11-01';to.value=outcome==='saved'?'2026-11-29':'2003-11-05';
  btn('Start replay').click();await wait();
  assert.deepEqual(actions,outcome==='missing'?['open','200311','open']:['open'],outcome);
  if(outcome==='reserved-day') local.close(); else { overlayBtn('Exit').click();await wait(); }
}

api.get=async()=>({symbol:'XAUUSD',available:false,differentFeed:false});
api.post=async(path,body)=>body.action==='cancel'?{ok:true,cancelled:true}:{ok:true,imported:0,missing:['2009-01-01','2009-01-02']};
const partial=openHistoricalBacktest('OANDA:XAUUSD', replayHost);await wait();
btn('Download range').click();await new Promise(r=>setTimeout(r,400));
assert(document.body.textContent.includes('Could not fetch 2 days (2009-01-01, 2009-01-02)'),
  'unavailable days are named, from the months that were requested');
partial.close();

let checks=0;
api.get=async()=>({symbol:'XAUUSD',available:++checks > 1,differentFeed:false});
api.post=async(path,body)=>{if(body.action==='cancel')return {ok:true,cancelled:true};throw Error('network timeout')};
const interrupted=openHistoricalBacktest('OANDA:XAUUSD', replayHost);await wait();
btn('Download range').click();await new Promise(r=>setTimeout(r,400));
assert(document.body.textContent.includes('network timeout'));
assert(!btn('Start replay').disabled,'committed fallback months remain usable after failure');
interrupted.close();
// Without a host the module still works: it simply has no chart to paint on.
const headless=openHistoricalBacktest('OANDA:XAUUSD');await wait();
assert.equal(document.querySelector('.chart-replay')?.hidden ?? true, true,'no host means no floating panel');
headless.close();
console.log('OK — web replay preloads context, uses the main chart timeframes, steps one candle, offers 1×..120× speed and sends to journal');
