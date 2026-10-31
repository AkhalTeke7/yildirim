/** Three dossier analysis views. Numbers come from the phone's analyzeJournal, not a second calculator. */
import { api, query } from './api.js';
import { button, el, field, fmt, mono, pill, render, state, meter } from './ui.js';
export function createAnalysis(root, { trades, strategies, onBack, onTrade, bus }) {
  let page = 'Overview', pair = '', outcome = '', strategy = '', search = '';
  const now = new Date();
  let month = `${now.getFullYear()}-${String(now.getMonth() + 1).padStart(2, '0')}`, selected = null, stats = null;
  let disposed = false, generation = 0;
  const content = el('div', { class: 'analysis-content' });
  const tabs = el('div', { class: 'analysis-tabs', role: 'tablist' });
  const count = pill(`${trades.length} trades`);
  const filters = el('div', { class: 'analysis-filters' });
  const panel = (title, ...children) => el('section', { class: 'analysis-card' }, title ? mono(title) : null, children);
  const signed = (n) => n == null ? '—' : fmt.signed(n);
  const decimal = (n) => n == null ? '—' : Number(n).toFixed(2);
  const tone = (n) => Number(n) < 0 ? 'down' : Number(n) > 0 ? 'up' : '';
  const value = (n, suffix = '') => el('strong', { class: `analysis-value ${tone(n)}`, text: `${signed(n)}${suffix}` });
  const dateOf = (t) => t.journalDate || new Date(t.createdAt).toISOString().slice(0, 10);
  const rows = () => trades.filter((t) => (!pair || t.pair === pair) && (!outcome || t.outcome === outcome) && (!strategy || (t.strategies || [t.strategy]).includes(strategy)) && (!search || `${t.pair} ${t.note || ''} ${t.tags || ''} ${(t.strategies || [t.strategy]).join(' ')}`.toLowerCase().includes(search.toLowerCase())));
  function filter(label, options, current, update) {
    return field({ label, value: current, options: [['', `All ${label.toLowerCase()}`], ...options.map((s) => [s, s])], onChange: (v) => { update(v); selected = null; load(); } });
  }
  render(filters, filter('Pairs', [...new Set(trades.map((t) => t.pair))], pair, (v) => { pair = v; }), filter('Outcomes', ['WIN', 'LOSS', 'BE'], outcome, (v) => { outcome = v; }), filter('Strategies', strategies, strategy, (v) => { strategy = v; }),
    el('details', { class: 'analysis-search' }, el('summary', { text: 'Search' }), field({ label: 'Search notes or tags', onInput: (v) => { search = v; load(); } })));
  render(root, el('div', { class: 'analysis-workspace' },
    el('header', { class: 'analysis-heading' }, button('Back to journal', { variant: 'quiet', onClick: onBack }), el('div', {}, mono('JOURNAL'), el('h1', { text: 'Analyze' })), count), tabs, filters, content));
  function renderTabs() {
    render(tabs, ['Overview', 'Calendar', 'Breakdown'].map((name) => el('button', { type: 'button', role: 'tab', 'aria-selected': String(name === page), class: name === page ? 'active' : '', text: name, onClick: () => { page = name; renderTabs(); paint(); } })));
  }
  async function load() {
    const ticket = ++generation;
    stats = null;
    render(content, state({ title: 'Loading analysis', spin: true }));
    try {
      const payload = await api.get(`/api/journal/stats${query({ pair, outcome, strategy, search })}`);
      if (disposed || ticket !== generation) return;
      stats = payload;
      count.textContent = `${payload.totalTrades ?? rows().length} trades`;
      paint();
    } catch (error) { if (!disposed && ticket === generation) render(content, state({ title: 'Could not load analysis', text: error.message, action: button('Retry', { onClick: load }) })); }
  }
  function curve(values) {
    const svg = document.createElementNS('http://www.w3.org/2000/svg', 'svg');
    svg.setAttribute('viewBox', '0 0 600 150'); svg.setAttribute('role', 'img'); svg.setAttribute('aria-label', 'Cumulative trade PnL equity curve');
    const data = [0, ...(values || [])], low = Math.min(...data), high = Math.max(...data), span = high - low || 1;
    const points = data.map((n, i) => `${10 + i / Math.max(1, data.length - 1) * 580},${140 - (n - low) / span * 125}`).join(' ');
    const line = document.createElementNS(svg.namespaceURI, 'polyline'); line.setAttribute('points', points); line.setAttribute('fill', 'none'); line.setAttribute('stroke', 'currentColor'); line.setAttribute('stroke-width', '3'); svg.append(line); return svg;
  }
  function kpi(title, text, detail, color = '') { return panel(title, el('strong', { class: `analysis-value ${color}`, text }), mono(detail)); }
  function overview() {
    const s = stats, total = (s.wins || 0) + (s.losses || 0) + (s.breakeven || 0);
    const win = total ? s.wins / total * 100 : 0, loss = total ? s.losses / total * 100 : 0;
    const donut = el('div', { class: 'analysis-donut', style: { background: `conic-gradient(var(--up) ${win}%, var(--red) ${win}% ${win + loss}%, var(--dim) ${win + loss}%)` } }, el('div', {}, el('strong', { text: String(total) }), mono('TRADES')));
    const mix = el('div', { class: 'analysis-mix' }, donut, el('div', { class: 'stack' }, [['Wins', s.wins], ['Losses', s.losses], ['Break-even', s.breakeven]].map(([label, n]) => mono(`${label}   ${n || 0}   ${total ? Math.round(n / total * 100) : 0}%`))));
    const directions = panel('LONG / SHORT', ...[['Long', s.longCount, s.longWinRate], ['Short', s.shortCount, s.shortWinRate]].map(([label, n, wr]) => el('div', {}, mono(`${label} · ${n || 0} trades · ${wr == null ? '—' : wr + '%'} win`), meter((wr || 0) / 100, 'up'))));
    render(content, el('section', { class: 'analysis-hero' }, mono('NET RESULT · ALL TIME'), value(s.net, ' USD'), curve(s.equity), mono('EQUITY CURVE · OLDEST TO NEWEST')),
      el('div', { class: 'analysis-kpis' }, kpi('WIN RATE', s.winRate == null ? '—' : `${s.winRate}%`, `${s.wins || 0}W · ${s.losses || 0}L · ${s.breakeven || 0}BE`), kpi('PROFIT FACTOR', s.profitFactor == null ? (s.grossProfit > 0 ? '∞' : '—') : decimal(s.profitFactor), `${signed(s.grossProfit)} won · ${signed(s.grossLoss == null ? null : -Math.abs(s.grossLoss))} lost`), kpi('EXPECTANCY', signed(s.expectancy), 'USD per trade', tone(s.expectancy)), kpi('AVG WIN / LOSS', s.averageLoss ? `${decimal(Math.abs(s.averageWin / s.averageLoss))}×` : '—', `${signed(s.averageWin)} / ${signed(s.averageLoss)}`)),
      panel('OUTCOMES', mix), directions, el('div', { class: 'analysis-kpis' }, ...[['BEST TRADE', s.best], ['WORST TRADE', s.worst]].map(([label, trade]) => panel(label, value(trade?.pnl), mono(trade ? `${trade.pair} · ${trade.date}` : 'No trades')))));
  }
  function pnlBars(title, buckets = []) {
    const max = Math.max(1, ...buckets.map((b) => Math.abs(b.pnl)));
    return panel(title, !buckets.length ? mono('No trades in filter') : buckets.slice().sort((a, b) => b.pnl - a.pnl).map((b) => el('div', { class: 'analysis-bucket' }, el('div', { class: 'row' }, mono(`${b.label} · ${b.count} trades · ${b.wins}W ${b.losses}L`), value(b.pnl)), el('div', { class: 'analysis-track' }, el('span', { style: { width: `${Math.abs(b.pnl) / max * 50}%`, marginLeft: b.pnl < 0 ? `${50 - Math.abs(b.pnl) / max * 50}%` : '50%', background: b.pnl < 0 ? 'var(--red)' : 'var(--up)' } })))));
  }
  function barChart(title, entries) {
    const max = Math.max(1, ...entries.map((b) => Math.abs(b.n)));
    return panel(title, el('div', { class: 'analysis-bars' }, entries.map((b) => el('div', {}, mono(String(b.n)), el('span', { style: { height: `${Math.abs(b.n) / max * 100}px`, background: b.n < 0 ? 'var(--red)' : 'var(--up)' } }), mono(b.label)))));
  }
  function breakdown() {
    const s = stats;
    const expanded = (s.outcomeStreaks || []).flatMap((run) => Array(Math.min(120, run.count)).fill(run.code)).slice(-120);
    const pnl = rows().map((t) => t.pnlValue).filter((v) => v != null && Number.isFinite(v));
    const min = Math.min(...pnl), max = Math.max(...pnl), step = (max - min) / 8 || 1;
    render(content, pnlBars('PNL BY STRATEGY', s.strategyBuckets), pnlBars('PNL BY PAIR', s.pairBuckets), barChart('WEEKDAY EDGE', (s.weekdayBuckets || []).map((b) => ({ label: b.label, n: b.pnl }))), barChart('PNL DISTRIBUTION · PER TRADE', pnl.length ? (s.histogram || []).map((n, i) => ({ n, label: `${(min + i * step).toFixed(0)}…${(min + (i + 1) * step).toFixed(0)}` })) : []), panel('PNL STREAKS · OLDEST TO NEWEST (LATEST 120)', el('div', { class: 'analysis-streaks' }, expanded.map((code) => el('span', { class: code === 'W' ? 'win' : code === 'L' ? 'loss' : '', text: code }))), mono(`CURRENT ${s.currentStreak || '—'} · BEST WIN RUN ${s.bestWinStreak || 0} · WORST LOSS RUN ${s.worstLossStreak || 0}`)));
  }
  function shift(delta) { const [y, m] = month.split('-').map(Number); const d = new Date(Date.UTC(y, m - 1 + delta, 1)); month = d.toISOString().slice(0, 7); selected = null; calendar(); }
  function calendar() {
    const [y, m] = month.split('-').map(Number), start = new Date(Date.UTC(y, m - 1, 1));
    const days = (stats.daily || []).filter((d) => d.date.startsWith(month)), byDay = new Map(days.map((d) => [d.date, d]));
    const best = days.slice().sort((a, b) => b.pnl - a.pnl)[0];
    const grid = el('div', { class: 'analysis-calendar' });
    ['MON', 'TUE', 'WED', 'THU', 'FRI', 'SAT', 'SUN'].forEach((name) => grid.append(mono(name)));
    for (let i = 0; i < (start.getUTCDay() + 6) % 7; i++) grid.append(el('span'));
    for (let day = 1; day <= new Date(Date.UTC(y, m, 0)).getUTCDate(); day++) {
      const key = `${month}-${String(day).padStart(2, '0')}`, data = byDay.get(key);
      grid.append(el('button', { type: 'button', disabled: !data, 'aria-label': `${key}: ${data ? signed(data.pnl) + ' USD' : 'no trades'}`, 'aria-pressed': String(selected === key), class: `${data ? data.pnl > 0 ? 'win' : data.pnl < 0 ? 'loss' : 'flat' : ''}${selected === key ? ' selected' : ''}`, onClick: () => { selected = selected === key ? null : key; calendar(); } }, el('span', { text: String(day) }), data ? el('strong', { text: data.pnl === 0 ? '0' : fmt.signed(data.pnl, 0) }) : null));
    }
    const shown = rows().filter((t) => selected ? dateOf(t) === selected : dateOf(t).startsWith(month));
    render(content, el('div', { class: 'analysis-month' }, button('Previous month', { variant: 'quiet', onClick: () => shift(-1) }), el('h2', { text: start.toLocaleDateString('en-US', { month: 'long', year: 'numeric', timeZone: 'UTC' }) }), button('Next month', { variant: 'quiet', onClick: () => shift(1) })),
      el('div', { class: 'analysis-hero analysis-month-stats' }, ...[['NET', signed(days.reduce((n, d) => n + d.pnl, 0))], ['GREEN', days.filter((d) => d.pnl > 0).length], ['RED', days.filter((d) => d.pnl < 0).length], ['BEST DAY', best?.date.slice(5) || '—']].map(([label, text]) => el('div', {}, mono(label), el('strong', { text: String(text) })))), panel(null, grid, mono('Profit · Loss · Outlined = selected')),
      panel(`${selected || month} · ${shown.length} trades`, !shown.length ? mono('No trades for this selection') : shown.map((t) => el('button', { class: 'analysis-day-trade', type: 'button', onClick: () => onTrade(t) }, el('div', {}, el('strong', { text: t.pair }), mono(`${t.direction} · ${(t.strategies || [t.strategy]).join(' · ')}`)), el('div', {}, value(t.pnlValue), pill(t.outcome))))));
  }
  function paint() { if (!stats || disposed) return; if (page === 'Overview') overview(); else if (page === 'Calendar') calendar(); else breakdown(); }

  renderTabs(); load();
  return { destroy() { disposed = true; generation++; }, refresh(next) { trades = next.trades; strategies = next.strategies; load(); } };
}
