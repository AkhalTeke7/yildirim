const assert = require('node:assert/strict');
const fs = require('node:fs');
const {chromium} = require('playwright-core');
(async()=>{
 const executablePath = process.env.CHROMIUM_PATH || await (await import('@sparticuz/chromium')).default.executablePath();
 const browser=await chromium.launch({executablePath,args:['--no-sandbox'],headless:true});
 try {
  const page=await browser.newPage();
  const classic=fs.readFileSync('app/src/main/assets/remote/styles/dossier.css','utf8');
  const bento=fs.readFileSync('app/src/main/assets/remote/styles/bento.css','utf8');
  for(const skin of ['classic','bento']) for(const width of [320,390,768,1568]) {
   await page.setViewportSize({width,height:900});
   const actions=['Play','+1 candle','Speed 1×','Journal','Exit'].map(t=>`<button class="${skin==='bento'?'b-btn':'button button--ghost'}">${t}</button>`).join('');
   const transport=skin==='classic'?`<div class="chart-replay"><div class="chart-replay__head"><span class="chart-replay__title">REPLAY · 1M</span><span class="chart-replay__stamp">2025-11-09 19:11 · close 4014.735</span><span>4%</span></div><div class="chart-replay__progress"></div><div class="history-row">${actions}</div><details class="chart-replay__status"><summary>Status</summary><div class="history-status">Replay ready: only revealed candles.</div></details></div>`:`<div class="b-replay-panel"><div class="b-replay-transport__meta"><span>REPLAY · 1M</span><span>2025-11-09 19:11 · close 4014.735</span><span>4%</span><span>12 revealed</span></div><div class="b-replay-transport__progress"></div><div class="b-replay-transport__actions"><div class="b-scroll-x">${actions}</div></div><details class="b-replay-transport__status"><summary>Status</summary><p>Replay ready: only revealed candles.</p></details></div>`;
   await page.setContent(`<div class="${skin==='bento'?'b-classic-chart':''}"><div class="chart" style="width:100%;height:700px;position:relative"><div class="chart-replay-host">${transport}</div></div></div>`);
   if(skin==='bento')await page.addStyleTag({content:bento});
   await page.addStyleTag({content:skin==='bento'?`@scope (.b-classic-chart) {${classic.replace(/:root\b/g,':scope')}}`:classic});
   await page.addStyleTag({content:'body{margin:0}.chart{min-height:0!important}*{box-sizing:border-box}'});
   const chart=await page.locator('.chart').boundingBox();
   const strip=await page.locator('.chart-replay-host').boundingBox();
   assert(strip.height<=95,`${skin}/${width}: strip height ${strip.height}`);
   assert(strip.x>=chart.x&&strip.x+strip.width<=chart.x+chart.width,'fits chart width');
   assert(Math.abs(strip.y+strip.height-(chart.y+chart.height-30))<3,'docked above the time axis');
   await page.locator('summary').click();
   assert(await page.locator('details').getAttribute('open')!==null,'status remains available on demand');
  }
  console.log('OK — Classic/Bento replay bars stay compact at bottom at 320/390/768/1568px; status expands on demand');
 }finally{await browser.close()}
})().catch(e=>{console.error(e);process.exit(1)});
