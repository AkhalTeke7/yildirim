/** Real layout regression for the chart shared by Classic and Bento.
 * npm install --no-save --package-lock=false playwright-core @sparticuz/chromium
 * node tools/tests/chart-multi-workspace-browser.cjs
 * Optionally set CHROMIUM_PATH to use an installed browser. */
const assert = require('node:assert/strict');
const fs = require('node:fs');
const { chromium } = require('playwright-core');
(async () => {
  const executablePath = process.env.CHROMIUM_PATH || await (await import('@sparticuz/chromium')).default.executablePath();
  const browser = await chromium.launch({ executablePath, args: ['--no-sandbox'], headless: true });
  try {
    const css = fs.readFileSync('app/src/main/assets/remote/styles/dossier.css', 'utf8');
    const page = await browser.newPage();
    const counts = {single:1,'split-v':2,'split-h':2,grid:4,six:6,nine:9};
    for (const [width,height] of [[360,740],[700,900],[720,900],[1280,800],[1568,900],[1920,1080],[2560,1440]]) {
      await page.setViewportSize({width,height});
      for (const scoped of [false,true]) {
        await page.setContent(`<html><head></head><body><div class="${scoped ? 'b-classic-chart' : ''}"><div class="chart-card"><div class="chart-card__head">Chart</div><div class="chart-commandbar"><div class="chart-topbar">Intervals</div><div class="chart-pinned-tools-dock"><div class="chart-pinned-tools">${'<div class="chart-pinned-tool"><button class="chart-pinned-tool__action">✦</button></div>'.repeat(16)}</div></div><div class="chart-controls">Controls</div></div><div class="chart-body"><aside class="chart-tool-sidebar"><div class="chart-tool-sidebar__scroll"><div class="chart-drawing-rail"><button class="button button--icon">A</button></div></div></aside><div class="chart-grid" data-layout="single"><div class="chart"><canvas></canvas></div></div></div></div></div></body></html>`);
        await page.addStyleTag({content: scoped ? `@scope (.b-classic-chart) { ${css.replace(/:root\b/g, ':scope')} }` : css});
        const grid = page.locator('.chart-grid');
        const sample = async () => grid.evaluate(el => {
          const rect = el.getBoundingClientRect(), body = el.parentElement.getBoundingClientRect();
          const rail = el.parentElement.querySelector('.chart-tool-sidebar').getBoundingClientRect();
          return {rect:rect.toJSON(),body:body.toJSON(),rail:rail.toJSON(), cells:[...el.children].map(child => child.getBoundingClientRect().toJSON()), scrollWidth:document.documentElement.scrollWidth, viewport:innerWidth};
        });
        const checkStrip = async () => {
          const rail = await page.locator('.chart-pinned-tools').evaluate(el => {
            const buttons = [...el.querySelectorAll('button')];
            const strip = el.getBoundingClientRect(), bar = el.closest('.chart-commandbar').getBoundingClientRect();
            el.scrollLeft = el.scrollWidth;
            return { shift: strip.x + strip.width/2 - (bar.x + bar.width/2), width: strip.width, rows: new Set(buttons.map(b => b.getBoundingClientRect().top)).size,
              last: buttons.at(-1).getBoundingClientRect().right, edge: el.getBoundingClientRect().right,
              overflow: el.scrollWidth - el.clientWidth };
          });
          assert.equal(rail.rows, 1, 'every pinned tool stays on one line');
          assert(rail.last <= rail.edge + 1, 'last tool is reachable');
          if (width >= 1568) {
            assert(rail.overflow <= 1, 'wide command row fits all sixteen tools');
            assert(rail.width <= 515, 'desktop strip uses compact spacing');
            assert(rail.shift > 0, 'desktop dock is biased towards chart settings');
          }
        };
        const single = await sample();
        for (const [layout,count] of Object.entries(counts)) {
          await grid.evaluate((el, [layout,count]) => {
            el.closest('.chart-card').classList.toggle('chart-card--split',count>1);
            el.dataset.layout = layout;
            while (el.children.length < count) { const child = document.createElement('div'); child.className = 'chart chart--pane'; child.append(document.createElement('canvas')); el.append(child); }
            while (el.children.length > count) el.lastElementChild.remove();
          }, [layout,count]);
          if (count > 1) await checkStrip();
          const box = await sample();
          assert(box.rect.height >= single.rect.height - 2, `${width}/${scoped}/${layout}: workspace must not shrink`);
          assert(Math.abs(box.rail.width-single.rail.width) < 1, `${width}/${scoped}/${layout}: rail width stable`);
          assert(Math.abs(box.rail.height-box.rect.height) < 2, `${width}/${scoped}/${layout}: rail fills workspace`);
          assert(box.cells.every(r => r.height >= 180 && r.left >= box.rect.left-1 && r.right <= box.rect.right+1 && r.bottom <= box.rect.bottom+1), `${width}/${scoped}/${layout}: panes fit with usable height`);
          assert(box.scrollWidth <= box.viewport+2, `${width}/${scoped}/${layout}: no horizontal overflow`);
        }
        await page.locator('.chart-card').evaluate(el => el.classList.add('chart-card--full'));
        for (const [layout,count] of Object.entries(counts)) {
          await grid.evaluate((el,[layout,count]) => {
            el.closest('.chart-card').classList.toggle('chart-card--split',count>1);
            el.dataset.layout=layout;
            while(el.children.length<count) { const e=document.createElement('div'); e.className='chart chart--pane'; el.append(e); }
            while(el.children.length>count) el.lastElementChild.remove();
          },[layout,count]);
          if (count > 1) await checkStrip();
          const box=await sample();
          assert(box.cells.every(r => r.height > 0 && r.bottom <= box.rect.bottom+1 && r.right <= box.rect.right+1), `${width}/${scoped}/${layout}: fullscreen panes fit`);
          assert(Math.abs(box.rail.height-box.rect.height)<2, `${width}/${scoped}/${layout}: fullscreen rail matches`);
        }
      }
    }
    console.log('OK — single and multi-chart workspace size, rails, narrow layouts and fullscreen');
  } finally { await browser.close(); }
})().catch(e => { console.error(e); process.exitCode=1; });
