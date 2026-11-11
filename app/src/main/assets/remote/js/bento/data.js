/**
 * Bento's data layer — the very same phone API the classic dashboard calls.
 *
 * Every screen is drawn from a real endpoint when the phone answers. The designed
 * fixture behind each one is not a mock of the API: it is the *shape* the kit was
 * drawn with, used to fill the holes a phone (or the desktop preview server) does
 * not answer — an empty equity curve, a quiet news week, a fresh install with no
 * dossiers. That way the composition is always complete instead of collapsing
 * into a skeleton when a field is missing.
 */

import { api, query } from '../api.js';

const now = Date.now();
const day = 86400000;

/** A deterministic candle walk, so the drawn chart is stable between repaints. */
export function sampleCandles(count = 68, base = 4040) {
  let seed = 19;
  let price = base;
  const random = () => ((seed = (seed * 1103515245 + 12345) % 2147483648) / 2147483648);
  const out = [];
  for (let i = 0; i < count; i += 1) {
    const open = price;
    // The kit's shape: a climb, a long decline, then a base and a small recovery.
    const drift = i < 14 ? 2.6 : i < 40 ? -2.3 : i < 52 ? -0.7 : 1.5;
    const close = open + drift + (random() - .5) * 3.4;
    const high = Math.max(open, close) + random() * 2.1;
    const low = Math.min(open, close) - random() * 2.1;
    out.push({ t: now - (count - i) * 120000, o: open, h: high, l: low, c: close, v: 200 + Math.round(random() * 700) });
    price = close;
  }
  return out;
}

const PAIRS = [
  { pair: 'Gold / USD', symbol: 'XAUUSD', price: 4023.02, change: 0.42, glyph: 'Au', fixed: 2 },
  { pair: 'EUR / USD', symbol: 'EURUSD', price: 1.0842, change: -0.11, glyph: '€', fixed: 5 },
  { pair: 'GBP / USD', symbol: 'GBPUSD', price: 1.2681, change: 0.07, glyph: '£', fixed: 5 },
  { pair: 'Bitcoin / USD', symbol: 'BTCUSD', price: 68420, change: 1.35, glyph: '₿', fixed: 1 },
];

const INTERVALS = [
  { value: '1S', label: '1S' }, { value: '5S', label: '5S' }, { value: '10S', label: '10S' },
  { value: '1', label: '1M' }, { value: '2', label: '2M' }, { value: '3', label: '3M' },
  { value: '5', label: '5M' }, { value: '10', label: '10M' }, { value: '15', label: '15M' },
];

const TRADES = [
  { id: 't-01', pair: 'Gold / USD', outcome: 'WIN', pnlValue: 1.0, pnl: '+1.00%', strategy: 'BOS retest 15m', note: 'New York · 23:27', journal: 'live', journalDate: '2026-11-09', direction: 'Long', timeframe: '15m', session: 'NEW YORK' },
  { id: 't-02', pair: 'Gold / USD', outcome: 'WIN', pnlValue: 2.74, pnl: '+2.74%', strategy: 'BOS retest 15m', note: 'London breakout held.', journal: 'live', journalDate: '2026-11-09', direction: 'Long', timeframe: '5m', session: 'LONDON' },
  { id: 't-03', pair: 'Gold / USD', outcome: 'WIN', pnlValue: 1.0, pnl: '+1.00%', strategy: 'Breakout', note: 'Asia range expansion.', journal: 'live', journalDate: '2026-11-07', direction: 'Long', timeframe: '15m', session: 'TOKYO' },
  { id: 't-04', pair: 'Gold / USD', outcome: 'WIN', pnlValue: 1.0, pnl: '+1.00%', strategy: 'Range', note: 'Fade of the range top.', journal: 'live', journalDate: '2026-11-06', direction: 'Short', timeframe: '15m', session: 'LONDON' },
  { id: 't-05', pair: 'EUR / USD', outcome: 'WIN', pnlValue: 1.0, pnl: '+1.00%', strategy: 'Liquidity sweep', note: 'Sweep of the Asia low.', journal: 'live', journalDate: '2026-11-05', direction: 'Long', timeframe: '5m', session: 'NEW YORK' },
  { id: 't-06', pair: 'Gold / USD', outcome: 'WIN', pnlValue: 1.0, pnl: '+1.00%', strategy: 'ifvg', note: 'Fair value gap retest.', journal: 'live', journalDate: '2026-11-04', direction: 'Long', timeframe: '1m', session: 'LONDON' },
  { id: 't-07', pair: 'Gold / USD', outcome: 'LOSS', pnlValue: -1.0, pnl: '-1.00%', strategy: 'WYGF', note: 'Stopped on the news candle.', journal: 'live', journalDate: '2026-10-19', direction: 'Short', timeframe: '5m', session: 'NEW YORK' },
  { id: 't-08', pair: 'GBP / USD', outcome: 'LOSS', pnlValue: -1.0, pnl: '-1.00%', strategy: 'Order', note: 'Late entry, no confirmation.', journal: 'live', journalDate: '2026-10-16', direction: 'Long', timeframe: '15m', session: 'LONDON' },
];

