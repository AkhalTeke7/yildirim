import assert from 'node:assert/strict';
import { editDrawing } from '../../app/src/main/assets/remote/js/drawing/geometry.js';
import { unitIds, toggleUnit, groupSelection, ungroupSelection, drawingBounds, resizeGroup, duplicateDrawings } from '../../app/src/main/assets/remote/js/drawing/groups.js';
import { DrawingHistory, sameDrawings } from '../../app/src/main/assets/remote/js/drawing/history.js';
const d = { id:'a', tool:'rect', t1:100, t2:200, p1:5, p2:15 };
const point = {t:120,p:7}, start={t:100,p:5};
for (const [part,patch] of Object.entries({
  'edge-left':{t1:120},'edge-right':{t2:120},'edge-top':{p2:7},'edge-bottom':{p1:7},
  a:{t1:120,p1:7},b:{t2:120,p2:7},ab:{t1:120,p2:7},ba:{t2:120,p1:7},
  move:{t1:120,t2:220,p1:7,p2:17},
})) assert.deepEqual(editDrawing(d,part,start,point),{...d,...patch},part);
const reverse={...d,t1:200,t2:100,p1:15,p2:5};
for (const [part,patch] of Object.entries({'edge-left':{t2:120},'edge-right':{t1:120},'edge-top':{p1:7},'edge-bottom':{p2:7}}))
  assert.deepEqual(editDrawing(reverse,part,start,point),{...reverse,...patch},part);
assert.deepEqual(d,{id:'a',tool:'rect',t1:100,t2:200,p1:5,p2:15},'source unchanged');
const h=new DrawingHistory(2), a=[],b=[d],c=[d,{...d,id:'b'}];
h.record(a); h.record(b); assert.deepEqual(h.undo(c),b);assert.deepEqual(h.redo(b),c);
assert.deepEqual(h.undo(c),b);h.record(b);assert.equal(h.redo(c),null);
assert(sameDrawings([d],[{...d,label:'Rectangle',note:''}]));
assert(!sameDrawings([d],[{...d,p1:6}]));
const e={...d,id:'b'}, f={...d,id:'c',groupId:'old'};
const grouped=groupSelection([d,e,f],new Set(['a','b']),'new');
assert.deepEqual(unitIds(grouped,'a'),['a','b']);
assert.deepEqual(toggleUnit(grouped,new Set(['a','b','c']),'b'),new Set(['c']));
assert(grouped.slice(0,2).every(x=>x.groupId==='new'));
assert(ungroupSelection(grouped,new Set(['b'])).slice(0,2).every(x=>x.groupId===''));
assert(!sameDrawings([d],[{...d,groupId:'new'}]));
assert(sameDrawings([d],[{...d,groupId:''}]));
const boxBounds=drawingBounds([d,e]);
for (const [part, point, expected] of [
  ['group-left',{t:50,p:0},{t1:50,t2:200,p1:5,p2:15}],
  ['group-right',{t:300,p:0},{t1:100,t2:300,p1:5,p2:15}],
  ['group-top',{t:0,p:25},{t1:100,t2:200,p1:5,p2:25}],
  ['group-bottom',{t:0,p:0},{t1:100,t2:200,p1:0,p2:15}],
  ['group-top-left',{t:50,p:25},{t1:50,t2:200,p1:5,p2:25}],
  ['group-top-right',{t:300,p:25},{t1:100,t2:300,p1:5,p2:25}],
  ['group-bottom-left',{t:50,p:0},{t1:50,t2:200,p1:0,p2:15}],
  ['group-bottom-right',{t:300,p:0},{t1:100,t2:300,p1:0,p2:15}],
]) assert.deepEqual(resizeGroup([d,e],boxBounds,part,point)[0],{...d,...expected},part);
const crossing=resizeGroup([d],boxBounds,'group-left',{t:500,p:5})[0];assert(crossing.t1<crossing.t2,'crossing does not invert');
assert.deepEqual(resizeGroup([{...d,locked:true}],boxBounds,'group-right',{t:300,p:8}),[{...d,locked:true}]);
const flat=[{...d,t2:d.t1}],flatBounds=drawingBounds(flat);assert.equal(resizeGroup(flat,flatBounds,'group-right',{t:300,p:8})[0].t1,d.t1);
let seq=0;const copies=duplicateDrawings([...grouped,{...d,id:'free',groupId:'',locked:true}],()=>`new${++seq}`);
assert.notEqual(copies[0].groupId,'new');assert.equal(copies[0].groupId,copies[1].groupId);
assert.notEqual(copies[2].groupId,copies[0].groupId);assert.equal(copies[3].groupId,'');
assert(copies.every(item=>!item.locked && !grouped.some(original=>original.id===item.id)));
const brush={...d,tool:'brush',points:[{t:100,p:5},{t:200,p:15}]};
const brushCopy=duplicateDrawings([brush],()=>`brush-${++seq}`)[0];brushCopy.points[0].p=100;assert.equal(brush.points[0].p,5);
const brushResize=resizeGroup([brush],drawingBounds([brush]),'group-top-right',{t:300,p:25})[0];
assert.deepEqual(brushResize.points,[{t:100,p:5},{t:300,p:25}]);assert.deepEqual(brush.points,[{t:100,p:5},{t:200,p:15}]);
console.log('OK — web data-space edges, corners, groups and bounded history');
