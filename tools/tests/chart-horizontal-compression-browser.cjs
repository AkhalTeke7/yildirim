/* Real Chromium wheel/axis drag/pinch with a short live-chart fixture. */
const http=require('http'),fs=require('fs'),path=require('path'),assert=require('assert');const {chromium}=require('playwright-core');
const chart=path.resolve(__dirname,'../../app/src/main/assets/remote/js/chart.js');
const html=`<!doctype html><meta name="viewport" content="width=device-width,initial-scale=1"><style>body{margin:0}#chart{width:100vw;height:500px;position:relative}canvas{width:100%;height:100%}</style><div id="chart"></div><script type="module">
const original=CanvasRenderingContext2D.prototype.fillRect;window.fills=[];CanvasRenderingContext2D.prototype.fillRect=function(...args){if(this.fillStyle==='#00ee00' && args[2]>2 && args[3]>2) window.fills.push(args);return original.apply(this,args)};
import {createChart} from '/chart.js';const candles=Array.from({length:20},(_,i)=>({t:1700000000000+i*60000,o:100,c:101,h:102,l:99}));const c=createChart(document.querySelector('#chart'));c.setStyle({bull:'#00ee00'});c.update({symbol:'X',interval:'1',candles});window.ready=true;
</script>`;
const server=http.createServer((req,res)=>{if(req.url==='/chart.js'){res.setHeader('Content-Type','text/javascript');return fs.createReadStream(chart).pipe(res)}res.setHeader('Content-Type','text/html');res.end(html)});
(async()=>{const {default:bin}=await import('@sparticuz/chromium');await new Promise(r=>server.listen(0,'127.0.0.1',r));const browser=await chromium.launch({executablePath:await bin.executablePath(),args:bin.args,headless:true});try{
const mobile=process.argv[2]==='mobile';const page=await browser.newPage({viewport:mobile?{width:390,height:700}:{width:1000,height:700},hasTouch:mobile,isMobile:mobile});await page.goto(`http://127.0.0.1:${server.address().port}/`);await page.waitForFunction(()=>window.ready&&window.fills.length>3);
const width=mobile?390:1000;const cdp=await page.context().newCDPSession(page);
const slot=async()=>page.evaluate(()=>{const c=window.fills.map(a=>a[0]+a[2]/2).sort((a,b)=>a-b);let sorted=[...new Set(c)];return sorted.at(-1)-sorted.at(-2)});let initial=await slot();
await page.evaluate(()=>window.fills=[]);
if(mobile){const y=200;let x1=150,x2=270;await cdp.send('Input.dispatchTouchEvent',{type:'touchStart',touchPoints:[{x:x1,y,id:1}]});await cdp.send('Input.dispatchTouchEvent',{type:'touchStart',touchPoints:[{x:x1,y,id:1},{x:x2,y,id:2}]});for(let i=1;i<=15;i++) await cdp.send('Input.dispatchTouchEvent',{type:'touchMove',touchPoints:[{x:x1+i*3,y,id:1},{x:x2-i*3,y,id:2}]});await cdp.send('Input.dispatchTouchEvent',{type:'touchEnd',touchPoints:[]});}
else {await page.mouse.move(width*.7,490);await page.mouse.down();await page.mouse.move(width*.7+130,490,{steps:20});await page.mouse.up();}
await page.waitForTimeout(150);const after=await slot();assert(after<initial*.8,`real ${mobile?'pinch':'axis drag'} compresses candles: ${initial} -> ${after}`);await cdp.detach();console.log(`OK — Chromium ${mobile?'touch pinch':'time-axis drag'} compresses a short chart`);
}finally{await browser.close();server.close()}})().catch(e=>{console.error(e);server.close();process.exitCode=1});
