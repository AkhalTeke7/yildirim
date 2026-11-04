/** Optional alert condition shared by the Alerts and chart forms. */
export const ALERT_CONDITIONS = [
  ['none', 'None · alert at target'],
  ['mss1m', 'Market structure shift · 1M'],
];
export const conditionHelp = (mode) => mode === 'mss1m'
  ? 'After the zone is reached, a rising approach waits for bearish MSS and a falling approach waits for bullish MSS. Only closed 1-minute candles confirm it.'
  : 'The alert triggers when price reaches the target.';
