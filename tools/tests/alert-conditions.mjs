/** npm install --no-save --package-lock=false jsdom
 * node --experimental-default-type=module tools/tests/alert-conditions.mjs */
import assert from 'node:assert/strict';
import { JSDOM } from 'jsdom';
const dom = new JSDOM('<!doctype html><body></body>', { url:'http://phone.test' });
for (const key of ['window','document','navigator']) Object.defineProperty(globalThis,key,{value:dom.window[key],configurable:true});
const { api } = await import('../../app/src/main/assets/remote/js/api.js');
const alerts = (await import('../../app/src/main/assets/remote/js/views/alerts.js')).default;
const row = {id:'existing',pair:'Gold / USD',symbol:'XAUUSD',target:100,targetInput:'100',enabled:true,channel:'Phone',confirmationMode:'mss1m',confirmationConfig:{minPivotAtr:1.25},phase:'confirmation'};
api.get = async path => path === '/api/alerts' ? {alerts:[row],pairs:['Gold / USD'],channels:['Phone']} : path === '/api/alerts/engine' ? {total:1,enabled:1} : {quotes:[]};
const calls=[]; api.post = async (path,body) => { calls.push({method:'POST',path,body:structuredClone(body)}); return {}; };
api.put = async (path,body) => { calls.push({method:'PUT',path,body:structuredClone(body)}); return {}; };
const root = document.createElement('main');document.body.append(root);
const dispose = await alerts({bus:{on:()=>()=>{}}},root,{});
const findLabel=(dialog,name)=>[...dialog.querySelectorAll('label')].find(l=>l.querySelector('.field__label')?.textContent===name);
const setValue=(input,value,event)=>{input.value=value;input.dispatchEvent(new window.Event(event,{bubbles:true}));};
const wait=()=>new Promise(r=>setTimeout(r,0));
function openNew() { [...root.querySelectorAll('button')].find(b=>b.textContent.trim()==='New alert').click(); return document.querySelector('.modal-backdrop'); }
async function save(dialog, label) { [...dialog.querySelectorAll('button')].find(b=>b.textContent.trim()===label).click(); await wait(); }
let dialog=openNew(); let condition=findLabel(dialog,'Condition').querySelector('select');
assert.equal(condition.value,'none');
const settings=dialog.querySelector('.cond-advanced');
assert.equal(settings.hidden,true);
setValue(findLabel(dialog,'Target price').querySelector('input'),'101.50','input');
await save(dialog,'Arm alert');
assert.equal(calls.at(-1).body.confirmationMode,'none');
dialog=openNew(); condition=findLabel(dialog,'Condition').querySelector('select');
setValue(condition,'mss1m','change');
assert.equal(dialog.querySelector('.cond-advanced').hidden,false);
assert(dialog.textContent.includes('closed candles of each selected timeframe'));
setValue(findLabel(dialog,'Target price').querySelector('input'),'102','input');
setValue(dialog.querySelector('select[aria-label="MSS sensitivity"]'),'Strict','change');
await save(dialog,'Arm alert');
assert.equal(calls.at(-1).body.confirmationMode,'mss1m');assert.equal(calls.at(-1).body.confirmationConfig.minPivotAtr,1.25);assert.equal(calls.at(-1).body.confirmationConfig.pivotLength,8);
root.querySelector('button[title="Edit alert"]').click();dialog=document.querySelector('.modal-backdrop');
condition=findLabel(dialog,'Condition').querySelector('select');assert.equal(condition.value,'mss1m');
assert.equal(dialog.querySelector('select[aria-label="MSS sensitivity"]').value,'Custom');
setValue(condition,'none','change');await save(dialog,'Save changes');
assert.equal(calls.at(-1).method,'PUT');assert.equal(calls.at(-1).body.confirmationMode,'none');
dispose();console.log('OK — web alert create/edit condition selection, defaults, visibility and API payloads');
