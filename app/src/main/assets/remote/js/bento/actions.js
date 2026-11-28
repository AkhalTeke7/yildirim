/**
 * Bento's action layer — the Classic dashboard's /api/* contract, unchanged.
 *
 * Classic's views call `api.post/put/del` directly with these exact paths and
 * payloads. Bento used to toast instead of calling them, or call endpoints that
 * do not exist (`PUT /api/ai/providers/:id`). Every Bento control now goes
 * through this module so a save, a test, a delete, a confirmation, the masked
 * key semantics and the error text are the same in both documents.
 *
 * Errors are *thrown*, never swallowed into `{error}` objects: the caller shows
 * the phone's own message, exactly as Classic's `catch (error) { toast(error.message) }`
 * does. `report()` is the small adapter Bento views use for that toast.
 */

import { api, query } from '../api.js';

export { api, query };

/**
 * Reads the view just made are resolved from memory for a few seconds.
 *
 * Moving between two destinations and coming back is the commonest thing a
 * thumb does, and it should not queue behind the phone twice. Prices and the
 * live engine's own counters are never reused — they are the one kind of answer
 * where "a moment ago" is the wrong answer — and every write empties the whole
 * shelf, so nothing can outlive the change that produced it.
 */
const MEMO_TTL = 8000;
// Only small catalog/reference responses use this short in-memory memo. State
// owned by the phone (settings, alerts, journal, devices, drawings, inbox and
// AI) is always read fresh so a browser never replays a snapshot after the phone
// changed it while its route was inactive. Live prices, chart state, checklist,
// news refreshes and the server registry are fresh for the same reason.
const MEMO_NEVER = /\/api\/(?:markets\/(?:quotes|chart|drawings|panes|hidden)(?:[/?]|$)|alerts(?:[/?]|$)|status(?:[/?]|$)|features(?:[/?]|$)|replay(?:[/?]|$)|checklist(?:[/?]|$)|news\/events(?:[/?]|$)|indicators(?:[/?]|$)|ai(?:[/?]|$)|settings(?:[/?]|$)|journal(?:[/?]|$)|devices(?:[/?]|$)|inbox(?:[/?]|$)|remote(?:[/?]|$))/;
const memo = new Map();

function memoKey(path, options) {
  return options ? `${path}?${JSON.stringify(options)}` : path;
}

export const get = (path, options) => {
  if (MEMO_NEVER.test(path)) return api.get(path, options);
  const key = memoKey(path, options);
  const hit = memo.get(key);
  if (hit && Date.now() - hit.at < MEMO_TTL) return Promise.resolve(hit.value);
  return api.get(path, options).then((value) => {
    memo.set(key, { at: Date.now(), value });
    return value;
  });
};

const forget = () => memo.clear();

export const post = (path, body = {}) => { forget(); return api.post(path, body); };
export const put = (path, body = {}) => { forget(); return api.put(path, body); };
export const del = (path, body) => { forget(); return api.del(path, body); };

/** Show the phone's answer (or its error) and return the answer, if any. */
export async function report(ctx, action, message) {
  try {
    const result = await action();
    ctx?.toast?.(result?.message || message || 'Saved', { tone: 'ok' });
    return { ok: true, result };
  } catch (error) {
    ctx?.toast?.(error?.message || String(error), { tone: 'error' });
    return { ok: false, error };
  }
}

/* ------------------------------------------------------------------ alerts */
export const getAlerts = () => get('/api/alerts');
export const getAlertEngine = () => get('/api/alerts/engine');
export const getChannels = () => get('/api/alerts/channels');
export const getQuotes = () => get('/api/markets/quotes');
export const saveAlert = (draft) => post('/api/alerts', draft);
export const updateAlert = (id, patch) => put(`/api/alerts/${encodeURIComponent(id)}`, patch);
export const deleteAlert = (id) => del(`/api/alerts/${encodeURIComponent(id)}`);
export const clearAlerts = () => del('/api/alerts');
export const checkTargets = () => post('/api/alerts/check', {});
export const testSound = () => post('/api/alerts/test-sound', {});
export const getTriggered = () => get('/api/alerts/triggered');
export const clearTriggered = () => del('/api/alerts/triggered');

/* ---------------------------------------------------------------- settings */
export const getSettings = () => get('/api/settings');
export const saveSettings = (patch) => put('/api/settings', patch);
export const saveMessaging = (draft) => put('/api/settings/messaging', draft);
export const testChannel = (channel) => post('/api/settings/messaging/test', { channel });
export const getThemes = async () => (await getSettings()).themes || [];

/* ----------------------------------------------------------- AI providers */
export const getProviders = () => get('/api/ai/providers');
/** Classic saves with POST /api/ai/providers and a body that carries `id`. */
export const saveProvider = (draft) => post('/api/ai/providers', draft);
export const activateProvider = (id) => post('/api/ai/providers/activate', { id });
/** A named credential is activated and removed by its own id. */
export const activateKey = (keyId) => post('/api/ai/providers/activate', { keyId });
export const removeKey = (keyId) => del(`/api/ai/providers/${encodeURIComponent(keyId)}`);
export const testProvider = (id) => post('/api/ai/providers/test', { id });
export const removeProvider = (id) => del(`/api/ai/providers/${encodeURIComponent(id)}`);

/* -------------------------------------------------------------- AI skills */
export const getSkills = () => get('/api/ai/skills');
export const saveSkill = (draft) => post('/api/ai/skills', draft);
export const deleteSkill = (id) => del(`/api/ai/skills/${encodeURIComponent(id)}`);

