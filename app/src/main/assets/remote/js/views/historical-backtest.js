import { downloadFraction, downloadRing } from '../download-progress.js';
import {api} from '../api.js';
import {button, el, field, modal} from '../ui.js';
import {aggregateHistory, mergeAggregated, mergeReplayBars, advanceHistoryTrade} from '../historical-simulation.js';
import {
  REPLAY_STEP_MS, DAY_MS,
  minutesForInterval, intervalForMinutes, labelForMinutes, nextSpeed, normalizeMinutes,
  lastCompleteDay, rangeMonths, DOWNLOAD_SENTENCE,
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
export function openHistoricalBacktest(openedSymbol, host = null) {
  /**
   * The instrument this panel replays. It starts as the symbol the chart was on
   * and is switchable: the picker is how this panel reaches the 60+ instruments
   * Dukascopy publishes, including every one TradingView does not quote — the
   * same catalogue and the same rows the bento sheet and the phone show.
   */
  let symbol = openedSymbol;
  let instruments = [];
  /** What the dialog heading names: the symbol it opened on, then the picked code. */
  let titleSymbol = openedSymbol;
  let downloadMonth = 0, downloadMonths = 0, downloadRatio = null;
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
  /** The provider's first published day (YYYY-MM-DD, UTC−5): the window's floor. */
  let providerSince = '';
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
    const day = d.getUTCDate();
    d.setUTCDate(1);
    d.setUTCMonth(d.getUTCMonth() + months);
    const last = new Date(Date.UTC(d.getUTCFullYear(), d.getUTCMonth() + 1, 0)).getUTCDate();
    d.setUTCDate(Math.min(day, last));
    return d.getTime() + 5 * 3600_000;
  };
  const lookbackMonths = 1;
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

  // The journal's automatic timeframe capture asks for other-timeframe candles.
  // The answer is exactly what paint() shows for that timeframe: the aggregated
  // lookback for the chosen start plus the revealed M1 tape — never live, never
  // bars the replay has not revealed.
  if (host) {
    host.candlesAt = async (minutes) => {
      if (!started) return [];
      const m = normalizeMinutes(minutes);
      const aggregated = aggregateHistory(bars, m);
      let cached = contextCache.get(m);
      if (!cached) {
        const data = await request('context', { before: startMs, lookbackMonths, timeframeMinutes: m });
        cached = {
          context: Array.isArray(data.context) ? data.context : [],
          contextStart: Number(data.contextStart || startMs),
        };
        contextCache.set(m, cached);
      }
      return mergeAggregated(cached.context, aggregated);
    };
  }
  const message = el('p', { class: 'history-status', role: 'status', text: 'Checking history on the phone…' });
  const note = el('p', { class: 'history-note', text: 'Dukascopy bid M1 · fixed UTC−5 · simulated trades only. Every instrument Dukascopy publishes can be replayed here, whether the live rail carries it or not. History is stored on the phone; the live chart and alerts are separate.' });
  const indexWarning = el('p', { class: 'history-warning', hidden: true, text: 'This index CFD is from a different provider than the live chart; quotes and contract details differ.' });
  const rangeNote = el('p', { class: 'history-note', hidden: true });
  // Empty until the archive is known: a prompt that opens on 2000-01-01 asks for
  // the whole catalogue. `refreshAvailability` seeds it like bento and the phone.
  // Provider code (`XAUUSD`) once the phone has resolved the symbol; the picker is
  // bound to codes, never to the live-symbol spelling.
  const instrument = field({ label: 'Instrument · Dukascopy', options: [[openedSymbol, 'Reading the catalogue…']], onChange: (code) => switchInstrument(code) });
  const date = field({ label: 'Start date (YYYY-MM-DD, UTC−5)', type: 'date' });
  const time = field({ label: 'Start time (HH:MM, UTC−5)', value: '00:00', type: 'time' });
  const endDate = field({ label: 'End date (inclusive, UTC−5)', type: 'date' });

  const request = (action, extra = {}) => api.post('/api/markets/history', { symbol, action, ...extra });

  /** The catalogue, with the same three markers the phone and bento show. */
  async function loadInstruments() {
    try {
      const data = await api.get('/api/markets/history/instruments');
      const rows = Array.isArray(data?.instruments) ? data.instruments : [];
      if (disposed || !rows.length) return;
      instruments = rows;
      paintInstruments();
    } catch { /* the notice keeps working on the current symbol */ }
  }

  function paintInstruments() {
    if (!instruments.length) return;
    const selected = providerSymbol || symbol;
    instrument.input.replaceChildren(...instruments.map((item) => el('option', {
      value: item.code,
      text: `${item.label} · ${item.code}`
        + (item.liveSymbol ? '' : ' · replay only')
        + (item.available ? '' : ' · no bars yet'),
    })));
    if (instruments.some((item) => item.code === selected)) instrument.input.value = selected;
  }

  /**
   * Switches the panel to another provider instrument.
   *
   * A running replay belongs to the instrument it revealed, so it is closed first.
   * The dates are cleared and re-seeded from the new archive: a range that exists
   * for one instrument must never be silently applied to another.
   */
  function switchInstrument(code) {
    const next = String(code || '').trim();
    if (!next || next === symbol) { paintInstruments(); return; }
    if (started) exitReplay();
    symbol = next;
    providerSymbol = '';
    available = false;
    oldestMs = 0;
    lastMs = 0;
    providerSince = '';
    date.input.value = '';
    endDate.input.value = '';
    titleSymbol = next;
    paintTitle();
    setMessage(`Instrument set to ${next}. Checking its history on the phone…`);
    syncDownloadButton();
    paint();
    // `keepMessage` so the answer to "what did I just pick?" is not overwritten by
    // the generic availability line; the message itself is finished below.
    refreshAvailability({ keepMessage: true }).then(() => {
      paintInstruments();
      if (disposed) return;
      setMessage(available
        ? `Instrument set to ${next}. Local history ready. Choose a start and end date.`
        : `Instrument set to ${next}. No history on this phone yet.`);
    }).catch((error) => setMessage(error.message));
  }
  function setMessage(text) {
    if (disposed) return;
    message.replaceChildren(...(downloading ? [downloadRing(el, downloadRatio)] : []), document.createTextNode(text));
  }

  async function pollDownloadProgress() {
    if (!downloading || stopDownload || disposed) return;
    try {
      const polledMonth = downloadMonth;
      const state = await api.get(`/api/markets/history/progress?symbol=${encodeURIComponent(symbol)}`);
      if (polledMonth === downloadMonth && downloading && !stopDownload && !disposed && state.active) {
        downloadRatio = downloadFraction(downloadMonth, downloadMonths, state.completed, state.total);
        setMessage(state.message || 'Downloading archive…');
      }
    } catch { /* the period request remains authoritative */ }
    if (downloading && !stopDownload && !disposed) progressTimer = window.setTimeout(pollDownloadProgress, 1000);
  }

  // ------------------------------------------------------------- the overlay
  const progressBar = el('div', { class: 'chart-replay__progress' }, el('i', { class: 'chart-replay__fill', style: { width: '0%' } }));
  const stamp = el('span', { class: 'chart-replay__stamp', text: '—' });
  const percent = el('span', { class: 'chart-replay__percent', text: '0%' });
  const title = el('span', { class: 'chart-replay__title', text: 'REPLAY · 1M' });
  const gapNote = el('p', { class: 'chart-replay__gap', hidden: true, text: 'A stop or target may have been hit inside the gap; continuing assumes the next open.' });
  const overlay = el('div', { class: 'chart-replay', role: 'group', 'aria-label': 'Historical replay controls', hidden: true });

  const playButton = button('Play', { variant: 'red', onClick: () => togglePlay() });
  playButton.classList.add('chart-replay-play');
  playButton.setAttribute('aria-label', 'Play or pause replay');
  const nextButton = button('+1 candle', { variant: 'ghost', onClick: () => advance().then(() => paint()) });
  const speedButton = button('Speed 1×', { variant: 'ghost', onClick: () => { speed = nextSpeed(speed); paint(); } });
  // Only visible against an open gap — frozen until the tape offers the next bucket.
  const gapButton = button('Continue across gap', { variant: 'red', onClick: () => advance(true).then(() => paint()) });
  gapButton.hidden = true;
  // The same send-to-journal the chart rail offers — reachable from the replay.
  const journalButton = button('Journal', { variant: 'ghost', icon: 'image', title: 'Send to journal · fills session and time for you', onClick: () => host?.onSendToJournal?.() });
  const exitButton = button('Exit', { variant: 'ghost', onClick: () => exitReplay() });

  overlay.append(
    el('div', { class: 'chart-replay__head' }, title, stamp, percent),
    progressBar,
    el('div', { class: 'history-row' }, playButton, nextButton, speedButton, gapButton, journalButton, exitButton),
    gapNote,
    el('details', { class: 'chart-replay__status' }, el('summary', { text: 'Status' }), message),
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
    const last = bars[bars.length - 1] || visible[visible.length - 1];
    // Progress measures the replay from the chosen start, not the lookback.
    const span = sessionEnd && sessionStart ? sessionEnd - sessionStart : 0;
    const ratio = span > 0 && last ? Math.max(0, Math.min(1, (last.t - sessionStart) / span)) : 0;
    host.paint({
      // The phone answers with the provider code (XAUUSD); prefer it so the chart
      // is titled exactly like the archive it is showing.
      symbol: `DUKASCOPY:${providerSymbol || symbol}`,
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
    if (!bars.length) return;
  }

  function utcMinus5(ms) {
    return new Date(ms - 5 * 3600000).toISOString().slice(0, 16).replace('T', ' ');
  }

  async function refreshAvailability({ keepMessage = false } = {}) {
    const info = await api.get(`/api/markets/history?symbol=${encodeURIComponent(symbol)}`);
    if (disposed) return;
    historySupported = true;
    available = info.available;
    if (info.symbol) providerSymbol = info.symbol;
    oldestMs = Number(info.first) || 0;
    lastMs = Number(info.last) || 0;
    indexWarning.hidden = !info.differentFeed;
    providerSince = /^\d{4}-\d{2}-\d{2}$/.test(String(info.since || '')) ? String(info.since) : '';
    if (!keepMessage) setMessage(available ? 'Local history ready. Choose a start and end date.' : 'No history on this phone yet. Download periods below.');
    // This is an archive downloader as well as a replay picker, so the calendar is
    // bounded by the provider's lifetime, not by the phone's current cache. It used
    // to be clamped to `oldestMs…lastMs` — a one-year cache then trapped the fields
    // in that year, Download could only answer "Nothing new", and a start the
    // archive could have served was refused before it was ever fetched. The bento
    // sheet and the phone's prompts bound the same window; the wording matches too.
    const applyWindow = () => {
      const earliest = providerSince || (oldestMs ? utcMinus5Day(oldestMs) : '2000-01-01');
      const latest = lastCompleteDay();
      date.input.min = earliest;
      date.input.max = latest;
      if (date.input.value && date.input.value < earliest) date.input.value = earliest;
      if (date.input.value && date.input.value > latest) date.input.value = latest;
      rangeNote.textContent = `Dukascopy dates ${earliest}–${latest} (UTC−5). Saved history through ${lastMs ? utcMinus5Day(lastMs) : 'none'}; download any missing range before opening replay.`;
      rangeNote.hidden = false;
      endDate.input.min = earliest;
      endDate.input.max = latest;
      if (!endDate.input.value || endDate.input.value > latest) endDate.input.value = latest;
      if (endDate.input.value < earliest) endDate.input.value = earliest;
      // An untouched prompt opens on the newest start that can be replayed right
      // now: the day before the reserved day, or the newest complete day when
      // nothing is stored. Seeding `max` made a fresh panel refuse its own default
      // (the final day stays on the live chart); seeding `min` asked the provider
      // for its whole archive on the first Download tap.
      if (!date.input.value) {
        const newest = lastMs ? utcMinus5Day(reservedDayStart(lastMs) - DAY_MS) : latest;
        date.input.value = newest < earliest ? earliest : newest;
        // The end follows it: a fresh panel offers a one-day session at the newest
        // moment that can be replayed, not a range running to yesterday. The two
        // fields are what Download spans and what Start asks for, and anything past
        // the archive's own reserved day is clamped behind the trader's back.
        endDate.input.value = date.input.value;
      }
      if (date.input.value > endDate.input.value) endDate.input.value = date.input.value;
      syncDownloadButton();
    };
    applyWindow();
    // Availability is what enables the start button; refresh it here or it stays
    // disabled until some later repaint happens to run.
    syncDownloadButton();
    paint();
  }

  // -------------------------------------------------------------- download
  const download = button('Download range', { onClick: () => runDownload() });

  /**
   * Downloads the months covering the chosen start→end range — nothing else.
   *
   * The old button downloaded every month the catalogue has, from the feed's
   * first month in 2003 to today, because it asked the phone for the whole
   * `periods` list. The phone and bento only ever fetch the two date fields, so
   * the classic panel fetched ~280 months where the other surfaces fetched one.
   *
   * `monthsOverride` is what Start replay passes: the calendar spans the whole
   * archive, so a session can need months the two fields do not cover (its own
   * lookback context). Answers whether anything new was saved.
   */
  async function runDownload(monthsOverride = null) {
    if (downloading) {
      stopDownload = true;
      window.clearTimeout(progressTimer);
      syncDownloadButton();
      setMessage('Stopping the month in flight on the phone…');
      // The phone owns the socket: a browser cannot abort its own request, so the
      // run stops where it is instead of finishing the month in silence.
      request('cancel').catch(() => { /* the progress poll still reports the stop */ });
      return false;
    }
    const months = Array.isArray(monthsOverride) && monthsOverride.length
      ? monthsOverride : rangeMonths(date.input.value, endDate.input.value || date.input.value);
    if (!months.length) { setMessage('Choose a start date and an end date on or after it.'); return false; }
    downloading = true;
    downloadMonth = 0; downloadMonths = months.length; downloadRatio = null;
    stopDownload = false;
    syncDownloadButton();
    progressTimer = window.setTimeout(pollDownloadProgress, 250);
    try {
      setMessage(`Requesting ${months.length} month${months.length === 1 ? '' : 's'} from Dukascopy…`);
      let imported = 0;
      const missing = [];
      for (let i = 0; i < months.length && !stopDownload && !disposed; i++) {
        downloadMonth = i; downloadRatio = null;
        setMessage(`Downloading ${i + 1}/${months.length} · ${months[i]}…`);
        const result = await request('download', { period: months[i] });
        imported += Number(result?.imported) || 0;
        missing.push(...(Array.isArray(result?.missing) ? result.missing : []));
        if (Number(result?.imported) > 0) available = true;
        paint();
      }
      if (!disposed) setMessage(stopDownload
        ? 'Download stopped; completed days kept.'
        : missing.length
          ? `Downloaded ${imported} day${imported === 1 ? '' : 's'}. Dukascopy had no file for ${missing.length} day${missing.length === 1 ? '' : 's'} (${missing.slice(0, 4).join(', ')}${missing.length > 4 ? '…' : ''}).`
          : !imported ? 'Nothing new: every day of this range is already saved.'
            : `History ready · ${imported} day${imported === 1 ? '' : 's'} saved. Choose a start date and time.`);
      return imported > 0;
    } catch (e) {
      // A failed month can still have committed the days before it.
      try { available = (await api.get(`/api/markets/history?symbol=${encodeURIComponent(symbol)}`)).available; } catch { /* keep the last answer */ }
      setMessage(`${e.message}. Saved days are kept; retry to resume.`);
      return false;
    } finally {
      downloading = false;
      message.querySelector('.download-ring')?.remove();
      setMessage(message.textContent);
      window.clearTimeout(progressTimer);
      progressTimer = null;
      // Refresh both archive bounds after a completed or partial download.
      busy = true; syncDownloadButton();
      if (!disposed) {
        try { await refreshAvailability({ keepMessage: true }); }
        catch { /* keep the completion/error message and last known bounds */ }
      }
      busy = false; syncDownloadButton(); paint();
    }
  }

  function syncDownloadButton() {
    download.querySelector('span').textContent = stopDownload && downloading ? 'Stopping…' : downloading ? 'Stop download' : 'Download range';
    open.disabled = !available || busy || downloading || running || !!position || started || Boolean(date.input.min && date.input.max && date.input.min > date.input.max);
    download.disabled = (stopDownload && downloading) || (busy && !downloading);
    // Switching instruments mid-download would file the days against another
    // symbol, so the picker locks for the duration.
    instrument.input.disabled = downloading || (busy && !downloading);
  }

  // ----------------------------------------------------------------- replay
  const open = button('Start replay', {
    onClick: async () => {
      if (busy) return;
      const start = Date.parse(`${date.input.value}T${time.input.value || '00:00'}:00-05:00`);
      if (!Number.isFinite(start)) { setMessage('Choose a valid start date and time.'); return; }
      const months = lookbackMonths;
      const endExclusive = Date.parse(`${endDate.input.value}T00:00:00-05:00`) + DAY_MS;
      if (!Number.isFinite(endExclusive) || endExclusive <= start || endDate.input.value < date.input.value ||
          (endDate.input.min && endDate.input.value < endDate.input.min) || (endDate.input.max && endDate.input.value > endDate.input.max)) {
        setMessage('Choose an end date on or after the start, within the available history.'); return;
      }
      // The calendar spans the provider's whole archive, so the chosen session can
      // sit outside the phone's cache. Start therefore fetches that range and its
      // lookback context first — a date from another year is replayable at once,
      // exactly like the bento sheet's Open and the phone's `openWithArchive`.
      // `contextFloor`, not `contextStart`: that name is the session's own mutable
      // context anchor further down, and shadowing it made the assignment after
      // `open` returned throw "Assignment to constant variable".
      const contextFloor = calendarMonths(reservedDayStart(start), -months);
      const contextStartDay = utcMinus5Day(contextFloor);
      const downloadFrom = providerSince && contextStartDay < providerSince ? providerSince : contextStartDay;
      const contextMissing = !oldestMs || oldestMs > contextFloor;
      const replayDateMissing = !available || !lastMs || start >= reservedDayStart(lastMs) || start < oldestMs - 4 * DAY_MS;
      if (contextMissing || replayDateMissing) {
        await runDownload(rangeMonths(downloadFrom, endDate.input.value || date.input.value));
        if (disposed) return;
      }
      if (!available || !oldestMs) {
        setMessage(`No Dukascopy bars for ${symbol} on ${date.input.value}. Check the date and the instrument.`); return;
      }
      // Whatever date the user picks, it must carry its months of prior data.
      if (oldestMs > contextFloor) {
        setMessage(`That date needs ${months} months of earlier history. Download the months before ${date.input.value} too.`);
        return;
      }
      // The reserved day stays on the live chart; the replay never starts on it.
      if (lastMs && start >= reservedDayStart(lastMs)) {
        setMessage(`Our data runs through ${utcMinus5Day(lastMs)} (UTC−5); the backtest can start up to ${utcMinus5Day(reservedDayStart(lastMs) - DAY_MS)} — the final day stays on the chart.`);
        return;
      }
      busy = true;
      syncDownloadButton();
      try {
        const data = await request('open', {
          date: date.input.value,
          time: time.input.value || '00:00',
          lookbackMonths,
          timeframeMinutes: timeframe,
          endExclusive,
        });
        if (!data.found) {
          setMessage(data.reason === 'no-data-for-date'
            ? `No bars for ${date.input.value}. Pick a trading day, or download the months around it.`
            : data.reason === 'reserved-day'
              ? 'That start is inside the newest downloaded day; pick an earlier start.'
              : 'No downloaded bars at or after this start.');
          return;
        }
        if (data.symbol) providerSymbol = data.symbol;
        // `candles` is the revealed tip at the chosen moment; `context` is months
        // of earlier history already aggregated to the selected timeframe.
        const newest = lastMs || Number(data.end) || 0;
        const ceiling = Math.min(endExclusive, newest ? reservedDayStart(newest) : Number.MAX_SAFE_INTEGER);
        const seed = (Array.isArray(data.candles) ? data.candles : []).filter((bar) => Number(bar.t) < ceiling);
        bars = seed.slice(0, REPLAY_SEED_BARS);
        if (!bars.length) { setMessage('No replayable bars remain before the final reserved day.'); return; }
        context = Array.isArray(data.context) ? data.context : [];
        startMs = Number(data.start || bars[0]?.t || 0);
        contextStart = Number(data.contextStart || context[0]?.t || startMs);
        sessionStart = startMs;
        sessionEnd = ceiling;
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

  function pauseAtReplayGap() {
    pendingGap = true; running = false; gapButton.hidden = false;
    setMessage('Gap before the next candle. The outcome inside it is unknown: close now or continue under an assumption.');
  }
  async function advance(allowGap = false, steps = 1) {
    if (busy || !bars.length || disposed) return false;
    // However long the session plays, the reserved day is never revealed.
    if (bars[bars.length - 1].t >= sessionEnd) {
      running = false;
      setMessage('End of the selected replay period.');
      paint();
      return false;
    }
    busy = true;
    try {
      const previous = bars[bars.length - 1];
      // During Play the phone ships the whole speed burst in one response,
      // so speed is real speed, not a half-second HTTP handshake per candle.
      const data = await request('next', {
        after: previous.t,
        timeframeMinutes: timeframe,
        positionOpen: !!position,
        allowGap,
        steps,
        endExclusive: sessionEnd,
      });
      if (disposed) return false;
      const hitGap = Boolean(data.gap);
      if (!data.found && !hitGap) { running = false; setMessage('End of downloaded history.'); return false; }
      const chunk = (Array.isArray(data.candles) ? data.candles : []).filter((bar) => bar.t < sessionEnd);
      if (!chunk.length) {
        if (hitGap) pauseAtReplayGap();
        else { running = false; setMessage('End of the selected replay period.'); }
        return false;
      }
      // Aggregate real minutes only. A fabricated tail can conceal the next gap.
      const fresh = chunk.filter((bar) => bar.t > previous.t);
      if (!fresh.length) {
        if (hitGap) pauseAtReplayGap();
        else { running = false; setMessage('End of downloaded history.'); }
        return false;
      }
      if (allowGap && pendingGap && position) uncertain = true;
      let prior = previous, hadGap = false;
      const expectedStep = 60000; // The response carries M1 bars even at higher chart timeframes.
      for (const bar of fresh) {
        const gap = bar.t - prior.t > expectedStep;
        if (gap) hadGap = true;
        if (gap && position) uncertain = true;
        if (position) {
          const result = advanceHistoryTrade(position, bar);
          if (result.trade) {
            trades.push(result.trade);
            if (uncertain) uncertainCount++;
            uncertain = false;
            position = null;
            // A candle that spans both the stop and the target is booked as a
            // stop, because a bid bar cannot say which came first. Say so — the
            // alternative is presenting a coin flip as a definite loss.
            setMessage(result.trade.ambiguous
              ? `STOP · ${result.trade.net.toFixed(2)} quote currency — this candle covered both the stop and the target, so the worst case is booked`
              : `${result.trade.reason} · ${result.trade.net.toFixed(2)} quote currency`);
          } else position = result.position;
        }
        prior = bar;
      }
      // Old minutes from a complete bucket are chart context, not new
      // position events. Merge them without duplicating the revealed tape.
      bars = mergeReplayBars(bars, chunk);
      if (hitGap) { pauseAtReplayGap(); return false; }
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

  /**
   * Play / pause.
   *
   * One tick asks for [speed] candles in a single response — the phone ships the
   * burst, so speed is real speed and not one HTTP handshake per candle. The
   * chart then reveals that burst one candle after another (see the staggered
   * reveal in chart.js), which is why high speeds no longer splat a block of
   * candles onto the plot at once.
   *
   * The dwell is measured from the *start* of the tick, so the wait is the
   * remaining part of [REPLAY_STEP_MS] rather than an extra full step on top of
   * a request that already took time. Pausing is immediate: `advance` checks
   * `running` and the timer is cleared on the spot.
   */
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
      const begun = window.performance.now();
      const ok = await advance(false, speed);
      if (!ok || !running || disposed) { running = false; paint(); return; }
      const spent = window.performance.now() - begun;
      timer = window.setTimeout(step, Math.max(0, REPLAY_STEP_MS - spent));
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
    instrument, note, indexWarning, message,
    el('div', { class: 'history-row' }, download),
    el('p', { class: 'history-note', text: DOWNLOAD_SENTENCE }),
    el('div', { class: 'history-row' }, date, time, endDate),
    el('p', { class: 'history-note', text: 'One calendar month of earlier history is included automatically; the end date is inclusive.' }),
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
  // `titleSymbol` changes only when the user picks another instrument, so the panel
  // keeps naming the chart it was opened from until then (the bento sheet does the
  // same by re-rendering its heading).
  const titleNode = dialog.node.querySelector('.modal__head .section-label__text');
  const paintTitle = () => { if (titleNode) titleNode.textContent = `Historical replay · ${titleSymbol}`; };
  dialog.setTimeframe = setTimeframe;
  dialog.getTimeframe = () => intervalForMinutes(timeframe);

  paint();
  syncDownloadButton();
  refreshAvailability().then(loadInstruments).catch((e) => setMessage(e.message));
  return dialog;
}
