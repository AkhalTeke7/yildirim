/** Geometry guard for the permanent rail and independently centred split favourites. */
const assert = require('node:assert/strict');
const fs = require('node:fs');
const { chromium } = require('playwright-core');
(async () => {
 const executablePath = process.env.CHROMIUM_PATH || await (await import('@sparticuz/chromium')).default.executablePath();
 const browser = await chromium.launch({ executablePath, args:['--no-sandbox'], headless:true });
 try {
  const page = await browser.newPage();
  const css = fs.readFileSync('app/src/main/assets/remote/styles/dossier.css','utf8');
  const bento = fs.readFileSync('app/src/main/assets/remote/styles/bento.css','utf8');
  for (const skin of ['classic','bento']) for (const full of [false,true]) for (const split of [false,true]) for (const width of [1000,1568,1920]) {
   await page.setViewportSize({width,height:900});
   await page.setContent(`<div class="${skin==='bento'?'b-classic-chart':''}"><section class="chart-card ${full?'chart-card--full':''} ${split?'chart-card--split':''}"><div class="chart-commandbar"><div class="chart-topbar"><div class="chart-intervals">1M 3M 5M 15M 30M</div><span class="chart-select">300 bars</span></div><div class="chart-pinned-tools-dock"><div class="chart-pinned-tools">${'<button class="chart-pinned-tool">↗</button>'.repeat(17)}</div></div><div class="chart-controls"><div class="chart-toolbar__tools">${'<button>Action</button>'.repeat(5)}</div></div></div><div class="chart-body"><aside class="chart-tool-sidebar"><div class="chart-tool-sidebar__scroll"><div class="chart-drawing-rail"><button>Draw</button></div><div class="chart-tool-sidebar__actions"><button>Undo</button><button>Redo</button><button>Clear</button></div></div></aside><div class="chart-grid"><div class="chart"></div></div></div></section></div>`);
   if(skin==='bento') await page.addStyleTag({content:bento});
   await page.addStyleTag({content:skin==='bento'?`@scope (.b-classic-chart) {${css.replace(/:root\b/g,':scope')}}`:css});
   await page.addStyleTag({content:'.chart-card{height:750px!important;margin:0!important;width:100%!important;position:relative!important;inset:auto!important}.chart-body{height:600px!important}.chart-grid{height:600px!important}.chart{height:600px!important}.chart-controls button{width:40px}.chart-pinned-tools{display:flex}.chart-pinned-tool{width:32px;height:32px;flex:0 0 32px}'});
   const left=await page.locator('.chart-topbar').boundingBox();
   const right=await page.locator('.chart-controls').boundingBox();
   const rail=await page.locator('.chart-tool-sidebar').boundingBox();
   const plot=await page.locator('.chart-grid').boundingBox();
   assert(rail.width>40 && rail.height>300,`${skin}/${full}/${split}: permanent vertical rail`);
   assert(rail.x+rail.width<=plot.x, 'rail is left of plots, never overlays candles');
   if(split){
    const bar=await page.locator('.chart-pinned-tools').boundingBox();
    assert(Math.abs(bar.x+bar.width/2-((left.x+left.width+right.x)/2))<1, `${skin}/${full}/${width}: favourites stay centred`);
    assert(bar.y+bar.height<=plot.y+1, 'favourites remain outside all plots');
    const buttons = await page.locator('.chart-pinned-tool').all();
    const first = await buttons[0].boundingBox();
    const last = await buttons.at(-1).boundingBox();
    assert(Math.abs(first.y-last.y)<1, 'all favourite tools remain on one line');
    assert(bar.x>=left.x+left.width && bar.x+bar.width<=right.x, 'favourites use only the gap between controls');
    await page.locator('.chart-pinned-tools').evaluate(node => { node.scrollLeft = node.scrollWidth; });
    const end = await buttons.at(-1).boundingBox();
    assert(end.x+end.width<=bar.x+bar.width+1, 'last tool remains fully reachable by scrolling');
   }
  }
  console.log('OK — Classic/Bento single/split/fullscreen left rail and centred split favourites at 1000/1568/1920px');
 } finally {await browser.close();}
})().catch(error=>{console.error(error);process.exit(1)});
