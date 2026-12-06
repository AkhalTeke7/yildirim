import { downloadFraction, downloadRing } from '../download-progress.js';
import { journalPositionVerdict } from '../drawing/journal-position-result.js';
import { chartSlots, dossierContent, journalImageUrl } from './dossier.js';
import { formatRealisedPnl, realisedPnl, tradeOutcome } from '../journal-values.js';
/**
 * Bento's shared flow sheets — Classic's behaviour, drawn with Bento tiles.
 *
 * These are the pieces Classic keeps in its own views/modules: the historical
 * replay, the analysis day sheet, the journal editor, send-to-journal, and the
 * inbox article. Bento does not mount Classic's modals: it uses the same shared
 * logic modules (`replay-timeframes`, `historical-simulation`, `drawing/geometry`,
 * `image-downscale`, `inbox-article.parseArticle`) and the same `/api/*` payloads,
 * then draws the controls in the Bento kit's language.
 */

import {
  api, report, getSessions, getTrades, getFolders, getStrategies, getJournalPairs,
  saveTrade, updateTrade, deleteTrade, createStrategy,
  deleteStrategy, saveSettings, getHistory, getHistoryProgress, controlHistory,
  markInboxRead, clearInbox, getNewsCountries,
} from './actions.js';
import { ADMIN_WORKER_ORIGIN, parseArticle, trackArticleAction, workerImageSrc } from '../views/inbox-article.js';
import {
  CARD_THEMES, DEFAULT_THEME, SHARE_SECTIONS, drawShareCard, loadShareSections, readShareImage,
  saveShareSections, shareChartSrc, shareSectionsObject, shareSlotTimeframe,
} from '../share-card.js';
import { detectTradePlan, isPosition } from '../drawing/geometry.js';
import { captureTimeframeImages } from '../timeframe-capture.js';
import { positionTrace } from '../drawing/position-trace.js';
import { downscaleImage } from '../image-downscale.js';
import { replayPicker } from './replay-picker.js';
import {
  aggregateHistory, mergeAggregated, mergeReplayBars, advanceHistoryTrade, openHistoryTrade, closeHistoryTrade,
} from '../historical-simulation.js';
import { simulationVerdict } from '../replay-simulation.js';
import {
  REPLAY_STEP_MS, REPLAY_SEED_BARS, SUPPORTED_MINUTES,
  MINUTE_MS, minutesForInterval, intervalForMinutes, labelForMinutes,
  nextSpeed, normalizeMinutes, lastCompleteDay, rangeMonths, DOWNLOAD_SENTENCE,
} from '../replay-timeframes.js';
import {
  btn, chip, circleBtn, continuous, crumb, el, eyebrow, flower, hint, icon, input, label, mono, numberTile, openSheet, render,
  scrollRow, select, svgEl, textarea, tickSvg, tile, titleRow, candleChart, bar, toast,
} from './kit.js';

/** A sheet whose body can be repainted without mounting Classic's modal. */
export function bentoSheet(opts = {}) {
  const root = el('div', { class: 'b-stack' });
  const sheet = openSheet({ ...opts, body: root });
  return {
    root, panel: sheet.panel,
    repaint: (...children) => render(root, ...children),
    close: () => sheet.close(),
  };
}

const imageSrc = (value) => /^(?:https?:|data:|blob:)/i.test(String(value || '')) ? value : api.url(value);

function act(ctx, title, call, message, reload) {
  return btn(title, { wide: true, icon: 'check', onClick: async () => {
    const answer = await report(ctx, call, message);
    if (answer.ok) await reload?.();
  } });
}

/* ------------------------------------------------------------- journal editor */

const OUTCOMES = ['WIN', 'LOSS', 'BE', 'OPEN', 'ANALYSIS'];
const DIRECTIONS = ['Long', 'Short', 'Analysis'];
function validDate(value) {
  if (!/^\d{4}-\d{2}-\d{2}$/.test(value)) return false;
  const parsed = new Date(`${value}T00:00:00Z`);
  return Number.isFinite(parsed.getTime()) && parsed.toISOString().slice(0, 10) === value;
}

/**
 * The numbered tinted card every Bento journal surface groups its controls in:
 * the trade editor, the share sheet. The badge is drawn the way the handset
 * draws it — the sheet's silhouette for that drawing with the mark printed on
 * it, not a bare glyph on a rounded square — and only the pair comes from the
 * card's tone, in CSS.
 */
function sendCard(number, tone, glyph, title, ...children) {
  return el('section', { class: `b-send-card b-send-card--${tone} b-send-card--wide` },
    el('div', { class: 'b-send-card__top' }, el('span', { class: 'b-send-card__badge', 'aria-hidden': 'true' }, icon(glyph, 34, { tone: 'quiet' })),
      el('span', { class: 'b-send-card__index', text: number })),
    el('div', { class: 'b-send-card__label', text: title }), ...children);
}