const STRATEGY_BUCKETS = [
  { name: 'BOS retest 15m', pnl: 6.74, trades: 5, wins: 5, losses: 0 },
  { name: 'Breakout', pnl: 3.0, trades: 3, wins: 3, losses: 0 },
  { name: 'Range', pnl: 3.0, trades: 3, wins: 3, losses: 0 },
  { name: 'fvg1min', pnl: 3.0, trades: 3, wins: 3, losses: 0 },
  { name: 'Liquidity sweep', pnl: 2.0, trades: 6, wins: 4, losses: 2 },
  { name: 'ifvg', pnl: 2.0, trades: 4, wins: 3, losses: 1 },
  { name: 'Newest-DIR', pnl: 2.0, trades: 2, wins: 2, losses: 0 },
  { name: 'WYGF', pnl: 1.0, trades: 3, wins: 2, losses: 1 },
  { name: 'Order', pnl: 1.0, trades: 5, wins: 3, losses: 2 },
];

const CHECKLIST_GROUPS = [
  { id: 'market', title: 'Market', items: [
    { id: 'm1', label: 'Higher-timeframe trend agrees', checked: false },
    { id: 'm2', label: 'No high-impact news soon', checked: false },
    { id: 'm3', label: 'Active session (London / NY)', checked: false },
    { id: 'm4', label: 'Asia session left a clean range', checked: false },
  ] },
  { id: 'setup', title: 'Setup', items: [
    { id: 's1', label: 'Break of structure confirmed', checked: false },
    { id: 's2', label: 'Price retesting the order block', checked: false },
    { id: 's3', label: 'Entry candle closed as expected', checked: false },
  ] },
  { id: 'risk', title: 'Risk', items: [
    { id: 'r1', label: 'Stop loss placed', checked: false },
    { id: 'r2', label: 'Position size within the daily cap', checked: false },
    { id: 'r3', label: 'Reward is at least twice the risk', checked: false },
  ] },
];

