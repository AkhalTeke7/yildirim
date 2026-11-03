/* Real Chromium canvas with fixture candles; no Android server. */
const fs=require('fs'),path=require('path'),http=require('http'),assert=require('assert');
const {chromium}=require('playwright-core');
const root=path.resolve(__dirname,'../../app/src/main/assets/remote');
const html=`<!doctype html><html><body style="margin:0"><div id="chart" style="width:900px;height:500px"></div><script type="module">
import {createChart} from '/js/chart.js';
window.events=[];const fill=CanvasRenderingContext2D.prototype.fillRect, stroke=CanvasRenderingContext2D.prototype.stroke;
CanvasRenderingContext2D.prototype.fillRect=function(x,y,w,h){window.events.push({type:'fill',color:this.fillStyle,x,y,w,h});return fill.call(this,x,y,w,h)};
CanvasRenderingContext2D.prototype.stroke=function(){window.events.push({type:'stroke',color:this.strokeStyle,dash:this.getLineDash()});return stroke.call(this)};
window.start=1700000000000;window.step=60000;
window.bars=Array.from({length:300},(_,i)=>({t:start+i*step,o:95,c:95,h:i<280?110:99,l:90}));
window.chart=createChart(document.querySelector('#chart'));chart.update({symbol:'XAUUSD',interval:'1',candles:bars});
chart.setDrawings([{id:'position',tool:'long',t1:bars[280].t,t2:bars[295].t,p1:100,p2:108,stopPrice:94}]);window.ready=true;
</script></body></html>`;
const server=http.createServer((req,res)=>{if(req.url==='/'){res.setHeader('Content-Type','text/html');return res.end(html)}const file=path.join(root,decodeURIComponent(req.url.split('?')[0]));if(!file.startsWith(root+path.sep)){res.statusCode=403;return res.end()}fs.readFile(file,(error,data)=>{if(error){res.statusCode=404;return res.end()}res.setHeader('Content-Type','text/javascript');res.end(data)})});
(async()=>{const {default:binary}=await import('@sparticuz/chromium');await new Promise(r=>server.listen(0,'127.0.0.1',r));const browser=await chromium.launch({executablePath:await binary.executablePath(),args:binary.args,headless:true});try{
const page=await browser.newPage({viewport:{width:1000,height:600}});const errors=[];page.on('pageerror',e=>errors.push(e.message));
await page.goto(`http://127.0.0.1:${server.address().port}/`);await page.waitForFunction(()=>window.ready&&window.events.filter(e=>e.color==='#676a6e').length>=2);
let events=await page.evaluate(()=>window.events);assert(!events.some(e=>e.type==='stroke'&&e.color==='#ffffff'&&e.dash.join(',')==='4,4'));
const f=events.filter(e=>e.type==='fill'&&e.color==='#676a6e').at(-1), box=await page.locator('canvas').boundingBox();
await page.evaluate(()=>window.events=[]);await page.mouse.move(box.x+f.x+f.w/2,box.y+f.y+f.h/2);
await page.waitForFunction(()=>window.events.some(e=>e.color==='#22a86d')&&window.events.some(e=>e.color==='#e34f57'));
await page.mouse.click(box.x+f.x+f.w/2,box.y+f.y+f.h/2);await page.mouse.move(25,25);
await page.evaluate(()=>{window.events=[];window.bars=window.bars.map((b,i)=>i===285?{...b,h:101}:i===299?{...b,h:103,c:102}:b);window.chart.update({symbol:'XAUUSD',interval:'1',candles:window.bars})});
await page.waitForFunction(()=>window.events.some(e=>e.type==='stroke'&&e.color==='#ffffff'&&e.dash.join(',')==='4,4'));
events=await page.evaluate(()=>window.events);assert(events.some(e=>e.color==='#22a86d')&&events.some(e=>e.color==='#e34f57'));assert(events.some(e=>e.color==='#20242a'&&e.h>0));
assert.deepEqual(errors,[]);console.log('OK — Chromium position hover, selected colors and price-following arrow');
}finally{await browser.close();server.close()}})().catch(e=>{console.error(e);server.close();process.exitCode=1});
