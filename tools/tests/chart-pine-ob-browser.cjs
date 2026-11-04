// Real Chromium canvas + fixture chart data, not the phone's live feed.
const fs=require('fs'),path=require('path'),http=require('http'),assert=require('assert');
const {chromium}=require('playwright-core');
const root=path.resolve(__dirname,'../../app/src/main/assets/remote');
const html=`<!doctype html><meta name="viewport" content="width=device-width,initial-scale=1"><style>html,body{margin:0}#chart{width:100vw;height:70vh}</style><div id="chart"></div><script type="module">
import {createChart} from '/js/chart.js';
window.boxText=[];const draw=CanvasRenderingContext2D.prototype.fillText;
CanvasRenderingContext2D.prototype.fillText=function(t,x,y,...rest){if(t==='Bull OB B | 75'||t==='fresh')window.boxText.push({t,x,y,color:this.fillStyle});return draw.call(this,t,x,y,...rest)};
const bars=Array.from({length:100},(_,i)=>({t:1700000000000+i*900000,o:100,c:101,h:110,l:90}));bars[99].t+=72*3600000;
const chart=createChart(document.querySelector('#chart'),{});chart.update({symbol:'EURUSD',interval:'15',candles:bars});
chart.setInsights({boxes:[{leftTime:bars[90].t,rightTime:bars[99].t+30*900000,top:108,bottom:92,fill:'#00aa00',fillAlpha:0.3,border:'#00ff00',text:'Bull OB B | 75\\nfresh',textColor:'#fefefe'}]});window.ready=true;
</script>`;
const server=http.createServer((req,res)=>{if(req.url==='/'){res.setHeader('Content-Type','text/html');return res.end(html)}const file=path.join(root,decodeURIComponent(req.url.split('?')[0]));if(!file.startsWith(root+path.sep)){res.statusCode=403;return res.end()}fs.readFile(file,(err,data)=>{if(err){res.statusCode=404;return res.end()}res.setHeader('Content-Type',file.endsWith('.js')?'text/javascript':'application/octet-stream');res.end(data)})});
(async()=>{const {default:binary}=await import('@sparticuz/chromium');await new Promise(r=>server.listen(0,'127.0.0.1',r));const browser=await chromium.launch({executablePath:await binary.executablePath(),args:binary.args,headless:true});try{
const mobile=process.argv[2]==='mobile';const page=await browser.newPage({viewport:mobile?{width:390,height:844}:{width:1200,height:800},isMobile:mobile,hasTouch:mobile});const errors=[];page.on('pageerror',e=>errors.push(e.message));
await page.goto(`http://127.0.0.1:${server.address().port}/`);await page.waitForFunction(()=>window.ready&&window.boxText.some(x=>x.t==='fresh'));
const text=await page.evaluate(()=>window.boxText);assert(text.some(x=>x.t==='Bull OB B | 75'&&x.x<(mobile?390:1200)));assert(text.some(x=>x.t==='fresh'&&x.color==='#fefefe'));assert.deepEqual(errors,[]);
console.log(`OK — ${mobile?'mobile':'desktop'} Chromium Pine OB box text and future extension`);
}finally{await browser.close();server.close()}})().catch(e=>{console.error(e);server.close();process.exitCode=1});
