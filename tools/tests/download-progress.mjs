import assert from 'node:assert/strict';
import { JSDOM } from 'jsdom';
import { downloadFraction, downloadRing } from '../../app/src/main/assets/remote/js/download-progress.js';
const dom = new JSDOM('<body/>');
const el = (tag, attrs, ...children) => {
 const node = dom.window.document.createElement(tag);
 for (const [key,value] of Object.entries(attrs)) {
  if (key === 'text') node.textContent = value;
  else node.setAttribute(key,value);
 }
 node.append(...children); return node;
};
assert.equal(downloadFraction(0,2,null,null),null);
assert.equal(downloadFraction(0,2,0,0),null);
assert.equal(downloadFraction(0,2,5,10),.25);
assert.equal(downloadFraction(1,2,5,10),.75);
assert.equal(downloadFraction(1,2,10,10),1);
assert.equal(downloadFraction(0,1,-5,10),0);
const waiting=downloadRing(el,null);
assert(waiting.classList.contains('is-pending'));
assert(!waiting.hasAttribute('aria-valuenow'),'unknown progress never invents a percent');
const known=downloadRing(el,.75);
assert.equal(known.getAttribute('aria-valuenow'),'75');
assert.equal(known.textContent,'75%');
console.log('OK — real day/month progress, determinate ring percentage, honest unknown state');
