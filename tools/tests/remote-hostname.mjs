/** Run: npm install --no-save --package-lock=false jsdom
 *       node --experimental-default-type=module tools/tests/remote-hostname.mjs
 * All payloads are fixtures; production uses the phone API.
 */
import assert from 'node:assert/strict';
import { JSDOM } from 'jsdom';
const dom = new JSDOM('<!doctype html><body></body>', { url: 'http://192.168.1.7:8080' });
for (const key of ['window', 'document', 'navigator', 'localStorage', 'location']) {
  Object.defineProperty(globalThis, key, { value: dom.window[key], configurable: true });
}
const { api } = await import('../../app/src/main/assets/remote/js/api.js');
const serverView = (await import('../../app/src/main/assets/remote/js/views/server.js')).default;
const listeners = new Set();
const ctx = { bus: { on: (name, handler) => { if (name === 'server.status') listeners.add(handler); return () => listeners.delete(handler); } } };
const emit = (payload) => listeners.forEach((handler) => handler(payload));
const flush = () => new Promise((resolve) => setTimeout(resolve, 5));
const root = document.createElement('main'); document.body.append(root);
let status = {
  state: 'RUNNING', running: true, port: 8081, configuredPort: 8080,
  hostname: 'yildirim', localHostname: 'yildirim.local', hostnameState: 'UNAVAILABLE',
  hostnameUrl: null, hostnameError: 'Multicast is filtered on this network',
  url: 'http://192.168.1.7:8081', ipUrl: 'http://192.168.1.7:8081',
  address: '192.168.1.7', addresses: [{ host: '192.168.1.7', url: 'http://192.168.1.7:8081', transport: 'Wi-Fi', interface: 'wlan0' }],
  loopbackUrl: 'http://127.0.0.1:8081', clients: 1, devices: 1, maxDevices: 24,
  requestsServed: 2, uptimeMs: 1000, device: { id: 'this-browser', name: 'Desktop' }, sessions: [],
};
let code = '123456';
const puts = [];
api.get = async (path) => {
  if (path === '/api/status') return structuredClone(status);
  if (path === '/api/devices') return { devices: [{ id: 'this-browser', name: 'Desktop', requests: 2, lastSeenAt: 1 }] };
  if (path === '/api/app/info') return { name: 'Yildirim', server: {}, features: [] };
  if (path === '/api/remote/pairing-code') return { code, expiresAt: Date.now() + 300000, url: `${status.url}/#pair=${code}` };
  throw new Error(`Unexpected GET ${path}`);
};
api.put = async (path, body) => {
  puts.push([path, body]);
  assert.equal(path, '/api/remote/hostname');
  status = { ...status, hostname: body.hostname, localHostname: `${body.hostname}.local`, hostnameState: 'REGISTERING', hostnameUrl: null, hostnameError: null, url: status.ipUrl };
  return { hostname: body.hostname, localHostname: status.localHostname, status: structuredClone(status) };
};
api.url = (path) => path;
const copied = [];
Object.defineProperty(navigator, 'clipboard', { value: { writeText: async (text) => copied.push(text) }, configurable: true });
const dispose = await serverView(ctx, root, { title: 'Remote access' });
await flush();
const button = (label) => [...root.querySelectorAll('button')].find((node) => node.textContent.trim() === label);
const input = () => root.querySelector('input[placeholder="yildirim"]');
assert(input(), 'the browser can edit the local name');
assert.equal(input().value, 'yildirim');
assert(root.textContent.includes('http://yildirim.local:8081'), 'preview uses the actual fallback port');
assert(root.textContent.includes('Multicast is filtered'), 'failure is visible');
assert(root.textContent.includes('http://192.168.1.7:8081'), 'IP remains usable');
assert(!root.textContent.includes('127.0.0.1'), 'loopback is not useful to remote browsers');
assert(!root.textContent.includes('carrier IP sits behind NAT'));
assert(!root.textContent.includes('The registry served with this payload'));
button('Copy .teke hosts entry').click(); await flush();
assert(copied.includes('192.168.1.7 yildirim.teke'), 'custom suffix instructions use the current IP');

input().value = 'x'; input().dispatchEvent(new window.Event('input'));
// A heartbeat must not erase an in-progress edit or replace the focused node.
const originalInput = input();
emit({ ...status, requestsServed: 3 });
assert.equal(input(), originalInput); assert.equal(input().value, 'x');
button('Save name').click(); await flush();
assert.deepEqual(puts, [['/api/remote/hostname', { hostname: 'x' }]]);
assert.equal(input().value, 'x');
assert(root.textContent.includes('http://x.local:8081'));
assert(root.textContent.includes('Advertising the name'));

status = { ...status, hostnameState: 'READY', hostnameUrl: 'http://x.local:8081', url: 'http://x.local:8081' };
emit(status); await flush();
assert(root.textContent.includes('Advertised on this network'));
assert(root.textContent.includes('http://192.168.1.7:8081'), 'ready name does not remove fallback');
assert(root.textContent.includes('Direct IP address'), 'the direct fallback remains visible when .local is ready');
button('Copy pairing link').click(); await flush();
assert(copied.includes('http://x.local:8081/#pair=123456'), 'pairing link uses the ready name and bound port');
assert(root.querySelector('img.qr').getAttribute('src').includes(encodeURIComponent('http://x.local:8081')), 'QR refreshes after a name change');
assert(root.textContent.includes('this browser'), 'shared status broadcasts retain this browser identity');

// DHCP change: the same name follows the new IP; a stale name URL is not shown.
status = { ...status, address: '192.168.1.42', ipUrl: 'http://192.168.1.42:8081', url: 'http://192.168.1.42:8081', hostnameUrl: null, hostnameState: 'REGISTERING', addresses: [{ host: '192.168.1.42', url: 'http://192.168.1.42:8081', transport: 'Wi-Fi', interface: 'wlan0' }] };
emit(status); await flush();
button('Copy pairing link').click(); await flush();
assert(copied.includes('http://192.168.1.42:8081/#pair=123456'));
assert(copied.includes('192.168.1.42 x.teke') || root.textContent.includes('192.168.1.42'));
status = { ...status, hostnameState: 'READY', hostnameUrl: 'http://x.local:8081', url: 'http://x.local:8081' };
emit(status); await flush();
assert(root.textContent.includes('http://x.local:8081'));

// A conflict must fall back, not advertise someone else's address as ours.
status = { ...status, hostnameState: 'UNAVAILABLE', hostnameUrl: null, hostnameError: 'Another device is already using x.local', url: status.ipUrl };
emit(status); await flush();
assert(root.textContent.includes('Another device is already using x.local'));
button('Copy pairing link').click(); await flush();
assert(copied.includes('http://192.168.1.42:8081/#pair=123456'));
dispose(); assert.equal(listeners.size, 0);
console.log('OK — remote hostname edit, heartbeat focus, readiness/fallback, actual port, pairing/QR, DHCP change and conflict');
