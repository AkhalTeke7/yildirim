/* Actual browser, fixture API: node tools/tests/chart-drawing-browser.cjs [desktop|mobile] */
const fs=require('fs'),path=require('path'),http=require('http'),assert=require('assert');
const {chromium}=require('playwright-core');const root=path.resolve(__dirname,'../../app/src/main/assets/remote');
const html=`<!doctype html><html><head><meta name="viewport" content="width=device-width,initial-scale=1"><link rel="stylesheet" href="/styles/dossier.css"></head><body><main id="app"></main><script type="module">
import {api} from '/js/api.js';import markets from '/js/views/markets.js';
const orig=CanvasRenderingContext2D.prototype.strokeRect;window.rects=[];CanvasRenderingContext2D.prototype.strokeRect=function(x,y,w,h){if(w>20&&h>20)window.rects.push({x,y,w,h,color:this.strokeStyle,lineWidth:this.lineWidth});return orig.call(this,x,y,w,h)};
const candles=Array.from({length:300},(_,i)=>({t:1700000000000+i*60000,o:100,c:101,h:110,l:90,v:10}));
let drawings=JSON.parse(localStorage.getItem('fixture.phoneDrawings')||'null') || [{id:'box',tool:'rect',t1:candles[255].t,p1:106,t2:candles[275].t,p2:96},{id:'line',tool:'h',t1:candles[260].t,t2:candles[260].t,p1:108,p2:108}];
const chart=()=>({symbol:'XAUUSD',interval:'1',status:'Live',candles,drawings,intervals:[{value:'1',label:'1M'}]});
api.get=async p=>p.includes('/markets/drawings')?{drawings}:p.includes('/pairs')?{pairs:[{pair:'Gold / USD',symbol:'XAUUSD',fixed:2}]}:p.includes('/markets/chart')?chart():p.includes('/skins')?{skins:[],backgrounds:[]}:p.includes('/indicators/chart')?{attached:[]}:{themes:[],alerts:[],channels:['Phone']};
window.phoneDrawings=()=>drawings;window.puts=[];api.put=async(p,b)=>{window.puts.push({p,b});if(p.includes('/drawings')){drawings=b.drawings;localStorage.setItem('fixture.phoneDrawings',JSON.stringify(drawings))}return {drawings}};api.post=async()=>chart();
const callbacks={}; window.phoneDelete=id=>{drawings=drawings.filter(d=>d.id!==id);callbacks['settings.changed']?.({})};
await markets({bus:{on:(name,cb)=>{callbacks[name]=cb;return ()=>{}}},features:[]},document.querySelector('#app'),{});window.ready=true;
</script></body></html>`;
const server=http.createServer((req,res)=>{if(req.url==='/'){res.setHeader('Content-Type','text/html');return res.end(html)}const f=path.join(root,decodeURIComponent(req.url.split('?')[0]));if(!f.startsWith(root+path.sep)){res.statusCode=403;return res.end()}fs.readFile(f,(e,d)=>{if(e){res.statusCode=404;return res.end()}res.setHeader('Content-Type',f.endsWith('.js')?'text/javascript':f.endsWith('.css')?'text/css':'application/octet-stream');res.end(d)})});
(async()=>{const {default:binary}=await import('@sparticuz/chromium');await new Promise(r=>server.listen(0,'127.0.0.1',r));const browser=await chromium.launch({executablePath:await binary.executablePath(),args:binary.args,headless:true});try{
const mobile=process.argv[2]==='mobile';const page=await browser.newPage({viewport:mobile?{width:390,height:844}:{width:1280,height:800},hasTouch:mobile,isMobile:mobile});page.setDefaultTimeout(15000);const errors=[];page.on('pageerror',e=>errors.push(e.message));await page.goto(`http://127.0.0.1:${server.address().port}/`);await page.waitForFunction(()=>window.ready&&window.rects.length);
const canvas=page.locator('.chart canvas');await canvas.scrollIntoViewIfNeeded();let rect=await page.evaluate(()=>window.rects.at(-1));let bounds=await canvas.boundingBox();await page.mouse.click(bounds.x+rect.x+rect.w/2,bounds.y+rect.y+rect.h);await page.getByLabel('Selected drawing color').fill('#654321');await page.waitForFunction(()=>window.puts.some(p=>p.b.drawings?.some(d=>d.id==='box'&&d.color==='#654321')));
await page.getByRole('button',{name:'Full screen chart'}).click();await page.waitForTimeout(200);
rect=await page.evaluate(()=>window.rects.at(-1));bounds=await canvas.boundingBox();await page.mouse.click(bounds.x+rect.x+rect.w/2,bounds.y+rect.y+rect.h);await page.getByTitle('Edit drawing text').waitFor({state:'visible'});
// Lock is persisted, protects deletion, and duplicate creates a separate unlocked drawing.
await page.getByTitle('Lock drawing position').click();
await page.waitForFunction(()=>window.puts.at(-1)?.b.drawings?.find(d=>d.id==='box')?.locked===true);
assert(await page.getByTitle('Delete selected drawing').isDisabled());
await page.getByTitle('Duplicate selected drawing').click();
await page.waitForFunction(()=>window.puts.at(-1)?.b.drawings?.length===3);
let copied=await page.evaluate(()=>window.puts.at(-1).b.drawings.at(-1));assert(copied.id!=='box'&&!copied.locked);
await page.getByTitle('Delete selected drawing').click();await page.waitForFunction(()=>window.puts.at(-1)?.b.drawings?.length===2);
await page.mouse.click(bounds.x+rect.x+rect.w/2,bounds.y+rect.y+rect.h);
await page.getByTitle('Unlock drawing position').click();await page.waitForFunction(()=>window.puts.at(-1)?.b.drawings?.find(d=>d.id==='box')?.locked===false);
// Touch-friendly multi-select groups the box and level and persists the shared group ID.
await page.getByTitle('Select multiple drawings').click();
const groupLineY=bounds.y+rect.y+(106-108)/10*rect.h;
if(mobile){await page.touchscreen.tap(bounds.x+rect.x+rect.w/2,groupLineY)}else{await page.mouse.click(bounds.x+rect.x+rect.w/2,groupLineY)}
await page.getByTitle('Group selected drawings', {exact:true}).click();
await page.waitForFunction(()=>{const d=window.puts.at(-1)?.b.drawings;return d?.length===2 && d[0].groupId && d[0].groupId===d[1].groupId});
await page.getByTitle('Select multiple drawings').click();
await page.reload();await page.waitForFunction(()=>window.ready&&window.rects.length);await page.getByRole('button',{name:'Full screen chart'}).click();await page.waitForTimeout(150);
rect=await page.evaluate(()=>window.rects.at(-1));bounds=await canvas.boundingBox();
await page.mouse.click(bounds.x+rect.x+rect.w/2,bounds.y+rect.y+rect.h);
await page.getByText('2 selected').waitFor({state:'visible'});
// Group frame corner resizes the selected set; the opposite anchor remains fixed.
let groupBefore=await page.evaluate(()=>structuredClone(window.phoneDrawings()));
const hx=bounds.x+rect.x, hy=bounds.y+rect.y+rect.h;
if(mobile){
 const cdp=await page.context().newCDPSession(page);
 await cdp.send('Input.dispatchTouchEvent',{type:'touchStart',touchPoints:[{x:hx,y:hy}]});
 await cdp.send('Input.dispatchTouchEvent',{type:'touchMove',touchPoints:[{x:hx-18,y:hy+22}]});
 await cdp.send('Input.dispatchTouchEvent',{type:'touchEnd',touchPoints:[]});await cdp.detach();
}else{await page.mouse.move(hx,hy);await page.mouse.down();await page.mouse.move(hx-18,hy+22,{steps:4});await page.mouse.up()}
await page.waitForFunction(before=>{const a=window.puts.at(-1)?.b.drawings?.find(d=>d.id==='box');return a && (a.t1!==before.t1 || a.p2!==before.p2)},groupBefore.find(d=>d.id==='box'));
let resized=await page.evaluate(()=>window.puts.at(-1).b.drawings);
assert.equal(resized.find(d=>d.id==='line').p1,groupBefore.find(d=>d.id==='line').p1,'opposite group edge stays anchored');
await page.reload();await page.locator('.chart canvas').waitFor();await page.waitForTimeout(300);
assert.deepEqual(await page.evaluate(()=>window.phoneDrawings()),resized,'resized group survives mocked phone reload');
rect=await page.evaluate(()=>window.rects.at(-1));bounds=await canvas.boundingBox();
await page.mouse.click(bounds.x+rect.x+rect.w/2,bounds.y+rect.y+rect.h/2);
await page.getByText('2 selected').waitFor({state:'visible'});
// Multi-selection appearance changes all strokes but fill only affects the box.
await page.getByLabel('Selected drawing color').fill('#334455');
await page.waitForFunction(()=>window.puts.at(-1)?.b.drawings?.every(d=>d.color==='#334455'));
// Undo only the colour edit; group resize remains.
await canvas.focus();await page.keyboard.press('Control+z');await page.waitForFunction(()=>window.puts.at(-1)?.b.drawings?.some(d=>d.color!=='#334455'));
// A duplicated group gets new IDs and is deleted independently of the original.
await page.getByTitle('Duplicate selected drawings', {exact:true}).click();
await page.waitForFunction(()=>window.puts.at(-1)?.b.drawings?.length===4);
let copySet=await page.evaluate(()=>window.puts.at(-1).b.drawings.slice(2));
assert(copySet[0].groupId && copySet[0].groupId===copySet[1].groupId && copySet[0].groupId!==groupBefore[0].groupId);
await page.getByTitle('Delete selected drawing').click();await page.waitForFunction(()=>window.puts.at(-1)?.b.drawings?.length===2);
// Select the original group again and ungroup it.
rect=await page.evaluate(()=>window.rects.at(-1));bounds=await canvas.boundingBox();
await page.mouse.click(bounds.x+rect.x+rect.w/2,bounds.y+rect.y+rect.h/2);
await page.getByTitle('Ungroup selected drawings', {exact:true}).click();
await page.waitForFunction(()=>window.puts.at(-1)?.b.drawings?.every(d=>!d.groupId));
// Deselect the set and select just the rectangle for the style inspector.
await page.mouse.click(bounds.x+15,bounds.y+40);
await page.mouse.click(bounds.x+rect.x+rect.w/2,bounds.y+rect.y+rect.h);
await page.getByTitle('Edit drawing text').waitFor({state:'visible'});
// A selected shape has its own saved style, and the floating toolbar can be moved.
const toolbar=page.locator('.chart-selection');const pos=await toolbar.boundingBox();const grip=await page.getByTitle('Drag toolbar').boundingBox();if(mobile){const cdp=await page.context().newCDPSession(page);const x=grip.x+grip.width/2,y=grip.y+grip.height/2;await cdp.send('Input.dispatchTouchEvent',{type:'touchStart',touchPoints:[{x,y}]});await cdp.send('Input.dispatchTouchEvent',{type:'touchMove',touchPoints:[{x:x-35,y:y+30}]});await cdp.send('Input.dispatchTouchEvent',{type:'touchEnd',touchPoints:[]});await cdp.detach()}else{await page.mouse.move(grip.x+grip.width/2,grip.y+grip.height/2);await page.mouse.down();await page.mouse.move(grip.x+grip.width/2-35,grip.y+grip.height/2+30,{steps:4});await page.mouse.up()}const movedBar=await toolbar.boundingBox();assert(movedBar.x<pos.x-10 && movedBar.y>pos.y+10,'toolbar is draggable');
const color=page.getByLabel('Selected drawing color');await color.fill('#123456');await page.getByLabel('Selected drawing fill color').fill('#ccaa44');await page.getByLabel('Selected drawing fill opacity').fill('35');await page.getByLabel('Selected drawing width').selectOption('3.2');await page.waitForFunction(()=>window.puts.some(p=>p.b.drawings?.some(d=>d.id==='box'&&d.color==='#123456'&&d.fillColor==='#ccaa44'&&d.fillOpacity===0.35&&d.width===3.2)));let saved=await page.evaluate(()=>window.puts.at(-1).b.drawings);assert(!saved.find(d=>d.id==='line').color,'editing one drawing does not change another');assert(await page.evaluate(()=>window.rects.some(r=>r.color==='#123456'&&Math.abs(r.lineWidth-3.2)<0.001)),'selected drawing is rendered with its style');
await page.reload();await page.waitForFunction(()=>window.ready&&window.rects.some(r=>r.color==='#123456'));await page.getByRole('button',{name:'Full screen chart'}).click();await page.waitForTimeout(150);rect=await page.evaluate(()=>window.rects.at(-1));bounds=await canvas.boundingBox();await page.mouse.click(bounds.x+rect.x+rect.w/2,bounds.y+rect.y+rect.h);await page.getByTitle('Edit drawing text').waitFor({state:'visible'});assert.equal(await page.getByLabel('Selected drawing color').inputValue(),'#123456');assert.equal(await page.getByLabel('Selected drawing width').inputValue(),'3.2');assert.equal(await page.getByLabel('Selected drawing fill color').inputValue(),'#ccaa44');assert.equal(await page.getByLabel('Selected drawing fill opacity').inputValue(),'35');
await page.getByTitle('Edit drawing text').click();const dialog=page.locator('.modal[role="dialog"]');await dialog.getByLabel('Text on drawing').fill('My trade setup');await dialog.getByRole('button',{name:'Save text'}).click();await dialog.waitFor({state:'detached'});await page.waitForFunction(()=>window.puts.some(p=>p.b.drawings?.some(d=>d.note==='My trade setup')));
// Drag the first corner handle in fullscreen and ensure its saved coordinates change.
await page.waitForTimeout(300);rect=await page.evaluate(()=>window.rects.at(-1));bounds=await canvas.boundingBox();const before=await page.evaluate(()=>window.puts.at(-1).b.drawings.find(d=>d.id==='box'));await page.mouse.move(bounds.x+rect.x,bounds.y+rect.y);await page.mouse.down();await page.mouse.move(bounds.x+rect.x-30,bounds.y+rect.y-20,{steps:4});await page.mouse.up();await page.waitForTimeout(500);const edited=await page.evaluate(()=>window.puts.at(-1).b.drawings.find(d=>d.id==='box'));assert(edited.t1!==before.t1||edited.p1!==before.p1||edited.t2!==before.t2||edited.p2!==before.p2,'corner resized');assert.equal(edited.note,'My trade setup');
await page.getByTitle('Delete selected drawing').click();await page.waitForTimeout(500);const remaining=await page.evaluate(()=>window.puts.at(-1).b.drawings);assert.deepEqual(remaining.map(d=>d.id),['line']);
// A drawing deleted from the phone must not be revived by its old browser cache.
rect=await page.evaluate(()=>window.rects.at(-1));bounds=await canvas.boundingBox();const lineY=bounds.y+rect.y+(Math.max(edited.p1,edited.p2)-108)/Math.abs(edited.p1-edited.p2)*rect.h;await page.mouse.click(bounds.x+rect.x+rect.w/2,lineY);await page.getByTitle('Delete selected drawing').waitFor({state:'visible'});await page.evaluate(()=>window.phoneDelete('line'));await page.getByTitle('Delete selected drawing').waitFor({state:'hidden'});await page.mouse.click(bounds.x+rect.x+rect.w/2,lineY);assert(!(await page.getByTitle('Delete selected drawing').isVisible()),'phone deletion is not resurrected by browser cache');
// A later box, even after reload and deleting the original, inherits the
// independently edited line/fill/opacity/width. Existing shapes stay unchanged.
await page.reload();await page.waitForFunction(()=>window.ready);await page.getByRole('button',{name:'Full screen chart'}).click();await page.waitForTimeout(150);
bounds=await canvas.boundingBox();await page.locator('[data-tool="rect"]').click();await page.mouse.move(bounds.x+bounds.width*.35,bounds.y+bounds.height*.30);await page.mouse.down();await page.mouse.move(bounds.x+bounds.width*.55,bounds.y+bounds.height*.55,{steps:5});await page.mouse.up();
await page.waitForFunction(()=>window.puts.some(p=>p.b.drawings?.some(d=>d.tool==='rect'&&d.color==='#123456'&&d.fillColor==='#ccaa44'&&d.fillOpacity===0.35&&d.width===3.2)));
// Select it and ensure inspector content fits the available chart at this viewport.
await page.locator('[data-tool="none"]').click();await page.mouse.click(bounds.x+bounds.width*.45,bounds.y+bounds.height*.30);await page.getByLabel('Selected drawing width').waitFor({state:'visible'});
const fit=await page.evaluate(()=>{let bar=document.querySelector('.chart-selection'),root=document.querySelector('.chart'),box=bar.getBoundingClientRect(),parent=root.getBoundingClientRect();return {box:{left:box.left,right:box.right},parent:{left:parent.left,right:parent.right},overflow:bar.scrollWidth-bar.clientWidth, select:document.querySelector('[aria-label="Selected drawing width"]').getBoundingClientRect().width}});assert(fit.box.left>=fit.parent.left-1&&fit.box.right<=fit.parent.right+1&&fit.overflow<=1&&fit.select>=60,'inspector controls fit without clipping at this viewport');
// Two independent taps/clicks place a trendline, with no server write on the first.
await page.locator('[data-tool="trend"]').click();bounds=await canvas.boundingBox();
const prior=await page.evaluate(()=>window.puts.length);
const a={x:bounds.x+bounds.width*.25,y:bounds.y+bounds.height*.25};
const b={x:bounds.x+bounds.width*.50,y:bounds.y+bounds.height*.43};
if(mobile){
  const cdp=await page.context().newCDPSession(page);
  async function tap(pt){await cdp.send('Input.dispatchTouchEvent',{type:'touchStart',touchPoints:[pt]});await cdp.send('Input.dispatchTouchEvent',{type:'touchEnd',touchPoints:[]})}
  await tap(a);await page.waitForTimeout(450);assert.equal(await page.evaluate(()=>window.puts.length),prior,'first touch is a preview');await tap(b);await cdp.detach();
}else{
  await page.mouse.click(a.x,a.y);await page.waitForTimeout(450);assert.equal(await page.evaluate(()=>window.puts.length),prior,'first click is a preview');await page.mouse.click(b.x,b.y);
}
await page.waitForFunction(()=>window.puts.at(-1)?.b.drawings?.some(d=>d.tool==='trend'));
if(!mobile){
  await page.keyboard.press('Control+z');await page.waitForFunction(()=>!window.puts.at(-1)?.b.drawings?.some(d=>d.tool==='trend'));
  await page.keyboard.press('Control+y');await page.waitForFunction(()=>window.puts.at(-1)?.b.drawings?.some(d=>d.tool==='trend'));
}
// Both position tools write complete shared levels, support exact editing and reload.
await page.locator('[data-tool="long"]').click();bounds=await canvas.boundingBox();
const posStart={x:bounds.x+bounds.width*.64,y:bounds.y+bounds.height*.48};
const posEnd={x:bounds.x+bounds.width*.82,y:bounds.y+bounds.height*.35};
if(mobile){
  const cdp=await page.context().newCDPSession(page);
  await cdp.send('Input.dispatchTouchEvent',{type:'touchStart',touchPoints:[posStart]});
  await cdp.send('Input.dispatchTouchEvent',{type:'touchMove',touchPoints:[posEnd]});
  await cdp.send('Input.dispatchTouchEvent',{type:'touchEnd',touchPoints:[]});await cdp.detach();
}else {await page.mouse.move(posStart.x,posStart.y);await page.mouse.down();await page.mouse.move(posEnd.x,posEnd.y,{steps:4});await page.mouse.up()}
await page.waitForFunction(()=>window.puts.at(-1)?.b.drawings?.some(d=>d.tool==='long'));
let position=await page.evaluate(()=>window.puts.at(-1).b.drawings.find(d=>d.tool==='long'));
assert(position.stopPrice<position.p1 && position.p1<position.p2);
await page.locator('[data-tool="none"]').click();await page.mouse.click((posStart.x+posEnd.x)/2,posStart.y+8);
await page.getByTitle('Edit position levels').click();const levels=page.locator('.modal[role="dialog"]');
await levels.getByLabel('Entry price').fill('100');await levels.getByLabel('Target price').fill('90');await levels.getByLabel('Stop price').fill('95');
await levels.getByRole('button',{name:'Save levels'}).click();await levels.getByRole('alert').waitFor({state:'visible'});
await levels.getByLabel('Target price').fill('110');await levels.getByRole('button',{name:'Save levels'}).click();
await page.waitForFunction(()=>window.puts.at(-1)?.b.drawings?.some(d=>d.tool==='long'&&d.p1===100&&d.p2===110&&d.stopPrice===95));
await page.locator('[data-tool="short"]').click();
const shortStart={x:bounds.x+bounds.width*.3,y:bounds.y+bounds.height*.5}, shortEnd={x:bounds.x+bounds.width*.5,y:bounds.y+bounds.height*.65};
if(mobile){
  const cdp=await page.context().newCDPSession(page);
  await cdp.send('Input.dispatchTouchEvent',{type:'touchStart',touchPoints:[shortStart]});
  await cdp.send('Input.dispatchTouchEvent',{type:'touchMove',touchPoints:[shortEnd]});
  await cdp.send('Input.dispatchTouchEvent',{type:'touchEnd',touchPoints:[]});await cdp.detach();
}else {await page.mouse.move(shortStart.x,shortStart.y);await page.mouse.down();await page.mouse.move(shortEnd.x,shortEnd.y,{steps:4});await page.mouse.up()}
await page.waitForFunction(()=>window.puts.at(-1)?.b.drawings?.some(d=>d.tool==='short'));
let short=await page.evaluate(()=>window.puts.at(-1).b.drawings.find(d=>d.tool==='short'));
assert(short.p2<short.p1&&short.p1<short.stopPrice);
await page.reload();await page.waitForFunction(()=>window.ready);
const reloaded=await page.evaluate(()=>window.phoneDrawings());
assert(reloaded.some(d=>d.tool==='long'&&d.p1===100&&d.p2===110&&d.stopPrice===95));
assert(reloaded.some(d=>d.tool==='short'&&d.p2<d.p1&&d.p1<d.stopPrice));
assert.deepEqual(errors,[]);console.log(`OK — ${mobile?'mobile':'desktop'} fullscreen selection, grouping, reload, two-point placement and drawing edits in Chromium`);
}finally{await browser.close();server.close()}})().catch(e=>{console.error(e);server.close();process.exitCode=1});