/** Classic's journal editor validation and payload, on a Bento sheet. */
export function openTradeEditorSheet(ctx, trade = null, reload = null, options = {}) {
  // Normalize the implicit legacy slots before removal/reordering: removing the
  // first picture must not silently turn the second picture into the 1M slot.
  const savedImages = chartSlots(trade?.images).map((image, index) => {
    if (!image) return null;
    const ref = typeof image === 'string' ? { src: image } : image;
    // Make an implicit/colliding overflow position explicit: removing an
    // earlier image must not promote an extra chart into an empty 1M/15M/1H slot.
    const slot = index < 3 ? index : (Number.isInteger(ref.slot) && ref.slot >= 3 ? ref.slot : index);
    return { src: ref.src || ref.url || '', url: ref.url || '', caption: ref.caption || '', slot };
  }).filter(Boolean);
  const draft = {
    pair: trade?.pair || '', journalDate: trade?.journalDate || new Date().toISOString().slice(0, 10),
    direction: trade ? (trade.direction ?? '') : 'Long', result: trade ? tradeOutcome(trade) : 'OPEN',
    strategies: (trade?.strategies || []).slice(),
    entry: trade?.entry || '', stop: trade?.stop || '', target: trade?.target || '',
    exit: trade?.exit || '', risk: trade?.risk || '', pnl: trade?.pnl || '', tags: trade?.tags || '',
    note: trade?.note || '', journal: trade?.journal || options.journal || 'live', images: savedImages,
    timeframe: trade?.timeframe || '', entryReason: trade?.entryReason || '',
    exitReason: trade?.exitReason || '', emotion: trade?.emotion || '', mistake: trade?.mistake || '',
  };
  let strategies = [];
  let folders = [];
  let pendingImages = 0;
  let selected = new Set(draft.strategies.length ? draft.strategies
    : String(trade?.strategy || '').split(',').map((name) => name.trim()).filter(Boolean));
  const sheet = bentoSheet({ eyebrow: trade ? 'Edit dossier' : 'New dossier', title: trade?.pair || 'Trade dossier', stack: options.stack });
  sheet.root.classList.add('b-journal-editor');
  const error = el('p', { class: 'b-hint', style: { color: 'var(--rose)' } });
  const strategyRow = el('div', { class: 'b-row b-row--wrap' });
  const imageRow = el('div', { class: 'b-row b-row--wrap' });

  const addImageInput = el('input', { type: 'file', accept: 'image/*', multiple: true, hidden: true });
  const imageLink = input({ label: 'Chart image URL', placeholder: 'https://…' });
  function nextImageSlot() {
    const used = new Set(draft.images.map((image) => image.slot));
    // Slots 0–2 are named timeframes; explicit overflow slots remain stable
    // even if an earlier picture is subsequently removed.
    return [0, 1, 2, 3, 4, 5].find((slot) => !used.has(slot));
  }
  function appendImage(src) {
    draft.images.push({ src, url: '', caption: '', slot: nextImageSlot() });
  }
  addImageInput.addEventListener('change', async () => {
    const files = Array.from(addImageInput.files || []);
    const accepted = files.slice(0, Math.max(0, 6 - draft.images.length - pendingImages));
    if (accepted.length < files.length) error.textContent = 'A dossier can contain up to six images.';
    pendingImages += accepted.length;
    addImageInput.disabled = true;
    for (const file of accepted) {
      try { appendImage(await downscaleImage(file)); }
      catch (e) { error.textContent = e.message; }
      finally { pendingImages--; }
    }
    addImageInput.value = '';
    addImageInput.disabled = false;
    paintImages();
  });
  function addImageLink() {
    const source = imageLink.value.trim();
    if (!/^https?:\/\//i.test(source)) { error.textContent = 'Enter an HTTP or HTTPS image URL.'; return; }
    if (draft.images.length + pendingImages >= 6) { error.textContent = 'A dossier can contain up to six images.'; return; }
    appendImage(source); imageLink.value = ''; error.textContent = ''; paintImages();
  }
  function paintImages() {
    // The remove control is a corner mark on the photo itself, the way a photo
    // grid dismisses one — a pale pill under the caption read as a fourth field
    // of the tile and pushed the caption away from its picture.
    render(imageRow, ...draft.images.map((image, index) => tile({ pad: 'sm', class: 'b-journal-editor-image' },
      el('div', { class: 'b-journal-editor-image__shot' },
        el('img', { src: journalImageUrl(image), alt: image.caption || `Chart ${index + 1}`,
          style: { width: '100%', borderRadius: '10px' } }),
        circleBtn('trash', { size: 'sm', class: 'b-journal-editor-image__remove',
          label: `Remove chart ${index + 1}`,
          onClick: () => { draft.images.splice(index, 1); paintImages(); } })),
      input({ value: image.caption, label: `Caption ${index + 1}`, placeholder: 'Chart caption', maxlength: 120,
        onInput: (value) => { image.caption = value; } }))));
  }
  function paintStrategies() {
    // Deleted catalog entries still belong to older trades and remain editable.
    render(strategyRow, ...[...new Set([...strategies, ...selected])].map((name) => chip(name, {
      active: selected.has(name), onClick: () => {
        if (selected.has(name)) selected.delete(name); else selected.add(name);
        paintStrategies();
      },
    })));
  }
  const directionChoices = DIRECTIONS.includes(draft.direction) ? DIRECTIONS
    : [...DIRECTIONS, { id: draft.direction, label: draft.direction || '—' }];
  const outcomeChoices = OUTCOMES.includes(draft.result) ? OUTCOMES
    : [...OUTCOMES, { id: draft.result, label: draft.result || '—' }];
  const fields = {
    pair: input({ value: draft.pair, label: 'Instrument', onInput: (v) => { draft.pair = v; } }),
    date: input({ value: draft.journalDate, label: 'Date YYYY-MM-DD', mono: true, onInput: (v) => { draft.journalDate = v; } }),
    direction: select(directionChoices, draft.direction, (v) => { draft.direction = v; }, { label: 'Direction', icon: 'posup' }),
    result: select(outcomeChoices, draft.result, (v) => { draft.result = v; }, { label: 'Outcome', icon: 'tick' }),
    // The four levels are the sheet's number tiles: entry on sky, stop on rose,
    // target on mint, exit on lilac — the same four the form-fields sheet prints.
    entry: numberTile({ value: draft.entry, label: 'Entry', icon: 'entry', tone: 'sk', step: 0.5, onInput: (v) => { draft.entry = v; } }),
    stop: numberTile({ value: draft.stop, label: 'Stop', icon: 'stop', tone: 'ro', step: 0.5, onInput: (v) => { draft.stop = v; } }),
    target: numberTile({ value: draft.target, label: 'Target', icon: 'target', tone: 'mi', step: 0.5, onInput: (v) => { draft.target = v; } }),
    exit: numberTile({ value: draft.exit, label: 'Exit', icon: 'exit', tone: 'la', step: 0.5, onInput: (v) => { draft.exit = v; } }),
    risk: input({ value: draft.risk, label: 'Risk', mono: true, onInput: (v) => { draft.risk = v; } }),
    pnl: input({ value: draft.pnl, label: 'P&L', mono: true, onInput: (v) => { draft.pnl = v; } }),
    timeframe: input({ value: draft.timeframe, label: 'Timeframe', placeholder: '15M', onInput: (v) => { draft.timeframe = v; } }),
    tags: input({ value: draft.tags, label: 'Tags', onInput: (v) => { draft.tags = v; } }),
    note: textarea({ value: draft.note, label: 'Notes', onInput: (v) => { draft.note = v; } }),
    entryReason: textarea({ value: draft.entryReason, label: 'Entry reason', onInput: (v) => { draft.entryReason = v; } }),
    exitReason: textarea({ value: draft.exitReason, label: 'Exit reason', onInput: (v) => { draft.exitReason = v; } }),
    emotion: input({ value: draft.emotion, label: 'Emotion', onInput: (v) => { draft.emotion = v; } }),
    mistake: textarea({ value: draft.mistake, label: 'Lesson or mistake', onInput: (v) => { draft.mistake = v; } }),
    journal: select([], draft.journal, (v) => { draft.journal = v; }, { label: 'Journal', ariaLabel: 'Journal folder', icon: 'journal' }),
    quickStrategy: input({ label: 'Quick add strategy', placeholder: 'Breakout' }),
  };
  fields.note.value = draft.note;
  function paintFolders() {
    const choices = new Map([['live', 'Live'], ['backtest', 'Backtest']]);
    folders.forEach((folder) => { if (folder.id) choices.set(String(folder.id), folder.name || folder.id); });
    if (!choices.has(draft.journal)) choices.set(draft.journal, draft.journal);
    // The picker's options belong to the control inside the tile; repainting
    // the tile itself would throw its badge and label away.
    render(fields.journal.inputEl, ...[...choices].map(([id, name]) => el('option', { value: id, text: name })));
    fields.journal.value = draft.journal;
  }
  paintFolders();

  async function save(event) {
    const button = event.currentTarget; // currentTarget is null after the first await.
    error.textContent = '';
    if (!draft.pair.trim()) { error.textContent = 'Enter an instrument'; return; }
    if (!validDate(draft.journalDate)) { error.textContent = 'Enter a valid date in YYYY-MM-DD format'; return; }
    if (!selected.size) { error.textContent = 'Pick at least one strategy'; return; }
    if (pendingImages) { error.textContent = 'Wait for the selected images to finish loading'; return; }
    if (!draft.note.trim() && !draft.images.length) { error.textContent = 'Add notes or at least one chart'; return; }
    button.disabled = true;
    const payload = {
      ...draft, pair: draft.pair.trim(), journalDate: draft.journalDate.trim(), strategies: [...selected],
      images: draft.images.map(({ src, caption, slot }) => ({ src, caption, slot })),
      pnl: draft.pnl.trim(), tags: draft.tags.trim(), note: draft.note.trim(),
    };
    // The phone's partial PUT retains unmodified legacy details verbatim.
    if (trade && draft.direction === (trade.direction ?? '')) delete payload.direction;
    if (trade && draft.result === tradeOutcome(trade)) delete payload.result;
    for (const key of ['timeframe', 'entryReason', 'exitReason', 'emotion', 'mistake']) {
      if (trade && draft[key] === (trade[key] || '')) delete payload[key];
      else payload[key] = draft[key].trim();
    }
    if (!trade) payload.createdAt = Date.now();
    const answer = await report(ctx, () => (trade ? updateTrade(trade.id, payload) : saveTrade(payload)),
      trade ? 'Trade saved' : 'Trade added');
    if (!answer.ok) { button.disabled = false; return; }
    sheet.close();
    await reload?.();
  }

  // New and edited dossiers share the exact same "Send to journal" card
  // language: one numbered set of tinted tiles, the same fields, validation
  // and payload. The chart capture is optional; no chart or result is invented.
  sheet.panel.classList.add('b-send-sheet', 'b-new-trade-sheet');
  sheet.root.classList.add('b-send-journal');
  const card = sendCard;
  const addStrategy = async () => {
    const name = fields.quickStrategy.value.trim(); if (!name) return;
    const answer = await report(ctx, () => createStrategy(name), 'Strategy added');
    if (answer.ok) { strategies.push(name); selected.add(name); fields.quickStrategy.value = ''; paintStrategies(); }
  };
  sheet.repaint(
    el('div', { class: 'b-send-topbar' },
      el('span', { class: 'b-send-topbar__title', text: trade ? 'Edit trade' : 'New trade' }),
      btn('Cancel', { variant: 'ghost', onClick: () => sheet.close() })),
    el('div', { class: 'b-send-grid' },
      card('01', 'blue', 'markets', 'Instrument & date', fields.pair, fields.date, fields.timeframe),
      card('02', 'violet', 'trendUp', 'Trade setup', fields.direction,
        el('div', { class: 'b-grid' }, fields.entry, fields.stop),
        el('div', { class: 'b-grid' }, fields.target, fields.risk)),
      card('03', 'green', 'check', 'Result', fields.result, fields.exit, fields.pnl),
      card('04', 'rose', 'send', 'Send journal to', fields.journal),
      card('05', 'teal', 'dossierStrategy', 'Strategies · pick one or more', strategyRow,
        continuous(fields.quickStrategy, btn('Add', { sm: true, icon: 'plus', onClick: addStrategy }))),
      card('06', 'ink', 'dossierNote', 'Note', fields.note, fields.tags,
        el('details', { class: 'b-journal-editor-details' }, el('summary', { text: 'More trade details' }),
          fields.entryReason, fields.exitReason, fields.emotion, fields.mistake)),
      card('07', 'amber', 'share', 'Photos · up to six', imageRow, addImageInput,
        btn('Add images', { sm: true, variant: 'ghost', onClick: () => addImageInput.click() }),
        continuous(imageLink, btn('Add link', { sm: true, icon: 'plus', onClick: addImageLink })))),
    error,
    el('div', { class: 'b-send-actions' },
      btn('Cancel', { variant: 'ghost', onClick: () => sheet.close() }),
      btn(trade ? 'Save dossier' : 'Pin to journal', { icon: 'check', onClick: save })));
  paintImages();
  paintStrategies();
  Promise.all([
    getStrategies().then((p) => {
      strategies = (p.strategies || []).map((s) => typeof s === 'string' ? s : s.name);
      if (!trade && !selected.size && strategies.length) selected.add(strategies[0]);
      paintStrategies();
    }).catch(() => {}),
    getFolders().then((p) => { folders = p.folders || []; paintFolders(); }).catch(() => {}),
  ]);
  return sheet;
}

/* --------------------------------------------------------- analysis day sheet */

export function openCalendarDaySheet(ctx, date, trades, reload = null) {
  const sheet = bentoSheet({ eyebrow: 'Day dossiers', title: date });
  const rows = () => (trades() || []).filter((trade) => (trade.journalDate || '').slice(0, 10) === date);
  function paint() {
    const list = rows();
    const decided = list.map(realisedPnl).filter((value) => value !== null);
    const net = decided.reduce((sum, value) => sum + value, 0);
    sheet.repaint(
      tile({ tone: 'violet', wide: true, art: 'ab', pad: 'lg' },
        label(`${list.length} trade(s)`),
        el('span', { class: 'b-tile__value', text: `${net >= 0 ? '+' : ''}${net.toFixed(2)}%` }),
        hint(`W ${list.filter((t) => String(t.outcome || t.result).toUpperCase() === 'WIN').length} · L ${list.filter((t) => String(t.outcome || t.result).toUpperCase() === 'LOSS').length}`)),
      ...(list.length ? list.map((trade) => tile({ wide: true, pad: 'lg' },
        el('div', { class: 'b-row b-row--between' },
          el('strong', { class: 'b-tile__value b-tile__value--md', text: trade.pair }),
          mono(trade.outcome || trade.result || 'OPEN')),
        hint(`${trade.strategy || (trade.strategies || []).join(', ')} · ${realisedPnl(trade) === null ? (trade.note || '') : formatRealisedPnl(trade)}`),
        el('div', { class: 'b-row b-row--wrap' },
          btn('View', { sm: true, onClick: () => openTradeDetailSheet(ctx, trade, paint, reload) }),
          btn('Card', { sm: true, variant: 'ghost', onClick: () => openShareCardSheet(ctx, trade) }),
          btn('Edit', { sm: true, variant: 'ghost', onClick: () => openTradeEditorSheet(ctx, trade, async () => { await reload?.(); paint(); }) }),
          btn('Delete', { sm: true, variant: 'quiet', onClick: async () => {
            if (!window.confirm(`Delete ${trade.pair}?`)) return;
            const answer = await report(ctx, () => deleteTrade(trade.id), 'Trade deleted');
            if (answer.ok) { await reload?.(); paint(); }
          } })))) : tile({ wide: true, pad: 'lg' }, label('No trades on this day'))));
  }
  paint();
  return sheet;
}

/** The same dossier and callbacks are used in the handset and desktop overlay. */
export function tradeDetailContent(ctx, trade, { close, reload, refresh, onDeleted, rank, folderName, stack = false } = {}) {
  return dossierContent(trade, {
    rank, folderName, close,
    edit: () => openTradeEditorSheet(ctx, trade, async () => { await reload?.(); await refresh?.(); }, { stack }),
    share: () => openShareCardSheet(ctx, trade, { stack }),
    copy: () => shareTradeText(ctx, trade),
    delete: async () => {
      if (!window.confirm(`Delete ${trade.pair || 'this dossier'}? This cannot be undone.`)) return;
      const answer = await report(ctx, () => deleteTrade(trade.id), 'Dossier deleted');
      if (answer.ok) { close?.(); await onDeleted?.(); await reload?.(); }
    },
  });
}
export function openTradeDetailSheet(ctx, trade, reload = null, pageReload = null, meta = {}) {
  const sheet = bentoSheet({ eyebrow: 'Trade journal', title: trade.pair || 'Dossier', stack: meta.stack, onClose: meta.onClose });
  sheet.panel.classList.add('b-dossier-sheet');
  sheet.panel.setAttribute('aria-label', `Trade dossier ${trade.pair || ''}`);
  sheet.panel.removeAttribute('aria-labelledby');
  let current = trade;
  async function refresh() {
    try {
      const response = await getTrades();
      if (!sheet.panel.isConnected) return;
      const updated = (response.trades || []).find((entry) => String(entry.id) === String(trade.id));
      if (!updated) { sheet.close(); return; }
      current = updated;
      paint();
    } catch (error) {
      ctx.toast(`Could not refresh the dossier: ${error.message}`, { tone: 'error' });
    }
  }
  function paint() {
    const focused = sheet.panel.contains(document.activeElement);
    const focusLabel = focused ? document.activeElement.getAttribute('aria-label') : null;
    sheet.panel.setAttribute('aria-label', `Trade dossier ${current.pair || ''}`);
    sheet.repaint(tradeDetailContent(ctx, current, { rank: meta.getRank?.(current) || meta.rank,
      folderName: meta.getFolderName?.(current) || meta.folderName,
      close: sheet.close, refresh, stack: true,
      reload: async () => { await reload?.(); await pageReload?.(); } }));
    // Refresh replaces the old Edit button. Keep focus inside the modal on its
    // corresponding new control rather than leaving it on the page behind it.
    if (focused) {
      const buttons = [...sheet.panel.querySelectorAll('button:not(:disabled)')]
        .filter((button) => button.getClientRects().length);
      (buttons.find((button) => button.getAttribute('aria-label') === focusLabel) || buttons[0] || sheet.panel)
        .focus({ preventScroll: true });
    }
  }
  paint();
  return sheet;
}

async function shareTradeText(ctx, trade) {
  const result = formatRealisedPnl(trade);
  const text = [
    `${trade.pair || 'Trade'} · ${trade.direction || '—'} · ${trade.outcome || trade.result || ''}`,
    result === '—' ? '' : `Result ${result}`,
    [trade.journalDate, trade.timeframe, trade.journal].filter(Boolean).join(' · '),
    `Entry ${trade.entry || '—'} / Stop ${trade.stop || '—'} / Target ${trade.target || '—'} / Exit ${trade.exit || '—'}`,
    (trade.strategies || []).join(' · ') || trade.strategy || '', trade.tags || '', trade.note || '',
  ].filter(Boolean).join('\n');
  try {
    if (navigator.clipboard?.writeText) {
      await navigator.clipboard.writeText(text);
      ctx.toast('Dossier copied', { tone: 'ok' });
    } else if (navigator.share) await navigator.share({ title: 'Trade dossier', text });
    else throw new Error('Clipboard is unavailable in this browser.');
  } catch (error) {
    if (error.name !== 'AbortError') ctx.toast(error.message, { tone: 'error' });
  }
}

/**
 * The same 1200×934 press as Classic's `openShareCard`, in a Bento sheet.
 * The renderer, presets, theme stocks, canvas export and safe image relay are
 * shared; only the controls and chrome are Bento. No Classic modal is mounted.
 */
export async function openShareCardSheet(ctx, trade, options = {}) {
  const sheet = bentoSheet({ eyebrow: 'JOURNAL / SHARE RESULT', title: 'Trade card', stack: options.stack });
  sheet.panel.classList.add('b-share-sheet');
  const objectUrls = new Set();
  const preview = tile({ wide: true, pad: 'lg' }, hint('Preparing preview…'));
  const error = el('p', { class: 'b-hint', style: { color: 'var(--rose)' } });
  const themeRow = el('div', { class: 'b-share-stocks' });
  const artworkRow = scrollRow();
  const chartRow = el('div', { class: 'b-share-charts' });
  const noArtworkRow = el('div', { class: 'b-share-standalone' });
  const sectionsRow = el('div', { class: 'b-row b-row--wrap' });
  const nameField = input({ label: 'Name on card · optional', placeholder: 'Name on card · optional' });
  let closed = false, version = 0, canvas = null, cleaned = false;
  let theme = DEFAULT_THEME, name = '', artwork = '', chartEntry = null;
  const sections = loadShareSections();
  let artworkEntries = [], chartEntries = [];
  const cleanup = () => {
    if (cleaned) return;
    cleaned = closed = true; version += 1;
    objectUrls.forEach((url) => URL.revokeObjectURL(url));
    objectUrls.clear();
  };
  const originalClose = sheet.close;
  sheet.close = () => { cleanup(); originalClose(); };
  if (typeof MutationObserver === 'function') {
    const observer = new MutationObserver(() => {
      if (!sheet.panel.isConnected) { cleanup(); observer.disconnect(); }
    });
    observer.observe(document.body, { childList: true, subtree: true });
  }
  const choice = (label, src, active, onClick, empty = false) => el('button', {
    class: `b-share-choice${active ? ' b-share-choice--selected' : ''}`, type: 'button',
    'aria-pressed': String(active), onClick,
  },
    empty ? el('span', { class: 'b-share-choice__empty', text: label })
      : el('img', { src: src ? imageSrc(src) : '', alt: label, loading: 'lazy' }),
    el('span', { class: 'b-share-choice__label', text: label }));
  const pill = (label, active, onClick, dot = '') => el('button', {
    class: `b-share-pill${active ? ' b-share-pill--selected' : ''}`, type: 'button',
    'aria-pressed': String(active), onClick,
  },
    dot ? el('span', { class: 'b-share-pill__dot', style: { background: dot } }) : null,
    el('span', { text: label }));
  const exportBlob = () => {
    if (!canvas) throw new Error('Wait for the preview to finish, then try again.');
    return new Promise((resolve, reject) => {
      try {
        canvas.toBlob((blob) => blob ? resolve(blob)
          : reject(new Error('PNG export failed.')), 'image/png');
      } catch {
        reject(new Error('The browser refused to export this card. Pick bundled artwork and a chart attached to the trade.'));
      }
    });
  };
  const saveBlob = (blob) => {
    const url = URL.createObjectURL(blob);
    const link = el('a', { href: url, download: `trade-${trade.id || 'result'}.png` });
    document.body.append(link); link.click(); link.remove();
    window.setTimeout(() => URL.revokeObjectURL(url), 10_000);
  };
  const save = btn('Save image', { sm: true, variant: 'ghost', disabled: true, onClick: async () => {
    try { saveBlob(await exportBlob()); } catch (e) { error.textContent = e.message; }
  } });
  const share = btn('Share PNG', { sm: true, disabled: true, onClick: async () => {
    try {
      const blob = await exportBlob();
      const file = new File([blob], `trade-${trade.id || 'result'}.png`, { type: 'image/png' });
      if (navigator.canShare?.({ files: [file] }) && navigator.share) {
        await navigator.share({ files: [file], title: 'Trade result' });
      } else saveBlob(blob);
    } catch (e) { if (e.name !== 'AbortError') error.textContent = e.message; }
  } });
  const paint = async () => {
    const generation = ++version;
    save.disabled = share.disabled = true;
    error.textContent = '';
    const artworkSource = artwork, chartSource = chartEntry?.src || '', enteredName = name;
    try {
      await Promise.all([
        document.fonts?.load?.('700 64px Fraunces'),
        document.fonts?.load?.('500 14px "JetBrains Mono"'),
        document.fonts?.load?.('400 15px Inter'),
        document.fonts?.load?.('400 15px Vazirmatn'),
      ]).catch(() => {});
      await document.fonts?.ready;
      const [artworkImage, chartImage] = await Promise.all([
        readShareImage(artworkSource ? imageSrc(artworkSource) : '', 'artwork', objectUrls),
        readShareImage(chartSource, 'chart', objectUrls),
      ]);
      if (closed || generation !== version || !sheet.panel.isConnected) return;
      canvas = drawShareCard(el('canvas', { class: 'b-share-canvas', 'aria-label': 'Trade card preview' }), trade, {
        artwork: artworkImage, chart: chartImage, name: enteredName, theme,
        timeframe: chartEntry?.timeframe || '', chartLabel: chartEntry?.caption || '',
        sections: shareSectionsObject(sections),
      });
      render(preview, canvas);
      save.disabled = share.disabled = false;
    } catch (e) {
      if (!closed && generation === version) {
        render(preview, hint('Preview unavailable.'));
        error.textContent = e.message;
      }
    }
  };
  const paintChoices = () => {
    render(themeRow, ...Object.values(CARD_THEMES).map((entry) =>
      pill(entry.label, theme === entry.id, () => { theme = entry.id; paintChoices(); paint(); }, entry.card)));
    render(artworkRow, ...artworkEntries.map((entry) => choice(entry.label, entry.src, artwork === entry.src,
      () => { artwork = entry.src; paintChoices(); paint(); })));
    render(noArtworkRow, pill('No artwork', !artwork,
      () => { artwork = ''; paintChoices(); paint(); }));
    const chartPills = chartEntries.map((entry) => pill(entry.label, chartEntry?.src === entry.src,
      () => { chartEntry = entry; paintChoices(); paint(); }));
    render(chartRow, ...chartPills, pill('No chart', !chartEntry,
      () => { chartEntry = null; paintChoices(); paint(); }));
    // Which journal blocks the card prints is the trader's call; the choice is
    // remembered, so a clean chart-and-result card stays clean next time.
    render(sectionsRow, ...SHARE_SECTIONS.map((entry) => pill(entry.label, sections.has(entry.id),
      () => {
        if (sections.has(entry.id)) sections.delete(entry.id); else sections.add(entry.id);
        saveShareSections(sections); paintChoices(); paint();
      })));
  };
  // The same numbered, tinted cards the journal editor groups its fields in:
  // the sheet is one more Bento surface, not a flat form beside one.
  sheet.repaint(
    preview,
    nameField,
    el('div', { class: 'b-send-grid b-send-grid--stack' },
      sendCard('01', 'violet', 'image', 'Ink artwork · right side', artworkRow, noArtworkRow),
      sendCard('02', 'teal', 'candles', 'Journal chart · bottom', chartRow),
      sendCard('03', 'amber', 'palette', 'Card stock', themeRow),
      sendCard('04', 'ink', 'dossierNote', 'Card sections · printed on the card', sectionsRow)),
    hint('Date, pair, result, PnL, strategies, tags and notes come from the journal. Artwork is bundled offline. Sharing never changes the trade.', 'b-share-note'),
    el('div', { class: 'b-share-actions' }, share, save),
    error);
  nameField.addEventListener('input', () => { name = nameField.value; paint(); });
  try {
    const response = await fetch('/share-presets.json');
    if (!response.ok) throw new Error('Share artwork could not be loaded. Please reopen this sheet.');
    const presets = await response.json();
    if (closed) return sheet;
    artworkEntries = presets.artwork || [];
    const slotLabels = ['01 – 1MIN chart', '02 – 15MIN chart', '03 – 1H chart'];
    chartEntries = (trade.images || []).map((image, index) => ({
      label: image.caption || slotLabels[image.slot ?? index] || `0${index + 1} – chart`,
      timeframe: shareSlotTimeframe(image.slot, index), caption: image.caption || '',
      // A chart stored on the phone is behind the pairing token: the bare path
      // answers 401 and the whole preview failed with "Preview unavailable.".
      src: shareChartSrc(image),
    })).filter((entry) => entry.src);
    artwork = artworkEntries[0]?.src || '';
    chartEntry = chartEntries[0] || null;
    paintChoices();
    await paint();
  } catch (e) {
    if (!closed) { render(preview, hint('Preview unavailable.')); error.textContent = e.message; }
  }
  return sheet;
}

/* -------------------------------------------------------- send to journal */

const pairFromSymbol = (symbol) => String(symbol || '').split(':').pop() || 'XAUUSD';
function formatJournalPrice(value, precision) {
  if (!Number.isFinite(value)) return '—';
  const decimals = Number.isInteger(precision) ? Math.max(2, precision)
    : Math.abs(value) < 10 ? 5 : Math.abs(value) < 1000 ? 3 : 2;
  return Number(value).toFixed(decimals);
}
function snapshotIntervalMs(snapshot) {
  const raw = String(snapshot?.interval || '').toUpperCase();
  const mins = raw.match(/^(\d+)M?$/);
  if (mins) return Number(mins[1]) * 60_000;
  const candles = snapshot?.candles || [];
  return candles.length > 1 ? Math.max(1, candles[candles.length - 1].t - candles[candles.length - 2].t) : 60_000;
}

/** Same plan detection, verdict, attachments and payload as Classic's sheet. */
export function openSendToJournalSheet(ctx, { chart = null, snapshot = null, onSaved = null, simulation = null, timeframeOptions = [], fetchTimeframeCandles = null } = {}) {
  if (!snapshot?.symbol) { ctx.toast('Choose an instrument first', { tone: 'error' }); return null; }
  const drawings = chart?.getDrawings?.() || [];
  const plan = detectTradePlan(drawings);
  const position = drawings.find((drawing) => isPosition(drawing.tool)) || null;
  const verdicts = chart?.getPositionVerdicts?.() || {};
  const noteDrawing = drawings.find((drawing) => String(drawing.note || '').trim());
  const isShort = (plan?.direction || '').toLowerCase() === 'short';
  const stop = Number.isFinite(plan?.stop) ? plan.stop : null;
  const entry = Number.isFinite(plan?.entry) ? plan.entry : null;
  const target = Number.isFinite(plan?.target) ? plan.target : null;
  const ratio = Number.isFinite(plan?.riskReward) ? plan.riskReward : null;
  const number = (value) => formatJournalPrice(value, snapshot.precision);
  let verdict = journalPositionVerdict(drawings, verdicts);
  if (!verdict && snapshot.replay === true && entry && target && stop) {
    const labelled = drawings.filter((d) => String(d?.note || '').trim() && Number.isFinite(d.t1))
      .map((d) => (Number.isFinite(d.t2) ? Math.min(d.t1, d.t2) : d.t1));
    const planStart = labelled.length ? Math.min(...labelled) : snapshot.candles?.[0]?.t;
    const barMs = snapshotIntervalMs(snapshot);
    if (Number.isFinite(planStart) && barMs > 0) verdict = positionTrace(snapshot.candles, planStart, entry, target, stop, barMs);
  }
  const decided = !!verdict && verdict.closed && verdict.outcome !== 'open';
  const decidedResult = !decided ? null : verdict.outcome === 'stop' ? 'LOSS'
    : verdict.outcome === 'target' ? 'WIN'
      : Number(verdict.rMultiple) < 0 ? 'LOSS' : Number(verdict.rMultiple) > 0 ? 'WIN' : 'BE';
  // Several boxes that have only partly closed: the closed ones keep their R and
  // the entry stays OPEN until the rest close.
  const partial = verdict?.outcome === 'partial' ? verdict : null;
  const signedR = (value) => `${value >= 0 ? '+' : ''}${value.toFixed(2)}R`;
  const hasPlan = !!(plan && (entry != null || target != null || stop != null));
  // The replay settled this trade itself (`advanceHistoryTrade`), so the sheet
  // quotes that verdict instead of tracing a drawing: a stop that was touched
  // files as LOSS/STOPPED, never as an entry that still calls itself OPEN.
  const simVerdict = simulationVerdict(simulation);
  const simPercent = simVerdict && simVerdict.percent != null
    ? `${simVerdict.percent >= 0 ? '+' : ''}${simVerdict.percent.toFixed(2)}%` : '';
  const simLabel = !simVerdict ? '' : simVerdict.open ? 'OPEN'
    : simVerdict.outcome === 'stop' ? 'STOPPED'
      : simVerdict.outcome === 'target' ? 'TARGET HIT' : 'CLOSED';
  const simulated = !simVerdict ? null : {
    direction: simVerdict.direction, entry: simVerdict.entry, stop: simVerdict.stop,
    target: simVerdict.target, exit: simVerdict.exit, result: simVerdict.result,
    pnl: simVerdict.open ? '' : simPercent,
    value: simVerdict.open ? 'OPEN' : simPercent ? `${simLabel} · ${simPercent}` : simLabel,
    detail: simVerdict.open
      ? 'Still open at the newest revealed candle; its stop and target are untouched.'
      : `${simLabel}${simVerdict.exit ? ` @ ${number(Number(simVerdict.exit))}` : ''} — settled on the revealed replay candles${simVerdict.ambiguous ? '; both levels touched, conservative STOP' : ''}${simVerdict.uncertain ? ' · crossed a data gap' : ''}.`,
  };
  const captured = chart?.toImageDataUrl?.() || null;
  // The ALSO CAPTURE timeframes share the five-extra slot budget with photos.
  const tfPicked = new Set();
  const tfRow = el('div', { class: 'b-row b-row--wrap' });
  const extraBudget = () => Math.max(0, 5 - extraImages.length - tfPicked.size);
  function paintTimeframes() {
    render(tfRow, ...timeframeOptions.map((option) => chip(option.label, {
      active: tfPicked.has(option.interval),
      onClick: () => {
        if (tfPicked.has(option.interval)) tfPicked.delete(option.interval);
        else if (extraBudget() > 0) tfPicked.add(option.interval);
        else error.textContent = 'Up to 5 extra photos and timeframes.';
        paintTimeframes();
      },
    })));
  }
  const sheet = bentoSheet({ chart: ctx.chartSheets === true, eyebrow: 'Send to journal', title: snapshot.symbol, onClose: ctx.onChartSheetClose });
  sheet.panel.classList.add('b-send-sheet');
  sheet.root.classList.add('b-send-journal');
  const error = el('p', { class: 'b-hint', style: { color: 'var(--rose)' } });
  const note = textarea({ value: noteDrawing?.note || '', label: 'Note', class: 'b-send-note__field', onInput: () => {} });
  const chosen = new Set();
  const extraImages = [];
  const strategyRow = el('div', { class: 'b-row b-row--wrap' });
  const journalRow = el('div', { class: 'b-row b-row--wrap' });
  const attachmentRow = el('div', { class: 'b-row b-row--wrap' });
  let journalSel = snapshot.replay === true ? 'backtest' : 'live';
  let folders = [];
  let known = [];
  const attachInput = el('input', { type: 'file', accept: 'image/*', multiple: true, hidden: true });
  async function addAttachmentFiles(files) {
    const images = Array.from(files || []).filter((file) => file && (!file.type || file.type.startsWith('image/')));
    const budget = extraBudget();
    if (!images.length) {
      error.textContent = 'No image found — paste an image or choose a photo.';
      return;
    }
    if (!budget) {
      error.textContent = 'Up to 5 extra photos and timeframes.';
      return;
    }
    error.textContent = '';
    for (const file of images.slice(0, budget)) {
      try { extraImages.push(await downscaleImage(file)); } catch (e) { error.textContent = e.message; }
    }
    if (images.length > budget) error.textContent = 'Up to 5 extra photos and timeframes.';
    paintAttachments();
  }
  function pasteAttachment(event) {
    const files = Array.from(event.clipboardData?.items || [])
      .filter((item) => item.kind === 'file' && item.type.startsWith('image/'))
      .map((item) => item.getAsFile())
      .filter(Boolean);
    event.preventDefault();
    if (!files.length) {
      error.textContent = 'No image found — copy an image, then paste it in the + box.';
      return;
    }
    void addAttachmentFiles(files);
  }
  function newAttachmentTarget() {
    const target = el('div', {
      class: 'b-send-attach', role: 'button', tabindex: '0', contenteditable: 'true', spellcheck: 'false',
      'aria-label': 'Add a photo: paste an image or click to choose',
      title: 'Paste an image here, or click to choose a photo',
    }, icon('plus', 22, { bare: true }));
    target.addEventListener('click', () => attachInput.click());
    target.addEventListener('keydown', (event) => {
      if (event.key === 'Enter' || event.key === ' ') {
        event.preventDefault();
        attachInput.click();
      }
    });
    target.addEventListener('paste', pasteAttachment);
    return target;
  }
  attachInput.addEventListener('change', () => {
    const files = Array.from(attachInput.files || []);
    attachInput.value = '';
    if (files.length) void addAttachmentFiles(files);
  });
  function paintAttachments() {
    const previews = extraImages.map((src, index) => tile({ pad: 'sm' },
      el('img', { src, alt: `Attachment ${index + 1}`, style: { width: '100%', borderRadius: '10px' } }),
      btn('Remove', { sm: true, variant: 'quiet', onClick: () => { extraImages.splice(index, 1); paintAttachments(); } })));
    render(attachmentRow, ...previews, extraBudget() > 0 ? newAttachmentTarget() : null);
  }
  function paintStrategies() {
    render(strategyRow, ...known.map((name) => chip(name, {
      active: chosen.has(name), onClick: () => {
        if (chosen.has(name)) chosen.delete(name); else chosen.add(name);
        paintStrategies();
      },
    })), !known.length ? hint('No strategies saved yet — add one in the journal.') : null);
  }
  function paintJournals() {
    const list = folders.length ? folders : [{ id: 'live', name: 'Live' }, { id: 'backtest', name: 'Backtest' }];
    render(journalRow, ...list.map((entry) => chip(entry.name, {
      active: journalSel === entry.id, onClick: () => { journalSel = entry.id; paintJournals(); },
    })));
  }
  async function save(event) {
    const button = event.currentTarget; // currentTarget is null after the first await.
    button.disabled = true;
    error.textContent = 'Filing…';
    try {
      const [sessions] = await Promise.all([getSessions().catch(() => null)]);
      const strategies = chosen.size ? [...chosen] : known.slice(0, 1);
      const stamp = sessions?.now || 'Closed';
      const now = new Date();
      const date = `${now.getFullYear()}-${String(now.getMonth() + 1).padStart(2, '0')}-${String(now.getDate()).padStart(2, '0')}`;
      const time = `${String(now.getHours()).padStart(2, '0')}:${String(now.getMinutes()).padStart(2, '0')}`;
      const typed = note.value.trim();
      // The automatic timeframe pictures — rendered offscreen with the chart's tools.
      let tfImages = [];
      const skippedTimeframes = [];
      if (tfPicked.size && typeof fetchTimeframeCandles === 'function') {
        error.textContent = `Rendering ${tfPicked.size} timeframe${tfPicked.size > 1 ? 's' : ''}…`;
        tfImages = await captureTimeframeImages({
          chart,
          snapshot,
          picked: timeframeOptions.filter((option) => tfPicked.has(option.interval)),
          fetchCandles: fetchTimeframeCandles,
          onSkipped: (label) => skippedTimeframes.push(label),
        });
      }
      const payload = {
        pair: snapshot.pair || pairFromSymbol(snapshot.symbol), journalDate: date,
        direction: hasPlan ? (isShort ? 'Short' : 'Long') : 'Analysis',
        result: decided ? decidedResult : hasPlan ? 'OPEN' : 'ANALYSIS',
        entry: entry != null ? number(entry) : '', exit: decided && Number.isFinite(verdict.price) ? number(verdict.price) : '',
        target: target != null ? number(target) : '',
        pnl: decided && Number.isFinite(verdict.rMultiple)
          ? `${verdict.rMultiple >= 0 ? '+' : ''}${verdict.rMultiple.toFixed(2)}%` : '',
        risk: ratio ? `1:${ratio.toFixed(2)}` : '', stop: stop != null ? number(stop) : '',
        // Every position box of a multi-position entry, with what each one already
        // decided — the phone settles the entry from all of them.
        boxes: verdict?.combined && Array.isArray(verdict.boxes) ? verdict.boxes : undefined,
        timeframe: snapshot.intervalLabel || snapshot.interval || '',
        note: typed ? `${typed}\n${stamp} · ${time}` : `${stamp} · ${time}`,
        tags: hasPlan ? `chart,${isShort ? 'Short' : 'Long'}` : 'chart,analysis', strategies,
        journal: journalSel,
        images: [...(captured ? [{ src: captured, caption: snapshot.intervalLabel || '', slot: 0 }] : []),
          ...[
            ...extraImages.map((src, index) => ({ src, caption: `Attachment ${index + 1}`, slot: index + 1 })),
            ...tfImages,
          ].slice(0, 5).map((ref, index) => ({ ...ref, slot: index + 1 }))],
        createdAt: Date.now(),
        ...(simulated ? {
          direction: simulated.direction, entry: simulated.entry, stop: simulated.stop,
          target: simulated.target, exit: simulated.exit, result: simulated.result, pnl: simulated.pnl,
          journal: 'backtest', tags: 'replay,simulated',
          note: `${typed}\nSIMULATED ONLY · ${simulation.position.quantity} units · spread ${simulation.position.spread} · fee ${simulation.position.fee} per side\nNet ${simulation.net.toFixed(2)} quote currency${simVerdict.open ? '' : ` · ${simVerdict.reason}`}${simulation.ambiguous ? ' · ambiguous candle, conservative STOP' : ''}${simulation.uncertain ? ' · crossed a data gap; outcome uncertain' : ''}`,
        } : {}),
      };
      const saved = await saveTrade(payload);
      sheet.close();
      const shortfall = skippedTimeframes.length || (tfPicked.size - tfImages.length);
      // Name the timeframe that was dropped: "1 timeframe could not be rendered"
      // left the trader with no idea whether it was the one they had picked.
      const missing = skippedTimeframes.length ? ` (${skippedTimeframes.join(', ')})` : '';
      ctx.toast(`Pinned to journal · ${stamp}${shortfall > 0 ? ` · ${shortfall} timeframe${shortfall > 1 ? 's' : ''} could not be rendered${missing}` : ''}`, { tone: 'ok' });
      await onSaved?.(saved);
    } catch (e) {
      error.textContent = e.message || 'Could not file the entry';
      button.disabled = false;
    }
  }
  // The reference uses numbered, coloured Bento cards; keep its badge helper in
  // this sheet's scope (the trade editor has a separate local copy).
  const sendBadge = (glyph) => icon(glyph, 34, { tone: 'quiet' });
  function sendCard(number, tone, glyph, title, wide, ...children) {
    return el('section', { class: `b-send-card b-send-card--${tone}${wide ? ' b-send-card--wide' : ''}` },
      el('div', { class: 'b-send-card__top' },
        el('span', { class: 'b-send-card__badge', 'aria-hidden': 'true' }, sendBadge(glyph)),
        el('span', { class: 'b-send-card__index', text: number })),
      title ? el('div', { class: 'b-send-card__label', text: title }) : null, ...children);
  }
  const stat = (name, value, tone = '') => el('div', { class: 'b-send-stat' },
    el('span', { text: name }), el('strong', { class: tone, text: value }));
  const resultText = simulated ? simulated.value
    : decided && Number.isFinite(verdict.rMultiple)
      ? signedR(verdict.rMultiple)
      : partial ? `${signedR(partial.rMultiple)} so far`
        : decided ? decidedResult : hasPlan ? 'OPEN' : 'ANALYSIS';
  const resultDetail = simulated ? simulated.detail
    : decided ? `${decidedResult}${Number.isFinite(verdict.price) ? ` @ ${number(verdict.price)}` : ''}`
      : partial ? `${partial.closedCount} of ${partial.boxes.length} boxes closed — files as OPEN until the rest reach their stop, target or right edge.`
        : hasPlan ? 'Files as OPEN until the box reaches its stop, target or right edge.' : 'No trade plan detected.';
  const grid = el('div', { class: 'b-send-grid' },
    captured ? sendCard('01', 'blue', 'image', null, true,
      el('img', { class: 'b-send-snapshot', src: captured, alt: 'Chart snapshot' })) : null,
    sendCard('02', 'violet', 'trendUp', 'Trade setup', false,
      el('div', { class: 'b-send-stats' },
        stat('Side', simulated ? simulated.direction : hasPlan ? (isShort ? 'Short' : 'Long') : 'Analysis', isShort ? 'is-red' : ''),
        stat('Entry', simulated ? number(Number(simulated.entry)) : entry != null ? number(entry) : '—'),
        stat('Target', simulated ? (simulated.target ? number(Number(simulated.target)) : '—') : target != null ? number(target) : '—', 'is-green'),
        stat('Stop', simulated ? (simulated.stop ? number(Number(simulated.stop)) : '—') : stop != null ? number(stop) : '—', 'is-red'))),
    sendCard('03', 'green', 'check', 'Result', false,
      el('strong', { class: 'b-send-result', text: resultText }),
      el('p', { class: 'b-send-sub', text: resultDetail })),
    (chart && timeframeOptions.length && typeof fetchTimeframeCandles === 'function')
      ? sendCard('04', 'lime', 'clock', 'Also capture · timeframes', true,
        el('p', { class: 'b-send-sub', text: 'Rendered automatically with your tools — no screenshots to take by hand.' }), tfRow) : null,
    sendCard('05', 'rose', 'send', 'Send journal to', false, journalRow),
    sendCard('06', 'teal', 'dossierStrategy', 'Strategies · pick one or more', false,
      strategyRow, el('p', { class: 'b-send-sub', text: 'At least one is needed for Analyze.' })),
    sendCard('07', 'ink', 'dossierNote', 'Note', true, note),
    sendCard('08', 'amber', 'share', 'Extra photos & timeframes · up to 5', true,
      attachmentRow, attachInput));
  sheet.repaint(
    el('div', { class: 'b-send-topbar' },
      el('span', { class: 'b-send-topbar__title', text: 'Send to journal' }),
      el('span', { class: 'b-send-topbar__meta', text: `${snapshot.symbol} · ${snapshot.intervalLabel || snapshot.interval || ''}` }),
      btn('Cancel', { variant: 'ghost', onClick: () => sheet.close() })),
    grid, error,
    el('div', { class: 'b-send-actions' },
      btn('Cancel', { variant: 'ghost', onClick: () => sheet.close() }),
      btn('Pin to journal', { icon: 'check', onClick: save })));
  paintStrategies(); paintJournals(); paintAttachments(); paintTimeframes();
  Promise.all([
    getFolders().then((p) => { folders = p.folders || []; paintJournals(); }).catch(() => {}),
    getStrategies().then((p) => {
      known = (Array.isArray(p) ? p : p.strategies || []).map((s) => typeof s === 'string' ? s : s.name).filter(Boolean);
      paintStrategies();
    }).catch(() => {}),
  ]);
  return sheet;
}

/* ------------------------------------------------------------ inbox article */

/** `parseArticle` is Classic's own grammar; only the presentation is Bento. */
export function openInboxArticleSheet(ctx, item, onRead = null, workerOrigin = ADMIN_WORKER_ORIGIN, onClose = null) {
  const legacyLink = /^https:\/\//i.test(item.url || '') ? item.url : '';
  const article = parseArticle(item.article, { workerOrigin }) || {
    blocks: [{ type: 'paragraph', text: item.body || '' }],
    cta: legacyLink ? [{ label: 'Open link', action: { type: 'url', url: legacyLink }, style: 'primary' }] : [],
    options: {}, category: null,
  };
  const options = article.options || {};
  const sheet = bentoSheet({ eyebrow: article.category?.label || 'Announcement', title: item.title || 'Inbox', onClose });
  sheet.panel.classList.add('b-inbox-article-sheet');
  sheet.root.lang = article.lang || '';
  sheet.root.dir = article.dir || (article.lang === 'fa' || article.lang === 'ar' ? 'rtl' : 'ltr');

  const routeAliases = {
    'journal/analyze': 'analysis', remote: 'server', capabilities: 'capabilities',
    'chart-style': 'chart-style', indicators: 'indicators',
  };
  const runAction = (action) => {
    const kind = (action || {}).type;
    if (kind === 'route' && action.route) {
      const raw = String(action.route).replace(/^#?\/?/, '').toLowerCase();
      ctx.go(routeAliases[raw] || raw);
    } else if (kind === 'url' && action.url) {
      window.open(action.url, '_blank', 'noopener,noreferrer');
    } else if (kind === 'update') {
      window.open('https://play.google.com/store/apps/details?id=com.pricealert.dossier', '_blank', 'noopener,noreferrer');
    } else if (kind === 'dismiss') {
      sheet.close();
      return;
    } else return;
    trackArticleAction(item);
  };
  const image = (url, caption, fit, link = '') => {
    const src = workerImageSrc(url, workerOrigin);
    if (!src) return null;
    const picture = el('img', { src, alt: caption || '', loading: 'lazy', referrerpolicy: 'no-referrer',
      style: { width: '100%', borderRadius: '10px', ...(fit === 'contain' ? { objectFit: 'contain' } : {}) } });
    return tile({ wide: true, pad: 'sm', class: 'b-article-image' },
      link ? el('a', { href: link, target: '_blank', rel: 'noopener noreferrer',
        'aria-label': caption || 'Open image link', onClick: () => trackArticleAction(item) }, picture) : picture,
      caption ? hint(caption) : null);
  };

  function blockNode(block) {
    switch (block.type) {
      case 'heading': return el(`h${Math.min(4, Number(block.level) || 2)}`, { class: 'b-title', text: block.text });
      case 'paragraph': return hint(block.text);
      case 'list': return tile({ wide: true, pad: 'lg' },
        el(block.style === 'number' ? 'ol' : 'ul', { class: 'b-stack' },
          ...(block.items || []).map((text) => el('li', { text }))));
      case 'image': return image(block.url, block.caption, block.fit, block.link);
      case 'gallery': return tile({ wide: true, pad: 'lg' }, label('Gallery'),
        ...(block.images || []).map((entry) => image(entry.url, entry.caption)).filter(Boolean));
      case 'callout': return tile({ tone: 'plum', wide: true, pad: 'lg' },
        label(block.title || 'Note'), hint(block.text || ''));
      case 'quote': return tile({ wide: true, pad: 'lg' }, hint(`“${block.text}”`), mono(block.by || ''));
      case 'stats': return el('div', { class: 'b-grid' },
        ...(block.items || []).map((stat) => tile({ pad: 'sm' }, label(stat.label || ''), mono(String(stat.value || '')))));
      case 'linkcard': return btn(block.title || block.url, { variant: 'ghost', wide: true,
        onClick: () => runAction({ type: 'url', url: block.url }) });
      case 'button': return btn(block.label || 'Open', { wide: true, variant: block.style === 'primary' ? 'violet' : 'ghost',
        onClick: () => runAction(block.action) });
      case 'divider': return el('hr', { style: { width: '100%', border: 0, borderTop: '1px solid var(--hairline)' } });
      case 'spacer': return el('div', { style: { height: block.size === 'lg' ? '32px' : '16px' } });
      case 'code': return tile({ wide: true, pad: 'lg' },
        el('pre', { style: { overflowX: 'auto', margin: 0 } }, el('code', { text: block.text })));
      default: return null;
    }
  }

  const published = new Date(Number(item.publishedAt) * 1000);
  const publishedText = Number(item.publishedAt) > 0 && Number.isFinite(published.getTime()) ? published.toLocaleString() : '';
  const blocks = (article.blocks || []).map(blockNode).filter(Boolean);
  const ctas = (article.cta || []).map((cta) => btn(cta.label, {
    wide: true, variant: cta.style === 'primary' ? 'violet' : 'ghost', onClick: () => runAction(cta.action),
  }));
  sheet.repaint(
    article.hero?.imageUrl ? image(article.hero.imageUrl, article.hero.caption, article.hero.fit) : null,
    !article.hero?.imageUrl && item.imageUrl ? image(item.imageUrl, item.title) : null,
    el('div', { class: 'b-row b-row--wrap' },
      chip(item.level || 'info', { sm: true }),
      article.category?.label ? chip(article.category.label, { sm: true, active: true }) : null,
      options.showReadTime !== false && article.readMinutes > 0 ? chip(`${article.readMinutes} min read`, { sm: true }) : null,
      publishedText ? mono(publishedText) : null),
    article.author?.name ? hint(`By ${article.author.name}`) : null,
    article.lead ? hint(article.lead) : null,
    ...blocks,
    ...ctas);
  if (!item.read) {
    report(ctx, () => markInboxRead([item.id]), 'Marked as read').then(async (answer) => {
      if (answer.ok) { item.read = true; await onRead?.(answer.result); }
    });
  }
  return sheet;
}

/* --------------------------------------------------------- historical replay */

const utcMinus5 = (ms) => new Date(ms - 5 * 3600_000).toISOString().slice(0, 16).replace('T', ' ');

/**
 * Bento's historical backtest. Classic's replay logic (aggregation, bucket
 * clocks, speeds, gap handling and the phone's `action` protocol) is reused
 * verbatim; the controls and the chart are Bento's.
 */
/**
 * Bento's historical replay: the same download / `open` / `context` / `next`
 * protocol, reserved-day clock, gap rules and M1 fills as Classic, with the
 * phone's real chart handed over through `host` when the Markets route supplies
 * one. The controls are Bento tiles and a Bento floating panel — never Classic's
 * modal or a second chart engine.
 */
export function openHistoricalBacktestSheet(ctx, initialSymbol, host = null) {
  /**
   * The instrument this replay is for. It starts as the chart's symbol but the
   * prompt's picker can move it: Dukascopy serves far more instruments than the
   * live rail, and a symbol TradingView does not carry is still a valid replay.
   */
  let symbol = initialSymbol;
  const sheet = host?.createPrompt
    ? host.createPrompt({ eyebrow: 'Historical replay', title: symbol })
    : bentoSheet({ eyebrow: 'Historical replay', title: symbol });
  // The prompt already has its own title and Markets back control. Hide the
  // duplicate stock sheet heading, while keeping the dialog named for AT.
  sheet.panel.classList.add('b-replay-start-sheet');
  sheet.panel.setAttribute('aria-label', `Historical replay · ${symbol}`);
  sheet.panel.removeAttribute('aria-labelledby');
  const overlay = el('div', { class: 'b-replay-panel', role: 'group',
    'aria-label': 'Historical replay controls', hidden: true });
  let observer = null;
  let disposed = false, keepRunning = false, started = false;
  let downloading = false, stopDownload = false, busy = false, running = false, pendingGap = false;
  let timer = null, progressTimer = null, runToken = 0;
  let downloadMonth = 0, downloadMonths = 0, downloadRatio = null, downloadRun = 0;
  let available = false, bars = [], context = [], position = null, trades = [];
  let uncertain = false, uncertainCount = 0;
  let oldestMs = 0, lastMs = 0, providerSymbol = '', providerSince = '';
  let timeframe = 1, speed = 1, sessionStart = 0, sessionEnd = 0;
  const lookbackMonths = 1;
  let message = 'Checking history on the phone…';
  const contextCache = new Map();
  const DAY_MS = 86_400_000;
  const utcMinus5Day = (ms) => new Date(ms - 5 * 3600_000).toISOString().slice(0, 10);
  const reservedDayStart = (ms) => {
    const day = new Date(ms - 5 * 3600_000);
    day.setUTCHours(0, 0, 0, 0);
    return day.getTime() + 5 * 3600_000;
  };
  const calendarMonths = (ms, months) => {
    const day = new Date(ms - 5 * 3600_000);
    const date = day.getUTCDate();
    // Date.setUTCMonth overflows Jan 31 into March. Match the phone's
    // LocalDate.plusMonths/minusMonths by clamping to the target month's end.
    day.setUTCDate(1);
    day.setUTCMonth(day.getUTCMonth() + months);
    const last = new Date(Date.UTC(day.getUTCFullYear(), day.getUTCMonth() + 1, 0)).getUTCDate();
    day.setUTCDate(Math.min(date, last));
    return day.getTime() + 5 * 3600_000;
  };
  const setMessage = (text) => { message = text; };
  const request = (action, extra = {}) => controlHistory({ symbol, action, ...extra });

  // Other-timeframe candles for the journal's automatic capture: exactly what
  // paint() would show for that timeframe — aggregated lookback plus the
  // revealed M1 tape. Never live bars, never unrevealed ones.
  if (host) {
    /**
     * One memo per (timeframe, revealed tape). A split view asks for the same
     * revealed window once per pane per tick — five panes re-aggregating the
     * whole tape every few hundred milliseconds is what made multi-chart replay
     * crawl. The tape only grows while a run plays, so the pair (length, last
     * timestamp) identifies it exactly; a new run replaces `bars` and misses.
     */
    const tapeMemo = new Map();
    host.candlesAt = async (minutes) => {
      if (!started) return [];
      const m = normalizeMinutes(minutes);
      const memoKey = `${m}|${bars.length}|${bars.length ? bars[bars.length - 1].t : 0}`;
      const memoized = tapeMemo.get(memoKey);
      if (memoized) return memoized;
      const aggregated = aggregateHistory(bars, m);
      let cached = contextCache.get(m);
      if (!cached) {
        const data = await request('context', { before: sessionStart, lookbackMonths, timeframeMinutes: m });
        cached = {
          context: Array.isArray(data.context) ? data.context : [],
          contextStart: Number(data.contextStart || sessionStart),
        };
        contextCache.set(m, cached);
      }
      const merged = mergeAggregated(cached.context, aggregated);
      tapeMemo.set(memoKey, merged);
      return merged;
    };
  }

  /**
   * The instrument picker. The catalog comes from the phone, so a symbol the live
   * rail does not carry (Dukascopy lists far more than TradingView) is still one
   * click away — it is simply marked "replay only".
   */
  const instrumentSelect = el('select', { class: 'b-select b-replay-instrument__native', 'aria-label': 'Replay instrument' });
  let instruments = [];
  let instrumentModalOpen = false;
  let instrumentSearch = '';
  let instrumentFilter = 'all';
  let helpOpen = false;

  const currentInstrument = () => {
    const wanted = providerSymbol || symbol;
    return instruments.find((item) => item.code === wanted)
      || instruments.find((item) => item.liveSymbol === symbol || symbol.endsWith(`:${item.code}`))
      || null;
  };
  /**
   * The letter an instrument's mark wears: the first letter of its own name
   * ("EUR / USD" → E, "Gold / USD" → G), falling back to the code's.
   *
   * This used to return an icon *name* and hand it to `flower({ glyph })`, which
   * prints text — so every mark was a blank silhouette (or the word "markets" in
   * 24 px type). The name's first letter is what the row is read by.
   */
  const instrumentGlyph = (item) => {
    const name = String(item?.label || item?.code || symbol || '').split(':').pop().trim();
    const letter = name.match(/[\p{L}\p{N}]/u);
    return letter ? letter[0].toUpperCase() : '?';
  };
  const instrumentTriggerTitle = el('strong', { class: 'b-replay-instrument__title' });
  const instrumentTriggerMeta = el('span', { class: 'b-replay-instrument__meta' });
  const instrumentTriggerBadge = el('span', { class: 'b-replay-instrument__badge' });
  const instrumentTrigger = el('button', {
    type: 'button',
    class: 'b-replay-instrument__trigger',
    'aria-haspopup': 'dialog',
    'aria-expanded': 'false',
    onClick: () => {
      if (downloading || busy) return;
      instrumentModalOpen = !instrumentModalOpen;
      paintInstrumentModal();
    },
  },
    instrumentTriggerBadge,
    el('span', { class: 'b-replay-instrument__copy' },
      el('span', { class: 'b-replay-instrument__kicker', text: 'DUKASCOPY M1 ARCHIVE' }),
      instrumentTriggerTitle,
      instrumentTriggerMeta),
    el('span', { class: 'b-replay-instrument__chev' }, icon('chevd', 28)));

  const instrumentModalList = el('div', { class: 'b-replay-instrument-modal__list', role: 'listbox', 'aria-label': 'Dukascopy instruments' });
  const instrumentSearchInput = el('input', {
    type: 'search',
    class: 'b-input b-replay-instrument-modal__search-input',
    placeholder: 'Search instrument or code (e.g. Gold, XAUUSD, EURUSD)…',
    'aria-label': 'Search replay instrument',
    onInput: (event) => {
      instrumentSearch = event.target.value || '';
      paintInstrumentModalList();
    },
  });
  const instrumentFilterRow = el('div', { class: 'b-replay-instrument-modal__filters' });
  const instrumentModal = el('div', {
    class: 'b-replay-picker__panel b-replay-instrument-modal',
    hidden: true,
    onClick: (event) => {
      if (event.target === instrumentModal) {
        instrumentModalOpen = false;
        paintInstrumentModal();
      }
    },
  },
    el('div', { class: 'b-replay-picker__dialog b-replay-instrument-modal__dialog', role: 'dialog', 'aria-label': 'Select replay instrument' },
      el('div', { class: 'b-replay-picker__modal-head' },
        el('div', { class: 'b-replay-picker__modal-copy' },
          mono('DUKASCOPY CATALOGUE'),
          el('strong', { class: 'b-replay-picker__modal-title', text: 'Select instrument' })),
        el('button', {
          type: 'button', class: 'b-replay-picker__modal-close', 'aria-label': 'Close instrument picker',
          onClick: () => { instrumentModalOpen = false; paintInstrumentModal(); },
        }, icon('close', 20, { bare: true, plain: true }))),
      el('div', { class: 'b-replay-instrument-modal__search' },
        icon('search', 24),
        instrumentSearchInput),
      instrumentFilterRow,
      instrumentModalList));

  const instrumentWrap = el('div', { class: 'b-replay-instrument__wrap' },
    instrumentTrigger, instrumentSelect, instrumentModal);

  function paintInstrumentModalList() {
    render(instrumentFilterRow, ...[
      ['all', 'All'],
      ['saved', 'Saved'],
      ['live', 'Live + Replay'],
      ['replay', 'Replay only'],
    ].map(([id, text]) => chip(text, {
      sm: true,
      active: instrumentFilter === id,
      onClick: () => { instrumentFilter = id; paintInstrumentModalList(); },
    })));
    const q = instrumentSearch.trim().toLowerCase();
    const activeItem = currentInstrument();
    const activeCode = activeItem?.code || providerSymbol || symbol;
    const rows = instruments.filter((item) => {
      if (instrumentFilter === 'saved' && !item.available) return false;
      if (instrumentFilter === 'live' && !item.liveSymbol) return false;
      if (instrumentFilter === 'replay' && item.liveSymbol) return false;
      if (!q) return true;
      return `${item.label} ${item.code} ${item.kind || ''}`.toLowerCase().includes(q);
    });
    if (!rows.length) {
      render(instrumentModalList, el('div', { class: 'b-replay-instrument-modal__empty', text: instruments.length ? 'No matching instruments.' : 'Loading instruments…' }));
      return;
    }
    render(instrumentModalList, ...rows.map((item) => {
      const selected = item.code === activeCode;
      return el('button', {
        type: 'button',
        role: 'option',
        'aria-selected': String(selected),
        class: `b-replay-instrument-option${selected ? ' is-selected' : ''}`,
        onClick: () => {
          instrumentModalOpen = false;
          paintInstrumentModal();
          instrumentSelect.value = item.code;
          void switchSymbol(item.code);
        },
      },
        // `flower` takes one options object: the old `flower(40, {…})` call ignored
        // every option and left a blank 48 px silhouette in the page's ink.
        flower({
          size: 40,
          color: selected ? 'var(--accent)' : 'var(--violet-soft)',
          glyph: instrumentGlyph(item),
          glyphColor: selected ? 'var(--on-accent)' : 'var(--ink)',
          shape: 'squircle',
        }),
        el('span', { class: 'b-replay-instrument-option__copy' },
          el('strong', { text: item.label }),
          el('span', { class: 'b-replay-instrument-option__sub' },
            mono(item.code),
            el('span', { class: `b-replay-instrument__tag${item.liveSymbol ? ' is-live' : ''}`, text: item.liveSymbol ? 'LIVE + REPLAY' : 'REPLAY ONLY' }),
            el('span', { class: `b-replay-instrument__tag${item.available ? ' is-saved' : ' is-empty'}`, text: item.available ? 'SAVED' : 'NO BARS YET' }))),
        selected ? el('span', { class: 'b-replay-instrument-option__check', 'aria-hidden': 'true' }, tickSvg(32)) : null);
    }));
  }

  function paintInstrumentModal() {
    instrumentTrigger.setAttribute('aria-expanded', String(instrumentModalOpen));
    instrumentModal.hidden = !instrumentModalOpen;
    if (instrumentModalOpen) paintInstrumentModalList();
  }

  function paintInstruments() {
    if (!instruments.length) {
      render(instrumentSelect, el('option', { value: '', text: 'Loading instruments…' }));
    } else {
      render(instrumentSelect, ...instruments.map((item) => el('option', {
        value: item.code,
        text: `${item.label} · ${item.code}${item.liveSymbol ? '' : ' · replay only'}${item.available ? '' : ' · no bars yet'}`,
      })));
      const wanted = providerSymbol || symbol;
      const match = instruments.find((item) => item.code === wanted)
        || instruments.find((item) => item.liveSymbol === symbol || symbol.endsWith(`:${item.code}`));
      if (match) instrumentSelect.value = match.code;
    }
    const item = currentInstrument();
    render(instrumentTriggerBadge, flower({
      size: 46,
      color: 'var(--violet)',
      glyph: instrumentGlyph(item),
      glyphColor: 'var(--on-violet)',
      shape: 'squircle',
    }));
    instrumentTriggerTitle.textContent = item ? `${item.label} · ${item.code}` : symbol;
    render(instrumentTriggerMeta,
      mono(item?.code || symbol),
      el('span', { class: `b-replay-instrument__tag${item?.liveSymbol ? ' is-live' : ''}`, text: item ? (item.liveSymbol ? 'LIVE + REPLAY' : 'REPLAY ONLY') : 'DUKASCOPY' }),
      el('span', { class: `b-replay-instrument__tag${(item ? item.available : available) ? ' is-saved' : ' is-empty'}`, text: (item ? item.available : available) ? 'SAVED' : 'NO BARS YET' }));
    if (instrumentModalOpen) paintInstrumentModalList();
  }
  async function loadInstruments() {
    try {
      const data = await api.get('/api/markets/history/instruments');
      instruments = Array.isArray(data?.instruments) ? data.instruments : [];
    } catch { instruments = []; }
    paintInstruments();
  }
  instrumentSelect.addEventListener('change', () => { void switchSymbol(instrumentSelect.value); });
  async function switchSymbol(code) {
    if (!code || code === symbol) return;
    if (started) exitReplay();
    symbol = code;
    providerSymbol = code;
    available = false; oldestMs = 0; lastMs = 0; providerSince = '';
    bars = []; context = []; trades = []; position = null; uncertain = false; uncertainCount = 0;
    setMessage(`Instrument set to ${code}.`);
    try { await refreshAvailability({ keepMessage: true }); } catch { /* keep the message */ }
    paintInstruments();
    paint();
  }

  // The same month list the classic panel and the phone build, from one module:
  // three surfaces computing a range three ways is how they drift apart.
  const picker = replayPicker(lastCompleteDay(), '00:00');
  const { date, time, endDate } = picker;
  /** The first archive read seeds the start date; a later one only clamps it. */
  let seededStart = false;
  const rangeNote = hint('');
  rangeNote.hidden = true;
  const indexWarning = hint('This index CFD is from a different provider than the live chart; quotes and contract details differ.');
  indexWarning.hidden = true;
  const sourceNote = hint('Dukascopy bid M1 · fixed UTC−5 · simulated trades only. Every instrument Dukascopy publishes can be replayed here, whether the live rail carries it or not.');

  const downloadButton = btn('Download range', {
    variant: 'ghost', icon: 'download', class: 'b-replay-btn b-replay-btn--download',
    onClick: () => download(),
  });
  const openButton = btn('Open replay', {
    icon: 'play', class: 'b-replay-btn b-replay-btn--open',
    onClick: () => openReplay(),
  });
  const playButton = btn('Play', { sm: true, onClick: () => togglePlay() });
  playButton.classList.add('b-replay-play');
  playButton.setAttribute('aria-label', 'Play or pause replay');
  const nextButton = btn('+1 candle', { sm: true, variant: 'ghost', onClick: () => advance().then(paint) });
  const speedButton = btn('Speed 1×', { sm: true, variant: 'ghost', onClick: () => { speed = nextSpeed(speed); paint(); } });
  const gapButton = btn('Continue across gap', { sm: true, variant: 'violet', onClick: () => advance(true).then(paint) });
  const journalButton = btn('Journal', { sm: true, variant: 'ghost', onClick: () => sendJournal() });
  const exitButton = btn('Exit', { sm: true, variant: 'quiet', onClick: () => exitReplay() });
  const buttonText = (node, text) => { const span = node.querySelector(':scope > span:last-of-type') || node.querySelector('span'); if (span) span.textContent = text; };

  function syncControls() {
    buttonText(downloadButton, stopDownload && downloading ? 'Stopping…' : downloading ? 'Stop download' : 'Download range');
    downloadButton.disabled = (stopDownload && downloading) || (busy && !downloading);
    openButton.disabled = !available || busy || downloading || running || started || !!position || Boolean(date.min && date.max && date.min > date.max);
    buttonText(playButton, running ? 'Pause' : 'Play');
    buttonText(speedButton, `Speed ${speed}×`);
    nextButton.disabled = !bars.length || busy || running || pendingGap;
    // Pause is only useful *during* playback, so it may never be disabled there;
    // the idle-to-play tap is no longer held back by an in-flight step either — a
    // step that is still running just delays the first tick.
    playButton.disabled = !bars.length || pendingGap;
    gapButton.hidden = !pendingGap;
  }
  function timeframeRow() {
    return scrollRow(...SUPPORTED_MINUTES.map((minutes) => {
      const value = intervalForMinutes(minutes);
      return chip(labelForMinutes(minutes), { sm: true, active: timeframe === minutes,
        onClick: () => setTimeframe(value) });
    }));
  }
  function controlRow() {
    return el('div', { class: 'b-row b-row--wrap' },
      playButton, nextButton, speedButton, gapButton, journalButton, exitButton);
  }
  function visibleCandles() {
    return mergeAggregated(context, aggregateHistory(bars, timeframe));
  }
  function progress(visible) {
    const last = bars[bars.length - 1] || visible[visible.length - 1];
    const span = sessionEnd && sessionStart ? sessionEnd - sessionStart : 0;
    return { last, ratio: span > 0 && last
      ? Math.max(0, Math.min(1, (last.t - sessionStart) / span)) : 0 };
  }
  const simulationDraft = { quantity: '1', stop: '', target: '', spread: '0', fee: '0' };
  const simulationFields = Object.fromEntries(Object.entries(simulationDraft).map(([key, value]) => [key,
    input({ value, label: `Simulated ${key}`, type: 'number', onInput: (text) => { simulationDraft[key] = text; } })]));
  /**
   * Settle the open simulated position against the revealed tape.
   *
   * The replay already advances the position bar by bar, so this normally finds
   * nothing to do. It exists because the newest revealed candle is the one that
   * can decide the trade: a stop or target touched there must reach the journal
   * as STOP/TARGET — the same verdict the live section gives — and never as an
   * entry that still calls itself open.
   */
  function settleOpenPosition() {
    if (!position) return null;
    // Retrace from the open — or from the moment the levels were last moved, so a
    // widened stop is never applied to bars that were traded with the old one.
    let pending = { ...position, lastProcessedTime: position.levelsChangedAt ?? position.openedTime };
    for (const bar of bars) {
      if (bar.t <= pending.lastProcessedTime) continue;
      let result;
      try { result = advanceHistoryTrade(pending, bar); } catch { return null; }
      if (result.trade) {
        const trade = { ...result.trade, uncertain };
        trades.push(trade); if (uncertain) uncertainCount += 1;
        uncertain = false; position = null;
        setMessage(`${trade.reason} · ${trade.net.toFixed(2)} quote currency`);
        return trade;
      }
      pending = result.position;
    }
    return null;
  }
  function currentSimulation() {
    settleOpenPosition();
    const last = bars[bars.length - 1];
    // Mark to market from the newest revealed close; the position's own
    // lastProcessedTime can lag a paint behind the tape.
    if (position && last) return { ...closeHistoryTrade({ ...position, lastProcessedTime: last.t }, last), open: true, uncertain };
    return trades[trades.length - 1] || null;
  }
  function simulationAction(action) {
    if (busy || running) return;
    try { action(); } catch (error) { setMessage(error.message); }
    paint();
  }
  function openPosition(side) {
    position = openHistoryTrade(side, bars[bars.length - 1], Number(simulationDraft.quantity),
      simulationDraft.stop.trim() ? Number(simulationDraft.stop) : null,
      simulationDraft.target.trim() ? Number(simulationDraft.target) : null,
      Number(simulationDraft.spread), Number(simulationDraft.fee));
    uncertain = false;
    setMessage(`${side} simulated at ${position.entry}. No broker order is sent.`);
  }
  function closePosition() {
    if (!position) return;
    const trade = { ...closeHistoryTrade(position, bars[bars.length - 1]), uncertain };
    trades.push(trade); if (uncertain) uncertainCount += 1;
    position = null; uncertain = false;
    setMessage(`Closed simulated position · net ${trade.net.toFixed(2)} quote currency`);
  }
  function paintInspector() {
    if (!host?.inspector || !started) return;
    const simulation = currentSimulation();
    const last = bars[bars.length - 1];
    const percent = simulation ? 100 * simulation.net / (simulation.position.entry * simulation.position.quantity) : null;
    const numeric = (value) => Number.isFinite(value) ? Number(value).toFixed(2) : '—';
    render(host.inspector,
      tile({ tone: 'violet', wide: true, pad: 'sm' }, label('Historical replay · simulated only'),
        mono(`${utcMinus5(last?.t || sessionStart)} · UTC−5`), hint(message)),
      tile({ tone: 'teal', wide: true, pad: 'lg', class: 'b-replay-position' },
        label(position ? `Simulated position · ${position.side}` : simulation ? `Last simulated trade · ${simulation.reason}` : 'Simulated position'),
        el('strong', { class: 'b-tile__value', text: percent == null ? 'No position' : `${percent >= 0 ? '+' : ''}${percent.toFixed(2)}%` }),
        hint(simulation ? `Net ${numeric(simulation.net)} quote currency · ${simulation.position.quantity} units · fees included` : 'Set size and optional protection, then open at the last revealed close.'),
        simulation ? el('div', { class: 'b-replay-levels' },
          mono(`Entry ${numeric(simulation.position.entry)}`), mono(`Stop ${numeric(simulation.position.stop)}`),
          mono(`Target ${numeric(simulation.position.target)}`), mono(`Exit ${simulation.open ? 'Open' : numeric(simulation.exitPrice)}`)) : null,
        uncertain || simulation?.uncertain || simulation?.ambiguous ? hint('Uncertain outcome: data gap or both levels touched. No clean win is inferred.') : null,
        el('div', { class: 'b-replay-order-fields' }, ...Object.entries(simulationFields).map(([key, field]) =>
          el('label', {}, label(key), field))),
        el('div', { class: 'b-row b-row--wrap' },
          position ? btn('Close now', { sm: true, disabled: busy || running, onClick: () => simulationAction(closePosition) }) :
            [btn('Open long', { sm: true, disabled: busy || running, onClick: () => simulationAction(() => openPosition('LONG')) }),
             btn('Open short', { sm: true, variant: 'ghost', disabled: busy || running, onClick: () => simulationAction(() => openPosition('SHORT')) })],
          position ? btn('Move levels', { sm: true, variant: 'ghost', disabled: busy || running, onClick: () => simulationAction(() => {
            const updated = openHistoryTrade(position.side, bars[bars.length - 1], position.quantity,
              simulationDraft.stop.trim() ? Number(simulationDraft.stop) : null,
              simulationDraft.target.trim() ? Number(simulationDraft.target) : null, position.spread, position.fee);
            position = { ...position, stop: updated.stop, target: updated.target, levelsChangedAt: bars[bars.length - 1]?.t ?? position.openedTime };
            setMessage('Simulated stop and target updated; entry and fees are unchanged.');
          }) }) : null)),
      tile({ tone: 'lime', wide: true, pad: 'lg' }, label('Replay journal'),
        hint(`${trades.length} closed simulation(s) · ${uncertainCount} crossed a gap`),
        ...trades.slice(-3).map((trade) => mono(`${trade.position.side} · ${trade.reason} · ${numeric(trade.net)}`)),
        btn('Send simulation to journal', { wide: true, disabled: !simulation, onClick: sendJournal })),
      tile({ tone: 'navy', wide: true, pad: 'sm' }, label('Dukascopy bid M1 · fixed UTC−5'),
        hint('Only revealed candles. Spread and per-side fees are explicit. Nothing here places a real trade.')));
  }
  // The panel is three figures, the controls and one status line. The timeframe
  // row belongs to the chart's own rail, and the gap paragraph that used to sit
  // under the buttons is gone: "Continue across gap" appearing is the signal.
  const overlayTitle = mono('');
  const overlayPercent = mono('');
  const overlayProgress = bar(0, { color: 'var(--accent)' });
  const overlayProgressFill = overlayProgress.firstElementChild;
  const overlayStamp = mono('—');
  const overlayCount = mono('');
  const overlayMessage = hint('');
  function paintOverlay(visible) {
    const { last, ratio } = progress(visible);
    // Built once and then updated in place: re-rendering the row on every tick
    // replaced the Play/Pause button between press and release, so taps on the
    // controls disappeared instead of firing.
    if (!overlay.firstElementChild) {
      render(overlay,
        el('div', { class: 'b-replay-transport__meta' }, overlayTitle, overlayStamp, overlayPercent, overlayCount),
        el('div', { class: 'b-replay-transport__progress' }, overlayProgress),
        el('div', { class: 'b-replay-transport__actions' }, controlRow()),
        el('details', { class: 'b-replay-transport__status' }, el('summary', { text: 'Status' }), overlayMessage));
    }
    const percent = Math.max(0, Math.min(100, ratio * 100));
    overlayTitle.textContent = `REPLAY · ${labelForMinutes(timeframe)}`;
    overlayPercent.textContent = `${Math.round(ratio * 100)}%`;
    overlayProgressFill.style.width = `${percent}%`;
    overlayStamp.textContent = last ? `${utcMinus5(last.t)} · close ${Number(last.c).toFixed(5)}` : '—';
    overlayCount.textContent = `${bars.length} revealed`;
    overlayMessage.textContent = message;
    overlayMessage.hidden = !message;
    overlay.hidden = false;
  }
  function helpBadge() {
    const questionSvg = svgEl('svg', { viewBox: '0 0 24 24', width: 16, height: 16, 'aria-hidden': 'true' },
      svgEl('path', {
        d: 'M9.2 9.2a3 3 0 1 1 4.8 2.4c-.9.7-1.6 1.3-1.6 2.4v.5',
        fill: 'none', stroke: 'currentColor', 'stroke-width': '2.3', 'stroke-linecap': 'round', 'stroke-linejoin': 'round',
      }),
      svgEl('circle', { cx: '12.4', cy: '18', r: '1.3', fill: 'currentColor' }));
    const container = el('div', { class: `b-replay-help${helpOpen ? ' is-open' : ''}` });
    const trigger = el('button', {
      type: 'button',
      class: 'b-replay-help__btn',
      'aria-label': 'Replay guide',
      'aria-expanded': String(helpOpen),
      onClick: (event) => {
        event.stopPropagation();
        helpOpen = !helpOpen;
        container.classList.toggle('is-open', helpOpen);
        trigger.setAttribute('aria-expanded', String(helpOpen));
      },
    }, questionSvg);
    const popover = el('div', { class: 'b-replay-help__popover', role: 'tooltip' },
      el('div', { class: 'b-replay-help__head' },
        mono('REPLAY GUIDE · UTC−5'),
        el('button', {
          type: 'button',
          class: 'b-replay-help__close',
          'aria-label': 'Close guide',
          onClick: (event) => {
            event.stopPropagation();
            helpOpen = false;
            container.classList.remove('is-open');
            trigger.setAttribute('aria-expanded', 'false');
          },
        }, '×')),
      hint(message),
      rangeNote,
      sourceNote,
      indexWarning,
      hint(DOWNLOAD_SENTENCE),
      hint('Keep this sheet open while downloading; days already saved stay saved.'));
    container.append(trigger, popover);
    return container;
  }

  function paintPrompt(visible) {
    const { last, ratio } = progress(visible);
    const chartNode = visible.length ? candleChart(visible, {
      symbol: `DUKASCOPY:${providerSymbol || symbol}`, interval: intervalForMinutes(timeframe),
      price: last?.c, alertLevel: last?.c, height: 190,
      timeFormatter: (value) => utcMinus5(Number(value)).slice(11) || '',
    }) : tile({ wide: true, pad: 'lg' }, label('Replay chart'), hint('Open a start time to reveal history.'));
    const back = crumb('Markets', () => sheet.close());
    back.querySelector('button')?.setAttribute('aria-label', 'Back to markets');
    paintInstruments();
    const head = el('div', { class: 'b-title-row b-replay-title-row' },
      el('h1', { class: 'b-title', text: `Historical replay · ${symbol}` }),
      helpBadge());
    sheet.repaint(
      back,
      head,
      tile({ wide: true, pad: 'lg', class: 'b-replay-instrument' }, label('Instrument'),
        instrumentWrap),
      tile({ wide: true, pad: 'lg', class: 'b-replay-archive' }, label('Archive'),
        picker.node,
        downloading ? el('div', { class: 'b-replay-status-pill', role: 'status' }, downloadRing(el, downloadRatio), mono(message)) : null,
        el('div', { class: 'b-replay-actions' }, downloadButton, openButton)),
      started ? tile({ wide: true, pad: 'lg' }, label('Revealed history'), chartNode,
        bar(ratio * 100, { color: 'var(--accent)' }),
        el('div', { class: 'b-row b-row--between' }, mono(`${Math.round(ratio * 100)}%`),
          mono(last ? `${utcMinus5(last.t)} · close ${Number(last.c).toFixed(5)}` : '—'))) : null,
      started ? tile({ wide: true, pad: 'lg' }, label('Replay controls'),
        timeframeRow(), controlRow(),
        pendingGap ? hint('A stop or target may have been hit inside the gap; continuing assumes the next open.') : null) : null);
  }
  function paint() {
    if (disposed) return;
    syncControls();
    const visible = visibleCandles();
    if (host && started) {
      if (!host.overlay?.isConnected) { dispose(); return; }
      host.paint?.({
        symbol: `DUKASCOPY:${providerSymbol || symbol}`,
        interval: intervalForMinutes(timeframe),
        candles: visible,
        replay: true, replaySpeed: speed,
        timeframeLabel: `${labelForMinutes(timeframe)} REPLAY`,
      });
      paintOverlay(visible);
      paintInspector();
      return;
    }
    paintPrompt(visible);
  }
  function mountOverlay() {
    if (!host?.overlay) return;
    if (overlay.parentElement !== host.overlay) host.overlay.replaceChildren(overlay);
    overlay.hidden = false;
  }

  async function refreshAvailability({ keepMessage = false } = {}) {
    const info = await getHistory(symbol);
    if (disposed) return;
    available = Boolean(info.available);
    providerSymbol = info.symbol || '';
    oldestMs = Number(info.first) || 0;
    lastMs = Number(info.last) || 0;
    providerSince = /^\d{4}-\d{2}-\d{2}$/.test(String(info.since || '')) ? String(info.since) : '';
    indexWarning.hidden = !info.differentFeed;
    if (!keepMessage) setMessage(available ? 'Local history ready. Choose a start and end date.'
      : 'No history on this phone yet. Download periods below.');
    // This is an archive downloader as well as a replay picker. Bound calendar
    // choices by the provider's lifetime, not the phone's current cache: using
    // `lastMs` here trapped a one-year cache in that year, so newer (or older)
    // history could never be selected for download. The classic panel bounds the
    // same two days, so a date means the same thing on every surface.
    const earliest = providerSince || (oldestMs ? utcMinus5Day(oldestMs) : '2000-01-01');
    const latest = lastCompleteDay();
    const applyWindow = () => {
      date.min = earliest;
      date.max = latest;
      if (date.value && date.value < earliest) date.value = earliest;
      if (date.value && date.value > latest) date.value = latest;
      rangeNote.textContent = `Dukascopy dates ${earliest}–${latest} (UTC−5). Saved history through ${lastMs ? utcMinus5Day(lastMs) : 'none'}; download any missing range before opening replay.`;
      rangeNote.hidden = false;
      endDate.min = earliest;
      endDate.max = latest;
      if (!endDate.value || endDate.value > latest) endDate.value = latest;
      if (endDate.value < earliest) endDate.value = earliest;
      syncControls();
    };
    applyWindow();
    // An untouched sheet opens on the newest start that can be replayed right now:
    // the day before the reserved day, or the newest complete day when nothing is
    // stored. The picker's own `lastCompleteDay()` default made a fresh sheet
    // refuse its default date — the final day stays on the live chart — and the
    // phone's `boundArchive()` seeds this same day on both of its prompts.
    if (!seededStart) {
      seededStart = true;
      const newest = lastMs ? utcMinus5Day(reservedDayStart(lastMs) - DAY_MS) : latest;
      date.value = date.min && newest < date.min ? date.min : newest;
      // A fresh sheet offers a one-day session at that moment, exactly as the
      // classic panel does: an end date left at yesterday spans years the archive
      // does not have, and the session is clamped to its reserved day regardless.
      endDate.value = date.value;
    }
    if (!date.value) date.value = date.min || lastCompleteDay();
    if (!endDate.value || endDate.value < date.value) endDate.value = date.value;
    syncControls();
    paint();
  }
  async function pollProgress(run) {
    if (run !== downloadRun) return;
    if (disposed || !downloading || stopDownload) return;
    try {
      const polledMonth = downloadMonth;
      const state = await getHistoryProgress(symbol);
      if (run === downloadRun && polledMonth === downloadMonth && downloading && !stopDownload && !disposed && state.active) {
        downloadRatio = downloadFraction(downloadMonth, downloadMonths, state.completed, state.total);
        if (state.message) setMessage(state.message);
        paint();
      }
    } catch { /* the download request itself is authoritative */ }
    if (run === downloadRun && downloading && !stopDownload && !disposed) progressTimer = window.setTimeout(() => pollProgress(run), 1000);
  }
  /**
   * Downloads the months covering the chosen start→end range.
   *
   * The old button fetched the provider's *whole* archive from its first month,
   * which for a 2003-onward feed is hundreds of month listings; and the prompt
   * still opened whatever the store already had. Now the two date fields are the
   * request: nothing else is fetched, and a range that has no bars says so.
   */
  async function download(monthsOverride = null) {
    if (downloading) {
      stopDownload = true;
      window.clearTimeout(progressTimer);
      setMessage('Stopping the month in flight on the phone…');
      // The request cannot be aborted from the browser, so the phone is told to end
      // the run where it is — the same stop the phone's own button performs.
      request('cancel').catch(() => { /* the progress poll still reports the stop */ });
      syncControls(); paint();
      return false;
    }
    const months = Array.isArray(monthsOverride) && monthsOverride.length
      ? monthsOverride : rangeMonths(date.value, endDate.value || date.value);
    if (!months.length) { setMessage('Choose a start date and an end date on or after it.'); paint(); return false; }
    downloading = true; stopDownload = false;
    downloadMonth = 0; downloadMonths = months.length; downloadRatio = null;
    syncControls();
    const run = ++downloadRun;
    progressTimer = window.setTimeout(() => pollProgress(run), 250);
    try {
      setMessage(`Requesting ${months.length} month${months.length > 1 ? 's' : ''} from Dukascopy…`); paint();
      let imported = 0, emptyDays = 0;
      const missing = [];
      for (let i = 0; i < months.length && !stopDownload && !disposed; i += 1) {
        downloadMonth = i; downloadRatio = null;
        setMessage(`Downloading ${i + 1}/${months.length} · ${months[i]}…`); paint();
        const result = await request('download', { period: months[i] });
        if (result?.cancelled) { stopDownload = true; break; }
        imported += Number(result?.imported) || 0;
        emptyDays += Number(result?.emptyDays) || 0;
        missing.push(...(Array.isArray(result?.missing) ? result.missing : []));
        if (Number(result?.imported) > 0) available = true;
      }
      if (stopDownload) setMessage('Download stopped; completed days are kept.');
      else if (missing.length) setMessage(`Downloaded ${imported} day${imported === 1 ? '' : 's'}. Could not fetch ${missing.length} day${missing.length === 1 ? '' : 's'} (${missing.slice(0, 4).join(', ')}${missing.length > 4 ? '…' : ''}).`);
      else if (emptyDays) setMessage(`Download finished · ${imported} days saved; no bars for ${emptyDays} days.`);
      else if (!imported) setMessage('Nothing new: every day of this range is already saved.');
      else setMessage(`History ready · ${imported} day${imported === 1 ? '' : 's'} saved.`);
      return !stopDownload && !disposed && !missing.length;
    } catch (error) {
      setMessage(`${error.message}. Saved days are kept; retry to resume.`);
      return false;
    } finally {
      downloading = false;
      window.clearTimeout(progressTimer);
      // A download (even a partial one) can change both archive bounds.
      busy = true; syncControls();
      if (!disposed) {
        try { await refreshAvailability({ keepMessage: true }); } catch { /* keep the message and bounds */ }
      }
      busy = false; syncControls(); paint();
    }
  }

  async function openReplay() {
    if (busy) return;
    const start = Date.parse(`${date.value}T${time.value || '00:00'}:00-05:00`);
    if (!Number.isFinite(start)) { setMessage('Choose a valid start date and time.'); paint(); return; }
    const months = lookbackMonths;
    const endExclusive = Date.parse(`${endDate.value}T00:00:00-05:00`) + DAY_MS;
    if (!Number.isFinite(endExclusive) || endExclusive <= start || endDate.value < date.value || (endDate.max && endDate.value > endDate.max) || (endDate.min && endDate.value < endDate.min)) {
      setMessage('Choose an end date on or after the start, within the available history.'); paint(); return;
    }
    const contextStart = calendarMonths(reservedDayStart(start), -months);
    const contextStartDay = utcMinus5Day(contextStart);
    const downloadFrom = providerSince && contextStartDay < providerSince ? providerSince : contextStartDay;
    const contextMissing = !oldestMs || oldestMs > contextStart;
    const replayDateMissing = !available || !lastMs || start >= reservedDayStart(lastMs) || start < oldestMs - 4 * DAY_MS;
    // The date picker spans the provider's archive, not just the cached days.
    // When Open is pressed, fetch the selected period and its required lookback
    // context together so a date from another year is replayable immediately.
    if (contextMissing || replayDateMissing) {
      const completed = await download(rangeMonths(downloadFrom, endDate.value || date.value));
      if (!completed || disposed) return;
    }
    if (!available || !oldestMs) {
      setMessage(`No Dukascopy bars for ${symbol} on ${date.value}. Check the date and the instrument.`);
      paint(); return;
    }
    if (oldestMs > contextStart) {
      setMessage(`That date needs ${months} months of earlier history. Download the months before ${date.value} too.`);
      paint(); return;
    }
    if (lastMs && start >= reservedDayStart(lastMs)) {
      setMessage(`Our data runs through ${utcMinus5Day(lastMs)} (UTC−5); the final day stays on the chart.`);
      paint(); return;
    }
    busy = true; syncControls(); paint();
    try {
      const data = await request('open', {
        date: date.value, time: time.value || '00:00',
        lookbackMonths, timeframeMinutes: timeframe, endExclusive,
      });
      if (disposed) return;
      if (!data.found) {
        setMessage(data.reason === 'no-data-for-date'
          ? `No bars for ${date.value}. Pick a trading day, or download the months around it.`
          : data.reason === 'reserved-day'
            ? 'That start is inside the newest downloaded day; pick an earlier start.'
            : `No Dukascopy bars for ${symbol} at ${date.value}.`);
        paint(); return;
      }
      providerSymbol = data.symbol || providerSymbol;
      const newest = lastMs || Number(data.end) || 0;
      const ceiling = Math.min(endExclusive, newest ? reservedDayStart(newest) : Number.MAX_SAFE_INTEGER);
      const seed = (Array.isArray(data.candles) ? data.candles : []).filter((bar) => Number(bar.t) < ceiling);
      bars = seed.slice(0, REPLAY_SEED_BARS);
      if (!bars.length) { setMessage('No replayable bars remain before the final reserved day.'); return; }
      context = Array.isArray(data.context) ? data.context : [];
      sessionStart = Number(data.start || bars[0]?.t || 0);
      sessionEnd = ceiling;
      position = null; trades = []; pendingGap = false; uncertain = false; uncertainCount = 0;
      contextCache.clear(); contextCache.set(timeframe, { context, contextStart: sessionStart });
      started = true; keepRunning = Boolean(host);
      setMessage(`Replay ready · ${context.length} context candles · one ${labelForMinutes(timeframe)} candle per step.`);
      if (host) {
        host.enter?.();
        mountOverlay();
        sheet.close();
      }
      paint();
    } catch (error) {
      setMessage(error.message);
    } finally {
      busy = false; syncControls(); paint();
    }
  }
  function pauseAtReplayGap() {
    pendingGap = true; running = false;
    setMessage('Gap before the next candle. The outcome inside it is unknown: close now or continue under an assumption.');
  }
  async function advance(allowGap = false) {
    if (busy || !bars.length || disposed) return false;
    if (bars[bars.length - 1].t >= sessionEnd) {
      running = false;
      setMessage('End of the selected replay period.');
      return false;
    }
    busy = true;
    try {
      const previous = bars[bars.length - 1];
      const data = await request('next', {
        after: previous.t, timeframeMinutes: timeframe, positionOpen: !!position,
        allowGap, steps: 1, endExclusive: sessionEnd,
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
      // Aggregate only actual minutes. Filling a trailing hole can move the
      // cursor past unknown data and conceal a gap before the next real bar.
      const fresh = chunk.filter((bar) => bar.t > previous.t);
      if (!fresh.length) {
        if (hitGap) pauseAtReplayGap();
        else { running = false; setMessage('End of downloaded history.'); }
        return false;
      }
      if (allowGap && pendingGap && position) uncertain = true;
      let prior = previous;
      for (const bar of fresh) {
        const gap = bar.t - prior.t > MINUTE_MS;
        if (gap && position) uncertain = true;
        if (position) {
          const result = advanceHistoryTrade(position, bar);
          if (result.trade) {
            trades.push({ ...result.trade, uncertain });
            if (uncertain) uncertainCount += 1;
            uncertain = false; position = null;
            setMessage(result.trade.ambiguous
              ? `STOP · ${result.trade.net.toFixed(2)} quote currency — this candle covered both the stop and the target, so the worst case is booked`
              : `${result.trade.reason} · ${result.trade.net.toFixed(2)} quote currency`);
          } else position = result.position;
        }
        prior = bar;
      }
      // Retain older bucket minutes for the chart, but process positions only
      // against the newly revealed minutes above.
      bars = mergeReplayBars(bars, chunk);
      if (hitGap) { pauseAtReplayGap(); return false; }
      pendingGap = false;
      return true;
    } catch (error) {
      setMessage(error.message); return false;
    } finally {
      busy = false; paint();
    }
  }
  function stopPlayback() {
    running = false;
    // A step that is already waiting on the phone must not resume the loop when
    // it returns: the token is what makes Pause final.
    runToken += 1;
    window.clearTimeout(timer); timer = null;
  }
  function togglePlay() {
    if (running) { stopPlayback(); paint(); return; }
    running = true;
    const token = ++runToken;
    paint();
    const step = async () => {
      if (!running || disposed || token !== runToken) return;
      const ok = await advance();
      if (!running || disposed || token !== runToken) return;
      if (!ok) {
        // Our own step was still finishing (+1 candle, a gap retry): wait for it
        // rather than reading the busy flag as "the period is over".
        if (busy) { timer = window.setTimeout(step, 120); return; }
        running = false; paint(); return;
      }
      // A slow display may extend a step, but never merge two steps into one frame.
      await new Promise(resolve => window.requestAnimationFrame(resolve));
      if (running && !disposed && token === runToken) timer = window.setTimeout(step, REPLAY_STEP_MS / speed);
    };
    step();
  }
  async function setTimeframe(value) {
    if (busy) return;
    const minutes = minutesForInterval(value);
    if (minutes === timeframe) { paint(); return; }
    if (running) stopPlayback();
    if (!started) { timeframe = minutes; paint(); return; }
    const cached = contextCache.get(minutes);
    if (cached) {
      timeframe = minutes; context = cached.context; sessionStart = sessionStart || 0; paint(); return;
    }
    busy = true; paint();
    try {
      const data = await request('context', {
        before: sessionStart, lookbackMonths, timeframeMinutes: minutes,
      });
      if (disposed) return;
      timeframe = minutes;
      context = Array.isArray(data.context) ? data.context : [];
      contextCache.set(minutes, { context, contextStart: Number(data.contextStart || sessionStart) });
    } catch (error) {
      setMessage(error.message);
    } finally {
      busy = false; paint();
    }
  }
  function sendJournal() {
    if (host?.onSendToJournal) { host.onSendToJournal(currentSimulation()); return; }
    const visible = visibleCandles();
    // The automatic timeframe captures source their bars from this same
    // replay host — revealed tape only, never the live feed — so the sheets'
    // ALSO CAPTURE row works even without a markets-view host on top. When no
    // host carries candlesAt there is nothing honest to offer; keep it hidden.
    const alsoOptions = typeof host?.candlesAt === 'function'
      ? SUPPORTED_MINUTES
        .filter((minutes) => minutes !== timeframe)
        .map((minutes) => ({ interval: intervalForMinutes(minutes), label: labelForMinutes(minutes) }))
      : [];
    openSendToJournalSheet(ctx, {
      snapshot: { symbol, interval: intervalForMinutes(timeframe),
        intervalLabel: `${labelForMinutes(timeframe)} REPLAY`, candles: visible, replay: true },
      timeframeOptions: alsoOptions,
      fetchTimeframeCandles: (interval) => host.candlesAt(minutesForInterval(interval)),
    });
  }
  function exitReplay() {
    if (disposed) return;
    started = false; keepRunning = false; running = false; downloading = false; stopDownload = true;
    window.clearTimeout(timer); window.clearTimeout(progressTimer);
    bars = []; context = []; position = null; trades = []; pendingGap = false;
    sessionStart = 0; sessionEnd = 0; contextCache.clear();
    overlay.remove();
    host?.inspector?.replaceChildren();
    if (sheet.panel.isConnected) sheet.close();
    host?.exit?.();
    disposed = true;
    observer?.disconnect();
  }
  function dispose() {
    if (disposed || (keepRunning && started)) return;
    running = false; downloading = false; stopDownload = true;
    window.clearTimeout(timer); window.clearTimeout(progressTimer);
    overlay.remove();
    host?.inspector?.replaceChildren();
    if (started) host?.exit?.();
    disposed = true;
    observer?.disconnect();
  }

  if (typeof MutationObserver === 'function') {
    observer = new MutationObserver(() => {
      if (!sheet.panel.isConnected) { observer.disconnect(); dispose(); }
    });
    observer.observe(document.body, { childList: true, subtree: true });
  }
  sheet.setTimeframe = setTimeframe;
  sheet.getTimeframe = () => intervalForMinutes(timeframe);
  sheet.exit = exitReplay;
  paint();
  refreshAvailability().catch((error) => { setMessage(error.message); paint(); });
  loadInstruments();
  return sheet;
}

/* --------------------------------------------------------------- utilities */

/** Feature flags live in the phone; Bento and Classic both read /api/features. */
export function featureEnabled(features, id) {
  return (features || []).some((feature) => feature.id === id);
}
