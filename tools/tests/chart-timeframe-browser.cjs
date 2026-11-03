/* Real Chromium canvas with fixture candles; no Android runtime or live backend.
 * node tools/tests/chart-timeframe-browser.cjs [desktop|mobile] */
const fs = require('fs'), path = require('path'), http = require('http'), assert = require('assert');
const { chromium } = require('playwright-core');
const root = path.resolve(__dirname, '../../app/src/main/assets/remote');
const html = `<!doctype html><html><head><meta name="viewport" content="width=device-width,initial-scale=1"><style>body{margin:0} #chart{width:100%;height:75vh} #chart:fullscreen{width:100vw;height:100vh;background:#fff}</style></head><body><div id="chart"></div><script type="module">
import {createChart} from '/js/chart.js';
window.hover=null;
const chart=createChart(document.querySelector('#chart'),{onHover:h=>window.hover=h});
const candles=i=>Array.from({length:300},(_,n)=>({t:1700000000000+n*i*60000,o:100,c:101,h:102,l:99,v:10}));
window.switchInterval=async i=>{chart.update({symbol:'XAUUSD',interval:String(i),candles:[],loading:true}); await new Promise(r=>setTimeout(r,80));chart.update({symbol:'XAUUSD',interval:String(i),candles:candles(i),loading:false})};
await window.switchInterval(15);window.ready=true;
</script></body></html>`;
const server=http.createServer((req,res)=>{if(req.url==='/'){res.setHeader('Content-Type','text/html');return res.end(html)}const file=path.join(root,decodeURIComponent(req.url.split('?')[0]));if(!file.startsWith(root+path.sep)){res.statusCode=403;return res.end()}fs.readFile(file,(e,d)=>{if(e){res.statusCode=404;return res.end()}res.setHeader('Content-Type','text/javascript');res.end(d)})});
(async()=>{const {default:binary}=await import('@sparticuz/chromium');await new Promise(r=>server.listen(0,'127.0.0.1',r));const browser=await chromium.launch({executablePath:await binary.executablePath(),args:binary.args,headless:true});try{
const mobile=process.argv[2]==='mobile';const page=await browser.newPage({viewport:mobile?{width:390,height:844}:{width:1280,height:800}});const errors=[];page.on('pageerror',e=>errors.push(e.message));await page.goto(`http://127.0.0.1:${server.address().port}/`);await page.waitForFunction(()=>window.ready);const canvas=page.locator('canvas');
async function sample(){const r=await canvas.boundingBox(),x1=r.x+r.width*.25,x2=r.x+r.width*.65,y=r.y+r.height*.35;await page.mouse.move(x1,y);await page.waitForTimeout(35);const a=await page.evaluate(()=>window.hover);await page.mouse.move(x2,y);await page.waitForTimeout(35);const b=await page.evaluate(()=>window.hover);assert(a&&b);return {bars:b.index-a.index,offset:300-a.index,price:a.price}}
async function check(mode){const r=await canvas.boundingBox();await page.mouse.move(r.x+r.width*.5,r.y+r.height*.4);for(let i=0;i<5;i++)await page.mouse.wheel(0,-100);await page.waitForTimeout(100);await page.mouse.down();await page.mouse.move(r.x+r.width*.57,r.y+r.height*.44,{steps:4});await page.mouse.up();await page.waitForTimeout(100);const before=await sample();await page.evaluate(i=>window.switchInterval(i),mode==='normal'?3:5);await page.waitForTimeout(150);const after=await sample();assert.equal(after.bars,before.bars,`${mode}: zoom preserved`);assert.equal(after.offset,before.offset,`${mode}: pan preserved`);assert(Math.abs(after.price-before.price)<1e-8,`${mode}: price range preserved`)}
await check('normal');await page.locator('#chart').evaluate(e=>e.requestFullscreen());await page.waitForTimeout(200);assert(await page.evaluate(()=>!!document.fullscreenElement));await check('fullscreen');assert.deepEqual(errors,[]);console.log(`OK — ${mobile?'mobile':'desktop'} Chromium normal/fullscreen timeframe viewport`);
}finally{await browser.close();server.close()}})().catch(e=>{console.error(e);server.close();process.exitCode=1});