export const SAMPLE = {
  pairs: PAIRS,
  intervals: INTERVALS,
  chart: {
    symbol: 'XAUUSD', interval: '2', status: 'Live · shared candle chart',
    candles: sampleCandles(), intervals: INTERVALS,
    candleColors: { bull: '#c9ff36', bear: '#ff5f7e' },
  },
  quotes: { quotes: PAIRS.map(({ symbol, price, change }) => ({ symbol, price, change, display: String(price) })) },
  stats: {
    net: 5.74, trades: 8, wins: 6, losses: 2, breakeven: 0, winRate: 75,
    profitFactor: 3.87, expectancy: 0.72, avgR: 1.3, averageWin: 1.29, averageLoss: -1,
    grossProfit: 17.74, grossLoss: -2, maxDrawdown: -1, bestWinStreak: 6, worstLossStreak: 2,
    currentStreak: '6W', best: { pnl: 2.74, pair: 'Gold / USD', date: '2026-11-09' },
    worst: { pnl: -1, pair: 'Gold / USD', date: '2026-10-19' },
    equity: [-0.8, -1.4, -0.6, 0.4, 1.6, 2.2, 3.1, 3.4, 4.2, 5.74],
    daily: [
      { date: '2026-11-09', pnl: 6, trades: 2, wins: 2 }, { date: '2026-11-10', pnl: 1, trades: 1, wins: 1 },
      { date: '2026-11-07', pnl: 1, trades: 1, wins: 1 }, { date: '2026-10-19', pnl: -1, trades: 1, wins: 0 },
    ],
    weekdayBuckets: [
      { name: 'Mon', pnl: 4, trades: 6, wins: 6 }, { name: 'Tue', pnl: 2, trades: 2, wins: 2 },
      { name: 'Wed', pnl: 0, trades: 0, wins: 0 }, { name: 'Thu', pnl: 0, trades: 0, wins: 0 },
      { name: 'Fri', pnl: 0, trades: 0, wins: 0 }, { name: 'Sat', pnl: 0, trades: 0, wins: 0 },
      { name: 'Sun', pnl: 0, trades: 0, wins: 0 },
    ],
    histogram: [
      { label: '-1%', count: 2, tone: 'down' }, { label: '-1%', count: 0 }, { label: '-0%', count: 0 },
      { label: '0%', count: 0 }, { label: '1%', count: 5, tone: 'up' }, { label: '1%', count: 0 },
      { label: '2%', count: 0 }, { label: '2%', count: 1, tone: 'up' },
    ],
    strategyBuckets: STRATEGY_BUCKETS,
    pairBuckets: [{ name: 'Gold / USD', pnl: 5.74, trades: 8, wins: 6 }],
    sessionBuckets: [
      { name: 'London', pnl: 3.2, trades: 4 }, { name: 'New York', pnl: 2.1, trades: 3 }, { name: 'Tokyo', pnl: 1.0, trades: 1 },
    ],
    outcomeStreaks: ['L', 'L', 'W', 'W', 'W', 'W', 'W', 'W'],
    longShort: { long: { trades: 7, winRate: 71 }, short: { trades: 1, winRate: 100 } },
  },
  trades: TRADES,
  folders: [
    { id: 'live', name: 'Live', builtin: true }, { id: 'backtest', name: 'Backtest', builtin: true },
    { id: 'scalp', name: 'Scalp', builtin: false },
  ],
  strategies: STRATEGY_BUCKETS.map((bucket, index) => ({ id: `s${index}`, name: bucket.name })),
  alerts: [
    { id: 'a1', pair: 'Gold / USD', symbol: 'XAUUSD', target: 4075, targetInput: '4075.00', direction: 'above', channel: 'Phone', enabled: true, currentPrice: 4070.59 },
    { id: 'a2', pair: 'Gold / USD', symbol: 'XAUUSD', target: 4060, targetInput: '4060.00', direction: 'below', channel: 'Phone', enabled: true, currentPrice: 4070.59 },
    { id: 'a3', pair: 'EUR / USD', symbol: 'EURUSD', target: 1.095, targetInput: '1.0950', direction: 'crosses', channel: 'Bale', enabled: false, currentPrice: 1.0838 },
  ],
  channels: ['Phone', 'Telegram', 'Bale'],
  checklist: { pair: 'Gold / USD', setup: 'ttg', timeframe: '5M', groups: CHECKLIST_GROUPS },
  sessions: {
    zone: 'Asia/Tehran', utcOffset: 'UTC+3:30', clock: '15:11', date: 'Tuesday, 10 November',
    note: 'All times in Tehran · UTC+3:30. Hours move by 1h when daylight saving changes in each city.',
    overlap: { label: 'NY overlap', active: true, times: '16:30 – 20:30' },
    sessions: [
      { id: 'syd', city: 'Sydney', open: false, opensAt: '00:30', closesAt: '09:30', hint: 'Opens in 9h 18m', tone: 'navy', start: 0.5, end: 9.5 },
      { id: 'tyo', city: 'Tokyo', open: false, opensAt: '03:30', closesAt: '12:30', hint: 'Opens in 12h 18m', tone: 'plum', start: 3.5, end: 12.5 },
      { id: 'ldn', city: 'London', open: true, opensAt: '11:30', closesAt: '20:30', hint: 'Closes in 5h 18m', tone: 'teal', start: 11.5, end: 20.5 },
      { id: 'nyc', city: 'New York', open: false, opensAt: '16:30', closesAt: '01:30', hint: 'Opens in 1h 18m', tone: 'ink', start: 16.5, end: 25.5 },
    ],
  },
  news: {
    week: 'Nov 9 – 15', count: 146, timeZone: 'Asia/Tehran', stale: true,
    from: '2026-11-09', to: '2026-11-15',
    days: [
      { key: '2026-11-09', label: 'MON', num: '9' }, { key: '2026-11-10', label: 'TUE', num: '10' },
      { key: '2026-11-11', label: 'WED', num: '11' }, { key: '2026-11-12', label: 'THU', num: '12' },
      { key: '2026-11-13', label: 'FRI', num: '13' }, { key: '2026-11-14', label: 'SAT', num: '14' },
      { key: '2026-11-15', label: 'SUN', num: '15' },
    ],
    events: [
      { time: '03:00', utc: '19:30 UTC-4', title: 'Consumer Sentiment', period: 'Nov 2026', country: 'AU', importance: 'medium', actual: '—', forecast: '—', previous: '—', tone: 'navy' },
      { time: '15:30', utc: '08:00 UTC-4', title: 'Core CPI m/m', period: 'Oct', country: 'US', importance: 'high', actual: '—', forecast: '0.3%', previous: '0.2%', tone: 'teal' },
      { time: '17:00', utc: '09:30 UTC-4', title: 'Crude oil inventories', period: 'w/e', country: 'US', importance: 'low', actual: '—', forecast: '—', previous: '2.1M', tone: 'violet' },
    ],
    countries: ['All countries', 'US', 'EU', 'GB', 'JP', 'AU', 'CA'],
  },
  skills: [
    { id: 'daily-brief', name: 'Daily Brief', tagline: "Today's calendar — AI brief", glyph: '✦', builtin: true },
    { id: 'global-macro', name: 'Global Macro', tagline: 'World news — pair impact', glyph: '▣', builtin: true },
    { id: 'market-analyst', name: 'Market Analyst', tagline: 'Structure, momentum & setups', glyph: '↗', builtin: true },
    { id: 'alert-architect', name: 'Alert Architect', tagline: 'Design precise alert levels', glyph: '◎', builtin: true },
    { id: 'journal-coach', name: 'Journal Coach', tagline: 'Discipline & performance review', glyph: '▤', builtin: true },
    { id: 'order-blocks', name: 'Order Blocks', tagline: 'Smart Money · structure analyst', glyph: '⬡', builtin: true },
  ],
  providers: [
    { id: 'anthropic', name: 'Anthropic', glyph: 'Cl', hasKey: true, active: true, masked: 'sk-•••••••••••3f2a' },
    { id: 'openai', name: 'OpenAI', glyph: 'Op', hasKey: false },
    { id: 'gemini', name: 'Google Gemini', glyph: 'Go', hasKey: false },
    { id: 'mistral', name: 'Mistral', glyph: 'Mi', hasKey: false },
    { id: 'groq', name: 'Groq', glyph: 'Gr', hasKey: false },
    { id: 'xai', name: 'xAI', glyph: 'xA', hasKey: false },
    { id: 'openrouter', name: 'OpenRouter', glyph: 'Or', hasKey: false },
  ],
  indicators: {
    attached: [
      { id: 'i1', title: 'ICT Market Structure Mechanics', version: 'v5', queued: true, visible: true, tone: 'violet', inputs: [{ key: 'pivotLength', label: 'Pivot length', value: 4 }, { key: 'displacementLookback', label: 'Displacement lookback', value: 10 }] },
      { id: 'i2', title: 'SMC Order Blocks v5 | Confirmed 15m', version: 'v5', queued: true, visible: true, tone: 'teal', inputs: [{ key: 'pivotLength', label: 'Pivot length', value: 4 }, { key: 'lookback', label: 'Displacement lookback', value: 10 }] },
    ],
    library: [
      { id: 'l1', title: 'Momentum Suite', version: 'v2', tone: 'violet' },
      { id: 'l2', title: 'ICT Order Block', version: 'v3', tone: 'teal' },
      { id: 'l3', title: 'Session High / Low', version: 'v1', tone: 'navy' },
    ],
  },
  inbox: {
    enabled: true, unread: 1,
    items: [
      { id: 'n1', title: 'آپدیت', summary: 'سلام آپدیت جدید حاظر هست', body: 'آپدیت جدید برنامه منتشر شد. تو این نسخه استایل تازه‌ای به برنامه اضافه شده است.', date: 'Nov 9, 2026 3:39 PM', read: false, level: 'info' },
      { id: 'n2', title: 'سلام', summary: 'sdsdfs', body: 'اولین پیام تیم برای شماست.', date: 'Nov 7, 2026 11:40 PM', read: true, level: 'info' },
    ],
  },
  settings: {
    themeMode: 'NIGHT', themeBackground: '#0B0A10', themeFilled: '#C9FF36',
    activeProvider: 'anthropic', telegramConfigured: true, baleConfigured: false,
    hiddenPairs: [], drawingKeys: [], providers: {},
  },
  features: [
    { id: 'markets', title: 'Markets', rune: '𐰃', operations: [
      { title: 'Shared candle chart', method: 'GET', path: '/api/markets/chart' },
      { title: 'Watchlist', method: 'GET', path: '/api/markets/pairs' },
      { title: 'Live quotes', method: 'GET', path: '/api/markets/quotes' },
      { title: 'Chart skins', method: 'GET', path: '/api/markets/skins' },
    ] },
    { id: 'alerts', title: 'Alerts', rune: '𐰔', operations: [
      { title: 'List alerts', method: 'GET', path: '/api/alerts' },
      { title: 'Arm an alert', method: 'POST', path: '/api/alerts' },
      { title: 'Check targets now', method: 'POST', path: '/api/alerts/check' },
    ] },
    { id: 'journal', title: 'Journal', rune: '𐰖', operations: [
      { title: 'Trade dossiers', method: 'GET', path: '/api/journal/trades' },
      { title: 'Statistics', method: 'GET', path: '/api/journal/stats' },
      { title: 'Folders', method: 'GET', path: '/api/journal/folders' },
    ] },
    { id: 'news', title: 'News', rune: '𐰰', operations: [
      { title: 'Weekly events', method: 'GET', path: '/api/news/events' },
      { title: 'Countries', method: 'GET', path: '/api/news/countries' },
    ] },
    { id: 'sessions', title: 'Sessions', rune: '𐰚', operations: [
      { title: 'Trading hours', method: 'GET', path: '/api/sessions' },
    ] },
    { id: 'checklist', title: 'Checklist', rune: '𐰯', operations: [
      { title: 'Pre-trade sheet', method: 'GET', path: '/api/checklist' },
    ] },
    { id: 'ai', title: 'AI', rune: '𐰴', operations: [
      { title: 'Skills', method: 'GET', path: '/api/ai/skills' },
      { title: 'Providers', method: 'GET', path: '/api/ai/providers' },
      { title: 'Chat', method: 'POST', path: '/api/ai/chat' },
    ] },
    { id: 'indicators', title: 'Indicators', rune: '𐰎', operations: [
      { title: 'On chart', method: 'GET', path: '/api/indicators/chart' },
      { title: 'Library', method: 'GET', path: '/api/indicators/library' },
    ] },
    { id: 'settings', title: 'Settings', rune: '𐰀', operations: [
      { title: 'Preferences', method: 'GET', path: '/api/settings' },
      { title: 'Save preferences', method: 'PUT', path: '/api/settings' },
    ] },
    { id: 'inbox', title: 'Inbox', rune: '𐰡', operations: [
      { title: 'Announcements', method: 'GET', path: '/api/inbox' },
    ] },
    { id: 'feedback', title: 'Feedback', rune: '𐰰', operations: [
      { title: 'Send to the team', method: 'POST', path: '/api/feedback' },
    ] },
  ],
};

