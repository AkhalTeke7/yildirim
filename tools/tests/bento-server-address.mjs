/** npm install --no-save --package-lock=false jsdom@24
 * node tools/tests/bento-server-address.mjs */
import assert from 'node:assert/strict';
import { JSDOM } from 'jsdom';
const dom = new JSDOM('<!doctype html><html><body></body></html>', { url: 'http://192.168.1.5:8080' });
for (const key of ['window', 'document', 'Node', 'HTMLElement', 'location', 'localStorage']) globalThis[key] = dom.window[key];
window.matchMedia = () => ({matches:false, addEventListener(){}, removeEventListener(){}});
const { api } = await import('../../app/src/main/assets/remote/js/api.js');
api.get = async path => {
  if (path === '/api/status') return { running: true, url:'http://192.168.1.5:8080', ipUrl:'http://192.168.1.5:8080', hostnameUrl:'http://yildirim.local:8080', loopbackUrl:'http://127.0.0.1:8080', vpnActive:true };
  if (path === '/api/devices') return { devices:[], sessions:[] };
  if (path === '/api/app/info') return {};
  if (path === '/api/remote/pairing-code') return {code:'123456',url:'http://192.168.1.5:8080/#pair=123456'};
  throw Error(path);
};
const { default: serverView } = await import('../../app/src/main/assets/remote/js/bento/views/server.js');
const view = await serverView({ on: () => () => {}, toast() {} });
assert(view.node.textContent.includes('VPN detected'));
assert(view.node.textContent.includes('http://yildirim.local:8080'));
assert(!view.node.textContent.includes('127.0.0.1'), 'desktop must not be offered its own loopback as the phone address');
assert(view.node.textContent.includes('192.168.1.5:8080'));
view.dispose();
console.log('OK — desktop sees LAN address, optional name and VPN guidance, not misleading loopback');
