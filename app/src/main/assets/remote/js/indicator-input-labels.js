/** Only known UI terms are renamed. Script-specific titles and all setting IDs survive. */
export function indicatorInputName(title) {
  const text = String(title || 'Setting');
  return ({ length: 'Number of candles', source: 'Price to use', timeframe: 'Calculation timeframe',
    offset: 'Shift on chart', overlay: 'Show on price chart', inputs: 'Settings',
    'saved values': 'Other saved settings', 'line width': 'Line thickness',
    'show labels': 'Show text labels' })[text.toLowerCase()] || text;
}
export function indicatorInputHelp(spec) {
  const original = String(spec.title || spec.id || 'Setting');
  const explanation = ({ length: 'How many candles the calculation uses.', source: 'The price series used in the calculation.',
    timeframe: 'The candle interval used by this setting.', offset: 'Moves the drawing forward or backward by this many candles.' })[original.toLowerCase()];
  return [indicatorInputName(original) !== original ? `Script name: ${original}.` : '', spec.tooltip || explanation || ''].filter(Boolean).join(' ');
}