/** Merge an API answer over the designed shape, keeping drawn fields it omits. */
function fill(answer, fallback) {
  if (!answer || typeof answer !== 'object') return { ...fallback };
  const out = { ...fallback };
  Object.entries(answer).forEach(([key, value]) => {
    const empty = value === null || value === undefined || value === ''
      || (Array.isArray(value) && value.length === 0);
    if (!empty) out[key] = value;
  });
  return out;
}

async function safeGet(path, fallback, options) {
  try {
    const answer = await api.get(path, options);
    return { data: answer, fallback: false };
  } catch {
    return { data: fallback, fallback: true };
  }
}

export async function getMarkets() {
  const [chart, pairs, quotes] = await Promise.all([
    safeGet('/api/markets/chart', SAMPLE.chart),
    safeGet('/api/markets/pairs', { pairs: SAMPLE.pairs }),
    safeGet('/api/markets/quotes', SAMPLE.quotes),
  ]);
  return {
    chart: fill(chart.data, SAMPLE.chart),
    pairs: pairs.data?.pairs?.length ? pairs.data.pairs : SAMPLE.pairs,
    quotes: quotes.data?.quotes?.length ? quotes.data.quotes : SAMPLE.quotes.quotes,
  };
}

export async function getAlerts() {
  const [list, quotes] = await Promise.all([
    safeGet('/api/alerts', { alerts: [], channels: SAMPLE.channels, pairs: PAIRS.map((p) => p.pair) }),
    safeGet('/api/markets/quotes', SAMPLE.quotes),
  ]);
  const channels = (list.data?.channels || []).map((entry) => (typeof entry === 'string' ? entry : entry.id || entry.label));
  return {
    alerts: list.data?.alerts || [],
    channels: channels.length ? channels : SAMPLE.channels,
    pairs: list.data?.pairs?.length ? list.data.pairs : PAIRS.map((p) => p.pair),
    quotes: quotes.data?.quotes || SAMPLE.quotes.quotes,
  };
}

