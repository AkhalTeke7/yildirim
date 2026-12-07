/* Browser regressions for Bento state, controls, navigation and replay.
 * All data below is fixture data, not a paired phone.
 *
 * npm install --no-save --package-lock=false playwright-core @sparticuz/chromium
 * node tools/tests/bento-request-browser.cjs
 */
const assert = require('node:assert/strict');
const fs = require('node:fs');
const http = require('node:http');
const path = require('node:path');
const { chromium } = require('playwright-core');
const root = path.resolve(__dirname, '../../app/src/main/assets/remote');

const timerFixture = `
  window.__now = Date.parse('2026-11-16T12:00:00Z');
  Date.now = () => window.__now;
  window.__timers = new Map();
  let timerId = 0;
  window.setInterval = (fn, ms) => { const id = ++timerId; window.__timers.set(id, {fn, ms}); return id; };
  window.clearInterval = id => window.__timers.delete(id);
  window.fireIntervals = async ms => { for (const entry of [...window.__timers.values()]) if (entry.ms === ms) await entry.fn(); };
`;

const fixtures = {
  checklist: `
    import { api } from '/js/api.js';
    import checklist from '/js/bento/views/checklist.js';
    import { closeSheet } from '/js/bento/kit.js';
    let groups = [{ id:'market', title:'Market', items:[
      {id:'a',label:'First question',checked:false}, {id:'b',label:'Second question',checked:false}
    ] }];
    let listener = null;
    const state = window.fixture = { writes:[], pending:[], reads:0, errors:[],
      emit:() => listener?.(), external:() => { groups[0].items[1].checked = true; } };
    const view = () => {
      const rows = groups.map(g => ({...g, items:g.items.map(i=>({...i})),
        done:g.items.filter(i=>i.checked).length, total:g.items.length}));
      const all = rows.flatMap(g=>g.items), done = all.filter(i=>i.checked).length;
      return { groups:rows, total:all.length, done, remaining:all.length-done,
        ready:all.length>0 && done===all.length, pair:'Gold', pairLabel:'Gold', setup:'', setupLabel:'No setup',
        timeframe:'15M', pairs:['Gold'], setups:[], timeframes:['15M'], isDefault:false };
    };
    api.get = async () => { state.reads++; return view(); };
    api.put = async (url, body) => new Promise((resolve,reject) => {
      state.writes.push(JSON.parse(JSON.stringify(body)));
      state.pending.push(ok => {
        if (!ok) { reject(new Error('Write failed')); return; }
        if (body.setItem) {
          const item=groups.flatMap(g=>g.items).find(i=>i.id===body.setItem.id);
          if (item) item.checked=body.setItem.checked;
        }
        if (body.reset) groups.forEach(g=>g.items.forEach(i=>{ i.checked=false; }));
        if (body.groups) {
          const old=groups.flatMap(g=>g.items);
          groups=body.groups.map(g=>({...g,items:body.items.filter(i=>i.group===g.id).map(i=>({...i,checked:!!old.find(x=>x.id===i.id)?.checked}))}));
        }
        resolve(view());
      });
    });
    state.finish = ok => state.pending.shift()?.(ok);
    const result = await checklist({on:(name,cb)=>{listener=cb; return ()=>{listener=null;};},
      toast:(message)=>state.errors.push(message), closeSheet, go:()=>{}});
    document.querySelector('#app').append(result.node); state.dispose=result.dispose; window.ready=true;
  `,
  sessions: `
    import { api } from '/js/api.js';
    import sessions from '/js/bento/views/sessions.js';
    const state = window.fixture = {calls:0, fail:false, clock:'23:40',
      sessions:[{city:'Sydney',open:true,opensAt:'18:00',closesAt:'01:30',hint:'Closes soon',segments:[{start:0,end:90},{start:1080,end:1440}]},
        {city:'London',open:false,opensAt:'08:00',closesAt:'17:00',hint:'Opens later',segments:[{start:480,end:1020}]}]};
    api.get = async () => { state.calls++; if(state.fail) throw Error('offline');
      return {clock:state.clock,zone:'Europe/Berlin',date:'Monday',utcOffset:'+01:00',sessions:state.sessions}; };
    const result=await sessions({}); document.querySelector('#app').append(result.node);
    state.dispose=result.dispose; window.ready=true;
  `,
  news: `
    import { api } from '/js/api.js';
    import news from '/js/bento/views/news.js';
    import { closeSheet } from '/js/bento/kit.js';
    const params=new URLSearchParams(location.search);
    if(params.has('now')) window.__now=Date.parse(params.get('now'));
    const zone=params.get('zone')||'UTC';
    const state = window.fixture = {calls:[], version:0, failNext:false, holdNext:false, aborted:0};
    const formatter=new Intl.DateTimeFormat('en-US',{timeZone:zone,year:'numeric',month:'2-digit',day:'2-digit',hour:'2-digit',minute:'2-digit',second:'2-digit',hourCycle:'h23'});
    function wall(instant) {
      const parts=Object.fromEntries(formatter.formatToParts(new Date(instant)).map(p=>[p.type,p.value]));
      return Date.UTC(+parts.year,+parts.month-1,+parts.day,+parts.hour,+parts.minute,+parts.second);
    }
    function localMidnight(day) {
      let candidate=day;
      for(let i=0;i<3;i++) candidate+=day-wall(candidate);
      return candidate;
    }
    function payload(offset) {
      const now=window.__now, day=Math.floor(wall(now)/86400000)*86400000;
      const dow=new Date(day).getUTCDay();
      const actualOffset=offset === null ? ((dow===0||dow===6)?1:0) : offset;
      const mondayDay=day-((dow+6)%7)*86400000+actualOffset*7*86400000;
      const days=Array.from({length:5},(_,i)=>localMidnight(mondayDay+i*86400000));
      const event=(i,name)=>({time:days[i]+12*3600000,title:name+' '+state.version,
        country:'US',importance:1,actual:'',forecast:'1',previous:'0',unit:''});
      return {weekOffset:actualOffset,timeZone:zone,serverTime:now,from:days[0],
        days,events:[event(0,'Monday event'),event(1,'Tuesday event')]};
    }
    api.get = (path, options={}) => {
      if(path.startsWith('/api/news/countries')) return Promise.resolve({countries:['US','ERL']});
      const url=new URL(path,location.origin), q=url.searchParams.get('week');
      const offset=q===null?null:Number(q); state.calls.push({path,offset});
      if(state.failNext) { state.failNext=false; return Promise.reject(new Error('Feed offline')); }
      if(state.holdNext) { state.holdNext=false; return new Promise((resolve,reject)=>{
        options.signal?.addEventListener('abort',()=>{state.aborted++;reject(new Error('aborted'));},{once:true});
        state.resolveHeld=()=>resolve(payload(offset));
      }); }
      return Promise.resolve(payload(offset));
    };
    const result=await news({params:params.has('week')?{week:params.get('week')}:{},toast:()=>{},closeSheet,go:()=>{}});
    document.querySelector('#app').append(result.node); state.dispose=result.dispose; window.ready=true;
  `,
  instruments: `
    import { createMarketInstrument } from '/js/bento/market-instrument.js';
    const pairs=[{symbol:'BINANCE:BTCUSDT',pair:'Bitcoin / Tether'},{symbol:'ETHUSD',pair:'Ethereum / USD'},
      {symbol:'XAUUSD',pair:'Gold / USD'},{symbol:'EURUSD',pair:'EUR / USD'},{symbol:'US500USD',pair:'S&P / USD'}];
    const widget=createMarketInstrument({onSelect:async()=>true});
    widget.update({pairs,quotes:new Map(),current:{symbol:pairs[0].symbol},replay:false});
    document.querySelector('#app').append(widget.node); window.fixture={dispose:widget.dispose};window.ready=true;
  `,
  indicators: `
    import { api } from '/js/api.js';
    import indicators from '/js/bento/views/indicators.js';
    import { closeSheet, openSheet } from '/js/bento/kit.js';
    const params=new URLSearchParams(location.search);
    const state=window.fixture={runs:[],writes:[],failSave:!params.has('chart'),toasts:[]};
    const item={id:'study',title:'Study',symbol:'EURUSD',interval:'15',visible:true,overlay:true,
      code:'indicator("Study")',settings:{length:'12',kept:'old'},
      inputs:[{id:'length',title:'Length',kind:'INT',default:'10'}]};
    api.get=async path=>{
      if(path.startsWith('/api/markets/chart')) return {symbol:'EURUSD',interval:'15'};
      if(path.startsWith('/api/indicators/library')) return {scripts:[]};
      if(path.startsWith('/api/indicators/compatibility')) return {engine:'fixture'};
      if(path.startsWith('/api/indicators/chart/study')) return item;
      if(path.startsWith('/api/indicators/chart')) return {attached:[item],hidden:[]};
      throw Error('Unexpected GET '+path);
    };
    api.post=(path,body)=>{
      if(path!=='/api/indicators/run') throw Error('Unexpected POST '+path);
      state.runs.push(JSON.parse(JSON.stringify(body)));
      if(state.runs.length===1 && params.has('chart')) return Promise.reject(Error('Live run unavailable'));
      if(state.runs.length===1) return new Promise(resolve=>{state.resolveRun=resolve;});
      return Promise.resolve({inputs:[]});
    };
    api.put=async(path,body)=>{state.writes.push(JSON.parse(JSON.stringify(body)));
      if(state.failSave){state.failSave=false;throw Error('Save failed');} Object.assign(item,body); return item;};
    const result=await indicators({chartTarget:{symbol:'EURUSD',interval:'15',paneIndex:2},
      toast:(message)=>state.toasts.push(message),closeSheet,go:()=>{},on:()=>()=>{}});
    if(params.has('chart')) {
      const parent=openSheet({title:'Chart tools',chart:true,body:result.node}); state.parent=parent;
    } else document.querySelector('#app').append(result.node);
    state.dispose=result.dispose; window.ready=true;
  `,
  ai: `
    import { api } from '/js/api.js';
    import ai from '/js/bento/views/ai.js';
    import { closeSheet } from '/js/bento/kit.js';
    // The real shell places the route below its desktop header.
    document.querySelector('#app').style.cssText='position:relative;margin-top:84px';
    const handlers={};
    const state=window.fixture={skills:[{id:'daily-brief',name:'Daily brief',builtin:true,tagline:'Start here'},
      {id:'custom-1',name:'My custom',builtin:false,tagline:'A custom skill'}],
      providers:[{id:'demo',name:'Offline demo',keyless:true},{id:'live',name:'Live provider',hasKey:true,model:'model'}],
      active:'demo',routes:[],threads:{'daily-brief':Array.from({length:25},(_,i)=>({role:i%2?'assistant':'user',content:'Long message '+i+' '+('market structure '.repeat(40)),time:1000+i})),
        'custom-1':[{role:'assistant',content:'Custom thread',time:1000}]}, toasts:[], deletes:[], posts:[], skillsReads:0};
    state.emit=(name,data)=>handlers[name]?.(data);
    state.listenerCount=()=>Object.keys(handlers).length;
    api.get=async path=>{
      if(path==='/api/ai/skills') {
        state.skillsReads++;const snapshot=state.skills.map(x=>({...x}));
        if(state.holdSkills){state.holdSkills=false;return new Promise(resolve=>{state.releaseSkills=()=>resolve({skills:snapshot});});}
        return {skills:snapshot};
      }
      if(path==='/api/ai/providers') return {providers:state.providers,active:state.active};
      if(path.startsWith('/api/ai/threads/')) {
        const id=decodeURIComponent(path.split('/').at(-1)), rows=state.threads[id]||[];
        if(state.holdThread===id) {state.holdThread=null;return new Promise(resolve=>{state.releaseThread=()=>resolve({messages:rows});});}
        return {messages:rows};
      }
      if(path==='/api/ai/export') return {threads:state.threads};
      throw Error('Unexpected GET '+path);
    };
    api.post=async(path,body)=>{
      state.posts.push({path,body});
      if(path==='/api/ai/providers/activate'){state.active=body.id;return {ok:true};}
      if(path==='/api/ai/skills'){state.skills.push({id:'created',...body,builtin:false});state.threads.created=[];return {ok:true};}
      if(path==='/api/ai/chat') return new Promise(resolve=>{state.releaseChat=()=>resolve({messages:[{role:'assistant',content:'Late old reply'}]});});
      throw Error('Unexpected POST '+path);
    };
    api.del=async path=>{
      state.deletes.push(path);
      if(path.startsWith('/api/ai/skills/')) state.skills=state.skills.filter(x=>x.id!==decodeURIComponent(path.split('/').at(-1)));
      else if(path.startsWith('/api/ai/threads/')) state.threads[decodeURIComponent(path.split('/').at(-1))]=[];
      else if(path==='/api/ai/messages') state.threads={};
      return {ok:true};
    };
    const result=await ai({toast:message=>state.toasts.push(message),closeSheet,go:route=>state.routes.push(route),
      on:(name,callback)=>{handlers[name]=callback;return ()=>{delete handlers[name];}}});
    document.querySelector('#app').append(result.node);state.dispose=result.dispose;window.ready=true;
  `,
  replay: `
    import { api } from '/js/api.js';
    import { openHistoricalBacktestSheet } from '/js/bento/flows.js';
    const params=new URLSearchParams(location.search), short=params.has('short'), download=params.has('download'), stepping=params.has('stepping'), holes=params.has('holes');
    const first=Date.parse(params.has('wide')?'2020-01-31T05:00:00Z':'2023-01-31T05:00:00Z');
    const last=Date.parse(short?'2023-03-01T05:00:00Z':'2023-06-01T15:00:00Z');
    const state=window.fixture={info:download?{available:false}:{available:true,first,last,symbol:'EURUSD'},calls:[],painted:[]};
    api.get=async path=>path.includes('/progress')?{active:false}:{...state.info};
    api.post=async(path,body)=>{
      state.calls.push(JSON.parse(JSON.stringify(body)));
      if(body.action==='periods') return {periods:['2023']};
      if(body.action==='download') return new Promise(resolve=>{state.finishDownload=()=>{
        state.info={available:true,first,last,symbol:'EURUSD'}; resolve({imported:1,missing:[]}); };});
      const bar=t=>({t,o:1,h:1,l:1,c:1,v:1});
      if(body.action==='open') {
        const start=Date.parse(body.date+'T'+body.time+':00-05:00'); state.start=start;
        const seed=stepping?Array.from({length:6},(_,i)=>bar(start+i*60000)):[bar(start)];
        return {found:true,symbol:'EURUSD',start,end:last,context:[],candles:[...seed,bar(Date.parse('2023-06-01T05:00:00Z'))]};
      }
      if(body.action==='context') return {context:[],contextStart:state.start};
      if(body.action==='next' && stepping) {
        const n=(body.after-state.start)/60000;
        if(holes && n===5) return {found:true,gap:false,candles:[5,6,7].map(i=>bar(state.start+i*60000))};
        if(holes && n===7) return body.allowGap
          ? {found:true,gap:false,candles:[10,11,12,13,14].map(i=>bar(state.start+i*60000))}
          : {found:true,gap:true,candles:[]};
        if(n===5) return {found:true,gap:false,candles:Array.from({length:5},(_,i)=>bar(state.start+(5+i)*60000))};
        if(n===9) return {found:true,gap:true,candles:Array.from({length:5},(_,i)=>bar(state.start+(10+i)*60000))};
        if(n===14 && body.allowGap) return {found:true,gap:false,candles:Array.from({length:5},(_,i)=>bar(state.start+(20+i)*60000))};
      }
      return {found:false,candles:[]};
    };
    const overlay=document.createElement('div'), inspector=document.createElement('div');
    document.querySelector('#app').append(overlay,inspector);
    state.sheet=openHistoricalBacktestSheet({toast:()=>{}},'EURUSD',{
      overlay,inspector,enter:()=>{},exit:()=>{},paint:data=>state.painted.push(data)
    });
    window.ready=true;
  `,
};

