/** The Classic analysis hero wears the shared nodes: one per day, a tap opens that day's trades.
 * npm install --no-save --package-lock=false jsdom@24
 * node tools/tests/classic-equity-nodes.mjs */
import assert from 'node:assert/strict';
import { JSDOM } from 'jsdom';

const dom = new JSDOM('<!doctype html><html><body></body></html>', { url: 'http://phone.test' });
for (const key of ['window', 'document', 'Node', 'HTMLElement', 'location', 'localStorage']) {
  globalThis[key] = dom.window[key];
}
// Node 22 ships its own getter-only `navigator`; swap it for the jsdom one.
Object.defineProperty(globalThis, 'navigator', { value: dom.window.navigator, configurable: true });
globalThis.ResizeObserver = class {
  constructor(cb) { this.cb = cb; }
  observe() {}
  disconnect() {}
};

const trade = (id, date, time, result, pnl) => ({
  id, journalDate: date, createdAt: time, outcome: result, result, pnl, pnlValue: pnl,
  pair: `Pair ${id}`, direction: id % 2 ? 'Long' : 'Short', journal: 'live',
});
const rows = [
  trade(3, '2026-11-19', 30, 'LOSS', -2), trade(1, '2026-11-18', 10, 'WIN', 3),
  trade(2, '2026-11-19', 20, 'OPEN', 999), trade(4, '2026-11-19', 40, 'WIN', 1),
  trade(5, '2026-11-19', 50, 'BE', 0), trade(6, '2026-11-19', 60, 'WIN', 2),
  trade(7, '2026-11-19', 70, 'LOSS', -1),
];
const stats = {
  trades: rows.length, net: 3, winRate: 60, wins: 4, losses: 2, breakeven: 1,
  profitFactor: 2, grossProfit: 6, grossLoss: 3, averageWin: 1.5, averageLoss: -1.5,
  avgR: 0.8, rTrades: 5, expectancy: 0.4, maxDrawdown: 2, bestWinStreak: 3,
  worstLossStreak: 1, currentStreak: 'W2', longPnl: 2, shortPnl: 1, longCount: 4,
  shortCount: 3, longWinRate: 50, shortWinRate: 50, equity: [0, 3, 3, 1, 2, 2, 4, 3],
  daily: [], weekdayBuckets: [], sessionBuckets: [], strategyBuckets: [],
  pairBuckets: [], histogram: [], outcomeStreaks: [], best: null, worst: null,
};
const payloadFor = (path) => {
  if (String(path).startsWith('/api/journal/stats')) return stats;
  if (String(path).startsWith('/api/journal/trades')) return { trades: rows };
  if (String(path).startsWith('/api/journal/folders')) return { folders: [] };
  return {};
};
globalThis.fetch = async (path) => ({
  ok: true,
  status: 200,
  json: async () => payloadFor(path),
  text: async () => JSON.stringify(payloadFor(path)),
});

const { default: analysisView } = await import('../../app/src/main/assets/remote/js/views/analysis.js');
const container = document.createElement('div');
document.body.append(container);
const ctx = { bus: { on: () => () => {}, emit: () => {} } };
await analysisView(ctx, container, {});
await new Promise((resolve) => setTimeout(resolve, 0));

const nodes = container.querySelectorAll('.analysis-curve__node');
assert.equal(nodes.length, 2, 'multiple trades on one date share a daily node');
assert.equal(container.querySelectorAll('.analysis-curve__node.is-loss').length, 0, 'the mixed day nets to flat');
assert.equal(container.querySelectorAll('.analysis-curve__node.is-win').length, 1, 'positive day is a win circle');
assert.equal(container.querySelectorAll('.analysis-curve__node.is-none').length, 1, 'flat day keeps a neutral mark');
assert.match(nodes[0].style.left, /%$/, 'nodes are positioned in percent over the stretched svg');
assert.ok(nodes[1].getAttribute('aria-label').includes('6 trades'), 'a node names the whole day');
assert.ok(nodes[1].getAttribute('aria-label').includes('Open that day'), 'a node says what it opens');
assert.ok(container.textContent.includes('7 trades · 2 days'), 'the card keeps trade totals distinct from daily points');
assert.ok(container.textContent.includes('tap a day node'), 'the card says what a node does');

// A tap hands back that day's trades, as the page's own day sheet.
nodes[1].dispatchEvent(new dom.window.MouseEvent('click', { bubbles: true }));
await new Promise((resolve) => setTimeout(resolve, 0));
const modal = document.querySelector('.modal');
assert.ok(modal, 'tapping a node opens the day sheet');
assert.ok(modal.textContent.includes('2026-11-19'), 'the sheet is that day');
for (let id = 2; id <= 7; id++) {
  assert.ok(modal.textContent.includes(`Pair ${id}`), `the sheet includes trade ${id} from that date`);
}
assert.equal(container.querySelectorAll('.analysis-curve__node.is-active').length, 1, 'the tapped node keeps its ring');

console.log('OK — the Classic analysis hero wears one node per day and a tap opens that day\'s dossier cards');
