/* Chromium fixture: timer is drawn in the price chip, ticks, expires and is cleaned up. */
const fs=require('fs'),path=require('path'),http=require('http'),assert=require('assert');
const {chromium}=require('playwright-core');
const root=path.resolve(__dirname,'../../app/src/main/assets/remote');
const font=path.resolve(__dirname,'../../app/src/main/res/font/fraunces_variable.ttf');
const html=`<!doctype html><html><head><link rel="stylesheet" href="/styles/dossier.css"></head><body>
<div class="analysis-page"><strong class="analysis-kpi__value">+123.45</strong></div>
<div id="chart" style="width:900px;height:500px"></div><script type="module">
import {createChart} from '/js/chart.js';
window.fakeNow=Math.floor(1700000010000/60000)*60000+10000; Date.now=()=>window.fakeNow;
window.start=Math.floor(window.fakeNow/60000)*60000; window.drawn=[];
const fillText=CanvasRenderingContext2D.prototype.fillText;
CanvasRenderingContext2D.prototype.fillText=function(text,x,y){window.drawn.push({text:String(text),x,y});return fillText.call(this,text,x,y)};
window.bars=Array.from({length:30},(_,i)=>({t:window.start-(29-i)*60000,o:100,c:101,h:105,l:95}));
window.chart=createChart(document.querySelector('#chart'));
chart.update({symbol:'XAUUSD',interval:'1',candles:bars});window.ready=true;
</script></body></html>`;
const server=http.createServer((req,res)=>{
  if(req.url==='/'){res.setHeader('Content-Type','text/html');return res.end(html)}
  let file=req.url==='/fonts/fraunces.ttf'?font:path.join(root,decodeURIComponent(req.url.split('?')[0]));
  if(file!==font&&!file.startsWith(root+path.sep)){res.statusCode=403;return res.end()}
  fs.readFile(file,(err,data)=>{if(err){res.statusCode=404;return res.end()}res.setHeader('Content-Type',file.endsWith('.js')?'text/javascript':file.endsWith('.css')?'text/css':'font/ttf');res.end(data)});
});
(async()=>{const {default:binary}=await import('@sparticuz/chromium');await new Promise(r=>server.listen(0,'127.0.0.1',r));const browser=await chromium.launch({executablePath:await binary.executablePath(),args:binary.args,headless:true});try{
  const page=await browser.newPage({viewport:{width:1000,height:700}});const errors=[];page.on('pageerror',e=>errors.push(e.message));
  await page.goto(`http://127.0.0.1:${server.address().port}/`);await page.waitForFunction(()=>window.ready&&window.drawn.some(x=>x.text==='00:50'));
  let clock=await page.evaluate(()=>window.drawn.find(x=>x.text==='00:50'));assert(clock.x>830,'clock drawn on price axis');
  assert.equal(await page.evaluate(async()=>{await document.fonts.load('700 30px Fraunces');return document.fonts.check('700 30px Fraunces')&&getComputedStyle(document.querySelector('.analysis-kpi__value')).fontFamily.includes('Fraunces')}),true,'phone Fraunces font loaded for KPI');
  await page.evaluate(()=>{window.drawn=[];window.fakeNow+=1000});
  await page.waitForFunction(()=>window.drawn.some(x=>x.text==='00:49'));
  await page.evaluate(()=>{window.drawn=[];window.fakeNow=window.start+60000;window.chart.redraw()});await page.waitForTimeout(100);
  assert(!(await page.evaluate(()=>window.drawn.some(x=>/^\d\d:\d\d$/.test(x.text)&&x.x>830))),'expired candle has no timer');
  // 2M is a synthetic phone timeframe; it must now get the same clock as 1M.
  await page.evaluate(()=>{
    window.start2=Math.floor((window.start+10000)/120000)*120000;
    window.fakeNow=window.start2+10000;
    window.twoMinuteBars=Array.from({length:30},(_,i)=>({t:window.start2-(29-i)*120000,o:100,c:101,h:105,l:95}));
    window.drawn=[];
    window.chart.update({symbol:'XAUUSD',interval:'2',intervalMs:120000,candles:window.twoMinuteBars,loading:false,failed:false,replay:false});
  });
  await page.waitForFunction(()=>window.drawn.some(x=>x.text==='01:50'));
  assert((await page.evaluate(()=>window.drawn.find(x=>x.text==='01:50'))).x>830,'2M clock drawn on price axis');
  // A provider timestamp just ahead of the device clock must not strand a
  // seconds-chart countdown: keep it hidden until the bar opens, then wake it.
  await page.evaluate(()=>{
    window.futureStart=window.fakeNow+300;
    window.futureBars=window.twoMinuteBars.map((bar,i)=>i===window.twoMinuteBars.length-1?{...bar,t:window.futureStart}:bar);
    window.drawn=[];
    window.chart.update({symbol:'XAUUSD',interval:'5S',intervalMs:5000,candles:window.futureBars,loading:false,failed:false,replay:false});
  });
  await page.waitForTimeout(30);
  assert(!(await page.evaluate(()=>window.drawn.some(x=>x.text==='00:05'))),'future bar is hidden before its start');
  await page.evaluate(()=>{window.fakeNow=window.futureStart});
  await page.waitForFunction(()=>window.drawn.some(x=>x.text==='00:05'));
  await page.evaluate(()=>{window.drawn=[];window.fakeNow=window.start+10000;window.chart.update({symbol:'XAUUSD',interval:'1D',intervalMs:0,candles:window.bars,loading:false,failed:false,replay:false})});await page.waitForTimeout(100);
  assert(!(await page.evaluate(()=>window.drawn.some(x=>/^\d\d:\d\d$/.test(x.text)&&x.x>830))),'daily timer is not guessed');
  await page.evaluate(()=>window.chart.destroy());assert.deepEqual(errors,[]);
  console.log('OK — Chromium live price-chip countdown for 1M/2M/5S, future-start wake, expiry, daily exception and phone KPI font');
}finally{await browser.close();server.close()}})().catch(e=>{console.error(e);server.close();process.exitCode=1});
