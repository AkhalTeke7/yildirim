/** Real save, page reload, and per-pane restore against the preview phone API. */
const assert = require('node:assert/strict');
const {spawn} = require('node:child_process');
const {chromium} = require('playwright-core');
let server, browser;
(async () => {
  const base = 'http://127.0.0.1:18096';
  server = spawn(process.execPath, ['tools/preview-dashboard.mjs'], {env:{...process.env, PORT:'18096'}});
  await new Promise((ok, fail) => { server.stdout.on('data', d => { if (String(d).includes('serving ')) ok(); }); server.once('exit', fail); });
  const binary = (await import('@sparticuz/chromium')).default;
  browser = await chromium.launch({executablePath:await binary.executablePath(),args:binary.args.filter(a=>a!=='--single-process')});
  for (const skin of ['index','bento']) {
    const page = await browser.newPage({viewport:skin==='index' ? {width:1568,height:900} : {width:390,height:844}});
    page.setDefaultTimeout(6500);
    const selectShape = async (label, id) => {
      await page.getByRole('button',{name:/^Chart layout/}).click();
      await page.locator('.chart-layout-item').filter({hasText:label}).click();
      await page.locator(`.chart-grid[data-layout="${id}"]`).waitFor();
    };
    const post = (path,data) => page.request.post(base+'/api/markets/'+path,{data});
    await post('panes/layout',{layout:'grid'});
    await post('chart/open',{symbol:'EURUSD',interval:'30'});
    await post('panes/open',{index:1,symbol:'EURUSD',interval:'15'});
    await post('panes/layout',{layout:'single'});
    await page.goto(`${base}/${skin}.html#/markets`);
    await selectShape('Two columns','split-v');
    await page.getByRole('button',{name:'Save layout',exact:true}).click();
    await selectShape('Four panes','grid');
    await page.getByRole('button',{name:/^Chart layout/}).click();
    for (const width of [390, 1568]) {
      await page.setViewportSize({width,height:900});
      const [input, save] = await Promise.all(['input','button'].map(tag => page.locator(`.chart-layout-presets__save ${tag}`).boundingBox()));
      assert(Math.abs(input.y - save.y) < 1 && Math.abs(input.height - save.height) < 1, `${skin}/${width}: input and Save align`);
    }
    await page.locator('.chart-layout-presets input').fill('Four feeds');
    await page.locator('.chart-layout-presets').getByRole('button',{name:'Save layout',exact:true}).click();
    const saved=await page.evaluate(()=>JSON.parse(localStorage.getItem('yildirim.chart.layoutPresets.v1')));
    assert.equal(saved.length,2);
    assert.equal(saved[0].name,'Four feeds');
    assert.equal(saved[0].panes.length,4);
    assert(new Set(saved[0].panes.map(p=>p.interval)).size>1);
    assert(new Set(saved[0].panes.map(p=>p.symbol)).size>1);
    await page.locator('.chart-layout-item').filter({hasText:'One chart'}).click();
    await page.locator('.chart-grid[data-layout="single"]').waitFor();
    await post('panes/layout',{layout:'grid'});
    await post('chart/open',{symbol:'XAUUSD',interval:'5'});
    await post('panes/open',{index:1,symbol:'BTCUSD',interval:'60'});
    await post('panes/layout',{layout:'single'});
    await page.reload();
    const writes=[];page.on('request',r=>{if(r.method()==='POST' && /markets\/(?:panes|chart)\/open$/.test(r.url())) writes.push(r.postDataJSON());});
    await page.getByRole('button',{name:/^Chart layout/}).click();
    const load=page.locator('.chart-layout-preset__load').filter({hasText:'Four feeds'});
    for(const p of saved[0].panes) assert((await load.textContent()).includes(p.symbol));
    await load.click();
    await page.waitForSelector('.chart-card:not([inert]) .chart-grid[data-layout="grid"]');
    assert.deepEqual(writes,saved[0].panes.map((p,index)=>index?{...p,index}:p));
    const actual = await (await page.request.get(base+'/api/markets/panes')).json();
    assert.deepEqual(actual.panes.map(p=>[p.symbol,p.interval]), saved[0].panes.map(p=>[p.symbol,p.interval]));
    assert.deepEqual(actual.panes.slice(0,2).map(p=>[p.symbol,p.interval]), [['EURUSD','30'],['EURUSD','15']]);
    await page.getByRole('button',{name:/^Chart layout/}).click();
    page.once('dialog',d=>d.accept());
    await page.getByRole('button',{name:'Remove saved layout: Four feeds'}).click();
    assert.equal(await page.locator('.chart-layout-preset__load').count(),1);
    await page.close(); console.log(`${skin}: two saved layouts, labelled feeds, persistence and ordered restore OK`);
  }
})().catch(err=>{console.error(err);process.exitCode=1;}).finally(async()=>{await browser?.close();server?.kill();});
