/** npm install --no-save --package-lock=false jsdom@24 */
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { JSDOM } from 'jsdom';
const dom = new JSDOM('<!doctype html><html><body></body></html>', {url: 'http://phone.test', pretendToBeVisual:true});
for (const key of ['window','document','Node','HTMLElement','Element','Event','MutationObserver','localStorage','location']) globalThis[key] = dom.window[key];
globalThis.requestAnimationFrame = fn => setTimeout(fn, 0);
globalThis.cancelAnimationFrame = clearTimeout;
window.matchMedia = () => ({matches:false, addEventListener(){}, removeEventListener(){}});
const {api} = await import('../../app/src/main/assets/remote/js/api.js');
api.get = async () => ({available:false});
const {openHistoricalBacktestSheet, bentoSheet} = await import('../../app/src/main/assets/remote/js/bento/flows.js');
const css = readFileSync(new URL('../../app/src/main/assets/remote/styles/bento.css', import.meta.url), 'utf8');
assert.match(css, /\.b-replay-start-sheet\s*>\s*\.b-sheet__head\s*\{\s*display:\s*none/);
for (const hosted of [false, true]) {
  const host = hosted ? { createPrompt: opts => bentoSheet({...opts, chart:true}), overlay:document.createElement('div') } : null;
  const sheet = openHistoricalBacktestSheet({toast(){}}, 'OANDA:XAUUSD', host);
  await new Promise(resolve => setTimeout(resolve, 0));
  const panel = sheet.panel;
  assert(panel.classList.contains('b-replay-start-sheet'));
  assert.equal(panel.getAttribute('aria-label'), 'Historical replay · OANDA:XAUUSD');
  assert(!panel.hasAttribute('aria-labelledby'));
  assert.equal(panel.querySelectorAll('h1').length, 1);
  assert.equal(panel.querySelector('h1').textContent, 'Historical replay · OANDA:XAUUSD');
  const helpBtn = panel.querySelector('.b-replay-title-row .b-replay-help__btn');
  assert(helpBtn, 'a ? help tooltip button sits next to the symbol title');
  helpBtn.click();
  assert(panel.querySelector('.b-replay-help.is-open .b-replay-help__popover'), 'clicking ? toggles the replay guide tooltip');
  assert(panel.querySelector('.b-replay-instrument__trigger'), 'styled Bento instrument trigger is rendered');
  assert(panel.querySelector('.b-replay-actions .b-replay-btn--download .b-icon-badge'), 'Download range is a Bento button with an icon badge');
  assert(panel.querySelector('.b-replay-actions .b-replay-btn--open .b-icon-badge'), 'Open replay is a Bento button with an icon badge');
  const endDateBtn = panel.querySelector('[aria-label="Choose replay end date"]');
  assert(endDateBtn);
  endDateBtn.click();
  assert(panel.querySelector('.b-replay-picker__panel:not([hidden]) .b-replay-picker__dialog[aria-label="End date"]'),
    'clicking a date field opens the floating calendar dialog panel');
  panel.querySelector('.b-replay-picker__modal-close').click();
  assert(panel.querySelector('.b-replay-picker__panel').hidden, 'closing the modal hides the date panel');
  assert(panel.textContent.includes('Download range') && panel.textContent.includes('Open replay'),
    'the bento prompt offers the same download the phone and the classic panel do');
  assert(!panel.textContent.includes('One calendar month of earlier history is included automatically'));
  assert(!panel.textContent.includes('The replay uses the main chart behind this sheet'));
  assert(!panel.textContent.includes("Choose a start time to reveal the phone's stored M1 history"));
  assert(panel.textContent.includes('Keep this sheet open while downloading'));
  assert(panel.textContent.includes('Downloading fetches exactly the months between the start and end dates — no more. Stopping keeps completed days.'),
    'the bento sheet carries the same download sentence as the phone and the classic panel');
  panel.querySelector('[aria-label="Back to markets"]').click();
  assert(!panel.isConnected, 'back closes the prompt');
}
console.log('OK — clean replay prompt, named dialog, preserved controls and working back');
