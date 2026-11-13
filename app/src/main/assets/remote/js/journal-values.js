/** Realised journal values, aligned with the phone's journal model.
 * An open plan can carry a projected P&L, but that is not a result. */
const DECIDED = new Set(['WIN', 'LOSS', 'BE']);

export function tradeOutcome(trade) {
  const raw = String(trade.outcome || trade.result || 'OPEN').trim().toUpperCase();
  if (raw === 'BREAKEVEN' || raw === 'BREAK EVEN') return 'BE';
  if (raw === 'RUNNING' || raw === 'ACTIVE') return 'OPEN';
  if (raw === 'IDEA' || raw === 'PLAN') return 'ANALYSIS';
  return raw;
}

export function finiteNumber(value) {
  if (value == null || (typeof value === 'string' && !value.trim()) || typeof value === 'boolean') return null;
  const number = Number(value);
  return Number.isFinite(number) ? number : null;
}

export function journalPnl(trade) {
  // The phone supplies pnlValue from its validated parser; null explicitly means
  // that the saved field is not a P&L (for example a risk ratio like 1:2).
  if (trade.pnlValue !== undefined) return finiteNumber(trade.pnlValue);
  // Older responses without pnlValue still need a conservative fallback. Match
  // the phone's Persian/Arabic digit and separator normalisation and reject any
  // extra characters rather than interpreting a prefix of a risk ratio.
  const raw = String(trade.pnl ?? '').trim()
    .replace(/[۰-۹]/g, (d) => String(d.charCodeAt(0) - 0x06f0))
    .replace(/[٠-٩]/g, (d) => String(d.charCodeAt(0) - 0x0660))
    .replace(/٫/g, '.').replace(/[٬, ]/g, '');
  if (!/^[+-]?(?:\d+(?:\.\d*)?|\.\d+)[%٪]?$/.test(raw)) return null;
  return finiteNumber(raw.replace(/[%٪]$/, ''));
}

export function realisedPnl(trade) {
  return DECIDED.has(tradeOutcome(trade)) ? journalPnl(trade) : null;
}

export function formatRealisedPnl(trade) {
  const amount = realisedPnl(trade);
  return amount === null ? '—' : `${amount >= 0 ? '+' : ''}${amount.toFixed(2)}%`;
}

export function isDecidedTrade(trade) {
  return DECIDED.has(tradeOutcome(trade));
}