/* ------------------------------------------------------------- AI console */
export const getThread = (skillId) => get(`/api/ai/threads/${encodeURIComponent(skillId)}`);
export const postChat = (body) => post('/api/ai/chat', body);
export const clearThread = (skillId) => del(`/api/ai/threads/${encodeURIComponent(skillId)}`);
export const clearMessages = () => del('/api/ai/messages');
export const exportAi = () => get('/api/ai/export');

/* ---------------------------------------------------------------- journal */
export const getTrades = (params = {}) => get('/api/journal/trades' + query(params));
export const getStats = (params = {}) => get('/api/journal/stats' + query(params));
export const getFolders = () => get('/api/journal/folders');
export const getStrategies = () => get('/api/journal/strategies');
export const getPairs = () => get('/api/markets/hidden');
export const saveTrade = (payload) => post('/api/journal/trades', payload);
export const updateTrade = (id, payload) => put(`/api/journal/trades/${encodeURIComponent(id)}`, payload);
export const deleteTrade = (id) => del(`/api/journal/trades/${encodeURIComponent(id)}`);
export const duplicateTrade = (id) => post(`/api/journal/trades/${encodeURIComponent(id)}/duplicate`);
export const createFolder = (name) => post('/api/journal/folders', { name });
export const deleteFolder = (id) => del(`/api/journal/folders/${encodeURIComponent(id)}`);
export const createStrategy = (name) => post('/api/journal/strategies', { name });
export const deleteStrategy = (name) => del(`/api/journal/strategies/${encodeURIComponent(name)}`);
export const importJournal = (document) => post('/api/journal/import', document);
export const getJournalExport = (journal = '') => api.text('/api/journal/export' + query({ journal }));
export const clearTrades = () => del('/api/journal/trades');

/* ---------------------------------------------------------------- markets */
export const getChart = () => get('/api/markets/chart');
export const getMarketPairs = () => get('/api/markets/pairs');
export const getSkins = () => get('/api/markets/skins');
export const getCandleThemes = () => get('/api/markets/candle-themes');
export const getPanes = () => get('/api/markets/panes');
export const getDrawings = (params) => get('/api/markets/drawings' + query(params));
export const openChart = (body) => post('/api/markets/chart/open', body);
export const setPaneLayout = (id) => post('/api/markets/panes/layout', { layout: id });
export const openPane = (body) => post('/api/markets/panes/open', body);
export const refreshMarkets = () => post('/api/markets/refresh', {});
export const setSkin = (id) => put('/api/markets/skin', { id });
export const setBackground = (choice) => put('/api/markets/background', choice);
export const setCandles = (patch) => put('/api/markets/candles', patch);
export const setDrawings = (body) => put('/api/markets/drawings', body);
export const setHiddenPairs = (pairs) => put('/api/markets/hidden', { pairs });
export const getJournalPairs = () => get('/api/journal/pairs');
export const runIndicator = (payload) => post('/api/indicators/run', payload);

/* ----------------------------------------------------- historical backtest */
export const getHistory = (symbol) => get(`/api/markets/history?symbol=${encodeURIComponent(symbol)}`);
export const getHistoryProgress = (symbol) => get(`/api/markets/history/progress?symbol=${encodeURIComponent(symbol)}`);
export const controlHistory = (body) => post('/api/markets/history', body);

/* -------------------------------------------------------------- indicators */
export const getAttached = (params = {}) => get('/api/indicators/chart' + query(params));
export const getLibrary = () => get('/api/indicators/library');
export const getScript = (id) => get(`/api/indicators/library/${encodeURIComponent(id)}`);
export const getAttachmentDetail = (id) => get(`/api/indicators/chart/${encodeURIComponent(id)}`);
export const getCompatibility = () => get('/api/indicators/compatibility');
export const attachIndicator = (body) => post('/api/indicators/chart', body);
export const updateAttachment = (id, patch) => put(`/api/indicators/chart/${encodeURIComponent(id)}`, patch);
export const hideAttachment = (id, body) => put(`/api/indicators/chart/${encodeURIComponent(id)}/hidden`, body);
export const detachIndicator = (id) => del(`/api/indicators/chart/${encodeURIComponent(id)}`);
export const saveScript = (body) => post('/api/indicators/library', body);
export const updateScript = (id, patch) => put(`/api/indicators/library/${encodeURIComponent(id)}`, patch);
export const deleteScript = (id) => del(`/api/indicators/library/${encodeURIComponent(id)}`);

/* --------------------------------------------------------------- checklist */
export const getChecklist = () => get('/api/checklist');
export const saveChecklist = (body) => put('/api/checklist', body);

/* -------------------------------------------------------------------- news */
export const getNews = (params = {}, options) => get('/api/news/events' + query(params), options);
export const getNewsCountries = () => get('/api/news/countries');
export const getSessions = () => get('/api/sessions');

/* ------------------------------------------------------------------ inbox */
export const getInbox = () => get('/api/inbox');
export const markInboxRead = (ids) => post('/api/inbox/read', ids ? { ids } : { all: true });
export const clearInbox = () => del('/api/inbox');

/* ---------------------------------------------------------------- feedback */
export const sendFeedback = (body) => post('/api/feedback', body);

/* ------------------------------------------------------- server / desktop */
export const getStatus = () => get('/api/status');
export const getDevices = () => get('/api/devices');
export const getAppInfo = () => get('/api/app/info');
export const newPairingCode = () => post('/api/remote/pairing-code', {});
export const readPairingCode = () => get('/api/remote/pairing-code');
export const stopServer = () => post('/api/remote/stop', {});
export const setHostname = (hostname) => put('/api/remote/hostname', { hostname });
export const revokeDevice = (id) => del(`/api/devices/${encodeURIComponent(id)}`);
export const revokeAllDevices = () => del('/api/devices');

/* ------------------------------------------------------------ capabilities */
export const getFeatures = () => get('/api/features');