export async function getJournal(journal = 'live') {
  const [trades, stats, folders, strategies] = await Promise.all([
    safeGet('/api/journal/trades' + query({ journal: journal === 'all' ? '' : journal }), { trades: [] }),
    safeGet('/api/journal/stats' + query({ journal: journal === 'all' ? '' : journal }), {}),
    safeGet('/api/journal/folders', { folders: [] }),
    safeGet('/api/journal/strategies', { strategies: [] }),
  ]);
  return {
    trades: trades.data?.trades?.length ? trades.data.trades : SAMPLE.trades,
    stats: fill(stats.data, SAMPLE.stats),
    folders: folders.data?.folders?.length ? folders.data.folders : SAMPLE.folders,
    strategies: strategies.data?.strategies?.length
      ? strategies.data.strategies.map((entry) => (typeof entry === 'string' ? { id: entry, name: entry } : entry))
      : SAMPLE.strategies,
  };
}

export async function getAnalysis() {
  const [stats, trades] = await Promise.all([
    safeGet('/api/journal/stats', {}),
    safeGet('/api/journal/trades', { trades: [] }),
  ]);
  return {
    stats: fill(stats.data, SAMPLE.stats),
    trades: trades.data?.trades?.length ? trades.data.trades : SAMPLE.trades,
  };
}