const html = (fixture) => `<!doctype html><html lang="en" data-bento-ui="bento" data-bento-theme="night"><head>
<meta name="viewport" content="width=device-width, initial-scale=1">
<link rel="stylesheet" href="/styles/bento.css"><link rel="stylesheet" href="/styles/bento-desktop.css" media="(min-width: 721px)">
</head><body><main id="app"></main><script>${timerFixture}</script><script type="module">${fixture}</script></body></html>`;
const server = http.createServer((request, response) => {
  const url = new URL(request.url, 'http://localhost');
  if (url.pathname === '/' && fixtures[url.searchParams.get('fixture')]) {
    response.writeHead(200, {'content-type':'text/html'}); response.end(html(fixtures[url.searchParams.get('fixture')])); return;
  }
  const file = url.pathname === '/' ? path.join(root, 'index.html') : path.resolve(root, `.${decodeURIComponent(url.pathname)}`);
  if (!file.startsWith(root + path.sep)) { response.writeHead(403).end(); return; }
  fs.readFile(file, (error, data) => {
    if (error) { response.writeHead(404).end(); return; }
    const ext=path.extname(file), mime={'.html':'text/html','.js':'text/javascript','.css':'text/css','.svg':'image/svg+xml','.png':'image/png'}[ext] || 'application/octet-stream';
    response.writeHead(200, {'content-type':mime}); response.end(data);
  });
});

