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
  for(const skin of ['classic','bento']) for(const full of [false,true]) for(const count of [1,2,4,6,9]) for(const width of [390,1568]) {
   await page.setViewportSize({width,height:900});
   const actions=['Play','+1 candle','Speed 1×','Journal','Exit'].map(t=>`<button class="${skin==='bento'?'b-btn b-replay-play':'button button--ghost chart-replay-play'}">${t}</button>`).join('');
   const transport=skin==='classic'?`<div class="chart-replay"><div class="chart-replay__head"><span class="chart-replay__title">REPLAY · 1M</span><span class="chart-replay__stamp">2025-11-09 19:11 · close 4014.735</span><span>4%</span></div><div class="chart-replay__progress"></div><div class="history-row">${actions}</div><details class="chart-replay__status"><summary>Status</summary><div class="history-status">Replay ready: only revealed candles.</div></details></div>`:`<div class="b-replay-panel"><div class="b-replay-transport__meta"><span>REPLAY · 1M</span><span>2025-11-09 19:11 · close 4014.735</span><span>4%</span><span>12 revealed</span></div><div class="b-replay-transport__progress"></div><div class="b-replay-transport__actions"><div class="b-scroll-x">${actions}</div></div><details class="b-replay-transport__status"><summary>Status</summary><p>Replay ready: only revealed candles.</p></details></div>`;
   const layout={1:'single',2:'split-v',4:'grid',6:'six',9:'nine'}[count];
   await page.setContent(`<div class="${skin==='bento'?'b-classic-chart':''}"><section class="chart-card ${full?'chart-card--full':''}"><div class="chart-commandbar"><div class="chart-controls"><div class="chart-toolbar__tools"><button class="button button--ghost history-open" aria-label="Replay backtest"><svg class="icon-art" viewBox="0 0 24 24"><path fill="#a4e04b" d="M2 2h20v20H2z"/></svg><span>Replay</span></button></div></div></div><div class="chart-body"><aside class="chart-tool-sidebar"></aside><div class="chart-grid" data-layout="${layout}">${'<div class="chart"></div>'.repeat(count)}</div><div class="chart-replay-host">${transport}</div></div></section></div>`);
   if(skin==='bento')await page.addStyleTag({content:bento});
   await page.addStyleTag({content:skin==='bento'?`@scope (.b-classic-chart) {${classic.replace(/:root\b/g,':scope')}}`:classic});
   await page.addStyleTag({content:'body{margin:0}.chart-card{width:100%;height:850px;position:relative!important;inset:auto!important}.chart-body{height:700px!important}.chart-grid{height:100%!important;min-height:0!important}.chart{height:100%!important;min-height:0!important}*{box-sizing:border-box}'});
   const chart=await page.locator('.chart-grid').boundingBox();
   const workspace=await page.locator('.chart-body').boundingBox();
   const strip=await page.locator('.chart-replay-host').boundingBox();
   assert(strip.height<=95,`${skin}/${width}: strip height ${strip.height}`);
   assert(Math.abs(strip.x-workspace.x)<2 && Math.abs(strip.width-workspace.width)<2, 'footer spans the entire workspace regardless of pane count');
   assert(strip.y>=chart.y+chart.height-1,'footer is below every pane, not over candles or time axes');
   assert.equal(await page.locator('.chart .chart-replay-host').count(),0);
   const launch=page.getByRole('button',{name:'Replay backtest'});
   assert(await launch.isVisible(),'Replay entry action stays visible');
   assert((await launch.locator('svg').boundingBox()).width>=16,'Replay icon is visible');
   assert(await launch.locator('span').evaluate(e=>getComputedStyle(e).display!=='none' && parseFloat(getComputedStyle(e).fontSize)>0),'Replay label is visible in fullscreen too');
   const play=page.getByRole('button',{name:'Play',exact:true});
   assert(await play.isVisible(), 'Play is visible initially');
   assert(await play.evaluate(e=>getComputedStyle(e).backgroundColor!==getComputedStyle(e).color),'Play has distinct foreground and background');
   await page.locator('summary').click();
   assert(await page.locator('details').getAttribute('open')!==null,'status remains available on demand');
  }
  console.log('OK — Classic/Bento replay footer spans 1/2/4/6/9 panels below plots, with visible Replay/Play actions in normal/fullscreen at phone/desktop widths');
 }finally{await browser.close()}
})().catch(e=>{console.error(e);process.exit(1)});
