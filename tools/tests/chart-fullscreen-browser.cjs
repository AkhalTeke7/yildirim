/* Browser regression fixture: npm install --no-save --package-lock=false playwright-core @sparticuz/chromium
 * Run with Chromium's shared library path configured as required on the host:
 * node tools/tests/chart-fullscreen-browser.cjs [desktop|mobile] [real|fallback]
 * No Android runtime or live backend is involved. */
const fs = require('fs'), path = require('path'), http = require('http'), assert = require('assert');
const { chromium } = require('playwright-core');
const root = path.resolve(__dirname, '../../app/src/main/assets/remote');
const html = `<!doctype html><html><head><meta name="viewport" content="width=device-width,initial-scale=1"><link rel="stylesheet" href="/styles/dossier.css"></head><body><main id="app"></main><script type="module">
import {api} from '/js/api.js'; import markets from '/js/views/markets.js';
let chart={symbol:'XAUUSD',interval:'1',status:'Live',candles:Array.from({length:200},(_,i)=>({t:1700000000000+i*60000,o:100,c:101,h:102,l:99,v:10})),intervals:[{value:'1',label:'1M'}]};
api.get=async p=>p.includes('/pairs')?{pairs:[{pair:'Gold / USD',symbol:'XAUUSD',fixed:2}]}:p.includes('/markets/chart')?chart:p.includes('/skins')?{skins:[],backgrounds:[]}:p.includes('/indicators/chart')?{attached:[]}:{themes:[],alerts:[],channels:['Phone','Telegram']};
window.posts=[]; api.post=async(p,b)=>{window.posts.push({p,b});return chart}; api.put=async()=>({});
window.ctx={bus:{on:()=>()=>{}},features:[]}; await markets(window.ctx,document.querySelector('#app'),{});
</script></body></html>`;
const server=http.createServer((req,res)=>{ if(req.url==='/'){res.setHeader('Content-Type','text/html');return res.end(html)} const filename=path.join(root, decodeURIComponent(req.url.split('?')[0])); if(!filename.startsWith(root+path.sep)){res.statusCode=403;return res.end()} fs.readFile(filename,(err,data)=>{if(err){res.statusCode=404;return res.end()} res.setHeader('Content-Type', filename.endsWith('.js')?'text/javascript': filename.endsWith('.css')?'text/css':'application/octet-stream');res.end(data)}); });
(async()=>{
  const { default: binary } = await import('@sparticuz/chromium');
  await new Promise(r=>server.listen(0,'127.0.0.1',r));
  const browser=await chromium.launch({executablePath:await binary.executablePath(),args:binary.args,headless:true});
  try {
    const mobile=process.argv[2]==='mobile', fallback=process.argv[3]==='fallback';
    const page=await browser.newPage({viewport:mobile?{width:390,height:844}:{width:1360,height:768}});
    page.setDefaultTimeout(15000); const errors=[];page.on('pageerror',e=>errors.push(e.message));
    if (fallback) await page.addInitScript(() => { Element.prototype.requestFullscreen = () => Promise.reject(new Error('blocked')); });
    await page.goto(`http://127.0.0.1:${server.address().port}/`);
    await page.waitForSelector('.chart', { timeout: 20000 });
    await page.waitForTimeout(500);
    await page.getByRole('button',{name:'Full screen chart'}).click();
    await page.waitForTimeout(200);
    assert(await page.locator('.chart-card--full').count());
    if (!fallback) assert(await page.evaluate(() => document.fullscreenElement === document.documentElement), 'browser entered actual fullscreen');
    else assert.equal(await page.evaluate(() => document.fullscreenElement), null, 'fullscreen request was blocked');
    const symbolPicker = page.locator('.chart-full-symbol-slot .chart-instrument__picker');
    const symbolTrigger = symbolPicker.locator('.chart-instrument__trigger');
    assert.equal((await symbolTrigger.innerText()).trim(), 'XAUUSD', 'Classic fullscreen shows only the bare symbol');
    const symbolBounds = await symbolPicker.boundingBox(), intervalBounds = await page.locator('.chart-intervals').boundingBox();
    assert(symbolBounds.x < intervalBounds.x && symbolBounds.x + symbolBounds.width <= intervalBounds.x + 1,
      'the symbol selector sits immediately to the left of timeframe controls');
    await symbolTrigger.click();
    assert(await page.locator('.chart-full-symbol-slot .chart-instrument__menu').isVisible(),
      'the compact selector opens the normal symbol-selection menu');
    async function openAlert() {
      await page.getByRole('button',{name:'Alert',exact:true}).click();
      const box=await page.locator('.chart canvas').boundingBox();
      const x=box.x+box.width*0.55, y=box.y+box.height*0.5;
      await page.mouse.move(x,y); await page.mouse.down(); await page.mouse.move(x,y-20); await page.mouse.up();
      const dialog=page.locator('.modal[role="dialog"]'); await dialog.waitFor();
      assert(await dialog.getByText('Create price alert').isVisible());
      const button=dialog.getByRole('button',{name:'Save alert'}), r=await button.boundingBox();
      assert(await page.evaluate(({x,y})=>document.elementFromPoint(x,y)?.closest('.modal')!==null,{x:r.x+r.width/2,y:r.y+r.height/2}), 'modal is above the fullscreen card and receives pointer events');
      return dialog;
    }
    let dialog=await openAlert();
    assert.equal(await dialog.locator('select').nth(1).inputValue(), 'none', 'chart alerts default to ordinary price alerts');
    // An Escape key closes the top modal before the chart.
    await page.keyboard.press('Escape'); await page.waitForTimeout(200);
    assert.equal(await dialog.count(),0); assert.equal(await page.locator('.chart-card--full').count(),1,'Escape closes modal before chart');
    dialog=await openAlert();
    const inputs=dialog.locator('input'); await inputs.nth(0).fill('105.25'); await inputs.nth(1).fill('Fullscreen test');
    await dialog.locator('select').nth(0).selectOption('Telegram');
    await dialog.locator('select').nth(1).selectOption('mss1m');
    await dialog.getByRole('button',{name:'Save alert'}).click();
    await page.waitForFunction(()=>window.posts.some(p=>p.p==='/api/alerts'));
    const post=await page.evaluate(()=>window.posts.find(p=>p.p==='/api/alerts'));
    assert.equal(post.b.target,'105.25');assert.equal(post.b.note,'Fullscreen test');assert.equal(post.b.channel,'Telegram');assert.equal(post.b.confirmationMode,'mss1m');
    assert.equal(await page.locator('.chart-card--full').count(),1,'saving does not exit fullscreen');
    assert.deepEqual(errors,[]);
    console.log(`OK — ${mobile?'mobile':'desktop'} ${fallback?'fallback':'browser fullscreen'} alert visibility, interaction, Escape and save`);
  } finally {await browser.close();server.close();}
})().catch(e=>{console.error(e);server.close();process.exitCode=1;});