async function newFixture(browser, base, name, width=1100, query='') {
  const page=await browser.newPage({viewport:{width,height:800}});
  const errors=[]; page.on('pageerror', error=>errors.push(error.message));
  await page.goto(`${base}/?fixture=${name}${query}`);
  await page.waitForFunction(()=>window.ready===true);
  return {page,errors};
}
async function finish(page, ok) { await page.evaluate(value=>window.fixture.finish(value),ok); }

async function testChecklist(browser, base) {
  const {page,errors}=await newFixture(browser,base,'checklist',390);
  const a=page.locator('[data-item="a"]'), b=page.locator('[data-item="b"]');
  await a.evaluate(node=>{node.click();node.click();node.click();});
  assert.equal(await a.getAttribute('aria-pressed'),'true','rapid taps paint immediately');
  await page.waitForFunction(()=>window.fixture.writes.length===1);
  await page.evaluate(()=>{window.fixture.external();window.fixture.emit();});
  await finish(page,false);
  await page.waitForFunction(()=>window.fixture.writes.length===2); await finish(page,true);
  await page.waitForFunction(()=>window.fixture.writes.length===3); await finish(page,true);
  await page.waitForFunction(()=>window.fixture.reads>=2);
  assert.equal(await a.getAttribute('aria-pressed'),'true','last local intent survives an earlier failure');
  assert.equal(await b.getAttribute('aria-pressed'),'true','remote change is reloaded after pending writes');
  assert.deepEqual(await page.evaluate(()=>window.fixture.writes.map(w=>w.setItem.checked)),[true,false,true]);
  await b.click(); await page.waitForFunction(()=>window.fixture.writes.length===4); await finish(page,false);
  await page.waitForFunction(()=>document.querySelector('[data-item="b"]').getAttribute('aria-pressed')==='true');
  await page.getByRole('button',{name:'Edit the questions'}).click();
  const sheet=page.locator('.b-sheet[role="dialog"]');
  await sheet.getByLabel('Group name').fill('Renamed market');
  await sheet.getByLabel('Question 1',{exact:true}).fill('Edited question');
  await sheet.getByRole('button',{name:'Save list'}).click();
  await page.waitForFunction(()=>window.fixture.writes.length===5);
  const saved=await page.evaluate(()=>window.fixture.writes.at(-1));
  assert.equal(saved.groups[0].title,'Renamed market'); assert.equal(saved.items[0].label,'Edited question');
  await finish(page,true); await sheet.waitFor({state:'detached'});
  assert.equal(await a.locator('.b-check-row__box svg path').count(),1,'checked mark is a real tick');
  assert.deepEqual(errors,[]); await page.close();
}

async function testSessions(browser, base) {
  const {page,errors}=await newFixture(browser,base,'sessions');
  assert.equal(await page.locator('.b-session-hours__row').count(),2);
  assert.equal(await page.locator('.b-session-hours__row').first().locator('.b-session-hours__segment').count(),2,'overnight tail and evening stay separate');
  assert.equal(await page.locator('.b-clock circle[stroke-dasharray]').count(),3,'clock uses the same segments');
  const segments=await page.locator('.b-session-hours__row').first().locator('.b-session-hours__segment').evaluateAll(nodes=>nodes.map(n=>({left:n.style.left,width:n.style.width})));
  assert.equal(segments[0].left,'0%'); assert.equal(segments[1].left,'75%');
  await page.evaluate(async()=>{window.__now+=31000;window.fixture.clock='23:41';await window.fireIntervals(30000);});
  assert.equal(await page.locator('.b-clock__time').textContent(),'23:41');
  await page.evaluate(async()=>{window.__now+=31000;window.fixture.fail=true;await window.fireIntervals(30000);});
  assert.match(await page.locator('#app').innerText(),/Could not refresh the phone clock/);
  const calls=await page.evaluate(()=>window.fixture.calls);
  await page.evaluate(async()=>{window.fixture.dispose();window.__now+=31000;await window.fireIntervals(30000);});
  assert.equal(await page.evaluate(()=>window.fixture.calls),calls,'disposed view does not refresh');
  assert.deepEqual(errors,[]); await page.close();
}

