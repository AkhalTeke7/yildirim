/** Run with jsdom installed: node --experimental-default-type=module tools/tests/remote-language.mjs */
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { JSDOM } from 'jsdom';
const dom = new JSDOM('<!doctype html><html lang="en" dir="ltr"><body></body></html>', { url: 'http://phone.test/#/settings' });
for (const key of ['window','document','localStorage','location','navigator']) Object.defineProperty(globalThis,key,{value:dom.window[key],configurable:true});
const catalog = JSON.parse(readFileSync(new URL('../../app/src/main/assets/remote/i18n/fa.json', import.meta.url), 'utf8'));
globalThis.fetch = async (url) => {
  assert.equal(String(url), '/i18n/fa.json');
  return { ok: true, json: async () => catalog };
};
const i18n = await import('../../app/src/main/assets/remote/js/i18n.js');
await i18n.loadTranslations();
assert.equal(i18n.language(), 'fa', 'Persian is the default language');
assert.equal(i18n.t('Settings'), 'تنظیمات');
assert.equal(i18n.setLanguage('fa'), false);
assert.equal(document.documentElement.lang, 'fa');
assert.equal(document.documentElement.dir, 'rtl');
assert.equal(i18n.t('Settings'), 'تنظیمات');
assert.equal(i18n.t('XAUUSD'), 'XAUUSD', 'symbols are not translated');
const technical = i18n.ltr('http://yildirim.local:8080');
assert.equal(technical.dir, 'ltr'); assert.equal(technical.className, 'ltr-isolate');
assert.equal(localStorage.getItem('yildirim.language'), 'fa');

const { api } = await import('../../app/src/main/assets/remote/js/api.js');
const settingsView = (await import('../../app/src/main/assets/remote/js/views/settings.js')).default;
let settings = { language:'fa', themeMode:'night', themes:[{id:'night',label:'Night',active:true}], skins:[], pairs:['XAUUSD'], hiddenPairs:[], providers:{}, drawingKeys:[], telegramConfigured:false, baleConfigured:false, activeProvider:'demo' };
const puts = [];
api.get = async (path) => {
  if (path === '/api/settings') return structuredClone(settings);
  if (path === '/api/alerts/channels') return { channels: [] };
  if (path === '/api/ai/skills') return { skills: [] };
  if (path === '/api/ai/providers') return { providers: [], active: 'demo' };
  throw new Error(`Unexpected GET ${path}`);
};
api.put = async (path, body) => {
  assert.equal(path, '/api/settings'); puts.push(body);
  settings = { ...settings, ...body };
  return { ok:true, message:'Settings updated', settings:structuredClone(settings) };
};
const events = [];
const ctx = { status:{url:'http://phone.test'}, bus:{ on:()=>()=>{}, emit:(name,payload)=>events.push([name,payload]) } };
const root = document.createElement('main'); document.body.append(root);
const dispose = await settingsView(ctx, root, { title:'Settings' });
await new Promise(r=>setTimeout(r,10));
assert(root.textContent.includes('زبان'));
assert(root.textContent.includes('فارسی'));
assert(root.textContent.includes('پوسته'));
const english = [...root.querySelectorAll('button')].find(b=>b.textContent.trim()==='English');
assert(english, 'language switch offers English');
english.click(); await new Promise(r=>setTimeout(r,10));
assert.deepEqual(puts.at(-1), { language:'en' });
assert.equal(document.documentElement.dir, 'ltr');
assert.equal(i18n.t('Settings'), 'Settings');
assert(events.some(([name])=>name==='language.changed'), 'shell is told to rebuild navigation');
dispose();
console.log('OK — Persian catalog, RTL document, persisted language, settings switch, shared API write and technical LTR isolation');
