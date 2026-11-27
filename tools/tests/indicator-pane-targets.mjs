/** npm install --no-save --package-lock=false jsdom@24
 * node tools/tests/indicator-pane-targets.mjs */
import assert from 'node:assert/strict';
import { JSDOM } from 'jsdom';
const dom = new JSDOM('<!doctype html><body></body>', {url:'http://phone.test'});
for (const key of ['window','document','navigator','localStorage','location','HTMLElement','Node']) Object.defineProperty(globalThis,key,{value:dom.window[key],configurable:true});
window.matchMedia = () => ({matches:false,addEventListener(){},removeEventListener(){}});
const {api} = await import('../../app/src/main/assets/remote/js/api.js');
const classic = (await import('../../app/src/main/assets/remote/js/views/indicators.js')).default;
const bento = (await import('../../app/src/main/assets/remote/js/bento/views/indicators.js')).default;
const rows = new Map([[0,[{id:'primary',title:'Primary',symbol:'XAU',visible:true}]], [1,[]]]);
const requests=[];
api.get = async path => {
  requests.push(['get',path]);
  if (path.startsWith('/api/indicators/chart?')) {
    const index=Number(new URL(path,'http://phone.test').searchParams.get('paneIndex') || 0);
    return {attached:rows.get(index)||[],hidden:[]};
  }
  if(path==='/api/markets/chart') return {symbol:'XAU',interval:'5'};
  if(path==='/api/indicators/library') return {scripts:[{id:'script',name:'Different study',version:5,lines:1,updatedAt:1}]};
  if(path==='/api/indicators/compatibility') return {supported:[],notSupported:[],versions:[5,6]};
  return {};
};
api.post=async(path,body)=>{
  requests.push(['post',path,body]);
  if(path==='/api/indicators/chart') { rows.get(body.paneIndex).push({id:`pane-${body.paneIndex}`,title:'Different study',symbol:body.symbol,visible:true}); return {}; }
  return {result:{}};
};
const context={chartTarget:{symbol:'XAU',interval:'5',paneIndex:1}, bus:{on:()=>()=>{}},on:()=>()=>{},toast(){}};
const root=document.createElement('main'); document.body.append(root);
const dispose=await classic(context,root,{});
assert(!root.textContent.includes('Primary'), 'Classic panel reads the focused pane rather than the primary pane');
root.querySelector('[title="Attach to the open chart"]').click();
await new Promise(r=>setTimeout(r,30));
assert.equal(requests.filter(r=>r[0]==='post').at(-1)[2].paneIndex,1);
assert.equal(rows.get(0).length,1); assert.equal(rows.get(1).length,1);
assert(root.textContent.includes('Different study'));
dispose(); root.replaceChildren();
const view=await bento(context); root.append(view.node);
assert(view.node.textContent.includes('Different study')); assert(!view.node.textContent.includes('Primary'));
view.node.querySelector('.b-indicator-add-library').click();
const attach=[...view.node.querySelectorAll('button')].find(el=>el.textContent.trim()==='Attach');
assert(attach); attach.click(); await new Promise(r=>setTimeout(r,30));
assert.equal(requests.filter(r=>r[0]==='post').at(-1)[2].paneIndex,1);
assert.equal(rows.get(0).length,1); assert.equal(rows.get(1).length,2);
view.dispose();
console.log('OK — Classic and Bento attach to the focused pane even with the same symbol');