async function testNews(browser, base) {
  const {page,errors}=await newFixture(browser,base,'news');
  await page.waitForSelector('[data-event]');
  await page.locator('.b-region--week .b-chip').nth(1).click();
  assert.match(await page.locator('.b-news-event').innerText(),/Tuesday event 0/);
  await page.evaluate(()=>{window.fixture.version=1;});
  await page.getByRole('button',{name:'Refresh',exact:true}).click();
  await page.waitForFunction(()=>document.querySelector('.b-news-event')?.textContent.includes('Tuesday event 1'));
  assert.equal(await page.locator('.b-news-event').count(),1,'selected day survives refresh');
  await page.evaluate(()=>{window.fixture.failNext=true;});
  await page.getByRole('button',{name:'Refresh',exact:true}).click();
  await page.waitForFunction(()=>document.querySelector('#app').textContent.includes('Showing the saved copy for this week'));
  assert.match(await page.locator('.b-news-event').innerText(),/Tuesday event 1/);
  // Same relative offset now means a different absolute week: no old fallback.
  await page.evaluate(async()=>{window.__now+=7*86400000;window.fixture.failNext=true;await window.fireIntervals(60000);});
  await page.waitForFunction(()=>document.querySelector('#app').textContent.includes('Feed offline'));
  assert.equal(await page.locator('.b-news-event').count(),0,'old week is not a fallback after rollover');
  assert.doesNotMatch(await page.locator('#app').innerText(),/Showing the saved copy for this week/);
  await page.evaluate(()=>{window.fixture.version=2;});
  await page.getByRole('button',{name:'Refresh',exact:true}).click();
  await page.waitForFunction(()=>document.querySelectorAll('.b-news-event').length===2);
  assert.match(await page.locator('.b-news-event').first().innerText(),/Monday event 2/,'old day filter is cleared for a new week');
  await page.evaluate(()=>window.fixture.dispose()); assert.deepEqual(errors,[]); await page.close();

  const other=await newFixture(browser,base,'news');
  await other.page.waitForSelector('[data-event]');
  await other.page.evaluate(()=>{window.fixture.holdNext=true;});
  await other.page.getByRole('button',{name:'Refresh',exact:true}).click();
  await other.page.waitForFunction(()=>typeof window.fixture.resolveHeld==='function');
  await other.page.getByRole('button',{name:'Next →'}).click();
  await other.page.waitForFunction(()=>window.fixture.aborted===1 && document.querySelector('#app').textContent.includes('Week 01'));
  assert.equal(await other.page.evaluate(()=>window.fixture.calls.at(-1).offset),1);
  assert.deepEqual(other.errors,[]); await other.page.close();

  for (const [requested, expected, disabled, direction, next] of [
    ['-999',-52,'← Previous','Next →',-51], ['999',8,'Next →','← Previous',7],
  ]) {
    const bound=await newFixture(browser,base,'news',1100,`&week=${requested}`);
    await bound.page.waitForSelector('[data-event]');
    assert.equal(await bound.page.evaluate(()=>window.fixture.calls[0].offset),expected,'deep link is clamped');
    assert.equal(await bound.page.getByRole('button',{name:disabled}).isDisabled(),true);
    await bound.page.getByRole('button',{name:direction}).click();
    await bound.page.waitForFunction(value=>window.fixture.calls.at(-1).offset===value,next);
    assert.deepEqual(bound.errors,[]); await bound.page.evaluate(()=>window.fixture.dispose()); await bound.page.close();
  }

  // The phone is still on Friday although UTC has reached Saturday. Automatic
  // following changes weeks only when Saturday begins in the phone's zone.
  const local=await newFixture(browser,base,'news',1100,'&zone=America%2FNew_York&now=2026-11-21T02%3A30%3A00Z');
  await local.page.waitForSelector('[data-event]');
  assert.match(await local.page.locator('.b-region--week').innerText(),/WEEK 00[\s\S]*Nov 16/);
  await local.page.evaluate(async()=>{window.__now=Date.parse('2026-11-21T05:30:00Z');window.fixture.failNext=true;await window.fireIntervals(60000);});
  await local.page.waitForFunction(()=>document.querySelector('#app').textContent.includes('Feed offline'));
  assert.equal(await local.page.locator('.b-news-event').count(),0,'Friday cache is not shown for the following week');
  await local.page.getByRole('button',{name:'Refresh',exact:true}).click();
  await local.page.waitForFunction(()=>document.querySelector('.b-region--week')?.textContent.includes('Nov 23'));
  assert.match(await local.page.locator('.b-region--week').innerText(),/WEEK 01/);
  await local.page.evaluate(async()=>{window.__now=Date.parse('2026-11-23T05:30:00Z');window.fixture.failNext=true;await window.fireIntervals(60000);});
  await local.page.waitForFunction(()=>document.querySelector('#app').textContent.includes('Showing the saved copy for this week'));
  assert.equal(await local.page.locator('.b-news-event').count(),2,'the same absolute week remains usable on Monday');
  assert.deepEqual(local.errors,[]); await local.page.evaluate(()=>window.fixture.dispose()); await local.page.close();

  const dst=await newFixture(browser,base,'news',1100,'&zone=America%2FNew_York&now=2026-03-07T23%3A00%3A00Z');
  await dst.page.waitForSelector('[data-event]');
  assert.match(await dst.page.locator('.b-region--week').innerText(),/WEEK 01[\s\S]*Mar 9/);
  await dst.page.evaluate(async()=>{window.__now=Date.parse('2026-03-09T14:00:00Z');window.fixture.failNext=true;await window.fireIntervals(60000);});
  await dst.page.waitForFunction(()=>document.querySelector('#app').textContent.includes('Showing the saved copy for this week'));
  assert.equal(await dst.page.locator('.b-news-event').count(),2,'week identity survives the DST weekend');
  assert.deepEqual(dst.errors,[]); await dst.page.evaluate(()=>window.fixture.dispose()); await dst.page.close();
}

async function testInstruments(browser, base) {
  const {page,errors}=await newFixture(browser,base,'instruments',390);
  assert.equal(await page.locator('.b-market-picker__mark text').textContent(),'BT');
  await page.getByRole('button',{name:'Choose chart instrument'}).click();
  const marks=await page.locator('.b-instrument-option').evaluateAll(rows=>Object.fromEntries(rows.map(row=>
    [row.dataset.symbol,row.querySelector('.b-instrument-option__mark text')?.textContent])));
  assert.deepEqual(marks,{'BINANCE:BTCUSDT':'BT','ETHUSD':'ET','XAUUSD':'XA','EURUSD':'EU','US500USD':'US'});
  assert(!Object.values(marks).includes('$'),'USD-quoted assets do not all receive the same dollar badge');
  assert.deepEqual(errors,[]); await page.evaluate(()=>window.fixture.dispose()); await page.close();
}

async function testIndicators(browser, base) {
  const {page,errors}=await newFixture(browser,base,'indicators',390);
  await page.getByRole('button',{name:'Settings',exact:true}).click();
  const sheet=page.locator('.b-sheet[role="dialog"]');
  await sheet.waitFor();
  const length=sheet.getByLabel('Length');
  await length.fill('34');
  await page.evaluate(()=>window.fixture.resolveRun({inputs:[{id:'length',title:'Length',kind:'INT',default:'10'},
    {id:'show',title:'Show boxes',kind:'BOOL',default:'true'},
    {id:'mode',title:'Mode',kind:'STRING',default:'Fast',options:['Fast','Slow']},
    {id:'resolution',title:'Resolution',kind:'TIMEFRAME',default:'15'}]}));
  await page.waitForTimeout(50);
  assert.equal(await length.inputValue(),'34');
  assert.equal(await length.evaluate(node=>node===document.activeElement),true,'slow probe keeps the caret and draft');
  await sheet.getByLabel('Code snapshot').focus();
  const show = sheet.getByRole('switch',{name:'Show boxes'});
  await show.waitFor(); await show.click();
  assert.equal(await show.getAttribute('aria-checked'),'false');
  await sheet.getByRole('group',{name:'Mode'}).getByRole('button',{name:'Slow'}).click();
  await sheet.getByRole('group',{name:'Resolution'}).getByRole('button',{name:'240'}).click();
  await sheet.getByRole('button',{name:'Save settings'}).click();
  await page.waitForFunction(()=>window.fixture.writes.length===1);
  await page.waitForFunction(()=>document.querySelector('.b-sheet button.b-btn') && window.fixture.toasts.includes('Save failed'));
  assert.equal(await sheet.getByRole('button',{name:'Save settings'}).isEnabled(),true,'failed save remains retryable');
  await sheet.getByRole('button',{name:'Save settings'}).click();
  await sheet.waitFor({state:'detached'});
  const writes=await page.evaluate(()=>window.fixture.writes);
  assert.equal(writes[1].settings.length,'34'); assert.equal(writes[1].settings.kept,'old');
  assert.equal(writes[1].settings.show,'false'); assert.equal(writes[1].settings.mode,'Slow');
  assert.equal(writes[1].settings.resolution,'240');
  assert.equal(Object.hasOwn(writes[1],'code'),false,'untouched code is not overwritten');
  assert.equal(await page.evaluate(()=>window.fixture.runs[0].paneIndex),2);
  await page.getByRole('button',{name:'Settings',exact:true}).click();
  const reopened=page.locator('.b-sheet[role="dialog"]'); await reopened.waitFor();
  await reopened.getByLabel('Code snapshot').fill('indicator("Changed")');
  await reopened.getByRole('button',{name:'Save settings'}).click(); await reopened.waitFor({state:'detached'});
  const changed=await page.evaluate(()=>window.fixture.writes.at(-1));
  assert.equal(changed.code,'indicator("Changed")'); assert.equal(changed.settings.kept,'old');
  assert.deepEqual(errors,[]); await page.close();

  const chart=await newFixture(browser,base,'indicators',390,'&chart=1');
  const parent=chart.page.getByRole('dialog',{name:'Chart tools'});
  await parent.getByRole('button',{name:'Settings',exact:true}).click();
  const nested=chart.page.getByRole('dialog',{name:'Study'});
  await nested.waitFor();
  assert.equal(await chart.page.locator('.b-sheet-layer').count(),2,'indicator settings stack over the chart sheet');
  assert.equal(await chart.page.locator('.b-sheet-layer').first().isHidden(),true);
  await nested.getByLabel('Length').fill('21');
  await nested.getByRole('button',{name:'Save settings'}).click();
  await nested.waitFor({state:'detached'}); await parent.waitFor({state:'visible'});
  assert.equal(await chart.page.evaluate(()=>window.fixture.writes[0].settings.length),'21',
    'declarations remain editable when the live run fails');
  assert.deepEqual(chart.errors,[]); await chart.page.evaluate(()=>{window.fixture.dispose();window.fixture.parent.close();}); await chart.page.close();
}

