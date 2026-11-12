/**
 * Bento's data layer — a thin compatibility shim over the shared API actions.
 *
 * There are no designed fixtures here. A failed request throws and the shell
 * shows the phone's own error; a fresh install shows a real empty state. The
 * views in `js/bento/views` call `actions.js` directly; this module only keeps
 * the old read helpers available while both UIs share the same backend.
 */

import {
  api, query, getChart, getMarketPairs, getQuotes, getAlerts, getTrades, getStats,
  getFolders, getStrategies, getAttached, getLibrary, getSkills, getProviders,
  getSettings, getInbox, getFeatures, getStatus, getDevices, getAppInfo, getSessions,
  getNews, getChecklist, getPairs,
} from './actions.js';

export { api, query };
export * from './actions.js';

/**
 * Neutral shapes only. No trades, prices, alerts or events are invented: an
 * omitted field is an empty array/zero/empty string, never a designed value.
 */
export const SAMPLE = {
  pairs: [], intervals: [], chart: { symbol: '', interval: '', status: '', candles: [], candleColors: {} },
  quotes: { quotes: [] }, stats: { equity: [], daily: [], strategyBuckets: [], pairBuckets: [],
    weekdayBuckets: [], sessionBuckets: [], histogram: [], outcomeStreaks: [] },
  trades: [], folders: [], strategies: [], alerts: [], channels: [], checklist: { groups: [] },
  sessions: { sessions: [] }, news: { days: [], events: [] }, indicators: { attached: [], library: [] },
  skills: [], providers: [], settings: {}, inbox: { items: [] }, features: [],
};
export const PAIRS = [];
export const INTERVALS = [];

const shape = (answer, fallback) => ({ ...fallback, ...(answer || {}) });

export async function getMarkets() {
  const [chart, pairs, quotes] = await Promise.all([getChart(), getMarketPairs(), getQuotes()]);
  return { chart: shape(chart, SAMPLE.chart), pairs: pairs.pairs || [], quotes: quotes.quotes || [] };
}
export async function getAlertsView() {
  const [list, quotes] = await Promise.all([getAlerts(), getQuotes()]);
  return { alerts: list.alerts || [], channels: list.channels || [], pairs: list.pairs || [],
    quotes: quotes.quotes || [] };
}
export async function getJournal(journal = 'live') {
  const scope = journal === 'all' ? '' : journal;
  const [trades, stats, folders, strategies] = await Promise.all([
    getTrades({ journal: scope }), getStats({ journal: scope }), getFolders(), getStrategies(),
  ]);
  return { trades: trades.trades || [], stats: shape(stats, SAMPLE.stats), folders: folders.folders || [],
    strategies: (strategies.strategies || []).map((entry) => typeof entry === 'string' ? { id: entry, name: entry } : entry) };
}
export async function getAnalysis() {
  const [stats, trades] = await Promise.all([getStats(), getTrades()]);
  return { stats: shape(stats, SAMPLE.stats), trades: trades.trades || [] };
}
export const getChecklistView = () => getChecklist();

const TONE_MAP = { muted: 'navy', red: 'plum', up: 'teal', bone: 'ink' };
const hhmm = (minutes) => {
  const value = ((Number(minutes) || 0) % 1440 + 1440) % 1440;
  return `${String(Math.floor(value / 60)).padStart(2, '0')}:${String(value % 60).padStart(2, '0')}`;
};
export async function getSessionsView() {
  const view = await getSessions();
  const sessions = (view.sessions || []).map((session, index) => ({
    ...session,
    tone: TONE_MAP[session.tone] || ['navy', 'plum', 'teal', 'ink'][index % 4],
    opensAt: session.opensAt || (Number.isFinite(session.start) ? hhmm(session.start) : undefined),
    closesAt: session.closesAt || (Number.isFinite(session.end) ? hhmm(session.end) : undefined),
  }));
  return { ...view, sessions };
}
export const getNewsView = (params = {}) => getNews(params);
export async function getIndicatorsView() {
  const [attached, library] = await Promise.all([getAttached(), getLibrary()]);
  return { attached: attached.attached || [], library: library.scripts || library.library || [] };
}
export async function getAiView() {
  const [skills, providers] = await Promise.all([getSkills(), getProviders()]);
  return {
    skills: (skills.skills || []).map((skill) => ({ ...skill, glyph: skill.name?.slice(0, 2) || '✦' })),
    providers: (providers.providers || []).map((provider) => ({ ...provider,
      glyph: provider.name?.slice(0, 2) || 'AI' })),
    messages: [],
  };
}
export const getSettingsView = () => getSettings();
export const getInboxView = () => getInbox();
export async function getFeaturesView() {
  const payload = await getFeatures();
  return (payload.features || []).map((feature) => ({
    id: feature.id, title: feature.title, rune: feature.rune || '𐰀',
    operations: (feature.capabilities || []).flatMap((capability) =>
      (capability.operations || []).map((op) => ({ title: op.title || op.id, method: op.method, path: op.path }))),
  }));
}
export async function getServerInfo() {
  const [status, devices, info] = await Promise.all([
    getStatus(), getDevices(), getAppInfo().catch(() => null),
  ]);
  return { status: status || {}, devices: devices?.devices || [], info };
}
export const getHiddenPairs = () => getPairs();
