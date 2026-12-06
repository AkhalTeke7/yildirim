/** Real AI proposal height and tool animation geometry.
 * npm install --no-save --package-lock=false playwright-core @sparticuz/chromium
 * node tools/tests/ai-proposal-browser.cjs
 */
const assert = require('node:assert/strict');
const { createServer } = require('node:http');
const { readFile } = require('node:fs/promises');
const { resolve } = require('node:path');
const { chromium } = require('playwright-core');
(async () => {
  const root = resolve('app/src/main/assets/remote');
  const server = createServer(async (req, res) => {
    try {
      if (req.url === '/') {
        res.setHeader('Content-Type', 'text/html');
        return res.end('<!doctype html><link rel="stylesheet" href="/styles/bento.css"><link rel="stylesheet" href="/styles/bento-desktop.css"><main></main>');
      }
      const path = resolve(root, '.' + req.url.split('?')[0]);
      if (!path.startsWith(root + '/')) { res.writeHead(403); return res.end(); }
      res.setHeader('Content-Type', path.endsWith('.js') ? 'text/javascript' : path.endsWith('.css') ? 'text/css' : 'application/octet-stream');
      res.end(await readFile(path));
    } catch { res.writeHead(404); res.end(); }
  });
  await new Promise(resolve => server.listen(0, '127.0.0.1', resolve));
  let browser;
  try {
    const executablePath = process.env.CHROMIUM_PATH || await (await import('@sparticuz/chromium')).default.executablePath();
    browser = await chromium.launch({ executablePath, args: ['--no-sandbox'], headless: true });
    const page = await browser.newPage();
    await page.goto(`http://127.0.0.1:${server.address().port}`);
    for (const width of [390, 1568]) {
      await page.setViewportSize({width,height:800});
      await page.reload();
      await page.evaluate(async()=>{
        const {api}=await import('/js/api.js');
        const ai=(await import('/js/bento/views/ai.js')).default;
        const callbacks={}; window.emit=(name,data)=>callbacks[name]?.(data);
        window.alertWrites=[];
        api.get=async path=>path.includes('/skills')?{skills:[{id:'guide',name:'Guide'}]}:path.includes('/providers')?{active:'demo',providers:[{id:'demo',name:'Demo',keyless:true}]}:{messages:[{role:'assistant',content:'A long answer. '.repeat(700),time:1}]};
        api.post=async(path,body)=>{window.alertWrites.push({path,body});return {saved:true}};
        const view=await ai({parts:[],on:(name,fn)=>{callbacks[name]=fn;return ()=>{}},toast(){},go(){},closeSheet(){}});
        document.querySelector('main').append(view.node);
        window.emit('ai.proposal',{skillId:'guide',proposal:{id:'a',pair:'BTC / USD',level:'40000',direction:'below',channel:'Phone'}});
        window.emit('ai.proposal',{skillId:'guide',proposal:{id:'a',pair:'BTC / USD',level:'40000',direction:'below',channel:'Phone'}});
      });
      assert.equal(await page.locator('.b-ai-proposal').count(),1,'socket retries do not duplicate proposals');
      const card=page.locator('.b-ai-proposal');
      assert((await card.boundingBox()).height>140,'proposal keeps content height after a long response');
      const save=page.getByRole('button',{name:'Save as alert'});
      await save.scrollIntoViewIfNeeded();
      assert(await save.isVisible(),'Save remains reachable on phone and desktop');
      await save.click();
      await page.waitForFunction(()=>window.alertWrites.length===1);
      assert.equal((await page.evaluate(()=>window.alertWrites[0])).body.direction,'below','saving preserves requested direction');
      assert.equal(await page.locator('.b-ai-proposal').count(),0,'successful save removes only the saved proposal');
      await page.evaluate(()=>{
        window.emit('ai.delta',{skillId:'guide',runId:'r',text:'Preparing the request…'});
        window.emit('ai.tool',{skillId:'guide',runId:'r',tool:'draft_alert'});
      });
      assert(await page.locator('.b-ai-deck__card').last().evaluate(e=>e.classList.contains('b-ai-deck__card--tool')),'tool phase wins over previous text');
      await page.evaluate(()=>window.emit('ai.round',{skillId:'guide',runId:'r'}));
      assert(await page.locator('.b-ai-deck__card').last().evaluate(e=>e.classList.contains('b-ai-deck__card--processing')));
      await page.evaluate(()=>window.emit('ai.delta',{skillId:'guide',runId:'r',text:'**Ready**'}));
      assert(await page.locator('.b-ai-deck__card').last().evaluate(e=>e.classList.contains('b-ai-deck__card--responding')));
      const positioned=await page.locator('.b-ai-bolt').first().evaluate(e=>e.parentElement.getAttribute('transform'));
      assert(positioned.includes('translate'),'animation scaling cannot override the bolt’s placement');
    }
    console.log('OK — real AI CSS at phone/desktop widths: proposal Save visible, deduped, saves direction; tool/processing/responding states and fixed bolt placement');
  } finally {
    await browser?.close();
    await new Promise(resolve => server.close(resolve));
  }
})().catch(error => { console.error(error); process.exitCode = 1; });