async function testAi(browser, base) {
  const {page,errors}=await newFixture(browser,base,'ai',1440);
  const thread=page.getByRole('log',{name:'Conversation'});
  const composer=page.locator('.b-ai-composer');
  const skillCards=page.locator('.b-ai-skill-list > .b-ai-skill');
  assert.equal(await thread.locator('.b-ai-message').count(),25);
  assert.equal(await skillCards.count(),2);
  assert.equal(await page.locator('.b-ai-skill-add').count(),1,'the final skill card is a real Add action');
  assert.match(await skillCards.first().evaluate(node=>getComputedStyle(node).backgroundImage),/linear-gradient/);
  assert.doesNotMatch(await page.locator('.b-chat-workspace').innerText(),/This turn\s*[·•]\s*tools/i,
    'the old tools-used panel is not part of the conversation');
  assert.equal(await composer.locator('.b-ai-composer__skill').innerText(),'Daily brief');
  assert.equal(await page.getByLabel('Message',{exact:true}).getAttribute('aria-placeholder'),'Reply to Offline demo…');
  const dockStyle=await composer.evaluate(node=>({
    display:getComputedStyle(node).display,
    radius:getComputedStyle(node).borderTopLeftRadius,
    actions:getComputedStyle(node.querySelector('.b-ai-composer__actions')).display,
    sendRadius:getComputedStyle(node.querySelector('.b-ai-composer__send')).borderRadius,
  }));
  assert.deepEqual(dockStyle,{display:'grid',radius:'24px',actions:'flex',sendRadius:'50%'});
  const dockRows=await composer.evaluate(node=>{
    const field=node.querySelector('.b-ai-composer__field').getBoundingClientRect();
    const actions=node.querySelector('.b-ai-composer__actions').getBoundingClientRect();
    return Math.abs(field.left-actions.left)<1 && Math.abs(field.right-actions.right)<1;
  });
  assert(dockRows,'the writing field and action rail stay stacked in one shared composer column');
  await composer.locator('.b-ai-composer__add').click();
  let dockSheet=page.getByRole('dialog',{name:'AI tools'});
  await dockSheet.getByRole('button',{name:'Provider keys'}).waitFor();
  await dockSheet.getByRole('button',{name:'Close'}).click();
  await composer.locator('.b-ai-composer__model').click();
  dockSheet=page.getByRole('dialog',{name:'Provider keys'});
  await dockSheet.waitFor();
  await dockSheet.getByRole('button',{name:'Close'}).click();
  assert.equal(await page.getByRole('button',{name:'AI tools'}).count(),1,
    'the composer add action does not duplicate the page-level AI tools label');
  await composer.locator('.b-ai-composer__add').click();
  await page.getByRole('dialog',{name:'AI tools'}).getByRole('button',{name:'Custom API endpoint'}).click();
  assert.deepEqual(await page.evaluate(()=>window.fixture.routes),['settings/ai/custom'],
    'the custom endpoint action targets the focused provider settings route');
  const layout=await page.evaluate(()=>{
    const log=document.querySelector('.b-chat-thread'), composer=document.querySelector('.b-ai-composer').getBoundingClientRect();
    return {scroll:document.documentElement.scrollWidth, width:innerWidth, threadScroll:log.scrollHeight, threadHeight:log.clientHeight, bottom:composer.bottom};
  });
  assert(layout.scroll<=layout.width && layout.threadScroll>layout.threadHeight && layout.bottom<=800,
    'long desktop conversation scrolls inside its column without hiding the composer');
  await page.evaluate(()=>{window.fixture.skills.push({id:'remote',name:'Remote skill',builtin:true});window.fixture.emit('skills.changed');});
  await page.getByRole('button',{name:'Remote skill',exact:true}).waitFor();
  assert.equal(await page.evaluate(()=>window.fixture.skillsReads),2,'socket refresh bypasses the AI GET cache');
  await page.evaluate(()=>{window.fixture.holdSkills=true;window.fixture.emit('skills.changed');});
  await page.waitForFunction(()=>typeof window.fixture.releaseSkills==='function');
  await page.evaluate(()=>{window.fixture.skills.push({id:'latest',name:'Latest skill',builtin:true});window.fixture.emit('skills.changed');});
  await page.getByRole('button',{name:'Latest skill',exact:true}).waitFor();
  await page.evaluate(()=>window.fixture.releaseSkills()); await page.waitForTimeout(30);
  assert.equal(await page.getByRole('button',{name:'Latest skill',exact:true}).count(),1,'out-of-order skill reads do not roll back the list');
  await page.getByRole('button',{name:'My custom',exact:true}).click();
  await thread.getByText('Custom thread').waitFor();
  await page.evaluate(()=>{window.fixture.holdThread='daily-brief';});
  await page.getByRole('button',{name:'Daily brief',exact:true}).click();
  await page.waitForFunction(()=>typeof window.fixture.releaseThread==='function');
  assert.doesNotMatch(await thread.innerText(),/Custom thread/,'old skill is cleared while its replacement loads');
  await page.getByRole('button',{name:'My custom',exact:true}).click();
  await thread.getByText('Custom thread').waitFor();
  await page.evaluate(()=>window.fixture.releaseThread()); await page.waitForTimeout(30);
  assert.match(await thread.innerText(),/Custom thread/,'late thread response cannot replace the active skill');
  await page.evaluate(()=>{window.fixture.holdThread='daily-brief';});
  await page.getByRole('button',{name:'Daily brief',exact:true}).click();
  await page.waitForFunction(()=>window.fixture.holdThread===null);
  await page.evaluate(()=>{window.fixture.emit('messages.changed',{skillId:'daily-brief',messages:[{role:'assistant',content:'New socket thread'}]});window.fixture.releaseThread();});
  await thread.getByText('New socket thread').waitFor(); await page.waitForTimeout(30);
  assert.doesNotMatch(await thread.innerText(),/Long message 0/,'a late GET cannot overwrite newer socket messages');
  await page.getByRole('button',{name:'My custom',exact:true}).click();
  await thread.getByText('Custom thread').waitFor();
  await page.evaluate(()=>{window.fixture.holdThread='daily-brief';});
  await page.getByRole('button',{name:'Daily brief',exact:true}).click();
  await page.waitForFunction(()=>window.fixture.holdThread===null);
  await page.getByLabel('Message',{exact:true}).fill('Pending while loading');
  await page.getByRole('button',{name:'Send',exact:true}).click();
  await page.waitForFunction(()=>typeof window.fixture.releaseChat==='function');
  await page.evaluate(()=>window.fixture.releaseThread()); await page.waitForTimeout(30);
  assert.match(await thread.innerText(),/Pending while loading/,'an older thread read cannot erase a new turn');
  await page.evaluate(()=>window.fixture.releaseChat());
  await thread.getByText('Late old reply').waitFor();
  await page.getByRole('button',{name:'My custom',exact:true}).click();
  await thread.getByText('Custom thread').waitFor();
  await page.evaluate(()=>delete window.fixture.releaseChat);

  await page.getByRole('button',{name:'AI tools'}).click();
  let sheet=page.getByRole('dialog',{name:'AI tools'});
  await sheet.getByRole('button',{name:'Provider keys'}).click();
  sheet=page.getByRole('dialog',{name:'Provider keys'});
  await sheet.locator('.b-provider-choice').filter({hasText:'Live provider'}).getByRole('button',{name:'Activate'}).click();
  await page.waitForFunction(()=>window.fixture.active==='live');
  await sheet.getByRole('button',{name:'Close'}).click();
  assert.match(await page.locator('.b-ai-provider-details').innerText(),/Live provider/);
  assert.equal(await composer.locator('.b-ai-composer__model').innerText(),'model');
  assert.equal(await page.getByLabel('Message',{exact:true}).getAttribute('aria-placeholder'),'Reply to Live provider…');

  await page.getByLabel('Message',{exact:true}).fill('Read this chart');
  await page.getByRole('button',{name:'Send',exact:true}).click();
  await page.waitForFunction(()=>typeof window.fixture.releaseChat==='function');
  await page.getByRole('button',{name:'Delete My custom'}).click();
  assert(await page.evaluate(()=>window.fixture.toasts.some(t=>t.includes('Wait for the current reply'))));
  assert.equal(await page.evaluate(()=>window.fixture.deletes.length),0);
  await page.evaluate(()=>{window.fixture.skills=window.fixture.skills.filter(s=>s.id!=='custom-1');window.fixture.emit('skills.changed');});
  await thread.getByText('Long message 0',{exact:false}).waitFor();
  await page.evaluate(()=>window.fixture.releaseChat()); await page.waitForTimeout(40);
  assert.doesNotMatch(await thread.innerText(),/Late old reply/,'an old in-flight reply stays with its original skill');

  await page.setViewportSize({width:390,height:844});
  assert(await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth),'long mobile chat does not overflow horizontally');
  const phoneDock=await composer.evaluate(node=>({
    width:node.clientWidth,
    actionsWidth:node.querySelector('.b-ai-composer__actions').clientWidth,
    actionsScroll:node.querySelector('.b-ai-composer__actions').scrollWidth,
    skillsDisplay:getComputedStyle(document.querySelector('.b-ai-skill-list')).display,
    skillsOverflow:getComputedStyle(document.querySelector('.b-ai-skill-list')).overflowX,
    threadOverflow:getComputedStyle(document.querySelector('.b-chat-thread')).overflowY,
  }));
  assert(phoneDock.actionsWidth>0 && phoneDock.actionsScroll<=phoneDock.actionsWidth+1,
    'the composer action rail fits without horizontal scrolling on a phone');
  assert.deepEqual([phoneDock.skillsDisplay,phoneDock.skillsOverflow,phoneDock.threadOverflow],['flex','auto','auto'],
    'skills scroll horizontally while the conversation is the vertical scroll area');
  await page.setViewportSize({width:1440,height:800});
  await page.getByRole('button',{name:'AI tools'}).click();
  await page.getByRole('dialog',{name:'AI tools'}).getByRole('button',{name:'New skill'}).click();
  sheet=page.getByRole('dialog',{name:'Custom skill'});
  await sheet.getByLabel('Name',{exact:true}).fill('Created skill');
  await sheet.getByLabel('System prompt',{exact:true}).fill('Look for structure.');
  await sheet.getByRole('button',{name:'Create',exact:true}).click();
  await page.getByRole('button',{name:'Created skill',exact:true}).waitFor();
  await page.getByRole('button',{name:'Created skill',exact:true}).click();
  await page.getByRole('button',{name:'Delete Created skill'}).click();
  await page.waitForFunction(()=>window.fixture.deletes.includes('/api/ai/skills/created'));
  await thread.getByText('Long message 0',{exact:false}).waitFor();
  page.once('dialog',dialog=>dialog.accept());
  await page.getByRole('button',{name:'New chat',exact:true}).click();
  await page.waitForFunction(()=>window.fixture.deletes.includes('/api/ai/threads/daily-brief'));
  await thread.locator('.b-ai-welcome').waitFor();
  await page.evaluate(()=>{
    window.fixture.threads['daily-brief']=[{role:'assistant',content:'Export first'}];
    window.fixture.emit('messages.changed',{skillId:'daily-brief',messages:window.fixture.threads['daily-brief']});
  });
  await page.getByRole('button',{name:'AI tools'}).click();
  sheet=page.getByRole('dialog',{name:'AI tools'});
  let downloaded=page.waitForEvent('download');
  await sheet.getByRole('button',{name:'Export history'}).click();
  let download=await downloaded;
  assert.match(fs.readFileSync(await download.path(),'utf8'),/Export first/);
  await page.evaluate(()=>{window.fixture.threads['daily-brief'].push({role:'user',content:'Export newest'});});
  downloaded=page.waitForEvent('download');
  await sheet.getByRole('button',{name:'Export history'}).click(); download=await downloaded;
  assert.match(fs.readFileSync(await download.path(),'utf8'),/Export newest/,'history export does not reuse an old snapshot');
  page.once('dialog',dialog=>dialog.accept());
  await sheet.getByRole('button',{name:'Wipe history'}).click();
  await page.waitForFunction(()=>window.fixture.deletes.includes('/api/ai/messages'));
  await sheet.getByRole('button',{name:'Close'}).click();
  await thread.locator('.b-ai-welcome').waitFor();
  await page.getByRole('button',{name:'Remote skill',exact:true}).click();
  await page.evaluate(()=>{window.fixture.holdThread='daily-brief';});
  await page.getByRole('button',{name:'Daily brief',exact:true}).click();
  await page.waitForFunction(()=>window.fixture.holdThread===null);
  const beforeDispose=await thread.innerText();
  await page.evaluate(()=>{window.fixture.dispose();window.fixture.releaseThread();window.fixture.emit('messages.changed',{skillId:'daily-brief',messages:[{content:'after disposal'}]});});
  await page.waitForTimeout(30);
  assert.equal(await thread.innerText(),beforeDispose,'disposed view ignores late thread data');
  assert.equal(await page.evaluate(()=>window.fixture.listenerCount()),0,'AI subscriptions are removed on disposal');
  assert.deepEqual(errors,[]); await page.close();
}