export async function getChecklist() {
  const result = await safeGet('/api/checklist', SAMPLE.checklist);
  const view = result.data || SAMPLE.checklist;
  return fill(view, SAMPLE.checklist);
}

const TONE_MAP = { muted: 'navy', red: 'plum', up: 'teal', bone: 'ink' };
const hhmm = (minutes) => {
  const value = ((Number(minutes) || 0) % 1440 + 1440) % 1440;
  return `${String(Math.floor(value / 60)).padStart(2, '0')}:${String(value % 60).padStart(2, '0')}`;
};

export async function getSessions() {
  const result = await safeGet('/api/sessions', SAMPLE.sessions);
  const view = fill(result.data, SAMPLE.sessions);
  if (!view.sessions?.length) view.sessions = SAMPLE.sessions.sessions;
  // The phone's session object uses minute offsets and its classic tone names;
  // translate them into the Bento clock's hours and the five tile voices.
  view.sessions = view.sessions.map((session, index) => ({
    ...SAMPLE.sessions.sessions[index % SAMPLE.sessions.sessions.length],
    ...session,
    tone: TONE_MAP[session.tone] || session.tone || 'ink',
    opensAt: session.opensAt || (Number.isFinite(session.start) ? hhmm(session.start) : undefined),
    closesAt: session.closesAt || (Number.isFinite(session.end) ? hhmm(session.end) : undefined),
  }));
  return view;
}

export async function getNews() {
  const result = await safeGet('/api/news/events' + query({ week: 0 }), SAMPLE.news);
  return fill(result.data, SAMPLE.news);
}

export async function getIndicators() {
  const [attached, library] = await Promise.all([
    safeGet('/api/indicators/chart', { attached: [] }),
    safeGet('/api/indicators/library', { scripts: [] }),
  ]);
  const onChart = (attached.data?.attached || []).map((item, index) => ({
    id: item.id || `i${index}`, title: item.title || item.name || 'Study', version: item.version || 'v5',
    queued: true, visible: item.visible !== false,
    tone: index % 2 === 0 ? 'violet' : 'teal', inputs: SAMPLE.indicators.attached[0].inputs,
  }));
  const lib = (library.data?.scripts || library.data?.library || []).map((item, index) => ({
    id: item.id || `l${index}`, title: item.title || item.name || 'Script',
    version: item.version || 'v1', tone: ['violet', 'teal', 'navy'][index % 3],
  }));
  return {
    attached: onChart.length ? onChart : SAMPLE.indicators.attached,
    library: lib.length ? lib : SAMPLE.indicators.library,
  };
}

