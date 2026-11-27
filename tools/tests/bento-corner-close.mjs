import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { JSDOM } from 'jsdom';
const dom = new JSDOM('<!doctype html><body></body>', { pretendToBeVisual:true, url:'http://phone.test' });
for (const key of ['document','window','Node','Event','HTMLElement','requestAnimationFrame']) Object.defineProperty(globalThis,key,{value:dom.window[key],configurable:true});
const { circleBtn, openSheet } = await import('../../app/src/main/assets/remote/js/bento/kit.js');
let clicks = 0;
for (const label of ['Close', 'close', 'Close dossier', 'Close the menu', 'Close alert editor']) {
  const button = circleBtn('close', { label, onClick: () => clicks++ });
  assert(button.classList.contains('b-corner-close'));
  assert.equal(button.getAttribute('aria-label'), label);
  assert(button.querySelector('svg'));
  assert(!button.querySelector('.b-icon-badge'), 'close uses a plain X instead of flower badge');
  button.click();
}
assert.equal(clicks, 5);
let closed = 0;
const sheet = openSheet({ title: 'Chart style', onClose: () => closed++ });
const button = sheet.panel.querySelector('.b-sheet__head .b-corner-close');
assert(button && button.getAttribute('aria-label') === 'Close');
assert.equal(sheet.panel.getAttribute('role'), 'dialog');
button.click(); assert.equal(closed, 1); assert(!sheet.panel.isConnected);
const css = readFileSync('app/src/main/assets/remote/styles/bento.css', 'utf8');
assert.match(css, /\.b-sheet__head > \.b-corner-close\s*\{[^}]*position:\s*absolute;\s*top:\s*0;\s*right:\s*0/);
assert.match(css, /\.b-circle\.b-corner-close::before\s*\{[^}]*background:\s*#ff9db8/);
assert.match(css, /\.b-circle:not\(\.b-corner-close\):hover/);
console.log('OK — corner closes: plain X, labels, callbacks and sheet placement');