async function testReplay(browser, base) {
  const {page,errors}=await newFixture(browser,base,'replay',390);
  const open=page.getByRole('button',{name:'Open replay'});
  await open.waitFor(); await page.waitForFunction(()=>!document.querySelector('button.b-btn:disabled') || document.body.textContent.includes('pick a start'));
  await page.getByRole('button',{name:'Choose replay start date'}).click();
  await page.waitForSelector('.b-replay-calendar__day[aria-label="2023-05-01"]');
  const calendarFits=await page.locator('.b-replay-calendar__head').evaluate(head=>{
    const chevrons=[...head.querySelectorAll('.b-field__chev')];
    return head.scrollWidth<=head.clientWidth+1 && chevrons.length===2 && chevrons.every(box=>{
      const outer=box.getBoundingClientRect(), image=box.querySelector('svg').getBoundingClientRect();
      return image.width<=outer.width+1 && image.height<=outer.height+1;
    });
  });
  assert(calendarFits,'compact calendar controls and their chevrons fit on mobile');
  assert.equal(await page.getByRole('button',{name:'Previous month'}).isDisabled(),true,'month-end clamped lower bound');
  assert.equal(await page.getByRole('button',{name:'2023-05-20'}).isEnabled(),true);
  await page.getByLabel('Month',{exact:true}).selectOption('5');
  assert.equal(await page.getByRole('button',{name:'2023-06-01'}).isDisabled(),true,'reserved-day dates stay disabled after a month jump');
  assert.deepEqual(await page.getByLabel('Year',{exact:true}).locator('option').allTextContents(),['2023'],
    'year choices are constrained by the available archive');
  await page.getByLabel('Year',{exact:true}).selectOption('2023');
  await page.getByLabel('Month',{exact:true}).selectOption('4');
  await page.getByRole('button',{name:'2023-05-20'}).click();
  await page.getByRole('button',{name:'Choose replay start time'}).click();
  const hour=page.getByLabel('Hour in UTC minus five'), minute=page.getByLabel('Minute',{exact:true});
  assert.deepEqual(await hour.evaluate(node=>[node.min,node.max,node.step]),['0','23','1']);
  assert.deepEqual(await minute.evaluate(node=>[node.min,node.max,node.step]),['0','59','1']);
  assert(await page.locator('.b-replay-clock__inputs').evaluate(node=>node.scrollWidth<=node.clientWidth+1),
    'clock fields fit on mobile');
  await hour.fill('25'); await minute.fill('45');
  await page.getByRole('button',{name:'Set time'}).click();
  await page.getByText('Use hours 00–23 and minutes 00–59.').waitFor();
  await page.getByLabel('Hour in UTC minus five').fill('13');
  await page.getByRole('button',{name:'Set time'}).click();
  await open.click();
  await page.waitForFunction(()=>window.fixture.painted.length>0);
  const payload=await page.evaluate(()=>window.fixture.calls.find(c=>c.action==='open'));
  assert.equal(payload.date,'2023-05-20'); assert.equal(payload.time,'13:45'); assert.equal(payload.lookbackMonths,3);
  const candles=await page.evaluate(()=>window.fixture.painted.at(-1).candles);
  assert(candles.length>0 && candles.every(c=>c.t<Date.parse('2023-06-01T05:00:00Z')),'reserved-day seed is not painted');
  await page.evaluate(()=>window.fixture.sheet.exit()); assert.deepEqual(errors,[]); await page.close();

  const years=await newFixture(browser,base,'replay',390,'&wide=1');
  await years.page.waitForFunction(()=>document.body.textContent.includes('pick a start between'));
  await years.page.getByRole('button',{name:'Choose replay start date'}).click();
  await years.page.getByLabel('Year',{exact:true}).selectOption('2021');
  await years.page.getByLabel('Month',{exact:true}).selectOption('2');
  assert.equal(await years.page.getByRole('button',{name:'2021-03-15'}).isEnabled(),true,'year and month jumps reach available days');
  await years.page.getByRole('button',{name:'2021-03-15'}).click();
  assert.match(await years.page.getByRole('button',{name:'Choose replay start date'}).innerText(),/Mar 15, 2021/);
  assert.deepEqual(years.errors,[]); await years.page.close();

  const stepping=await newFixture(browser,base,'replay',390,'&stepping=1');
  await stepping.page.waitForFunction(()=>document.body.textContent.includes('pick a start between'));
  await stepping.page.getByRole('button',{name:'Open replay'}).click();
  await stepping.page.waitForFunction(()=>window.fixture.painted.length>0);
  await stepping.page.evaluate(()=>window.fixture.sheet.setTimeframe('5'));
  await stepping.page.waitForFunction(()=>window.fixture.sheet.getTimeframe()==='5');
  await stepping.page.getByRole('button',{name:'Open long'}).click();
  await stepping.page.getByRole('button',{name:'+1 candle'}).click();
  await stepping.page.waitForFunction(()=>window.fixture.calls.some(c=>c.action==='next'));
  await stepping.page.waitForFunction(()=>window.fixture.painted.at(-1).candles.length===2);
  const afterStep=await stepping.page.evaluate(()=>window.fixture.painted.at(-1).candles);
  assert.deepEqual(afterStep.map(c=>c.v),[5,5],'overlapping bucket is merged without duplicated volume');
  assert.doesNotMatch(await stepping.page.locator('#app').innerText(),/Invalid replay bar/);
  await stepping.page.getByRole('button',{name:'Speed 1×'}).click();
  await stepping.page.getByRole('button',{name:'Play',exact:true}).click();
  await stepping.page.getByRole('button',{name:'Continue across gap'}).waitFor();
  const beforeGap=await stepping.page.evaluate(()=>window.fixture.painted.at(-1).candles);
  assert.equal(beforeGap.length,3,'safe candles in a gap-stopped burst are not discarded');
  assert.equal(beforeGap.at(-1).v,5);
  await stepping.page.getByRole('button',{name:'Continue across gap'}).click();
  await stepping.page.waitForFunction(()=>window.fixture.painted.at(-1).candles.length===4);
  assert.match(await stepping.page.locator('#app').innerText(),/Uncertain outcome/);
  await stepping.page.evaluate(()=>window.fixture.sheet.exit());
  assert.deepEqual(stepping.errors,[]); await stepping.page.close();

  const holes=await newFixture(browser,base,'replay',390,'&stepping=1&holes=1');
  await holes.page.waitForFunction(()=>document.body.textContent.includes('pick a start between'));
  await holes.page.getByRole('button',{name:'Open replay'}).click();
  await holes.page.waitForFunction(()=>window.fixture.painted.length>0);
  await holes.page.evaluate(()=>window.fixture.sheet.setTimeframe('5'));
  await holes.page.waitForFunction(()=>window.fixture.sheet.getTimeframe()==='5');
  await holes.page.getByRole('button',{name:'Open long'}).click();
  await holes.page.getByRole('button',{name:'+1 candle'}).click();
  await holes.page.waitForFunction(()=>window.fixture.painted.at(-1).candles.at(-1).v===3);
  await holes.page.getByRole('button',{name:'+1 candle'}).click();
  await holes.page.getByRole('button',{name:'Continue across gap'}).waitFor();
  const missing=await holes.page.evaluate(()=>({start:window.fixture.start,last:window.fixture.calls.filter(c=>c.action==='next').at(-1).after}));
  assert.equal(missing.last,missing.start+7*60000,'cursor stays on the last real minute, not synthetic tail bars');
  await holes.page.getByRole('button',{name:'Continue across gap'}).click();
  await holes.page.waitForFunction(()=>document.querySelector('#app').textContent.includes('Uncertain outcome'));
  await holes.page.evaluate(()=>window.fixture.sheet.exit());
  assert.deepEqual(holes.errors,[]); await holes.page.close();

  const short=await newFixture(browser,base,'replay',390,'&short=1');
  await short.page.waitForFunction(()=>document.body.textContent.includes('Not enough history'));
  assert.equal(await short.page.getByRole('button',{name:'Open replay'}).isDisabled(),true);
  assert.deepEqual(short.errors,[]); await short.page.close();

  const download=await newFixture(browser,base,'replay',390,'&download=1');
  await download.page.getByRole('button',{name:'Download history'}).click();
  await download.page.waitForFunction(()=>typeof window.fixture.finishDownload==='function');
  await download.page.getByRole('button',{name:'Stop download'}).click();
  assert.equal(await download.page.getByRole('button',{name:'Stopping…'}).isDisabled(),true,'stop cannot start a second download');
  await download.page.evaluate(()=>window.fixture.finishDownload());
  await download.page.waitForFunction(()=>document.body.textContent.includes('pick a start between'));
  assert.equal(await download.page.getByRole('button',{name:'Open replay'}).isEnabled(),true,'download re-reads archive bounds');
  assert.deepEqual(download.errors,[]); await download.page.close();
}

