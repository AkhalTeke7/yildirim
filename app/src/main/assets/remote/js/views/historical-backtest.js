import {api} from '../api.js';
import {button, el, field, modal} from '../ui.js';
import {aggregateHistory, mergeAggregated, openHistoryTrade, advanceHistoryTrade, closeHistoryTrade} from '../historical-simulation.js';
import {
  REPLAY_LOOKBACK_MONTHS, REPLAY_STEP_MS,
  minutesForInterval, intervalForMinutes, labelForMinutes, clampLookbackMonths, nextSpeed,
} from '../replay-timeframes.js';

/**
 * How many leading bars of the phone's `open` window seed the view. The chart
 * also gets months of aggregated context, so this is only the revealed tip.
 */
export const REPLAY_SEED_BARS = 6;

/**
 * The start prompt for a replay.
 *
 * The replay itself does not live here: it borrows the page's main chart through
 * `host`, so the candles the user already has in front of them are the ones that
 * step forward. This module owns the download, the start time, the lookback and
 * the floating panel; `markets.js` owns the chart, its top timeframes and the
 * live feed.
 */
export function openHistoricalBacktest(symbol, host = null) {
  let disposed = false, downloading = false, stopDownload = false, busy = false, running = false;
  let timer = null, progressTimer = null;
  let historySupported = false, available = false, bars = [], context = [], position = null, trades = [];
  let pendingGap = false, uncertain = false, uncertainCount = 0;
  let timeframe = 1, speed = 1;
  /** Aggregated lookback per timeframe for the current session; the server answers one bucket per candle. */
  const contextCache = new Map();
  let sessionStart = 0, sessionEnd = 0, startMs = 0, contextStart = 0;
  /** Oldest and newest stored bars (UTC ms), 0 = unknown — they set the offer. */
  let oldestMs = 0, lastMs = 0;
  const DAY_MS = 86_400_000;
  // The reserved day (UTC−5): it stays on the live chart; the replay never
  // reveals a bar inside it. All date math below uses the archive's fixed clock.
  const utcMinus5Day = (ms) => new Date(ms - 5 * 3600_000).toISOString().slice(0, 10);
  const reservedDayStart = (ms) => {
    const d = new Date(ms - 5 * 3600_000);
    d.setUTCHours(0, 0, 0, 0);
    return d.getTime() + 5 * 3600_000;
  };
  const calendarMonths = (ms, months) => {
    const d = new Date(ms - 5 * 3600_000);
    d.setUTCMonth(d.getUTCMonth() + months);
    return d.getTime() + 5 * 3600_000;
  };
  let lookbackMonths = REPLAY_LOOKBACK_MONTHS;
  /** Provider code from the phone (`XAUUSD`), used for the chart title. */
  let providerSymbol = '';
  /** True once the chart has been handed over; before that it is still live. */
  let started = false;
  /**
   * The prompt closes when the replay starts, but the replay itself keeps going.
   * Without this flag the prompt's onClose would mark the module disposed and the
   * floating panel would stop responding the moment it appeared.
   */
  let keepRunning = false;

  const message = el('p', { class: 'history-status', role: 'status', text: 'Checking history on the phone…' });
  const note = el('p', { class: 'history-note', text: 'HistData bid M1 · fixed UTC−5 · simulated trades only. History is stored on the phone; the live chart and alerts are separate.' });
  const indexWarning = el('p', { class: 'history-warning', hidden: true, text: 'This index CFD is from a different provider than the live chart; quotes and contract details differ.' });
  // The download advice the user asked for: red and in English.
  const vpnNote = el('p', { class: 'history-warning', role: 'note', text: 'If downloading fails or stalls, turn on a VPN (for example a Europe or US location) and try again. HistData blocks some networks and regions.' });
  const rangeNote = el('p', { class: 'history-note', hidden: true });
  const date = field({ label: 'Start date (YYYY-MM-DD, UTC−5)', value: '2000-01-01', type: 'date' });
  const time = field({ label: 'Start time (HH:MM, UTC−5)', value: '00:00', type: 'time' });
  const lookback = field({ label: 'Months of context before start', value: String(REPLAY_LOOKBACK_MONTHS), type: 'number' });
  const quantity = field({ label: 'Quantity (base units)', value: '1000', type: 'number' });
  const spread = field({ label: 'Spread (price)', value: '0', type: 'number' });
  const fee = field({ label: 'Fee per side', value: '0', type: 'number' });
  const stop = field({ label: 'Stop (optional)', type: 'number' });
  const target = field({ label: 'Target (optional)', type: 'number' });
  const summary = el('div', { class: 'history-summary' });
  const tradeList = el('div', { class: 'history-trades' });

  const request = (action, extra = {}) => api.post('/api/markets/history', { symbol, action, ...extra });
  function setMessage(text) { if (!disposed) message.textContent = text; }

  async function pollDownloadProgress() {
    if (!downloading || disposed) return;
    try {
      const state = await api.get(`/api/markets/history/progress?symbol=${encodeURIComponent(symbol)}`);
      if (downloading && !disposed && state.active && state.message) setMessage(state.message);
    } catch { /* the period request remains authoritative */ }
    if (downloading && !disposed) progressTimer = window.setTimeout(pollDownloadProgress, 1000);
  }

  // ------------------------------------------------------------- the overlay
  const progressBar = el('div', { class: 'chart-replay__progress' }, el('i', { class: 'chart-replay__fill', style: { width: '0%' } }));
  const stamp = el('span', { class: 'chart-replay__stamp', text: '—' });
  const percent = el('span', { class: 'chart-replay__percent', text: '0%' });
  const title = el('span', { class: 'chart-replay__title', text: 'REPLAY · 1M' });
  const gapNote = el('p', { class: 'chart-replay__gap', hidden: true, text: 'A stop or target may have been hit inside the gap; continuing assumes the next open.' });
  // No separate timeframe row: the chart's own top rail is the only selector.
  const details = el('div', { class: 'chart-replay__details', hidden: true },
    el('div', { class: 'history-row' }, ...[]),
    summary, tradeList);
  const overlay = el('div', { class: 'chart-replay', role: 'group', 'aria-label': 'Historical replay controls', hidden: true });

  const playButton = button('Play', { variant: 'red', onClick: () => togglePlay() });
  const nextButton = button('+1 candle', { variant: 'ghost', onClick: () => advance().then(() => paint()) });
  const speedButton = button('Speed 1×', { variant: 'ghost', onClick: () => { speed = nextSpeed(speed); paint(); } });
  const gapButton = button('Continue across gap', { variant: 'red', onClick: () => advance(true).then(() => paint()) });
  const exitButton = button('Exit', { variant: 'ghost', onClick: () => exitReplay() });
  const moreButton = button('More', { variant: 'ghost', onClick: () => { details.hidden = !details.hidden; moreButton.querySelector('span').textContent = details.hidden ? 'More' : 'Less'; } });
  const buy = button('Buy', { variant: 'ghost', onClick: () => trade('LONG') });
  const sell = button('Sell', { variant: 'ghost', onClick: () => trade('SHORT') });
  const closeTrade = button('Close', { variant: 'ghost', onClick: () => { try { closeNow(); } catch (e) { setMessage(e.message); } } });
  details.children[0].replaceChildren(quantity, spread, fee, stop, target);
  details.append(el('div', { class: 'history-row' }, buy, sell, closeTrade));

  overlay.append(
    el('div', { class: 'chart-replay__head' }, title, stamp, percent),
    progressBar,
    el('div', { class: 'history-row' }, playButton, nextButton, speedButton, gapButton, moreButton, exitButton),
    gapNote,
    details,
    message,
  );

  function mountOverlay() {
    if (!host || !host.overlay) return;
    host.overlay.replaceChildren(overlay);
    overlay.hidden = false;
  }

  /** Hand the context and revealed bars to the page's own chart. */
  function paint() {
    if (disposed) return;
    if (!host) return;
    // Before "Start replay" there is nothing to show: the chart still belongs to
    // the live feed, and the progress/controls only make sense for revealed bars.
    if (!bars.length && !context.length && !started) return;
    const visible = mergeAggregated(context, aggregateHistory(bars, timeframe));
    const last = bars.at(-1) || visible.at(-1);
    // Progress measures the replay from the chosen start, not the lookback.
    const span = sessionEnd && sessionStart ? sessionEnd - sessionStart : 0;
    const ratio = span > 0 && last ? Math.max(0, Math.min(1, (last.t - sessionStart) / span)) : 0;
    host.paint({
      // The phone answers with the provider code (XAUUSD); prefer it so the chart
      // is titled exactly like the archive it is showing.
      symbol: `HISTDATA:${providerSymbol || symbol}`,
      interval: intervalForMinutes(timeframe),
      candles: visible,
      replay: true,
      timeframeLabel: `${labelForMinutes(timeframe)} REPLAY`,
    });
    title.textContent = `REPLAY · ${labelForMinutes(timeframe)}`;
    progressBar.firstChild.style.width = `${(ratio * 100).toFixed(1)}%`;
    percent.textContent = `${Math.round(ratio * 100)}%`;
    stamp.textContent = last ? `${utcMinus5(last.t)} · close ${Number(last.c).toFixed(5)}` : '—';
    playButton.querySelector('span').textContent = running ? 'Pause' : 'Play';
    speedButton.querySelector('span').textContent = `Speed ${speed}×`;
    nextButton.disabled = !bars.length || busy || running || pendingGap;
    // Pause must stay tappable while running — that is when it is needed. Only
    // the idle-to-play transition waits for the tape to settle.
    playButton.disabled = !bars.length || pendingGap || (!running && busy);
    gapButton.hidden = !pendingGap;
    gapNote.hidden = !pendingGap;
    buy.disabled = sell.disabled = !bars.length || busy || running || !!position || pendingGap;
    closeTrade.disabled = !position || busy || running;
    if (!bars.length) { summary.textContent = ''; tradeList.replaceChildren(); return; }
    summary.textContent = `${position ? `Open ${position.side} @ ${position.entry}` : 'Flat'} · ${trades.length} trades · net ${trades.reduce((n, t) => n + t.net, 0).toFixed(2)} (quote currency)${uncertainCount || uncertain ? ' · outcomes across gaps are estimates' : ''}`;
    tradeList.replaceChildren(...trades.slice(-5).reverse().map((t) => el('div', { text: `${t.position.side} ${t.position.entry} → ${t.exitPrice} · ${t.reason} · ${t.net.toFixed(2)}` })));
  }

  function utcMinus5(ms) {
    return new Date(ms - 5 * 3600000).toISOString().slice(0, 16).replace('T', ' ');
  }

  async function refreshAvailability() {
    const info = await api.get(`/api/markets/history?symbol=${encodeURIComponent(symbol)}`);
    historySupported = true;
    available = info.available;
    if (info.symbol) providerSymbol = info.symbol;
    oldestMs = Number(info.first) || 0;
    lastMs = Number(info.last) || 0;
    indexWarning.hidden = !info.differentFeed;
    setMessage(available ? 'Local history ready. Choose a start date, time and lookback.' : 'No history on this phone yet.');
    // The backtest never reaches into the reserved day: it stays on the chart.
    // The earliest start carries the chosen months of context, so the picker is
    // clamped to what the archive can serve instead of failing on start.
    const applyWindow = () => {
      if (lastMs) date.input.max = utcMinus5Day(reservedDayStart(lastMs) - DAY_MS);
      else date.input.removeAttribute('max');
      const months = clampLookbackMonths(lookback.input.value);
      if (oldestMs) {
        const earliestMs = calendarMonths(oldestMs, months);
        // The picker speaks UTC−5 calendar days while the guard compares absolute
        // time, so the floor is the first UTC−5 day whose 00:00 is not before the
        // earliest allowed instant — never the UTC−5 date of that instant, which
        // would roll the picker one day too far back.
        const floorDay = new Date(earliestMs - 5 * 3600_000);
        floorDay.setUTCHours(0, 0, 0, 0);
        let floorMs = floorDay.getTime() + 5 * 3600_000;
        if (floorMs < earliestMs) floorMs += DAY_MS;
        const earliest = new Date(floorMs - 5 * 3600_000).toISOString().slice(0, 10);
        date.input.min = earliest;
        if (date.input.value && date.input.value < earliest) date.input.value = earliest;
        const latest = lastMs ? utcMinus5Day(reservedDayStart(lastMs) - DAY_MS) : 'the newest downloaded day';
        rangeNote.textContent = `Data through ${utcMinus5Day(lastMs || oldestMs)} (UTC−5) — the earliest start with ${months} months of context is ${earliest}; pick a start between ${earliest} and ${latest}. The final day stays on the chart.`;
        rangeNote.hidden = false;
      } else {
        date.input.removeAttribute('min');
        if (lastMs) {
          rangeNote.textContent = `Data through ${utcMinus5Day(lastMs)} (UTC−5) — the backtest can start up to ${utcMinus5Day(reservedDayStart(lastMs) - DAY_MS)}; the final day stays on the chart.`;
          rangeNote.hidden = false;
        } else {
          rangeNote.hidden = true;
        }
      }
    };
    applyWindow();
    // Raising the lookback pushes the earliest allowed start further out.
    lookback.input.oninput = applyWindow;
    // Availability is what enables the start button; refresh it here or it stays
    // disabled until some later repaint happens to run.
    syncDownloadButton();
    paint();
  }

  // -------------------------------------------------------------- download
  const download = button('Download history', {
    onClick: async () => {
      if (downloading) {
        stopDownload = true;
        // Do not wait for the phone to notice: re-enable the controls now.
        downloading = false;
        syncDownloadButton();
        setMessage('Stopping after the current period finishes on the phone…');
        return;
      }
      downloading = true;
      stopDownload = false;
      syncDownloadButton();
      progressTimer = window.setTimeout(pollDownloadProgress, 250);
      try {
        setMessage('Requesting available periods from HistData…');
        const { periods } = await request('periods');
        const missing = [];
        for (let i = 0; i < periods.length && !stopDownload && !disposed; i++) {
          setMessage(`Downloading ${i + 1}/${periods.length} · ${periods[i]} (monthly fallback if needed)…`);
          await new Promise((resolve) => window.setTimeout(resolve, 300));
          if (stopDownload || disposed) break;
          const result = await request('download', { period: periods[i] });
          missing.push(...(Array.isArray(result.missing) ? result.missing : []));
          if (result.imported === undefined || result.imported > 0) available = true;
          paint();
        }
        if (!disposed) setMessage(stopDownload
          ? 'Download stopped; completed periods kept.'
          : missing.length ? `History partially downloaded. Unavailable: ${missing.join(', ')}. Retry later.` : 'History download complete. Choose a start date and time.');
      } catch (e) {
        // A failed annual request can have committed individual fallback months.
        try { available = (await api.get(`/api/markets/history?symbol=${encodeURIComponent(symbol)}`)).available; } catch { /* keep the last answer */ }
        setMessage(`${e.message}. Completed periods are kept; retry to resume.`);
      } finally {
        downloading = false;
        window.clearTimeout(progressTimer);
        progressTimer = null;
        syncDownloadButton();
        paint();
      }
    },
  });

  function syncDownloadButton() {
    download.querySelector('span').textContent = downloading ? 'Stop download' : 'Download history';
    open.disabled = !available || busy || downloading || running || !!position || started;
    download.disabled = busy && !downloading;
  }

  // ----------------------------------------------------------------- replay
  const open = button('Start replay', {
    onClick: async () => {
      if (busy) return;
      const start = Date.parse(`${date.input.value}T${time.input.value || '00:00'}:00-05:00`);
      if (!Number.isFinite(start)) { setMessage('Choose a valid start date and time.'); return; }
      // The reserved day stays on the live chart; the replay never starts on it.
      if (lastMs && start >= reservedDayStart(lastMs)) {
        setMessage(`Our data runs through ${utcMinus5Day(lastMs)} (UTC−5); the backtest can start up to ${utcMinus5Day(reservedDayStart(lastMs) - DAY_MS)} — the final day stays on the chart.`);
        return;
      }
      // Whatever date the user picks, it must carry its months of prior data.
      const months = clampLookbackMonths(lookback.input.value);
      if (oldestMs && oldestMs > calendarMonths(start, -months)) {
        setMessage(`That date needs ${months} months of earlier history. The earliest start with that context is ${utcMinus5Day(calendarMonths(oldestMs, months))}.`);
        return;
      }
      lookbackMonths = months;
      busy = true;
      syncDownloadButton();
      try {
        const data = await request('open', {
          date: date.input.value,
          time: time.input.value || '00:00',
          lookbackMonths,
          timeframeMinutes: timeframe,
        });
        if (!data.found) { setMessage('No downloaded bars at or after this start.'); return; }
        if (data.symbol) providerSymbol = data.symbol;
        // `candles` is the revealed tip at the chosen moment; `context` is months
        // of earlier history already aggregated to the selected timeframe.
        const seed = Array.isArray(data.candles) ? data.candles : [];
        bars = seed.slice(0, Math.min(seed.length, REPLAY_SEED_BARS));
        context = Array.isArray(data.context) ? data.context : [];
        startMs = Number(data.start || bars[0]?.t || 0);
        contextStart = Number(data.contextStart || context[0]?.t || startMs);
        sessionStart = startMs;
        sessionEnd = Math.min(Number(data.end || bars.at(-1)?.t || 0), lastMs ? reservedDayStart(lastMs) : Number.MAX_SAFE_INTEGER);
        position = null; trades = []; pendingGap = false; uncertain = false; uncertainCount = 0;
        contextCache.clear();
        contextCache.set(timeframe, { context, contextStart });
        started = true;
        setMessage(`Replay ready · ${context.length} context candles · one ${labelForMinutes(timeframe)} candle per step. Use the chart's top timeframes.`);
        mountOverlay();
        paint();
        // Closing the prompt must not tear down the replay that just started, so
        // mark the panel as handed over before the dialog's onClose runs.
        keepRunning = true;
        dialog.close();
        host?.enter?.();
      } catch (e) {
        setMessage(e.message);
      } finally {
        // Always releases the controls, even when the request threw or was cut off.
        busy = false;
        syncDownloadButton();
        paint();
      }
    },
  });

  async function advance(allowGap = false) {
    if (busy || !bars.length || disposed) return false;
    // However long the session plays, the reserved day is never revealed.
    if (bars.at(-1).t >= sessionEnd) {
      running = false;
      setMessage('End of the offered history — the newest downloaded day stays on the chart.');
      paint();
      return false;
    }
    busy = true;
    paint();
    try {
      const previous = bars.at(-1);
      const data = await request('next', {
        after: previous.t,
        timeframeMinutes: timeframe,
        positionOpen: !!position,
        allowGap,
      });
      if (disposed) return false;
      if (data.gap) {
        pendingGap = true; running = false;
        setMessage('Gap before the next candle. The outcome inside it is unknown: close now or continue under an assumption.');
        return false;
      }
      if (!data.found) { running = false; setMessage('End of downloaded history.'); return false; }
      const chunk = (Array.isArray(data.candles) ? data.candles : []).filter((bar) => bar.t < sessionEnd);
      if (!chunk.length) { running = false; setMessage('End of the offered history — the newest downloaded day stays on the chart.'); return false; }
      let prior = previous, hadGap = false;
      for (const bar of chunk) {
        const gap = bar.t - prior.t > 60000;
        if (gap) hadGap = true;
        if (gap && position) uncertain = true;
        if (position) {
          const result = advanceHistoryTrade(position, bar);
          if (result.trade) {
            trades.push(result.trade);
            if (uncertain) uncertainCount++;
            uncertain = false;
            position = null;
            setMessage(`${result.trade.reason} · ${result.trade.net.toFixed(2)} quote currency`);
          } else position = result.position;
        }
        prior = bar;
      }
      bars = bars.concat(chunk);
      pendingGap = false;
      if (hadGap) setMessage('Data gap before this candle; no missing bars were fabricated.');
      return true;
    } catch (e) {
      setMessage(e.message);
      return false;
    } finally {
      busy = false;
      paint();
    }
  }

  function togglePlay() {
    if (running) {
      running = false;
      window.clearTimeout(timer);
      timer = null;
      paint();
      return;
    }
    running = true;
    paint();
    const step = async () => {
      if (!running || disposed) return;
      for (let i = 0; i < speed; i++) {
        const ok = await advance();
        if (!ok || !running || disposed) { running = false; paint(); return; }
      }
      timer = window.setTimeout(step, REPLAY_STEP_MS);
    };
    step();
  }

  /** The main chart's timeframes call this; no second selector is mounted. */
  async function setTimeframe(value) {
    if (busy) return;
    const minutes = minutesForInterval(value);
    if (minutes === timeframe) { paint(); return; }
    if (running) { running = false; window.clearTimeout(timer); timer = null; }
    if (!started) { timeframe = minutes; paint(); return; }
    const cached = contextCache.get(minutes);
    if (cached) {
      // Already aggregated for this exact start and lookback — switching back is free.
      timeframe = minutes;
      context = cached.context;
      contextStart = cached.contextStart;
      sessionStart = startMs;
      paint();
      return;
    }
    // Keep the old timeframe on screen until its replacement context arrives;
    // mixing old M1 context with a new 1H bucket would draw out-of-order bars.
    busy = true;
    paint();
    try {
      const data = await request('context', {
        before: startMs,
        lookbackMonths,
        timeframeMinutes: minutes,
      });
      if (disposed) return;
      timeframe = minutes;
      context = Array.isArray(data.context) ? data.context : [];
      contextStart = Number(data.contextStart || startMs);
      contextCache.set(minutes, { context, contextStart });
      sessionStart = startMs;
    } catch (e) {
      setMessage(e.message);
    } finally {
      busy = false;
      paint();
    }
  }

  function trade(side) {
    try {
      const opt = (input) => (input.input.value.trim() === '' ? null : Number(input.input.value));
      if ([quantity, spread, fee].some((f) => f.input.value.trim() === '')) throw new Error('Enter quantity, spread and fee.');
      position = openHistoryTrade(side, bars.at(-1), Number(quantity.input.value), opt(stop), opt(target), Number(spread.input.value), Number(fee.input.value));
      uncertain = false;
      setMessage(`${side} opened at ${position.entry}`);
      paint();
    } catch (e) { setMessage(e.message); }
  }

  function closeNow() {
    const result = closeHistoryTrade(position, bars.at(-1));
    trades.push(result);
    if (uncertain) uncertainCount++;
    position = null;
    uncertain = false;
    pendingGap = false;
    setMessage(`Closed · ${result.net.toFixed(2)} quote currency`);
    paint();
  }

  function exitReplay() {
    started = false;
    keepRunning = false;
    running = false;
    window.clearTimeout(timer);
    timer = null;
    bars = []; context = [];
    position = null;
    trades = [];
    pendingGap = false;
    sessionStart = 0; sessionEnd = 0; startMs = 0; contextStart = 0;
    contextCache.clear();
    overlay.hidden = true;
    overlay.remove();
    host?.exit?.();
    dialog.close();
  }

  const body = el('div', { class: 'history-panel' },
    note, indexWarning, vpnNote, message,
    el('div', { class: 'history-row' }, download),
    el('p', { class: 'history-note', text: 'Keep this panel open while downloading. Stopping or closing the panel stops future periods; an in-flight period may finish on the phone. Completed periods are retained.' }),
    el('div', { class: 'history-row' }, date, time, lookback),
    rangeNote,
    open,
    el('p', { class: 'history-note', text: 'The replay runs on the main chart behind this panel. Its own top timeframe selector drives the replay; Play, +1 candle, Speed and Exit live in the floating controls over the candles.' }));

  const dialog = modal({
    title: `Historical replay · ${symbol}`,
    body,
    onClose: () => {
      if (keepRunning && started) return;
      disposed = true;
      started = false;
      stopDownload = true;
      running = false;
      window.clearTimeout(timer);
      window.clearTimeout(progressTimer);
      if (overlay.isConnected) { overlay.hidden = true; }
    },
  });
  dialog.node.querySelector('.modal').classList.add('modal--history');
  dialog.setTimeframe = setTimeframe;
  dialog.getTimeframe = () => intervalForMinutes(timeframe);

  paint();
  syncDownloadButton();
  refreshAvailability().catch((e) => setMessage(e.message));
  return dialog;
}
