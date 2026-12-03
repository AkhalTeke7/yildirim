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

/**
 * What a partly closed group of position boxes has already earned, or null.
 *
 * A chart with several position tools is one journal entry and it stays OPEN
 * until every box is closed — but the boxes that already closed keep their R, so
 * a stop is not lost behind a sibling that is still running. This is that sum: a
 * realised figure from closed boxes, never the unrealised move of an open one.
 */
export function partialPnl(trade) {
  if (tradeOutcome(trade) !== 'OPEN') return null;
  const boxes = Array.isArray(trade?.boxes) ? trade.boxes : [];
  if (boxes.length < 2) return null;
  // `Number(null)` is 0, so a box that closed without a readable R must be
  // rejected by type — counting it would invent a breakeven box.
  const closed = boxes.filter((box) => box && box.closed === true
    && typeof box.rMultiple === 'number' && Number.isFinite(box.rMultiple));
  if (!closed.length || closed.length === boxes.length) return null;
  const total = closed.reduce((sum, box) => sum + Number(box.rMultiple), 0);
  return { closed: closed.length, total: boxes.length, rMultiple: Math.abs(total) < 1e-9 ? 0 : total };
}

/** The one-line figure a card prints beside an open entry, at the journal's 1R = 1%. */
export function formatPartialPnl(trade) {
  const partial = partialPnl(trade);
  if (partial === null) return null;
  return `${partial.rMultiple >= 0 ? '+' : ''}${partial.rMultiple.toFixed(2)}% · ${partial.closed}/${partial.total} boxes`;
}

export function isDecidedTrade(trade) {
  return DECIDED.has(tradeOutcome(trade));
}