async function testFirstVisitDefaultsToBento(browser, base) {
  const page=await browser.newPage({viewport:{width:1100,height:800}});
  await page.goto(`${base}/#/markets`);
  await page.waitForURL(url=>url.pathname==='/bento.html' && url.hash==='#/markets');
  assert.equal(await page.evaluate(()=>localStorage.getItem('yildirim.ui.style')),null,
    'the Bento first-visit default does not masquerade as an explicit saved choice');
  await page.close();
}

async function testAppearanceLink(browser, base) {
  for (const width of [390,1100]) {
    const page=await browser.newPage({viewport:{width,height:800}}), errors=[];
    page.on('pageerror',error=>errors.push(error.message));
    await page.route('**/api/**',route=>{
      const pathname=new URL(route.request().url()).pathname;
      if(pathname==='/api/status') return route.fulfill({json:{paired:true}});
      if(pathname==='/api/features') return route.fulfill({json:{features:[{id:'settings',title:'Settings'}]}});
      return route.fulfill({json:{}});
    });
    await page.goto(`${base}/bento.html#/settings/appearance`);
    const bento=page.locator('.b-style-choice--bento'), classic=page.locator('.b-style-choice--classic');
    await bento.waitFor();
    assert(await bento.evaluate(node=>node.classList.contains('b-tile--selected')),
      'the opened Bento document is selected on the first visit without a saved preference');
    assert.equal(await classic.evaluate(node=>node.classList.contains('b-tile--selected')),false);
    assert(await page.locator('.b-theme-card').count()>=5);
    if(width===390) {
      await page.getByLabel('Page hex').fill('not-a-colour');
      await page.getByRole('button',{name:'Apply custom Bento theme'}).click();
      await page.getByText('Use two six-digit hex colours.').waitFor();
      await page.getByLabel('Pick page colour').fill('#332211');
      assert.equal(await page.getByLabel('Page hex').inputValue(),'#332211');
      await page.getByLabel('Button hex').fill('#aadd22');
      await page.getByRole('button',{name:'Apply custom Bento theme'}).click();
      assert.equal(await page.evaluate(()=>document.documentElement.dataset.bentoTheme),'custom');
      assert.deepEqual(await page.evaluate(()=>JSON.parse(localStorage.getItem('yildirim.ui.bento.custom'))),
        {background:'#332211',filled:'#aadd22'});
      assert(await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth));
    }
    assert.deepEqual(errors,[]);
    const navigation=page.waitForURL(url=>url.pathname==='/' && url.hash==='#/settings/appearance');
    await classic.click(); await navigation;
    assert.equal(await page.evaluate(()=>localStorage.getItem('yildirim.ui.style')),'classic');
    await page.close();
  }
}