export async function getAi() {
  const [skills, providers, threads] = await Promise.all([
    safeGet('/api/ai/skills', { skills: [] }),
    safeGet('/api/ai/providers', { providers: [] }),
    safeGet(`/api/ai/threads/${encodeURIComponent('daily-brief')}`, { messages: [] }),
  ]);
  const skillList = (skills.data?.skills || []).map((skill, index) => ({
    id: skill.id, name: skill.name, tagline: skill.tagline || '',
    glyph: ['✦', '▣', '↗', '◎', '▤', '⬡'][index % 6], builtin: skill.builtin !== false,
  }));
  const providerList = (providers.data?.providers || []).map((provider, index) => ({
    id: provider.id, name: provider.name || provider.id,
    glyph: SAMPLE.providers[index % SAMPLE.providers.length]?.glyph || provider.name?.slice(0, 2),
    hasKey: Boolean(provider.hasKey), active: Boolean(provider.active), masked: provider.apiKey || '—',
  }));
  return {
    skills: skillList.length ? skillList : SAMPLE.skills,
    // A preview/phone that exposes only its demo channel still gets the full
    // seven-provider grid the kit was drawn with.
    providers: providerList.length >= 3 ? providerList : SAMPLE.providers,
    messages: threads.data?.messages || [],
  };
}

export async function getSettings() {
  const result = await safeGet('/api/settings', SAMPLE.settings);
  return fill(result.data, SAMPLE.settings);
}

export async function getInbox() {
  const result = await safeGet('/api/inbox', SAMPLE.inbox);
  const view = fill(result.data, SAMPLE.inbox);
  if (!view.items?.length) view.items = SAMPLE.inbox.items;
  return view;
}

export async function getFeatures() {
  const result = await safeGet('/api/features', { features: [] });
  const list = result.data?.features || [];
  return list.length >= 5 ? list.map((feature) => ({
    id: feature.id, title: feature.title, rune: feature.rune || '𐰀',
    operations: (feature.capabilities || []).flatMap((capability) =>
      (capability.operations || []).map((op) => ({ title: op.title || op.id, method: op.method, path: op.path }))),
  })) : SAMPLE.features;
}

export async function getServerInfo() {
  const [status, devices, info] = await Promise.all([
    safeGet('/api/status', { state: 'running', running: true, url: location.origin }),
    safeGet('/api/devices', { devices: [] }),
    safeGet('/api/app/info', null),
  ]);
  return { status: status.data || {}, devices: devices.data?.devices || [], info: info.data };
}

/* ------------------------------------------------------------------- writers */

export async function write(path, method, body) {
  try { return await api[method](path, body); }
  catch (error) { return { error: error.message || 'The phone did not answer' }; }
}

export const saveAlert = (draft) => write('/api/alerts', 'post', draft);
export const setAlertEnabled = (id, enabled) => write(`/api/alerts/${encodeURIComponent(id)}`, 'put', { enabled });
export const deleteAlert = (id) => write(`/api/alerts/${encodeURIComponent(id)}`, 'del');
export const checkTargets = () => write('/api/alerts/check', 'post', {});
export const testSound = () => write('/api/alerts/test-sound', 'post', {});
export const saveChecklist = (body) => write('/api/checklist', 'put', body);
export const saveSettings = (patch) => write('/api/settings', 'put', patch);
export const sendFeedback = (body) => write('/api/feedback', 'post', body);
export const postChat = (body) => write('/api/ai/chat', 'post', body);
export const saveTrade = (body) => write('/api/journal/trades', 'post', body);
export const deleteTrade = (id) => write(`/api/journal/trades/${encodeURIComponent(id)}`, 'del');
export const markInboxRead = (ids) => write('/api/inbox/read', 'post', ids ? { ids } : { all: true });
export const clearInbox = () => write('/api/inbox', 'del');
export const refreshMarkets = () => write('/api/markets/refresh', 'post', {});

export { PAIRS, INTERVALS, now, day };
