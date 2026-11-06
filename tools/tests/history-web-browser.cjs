const fs=require('fs'),path=require('path'),http=require('http'),assert=require('assert');
const {chromium}=require('playwright-core');const root=path.resolve(__dirname,'../../app/src/main/assets/remote');
const html=`<!doctype html><html><head><meta name="viewport" content="width=device-width,initial-scale=1"><link rel="stylesheet" href="/styles/dossier.css"></head><body><main id="app"></main><script type="module">
import {api} from '/js/api.js';import markets from '/js/views/markets.js';
const now=1700000000000, bars=Array.from({length:300},(_,i)=>({t:now+i*60000,o:100,c:101,h:110,l:90,v:0}));
const contextBars=Array.from({length:120},(_,i)=>({t:now-(120-i)*60000,o:99,c:100,h:109,l:89,v:0}));
const chart={symbol:'OANDA:XAUUSD',interval:'1',status:'Live',candles:bars,drawings:[],intervals:[{value:'1',label:'1M'},{value:'1H',label:'1H'}]};
window.calls=[];
api.get=async p=>p.includes('/history')?{symbol:'XAUUSD',available:true,differentFeed:false}:p.includes('/drawings')?{drawings:[]}:p.includes('/pairs')?{pairs:[{pair:'Gold / USD',symbol:'OANDA:XAUUSD',fixed:2}]}:p.includes('/chart')?chart:p.includes('/skins')?{skins:[],backgrounds:[]}:p.includes('/indicators')?{attached:[]}:{themes:[],alerts:[],channels:[]};
api.post=async(p,b)=>{calls.push(b);if(b.action==='open')return {found:true,gap:false,start:now,end:bars.at(-1).t,context:contextBars,contextStart:contextBars[0].t,candles:bars.slice(0,6)};if(b.action==='context')return {context:contextBars,contextStart:contextBars[0].t};if(b.action==='next')return {found:true,gap:false,candles:[bars[6]]};if(b.action==='periods')return {periods:[]};return chart};api.put=async()=>({});
await markets({bus:{on:()=>()=>{}},features:[]},document.querySelector('#app'),{});window.ready=true;
</script></body></html>`;
const server=http.createServer((req,res)=>{if(req.url==='/'){res.setHeader('Content-Type','text/html');return res.end(html)}const f=path.join(root,decodeURIComponent(req.url.split('?')[0]));if(!f.startsWith(root+path.sep)){res.statusCode=403;return res.end()}fs.readFile(f,(e,d)=>{if(e){res.statusCode=404;return res.end()}res.setHeader('Content-Type',f.endsWith('.js')?'text/javascript':f.endsWith('.css')?'text/css':'application/octet-stream');res.end(d)})});
(async()=>{const {default:binary}=await import('@sparticuz/chromium');await new Promise(r=>server.listen(0,'127.0.0.1',r));const browser=await chromium.launch({executablePath:await binary.executablePath(),args:binary.args,headless:true});try{
{const mobile=process.argv[2]==='mobile';
 const page=await browser.newPage({viewport:mobile?{width:390,height:844}:{width:1200,height:800},hasTouch:mobile,isMobile:mobile});const errors=[];page.on('pageerror',e=>errors.push(e.message));
 await page.goto('http://127.0.0.1:'+server.address().port+'/');await page.waitForFunction(()=>window.ready);
 await page.locator('.history-open').click();const modal=page.locator('.modal--history');await modal.waitFor();
 await modal.getByRole('button',{name:'Start replay'}).click();
 const panel=page.locator('.chart-replay');await panel.waitFor();
 // The collapsible order panel is gone; Send to journal is here instead.
 assert.equal(await panel.getByRole('button',{name:'More'}).count(),0,'no More panel');
 await panel.getByRole('button',{name:'Journal'}).click();
 await page.locator('.modal-backdrop .modal').getByText('Send to journal').waitFor();
 await page.locator('.modal-backdrop .modal').getByRole('button',{name:'Close'}).click();
 await panel.getByRole('button',{name:'+1 candle'}).click();await page.waitForFunction(()=>window.calls.some(c=>c.action==='next'));
 await page.getByRole('button',{name:'Full screen chart'}).click();
 await page.locator('.history-open').last().click();await page.locator('.modal--history').waitFor();
 assert.deepEqual(errors,[]);await page.close();console.log('OK — '+(mobile?'mobile':'desktop')+' historical replay panel, send to journal, one-candle step and fullscreen entry in Chromium');
}
}finally{await browser.close();server.close()}})().catch(e=>{console.error(e);server.close();process.exitCode=1});
