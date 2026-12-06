import assert from 'node:assert/strict';
import { JSDOM } from 'jsdom';
const dom = new JSDOM('<!doctype html><body></body>', { url: 'http://phone.test' });
for (const key of ['window', 'document', 'navigator', 'Node', 'localStorage']) Object.defineProperty(globalThis, key, { value: dom.window[key], configurable: true });
const { buildConfirmationFields, DEFAULT_CONFIRMATION_CONFIG } = await import('../../app/src/main/assets/remote/js/alert-condition.js');
const { bentoConfirmation } = await import('../../app/src/main/assets/remote/js/bento/confirmation.js');
for (const style of ['classic', 'bento']) {
  const draft = { confirmationMode: 'mss1m', confirmationConfig: { ...DEFAULT_CONFIRMATION_CONFIG, minPivotAtr: 1.71, rsiLength: 19, enableRsi: true, enableFvg: true, enableIfvg: true, enableCandle: true } };
  const node = style === 'classic' ? buildConfirmationFields(draft) : bentoConfirmation(draft).node;
  document.body.replaceChildren(node);
  assert.equal(node.querySelector('select[aria-label="MSS sensitivity"]').value, 'Custom');
  assert.equal(draft.confirmationConfig.minPivotAtr, 1.71);
  assert.equal(draft.confirmationConfig.rsiLength, 19, 'opening must not overwrite custom values');
  assert.equal(node.querySelectorAll('input').length, 0, 'no technical numeric entry');
  const set = (label, choice) => {
    const select = node.querySelector(`select[aria-label="${label}"]`);
    select.value = choice;
    select.dispatchEvent(new window.Event('change', { bubbles: true }));
  };
  for (const [choice, expected] of [['Small', .1], ['Medium', .25], ['Large', .5], ['Very large', 1]]) {
    set('Minimum FVG size', choice);
    assert.equal(draft.confirmationConfig.minFvgAtr, expected);
    assert([...node.querySelectorAll('select[aria-label="Minimum FVG size"]')].every(s => s.value === choice), 'duplicate controls stay synchronized');
  }
  set('Minimum iFVG size', 'Large');
  assert.equal(draft.confirmationConfig.minIfvgAtr, .5);
  set('MSS sensitivity', 'Strict');
  assert.equal(draft.confirmationConfig.pivotLength, 8);
  assert.equal(draft.confirmationConfig.minBreakAtr, .25);
  assert.equal(draft.confirmationConfig.minFvgAtr, 1, 'MSS preset preserves gap choice');
  set('Candle pattern', 'Engulfing');
  assert.equal(draft.confirmationConfig.candlePattern, 'engulfing');
  set('RSI response', 'Slow');
  set('RSI confirmation', 'Oversold / overbought');
  assert.equal(draft.confirmationConfig.rsiLength, 21);
  assert.equal(draft.confirmationConfig.rsiBullLevel, 30);
  assert.equal(draft.confirmationConfig.rsiBearLevel, 70);
}
console.log('OK — Classic/Bento named presets use matching thresholds, retain custom settings and avoid raw numbers');
