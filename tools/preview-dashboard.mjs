/**
 * Desktop preview of the remote dashboard — no phone, no Android build.
 *
 * The dashboard normally talks to Ktor inside the app. This script serves the
 * same `app/src/main/assets/remote/` tree over HTTP and answers the handful of
 * endpoints the Markets page calls with **sample data**, so a page that fails to
 * mount (for example a module that does not parse) can be seen and fixed on a
 * laptop instead of only on a handset. Nothing here ships with the app, and the
 * numbers are generated, so treat it as a viewport, not as market data.
 *
 *   node tools/preview-dashboard.mjs            # http://localhost:8080
 *   PORT=9000 node tools/preview-dashboard.mjs
 *   node tools/preview-dashboard.mjs --verify   # boot check, prints a verdict
 *
 * Every request is logged, so a missing endpoint shows up as a 404 line while the
 * page is being poked at.
 */
import { createServer } from 'node:http';
import { createHash } from 'node:crypto';
import { createReadStream, existsSync, statSync } from 'node:fs';
import { extname, join, normalize, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';

const root = resolve(fileURLToPath(new URL('../app/src/main/assets/remote/', import.meta.url)));
/** The phone serves /fonts/*.ttf from res/font; mirror it so the faces render. */
const fontRoot = resolve(root, '../../res/font');
const FONTS = {
  'inter.ttf': 'inter_variable.ttf',
  'space-grotesk.ttf': 'space_grotesk_variable.ttf',
  'jetbrains-mono.ttf': 'jetbrains_mono_variable.ttf',
  'orkhon.ttf': 'noto_sans_old_turkic.ttf',
  'fraunces.ttf': 'fraunces_variable.ttf',
  'vazirmatn.ttf': 'vazirmatn_variable.ttf',
};

/** Per-chart hidden overlay ids, so the preview behaves like the phone. */
const HIDDEN_INDICATORS = new Map();
/** The phone-wide UI-style axis, mirrored from SettingsStore.kt. */
let uiStyle = 'CLASSIC';

/** Dossiers filed in this preview session, so delete can be exercised. */
const JOURNAL_TRADES = [
  { id: 'preview-trade-1', externalId: 'preview-seed-1', pair: 'Gold / USD', direction: 'Long',
    outcome: 'WIN', result: 'WIN', pnlValue: 12.5, pnl: '+12.5%', strategy: 'Breakout',
    strategies: ['Breakout'], note: 'London breakout held — logged from a chart snapshot.',
    journalDate: '2026-10-30', createdAt: 1761955200000, images: [], journal: 'live', timeframe: '15M' },
  { id: 'preview-trade-2', externalId: 'preview-seed-2', pair: 'GBP / USD', direction: 'Short',
    outcome: 'LOSS', result: 'LOSS', pnlValue: -4, pnl: '-4%', strategy: 'Range',
    strategies: ['Range'], note: 'Stopped at the range top; the plan invalidated and the stop did its job.',
    journalDate: '2026-11-02', createdAt: 1762190400000, images: [], journal: 'backtest', timeframe: '1H' },
  { id: 'preview-trade-3', externalId: 'preview-seed-3', pair: 'EUR / USD', direction: 'Long',
    outcome: 'WIN', result: 'WIN', pnlValue: 8, pnl: '+8%', strategy: 'BOS retest 15m',
    strategies: ['BOS retest 15m'], note: 'Retest entry from the replay, filed into Scalp.',
    journalDate: '2026-11-04', createdAt: 1762262400000, images: [], journal: 'scalp', timeframe: '5M' },
];
// Two months of daily results, so Analyze › Calendar shows every fill (big win,
// win, loss, flat, today) without waiting for real dossiers: the previous month
// in full, and the current one up to today — never a dated result in the future.
// The pattern is the design reference's November.
{
  const pattern = { 3: 6, 5: 1, 7: 0, 9: -1, 10: 1, 12: 0, 15: 1, 16: 1, 17: 0, 22: 4, 23: 5, 24: -2 };
  const pad = (n) => String(n).padStart(2, '0');
  const pairs = ['Gold / USD', 'EUR / USD', 'GBP / USD', 'US Oil'];
  const strategies = ['Breakout', 'BOS retest 15m', 'Range', 'Liquidity sweep'];
  const now = new Date();
  const previous = new Date(now.getFullYear(), now.getMonth() - 1, 1);
  [[previous, 31], [now, now.getDate()]].forEach(([month, lastDay]) => {
    Object.entries(pattern).forEach(([day, pnl], index) => {
      if (Number(day) > lastDay) return;
      const date = `${month.getFullYear()}-${pad(month.getMonth() + 1)}-${pad(day)}`;
      JOURNAL_TRADES.push({
        id: `preview-month-${date}`, externalId: `preview-month-${date}`, pair: pairs[index % pairs.length], direction: pnl < 0 ? 'Short' : 'Long',
        outcome: pnl > 0 ? 'WIN' : pnl < 0 ? 'LOSS' : 'BE', result: pnl > 0 ? 'WIN' : pnl < 0 ? 'LOSS' : 'BE',
        pnlValue: pnl, pnl: `${pnl > 0 ? '+' : ''}${pnl}%`, strategy: strategies[index % strategies.length],
        strategies: [strategies[index % strategies.length]], note: 'Seeded for the calendar preview.',
        journalDate: date, createdAt: now.getTime(), images: [], journal: 'live', timeframe: '15M',
      });
    });
  });
}
const JOURNAL_FOLDERS = [
  { id: 'live', name: 'Live', createdAt: 0, builtin: true },
  { id: 'backtest', name: 'Backtest', createdAt: 1, builtin: true },
  { id: 'scalp', name: 'Scalp', createdAt: 2, builtin: false },
];
const port = Number(process.env.PORT || 8080);
const verifyOnly = process.argv.includes('--verify');

const TYPES = {
  '.html': 'text/html; charset=utf-8',
  '.js': 'text/javascript; charset=utf-8',
  '.mjs': 'text/javascript; charset=utf-8',
  '.css': 'text/css; charset=utf-8',
  '.json': 'application/json; charset=utf-8',
  '.svg': 'image/svg+xml',
  '.png': 'image/png',
  '.txt': 'text/plain; charset=utf-8',
};

// ------------------------------------------------------------------ sample data

// The same list ChartTimeframes.kt serves the phone: seconds included, so the
// preview can never show fewer timeframes than the app (tools/tests/check-live-chart.py
// compares the two).
const INTERVALS = [
  { value: '1S', label: '1S', ms: 1e3 },
  { value: '5S', label: '5S', ms: 5e3 },
  { value: '10S', label: '10S', ms: 10e3 },
  { value: '1', label: '1M', ms: 60e3 },
  { value: '2', label: '2M', ms: 120e3 },
  { value: '3', label: '3M', ms: 180e3 },
  { value: '5', label: '5M', ms: 300e3 },
  { value: '10M', label: '10M', ms: 600e3 },
  { value: '15', label: '15M', ms: 900e3 },
  { value: '30', label: '30M', ms: 1800e3 },
  { value: '45M', label: '45M', ms: 2700e3 },
  { value: '1H', label: '1H', ms: 3600e3 },
  { value: '2H', label: '2H', ms: 7200e3 },
  { value: '3H', label: '3H', ms: 10800e3 },
  { value: '4H', label: '4H', ms: 14400e3 },
  { value: '5H', label: '5H', ms: 18000e3 },
  { value: '1D', label: '1D', ms: 86400e3 },
].map((entry) => ({ ...entry, barMs: entry.value === '1D' ? 0 : entry.ms }));

// Split view has to answer too, otherwise the chart card's Promise.all fails and
// the preview looks broken rather than sparse.
const PANE_SHAPES = {
  single: { label: 'One chart', count: 1, rows: 1, columns: 1 },
  'split-v': { label: 'Two columns', count: 2, rows: 1, columns: 2 },
  'split-h': { label: 'Two rows', count: 2, rows: 2, columns: 1 },
  grid: { label: 'Four panes', count: 4, rows: 2, columns: 2 },
  six: { label: 'Six panes', count: 6, rows: 2, columns: 3 },
  nine: { label: 'Nine panes', count: 9, rows: 3, columns: 3 },
};
let paneLayout = 'single';

// Three months of M1-ish context plus a few hours after the chosen start, so
// the replay has real history behind it in this preview. Each bar is one minute;
// the store on a phone holds years. Fixed UTC−5 like the archive.
const HISTORY = (() => {
  const bars = [];
  let price = 4140;
  const contextStart = Date.UTC(2023, 8, 1, 5, 0);  // 00:00 UTC−5, months of context before
  const start = Date.UTC(2024, 0, 2, 5, 0);         // 00:00 UTC−5
  const count = Math.round((start + 600 * 60_000 - contextStart) / 60_000) + 1;
  for (let i = 0; i < count; i += 1) {
    const drift = Math.sin(i / 17) * 0.6 + Math.cos(i / 5) * 0.25;
    const open = price;
    price = Math.max(1, price + drift);
    const close = price;
    bars.push({
      t: contextStart + i * 60_000,
      o: Number(open.toFixed(2)), h: Number((Math.max(open, close) + 0.35).toFixed(2)),
      l: Number((Math.min(open, close) - 0.35).toFixed(2)), c: Number(close.toFixed(2)), v: 0,
    });
  }
  return { bars, cursor: 0, start };
})();

// The same fixed UTC−5 buckets and main-chart minute choices as the real app.
const REPLAY_MINUTE_MS = 60_000;
const REPLAY_OFFSET_MS = 5 * 3600_000;
const REPLAY_MAX_MINUTES = 24 * 60;
const REPLAY_SEED_BARS = 6;
const REPLAY_CONTEXT_MAX_BARS = 5_000;
const REPLAY_SUPPORTED_MINUTES = [1, 2, 3, 5, 10, 15, 30, 45, 60, 120, 180, 240, 300, REPLAY_MAX_MINUTES];
const replayMinutes = (value) => {
  const n = Number(value);
  return REPLAY_SUPPORTED_MINUTES.includes(n) ? n : 1;
};
const replayBucketStart = (t, minutes) => {
  const span = replayMinutes(minutes) * REPLAY_MINUTE_MS;
  return Math.floor((t - REPLAY_OFFSET_MS) / span) * span + REPLAY_OFFSET_MS;
};
const replayBucketEnd = (t, minutes) => replayBucketStart(t, minutes) + replayMinutes(minutes) * REPLAY_MINUTE_MS;
const replayLookbackStart = (start, months) => {
  const count = Math.min(12, Math.max(1, Math.round(Number(months) || 3)));
  return start - count * 30 * 24 * 3600_000;
};
function aggregateReplayContext(from, until, minutes) {
  const span = replayMinutes(minutes) * REPLAY_MINUTE_MS;
  const out = [];
  for (const bar of HISTORY.bars) {
    if (bar.t < from || bar.t >= until) continue;
    const t = replayBucketStart(bar.t, minutes);
    const prev = out.at(-1);
    if (!prev || prev.t !== t) out.push({ t, o: bar.o, h: bar.h, l: bar.l, c: bar.c, v: bar.v });
    else {
      prev.h = Math.max(prev.h, bar.h);
      prev.l = Math.min(prev.l, bar.l);
      prev.c = bar.c;
      prev.v += bar.v;
    }
  }
  return out.slice(-REPLAY_CONTEXT_MAX_BARS);
}

const paneSymbols = ['XAUUSD', 'EURUSD', 'GBPUSD', 'BTCUSD'];
const paneIntervals = ['5', '15', '1H', '4H'];

// A sample of every family the real catalog serves (~100 markets on the phone),
// so the preview shows the grouped pickers the merged list needs: metals,
// indices, forex, energy, crypto — in the order `TRACKED_PAIRS` is written.
const PAIRS = [
  { pair: 'Gold / USD', symbol: 'XAUUSD', fixed: 2, price: 4152.4, change: 0.42, step: 0.1, rangePct: 0.4, kind: 'metal' },
  { pair: 'Silver / USD', symbol: 'XAGUSD', fixed: 3, price: 51.28, change: 0.86, step: 0.001, rangePct: 0.5, kind: 'metal' },
  { pair: 'Platinum / USD', symbol: 'XPTUSD', fixed: 2, price: 1631.4, change: -0.31, step: 0.01, rangePct: 0.5, kind: 'metal' },
  { pair: 'NASDAQ / USD', symbol: 'NAS100USD', fixed: 2, price: 25318.5, change: 0.54, step: 0.01, rangePct: 0.4, kind: 'index' },
  { pair: 'S&P 500 / USD', symbol: 'SPX500USD', fixed: 2, price: 6812.4, change: 0.19, step: 0.01, rangePct: 0.3, kind: 'index' },
  { pair: 'DAX / EUR', symbol: 'DE30EUR', fixed: 1, price: 23527.1, change: -0.42, step: 0.1, rangePct: 0.3, kind: 'index' },
  { pair: 'EUR / USD', symbol: 'EURUSD', fixed: 5, price: 1.0842, change: -0.11, step: 0.00001, rangePct: 0.3, kind: 'fx' },
  { pair: 'GBP / USD', symbol: 'GBPUSD', fixed: 5, price: 1.2681, change: 0.07, step: 0.00001, rangePct: 0.3, kind: 'fx' },
  { pair: 'USD / SEK', symbol: 'USDSEK', fixed: 5, price: 9.4312, change: 0.22, step: 0.00001, rangePct: 0.3, kind: 'fx' },
  { pair: 'USD / ZAR', symbol: 'USDZAR', fixed: 5, price: 17.284, change: -0.64, step: 0.00001, rangePct: 0.3, kind: 'fx' },
  { pair: 'Brent crude / USD', symbol: 'UKOIL', fixed: 2, price: 62.18, change: 1.04, step: 0.01, rangePct: 0.6, kind: 'energy' },
  { pair: 'Natural gas / USD', symbol: 'NG1!', fixed: 3, price: 4.212, change: -2.31, step: 0.001, rangePct: 0.8, kind: 'energy' },
  { pair: 'Bitcoin / USD', symbol: 'BTCUSD', fixed: 1, price: 68420, change: 1.35, step: 1, rangePct: 1.2, kind: 'crypto' },
  { pair: 'Ethereum / USD', symbol: 'ETHUSD', fixed: 2, price: 3284.1, change: 0.92, step: 0.01, rangePct: 1.2, kind: 'crypto' },
];

// A deterministic walk, so the same shape greets every reload.
function candles(count, intervalValue, base) {
  const interval = INTERVALS.find((entry) => entry.value === intervalValue) || INTERVALS[2];
  // Anchor the newest bar to the open of the current one. A frozen history dates
  // every bar in the past — and a chart whose newest bar is expired draws no live
  // countdown anywhere in the preview. The walk itself stays deterministic.
  const now = Date.now() - (Date.now() % interval.ms);
  let seed = 7, price = base;
  const random = () => ((seed = (seed * 1103515245 + 12345) % 2147483648) / 2147483648);
  const out = [];
  for (let index = count - 1; index >= 0; index -= 1) {
    const open = price;
    const drift = (random() - 0.48) * base * 0.004;
    const close = open + drift;
    const high = Math.max(open, close) + random() * base * 0.002;
    const low = Math.min(open, close) - random() * base * 0.002;
    out.push({ t: now - index * interval.ms, o: open, h: high, l: low, c: close, v: Math.round(random() * 900) + 100 });
    price = close;
  }
  return out;
}

// Anchored to the newest bar rather than a fixed date: the candles are anchored
// to "now", so a frozen drawing date would leave the tools off-screen on every
// day but one — and the preview is how the capture's tool pass is eyeballed.
const HOUR = 3_600_000;
function sampleDrawings(newest) {
  const price = newest.c;
  return [
    { id: 'preview-trend', tool: 'trend', color: '#f0b90b', width: 1.6, dash: null,
      t1: newest.t - 10 * HOUR, p1: price + 6, t2: newest.t - 3 * HOUR, p2: price + 16 },
    { id: 'preview-position', tool: 'long', color: '#4aa3ff', width: 1.6, dash: null,
      t1: newest.t - 8 * HOUR, p1: price + 2, p2: price + 14, stopPrice: price - 6,
      t2: newest.t - 2 * HOUR },
    // A box and a vertical level, because their tap menus are the alert entry points.
    { id: 'preview-box', tool: 'rect', color: '#f0b90b', width: 1.6,
      t1: newest.t - 6 * HOUR, t2: newest.t - 4 * HOUR, p1: price + 18, p2: price + 4,
      fillColor: '#f0b90b', fillOpacity: 0.16 },
    { id: 'preview-vline', tool: 'v', color: '#e0a63a', width: 1.6,
      t1: newest.t - 5 * HOUR, t2: newest.t - 5 * HOUR, p1: price, p2: price,
      note: 'London open' },
  ];
}
// Writes land here; `null` means "nobody has saved yet, show the sample again".
let DRAWINGS = null;
const drawingsFor = (interval, symbol = paneSymbols[0]) => DRAWINGS ?? sampleDrawings(candles(300, interval, PAIRS.find(pair => pair.symbol === symbol)?.price || 4152).at(-1));

const ALERTS = [{
  id: 'preview-alert', pair: 'Gold / USD', symbol: 'XAUUSD', targetInput: '4180', target: 4180,
  direction: 'above', state: 'up', note: 'Preview level', channel: 'Phone', enabled: true,
  currentPrice: 4152.4, phase: 'zone', createdAt: Date.now(),
}];

const FEATURES = [
  { id: 'markets', title: 'Markets', rune: '𐰃', screen: 'MarketsScreen',
    summary: 'Live quotes, the shared candle chart and chart appearance.',
    capabilities: [{ title: 'Chart', operations: [
      { id: 'chart', title: 'Shared candle chart', method: 'GET', path: '/api/markets/chart', kind: 'read', note: 'Sample data in this preview.' },
      { id: 'pairs', title: 'Watchlist', method: 'GET', path: '/api/markets/pairs', kind: 'read' },
    ] }, { title: 'Split view', operations: [
      { id: 'panes', title: 'Charts on screen', method: 'GET', path: '/api/markets/panes', kind: 'read' },
      { id: 'setPaneLayout', title: 'Choose a chart layout', method: 'POST', path: '/api/markets/panes/layout', kind: 'action' },
      { id: 'openPane', title: 'Point one pane at an instrument', method: 'POST', path: '/api/markets/panes/open', kind: 'action' },
    ] }] },
  { id: 'alerts', title: 'Alerts', rune: '𐰔', summary: 'Price levels armed on the phone.',
    capabilities: [{ title: 'Alerts', operations: [
      { id: 'alerts', title: 'List alerts', method: 'GET', path: '/api/alerts', kind: 'read' },
    ] }] },
  { id: 'feedback', title: 'Feedback', rune: '𐰰', screen: 'FeedbackScreen',
    summary: 'Report a bug (with a screenshot) or ask for a new feature — straight to the team.',
    capabilities: [{ title: 'Feedback', operations: [
      { id: 'send', title: 'File a bug report or a feature request', method: 'POST', path: '/api/feedback', kind: 'action', note: 'In this preview the report is accepted and dropped.' },
    ] }] },
];

// Expose every real Bento destination in the local preview, not only Markets.
// These are preview fixtures only; the shipped document still obeys /api/features.
for (const [id, title] of Object.entries({
  journal: 'Journal', analysis: 'Analysis', checklist: 'Checklist', sessions: 'Sessions',
  news: 'News', indicators: 'Indicators', ai: 'AI console', settings: 'Settings',
  inbox: 'Inbox', remote: 'Desktop mode',
})) FEATURES.push({ id, title, capabilities: [] });

const PREVIEW_CHECKLIST = {
  pair: 'Gold / USD', setupLabel: 'BOS retest', timeframe: '5M',
  groups: [
    { id: 'market', title: 'Market', items: [{ id: 'trend', label: 'Higher-timeframe trend agrees', checked: true }, { id: 'news', label: 'No high-impact news soon', checked: false }, { id: 'session', label: 'Active session', checked: true }] },
    { id: 'setup', title: 'Setup', items: [{ id: 'structure', label: 'Break of structure confirmed', checked: true }, { id: 'retest', label: 'Price retesting the order block', checked: false }] },
    { id: 'risk', title: 'Risk', items: [{ id: 'stop', label: 'Stop-loss placed', checked: true }, { id: 'ratio', label: 'Reward-to-risk at least 1:2', checked: false }] },
  ],
};
function checklistPayload() {
  for (const group of PREVIEW_CHECKLIST.groups) { group.total = group.items.length; group.done = group.items.filter((item) => item.checked).length; }
  const total = PREVIEW_CHECKLIST.groups.reduce((n, g) => n + g.total, 0);
  const done = PREVIEW_CHECKLIST.groups.reduce((n, g) => n + g.done, 0);
  return { ...PREVIEW_CHECKLIST, total, done, ready: done === total };
}

const MARKET = {
  pairs: { pairs: PAIRS },
  chart: (interval = paneIntervals[0], symbol = paneSymbols[0]) => ({
    symbol, interval, status: 'Preview · sample bars', loading: false, failed: false,
    requestedBars: 300, intervalMs: INTERVALS.find((entry) => entry.value === interval)?.barMs || 0,
    intervals: INTERVALS.map(({ value, label, barMs }) => ({ value, label, barMs })),
    candles: candles(300, interval, PAIRS.find(pair => pair.symbol === symbol)?.price || 4152), drawings: drawingsFor(interval, symbol),
    candleColors: { bull: '#0ab312', bear: '#e34f57' },
  }),
  skins: {
    active: 'night', background: 'default', style: { background: '#0d0f12' },
    skins: [{ id: 'night', background: '#0d0f12' }, { id: 'steel', background: '#dce1e6' }],
    backgrounds: [{ id: 'default', label: 'Skin default', color: '' }, { id: 'navy', label: 'Navy', color: '#10243a' }],
  },
  'candle-themes': {
    bull: '#0ab312', bear: '#e34f57',
    themes: [{ id: 'classic', label: 'Green / Red' }],
    appearance: { bodyUp: '#0ab312', bodyDown: '#e34f57', borderUp: '#0a8f12', borderDown: '#b93b44',
      wickUp: '#0a8f12', wickDown: '#b93b44', showBody: true, showBorder: true, showWick: true, previousClose: false },
  },
  drawings: { drawings: drawingsFor('5') },
  quotes: { quotes: PAIRS.map(({ symbol, price, change }) => ({ symbol, price, change, display: String(price) })) },
};

function panesPayload() {
  const shape = PANE_SHAPES[paneLayout] || PANE_SHAPES.single;
  return {
    layout: paneLayout,
    label: shape.label,
    count: shape.count,
    rows: shape.rows,
    columns: shape.columns,
    layouts: Object.entries(PANE_SHAPES).map(([id, item]) => ({
      id, label: item.label, count: item.count, rows: item.rows, columns: item.columns, active: id === paneLayout,
    })),
    panes: Array.from({ length: shape.count }, (_, index) => {
      const interval = paneIntervals[index % paneIntervals.length];
      const quote = PAIRS[index % PAIRS.length];
      return {
        index,
        symbol: paneSymbols[index % paneSymbols.length],
        interval,
        status: 'Preview · sample bars',
        loading: false,
        failed: false,
        candles: candles(200, interval, quote.price),
      };
    }),
  };
}

// ---------------------------------------------------------------------- routes

let PREVIEW_ACTIVE_PROVIDER = 'demo';
const PREVIEW_PROVIDERS = [
  { id: 'demo', name: 'Demo channel', keyless: true, defaultModel: 'dossier-demo', hint: 'offline · no key required', keys: [] },
  { id: 'mistral', name: 'Mistral AI', defaultModel: 'mistral-large-latest', baseUrl: 'https://api.mistral.ai/v1', hint: 'api.mistral.ai', keys: [] },
  { id: 'openai', name: 'OpenAI', defaultModel: 'gpt-4o-mini', baseUrl: 'https://api.openai.com/v1', hint: 'api.openai.com', keys: [] },
  { id: 'anthropic', name: 'Anthropic', defaultModel: 'claude-sonnet-4-5', baseUrl: 'https://api.anthropic.com', hint: 'api.anthropic.com', keys: [] },
  { id: 'groq', name: 'Groq', defaultModel: 'llama-3.3-70b-versatile', baseUrl: 'https://api.groq.com/openai/v1', hint: 'api.groq.com · fast LPU inference', freeModel: 'llama-3.3-70b-versatile', freeLabel: 'Choose free-tier model', freeNote: 'Groq offers a developer free tier with rate limits; verify your console quota.', keys: [] },
  { id: 'gemini', name: 'Google Gemini', defaultModel: 'gemini-2.5-flash', baseUrl: 'https://generativelanguage.googleapis.com/v1beta/openai', hint: 'generativelanguage.googleapis.com', freeModel: 'gemini-2.5-flash', freeLabel: 'Choose free-tier model', freeNote: 'Gemini 2.5 Flash has a free tier in Google AI Studio in eligible regions; check current limits.', keys: [] },
  { id: 'openrouter', name: 'OpenRouter', defaultModel: 'openrouter/free', baseUrl: 'https://openrouter.ai/api/v1', hint: 'openrouter.ai · multi-model router', freeModel: 'openrouter/free', freeLabel: 'Use free model router', freeNote: 'Routes across free models available on OpenRouter.', keys: [] },
  { id: 'deepseek', name: 'DeepSeek', defaultModel: 'deepseek-chat', baseUrl: 'https://api.deepseek.com/v1', hint: 'api.deepseek.com', keys: [] },
  { id: 'xai', name: 'xAI Grok', defaultModel: 'grok-3-mini', baseUrl: 'https://api.x.ai/v1', hint: 'api.x.ai', keys: [] },
  { id: 'custom', name: 'Custom API endpoint', defaultModel: 'gpt-4o-mini', baseUrl: '', requiresBaseUrl: true, hint: 'Any OpenAI-compatible HTTPS endpoint', keys: [] },
];

/** The six built-in skills, mirroring the phone's AiCore, for the AI console. */
const AI_SKILLS = [
  { id: 'daily-brief', name: 'Daily Brief', tagline: "Today's calendar — AI brief", rune: '𐱅', builtin: true },
  { id: 'global-macro', name: 'Global Macro', tagline: 'World news — pair impact', rune: '𐰇', builtin: true },
  { id: 'market-analyst', name: 'Market Analyst', tagline: 'Structure, momentum & setups', rune: '𐰴', builtin: true },
  { id: 'alert-architect', name: 'Alert Architect', tagline: 'Design precise alert levels', rune: '𐰇', builtin: true },
  { id: 'journal-coach', name: 'Journal Coach', tagline: 'Discipline & performance review', rune: '𐱅', builtin: true },
  { id: 'order-blocks', name: 'Order Blocks', tagline: 'Smart Money · structure analyst', rune: '𐰚', builtin: true },
];
const AI_THREADS = {};

const SESSIONS = [
  { id: 'syd', city: 'Sydney', tone: 'muted', open: false, start: 480, end: 1020, hint: 'Opens in 6h', minutes: 360, segments: [] },
  { id: 'tyo', city: 'Tokyo', tone: 'red', open: false, start: 540, end: 1080, hint: 'Opens in 7h', minutes: 420, segments: [] },
  { id: 'ldn', city: 'London', tone: 'up', open: true, start: 480, end: 1020, hint: 'Closes in 3h', minutes: 180, segments: [] },
  { id: 'nyc', city: 'New York', tone: 'bone', open: true, start: 480, end: 1020, hint: 'Closes in 3h', minutes: 180, segments: [] },
];

const STRATEGIES = ['BOS retest 15m', 'Breakout', 'Range', 'Liquidity sweep'];

function api(pathname, method, body, url) {
  if (pathname === '/api/status') {
    return { paired: true, running: true, hostname: 'yildirim', url: `http://preview:${port}`, port, requestsServed: 1248, clients: 1, device: { name: 'Browser preview' }, devices: 1, maxDevices: 24 };
  }
  if (pathname === '/api/features') return { features: FEATURES };
  // The phone-wide axis lives in SettingsStore.kt; the remote document also has
  // a browser-local switch (js/ui-style.js) so one browser can differ from the
  // handset itself. Both are Classic/Bento, and both keep their own themes.
  if (pathname === '/api/settings') {
    if (method === 'PUT' && typeof body?.uiStyle === 'string') {
      const wanted = body.uiStyle.toUpperCase();
      if (wanted === 'CLASSIC' || wanted === 'BENTO') uiStyle = wanted;
    }
    return { uiStyle, themeMode: 'NIGHT', themeBackground: '#0A0A0A', themeFilled: '#FFFFFF', themes: ['NIGHT', 'DAY', 'DAWN', 'NAVY', 'CUSTOM'].map((name) => ({ id: name, label: name.charAt(0) + name.slice(1).toLowerCase() })), skins: [], pairs: PAIRS.map((pair) => pair.pair), providers: {}, hiddenPairs: [], drawingKeys: [] };
  }
  // Send to journal reads both of these: the session stamp it fills in, and the
  // strategy list its picker offers.
  if (pathname === '/api/sessions') {
    return {
      zone: 'UTC', utcOffset: 'UTC+0', clock: '14:00', date: 'Monday, 15 January',
      note: 'Hours move by 1h when daylight saving changes in each city.',
      now: 'London + New York', overlap: { label: 'London / New York', active: true, times: '13:00 – 17:00', segments: [] },
      sessions: SESSIONS.map((entry) => ({ ...entry, opensAt: `${String(Math.floor(entry.start / 60)).padStart(2, '0')}:00`, closesAt: `${String(Math.floor(entry.end / 60)).padStart(2, '0')}:00` })),
    };
  }
  // Saving and deleting a dossier, so the journal's confirm flow can be driven
  // in this preview exactly as it runs against the phone.
  if (pathname === '/api/feedback' && method === 'POST') {
    return { ok: true, id: 1, received: { kind: body?.kind, hasImage: typeof body?.imageDataUrl === 'string' && body.imageDataUrl.length > 0 } };
  }
  if (pathname === '/api/journal/export') {
    const raw = url?.searchParams?.get('journal');
    const effective = raw == null || raw === 'all' || raw === '' ? null : raw;
    const rows = JOURNAL_TRADES.filter((trade) => effective == null || (trade.journal || 'live') === effective);
    return {
      version: 2, exportedAt: new Date().toISOString(),
      strategies: STRATEGIES,
      journals: effective == null ? JOURNAL_FOLDERS : JOURNAL_FOLDERS.filter((folder) => folder.id === effective),
      trades: rows,
    };
  }
  if (pathname === '/api/journal/folders' && method === 'GET') {
    return { count: JOURNAL_FOLDERS.length, folders: JOURNAL_FOLDERS };
  }
  if (pathname === '/api/journal/folders' && method === 'POST') {
    const name = String(body?.name || '').trim().slice(0, 60);
    if (!name) return { error: "'name' is required" };
    const created = { id: `custom-${JOURNAL_FOLDERS.length}-${Date.now()}`, name, createdAt: Date.now(), builtin: false };
    JOURNAL_FOLDERS.push(created);
    return { ...created, saved: true };
  }
  if (pathname.startsWith('/api/journal/folders/') && method === 'DELETE') {
    const id = decodeURIComponent(pathname.slice('/api/journal/folders/'.length));
    const index = JOURNAL_FOLDERS.findIndex((folder) => folder.id === id);
    if (index < 0) return { error: `No journal with id '${id}'` };
    if (JOURNAL_FOLDERS[index].builtin) return { error: 'Built-in journals cannot be deleted' };
    let moved = 0;
    for (const trade of JOURNAL_TRADES) { if ((trade.journal || 'live') === id) { trade.journal = 'live'; moved += 1; } }
    JOURNAL_FOLDERS.splice(index, 1);
    return { deleted: true, id, moved };
  }
  if (pathname === '/api/journal/trades' && method === 'POST') {
    const saved = { id: `preview-trade-${JOURNAL_TRADES.length + 1}`, ...body };
    if (!saved.journal) saved.journal = 'live';
    JOURNAL_TRADES.unshift(saved);
    return { saved: true, trade: saved };
  }
  if (pathname.startsWith('/api/journal/trades/') && method === 'PUT') {
    const id = decodeURIComponent(pathname.slice('/api/journal/trades/'.length));
    const trade = JOURNAL_TRADES.find((entry) => entry.id === id);
    if (!trade) return { error: 'No such preview trade' };
    Object.assign(trade, body, { id });
    return { saved: true, trade };
  }
  if (pathname.startsWith('/api/journal/trades/') && method === 'DELETE') {
    const id = decodeURIComponent(pathname.slice('/api/journal/trades/'.length));
    const index = JOURNAL_TRADES.findIndex((trade) => trade.id === id);
    if (index >= 0) JOURNAL_TRADES.splice(index, 1);
    return { deleted: index >= 0, id };
  }
  if (pathname === '/api/journal/trades') {
    const journal = url?.searchParams?.get('journal') ?? null;
    const pair = url?.searchParams?.get('pair') ?? null;
    const rows = JOURNAL_TRADES.filter((trade) =>
      (journal == null || journal === 'all' || (trade.journal || 'live') === journal) &&
      (pair == null || trade.pair === pair));
    return { count: rows.length, trades: rows };
  }
  if (pathname === '/api/journal/pairs') return { pairs: PAIRS.map((pair) => pair.pair) };
  if (pathname === '/api/journal/stats') {
    // The analysis page wants the full stats shape; the journal header wants
    // count/wins/net. Honors journal=live (default), journal=backtest and
    // journal=all — the same filter the phone applies before analyzeJournal().
    const rawJournal = url?.searchParams?.get('journal');
    const effective = rawJournal == null ? 'live' : (rawJournal === 'all' || rawJournal === '' ? null : rawJournal);
    const rows = JOURNAL_TRADES.filter((trade) => effective == null || (trade.journal || 'live') === effective);
    const pnlOf = (trade) => Number.parseFloat(String(trade.pnlValue ?? trade.pnl)) || 0;
    const wins = rows.filter((trade) => pnlOf(trade) > 0).length;
    const losses = rows.length - wins;
    const grossProfit = rows.filter((t) => pnlOf(t) > 0).reduce((sum, t) => sum + pnlOf(t), 0);
    const grossLoss = Math.abs(rows.filter((t) => pnlOf(t) < 0).reduce((sum, t) => sum + pnlOf(t), 0));
    // One entry per journal date — what the Analyze calendar's day cells read.
    const byDate = new Map();
    for (const trade of rows) {
      const date = String(trade.journalDate || '').slice(0, 10);
      if (!date) continue;
      const entry = byDate.get(date) || { date, pnl: 0, count: 0, wins: 0, losses: 0 };
      entry.pnl += pnlOf(trade);
      entry.count += 1;
      if (pnlOf(trade) > 0) entry.wins += 1; else if (pnlOf(trade) < 0) entry.losses += 1;
      byDate.set(date, entry);
    }
    const daily = [...byDate.values()].sort((a, b) => a.date.localeCompare(b.date));
    return {
      journal: effective ?? 'all', totalTrades: rows.length, days: null,
      trades: rows.length, wins, losses, breakeven: 0,
      net: rows.reduce((sum, trade) => sum + pnlOf(trade), 0),
      winRate: rows.length ? (wins / rows.length) * 100 : null,
      profitFactor: grossLoss > 0 ? grossProfit / grossLoss : null,
      grossProfit, grossLoss,
      avgR: null, expectancy: null, averageWin: wins ? grossProfit / wins : null, averageLoss: losses ? -grossLoss / losses : null,
      maxDrawdown: 0, bestWinStreak: 0, worstLossStreak: 0, currentStreak: '—',
      equity: [], daily,
      weekdayBuckets: [], sessionBuckets: [], strategyBuckets: [], pairBuckets: [],
      histogram: [], outcomeStreaks: [], best: null, worst: null,
      byStrategy: [], bySession: [],
    };
  }
  if (pathname === '/api/journal/strategies') {
    return { count: STRATEGIES.length, strategies: STRATEGIES.map((name, index) => ({ id: `preview-${index}`, name, description: '', entryRules: '', exitRules: '' })) };
  }
  // The journal's automatic "also capture" asks the phone for another timeframe.
  if (pathname === '/api/markets/candles' && method === 'GET') {
    const wanted = url?.searchParams?.get('symbol') || 'XAUUSD';
    const interval = url?.searchParams?.get('interval') || '5';
    const limit = Math.min(1_000, Math.max(50, Number(url?.searchParams?.get('limit')) || 300));
    const pair = PAIRS.find((entry) => entry.symbol === wanted) || PAIRS[0];
    const meta = INTERVALS.find((entry) => entry.value === interval);
    if (!meta) return { error: `Unknown interval '${interval}'` };
    return {
      symbol: pair.symbol, pair: pair.pair, interval, timeframe: meta.label,
      candles: candles(limit, interval, pair.price),
    };
  }
  if (pathname === '/api/markets/pairs') return MARKET.pairs;
  if (pathname === '/api/markets/skins') return MARKET.skins;
  if (pathname === '/api/markets/candle-themes') return MARKET['candle-themes'];
  if (pathname === '/api/markets/quotes') return MARKET.quotes;
  if (pathname === '/api/markets/drawings' && method === 'GET') return MARKET.drawings;
  if (pathname === '/api/markets/panes') return panesPayload();
  if (pathname === '/api/markets/panes/layout') {
    const requested = typeof body?.layout === 'string' ? body.layout : '';
    paneLayout = Object.prototype.hasOwnProperty.call(PANE_SHAPES, requested) ? requested : 'single';
    return panesPayload();
  }
  if (pathname === '/api/markets/panes/open') {
    const shape = PANE_SHAPES[paneLayout] || PANE_SHAPES.single;
    const index = Number(body?.index ?? 0);
    if (!Number.isInteger(index) || index < 0 || index >= shape.count) return undefined;
    if (typeof body?.symbol === 'string' && body.symbol) paneSymbols[index] = body.symbol;
    if (typeof body?.interval === 'string' && body.interval) paneIntervals[index] = body.interval;
    const pane = panesPayload().panes[index];
    return { index, symbol: pane.symbol, interval: pane.interval, chart: pane };
  }
  // ---- historical replay, so the over-chart panel can be exercised here.
  if (pathname === '/api/markets/history' && method === 'GET') {
    return { symbol: 'XAUUSD', available: true, differentFeed: false, first: HISTORY.bars[0].t, last: HISTORY.bars.at(-1).t };
  }
  if (pathname === '/api/markets/history/progress') {
    return { active: false, message: null };
  }
  if (pathname === '/api/markets/history' && method === 'POST') {
    const action = body?.action;
    if (action === 'periods') return { periods: [] };
    if (action === 'download') return { ok: true, period: body.period, imported: 0, missing: [] };
    const minutes = replayMinutes(body?.timeframeMinutes);
    const months = body?.lookbackMonths || 3;
    if (action === 'open') {
      const wanted = Date.parse(`${body?.date || '2024-01-02'}T${body?.time || '00:00'}:00-05:00`);
      const from = Math.max(0, HISTORY.bars.findIndex((bar) => bar.t >= wanted));
      const startMs = HISTORY.bars[from]?.t || HISTORY.start;
      const until = replayBucketStart(startMs, minutes);
      const context = aggregateReplayContext(replayLookbackStart(startMs, months), until, minutes);
      const endExclusive = Number(body?.endExclusive) || Infinity;
      const candles = HISTORY.bars.slice(from, from + REPLAY_SEED_BARS).filter((bar) => bar.t < endExclusive);
      if (!candles.length) return { found: false, gap: false, candles: [], context: [] };
      HISTORY.cursor = from + candles.length - 1;
      return {
        found: true, gap: false, symbol: 'XAUUSD',
        end: HISTORY.bars.at(-1).t, start: startMs,
        context, contextStart: context[0]?.t || startMs,
        candles,
      };
    }
    if (action === 'context') {
      const before = Number(body?.before) || HISTORY.start;
      const until = replayBucketStart(before, minutes);
      const context = aggregateReplayContext(replayLookbackStart(before, months), until, minutes);
      return { context, contextStart: context[0]?.t || before };
    }
    if (action === 'next') {
      const after = Number(body?.after);
      const first = HISTORY.bars.findIndex((bar) => bar.t > after);
      const endExclusive = Number(body?.endExclusive) || Infinity;
      if (first < 0 || HISTORY.bars[first].t >= endExclusive) return { found: false, gap: false, candles: [] };
      const until = Math.min(replayBucketEnd(HISTORY.bars[first].t, minutes), endExclusive);
      const chunk = [];
      for (let i = first; i < HISTORY.bars.length && chunk.length < minutes; i += 1) {
        if (HISTORY.bars[i].t >= until) break;
        chunk.push(HISTORY.bars[i]);
      }
      const gap = chunk[0].t - after > REPLAY_MINUTE_MS ||
        chunk.some((bar, i) => i > 0 && bar.t - chunk[i - 1].t > REPLAY_MINUTE_MS);
      const withhold = gap && body?.positionOpen && !body?.allowGap;
      HISTORY.cursor = first + chunk.length - 1;
      return {
        found: true, gap: Boolean(withhold), symbol: 'XAUUSD',
        end: HISTORY.bars.at(-1).t, candles: withhold ? [] : chunk,
      };
    }
  }
  if (pathname === '/api/markets/chart/open') {
    if (body?.symbol) paneSymbols[0] = body.symbol;
    if (body?.interval) paneIntervals[0] = body.interval;
    return MARKET.chart();
  }
  if (pathname === '/api/markets/chart') return MARKET.chart(body?.interval);
  if (pathname === '/api/markets/refresh') return { message: 'Preview snapshot', count: PAIRS.length, quotes: MARKET.quotes.quotes };
  if (pathname === '/api/markets/drawings' && method === 'PUT') {
    // The preview stands in for the phone: keep writes, so the dashboard's
    // persist → refetch round trip sees what a real phone would return.
    const next = Array.isArray(body?.drawings)
      ? body.drawings.filter((d) => d && typeof d.id === 'string' && typeof d.tool === 'string').slice(0, 400)
      : [];
    DRAWINGS = next;
    return { saved: true, count: next.length };
  }
  if (pathname === '/api/markets/skin' || pathname === '/api/markets/background' || pathname === '/api/markets/candles'
    || pathname === '/api/markets/hidden' || pathname === '/api/markets/drawings') {
    return { saved: true, ...MARKET.skins };
  }
  if (pathname === '/api/alerts' && method === 'POST') {
    ALERTS.push({
      id: `preview-alert-${ALERTS.length}`, pair: body?.pair || 'Gold / USD', symbol: 'XAUUSD',
      kind: body?.kind === 'time' ? 'time' : 'price',
      triggerTime: Number(body?.triggerTime) || 0,
      targetInput: body?.targetInput || body?.target || '4180',
      target: Number(body?.target) || 4180, direction: 'above', state: 'up',
      note: body?.note || '', channel: body?.channel || 'Phone', enabled: true,
      currentPrice: 4152.4, phase: 'zone', createdAt: Date.now(),
    });
    return { saved: true };
  }
  if (pathname === '/api/alerts') return { alerts: ALERTS, channels: ['Phone'], pairs: PAIRS.map((pair) => pair.pair) };
  if (pathname === '/api/alerts/engine') return { total: 1, enabled: 1, feed: 'preview', quotes: PAIRS.length };
  // Two attached studies, so the collapsed-by-default indicator list is visible.
  if (pathname === '/api/indicators/chart' && method === 'GET') {
    // Hidden overlays are per chart, exactly like the phone stores them.
    const scope = `${url.searchParams.get('symbol') || 'XAUUSD'}|${url.searchParams.get('interval') || '5'}`;
    return {
      symbol: url.searchParams.get('symbol') || 'XAUUSD',
      interval: url.searchParams.get('interval') || '5',
      attached: [
        { id: 'preview-ema', name: 'EMA 21 / 55', title: 'EMA 21 / 55', visible: true, settings: {} },
        { id: 'preview-rsi', name: 'RSI 14', title: 'RSI 14', visible: true, settings: {} },
      ],
      hidden: HIDDEN_INDICATORS.get(scope) || [],
    };
  }
  if (pathname.startsWith('/api/indicators/chart/') && pathname.endsWith('/hidden')) {
    const id = decodeURIComponent(pathname.slice('/api/indicators/chart/'.length, -'/hidden'.length));
    const scope = `${body?.symbol || 'XAUUSD'}|${body?.interval || '5'}`;
    const current = new Set(HIDDEN_INDICATORS.get(scope) || []);
    if (body?.hidden) current.add(id); else current.delete(id);
    HIDDEN_INDICATORS.set(scope, [...current]);
    return { id, hidden: Boolean(body?.hidden), hiddenIds: [...current] };
  }
  if (pathname === '/api/indicators/run') return { result: { overlay: true, boxes: [], plots: [], hlines: [], lines: [], labels: [], bgcolors: [] } };
  // The AI console — the same shapes the phone routes send, backed by one
  // in-memory store so the preview exercises the full console, not just the hero.
  if (pathname === '/api/ai/skills' && method === 'GET') {
    return { builtIn: AI_SKILLS.filter((skill) => skill.builtin).length, skills: AI_SKILLS };
  }
  if (pathname === '/api/ai/skills' && method === 'POST') {
    const id = `custom-${AI_SKILLS.length + 1}`;
    AI_SKILLS.push({ id, name: body?.name || 'Custom skill', tagline: body?.tagline || '', rune: body?.rune || '𐰀', builtin: false });
    return { ok: true, id };
  }
  if (pathname.startsWith('/api/ai/skills/') && method === 'DELETE') {
    const id = decodeURIComponent(pathname.slice('/api/ai/skills/'.length));
    const index = AI_SKILLS.findIndex((skill) => skill.id === id && !skill.builtin);
    if (index >= 0) AI_SKILLS.splice(index, 1);
    AI_THREADS[id] = [];
    return { ok: true };
  }
  if (pathname === '/api/ai/providers' && method === 'GET') {
    return { active: PREVIEW_ACTIVE_PROVIDER, providers: PREVIEW_PROVIDERS.map((p) => ({ ...p, active: p.id === PREVIEW_ACTIVE_PROVIDER })) };
  }
  if (pathname === '/api/ai/providers' && method === 'POST') {
    const target = PREVIEW_PROVIDERS.find((p) => p.id === body?.id);
    if (target && body?.apiKey && body.apiKey !== 'clear') {
      const id = body.keyId || `${target.id}-${(target.keys || []).length + 1}`;
      const name = body.name || (target.keys?.length ? `${target.name} ${target.keys.length + 1}` : target.name);
      const mask = `••••${String(body.apiKey).slice(-4)}`;
      const entry = { id, name, hasKey: true, apiKey: mask, keyMask: mask, model: body.model || target.defaultModel, baseUrl: body.baseUrl || target.baseUrl, active: Boolean(body.makeActive) };
      target.keys = [...(target.keys || []).filter((k) => k.id !== id), entry];
      target.hasKey = true;
      target.saved = true;
      target.model = entry.model;
      if (body.makeActive) PREVIEW_ACTIVE_PROVIDER = target.id;
    } else if (target && body?.makeActive) {
      PREVIEW_ACTIVE_PROVIDER = target.id;
    }
    return { ok: true };
  }
  if (pathname.startsWith('/api/ai/providers/')) {
    return { ok: true };
  }
  if (pathname.startsWith('/api/ai/threads/') && method === 'GET') {
    const id = decodeURIComponent(pathname.slice('/api/ai/threads/'.length));
    return { messages: AI_THREADS[id] || [] };
  }
  if (pathname.startsWith('/api/ai/threads/') && method === 'DELETE') {
    const id = decodeURIComponent(pathname.slice('/api/ai/threads/'.length));
    AI_THREADS[id] = [];
    return { ok: true, cleared: 0 };
  }
  if (pathname === '/api/ai/messages' && method === 'DELETE') {
    for (const key of Object.keys(AI_THREADS)) AI_THREADS[key] = [];
    return { ok: true, cleared: 0 };
  }
  if (pathname === '/api/ai/export' && method === 'GET') {
    return { exportedAt: new Date().toISOString(), threads: AI_THREADS };
  }
  // The inbox view renders an honest empty state; the phone fills it in.
  if (pathname === '/api/inbox' && method === 'GET') {
    return { enabled: true, unread: 0, items: [] };
  }
  if (pathname === '/api/inbox/read' && method === 'POST') {
    return { enabled: true, unread: 0, items: [] };
  }
  if (pathname === '/api/inbox' && method === 'DELETE') {
    return { enabled: true, unread: 0, items: [] };
  }
  if (pathname.startsWith('/api/inbox/') && method === 'POST') {
    return { enabled: true, unread: 0, items: [] };
  }
  if (pathname === '/api/ai/chat' && method === 'POST') {
    const skillId = body?.skillId || 'market-analyst';
    const userMessage = { role: 'user', content: body?.message || '', time: Date.now() };
    const assistantMessage = {
      role: 'assistant',
      content: `**Preview console** — sample output, not the phone.\n\nYou asked: _${userMessage.content}_\n\n| Level | Note |\n| --- | --- |\n| 2,412.00 | Invalid below |\n| 2,448.50 | First objective |\n\n> Risk note: preview answers are generated locally; the phone streams the real model.`,
      time: Date.now(),
    };
    AI_THREADS[skillId] = [...(AI_THREADS[skillId] || []), userMessage, assistantMessage];
    return { messages: AI_THREADS[skillId], proposals: [] };
  }

  // ------------------------------------------------------------ Bento additions
  // The second UI reads the same phone endpoints, plus a few the Markets-only
  // preview never needed. Return honest sample shapes rather than 404s so a
  // missing screen is visible as a design gap, not as a broken transport.
  if (pathname === '/api/app/info' && method === 'GET') {
    return { app: 'Yildirim', device: 'Browser preview', version: 'preview' };
  }
  // Empty shapes are intentional: Bento's data layer fills omitted fields with
  // the designed kit fixture, so the preview shows the composed screen rather
  // than a second, competing set of invented market data.
  if (pathname === '/api/devices' && method === 'GET') return { devices: [{ id: 'preview', name: 'Studio desktop' }], sessions: [{ id: 'preview', name: 'Studio desktop', address: 'Preview only' }] };
  if (pathname === '/api/remote/pairing-code') return { code: '482913', remainingSeconds: 180, url: `http://preview:${port}` };
  if (pathname === '/api/alerts/channels') return { channels: [] };
  if (pathname === '/api/alerts/triggered') return { events: [] };
  if (pathname === '/api/indicators/compatibility') return { engine: 'Preview', versions: [5, 6] };
  if (pathname === '/api/checklist') {
    if (method === 'PUT') {
      for (const group of PREVIEW_CHECKLIST.groups) for (const item of group.items) {
        if (item.id === body?.toggleItem) item.checked = !item.checked;
        if (body?.reset) item.checked = false;
      }
    }
    return checklistPayload();
  }
  if (pathname === '/api/news/events' && method === 'GET') {
    const day = Math.floor(Date.now() / 86400000) * 86400000;
    const events = ['Consumer sentiment', 'CPI y/y', 'Central bank speech', 'Employment change'].map((title, i) => ({
      id: `preview-event-${i}`, title, country: ['US', 'GB', 'EU', 'AU'][i], importance: i % 2,
      time: day + (15 + i) * 3600000, actual: '', forecast: '2.0', previous: '1.9', unit: '%',
    }));
    const weekOffset = Number(url.searchParams.get('week') || 0);
    const monday = day - ((new Date(day).getUTCDay() + 6) % 7) * 86400000 + weekOffset * 7 * 86400000;
    if (weekOffset) for (const event of events) event.time += weekOffset * 7 * 86400000;
    return { weekOffset, timeZone: 'UTC', serverTime: Date.now(), days: Array.from({ length: 7 }, (_, i) => monday + i * 86400000), events };
  }
  if (pathname === '/api/news/countries' && method === 'GET') return { countries: ['US', 'GB', 'EU', 'AU'] };
  if (pathname === '/api/indicators/library' && method === 'GET') return { scripts: [{ id: 'preview-study', name: 'My study', builtin: true }] };
  if (pathname.startsWith('/api/indicators/library/') && method === 'GET') return { script: {}, code: '// preview' };
  if (pathname === '/api/indicators/library' && method === 'POST') return { ok: true, saved: body };
  if (pathname === '/api/ai/providers' && method === 'POST') return { ok: true, saved: body };
  if (pathname === '/api/remote/hostname' && method === 'PUT') return { ok: true, hostname: body?.hostname || 'preview' };
  if (pathname === '/api/alerts/check' && method === 'POST') return { checked: ALERTS.length, triggered: [] };
  if (pathname === '/api/alerts/test-sound' && method === 'POST') return { ok: true };
  if (pathname.startsWith('/api/alerts/') && (method === 'PUT' || method === 'DELETE')) return { ok: true };
  if (pathname.startsWith('/api/indicators/chart/') && method === 'PUT' && !pathname.endsWith('/hidden')) return { ok: true };
  return null;
}

function readBody(request) {
  return new Promise((done) => {
    let raw = '';
    request.on('data', (chunk) => { raw += chunk; });
    request.on('end', () => {
      try { done(raw ? JSON.parse(raw) : {}); } catch { done({}); }
    });
  });
}

function send(response, status, payload, type = 'application/json; charset=utf-8') {
  response.writeHead(status, { 'content-type': type, 'cache-control': 'no-store' });
  response.end(typeof payload === 'string' ? payload : JSON.stringify(payload));
}

// A live channel is optional for the chart, but the shell asks for one. Accept
// the upgrade, answer the handshake and stay quiet: the page shows "Preview".
function upgrade(request, socket) {
  const key = request.headers['sec-websocket-key'];
  if (!key) { socket.destroy(); return; }
  const accept = createHash('sha1').update(`${key}258EAFA5-E914-47DA-95CA-C5AB0DC85B11`).digest('base64');
  socket.write(`HTTP/1.1 101 Switching Protocols\r\nUpgrade: websocket\r\nConnection: Upgrade\r\nSec-WebSocket-Accept: ${accept}\r\n\r\n`);
  socket.on('error', () => socket.destroy());
}

const server = createServer(async (request, response) => {
  const url = new URL(request.url, `http://${request.headers.host || 'localhost'}`);
  const pathname = url.pathname;
  // The pairing QR is a binary endpoint on the phone. Serve a real PNG here so
  // Bento's server tile can be checked in the preview without a 404 fallback.
  if (pathname === '/api/remote/qr.png' && request.method === 'GET') {
    const qr = join(root, 'images/app-icon.png');
    if (existsSync(qr)) {
      console.log(`GET ${pathname} → 200 (preview PNG)`);
      response.writeHead(200, { 'content-type': 'image/png', 'cache-control': 'no-store' });
      return createReadStream(qr).pipe(response);
    }
  }
  if (pathname.startsWith('/api/')) {
    const body = request.method === 'GET' || request.method === 'HEAD' ? {} : await readBody(request);
    const payload = api(pathname, request.method, body, url);
    if (payload === null) {
      console.log(`${request.method} ${pathname} → 404 (no preview route)`);
      return send(response, 404, { error: `No preview route for ${pathname}` });
    }
    console.log(`${request.method} ${pathname} → 200`);
    return send(response, 200, payload);
  }

  if (pathname.startsWith('/fonts/')) {
    const name = pathname.slice('/fonts/'.length);
    const fontFile = FONTS[name] && resolve(fontRoot, FONTS[name]);
    if (fontFile && existsSync(fontFile)) {
      response.writeHead(200, { 'content-type': 'font/ttf', 'cache-control': 'public, max-age=86400' });
      return createReadStream(fontFile).pipe(response);
    }
    console.log(`GET ${pathname} → 404`);
    return send(response, 404, { error: 'No such font' });
  }

  const relative = normalize(pathname === '/' ? 'index.html' : pathname.replace(/^\/+/, ''));
  const file = join(root, relative);
  if (!file.startsWith(root) || !existsSync(file) || !statSync(file).isFile()) {
    console.log(`${request.method} ${pathname} → 404`);
    return send(response, 404, 'Not found', 'text/plain; charset=utf-8');
  }
  response.writeHead(200, { 'content-type': TYPES[extname(file)] || 'application/octet-stream', 'cache-control': 'no-store' });
  createReadStream(file).pipe(response);
});

server.on('upgrade', (request, socket) => (request.url.startsWith('/ws') ? upgrade(request, socket) : socket.destroy()));

server.listen(port, '0.0.0.0', () => {
  const address = `http://localhost:${port}`;
  console.log(`Yildirim dashboard preview · sample data only · ${address}`);
  console.log(`serving ${root}`);
  if (verifyOnly) {
    server.close();
    console.log('OK — preview server boots and routes are registered');
  }
});
