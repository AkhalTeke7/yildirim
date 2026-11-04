const fs=require('fs'),path=require('path'),http=require('http'),assert=require('assert');
const {chromium}=require('playwright-core');const root=path.resolve(__dirname,'../../app/src/main/assets/remote');
const html=`<!doctype html><html><head><meta name="viewport" content="width=device-width,initial-scale=1"><link rel="stylesheet" href="/styles/dossier.css"></head><body><main id="app"></main><script type="module">
import {api} from '/js/api.js';import markets from '/js/views/markets.js';
const now=1700000000000, bars=Array.from({length:300},(_,i)=>({t:now+i*60000,o:100,c:101,h:110,l:90,v:0}));
const chart={symbol:'OANDA:XAUUSD',interval:'1',status:'Live',candles:bars,drawings:[],intervals:[{value:'1',label:'1M'}]};
window.calls=[];
api.get=async p=>p.includes('/history')?{symbol:'XAUUSD',available:true,differentFeed:false}:p.includes('/drawings')?{drawings:[]}:p.includes('/pairs')?{pairs:[{pair:'Gold / USD',symbol:'OANDA:XAUUSD',fixed:2}]}:p.includes('/chart')?chart:p.includes('/skins')?{skins:[],backgrounds:[]}:p.includes('/indicators')?{attached:[]}:{themes:[],alerts:[],channels:[]};
api.post=async(p,b)=>{calls.push(b);if(b.action==='open')return {found:true,candles:bars.slice(0,10)};if(b.action==='next')return {found:true,candles:[bars[10]]};if(b.action==='periods')return {periods:[]};return chart};api.put=async()=>({});
await markets({bus:{on:()=>()=>{}},features:[]},document.querySelector('#app'),{});window.ready=true;
</script></body></html>`;
const server=http.createServer((req,res)=>{if(req.url==='/'){res.setHeader('Content-Type','text/html');return res.end(html)}const f=path.join(root,decodeURIComponent(req.url.split('?')[0]));if(!f.startsWith(root+path.sep)){res.statusCode=403;return res.end()}fs.readFile(f,(e,d)=>{if(e){res.statusCode=404;return res.end()}res.setHeader('Content-Type',f.endsWith('.js')?'text/javascript':f.endsWith('.css')?'text/css':'application/octet-stream');res.end(d)})});
(async()=>{const {default:binary}=await import('@sparticuz/chromium');await new Promise(r=>server.listen(0,'127.0.0.1',r));const browser=await chromium.launch({executablePath:await binary.executablePath(),args:binary.args,headless:true});try{
{const mobile=process.argv[2]==='mobile';
 const page=await browser.newPage({viewport:mobile?{width:390,height:844}:{width:1200,height:800},hasTouch:mobile,isMobile:mobile});const errors=[];page.on('pageerror',e=>errors.push(e.message));
 await page.goto(`http://127.0.0.1:${server.address().port}/`);await page.waitForFunction(()=>window.ready);
 await page.getByRole('button',{name:'Historical backtest'}).click();const modal=page.locator('.modal--history');await modal.waitFor();
 await modal.getByRole('button',{name:'Open backtest'}).click();await modal.getByRole('button',{name:'Next bar'}).waitFor();
 await modal.getByRole('button',{name:'Buy'}).click();assert((await modal.locator('.history-summary').textContent()).includes('Open LONG'));
 await modal.getByRole('button',{name:'Next bar'}).click();await page.waitForFunction(()=>window.calls.some(c=>c.action==='next'));
 await modal.getByRole('button',{name:'Close',exact:true}).click();
 await page.getByRole('button',{name:'Full screen chart'}).click();
 await page.getByRole('button',{name:'Historical backtest'}).click();await page.locator('.modal--history').waitFor();
 assert.deepEqual(errors,[]);await page.close();console.log(`OK — ${mobile?'mobile':'desktop'} historical replay panel and fullscreen entry in Chromium`);
}
}finally{await browser.close();server.close()}})().catch(e=>{console.error(e);server.close();process.exitCode=1});
