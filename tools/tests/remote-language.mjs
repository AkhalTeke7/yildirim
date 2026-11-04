/** Run with jsdom installed: node --experimental-default-type=module tools/tests/remote-language.mjs */
import assert from 'node:assert/strict';
import { JSDOM } from 'jsdom';
const dom = new JSDOM('<!doctype html><html lang="fa" dir="rtl"><body></body></html>', { url: 'http://phone.test/#/settings' });
for (const key of ['window','document','localStorage','location','navigator']) Object.defineProperty(globalThis,key,{value:dom.window[key],configurable:true});
const i18n = await import('../../app/src/main/assets/remote/js/i18n.js');
await i18n.loadTranslations();
assert.equal(i18n.language(), 'en');
assert.equal(i18n.isRtl(), false);
assert.equal(document.documentElement.lang, 'en');
assert.equal(document.documentElement.dir, 'ltr');
assert.equal(i18n.t('Settings'), 'Settings');
assert.equal(i18n.t('Hello {name}', { name: 'XAUUSD' }), 'Hello XAUUSD');
assert.equal(i18n.setLanguage('fa'), false);
assert.equal(document.documentElement.dir, 'ltr');
const technical = i18n.ltr('http://yildirim.local:8080');
assert.equal(technical.dir, 'ltr');
assert.equal(technical.className, 'ltr-isolate');

const { api } = await import('../../app/src/main/assets/remote/js/api.js');
const settingsView = (await import('../../app/src/main/assets/remote/js/views/settings.js')).default;
let settings = { themeMode:'night', themes:[{id:'night',label:'Night',active:true}], skins:[], pairs:['XAUUSD'], hiddenPairs:[], providers:{}, drawingKeys:[], telegramConfigured:false, baleConfigured:false, activeProvider:'demo' };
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
const ctx = { status:{url:'http://phone.test'}, bus:{ on:()=>()=>{}, emit:()=>{} } };
const root = document.createElement('main'); document.body.append(root);
const dispose = await settingsView(ctx, root, { title:'Settings' });
await new Promise(r=>setTimeout(r,10));
assert(!root.textContent.includes('فارسی'));
assert(!root.textContent.includes('Language'));
assert(root.textContent.includes('Appearance'));
const night = [...root.querySelectorAll('button')].find(b=>b.textContent.trim()==='Night');
assert(night, 'theme switch remains');
night.click(); await new Promise(r=>setTimeout(r,10));
assert.deepEqual(puts.at(-1), { themeMode:'night' });
dispose();
console.log('OK — English-only dashboard, no language switch, placeholders and technical LTR isolation');
