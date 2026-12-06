/** Same named thresholds as native ConfirmationPresets. Values, not labels,
 * cross the API; untouched custom settings are never rounded to a preset. */
import { el } from './ui.js';
export const GAP_SIZES = [['Any size', 0], ['Small', .1], ['Medium', .25], ['Large', .5], ['Very large', 1]];
export const MSS_PRESETS = [
  ['Sensitive', { pivotLength: 2, minPivotAtr: .25, minPivotBars: 2, minBreakAtr: .05, displacementLookback: 15 }],
  ['Balanced', { pivotLength: 5, minPivotAtr: .75, minPivotBars: 5, minBreakAtr: .1, displacementLookback: 10 }],
  ['Strict', { pivotLength: 8, minPivotAtr: 1.25, minPivotBars: 8, minBreakAtr: .25, displacementLookback: 5 }],
];
function presetField(label, cfg, choices, onChange) {
  const selected = choices.find(([name, patch]) => Object.entries(patch).every(([key, value]) => String(cfg[key]) === String(value)))?.[0] || 'Custom';
  const select = el('select', { 'aria-label': label, onChange: event => {
    const patch = choices.find(([name]) => name === event.target.value)?.[1];
    if (patch) { Object.assign(cfg, patch); onChange?.(); }
  } }, ...(selected === 'Custom' ? [el('option', { value: 'Custom', text: 'Custom · saved values', disabled: true })] : []),
  ...choices.map(([name]) => el('option', { value: name, text: name })));
  select.value = selected;
  select.syncPreset = () => {
    const value = choices.find(([name, patch]) => Object.entries(patch).every(([key, v]) => String(cfg[key]) === String(v)))?.[0] || 'Custom';
    if (value === 'Custom' && ![...select.options].some(o => o.value === 'Custom'))
      select.prepend(el('option', { value: 'Custom', text: 'Custom · saved values', disabled: true }));
    select.value = value;
  };
  return el('label', { class: 'cond-preset' }, el('span', { text: label }), select);
}
export function namedConfirmationFields(kind, cfg, onChange) {
  if (kind === 'candle') return presetField('Candle pattern', cfg, [['Any reversal pattern', { candlePattern: 'any' }], ['Pin bar', { candlePattern: 'pin' }], ['Engulfing', { candlePattern: 'engulfing' }], ['Strong candle', { candlePattern: 'strong' }]], onChange);
  if (kind === 'mss') return presetField('MSS sensitivity', cfg, MSS_PRESETS, onChange);
  if (kind === 'fvg' || kind === 'ifvg') {
    const key = kind === 'fvg' ? 'minFvgAtr' : 'minIfvgAtr';
    return presetField(`Minimum ${kind === 'fvg' ? 'FVG' : 'iFVG'} size`, cfg,
      GAP_SIZES.map(([label, value]) => [label, { [key]: value }]), onChange);
  }
  return el('div', { class: 'cond-presets' },
    presetField('RSI response', cfg, [['Fast', { rsiLength: 7 }], ['Balanced', { rsiLength: 14 }], ['Slow', { rsiLength: 21 }]], onChange),
    presetField('RSI confirmation', cfg, [['Midline', { rsiBullLevel: 50, rsiBearLevel: 50 }], ['Oversold / overbought', { rsiBullLevel: 30, rsiBearLevel: 70 }]], onChange));
}

export function syncNamedFields(root) { root.querySelectorAll("select").forEach(select => select.syncPreset?.()); }
