/** npm install --no-save --package-lock=false jsdom@24
 * node tools/tests/bento-equity-hero.mjs */
import assert from 'node:assert/strict';
import { JSDOM } from 'jsdom';
const dom = new JSDOM('<!doctype html><html><body></body></html>', { url:'http://phone.test' });
for (const key of ['window','document','Node','HTMLElement','location','localStorage','getComputedStyle']) globalThis[key] = dom.window[key];
let observed, disconnected = false;
globalThis.ResizeObserver = class { constructor(cb) { this.cb=cb; observed=this; } observe(node) { this.node=node; } disconnect() { disconnected=true; } resize(w,h) { this.cb([{contentRect:{width:w,height:h}}]); } };
const { equityModel, createEquityChart } = await import('../../app/src/main/assets/remote/js/bento/journal-equity.js');
const trade = (id,date,time,result,pnl) => ({id,journalDate:date,createdAt:time,result,pnl,pair:`Pair ${id}`,direction:id%2 ? 'Long':'Short'});
const rows = [trade(3,'2026-11-19',30,'LOSS','-2'), trade(1,'2026-11-18',10,'WIN','3'),
  trade(2,'2026-11-19',20,'OPEN','999'), trade(4,'2026-11-19',40,'WIN','1'),
  trade(5,'2026-11-19',50,'BE','0'), trade(6,'2026-11-19',60,'WIN','2'), trade(7,'2026-11-19',70,'LOSS','-1')];
const model = equityModel(rows);
assert.deepEqual(model.points.map(p=>p.trade.id),[1,2,3,4,5,6,7]);
assert.deepEqual(model.points.map(p=>p.cumulative),[3,3,1,2,2,4,3]);
assert.equal(model.won,6); assert.equal(model.lost,-3); assert.equal(model.total,3);
assert.equal(model.winRate,60); assert.equal(model.noResult,2);
assert.equal(equityModel([trade(1,'2026-01-01',1,'WIN','1'),trade(2,'2026-01-01',2,'LOSS','-1'),trade(3,'2026-01-01',3,'LOSS','-1')]).winRate,33);
assert.equal(equityModel([]).winRate,null);
const single=equityModel([trade(9,'2026-01-01',1,'LOSS','-2')]); assert.equal(single.total,-2);
let opened = null;
const chart = createEquityChart(model,(t,rank)=>{opened=[t.id,rank];}); document.body.append(chart.node);
const plot = chart.node.querySelector('.b-equity__plot'), svg = plot.querySelector('svg'), tip = plot.querySelector('.b-equity__tooltip');
Object.defineProperties(plot,{clientWidth:{value:600},clientHeight:{value:270}});
Object.defineProperty(tip,'scrollHeight',{value:210});
svg.getBoundingClientRect = () => ({left:0,width:600}); observed.resize(600,270);
assert.equal(svg.querySelectorAll('.b-equity__point').length,7);
assert.equal(svg.querySelectorAll('.b-equity__point.is-loss rect').length,2);
assert.equal(svg.querySelectorAll('.b-equity__point.is-neutral').length,2);
assert(!tip.classList.contains('is-visible'));
svg.dispatchEvent(new window.MouseEvent('pointermove', { bubbles: true, clientX: 200, clientY: 100 }));
assert(!tip.classList.contains('is-visible'), 'blank plot must not activate a point');
const last=svg.querySelectorAll('.b-equity__point')[6];
last.dispatchEvent(new window.MouseEvent('pointerenter'));
assert(tip.classList.contains('is-visible'), 'hovering a marker activates it');
last.focus();
assert(tip.classList.contains('is-visible')); assert.equal(tip.getAttribute('aria-hidden'), 'false'); assert(tip.textContent.includes('2026-11-19')); assert(tip.textContent.includes('6 trades'));
assert.equal(tip.querySelectorAll('.b-equity__trade-list .b-equity__trade').length, 6, 'every daily trade is reachable, not truncated');
const list = tip.querySelector('.b-equity__trade-list');
const wheel = new window.WheelEvent('wheel', { deltaY: 80, bubbles: true, cancelable: true });
list.dispatchEvent(wheel); assert(wheel.defaultPrevented, 'wheel at list boundary cannot scroll the page'); assert(tip.textContent.includes('Pair 7')); assert(tip.textContent.includes('DAY +0.00%')); assert(tip.textContent.includes('TOTAL +3.00%'));
assert(Number.parseFloat(tip.style.left) + 270 < 590, 'tooltip flips away from right edge');
assert(last.querySelector('rect').getAttribute('width') === '12');
last.dispatchEvent(new window.KeyboardEvent('keydown',{key:'Enter',bubbles:true})); assert.deepEqual(opened,[7,1]);
last.dispatchEvent(new window.KeyboardEvent('keydown',{key:'ArrowLeft',bubbles:true})); assert.equal(document.activeElement,svg.querySelectorAll('.b-equity__point')[5]);
chart.dispose(); assert(disconnected);
const empty = createEquityChart(equityModel([]),()=>{}); assert(empty.node.textContent.includes('No trades match')); empty.dispose();
console.log('OK — chronological P&L, empty/single/negative values, day groups, focus, markers and tooltip');