async function testAbandonedRoute(browser, base) {
  const page=await browser.newPage({viewport:{width:1000,height:800}}), errors=[];
  page.on('pageerror',error=>errors.push(error.message));
  await page.addInitScript(()=>{
    window.__intervals=new Map(); let id=0;
    window.setInterval=(fn,ms)=>{const next=++id;window.__intervals.set(next,{fn,ms});return next;};
    window.clearInterval=key=>window.__intervals.delete(key);
  });
  let release, requested=false;
  await page.route('**/api/**', async route=>{
    const pathname=new URL(route.request().url()).pathname;
    if(pathname==='/api/status') return route.fulfill({json:{paired:true}});
    if(pathname==='/api/features') return route.fulfill({json:{features:[{id:'sessions',title:'Sessions'}]}});
    if(pathname==='/api/sessions') {
      requested=true; await new Promise(resolve=>{release=resolve;});
      return route.fulfill({json:{clock:'12:00',sessions:[]}});
    }
    return route.fulfill({json:{}});
  });
  await page.goto(`${base}/bento.html#/sessions`);
  for(let i=0;i<100 && !requested;i++) await page.waitForTimeout(20);
  assert(requested,'slow sessions request started');
  await page.evaluate(()=>{location.hash='#/capabilities';});
  await page.waitForSelector('.b-route-view--capabilities');
  release(); await page.waitForTimeout(150);
  assert.equal(await page.evaluate(()=>[...window.__intervals.values()].filter(x=>x.ms===30000).length),0,'abandoned async view is disposed');
  await page.evaluate(()=>{
    const gate=document.createElement('div'); gate.className='b-gate__loading';
    gate.append(document.createElement('i')); document.body.append(gate);
  });
  await page.emulateMedia({reducedMotion:'no-preference'});
  assert.equal(await page.locator('.b-gate__loading i').evaluate(node=>getComputedStyle(node).animationName),'b-gate-pulse');
  await page.emulateMedia({reducedMotion:'reduce'});
  assert.equal(await page.locator('.b-gate__loading i').evaluate(node=>getComputedStyle(node).animationName),'none',
    'connection loading animation respects reduced motion');
  assert.deepEqual(errors,[]); await page.close();
}

(async()=>{
  const {default: binary}=await import('@sparticuz/chromium');
  await new Promise(resolve=>server.listen(0,'127.0.0.1',resolve));
  const base=`http://127.0.0.1:${server.address().port}`;
  const browser=await chromium.launch({executablePath:await binary.executablePath(),
    args:binary.args.filter(arg=>arg!=='--single-process'),headless:true});
  try {
    await testChecklist(browser,base); console.log('OK — checklist rapid writes, rollback, remote update and editing');
    await testSessions(browser,base); console.log('OK — session segments, refresh, stale state and disposal');
    await testNews(browser,base); console.log('OK — news selection, cache rollover, cancellation and retry');
    await testInstruments(browser,base); console.log('OK — instrument-specific ticker badges, including crypto');
    await testIndicators(browser,base); console.log('OK — indicator input focus, pane targeting and save retry');
    await testAi(browser,base); console.log('OK — AI skills, provider, chat races and long-layout responsiveness');
    await testReplay(browser,base); console.log('OK — replay bounds, UTC−5 payload, overlap, gaps and download');
    await testFirstVisitDefaultsToBento(browser,base); console.log('OK — first visit redirects to Bento while preserving the route');
    await testAppearanceLink(browser,base); console.log('OK — direct Bento appearance link, custom colours and Classic switch');
    await testAbandonedRoute(browser,base); console.log('OK — abandoned route disposal and reduced-motion loading');
  } finally { await browser.close(); server.close(); }
})().catch(error=>{console.error(error);server.close();process.exitCode=1;});
