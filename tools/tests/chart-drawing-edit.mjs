/** npm install --no-save --package-lock=false jsdom
 * node --experimental-default-type=module tools/tests/chart-drawing-edit.mjs */
import assert from 'node:assert/strict';
import { JSDOM } from 'jsdom';
const dom = new JSDOM('<!doctype html><body></body>', { url: 'http://phone.test' });
for (const key of ['window','document','navigator']) Object.defineProperty(globalThis,key,{value:dom.window[key],configurable:true});
globalThis.ResizeObserver = class { observe() {} disconnect() {} };
window.requestAnimationFrame = fn => window.setTimeout(fn,1); window.cancelAnimationFrame = window.clearTimeout;
let rects=[], arcs=[], texts=[], fills=[];
const raw={measureText:()=>({width:40}), getImageData:()=>({data:[0,0,0,255]}), strokeRect:(x,y,w,h)=>rects.push({x,y,w,h}), fillRect:(x,y,w,h)=>fills.push({x,y,w,h,color:raw.fillStyle,alpha:raw.globalAlpha}), arc:(x,y)=>arcs.push({x,y}), fillText:(s)=>texts.push(s)};
const ctx=new Proxy(raw,{get:(o,k)=>o[k]??(()=>{}),set:(o,k,v)=>{o[k]=v;return true}});
dom.window.HTMLCanvasElement.prototype.getContext=()=>ctx;dom.window.HTMLCanvasElement.prototype.setPointerCapture=()=>{};
const {createChart}=await import('../../app/src/main/assets/remote/js/chart.js');
const root=document.createElement('div');Object.defineProperties(root,{clientWidth:{value:900},clientHeight:{value:500}});document.body.append(root);
let changes=[],selected=null,selection=[],reasons=[],lastAnchor=null;const chart=createChart(root,{onDrawingsChange:d=>changes.push(structuredClone(d)),onSelectionChange:(d,all,reason,anchor)=>{reasons.push(reason);selected=d;selection=all;lastAnchor=anchor}});
const cv=root.querySelector('canvas');const wait=()=>new Promise(r=>setTimeout(r,20));
function p(type,x,y,shiftKey=false){const e=new window.MouseEvent(type,{button:0,clientX:x,clientY:y,shiftKey,bubbles:true});Object.defineProperty(e,'pointerId',{value:1});cv.dispatchEvent(e)}
const bars=Array.from({length:300},(_,i)=>({t:1700000000000+i*60000,o:100,c:100,h:110,l:90,v:0}));
chart.update({symbol:'XAUUSD',interval:'1',candles:bars});
const box={id:'box',tool:'rect',t1:bars[255].t,p1:106,t2:bars[275].t,p2:96};
const other={id:'other',tool:'h',t1:bars[260].t,p1:108,t2:bars[260].t,p2:108};
chart.setDrawings([box,other]);await wait();let r=rects.at(-1);assert(r&&r.w>0&&r.h>0);
// Click the border to select without changing data; resize targets stay hit-testable but invisible.
const firstTap={x:r.x+r.w/2,y:r.y+r.h};p('pointerdown',firstTap.x,firstTap.y);p('pointerup',firstTap.x,firstTap.y);await wait();assert.equal(selected.id,'box');assert.deepEqual(lastAnchor,firstTap,'selection callbacks include the pane-local tap point');assert.equal(changes.length,0);assert(chart.handlePoints().length>=4, 'the single selection retains functional resize targets');assert.equal(arcs.length,0,'selected drawings do not paint visible resize/move handles');
// A stationary press on a resize target used to be swallowed by the edit
// gesture. Report one tap on release, never a drawing mutation.
const corner = chart.handlePoints()[0];
reasons = [];
p('pointerdown',corner.x,corner.y);p('pointerup',corner.x,corner.y);
assert.deepEqual(reasons,['tap']);assert.deepEqual(lastAnchor,{x:corner.x,y:corner.y},'stationary handle taps retain their actual pane-local point');assert.equal(changes.length,0);
chart.setSelectedStyle({color:'#112233', width:3.2, fillColor:'#aabbcc', fillOpacity:0.35});await wait();
assert.equal(changes.at(-1).find(d=>d.id==='box').fillColor,'#aabbcc');
assert.equal(changes.at(-1).find(d=>d.id==='box').fillOpacity,0.35);
assert(fills.some(f=>f.color==='#aabbcc'&&f.alpha===0.35&&f.w>1&&f.h>1),'independent fill color and opacity are painted');
assert.equal(changes.at(-1).find(d=>d.id==='other').color,undefined);
chart.undo();await wait();assert.equal(changes.at(-1).find(d=>d.id==='box').color,undefined);
chart.redo();await wait();assert.equal(changes.at(-1).find(d=>d.id==='box').color,'#112233');
// Drag the first corner and check the second corner remains fixed.
let h=chart.handlePoints().find(h=>h.part==='a');p('pointerdown',h.x,h.y);p('pointermove',h.x-35,h.y-30);p('pointerup',h.x-35,h.y-30);await wait();let changed=changes.at(-1).find(d=>d.id==='box');assert.notEqual(changed.t1,box.t1);assert.notEqual(changed.p1,box.p1);assert.equal(changed.t2,box.t2);assert.equal(changed.p2,box.p2);assert.equal(changed.color,'#112233');assert.equal(changed.fillColor,'#aabbcc');
chart.setSelectedNote('Breakout setup');await wait();assert.equal(changes.at(-1).find(d=>d.id==='box').note,'Breakout setup');assert(texts.includes('Breakout setup'),'note is painted on drawing');
chart.undo();await wait();assert.equal(changes.at(-1).find(d=>d.id==='box').note,undefined);chart.redo();await wait();assert.equal(changes.at(-1).find(d=>d.id==='box').note,'Breakout setup');
chart.deleteSelected();await wait();assert.deepEqual(changes.at(-1).map(d=>d.id),['other']);assert.equal(selected,null);
chart.undo();await wait();assert.equal(changes.at(-1).length,2,'undo recovers the deleted drawing');
chart.clearDrawings();await wait();assert.deepEqual(changes.at(-1),[],'clear-all still removes everything');
// Each edge has a handle; dragging it changes just one coordinate.
chart.setDrawings([box,other]); await wait(); r=rects.at(-1);
p('pointerdown',r.x+r.w/2,r.y+r.h);p('pointerup',r.x+r.w/2,r.y+r.h);await wait();
for (let i=0;i<4;i++) {
  const edge=chart.handlePoints().filter(h=>h.part.startsWith('edge-'))[i]; const before=changes.length;
  p('pointerdown',edge.x,edge.y);p('pointermove',edge.x+(i<2?22:0),edge.y+(i>=2?22:0));p('pointerup',edge.x+(i<2?22:0),edge.y+(i>=2?22:0));await wait();
  assert.equal(changes.length,before+1,'edge commits exactly once');
  const edited=changes.at(-1)[0];
  const changedKeys=['t1','t2','p1','p2'].filter(k=>edited[k]!==box[k]);
  assert.equal(changedKeys.length,1,'edge changes only one coordinate');
  chart.undo();await wait();assert.deepEqual(changes.at(-1)[0],box);
}
// An echo from the server adds labels/default notes but must not erase history.
chart.setSelectedNote('echo'); await wait();
chart.setDrawings(changes.at(-1).map(d=>({...d,label:d.tool,note:d.note||''})));await wait();
cv.dispatchEvent(new window.KeyboardEvent('keydown',{key:'z',ctrlKey:true,bubbles:true}));await wait();
assert.equal(changes.at(-1)[0].note,undefined,'Ctrl+Z after server echo');
cv.dispatchEvent(new window.KeyboardEvent('keydown',{key:'y',ctrlKey:true,bubbles:true}));await wait();
assert.equal(changes.at(-1)[0].note,'echo','Ctrl+Y');
// Two-click drawing previews before committing, Escape cancels, and selection is not altered.
chart.setTool('rect'); const count=changes.length;
p('pointerdown',300,150);p('pointerup',300,150);p('pointermove',450,260);await wait();
assert.equal(changes.length,count,'first click is not committed');
p('pointerdown',450,260);p('pointerup',450,260);await wait();
assert.equal(changes.length,count+1,'second click commits');assert.equal(changes.at(-1).length,3);
chart.setTool('trend');p('pointerdown',250,160);p('pointerup',250,160);p('pointermove',350,200);
cv.dispatchEvent(new window.KeyboardEvent('keydown',{key:'Escape',bubbles:true}));await wait();
assert.equal(changes.length,count+1,'Escape cancels preview');
// Lock protects position and deletion; duplicate is independent and unlocked.
chart.setTool('none');chart.setDrawings([box,other]);await wait();r=rects.at(-1);
p('pointerdown',r.x+r.w/2,r.y+r.h);p('pointerup',r.x+r.w/2,r.y+r.h);await wait();
chart.toggleSelectedLock();await wait();assert.equal(changes.at(-1)[0].locked,true);
let n=changes.length;p('pointerdown',r.x+r.w/2,r.y+r.h);p('pointermove',r.x+r.w/2+40,r.y+r.h+30);p('pointerup',r.x+r.w/2+40,r.y+r.h+30);await wait();
assert.equal(changes.length,n,'locked drawing cannot be moved');chart.deleteSelected();assert.equal(changes.length,n,'locked drawing cannot be deleted');
chart.duplicateSelected();await wait();assert.equal(changes.at(-1).length,3);const copied=changes.at(-1).at(-1);
assert.notEqual(copied.id,box.id);assert.equal(copied.locked,false);assert.equal(selected.id,copied.id);
chart.deleteSelected();await wait();assert.equal(changes.at(-1).length,2);assert.equal(changes.at(-1)[0].locked,true);
chart.clearDrawings();await wait();assert.deepEqual(changes.at(-1).map(d=>d.id),['box'],'clear preserves locked drawings');
chart.undo();await wait();assert.equal(changes.at(-1).length,2);
// Shift-select, group, move atomically, ungroup and restore through undo/redo.
chart.setDrawings([box,other]); await wait();r=rects.at(-1);
const lineY=r.y-(108-Math.max(box.p1,box.p2))*r.h/Math.abs(box.p1-box.p2);
p('pointerdown',r.x+r.w/2,r.y+r.h);p('pointerup',r.x+r.w/2,r.y+r.h);
p('pointerdown',r.x+r.w/2,lineY,true);p('pointerup',r.x+r.w/2,lineY,true);await wait();
assert.deepEqual(selection.map(d=>d.id),['box','other']);assert(chart.groupSelected());await wait();
let grouped=structuredClone(changes.at(-1));assert(grouped[0].groupId && grouped[0].groupId===grouped[1].groupId);
// A normal selection expands to the entire group, and one drag changes both members.
chart.setTool('trend');chart.setTool('none');p('pointerdown',r.x+r.w/2,r.y+r.h);p('pointerup',r.x+r.w/2,r.y+r.h);await wait();assert.equal(selection.length,2);
p('pointerdown',r.x+r.w/2,r.y+r.h/2);p('pointermove',r.x+r.w/2+30,r.y+r.h/2+20);p('pointerup',r.x+r.w/2+30,r.y+r.h/2+20);await wait();
assert.notEqual(changes.at(-1)[0].p1,grouped[0].p1);assert.notEqual(changes.at(-1)[1].p1,grouped[1].p1);
chart.undo();await wait();assert.deepEqual(changes.at(-1),grouped);chart.redo();await wait();assert.notEqual(changes.at(-1)[0].p1,grouped[0].p1);
// A group frame edge resizes all members as one reversible edit.
chart.undo();await wait();assert.deepEqual(changes.at(-1),grouped);
p('pointerdown',r.x+r.w/2,r.y+r.h);p('pointermove',r.x+r.w/2,r.y+r.h+30);p('pointerup',r.x+r.w/2,r.y+r.h+30);await wait();
assert.notEqual(changes.at(-1)[0].p2,grouped[0].p2);assert.equal(changes.at(-1)[1].p1,grouped[1].p1,'opposite group edge fixed');
chart.undo();await wait();assert.deepEqual(changes.at(-1),grouped);
// A canceled group resize never commits a history entry or changes data.
let beforeCancel=changes.length;
p('pointerdown',r.x+r.w/2,r.y+r.h);p('pointermove',r.x+r.w/2,r.y+r.h+30);p('pointercancel',r.x+r.w/2,r.y+r.h+30);await wait();
assert.equal(changes.length,beforeCancel,'canceled group resize is discarded');
// A style change affects selected strokes and only fill-capable members, atomically.
chart.setSelectedStyle({ color:'#445566', width:3.2, fillColor:'#112233', fillOpacity:0.4 }); await wait();
assert(changes.at(-1).every(d=>d.color==='#445566' && d.width===3.2));
assert.equal(changes.at(-1)[0].fillColor,'#112233');assert.equal(changes.at(-1)[1].fillColor,undefined);
chart.undo();await wait();assert.deepEqual(changes.at(-1),grouped);
// Clones preserve internal grouping but get fresh drawing and group IDs.
assert(chart.duplicateSelected());await wait();let cloneSet=changes.at(-1).slice(2);
assert.equal(cloneSet.length,2);assert(cloneSet[0].groupId && cloneSet[0].groupId===cloneSet[1].groupId && cloneSet[0].groupId!==grouped[0].groupId);
assert(cloneSet.every(d=>!d.locked&&!grouped.some(original=>original.id===d.id)));
chart.undo();await wait();assert.deepEqual(changes.at(-1),grouped);
// Select original again after undoing the selected clones.
p('pointerdown',r.x+r.w/2,r.y+r.h/2);p('pointerup',r.x+r.w/2,r.y+r.h/2);await wait();
chart.ungroupSelected();await wait();assert(changes.at(-1).every(d=>!d.groupId));chart.undo();await wait();assert(changes.at(-1).every(d=>d.groupId));
chart.deleteSelected();await wait();assert.equal(changes.at(-1).length,0);chart.undo();await wait();assert.equal(changes.at(-1).length,2);
// A locked member protects the entire group against movement, erasure and clear.
chart.setDrawings([{...box,groupId:'locked-group'},{...other,groupId:'locked-group',locked:true}]);await wait();r=rects.at(-1);
p('pointerdown',r.x+r.w/2,r.y+r.h);p('pointerup',r.x+r.w/2,r.y+r.h);await wait();assert.equal(selection.length,2);
const lockedCount=changes.length;
p('pointerdown',r.x+r.w/2,r.y+r.h);p('pointermove',r.x+r.w/2+30,r.y+r.h+20);p('pointerup',r.x+r.w/2+30,r.y+r.h+20);
chart.deleteSelected();chart.clearDrawings();await wait();assert.equal(changes.length,lockedCount,'locked group was not modified');
chart.setTool('erase');p('pointerdown',r.x+r.w/2,r.y+r.h);p('pointerup',r.x+r.w/2,r.y+r.h);await wait();assert.equal(changes.length,lockedCount,'eraser cannot split a locked group');
chart.setTool('none');
// Do not create a partially synced group across shared and browser-only tools.
const localLine={id:'local',tool:'line',t1:bars[250].t,t2:bars[280].t,p1:108,p2:108};
chart.setDrawings([box,localLine]);await wait();r=rects.at(-1);
chart.setMultiSelectMode(true);
p('pointerdown',r.x+r.w/2,r.y+r.h);p('pointerup',r.x+r.w/2,r.y+r.h);
const localY=r.y-(108-Math.max(box.p1,box.p2))*r.h/Math.abs(box.p1-box.p2);
p('pointerdown',r.x+r.w/2,localY);p('pointerup',r.x+r.w/2,localY);await wait();
assert.equal(selection.length,2);const beforeMixed=changes.length;assert.equal(chart.groupSelected(),false);
assert.equal(changes.length,beforeMixed,'mixed-sync group rejected');chart.setMultiSelectMode(false);
// Duplication is rejected atomically when the shared sheet would exceed the API cap.
const fillers=Array.from({length:397},(_,i)=>({...other,id:`filler-${i}`,p1:90,p2:90}));
chart.setDrawings([...fillers,{...box,groupId:'limit'},{...other,groupId:'limit'}]);await wait();r=rects.at(-1);
p('pointerdown',r.x+r.w/2,r.y+r.h);p('pointerup',r.x+r.w/2,r.y+r.h);await wait();
assert.equal(selection.length,2);let capChanges=changes.length;assert.equal(chart.duplicateSelected(),false);
assert.equal(changes.length,capChanges,'over-limit duplication is rejected without partial copies');
// Never apply old instrument snapshots to a new instrument.
chart.update({symbol:'EURUSD',interval:'1',candles:bars});chart.setDrawings([other]);
const beforeSwitch=changes.length; chart.undo(); await wait();
assert.equal(changes.length,beforeSwitch,'history cleared on symbol switch');
chart.destroy();console.log('OK — selection, eight handles, grouping, protected locks, mixed-sync guard and history');
