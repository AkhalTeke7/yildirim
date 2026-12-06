import assert from 'node:assert/strict';
import { indicatorInputName, indicatorInputHelp } from '../../app/src/main/assets/remote/js/indicator-input-labels.js';
assert.equal(indicatorInputName('Length'), 'Number of candles');
assert.equal(indicatorInputName('Custom liquidity sweep'), 'Custom liquidity sweep');
assert(indicatorInputHelp({ title: 'Length' }).includes('Script name: Length'));
const tooltip = 'A long custom explanation from the script author.';
assert(indicatorInputHelp({ title: 'Custom', tooltip }).includes(tooltip));
console.log('OK — simple known names, original names in help and custom script explanations preserved');
